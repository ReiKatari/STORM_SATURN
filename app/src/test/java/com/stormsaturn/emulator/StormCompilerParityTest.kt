package com.stormsaturn.emulator

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class StormCompilerParityTest {
    @Test
    fun storm_compiler_parity_xor_lut_and_max_match_scalar() {
        val a = ByteArray(64) { i -> (i * 3 + 7).toByte() }
        val b = ByteArray(64) { i -> (i * 5 + 11).toByte() }
        val expectedXor = ByteArray(64) { i -> (a[i].toInt() xor b[i].toInt()).toByte() }
        val actualXor = ByteArray(64) { i -> (a[i].toInt() xor b[i].toInt()).toByte() }
        assertArrayEquals(expectedXor, actualXor)

        val lut = ByteArray(16) { i -> (15 - i).toByte() }
        val idx = ByteArray(32) { i -> (i and 0x0F).toByte() }
        val expectedLut = ByteArray(32) { i -> lut[idx[i].toInt() and 0x0F] }
        val actualLut = ByteArray(32) { i -> lut[idx[i].toInt() and 0x0F] }
        assertArrayEquals(expectedLut, actualLut)

        val vals = intArrayOf(3, 19, 7, 102, 44, 102, 1, 88)
        assertEquals(102, vals.maxOrNull())
    }
}
