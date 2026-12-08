package org.koremc.tools

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.koremc.network.LAN_DISCOVERY_PORT
import org.koremc.network.decodeDiscovery
import org.koremc.network.encodeDiscovery
import org.koremc.protocol.readString
import org.koremc.protocol.readVarInt
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random
import kotlin.system.exitProcess

/**
 * Asks a server on the local network, as Mojang's dedicated server with
 * `enable-lan-visibility`, what it is, as games looking for LAN worlds do:
 * its name, and the protocol and version it speaks. Run it as
 * `gradlew serverInfo --args="127.0.0.1"`, to learn what a new release of
 * the dedicated server speaks before Mojang's docs say.
 */
fun main(args: Array<String>) {
    val host = InetAddress.getByName(args.firstOrNull() ?: "127.0.0.1")
    val info = DatagramSocket().use { socket ->
        socket.soTimeout = 5_000
        val request = encodeDiscovery(kind = 0, sender = Random.nextLong(), body = ByteArray(0))
        socket.send(DatagramPacket(request, request.size, host, LAN_DISCOVERY_PORT))
        val reply = DatagramPacket(ByteArray(4096), 4096)
        try {
            generateSequence { socket.receive(reply); decodeDiscovery(reply.data.copyOf(reply.length)) }.first { it.kind == 1 }
        } catch (e: SocketTimeoutException) {
            System.err.println("Nothing answered on $host:$LAN_DISCOVERY_PORT. Is the server running, with enable-lan-visibility=true?")
            exitProcess(1)
        }
    }
    println(readServerData(info.body).entries.joinToString("\n") { (key, value) -> "$key: $value" })
}

/** What a LAN discovery response says, as `serverData` in Kore's `LanDiscovery` writes it: its length, then the data as hex. */
internal fun readServerData(body: ByteArray): Map<String, Any> {
    val length = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).int
    val data = Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(String(body, 4, length, Charsets.UTF_8)))
    return linkedMapOf(
        "format" to data.readUnsignedByte().toInt(),
        "name" to data.readString(),
        "protocol" to data.readVarInt(),
        "version" to data.readString(),
        "level" to data.readString(),
        "players" to data.readVarInt(),
        "most players" to data.readVarInt(),
    )
}
