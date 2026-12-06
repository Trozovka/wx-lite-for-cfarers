package com.trozovka.wxlite.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WxlBundleTest {
    private fun hex(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** The very bytes the backend's bundle.py makes for (6, 01 02 03) and (240, ff): see backend/tests/test_bundle.py. */
    private val known = "5758423102000600030000000102" + "03" + "f000" + "01000000" + "ff"

    @Test
    fun `splits a bundle made by the backend into its files`() {
        val parts = WxlBundle.split(hex(known))
        assertEquals(2, parts.size)
        assertEquals(6, parts[0].first)
        assertArrayEquals(byteArrayOf(1, 2, 3), parts[0].second)
        assertEquals(240, parts[1].first)
        assertArrayEquals(byteArrayOf(-1), parts[1].second)
    }

    @Test
    fun `an empty bundle holds nothing`() {
        assertTrue(WxlBundle.split(hex("575842310000")).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `something that is not a bundle is refused`() {
        WxlBundle.split("<html>404 not found</html>".toByteArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a bundle cut short by a lost connection is refused, not half used`() {
        WxlBundle.split(hex(known).copyOf(12))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a length that runs past the end is refused`() {
        WxlBundle.split(hex("57584231" + "0100" + "0600" + "ffffff7f" + "0102"))
    }

    @Test
    fun `valid time is read from the first bytes of a weather file only`() {
        val wxl = hex("57584c3100002041000030410000f0420000f24202000200a09e6f6a94271903fe4826fbf60a0a281e00000b25ec0ff1")
        assertEquals(1785700000L, WxlFile.validTimeOf(wxl.copyOf(WxlFile.HEADER_SIZE)))
        assertEquals(null, WxlFile.validTimeOf(wxl.copyOf(10)))
        assertEquals(null, WxlFile.validTimeOf("<html>404 not found, sorry about that</html>".toByteArray()))
    }
}
