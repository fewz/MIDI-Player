# Design: keyboard range (calibration + octave folding)

Plan: `docs/plans/keyboard-range.md` (step 1). This spec covers what the user sees: the
calibration dialog, the range row on the Devices screen, and the two Player toasts. Everything
reuses the look of `docs/design/android-midi-player.md` (called "base spec" below): theme
tokens (1), Devices (2.4), toast (2.5), dialogs (1.5 and `ui/editor/EditorDialogs.kt`).

---

## 0. Concept

- **A short, hands-on dialog: the phone listens, the user presses two keys.** No typing, no
  picker; after opening it, the user only touches the phone again for the result.
  - Why: the user's hands are on the keyboard; every tap on the phone in between is a hand move.
- **Show the notes the app received, by name, at every step** ("C2", then "C7", then
  "C2 – C7 · 61 tuts").
  - Why: the most likely mistake is a neighbouring key or an Octave button left on. A name and a
    count the user can check against the keyboard catch both before saving.
- **A small 88-key overview strip** shows where the user's keyboard sits inside a full piano.
  - Why: "C2 – C7" is abstract; a lit band on a piano strip is understood at a glance, and a
    band that sits off-centre (Octave button on) or is far too short is visible at once.
  - Kept cheap: it is the existing `KeyLayout` / key colours, drawn small, no interaction.
- **Violet marks the keys the user pressed** (`userKeyLight` / `userKeyDark`), as in the player.
  - Why: violet already means "a key you pressed, not a hand" (base spec 0); green and blue
    stay reserved for the hands.
- **Orange (`tertiary`) means "check this", red (`error`) means "cannot be used".** The unusual-size
  warning and the out-of-range toast are orange; the "too few keys" refusal is red.
  - Why: base spec 1.1 already defines `tertiary` as "attention"; the unusual size can still be
    saved, so it must not look like an error.

---

## 1. Calibration dialog

### 1.1 When it opens
| Trigger | Dialog variant |
|---|---|
| The Devices screen is visible, a keyboard with `hasInput` is (or becomes) connected, and it has **no stored entry** for its name | **auto** (left button `Lewati`) |
| Range row button `Kalibrasi ulang` / `Kalibrasi` on the status card (2) | **manual** (left button `Batal`) |
| Player toast action `Kalibrasi ulang` (3.2) | **manual**, opened right after the Devices screen opens |

- Auto-open happens **at most once per app session per keyboard name**. Closing it with Back
  (1.6) postpones it to the next app session; `Lewati` stores `skipped` and it never auto-opens
  again for that name.
  - Why: a user who backs out once should not get the dialog again on every visit to the screen,
    but should still be asked another day (they never said "skip").
- Output-only devices (`hasInput == false`) never get the dialog.
- If the keyboard is connected while another screen is visible (e.g. a USB keyboard plugged in
  while in the Player), nothing opens there; the dialog opens the next time the Devices screen is
  shown (same once-per-session rule). Why: the plan keeps calibration on the Devices screen; a
  dialog popping up over the falling notes would be worse.

### 1.2 Frame
- Same frame as the editor dialogs (`DialogFrame` in `ui/editor/EditorDialogs.kt`): container
  `surfaceContainer`, 1 dp `outline` border, radius 12 dp (`shapes.large`), width
  `min(420 dp, screen − 2 × 16 dp)` (`Dimens.dialogMaxWidth`, `Dimens.dialogScreenMargin`), inner
  padding 20 dp (`Dimens.errorCardPadding`), shadow 8 dp, scrim 55 % black.
  - Engineer: move `DialogFrame` to `ui/common/` (e.g. `ui/common/DialogFrame.kt`) so the
    Devices screen can use it; no visual change.
- Centred vertically (not `top`; there is no text field).
- `dismissOnClickOutside = false`. `dismissOnBackPress = true` (see 1.6).
  - Why no tap-outside: the hand moves between the keyboard and the phone; a stray touch beside
    the dialog would throw away the first key.
- **Scrolling**: the body (everything between the title block and the button row) is in a
  `verticalScroll`; the title block and the button row stay fixed.
  - Why: the full content is ~340 dp tall; a landscape phone has ~300 dp for the dialog.

