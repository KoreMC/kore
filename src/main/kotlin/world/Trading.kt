package org.koremc.world

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.entity.Filter
import org.koremc.entity.TradeTableComponent
import org.koremc.entity.at
import org.koremc.entity.boolean
import org.koremc.entity.float
import org.koremc.entity.int
import org.koremc.entity.objects
import org.koremc.entity.range
import org.koremc.entity.text
import org.koremc.inventory.enchantAt
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.Enchantments
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.withEnchantments
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.random.Random

/*
 * Villager trading, after Basalt's port of the game's
 * EconomyTradeableComponent: the offers a trade table makes, their prices
 * for the player who opens the window, what a trade does to the trader's
 * experience and level, the daily restock, and how it's all saved.
 */

/** Hero of the Village's share off a price: 0.3, and 0.0625 a level. */
private const val HERO_BASE = 0.3f
private const val HERO_PER_LEVEL = 0.0625f

/** The experience a trade gives the player, 3 and up to 3 more, and what a level up adds. */
private const val ORBS_BASE = 3
private const val ORBS_RANDOM = 4
private const val LEVEL_UP_ORBS = 5

/** The ticks after a level up before the trader's Regeneration. */
private const val LEVEL_UP_TICKS = 10

/** A table trade's uses when it leaves them out. */
private const val DEFAULT_MAX_USES = 7

private const val EMERALD = "minecraft:emerald"

/** The most emeralds an offer can want, a stack. */
private const val MOST_EMERALDS = 64
private const val BOOK = "minecraft:book"
private const val ENCHANTED_BOOK = "minecraft:enchanted_book"
private const val ARROW = "minecraft:arrow"

/** The enchantments a trade's book never has, as the game's aren't discoverable. */
private val UNTRADED_ENCHANTMENTS = setOf("soul_speed", "swift_sneak", "wind_burst")

/** The old item names the game's tables still use, and what they're called now. */
private val TRADE_ALIASES = mapOf(
    "minecraft:muttonraw" to "minecraft:mutton",
    "minecraft:map" to "minecraft:filled_map",
    "minecraft:turtle_shell_piece" to "minecraft:turtle_scute",
    "minecraft:speckled_melon" to "minecraft:glistering_melon_slice",
    "minecraft:fish" to "minecraft:cod",
    "minecraft:cooked_fish" to "minecraft:cooked_cod",
    "minecraft:clownfish" to "minecraft:tropical_fish",
    "minecraft:horsearmorleather" to "minecraft:leather_horse_armor",
    "minecraft:dye:0" to "minecraft:ink_sac",
    "minecraft:dye:4" to "minecraft:lapis_lazuli",
    "minecraft:bucket:2" to "minecraft:milk_bucket",
    "minecraft:bucket:10" to "minecraft:lava_bucket",
)

/** The potions by name, as `set_potion` names them, in the order of their aux values; a tipped arrow's is one more. */
private val POTION_NAMES = listOf(
    "water", "mundane", "long_mundane", "thick", "awkward", "nightvision", "long_nightvision", "invisibility", "long_invisibility",
    "leaping", "long_leaping", "strong_leaping", "fire_resistance", "long_fire_resistance", "swiftness", "long_swiftness", "strong_swiftness",
    "slowness", "long_slowness", "water_breathing", "long_water_breathing", "healing", "strong_healing", "harming", "strong_harming",
    "poison", "long_poison", "strong_poison", "regeneration", "long_regeneration", "strong_regeneration", "strength", "long_strength",
    "strong_strength", "weakness", "long_weakness", "wither", "turtle_master", "long_turtle_master", "strong_turtle_master", "slow_falling",
    "long_slow_falling", "strong_slowness", "wind_charged", "weaving", "oozing", "infested", "freezing", "long_freezing",
)

/** A table's item name as a name and an aux value, the old names made new. */
private fun tradeItem(raw: String): Pair<String, Int> {
    val full = if (':' in raw) raw else "minecraft:$raw"
    TRADE_ALIASES[full]?.let { return it to 0 }
    if (full.count { it == ':' } >= 2) {
        val name = full.substringBeforeLast(':')
        full.substringAfterLast(':').toIntOrNull()?.let { aux -> return (TRADE_ALIASES[name] ?: name) to aux }
    }
    return full to 0
}

