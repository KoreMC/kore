package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** The friction off the ground, and the share of a block's friction on it. */
private const val STEER_AIR_FRICTION = 0.91f
private const val GROUND_SHARE = 0.91f

/** The friction the game takes for air under the mob. */
private const val AIR_BLOCK_FRICTION = 0.6f
private const val FRICTION_NORM = 0.162_771_4f
private const val FRICTION_MIN = 0.000_000_119_209_29f

/** The squared move below which the mob doesn't move, and the highest step it jumps up. */
private const val MOVE_MIN2 = 0.0001f
private const val STEP_MAX = 1f
private const val RAD = 0.017_453_292f
private const val SIN_SCALE = 10_430.378f
private const val SIN_QUARTER = 16_384f

/** Degrees as -180 to 180. */
internal fun wrapDegrees(degrees: Float): Float {
    var d = degrees % 360f
    if (d >= 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}

/** Entry [i] of the game's 65536-entry sine table. */
private fun tableSin(i: Float): Float {
    val index = i.toInt() and 0xFFFF
    return sin(index * (2.0 * Math.PI) / 65536.0).toFloat()
}

/** The player riding [mob] who holds one of its control items, the last such rider first, as the game keeps the last lookup. */
private fun controller(mob: GoalMob, cx: GoalContext): Seen? =
    mob.seated.asReversed().filter { it.player }.firstNotNullOfOrNull { rider -> cx.world.players.firstOrNull { it.id == rider.id } }
        ?.takeIf { it.held in mob.traits.controlItems }

/**
 * `minecraft:behavior.controlled_by_player`, after Basalt: a player rides
 * the mob holding one of its `item_controllable` items, a carrot on a stick
 * for a pig, and it turns part of the way to where they look and walks on.
 * It steps up a block where it would bump one, as its own walk would.
 */
class ControlledByPlayerGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val rotation = v.at("fractional_rotation").float(0.5f)
    private val rotationLimit = v.at("fractional_rotation_limit").float(5f)
    private val speedMultiplier = v.at("mount_speed_multiplier").float(1f)

    /** The speed setting start gave the mob: its movement's base value, which a boost doesn't raise. */
    private var setting = 0f

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.traits.controlItems.isNotEmpty() && controller(mob, cx) != null

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        setting = mob.mover.speed() / mob.mover.speedScale
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val rider = controller(mob, cx) ?: return
        val m = mob.mover
        val turn = (wrapDegrees(rider.yaw - m.yaw) * rotation).coerceIn(-rotationLimit, rotationLimit)
        val yaw = wrapDegrees(turn + m.yaw)
        m.yaw = yaw
        m.headYaw = yaw
        val speed = m.speed() * speedMultiplier
        m.steerGround = setting
        stepUp(m, cx.terrain, yaw, speed)
        val f = m.travelSpeed
        val d2 = speed * speed
        if (d2 >= MOVE_MIN2) {
            val forward = speed * (f / maxOf(sqrt(d2), 1f))
            m.velocity[0] -= forward * sin(yaw * RAD)
            m.velocity[2] += forward * cos(yaw * RAD)
        }
    }

    /** A jump for a step half a width ahead higher than its auto step and at most a block, unless it's stairs it walks up from their low side. */
    private fun stepUp(m: Mover, terrain: Terrain, yaw: Float, speed: Float) {
        val p = m.position
        val friction = if (m.onGround) {
            val block = terrain.block(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())?.takeIf { !it.isAir }
            (block?.friction ?: AIR_BLOCK_FRICTION) * GROUND_SHARE
        } else {
            STEER_AIR_FRICTION
        }
        val k = if (abs(friction) >= FRICTION_MIN) FRICTION_NORM / (friction * friction * friction) else 0f
        val a = yaw * RAD * SIN_SCALE
        val reach = k * speed / maxOf(speed, 1f) * speed
        val dx = -tableSin(a) * reach
        val dz = tableSin(a + SIN_QUARTER) * reach
        val half = m.width * 0.5f
        fun signed(v: Float) = if (v < 0f) -half else half
        val (ox, oz) = if (abs(dx) <= abs(dz)) 0f to signed(dz) + dz else signed(dx) + dx to 0f
        val ahead = intArrayOf(floor(p[0] + ox).toInt(), floor(p[1]).toInt(), floor(p[2] + oz).toInt())
        if (ahead[0] == floor(p[0]).toInt() && ahead[2] == floor(p[2]).toInt()) return
        val block = terrain.block(ahead[0], ahead[1], ahead[2]) ?: return
        if (walksUp(block, p, ahead)) return
        val top = block.shape.maxOfOrNull { it[4] }?.let { ahead[1] + it } ?: 0f
        val step = top - p[1]
        if (step <= STEP_MAX && step > m.traits.body.step) m.jumping = true
    }

    /** Stairs, not upside down, met from their low side, which it walks up without jumping. */
    private fun walksUp(block: BlockFacts, p: FloatArray, at: IntArray): Boolean {
        if (!block.name.endsWith("_stairs")) return false
        val direction = (block.properties["weirdo_direction"] as? Number)?.toInt()?.takeIf { it in 0..3 } ?: return false
        if ((block.properties["upside_down_bit"] as? Boolean) == true || (block.properties["upside_down_bit"] as? Number)?.toInt() == 1) return false
        val dx = p[0] - (at[0] + 0.5f)
        val dz = p[2] - (at[2] + 0.5f)
        val side = if (abs(dx) > abs(dz)) {
            if (dx > 0f) 4 else 5
        } else if (dz > 0f) {
            2
        } else {
            3
        }
        return 5 - direction == side
    }
}

