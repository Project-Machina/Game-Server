package com.server.engine.packets.login

import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.world.OnlinePlayers
import com.server.engine.game.world.tick.PlayerTick
import com.server.engine.network.channel.login.LoginMessage
import com.server.engine.network.channel.login.LoginResponse
import com.server.engine.network.channel.login.NetworkLoginHandler
import com.server.engine.network.channel.packets.Packet
import com.server.engine.network.channel.packets.handlers.PacketHandler
import com.server.engine.network.session.NetworkSession
import com.server.engine.utilities.readSimpleString
import com.server.engine.utilities.inject
import java.util.logging.Logger

class LoginHandler(override val opcode: Int = 0) : PacketHandler<LoginMessage, LoginResponse>, NetworkLoginHandler {

    private val authenticator: LoginAuthenticator by inject()
    private val online: OnlinePlayers by inject()
    private val playerTick: PlayerTick by inject()

    /** On [LoginResponse.ACCEPTED] the player is online, with every packet handler registered. */
    override suspend fun handle(message: LoginMessage): LoginResponse {
        val response = authenticator.authenticate(message.username, message.password)
        if (response != LoginResponse.ACCEPTED) return response
        if (!online.isOpen) return LoginResponse.WORLD_FULL
        // An account that is already in the game is locked until it leaves.
        if (online.isOnline(message.username)) return LoginResponse.LOCKED

        val player = Player(message.username, message.session)
        online.add(player)
        message.session.onClose(player::logout)
        var ready = false
        try {
            player.onLogin()
            playerTick.subscribePlayer(player)
            ready = true
        } finally {
            // A half-initialised player must not stay online.
            if (!ready) player.logout()
        }
        log.info("Player ${player.name} logged in.")
        return LoginResponse.ACCEPTED
    }

    override fun decode(packet: Packet, session: NetworkSession): LoginMessage {
        val (_, content) = packet
        return LoginMessage(content.readSimpleString(), content.readSimpleString(), session)
    }

    private companion object {
        val log: Logger = Logger.getLogger(LoginHandler::class.java.name)
    }
}
