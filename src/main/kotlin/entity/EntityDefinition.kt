package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.truncate

/** A set of components, by name, in name order, each as its file writes it. */
typealias ComponentGroup = List<Pair<String, JsonElement>>

/** A property's value: a number, with bools 0 and 1, or an enum's place among its values. */
sealed interface PropValue {
    data class Number(val value: Float) : PropValue
    data class Enum(val index: Int) : PropValue
}

enum class PropertyKind { INT, FLOAT, BOOL, ENUM }

/** One of the description's `properties`. */
data class Property(
    val name: String,
    val kind: PropertyKind,
    val range: ClosedFloatingPointRange<Float>,
    val values: List<String>,
    val clientSync: Boolean,
    val default: PropValue,
    /** A Molang default, worked out as each entity is made. */
    val defaultExpression: String? = null,
) {
    fun enumIndex(name: String): Int? = values.indexOf(name).takeIf { it >= 0 }

    /** [value] made to fit, as the game's `set_property` does: ints truncated, bools anything but 0, and an enum one of its names. */
    fun convert(value: MolangValue): PropValue? = when {
        kind == PropertyKind.ENUM -> (value as? MolangValue.Text)?.let { enumIndex(it.text) }?.let { PropValue.Enum(it) }
        value is MolangValue.Text -> null
        kind == PropertyKind.INT -> PropValue.Number(truncate(value.number))
        kind == PropertyKind.FLOAT -> PropValue.Number(value.number)
        else -> PropValue.Number(if (value.number != 0f) 1f else 0f)
    }

    companion object {
        /** A property as the game checks it: a namespaced name, a known type, a default, a range for numbers, and two to sixteen values for an enum. */
        fun parse(name: String, value: JsonElement): Property? {
            val colon = name.indexOf(':')
            if (colon <= 0 || colon == name.length - 1) return null
            val kind = when (value.obj?.get("type").text) {
                "int" -> PropertyKind.INT
                "float" -> PropertyKind.FLOAT
                "bool" -> PropertyKind.BOOL
                "enum" -> PropertyKind.ENUM
                else -> return null
            }
            val description = value.obj ?: return null
            val default = description["default"]?.takeIf { it !is kotlinx.serialization.json.JsonNull } ?: return null
            val numeric = kind == PropertyKind.INT || kind == PropertyKind.FLOAT
            val range = if (numeric) {
                val bounds = description["range"].list?.takeIf { it.size == 2 } ?: return null
                val low = bounds[0].number?.toFloat() ?: return null
                val high = bounds[1].number?.toFloat() ?: return null
                if (high < low) return null
                low..high
            } else {
                0f..1f
            }
            val values = if (kind == PropertyKind.ENUM) {
                val names = description["values"].list?.map { it.text ?: return null } ?: return null
                if (names.size !in 2..16) return null
                names
            } else {
                emptyList()
            }
            val property = Property(name, kind, range, values, description["client_sync"].bool ?: false, PropValue.Number(range.start))
            default.text?.let { text ->
                val index = property.enumIndex(text)
                return when {
                    index != null -> property.copy(default = PropValue.Enum(index))
                    kind == PropertyKind.ENUM -> property.copy(default = PropValue.Enum(0), defaultExpression = text)
                    else -> property.copy(defaultExpression = text)
                }
            }
            default.bool?.let { return if (kind == PropertyKind.BOOL) property.copy(default = PropValue.Number(if (it) 1f else 0f)) else null }
            default.number?.let { number ->
                if (!numeric) return null
                val held = if (kind == PropertyKind.INT) truncate(number.toFloat()) else number.toFloat()
                return property.copy(default = PropValue.Number(held.coerceIn(range)))
            }
            return null
        }
    }
}

/** One of `description.entity_version.upgrades`, with the event of its name in the file's `upgrades`, which brings an older saved entity up to [version]. */
data class Upgrade(val version: Int, val name: String, val event: EntityEvent)

