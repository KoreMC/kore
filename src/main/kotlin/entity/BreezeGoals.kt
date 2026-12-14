package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

private const val DEGREES = 57.295_776f
private const val SIN_SCALE = 10_430.378f
private const val QUARTER = 16_384f
/** A jump in water times out after this long. */
private const val JUMP_TIMEOUT = 40L
/** Jump boost adds this up the jump a level. */
private const val JUMP_BOOST_STEP = 0.1f
/** The aim is this far short of the landing block's middle. */
private const val AIM_BACK = 0.5f
/** The point behind a target is opposite its head's yaw. */
private const val BEHIND = 180f

/** Entry `i` of BDS's 65536-entry sine table. */
private fun tableSin(i: Float): Float = sin((i.toInt() and 0xFFFF).toDouble() * Math.PI * 2.0 / 65536.0).toFloat()

private fun gaussian(cx: GoalContext): Float {
    val a = cx.random.nextFloat().coerceAtLeast(Float.MIN_VALUE)
    val b = cx.random.nextFloat()
    return (sqrt(-2.0 * ln(a.toDouble())) * kotlin.math.cos(Math.PI * 2 * b)).toFloat()
}

private fun normalize(v: FloatArray): FloatArray {
    val length = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
    return if (length < 1e-4f) FloatArray(3) else FloatArray(3) { v[it] / length }
}

/**
 * TargetRelativeMovementGoalUtils::getRandomPointBehindTarget, as Basalt
 * has it: a point a random distance in `[low, high)` from the target's feet,
 * round the way opposite its head, spread by a gaussian.
 */
private fun pointBehind(cx: GoalContext, target: Seen, spread: Float, low: Float, high: Float): FloatArray {
    val a = target.yaw + BEHIND + spread * gaussian(cx) * 0.5f
    val d = cx.random.nextFloat() * (high - low) + low
    val i = (a / -DEGREES - Math.PI.toFloat()) * SIN_SCALE
    val s = tableSin(i)
    val c = tableSin(i + QUARTER)
    val f = target.feet
    return floatArrayOf(f[0] - s * d, f[1], f[2] - c * d)
}

/**
 * `behavior.jump_around_target`, as Basalt ports BDS's: with its target in
 * range, it picks a spot behind the target with room over it, faces it,
 * waits a moment, and leaps there on an arc, its box shrunk and its
 * friction off until it lands. A breeze's.
 */
class JumpAroundTargetGoal(v: JsonElement?) : Goal(0) {
    private enum class State { PREPARING, JUMPING, DONE }

