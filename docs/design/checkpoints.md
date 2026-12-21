# Checkpoints + loop: design

Plan: `docs/plans/checkpoints.md`. Matches `android-midi-player.md` (dark, chips, row 2 = 40 dp).

## Colour
- Checkpoint colour = `dirty` amber `#ffb35e` (`MidiPlayerColors.checkpoint`).
  - Why: the slider is accent blue, hands are green/blue; amber is the only palette colour that
    reads as "a mark" without meaning a hand.
- Marker label text: `onDirty` `#1d1206`.

## Row 2 (left to right)
`[Play] 0:32 [🚩+] ──●──1──2────3── 3:10 [🚩 3 ▾] [⟳ Loop]`

- **Add button** `[🚩+]`: `IconButton`, icon `Icons.Outlined.OutlinedFlag` (24 dp, onSurface).
  Tooltip "Tambah checkpoint". Disabled when the song is not ready or 20 checkpoints exist.
- **Markers** on the slider (inside the 40 dp row, no extra height):
  - A tick 2 dp × 10 dp in amber, centred on the track at the checkpoint's position.
  - Above the tick, a label pill 16 dp high, min width 16 dp, radius 4 dp, amber fill, number in
    `labelSmall` tabular, `onDirty`. Pill bottom sits 2 dp above the track.
  - Touch target: 40 dp wide × full row height, centred on the tick.
  - Markers closer than 40 dp (centre to centre) merge into one pill "2–4" at the middle of the group;
    tapping it opens the checkpoint menu.
  - The thumb is drawn on top of the markers.
- **Checkpoint chip** `[🚩 3 ▾]`: `AssistChip` like the speed chip, leading `Icons.Outlined.Flag`
  18 dp in amber, label = count. Hidden when there are none (the add button is enough then).
  - Menu (`DropdownMenu`, width 240 dp): one row per checkpoint, 48 dp high:
    `[amber pill n]  m:ss   ……   [× IconButton]`. Tap row = jump. × deletes (no confirmation, a toast
    says "Checkpoint dihapus"). Last row: "Hapus semua" in `error` colour, with a divider above.
- **Loop chip** `[⟳ Loop]`: `FilterChip` like "Tunggu", leading `Icons.Outlined.Repeat`.
  Disabled (alpha DISABLED) with no checkpoints; tooltip "Tambah checkpoint dulu" then.
  Selected = loop on.

## Active loop section
- While loop is on, the slider track between section start and end is overlaid with amber at 35 %
  alpha, 4 dp high (same as the track), so the user sees what repeats.

## Toasts (OK kind)
- "Checkpoint 3 · 1:10" · "Checkpoint sudah ada di sini" (WARN) · "Maksimal 20 checkpoint" (WARN)
  · "Checkpoint dihapus" · "Semua checkpoint dihapus" · "Loop: 0:32 – 1:10".
