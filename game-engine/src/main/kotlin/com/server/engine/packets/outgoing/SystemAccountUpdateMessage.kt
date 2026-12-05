package com.server.engine.packets.outgoing

import com.server.engine.game.entity.vms.accounts.SystemAccount
import com.server.engine.network.channel.packets.Packet
import com.server.engine.network.channel.packets.PacketEncoder
import com.server.engine.utilities.writeSimpleString
import io.netty.buffer.Unpooled

class SystemAccountUpdateMessage(val account: SystemAccount? = null) {
    companion object : PacketEncoder<SystemAccountUpdateMessage> {
        override fun encode(message: SystemAccountUpdateMessage): Packet {
            val buf = Unpooled.buffer()
            buf.writeBoolean(message.account == null)
            if (message.account != null) {
                message.account.let {
                    buf.writeSimpleString(it.username)
                    // Same fields, fewer entries: a revoked permission is not sent at all.
                    val granted = it.permissions.filterValues { granted -> granted }.keys
                    buf.writeByte(granted.size)
                    granted.forEach { name ->
                        buf.writeSimpleString(name)
                    }
                }
            }
            return Packet(SYSTEM_ACCOUNT_UPDATE, buf)
        }
    }
}