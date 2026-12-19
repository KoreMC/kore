package org.koremc.bench

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.koremc.ChunkRate
import org.koremc.ChunkSending
import org.koremc.GameData
import org.koremc.ServerConfig
import org.koremc.Session
import org.koremc.protocol.SubChunk
import org.koremc.protocol.SubChunkEntry
import org.koremc.protocol.SubChunkOffset
import org.koremc.protocol.SubChunkResult
import org.koremc.protocol.encode
import org.koremc.protocol.readVarInt
import org.koremc.protocol.subChunkPayload
import org.koremc.protocol.writeVarInt
import org.koremc.protocol.writeVarUInt
import org.koremc.registry.vanillaData
import org.koremc.world.Chunk
import org.koremc.world.ChunkLoader
import org.koremc.world.ChunkPos
import org.koremc.world.FlatWorld
import org.koremc.world.LoadedChunk
import org.koremc.world.PLAINS_BIOME_ID
import org.koremc.world.PalettedStorage
import org.koremc.world.SUB_CHUNK_VOLUME
import java.io.ByteArrayOutputStream
import com.fulcrumgenomics.jlibdeflate.LibdeflateCompressor
import java.util.zip.Deflater
import kotlin.random.Random

private const val LEVEL_CHUNK = 58
private const val SUB_CHUNKS = 24

/**
 * What sending a player their view costs: the chunk columns, then every
 * sub-chunk the client asks for, as a joining player asks, through a real
 * session, for a flat world and for terrain like a survival world's. Then
 * where the time goes: building sub-chunks, encoding packets, compressing.
 */
fun chunkBench() {
    println("\n== Chunks")
    val flat = FlatWorld(vanillaData.blocks, listOf("minecraft:bedrock", "minecraft:dirt", "minecraft:dirt", "minecraft:grass_block").map { vanillaData.blocks.defaultOf(it)!! })
    val terrain = FlatWorld(vanillaData.blocks, emptyList(), loader = { pos -> LoadedChunk(terrainChunk(pos)) })
    for ((name, world) in listOf("flat" to flat, "terrain" to terrain)) {
        world.entities = vanillaData.entities
        world.rules.set("doMobSpawning", false)
        val game = GameData.of(vanillaData, world)
        for (radius in listOf(8, 12)) joinBench(name, game, radius)
    }
    breakdown()
}

/** A view of [radius] chunks sent to players joining [game], timed end to end: their login, then their sub-chunks. */
private fun joinBench(name: String, game: GameData, radius: Int) {
    val config = ServerConfig(protocol = PROTOCOL, viewDistance = radius, chunkSending = ChunkSending(0, 0))
    var loginMs = 0.0
    var subChunkMs = 0.0
    var loginBytes = 0L
    var chunkBytes = 0L
    var columns = 0
    var requests = 0
    val runs = 6
    repeat(runs + 2) { run ->
        val sessions = mutableListOf<Session>()
        val sent = mutableListOf<ByteArray>()
        val client = FakeClient("Player$run") { bytes -> sessions.single().receive(bytes) }
        sessions += Session(config, game, "network-$run", game.world.newEntityId(), client.key.public as java.security.interfaces.ECPublicKey, authenticator, everyone = { sessions }, schedule = { _, _ -> }) { sent += it }
        var start = System.nanoTime()
        client.logIn(sessions.single().entityId, "100$run", radius)
        val login = (System.nanoTime() - start) / 1e6
        val positions = sent.drop(1).flatMap { batch -> client.packetsIn(batch).filter { it.first == LEVEL_CHUNK }.map { (_, body) -> ChunkPos(body.readVarInt(), body.readVarInt()) } }
        val loginSent = sent.sumOf { it.size.toLong() }
        sent.clear()
        // The client asks for each column's sub-chunks, bottom to top.
        val asks = positions.map { subChunkRequest(it) }
        start = System.nanoTime()
        asks.forEach { client.says(it) }
        val answered = (System.nanoTime() - start) / 1e6
        if (run >= 2) {
            loginMs += login
            subChunkMs += answered
            loginBytes += loginSent
            chunkBytes += sent.sumOf { it.size.toLong() }
            columns = positions.size
            requests = asks.size
        }
    }
    println(
        "%-8s view %2d: %4d columns. Login %.1f ms, %s sent; sub-chunks %.1f ms for %d requests (%.3f ms each), %s sent".format(
            name, radius, columns, loginMs / runs, mb(loginBytes / runs), subChunkMs / runs, requests, subChunkMs / runs / requests, mb(chunkBytes / runs),
        ),
    )
}

/** The client's SubChunkRequest for every sub-chunk of the column at [pos], from the bottom of the overworld. */
private fun subChunkRequest(pos: ChunkPos): ByteArray = ByteBufUtil.getBytes(
    Unpooled.buffer().writeVarUInt(175).writeVarInt(0).writeVarUInt(SUB_CHUNKS).apply {
        repeat(SUB_CHUNKS) { y -> writeByte(0).writeByte(y).writeByte(0) }
    }.writeIntLE(pos.x).writeIntLE(-4).writeIntLE(pos.z),
)