/** What a trade table's item does to the item made: an enchantment, an aux value or a potion; and what it charges. */
sealed interface TradeFunction {
    /** `enchant_with_levels`: enchanted as a table offer of so many levels, which the price goes up by. */
    data class EnchantLevels(val low: Int, val high: Int, val treasure: Boolean) : TradeFunction
    /** `random_aux_value`. */
    data class RandomAux(val low: Int, val high: Int) : TradeFunction
    /** `set_potion`, by the potion's name. */
    data class Potion(val id: String) : TradeFunction
    /** `enchant_book_for_trading`'s costs: base, base random, per level, per level random. */
    data class EnchantBook(val base: Int, val baseRandom: Int, val perLevel: Int, val perLevelRandom: Int) : TradeFunction
    /** `random_dye` and `exploration_map`, which leave the item plain. */
    data object Plain : TradeFunction

    companion object {
        fun parse(o: JsonObject): TradeFunction {
            fun pair(key: String, fallback: Int) = o[key].range(fallback.toFloat() to fallback.toFloat()).let { it.first.toInt() to it.second.toInt() }
            return when (o["function"].text.orEmpty().removePrefix("minecraft:")) {
                "enchant_with_levels" -> pair("levels", 1).let { EnchantLevels(it.first, it.second, o["treasure"].boolean(false)) }
                "random_aux_value" -> pair("values", 0).let { RandomAux(it.first, it.second) }
                "set_potion" -> Potion(o["id"].text.orEmpty())
                "enchant_book_for_trading" -> EnchantBook(o["base_cost"].int(2), o["base_random_cost"].int(5), o["per_level_cost"].int(3), o["per_level_random_cost"].int(10))
                else -> Plain
            }
        }
    }
}

/** A trade's want or give: an item and how many, or a choice among items, each with its filters. */
class TradeWant(
    val name: String, val aux: Int, val quantity: Pair<Int, Int>, val multiplier: Float,
    val functions: List<TradeFunction>, val filters: Filter?, val choice: List<TradeWant>,
) {
    companion object {
        fun parse(o: JsonObject): TradeWant {
            val (name, aux) = tradeItem(o["item"].text.orEmpty())
            val (low, high) = o["quantity"].range(1f to 1f)
            return TradeWant(
                name, aux, low.toInt() to high.toInt(), o["price_multiplier"].float(0f),
                o["functions"].objects().map(TradeFunction::parse), Filter.of(o["filters"]), o["choice"].objects().map(::parse),
            )
        }
    }
}

/** One trade of a table: what it wants and gives, the experience it gives the trader, its uses, and whether it gives the player experience. */
class TradeEntry(val wants: List<TradeWant>, val gives: List<TradeWant>, val traderExp: Int, val maxUses: Int, val rewardExp: Boolean)

/** A group of a tier's trades, of which [select] are picked, or all, for 0. */
class TradeGroup(val select: Int, val trades: List<TradeEntry>)

/** A level of a trade table: the experience it takes, and its groups. */
class TradeTier(val exp: Int, val groups: List<TradeGroup>)

/** A trade table file, as `trading/economy_trades/farmer_trades.json`. */
class TradeTable(val tiers: List<TradeTier>) {
    companion object {
        fun parse(value: JsonElement): TradeTable {
            fun entries(list: JsonElement?) = list.objects().map { t ->
                TradeEntry(
                    t["wants"].objects().map(TradeWant::parse), t["gives"].objects().map(TradeWant::parse),
                    t["trader_exp"].int(1), t["max_uses"].int(DEFAULT_MAX_USES), t["reward_exp"].boolean(true),
                )
            }
            return TradeTable(value.at("tiers").objects().map { tier ->
                val groups = tier["groups"].objects().map { TradeGroup(it["num_to_select"].int(0).coerceAtLeast(0), entries(it["trades"])) }
                // A tier's own trades are a group taken whole, ahead of the rest.
                val own = if (tier["trades"] != null) listOf(TradeGroup(0, entries(tier["trades"]))) else emptyList()
                TradeTier(tier["total_exp_required"].int(0), own + groups)
            })
        }
    }
}

/** The game's trade tables, by the path components name them by. */
class TradeTables(private val tables: Map<String, TradeTable>) {
    operator fun get(path: String): TradeTable? = tables[key(path)]

