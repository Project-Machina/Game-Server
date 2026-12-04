package com.server.engine.game.entity.character.components

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.vlog
import com.server.engine.game.entity.vms.events.SystemOutput
import com.server.engine.game.world.GameWorld
import com.server.engine.game.world.tick.guardTick
import com.server.engine.utilities.inject
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class VirtualMachineLinkComponent(val source: Player) : com.server.engine.game.entity.vms.VMComponent {

    private val world: GameWorld by inject()
    private var monitorJob: Job? = null
    private var monitoredVM: VirtualMachine? = null
    private val remoteMonitorJobs = mutableMapOf<VirtualMachine, Job>()

    val linkIP = MutableStateFlow("localhost")

    val linkVM: VirtualMachine
        get() = world.publicVirtualMachines[linkIP.value] ?: error("Not linked to any vm.")

    fun linkTo(address: String) {
        val vm = world.publicVirtualMachines[address]
        if(vm != null && source.controlledVirtualMachines.contains(vm.id)) {
            linkIP.value = address
            source.lastControlledMachine = vm.id
            if (monitoredVM !== vm || monitorJob?.isActive != true) {
                stopMonitorJobs()
                monitoredVM = vm
                monitorJob = monitor(vm) { it.handleEventForPlayer(source, false) }
            }
            val accman = linkVM.component<SystemAccountComponent>()
            if (accman.login("link", "root", "")) {
                linkVM.vlog("link", "logged in as root.")
            }
        }
    }

    /** Forwards what a remote machine reports as remote. Watching one machine twice has no effect. */
    fun monitorRemote(vm: VirtualMachine) {
        if (remoteMonitorJobs[vm]?.isActive == true) return
        remoteMonitorJobs[vm] = monitor(vm) {
            if (it.isRemote) {
                it.handleEventForPlayer(source, true)
            }
        }
    }

    fun stopMonitorJobs() {
        monitorJob?.cancel()
        monitorJob = null
        monitoredVM = null
    }

    fun stopRemoteMonitorJobs() {
        remoteMonitorJobs.values.forEach(Job::cancel)
        remoteMonitorJobs.clear()
    }

    /** Subscribed before this returns. An event that cannot be delivered does not end the monitor. */
    private fun monitor(vm: VirtualMachine, deliver: suspend (SystemOutput<*>) -> Unit): Job {
        val job = GameDispatcher.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.systemOutput.collect { event ->
                guardTick({ "${event::class.simpleName} for player ${source.name}" }) { deliver(event) }
            }
        }
        vm.requestResync()
        return job
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("link", linkIP.value)
        }
    }

    override fun load(json: JsonObject) {
        if (json.containsKey("link")) {
            linkIP.value = json["link"]!!.jsonPrimitive.content
        }
    }
}