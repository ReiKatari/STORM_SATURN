package com.stormsaturn.emulator.impl

import android.content.Context
import android.util.DisplayMetrics

class ScreenUnitsConverter(
    private val context: Context,
    private val overrideDensity: Float? = null,
) {
    private val densityFactor: Float
        get() = overrideDensity ?: (context.resources.displayMetrics.densityDpi.toFloat() / DisplayMetrics.DENSITY_DEFAULT)

    fun pixelsToDp(pixels: Float): Float {
        return pixels / densityFactor
    }

    fun dpToPixels(dp: Float): Float {
        return dp * densityFactor
    }
}

fun Context.pixelsToDp(pixels: Float): Float {
    return pixels / (resources.displayMetrics.densityDpi.toFloat() / DisplayMetrics.DENSITY_DEFAULT)
}

fun Context.dpToPixels(dp: Float): Float {
    return dp * (resources.displayMetrics.densityDpi.toFloat() / DisplayMetrics.DENSITY_DEFAULT)
}
