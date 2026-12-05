package com.server.engine.game.entity.vms.processes.components.software

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.processes.ProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareRef
import com.server.engine.game.entity.vms.software.VirtualSoftware
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

class SoftwareLinkComponent(
    val reference: SoftwareRef = SoftwareRef(),
    override var threadCost: Int = 0,
    override var networkCost: Int = 0,
    override var ramCost: Long = 0,
    override var runningTime: Long = 0
) : ProcessComponent {

    constructor(software: VirtualSoftware) : this(SoftwareRef.to(software))

    /** The running software on the machine whose process table holds this process, or null once it is gone. */
    fun softwareOn(machine: com.server.engine.game.entity.vms.VirtualMachine): VirtualSoftware? =
        reference.resolveOn(machine)

    override fun save(): JsonObject {
        return buildJsonObject {
            put("stats", super.save())
            reference.write(this, "software")
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        reference.read(json, "software")
    }

    companion object : ComponentFactory<SoftwareLinkComponent> {
        override fun create(): SoftwareLinkComponent {
            return SoftwareLinkComponent()
        }
    }

}