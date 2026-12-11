package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Engine
import org.graalvm.polyglot.EnvironmentAccess
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.PolyglotAccess
import org.graalvm.polyglot.PolyglotException
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.IOAccess
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.graalvm.polyglot.proxy.ProxyObject
import org.koremc.WorldOptions
import org.koremc.parse
import org.koremc.world.BlockPos
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

private val log = LoggerFactory.getLogger("org.koremc.plugin.Plugins")

/** The module plugins import Kore's API from. */
const val CORE_MODULE = "@kore-bds/core"

/** The file in each plugin's folder that says what it is. */
const val PLUGIN_MANIFEST = "plugin.json"

/** What a plugin's ID can be: lowercase letters, digits, and `-`, `_` or `.` after the first. */
private val PLUGIN_ID = Regex("[a-z0-9][a-z0-9_.-]*")

/** What can follow a module's name, tried in turn, for a module named without its extension, or by `.js` for a `.ts` file. */
private val EXTENSIONS = listOf(".ts", ".mts", ".cts", ".js", ".mjs", ".cjs", ".json")

/** A plugin that couldn't be read or run, saying why. */
class PluginException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * A plugin's plugin.json: its [id], which worlds name it by, its [name] and
 * [description], its [version], the file it starts from, [main], relative
 * to its folder, and its [authors].
 */
