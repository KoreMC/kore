package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * The dolphin's goals, as Basalt ports BDS's: swimming up for air,
 * breaching, and swimming beside a player.
 */

private fun flooredOf(p: FloatArray) = intArrayOf(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())

/** In water and not levitating, as every swim goal needs. */
private fun swimmingNow(mob: GoalMob) = mob.mover.inWater && !mob.levitating

private fun unit(v: FloatArray): FloatArray {
    val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    return if (l < 1.0e-4f) FloatArray(3) else FloatArray(3) { v[it] / l }
}

/**
 * `behavior.swim_up_for_breath`: a mob running out of air swims to an air
 * block just above the liquid. It starts below 150 air, or five more for
 * each layer up to the nearest surface.
 */
class SwimUpForBreathGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_mod").float(1.4f)
    private val radius = v.at("search_radius").int(4)
    private val height = v.at("search_height").int(16)
    /** The liquid below the air it looks for; null is any. */
    private val material: Fluid? = when (v.at("material_type")?.text ?: "water") {
        "water" -> Fluid.WATER
        "lava" -> Fluid.LAVA
        else -> null
    }
    private val any = (v.at("material_type")?.text ?: "water").let { it != "water" && it != "lava" }
    private var target = FloatArray(3)
    private var found = false
    private var threshold = 0

    /** Air over the liquid at a block. */
    private fun surface(terrain: Terrain, x: Int, y: Int, z: Int): Boolean {
        if (terrain.block(x, y, z)?.isAir != true) return false
        return any || terrain.block(x, y - 1, z)?.fluid == material
    }

    /** The layers from the mob up to the first with a surface cell; 0 when there's none under the top. */
    private fun layersUp(mob: GoalMob, terrain: Terrain): Int {
        val p = mob.mover.position
        val top = terrain.top.toFloat()
        var y = p[1]
        var k = 0
        while (top > y) {
            for (dx in -radius..radius) for (dz in -radius..radius) {
                if (surface(terrain, floor(dx + p[0]).toInt(), floor(y).toInt(), floor(dz + p[2]).toInt())) return k
            }
            y += 1f
            k++
        }
        return 0
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        threshold = maxOf(MIN_AIR, AIR_PER_LAYER * layersUp(mob, cx.terrain))
        return threshold > mob.air
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = threshold > mob.air

    override fun start(mob: GoalMob, cx: GoalContext) {
        target = FloatArray(3)
        find(mob, cx)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (!mob.mover.nav.done) return
        if (found) {
            mob.mover.moveTo(cx.finder, cx.terrain, target, speed)
            return
        }
        find(mob, cx)
    }

    /** The surface cells of the first layer up that has any, the last of them within the radius by x and z distance taken. */
    private fun find(mob: GoalMob, cx: GoalContext) {
        val p = mob.mover.position
        val at = flooredOf(p)
        val spots = ArrayList<IntArray>()
        var k = 0
        while (height >= 0 && k <= height && spots.isEmpty()) {
            for (dx in -radius..radius) for (dz in -radius..radius) {
                val c = intArrayOf(at[0] + dx, at[1] + k, at[2] + dz)
                if (surface(cx.terrain, c[0], c[1], c[2])) spots += c
            }
            k++
        }
        found = spots.isNotEmpty()
        if (!found) target = floatArrayOf(p[0], height + p[1], p[2])
        for (c in spots) {
            if (abs(c[0] - at[0]) + abs(c[2] - at[2]) > radius) continue
            if (!c.contentEquals(flooredOf(target))) target = floatArrayOf(c[0].toFloat(), c[1].toFloat(), c[2].toFloat())
        }
        mob.mover.moveTo(cx.finder, cx.terrain, target, speed)
    }

    private companion object {
        const val MIN_AIR = 150
        const val AIR_PER_LAYER = 5
    }
}

/**
 * `behavior.random_breach`: a swimmer heads for the air just above the
 * surface at a random spot, to jump out of the water.
 */
class RandomBreachGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val interval = v.at("interval").int(120)
    private val xz = maxOf(v.at("xz_dist").int(10), 1)
    private val y = maxOf(v.at("y_dist").int(7), 1)
    private val cooldown = (v.at("cooldown_time").float(0f) * 20f).toInt()
    private var wait = 0
    private var retries = 0
    private var wanted = FloatArray(3)

    /** The first air block over the water at a random spot, within its follow range. */
    private fun position(mob: GoalMob, cx: GoalContext): FloatArray? {
        if (!mob.mover.inWater) return null
        val p = mob.randomPosition(cx, xz, y) ?: return null
        val x = floor(p[0]).toInt()
        val z = floor(p[2]).toInt()
        val limit = cx.terrain.top.toFloat()
        fun water(at: Float) = cx.terrain.fluid(x, floor(at).toInt(), z)?.fluid == Fluid.WATER
        if (!water(p[1]) || limit <= p[1] + 1f) return null
        var up = p[1] + 1f
        while (water(up)) {
            up += 1f
            if (limit <= up) return null
        }
        if (cx.terrain.block(x, floor(up).toInt(), z)?.isAir != true) return null
        val at = floatArrayOf(p[0], up, p[2])
        return at.takeIf { sqrt(dist2(it, mob.mover.position)) <= mob.traits.followRange }
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.mover.inWater) return false
        if (wait > 0) {
            wait--
            return false
        }
        if (mob.riding || interval != 0 && cx.random.nextInt(interval) != 0) return false
        wanted = position(mob, cx) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.mover.inWater) return false
        if (!mob.mover.nav.done) return true
        if (flooredOf(mob.mover.position).contentEquals(flooredOf(wanted))) return false
        retries++
        if (retries - 1 > RETRIES) return false
        mob.mover.moveTo(cx.finder, cx.terrain, wanted, speed)
        return true
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, wanted, speed)
        retries = 0
    }

    /** A run that reached its end starts the cooldown. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        if (mob.mover.nav.done) wait = cooldown
    }

    private companion object {
        const val RETRIES = 2
    }
}

/**
 * `behavior.swim_with_entity`: now and then a swimming mob picks a swimming
 * or boating player nearby and swims beside them, catching up when it
 * falls behind.
 */
class SwimWithEntityGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val successRate = v.at("success_rate").float(0.1f)
    private val chanceToStop = v.at("chance_to_stop").float(0.0333f)
    private val interval = (v.at("state_check_interval").float(0.5f) * 20f).toInt()
    private val catchUpThreshold = v.at("catch_up_threshold").float(12f)
    private val matchThreshold = v.at("match_direction_threshold").float(2f)
    private val catchUpSpeed = v.at("catch_up_multiplier").float(2.5f)
    private val speed = v.at("speed_multiplier").float(1.5f)
    private val range = v.at("search_range").float(20f)
    private val stopDistance = v.at("stop_distance").float(5f)
    /** The entity_types filters, any of which must pass; none passes everyone. */
    private val types: List<Filter?> = when (val e = v.at("entity_types")) {
        is JsonArray -> e.map { Filter.of(it.at("filters")) }
        is JsonObject -> listOf(Filter.of(e["filters"]))
        else -> emptyList()
    }
    private var target: Long? = null
    private var timer = 0
    private var matching = false

    private fun takes(mob: GoalMob, seen: Seen) = types.isEmpty() || types.any { it == null || mob.passesWith(it, seen) }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!swimmingNow(mob) || successRate <= cx.random.nextFloat()) return false
        val b = mob.mover.bounds()
        val picks = cx.world.players.filter { seen ->
            val half = seen.width / 2f
            val o = floatArrayOf(seen.feet[0] - half, seen.feet[1], seen.feet[2] - half, seen.feet[0] + half, seen.feet[1] + seen.height, seen.feet[2] + half)
            val near = (0..2).all { o[it + 3] >= b[it] - range && o[it] <= b[it + 3] + range }
            seen.health > 0f && (seen.riding || seen.swimming) && near && takes(mob, seen)
        }
        if (picks.isEmpty()) return false
        target = picks[cx.random.nextInt(picks.size)].id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (!swimmingNow(mob)) return false
        val seen = target?.let(cx.world::find) ?: return false
        if (seen.health <= 0f) return false
        val m = seen.motion
        val still = m[2] * m[2] + (m[0] * m[0] + m[1] * m[1]) <= STILL
        if ((still || !seen.riding) && !seen.swimming && chanceToStop > cx.random.nextFloat()) return false
        if (!mob.mover.nav.done) return true
        return dist2(mob.mover.position, seen.feet) > stopDistance * stopDistance
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = 0
        matching = false
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = target?.let(cx.world::find) ?: return
        if (seen.health <= 0f) return
        timer--
        if (timer > 0) return
        timer = interval
        // A rider's motion is its boat's, which carries it.
        val d = unit(seen.motion)
        val side = unit(floatArrayOf(-d[2], 0f, d[0]))
        val at = mob.mover.position
        val tp = seen.feet
        val to = unit(FloatArray(3) { at[it] - tp[it] })
        var k = side[2] * to[2] + (side[0] * to[0] + side[1] * to[1])
        if (abs(k) <= FLAT) k = SIDE
        var base = IntArray(3) { floor(floor(tp[it]) + 0.5f + side[it] * k * SIDE_REACH).toInt() }
        base[1] -= 1
        fun ahead(from: IntArray, by: Float) = IntArray(3) { from[it] + floor(d[it] * by).toInt() }
        fun length(v: FloatArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        val away = length(FloatArray(3) { at[it] - tp[it] })
        val pace = if (matching) {
            base = ahead(base, MATCH_AHEAD)
            if (away > catchUpThreshold) {
                timer = 0
                matching = false
            }
            speed
        } else {
            base = ahead(base, CATCH_UP_AHEAD)
            if (length(FloatArray(3) { at[it] - base[it] }) < matchThreshold) {
                timer = 0
                matching = true
            }
            catchUpSpeed
        }
        mob.mover.moveTo(cx.finder, cx.terrain, floatArrayOf(base[0].toFloat(), base[1].toFloat(), base[2].toFloat()), pace)
    }

    private companion object {
        const val STILL = 0.1f
        const val FLAT = 1f / (1 shl 23)
        const val SIDE = 0.2f
        const val SIDE_REACH = 3f
        const val CATCH_UP_AHEAD = 2f
        const val MATCH_AHEAD = 6f
    }
}
