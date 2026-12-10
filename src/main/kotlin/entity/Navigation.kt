package org.koremc.entity

import kotlin.math.max
import kotlin.math.sqrt

/*
 * A mob's navigation, as Basalt ports the game's walking and climbing
 * navigation: it finds a path, marks each node reached as the mob comes
 * within reach of it, points the move control at the next, and gives up
 * on a path the mob has been stuck on for five seconds. A climber with no
 * path still heads straight for where it's going, up the walls it bumps.
 */

/** Ticks between the checks that a mob following a path is getting anywhere, and how far it must have got. */
private const val STUCK_INTERVAL = 100
private const val STUCK_DISTANCE = 1.5f
private const val ALMOST_ONE = 0.999_999_9f
/** The height a walker's path search steps up or jumps, at least. */
private const val PATH_STEP = 1.2f
/** How far up a mob floating in water looks for the surface its path starts on. */
private const val SURFACE_SEARCH = 17
/** The hovering navigation's shorter stuck distance. */
private const val HOVER_STUCK_DISTANCE = 0.5f
/** The reach the flying navigation passes a node in, and the hovering one's, at least the mob's width. */
private const val FLY_REACH = 1f
private const val HOVER_REACH = 0.8f

/** A mob's navigation: the path it follows, how far along, and how fast. */
class Navigation(pathing: Pathing) {
    var kind = pathing.kind
        private set
    /** The pathfinder's switches, which some goals change while they run. */
    var flags = pathing.flags
    var climbs = pathing.climbs
        private set
    var avoidSun = pathing.avoidSun
        private set
    internal var ticks = 0
    internal var lastCheck = 0
    internal val lastPosition = FloatArray(3)
    internal var speed = 0f
    /** The squared distance at which the last node counts as reached, until the next path. */
    var lastReach2: Float? = null
    var path: List<PathPoint> = emptyList()
        internal set
    var index = 0
        internal set
    /** The climbing navigation heading straight for a block it found no path to. */
    internal var climbing = false
    /** Where a swimmer with no path through the water heads straight for, while it's in the water. */
    internal var swimTo: FloatArray? = null
    internal val climbTarget = IntArray(3)
    /** The generic navigation swimming a path through water, which raises the swimming flag. */
    var swimming = false
        internal set
    /** The flying navigation turns gravity off while it follows a path. */
    var lifted = false
        internal set

    /** Takes up a navigation component, as adding one does; the path in hand is kept. */
    fun takeUp(pathing: Pathing) {
        kind = pathing.kind
        climbs = pathing.climbs
        flags = pathing.flags
        avoidSun = pathing.avoidSun
    }

    /** No path left to follow. */
    val done get() = index >= path.size

    /** The node it walks to, while its path goes on. */
    fun node(): PathPoint? = if (done) null else path[minOf(index, path.size - 1)]

    /** A path is in hand, followed to its end or not, until it's dropped. */
    val held get() = path.isNotEmpty()

    /** The last block of the path in hand, followed to its end or not. */
    fun heldEnd(): IntArray? = path.lastOrNull()?.let { intArrayOf(it.x, it.y, it.z) }

    /** The first block of the path in hand. */
    fun heldStart(): IntArray? = path.firstOrNull()?.let { intArrayOf(it.x, it.y, it.z) }

    /** The path's last block, while there's one to follow. */
    fun end(): PathPoint? = if (done) null else path.lastOrNull()
}

/** The pathfinder's settings for the mob as it stands now. */
fun Mover.pathSettings(): PathSettings {
    val b = bounds()
    return PathSettings(
        low = floatArrayOf(b[0], b[1], b[2]),
        high = floatArrayOf(b[3], b[4], b[5]),
        width = width,
        height = height,
        position = position.copyOf(),
        stepHeight = max(PATH_STEP, traits.body.step),
        inWater = inWater,
        swim = traits.pathing.canSwim,
        walk = traits.pathing.canWalk,
        fly = traits.canFly,
        flags = nav.flags,
        range = traits.followRange,
        preferred = traits.preferredPath,
        fromAir = traits.pathing.fromAir,
    )
}

/**
 * Whether the navigation may mark nodes reached: on the ground, in a
 * liquid, or a climber against a wall, or a hopper mid-hop. A rabbit's
 * hop carries it further than a node, so counting only where it lands, it
 * turned back in the air for nodes it had passed and hopped to and fro.
 * A flier or hoverer may also when it paths from the air.
 */
private fun Mover.canUpdatePath() = when (nav.kind) {
    NavKind.FLY, NavKind.HOVER -> inWater || inLava || onGround || traits.pathing.fromAir
    else -> onGround || inWater || inLava || nav.climbs && bumped || controls.hopper.jumping
}