    companion object {
        val NONE = TradeTables(emptyMap())
        private val json = Json { isLenient = true; allowComments = true; allowTrailingComma = true }

        /** A path as components and files both spell it: forward slashes, and no leading `./`. */
        fun key(path: String) = path.replace('\\', '/').removePrefix("./")

        /** The tables in [directory]'s `economy_trades`, by the path a component gives, `trading/economy_trades/<name>.json`. */
        fun read(directory: Path): TradeTables {
            val trades = directory.resolve("economy_trades")
            if (!trades.isDirectory()) return NONE
            return TradeTables(trades.listDirectoryEntries("*.json").filter { it.exists() }.associate { file ->
                "trading/economy_trades/${file.nameWithoutExtension}.json" to TradeTable.parse(json.parseToJsonElement(file.readText()))
            })
        }
    }
}

/** A trade the window offers, the game's MerchantRecipe: what it costs, before prices as [baseA] and [baseB], and what it gives. */
data class Offer(
    val buyA: ItemStack,
    val buyB: ItemStack?,
    val sell: ItemStack,
    val baseA: Int,
    val baseB: Int,
    var uses: Int,
    val maxUses: Int,
    val tier: Int,
    val traderExp: Int,
    var demand: Int,
    val rewardExp: Boolean,
    val multiplierA: Float,
    val multiplierB: Float,
    /** The number the window's crafts name it by. */
    val netId: Int,
) {
    /**
     * Its first want's count for a player: its demand, the curing
     * discounts and Hero of the Village, at least one and at most a stack.
     * The low tier's cure goes on offers whose multiplier is under 0.1, the
     * high tier's on the rest, with the nearby cure, scaled by the multiplier.
     */
    fun price(hero: Int?, cured: Cured): Int {
        val base = baseA.toFloat()
        val heroOff = hero?.let { level -> -maxOf(1, kotlin.math.floor(base * (HERO_BASE + HERO_PER_LEVEL * level)).toInt()) } ?: 0
        val fromDemand = maxOf(0, kotlin.math.floor(base * demand * multiplierA).toInt())
        val tierCure = if (multiplierA < 0.1f) cured.low else cured.high
        val cure = ((cured.nearby + tierCure) * multiplierA).toInt()
        return (fromDemand + cure + baseA + heroOff).coerceIn(1, maxOf(1, buyA.item.maxStackSize))
    }

    companion object {
        private var lastNetId = 0

        /** A fresh number for an offer's window crafts to name it by. */
        @Synchronized
        fun nextNetId() = ++lastNetId
    }
}

/** The curing discounts a price takes: the low tier's, the high tier's, and the one for a cure nearby. */
data class Cured(val low: Int = 0, val high: Int = 0, val nearby: Int = 0)

/** A discount added to and held to its most, which is below 0: never above 0. */
private fun held(discount: Int, most: Int) = if (discount > 0) 0 else maxOf(discount, most)

