package com.server.engine.game.entity.vms.software

import com.server.engine.game.components.ComponentManager
import com.server.engine.game.components.addComponents
import com.server.engine.game.components.loadSavedComponents
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.has
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import kotlinx.serialization.json.*
import java.util.*
import kotlin.reflect.KClass

class VirtualSoftware(name: String, extension: String) : ComponentManager<SoftwareComponent> {

    private val _components = mutableMapOf<KClass<*>, SoftwareComponent>()
    val components: Map<KClass<*>, SoftwareComponent> = _components

    var name: String = name
        private set
    var extension: String = extension
        private set

    /** Stable identity for the life of this copy on disk; only a load of an id'd save replaces it. */
    var id: String = UUID.randomUUID().toString()
        private set

    val fullName: String get() = "$name.$extension"

    val size: Long get() = components.values.sumOf { it.size }

    /** Content fingerprint: two copies of the same file share it even though their ids differ. */
    fun contentId(): String {
        val builder = StringBuilder()
        builder
            .append(name)
            .append(".")
            .append(extension)
            .append(":")
            .append(components.values.filter { it.id != "null" }.map { it.id }.joinToString(":") { it })
        return UUID.nameUUIDFromBytes(builder.toString().toByteArray()).toString()
    }

    fun copy() : VirtualSoftware {
        val soft = VirtualSoftware(name, extension)
        for (component in components) {
            if(component.value.copy) {
               soft.addComponent(component.value.copy())
            }
        }
        return soft
    }

    override fun saveComponents(): JsonObject {
        return buildJsonObject {
            put("id", id)
            put("name", name)
            put("extension", extension)
            putJsonArray("components") { addComponents(_components.values) }
        }
    }

    override fun loadComponents(json: JsonObject) {
        // Old saves have no id; they get a fresh UUID once and keep it from then on.
        if (json.containsKey("id")) {
            runCatching { UUID.fromString(json["id"]!!.jsonPrimitive.content) }
                .onSuccess { id = it.toString() }
        }
        if (json.containsKey("name")) {
            name = json["name"]?.jsonPrimitive?.content ?: ""
        }
        if (json.containsKey("extension")) {
            extension = json["extension"]?.jsonPrimitive?.content ?: ""
        }
        if (name.isNotBlank() && extension.isNotBlank()) {
            loadSavedComponents<SoftwareComponent>(json) { putComponent(it) }
        }
    }

    override fun addComponent(component: SoftwareComponent): ComponentManager<SoftwareComponent> {
        _components.putIfAbsent(component::class, component)
        return this
    }

    override fun removeComponent(kclass: KClass<out SoftwareComponent>): ComponentManager<SoftwareComponent> {
        _components.remove(kclass)
        return this
    }

    override fun hasComponent(kclass: KClass<out SoftwareComponent>): Boolean {
        return _components.containsKey(kclass)
    }

    companion object {

        val NULL_SOFTWARE = VirtualSoftware("null", "null")

        inline fun <reified C : SoftwareComponent> VirtualSoftware.with(comp: C) = apply {
            addComponent(comp)
        }

        inline fun<reified  C: SoftwareComponent> VirtualSoftware.replace(comp: C, block : C.() -> Unit = {}) {
            block(comp)
            putComponent(comp)
        }

        inline fun <reified C : SoftwareComponent> VirtualSoftware.has(): Boolean = hasComponent(C::class)
        inline fun <reified C : SoftwareComponent> VirtualSoftware.component() : C {
            return components[C::class] as C
        }

    }

    override fun putComponent(component: SoftwareComponent): ComponentManager<SoftwareComponent> {
        _components[component::class] = component
        return this
    }

    override fun addSingletonComponent(
        kclass: KClass<out SoftwareComponent>,
        component: SoftwareComponent
    ): ComponentManager<SoftwareComponent> {
        _components[kclass] = component
        return this
    }
}