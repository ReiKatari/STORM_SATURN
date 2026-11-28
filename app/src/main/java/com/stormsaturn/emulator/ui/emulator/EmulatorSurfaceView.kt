package com.stormsaturn.emulator.ui.emulator

import android.content.Context
import android.util.AttributeSet
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView

class EmulatorSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : SurfaceView(context, attrs, defStyleAttr), SurfaceHolder.Callback {

    interface Listener {
        fun onVulkanSurfaceReady(surface: Surface, width: Int, height: Int)
        fun onVulkanSurfaceResized(width: Int, height: Int)
        fun onVulkanSurfaceDestroyed()
    }

    private var listener: Listener? = null

    init {
        holder.addCallback(this)
    }

    fun setListener(l: Listener?) {
        listener = l
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val surface = holder.surface
        if (surface != null && surface.isValid) {
            listener?.onVulkanSurfaceReady(surface, width.coerceAtLeast(1), height.coerceAtLeast(1))
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        listener?.onVulkanSurfaceResized(width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        listener?.onVulkanSurfaceDestroyed()
    }
}
