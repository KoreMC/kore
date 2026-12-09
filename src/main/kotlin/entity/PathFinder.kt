package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The game's pathfinder, as Basalt ports it: every block is classified
 * into a node type, nodes are reached by stepping up or dropping down, and
 * an A* search weighted 1.5 towards the target expands at most 140 nodes.
 * A search that runs out ends at the node that came closest.
 *
 * Walkers, swimmers and fliers each start their search their own way;
 * swimmers and fliers spread to all 18 neighbours, walkers to the 8 flat.
 */

private const val MAX_ITERATIONS = 140
/** The weight on the straight distance to the target, which makes the search greedy. */
private const val H_WEIGHT = 1.5f
/** The game's test for "a full block high". */
private const val ALMOST_ONE = 0.999_999_9f
private const val MAX_FALL = 3
/** The neighbour buffer's size, as the game's. */
private const val BUFFER = 32

/** The game's 18 neighbour offsets: the faces, the flat diagonals, then the up and down diagonals. */
private val OFFSETS = arrayOf(
    intArrayOf(0, -1, 0), intArrayOf(0, 1, 0), intArrayOf(0, 0, -1), intArrayOf(0, 0, 1), intArrayOf(-1, 0, 0), intArrayOf(1, 0, 0),
    intArrayOf(-1, 0, -1), intArrayOf(-1, 0, 1), intArrayOf(1, 0, 1), intArrayOf(1, 0, -1),
    intArrayOf(0, 1, -1), intArrayOf(-1, 1, 0), intArrayOf(0, 1, 1), intArrayOf(1, 1, 0),
    intArrayOf(0, -1, -1), intArrayOf(-1, -1, 0), intArrayOf(0, -1, 1), intArrayOf(1, -1, 0),
)
/** The two faces each diagonal needs open. */
private val DIAGONAL_PARTS = arrayOf(
    intArrayOf(0, 0), intArrayOf(0, 0), intArrayOf(0, 0), intArrayOf(0, 0), intArrayOf(0, 0), intArrayOf(0, 0),
    intArrayOf(2, 4), intArrayOf(4, 3), intArrayOf(3, 5), intArrayOf(5, 2),
    intArrayOf(1, 2), intArrayOf(1, 4), intArrayOf(1, 3), intArrayOf(1, 5),
    intArrayOf(0, 2), intArrayOf(0, 4), intArrayOf(0, 3), intArrayOf(0, 5),
)
/** The faces swimmers and fliers try, up and down first. */
private val SPREAD_FACES = intArrayOf(1, 0, 2, 3, 4, 5)
/** The faces walkers try, in order. */
private val WALK_FACES = intArrayOf(2, 5, 3, 4)

/** The game's classification of a block, worst first. Types above [BLOCKED] can be stood in. */
enum class NodeType {
    STAIRS, HONEY, AVOID, HURTS_STANDING, FENCE, LAVA, AVOIDED_WATER,
    BLOCKED,
    BREAKABLE, OPEN,
    /** Shallow water, lava walkers' lava, powder snow. */
    WALKABLE,
    CLIMBABLE,
    /** Water with no solid floor, which swimmers move through. */
    WATER,
    AIR_OVER_WATER, AIR, DOOR, UNSET,
}

/** One block of a path, and what kind of node it is. */
data class PathPoint(val x: Int, val y: Int, val z: Int, val node: NodeType) {
    fun at(x: Int, y: Int, z: Int) = this.x == x && this.y == y && this.z == z
}

/** A path found: its blocks, and whether it reaches the target or only comes closest. */
data class Path(val points: List<PathPoint>, val complete: Boolean)

/** `minecraft:preferred_path`: what walking on each listed block costs, and on any other, a jump, and how far it may drop. */
data class PreferredPath(val defaultCost: Float, val jumpCost: Float, val maxFall: Int, val costs: List<Pair<Float, List<String>>>) {
    fun costOn(block: BlockFacts?): Float? = block?.let { b -> costs.firstOrNull { (_, names) -> b.name in names }?.first }

    companion object {
        fun parse(value: JsonElement?): PreferredPath? {
            val obj = value?.obj ?: return null
            val costs = obj["preferred_path_blocks"].objects().map { entry -> entry["cost"].float(0f) to entry["blocks"].strings().map(::namespaced) }
            return PreferredPath(obj["default_block_cost"].float(0f), obj["jump_cost"].float(0f), obj["max_fall_blocks"].int(MAX_FALL), costs)
        }
    }
}

/** The mob a search is for. */
data class PathSettings(
    val low: FloatArray,
    val high: FloatArray,
    val width: Float,
    val height: Float,
    val position: FloatArray,
    /** The highest step or jump it makes. */
    val stepHeight: Float,
    val inWater: Boolean,
    val swim: Boolean = false,
    val walk: Boolean = true,
    val fly: Boolean = false,
    val flags: Int,
    /** Its follow range: nodes this far from the target aren't opened. */
    val range: Float,
    val preferred: PreferredPath? = null,
    /** `can_path_from_air`: a swimmer out of the water searches as one in it. */
    val fromAir: Boolean = false,
)

