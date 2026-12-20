# MIDI Player (Android)

Status: **approved 2026-12-20** (all recommendations accepted, see Decisions).

## Goal
An Android app (Kotlin) to practise piano with a real MIDI keyboard, Synthesia-style:
notes fall onto a keyboard, the app listens to what you play. The same notes can be
**edited directly in the app**, with the same actions as the editor of MIDITranscriptor
(`C:\Projects\MIDITranscriptor\frontend\editor.js`).

The app is standalone: it works on the phone without the PC. MIDITranscriptor stays
the place where YouTube videos become `.mid` files; this app opens those files.

## Scope

### Must have (v1)
- **Library**: import `.mid` files (Android file picker / "Open with" / share), list them,
  open, export/share a file.
- **Player**: falling notes + keyboard at the bottom (same look as MIDITranscriptor:
  right hand green, left hand blue), play / pause, seek, zoom, speed (25–150 %).
- **Keyboard connection**: USB and Bluetooth (BLE) MIDI.
  - Input: keys you press light up on the on-screen keyboard.
  - Output: playback can be sent to the keyboard, so the digital piano makes the sound.
- **Practice**: choose which hand(s) the app plays and which you play; **wait mode**
  (the song waits until you press the right keys).
- **Editor**: everything the MIDITranscriptor editor does, adapted to touch:
  select, select all, delete, lengthen / shorten, move (pitch and time),
  copy / cut / paste, switch hand, add note, undo / redo (200 steps),
  Save as (new file, original never changed), Save (overwrite a copy, never the original).

### Later (not in v1, proposed)
- Built-in piano sound when no keyboard is connected (see Open questions, item 1).
- Score / accuracy per practice run, loop A–B.
- Step input: press a key on the MIDI keyboard to add a note at the playhead in the editor.
- Fetch songs directly from the MIDITranscriptor server over Wi-Fi.

## Approach (and why)

### Native Kotlin + Jetpack Compose
- UI in Jetpack Compose: the current standard for Android, less code than XML views.
- The falling-notes view (player and editor share it) is **one Compose `Canvas`**
  that draws only the notes in the visible time window (notes sorted by start,
  binary search: the same trick as `falling.js`).
  Why: thousands of notes as separate Compose items would be far too slow.
  Fallback if a Canvas is not smooth enough on the phone: a custom `SurfaceView`
  (same drawing code, different host).
- Orientation: landscape for player and editor (the keyboard needs the width);
  the library may rotate freely.

### MIDI files: own small reader/writer in pure Kotlin
- A `midi-core` module with no Android dependency: reads Standard MIDI Files
  (format 0 and 1, tempo map, running status, note-on velocity 0 = note-off,
  sustain pedal) into a `Song` (notes in seconds), and writes a `Song` back.
- Why own code and not a library: the existing Java MIDI-file libraries for Android are
  old and unmaintained; the needed part is ~400 lines and fully testable with JUnit on the PC
  (no phone needed).
- Saved format = **exactly MIDITranscriptor's format**: type 1, 480 ticks/beat, 120 bpm,
  meta track + track "Right Hand" + track "Left Hand", pedal copied to both hands.
  Why: a file edited on the phone opens in MIDITranscriptor's editor and vice versa.
- Hands when opening a file:
  - tracks named "Right Hand" / "Left Hand" (or "right"/"left"/"kanan"/"kiri") → used as hands;
  - exactly 2 tracks with notes → track 1 right, track 2 left;
  - otherwise → split by pitch at middle C (≥ C4 right). Simple on purpose; the user fixes
    mistakes with "switch hand". Porting MIDITranscriptor's physical hand rules is possible
    later if this is not good enough.
- Same limit as MIDITranscriptor: an imported file's tempo / time signature is not kept on
  save (timing and sound are).

### Keyboard connection: Android's own `android.media.midi`
- `MidiManager` gives USB MIDI devices and, with `openBluetoothDevice`, BLE MIDI.
  No extra library.
