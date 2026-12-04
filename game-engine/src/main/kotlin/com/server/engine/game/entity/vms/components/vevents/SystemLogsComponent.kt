package com.server.engine.game.entity.vms.components.vevents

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

    private var observers = 0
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
        // The list is only sent on change, so someone who just started watching needs it too.
        val subscribers = source.systemOutput.subscriptionCount.value
        val hasNewObserver = subscribers > observers
        observers = subscribers
        if(isDirty || hasNewObserver) {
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

    private companion object {
        const val MAX_LOGS = 255
    }
}
