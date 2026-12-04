package com.server.engine.game.world.tick

import kotlinx.coroutines.CancellationException
import java.util.logging.Level
import java.util.logging.Logger

val tickLog: Logger = Logger.getLogger("com.server.engine.game.world.tick")

/** Runs one unit of tick work so that its failure cannot end the loop that drives it. */
inline fun guardTick(subject: () -> String, work: () -> Unit) {
    try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        tickLog.log(Level.SEVERE, "Tick failed for ${subject()}", e)
    }
}
