package org.koremc.bench

import io.netty.buffer.Unpooled
import io.netty.channel.embedded.EmbeddedChannel
import io.netty.channel.socket.DatagramPacket
import org.koremc.network.NetherNetConnection
import org.koremc.network.NetherNetRtcHandler
import org.koremc.network.rtc.DtlsCertificate
import org.koremc.network.rtc.DtlsContext
import org.koremc.network.rtc.DtlsTransport
import org.koremc.network.rtc.IceCredentials
import org.koremc.network.rtc.Peer
import org.koremc.network.rtc.Peers
import org.koremc.network.rtc.STUN_BINDING_REQUEST
import org.koremc.network.rtc.STUN_USERNAME
import org.koremc.network.rtc.STUN_USE_CANDIDATE
import org.koremc.network.rtc.dtlsClientEngine
import org.koremc.network.rtc.encodeStun
import org.koremc.network.sctp.Chunk
import org.koremc.network.sctp.CookieAck
import org.koremc.network.sctp.CookieEcho
import org.koremc.network.sctp.DataChunk
import org.koremc.network.sctp.Init
import org.koremc.network.sctp.Sack
import org.koremc.network.sctp.SctpPacket
import org.koremc.network.sctp.Tsn
import org.koremc.network.sctp.dcepOpen
import org.koremc.network.sctp.encode
import org.koremc.network.sctp.parsePacket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private val SERVER = InetSocketAddress("203.0.113.7", 19132)

/**
 * NetherNet, the whole of Kore's side of it: a client with its own DTLS and
 * SCTP, over Kore's handler, in memory. First what Kore's thread spends to
 * send a megabyte, then how long a join's worth of chunks takes to arrive
 * over a link with a round trip, and with loss, as its SCTP paces it.
 */
fun transportBench() {
    println("\n== NetherNet")
    for (size in listOf(200, 4_000, 60_000)) cpuRun(size)
    for ((rtt, loss) in listOf(0 to 0.0, 20 to 0.0, 60 to 0.0, 60 to 0.01, 150 to 0.02)) linkRun(rtt, loss)
}

/** Kore's thread's time to send messages of [size] bytes, a megabyte's worth at a time, to a client that acknowledges everything at once. */
private fun cpuRun(size: Int) {
    val link = Link()
    val message = Random(1).nextBytes(size)
    val count = maxOf(1, 4_000_000 / size)
    val stats = measure(2, 5) {
        repeat(count) {
            val start = System.nanoTime()
            link.connection.send(message)
            link.serverNanos += System.nanoTime() - start
            link.deliver(serverCpu = true)
        }
        link.drain()
    }
    val perMb = link.serverNanos / 1e6 / link.serverBytes * 1e6
    println("%6d-byte messages: %s for %s; Kore's own thread %.2f ms a megabyte (client's work left out)".format(size, stats, mb(count.toLong() * size), perMb))
}

/**
 * How long [megabytes] of chunk batches take to arrive over a link of [rttMs]
 * round trip losing [loss] of its packets either way, with the client
 * acknowledging every second packet as WebRTC's stacks do, timed on a clock
 * of the link's own.
 */
private fun linkRun(rttMs: Int, loss: Double, megabytes: Int = 4) {
    val link = Link()
    val random = Random(7)
    val batch = Random(2).nextBytes(60_000)
    val total = megabytes * 1_000_000 / batch.size
    var now = 0L
    // Datagrams on their way, by when they land, each way in the order they were sent, as a link without reordering keeps them.
    val toClient = ArrayDeque<Pair<Long, ByteArray>>()
    val toServer = ArrayDeque<Pair<Long, ByteArray>>()
    link.onServerDatagram = { bytes -> if (random.nextDouble() >= loss) toClient += now + rttMs / 2 to bytes }
    link.onClientDatagram = { bytes -> if (random.nextDouble() >= loss) toServer += now + rttMs / 2 to bytes }
    repeat(total) { link.connection.send(batch) }
    val goal = total.toLong() * batch.size
    while (link.received < goal && now < 120_000) {
        while (toServer.isNotEmpty() && toServer.first().first <= now) link.toServer(toServer.removeFirst().second)
        while (toClient.isNotEmpty() && toClient.first().first <= now) link.toClient(toClient.removeFirst().second)
        link.flushClient()
        now++
        link.advance(1)
    }
    val seconds = now / 1000.0
    println(
        "Round trip %3d ms, %4.1f%% loss: %d MB in %.2f s, %.2f MB/s%s".format(
            rttMs, loss * 100, megabytes, seconds, megabytes / seconds, if (link.received < goal) " (gave up at ${mb(link.received)})" else "",
        ),
    )
}

