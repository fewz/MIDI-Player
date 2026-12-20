# Design: MIDI Player (Android)

Plan: `docs/plans/android-midi-player.md` (step 4). This spec covers the theme, the four screens
(Library, Player, Editor, Devices) and every touch gesture. The engineer writes all code; this
file fixes the look and the behaviour the user sees.

Sources it translates (MIDITranscriptor, read-only): `frontend/keyboard.js`, `frontend/falling.js`,
`frontend/style.css`, `frontend/editor.css`, `frontend/editor.html`, `docs/design/midi-editor.md`.

---

## 0. Concept

- **The same picture as MIDITranscriptor, on a phone.** Same dark stage `#0b0c10`, octave lines,
  rounded note bars, right hand green / left hand blue, white/black keyboard, blue hit line with
  glow.
  - Why: a song looks identical on the PC and on the phone; nothing new to learn, and a hand
    mistake seen in one place is recognised in the other.
- **Editing marks are white or neutral, never a hand hue** (as the web editor). Selection = white
  outline, selection box = accent blue, handles = white.
  - Why: green and blue already mean "right" and "left"; that is exactly what the user edits.
- **"You" have your own colour: violet** (`#d48bff` / `#9a52c4`, MIDITranscriptor's 4th track
  colour) for keys the user presses on the MIDI keyboard when they are not an expected note.
  - Why not the web editor's accent blue for "pressed": blue is the left hand here, and the player
    shows both at once. Violet is already in the project palette and means no hand.
- **Full screen for Player and Editor.** Landscape, system bars hidden (immersive, swipe from the
  edge to reveal), display cutout respected. The falling area gets every dp of height that the
  keyboard and one toolbar do not need.
  - Why: a phone in landscape has ~360–410 dp of height; every 48 dp bar costs ~15 % of the time
    view.
- **Material 3, dark only, no dynamic colour.** Material components (buttons, dialogs, menus,
  sliders, switches, snackbars) take their colours from a `ColorScheme` built from the web tokens.
  - Why no dynamic colour (Material You): it would recolour the accent to the wallpaper and break
    the match with MIDITranscriptor.
- Target sizes: phones 640×360 dp to 915×412 dp landscape; tablets work by stretching.

---

## 1. Theme tokens

### 1.1 Compose `ColorScheme` (`darkColorScheme(...)`)
Web token in brackets. Unlisted roles: Material defaults derived from these, never pure white.

| Role | Value | Web token / use |
|---|---|---|
| `primary` | `#5EB8FF` | `--accent`: filled buttons, slider, switch, focus, links |
| `onPrimary` | `#06121D` | text on accent buttons (as web) |
| `primaryContainer` | `#17344D` | selected tool toggle, selected segment, FAB pressed tint |
| `onPrimaryContainer` | `#CFE8FF` | |
| `secondary` | `#5EB8FF` | same as primary (one accent only, as web) |
| `onSecondary` | `#06121D` | |
| `secondaryContainer` | `#17344D` | M3 SegmentedButton / FilterChip selected container |
| `onSecondaryContainer` | `#E8E9EC` | (web `.active`: text colour + accent border) |
| `tertiary` | `#FFB35E` | `--dirty`: unsaved dot, "attention" |
| `onTertiary` | `#1D1206` | |
| `background` | `#111318` | `--bg` |
| `onBackground` | `#E8E9EC` | `--text` |
| `surface` | `#111318` | `--bg` (screen background, top app bars) |
| `onSurface` | `#E8E9EC` | `--text` |
| `surfaceVariant` | `#23272F` | |
| `onSurfaceVariant` | `#8B90A0` | `--muted`: secondary text, icons in rest state |
| `surfaceContainerLowest` | `#0B0C10` | stage (falling area) |
| `surfaceContainerLow` | `#15171D` | |
| `surfaceContainer` | `#1A1D24` | `--panel`: cards, toolbars, ruler, menus |
| `surfaceContainerHigh` | `#1A1D24` | `--panel`: dialogs (M3 AlertDialog uses this role) |
| `surfaceContainerHighest` | `#23272F` | switch track off, pressed rows |
| `outline` | `#2A2E38` | `--line`: borders, separators |
| `outlineVariant` | `#2A2E38` | `--line`: dividers |
| `error` | `#FF6B6B` | `--err` |
| `onError` | `#1D0606` | |
| `errorContainer` | `#4A1C1C` | |
| `onErrorContainer` | `#FFD6D6` | |
| `inverseSurface` / `inverseOnSurface` | `#E8E9EC` / `#111318` | (not used; toasts use the custom look in 2.6) |
| `scrim` | `#000000` | used at 55 % behind dialogs (web `::backdrop`) |

### 1.2 `MidiPlayerColors` (custom, `staticCompositionLocalOf`, one dark instance)
Everything the canvas draws, plus status colours Material has no role for.

| Token | Value | Use |
|---|---|---|
| `stage` | `#0B0C10` | falling-area fill |
| `octaveLine` | `#1A1D24` | 1 dp vertical line at every C |
| `timeGrid` | `#15171D` | 1 dp horizontal line at each major ruler tick (editor only) |
| `rightLight` / `rightDark` | `#5FD39A` / `#2F9A68` | right hand: white-key notes / black-key notes |
| `leftLight` / `leftDark` | `#5EB8FF` / `#2F7FC4` | left hand: white-key notes / black-key notes |
| `whiteKey` / `blackKey` | `#E8E9EC` / `#16181D` | idle keys |
| `keyLabel` | `#8B90A0` | `C1`…`C8` labels on the white keys |
| `hitLine` | `#5EB8FF` | 2 dp line at the keyboard top (= playhead in the editor) |
| `hitGlow` | `#5EB8FF` alpha 0.35 → 0 | 12 dp gradient above the hit line |
| `userKeyLight` / `userKeyDark` | `#D48BFF` / `#9A52C4` | key pressed on the MIDI keyboard that is not expected (free play), or tapped on screen |
| `expectRightLight` / `expectRightDark` | `#A4DEC3` / `#235943` | expected key of the user's right hand, not pressed yet (50 % mix of hand colour with the idle key) |
| `expectLeftLight` / `expectLeftDark` | `#A3D1F6` / `#234C71` | same, left hand |
| `correct` | key = hand light/dark (full) + `#FFFFFF` flash | expected key pressed: key takes the full hand colour; flash 0.55 → 0 alpha over 250 ms on the key and the note bar |
| `wrongLight` / `wrongDark` | `#FF6B6B` / `#C44A4A` | wrong key in wait mode (white / black key) |
| `selectStroke` | `#FFFFFF` | 2 dp inside stroke of selected notes |
| `selectSeparator` | `#0B0C10` | 1 dp outside stroke of selected notes |
| `selectTint` | `#FFFFFF` alpha 0.12 | drawn over the fill of selected notes |
| `ghost` | `#E8E9EC` alpha 0.35, dash 3 dp / 3 dp | original position during a drag |
| `selBoxFill` / `selBoxStroke` | `#5EB8FF` alpha 0.12 / `#5EB8FF` dash 4 dp / 3 dp | selection box |
| `handle` | `#FFFFFF` alpha 0.95, 1 dp `#0B0C10` stroke | resize handles |
| `pasteFlash` | `#FFFFFF` alpha 0.55 → 0, 400 ms ease-out | new / pasted notes |
| `dirty` | `#FFB35E` | unsaved-changes dot (= `tertiary`) |
| `ok` | `#5FD39A` | success toast border/tick, "Terhubung" dot |
| `label` | bg `#1A1D24`, border `#2A2E38`, text `#E8E9EC` | drag label, zoom pill, "Tekan:" pill |
| `scrimTop` | `#0B0C10` alpha 0.88 → 0 | gradient behind the player's overlay controls |

- `ok` equals `rightLight`. Accepted (the web app does the same, `--ok`): it is only used in UI
  chrome (toasts, "connected" dot), never on the stage.

### 1.3 Typography (Roboto, the Android `system-ui`)
Web px → sp 1:1. All numbers (times, counts, %) use `fontFeatureSettings = "tnum"` (web
`tabular-nums`) so they do not jump.

