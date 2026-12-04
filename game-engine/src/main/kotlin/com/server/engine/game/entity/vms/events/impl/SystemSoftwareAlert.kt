package com.server.engine.game.entity.vms.events.impl

import com.server.engine.game.entity.character.components.VirtualMachineLinkComponent
import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.events.SystemOutput
import com.server.engine.packets.outgoing.VirtualSoftwareUpdateMessage

class SystemSoftwareAlert(
    override val vm: VirtualMachine,
    override val source: HardDriveComponent = vm.component(),
) : SystemOutput<HardDriveComponent> {

    override val isRemote: Boolean = true

    override suspend fun handleEventForPlayer(player: Player, isRemote: Boolean) {
        val viewer = if(isRemote) player.component<VirtualMachineLinkComponent>().linkVM else vm
        val softs = source.softwares.values.filter { viewer.canSee(it) }
        player.session.sendMessage(VirtualSoftwareUpdateMessage(softs, isRemote))
    }
}
