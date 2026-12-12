package org.koremc.entity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.random.Random

/** How deep tables may name each other before a roll stops. */
private const val MAX_DEPTH = 8

/**
 * What a roll asks of the mob it's for, as the game's loot conditions
 * test it: who killed it, the Looting they had, and how it was then.
 */
data class Death(
    val byPlayer: Boolean = false,
    /** The killer's kind, when a mob made the kill. */
    val killer: String? = null,
    val looting: Int = 0,
    val onFire: Boolean = false,
    val baby: Boolean = false,
    val colour: Int = 0,
    val variant: Int = 0,
    val markVariant: Int = 0,
    /** 0 for peaceful to 3 for hard. */
    val difficulty: Int = 2,
    /** What it rode, by identifier. */
    val vehicle: String? = null,
    /** The world's time, whose moon the regional difficulty counts. */
    val time: Long = 0,
    /** What the roller killed, by identifier, as a frog rolls its table for what it ate. */
    val killed: String? = null,
    /** The roller's luck, which each entry's `quality` weighs by: a fishing rod's Luck of the Sea and the angler's luck. */
    val luck: Float = 0f,
)

/**
 * One stack a roll gives: an item by today's name, how many, and its data,
 * a suspicious stew's kind, if a function set it; the share of its
 * durability left, and the level it's enchanted at, with treasure
 * enchantments or not, if functions set them.
 */
data class Drop(
    val name: String,
    val count: Int,
    val data: Int = 0,
    val durability: Float? = null,
    val enchantLevel: Int? = null,
    val treasure: Boolean = false,
    /** Enchantments put on as they are, by name, with their levels: `specific_enchants` and `enchant_book_for_trading`. */
    val enchants: List<Pair<String, Int>> = emptyList(),
    /** `enchant_randomly`: one enchantment the item takes, at any of its levels, with treasure ones let in when true. Null for none. */
    val randomEnchant: Boolean? = null,
    /** `set_armor_trim`: the trim's material and pattern, as the armour's NBT names them. */
    val trim: Pair<String, String>? = null,
)

internal sealed interface Condition {
    data object KilledByPlayer : Condition
    data class KilledBy(val kind: String) : Condition
    data class Killed(val kind: String) : Condition
    data class Chance(val chance: Float) : Condition
    data class LootingChance(val chance: Float, val per: Float) : Condition
    data class DifficultyChance(val by: List<Float>) : Condition
    data class RegionalChance(val max: Float) : Condition
    data class OnFire(val onFire: Boolean) : Condition
    data object Baby : Condition
    data class Variant(val variant: Int) : Condition
    data class MarkVariant(val mark: Int) : Condition
    data class Passenger(val kind: String) : Condition

    /** One Kore can't test, which never passes, as the game's unknown ones don't. */
    data object Unknown : Condition
}

internal sealed interface Function {
    data class Count(val low: Int, val high: Int) : Function
    data class Looting(val low: Float, val high: Float, val limit: Int) : Function
    data class Smelt(val conditions: List<Condition>) : Function
    data class Data(val value: Int) : Function
    data object ColourData : Function
    data class Durability(val low: Float, val high: Float) : Function
    data class EnchantLevels(val low: Int, val high: Int, val treasure: Boolean) : Function
    /** `enchant_random_gear`: by its chance times the regional difficulty, enchanted at that difficulty times a roll of 18, plus 5. */
    data class RandomGear(val chance: Float) : Function
    /** `specific_enchants`: each enchantment by name, with its level range. */
    data class Specific(val enchants: List<Triple<String, Int, Int>>) : Function
    /** `enchant_book_for_trading`: one of these enchantments, by name, picked evenly, at a level in its range. */
    data class OneOf(val enchants: List<Triple<String, Int, Int>>) : Function
    /** `enchant_randomly`, with treasure enchantments let in or not. */
    data class Randomly(val treasure: Boolean) : Function
    /** `set_potion`: the potion, by name, which is its data, one more on a tipped arrow. */
    data class Potion(val name: String) : Function
    /** `set_ominous_bottle_amplifier`: the range of the bottle's amplifier, which is its data. */
    data class Amplifier(val low: Int, val high: Int) : Function
    /** `set_armor_trim`: the trim's material and pattern. */
    data class Trim(val material: String, val pattern: String) : Function
}

