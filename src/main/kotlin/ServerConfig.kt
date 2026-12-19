package org.koremc

import org.koremc.network.rtc.DEFAULT_STUN_SERVERS
import org.koremc.network.JoinInfo
import org.koremc.protocol.Difficulty
import org.koremc.protocol.GameMode
import org.koremc.storage.FlatPreset
import org.koremc.storage.LevelType
import org.koremc.world.CommandLimits
import org.koremc.world.Features
import java.nio.file.Path

/**
 * The server's settings, as server.properties and kore.json give them (see
 * [loadServerConfig] and [withKoreSettings]), and the world's own, as its
 * config.json gives them, once it's open (see [WorldConfig]). The defaults
 * are what new files start with.
 */
data class ServerConfig(
    /** TCP port for signaling and UDP port for gameplay. */
    val port: Int = 19132,
    /** The port the server answers the server list's pings on, besides [port], for players who reach it by an IPv6 address. */
    val portV6: Int = 19133,
    /**
     * Whether players must prove who they are through Xbox Live. Turn this
     * off only for local testing: offline mode admits anyone as anyone.
     */
    val onlineMode: Boolean = true,
    /** Whether only the players in [allowlistFile] may join. Kore won't have it on without [onlineMode]. */
    val allowList: Boolean = false,
    /** Where the players the allowlist lets in are kept, as the game's dedicated server keeps them. */
    val allowlistFile: Path = Path.of("allowlist.json"),
    /** Addresses to advertise as ICE candidates. Empty means every routable local address. */
    val advertisedAddresses: List<String> = emptyList(),
    /** STUN servers asked for the public address to advertise besides the local ones, when [advertisedAddresses] is empty. */
    val stunServers: List<String> = DEFAULT_STUN_SERVERS,
    /** Whether the router is asked to forward the server's port to it through UPnP. */
    val upnp: Boolean = false,
    /** Where the operator identity key lives. Clients pin it, so keep it safe and don't regenerate it. */
    val operatorKeyFile: Path = Path.of("operator.key"),
    /** Shown to players as untrusted text when they first accept this server's key. */
    val operatorDomain: String = "localhost",
    /** What players still on the server are told as it stops, which the game has no words of its own for. */
    val shutdownMessage: String = "Server closed",
    /** Where the game's item and block data lives: a checkout of https://github.com/KoreMC/data, for the release [protocol] is. */
    val dataDirectory: Path = Path.of("data"),
    val name: String = "Kore Server",
    /** The world's name, and the folder it's saved in, under [worldsDirectory]. */
    val level: String = "Bedrock level",
    /** What a new world is like. A world made before keeps its own. */
    val levelType: LevelType = LevelType.FLAT,
    /** The preset a new world's config.json starts with, from an older kore.jsonc. A world made before keeps its own layers. */
    val flatWorldPreset: FlatPreset = FlatPreset.CLASSIC_FLAT,
    /** Where plugins are, each in a folder of its own, with its plugin.json. */
    val pluginsDirectory: Path = Path.of("plugins"),
    /** Where worlds are saved, each in a folder of its own, as the game's dedicated server keeps them. */
    val worldsDirectory: Path = Path.of("worlds"),
    /** The most players on the server at once. Anyone else who tries to join is told it's full. */
    val maxPlayers: Int = 10,
    /** Whether players may join, unless a plugin turns them away. If not, only those a plugin lets in may. */
    val allowPlayerJoining: Boolean = true,
    /** Whether games on the local network find the server, as they find each other's worlds. */
    val lanVisibility: Boolean = true,
    /** The game mode new players start in, and a new world's. */
    val gameMode: GameMode = GameMode.SURVIVAL,
    /** Whether [gameMode] applies to a world made before, rather than the game mode it keeps. */
    val forceGameMode: Boolean = false,
    val difficulty: Difficulty = Difficulty.NORMAL,
    /**
     * Whether commands that change the game, like `/gamemode` and `/give`,
     * work. Only operators may run those anyway, and the console runs them
     * either way.
     */
    val allowCheats: Boolean = true,
    /** Where the operators are kept, as the game's dedicated server keeps them, by XUID. */
    val permissionsFile: Path = Path.of("permissions.json"),
    /** The seed of a new world, or null for a random one. A world made before keeps its own. */
    val seed: Long? = null,
    /** The most chunks around each player Kore will send, whatever the client asks for. */
    val viewDistance: Int = 8,
    /** The game's systems Kore runs: all of them, but for what an older kore.jsonc switched off, and then as the world's config.json says. */
    val features: Features = Features(),
    /** The most blocks a command changes at once: the game's own limits, unless kore.json changes them. */
    val commandLimits: CommandLimits = CommandLimits(),
    /** What the logs keep: what players say and the commands they run, and detail in the console, as kore.json says. */
    val logs: LogSettings = LogSettings(),
    /** Kore's own commands, `/about` and `/reload`, unless kore.json switches them off. */
    val koreCommands: KoreCommands = KoreCommands(),
    /** Whether players are put back for moving farther than they can, and kicked for doing it again and again, as kore.json says. */
    val movementChecks: MovementChecks = MovementChecks(),
    /** How fast chunks go out to players, beyond those right around each, as kore.json sets it. */
    val chunkSending: ChunkSending = ChunkSending(),
    /** The game's experiments the world has on, by the names level.dat gives them, as its config.json says. */
    val experiments: List<String> = emptyList(),
    // The version the server list shows and new worlds are saved as. Clients on any of the versions Kore
    // speaks can join, whichever this is: see GameVersion.
    val protocol: Int = 2259,
    val version: String = "1.26.70",
)

fun ServerConfig.toJoinInfo(onlinePlayers: Int, maxPlayers: Int = this.maxPlayers) = JoinInfo(
    name = name,
    protocol = protocol,
    version = version,
    level = level,
    players = onlinePlayers,
    maxPlayers = maxPlayers,
    gameType = gameMode.id,
)
