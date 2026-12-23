package com.stormsaturn.emulator.ui.emulator

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.view.isVisible
import com.stormsaturn.emulator.common.vibration.TouchVibrator
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.Input
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.RightStickMapping
import com.stormsaturn.emulator.domain.model.input.LeftControlMode
import com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.PositionedLayoutComponent
import com.stormsaturn.emulator.domain.model.layout.UILayout
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilderFactory
import com.stormsaturn.emulator.ui.common.LayoutView
import com.stormsaturn.emulator.ui.common.componentbuilders.AnalogStickLayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.componentbuilders.ButtonsLayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.componentbuilders.Depth3dSliderLayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.componentbuilders.DpadLayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.componentbuilders.SingleButtonLayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.views.IAnimatedInputView
import com.stormsaturn.emulator.ui.common.views.ModernAnalogStickView
import com.stormsaturn.emulator.ui.common.views.ModernButtonsView
import com.stormsaturn.emulator.ui.common.views.ModernDpadView
import com.stormsaturn.emulator.ui.common.views.ModernSingleButtonView
import com.stormsaturn.emulator.ui.emulator.input.SpeedHotkeyGestureController
import com.stormsaturn.emulator.ui.emulator.skin.Skin3DTouchAlignmentMapper
import com.stormsaturn.emulator.ui.layouteditor.model.LayoutTarget
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * STORM SATURN parity runtime touch controller host for STORM SATURN.
 * Instantiates [UILayout] using [ModernDpadView], 6-button [ModernButtonsView],
 * [ModernAnalogStickView], and [ModernSingleButtonView] driven by [ButtonThemeManager].
 */
class SaturnRuntimeLayoutView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LayoutView(context, attrs) {

    interface Listener {
        fun onKeyMaskChanged(mask: Int)
        fun onAnalogChanged(lx: Int, ly: Int)
        fun onPauseClicked()
        fun onQuickSaveClicked()
        fun onQuickSaveLongPressed()
        fun onQuickLoadClicked()
        fun onQuickLoadLongPressed()
        fun onRewindClicked()
        fun onRewindSetActive(active: Boolean) = Unit
        fun onRewindLongPressed() = Unit
        fun onRewindWheelRequested() = onRewindLongPressed()
        fun onFastForwardToggled(active: Boolean)
        fun onFastForwardLongPressed() = Unit
        fun onFastForwardWheelRequested() = onFastForwardLongPressed()
        fun onDiscSwapClicked()
        fun onToggleAnalogClicked()
        fun onTranslateClicked()
        fun onScreenshotClicked()
        fun onToggleExtraButtonsChanged(visible: Boolean)
        fun onLockRotationClicked()
        fun onResetClicked()
    }

    var listener: Listener? = null
    var touchVibrator: TouchVibrator? = null

    private var softInputBehaviour: SoftInputBehaviour = SoftInputBehaviour.ALWAYS_VISIBLE
    private var controllersConnected: Boolean = false
    private var disableAllTouch: Boolean = false
    private var hideTouchOnGamepad: Boolean = true
    private var keepHotkeysOnGamepad: Boolean = true
    private var isSoftInputVisible: Boolean = true
    private var areExtraButtonsVisible: Boolean = false
    private var analogPadActive: Boolean = false
    private var stvArcadeMode: Boolean = false
    private var rightStickEnabled: Boolean = false
    private var rightStickMapping: RightStickMapping = RightStickMapping.ANALOG_3D
    private var fastForwardActive: Boolean = false
    private var rewindActive: Boolean = false
    private var translateActive: Boolean = false
    private var rotationLockedActive: Boolean = false
    private var enableHapticFeedback: Boolean = true
    private var composeHotkeyDockActive: Boolean = true
    private var inputAlpha: Float = 0.65f
    private var currentUiLayout: UILayout? = null

    private val componentMasks = HashMap<LayoutComponent, Int>()
    private var lastCombinedMask: Int = 0
    private val speedHotkeyControllers = ArrayList<SpeedHotkeyGestureController>(2)

    init {
        isMotionEventSplittingEnabled = true
        setLayoutComponentViewBuilderFactory(RuntimeComponentBuilderFactory())
    }

    fun configureSettings(
        softInputBehaviour: SoftInputBehaviour,
        inputAlpha: Float,
        hapticEnabled: Boolean,
        controllersConnected: Boolean = this.controllersConnected,
        disableAllTouch: Boolean = this.disableAllTouch,
        hideTouchOnGamepad: Boolean = this.hideTouchOnGamepad,
        keepHotkeysOnGamepad: Boolean = this.keepHotkeysOnGamepad,
    ) {
        this.softInputBehaviour = softInputBehaviour
        this.inputAlpha = inputAlpha.coerceIn(0.10f, 1.0f)
        this.enableHapticFeedback = hapticEnabled
        this.controllersConnected = controllersConnected
        this.disableAllTouch = disableAllTouch
        this.hideTouchOnGamepad = hideTouchOnGamepad
        this.keepHotkeysOnGamepad = keepHotkeysOnGamepad
        applyAlphaAndVisibility()
    }

