package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.putJsonObject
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
import org.koremc.protocol.GameMode
import org.koremc.title
import org.koremc.world.BlockPos
import org.koremc.world.Dimension
import org.koremc.world.INFINITE_EFFECT
import org.koremc.world.Vec3
import org.koremc.world.WeatherChange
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

/** The module plugins import the game's identifiers from: its biomes, blocks, items and the rest. */
const val VANILLA_DATA_MODULE = "@kore-bds/vanilla-data"

/** The module plugins import forms from, as Script API's `@minecraft/server-ui`. */
const val UI_MODULE = "@kore-bds/ui"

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
    private val ui: Value
    private val answerForm: Value

    /** Whether it's been reloaded or stopped, so what was waiting on it goes nowhere. */
    @Volatile private var closed = false

    /** The game's identifiers, made only for a plugin that imports them, as they're many. */
    private val vanillaData: Value by lazy { context.eval(Source.newBuilder("js", resource("vanilla-data.js"), "kore-vanilla-data.js").build()) }
    private val joiner: Value
    private val fireStartup: Value
    private val commandRunner: Value
    private val dispatch: Value
    private val amender: Value
    private val ticker: Value

    /** The running server, once its world is open, which the plugin's calls reach. */
    private var server: PluginServer? = null
    private val ops = PluginOps(manifest.id, { server }, ::formAnswered, ::virtualListener)

    /** The world this copy of the plugin runs in, each world running its own; none before the worlds are set, as the server starts. */
    var world: String? = null

    /** The commands this copy registered, whose callbacks are its own. */
    var commands: List<PluginCommand> = emptyList()

    /** What its log lines go by: its name, and the world, for a copy in any but the one players join. */
    var label = manifest.name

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
                // Whose dynamic properties on an item are this plugin's.
                "plugin" to manifest.id,
            ),
        )
        val made = context.eval(Source.newBuilder("js", resource("core.js"), "kore-core.js").build()).execute(host)
        core = made.getMember("core")
        admin = made.getMember("admin")
        ui = made.getMember("ui")
        answerForm = made.getMember("answerForm")
        joiner = made.getMember("join")
        fireStartup = made.getMember("fireStartup")
        commandRunner = made.getMember("runCommand")
        dispatch = made.getMember("dispatch")
        amender = made.getMember("amend")
        ticker = made.getMember("tick")
        context.getBindings("js").putMember("console", made.getMember("console"))
    }

    private val logger = LoggerFactory.getLogger("org.koremc.plugin.${manifest.id}")

    /** Logs what the plugin logged at [level], by its name. */
    private fun log(level: String, text: String) = when (level) {
        "error" -> logger.error("[{}] {}", label, text)
        "warn" -> logger.warn("[{}] {}", label, text)
        "debug" -> logger.debug("[{}] {}", label, text)
        else -> logger.info("[{}] {}", label, text)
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

    /**
     * Fires the before event [name] at the plugin's subscribers, with what
     * it's about, [payload], whose fields [checks] names they can change,
     * and cancel. Returns those fields as the subscribers left them, each
     * that isn't what its check takes as it was, [was], which it says.
     */
    fun amend(name: String, payload: String, checks: Map<String, (JsonElement) -> Boolean>, was: JsonObject): JsonObject = try {
        val left = org.koremc.settingsJson.parseToJsonElement(amender.execute(name, payload, JsonArray(checks.keys.map(::JsonPrimitive)).toString()).asString()) as? JsonObject ?: was
        JsonObject(
            was.mapValues { (field, before) ->
                val now = left[field] ?: before
                when {
                    field == "cancel" -> if ((now as? JsonPrimitive)?.booleanOrNull == true) JsonPrimitive(true) else JsonPrimitive(false)
                    checks.getValue(field)(now) -> now
                    else -> before.also { log("warn", "A $name subscriber set $field to $now, which it can't be: it's left $before") }
                }
            },
        )
    } catch (e: PolyglotException) {
        log("error", "The $name event failed: ${shown(e)}")
        was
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
     * [CORE_MODULE], [ADMIN_MODULE], [UI_MODULE], [VANILLA_DATA_MODULE], or a file of the plugin's own, by a path relative to the
     * module, with or without its extension, or a folder's index. A module
     * runs once, the first time it's asked for. Nothing outside the plugin's
     * folder can be.
     */
    private fun require(from: Path, specifier: String): Value {
        if (specifier == CORE_MODULE) return core
        if (specifier == ADMIN_MODULE) return admin
        if (specifier == VANILLA_DATA_MODULE) return vanillaData
        if (specifier == UI_MODULE) return ui
        if (!specifier.startsWith("./") && !specifier.startsWith("../")) {
            thrower.execute("Cannot find module \"$specifier\": a plugin can import $CORE_MODULE, $ADMIN_MODULE, $UI_MODULE and $VANILLA_DATA_MODULE, and its own files, by their paths from where they're imported")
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
        closed = true
        // Players at the door wait on it no more: a plugin reloaded or stopped can't strand them.
        gates.values.toList().forEach { it.answered(manifest.id) }
        // Nor do they look into its virtual containers, which go with it.
        ops.discardVirtuals()
        context.close(true)
    }

    /**
     * What the plugin hears of the virtual container it made as [id]: its
     * world's virtualContainerItemChange events, before and after, and
     * virtualContainerClose, which only the plugin that made it hears.
     */
    private fun virtualListener(id: Int) = object : VirtualContainerListener {
        private val container = JsonObject(mapOf("\$virtualContainer" to JsonPrimitive(id)))

        private fun change(player: PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?) = JsonObject(
            mapOf("player" to playerRef(player), "container" to container, "slot" to JsonPrimitive(slot)) +
                listOfNotNull(before?.let { "beforeItemStack" to itemRef(it) }, after?.let { "itemStack" to itemRef(it) }),
        ).toString()

        override fun changing(player: PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?) =
            closed || !fire("virtualContainerItemChange", before = true, change(player, slot, before, after))

        override fun changed(player: PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?) {
            if (!closed) fire("virtualContainerItemChange", before = false, change(player, slot, before, after))
        }

        override fun closed(player: PluginPlayer, items: List<PluginItem?>, reason: String) {
            if (closed) return
            val payload = JsonObject(
                mapOf(
                    "player" to playerRef(player), "container" to container,
                    "items" to JsonArray(items.map { it?.let(::itemRef) ?: JsonNull }), "reason" to JsonPrimitive(reason),
                ),
            )
            fire("virtualContainerClose", before = false, payload.toString())
        }
    }

    /** What became of the form the plugin showed as [token], which settles the promise its `show` gave. */
    private fun formAnswered(token: Int, answer: FormAnswer) {
        if (closed) return
        val settled = when (answer) {
            is FormAnswer.Answered -> JsonObject(mapOf("answer" to JsonPrimitive(answer.json)))
            is FormAnswer.Cancelled -> JsonObject(mapOf("cancelled" to JsonPrimitive(if (answer.busy) "UserBusy" else "UserClosed")))
            is FormAnswer.Rejected -> JsonObject(mapOf("rejected" to JsonPrimitive(answer.reason)))
        }
        try {
            answerForm.execute(token, settled.toString())
        } catch (e: PolyglotException) {
            log("error", "A form's answer failed: ${shown(e)}")
        } catch (e: IllegalStateException) {
            // Closed as the answer came: no one's waiting on it.
        }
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

    override val manifests: List<PluginManifest> get() = running.map { it.manifest }.distinctBy { it.id }

    /** What plugins reach of each world, by its name, once the worlds are open, which those reloaded reach too. */
    private var serverOf: ((String) -> PluginServer)? = null

    /**
     * The worlds the server plays, the one players join first, each with
     * which plugins it runs, by their IDs. None till they're set, as the
     * server starts, when every plugin runs once, hearing everything.
     */
    private var worlds: Map<String, (String) -> Boolean>? = null

    /** The world players join, where they're at the door. */
    private val firstWorld get() = worlds?.keys?.first()

    /** Whether some world runs the plugin [id]. */
    private fun runsAnywhere(id: String) = worlds?.values?.any { it(id) } ?: true

    /** The worlds that run the plugin [id], in order, or none but the one copy, before the worlds are set. */
    private fun worldsRunning(id: String): List<String?> = worlds?.filterValues { it(id) }?.keys?.toList() ?: listOf(null)

    /** The copies of plugins in the world [name]: every plugin, before the worlds are set. */
    private fun inWorld(name: String?) = running.filter { it.world == null || it.world == name }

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

    /** Lets every plugin reach [server], the world now open, as a test with one world has it. */
    fun attach(server: PluginServer) = attach { server }

    /** Lets each copy of a plugin reach its own world, as [serverOf] has it by the world's name, now the worlds are open. */
    fun attach(serverOf: (String) -> PluginServer) {
        this.serverOf = serverOf
        running.forEach { it.attach(serverOf(it.world.orEmpty())) }
    }

    /** Players at the door are heard of by the plugins of the world they'll join. */
    override fun playerJoining(gate: JoinGate) {
        inPlugins { inWorld(firstWorld).forEach { it.join(gate) } }
    }

    override fun tick() {
        ticks++
        inPlugins { running.toList().forEach(Plugin::tick) }
    }

    // What a player does is heard of by the plugins of the world they're in.
    override fun playerSpawned(player: PluginPlayer, initial: Boolean) =
        after(player.worldName, "playerSpawn", JsonObject(mapOf("player" to playerRef(player), "initialSpawn" to JsonPrimitive(initial))))

    override fun playerLoaded(player: PluginPlayer) = after(player.worldName, "playerLoad", JsonObject(mapOf("player" to playerRef(player))))

    override fun playerLeaving(player: PluginPlayer) {
        before(player.worldName, "playerLeave", JsonObject(mapOf("player" to playerRef(player))))
    }

    override fun playerLeft(entityId: Long, name: String, world: String) = after(world, "playerLeave", idAndName(entityId, name))

    override fun chatting(player: PluginPlayer, message: String) = before(player.worldName, "chatSend", chat(player, message))

    override fun chatted(player: PluginPlayer, message: String) = after(player.worldName, "chatSend", chat(player, message))

    override fun breaking(player: PluginPlayer, pos: BlockPos, block: String) =
        before(player.worldName, "playerBreakBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos, player.dimension))))

    override fun broke(player: PluginPlayer, pos: BlockPos, block: String) =
        after(player.worldName, "playerBreakBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos, player.dimension), "brokenBlockPermutation" to permutationRef(block))))

    override fun placing(player: PluginPlayer, pos: BlockPos, block: String, replaced: String) =
        before(player.worldName, "playerPlaceBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos, player.dimension), "permutationToPlace" to permutationRef(block))))

    override fun placed(player: PluginPlayer, pos: BlockPos, block: String) =
        after(player.worldName, "playerPlaceBlock", JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos, player.dimension))))

    override fun changingGameMode(player: PluginPlayer, from: GameMode, to: GameMode) = before(player.worldName, "playerGameModeChange", gameModes(player, from, to))

    override fun changedGameMode(player: PluginPlayer, from: GameMode, to: GameMode) = after(player.worldName, "playerGameModeChange", gameModes(player, from, to))

    override fun interactingWithBlock(player: PluginPlayer, pos: BlockPos, click: BlockClick, item: PluginItem?) =
        before(player.worldName, "playerInteractWithBlock", JsonObject(blockClick(player, pos, click) + listOfNotNull(item?.let { "itemStack" to itemRef(it) })))

    override fun interactedWithBlock(player: PluginPlayer, pos: BlockPos, click: BlockClick, before: PluginItem?, item: PluginItem?) = after(
        player.worldName, "playerInteractWithBlock",
        JsonObject(blockClick(player, pos, click) + listOfNotNull(before?.let { "beforeItemStack" to itemRef(it) }, item?.let { "itemStack" to itemRef(it) })),
    )

    override fun usingItem(player: PluginPlayer, item: PluginItem) = before(player.worldName, "itemUse", JsonObject(mapOf("source" to playerRef(player), "itemStack" to itemRef(item))))

    override fun usedItem(player: PluginPlayer, item: PluginItem) = after(player.worldName, "itemUse", JsonObject(mapOf("source" to playerRef(player), "itemStack" to itemRef(item))))

    override fun selectedSlot(player: PluginPlayer, from: Int, to: Int, item: PluginItem?) = after(
        player.worldName, "playerHotbarSelectedSlotChange",
        JsonObject(
            mapOf("player" to playerRef(player), "previousSlotSelected" to JsonPrimitive(from), "newSlotSelected" to JsonPrimitive(to)) +
                listOfNotNull(item?.let { "itemStack" to itemRef(it) }),
        ),
    )

    override fun hurt(player: PluginPlayer, damage: Float, cause: String, by: PluginPlayer?) = after(
        player.worldName, "entityHurt",
        JsonObject(mapOf("hurtEntity" to playerRef(player), "damage" to JsonPrimitive(damage), "damageSource" to damageSource(cause, by))),
    )

    override fun died(player: PluginPlayer, cause: String, by: PluginPlayer?) =
        after(player.worldName, "entityDie", JsonObject(mapOf("deadEntity" to playerRef(player), "damageSource" to damageSource(cause, by))))

    override fun pushedButton(player: PluginPlayer, pos: BlockPos) =
        after(player.worldName, "buttonPush", JsonObject(mapOf("source" to playerRef(player), "block" to blockRef(pos, player.dimension), "dimension" to dimensionRef(player.dimension))))

    override fun pulledLever(player: PluginPlayer, pos: BlockPos, powered: Boolean) = after(
        player.worldName, "leverAction",
        JsonObject(mapOf("player" to playerRef(player), "block" to blockRef(pos, player.dimension), "dimension" to dimensionRef(player.dimension), "isPowered" to JsonPrimitive(powered))),
    )

    override fun weatherChanged(world: String, from: String, to: String) =
        after(world, "weatherChange", JsonObject(mapOf("dimension" to dimensionRef(Dimension.OVERWORLD), "previousWeather" to JsonPrimitive(from), "newWeather" to JsonPrimitive(to))))

    override fun changingWeather(world: String, change: WeatherChange) {
        val left = amended(
            world, "weatherChange",
            JsonObject(
                mapOf(
                    "dimension" to dimensionRef(Dimension.OVERWORLD),
                    "previousWeather" to JsonPrimitive(weatherType(change.wasRaining, change.wasThundering)),
                    "newWeather" to JsonPrimitive(weatherType(change.raining, change.thundering)),
                    "duration" to JsonPrimitive(change.ticks),
                ),
            ),
            mapOf("newWeather" to { it.text in WEATHER_TYPES }, "duration" to { it.wholeNumber?.let { ticks -> ticks in 1..Int.MAX_VALUE } == true }),
        ) ?: return run { change.cancelled = true }
        val weather = left.getValue("newWeather").text
        change.raining = weather != "Clear"
        change.thundering = weather == "Thunder"
        change.ticks = left.getValue("duration").wholeNumber!!.toInt()
    }

    override fun hurting(player: PluginPlayer, damage: Float, cause: String, by: PluginPlayer?) = amended(
        player.worldName, "entityHurt",
        JsonObject(mapOf("hurtEntity" to playerRef(player), "damage" to JsonPrimitive(damage), "damageSource" to damageSource(cause, by))),
        mapOf("damage" to ::amount),
    )?.getValue("damage")?.let { (it as JsonPrimitive).float }

    override fun healing(player: PluginPlayer, amount: Float, cause: String) = amended(
        player.worldName, "entityHeal",
        JsonObject(mapOf("healedEntity" to playerRef(player), "healing" to JsonPrimitive(amount), "healSource" to healSource(cause))),
        mapOf("healing" to ::amount),
    )?.getValue("healing")?.let { (it as JsonPrimitive).float }

    override fun healed(player: PluginPlayer, amount: Float, cause: String) =
        after(player.worldName, "entityHeal", JsonObject(mapOf("healedEntity" to playerRef(player), "healing" to JsonPrimitive(amount), "healSource" to healSource(cause))))

    override fun healthChanged(player: PluginPlayer, from: Float, to: Float) =
        after(player.worldName, "entityHealthChanged", JsonObject(mapOf("entity" to playerRef(player), "oldValue" to JsonPrimitive(from), "newValue" to JsonPrimitive(to))))

    override fun addingEffect(player: PluginPlayer, effect: String, amplifier: Int, ticks: Int) = amended(
        player.worldName, "effectAdd",
        JsonObject(mapOf("entity" to playerRef(player), "effectType" to JsonPrimitive(effect), "duration" to JsonPrimitive(ticks))),
        mapOf("duration" to { it.wholeNumber?.let { ticks -> ticks == INFINITE_EFFECT.toLong() || ticks in 1..Int.MAX_VALUE } == true }),
    )?.getValue("duration")?.wholeNumber?.toInt()

    override fun addedEffect(player: PluginPlayer, effect: String, amplifier: Int, ticks: Int) = after(
        player.worldName, "effectAdd",
        JsonObject(
            mapOf(
                "entity" to playerRef(player),
                "effect" to buildJsonObject { putJsonObject("\$effect") { put("typeId", effect); put("amplifier", amplifier); put("duration", ticks) } },
            ),
        ),
    )

    override fun pickedUp(player: PluginPlayer, items: List<PluginItem>) =
        after(player.worldName, "entityItemPickup", JsonObject(mapOf("entity" to playerRef(player), "items" to JsonArray(items.map(::itemRef)))))

    override fun violating(player: PluginPlayer, check: String, detail: String, kicks: Boolean) = before(
        player.worldName, "playerViolation",
        JsonObject(mapOf("player" to playerRef(player), "check" to JsonPrimitive(check), "detail" to JsonPrimitive(detail), "kicks" to JsonPrimitive(kicks))),
    )

    override fun sneaking(player: PluginPlayer, started: Boolean) =
        after(player.worldName, if (started) "entityStartSneaking" else "entityStopSneaking", JsonObject(mapOf("entity" to playerRef(player))))

    override fun playerJoined(entityId: Long, name: String, world: String) = after(world, "playerJoin", idAndName(entityId, name))

    override fun startedBreaking(player: PluginPlayer, pos: BlockPos, block: String, face: String, item: PluginItem?) = after(
        player.worldName, "playerStartBreakingBlock",
        JsonObject(
            mapOf("player" to playerRef(player), "block" to blockRef(pos, player.dimension), "blockPermutation" to permutationRef(block), "face" to JsonPrimitive(face)) +
                listOfNotNull(item?.let { "heldItemStack" to itemRef(it) }),
        ),
    )

    override fun changingDimension(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String) =
        before(player.worldName, "playerDimensionChange", trip(player, from, fromFeet, to, toFeet, how))

    override fun changedDimension(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String) =
        after(player.worldName, "playerDimensionChange", trip(player, from, fromFeet, to, toFeet, how))

    private fun trip(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String) = JsonObject(
        mapOf(
            "player" to playerRef(player),
            "fromDimension" to dimensionRef(from), "fromLocation" to vectorOf(fromFeet),
            "toDimension" to dimensionRef(to), "toLocation" to vectorOf(toFeet),
            "source" to JsonPrimitive(how),
        ),
    )

    /**
     * Fires the before event [name] at each plugin of the world [world] in
     * turn, which can change the fields of [payload] that [checks] names,
     * each to what its check takes, and cancel it: each sees what those
     * before did. Returns the fields as they're left, or null if it's cancelled.
     */
    private fun amended(world: String, name: String, payload: JsonObject, checks: Map<String, (JsonElement) -> Boolean>): JsonObject? {
        var fields = JsonObject(checks.keys.associateWith { payload.getValue(it) } + ("cancel" to JsonPrimitive(false)))
        inPlugins {
            for (plugin in inWorld(world)) fields = plugin.amend(name, JsonObject(payload + fields).toString(), checks, fields)
        }
        return fields.takeUnless { (it.getValue("cancel") as JsonPrimitive).boolean }
    }

    /** Fires the before event [name] at each plugin of the world [world] in turn, each seeing whether those before cancelled it. Returns whether it goes ahead. */
    private fun before(world: String, name: String, payload: JsonObject): Boolean {
        val text = payload.toString()
        return inPlugins { !inWorld(world).fold(false) { cancelled, plugin -> plugin.fire(name, before = true, text, cancelled) } }
    }

    private fun after(world: String, name: String, payload: JsonObject) {
        val text = payload.toString()
        inPlugins { inWorld(world).forEach { it.fire(name, before = false, text) } }
    }

    private fun idAndName(entityId: Long, name: String) = JsonObject(mapOf("playerId" to JsonPrimitive(entityId.toString()), "playerName" to JsonPrimitive(name)))

    private fun healSource(cause: String) = JsonObject(mapOf("cause" to JsonPrimitive(cause)))

    private fun gameModes(player: PluginPlayer, from: GameMode, to: GameMode) =
        JsonObject(mapOf("player" to playerRef(player), "fromGameMode" to JsonPrimitive(from.title), "toGameMode" to JsonPrimitive(to.title)))

    private fun blockClick(player: PluginPlayer, pos: BlockPos, click: BlockClick) = mapOf(
        "player" to playerRef(player),
        "block" to blockRef(pos, player.dimension),
        "blockFace" to JsonPrimitive(click.face),
        "faceLocation" to vectorOf(click.faceLocation),
        "isFirstEvent" to JsonPrimitive(click.first),
    )

    private fun damageSource(cause: String, by: PluginPlayer?) =
        JsonObject(mapOf("cause" to JsonPrimitive(cause)) + listOfNotNull(by?.let { "damagingEntity" to playerRef(it) }))

    private fun chat(player: PluginPlayer, message: String) = JsonObject(mapOf("sender" to playerRef(player), "message" to JsonPrimitive(message)))

    /** Subscribes every plugin to [system]'s startup event, so each one's own subscribers see it, and keeps the commands they register. */
    fun subscribeTo(system: KoreSystem) {
        system.beforeEvents.startup.subscribe { event ->
            inPlugins { running.forEach { it.startup(event.worldRegistry, event.commandRegistry) } }
            commands = event.commandRegistry.registered
            live.clear()
            commands.forEach { live[it.name] = it }
            running.forEach { plugin -> plugin.commands = commands.filter { it.plugin == plugin.manifest.id } }
        }
    }

    override fun runCommand(command: PluginCommand, path: List<String>, origin: JsonObject, arguments: JsonArray, world: String): CommandAnswer {
        // The copy in the world the command runs in runs it.
        val plugin = inWorld(world).find { it.manifest.id == command.plugin } ?: return CommandAnswer(
            false,
            if (running.any { it.manifest.id == command.plugin }) "/${command.name}'s plugin, ${command.plugin}, doesn't run in $world" else "/${command.name}'s plugin, ${command.plugin}, isn't running",
        )
        val now = plugin.commands.find { it.name == command.name }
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
        plugin.commands = registry.registered
        return changes(commands.filter { it.plugin == plugin.manifest.id }, registry.registered)
    }

    /**
     * Runs the plugins in [worlds], the worlds the server plays, the one
     * players join first, each with which plugins it runs, by their IDs:
     * each world runs a copy of its own of each, as Basalt's worlds run
     * engines of their own. The world players join keeps the copies the
     * server started with, of those it runs; every other world starts its
     * own, which hear the startup event again, its worlds let be, for their
     * commands' callbacks. A plugin no world runs stops, and its commands go.
     */
    fun runIn(worlds: Map<String, (String) -> Boolean>) {
        require(worlds.isNotEmpty()) { "Plugins run in a world at least" }
        this.worlds = worlds
        val first = worlds.keys.first()
        val started = running.toList()
        running.clear()
        for (plugin in started) {
            if (worlds.getValue(first)(plugin.manifest.id)) {
                plugin.world = first
                running += plugin
                continue
            }
            plugin.close()
            if (!runsAnywhere(plugin.manifest.id)) log.info("Stopped {}: no world runs it", plugin.manifest.name)
        }
        for ((world, runsHere) in worlds.entries.drop(1)) {
            for (plugin in started.filter { runsHere(it.manifest.id) }) {
                try {
                    val copy = start(plugin.manifest, plugin.folder, world)
                    copy.commands = registeredBy(copy)
                    running += copy
                } catch (e: PluginException) {
                    log.error("{}, in {}", e.message, world)
                }
            }
        }
        // Their commands aren't any world's either.
        commands = commands.filter { runsAnywhere(it.plugin) }
        live.entries.removeIf { !runsAnywhere(it.value.plugin) }
    }

    /** The startup event, fired at [copy], a plugin started for another world, which registers the commands it runs, its worlds let be. */
    private fun registeredBy(copy: Plugin): List<PluginCommand> {
        val registry = CommandRegistry()
        val worlds = WorldRegistry(ignoring = true)
        try {
            inPlugins { copy.startup(worlds, registry) }
        } finally {
            worlds.close()
            registry.close()
        }
        return registry.registered
    }

    /** Starts the plugin [manifest] describes, from [folder], in [world], reaching it if it's open. */
    private fun start(manifest: PluginManifest, folder: Path, world: String? = null): Plugin {
        val engine = engine ?: newEngine().also { engine = it }
        val compiler = compiler ?: PluginCompiler(engine).also { compiler = it }
        val plugin = Plugin(manifest, folder, engine, compiler, ticks)
        plugin.world = world
        if (world != null && world != firstWorld) plugin.label = "${manifest.name} in $world"
        serverOf?.let { plugin.attach(it(world.orEmpty())) }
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
        if (wanted != null && found.any { it.manifest?.id == wanted } && !runsAnywhere(wanted)) {
            throw PluginException("No world runs $wanted: a world's config.json names the plugins it runs")
        }

        val outcomes = mutableListOf<Reload>()
        val next = mutableListOf<Plugin>()
        for (each in found) {
            // Every world's copy of it, the first standing for them all.
            val olds = running.filter { it.folder == each.folder }
            val old = olds.firstOrNull()
            val manifest = each.manifest
            if (!wants(old, manifest)) {
                next += olds
                continue
            }
            when {
                manifest == null -> {
                    next += olds
                    val (shownId, shownName) = old?.manifest?.let { it.id to it.name } ?: (each.folder.name to each.folder.name)
                    outcomes += Reload(shownId, shownName, old?.manifest?.version.orEmpty(), Reload.Outcome.FAILED, each.problem.orEmpty())
                }
                // One no world runs, that was running, stops as the rest are seen to.
                !runsAnywhere(manifest.id) -> Unit
                else -> try {
                    // A copy for each world that runs it, all or none.
                    val copies = mutableListOf<Plugin>()
                    try {
                        for (world in worldsRunning(manifest.id)) copies += start(manifest, each.folder, world)
                    } catch (e: PluginException) {
                        copies.forEach(Plugin::close)
                        throw e
                    }
                    next += copies
                    // The old copies' commands go with them, unless the new ones have them.
                    if (old != null && old.manifest.id != manifest.id) live.entries.removeIf { it.value.plugin == old.manifest.id }
                    val changed = copies.map(::restart).first()
                    outcomes += Reload(manifest.id, manifest.name, manifest.version, if (old != null) Reload.Outcome.RELOADED else Reload.Outcome.LOADED, changes = changed)
                } catch (e: PluginException) {
                    next += olds
                    outcomes += Reload(manifest.id, manifest.name, manifest.version, Reload.Outcome.FAILED, e.message.orEmpty())
                }
            }
        }
        // Those whose folders have gone, or that no world runs now, stop, said once for all their copies; any other not reloaded carries on.
        val stopped = HashSet<Path>()
        for (plugin in running) {
            val replaced = plugin !in next && next.any { it.folder == plugin.folder }
            when {
                plugin in next -> Unit
                replaced -> plugin.close()
                wants(plugin, null) -> {
                    plugin.close()
                    live.entries.removeIf { it.value.plugin == plugin.manifest.id }
                    val why = if (found.any { it.folder == plugin.folder }) "no world runs it" else "its folder is gone"
                    if (stopped.add(plugin.folder)) outcomes += Reload(plugin.manifest.id, plugin.manifest.name, plugin.manifest.version, Reload.Outcome.STOPPED, why)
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
                    if (manifest.authors.isEmpty()) log.info("Loaded {} {}", manifest.name, manifest.version)
                    else log.info("Loaded {} {} by {}", manifest.name, manifest.version, manifest.authors.joinToString())
                } catch (e: PluginException) {
                    log.error(e.message)
                }
            }
            return plugins
        }
    }
}
