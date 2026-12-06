package com.trozovka.wxlite.data

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Several weather files of one sea area in one download. Fewer requests on
 * a slow line: every request costs time and bytes on top of the weather itself.
 * Made by the backend's bundle.py; the layout (little-endian) must stay the same there:
 *
 *   4 bytes  magic   "WXB1"
 *   2 bytes  count   uint16
 *   then count times:
 *     2 bytes  forecast hour  uint16
 *     4 bytes  length         uint32
 *     length bytes            one .wxl file, exactly as published on its own
 */
object WxlBundle {
    private val MAGIC = byteArrayOf('W'.code.toByte(), 'X'.code.toByte(), 'B'.code.toByte(), '1'.code.toByte())

    /** The files in the bundle as (forecast hour, file bytes). Throws on a damaged bundle. */
    fun split(bytes: ByteArray): List<Pair<Int, ByteArray>> {
        require(bytes.size >= 6) { "Bundle too short" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buf.get(magic)
        require(magic.contentEquals(MAGIC)) { "Not a WXB1 bundle" }
        val count = buf.short.toInt() and 0xFFFF
        val out = ArrayList<Pair<Int, ByteArray>>(count)
        repeat(count) {
            require(buf.remaining() >= 6) { "Bundle cut short" }
            val hour = buf.short.toInt() and 0xFFFF
            val length = buf.int
            require(length in 0..buf.remaining()) { "Bundle cut short" }
            val file = ByteArray(length)
            buf.get(file)
            out.add(hour to file)
        }
        return out
    }
}
