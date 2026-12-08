package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.CollisionBox
import org.koremc.registry.DEFAULT_FRICTION
import kotlin.math.floor

/**
 * How close to a surface counts as touching it. Positions are kept as
 * floats, which near the overworld's floor are only good to about 1e-5,
 * and something a hair inside a block mustn't fall through it.
 */
internal const val TOUCHING = 1e-4

/** How far below its bottom something looks for the block it slides on, as the game does: what's under a carpet, not the carpet. */
private const val SLIDES_ON_BELOW = 0.5

internal enum class Axis { X, Y, Z }

/** A box in the world, from its lowest corner to its highest. */
internal class Box(val min: DoubleArray, val max: DoubleArray) {
    fun shifted(axis: Axis, by: Double) = Box(min.copyOf().also { it[axis.ordinal] += by }, max.copyOf().also { it[axis.ordinal] += by })

    fun bottom() = Vec3(((min[0] + max[0]) / 2).toFloat(), min[1].toFloat(), ((min[2] + max[2]) / 2).toFloat())

    /** Whether this box and [other] share any space, more than touching. */
    fun overlaps(other: Box) = (0..2).all { max[it] > other.min[it] + TOUCHING && min[it] < other.max[it] - TOUCHING }

    companion object {
        /** The box of an item, or anything else a quarter of a block each way, standing at [bottom]. */
        fun around(bottom: Vec3) = of(bottom, ITEM_SIZE, ITEM_SIZE)

        /** The box of something [width] across and [height] tall standing at [bottom]. */
        fun of(bottom: Vec3, width: Float, height: Float): Box {
            val half = width / 2.0
            return Box(doubleArrayOf(bottom.x - half, bottom.y.toDouble(), bottom.z - half), doubleArrayOf(bottom.x + half, bottom.y + height.toDouble(), bottom.z + half))
        }

        /** The box of a player standing at [feet]. */
        fun player(feet: Vec3) = of(feet, PLAYER_WIDTH, PLAYER_HEIGHT)
    }
}

/** This box of a block's collision shape, placed at [pos] in the world. */
private fun CollisionBox.at(pos: BlockPos) = Box(
    doubleArrayOf(pos.x + minX, pos.y + minY, pos.z + minZ),
    doubleArrayOf(pos.x + maxX, pos.y + maxY, pos.z + maxZ),
)

/**
 * The boxes of [state] that things bump into and stand on, from its own
 * corner, as the game's data has them: a fence's post and the bars to its
 * neighbours, the steps of stairs, the bowl of a hopper or cauldron. Empty
 * for what's walked through, like air, grass and cobwebs.
 *
 * Where the data doesn't say, or says wrong, Kore goes by [solidHeights]:
 * every door the data gives one shape, whichever way it faces or swings,
 * and piston heads none, which Kore pushes things with.
 */
internal fun FlatWorld.collisionOf(state: BlockState): List<CollisionBox> = collisionShapes.getOrPut(state.networkId) {
    val known = traits[state.networkId].collision.takeIf { state.networkId in traits && !state.name.endsWith("_door") && state.name != PISTON_HEAD }
    known ?: state.solidHeights()?.let { listOf(CollisionBox(0.0, it.start, 0.0, 1.0, it.endInclusive, 1.0)) }.orEmpty()
}

private const val PISTON_HEAD = "minecraft:piston_arm_collision"

/** The boxes of the block at [pos] that things bump into, in the world. */
internal fun FlatWorld.collisionAt(pos: BlockPos): List<Box> {
    if (pos.y !in MIN_Y..MAX_Y) return emptyList()
    val state = stateAt(pos) ?: return emptyList()
    return collisionOf(state).map { it.at(pos) }
}

/**
 * How far [box] can move along [axis] of the distance it wants to, [by],
 * before it meets a block's collision shape.
 */
internal fun FlatWorld.clip(box: Box, axis: Axis, by: Double): Double {
    if (by == 0.0) return 0.0
    val a = axis.ordinal
    val reach = Box(box.min.copyOf().also { it[a] += minOf(by, 0.0) }, box.max.copyOf().also { it[a] += maxOf(by, 0.0) })
    var allowed = by
    // A fence or wall reaches half a block above its own space, so the blocks below the reach count too.
    for (x in blocksAcross(reach, 0)) for (y in floor(reach.min[1]).toInt() - 1..floor(reach.max[1] - TOUCHING).toInt()) for (z in blocksAcross(reach, 2)) {
        for (block in collisionAt(BlockPos(x, y, z))) {
            // Only a block the box overlaps on the other two axes is in the way.
            if ((0..2).any { it != a && (box.max[it] <= block.min[it] + TOUCHING || box.min[it] >= block.max[it] - TOUCHING) }) continue
            if (by > 0 && box.max[a] <= block.min[a] + TOUCHING) allowed = minOf(allowed, block.min[a] - box.max[a])
            if (by < 0 && box.min[a] >= block.max[a] - TOUCHING) allowed = maxOf(allowed, block.max[a] - box.min[a])
        }
    }
    // Rounding can leave the box a hair inside a block, which would move it back out the way it came: it stays put instead.
    // A hair of a gap the way it's going it crosses, so it comes to rest on what it meets, rather than hovering just short of it.
    return if (allowed * by < 0) 0.0 else allowed
}

private fun blocksAcross(box: Box, axis: Int) = floor(box.min[axis]).toInt()..floor(box.max[axis] - TOUCHING).toInt()

/** Where [box] ended up moving, and which ways something stopped it. */
internal class Moved(val box: Box, val stoppedX: Boolean, val stoppedY: Boolean, val stoppedZ: Boolean)

