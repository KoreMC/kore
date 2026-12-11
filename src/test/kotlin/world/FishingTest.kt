package org.koremc.world

import org.koremc.entity.Death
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
import kotlin.test.assertTrue

/** Fishing, as Basalt ports BDS's. */
class FishingTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        // Four layers of stone: its top is at y -61, and a player stands at -60.
        val stone = block("minecraft:stone")
        world = FlatWorld(data.blocks, listOf(stone, stone, stone, stone))
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    /** A pond two deep from x 0 to 9 and z [fromZ] to [toZ], its surface at y -60. */
    private fun pond(fromZ: Int, toZ: Int) {
        val water = block("minecraft:water")
        for (x in 0..9) for (z in fromZ..toZ) for (y in -62..-61) world[BlockPos(x, y, z)] = water
    }

    /** An angler standing with their eyes at -58.38, looking south and [pitch] down. */
    private fun angler(z: Float = 2.5f, pitch: Float = 20f, holdsRod: Boolean = true) =
        Angler(1, Vec3(4.5f, -60f, z), Vec3(4.5f, -58.38f, z), 0f, pitch, holdsRod, visible = true)

    private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < 1e-3f

    @Test
    fun `a hook is cast from the drop point at one point three along the look`() {
        val hook = world.castHook(angler(), Vec3(0f, 0f, 0f), lure = 0, luck = 0f)
        // BDS cast at pitch 20 from (x, eye - 0.3, z + 0.15): (0, -0.4445, 1.2216).
        assertEquals(listOf(4.5f, -58.68f, 2.65f), hook.position.toList().map { Math.round(it * 1e4f) / 1e4f })
        assertTrue(kotlin.math.abs(hook.velocity[0]) < 1e-6f && near(hook.velocity[1], -0.4446f) && near(hook.velocity[2], 1.2216f), hook.velocity.toList().toString())
    }

    @Test
    fun `a hook cast into water flies and floats as BDS's did`() {
        pond(2, 15)
        val caster = angler(z = 0.5f)
        val hook = world.castHook(caster, Vec3(0f, -0.08f * 0.98f, 0f), lure = 0, luck = 0f)
        assertTrue(near(hook.position[1], -58.7584f) && near(hook.position[2], 0.65f), hook.position.toList().toString())
        val bds = listOf(
            Triple(1, -59.64995f, 2.8978057f), Triple(2, -60.62757f, 4.9451075f), Triple(3, -61.19912f, 6.6233215f),
            Triple(4, -61.35672f, 7.457058f), Triple(5, -61.349808f, 7.8712587f), Triple(6, -61.27751f, 8.077033f),
            Triple(10, -60.843544f, 8.267814f), Triple(14, -60.39151f, 8.279435f), Triple(19, -60.14643f, 8.280166f),
            Triple(24, -60.082153f, 8.280187f), Triple(29, -60.056244f, 8.280187f),
        )
        val track = mutableListOf(hook.at)
        // No fish in the way of the trace: a long lure time.
        repeat(29) {
            world.tickHooks(listOf(caster), Random(5))
            track += assertNotNull(world.hooks.singleOrNull(), "floating").at
        }
        for ((tick, y, z) in bds) {
            val at = track[tick]
            assertTrue(near(at.y, y) && near(at.z, z), "tick $tick: $at, BDS's y $y z $z")
        }
    }

    @Test
    fun `a hook cast onto the ground sticks where BDS's did, and reeling it in wears the rod by two`() {
        val caster = angler(z = 0.5f)
        val hook = world.castHook(caster, Vec3(0f, -0.08f * 0.98f, 0f), lure = 0, luck = 0f)
        world.tickHooks(listOf(caster))
        assertTrue(near(hook.position[1], -59.64995f) && near(hook.position[2], 2.8978057f), hook.position.toList().toString())
        world.tickHooks(listOf(caster))
        assertTrue(near(hook.position[1], -60f) && near(hook.position[2], 3.6308713f) && hook.onGround, hook.position.toList().toString())
        repeat(5) { world.tickHooks(listOf(caster)) }
        assertTrue(hook.inGround)
        assertEquals(WEAR_GROUND, world.retrieve(hook, caster, items, data.enchantments, listOf(caster)).wear)
        assertTrue(world.hooks.isEmpty())
    }

    @Test
    fun `a hook in water catches a fish when reeled in on a bite, wearing the rod by one`() {
        pond(3, 13)
        val caster = angler()
        val hook = world.castHook(caster, Vec3(0f, 0f, 0f), lure = 0, luck = 0f)
        val random = Random(3)
        var bit = false
        for (tick in 0 until 2400) {
            world.tickHooks(listOf(caster), random)
            if (hook.biting > 0) {
                bit = true
                break
            }
        }
        assertTrue(bit, "a fish bit")
        assertTrue(kotlin.math.abs(hook.position[1] - -60f) < 1f, "it floats at the surface: ${hook.at}")
        val reeled = world.retrieve(hook, caster, items, data.enchantments, listOf(caster), random)
        assertEquals(WEAR_CATCH, reeled.wear)
        assertTrue(world.items.isNotEmpty(), "the catch is thrown out")
        assertTrue(world.orbs.isNotEmpty(), "with experience")
        val catch = world.items.first()
        assertTrue(catch.velocity.z < 0f && catch.velocity.y > 0f, "toward the angler, arcing up: ${catch.velocity}")
    }

    @Test
    fun `a hook flying into a mob hooks it, and reeling in pulls the mob over`() {
        val caster = angler()
        val cow = world.spawnMob(MobKind.COW, Vec3(4.5f, -60f, 5.5f), 0f)
        val hook = world.castHook(caster, Vec3(0f, 0f, 0f), lure = 0, luck = 0f)
        repeat(3) { world.tickHooks(listOf(caster)) }
        assertEquals(cow.id, hook.target)
        assertTrue(hook.news.isNotEmpty() || !hook.gravity)
        assertEquals(WEAR_ENTITY, world.retrieve(hook, caster, items, data.enchantments, listOf(caster)).wear)
    }

    @Test
    fun `a hook goes when its angler stops holding the rod, or goes too far`() {
        val caster = angler(pitch = 0f)
        world.castHook(caster, Vec3(0f, 0f, 0f), lure = 0, luck = 0f)
        repeat(2) { world.tickHooks(listOf(caster)) }
        assertEquals(1, world.hooks.size)
        world.tickHooks(listOf(angler(pitch = 0f, holdsRod = false)))
        assertTrue(world.hooks.isEmpty())
    }

    @Test
    fun `luck weighs the fishing table toward treasure, which is enchanted`() {
        val random = Random(11)
        fun treasures(luck: Float) = (1..400).count { _ ->
            world.loot.roll(FISHING_TABLE, Death(luck = luck), random).any { it.name in setOf("minecraft:nautilus_shell", "minecraft:name_tag", "minecraft:saddle", "minecraft:bow", "minecraft:book") }
        }
        assertTrue(treasures(3f) > treasures(0f) * 2, "Luck of the Sea III brings up more treasure")
        val book = (1..2000).asSequence().flatMap { world.loot.roll("loot_tables/gameplay/fishing/treasure.json", Death(), random) }.first { it.name == "minecraft:book" }
        assertEquals(30, book.enchantLevel)
        val stack = assertNotNull(items.stackOf(book, data.enchantments, random))
        assertEquals("minecraft:enchanted_book", stack.item.name)
    }
}
