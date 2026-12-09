package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The deepest a chain of events goes through their triggers. */
private const val MAX_CHAIN = 16

/** An upgrade that ran: its name, the groups it added and removed, and the events its leaves name. */
data class Upgraded(val name: String, val added: List<String>, val removed: List<String>, val triggers: List<String>)

/**
 * One entity's own part of its [EntityDefinition], as the game keeps it:
 * the component groups added and removed since its base components, which
 * fold into the components it has, and its property values.
 */
class EntityState(definition: EntityDefinition) {
    /** Each group added, true, or removed, false, after the base, by its place in the definition. */
    private val steps = mutableListOf<Pair<Int, Boolean>>()

    private val props = definition.properties.map { it.default }.toMutableList()

    /**
     * `set_property` values waiting for the entity's next tick, as the
     * game's land after the event: a filter later in the same event still
     * reads the old value.
     */
    private val pending = mutableListOf<Pair<Int, PropValue>>()

    private var changed = true

    /** The property values those around were last sent. */
    private var sent: List<PropValue> = emptyList()

    /** The definition's version the entity was saved at, 0 for none. */
    var version = definition.version

    val groups: List<Pair<Int, Boolean>> get() = steps

    val properties: List<PropValue> get() = props

    /**
     * Runs the upgrades past the saved version, in order, bringing the
     * entity to the latest. A leaf's groups and responses take effect, but
     * its trigger is only named: the game's upgrades don't run them.
     */
    fun upgrade(definition: EntityDefinition, host: EventHost): List<Upgraded> {
        val from = version
        version = definition.version
        return definition.upgrades.filter { it.version > from }.map { upgrade ->
            val leaves = mutableListOf<EntityEvent>()
            if (upgrade.event.passes(host)) upgrade.event.leaves(host, leaves)
            apply(definition, leaves, host)
            Upgraded(
                upgrade.name,
                leaves.flatMap { it.add },
                leaves.flatMap { it.remove },
                leaves.mapNotNull { it.trigger?.event },
            )
        }
    }

    /** Each leaf's removes, then its adds, then its responses. */
    private fun apply(definition: EntityDefinition, leaves: List<EntityEvent>, host: EventHost) {
        for (leaf in leaves) {
            for (group in leaf.remove) push(definition, group, added = false)
            for (group in leaf.add) push(definition, group, added = true)
            for (response in leaf.responses) {
                if (response.name == "set_property") setProperties(definition, response.data, host) else host.respond(response)
            }
        }
    }

    /** Lands the properties events set since the last tick. */
    fun settle() {
        for ((index, value) in pending) if (index in props.indices) props[index] = value
        pending.clear()
    }

    /** Works out the Molang defaults and runs the [event] a new entity runs, if any. */
    fun init(definition: EntityDefinition, event: String?, host: EventHost) {
        definition.properties.forEachIndexed { i, property ->
            val source = property.defaultExpression ?: return@forEachIndexed
            Molang.parse(source)?.eval(host)?.let { property.convert(it) }?.let { props[i] = it }
        }
        if (event != null) execute(definition, event, host)
        // A new entity is sent as its spawn event left it.
        settle()
        sent = props.toList()
    }

    /** Whether its groups changed since this was last asked. */
    fun takeChanged(): Boolean = changed.also { changed = false }

    /** Adds or removes the group called [name], as an event's add and remove do. A group the file doesn't have does nothing. */
    fun push(definition: EntityDefinition, name: String, added: Boolean) {
        val group = definition.group(name) ?: return
        steps += group to added
        prune(definition)
        changed = true
    }

    /** Whether the group called [name] was last added rather than removed. */
    fun hasGroup(definition: EntityDefinition, name: String): Boolean {
        val group = definition.group(name) ?: return false
        return steps.lastOrNull { it.first == group }?.second == true
    }