| M3 style | Size / line / weight | Use |
|---|---|---|
| `titleLarge` | 20 sp / 26 / 600, letterSpacing −0.2 | Library app bar ("MIDI**Player**", "Player" in `primary`) |
| `titleMedium` | 16 sp / 22 / 600 | dialog titles, card titles, screen titles, editor/player song title |
| `bodyLarge` | 15 sp / 22 / 400 | text field input, empty-state first line |
| `bodyMedium` | 14 sp / 20 / 400 | dialog body, list rows |
| `bodySmall` | 12 sp / 16 / 400 | hints, version meta, sub-lines |
| `labelLarge` | 14 sp / 20 / 600 | buttons |
| `labelMedium` | 13 sp / 18 / 600 | chips, tool labels, card meta (`--muted`) |
| `labelSmall` | 11 sp / 14 / 600 | badges, playhead pill, ruler labels (10 sp on the ruler) |

### 1.4 Spacing, sizes, radii
| Token | Value | Use |
|---|---|---|
| `space1`…`space6` | 4, 8, 12, 16, 20, 24 dp | all paddings and gaps |
| screen padding | 16 dp (portrait), 24 dp (landscape library) | |
| `touchMin` | 48 dp | every tappable element (`minimumInteractiveComponentSize`) |
| `toolButton` | 40×40 dp visible box inside a 48×48 dp touch area | editor toolbar |
| `barHeight` | 48 dp | editor toolbar, player control row 1 |
| `rulerWidth` | 40 dp (≥ 600 dp tall screens: 48 dp) | editor time ruler |
| shapes `extraSmall` | 4 dp | badges, pills, playhead pill |
| shapes `small` | 8 dp | buttons, tool buttons, chips, text fields, menus, toasts |
| shapes `medium` | 10 dp | song cards (web job card 10 px) |
| shapes `large` | 12 dp | dialogs, error card |
| shapes `extraLarge` | 16 dp | bottom sheet top corners |
| elevation | 0 everywhere; menus/dialogs/toasts use a 1 dp `outline` border + shadow 8 dp at 40 % black | web uses borders, not elevation tints |

### 1.5 Components (shared look)
| Component | Spec |
|---|---|
| Primary button | M3 `Button`: container `primary`, content `onPrimary`, shape 8 dp, height 40 dp, padding 16 dp horizontal |
| Secondary button | M3 `OutlinedButton`: border 1 dp `primary`, content `primary`, shape 8 dp (web `.button.secondary`) |
| Text button | M3 `TextButton`, content `primary`; destructive: content `error` |
| Tool button | 40×40 dp box, fill `background` `#111318`, 1 dp `outline` border, radius 8 dp, icon 20 dp `onSurface`. Pressed: border `primary`. Toggle on: fill `primaryContainer`, border `primary`. Disabled: whole button alpha 0.38, no ripple. Every tool button has an M3 `PlainTooltip` on long-press with its Indonesian name (section 4) |
| Chip | M3 `AssistChip`/`FilterChip`, height 32 dp (48 dp touch), radius 8 dp, border `outline`; selected: container `primaryContainer`, border `primary` |
| Card (song) | fill `surfaceContainer`, 1 dp `outline` border, radius 10 dp, padding 14 dp × 12 dp |
| Dialog | M3 `AlertDialog`: container `surfaceContainerHigh`, 1 dp `outline` border, radius 12 dp, width `min(420 dp, screen − 32 dp)`, scrim 55 % black. Buttons bottom-right: cancel = `TextButton`/outlined, confirm = primary `Button` |
| Text field | M3 `OutlinedTextField`, container transparent, border `outline` → `primary` focused → `error` invalid, radius 8 dp, text `bodyLarge` |
| Indeterminate bar | M3 `LinearProgressIndicator`, 4 dp tall, track `outline`, indicator `primary`, width 200 dp (web `.bar.indeterminate`) |
| Toast | see 2.6 |
| Icons | Material Symbols, outlined style, 20 dp in toolbars, 24 dp elsewhere. Names are listed per screen. If `material-icons-extended` is too big, copy only these vectors into `res/drawable/` (designer-owned) |

---

## 2. Screens

Navigation: `Library` → `Player` ⇄ `Editor`; `Devices` reachable from Library and Player.
Orientation: Library and Devices rotate freely; Player and Editor are `sensorLandscape`.

### 2.1 Library

#### Layout, portrait
```
┌──────────────────────────────────────┐
│ MIDIPlayer                 [🎹•]     │ top app bar 64 dp (device icon with status dot)
├──────────────────────────────────────┤
│ ┌──────────────────────────────────┐ │
│ │ Lagu ABC                      ⋮ │ │ card
│ │ 3:12 · 1520 not · 20 Des        │ │
│ │ [▶ Main]  [✎ Edit]              │ │
│ │ ──────────────────────────────── │ │
│ │ Versi editan (3)                 │ │
│ │ edit 2     20 Des 14:32   ▶ ✎ ⋮ │ │
│ │ tanpa intro 20 Des 13:05  ▶ ✎ ⋮ │ │
│ │ + 1 lainnya                      │ │
│ └──────────────────────────────────┘ │
│ ┌──────────────────────────────────┐ │
│ │ Lagu DEF · tangan ditebak     ⋮ │ │
│ │ …                                │ │
│                       [ + Impor MIDI ]│ extended FAB, 16 dp from edges
└──────────────────────────────────────┘
```

#### Layout, landscape (width ≥ 600 dp)
```
┌──────────────────────────────────────────────────────────────────────────┐
│ MIDIPlayer                                                    [🎹•]      │
├──────────────────────────────────────────────────────────────────────────┤
│ ┌───────────────────────────────┐  ┌───────────────────────────────┐     │
│ │ Lagu ABC                    ⋮ │  │ Lagu GHI                    ⋮ │     │ 2 columns,
│ │ 3:12 · 1520 not · 20 Des      │  │ …                             │     │ LazyVerticalGrid
│ │ [▶ Main] [✎ Edit]             │  │                               │     │ Adaptive(340 dp)
│ │ Versi editan (1) …            │  │                               │     │
│ └───────────────────────────────┘  └───────────────────────────────┘     │
│                                                       [ + Impor MIDI ]   │
└──────────────────────────────────────────────────────────────────────────┘
```
- Content max width 1040 dp, centred; gaps 12 dp; padding 24 dp (landscape) / 16 dp (portrait);
  bottom padding 88 dp so the FAB never covers the last card's buttons.

#### Components
| Part | Spec |
|---|---|
| App bar | M3 `TopAppBar`, container `surface`. Title "MIDI" + "Player" in `primary` (as the web header). Action: device icon button (`piano`), 24 dp, with an 8 dp status dot at its top-right: `ok` = connected, none = not connected. Tooltip `Keyboard MIDI`. Tap → Devices |
| Import | M3 `ExtendedFloatingActionButton`: icon `add`, text `Impor MIDI`, container `primary`, content `onPrimary`, radius 16 dp. Opens the system file picker (`OpenDocument`, MIME `audio/midi`, `audio/x-midi`, `application/x-midi`, plus `*/*` fallback filtered by `.mid`/`.midi`). Collapses to the icon-only FAB when the list is scrolled down (standard M3 behaviour) |
| Song card title | `titleMedium`, 1 line, ellipsis. Tap on the card body = `Main` |
| Hand-source badge | only when hands were split by pitch: text `tangan ditebak` after the title, `labelSmall`, `onSurfaceVariant`, 1 dp `outline` border, radius 4 dp, padding 1×6 dp (web `.badge`). Long-press tooltip: `Tangan dibagi di C4. Perbaiki di editor dengan "Kiri ↔ Kanan".` |
| Sub-line | `labelMedium` weight 400, `onSurfaceVariant`: `<durasi> · <n> not · <tanggal impor>` (`3:12 · 1520 not · 20 Des`; date format `d MMM`, locale `id-ID`) |
| Actions row | `[▶ Main]` primary `Button` (small: height 36 dp visual, 48 dp touch, icon `play_arrow`), `[✎ Edit]` `OutlinedButton` (icon `edit`), 8 dp gap. Both open the **original** |
| Card menu `⋮` | 48 dp icon button, top-right. Items: `Bagikan…` (icon `share`, Android share sheet), `Simpan ke…` (icon `download`, system "save to" picker, `CreateDocument`), divider, `Hapus lagu` (icon `delete`, text `error`) |
| Versions block | only if ≥ 1 version. Divider 1 dp `outline`, 8 dp above. Heading `Versi editan (N)` `bodySmall` `onSurfaceVariant`. Rows 48 dp: name (`bodyMedium` 500, ellipsis) · meta `20 Des 14:32 · 1498 not` (`bodySmall` muted, ellipsis first) · icon buttons `play_arrow` (`Main`), `edit` (`Edit`), `⋮` (`Bagikan…`, `Simpan ke…`, `Hapus versi`). Newest first; 3 shown, then text button `+ N lainnya` expands in place |
| Export file name | `<judul>.mid` for the original, `<judul> - <versi>.mid` for a version |

