package org.koremc.network.rtc

import org.slf4j.LoggerFactory
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.SecureRandom

private val log = LoggerFactory.getLogger("org.koremc.network.rtc.StunDiscovery")

private const val STUN_DEFAULT_PORT = 3478
private const val STUN_MAPPED_ADDRESS = 0x0001
private const val STUN_HEADER_SIZE = 20
private const val STUN_COOKIE = 0x2112A442
private const val RETRY_MILLIS = 500L

/** The STUN servers Kore asks by default, as Endstone does: Google's and Cloudflare's. */
val DEFAULT_STUN_SERVERS = listOf("stun.l.google.com:19302", "stun.cloudflare.com:3478")

/** A STUN Binding request, asking the server what address it came from (RFC 8489 §6). */
internal fun stunBindingRequest(transactionId: ByteArray): ByteArray =
    ByteBuffer.allocate(STUN_HEADER_SIZE).putShort(STUN_BINDING_REQUEST.toShort()).putShort(0).putInt(STUN_COOKIE).put(transactionId).array()

/**
 * The address a STUN server saw a request come from, in its answer
 * [response] to the request of [transactionId], or null if it's not one:
 * from XOR-MAPPED-ADDRESS, or the older MAPPED-ADDRESS some servers send.
 */
internal fun mappedAddressIn(response: ByteArray, transactionId: ByteArray): InetAddress? {
    if (response.size < STUN_HEADER_SIZE) return null
    val buffer = ByteBuffer.wrap(response)
    if (buffer.getShort(0).toInt() and 0xFFFF != STUN_BINDING_SUCCESS || buffer.getInt(4) != STUN_COOKIE) return null
    if (!response.copyOfRange(8, 20).contentEquals(transactionId)) return null
    val end = minOf(response.size, STUN_HEADER_SIZE + (buffer.getShort(2).toInt() and 0xFFFF))
    var mapped: InetAddress? = null
    var offset = STUN_HEADER_SIZE
    while (offset + 4 <= end) {
        val type = buffer.getShort(offset).toInt() and 0xFFFF
        val length = buffer.getShort(offset + 2).toInt() and 0xFFFF
        val value = offset + 4
        if (value + length > end) return mapped
        if (length >= 8 && (type == STUN_XOR_MAPPED_ADDRESS || type == STUN_MAPPED_ADDRESS && mapped == null)) {
            val size = when (response[value + 1].toInt()) {
                0x01 -> 4
                0x02 -> 16
                else -> 0
            }
            if (size > 0 && length >= 4 + size) {
                val ip = response.copyOfRange(value + 4, value + 4 + size)
                if (type == STUN_XOR_MAPPED_ADDRESS) {
                    // XORed with the magic cookie, then the transaction ID, as they follow each other in the header.
                    for (i in ip.indices) ip[i] = (ip[i].toInt() xor response[4 + i].toInt()).toByte()
                    return InetAddress.getByAddress(ip)
                }
                mapped = InetAddress.getByAddress(ip)
            }
        }
        offset = value + ((length + 3) and 3.inv())
    }
    return mapped
}

/** Where [server], `host`, `host:port` or `stun:host:port`, is, or null if it's not written right. */
internal fun stunServerAddress(server: String): Pair<String, Int>? {
    val bare = server.trim().removePrefix("stun:")
    val (host, port) = when {
        bare.startsWith("[") -> bare.substringAfter('[').substringBefore(']') to bare.substringAfter("]", "").removePrefix(":")
        bare.count { it == ':' } == 1 -> bare.substringBefore(':') to bare.substringAfter(':')
        else -> bare to ""
    }
    if (host.isEmpty()) return null
    return host to (if (port.isEmpty()) STUN_DEFAULT_PORT else port.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null)
}

/**
 * The public IPv4 address this computer reaches the internet from, as the
 * first of [servers] to answer sees it, or null if none does within
 * [timeoutMillis]. Each is asked at once, and again every half second.
 */
fun discoverPublicAddress(servers: List<String>, timeoutMillis: Long = 2000): InetAddress? {
    if (servers.isEmpty()) return null
    val random = SecureRandom()
    val asked = servers.mapNotNull { server ->
        val (host, port) = stunServerAddress(server) ?: run {
            log.warn("Skipped STUN server \"{}\", which isn't host or host:port", server)
            return@mapNotNull null
        }
        val address = try {
            InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }
        } catch (e: java.net.UnknownHostException) {
            null
        } ?: run {
            log.debug("Couldn't find STUN server {}", host)
            return@mapNotNull null
        }
        InetSocketAddress(address, port) to ByteArray(12).also(random::nextBytes)
    }
    if (asked.isEmpty()) return null
    DatagramSocket().use { socket ->
        val deadline = System.currentTimeMillis() + timeoutMillis
        val answer = DatagramPacket(ByteArray(1500), 1500)
        var nextSend = 0L
        while (true) {
            val now = System.currentTimeMillis()
            if (now >= deadline) return null
            if (now >= nextSend) {
                for ((to, id) in asked) runCatching { socket.send(DatagramPacket(stunBindingRequest(id), STUN_HEADER_SIZE, to)) }
                nextSend = now + RETRY_MILLIS
            }
            socket.soTimeout = maxOf(1L, minOf(nextSend, deadline) - now).toInt()
            try {
                socket.receive(answer)
            } catch (e: SocketTimeoutException) {
                continue
            }
            val response = answer.data.copyOf(answer.length)
            for ((from, id) in asked) {
                if (from != answer.socketAddress) continue
                mappedAddressIn(response, id)?.let { return it }
            }
        }
    }
}

/**
 * These addresses, with this computer's public one after them, if [servers]
 * find one it doesn't have itself, as behind a home router: players outside
 * its network reach the server there once [port], TCP and UDP, is forwarded to it.
 */
fun List<InetAddress>.withPublicAddress(servers: List<String>, port: Int, discover: (List<String>) -> InetAddress? = ::discoverPublicAddress): List<InetAddress> {
    if (servers.isEmpty()) return this
    val public = discover(servers) ?: run {
        log.info("No STUN server answered, so only players on this computer's own networks can find it; set network.advertisedAddresses in kore.json for others")
        return this
    }
    // A server with its public address on it, as most rented ones have, offers it already.
    if (public in this) return this
    log.info("Players outside this network can join at {}, once port {}, TCP and UDP, is forwarded to this computer", public.hostAddress, port)
    return this + public
}
