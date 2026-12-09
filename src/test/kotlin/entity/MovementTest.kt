package org.koremc.entity

import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import org.koremc.world.BlockPos
import org.koremc.world.FlatWorld
import org.koremc.world.MIN_Y
import org.koremc.world.MobTerrain
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Mobs falling, walking, stepping, swimming and finding their way through a real flat world of the game's blocks. */
class MovementTest {
    /** The top of the stone floor. */
    private val floor = MIN_Y + 1

    private fun world(): FlatWorld {
        assumeGameData()
        val data = vanillaData
        return FlatWorld(data.blocks, listOf(data.blocks.defaultOf("minecraft:stone")!!), traits = data.traits)
    }

    private fun FlatWorld.put(x: Int, y: Int, z: Int, name: String) {
        this[BlockPos(x, y, z)] = blocks.defaultOf(name)!!
    }

    private fun mob(identifier: String, x: Float, y: Float, z: Float): Mover {
        val definition = assertNotNull(vanillaData.entities[identifier])
        val state = EntityState(definition)
        val traits = definition.traits(state)
        return Mover(traits, x, y, z, identifier).also { it.onGround = y == floor.toFloat() }
    }

    private fun Mover.distanceTo(x: Float, z: Float) = kotlin.math.sqrt((position[0] - x) * (position[0] - x) + (position[2] - z) * (position[2] - z))

    @Test
    fun `a cow reads its body and navigation from its file`() {
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        assertEquals(0.25f, cow.traits.body.movement)
        assertEquals(Body.DEFAULT_STEP, cow.traits.body.step)
        assertTrue(cow.traits.body.canClimb)
        assertEquals(NavKind.WALK, cow.nav.kind)
        assertTrue(cow.traits.pathing.has(PathFlags.AVOID_WATER) && cow.traits.pathing.has(PathFlags.PATH_OVER_WATER))
        assertTrue(cow.traits.pathing.has(PathFlags.AVOID_DAMAGE) && cow.traits.pathing.has(PathFlags.CAN_JUMP))
    }

    @Test
    fun `a cow falls as the game's do and lands on the floor`() {
        val world = world()
        val terrain = MobTerrain(world)
        val cow = mob("minecraft:cow", 0.5f, floor + 3f, 0.5f)
        val heights = mutableListOf<Float>()
        var landed: Float? = null
        repeat(40) {
            cow.physics(terrain)?.let { landed = it }
            heights += cow.position[1]
        }
        // The first tick only gathers speed: 0.08 down, less the air's 2%.
        assertEquals(floor + 3f, heights[0])
        assertEquals(floor + 3f - 0.0784f, heights[1], 1e-6f)
        assertEquals(floor + 3f - 0.0784f - 0.155232f, heights[2], 1e-5f)
        assertEquals(floor.toFloat(), cow.position[1])
        assertTrue(cow.onGround)
        // The fall counts up to the tick it lands, not that tick's own move.
        val fell = assertNotNull(landed)
        assertTrue(fell > 2.5f && fell < 3f, "fell $fell")
    }

    @Test
    fun `a cow walks where it's sent and stops there`() {
        val world = world()
        val terrain = MobTerrain(world)
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        assertTrue(cow.moveTo(PathFinder(terrain), terrain, floatArrayOf(0.5f, floor.toFloat(), 8.5f), 1f))
        var ticks = 0
        while ((!cow.nav.done || cow.controls.wanted != null) && ticks < 200) {
            cow.tick(terrain)
            ticks++
        }
        assertTrue(ticks < 200, "it got there")
        assertEquals(8.5f, cow.position[2], 0.4f)
        assertEquals(0.5f, cow.position[0], 0.01f)
        assertEquals(floor.toFloat(), cow.position[1])
        // It turned to face the way it went: south, at 0 degrees.
        assertEquals(0f, cow.yaw, 0.01f)
    }

