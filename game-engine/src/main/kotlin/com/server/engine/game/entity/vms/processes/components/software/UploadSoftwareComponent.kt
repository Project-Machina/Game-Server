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

class UploadSoftwareComponent(
    private val softwareRef: SoftwareRef = SoftwareRef(),
    private var targetId: String? = null,
) : NetworkTransferComponent {

    constructor(software: VirtualSoftware, target: VirtualMachine) : this(SoftwareRef.to(software), target.id.toString())

    private fun target(): VirtualMachine? = targetId?.let { vmachine(it) }

    override val transferTarget: VirtualMachine
        get() = target() ?: VirtualMachine.NULL_MACHINE

    /** The upload moves a copy off the machine running the process. */
    override fun transferSizeOn(host: VirtualMachine): Long = softwareRef.resolveOn(host)?.size ?: 0L
    override var networkCost: Int = 0
    override var ramCost: Long = 0
    override var runningTime: Long = 3000L
    override var threadCost: Int = 0

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        val target = target() ?: return
        if (softwareRef.isNull) {
            return
        }
        if (!target.has<HardDriveComponent>() || !source.has<HardDriveComponent>()) {
            return
        }
        val targetHDD = target.component<HardDriveComponent>()
        if (!requireRemoteAccess(target, source, RemotePerm.FTP, "Upload")) {
            return
        }
        val software = softwareRef.resolveOn(source)
        if (software == null || !source.canSee(software)) {
            source.alert("Software does not exist", "Upload")
            return
        }
        // An identical copy the actor cannot see is not there as far as the upload goes; only a
        // visible copy makes this the no-op it was before.
        val existing = targetHDD.findWithContent(software.contentId())
        if (existing != null && source.canSee(existing)) {
            return
        }
        if (!target.hasSpaceFor(software)) {
            source.systemOutput.emit(
                SystemAlert(
                    "Not enough hard drive space",
                    source,
                    "Upload"
                )
            )
            return
        }
        if (!target.addSoftware(software.copy())) {
            source.systemOutput.emit(
                SystemAlert(
                    "Not enough hard drive space",
                    source,
                    "Upload"
                )
            )
            return
        }
        source.vlog("localhost", "Uploaded ${software.fullName} to ${target.address}")
        target.vlog(source.address, "Uploaded ${software.fullName}")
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

    companion object : ComponentFactory<UploadSoftwareComponent> {
        override fun create(): UploadSoftwareComponent {
            return UploadSoftwareComponent()
        }
    }
}
