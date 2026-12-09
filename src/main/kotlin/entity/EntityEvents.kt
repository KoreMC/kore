package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * What running an event needs from the server: its filter tests, Molang
 * and chance, and the responses and triggers Kore carries out itself.
 */
interface EventHost : Tester, MolangContext {
    /** A response other than `set_property`, like `queue_command` or `play_sound`. */
    fun respond(response: Response) {}

    /** A trigger aimed at another entity or a block. */
    fun trigger(trigger: Trigger) {}
}

/** An event a component or event fires: its name, who it goes to, and when. */
data class Trigger(val event: String, val target: Subject = Subject.SELF, val filters: Filter? = null) {
    fun passes(tester: Tester) = filters?.eval(tester) ?: true

    companion object {
        /** A trigger as components write it: an event's name, or `{event, target, filters}`. */
        fun parse(value: JsonElement?): Trigger? {
            value.text?.let { return if (it.isEmpty()) null else Trigger(it) }
            val trigger = value.obj ?: return null
            val event = trigger["event"].text?.takeIf { it.isNotEmpty() } ?: return null
            return Trigger(event, Subject.parse(trigger["target"]) ?: Subject.SELF, Filter.of(trigger["filters"]))
        }
    }
}

/** A response other than adding, removing and triggering, as written: `set_property`, `queue_command` and the rest. */
data class Response(val name: String, val data: JsonElement)

/**
 * An event, or a node of one, as the game reads them: a `randomize`,
 * `sequence` or `first_valid` of nodes, or a leaf that adds and removes
 * component groups, sets properties and fires a trigger.
 */
data class EntityEvent(
    val weight: Float = 1f,
    val filters: Filter? = null,
    val kind: Kind = Kind.NOTHING,
    val children: List<EntityEvent> = emptyList(),
    val add: List<String> = emptyList(),
    val remove: List<String> = emptyList(),
    val trigger: Trigger? = null,
    val responses: List<Response> = emptyList(),
) {
    enum class Kind {
        LEAF, SEQUENCE, RANDOMIZE, FIRST_VALID,

        /** An empty list, which does nothing. */
        NOTHING,
    }

    fun passes(host: EventHost) = filters?.eval(host) ?: true

    /**
     * Adds the leaves the event runs to [out], in order. A sequence checks
     * every child's filters before any runs, and a randomize picks one
     * child by weight among those that pass.
     */
    fun leaves(host: EventHost, out: MutableList<EntityEvent>) {
        var node = this
        while (node.kind == Kind.FIRST_VALID) node = node.children.find { it.passes(host) } ?: return
        when (node.kind) {
            Kind.LEAF -> out += node
            Kind.SEQUENCE -> node.children.filter { it.passes(host) }.forEach { it.leaves(host, out) }
            Kind.RANDOMIZE -> {
                val passing = node.children.filter { it.passes(host) }
                var roll = host.random.nextFloat() * passing.sumOf { it.weight.toDouble() }.toFloat()
                for (child in passing) {
                    if (child.weight >= roll) return child.leaves(host, out)
                    roll -= child.weight
                }
            }
            Kind.FIRST_VALID, Kind.NOTHING -> {}
        }
    }

    companion object {
        private val NODE_MEMBERS = setOf("weight", "filters", "randomize", "sequence", "first_valid", "trigger", "add", "remove")

        /** A node as the game reads it: `randomize`, then `sequence`, then `first_valid` win over the rest, and only a node with none of them is a leaf. */
        fun parse(value: JsonElement?): EntityEvent {
            val node = value.obj ?: return EntityEvent()
            val weight = node["weight"].number?.let { kotlin.math.abs(it).toFloat() } ?: 1f
            val filters = Filter.of(node["filters"])
            for ((name, kind) in listOf("randomize" to Kind.RANDOMIZE, "sequence" to Kind.SEQUENCE, "first_valid" to Kind.FIRST_VALID)) {
                val children = node[name] ?: continue
                val parsed = children.list.orEmpty().filterIsInstance<JsonObject>().map { parse(it) }.filter { it.kind != Kind.NOTHING }
                return EntityEvent(weight, filters, if (parsed.isEmpty()) Kind.NOTHING else kind, parsed)
            }
            return EntityEvent(
                weight = weight,
                filters = filters,
                kind = Kind.LEAF,
                add = groupList(node["add"]),
                remove = groupList(node["remove"]),
                trigger = Trigger.parse(node["trigger"]),
                responses = node.keys.filter { it !in NODE_MEMBERS }.sorted().map { Response(it, node.getValue(it)) },
            )
        }

        /** An add or remove's `component_groups`: one name, or a list, up to the first that isn't a name. */
        private fun groupList(value: JsonElement?): List<String> {
            val groups = value.obj?.get("component_groups") ?: return emptyList()
            groups.text?.let { return listOf(it) }
            return groups.list?.asSequence()?.map { it.text }?.takeWhile { it != null }?.filterNotNull()?.toList().orEmpty()
        }
    }
}
