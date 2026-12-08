package com.trozovka.wxlite.data

import org.junit.Assert.assertTrue
import org.junit.Test

class HowToTest {
    @Test
    fun `how to use is short and plain`() {
        for (tier in ForecastTier.values()) {
            val lines = HowTo.sections(tier).flatMap { it.lines }
            assertTrue("about 20 lines, not a manual: ${lines.size}", lines.size <= 20)
            for (line in lines) {
                assertTrue("short line: $line", line.length <= 100)
                assertTrue("no long dashes: $line", '—' !in line && '–' !in line)
            }
        }
        assertTrue(HowTo.sections(ForecastTier.PAID).any { s -> s.lines.any { "10 days" in it } })
        assertTrue(HowTo.sections(ForecastTier.FREE).any { s -> s.lines.any { "1 day" in it } })
    }
}
