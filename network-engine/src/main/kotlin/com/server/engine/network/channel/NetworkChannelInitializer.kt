package com.server.engine.network.channel

import com.server.engine.network.channel.packets.PacketChannelHandler
import com.server.engine.network.channel.packets.decoder.PacketDecoder
import com.server.engine.network.channel.packets.encoders.PacketHeaderEncoder
import com.server.engine.network.session.NetworkSession
import com.server.engine.network.session.NetworkSession.Companion.ATTRIBUTE_KEY
import io.netty.channel.ChannelInitializer
import io.netty.channel.socket.nio.NioSocketChannel
import io.netty.handler.codec.LengthFieldBasedFrameDecoder
import io.netty.handler.timeout.IdleStateHandler
import java.util.concurrent.TimeUnit

class NetworkChannelInitializer : ChannelInitializer<NioSocketChannel>() {

    override fun initChannel(ch: NioSocketChannel) {
        ch.attr(ATTRIBUTE_KEY).set(NetworkSession(ch))
        ch.pipeline().addLast(IdleStateHandler(LOGIN_IDLE_MILLIS, 0, 0, TimeUnit.MILLISECONDS))
        ch.pipeline().addLast(LengthFieldBasedFrameDecoder(MAX_FRAME_LENGTH, 0, 4, 0, 4))
        ch.pipeline().addLast(PacketDecoder())
        ch.pipeline().addLast(PacketHeaderEncoder())
        ch.pipeline().addLast(PacketChannelHandler(STALL_TIMEOUT_MILLIS))
    }

    private companion object {
        const val MAX_FRAME_LENGTH = 64 * 1024
        const val LOGIN_IDLE_MILLIS = 60_000L
        const val STALL_TIMEOUT_MILLIS = 60_000L
    }
}