/** A client and Kore's NetherNet handler wired back to back in memory, the client with the reliable channel open. */
private class Link {
    private val serverCertificate = DtlsCertificate.generate()
    private val clientCertificate = DtlsCertificate.generate()
    private val client = InetSocketAddress("198.51.100.4", 52000)
    private val peer = Peer("1234", IceCredentials("kore", "korekorekorekorekorekore"), "game", listOf(clientCertificate.fingerprint), 262144)
    private val peers = Peers().apply { add(peer) }
    lateinit var connection: NetherNetConnection
    private val channel = EmbeddedChannel(NetherNetRtcHandler(peers, DtlsContext(serverCertificate), onConnect = { connection = it }))
    private val dtls: DtlsTransport
    private val pendingToServer = ArrayDeque<ByteArray>()

    /** Where the server's datagrams go, and the client's; straight across, by default. */
    var onServerDatagram: ((ByteArray) -> Unit)? = null
    var onClientDatagram: ((ByteArray) -> Unit)? = null

    var serverNanos = 0L
    var serverBytes = 0L
    var received = 0L
    private var tag = 0
    private var nextTsn = Tsn(1)
    private var cumulative: Tsn? = null
    private val ahead = java.util.TreeSet<Int>()
    private var unacked = 0

    init {
        channel.writeInbound(DatagramPacket(Unpooled.wrappedBuffer(stunCheck()), SERVER, client))
        channel.readOutbound<DatagramPacket>()?.release()
        dtls = DtlsTransport(dtlsClientEngine(clientCertificate)) { pendingToServer += it.toBytes() }
        handshakePump()
        val initAck = exchange(Init(false, 0x5EED, 1 shl 22, 1024, 1024, nextTsn)).filterIsInstance<Init>().single()
        tag = initAck.initiateTag
        cumulative = initAck.initialTsn - 1
        check(CookieAck in exchange(CookieEcho(checkNotNull(initAck.parameter(7)))))
        exchange(DataChunk(nextTsn, 0, 0, 50, dcepOpen("ReliableDataChannel", 0)).also { nextTsn += 1 })
        check(::connection.isInitialized) { "the reliable channel didn't open" }
        received = 0
    }

    /** Runs datagrams both ways till both go quiet, as the handshake needs, the client answering what it gets. */
    private fun handshakePump(): List<Chunk> = buildList {
        repeat(64) {
            while (pendingToServer.isNotEmpty()) channel.writeInbound(DatagramPacket(Unpooled.wrappedBuffer(pendingToServer.removeFirst()), SERVER, client))
            val out = generateSequence { channel.readOutbound<DatagramPacket>() }.toList()
            if (out.isEmpty()) return@buildList
            for (packet in out) {
                dtls.receive(packet.content().nioBuffer()).forEach { data ->
                    parsePacket(data)?.let { parsed ->
                        addAll(parsed.chunks)
                        parsed.chunks.filterIsInstance<DataChunk>().forEach(::take)
                    }
                }
                packet.release()
            }
        }
    }

    private fun exchange(vararg chunks: Chunk): List<Chunk> {
        dtls.write(SctpPacket(tag, chunks.toList()).encode())
        return handshakePump()
    }

