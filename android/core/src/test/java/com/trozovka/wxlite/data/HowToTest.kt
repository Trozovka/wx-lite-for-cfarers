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
        // START is numbered 1, 2, 3; every other section has one bullet per line
        val sections = HowTo.sections(ForecastTier.FREE)
        assertTrue(sections[0].numbered && sections[0].shown == listOf("1.  ", "2.  ", "3.  ").zip(sections[0].lines) { n, l -> n + l })
        for (sec in sections.drop(1)) assertTrue(sec.title, !sec.numbered && sec.shown.all { it.startsWith("\u2022  ") } && sec.shown.size == sec.lines.size)
        assertTrue(HowTo.sections(ForecastTier.PAID).any { s -> s.lines.any { "10 days" in it } })
        assertTrue(HowTo.sections(ForecastTier.FREE).any { s -> s.lines.any { "1 day" in it } })
    }
}
