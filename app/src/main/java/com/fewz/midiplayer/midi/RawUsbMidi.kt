package com.fewz.midiplayer.midi

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

/**
 * A USB keyboard that sends USB-MIDI packets on an interface Android's MIDI service ignores
 * (vendor-specific class, e.g. older Yamaha PSR models that need a driver on a computer).
 * The app opens it itself through the USB host API.
 */
class RawUsbCandidate(
    val device: UsbDevice,
    val intf: UsbInterface,
    val inEndpoint: UsbEndpoint?,
    val outEndpoint: UsbEndpoint?,
)

object RawUsbMidi {
    private const val SUBCLASS_MIDI_STREAMING = 3

    /** The first interface of [d] that looks like USB-MIDI (vendor-specific or MIDI streaming with bulk/interrupt endpoints). */
    fun find(d: UsbDevice): RawUsbCandidate? {
        for (i in 0 until d.interfaceCount) {
            val intf = d.getInterface(i)
            val looksMidi = intf.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC ||
                (intf.interfaceClass == UsbConstants.USB_CLASS_AUDIO && intf.interfaceSubclass == SUBCLASS_MIDI_STREAMING)
            if (!looksMidi) continue
            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (e in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(e)
                val usable = (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK || ep.type == UsbConstants.USB_ENDPOINT_XFER_INT) &&
                    ep.maxPacketSize >= UsbMidiPackets.PACKET_SIZE
                if (!usable) continue
                if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) inEp = ep
                if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) outEp = ep
            }
            if (inEp != null || outEp != null) return RawUsbCandidate(d, intf, inEp, outEp)
        }
        return null
    }
}

/**
 * An open raw USB-MIDI keyboard. A background thread reads packets and hands the plain MIDI bytes to
 * [onMidi] (on that thread). [send] may be called from any thread.
 */
class RawUsbConnection(
    private val connection: UsbDeviceConnection,
    private val candidate: RawUsbCandidate,
    private val onMidi: (ByteArray) -> Unit,
) {
    @Volatile private var running = true
    private val sendLock = Any()

    private val reader: Thread? = candidate.inEndpoint?.let { ep ->
        Thread({
            val buf = ByteArray(maxOf(ep.maxPacketSize, 64))
            while (running) {
                val n = connection.bulkTransfer(ep, buf, buf.size, READ_TIMEOUT_MS)
                if (n >= UsbMidiPackets.PACKET_SIZE) {
                    val midi = UsbMidiPackets.decode(buf, n)
                    if (midi.isNotEmpty()) onMidi(midi)
                }
            }
        }, "usb-midi-in").apply { isDaemon = true; start() }
    }

    val device: UsbDevice get() = candidate.device

    fun send(midi: ByteArray): Boolean {
        val ep = candidate.outEndpoint ?: return false
        val packets = UsbMidiPackets.encode(midi)
        if (packets.isEmpty()) return true
        return synchronized(sendLock) {
            running && connection.bulkTransfer(ep, packets, packets.size, WRITE_TIMEOUT_MS) >= 0
        }
    }

    fun close() {
        running = false
        reader?.join(READ_TIMEOUT_MS * 2L)
        synchronized(sendLock) {
            runCatching { connection.releaseInterface(candidate.intf) }
            runCatching { connection.close() }
        }
    }

    companion object {
        const val READ_TIMEOUT_MS = 200
        const val WRITE_TIMEOUT_MS = 200

        /** Opens and claims the interface; null if the device cannot be opened. Needs USB permission. */
        fun open(connection: UsbDeviceConnection?, candidate: RawUsbCandidate, onMidi: (ByteArray) -> Unit): RawUsbConnection? {
            connection ?: return null
            if (!connection.claimInterface(candidate.intf, true)) {
                connection.close()
                return null
            }
            return RawUsbConnection(connection, candidate, onMidi)
        }
    }
}