internal sealed interface Gives {
    data class Item(val name: String) : Gives
    data class Table(val path: String) : Gives
    data object Nothing : Gives
}

/** One roll's tables, what it's for, its chance, and what a burning mob's item cooks into. */
internal class Roll(val tables: LootTables, val death: Death, val random: Random, val smelt: (String) -> String?)

internal class Entry(val gives: Gives, val weight: Int, val conditions: List<Condition>, val functions: List<Function>, val pools: List<Pool>, val quality: Int = 0) {
    /** Its weight for [luck]: each point adds its quality, as fishing's tables weigh, never below none. */
    fun weightFor(luck: Float) = if (quality == 0) weight else floor(weight + quality * luck).toInt().coerceAtLeast(0)
}

/** `tiers`: an entry picked by a tier that starts in `initial_range` and climbs. */
internal class Tiers(val initial: Int, val bonusRolls: Int, val bonusChance: Float)

internal class Pool(val rolls: Pair<Int, Int>, val tiers: Tiers?, val conditions: List<Condition>, val entries: List<Entry>)

/** One loot table: pools that each roll a number of times, or pick a tier. */
class LootTable internal constructor(private val pools: List<Pool>) {
    internal fun rollInto(roll: Roll, depth: Int, out: MutableList<Drop>) = rollPools(pools, roll, depth, out)

    companion object {
        /** A table's file, or null if it has no pools. */
        fun parse(file: JsonElement): LootTable? = (file.obj?.get("pools") as? JsonArray)?.let { LootTable(pools(it)) }
    }
}

/**
 * The game's entity loot tables, and a pack's, by path, rolled as the
 * game rolls them, after Basalt: each pool rolls a number of times, or
 * picks a tier, each roll takes one entry by weight, and conditions and
 * functions decide what it gives. An entry may hold pools of its own, or
 * name another table. The conditions read are `killed_by_player(_or_pets)`,
 * `killed_by_entity`, `random_chance(_with_looting)`,
 * `random_difficulty_chance`, `random_regional_difficulty_chance`,
 * `entity_properties`' `on_fire`, `is_baby`, `has_variant`,
 * `has_mark_variant` and `passenger_of_entity`; one not known never passes.
 * The functions are `set_count`, `looting_enchant`, `furnace_smelt`,
 * `set_data`, `set_data_from_color_index`, `set_damage`, `set_potion`,
 * `set_ominous_bottle_amplifier`, `set_armor_trim` and the enchanting ones:
 * `enchant_with_levels`, `enchant_random_gear`, `enchant_randomly`,
 * `specific_enchants` and `enchant_book_for_trading`.
 */
class LootTables(private val tables: Map<String, LootTable>) {
    val size get() = tables.size

    operator fun get(path: String): LootTable? = tables[key(path)]

    /**
     * What [path]'s table gives [death], by [random], each item by today's
     * name; [smelt] says what a burning mob's item cooks into. Nothing for
     * a table there's none of.
     */
    fun roll(path: String, death: Death, random: Random, smelt: (String) -> String? = ::cookedMeat): List<Drop> {
        val table = this[path] ?: return emptyList()
        val out = ArrayList<Drop>()
        table.rollInto(Roll(this, death, random, smelt), 0, out)
        return out
    }

    /** These, with [later]'s tables in place of any of the same path. */
    operator fun plus(later: LootTables) = LootTables(tables + later.tables)

    companion object {
        val NONE = LootTables(emptyMap())

        private val json = Json { isLenient = true; allowComments = true; allowTrailingComma = true }

        /** A table's path as tables are kept: forward slashes, no leading `./`. */
        fun key(path: String) = path.replace('\\', '/').removePrefix("./")

        /** Tables as `entity_loot.json` keeps them, each file by its path. */
        fun parse(text: String): LootTables {
            val files = json.parseToJsonElement(text) as? JsonObject ?: return NONE
            return LootTables(files.mapNotNull { (path, file) -> LootTable.parse(file)?.let { key(path) to it } }.toMap())
        }

        /** The tables in [file], or none if there's no such file. */
        fun read(file: Path): LootTables = if (file.exists()) parse(file.readText()) else NONE
    }
}