/**
 * One of the game's entity files, a `minecraft:entity`, from the game or a
 * behaviour pack, read once and shared by every entity of its kind: its
 * components, the component groups its events add and remove, its events,
 * and its properties. Components stay as their file writes them here, and
 * what each means is Kore's to give them. One entity's own groups and
 * property values are its [EntityState].
 */
data class EntityDefinition(
    val identifier: String,
    val spawnCategory: String = "",
    /** The vanilla entity whose behaviour a pack's is made from. */
    val runtimeIdentifier: String? = null,
    val spawnable: Boolean = false,
    val summonable: Boolean = false,
    /** In name order, as the game reads them. */
    val properties: List<Property> = emptyList(),
    /** What every entity of the kind starts with. */
    val components: ComponentGroup = emptyList(),
    /** The groups events add and remove, in name order. */
    val groups: List<Pair<String, ComponentGroup>> = emptyList(),
    /** In name order. */
    val events: List<Pair<String, EntityEvent>> = emptyList(),
    /** What an older saved entity runs as it loads, by the version each brings it to. */
    val upgrades: List<Upgrade> = emptyList(),
    /** `description.animations`: each short name, and the animation or controller it stands for. */
    val animations: List<Pair<String, String>> = emptyList(),
    /** `description.scripts.animate`: the animations an entity of the kind plays, by short name, each with its condition. */
    val animate: List<Pair<String, Molang?>> = emptyList(),
) {
    /**
     * Whether it's a monster, which peaceful keeps out: `monster` is among
     * its families, those every entity of the kind has or those a group
     * gives, as a zombie villager's come with its age.
     */
    val hostile: Boolean by lazy {
        (listOf(components) + groups.map { it.second }).any { group ->
            group.any { (name, value) -> name == "minecraft:type_family" && "monster" in value.obj?.get("family").strings() }
        }
    }

    private val groupIndex = groups.withIndex().associate { (i, group) -> group.first to i }
    private val eventIndex = events.toMap()
    private val propertyIndex = properties.withIndex().associate { (i, property) -> property.name to i }
    private val componentIndex = components.toMap()

    /** The traits of each stack of component groups, worked out once and shared, as every cow with the same groups is the same. */
    private val traitsByGroups = ConcurrentHashMap<List<Pair<Int, Boolean>>, Traits>()

    /** What an entity of the kind in [state] is, from its components. */
    fun traits(state: EntityState): Traits = traitsByGroups.getOrPut(state.groups.toList()) { Traits.of(state.components(this) + classComponents) }

    /** What its class adds of its own, as the fish's follow-flock goal. */
    private val classComponents: List<Pair<String, kotlinx.serialization.json.JsonElement>> = (followFlockGoal(identifier)?.let { (priority, speed) ->
        listOf("minecraft:behavior.follow_flock" to kotlinx.serialization.json.buildJsonObject {
            put("priority", kotlinx.serialization.json.JsonPrimitive(priority))
            put("speed", kotlinx.serialization.json.JsonPrimitive(speed))
        })
    } ?: emptyList()) +
        // The dolphin's file names no movement.* component, but its class steers it with the dolphin's own.
        listOfNotNull(("minecraft:movement.dolphin" to kotlinx.serialization.json.JsonObject(emptyMap())).takeIf { identifier == "minecraft:dolphin" })

    /** The version an entity of the kind is saved at once every upgrade has run. */
    val version: Int get() = upgrades.lastOrNull()?.version ?: 0

    fun group(name: String): Int? = groupIndex[name]

    fun event(name: String): EntityEvent? = eventIndex[name]

    fun property(name: String): Int? = propertyIndex[name]

    /** A component every entity of the kind starts with, before any group. */
    fun component(name: String): JsonElement? = componentIndex[name]

    companion object {
        /** The event an entity the world spawns runs. */
        const val SPAWNED = "minecraft:entity_spawned"

        /** The event an entity another turned into runs. */
        const val TRANSFORMED = "minecraft:entity_transformed"

        /** The event a bred entity, or one from a spawn egg used on its parent, runs. */
        const val BORN = "minecraft:entity_born"

        /** The oldest `format_version` whose `upgrades` the game takes: it ignored them in 1.26.20 and every one before. */
        private val UPGRADES_SINCE = listOf(1, 26, 30)

        /**
         * Reads one entity file. Only a file with no `minecraft:entity` or no
         * identifier fails, with why, and what the game skips is skipped.
         */
        fun parse(file: JsonElement): Result<EntityDefinition> {
            val entity = file.obj?.get("minecraft:entity").obj ?: return Result.failure(IllegalArgumentException("no minecraft:entity"))
            val description = entity["description"].obj ?: return Result.failure(IllegalArgumentException("no description"))
            val identifier = description["identifier"].text?.takeIf { it.isNotEmpty() }?.lowercase()
                ?: return Result.failure(IllegalArgumentException("no identifier"))
            val upgrades = if (compareVersions(formatVersion(file), UPGRADES_SINCE) >= 0) upgrades(description, entity["upgrades"].obj) else emptyList()
            return Result.success(
                EntityDefinition(
                    identifier = identifier,
                    spawnCategory = description["spawn_category"].text ?: "",
                    runtimeIdentifier = description["runtime_identifier"].text?.lowercase(),
                    spawnable = description["is_spawnable"].bool ?: false,
                    summonable = description["is_summonable"].bool ?: false,
                    properties = description["properties"].obj.orEmpty().mapNotNull { (name, value) -> Property.parse(name, value) }.sortedBy { it.name },
                    components = sortedGroup(entity["components"]),
                    groups = entity["component_groups"].obj.orEmpty().map { (name, group) -> name to sortedGroup(group) }.sortedBy { it.first },
                    events = entity["events"].obj.orEmpty().map { (name, event) -> name to EntityEvent.parse(event) }.sortedBy { it.first },
                    upgrades = upgrades,
                    animations = description["animations"].obj.orEmpty().mapNotNull { (short, full) -> full.text?.let { short to it } },
                    animate = namedConditions(description["scripts"].obj?.get("animate")),
                ),
            )
        }

        private fun JsonObject?.orEmpty(): Map<String, JsonElement> = this ?: emptyMap()

        private fun sortedGroup(value: JsonElement?): ComponentGroup = value.obj.orEmpty().toList().sortedBy { it.first }

        private fun formatVersion(file: JsonElement): List<Int> {
            val parts = file.obj?.get("format_version").text.orEmpty().split('.').map { it.toIntOrNull() ?: 0 }
            return List(3) { parts.getOrElse(it) { 0 } }
        }

        private fun compareVersions(a: List<Int>, b: List<Int>): Int =
            a.zip(b).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x.compareTo(y) } ?: 0

        /**
         * The upgrades in order, or none when the list breaks the game's
         * rules: each an object with a whole `upgrade_to` above 0 and a
         * name, numbered 1, 2, 3 and on as listed.
         */
        private fun upgrades(description: JsonObject, events: JsonObject?): List<Upgrade> {
            val list = description["entity_version"].obj?.get("upgrades").list ?: return emptyList()
            return list.mapIndexed { index, entry ->
                val version = entry.obj?.get("upgrade_to").whole?.takeIf { it > 0 }
                val name = entry.obj?.get("name").text?.takeIf { it.isNotEmpty() }
                if (version == null || name == null || version != index + 1L) return emptyList()
                Upgrade(version.toInt(), name, EntityEvent.parse(events?.get(name)))
            }
        }

        /** `scripts.animate`: names alone, or objects of names and their conditions. */
        private fun namedConditions(value: JsonElement?): List<Pair<String, Molang?>> = value.list.orEmpty().flatMap { entry ->
            entry.text?.let { return@flatMap listOf(it to null) }
            entry.obj.orEmpty().map { (name, condition) ->
                name to (condition.text?.let { Molang.parse(it) } ?: condition.number?.let { Molang.constant(it.toFloat()) })
            }
        }
    }
}
