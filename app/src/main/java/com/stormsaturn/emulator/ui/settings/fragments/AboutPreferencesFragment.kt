package com.stormsaturn.emulator.ui.settings.fragments

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.BuildConfig
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.DirectoryAccessValidator
import com.stormsaturn.emulator.common.UriPermissionManager
import com.stormsaturn.emulator.impl.StormDeviceSystemInfoReporter
import com.stormsaturn.emulator.ui.settings.ManualUpdateChecker
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentHelper
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class AboutPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private val helper by lazy { PreferenceFragmentHelper(this, uriPermissionManager, directoryAccessValidator) }
    @Inject lateinit var uriPermissionManager: UriPermissionManager
    @Inject lateinit var directoryAccessValidator: DirectoryAccessValidator

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_about, rootKey)

        findPreference<Preference>("about_version")?.summary =
            BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")

        hideDependentsWhenInactive("github_check_for_updates", "github_update_channel")
        findPreference<ListPreference>("github_update_channel")?.let { channelPref ->
            helper.bindPreferenceSummaryToValue(channelPref)
        }
        findPreference<ListPreference>("update_download_source")?.let { sourcePref ->
            helper.bindPreferenceSummaryToValue(sourcePref)
        }

        findPreference<Preference>("manual_check_updates")?.setOnPreferenceClickListener {
            ManualUpdateChecker.checkNow(activity ?: requireContext())
            true
        }

        val actManager = requireContext().getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024 * 1024 * 1024.0)
        val availRamGb = memInfo.availMem / (1024 * 1024 * 1024.0)
        val ramFormatted = String.format(Locale.US, "%.1f / %.1f GB", availRamGb, totalRamGb)
        val vulkanSupported = requireContext().packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        val rawGles = actManager?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        val glesStr = if (rawGles > 0) "${rawGles ushr 16}.${rawGles and 0xFFFF}" else "?"
        val vkHw = com.stormsaturn.emulator.StormSaturnAndroidInterface.getVulkanGpuInfo()
        val vkApiStr = vkHw?.apiVersion?.takeIf { it.isNotBlank() }
            ?: if (vulkanSupported) "1.1+" else getString(R.string.v780_diagnostics_vulkan_unsupported)

        findPreference<Preference>("about_copy_diagnostics")?.summary =
            "${Build.MANUFACTURER} ${Build.MODEL} - Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) - RAM: $ramFormatted - Vulkan: $vkApiStr (min 1.1) - OpenGL ES: $glesStr (min 3.2)"

        findPreference<Preference>("about_copy_diagnostics")?.setOnPreferenceClickListener {
            val report = StormDeviceSystemInfoReporter.saveUnifiedReport(requireContext())
                .ifBlank {
                    "STORM SATURN ${BuildConfig.VERSION_NAME}\n" +
                        "Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})\n" +
                        "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                        "RAM: $ramFormatted\n" +
                        "Vulkan API: $vkApiStr (min 1.1)\n" +
                        "OpenGL ES: $glesStr (min 3.2)"
                }
            val cm = requireContext().getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("STORM SATURN Diagnostics", report))
            Toast.makeText(requireContext(), R.string.v780_about_copy_diagnostics_success, Toast.LENGTH_SHORT).show()
            true
        }

        findPreference<Preference>("about_github")?.setOnPreferenceClickListener {
            openExternalUrl("https://github.com/ReiKatari/STORM_SATURN")
            true
        }

        findPreference<Preference>("credits_unified_core")?.setOnPreferenceClickListener {
            openExternalUrl("https://github.com/ReiKatari/STORM_SATURN")
            true
        }

        findPreference<Preference>("credits_beetle")?.setOnPreferenceClickListener {
            openExternalUrl("https://github.com/libretro/beetle-saturn-libretro")
            true
        }

        findPreference<Preference>("credits_yabasanshiro")?.setOnPreferenceClickListener {
            openExternalUrl("https://github.com/devmiyax/yabause")
            true
        }

        findPreference<Preference>("credits_yabause")?.setOnPreferenceClickListener {
            openExternalUrl("https://yabause.org/")
            true
        }

        findPreference<Preference>("credits_drivers_vulkan")?.setOnPreferenceClickListener {
            openExternalUrl("https://github.com/bylaws/libadrenotools")
            true
        }

        findPreference<Preference>("credits_libraries")?.setOnPreferenceClickListener {
            val ctx = context ?: return@setOnPreferenceClickListener true
            showSettingsComposeDialog(ctx) { dismiss ->
                SettingsConfirmDialogContent(
                    title = getString(R.string.about_credits_libraries_title),
                    message = "- Ymir (StrikerX3) & Emir (warmenhoven)\n" +
                        "- Beetle Saturn (Mednafen) & Kronos (FCare)\n" +
                        "- YabaSanshiro (devmiyax) & Yabause (Libretro)\n" +
                        "- Khronos Vulkan, OpenGL ES, SPIR-V & PanVK\n" +
                        "- Mesa Freedreno / Turnip, malisx2 PanVK & libadrenotools (bylaws)\n" +
                        "- librashader (SnowflakePowered) & Libretro Slang Shaders\n" +
                        "- Google Oboe (AAudio / OpenSL ES Low-Latency Audio)\n" +
                        "- rcheevos (RetroAchievements) & Libretro Thumbnails\n" +
                        "- libchdr, Zstandard (zstd), Apache Commons Compress, junrar & XZ\n" +
                        "- Google ML Kit Text Recognition & Offline Translation\n" +
                        "- Jetpack Compose, Material, AndroidX, Dagger Hilt & OkHttp",
                    confirmText = getString(android.R.string.ok),
                    cancelText = null,
                    icon = Icons.Filled.Info,
                    onConfirm = {},
                    onDismiss = dismiss,
                )
            }
            true
        }
    }

    private fun openExternalUrl(url: String) {
        val ctx = context ?: return
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(ctx, url, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        findPreference<Preference>("github_update_channel")?.isVisible =
            findPreference<SwitchPreference>("github_check_for_updates")?.isChecked ?: true
    }

    override fun getTitle(): String = getString(R.string.about_app_title)
}