/** Whether it could find any way towards a point. */
fun Mover.canPathTo(finder: PathFinder, at: FloatArray) = nav.kind != NavKind.FLOAT && finder.find(pathSettings(), at) != null

/** Finds a path to a block and follows it at a speed modifier. */
fun Mover.moveTo(finder: PathFinder, terrain: Terrain, at: FloatArray, speed: Float): Boolean {
    if (nav.kind == NavKind.FLOAT) return false
    if (nav.climbs) climbToward(at)
    val path = finder.find(pathSettings(), at) ?: return false
    return follow(terrain, path, speed)
}

/** Finds a path to a mob or player standing at a point and follows it. A climber with no path still heads straight for them. */
fun Mover.moveToMob(finder: PathFinder, terrain: Terrain, at: FloatArray, speed: Float): Boolean {
    if (nav.kind == NavKind.FLOAT) return false
    if (nav.climbs) climbToward(at)
    val path = finder.find(pathSettings(), at)
    if (path != null && follow(terrain, path, speed)) {
        nav.swimTo = null
        return true
    }
    // A swimmer in the water with no path swims straight for them, up or down, as the drowned hunt.
    if (inWater && traits.pathing.canSwim) {
        nav.swimTo = at.copyOf()
        nav.speed = speed
        return true
    }
    if (nav.climbs) {
        nav.speed = speed
        return true
    }
    return false
}

private fun Mover.climbToward(at: FloatArray) {
    nav.climbing = true
    nav.climbTarget[0] = floorOf(at[0]); nav.climbTarget[1] = floorOf(at[1]); nav.climbTarget[2] = floorOf(at[2])
}

/** Follows a path. One through the same blocks keeps its progress. */
fun Mover.follow(terrain: Terrain, path: Path, speed: Float): Boolean {
    val same = nav.path.size == path.points.size && nav.path.zip(path.points).all { (a, b) -> a.x == b.x && a.y == b.y && a.z == b.z }
    if (!same) {
        nav.path = path.points
        nav.index = 0
    }
    if (nav.path.isEmpty()) return false
    nav.speed = speed
    nav.lastCheck = nav.ticks
    (if (nav.kind == NavKind.FLY || nav.kind == NavKind.HOVER) airPosition() else navPosition(terrain)).copyInto(nav.lastPosition)
    nav.lastReach2 = null
    return true
}

/** Drops the path and where the move control heads. */
fun Mover.stopNav() {
    nav.path = emptyList()
    nav.index = 0
    nav.lifted = false
    nav.climbing = false
    nav.swimTo = null
    if (nav.kind == NavKind.GENERIC) nav.swimming = false
    wallClimbing = false
    clearWanted()
}

/** Where the walking navigation measures the mob from: its feet, or the surface above a mob floating in water. */
private fun Mover.navPosition(terrain: Terrain): FloatArray {
    if (nav.kind == NavKind.GENERIC && inWater) return position.copyOf()
    var y = floorOf(position[1])
    if (inWater && nav.flags and PathFlags.PATH_OVER_WATER != 0) {
        val (x, z) = floorOf(position[0]) to floorOf(position[2])
        (0 until SURFACE_SEARCH).firstOrNull { terrain.depthOf(x, y + it, z, Fluid.WATER) == null }?.let { y += it }
    }
    return floatArrayOf(position[0], y.toFloat(), position[2])
}

/** Where the mob aims for a node: the middle of its footprint. */
private fun Mover.nodeCentre(i: Int): FloatArray {
    val point = nav.path[minOf(i, nav.path.size - 1)]
    val half = (width + 1f).toInt() * 0.5f
    val air = if (point.node == NodeType.AIR) 0.5f else 0f
    return floatArrayOf(point.x + half, point.y + air, point.z + half)
}

/** The navigation's tick: on along the path, and the move control pointed at the next node. */
fun Mover.navTick(terrain: Terrain) {
    when (nav.kind) {
        NavKind.FLOAT -> return
        NavKind.FLY -> return flyTick(terrain)
        NavKind.HOVER -> return hoverTick()
        else -> {}
    }
    if (nav.climbs) {
        wallClimbing = nav.climbing && bumped
        if (nav.done && nav.climbing) return climbStraight()
    }
    nav.ticks++
    nav.swimTo?.let { to ->
        if (!inWater || !nav.done) {
            nav.swimTo = null
        } else {
            setWanted(to, nav.speed)
            // It rises for what's above it.
            if (to[1] > position[1] + 0.5f) jumping = true
            return
        }
    }
    if (nav.done) return
    if (canUpdatePath()) updatePath(terrain)
    if (nav.done) return
    setWanted(if (nav.kind == NavKind.GENERIC && inWater) waterWanted(terrain) else wanted(terrain), nav.speed)
}