    @Test
    fun `a mob steps up a slab without jumping`() {
        val world = world()
        val terrain = MobTerrain(world)
        for (x in -2..2) world.put(x, floor, 2, "minecraft:smooth_stone_slab")
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        assertTrue(cow.moveTo(PathFinder(terrain), terrain, floatArrayOf(0.5f, floor + 0.5f, 4.5f), 1f))
        var highest = cow.position[1]
        var jumped = false
        repeat(60) {
            cow.tick(terrain)
            highest = maxOf(highest, cow.position[1])
            if (cow.velocity[1] > 0.1f) jumped = true
        }
        assertEquals(floor + 0.5f, highest)
        assertTrue(cow.position[2] > 2f, "it went over: ${cow.position.toList()}")
        assertTrue(!jumped, "it stepped, rather than jumped")
    }

    @Test
    fun `a mob slides further on ice than on stone`() {
        val world = world()
        val terrain = MobTerrain(world)
        for (x in 10..40) world.put(x, MIN_Y, 0, "minecraft:ice")
        val onStone = mob("minecraft:cow", -30.5f, floor.toFloat(), 0.5f)
        val onIce = mob("minecraft:cow", 10.5f, floor.toFloat(), 0.5f)
        for (cow in listOf(onStone, onIce)) {
            cow.impulse[0] = 0.5f
            repeat(100) { cow.physics(terrain) }
        }
        val stone = onStone.position[0] + 30.5f
        val ice = onIce.position[0] - 10.5f
        assertTrue(ice > stone * 3, "slid $ice on ice, $stone on stone")
    }

    @Test
    fun `a mob in water sinks slower than it falls, and knows it's in water`() {
        val world = world()
        val terrain = MobTerrain(world)
        // A pool ten deep, its stone floor dug out.
        for (y in MIN_Y..MIN_Y + 1) for (x in -2..2) for (z in -2..2) world.put(x, y, z, "minecraft:air")
        for (y in floor..floor + 8) for (x in -2..2) for (z in -2..2) world.put(x, y, z, "minecraft:water")
        val inWater = mob("minecraft:sheep", 0.5f, floor + 6f, 0.5f)
        val inAir = mob("minecraft:sheep", 20.5f, floor + 6f, 0.5f)
        repeat(10) {
            for (sheep in listOf(inWater, inAir)) {
                sheep.senseWater(terrain)
                sheep.physics(terrain)
            }
        }
        assertTrue(inWater.inWater && inWater.travel == Travel.WATER)
        assertTrue(!inAir.inWater)
        val sank = floor + 6f - inWater.position[1]
        val fell = floor + 6f - inAir.position[1]
        assertTrue(sank > 0f && sank < fell / 4, "sank $sank, fell $fell")
        // Drag holds its sinking to 0.02 / (1 - 0.8) a tick at most.
        assertTrue(abs(inWater.velocity[1]) < 0.1f)
    }

    @Test
    fun `the pathfinder goes round a wall, never through it`() {
        val world = world()
        val terrain = MobTerrain(world)
        for (x in -3..3) for (y in floor..floor + 2) world.put(x, y, 3, "minecraft:stone")
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        val path = assertNotNull(PathFinder(terrain).find(cow.pathSettings(), floatArrayOf(0.5f, floor.toFloat(), 6.5f)))
        assertTrue(path.complete)
        assertTrue(path.points.first().at(0, floor, 0))
        assertTrue(path.points.last().at(0, floor, 6))
        assertTrue(path.points.none { it.z == 3 && it.x in -3..3 }, "through the wall: ${path.points}")
        // Each step goes to a block beside the last, or diagonally.
        path.points.zipWithNext().forEach { (a, b) -> assertTrue(abs(a.x - b.x) <= 1 && abs(a.z - b.z) <= 1 && abs(a.y - b.y) <= 1, "$a to $b") }
    }

