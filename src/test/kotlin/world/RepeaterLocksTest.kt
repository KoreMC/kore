package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The bar the client draws across a locked repeater, which the server says since 1.26.70, in a world of the game's own blocks. */
class RepeaterLocksTest {
    private val blocks get() = vanillaData.blocks
    private lateinit var world: FlatWorld

    // One layer of stone at the bottom of the world, to stand things on.
    private val spot = BlockPos(0, MIN_Y + 1, 0)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(blocks, listOf(blocks.defaultOf("minecraft:stone")!!))
    }

    /** A repeater taking power in at its [back]. */
    private fun repeater(back: Face, powered: Boolean = false): BlockState {
        val name = if (powered) POWERED_REPEATER else UNPOWERED_REPEATER
        return blocks.stateOf(name, blocks.defaultOf(name)!!.properties + (CARDINAL to back.id))
    }

    private fun locked(pos: BlockPos) = world.stateAt(pos)!!.properties["locked"]

    /** Settles power, letting the repeaters' delays pass. */
    private fun settle() = repeat(8) {
        world.updatePower()
        world.tickBlocks()
    }

    @Test
    fun `a repeater powered from the side by another shows its lock, and loses it when that one goes off`() {
        world[spot] = repeater(Face.WEST)
        val side = spot.side(Face.NORTH)
        world[side] = repeater(Face.NORTH) // Giving its power out south, into the first one's side
        settle()
        assertEquals(bit(false), locked(spot))

        world[side.side(Face.NORTH)] = blocks.defaultOf("minecraft:redstone_block")!!
        settle()
        assertEquals(POWERED_REPEATER, world.stateAt(side)?.name)
        assertEquals(bit(true), locked(spot))

        world[side.side(Face.NORTH)] = blocks.defaultOf("minecraft:air")!!
        settle()
        assertEquals(bit(false), locked(spot))
    }
}
