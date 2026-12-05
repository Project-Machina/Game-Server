package com.server.engine.game.entity.vms.processes.components.software

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.accounts.RemotePerm
import com.server.engine.game.entity.vms.accounts.requireRemoteAccess
import com.server.engine.game.entity.vms.addSoftware
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.events.impl.SystemAlert
import com.server.engine.game.entity.vms.hasSpaceFor
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.components.NetworkTransferComponent
import com.server.engine.game.entity.vms.software.SoftwareRef
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.vlog
import com.server.engine.game.world.GameWorld.Companion.vmachine
import com.server.engine.utilities.string
import kotlinx.serialization.json.*

class DownloadSoftwareComponent(
    override var networkCost: Int,
    override var runningTime: Long,
    private val softwareRef: SoftwareRef = SoftwareRef(),
    private var targetId: String? = null,
) : NetworkTransferComponent {

    constructor(networkCost: Int, runningTime: Long, software: VirtualSoftware, target: VirtualMachine)
            : this(networkCost, runningTime, SoftwareRef.to(software), target.id.toString())

    private fun target(): VirtualMachine? = targetId?.let { vmachine(it) }

    override val transferTarget: VirtualMachine
        get() = target() ?: VirtualMachine.NULL_MACHINE
    override fun transferSizeOn(host: VirtualMachine): Long =
        target()?.let { softwareRef.resolveOn(it)?.size } ?: 0L
    override var ramCost: Long = 0
    override var threadCost: Int = 0

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        val target = target() ?: return
        if (softwareRef.isNull) {
            return
        }
        if(!target.has<HardDriveComponent>() || !source.has<HardDriveComponent>()) {
            return
        }
        val sourceHDD = source.component<HardDriveComponent>()
        if (!requireRemoteAccess(target, source, RemotePerm.FTP, "Download")) {
            return
        }
        val software = softwareRef.resolveOn(target)
        if (software == null || !source.canSee(software)) {
            source.alert("Software does not exist", "Download")
            return
        }
        //Consider allowing override for feature of viruses
        if(sourceHDD.hasSoftware(software.id)) {
            return
        }
        if(!source.hasSpaceFor(software)) {
            source.systemOutput.emit(
                SystemAlert(
                    "Not enough hard drive space",
                    source,
                    "Download"
                )
            )
            return
        }
        if(!source.addSoftware(software.copy())) {
            source.systemOutput.emit(SystemAlert(
                "Not enough hard drive space",
                source,
                "Download"
            ))
            return
        }
        source.vlog("localhost", "Downloaded ${software.fullName} from ${target.address}")
        target.vlog(source.address, "Downloaded ${software.fullName}")
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("stats", super.save())
            targetId?.let { put("target", it) }
            softwareRef.write(this, "software")
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        if (json.containsKey("target")) {
            targetId = json.string("target")
        }
        softwareRef.read(json, "software")
    }

    companion object : ComponentFactory<DownloadSoftwareComponent> {
        override fun create(): DownloadSoftwareComponent {
            return DownloadSoftwareComponent(0, 0)
        }
    }
}
