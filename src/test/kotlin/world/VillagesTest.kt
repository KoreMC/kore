package org.koremc.world

import org.koremc.entity.BED_POI
import org.koremc.entity.JOB_POI
import org.koremc.entity.MEETING_POI
import org.koremc.entity.SLEEPING_FLAG
import org.koremc.registry.BlockState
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

/** Villages: the places villagers claim, the jobs those give them, and their days of work, sleep and babies. */
class VillagesTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks
    private val ground = MIN_Y + 6

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, List(5) { block("minecraft:dirt") } + block("minecraft:grass_block"), traits = data.traits)
        world.entities = data.entities
        world.loot = data.loot
        world.enchantments = data.enchantments
        world.trades = data.trades
        world.time = 1000
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String, vararg properties: Pair<String, Any>): BlockState =
        if (properties.isEmpty()) data.blocks.defaultOf(name) ?: error("no block $name")
        else data.blocks.find(name, (data.blocks.defaultOf(name) ?: error("no block $name")).properties + properties) ?: error("no $name ${properties.toList()}")

    /** A bed facing south, its foot at [x], [z] and its head one block on. */
    private fun bed(x: Int, z: Int) {
        world[BlockPos(x, ground, z)] = block("minecraft:bed", "direction" to 0, "head_piece_bit" to 0.toByte())
        world[BlockPos(x, ground, z + 1)] = block("minecraft:bed", "direction" to 0, "head_piece_bit" to 1.toByte())
    }

    /** A grown villager with no job yet. */
    private fun villager(x: Float, z: Float): Mob {
        val mob = world.spawnMob(MobKind.VILLAGER, Vec3(x, ground.toFloat(), z))
        assertTrue(mob.restoreGroups(listOf("+villager_skin_1", "+adult", "+make_and_receive_love", "+unskilled", "+behavior_peasant", "+basic_schedule")))
        return mob
    }

    private val random = Random(7)

    private fun tick(times: Int) = repeat(times) {
        world.tickMobs(items, random)
        world.time++
    }

    @Test
    fun `a villager by a bed, a bell and a composter claims them and becomes a farmer`() {
        bed(3, 0)
        world[BlockPos(-3, ground, 0)] = block("minecraft:bell")
        world[BlockPos(0, ground, 4)] = block("minecraft:composter")
        val mob = villager(0.5f, 0.5f)

        tick(400)

        val village = assertNotNull(world.villages.all.singleOrNull(), "a bed founds a village")
        assertEquals(1, village.beds)
        val dweller = assertNotNull(mob.dweller)
        assertEquals(BlockPos(3, ground, 1), dweller.poi(BED_POI)?.let { BlockPos(it.x, it.y, it.z) }, "it claims the bed by its head")
        assertNotNull(dweller.poi(MEETING_POI))
        assertNotNull(dweller.poi(JOB_POI))
        assertEquals("farmer", dweller.profession)
        assertEquals("trading/economy_trades/farmer_trades.json", mob.traits.tradeTable?.table, "its job site made it a farmer")
    }

    @Test
    fun `a villager whose job site goes loses its job, unless it has traded`() {
        bed(3, 0)
        world[BlockPos(0, ground, 4)] = block("minecraft:composter")
        world[BlockPos(0, ground, -4)] = block("minecraft:lectern")
        val idle = villager(0.5f, 0.5f)
        val trader = villager(1.5f, 0.5f)
        tick(400)
        val jobs = listOf(idle, trader).map { it.dweller?.profession }
        assertTrue(jobs.containsAll(listOf("farmer", "librarian")), "each takes a site: $jobs")
        // One trades, and is locked into its job.
        trader.trading.experience = 1

        world[BlockPos(0, ground, 4)] = block("minecraft:air")
        world[BlockPos(0, ground, -4)] = block("minecraft:air")
        tick(60)

        assertNull(idle.dweller?.profession, "the one that never traded is jobless again")
        assertNull(idle.traits.tradeTable)
        assertNotNull(trader.dweller?.profession, "the one that traded keeps its job")
        assertNotNull(trader.traits.tradeTable)
    }

    @Test
    fun `at night a villager goes to bed and sleeps, and gets up in the morning`() {
        bed(3, 0)
        val mob = villager(0.5f, 0.5f)
        tick(400)
        assertNotNull(mob.dweller?.poi(BED_POI))

        world.time = 13000
        var slept = false
        repeat(1200) {
            tick(1)
            slept = slept || mob.brain.flag(SLEEPING_FLAG)
        }
        assertTrue(slept, "it lay down in its bed")

        world.time = 23999
        tick(400)
        assertTrue(!mob.brain.flag(SLEEPING_FLAG), "it got up")
    }

    @Test
    fun `working at its job site restocks a farmer's trades`() {
        bed(3, 0)
        world[BlockPos(0, ground, 4)] = block("minecraft:composter")
        val mob = villager(0.5f, 0.5f)
        tick(400)
        val offers = assertNotNull(mob.trading.offers, "the farmer has offers")
        offers.list.forEach { it.uses = it.maxUses }

        // Gathering at the bell in the afternoon, then back to work.
        world.time = 8000
        tick(100)
        world.time = 10000
        repeat(2400) {
            tick(1)
            if (mob.trading.offers!!.list.all { it.uses == 0 }) return
        }
        error("it never restocked; worked at ${mob.dweller?.workedAt}")
    }

    @Test
    fun `two villagers with bread and room in their village have a baby`() {
        for (x in listOf(3, 5, 7)) bed(x, 0)
        val a = villager(0.5f, 0.5f)
        val b = villager(1.5f, 0.5f)
        for (mob in listOf(a, b)) mob.inventory[0] = items.of("minecraft:bread", 6)
        world.time = 2000
        repeat(6000) {
            tick(1)
            if (world.mobs.count { it.kind == MobKind.VILLAGER } > 2) {
                val baby = world.mobs.first { it.kind == MobKind.VILLAGER && it !== a && it !== b }
                assertTrue(baby.baby)
                assertTrue(listOf(a, b).any { (it.inventory[0]?.count ?: 0) < 6 }, "one of them ate their bread")
                return
            }
        }
        error("no baby came: ${listOf(a, b).map { m -> m.brain.goals().filter { g -> g.second }.map { g -> g.first::class.simpleName } }}")
    }
}
