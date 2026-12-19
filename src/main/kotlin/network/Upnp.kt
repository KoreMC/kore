package org.koremc.network

import org.slf4j.LoggerFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

private val log = LoggerFactory.getLogger("org.koremc.network.Upnp")

private val SSDP_ADDRESS = InetSocketAddress("239.255.255.250", 1900)
private val SEARCHED = listOf(
    "urn:schemas-upnp-org:device:InternetGatewayDevice:1",
    "urn:schemas-upnp-org:device:InternetGatewayDevice:2",
)

/** The services a router forwards ports through, the newer before the older, and a dial-up line's last. */
private val WAN_SERVICES = listOf(
    "urn:schemas-upnp-org:service:WANIPConnection:2",
    "urn:schemas-upnp-org:service:WANIPConnection:1",
    "urn:schemas-upnp-org:service:WANPPPConnection:1",
)

private const val SOAP_ENVELOPE = "http://schemas.xmlsoap.org/soap/envelope/"
private val HTTP_TIMEOUT: Duration = Duration.ofSeconds(3)

/** A router's answer that it couldn't do what it was asked, with the UPnP error code it gave. */
class UpnpException(val code: Int?, message: String) : Exception(message)

/** An SSDP search for a router, sent to every device on the network that listens for one (UPnP Device Architecture §1.3.2). */
internal fun ssdpSearch(target: String): ByteArray =
    ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $target\r\n\r\n").toByteArray()

/** Where an SSDP answer says the device describes itself, if it's an answer with one. */
internal fun locationIn(answer: String): URI? {
    val lines = answer.split("\r\n", "\n")
    if (!lines.first().startsWith("HTTP/1.1 200")) return null
    val location = lines.drop(1).firstOrNull { it.substringBefore(':').trim().equals("LOCATION", ignoreCase = true) } ?: return null
    return runCatching { URI(location.substringAfter(':').trim()) }.getOrNull()?.takeIf { it.scheme == "http" && it.host != null }
}

/**
 * The XML in [text], read without anything it might bring in from
 * elsewhere, as what any device on the network sends can't be trusted.
 */
private fun parseXml(text: String): Element {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        isExpandEntityReferences = false
    }
    return factory.newDocumentBuilder().parse(InputSource(StringReader(text))).documentElement
}

private fun Element.descendants(name: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", name)
    return List(nodes.length) { nodes.item(it) as Element }
}

private fun Element.child(name: String): String? = descendants(name).firstOrNull()?.textContent?.trim()

/**
 * The service a router's [description], from [location], forwards ports
 * through, and where to send it requests, or null if it has none.
 */
internal fun wanServiceIn(description: String, location: URI): Pair<String, URI>? {
    val root = parseXml(description)
    val base = root.child("URLBase")?.takeIf { it.isNotEmpty() }?.let { runCatching { URI(it) }.getOrNull() } ?: location
    val services = root.descendants("service").mapNotNull { service ->
        val type = service.child("serviceType") ?: return@mapNotNull null
        val control = service.child("controlURL") ?: return@mapNotNull null
        type to control
    }
    for (wanted in WAN_SERVICES) {
        val (type, control) = services.firstOrNull { it.first == wanted } ?: continue
        return type to base.resolve(control)
    }
    return null
}

