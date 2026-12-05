package com.server.engine.game.components

import com.server.engine.utilities.get
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.koin.core.qualifier.named
import java.util.logging.Logger
import kotlin.reflect.KClass

private val codecLog = Logger.getLogger("com.server.engine.game.components")

/** Writes the persistent components in the on-disk component-list format. */
fun JsonArrayBuilder.addComponents(components: Collection<Component>) {
    components.filter { it.persistent }.forEach {
        add(buildJsonObject {
            put("compType", it::class.simpleName)
            put("attributes", it.save())
        })
    }
}

/** A saved component type that has no factory: loading it is impossible and saving would lose it forever. */
class MissingComponentFactoryException(type: String) :
    IllegalStateException("Saved component '$type' has no registered factory.")

/**
 * Builds each saved component through its registered factory and hands it to [replace], so a loaded
 * value takes the place of the default `init()` created rather than being dropped beside it.
 * A saved type with no factory fails loudly: saving would silently lose that component forever.
 *
 * @return the component type names the file contained.
 */
inline fun <reified C : Component> loadSavedComponents(json: JsonObject, replace: (C) -> Unit): Set<String> {
    val savedTypes = mutableSetOf<String>()
    if (!json.containsKey("components")) return savedTypes
    for (comp in json["components"]?.jsonArray ?: JsonArray(emptyList())) {
        val obj = comp.jsonObject
        if (!obj.containsKey("compType") || !obj.containsKey("attributes")) continue
        val type = obj["compType"]!!.jsonPrimitive.content
        savedTypes.add(type)
        val factory: ComponentFactory<out C> = try {
            get(named(type))
        } catch (e: Exception) {
            throw MissingComponentFactoryException(type)
        }
        val component = factory.create()
        component.load(obj["attributes"]!!.jsonObject)
        replace(component)
    }
    return savedTypes
}

/** Drops the defaults that the loaded file did not carry: the machine changed after it was created. */
fun <C : Component> dropUnsaved(components: MutableMap<KClass<*>, C>, savedTypes: Set<String>) {
    val dropped = components.values.filter { it.persistent && it::class.simpleName !in savedTypes }
        .mapNotNull { it::class.simpleName }
    if (dropped.isNotEmpty()) {
        codecLog.info("Load dropped components the saved data does not carry: $dropped")
    }
    val droppedTypes = dropped.toSet()
    components.entries.removeAll { (_, comp) -> comp.persistent && comp::class.simpleName in droppedTypes }
}
