package com.server.engine.game.world

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.remove
import com.server.engine.game.entity.vms.VirtualMachine.Companion.with
import com.server.engine.game.entity.vms.addSoftware
import com.server.engine.game.entity.vms.directInstall
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent.Companion.setAccount
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.components.pages.HomePageComponent
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.utilities.ServerPaths
import com.server.engine.utilities.get
import com.server.engine.utilities.inject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.*
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.io.path.exists
import kotlin.io.path.readText
import com.server.engine.game.components.MissingComponentFactoryException

class GameWorld {

    private val format = Json { prettyPrint = true }
    private val dir: Path get() = ServerPaths.vmsDir

    val virtualMachines = mutableMapOf<UUID, VirtualMachine>()

    val publicVirtualMachines = mutableMapOf<String, VirtualMachine>()
    val vmToAddress = mutableMapOf<VirtualMachine, String>()
    val domainToAddress = mutableMapOf<String, String>()
    val addressToDomain = mutableMapOf<String, String>()

    /**
     * Index entries whose VM did not load: address -> uuid, and domain -> address. A skipped file
     * is left alone and waits for a repair, so every save must keep carrying its entries and must
     * keep its address reserved; otherwise the entry is forgotten, the address can be handed to
     * another machine, and the repaired file is unreachable.
     */
    private val pendingPublic = LinkedHashMap<String, String>()
    private val pendingDomains = LinkedHashMap<String, String>()

    private val worldFile: Path get() = dir.resolve(WORLD_FILE)

    val ip: InternetProtocolManager by inject()

    /** Loads the saved world when there is one, otherwise seeds the test world. Game thread only. */
    fun start() {
        if (worldFile.exists()) {
            loadWorld()
        } else {
            println("No world data in $dir; seeding the test world.")
            loadTestWorld()
            saveWorld()
        }
    }

    fun getVirtualMachine(address: String = "") : VirtualMachine? {
        if(address.isEmpty())
            return publicVirtualMachines["1.1.1.1"]
        if(validateDomain(address))
            return publicVirtualMachines[domainToAddress[address]!!]
        return publicVirtualMachines[address]
    }

    fun validateDomain(domain: String) = domainToAddress.containsKey(domain)

    fun registerDomain(domain: String, address: String) {
        if(validateDomain(domain)) return
        if(!publicVirtualMachines.containsKey(address)) {
            // The VM behind this domain did not load; the mapping stays in the index until it does.
            pendingDomains.putIfAbsent(domain, address)
            return
        }
        domainToAddress.putIfAbsent(domain, address)
        addressToDomain.putIfAbsent(address, domain)
    }

    fun markPublic(vm: VirtualMachine, address: String = "") {
        val addr = address.ifBlank { ip.reserveAddress() }
        val owner = publicVirtualMachines[addr]
        check(owner == null || owner === vm) { "Address $addr already belongs to VM ${owner?.id}" }
        ip.reservedAddresses.add(addr)
        publicVirtualMachines[addr] = vm
        vmToAddress.putIfAbsent(vm, addr)
        virtualMachines[vm.id] = vm
        // A VM that loads again claims back its own entries.
        if (pendingPublic.remove(addr) != null) {
            worldLog.info("VM ${vm.id} is reachable at $addr again.")
        }
        val claimed = pendingDomains.filterValues { it == addr }.keys.toList()
        claimed.forEach { domain ->
            pendingDomains.remove(domain)
            domainToAddress.putIfAbsent(domain, addr)
            addressToDomain.putIfAbsent(addr, domain)
        }
    }

    fun saveWorld() {
        Files.createDirectories(dir)
        virtualMachines.values.forEach { vm ->
            runCatching { writeAtomic(dir.resolve("${vm.id}.json"), format.encodeToString(vm.saveComponents())) }
                .onFailure { worldLog.log(Level.SEVERE, "Could not save VM '${vm.name}' (${vm.id})", it) }
        }
        writeAtomic(worldFile, format.encodeToString(worldIndex()))
    }

    private fun worldIndex(): JsonObject {
        return buildJsonObject {
            putJsonArray("public") {
                vmToAddress.forEach { (vm, addr) ->
                    if (publicVirtualMachines[addr] === vm) {
                        add(buildJsonObject {
                            put("address", addr)
                            put("uuid", vm.id.toString())
                        })
                    }
                }
                // Entries whose VM did not load stay in the index, so that a repaired file is
                // still reachable and its address is never handed out twice.
                pendingPublic.forEach { (addr, uuid) ->
                    if (!publicVirtualMachines.containsKey(addr)) {
                        add(buildJsonObject {
                            put("address", addr)
                            put("uuid", uuid)
                        })
                    }
                }
            }
            putJsonArray("domains") {
                domainToAddress.forEach { (domain, address) ->
                    add(buildJsonObject {
                        put("domain", domain)
                        put("address", address)
                    })
                }
                pendingDomains.forEach { (domain, address) ->
                    if (!domainToAddress.containsKey(domain)) {
                        add(buildJsonObject {
                            put("domain", domain)
                            put("address", address)
                        })
                    }
                }
            }
        }
    }