private fun escaped(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** A SOAP request for [action] of [service], with [arguments] in the order the service lists them. */
internal fun soapRequest(service: String, action: String, arguments: List<Pair<String, String>>): String = buildString {
    append("<?xml version=\"1.0\"?>\r\n")
    append("<s:Envelope xmlns:s=\"$SOAP_ENVELOPE\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">")
    append("<s:Body><u:$action xmlns:u=\"$service\">")
    for ((name, value) in arguments) append("<$name>${escaped(value)}</$name>")
    append("</u:$action></s:Body></s:Envelope>")
}

/** What a SOAP answer gives back by name, or a [UpnpException] with its error, if it's a fault. */
internal fun soapResult(answer: String): Map<String, String> {
    val root = parseXml(answer)
    root.descendants("Fault").firstOrNull()?.let { fault ->
        val code = fault.child("errorCode")?.toIntOrNull()
        throw UpnpException(code, fault.child("errorDescription") ?: fault.child("faultstring") ?: "a fault")
    }
    val body = root.descendants("Body").firstOrNull() ?: return emptyMap()
    val result = body.descendants("*").firstOrNull { it.parentNode == body } ?: return emptyMap()
    return result.descendants("*").associate { it.localName to it.textContent.trim() }
}

/** A router that forwards ports through [service], taking requests at [control]. */
class UpnpGateway(val service: String, val control: URI, private val http: HttpClient = HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build()) {
    /** This computer's address as the router sees it, which ports are forwarded to. */
    val localAddress: InetAddress = DatagramSocket().use { socket ->
        socket.connect(InetSocketAddress(control.host, if (control.port > 0) control.port else 80))
        socket.localAddress
    }

    private fun call(action: String, vararg arguments: Pair<String, String>): Map<String, String> {
        val request = HttpRequest.newBuilder(control)
            .timeout(HTTP_TIMEOUT)
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .header("SOAPAction", "\"$service#$action\"")
            .POST(HttpRequest.BodyPublishers.ofString(soapRequest(service, action, arguments.toList())))
            .build()
        val answer = http.send(request, HttpResponse.BodyHandlers.ofString())
        val result = soapResult(answer.body())
        if (answer.statusCode() !in 200..299) throw UpnpException(null, "HTTP ${answer.statusCode()}")
        return result
    }

    /** The router's own address on the internet, as it says. */
    fun externalAddress(): InetAddress? =
        call("GetExternalIPAddress")["NewExternalIPAddress"]?.takeIf { it.isNotEmpty() }?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }

    /** Forwards [port] for [protocol], TCP or UDP, to the same port here, for [lease] seconds, 0 for as long as the router stays up. */
    fun forward(protocol: String, port: Int, lease: Int, description: String) {
        call(
            "AddPortMapping",
            "NewRemoteHost" to "", "NewExternalPort" to "$port", "NewProtocol" to protocol, "NewInternalPort" to "$port",
            "NewInternalClient" to localAddress.hostAddress, "NewEnabled" to "1", "NewPortMappingDescription" to description,
            "NewLeaseDuration" to "$lease",
        )
    }

    /** Stops forwarding [port] for [protocol]. */
    fun unforward(protocol: String, port: Int) {
        call("DeletePortMapping", "NewRemoteHost" to "", "NewExternalPort" to "$port", "NewProtocol" to protocol)
    }
}

/**
 * The router on this computer's network that takes UPnP, or null if none
 * answers within [timeoutMillis]: what each device that answers a search
 * describes itself as, from where it answered from, and nothing else.
 */
fun findGateway(timeoutMillis: Long = 3000): UpnpGateway? {
    val locations = LinkedHashSet<URI>()
    DatagramSocket().use { socket ->
        for (target in SEARCHED) ssdpSearch(target).let { socket.send(DatagramPacket(it, it.size, SSDP_ADDRESS)) }
        val deadline = System.currentTimeMillis() + timeoutMillis
        val answer = DatagramPacket(ByteArray(2048), 2048)
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) break
            socket.soTimeout = left.toInt()
            try {
                socket.receive(answer)
            } catch (e: SocketTimeoutException) {
                break
            }
            val location = locationIn(String(answer.data, 0, answer.length)) ?: continue
            // Only a description on the device that answered, so nothing on the network sends Kore elsewhere.
            if (runCatching { InetAddress.getByName(location.host) }.getOrNull() != answer.address) continue
            if (locations.add(location)) gatewayAt(location)?.let { return it }
        }
    }
    return null
}

/** The router that describes itself at [location], if it forwards ports. */
fun gatewayAt(location: URI, client: HttpClient? = null): UpnpGateway? = try {
    val http = client ?: HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build()
    val description = http.send(HttpRequest.newBuilder(location).timeout(HTTP_TIMEOUT).GET().build(), HttpResponse.BodyHandlers.ofString())
    if (description.statusCode() !in 200..299) {
        null
    } else {
        wanServiceIn(description.body(), location)?.let { (service, control) -> UpnpGateway(service, control, http) }
    }
} catch (e: Exception) {
    log.debug("Couldn't read the device description at {}: {}", location, e.message)
    null
}

/** Whether [address] is one only a private network has, so a router there isn't the one facing the internet. */
internal fun isPrivate(address: InetAddress): Boolean {
    if (address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isAnyLocalAddress) return true
    // 100.64.0.0/10, the shared space internet providers put many customers behind one address in.
    val bytes = address.address
    return address is Inet4Address && bytes[0].toInt() == 100 && (bytes[1].toInt() and 0xC0) == 64
}