/** The meats and fish mobs drop, cooked, for a world without furnace recipes. */
fun cookedMeat(name: String): String? = when (name) {
    "minecraft:beef" -> "minecraft:cooked_beef"
    "minecraft:porkchop" -> "minecraft:cooked_porkchop"
    "minecraft:mutton" -> "minecraft:cooked_mutton"
    "minecraft:chicken" -> "minecraft:cooked_chicken"
    "minecraft:rabbit" -> "minecraft:cooked_rabbit"
    "minecraft:cod" -> "minecraft:cooked_cod"
    "minecraft:salmon" -> "minecraft:cooked_salmon"
    else -> null
}

private fun JsonElement?.intRange(fallback: Int): Pair<Int, Int> {
    val (low, high) = range(fallback.toFloat() to fallback.toFloat())
    return low.toInt() to maxOf(high.toInt(), low.toInt())
}

private fun conditions(value: JsonElement?): List<Condition> = (value as? JsonArray)?.map(::condition).orEmpty()

private fun condition(value: JsonElement): Condition {
    val o = value.obj ?: return Condition.Unknown
    fun float(key: String, fallback: Float) = o[key].float(fallback)
    return when (o["condition"].text?.removePrefix("minecraft:")) {
        "killed_by_player", "killed_by_player_or_pets" -> Condition.KilledByPlayer
        "killed_by_entity" -> Condition.KilledBy(o["entity_type"].text.orEmpty())
        "entity_killed" -> Condition.Killed(o["entity_type"].text.orEmpty())
        "random_chance" -> Condition.Chance(float("chance", 1f))
        "random_chance_with_looting" -> Condition.LootingChance(float("chance", 1f), float("looting_multiplier", 0f))
        "random_difficulty_chance" -> {
            val default = float("default_chance", 1f)
            Condition.DifficultyChance(listOf("peaceful", "easy", "normal", "hard").map { float(it, default) })
        }
        "random_regional_difficulty_chance" -> Condition.RegionalChance(float("max_chance", 1f))
        "entity_properties" -> o["properties"].obj?.get("on_fire")?.let { Condition.OnFire(it.boolean(true)) } ?: Condition.Unknown
        "is_baby" -> Condition.Baby
        "has_variant" -> Condition.Variant(o["value"].int(0))
        "has_mark_variant" -> Condition.MarkVariant(o["value"].int(0))
        "passenger_of_entity" -> Condition.Passenger(o["entity_type"].text.orEmpty())
        else -> Condition.Unknown
    }
}

private fun function(value: JsonElement): Function? {
    val o = value.obj ?: return null
    return when (o["function"].text?.removePrefix("minecraft:")) {
        "set_count" -> o["count"].intRange(1).let { Function.Count(it.first, it.second) }
        "looting_enchant" -> o["count"].range(0f to 0f).let { Function.Looting(it.first, it.second, o["limit"].int(0)) }
        "furnace_smelt" -> Function.Smelt(conditions(o["conditions"]))
        "set_data" -> Function.Data(o["data"].intRange(0).first)
        "set_data_from_color_index" -> Function.ColourData
        "set_damage" -> o["damage"].range(1f to 1f).let { Function.Durability(it.first, it.second) }
        "enchant_with_levels" -> o["levels"].intRange(1).let { Function.EnchantLevels(it.first, it.second, o["treasure"].boolean(false)) }
        "enchant_random_gear" -> Function.RandomGear(o["chance"].float(0f))
        "specific_enchants" -> Function.Specific(
            (o["enchants"] as? JsonArray).orEmpty().mapNotNull { entry ->
                val e = entry.obj ?: return@mapNotNull null
                val name = e["id"].text?.removePrefix("minecraft:") ?: return@mapNotNull null
                e["level"].intRange(1).let { Triple(name, it.first, it.second) }
            },
        )
        "enchant_book_for_trading" -> Function.OneOf(
            (o["enchantments"] as? JsonArray).orEmpty().mapNotNull { entry ->
                val e = entry.obj ?: return@mapNotNull null
                val name = e["name"].text?.removePrefix("minecraft:") ?: return@mapNotNull null
                val low = e["min"].int(1)
                Triple(name, low, maxOf(low, e["max"].int(low)))
            },
        )
        "enchant_randomly" -> Function.Randomly(o["treasure"].boolean(false))
        "set_potion" -> o["id"].text?.let { Function.Potion(it.removePrefix("minecraft:")) }
        "set_ominous_bottle_amplifier" -> o["amplifier"].intRange(0).let { Function.Amplifier(it.first, it.second) }
        "set_armor_trim" -> Function.Trim(o["material"].text ?: return null, o["pattern"].text ?: return null)
        else -> null
    }
}

