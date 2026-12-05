package com.server.engine.game.entity.vms.processes.components.software

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.NULL_MACHINE
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.accounts.RemotePerm
import com.server.engine.game.entity.vms.accounts.requireRemoteAccess
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.connection.ConnectionComponent
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.events.impl.SystemAlert
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.entity.vms.fireSoftwareChange
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.VirtualProcess.Companion.singleton
import com.server.engine.game.entity.vms.processes.VirtualProcess.Companion.with
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.processes.components.ResourceComponent
import com.server.engine.game.entity.vms.processes.components.ResourceUsageComponent
import com.server.engine.game.entity.vms.software.SoftwareRef
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.NULL_SOFTWARE
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.replace
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.world.resolveTarget
import com.server.engine.utilities.string
import kotlinx.serialization.json.*

class InstallSoftwareComponent(
    override var threadCost: Int = 1,
    override var networkCost: Int = 0,
    override var ramCost: Long = 0,
    override var runningTime: Long = 3000,
    private val softwareRef: SoftwareRef = SoftwareRef(),
    private var encrypted: Boolean = false,
    private var targetId: String? = null,
) : OnFinishProcessComponent {

    constructor(
        threadCost: Int,
        software: VirtualSoftware,
        remSoftware: VirtualSoftware = NULL_SOFTWARE,
        target: VirtualMachine = NULL_MACHINE,
    ) : this(threadCost = threadCost, softwareRef = SoftwareRef.to(software),
            encrypted = remSoftware !== NULL_SOFTWARE, targetId = target.id.toString())

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        val target = resolveTarget(targetId, source) ?: return
        if (!requireRemoteAccess(target, source, RemotePerm.SSH, "Software Install")) {
            return
        }

        val hdd: HardDriveComponent = target.component()
        val software = softwareRef.resolveOn(target)
        if (software == null || !source.canSee(software)) {
            source.alert("Software does not exist", "Software Install")
            return
        }
        if (software.isRunning()) {
            source.alert("${software.fullName} is already running.", "Software Install")
            return
        }
        val pcm: VirtualProcessComponent = target.component()
        val mb: MotherboardComponent = target.component()

        val pc = if (encrypted) {
            VirtualProcess("${software.fullName} (Encrypted)", isIndeterminate = true)
        } else VirtualProcess(software.fullName, isIndeterminate = true)

        var ramCost = (software.size * 0.01).toLong()
        if (ramCost <= 0) {
            ramCost = 1
        }
        pc.singleton<ResourceComponent>(ResourceUsageComponent(ramCost = ramCost))
        pc.with(SoftwareLinkComponent(software))
        val requiredRAM = pc.ramCost + pcm.ramUsage
        if (requiredRAM >= mb.availableRam) {
            source.systemOutput.emit(SystemAlert("Not enough RAM available.", source))
            return
        }
        val runningPid = pcm.addProcess(pc)
        if (runningPid == null) {
            source.alert("Process limit reached.", "Software Install")
            return
        }
        software.replace(ProcessOwnerComponent()) {
            pid = runningPid
        }
        target.systemOutput.emit(SystemSoftwareAlert(target, hdd))

        if(target.has<ConnectionComponent>()) {
            val vm = target.component<ConnectionComponent>().remoteVM
            vm?.fireSoftwareChange()
        }
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("stats", super.save())
            targetId?.let { put("target", it) }
            softwareRef.write(this, "software")
            if (encrypted) {
                put("encrypted", true)
            }
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        if (json.containsKey("target")) {
            targetId = json.string("target")
        }
        softwareRef.read(json, "software")
        encrypted = json["encrypted"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
    }

    companion object : ComponentFactory<InstallSoftwareComponent> {
        override fun create(): InstallSoftwareComponent {
            return InstallSoftwareComponent()
        }
    }
}
