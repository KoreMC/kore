package org.koremc.network

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAN_IP = "urn:schemas-upnp-org:service:WANIPConnection:1"

/** A router's description as they look: the forwarding service two devices down, its control URL relative, a dial-up one besides. */
private fun description(urlBase: String? = null) = """
    <?xml version="1.0"?>
    <root xmlns="urn:schemas-upnp-org:device-1-0">
      ${urlBase?.let { "<URLBase>$it</URLBase>" } ?: ""}
      <device>
        <deviceType>urn:schemas-upnp-org:device:InternetGatewayDevice:1</deviceType>
        <deviceList><device>
          <deviceType>urn:schemas-upnp-org:device:WANDevice:1</deviceType>
          <deviceList><device>
            <deviceType>urn:schemas-upnp-org:device:WANConnectionDevice:1</deviceType>
            <serviceList>
              <service><serviceType>urn:schemas-upnp-org:service:WANPPPConnection:1</serviceType><controlURL>/ppp</controlURL></service>
              <service><serviceType>$WAN_IP</serviceType><controlURL>/ctl/IPConn</controlURL></service>
            </serviceList>
          </device></deviceList>
        </device></deviceList>
      </device>
    </root>
""".trimIndent()

private fun fault(code: Int) = """
    <?xml version="1.0"?>
    <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring>
    <detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>$code</errorCode><errorDescription>Error $code</errorDescription></UPnPError></detail>
    </s:Fault></s:Body></s:Envelope>
""".trimIndent()

private fun answer(action: String, vararg values: Pair<String, String>) =
    "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><u:${action}Response xmlns:u=\"$WAN_IP\">" +
        values.joinToString("") { (k, v) -> "<$k>$v</$k>" } + "</u:${action}Response></s:Body></s:Envelope>"

/** A router on loopback that describes itself and forwards ports, keeping what it's asked, failing as [refuse] says. */
private class FakeRouter(var external: String = "203.0.113.7", val refuse: (action: String, body: String) -> Int? = { _, _ -> null }) : AutoCloseable {
    val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/desc.xml") { exchange ->
            val body = description().toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        createContext("/ctl/IPConn") { exchange ->
            val action = exchange.requestHeaders.getFirst("SOAPAction").trim('"').substringAfter('#')
            val body = exchange.requestBody.readBytes().decodeToString()
            asked += "$action " + Regex("<(NewProtocol|NewLeaseDuration|NewInternalClient|NewExternalPort)>([^<]*)<").findAll(body).joinToString(" ") { "${it.groupValues[1]}=${it.groupValues[2]}" }
            val code = refuse(action, body)
            val (status, reply) = when {
                code != null -> 500 to fault(code)
                action == "GetExternalIPAddress" -> 200 to answer(action, "NewExternalIPAddress" to external)
                else -> 200 to answer(action)
            }
            val bytes = reply.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }
    val location: URI = URI("http://127.0.0.1:${server.address.port}/desc.xml")

    override fun close() = server.stop(0)
}

class UpnpTest {
    private val routers = ArrayList<FakeRouter>()

    private fun router(external: String = "203.0.113.7", refuse: (String, String) -> Int? = { _, _ -> null }) = FakeRouter(external, refuse).also { routers += it }

    @AfterTest
    fun stopRouters() = routers.forEach(FakeRouter::close)

    @Test
    fun `an SSDP search asks for what it names, and an answer says where the device describes itself`() {
        val search = ssdpSearch("urn:schemas-upnp-org:device:InternetGatewayDevice:1").decodeToString()
        assertTrue(search.startsWith("M-SEARCH * HTTP/1.1\r\n") && "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n" in search && search.endsWith("\r\n\r\n"), search)
        assertEquals(URI("http://192.168.1.1:5000/rootDesc.xml"), locationIn("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=120\r\nlocation: http://192.168.1.1:5000/rootDesc.xml\r\nST: x\r\n\r\n"))
        assertNull(locationIn("NOTIFY * HTTP/1.1\r\nLOCATION: http://192.168.1.1/\r\n\r\n"))
        assertNull(locationIn("HTTP/1.1 200 OK\r\nLOCATION: file:///etc/passwd\r\n\r\n"))
    }

