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
    // Only a progress report is sure to be followed by another. A pause, completion or removal may be sent once.
    register(VirtualProcessUpdateMessage) {
        with(it.process) { !immediate && !isIndeterminate && !isPaused && !isComplete && !isKilled }
    }
    register(VirtualSoftwareUpdateMessage)
    register(VirtualMachineUpdateMessage)
    register(VirtualEventMessage)
    register(VirtualLogUpdateMessage) { true }
    register(VirtualProcessCreateMessage)
    register(NpcPageMessage)
    register(SystemAccountUpdateMessage)
    register(ParameterMessage)
}
