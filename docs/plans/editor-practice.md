# Practise in the editor (hands + wait mode)

Status: **approved 2026-12-21** as written (edit pauses + Play continues; no speed in the editor; checkpoints committed first). Implemented.

## Goal
- In the editor, the user can practise the song with the keyboard, the same way as in the player:
  choose the hand (Kanan / Kiri / Kedua tangan / Dengarkan) and turn on "Tunggu" (wait mode).
- When they hear or play a wrong note, they fix it right there, then carry on practising, without
  leaving to the player and coming back.

## What exists today
- The editor already has Play/Pause: it plays **all** notes (`UserHands.NONE`, no wait mode), and
  ignores the keyboard's input (`midi.input` is not collected in `EditorViewModel`).
- Editing is refused while playing (`canEdit` = not playing); a scroll on the canvas pauses.
- The player has the hand chip + menu and the "Tunggu" chip in `PlayerControls.kt`, inline (not
  reusable as they are).

## Scope

### In
- Editor toolbar: **hand chip** (same menu as the player) and **"Tunggu" chip**, next to Play.
- Play in the editor uses the hand choice:
  - notes of the user's hand are not played by the app, the keys light as in the player
    (expected / correct / wrong colours);
  - the app's hand sounds through the keyboard ("Kirim suara") or the phone, as in the player.
- Wait mode: the song stops at each chord of the user's hand until it is pressed; "Tekan: E4 · G4"
  pill after 1 s, as in the player.
- Notes of the hand the user does not play are dimmed, as in the player (`PracticeLook.noteAlpha`).
- The hand choice is shared with the player (`lastHandChoice` of the song): choose "Kanan" in the
  editor, the player opens with "Kanan" too, and the other way round.
- **Editing during practice** (see decision 1).

### Out
- Speed (tempo %) in the editor: see open question 2.
- Checkpoints and loop in the editor (the player has them; the editor's ruler is different).
- Octave folding (keyboard range) in the editor: the editor shows and edits the real notes; folding
  them would mean editing notes that are not the ones in the file.

## Decisions (and why)

### 1. Editing while practising: an edit pauses, Play continues  (recommended)
- Any edit action (tap/drag on a note, a toolbar button like Hapus, Ganti tangan, Nudge) **pauses
  first and then does the edit**, in one touch. Play (or the keyboard) continues from the playhead
  with the edited notes.
- Why not edit while the notes keep falling:
  - a note moves under the finger while you try to grab it, so drags would miss or hit the wrong note;
  - the practice engine and the phone sound are built from the notes at Play; every edit would mean
    rebuilding both mid-song (the phone sound needs a new temp `.mid`, ~100-300 ms gap).
- In wait mode the song is already standing still while it waits, so this feels like "edit while
  playing": you play, it stops at a chord, you see the note is wrong, you drag it, you press Play.
- Compared to today: today you must press Pause and then edit (two touches, and the first touch on
  a note is ignored). After: one touch.

### 2. Reuse the player's chips, not a copy
- Move the hand chip + menu and the "Tunggu" chip out of `PlayerControls.kt` into one shared file
  (`ui/common/PracticeChips.kt`), used by the player and the editor.
- Why: same look and same texts in both screens, and a fix in one is a fix in both.
- In the editor toolbar, which is already full on a phone, the chips are **compact below 780 dp**:
  icon only (hand colour swatch / hourglass), the label in the tooltip and the menu.

### 3. Playback logic in the editor: shared engine, own clock loop
- The editor keeps its own `onFrame`, but now with the player's steps: `PracticeEngine` with the hand
  and wait mode, the engine's time holds the clock while waiting, keyboard input goes to the engine,
  app notes only for the phone sound (`notes.filter { !hands.plays(it.hand) }`).
- Key colours: the editor switches from its own `KeyLit` to the player's `KeyState` + `keyPaintOf`,
  so the colours are exactly the player's.
- Why not one shared "practice session" class for both view models: it is the cleaner end state, but it
  means rewriting `PlayerViewModel` (including the uncommitted checkpoint/loop code) in the same
  change. The editor copy is ~80 lines; a shared class can come later once both work.

### 4. Designer: not needed
- No new screen and no new look: existing chips placed in an existing toolbar. The compact rule
  (decision 2) is the only layout choice and is written here.

## Main parts and how they connect
- `ui/common/PracticeChips.kt` (new): `HandChip(hands, compact, onHands)`, `WaitChip(on, allowed,
  tip, compact, onWait)`; `PlayerControls` calls them instead of its inline code.
- `EditorViewModel`:
  - state `hands`, `waitMode` in `EditorUi`; `setHands`, `setWaitMode` (rules as the player:
    wait needs a keyboard and a hand; keyboard lost -> wait off);
  - collects `midi.input` -> `engine.noteOn/noteOff`;
  - `play()` builds the engine with hands/wait; phone sound only for the app's notes;
  - `onFrame` follows the engine's time while waiting; publishes `KeyState` keys and the wait pill;
  - edits while playing: `edit { }` and `beginGesture()` call `pause()` first instead of refusing.
- `EditorGestures`: a touch on a note while playing becomes an edit (pause + select/drag) instead of
  being ignored.
- `EditorToolbar`: the two chips next to Play; edit buttons enabled while playing.
- `EditorScreen`: `keyPaintOf`, note dimming, "Tekan:" pill.
- `strings.xml`: no new texts expected (reuses the player's).

## Steps (in order)
1. Commit the current checkpoint work first (it is uncommitted and touches `PlayerControls` /
   `PlayerViewModel`), so this change has a clean base. **Needs your OK.**
2. Extract `PracticeChips.kt`; player uses it; check the player looks the same.
3. Editor view model: hands, wait mode, keyboard input, engine-driven clock + unit tests
   (pause-on-edit, wait holds the clock, hand choice saved).
4. Editor UI: chips in the toolbar (compact rule), key colours, dimming, "Tekan:" pill, gestures
   during play.
5. Checks: `:midi-core:test :app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`.
6. You test on the phone (keyboard, sound, wait mode, how editing during practice feels).

## Risks
- Toolbar space on a narrow phone: even compact, two more buttons. If it does not fit, the "Pilih
  semua"/"Potong" buttons already go to the ⋮ menu below 780 dp; the chips could too.
- Gestures: today a touch during play is ignored or scrolls; changing that may make an accidental
  touch pause the practice. Mitigation: only a tap/drag **on a note** pauses; a touch on empty space
  while playing stays a scroll.
- Phone sound after an edit: the temp `.mid` is rebuilt at the next Play (short delay before sound).
- Agents cannot test the keyboard, sound or the feel of the gestures; you test those on the phone.

## Open questions
1. Editing during practice: is "edit pauses, Play continues" (decision 1) what you meant by "play
   sambil edit", or do you want the notes to keep falling while you edit?
2. Speed (tempo %) in the editor as well? Useful to practise a hard bar slowly while fixing it;
   costs one more chip in a full toolbar. Recommendation: not now.
3. Commit the checkpoint work first (step 1)?
