package org.koremc

import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.cloudburstmc.nbt.NbtMap
import org.koremc.auth.MultiplayerTokenVerifier
import org.koremc.auth.TestAuthority
import org.koremc.auth.ecKeyPair
import org.koremc.protocol.BatchCodec
import org.koremc.protocol.GameMode
import org.koremc.protocol.clientDataToken
import org.koremc.protocol.connectionRequest
import org.koremc.protocol.loginPacket
import org.koremc.protocol.readString
import org.koremc.protocol.readVarUInt
import org.koremc.protocol.tokenAuthentication
import org.koremc.protocol.writeBlockPos
import org.koremc.protocol.writeByteArray
import org.koremc.protocol.writeString
import org.koremc.protocol.writeVarInt
import org.koremc.protocol.writeVarUInt
import org.koremc.protocol.writeVarULong
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import org.koremc.world.BlockPos
import org.koremc.world.Drops
import org.koremc.world.Face
import org.koremc.world.FlatWorld
import org.koremc.world.MIN_Y
import org.koremc.world.MobKind
import org.koremc.world.Placer
import org.koremc.world.Vec3
import org.koremc.world.bedHalves
import org.koremc.world.blockPlacedBy
import org.koremc.world.place
import org.koremc.storage.PlayerSaves
import org.koremc.world.spawnMob
import java.security.interfaces.ECPublicKey
import java.util.UUID
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PROTOCOL = 2259
private const val TEXT = 9
private const val ANIMATE = 44
private const val LEVEL_EVENT_GENERIC = 124

/** Players sleeping in beds: what stops them, lying down, the night going by, and getting up. */
class SleepingTest {
    private val authority = TestAuthority()
    private val authenticator = LoginAuthenticator(MultiplayerTokenVerifier(keys = { authority.keys }), onlineMode = true)
    // Tests here move players far in one input to get them where they're wanted: the movement check is tested on its own.
    private val config = ServerConfig(protocol = PROTOCOL, viewDistance = 4, gameMode = GameMode.SURVIVAL, movementChecks = MovementChecks(reach = false, flying = false, vehicles = false))
    private lateinit var world: FlatWorld
    private lateinit var game: GameData
    private val clients = mutableListOf<Client>()
    private var saved: NbtMap? = null
    private var lastSave: NbtMap? = null

    @BeforeTest
    fun start() {
        assumeGameData()
        val data = vanillaData
        world = FlatWorld(data.blocks, listOf(data.blocks.defaultOf("minecraft:stone")!!))
        world.entities = data.entities
        game = GameData(
            world, emptyList(), org.koremc.protocol.BlockDefinitions(emptyList()), data.creative, emptyMap(), Drops(data.items, data.creative, data.blocks),
            players = object : PlayerSaves {
                override fun load(player: UUID) = saved

                override fun save(player: UUID, data: NbtMap) {
                    lastSave = data
                }
            },
            random = Random(1),
        )
    }

