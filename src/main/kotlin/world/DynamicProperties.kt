package org.koremc.world

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import org.cloudburstmc.nbt.NbtMap

/**
 * What plugins keep on the world, a player or an item, as Script API's
 * dynamic properties: values by their keys, each plugin's apart from the
 * others', by its ID. A value is true or false, a number, text, or a vector,
 * `{ x, y, z }`, as JSON has it.
 */
class DynamicProperties {
    private val byPlugin = LinkedHashMap<String, LinkedHashMap<String, JsonElement>>()

    /** Whether any changed since the world was last saved. */
    var unsaved = false

    val isEmpty: Boolean get() = byPlugin.isEmpty()

    /** The plugins that keep any, by their IDs. */
    val plugins: Set<String> get() = byPlugin.keys

    /** What [plugin] keeps, by key, in the order it first set each. */
    operator fun get(plugin: String): Map<String, JsonElement> = byPlugin[plugin].orEmpty()

    /** Keeps [value] as [plugin]'s [key], or with null, takes it away. */
    fun set(plugin: String, key: String, value: JsonElement?) {
        if (value == null) {
            val kept = byPlugin[plugin] ?: return
            if (kept.remove(key) == null) return
            if (kept.isEmpty()) byPlugin.remove(plugin)
        } else {
            byPlugin.getOrPut(plugin, ::LinkedHashMap)[key] = value
        }
        unsaved = true
    }

    /** Puts [values] in place of everything [plugin] kept. */
    fun replace(plugin: String, values: Map<String, JsonElement>) {
        if (values.isEmpty()) byPlugin.remove(plugin) else byPlugin[plugin] = LinkedHashMap(values)
        unsaved = true
    }

    /** Takes away everything [plugin] kept. */
    fun clear(plugin: String) {
        if (byPlugin.remove(plugin) != null) unsaved = true
    }

    /** Takes away what every plugin kept. */
    fun clearAll() {
        if (byPlugin.isEmpty()) return
        byPlugin.clear()
        unsaved = true
    }

    fun copy(): DynamicProperties = DynamicProperties().also { copy -> byPlugin.forEach { (plugin, values) -> copy.byPlugin[plugin] = LinkedHashMap(values) } }

    /** Each plugin's values as NBT, under its ID: true or false as a byte, a number as a double, text as a string, and a vector as x, y and z. */
    fun toNbt(): NbtMap = NbtMap.builder().apply {
        for ((plugin, values) in byPlugin) {
            putCompound(plugin, NbtMap.builder().apply { for ((key, value) in values) valueToNbt(value)?.let { put(key, it) } }.build())
        }
    }.build()

    override fun equals(other: Any?) = other is DynamicProperties && other.byPlugin == byPlugin

    override fun hashCode() = byPlugin.hashCode()

    companion object {
        /** What [toNbt] wrote, but any value it couldn't have. */
        fun fromNbt(tag: NbtMap): DynamicProperties = DynamicProperties().also { read ->
            for ((plugin, values) in tag) {
                val kept = (values as? NbtMap)?.mapNotNull { (key, value) -> valueFromNbt(value)?.let { key to it } }?.toMap().orEmpty()
                if (kept.isNotEmpty()) read.byPlugin[plugin] = LinkedHashMap(kept)
            }
        }

        private fun valueToNbt(value: JsonElement): Any? = when {
            value is JsonObject -> {
                val (x, y, z) = listOf("x", "y", "z").map { (value[it] as? JsonPrimitive)?.doubleOrNull ?: return null }
                NbtMap.builder().putDouble("x", x).putDouble("y", y).putDouble("z", z).build()
            }
            value !is JsonPrimitive -> null
            value.isString -> value.content
            value.booleanOrNull != null -> (if (value.booleanOrNull == true) 1 else 0).toByte()
            else -> value.doubleOrNull
        }

        private fun valueFromNbt(value: Any?): JsonElement? = when (value) {
            is Byte -> JsonPrimitive(value.toInt() != 0)
            is Number -> JsonPrimitive(value.toDouble())
            is String -> JsonPrimitive(value)
            is NbtMap -> {
                val (x, y, z) = listOf("x", "y", "z").map { (value[it] as? Number)?.toDouble() ?: return null }
                buildJsonObject {
                    put("x", x)
                    put("y", y)
                    put("z", z)
                }
            }
            else -> null
        }
    }
}
