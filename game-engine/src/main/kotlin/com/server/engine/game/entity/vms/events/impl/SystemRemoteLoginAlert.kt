package com.server.engine.game.entity.vms.events.impl

import com.server.engine.game.entity.character.components.VirtualMachineLinkComponent
import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.events.SystemOutput
import com.server.engine.packets.outgoing.SystemAccountUpdateMessage

class SystemRemoteLoginAlert(
    override val vm: VirtualMachine,
    override val source: VirtualMachine
) : SystemOutput<VirtualMachine> {

    override suspend fun handleEventForPlayer(player: Player, isRemote: Boolean) {
        val linkComp = player.component<VirtualMachineLinkComponent>()
        val target = source.component<SystemAccountComponent>()
        player.session.sendMessage(SystemAccountUpdateMessage(target.getActiveAccountFor(vm.address)))
        linkComp.monitorRemote(source)
        source.component<HardDriveComponent>().markDirty()
        if(source.has<SystemLogsComponent>()) {
            source.component<SystemLogsComponent>().markDirty()
        }
    }
}