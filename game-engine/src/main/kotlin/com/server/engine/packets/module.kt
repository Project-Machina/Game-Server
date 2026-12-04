package com.server.engine.packets

import com.server.engine.network.channel.login.LoginResponse
import com.server.engine.network.channel.packets.PacketEncoders
import com.server.engine.packets.outgoing.*
import org.koin.dsl.module

val outgoingPacketModule = module {
    single { outgoingEncoders() }
}

private fun outgoingEncoders() = PacketEncoders().apply {
    register(LoginResponse)
    register(VirtualInformationMessage)
    register(PlayerStatisticsMessage) { true }
    // The last update of a process is the one that removes it from the client's list.
    register(VirtualProcessUpdateMessage) { with(it.process) { !immediate && !isKilled && !(isComplete && shouldComplete) } }
    register(VirtualSoftwareUpdateMessage)
    register(VirtualMachineUpdateMessage)
    register(VirtualEventMessage)
    register(VirtualLogUpdateMessage) { true }
    register(VirtualProcessCreateMessage)
    register(NpcPageMessage)
    register(SystemAccountUpdateMessage)
    register(ParameterMessage)
}
