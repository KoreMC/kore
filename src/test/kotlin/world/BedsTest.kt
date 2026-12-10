package org.koremc.world

import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Beds' halves, where sleepers get up, and nights slept through. */
class BedsTest {
    private val data: VanillaData get() = vanillaData
    private val blocks get() = data.blocks
    private lateinit var world: FlatWorld

    private val ground = BlockPos(0, MIN_Y, 0)
    private val above = ground.side(Face.UP)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(blocks, listOf(blocks.defaultOf("minecraft:stone")!!))
        world.entities = data.entities
    }

    /** Places a bed on the ground at [x], [z], its head to the east. Returns its head. */
    private fun bed(x: Int = 0, z: Int = 0): BlockPos {
        world.place(blocks.blockPlacedBy("minecraft:bed")!!, BlockPos(x, MIN_Y, z), Face.UP, 0f, Placer(Face.EAST))
        return world.bedHalves(BlockPos(x, MIN_Y + 1, z))!!.first
    }

    @Test
    fun `a bed's halves find each other from either, and one alone is no bed`() {
        val head = bed()
        val (h, foot, block) = world.bedHalves(head)!!
        assertEquals(head, h)
        assertEquals(h, world.bedHalves(foot)?.first)
        assertEquals("minecraft:bed", block.name)
        assertEquals(1, kotlin.math.abs(h.x - foot.x) + kotlin.math.abs(h.z - foot.z))

        world[foot] = blocks.defaultOf(org.koremc.registry.AIR)!!
        assertNull(world.bedHalves(head))
        assertIs<BedRespawn.Gone>(world.bedRespawn(head))
    }

    @Test
    fun `a bed slept in is occupied in both halves until it's left`() {
        val head = bed()
        val (_, foot, _) = world.bedHalves(head)!!
        assertEquals(2, world.setOccupied(head, true).size)
        assertEquals(1, (world.stateAt(head)!!.properties["occupied_bit"] as Number).toInt())
        assertEquals(1, (world.stateAt(foot)!!.properties["occupied_bit"] as Number).toInt())
        assertNotNull(world.bedHalves(head), "still a bed, occupied")
        world.setOccupied(head, false)
        assertEquals(0, (world.stateAt(foot)!!.properties["occupied_bit"] as Number).toInt())
    }

    @Test
    fun `sleepers get up beside the bed, on something, with room, or not at all`() {
        val head = bed()
        val spot = world.standUpSpot(head)
        assertNotNull(spot)
        assertEquals(above.y, spot.y)
        assertIs<BedRespawn.At>(world.bedRespawn(head))

        // Walled in by stone two high all round, with none over the bed, there's nowhere but on the bed itself.
        val (_, foot, _) = world.bedHalves(head)!!
        val stone = blocks.defaultOf("minecraft:stone")!!
        for (x in -2..3) for (z in -2..2) for (y in 1..2) {
            val at = BlockPos(x, MIN_Y + y, z)
            if (y == 1 && (at == head || at == foot)) continue
            world[at] = stone
        }
        for (z in -2..2) for (x in -2..3) world[BlockPos(x, MIN_Y + 3, z)] = stone
        assertNull(world.standUpSpot(head))
        assertIs<BedRespawn.Blocked>(world.bedRespawn(head))
    }

    @Test
    fun `sleepers get up out of fire if they can`() {
        val head = bed()
        val first = world.standUpSpot(head)!!
        world[first] = blocks.defaultOf("minecraft:fire")!!
        val next = world.standUpSpot(head)
        assertNotNull(next)
        assertTrue(next != first)
    }

    @Test
    fun `the night may be slept through, the share needed set by rule, and monsters near keep players up`() {
        world.time = 6000
        assertTrue(!world.maySleep())
        world.time = 18000
        assertTrue(world.maySleep())

        assertEquals(1, world.sleepersNeeded(1))
        assertEquals(3, world.sleepersNeeded(3))
        world.rules.set("playersSleepingPercentage", 50)
        assertEquals(2, world.sleepersNeeded(3))
        world.rules.set("playersSleepingPercentage", 0)
        assertEquals(1, world.sleepersNeeded(3))

        val head = bed()
        assertTrue(!world.monstersNear(head))
        world.spawnMob(MobKind.ZOMBIE, Vec3(head.x + 7.5f, head.y.toFloat(), head.z + 0.5f), random = Random(1))
        assertTrue(world.monstersNear(head))
    }

    @Test
    fun `a night slept through ends at sunrise, with the rain`() {
        world.time = 24000 * 3 + 18000
        world.setWeather(raining = true, thundering = true, ticks = 5000)
        world.skipNight(Random(1))
        assertEquals(24000L * 4, world.time)
        assertTrue(!world.weather.raining && !world.weather.thundering)

        world.time = 18000
        world.rules.set("doDaylightCycle", false)
        world.skipNight(Random(1))
        assertEquals(18000L, world.time)
    }
}
