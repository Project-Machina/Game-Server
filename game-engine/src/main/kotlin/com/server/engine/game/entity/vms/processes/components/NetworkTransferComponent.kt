package com.server.engine.game.entity.vms.processes.components

import com.server.engine.game.entity.vms.VirtualMachine

/** A finisher whose running time is set by moving software to or from [transferTarget]. */
interface NetworkTransferComponent : OnFinishProcessComponent {
    val transferTarget: VirtualMachine

    /** Megabytes this process moves between [host] (the machine running it) and its transfer target. */
    fun transferSizeOn(host: VirtualMachine): Long
}
