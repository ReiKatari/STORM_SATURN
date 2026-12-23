package com.stormsaturn.emulator.ui.settings

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.MenuItem
import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.stormsaturn.emulator.ui.common.StormBlockFocusCycle
import com.stormsaturn.emulator.ui.common.StormHintTrigger
import com.stormsaturn.emulator.ui.common.StormTvCalibrationBackgroundLayer
import com.stormsaturn.emulator.ui.common.TvCalibrationMode
import com.stormsaturn.emulator.ui.theme.StormTheme
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.appcompat.app.AppCompatActivity
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.showImmersive
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.collectAsState
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import androidx.core.os.bundleOf
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import dagger.hilt.android.AndroidEntryPoint
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.databinding.ActivitySettingsBinding
import com.stormsaturn.emulator.ui.settings.fragments.MainPreferencesFragment

enum class SettingsPage {
    HOME,
    SYSTEM,
    VIDEO,
    AUDIO,
    CONTROLS,
    GAMEPAD,
    SAVE_FILES,
    RETRO_ACHIEVEMENTS,
    MULTIPLAYER,
    LIBRARY,
    GENERAL,
    ABOUT,
}

@AndroidEntryPoint
class SettingsActivity :
    AppCompatActivity(),
    PreferenceFragmentCompat.OnPreferenceStartFragmentCallback,
    PreferenceFragmentCompat.OnPreferenceStartScreenCallback {
    private val externalSettingsTitle = kotlinx.coroutines.flow.MutableStateFlow("")

    data class FocusedPref(val title: String, val summary: String?, val icon: android.graphics.drawable.Drawable?)
    private val focusedPreference = kotlinx.coroutines.flow.MutableStateFlow<FocusedPref?>(null)

    fun onPreferenceFocused(preference: androidx.preference.Preference) {
        focusedPreference.value = FocusedPref(
            title = preference.title?.toString() ?: "",
            summary = runCatching { preference.summary?.toString() }.getOrNull(),
            icon = preference.icon,
        )
    }

    override fun onStart() {
        super.onStart()
        externalSettingsTitle.value = supportActionBar?.title?.toString() ?: getString(com.stormsaturn.emulator.R.string.settings)
        supportFragmentManager.addOnBackStackChangedListener(externalTitleListener)
    }

    override fun onStop() {
        supportFragmentManager.removeOnBackStackChangedListener(externalTitleListener)
        
        super.onStop()
    }

    private val externalTitleListener = androidx.fragment.app.FragmentManager.OnBackStackChangedListener {
        binding.root.post {
            updateTitle()
            focusedPreference.value = null
        }
    }

    companion object {
        const val KEY_ENTRY_POINT = "entry_point"
        const val KEY_IN_GAME = "in_game"
        const val KEY_LOCK_INPUT_MAPPING = "lock_input_mapping"
        const val KEY_LOCK_INPUT_LAYOUT = "lock_input_layout"
        const val KEY_LOCK_VIDEO_FILTERING = "lock_video_filtering"
        const val KEY_RA_RUNTIME_IDENTITY_LOCKED = "ra_runtime_identity_locked"
        const val KEY_RA_IN_GAME_LOGOUT_SUPPORTED = "ra_in_game_logout_supported"
        const val KEY_RA_LOGOUT_REQUESTED = "ra_logout_requested"
        const val KEY_RA_HARDCORE_RESET_REQUESTED = "ra_hardcore_reset_requested"

        const val CUSTOM_FIRMWARE_ENTRY_POINT = "custom_firmware_entry_point"
        const val TRANSLATOR_ENTRY_POINT = "translator"
        const val ROMS_ENTRY_POINT = "roms"
        const val KEY_RETURN_DIRECT_TO_GAME = "return_direct_to_game"
    }

    private lateinit var binding: ActivitySettingsBinding
    private var accentChangeListener: ((String) -> Unit)? = null
    private var tvCalibrationComposeView: ComposeView? = null
    private val tvCalBgEnabledState = mutableStateOf(false)
    private val tvCalModeState = mutableStateOf(TvCalibrationMode.OFF)
    private val tvCalIsDarkState = mutableStateOf(true)
    private var tvCalibrationPrefs: SharedPreferences? = null
    private val headerHintTitleState = mutableStateOf("")
    private val headerHintMessageState = mutableStateOf("")
    private var currentThemeBgInt: Int = android.graphics.Color.BLACK
    private val tvCalibrationPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "tv_calibration_background" || key == "tv_calibration_mode") {
            refreshTvCalibrationBackground()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        com.stormsaturn.emulator.ui.theme.AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupTvCalibrationOverlay()
        setupSettingsHeaderHintTrigger()
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(false)

        val updateThemeStyles: (String) -> Unit = { _ ->
            val colors = com.stormsaturn.emulator.ui.theme.AppThemeManager.getCurrentWatermelonColors(this)
            val bgInt = colors.bg.toArgb()
            currentThemeBgInt = bgInt
            val surface2Int = colors.surface2.toArgb()
            val accentInt = colors.green.toArgb()
            val textInt = colors.text.toArgb()
            val text2Int = colors.text2.toArgb()
            val lineInt = colors.line.toArgb()
            val density = resources.displayMetrics.density

            binding.root.setBackgroundColor(bgInt)
            binding.viewStatusBarBackground.setBackgroundColor(bgInt)
            binding.toolbar.setBackgroundColor(bgInt)
            refreshTvCalibrationBackground()
            binding.toolbarDivider.setBackgroundColor(lineInt)
            binding.textSettingsTitle.setTextColor(textInt)
            binding.textSettingsSubtitle.setTextColor(text2Int)
            androidx.core.widget.ImageViewCompat.setImageTintList(
                binding.imgSettingsIcon,
                ColorStateList.valueOf(accentInt),
            )

            binding.btnReturnToGame.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(colors.greenDim.toArgb())
                setStroke((1f * density).toInt().coerceAtLeast(1), accentInt)
            }
            (binding.btnReturnToGame.getChildAt(0) as? ImageView)?.let {
                androidx.core.widget.ImageViewCompat.setImageTintList(it, ColorStateList.valueOf(accentInt))
            }
            (binding.btnReturnToGame.getChildAt(1) as? TextView)?.setTextColor(accentInt)

            binding.settingsFooter.btnSettingsBack.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(surface2Int)
                setStroke((1.5f * density).toInt().coerceAtLeast(1), accentInt)
            }
            (binding.settingsFooter.btnSettingsBack.getChildAt(0) as? ImageView)?.let {
                androidx.core.widget.ImageViewCompat.setImageTintList(it, ColorStateList.valueOf(textInt))
            }
        }
        accentChangeListener = updateThemeStyles
        updateThemeStyles("")
        com.stormsaturn.emulator.ui.theme.AppThemeManager.addAccentChangeListener(updateThemeStyles)

        binding.settingsFooter.btnSettingsBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        var defaultContentInsetStartWithNavigation = -1
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            if (defaultContentInsetStartWithNavigation == -1) {
                defaultContentInsetStartWithNavigation = binding.toolbar.contentInsetStartWithNavigation
            }

            val startInset = if (binding.toolbar.layoutDirection == View.LAYOUT_DIRECTION_LTR) insets.left else insets.right
            binding.toolbar.contentInsetStartWithNavigation = defaultContentInsetStartWithNavigation + startInset
            binding.toolbar.updatePadding(
                left = insets.left,
                right = insets.right,
            )
            binding.viewStatusBarBackground.updateLayoutParams {
                height = insets.top
            }
            binding.settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = insets.left
                rightMargin = insets.right
            }
            binding.settingsFooter.root.updatePadding(
                left = insets.left,
                right = insets.right,
                bottom = insets.bottom,
            )

            windowInsets.inset(insets.left, insets.top, insets.right, insets.bottom)
        }

        supportFragmentManager.addOnBackStackChangedListener {
            updateTitle()
        }

        if (savedInstanceState == null) {
            val rawEntry = intent.extras?.getString(KEY_ENTRY_POINT)
            val resolvedPage = when (rawEntry?.uppercase()) {
                CUSTOM_FIRMWARE_ENTRY_POINT.uppercase(), "SYSTEM", "SYSTEM_CORE" -> SettingsPage.SYSTEM
                "VIDEO", "VIDEO_SHADERS" -> SettingsPage.VIDEO
                "AUDIO" -> SettingsPage.AUDIO
                "CONTROLS", "INPUT" -> SettingsPage.CONTROLS
                "GAMEPAD" -> SettingsPage.GAMEPAD
                "SAVE_FILES" -> SettingsPage.SAVE_FILES
                "RETRO_ACHIEVEMENTS", "ACHIEVEMENTS" -> SettingsPage.RETRO_ACHIEVEMENTS
                "MULTIPLAYER", "NETPLAY" -> SettingsPage.MULTIPLAYER
                ROMS_ENTRY_POINT.uppercase(), "LIBRARY" -> SettingsPage.LIBRARY
                "GENERAL", "APPEARANCE" -> SettingsPage.GENERAL
                "ABOUT", "ABOUT_UPDATES" -> SettingsPage.ABOUT
                else -> SettingsPage.HOME
            }
            val entryPoint = when {
                rawEntry == TRANSLATOR_ENTRY_POINT -> com.stormsaturn.emulator.ui.settings.fragments.TranslatorPreferencesFragment::class
                resolvedPage == SettingsPage.SYSTEM -> com.stormsaturn.emulator.ui.settings.fragments.SystemPreferencesFragment::class
                resolvedPage == SettingsPage.VIDEO -> com.stormsaturn.emulator.ui.settings.fragments.VideoPreferencesFragment::class
                resolvedPage == SettingsPage.AUDIO -> com.stormsaturn.emulator.ui.settings.fragments.AudioPreferencesFragment::class
                resolvedPage == SettingsPage.CONTROLS || resolvedPage == SettingsPage.GAMEPAD -> com.stormsaturn.emulator.ui.settings.fragments.InputPreferencesFragment::class
                resolvedPage == SettingsPage.SAVE_FILES -> com.stormsaturn.emulator.ui.settings.fragments.SaveFilesPreferencesFragment::class
                resolvedPage == SettingsPage.RETRO_ACHIEVEMENTS -> com.stormsaturn.emulator.ui.settings.fragments.RetroAchievementsPreferencesFragment::class
                resolvedPage == SettingsPage.LIBRARY -> com.stormsaturn.emulator.ui.settings.fragments.RomsPreferencesFragment::class
                resolvedPage == SettingsPage.GENERAL -> com.stormsaturn.emulator.ui.settings.fragments.GeneralPreferencesFragment::class
                resolvedPage == SettingsPage.ABOUT -> com.stormsaturn.emulator.ui.settings.fragments.AboutPreferencesFragment::class
                else -> MainPreferencesFragment::class
            }

            supportFragmentManager.commitNow {
                replace(binding.settingsContainer.id, entryPoint.java, null)
            }
        }
        updateTitle()
        applyImmersiveMode()
    }

    private fun applyImmersiveMode() {
        window.decorView.post {
            if (!isFinishing && !isDestroyed) {
                runCatching { window.applyImmersiveFullscreen() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        refreshTvCalibrationBackground()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveMode()
        }
    }

    override fun onDestroy() {
        tvCalibrationPrefs?.unregisterOnSharedPreferenceChangeListener(tvCalibrationPrefListener)
        tvCalibrationPrefs = null
        accentChangeListener?.let {
            com.stormsaturn.emulator.ui.theme.AppThemeManager.removeAccentChangeListener(it)
        }
        accentChangeListener = null
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!StormBlockFocusCycle.isSoftwareKeyboardVisible(window?.decorView) &&
            event.action == KeyEvent.ACTION_DOWN &&
            event.repeatCount == 0
        ) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_L1 -> if (cycleFocusBlock(forward = false)) return true
                KeyEvent.KEYCODE_BUTTON_R1 -> if (cycleFocusBlock(forward = true)) return true
                KeyEvent.KEYCODE_TAB -> if (cycleFocusBlock(forward = !event.isShiftPressed)) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (StormBlockFocusCycle.isSoftwareKeyboardVisible(window?.decorView)) {
            return super.dispatchGenericMotionEvent(ev)
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun cycleFocusBlock(forward: Boolean): Boolean {
        val returnBtn = binding.btnReturnToGame.takeIf { it.visibility == View.VISIBLE && it.isFocusable }
        val listBlock: View? = findFirstRecyclerView(binding.settingsContainer) ?: binding.settingsContainer
        val backBtn = binding.settingsFooter.btnSettingsBack.takeIf { it.visibility == View.VISIBLE && it.isFocusable }
        val blocks = listOfNotNull(returnBtn, listBlock, backBtn)
        if (blocks.size <= 1) return false
        val focused = currentFocus
        val curIdx = blocks.indexOfFirst { block -> focused != null && isViewDescendant(block, focused) }
        val nextIdx = if (curIdx < 0) 0 else (curIdx + (if (forward) 1 else -1) + blocks.size) % blocks.size
        val target = blocks[nextIdx]
        if (target is RecyclerView) {
            val child = target.focusedChild ?: target.getChildAt(0)
            if (child?.requestFocus() == true) return true
        }
        return target.requestFocus()
    }

    private fun findFirstRecyclerView(root: View): RecyclerView? {
        if (root is RecyclerView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findFirstRecyclerView(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun isViewDescendant(ancestor: View, candidate: View): Boolean {
        var current: View? = candidate
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }

    private fun setupSettingsHeaderHintTrigger() {
        val header = binding.headerLayout as? ViewGroup ?: return
        val hintComposeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setContent {
                StormTheme {
                    val hintTitle = headerHintTitleState.value
                    val hintMessage = headerHintMessageState.value
                    if (hintTitle.isNotBlank() && hintMessage.isNotBlank()) {
                        StormHintTrigger(
                            title = hintTitle,
                            message = hintMessage,
                        )
                    }
                }
            }
        }
        val insertIndex = header.indexOfChild(binding.btnReturnToGame).let { if (it >= 0) it else header.childCount }
        header.addView(hintComposeView, insertIndex)
    }

    private fun setupTvCalibrationOverlay() {
        val root = binding.root as? ViewGroup ?: return
        val overlay = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = ConstraintLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            isFocusable = false
            isClickable = false
            visibility = View.GONE
            setContent {
                StormTvCalibrationBackgroundLayer(
                    mode = tvCalModeState.value,
                    enabled = tvCalBgEnabledState.value,
                    isDarkTheme = tvCalIsDarkState.value,
                )
            }
        }
        root.addView(overlay, 0)
        tvCalibrationComposeView = overlay
        tvCalibrationPrefs = PreferenceManager.getDefaultSharedPreferences(this).also {
            it.registerOnSharedPreferenceChangeListener(tvCalibrationPrefListener)
        }
        refreshTvCalibrationBackground()
    }

    private fun refreshTvCalibrationBackground() {
        val prefs = tvCalibrationPrefs ?: PreferenceManager.getDefaultSharedPreferences(this)
        val bgEnabled = prefs.getBoolean("tv_calibration_background", false)
        val mode = TvCalibrationMode.fromId(prefs.getString("tv_calibration_mode", "off"))
        val active = bgEnabled && mode != TvCalibrationMode.OFF
        tvCalBgEnabledState.value = active
        tvCalModeState.value = mode
        tvCalIsDarkState.value = com.stormsaturn.emulator.ui.theme.AppThemeManager.isDarkTheme(this)
        tvCalibrationComposeView?.visibility = if (active) View.VISIBLE else View.GONE
        val bg = if (active) android.graphics.Color.TRANSPARENT else currentThemeBgInt
        binding.root.setBackgroundColor(currentThemeBgInt)
        binding.viewStatusBarBackground.setBackgroundColor(bg)
        binding.toolbar.setBackgroundColor(bg)
        binding.settingsContainer.setBackgroundColor(bg)
        binding.settingsFooter.root.setBackgroundColor(bg)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val id = item.itemId
        if (id == android.R.id.home) {
            if (!supportFragmentManager.popBackStackImmediate()) {
                finish()
            }
            return true
        } else if (id == R.id.action_search_settings) {
            openSearchDialog()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    fun openSearchDialog() {
        SettingsSearchDialog(this, this).showImmersive()
    }

    fun navigateToPreference(fragmentClassName: String, preferenceKey: String?, preferenceRootKey: String? = null) {
        val current = supportFragmentManager.fragments.lastOrNull()
        val currentRootKey = current?.arguments?.getString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT)
        if (current != null &&
            current::class.java.name == fragmentClassName &&
            current is PreferenceFragmentCompat &&
            currentRootKey == preferenceRootKey
        ) {
            if (preferenceKey != null) {
                current.scrollToPreference(preferenceKey)
            }
            return
        }

        val fragment = supportFragmentManager.fragmentFactory.instantiate(classLoader, fragmentClassName).apply {
            if (preferenceKey != null || preferenceRootKey != null) {
                arguments = bundleOf(
                    PreferenceFragmentCompat.ARG_PREFERENCE_ROOT to preferenceRootKey,
                ).apply {
                    if (preferenceKey != null) {
                        putString("target_preference_key", preferenceKey)
                    }
                }
            }
        }

        supportFragmentManager.commit {
            setCustomAnimations(
                R.anim.fragment_translate_enter_push,
                R.anim.fragment_translate_exit_push,
                R.anim.fragment_translate_enter_pop,
                R.anim.fragment_translate_exit_pop
            )
            replace(binding.settingsContainer.id, fragment)
            addToBackStack(null)
        }

        if (preferenceKey != null) {
            supportFragmentManager.registerFragmentLifecycleCallbacks(object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(fm: androidx.fragment.app.FragmentManager, f: androidx.fragment.app.Fragment, v: View, savedInstanceState: Bundle?) {
                    if (f === fragment) {
                        fm.unregisterFragmentLifecycleCallbacks(this)
                        v.post {
                            (f as? PreferenceFragmentCompat)?.scrollToPreference(preferenceKey)
                        }
                    }
                }
            }, false)
        }
    }

    private fun updateTitle() {
        val fragment = supportFragmentManager.fragments.lastOrNull()
        val title = if (fragment is PreferenceFragmentTitleProvider && fragment.isAdded) {
            runCatching { fragment.getTitle() }.getOrDefault(getString(R.string.settings))
        } else {
            getString(R.string.settings)
        }
        supportActionBar?.title = ""

        val (iconRes, subtitle) = getMetadataForFragment(fragment, title)
        binding.textSettingsTitle.text = title
        binding.textSettingsSubtitle.text = subtitle
        binding.imgSettingsIcon.setImageResource(iconRes)
        headerHintTitleState.value = title
        headerHintMessageState.value = subtitle
        externalSettingsTitle.value = title

        val isInGame = intent.getBooleanExtra(KEY_IN_GAME, false)
        binding.btnReturnToGame.visibility = if (isInGame) View.VISIBLE else View.GONE
        binding.btnReturnToGame.setOnClickListener {
            val returnIntent = android.content.Intent().apply {
                putExtra(KEY_RETURN_DIRECT_TO_GAME, true)
            }
            setResult(RESULT_OK, returnIntent)
            finish()
        }
    }

    private fun getMetadataForFragment(fragment: androidx.fragment.app.Fragment?, title: String): Pair<Int, String> {
        val lower = title.lowercase()
        return when (fragment) {
            is com.stormsaturn.emulator.ui.settings.fragments.GeneralPreferencesFragment ->
                R.drawable.ic_settings to getString(R.string.settings_sub_general)
            is com.stormsaturn.emulator.ui.settings.fragments.RomsPreferencesFragment ->
                R.drawable.ic_folder to getString(R.string.settings_sub_roms)
            is com.stormsaturn.emulator.ui.settings.fragments.VideoPreferencesFragment ->
                R.drawable.ic_video to getString(R.string.settings_sub_video)
            is com.stormsaturn.emulator.ui.settings.fragments.AudioPreferencesFragment ->
                R.drawable.ic_audio to getString(R.string.settings_sub_audio)
            is com.stormsaturn.emulator.ui.settings.fragments.InputPreferencesFragment ->
                R.drawable.ic_input to getString(R.string.settings_sub_input)
            is com.stormsaturn.emulator.ui.settings.fragments.RetroAchievementsPreferencesFragment ->
                R.drawable.ic_trophy to getString(R.string.settings_sub_ra)
            is com.stormsaturn.emulator.ui.settings.fragments.TranslatorPreferencesFragment ->
                R.drawable.ic_translate to getString(R.string.settings_sub_translator)
            is com.stormsaturn.emulator.ui.settings.fragments.SystemPreferencesFragment ->
                R.drawable.ic_firmware to getString(R.string.settings_sub_firmware)
            is com.stormsaturn.emulator.ui.settings.fragments.SaturnBiosCartridgeFragment ->
                R.drawable.ic_firmware to getString(R.string.saturn_bios_manager_summary)
            is com.stormsaturn.emulator.ui.settings.fragments.SaveFilesPreferencesFragment ->
                R.drawable.ic_file to getString(R.string.settings_sub_save)
            is com.stormsaturn.emulator.ui.settings.fragments.CheatsPreferencesFragment ->
                R.drawable.ic_cheat to getString(R.string.settings_sub_cheats)
            is com.stormsaturn.emulator.ui.settings.fragments.AboutPreferencesFragment ->
                R.drawable.ic_info to getString(R.string.settings_sub_about)
            is com.stormsaturn.emulator.ui.settings.fragments.MainPreferencesFragment ->
                R.drawable.ic_settings to getString(R.string.settings_sub_main)
            else -> {
                val rootKey = fragment?.arguments?.getString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT)
                when {
                    rootKey == "video_retroarch_shader_settings" ||
                        lower.contains("видео") || lower.contains("video") || lower.contains("график") ||
                        lower.contains("vidéo") || lower.contains("graph") || lower.contains("shader") ||
                        lower.contains("视频") || lower.contains("图形") || lower.contains("ビデオ") || lower.contains("映像") ->
                        R.drawable.ic_video to getString(R.string.settings_sub_video)
                    lower.contains("звук") || lower.contains("audio") || lower.contains("микрофон") ||
                        lower.contains("ton") || lower.contains("son") || lower.contains("音频") || lower.contains("オーディオ") ->
                        R.drawable.ic_audio to getString(R.string.settings_sub_audio)
                    lower.contains("управлен") || lower.contains("input") || lower.contains("клавиш") || lower.contains("расклад") ||
                        lower.contains("eingabe") || lower.contains("steuer") || lower.contains("contrôl") || lower.contains("entrée") ||
                        lower.contains("输入") || lower.contains("控制") || lower.contains("入力") || lower.contains("操作") ->
                        R.drawable.ic_input to getString(R.string.settings_sub_input)
                    lower.contains("папк") || lower.contains("rom") || lower.contains("игр") ||
                        lower.contains("spiel") || lower.contains("jeu") || lower.contains("游戏") || lower.contains("ゲーム") ->
                        R.drawable.ic_folder to getString(R.string.settings_sub_roms)
                    lower.contains("достижен") || lower.contains("achievement") ||
                        lower.contains("erfolg") || lower.contains("succès") || lower.contains("成就") || lower.contains("実績") ->
                        R.drawable.ic_trophy to getString(R.string.settings_sub_ra)
                    lower.contains("перемотк") || lower.contains("rewind") ||
                        lower.contains("rückspul") || lower.contains("rembobin") || lower.contains("倒带") || lower.contains("巻き戻し") ->
                        R.drawable.ic_clock to getString(R.string.settings_sub_rewind)
                    lower.contains("перевод") || lower.contains("translat") ||
                        lower.contains("übersetz") || lower.contains("traduc") || lower.contains("翻译") || lower.contains("翻訳") ->
                        R.drawable.ic_translate to getString(R.string.settings_sub_translator)
                    lower.contains("bios") || lower.contains("firmware") || lower.contains("nand") || lower.contains("систем") ||
                        lower.contains("system") || lower.contains("système") || lower.contains("系统") || lower.contains("システム") ->
                        R.drawable.ic_firmware to getString(R.string.settings_sub_firmware)
                    lower.contains("чит") || lower.contains("cheat") ||
                        lower.contains("triche") || lower.contains("金手指") || lower.contains("チート") ->
                        R.drawable.ic_cheat to getString(R.string.settings_sub_cheats)
                    else ->
                        R.drawable.ic_settings to getString(R.string.settings_sub_default)
                }
            }
        }
    }

    override fun onPreferenceStartScreen(caller: PreferenceFragmentCompat, pref: PreferenceScreen): Boolean {
        val classLoader = caller.javaClass.classLoader ?: this.classLoader
        val fragment = supportFragmentManager.fragmentFactory.instantiate(
            classLoader,
            caller::class.java.name,
        ).apply {
            arguments = bundleOf(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT to pref.key)
        }

        supportFragmentManager.commit {
            setCustomAnimations(R.anim.fragment_translate_enter_push, R.anim.fragment_translate_exit_push, R.anim.fragment_translate_enter_pop, R.anim.fragment_translate_exit_pop)
            replace(binding.settingsContainer.id, fragment)
            addToBackStack(null)
        }
        return true
    }

    override fun onPreferenceStartFragment(caller: PreferenceFragmentCompat, pref: Preference): Boolean {
        val fragmentClassName = pref.fragment ?: return false
        val classLoader = caller.javaClass.classLoader ?: this.classLoader

        val fragment = supportFragmentManager.fragmentFactory.instantiate(classLoader, fragmentClassName).apply {
            arguments = pref.extras
        }

        supportFragmentManager.commit {
            setCustomAnimations(R.anim.fragment_translate_enter_push, R.anim.fragment_translate_exit_push, R.anim.fragment_translate_enter_pop, R.anim.fragment_translate_exit_pop)
            replace(binding.settingsContainer.id, fragment)
            addToBackStack(null)
        }
        return true
    }
}
