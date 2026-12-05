package com.server.engine.game.entity.vms.processes.components.logs

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.accounts.RemotePerm
import com.server.engine.game.entity.vms.accounts.requireRemoteAccess
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareRef
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.entity.vms.software.version
import com.server.engine.game.world.resolveTarget
import com.server.engine.utilities.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class HideLogComponent(
    override var threadCost: Int = 0,
    override var networkCost: Int = 0,
    override var ramCost: Long = 0,
    override var runningTime: Long = 0,
    private val hiderRef: SoftwareRef = SoftwareRef(),
    /** The log's stable identity: a slot number can be reused by a new log before this finishes. */
    private var logUuid: String? = null,
    private var targetId: String? = null
) : OnFinishProcessComponent {

    constructor(
        threadCost: Int,
        hiderSoft: VirtualSoftware,
        logUuid: String,
        target: VirtualMachine
    ) : this(threadCost = threadCost, hiderRef = SoftwareRef.to(hiderSoft),
        logUuid = logUuid, targetId = target.id.toString())

    override suspend fun onTick(source: VirtualMachine, process: VirtualProcess) {
        val target = resolveTarget(targetId, source) ?: return
        val logUuid = logUuid ?: return
        if (!requireRemoteAccess(target, source, RemotePerm.SSH, "Hide Log"))
            return
        val hiderSoft = hiderRef.resolveOn(source)
        if (hiderSoft == null || !source.component<HardDriveComponent>().hasSoftware(hiderSoft.id) || !hiderSoft.isRunning()) {
            source.alert("The hider is no longer running.", "Hide Log")
            return
        }
        val targetLogs = if(target.has<SystemLogsComponent>()) target.component<SystemLogsComponent>() else null
        // Only the log this process was started on: never one that reused its id or slot since.
        val log = targetLogs?.findByUuid(logUuid)
        if(targetLogs == null || log == null || !source.canSee(log)) {
            source.alert("Log not found.", "Hide Log")
            return
        }
        if(hiderSoft.version < log.hiddenVersion) {
            source.alert("Log ${log.logId} is already hidden by a newer hider.", "Hide Log")
            return
        }
        targetLogs.hideLog(log.logId, hiderSoft.version)
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("stats", super.save())
            hiderRef.write(this, "hiderSoft")
            logUuid?.let { put("logUuid", it) }
            targetId?.let { put("target", it) }
        }
    }

    override fun load(json: JsonObject) {
        super.load(json["stats"]!!.jsonObject)
        hiderRef.read(json, "hiderSoft")
        if (json.containsKey("logUuid")) {
            logUuid = json.string("logUuid")
        }
        if (json.containsKey("target")) {
            targetId = json.string("target")
        }
    }

    companion object : ComponentFactory<HideLogComponent> {
        override fun create(): HideLogComponent {
            return HideLogComponent()
        }
    }
}
