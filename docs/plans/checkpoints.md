# Checkpoints in the player

Status: **approved 2026-12-21** with changes: lead-in 2 s, storage **per version**, seek-bar markers
(+ menu), **A-B loop included**, keyboard-range committed first.

## Goal
- While practising, the user marks places in the song ("checkpoints"), as many as they want.
- One tap on a checkpoint jumps there, so a hard passage can be repeated without dragging the
  seek bar every time.
- Checkpoints are kept when the song is closed and opened again.

## Scope

### In
- "Add checkpoint" button in the player (row 2, next to Play): adds one at the current time.
- Markers on the seek bar, numbered 1, 2, 3… in time order. Tap a marker = jump there.
- A "Checkpoint" menu (dropdown) listing all of them: `1 · 0:32`, `2 · 1:10` …
  tap = jump, × = delete, plus "Hapus semua".
- Stored per song in `song.json`.

### Out (not in this change)
- Names/labels for checkpoints (only number + time).
- Checkpoints in the editor, or written into the `.mid` file (MIDITranscriptor would not read them).
- Jumping with a MIDI pedal or a keyboard key.

## Approach (and why)

### Adding
- Adds at the **current hit-line time** (`vm.time`), playing or paused.
  - Why: the user hears the spot and taps; no extra dialog that would stop practice.
- A new checkpoint within **1 s** of an existing one is not added (toast "Checkpoint sudah ada di
  sini"). Why: prevents double taps and markers on top of each other.
- Limit **20** per song. Why: more markers than that cannot be told apart on a phone-width seek bar.
- Toast after adding: "Checkpoint 3 · 1:10".

### Jumping
- Jumps to **checkpoint − 2 s lead-in** (clamped at 0). Why: jumping exactly onto the note puts it at
  the hit line immediately, with no time to prepare the hands; the lead-in lets the notes fall in first.
  The lead-in is a constant (`Checkpoints.LEAD_IN_S`) so it is easy to tune after testing on the phone.
- Play/pause state is kept: playing → keeps playing from there; paused → stays paused there.
  Why: the same rule the seek bar already follows; the user decides when to start.
- Uses the existing `seekTo()`, so wait mode, sounding notes (all-notes-off) and the phone audio
  fallback already behave correctly.

### Showing them
- **Seek-bar markers**: a small numbered flag above the slider track at each checkpoint's position.
  - Touch area 40 dp wide (the flag itself smaller). Markers closer than the touch width are merged
    into one group marker ("2–3"); tapping a group opens the menu. Why: tiny overlapping targets are
    unusable on a phone.
- **Checkpoint menu** (chip in row 2, after the duration text, showing the count, e.g. `🚩 3`):
  the full list, always usable even when markers are crowded; also the only place to delete.
  - Why both: markers give one-tap jumps (what you asked for); the menu gives management and a
    fallback. Delete is not on the markers (long-press is hidden and easy to trigger by accident).

### Silent lead-in (changed after the phone test, 2026-12-21)
- The 2 s before a checkpoint are **empty**: after a jump or a loop restart, notes starting before the
  checkpoint are hidden, not played (keyboard or phone sound) and not waited for. Only the notes from
  the checkpoint on fall in. Why: playing the end of the previous section during the lead-in was confusing.
- `PracticeEngine.seek(time, quietBefore)`, `RollStyle.hideBefore`, `PlayerViewModel.quietBefore`;
  the phone sound waits paused at the checkpoint until the clock reaches it.
- A manual seek/scrub ends the lead-in (all notes again).

### Loop (added after approval)
- A **Loop** toggle chip in row 2 (enabled when the song has at least one checkpoint).
- With loop on, the **section** is from a checkpoint A to the next checkpoint B (or to the song end
  after the last checkpoint; from 0 to the first checkpoint before it). Reaching B jumps back to
  A − 2 s lead-in and keeps playing.
- The active section is remembered (`loopFrom`), not recomputed from the clock on every loop, because
  the lead-in puts the clock *before* A, inside the previous section.
- The section is set: when loop is switched on (the section the hit line is in), when jumping to a
  checkpoint (that checkpoint's section), on a manual seek/scrub (the section the clock lands in), and
  when a checkpoint is added inside the current section before the clock (the section moves to the new
  one, so adding a checkpoint while looping never jumps back at once).
- Loop on keeps the song from finishing: the end of the last section loops instead.
- Not stored: loop is off each time the player opens.

### Storage
- `song.json` gets `"checkpoints": {"": [32.5, 70.1], "edit 1": [12.0]}`: key `""` = the original,
  otherwise the version name; seconds, sorted. Missing field = none, so old songs keep loading.
- **Per version** (your choice). Consequences handled:
  - "Save as" in the editor copies the checkpoints of the file it was opened from to the new version
    (otherwise editing would lose them).
  - Deleting a version deletes its checkpoints. Version names are matched case-insensitively, as files are.
  - Times past the end of the song are hidden (not deleted).
- Saved right after each add/delete (small file, atomic write already exists in `Library`).

## Main parts and how they connect

| Part | File | What |
|---|---|---|
| Pure logic | `app/.../practice/Checkpoints.kt` (new) | add (dedupe 1 s, limit 20, sorted), remove, jump target with lead-in, grouping of close markers. No Android → unit-tested. |
| Storage | `data/Library.kt` | `Meta.checkpoints`, `setCheckpoints(id, list)`, read/write in `song.json`; `SongEntry` exposes them. |
| View model | `ui/player/PlayerViewModel.kt` | `PlayerState.checkpoints`; `addCheckpoint()`, `removeCheckpoint(i)`, `clearCheckpoints()`, `jumpToCheckpoint(i)`; loads them in `load()`, saves on IO dispatcher. |
| UI | `ui/player/PlayerControls.kt` | add button, markers over the slider, checkpoint chip + dropdown. |
| Look | `docs/design/checkpoints.md`, `ui/theme/Dimens.kt`, `Color.kt` | marker colour/size, icon (designer). |
| Texts | `res/values/strings.xml` | Indonesian labels and toasts. |

Flow: button → `vm.addCheckpoint()` → `Checkpoints.add()` → state updated → `library.setCheckpoints()`.
Marker/menu tap → `vm.jumpToCheckpoint(i)` → `seekTo(Checkpoints.jumpTarget(t))`.

## Order of the steps
1. Designer: short spec `docs/design/checkpoints.md` (marker shape/colour, add button icon, chip and
   menu layout, crowded-marker grouping). Why first: it touches theme files only the designer owns.
2. Engineer: `Checkpoints.kt` + unit tests.
3. Engineer: `Library` storage + unit test (round trip, old `song.json` without the field).
4. Engineer: view model + UI, following the spec.
5. Checks: `:midi-core:test :app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`.
6. You test on the phone (see Risks).

## Risks and open questions

### Risks
- **Crowded seek bar** on a narrow phone: grouping handles it, but how it feels needs a phone test.
- **Overlay height**: markers sit inside the existing row 2 height (above the track), so the falling
  notes are not covered more than today. To verify on the phone.
- **Uncommitted work**: the keyboard-range feature is still uncommitted in the working tree, and this
  change also edits `PlayerViewModel.kt`, `PlayerControls`/`PlayerScreen`, `strings.xml`, `Dimens.kt`.
  Recommendation: commit keyboard-range first, so each feature can be reviewed and undone on its own.
- Agents cannot check: the lead-in feel, touch accuracy on markers, the look on the phone.

### Decisions (2026-12-21)
1. Lead-in 2 s. 2. Per version. 3. Markers on the seek bar + menu. 4. A-B loop included.
5. Keyboard-range committed first (`dbf3f89`).
