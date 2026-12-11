package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Blocks that react to what's thrown or shot at them, as Basalt ports BDS's. */
class ArrowBlocksTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld

    // One layer of stone: its top is at y -63.
    private val ground = MIN_Y + 1

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
    }

    private fun block(name: String, vararg properties: Pair<String, Any>): BlockState {
        val plain = data.blocks.defaultOf(name) ?: error("no block $name")
        return if (properties.isEmpty()) plain else data.blocks.find(name, plain.properties + properties) ?: error("no $name with $properties")
    }

    private fun tick(times: Int = 1) = repeat(times) {
        world.tickProjectiles(emptyMap())
        world.tickBlocks()
        world.updatePower()
    }

    /** An arrow shot straight down at the middle of the block at [x], [z], from a little above [y]. */
    private fun arrowDown(x: Int, y: Int, z: Int) =
        world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(x + 0.5f, y + 1.5f, z + 0.5f), Vec3(0f, -1f, 0f), ArrowShot(2f))

    @Test
    fun `a target gives off more power the nearer the middle of the face it's hit, as BDS works it out`() {
        val pos = BlockPos(10, 20, 30)
        for ((name, hit, want) in listOf(
            Triple("centre of the top", Vec3(10.5f, 21f, 30.5f), 15),
            Triple("centre of a side", Vec3(10f, 20.5f, 30.5f), 15),
            Triple("halfway along the top", Vec3(10.75f, 21f, 30.5f), 10),
            Triple("along a side face", Vec3(11f, 20.5f, 30.75f), 10),
            Triple("near a corner of the top", Vec3(10.9f, 21f, 30.9f), 3),
            Triple("middle of an edge, where two faces tie", Vec3(10.5f, 21f, 31f), 15),
            Triple("corner", Vec3(11f, 21f, 31f), 4),
            Triple("far outside still gives 1", Vec3(14f, 23f, 30.5f), 1),
        )) assertEquals(want, targetSignal(pos, hit), name)
    }

    @Test
    fun `an arrow in a target powers what's beside it for a second`() {
        val target = BlockPos(2, ground, 2)
        val lamp = BlockPos(3, ground, 2)
        world[target] = block(TARGET)
        world[lamp] = block("minecraft:redstone_lamp")
        world.updatePower()
        assertTrue(world.hitTarget(target, Vec3(2.5f, ground + 1f, 2.5f), pointed = true))
        world.updatePower()
        assertEquals(15, world.signal(target, Face.EAST))
        assertEquals("minecraft:lit_redstone_lamp", world.stateAt(lamp)!!.name)
        tick(19)
        assertEquals(15, world.signal(target, Face.EAST), "still on")
        tick()
        assertEquals(0, world.signal(target, Face.EAST), "off after 20 ticks")
        assertTrue(!world.hitTarget(lamp, Vec3(3.5f, ground + 1f, 2.5f), pointed = true), "only a target takes a hit")
    }

    @Test
    fun `a snowball's hit on a target lasts eight ticks`() {
        val target = BlockPos(2, ground, 2)
        world[target] = block(TARGET)
        world.hitTarget(target, Vec3(2.5f, ground + 1f, 2.5f), pointed = false)
        tick(7)
        assertEquals(15, world.signal(target, Face.EAST))
        tick()
        assertEquals(0, world.signal(target, Face.EAST))
    }

    @Test
    fun `an arrow presses a wooden button and holds it in while it's there, but not a stone one`() {
        val oak = BlockPos(2, ground, 2)
        val stone = BlockPos(5, ground, 2)
        world[oak] = block("minecraft:wooden_button", FACING_DIRECTION to 1)
        world[stone] = block("minecraft:stone_button", FACING_DIRECTION to 1)
        val inOak = arrowDown(oak.x, oak.y, oak.z)
        val inStone = arrowDown(stone.x, stone.y, stone.z)
        val sounds = mutableListOf<BlockSound>()
        repeat(5) {
            world.tickProjectiles(emptyMap())
            world.projectiles.forEach { world.arrowPresses(it, sounds) }
        }
        assertTrue(inOak.stuckIn != null && inStone.stuckIn != null)
        assertEquals(1.toByte(), world.stateAt(oak)!!.properties["button_pressed_bit"])
        assertEquals(0.toByte(), world.stateAt(stone)!!.properties["button_pressed_bit"])
        assertEquals(listOf("button.click_on"), sounds.map { it.sound })
        // It stays in long after its 30 ticks, while the arrow's there.
        tick(80)
        assertEquals(1.toByte(), world.stateAt(oak)!!.properties["button_pressed_bit"])
        world.removeProjectile(inOak.id)
        tick(30)
        assertEquals(0.toByte(), world.stateAt(oak)!!.properties["button_pressed_bit"], "out once the arrow's gone")
    }

    @Test
    fun `an arrow lying on a wooden pressure plate presses it, but not a stone one`() {
        val wooden = BlockPos(2, ground, 2)
        val stone = BlockPos(5, ground, 2)
        world[wooden] = block("minecraft:wooden_pressure_plate")
        world[stone] = block("minecraft:stone_pressure_plate")
        arrowDown(wooden.x, wooden.y, wooden.z)
        arrowDown(stone.x, stone.y, stone.z)
        repeat(5) { world.tickProjectiles(emptyMap()) }
        world.pressPlates(emptyList())
        assertTrue(world.stateAt(wooden)!!.platePower > 0)
        assertEquals(0, world.stateAt(stone)!!.platePower)
    }

    @Test
    fun `nothing presses a wooden button an arrow isn't in`() {
        val oak = BlockPos(2, ground, 2)
        world[oak] = block("minecraft:wooden_button", FACING_DIRECTION to 1)
        val beside = arrowDown(4, ground, 2)
        repeat(5) { world.tickProjectiles(emptyMap()) }
        assertNull(world.arrowPresses(beside, mutableListOf()))
    }

    @Test
    fun `something thrown or shot tips a big dripleaf's leaf right over`() {
        val leaf = BlockPos(2, ground, 2)
        world[leaf] = block("minecraft:big_dripleaf", "big_dripleaf_head" to 1.toByte())
        assertEquals("tilt_down.big_dripleaf", world.projectileTilts(leaf)?.sound)
        assertEquals("full_tilt", world.stateAt(leaf)!!.properties["big_dripleaf_tilt"])
        assertNull(world.projectileTilts(leaf), "it's over already")
        tick(100)
        assertEquals("none", world.stateAt(leaf)!!.properties["big_dripleaf_tilt"], "and back up in five seconds")
    }

    @Test
    fun `anything thrown breaks a decorated pot or chorus flower, but only a trident pointed dripstone`() {
        assertTrue(breaksOnHit(block("minecraft:decorated_pot"), ProjectileKind.SNOWBALL))
        assertTrue(breaksOnHit(block("minecraft:chorus_flower"), ProjectileKind.ARROW))
        assertTrue(!breaksOnHit(block("minecraft:pointed_dripstone"), ProjectileKind.ARROW))
        assertTrue(breaksOnHit(block("minecraft:pointed_dripstone"), ProjectileKind.TRIDENT))
        assertTrue(!breaksOnHit(block("minecraft:glass"), ProjectileKind.TRIDENT))
        assertTrue(world.rules.projectilesCanBreakBlocks, "which the rule allows at first")
    }

    @Test
    fun `a burning arrow lights a campfire or candle that's out`() {
        val campfire = BlockPos(2, ground, 2)
        val candle = BlockPos(4, ground, 2)
        world[campfire] = block("minecraft:campfire", "extinguished" to 1.toByte())
        world[candle] = block("minecraft:candle", "lit" to 0.toByte())
        assertTrue(world.burningShotLights(campfire))
        assertEquals(0.toByte(), world.stateAt(campfire)!!.properties["extinguished"])
        assertTrue(world.burningShotLights(candle))
        assertEquals(1.toByte(), world.stateAt(candle)!!.properties["lit"])
        assertTrue(!world.burningShotLights(BlockPos(6, MIN_Y, 2)), "stone doesn't light")
    }

    @Test
    fun `water puts out a burning arrow, and lava sets one alight`() {
        val water = BlockPos(4, ground + 2, 2)
        val lava = BlockPos(4, ground + 2, 6)
        world[water] = block("minecraft:water")
        world[lava] = block("minecraft:lava")
        val burning = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(2.5f, ground + 2.3f, 2.5f), Vec3(1f, 0f, 0f), ArrowShot(2f, burns = true))
        val plain = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(2.5f, ground + 2.3f, 6.5f), Vec3(1f, 0f, 0f), ArrowShot(2f))
        repeat(2) { world.tickProjectiles(emptyMap()) }
        assertTrue(!burning.burning, "the water put it out")
        assertTrue(plain.burning, "the lava lit it")
        assertTrue(plain.fireTicks in (LAVA_FIRE_TICKS - 2)..LAVA_FIRE_TICKS)
    }
}
