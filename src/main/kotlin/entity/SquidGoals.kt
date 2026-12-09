package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The squid's goals and its swim, as Basalt ports BDS's: each goal sets
 * the way the squid swims, a twentieth of it a tick, and its step eases its
 * velocity towards that way, turning its body and pitching it as it goes.
 * Out of the water it falls and drifts no more. The goals take no controls.
 */

private const val IDLE_REPICK = 200
private const val SWIM_TICKS = 20f
private const val IDLE_SPEED = 0.5f
private const val IDLE_DEPTH = 0.1f
private const val SURFACE_GAP = 1.5f
private const val RANGE_DEPTH = 5f
private const val ABOVE_FLOOR = 0.5f
private const val DIVE_SPEED = 0.5f
private const val FLAT_SPEED = 0.2f
private const val FLAT_RISE = 0.1f
private const val AWAY_CHECK = 5f
private const val AWAY_SPEED = 0.0025f
private const val FLEE_RANGE2 = 100f
private const val FLEE_CHECK = 3f
private const val FLEE_FAR = 5f
private const val FLEE_SPEED = 3f
private const val FLEE_EVERY = 10
private const val FLEE_AT = 5
private const val FLEE_PARTICLE = "minecraft:squid_flee_particle"
private const val WALL_COS = 0.866_025_4f
private const val WALL_SIN = 0.5f
private const val STEER = 0.22f
private const val TURN = 0.1f
private const val GRAVITY = 0.08f
private const val AIR_DRAG = 0.98f
private const val DEGREES = 57.295_78f

/** The way a squid swims, a tick's worth, and its pitch. */
class SquidSwim {
    var dir = FloatArray(3)
    var pitch = 0f
}

private fun perTick(v: FloatArray) = FloatArray(3) { v[it] / SWIM_TICKS }
private fun scale(v: FloatArray, k: Float) = FloatArray(3) { v[it] * k }
private fun add(a: FloatArray, b: FloatArray) = FloatArray(3) { a[it] + b[it] }
private fun tableSin(i: Float): Float = sin((i.toInt() and 0xFFFF) * (Math.PI.toFloat() * 2f) / 65536f)

/** The heights it swims between: 1.5 under the surface over it down to 5 under, kept 0.5 off the floor. */
private fun swimRange(terrain: Terrain, p: FloatArray): Pair<Float, Float> {
    val (x, z) = floorOf(p[0]) to floorOf(p[2])
    var y = floorOf(p[1])
    val top = aboveTopSolid(terrain, x, terrain.top - 1, z).toFloat()
    while (y < terrain.top && terrain.block(x, y, z)?.fluid == Fluid.WATER) y++
    var low = y - RANGE_DEPTH
    var high = y - SURFACE_GAP
    if (top > high) high = top + ABOVE_FLOOR
    if (top > low) low = top + ABOVE_FLOOR
    return low to high
}

/** A way along the flat at a random angle, a little up or down. */
private fun flatDir(random: kotlin.random.Random): FloatArray {
    val tableScale = 10_430.378f
    val quarter = 16_384f
    val f = random.nextFloat()
    val a = (f * Math.PI.toFloat() + f * Math.PI.toFloat()) * tableScale
    val x = tableSin(a + quarter) * FLAT_SPEED
    val y = random.nextFloat() * FLAT_SPEED - FLAT_RISE
    return floatArrayOf(x, y, FLAT_SPEED * tableSin(a))
}

/** The way [d] goes, turned off 30 degrees to whichever side is clear of a wall within [dist]; whether both sides were blocked. */
private fun wallCheck(cx: GoalContext, p: FloatArray, d: FloatArray, dist: Float): Pair<FloatArray, Boolean> {
    val l2 = d[2] * d[2] + (d[0] * d[0] + d[1] * d[1])
    if (l2 <= 0f) return d to false
    val n = scale(d, 1f / sqrt(l2))
    if (clipBlocks(cx.terrain, p, add(p, scale(n, dist))) == null) return n to false
    val a = floatArrayOf(WALL_SIN * n[2] + WALL_COS * n[0], 0f, WALL_COS * n[2] - WALL_SIN * n[0])
    val b = floatArrayOf(WALL_COS * n[0] - WALL_SIN * n[2], 0f, WALL_COS * n[2] + WALL_SIN * n[0])
    val aHit = clipBlocks(cx.terrain, p, add(p, scale(a, dist)))
    val bHit = clipBlocks(cx.terrain, p, add(p, scale(b, dist)))
    return when {
        aHit != null && bHit != null -> (if (dist2(bHit, p) <= dist2(aHit, p)) a else b) to true
        aHit != null -> b to false
        bHit != null -> a to false
        else -> (if (cx.random.nextInt(1 shl 28) >= 1 shl 27) a else b) to false
    }
}