private class PathNode(val x: Int, val y: Int, val z: Int, var node: NodeType) {
    var heap = -1
    var g = 0f
    var key = 0f
    var cost = 0f
    var extra = 0f
    var h = 0f
    var parent = -1
    var closed = false
}

private fun key(x: Int, y: Int, z: Int): Long = (x.toLong() and 0x3FFFFFF shl 38) or (z.toLong() and 0x3FFFFFF shl 12) or (y.toLong() and 0xFFF)

private fun ceil(v: Float): Int {
    val i = v.toInt()
    return if (i.toFloat() < v) i + 1 else i
}

/** The game's edge length: 1 for a face, else the square root of the squared step. */
private fun stepLength(d2: Long) = if (d2 == 1L) 1f else sqrt(d2.toFloat())

private val NO_BOX = FloatArray(6)

/** The pathfinder. One serves many searches; it keeps nothing from one to the next. */
class PathFinder(private val terrain: Terrain) {
    private lateinit var s: PathSettings
    private var flags = 0
    private var sizeX = 1
    private var sizeY = 1
    private var range2 = 0L
    private var stepUp = 0f
    private var target = 0
    private val nodes = ArrayList<PathNode>()
    private val index = HashMap<Long, Int>()
    private val heap = ArrayList<Int>()
    private val buffer = ArrayList<Int>()
    /** Searches run, which a level can budget. */
    var searches = 0
        private set

    private fun info(x: Int, y: Int, z: Int): BlockFacts = if (y < terrain.bottom || y >= terrain.top) BlockFacts.AIR else terrain.block(x, y, z) ?: BlockFacts.UNLOADED

    private fun liquid(x: Int, y: Int, z: Int): Fluid? = terrain.fluid(x, y, z)?.fluid

    /** The block's collision outline in the world. */
    private fun collision(x: Int, y: Int, z: Int): Bounds {
        val o = info(x, y, z).outline
        return floatArrayOf(o[0] + x, o[1] + y, o[2] + z, o[3] + x, o[4] + y, o[5] + z)
    }

    /** The box the pathfinder sees: open trapdoors and doors have none. */
    private fun pathBox(x: Int, y: Int, z: Int): Bounds {
        val info = info(x, y, z)
        if (info.trapdoor && info.open || info.door) return NO_BOX
        return collision(x, y, z)
    }

    private fun stepBox(x: Int, y: Int, z: Int): Bounds = if (info(x, y, z).door) NO_BOX else collision(x, y, z)

    private fun reset(settings: PathSettings) {
        s = settings
        nodes.clear()
        index.clear()
        heap.clear()
        buffer.clear()
        flags = settings.flags
        range2 = (settings.range * settings.range).toLong()
        sizeX = floorOf(settings.width + 1f)
        sizeY = floorOf(settings.height + 1f)
        searches++
    }

    private fun nodeIndex(x: Int, y: Int, z: Int) = index[key(x, y, z)]

    /** The node at a position, made with the type or given it. */
    private fun nodeAt(x: Int, y: Int, z: Int, node: NodeType): Int {
        nodeIndex(x, y, z)?.let {
            nodes[it].node = node
            return it
        }
        nodes.add(PathNode(x, y, z, node))
        index[key(x, y, z)] = nodes.size - 1
        return nodes.size - 1
    }

    /** The blocks to walk through to the middle of a block. */
    fun pathToBlock(settings: PathSettings, x: Int, y: Int, z: Int) = find(settings, floatArrayOf(x + 0.5f, y + 0.05f, z + 0.5f))

    /** The blocks to walk through to a point, such as a mob's feet, or null where there's nowhere better to go than where it is. */
    fun find(settings: PathSettings, target: FloatArray): Path? {
        reset(settings)
        return when {
            settings.fly -> findFlying(target)
            settings.swim && (settings.inWater || settings.fromAir) -> findSwimming(target)
            settings.walk -> findWalking(target)
            else -> null
        }
    }

    /** The swimmer's search, as Basalt's find_swimming: from the block at its feet, or out of the water the water below them, to the target's block. */
    private fun findSwimming(target: FloatArray): Path? {
        var y = floorOf(s.low[1])
        val (cx, cy, cz) = Triple(floorOf(s.position[0]), floorOf(s.position[1]), floorOf(s.position[2]))
        if (liquid(cx, cy, cz) != Fluid.WATER) {
            var m = liquid(cx, y, cz)
            while (y > terrain.bottom && m == null && info(cx, y, cz).isAir) {
                y--
                m = liquid(cx, y, cz)
            }
            if (m != Fluid.WATER) y++
        }
        val start = intArrayOf(floorOf(s.low[0]), floorOf(y + 0.5f), floorOf(s.low[2]))
        val half = s.width * 0.5f
        val end = intArrayOf(floorOf(target[0] - half), floorOf(target[1] + 0.5f), floorOf(target[2] - half))
        val st = classify(start[0], start[1], start[2], start[0], start[1], start[2], false)
        val et = classify(end[0], end[1], end[2], end[0], end[1], end[2], false)
        val from = nodeAt(start[0], start[1], start[2], st)
        return search(from, nodeAt(end[0], end[1], end[2], et))
    }

