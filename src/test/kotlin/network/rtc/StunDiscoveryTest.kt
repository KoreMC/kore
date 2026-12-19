package org.koremc.network.rtc

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.HexFormat
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

private val hex = HexFormat.of()
private val TRANSACTION = hex.parseHex("b7e7a701bc34d686fa87dfae")

/** RFC 5769 §2.2: a Binding success with SOFTWARE, XOR-MAPPED-ADDRESS 192.0.2.1:32853, MESSAGE-INTEGRITY and FINGERPRINT. */
private val RFC_5769_IPV4_RESPONSE = hex.parseHex(
    "0101003c2112a442b7e7a701bc34d686fa87dfae" +
        "8022000b7465737420766563746f7220" +
        "002000080001a147e112a643" +
        "000800142b91f599fd9e90c38c7489f92af9ba53f06be7d7" +
        "80280004c07d4c96",
)

/** RFC 5769 §2.3: the same, from 2001:db8:1234:5678:11:2233:4455:6677. */
private val RFC_5769_IPV6_RESPONSE = hex.parseHex(
    "010100482112a442b7e7a701bc34d686fa87dfae" +
        "8022000b7465737420766563746f7220" +
        "002000140002a1470113a9faa5d3f179bc25f4b5bed2b9d9" +
        "00080014a382954e4be67bf11784c97c8292c275bfe3ed41" +
        "80280004c8fb0b4c",
)

/** A bare Binding success for [id] carrying [attribute], as a public STUN server may send it, without integrity or fingerprint. */
private fun success(id: ByteArray, type: Int, value: ByteArray): ByteArray =
    ByteBuffer.allocate(24 + value.size).putShort(0x0101).putShort((4 + value.size).toShort()).putInt(0x2112A442).put(id)
        .putShort(type.toShort()).putShort(value.size.toShort()).put(value).array()

/** XOR-MAPPED-ADDRESS's value for an IPv4 [address] and [port]. */
private fun xorMapped(address: InetAddress, port: Int): ByteArray {
    val cookie = ByteBuffer.allocate(4).putInt(0x2112A442).array()
    return ByteBuffer.allocate(8).put(0).put(1).putShort((port xor 0x2112).toShort())
        .put(ByteArray(4) { (address.address[it].toInt() xor cookie[it].toInt()).toByte() }).array()
}

class StunDiscoveryTest {
    @Test
    fun `a Binding request is a bare header, with the magic cookie and its transaction ID`() {
        assertContentEquals(hex.parseHex("000100002112a442b7e7a701bc34d686fa87dfae"), stunBindingRequest(TRANSACTION))
    }

    @Test
    fun `the mapped address comes out of RFC 5769's sample responses, IPv4 and IPv6`() {
        assertEquals(InetAddress.getByName("192.0.2.1"), mappedAddressIn(RFC_5769_IPV4_RESPONSE, TRANSACTION))
        assertEquals(InetAddress.getByName("2001:db8:1234:5678:11:2233:4455:6677"), mappedAddressIn(RFC_5769_IPV6_RESPONSE, TRANSACTION))
    }

    @Test
    fun `an answer to another request, an error, or nothing at all gives no address`() {
        assertNull(mappedAddressIn(RFC_5769_IPV4_RESPONSE, ByteArray(12)))
        assertNull(mappedAddressIn(RFC_5769_IPV4_RESPONSE.copyOf().also { it[1] = 0x11 }, TRANSACTION))
        assertNull(mappedAddressIn(RFC_5769_IPV4_RESPONSE.copyOf(12), TRANSACTION))
    }

    @Test
    fun `an older server's plain MAPPED-ADDRESS is read too`() {
        val plain = byteArrayOf(0, 1, 0x1F, 0x90.toByte(), 203.toByte(), 0, 113, 7)
        assertEquals(InetAddress.getByName("203.0.113.7"), mappedAddressIn(success(TRANSACTION, 0x0001, plain), TRANSACTION))
    }

    @Test
    fun `servers are written as host, host and port, or a stun URI`() {
        assertEquals("stun.l.google.com" to 19302, stunServerAddress("stun.l.google.com:19302"))
        assertEquals("stun.cloudflare.com" to 3478, stunServerAddress("stun:stun.cloudflare.com"))
        assertEquals("::1" to 3479, stunServerAddress("[::1]:3479"))
        assertNull(stunServerAddress("example.com:http"))
        assertNull(stunServerAddress(""))
    }

    @Test
    fun `the first server to answer gives the address it saw, past one that never does`() {
        val loopback = InetAddress.getLoopbackAddress()
        DatagramSocket(0, loopback).use { silent ->
            DatagramSocket(0, loopback).use { server ->
                val answering = thread {
                    val request = DatagramPacket(ByteArray(64), 64)
                    server.receive(request)
                    val id = request.data.copyOfRange(8, 20)
                    val reply = success(id, 0x0020, xorMapped(request.address, request.port))
                    server.send(DatagramPacket(reply, reply.size, request.socketAddress))
                }
                val found = discoverPublicAddress(listOf("127.0.0.1:${silent.localPort}", "stun:127.0.0.1:${server.localPort}"), timeoutMillis = 3000)
                answering.join()
                assertEquals(loopback, found)
            }
        }
    }

    @Test
    fun `with no server answering, it gives up in time`() {
        DatagramSocket(0, InetAddress.getLoopbackAddress()).use { silent ->
            val start = System.currentTimeMillis()
            assertNull(discoverPublicAddress(listOf("127.0.0.1:${silent.localPort}"), timeoutMillis = 600))
            assertTrue(System.currentTimeMillis() - start < 3000)
        }
    }

    @Test
    fun `a public address the computer doesn't have is offered after its own, and one it has, or none, changes nothing`() {
        val own = listOf(InetAddress.getByName("192.168.1.20"))
        val public = InetAddress.getByName("203.0.113.7")
        assertEquals(own + public, own.withPublicAddress(listOf("stun"), 19132) { public })
        assertEquals(own + public, (own + public).withPublicAddress(listOf("stun"), 19132) { public })
        assertEquals(own, own.withPublicAddress(listOf("stun"), 19132) { null })
        assertEquals(own, own.withPublicAddress(emptyList(), 19132) { fail("asked no servers") })
    }
}
