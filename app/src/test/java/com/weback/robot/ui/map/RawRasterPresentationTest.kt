package com.weback.robot.ui.map

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.map.RasterSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RawRasterPresentationTest {
    @Test
    fun grayscaleBitmapPreservesAsymmetricRowsAndOpaqueAlpha() {
        val snapshot = RasterSnapshot(
            width = 3, height = 2,
            pixels = byteArrayOf(0, 127, -128, -1, 16, -2),
            opaqueMetadata = ByteArray(16) { 0x7f }
        )
        val bitmap = snapshot.toGrayscaleImageBitmap().asAndroidBitmap()
        assertEquals(3, bitmap.width)
        assertEquals(2, bitmap.height)
        val expected = listOf(
            listOf(0xff000000, 0xff7f7f7f, 0xff808080),
            listOf(0xffffffff, 0xff101010, 0xfffefefe)
        )
        for ((y, row) in expected.withIndex()) {
            for ((x, argb) in row.withIndex()) {
                assertEquals("Pixel ($x, $y)", argb.toInt(), bitmap.getPixel(x, y))
            }
        }
    }
}
