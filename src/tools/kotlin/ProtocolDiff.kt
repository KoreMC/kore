package org.koremc.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koremc.protocol.GameVersion
import java.io.File
import kotlin.system.exitProcess

/**
 * Shows what changed in the packets Kore speaks between two tags of
 * Mojang's `bedrock-protocol-docs`, which publishes a JSON schema for every
 * packet and every type in one: each field, its order and how it's
 * written. A packet counts as changed when anything it's made of does, however
 * deep, so the report names the packets to look at and shows each changed
 * type's fields, old against new. It also catches a packet of Kore's whose
 * ID now belongs to another.
 *
 * Run it as `gradlew protocolDiff --args="v1.26.66 v1.26.70"`. Without
 * tags, it lists the latest.
 */
fun main(args: Array<String>) {
    val docs = MojangRepository("bedrock-protocol-docs")
    docs.update()
    if (args.size != 2) {
        System.err.println("Give the tag Kore speaks now and the new one, as --args=\"v1.26.66 v1.26.70\". The latest tags:")
        docs.tags().takeLast(12).forEach { System.err.println("  $it") }
        exitProcess(1)
    }
    val (old, new) = args
    val report = diffProtocol(Schemas.at(docs, old), Schemas.at(docs, new), korePackets())
    val file = File("build/reports/protocol-diff-$old-$new.md")
    file.parentFile.mkdirs()
    file.writeText(report)
    println(report)
    println("Written to $file")
}

/** A packet Kore sends or reads, with where its source gives its ID. */
internal data class KorePacket(val id: Int, val constant: String, val source: String, val sent: Boolean, val read: Boolean)

private val CONSTANT = Regex("""^\s*(?:private |internal )?const val ([A-Z][A-Z0-9_]*) = (\d+)\s*$""")
private val SENT_ID = Regex("""override val id get\(\) = ([A-Z][A-Z0-9_]*)""")
private val READ_ID = Regex("""^\s+([A-Z][A-Z0-9_]*) -> """)

/**
 * The packets Kore speaks, found in its source: those it sends name their
 * ID as `override val id get() = NAME`, and those it reads are the branches
 * of `decodeClientPacket`. Each ID is a `const val` in the same file, or
 * another file of the package.
 */
internal fun korePackets(sources: File = File("src/main/kotlin/protocol")): List<KorePacket> {
    val files = sources.listFiles { file -> file.extension == "kt" }.orEmpty().sortedBy { it.name }
    check(files.isNotEmpty()) { "No Kotlin source in $sources" }
    val constants = mutableMapOf<String, MutableMap<String, Pair<Int, String>>>()
    for (file in files) file.readLines().forEachIndexed { index, line ->
        CONSTANT.find(line)?.let { constants.getOrPut(it.groupValues[1]) { mutableMapOf() }[file.name] = it.groupValues[2].toInt() to "${file.path.replace('\\', '/')}:${index + 1}" }
    }
    fun resolve(name: String, file: File): Pair<Int, String> {
        val found = constants[name] ?: error("${file.name} names the packet ID $name, which no const val in $sources gives")
        return found[file.name] ?: found.values.singleOrNull() ?: error("$name is given in more than one file: ${found.keys}")
    }

    val sent = mutableMapOf<String, Pair<Int, String>>()
    val read = mutableMapOf<String, Pair<Int, String>>()
    for (file in files) {
        val lines = file.readLines()
        lines.forEach { line -> SENT_ID.find(line)?.let { sent[it.groupValues[1]] = resolve(it.groupValues[1], file) } }
        val decoder = lines.indexOfFirst { "fun decodeClientPacket(" in it }
        if (decoder < 0) continue
        for (line in lines.drop(decoder)) {
            if ("else ->" in line) break
            READ_ID.find(line)?.let { read[it.groupValues[1]] = resolve(it.groupValues[1], file) }
        }
    }
    check(read.isNotEmpty()) { "Found no decodeClientPacket in $sources" }
    return (sent.keys + read.keys).map { name ->
        val (id, source) = sent[name] ?: read.getValue(name)
        KorePacket(id, name, source, name in sent, name in read)
    }.sortedBy { it.id }
}

/** The keys that change in every file with each version, or only say what a field is for, rather than how it's written. */
private val NOT_LAYOUT = setOf(
    "x-minecraft-version", "x-protocol-version", "x-format-version", "description", "title", "\$schema", "\$id", "\$enumDescription", "x-runtime-constraint-description",
)

/** Every schema in one tag of the protocol docs, by its name, without what doesn't touch the bytes. */
internal class Schemas(val tag: String, val protocol: Int?, val types: Map<String, JsonObject>) {
    /** Each packet's schema name, by its ID. */
    val packets: Map<Int, String> = types.mapNotNull { (name, schema) ->
        (schema["\$metaProperties"] as? JsonObject)?.get("[cereal:packet]")?.jsonPrimitive?.intOrNull?.let { it to name }
    }.toMap()

