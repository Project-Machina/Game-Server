package com.server.engine.dispatchers

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.coroutines.CoroutineContext

/**
 * The single thread that owns all game state: ticks, commands, packet handlers and logins run here.
 * A failing coroutine is logged and does not cancel its siblings.
 */
object GameDispatcher : CoroutineScope {

    const val THREAD_NAME = "machina-game"

    private val log = Logger.getLogger(GameDispatcher::class.java.name)

    // Daemon: the network threads keep the server alive, so a failed bind must not leave the JVM ticking.
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, THREAD_NAME).apply { isDaemon = true }
    }

    override val coroutineContext: CoroutineContext = SupervisorJob() +
            executor.asCoroutineDispatcher() +
            CoroutineExceptionHandler { _, error -> log.log(Level.SEVERE, "Uncaught error on $THREAD_NAME", error) }

    /** Cancels all game work and stops the thread, for good. False if it was still busy after the wait. */
    fun shutdown(timeoutMillis: Long): Boolean {
        coroutineContext.cancel()
        executor.shutdown()
        return executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)
    }

}