### 1.3 Layout (steps 1 and 2)
```
┌──────────────────────────────────────────────┐
│ Kalibrasi keyboard                           │ titleMedium
│ Roland FP-30                                 │ bodySmall, onSurfaceVariant, 1 line, ellipsis
│                                              │ 12 dp
│ Tekan tuts paling kiri (nada terendah)       │ bodyMedium, onSurface (instruction)
│ di keyboard.                                 │
│                                              │ 12 dp
│ ▕▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▏ │ 88-key strip, 28 dp
│                                              │ 8 dp
│ (1) Tuts paling kiri            menunggu…    │ step row 40 dp
│ (2) Tuts paling kanan                   —    │ step row 40 dp
│                                              │ 8 dp
│ Pastikan tombol Octave / Transpose di        │ bodySmall, onSurfaceVariant
│ keyboard dalam posisi normal.                │
│                                              │ 16 dp
│ [Lewati]                                     │ button row
└──────────────────────────────────────────────┘
```

| Part | Spec |
|---|---|
| Title | `kb_cal_title` `Kalibrasi keyboard`, `titleMedium` |
| Device name | `KeyboardDevice.name`, `bodySmall`, `onSurfaceVariant`, `maxLines = 1`, ellipsis, 2 dp below the title |
| Instruction | `bodyMedium`, `onSurface`. Step 1: `kb_cal_step1`; step 2: `kb_cal_step2`. Changes text with a 150 ms crossfade (`Crossfade`/`AnimatedContent`, fade only) |
| Strip | 1.4 |
| Step rows | 1.5 |
| Octave hint | `kb_cal_octave_hint`, `bodySmall`, `onSurfaceVariant`. Shown in steps 1 and 2 only |
| Button row | `Row`, full width. Left: `TextButton` `Lewati` (auto) or `Batal` (manual), colour `primary`. No right button in steps 1 and 2 (nothing to confirm yet) |

### 1.4 The 88-key strip
- Range A0..C8 (`PitchRange(21, 108)`), laid out with `roll/KeyLayout` over the full strip width
  (dialog content width, ~340–380 dp → white keys ~6.5–7.3 dp). Height `Dimens.calStripHeight`
  **28 dp**. Black keys as the player: 0.6 × white width, 62 % of the height.
- Clip to radius 4 dp (`radiusExtraSmall`), 1 dp `outline` border around the whole strip.
  1 dp `stage` gap between white keys (as the player keyboard draws them).
- No labels, no touch handling, no hit line.

Key colours (first matching rule wins):
| Situation | White key | Black key |
|---|---|---|
| Refused state (1.7 d): the two pressed keys | `wrongLight` | `wrongDark` |
| A key the user pressed in this calibration (step 1 key; step 2 key) | `userKeyLight` | `userKeyDark` |
| Result states (c, d): key outside `lo..hi` | `whiteKey` at alpha `MidiPlayerAlpha.OUT_OF_RANGE` (0.25) over `surfaceContainer` | `blackKey` at alpha 0.25 (reads as a dark grey) |
| Otherwise | `whiteKey` | `blackKey` |

- Steps 1 and 2 show the whole piano idle (except the violet key already pressed). Only the
  result dims what lies outside: the band that remains bright **is** the user's keyboard.
- A pressed key outside A0..C8 (impossible on a real keyboard, but MIDI allows 0..127): not drawn
  on the strip; the step rows still show its name.

### 1.5 Step rows
Two rows, each `Dimens.calStepRowHeight` 40 dp, `Row(verticalAlignment = CenterVertically)`:

```
(1)  Tuts paling kiri                         C2
^24dp ^12dp gap, bodyMedium, weight(1f)       ^ value, right-aligned
```

| Part | Waiting (current step) | Upcoming | Done |
|---|---|---|---|
| Badge, 24 dp circle (`Dimens.calStepBadge`) | 1 dp `primary` border, number `labelMedium` `primary` | 1 dp `outline` border, number `labelMedium` `onSurfaceVariant` | filled `ok`, icon `Icons.Outlined.Check` 16 dp tinted `stage` `#0B0C10` |
| Label | `onSurface` | `onSurfaceVariant` | `onSurface` |
| Value (right) | `kb_cal_waiting` `menunggu…`, `bodySmall`, `primary` | `—`, `bodyMedium`, `onSurfaceVariant` | note name, `titleMedium` tnum, `onSurface`, e.g. `C2`, `F#6` |

