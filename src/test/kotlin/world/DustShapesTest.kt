package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Redstone dust taking the shape the server tells the client of since 1.26.60, in a world of the game's own blocks. */
class DustShapesTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld

    // A world of stone, dirt and grass on top, and the space above it free.
    private val ground = BlockPos(0, MIN_Y + 2, 0)
    private val spot = ground.side(Face.UP)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf("minecraft:stone", "minecraft:dirt", "minecraft:grass_block").map { data.blocks.defaultOf(it)!! }, traits = data.traits)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name)!!

    /** Places dust, or [name], on the block under [pos], and settles the world around it, as a player placing it does. */
    private fun place(pos: BlockPos, name: String = REDSTONE_WIRE) {
        val placed = world.place(block(name), pos.side(Face.DOWN), Face.UP, clickY = 0f, Placer(Face.NORTH))
        world.settle(placed)
    }

    /** The way the dust at [pos] reaches north, east, south and west. */
    private fun reach(pos: BlockPos) = listOf("north", "east", "south", "west").map { world.stateAt(pos)!!.properties["redstone_$it"] }

    @Test
    fun `dust alone is a cross, and dust beside dust is a line through both`() {
        place(spot)
        assertEquals(listOf("side", "side", "side", "side"), reach(spot))

        val east = spot.side(Face.EAST)
        place(east)
        assertEquals(listOf("none", "side", "none", "side"), reach(spot), "reshaped by the dust placed beside it")
        assertEquals(listOf("none", "side", "none", "side"), reach(east))

        // A third, to the north, turns the corner.
        place(spot.side(Face.NORTH))
        assertEquals(listOf("side", "side", "none", "none"), reach(spot))
    }

    @Test
    fun `dust climbs the block beside it to dust on top, and dust leads down a step`() {
        val step = spot.side(Face.EAST)
        world[step] = block("minecraft:stone")
        place(spot)
        place(step.side(Face.UP))

        assertEquals(listOf("none", "up", "none", "side"), reach(spot), "reshaped across the corner, a line up the stone")
        assertEquals(listOf("none", "side", "none", "side"), reach(step.side(Face.UP)), "down the step on its west")
    }

    @Test
    fun `dust points to a power source beside it`() {
        place(spot)
        place(spot.side(Face.SOUTH), "minecraft:redstone_block")
        assertEquals(listOf("side", "none", "side", "none"), reach(spot))
    }
}
