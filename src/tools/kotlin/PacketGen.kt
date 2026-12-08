package org.koremc.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import kotlin.system.exitProcess

/**
 * Generates a Kotlin class for every packet in Mojang's protocol docs whose
 * bytes the docs settle, so each is there to use when Kore needs it, as
 * Basalt's `gen_protocol.py` does for Basalt, whose rules these are.
 *
 * It never guesses how something's written. A packet is generated only when
 * every field of it is fully laid out in the schema. Anything else is
 * listed, with why, as needing a codec written by hand:
 *
 * - a property missing from `required`, which may be written behind a
 *   bool, or only when a flag says so, which the docs only say in prose;
 * - `oneOf` unions, and string-keyed maps;
 * - fixed-length arrays, whose length the docs don't say is written;
 * - recursive types, and untyped fields but those known to be NBT.
 *
 * Every packet, generated or not, gets its ID in `PacketIds`.
 *
 * Run it as `gradlew packetGen --args="26.70/protocol_docs/metadata"`: it
 * writes [OUT], then says how Kore's own packet IDs compare with the docs'.
 */
fun main(args: Array<String>) {
    val directory = File(args.firstOrNull() ?: "26.70/protocol_docs/metadata")
    if (!directory.isDirectory) {
        System.err.println("No protocol docs in $directory. Give the folder of their JSON schemas, as --args=\"26.70/protocol_docs/metadata\".")
        exitProcess(1)
    }
    val files = directory.listFiles { file -> file.extension == "json" }!!.associate { it.name to Json.parseToJsonElement(it.readText()).jsonObject }
    val generated = PacketGen(files).generate()
    OUT.parentFile.mkdirs()
    OUT.writeText(generated.source)
    println("Protocol ${generated.protocol} (${generated.version}): ${generated.packets.size} packets generated, ${generated.unresolved.size} need codecs by hand. Written to $OUT")
    generated.unresolved.forEach { (id, name, why) -> println("  ${id.toString().padStart(4)} $name: $why") }
    println()
    println(comparePacketIds(korePackets(), generated.ids))
}

/** Where the generated packets go: in the protocol package, as its sealed packet interfaces need, but in a folder of their own. */
internal val OUT = File("src/main/kotlin/protocol/generated/GeneratedPackets.kt")

/** What generating made: the source, the packets it could and couldn't, and every packet's ID by name. */
internal class Generated(
    val source: String,
    val protocol: Int,
    val version: String,
    val packets: List<String>,
    val unresolved: List<Triple<Int, String, String>>,
    val ids: Map<String, Int>,
)

/** Fields the docs leave untyped that are network NBT. Other untyped fields stay unresolved. */
private val NBT_FIELDS = setOf(
    "UpdateTradePacketPayload" to "Data", "UpdateEquipPacketPayload" to "Data",
    "SyncActorPropertyPacketPayload" to "Property Data",
    "StructureTemplateDataResponsePacketPayload" to "Structure's NBT",
    "StartGamePacketPayload" to "Player Property Data",
    "ServerBlockProperty" to "Block Definition",
    "PositionTrackingDBServerBroadcastPacketPayload" to "Position tracking data",
    "JigsawStructureDataPacketPayload" to "Jigsaw Structure Data Tag",
    "ItemData" to "Item Component Data", "DataItemCompoundTagPayload" to "Value",
    "BlockActorDataPacketPayload" to "Actor Data Tags",
    "AvailableActorIdentifiersPacketPayload" to "Identifier List",
    "AddVolumeEntityPacketPayload" to "Components",
)

private val KEYWORDS = setOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object",
    "package", "return", "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while",
)

/** Why a type can't be generated. */
private class Unresolved(message: String) : Exception(message)

/** How a field is held and written: its Kotlin type, how to read it from `input`, and how to write `{}` to `out`. */
private class Codec(val type: String, val read: String, val write: String)

/** A type to generate: its fields, in the order they're written, each its name, codec and what the docs say of it. */
private class Struct(val name: String, val fields: List<Triple<String, Codec, String?>>, val description: String?)

internal fun pascal(name: String): String {
    val out = name.split(Regex("[^0-9A-Za-z]+")).filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    return if (out.isEmpty() || out[0].isDigit()) "T$out" else out
}