- Labels: row 1 `kb_cal_lowest` `Tuts paling kiri`, row 2 `kb_cal_highest` `Tuts paling kanan`.
- Note names: `Format.noteName(pitch)` (`C4` = 60, sharps with `#`, base spec 4).
- When a value appears, it fades in over 150 ms. No sound, no vibration (the keyboard itself
  sounds).
- Rows keep the **order of the presses** (row 1 = first key, row 2 = second key) even when the
  user pressed the right end first; sorting happens only in the result line (1.7 c). Why: the
  rows confirm "what you just pressed"; re-sorting them would look like the app changed it.

### 1.6 Behaviour per step
| Event | Step 1 (waiting for the first key) | Step 2 (waiting for the second key) |
|---|---|---|
| Note-on, velocity > 0 | store pitch → row 1 done (value shown), strip key violet, **move to step 2 at once** (instruction text crossfades) | if pitch == step-1 pitch: **ignore silently** (no message). Else store → go to the result |
| Note-off, CC, other messages | ignored | ignored |
| Several keys at once (chord) | the first note-on wins | note-ons that arrive **< 300 ms** after the step-1 key are ignored |
| `Lewati` (auto) | store `skipped`, close | same |
| `Batal` (manual) | close, stored value unchanged | same |
| Back | close, nothing stored (auto: postponed, 1.1) | same |
| Keyboard disconnects | 1.8 | 1.8 |

- Why the 300 ms rule: a palm or two fingers on the low end would otherwise jump straight to a
  2-key "result" before the user moved their hand. 300 ms is far shorter than moving a hand
  across the keyboard (~1 s).
- Why ignoring the same key silently: row 1 already shows it as done; a message would flicker on
  key bounce or a double press.

### 1.7 Result states
Shown after the second key. The instruction text, step rows and Octave hint are replaced by the
result block (crossfade 150 ms); the strip stays.

#### c. Normal result
```
│ Kalibrasi keyboard                           │
│ Roland FP-30                                 │
│                                              │
│ ▕░░░░░░▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌▌░░░░░░▏ │ strip: range bright, rest dimmed, ends violet
│                                              │ 12 dp
│ C2 – C7 · 61 tuts                            │ titleMedium tnum, onSurface
│ Nada di luar rentang ini akan dipindah       │ bodySmall, onSurfaceVariant
│ oktaf saat latihan.                          │
│                                              │ 16 dp
│                          [Ulangi]  [Simpan]  │
```
| Part | Spec |
|---|---|
| Result line | `kb_range` `%1$s – %2$s · %3$d tuts` (lo name, hi name sorted, count `hi − lo + 1`), `titleMedium`, tnum |
| Explanation | `kb_cal_result_body`, `bodySmall`, `onSurfaceVariant`, 4 dp below |
| Buttons | right-aligned: `OutlinedButton` `Ulangi` (1 dp `primary` border, as the Devices screen buttons), 8 dp gap, primary `Button` `Simpan`. In the auto variant `Lewati` is **not** shown here (the user has done the work; Back still closes) |
| `Simpan` | stores `lo,hi`, closes. No toast: the status card behind the dialog shows the new range at once (2) |
| `Ulangi` | back to step 1, both values cleared, strip idle |

#### c′. Unusual size (count not in 25, 32, 37, 49, 61, 73, 76, 88)
Same as c, plus a warning row between the result line and the explanation:
```
│ C2 – D7 · 63 tuts                            │
│ ⚠ Ukuran tidak umum — yakin? Biasanya 49,    │ icon 18 dp tertiary + bodySmall onSurface
│   61, 76 atau 88 tuts. Mungkin tuts di       │
│   sebelahnya yang tertekan.                  │
│ Nada di luar rentang ini akan dipindah ...   │
│                          [Ulangi]  [Simpan]  │
```
| Part | Spec |
|---|---|
| Warning row | `Row(verticalAlignment = Top)`, 8 dp above. Icon `Icons.Outlined.WarningAmber` `Dimens.calWarnIcon` 18 dp, tint `tertiary` (`#FFB35E`), 8 dp gap; text `kb_cal_unusual`, `bodySmall`, `onSurface` |
| Result line | stays `onSurface` (only the icon is coloured: the numbers must stay readable) |
| Buttons | unchanged; `Simpan` stays primary and enabled. Why: unusual keyboards exist (plan) |

