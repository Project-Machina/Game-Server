package com.server.engine.game.entity.vms.accounts

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.components.connection.ConnectionComponent
import com.server.engine.game.entity.vms.events.AlertType
import com.server.engine.game.entity.vms.events.impl.SystemRemoteLogoutAlert
import com.server.engine.game.world.GameWorld
import com.server.engine.utilities.get

/** What an account on another machine needs for an action. A root account may do any of them. */
enum class RemotePerm(val key: String) {
    SSH("ssh"),
    FTP("ftp")
}

/**
 * @return true if [source] may act on [target]: it is its own machine, or it is logged in there with [perm].
 * Otherwise [source] is told that [action] was refused.
 */
suspend fun requireRemotePerm(target: VirtualMachine, source: VirtualMachine, perm: RemotePerm, action: String): Boolean {
    if (target === source) return true
    val account = if (target.has<SystemAccountComponent>()) {
        target.component<SystemAccountComponent>().getActiveAccountFor(source.address)
    } else null
    if (account != null && (account.isRoot() || account.hasPerm(perm.key))) return true
    source.alert("Access Denied", action, AlertType.ACCESS_DENIED)
    return false
}

/** @return true if [source] is still connected to [target]; otherwise [source] is told the connection is gone. */suspend fun requireConnection(target: VirtualMachine, source: VirtualMachine, action: String): Boolean {
    if (target === source || source.component<ConnectionComponent>().isConnectedTo(target.address)) return true
    source.alert("Connection lost... please reestablish", action)
    return false
}

/** The check a finishing process makes: [source] must still be connected to [target] and still hold [perm]. */
suspend fun requireRemoteAccess(target: VirtualMachine, source: VirtualMachine, perm: RemotePerm, action: String): Boolean {
    return requireConnection(target, source, action) && requireRemotePerm(target, source, perm, action)
}

/**
 * True if the account [viewer] holds on [vm] may receive its software list: browsing files is what
 * the ftp permission is for, and ssh/root may do anything a logged-in account can. A guest, which
 * holds neither, gets nothing.
 */
fun VirtualMachine.allowsSoftwareListing(viewer: VirtualMachine): Boolean =
    activeAccountOnThisFor(viewer)?.let { it.isRoot() || it.isSSH() || it.isFTP() } ?: false

/** True if the account [viewer] holds on [vm] may receive its log list: reading logs needs ssh or root. */
fun VirtualMachine.allowsLogListing(viewer: VirtualMachine): Boolean =
    activeAccountOnThisFor(viewer)?.let { it.isRoot() || it.isSSH() } ?: false

private fun VirtualMachine.activeAccountOnThisFor(viewer: VirtualMachine): SystemAccount? {
    if (!has<SystemAccountComponent>()) return null
    return component<SystemAccountComponent>().getActiveAccountFor(viewer.address)
}

/** Logs [sourceVm] out of every other machine it is logged in to. Call on the game thread. */
fun endRemoteSessions(sourceVm: VirtualMachine) {
    val world: GameWorld = get()
    world.virtualMachines.values
        .filter { it !== sourceVm && it.has<SystemAccountComponent>() }
        .forEach {
            if (it.component<SystemAccountComponent>().logout(sourceVm.address)) {
                sourceVm.systemOutput.tryEmit(SystemRemoteLogoutAlert(sourceVm, it))
            }
        }
}
