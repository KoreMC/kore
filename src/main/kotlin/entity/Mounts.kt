package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * `minecraft:tamemount`, taming by riding, after Basalt and the game's
 * MountTamingComponent: the temper a new mount draws between [minTemper]
 * and [maxTemper], what each try that throws its rider adds to it, the
 * items that raise it when fed, those it refuses, and the event taming it
 * runs.
 */
data class Tamemount(
    val minTemper: Int,
    val maxTemper: Int,
    val attemptTemperMod: Int,
    /** Each feed item with the temper it adds. */
    val feed: Map<String, Int>,
    val reject: Set<String>,
    val tameEvent: Trigger?,
) {
    companion object {
        fun of(value: JsonObject): Tamemount {
            fun item(entry: JsonElement) = (entry as? JsonObject)?.get("item").nonEmptyText() ?: entry.nonEmptyText()
            return Tamemount(
                minTemper = value["min_temper"].int(0),
                maxTemper = value["max_temper"].int(100),
                attemptTemperMod = value["attempt_temper_mod"].int(5),
                feed = value["feed_items"].objects().mapNotNull { entry -> item(entry)?.let { itemName(it) to entry["temper_mod"].int(0) } }.toMap(),
                reject = value["auto_reject_items"].objects().mapNotNull { item(it)?.let(::itemName) }.toSet(),
                tameEvent = value["tame_event"].trigger(),
            )
        }
    }
}

/**
 * One of `minecraft:equippable`'s slots: its window slot, the item its
 * window shows when it's empty, what it takes, and the events a change of
 * it runs.
 */
data class EquipSlot(
    val slot: Int,
    val item: String?,
    val accepted: List<String>,
    val onEquip: Trigger?,
    val onUnequip: Trigger?,
) {
    fun takes(item: String) = accepted.any { Probe.matches(it, item) }

    companion object {
        fun all(value: JsonObject): List<EquipSlot> = value["slots"].objects().map { entry ->
            EquipSlot(
                slot = entry["slot"].int(0),
                item = entry["item"].nonEmptyText()?.let(::itemName),
                accepted = entry["accepted_items"].items().map(::itemName),
                onEquip = entry["on_equip"].trigger(),
                onUnequip = entry["on_unequip"].trigger(),
            )
        }.sortedBy { it.slot }
    }
}

/**
 * `minecraft:inventory`: how many slots it has, the window it opens as,
 * whether what it carries stays with it when it dies, and the chest slots
 * a point of strength gives.
 */
data class MobInventory(val size: Int, val container: String, val private: Boolean, val perStrength: Int) {
    companion object {
        fun of(value: JsonObject) = MobInventory(
            size = value["inventory_size"].int(5),
            container = value["container_type"].nonEmptyText() ?: "none",
            private = value["private"].boolean(false),
            perStrength = value["additional_slots_per_strength"].int(0),
        )
    }
}

/** `minecraft:dash_action`: its cooldown in ticks, the push a dash gives along and up, and whether it dashes in water. */
data class Dash(val cooldown: Int, val horizontal: Float, val vertical: Float, val underwater: Boolean) {
    companion object {
        fun of(value: JsonObject) = Dash(
            cooldown = value["cooldown_time"].seconds(1f),
            horizontal = value["horizontal_momentum"].float(1f),
            vertical = value["vertical_momentum"].float(1f),
            underwater = value["can_dash_underwater"].boolean(false),
        )
    }
}

/** The horse family the game writes as its Horse class, which rears up, and whose rider's client drives it. */
val HORSE_CLASS = setOf("minecraft:horse", "minecraft:donkey", "minecraft:mule", "minecraft:skeleton_horse", "minecraft:zombie_horse")

/** Horse armour and the like, which a mob wears on its body. */
fun bodyArmour(item: String) = item.endsWith("horse_armor") || item.endsWith("nautilus_armor") || item == "minecraft:wolf_armor"

/** What a mob shows on its body from its equip slots: body armour, and a llama's carpet. */
fun wornOnBody(item: String) = bodyArmour(item) || Probe.matches("minecraft:carpet", item)

/**
 * The slots a mount's window has, as the game's horse container counts
 * them: its [equip] slots, then while [chested] its chest, a point of
 * [strength]'s [perStrength] slots each, or without strength what [size]
 * leaves past the equip slots.
 */
fun mountSlots(equip: Int, size: Int, perStrength: Int, strength: Int, chested: Boolean): Int {
    val chest = when {
        !chested -> 0
        strength > 0 -> maxOf(0, perStrength * strength)
        else -> maxOf(0, size - equip)
    }
    return equip + chest
}
