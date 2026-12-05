package com.server.engine.game.entity.vms.components.vevents

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VMComponent
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.connectedMachine
import com.server.engine.game.entity.vms.events.impl.SystemLogAlert
import com.server.engine.game.entity.vms.runningVersion
import com.server.engine.game.world.GameWorld
import kotlinx.serialization.json.*

class SystemLogsComponent : VMComponent {

    /** Iterates oldest first. */
    val systemLogs = mutableMapOf<Int, SystemLog>()
    private var isDirty: Boolean = false

    fun addLog(log: SystemLog) {
        if(log.logId == -1) {
            setLog(takeLogId(), log)
        } else {
            setLog(log.logId, log)
        }
        isDirty = true
    }

    fun setLog(id: Int, log: SystemLog) {
        log.logId = id
        systemLogs[id] = log
        isDirty = true
    }

    fun clear() {
        systemLogs.clear()
        isDirty = true
    }

    fun remove(id: Int) {
        systemLogs.remove(id)
        isDirty = true
    }

    fun findByUuid(uuid: String): SystemLog? {
        return systemLogs.values.firstOrNull { it.uuid == uuid }
    }

    /** Removes the log at [id] only while [visible] still accepts it: invisible logs are not there. */
    fun removeIf(id: Int, visible: (SystemLog) -> Boolean) {
        val log = systemLogs[id]
        if (log != null && visible(log)) remove(id)
    }

    /** Drops every log [visible] accepts; what the actor cannot see is left alone. */
    fun removeVisible(visible: (SystemLog) -> Boolean) {
        val doomed = systemLogs.values.filter(visible).map { it.logId }
        doomed.forEach { systemLogs.remove(it) }
        if (doomed.isNotEmpty()) isDirty = true
    }

    fun hideLog(logId: Int, version: Double) {
        val log = systemLogs[logId]
        if(log != null) {
            log.hide(version)
            isDirty = true
        }
    }

    /** A free id; when every id is taken, the oldest log makes room. */
    private fun takeLogId() : Int {
        return (1..MAX_LOGS).firstOrNull { !systemLogs.containsKey(it) }
            ?: systemLogs.keys.first().also { systemLogs.remove(it) }
    }

    operator fun contains(id: Int) = systemLogs.containsKey(id)

    fun markDirty() {
        isDirty = true
    }

    private var servedResyncs = 0
    private var reportedViewer: Double = 0.0

    override suspend fun onTick(source: VirtualMachine) {
        // A log viewer starting or stopping changes what this machine sees, here and where it is connected.
        val viewer = source.runningVersion("dlog")
        if(viewer != reportedViewer) {
            reportedViewer = viewer
            markDirty()
            val connected = source.connectedMachine
            if(connected != null && connected.has<SystemLogsComponent>()) {
                connected.component<SystemLogsComponent>().markDirty()
            }
        }
        // The list is only sent on change, so someone who just started watching asks for it.
        val isResync = source.resyncRequests != servedResyncs
        servedResyncs = source.resyncRequests
        if(isDirty || isResync) {
            isDirty = false
            source.systemOutput.emit(SystemLogAlert(source, this))
        }
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            putJsonArray("events") {
                for (log in systemLogs.values) {
                    add(log.save())
                }
            }
        }
    }

    override fun load(json: JsonObject) {
        if(json.containsKey("events")) {
            val events = json["events"]!!.jsonArray
            for (event in events) {
                val e = SystemLog.create()
                e.load(event.jsonObject)
                addLog(e)
            }
        }
    }

    companion object : ComponentFactory<SystemLogsComponent> {
        const val MAX_LOGS = 255

        override fun create(): SystemLogsComponent {
            return SystemLogsComponent()
        }
    }
}
