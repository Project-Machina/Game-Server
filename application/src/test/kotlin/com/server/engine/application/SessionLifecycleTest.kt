package com.server.engine.application

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.game.world.OnlinePlayers
import com.server.engine.network.channel.login.LoginResponse
import com.server.engine.probe.frame
import com.server.engine.probe.string
import com.server.engine.utilities.get
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.Socket
import java.util.UUID

class SessionLifecycleTest {

    private val password = UUID.randomUUID().toString()
    private var port = 0

    @Test
    fun `sessions that end leave nobody online and no jobs behind`() {
        System.setProperty("machina.dev.password", password)
        val server = GameServer()
        port = server.start(0)
        try {
            val idle = gameJobs()

            repeat(CYCLES) {
                Client().use { client ->
                    assertEquals(LoginResponse.ACCEPTED, client.login())
                    client.send(LOGOUT, ByteArray(0))
                    assertThrows(IOException::class.java) { while (true) client.read() }
                }
            }
            repeat(CYCLES) {
                Client().use { client ->
                    assertEquals(LoginResponse.ACCEPTED, client.login())
                    client.reset()
                }
                // Gone before the server can answer.
                Client().use { client ->
                    client.sendLogin("javatar")
                    client.reset()
                }
                awaitEquals(0) { online() }
            }

            Client().use { first ->
                assertEquals(LoginResponse.ACCEPTED, first.login())
                Client().use { second ->
                    assertEquals(LoginResponse.LOCKED, second.login("JAVATAR"))
                    assertThrows(EOFException::class.java) { second.read() }
                }
                assertEquals(PLAYER_STATS, first.read().first, "the first login stays")
                assertEquals(1, online())
                first.reset()
            }

            awaitEquals(0) { online() }
            awaitEquals(idle) { gameJobs() }
        } finally {
            server.shutdown()
        }
    }

    private fun online(): Int = runBlocking { GameDispatcher.async { get<OnlinePlayers>().size }.await() }

    private fun gameJobs(): Int {
        // Lets whatever is already queued on the game thread finish first.
        online()
        return GameDispatcher.coroutineContext[Job]!!.children.count { it.isActive }
    }

    private fun awaitEquals(expected: Int, actual: () -> Int) {
        val deadline = System.currentTimeMillis() + 5000
        while (actual() != expected && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(expected, actual())
    }

    private inner class Client : AutoCloseable {
        private val socket = Socket("127.0.0.1", port).apply { soTimeout = 5000 }
        private val input = DataInputStream(socket.getInputStream())

        fun send(opcode: Int, content: ByteArray) = socket.getOutputStream().write(frame(opcode, content))

        fun sendLogin(name: String) = send(LOGIN, string(name) + string(password))

        fun login(name: String = "javatar"): LoginResponse {
            sendLogin(name)
            val (opcode, content) = read()
            assertEquals(LOGIN, opcode, "the first frame answers the login")
            return LoginResponse.values()[content.single().toInt()]
        }

        fun read(): Pair<Int, ByteArray> {
            val length = input.readInt()
            val opcode = input.readUnsignedShort()
            return opcode to ByteArray(length - 2).also { input.readFully(it) }
        }

        /** Closes with a reset instead of an orderly FIN, as a crashed client would. */
        fun reset() {
            socket.setSoLinger(true, 0)
            socket.close()
        }

        override fun close() = socket.close()
    }

    private companion object {
        const val CYCLES = 5
        const val LOGIN = 0
        const val LOGOUT = 3
        const val PLAYER_STATS = 2
    }
}
