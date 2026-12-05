package com.server.engine.game.entity.vms.processes.components.software

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.accounts.RemotePerm
import com.server.engine.game.entity.vms.accounts.requireRemoteAccess
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareRef
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.has
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.replace
import com.server.engine.game.entity.vms.software.component.VisibleComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.entity.vms.software.version
import com.server.engine.game.world.resolveTarget
import com.server.engine.utilities.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class HideSoftwareComponent(
    override var threadCost: Int,
    override var networkCost: Int = 0,
    override var ramCost: Long = 0,
    override var runningTime: Long = 3000,
    private var targetId: String? = null,
    private val hiderRef: SoftwareRef = SoftwareRef(),
    private val targetSoftwareRef: SoftwareRef = SoftwareRef()
) : OnFinishProcessComponent {

    constructor(
        threadCost: Int,
        target: VirtualMachine,
        hiderSoftware: VirtualSoftware,
        softwareToHide: VirtualSoftware
    ) : this(threadCost, targetId = target.id.toString(),
        hiderRef = SoftwareRef.to(hiderSoftware), targetSoftwareRef = SoftwareRef.to(softwareToHide))

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        val target = resolveTarget(targetId, source) ?: return
        if (!requireRemoteAccess(target, source, RemotePerm.SSH, "Hide")) {
            return
        }
        val hiderSoftware = hiderRef.resolveOn(source)
        if (hiderSoftware == null || !source.component<HardDriveComponent>().hasSoftware(hiderSoftware.id) || !hiderSoftware.isRunning()) {
            source.alert("The hider is no longer running.", "Hide")
            return
        }
        val targetHDD = target.component<HardDriveComponent>()
        val softwareToHide = targetSoftwareRef.resolveOn(target)
        if (softwareToHide == null || !source.canSee(softwareToHide)) {
            source.alert("Unable to hide/find software.", "Hide")
            return
        }
        if(softwareToHide.isRunning()) {
            source.alert("${softwareToHide.fullName} is running and cannot be hidden.", "Hide")
            return
        }
        val hiddenBy = if(softwareToHide.has<VisibleComponent>()) softwareToHide.component<VisibleComponent>().hiddenVersion else 0.0
        if(hiderSoftware.version < hiddenBy) {
            source.alert("${softwareToHide.fullName} is already hidden by a newer hider.", "Hide")
            return
        }
        softwareToHide.replace(VisibleComponent(hiderSoftware.version))
        target.systemOutput.emit(SystemSoftwareAlert(target, targetHDD))
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("stats", super.save())
            targetId?.let { put("target", it) }
            hiderRef.write(this, "hiderSoftware")
            targetSoftwareRef.write(this, "softwareToHide")
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        if (json.containsKey("target")) {
            targetId = json.string("target")
        }
        hiderRef.read(json, "hiderSoftware")
        targetSoftwareRef.read(json, "softwareToHide")
    }

    companion object : ComponentFactory<HideSoftwareComponent> {
        override fun create(): HideSoftwareComponent {
            return HideSoftwareComponent(0)
        }
    }
}
