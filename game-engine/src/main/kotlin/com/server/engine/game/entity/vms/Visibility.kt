package com.server.engine.game.entity.vms

import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.components.connection.ConnectionComponent
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLog
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.canSeek
import com.server.engine.game.entity.vms.software.version

/** The version of the best running software with [extension], or 0 if none is running. */
fun VirtualMachine.runningVersion(extension: String): Double {
    if (!has<HardDriveComponent>()) return 0.0
    return component<HardDriveComponent>().getBestRunningSoftware(extension)?.version ?: 0.0
}

/** Hidden software exists for this machine only while it runs a seeker at least as new as the hider was. */
fun VirtualMachine.canSee(software: VirtualSoftware): Boolean = software.canSeek(runningVersion("skr"))

/** The same rule for hidden logs, with a running log viewer. */
fun VirtualMachine.canSee(log: SystemLog): Boolean = log.hiddenVersion <= runningVersion("dlog")

/** The machine this one is connected to, which may be showing what this one is allowed to see. */
val VirtualMachine.connectedMachine: VirtualMachine?
    get() = if (has<ConnectionComponent>()) component<ConnectionComponent>().remoteVM else null
