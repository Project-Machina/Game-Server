package com.server.engine.game.software

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.addSoftware
import com.server.engine.game.entity.vms.commands.CommandManager
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.with
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.game.entity.vms.software.component.VisibleComponent
import com.server.engine.game.entity.vms.software.isHidden
import com.server.engine.game.etcModule
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class SeekVisibilityTest {

    private enum class Seeker { RUNNING, STOPPED, NEVER_INSTALLED }

    @BeforeEach
    fun setUp() {
        startKoin { modules(etcModule) }
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
    }

    /** Seeks software hidden at version 5 and runs the process to its end. */
    private suspend fun seekReveals(seekerVersion: Double, state: Seeker): Boolean {
        val vm = VirtualMachine.create()
        vm.component<MotherboardComponent>().set("mb", 4, 1024, 10)
        val secret = software("Secret", "crc") { VersionedComponent init { version = 1.0 } }
        secret.with(VisibleComponent(HIDDEN_AT))
        val seeker: VirtualSoftware = software("Seeker", "skr") { VersionedComponent init { version = seekerVersion } }
        if (state != Seeker.NEVER_INSTALLED) {
            seeker.with(ProcessOwnerComponent().also { it.pid = if (state == Seeker.RUNNING) SEEKER_PID else -1 })
        }
        vm.addSoftware(secret, seeker)

        val processes = vm.component<VirtualProcessComponent>()
        vm.component<CommandManager>().execute(arrayOf("seek", "-n", "Secret.crc", "-v", "1.0"), vm)
        repeat(TICKS) { processes.onTick(vm) }
        processes.activeProcesses.keys.toList().forEach {
            vm.component<CommandManager>().execute(arrayOf("fproc", "$it"), vm)
        }
        processes.onTick(vm)
        return !secret.isHidden()
    }

    @Test
    fun `only a running seeker at least as new as the hider reveals software`() = runBlocking {
        assertTrue(seekReveals(HIDDEN_AT, Seeker.RUNNING), "equal version")
        assertTrue(seekReveals(HIDDEN_AT + 1, Seeker.RUNNING), "higher version")
        assertAll(
            { assertFalse(runBlocking { seekReveals(HIDDEN_AT - 1, Seeker.RUNNING) }, "lower version") },
            { assertFalse(runBlocking { seekReveals(HIDDEN_AT, Seeker.STOPPED) }, "seeker not running") },
            { assertFalse(runBlocking { seekReveals(HIDDEN_AT, Seeker.NEVER_INSTALLED) }, "seeker never installed") }
        )
    }

    private companion object {
        const val HIDDEN_AT = 5.0
        const val SEEKER_PID = 200
        const val TICKS = 20
    }
}