    /**
     * Pass one registers every VM, so that a process target in one file can resolve against a VM
     * stored in another. Pass two fills the components. One bad file is logged and skipped; the
     * rest of the world still loads. A saved component with no registered factory is not a bad
     * file: it means saving loses that component forever, so it fails the startup.
     */
    fun loadWorld() {
        val files = dir.toFile().listFiles() ?: return
        val loaded = mutableListOf<Pair<Path, JsonObject>>()
        for (vm in files) {
            if (vm.extension != "json" || vm.name == WORLD_FILE) continue
            try {
                val element = Json.parseToJsonElement(vm.toPath().readText()).jsonObject
                val uuid = UUID.fromString(element["uuid"]!!.jsonPrimitive.content)
                virtualMachines[uuid] = VirtualMachine.create(uuid)
                loaded += vm.toPath() to element
            } catch (e: Exception) {
                worldLog.log(Level.SEVERE, "Skipping unreadable world file ${vm.name}", e)
            }
        }
        for ((file, element) in loaded) {
            val vm = virtualMachines[UUID.fromString(element["uuid"]!!.jsonPrimitive.content)]!!
            try {
                vm.loadComponents(element)
            } catch (e: MissingComponentFactoryException) {
                throw e
            } catch (e: Exception) {
                worldLog.log(Level.SEVERE, "Skipping VM in ${file.fileName}; its file is left untouched and its index entry is kept until it loads again.", e)
                virtualMachines.remove(vm.id)
            }
        }
        restoreWorldIndex()
    }

    private fun restoreWorldIndex() {
        if (!worldFile.exists()) return
        val index = try {
            Json.parseToJsonElement(worldFile.readText()).jsonObject
        } catch (e: Exception) {
            worldLog.log(Level.SEVERE, "Could not read $worldFile; no VM is reachable from the network.", e)
            return
        }
        index["public"]?.jsonArray?.forEach { entry ->
            val obj = entry.jsonObject
            val uuid = obj["uuid"]!!.jsonPrimitive.content
            val address = obj["address"]!!.jsonPrimitive.content
            val vm = virtualMachines[UUID.fromString(uuid)]
            if (vm == null) {
                // Keep the address reserved so no other machine can be given it while this
                // VM's file waits to be repaired; the entry survives every save.
                pendingPublic[address] = uuid
                ip.reservedAddresses.add(address)
                worldLog.warning("World index points at missing VM $uuid; $address stays reserved for it.")
            } else {
                markPublic(vm, address)
            }
        }
        index["domains"]?.jsonArray?.forEach { entry ->
            val obj = entry.jsonObject
            registerDomain(obj["domain"]!!.jsonPrimitive.content, obj["address"]!!.jsonPrimitive.content)
        }
    }

    /** Writes through a temp file so a crash mid-write leaves the previous file intact. */
    private fun writeAtomic(target: Path, content: String) {
        val temp = Files.createTempFile(target.parent, target.fileName.toString(), ".tmp")
        try {
            Files.write(temp, content.toByteArray())
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    fun loadTestWorld() {
        val testVM = VirtualMachine.create()
        val testIP = "74.97.118.97"
        testVM.name = "DrJavatar's VM"
        markPublic(testVM, testIP)

        val npcDefault = VirtualMachine.create()
        val defaultIP = "1.1.1.1"
        val domain = "First Whois.com"
        npcDefault.with(HomePageComponent("whois/whois-one.html"))
        markPublic(npcDefault, defaultIP)
        registerDomain(domain, defaultIP)
        val accman = npcDefault.component<SystemAccountComponent>()
        accman.setAccount("test", "1")
        val hasher = software("Hasher", "hash") {
            VersionedComponent init {
                version = 5.0
            }
        }
        val firewall = software("Firewall", "fwl") {
            VersionedComponent init {
                version = 5.0
            }
        }
        npcDefault.addSoftware(hasher, firewall)
        npcDefault.component<MotherboardComponent>().set("mb", 4, 1024, 10)
        npcDefault.directInstall(hasher)
        npcDefault.directInstall(firewall)

        val downloadCenter = VirtualMachine.create()
        downloadCenter.remove<SystemLogsComponent>()
        downloadCenter.component<SystemAccountComponent>().apply {
            setAccount(
                "download",
                "download",
                mutableListOf("ftp")
            )
        }
        downloadCenter.addSoftware(
            software("Cracker", "crc") {
                VersionedComponent init {
                    version = 1.0
                }
            },
            software("Hasher", "hash") {
                VersionedComponent init {
                    version = 1.0
                }
            },
            software("Firewall", "fwl") {
                VersionedComponent init {
                    version = 1.0
                }
            },
            software("Seeker", "skr") {
                VersionedComponent init {
                    version = 1.0
                }
            },
            software("Hidder", "hdr") {
                VersionedComponent init {
                    version = 1.0
                }
            }
        )
        val address = ip.reserveAddress()
        markPublic(downloadCenter, address)
        registerDomain("freeshit.com", address)
    }

    companion object {
        const val WORLD_FILE = "world.json"
        private val worldLog = Logger.getLogger(GameWorld::class.java.name)
        /** Resolved on every call, not once at class load: a Koin restart replaces the world. */
        private val world: GameWorld get() = get()

        fun vmachine(uuid: UUID) : VirtualMachine? {
            return world.virtualMachines[uuid]
        }

        fun vmachine(uuid: String) : VirtualMachine? {
            return vmachine(UUID.fromString(uuid))
        }

    }

}
