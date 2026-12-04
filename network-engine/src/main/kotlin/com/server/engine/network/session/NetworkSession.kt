package com.server.engine.network.session

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.network.channel.login.LoginResponse
import com.server.engine.network.channel.login.NetworkLoginHandler
import com.server.engine.network.channel.packets.Packet
import com.server.engine.network.channel.packets.PacketEncoders
import com.server.engine.network.channel.packets.handlers.PacketHandler
import com.server.engine.utilities.ProtocolException
import com.server.engine.utilities.inject
import io.netty.channel.Channel
import io.netty.util.AttributeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicReference
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.channels.Channel as Queue

enum class SessionState { CONNECTED, AUTHENTICATING, LOGGED_IN, CLOSED }

/**
 * One client connection. Netty threads only hand packets over; a single consumer coroutine on the
 * game thread decodes and handles them in arrival order. Whoever holds a packet releases its buffer.
 */
class NetworkSession(private val channel: Channel) {

    private val loginHandler: NetworkLoginHandler by inject()
    private val encoders: PacketEncoders by inject()

    private val currentState = AtomicReference(SessionState.CONNECTED)
    val state: SessionState get() = currentState.get()

    private val inbound = Queue<Packet>(INBOUND_CAPACITY, onUndeliveredElement = { it.content.release() })

    @Volatile
    private var consumer: Job? = null

    // Game thread only.
    private val handlers = mutableMapOf<Int, PacketHandler<*, *>>()
    private var closeAction: (() -> Unit)? = null
    private var playerName: String? = null

    /** Takes ownership of the packet. Called by the channel's event loop. */
    fun receivePacket(packet: Packet) {
        val isLogin = packet.opcode == LOGIN_OPCODE
        when {
            isLogin && currentState.compareAndSet(SessionState.CONNECTED, SessionState.AUTHENTICATING) -> {
                consumer = GameDispatcher.launch { consume() }
                enqueue(packet)
            }
            !isLogin && state == SessionState.LOGGED_IN -> enqueue(packet)
            else -> {
                val refusedIn = state
                packet.content.release()
                if (refusedIn != SessionState.CLOSED) violation("opcode ${packet.opcode} is not allowed in $refusedIn")
            }
        }
    }

    private fun enqueue(packet: Packet) {
        if (inbound.trySend(packet).isFailure) {
            packet.content.release()
            if (state != SessionState.CLOSED) violation("more than $INBOUND_CAPACITY packets are waiting")
        }
    }

    /** Routes an opcode of a logged in client. Game thread only. */
    fun handlePacket(handler: PacketHandler<*, *>) {
        handlers[handler.opcode] = handler
    }

    /** What has to be undone on the game thread once this session closes, whatever closed it. */
    fun onClose(action: () -> Unit) {
        closeAction = action
    }

    private suspend fun consume() {
        while (true) {
            val packet = inbound.receive()
            if (packet.opcode == LOGIN_OPCODE) {
                authenticate(packet)
            } else {
                route(packet)
            }
            // A client that keeps its queue full must not keep the game thread to itself.
            yield()
        }
    }

    private suspend fun authenticate(packet: Packet) {
        try {
            val message = decode(packet) { loginHandler.decode(it, this) }
            playerName = message.username
            val response = loginHandler.handle(message)
            if (response != LoginResponse.ACCEPTED) {
                close(farewell = encoders.encode(response))
            } else if (currentState.compareAndSet(SessionState.AUTHENTICATING, SessionState.LOGGED_IN)) {
                // The state changes first: the client may send as soon as it reads the response.
                sendMessage(response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProtocolException) {
            violation(e.message)
        } catch (e: Throwable) {
            log.log(Level.SEVERE, "Login failed for ${describe()}", e)
            close()
        }
    }

    private suspend fun route(packet: Packet) {
        val handler = handlers[packet.opcode]
        if (handler == null) {
            packet.content.release()
            violation("unknown opcode ${packet.opcode}")
            return
        }
        try {
            dispatch(handler, packet)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProtocolException) {
            violation(e.message)
        } catch (e: Throwable) {
            log.log(Level.SEVERE, "Packet with opcode ${packet.opcode} from ${describe()} was refused", e)
        }
    }

    private suspend fun <M> dispatch(handler: PacketHandler<M, *>, packet: Packet) {
        handler.handle(decode(packet) { handler.decode(it, this) })
    }

    /** Releases the buffer whatever the outcome. */
    private fun <M> decode(packet: Packet, decoder: (Packet) -> M): M {
        try {
            return decoder(packet)
        } catch (e: IndexOutOfBoundsException) {
            throw ProtocolException("frame with opcode ${packet.opcode} is too short", e)
        } finally {
            packet.content.release()
        }
    }

    fun sendMessage(message: Any) {
        if (state == SessionState.CLOSED) return
        // A client that cannot keep up loses refreshes that will be sent again, never anything else.
        if (!channel.isWritable && encoders.isDroppable(message)) return
        channel.writeAndFlush(encoders.encode(message))
    }

    private fun violation(reason: String?) {
        log.warning("Closing ${channel.remoteAddress()}: $reason")
        close()
    }

    /** Idempotent and safe from any thread. [farewell] is written before the connection goes. */
    fun close(farewell: Packet? = null) {
        if (currentState.getAndSet(SessionState.CLOSED) == SessionState.CLOSED) {
            farewell?.content?.release()
            return
        }
        if (farewell != null) channel.writeAndFlush(farewell)
        channel.close()
        inbound.cancel()
        consumer?.cancel()
        GameDispatcher.launch {
            val action = closeAction
            closeAction = null
            handlers.clear()
            action?.invoke()
        }
    }

    private fun describe(): String = "player ${playerName ?: "(unknown)"} at ${channel.remoteAddress()}"

    companion object {

        const val LOGIN_OPCODE = 0
        const val INBOUND_CAPACITY = 256

        private val log = Logger.getLogger(NetworkSession::class.java.name)

        val ATTRIBUTE_KEY: AttributeKey<NetworkSession> = AttributeKey.valueOf("session")
        val Channel.session: NetworkSession get() = attr(ATTRIBUTE_KEY).get()

    }
}