/** How long a forward lasts before it's asked for again, in seconds: an hour, renewed each half hour. */
private const val LEASE_SECONDS = 3600

/** The error a router gives when it only forwards for as long as it stays up. */
private const val ONLY_PERMANENT_LEASES = 725

/** The error a router gives when the port's forwarded to another device already. */
private const val CONFLICT = 718

private val PROTOCOLS = listOf("TCP", "UDP")

/**
 * Has the router forward [port], TCP and UDP, to this computer through
 * UPnP: found in the background, so the server starts as quickly, asked
 * again each half hour while the server runs, and stopped as it closes.
 */
class UpnpForwarding(
    private val port: Int,
    private val find: () -> UpnpGateway? = { findGateway() },
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { Thread(it, "kore-upnp").apply { isDaemon = true } },
) : AutoCloseable {
    @Volatile private var gateway: UpnpGateway? = null
    @Volatile private var lease = LEASE_SECONDS

    /** Finds the router and forwards the port, in the background. */
    fun start() {
        scheduler.execute(::open)
    }

    /** Finds the router and forwards the port, there and then, which [start] does in the background. Whether it did. */
    internal fun open(): Boolean {
        val found = try {
            find()
        } catch (e: Exception) {
            log.debug("Searching for a UPnP router failed", e)
            null
        }
        if (found == null) {
            log.warn("Found no router that takes UPnP: turn UPnP on in its settings, or forward port {} there yourself, TCP and UDP", port)
            return false
        }
        if (!forward(found)) {
            // Not half forwarded: what went goes again.
            for (protocol in PROTOCOLS) runCatching { found.unforward(protocol, port) }
            return false
        }
        gateway = found
        val external = runCatching { found.externalAddress() }.getOrNull()
        when {
            external == null -> log.info("The router forwards port {}, TCP and UDP, to this computer through UPnP", port)
            isPrivate(external) -> log.warn(
                "The router forwards port {} through UPnP, but its own internet address, {}, is a private one: another router, or the internet provider, sits in front of it, so players outside may still not reach the server",
                port, external.hostAddress,
            )
            else -> log.info("The router forwards port {}, TCP and UDP, to this computer through UPnP: players outside this network can join at {}", port, external.hostAddress)
        }
        if (lease > 0) scheduler.scheduleAtFixedRate(::renew, lease / 2L, lease / 2L, TimeUnit.SECONDS)
        return true
    }

    /** Forwards both protocols on [gateway], falling back to a forward without an end if it takes no other. Whether both went. */
    private fun forward(gateway: UpnpGateway): Boolean {
        for (protocol in PROTOCOLS) {
            try {
                try {
                    gateway.forward(protocol, port, lease, DESCRIPTION)
                } catch (e: UpnpException) {
                    if (e.code != ONLY_PERMANENT_LEASES || lease == 0) throw e
                    lease = 0
                    gateway.forward(protocol, port, lease, DESCRIPTION)
                }
            } catch (e: UpnpException) {
                if (e.code == CONFLICT) {
                    log.warn("The router forwards port {} ({}) to another device already, so UPnP can't have it come here: free it in the router's settings, or give this server another port", port, protocol)
                } else {
                    log.warn("The router wouldn't forward port {} ({}) through UPnP: {}", port, protocol, e.message)
                }
                return false
            } catch (e: Exception) {
                log.warn("Couldn't ask the router to forward port {} ({}) through UPnP: {}", port, protocol, e.message ?: e.javaClass.simpleName)
                return false
            }
        }
        return true
    }

    private fun renew() {
        val gateway = gateway ?: return
        if (!forward(gateway)) log.warn("Couldn't renew the UPnP forward of port {}; players outside this network may stop reaching the server", port)
    }

    /** Stops forwarding the port, if it was, and the renewals. */
    override fun close() {
        scheduler.shutdownNow()
        val gateway = gateway ?: return
        this.gateway = null
        for (protocol in PROTOCOLS) runCatching { gateway.unforward(protocol, port) }.onFailure { log.debug("Couldn't stop forwarding port {} ({}): {}", port, protocol, it.message) }
        log.info("The router no longer forwards port {} to this computer", port)
    }

    private companion object {
        const val DESCRIPTION = "Kore"
    }
}
