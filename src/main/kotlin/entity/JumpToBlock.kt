package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Actor flag 103, JumpGoal: up while the mob flies to its block. */
const val JUMP_GOAL_FLAG = 103

private const val PICKS = 8
private const val PICK_WAIT = 2L
private const val TURN_TIME = 40L
private const val TURN_DONE = 1f
private const val AIM_BACK = 0.5f
private const val HIGH_JUMP = 3f
private const val LAND_SLOW = 0.1f
private const val JUMP_LOOK = 90f
private const val WIDTH_MAX = 15
private const val DEFAULT_WIDTH = 8
private const val DEFAULT_HEIGHT = 10
private val ANGLES = floatArrayOf(70f, 80f, 50f)
private val HIGH_ANGLES = floatArrayOf(80f, 70f, 50f)
private const val ARC_GRAVITY = 0.08f
private const val SWEEP_STEP = 0.9f
private const val JUMP_BOOST_STEP = 0.1f
private const val HONEY_BLOCK = "minecraft:honey_block"
private const val JUMP_DEGREES = 57.295_776f

/** Entry `i` of BDS's 65536-entry sine table. */
private fun tableSin(i: Int): Float = sin((i and 0xFFFF).toDouble() * Math.PI * 2.0 / 65536.0).toFloat()

/**
 * `behavior.jump_to_block`, after Basalt: a goat or frog picks a block round
 * it it could land on, turns to it and jumps there on an arc, its box shrunk
 * and its friction off while it flies.
 */
class JumpToBlockGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private enum class State { PICKING, TURNING, JUMPING, IN_AIR, DONE }

    private class Candidate(val at: IntArray, val velocity: FloatArray, val weight: Int)

    private var width = v.at("search_width").int(DEFAULT_WIDTH)
    private var height = v.at("search_height").int(DEFAULT_HEIGHT)
    private val minPath = v.at("minimum_path_length").int(5)
    private val minDistance = v.at("minimum_distance").int(2)
    private val cooldownRange = v.at("cooldown_range").range(10f to 20f)
    private val scale = v.at("scale_factor").float(0.7f)
    private val maxVelocity = v.at("max_velocity").float(1.5f)
    private val preferredChance = v.at("preferred_blocks_chance").float(1f)
    private val preferred = v.at("preferred_blocks").items()
    private val forbidden = v.at("forbidden_blocks").items()
    private var state = State.DONE
    private var cooldown: Long? = null
    private var nextPick = 0L
    private var picks = 0
    private var turnEnd = 0L
    private var start = IntArray(3)
    private var target = IntArray(3)
    private var velocity = FloatArray(3)
    private val cells = ArrayList<IntArray>()
    private val candidates = ArrayList<Candidate>()

    /** A random time in the cooldown range from now. */
    private fun nextCooldown(cx: GoalContext): Long {
        val (low, high) = cooldownRange
        return cx.world.tick + (((high - low) * cx.random.nextFloat() + low) * 20f).toInt()
    }

    private fun cooling(cx: GoalContext): Boolean {
        // BDS draws once before the JSON is read and again after, as it builds the goal.
        if (cooldown == null) {
            cx.random.nextFloat()
            cooldown = nextCooldown(cx)
        }
        return cooldown!! > cx.world.tick
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val m = mob.mover
        if (cooling(cx) || !m.onGround || mob.riding || m.inWater || m.inLava) return false
        val on = standingOn(m, cx.terrain)
        return cx.terrain.block(on[0], on[1], on[2])?.name != HONEY_BLOCK
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = cooldown.let { it == null || it <= cx.world.tick }

    override fun start(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        m.jumpBox(null)
        velocity = FloatArray(3)
        cells.clear()
        candidates.clear()
        mob.brain.setFlag(JUMP_GOAL_FLAG, false)
        start = standingOn(m, cx.terrain)
        val from = intArrayOf(floor(m.position[0]).toInt(), floor(m.position[1]).toInt(), floor(m.position[2]).toInt())
        if (width !in 1..WIDTH_MAX) width = DEFAULT_WIDTH
        if (height !in 1..WIDTH_MAX) height = DEFAULT_HEIGHT
        val hw = width shr 1
        val hh = height shr 1
        // From base game 1.18.10 the search starts a block lower.
        val cy = from[1] - 1
        for (x in from[0] - hw..from[0] + hw) for (y in cy - hh..cy + hh) for (z in from[2] - hw..from[2] + hw) {
            if (x == from[0] && z == from[2]) continue
            if (landable(mob, cx, from, intArrayOf(x, y, z))) cells += intArrayOf(x, y, z)
        }
        if (cells.isEmpty()) {
            state = State.DONE
            return
        }
        val wantPreferred = preferred.isNotEmpty() && preferredChance > cx.random.nextFloat()
        if (!findCandidates(mob, cx, wantPreferred)) {
            state = State.DONE
            return
        }
        nextPick = cx.world.tick
        picks = PICKS
        state = State.PICKING
    }

    private fun nodeType(mob: GoalMob, cx: GoalContext, from: IntArray, at: IntArray) = cx.finder.nodeType(mob.mover.pathSettings(), from, at)

    /** Open space above, a block not forbidden, and a trapdoor or a floor the pathfinder stands on that doesn't hurt. */
    private fun landable(mob: GoalMob, cx: GoalContext, from: IntArray, at: IntArray): Boolean {
        if (nodeType(mob, cx, from, intArrayOf(at[0], at[1] + 1, at[2])) != NodeType.OPEN) return false
        val block = cx.terrain.block(at[0], at[1], at[2]) ?: return false
        if (block.name in forbidden) return false
        if (block.trapdoor) return true
        return when (nodeType(mob, cx, from, at)) {
            NodeType.STAIRS, NodeType.HONEY, NodeType.BLOCKED, NodeType.WALKABLE -> !block.hurts
            else -> false
        }
    }

    /** The cells far enough off that an arc reaches, last found first; with [wantPreferred], once a preferred block turns up only those count. */
    private fun findCandidates(mob: GoalMob, cx: GoalContext, wantPreferred: Boolean): Boolean {
        val m = mob.mover
        val at = intArrayOf(floor(m.position[0]).toInt(), floor(m.position[1]).toInt(), floor(m.position[2]).toInt())
        val min2 = minDistance * minDistance
        var seen = false
        while (cells.isNotEmpty()) {
            val c = cells.removeAt(cells.size - 1)
            val d = IntArray(3) { c[it] - at[it] }
            if (d[0] * d[0] + d[1] * d[1] + d[2] * d[2] < min2) continue
            val block = cx.terrain.block(c[0], c[1], c[2])
            if (wantPreferred) {
                if (block != null && block.name in preferred) {
                    if (!seen) {
                        candidates.clear()
                        seen = true
                    }
                } else if (seen) {
                    continue
                }
            }
            val from = m.position
            val top = block?.let(::shapeHeight) ?: 0f
            val aim = floatArrayOf(c[0] + 0.5f, top + 0.5f + c[1], c[2] + 0.5f)
            val ax = aim[0] - from[0]
            val az = aim[2] - from[2]
            val l = sqrt(az * az + ax * ax)
            if (l >= 1e-4f) {
                aim[0] -= ax / l * AIM_BACK
                aim[2] -= az / l * AIM_BACK
            }
            val angles = if (aim[1] - from[1] > HIGH_JUMP) HIGH_ANGLES else ANGLES
            for (angle in angles) {
                val launch = jumpArc(cx.terrain, m.width, m.height, from, aim, angle, maxVelocity, scale) ?: continue
                val centre = floatArrayOf(c[0] + 0.5f, c[1] + 0.5f, c[2] + 0.5f)
                candidates += Candidate(c, launch, ceil(dist2(from, centre)).toInt())
                break
            }
        }
        return candidates.isNotEmpty()
    }

    /** A weighted random candidate, taken off the list. One with a short complete walking path isn't jumped to. */
    private fun pick(mob: GoalMob, cx: GoalContext): Boolean {
        picks--
        nextPick = cx.world.tick + PICK_WAIT
        val total = candidates.sumOf { it.weight }
        var roll = cx.random.nextInt(maxOf(total, 1))
        val i = candidates.indexOfFirst {
            roll -= it.weight
            roll < 0
        }
        if (i < 0) return false
        val c = candidates.removeAt(i)
        val t = intArrayOf(c.at[0], c.at[1] + 1, c.at[2])
        val path = cx.finder.find(mob.mover.pathSettings(), floatArrayOf(t[0].toFloat(), t[1].toFloat(), t[2].toFloat()))
        if (path != null) {
            val end = path.points.lastOrNull()
            val nodes = path.points.size
            if (end != null && end.at(t[0], t[1], t[2]) && nodes != 0 && nodes < minPath) return false
        }
        target = t
        velocity = c.velocity
        return true
    }

    /** A turn step to the block, done within a degree. */
    private fun turn(m: Mover): Boolean {
        val p = m.position
        val dx = target[0] + 0.5f - p[0]
        val dz = target[2] + 0.5f - p[2]
        val yaw = atan2(dx, dz) * JUMP_DEGREES * -1f
        val turned = approach(m.yaw, yaw, MAX_TURN)
        m.yaw = turned
        m.bodyYaw = turned
        var d = (turned - yaw + 180f) % 360f
        if (d < 0f) d += 360f
        d -= 180f
        if (d >= 180f) d -= 360f
        return abs(d) < TURN_DONE
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val now = cx.world.tick
        val m = mob.mover
        when (state) {
            State.DONE -> cooldown = nextCooldown(cx)
            State.PICKING -> {
                if (candidates.isEmpty() || picks < 0) {
                    state = State.DONE
                    return
                }
                if (nextPick < now && pick(mob, cx)) {
                    turnEnd = now + TURN_TIME
                    state = State.TURNING
                }
            }
            State.TURNING -> if (turn(m) && turnEnd < now) state = State.JUMPING
            State.JUMPING -> jump(mob, cx)
            State.IN_AIR -> {
                mob.brain.setFlag(JUMP_GOAL_FLAG, true)
                m.lookAt(floatArrayOf(target[0] + 0.5f, target[1] + 1f, target[2] + 0.5f), JUMP_LOOK, MAX_HEAD_PITCH)
                if (m.bumped || m.vertical) {
                    m.velocity[0] *= LAND_SLOW
                    m.velocity[2] *= LAND_SLOW
                    mob.brain.setFlag(JUMP_GOAL_FLAG, false)
                    state = State.DONE
                }
            }
        }
    }

    /** Leaves the ground unless pushed off the start block: the box shrinks, friction stops and the arc's velocity is taken, with jump boost along it. */
    private fun jump(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        if (!standingOn(m, cx.terrain).contentEquals(start)) {
            state = State.DONE
            return
        }
        m.jumpBox(scale)
        m.discardFriction = true
        val level = mob.jumpBoost()
        if (level > 0) {
            val l = sqrt(velocity.sumOf { (it * it).toDouble() }).toFloat()
            if (l >= 1e-4f) {
                val boost = level * JUMP_BOOST_STEP
                velocity = FloatArray(3) { velocity[it] + velocity[it] / l * boost }
            }
        }
        velocity.copyInto(m.velocity)
        state = State.IN_AIR
        cx.acts += GoalAct.Sound("jump_to_block")
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        state = State.DONE
        mob.mover.jumpBox(null)
        mob.mover.discardFriction = false
        velocity = FloatArray(3)
        cells.clear()
        candidates.clear()
        mob.brain.setFlag(JUMP_GOAL_FLAG, false)
        cooldown = nextCooldown(cx)
    }
}