/** Where the time goes in answering a view of terrain: building each sub-chunk, encoding the packets, and compressing them, as Kore does and at other levels. */
private fun breakdown() {
    println("\n-- Where it goes, for 625 columns of terrain (a view of 12)")
    val positions = (-12..12).flatMap { x -> (-12..12).map { z -> ChunkPos(x, z) } }
    val chunks = positions.associateWith(::terrainChunk)
    val heights = ByteArray(256) { 16 }
    lateinit var entries: List<List<SubChunkEntry>>
    val build = measure(3, 10) {
        entries = positions.map { pos ->
            val chunk = chunks.getValue(pos)
            (0 until SUB_CHUNKS).map { index ->
                val offset = SubChunkOffset(0, index, 0)
                val blocks = chunk.subChunks.getOrNull(index)
                if (blocks == null) SubChunkEntry(offset, SubChunkResult.ALL_AIR, heights = heights)
                else SubChunkEntry(offset, SubChunkResult.FOUND, subChunkPayload(index, blocks, null, emptyList()), heights)
            }
        }
    }
    println("Building sub-chunks: $build")
    lateinit var packets: List<ByteArray>
    val encode = measure(3, 10) { packets = entries.mapIndexed { i, e -> SubChunk(positions[i].x, -4, positions[i].z, e).encode() } }
    val raw = packets.sumOf { it.size.toLong() }
    println("Encoding packets: $encode, ${mb(raw)} raw")
    for (level in listOf(Deflater.DEFAULT_COMPRESSION, 4, 1)) {
        var size = 0L
        val fresh = measure(2, 6) { size = packets.sumOf { deflate(it, level, null).size.toLong() } }
        val reused = Deflater(level, true)
        val kept = measure(2, 6) { packets.sumOf { deflate(it, level, reused).size.toLong() } }
        val name = if (level == Deflater.DEFAULT_COMPRESSION) "6 (zlib)" else "$level"
        println("zlib level %-10s new Deflater each: %s; one kept: %s; %s, %.1f%% of raw".format(name, fresh, kept, mb(size), size * 100.0 / raw))
    }
    for (level in listOf(6, 4, 1)) {
        var size = 0L
        val compressor = LibdeflateCompressor(level)
        val time = measure(2, 6) { size = packets.sumOf { compressor.deflateCompress(it).size.toLong() } }
        compressor.close()
        println("libdeflate level %-5s %s; %s, %.1f%% of raw".format(if (level == 6) "6 (Kore's)" else "$level", time, mb(size), size * 100.0 / raw))
    }
    // Setting blocks one at a time, as building, explosions and flowing water do.
    val chunk = chunks.getValue(ChunkPos(0, 0))
    val random = Random(1)
    val stone = vanillaData.blocks.defaultOf("minecraft:stone")!!.networkId
    var edited = chunk
    val set = measure(1, 5) {
        repeat(1000) { edited = edited.with(org.koremc.world.BlockPos(random.nextInt(16), random.nextInt(-64, 60), random.nextInt(16)), stone) }
    }
    println("Setting 1000 blocks in a column: $set (%.1f µs a block)".format(set.median * 1000 / 1000))
}

private fun deflate(data: ByteArray, level: Int, kept: Deflater?): ByteArray {
    val deflater = kept?.apply { reset() } ?: Deflater(level, true)
    try {
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream(data.size / 2 + 64)
        val buffer = ByteArray(8192)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        return out.toByteArray()
    } finally {
        if (kept == null) deflater.end()
    }
}

/** A number from 0 to 99 for the clump at [x], [y], [z], the same for the same clump. */
private fun cellNoise(x: Int, y: Int, z: Int): Int {
    var h = x * 73856093 xor y * 19349663 xor z * 83492791
    h = h xor (h ushr 13)
    h *= 0x5bd1e995
    return ((h xor (h ushr 15)) and 0x7FFFFFFF) % 100
}

/** Ids of what terrain is made of, deep to high. */
private val rock by lazy { listOf("minecraft:deepslate", "minecraft:stone", "minecraft:andesite", "minecraft:diorite", "minecraft:granite", "minecraft:tuff", "minecraft:gravel", "minecraft:dirt").map(::id) }
private val ores by lazy { listOf("minecraft:coal_ore", "minecraft:iron_ore", "minecraft:copper_ore", "minecraft:gold_ore", "minecraft:redstone_ore", "minecraft:lapis_ore", "minecraft:diamond_ore", "minecraft:deepslate_iron_ore").map(::id) }
private fun id(name: String) = vanillaData.blocks.defaultOf(name)!!.networkId

/**
 * A column like a survival world's: rock of several kinds with ores and
 * caves up to a hilly surface of dirt and grass, with water in the dips,
 * and air above, the same for the same [pos].
 */