#### States
| State | Look |
|---|---|
| Loading (reading the library) | centred `LinearProgressIndicator` 200 dp + `Memuat lagu…` `bodyMedium` muted above it. FAB hidden |
| Empty | centred column, max width 320 dp: icon `library_music` 48 dp `onSurfaceVariant`; `Belum ada lagu.` (`bodyLarge`, `onSurface`); `Impor file .mid dari HP, misalnya hasil MIDITranscriptor.` (`bodyMedium` muted); primary `Button` `Impor MIDI`. FAB hidden (one import button only) |
| Normal | list/grid as above, newest import first |
| Importing | a placeholder card at the top: title = file name, sub-line `Mengimpor…`, indeterminate bar inside the card. FAB disabled (alpha 0.38) |
| Import done | placeholder becomes the card; its border is `primary` for 2 s (web `.selected`), list scrolls to it; toast `✓ Diimpor: "<judul>"` |
| Import error | placeholder removed; error toast (2.6) with the message: `Bukan file MIDI.` / `File tidak berisi not.` / `File terlalu besar (maks. 5 MB).` / `Gagal mengimpor: <pesan>` |
| Library read error | centred error card (as web `.ed-error-card`): title `Tidak bisa membaca daftar lagu`, message `<pesan>` muted, button `Coba lagi` |
| Delete confirm | `AlertDialog`: title `Hapus "<judul>"?`, body `File asli dan semua versi editannya ikut dihapus dan tidak bisa dikembalikan.` (versions: `Hapus versi "<nama>"?` / `Tidak bisa dikembalikan. File asli tidak ikut terhapus.`). Buttons `Batal`, `Hapus` (container `error`, content `onError`) |
| "Open with" / share into the app | app opens on Library, runs the Importing → Import done flow |

### 2.2 Player (landscape)

#### Layout (controls visible)
```
┌─────────────────────────────────────────────────────────────────────────────┐
│[←] Lagu ABC · Asli      [■ Saya: Kanan ▾][⏸ Mode tunggu][⏱ 100 %][🎹 FP-30•][✎]│ row 1, 48 dp ┐ overlay on the
│[▶]  0:42 ━━━━━━━━━━━━━━━━━●───────────────────────────────────────── 3:12   │ row 2, 40 dp ┘ stage, scrim
│                ▮                                                            │
│        ▮       ▮      ▮                                                     │
│        ▮   ▮          ▮          falling notes (the whole height above      │
│   ▮        ▮    ▮                the keyboard)                              │
│   ▮    ▮                                                                    │
│━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━│ hit line 2 dp + glow
│ keyboard (fitted to the song)                                                │ kbH
└─────────────────────────────────────────────────────────────────────────────┘
```
Controls hidden: only the stage, the keyboard and a 2 dp progress line at the very top (`primary`
alpha 0.7, width = position / duration).

#### Stage and keyboard
- Stage = whole screen inside the safe area (cutout insets), fill `stage`. The control overlay
  floats over its top; it never takes layout space.
- **Keyboard range: fitted to the song, exactly as `falling.js`:** lowest/highest note ± 2
  semitones, at least 4 octaves (48 semitones), ends moved outwards to white keys, clamped to
  A0..C8. Empty song: C3..C6.
  - Why: on a phone, 88 keys give ~15 dp white keys and ~9 dp black-note bars; fitted ranges give
    20–30 dp, readable while playing. Notes never move in the player, so the range never jumps.
- Key layout: `keyLayout()` from `keyboard.js` in dp (white keys equal width, black keys 0.6 ×
  white width, centred on the boundary, 62 % of keyboard height).
- Keyboard height `kbH = clamp(56 dp, whiteKeyWidth × 5.5, 110 dp)`, and never more than 28 % of
  the stage height.
- `C` labels (`C1`…`C8`): `keyLabel`, size `min(11 sp, whiteKeyWidth × 0.5)`, centred, baseline
  6 dp above the keyboard bottom, only when the white key is > 14 dp.
- Notes: as `falling.js` in dp — x pad `max(1 dp, keyW × 0.08)`, corner radius
  `min(4 dp, keyW / 4)`, 1 dp gap at the top, white-key notes drawn first, black-key notes on top,
  clipped at the hit line, minimum drawn height 3 dp.
- Hit line 2 dp `hitLine` at the keyboard top; glow 12 dp above it (`hitGlow`); octave lines.
- Time window: default **3 s** visible (as the preview), pinch range **1–10 s**, kept per song
  for the session.
- Practice dimming: when the user plays exactly one hand (`Saya: Kanan` or `Saya: Kiri`), the
  notes of the hand the app plays are drawn at **50 % alpha**; the user's own hand stays full.
  Both hands full for `Dua tangan` and `Dengarkan`.
  - Why: the eye has to find its own notes fast; the other hand stays visible for orientation.

