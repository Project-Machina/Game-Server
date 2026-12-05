package com.server.engine.game.components.managers

import com.server.engine.game.components.Component
import com.server.engine.game.components.ComponentManager
import com.server.engine.game.components.addComponents
import com.server.engine.game.components.loadSavedComponents
import kotlinx.serialization.json.*
import kotlin.reflect.KClass

open class SimpleComponentManager : ComponentManager<Component> {

    private val _components = mutableMapOf<KClass<out Component>, Component>()
    val components: Map<KClass<out Component>, Component> = _components

    override fun addComponent(component: Component): ComponentManager<Component> {
        _components.putIfAbsent(component::class, component)
        return this
    }

    override fun removeComponent(kclass: KClass<out Component>): ComponentManager<Component> {
        _components.remove(kclass)
        return this
    }

    override fun hasComponent(kclass: KClass<out Component>): Boolean {
        return _components.containsKey(kclass)
    }

    override fun putComponent(component: Component): ComponentManager<Component> {
        _components[component::class] = component
        return this
    }

    override fun addSingletonComponent(
        kclass: KClass<out Component>,
        component: Component
    ): ComponentManager<Component> {
        _components[kclass] = component
        return this
    }

    override fun saveComponents(): JsonObject {
        return buildJsonObject {
            putJsonArray("components") { addComponents(components.values) }
        }
    }

    override fun loadComponents(json: JsonObject) {
        loadSavedComponents<Component>(json) { putComponent(it) }
    }

    companion object {
        inline fun <reified C : Component> SimpleComponentManager.component() = components[C::class] as C
        inline fun <reified C : Component> SimpleComponentManager.has() = hasComponent(C::class)
        inline fun <reified C: Component> SimpleComponentManager.with(comp: C, init: C.() -> Unit = {}) = apply {
            init(comp)
            addComponent(comp)
        }
    }
}