/** The squid's goals: `squid_idle`, `squid_dive`, `squid_out_of_water`, `squid_move_away_from_ground` and `squid_flee`. */
class SquidGoal(private val name: String, @Suppress("UNUSED_PARAMETER") v: JsonElement?) : Goal(0) {
    private var timer = 0

    private fun attacker(mob: GoalMob, cx: GoalContext): Seen? = mob.brain.hurtBy?.first?.let(cx.world::find)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val m = mob.mover
        return when (name) {
            "squid_idle" -> m.inWater
            "squid_dive" -> !m.inWater && cx.terrain.block(floorOf(m.position[0]), floorOf(m.position[1]) - 1, floorOf(m.position[2]))?.ground != true
            "squid_out_of_water" -> !m.inWater
            "squid_move_away_from_ground" -> m.bumped || m.vertical
            else -> attacker(mob, cx)?.let { m.inWater && dist2(m.position, it.feet) < FLEE_RANGE2 } == true
        }
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)

    override fun start(mob: GoalMob, cx: GoalContext) {
        val swim = mob.squidSwim ?: return
        when (name) {
            "squid_idle" -> timer = IDLE_REPICK
            "squid_dive" -> {
                val a = cx.random.nextFloat() - 0.5f
                val b = cx.random.nextFloat() - 0.5f
                val l = sqrt(b * b + (a * a + 1f))
                swim.dir = perTick(if (l >= 1.0e-4f) scale(floatArrayOf(a / l, -1f / l, b / l), DIVE_SPEED) else FloatArray(3))
            }
            "squid_out_of_water" -> swim.dir = flatDir(cx.random)
            "squid_move_away_from_ground" -> {
                val (d, _) = wallCheck(cx, mob.mover.position, flatDir(cx.random), AWAY_CHECK)
                swim.dir = scale(d, AWAY_SPEED)
            }
            else -> timer = 0
        }
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val swim = mob.squidSwim ?: return
        val p = mob.mover.position
        when (name) {
            "squid_idle" -> {
                val (low, high) = swimRange(cx.terrain, p)
                val t = timer++
                if (t < IDLE_REPICK && (p[1] <= high || swim.dir[1] <= 0f)) return
                timer = 0
                val x = cx.random.nextFloat() - 0.5f
                cx.random.nextFloat()
                val z = cx.random.nextFloat() - 0.5f
                var y = (((high - low) * cx.random.nextFloat() + low) - p[1]) * IDLE_DEPTH
                var s = 1f
                val l2 = z * z + (x * x + y * y)
                if (l2 > 0f) {
                    s = IDLE_SPEED / sqrt(l2)
                    y *= s
                }
                swim.dir = perTick(floatArrayOf(x * s, y, z * s))
            }
            "squid_flee" -> {
                timer++
                val seen = attacker(mob, cx) ?: return
                val (_, high) = swimRange(cx.terrain, p)
                val away = FloatArray(3) { p[it] - seen.feet[it] }
                var (d, blocked) = wallCheck(cx, p, away, FLEE_CHECK)
                if (!blocked) {
                    val l2 = d[2] * d[2] + (d[0] * d[0] + d[1] * d[1])
                    if (l2 > 0f) {
                        val l = sqrt(l2)
                        d = scale(d, 1f / l)
                        val k = if (l > FLEE_FAR) (l - FLEE_FAR) / -FLEE_FAR + FLEE_SPEED else FLEE_SPEED
                        if (k > 0f) d = scale(d, k)
                    }
                    if (p[1] > high && d[1] > 0f) d[1] = 0f
                    swim.dir = perTick(d)
                }
                if (timer % FLEE_EVERY == FLEE_AT) cx.acts += GoalAct.Particle(FLEE_PARTICLE)
            }
        }
    }
}

/**
 * The squid's step after its move, as Basalt's squid_step: in water, its
 * velocity eases 0.22 of the way to its swim; out of it, it stops across
 * and falls. Its body turns a tenth of the way to the way it goes, and its
 * pitch likewise.
 */
fun Mover.squidStep(swim: SquidSwim, levitating: Boolean) {
    val inside = inWater && !levitating
    val v = velocity
    if (inside) {
        for (axis in 0..2) v[axis] += (swim.dir[axis] - v[axis]) * STEER
    } else {
        v[0] = 0f
        v[2] = 0f
        swim.dir[1] = 0f
        v[1] = (v[1] - GRAVITY) * AIR_DRAG
    }
    val dir = if (inside) v else swim.dir
    val h = sqrt(dir[0] * dir[0] + dir[2] * dir[2])
    val turned = bodyYaw + ((-atan2(dir[0], dir[2])) * DEGREES - bodyYaw) * TURN
    bodyYaw = turned
    yaw = turned
    swim.pitch += ((-atan2(h, dir[1])) * DEGREES - swim.pitch) * TURN
    pitch = swim.pitch
}
