package org.koremc

import io.netty.bootstrap.Bootstrap
import io.netty.channel.ChannelOption
import io.netty.channel.EventLoopGroup
import io.netty.channel.nio.NioEventLoopGroup
import io.netty.channel.socket.InternetProtocolFamily
import io.netty.channel.socket.nio.NioDatagramChannel
import org.koremc.auth.AuthService
import org.koremc.command.Allowlist
import org.koremc.command.Backup
import org.koremc.command.Console
import org.koremc.command.ConsoleLogAppender
import org.koremc.network.LAN_DISCOVERY_PORT
import org.koremc.network.LanDiscovery
import org.koremc.network.NetherNetRtcHandler
import org.koremc.network.NetherNetSignalingHandler
import org.koremc.network.RtcServer
import org.koremc.network.ServerListPing
import org.koremc.network.ServerListPingHandler
import org.koremc.network.SignalingServer
import org.koremc.network.UpnpForwarding
import org.koremc.network.rtc.DtlsCertificate
import org.koremc.network.rtc.DtlsContext
import org.koremc.network.rtc.LocalPeer
import org.koremc.network.rtc.withPublicAddress
import org.koremc.network.rtc.OperatorIdentity
import org.koremc.network.rtc.Peer
import org.koremc.network.rtc.Peers
import org.koremc.network.rtc.SdpOffer
import org.koremc.network.rtc.hostCandidates
import org.koremc.network.rtc.localAddresses
import org.koremc.network.rtc.maxSendableMessageSize
import org.koremc.network.rtc.verifiedClientKey
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.plugin.KoreSystem
import org.koremc.plugin.Plugins
import org.koremc.storage.WorldSettings
import org.koremc.storage.WorldStorage
import org.slf4j.LoggerFactory
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.FileSystems
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.path.exists
import kotlin.random.Random
import kotlin.system.exitProcess

private val log = LoggerFactory.getLogger("Kore")

