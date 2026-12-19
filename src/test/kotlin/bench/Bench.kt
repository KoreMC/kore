package org.koremc.bench

import kotlin.system.exitProcess
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.koremc.LoginAuthenticator
import org.koremc.auth.MultiplayerTokenVerifier
import org.koremc.auth.TestAuthority
import org.koremc.auth.ecKeyPair
import org.koremc.protocol.BatchCodec
import org.koremc.protocol.clientDataToken
import org.koremc.protocol.connectionRequest
import org.koremc.protocol.loginPacket
import org.koremc.protocol.readVarUInt
import org.koremc.protocol.tokenAuthentication
import org.koremc.protocol.writeString
import org.koremc.protocol.writeVarInt
import org.koremc.protocol.writeVarUInt
import org.koremc.protocol.writeVarULong
import org.koremc.registry.gameData
import java.security.KeyPair
import java.security.interfaces.ECPublicKey
import kotlin.io.path.isDirectory

/*
 * Kore's benchmarks, run with `gradlew bench`, or `gradlew bench --args="chunks"`
 * for one part: chunks, ticks, transport. They time what a server does on its
 * one thread, so the numbers say how much of each 50 ms tick each costs.
 */

internal const val PROTOCOL = 2259

fun main(args: Array<String>) {
    check(gameData.isDirectory()) { "No game data in ${gameData.toAbsolutePath()}" }
    val parts = args.toSet().ifEmpty { setOf("chunks", "ticks", "transport") }
    println("Kore benchmarks: ${parts.joinToString()} on ${Runtime.getRuntime().availableProcessors()} cores, Java ${System.getProperty("java.version")}")
    if ("chunks" in parts) chunkBench()
    if ("crowd" in parts) crowdBench()
    if ("ticks" in parts) tickBench()
    if ("mobs" in parts) mobBench()
    if ("scale" in parts) scaleBench()
    // scale:50 runs 50 players spread out alone, for profiling.
    parts.firstOrNull { it.startsWith("scale:") }?.let { scaleOne(it.substringAfter(':').toInt()) }
    if ("transport" in parts) transportBench()
    // The game loops the benches start keep threads of their own, which would keep Java running.
    exitProcess(0)
}

/** Times of a run, in milliseconds. */
class Stats(samples: List<Double>) {
    private val sorted = samples.sorted()
    val mean = samples.average()
    val median = sorted[sorted.size / 2]
    val p95 = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)]
    val max = sorted.last()

    override fun toString() = "mean %.3f ms, median %.3f, p95 %.3f, max %.3f".format(mean, median, p95, max)
}

/** Runs [block] [warmup] times, then [runs] times timed, in milliseconds. */
inline fun measure(warmup: Int, runs: Int, block: () -> Unit): Stats {
    repeat(warmup) { block() }
    val samples = ArrayList<Double>(runs)
    repeat(runs) {
        val start = System.nanoTime()
        block()
        samples += (System.nanoTime() - start) / 1e6
    }
    return Stats(samples)
}

internal val authority = TestAuthority()
internal val authenticator = LoginAuthenticator(MultiplayerTokenVerifier(keys = { authority.keys }), onlineMode = true)

/**
 * A game client's side of a login, as the tests play it: network settings,
 * login, the resource packs, then the loading screen closing. [send] takes
 * what it says, as the transport would hand it to the session.
 */
class FakeClient(val name: String, private val send: (ByteArray) -> Unit) {
    val key: KeyPair = ecKeyPair()
    val batches = BatchCodec()

    fun says(vararg packets: ByteArray) = send(batches.encode(packets.toList()))

    fun logIn(entityId: Long, xuid: String, radius: Int = 8) {
        says(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(193).writeInt(PROTOCOL)))
        batches.enableCompression(256)
        val token = authority.multiplayerToken(key.public as ECPublicKey, xuid = xuid, displayName = name)
        says(loginPacket(PROTOCOL, connectionRequest(tokenAuthentication(token), clientDataToken(key.private))))
        says(packResponse(2, "downloadingfinished"))
        says(packResponse(3, "resourcepackstackfinished"))
        says(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(69).writeVarInt(radius).writeByte(radius)))
        says(
            ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(312).writeVarInt(2).writeBoolean(false)),
            ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(113).writeVarULong(entityId)),
        )
    }

    /** A move to [x], [y], [z], facing [yaw], having moved [dx], [dz] this tick. */
    fun moves(x: Float, y: Float, z: Float, yaw: Float = 0f, dx: Float = 0f, dz: Float = 0f) = says(
        ByteBufUtil.getBytes(
            Unpooled.buffer()
                .writeVarUInt(144)
                .writeFloatLE(0f).writeFloatLE(yaw).writeFloatLE(x).writeFloatLE(y).writeFloatLE(z)
                .writeZero(8).writeFloatLE(yaw)
                .writeVarUInt(0)
                .writeVarUInt(1).writeVarUInt(0).writeVarInt(1).writeZero(8)
                .writeVarULong(100).writeFloatLE(dx).writeFloatLE(0f).writeFloatLE(dz).writeZero(5).writeZero(28),
        ),
    )

    /** The packets in batches the server sent, by their IDs, each with its body. */
    fun packetsIn(batch: ByteArray): List<Pair<Int, io.netty.buffer.ByteBuf>> =
        batches.decode(batch).map { bytes -> Unpooled.wrappedBuffer(bytes).let { it.readVarUInt().toInt() and 0x3FF to it } }

    private fun packResponse(tag: Int, name: String) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(8).writeVarUInt(tag).writeString(name))
}

internal fun mb(bytes: Long) = "%.2f MB".format(bytes / 1e6)
