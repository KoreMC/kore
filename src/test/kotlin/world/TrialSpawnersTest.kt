package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Trial spawners, and the items ominous ones hang, in a flat world of the game's own blocks. */
class TrialSpawnersTest {
    private val data get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks
    private val random = Random(5)

    private val at = BlockPos(0, MIN_Y + 3, 0)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf("minecraft:stone", "minecraft:dirt", "minecraft:grass_block").map(::block), traits = data.traits)
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private fun state() = world.stateAt(at)?.properties?.get("trial_spawner_state")

    private val player = TrialPlayer(91, 9, Vec3(at.x + 0.5f, at.y + 1.62f, at.z + 3.5f), Vec3(at.x + 0.5f, at.y.toFloat(), at.z + 3.5f))

    private fun tick(players: List<TrialPlayer> = listOf(player)): TrialsDid {
        world.gameTime++
        return TrialsDid().also {
            world.tickTrialSpawners(players, items, data.enchantments, random, it)
            world.tickOminousItems(random, it)
        }
    }

    @Test
    fun `the configs BDS registers are its own`() {
        val breeze = assertNotNull(TrialConfig.named("minecraft:trial_chamber/breeze/ominous"))
        assertEquals(4f, breeze.totalMobs)
        assertEquals("minecraft:breeze", breeze.potentials.single().type)
        assertEquals(listOf(3, 7), breeze.eject.map { it.second })
        val stray = assertNotNull(TrialConfig.named("minecraft:trial_chamber/slow_ranged/stray/normal"))
        assertEquals(160, stray.ticksBetweenSpawn)
        assertEquals(null, stray.potentials.single().equipment, "only an ominous one's mobs wear the trial's gear")
        assertEquals(2, TrialConfig.named("minecraft:trial_chamber/small_melee/slime/normal")?.potentials?.size)
        assertEquals(null, TrialConfig.named("minecraft:trial_chamber/nothing/normal"))
    }

    @Test
    fun `a trial starts for a player in sight, spawns its mobs, and rewards each player once they're beaten`() {
        world[at] = block(TRIAL_SPAWNER)
        assertTrue(world.setTrialSpawnerMob(at, "minecraft:zombie"))
        repeat(5) { tick(emptyList()) }
        assertEquals(1, state(), "it waits for players")

        var ticks = 0
        val found = mutableListOf<TrialsDid>()
        while (state() != 2 && ticks++ < 100) found += tick()
        assertEquals(2, state(), "a player near and in sight starts the trial")
        assertTrue(found.any { did -> did.events.any { it.second == 3611 } })

        // Each mob that comes is beaten at once.
        var spawned = 0
        ticks = 0
        while (state() == 2 && ticks++ < 2000) {
            tick()
            for (mob in world.mobs.toList()) {
                assertEquals(MobKind.ZOMBIE, mob.kind)
                spawned++
                world.removeMob(mob.id)
            }
        }
        assertEquals(6, spawned, "six mobs for one player")
        assertEquals(3, state(), "waiting to reward")

        ticks = 0
        while (state() != 5 && ticks++ < 500) tick()
        assertEquals(5, state(), "cooling down once its one player's rewarded")
        assertTrue(world.items.isNotEmpty(), "the reward came out")

        val saved = assertNotNull(world.savedBlockEntity(at))
        world.trialSpawners.clear()
        world.restoreBlockEntity(saved, items)
        assertEquals("minecraft:zombie", world.trialSpawners[at]?.spawnData?.type, "kept over a save")
        assertTrue(world.trialSpawners[at]!!.cooldownEndAt > world.gameTime)
    }

    @Test
    fun `a player with Bad Omen trades it for Trial Omen, which turns the spawner ominous, and an ominous one hangs items that fall`() {
        world[at] = block(TRIAL_SPAWNER)
        world.setTrialSpawnerMob(at, "minecraft:zombie")
        val omened = player.copy(badOmen = 1)
        var ticks = 0
        val omens = mutableListOf<Pair<Long, Int>>()
        while (world.stateAt(at)?.properties?.get("ominous") != bit(true) && ticks++ < 100) omens += tick(listOf(omened)).omens
        assertEquals(bit(true), world.stateAt(at)?.properties?.get("ominous"))
        assertEquals(listOf(9L to 36000), omens, "two levels of Bad Omen give 36000 ticks of Trial Omen")

        val hung = mutableListOf<TrialsDid>()
        ticks = 0
        while (world.ominousItems.isEmpty() && ticks++ < 400) {
            // Its mobs live, so the trial goes on.
            hung += tick(listOf(player.copy(trialOmen = true)))
        }
        val item = world.ominousItems.single()
        assertTrue(item.position.y > player.feet.y + 1.52f, "it hangs over a head")
        repeat(item.left) { tick(emptyList()) }
        assertTrue(world.ominousItems.isEmpty(), "it fell")
        assertTrue(world.items.isNotEmpty() || world.projectiles.isNotEmpty())
    }
}
