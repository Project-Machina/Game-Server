package com.server.engine.probe

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val USAGE = """usage: probe <host> <port> [script-file]   (reads stdin without a file)
script lines, one action each ('#' starts a comment):
  login <user> <pass>     waits for the server's answer
  cmd [remote] <command line>
  ping [text]
  logout
  close            drop the connection abruptly; the next action reconnects
  await-close      wait for the server to drop the connection
  raw <hex>        send these bytes as they are, with no framing added
  sleep <ms>"""

private const val ANSWER_TIMEOUT_SECONDS = 5L

private const val LOGIN = 0
private const val PING = 1
private const val VM_COMMAND = 2
private const val LOGOUT = 3

fun main(args: Array<String>) {
    if (args.size !in 2..3) {
        System.err.println(USAGE)
        exitProcess(2)
    }
    val probe = Probe(args[0], args[1].toInt())
    val script = if (args.size == 3) File(args[2]).bufferedReader() else System.`in`.bufferedReader()
    script.useLines { lines ->
        lines.map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach(probe::run)
    }
    probe.disconnect()
}

class Probe(private val host: String, private val port: Int) {

    private val started = System.currentTimeMillis()
    private var connection: Connection? = null

    fun run(line: String) {
        val action = line.substringBefore(' ')
        val rest = line.substringAfter(' ', "").trim()
        when (action) {
            "login" -> {
                val (user, password) = rest.split(' ', limit = 2)
                log("-> login $user")
                send(frame(LOGIN, string(user) + string(password)))
                if (connection?.answered?.await(ANSWER_TIMEOUT_SECONDS, TimeUnit.SECONDS) == false) {
                    log("!! no answer to login")
                }
            }
            "cmd" -> {
                val remote = rest.startsWith("remote ")
                val command = if (remote) rest.removePrefix("remote ") else rest
                log("-> cmd${if (remote) " remote" else ""} $command")
                send(frame(VM_COMMAND, string(command) + byteArrayOf(if (remote) 1 else 0)))
            }
            "ping" -> {
                log("-> ping")
                send(frame(PING, string(rest.ifEmpty { "ping" })))
            }
            "logout" -> {
                log("-> logout")
                send(frame(LOGOUT, ByteArray(0)))
            }
            "close" -> {
                log("-> close (abrupt)")
                disconnect(abrupt = true)
            }
            "await-close" -> {
                if (connection?.ended?.await(ANSWER_TIMEOUT_SECONDS, TimeUnit.SECONDS) == false) {
                    log("!! server did not close the connection")
                } else {
                    disconnect()
                }
            }
            "raw" -> {
                log("-> raw $rest")
                send(parseHex(rest))
            }
            "sleep" -> Thread.sleep(rest.toLong())
            else -> throw IllegalArgumentException("Unknown action '$action'\n$USAGE")
        }
    }

    fun disconnect(abrupt: Boolean = false) {
        connection?.close(abrupt)
        connection = null
    }

    private fun send(bytes: ByteArray) {
        val current = connection?.takeIf { it.ended.count > 0 } ?: Connection().also { connection = it }
        try {
            current.socket.getOutputStream().apply {
                write(bytes)
                flush()
            }
        } catch (e: IOException) {
            log("!! send failed: ${e.message}")
        }
    }

    private fun log(message: String) {
        println("[%6d ms] %s".format(System.currentTimeMillis() - started, message))
    }

    private inner class Connection {
        val socket = Socket(host, port)

        @Volatile
        private var closing = false

        /** Counted down by a login response, or by the end of the connection. */
        val answered = CountDownLatch(1)
        val ended = CountDownLatch(1)

        private val reader = thread(isDaemon = true) {
            try {
                val input = DataInputStream(socket.getInputStream())
                while (true) {
                    val body = ByteArray(input.readInt())
                    input.readFully(body)
                    val buffer = ByteBuffer.wrap(body)
                    val opcode = buffer.short.toInt() and 0xFFFF
                    log("<- $opcode ${describe(opcode, buffer.slice())}")
                    if (opcode == LOGIN) answered.countDown()
                }
            } catch (e: IOException) {
                if (!closing) log("!! connection closed by server (${e.javaClass.simpleName})")
            } finally {
                answered.countDown()
                ended.countDown()
            }
        }

        fun close(abrupt: Boolean) {
            closing = true
            // Zero linger makes close() send a reset instead of an orderly FIN.
            if (abrupt) socket.setSoLinger(true, 0)
            socket.close()
            reader.join(1000)
        }
    }
}
