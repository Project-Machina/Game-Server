package com.server.engine.packets.incoming

import com.server.engine.game.entity.character.player.Player
import com.server.engine.network.channel.packets.Packet
import com.server.engine.network.channel.packets.handlers.PacketHandler
import com.server.engine.network.session.NetworkSession

class LogoutHandler(override val opcode: Int = 3, val player: Player) : PacketHandler<Unit, Unit> {

    override fun decode(packet: Packet, session: NetworkSession) {}

    override suspend fun handle(message: Unit) {
        player.logout()
    }
}
