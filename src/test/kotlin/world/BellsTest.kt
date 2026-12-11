package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BellsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private val ground = MIN_Y + 1
    private val at = BlockPos(4, MIN_Y + 1, 4)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private fun bell(attachment: String, direction: Int = 0) {
        val bell = block(BELL_BLOCK)
        world[at] = assertNotNull(data.blocks.find(BELL_BLOCK, bell.properties + mapOf(ATTACHMENT to attachment, DIRECTION to direction)))
    }

    @Test
    fun `an exact diagonal looks along z by the table sine, as BDS's bell takes it`() {
        assertEquals(Face.SOUTH, lookOf(45f))
        assertEquals(Face.SOUTH, lookOf(-45f))
        assertEquals(Face.NORTH, lookOf(135f))
        assertEquals(Face.NORTH, lookOf(-135f))
        assertEquals(Face.WEST, lookOf(90f))
        assertEquals(Face.EAST, lookOf(-90f))
    }

    @Test
    fun `a standing bell rings from its front and back, swinging away, with its sound and toggle, and stops after 25 ticks`() {
        bell("standing", direction = 0)
        assertNull(world.ringBell(at, -90f), "not from the side")
        val rung = assertNotNull(world.ringBell(at, 0f))
        assertEquals("block.bell.hit", rung.sound?.sound)
        assertEquals(listOf(at), rung.changed)
        assertEquals(1.toByte(), world.stateAt(at)!!.properties["toggle_bit"])
        val data = assertNotNull(world.blockEntityAt(at))
        assertEquals("Bell", data.getString("id"))
        assertEquals(1.toByte(), data.getByte("Ringing"))
        assertEquals(Face.NORTH.legacyIndex, data.getInt("Direction"), "away from one looking south")
        repeat(24) { world.tickBells() }
        assertTrue(world.bellRinging(at))
        world.tickBells()
        assertFalse(world.bellRinging(at))
        assertEquals(0.toByte(), world.blockEntityAt(at)!!.getByte("Ringing"))
    }

    @Test
    fun `a bell on a wall rings from its sides, and a hanging one from anywhere`() {
        bell("side", direction = 0)
        assertNull(world.ringBell(at, 0f))
        assertNotNull(world.ringBell(at, 90f))
        bell("hanging")
        assertNotNull(world.ringBell(at, 33f))
    }

    @Test
    fun `power rings a bell as it comes, once, the way it faces`() {
        bell("standing", direction = 3)
        world[at.side(Face.WEST)] = block("minecraft:redstone_block")
        world.updatePower()
        assertTrue(world.bellRinging(at))
        assertEquals(3, world.blockEntityAt(at)!!.getInt("Direction"))
        repeat(25) { world.tickBells() }
        world[at.side(Face.EAST)] = block("minecraft:redstone_block")
        world.updatePower()
        assertFalse(world.bellRinging(at), "still powered, it doesn't ring again")
    }
}
