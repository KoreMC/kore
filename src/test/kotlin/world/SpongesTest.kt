package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpongesTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private val floor = MIN_Y + 1
    private val at = BlockPos(6, floor, 6)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private val water get() = world.liquidState(Liquid.WATER, 0)

    private fun pool() {
        for (x in 0..12) for (z in 0..12) world[BlockPos(x, floor, z)] = water
        world.tickBlocks(Random(1))
    }

    @Test
    fun `a sponge put in water takes up to 64 blocks of it, seven steps out, and is wet, with drops, particles and the sound`() {
        pool()
        world[at] = block(SPONGE)
        val ticked = world.tickBlocks(Random(1))
        assertEquals(WET_SPONGE, world.stateAt(at)?.name)
        assertEquals(AIR_NAME, world.stateAt(at.side(Face.EAST))?.name)
        val taken = (0..12).sumOf { x -> (0..12).count { z -> world.stateAt(BlockPos(x, floor, z))?.name == AIR_NAME } }
        assertEquals(64, taken)
        assertEquals(Liquid.WATER, world.stateAt(BlockPos(12, floor, 12))?.liquid, "past seven steps")
        assertEquals(4, ticked.particles.count { it.name == "minecraft:sponge_absorb_water_particle" })
        assertTrue(ticked.particles.all { "variable.direction" in it.molang.orEmpty() })
        assertTrue(ticked.sounds.any { it.sound == "sponge.absorb" && it.pos == at && !it.centred })
        assertTrue(ticked.events.any { it.event == 2021 && it.data == water.networkId && !it.centred })
        assertTrue(world.isScheduled(at, BlockUpdate.SPONGE), "a wet sponge looks again next tick")
    }

    @Test
    fun `a sponge takes the water out of a block holding it`() {
        val fence = BlockPos(7, floor, 6)
        world[fence] = block("minecraft:oak_fence")
        world.setLiquid(fence, world.liquidState(Liquid.WATER, 0, inside = true))
        world[at] = block(SPONGE)
        world.tickBlocks(Random(1))
        assertNull(world.liquidAt(fence))
        assertEquals("minecraft:oak_fence", world.stateAt(fence)?.name)
        assertEquals(WET_SPONGE, world.stateAt(at)?.name)
    }

    @Test
    fun `a dry sponge soaks up water that comes beside it`() {
        world[at] = block(SPONGE)
        world.tickBlocks(Random(1))
        assertEquals(SPONGE, world.stateAt(at)?.name, "nothing to take")
        val beside = at.side(Face.NORTH)
        world[beside] = water
        world.settle(listOf(beside))
        world.tickBlocks(Random(1))
        assertEquals(WET_SPONGE, world.stateAt(at)?.name)
        assertEquals(AIR_NAME, world.stateAt(beside)?.name)
    }

    @Test
    fun `a wet sponge dries in 1800 to 3580 ticks in a hot biome, with smoke, but not in the rain or a cool one`() {
        world.climate = Climate(2f)
        world[at] = block(WET_SPONGE)
        world.tickBlocks(Random(1))
        assertTrue(world.isScheduled(at, BlockUpdate.SPONGE))
        var dried = -1
        for (tick in 1..3580) {
            val ticked = world.tickBlocks(Random(tick))
            if (ticked.events.any { it.event == 3501 && it.pos == at }) {
                dried = tick
                break
            }
        }
        assertTrue(dried in 1799..3580, "dried after $dried ticks")
        assertEquals(SPONGE, world.stateAt(at)?.name)

        world[at] = block(WET_SPONGE)
        world.weather.raining = true
        repeat(3600) { world.tickBlocks(Random(it)) }
        assertEquals(WET_SPONGE, world.stateAt(at)?.name, "in the rain")
        assertTrue(world.isScheduled(at, BlockUpdate.SPONGE), "waiting again")

        world.weather.raining = false
        world.climate = Climate(0.8f)
        world[at] = block(SPONGE)
        world.tickBlocks(Random(1))
        world[at] = block(WET_SPONGE)
        repeat(3600) { world.tickBlocks(Random(it)) }
        assertEquals(WET_SPONGE, world.stateAt(at)?.name, "in a cool biome")
        assertFalse(world.isScheduled(at, BlockUpdate.SPONGE))
    }

    private companion object {
        const val AIR_NAME = "minecraft:air"
    }
}