/** Bedrock's potions by name, as `set_potion` names them, each the data value of its bottle, in order; a tipped arrow's is one more. */
private val POTION_NAMES = listOf(
    "water", "mundane", "long_mundane", "thick", "awkward", "nightvision", "long_nightvision", "invisibility", "long_invisibility",
    "leaping", "long_leaping", "strong_leaping", "fire_resistance", "long_fire_resistance", "swiftness", "long_swiftness",
    "strong_swiftness", "slowness", "long_slowness", "water_breathing", "long_water_breathing", "healing", "strong_healing",
    "harming", "strong_harming", "poison", "long_poison", "strong_poison", "regeneration", "long_regeneration",
    "strong_regeneration", "strength", "long_strength", "strong_strength", "weakness", "long_weakness", "wither", "turtle_master",
    "long_turtle_master", "strong_turtle_master", "slow_falling", "long_slow_falling", "strong_slowness", "wind_charged",
    "weaving", "oozing", "infested", "freezing", "long_freezing",
)

private fun pools(list: JsonArray): List<Pool> = list.mapNotNull { it.obj }.map { pool ->
    Pool(
        rolls = pool["rolls"].intRange(1),
        tiers = pool["tiers"].obj?.let { Tiers(it["initial_range"].int(1), it["bonus_rolls"].int(0), it["bonus_chance"].float(0f)) },
        conditions = conditions(pool["conditions"]),
        entries = (pool["entries"] as? JsonArray)?.mapNotNull { it.obj }?.map(::entry).orEmpty(),
    )
}

private fun entry(o: JsonObject): Entry {
    val name = o["name"].text.orEmpty()
    val gives = when (o["type"].text ?: "item") {
        "item" -> if (name.isNotEmpty()) Gives.Item(name) else Gives.Nothing
        "loot_table" -> if (name.isNotEmpty()) Gives.Table(LootTables.key(name)) else Gives.Nothing
        else -> Gives.Nothing
    }
    return Entry(
        gives,
        o["weight"].int(1).coerceAtLeast(0),
        conditions(o["conditions"]),
        (o["functions"] as? JsonArray)?.mapNotNull(::function).orEmpty(),
        (o["pools"] as? JsonArray)?.let(::pools).orEmpty(),
        o["quality"].int(0),
    )
}

private fun rollPools(pools: List<Pool>, roll: Roll, depth: Int, out: MutableList<Drop>) {
    val (death, random) = roll.death to roll.random
    for (pool in pools) {
        if (!passes(pool.conditions, death, random)) continue
        val tiers = pool.tiers
        if (tiers != null) {
            var tier = random.nextInt(maxOf(tiers.initial, 1))
            repeat(tiers.bonusRolls) { if (random.nextFloat() < tiers.bonusChance) tier++ }
            pool.entries.getOrNull(minOf(tier, pool.entries.size - 1))?.let { give(it, roll, depth, out) }
            continue
        }
        repeat(between(pool.rolls, random)) {
            val total = pool.entries.sumOf { it.weightFor(death.luck) }
            if (total <= 0) return@repeat
            var pick = random.nextInt(total)
            val entry = pool.entries.firstOrNull { pick -= it.weightFor(death.luck); pick < 0 } ?: return@repeat
            give(entry, roll, depth, out)
        }
    }
}