/**
 * The block it stands on: the one whose collision meets a flat box 0.2
 * under its box, the one nearest its middle, else the block it's in.
 */
internal fun standingOn(m: Mover, terrain: Terrain): IntArray {
    val b = m.bounds()
    val y = b[1] - 0.2f
    val cx = (b[0] + b[3]) / 2f
    val cz = (b[2] + b[5]) / 2f
    var best: Pair<Float, IntArray>? = null
    val by = floor(y).toInt()
    for (x in floor(b[0]).toInt()..floor(b[3]).toInt()) for (z in floor(b[2]).toInt()..floor(b[5]).toInt()) {
        val block = terrain.block(x, by, z) ?: continue
        for (shape in block.shape) {
            val placed = floatArrayOf(x + shape[0], by + shape[1], z + shape[2], x + shape[3], by + shape[4], z + shape[5])
            val meets = placed[0] <= b[3] && b[0] <= placed[3] && placed[1] <= y && y <= placed[4] && placed[2] <= b[5] && b[2] <= placed[5]
            if (!meets) continue
            val dx = (placed[0] + placed[3]) / 2f - cx
            val dz = (placed[2] + placed[5]) / 2f - cz
            val d = dx * dx + dz * dz
            if (best == null || d < best.first) best = d to intArrayOf(floor(placed[0]).toInt(), floor(placed[1]).toInt(), floor(placed[2]).toInt())
        }
    }
    return best?.second ?: intArrayOf(floor(m.position[0]).toInt(), floor(m.position[1]).toInt(), floor(m.position[2]).toInt())
}