fun main() {
    val started = System.nanoTime()
    // A crash on any thread lands in the log file too, not just the console.
    Thread.setDefaultUncaughtExceptionHandler { thread, e -> log.error("Uncaught exception on {}", thread.name, e) }
    // The jar says which Kore it is; run from the build, there's no telling.
    val kore = listOfNotNull("Kore", Sessions::class.java.`package`?.implementationVersion).joinToString(" ")
    log.info("Starting {} for Minecraft {}", kore, ServerConfig().version)
    val config = try {
        loadServerConfig(SERVER_PROPERTIES).withKoreSettings(KORE_SETTINGS, older = COMMENTED_KORE_SETTINGS)
    } catch (e: IllegalStateException) {
        log.error(e.message)
        exitProcess(1)
    }
    ConsoleLogAppender.showDebug = config.logs.debug
    val vanilla = try {
        VanillaData.load(gameDataIn(config.dataDirectory))
    } catch (e: NoSuchFileException) {
        log.error("Missing {}. Kore needs its game data in {}: clone https://github.com/KoreMC/data there.", e.file, config.dataDirectory.toAbsolutePath())
        exitProcess(1)
    }
    log.debug(
        "Loaded {} items, {} block states, {} biomes, {} recipes and {} enchantments for {}",
        vanilla.items.size, vanilla.blocks.states.size, vanilla.biomes.size, vanilla.recipes.recipes.size, vanilla.enchantments.all.size, config.version,
    )

    val addresses = config.advertisedAddresses.map(InetAddress::getByName).ifEmpty { localAddresses().withPublicAddress(config.stunServers, config.port) }
    val candidates = hostCandidates(config.port, addresses)
    if (candidates.isEmpty()) log.warn("No routable addresses found; clients will have nowhere to connect")
    candidates.forEach { log.debug("ICE candidate: {}", it) }

    val certificate = DtlsCertificate.generate()
    val localPeer = LocalPeer(
        certificate = certificate,
        identity = OperatorIdentity.loadOrCreate(config.operatorKeyFile, config.operatorDomain, issuer = config.name),
        candidates = candidates,
    )
    // Offline mode never contacts Minecraft's services, so it works without an internet connection.
    val auth = AuthService(config.version)
    if (config.onlineMode) auth.start() else log.warn("Offline mode: players aren't authenticated, so anyone can join as anyone")

    val peers = Peers()
    // What plugins reach of the server: they subscribe to its startup event as they load, which fires before any world is opened.
    val system = KoreSystem()
    val plugins = Plugins.load(config.pluginsDirectory).also { it.subscribeTo(system) }
    val items = ItemStacks(vanilla.items, vanilla.creative, vanilla.blocks)
    // Plugins register their worlds, with the settings each starts with, before any is opened.
    val registered = system.beforeEvents.startup.fire().worldRegistry.registered
    // Every world registered is played, besides level-name's, which players join. One no longer registered stays in its folder, unplayed.
    val names = listOf(config.level) + registered.keys.filter { it != config.level }
    val configs = try {
        names.associateWith { name ->
            worldConfigIn(config.worldsDirectory.resolve(name), WorldConfig.defaultsOf(config), registered[name], forceGameMode = name == config.level && config.forceGameMode)
        }
    } catch (e: IllegalStateException) {
        log.error(e.message)
        exitProcess(1)
    }
    val world = configs.getValue(config.level)
    val storages = LinkedHashMap<String, WorldStorage>()
    for ((name, settingsOf) in configs) {
        val directory = config.worldsDirectory.resolve(name)
        val settings = WorldSettings(
            settingsOf.gameMode, settingsOf.difficulty, config.allowCheats, settingsOf.seed ?: Random.nextLong(), config.version, config.protocol,
            // The world's config.json has the last word on its game mode.
            forceGameMode = true, levelType = settingsOf.generator.levelType, experiments = settingsOf.experiments,
        )
        val storage = try {
            WorldStorage.open(
                directory, name, settingsOf.layers(vanilla.blocks), vanilla.blocks, items, settings, vanilla.traits, vanilla.biomes, vanilla.entitiesWith(settingsOf.experiments),
                vanilla.loot, vanilla.itemTags, sharesIdsWith = storages.values.firstOrNull()?.world,
            )
        } catch (e: Exception) {
            log.error("Couldn't open the world in {}", directory.toAbsolutePath(), e)
            // Without the world players join, there's no server; another world is left out.
            if (name == config.level) exitProcess(1) else continue
        }
        // A world made before keeps its own seed, which its config.json says from then on.
        if (settingsOf.seed != storage.settings.seed) saveWorldConfig(directory, settingsOf.copy(seed = storage.settings.seed))
        storage.world.features = settingsOf.features
        storage.world.difficulty = settingsOf.difficulty
        storage.regions.values.forEach {
            it.world.enchantments = vanilla.enchantments
            it.world.trades = vanilla.trades
        }
        settingsOf.features.off.takeIf { it.isNotEmpty() }?.let { log.info("Running {} without {}, as {} switches them off", name, it.joinToString(), directory.resolve(WORLD_CONFIG)) }
        storages[name] = storage
    }
    val storage = storages.getValue(config.level)
    val running = config.copy(
        gameMode = world.gameMode, difficulty = world.difficulty, seed = storage.settings.seed, levelType = world.generator.levelType,
        features = world.features, experiments = world.experiments,
    )
    // One thread carries every client's UDP traffic and runs every session, so the world needs no locks.
    val loop = NioEventLoopGroup(1)
    // Completes when the server should stop: when `/stop` runs, or the signaling server closes.
    val stopping = CompletableFuture<Unit>()
    // Each world keeps its own players, but one whose config.json names another world's save, which it shares.
    fun playersOf(name: String): WorldStorage {
        val from = configs.getValue(name).playersFrom ?: return storages.getValue(name)
        return storages[from] ?: storages.getValue(name).also { log.warn("{} keeps its own players: playersFrom names {}, which isn't a world the server plays", name, from) }
    }
    // Each world played runs its own copy of each plugin its config.json names; one no world runs stops.
    plugins.runIn(storages.keys.associateWith { name -> configs.getValue(name)::runsPlugin })
    // Built once, on start, so no player's login pays to encode the definitions.
    // Each world takes as many players as the server does, or fewer, if its config.json says so.
    val games = storages.mapValues { (name, opened) ->
        val settingsOf = configs.getValue(name)
        GameData.of(
            vanilla, opened.world, items, players = playersOf(name), maxPlayers = minOf(config.maxPlayers, settingsOf.maxPlayers ?: config.maxPlayers), others = opened.others,
            name = name, gameMode = settingsOf.gameMode,
        ).also { game -> opened.regions.values.forEach { it.world.drops = game.drops } }
    }
    val game = games.getValue(config.level)
    if (games.size > 1) log.info("Playing {}, which players join, and {}, which they can be moved to", config.level, games.keys.drop(1).joinToString())
    // The allowlist needs players signed in, as the game's dedicated server has it, or anyone could join by a listed name.
    if (config.allowList && !config.onlineMode) log.warn("allow-list is on, but online-mode is off, so the allowlist stays off: without sign-in anyone could join by a listed name")
    val allowlist = Allowlist(config.allowlistFile, config.allowList && config.onlineMode, config.onlineMode) { on ->
        runCatching { saveServerSetting(SERVER_PROPERTIES, "allow-list", on.toString()) }.onFailure { log.warn("Couldn't save allow-list in {}", SERVER_PROPERTIES, it) }
    }.also { it.writeIfMissing() }
    val sessions = Sessions(
        running, game, LoginAuthenticator(auth.verifier, config.onlineMode), loop.next(),
        stop = { stopping.complete(Unit) }, saveWorld = { storages.values.forEach(WorldStorage::save) }, events = plugins, plugins = plugins, allowlist = allowlist,
        // Every world's files are held for a backup together.
        backup = object : Backup {
            override fun hold() = storages.values.map { it.hold() }.any { it }
            override fun resume() = storages.values.map { it.resume() }.any { it }
            override fun files() = storages.values.mapNotNull { it.heldFiles() }.takeIf { it.isNotEmpty() }?.flatten()
        },
        others = games - config.level,
    )
    // From here, plugins reach the world: its players, its blocks and commands.
    plugins.attach(sessions::pluginServer)

    // Saves the world one last time, on the sessions' thread as it always is, and tells everyone still on that the
    // server closed, then closes the world, however the server stops. It goes first, as closing the gameplay server
    // stops that thread.
    val closed = AtomicBoolean(false)
    fun closeWorld() {
        if (!closed.compareAndSet(false, true)) return
        log.info("Saving the world")
        runCatching { loop.submit(sessions::shutDown).get(SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.onFailure { log.error("Couldn't save the world as the server stopped", it) }
        storages.values.forEach(WorldStorage::close)
        // Plugins run on the sessions' thread, so they close there, between ticks, if it's still going.
        runCatching { loop.submit(plugins::close).get(SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.onFailure { plugins.close() }
    }

    // What the server list, LAN discovery and joining show of the server, as it is now.
    val status = { running.toJoinInfo(onlinePlayers = sessions.playerCount, maxPlayers = game.maxPlayers) }
    val serverList = ServerListPing(serverId = Random.nextLong(), port = config.port, portV6 = config.portV6, status = status)
    // A client's offer, over HTTP or LAN discovery, answered as the peer it'll connect as.
    val answerOffer = { networkId: String, offer: SdpOffer ->
        val clientKey = offer.verifiedClientKey(requireIdentity = config.onlineMode)
        localPeer.answer(offer).also { answer ->
            peers.add(Peer(networkId, answer.ice, offer.iceUfrag, offer.fingerprints, offer.maxSendableMessageSize, clientKey))
        }
    }
    val signaling = SignalingServer(
        address = InetSocketAddress(config.port),
        handler = NetherNetSignalingHandler(joinInfo = status, answerOffer = answerOffer),
    )
    val rtc = RtcServer(
        group = loop,
        address = InetSocketAddress(config.port),
        handler = NetherNetRtcHandler(
            peers = peers,
            dtls = DtlsContext(certificate),
            onConnect = sessions::connect,
            onMessage = sessions::receive,
            onDisconnect = sessions::disconnect,
            serverList = serverList,
        ),
    )

    val console = Console(sessions::runConsole)
    // Stops everything, the world first, however the server stops: by `/stop`, the signaling server closing, or Ctrl+C.
    val stopped = AtomicBoolean(false)
    val forwarding = if (config.upnp) UpnpForwarding(config.port) else null
    fun stopServer() {
        closeWorld()
        forwarding?.close()
        signaling.close()
        rtc.close()
        auth.close()
        if (stopped.compareAndSet(false, true)) log.info("Stopped the server")
        console.close()
    }
    Runtime.getRuntime().addShutdownHook(Thread(::stopServer, "kore-shutdown"))

    try {
        val tcp = try {
            signaling.bind().also { rtc.bind() }
        } catch (e: BindException) {
            log.error("Port {} is taken, most likely by another server: stop it, or give this one another server-port in {}", config.port, SERVER_PROPERTIES)
            // The shutdown hook closes the world on the way out.
            exitProcess(1)
        }
        log.debug("Listening for NetherNet on {} (TCP signaling, UDP gameplay)", tcp.localAddress())
        if (candidates.isNotEmpty()) log.info("Players can join on port {}, at {}", config.port, Listed(addresses.map { it.hostAddress }))
        // Only once the port's Kore's, so a router isn't asked to forward one another server has.
        forwarding?.start()
        if (config.portV6 != config.port) bindServerListV6(loop, config.portV6, serverList)
        if (config.lanVisibility) bindLanDiscovery(loop, LanDiscovery(Random.nextLong(), config.onlineMode, status, answerOffer))
        console.start()
        log.info("Started in {} seconds. Type `help` for commands", String.format(Locale.ROOT, "%.1f", (System.nanoTime() - started) / 1e9))
        tcp.closeFuture().addListener { stopping.complete(Unit) }
        stopping.join()
    } finally {
        stopServer()
    }
}

/** How long the last save waits for the sessions' thread before the server stops without it. */
private const val SAVE_TIMEOUT_SECONDS = 30L

/**
 * Where the game data is: in [directory], if it's there, as in a checkout
 * of Kore, and otherwise in the server's jar, which carries it. Without
 * either, [directory], for the error to name.
 */
private fun gameDataIn(directory: Path): Path {
    if (directory.exists()) return directory
    val carried = VanillaData::class.java.getResource("/data/blocks.json")?.toURI() ?: return directory
    if (carried.scheme == "jar") runCatching { FileSystems.newFileSystem(carried, emptyMap<String, Any>()) }
    return Path.of(carried).parent
}

/**
 * Answers the server list's pings on [port], for players who reach the
 * server by an IPv6 address, as the game pings those there, on the threads
 * of [group], which closing it shuts down. If it can't, it carries on
 * without, as the server list still finds the server by IPv4.
 */
private fun bindServerListV6(group: EventLoopGroup, port: Int, ping: ServerListPing) {
    runCatching {
        Bootstrap()
            .group(group)
            .channelFactory { NioDatagramChannel(InternetProtocolFamily.IPv6) }
            .handler(ServerListPingHandler(ping))
            .bind(InetSocketAddress(port))
            .sync()
    }.onFailure {
        log.warn("The server list won't find the server by IPv6: port {} isn't free ({})", port, it.message)
    }
}

/**
 * Listens for games looking for others on the local network, on the
 * threads of [group], which closing it shuts down. Games share the port,
 * as the game itself listens on it to find other worlds, so the server
 * does too. If it can't, it carries on without, as games can still join
 * by its address.
 */
private fun bindLanDiscovery(group: EventLoopGroup, discovery: LanDiscovery) {
    runCatching {
        Bootstrap()
            .group(group)
            .channelFactory { NioDatagramChannel(InternetProtocolFamily.IPv4) }
            .option(ChannelOption.SO_BROADCAST, true)
            .option(ChannelOption.SO_REUSEADDR, true)
            .handler(discovery)
            .bind(InetSocketAddress(LAN_DISCOVERY_PORT))
            .sync()
    }.onSuccess {
        log.debug("Games on the local network can find the server, on port {}", LAN_DISCOVERY_PORT)
    }.onFailure {
        log.warn("Games on the local network won't find the server: port {} isn't free ({})", LAN_DISCOVERY_PORT, it.message)
    }
}