/**
 * Moves [box] by [vx], [vy] and [vz], as far as blocks let it, as the game
 * moves what falls and slides: up or down first, then across, one way at
 * a time, so something sliding along a wall keeps going along it.
 */
internal fun FlatWorld.move(box: Box, vx: Double, vy: Double, vz: Double): Moved {
    val dy = clip(box, Axis.Y, vy)
    var moved = box.shifted(Axis.Y, dy)
    val dx = clip(moved, Axis.X, vx)
    moved = moved.shifted(Axis.X, dx)
    val dz = clip(moved, Axis.Z, vz)
    moved = moved.shifted(Axis.Z, dz)
    return Moved(moved, dx != vx, dy != vy, dz != vz)
}

/**
 * How slippery the block under [box] is, which slows it sliding along: as
 * most blocks are, or ice less, slime and honey more. It's the block half a
 * block under the middle of its bottom, as in the game: under a carpet,
 * what the carpet lies on.
 */
internal fun FlatWorld.frictionUnder(box: Box): Double {
    val pos = BlockPos(floor((box.min[0] + box.max[0]) / 2).toInt(), floor(box.min[1] - SLIDES_ON_BELOW).toInt(), floor((box.min[2] + box.max[2]) / 2).toInt())
    if (pos.y !in MIN_Y..MAX_Y) return DEFAULT_FRICTION.toDouble()
    val id = blockAt(pos)
    return (if (id in traits) traits[id].friction else DEFAULT_FRICTION).toDouble()
}

/**
 * Where something a quarter of a block each way, an item or an orb,
 * standing at [bottom], ends up pushed [by] along [axis], as far as the
 * blocks in its way let it.
 */
internal fun FlatWorld.pushed(bottom: Vec3, axis: Axis, by: Double): Vec3 {
    val box = Box.around(bottom)
    return box.shifted(axis, clip(box, axis, by)).bottom()
}

/** This motion, but none along [axis]. */
internal fun Vec3.stoppedAlong(axis: Axis) = when (axis) {
    Axis.X -> Vec3(0f, y, z)
    Axis.Y -> Vec3(x, 0f, z)
    Axis.Z -> Vec3(x, y, 0f)
}

/**
 * Whether something [width] across and [height] tall, standing at
 * [bottom], would be clear of every block's collision shape, by the same
 * reckoning things fall by.
 */
fun FlatWorld.isClear(bottom: Vec3, width: Float, height: Float): Boolean {
    val box = Box.of(bottom, width, height)
    for (x in blocksAcross(box, 0)) for (y in floor(box.min[1]).toInt() - 1..floor(box.max[1] - TOUCHING).toInt()) for (z in blocksAcross(box, 2)) {
        if (collisionAt(BlockPos(x, y, z)).any { it.overlaps(box) }) return false
    }
    return true
}

/** Whether [x], [y] and [z] are inside a block's collision shape. */
internal fun FlatWorld.solidAt(x: Double, y: Double, z: Double): Boolean {
    val pos = BlockPos(floor(x).toInt(), floor(y).toInt(), floor(z).toInt())
    // A fence's or wall's top half reaches into the space above it.
    return listOf(pos, pos.side(Face.DOWN)).any { at ->
        collisionAt(at).any { x >= it.min[0] && x < it.max[0] && y >= it.min[1] && y < it.max[1] && z >= it.min[2] && z < it.max[2] }
    }
}

/**
 * The heights within a block that things land on and bump into, or null
 * for a block they fall through, as Kore reckons it where the game's data
 * doesn't say: whole cubes fill the block, slabs fill their half, and
 * stairs at least the half they stand on. Other blocks that hold things
 * up, like chests and carpets, do from the floor to their top. A big
 * dripleaf's leaf holds them up until it tips right over, and a hopper's
 * bowl holds them in it.
 */
internal fun BlockState.solidHeights(): ClosedFloatingPointRange<Double>? = when {
    isFullCube -> 0.0..1.0
    name == HOPPER -> 0.0..HOPPER_BOWL
    name == BIG_DRIPLEAF -> leafHeights()
    properties["minecraft:vertical_half"] == "top" -> 0.5..1.0
    properties["minecraft:vertical_half"] == "bottom" -> 0.0..0.5
    "weirdo_direction" in properties -> if (properties["upside_down_bit"] == 1.toByte()) 0.5..1.0 else 0.0..0.5
    else -> partialHeight()?.let { 0.0..it }
}

/**
 * How high the top of a block that isn't a whole cube, but holds things up
 * all the same, is, or null for one they fall through. A cauldron's is the
 * floor inside it.
 */
private fun BlockState.partialHeight(): Double? {
    val name = name.removePrefix("minecraft:")
    return PARTIAL_HEIGHTS[name] ?: PARTIAL_HEIGHT_ENDINGS.firstNotNullOfOrNull { (ending, height) -> height.takeIf { name.endsWith(ending) } }
}

/** The heights of blocks that hold things up, by their sixteenths, and of the families whose names end alike. */
private val PARTIAL_HEIGHTS = mapOf(
    "enchanting_table" to 12, "end_portal_frame" to 13, "stonecutter_block" to 9, "bed" to 9, "cake" to 8,
    "daylight_detector" to 6, "daylight_detector_inverted" to 6, "campfire" to 7, "soul_campfire" to 7,
    "powered_repeater" to 2, "unpowered_repeater" to 2, "powered_comparator" to 2, "unpowered_comparator" to 2, "cauldron" to 4, "lectern" to 15,
).mapValues { it.value / 16.0 }
private val PARTIAL_HEIGHT_ENDINGS = listOf("chest" to 14, "carpet" to 1, "anvil" to 16, "piston_arm_collision" to 16).map { (ending, sixteenths) -> ending to sixteenths / 16.0 }