#### d. Refused (fewer than 13 keys)
```
│ Kalibrasi keyboard                           │
│ Roland FP-30                                 │
│ ▕░░░░░░░░░░░░░░░░░░░▌▌▌░░░░░░░░░░░░░░░░░░░░▏ │ ends red
│ ⊘ C4 – E4 · 5 tuts                           │ icon 18 dp error + titleMedium onSurface
│ Terlalu sedikit. Minimal 13 tuts (satu       │ bodySmall onSurfaceVariant
│ oktaf). Tekan tuts paling kiri lalu tuts     │
│ paling kanan di keyboard.                    │
│                                    [Ulangi]  │
```
| Part | Spec |
|---|---|
| Result line | icon `Icons.Outlined.ErrorOutline` 18 dp `error` + 8 dp gap + `kb_range` text, `titleMedium` tnum `onSurface` |
| Body | `kb_cal_too_few`, `bodySmall`, `onSurfaceVariant`, 4 dp below |
| Strip | the two pressed keys `wrongLight` / `wrongDark`; outside dimmed as in c |
| Buttons | only primary `Button` `Ulangi`, right-aligned. No `Simpan`. Back still closes (1.6); `Lewati` comes back in step 1 after `Ulangi` |

### 1.8 Keyboard disconnects while the dialog is open
- In every state (steps and results): the dialog **closes at once**, nothing is stored.
- The existing global error toast `Keyboard terputus.` (base spec 2.4, `AppNav`) explains why.
- The once-per-session flag (1.1) is **not** consumed: if the same keyboard reconnects and still
  has no entry, the auto dialog opens again.
- Why close even in the result state, where the values are known: one simple rule; the user may
  have unplugged because they picked the wrong keyboard, and redoing two presses takes seconds.
- Another keyboard connected while the dialog is open (only possible via the lists behind the
  dialog, which the scrim blocks): not reachable; no design needed.

### 1.9 Sizes check
- Portrait 360 dp: dialog 328 dp wide, content 288 dp → strip white keys 5.5 dp. Still reads as
  a piano pattern (black keys 3.3 dp). Accepted; it is an overview, not a control.
- Landscape 640×360 dp: dialog 420 dp wide; body scrolls (1.2) when taller than the window;
  title and buttons always visible.

---

## 2. Range row on the Devices status card

Only when the connected keyboard has `hasInput`. Placed **between the sub-line
(`USB · masukan + keluaran`) and the `Kirim suara ke keyboard` switch row**.

```
│ ● Terhubung: Roland FP-30                     │
│   USB · masukan + keluaran                    │
│ Rentang: C2 – C7 · 61 tuts   [Kalibrasi ulang]│ row, min 48 dp
│ Kirim suara ke keyboard              [ ●━ ]   │
│ [Tes suara]                      [Putuskan]   │
```

| Part | Calibrated | Skipped / not calibrated |
|---|---|---|
| Text (`weight(1f)`, max 2 lines) | `kb_range_row` `Rentang: %s` with `kb_range` inside → `Rentang: C2 – C7 · 61 tuts`, `bodyMedium` tnum, `onSurface` | `kb_range_none` `Rentang belum dikalibrasi`, `bodyMedium`, `onSurfaceVariant` |
| Action (trailing) | `TextButton` `kb_recalibrate` `Kalibrasi ulang` | `TextButton` `kb_calibrate` `Kalibrasi` |
| Row | `Row(Modifier.fillMaxWidth().heightIn(min = Dimens.touchMin), verticalAlignment = CenterVertically)`, no indent (aligned with the switch row) | same |

- Both actions open the **manual** dialog (1.1).
- "Not calibrated" covers both `skipped` and "no entry yet" (auto dialog postponed). The user
  does not need to know the difference.
- Width check, portrait 360 dp: card content ≈ 300 dp; `Rentang: C2 – C7 · 61 tuts` ≈ 175 dp +
  `Kalibrasi ulang` ≈ 125 dp. If it does not fit, the text wraps to 2 lines (never the button).
- Output-only device: no row at all.

---

## 3. Player toasts