    fun setExtraButtonsVisible(visible: Boolean) {
        areExtraButtonsVisible = visible
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS, visible)
        applyAlphaAndVisibility()
    }

    fun toggleExtraButtons(): Boolean {
        setExtraButtonsVisible(!areExtraButtonsVisible)
        listener?.onToggleExtraButtonsChanged(areExtraButtonsVisible)
        return areExtraButtonsVisible
    }

    fun isExtraButtonsVisible(): Boolean = areExtraButtonsVisible

    fun setAnalogPadActive(active: Boolean) {
        if (analogPadActive != active) {
            analogPadActive = active
            if (!active) {
                componentMasks.remove(LayoutComponent.DPAD)
                recomputeAndDispatchMask()
                listener?.onAnalogChanged(0, 0)
            }
            setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK, active)
            applyAlphaAndVisibility()
        }
    }

    fun configureRightStick(enabled: Boolean, mapping: RightStickMapping) {
        val changed = rightStickEnabled != enabled || rightStickMapping != mapping
        rightStickEnabled = enabled
        rightStickMapping = mapping
        if (changed) {
            componentMasks.remove(LayoutComponent.RIGHT_STICK)
            recomputeAndDispatchMask()
            if (!enabled) {
                (getLayoutComponentView(LayoutComponent.RIGHT_STICK)?.view as? ModernAnalogStickView)
                    ?.updateStickPosition(0f, 0f, false)
            }
            if (enabled && views[LayoutComponent.RIGHT_STICK] == null && currentUiLayout != null) {
                val fallbackRect = computeFallbackRightStickRect()
                if (fallbackRect != null) {
                    views[LayoutComponent.RIGHT_STICK] =
                        addPositionedLayoutComponent(PositionedLayoutComponent(fallbackRect, LayoutComponent.RIGHT_STICK))
                    getLayoutComponentView(LayoutComponent.RIGHT_STICK)?.view?.let { rStickView ->
                        rStickView.setOnTouchListener(RightStickTouchHandler(rStickView as? ModernAnalogStickView))
                    }
                }
            }
            applyAlphaAndVisibility()
        }
    }

    private fun computeFallbackRightStickRect(): Rect? {
        val buttonsRect = getLayoutComponentView(LayoutComponent.BUTTONS)?.initialRect ?: return null
        val density = resources.displayMetrics.density
        val size = (84f * density).toInt().coerceAtLeast(64)
        val w = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val x = (buttonsRect.x - size - (8f * density).toInt()).coerceIn(0, (w - size).coerceAtLeast(0))
        val y = (buttonsRect.y + (buttonsRect.height - size)).coerceIn(0, (h - size).coerceAtLeast(0))
        return Rect(x, y, size, size)
    }

    fun setFastForwardActive(active: Boolean) {
        fastForwardActive = active
        setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, active)
    }

    fun setRewindActive(active: Boolean) {
        rewindActive = active
        setLayoutComponentToggleState(LayoutComponent.BUTTON_REWIND, active)
    }

    fun setTranslateActive(active: Boolean) {
        translateActive = active
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TRANSLATE, active)
    }

    fun setRotationLockedActive(active: Boolean) {
        rotationLockedActive = active
        setLayoutComponentToggleState(LayoutComponent.BUTTON_LOCK_ROTATION, active)
    }

    fun setStvArcadeMode(enabled: Boolean) {
        if (stvArcadeMode != enabled) {
            stvArcadeMode = enabled
            val normalized = LeftControlMode.normalize(LeftControlMode.fromPrefValue(leftControlMode), enabled).prefValue
            if (normalized != leftControlMode) {
                leftControlMode = normalized
            }
            applyStvArcadeModeToViews()
            applyAlphaAndVisibility()
        }
    }

    private fun applyStvArcadeModeToViews() {
        getLayoutComponentViews().forEach { cv ->
            when (val v = cv.view) {
                is ModernDpadView -> {
                    v.isStvArcadeMode = stvArcadeMode
                    v.leftControlMode = leftControlMode
                }
                is ModernButtonsView -> v.isStvArcadeMode = stvArcadeMode
                is ModernSingleButtonView -> v.isStvArcadeMode = stvArcadeMode
            }
        }
        floatingStickLayerView?.invalidate()
    }

    private var leftHandedMirrored: Boolean = false
    private var leftControlMode: Int = 0
    private var floatingStickLayerView: FloatingStickLayerView? = null

    fun setLeftControlMode(mode: Int) {
        val normalized = LeftControlMode.normalize(LeftControlMode.fromPrefValue(mode), stvArcadeMode).prefValue
        leftControlMode = normalized
        (getLayoutComponentView(LayoutComponent.DPAD)?.view as? ModernDpadView)?.leftControlMode = normalized
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK, normalized != 0)
        if (normalized != LeftControlMode.FLOATING_STICK.prefValue) {
            floatingStickLayerView?.resetFloatingStick()
        }
        applyAlphaAndVisibility()
    }

    fun getLeftControlMode(): Int = leftControlMode

    fun isFloatingStickModeActive(): Boolean =
        leftControlMode == LeftControlMode.FLOATING_STICK.prefValue

    fun setLeftHandedMirror(enabled: Boolean) {
        if (leftHandedMirrored == enabled) return
        leftHandedMirrored = enabled
        val totalW = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        getLayoutComponentViews().forEach { cv ->
            if (!cv.component.isScreen()) {
                val orig = cv.initialRect ?: return@forEach
                val target = if (enabled) {
                    val mirroredX = (totalW - orig.x - orig.width).coerceIn(0, (totalW - orig.width).coerceAtLeast(0))
                    orig.copy(x = mirroredX)
                } else {
                    orig
                }
                updateComponentRect(cv.component, target)
            }
        }
    }

    fun refreshThemeVisuals() {
        getLayoutComponentViews().forEach { cv ->
            cv.view.invalidate()
        }
    }

    fun getSaturnScreenRect(): Rect? {
        return currentUiLayout?.mainScreenLayout?.components
            ?.firstOrNull { it.component == LayoutComponent.SATURN_SCREEN }
            ?.rect
    }

    override fun instantiateLayout(layoutConfiguration: UILayout, layoutTarget: LayoutTarget) {
        currentUiLayout = layoutConfiguration
        releaseAllInputs()
        super.instantiateLayout(layoutConfiguration, layoutTarget)
        ensureFloatingStickLayer()
        if (rightStickEnabled && views[LayoutComponent.RIGHT_STICK] == null) {
            computeFallbackRightStickRect()?.let { rect ->
                views[LayoutComponent.RIGHT_STICK] =
                    addPositionedLayoutComponent(PositionedLayoutComponent(rect, LayoutComponent.RIGHT_STICK))
            }
        }
        applyStvArcadeModeToViews()
        wireTouchListeners()
        syncAllToggleStates()
        applyAlphaAndVisibility()
    }

    private fun ensureFloatingStickLayer() {
        floatingStickLayerView?.let { removeView(it) }
        val layer = FloatingStickLayerView(context)
        val insertIdx = if (childCount > 0 && views[LayoutComponent.SATURN_SCREEN] != null) 1 else 0
        addView(layer, insertIdx, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        floatingStickLayerView = layer
    }

    fun applyConsoleSkinButtonShift(skinEnabled: Boolean, shiftPx: Int) {
        val effectiveShift = if (skinEnabled) shiftPx else 0
        getLayoutComponentViews().forEach { cv ->
            if (!cv.component.isScreen()) {
                val orig = cv.initialRect ?: return@forEach
                val shifted = orig.copy(y = (orig.y + effectiveShift).coerceAtLeast(0))
                updateComponentRect(cv.component, shifted)
            }
        }
    }

    fun applySkin3DTouchAlignment(
        skinAssetPathOrId: String?,
        isLandscape: Boolean,
        enabled: Boolean,
    ) {
        val totalW = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val totalH = height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        if (totalW <= 1 || totalH <= 1) return

        fun restoreComponent(comp: LayoutComponent) {
            val cv = getLayoutComponentView(comp) ?: return
            val orig = cv.initialRect ?: return
            val target = if (leftHandedMirrored) {
                val mirroredX = (totalW - orig.x - orig.width).coerceIn(0, (totalW - orig.width).coerceAtLeast(0))
                orig.copy(x = mirroredX)
            } else {
                orig
            }
            updateComponentRect(comp, target)
        }

        val alignedComponents = listOf(
            LayoutComponent.DPAD,
            LayoutComponent.ANALOG_STICK,
            LayoutComponent.BUTTONS,
            LayoutComponent.BUTTON_L,
            LayoutComponent.BUTTON_R,
            LayoutComponent.BUTTON_START,
        )

        if (!enabled || skinAssetPathOrId.isNullOrBlank()) {
            alignedComponents.forEach(::restoreComponent)
            return
        }

        val regions = Skin3DTouchAlignmentMapper.resolveRegions(
            context = context,
            skinAssetPathOrId = skinAssetPathOrId,
            isLandscape = isLandscape,
            containerWidth = totalW,
            containerHeight = totalH,
        )
        if (regions.isEmpty()) {
            alignedComponents.forEach(::restoreComponent)
            return
        }

        val screenBottomY = if (!isLandscape) {
            getSaturnScreenRect()?.let { it.y + it.height } ?: 0
        } else {
            0
        }

        fun alignToRegion(comp: LayoutComponent, region: android.graphics.RectF?) {
            val cv = getLayoutComponentView(comp) ?: return
            val orig = cv.initialRect ?: return
            if (region == null) {
                restoreComponent(comp)
                return
            }
            val cx = if (leftHandedMirrored) (totalW - region.centerX()) else region.centerX()
            val cy = region.centerY()
            val targetX = (cx - orig.width * 0.5f).roundToInt()
                .coerceIn(0, (totalW - orig.width).coerceAtLeast(0))
            val minY = screenBottomY.coerceIn(0, (totalH - orig.height).coerceAtLeast(0))
            val targetY = (cy - orig.height * 0.5f).roundToInt()
                .coerceIn(minY, (totalH - orig.height).coerceAtLeast(minY))
            updateComponentRect(comp, orig.copy(x = targetX, y = targetY))
        }

        alignToRegion(LayoutComponent.DPAD, regions["dpad"])
        alignToRegion(LayoutComponent.ANALOG_STICK, regions["dpad"])
        alignToRegion(LayoutComponent.BUTTON_L, regions["l"])
        alignToRegion(LayoutComponent.BUTTON_R, regions["r"])
        alignToRegion(LayoutComponent.BUTTON_START, regions["start"])

        val faceRegions = listOfNotNull(
            regions["a"],
            regions["b"],
            regions["c"],
            regions["x"],
            regions["y"],
            regions["z"],
        )
        if (faceRegions.isNotEmpty()) {
            val union = android.graphics.RectF(faceRegions.first())
            for (i in 1 until faceRegions.size) {
                union.union(faceRegions[i])
            }
            alignToRegion(LayoutComponent.BUTTONS, union)
        } else {
            restoreComponent(LayoutComponent.BUTTONS)
        }
    }

    fun releaseAllInputs() {
        speedHotkeyControllers.forEach { it.onCancel() }
        floatingStickLayerView?.resetFloatingStick()
        componentMasks.clear()
        recomputeAndDispatchMask()
        listener?.onAnalogChanged(0, 0)
        getLayoutComponentViews().forEach { cv ->
            (cv.view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
            (cv.view as? ModernAnalogStickView)?.updateStickPosition(0f, 0f, false)
        }
    }

    override fun onDetachedFromWindow() {
        releaseAllInputs()
        super.onDetachedFromWindow()
    }

    private fun setLayoutComponentToggleState(component: LayoutComponent, enabled: Boolean) {
        (getLayoutComponentView(component)?.view as? ModernSingleButtonView)?.setToggleState(enabled)
    }

    private fun syncAllToggleStates() {
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS, areExtraButtonsVisible)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK, analogPadActive || leftControlMode != 0)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, fastForwardActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_REWIND, rewindActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TRANSLATE, translateActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_LOCK_ROTATION, rotationLockedActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT, isSoftInputVisible)
    }

    private fun applyAlphaAndVisibility() {
        val hideGameplayByGamepad = hideTouchOnGamepad && controllersConnected
        if (hideGameplayByGamepad) {
            floatingStickLayerView?.resetFloatingStick()
            if (componentMasks.isNotEmpty()) {
                componentMasks.clear()
                recomputeAndDispatchMask()
                listener?.onAnalogChanged(0, 0)
            }
        }
        val hideAllControls = disableAllTouch ||
            softInputBehaviour == SoftInputBehaviour.ALWAYS_INVISIBLE ||
            (hideGameplayByGamepad && !keepHotkeysOnGamepad)
        val hideGameplayButtons = hideAllControls || hideGameplayByGamepad || when (softInputBehaviour) {
            SoftInputBehaviour.HIDE_SYSTEM_BUTTONS_WHEN_CONTROLLERS_CONNECTED,
            SoftInputBehaviour.HIDE_ALL_BUTTONS_ASSIGNED_TO_CONNECTED_CONTROLLERS -> controllersConnected
            else -> false
        }

        val isFloatingMode = leftControlMode == LeftControlMode.FLOATING_STICK.prefValue
        floatingStickLayerView?.let { layer ->
            val showFloating = isFloatingMode && isSoftInputVisible && !hideGameplayButtons
            layer.isVisible = showFloating
            layer.alpha = inputAlpha
            if (!showFloating) {
                layer.resetFloatingStick()
            }
        }

        getLayoutComponentViews().forEach { cv ->
            val comp = cv.component
            if (comp.isScreen()) {
                cv.view.isVisible = true
                cv.view.alpha = 1f
                return@forEach
            }

            val isUtilityCore = comp == LayoutComponent.BUTTON_PAUSE ||
                comp == LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS ||
                comp == LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT ||
                (stvArcadeMode && comp == LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK)
            val isGameplayCore = comp == LayoutComponent.DPAD ||
                comp == LayoutComponent.ANALOG_STICK ||
                comp == LayoutComponent.RIGHT_STICK ||
                comp == LayoutComponent.BUTTONS ||
                comp == LayoutComponent.BUTTON_L ||
                comp == LayoutComponent.BUTTON_R ||
                comp == LayoutComponent.BUTTON_START ||
                (stvArcadeMode && comp == LayoutComponent.BUTTON_COMBO_1)

            val isLegacyDockHotkey = comp == LayoutComponent.BUTTON_PAUSE ||
                comp == LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS ||
                comp == LayoutComponent.BUTTON_QUICK_SAVE ||
                comp == LayoutComponent.BUTTON_QUICK_LOAD ||
                comp == LayoutComponent.BUTTON_REWIND ||
                comp == LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE ||
                comp == LayoutComponent.BUTTON_DISC_SWAP ||
                comp == LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK ||
                comp == LayoutComponent.BUTTON_TRANSLATE ||
                comp == LayoutComponent.BUTTON_SCREENSHOT ||
                comp == LayoutComponent.BUTTON_LOCK_ROTATION ||
                comp == LayoutComponent.BUTTON_RESET ||
                comp == LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT
            val shouldShow = when {
                composeHotkeyDockActive && isLegacyDockHotkey -> false
                comp == LayoutComponent.ANALOG_STICK -> !isFloatingMode && analogPadActive && isSoftInputVisible && !hideGameplayButtons
                comp == LayoutComponent.RIGHT_STICK -> rightStickEnabled && isSoftInputVisible && !hideGameplayButtons
                comp == LayoutComponent.DPAD -> !isFloatingMode && !analogPadActive && isSoftInputVisible && !hideGameplayButtons
                isGameplayCore -> isSoftInputVisible && !hideGameplayButtons
                isUtilityCore -> !hideAllControls
                else -> !hideAllControls &&
                    (areExtraButtonsVisible || (hideGameplayByGamepad && keepHotkeysOnGamepad)) &&
                    (isSoftInputVisible || (hideGameplayByGamepad && keepHotkeysOnGamepad)) &&
                    softInputBehaviour != SoftInputBehaviour.ALWAYS_INVISIBLE
            }
            val targetAlpha = if (comp == LayoutComponent.BUTTON_PAUSE || comp == LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS) {
                inputAlpha.coerceAtLeast(0.75f)
            } else {
                inputAlpha
            }
            cv.view.animate().cancel()
            if (shouldShow) {
                if (!cv.view.isVisible) {
                    cv.view.alpha = 0f
                    cv.view.isVisible = true
                }
                cv.view.animate().alpha(targetAlpha).setDuration(180L).start()
            } else if (cv.view.isVisible) {
                cv.view.animate().alpha(0f).setDuration(180L).withEndAction {
                    cv.view.isVisible = false
                }.start()
            }
        }
    }

    private fun performHaptic(view: View, isRelease: Boolean = false) {
        if (!enableHapticFeedback) return
        if (isRelease) {
            view.performHapticFeedback(
                HapticFeedbackConstants.CLOCK_TICK,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
            return
        }
        val tv = touchVibrator
        if (tv != null) {
            runCatching { tv.performTouchHapticFeedback() }
        } else {
            view.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
        }
    }

    private fun recomputeAndDispatchMask() {
        var combined = 0
        for (m in componentMasks.values) combined = combined or m
        if (combined != lastCombinedMask) {
            lastCombinedMask = combined
            listener?.onKeyMaskChanged(combined)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireTouchListeners() {
        speedHotkeyControllers.forEach { it.onCancel() }
        speedHotkeyControllers.clear()
        getLayoutComponentView(LayoutComponent.DPAD)?.view?.let { dpadView ->
            dpadView.setOnTouchListener(DpadTouchHandler(dpadView as? ModernDpadView))
        }
        getLayoutComponentView(LayoutComponent.BUTTONS)?.view?.let { buttonsView ->
            buttonsView.setOnTouchListener(FaceButtonsTouchHandler(buttonsView as? ModernButtonsView))
        }
        getLayoutComponentView(LayoutComponent.ANALOG_STICK)?.view?.let { stickView ->
            stickView.setOnTouchListener(AnalogStickTouchHandler(stickView as? ModernAnalogStickView))
        }
        getLayoutComponentView(LayoutComponent.RIGHT_STICK)?.view?.let { rStickView ->
            rStickView.setOnTouchListener(RightStickTouchHandler(rStickView as? ModernAnalogStickView))
        }

        val singleComponents = listOf(
            LayoutComponent.BUTTON_L,
            LayoutComponent.BUTTON_R,
            LayoutComponent.BUTTON_START,
            LayoutComponent.BUTTON_COMBO_1,
            LayoutComponent.BUTTON_COMBO_2,
        )
        singleComponents.forEach { comp ->
            val v = getLayoutComponentView(comp)?.view ?: return@forEach
            v.setOnTouchListener { view, ev ->
                val mask = when (comp) {
                    LayoutComponent.BUTTON_L -> if (stvArcadeMode) NativeSaturnCore.KEY_COIN else NativeSaturnCore.KEY_L
                    LayoutComponent.BUTTON_R -> if (stvArcadeMode) NativeSaturnCore.KEY_SERVICE else NativeSaturnCore.KEY_R
                    LayoutComponent.BUTTON_START -> NativeSaturnCore.KEY_START
                    LayoutComponent.BUTTON_COMBO_1 -> if (stvArcadeMode) NativeSaturnCore.KEY_TEST else (NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B or NativeSaturnCore.KEY_C)
                    LayoutComponent.BUTTON_COMBO_2 -> NativeSaturnCore.KEY_X or NativeSaturnCore.KEY_Y or NativeSaturnCore.KEY_Z
                    else -> 0
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        if (componentMasks[comp] != mask) {
                            componentMasks[comp] = mask
                            (view as? IAnimatedInputView)?.updatePressedInputs(comp.matchingInputs.toSet().ifEmpty { setOf(Input.COMBO_1) })
                            performHaptic(view)
                            recomputeAndDispatchMask()
                        }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val inside = ev.x in -view.width * 0.2f..view.width * 1.2f &&
                            ev.y in -view.height * 0.2f..view.height * 1.2f
                        if (!inside && componentMasks.remove(comp) != null) {
                            (view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
                            performHaptic(view, isRelease = true)
                            recomputeAndDispatchMask()
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                        if (componentMasks.remove(comp) != null) {
                            (view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
                            performHaptic(view, isRelease = true)
                            recomputeAndDispatchMask()
                        }
                        true
                    }
                    else -> true
                }
            }
        }

        wireActionButton(LayoutComponent.BUTTON_PAUSE, onTap = { listener?.onPauseClicked() })
        wireActionButton(LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS, onTap = {
            setExtraButtonsVisible(!areExtraButtonsVisible)
            listener?.onToggleExtraButtonsChanged(areExtraButtonsVisible)
        })
        wireActionButton(
            LayoutComponent.BUTTON_QUICK_SAVE,
            onTap = { listener?.onQuickSaveClicked() },
            onLongPress = { listener?.onQuickSaveLongPressed() },
        )
        wireActionButton(
            LayoutComponent.BUTTON_QUICK_LOAD,
            onTap = { listener?.onQuickLoadClicked() },
            onLongPress = { listener?.onQuickLoadLongPressed() },
        )
        wireSpeedHotkeyButton(
            component = LayoutComponent.BUTTON_REWIND,
            isCurrentlyActive = { rewindActive },
            onSetActive = { active ->
                if (active && fastForwardActive) {
                    setFastForwardActive(false)
                    listener?.onFastForwardToggled(false)
                }
                setRewindActive(active)
                listener?.onRewindSetActive(active)
            },
            onOpenSpeedWheel = {
                listener?.onRewindWheelRequested()
            },
        )
        wireSpeedHotkeyButton(
            component = LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
            isCurrentlyActive = { fastForwardActive },
            onSetActive = { active ->
                if (active && rewindActive) {
                    setRewindActive(false)
                    listener?.onRewindSetActive(false)
                }
                setFastForwardActive(active)
                listener?.onFastForwardToggled(active)
            },
            onOpenSpeedWheel = {
                listener?.onFastForwardWheelRequested()
            },
        )
        wireActionButton(LayoutComponent.BUTTON_DISC_SWAP, onTap = { listener?.onDiscSwapClicked() })
        wireActionButton(LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK, onTap = {
            listener?.onToggleAnalogClicked()
        })
        wireActionButton(LayoutComponent.BUTTON_TRANSLATE, onTap = { listener?.onTranslateClicked() })
        wireActionButton(LayoutComponent.BUTTON_SCREENSHOT, onTap = { listener?.onScreenshotClicked() })
        wireActionButton(LayoutComponent.BUTTON_LOCK_ROTATION, onTap = { listener?.onLockRotationClicked() })
        wireActionButton(LayoutComponent.BUTTON_RESET, onTap = { listener?.onResetClicked() })
        wireActionButton(LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT, onTap = {
            isSoftInputVisible = !isSoftInputVisible
            setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT, isSoftInputVisible)
            applyAlphaAndVisibility()
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireSpeedHotkeyButton(
        component: LayoutComponent,
        isCurrentlyActive: () -> Boolean,
        onSetActive: (Boolean) -> Unit,
        onOpenSpeedWheel: () -> Unit,
    ) {
        val v = getLayoutComponentView(component)?.view ?: return
        val controller = SpeedHotkeyGestureController(
            isCurrentlyActive = isCurrentlyActive,
            onSetActive = onSetActive,
            onOpenSpeedWheel = {
                performHaptic(v)
                onOpenSpeedWheel()
            },
        )
        speedHotkeyControllers.add(controller)
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    (view as? IAnimatedInputView)?.updatePressedInputs(setOf(Input.PAUSE))
                    performHaptic(view)
                    controller.onDown()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    (view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
                    val inside = ev.x in -view.width * 0.15f..view.width * 1.15f &&
                        ev.y in -view.height * 0.15f..view.height * 1.15f
                    controller.onUp(insideBounds = inside)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    (view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
                    controller.onCancel()
                    true
                }
                else -> true
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireActionButton(
        component: LayoutComponent,
        onTap: () -> Unit,
        onLongPress: (() -> Unit)? = null,
        longPressDelayMs: Long = 480L,
    ) {
        val v = getLayoutComponentView(component)?.view ?: return
        var longPressed = false
        val longRunnable = Runnable {
            longPressed = true
            performHaptic(v)
            onLongPress?.invoke()
        }
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false
                    (view as? IAnimatedInputView)?.updatePressedInputs(setOf(Input.PAUSE))
                    performHaptic(view)
                    if (onLongPress != null) {
                        view.postDelayed(longRunnable, longPressDelayMs)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.removeCallbacks(longRunnable)
                    (view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
                    if (!longPressed && ev.x in 0f..view.width.toFloat() && ev.y in 0f..view.height.toFloat()) {
                        onTap()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.removeCallbacks(longRunnable)
                    (view as? IAnimatedInputView)?.updatePressedInputs(emptySet())
                    true
                }
                else -> true
            }
        }
    }

    private inner class DpadTouchHandler(private val dpadView: ModernDpadView?) : OnTouchListener {
        private var lastInputs: Set<Input> = emptySet()

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val maskAndSet = when (event.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 0 to emptySet()
                else -> computeDpad(v.width.toFloat(), v.height.toFloat(), event.x, event.y)
            }
            val (mask, inputs) = maskAndSet
            if (inputs != lastInputs) {
                if (inputs.any { it !in lastInputs }) {
                    performHaptic(v)
                } else if (lastInputs.any { it !in inputs }) {
                    performHaptic(v, isRelease = true)
                }
                lastInputs = inputs
                dpadView?.updatePressedInputs(inputs)
                if (mask == 0) componentMasks.remove(LayoutComponent.DPAD) else componentMasks[LayoutComponent.DPAD] = mask
                recomputeAndDispatchMask()
            }
            return true
        }

        private fun computeDpad(w: Float, h: Float, x: Float, y: Float): Pair<Int, Set<Input>> {
            if (w <= 0f || h <= 0f) return 0 to emptySet()
            val cx = w / 2f
            val cy = h / 2f
            val dx = x - cx
            val dy = y - cy
            val dist = sqrt(dx * dx + dy * dy)
            val deadzone = min(w, h) * 0.10f
            if (dist < deadzone) return 0 to emptySet()

            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            if (angle < 0f) angle += 360f

            var mask = 0
            val inputs = HashSet<Input>(2)
            fun addUp() { mask = mask or NativeSaturnCore.KEY_UP; inputs.add(Input.UP) }
            fun addDown() { mask = mask or NativeSaturnCore.KEY_DOWN; inputs.add(Input.DOWN) }
            fun addLeft() { mask = mask or NativeSaturnCore.KEY_LEFT; inputs.add(Input.LEFT) }
            fun addRight() { mask = mask or NativeSaturnCore.KEY_RIGHT; inputs.add(Input.RIGHT) }

            when {
                angle >= 337.5f || angle < 22.5f -> addRight()
                angle < 67.5f -> { addRight(); addDown() }
                angle < 112.5f -> addDown()
                angle < 157.5f -> { addDown(); addLeft() }
                angle < 202.5f -> addLeft()
                angle < 247.5f -> { addLeft(); addUp() }
                angle < 292.5f -> addUp()
                else -> { addUp(); addRight() }
            }
            return mask to inputs
        }
    }

    private inner class FaceButtonsTouchHandler(private val buttonsView: ModernButtonsView?) : OnTouchListener {
        private var lastInputs: Set<Input> = emptySet()

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val bv = buttonsView ?: return false
            val pressed = HashSet<Input>()
            val action = event.actionMasked
            val upIndex = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) event.actionIndex else -1
            if (action != MotionEvent.ACTION_CANCEL) {
                for (i in 0 until event.pointerCount) {
                    if (i == upIndex) continue
                    bv.hitTestInput(event.getX(i), event.getY(i))?.let { pressed.add(it) }
                }
            }
            if (pressed != lastInputs) {
                if (pressed.any { it !in lastInputs }) {
                    performHaptic(v)
                } else if (lastInputs.any { it !in pressed }) {
                    performHaptic(v, isRelease = true)
                }
                lastInputs = pressed
                bv.updatePressedInputs(pressed)
                var mask = 0
                for (inp in pressed) mask = mask or inp.nativeMask
                if (mask == 0) componentMasks.remove(LayoutComponent.BUTTONS) else componentMasks[LayoutComponent.BUTTONS] = mask
                recomputeAndDispatchMask()
            }
            return true
        }
    }

    private inner class AnalogStickTouchHandler(private val stickView: ModernAnalogStickView?) : OnTouchListener {
        private var wasActive = false
        private var activePointerId = MotionEvent.INVALID_POINTER_ID

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    if (!wasActive) {
                        performHaptic(v)
                        wasActive = true
                    }
                    dispatchAnalog(v, event.x, event.y, active = true)
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    val idx = event.actionIndex
                    if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                        activePointerId = event.getPointerId(idx)
                        if (!wasActive) {
                            performHaptic(v)
                            wasActive = true
                        }
                        dispatchAnalog(v, event.getX(idx), event.getY(idx), active = true)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                        event.findPointerIndex(activePointerId)
                    } else {
                        0
                    }
                    if (idx in 0 until event.pointerCount) {
                        dispatchAnalog(v, event.getX(idx), event.getY(idx), active = true)
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val pointerId = event.getPointerId(event.actionIndex)
                    if (pointerId == activePointerId) {
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                        wasActive = false
                        stickView?.updateStickPosition(0f, 0f, false)
                        listener?.onAnalogChanged(0, 0)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    wasActive = false
                    stickView?.updateStickPosition(0f, 0f, false)
                    listener?.onAnalogChanged(0, 0)
                }
            }
            return true
        }

        private fun dispatchAnalog(v: View, x: Float, y: Float, active: Boolean) {
            val r = (min(v.width, v.height) * 0.44f).coerceAtLeast(1f)
            val dx = (x - v.width / 2f) / r
            val dy = (y - v.height / 2f) / r
            val mag = hypot(dx, dy)
            val nx = if (mag > 1f) dx / mag else dx
            val ny = if (mag > 1f) dy / mag else dy
            val effX = if (abs(nx) < 0.08f) 0f else nx
            val effY = if (abs(ny) < 0.08f) 0f else ny
            stickView?.updateStickPosition(effX, effY, active)
            listener?.onAnalogChanged((effX * 32767f).toInt(), (effY * 32767f).toInt())
        }
    }

    private inner class RightStickTouchHandler(private val stickView: ModernAnalogStickView?) : OnTouchListener {
        private var wasActive = false
        private var activePointerId = MotionEvent.INVALID_POINTER_ID

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    if (!wasActive) {
                        performHaptic(v)
                        wasActive = true
                    }
                    dispatchRightStick(v, event.x, event.y, active = true)
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    val idx = event.actionIndex
                    if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                        activePointerId = event.getPointerId(idx)
                        if (!wasActive) {
                            performHaptic(v)
                            wasActive = true
                        }
                        dispatchRightStick(v, event.getX(idx), event.getY(idx), active = true)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                        event.findPointerIndex(activePointerId)
                    } else {
                        0
                    }
                    if (idx in 0 until event.pointerCount) {
                        dispatchRightStick(v, event.getX(idx), event.getY(idx), active = true)
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val pointerId = event.getPointerId(event.actionIndex)
                    if (pointerId == activePointerId) {
                        resetStick()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetStick()
            }
            return true
        }

        private fun resetStick() {
            activePointerId = MotionEvent.INVALID_POINTER_ID
            wasActive = false
            stickView?.updateStickPosition(0f, 0f, false)
            if (rightStickMapping == RightStickMapping.ANALOG_3D) {
                listener?.onAnalogChanged(0, 0)
            }
            if (componentMasks.remove(LayoutComponent.RIGHT_STICK) != null) {
                recomputeAndDispatchMask()
            }
        }

        private fun dispatchRightStick(v: View, x: Float, y: Float, active: Boolean) {
            val r = (min(v.width, v.height) * 0.44f).coerceAtLeast(1f)
            val dx = (x - v.width / 2f) / r
            val dy = (y - v.height / 2f) / r
            val mag = hypot(dx, dy)
            val nx = if (mag > 1f) dx / mag else dx
            val ny = if (mag > 1f) dy / mag else dy
            val effX = if (abs(nx) < 0.08f) 0f else nx
            val effY = if (abs(ny) < 0.08f) 0f else ny
            stickView?.updateStickPosition(effX, effY, active)

            when (rightStickMapping) {
                RightStickMapping.ANALOG_3D -> {
                    if (componentMasks.remove(LayoutComponent.RIGHT_STICK) != null) {
                        recomputeAndDispatchMask()
                    }
                    listener?.onAnalogChanged((effX * 32767f).toInt(), (effY * 32767f).toInt())
                }
                RightStickMapping.CAMERA_XYZ -> {
                    var mask = 0
                    if (effX < -0.35f) mask = mask or NativeSaturnCore.KEY_X
                    if (effY < -0.35f) mask = mask or NativeSaturnCore.KEY_Y
                    if (effX > 0.35f) mask = mask or NativeSaturnCore.KEY_Z
                    if (effY > 0.35f) mask = mask or NativeSaturnCore.KEY_C
                    updateRightStickMask(mask)
                }
                RightStickMapping.L_R -> {
                    var mask = 0
                    if (effX < -0.35f) mask = mask or NativeSaturnCore.KEY_L
                    if (effX > 0.35f) mask = mask or NativeSaturnCore.KEY_R
                    updateRightStickMask(mask)
                }
                RightStickMapping.DPAD -> {
                    var mask = 0
                    if (effX < -0.35f) mask = mask or NativeSaturnCore.KEY_LEFT
                    if (effX > 0.35f) mask = mask or NativeSaturnCore.KEY_RIGHT
                    if (effY < -0.35f) mask = mask or NativeSaturnCore.KEY_UP
                    if (effY > 0.35f) mask = mask or NativeSaturnCore.KEY_DOWN
                    updateRightStickMask(mask)
                }
            }
        }

        private fun updateRightStickMask(mask: Int) {
            if (mask == 0) {
                componentMasks.remove(LayoutComponent.RIGHT_STICK)
            } else {
                componentMasks[LayoutComponent.RIGHT_STICK] = mask
            }
            recomputeAndDispatchMask()
        }
    }

    internal fun handleFloatingTouchForTest(action: Int, x: Float, y: Float, viewW: Int = 1000, viewH: Int = 500): Boolean {
        val layer = floatingStickLayerView ?: return false
        layer.measure(
            MeasureSpec.makeMeasureSpec(viewW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(viewH, MeasureSpec.EXACTLY),
        )
        layer.layout(0, 0, viewW, viewH)
        val ev = MotionEvent.obtain(0L, 0L, action, x, y, 0)
        return try {
            layer.onTouchEvent(ev)
        } finally {
            ev.recycle()
        }
    }

    internal fun getLastCombinedMaskForTest(): Int = lastCombinedMask

    private inner class FloatingStickLayerView(context: Context) : View(context) {
        private var activePointerId = MotionEvent.INVALID_POINTER_ID
        private var anchorX = 0f
        private var anchorY = 0f
        private var curX = 0f
        private var curY = 0f
        private var active = false
        private var lastInputs: Set<Input> = emptySet()

        private val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
        }
        private val shaftPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = android.graphics.Paint.Cap.ROUND
            color = android.graphics.Color.argb(210, 210, 220, 232)
        }

        fun resetFloatingStick() {
            val wasActive = active
            activePointerId = MotionEvent.INVALID_POINTER_ID
            active = false
            lastInputs = emptySet()
            if (componentMasks.remove(LayoutComponent.DPAD) != null) {
                recomputeAndDispatchMask()
            }
            if (wasActive) {
                listener?.onAnalogChanged(0, 0)
                invalidate()
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (leftControlMode != LeftControlMode.FLOATING_STICK.prefValue) return false
            val w = width.toFloat().coerceAtLeast(1f)
            val leftHalfMaxX = w * 0.5f

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val x = event.x
                    val y = event.y
                    if (x > leftHalfMaxX) return false
                    activePointerId = event.getPointerId(0)
                    anchorX = x
                    anchorY = y
                    curX = x
                    curY = y
                    active = true
                    performHaptic(this)
                    updateFromStickDelta()
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (activePointerId != MotionEvent.INVALID_POINTER_ID) return false
                    val idx = event.actionIndex
                    val x = event.getX(idx)
                    val y = event.getY(idx)
                    if (x > leftHalfMaxX) return false
                    activePointerId = event.getPointerId(idx)
                    anchorX = x
                    anchorY = y
                    curX = x
                    curY = y
                    active = true
                    performHaptic(this)
                    updateFromStickDelta()
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!active || activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx in 0 until event.pointerCount) {
                        curX = event.getX(idx)
                        curY = event.getY(idx)
                        updateFromStickDelta()
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val pid = event.getPointerId(event.actionIndex)
                    if (pid == activePointerId) {
                        performHaptic(this, isRelease = true)
                        resetFloatingStick()
                        return true
                    }
                    return false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (active) {
                        performHaptic(this, isRelease = true)
                        resetFloatingStick()
                        return true
                    }
                    return false
                }
            }
            return false
        }

        private fun updateFromStickDelta() {
            val radiusPx = (resources.displayMetrics.density * 48f).coerceAtLeast(36f)
            val dx = curX - anchorX
            val dy = curY - anchorY
            val dist = hypot(dx, dy)
            val deadzone = radiusPx * 0.16f

            var mask = 0
            val inputs = HashSet<Input>(2)
            if (dist >= deadzone) {
                var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                if (angle < 0f) angle += 360f
                fun addUp() { mask = mask or NativeSaturnCore.KEY_UP; inputs.add(Input.UP) }
                fun addDown() { mask = mask or NativeSaturnCore.KEY_DOWN; inputs.add(Input.DOWN) }
                fun addLeft() { mask = mask or NativeSaturnCore.KEY_LEFT; inputs.add(Input.LEFT) }
                fun addRight() { mask = mask or NativeSaturnCore.KEY_RIGHT; inputs.add(Input.RIGHT) }
                when {
                    angle >= 337.5f || angle < 22.5f -> addRight()
                    angle < 67.5f -> { addRight(); addDown() }
                    angle < 112.5f -> addDown()
                    angle < 157.5f -> { addDown(); addLeft() }
                    angle < 202.5f -> addLeft()
                    angle < 247.5f -> { addLeft(); addUp() }
                    angle < 292.5f -> addUp()
                    else -> { addUp(); addRight() }
                }
            }

            if (inputs != lastInputs) {
                if (inputs.any { it !in lastInputs }) {
                    performHaptic(this)
                } else if (lastInputs.any { it !in inputs }) {
                    performHaptic(this, isRelease = true)
                }
                lastInputs = inputs
            }
            if (mask == 0) {
                componentMasks.remove(LayoutComponent.DPAD)
            } else {
                componentMasks[LayoutComponent.DPAD] = mask
            }
            recomputeAndDispatchMask()

            if (analogPadActive && !stvArcadeMode) {
                val nx = if (dist > radiusPx) dx / dist else dx / radiusPx
                val ny = if (dist > radiusPx) dy / dist else dy / radiusPx
                val effX = if (abs(nx) < 0.10f) 0f else nx.coerceIn(-1f, 1f)
                val effY = if (abs(ny) < 0.10f) 0f else ny.coerceIn(-1f, 1f)
                listener?.onAnalogChanged((effX * 32767f).toInt(), (effY * 32767f).toInt())
            }
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val density = resources.displayMetrics.density
            val outerR = (density * 52f).coerceAtLeast(36f)
            val style = com.stormsaturn.emulator.ui.common.views.ButtonThemeManager.currentStyle
            val p = com.stormsaturn.emulator.ui.common.views.ButtonThemeManager.paletteFor(style)
            val accent = p.accentGlow

            if (!active) {
                val dpadRect = getLayoutComponentView(LayoutComponent.DPAD)?.initialRect
                if (dpadRect != null) {
                    val hintCx = dpadRect.x + dpadRect.width / 2f
                    val hintCy = dpadRect.y + dpadRect.height / 2f
                    ringPaint.color = android.graphics.Color.argb(
                        34,
                        android.graphics.Color.red(accent),
                        android.graphics.Color.green(accent),
                        android.graphics.Color.blue(accent),
                    )
                    canvas.drawCircle(hintCx, hintCy, (min(dpadRect.width, dpadRect.height) * 0.42f), ringPaint)
                }
                return
            }

            fillPaint.color = android.graphics.Color.argb(46, 15, 17, 23)
            canvas.drawCircle(anchorX, anchorY, outerR, fillPaint)
            ringPaint.color = android.graphics.Color.argb(
                165,
                android.graphics.Color.red(accent),
                android.graphics.Color.green(accent),
                android.graphics.Color.blue(accent),
            )
            canvas.drawCircle(anchorX, anchorY, outerR, ringPaint)

            val dx = curX - anchorX
            val dy = curY - anchorY
            val dist = hypot(dx, dy)
            val maxTravel = outerR * 0.62f
            val tx = if (dist > maxTravel && dist > 0f) anchorX + dx * maxTravel / dist else curX
            val ty = if (dist > maxTravel && dist > 0f) anchorY + dy * maxTravel / dist else curY

            if (stvArcadeMode) {
                canvas.drawLine(anchorX, anchorY, tx, ty, shaftPaint)
                fillPaint.color = android.graphics.Color.argb(220, 229, 28, 35)
                canvas.drawCircle(tx, ty, outerR * 0.36f, fillPaint)
                fillPaint.color = android.graphics.Color.argb(145, 255, 255, 255)
                canvas.drawCircle(tx - outerR * 0.11f, ty - outerR * 0.11f, outerR * 0.09f, fillPaint)
            } else {
                fillPaint.color = android.graphics.Color.argb(
                    185,
                    android.graphics.Color.red(accent),
                    android.graphics.Color.green(accent),
                    android.graphics.Color.blue(accent),
                )
                canvas.drawCircle(tx, ty, outerR * 0.38f, fillPaint)
            }
        }
    }

    private class RuntimeComponentBuilderFactory : LayoutComponentViewBuilderFactory {
        override fun getLayoutComponentViewBuilder(layoutComponent: LayoutComponent): LayoutComponentViewBuilder {
            return when (layoutComponent) {
                LayoutComponent.SATURN_SCREEN -> object : LayoutComponentViewBuilder() {
                    override fun build(context: Context): View = View(context).apply {
                        background = null
                        isClickable = false
                        isFocusable = false
                    }
                    override fun getAspectRatio(): Float = 0f
                }
                LayoutComponent.DPAD -> DpadLayoutComponentViewBuilder()
                LayoutComponent.BUTTONS -> ButtonsLayoutComponentViewBuilder()
                LayoutComponent.ANALOG_STICK -> AnalogStickLayoutComponentViewBuilder()
                LayoutComponent.RIGHT_STICK -> AnalogStickLayoutComponentViewBuilder(isRightStick = true)
                LayoutComponent.SLIDER_3D_DEPTH -> Depth3dSliderLayoutComponentViewBuilder()
                else -> SingleButtonLayoutComponentViewBuilder(layoutComponent)
            }
        }
    }
}