/** A trader's offers, and what goes with them. */
class Offers(
    val list: MutableList<Offer> = mutableListOf(),
    /** The experience each tier takes. */
    val tierExp: MutableList<Int> = mutableListOf(),
    /** The emeralds players paid. */
    var riches: Int = 0,
    /** The table they came from. */
    var path: String = "",
) {
    /** Restocked since `trade_resupply` last came. */
    internal var resupplied = false
    /** Ticks left to a level up's reward. */
    internal var levelTimer = 0
    /** The level up's wait ran out, and its Regeneration is to be given. */
    internal var rewardDue = false

    /** The restock: demand follows how much of each offer was used, its uses go back to none, and its price follows its demand. */
    internal fun resupply() {
        for ((i, offer) in list.withIndex()) {
            val demand = maxOf(0, offer.demand + offer.uses - (offer.maxUses - offer.uses))
            val extra = maxOf(0, kotlin.math.floor(offer.baseA * demand * offer.multiplierA).toInt())
            list[i] = offer.copy(uses = 0, demand = demand, buyA = offer.buyA.copy(count = (offer.baseA + extra).coerceIn(1, 255)))
        }
    }

    /** The game's MerchantRecipeList: the offers and each tier's experience; for the window, each offer's number too. */
    fun nbt(window: Boolean): NbtMap {
        val recipes = list.map { offer ->
            val tag = NbtMap.builder()
                .putCompound("buyA", ItemStacks.nbtOf(offer.buyA, 0))
                .putCompound("sell", ItemStacks.nbtOf(offer.sell, 0))
                .putInt("tier", offer.tier)
                .putInt("uses", offer.uses)
                .putInt("maxUses", offer.maxUses)
                .putInt("traderExp", offer.traderExp)
                .putByte("rewardExp", if (offer.rewardExp) 1 else 0)
                .putInt("demand", offer.demand)
                .putInt("buyCountA", offer.baseA)
                .putInt("buyCountB", offer.baseB)
                .putFloat("priceMultiplierA", offer.multiplierA)
                .putFloat("priceMultiplierB", offer.multiplierB)
            offer.buyB?.let { tag.putCompound("buyB", ItemStacks.nbtOf(it, 0)) }
            if (window) tag.putInt("netId", offer.netId)
            tag.build()
        }
        val tiers = tierExp.mapIndexed { i, exp -> NbtMap.builder().putInt(i.toString(), exp).build() }
        return NbtMap.builder()
            .putList("Recipes", NbtType.COMPOUND, recipes)
            .putList("TierExpRequirements", NbtType.COMPOUND, tiers)
            .build()
    }

    /** A copy with each offer priced for a player of Hero of the Village [hero], with [cured]'s discounts. */
    fun pricedFor(hero: Int?, cured: Cured): Offers =
        Offers(list.mapTo(mutableListOf()) { it.copy(buyA = it.buyA.copy(count = it.price(hero, cured))) }, tierExp.toMutableList(), riches, path)

    companion object {
        /**
         * Every tier's offers from [table] at once, as the game's
         * _generateTrades: each group's picks shuffled out of it, each want
         * and give past its filters, which [passes] tests.
         */
        fun generate(path: String, table: TradeTable, items: ItemStacks, enchantments: Enchantments, random: Random, passes: (Filter) -> Boolean): Offers {
            val offers = Offers(path = path)
            for ((tier, entry) in table.tiers.withIndex()) {
                for (group in entry.groups) {
                    val picks = group.trades.toMutableList()
                    if (group.select in 1 until picks.size) {
                        for (i in picks.indices.reversed().filter { it > 0 }) {
                            val j = random.nextInt(i + 1)
                            picks[i] = picks[j].also { picks[j] = picks[i] }
                        }
                        while (picks.size > group.select) picks.removeAt(picks.lastIndex)
                    }
                    for (trade in picks) makeOffer(trade, tier, items, enchantments, random, passes)?.let(offers.list::add)
                }
                offers.tierExp += entry.exp
            }
            return offers
        }

        /** A table trade made an offer: its wants and give past their filters, the give's functions setting the first want's count if they charge. */
        private fun makeOffer(entry: TradeEntry, tier: Int, items: ItemStacks, enchantments: Enchantments, random: Random, passes: (Filter) -> Boolean): Offer? {
            val wants = entry.wants.mapNotNull { make(it, 0, items, enchantments, random, passes) }
            val (first, multiplierA, _) = wants.firstOrNull() ?: return null
            val (sell, _, cost) = make(entry.gives.firstOrNull() ?: return null, first.count, items, enchantments, random, passes) ?: return null
            val buyA = if (cost > 0) first.copy(count = minOf(cost, 255)) else first
            val second = wants.getOrNull(1)
            return Offer(
                buyA, second?.first, sell, buyA.count, second?.first?.count ?: 0, uses = 0, entry.maxUses, tier, entry.traderExp,
                demand = 0, entry.rewardExp, multiplierA, second?.second ?: 0f, Offer.nextNetId(),
            )
        }

        /** A want or give made: a random choice among those whose filters pass, its quantity, then its functions; and what they charge, 0 for nothing. */
        private fun make(want: TradeWant, price: Int, items: ItemStacks, enchantments: Enchantments, random: Random, passes: (Filter) -> Boolean): Triple<ItemStack, Float, Int>? {
            fun open(w: TradeWant) = w.filters == null || passes(w.filters)
            val picked = if (want.choice.isEmpty()) want.takeIf(::open) ?: return null else {
                val choices = want.choice.filter(::open)
                if (choices.isEmpty()) return null
                choices[random.nextInt(choices.size)]
            }
            val (low, high) = picked.quantity
            val count = if (high > low) low + random.nextInt(high - low) else low
            if (count <= 0) return null
            var made = items.of(picked.name, minOf(count, 255), picked.aux) ?: return null
            var cost = 0
            for (function in picked.functions) when (function) {
                is TradeFunction.EnchantLevels -> {
                    val levels = function.low + random.nextInt(maxOf(1, function.high - function.low + 1))
                    made = enchantments.enchantAt(made, levels, function.treasure, random, items.of(ENCHANTED_BOOK))
                    cost = price + levels
                }
                is TradeFunction.RandomAux -> made = made.copy(aux = maxOf(0, function.low + random.nextInt(maxOf(1, function.high - function.low + 1))))
                is TradeFunction.Potion -> POTION_NAMES.indexOf(function.id).takeIf { it >= 0 }?.let { made = made.copy(aux = it + if (made.item.name == ARROW) 1 else 0) }
                is TradeFunction.EnchantBook -> enchantBook(made, function, items, enchantments, random)?.let { (book, charge) ->
                    made = book
                    cost = charge
                }
                TradeFunction.Plain -> {}
            }
            return Triple(made, picked.multiplier, cost)
        }

        /**
         * `enchant_book_for_trading`: a random enchantment a book may have, at
         * a random level, and its price: the base, a random share of the base
         * random and level times per level random, and level times per level,
         * doubled for a treasure enchantment, and held to a stack of emeralds.
         */
        private fun enchantBook(stack: ItemStack, costs: TradeFunction.EnchantBook, items: ItemStacks, enchantments: Enchantments, random: Random): Pair<ItemStack, Int>? {
            val pool = enchantments.all.filter { it.name !in UNTRADED_ENCHANTMENTS }
            if (pool.isEmpty()) return null
            val chosen = pool[random.nextInt(pool.size)]
            val level = 1 + random.nextInt(maxOf(1, chosen.maxLevel))
            var cost = random.nextInt(maxOf(1, costs.baseRandom + level * costs.perLevelRandom)) + costs.base + level * costs.perLevel
            if (chosen.treasure) cost *= 2
            cost = minOf(cost, MOST_EMERALDS)
            val book = if (stack.item.name == BOOK) items.of(ENCHANTED_BOOK) ?: stack else stack
            return book.withEnchantments(listOf(EnchantmentLevel(chosen.id, level))) to cost
        }

        /** Offers read back as saved, each given a new number. */
        fun fromNbt(tag: NbtMap, items: ItemStacks): Offers {
            val offers = Offers()
            for (recipe in tag.getList("Recipes", NbtType.COMPOUND)) {
                fun item(name: String) = recipe.getCompound(name).takeIf { it.isNotEmpty() }?.let { items.fromNbt(it)?.second }
                val buyA = item("buyA") ?: continue
                val sell = item("sell") ?: continue
                offers.list += Offer(
                    buyA, item("buyB"), sell, recipe.getInt("buyCountA").takeIf { it > 0 } ?: buyA.count, recipe.getInt("buyCountB"),
                    recipe.getInt("uses"), recipe.getInt("maxUses"), recipe.getInt("tier"), recipe.getInt("traderExp"), recipe.getInt("demand"),
                    recipe.getByte("rewardExp").toInt() != 0, recipe.getFloat("priceMultiplierA"), recipe.getFloat("priceMultiplierB"), Offer.nextNetId(),
                )
            }
            for ((i, tier) in tag.getList("TierExpRequirements", NbtType.COMPOUND).withIndex()) offers.tierExp += tier.getInt(i.toString())
            return offers
        }
    }
}

