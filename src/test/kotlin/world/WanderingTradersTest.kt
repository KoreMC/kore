package org.koremc.world

import org.koremc.entity.Seen
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wandering traders: the daily roll that brings one, its llamas, its milk, and its going. */
class WanderingTradersTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks
    private val ground = MIN_Y + 6
    private val random = Random(11)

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

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private fun tick(times: Int, players: List<Seen> = emptyList()) = repeat(times) {
        world.tickMobs(items, random, players)
        world.time++
        world.gameTime++
    }

    @Test
    fun `the first day never brings a trader, and the days count on`() {
        world.tickWanderingTrader(listOf(Vec3(0.5f, ground.toFloat(), 0.5f)), random)
        assertFalse(world.traders.spawning, "day 0's chance is none")
        assertEquals(1, world.traders.days)
        assertEquals(world.gameTime + 24_000, world.traders.nextCheck)
        assertTrue(world.traders.unsaved)
        // Not again until a day has gone.
        world.tickWanderingTrader(listOf(Vec3(0.5f, ground.toFloat(), 0.5f)), random)
        assertEquals(1, world.traders.days)
    }

    @Test
    fun `a trader due comes beside a village's bell, leading two llamas`() {
        // A villager by a bed and a bell makes a village.
        world[BlockPos(3, ground, 0)] = data.blocks.find("minecraft:bed", block("minecraft:bed").properties + ("direction" to 0) + ("head_piece_bit" to 0.toByte()))!!
        world[BlockPos(3, ground, 1)] = data.blocks.find("minecraft:bed", block("minecraft:bed").properties + ("direction" to 0) + ("head_piece_bit" to 1.toByte()))!!
        world[BlockPos(-3, ground, 0)] = block("minecraft:bell")
        world.spawnMob(MobKind.VILLAGER, Vec3(0.5f, ground.toFloat(), 0.5f), random = random)
        tick(400)
        val bell = assertNotNull(world.villages.all.singleOrNull()?.bells?.singleOrNull(), "the villager claimed the bell")

        world.traders.spawning = true
        world.tickWanderingTrader(listOf(Vec3(0.5f, ground.toFloat(), 0.5f)), random)
        val trader = assertNotNull(world.traders.existing?.let(world::mobWith), "it came")
        assertEquals(MobKind.WANDERING_TRADER, trader.kind)
        assertFalse(world.traders.spawning)
        assertTrue(kotlin.math.abs(trader.position.x - (bell.x + 0.5f)) <= 2.5f && kotlin.math.abs(trader.position.z - (bell.z + 0.5f)) <= 2.5f, "beside the bell: ${trader.position}")
        assertTrue(trader.traits.hasComponent("minecraft:managed_wandering_trader"), "the schedule's event marks it")

        tick(1)
        val llamas = world.leashedTo(trader.id)
        assertEquals(2, llamas.size, "its llamas come on its leads")
        assertTrue(llamas.all { it.kind == MobKind.TRADER_LLAMA })
        tick(5)
        assertEquals(2, world.mobs.count { it.kind == MobKind.TRADER_LLAMA }, "only once")
    }

    @Test
    fun `a trader whose time is up goes once no player is near, and takes its llamas`() {
        val trader = world.spawnMob(MobKind.WANDERING_TRADER, Vec3(0.5f, ground.toFloat(), 0.5f), random = random, spawnEvent = "minecraft:scheduled")
        trader.despawns = true
        val near = Seen(1000, floatArrayOf(10.5f, ground.toFloat(), 0.5f))
        tick(2, listOf(near))
        assertEquals(2, world.leashedTo(trader.id).size)
        trader.runEvent("minecraft:start_despawn")
        tick(1, listOf(near))
        assertNotNull(world.mobWith(trader.id), "a player's within 24")

        val far = Seen(1000, floatArrayOf(40.5f, ground.toFloat(), 0.5f))
        tick(1, listOf(far))
        assertNull(world.mobWith(trader.id), "gone with none near")
        assertEquals(0, world.mobs.count { it.kind == MobKind.TRADER_LLAMA }, "its llamas with it")
    }

    @Test
    fun `an invisible trader drinks milk by day, which clears its effects`() {
        val trader = world.spawnMob(MobKind.WANDERING_TRADER, Vec3(0.5f, ground.toFloat(), 0.5f), random = random, spawnEvent = "minecraft:scheduled")
        trader.effects.set(EffectLevel(Effect.INVISIBILITY, 0), 2400)
        repeat(200) {
            tick(1)
            if (trader.effects.all.isEmpty()) return
        }
        error("it never drank: ${trader.effectNames}")
    }
}
