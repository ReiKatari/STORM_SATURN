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

    private fun isConsoleSkinEnabled(): Boolean = runCatching {
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean("console_skin_enabled", true)
    }.getOrDefault(true)

    private fun effectiveInsets(insets: Insets): Insets {
        val minBottom = dp(4f)
        val minTop = dp(8f)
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
        val availableWidth = (width - safeLeft - safeRight).coerceAtLeast(dp(300f))
        val narrow = availableWidth < dp(380f)
        val compact = availableHeight < dp(290f)

        val dpadSize = dp(if (narrow || compact) 108f else 118f)
        val analogStickSize = dp(if (compact) 86f else 96f)
        val faceButtonsWidth = dp(if (narrow || compact) 144f else 160f)
        val faceButtonsHeight = dp(if (narrow || compact) 104f else 114f)

        val lrWidth = dp(if (narrow) 56f else 64f)
        val lrHeight = dp(32f)
        val comboWidth = dp(42f)
        val comboHeight = dp(28f)
        val startWidth = dp(64f)
        val startHeight = dp(32f)
        val utilSize = dp(if (narrow || compact) 30f else 32f)
        val utilGap = dp(if (narrow) 4f else 5f)
        val centerX = safeLeft + availableWidth / 2

        val controls = mutableListOf<PositionedLayoutComponent>()

        val dpadY = bottomAnchor - dpadSize
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        val startY = bottomAnchor - startHeight

        val baseAnalogY = dpadY - analogStickSize - dp(8f)
        val minSkinY = deckTopY + (if (skinEnabled) dp(28f) else dp(8f))
        val desiredShoulderY = min(baseAnalogY, faceButtonsY) - lrHeight - dp(8f)
        val desiredExtraBarY = desiredShoulderY - utilSize - dp(6f)
        val desiredCoreBarY = desiredExtraBarY - utilSize - dp(5f)

        val coreBarY = max(desiredCoreBarY, minSkinY)
        val extraBarY = coreBarY + utilSize + (if (desiredCoreBarY >= minSkinY) dp(5f) else dp(4f))
        val shoulderY = max(desiredShoulderY, extraBarY + utilSize + dp(5f))

        val coreStrip = listOf(
            LayoutComponent.BUTTON_PAUSE,
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
            LayoutComponent.BUTTON_DISC_SWAP,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
        )
        controls += centeredStrip(centerX, coreBarY, utilSize, utilGap, coreStrip)

        val extraStrip = listOf(
            LayoutComponent.BUTTON_QUICK_SAVE,
            LayoutComponent.BUTTON_QUICK_LOAD,
            LayoutComponent.BUTTON_REWIND,
            LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT,
        )
        controls += centeredStrip(centerX, extraBarY, utilSize, utilGap, extraStrip)

        val triggerGap = dp(6f)
        controls += PositionedLayoutComponent(Rect(safeLeft, shoulderY, lrWidth, lrHeight), LayoutComponent.BUTTON_L)
        controls += PositionedLayoutComponent(Rect(safeLeft + lrWidth + triggerGap, shoulderY + (lrHeight - comboHeight) / 2, comboWidth, comboHeight), LayoutComponent.BUTTON_COMBO_1)

        val rightRLeft = width - safeRight - lrWidth
        controls += PositionedLayoutComponent(Rect(rightRLeft, shoulderY, lrWidth, lrHeight), LayoutComponent.BUTTON_R)
        controls += PositionedLayoutComponent(Rect(rightRLeft - triggerGap - comboWidth, shoulderY + (lrHeight - comboHeight) / 2, comboWidth, comboHeight), LayoutComponent.BUTTON_COMBO_2)

        val minStickY = shoulderY + lrHeight + dp(4f)
        val analogStickY = baseAnalogY.coerceAtLeast(minStickY).coerceAtMost(dpadY - dp(4f))
        val analogStickX = safeLeft + (dpadSize - analogStickSize) / 2
        controls += PositionedLayoutComponent(Rect(analogStickX, analogStickY, analogStickSize, analogStickSize), LayoutComponent.ANALOG_STICK)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)

        val faceButtonsX = width - safeRight - faceButtonsWidth
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)
        controls += PositionedLayoutComponent(
            Rect(centerX - startWidth / 2, startY, startWidth, startHeight),
            LayoutComponent.BUTTON_START,
        )

        return controls
    }

    /**
     * Builds ergonomic side-rail Sega Saturn landscape controls within [safeInsets].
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
        val dpadSize = dp(if (compactHeight) 100f else 110f)
        val analogStickSize = dp(if (compactHeight) 84f else 92f)
        val faceButtonsWidth = dp(if (compactHeight) 136f else 150f)
        val faceButtonsHeight = dp(if (compactHeight) 96f else 108f)

        val lrWidth = dp(58f)
        val lrHeight = dp(34f)
        val comboWidth = dp(42f)
        val comboHeight = dp(28f)
        val utilSize = dp(30f)
        val utilGap = dp(5f)
        val trigGap = dp(4f)

        val controls = mutableListOf<PositionedLayoutComponent>()

        controls += PositionedLayoutComponent(Rect(safeLeft, safeTop, lrWidth, lrHeight), LayoutComponent.BUTTON_L)
        controls += PositionedLayoutComponent(Rect(safeLeft + lrWidth + trigGap, safeTop + (lrHeight - comboHeight) / 2, comboWidth, comboHeight), LayoutComponent.BUTTON_COMBO_1)

        val rLeft = width - safeRight - lrWidth
        controls += PositionedLayoutComponent(Rect(rLeft, safeTop, lrWidth, lrHeight), LayoutComponent.BUTTON_R)
        controls += PositionedLayoutComponent(Rect(rLeft - trigGap - comboWidth, safeTop + (lrHeight - comboHeight) / 2, comboWidth, comboHeight), LayoutComponent.BUTTON_COMBO_2)

        val coreStrip = listOf(
            LayoutComponent.BUTTON_PAUSE,
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
            LayoutComponent.BUTTON_DISC_SWAP,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
        )
        controls += centeredStrip(centerX, safeTop, utilSize, utilGap, coreStrip)

        val extraStrip = listOf(
            LayoutComponent.BUTTON_QUICK_SAVE,
            LayoutComponent.BUTTON_QUICK_LOAD,
            LayoutComponent.BUTTON_REWIND,
            LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT,
        )
        controls += centeredStrip(centerX, safeTop + utilSize + dp(4f), utilSize, utilGap, extraStrip)

        val dpadY = bottomAnchor - dpadSize
        val analogStickY = (dpadY - analogStickSize - dp(8f)).coerceAtLeast(safeTop + lrHeight + dp(6f))
        val analogStickX = safeLeft + (dpadSize - analogStickSize) / 2
        controls += PositionedLayoutComponent(Rect(analogStickX, analogStickY, analogStickSize, analogStickSize), LayoutComponent.ANALOG_STICK)
        controls += PositionedLayoutComponent(Rect(safeLeft, dpadY, dpadSize, dpadSize), LayoutComponent.DPAD)

        val faceButtonsX = width - safeRight - faceButtonsWidth
        val faceButtonsY = bottomAnchor - faceButtonsHeight
        controls += PositionedLayoutComponent(Rect(faceButtonsX, faceButtonsY, faceButtonsWidth, faceButtonsHeight), LayoutComponent.BUTTONS)

        val startWidth = dp(60f)
        val startHeight = dp(30f)
        controls += PositionedLayoutComponent(
            Rect(centerX - startWidth / 2, bottomAnchor - startHeight, startWidth, startHeight),
            LayoutComponent.BUTTON_START,
        )

        return controls
    }

    fun buildDefaultLayout(variant: UILayoutVariant, layoutId: java.util.UUID? = null): UILayout {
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
                    return UILayout(buildProportionalLandscapeLayout(width, height, mainDisplayInsets), ScreenLayout())
                } else if (layoutId == LayoutConfiguration.FULLSCREEN_LANDSCAPE_ID) {
                    return UILayout(buildFullscreenLandscapeLayout(width, height, mainDisplayInsets), ScreenLayout())
                }
            } else if (orientation == Orientation.PORTRAIT && layoutId == LayoutConfiguration.EVEN_PORTRAIT_ID) {
                return UILayout(buildDefaultPortraitLayout(width, height, mainDisplayInsets), ScreenLayout())
            }
        }

        val (mainScreenLayout, secondaryScreenLayout) = if (secondaryDisplay != null) {
            val mainLayout = when (orientation) {
                Orientation.PORTRAIT -> buildDefaultPortraitLayout(width, height, mainDisplayInsets, LayoutComponent.SATURN_SCREEN)
                Orientation.LANDSCAPE -> buildDefaultLandscapeLayout(width, height, mainDisplayInsets, LayoutComponent.SATURN_SCREEN)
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
                        buildDefaultFoldingPortraitLayout(width, height, folds, mainDisplayInsets)
                    } else {
                        buildDefaultPortraitLayout(width, height, mainDisplayInsets)
                    }
                }
                Orientation.LANDSCAPE -> {
                    if (folds.any { it.orientation == Orientation.PORTRAIT }) {
                        buildDefaultFoldingLandscapeLayout(width, height, folds, mainDisplayInsets)
                    } else {
                        buildDefaultLandscapeLayout(width, height, mainDisplayInsets)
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
    ): ScreenLayout {
        require(singleScreenComponent?.isScreen() != false) { "When specifying a single screen component, it must be a screen component" }

        val skinEnabled = isConsoleSkinEnabled()
        val safe = effectiveInsets(insets)
        val skinSideInset = if (skinEnabled) dp(6f) else 0
        val safeLeft = safe.left + skinSideInset
        val safeRight = safe.right + skinSideInset
        val safeTop = if (skinEnabled) max(safe.top, dp(28f)) else safe.top
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(120)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(240)

        val minDeckHeight = dp(if (skinEnabled) 356f else 334f)
        val minScreenHeight = (safeHeight * 0.34f).toInt()
        val maxScreenBudget = (safeHeight - minDeckHeight).coerceAtLeast(minScreenHeight)

        val ratio = SaturnDisplay.SCREEN_ASPECT_RATIO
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
        val controls = buildPortraitControls(
            width = width,
            safeLeft = safeLeft,
            safeRight = safeRight,
            deckTopY = screensBottom,
            bottomAnchor = bottomAnchor,
            skinEnabled = skinEnabled,
        )

        return ScreenLayout(listOf(*screenComponents) + controls)
    }

    private fun buildDefaultLandscapeLayout(
        width: Int,
        height: Int,
        insets: Insets,
        singleScreenComponent: LayoutComponent? = null,
    ): ScreenLayout {
        require(singleScreenComponent?.isScreen() != false) { "When specifying a single screen component, it must be a screen component" }

        val safe = effectiveInsets(insets)
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(240)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(180)

        val leftRail = if (safeWidth >= dp(480f)) dp(114f) else 0
        val rightRail = if (safeWidth >= dp(480f)) dp(152f) else 0
        val centerAreaWidth = (safeWidth - leftRail - rightRail).coerceAtLeast(dp(240f))
        val topBarReserve = dp(38f)
        val bottomBarReserve = dp(38f)
        val centerAreaHeight = (safeHeight - topBarReserve - bottomBarReserve).coerceAtLeast((safeHeight * 0.68f).toInt())
        val centerAreaTop = safeTop + topBarReserve

        val screenArea = centerScreenIn(centerAreaWidth, centerAreaHeight)
        val offsetScreen = Rect(
            safeLeft + leftRail + screenArea.x,
            centerAreaTop + screenArea.y,
            screenArea.width,
            screenArea.height,
        )
        val screenComponents = arrayOf(
            PositionedLayoutComponent(offsetScreen, singleScreenComponent ?: LayoutComponent.SATURN_SCREEN)
        )

        val controls = buildLandscapeControls(width, height, safe)
        return ScreenLayout(listOf(*screenComponents) + controls)
    }

    private fun buildDefaultFoldingPortraitLayout(width: Int, height: Int, folds: List<ScreenFold>, insets: Insets): ScreenLayout {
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

        val controls = buildPortraitControls(
            width = width,
            safeLeft = safeLeft,
            safeRight = safeRight,
            deckTopY = mainFold.foldBounds.bottom,
            bottomAnchor = height - safeBottom,
            skinEnabled = isConsoleSkinEnabled(),
        )

        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenView, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }

    private fun buildDefaultFoldingLandscapeLayout(width: Int, height: Int, folds: List<ScreenFold>, insets: Insets): ScreenLayout {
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
        val controls = buildLandscapeControls(width, height, safe)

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
        val areaAspectRatio = width.toFloat() / height
        return if (areaAspectRatio > consoleAspectRatio) {
            val scale = height.toFloat() / SCREEN_HEIGHT
            val scaledWidth = (SCREEN_WIDTH * scale).toInt()
            Rect((width - scaledWidth) / 2, 0, scaledWidth, height)
        } else {
            val scale = width.toFloat() / SCREEN_WIDTH
            val scaledHeight = (SCREEN_HEIGHT * scale).toInt()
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

    fun buildProportionalLandscapeLayout(width: Int, height: Int, insets: Insets): ScreenLayout {
        val safe = effectiveInsets(insets)
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(240)
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(180)

        val leftRail = if (safeWidth >= dp(480f)) dp(114f) else 0
        val rightRail = if (safeWidth >= dp(480f)) dp(152f) else 0
        val centerAreaWidth = (safeWidth - leftRail - rightRail).coerceAtLeast(dp(240f))
        val topReserve = dp(38f)
        val bottomReserve = dp(38f)
        val centerAreaHeight = (safeHeight - topReserve - bottomReserve).coerceAtLeast((safeHeight * 0.72f).toInt())
        val centerAreaTop = safeTop + topReserve

        var sWidth = (centerAreaHeight * consoleAspectRatio).toInt()
        var sHeight = centerAreaHeight
        if (sWidth > centerAreaWidth) {
            sWidth = centerAreaWidth
            sHeight = (sWidth / consoleAspectRatio).toInt()
        }
        val x = safeLeft + leftRail + (centerAreaWidth - sWidth) / 2
        val y = centerAreaTop + (centerAreaHeight - sHeight) / 2
        val screenRect = Rect(x, y, sWidth, sHeight)

        val controls = buildLandscapeControls(width, height, safe)
        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenRect, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }

    fun buildFullscreenLandscapeLayout(width: Int, height: Int, insets: Insets): ScreenLayout {
        val safe = effectiveInsets(insets)
        val screenRect = Rect(0, 0, width, height)
        val controls = buildLandscapeControls(width, height, safe)

        return ScreenLayout(
            listOf(PositionedLayoutComponent(screenRect, LayoutComponent.SATURN_SCREEN)) + controls
        )
    }
}