### 3.1 Folding toast
- Text `kb_fold_toast`: `%1$d nada dipindah oktaf agar muat di keyboard %2$d tuts`
  (e.g. `12 nada dipindah oktaf agar muat di keyboard 61 tuts`). Kind **OK** (`✓`, `ok` border).
- When: after a load or rebuild (plan: keyboard or range changed) that produced `movedCount > 0`.
  Once per load/rebuild, never while nothing changed. `movedCount == 0`: no toast.
- Position: as all Player toasts, top-centre under the overlay (base spec 2.5). It appears while
  the controls are visible (the song is paused after load and after a rebuild).
- Duration: OK default 2.5 s.

### 3.2 Out-of-range toast (with an action)
```
┌─────────────────────────────────────────────────────────────────┐
│ ! Tuts di luar rentang keyboard (tombol Octave ditekan?)  KALIBRASI ULANG │
└─────────────────────────────────────────────────────────────────┘
```
(The button text is not uppercase; the drawing only marks it.)

- Text `kb_out_of_range`: `Tuts di luar rentang keyboard (tombol Octave ditekan?)`.
  Action label `kb_recalibrate` `Kalibrasi ulang`.
- Kind **WARN** (new, 3.3): leading `!` and 1 dp border in `tertiary` `#FFB35E`.
  - Why not ERROR (red): nothing failed; the song keeps going. Why not OK (green ✓): it asks the
    user to check something.
- When: the first note-on outside the calibrated range **per song load** (a rebuild after a
  recalibration resets it). Not shown without a calibrated range.
- Visible **8 s** (toasts with an action), then it hides itself.
  - Why longer: during play the hands are on the keyboard; 2.5 s is too short to reach the phone.
- Tap on `Kalibrasi ulang`: the toast closes, playback **pauses**, the app opens the Devices
  screen with the **manual calibration dialog already open** (1.1). Back from the Devices screen
  returns to the paused Player, which rebuilds from the new range (plan).
- No change on the stage: the out-of-range key is not on the on-screen keyboard (the roll range
  never exceeds the keyboard range), so the toast is the only feedback.

### 3.3 Toast component: minimal addition
The current `ui/common/Toast.kt` has no action and only `OK` / `ERROR`. Add:

```kotlin
enum class ToastKind { OK, WARN, ERROR }

data class ToastMessage(
    val text: String,
    val kind: ToastKind = ToastKind.OK,
    val actionLabel: String? = null,
    val actionId: String? = null,   // e.g. "recalibrate"; the screen maps it to navigation
)

@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier, onAction: (String) -> Unit = {})
```
- Why an id and not a lambda: the toast is sent from the `PlayerViewModel` through a channel; the
  ViewModel must not hold navigation lambdas. `PlayerScreen` maps `"recalibrate"` to
  `onOpenDevices(calibrate = true)`.

Look:
| Part | Without action (unchanged) | With action |
|---|---|---|
| Border / prefix colour | OK `ok`, ERROR `error`, WARN `tertiary` | same |
| Prefix | `✓ ` (OK), `! ` (WARN, ERROR), bold | same |
| Padding | 16 dp × 10 dp | start 16 dp, end `Dimens.toastActionPaddingEnd` 8 dp, vertical `Dimens.toastActionPaddingV` 4 dp |
| Layout | `Row` | `Row(verticalAlignment = CenterVertically)`: prefix · text `weight(1f, fill = false)` · 12 dp (`space3`) · `TextButton` (content `primary`, `labelLarge`, height 40 dp, touch 48 dp) |
| Duration | OK 2.5 s, ERROR 5 s, WARN 5 s | 8 s, any kind |
| Tap on the action | — | calls `onAction(actionId)`, then dismisses |

- Width: max 560 dp (unchanged). On a 640 dp landscape phone the text wraps to 2 lines before the
  button shrinks; the button always stays one line.

---

## 4. UI text (Indonesian, new strings)
Key names follow the existing `strings.xml` style.