/** What one trade did, for the world to show: the player's experience, and whether the trader went up a level, so its window's sent again. */
data class Traded(val orbs: Int, val levelledUp: Boolean)

/**
 * What a mob keeps of its trading: its level, its last level and its
 * experience, which those around are shown, its offers while it has a
 * trade table, the player trading with it, and its curing discounts.
 */
class Trading {
    var tier = 0
    var maxTier = 0
    var experience = 0
    var offers: Offers? = null
    /** The player whose window it's in, by entity ID. */
    var player: Long? = null
    /** Its curing discounts: the low tier's, the high tier's, and the nearby one's. */
    val cured = IntArray(3)

    /** The discounts the window prices by, each tier's held to the table's most. */
    fun cured(table: TradeTableComponent?): Cured {
        val most = table?.maxCuredDiscount ?: (0 to 0)
        return Cured(held(cured[0], most.first), held(cured[1], most.second), cured[2])
    }

    /** A cure's discount: the table's `cured_discount` added to each tier's, held to its most. */
    fun takeCure(table: TradeTableComponent) {
        cured[0] = held(cured[0] + table.curedDiscount.first, table.maxCuredDiscount.first)
        cured[1] = held(cured[1] + table.curedDiscount.second, table.maxCuredDiscount.second)
    }

    /** A cure nearby: the low tier's discount becomes the table's nearby step and cure, held to its most. */
    fun takeNearbyCure(table: TradeTableComponent) {
        cured[0] = held(table.nearbyCuredDiscount + table.curedDiscount.first, table.maxCuredDiscount.first)
    }

