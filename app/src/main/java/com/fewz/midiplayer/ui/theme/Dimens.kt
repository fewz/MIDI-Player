package com.fewz.midiplayer.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Spacing, sizes and radii. Source: docs/design/android-midi-player.md,
// sections 1.4, 1.5, 2 and 3. All values in dp unless noted.
object Dimens {
    // ---- Spacing scale ----
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 20.dp
    val space6 = 24.dp

    val screenPaddingPortrait = 16.dp
    val screenPaddingLandscape = 24.dp

    // ---- Touch and bars ----
    val touchMin = 48.dp
    val toolButton = 40.dp            // visible box; touch area is touchMin
    val toolButtonWide = 56.dp        // "Kiri <-> Kanan" switch-hand button
    val toolIcon = 20.dp              // icons in toolbars
    val icon = 24.dp                  // icons elsewhere
    val iconLarge = 48.dp             // empty-state icons
    val barHeight = 48.dp             // editor toolbar, player control row 1
    val playerRow2Height = 40.dp      // player seek row
    val toolbarSeparatorWidth = 1.dp
    val toolbarSeparatorHeight = 20.dp
    val toolbarSeparatorMargin = 4.dp
    val toolbarSidePadding = 8.dp
    val toolbarTitleMinWidth = 72.dp
    val playerOverlayPadding = 16.dp
    val playerScrimHeight = 112.dp    // scrimTop gradient length
    val progressLineHidden = 2.dp     // progress line when player controls are hidden

    // ---- Checkpoints (docs/design/checkpoints.md) ----
    val checkpointPillHeight = 14.dp  // numbered marker above the seek-bar track
    val checkpointPillMinWidth = 14.dp
    val checkpointPillPaddingH = 4.dp
    val checkpointTickWidth = 2.dp
    val checkpointTickHeight = 8.dp   // centred on the track
    val checkpointTouchWidth = 40.dp  // markers closer than this merge into one group
    val checkpointTouchHeight = 18.dp // top part of row 2; the rest stays for the slider
    val checkpointMenuWidth = 240.dp
    val seekTrackInset = 8.dp         // half the 16 dp slider thumb: where the track starts
    val seekTrackHeight = 4.dp

    // ---- Borders, dots, swatches ----
    val border = 1.dp
    val statusDot = 8.dp              // ok / dirty dot
    val handSwatch = 10.dp
    val handSwatchRadius = 2.dp

    // ---- Radii (also in MidiPlayerShapes) ----
    val radiusExtraSmall = 4.dp       // badges, pills
    val radiusSmall = 8.dp            // buttons, tool buttons, chips, fields, menus, toasts
    val radiusMedium = 10.dp          // song cards
    val radiusLarge = 12.dp           // dialogs, error card
    val radiusExtraLarge = 16.dp      // bottom sheet, extended FAB
    val radiusDragLabel = 6.dp

    // ---- Library ----
    val contentMaxWidth = 1040.dp
    val gridCellMin = 340.dp          // LazyVerticalGrid Adaptive
    val listGap = 12.dp
    val listBottomPadding = 88.dp     // so the FAB never covers the last card
    val cardPaddingH = 14.dp
    val cardPaddingV = 12.dp
    val cardButtonHeight = 36.dp
    val versionRowHeight = 48.dp
    val emptyStateMaxWidth = 320.dp

    // ---- Dialogs, popups, cards ----
    val dialogMaxWidth = 420.dp
    val dialogScreenMargin = 16.dp    // width = min(420, screen - 2 x 16)
    val errorCardPadding = 20.dp
    val popupWidth = 280.dp           // speed popup
    val popupPadding = 8.dp
    val indeterminateBarWidth = 200.dp
    val indeterminateBarHeight = 4.dp
    val smallSpinner = 16.dp
    val buttonHeight = 40.dp
    val buttonPaddingH = 16.dp
    val chipHeight = 32.dp
    val toastPaddingH = 16.dp
    val toastPaddingV = 10.dp
    val shadowElevation = 8.dp

    // ---- Devices ----
    val devicesMaxWidth = 640.dp
    val deviceRowHeight = 64.dp
    val sectionHeaderTop = 16.dp
    val sectionHeaderBottom = 8.dp
    val scanBarHeight = 2.dp

