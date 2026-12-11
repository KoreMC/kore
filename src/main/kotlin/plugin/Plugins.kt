package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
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

/** The module plugins import what administers the server from: who may join, so far. */
const val ADMIN_MODULE = "@kore-bds/admin"

/** The file in each plugin's folder that says what it is. */
const val PLUGIN_MANIFEST = "plugin.json"

/** What a plugin's ID can be: lowercase letters, digits, and `-`, `_` or `.` after the first. */
private val PLUGIN_ID = Regex("[a-z0-9][a-z0-9_.-]*")

/** What `/reload all` means, every plugin, so no plugin can have it as its ID. */
const val ALL_PLUGINS = "all"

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
            if (id == ALL_PLUGINS) throw PluginException("$PLUGIN_MANIFEST: \"$id\" can't be a plugin's id: /reload $ALL_PLUGINS means every plugin")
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
class Plugin(val manifest: PluginManifest, val folder: Path, engine: Engine, private val compiler: PluginCompiler, startTick: Long = 0) : AutoCloseable {
    private val context = engine.sandbox()
    private val modules = HashMap<Path, Value>()
    private val core: Value
    private val admin: Value
    private val joiner: Value
    private val fireStartup: Value
    private val commandRunner: Value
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
                "join" to ProxyExecutable { args -> joinCall(args[0].asString(), args[1].asLong(), args.getOrNull(2)) },
                // A plugin reloaded counts the ticks from where the server is, not from none.
                "startTick" to startTick,
            ),
        )
        val made = context.eval(Source.newBuilder("js", resource("core.js"), "kore-core.js").build()).execute(host)
        core = made.getMember("core")
        admin = made.getMember("admin")
        joiner = made.getMember("join")
        fireStartup = made.getMember("fireStartup")
        commandRunner = made.getMember("runCommand")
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

    /** The startup event, as the plugin's subscribers see it, registering worlds on [registry], and commands on [commands]. */
    fun startup(registry: WorldRegistry, commands: CommandRegistry = CommandRegistry()) {
        val proxy = ProxyObject.fromMap(
            mapOf(
                "registerWorld" to ProxyExecutable { args -> registerWorld(registry, args[0].asString(), args[1].asString()) },
                "registerCommand" to ProxyExecutable { args ->
                    registering { commands.registerCommand(manifest.id, org.koremc.settingsJson.parseToJsonElement(args[0].asString()) as JsonObject) }
                },
                "registerEnum" to ProxyExecutable { args ->
                    registering { commands.registerEnum(args[0].asString(), org.koremc.settingsJson.parseToJsonElement(args[1].asString())) }
                },
            ),
        )
        try {
            fireStartup.execute(proxy)
        } catch (e: PolyglotException) {
            log("error", "The startup event failed: ${shown(e)}")
        }
    }

    /** Registers a command or an enum, or says why not: the reason and message of the `CommandError` @kore-bds/core throws for it, on two lines. */
    private fun registering(register: () -> Unit): String? = try {
        register()
        null
    } catch (e: CommandError) {
        "${e.reason}\n${e.message}"
    }

    /**
     * Runs the plugin's command callback [callback], by its number, as whoever
     * ran the command, [origin], with [arguments], for the command [name].
     */
    fun runCommand(callback: Int, name: String, origin: String, arguments: String): CommandAnswer = try {
        val answer = org.koremc.settingsJson.parseToJsonElement(commandRunner.execute(callback, origin, arguments, name).asString()) as JsonObject
        CommandAnswer((answer["status"] as? JsonPrimitive)?.content != "Failure", (answer["message"] as? JsonPrimitive)?.content)
    } catch (e: PolyglotException) {
        log("error", "/$name failed: ${shown(e)}")
        CommandAnswer(false, e.message)
    }

    /** The players at the door the plugin heard of, by the number it knows each by, until they're decided. */
    private val gates = HashMap<Long, JoinGate>()
    private var nextGate = 1L

    /**
     * A player at the door, [gate]: the plugin's asyncPlayerJoin subscribers
     * hear of them, if it has any, and they wait on its answer. A plugin
     * that fails as it hears of them turns them away.
     */
    fun join(gate: JoinGate) {
        if (!gate.isOpen) return
        val token = nextGate++
        gates[token] = gate
        gate.whenClosed { gates.remove(token) }
        val payload = buildJsonObject {
            put("name", gate.name)
            put("persistentId", gate.persistentId)
            gate.xuid?.let { put("xuid", it) }
        }
        try {
            joiner.execute(token, payload.toString())
        } catch (e: PolyglotException) {
            log("error", "asyncPlayerJoin failed: ${shown(e)}")
            gate.refuse(null)
        }
    }

    /** What the plugin's asyncPlayerJoin events call: [action] on the player at the door it knows as [token], answering as [PluginOps] does. */
    private fun joinCall(action: String, token: Long, argument: Value?): String {
        val gate = gates[token]
        fun answer(value: JsonElement) = JsonObject(mapOf("ok" to value)).toString()
        fun waiting(): JoinGate = gate?.takeIf { it.isOpen } ?: throw DisconnectedAtDoor()
        return try {
            when (action) {
                "hear" -> gate?.heardBy(manifest.id).let { answer(JsonNull) }
                "valid" -> answer(JsonPrimitive(gate?.isOpen == true))
                "allow" -> waiting().allow().let { answer(JsonNull) }
                "disallow" -> waiting().refuse(argument?.takeIf { it.isString }?.asString()).let { answer(JsonNull) }
                "done" -> {
                    // A subscriber that threw, or whose promise was rejected, turns them away, as Script API does.
                    val failure = argument?.takeIf { it.isString }?.asString()
                    if (failure != null && gate?.isOpen == true) {
                        log("error", "An asyncPlayerJoin subscriber failed, so ${gate.name} was turned away: $failure")
                        gate.refuse(null)
                    } else if (failure != null) {
                        log("error", "An asyncPlayerJoin subscriber failed: $failure")
                    } else {
                        gate?.answered(manifest.id)
                    }
                    answer(JsonNull)
                }
                else -> error("There's no join action $action")
            }
        } catch (e: DisconnectedAtDoor) {
            JsonObject(mapOf("error" to JsonPrimitive("DisconnectedError"), "message" to JsonPrimitive("${gate?.name ?: "The player"} is no longer waiting to join"))).toString()
        }
    }

    private class DisconnectedAtDoor : RuntimeException()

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
        if (specifier == ADMIN_MODULE) return admin
        if (!specifier.startsWith("./") && !specifier.startsWith("../")) {
            thrower.execute("Cannot find module \"$specifier\": a plugin can import $CORE_MODULE and $ADMIN_MODULE, and its own files, by their paths from where they're imported")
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

    override fun close() {
        // Players at the door wait on it no more: a plugin reloaded or stopped can't strand them.
        gates.values.toList().forEach { it.answered(manifest.id) }
        context.close(true)
    }
}

