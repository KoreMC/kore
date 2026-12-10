package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The swimming goals fish run, as Basalt ports BDS's: `swim_idle`,
 * `swim_wander` and `random_swim`, and the fish's own step, which flops it
 * about on land.
 */

private const val DEGREES = 57.295_776f

/** In water and not levitating: what every swim goal needs. */
private fun swimming(mob: GoalMob) = mob.mover.inWater && !mob.levitating

private fun water(terrain: Terrain, x: Int, y: Int, z: Int) = terrain.block(x, y, z)?.fluid == Fluid.WATER

/** The liquid at a block, its own or the one it holds: water, lava, or air for none. */
private fun liquidAt(terrain: Terrain, x: Int, y: Int, z: Int): Fluid? = terrain.fluid(x, y, z)?.fluid ?: terrain.block(x, y, z)?.fluid

private fun normalize(v: FloatArray): FloatArray {
    val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    return if (l < 1.0e-4f) FloatArray(3) else FloatArray(3) { v[it] / l }
}

private fun add(a: FloatArray, b: FloatArray) = FloatArray(3) { a[it] + b[it] }
private fun scale(v: FloatArray, k: Float) = FloatArray(3) { v[it] * k }

/** Entry `i` of BDS's 65536-entry sine table. */
private fun tableSin(i: Float): Float = sin((i.toInt() and 0xFFFF) * (Math.PI.toFloat() * 2f) / 65536f)

/** The way it faces through BDS's sine table, as it ended last tick. */
internal fun viewVector(mover: Mover): FloatArray {
    val rad = 0.017_453_292f
    val tableScale = 10_430.378f
    val quarter = 16_384f
    val a = (mover.yaw * -rad - Math.PI.toFloat()) * tableScale
    val pc = -tableSin(mover.pitch * -rad * tableScale + quarter)
    return floatArrayOf(tableSin(a) * pc, tableSin(mover.pitch * -rad * tableScale), tableSin(a + quarter) * pc)
}

/**
 * Where a line from [from] to [to] first enters a block's collision box,
 * or null for a clear way, as Basalt's clip.
 */
internal fun clipBlocks(terrain: Terrain, from: FloatArray, to: FloatArray): FloatArray? {
    var best: Float? = null
    fun test(x: Int, y: Int, z: Int) {
        val block = terrain.block(x, y, z) ?: return
        for (shape in block.shape) {
            val box = floatArrayOf(shape[0] + x, shape[1] + y, shape[2] + z, shape[3] + x, shape[4] + y, shape[5] + z)
            val t = entered(box, from, to) ?: continue
            if (best == null || t < best!!) best = t
        }
    }
    test(floorOf(from[0]), floorOf(from[1]), floorOf(from[2]))
    if (best == null) ray(from, to) { x, y, z -> test(x, y, z); best == null }
    return best?.let { t -> FloatArray(3) { from[it] + (to[it] - from[it]) * t } }
}

/** How far along [from] to [to] a line enters [box], or null if it misses it. */
private fun entered(box: FloatArray, from: FloatArray, to: FloatArray): Float? {
    var enter = 0f
    var exit = 1f
    for (axis in 0..2) {
        val d = to[axis] - from[axis]
        if (kotlin.math.abs(d) < 1e-9f) {
            if (from[axis] < box[axis] || from[axis] > box[axis + 3]) return null
            continue
        }
        val near = (box[axis] - from[axis]) / d
        val far = (box[axis + 3] - from[axis]) / d
        enter = maxOf(enter, minOf(near, far))
        exit = minOf(exit, maxOf(near, far))
        if (enter > exit) return null
    }
    return enter
}

/** `behavior.swim_idle`, as Basalt's SwimIdle: a swimmer with no path stops a while, by its chance. */
class SwimIdleGoal(v: JsonElement?) : Goal(MOVE) {
    private val idle = (v.at("idle_time").float(5f) * 20f).toInt()
    private val rate = v.at("success_rate").float(0.1f)
    private var ticks = 0

    override fun canUse(mob: GoalMob, cx: GoalContext) = swimming(mob) && mob.mover.nav.done && rate > cx.random.nextFloat()
    override fun canContinue(mob: GoalMob, cx: GoalContext) = swimming(mob) && ticks < idle

    override fun start(mob: GoalMob, cx: GoalContext) {
        ticks = 0
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        ticks++
    }
}

/**
 * `behavior.swim_wander`, as Basalt's SwimWander: a swimmer with no path
 * swims on the way it faces, turning off from a wall ahead or to either
 * side, and pushed off the blocks round it, keeping under the surface.
 */