- BLE needs a scan screen and the Bluetooth permissions (`BLUETOOTH_SCAN`,
  `BLUETOOTH_CONNECT`; location on Android < 12).
- minSdk **26** (Android 8): `android.media.midi` exists since 23; 26 drops very old phones
  and simplifies Bluetooth and storage code. compileSdk / targetSdk **36** (already installed).

### Sound in v1
- **Through the keyboard** (MIDI out): best sound, zero latency issues, no extra code.
  When you play along, the digital piano already makes its own sound.
- **Without a keyboard**: Android's built-in MIDI file player (`MediaPlayer` plays `.mid` with
  the system synth). Low quality but no extra dependency; enough to preview a song.
  The player writes the current (edited) notes to a temp `.mid` and syncs the falling notes to
  `MediaPlayer.currentPosition`.
- A real built-in piano (native synth + SoundFont + Oboe, via the NDK) is "later":
  it is the biggest and riskiest part, and the keyboard covers the main use case.

### Editor on a touch screen
Same actions as the MIDITranscriptor editor; the mouse/keyboard input becomes touch + toolbar:

| Action | MIDITranscriptor (mouse) | This app (touch) |
|---|---|---|
| Select | click; Shift+click | tap; "multi-select" toggle in the toolbar, then tap adds/removes |
| Selection box | drag on empty space | long-press on empty space, then drag |
| Select all | Ctrl+A | toolbar button |
| Delete | Delete | toolbar button |
| Lengthen / shorten | drag top / bottom edge | drag the top / bottom handle of a selected note (handle ≥ 24 dp) |
| Move | drag body; arrow keys | drag a selected note (sideways snaps to keys); nudge buttons ◀ ▶ (semitone) ▲ ▼ (10 ms) |
| Copy / cut / paste | Ctrl+C / X / V | toolbar buttons; paste at the playhead |
| Switch hand | H | toolbar button "Kiri ↔ Kanan" |
| Add note | double-click | double-tap on empty space (250 ms, median velocity, hand by register) |
| Undo / redo | Ctrl+Z / Ctrl+Y | toolbar buttons |
| Scroll / zoom | wheel / Ctrl+wheel | two-finger drag / pinch |
| Play | Space | play button (same falling view, listens to the keyboard) |

Same rules as there: time precision 10 ms, minimum note 20 ms, notes stay ≥ 0 s and within
A0..C8, undo = snapshots (one per finished gesture), "unsaved changes" warning on leave.
Why one-finger drag on a *selected* note moves it but on an *unselected* area does nothing:
otherwise every attempt to scroll would move notes by accident.

### Storage
```
<app files>/library/<song-id>/original.mid      imported file, byte for byte, never written again
<app files>/library/<song-id>/versions/<name>.mid every "Save as"
<app files>/library/<song-id>/song.json          title, import date, hand source
```
App-private storage: no storage permission needed. Export/share uses the Android share sheet
or the "save to" picker.

## Parts and how they connect
```
app/ (Android, Compose)
  ui/library   ── import / list / export ──► data/Library (files above)
  ui/player    ── falling view + transport + practice ──┐
  ui/editor    ── falling view + toolbar + gestures ────┤
  ui/devices   ── USB / BLE list, connect                │
  roll/        shared falling-notes + keyboard drawing ◄─┘  (one renderer for player and editor)
  midi/io      MidiDeviceService: input events (Flow), output send
  audio/       MediaPlayer fallback playback
  editor/      EditorState: notes, selection, clipboard, undo stack  (pure Kotlin, unit-tested)
  practice/    PracticeEngine: wait mode, hand choice              (pure Kotlin, unit-tested)
midi-core/ (pure Kotlin/JVM, no Android)
  SmfReader, SmfWriter, Song, Note, HandAssigner                   (unit-tested)
```
`midi-core`, `EditorState` and `PracticeEngine` hold all logic that can be wrong without a
phone; the Android layer only draws, routes touches and talks to devices.

