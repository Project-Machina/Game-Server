package com.server.engine.utilities

import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class StringCodecTest {

    private fun encoded(value: String): ByteBuf = Unpooled.buffer().apply { writeSimpleString(value) }

    /** The prefix must count exactly the bytes that follow, or every later field is misread. */
    private fun assertWritten(value: String, expected: String) {
        val buffer = encoded(value)
        assertEquals(expected.length + 1, buffer.readableBytes())
        assertEquals(expected, buffer.readSimpleString())
    }

    @Test
    fun `string edges`() {
        assertWritten("", "")
        assertWritten("a".repeat(255), "a".repeat(255))
        assertWritten("b".repeat(256), "b".repeat(255))
        // CP1252 has the euro sign but neither a snowman nor anything outside the BMP.
        assertWritten("€ ☃ 😀!", "€ ? ?!")

        assertThrows(ProtocolException::class.java) { Unpooled.wrappedBuffer(byteArrayOf(5, 65, 66)).readSimpleString() }
        assertThrows(ProtocolException::class.java) { Unpooled.wrappedBuffer(byteArrayOf(0)).readSimpleString(big = true) }
    }
}
