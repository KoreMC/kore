package org.koremc.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koremc.registry.VoxelShape
import org.koremc.registry.readVoxelShapes
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.zip.ZipFile
import kotlin.system.exitProcess

private const val SHAPES = "behavior_pack/shapes"

/**
 * Builds `data/voxel_shapes.json`, the collision shapes the game's blocks
 * name, from the shapes in Mojang's `bedrock-samples` at a tag, as
 * `v1.26.70.26-preview`, or in a copy of it downloaded, as a folder or the
 * zip of a release, with `--samples=`, and says how they differ from the
 * file. With `--write`, it replaces it. Kore keeps only each shape's boxes,
 * as Mojang's files are theirs.
 */
fun main(args: Array<String>) {
    val tag = args.firstOrNull { !it.startsWith("--") }
    val samples = args.firstOrNull { it.startsWith("--samples=") }?.substringAfter('=')
    if (tag == null && samples == null) {
        System.err.println("Give a tag of https://github.com/Mojang/bedrock-samples/tags, as --args=\"v1.26.70.26-preview\", or --samples= a downloaded copy, and --write to replace data/voxel_shapes.json")
        exitProcess(1)
    }
    val files = if (samples != null) shapeFilesIn(File(samples)) else shapeFilesAt(tag!!)
    val built = files.map(::readShapeFile)
    val file = File("data/voxel_shapes.json")
    val current = if (file.isFile) readVoxelShapes(file.readText()) else emptyList()
    println(compareShapes(current, built))
    if ("--write" in args) {
        file.writeText(writeVoxelShapes(built))
        println("Wrote ${built.size} shapes to $file")
    }
}

/** The text of each shape file in a downloaded copy of bedrock-samples: its folder, or the zip of a release. */
private fun shapeFilesIn(samples: File): List<String> {
    if (samples.isDirectory) {
        val folder = samples.walkTopDown().firstOrNull { it.isDirectory && it.invariantSeparatorsPath.endsWith(SHAPES) } ?: error("$samples has no $SHAPES")
        return folder.listFiles { it: File -> it.extension == "json" }!!.sortedBy { it.name }.map { it.readText() }
    }
    return ZipFile(samples).use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && it.name.substringBeforeLast('/').endsWith(SHAPES) && it.name.endsWith(".json") }
            .sortedBy { it.name }.map { entry -> zip.getInputStream(entry).use { String(it.readAllBytes(), Charsets.UTF_8) } }.toList()
    }
}

/** The text of each shape file in bedrock-samples at [tag], listed by GitHub and each fetched as the other tools fetch Mojang's files. */
private fun shapeFilesAt(tag: String): List<String> {
    val request = HttpRequest.newBuilder(URI("https://api.github.com/repos/Mojang/bedrock-samples/contents/$SHAPES?ref=$tag")).build()
    val response = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build().send(request, HttpResponse.BodyHandlers.ofString())
    check(response.statusCode() == 200) { "GitHub lists no $SHAPES at $tag (HTTP ${response.statusCode()})" }
    val names = Json.parseToJsonElement(response.body()).jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }.filter { it.endsWith(".json") }
    return names.sorted().map { bedrockSample(tag, "$SHAPES/$it") }
}

/** A shape file's name for the shape and its boxes. */
internal fun readShapeFile(text: String): VoxelShape {
    val shape = Json.parseToJsonElement(text).jsonObject.getValue("minecraft:voxel_shape").jsonObject
    val name = shape.getValue("description").jsonObject.getValue("identifier").jsonPrimitive.content
    val boxes = shape.getValue("shape").jsonObject.getValue("boxes").jsonArray.map { box ->
        listOf("min", "max").flatMap { corner -> box.jsonObject.getValue(corner).jsonArray.map { it.jsonPrimitive.float } }
    }
    return VoxelShape(name, boxes)
}

/** The shapes as Kore reads them: one a line, by name, each box its corners in sixteenths. */
internal fun writeVoxelShapes(shapes: List<VoxelShape>): String = shapes.sortedBy { it.name }.joinToString(",\n", "{\n", "\n}\n") { shape ->
    "  \"${shape.name}\": " + shape.boxes.joinToString(", ", "[", "]") { box -> box.joinToString(", ", "[", "]") { number(it) } }
}

private fun number(value: Float) = if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()

/** How [built] differs from [current]: shapes one has and the other doesn't, and those whose boxes changed. */
internal fun compareShapes(current: List<VoxelShape>, built: List<VoxelShape>): String {
    val have = current.associateBy { it.name }
    val made = built.associateBy { it.name }
    val out = StringBuilder("data/voxel_shapes.json has ${current.size} shapes, the samples ${built.size}.\n")
    (made.keys - have.keys).sorted().takeIf { it.isNotEmpty() }?.let { out.append("\nOnly in the samples: ${it.joinToString()}\n") }
    (have.keys - made.keys).sorted().takeIf { it.isNotEmpty() }?.let { out.append("\nOnly in data/: ${it.joinToString()}\n") }
    val changed = made.filter { (name, shape) -> have[name]?.let { it.boxes != shape.boxes } == true }.keys.sorted()
    if (changed.isNotEmpty()) out.append("\nChanged: ${changed.joinToString()}\n")
    if (have.keys == made.keys && changed.isEmpty()) out.append("They're the same.\n")
    return out.toString()
}