data class PluginManifest(val id: String, val name: String, val description: String, val version: String, val main: String, val authors: List<String>) {
    companion object {
        /** The manifest in [file]. */
        fun read(file: Path): PluginManifest {
            val json = try {
                parse(file)
            } catch (e: IllegalStateException) {
                throw PluginException(e.message ?: "$file isn't JSON Kore can read", e)
            }
            fun text(key: String): String? = (json[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            val id = text("id") ?: throw PluginException("$PLUGIN_MANIFEST has no id")
            if (!PLUGIN_ID.matches(id)) throw PluginException("$PLUGIN_MANIFEST: \"$id\" can't be a plugin's id: it's lowercase letters, digits, and -, _ or . after the first")
            val main = text("main") ?: throw PluginException("$PLUGIN_MANIFEST has no main, the file the plugin starts from")
            val version = when (val value = json["version"]) {
                is JsonArray -> value.map { (it as? JsonPrimitive)?.intOrNull ?: throw PluginException("$PLUGIN_MANIFEST: version must be numbers, like [1, 0, 0]") }.joinToString(".")
                is JsonPrimitive -> value.content
                else -> "0.0.0"
            }
            val authors = (json["authors"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            return PluginManifest(id, text("name") ?: id, text("description").orEmpty(), version, main, authors)
        }
    }
}

/**
 * The context everything plugins run in is made in: shut off from the
 * server, but for what Kore hands it, as Script API's are. No Java classes,
 * files, threads, processes, environment or native code: Kore reads a
 * plugin's files for it.
 */
private fun Engine.sandbox(): Context = Context.newBuilder("js")
    .engine(this)
    .allowHostAccess(HostAccess.NONE)
    .allowHostClassLookup { false }
    .allowIO(IOAccess.NONE)
    .allowCreateThread(false)
    .allowCreateProcess(false)
    .allowNativeAccess(false)
    .allowEnvironmentAccess(EnvironmentAccess.NONE)
    .allowPolyglotAccess(PolyglotAccess.NONE)
    .option("js.console", "false")
    .option("js.print", "false")
    .option("js.load", "false")
    .build()
    // GraalJS's own globals, which reach nothing here, but aren't the game's either.
    .also { it.eval("js", "delete globalThis.Polyglot; delete globalThis.Graal; delete globalThis.Java;") }

/** A script of Kore's own, from its jar. */
private fun resource(name: String): String =
    Plugins::class.java.getResourceAsStream("/plugins/$name")?.use { it.readBytes().decodeToString() } ?: error("Kore's jar has no plugins/$name")

/**
 * Turns plugins' TypeScript and modern JavaScript into what Kore runs:
 * types stripped, and imports and exports made CommonJS, by Sucrase, in a
 * context of its own on [engine].
 */
class PluginCompiler(engine: Engine) : AutoCloseable {
    private val context = engine.sandbox()
    private val transform: Value

    init {
        context.eval(Source.newBuilder("js", resource("sucrase.js"), "sucrase.js").build())
        transform = context.getBindings("js").getMember("sucraseTransform")
    }

    /** [code], from [file], called [name] in what goes wrong, as Kore runs it, TypeScript's types stripped if it's TypeScript. */
    fun compile(code: String, file: Path, name: String = file.toString()): String = try {
        transform.execute(code, name, file.extension in TYPESCRIPT).asString()
    } catch (e: PolyglotException) {
        // Sucrase names the file itself, as "Error transforming file: ...".
        throw PluginException("$name: ${e.message?.replace(Regex("Error transforming [^:]*: "), "")}", e)
    }

    override fun close() = context.close()

    private companion object {
        val TYPESCRIPT = setOf("ts", "mts", "cts")
    }
}

/**
 * A plugin, by its [manifest], from its [folder], running in a context of
 * its own on [engine]: its modules, the server's own [CORE_MODULE] among
 * them, and what it subscribed to.
 */
class Plugin(val manifest: PluginManifest, val folder: Path, engine: Engine, private val compiler: PluginCompiler) : AutoCloseable {
    private val context = engine.sandbox()
    private val modules = HashMap<Path, Value>()
    private val core: Value
    private val fireStartup: Value
    private val dispatch: Value
    private val ticker: Value

    /** The running server, once its world is open, which the plugin's calls reach. */
    private var server: PluginServer? = null
    private val ops = PluginOps { server }

    /** Throws [message] as a JavaScript error, so the plugin can catch it, from code the plugin called. */
    private val thrower = context.eval("js", "(message) => { throw new Error(message); }")

    init {
        val host = ProxyObject.fromMap(
            mapOf(
                "log" to ProxyExecutable { args -> log(args[0].asString(), args[1].asString()); null },
                "call" to ProxyExecutable { args -> ops.call(args.firstOrNull()?.takeIf { it.isString }?.asString().orEmpty(), args.drop(1)) },
            ),
        )
        val made = context.eval(Source.newBuilder("js", resource("core.js"), "kore-core.js").build()).execute(host)
        core = made.getMember("core")
        fireStartup = made.getMember("fireStartup")
        dispatch = made.getMember("dispatch")
        ticker = made.getMember("tick")
        context.getBindings("js").putMember("console", made.getMember("console"))
    }

    private val logger = LoggerFactory.getLogger("org.koremc.plugin.${manifest.id}")

    /** Logs what the plugin logged at [level], by its name. */
    private fun log(level: String, text: String) = when (level) {
        "error" -> logger.error("[{}] {}", manifest.name, text)
        "warn" -> logger.warn("[{}] {}", manifest.name, text)
        "debug" -> logger.debug("[{}] {}", manifest.name, text)
        else -> logger.info("[{}] {}", manifest.name, text)
    }

    /** Runs the plugin's main file, which subscribes to what it wants. */
    fun start() {
        try {
            require(folder, "./${manifest.main.removePrefix("./")}")
        } catch (e: PolyglotException) {
            throw PluginException("${manifest.name} failed as it started: ${shown(e)}", e)
        }
    }

    /** The startup event, as the plugin's subscribers see it, registering worlds on [registry]. */
    fun startup(registry: WorldRegistry) {
        val proxy = ProxyObject.fromMap(
            mapOf(
                "registerWorld" to ProxyExecutable { args -> registerWorld(registry, args[0].asString(), args[1].asString()) },
            ),
        )
        try {
            fireStartup.execute(proxy)
        } catch (e: PolyglotException) {
            log("error", "The startup event failed: ${shown(e)}")
        }
    }

    /** Lets the plugin reach [server], the world now open. */
    fun attach(server: PluginServer) {
        this.server = server
    }

    /**
     * Fires the event [name], one of `world.beforeEvents` if [before], or
     * else of `world.afterEvents`, with what it's about in [payload], at the
     * plugin's subscribers. A before event comes [cancelled] if an earlier
     * plugin cancelled it, and returns whether it's cancelled now.
     */
    fun fire(name: String, before: Boolean, payload: String, cancelled: Boolean = false): Boolean = try {
        dispatch.execute(name, before, payload, cancelled).asBoolean()
    } catch (e: PolyglotException) {
        log("error", "The $name event failed: ${shown(e)}")
        cancelled
    }

    /** Ticks the plugin's timers, running those due. */
    fun tick() {
        try {
            ticker.execute()
        } catch (e: PolyglotException) {
            log("error", "A tick failed: ${shown(e)}")
        }
    }

    /** Registers the world [name] with the options in [json], or says why not: an error's name and message, on two lines. */
    private fun registerWorld(registry: WorldRegistry, name: String, json: String): String? = try {
        val options = WorldOptions.parse(org.koremc.settingsJson.parseToJsonElement(json) as? JsonObject ?: JsonObject(emptyMap()))
        registry.registerWorld(name, options)
        null
    } catch (e: WorldAlreadyRegisteredError) {
        "WorldAlreadyRegisteredError\n${e.message}"
    } catch (e: WorldInvalidRegistryError) {
        "WorldInvalidRegistryError\n${e.message}"
    } catch (e: WorldNameError) {
        "WorldNameError\n${e.message}"
    } catch (e: IllegalArgumentException) {
        "WorldOptionsError\n${e.message}"
    }

    /**
     * The exports of the module [specifier] names, from a module in [from]:
     * [CORE_MODULE], or a file of the plugin's own, by a path relative to the
     * module, with or without its extension, or a folder's index. A module
     * runs once, the first time it's asked for. Nothing outside the plugin's
     * folder can be.
     */
    private fun require(from: Path, specifier: String): Value {
        if (specifier == CORE_MODULE) return core
        if (!specifier.startsWith("./") && !specifier.startsWith("../")) {
            thrower.execute("Cannot find module \"$specifier\": a plugin can import $CORE_MODULE, and its own files, by their paths from where they're imported")
        }
        val file = resolve(from.resolve(specifier).normalize())
            ?: thrower.execute("Cannot find module \"$specifier\" from ${folder.relativize(from).toString().ifEmpty { "the plugin's folder" }}").let { error("unreachable") }
        if (!file.startsWith(folder)) thrower.execute("Cannot import \"$specifier\": it's outside the plugin's folder")
        modules[file]?.let { return it.getMember("exports") }
        val module = context.eval("js", "({ exports: {} })")
        modules[file] = module
        if (file.extension == "json") {
            module.putMember("exports", context.getBindings("js").getMember("JSON").invokeMember("parse", file.readText()))
            return module.getMember("exports")
        }
        // Named by where they are in the plugin's folder, as what goes wrong in them shows them.
        val name = folder.relativize(file).toString().replace('\\', '/')
        val code = try {
            compiler.compile(file.readText(), file, name)
        } catch (e: PluginException) {
            modules.remove(file)
            thrower.execute(e.message)
            error("unreachable")
        }
        // The wrapper takes no line of its own, so errors name the lines of the plugin's own file.
        val wrapped = context.eval(Source.newBuilder("js", "(function (exports, require, module, __filename, __dirname) {$code\n})", name).build())
        val required = ProxyExecutable { args -> require(file.parent, args.firstOrNull()?.takeIf { it.isString }?.asString() ?: thrower.execute("require takes a module's name").let { "" }) }
        wrapped.execute(module.getMember("exports"), required, module, name, name.substringBeforeLast('/', ""))
        return module.getMember("exports")
    }

    /** The file [path] names: as it is, with an extension, by `.ts` for `.js`, or a folder's index. */
    private fun resolve(path: Path): Path? {
        if (path.isRegularFile()) return path
        val name = path.name
        if (name.endsWith(".js")) path.resolveSibling(name.removeSuffix(".js") + ".ts").takeIf { it.isRegularFile() }?.let { return it }
        EXTENSIONS.map { path.resolveSibling(name + it) }.firstOrNull { it.isRegularFile() }?.let { return it }
        if (path.isDirectory()) EXTENSIONS.map { path.resolve("index$it") }.firstOrNull { it.isRegularFile() }?.let { return it }
        return null
    }

    override fun close() = context.close(true)
}

/** What a script's failure shows: its message, and where in the plugin it was. */
private fun shown(e: PolyglotException): String {
    // Kore's own frames, like the one that throws for a module that isn't there, aren't the plugin's.
    val at = e.polyglotStackTrace.filter { it.isGuestFrame && it.sourceLocation != null && it.sourceLocation.source.name != "Unnamed" && it.sourceLocation.source.name != "kore-core.js" }
        .joinToString("") { frame -> "\n    at ${frame.rootName?.takeIf { it.isNotEmpty() && it != ":anonymous" }?.let { "$it " }.orEmpty()}${frame.sourceLocation.source.name}:${frame.sourceLocation.startLine}" }
    return (e.message ?: "an error") + at
}

/**
 * The plugins in [directory], each a folder with a plugin.json, run on one
 * engine, as the server starts. A plugin that can't be read, or fails as it
 * starts, is left out, saying why, and the rest go on.
 */
class Plugins private constructor(private val engine: Engine?, private val compiler: PluginCompiler?, loaded: List<Plugin>) : AutoCloseable, ServerEvents {
    private val running = loaded.toMutableList()

    /** The plugins running. */
    val all: List<Plugin> get() = running

    /** Lets every plugin reach [server], the world now open. */
    fun attach(server: PluginServer) = running.forEach { it.attach(server) }

    override fun tick() = running.forEach(Plugin::tick)

    override fun playerJoined(player: PluginPlayer) = after("playerJoin", idAndName(player.entityId, player.name))

    override fun playerSpawned(player: PluginPlayer, initial: Boolean) =
        after("playerSpawn", JsonObject(mapOf("player" to playerRef(player), "initialSpawn" to JsonPrimitive(initial))))

    override fun playerLeaving(player: PluginPlayer) {
        before("playerLeave", JsonObject(mapOf("player" to playerRef(player))))
    }

    override fun playerLeft(entityId: Long, name: String) = after("playerLeave", idAndName(entityId, name))

    override fun chatting(player: PluginPlayer, message: String) = before("chatSend", chat(player, message))

    override fun chatted(player: PluginPlayer, message: String) = after("chatSend", chat(player, message))

    override fun breaking(player: PluginPlayer, pos: BlockPos, block: String) =
        before("playerBreakBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos))))

    override fun broke(player: PluginPlayer, pos: BlockPos, block: String) =
        after("playerBreakBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos), "brokenBlockPermutation" to permutationRef(block))))

    override fun placing(player: PluginPlayer, pos: BlockPos, block: String, replaced: String) =
        before("playerPlaceBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos), "permutationToPlace" to permutationRef(block))))

    override fun placed(player: PluginPlayer, pos: BlockPos, block: String) =
        after("playerPlaceBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos))))

    /** Fires the before event [name] at each plugin in turn, each seeing whether those before cancelled it. Returns whether it goes ahead. */
    private fun before(name: String, payload: JsonObject): Boolean {
        val text = payload.toString()
        return !running.toList().fold(false) { cancelled, plugin -> plugin.fire(name, before = true, text, cancelled) }
    }

    private fun after(name: String, payload: JsonObject) {
        val text = payload.toString()
        running.toList().forEach { it.fire(name, before = false, text) }
    }

    private fun idAndName(entityId: Long, name: String) = JsonObject(mapOf("playerId" to JsonPrimitive(entityId.toString()), "playerName" to JsonPrimitive(name)))

    private fun chat(player: PluginPlayer, message: String) = JsonObject(mapOf("sender" to playerRef(player), "message" to JsonPrimitive(message)))

    /** Subscribes every plugin to [system]'s startup event, so each one's own subscribers see it. */
    fun subscribeTo(system: KoreSystem) {
        system.beforeEvents.startup.subscribe { event -> running.forEach { it.startup(event.worldRegistry) } }
    }

    /** Stops the plugins [runs] says don't run, by their IDs, as the world played names those that do. */
    fun keepOnly(runs: (String) -> Boolean, world: String) {
        val stopped = running.filter { !runs(it.manifest.id) }
        stopped.forEach { plugin ->
            plugin.close()
            log.info("Stopped {}: the world \"{}\" doesn't run it", plugin.manifest.name, world)
        }
        running -= stopped.toSet()
    }

    override fun close() {
        running.forEach(Plugin::close)
        running.clear()
        compiler?.close()
        engine?.close()
    }

    companion object {
        /** No plugins, for a server without any. */
        val NONE = Plugins(null, null, emptyList())

        /**
         * Loads and starts the plugins in [directory], making it if it isn't
         * there. With none, no engine starts, so a server without plugins
         * pays nothing for them.
         */
        fun load(directory: Path): Plugins {
            if (!directory.exists()) Files.createDirectories(directory)
            val folders = directory.listDirectoryEntries().filter { it.isDirectory() }.sortedBy { it.name }
            val manifests = folders.mapNotNull { folder ->
                val file = folder.resolve(PLUGIN_MANIFEST)
                if (!file.exists()) {
                    log.warn("Skipped {}: it has no {}", folder, PLUGIN_MANIFEST)
                    return@mapNotNull null
                }
                try {
                    PluginManifest.read(file) to folder.toAbsolutePath().normalize()
                } catch (e: PluginException) {
                    log.error("Skipped {}: {}", folder, e.message)
                    null
                }
            }
            val unique = manifests.groupBy { it.first.id }.mapNotNull { (id, same) ->
                if (same.size > 1) log.error("Skipped {}: they all have the id \"{}\"", same.joinToString { it.second.toString() }, id)
                same.singleOrNull()
            }
            if (unique.isEmpty()) return NONE
            // Kore runs on a plain JDK, where scripts are interpreted: fast enough for plugins, and not worth a warning each start.
            val engine = Engine.newBuilder("js").option("engine.WarnInterpreterOnly", "false").build()
            val compiler = PluginCompiler(engine)
            val started = unique.mapNotNull { (manifest, folder) ->
                val plugin = Plugin(manifest, folder, engine, compiler)
                try {
                    plugin.start()
                    log.info("Loaded {} {}{}", manifest.name, manifest.version, manifest.authors.takeIf { it.isNotEmpty() }?.joinToString(prefix = " by ").orEmpty())
                    plugin
                } catch (e: PluginException) {
                    log.error(e.message)
                    plugin.close()
                    null
                }
            }
            return Plugins(engine, compiler, started)
        }
    }
}