    /**
     * Drops the steps a later one makes pointless, as the game does. The
     * first step is never dropped, nor compared against, as the game keeps
     * the base and the first after it.
     */
    private fun prune(definition: EntityDefinition) {
        fun names(step: Pair<Int, Boolean>) = definition.groups[step.first].second.map { it.first }
        fun shares(a: Pair<Int, Boolean>, b: Pair<Int, Boolean>) = names(a).any { it in names(b) }
        if (steps.size <= 1) return
        var i = steps.size - 1
        while (i > 1) {
            i--
            val covered = names(steps[i]).all { name -> steps.subList(i + 1, steps.size).any { name in names(it) } }
            if (covered) steps.removeAt(i)
        }
        i = steps.size
        while (i > 2) {
            i--
            val step = steps[i]
            if (step.second || steps.subList(0, i).any { shares(step, it) }) continue
            steps.removeAt(i)
        }
    }

    /** Puts back the groups after the base, as loading a save does. */
    fun restoreGroups(groups: List<Pair<Int, Boolean>>) {
        steps.clear()
        steps += groups
        changed = true
    }

    /**
     * The components the entity has: the base, then each step, an added
     * group's components taking the place of those of the same name where
     * they stand, and a removed group's taken away.
     */
    fun components(definition: EntityDefinition): List<Pair<String, JsonElement>> {
        val out = mutableListOf<Pair<String, JsonElement>>()
        val layers = sequenceOf(definition.components to true) + steps.asSequence().map { (group, added) -> definition.groups[group].second to added }
        for ((group, added) in layers) {
            for ((name, value) in group) {
                val at = out.indexOfFirst { it.first == name }
                when {
                    added && at >= 0 -> out[at] = name to value
                    added -> out += name to value
                    at >= 0 -> out.removeAt(at)
                }
            }
        }
        return out
    }

    fun property(definition: EntityDefinition, name: String): PropValue? = definition.property(name)?.let { props.getOrNull(it) }

    /** Whether its properties changed since those around were last sent them. */
    fun takePropertiesChanged(): Boolean {
        if (sent == props) return false
        sent = props.toList()
        return true
    }

    fun setProperty(index: Int, value: PropValue) {
        if (index in props.indices) props[index] = value
    }

    /** Runs the event called [event]. False when the file has no such event, or it would loop. */
    fun execute(definition: EntityDefinition, event: String, host: EventHost): Boolean = run(definition, event, host, mutableListOf())

    private fun run(definition: EntityDefinition, name: String, host: EventHost, chain: MutableList<String>): Boolean {
        if (name in chain || chain.size >= MAX_CHAIN) return false
        chain += name
        val event = definition.event(name) ?: return false
        val leaves = mutableListOf<EntityEvent>()
        if (event.passes(host)) event.leaves(host, leaves)
        apply(definition, leaves, host)
        for (leaf in leaves) {
            val trigger = leaf.trigger ?: continue
            if (!trigger.passes(host)) continue
            if (trigger.target == Subject.SELF) run(definition, trigger.event, host, chain) else host.trigger(trigger)
        }
        return true
    }

    /** `set_property`: bools and numbers as they are, an enum's value by name, and other text as Molang. */
    private fun setProperties(definition: EntityDefinition, data: JsonElement, host: EventHost) {
        val values = data as? JsonObject ?: return
        for (name in values.keys.sorted()) {
            val index = definition.property(name) ?: continue
            val property = definition.properties[index]
            val written = values.getValue(name) as? JsonPrimitive ?: continue
            val value = when {
                written.bool != null -> MolangValue.Number(if (written.bool == true) 1f else 0f)
                written.number != null -> MolangValue.Number(written.number!!.toFloat())
                written.isString && property.kind == PropertyKind.ENUM && property.enumIndex(written.content) != null -> MolangValue.Text(written.content)
                written.isString -> Molang.parse(written.content)?.eval(host) ?: continue
                else -> continue
            }
            property.convert(value)?.let { pending += index to it }
        }
    }
}
