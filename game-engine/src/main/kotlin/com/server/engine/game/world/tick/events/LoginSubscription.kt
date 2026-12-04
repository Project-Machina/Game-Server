package com.server.engine.game.world.tick.events

import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.world.GameWorld
import com.server.engine.game.world.tick.PlayerTick
import com.server.engine.game.world.tick.VirtualMachineTick
import com.server.engine.game.world.tick.TickSubscription
import com.server.engine.game.world.tick.guardTick
import com.server.engine.utilities.inject

class LoginSubscription : TickSubscription {

    val world: GameWorld by inject()
    val tick: PlayerTick by inject()

    val loginQueue = ArrayDeque<Player>()
    val logoutQueue = ArrayDeque<Player>()

    override suspend fun onTick() {

        // A player is dequeued before the work, so one that fails is not retried on every tick.
        repeat(minOf(PER_TICK, loginQueue.size)) {
            val player = loginQueue.removeFirst()
            guardTick({ "login of player ${player.name}" }) { login(player) }
        }

        repeat(minOf(PER_TICK, logoutQueue.size)) {
            val player = logoutQueue.removeFirst()
            guardTick({ "logout of player ${player.name}" }) { player.logout() }
        }

    }

    private suspend fun login(player: Player) {
        val sub = tick.subscribePlayer(player)
        var loggedIn = false
        try {
            if (sub.isActive) {
                player.onLogin()
            }
            loggedIn = true
        } finally {
            // A half-initialised player must not stay on the tick.
            if (!loggedIn) sub.cancel()
        }
    }

    private companion object {
        const val PER_TICK = 40
    }
}
