package org.koremc.world

import org.koremc.protocol.PositionTrackingBroadcast
import org.koremc.registry.BlockState
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.customName
import org.koremc.registry.enchantments
import org.koremc.registry.vanillaData
import org.koremc.registry.withCustomName
import org.koremc.registry.withEnchantments
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lodestones, the compasses bound to them, and the records of where they are, in a flat world of the game's own blocks. */
class LodestonesTest {
    private val data get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    private val at = BlockPos(8, MIN_Y + 3, 8)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf("minecraft:stone", "minecraft:dirt", "minecraft:grass_block").map(::block), traits = data.traits)
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    @Test
    fun `handles and records are written as BDS writes them`() {
        assertEquals("0x00000001", PositionTracking.idText(1))
        assertEquals("0xffffffff", PositionTracking.idText(-1))
        assertContentEquals("PosTrackDB-0x0000001a".toByteArray(), PositionTracking.recordKey(26))
        val record = TrackingRecord(BlockPos(-299, 86, 74), 0, 0)
        val loaded = PositionTracking().apply { load(PositionTracking.recordNbt(26, record)) }
        assertEquals(record, loaded.records[26])
        val wrapped = PositionTracking().apply { lastId = -1 }
        assertEquals(1, wrapped.allocate(), "it wraps from the largest handle to 1")
    }

    @Test
    fun `a compass used on a lodestone becomes a lodestone compass bound to it, keeping its enchantments and name`() {
        world[at] = block(LODESTONE)
        assertEquals("Lodestone", world.blockEntityAt(at)?.getString("id"))
        assertEquals(0, world.lodestoneHandle(at))
        val compass = items.of(COMPASS, 3)!!.withEnchantments(listOf(EnchantmentLevel(17, 1))).withCustomName("Home")

        val used = assertNotNull(world.useCompassOn(at, compass, creative = false, items))
        assertEquals(HeldAfter.SWAPPED, used.held, "one comes off the stack for it")
        val bound = assertNotNull(used.given)
        assertEquals(LODESTONE_COMPASS, bound.item.name)
        assertEquals(1, bound.nbt.getInt(TRACKING_HANDLE))
        assertEquals(listOf(EnchantmentLevel(17, 1)), bound.enchantments)
        assertEquals("Home", bound.customName)
        assertEquals("lodestone_compass.link_compass_to_lodestone", used.sound?.sound)
        assertEquals(1, world.lodestoneHandle(at))
        assertEquals(listOf(PositionTrackingBroadcast.UPDATE to 1), world.tracking.takeChanges().map { it.action to it.trackingId }, "clients hear of the new record")

        // A creative player keeps their compass, and a second compass is bound under the same handle.
        val again = assertNotNull(world.useCompassOn(at, items.of(COMPASS)!!, creative = true, items))
        assertEquals(HeldAfter.KEPT, again.held)
        assertEquals(1, again.given?.nbt?.getInt(TRACKING_HANDLE))
        assertTrue(world.tracking.takeChanges().isEmpty())
        assertNull(world.useCompassOn(at.side(Face.UP), items.of(COMPASS)!!, creative = false, items), "only on a lodestone")
    }

    @Test
    fun `a lodestone compass used on another lodestone is bound to that one, and a lodestone taken away destroys its record`() {
        val other = at.side(Face.EAST)
        world[at] = block(LODESTONE)
        world[other] = block(LODESTONE)
        val first = world.useCompassOn(at, items.of(COMPASS)!!, creative = false, items)!!.given!!
        val moved = assertNotNull(world.useCompassOn(other, first, creative = false, items))
        assertEquals(HeldAfter.CHANGED, moved.held, "it's bound in place")
        assertEquals(2, moved.given?.nbt?.getInt(TRACKING_HANDLE))
        world.tracking.takeChanges()

        world[at] = block("minecraft:air")
        assertEquals(PositionTrackingBroadcast.DESTROY, world.tracking.broadcast(1).action)
        assertEquals(listOf(PositionTrackingBroadcast.DESTROY to 1), world.tracking.takeChanges().map { it.action to it.trackingId })
        assertEquals(PositionTrackingBroadcast.UPDATE, world.tracking.broadcast(2).action)
        assertEquals(PositionTrackingBroadcast.NOT_FOUND, world.tracking.broadcast(7).action)
        assertTrue(1 in world.tracking.unsaved, "its key goes when the world saves")
    }
}