/** What a script's failure shows: its message, and where in the plugin it was. */
private fun shown(e: PolyglotException): String {
    // Kore's own frames, like the one that throws for a module that isn't there, aren't the plugin's.
    val at = e.polyglotStackTrace.filter { it.isGuestFrame && it.sourceLocation != null && it.sourceLocation.source.name != "Unnamed" && it.sourceLocation.source.name != "kore-core.js" }
        .joinToString("") { frame -> "\n    at ${frame.rootName?.takeIf { it.isNotEmpty() && it != ":anonymous" }?.let { "$it " }.orEmpty()}${frame.sourceLocation.source.name}:${frame.sourceLocation.startLine}" }
    return (e.message ?: "an error") + at
}

/** A folder in the plugins folder with a plugin.json: what it says, or what's wrong with it. */
private class Found(val folder: Path, val manifest: PluginManifest?, val problem: String?)

/**
 * The plugins in [directory], each a folder with a plugin.json, run on one
 * engine, made when the first plugin starts. A plugin that can't be read,
 * or fails as it starts, is left out, saying why, and the rest go on.
 * `/reload` reloads them from [directory] as it is then.
 */
class Plugins private constructor(
    private val directory: Path?,
    private var engine: Engine?,
    private var compiler: PluginCompiler?,
    loaded: List<Plugin>,
) : AutoCloseable, ServerEvents, PluginControl {
    private val running = loaded.toMutableList()

    /** The plugins running. */
    val all: List<Plugin> get() = running

    /** Whether a script engine's started, which it only does for a plugin. */
    internal val engineStarted get() = engine != null

    override val manifests: List<PluginManifest> get() = running.map { it.manifest }

    /** The world open, once it is, which plugins reach, those reloaded too. */
    private var server: PluginServer? = null

    /** Which plugins the world played runs, by their IDs, and its name. */
    private var runs: (String) -> Boolean = { true }
    private var world = ""

    /** The ticks so far, which a plugin reloaded counts on from. */
    private var ticks = 0L

    /** The commands plugins registered as the server started, which players' clients have until it restarts. */
    override var commands: List<PluginCommand> = emptyList()
        private set

    /** The commands as the plugins running now register them, by name: those a reload changed only say so. */
    private val live = LinkedHashMap<String, PluginCommand>()

    /** How deep in plugins' code the server is: a plugin can't reload plugins, its own context among them, while it runs. */
    private var depth = 0

    private inline fun <T> inPlugins(block: () -> T): T {
        depth++
        try {
            return block()
        } finally {
            depth--
        }
    }

    /** Lets every plugin reach [server], the world now open. */
    fun attach(server: PluginServer) {
        this.server = server
        running.forEach { it.attach(server) }
    }

    override fun playerJoining(gate: JoinGate) {
        inPlugins { running.toList().forEach { it.join(gate) } }
    }

    override fun tick() {
        ticks++
        inPlugins { running.toList().forEach(Plugin::tick) }
    }

    override fun playerSpawned(player: PluginPlayer, initial: Boolean) =
        after("playerSpawn", JsonObject(mapOf("player" to playerRef(player), "initialSpawn" to JsonPrimitive(initial))))

    override fun playerLoaded(player: PluginPlayer) = after("playerLoad", JsonObject(mapOf("player" to playerRef(player))))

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
        return inPlugins { !running.toList().fold(false) { cancelled, plugin -> plugin.fire(name, before = true, text, cancelled) } }
    }

    private fun after(name: String, payload: JsonObject) {
        val text = payload.toString()
        inPlugins { running.toList().forEach { it.fire(name, before = false, text) } }
    }

    private fun idAndName(entityId: Long, name: String) = JsonObject(mapOf("playerId" to JsonPrimitive(entityId.toString()), "playerName" to JsonPrimitive(name)))

    private fun chat(player: PluginPlayer, message: String) = JsonObject(mapOf("sender" to playerRef(player), "message" to JsonPrimitive(message)))

    /** Subscribes every plugin to [system]'s startup event, so each one's own subscribers see it, and keeps the commands they register. */
    fun subscribeTo(system: KoreSystem) {
        system.beforeEvents.startup.subscribe { event ->
            inPlugins { running.forEach { it.startup(event.worldRegistry, event.commandRegistry) } }
            commands = event.commandRegistry.registered
            live.clear()
            commands.forEach { live[it.name] = it }
        }
    }

    override fun runCommand(command: PluginCommand, path: List<String>, origin: JsonObject, arguments: JsonArray): CommandAnswer {
        val plugin = running.find { it.manifest.id == command.plugin } ?: return CommandAnswer(false, "/${command.name}'s plugin, ${command.plugin}, isn't running")
        val now = live[command.name]?.takeIf { it.plugin == command.plugin }
            ?: return CommandAnswer(false, "/${command.name} was taken out of ${plugin.manifest.name} as it reloaded: restart the server to see it go")
        if (!now.sameAs(command)) return CommandAnswer(false, "/${command.name} changed as ${plugin.manifest.name} reloaded: restart the server to use it")
        val callback = now.root.at(path)?.callback ?: return CommandAnswer(false, "/${command.name} has nothing to run there")
        return inPlugins { plugin.runCommand(callback, command.name, origin.toString(), arguments.toString()) }
    }

    /**
     * Fires the startup event at [plugin], a copy started by a reload, so it
     * registers its commands again, for the copy's callbacks to run them:
     * those it changed only change once the server restarts, which it says.
     * Worlds are set until then, so those it registers are let be.
     */
    private fun restart(plugin: Plugin): List<CommandChange> {
        val others = live.values.filter { it.plugin != plugin.manifest.id }
        val registry = CommandRegistry(taken = others.map { it.name }.toSet(), known = others.flatMap { it.enums.entries }.associate { it.key to it.value })
        val worlds = WorldRegistry(ignoring = true)
        try {
            inPlugins { plugin.startup(worlds, registry) }
        } finally {
            worlds.close()
            registry.close()
        }
        live.entries.removeIf { it.value.plugin == plugin.manifest.id }
        registry.registered.forEach { live[it.name] = it }
        return changes(commands.filter { it.plugin == plugin.manifest.id }, registry.registered)
    }

    /** Stops the plugins [runs] says don't run, by their IDs, as the world played names those that do. A reload keeps to them too. */
    fun keepOnly(runs: (String) -> Boolean, world: String) {
        this.runs = runs
        this.world = world
        val stopped = running.filter { !runs(it.manifest.id) }
        stopped.forEach { plugin ->
            plugin.close()
            log.info("Stopped {}: the world \"{}\" doesn't run it", plugin.manifest.name, world)
        }
        running -= stopped.toSet()
        // Their commands aren't the world's either.
        commands = commands.filter { command -> stopped.none { it.manifest.id == command.plugin } }
        live.entries.removeIf { entry -> stopped.any { it.manifest.id == entry.value.plugin } }
    }

    /** Starts the plugin [manifest] describes, from [folder], reaching the world if it's open. */
    private fun start(manifest: PluginManifest, folder: Path): Plugin {
        val engine = engine ?: newEngine().also { engine = it }
        val compiler = compiler ?: PluginCompiler(engine).also { compiler = it }
        val plugin = Plugin(manifest, folder, engine, compiler, ticks)
        server?.let(plugin::attach)
        try {
            inPlugins { plugin.start() }
        } catch (e: PluginException) {
            plugin.close()
            throw e
        }
        return plugin
    }

    override fun reload(id: String?): List<Reload> {
        val directory = directory ?: throw PluginException("Kore has no plugins folder to reload plugins from")
        if (depth > 0) throw PluginException("Plugins can't reload plugins: a server operator, or the console, can")
        val wanted = id?.takeIf { it != ALL_PLUGINS }
        val found = scan(directory)
        val byFolder = running.associateBy { it.folder }
        fun wants(plugin: Plugin?, manifest: PluginManifest?) = wanted == null || plugin?.manifest?.id == wanted || manifest?.id == wanted
        if (wanted != null && found.none { wants(byFolder[it.folder], it.manifest) } && running.none { it.manifest.id == wanted }) {
            throw PluginException("There's no plugin called \"$wanted\" in ${directory.fileName}")
        }
        if (wanted != null && found.any { it.manifest?.id == wanted } && !runs(wanted)) {
            throw PluginException("The world \"$world\" doesn't run $wanted: its config.json names the plugins it runs")
        }

        val outcomes = mutableListOf<Reload>()
        val next = mutableListOf<Plugin>()
        for (each in found) {
            val old = byFolder[each.folder]
            val manifest = each.manifest
            if (!wants(old, manifest)) {
                old?.let(next::add)
                continue
            }
            when {
                manifest == null -> {
                    old?.let(next::add)
                    val (shownId, shownName) = old?.manifest?.let { it.id to it.name } ?: (each.folder.name to each.folder.name)
                    outcomes += Reload(shownId, shownName, old?.manifest?.version.orEmpty(), Reload.Outcome.FAILED, each.problem.orEmpty())
                }
                // One the world doesn't run, that was running, stops as the rest are seen to.
                !runs(manifest.id) -> Unit
                else -> try {
                    val plugin = start(manifest, each.folder)
                    next += plugin
                    // The old copy's commands go with it, unless the new one has them.
                    if (old != null && old.manifest.id != manifest.id) live.entries.removeIf { it.value.plugin == old.manifest.id }
                    val changed = restart(plugin)
                    outcomes += Reload(manifest.id, manifest.name, manifest.version, if (old != null) Reload.Outcome.RELOADED else Reload.Outcome.LOADED, changes = changed)
                } catch (e: PluginException) {
                    old?.let(next::add)
                    outcomes += Reload(manifest.id, manifest.name, manifest.version, Reload.Outcome.FAILED, e.message.orEmpty())
                }
            }
        }
        // Those whose folders have gone, or whose world doesn't run them now, stop; any other not reloaded carries on.
        for (plugin in running) {
            val replaced = plugin !in next && next.any { it.folder == plugin.folder }
            when {
                plugin in next -> Unit
                replaced -> plugin.close()
                wants(plugin, null) -> {
                    plugin.close()
                    live.entries.removeIf { it.value.plugin == plugin.manifest.id }
                    val why = if (found.any { it.folder == plugin.folder }) "the world \"$world\" doesn't run it" else "its folder is gone"
                    outcomes += Reload(plugin.manifest.id, plugin.manifest.name, plugin.manifest.version, Reload.Outcome.STOPPED, why)
                }
                else -> next += plugin
            }
        }
        running.clear()
        running += next
        for (outcome in outcomes) {
            when (outcome.outcome) {
                Reload.Outcome.RELOADED -> log.debug("Reloaded {} {}", outcome.name, outcome.version)
                Reload.Outcome.LOADED -> log.debug("Loaded {} {}", outcome.name, outcome.version)
                Reload.Outcome.STOPPED -> log.debug("Stopped {}: {}", outcome.name, outcome.why)
                Reload.Outcome.FAILED -> log.debug("Couldn't reload {}: {}", outcome.name, outcome.why)
            }
        }
        return outcomes
    }

    override fun close() {
        running.forEach(Plugin::close)
        running.clear()
        compiler?.close()
        engine?.close()
    }

    companion object {
        /** No plugins, and nothing to reload them from, for a test without any. */
        val NONE get() = Plugins(null, null, null, emptyList())

        // Kore runs on a plain JDK, where scripts are interpreted: fast enough for plugins, and not worth a warning each start.
        private fun newEngine() = Engine.newBuilder("js").option("engine.WarnInterpreterOnly", "false").build()

        /** The folders in [directory] with a plugin.json, in order, each with what it says, or what's wrong: two can't share an ID. */
        private fun scan(directory: Path): List<Found> {
            if (!directory.exists()) Files.createDirectories(directory)
            val read = directory.listDirectoryEntries().filter { it.isDirectory() }.sortedBy { it.name }.mapNotNull { folder ->
                val file = folder.resolve(PLUGIN_MANIFEST)
                val absolute = folder.toAbsolutePath().normalize()
                when {
                    !file.exists() -> {
                        log.warn("Skipped {}: it has no {}", folder, PLUGIN_MANIFEST)
                        null
                    }
                    else -> try {
                        Found(absolute, PluginManifest.read(file), null)
                    } catch (e: PluginException) {
                        Found(absolute, null, e.message)
                    }
                }
            }
            val shared = read.mapNotNull { it.manifest?.id }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            return read.map { found ->
                val id = found.manifest?.id
                if (id in shared) Found(found.folder, null, "${read.filter { it.manifest?.id == id }.joinToString { it.folder.name }} all have the id \"$id\"") else found
            }
        }

        /**
         * Loads and starts the plugins in [directory], making it if it isn't
         * there. With none, no engine starts, so a server without plugins
         * pays nothing for them, until a reload finds some.
         */
        fun load(directory: Path): Plugins {
            val plugins = Plugins(directory, null, null, emptyList())
            for (found in scan(directory)) {
                val manifest = found.manifest
                if (manifest == null) {
                    log.error("Skipped {}: {}", found.folder, found.problem)
                    continue
                }
                try {
                    plugins.running += plugins.start(manifest, found.folder)
                    log.info("Loaded {} {}{}", manifest.name, manifest.version, manifest.authors.takeIf { it.isNotEmpty() }?.joinToString(prefix = " by ").orEmpty())
                } catch (e: PluginException) {
                    log.error(e.message)
                }
            }
            return plugins
        }
    }
}
