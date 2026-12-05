package com.server.engine.game.saving

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent.Companion.setAccount
import com.server.engine.game.entity.vms.addSoftware
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.hdd.StorageRackComponent
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLog
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.directInstall
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.etcModule
import com.server.engine.game.processCompsModule
import com.server.engine.game.softCompsModule
import com.server.engine.game.vmCompsModule
import com.server.engine.game.world.GameWorld
import com.server.engine.utilities.get
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.add
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

/**
 * The acceptance round trip, through the paths the server itself uses: `VirtualMachine.create()`
 * (init defaults included, so a load that fails to replace them fails here) and a re-load in the
 * same create-then-load order the world loader uses. Written against the plain save/load API so it
 * can be run against an older revision and show exactly what was broken.
 */
class Saving {

    @BeforeEach
    fun setUp() {
        startKoin { modules(etcModule, vmCompsModule, softCompsModule, processCompsModule) }
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
    }

    private fun freeSpace(vm: VirtualMachine): Long =
        vm.component<StorageRackComponent>().maxCapacity - vm.component<HardDriveComponent>().driveUsage

    @Test
    fun `running software, progress, hidden log, free space and name survive a save and load`() = runBlocking {
        val name = "DrJavatar's VM"
        val vm = VirtualMachine.create()
        // Process finishers resolve their target through the world, as on the server.
        get<GameWorld>().virtualMachines[vm.id] = vm
        vm.name = name
        vm.component<MotherboardComponent>().set("mb", 4, 1024, 10)

        val cracker = software("Cracker", "crc") {
            VersionedComponent init { version = 3.0 }
        }
        vm.addSoftware(cracker)
        // Start the software as the server does for a fresh machine: install it and tick once.
        vm.directInstall(cracker)
        vm.component<VirtualProcessComponent>().onTick(vm)
        assertTrue(cracker.isRunning(), "the cracker must run before the save")
        val pid = cracker.component<ProcessOwnerComponent>().pid

        // A timed process stuck at 500 of its 3000 ms, paused so no tick can advance it away.
        val pcm = vm.component<VirtualProcessComponent>()
        val progress = VirtualProcess("Paying Rent")
        val progressPid = pcm.addProcess(progress)!!
        progress.preferredRunningTime = 3000L
        progress.elapsedTime = 500L
        progress.isPaused = true

        // A log hidden by a hider the reloaded VM does not run, so it must come back hidden.
        val logs = vm.component<SystemLogsComponent>()
        val hidden = SystemLog("localhost", "secret work")
        logs.addLog(hidden)
        logs.hideLog(hidden.logId, 2.0)
        val hiddenId = hidden.logId

        val accman = vm.component<SystemAccountComponent>()
        accman.setAccount("root", "s3cret-password")
        val rootPassword = accman.accounts["root"]!!.password
        val usageBefore = vm.component<HardDriveComponent>().driveUsage
        val freeBefore = freeSpace(vm)
        assertTrue(freeBefore < 10000L, "the installed software must have reduced the free space")

        val saved = Json.encodeToString(vm.saveComponents())

        // Reload exactly the way GameWorld does: create() with the saved uuid, then load over the defaults.
        val reloaded = VirtualMachine.create(vm.id)
        reloaded.loadComponents(Json.parseToJsonElement(saved).jsonObject)

        assertEquals(vm.id, reloaded.id, "the VM keeps its uuid")
        assertEquals(name, reloaded.name, "the VM keeps its name")

        val reloadedHdd = reloaded.component<HardDriveComponent>()
        val reloadedCracker = reloadedHdd.getSoftwareByNameAndVersion("Cracker.crc", 3.0).singleOrNull()
        assertNotNull(reloadedCracker, "the installed software loads")
        assertTrue(reloadedCracker!!.isRunning(), "the software is still marked running")
        assertEquals(pid, reloadedCracker.component<ProcessOwnerComponent>().pid, "same pid after restart")

        val reloadedPcm = reloaded.component<VirtualProcessComponent>()
        assertNotNull(reloadedPcm.activeProcesses[pid], "the software's process is back at its pid")
        val restoredProgress = reloadedPcm.activeProcesses[progressPid]
        assertNotNull(restoredProgress, "the mid-progress process is back at its pid")
        assertEquals(500L, restoredProgress!!.elapsedTime, "progress is restored")
        assertEquals(3000L, restoredProgress.preferredRunningTime, "preferred running time is restored")
        assertTrue(restoredProgress.isPaused, "paused stays paused, so the progress still means something")

        val reloadedHidden = reloaded.component<SystemLogsComponent>().systemLogs[hiddenId]
        assertNotNull(reloadedHidden, "the log loads back into its slot")
        assertEquals(2.0, reloadedHidden!!.hiddenVersion, "the hidden log is still hidden")

        assertEquals(rootPassword, reloaded.component<SystemAccountComponent>().accounts["root"]!!.password,
            "the root password is unchanged")
        assertEquals(usageBefore, reloadedHdd.driveUsage, "disk usage is unchanged")
        assertEquals(freeBefore, freeSpace(reloaded), "free space is unchanged")

        // A process the table cannot restore (here: an out-of-range pid) must not leave its
        // software claiming to run forever: the link is reset so a later install is allowed again.
        val damaged = dropProcessWithPid(Json.parseToJsonElement(saved).jsonObject, pid)
        val orphaned = VirtualMachine.create(vm.id)
        orphaned.loadComponents(damaged)
        assertNull(orphaned.component<VirtualProcessComponent>().activeProcesses[pid],
            "the process with the broken pid is not in the table")
        val orphanCracker = orphaned.component<HardDriveComponent>()
            .getSoftwareByNameAndVersion("Cracker.crc", 3.0).single()
        assertEquals(-1, orphanCracker.component<ProcessOwnerComponent>().pid,
            "a link to a dropped process is reset")
        assertFalse(orphanCracker.isRunning(), "software whose process did not come back is not running")
    }

    /** Same saved state with [pid] changed to 0, which the process table refuses to restore. */
    private fun dropProcessWithPid(root: JsonObject, pid: Int): JsonObject {
        fun rebuild(obj: JsonObject, key: String, value: JsonElement) = buildJsonObject {
            obj.forEach { (k, v) -> if (k != key) put(k, v) }
            put(key, value)
        }
        val components = (root["components"]!!.jsonArray).map outer@{ el ->
            val obj = el.jsonObject
            if (obj["compType"]?.jsonPrimitive?.contentOrNull != "VirtualProcessComponent") return@outer el
            val attributes = obj["attributes"]!!.jsonObject
            val processes = buildJsonArray {
                attributes["processes"]!!.jsonArray.forEach { p ->
                    val process = p.jsonObject
                    if (process["pid"]?.jsonPrimitive?.intOrNull != pid) {
                        add(p)
                    } else {
                        add(buildJsonObject {
                            process.forEach { (k, v) -> if (k != "pid") put(k, v) }
                            put("pid", 0)
                        })
                    }
                }
            }
            val newAttributes = rebuild(attributes, "processes", processes)
            rebuild(obj, "attributes", newAttributes)
        }
        return rebuild(root, "components", buildJsonArray { for (c in components) add(c) })
    }

}
