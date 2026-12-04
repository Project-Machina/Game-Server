package com.server.engine.game.world

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.remove
import com.server.engine.game.entity.vms.VirtualMachine.Companion.with
import com.server.engine.game.entity.vms.accounts.Permission
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent.Companion.setAccount
import com.server.engine.game.entity.vms.addSoftware
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.components.pages.HomePageComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.directInstall
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.utilities.ServerPaths
import com.server.engine.utilities.get
import com.server.engine.utilities.inject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.io.path.exists
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText

class GameWorld {

    private val format = Json { prettyPrint = true }
    private val dir: Path get() = ServerPaths.vmsDir

    val virtualMachines = mutableMapOf<UUID, VirtualMachine>()

    val publicVirtualMachines = mutableMapOf<String, VirtualMachine>()
    val vmToAddress = mutableMapOf<VirtualMachine, String>()
    val domainToAddress = mutableMapOf<String, String>()
    val addressToDomain = mutableMapOf<String, String>()

    val ip: InternetProtocolManager by inject()

    fun start() {
        loadWorld()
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
        if(!validateDomain(domain) && publicVirtualMachines.containsKey(address)) {
            domainToAddress.putIfAbsent(domain, address)
            addressToDomain.putIfAbsent(address, domain)
        }
    }

    fun markPublic(vm: VirtualMachine, address: String = "") {
        val addr = address.ifBlank { ip.reserveAddress() }
        val owner = publicVirtualMachines[addr]
        check(owner == null || owner === vm) { "Address $addr already belongs to VM ${owner?.id}" }
        ip.reservedAddresses.add(addr)
        publicVirtualMachines[addr] = vm
        vmToAddress.putIfAbsent(vm, addr)
        virtualMachines[vm.id] = vm
    }

    fun saveVirtualMachine(address: String) {
        val vm = publicVirtualMachines[address]
        if(vm != null) {
            val json = vm.saveComponents()
            Files.createDirectories(dir)
            Files.write(dir.resolve("$address.json"), format.encodeToString(json).toByteArray())
        }
    }

    fun loadVirtualMachine(address: String, reload: Boolean = false) {
        val file = dir.resolve("$address.json")
        if(file.exists()) {
            val addr = file.nameWithoutExtension
            val info = file.readText()
            val element = Json.parseToJsonElement(info)
            val elementObject = element.jsonObject
            val uuidString = elementObject["uuid"]!!.jsonPrimitive.content
            val virtualMachine = VirtualMachine.create(UUID.fromString(uuidString))
            virtualMachine.loadComponents(elementObject)
            virtualMachines[virtualMachine.id] = virtualMachine
            if(reload) {
                publicVirtualMachines[addr] = virtualMachine
                vmToAddress[virtualMachine] = addr
            } else {
                publicVirtualMachines.putIfAbsent(addr, virtualMachine)
                vmToAddress.putIfAbsent(virtualMachine, addr)
            }
        }
    }

    fun saveWorld() {
        Files.createDirectories(dir)
        publicVirtualMachines.forEach { (addr, vm) ->
            Files.write(dir.resolve("$addr.json"), format.encodeToString(vm.saveComponents()).toByteArray())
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



        /*val bankNpc = VirtualMachine.create()
        val bankIP = "1.2.3.4"
        val bankDomain = "Suite Bank.com"
        bankNpc.with(HomePageComponent("default-bank"))
        markPublic(bankNpc, bankIP)
        registerDomain(bankDomain, bankIP)*/
    }

    fun loadWorld() {
        val vms = dir.toFile().listFiles()
        if(vms != null && vms.isNotEmpty()) {
            for (vm in vms) {
                if(vm.extension == "json") {
                    val addr = vm.nameWithoutExtension
                    val info = vm.readText()
                    val element = Json.parseToJsonElement(info)
                    val elementObject = element.jsonObject
                    val uuidString = elementObject["uuid"]!!.jsonPrimitive.content
                    val virtualMachine = VirtualMachine.create(UUID.fromString(uuidString))
                    virtualMachine.loadComponents(elementObject)
                    virtualMachines[virtualMachine.id] = virtualMachine
                    publicVirtualMachines[addr] = virtualMachine
                    vmToAddress[virtualMachine] = addr
                }
            }
        } else {
            println("No World data found in $dir.")
        }
    }

    companion object {
        private val world: GameWorld = get()

        fun vmachine(uuid: UUID) : VirtualMachine? {
            return world.virtualMachines[uuid]
        }

        fun vmachine(uuid: String) : VirtualMachine? {
            return vmachine(UUID.fromString(uuid))
        }

    }

}