package com.server.engine.application

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.game.*
import com.server.engine.game.world.GameWorld
import com.server.engine.game.world.OnlinePlayers
import com.server.engine.game.world.tick.VirtualMachineTick
import com.server.engine.game.world.tick.events.WorldTickSubscription
import com.server.engine.game.world.tick.guardTick
import com.server.engine.network.NetworkServer
import com.server.engine.packets.login.LoginAuthenticator
import com.server.engine.packets.outgoingPacketModule
import com.server.engine.utilities.get
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.startKoin

/** The whole server, from startup to shutdown. There is one per process. */
class GameServer {

    private val network = NetworkServer()
    private var isShutDown = false

    /** Loads the world, starts the ticks and listens. Returns the bound port. */
    fun start(port: Int): Int {
        startKoin {
            modules(
                outgoingPacketModule,
                etcModule,
                softCompsModule,
                vmCompsModule,
                processCompsModule
            )
        }
        // Created now so that a missing password is reported at startup, not at the first login.
        get<LoginAuthenticator>()

        val world = get<GameWorld>()
        val worldTick = get<WorldTickSubscription>()
        val machineTick: VirtualMachineTick = get()

        // World setup touches game state, so it runs on the game thread too; a failure aborts startup.
        runBlocking {
            GameDispatcher.async {
                world.start()
                machineTick.subscribe(worldTick)
            }.await()
        }

        // The world is written regularly, on the game thread, so a crash loses at most one interval.
        GameDispatcher.launch {
            while (true) {
                delay(WORLD_SAVE_INTERVAL_MILLIS)
                saveWorld("periodic")
            }
        }

        return network.start(port)
    }

    fun awaitClose() = network.awaitClose()

    /** Stops accepting, logs everyone out, saves and stops every thread. Blocks until done or timed out. */
    @Synchronized
    fun shutdown() {
        if (isShutDown) return
        isShutDown = true
        network.stopAccepting()
        // The game thread is a daemon: the caller has to wait for this work, or the JVM may exit without it.
        val finished = runBlocking {
            val work = GameDispatcher.async {
                get<OnlinePlayers>().shutdown()
                saveWorldOnShutdown()
            }
            withTimeoutOrNull(GAME_TIMEOUT_MILLIS) { work.await() } != null
        }
        // Printed: the logging system tears itself down in a shutdown hook of its own, alongside ours.
        if (!finished) System.err.println("The game thread did not finish within $GAME_TIMEOUT_MILLIS ms")
        network.shutdown(STOP_TIMEOUT_MILLIS)
        if (!GameDispatcher.shutdown(STOP_TIMEOUT_MILLIS)) System.err.println("The game thread did not stop")
        println("Server stopped.")
    }

    /** Runs on the game thread once nobody is online. */
    private fun saveWorldOnShutdown() {
        saveWorld("shutdown")
    }

    private fun saveWorld(reason: String) {
        guardTick({ "saving the world ($reason)" }) { get<GameWorld>().saveWorld() }
    }

    private companion object {
        const val GAME_TIMEOUT_MILLIS = 10_000L
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** How often the world is written while the server runs. */
        const val WORLD_SAVE_INTERVAL_MILLIS = 60_000L
    }

}
