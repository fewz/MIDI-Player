# Keyboard range: calibration + octave folding

Status: **approved 2026-12-21**, all recommendations accepted (Open questions: 1 yes, 2 not now,
3 fitted to the song within the keyboard).

## Goal
- Practise every song on a keyboard with fewer than 88 keys (for example 61 keys = C2..C7).
- Today, **wait mode gets stuck forever** on a note the keyboard does not have
  (`PracticeEngine.update` waits until every pitch of the chord is held).
- The app learns the keyboard's range by **calibration**: the first time a keyboard is connected,
  the user presses its lowest and its highest key.
- During practice, notes outside that range are **moved by whole octaves** until they fit
  ("octave folding"). The `.mid` file is never changed.

## Scope

### In
- Calibration dialog on the Devices screen: shown automatically on the first connection of a keyboard,
  and available again later ("Kalibrasi ulang").
- The range is remembered per keyboard.
- Player: a practice copy of the song with folded notes, when a calibrated keyboard is connected.
- A toast when notes were folded ("12 nada dipindah oktaf agar muat di keyboard 61 tuts").
- A hint when the keyboard sends a note outside its calibrated range (Octave button pressed?),
  offering recalibration.

### Out (not in this change)
- Option "the app plays out-of-range notes instead of folding them" (see Open questions, item 2).
- A manual range picker (49 / 61 / 76 / 88). Calibration covers it, and "Lewati" leaves the full range.
- The editor: it keeps showing and saving the real pitches.

## Approach (and why)

### Calibration: press the lowest key, then the highest
- Why calibration and not a size picker: MIDI has no message for "how many keys". Pressing the two
  end keys also captures the Octave/Transpose state the keyboard is in, so the range matches the notes
  the keyboard really sends.
- Flow (dialog, on the Devices screen):
  1. "Tekan tuts paling kiri" → the app shows the note it got (for example "C2").
  2. "Tekan tuts paling kanan" → "C7".
  3. Result: "C2 – C7 · 61 tuts", buttons **Simpan** / **Ulangi**.
- Rules:
  - Only note-on events count; the same pitch pressed again in step 2 is ignored.
  - The two pitches are sorted (min/max), so pressing the right key first is harmless.
  - A sanity check: if the key count is not a common size (25, 32, 37, 49, 61, 73, 76, 88), the result
    shows a warning "Ukuran tidak umum — yakin?". It still lets the user save, because unusual
    keyboards exist. Why warn: one wrong key (a neighbouring key) is the most likely mistake.
  - The same warning also shows when the lowest or highest key is a black key (almost surely a
    wrong press); still savable. (Added 2026-12-21, from the design review.)
  - Fewer than 13 keys is refused (folding needs at least one full octave).
- "Lewati" (skip) is always possible: the keyboard is then treated as full range (no folding), and the
  dialog does not come back on its own; the Devices card shows "Rentang belum dikalibrasi · Kalibrasi".
  Why: someone with an 88-key piano should not be forced through it.
- Only for keyboards that send notes (`hasInput`); an output-only device never gets the dialog.

### Where the range is stored
- `SharedPreferences("keyboards")`, key = the keyboard's **name** (`KeyboardDevice.name`), value =
  `lo,hi` or `skipped`.
- Why the name and not the id: a USB device id changes with every plug-in; the name is stable.
  Weakness: two identical keyboards share one entry, which is fine (same range).

### Octave folding (pure Kotlin, unit-tested)
- New `practice/RangeFold.kt`: `fold(notes, range): FoldResult(notes, movedCount)`.
- A note below the range moves up by 12 until it fits; above, down by 12.
- After folding, two notes of the **same hand** and the same pitch that overlap in time are merged
  (earlier start, later end). Why: folding A1 onto A2 while A2 already sounds would draw two notes on
  one key and send a double note-on.
- Notes of different hands on the same pitch are kept; the engine already compares pitch sets.
- Everything is folded (both hands), not only the user's hand. Why: what you see falling is what you
  hear and what you play; the on-screen keyboard stays within the physical one.

### Player
- On load, and when the keyboard or its range changes: if a calibrated keyboard is connected, the
  player builds the `PracticeEngine`, the roll range and the note source from the folded copy;
  otherwise from the real notes (as today).
- If the keyboard changes while playing: pause first, then rebuild. Why: swapping the notes under a
  running clock would cut notes and confuse wait mode.
- Roll range: `PitchRange.fit(folded notes)` as today (fitted to the song, at least 4 octaves), but
  never wider than the keyboard range. Why: a song using two octaves keeps big, readable notes; and
  no key is shown that the user does not have (see Open questions, item 3).