private fun give(entry: Entry, roll: Roll, depth: Int, out: MutableList<Drop>) {
    val (death, random) = roll.death to roll.random
    if (!passes(entry.conditions, death, random)) return
    when (val gives = entry.gives) {
        is Gives.Item -> {
            var count = 1
            var data: Int? = null
            var smelt = false
            var durability: Float? = null
            var enchant: Int? = null
            var treasure = false
            val enchants = mutableListOf<Pair<String, Int>>()
            var randomly: Boolean? = null
            var trim: Pair<String, String>? = null
            for (function in entry.functions) {
                when (function) {
                    is Function.Count -> count = between(function.low to function.high, random)
                    // A draw in the range times the Looting level, rounded, kept to the limit.
                    is Function.Looting -> if (death.looting > 0) {
                        val draw = random.nextFloat()
                        count += ((function.low + draw * (function.high - function.low)) * death.looting).roundToInt()
                        if (function.limit > 0) count = minOf(count, function.limit)
                    }
                    is Function.Smelt -> smelt = passes(function.conditions, death, random)
                    is Function.Data -> data = function.value
                    Function.ColourData -> data = death.colour
                    is Function.Durability -> durability = function.low + random.nextFloat() * (function.high - function.low)
                    is Function.EnchantLevels -> {
                        enchant = between(function.low to function.high, random)
                        treasure = function.treasure
                    }
                    // As BDS (0xD6BD8E0): the chance times the regional difficulty against a draw.
                    is Function.RandomGear -> {
                        val special = regional(death.difficulty, death.time)
                        if (function.chance * special > random.nextFloat()) enchant = (special * random.nextInt(18)).toInt() + 5
                    }
                    is Function.Specific -> function.enchants.forEach { (name, low, high) -> enchants += name to between(low to high, random) }
                    is Function.OneOf -> if (function.enchants.isNotEmpty()) {
                        val (name, low, high) = function.enchants[random.nextInt(function.enchants.size)]
                        enchants += name to between(low to high, random)
                    }
                    is Function.Randomly -> randomly = function.treasure
                    is Function.Potion -> POTION_NAMES.indexOf(function.name).takeIf { it >= 0 }?.let { data = it + if (gives.name.removePrefix("minecraft:") == "arrow") 1 else 0 }
                    is Function.Amplifier -> data = maxOf(0, between(function.low to function.high, random))
                    is Function.Trim -> trim = function.material to function.pattern
                }
            }
            val raw = gives.name.removePrefix("minecraft:")
            var name = itemName(gives.name, data)
            // An item that kept its name keeps the data as its own: a suspicious stew's kind.
            val kept = if (name.removePrefix("minecraft:") == raw) data?.takeIf { it > 0 } ?: 0 else 0
            if (smelt) roll.smelt(name)?.let { name = it }
            if (count > 0) out += Drop(name, count, kept, durability, enchant, treasure, enchants, randomly, trim)
        }
        is Gives.Table -> if (depth < MAX_DEPTH) roll.tables[gives.path]?.rollInto(roll, depth + 1, out)
        Gives.Nothing -> {}
    }
    if (depth < MAX_DEPTH) rollPools(entry.pools, roll, depth + 1, out)
}

private fun between(range: Pair<Int, Int>, random: Random) = range.first + random.nextInt(range.second - range.first + 1)

/** How hard the place makes things, by the world's [difficulty] and the moon on [time]'s night, from 0 to 1. */
internal fun regional(difficulty: Int, time: Long): Float {
    if (difficulty <= 0) return 0f
    val moon = floatArrayOf(1f, 0.75f, 0.5f, 0.25f, 0f, 0.25f, 0.5f, 0.75f)[Math.floorMod(Math.floorDiv(time, 24000L), 8L).toInt()]
    val timePart = 0.25f
    var extra = minOf(moon * 0.25f, timePart)
    extra += if (difficulty == 3) 0.5f else 0.375f
    if (difficulty == 1) extra *= 0.5f
    val r = difficulty * (timePart + 0.75f + extra)
    return ((r - 2f) * 0.5f).coerceIn(0f, 1f)
}

private fun passes(conditions: List<Condition>, death: Death, random: Random) = conditions.all { condition ->
    when (condition) {
        Condition.KilledByPlayer -> death.byPlayer
        is Condition.KilledBy -> death.killer == condition.kind
        is Condition.Killed -> death.killed == condition.kind
        is Condition.Chance -> condition.chance >= 1f || random.nextFloat() < condition.chance
        is Condition.LootingChance -> random.nextFloat() < condition.chance + condition.per * death.looting
        is Condition.DifficultyChance -> condition.by[death.difficulty.coerceIn(0, 3)].let { it >= 1f || random.nextFloat() < it }
        is Condition.RegionalChance -> random.nextFloat() < condition.max * regional(death.difficulty, death.time)
        is Condition.OnFire -> death.onFire == condition.onFire
        Condition.Baby -> death.baby
        is Condition.Variant -> death.variant == condition.variant
        is Condition.MarkVariant -> death.markVariant == condition.mark
        is Condition.Passenger -> death.vehicle == condition.kind
        Condition.Unknown -> false
    }
}