    /**
     * The flier's search, as Basalt's find_flying: from the block at its
     * feet, raised out of the water or lava it paths over, then a block
     * toward whichever of the blocks over and under it alone is solid, to
     * the target's block, both as air.
     */
    private fun findFlying(target: FloatArray): Path? {
        val x = floorOf(s.position[0])
        val z = floorOf(s.position[2])
        var y = floorOf(s.low[1])
        if (s.inWater && flags and PathFlags.PATH_OVER_WATER != 0) {
            while (y < terrain.top && liquid(x, y, z) == Fluid.WATER) y++
        } else if (s.fromAir && flags and PathFlags.PATH_OVER_LAVA != 0) {
            while (y < terrain.top && info(x, y, z).fluid == Fluid.LAVA) y++
        } else {
            y = floorOf(s.low[1] + 0.5f)
        }
        val under = info(x, y - 1, z).solid
        val over = info(x, y + 1, z).solid
        if (under && !over) y++ else if (!under && over) y--
        val start = nearestPathable(x, y, z) ?: return null
        val half = s.width * 0.5f
        val end = intArrayOf(floorOf(target[0] - half), floorOf(target[1] + 0.5f), floorOf(target[2] - half))
        val from = nodeAt(start[0], start[1], start[2], NodeType.AIR)
        return search(from, nodeAt(end[0], end[1], end[2], NodeType.AIR))
    }

    /** What kind of node a block is to a mob there, seen from [from]: for tests and goals that ask. */
    fun nodeType(settings: PathSettings, from: IntArray, at: IntArray): NodeType {
        reset(settings)
        return isFree(from[0], from[1], from[2], at[0], at[1], at[2], 1, 1, canJump = true)
    }

    private fun findWalking(target: FloatArray): Path? {
        var y = floorOf(s.low[1])
        val x = floorOf(s.position[0])
        val z = floorOf(s.position[2])
        if (flags and PathFlags.PATH_OVER_WATER != 0 && s.inWater) {
            while (y < terrain.top && liquid(x, y, z) == Fluid.WATER) y++
            flags = flags and PathFlags.AVOID_WATER.inv()
        }
        val (sx, sz) = if (s.width <= 1f) (s.low[0] + (s.high[0] - s.low[0]) * 0.5f) to (s.low[2] + (s.high[2] - s.low[2]) * 0.5f) else s.low[0] to s.low[2]
        val start = nearestPathable(floorOf(sx), y, floorOf(sz)) ?: return null
        val end = walkTarget(target)
        return search(nodeAt(start[0], start[1], start[2], NodeType.WALKABLE), end)
    }

    /** The target node: the block itself when there's ground under it, else ground under the mob's footprint there, else the first ground below. */
    private fun walkTarget(target: FloatArray): Int {
        val x = floorOf(target[0])
        var y = floorOf(target[1] + 0.5f)
        val z = floorOf(target[2])
        if (!info(x, y - 1, z).isAir) return nodeAt(x, y, z, NodeType.WALKABLE)
        val half = s.width * 0.5f
        val (x0, x1) = floorOf(target[0] - half) to floorOf(target[0] + half)
        val (z0, z1) = floorOf(target[2] - half) to floorOf(target[2] + half)
        for (fx in min(x0, x1)..max(x0, x1)) for (fz in min(z0, z1)..max(z0, z1)) {
            if (!info(fx, y - 1, fz).isAir) return nodeAt(fx, y, fz, NodeType.WALKABLE)
        }
        while (y > terrain.bottom && info(x, y - 1, z).isAir) y--
        return nodeAt(x, y, z, NodeType.WALKABLE)
    }

    private fun distToMob(x: Int, y: Int, z: Int): Float {
        val dx = x + 0.5f - s.position[0]
        val dz = z + 0.5f - s.position[2]
        val dy = y - s.position[1]
        return dz * dz + (dx * dx + dy * dy)
    }