- Out-of-range input: a note-on outside the calibrated range → a toast once per song
  "Tuts di luar rentang (Octave ditekan?) — Kalibrasi ulang" with an action that opens the Devices
  screen. The range is not changed silently, because the folding would jump mid-song.

## Parts and how they connect

```
MidiController.state.connected ──┐
                                 ├─► KeyboardRanges (prefs, by name) ──► range: PitchRange?
Devices screen ─ CalibrationDialog ┘        ▲
     (listens to midi.input)                │ save / skip
                                            │
PlayerViewModel.load / on change ── range ──► RangeFold.fold(notes) ──► PracticeEngine
                                                               └────► roll range + note source
```

- `data/KeyboardRanges.kt` (new): read/write the range by name; a `StateFlow` of the connected
  keyboard's range, so the player reacts to changes.
- `practice/CalibrationMath.kt` (new, pure): sort two pitches, key count, "common size?" check,
  note names for the dialog.
- `practice/RangeFold.kt` (new, pure).
- `ui/devices/CalibrationDialog.kt` (new) + changes to `DevicesScreen` / `DevicesViewModel`.
- `ui/player/PlayerViewModel.kt`: folding on load and on range change, toast, out-of-range hint.

## Design needed?
Yes, small: the designer writes `docs/design/keyboard-range.md` with
- the calibration dialog (3 states: lowest key, highest key, result; the "unusual size" warning),
- the range row on the connected-keyboard card ("C2 – C7 · 61 tuts · Kalibrasi ulang"),
- the two toasts' texts.

## Steps (in order)
1. **Design spec** (designer): `docs/design/keyboard-range.md`.
2. **Pure logic + tests** (engineer): `CalibrationMath`, `RangeFold`.
   - Tests: folding below/above, notes already in range unchanged, same-hand merge, different hands
     kept, moved count, range of exactly 13 keys, sizes check, swapped presses.
3. **Storage**: `KeyboardRanges` + tests (Robolectric is not used here, so keep the parsing of the
   stored `lo,hi` text in a pure function and test that).
4. **Calibration dialog** on the Devices screen: auto-open on first connection, "Kalibrasi ulang",
   "Lewati".
5. **Player integration**: folded copy, pause-and-rebuild on change, folding toast, out-of-range hint.
6. **Checks**: `.\gradlew.bat :midi-core:test :app:testDebugUnitTest`, `:app:lintDebug`,
   `:app:assembleDebug`.
7. **User tests on the phone**: calibration with the real 61-key keyboard, a song with notes below
   C2 / above C7 in wait mode, pressing the Octave button after calibrating.

## Risks
- **Octave button after calibrating**: the stored range is then off by an octave. Mitigation: the
  out-of-range hint + "Kalibrasi ulang". Notes inside the range but shifted cannot be detected.
- **Wrong key pressed during calibration**: mitigated by showing the note names and the size
  warning before saving.
- **Folding changes the music**: a low bass folded up can collide with the left-hand chord and sound
  muddy. Acceptable for practice; the toast says how many notes moved.
- **Wide songs**: a song spanning more than the keyboard (for example 6 octaves on a 5-octave
  keyboard) gets many folded notes; still playable, but different from the original.
- Not verifiable by agents: the real keyboard, how the dialog feels, sound.

## Open questions (for the user)
1. **Skip = full range, and don't ask again for this keyboard?**
   Recommendation: yes (an 88-key piano owner should not be nagged).
2. **Also offer "the app plays out-of-range notes" (no folding)?**
   Recommendation: not now. It needs per-note "who plays this" in the engine and shading of missing
   keys; folding already fixes the stuck wait mode. Add it later if folding sounds wrong too often.
3. **Roll range: fitted to the song (within the keyboard), or always the whole keyboard?**
   Recommendation: fitted. Whole keyboard matches the physical keys 1:1, but makes notes ~40 % thinner
   on a 61-key range for a song that uses only 2 octaves.

## Progress (2026-12-21)
- [x] 1. Design spec (`docs/design/keyboard-range.md`)
- [x] 2. Pure logic + tests (`RangeFold`, `CalibrationMath`)
- [x] 3. Storage (`data/KeyboardRanges.kt` + codec tests)
- [x] 4. Calibration dialog on the Devices screen
- [x] 5. Player integration
- [x] 6. Checks: 248 tests pass, lint passes, assembleDebug passes
- [ ] 7. User tests on the phone
