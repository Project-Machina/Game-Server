package com.server.engine.game.entity.vms.events.impl

import com.server.engine.game.entity.character.components.VirtualMachineLinkComponent
import com.server.engine.game.entity.character.player.Player
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.accounts.allowsLogListing
import com.server.engine.game.entity.vms.canSee
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.events.SystemOutput
import com.server.engine.packets.outgoing.VirtualLogUpdateMessage

class SystemLogAlert(
    override val vm: VirtualMachine,
    override val source: SystemLogsComponent,
) : SystemOutput<SystemLogsComponent> {

    override val isRemote: Boolean = true

    override suspend fun handleEventForPlayer(player: Player, isRemote: Boolean) {
        val viewer = if(isRemote) player.component<VirtualMachineLinkComponent>().linkVM else vm
        // A remote list goes only to an account on this machine that may read its logs.
        if (isRemote && !vm.allowsLogListing(viewer)) return
        val logs = source.systemLogs.values.filter { viewer.canSee(it) }
        player.session.sendMessage(VirtualLogUpdateMessage(logs, isRemote))
    }
}