    private inner class Client(val entityId: Long, name: String, xuid: String) {
        private val key = ecKeyPair()
        private val batches = BatchCodec()
        private val sent = mutableListOf<ByteArray>()
        val session: Session = Session(
            config, game, networkId = "network-$entityId", entityId, key.public as ECPublicKey, authenticator,
            everyone = { clients.map { it.session } },
            schedule = { _, _ -> },
        ) { sent += it }

        init {
            clients += this
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(193).writeInt(PROTOCOL)))
            batches.enableCompression(256)
            sent.clear()
            val token = authority.multiplayerToken(key.public as ECPublicKey, xuid = xuid, displayName = name)
            sends(loginPacket(PROTOCOL, connectionRequest(tokenAuthentication(token), clientDataToken(key.private))))
            sends(packResponse(2, "downloadingfinished"))
            sends(packResponse(3, "resourcepackstackfinished"))
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(69).writeVarInt(2).writeByte(2)))
            session.receive(
                batches.encode(
                    listOf(
                        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(312).writeVarInt(2).writeBoolean(false)),
                        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(113).writeVarULong(entityId)),
                    ),
                ),
            )
            received()
        }

        fun sends(packet: ByteArray) = session.receive(batches.encode(listOf(packet)))

        fun received(): List<ByteArray> = sent.flatMap { batches.decode(it) }.also { sent.clear() }

        /** Clicks the top of the block at [pos] empty handed, from the spawn. */
        fun clicks(pos: BlockPos) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(2).writeVarUInt(0)
                    .writeVarInt(0).writeByte(1).writeBlockPos(pos).writeByte(1).writeVarInt(0).writeByte(0).heldItem()
                    .writeFloatLE(0.5f).writeFloatLE(-61.38f).writeFloatLE(0.5f)
                    .writeFloatLE(0.5f).writeFloatLE(1f).writeFloatLE(0.5f)
                    .writeVarUInt(world.blockAt(pos)).writeBoolean(true).writeByte(0),
            ),
        )

        /** Asks to get out of bed, as the client's button does. */
        fun leavesBed() = acts(6, BlockPos(0, 0, 0))

        /** Breaks the block at [pos], as a creative player does. */
        fun breaks(pos: BlockPos) = acts(13, pos)

        private fun acts(action: Int, pos: BlockPos) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(36).writeVarULong(entityId).writeVarInt(action)
                    .writeBlockPos(pos).writeBlockPos(BlockPos(0, 0, 0)).writeVarInt(1),
            ),
        )

        private fun packResponse(tag: Int, name: String) =
            ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(8).writeVarUInt(tag).writeString(name))
    }

    private fun ByteBuf.heldItem(): ByteBuf = writeShortLE(0).writeShortLE(0).writeVarUInt(0).writeBoolean(false).writeVarUInt(0).writeByteArray(ByteArray(10))

    /** The translated messages among [packets]: their keys, as sent. */
    private fun messages(packets: List<ByteArray>) = packets.filter { readId(it) == TEXT }.map { packet ->
        val buf = Unpooled.wrappedBuffer(packet)
        buf.readVarUInt()
        buf.readBoolean()
        buf.readByte()
        buf.readByte()
        buf.readString()
    }

    private fun readId(packet: ByteArray) = Unpooled.wrappedBuffer(packet).readVarUInt() and 0x3ff

    /** Places a bed beside the spawn, its head away from it. Returns its head. */
    private fun bed(): BlockPos {
        world.place(world.blocks.blockPlacedBy("minecraft:bed")!!, BlockPos(1, MIN_Y, 0), Face.UP, 0f, Placer(Face.EAST))
        return world.bedHalves(BlockPos(1, MIN_Y + 1, 0))!!.first
    }

    private fun tick() = clients.map { it.session }.tickSleep(game)

    @Test
    fun `a bed by day sets the spawn but won't let anyone sleep`() {
        val steve = Client(1, "Steve", "1111")
        val head = bed()
        world.time = 6000
        steve.clicks(head)
        val got = messages(steve.received())
        assertEquals(listOf("§7%tile.bed.respawnSet", "§7%tile.bed.noSleep"), got)
        assertNull(steve.session.sleepingIn)

        // Used again, the spawn's where it was, which goes unsaid.
        steve.clicks(head)
        assertEquals(listOf("§7%tile.bed.noSleep"), messages(steve.received()))

        steve.session.savePlayer()
        val save = assertNotNull(lastSave)
        assertEquals(head.x, save.getInt("SpawnBlockPositionX"))
        assertEquals(head.y, save.getInt("SpawnBlockPositionY"))
    }

    @Test
    fun `at night a player lies down, and once they've slept long enough the night ends and they get up`() {
        val steve = Client(1, "Steve", "1111")
        val head = bed()
        world.time = 18000
        steve.clicks(head)
        assertEquals(head, steve.session.sleepingIn)
        val got = steve.received()
        assertTrue(got.any { readId(it) == LEVEL_EVENT_GENERIC }, "the bed screen's count")
        assertEquals(1, (world.stateAt(head)!!.properties["occupied_bit"] as Number).toInt())
        repeat(5) { steve.session.tickHealth() }
        assertEquals(1, steve.session.sinceRest, "asleep, they rest")

        repeat(99) { tick() }
        assertEquals(18000L, world.time)
        tick()
        assertEquals(24000L, world.time)
        assertNull(steve.session.sleepingIn)
        assertTrue(steve.received().any { readId(it) == ANIMATE }, "shown getting up")
        assertEquals(0, (world.stateAt(head)!!.properties["occupied_bit"] as Number).toInt())
    }

    @Test
    fun `a bed someone sleeps in is theirs, and a monster near keeps anyone from sleeping`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        val head = bed()
        world.time = 18000
        steve.clicks(head)
        assertEquals(head, steve.session.sleepingIn)
        alex.received()
        alex.clicks(head)
        assertTrue("§7%tile.bed.occupied" in messages(alex.received()))

        // Steve alone isn't everyone, so the night goes on, however long he sleeps; leaving, he gets up.
        repeat(150) { tick() }
        assertEquals(18000L, world.time)
        steve.leavesBed()
        assertNull(steve.session.sleepingIn)

        world.spawnMob(MobKind.ZOMBIE, Vec3(head.x + 5.5f, head.y.toFloat(), head.z + 0.5f), random = Random(1))
        steve.received()
        steve.clicks(head)
        assertTrue("§7%tile.bed.notSafe" in messages(steve.received()))
        assertNull(steve.session.sleepingIn)
    }

    @Test
    fun `a sleeper's bed broken gets them up`() {
        val steve = Client(1, "Steve", "1111")
        val head = bed()
        world.time = 18000
        steve.clicks(head)
        assertEquals(head, steve.session.sleepingIn)
        steve.session.changeGameMode(GameMode.CREATIVE)
        steve.breaks(head)
        assertNull(steve.session.sleepingIn)
    }
}
