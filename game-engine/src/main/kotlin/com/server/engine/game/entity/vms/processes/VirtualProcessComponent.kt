package com.server.engine.game.entity.vms.processes

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VMComponent
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.components.connection.ConnectionComponent
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.events.impl.SystemProcessAlert
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.entity.vms.processes.VirtualProcess.Companion.component
import com.server.engine.game.entity.vms.processes.VirtualProcess.Companion.has
import com.server.engine.game.entity.vms.processes.components.NetworkTransferComponent
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.processes.components.software.SoftwareLinkComponent
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.has
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.world.tick.VirtualMachineTick
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap

class VirtualProcessComponent : VMComponent {

    enum class RemovalReason { KILLED, COMPLETED, IMMEDIATE }

    private val _activeProcesses = ConcurrentHashMap<Int, VirtualProcess>()
    val activeProcesses: Map<Int, VirtualProcess> = _activeProcesses
    val threadUsage: Int get() = activeProcesses.values.sumOf { it.threadCost }
    val ramUsage: Long get() = activeProcesses.values.sumOf { it.ramCost }
    val networkUsage: Int get() = activeProcesses.values.count { it.usesNetwork && !it.isPaused && !it.isComplete }

    private var servedResyncs = 0

    /**
     * Milliseconds needed to move [size] megabytes over a [networkSpeed] megabit/s link that is shared
     * between the running network processes.
     */
    fun calculateNetworkTime(size: Long, networkSpeed: Int, defaultTime: Long = 3000L) : Long {
        val sharing = networkUsage.coerceAtLeast(1)
        val millis = size * MEGABITS_PER_MEGABYTE * MILLIS_PER_SECOND * sharing / networkSpeed.coerceAtLeast(1)
        return millis.coerceAtLeast(defaultTime)
    }

    /**
     * [usage] is the thread usage of the other processes; it must not include [cost].
     */
    fun calculateRunningTime(defaultRunTime: Long = 3000L, cost: Int, available: Int, usage: Int): Long {
        val offset: Double = (available.toDouble() / (usage + cost))
        val extendedRunningTime = if (offset < 1) {
            (defaultRunTime / offset)
        } else defaultRunTime
        return extendedRunningTime.toLong()
    }

    /**
     * @return the pid given to [process], or null if the process table is full.
     */
    fun addProcess(process: VirtualProcess): Int? {
        val pid = (1..MAX_PROCESSES).firstOrNull { !_activeProcesses.containsKey(it) } ?: return null
        process.pid = pid
        _activeProcesses[pid] = process
        return pid
    }

    /**
     * The only way a process leaves the table.
     */
    suspend fun removeProcess(source: VirtualMachine, pid: Int, reason: RemovalReason): Boolean {
        val pc = _activeProcesses.remove(pid) ?: return false
        when (reason) {
            RemovalReason.KILLED -> pc.isKilled = true
            RemovalReason.COMPLETED -> pc.shouldComplete = true
            RemovalReason.IMMEDIATE -> {}
        }
        if (pc.has<SoftwareLinkComponent>()) {
            // The link resolves on the machine whose table held the process; the software may be gone.
            val software = pc.component<SoftwareLinkComponent>().softwareOn(source)
            if (software != null && software.has<ProcessOwnerComponent>() && software.component<ProcessOwnerComponent>().pid == pid) {
                software.component<ProcessOwnerComponent>().pid = -1
                source.systemOutput.emit(SystemSoftwareAlert(source))
            }
        }
        source.systemOutput.emit(SystemProcessAlert(source, pc))
        return true
    }

    override suspend fun onTick(source: VirtualMachine) {
        // Updates are only sent on change, so someone who just started watching asks for the whole table.
        val isResync = source.resyncRequests != servedResyncs
        servedResyncs = source.resyncRequests

        for (pc in _activeProcesses.values.toList()) {
            if (_activeProcesses[pc.pid] !== pc) continue

            if (pc.immediate) {
                removeProcess(source, pc.pid, RemovalReason.IMMEDIATE)
                tickComponents(source, pc)
                finish(source, pc)
                continue
            }

            if (!pc.isPaused && !pc.isComplete) {
                if (!pc.isIndeterminate && !advance(source, pc)) continue
                tickComponents(source, pc)
            }

            if (pc.isComplete && pc.shouldComplete) {
                // Removed first so that a failing finisher is not run again on every tick.
                removeProcess(source, pc.pid, RemovalReason.COMPLETED)
                finish(source, pc)
            } else {
                val isDue = pc.reportDue(VirtualMachineTick.VM_TICK_MILLIS)
                if (isDue || isResync) {
                    pc.markReported()
                    source.systemOutput.emit(SystemProcessAlert(source, pc))
                }
            }
        }
    }

    /**
     * @return false if the process had to be removed.
     */
    private suspend fun advance(source: VirtualMachine, pc: VirtualProcess): Boolean {
        val mb = source.component<MotherboardComponent>()
        if (pc.usesNetwork) {
            val transfer = pc.components.values.filterIsInstance<NetworkTransferComponent>().firstOrNull()
            if (transfer == null || !isReachable(source, transfer.transferTarget)) {
                source.alert("Connection lost... please reestablish", pc.name)
                removeProcess(source, pc.pid, RemovalReason.KILLED)
                return false
            }
            val targetMb = transfer.transferTarget.component<MotherboardComponent>()
            val speed = (mb.availableNetwork + targetMb.availableNetwork) / 2
            if (speed <= 0) return true
            pc.preferredRunningTime = calculateNetworkTime(transfer.transferSizeOn(source), speed)
        } else {
            if (mb.availableThreads <= 0) return true
            pc.preferredRunningTime = calculateRunningTime(
                pc.minimalRunningTime,
                pc.threadCost,
                mb.availableThreads,
                threadUsage - pc.threadCost
            )
        }
        pc.elapsedTime += VirtualMachineTick.VM_TICK_MILLIS
        return true
    }

    private fun isReachable(source: VirtualMachine, target: VirtualMachine): Boolean {
        if (target === VirtualMachine.NULL_MACHINE || !target.has<MotherboardComponent>()) return false
        return target === source || source.component<ConnectionComponent>().isConnectedTo(target.address)
    }

    private suspend fun tickComponents(source: VirtualMachine, pc: VirtualProcess) {
        pc.components.values.filter { it !is OnFinishProcessComponent }.forEach { it.onTick(source, pc) }
    }

    private suspend fun finish(source: VirtualMachine, pc: VirtualProcess) {
        if (pc.has<OnFinishProcessComponent>()) {
            pc.component<OnFinishProcessComponent>().onTick(source, pc)
        }
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("processes", buildJsonArray {
                activeProcesses.values.forEach {
                    add(it.saveComponents())
                }
            })
        }
    }

    override fun load(json: JsonObject) {
        if (json.containsKey("processes")) {
            val processArray = json["processes"]!!.jsonArray
            processArray.forEach {
                val pc = VirtualProcess("")
                pc.loadComponents(it.jsonObject)
                // A restored process keeps its pid, so its software's ProcessOwner link still matches.
                if (pc.pid in 1..MAX_PROCESSES) _activeProcesses[pc.pid] = pc
            }
        }
    }
    companion object : ComponentFactory<VirtualProcessComponent> {
        const val MAX_PROCESSES = 256
        private const val MEGABITS_PER_MEGABYTE = 8L
        private const val MILLIS_PER_SECOND = 1000L

        override fun create(): VirtualProcessComponent {
            return VirtualProcessComponent()
        }
    }
}