/**
 * The generic navigation's tick in water, as Basalt's water_wanted: it
 * swims straight at a water node's centre, passing it once in the node's
 * block off the ground, swimming there; air over water is passed at once;
 * any other node is walked onto, at what it would stand on there.
 */
private fun Mover.waterWanted(terrain: Terrain): FloatArray {
    val next = nodeCentre(nav.index)
    val want = next.copyOf()
    when (nav.path[nav.index].node) {
        NodeType.AIR_OVER_WATER -> nav.index++
        NodeType.WATER -> {
            if (!onGround && (0..2).all { floorOf(position[it]) == floorOf(next[it]) }) nav.index++
            nav.swimming = true
        }
        else -> {
            nav.swimming = false
            val corner = floatArrayOf(floorOf(next[0]).toFloat(), floorOf(next[1]).toFloat(), floorOf(next[2]).toFloat())
            if (!footprintAir(terrain, corner)) corner[1] -= 1f
            want[1] = surface(terrain, corner)
        }
    }
    val (x, y, z) = Triple(floorOf(next[0]), floorOf(want[1]), floorOf(next[2]))
    blockBox(terrain, x, y, z)?.let { b -> if (b[4] - b[1] < ALMOST_ONE && kotlin.math.abs(b[4] - y) <= ALMOST_ONE) want[1] += b[4] - kotlin.math.floor(b[4]) }
    return want
}

/** A block of water, as the swimmer's straight line wants every block it crosses. */
private fun inWater(terrain: Terrain, x: Int, y: Int, z: Int) = terrain.block(x, y, z)?.fluid == Fluid.WATER

/** The blocks a line crosses, as Basalt's ray: whether [ok] holds for each after the first, up to the one [b] is in. A line shorter than 0.001 fails. */
internal fun ray(a: FloatArray, b: FloatArray, ok: (Int, Int, Int) -> Boolean): Boolean {
    val d = floatArrayOf(b[0] - a[0], b[1] - a[1], b[2] - a[2])
    val l2 = d[2] * d[2] + (d[0] * d[0] + d[1] * d[1])
    if (l2 < 1.0e-6f) return false
    val inv = 1f / sqrt(l2)
    val cell = intArrayOf(floorOf(a[0]), floorOf(a[1]), floorOf(a[2]))
    val last = intArrayOf(floorOf(b[0]), floorOf(b[1]), floorOf(b[2]))
    val step = IntArray(3)
    val tMax = FloatArray(3)
    val tDelta = FloatArray(3)
    for (axis in 0..2) {
        val dir = d[axis] * inv
        var bound = cell[axis] - a[axis]
        step[axis] = if (dir >= 0f) 1 else -1
        if (!(dir < 0f)) bound += 1f
        tMax[axis] = bound / dir
        tDelta[axis] = 1f / kotlin.math.abs(dir)
    }
    while (true) {
        if ((0..2).all { step[it] * (last[it] - cell[it]) <= 0 }) return true
        // BDS steps x on a strict win over z, then y on a strict win over x.
        val axis = if (!(tMax[2] <= tMax[0] || tMax[1] < tMax[0])) 0 else if (!(tMax[0] <= tMax[1] || tMax[2] < tMax[1])) 1 else 2
        cell[axis] += step[axis]
        tMax[axis] += tDelta[axis]
        if (!ok(cell[0], cell[1], cell[2])) return false
    }
}

/** A climber with no path heads straight for its target, until it's there. */
private fun Mover.climbStraight() {
    val r2 = width * width * 0.75f
    val t = nav.climbTarget
    val (tx, tz) = (t[0] + 0.5f) to (t[2] + 0.5f)
    val (x, y, z) = Triple(position[0], position[1], position[2])
    fun near(ty: Float) = r2 > (tz - z) * (tz - z) + ((tx - x) * (tx - x) + (ty - y) * (ty - y))
    if (y > t[1] && near(kotlin.math.floor(y) + 0.5f) || near(t[1] + 0.5f)) {
        nav.climbing = false
        return
    }
    setWanted(floatArrayOf(tx, t[1].toFloat(), tz), nav.speed)
}