    /** Moves what the server sent to the client and the client's acknowledgements back, timing the server's side, till both go quiet. */
    fun deliver(serverCpu: Boolean = false) {
        repeat(10_000) {
            val out = generateSequence { channel.readOutbound<DatagramPacket>() }.toList()
            if (out.isEmpty() && pendingToServer.isEmpty()) return
            for (packet in out) {
                val bytes = ByteArray(packet.content().readableBytes()).also { packet.content().readBytes(it) }
                packet.release()
                toClient(bytes)
            }
            flushClient()
            while (pendingToServer.isNotEmpty()) {
                val bytes = pendingToServer.removeFirst()
                val start = System.nanoTime()
                channel.writeInbound(DatagramPacket(Unpooled.wrappedBuffer(bytes), SERVER, client))
                if (serverCpu) serverNanos += System.nanoTime() - start
            }
        }
    }

    fun drain() = deliver()

    /** A datagram from the server arriving at the client: decrypted, its DATA counted, every second packet acknowledged. */
    fun toClient(bytes: ByteArray) {
        if (onServerDatagram == null) serverBytes += bytes.size
        for (data in dtls.receive(ByteBuffer.wrap(bytes))) {
            val packet = parsePacket(data) ?: continue
            for (chunk in packet.chunks) if (chunk is DataChunk) take(chunk)
            if (packet.chunks.any { it is DataChunk } && ++unacked >= 2) sack()
        }
    }

    /** A datagram from the client arriving at the server. */
    fun toServer(bytes: ByteArray) {
        channel.writeInbound(DatagramPacket(Unpooled.wrappedBuffer(bytes), SERVER, client))
    }

    /** Sends on what the server and the client have queued, through the link's own routes once they're set. */
    fun flushClient() {
        val route = onClientDatagram
        if (route != null) while (pendingToServer.isNotEmpty()) route(pendingToServer.removeFirst())
        val serverRoute = onServerDatagram ?: return
        generateSequence { channel.readOutbound<DatagramPacket>() }.forEach { packet ->
            serverRoute(ByteArray(packet.content().readableBytes()).also { packet.content().readBytes(it) })
            packet.release()
        }
    }

    /** The link's clock moving on [ms], firing Kore's timers that come due, and the client's delayed acknowledgement. */
    fun advance(ms: Long) {
        channel.advanceTimeBy(ms, TimeUnit.MILLISECONDS)
        channel.runScheduledPendingTasks()
        if (unacked > 0 && ++sinceAck >= 200) sack()
    }

    private var sinceAck = 0

    private fun take(chunk: DataChunk) {
        val base = cumulative ?: return
        val offset = chunk.tsn - base
        if (offset <= 0 || !ahead.add(offset)) return
        received += chunk.payload.size
        var advanced = 0
        while (ahead.remove(advanced + 1)) advanced++
        if (advanced > 0) {
            cumulative = base + advanced
            val shifted = ahead.map { it - advanced }
            ahead.clear()
            ahead.addAll(shifted)
        }
    }

    private fun sack() {
        unacked = 0
        sinceAck = 0
        val gaps = mutableListOf<IntRange>()
        for (offset in ahead) {
            val last = gaps.lastOrNull()
            if (last != null && last.last + 1 == offset) gaps[gaps.lastIndex] = last.first..offset else gaps += offset..offset
        }
        dtls.write(SctpPacket(tag, listOf(Sack(cumulative!!, 1 shl 22, gaps, emptyList()))).encode())
    }

    private fun stunCheck() = encodeStun(
        type = STUN_BINDING_REQUEST,
        transactionId = Random.nextBytes(12),
        attributes = listOf(STUN_USERNAME to "kore:game".toByteArray(), STUN_USE_CANDIDATE to ByteArray(0)),
        password = peer.localIce.pwd,
    )
}

private fun ByteBuffer.toBytes() = ByteArray(remaining()).also { get(it) }
