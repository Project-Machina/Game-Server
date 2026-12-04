package com.server.engine.application

import kotlin.concurrent.thread

object Application {

    private const val DEFAULT_PORT = 43595

    @JvmStatic
    fun main(args: Array<String>) {
        val server = GameServer()
        server.start(args.firstOrNull()?.toInt() ?: DEFAULT_PORT)
        Runtime.getRuntime().addShutdownHook(thread(start = false, name = "machina-shutdown") { server.shutdown() })
        server.awaitClose()
    }

}