/** Marks the nodes reached, and stops a mob that's stuck. */
private fun Mover.updatePath(terrain: Terrain) {
    val at = navPosition(terrain)
    val count = nav.path.size
    val start = nav.index
    // The generic navigation in water runs on through nodes of the current one's kind while that's water, and reaches them within 0.6, 0.8 amphibious.
    val water = nav.kind == NavKind.GENERIC && inWater
    val current = nav.path[minOf(start, count - 1)].node
    val swimming = water && (current == NodeType.WATER || current == NodeType.AIR_OVER_WATER)
    val end = if (swimming) {
        (start until count - 1).firstOrNull { nav.path[it + 1].node != current } ?: count
    } else {
        val feet = floorOf(at[1])
        (start until count).firstOrNull { nav.path[it].y != feet } ?: count
    }
    val reach = if (!water) max(width * 0.5f, 0.6f) else if (nav.flags and PathFlags.AMPHIBIOUS != 0) 0.8f else 0.6f
    for (i in start until end) {
        val c = nodeCentre(i)
        val threshold = nav.lastReach2?.takeIf { i == count - 1 } ?: (reach * reach)
        val d2 = (c[2] - at[2]) * (c[2] - at[2]) + ((c[0] - at[0]) * (c[0] - at[0]) + (c[1] - at[1]) * (c[1] - at[1]))
        if (threshold > d2) nav.index = i + 1
    }
    // It swims straight to the furthest node a line of water leads to.
    if (water && current == NodeType.WATER && traits.pathing.canSwim && inWater(terrain, floorOf(at[0]), floorOf(at[1]), floorOf(at[2]))) {
        for (j in end - 1 downTo nav.index) {
            val to = nodeCentre(j)
            if (inWater(terrain, floorOf(to[0]), floorOf(to[1]), floorOf(to[2])) && ray(at, to) { x, y, z -> inWater(terrain, x, y, z) }) {
                nav.index = j
                break
            }
        }
    }
    if (nav.ticks - nav.lastCheck > STUCK_INTERVAL) {
        val moved2 = (0..2).fold(0f) { sum, axis -> sum + (nav.lastPosition[axis] - at[axis]) * (nav.lastPosition[axis] - at[axis]) }
        if (moved2 < STUCK_DISTANCE * STUCK_DISTANCE) stopNav()
        nav.lastCheck = nav.ticks
        navPosition(terrain).copyInto(nav.lastPosition)
    }
}