    /** The trade lock: one that has traded keeps its profession. */
    val locked get() = experience != 0 || tier != 0

    /** Whether any offer's left to trade, which `has_trade_supply` tests. */
    val hasSupply get() = offers?.list?.any { it.tier <= tier && it.uses < it.maxUses } == true

    /** The last tier whose experience [experience] has reached. */
    private fun tierFor(experience: Int): Int = offers?.tierExp?.indexOfLast { experience >= it }?.coerceAtLeast(0) ?: 0

    /**
     * One use of the offer at [index], as the game's notifyTrade: its
     * uses, then, for a grown trader, its experience and level, the
     * emeralds it was paid, and the experience the player gets.
     */
    fun traded(index: Int, baby: Boolean, random: Random): Traded? {
        val all = offers ?: return null
        val offer = all.list.getOrNull(index) ?: return null
        offer.uses++
        if (baby) return Traded(0, false)
        var orbs = ORBS_BASE + random.nextInt(ORBS_RANDOM)
        val before = tier
        if (tier < maxTier) {
            experience += offer.traderExp
            val next = tierFor(experience)
            if (next > tier) {
                tier = next
                orbs += LEVEL_UP_ORBS
                all.levelTimer = LEVEL_UP_TICKS
            }
        }
        if (offer.buyA.item.name == EMERALD) all.riches += offer.buyA.count
        return Traded(if (offer.rewardExp) orbs else 0, tier != before)
    }

    /**
     * Keeps the offers in step with the trade table: none without one,
     * made as it comes or changes, restocked once each time
     * `trade_resupply` comes, and a level up's reward counted down while
     * no one trades. Returns whether the window must close.
     */
    fun tick(table: TradeTableComponent?, resupplying: Boolean, make: (String) -> Offers?): Boolean {
        if (table == null) {
            val open = player != null
            offers = null
            player = null
            return open
        }
        val had = offers
        if (had == null || had.path != table.table && !(had.path.isEmpty() && had.list.isNotEmpty())) {
            val made = make(table.table) ?: return false
            made.riches = had?.riches ?: 0
            offers = made
            maxTier = maxOf(0, made.tierExp.size - 1)
            tier = minOf(tier, maxTier)
        } else if (had.path.isEmpty()) {
            had.path = table.table
        }
        val all = offers ?: return false
        if (resupplying && !all.resupplied) {
            all.resupply()
            all.resupplied = true
        } else if (!resupplying) {
            all.resupplied = false
        }
        if (player == null && all.levelTimer > 0) {
            all.levelTimer--
            if (all.levelTimer == 0) all.rewardDue = true
        }
        return false
    }

    /** Whether a level up's Regeneration is due, which it then isn't. */
    fun takeReward(): Boolean {
        val all = offers ?: return false
        return all.rewardDue.also { all.rewardDue = false }
    }

    /** What's saved of it, as the game keeps it on the mob. */
    fun save(tag: org.cloudburstmc.nbt.NbtMapBuilder) {
        if (tier != 0 || offers != null) {
            tag.putInt("TradeTier", tier)
            tag.putInt("TradeExperience", experience)
        }
        if (cured.any { it != 0 }) {
            tag.putInt("LowTierCuredDiscount", cured[0])
            tag.putInt("HighTierCuredDiscount", cured[1])
            tag.putInt("NearbyCuredDiscount", cured[2])
        }
        offers?.let {
            tag.putCompound("Offers", it.nbt(window = false))
            tag.putInt("Riches", it.riches)
            tag.putString("TradeTablePath", it.path)
        }
    }

    /** Takes back what [save] kept. */
    fun load(tag: NbtMap, items: ItemStacks) {
        tier = tag.getInt("TradeTier")
        experience = tag.getInt("TradeExperience")
        cured[0] = tag.getInt("LowTierCuredDiscount")
        cured[1] = tag.getInt("HighTierCuredDiscount")
        cured[2] = tag.getInt("NearbyCuredDiscount")
        val saved = tag.getCompound("Offers").takeIf { it.isNotEmpty() } ?: return
        val loaded = Offers.fromNbt(saved, items)
        loaded.riches = tag.getInt("Riches")
        loaded.path = tag.getString("TradeTablePath")
        maxTier = maxOf(0, loaded.tierExp.size - 1)
        offers = loaded
    }
}