class SwimWanderGoal(v: JsonElement?) : Goal(MOVE) {
    private val chance = v.at("interval").float(0.00833f)
    private val lookAhead = v.at("look_ahead").float(5f)
    private val speed = v.at("speed_multiplier").float(1f)
    private val time = (v.at("wander_time").float(5f) * 20f).toInt()
    private var ticks = 0
    private var dir = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!swimming(mob)) return false
        val p = mob.mover.position
        val (x, y, z) = Triple(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
        val near = NEIGHBOURS.any { d -> water(cx.terrain, x + d[0], y + d[1], z + d[2]) }
        if (!near || !mob.mover.nav.done || chance <= cx.random.nextFloat()) return false
        steer(mob, cx)
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.mover.nav.done && ticks < time && swimming(mob)) return true
        ticks = 0
        return false
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        ticks = 0
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        ticks++
        steer(mob, cx)
        val m = mob.mover
        val p = m.position
        if (liquidAt(cx.terrain, floorOf(p[0]), floorOf(p[1] + 1f), floorOf(p[2])) != Fluid.WATER) dir[1] -= SINK
        val v = m.velocity
        val t = normalize(FloatArray(3) { (dir[it] - v[it]) * BLEND + v[it] })
        val s = m.traits.body.underwater * speed
        for (axis in 0..2) v[axis] += t[axis] * s
        val want = atan2(dir[0], dir[2]) * -DEGREES
        val turn = ((want - m.yaw + 180f) % 360f + 360f) % 360f
        m.yaw += (turn - 180f).coerceIn(-MAX_TURN, MAX_TURN)
    }

    private fun steer(mob: GoalMob, cx: GoalContext) {
        val p = mob.mover.position
        var d = viewVector(mob.mover)
        val l = lookAhead
        val left = floatArrayOf(SIDE_COS * d[0] + SIDE_SIN * d[2], 0f, -SIDE_SIN * d[0] + SIDE_COS * d[2])
        val right = floatArrayOf(SIDE_COS * d[0] - SIDE_SIN * d[2], 0f, SIDE_SIN * d[0] + SIDE_COS * d[2])
        val short = l - SIDE_SHORT
        val blocked = clipBlocks(cx.terrain, p, add(p, scale(d, l))) != null ||
            clipBlocks(cx.terrain, p, add(p, scale(left, short))) != null ||
            clipBlocks(cx.terrain, p, add(p, scale(right, short))) != null
        if (blocked) d = wayOut(cx, p, d, l)
        dir = add(d, push(mob, cx, p))
    }

    private fun wayOut(cx: GoalContext, p: FloatArray, d: FloatArray, l: Float): FloatArray {
        var best = FloatArray(3)
        var bestAngle = Float.MAX_VALUE
        var clear = false
        for (x in -1..1) for (y in -1..1) for (z in -1..1) {
            if (x == 0 && y == 0 && z == 0) continue
            val dir = normalize(floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat()))
            val hit = clipBlocks(cx.terrain, p, add(p, scale(dir, l)))
            if (hit == null) {
                val a = acos(dir[2] * d[2] + (d[0] * dir[0] + d[1] * dir[1]))
                if (bestAngle > a) {
                    best = dir
                    bestAngle = a
                    clear = true
                }
            } else if (!clear && dist2(hit, p) > Float.MIN_VALUE) {
                best = dir
            }
        }
        return if (best.all { it == 0f }) scale(d, -1f) else scale(best, TURN_BACK)
    }

    private fun push(mob: GoalMob, cx: GoalContext, p: FloatArray): FloatArray {
        var sum = FloatArray(3)
        for (ox in floatArrayOf(-PUSH_OFFSET, PUSH_OFFSET)) for (oy in floatArrayOf(-PUSH_OFFSET, PUSH_OFFSET)) for (oz in floatArrayOf(-PUSH_OFFSET, PUSH_OFFSET)) {
            val c = floatArrayOf(p[0] + ox, p[1] + oy, p[2] + oz)
            val block = cx.terrain.block(floorOf(c[0]), floorOf(c[1]), floorOf(c[2])) ?: continue
            val blocks = block.solid && block.fluid == null
            if (!blocks && (!mob.mover.inWater || !block.isAir || liquidAt(cx.terrain, floorOf(c[0]), floorOf(c[1]), floorOf(c[2])) != null)) continue
            val n = normalize(FloatArray(3) { p[it] - c[it] })
            // As BDS has it, the line runs from the mob to the far side of the world's origin.
            if (clipBlocks(cx.terrain, p, scale(n, -1f)) != null) sum = add(sum, n)
        }
        return if (sum.all { it == 0f }) sum else scale(normalize(sum), PUSH)
    }

    private companion object {
        const val SIDE_COS = 0.965_925_8f
        const val SIDE_SIN = 0.258_819_04f
        const val SIDE_SHORT = 1.5f
        const val BLEND = 0.22f
        const val PUSH = 1.2f
        const val PUSH_OFFSET = 0.5f
        const val SINK = 0.5f
        const val MAX_TURN = 12f
        const val TURN_BACK = 2f
        val NEIGHBOURS = arrayOf(intArrayOf(0, 1, 0), intArrayOf(0, -1, 0), intArrayOf(0, 0, -1), intArrayOf(0, 0, 1), intArrayOf(-1, 0, 0), intArrayOf(1, 0, 0))
    }
}

/**
 * `behavior.random_swim`, as Basalt's RandomSwim: now and then a swimmer
 * picks a spot in the water round it, under the surface and above the
 * floor, not too steep a way off, and paths there.
 */
class RandomSwimGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val interval = v.at("interval").int(120)
    private val xz = maxOf(v.at("xz_dist").int(10), 1)
    private val y = maxOf(v.at("y_dist").int(7), 1)
    private val avoidSurface = v.at("avoid_surface").boolean(true)
    private var to = FloatArray(3)
    private var done = false

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!swimming(mob) || mob.riding) return false
        if (interval != 0 && cx.random.nextInt(interval) != 0) return false
        to = position(mob, cx) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = swimming(mob) && !done

    override fun start(mob: GoalMob, cx: GoalContext) {
        done = !mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        done = false
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        done = mob.mover.nav.done
    }

    private fun position(mob: GoalMob, cx: GoalContext): FloatArray? {
        if (!overWater(mob, cx)) return null
        var at = FloatArray(3)
        var found = false
        val limit = cx.terrain.top.toFloat()
        for (attempt in 0 until TRIES) {
            val spot = mob.landPosition(cx, xz, y)
            found = spot != null
            if (spot != null) at = spot
            val (x, z) = floorOf(at[0]) to floorOf(at[2])
            val floor = aboveTopSolid(cx.terrain, x, floorOf(at[1]), z).toFloat()
            var top = floor
            if (limit > floor) {
                while (water(cx.terrain, x, top.toInt(), z)) {
                    top += 1f
                    if (limit <= top) break
                }
                if (limit > top) top -= 1f
            }
            val high = top - SURFACE_GAP
            val my = mob.mover.position[1]
            var low = maxOf(top - DEPTH, my - y)
            if (low <= floor) low = floor + FLOOR_PAD
            at[1] = (maxOf(minOf(high, my + y), low) - low) * cx.random.nextFloat() + low
            if (low <= high) break
        }
        return finish(mob, cx, at, found)
    }

    private fun finish(mob: GoalMob, cx: GoalContext, at: FloatArray, found: Boolean): FloatArray? {
        if (!found) return null
        val c = if (avoidSurface) IntArray(3) { ceil(at[it]).toInt() } else IntArray(3) { floor(at[it]).toInt() }
        if (liquidAt(cx.terrain, c[0], c[1], c[2]) != Fluid.WATER) return null
        val p = mob.mover.position
        val (dx, dz) = (at[0] - p[0]) to (at[2] - p[2])
        val pitch = kotlin.math.abs(atan2(at[1] - p[1], sqrt(dz * dz + dx * dx)) * -DEGREES)
        if (pitch > MAX_PITCH && pitch < MIN_PITCH) return null
        return at
    }

    internal companion object {
        const val TRIES = 30
        const val SURFACE_GAP = 1.5f
        const val DEPTH = 20f
        const val FLOOR_PAD = 0.5f
        const val MAX_PITCH = 50f
        const val MIN_PITCH = 130f

        /** In water, or over it with only air between. */
        fun overWater(mob: GoalMob, cx: GoalContext): Boolean {
            if (mob.mover.inWater) return true
            val p = mob.mover.position
            val (x, z) = floorOf(p[0]) to floorOf(p[2])
            var y = floorOf(p[1]) - 1
            while (y > cx.terrain.bottom) {
                val block = cx.terrain.block(x, y, z) ?: return false
                val liquid = liquidAt(cx.terrain, x, y, z)
                if (liquid == null && block.isAir) y-- else return liquid == Fluid.WATER
            }
            return false
        }
    }
}

/** The height over the first solid block at or below [y], the world's floor for none. */
internal fun aboveTopSolid(terrain: Terrain, x: Int, y: Int, z: Int): Int {
    var at = minOf(y, terrain.top - 1)
    while (at >= terrain.bottom) {
        if (terrain.block(x, at, z)?.solid == true) return at + 1
        at--
    }
    return terrain.bottom
}

/** What a fish's flop is: 0.1 of a random push sideways, and a lift of 0.5; out of a flop, 0.1 off its rise a tick but under water. */
private const val FLOP_SIDEWAYS = 0.1f
private const val FLOP_LIFT = 0.5f
private const val FISH_SINK = 0.1f

/**
 * The fish's step, as Basalt's fish_step: out of the water and on the
 * ground it flops, turning to a random yaw and hopping; otherwise it loses
 * 0.1 of its rise a tick unless the block over its feet is water, which
 * keeps it in the water. True when it flopped.
 */
fun Mover.fishStep(terrain: Terrain, random: kotlin.random.Random): Boolean {
    if (onGround && !inWater) {
        velocity[1] = FLOP_LIFT
        velocity[0] += (random.nextFloat() * 2f - 1f) * FLOP_SIDEWAYS
        velocity[2] += (random.nextFloat() * 2f - 1f) * FLOP_SIDEWAYS
        yaw = random.nextFloat() * 360f
        return true
    }
    if (terrain.block(floorOf(position[0]), floorOf(position[1] + 1f), floorOf(position[2]))?.fluid != Fluid.WATER) velocity[1] -= FISH_SINK
    return false
}
