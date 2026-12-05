package com.server.engine.game.entity.vms.components.hdd

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VMComponent
import kotlinx.serialization.json.*

class StorageRackComponent(
    var name: String = "",
    var maxCapacity: Long = 10000
) : VMComponent {

    /**
     * Free space is never stored: it is this capacity minus what the machine's disk holds, so it is
     * decremented and incremented with the software itself and always agrees after a load.
     */

    override fun save(): JsonObject {
        return buildJsonObject {
            put("name", name)
            put("maxCapacity", maxCapacity)
        }
    }

    override fun load(json: JsonObject) {
        if(json.containsKey("name")) {
            name = json["name"]!!.jsonPrimitive.content
        }
        if(json.containsKey("maxCapacity")) {
            maxCapacity = json["maxCapacity"]!!.jsonPrimitive.long
        }
    }

    companion object : ComponentFactory<StorageRackComponent> {
        override fun create(): StorageRackComponent {
            return StorageRackComponent()
        }
    }
}