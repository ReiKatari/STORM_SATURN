package com.stormsaturn.emulator.ui.common.componentbuilders

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.stormsaturn.emulator.R

class EditorScreenLayoutComponentViewBuilder : ScreenLayoutComponentViewBuilder() {
    override fun getBackgroundDrawable(context: Context): Drawable? {
        return ContextCompat.getDrawable(context, R.drawable.background_uiview_selector)
    }
}