    /** [name] and every type it's made of, however deep. */
    fun closure(name: String): Set<String> {
        val found = linkedSetOf<String>()
        fun visit(type: String) {
            val schema = types[type] ?: return
            if (found.add(type)) references(schema).forEach(::visit)
        }
        visit(name)
        return found
    }

    companion object {
        fun at(docs: MojangRepository, tag: String): Schemas {
            val paths = docs.files(tag, "json").filter { it.endsWith(".json") }
            check(paths.isNotEmpty()) { "bedrock-protocol-docs has no schemas at $tag" }
            return parse(tag, docs.read(tag, paths).mapKeys { (path, _) -> path.substringAfterLast('/').removeSuffix(".json") })
        }

        fun parse(tag: String, texts: Map<String, String>): Schemas {
            val raw = texts.mapValues { (_, text) -> Json.parseToJsonElement(text).jsonObject }
            val protocol = raw.values.firstNotNullOfOrNull { it["x-protocol-version"]?.jsonPrimitive?.intOrNull }
            return Schemas(tag, protocol, raw.mapValues { (_, schema) -> withoutNotes(schema) as JsonObject })
        }
    }
}

private fun withoutNotes(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> JsonObject(element.filterKeys { it !in NOT_LAYOUT }.mapValues { withoutNotes(it.value) })
    is JsonArray -> JsonArray(element.map(::withoutNotes))
    else -> element
}

private fun references(element: JsonElement): List<String> = when (element) {
    is JsonObject -> element.flatMap { (key, value) -> if (key == "\$ref") listOfNotNull(refName(value)) else references(value) }
    is JsonArray -> element.flatMap(::references)
    else -> emptyList()
}

/** The type a `$ref` names, as `./BlockPos.json`; one within the same file names none. */
private fun refName(ref: JsonElement): String? =
    ref.jsonPrimitive.contentOrNull?.substringBefore('#')?.takeIf { it.isNotEmpty() }?.substringAfterLast('/')?.removeSuffix(".json")

/**
 * A schema as lines that read as its layout: an enum's values, an object's
 * fields in the order they're written, each with its type and whether it's
 * optional, and anything else as it stands.
 */
internal fun describe(schema: JsonObject): List<String> {
    val lines = mutableListOf<String>()
    val enum = schema["enum"] as? JsonArray
    val properties = schema["properties"] as? JsonObject
    if (enum != null) {
        val values = schema["x-enum-binary-value"] as? JsonArray
        enum.forEachIndexed { index, name -> lines += "${name.text()} = ${values?.getOrNull(index)?.text() ?: index}" }
    }
    if (properties != null) {
        val required = (schema["required"] as? JsonArray).orEmpty().map { it.text() }.toSet()
        properties.entries.sortedBy { (_, field) -> (field as? JsonObject)?.get("x-ordinal-index")?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }.forEach { (name, field) ->
            val order = (field as? JsonObject)?.get("x-ordinal-index")?.text() ?: "?"
            lines += "#$order $name: ${typeOf(field)}" + if (name in required) "" else " (optional)"
        }
    }
    val described = setOf("enum", "x-enum-binary-value", "properties", "required") + if (enum != null || properties != null) setOf("type") else emptySet()
    schema.filterKeys { it !in described }.forEach { (key, value) -> lines += "$key: ${typeOf(value)}" }
    return lines
}

/** A field's type in a few words: the type it refers to, a list of what, or how a number's written, with anything else said of it. */
private fun typeOf(element: JsonElement): String {
    if (element !is JsonObject) return element.toString()
    val parts = mutableListOf<String>()
    val shown = mutableSetOf("x-ordinal-index")
    element["\$ref"]?.let { parts += refName(it) ?: it.text(); shown += "\$ref" }
    (element["oneOf"] as? JsonArray)?.let { choices -> parts += choices.joinToString(" | ", "one of ") { typeOf(it) }; shown += "oneOf" }
    if (element["type"]?.text() == "array") {
        parts += "list of " + (element["items"]?.let(::typeOf) ?: "?")
        shown += setOf("type", "items")
    } else if ("\$ref" !in element && "oneOf" !in element) {
        (element["x-underlying-type"] ?: element["type"])?.let { parts += it.text() }
        shown += setOf("type", "x-underlying-type")
    }
    (element["x-serialization-options"] as? JsonArray)?.let { parts += it.joinToString(", ", "[", "]") { option -> option.text() }; shown += "x-serialization-options" }
    element.filterKeys { it !in shown }.takeIf { it.isNotEmpty() }?.let { parts += JsonObject(it).toString() }
    return parts.joinToString(" ")
}

private fun JsonElement.text(): String = (this as? JsonPrimitive)?.contentOrNull ?: toString()

/**
 * The lines of [old] and [new], each marked `-` if only [old] has it, `+`
 * if only [new] does, or a space if both do, keeping [context] unchanged
 * lines around each change and `...` for those left out.
 */
