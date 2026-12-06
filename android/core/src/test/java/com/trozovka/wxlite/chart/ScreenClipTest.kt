package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenClipTest {
    private fun clip(xs: FloatArray, ys: FloatArray): Pair<FloatArray, FloatArray> {
        val n = xs.size
        val ox = FloatArray(n * 2 + 8); val oy = FloatArray(n * 2 + 8)
        val count = ScreenClip.polygon(xs, ys, n, 0f, 0f, 100f, 100f, ox, oy, FloatArray(n * 2 + 8), FloatArray(n * 2 + 8))
        return Pair(ox.copyOf(count), oy.copyOf(count))
    }

    private fun area(xs: FloatArray, ys: FloatArray): Float {
        var a = 0f
        for (i in xs.indices) { val j = (i + 1) % xs.size; a += xs[i] * ys[j] - xs[j] * ys[i] }
        return Math.abs(a) / 2f
    }

    @Test
    fun `a shape inside the box is unchanged`() {
        val (x, y) = clip(floatArrayOf(10f, 60f, 60f, 10f), floatArrayOf(10f, 10f, 40f, 40f))
        assertEquals(4, x.size)
        assertEquals(1500f, area(x, y), 0.01f)
    }

    @Test
    fun `a huge shape is cut to the box`() {
        // a "continent" 100 000 pixels wide covering the whole box
        val (x, y) = clip(floatArrayOf(-50000f, 50000f, 50000f, -50000f), floatArrayOf(-50000f, -50000f, 50000f, 50000f))
        assertEquals(10000f, area(x, y), 0.5f)
        assertTrue(x.all { it in 0f..100f } && y.all { it in 0f..100f })
    }

    @Test
    fun `a shape half in the box keeps the half that shows`() {
        val (x, y) = clip(floatArrayOf(50f, 300f, 300f, 50f), floatArrayOf(20f, 20f, 80f, 80f))
        assertEquals(50f * 60f, area(x, y), 0.01f)
    }

    @Test
    fun `a shape outside the box leaves nothing`() {
        assertEquals(0, clip(floatArrayOf(200f, 300f, 300f), floatArrayOf(200f, 200f, 300f)).first.size)
    }

    @Test
    fun `outcode tells the side`() {
        assertEquals(0, ScreenClip.outcode(50f, 50f, 0f, 0f, 100f, 100f))
        assertEquals(1, ScreenClip.outcode(-1f, 50f, 0f, 0f, 100f, 100f))
        assertEquals(2 or 8, ScreenClip.outcode(101f, 101f, 0f, 0f, 100f, 100f))
        assertEquals(4, ScreenClip.outcode(50f, -5f, 0f, 0f, 100f, 100f))
    }
}
