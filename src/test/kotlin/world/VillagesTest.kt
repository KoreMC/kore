package org.koremc.world

import org.koremc.entity.BED_POI
import org.koremc.entity.JOB_POI
import org.koremc.entity.MEETING_POI
import org.koremc.entity.SLEEPING_FLAG
import org.koremc.entity.pathSettings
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
        world.drops = Drops(data.items, data.creative, data.blocks)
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
    private fun villager(x: Float, z: Float, job: String = "unskilled"): Mob {
        val mob = world.spawnMob(MobKind.VILLAGER, Vec3(x, ground.toFloat(), z))
        assertTrue(mob.restoreGroups(listOf("+villager_skin_1", "+adult", "+make_and_receive_love", "+$job", "+behavior_peasant", "+basic_schedule")))
        return mob
    }

    private val random = Random(7)

    private fun tick(times: Int) = repeat(times) {
        world.tickMobs(items, random)
        world.tickItems()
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

    /** A wall of stone two high along z = [z], with an oak door in it at x = 0. */
    private fun wallWithDoor(z: Int) {
        for (x in -12..12) for (y in 0..1) world[BlockPos(x, ground + y, z)] = block("minecraft:stone")
        world[BlockPos(0, ground, z)] = block("minecraft:wooden_door", "minecraft:cardinal_direction" to "west", "upper_block_bit" to 0.toByte())
        world[BlockPos(0, ground + 1, z)] = block("minecraft:wooden_door", "minecraft:cardinal_direction" to "west", "upper_block_bit" to 1.toByte())
    }

    private fun open(pos: BlockPos) = world.stateAt(pos)?.properties?.get("open_bit") == 1.toByte()

    @Test
    fun `a villager opens a door on its way through and shuts it behind it`() {
        wallWithDoor(4)
        bed(0, 8)
        val mob = villager(0.5f, 0.5f)
        var opened = false
        repeat(2400) {
            tick(1)
            if (open(BlockPos(0, ground, 4))) opened = true
            else if (opened && mob.position.z > 5f) return
            if (it == 400) world.time = 13000
        }
        error("opened $opened, at ${mob.position}, door open ${open(BlockPos(0, ground, 4))}")
    }

    @Test
    fun `a farmer harvests grown wheat and plants seeds on empty farmland`() {
        bed(6, 0)
        world[BlockPos(0, ground, -4)] = block("minecraft:composter")
        for (x in -1..1) for (z in 2..3) world[BlockPos(x, ground - 1, z)] = block("minecraft:farmland")
        world[BlockPos(-1, ground, 2)] = block("minecraft:wheat", "growth" to 7)
        val mob = villager(0.5f, 0.5f)
        mob.inventory[0] = items.of("minecraft:wheat_seeds", 8)
        tick(400)
        assertEquals("farmer", mob.dweller?.profession)

        repeat(6000) {
            tick(1)
            val planted = (-1..1).sumOf { x -> (2..3).count { z -> world.stateAt(BlockPos(x, ground, z))?.name == "minecraft:wheat" } }
            val ripe = world.stateAt(BlockPos(-1, ground, 2))?.properties?.get("growth") == 7
            if (planted >= 4 && !ripe) return
        }
        error("crops: ${(-1..1).flatMap { x -> (2..3).map { z -> world.stateAt(BlockPos(x, ground, z))?.let { it.name to it.properties["growth"] } } }}")
    }

    @Test
    fun `a bell rung near villagers sends them to hide in their beds`() {
        bed(6, 0)
        world[BlockPos(-6, ground, 0)] = block("minecraft:bell")
        val mob = villager(-3.5f, 0.5f)
        tick(400)
        assertNotNull(mob.dweller?.poi(BED_POI))
        // Back by the bell before it rings.
        mob.teleport(Vec3(-4.5f, ground.toFloat(), 0.5f))

        assertNotNull(world.ringBell(BlockPos(-6, ground, 0), 0f), "the bell rings")
        assertTrue(mob.dweller!!.hideTriggered, "the ring calls it to hide")
        repeat(600) {
            tick(1)
            val p = mob.position
            if (kotlin.math.abs(p.x - 6.5f) < 1.5f && kotlin.math.abs(p.z - 1f) < 1.5f) return
        }
        error("it never hid; at ${mob.position}, goals ${mob.brain.goals().filter { it.second }.map { it.first::class.simpleName }}")
    }

    @Test
    fun `a farmer holds up what it would sell for the wheat a player near it holds`() {
        bed(6, 0)
        world[BlockPos(0, ground, -4)] = block("minecraft:composter")
        val mob = villager(0.5f, 0.5f)
        tick(400)
        val wants = mob.trading.offers!!.list.first { it.tier == 0 }
        val player = org.koremc.entity.Seen(99, floatArrayOf(2.5f, ground.toFloat(), 0.5f), held = wants.buyA.item.name)
        repeat(400) {
            world.tickMobs(items, random, listOf(player))
            world.time++
            if (mob.shownHand?.item?.name == wants.sell.item.name) return
        }
        error("it never showed ${wants.sell.item.name}; shows ${mob.shownHand?.item?.name}")
    }

    @Test
    fun `a villager with bread to spare throws some to one with none`() {
        bed(6, 0)
        bed(8, 0)
        // Both see the bread land; the one that ticks first, the first spawned, gets there first.
        val taker = villager(1.5f, 0.5f)
        val giver = villager(0.5f, 0.5f)
        giver.inventory[0] = items.of("minecraft:bread", 30)
        repeat(2400) {
            tick(1)
            if (taker.inventory.any { it?.item?.name == "minecraft:bread" }) {
                assertTrue((giver.inventory[0]?.count ?: 0) < 30, "the bread came from the giver")
                return
            }
        }
        error("no bread shared: giver ${giver.inventory.toList()}, ground ${world.items.map { it.stack }}")
    }

    @Test
    fun `a cured zombie villager keeps its job and gives its cure discounts to it and its neighbours`() {
        val near = villager(12.5f, 8.5f, "farmer")
        val far = villager(30.5f, 8.5f, "farmer")
        val zombie = world.spawnMob(MobKind.ZOMBIE_VILLAGER, Vec3(8.5f, ground.toFloat(), 8.5f))
        assertTrue(zombie.restoreGroups(listOf("+adult", "+farmer")))
        zombie.effects.set(EffectLevel(Effect.WEAKNESS, 0), 600)
        assertTrue("weakness" in zombie.effectNames)
        // A golden apple given, as its interaction's event adds.
        zombie.runEvent("villager_converted")
        assertNotNull(zombie.traits.spellEffects, "the cure's strength comes with it")
        assertNotNull(zombie.transformation)
        tick(1)
        assertTrue("weakness" !in zombie.effectNames, "the cure took its weakness")
        assertTrue("strength" in zombie.effectNames, "and gave it strength")
        val left = assertNotNull(zombie.transformLeft)
        assertTrue(left in 3500..6000, "three to five minutes: $left")
        zombie.transformLeft = 1
        tick(1)
        val cured = world.mobs.single { it.kind == MobKind.VILLAGER && it !== near && it !== far }
        assertNull(world.mobWith(zombie.id))
        assertTrue("farmer" in cured.traits.families, "entity_transformed read the old mob's family")
        assertEquals(listOf(-25, -20, 0), cured.trading.cured.toList(), "its cure, held to the most")
        assertEquals(listOf(-25, 0, 0), near.trading.cured.toList(), "the nearby step")
        assertEquals(listOf(0, 0, 0), far.trading.cured.toList(), "past 16 blocks")
    }
}
