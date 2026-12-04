package com.server.engine.game.entity.vms.processes.components.software

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.NULL_MACHINE
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.accounts.RemotePerm
import com.server.engine.game.entity.vms.accounts.requireRemoteAccess
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.NULL_SOFTWARE
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.has
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.replace
import com.server.engine.game.entity.vms.software.component.VisibleComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.entity.vms.software.version
import com.server.engine.game.world.GameWorld.Companion.vmachine
import com.server.engine.utilities.jobj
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
    var target: VirtualMachine = NULL_MACHINE,
    var hiderSoftware: VirtualSoftware = NULL_SOFTWARE,
    var softwareToHide: VirtualSoftware = NULL_SOFTWARE
) : OnFinishProcessComponent {

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        if(target === NULL_MACHINE) {
            return
        }
        if(hiderSoftware == NULL_SOFTWARE || softwareToHide == NULL_SOFTWARE) {
            return
        }
        if(!requireRemoteAccess(target, source, RemotePerm.SSH, "Hide")) {
            return
        }
        if(!source.component<HardDriveComponent>().hasSoftware(hiderSoftware.id()) || !hiderSoftware.isRunning()) {
            source.alert("The hider is no longer running.", "Hide")
            return
        }
        val targetHDD = target.component<HardDriveComponent>()
        if(!targetHDD.hasSoftware(softwareToHide.id()) || !source.canSee(softwareToHide)) {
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
            put("target", target.id.toString())
            put("hiderSoftware", hiderSoftware.saveComponents())
            put("softwareToHide", softwareToHide.saveComponents())
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        val target = vmachine(json.string("target"))
        val hiderSoftware = software()
        val softwareToHide = software()
        hiderSoftware.loadComponents(json.jobj("hiderSoftware"))
        softwareToHide.loadComponents(json.jobj("softwareToHide"))
        if (hiderSoftware.name.isNotEmpty()) {
            this.hiderSoftware = hiderSoftware
        }
        if (softwareToHide.name.isNotEmpty()) {
            this.softwareToHide = softwareToHide
        }
        if (target != null) {
            this.target = target
        }
    }

    companion object : ComponentFactory<HideSoftwareComponent> {
        override fun create(): HideSoftwareComponent {
            return HideSoftwareComponent(0)
        }
    }
}