fun terrainChunk(pos: ChunkPos): Chunk {
    val random = Random(pos.x * 31L + pos.z)
    val air = id("minecraft:air")
    val grass = id("minecraft:grass_block")
    val dirt = id("minecraft:dirt")
    val water = id("minecraft:water")
    val bedrock = id("minecraft:bedrock")
    val surface = IntArray(256) { 62 + ((pos.x * 16 + it / 16) % 9 + (pos.z * 16 + it % 16) % 7) - 4 + random.nextInt(2) }
    val top = surface.max()
    val subChunks = (0..((top + 64) shr 4)).map { index ->
        val values = IntArray(SUB_CHUNK_VOLUME) { block ->
            val x = block shr 8
            val z = (block shr 4) and 15
            val y = -64 + index * 16 + (block and 15)
            val height = surface[x * 16 + z]
            // Caves, veins and patches of other rock come in clumps of 4 blocks across, as noise lays them out.
            val cell = cellNoise(pos.x * 4 + (x shr 2), y shr 2, pos.z * 4 + (z shr 2))
            when {
                y == -64 -> bedrock
                y > height -> if (y <= 62) water else air
                y == height -> if (height < 62) dirt else grass
                y > height - 4 -> dirt
                cell < 6 -> air
                cell < 8 -> ores[(cell * 7 + y) and 7]
                cell < 20 -> rock[2 + cell % (rock.size - 2)]
                else -> if (y < 0) rock[0] else rock[1]
            }
        }
        PalettedStorage.of(values)
    }
    return Chunk(subChunks, List(SUB_CHUNKS) { PalettedStorage.filled(PLAINS_BIOME_ID) })
}

/**
 * Players joining at once, each asking for every sub-chunk of each column as
 * it arrives, ticked as the server ticks them: how long until every view is
 * in, and what each tick of the one thread costs meanwhile, with no limit on
 * sending chunks, as Kore had, and with its rates.
 */
fun crowdBench() {
    println("\n== A crowd joining at once, view 12, terrain")
    val world = FlatWorld(vanillaData.blocks, emptyList(), loader = { pos -> LoadedChunk(terrainChunk(pos)) })
    world.entities = vanillaData.entities
    world.rules.set("doMobSpawning", false)
    val game = GameData.of(vanillaData, world, maxPlayers = 100)
    crowdRun(game, 1, ChunkSending(0, 0), quiet = true) // Loads the chunks and warms up.
    for (players in listOf(1, 10, 50)) {
        for (sending in listOf(ChunkSending(0, 0), ChunkSending())) crowdRun(game, players, sending)
    }
}

private fun crowdRun(game: GameData, players: Int, sending: ChunkSending, quiet: Boolean = false) {
    val config = ServerConfig(protocol = PROTOCOL, viewDistance = 12, maxPlayers = players, chunkSending = sending)
    val sessions = mutableListOf<Session>()
    val inbox = List(players) { mutableListOf<ByteArray>() }
    val clients = List(players) { i ->
        val client = FakeClient("Crowd$i") { bytes -> sessions[i].receive(bytes) }
        sessions += Session(config, game, "crowd-$i", game.world.newEntityId(), client.key.public as java.security.interfaces.ECPublicKey, authenticator, everyone = { sessions }, schedule = { _, _ -> }) { inbox[i] += it }
        client
    }
    val got = IntArray(players)
    // Each client asks for the sub-chunks of every column that's come since it last looked.
    fun ask() {
        clients.forEachIndexed { i, client ->
            val batches = inbox[i].toList()
            inbox[i].clear()
            val columns = batches.flatMap { batch -> client.packetsIn(batch).filter { it.first == LEVEL_CHUNK }.map { (_, body) -> ChunkPos(body.readVarInt(), body.readVarInt()) } }
            got[i] += columns.size
            columns.forEach { client.says(subChunkRequest(it)) }
        }
    }
    var start = System.nanoTime()
    clients.forEachIndexed { i, client ->
        client.logIn(sessions[i].entityId, "300$i", 12)
        inbox[i].removeAt(0) // NetworkSettings, which comes before compression is on
    }
    ask()
    val first = (System.nanoTime() - start) / 1e6
    val rate = ChunkRate(sending.total)
    val ticks = mutableListOf<Double>()
    var tick = 0
    // As Sessions sends what's waiting each tick: the server's rate shared out, a different player first each tick.
    while (got.any { it < 441 } && tick < 2000) {
        start = System.nanoTime()
        rate.tick()
        for (n in 0 until players) rate.spend(sessions[(tick + n) % players].sendWaitingChunks(rate.now))
        ask()
        ticks += (System.nanoTime() - start) / 1e6
        tick++
    }
    if (quiet) return
    val busy = ticks.sorted()
    val p95 = busy.getOrElse((busy.size * 0.95).toInt().coerceAtMost(busy.size - 1)) { 0.0 }
    val over = ticks.count { it > 50 }
    println(
        "%2d players, %-17s: views in after %.2f s; joining %.0f ms, then %d ticks, p95 %.1f ms, max %.1f ms, %d over 50 ms".format(
            players, if (sending.perPlayer == 0 && sending.total == 0) "no limit (before)" else "${sending.perPlayer}/${sending.total} a second",
            (first + ticks.sumOf { maxOf(it, 50.0) }) / 1000, first, ticks.size, p95, busy.lastOrNull() ?: 0.0, over,
        ),
    )
}
