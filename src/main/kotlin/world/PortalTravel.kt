package org.koremc.world

import org.koremc.registry.AIR
import kotlin.math.floor

internal const val END_PORTAL = "minecraft:end_portal"
private const val OBSIDIAN = "minecraft:obsidian"

/** How much smaller the Nether is than the overworld, and the furthest x or z a trip lands at, as BDS has them. */
private const val NETHER_SCALE = 8.0
private const val WORLD_LIMIT = 30_000_000.0

/** How far on x and z an arrival looks for a portal to come out of: less far than BDS's 128, as Kore looks block by block. */
internal const val PORTAL_SEARCH_RADIUS = 16

/** A portal built where there's none stands four blocks across, from a block below its floor to three above, with a ledge of obsidian out each side. */
private const val FRAME_WIDTH = 4
private const val FRAME_TOP = 3

/** Which portal a player stands in, if any. */
enum class InPortal { NONE, NETHER, END }

/** The portal a body whose feet are at [feet] stands in: a nether portal's or an end portal's block at its feet or its head. */
fun FlatWorld.portalAt(feet: Vec3): InPortal {
    val x = floor(feet.x).toInt()
    val y = floor(feet.y).toInt()
    val z = floor(feet.z).toInt()
    for (up in 0..1) when (stateAt(BlockPos(x, y + up, z))?.name) {
        NETHER_PORTAL -> return InPortal.NETHER
        END_PORTAL -> return InPortal.END
    }
    return InPortal.NONE
}

/**
 * Where a nether portal at [feet] in [from] leads, as BDS's: the Nether
 * from the overworld, the overworld from anywhere else, x and z divided
 * or multiplied by eight, y kept within the dimension.
 */
fun netherTrip(from: Dimension, feet: Vec3): Pair<Dimension, BlockPos> {
    val to = if (from == Dimension.OVERWORLD) Dimension.NETHER else Dimension.OVERWORLD
    val scale = when {
        to == Dimension.NETHER -> 1 / NETHER_SCALE
        from == Dimension.NETHER -> NETHER_SCALE
        else -> 1.0
    }
    fun across(value: Float) = floor((value * scale).coerceIn(-WORLD_LIMIT, WORLD_LIMIT)).toInt()
    val y = floor(feet.y).toInt().coerceIn(to.minY, to.maxY - 1)
    return to to BlockPos(across(feet.x), y, across(feet.z))
}

/**
 * Where a traveller through a nether portal comes out near [target]: the
 * bottom of the nearest portal within [PORTAL_SEARCH_RADIUS] on x and z,
 * or else one built there, with the blocks that changed building it.
 */
fun FlatWorld.portalLanding(target: BlockPos): Pair<BlockPos, List<BlockPos>> {
    findPortal(target)?.let { return it to emptyList() }
    return buildPortal(target)
}

/** The bottom block of the nether portal nearest [target], if one's near enough, without building one. */
fun FlatWorld.findPortal(target: BlockPos): BlockPos? {
    var nearest: BlockPos? = null
    var nearestDistance = Long.MAX_VALUE
    for (x in target.x - PORTAL_SEARCH_RADIUS..target.x + PORTAL_SEARCH_RADIUS) for (z in target.z - PORTAL_SEARCH_RADIUS..target.z + PORTAL_SEARCH_RADIUS) {
        for (y in dimension.minY..dimension.maxY) {
            val pos = BlockPos(x, y, z)
            if (stateAt(pos)?.name != NETHER_PORTAL || stateAt(pos.side(Face.DOWN))?.name == NETHER_PORTAL) continue
            val dx = (x - target.x).toLong()
            val dy = (y - target.y).toLong()
            val dz = (z - target.z).toLong()
            val distance = dx * dx + dy * dy + dz * dz
            if (distance < nearestDistance) {
                nearest = pos
                nearestDistance = distance
            }
        }
    }
    return nearest
}

/**
 * Builds a nether portal at [target]: on the highest block there is in
 * its column, if any, or else where it is, in the air, with a ledge of
 * obsidian out of each side of it to step onto. The frame runs along the x
 * axis; its inside, two across and three up, fills with portal. Returns the
 * bottom block of its inside, and where blocks changed.
 */
private fun FlatWorld.buildPortal(target: BlockPos): Pair<BlockPos, List<BlockPos>> {
    val ground = (dimension.maxY - FRAME_TOP - 1 downTo dimension.minY).firstOrNull { y ->
        val state = stateAt(BlockPos(target.x, y, target.z))
        state != null && state.name != AIR && liquidAt(BlockPos(target.x, y, target.z)) == null && !state.name.endsWith("water") && !state.name.endsWith("lava")
    }
    val floorY = (ground ?: (target.y - 1)).coerceIn(dimension.minY, dimension.maxY - FRAME_TOP - 1)
    val x0 = target.x - 1
    val z = target.z
    val obsidian = blocks.defaultOf(OBSIDIAN) ?: error("No block $OBSIDIAN")
    val air = blocks.defaultOf(AIR) ?: error("No block $AIR")
    val changed = mutableListOf<BlockPos>()
    fun put(pos: BlockPos, state: org.koremc.registry.BlockState) {
        if (stateAt(pos) != state) changed += pos
        set(pos, state)
    }
    for (step in 0 until FRAME_WIDTH) for (up in 0..FRAME_TOP + 1) {
        val pos = BlockPos(x0 + step, floorY + up, z)
        val edge = step == 0 || step == FRAME_WIDTH - 1 || up == 0 || up == FRAME_TOP + 1
        put(pos, if (edge) obsidian else air)
    }
    // A ledge each side, and room to step out onto it.
    for (side in listOf(-1, 1)) for (step in 1 until FRAME_WIDTH - 1) {
        put(BlockPos(x0 + step, floorY, z + side), obsidian)
        for (up in 1..FRAME_TOP) put(BlockPos(x0 + step, floorY + up, z + side), air)
    }
    val bottom = BlockPos(x0 + 1, floorY + 1, z)
    changed += openNetherPortal(bottom).orEmpty()
    return bottom to changed.distinct()
}
