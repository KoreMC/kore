package org.koremc

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import org.koremc.protocol.Difficulty
import org.koremc.protocol.GameMode
import org.koremc.storage.FlatLayers
import org.koremc.storage.FlatPreset
import org.koremc.storage.LevelDat
import org.koremc.storage.LevelType
import org.koremc.storage.biomeId
import org.koremc.registry.BlockPalette
import org.koremc.world.Features
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.writeText

private val log = LoggerFactory.getLogger("org.koremc.WorldConfig")

/** The name of the file in each world's folder with the world's own settings. */
const val WORLD_CONFIG = "config.json"

/**
 * The Off-hand Parity experiment, by its level.dat name: players use what's
 * in their off-hand, as in Java, and swap it with their hand by a key, and
 * mobs take what they're given from whichever hand the player uses.
 */
const val OFFHAND_PARITY = "offhand_parity"

/** How a new world's terrain is made, by the names plugins and config.json give them. */
enum class WorldGenerator(val title: String) {
    /** Worlds that go on for ever, with hills, caves and oceans, which Kore can't make yet, and makes classic flat ones instead. */
    DEFAULT("Default"),

    /** Superflat worlds, of a [WorldConfig.flatPreset]. */
    FLAT("Flat"),

    /** Nothing but air, with a stone platform to start on: the flat preset The Void. */
    VOID("Void"),
    ;

    /** What level.dat and server.properties call worlds made this way. */
    val levelType get() = if (this == DEFAULT) LevelType.DEFAULT else LevelType.FLAT

    companion object {
        fun named(name: String): WorldGenerator? = entries.find { it.title.equals(name, ignoreCase = true) }

        /** The generator a world of [type], as server.properties names them, is made by. */
        fun of(type: LevelType): WorldGenerator = if (type == LevelType.DEFAULT) DEFAULT else FLAT
    }
}

/** The game modes a world can have, with the names Script API's `GameMode` gives them. */
private val GAME_MODES = mapOf("Survival" to GameMode.SURVIVAL, "Creative" to GameMode.CREATIVE, "Adventure" to GameMode.ADVENTURE, "Spectator" to GameMode.SPECTATOR)

/** The name Script API's `GameMode` gives [mode]. */
val GameMode.title get() = GAME_MODES.entries.first { it.value == this }.key

/** The game mode Script API's `GameMode` calls [name], if it's one. */
fun gameModeTitled(name: String): GameMode? = GAME_MODES[name]

/** The name Script API's `Difficulty` gives this. */
val Difficulty.title get() = name.lowercase().replaceFirstChar(Char::uppercase)

/**
 * What a world's config.json can say of it, each left out to keep what it
 * would be otherwise: what a plugin registering the world asks of it, as
 * `worldRegistry.registerWorld` takes them.
 */
