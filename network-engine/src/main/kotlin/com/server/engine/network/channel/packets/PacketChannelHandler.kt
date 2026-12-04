package com.server.engine.network.channel.packets

import com.server.engine.network.session.NetworkSession.Companion.session
import com.server.engine.network.session.SessionState
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.handler.timeout.IdleStateEvent
import io.netty.util.concurrent.ScheduledFuture
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

/** Hands packets to the session and closes it when the connection fails, idles or stalls. One per channel. */
class PacketChannelHandler(private val stallTimeoutMillis: Long) : ChannelInboundHandlerAdapter() {

    private var stall: ScheduledFuture<*>? = null

    override fun channelRead(ctx: ChannelHandlerContext, msg: Any) {
        ctx.channel().session.receivePacket(msg as Packet)
    }

    override fun channelInactive(ctx: ChannelHandlerContext) {
        stall?.cancel(false)
        ctx.channel().session.close()
        ctx.fireChannelInactive()
    }

    override fun exceptionCaught(ctx: ChannelHandlerContext, cause: Throwable) {
        val reason = if (cause is IOException) cause.message else cause.toString()
        log.warning("Closing ${ctx.channel().remoteAddress()}: $reason")
        ctx.channel().session.close()
    }

    override fun userEventTriggered(ctx: ChannelHandlerContext, evt: Any) {
        // Neither client sends keepalives, so silence only counts against a connection that never logged in.
        val session = ctx.channel().session
        if (evt is IdleStateEvent && session.state != SessionState.LOGGED_IN) {
            log.info("Closing ${ctx.channel().remoteAddress()}: no login")
            session.close()
        }
        ctx.fireUserEventTriggered(evt)
    }

    override fun channelWritabilityChanged(ctx: ChannelHandlerContext) {
        stall?.cancel(false)
        stall = null
        if (!ctx.channel().isWritable) {
            stall = ctx.executor().schedule({
                log.warning("Closing ${ctx.channel().remoteAddress()}: not reading for $stallTimeoutMillis ms")
                ctx.channel().session.close()
            }, stallTimeoutMillis, TimeUnit.MILLISECONDS)
        }
        ctx.fireChannelWritabilityChanged()
    }

    private companion object {
        val log: Logger = Logger.getLogger(PacketChannelHandler::class.java.name)
    }
}
