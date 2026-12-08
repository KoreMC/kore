package org.koremc.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.cloudburstmc.nbt.NbtUtils
import org.koremc.registry.BlockState
import org.koremc.registry.readBlockPalette
import org.koremc.registry.readNbt
import java.io.File
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Builds the block palette, every block state the client knows, from
 * Mojang's own block list in `bedrock-samples` at a tag, as
 * `v1.26.70.2`, and says how it differs from `data/block_palette.nbt`, or
 * the palette `--palette=` names. With `--write`, it replaces that file.
 *
 * Mojang's list names each block and its properties, and each property's
 * values; every combination of them is a state. Kore names states by hash,
 * so only the set of states and each block's default, its first, matter.
 * What the list doesn't say is in `block_palette_overrides.json`.
 */
private const val MOJANG_BLOCKS = "metadata/vanilladata_modules/mojang-blocks.json"

fun main(args: Array<String>) {
    val tag = args.firstOrNull { !it.startsWith("--") }
    val samples = args.firstOrNull { it.startsWith("--samples=") }?.substringAfter('=')
    if (tag == null && samples == null) {
        System.err.println("Give a tag of https://github.com/Mojang/bedrock-samples/tags, as --args=\"v1.26.70.2\", or --samples= a downloaded copy's folder, and --write to replace data/block_palette.nbt")
        exitProcess(1)
    }
    val file = Path.of(args.firstOrNull { it.startsWith("--palette=") }?.substringAfter('=') ?: "data/block_palette.nbt")
    val current = readBlockPalette(readNbt(file)).states
    // Every state carries the version of the block format that wrote it, which Mojang's list doesn't give, and which seldom changes.
    val version = current.groupingBy { it.version }.eachCount().maxBy { it.value }.key
    val overrides = object {}.javaClass.getResource("/block_palette_overrides.json")!!.readText()
    val (built, warnings) = buildPalette(
        if (samples != null) File(samples, MOJANG_BLOCKS).readText() else bedrockSample(tag!!, MOJANG_BLOCKS), overrides, version,
    )

    println(comparePalettes(current, built, "$file", "Mojang's list at ${tag ?: samples}"))
    warnings.forEach { println("Warning: $it") }
    if ("--write" in args) {
        writePalette(built, file.toFile())
        println("Wrote ${built.size} states to $file")
    }
}

/** The palette [mojangBlocks] and [overrides] make, each state of format [version], and anything in [overrides] that no longer fits Mojang's list. */
internal fun buildPalette(mojangBlocks: String, overrides: String, version: Int): Pair<List<BlockState>, List<String>> {
    val mojang = Json.parseToJsonElement(mojangBlocks).jsonObject
    val extra = Json.parseToJsonElement(overrides).jsonObject
    val warnings = mutableListOf<String>()

    // Each property's type, and every value any block gives it.
    val properties = mojang.getValue("block_properties").jsonArray.associate { property ->
        val type = property.jsonObject.getValue("type").jsonPrimitive.content
        property.jsonObject.getValue("name").jsonPrimitive.content to (type to property.jsonObject.getValue("values").jsonArray.map { it.jsonObject.getValue("value") })
    }
    fun value(property: String, value: JsonElement): Any = when (properties[property]?.first) {
        "bool" -> (if (value.jsonPrimitive.boolean) 1 else 0).toByte()
        "int" -> value.jsonPrimitive.int
        "string" -> value.jsonPrimitive.content
        // A property only blocks Mojang leaves out have: its type is as its values are written.
        else -> value.jsonPrimitive.let { if (it.isString) it.content else it.int }
    }

    val narrowed = extra["values"]?.jsonObject.orEmpty()
    val blocks = mojang.getValue("data_items").jsonArray.map { block ->
        val name = block.jsonObject.getValue("name").jsonPrimitive.content
        name to block.jsonObject.getValue("properties").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }.sorted().associateWith { property ->
            val all = properties[property]?.second ?: error("$name has the property $property, which Mojang's list doesn't give")
            val only = narrowed[name]?.jsonObject?.get(property)?.jsonArray ?: return@associateWith all.map { value(property, it) }
            if (!only.all { it in all }) warnings += "The overrides give $name's $property values Mojang's list doesn't: $only"
            only.map { value(property, it) }
        }
    }
    val listed = blocks.map { it.first }.toSet()
    narrowed.forEach { (name, only) ->
        if (name !in listed) warnings += "The overrides narrow $name, which Mojang's list doesn't have"
        else only.jsonObject.keys.filter { property -> blocks.first { it.first == name }.second[property] == null }
            .forEach { warnings += "The overrides narrow $name's $it, a property it no longer has" }
    }
    val hidden = extra["blocks"]?.jsonObject.orEmpty().map { (name, given) ->
        if (name in listed) warnings += "The overrides give $name, which Mojang's list now has: take it out of the overrides"
        name to given.jsonObject.entries.sortedBy { it.key }.associate { (property, values) -> property to values.jsonArray.map { value(property, it) } }
    }.filter { it.first !in listed }

    val states = (blocks + hidden).flatMap { (name, values) -> combinations(values).map { BlockState(name, NbtMap.fromMap(it), version) } }
    return states to warnings
}