data class WorldOptions(
    val gameMode: GameMode? = null,
    val difficulty: Difficulty? = null,
    val maxPlayers: Int? = null,
    val seed: Long? = null,
    val generator: WorldGenerator? = null,
    val flatPreset: FlatPreset? = null,
    val biome: String? = null,
    val experiments: List<String>? = null,
    val plugins: List<String>? = null,
    val features: Features? = null,
    val playersFrom: String? = null,
) {
    init {
        require(gameMode != GameMode.DEFAULT) { "a world's game mode can't be the world's own" }
        require(maxPlayers == null || maxPlayers > 0) { "maxPlayers must be above 0, not $maxPlayers" }
        require(biome == null || biomeId(biome) != null) { "there's no biome called $biome" }
    }

    companion object {
        /** The settings a world has, by the names config.json and `registerWorld` give them. */
        val KEYS = listOf("gameMode", "difficulty", "maxPlayers", "seed", "generator", "flatPreset", "biome", "experiments", "plugins", "features", "playersFrom")

        /**
         * What [json] says of a world, as config.json and `registerWorld`
         * write it, each setting left out, or null, left unset. The game's
         * systems it doesn't switch are as [features] has them. A setting
         * Kore can't read, or doesn't know, is an [IllegalArgumentException]
         * saying what's wrong.
         */
        fun parse(json: JsonObject, features: Features = Features()): WorldOptions {
            fun wrong(key: String, why: String): Nothing = throw IllegalArgumentException("$key $why")
            fun text(key: String): String? = when (val value = json[key]) {
                null, JsonNull -> null
                is JsonPrimitive -> value.contentOrNull?.takeIf { value.isString } ?: wrong(key, "must be text, not $value")
                else -> wrong(key, "must be text, not $value")
            }
            fun texts(key: String): List<String>? = when (val value = json[key]) {
                null, JsonNull -> null
                is JsonArray -> value.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: wrong(key, "must be a list of text, not $value") }
                else -> wrong(key, "must be a list of text, not $value")
            }
            json.keys.firstOrNull { it !in KEYS }?.let { wrong(it, "isn't a setting a world has: they're ${KEYS.joinToString()}") }
            val gameMode = text("gameMode")?.let { name ->
                GAME_MODES.entries.find { it.key.equals(name, ignoreCase = true) }?.value ?: wrong("gameMode", "can't be \"$name\": it's one of ${GAME_MODES.keys.joinToString()}")
            }
            val difficulty = text("difficulty")?.let { name ->
                Difficulty.entries.find { it.name.equals(name, ignoreCase = true) } ?: wrong("difficulty", "can't be \"$name\": it's one of ${Difficulty.entries.joinToString { it.title }}")
            }
            val maxPlayers = when (val value = json["maxPlayers"]) {
                null, JsonNull -> null
                else -> (value as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it > 0 } ?: wrong("maxPlayers", "must be a whole number above 0, not $value")
            }
            val seed = when (val value = json["seed"]) {
                null, JsonNull -> null
                is JsonPrimitive -> value.takeUnless { it.isString }?.longOrNull ?: value.content.takeIf { value.isString }?.let(::seedOf)
                    ?: wrong("seed", "must be a whole number, or text, not $value")
                else -> wrong("seed", "must be a whole number, or text, not $value")
            }
            val generator = text("generator")?.let { name ->
                WorldGenerator.named(name) ?: wrong("generator", "can't be \"$name\": it's one of ${WorldGenerator.entries.joinToString { it.title }}")
            }
            val preset = text("flatPreset")?.let { name ->
                FlatPreset.named(name) ?: wrong("flatPreset", "can't be \"$name\": the game's are ${FlatPreset.entries.joinToString { "\"${it.title}\"" }}")
            }
            val biome = text("biome")?.also { if (biomeId(it) == null) wrong("biome", "can't be \"$it\": there's no biome called that") }
            val switched = json["features"]?.takeUnless { it == JsonNull }?.let {
                val given = it as? JsonObject ?: wrong("features", "must be an object of the game's systems, each true or false, not $it")
                try {
                    settingsJson.decodeFromJsonElement(Features.serializer(), filledIn(given, settingsJson.encodeToJsonElement(Features.serializer(), features).jsonObject))
                } catch (e: SerializationException) {
                    wrong("features", "aren't what Kore can read: ${e.message}")
                } catch (e: IllegalArgumentException) {
                    wrong("features", "must each be true or false")
                }
            }
            val playersFrom = text("playersFrom")?.also { if (it.isBlank()) wrong("playersFrom", "must name a world, not be empty") }
            return WorldOptions(gameMode, difficulty, maxPlayers, seed, generator, preset, biome, texts("experiments"), texts("plugins"), switched, playersFrom)
        }
    }
}

/**
 * A world's own settings, as its config.json has them: its [gameMode],
 * [difficulty], the most players in it at once, [maxPlayers], or null for
 * as many as the server takes, and, only as it's made, its [seed], how its
 * terrain is made, [generator], of which [flatPreset], and the [biome] it's
 * in, or null for its preset's. The game's [experiments] it has on, by the
 * names level.dat gives them, the [plugins] that run in it, by their IDs,
 * or every plugin, for none, the game's systems Kore runs in it,
 * [features], and the world whose save its players are kept in,
 * [playersFrom], or null for its own: worlds that keep them in one save
 * share each player's inventory and all.
 */
