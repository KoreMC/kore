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
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What mobs do to and for those about them: friends joining a fight, a pufferfish's poison, egg stomping, an axolotl's thanks, and the effects they shrug off. */
class MobFriendsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // Five layers of dirt under grass: mobs stand at -58.
    private val ground = MIN_Y + 6f

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, List(5) { block("minecraft:dirt") } + block("minecraft:grass_block"), traits = data.traits)
        world.entities = data.entities
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private fun player(x: Float, y: Float, z: Float, creative: Boolean = false) = Seen(1000, floatArrayOf(x, y, z), creative = creative)

    @Test
    fun `a wolf that's hit calls its pack, who go for the player too`() {
        val hit = world.spawnMob(MobKind.WOLF, Vec3(0.5f, ground, 0.5f))
        val friend = world.spawnMob(MobKind.WOLF, Vec3(6.5f, ground, 0.5f))
        val far = world.spawnMob(MobKind.WOLF, Vec3(60.5f, ground, 0.5f))
        val player = player(2.5f, ground, 2.5f)
        hit.hurt(1f, mutableListOf(), byPlayer = true, attacker = player.id)
        repeat(5) { world.tickMobs(items, Random(it), listOf(player)) }
        assertEquals(player.id, hit.brain.target)
        assertEquals(player.id, friend.brain.target, "a wolf near joins in")
        assertNotEquals(player.id, far.brain.target, "one beyond the range doesn't")
    }

    /** A pool 9 across and 4 deep, its top at the ground, from x 4 and z -4. */
    private fun pool() {
        for (x in 4..12) for (z in -4..4) for (y in MIN_Y + 2..MIN_Y + 5) world[BlockPos(x, y, z)] = block("minecraft:water")
    }

    @Test
    fun `a puffed-up pufferfish poisons a player touching it, but not one in creative`() {
        pool()
        val fish = world.spawnMob(MobKind.PUFFERFISH, Vec3(8.5f, MIN_Y + 3f, 0.5f))
        val touching = player(8.5f, MIN_Y + 3f, 0.5f)
        // It puffs up as the player comes near, then poisons them.
        val news = (0 until 200).flatMap { world.tickMobs(items, Random(it), listOf(player(fish.position.x, fish.position.y, fish.position.z))) }
        val aura = news.mapNotNull { it.aura }.firstOrNull()
        assertEquals(touching.id, aura?.first)
        assertEquals("poison", aura?.second?.effect)
        val creative = player(fish.position.x, fish.position.y, fish.position.z, creative = true)
        val none = (0 until 200).flatMap { world.tickMobs(items, Random(it), listOf(creative)) }
        assertTrue(none.none { it.aura != null })
    }

    @Test
    fun `a zombie stomps a turtle egg until it breaks`() {
        world.time = 18000
        val egg = BlockPos(5, ground.toInt(), 0)
        world[egg] = block("minecraft:turtle_egg")
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(0.5f, ground, 0.5f))
        val news = (0 until 600).flatMap { world.tickMobs(items, Random(it)) }
        assertEquals("minecraft:air", world.stateAt(egg)?.name)
        assertTrue(news.any { it.sound == "block.turtle_egg.break" })
    }

    @Test
    fun `the player who kills what an axolotl fought is thanked with regeneration`() {
        pool()
        val axolotl = world.spawnMob(MobKind.AXOLOTL, Vec3(6.5f, MIN_Y + 3f, 0.5f))
        val prey = world.spawnMob(MobKind.COD, Vec3(10.5f, MIN_Y + 3f, 0.5f))
        val player = player(8.5f, ground, 0.5f)
        axolotl.brain.target = prey.id
        prey.hurt(100f, mutableListOf(), byPlayer = true, attacker = player.id)
        val news = (0 until 3).flatMap { world.tickMobs(items, Random(it), listOf(player)) }
        val thanks = news.mapNotNull { it.regenerates }.firstOrNull()
        assertEquals(player.id, thanks?.first)
        assertEquals(100, thanks?.second)
    }

    @Test
    fun `mobs shrug off the effects their files make them immune to`() {
        val parched = world.spawnMob(MobKind.PARCHED, Vec3(0.5f, ground, 0.5f))
        val cow = world.spawnMob(MobKind.COW, Vec3(4.5f, ground, 0.5f))
        assertFalse(parched.canTake(Effect.POISON))
        assertTrue(cow.canTake(Effect.POISON))
        parched.takePotion(25, 1.0, mutableListOf())
        assertNull(parched.effects[Effect.POISON])
    }
}