    /** The start itself when it's free, else a free block by it. */
    private fun nearestPathable(x: Int, y: Int, z: Int): IntArray? {
        val node = isFree(x, y, z, x, y, z, sizeX, sizeY, canJump = false)
        if (node > NodeType.BLOCKED) return intArrayOf(x, y, z)
        if (node == NodeType.STAIRS && isFree(x, y + 1, z, x, y + 1, z, sizeX, sizeY, canJump = false) >= NodeType.OPEN) return intArrayOf(x, y + 1, z)
        val fy = floorOf(s.low[1])
        val (x0, x1) = floorOf(s.low[0]) to floorOf(s.high[0])
        val (z0, z1) = floorOf(s.low[2]) to floorOf(s.high[2])
        for ((cx, cz) in listOf(x0 to z0, x0 to z1, x1 to z1, x1 to z0)) {
            if (isFree(cx, fy, cz, cx, fy, cz, sizeX, sizeY, canJump = false) >= NodeType.OPEN) return intArrayOf(cx, fy, cz)
        }
        var best: IntArray? = null
        var bestD2 = Float.MAX_VALUE
        for ((dx, dz) in listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0)) {
            if (isFree(x, y, z, x + dx, y, z + dz, sizeX, sizeY, canJump = false) >= NodeType.OPEN) {
                val d2 = distToMob(x + dx, y, z + dz)
                if (bestD2 > d2) {
                    bestD2 = d2
                    best = intArrayOf(x + dx, y, z + dz)
                }
            }
        }
        return best
    }

    /** The floor and ceiling around a block for a mob of the search's height. */
    private fun ceilingAt(x: Int, y: Int, z: Int): Float {
        val n = ceil(s.height)
        val path = pathBox(x, y, z)
        if (hasVolume(path)) {
            val c = collision(x, y, z)
            if (hasVolume(c) && abs(c[4] - c[1]) < ALMOST_ONE && abs(c[4] - y) > ALMOST_ONE) return path[1]
        }
        for (i in 1..n) {
            val b = pathBox(x, y + i, z)
            if (hasVolume(b)) return b[1]
        }
        return Float.MAX_VALUE
    }

    private fun floorAt(x: Int, y: Int, z: Int): Float {
        val n = ceil(s.height)
        val path = pathBox(x, y, z)
        if (hasVolume(path)) {
            val c = collision(x, y, z)
            if (!hasVolume(c) || abs(c[4] - c[1]) >= ALMOST_ONE || abs(c[4] - y) <= ALMOST_ONE) return path[4]
        }
        for (i in 1..n) {
            val b = pathBox(x, y - i, z)
            if (hasVolume(b)) return b[4]
        }
        return -Float.MAX_VALUE
    }

    /** A block lower than a full one next to the mob decides by the space above it; null when it isn't partial. */
    private fun partial(x: Int, y: Int, z: Int, fx: Int, fy: Int, fz: Int): NodeType? {
        if (abs(x - fx) > 1 || abs(z - fz) > 1) return null
        val b = collision(x, y, z)
        if (abs(b[1] - b[4]) >= 1f) return null
        var step = 0f
        if (x == fx && z == fz) {
            if (y != fy) {
                val floor = floorAt(fx, fy, fz)
                val ceiling = ceilingAt(fx, fy, fz)
                if (floor > y || y > ceiling) return NodeType.BLOCKED
            }
        } else {
            val (aFloor, aCeiling) = floorAt(x, y, z) to ceilingAt(x, y, z)
            val (cFloor, cCeiling) = floorAt(fx, fy, fz) to ceilingAt(fx, fy, fz)
            if (s.height > min(aCeiling, cCeiling) - max(aFloor, cFloor)) return NodeType.BLOCKED
            step = aFloor - cFloor
        }
        if (!hasVolume(b) || abs(b[4] - b[1]) >= ALMOST_ONE) return null
        val dy = y - fy
        val high = abs(b[4] - y) > ALMOST_ONE
        return if (dy >= 0 && high || dy <= 0 && !high || s.stepHeight >= step) NodeType.OPEN else NodeType.BLOCKED
    }

    /** The hurt check: a campfire only when lit. */
    private fun hurts(info: BlockFacts) = !info.campfire || !info.extinguished

    /** The block itself, or one a block higher in the square of radius [r] around it, with a property. */
    private fun propertyNear(x: Int, y: Int, z: Int, r: Int, hurtCheck: Boolean, has: (BlockFacts) -> Boolean): Boolean {
        val own = info(x, y, z)
        if (has(own)) return !hurtCheck || hurts(own)
        if (r == 0) return false
        for (nx in x - r..x + r) for (nz in z - r..z + r) {
            if (nx == x && nz == z) continue
            val info = info(nx, y + 1, nz)
            if (has(info)) return !hurtCheck || hurts(info)
        }
        return false
    }

    /** The node type of the block at a position, reached from [fx], [fy], [fz]. */
    private fun classify(fx: Int, fy: Int, fz: Int, x: Int, y: Int, z: Int, canJump: Boolean): NodeType {
        val info = info(x, y, z)
        if (info.magma || info.campfire && !info.extinguished) return NodeType.HURTS_STANDING
        val height = ceil(s.height)
        partial(x, y, z, fx, fy, fz)?.let { return it }
        if (info.isAir) {
            if (s.fly) {
                // A flier's air is air only over nothing reaching up into it.
                val b = pathBox(x, y - 1, z)
                if (hasVolume(b) && b[4] > y + 0.0001f) return NodeType.BLOCKED
                if (flags and PathFlags.AVOID_DAMAGE != 0 && propertyNear(x, y, z, height, true) { it.hurts }) return NodeType.BLOCKED
                return NodeType.AIR
            }
            if (s.swim && flags and PathFlags.CAN_BREACH != 0 && liquid(x, y, z) == Fluid.WATER) return NodeType.AIR_OVER_WATER
            return NodeType.OPEN
        }
        if (liquid(x, y, z) == Fluid.WATER && !info.solid) {
            if (s.swim) return if (info(x, y - 1, z).solid) NodeType.WALKABLE else NodeType.WATER
            if (flags and PathFlags.PATH_OVER_WATER != 0) {
                if (flags and PathFlags.AVOID_WATER != 0 && !s.inWater) return NodeType.AVOIDED_WATER
                return NodeType.OPEN
            } else if (flags and PathFlags.AMPHIBIOUS != 0) {
                if (!info(x, y - 1, z).solid) return NodeType.OPEN
            } else {
                if (flags and PathFlags.AVOID_WATER != 0 && liquid(fx, fy, fz) != Fluid.WATER) return NodeType.AVOIDED_WATER
                if (!info.pathable && !info(x, y - 1, z).solid) return NodeType.AVOIDED_WATER
            }
        }
        if (info.pathable) return if (canJump && info.slab) NodeType.BLOCKED else NodeType.OPEN
        if (propertyNear(x, y, z, height - 1, false) { it.hurtsOnContact }) return NodeType.AVOID
        if (flags and PathFlags.AVOID_DAMAGE != 0 && propertyNear(x, y, z, height, true) { it.hurts }) return NodeType.BLOCKED
        if (info.honey) return NodeType.HONEY
        if (flags and PathFlags.AVOID_PORTALS != 0 && info.portal) return NodeType.BLOCKED
        if (flags and PathFlags.CAN_OPEN_DOORS != 0 && info.door) return NodeType.OPEN
        if (flags and PathFlags.CAN_PASS_DOORS == 0 && info.door) return NodeType.BLOCKED
        if (x != fx || y != fy || z != fz) {
            val from = info(fx, fy, fz)
            if (!from.isAir && from.door) {
                val pass = info.door && if (from.ironDoor) flags and PathFlags.CAN_OPEN_IRON_DOORS != 0 else flags and PathFlags.CAN_OPEN_DOORS != 0
                if (!pass && !from.pathable) return NodeType.BLOCKED
            }
        }
        if (info.hurtsOnContact) return NodeType.AVOID
        if (info.fence) return NodeType.FENCE
        if (info.stairs) return NodeType.STAIRS
        if (info.fenceGate) return if (info.open) NodeType.OPEN else NodeType.FENCE
        if (info.fluid == Fluid.LAVA) return if (info(fx, fy, fz).fluid == Fluid.LAVA) NodeType.OPEN else NodeType.LAVA
        if (y < terrain.bottom) return NodeType.BLOCKED
        if (info.powderSnow) return NodeType.WALKABLE
        return NodeType.BLOCKED
    }

    /** The worst node type over the mob's box at a position, blocks only partly passable turning it into [NodeType.WALKABLE]. */
    private fun isFree(fx: Int, fy: Int, fz: Int, x: Int, y: Int, z: Int, sizeXZ: Int, sizeY: Int, canJump: Boolean): NodeType {
        var worst = NodeType.UNSET
        var special = false
        for (bx in x until x + sizeXZ) for (bz in z until z + sizeXZ) for (by in y until y + sizeY) {
            val info = info(bx, by, bz)
            val seen = when {
                info.hurtsOnContact -> false
                flags and PathFlags.AVOID_WATER != 0 -> special
                info.fluid == Fluid.WATER -> true
                else -> special
            }
            special = if (flags and PathFlags.AVOID_PORTALS != 0) seen else seen || info.portal
            val node = classify(fx + bx - x, fy + by - y, fz + bz - z, bx, by, bz, canJump)
            if (node <= NodeType.BLOCKED) return node
            if (node < worst) worst = node
        }
        return if (special) NodeType.WALKABLE else worst
    }

    /** What standing in a node costs. */
    private fun malus(node: NodeType, x: Int, y: Int, z: Int): Float = when {
        node == NodeType.BLOCKED -> -1f
        node == NodeType.LAVA && flags and PathFlags.PATH_OVER_LAVA != 0 -> if (flags and PathFlags.WALK_IN_LAVA != 0) 0f else 1f
        node == NodeType.LAVA -> -1f
        (node == NodeType.OPEN || node == NodeType.WALKABLE) && s.fly && !info(x, y, z).isAir -> 1f
        else -> s.preferred?.costOn(info(x, y - 1, z))
            ?: if (node == NodeType.CLIMBABLE || info(x, y, z).powderSnow) 1f else s.preferred?.defaultCost ?: 0f
    }

    /** Adds the node's cost, and `preferred_path`'s jump cost for a step up or down that isn't on stairs. */
    private fun finish(i: Int, fx: Int, fy: Int, fz: Int): Int {
        val n = nodes[i]
        n.cost += malus(n.node, n.x, n.y, n.z)
        n.extra = 0f
        val jump = s.preferred?.jumpCost ?: 0f
        if (jump > 0f && n.y != fy) {
            val stair = if (n.y > fy) info(n.x, n.y - 1, n.z) else info(fx, fy - 1, fz)
            if (!stair.stairs) n.extra = jump
        }
        return i
    }

    /** The node a mob at one block reaches by moving to the next, stepping up at most [stepUp] or dropping down. */
    private fun getNode(fx: Int, fy: Int, fz: Int, x: Int, y: Int, z: Int, stepUp: Float): Int? {
        val node = isFree(fx, fy, fz, x, y, z, sizeX, sizeY, canJump = false)
        if (s.fly) {
            if (node != NodeType.OPEN && node != NodeType.WALKABLE && node != NodeType.AIR) return null
            if (flags and PathFlags.AVOID_DAMAGE != 0 && propertyNear(x, y, z, ceil(s.height), true) { it.hurts }) return null
            // BDS adds the node's cost here and again as it finishes it.
            val i = nodeAt(x, y, z, node)
            nodes[i].cost += malus(node, x, y, z)
            return finish(i, fx, fy, fz)
        }
        if (node == NodeType.BREAKABLE || node == NodeType.WALKABLE) return finish(nodeAt(x, y, z, node), fx, fy, fz)
        val i = if (node >= NodeType.OPEN) nodeAt(x, y, z, node) else {
            if (stepUp <= 0f) return null
            val standing = info(fx, fy, fz)
            // A honey block isn't stepped up from.
            if (standing.honey) return null
            stepUpNode(fx, fy, fz, x, z, stepBox(fx, fy, fz), stepUp) ?: return null
        }
        return drop(i, fx, fy, fz)
    }

    private fun stepUpNode(fx: Int, fy: Int, fz: Int, x: Int, z: Int, b: Bounds, stepUp: Float): Int? {
        val top = if (hasVolume(b)) b[4] else fy.toFloat()
        val target = stepUp + top
        val y = floorOf(target)
        for (bx in x until x + sizeX) for (bz in z until z + sizeX) {
            val q = stepBox(bx, y, bz)
            val level = if (hasVolume(q)) q[4] else y.toFloat()
            val u = stepBox(bx, y - 1, bz)
            val h = if (hasVolume(u)) max(u[4], level) else max((y - 1).toFloat(), level)
            if (h > target) return null
        }
        val node = isFree(fx, fy, fz, x, y, z, sizeX, sizeY, canJump = true)
        val doorOk = node == NodeType.DOOR && flags and PathFlags.CAN_OPEN_DOORS != 0 && flags and PathFlags.CAN_PASS_DOORS != 0
        val amphibious = flags and PathFlags.AMPHIBIOUS != 0 && node == NodeType.WALKABLE
        return if (node == NodeType.BREAKABLE || node == NodeType.OPEN || node == NodeType.CLIMBABLE || amphibious || doorOk) nodeAt(x, y, z, node) else null
    }

    /** Lets a node with nothing under it fall to the ground below, at most three blocks. */
    private fun drop(start: Int, fx: Int, fy: Int, fz: Int): Int {
        var i = start
        val height = ceil(s.height)
        nodes[i].let { n ->
            if (n.node >= NodeType.OPEN) {
                val b = collision(n.x, n.y, n.z)
                if (hasVolume(b) && abs(b[4] - b[1]) < ALMOST_ONE) return finish(i, fx, fy, fz)
            }
            if (n.y <= terrain.bottom) return finish(i, fx, fy, fz)
        }
        val x = nodes[i].x
        val z = nodes[i].z
        var y = nodes[i].y
        var fell = -1
        while (true) {
            val node = isFree(fx, fy, fz, x, y - 1, z, sizeX, sizeY, canJump = false)
            if (node == NodeType.HONEY) {
                nodes[i].cost += 1f
                return finish(i, fx, fy, fz)
            }
            if (node == NodeType.AVOID || node == NodeType.AVOIDED_WATER && flags and PathFlags.AVOID_WATER != 0) return finish(nodeAt(x, y - 1, z, NodeType.BLOCKED), fx, fy, fz)
            if (flags and PathFlags.AVOID_DAMAGE != 0 && propertyNear(x, y - 1, z, height, true) { it.hurts }) {
                return finish(if (node == NodeType.LAVA) nodeAt(x, y, z, NodeType.LAVA) else nodeAt(x, y - 1, z, NodeType.BLOCKED), fx, fy, fz)
            }
            if (node == NodeType.HURTS_STANDING) return finish(nodeAt(x, y - 1, z, NodeType.BLOCKED), fx, fy, fz)
            if (s.swim && (node == NodeType.WALKABLE && liquid(x, y - 1, z) == Fluid.WATER || node == NodeType.WATER)) return finish(nodeAt(x, y - 1, z, node), fx, fy, fz)
            if (node < NodeType.OPEN) {
                if (node == NodeType.LAVA) i = nodeAt(x, y, z, NodeType.LAVA)
                return finish(i, fx, fy, fz)
            }
            val b = collision(x, y - 1, z)
            if (hasVolume(b) && abs(b[4] - b[1]) < ALMOST_ONE) return finish(nodeAt(x, y - 1, z, node), fx, fy, fz)
            if (node != NodeType.OPEN || s.fly) return finish(i, fx, fy, fz)
            fell++
            if (fell >= (s.preferred?.maxFall ?: MAX_FALL)) return finish(nodeAt(x, y - 1, z, NodeType.BLOCKED), fx, fy, fz)
            y--
            if (y > terrain.bottom) i = nodeAt(x, y, z, NodeType.OPEN)
            if (y <= terrain.bottom) return finish(i, fx, fy, fz)
        }
    }

    private fun dist2(a: PathNode, x: Int, y: Int, z: Int): Long {
        val dx = (a.x - x).toLong()
        val dy = (a.y - y).toLong()
        val dz = (a.z - z).toLong()
        return dx * dx + dy * dy + dz * dz
    }

    /** Whether the neighbour of [current] at an offset may be made. */
    private fun mayOpen(current: Int, offset: IntArray): Boolean {
        val c = nodes[current]
        val (x, y, z) = Triple(c.x + offset[0], c.y + offset[1], c.z + offset[2])
        val d2 = dist2(nodes[target], x, y, z)
        val i = nodeIndex(x, y, z) ?: return d2 < range2
        val n = nodes[i]
        if (n.closed) return false
        if (d2 >= range2) {
            n.closed = true
            return false
        }
        val g = stepLength(dist2(c, x, y, z)) + c.g
        return !(n.heap >= 0 && n.g <= g)
    }

    /** Puts a candidate in the neighbour buffer. False once the buffer is full. */
    private fun candidate(i: Int): Boolean {
        val n = nodes[i]
        if (n.closed) return buffer.size < BUFFER
        if (dist2(nodes[target], n.x, n.y, n.z) >= range2) {
            n.closed = true
            return buffer.size < BUFFER
        }
        buffer.add(i)
        return buffer.size < BUFFER
    }

    /** A node's neighbours: a swimmer's in water or lava, a flier's, then a walker's, while the buffer has room. */
    private fun neighbours(current: Int, mask: Int) {
        val c = nodes[current]
        if (s.swim && (info(c.x, c.y, c.z).fluid == Fluid.LAVA || liquid(c.x, c.y, c.z) == Fluid.WATER) && !spread(current, mask, fly = false)) return
        if (s.fly && buffer.size < BUFFER && !spread(current, mask, fly = true)) return
        if (s.walk && buffer.size < BUFFER) walkNeighbours(current, mask)
    }

    /**
     * A swimmer's or a flier's neighbours, as Basalt's spread: the faces, up
     * and down first, then the diagonals whose two faces gave nodes no higher
     * than it. False once the buffer is full.
     */
    private fun spread(current: Int, mask: Int, fly: Boolean): Boolean {
        val c = nodes[current]
        val parent = c.parent
        val got = IntArray(6) { -1 }
        for (face in SPREAD_FACES) {
            if (mask and (1 shl face) == 0) continue
            val o = OFFSETS[face]
            val next = spreadNode(c.x, c.y, c.z, c.x + o[0], c.y + o[1], c.z + o[2], fly) ?: continue
            if (next == parent) continue
            got[face] = next
            if (nodes[next].cost >= 0f && !candidate(next)) return false
        }
        for (diagonal in 6 until OFFSETS.size) {
            if (mask and (1 shl diagonal) == 0) continue
            val (a, b) = DIAGONAL_PARTS[diagonal].let { it[0] to it[1] }
            fun lowEnough(side: Int) = side >= 0 && nodes[side].let { it.y <= c.y && (it.y != c.y || it.cost >= 0f) }
            if (!lowEnough(got[a]) || !lowEnough(got[b])) continue
            val o = OFFSETS[diagonal]
            val next = spreadNode(c.x, c.y, c.z, c.x + o[0], c.y + o[1], c.z + o[2], fly) ?: continue
            if (nodes[next].cost >= 0f && !candidate(next)) return false
        }
        return true
    }

    private fun spreadNode(fx: Int, fy: Int, fz: Int, x: Int, y: Int, z: Int, fly: Boolean): Int? =
        if (fly) getNode(fx, fy, fz, x, y, z, 0f) else waterNode(fx, fy, fz, x, y, z)

    /** The node a swimmer reaches, water over the whole of its box there, as the game's _getWaterNode; no cost is added. */
    private fun waterNode(fx: Int, fy: Int, fz: Int, x: Int, y: Int, z: Int): Int? {
        val breach = flags and PathFlags.CAN_BREACH != 0
        if (breach && info(x, y, z).isAir && liquid(x, y - 1, z) == Fluid.WATER) return nodeAt(x, y, z, NodeType.AIR_OVER_WATER)
        for (bx in x until x + sizeX) for (bz in z until z + sizeX) for (by in y until y + sizeY) {
            if (partial(bx, by, bz, fx + bx - x, fy + by - y, fz + bz - z) != null) return null
            if (breach && by > y && info(bx, by, bz).isAir) continue
            if (liquid(bx, by, bz) != Fluid.WATER) return null
        }
        return nodeAt(x, y, z, if (info(x, y - 1, z).solid) NodeType.WALKABLE else NodeType.WATER)
    }

    private fun walkNeighbours(current: Int, mask: Int) {
        val c = nodes[current]
        val parent = c.parent
        val above = isFree(c.x, c.y, c.z, c.x, c.y + 1, c.z, sizeX, sizeY, canJump = false)
        val amphibious = flags and PathFlags.AMPHIBIOUS != 0 && above == NodeType.WALKABLE
        stepUp = if (flags and PathFlags.CAN_JUMP != 0 && (above == NodeType.OPEN || above == NodeType.CLIMBABLE || amphibious)) s.stepHeight else 0f
        val got = IntArray(6) { -1 }
        for (face in WALK_FACES) {
            if (mask and (1 shl face) == 0) continue
            val o = OFFSETS[face]
            val next = getNode(c.x, c.y, c.z, c.x + o[0], c.y + o[1], c.z + o[2], stepUp) ?: continue
            if (next == parent) continue
            got[face] = next
            if (nodes[next].cost >= 0f && !candidate(next)) return
        }
        for (diagonal in 6..9) {
            if (mask and (1 shl diagonal) == 0) continue
            val (a, b) = DIAGONAL_PARTS[diagonal].let { it[0] to it[1] }
            fun lowEnough(side: Int) = side >= 0 && nodes[side].let { it.y <= c.y && (it.y != c.y || it.cost >= 0f) }
            if (!lowEnough(got[a]) || !lowEnough(got[b])) continue
            val o = OFFSETS[diagonal]
            val next = getNode(c.x, c.y, c.z, c.x + o[0], c.y + o[1], c.z + o[2], stepUp) ?: continue
            if (nodes[next].cost >= 0f && !candidate(next)) return
        }
    }

    private fun heuristic(t: PathNode, x: Int, y: Int, z: Int): Float {
        val dx = (t.x - x).toFloat()
        val dy = (t.y - y).toFloat()
        val dz = (t.z - z).toFloat()
        return sqrt(dz * dz + (dx * dx + dy * dy)) * H_WEIGHT
    }

    /** Updates the costs of the buffered neighbours. */
    private fun relax(current: Int) {
        val t = nodes[target]
        val c = nodes[current]
        for (i in buffer) {
            val n = nodes[i]
            val g = (stepLength(dist2(c, n.x, n.y, n.z)) + c.g + n.cost) + n.extra
            if (n.heap < 0) {
                n.parent = current
                n.g = g
                n.h = heuristic(t, n.x, n.y, n.z)
                n.key = n.cost + n.h + g
                heapPush(i)
            } else if (n.g > g) {
                n.parent = current
                n.g = g
                val old = n.key
                n.key = n.cost + n.h + g
                heapChanged(i, old)
            }
        }
    }

    /** The A* loop; null when there's nowhere better to go than the start. */
    private fun search(start: Int, target: Int): Path? {
        this.target = target
        val t = nodes[target]
        nodes[start].let {
            it.g = 0f
            it.h = heuristic(t, it.x, it.y, it.z)
            it.key = it.h
        }
        heap.clear()
        heapPush(start)
        var closest = start
        var iteration = 0
        while (true) {
            val current = heapPop()
            val c = nodes[current]
            if (c.x == t.x && c.y == t.y && c.z == t.z) return Path(reconstruct(current), complete = true)
            if (nodes[closest].h > c.h) closest = current
            c.closed = true
            var mask = 0
            val walkerOnly = s.walk && !s.swim && !s.fly
            for (i in (if (walkerOnly) 2 until 10 else OFFSETS.indices)) if (mayOpen(current, OFFSETS[i])) mask = mask or (1 shl i)
            buffer.clear()
            neighbours(current, mask)
            relax(current)
            if (heap.isEmpty() || iteration >= MAX_ITERATIONS - 1) break
            iteration++
        }
        if (closest == start) return null
        return Path(reconstruct(closest), complete = false)
    }

    private fun reconstruct(last: Int): List<PathPoint> {
        val out = ArrayList<PathPoint>()
        var at = last
        while (at >= 0) {
            val n = nodes[at]
            out.add(PathPoint(n.x, n.y, n.z, n.node))
            at = n.parent
        }
        out.reverse()
        return out
    }

    /** The open set, the game's binary heap, sifted step for step as the game does so ties pop alike. */
    private fun heapPush(i: Int) {
        heap.add(i)
        siftUp(heap.size - 1, i)
    }

    private fun siftUp(from: Int, moving: Int) {
        val key = nodes[moving].key
        var i = from
        while (i > 0) {
            val parent = (i - 1) shr 1
            if (nodes[heap[parent]].key <= key) break
            heap[i] = heap[parent]
            nodes[heap[i]].heap = i
            i = parent
        }
        heap[i] = moving
        nodes[moving].heap = i
    }

    private fun heapPop(): Int {
        val root = heap[0]
        val last = heap.removeAt(heap.size - 1)
        if (heap.isNotEmpty()) {
            heap[0] = last
            siftDown(0)
        }
        nodes[root].heap = -1
        return root
    }

    /** Like the game, takes the right child when its key isn't above the left's. */
    private fun siftDown(from: Int) {
        var i = from
        val n = heap.size
        val moving = heap[i]
        val key = nodes[moving].key
        while (true) {
            val left = 2 * i + 1
            if (left >= n) break
            val right = left + 1
            var child = left
            if (right < n && nodes[heap[right]].key <= nodes[heap[left]].key) child = right
            if (key <= nodes[heap[child]].key) break
            heap[i] = heap[child]
            nodes[heap[i]].heap = i
            i = child
        }
        heap[i] = moving
        nodes[moving].heap = i
    }

    private fun heapChanged(i: Int, old: Float) {
        val at = nodes[i].heap
        if (at < 0) return
        if (old <= nodes[i].key) siftDown(at) else siftUp(at, i)
    }
}