/** The point the mob walks to for the current node, raised onto what it will stand on. */
private fun Mover.wanted(terrain: Terrain): FloatArray {
    val p = nodeCentre(nav.index)
    if (!footprintAir(terrain, p)) p[1] -= 1f
    p[1] = surface(terrain, p)
    val (x, y, z) = Triple(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
    blockBox(terrain, x, y, z)?.let { b -> if (b[4] - b[1] < ALMOST_ONE && kotlin.math.abs(b[4] - y) <= ALMOST_ONE) p[1] = b[4] }
    blockBox(terrain, x, y - 1, z)?.let { b -> if (b[4] > p[1]) p[1] = b[4] }
    return p
}

private inline fun Mover.footprint(p: FloatArray, each: (Int, Int) -> Unit) {
    val half = width / 2f
    for (x in floorOf(p[0] - half)..floorOf(p[0] + half)) for (z in floorOf(p[2] - half)..floorOf(p[2] + half)) each(x, z)
}

private fun Mover.footprintAir(terrain: Terrain, p: FloatArray): Boolean {
    val y = p[1].toInt()
    var air = true
    footprint(p) { x, z -> if (terrain.block(x, y, z)?.isAir != true) air = false }
    return air
}

/** The height a mob stands at over a point: the top of the highest box or still water in its footprint, and at least the point's own. */
private fun Mover.surface(terrain: Terrain, p: FloatArray): Float {
    val y = floorOf(p[1])
    var top = p[1]
    footprint(p) { x, z ->
        val block = terrain.block(x, y, z) ?: return@footprint
        if (block.door || block.chest) return@footprint
        if (block.fluid == Fluid.WATER && block.depth == 0) top = max(top, y + 8f / 9f)
        blockBox(terrain, x, y, z)?.let { top = max(top, it[4]) }
    }
    return top
}

/** All of a block's collision boxes in one, in the world, or null for a block without any. */
private fun blockBox(terrain: Terrain, x: Int, y: Int, z: Int): Bounds? {
    val block = terrain.block(x, y, z) ?: return null
    if (block.shape.isEmpty()) return null
    val o = block.outline
    return floatArrayOf(o[0] + x, o[1] + y, o[2] + z, o[3] + x, o[4] + y, o[5] + z)
}

/*
 * The flying and hovering navigations, as Basalt ports the game's
 * FlyingPathNavigation and HoverPathNavigation: a flier follows the path
 * the pathfinder's flier search finds with gravity off, skipping ahead to
 * the furthest node on its level a straight line reaches; a hoverer passes
 * each node in turn and heads for the middle of its block.
 */

/** Where these navigations measure the mob from: a flier's feet, the middle of a hoverer's box. */
private fun Mover.airPosition(): FloatArray {
    if (nav.kind != NavKind.HOVER) return position.copyOf()
    val b = bounds()
    return FloatArray(3) { (b[it + 3] - b[it]) * 0.5f + b[it] }
}

/** The first node from the current one that isn't at the mob's block height. */
private fun Mover.levelEnd(at: FloatArray): Int {
    val y = floorOf(at[1])
    return (nav.index until nav.path.size).firstOrNull { nav.path[it].y != y } ?: nav.path.size
}

/** A mob that moved less than [distance] in more than the stuck interval stops. */
private fun Mover.airStuck(distance: Float) {
    if (nav.ticks - nav.lastCheck <= STUCK_INTERVAL) return
    if (dist2(nav.lastPosition, airPosition()) < distance * distance) stopNav()
    nav.lastCheck = nav.ticks
    airPosition().copyInto(nav.lastPosition)
}

/** `navigation.fly`'s tick: gravity is off while the mob follows a path, and on again once it's done. */
private fun Mover.flyTick(terrain: Terrain) {
    nav.ticks++
    if (!nav.done) {
        if (canUpdatePath()) {
            flyUpdatePath(terrain)
        } else {
            val reach = max(width, FLY_REACH)
            if (reach * reach >= dist2(position, nodeCentre(nav.index))) nav.index++
        }
    }
    if (nav.done) {
        nav.lifted = false
        return
    }
    nav.lifted = true
    setWanted(nodeCentre(nav.index), nav.speed)
}

/** Marks the reached nodes on the mob's level, flies on to the furthest of them a line crosses only blocks it could stand on to, and stops a mob that's stuck. */
private fun Mover.flyUpdatePath(terrain: Terrain) {
    val at = position.copyOf()
    val end = levelEnd(at)
    val reach = max(width, FLY_REACH)
    for (i in nav.index until end) if (reach * reach > dist2(at, nodeCentre(i))) nav.index = i + 1
    val hot = terrain.block(floorOf(position[0]), floorOf(position[1] - 0.2f), floorOf(position[2]))?.magma == true
    for (j in end - 1 downTo nav.index) {
        val to = nodeCentre(j)
        if (ray(at, to) { x, y, z -> terrain.block(x, y, z)?.let { !it.isAir && floorOk(it, hot) } == true }) {
            nav.index = j
            break
        }
    }
    airStuck(STUCK_DISTANCE)
}

/** Whether the mob may stand on a block: not lava, not water unless it's in water, and not magma unless it's fire immune or on a hot block already. */
private fun Mover.floorOk(block: BlockFacts, hot: Boolean): Boolean {
    if (!traits.fireImmune && !hot && block.magma) return false
    return (inWater || block.fluid != Fluid.WATER) && block.fluid != Fluid.LAVA
}

/** `navigation.hover`'s tick. A mob that can't update its path still passes a node its line of movement goes close by; it heads for the middle of the node's block. */
private fun Mover.hoverTick() {
    nav.ticks++
    if (nav.done) return
    if (canUpdatePath()) {
        hoverUpdatePath()
    } else {
        val c = nodeCentre(nav.index)
        c[1] += 0.5f
        val p = airPosition()
        val v = velocity
        val t = ((c[2] - p[2]) * v[2] + ((c[0] - p[0]) * v[0] + (c[1] - p[1]) * v[1])) / (v[2] * v[2] + (v[0] * v[0] + v[1] * v[1]))
        val q = FloatArray(3) { v[it] * t + p[it] }
        if (dist2(q, c) < 0.25f) nav.index++
    }
    if (nav.done) return
    val at = nav.path[minOf(nav.index, nav.path.size - 1)]
    setWanted(floatArrayOf(at.x + 0.5f, at.y + 0.5f, at.z + 0.5f), nav.speed)
}

/** Marks the reached nodes up to and including the first one off the mob's level; a hoverer takes no shortcuts. */
private fun Mover.hoverUpdatePath() {
    val at = airPosition()
    val end = levelEnd(at)
    val reach = max(width, HOVER_REACH)
    for (i in nav.index..minOf(end, nav.path.size - 1)) if (reach * reach > dist2(at, nodeCentre(i))) nav.index = i + 1
    airStuck(HOVER_STUCK_DISTANCE)
}