    @Test
    fun `a cow avoids water it could walk round, and has no path into a sealed box`() {
        val world = world()
        val terrain = MobTerrain(world)
        // A strip of water across its way, with dry land round its ends.
        for (x in -2..2) world.put(x, MIN_Y, 3, "minecraft:water")
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        val finder = PathFinder(terrain)
        val path = assertNotNull(finder.find(cow.pathSettings(), floatArrayOf(0.5f, floor.toFloat(), 6.5f)))
        assertTrue(path.complete)
        assertTrue(path.points.none { it.z == 3 && it.x in -2..2 }, "through the water: ${path.points}")
        // Walled in on every side, two high, there's nowhere better to go.
        for (x in 9..13) for (z in 9..13) for (y in floor..floor + 1) if (x == 9 || x == 13 || z == 9 || z == 13) world.put(x, y, z, "minecraft:stone")
        val boxed = mob("minecraft:cow", 11.5f, floor.toFloat(), 11.5f)
        val out = finder.find(boxed.pathSettings(), floatArrayOf(11.5f, floor.toFloat(), 20.5f))
        assertTrue(out == null || !out.complete)
    }

    @Test
    fun `a cow follows its path round a wall and up a step to where it's sent`() {
        val world = world()
        val terrain = MobTerrain(world)
        for (x in -3..3) for (y in floor..floor + 2) world.put(x, y, 3, "minecraft:stone")
        // Beyond the wall the ground is a block higher.
        for (x in -10..10) for (z in 5..10) world.put(x, floor, z, "minecraft:stone")
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        val finder = PathFinder(terrain)
        assertTrue(cow.moveTo(finder, terrain, floatArrayOf(0.5f, floor + 1f, 7.5f), 1f))
        var ticks = 0
        while (!cow.nav.done && ticks < 400) {
            cow.tick(terrain)
            ticks++
        }
        assertTrue(cow.nav.done, "still following after $ticks ticks, at ${cow.position.toList()}")
        assertEquals(floor + 1f, cow.position[1])
        assertTrue(cow.distanceTo(0.5f, 7.5f) < 1f, "ended at ${cow.position.toList()}")
    }

    @Test
    fun `a cow stuck behind a wall gives up on its path`() {
        val world = world()
        val terrain = MobTerrain(world)
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        val finder = PathFinder(terrain)
        assertTrue(cow.moveTo(finder, terrain, floatArrayOf(0.5f, floor.toFloat(), 12.5f), 1f))
        // A wall goes up after it found its way.
        for (x in -20..20) for (y in floor..floor + 2) world.put(x, y, 3, "minecraft:stone")
        repeat(250) { cow.tick(terrain) }
        assertTrue(cow.nav.done && !cow.nav.held, "it gave up")
        assertNull(cow.controls.wanted)
    }

    @Test
    fun `the head turns to what it looks at, no further than 75 degrees from the body`() {
        val world = world()
        val terrain = MobTerrain(world)
        val cow = mob("minecraft:cow", 0.5f, floor.toFloat(), 0.5f)
        // Something straight behind it, a little to its right.
        repeat(3) {
            cow.lookAt(floatArrayOf(-1f, floor + 1f, -10f), 30f, 30f)
            cow.tick(terrain)
        }
        assertTrue(abs(cow.headYaw - cow.bodyYaw) <= 75f + 1e-3f)
        // Held there, the body comes round under the head, a little at a time.
        repeat(150) {
            cow.lookAt(floatArrayOf(-1f, floor + 1f, -10f), 30f, 30f)
            cow.tick(terrain)
        }
        assertTrue(abs(cow.headYaw - cow.bodyYaw) < 1f, "head ${cow.headYaw}, body ${cow.bodyYaw}")
        assertTrue(abs(abs(cow.headYaw) - 171.9f) < 2f, "it faces what it looks at: ${cow.headYaw}")
        // With nothing to look at, the pitch comes back level.
        repeat(20) { cow.tick(terrain) }
        assertEquals(0f, cow.pitch, 0.01f)
    }

    @Test
    fun `turning takes the short way round`() {
        assertEquals(-170f, approach(170f, -170f, 30f) - 360f, 1e-4f)
        assertEquals(40f, approach(10f, 90f, 30f))
        assertEquals(-20f, approach(10f, -90f, 30f))
    }
}
