package org.koremc.registry

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A collision shape the game's blocks name in their geometry, as the
 * boxes it's made of, each its least corner then its greatest, in
 * sixteenths of a block: `[minX, minY, minZ, maxX, maxY, maxZ]`.
 */
data class VoxelShape(val name: String, val boxes: List<List<Float>>)

/**
 * Reads `voxel_shapes.json`, each shape's name with its boxes, as Kore's
 * `voxelShapes` tool writes it from the shapes in Mojang's bedrock-samples.
 */
fun readVoxelShapes(json: String): List<VoxelShape> = Json.parseToJsonElement(json).jsonObject.map { (name, boxes) ->
    VoxelShape(name, boxes.jsonArray.map { box -> box.jsonArray.map { it.jsonPrimitive.float } })
}