/** The height of a block's collision from its lowest box to its top. */
private fun shapeHeight(block: BlockFacts): Float {
    if (block.shape.isEmpty()) return 0f
    val top = block.shape.maxOf { it[4] }.coerceAtLeast(0f)
    val low = block.shape.minOf { it[1] }.coerceAtMost(1f)
    return top - low
}

/**
 * The launch velocity at an elevation that lands on [to], none above [max]
 * or, with a box scale to check, with a block in the way of the box scaled
 * by it along the arc.
 */
internal fun jumpArc(terrain: Terrain, width: Float, height: Float, from: FloatArray, to: FloatArray, angle: Float, max: Float, collide: Float?): FloatArray? {
    val sinScale = 10_430.378f
    val quarter = 16_384f
    val dx = to[0] - from[0]
    val dy = to[1] - from[1]
    val dz = to[2] - from[2]
    val h2 = dx * dx + dz * dz
    val h = sqrt(h2)
    val a = angle * 0.017_453_292f * sinScale
    val s = tableSin(a.toInt())
    val c = tableSin((a + quarter).toInt())
    val v2 = abs(h2 * ARC_GRAVITY / ((s + s) * c * h - (dy + dy) * (c * c)))
    val v = sqrt(v2)
    if (v > max) return null
    val vh = c * v
    val vy = v * s
    val t = atan2(dz, dx) * sinScale
    val st = tableSin(t.toInt())
    val ct = tableSin((t + quarter).toInt())
    val velocity = floatArrayOf(vh * ct, vy, vh * st)
    val scale = collide ?: return velocity
    val steps = ceil(h / vh).toInt()
    if (steps <= 0) return null
    val step = h / (2 * steps)
    val points = maxOf(2 * steps - 1, 1)
    val tan = s / c
    val denom = c * c * (v2 + v2)
    var previous = FloatArray(3)
    var d = 0f
    for (i in 0 until points) {
        d += step
        val p = floatArrayOf(ct * d + from[0], tan * d + d * d * -ARC_GRAVITY / denom + from[1], st * d + from[2])
        if (i > 0 && scale != 0f && sweepHits(terrain, width, height, previous, p, scale)) return null
        previous = p
    }
    return velocity
}

/** Moves the box, scaled about its middle, from [a] to [b] in steps of nine tenths of its smallest side, and whether a block is in the way. */
private fun sweepHits(terrain: Terrain, width: Float, height: Float, a: FloatArray, b: FloatArray, scale: Float): Boolean {
    if (width <= 0f || height <= 0f) return false
    val half = floatArrayOf(width * scale * 0.5f, height * scale * 0.5f, width * scale * 0.5f)
    val side = minOf(width * scale, height * scale)
    val d = FloatArray(3) { b[it] - a[it] }
    val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
    val unit = if (length < 1e-4f) FloatArray(3) else FloatArray(3) { d[it] / length }
    val step = FloatArray(3) { unit[it] * side * SWEEP_STEP }
    var n = ceil(length / side * SWEEP_STEP).toInt() + 1
    val p = a.copyOf()
    while (true) {
        n--
        if (n <= 0) return false
        for (axis in 0..2) p[axis] += step[axis]
        val bounds = floatArrayOf(p[0] - half[0], p[1] - half[1], p[2] - half[2], p[0] + half[0], p[1] + half[1], p[2] + half[2])
        if (collides(terrain, bounds)) return true
    }
}
