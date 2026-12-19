package org.koremc

import org.koremc.network.rtc.DEFAULT_STUN_SERVERS
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.koremc.storage.FlatPreset
import org.koremc.world.CommandLimits
import org.koremc.world.Features
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

private val log = LoggerFactory.getLogger("org.koremc.KoreSettings")

/**
 * Where Kore keeps the server-wide settings of its own, which the game's
 * dedicated server doesn't have, beside server.properties. Each world's
 * own are in its folder, in config.json (see [WorldConfig]).
 */
val KORE_SETTINGS: Path = Path.of("kore.json")

/** Where Kore 0.1.0 to 0.2.0 kept them, with comments, and with the settings each world now has of its own. */
val COMMENTED_KORE_SETTINGS: Path = Path.of("kore.jsonc")

/**
 * Reads Kore's JSON files leniently, comments and a comma after the last
 * setting allowed, as people editing them by hand write them, and writes
 * them plainly, a tab in, as the game's own JSON is.
 */
@OptIn(ExperimentalSerializationApi::class)
internal val settingsJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    allowComments = true
    allowTrailingComma = true
    prettyPrint = true
    prettyPrintIndent = "\t"
}

/** How players reach the server. */
@Serializable
data class NetworkSettings(
    /** The addresses players reach the server at, IP addresses or host names; empty for every address this computer has that others can reach. */
    val advertisedAddresses: List<String> = emptyList(),
    /**
     * The STUN servers asked for this computer's public address, `host:port`,
     * when [advertisedAddresses] is empty: players outside its network reach
     * it there, if its port is forwarded to it. Empty asks none.
     */
    val stunServers: List<String> = DEFAULT_STUN_SERVERS,
    /**
     * Whether the server asks the router to forward its port to it, TCP and
     * UDP, through UPnP, so players outside its network can join without
     * the port forwarded by hand. Off unless it's switched on, as it opens
     * the router's port to anyone.
     */
    val upnp: Boolean = false,
    /** Shown to players, as text the server can't vouch for, the first time they accept its key. */
    val operatorDomain: String = "localhost",
)

/**
 * Kore's own commands, which the game doesn't have, each there unless
 * kore.json switches it off: `/about`, for what the server runs on and its
 * plugins, and `/reload`, for reloading plugins.
 */
@Serializable
data class KoreCommands(val about: Boolean = true, val reload: Boolean = true)

/** The settings in kore.json: the server's own, which neither server.properties nor a world's config.json has a place for. */
@Serializable
private data class KoreSettings(
    val shutdownMessage: String,
    // How players reach the server, then how it sends them the world, how it checks them, and what's left for its owner: written in this order.
    val network: NetworkSettings,
    val chunkSending: ChunkSending,
    val movementChecks: MovementChecks,
    val commandLimits: CommandLimits,
    val koreCommands: KoreCommands,
    val logs: LogSettings,
)

/** Settings an older kore.json or kore.jsonc had at its top level, which are in `network` now. */
private val MOVED_TO_NETWORK = listOf("advertisedAddresses", "operatorDomain")

/** Settings an older kore.json or kore.jsonc had, which each world has of its own now, in its config.json. */
private val MOVED_TO_WORLDS = listOf("flatWorldPreset", "features")

/**
 * These settings, with Kore's own from [file], kore.json. With no file,
 * but [older], kore.jsonc, there, that's read instead, written again as
 * kore.json, and kept beside it as kore.jsonc.old. With neither, writes
 * one with every setting as these have them. A file without some of them,
 * or without some of a setting's own, is written again with them, keeping
 * the rest. What an older file had that each world has of its own now,
 * its flat world preset and the game's systems switched off, comes back
 * as these settings' [ServerConfig.flatWorldPreset] and
 * [ServerConfig.features], which a world's config.json starts from.
 */
