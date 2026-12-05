package com.server.engine.game.components

import kotlinx.serialization.json.JsonObject

interface Component {

    /** Runtime-only state (connections, command tables) is never saved; anything persisted must have a registered factory. */
    val persistent: Boolean get() = true

    fun save() : JsonObject {
        return BLANK_JSON_OBJECT
    }

    fun load(json: JsonObject) {}

    companion object {
        val BLANK_JSON_OBJECT = JsonObject(emptyMap())
    }
}