## Proposed `CLAUDE.md` for the new project (for review with this plan)

```markdown
# MIDI Player

Android app (Kotlin, Jetpack Compose): practise piano with a USB/BLE MIDI keyboard,
Synthesia-style falling notes, and edit the notes in the app. Opens the `.mid` files
made by MIDITranscriptor (C:\Projects\MIDITranscriptor) and saves in the same format.

## Stack
- Kotlin, Jetpack Compose, Gradle (Kotlin DSL) with the wrapper (`gradlew.bat`).
- minSdk 26, compileSdk/targetSdk 36. Package id `com.fewz.midiplayer`: never change it after the
  first install (Android would treat it as a new app).
- MIDI devices: `android.media.midi` (USB + BLE). No MIDI library.
- `midi-core/`: pure Kotlin MIDI file reader/writer, no Android dependency.
- Machine-specific: JDK 21 and the Android SDK are those in `C:\Projects\clean-photo\.tools\`
  (`JAVA_HOME`, `sdk.dir` in `local.properties`, which is gitignored).

## Layout
- `app/` Android app (ui/, roll/, midi/, audio/, editor/, practice/, data/)
- `midi-core/` MIDI file format + song model
- `docs/plans/`, `docs/design/`

## Agent workflow
- Plans: `docs/plans/<slug>.md` · Design specs: `docs/design/<slug>.md`

| Area | Owner |
|---|---|
| `docs/design/`, colours/dimensions/theme (`app/src/main/java/**/ui/theme/`), `app/src/main/res/` drawables and icons | designer |
| everything else in `app/`, `midi-core/`, Gradle files, tests | engineer |

- The designer is needed for a new screen or a visual restyle; it delivers a written spec
  (layout, colours, sizes in dp, states, gestures) in `docs/design/`, matching the
  MIDITranscriptor look (dark, right hand green `#5fd39a`, left hand blue `#5eb8ff`).
- Checking a change (from the project folder):
  - `.\gradlew.bat :midi-core:test :app:testDebugUnitTest`
  - `.\gradlew.bat :app:lintDebug`
  - `.\gradlew.bat :app:assembleDebug` (APK: `app\build\outputs\apk\debug\app-debug.apk`)
- Agents cannot verify: a real keyboard over USB/BLE, latency, sound, how touch gestures feel,
  how it looks on the phone. The user tests these on the phone.
- Never without asking the user: changing minSdk/targetSdk, Kotlin/AGP/Compose major versions,
  or the package id; installing on the phone (`adb install`); release signing and keystores;
  deleting anything in `C:\Projects\clean-photo\.tools\`; commit and push.
```

## Design needed?
Yes. Four new screens (library, player, editor, device connection) and touch gestures.
The designer writes `docs/design/android-midi-player.md`, reusing MIDITranscriptor's
colours and keyboard look (`frontend/keyboard.js`, `frontend/editor.css`,
`docs/design/midi-editor.md` in that project).

## Steps (in order)
1. [manager] after OK: write `CLAUDE.md` (section above), `.gitignore`, first commit.
2. [engineer] project skeleton: Gradle wrapper, `app` + `midi-core` modules, empty Compose
   screen, `local.properties`; all three check commands pass.