internal fun diffLines(old: List<String>, new: List<String>, context: Int = 1): List<String> {
    // The longest common subsequence, from the end.
    val common = Array(old.size + 1) { IntArray(new.size + 1) }
    for (i in old.indices.reversed()) for (j in new.indices.reversed()) {
        common[i][j] = if (old[i] == new[j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
    }
    val marked = mutableListOf<String>()
    var i = 0
    var j = 0
    while (i < old.size || j < new.size) when {
        i < old.size && j < new.size && old[i] == new[j] -> { marked += "  ${old[i]}"; i++; j++ }
        j < new.size && (i == old.size || common[i][j + 1] >= common[i + 1][j]) -> marked += "+ ${new[j++]}"
        else -> marked += "- ${old[i++]}"
    }
    val near = marked.indices.filter { index -> (index - context..index + context).any { marked.getOrNull(it)?.startsWith(' ') == false } }.toSet()
    val shown = mutableListOf<String>()
    marked.forEachIndexed { index, line ->
        if (index in near) shown += line else if (index - 1 in near || index == 0) shown += "  ..."
    }
    return shown
}

/** The report: Kore's packets that changed and how, the IDs that moved, and what's new. */
internal fun diffProtocol(old: Schemas, new: Schemas, kore: List<KorePacket>): String {
    val out = StringBuilder()
    fun line(text: String = "") = out.append(text).append('\n')
    val newOldName = new.packets.values.associateWith { name -> new.packets.entries.first { it.value == name }.key }

    line("# Protocol ${old.tag} (${old.protocol}) to ${new.tag} (${new.protocol})")
    line()
    val spoken = GameVersion.entries.maxBy { it.protocol }
    if (new.protocol != spoken.protocol) line("Kore speaks protocol ${spoken.protocol} (GameVersion.${spoken.name}); ${new.tag} is ${new.protocol}.\n")

    val moved = mutableListOf<String>()
    val undocumented = mutableListOf<String>()
    val changed = mutableListOf<Pair<KorePacket, List<String>>>()
    val changedTypes = sortedSetOf<String>()
    for (packet in kore) {
        val before = old.packets[packet.id]
        val after = new.packets[packet.id]
        if (before == null) {
            undocumented += "${packet.constant} (${packet.id})"
            continue
        }
        if (after != before) {
            val now = newOldName[before]
            moved += "- ${packet.constant} = ${packet.id} (${packet.source}): ${before.removeSuffix("Packet")} is " +
                (if (now != null) "now ${now}" else "gone") + (if (after != null) ", and ${packet.id} is ${after.removeSuffix("Packet")}" else "")
        }
        val name = after ?: before
        val types = (old.closure(before) + new.closure(name)).filter { old.types[it] != new.types[it] }
        if (types.isNotEmpty()) {
            changed += packet to types
            changedTypes += types
        }
    }

    if (moved.isNotEmpty()) {
        line("## Packet IDs that moved")
        line()
        moved.forEach(::line)
        line()
    }

    line("## Kore's packets that changed: ${changed.size} of ${kore.size}")
    line()
    if (changed.isEmpty()) line("None.\n")
    for ((packet, types) in changed) {
        val side = listOfNotNull("sent".takeIf { packet.sent }, "read".takeIf { packet.read }).joinToString(" and ")
        line("- **${(new.packets[packet.id] ?: old.packets.getValue(packet.id)).removeSuffix("Packet")}** (${packet.id}, $side by Kore, ${packet.source}): ${types.joinToString(", ")}")
    }
    line()

    for (type in changedTypes) {
        val before = old.types[type]
        val after = new.types[type]
        line("### $type" + when { before == null -> ", new"; after == null -> ", gone"; else -> "" })
        line()
        line("```diff")
        var lines = diffLines(before?.let(::describe).orEmpty(), after?.let(::describe).orEmpty())
        // Something describe() doesn't show changed: show the schemas whole.
        if (lines.none { it.startsWith('+') || it.startsWith('-') }) lines = diffLines(pretty(before), pretty(after))
        lines.forEach(::line)
        line("```")
        line()
    }

    val koreIds = kore.map { it.id }.toSet()
    val added = new.packets.values - old.packets.values.toSet()
    val gone = old.packets.values - new.packets.values.toSet()
    val others = new.packets.filter { (id, name) -> id !in koreIds && name in old.packets.values && new.closure(name).any { old.types[it] != new.types[it] } }
    if (added.isNotEmpty()) line("## New packets\n\n" + added.sorted().joinToString("\n") { "- ${it.removeSuffix("Packet")} (${newOldName[it]})" } + "\n")
    if (gone.isNotEmpty()) line("## Packets gone\n\n" + gone.sorted().joinToString("\n") { "- ${it.removeSuffix("Packet")}" } + "\n")
    if (others.isNotEmpty()) line("## Other packets that changed, which Kore doesn't speak\n\n" + others.values.sorted().joinToString(", ") { it.removeSuffix("Packet") } + "\n")
    return out.toString()
}

private val prettyJson = Json { prettyPrint = true }

private fun pretty(schema: JsonObject?): List<String> = schema?.let { prettyJson.encodeToString(JsonObject.serializer(), it).lines() }.orEmpty()