    // ---- Keyboard range (docs/design/keyboard-range.md) ----
    val calStripHeight = 28.dp        // 88-key overview strip in the calibration dialog
    val calStepRowHeight = 40.dp      // "1 Tuts paling kiri ... C2" rows
    val calStepBadge = 24.dp          // numbered circle / check at the start of a step row
    val calWarnIcon = 18.dp           // warning / error icon before the result notes
    val toastActionPaddingV = 4.dp    // toast with an action button: vertical padding
    val toastActionPaddingEnd = 8.dp  // toast with an action button: padding after the button

    // ---- Keyboard ----
    val keyboardMinHeight = 56.dp
    val keyboardMaxHeight = 110.dp
    const val KEYBOARD_HEIGHT_PER_WHITE_KEY = 5.5f   // kbH = whiteKeyWidth x 5.5, clamped
    const val KEYBOARD_MAX_STAGE_FRACTION = 0.28f    // kbH <= 28 % of the stage height
    const val BLACK_KEY_WIDTH_FRACTION = 0.6f        // of the white key width
    const val BLACK_KEY_HEIGHT_FRACTION = 0.62f      // of the keyboard height
    val keyLabelMaxSize = 11.sp
    const val KEY_LABEL_SIZE_PER_WHITE_KEY = 0.5f    // label size = min(11 sp, whiteKeyWidth x 0.5)
    val keyLabelMinWhiteKey = 14.dp                  // labels only when the white key is wider
    val keyLabelBaselineFromBottom = 6.dp
    val wideScreenAllKeys = 1200.dp                  // editor shows 88 keys at this width or more

    // ---- Stage (falling notes) ----
    val hitLine = 2.dp
    val hitGlow = 12.dp
    val octaveLine = 1.dp
    val timeGridLine = 1.dp
    val noteMinHeight = 3.dp          // player
    val noteMinHeightEditor = 4.dp    // editor, display only
    val noteCornerMax = 4.dp          // corner = min(4 dp, keyW / 4)
    val noteGapTop = 1.dp
    val notePadMin = 1.dp             // x pad = max(1 dp, keyW x 0.08)
    const val NOTE_PAD_FRACTION = 0.08f

    // ---- Editor marks ----
    val selectStroke = 2.dp
    val selectSeparator = 1.dp
    val ghostDash = 3.dp              // dash 3 / gap 3
    val selBoxDash = 4.dp             // dash 4 / gap 3
    val selBoxGap = 3.dp
    val boxAnchorDot = 8.dp
    val handleWidth = 24.dp
    val handleHeight = 8.dp
    val handleWidthActive = 28.dp     // while dragging the handle
    val handleHeightActive = 10.dp
    val handleRadius = 4.dp
    val handleStroke = 1.dp
    val handleHitSize = 48.dp
    val handleInset = 8.dp            // handle centre inside the bar edge when bar >= 48 dp
    val handleOutset = 12.dp          // handle centre outside the bar edge when bar < 48 dp
    val noteHitSlopX = 12.dp
    val noteHitSlopY = 8.dp
    val dragLabelOffset = 56.dp       // above the finger
    val dragLabelPaddingH = 8.dp
    val dragLabelPaddingV = 4.dp
    val autoScrollZone = 40.dp
    val nudgeButton = 48.dp

    // ---- Ruler ----
    val rulerWidth = 40.dp
    val rulerWidthTall = 48.dp        // screens >= 600 dp tall
    val rulerTallScreen = 600.dp
    val rulerMinTickSpacing = 32.dp
    val rulerMajorTick = 6.dp
    val rulerMinorTick = 3.dp
    val rulerLabelGap = 4.dp
    val playheadPillHeight = 16.dp
    val playheadPillPaddingH = 4.dp
    val playheadPillEndGap = 2.dp

    // ---- Pills (wait-mode "Tekan:", zoom, file chip) ----
    val pillPaddingH = 10.dp
    val pillPaddingV = 4.dp
    val pillTopOffset = 8.dp
    val fileChipPaddingH = 8.dp
    val fileChipPaddingV = 2.dp
}
