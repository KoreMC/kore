package org.koremc.world

import org.koremc.protocol.LevelChunk
import org.koremc.protocol.encode
import org.koremc.registry.BlockState
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import org.koremc.storage.chunkIndex
import org.koremc.storage.dimensionPlatform
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The Nether and the End: what they share with the overworld, their platforms, how portals lead between them, and how their chunks go. */
class DimensionsTest {
    private val data get() = vanillaData
    private lateinit var overworld: FlatWorld
    private lateinit var nether: FlatWorld

    @BeforeTest
    fun startWorlds() {
        assumeGameData()
        val air = block("minecraft:air")
        overworld = FlatWorld(data.blocks, listOf(air), traits = data.traits)
        nether = FlatWorld(data.blocks, listOf(air), spawn = BlockPos(0, 1, 0), traits = data.traits, dimension = Dimension.NETHER, home = overworld)
        for ((pos, state) in dimensionPlatform(Dimension.NETHER, data.blocks)) nether[pos] = state
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    @Test
    fun `the dimensions are drawn between their own heights`() {
        assertEquals(-64..319, Dimension.OVERWORLD.minY..Dimension.OVERWORLD.maxY)
        assertEquals(0..127, Dimension.NETHER.minY..Dimension.NETHER.maxY)
        assertEquals(0..255, Dimension.THE_END.minY..Dimension.THE_END.maxY)
        // Kore keeps them all over the overworld's heights, the Nether's and the End's from its fifth sub-chunk up.
        assertEquals(4, Dimension.NETHER.firstSubChunk)
        assertEquals(8, Dimension.NETHER.subChunks)
        assertEquals(16, Dimension.THE_END.subChunks)
    }

    @Test
    fun `the Nether shares the overworld's clock, rules, weather and entity numbers, and only the overworld runs the clock`() {
        overworld.time = 6000
        overworld.rules = GameRules()
        assertEquals(6000, nether.time)
        assertTrue(overworld.rules === nether.rules)
        val first = nether.newEntityId()
        assertEquals(first + 1, overworld.newEntityId())
        assertTrue(overworld.maps === nether.maps)
        assertTrue(overworld.scoreboard === nether.scoreboard)

        nether.tickSky(emptyList())
        assertEquals(6000, overworld.time)
        overworld.tickSky(emptyList())
        assertEquals(6001, nether.time)
    }

    @Test
    fun `the Nether's platform is netherrack around glowstone, and the End's end stone around obsidian, at the bottom of each`() {
        val netherPlatform = dimensionPlatform(Dimension.NETHER, data.blocks)
        assertEquals(33 * 33, netherPlatform.size)
        assertEquals("minecraft:glowstone", netherPlatform[BlockPos(0, 0, 0)]?.name)
        assertEquals("minecraft:netherrack", netherPlatform[BlockPos(16, 0, -16)]?.name)
        val endPlatform = dimensionPlatform(Dimension.THE_END, data.blocks)
        assertEquals("minecraft:obsidian", endPlatform[BlockPos(0, 0, 0)]?.name)
        assertEquals("minecraft:end_stone", endPlatform[BlockPos(-16, 0, 16)]?.name)
        assertTrue(dimensionPlatform(Dimension.OVERWORLD, data.blocks).isEmpty())
    }

    @Test
    fun `a nether portal leads an eighth as far into the Nether, eight times as far out of it, and from the End to the overworld`() {
        assertEquals(Dimension.NETHER to BlockPos(10, 0, -3), netherTrip(Dimension.OVERWORLD, Vec3(80.5f, -63f, -17f)))
        assertEquals(Dimension.OVERWORLD to BlockPos(84, 60, -24), netherTrip(Dimension.NETHER, Vec3(10.5f, 60f, -3f)))
        // Above the Nether's top, it's brought down within it.
        assertEquals(126, netherTrip(Dimension.OVERWORLD, Vec3(0f, 200f, 0f)).second.y)
        assertEquals(Dimension.OVERWORLD to BlockPos(5, 64, 5), netherTrip(Dimension.THE_END, Vec3(5.5f, 64f, 5.5f)))
    }

    @Test
    fun `a traveller arriving where there's no portal has one built on the ground, and comes out of it the next time`() {
        val (landing, built) = nether.portalLanding(BlockPos(3, 0, 4))

        // On the platform: the frame's bottom on the netherrack, the portal standing on it.
        assertEquals(BlockPos(3, 1, 4), landing)
        assertEquals("minecraft:obsidian", nether.stateAt(BlockPos(3, 0, 4))?.name)
        for (x in 3..4) for (y in 1..3) assertEquals(NETHER_PORTAL, nether.stateAt(BlockPos(x, y, 4))?.name)
        assertEquals("minecraft:obsidian", nether.stateAt(BlockPos(5, 2, 4))?.name)
        assertTrue(BlockPos(3, 1, 4) in built)
        assertEquals(InPortal.NETHER, nether.portalAt(Vec3(3.5f, 1f, 4.5f)))
        assertEquals(InPortal.NONE, nether.portalAt(Vec3(3.5f, 1f, 6.5f)))

        val (again, builtAgain) = nether.portalLanding(BlockPos(10, 0, 10))
        assertTrue(again == landing || again == BlockPos(4, 1, 4), "the bottom of the same portal")
        assertTrue(builtAgain.isEmpty())
    }

    @Test
    fun `a portal built in the void hangs where the traveller arrives, with a ledge each side`() {
        val (landing, _) = overworld.portalLanding(BlockPos(200, 40, 200))

        assertEquals(BlockPos(200, 40, 200), landing)
        assertEquals("minecraft:obsidian", overworld.stateAt(BlockPos(200, 39, 199))?.name)
        assertEquals("minecraft:obsidian", overworld.stateAt(BlockPos(200, 39, 201))?.name)
    }

    @Test
    fun `chunks in another dimension are keyed by its number after their place, as BDS keys them`() {
        val pos = ChunkPos(1, -2)
        assertEquals(8, chunkIndex(pos).size)
        val nether = ByteBuffer.wrap(chunkIndex(pos, Dimension.NETHER)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(listOf(1, -2, 1), List(3) { nether.getInt() })
    }

    @Test
    fun `a chunk of the Nether goes to the client as the Nether's, with its own heights`() {
        val chunk = nether.chunkAt(ChunkPos(0, 0))
        val packet = LevelChunk(ChunkPos(0, 0), chunk, Dimension.NETHER).encode()
        // ID 58, x and z 0, the Nether (1, zigzagged), no sub-chunks here, then how many to ask for: the platform's one, from the Nether's bottom.
        assertContentEquals(byteArrayOf(0x3A, 0x00, 0x00, 0x02, 0x00, 0x01, 0x02), packet.copyOf(7))
        assertNotEquals(LevelChunk(ChunkPos(0, 0), chunk).encode().toList(), packet.toList())
    }
}
