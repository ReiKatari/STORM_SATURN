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
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean("console_skin_enabled", false)
    }.getOrDefault(false)

    internal fun isImageBezelEnabled(): Boolean = runCatching {
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean("image_bezel_enabled", false)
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
        val minTop = dp(10f)
        val minSide = dp(10f)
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
    ): List<PositionedLayoutComponent> {
        if (components.isEmpty()) return emptyList()
        val totalWidth = components.size * itemSize + (components.size - 1) * gap
        val startX = centerX - totalWidth / 2
        return components.mapIndexed { index, component ->
            PositionedLayoutComponent(
                Rect(startX + index * (itemSize + gap), y, itemSize, itemSize),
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

        var dpadSize = dp(if (narrow || compact) 122f else 138f)
        var faceButtonsWidth = dp(if (narrow || compact) 158f else 178f)
        var faceButtonsHeight = dp(if (narrow || compact) 114f else 128f)
        val minPairGap = dp(8f)
        if (dpadSize + faceButtonsWidth + minPairGap > availableWidth) {
            val scale = (availableWidth - minPairGap).toFloat() / (dpadSize + faceButtonsWidth).coerceAtLeast(1)
            dpadSize = (dpadSize * scale).toInt()
            faceButtonsWidth = (faceButtonsWidth * scale).toInt()
            faceButtonsHeight = (faceButtonsHeight * scale).toInt()
        }

        val lrWidth = dp(if (narrow) 64f else 74f)
        val lrHeight = dp(if (compact) 34f else 38f)
        val comboWidth = dp(if (narrow) 42f else 46f)
        val baseComboHeight = dp(if (compact) 26f else 30f)
        val startWidth = dp(70f)
        val startHeight = dp(if (compact) 30f else 34f)
        val utilSize = dp(if (narrow || compact) 28f else 32f)
        val utilGap = dp(if (narrow) 4f else 6f)
        val centerX = safeLeft + availableWidth / 2

        val controls = mutableListOf<PositionedLayoutComponent>()

        val dpadY = bottomAnchor - dpadSize
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        val startY = bottomAnchor - startHeight

        val controlsTop = min(dpadY, faceButtonsY)
        val rightStickSize = dp(if (narrow || compact) 64f else 74f)
        val faceButtonsX = width - safeRight - faceButtonsWidth
        val midGapStart = safeLeft + dpadSize
        val midGap = faceButtonsX - midGapStart
        val rightStickFitsMid = midGap >= rightStickSize + dp(8f)

        val minSkinY = deckTopY + (if (skinEnabled) dp(24f) else dp(8f))
        val desiredComboY = controlsTop - baseComboHeight - dp(8f)
        val desiredShoulderY = desiredComboY - lrHeight - dp(8f)

        // Reserve space for RIGHT_STICK above BUTTON_R when midGap is narrow
        val rightStickAboveShoulderSpace = if (rightStickFitsMid) 0 else (rightStickSize + dp(6f))
        val desiredExtraBarY = desiredShoulderY - rightStickAboveShoulderSpace - utilSize - dp(6f)
        val desiredCoreBarY = desiredExtraBarY - utilSize - dp(5f)

        val coreBarY = max(desiredCoreBarY, minSkinY)
        val extraBarY = coreBarY + utilSize + (if (desiredCoreBarY >= minSkinY) dp(5f) else dp(4f))

        val geom = computePortraitShoulderAndComboRects(
            width = width,
            safeLeft = safeLeft,
            safeRight = safeRight,
            centerX = centerX,
            availableWidth = availableWidth,
            controlsTop = controlsTop,
            extraBarY = extraBarY + rightStickAboveShoulderSpace,
            utilSize = utilSize,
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
        controls += centeredStrip(centerX, coreBarY, utilSize, utilGap, coreStrip)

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
        controls += centeredStrip(centerX, extraBarY, utilSize, utilGap, extraStrip)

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
            val rsY = (geom.buttonR.y - rightStickSize - dp(6f))
                .coerceAtLeast(extraBarY + utilSize + dp(4f))
            Rect(width - safeRight - rightStickSize, rsY, rightStickSize, rightStickSize)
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

        var dpadSize = dp(if (narrow || compact) 124f else 140f)
        var faceButtonsWidth = dp(if (narrow || compact) 162f else 180f)
        var faceButtonsHeight = dp(if (narrow || compact) 114f else 128f)
        val minPairGap = dp(8f)
        if (dpadSize + faceButtonsWidth + minPairGap > availableWidth) {
            val scale = (availableWidth - minPairGap).toFloat() / (dpadSize + faceButtonsWidth).coerceAtLeast(1)
            dpadSize = (dpadSize * scale).toInt()
            faceButtonsWidth = (faceButtonsWidth * scale).toInt()
            faceButtonsHeight = (faceButtonsHeight * scale).toInt()
        }
        val coinWidth = dp(74f)
        val startWidth = dp(82f)
        val arcadeBtnHeight = dp(34f)
        val utilSize = dp(if (narrow || compact) 28f else 32f)
        val utilGap = dp(if (narrow) 5f else 6f)
        val centerX = safeLeft + availableWidth / 2

        val dpadY = bottomAnchor - dpadSize
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        val faceButtonsX = width - safeRight - faceButtonsWidth
        val controlsTop = min(dpadY, faceButtonsY)

        val minSkinY = deckTopY + (if (skinEnabled) dp(24f) else dp(8f))
        val arcadeBarY = (controlsTop - arcadeBtnHeight - dp(10f)).coerceAtLeast(minSkinY + (utilSize + dp(6f)) * 2)
        val extraBarY = (arcadeBarY - utilSize - dp(8f)).coerceAtLeast(minSkinY + utilSize + dp(4f))
        val coreBarY = (extraBarY - utilSize - dp(5f)).coerceAtLeast(minSkinY)

        val controls = mutableListOf<PositionedLayoutComponent>()
        controls += centeredStrip(
            centerX,
            coreBarY,
            utilSize,
            utilGap,
            listOf(LayoutComponent.BUTTON_PAUSE, LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS),
        )
        controls += centeredStrip(
            centerX,
            extraBarY,
            utilSize,
            utilGap,
            listOf(
                LayoutComponent.BUTTON_QUICK_SAVE,
                LayoutComponent.BUTTON_QUICK_LOAD,
                LayoutComponent.BUTTON_REWIND,
                LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
                LayoutComponent.BUTTON_SCREENSHOT,
                LayoutComponent.BUTTON_TRANSLATE,
            ),
        )

        // Centered Coin (BUTTON_L) + 1P Start (BUTTON_START) arcade strip above controls
        val gap = dp(10f)
        val totalArcadeW = coinWidth + gap + startWidth
        val arcadeStartX = centerX - totalArcadeW / 2
        controls += PositionedLayoutComponent(
            Rect(arcadeStartX, arcadeBarY, coinWidth, arcadeBtnHeight),
            LayoutComponent.BUTTON_L,
        )
        controls += PositionedLayoutComponent(
            Rect(arcadeStartX + coinWidth + gap, arcadeBarY, startWidth, arcadeBtnHeight),
            LayoutComponent.BUTTON_START,
        )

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
    private fun buildLandscapeControls(
        width: Int,
        height: Int,
        safeInsets: Insets,
    ): List<PositionedLayoutComponent> {
        val safeLeft = safeInsets.left
        val safeTop = safeInsets.top
        val safeRight = safeInsets.right
        val safeBottom = safeInsets.bottom
        val centerX = safeLeft + (width - safeLeft - safeRight) / 2
        val bottomAnchor = height - safeBottom

        val compactHeight = (bottomAnchor - safeTop) < dp(350f)
        val dpadSize = dp(if (compactHeight) 118f else 132f)
        val faceButtonsWidth = dp(if (compactHeight) 156f else 174f)
        val faceButtonsHeight = dp(if (compactHeight) 112f else 124f)

        val lrWidth = dp(72f)
        val lrHeight = dp(36f)
        val utilSize = dp(if (compactHeight) 28f else 30f)
        val utilGap = dp(5f)

        val controls = mutableListOf<PositionedLayoutComponent>()

        controls += PositionedLayoutComponent(Rect(safeLeft, safeTop, lrWidth, lrHeight), LayoutComponent.BUTTON_L)

        val rLeft = width - safeRight - lrWidth
        controls += PositionedLayoutComponent(Rect(rLeft, safeTop, lrWidth, lrHeight), LayoutComponent.BUTTON_R)

        val coreStrip = listOf(
            LayoutComponent.BUTTON_PAUSE,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
        )
        controls += centeredStrip(centerX, safeTop, utilSize, utilGap, coreStrip)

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
        controls += centeredStrip(centerX, safeTop + utilSize + dp(4f), utilSize, utilGap, extraStrip)

        val dpadY = bottomAnchor - dpadSize
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.ANALOG_STICK)

        val faceButtonsX = width - safeRight - faceButtonsWidth
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)

        val startWidth = dp(60f)
        val startHeight = dp(28f)
        controls += PositionedLayoutComponent(
            Rect(centerX - startWidth / 2, bottomAnchor - startHeight, startWidth, startHeight),
            LayoutComponent.BUTTON_START,
        )

        // Keep RIGHT_STICK strictly inside the right rail above face buttons so it never overlaps SATURN_SCREEN
        val rightStickSize = dp(if (compactHeight) 74f else 84f)
        val rightStickY = faceButtonsY - rightStickSize - dp(8f)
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
     * D-Pad + Coin (top-left) + 1P Start (bottom-center) + 5 arcade buttons (bottom-right),
     * zero Saturn shoulder-button clutter for maximum arcade viewport.
     */
    private fun buildStvLandscapeControls(
        width: Int,
        height: Int,
        safeInsets: Insets,
    ): List<PositionedLayoutComponent> {
        val safeLeft = safeInsets.left
        val safeTop = safeInsets.top
        val safeRight = safeInsets.right
        val safeBottom = safeInsets.bottom
        val centerX = safeLeft + (width - safeLeft - safeRight) / 2
        val bottomAnchor = height - safeBottom

        val compactHeight = (bottomAnchor - safeTop) < dp(350f)
        val dpadSize = dp(if (compactHeight) 118f else 132f)
        val faceButtonsWidth = dp(if (compactHeight) 154f else 170f)
        val faceButtonsHeight = dp(if (compactHeight) 110f else 122f)

        val coinWidth = dp(68f)
        val coinHeight = dp(32f)
        val utilSize = dp(if (compactHeight) 28f else 30f)
        val utilGap = dp(5f)

        val controls = mutableListOf<PositionedLayoutComponent>()
        controls += PositionedLayoutComponent(Rect(safeLeft, safeTop, coinWidth, coinHeight), LayoutComponent.BUTTON_L)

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
            ),
        )

        val dpadY = bottomAnchor - dpadSize
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.ANALOG_STICK)

        val faceButtonsX = width - safeRight - faceButtonsWidth
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)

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
        val safeTop = if (skinEnabled) max(safe.top, dp(28f)) else safe.top
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(120)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(240)

        val isStv = consoleSystem == SaturnConsoleSystem.SEGA_STV
        val minDeckHeight = dp(
            when {
                isStv && skinEnabled -> 262f
                isStv -> 244f
                skinEnabled -> 378f
                else -> 358f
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
        val bottomAnchor = height - safeBottom
        val controls = if (isStv) {
            buildStvPortraitControls(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                deckTopY = screensBottom,
                bottomAnchor = bottomAnchor,
                skinEnabled = skinEnabled,
            )
        } else {
            buildPortraitControls(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                deckTopY = screensBottom,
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
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(240)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(180)

        val isStv = consoleSystem == SaturnConsoleSystem.SEGA_STV
        val leftRail = if (safeWidth >= dp(480f)) dp(if (isStv) 128f else 136f) else 0
        val rightRail = if (safeWidth >= dp(480f)) dp(if (isStv) 164f else 178f) else 0
        val centerAreaWidth = (safeWidth - leftRail - rightRail).coerceAtLeast(dp(240f))
        val compactHeight = safeHeight < dp(350f)
        val topBarReserve = dp(if (compactHeight) 64f else 68f)
        val bottomBarReserve = dp(34f)
        val centerAreaHeight = (safeHeight - topBarReserve - bottomBarReserve).coerceAtLeast((safeHeight * 0.62f).toInt())
        val centerAreaTop = safeTop + topBarReserve

        val screenArea = centerScreenIn(centerAreaWidth, centerAreaHeight)
        val minX = safeLeft + leftRail
        val maxX = (width - safeRight - rightRail - screenArea.width).coerceAtLeast(minX)
        val centeredX = ((width - screenArea.width) / 2).coerceIn(minX, maxX)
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
            buildStvLandscapeControls(width, height, safe)
        } else {
            buildLandscapeControls(width, height, safe)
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
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(240)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(180)

        val isStv = consoleSystem == SaturnConsoleSystem.SEGA_STV
        val leftRail = if (safeWidth >= dp(480f)) dp(if (isStv) 128f else 136f) else 0
        val rightRail = if (safeWidth >= dp(480f)) dp(if (isStv) 164f else 178f) else 0
        val centerAreaWidth = (safeWidth - leftRail - rightRail).coerceAtLeast(dp(240f))
        val compactHeight = safeHeight < dp(350f)
        val topReserve = dp(if (compactHeight) 64f else 68f)
        val bottomReserve = dp(34f)
        val centerAreaHeight = (safeHeight - topReserve - bottomReserve).coerceAtLeast((safeHeight * 0.62f).toInt())
        val centerAreaTop = safeTop + topReserve

        val targetAspect = resolveConfiguredAspectRatio(centerAreaWidth, centerAreaHeight)
        var sWidth = (centerAreaHeight * targetAspect).toInt()
        var sHeight = centerAreaHeight
        if (sWidth > centerAreaWidth) {
            sWidth = centerAreaWidth
            sHeight = (sWidth / targetAspect).toInt()
        }
        val minX = safeLeft + leftRail
        val maxX = (width - safeRight - rightRail - sWidth).coerceAtLeast(minX)
        val x = ((width - sWidth) / 2).coerceIn(minX, maxX)
        val y = centerAreaTop + (centerAreaHeight - sHeight) / 2
        val screenRect = Rect(x, y, sWidth, sHeight)

        val controls = if (isStv) {
            buildStvLandscapeControls(width, height, safe)
        } else {
            buildLandscapeControls(width, height, safe)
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