3. [engineer] `midi-core`: reader, writer, hand assignment + tests (round trip; a real
   `result.mid` from MIDITranscriptor's `data/` copied in as a test fixture).
4. [designer] design spec for the four screens and the gestures.
5. [engineer] library: import, list, export, storage.
6. [engineer] shared falling-notes renderer + player screen with `MediaPlayer` playback.
7. [engineer] MIDI devices: USB, BLE scan/connect, input highlighting, output playback.
8. [engineer] practice: hand choice, wait mode, speed.
9. [engineer] editor, basics: select, delete, resize, switch hand, Save as / Save.
10. [engineer] editor, the rest: move, nudge, copy/cut/paste, add note, undo/redo, unsaved warning.
11. [manager] verify: the three check commands; then the user installs the APK and tests on the
    phone with the keyboard (list of things to try written at that point).

Each step ends with a commit (after asking, per `CLAUDE.md`), so any step can be undone.

## Tests (JUnit, no phone)
- MIDI read: format 0 and 1, tempo changes, running status, velocity-0 note-offs, pedal.
- Round trip Song → file → Song keeps pitch, hand, velocity, timing (within 1 ms), pedal.
- A MIDITranscriptor `result.mid` opens with the correct hands.
- Saving a version never changes `original.mid`; existing version name is refused.
- EditorState: every action + undo/redo, clamping (0 s, A0..C8, 20 ms minimum), paste at playhead.
- PracticeEngine: wait mode advances only when all expected keys are down; chords; the other
  hand plays automatically.

## Risks
- **Space in the path** (was `C:\Projects\MIDI Player`): plain Gradle/Kotlin handles it, but NDK /
  CMake tools often fail on paths with spaces. Only matters if the built-in synth (NDK) is
  added later. Option: rename the folder to `MIDIPlayer` now while it is empty.
- **System synth quality** (`MediaPlayer` playback without a keyboard) is poor, and its support
  for playback speed on `.mid` files varies by phone. With a keyboard connected, output goes
  to the keyboard and this does not matter.
- **BLE MIDI** differs between keyboards and phones (pairing, dropped connections).
  USB (OTG cable) is the reliable path; BLE is best effort.
- **Canvas performance** with many notes on a mid-range phone: visible-window drawing first,
  `SurfaceView` fallback.
- **Touch editing precision**: short notes are a few pixels tall; zoom + large handles +
  nudge buttons cover this.
- **Shared toolchain**: if `clean-photo\.tools\` is removed, this project stops building.
  Cheap to fix (copy or reinstall the SDK).
- **Agents cannot test on a real phone or keyboard**: every device feature needs the user's test.

## Open questions (for the user)
1. **Sound without a keyboard**: system `MediaPlayer` in v1 (recommended, cheap), or a real
   piano sound from the start (NDK + SoundFont, several days more work)?
2. **Package id and app name**: proposal `com.fewz.midiplayer`, name "MIDI Player".
3. **Toolchain**: reuse JDK + SDK from `clean-photo\.tools\` (recommended, saves ~3 GB),
   or a separate copy in this project's `.tools\`?
4. **Folder name**: keep `C:\Projects\MIDI Player` or rename to `C:\Projects\MIDIPlayer`
   (see Risks)?
5. **Testing on the phone**: do you have an Android phone with USB debugging and a USB-OTG
   cable for the keyboard? Which Android version?

## Decisions (plan approved 2026-12-20)
The user accepted every recommendation:
1. Sound without a keyboard: system `MediaPlayer` in v1; built-in piano (NDK) later.
2. Package id `com.fewz.midiplayer`, app name "MIDI Player".
3. Toolchain: reuse JDK 21 + Android SDK from `C:\Projects\clean-photo\.tools\`.
4. Folder renamed to `C:\Projects\MIDIPlayer` (no space).
5. Phone for testing: not answered yet; ask before step 11.

## Progress
- [x] 1. [manager] CLAUDE.md, .gitignore, first commit
- [x] 2. [engineer] skeleton (AGP 8.13, Kotlin 2.2.20, Gradle 8.14.3, Compose BOM 2025.09)
- [x] 3. [engineer] midi-core (13 tests)
- [x] 4. [designer] design spec (decisions: spec section 7, incl. autosave draft)
- [x] 5-10. [engineer] app features (library, player, devices, practice, editor; 215 unit tests)
- [ ] 11. [manager] verify: checks pass 2026-12-20; phone test by the user still open
