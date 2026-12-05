package com.server.engine.game.entity.vms.components.hdd

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.UpgradableComponent
import com.server.engine.game.entity.vms.VMComponent
import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.VirtualMachine.Companion.has
import com.server.engine.game.entity.vms.components.power.PoweredComponent
import com.server.engine.game.entity.vms.connectedMachine
import com.server.engine.game.entity.vms.events.impl.SystemSoftwareAlert
import com.server.engine.game.entity.vms.runningVersion
import com.server.engine.game.entity.vms.software.SoftwareBuilder.Companion.software
import com.server.engine.game.entity.vms.software.VirtualSoftware
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.has
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.game.entity.vms.software.isRunning
import com.server.engine.game.entity.vms.software.version
import com.server.engine.game.entity.vms.upgrades.HardDriveUpgradeComponent
import kotlinx.serialization.json.*

class HardDriveComponent(override val upgrades: UpgradableComponent = HardDriveUpgradeComponent()) :
    VMComponent {

    val softwares = mutableMapOf<String, VirtualSoftware>()
    val folders = mutableMapOf<String, FolderComponent>()

    val driveUsage: Long get() = softwares.values.sumOf { it.size }

    private var isDirty: Boolean = false
    private var reportedSeeker: Double = 0.0

    fun addSoftware(software: VirtualSoftware): Boolean {
        return if (softwares.containsKey(software.id)) {
            isDirty = true
            true
        } else {
            isDirty = softwares.putIfAbsent(software.id, software) == null
            false
        }
    }

    fun deleteSoftware(software: VirtualSoftware) {
        softwares.remove(software.id)
        isDirty = true
    }

    fun getSoftware(id: String): VirtualSoftware {
        return softwares[id] ?: error("Software does not exist.")
    }

    fun getSoftwareOrNull(id: String): VirtualSoftware? {
        return softwares[id]
    }

    fun hasSoftware(id: String): Boolean {
        return softwares.containsKey(id)
    }

    /** A copy of the same file carries the same content fingerprint under a different id. */
    fun findWithContent(contentId: String): VirtualSoftware? {
        return softwares.values.firstOrNull { it.contentId() == contentId }
    }

    fun getBestSoftware(extension: String): VirtualSoftware? {
        return softwares.values
            .filter { it.extension == extension && it.has<VersionedComponent>() }
            .maxByOrNull { it.component<VersionedComponent>().version }
    }

    fun getBestRunningSoftware(extension: String): VirtualSoftware? {
        return softwares.values
            .filter { it.extension == extension && it.has<VersionedComponent>() }
            .filter { it.has<ProcessOwnerComponent>() && it.component<ProcessOwnerComponent>().pid != -1 }
            .maxByOrNull { it.version }
    }

    fun getBestRunningSoftwareByVersion(extension: String, version: Double): VirtualSoftware? {
        return softwares.values
            .filter { it.extension == extension && it.has<VersionedComponent>() && it.version == version }
            .firstOrNull { it.isRunning() }
    }

    fun getWeakestSoftware(extension: String): VirtualSoftware? {
        return softwares.values
            .filter { it.extension == extension && it.has<VersionedComponent>() }
            .minByOrNull { it.component<VersionedComponent>().version }
    }

    fun getSoftwaresInFolder(folderName: String): List<VirtualSoftware> {
        val folder = this.folders[folderName]
        if (folder != null) {
            return folder.softwares.filter { softwares.containsKey(it) }.map { softwares[it]!! }
        }
        return emptyList()
    }

    fun getSoftwaresByName(name: String): List<VirtualSoftware> {
        val list = mutableListOf<VirtualSoftware>()
        for (value in softwares.values) {
            if (value.fullName == name) {
                list.add(value)
            }
        }
        return list
    }

    fun getSoftwaresByExtension(extension: String): List<VirtualSoftware> {
        return softwares.values.filter { it.extension == extension }
    }

    fun getSoftwaresByExtensionAndVersion(extension: String, version: Double): List<VirtualSoftware> {
        return softwares.values.filter {
            it.extension == extension && it.has<VersionedComponent>() && it.component<VersionedComponent>().version == version
        }
    }

    fun getSoftwareByNameAndVersion(name: String, version: Double): List<VirtualSoftware> {
        val list = mutableListOf<VirtualSoftware>()
        for (value in softwares.values) {
            if (value.fullName == name && value.has<VersionedComponent>() && value.component<VersionedComponent>().version == version) {
                list.add(value)
            }
        }
        return list
    }

    override suspend fun onTick(source: VirtualMachine) {
        // A seeker starting or stopping changes what this machine sees, here and where it is connected.
        val seeker = source.runningVersion("skr")
        if (seeker != reportedSeeker) {
            reportedSeeker = seeker
            markDirty()
            val connected = source.connectedMachine
            if (connected != null && connected.has<HardDriveComponent>()) {
                connected.component<HardDriveComponent>().markDirty()
            }
        }
        if (isDirty) {
            source.systemOutput.emit(SystemSoftwareAlert(source, this))
            isDirty = false
        }
    }

    fun markDirty() {
        isDirty = true
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("upgrades", upgrades.save())
            if (powerConsumption !== PoweredComponent.NO_POWER) {
                put("power_used", powerConsumption.save())
            }
            putJsonArray("softwares") {
                softwares.values.forEach {
                    add(it.saveComponents())
                }
            }
            put("folders", buildJsonArray {
                folders.forEach { (name, comp) ->
                    add(buildJsonObject {
                        put("folderName", name)
                        put("softwares", comp.save())
                    })
                }
            })
        }
    }

    override fun load(json: JsonObject) {
        if (json.containsKey("upgrades")) {
            upgrades.load(json["upgrades"]!!.jsonObject)
        }
        if (json.containsKey("power_used")) {
            powerConsumption.load(json["power_used"]!!.jsonObject)
        }
        if (json.containsKey("softwares")) {
            val comps = json["softwares"]?.jsonArray ?: JsonArray(emptyList())
            for (comp in comps) {
                val software = comp.jsonObject
                if (software.containsKey("name")) {
                    val soft = software()
                    soft.loadComponents(software)
                    addSoftware(soft)
                }
            }
        }
        if (json.containsKey("folders")) {
            val folders = json["folders"]!!.jsonArray
            for (folder in folders) {
                val obj = folder.jsonObject
                val name = obj["folderName"]!!.jsonPrimitive.content
                if (obj.containsKey("softwares")) {
                    val fc = FolderComponent()
                    fc.load(obj["softwares"]!!.jsonObject)
                    this.folders[name] = fc
                } else {
                    this.folders[name] = FolderComponent()
                }
            }
        }
    }

    companion object : ComponentFactory<HardDriveComponent> {
        override fun create(): HardDriveComponent {
            return HardDriveComponent()
        }

        fun List<VirtualSoftware>.best(): VirtualSoftware? {
            return filter { it.has<VersionedComponent>() }
                .maxByOrNull { it.component<VersionedComponent>().version }
        }
    }
}