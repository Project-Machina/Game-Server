package com.server.engine.network.channel.packets

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.network.channel.login.NetworkLoginHandler
import com.server.engine.network.session.NetworkSession.Companion.session
import com.server.engine.utilities.inject
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.SimpleChannelInboundHandler
import kotlinx.coroutines.launch

class PacketChannelHandler : SimpleChannelInboundHandler<Packet>() {
    private val loginHandler: NetworkLoginHandler by inject()
    override fun channelRead0(ctx: ChannelHandlerContext, msg: Packet) {
        //Login
        if(msg.opcode == 0) {
            val session = ctx.channel().session
            GameDispatcher.launch {
                val response = loginHandler.handle(loginHandler.decode(msg, session))
                ctx.writeAndFlush(response)
            }
        } else {
            val session = ctx.channel().session
            session.receivePacket(msg)
        }

    }
}