internal fun camel(name: String): String {
    val words = name.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").split(Regex("[^0-9A-Za-z]+")).filter { it.isNotEmpty() }
    var out = words.mapIndexed { i, word -> if (i == 0) word.lowercase() else word.lowercase().replaceFirstChar(Char::uppercaseChar) }.joinToString("")
    if (out.isEmpty() || out[0].isDigit()) out = "f$out"
    return if (out in KEYWORDS) "`$out`" else out
}

internal fun upperSnake(name: String): String =
    name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").split(Regex("[^0-9A-Za-z]+")).filter { it.isNotEmpty() }.joinToString("_") { it.uppercase() }

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

private class PacketGen(private val files: Map<String, JsonObject>) {
    private val structs = LinkedHashMap<String, Struct>()
    private val failed = HashMap<String, String>()
    private val inProgress = HashSet<String>()
    private val names = HashMap<String, String>()

    private fun load(ref: String) = files[ref.removePrefix("./")] ?: throw Unresolved("no schema $ref")

    private fun scalar(node: JsonObject): Codec {
        val options = (node["x-serialization-options"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty().toSet()
        val compressed = "Compression" in options
        val bigEndian = "Big Endian" in options
        return when (val kind = node.text("x-underlying-type")) {
            "boolean" -> Codec("Boolean", "input.readBoolean()", "out.writeBoolean({})")
            "float", "double" -> {
                if (compressed || bigEndian) throw Unresolved("$kind written ${options.sorted()}")
                if (kind == "float") Codec("Float", "input.readFloatLE()", "out.writeFloatLE({})") else Codec("Double", "input.readDoubleLE()", "out.writeDoubleLE({})")
            }
            // Bytes are single bytes even where they're marked compressed, as clients send them.
            "uint8" -> Codec("Int", "input.readUnsignedByte().toInt()", "out.writeByte({})")
            "int8" -> Codec("Byte", "input.readByte()", "out.writeByte({}.toInt())")
            "uint16", "int16" -> when {
                compressed && kind == "uint16" -> Codec("Int", "input.readVarUInt()", "out.writeVarUInt({})")
                compressed -> Codec("Int", "input.readVarInt()", "out.writeVarInt({})")
                kind == "uint16" -> Codec("Int", if (bigEndian) "input.readUnsignedShort()" else "input.readUnsignedShortLE()", if (bigEndian) "out.writeShort({})" else "out.writeShortLE({})")
                else -> Codec("Short", if (bigEndian) "input.readShort()" else "input.readShortLE()", if (bigEndian) "out.writeShort({}.toInt())" else "out.writeShortLE({}.toInt())")
            }
            "uint32", "int32" -> when {
                compressed && kind == "uint32" -> Codec("Int", "input.readVarUInt()", "out.writeVarUInt({})")
                compressed -> Codec("Int", "input.readVarInt()", "out.writeVarInt({})")
                bigEndian -> Codec("Int", "input.readInt()", "out.writeInt({})")
                else -> Codec("Int", "input.readIntLE()", "out.writeIntLE({})")
            }
            "uint64", "int64" -> when {
                compressed && kind == "uint64" -> Codec("Long", "input.readVarULong()", "out.writeVarULong({})")
                compressed -> Codec("Long", "input.readVarLong()", "out.writeVarLong({})")
                bigEndian -> Codec("Long", "input.readLong()", "out.writeLong({})")
                else -> Codec("Long", "input.readLongLE()", "out.writeLongLE({})")
            }
            else -> throw Unresolved("no wire type for a scalar of $kind")
        }
    }

    fun resolve(start: JsonObject, owner: String, field: String): Codec {
        var node = start
        var seen = 0
        while ("\$ref" in node) {
            val target = load(node.text("\$ref")!!)
            val isStruct = "properties" in target || target.text("type") == "object"
            if (isStruct && "\$ref" !in target) {
                val name = struct(target)
                return Codec(name, "$name.decode(input)", "{}.encode(out)")
            }
            node = JsonObject(target + node.filterKeys { it != "\$ref" })
            if (++seen > 16) throw Unresolved("reference chain too deep")
        }
        if ("oneOf" in node || "anyOf" in node || "allOf" in node) throw Unresolved("union field `$field`")
        val kind = node.text("type")
        if ("enum" in node || kind in setOf("integer", "number", "boolean")) {
            if (kind == "boolean" && "x-underlying-type" !in node) node = JsonObject(node + ("x-underlying-type" to JsonPrimitive("boolean")))
            return scalar(node)
        }
        if (kind == "string") return Codec("String", "input.readString()", "out.writeString({})")
        if (kind == "array") {
            val low = (node["minItems"] as? JsonPrimitive)?.intOrNull
            val high = (node["maxItems"] as? JsonPrimitive)?.intOrNull
            if (low != null && low == high) throw Unresolved("fixed-length array `$field`")
            val items = node["items"] as? JsonObject ?: throw Unresolved("array without items `$field`")
            val inner = resolve(items, owner, "$field Item")
            val plain = "No size compression" in (node["x-serialization-options"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
            val count = if (plain) "input.readIntLE()" else "input.readVarUInt()"
            val writeCount = if (plain) "out.writeIntLE({}.size)" else "out.writeVarUInt({}.size)"
            return Codec(
                "List<${inner.type}>",
                "List($count) { ${inner.read} }",
                "{}.let { list -> ${writeCount.replace("{}", "list")}; list.forEach { item -> ${inner.write.replace("{}", "item")} } }",
            )
        }
        if (kind == "object") {
            if ((node["additionalProperties"] as? JsonPrimitive)?.booleanOrNull == true || node["additionalProperties"] is JsonObject) throw Unresolved("map field `$field`")
            val name = struct(node, owner + pascal(field))
            return Codec(name, "$name.decode(input)", "{}.encode(out)")
        }
        if (kind == null && "x-ordinal-index" in node) {
            if (owner to field in NBT_FIELDS) return Codec("NbtMap", "readNetworkNbt(input)", "out.writeNbt({})")
            throw Unresolved("untyped field `$field`")
        }
        throw Unresolved("unsupported node for `$field`: ${node.keys.sorted()}")
    }

    fun struct(schema: JsonObject, forced: String? = null): String {
        val key = schema.text("\$id") ?: forced ?: error("a type with neither an \$id nor a name")
        val name = names.getOrPut(key) { forced ?: pascal(schema.text("title")!!) }
        failed[key]?.let { throw Unresolved(it) }
        if (name in structs) return name
        if (key in inProgress) throw Unresolved("recursive type ${schema.text("title") ?: key}")
        inProgress += key
        val title = schema.text("title") ?: forced!!
        try {
            if (schema["additionalProperties"] is JsonObject || (schema["additionalProperties"] as? JsonPrimitive)?.booleanOrNull == true) throw Unresolved("map type $title")
            val properties = (schema["properties"] as? JsonObject).orEmpty()
            val required = (schema["required"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty().toSet()
            (properties.keys - required).minOrNull()?.let { throw Unresolved("$title: conditional or optional field `$it`") }
            val order = properties.entries.sortedBy { (it.value.jsonObject["x-ordinal-index"] as? JsonPrimitive)?.intOrNull ?: -1 }
            val indices = order.map { (it.value.jsonObject["x-ordinal-index"] as? JsonPrimitive)?.intOrNull ?: -1 }
            if (indices.toSet().size != indices.size || -1 in indices) throw Unresolved("$title: field order isn't fully given")
            // Names the generated code uses itself: a packet's ID, and what its codecs read from and write to.
            val used = hashSetOf("id", "out", "input")
            val fields = order.map { (property, node) ->
                var ident = camel(property)
                while (ident in used) ident += "2"
                used += ident
                Triple(ident, resolve(node.jsonObject, title, property), node.jsonObject.text("description"))
            }
            structs[name] = Struct(name, fields, schema.text("description"))
            return name
        } catch (e: Unresolved) {
            failed[key] = e.message!!
            throw e
        } finally {
            inProgress -= key
        }
    }

    /** The enums the docs give binary values for, each its constants, as `ProtocolEnums` holds them. */
    private fun enums(): List<Pair<String, List<Pair<String, Long>>>> {
        val out = LinkedHashMap<String, List<Pair<String, Long>>>()
        for (schema in files.values.sortedBy { it.text("title") }) {
            val values = schema["x-enum-binary-value"] as? JsonArray ?: continue
            val labels = schema["enum"] as? JsonArray ?: continue
            if (schema.text("x-underlying-type") !in setOf("uint8", "int8", "uint16", "int16", "uint32", "int32", "uint64", "int64")) continue
            val used = HashSet<String>()
            val constants = labels.zip(values).mapNotNull { (label, value) ->
                val number = (value as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                var ident = upperSnake(label.jsonPrimitive.content).ifEmpty { "UNNAMED" }
                if (ident[0].isDigit()) ident = "V_$ident"
                if (ident in KEYWORDS) ident = "`$ident`"
                while (ident in used) ident += "_2"
                used += ident
                ident to number
            }
            val name = pascal(schema.text("title")!!)
            if (constants.isNotEmpty() && name !in out) out[name] = constants
        }
        return out.toList()
    }

    fun generate(): Generated {
        val sample = files.values.first()
        val protocol = sample["x-protocol-version"]!!.jsonPrimitive.int
        val version = sample.text("x-minecraft-version")!!.substringBefore('-')
        val entries = files.values.mapNotNull { schema ->
            val id = ((schema["\$metaProperties"] as? JsonObject)?.get("[cereal:packet]") as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            id to schema
        }.sortedBy { it.first }
        val packets = mutableListOf<Triple<Int, String, Struct>>()
        val unresolved = mutableListOf<Triple<Int, String, String>>()
        for ((id, schema) in entries) {
            val title = schema.text("title")!!
            try {
                val target = schema.text("\$ref")?.let(::load) ?: schema
                val struct = structs.getValue(struct(target))
                packets += Triple(id, title, struct)
            } catch (e: Unresolved) {
                unresolved += Triple(id, title, e.message!!)
            }
        }
        val packetPayloads = packets.associate { (_, title, struct) -> struct.name to title }
        // A payload only one packet uses is generated as that packet; the rest are types packets hold.
        val shared = structs.values.filter { it.name !in packetPayloads }
        val o = StringBuilder()
        fun line(text: String = "") = o.append(text).append('\n')
        fun doc(text: String?, indent: String) {
            val clean = text?.replace("*/", "* /")?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return
            if (clean.isEmpty()) return
            line("$indent/**")
            clean.forEach { line("$indent * $it") }
            line("$indent */")
        }
        fun typeName(type: String) = Regex("[A-Za-z0-9_]+").replace(type) { m ->
            packetPayloads[m.value] ?: if (shared.any { it.name == m.value }) "ProtocolTypes.${m.value}" else m.value
        }
        fun body(struct: Struct, indent: String, typeName: String) {
            for ((ident, codec, description) in struct.fields) {
                doc(description, "$indent    ")
                line("$indent    val $ident: ${typeName(codec.type)},")
            }
        }
        fun codecs(struct: Struct, indent: String, self: String) {
            line("$indent    fun encode(out: ByteBuf) {")
            for ((ident, codec) in struct.fields) line("$indent        ${typeName(codec.write).replace("{}", ident)}")
            line("$indent    }")
            line()
            line("$indent    companion object {")
            line("$indent        fun decode(input: ByteBuf) = $self(")
            for ((ident, codec) in struct.fields) line("$indent            ${typeName(codec.read)},")
            line("$indent        )")
            line("$indent    }")
        }

        line("// Generated by `gradlew packetGen` from Mojang's protocol docs. Don't edit: run it again.")
        line("// Minecraft $version, network protocol $protocol.")
        line("@file:Suppress(\"unused\", \"RedundantVisibilityModifier\", \"ktlint\")")
        line()
        line("package org.koremc.protocol")
        line()
        line("import io.netty.buffer.ByteBuf")
        line("import io.netty.buffer.ByteBufInputStream")
        line("import org.cloudburstmc.nbt.NbtMap")
        line("import org.cloudburstmc.nbt.NbtUtils")
        line()
        line("/** The protocol and game version the generated packets are for. */")
        line("const val DOCS_PROTOCOL = $protocol")
        line("const val DOCS_GAME_VERSION = \"$version\"")
        line()
        line("private fun readNetworkNbt(input: ByteBuf) = NbtUtils.createNetworkReader(ByteBufInputStream(input)).readTag() as NbtMap")
        line()
        line("/** Every packet's ID, as the docs give it, whether there's a generated class for it or not. */")
        line("object PacketIds {")
        for ((id, schema) in entries) line("    const val ${upperSnake(schema.text("title")!!.removeSuffix("Packet"))} = $id")
        line()
        line("    /** The name of the packet with [id], or null for none the docs know. */")
        line("    fun nameOf(id: Int): String? = when (id) {")
        for ((id, schema) in entries) line("        $id -> \"${schema.text("title")}\"")
        line("        else -> null")
        line("    }")
        line("}")
        line()
        line("/** The packets that need a codec written by hand, as the docs don't settle how they're written: each its ID, name and why. */")
        line("val UNRESOLVED_PACKETS: List<Triple<Int, String, String>> = listOf(")
        for ((id, title, why) in unresolved) line("    Triple($id, \"$title\", \"${why.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")}\"),")
        line(")")
        line()
        line("/** Decodes the body of the packet with [id], if there's a generated class for it, or null. */")
        line("fun decodeGeneratedPacket(id: Int, input: ByteBuf): GeneratedPacket? = when (id) {")
        for ((id, title) in packets) line("    $id -> $title.decode(input)")
        line("    else -> null")
        line("}")
        line()
        line("/** A packet generated from the docs, which Kore can send, or read. */")
        line("sealed interface GeneratedPacket : ServerPacket, ClientPacket")
        line()
        for ((id, title, struct) in packets) {
            val schema = entries.first { it.first == id }.second
            doc(schema.text("description") ?: struct.description, "")
            if (struct.fields.isEmpty()) {
                line("class $title : GeneratedPacket {")
                line("    override val id get() = $id")
                line()
                line("    override fun encodeBody(out: ByteBuf) {}")
                line()
                line("    override fun equals(other: Any?) = other is $title")
                line()
                line("    override fun hashCode() = $id")
                line()
                line("    override fun toString() = \"$title\"")
                line()
                line("    companion object {")
                line("        fun decode(input: ByteBuf) = $title()")
                line("    }")
                line("}")
                line()
                continue
            }
            line("data class $title(")
            body(struct, "", "")
            line(") : GeneratedPacket {")
            line("    override val id get() = $id")
            line()
            line("    override fun encodeBody(out: ByteBuf) = encode(out)")
            line()
            codecs(struct, "", title)
            line("}")
            line()
        }
        line("/** The types the generated packets hold. */")
        line("object ProtocolTypes {")
        for (struct in shared.sortedBy { it.name }) {
            doc(struct.description, "    ")
            if (struct.fields.isEmpty()) {
                line("    class ${struct.name} {")
                line("        fun encode(out: ByteBuf) {}")
                line()
                line("        override fun equals(other: Any?) = other is ${struct.name}")
                line()
                line("        override fun hashCode() = 0")
                line()
                line("        companion object {")
                line("            fun decode(input: ByteBuf) = ${struct.name}()")
                line("        }")
                line("    }")
                line()
                continue
            }
            line("    data class ${struct.name}(")
            body(struct, "    ", struct.name)
            line("    ) {")
            codecs(struct, "    ", struct.name)
            line("    }")
            line()
        }
        line("}")
        line()
        line("/** The values the docs give each of their enums on the wire. */")
        line("object ProtocolEnums {")
        for ((name, constants) in enums()) {
            line("    object $name {")
            for ((ident, value) in constants) line("        const val $ident = ${if (value > Int.MAX_VALUE || value < Int.MIN_VALUE) "${value}L" else value.toString()}")
            line("    }")
            line()
        }
        line("}")
        return Generated(
            o.toString(), protocol, version, packets.map { it.second }, unresolved,
            entries.associate { (id, schema) -> schema.text("title")!! to id },
        )
    }
}

/**
 * How the packet IDs Kore's own code gives compare with the docs': those
 * whose name the docs give another ID, those the docs call by another name,
 * and those the docs don't have at all.
 */
internal fun comparePacketIds(kore: List<KorePacket>, docs: Map<String, Int>): String {
    val byConstant = docs.entries.associate { (title, id) -> upperSnake(title.removeSuffix("Packet")) to id }
    val byId = docs.entries.associate { (title, id) -> id to title }
    val wrong = kore.filter { byConstant[it.constant]?.let { id -> id != it.id } == true }
    val (renamed, unknown) = kore.filter { it.constant !in byConstant }.partition { it.id in byId }
    val out = StringBuilder()
    out.append("Kore's own packets: ${kore.size}. ${wrong.size} have an ID the docs give another, ${renamed.size} a name of Kore's own, ")
    out.appendLine("and ${unknown.size} an ID the docs don't have.")
    wrong.forEach { out.appendLine("  ${it.constant} = ${it.id} (${it.source}), but the docs give ${byConstant[it.constant]}") }
    renamed.forEach { out.appendLine("  ${it.constant} = ${it.id}, which the docs call ${byId[it.id]}") }
    unknown.forEach { out.appendLine("  ${it.constant} = ${it.id} (${it.source}): not in the docs") }
    return out.toString()
}
