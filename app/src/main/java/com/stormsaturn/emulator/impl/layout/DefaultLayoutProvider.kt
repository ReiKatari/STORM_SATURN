package com.stormsaturn.emulator.impl.layout

import android.content.Context
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.getSystemService
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.SCREEN_HEIGHT
import com.stormsaturn.emulator.domain.model.SCREEN_WIDTH
import com.stormsaturn.emulator.domain.model.SaturnAspectRatio
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SaturnDisplay
import com.stormsaturn.emulator.domain.model.consoleAspectRatio
import com.stormsaturn.emulator.domain.model.layout.Insets
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration
import com.stormsaturn.emulator.domain.model.layout.LayoutDisplay
import com.stormsaturn.emulator.domain.model.layout.PositionedLayoutComponent
import com.stormsaturn.emulator.domain.model.layout.ScreenFold
import com.stormsaturn.emulator.domain.model.layout.ScreenLayout
import com.stormsaturn.emulator.domain.model.layout.UILayout
import com.stormsaturn.emulator.domain.model.layout.UILayoutVariant
import com.stormsaturn.emulator.domain.model.ui.Orientation
import com.stormsaturn.emulator.impl.ScreenUnitsConverter
import kotlin.math.max
import kotlin.math.min

class DefaultLayoutProvider(
    private val context: Context,
    private val screenUnitsConverter: ScreenUnitsConverter,
) {

    private fun dp(value: Float): Int = screenUnitsConverter.dpToPixels(value).toInt()

    internal fun isConsoleSkinEnabled(): Boolean = runCatching {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        sp.getBoolean("auto_skin_bezel_orientation", false) ||
            sp.getBoolean("console_skin_enabled", false)
    }.getOrDefault(false)

    internal fun isImageBezelEnabled(): Boolean = runCatching {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        (sp.getBoolean("auto_skin_bezel_orientation", false) || !isConsoleSkinEnabled()) &&
            sp.getBoolean("image_bezel_enabled", false)
    }.getOrDefault(false)

    private fun resolveConfiguredAspectRatio(areaWidth: Int, areaHeight: Int): Float {
        val raw = runCatching {
            PreferenceManager.getDefaultSharedPreferences(context).getString("saturn_aspect_ratio", "4_3")
        }.getOrNull()
        val ar = SaturnAspectRatio.fromPreference(raw)
        return when (ar) {
            SaturnAspectRatio.STRETCH -> (areaWidth.toFloat() / areaHeight.coerceAtLeast(1)).coerceAtLeast(0.5f)
            SaturnAspectRatio.RATIO_16_9 -> 16f / 9f
            SaturnAspectRatio.RATIO_16_10 -> 16f / 10f
            else -> consoleAspectRatio
        }
    }

    private fun effectiveInsets(insets: Insets): Insets {
        val minBottom = dp(4f)
        val minTop = dp(8f)
        val minSide = dp(6f)
        return Insets(
            left = max(insets.left, minSide),
            top = max(insets.top, minTop),
            right = max(insets.right, minSide),
            bottom = max(insets.bottom, minBottom),
        )
    }

    private fun centeredStrip(
        centerX: Int,
        y: Int,
        itemSize: Int,
        gap: Int,
        components: List<LayoutComponent>,
        maxWidth: Int = Int.MAX_VALUE,
    ): List<PositionedLayoutComponent> {
        if (components.isEmpty()) return emptyList()
        val count = components.size
        var effSize = itemSize
        var effGap = gap
        val rawTotal = count * effSize + (count - 1) * effGap
        if (rawTotal > maxWidth && maxWidth > 0) {
            val scale = maxWidth.toFloat() / rawTotal.toFloat()
            effGap = (effGap * scale).toInt().coerceAtLeast(2)
            effSize = ((maxWidth - (count - 1) * effGap) / count).coerceAtLeast(16)
        }
        val totalWidth = count * effSize + (count - 1) * effGap
        val startX = (centerX - totalWidth / 2).coerceAtLeast(0)
        return components.mapIndexed { index, component ->
            PositionedLayoutComponent(
                Rect(startX + index * (effSize + effGap), y, effSize, effSize),
                component,
            )
        }
    }

    /**
     * Builds ergonomic Sega Saturn portrait controls below [deckTopY] down to [bottomAnchor].
     * Guarantees zero pairwise overlaps and zero out-of-bounds controls across phone/tablet sizes.
     */
    private fun buildPortraitControls(
        width: Int,
        safeLeft: Int,
        safeRight: Int,
        deckTopY: Int,
        bottomAnchor: Int,
        skinEnabled: Boolean = false,
    ): List<PositionedLayoutComponent> {
        val availableHeight = (bottomAnchor - deckTopY).coerceAtLeast(dp(200f))
        val availableWidth = (width - safeLeft - safeRight).coerceAtLeast(dp(220f))
        val narrow = availableWidth < dp(380f)
        val compact = availableHeight < dp(310f)

        var dpadSize = dp(if (narrow || compact) 144f else 160f)
        var faceButtonsWidth = dp(if (narrow || compact) 186f else 206f)
        var faceButtonsHeight = dp(if (narrow || compact) 134f else 148f)
        val minPairGap = dp(8f)
        if (dpadSize + faceButtonsWidth + minPairGap > availableWidth) {
            val scale = (availableWidth - minPairGap).toFloat() / (dpadSize + faceButtonsWidth).coerceAtLeast(1)
            dpadSize = (dpadSize * scale).toInt()
            faceButtonsWidth = (faceButtonsWidth * scale).toInt()
            faceButtonsHeight = (faceButtonsHeight * scale).toInt()
        }

        val lrWidth = dp(if (narrow) 74f else 84f)
        val lrHeight = dp(if (compact) 36f else 42f)
        val comboWidth = dp(if (narrow) 48f else 54f)
        val baseComboHeight = dp(if (compact) 28f else 32f)
        val startWidth = dp(82f)
        val startHeight = dp(if (compact) 34f else 38f)
        // Portrait hotkeys now live in the top Compose strip above the viewport/bezel
        val maxFit8 = ((availableWidth - 7 * dp(4f)) / 8).coerceIn(dp(36f), dp(44f))
        val utilSize = maxFit8
        val utilGap = dp(4f)
        val centerX = safeLeft + availableWidth / 2

        val controls = mutableListOf<PositionedLayoutComponent>()

        val minSkinY = deckTopY + (if (skinEnabled) dp(14f) else dp(8f))
        val coreBarY = minSkinY
        val extraBarY = coreBarY
        // Legacy hidden utility strips stay strictly below composeHotkeyDockActive without overlapping each other
        val deckContentTop = minSkinY + dp(44f) + lrHeight + dp(14f)
        val deckContentSpan = (bottomAnchor - deckContentTop).coerceAtLeast(dpadSize)
        val liftedBottom = (deckContentTop + (deckContentSpan * 0.78f).toInt()).coerceIn(deckContentTop + dpadSize, bottomAnchor - dp(8f))

        val dpadY = (liftedBottom - dpadSize).coerceAtLeast(deckContentTop)
        val faceButtonsY = (liftedBottom - faceButtonsHeight).coerceAtLeast(deckContentTop)
        val startY = (bottomAnchor - startHeight - dp(8f)).coerceAtLeast(liftedBottom + dp(4f))

        val controlsTop = min(dpadY, faceButtonsY)
        val rightStickSize = dp(if (narrow || compact) 64f else 74f)
        val faceButtonsX = width - safeRight - faceButtonsWidth
        val midGapStart = safeLeft + dpadSize
        val midGap = faceButtonsX - midGapStart
        val rightStickFitsMid = midGap >= rightStickSize + dp(8f)
        val rightStickAboveShoulderSpace = 0

        val geom = computePortraitShoulderAndComboRects(
            width = width,
            safeLeft = safeLeft,
            safeRight = safeRight,
            centerX = centerX,
            availableWidth = availableWidth,
            controlsTop = controlsTop,
            extraBarY = deckTopY + dp(2f) + dp(20f).coerceAtMost(utilSize) * 2 + dp(4f),
            utilSize = 0,
            lrWidth = lrWidth,
            lrHeight = lrHeight,
            comboWidth = comboWidth,
            baseComboHeight = baseComboHeight,
            startWidth = startWidth,
            startHeight = startHeight,
            baseStartY = startY,
            dp = ::dp,
        )

        val coreStrip = listOf(
            LayoutComponent.BUTTON_PAUSE,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
        )
        val stripMaxW = availableWidth
        // Keep legacy hidden strips in separate non-overlapping rows clear of L/R/Start/Combo/D-pad
        val legacyStripSize = dp(20f).coerceAtMost(utilSize)
        val legacyCoreY = deckTopY + dp(2f)
        val legacyExtraY = legacyCoreY + legacyStripSize + dp(2f)
        controls += centeredStrip(centerX, legacyCoreY, legacyStripSize, utilGap, coreStrip, stripMaxW)

        val extraStrip = listOf(
            LayoutComponent.BUTTON_QUICK_SAVE,
            LayoutComponent.BUTTON_QUICK_LOAD,
            LayoutComponent.BUTTON_REWIND,
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
            LayoutComponent.BUTTON_SCREENSHOT,
            LayoutComponent.BUTTON_TRANSLATE,
            LayoutComponent.BUTTON_DISC_SWAP,
            LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
        )
        controls += centeredStrip(centerX, legacyExtraY, legacyStripSize, utilGap, extraStrip, stripMaxW)

        controls += PositionedLayoutComponent(geom.buttonL, LayoutComponent.BUTTON_L)
        controls += PositionedLayoutComponent(geom.buttonR, LayoutComponent.BUTTON_R)
        controls += PositionedLayoutComponent(geom.combo1, LayoutComponent.BUTTON_COMBO_1)
        controls += PositionedLayoutComponent(geom.combo2, LayoutComponent.BUTTON_COMBO_2)

        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.ANALOG_STICK)
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)
        controls += PositionedLayoutComponent(geom.start, LayoutComponent.BUTTON_START)

        val rightStickRect = if (rightStickFitsMid) {
            Rect(
                midGapStart + (midGap - rightStickSize) / 2,
                bottomAnchor - rightStickSize - dp(2f),
                rightStickSize,
                rightStickSize,
            )
        } else {
            val rsMinY = legacyExtraY + legacyStripSize + dp(4f)
            val rsY = (geom.buttonR.y - rightStickSize - dp(6f))
                .coerceAtLeast(rsMinY)
            val rsX = if (rsY + rightStickSize > geom.buttonR.y - dp(2f)) {
                (geom.buttonR.x - rightStickSize - dp(6f)).coerceAtLeast(geom.start.right + dp(4f))
            } else {
                width - safeRight - rightStickSize
            }
            Rect(rsX, rsY, rightStickSize, rightStickSize)
        }
        controls += PositionedLayoutComponent(rightStickRect, LayoutComponent.RIGHT_STICK)

        return controls
    }

    /**
     * Tailored Sega ST-V Arcade portrait preset:
     * D-Pad / Stick + 1P Start + Coin (BUTTON_L) + 5 arcade buttons, zero Saturn shoulder clutter.
     */
    private fun buildStvPortraitControls(
        width: Int,
        safeLeft: Int,
        safeRight: Int,
        deckTopY: Int,
        bottomAnchor: Int,
        skinEnabled: Boolean = false,
    ): List<PositionedLayoutComponent> {
        val availableHeight = (bottomAnchor - deckTopY).coerceAtLeast(dp(170f))
        val availableWidth = (width - safeLeft - safeRight).coerceAtLeast(dp(220f))
        val narrow = availableWidth < dp(380f)
        val compact = availableHeight < dp(250f)

        var dpadSize = dp(if (narrow || compact) 144f else 156f)
        var faceButtonsWidth = dp(if (narrow || compact) 182f else 196f)
        var faceButtonsHeight = dp(if (narrow || compact) 130f else 140f)
        val minPairGap = dp(8f)
        if (dpadSize + faceButtonsWidth + minPairGap > availableWidth) {
            val scale = (availableWidth - minPairGap).toFloat() / (dpadSize + faceButtonsWidth).coerceAtLeast(1)
            dpadSize = (dpadSize * scale).toInt()
            faceButtonsWidth = (faceButtonsWidth * scale).toInt()
            faceButtonsHeight = (faceButtonsHeight * scale).toInt()
        }
        val coinWidth = dp(72f)
        val startWidth = dp(78f)
        val svcWidth = dp(62f)
        val testWidth = dp(62f)
        val arcadeBtnHeight = dp(38f)
        val utilSize = ((availableWidth - 7 * dp(4f)) / 8).coerceIn(dp(36f), dp(44f))
        val utilGap = dp(4f)
        val centerX = safeLeft + availableWidth / 2

        val minSkinY = deckTopY + (if (skinEnabled) dp(14f) else dp(8f))
        val coreBarY = minSkinY
        val extraBarY = coreBarY
        val legacyStripSize = dp(20f).coerceAtMost(utilSize)
        val legacyCoreY = deckTopY + dp(2f)
        val legacyExtraY = legacyCoreY + legacyStripSize + dp(2f)
        val arcadeBarY = legacyExtraY + legacyStripSize + dp(8f)

        val deckContentTop = arcadeBarY + arcadeBtnHeight + dp(14f)
        val deckContentSpan = (bottomAnchor - deckContentTop).coerceAtLeast(dpadSize)
        val liftedBottom = (deckContentTop + (deckContentSpan * 0.78f).toInt()).coerceIn(deckContentTop + dpadSize, bottomAnchor - dp(8f))
        val dpadY = (liftedBottom - dpadSize).coerceAtLeast(deckContentTop)
        val faceButtonsY = (liftedBottom - faceButtonsHeight).coerceAtLeast(deckContentTop)
        val faceButtonsX = width - safeRight - faceButtonsWidth

        val controls = mutableListOf<PositionedLayoutComponent>()
        controls += centeredStrip(
            centerX,
            legacyCoreY,
            legacyStripSize,
            utilGap,
            listOf(LayoutComponent.BUTTON_PAUSE, LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS),
        )
        controls += centeredStrip(
            centerX,
            legacyExtraY,
            legacyStripSize,
            utilGap,
            listOf(
                LayoutComponent.BUTTON_QUICK_SAVE,
                LayoutComponent.BUTTON_QUICK_LOAD,
                LayoutComponent.BUTTON_REWIND,
                LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
                LayoutComponent.BUTTON_SCREENSHOT,
                LayoutComponent.BUTTON_TRANSLATE,
                LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
            ),
        )

        // SAT-062: Full Sega ST-V arcade strip: COIN (L) + 1P START + SVC (R) + TEST (COMBO_1)
        val gap = dp(6f)
        val totalArcadeW = coinWidth + startWidth + svcWidth + testWidth + gap * 3
        val arcadeStartX = centerX - totalArcadeW / 2
        var ax = arcadeStartX
        controls += PositionedLayoutComponent(Rect(ax, arcadeBarY, coinWidth, arcadeBtnHeight), LayoutComponent.BUTTON_L)
        ax += coinWidth + gap
        controls += PositionedLayoutComponent(Rect(ax, arcadeBarY, startWidth, arcadeBtnHeight), LayoutComponent.BUTTON_START)
        ax += startWidth + gap
        controls += PositionedLayoutComponent(Rect(ax, arcadeBarY, svcWidth, arcadeBtnHeight), LayoutComponent.BUTTON_R)
        ax += svcWidth + gap
        controls += PositionedLayoutComponent(Rect(ax, arcadeBarY, testWidth, arcadeBtnHeight), LayoutComponent.BUTTON_COMBO_1)

        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.ANALOG_STICK)
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)

        return controls
    }

    internal data class PortraitShoulderComboGeometry(
        val buttonL: Rect,
        val buttonR: Rect,
        val combo1: Rect,
        val combo2: Rect,
        val start: Rect,
    )

    companion object {
        internal inline fun computePortraitShoulderAndComboRects(
            width: Int,
            safeLeft: Int,
            safeRight: Int,
            centerX: Int,
            availableWidth: Int,
            controlsTop: Int,
            extraBarY: Int,
            utilSize: Int,
            lrWidth: Int,
            lrHeight: Int,
            comboWidth: Int,
            baseComboHeight: Int,
            startWidth: Int,
            startHeight: Int,
            baseStartY: Int,
            dp: (Float) -> Int,
        ): PortraitShoulderComboGeometry {
            val initialComboY = controlsTop - baseComboHeight - dp(10f)
            val shoulderGapY = min(initialComboY - lrHeight - dp(8f), controlsTop - lrHeight - dp(12f))
            val effShoulderY = max(shoulderGapY, extraBarY + utilSize + dp(8f))
            val rightRLeft = width - safeRight - lrWidth

            val effectiveStartY = effShoulderY + (lrHeight - startHeight) / 2

            val minComboY = effShoulderY + lrHeight + dp(6f)
            val maxComboEnd = controlsTop - dp(6f)
            val availableComboSpace = maxComboEnd - minComboY
            val effComboHeight = if (availableComboSpace >= baseComboHeight) {
                baseComboHeight
            } else {
                availableComboSpace.coerceAtLeast(dp(22f))
            }
            val finalComboY = if (maxComboEnd - effComboHeight >= minComboY) {
                initialComboY.coerceIn(minComboY, maxComboEnd - effComboHeight)
            } else {
                minComboY
            }

            return PortraitShoulderComboGeometry(
                buttonL = Rect(safeLeft, effShoulderY, lrWidth, lrHeight),
                buttonR = Rect(rightRLeft, effShoulderY, lrWidth, lrHeight),
                combo1 = Rect(centerX - comboWidth - dp(4f), finalComboY, comboWidth, effComboHeight),
                combo2 = Rect(centerX + dp(4f), finalComboY, comboWidth, effComboHeight),
                start = Rect(centerX - startWidth / 2, effectiveStartY, startWidth, startHeight),
            )
        }
    }

    /**
     * Builds ergonomic side-rail Sega Saturn landscape controls within [safeInsets].
     * Strictly confines side controls to left/right rails and top/bottom controls to reserved bands.
     */
    private fun buildSidePillarUtilityGrid(
        pillarX: Int,
        pillarWidth: Int,
        startY: Int,
        maxBottomY: Int,
        preferredItemSize: Int,
        gap: Int,
        components: List<LayoutComponent>,
    ): List<PositionedLayoutComponent> {
        if (components.isEmpty() || pillarWidth <= 0 || maxBottomY <= startY) return emptyList()
        // Symmetric 2x2 Landscape wing grid (SAT-060: >=30..42dp crisp targets, never 14dp dots!)
        val cols = 2.coerceAtMost(components.size).coerceAtLeast(1)
        val rows = (components.size + cols - 1) / cols
        val maxWSize = ((pillarWidth - (cols - 1) * gap) / cols)
        val availH = maxBottomY - startY
        val maxHSize = ((availH - (rows - 1) * gap) / rows)
        val itemSize = min(preferredItemSize, min(maxWSize, maxHSize)).coerceAtLeast(dp(30f))
        if (maxWSize < dp(24f) || maxHSize < dp(24f)) return emptyList()

        val result = mutableListOf<PositionedLayoutComponent>()
        var idx = 0
        for (r in 0 until rows) {
            val rowCount = min(cols, components.size - idx)
            val rowWidth = rowCount * itemSize + (rowCount - 1) * gap
            val rowStartX = pillarX + ((pillarWidth - rowWidth) / 2).coerceAtLeast(0)
            val y = startY + r * (itemSize + gap)
            if (y + itemSize > maxBottomY) break
            for (c in 0 until rowCount) {
                result += PositionedLayoutComponent(
                    Rect(rowStartX + c * (itemSize + gap), y, itemSize, itemSize),
                    components[idx++],
                )
            }
        }
        return result
    }

    private fun buildLandscapeControls(
        width: Int,
        height: Int,
        safeInsets: Insets,
        screenBounds: Rect? = null,
    ): List<PositionedLayoutComponent> {
        val safeLeft = safeInsets.left
        val safeTop = safeInsets.top
        val safeRight = safeInsets.right
        val safeBottom = safeInsets.bottom
        val centerX = safeLeft + (width - safeLeft - safeRight) / 2
        val bottomAnchor = height - safeBottom

        val compactHeight = (bottomAnchor - safeTop) < dp(320f)
        val utilGap = dp(4f)
        val LANDSCAPE_HOTKEY_MIN_DP = 44f
        // Reserve 6dp top + 2x44dp + 6dp gap + 12dp vertical clearance = 112dp ABOVE shoulders/extra controls
        val landscapeHotkeyReservePx = dp(if (compactHeight) 96f else 112f)
        val utilPrefSize = dp(if (compactHeight) 38f else LANDSCAPE_HOTKEY_MIN_DP)

        val edgeAnchorMargin = dp(4f)
        val pillarPad = edgeAnchorMargin
        val leftPillarW = if (screenBounds != null) (screenBounds.x - safeLeft - pillarPad).coerceAtLeast(0) else 0
        val rightPillarX = if (screenBounds != null) screenBounds.x + screenBounds.width + pillarPad else width
        val rightPillarW = if (screenBounds != null) (width - safeRight - rightPillarX).coerceAtLeast(0) else 0
        val useSidePillars = screenBounds != null && leftPillarW >= dp(84f) && rightPillarW >= dp(84f)

        val baseDpadSize = dp(if (compactHeight) 124f else 142f)
        val bezelInvariantRail = baseDpadSize
        val dpadSize = if (useSidePillars) min(bezelInvariantRail, leftPillarW) else bezelInvariantRail
        val baseFaceW = dp(if (compactHeight) 162f else 184f)
        val faceButtonsWidth = if (useSidePillars) min(baseFaceW, rightPillarW) else baseFaceW
        val faceButtonsHeight = ((faceButtonsWidth * 0.72f).toInt()).coerceAtMost(dp(if (compactHeight) 116f else 132f))

        val controls = mutableListOf<PositionedLayoutComponent>()

        val coreAndLeftUtils = listOf(
            LayoutComponent.BUTTON_PAUSE,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
            LayoutComponent.BUTTON_QUICK_SAVE,
            LayoutComponent.BUTTON_QUICK_LOAD,
            LayoutComponent.BUTTON_REWIND,
        )
        val rightUtils = listOf(
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
            LayoutComponent.BUTTON_SCREENSHOT,
            LayoutComponent.BUTTON_TRANSLATE,
            LayoutComponent.BUTTON_DISC_SWAP,
            LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
        )

        val dpadY = bottomAnchor - dpadSize
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.ANALOG_STICK)

        val faceButtonsX = width - safeRight - faceButtonsWidth
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)

        val baseRightStickSize = dp(if (compactHeight) 72f else 82f)
        val rightStickSize = if (useSidePillars) min(baseRightStickSize, rightPillarW) else baseRightStickSize
        val rightStickY = faceButtonsY - rightStickSize - dp(6f)

        val belowHotkeysY = safeTop + landscapeHotkeyReservePx
        if (useSidePillars) {
            val lrH = dp(32f)
            val lrW = min(dp(68f), (leftPillarW * 0.52f).toInt().coerceAtLeast(dp(44f)))
            val rW = min(dp(68f), (rightPillarW * 0.52f).toInt().coerceAtLeast(dp(44f)))
            val shoulderY = belowHotkeysY.coerceAtMost((dpadY - lrH - dp(6f)).coerceAtLeast(belowHotkeysY))
            controls += PositionedLayoutComponent(Rect(safeLeft, shoulderY, lrW, lrH), LayoutComponent.BUTTON_L)
            controls += PositionedLayoutComponent(Rect(width - safeRight - rW, shoulderY, rW, lrH), LayoutComponent.BUTTON_R)

            val startW = min(dp(60f), (leftPillarW - lrW - dp(6f)).coerceAtLeast(dp(38f)))
            val startH = dp(30f)
            controls += PositionedLayoutComponent(
                Rect(safeLeft + leftPillarW - startW, shoulderY, startW, startH),
                LayoutComponent.BUTTON_START,
            )

            val comboH = dp(24f)
            val combo1W = min(dp(56f), leftPillarW)
            var leftUtilsTop = shoulderY + lrH + dp(6f)
            if (leftUtilsTop + comboH + dp(6f) <= dpadY) {
                controls += PositionedLayoutComponent(
                    Rect(safeLeft, leftUtilsTop, combo1W, comboH),
                    LayoutComponent.BUTTON_COMBO_1,
                )
                leftUtilsTop += comboH + dp(4f)
            }
            controls += buildSidePillarUtilityGrid(
                pillarX = safeLeft,
                pillarWidth = leftPillarW,
                startY = leftUtilsTop,
                maxBottomY = dpadY - dp(4f),
                preferredItemSize = utilPrefSize,
                gap = utilGap,
                components = coreAndLeftUtils,
            )

            val rightStickMinY = shoulderY + lrH + dp(6f)
            val rightLimitY = if (rightStickY >= rightStickMinY) {
                controls += PositionedLayoutComponent(
                    Rect(width - safeRight - rightStickSize, rightStickY, rightStickSize, rightStickSize),
                    LayoutComponent.RIGHT_STICK,
                )
                rightStickY
            } else {
                faceButtonsY
            }

            val combo2W = min(dp(56f), (rightPillarW - rW - dp(6f)).coerceAtLeast(dp(36f)))
            val rightUtilsTop = shoulderY + lrH + dp(6f)
            if (combo2W >= dp(36f) && shoulderY + comboH + dp(4f) <= rightLimitY) {
                controls += PositionedLayoutComponent(
                    Rect(rightPillarX, shoulderY, combo2W, comboH),
                    LayoutComponent.BUTTON_COMBO_2,
                )
            }
            controls += buildSidePillarUtilityGrid(
                pillarX = rightPillarX,
                pillarWidth = rightPillarW,
                startY = rightUtilsTop,
                maxBottomY = rightLimitY - dp(4f),
                preferredItemSize = utilPrefSize,
                gap = utilGap,
                components = rightUtils,
            )
            return controls
        }

        val lrWidth = dp(76f)
        val lrHeight = dp(36f)
        val utilSize = dp(if (compactHeight) 36f else 42f)

        controls += PositionedLayoutComponent(Rect(safeLeft, belowHotkeysY, lrWidth, lrHeight), LayoutComponent.BUTTON_L)
        controls += PositionedLayoutComponent(Rect(width - safeRight - lrWidth, belowHotkeysY, lrWidth, lrHeight), LayoutComponent.BUTTON_R)

        controls += centeredStrip(centerX, safeTop, utilSize, utilGap, listOf(LayoutComponent.BUTTON_PAUSE, LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS))
        controls += centeredStrip(
            centerX,
            safeTop + utilSize + dp(4f),
            utilSize,
            utilGap,
            listOf(
                LayoutComponent.BUTTON_QUICK_SAVE,
                LayoutComponent.BUTTON_QUICK_LOAD,
                LayoutComponent.BUTTON_REWIND,
                LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
                LayoutComponent.BUTTON_SCREENSHOT,
                LayoutComponent.BUTTON_TRANSLATE,
                LayoutComponent.BUTTON_DISC_SWAP,
                LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
            ),
        )

        val startWidth = dp(60f)
        val startHeight = dp(28f)
        controls += PositionedLayoutComponent(
            Rect(centerX - startWidth / 2, bottomAnchor - startHeight, startWidth, startHeight),
            LayoutComponent.BUTTON_START,
        )

        val rightStickMinY = safeTop + lrHeight + dp(6f)
        if (rightStickY >= rightStickMinY) {
            controls += PositionedLayoutComponent(
                Rect(width - safeRight - rightStickSize, rightStickY, rightStickSize, rightStickSize),
                LayoutComponent.RIGHT_STICK,
            )
        }

        val comboWidth = dp(58f)
        val comboHeight = dp(26f)
        val comboY = safeTop + lrHeight + dp(8f)
        if (comboY + comboHeight + dp(6f) <= dpadY) {
            controls += PositionedLayoutComponent(
                Rect(safeLeft, comboY, comboWidth, comboHeight),
                LayoutComponent.BUTTON_COMBO_1,
            )
        }
        val rightLimitY = if (rightStickY >= rightStickMinY) rightStickY else faceButtonsY
        if (comboY + comboHeight + dp(6f) <= rightLimitY) {
            controls += PositionedLayoutComponent(
                Rect(width - safeRight - comboWidth, comboY, comboWidth, comboHeight),
                LayoutComponent.BUTTON_COMBO_2,
            )
        }

        return controls
    }

    /**
     * Tailored Sega ST-V Arcade landscape preset:
     * D-Pad + Coin (top-left) + 1P Start + 5 arcade buttons, placed inside side pillars when available.
     */
    private fun buildStvLandscapeControls(
        width: Int,
        height: Int,
        safeInsets: Insets,
        screenBounds: Rect? = null,
    ): List<PositionedLayoutComponent> {
        val safeLeft = safeInsets.left
        val safeTop = safeInsets.top
        val safeRight = safeInsets.right
        val safeBottom = safeInsets.bottom
        val centerX = safeLeft + (width - safeLeft - safeRight) / 2
        val bottomAnchor = height - safeBottom

        val compactHeight = (bottomAnchor - safeTop) < dp(320f)
        val utilGap = dp(4f)
        val LANDSCAPE_HOTKEY_MIN_DP = 44f
        val landscapeHotkeyReservePx = dp(if (compactHeight) 96f else 112f)
        val utilPrefSize = dp(if (compactHeight) 38f else LANDSCAPE_HOTKEY_MIN_DP)

        val pillarPad = dp(4f)
        val leftPillarW = if (screenBounds != null) (screenBounds.x - safeLeft - pillarPad).coerceAtLeast(0) else 0
        val rightPillarX = if (screenBounds != null) screenBounds.x + screenBounds.width + pillarPad else width
        val rightPillarW = if (screenBounds != null) (width - safeRight - rightPillarX).coerceAtLeast(0) else 0
        val useSidePillars = screenBounds != null && leftPillarW >= dp(84f) && rightPillarW >= dp(84f)

        val baseDpadSize = dp(if (compactHeight) 124f else 142f)
        val dpadSize = if (useSidePillars) min(baseDpadSize, leftPillarW) else baseDpadSize
        val baseFaceW = dp(if (compactHeight) 162f else 184f)
        val faceButtonsWidth = if (useSidePillars) min(baseFaceW, rightPillarW) else baseFaceW
        val faceButtonsHeight = ((faceButtonsWidth * 0.72f).toInt()).coerceAtMost(dp(if (compactHeight) 116f else 132f))

        val coinHeight = dp(32f)
        val controls = mutableListOf<PositionedLayoutComponent>()

        val dpadY = bottomAnchor - dpadSize
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.ANALOG_STICK)

        val faceButtonsX = width - safeRight - faceButtonsWidth
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)

        val belowHotkeysY = safeTop + landscapeHotkeyReservePx
        if (useSidePillars) {
            val coinW = dp(64f)
            controls += PositionedLayoutComponent(Rect(safeLeft, belowHotkeysY, coinW, coinHeight), LayoutComponent.BUTTON_L)
            val startW = min(dp(60f), (leftPillarW - coinW - dp(4f)).coerceAtLeast(dp(34f)))
            controls += PositionedLayoutComponent(
                Rect(safeLeft + leftPillarW - startW, belowHotkeysY, startW, dp(28f)),
                LayoutComponent.BUTTON_START,
            )
            val svcW = dp(60f)
            val testW = min(dp(60f), (rightPillarW - svcW - dp(4f)).coerceAtLeast(dp(34f)))
            controls += PositionedLayoutComponent(
                Rect(rightPillarX, belowHotkeysY, svcW, dp(28f)),
                LayoutComponent.BUTTON_R,
            )
            controls += PositionedLayoutComponent(
                Rect(width - safeRight - testW, belowHotkeysY, testW, dp(28f)),
                LayoutComponent.BUTTON_COMBO_1,
            )
            val utilsTop = belowHotkeysY + coinHeight + dp(6f)
            // Always place TOGGLE_ANALOG_STICK first (row 0) so rule22 holds across compact side pillars
            val leftComps = listOf(
                LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
                LayoutComponent.BUTTON_PAUSE,
                LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
                LayoutComponent.BUTTON_QUICK_SAVE,
                LayoutComponent.BUTTON_QUICK_LOAD,
            )
            val leftGrid = buildSidePillarUtilityGrid(
                pillarX = safeLeft,
                pillarWidth = leftPillarW,
                startY = utilsTop,
                maxBottomY = dpadY - dp(4f),
                preferredItemSize = utilPrefSize,
                gap = utilGap,
                components = leftComps,
            )
            controls += leftGrid
            if (leftGrid.none { it.component == LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK }) {
                val toggleSz = dp(28f).coerceAtMost((leftPillarW - dp(8f)).coerceAtLeast(dp(20f)))
                val toggleY = (belowHotkeysY + coinHeight + dp(4f)).coerceAtMost((dpadY - toggleSz - dp(2f)).coerceAtLeast(safeTop))
                controls += PositionedLayoutComponent(
                    Rect(safeLeft, toggleY, toggleSz, toggleSz),
                    LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
                )
            }
            controls += buildSidePillarUtilityGrid(
                pillarX = rightPillarX,
                pillarWidth = rightPillarW,
                startY = utilsTop,
                maxBottomY = faceButtonsY - dp(4f),
                preferredItemSize = utilPrefSize,
                gap = utilGap,
                components = listOf(
                    LayoutComponent.BUTTON_REWIND,
                    LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
                    LayoutComponent.BUTTON_SCREENSHOT,
                    LayoutComponent.BUTTON_TRANSLATE,
                ),
            )
            return controls
        }

        val coinWidth = dp(68f)
        val utilSize = dp(if (compactHeight) 36f else 42f)
        controls += PositionedLayoutComponent(Rect(safeLeft, belowHotkeysY, coinWidth, coinHeight), LayoutComponent.BUTTON_L)
        val svcWidth = dp(58f)
        controls += PositionedLayoutComponent(
            Rect(width - safeRight - svcWidth, belowHotkeysY, svcWidth, dp(28f)),
            LayoutComponent.BUTTON_R,
        )
        controls += PositionedLayoutComponent(
            Rect(width - safeRight - svcWidth, belowHotkeysY + dp(32f), svcWidth, dp(26f)),
            LayoutComponent.BUTTON_COMBO_1,
        )

        controls += centeredStrip(
            centerX,
            safeTop,
            utilSize,
            utilGap,
            listOf(LayoutComponent.BUTTON_PAUSE, LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS),
        )
        controls += centeredStrip(
            centerX,
            safeTop + utilSize + dp(4f),
            utilSize,
            utilGap,
            listOf(
                LayoutComponent.BUTTON_QUICK_SAVE,
                LayoutComponent.BUTTON_QUICK_LOAD,
                LayoutComponent.BUTTON_REWIND,
                LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
                LayoutComponent.BUTTON_SCREENSHOT,
                LayoutComponent.BUTTON_TRANSLATE,
                LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
            ),
        )

        val startWidth = dp(74f)
        val startHeight = dp(28f)
        controls += PositionedLayoutComponent(
            Rect(centerX - startWidth / 2, bottomAnchor - startHeight, startWidth, startHeight),
            LayoutComponent.BUTTON_START,
        )

        return controls
    }

    fun buildDefaultLayout(
        variant: UILayoutVariant,
        layoutId: java.util.UUID? = null,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): UILayout {
        val width = variant.uiSize.x
        val height = variant.uiSize.y
        val orientation = variant.orientation
        val folds = variant.folds
        val mainDisplay = variant.displays.mainScreenDisplay
        val secondaryDisplay = variant.displays.secondaryScreenDisplay
        val mainDisplayInsets = variant.uiInsets

        if (secondaryDisplay == null) {
            if (orientation == Orientation.LANDSCAPE) {
                if (layoutId == LayoutConfiguration.PROPORTIONAL_LANDSCAPE_ID ||
                    layoutId == LayoutConfiguration.UNEVEN_LANDSCAPE_ID
                ) {
                    return UILayout(buildProportionalLandscapeLayout(width, height, mainDisplayInsets, consoleSystem), ScreenLayout())
                } else if (layoutId == LayoutConfiguration.FULLSCREEN_LANDSCAPE_ID) {
                    return UILayout(buildFullscreenLandscapeLayout(width, height, mainDisplayInsets, consoleSystem), ScreenLayout())
                }
            } else if (orientation == Orientation.PORTRAIT && layoutId == LayoutConfiguration.EVEN_PORTRAIT_ID) {
                return UILayout(buildDefaultPortraitLayout(width, height, mainDisplayInsets, consoleSystem = consoleSystem), ScreenLayout())
            }
        }

        val (mainScreenLayout, secondaryScreenLayout) = if (secondaryDisplay != null) {
            val mainLayout = when (orientation) {
                Orientation.PORTRAIT -> buildDefaultPortraitLayout(width, height, mainDisplayInsets, LayoutComponent.SATURN_SCREEN, consoleSystem)
                Orientation.LANDSCAPE -> buildDefaultLandscapeLayout(width, height, mainDisplayInsets, LayoutComponent.SATURN_SCREEN, consoleSystem)
            }
            if (mainDisplay.type == LayoutDisplay.Type.BUILT_IN && secondaryDisplay.type == LayoutDisplay.Type.BUILT_IN && mainDisplay.isDefaultDisplay) {
                buildSingleScreenLayout(width, height, LayoutComponent.SATURN_SCREEN) to buildSingleScreenLayout(secondaryDisplay.width, secondaryDisplay.height, LayoutComponent.SATURN_SCREEN)
            } else {
                mainLayout to buildSingleScreenLayout(secondaryDisplay.width, secondaryDisplay.height, LayoutComponent.SATURN_SCREEN)
            }
        } else {
            val mainScreenLayout = when (orientation) {
                Orientation.PORTRAIT -> {
                    if (folds.any { it.orientation == Orientation.LANDSCAPE }) {
                        buildDefaultFoldingPortraitLayout(width, height, folds, mainDisplayInsets, consoleSystem)
                    } else {
                        buildDefaultPortraitLayout(width, height, mainDisplayInsets, consoleSystem = consoleSystem)
                    }
                }
                Orientation.LANDSCAPE -> {
                    if (folds.any { it.orientation == Orientation.PORTRAIT }) {
                        buildDefaultFoldingLandscapeLayout(width, height, folds, mainDisplayInsets, consoleSystem)
                    } else {
                        buildDefaultLandscapeLayout(width, height, mainDisplayInsets, consoleSystem = consoleSystem)
                    }
                }
            }
            mainScreenLayout to ScreenLayout()
        }

        return UILayout(mainScreenLayout, secondaryScreenLayout)
    }

    private fun buildDefaultPortraitLayout(
        width: Int,
        height: Int,
        insets: Insets,
        singleScreenComponent: LayoutComponent? = null,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ScreenLayout {
        require(singleScreenComponent?.isScreen() != false) { "When specifying a single screen component, it must be a screen component" }

        val skinEnabled = isConsoleSkinEnabled() || isImageBezelEnabled()
        val safe = effectiveInsets(insets)
        val skinSideInset = if (skinEnabled) dp(6f) else 0
        val safeLeft = safe.left + skinSideInset
        val safeRight = safe.right + skinSideInset
        // Anchor viewport cleanly below status bar / display cutout; PortraitDockBar sits directly BELOW viewport
        val safeTop = if (skinEnabled) max(safe.top, dp(28f)) else safe.top
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(120)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(240)
        val portraitBelowViewportDockReservePx = dp(56f)

        val isStv = consoleSystem == SaturnConsoleSystem.SEGA_STV
        val minDeckHeight = portraitBelowViewportDockReservePx + dp(
            when {
                isStv && skinEnabled -> 218f
                isStv -> 200f
                skinEnabled -> 306f
                else -> 286f
            },
        )
        val minScreenHeight = (safeHeight * 0.34f).toInt()
        val maxScreenBudget = (safeHeight - minDeckHeight).coerceAtLeast(minScreenHeight)

        val ratio = resolveConfiguredAspectRatio(safeWidth, maxScreenBudget)
        var singleW = safeWidth
        var singleH = (singleW / ratio).toInt()
        if (singleH > maxScreenBudget) {
            singleH = maxScreenBudget
            singleW = (singleH * ratio).toInt().coerceAtMost(safeWidth)
        }
        val screenArea = Rect(safeLeft + (safeWidth - singleW) / 2, safeTop, singleW, singleH)
        val screenComponents = arrayOf(
            PositionedLayoutComponent(screenArea, singleScreenComponent ?: LayoutComponent.SATURN_SCREEN)
        )

        val screensBottom = safeTop + singleH
        val controlsDeckTopY = screensBottom + portraitBelowViewportDockReservePx
        val bottomAnchor = height - safeBottom
        val controls = if (isStv) {
            buildStvPortraitControls(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                deckTopY = controlsDeckTopY,
                bottomAnchor = bottomAnchor,
                skinEnabled = skinEnabled,
            )
        } else {
            buildPortraitControls(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                deckTopY = controlsDeckTopY,
                bottomAnchor = bottomAnchor,
                skinEnabled = skinEnabled,
            )
        }

        return ScreenLayout(listOf(*screenComponents) + controls)
    }

    private fun buildDefaultLandscapeLayout(
        width: Int,
        height: Int,
        insets: Insets,
        singleScreenComponent: LayoutComponent? = null,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ScreenLayout {
        require(singleScreenComponent?.isScreen() != false) { "When specifying a single screen component, it must be a screen component" }

        val safe = effectiveInsets(insets)

        val isStv = consoleSystem == SaturnConsoleSystem.SEGA_STV
        val centerAreaTop = insets.top
        val centerAreaHeight = (height - insets.top - insets.bottom).coerceAtLeast(180)
        val availWidth = (width - insets.left - insets.right).coerceAtLeast(240)

        val screenArea = centerScreenIn(availWidth, centerAreaHeight)
        val centeredX = (insets.left + screenArea.x).coerceIn(insets.left, (width - insets.right - screenArea.width).coerceAtLeast(insets.left))
        val offsetScreen = Rect(
            centeredX,
            centerAreaTop + screenArea.y,
            screenArea.width,
            screenArea.height,
        )
        val screenComponents = arrayOf(
            PositionedLayoutComponent(offsetScreen, singleScreenComponent ?: LayoutComponent.SATURN_SCREEN)
        )

        val controls = if (isStv) {
            buildStvLandscapeControls(width, height, safe, offsetScreen)
        } else {
            buildLandscapeControls(width, height, safe, offsetScreen)
        }
        return ScreenLayout(listOf(*screenComponents) + controls)
    }

    private fun buildDefaultFoldingPortraitLayout(
        width: Int,
        height: Int,
        folds: List<ScreenFold>,
        insets: Insets,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ScreenLayout {
        val mainFold = folds.first()
        val safe = effectiveInsets(insets)
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(120)

        var screenWidth = safeWidth
        var screenHeight = (safeWidth / consoleAspectRatio).toInt()
        val topHalfHeight = (mainFold.foldBounds.y - safeTop).coerceAtLeast(60)
        if (screenHeight > topHalfHeight) {
            screenHeight = topHalfHeight
            screenWidth = (screenHeight * consoleAspectRatio).toInt().coerceAtMost(safeWidth)
        }
        val screenMargin = (safeWidth - screenWidth) / 2
        val screenView = Rect(safeLeft + screenMargin, mainFold.foldBounds.y - screenHeight, screenWidth, screenHeight)

        val skinEnabled = isConsoleSkinEnabled() || isImageBezelEnabled()
        val controls = if (consoleSystem == SaturnConsoleSystem.SEGA_STV) {
            buildStvPortraitControls(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                deckTopY = mainFold.foldBounds.bottom,
                bottomAnchor = height - safeBottom,
                skinEnabled = skinEnabled,
            )
        } else {
            buildPortraitControls(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                deckTopY = mainFold.foldBounds.bottom,
                bottomAnchor = height - safeBottom,
                skinEnabled = skinEnabled,
            )
        }

        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenView, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }

    private fun buildDefaultFoldingLandscapeLayout(
        width: Int,
        height: Int,
        folds: List<ScreenFold>,
        insets: Insets,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ScreenLayout {
        val mainFold = folds.first()
        val safe = effectiveInsets(insets)
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(120)

        var screenWidth = (mainFold.foldBounds.x - safeLeft).coerceAtLeast(60)
        var screenHeight = (screenWidth / consoleAspectRatio).toInt()
        if (screenHeight > safeHeight) {
            screenHeight = safeHeight
            screenWidth = (safeHeight * consoleAspectRatio).toInt()
        }

        val topReserve = dp(44f)
        val screenYPos = if (screenHeight < safeHeight - topReserve) {
            safeTop + topReserve
        } else {
            safeTop
        }

        val screenView = Rect(mainFold.foldBounds.x - screenWidth, screenYPos, screenWidth, screenHeight)
        val controls = if (consoleSystem == SaturnConsoleSystem.SEGA_STV) {
            buildStvLandscapeControls(width, height, safe)
        } else {
            buildLandscapeControls(width, height, safe)
        }

        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenView, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }

    private fun buildSingleScreenLayout(width: Int, height: Int, screenComponent: LayoutComponent): ScreenLayout {
        val screenView = centerScreenIn(width, height)
        val positionedScreenComponent = PositionedLayoutComponent(screenView, screenComponent)
        return ScreenLayout(listOf(positionedScreenComponent))
    }

    private fun centerScreenIn(width: Int, height: Int): Rect {
        val targetAspect = resolveConfiguredAspectRatio(width, height)
        val areaAspectRatio = width.toFloat() / height.coerceAtLeast(1)
        return if (areaAspectRatio > targetAspect) {
            val scaledWidth = (height * targetAspect).toInt().coerceIn(1, width)
            Rect((width - scaledWidth) / 2, 0, scaledWidth, height)
        } else {
            val scaledHeight = (width / targetAspect).toInt().coerceIn(1, height)
            Rect(0, (height - scaledHeight) / 2, width, scaledHeight)
        }
    }

    private fun getDisplaySafeInsets(display: LayoutDisplay): Insets {
        if (!display.isDefaultDisplay) {
            return Insets.Zero
        }

        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (prefs.getBoolean("system_ignore_display_cutout_in_layouts", false)) {
            return Insets.Zero
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return Insets.Zero
        }

        val windowManager = context.getSystemService<WindowManager>() ?: return Insets.Zero

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cutoutInsets = windowManager.currentWindowMetrics.windowInsets.getInsets(
                WindowInsets.Type.displayCutout() or WindowInsets.Type.navigationBars()
            )
            Insets(cutoutInsets.left, cutoutInsets.top, cutoutInsets.right, cutoutInsets.bottom)
        } else {
            @Suppress("DEPRECATION")
            val displayCutout = windowManager.defaultDisplay.cutout ?: return Insets.Zero
            Insets(displayCutout.safeInsetLeft, displayCutout.safeInsetTop, displayCutout.safeInsetRight, displayCutout.safeInsetBottom)
        }
    }

    fun buildProportionalLandscapeLayout(
        width: Int,
        height: Int,
        insets: Insets,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ScreenLayout {
        val safe = effectiveInsets(insets)
        val isStv = consoleSystem == SaturnConsoleSystem.SEGA_STV
        val availWidth = (width - insets.left - insets.right).coerceAtLeast(240)
        val centerAreaHeight = (height - insets.top - insets.bottom).coerceAtLeast(180)
        val centerAreaTop = insets.top

        val targetAspect = resolveConfiguredAspectRatio(availWidth, centerAreaHeight)
        var sWidth = (centerAreaHeight * targetAspect).toInt()
        var sHeight = centerAreaHeight
        if (sWidth > availWidth) {
            sWidth = availWidth
            sHeight = (sWidth / targetAspect).toInt()
        }
        val x = (insets.left + (availWidth - sWidth) / 2).coerceIn(insets.left, (width - insets.right - sWidth).coerceAtLeast(insets.left))
        val y = centerAreaTop + (centerAreaHeight - sHeight) / 2
        val screenRect = Rect(x, y, sWidth, sHeight)

        val controls = if (isStv) {
            buildStvLandscapeControls(width, height, safe, screenRect)
        } else {
            buildLandscapeControls(width, height, safe, screenRect)
        }
        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenRect, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }

    fun buildFullscreenLandscapeLayout(
        width: Int,
        height: Int,
        insets: Insets,
        consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ScreenLayout {
        val safe = effectiveInsets(insets)
        val screenRect = Rect(0, 0, width, height)
        val controls = if (consoleSystem == SaturnConsoleSystem.SEGA_STV) {
            buildStvLandscapeControls(width, height, safe)
        } else {
            buildLandscapeControls(width, height, safe)
        }

        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenRect, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }
}
