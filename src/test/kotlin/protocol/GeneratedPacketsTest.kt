package org.koremc.protocol

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.koremc.world.BlockPos
import org.koremc.world.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GeneratedPacketsTest {
    /** Kore's own packets that the docs lay out fully too, each as Kore would send it. */
    private val handWritten: List<ServerPacket> = listOf(
        SetTime(6000),
        TakeItemActor(itemId = 12, takerId = 1),
        LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, Vec3(1.5f, 64f, -2.5f), 1234),
        BlockEvent(BlockPos(3, 70, -9), type = 1, data = 2),
        SetActorMotion(7, Vec3(0.1f, 0.42f, -0.3f)),
        ContainerOpen(windowId = 3, containerType = 0, position = BlockPos(1, 2, 3), entityId = -1),
        ContainerClose(windowId = 3, containerType = 0, serverInitiated = true),
        ContainerSetData(window = 3, property = 1, value = 200),
        SetDifficulty(Difficulty.HARD),
        SetPlayerGameType(GameMode.CREATIVE),
        ChunkRadiusUpdated(12),
        PlayerStartItemCooldown("ender_pearl", 20),
        OpenSign(BlockPos(4, 65, 4), front = true),
        Respawn(Vec3(0.5f, 65f, 0.5f), state = 1, entityId = 1),
        SetSpawnPosition(0, BlockPos(0, 64, 0)),
        NetworkChunkPublisherUpdate(BlockPos(16, 64, 16), 128),
        DeathInfo("death.attack.generic", listOf("Steve")),
        RecordStarted(BlockPos(2, 64, 2), 99),
        CompletedUsingItem(itemId = 585, method = CompletedUsingItem.LOADED_CROSSBOW),
        UpdatePlayerGameType(GameMode.SURVIVAL, 1),
    )

    @Test
    fun `the generated packets read Kore's own as it writes them, to the last byte, and write them back the same`() {
        for (packet in handWritten) {
            val written = Unpooled.buffer().also(packet::encodeBody)
            val bytes = ByteBufUtil.getBytes(written)
            val read = assertNotNull(decodeGeneratedPacket(packet.id, written), "a generated ${PacketIds.nameOf(packet.id)} for $packet")
            assertEquals(0, written.readableBytes(), "$packet read to its end as $read")
            val again = ByteBufUtil.getBytes(Unpooled.buffer().also(read::encodeBody))
            assertTrue(bytes.contentEquals(again), "$read writes what $packet does")
        }
    }

    @Test
    fun `every packet the docs give has an ID, and those without a generated class say why`() {
        assertEquals(142, PacketIds.COMPLETED_USING_ITEM)
        assertEquals("CompletedUsingItemPacket", PacketIds.nameOf(142))
        assertTrue(UNRESOLVED_PACKETS.none { (id) -> decodeGeneratedPacket(id, Unpooled.buffer()) != null })
        assertTrue(UNRESOLVED_PACKETS.all { (id, name, why) -> PacketIds.nameOf(id) == name && why.isNotBlank() })
    }
}
