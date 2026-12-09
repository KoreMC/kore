package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/*
 * Reading components as the game takes them, more loosely than events: a
 * component may be a bare value or `{"value": x}`, numbers may be written
 * as strings, and bools as numbers.
 */

internal const val TICKS_PER_SECOND = 20f

/** A component's value, out of `{"value": x}` when it's written that way. */
internal fun JsonElement.unwrapped(): JsonElement = (this as? JsonObject)?.get("value") ?: this

internal fun JsonElement?.float(fallback: Float): Float {
    val primitive = this as? JsonPrimitive ?: return fallback
    if (primitive.isString) return primitive.content.trim().toFloatOrNull() ?: fallback
    primitive.booleanOrNull?.let { return if (it) 1f else 0f }
    return primitive.doubleOrNull?.toFloat() ?: fallback
}

internal fun JsonElement?.int(fallback: Int): Int {
    val primitive = this as? JsonPrimitive ?: return fallback
    if (primitive.isString) return primitive.content.trim().toIntOrNull() ?: fallback
    primitive.booleanOrNull?.let { return if (it) 1 else 0 }
    return primitive.doubleOrNull?.let { it.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt() } ?: fallback
}

internal fun JsonElement?.boolean(fallback: Boolean): Boolean {
    val primitive = this as? JsonPrimitive ?: return fallback
    if (primitive.isString) return when (primitive.content) {
        "true" -> true
        "false" -> false
        else -> fallback
    }
    primitive.booleanOrNull?.let { return it }
    return primitive.doubleOrNull?.let { it != 0.0 } ?: fallback
}

/** Text that isn't empty. */
internal fun JsonElement?.nonEmptyText(): String? = text?.takeIf { it.isNotEmpty() }

/** A list of names, or one name. */
internal fun JsonElement?.strings(): List<String> = when (this) {
    is JsonArray -> mapNotNull { it.text }
    else -> listOfNotNull(text)
}

/** A number, `{"min", "max"}` or `[min, max]`, as loot tables and attacks write ranges. */
internal fun JsonElement?.range(fallback: Pair<Float, Float>): Pair<Float, Float> = when {
    // The iron golem's attack writes its range as `range_min` and `range_max`.
    this is JsonObject && "range_min" in this -> {
        val min = this["range_min"].float(fallback.first)
        min to this["range_max"].float(min)
    }
    this is JsonObject -> {
        val min = this["min"].float(fallback.first)
        min to this["max"].float(min)
    }
    this is JsonArray && size == 2 -> this[0].float(fallback.first) to this[1].float(fallback.second)
    this is JsonPrimitive && (isString || doubleOrNull != null) -> float(fallback.first).let { it to it }
    else -> fallback
}

/** A number, or a range a new entity draws its own from: health and movement may be either. */
internal fun JsonElement.valueOf(fallback: Float): Pair<Float, Float> {
    val inner = unwrapped()
    if (inner is JsonObject && "range_min" in inner) {
        val low = inner["range_min"].float(fallback)
        return low to inner["range_max"].float(low)
    }
    return inner.range(fallback to fallback)
}

/** Seconds as ticks. */
internal fun JsonElement?.seconds(fallback: Float): Int = (float(fallback) * TICKS_PER_SECOND).toInt()

internal fun JsonElement?.secondsRange(fallback: Pair<Float, Float>): Pair<Int, Int> =
    range(fallback).let { (low, high) -> (low * TICKS_PER_SECOND).toInt() to (high * TICKS_PER_SECOND).toInt() }

/** A component's list: one object, or a list of them. */
internal fun JsonElement?.objects(): List<JsonObject> = when (this) {
    is JsonArray -> filterIsInstance<JsonObject>()
    is JsonObject -> listOf(this)
    else -> emptyList()
}

/** A name with its namespace, `minecraft:` if it has none. */
internal fun namespaced(name: String) = if (':' in name) name else "minecraft:$name"

/** The names old entity files and loot tables still use for items, and today's. */
private val ITEM_ALIASES = mapOf(
    "muttonraw" to "mutton", "muttoncooked" to "cooked_mutton", "fish" to "cod", "cooked_fish" to "cooked_cod",
    "clownfish" to "tropical_fish", "netherstar" to "nether_star", "totem" to "totem_of_undying", "fireball" to "fire_charge",
    "appleenchanted" to "enchanted_golden_apple", "carrotonastick" to "carrot_on_a_stick", "record_11" to "music_disc_11",
    "horsearmorleather" to "leather_horse_armor", "horsearmoriron" to "iron_horse_armor", "horsearmorgold" to "golden_horse_armor",
    "horsearmordiamond" to "diamond_horse_armor", "turtle_shell_piece" to "turtle_scute",
)

/** Dyes by their old data value. */
private val DYES = listOf(
    "ink_sac", "red_dye", "green_dye", "cocoa_beans", "lapis_lazuli", "purple_dye", "cyan_dye", "light_gray_dye", "gray_dye", "pink_dye",
    "lime_dye", "yellow_dye", "light_blue_dye", "magenta_dye", "orange_dye", "bone_meal", "black_dye", "brown_dye", "blue_dye", "white_dye",
)

private val SKULLS = listOf("skeleton_skull", "wither_skeleton_skull", "zombie_head", "player_head", "creeper_head", "dragon_head", "piglin_head")

/** The colours by the game's colour index, as their wool's name starts. */
val DYE_COLOURS = listOf(
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
    "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
)

private val BUCKETS = mapOf(
    0 to "bucket", 1 to "milk_bucket", 2 to "cod_bucket", 3 to "salmon_bucket", 4 to "tropical_fish_bucket", 5 to "pufferfish_bucket",
    8 to "water_bucket", 10 to "lava_bucket", 11 to "powder_snow_bucket", 12 to "axolotl_bucket", 13 to "tadpole_bucket", 14 to "sulfur_cube_bucket",
)

/**
 * Today's name for an item as entity files write it: with its namespace,
 * without a `:data` suffix, the old names renamed, and the items that took
 * their data as a variant, like `wool:14`, split out.
 */
fun itemName(raw: String, data: Int? = null): String {
    val bare = raw.removePrefix("minecraft:")
    val colon = bare.lastIndexOf(':')
    val suffix = if (colon >= 0) bare.substring(colon + 1).toIntOrNull() else null
    val name = if (suffix != null) bare.substring(0, colon) else bare
    if (':' in raw && !raw.startsWith("minecraft:") && suffix == null) return raw
    val index = (data ?: suffix ?: 0).coerceAtLeast(0)
    val renamed = when {
        name == "wool" -> "${DYE_COLOURS[index % DYE_COLOURS.size]}_wool"
        name == "dye" -> DYES.getOrElse(index) { DYES[0] }
        name == "skull" -> SKULLS.getOrElse(index) { SKULLS[0] }
        name == "bucket" -> BUCKETS[data ?: suffix ?: 0] ?: ""
        name.startsWith("record_") -> "music_disc_${name.removePrefix("record_")}"
        else -> ITEM_ALIASES[name.lowercase()] ?: name
    }
    return "minecraft:$renamed"
}

/** An item list as components write them: a name, or a list of names or of objects with an `item`. */
internal fun JsonElement?.items(): List<String> = when (this) {
    is JsonArray -> mapNotNull { it.text ?: it.obj?.get("item").text }
    else -> listOfNotNull(text)
}.map { itemName(it) }

/** A trigger a component names: an event, or `{event, target, filters}`. */
internal fun JsonElement?.trigger(): Trigger? = Trigger.parse(this)