/**
 * `behavior.run_around_like_crazy`, after Basalt and the game's
 * RunAroundLikeCrazyGoal: an untamed mount with a player on its back runs
 * to random spots nearby, until they're thrown or it's tamed.
 */
class RunAroundLikeCrazyGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private var to = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.traits.flag(TAMED_FLAG) || mob.seated.firstOrNull()?.player != true) return false
        to = mob.landPosition(cx, 5, 4) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.nav.done && mob.seated.isNotEmpty()

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()
}

/** `behavior.player_ride_tamed`: it runs while a tame mount has a rider, holding its other moves off, and does nothing more. */
class PlayerRideTamedGoal : Goal(MOVE) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.traits.flag(TAMED_FLAG) && mob.seated.isNotEmpty()

    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)
}

/** The marker flag of a tame mob. */
private const val TAMED_FLAG = 28

/**
 * `behavior.random_look_around_and_sit`, after Basalt and the game's
 * RandomLookAroundAndSitGoal: by chance, out of water and with no one on
 * it, once its cooldown is over, the mob sits down and looks round its
 * first heading a few times, then gets up.
 */
class RandomLookSitGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val probability = v.at("probability").float(0.02f)
    private val angle = v.at("min_angle_of_view_horizontal").float(-180f) to v.at("max_angle_of_view_horizontal").float(180f)
    private val lookTime = v.at("min_look_time").int(20) to v.at("max_look_time").int(40)
    private val lookCount = v.at("min_look_count").int(1) to v.at("max_look_count").int(2)
    private val cooldown = v.at("random_look_around_cooldown").int(0)
    private var initial = 0f
    private var look = 0f
    private var timer = 0
    private var looks = 0
    private var next = 0L

    private fun draw(cx: GoalContext, range: Pair<Int, Int>) = if (range.second > range.first) range.first + cx.random.nextInt(range.second - range.first) else range.first

    private fun turn(cx: GoalContext) = (angle.second - angle.first) * cx.random.nextFloat() + angle.first + initial

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.seated.isNotEmpty() || mob.sitting || mob.mover.inWater) return false
        return probability > cx.random.nextFloat() && cx.world.tick > next
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = looks > 0 && !mob.mover.inWater && mob.seated.isEmpty()

    override fun start(mob: GoalMob, cx: GoalContext) {
        initial = mob.mover.bodyYaw
        look = turn(cx)
        timer = draw(cx, lookTime)
        looks = draw(cx, lookCount)
        mob.mover.stopNav()
        mob.sit(true)
        cx.acts += GoalAct.Event(START_SITTING)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.sit(false)
        cx.acts += GoalAct.Event(STOP_SITTING)
        next = cx.world.tick + TICKS_PER_SECOND * maxOf(0, cooldown)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        timer--
        val m = mob.mover
        val angle = look * 0.017_453_292f
        val eye = m.eye()
        m.lookAt(floatArrayOf(eye[0] - sin(angle) * 4f, eye[1], eye[2] + cos(angle) * 4f), 180f, 40f)
        if (timer <= 0) {
            looks--
            look = turn(cx)
            timer = draw(cx, lookTime)
        }
    }

    private companion object {
        const val START_SITTING = "minecraft:start_sitting"
        const val STOP_SITTING = "minecraft:stop_sitting"
        const val TICKS_PER_SECOND = 20
    }
}