data class WorldConfig(
    val gameMode: GameMode = GameMode.SURVIVAL,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val maxPlayers: Int? = null,
    val seed: Long? = null,
    val generator: WorldGenerator = WorldGenerator.FLAT,
    val flatPreset: FlatPreset = FlatPreset.CLASSIC_FLAT,
    val biome: String? = null,
    val experiments: List<String> = emptyList(),
    val plugins: List<String> = emptyList(),
    val features: Features = Features(),
    val playersFrom: String? = null,
) {
    /** Whether the plugin [id] runs in this world. */
    fun runsPlugin(id: String) = plugins.isEmpty() || id in plugins

    /** What a new world of these settings is made of, by [blocks]. */
    fun layers(blocks: BlockPalette): FlatLayers {
        val preset = when (generator) {
            WorldGenerator.VOID -> FlatPreset.THE_VOID
            WorldGenerator.FLAT -> flatPreset
            WorldGenerator.DEFAULT -> FlatPreset.CLASSIC_FLAT
        }
        val layers = preset.layers(blocks)
        return biome?.let(::biomeId)?.let { layers.copy(biome = it) } ?: layers
    }

    /** These settings with what [options] says instead. */
    fun with(options: WorldOptions) = WorldConfig(
        options.gameMode ?: gameMode, options.difficulty ?: difficulty, options.maxPlayers ?: maxPlayers, options.seed ?: seed,
        options.generator ?: generator, options.flatPreset ?: flatPreset, options.biome ?: biome, options.experiments ?: experiments,
        options.plugins ?: plugins, options.features ?: features, options.playersFrom ?: playersFrom,
    )

    /** These settings as config.json has them, in order, those left to the server left out. */
    fun toJson(): JsonObject = JsonObject(
        buildMap {
            put("gameMode", JsonPrimitive(gameMode.title))
            put("difficulty", JsonPrimitive(difficulty.title))
            maxPlayers?.let { put("maxPlayers", JsonPrimitive(it)) }
            // As text, as JavaScript's numbers can't hold every seed.
            seed?.let { put("seed", JsonPrimitive(it.toString())) }
            put("generator", JsonPrimitive(generator.title))
            put("flatPreset", JsonPrimitive(flatPreset.title))
            biome?.let { put("biome", JsonPrimitive(it)) }
            put("experiments", JsonArray(experiments.map(::JsonPrimitive)))
            put("plugins", JsonArray(plugins.map(::JsonPrimitive)))
            put("features", settingsJson.encodeToJsonElement(Features.serializer(), features))
            playersFrom?.let { put("playersFrom", JsonPrimitive(it)) }
        },
    )

    companion object {
        /** The settings a new world starts from: server.properties' game mode, difficulty, seed and level type, and [ServerConfig.flatWorldPreset] and [ServerConfig.features]. */
        fun defaultsOf(config: ServerConfig) = WorldConfig(
            gameMode = config.gameMode, difficulty = config.difficulty, seed = config.seed, generator = WorldGenerator.of(config.levelType),
            flatPreset = config.flatWorldPreset, features = config.features,
        )

        /**
         * What [json], from [file], says, each setting left out kept as
         * [base] has it, and the most players, biome and players' world cleared by null. A
         * setting Kore can't read, or one it doesn't know, is an error, so
         * that a mistake in the file isn't lost.
         */
        fun read(json: JsonObject, base: WorldConfig, file: Path): WorldConfig {
            val options = try {
                WorldOptions.parse(json, base.features)
            } catch (e: IllegalArgumentException) {
                throw IllegalStateException("$file: ${e.message}", e)
            }
            val read = base.with(options)
            return read.copy(
                maxPlayers = if (json["maxPlayers"] == JsonNull) null else read.maxPlayers,
                biome = if (json["biome"] == JsonNull) null else read.biome,
                playersFrom = if (json["playersFrom"] == JsonNull) null else read.playersFrom,
            )
        }
    }
}

/**
 * The world in [directory]'s own settings, from its config.json. Without
 * one, they start from [defaults], with what a plugin registering the
 * world asked of it, [registered], over them. A world made before, with no
 * config.json yet, keeps its own game mode, unless [forceGameMode], and
 * its seed. The file is written with every setting, so there's one to
 * edit: again, if it was missing some. A file with a mistake in it is an
 * error, and left as it is, so that the edit isn't lost.
 */
fun worldConfigIn(directory: Path, defaults: WorldConfig, registered: WorldOptions? = null, forceGameMode: Boolean = false): WorldConfig {
    val file = directory.resolve(WORLD_CONFIG)
    val levelDat = directory.resolve("level.dat").takeIf { it.exists() }?.let(LevelDat::read)
    val made = levelDat?.let { dat ->
        defaults.copy(gameMode = dat.gameMode?.takeUnless { forceGameMode || it == GameMode.DEFAULT } ?: defaults.gameMode, seed = dat.seed)
    } ?: defaults
    val base = registered?.let(made::with) ?: made
    if (!file.exists()) {
        Files.createDirectories(directory)
        file.writeText(written(base.toJson()))
        log.info("Made {} with the world's own settings", file)
        return base
    }
    val saved = parse(file)
    val config = WorldConfig.read(saved, base, file)
    val whole = config.toJson()
    val missing = whole.keys.filter { it !in saved }
    if (missing.isNotEmpty()) {
        file.writeText(written(filledIn(saved, whole)))
        log.info("Added {} to {}", missing.joinToString(), file)
    }
    return config
}

/** Writes [config] as the world in [directory]'s config.json, as it is now, like its seed once it's made. */
fun saveWorldConfig(directory: Path, config: WorldConfig) {
    Files.createDirectories(directory)
    directory.resolve(WORLD_CONFIG).writeText(written(config.toJson()))
}
