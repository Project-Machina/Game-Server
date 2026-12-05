package com.server.engine.game.entity.vms.software

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.NULL_SOFTWARE
import com.server.engine.utilities.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

/**
 * A saved reference to one copy of a software: only its stable id is stored, and the software itself
 * is resolved on the HDD of the machine that hosts it. A reference that no longer resolves is
 * treated exactly like the software having been deleted while the process waited.
 */
class SoftwareRef {

    var id: String? = null
        private set

    val isNull: Boolean get() = id == null

    fun write(builder: JsonObjectBuilder, key: String) {
        id?.let { builder.put(key, it) }
    }

    fun read(json: JsonObject, key: String) {
        if (json.containsKey(key)) id = json.string(key)
    }

    /**
     * The referenced software on [machine], or null when it is no longer there. Each holder names
     * the machine that hosts its software (its own table, the source, or the target), matching the
     * host it checked before references existed; a reference that no longer resolves is exactly what
     * a deleted software looks like to a waiting process.
     */
    fun resolveOn(machine: VirtualMachine): VirtualSoftware? {
        val id = id ?: return null
        if (!machine.has<HardDriveComponent>()) return null
        return machine.component<HardDriveComponent>().getSoftwareOrNull(id)
    }

    companion object {
        fun to(software: VirtualSoftware): SoftwareRef {
            return SoftwareRef().also { if (software !== NULL_SOFTWARE) it.id = software.id }
        }
    }
}
