package com.server.engine.network.channel.packets.decoder

import com.server.engine.network.channel.packets.Packet
import io.netty.buffer.ByteBuf
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.codec.CorruptedFrameException
import io.netty.handler.codec.MessageToMessageDecoder

class PacketDecoder : MessageToMessageDecoder<ByteBuf>() {
    override fun decode(ctx: ChannelHandlerContext, msg: ByteBuf, out: MutableList<Any>) {
        if (msg.readableBytes() < OPCODE_LENGTH) {
            throw CorruptedFrameException("Frame of ${msg.readableBytes()} bytes has no opcode")
        }
        val opcode = msg.readUnsignedShort()
        out.add(Packet(opcode, msg.copy()))
    }

    private companion object {
        const val OPCODE_LENGTH = 2
    }
}
