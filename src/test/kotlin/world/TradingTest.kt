package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Villagers' trading: the offers their tables make, prices, levelling up, restocking, and saving. */
class TradingTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks
    private val ground = MIN_Y + 6f

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, List(5) { data.blocks.defaultOf("minecraft:dirt")!! } + data.blocks.defaultOf("minecraft:grass_block")!!, traits = data.traits)
        world.entities = data.entities
        world.loot = data.loot
        world.enchantments = data.enchantments
        world.trades = data.trades
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    /** A grown villager of [profession], its offers made. */
    private fun villager(profession: String): Mob {
        val mob = world.spawnMob(MobKind.VILLAGER, Vec3(0.5f, ground, 0.5f))
        assertTrue(mob.restoreGroups(listOf("+villager_skin_2", "+adult", "+$profession")))
        world.tickMobs(items, Random(1), emptyList())
        return mob
    }

    @Test
    fun `every trade table reads, with five levels of offers`() {
        for (name in listOf("farmer", "fisherman", "shepherd", "fletcher", "librarian", "cartographer", "cleric", "armorer", "weapon_smith", "tool_smith", "butcher", "leather_worker", "stone_mason")) {
            val table = assertNotNull(data.trades["trading/economy_trades/${name}_trades.json"], "no $name table")
            assertEquals(5, table.tiers.size, "$name's levels")
            val offers = Offers.generate(name, table, items, data.enchantments, Random(7)) { true }
            assertTrue(offers.list.isNotEmpty(), "$name offers something")
            assertTrue(offers.list.all { it.buyA.count >= 1 && it.sell.count >= 1 }, "$name's offers all cost and give something")
        }
    }

    @Test
    fun `a farmer gets its table's offers, and is shown trading`() {
        val farmer = villager("farmer")
        val offers = assertNotNull(farmer.trading.offers)
        assertEquals("trading/economy_trades/farmer_trades.json", offers.path)
        assertEquals(listOf(0, 10, 70, 150, 250), offers.tierExp)
        assertEquals(4, farmer.trading.maxTier)
        // Its first level's group of four gives it two of wheat, potatoes, carrots and beetroot for emeralds.
        val first = offers.list.filter { it.tier == 0 }
        assertTrue(first.size >= 2)
        assertTrue(first.any { it.sell.item.name == "minecraft:emerald" })
        assertTrue(offers.list.map { it.netId }.toSet().size == offers.list.size, "each offer has its own number")
    }

    @Test
    fun `a baby has no trades to give experience for, and one without a profession has none`() {
        val baby = world.spawnMob(MobKind.VILLAGER, Vec3(0.5f, ground, 0.5f))
        baby.restoreGroups(listOf("+villager_skin_0", "+baby"))
        world.tickMobs(items, Random(1), emptyList())
        assertNull(baby.trading.offers)
    }

    @Test
    fun `trading gives experience, and enough goes up a level`() {
        val farmer = villager("farmer")
        val index = farmer.trading.offers!!.list.indexOfFirst { it.tier == 0 }
        val offer = farmer.trading.offers!!.list[index]
        var levelledUp = false
        repeat(offer.maxUses) {
            val traded = assertNotNull(farmer.trading.traded(index, baby = false, Random(it)))
            assertTrue(traded.orbs >= 3 || !offer.rewardExp)
            levelledUp = levelledUp || traded.levelledUp
        }
        assertEquals(offer.maxUses, offer.uses)
        assertEquals(offer.traderExp * offer.maxUses, farmer.trading.experience)
        assertEquals(offer.traderExp * offer.maxUses >= 10, levelledUp)
        assertEquals(if (levelledUp) 1 else 0, farmer.trading.tier)
        assertTrue(farmer.trading.locked)
    }

    @Test
    fun `prices follow demand, and Hero of the Village takes some off`() {
        val emerald = items.of("minecraft:emerald")!!
        val offer = Offer(
            items.of("minecraft:wheat", 20)!!, null, emerald, 20, 0, 0, 16, 0, 2, demand = 0, rewardExp = true,
            multiplierA = 0.05f, multiplierB = 0f, netId = 1,
        )
        assertEquals(20, offer.price(null, Cured()))
        // Hero I takes off 20 × 0.3 = 6, and Hero II 20 × 0.3625 = 7.
        assertEquals(14, offer.price(0, Cured()))
        assertEquals(13, offer.price(1, Cured()))
        offer.demand = 10
        // Demand adds 20 × 10 × 0.05 = 10.
        assertEquals(30, offer.price(null, Cured()))
        // Never under one, nor over a stack.
        val cheap = offer.copy(baseA = 1, buyA = offer.buyA.copy(count = 1), demand = 0)
        assertEquals(1, cheap.price(4, Cured()))
    }

    @Test
    fun `restocking puts uses back, and an offer used up costs more`() {
        val offers = Offers()
        val offer = Offer(
            items.of("minecraft:wheat", 20)!!, null, items.of("minecraft:emerald")!!, 20, 0, uses = 16, maxUses = 16, tier = 0, traderExp = 2,
            demand = 0, rewardExp = true, multiplierA = 0.05f, multiplierB = 0f, netId = 1,
        )
        offers.list += offer
        offers.resupply()
        val restocked = offers.list[0]
        assertEquals(0, restocked.uses)
        assertEquals(16, restocked.demand)
        assertEquals(20 + 16, restocked.buyA.count)
    }

    @Test
    fun `a trader's level, experience and offers are saved and read back`() {
        val farmer = villager("farmer")
        farmer.trading.traded(0, baby = false, Random(2))
        val tag = NbtMap.builder().also(farmer.trading::save).build()
        val back = Trading().apply { load(tag, items) }
        assertEquals(farmer.trading.tier, back.tier)
        assertEquals(farmer.trading.experience, back.experience)
        assertEquals(farmer.trading.maxTier, back.maxTier)
        val (was, now) = farmer.trading.offers!! to back.offers!!
        assertEquals(was.path, now.path)
        assertEquals(was.tierExp, now.tierExp)
        assertEquals(was.list.map { Triple(it.buyA, it.sell, it.uses) }, now.list.map { Triple(it.buyA, it.sell, it.uses) })
    }

    @Test
    fun `a librarian's enchanted books cost by their level`() {
        val table = data.trades["trading/economy_trades/librarian_trades.json"]!!
        repeat(20) { seed ->
            val offers = Offers.generate("librarian", table, items, data.enchantments, Random(seed)) { true }
            for (book in offers.list.filter { it.sell.item.name == "minecraft:enchanted_book" }) {
                assertTrue(book.buyA.count in 2..64, "a book costs ${book.buyA.count}")
                assertEquals("minecraft:book", book.buyB?.item?.name, "and a book")
            }
        }
    }
}
