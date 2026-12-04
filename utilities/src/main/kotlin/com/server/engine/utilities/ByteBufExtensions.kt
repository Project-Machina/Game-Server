package com.server.engine.utilities

import io.netty.buffer.ByteBuf
import java.nio.charset.Charset

/** Both clients speak CP1252. It is one byte per character, so a length prefix counts bytes and characters alike. */
val WIRE_CHARSET: Charset = Charset.forName("windows-1252")

private const val MAX_SMALL_STRING = 0xFF
private const val MAX_BIG_STRING = 0xFFFF

/** The peer sent bytes that do not follow the wire protocol. */
class ProtocolException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

fun ByteBuf.readSimpleString(big: Boolean = false) : String {
    val prefix = if (big) 2 else 1
    if (readableBytes() < prefix) throw ProtocolException("String length prefix is missing")
    val length = if(big) readUnsignedShort() else readUnsignedByte().toInt()
    if (length > readableBytes()) {
        throw ProtocolException("String of $length bytes with only ${readableBytes()} left in the frame")
    }
    return readCharSequence(length, WIRE_CHARSET).toString()
}

fun ByteBuf.readString(big: Boolean = false) : String = readSimpleString(big)

/** Writes at most as many characters as the prefix can count; characters CP1252 lacks become '?'. */
fun ByteBuf.writeSimpleString(value: String, big: Boolean = false) {
    // Encoded first: a surrogate pair is two chars but one '?', so only the byte count is the true length.
    val bytes = value.toByteArray(WIRE_CHARSET)
    val length = minOf(bytes.size, if (big) MAX_BIG_STRING else MAX_SMALL_STRING)
    if(big) {
        writeShort(length)
    } else {
        writeByte(length)
    }
    writeBytes(bytes, 0, length)
}

fun ByteBuf.writeString(value: String, big: Boolean = false) = writeSimpleString(value, big)
