package com.server.engine.network.channel.packets

/** The encoder of every outgoing message, looked up by the message's class. Filled once, at startup. */
class PacketEncoders {

    private class Entry(val encode: (Any) -> Packet, val droppable: (Any) -> Boolean)

    private val entries = mutableMapOf<Class<*>, Entry>()

    /** [droppable] marks messages that may be skipped while a client is not keeping up. */
    @Suppress("UNCHECKED_CAST")
    fun <M : Any> register(type: Class<M>, encoder: PacketEncoder<M>, droppable: (M) -> Boolean) {
        entries[type] = Entry({ encoder.encode(it as M) }, { droppable(it as M) })
    }

    inline fun <reified M : Any> register(encoder: PacketEncoder<M>, noinline droppable: (M) -> Boolean = { false }) {
        register(M::class.java, encoder, droppable)
    }

    fun encode(message: Any): Packet = entry(message).encode(message)

    fun isDroppable(message: Any): Boolean = entry(message).droppable(message)

    private fun entry(message: Any): Entry =
        entries[message.javaClass] ?: error("No encoder is registered for ${message.javaClass.name}")

}