/** Every combination of [values], keeping the properties' order, the last changing fastest, so the first is each property's first value: the block's default. */
private fun combinations(values: Map<String, List<Any>>): List<Map<String, Any>> =
    values.entries.fold(listOf(linkedMapOf<String, Any>())) { partial, (property, options) ->
        partial.flatMap { done -> options.map { value -> LinkedHashMap(done).apply { put(property, value) } } }
    }

/** How [built] differs from [current]: states one has and the other doesn't, by block, and defaults that moved. */
internal fun comparePalettes(current: List<BlockState>, built: List<BlockState>, currentName: String, builtName: String): String {
    val have = current.associateBy { it.networkId }
    val made = built.associateBy { it.networkId }
    val out = StringBuilder("$currentName has ${current.size} block states, $builtName makes ${built.size}.\n")
    fun section(title: String, states: List<BlockState>) {
        if (states.isEmpty()) return
        out.append("\n$title:\n")
        states.groupBy { it.name }.toSortedMap().forEach { (name, theirs) ->
            out.append("  $name: ${theirs.size} state${if (theirs.size == 1) "" else "s"}, as ${show(theirs.first())}\n")
        }
    }
    section("Only in $builtName", built.filter { it.networkId !in have })
    section("Only in $currentName", current.filter { it.networkId !in made })

    val defaults = current.reversed().associateBy { it.name }
    val moved = built.reversed().associateBy { it.name }.filter { (name, state) -> defaults[name]?.let { it.networkId != state.networkId } == true }
    if (moved.isNotEmpty()) {
        out.append("\nDefaults that differ:\n")
        moved.toSortedMap().forEach { (name, state) -> out.append("  $name: ${show(defaults.getValue(name))} in $currentName, ${show(state)} in $builtName\n") }
    }
    if (built.size == current.size && built.all { it.networkId in have } && moved.isEmpty()) out.append("They're the same.\n")
    return out.toString()
}

private fun show(state: BlockState) = state.properties.entries.joinToString(", ", "{", "}") { (key, value) -> "$key=$value" }

/** Writes [states] as Kore reads them: gzipped, big-endian NBT, `{name, states, version}` compounds under `blocks`. */
internal fun writePalette(states: List<BlockState>, file: File) {
    val blocks = states.map { NbtMap.builder().putString("name", it.name).putCompound("states", NbtMap.fromMap(it.properties)).putInt("version", it.version).build() }
    file.outputStream().use { stream -> NbtUtils.createGZIPWriter(stream).use { it.writeTag(NbtMap.builder().putList("blocks", NbtType.COMPOUND, blocks).build()) } }
}
