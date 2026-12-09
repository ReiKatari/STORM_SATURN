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
import com.stormsaturn.emulator.ui.layouteditor.model.LayoutTarget
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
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
        fun onFastForwardToggled(active: Boolean)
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
    private var translateActive: Boolean = false
    private var rotationLockedActive: Boolean = false
    private var enableHapticFeedback: Boolean = true
    private var inputAlpha: Float = 0.65f
    private var currentUiLayout: UILayout? = null

    private val componentMasks = HashMap<LayoutComponent, Int>()
    private var lastCombinedMask: Int = 0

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
            applyStvArcadeModeToViews()
        }
    }

    private fun applyStvArcadeModeToViews() {
        getLayoutComponentViews().forEach { cv ->
            when (val v = cv.view) {
                is ModernButtonsView -> v.isStvArcadeMode = stvArcadeMode
                is ModernSingleButtonView -> v.isStvArcadeMode = stvArcadeMode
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

    fun releaseAllInputs() {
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
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK, analogPadActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, fastForwardActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TRANSLATE, translateActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_LOCK_ROTATION, rotationLockedActive)
        setLayoutComponentToggleState(LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT, isSoftInputVisible)
    }

    private fun applyAlphaAndVisibility() {
        val hideGameplayByGamepad = hideTouchOnGamepad && controllersConnected
        val hideAllControls = disableAllTouch ||
            softInputBehaviour == SoftInputBehaviour.ALWAYS_INVISIBLE ||
            (hideGameplayByGamepad && !keepHotkeysOnGamepad)
        val hideGameplayButtons = hideAllControls || hideGameplayByGamepad || when (softInputBehaviour) {
            SoftInputBehaviour.HIDE_SYSTEM_BUTTONS_WHEN_CONTROLLERS_CONNECTED,
            SoftInputBehaviour.HIDE_ALL_BUTTONS_ASSIGNED_TO_CONNECTED_CONTROLLERS -> controllersConnected
            else -> false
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
                comp == LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT
            val isGameplayCore = comp == LayoutComponent.DPAD ||
                comp == LayoutComponent.ANALOG_STICK ||
                comp == LayoutComponent.RIGHT_STICK ||
                comp == LayoutComponent.BUTTONS ||
                comp == LayoutComponent.BUTTON_L ||
                comp == LayoutComponent.BUTTON_R ||
                comp == LayoutComponent.BUTTON_START

            val shouldShow = when {
                comp == LayoutComponent.ANALOG_STICK -> analogPadActive && isSoftInputVisible && !hideGameplayButtons
                comp == LayoutComponent.RIGHT_STICK -> rightStickEnabled && isSoftInputVisible && !hideGameplayButtons
                comp == LayoutComponent.DPAD -> !analogPadActive && isSoftInputVisible && !hideGameplayButtons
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

        val singleInputs = mapOf(
            LayoutComponent.BUTTON_L to NativeSaturnCore.KEY_L,
            LayoutComponent.BUTTON_R to NativeSaturnCore.KEY_R,
            LayoutComponent.BUTTON_START to NativeSaturnCore.KEY_START,
            LayoutComponent.BUTTON_COMBO_1 to (NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B or NativeSaturnCore.KEY_C),
            LayoutComponent.BUTTON_COMBO_2 to (NativeSaturnCore.KEY_X or NativeSaturnCore.KEY_Y or NativeSaturnCore.KEY_Z),
        )
        singleInputs.forEach { (comp, mask) ->
            val v = getLayoutComponentView(comp)?.view ?: return@forEach
            v.setOnTouchListener { view, ev ->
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
        wireActionButton(LayoutComponent.BUTTON_REWIND, onTap = { listener?.onRewindClicked() })
        wireActionButton(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, onTap = {
            val next = !fastForwardActive
            setFastForwardActive(next)
            listener?.onFastForwardToggled(next)
        })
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
    private fun wireActionButton(
        component: LayoutComponent,
        onTap: () -> Unit,
        onLongPress: (() -> Unit)? = null,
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
                        view.postDelayed(longRunnable, 480L)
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