    private val filters = Filter.of(v.at("filters"))
    private val cooldownTime = (v.at("jump_cooldown_duration").float(0.5f) * 20).toLong()
    private val cooldownHurt = (v.at("jump_cooldown_when_hurt_duration").float(0.1f) * 20).toLong()
    private val lastHurt = (v.at("last_hurt_duration").float(2f) * 20).toLong()
    private val prepare = (v.at("prepare_jump_duration").float(0.5f) * 20).toLong()
    private val maxVelocity = v.at("max_jump_velocity").float(1.4f)
    private val checkCollision = v.at("check_collision").boolean(false)
    private val boxScale = v.at("entity_bounding_box_scale").float(0.7f)
    private val sightIgnore = v.at("line_of_sight_obstruction_height_ignore").int(4)
    private val valid = v.at("valid_distance_to_target").range(4f to 20f).let { (low, high) -> low * low to high * high }
    private val spread = v.at("landing_position_spread_degrees").float(90f)
    private val landingRange = v.at("landing_distance_from_target").range(4f to 8f)
    private val verticalSpace = v.at("required_vertical_space").int(4)
    private val snapRange = v.at("snap_to_surface_block_range").int(10)
    private val angles = v.at("jump_angles").list?.map { it.float(0f) } ?: listOf(40f, 55f, 60f, 75f, 80f)
    private var state = State.DONE
    private var started = 0L
    private var cooldown = 0L
    private var timeout = 0L
    private var landing = FloatArray(3)
    private var velocity: FloatArray? = null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.world.tick < cooldown) return false
        if (filters != null && !mob.passesAlone(filters)) return false
        val target = mob.brain.target?.let(cx.world::find) ?: return false
        val m = mob.mover
        val p = m.position
        val d = dist2(p, target.feet)
        if (d <= valid.first || valid.second <= d) return false
        val at = intArrayOf(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())
        for (i in 0 until verticalSpace) if (cx.terrain.block(at[0], at[1] + 1 + i, at[2])?.isAir != true) return false
        val (low, high) = landingRange
        val spot = pointBehind(cx, target, spread, sqrt(low), sqrt(high))
        val s = snap(cx, spot) ?: return false
        if (cx.terrain.fluid(s[0], s[1], s[2])?.fluid == Fluid.LAVA) return false
        // It lands a block over the free block it found.
        val y = s[1] + 1
        val eye = m.eye()
        val x = s[0].toFloat()
        val z = s[2].toFloat()
        if (!cx.terrain.clearBetween(eye, floatArrayOf(x, (y + 1).toFloat(), z)) && !cx.terrain.clearBetween(eye, floatArrayOf(x, (y + sightIgnore).toFloat(), z))) return false
        landing = floatArrayOf(x, y.toFloat(), z)
        velocity = jumpVector(mob, cx)
        return velocity != null
    }

    /** _snapToSurface: the first block over a solid one within the snap range, down then up. */
    private fun snap(cx: GoalContext, spot: FloatArray): IntArray? {
        val c = intArrayOf(floor(spot[0]).toInt(), floor(spot[1]).toInt(), floor(spot[2]).toInt())
        fun solid(y: Int) = cx.terrain.block(c[0], y, c[2])?.solid == true
        for (i in 0 until snapRange) for (y in intArrayOf(c[1] - i, c[1] + i)) {
            if (solid(y) && !solid(y + 1)) return intArrayOf(c[0], y + 1, c[2])
        }
        return null
    }

    /** _calculateOptimalJumpVector: the angles shuffled, the first whose arc works, with jump boost up it. */
    private fun jumpVector(mob: GoalMob, cx: GoalContext): FloatArray? {
        val shuffled = angles.toMutableList()
        for (i in 1 until shuffled.size) {
            val j = cx.random.nextInt(i + 1)
            shuffled[i] = shuffled[j].also { shuffled[j] = shuffled[i] }
        }
        val m = mob.mover
        val p = m.position
        val aim = floatArrayOf(landing[0] + 0.5f, landing[1], landing[2] + 0.5f)
        val n = normalize(floatArrayOf(aim[0] - p[0], 0f, aim[2] - p[2]))
        aim[0] -= n[0] * AIM_BACK
        aim[2] -= n[2] * AIM_BACK
        for (angle in shuffled) {
            val v = jumpArc(cx.terrain, m.width, m.height, p, aim, angle, maxVelocity, boxScale.takeIf { checkCollision }) ?: continue
            val level = mob.jumpBoost()
            if (level > 0) {
                val length = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
                if (length >= 1e-4f) v[1] += v[1] / length * level * JUMP_BOOST_STEP
            }
            return v
        }
        return null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = state != State.DONE

    /** BDS faces the landing spot by +atan2, not the -atan2 other goals use. */
    override fun start(mob: GoalMob, cx: GoalContext) {
        started = cx.world.tick
        mob.brain.setFlag(JUMP_GOAL_FLAG, true)
        state = State.PREPARING
        val m = mob.mover
        val yaw = kotlin.math.atan2(landing[0] - m.position[0], landing[2] - m.position[2]) * DEGREES
        m.bodyYaw = yaw
        m.yaw = yaw
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(JUMP_GOAL_FLAG, false)
        val now = cx.world.tick
        val hurt = mob.brain.hurtAt?.let { now - it <= lastHurt } == true
        cooldown = now + if (hurt && state == State.DONE) cooldownHurt else cooldownTime
        state = State.DONE
        velocity = null
        mob.mover.discardFriction = false
        mob.mover.jumpBox(null)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        val now = cx.world.tick
        if (!m.inWater) timeout = 0
        if (state != State.JUMPING) {
            if (state == State.PREPARING && now - started >= prepare) jump(mob, cx, now)
            return
        }
        if (now > timeout && m.inWater || m.onGround) state = State.DONE
    }

    /** It leaves the ground: the box shrinks, friction stops and it takes the arc's velocity. */
    private fun jump(mob: GoalMob, cx: GoalContext, now: Long) {
        state = State.JUMPING
        timeout = now + JUMP_TIMEOUT
        val v = velocity ?: return
        val m = mob.mover
        m.discardFriction = true
        m.jumpBox(boxScale)
        v.copyInto(m.velocity)
        m.onGround = false
        cx.acts += GoalAct.Sound("jump")
    }
}

/**
 * `behavior.move_around_target`, as Basalt ports BDS's: it keeps walking to
 * a new spot round its target, away from one too close, else behind it or
 * along the line to it, at the set distance. A breeze's.
 */
class MoveAroundTargetGoal(v: JsonElement?) : Goal(MOVE) {
    private val filters = Filter.of(v.at("filters"))
    private val speed = v.at("movement_speed").float(0.6f)
    private val spread = v.at("destination_pos_spread_degrees").float(90f)
    private val range = v.at("destination_position_range").range(4f to 8f)
    private val heightLimit = v.at("height_difference_limit").float(10f)
    private val horizontal = v.at("horizontal_search_distance").int(5)
    private val vertical = v.at("vertical_search_distance").int(5)
    private var done = false

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.brain.target != null && (filters == null || mob.passesAlone(filters))

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !done

    override fun start(mob: GoalMob, cx: GoalContext) {
        val target = mob.brain.target?.let(cx.world::find) ?: run { done = true; return }
        if (!mob.mover.moveTo(cx.finder, cx.terrain, destination(mob, cx, target), speed)) done = true
    }

    /** A random spot away from a close target that leaves it further from it, else a point behind the target or along the line to it. */
    private fun destination(mob: GoalMob, cx: GoalContext, target: Seen): FloatArray {
        val p = mob.mover.position
        val q = target.feet
        val dx = p[0] - q[0]
        val dz = p[2] - q[2]
        val (low, high) = range
        if (low * low > dx * dx + dz * dz && heightLimit > kotlin.math.abs(p[1] - q[1])) {
            val away = mob.awayPosition(cx, horizontal, vertical, q)
            if (away != null && cx.terrain.clearBetween(mob.mover.eye(), away) && dist2(q, away) > dist2(p, q)) return away
        }
        if (cx.random.nextFloat() < 0.5f) return pointBehind(cx, target, spread, low, high)
        val d = FloatArray(3) { q[it] - p[it] }
        val length = sqrt(d.sumOf { (it * it).toDouble() }).toFloat()
        val k = length - ((low - high) * cx.random.nextFloat() + high)
        val n = normalize(d)
        return FloatArray(3) { p[it] + n[it] * k }
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        done = false
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        done = mob.mover.nav.done
    }
}
