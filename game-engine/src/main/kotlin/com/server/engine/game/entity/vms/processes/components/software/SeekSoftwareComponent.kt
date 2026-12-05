package com.server.engine.game.entity.vms.processes.components.software

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.accounts.RemotePerm
import com.server.engine.game.entity.vms.accounts.requireRemoteAccess
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareRef
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.replace
import com.server.engine.game.entity.vms.software.canSeek
import com.server.engine.game.entity.vms.software.component.VisibleComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.entity.vms.software.version
import com.server.engine.game.world.resolveTarget
import com.server.engine.utilities.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class SeekSoftwareComponent(
    override var threadCost: Int,
    private var targetId: String? = null,
    private val seekerRef: SoftwareRef = SoftwareRef(),
    private val targetSoftwareRef: SoftwareRef = SoftwareRef()
) : OnFinishProcessComponent {

    constructor(
        threadCost: Int,
        target: VirtualMachine,
        seekerSoftware: VirtualSoftware,
        softwareToSeek: VirtualSoftware
    ) : this(threadCost, targetId = target.id.toString(),
        seekerRef = SoftwareRef.to(seekerSoftware), targetSoftwareRef = SoftwareRef.to(softwareToSeek))

    override var networkCost: Int = 0
    override var ramCost: Long = 0
    override var runningTime: Long = 3000

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        val target = resolveTarget(targetId, source) ?: return
        if (!requireRemoteAccess(target, source, RemotePerm.SSH, "Software Seek")) {
            return
        }
        val seekerSoftware = seekerRef.resolveOn(source)
        if (seekerSoftware == null || !source.component<HardDriveComponent>().hasSoftware(seekerSoftware.id) || !seekerSoftware.isRunning()) {
            source.alert("The seeker is no longer running.", "Software Seek")
            return
        }
        val targetHDD = target.component<HardDriveComponent>()
        val softwareToSeek = targetSoftwareRef.resolveOn(target)
        if (softwareToSeek == null || !softwareToSeek.canSeek(seekerSoftware.version)) {
            source.alert("Unable to seek/find software.", "Software Seek")
            return
        }
        if (softwareToSeek.isRunning()) {
            source.alert("${softwareToSeek.fullName} is running and cannot be revealed.", "Software Seek")
            return
        }
        softwareToSeek.replace(VisibleComponent())
        target.systemOutput.emit(SystemSoftwareAlert(target, targetHDD))
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("stats", super.save())
            targetId?.let { put("target", it) }
            seekerRef.write(this, "seekerSoftware")
            targetSoftwareRef.write(this, "softwareToSeek")
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        if (json.containsKey("target")) {
            targetId = json.string("target")
        }
        seekerRef.read(json, "seekerSoftware")
        targetSoftwareRef.read(json, "softwareToSeek")
    }

    companion object : ComponentFactory<SeekSoftwareComponent> {
        override fun create(): SeekSoftwareComponent {
            return SeekSoftwareComponent(0)
        }
    }
}
