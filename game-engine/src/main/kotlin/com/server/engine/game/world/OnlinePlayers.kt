package com.server.engine.game.world

import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.world.tick.guardTick

/** The one list of players who are online, keyed by account name regardless of case. Game thread only. */
class OnlinePlayers {

    private val players = mutableMapOf<String, Player>()

    var isOpen = true
        private set

    val size: Int get() = players.size

    fun isOnline(name: String): Boolean = players.containsKey(key(name))

    fun add(player: Player) {
        check(isOpen && !isOnline(player.name)) { "Player ${player.name} cannot come online" }
        players[key(player.name)] = player
    }

    fun remove(player: Player) {
        players.remove(key(player.name), player)
    }

    /** Admits nobody from now on and logs everyone out. */
    fun shutdown() {
        isOpen = false
        players.values.toList().forEach { player ->
            guardTick({ "logout of player ${player.name}" }) { player.logout() }
        }
    }

    private fun key(name: String) = name.lowercase()

}