    @Test
    fun `the forwarding service is found however deep, the IP one before dial-up, its URL against the description's or its URLBase`() {
        val location = URI("http://192.168.1.1:5000/rootDesc.xml")
        assertEquals(WAN_IP to URI("http://192.168.1.1:5000/ctl/IPConn"), wanServiceIn(description(), location))
        assertEquals(WAN_IP to URI("http://10.0.0.1:80/ctl/IPConn"), wanServiceIn(description("http://10.0.0.1:80/"), location))
        assertNull(wanServiceIn("<root><device><serviceList/></device></root>", location))
    }

    @Test
    fun `a description that brings in anything from elsewhere isn't read`() {
        val sneaky = "<?xml version=\"1.0\"?><!DOCTYPE r [<!ENTITY x SYSTEM \"file:///etc/hosts\">]><root>&x;</root>"
        assertFailsWith<Exception> { wanServiceIn(sneaky, URI("http://192.168.1.1/")) }
    }

    @Test
    fun `requests carry their arguments, escaped, and answers give theirs back or their error`() {
        val request = soapRequest(WAN_IP, "AddPortMapping", listOf("NewExternalPort" to "19132", "NewPortMappingDescription" to "Kore <&>"))
        assertTrue("<u:AddPortMapping xmlns:u=\"$WAN_IP\"><NewExternalPort>19132</NewExternalPort><NewPortMappingDescription>Kore &lt;&amp;&gt;</NewPortMappingDescription></u:AddPortMapping>" in request, request)
        assertEquals(mapOf("NewExternalIPAddress" to "203.0.113.7"), soapResult(answer("GetExternalIPAddress", "NewExternalIPAddress" to "203.0.113.7")))
        assertEquals(718, assertFailsWith<UpnpException> { soapResult(fault(718)) }.code)
    }

    @Test
    fun `private addresses, and an internet provider's shared ones, are told from public ones`() {
        for (private in listOf("192.168.1.1", "10.1.2.3", "172.16.0.1", "100.64.0.1", "100.127.255.254")) assertTrue(isPrivate(InetAddress.getByName(private)), private)
        for (public in listOf("203.0.113.7", "100.128.0.1", "8.8.8.8")) assertFalse(isPrivate(InetAddress.getByName(public)), public)
    }

    @Test
    fun `the port is forwarded, TCP and UDP, to this computer for an hour, and no longer once the server closes`() {
        val router = router()
        val gateway = assertNotNull(gatewayAt(router.location))
        val forwarding = UpnpForwarding(19132, find = { gateway })
        assertTrue(forwarding.open())
        forwarding.close()
        assertEquals(
            listOf(
                "AddPortMapping NewExternalPort=19132 NewProtocol=TCP NewInternalClient=127.0.0.1 NewLeaseDuration=3600",
                "AddPortMapping NewExternalPort=19132 NewProtocol=UDP NewInternalClient=127.0.0.1 NewLeaseDuration=3600",
                "GetExternalIPAddress ",
                "DeletePortMapping NewExternalPort=19132 NewProtocol=TCP",
                "DeletePortMapping NewExternalPort=19132 NewProtocol=UDP",
            ),
            router.asked,
        )
    }

    @Test
    fun `a router that only forwards for as long as it's up gets a forward without an end`() {
        val router = router { action, body -> if (action == "AddPortMapping" && "<NewLeaseDuration>3600<" in body) 725 else null }
        val forwarding = UpnpForwarding(19132, find = { gatewayAt(router.location) })
        assertTrue(forwarding.open())
        forwarding.close()
        assertEquals(listOf("TCP" to "3600", "TCP" to "0", "UDP" to "0"), router.asked.filter { it.startsWith("AddPortMapping") }.map { line ->
            Regex("NewProtocol=(\\w+)").find(line)!!.groupValues[1] to Regex("NewLeaseDuration=(\\d+)").find(line)!!.groupValues[1]
        })
    }

    @Test
    fun `a port another device has already isn't taken, and what was forwarded goes again`() {
        val router = router { action, body -> if (action == "AddPortMapping" && "<NewProtocol>UDP<" in body) 718 else null }
        val forwarding = UpnpForwarding(19132, find = { gatewayAt(router.location) })
        assertFalse(forwarding.open())
        forwarding.close()
        assertEquals(2, router.asked.count { it.startsWith("DeletePortMapping") })
        assertTrue(router.asked.none { it.startsWith("GetExternalIPAddress") })
    }

    @Test
    fun `with no router to be found, nothing is forwarded or undone`() {
        val forwarding = UpnpForwarding(19132, find = { null })
        assertFalse(forwarding.open())
        forwarding.close()
    }
}
