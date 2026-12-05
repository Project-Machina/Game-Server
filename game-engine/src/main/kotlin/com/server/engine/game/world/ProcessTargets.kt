package com.server.engine.game.world

import com.server.engine.game.entity.vms.VirtualMachine

/**
 * The saved target of a process. A target that names the very machine running the process resolves
 * to that machine directly: a local install aims at its own host, which a bare world lookup only
 * answers once the machine is registered in the world.
 */
fun resolveTarget(targetId: String?, source: VirtualMachine): VirtualMachine? {
    targetId ?: return null
    if (targetId == source.id.toString()) return source
    return GameWorld.vmachine(targetId)
}
