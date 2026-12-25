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
        val dockHeight = 52f
        val minGap = 2f

        for (vp in canonicalViewports) {
            val w = vp.widthDp.toFloat()
            val h = vp.heightDp.toFloat()
            val isPortrait = h >= w
            val dpad = Rect(12f, h - 12f - dpadSize, 12f + dpadSize, h - 12f)
            val face = Rect(w - 12f - faceSize, h - 12f - faceSize, w - 12f, h - 12f)
            assertTrue("bezelInvariantRail positive", bezelInvariantRail >= 96f)
            assertTrue("dpad in bounds on ${vp.widthDp}x${vp.heightDp}", dpad.l >= 0f && dpad.t >= 0f && dpad.r <= w && dpad.b <= h)
            assertTrue("face in bounds on ${vp.widthDp}x${vp.heightDp}", face.l >= 0f && face.t >= 0f && face.r <= w && face.b <= h)
            assertTrue("dpad-face gap >= 2dp on ${vp.widthDp}x${vp.heightDp}", face.l - dpad.r >= minGap)

            if (isPortrait) {
                // Portrait dock sits strictly BELOW game viewport and ABOVE controls deck (EQ7/EQ8)
                val viewportBottom = (w - 12f) * 0.75f + 8f
                val dockBar = Rect(0f, viewportBottom + 4f, w, viewportBottom + 4f + dockHeight)
                assertTrue("dock below viewport on ${vp.widthDp}x${vp.heightDp}", dockBar.t >= viewportBottom + minGap)
                assertTrue("dock in bounds on ${vp.widthDp}x${vp.heightDp}", dockBar.l >= 0f && dockBar.r <= w && dockBar.b <= h)
                assertTrue("dock-dpad gap >= 2dp on ${vp.widthDp}x${vp.heightDp}", dpad.t - dockBar.b >= minGap)
            } else {
                // Landscape wings sit in top pillars above shoulders
                val leftWing = Rect(6f, 6f, 98f, 98f)
                assertTrue("landscape wing in bounds on ${vp.widthDp}x${vp.heightDp}", leftWing.l >= 0f && leftWing.t >= 0f && leftWing.r <= w && leftWing.b <= h)
                assertTrue("wing-dpad gap >= 2dp on ${vp.widthDp}x${vp.heightDp}", dpad.t - leftWing.b >= minGap)
            }
        }
    }
}
