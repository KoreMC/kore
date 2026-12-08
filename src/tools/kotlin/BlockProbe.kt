package org.koremc.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtUtils
import org.koremc.registry.BlockState
import org.koremc.registry.readBlockPalette
import org.koremc.registry.readNbt
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import kotlin.system.exitProcess

private const val PREFIX = "[kore-probe] "
private const val WORLD = "probe"
private const val PACK = "kore_block_probe"
private const val PACK_ID = "6f3c1b52-9a4e-4c1d-8f0a-5b7e2d9c4a11"
private const val ALL_LIGHT = 15

/**
 * Learns what Mojang's dedicated server says of the blocks AllayMC's
 * `block_states.json` doesn't name yet, as those a release adds: the
 * colour each state shows on maps, the light it stops and gives off, and
 * what water does to it. It copies the server at `--server=`, as
 * `26.70/bedrock_server`, into `build/blockProbe`, with a world that turns
 * on the Beta APIs experiment and Kore's block probe pack, which places
 * each state and prints what the game says of it.
 *
 * The first state of every block AllayMC does name is probed alongside,
 * and what the probe makes of them compared with what AllayMC says, so it
 * shows how far to trust it. With `--write`, the new blocks' states go to
 * `data/probed_block_states.json`, unless the probe is unsure of any. Give
 * `--module=` the version of `@minecraft/server`'s beta the server has, as
 * npm lists it for the release: `2.13.0-beta` for 1.26.70.
 */
fun main(args: Array<String>) {
    val option = { name: String -> args.firstOrNull { it.startsWith("--$name=") }?.substringAfter('=') }
    val server = File(option("server") ?: "26.70/bedrock_server")
    val module = option("module") ?: "2.13.0-beta"
    if (!File(server, "bedrock_server.exe").isFile && !File(server, "bedrock_server").isFile) {
        System.err.println("No dedicated server in $server. Give --server= the folder Mojang's dedicated server is in.")
        exitProcess(1)
    }

    val palette = readBlockPalette(readNbt(Path("data/block_palette.nbt")))
    val known = Json.parseToJsonElement(File("data/block_states.json").readText()).jsonArray.map { it.jsonObject }
    val knownById = known.associateBy { it.getValue("blockStateHash").jsonPrimitive.long.toInt() }
    val knownNames = known.mapTo(HashSet()) { it.getValue("name").jsonPrimitive.content }
    val unknown = palette.states.filter { it.name !in knownNames }
    val controls = palette.states.filter { it.networkId in knownById }.distinctBy { it.name }
    println("Probing ${unknown.size} states of ${unknown.distinctBy { it.name }.size} blocks AllayMC doesn't name, and ${controls.size} it does to check them against")

    val work = File("build/blockProbe/server")
    prepare(server, work, unknown + controls, module)
    run(work, until = "Server started", seconds = 120)
    turnOnBetaApis(File(work, "worlds/$WORLD/level.dat"))
    val lines = run(work, until = "${PREFIX}done", seconds = 600)

    val results = lines.mapNotNull { line -> line.substringAfter(PREFIX, "").takeIf { it.startsWith("{") } }
        .map { Json.parseToJsonElement(it).jsonObject }.associateBy { it.getValue("i").jsonPrimitive.int }
    if (results.isEmpty()) {
        System.err.println("The probe printed nothing. The server's output is above.")
        exitProcess(1)
    }
    val checks = controls.mapIndexedNotNull { index, state -> results[unknown.size + index]?.let(::readProbe)?.let { Check(state, it, knownById.getValue(state.networkId)) } }
    println(compare(checks))

    val found = unknown.mapIndexed { index, state -> state to results[index]?.let(::readProbe)?.let { settle(state, it, checks) } }
    val unsure = found.filter { (_, settled) -> settled == null }
    unsure.forEach { (state, _) -> println("Unsure of ${state.name} ${state.properties.toSortedMap()}: ${results[unknown.indexOf(state)]}") }
    if ("--write" in args) {
        if (unsure.isNotEmpty()) {
            System.err.println("Not writing, as the probe is unsure of ${unsure.size} states")
            exitProcess(1)
        }
        val file = File("data/probed_block_states.json")
        file.writeText(writeProbed(found.map { (state, settled) -> state to settled!! }))
        println("Wrote ${found.size} states to $file")
    }
}

/** What the probe printed of a state, or null if it couldn't place it, or it didn't stay. */
internal class Probe(val mapColour: String, val lightEmission: Int, val skyThrough: Int, val liquid: String, val holdsWater: Boolean)

