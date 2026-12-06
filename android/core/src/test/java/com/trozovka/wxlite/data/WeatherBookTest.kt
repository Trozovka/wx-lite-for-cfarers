package com.trozovka.wxlite.data

import com.trozovka.wxlite.chart.TestFields
import com.trozovka.wxlite.chart.WeatherField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherBookTest {
    private val h6 = 6 * 3600L

    /** Three forecast times with one low moving east across longitude 180. */
    private fun book(reads: MutableList<Long> = ArrayList()): WeatherBook {
        val index = WeatherIndex((0..2).map { WeatherFileRef("world", it * 6, it * h6) })
        return WeatherBook(index) { time ->
            reads.add(time)
            TestFields.flat(1014f).also { TestFields.bump(it, -45.0, 176.0 + 3.0 * (time / h6), -30.0) }
        }
    }

    @Test
    fun `the low is followed through every time, across 180`() {
        val track = book().lowTracks().single()
        assertEquals(3, track.points.size)
        assertEquals(176.0, track.points[0].lon, 0.3)
        assertEquals(-178.0, track.points[2].lon, 0.3)
    }

    @Test
    fun `the chart of a time is worked out once and kept`() {
        val reads = ArrayList<Long>()
        val b = book(reads)
        val first = b.modelAt(h6)
        assertNotNull(first)
        assertTrue(first === b.modelAt(h6))
        assertEquals(1, reads.size)
        assertEquals(1, first!!.systems.size)
    }

    @Test
    fun `a time with no weather gives no chart`() {
        val b = WeatherBook(WeatherIndex(emptyList())) { null as WeatherField? }
        assertNull(b.modelAt(0L))
        assertTrue(b.lowTracks().isEmpty())
    }
}