fun ServerConfig.withKoreSettings(file: Path, older: Path? = null): ServerConfig {
    val defaults = settingsJson.encodeToJsonElement(
        KoreSettings.serializer(), KoreSettings(
            shutdownMessage = shutdownMessage, network = NetworkSettings(advertisedAddresses, stunServers, upnp, operatorDomain), chunkSending = chunkSending,
            movementChecks = movementChecks, commandLimits = commandLimits, koreCommands = koreCommands, logs = logs,
        ),
    ).jsonObject
    val source = when {
        file.exists() -> file
        older != null && older.exists() -> older
        else -> {
            file.writeText(written(defaults))
            log.info("Made {} with Kore's own settings", file)
            return this
        }
    }
    val read = parse(source)
    // An older file's settings, where they are now: some in network, some in each world's config.json.
    val network = JsonObject(MOVED_TO_NETWORK.mapNotNull { key -> read[key]?.let { key to it } }.toMap() + ((read["network"] as? JsonObject).orEmpty()))
    val saved = JsonObject(read.filterKeys { it !in MOVED_TO_NETWORK && it !in MOVED_TO_WORLDS } + ("network" to network))
    val moved = read.keys.filter { it in MOVED_TO_NETWORK || it in MOVED_TO_WORLDS }
    val missing = missingFrom(saved, defaults)
    val whole = filledIn(saved, defaults)
    if (source != file || moved.isNotEmpty() || missing.isNotEmpty()) {
        file.writeText(written(whole))
        when {
            source != file -> log.info("Moved Kore's settings from {} to {}, and each world's own to its config.json", source, file)
            moved.isNotEmpty() -> log.info("Moved {} in {}: each world has its own now, in its config.json", moved.joinToString(), file)
            else -> log.info("Added {} to {}", missing.joinToString(), file)
        }
    }
    if (source != file) source.moveTo(source.resolveSibling("${source.fileName}.old"), overwrite = true)
    val settings = try {
        settingsJson.decodeFromJsonElement(KoreSettings.serializer(), whole)
    } catch (e: SerializationException) {
        throw IllegalStateException("$file has a setting Kore can't read: ${e.message}", e)
    } catch (e: IllegalArgumentException) {
        throw IllegalStateException("$file has a setting Kore can't read: ${e.message}", e)
    }
    val preset = (read["flatWorldPreset"] as? JsonPrimitive)?.contentOrNull?.let { name ->
        FlatPreset.named(name) ?: throw IllegalStateException(
            "$source has no flat world preset called \"$name\": the game's are ${FlatPreset.entries.joinToString { "\"${it.title}\"" }}",
        )
    }
    val features = read["features"]?.let { element ->
        try {
            settingsJson.decodeFromJsonElement(Features.serializer(), element)
        } catch (e: SerializationException) {
            throw IllegalStateException("$source has features Kore can't read: ${e.message}", e)
        }
    }
    return copy(
        advertisedAddresses = settings.network.advertisedAddresses, stunServers = settings.network.stunServers, upnp = settings.network.upnp, operatorDomain = settings.network.operatorDomain, shutdownMessage = settings.shutdownMessage,
        commandLimits = settings.commandLimits, logs = settings.logs, koreCommands = settings.koreCommands, movementChecks = settings.movementChecks, chunkSending = settings.chunkSending, flatWorldPreset = preset ?: flatWorldPreset, features = features ?: this.features,
    )
}

/** The JSON object of settings in [file]. */
internal fun parse(file: Path): JsonObject = try {
    settingsJson.parseToJsonElement(file.readText()).jsonObject
} catch (e: SerializationException) {
    throw IllegalStateException("$file isn't JSON Kore can read: ${e.message}", e)
} catch (e: IllegalArgumentException) {
    throw IllegalStateException("$file isn't a JSON object of settings: ${e.message}", e)
}

/** The settings in [defaults] that [saved] doesn't have, and those within one it has, as `setting.own`. */
internal fun missingFrom(saved: JsonObject, defaults: JsonObject, prefix: String = ""): List<String> = defaults.flatMap { (key, default) ->
    val there = saved[key]
    when {
        there == null -> listOf(prefix + key)
        default is JsonObject && there is JsonObject -> missingFrom(there, default, "$prefix$key.")
        else -> emptyList()
    }
}

/** [saved] with what it's missing of [defaults], in the defaults' order, and anything else it has after. */
internal fun filledIn(saved: JsonObject, defaults: JsonObject): JsonObject = JsonObject(
    defaults.mapValues { (key, default) ->
        val there = saved[key]
        if (default is JsonObject && there is JsonObject) filledIn(there, default) else there ?: default
    } + saved.filterKeys { it !in defaults },
)

/** [settings] as Kore writes its JSON files. */
internal fun written(settings: JsonObject): String = settingsJson.encodeToString(JsonElement.serializer(), settings) + "\n"