| Key | Text |
|---|---|
| `kb_cal_title` | Kalibrasi keyboard |
| `kb_cal_step1` | Tekan tuts paling kiri (nada terendah) di keyboard. |
| `kb_cal_step2` | Sekarang tekan tuts paling kanan (nada tertinggi). |
| `kb_cal_lowest` | Tuts paling kiri |
| `kb_cal_highest` | Tuts paling kanan |
| `kb_cal_waiting` | menunggu… |
| `kb_cal_octave_hint` | Pastikan tombol Octave / Transpose di keyboard dalam posisi normal. |
| `kb_cal_skip` | Lewati |
| `kb_cal_retry` | Ulangi |
| `kb_range` | %1$s – %2$s · %3$d tuts |
| `kb_cal_result_body` | Nada di luar rentang ini akan dipindah oktaf saat latihan. |
| `kb_cal_unusual` | Ukuran tidak umum — yakin? Biasanya 49, 61, 76 atau 88 tuts. Mungkin tuts di sebelahnya yang tertekan. |
| `kb_cal_too_few` | Terlalu sedikit. Minimal 13 tuts (satu oktaf). Tekan tuts paling kiri lalu tuts paling kanan di keyboard. |
| `kb_range_row` | Rentang: %s |
| `kb_range_none` | Rentang belum dikalibrasi |
| `kb_calibrate` | Kalibrasi |
| `kb_recalibrate` | Kalibrasi ulang |
| `kb_fold_toast` | %1$d nada dipindah oktaf agar muat di keyboard %2$d tuts |
| `kb_out_of_range` | Tuts di luar rentang keyboard (tombol Octave ditekan?) |

Reused: `cancel` (Batal), `save` (Simpan), `devices_lost` (Keyboard terputus.).
- `–` in `kb_range` is an en dash with spaces; `·` is the middle dot used everywhere in the app.
- `Ulangi` already exists as an editor tooltip (Redo). Keep `kb_cal_retry` separate: same word,
  different meaning in another place.

---

## 5. Files
| File | Status |
|---|---|
| `docs/design/keyboard-range.md` | new (this spec) |
| `app/src/main/java/com/fewz/midiplayer/ui/theme/Dimens.kt` | added "Keyboard range" block: `calStripHeight` 28 dp, `calStepRowHeight` 40 dp, `calStepBadge` 24 dp, `calWarnIcon` 18 dp, `toastActionPaddingV` 4 dp, `toastActionPaddingEnd` 8 dp |
| `app/src/main/java/com/fewz/midiplayer/ui/theme/Color.kt` | added `MidiPlayerAlpha.OUT_OF_RANGE = 0.25f` |
| Colours | none new: `userKey*`, `wrong*`, `tertiary`, `ok`, `error`, `primary`, `outline` are reused |
| Icons | `Icons.Outlined.Check`, `WarningAmber`, `ErrorOutline` (all in `material-icons-extended`, already a dependency) |

Engineer-side (not designer files), listed so nothing is missed: `ui/common/DialogFrame.kt`
(moved from `EditorDialogs.kt`), `ui/common/Toast.kt` (3.3), `ui/devices/CalibrationDialog.kt`,
`DevicesScreen` (range row, auto-open), a Devices route argument `calibrate`, `PlayerScreen`
(`onAction`), `strings.xml` (4).

---

## 6. Open decisions (for the manager)
1. **Manual dialog has `Batal`, not `Lewati`.** In a recalibration, "skip" would silently erase a
   good range. Recommended. Alternative: show `Lewati` everywhere (as the plan's wording), which
   then means "reset to full range".
2. **Back = postpone (ask again next app session), `Lewati` = never ask again.** The plan only
   defines `Lewati`. Recommended, because Back is often pressed by reflex.
3. **Auto-open only on the Devices screen**, at most once per session per keyboard; a keyboard
   plugged in during play is not interrupted.
4. **The toast action opens the calibration dialog directly**, not just the Devices screen. One
   tap less; needs a `calibrate` route argument. Fallback: open Devices only (the card's
   `Kalibrasi ulang` is right there).
5. **Out-of-range toast stays 8 s** (toasts with an action), longer than the base 2.5 / 5 s.
6. **300 ms chord guard in step 1** (1.6). Not in the plan; prevents a two-finger press from
   finishing the calibration by itself.
7. **88-key overview strip**: included because it makes a wrong key or an Octave shift visible.
   Cheap to drop (the step rows and the result line work alone).
8. **Possible extra check, not designed**: a range that starts or ends on a black key is almost
   certainly a mistake (no keyboard ends on a black key). Could reuse the unusual-size warning
   with its own text, e.g. `Ujung keyboard biasanya tuts putih — yakin?`. Needs a plan decision
   (it belongs in `CalibrationMath`).