private fun readProbe(result: JsonObject): Probe? {
    if ("error" in result || !result.stayed("shutInStayed") || !result.stayed("openStayed")) return null
    return Probe(
        result.getValue("mapColor").jsonPrimitive.content, result.getValue("light").jsonPrimitive.int, result.getValue("skyThrough").jsonPrimitive.int,
        result.getValue("liquid").jsonPrimitive.content, result.getValue("holdsWater").jsonPrimitive.boolean,
    )
}

private fun JsonObject.stayed(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull == true

/** A block AllayMC names, what the probe made of its first state, and what AllayMC says of it. */
internal class Check(val state: BlockState, val probe: Probe, val known: JsonObject) {
    val lightDampening get() = known["lightDampening"]?.jsonPrimitive?.int
}

/** What Kore takes a state to be, as AllayMC's data has it. */
internal class Settled(val mapColour: String, val lightDampening: Int, val lightEmission: Int, val liquid: String, val holdsWater: Boolean)

/** The kind of block [name] is, by the last word of its name: "slab", or "ice" for brittle ice. */
private fun kind(name: String) = name.substringAfter(':').substringAfterLast('_')

/**
 * How much light a state stops, from how much sky light gets through it to
 * the hole below. None and all of it the probe reads as they are. Between
 * them, a block's shape counts too, and AllayMC says what the game does:
 * a slab lets less through than it stops, ice more. So the state takes what
 * AllayMC says of blocks of its kind the same light got through, if they
 * agree, and null if there are none, or they don't.
 */
internal fun lightDampening(state: BlockState, probe: Probe, checks: List<Check>): Int? {
    val stopped = ALL_LIGHT - probe.skyThrough
    if (stopped == 0 || stopped == ALL_LIGHT) return stopped
    val like = checks.filter { it.state.name != state.name && kind(it.state.name) == kind(state.name) && it.probe.skyThrough == probe.skyThrough }
    return like.mapNotNull { it.lightDampening }.distinct().singleOrNull()
}

/**
 * What Kore takes a probed state to be, or null if the probe can't say:
 * how much light it stops, as [lightDampening] works out, or what water
 * does to it, where the server says water passes it by, as it says of
 * flowers that water breaks, too.
 */
internal fun settle(state: BlockState, probe: Probe, checks: List<Check>): Settled? {
    val dampening = lightDampening(state, probe, checks) ?: return null
    if (probe.liquid != "BLOCKING" && probe.liquid != "BROKEN") return null
    return Settled(probe.mapColour, dampening, probe.lightEmission, probe.liquid, probe.holdsWater)
}

/** A copy of [server] in [work], with a fresh world taking Kore's block probe pack, set to probe [states]. */
private fun prepare(server: File, work: File, states: List<BlockState>, module: String) {
    if (!File(work, "bedrock_server.exe").isFile && !File(work, "bedrock_server").isFile) {
        println("Copying $server to $work")
        server.walkTopDown().onEnter { it.name != "worlds" }.forEach { from ->
            val to = File(work, from.relativeTo(server).path)
            if (from.isDirectory) to.mkdirs() else Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
    File(work, "worlds").deleteRecursively()
    val pack = File(work, "behavior_packs/$PACK").apply { deleteRecursively(); mkdirs() }
    File(pack, "manifest.json").writeText(resource("block_probe/manifest.json").replace("\$SERVER_VERSION", module))
    File(pack, "scripts").mkdirs()
    File(pack, "scripts/main.js").writeText(resource("block_probe/scripts/main.js"))
    File(pack, "scripts/states.js").writeText(statesScript(states))
    File(work, "worlds/$WORLD").mkdirs()
    File(work, "worlds/$WORLD/world_behavior_packs.json").writeText("""[{"pack_id":"$PACK_ID","version":[1,0,0]}]""")

    val properties = File(work, "server.properties")
    val settings = mapOf(
        "level-name" to WORLD, "server-port" to "19162", "server-portv6" to "19163", "enable-lan-visibility" to "false",
        "content-log-console-output-enabled" to "true", "online-mode" to "false", "allow-list" to "false",
    )
    properties.writeText(properties.readLines().joinToString("\n", postfix = "\n") { line ->
        settings.entries.firstOrNull { line.startsWith(it.key + "=") }?.let { "${it.key}=${it.value}" } ?: line
    })
}

private fun resource(path: String) = object {}.javaClass.classLoader.getResource(path)?.readText() ?: error("No $path among the tool's resources")

/** The states as the pack's `states.js` lists them: each its name and properties, bytes as the true or false the scripts take them as. */
internal fun statesScript(states: List<BlockState>): String {
    val list = buildJsonArray {
        for (state in states) add(buildJsonArray {
            add(JsonPrimitive(state.name))
            add(buildJsonObject {
                for ((key, value) in state.properties.toSortedMap()) when (value) {
                    is Byte -> put(key, value.toInt() != 0)
                    is Number -> put(key, value)
                    else -> put(key, value.toString())
                }
            })
        })
    }
    return "export const states = $list;\n"
}

/** Runs the server in [work] until it prints [until], or [seconds] pass, then stops it. What it printed, line by line. */
private fun run(work: File, until: String, seconds: Long): List<String> {
    val executable = listOf("bedrock_server.exe", "bedrock_server").map { File(work, it) }.first { it.isFile }
    val process = ProcessBuilder(executable.absolutePath).directory(work).redirectErrorStream(true).start()
    val lines = mutableListOf<String>()
    val input = process.outputWriter()
    val stop = { runCatching { input.write("stop\n"); input.flush() } }
    val timer = Thread { if (!process.waitFor(seconds, TimeUnit.SECONDS)) { println("No \"$until\" after $seconds seconds"); stop() } }.apply { isDaemon = true; start() }
    var stopped = false
    process.inputReader().forEachLine { line ->
        lines += line
        if ("$PREFIX{" !in line) println(line)
        if (!stopped && until in line) { stopped = true; stop() }
    }
    if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly()
    timer.interrupt()
    return lines
}

/** Turns on the Beta APIs experiment in the world's `level.dat`, which the probe's map colours need: an 8-byte header, then little-endian NBT. */
private fun turnOnBetaApis(levelDat: File) {
    val bytes = levelDat.readBytes()
    val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val level = NbtUtils.createReaderLE(ByteArrayInputStream(bytes, 8, bytes.size - 8)).readTag() as NbtMap
    val experiments = (level["experiments"] as? NbtMap ?: NbtMap.EMPTY).toBuilder()
        .putByte("gametest", 1).putByte("experiments_ever_used", 1).putByte("saved_with_toggled_experiments", 1).build()
    val body = ByteArrayOutputStream().also { NbtUtils.createWriterLE(it).writeTag(level.toBuilder().putCompound("experiments", experiments).build()) }.toByteArray()
    val out = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).putInt(header.getInt(0)).putInt(body.size).put(body)
    levelDat.writeBytes(out.array())
    File(levelDat.parentFile, "level.dat_old").delete()
}

/** How what the probe makes of each block AllayMC names compares with what AllayMC says, field by field. */
private fun compare(checks: List<Check>): String {
    class Field(val name: String, val ours: (Check) -> Any?, val theirs: (Check) -> Any?)
    val fields = listOf(
        Field("map colour", { it.probe.mapColour }, { it.known["mapColor"]?.jsonPrimitive?.content }),
        Field("light stopped", { lightDampening(it.state, it.probe, checks) }, { it.lightDampening }),
        Field("light given off", { it.probe.lightEmission }, { it.known["lightEmission"]?.jsonPrimitive?.int ?: 0 }),
        Field("water's reaction", { it.probe.liquid.takeIf { liquid -> liquid == "BLOCKING" || liquid == "BROKEN" } }, { it.known["liquidReactionOnTouch"]?.jsonPrimitive?.content }),
        Field("holds water", { it.probe.holdsWater }, { it.known["canContainLiquidSource"]?.jsonPrimitive?.boolean ?: false }),
    )
    val out = StringBuilder("\nAgainst AllayMC, for the first state of each of ${checks.size} blocks it names:\n")
    for (field in fields) {
        val sure = checks.filter { field.ours(it) != null }
        val wrong = sure.filter { field.ours(it) != field.theirs(it) }
        out.append("- ${field.name}: ${sure.size - wrong.size} of ${sure.size} agree, and ${checks.size - sure.size} the probe can't say\n")
        wrong.take(12).forEach { out.append("    ${it.state.name}: the probe says ${field.ours(it)}, AllayMC ${field.theirs(it)}\n") }
        if (wrong.size > 12) out.append("    and ${wrong.size - 12} more\n")
    }
    return out.toString()
}

/** The probed states as AllayMC's `block_states.json` has them, as far as Kore reads it, but tints and burning, which the server doesn't say, as nothing. */
internal fun writeProbed(found: List<Pair<BlockState, Settled>>): String = found.joinToString(",\n", "[\n", "\n]\n") { (state, settled) ->
    "  " + buildJsonObject {
        put("blockStateHash", state.networkId.toUInt().toLong())
        put("name", state.name)
        put("mapColor", settled.mapColour)
        put("tintMethod", "None")
        put("lightDampening", settled.lightDampening)
        put("lightEmission", settled.lightEmission)
        put("liquidReactionOnTouch", settled.liquid)
        put("canContainLiquidSource", settled.holdsWater)
    }
}
