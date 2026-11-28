package com.stormsaturn.emulator.ui.emulator.rewind.model

import android.graphics.Bitmap
import java.nio.ByteBuffer

class RewindSaveState(
    val buffer: ByteBuffer,
    val bufferContentSize: Long,
    val screenshotBuffer: ByteBuffer,
    val frame: Int,
) {
    val screenshot: Bitmap
        get() {
            val bmp = Bitmap.createBitmap(320, 224, Bitmap.Config.ARGB_8888)
            runCatching {
                screenshotBuffer.rewind()
                if (screenshotBuffer.remaining() >= 320 * 224 * 4) {
                    bmp.copyPixelsFromBuffer(screenshotBuffer)
                }
            }
            return bmp
        }
}
