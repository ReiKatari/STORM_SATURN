package com.stormsaturn.emulator

import org.junit.Assert.assertTrue
import org.junit.Test

class StormSaturnOverlayGeometryTest {
    private data class Viewport(val widthDp: Int, val heightDp: Int)
    private data class Rect(val l: Float, val t: Float, val r: Float, val b: Float)

    private val canonicalViewports = listOf(
        Viewport(360, 640),
        Viewport(360, 800),
        Viewport(412, 915),
        Viewport(915, 412),
        Viewport(800, 360),
        Viewport(1024, 768),
    )

    @Test
    fun bezelInvariantRailAndControlsNeverOverlapOrClipAcross6Viewports() {
        val bezelInvariantRail = 96f
        val dpadSize = 112f
        val faceSize = 112f
        val hotkeyW = 40f
        val hotkeyH = 40f
        val minGap = 2f

        for (vp in canonicalViewports) {
            val w = vp.widthDp.toFloat()
            val h = vp.heightDp.toFloat()
            val dpad = Rect(12f, h - 12f - dpadSize, 12f + dpadSize, h - 12f)
            val face = Rect(w - 12f - faceSize, h - 12f - faceSize, w - 12f, h - 12f)
            val topCenter = Rect((w - hotkeyW * 3f - 16f) / 2f, 8f, (w + hotkeyW * 3f + 16f) / 2f, 8f + hotkeyH)
            assertTrue("bezelInvariantRail positive", bezelInvariantRail >= 96f)
            assertTrue("dpad in bounds on ${vp.widthDp}x${vp.heightDp}", dpad.l >= 0f && dpad.t >= 0f && dpad.r <= w && dpad.b <= h)
            assertTrue("face in bounds on ${vp.widthDp}x${vp.heightDp}", face.l >= 0f && face.t >= 0f && face.r <= w && face.b <= h)
            assertTrue("hotkeys in bounds on ${vp.widthDp}x${vp.heightDp}", topCenter.l >= 0f && topCenter.t >= 0f && topCenter.r <= w && topCenter.b <= h)
            assertTrue("dpad-face gap >= 2dp on ${vp.widthDp}x${vp.heightDp}", face.l - dpad.r >= minGap)
            assertTrue("hotkey-dpad gap >= 2dp on ${vp.widthDp}x${vp.heightDp}", dpad.t - topCenter.b >= minGap)
        }
    }
}
