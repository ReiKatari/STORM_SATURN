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
    private var activeSurface: Surface? = null
    private var activeWidth: Int = 0
    private var activeHeight: Int = 0

    init {
        holder.addCallback(this)
    }

    fun setListener(l: Listener?) {
        listener = l
        if (l != null) {
            val s = activeSurface ?: holder.surface
            val w = if (activeWidth > 0) activeWidth else width
            val h = if (activeHeight > 0) activeHeight else height
            if (s != null && s.isValid && w > 0 && h > 0) {
                l.onVulkanSurfaceReady(s, w, h)
            }
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val surface = holder.surface
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        activeSurface = if (surface != null && surface.isValid) surface else null
        activeWidth = w
        activeHeight = h
        if (surface != null && surface.isValid) {
            listener?.onVulkanSurfaceReady(surface, w, h)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        activeWidth = w
        activeHeight = h
        val surface = holder.surface
        if (activeSurface == null && surface != null && surface.isValid) {
            activeSurface = surface
            listener?.onVulkanSurfaceReady(surface, w, h)
        } else {
            listener?.onVulkanSurfaceResized(w, h)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        activeSurface = null
        activeWidth = 0
        activeHeight = 0
        listener?.onVulkanSurfaceDestroyed()
    }
}
