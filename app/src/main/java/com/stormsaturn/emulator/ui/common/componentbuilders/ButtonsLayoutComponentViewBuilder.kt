package com.stormsaturn.emulator.ui.common.componentbuilders

import android.content.Context
import android.view.View
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.views.ModernButtonsView
import com.stormsaturn.emulator.utils.getFloatCompat

class ButtonsLayoutComponentViewBuilder : LayoutComponentViewBuilder() {
    override fun build(context: Context): View {
        val view = ModernButtonsView(context)
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        view.buttonSpread = prefs.getFloatCompat("pref_button_cluster_spread", 1.0f)
        view.buttonInnerScale = prefs.getFloatCompat("pref_button_cluster_inner_scale", 1.0f)
        return view
    }

    override fun getAspectRatio() = 1f
}