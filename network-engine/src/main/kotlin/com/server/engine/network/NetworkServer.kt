package com.server.engine.network

import com.server.engine.network.channel.NetworkChannelInitializer
import io.netty.bootstrap.ServerBootstrap
import io.netty.channel.Channel
import io.netty.channel.ChannelOption
import io.netty.channel.WriteBufferWaterMark
import io.netty.channel.nio.NioEventLoopGroup
import io.netty.channel.socket.nio.NioServerSocketChannel
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

class NetworkServer {

    private val bossGroup = NioEventLoopGroup(1)
    private val workerGroup = NioEventLoopGroup()
    private lateinit var serverChannel: Channel

    /** Binds and returns the port in use, which differs from [port] when that is 0. */
    fun start(port: Int): Int {
        val bootstrap = ServerBootstrap()
            .group(bossGroup, workerGroup)
            .channel(NioServerSocketChannel::class.java)
            .childHandler(NetworkChannelInitializer())
            .childOption(ChannelOption.SO_KEEPALIVE, true)
            .childOption(ChannelOption.WRITE_BUFFER_WATER_MARK, WriteBufferWaterMark(LOW_WATER_MARK, HIGH_WATER_MARK))

        try {
            serverChannel = bootstrap.bind(port).sync().channel()
        } catch (e: Exception) {
            shutdown(0)
            throw e
        }
        val bound = (serverChannel.localAddress() as InetSocketAddress).port
        println("Network listening on port $bound")
        return bound
    }

    fun awaitClose() {
        serverChannel.closeFuture().sync()
    }

    fun stopAccepting() {
        serverChannel.close().awaitUninterruptibly()
    }

    /** Closes every connection and stops the event loops, waiting at most [timeoutMillis] for each group. */
    fun shutdown(timeoutMillis: Long) {
        listOf(bossGroup, workerGroup)
            .map { it.shutdownGracefully(0, timeoutMillis, TimeUnit.MILLISECONDS) }
            .forEach { it.awaitUninterruptibly(timeoutMillis) }
    }

    private companion object {
        const val LOW_WATER_MARK = 32 * 1024
        const val HIGH_WATER_MARK = 64 * 1024
    }

}
