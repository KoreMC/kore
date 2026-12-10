package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Paintings, as Basalt ports BDS's. */
class PaintingsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // One layer of stone: its top is at y -63, and the air starts at -63.
    private val ground = MIN_Y + 1

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    /** A wall of stone two wide and two high, x 4 and 5, from a block over the ground, facing south. */
    private fun wall() {
        for (x in 4..5) for (y in ground + 1..ground + 2) world[BlockPos(x, y, 4)] = block("minecraft:stone")
    }

    @Test
    fun `a painting hangs where BDS hangs it, and saves both its directions`() {
        // A one-block picture on the south face of the block at 4, 10, 4.
        val small = world.hangPainting(BlockPos(4, 10, 4), 0, motiveNamed("Kebab"))
        assertContentEquals(floatArrayOf(4.5f, 10.5f, 4.5f + 0.53125f), small.position)
        assertEquals(BlockPos(4, 10, 4), small.wall())
        assertEquals(listOf(BlockPos(4, 10, 4)), small.backing())

        // A two by one sits between two blocks.
        val wide = world.hangPainting(BlockPos(4, 10, 4), 2, motiveNamed("Pool"))
        assertContentEquals(floatArrayOf(4f, 10.5f, 4.5f - 0.53125f), wide.position)
        assertEquals(BlockPos(4, 10, 4), wide.wall())
        assertEquals(listOf(BlockPos(3, 10, 4), BlockPos(4, 10, 4)), wide.backing())

        val saved = savedPainting(wide, 2)
        assertEquals(0, saved.getByte("Dir").toInt(), "the old numbering")
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        assertTrue(loaded.restoreActor(saved, items))
        val back = loaded.paintings.single()
        assertContentEquals(wide.position, back.position)
        assertEquals(wide.motive, back.motive)
        assertEquals(2, back.direction)
        assertEquals("Kebab", motiveNamed("nonsense").name)
        assertNull(hangingDirection(Face.UP), "nothing hangs from the top of a block")
    }

    @Test
    fun `a painting takes the biggest motive that fits, and falls with its wall`() {
        wall()
        val at = BlockPos(4, ground + 1, 4)
        assertNull(world.placePainting(at, Face.UP, Random(1)), "not on the top of a block")
        val hung = assertNotNull(world.placePainting(at, Face.SOUTH, Random(1)))
        assertEquals(32 to 32, hung.motive.width to hung.motive.height, "the biggest that fits")
        assertNull(world.placePainting(at, Face.SOUTH, Random(1)), "no room for two")

        // With part of its wall gone it no longer fits.
        assertTrue(world.paintingFits(hung))
        world[BlockPos(4, ground + 2, 4)] = block("minecraft:air")
        assertFalse(world.paintingFits(hung))
        world[BlockPos(4, ground + 2, 4)] = block("minecraft:stone")
        world[BlockPos(5, ground + 2, 5)] = block("minecraft:stone")
        assertFalse(world.paintingFits(hung), "a block in front of it is in the way too")
        world[BlockPos(5, ground + 2, 5)] = block("minecraft:air")

        // A torch in front whose direction turned about is the painting's facing keeps it off; one pointing its way doesn't.
        val torch = block("minecraft:torch")
        fun torchAt(direction: String) {
            world[BlockPos(4, ground + 2, 5)] = data.blocks.find(torch.name, torch.properties.toBuilder().putString("torch_facing_direction", direction).build())!!
        }
        torchAt("north")
        assertFalse(world.paintingFits(hung), "a torch turned to its facing")
        torchAt("south")
        assertTrue(world.paintingFits(hung), "a torch pointing its way")
        world[BlockPos(4, ground + 2, 5)] = block("minecraft:air")

        // Its wall gone, it comes down at its next look.
        world[BlockPos(5, ground + 1, 4)] = block("minecraft:air")
        val down = (1..130).flatMap { world.tickPaintings(items, Random(it)) }
        assertEquals(listOf(hung.id), down.map { it.id })
        assertTrue(world.paintings.isEmpty())
        assertEquals(listOf(PAINTING), world.items.map { it.stack.item.name }, "it drops, as in BDS")
    }

    @Test
    fun `an explosion takes down the paintings within twice its power, which drop`() {
        wall()
        val hung = world.hangPainting(BlockPos(4, ground + 1, 4), 0, motiveNamed("Kebab"))
        assertTrue(world.blastPaintings(Vec3(20f, ground + 1f, 20f), 3f, items).isEmpty(), "out of its reach")
        assertEquals(listOf(hung.id), world.blastPaintings(Vec3(4.5f, ground + 1f, 5f), 1f, items).map { it.id })
        assertTrue(world.paintings.isEmpty())
        assertEquals(1, world.items.size)
    }
}
