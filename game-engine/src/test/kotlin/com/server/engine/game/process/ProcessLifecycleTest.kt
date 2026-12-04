package com.server.engine.game.process

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.addSoftware
import com.server.engine.game.entity.vms.commands.CommandManager
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.directInstall
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.etcModule
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class ProcessLifecycleTest {

    private lateinit var vm: VirtualMachine
    private lateinit var hasher: VirtualSoftware
    private val processes get() = vm.component<VirtualProcessComponent>()

    @BeforeEach
    fun setUp() {
        startKoin { modules(etcModule) }
        vm = VirtualMachine.create()
        vm.component<MotherboardComponent>().set("mb", 4, 1024, 10)
        // Big enough that installing it costs more threads than the board has, and running it costs RAM.
        hasher = software("Hasher", "hash") {
            VersionedComponent init {
                version = 20.0
            }
        }
        vm.addSoftware(hasher)
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
    }

    private suspend fun command(line: String) = vm.component<CommandManager>().execute(line.split(" ").toTypedArray(), vm)

    private suspend fun install() = command("install -n Hasher.hash -v 20.0")

    private suspend fun tick(times: Int = 1) = repeat(times) { processes.onTick(vm) }

    private suspend fun runHasher(): Int {
        vm.directInstall(hasher)
        tick()
        assertTrue(hasher.isRunning())
        return hasher.component<ProcessOwnerComponent>().pid
    }

    @Test
    fun `fproc on running software stops it and frees its ram`() = runBlocking {
        val pid = runHasher()
        assertTrue(processes.ramUsage > 0)

        command("fproc $pid")
        assertEquals(0, processes.ramUsage, "a completed process holds no ram")
        tick()

        assertFalse(hasher.isRunning())
        assertTrue(processes.activeProcesses.isEmpty())
    }

    @Test
    fun `a second install is refused`() = runBlocking {
        // Both queued before the software runs: only the first may start it.
        install()
        install()
        tick(100)
        processes.activeProcesses.keys.toList().forEach { command("fproc $it") }
        tick()
        val running = processes.activeProcesses.values.single()
        assertEquals(running.pid, hasher.component<ProcessOwnerComponent>().pid)

        // Already running: refused up front.
        install()
        assertSame(running, processes.activeProcesses.values.single())
    }

    @Test
    fun `a process beyond the table size is refused and no pid is overwritten`() = runBlocking {
        repeat(256) { processes.addProcess(VirtualProcess("filler $it")) }
        val before = processes.activeProcesses.toMap()
        assertEquals(256, before.size)

        install()

        assertEquals(before, processes.activeProcesses.toMap())
    }

    @Test
    fun `pause, kill and complete return ram and threads to their earlier values`() = runBlocking {
        val ram = processes.ramUsage
        val threads = processes.threadUsage

        install()
        assertTrue(processes.threadUsage > threads)
        command("pproc 1")
        assertEquals(threads, processes.threadUsage)
        command("pproc 1")
        command("killproc 1")
        assertEquals(ram, processes.ramUsage)
        assertEquals(threads, processes.threadUsage)
        assertTrue(processes.activeProcesses.isEmpty())

        install()
        tick(100)
        assertEquals(threads, processes.threadUsage, "a completed process holds no threads")
        command("fproc 1")
        tick()
        command("fproc ${hasher.component<ProcessOwnerComponent>().pid}")
        tick()
        assertEquals(ram, processes.ramUsage)
        assertEquals(threads, processes.threadUsage)
        assertTrue(processes.activeProcesses.isEmpty())
    }
}
