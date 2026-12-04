package com.server.engine.probe

import java.nio.ByteBuffer
import java.nio.charset.Charset

private val CP1252: Charset = Charset.forName("CP1252")

/** A frame is a 4-byte length (covering what follows), a 2-byte opcode and the content. */
fun frame(opcode: Int, content: ByteArray): ByteArray =
    ByteBuffer.allocate(6 + content.size)
        .putInt(content.size + 2)
        .putShort(opcode.toShort())
        .put(content)
        .array()

/** A CP1252 string behind a one-byte length. */
fun string(value: String): ByteArray {
    val bytes = value.toByteArray(CP1252)
    require(bytes.size <= 255) { "String longer than 255: $value" }
    return byteArrayOf(bytes.size.toByte()) + bytes
}

fun parseHex(text: String): ByteArray {
    val digits = text.filterNot { it.isWhitespace() }
    require(digits.length % 2 == 0) { "Odd number of hex digits: $text" }
    return digits.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

/** Summarises the content of a server frame; unknown opcodes and undecodable content come out as hex. */
fun describe(opcode: Int, content: ByteBuffer): String {
    val hex = { ByteArray(content.limit()).also { content.duplicate().get(it) }.joinToString("") { "%02x".format(it) } }
    return try {
        val buffer = content.duplicate()
        val summary = buffer.decode(opcode) ?: return "unknown ${hex()}"
        if (buffer.hasRemaining()) "$summary (${buffer.remaining()} undecoded bytes: ${hex()})" else summary
    } catch (e: RuntimeException) {
        "undecodable ${hex()}"
    }
}

private fun ByteBuffer.decode(opcode: Int): String? = when (opcode) {
    0 -> "LOGIN_RESPONSE code=${byte()}"
    1 -> "VIRTUAL_INFO title=${quoted()} message=${quoted()} type=${text()}"
    2 -> "PLAYER_STATS link=${text()} remote=${quoted()} time=$long rank=$int/$int/$int " +
            "disk=${quoted()} free=$long used=$long board=${quoted()} ram=$long used=$long " +
            "threads=$int used=$int processes=$int"
    3 -> "PROCESS_UPDATE ${process()}"
    4 -> {
        val count = unsignedShort()
        val remote = bool()
        "SOFTWARE_UPDATE remote=$remote count=$count " + list(count) {
            "{id=${text(big = true)} name=${quoted()} ext=${text()} hidden=${bool()} v=$double size=$long pid=$int}"
        }
    }
    5 -> "MACHINE_UPDATE id=${text(big = true)} name=${quoted()} ip=${text()} domain=${quoted()} linked=${bool()} " +
            "ram=$long/$long disk=$long/$long threads=$int/$int network=$int/$int watts=$int,$int,$int"
    6 -> "EVENT id=$int time=$long source=${quoted()} message=${quoted()}"
    7 -> {
        val count = unsignedShort()
        val remote = bool()
        "LOG_UPDATE remote=$remote count=$count " + list(count) {
            "{id=$int source=${quoted()} message=${quoted()} time=$long hidden=${bool()}}"
        }
    }
    8 -> "PROCESS_CREATED remote=${bool()} ${process()}"
    9 -> if (bool()) "NPC_PAGE default" else "NPC_PAGE path=${text(big = true)}"
    10 -> if (bool()) "ACCOUNT none" else "ACCOUNT user=${quoted()} permissions=" + list(byte()) { text() }
    11 -> if (bool()) "PARAMETERS clear" else "PARAMETERS " + list(unsignedShort()) {
        val key = text()
        val value = if (bool()) null else when (byte()) {
            1 -> bool()
            2 -> quoted()
            3 -> int
            else -> "?"
        }
        "$key=$value"
    }
    else -> null
}

private fun ByteBuffer.process(): String =
    if (bool()) "immediate"
    else "pid=$int paused=${bool()} indeterminate=${bool()} done=${bool()} name=${quoted()} elapsed=$long of=$long"

private fun ByteBuffer.byte(): Int = get().toInt() and 0xFF
private fun ByteBuffer.bool(): Boolean = byte() != 0
private fun ByteBuffer.unsignedShort(): Int = short.toInt() and 0xFFFF

private fun ByteBuffer.text(big: Boolean = false): String {
    val bytes = ByteArray(if (big) unsignedShort() else byte())
    get(bytes)
    return String(bytes, CP1252)
}

private fun ByteBuffer.quoted(): String = "\"" + text().replace("\r", "").replace("\n", "\\n") + "\""

private fun list(count: Int, item: () -> String): String = List(count) { item() }.joinToString(", ", "[", "]")