#### Key colours (priority top → bottom; the first that applies wins)
| Situation | White key | Black key |
|---|---|---|
| Wait mode: wrong key held | `wrongLight` | `wrongDark` |
| Expected key (user's hand) and held | hand light (+ white flash 250 ms at press) | hand dark (+ flash) |
| Expected key (user's hand), not held | `expect…Light` of the hand | `expect…Dark` of the hand |
| Key held by the user, nothing expected there | `userKeyLight` | `userKeyDark` |
| Note sounding, played by the app | hand light | hand dark (as preview) |
| Idle | `whiteKey` | `blackKey` |

- "Expected" = a note of the user's hand(s) that is sounding now (normal mode) or the chord the
  song waits for (wait mode).
- Outside wait mode a wrong key is just violet (`userKey`), never red: red is only used when the
  song is stopped for the user.

#### Overlay controls
Overlay fill: `scrimTop` gradient from the top edge down to 112 dp (so the bar text is readable
over falling notes). 16 dp horizontal padding (plus cutout inset).

Row 1 (48 dp), left → right:
| # | Control | Spec |
|---|---|---|
| 1 | Back | icon button `arrow_back`, tooltip `Kembali` |
| 2 | Title | `titleMedium`, ellipsis, takes the free space (shrinks first) + file chip after it: `Asli` (muted, `outline` border) or the version name (`onSurface`, `primary` border), `labelSmall`, pill radius 999, padding 2×8 dp (web `.file-chip`) |
| 3 | Hand choice | `AssistChip` with leading hand swatch(es) 10×10 dp radius 2 dp: label `Saya: Kanan` (green swatch) / `Saya: Kiri` (blue) / `Saya: Dua tangan` (blue+green) / `Dengarkan` (icon `headphones`). Opens a `DropdownMenu`: `Tangan kanan` (`Aplikasi memainkan tangan kiri`), `Tangan kiri` (`Aplikasi memainkan tangan kanan`), `Dua tangan` (`Aplikasi tidak memainkan apa pun`), `Tidak ada, dengarkan saja` (`Aplikasi memainkan semuanya`). Second lines `bodySmall` muted. Selected item has a check icon |
| 4 | Wait mode | `FilterChip` `Mode tunggu`, leading icon `hourglass_empty`; selected = `primaryContainer` + `primary` border. Disabled (alpha 0.38) without a keyboard or with `Dengarkan`; tooltip then `Hubungkan keyboard dulu` / `Pilih tangan yang kamu mainkan dulu` |
| 5 | Speed | `AssistChip` icon `speed`, label `100 %` (tnum). Opens a popup (surfaceContainer, radius 8 dp, 1 dp border, width 280 dp): title `Kecepatan`, M3 `Slider` 25–150 %, steps of 5 % (25 steps), value label above; preset chips `50 %` `75 %` `100 %`; reset by tapping `100 %`. Without a keyboard and if the phone's MIDI playback cannot change speed: slider disabled + `bodySmall` muted note `Kecepatan hanya bisa diubah saat keyboard terhubung.` |
| 6 | Device | chip icon `piano`: connected → device name (max 14 chars, ellipsis) + 8 dp `ok` dot; not connected → `Tidak ada keyboard` in `onSurfaceVariant`, no dot. Tap → Devices |
| 7 | Edit | icon button `edit`, tooltip `Edit lagu ini`. Opens the same file in the Editor (playback pauses) |

- Narrow screens (< 760 dp): row 1 drops the chip labels of 4 and 6 (icon only + tooltip); title
  ellipsizes before that.

Row 2 (40 dp): play/pause icon button 48 dp (`play_arrow` / `pause`; at the end `replay`,
tooltip `Ulang dari awal`) · current time `labelMedium` tnum `onSurface` · M3 `Slider` (track
active `primary`, inactive `outline`, thumb 16 dp) taking the free width · duration `labelMedium`
tnum `onSurfaceVariant`. Times `m:ss`.

#### Auto-hide
- Controls are **visible** while: paused, at the song end, loading, a menu/popup is open, or
  within **3 s** after the last touch on the controls.
- While playing they hide after 3 s (fade 200 ms). A single tap on the stage toggles them.
- Why: the top of the stage is the farthest future (≥ 2 s away at the default window), so a
  short overlay there costs nothing; but during play the whole height should be notes.

#### Wait mode visuals
- While the song waits: the time stops with the expected notes touching the hit line; their
  keys show `expect…` colours (pale hand colour).
- After 1 s of waiting, a pill appears centred 8 dp below the top of the stage (below the
  overlay if visible): `Tekan: E4 · G4` (`label` look: panel bg, 1 dp border, radius 8 dp,
  padding 4×10 dp, `labelMedium` tnum; note names in the hand colour). Hidden as soon as the song
  moves on.
- Each correct key → full hand colour + 250 ms white flash on key and note bar. When all
  expected keys are down, the song continues (no extra effect).
- Wrong key → `wrong` red while held; nothing else (no sound, no penalty).

#### Player states
| State | Look |
|---|---|
| Loading | stage with keyboard (default range), centred `Memuat not…` `bodyMedium` muted above the 200 dp indeterminate bar. Controls visible, transport disabled |
| Error | centred error card (radius 12 dp, panel, 1 dp border, padding 20 dp, max width 420 dp): `Tidak bisa membuka lagu` (`titleMedium`) + message muted: `File tidak ditemukan. Mungkin sudah dihapus.` / `Versi "<nama>" tidak ditemukan.` / `Gagal memuat: <pesan>`. Buttons: primary `← Kembali`, outlined `Coba lagi` |
| Empty song (0 notes) | keyboard + centred `Lagu ini tidak berisi not.` muted; play, speed, wait disabled |
| Normal, paused | controls visible, play icon |
| Playing | controls auto-hide, pause icon |
| End of song | time stops at the end, controls visible, play button = `replay` |
| Keyboard disconnected during play | playback pauses, controls visible, error toast `Keyboard terputus. Pemutaran dijeda.` |
| No keyboard, sound from the phone | normal; device chip `Tidak ada keyboard`. First play of a session shows toast `Suara dari HP. Hubungkan keyboard untuk suara piano.` (once) |
| Playback sound error | error toast `Gagal memutar suara.` (web wording) |

### 2.3 Editor (landscape)

#### Layout
```
┌──────────────────────────────────────────────────────────────────────────────────┐
│[←] Lagu ABC ●        │[↶][↷]│[▶]│[☑][⊞]│[🗑][⧉][✂][📋][■⇄■]│[✥]│[💾 Simpan][⋮] │ toolbar 48 dp
│    Asli · 3 dipilih  │                                                           │ (panel, 1 dp line below)
├──────┬───────────────────────────────────────────────────────────────────────────┤
│ 0:14 │               ▮                                                           │
│ ─    │      ▮        ▮      ▮                                                    │
│ 0:13 │      ▮   ▮          ▮              falling-notes canvas                   │
│ ─    │ ▮        ▮    ▮                                                           │
│ 0:12 │ ▮    ▮                                                                    │
│[0:11.4]━━━━━━━━━━━━━━━━━━━ playhead = hit line (2 dp accent) ━━━━━━━━━━━━━━━━━━━│
│      │ keyboard                                                                  │
└──────┴───────────────────────────────────────────────────────────────────────────┘
 ruler 40 dp
```
- Below the toolbar: a row with the ruler (40 dp, `surfaceContainer`, 1 dp `outline` right edge)
  and the notes canvas (rest). No frame border or outer padding (every dp counts on a phone).
- No footer: the web footer's readout moves into the toolbar's second title line; the shortcut
  line becomes the `Bantuan gerakan` sheet.

#### Keyboard range in the editor: fitted, then only growing
- On open: the song range with a margin, ends on white keys: `lo` = the C at or below
  `lowest − 3`, `hi` = the C at or above `highest + 3`, at least 4 octaves, clamped to A0..C8.
- It **never shrinks while the editor is open**, and **grows by one octave** (towards the edge)
  after a finished edit leaves a note within 3 semitones of the edge (move, nudge, paste, add,
  pitch). During a drag, notes stop at the current edge; after the drop the range grows, so the
  next drag can go further.
- Why not the web editor's full 88 keys: on an 800 dp phone that is a 15 dp white key and a 9 dp
  black-note bar, too small for a finger. Why not the player's fit: keys must not jump under the
  finger while editing; growing only after the gesture ends keeps them still during it.
- Full 88 keys stays the rule when the screen is ≥ 1200 dp wide (tablets): white keys ≥ 22 dp.

#### Geometry
- Same note drawing, keyboard, key colours, hit line and glow as the Player.
- Default visible window **5 s**, pinch range **1–30 s** (web editor).
- The hit line is the **playhead** (paste target, play start). Its time is never < 0 and at most
  song end + 2 s.
- Time grid: 1 dp `timeGrid` across the canvas at each major ruler tick, under octave lines and
  notes.
- Notes shorter than 4 dp on screen are drawn 4 dp tall (from the start edge upward); display only.

#### Toolbar (48 dp, `surfaceContainer`, 1 dp `outline` bottom border, 8 dp side padding + cutout inset)
Groups are separated by a 1×20 dp `outline` line with 4 dp margin each side (web `.sep`).

| # | Control | Icon / look | Tooltip (Indonesian) | Disabled when (tooltip then) |
|---|---|---|---|---|
| 1 | Back | `arrow_back` icon button | `Kembali` | never |
| 2 | Title block | line 1: song title `titleMedium` 15 sp, ellipsis + 8 dp `dirty` dot when unsaved. Line 2 (`bodySmall` muted, tnum): `Asli` or version name, then ` · 3 dipilih` when ≥ 1 selected; when exactly 1 note is selected instead: `E4 · Kanan · 0:12.34 · 0.46 s` (hand word in its colour). Takes the free width, min 72 dp | — | — |
| 3 | Undo | `undo` | `Urungkan` | stack empty (`Tidak ada yang bisa diurungkan`) |
| 4 | Redo | `redo` | `Ulangi` | stack empty (`Tidak ada yang bisa diulangi`) |
| 5 | Play / pause | `play_arrow` / `pause`; while playing the button has the toggle-on look | `Putar dari garis waktu` / `Jeda` | 0 notes (`Tidak ada not untuk diputar`) |
| 6 | Multi-select | `checklist`, toggle (on = `primaryContainer` + `primary` border) | `Pilih banyak: ketuk untuk menambah/mengurangi` | never |
| 7 | Select all | `select_all` | `Pilih semua` | 0 notes |
| 8 | Delete | `delete`; pressed state border + icon `error` | `Hapus not yang dipilih` | no selection (`Pilih not dulu`) |
| 9 | Copy | `content_copy` | `Salin` | no selection |
| 10 | Cut | `content_cut` | `Potong` | no selection |
| 11 | Paste | `content_paste` | `Tempel di garis waktu` | clipboard empty (`Belum ada yang disalin`) |
| 12 | Switch hand | 56 dp wide tool button: blue swatch 10 dp, `swap_horiz` 18 dp, green swatch 10 dp (web: `■ Kiri ↔ Kanan ■`) | `Tukar tangan kiri ↔ kanan` | no selection |
| 13 | Nudge | `open_with`; opens the nudge pad (below) | `Geser sedikit` | no selection |
| 14 | Save | `OutlinedButton` 40 dp tall, icon `save` + text `Simpan` (≥ 880 dp wide; icon-only below) | original: `Simpan sebagai versi baru`; version: `Timpa versi ini` | version open and no changes (`Belum ada perubahan`) |
| 15 | More `⋮` | menu: `Simpan sebagai…` (icon `save_as`), `Bantuan gerakan` (icon `help`); below 780 dp also `Pilih semua` and `Potong` (removed from the bar) | `Lainnya` | — |

- Width check (800 dp phone): 48 + 72 + 96 + 48 + 96 + 192 + 56 + 48 + 48 + 48 + separators
  ≈ 770 dp. Below 780 dp, items 7 and 10 move into `⋮`; the title gets the space back.
- **While playing**: all tools except Play/Pause, Back and `⋮ > Bantuan gerakan` are disabled,
  and note gestures are off (two-finger scroll / pinch pause the playback first). A tap on the
  canvas pauses.
  - Why: editing a note that is sounding / falling is hard to aim and easy to get wrong.
- **While saving**: every tool disabled, Save shows a 16 dp `CircularProgressIndicator` instead
  of its icon.
- Why Save is the visible button and "Simpan sebagai…" sits in `⋮` (web: the opposite
  emphasis): on the original, `Simpan` opens the Save-as dialog (as Ctrl+S on the web), so the
  safe action is still one tap; on a version, overwriting is the frequent action. It saves
  ~130 dp of toolbar width.

#### Nudge pad
```
          [ ▲ ]
   [ ◀ ]  10 ms  [ ▶ ]
          [ ▼ ]
```
- Popup anchored under the Nudge button, right-aligned, `surfaceContainer`, 1 dp border, radius
  8 dp, padding 8 dp; four 48 dp tool buttons (`keyboard_arrow_up/left/right/down`) in a cross;
  centre label `10 ms` `labelSmall` muted.
- ◀ / ▶ = one semitone down / up. ▲ / ▼ = 10 ms later / earlier (up = later, as notes fall from
  above).
- Holding a button repeats: first repeat after 400 ms, then every 80 ms.
- Consecutive nudges are one undo step until another action happens (as the web editor).
- Stays open while the user nudges; closes on tap outside, on Back, or when the selection
  becomes empty.
- Buttons disable at the limits (0 s, A0..C8, current keyboard edge; see range rule).

#### Ruler (40 dp)
- Same tick rules as the web editor: smallest step from `[0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60]` s
  with spacing ≥ **32 dp**; minor ticks step/5 (step/2 for 0.2, 2, 15).
- Major tick 6 dp long, 1 dp, `onSurfaceVariant`; minor 3 dp, `outline`.
- Label: 10 sp tnum `onSurfaceVariant`, right-aligned 4 dp left of the ticks; `m:ss.s` when
  step < 1 s, else `m:ss`; nothing below 0 s.
- Keyboard section: empty `surfaceContainer`, except the **playhead pill** on the hit line:
  `primary` fill, `onPrimary` text 10 sp bold tnum `m:ss.s`, radius 4 dp, height 16 dp, padding
  0×4 dp, right-aligned 2 dp from the ruler edge.
- One-finger vertical drag on the ruler scrolls (same as on the canvas).

#### Note looks
| State | Look |
|---|---|
| Normal | as the Player |
| Selected | hand fill + `selectTint` + 2 dp `selectStroke` inside + 1 dp `selectSeparator` outside |
| Selected, large selection | same; handles shown only on selected notes in view (below) |
| Being dragged | selected look at the new place + `ghost` outline at the original place |
| New / pasted | selected + `pasteFlash` once |
| Sounding (editor play) | normal; key lights in hand colour |

#### Editor states
| State | Look |
|---|---|
| Loading | tools disabled; title `Memuat…`; canvas shows centred `Memuat not…` + 200 dp indeterminate bar |
| Error | canvas replaced by the error card of the Player (same messages + `Buka file asli` outlined button when a version is missing); toolbar visible but disabled except Back |
| Empty song | keyboard (C3..C6 when the song is empty) and grid as usual; centred two lines `bodyMedium` muted: `Belum ada not.` / `Ketuk dua kali di area ini untuk menambah not.` |
| Normal | as above |
| Unsaved changes | 8 dp `dirty` dot after the title |

#### Save-as dialog (from `Simpan` on the original, or `⋮ > Simpan sebagai…`)
```
Simpan sebagai versi baru
File asli tidak berubah.
[ edit 2                                  ]
Huruf, angka, spasi, - dan _ · maks. 60 karakter
Nama "edit 1" sudah dipakai. Pilih nama lain.        (only when needed)
                                     [Batal] [Simpan]
```
- Exactly the web dialog's text and rules. Field autofocused, text selected; default `edit N`
  (first free N). IME action `Done` = Simpan.
- Landscape keyboard: the field uses `imeOptions` `flagNoExtractUi` (no full-screen text editor)
  and the dialog sits at the top of the screen so field, hint, error and buttons stay above the
  soft keyboard.
- Validation live on each change; Simpan disabled while invalid; field border `error` when invalid:
  | Case | Message |
  |---|---|
  | empty / only spaces | `Nama tidak boleh kosong.` |
  | other characters (allowed: letters, digits, space, `-`, `_`) | `Hanya huruf, angka, spasi, - dan _.` |
  | > 60 characters | `Maksimal 60 karakter.` |
  | name exists (case-insensitive, trimmed) | `Nama "<nama>" sudah dipakai. Pilih nama lain.` |
  | write error | `Gagal menyimpan: <pesan>` |
- Saving: confirm text `Menyimpan…`, buttons disabled, field read-only.
- Success: dialog closes, the editor now edits the new version (title line 2 shows its name),
  dirty dot hidden, toast `✓ Tersimpan sebagai "<nama>"`. Undo history kept.

#### Save (overwrite) confirm
- `AlertDialog`: title `Timpa versi "<nama>"?`, body `Hasil edit sekarang menggantikan isi versi
  ini. File asli tidak ikut berubah.` Buttons `Batal`, primary `Timpa`.
- Success toast `✓ Versi "<nama>" disimpan`; failure error toast `Gagal menyimpan: <pesan>`.

#### Leave with unsaved changes
Triggered by the Back button, system back / back gesture, and the Player's Edit → Back path.
```
Simpan perubahan?
Ada perubahan yang belum disimpan. Kalau keluar sekarang, perubahan itu hilang.
[Buang]                                  [Batal] [Simpan…]
```
- `Buang` = `TextButton` in `error`, left-aligned; `Batal` = text button; `Simpan…` = primary:
  on a version → overwrite (no second confirm) then leave; on the original → Save-as dialog, then
  leave after success (Batal in that dialog returns to the editor).
- Without changes, Back leaves at once.

#### Bantuan gerakan (bottom sheet)
M3 `ModalBottomSheet`, `surfaceContainer`, max height 80 %, two-column list `bodyMedium`:
| Gerakan | Aksi |
|---|---|
| Ketuk not | Pilih (dengan Pilih banyak: tambah / kurangi) |
| Ketuk area kosong | Batal pilih |
| Tekan lama area kosong, lalu seret | Kotak pilih |
| Seret not yang dipilih | Geser nada dan waktu |
| Seret pegangan atas / bawah | Ubah akhir / awal not |
| Ketuk dua kali area kosong | Not baru |
| Seret area kosong (1 atau 2 jari) | Maju-mundur |
| Cubit | Zoom |
| ✥ Geser sedikit | ◀ ▶ 1 nada · ▲ ▼ 10 ms |

### 2.4 Devices (`Keyboard MIDI`)
Portrait and landscape; landscape uses the same single column, max width 640 dp, centred.

#### Layout
```
┌──────────────────────────────────────┐
│ ← Keyboard MIDI                      │ top app bar
├──────────────────────────────────────┤
│ ┌──────────────────────────────────┐ │
│ │ ● Terhubung: Roland FP-30        │ │ status card (only when connected)
│ │   USB · masukan + keluaran       │ │
│ │ Kirim suara ke keyboard   [ ●━ ] │ │ switch
│ │ [Tes suara]        [Putuskan]    │ │
│ └──────────────────────────────────┘ │
│ USB                                  │ section header
│ 🎹 Roland Digital Piano   [Hubungkan]│ row 64 dp
│ Colok keyboard dengan kabel OTG.     │ (hint when the list is empty)
│                                      │
│ Bluetooth                  [⟳ Cari]  │ section header + scan button
│ ▬▬▬▬▬▬▬ (indeterminate while scanning)│
│ ᛒ FP-30 BT               [Hubungkan] │
│ ᛒ WIDI Master          Menghubungkan…│
└──────────────────────────────────────┘
```

#### Components
| Part | Spec |
|---|---|
| Status card | panel card (radius 10 dp). Line 1: 8 dp `ok` dot + `Terhubung: <nama>` `titleMedium`. Line 2 `bodySmall` muted: `USB` / `Bluetooth` · `masukan + keluaran` / `hanya masukan` / `hanya keluaran`. Switch row 48 dp: `Kirim suara ke keyboard` (on by default when the device has an output; disabled for input-only). Buttons: outlined `Tes suara` (plays C-E-G-C, 4 notes, 200 ms each, to the keyboard), text `Putuskan` |
| Section header | `labelMedium` `onSurfaceVariant`, uppercase off, 16 dp top padding, 8 dp bottom |
| Device row | 64 dp, `ListItem`: leading icon `piano` (USB) / `bluetooth` (BLE) 24 dp; headline = device name; supporting = `masukan + keluaran` etc. (USB) or signal strength word `Sinyal kuat / sedang / lemah` (BLE, from RSSI ≥ −60 / ≥ −80 / below); trailing = state (below) |
| Scan button | `TextButton` icon `bluetooth_searching` `Cari`; while scanning: `Berhenti`, and a 2 dp indeterminate bar under the header. Scan stops by itself after 15 s |
| One device | only one keyboard is connected at a time; connecting another disconnects the first (row state shows it) |

#### Row trailing states
| State | Trailing |
|---|---|
| Available | `OutlinedButton` `Hubungkan` |
| Connecting | 16 dp `CircularProgressIndicator` + `Menghubungkan…` `bodySmall` muted; row not tappable |
| Connected | `ok` check icon + `Terhubung` `bodySmall` in `ok` |
| Failed | `TextButton` `Coba lagi`; supporting line replaced by `Gagal terhubung.` in `error` |

#### Screen states
| State | Look |
|---|---|
| No MIDI support (`FEATURE_MIDI` missing) | full-screen empty state: icon `piano_off` 48 dp, `HP ini tidak mendukung MIDI.` (`bodyLarge`), `Kamu tetap bisa memutar dan mengedit lagu; suara keluar dari HP.` muted. No lists |
| No USB devices | USB section shows the hint `Colok keyboard dengan kabel USB OTG.` muted |
| BLE not supported | Bluetooth section shows `HP ini tidak mendukung Bluetooth LE.` muted, no scan button |
| Bluetooth off | inline card in the Bluetooth section: `Bluetooth mati.` + primary `Nyalakan Bluetooth` (system request) |
| Location off (Android 8–11 only) | inline card: `Lokasi harus aktif untuk mencari perangkat Bluetooth (Android 11 ke bawah).` + `Buka pengaturan lokasi` |
| Permission not asked yet | tapping `Cari` asks for the permission (system dialog) |
| Permission denied | inline card in the Bluetooth section: `Izin Bluetooth ditolak. Tanpa izin ini aplikasi tidak bisa mencari keyboard Bluetooth.` + primary `Izinkan` (asks again) or, when denied permanently, `Buka Pengaturan` (app settings) |
| Scanning, nothing found yet | bar running + `Mencari keyboard Bluetooth…` muted |
| Scan finished, nothing found | `Tidak ada keyboard ditemukan. Pastikan keyboard menyala dan mode Bluetooth MIDI aktif.` muted + `Cari lagi` |
| Connection lost later (anywhere in the app) | error toast `Keyboard terputus.`; app bar dot disappears |

### 2.5 Shared: toast (web `.toast`)
- Implemented as a custom `SnackbarHost` look: `surfaceContainer`, 1 dp border `ok` (success) or
  `error` (error), radius 8 dp, padding 10×16 dp, `bodyMedium`, a leading `✓` (`ok`) or `!`
  (`error`) bold. Shadow as menus.
- Position: Library bottom-centre above the FAB; Player and Editor **top-centre**, 8 dp below the
  toolbar / overlay (never over the keyboard or the hit line, where the user aims).
- Visible 2.5 s (errors 5 s); one at a time, a new one replaces the old.

---

## 3. Gestures

### 3.1 General rules
- Touch slop: the platform's (`ViewConfiguration.touchSlop`, ~8 dp). A movement smaller than
  that is a tap.
- Double-tap timeout: the platform's (~300 ms).
- Long-press: the platform's (~400–500 ms), with `HapticFeedbackType.LongPress` when it fires.
- **One gesture = one undo step** (whole drag, whole handle drag, one paste, one add).
- A second finger landing during a one-finger edit (move, resize, box) **cancels** that edit
  (notes return to where they were, no undo step) and becomes scroll/zoom.
- Tap hit test (fingers are wide, bars are not): the note whose rect contains the touch point
  wins; if none, the nearest note whose rect is within **12 dp** horizontally and **8 dp**
  vertically. Ties: selected notes, then black-key notes (drawn on top), then the nearest by
  distance.
- Selecting a note must feel instant: a tap on a note acts on finger-up; only taps on empty
  space wait for the double-tap timeout.

### 3.2 Editor gestures
| Gesture | Where | Behaviour | Feedback during it |
|---|---|---|---|
| Tap | note | Multi-select off: selection = this note (also when it was one of several). Multi-select on: add / remove it | selected look at once; line 2 of the title updates |
| Tap | empty space | Multi-select off: clear selection (after the double-tap timeout). On: nothing (protects a big selection) | outlines disappear |
| Tap | keyboard | plays that key on the MIDI keyboard (if output on) for 300 ms; nothing else | key `userKey` violet while sounding |
| Long-press, then drag | empty space or an unselected note | Selection box from the press point. Every note touching the box is selected **live**. Multi-select off: replaces the selection; on: adds to it. Lift = done. Lift without moving: selects nothing new (multi off: clears) | haptic at start; 8 dp `primary` dot at the anchor; `selBox` rectangle; notes get the selected look live; auto-scroll near the top/bottom edge (below) |
| Drag | a **selected** note (body) | Moves the whole selection. Vertical = time (10 ms steps, start ≥ 0). Horizontal = pitch, snapped to keys, with hysteresis: the pitch changes only when the finger is 30 % of a key width past the key border. All notes stop together at 0 s, A0/C8 or the current keyboard edge | `ghost` outlines at the old places; notes drawn at the new place; the target key of the grabbed note lights in its hand colour; haptic tick (`TextHandleMove`) per semitone; drag label (3.4) |
| Drag | top handle of a selected note | Changes the **end** of every selected note by the same Δ (min length 20 ms) | handle grows to 28×10 dp; label `0:12.80 · 0.46 s` (end · length) |
| Drag | bottom handle | Changes the **start** of every selected note by the same Δ (start ≥ 0, length ≥ 20 ms) | label `0:12.34 · 0.46 s` (start · length) |
| Double-tap | empty space | New note: pitch = key under the finger, start = time under the finger (10 ms), length 250 ms, velocity = median of the song (80 if empty), hand = right if pitch > G4 (67) else left (web rule). Becomes the only selection | `pasteFlash` on the new note |
| Double-tap | note | nothing (the first tap already selected it) | — |
| One-finger drag | empty space or an unselected note | Scrolls time (up = forward, notes move with the finger), with fling | ruler and playhead pill update |
| Two-finger drag | anywhere on the canvas | Scrolls time, with fling | same |
| Pinch (vertical spread) | anywhere on the canvas | Zoom 1–30 s visible; the playhead time stays fixed (it is the paste target) | zoom pill `5.0 s` centred at the top of the canvas (`label` look), fades 800 ms after the fingers lift |

- One-finger drag on empty space scrolls (the plan lists only two-finger scroll): see Open
  decision 1. The plan's reason still holds: only an already **selected** note moves, so a scroll
  attempt can never move a note by accident.
- Auto-scroll during move / resize / box: when the finger is within **40 dp** of the top of the
  canvas, time scrolls forward; within 40 dp above the hit line, backward (not below 0 s); speed
  = 0 at the 40 dp border → 1 window-length per second at the edge.

### 3.3 Handles (selected notes only; touch has no hover)
- Visual: pill **24×8 dp**, radius 4 dp, `handle` (white 0.95 + 1 dp stage stroke), centred
  horizontally on the bar (it may be wider than a black-key bar; that is fine).
- Hit area: **48 dp wide × 48 dp tall**, centred on the handle, but limited as below.
- Placement by drawn bar height `h`:
  | Bar height | Top handle centre | Bottom handle centre | Top hit area | Bottom hit area | Body (move) |
  |---|---|---|---|---|---|
  | `h ≥ 48 dp` | 8 dp inside the top edge | 8 dp inside the bottom edge | `y0 − 16` … `y0 + 24` | `y1 − 24` … `y1 + 16` | the middle |
  | `h < 48 dp` | 12 dp **above** the top edge | 12 dp **below** the bottom edge | `y0 − 40` … `y0 + 2` | `y1 − 2` … `y1 + 40` | the whole bar |
  - Why outside on short bars: inside, the two 48 dp zones would cover the whole bar and the note
    could no longer be moved. Outside, the body stays grabbable and the handles stay full size.
- Priority on overlap: handle of a selected note > body of a selected note > anything else.
  Between two handles: the one whose centre is nearest the finger.
- Handles are drawn after all notes (on top), and hidden while playing, during a box selection
  and during a move.
- If a handle would be off-canvas (bar starts at the hit line), the bottom handle sits over the
  keyboard; its hit area beats a keyboard tap.

### 3.4 Drag label
- Canvas-drawn, `label` look: panel bg, 1 dp `outline` border, radius 6 dp, padding 4×8 dp,
  `labelMedium` tnum `onSurface`.
- Placed **56 dp above the finger** (the finger covers anything below it), centred on x, kept
  inside the canvas (flips below the finger if there is no room above).
- Move: `E4 · 0:12.34` + `  (+3 not)` in `onSurfaceVariant` when several notes move.
- Resize: see 3.2. Times `m:ss.ss`.

### 3.5 Player gestures
| Gesture | Behaviour | Feedback |
|---|---|---|
| Tap on stage | show / hide the controls | fade 200 ms |
| One-finger vertical drag on stage | scrub time (up = forward); playback pauses during the drag and resumes after lift if it was playing; not below 0 or past the end | seek bar and time follow; controls appear |
| Pinch | zoom 1–10 s visible, time at the hit line fixed | zoom pill as the editor |
| Tap on keyboard | plays that key to the MIDI keyboard (if output on), 300 ms | key violet |
| Seek bar drag | seek | M3 slider; time label follows |

---

## 4. UI text (Indonesian)
Copied from MIDITranscriptor where the same action exists (marked `web`).

| Key (suggested `strings.xml` name) | Text |
|---|---|
| `app_name` | MIDI Player |
| `back` | Kembali (web) |
| `import_midi` | Impor MIDI |
| `importing` | Mengimpor… |
| `imported` | Diimpor: "%s" |
| `err_not_midi` / `err_no_notes` / `err_too_big` | Bukan file MIDI. (web) / File tidak berisi not. (web) / File terlalu besar (maks. 5 MB). (web) |
| `err_import` | Gagal mengimpor: %s |
| `library_loading` | Memuat lagu… |
| `library_empty_title` / `_body` | Belum ada lagu. / Impor file .mid dari HP, misalnya hasil MIDITranscriptor. |
| `library_error` | Tidak bisa membaca daftar lagu |
| `retry` | Coba lagi (web) |
| `song_sub` | %1$s · %2$d not · %3$s |
| `hands_guessed` / `_tip` | tangan ditebak / Tangan dibagi di C4. Perbaiki di editor dengan "Kiri ↔ Kanan". |
| `play` / `edit` | Main / Edit (web) |
| `versions_title` | Versi editan (%d) (web) |
| `more_n` | + %d lainnya (web) |
| `share` / `save_to` | Bagikan… / Simpan ke… |
| `delete_song` / `delete_version` | Hapus lagu / Hapus versi |
| `delete_song_q` / `_body` | Hapus "%s"? / File asli dan semua versi editannya ikut dihapus dan tidak bisa dikembalikan. |
| `delete_version_q` / `_body` | Hapus versi "%s"? / Tidak bisa dikembalikan. File asli tidak ikut terhapus. |
| `delete` / `cancel` | Hapus (web) / Batal (web) |
| `devices_title` | Keyboard MIDI |
| `loading_notes` | Memuat not… (web) |
| `open_error_title` | Tidak bisa membuka lagu (web) |
| `err_file_missing` / `err_version_missing` / `err_load` | File tidak ditemukan. Mungkin sudah dihapus. / Versi "%s" tidak ditemukan. (web) / Gagal memuat: %s (web) |
| `open_original` | Buka file asli (web) |
| `song_empty` | Lagu ini tidak berisi not. |
| `file_original` | Asli (web) |
| `me_right` / `me_left` / `me_both` / `listen` | Saya: Kanan / Saya: Kiri / Saya: Dua tangan / Dengarkan |
| menu items | Tangan kanan · Tangan kiri · Dua tangan · Tidak ada, dengarkan saja |
| menu sub-lines | Aplikasi memainkan tangan kiri · Aplikasi memainkan tangan kanan · Aplikasi tidak memainkan apa pun · Aplikasi memainkan semuanya |
| `wait_mode` | Mode tunggu |
| `wait_need_keyboard` / `wait_need_hand` | Hubungkan keyboard dulu / Pilih tangan yang kamu mainkan dulu |
| `press_keys` | Tekan: %s |
| `speed` / `speed_unavailable` | Kecepatan / Kecepatan hanya bisa diubah saat keyboard terhubung. |
| `no_keyboard` | Tidak ada keyboard |
| `edit_this` | Edit lagu ini |
| `replay` | Ulang dari awal |
| `pause` | Jeda (web) |
| `kb_lost` / `kb_lost_paused` | Keyboard terputus. / Keyboard terputus. Pemutaran dijeda. |
| `phone_sound` | Suara dari HP. Hubungkan keyboard untuk suara piano. |
| `sound_error` | Gagal memutar suara. (web) |
| editor tooltips | Urungkan (web) · Ulangi (web) · Putar dari garis waktu (web) · Pilih banyak: ketuk untuk menambah/mengurangi · Pilih semua · Hapus not yang dipilih (web) · Salin · Potong · Tempel di garis waktu · Tukar tangan kiri ↔ kanan (web) · Geser sedikit · Simpan · Lainnya |
| disabled tooltips | Tidak ada yang bisa diurungkan (web) · Tidak ada yang bisa diulangi (web) · Pilih not dulu (web) · Tidak ada not untuk diputar (web) · Belum ada perubahan (web) · Belum ada yang disalin |
| `n_selected` | %d dipilih (web) |
| `hand_right` / `hand_left` | Kanan / Kiri (web) |
| `editor_empty_1` / `_2` | Belum ada not. (web) / Ketuk dua kali di area ini untuk menambah not. |
| `save` / `save_as` / `saving` | Simpan (web) / Simpan sebagai… (web) / Menyimpan… (web) |
| save-as dialog | Simpan sebagai versi baru · File asli tidak berubah. · Huruf, angka, spasi, - dan _ · maks. 60 karakter (all web) |
| name errors | Nama tidak boleh kosong. · Hanya huruf, angka, spasi, - dan _. · Maksimal 60 karakter. · Nama "%s" sudah dipakai. Pilih nama lain. · Gagal menyimpan: %s (all web) |
| `saved_as` / `version_saved` | Tersimpan sebagai "%s" (web) / Versi "%s" disimpan (web) |
| overwrite dialog | Timpa versi "%s"? · Hasil edit sekarang menggantikan isi versi ini. File asli tidak ikut berubah. · Timpa |
| leave dialog | Simpan perubahan? · Ada perubahan yang belum disimpan. Kalau keluar sekarang, perubahan itu hilang. · Buang · Batal · Simpan… |
| `dirty_tip` | Ada perubahan yang belum disimpan (web) |
| `help_title` | Bantuan gerakan (table in 2.3) |
| devices | Terhubung: %s · masukan + keluaran · hanya masukan · hanya keluaran · Kirim suara ke keyboard · Tes suara · Putuskan · Hubungkan · Menghubungkan… · Terhubung · Gagal terhubung. · Cari · Berhenti · Cari lagi · Sinyal kuat · Sinyal sedang · Sinyal lemah |
| device states | HP ini tidak mendukung MIDI. · Kamu tetap bisa memutar dan mengedit lagu; suara keluar dari HP. · Colok keyboard dengan kabel USB OTG. · HP ini tidak mendukung Bluetooth LE. · Bluetooth mati. · Nyalakan Bluetooth · Lokasi harus aktif untuk mencari perangkat Bluetooth (Android 11 ke bawah). · Buka pengaturan lokasi · Izin Bluetooth ditolak. Tanpa izin ini aplikasi tidak bisa mencari keyboard Bluetooth. · Izinkan · Buka Pengaturan · Mencari keyboard Bluetooth… · Tidak ada keyboard ditemukan. Pastikan keyboard menyala dan mode Bluetooth MIDI aktif. |

Pitch names: `C4` = MIDI 60 (as the web editor), sharps with `#` (`F#3`). Times: `m:ss`, `m:ss.s`,
`m:ss.ss` as stated per place; decimal separator `.` (as the web app, not the Indonesian `,`).

---

## 5. Files
| File | Status |
|---|---|
| `docs/design/android-midi-player.md` | new (this spec) |
| `app/src/main/java/com/fewz/midiplayer/ui/theme/Color.kt` | written: base palette, hand/key colours, `MidiPlayerColors` (1.2) with helpers `hand()`, `expect()`, `userKey()`, `wrong()`, `idleKey()`, `MidiPlayerAlpha` constants |
| `.../ui/theme/Type.kt` | written: `MidiPlayerTypography` (1.3), `TextStyle.tabular()`, `MidiPlayerTextStyles` (toolbar title 15 sp, ruler 10 sp, playhead pill, key label) |
| `.../ui/theme/Dimens.kt` | written: every dp/sp size of sections 1.4–3 (`Dimens.*`) |
| `.../ui/theme/Theme.kt` | written: `MidiPlayerColorScheme` (1.1), `MidiPlayerShapes`, `LocalMidiPlayerColors`, `MidiPlayerTheme { }`, accessor `MidiPlayerTheme.colors` / `.dimens`. Dark only, no dynamic colour |
| `app/src/main/res/drawable/ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` | written: adaptive launcher icon (below) |
| `app/src/main/res/drawable/` UI icons | none needed if `material-icons-extended` is used; otherwise vectors for the icon names in section 2 |

#### Launcher icon
- Adaptive icon, vectors only (minSdk 26). Background: solid `stage` `#0B0C10`.
- Foreground (108 dp viewport, all inside the 66 dp safe circle): four keys C D E F (x 32–76,
  y 62–78) with two black keys; 2 dp `hitLine` at y 60 with the 0.35 → 0 glow above; falling
  bars: left hand on C (`leftLight`, lands on the line, key C lit blue), left hand on C#
  (`leftDark`, still falling), right hand on E (`rightLight`, long, lands, key E lit green),
  right hand on F (still falling).
- `<monochrome>` (Android 13 themed icons) reuses the foreground; the black keys merge into the
  key silhouette there, the bars stay readable.
- Manifest: `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"`
  on `<application>` (engineer).

---

## 6. Open decisions
1. **One-finger drag on empty space scrolls the editor** (plan: two-finger only). Recommended:
   it is the gesture every phone user tries first; notes still cannot move by accident because
   only a selected note moves. If rejected, one-finger drag on empty space does nothing.
2. **Editor keyboard range "fitted, then only growing"** instead of the web editor's full 88 keys
   (88 only on ≥ 1200 dp screens). Recommended for finger-sized keys on a phone; the cost is that
   the keyboard may widen by an octave after an edit near the edge.
3. **Save is the visible button, "Simpan sebagai…" lives in `⋮`** (web: the reverse emphasis).
   On the original, Save opens Save-as, so the safe path stays one tap.
4. **Editing is off during editor playback** (tap pauses). Simpler and safer; the web editor may
   allow editing while playing.
5. **Violet for user-pressed keys** (not the web editor's accent blue), because blue is the left
   hand in the player.
6. **Dimming the app-played hand to 50 %** when the user plays one hand. Cheap to drop if the user
   prefers Synthesia's equal look.
7. **Library card buttons open the original**; each version has its own Main/Edit. Alternative:
   the card opens the newest version. Recommended as specced (no hidden choice of file).
8. **"Hapus lagu / Hapus versi"** are in the card menus but not in the plan's v1 list. Needed in
   practice (storage fills up); drop if out of scope.
9. **Default hand choice**: `Dengarkan` without a keyboard; with a keyboard, the last choice for
   that song (first time: `Dua tangan`). Remembered per song in `song.json` or preferences
   (engineer's choice).
10. **5 MB import limit** copied from the web app; a phone has no real need for it. Keep for
    symmetry or drop.
11. **Web editor features not in the plan's touch table**: "Sederhanakan…" (chord simplify) and
    mute left/right (`🔈 Kiri` / `🔈 Kanan`). Not designed; the Player's hand choice covers
    listening to one hand. Can be added to `⋮` later.
12. **One keyboard at a time** on the Devices screen. Two devices (e.g. input from one, output to
    another) are possible with `android.media.midi` but rare; not designed.
13. **Speed without a keyboard** depends on the phone's `MediaPlayer` supporting playback speed
    for `.mid`; the spec disables the slider with a note when it does not.
14. **Process death / app in background with unsaved edits**: no autosave draft is designed;
    edits survive rotation (landscape-locked anyway) and short background stays through saved
    state, but a killed process loses them. A draft autosave could come later.

## 7. Decisions (2026-12-20)
The user accepted the manager's recommendations:
- 1–13: as recommended above (one-finger scroll on empty space; fitted-then-growing keyboard;
  Save visible / Save as in `⋮`; no editing during playback; violet pressed keys; app-played
  hand at 50 %; card buttons open the original; delete song / version included; default hand
  choice as in 9; keep the 5 MB import limit as a sanity check; no simplify / mute in v1;
  one keyboard at a time; speed slider disabled when `MediaPlayer` cannot change speed).
- 14: **changed** — the editor keeps an **autosave draft**: after every finished edit
  (debounced ~2 s) and on `onStop`, the current notes are written to
  `library/<song-id>/draft.json` (never over `original.mid` or a version). Opening the editor
  on a song with a draft shows a dialog: "Ada perubahan yang belum disimpan dari sesi
  sebelumnya." with `Lanjutkan` (load the draft, marked unsaved) / `Buang` (delete the draft).
  The draft is deleted after Save / Save as or Buang. Dialog style: same as the leave dialog
  (section 2).
