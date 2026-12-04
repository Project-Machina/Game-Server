package com.server.engine.game.entity.character.player

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.game.entity.character.Character
import com.server.engine.game.entity.character.Character.Companion.has
import com.server.engine.game.entity.character.components.RankComponent
import com.server.engine.game.entity.character.components.VirtualMachineLinkComponent
import com.server.engine.game.entity.character.components.WidgetManagerComponent
import com.server.engine.game.entity.vms.SystemCall
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.accounts.endRemoteSessions
import com.server.engine.game.entity.vms.components.connection.ConnectionComponent
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.world.GameWorld
import com.server.engine.game.world.OnlinePlayers
import com.server.engine.game.world.tick.Subscription
import com.server.engine.game.world.tick.guardTick
import com.server.engine.network.session.NetworkSession
import com.server.engine.packets.incoming.LogoutHandler
import com.server.engine.packets.incoming.PingHandler
import com.server.engine.packets.incoming.VmCommandHandler
import com.server.engine.packets.incoming.WidgetUpdateHandler
import com.server.engine.packets.outgoing.PlayerStatisticsMessage
import com.server.engine.packets.outgoing.VirtualMachineUpdateMessage
import com.server.engine.utilities.inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.*
import java.util.logging.Logger

class Player(val name: String, val session: NetworkSession) : Character() {

    private val world: GameWorld by inject()

    var lastControlledMachine: UUID? = null

    val controlledVirtualMachines = mutableListOf<UUID>()

    private val online: OnlinePlayers by inject()

    private var widgetJob: Job? = null
    private var isLoggedOut = false

    private val _subscription = MutableStateFlow<Subscription<Player>?>(null)
    override var subscription: Subscription<Player>? by _subscription

    suspend fun onLogin() {
        with(VirtualMachineLinkComponent(this))
        with(WidgetManagerComponent())
        with(RankComponent())

        val link = component<VirtualMachineLinkComponent>()
        if (name.lowercase() == "javatar") {
            val vm = world.publicVirtualMachines["74.97.118.97"]
            if(vm != null) {
                controlledVirtualMachines.add(vm.id)
                link.linkTo("74.97.118.97")
            }
        }

        session.handlePacket(PingHandler())
        session.handlePacket(VmCommandHandler(player = this))
        session.handlePacket(LogoutHandler(player = this))
        session.handlePacket(WidgetUpdateHandler(player = this))

        val widgetManager = component<WidgetManagerComponent>()
        widgetJob = widgetManager.currentWidget.onEach {
            guardTick({ "widget '$it' of player $name" }) { showWidget(it) }
        }.launchIn(GameDispatcher)
    }

    private suspend fun showWidget(widget: String) {
        when (widget) {
            "software" -> {
                component<VirtualMachineLinkComponent>()
                    .linkVM.let { vm ->
                        vm.systemOutput.emit(SystemSoftwareAlert(vm, vm.component()))
                    }
            }
            "hardware" -> {
                controlledVirtualMachines.forEach { uuid ->
                    val vm = world.virtualMachines[uuid]
                    if(vm != null) {
                        session.sendMessage(VirtualMachineUpdateMessage(vm, vm === component<VirtualMachineLinkComponent>().linkVM))
                    }
                }
            }
        }
    }

    /** Releases everything the player owns. Safe to call again. Game thread only. */
    fun logout() {
        if (isLoggedOut) return
        isLoggedOut = true
        subscription?.cancel()
        subscription = null
        widgetJob?.cancel()
        widgetJob = null
        if (has<VirtualMachineLinkComponent>()) {
            component<VirtualMachineLinkComponent>().let {
                it.stopMonitorJobs()
                it.stopRemoteMonitorJobs()
            }
        }
        // After the monitors, so that nothing is reported to a player who is leaving.
        controlledVirtualMachines.mapNotNull { world.virtualMachines[it] }.forEach { vm ->
            guardTick({ "ending the remote sessions of ${vm.address} for player $name" }) { endRemoteSessionsFrom(vm) }
        }
        online.remove(this)
        session.close()
        log.info("Player $name logged out.")
    }

    /** Logs [vm] out of every machine it is logged into. */
    private fun endRemoteSessionsFrom(vm: VirtualMachine) {
        endRemoteSessions(vm)
    }

    override suspend fun onTick() {
        session.sendMessage(PlayerStatisticsMessage(this))
    }

    override fun isActive(): Boolean {
        return subscription?.isActive ?: false
    }

    private companion object {
        val log: Logger = Logger.getLogger(Player::class.java.name)
    }
}
