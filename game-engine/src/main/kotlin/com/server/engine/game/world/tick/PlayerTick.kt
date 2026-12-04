package com.server.engine.game.world.tick

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.game.entity.character.player.Player
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class PlayerTick {

    val tick = flow {
        while(true) {
            emit(Unit)
            delay(500)
        }
    }

    fun subscribePlayer(player: Player) : Subscription<Player> {
        val job = tick.onEach {
            guardTick({ "player ${player.name}" }) { player.onTick() }
        }.launchIn(GameDispatcher)
        val subscription = Subscription(player, job)
        player.subscription = subscription
        return subscription
    }

}