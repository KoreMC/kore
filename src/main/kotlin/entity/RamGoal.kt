package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/** Actor flag 97, RamAttack: raised from the wind-up to the end. */
const val RAM_ATTACK_FLAG = 97

/** The horns a grown goat has. */
const val GOAT_HORNS = 2

/**
 * `behavior.ram_attack`, ported from Basalt's ram.rs: the goat backs off in
 * line with its target, turns to face it, waits, and charges, knocking the
 * first mob or player in its way along the ram. A horn breaks off against
 * the block past the target when the ram ends against it.
 */
class RamAttackGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private enum class State { TO_START, TURNING, CHECKING, WINDING_UP, RAMMING, SETTLING, DONE }

    /** A run-up spot in one direction from the target. */
    private class Spot(val direction: Int) {
        var at = FloatArray(3)
        var distance = 0f
        var valid = false
    }

    private val ramDistance = v.at("ram_distance").int(7)
    private val minRamDistance = v.at("min_ram_distance").int(4)
    private val force = v.at("knockback_force").float(5f)
    private val height = v.at("knockback_height").float(0.1f)
    private val babyModifier = v.at("baby_knockback_modifier").float(1f / 3f)
    private val runSpeed = v.at("run_speed").float(1f)
    private val ramSpeed = v.at("ram_speed").float(2f)
    private val preRamSound = v.at("pre_ram_sound").text
    private val impactSound = v.at("ram_impact_sound").text
    private val cooldownRange = v.at("cooldown_range").range(10f to 20f)
    private val onStart = v.at("on_start").let { if (it is JsonArray) it.firstOrNull()?.let(Trigger::parse) else Trigger.parse(it) }

    private var state = State.DONE
    private var start = FloatArray(3)
    private var dest = FloatArray(3)
    private var direction = FloatArray(2)
    private var wait = 0L
    private var ramUntil = 0L
    private var settle = 0L
    private var pathEnd = 0L
    private var spots = emptyList<Spot>()
    private var target: Long? = null
    private var hit = false
    /** The tick the next ram may start; BDS rolls the first as it builds the goal. */
    private var cooldown: Long? = null
    /** The block past the target breaks a horn off. */
    private var horn = false

    /** A random time in the range from now. */
    private fun rollCooldown(cx: GoalContext) {
        val (low, high) = cooldownRange
        val ticks = (((high - low) * cx.random.nextFloat() + low) * 20f).toInt()
        cooldown = cx.world.tick + maxOf(ticks, 0)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cooldown == null) rollCooldown(cx)
        if ((cooldown ?: 0) > cx.world.tick) return false
        return mob.brain.target?.let(cx.world::find) != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = state != State.DONE

    override fun start(mob: GoalMob, cx: GoalContext) {
        state = State.DONE
        onStart?.let(mob::runTrigger)
        val seen = mob.brain.target?.let(cx.world::find) ?: return
        target = seen.id
        if (initiate(mob, cx)) state = State.TO_START
        pathEnd = cx.world.tick + PATH_TIME
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        mob.brain.setFlag(RAM_ATTACK_FLAG, false)
        target = null
        horn = false
        state = State.DONE
        spots = emptyList()
        hit = false
        rollCooldown(cx)
    }

    private fun target(cx: GoalContext) = target?.let(cx.world::find)

    /** The run-up spots in line with the target, the nearest walked to. Like BDS it drops the mob's target; the goal keeps its own. */
    private fun initiate(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = target(cx) ?: return false
        dest = centre(seen.feet)
        mob.brain.target = null
        val made = listOf(PLUS_X, MINUS_X, PLUS_Z, MINUS_Z).map(::Spot)
        for (spot in made) if (!walkOut(mob, cx, spot)) return false
        spots = made.sortedBy { it.distance }
        val spot = spots.firstOrNull { it.valid } ?: return false
        start = spot.at
        mob.mover.moveTo(cx.finder, cx.terrain, start, runSpeed)
        mob.mover.nav.lastReach2 = END_REACH2
        return true
    }

    /** Steps away from the target while the ground holds and the mob fits, keeping the farthest step at or past min_ram_distance. False when the target's own block fails. */
    private fun walkOut(mob: GoalMob, cx: GoalContext, spot: Spot): Boolean {
        var x = dest[0]
        val y = dest[1]
        var z = dest[2]
        if (!pathable(mob, cx, x, y, z)) return false
        val feet = centre(mob.mover.position)
        for (i in 0 until ramDistance) {
            when (spot.direction) {
                MINUS_Z -> z -= 1f
                PLUS_Z -> z += 1f
                MINUS_X -> x -= 1f
                else -> x += 1f
            }
            if (!pathable(mob, cx, x, y, z)) return true
            if (i + 1 < minRamDistance) continue
            spot.at = floatArrayOf(x, y, z)
            val d = floatArrayOf(feet[0] - x, feet[1] - y, feet[2] - z)
            spot.distance = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
            spot.valid = true
        }
        return true
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = target(cx)
        if (seen == null) {
            state = State.DONE
            finish(mob, cx)
            return
        }
        val now = cx.world.tick
        val m = mob.mover
        when (state) {
            State.TO_START -> toStart(mob, seen)
            State.TURNING -> {
                val p = m.position
                val yaw = Math.toDegrees(atan2((dest[0] - p[0]).toDouble(), (dest[2] - p[2]).toDouble())).toFloat() * -1f
                val turned = approach(m.yaw, yaw, MAX_TURN)
                m.yaw = turned
                m.bodyYaw = turned
                if (wrap180(turned - yaw + 180f) < FACED) state = State.CHECKING
            }
            State.CHECKING -> check(mob, cx, seen, now)
            State.WINDING_UP -> {
                if (now <= wait) return
                state = State.RAMMING
                m.controls.look = null
                m.moveTo(cx.finder, cx.terrain, dest, ramSpeed)
                m.nav.lastReach2 = END_REACH2
                ramUntil = now + RAM_TIME
                horn = mob.horns > 0 && hornBlock(cx, blockAhead(mob))
            }
            State.RAMMING -> ram(mob, cx, now)
            State.SETTLING -> {
                if (hit) state = State.DONE else knock(mob, cx)
                if (now > settle) impact(cx)
            }
            State.DONE -> finish(mob, cx)
        }
    }

    private fun finish(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(RAM_ATTACK_FLAG, false)
        rollCooldown(cx)
    }

    private fun toStart(mob: GoalMob, seen: Seen) {
        val m = mob.mover
        m.lookAt(seen.eye, LOOK_YAW, LOOK_PITCH)
        val p = m.position
        val dx = start[0] - p[0]
        val dz = start[2] - p[2]
        val middle = p[1] + m.height * 0.5f
        if (dx * dx + dz * dz <= AT_START2 && abs(start[1] - middle) < AT_START_Y) {
            val d = floatArrayOf(dest[0] - p[0], dest[1] - p[1], dest[2] - p[2])
            val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
            direction = if (length < 1e-4f) FloatArray(2) else floatArrayOf(d[0] / length, d[2] / length)
            m.stopNav()
            state = State.TURNING
            return
        }
        if (m.nav.done) state = State.DONE
    }

    /** Waits for the target to stay on its spot, then winds up; a target that moved gets a new run-up while there's time. */
    private fun check(mob: GoalMob, cx: GoalContext, seen: Seen, now: Long) {
        val middle = seen.feet[1] + seen.height * 0.5f
        val d = floatArrayOf(dest[0] - seen.feet[0], dest[1] - middle, dest[2] - seen.feet[2])
        if (sqrt(d[2] * d[2] + (d[0] * d[0] + d[1] * d[1])) < TARGET_STILL) {
            wait = now + WIND_UP
            preRamSound?.let { cx.acts += GoalAct.Sound(it) }
            mob.brain.setFlag(RAM_ATTACK_FLAG, true)
            state = State.WINDING_UP
            return
        }
        if (now < pathEnd && initiate(mob, cx)) {
            state = State.TO_START
            return
        }
        state = State.DONE
    }

    private fun ram(mob: GoalMob, cx: GoalContext, now: Long) {
        knock(mob, cx)
        val m = mob.mover
        if (dist2(dest, centre(m.position)) < SLOW_DIST2) m.nav.speed = SLOW_SPEED
        val p = m.position
        val at = floatArrayOf(p[0], p[1] + m.height * 0.5f, p[2])
        if (hit || sqrt(dist2(dest, at)) < ARRIVED) {
            m.stopNav()
            if (hit) {
                impact(cx)
                return
            }
            settle = now + SETTLE
            state = State.SETTLING
            return
        }
        if (m.nav.done || now > ramUntil) state = State.DONE
    }

    /** The horn drops where the ram ended against the block. */
    private fun impact(cx: GoalContext) {
        if (horn) cx.acts += GoalAct.DropHorn(dest.copyOf())
        horn = false
        state = State.DONE
    }

    /** The block past the target along the ram's main axis. */
    private fun blockAhead(mob: GoalMob): IntArray {
        val p = mob.mover.position
        var x = dest[0]
        val y = dest[1]
        var z = dest[2]
        val dx = roundAway(p[0] - x)
        val dz = roundAway(p[2] - z)
        if (abs(dx) <= abs(dz)) z += if (dz < 0) 1f else -1f else x += if (dx < 0) 1f else -1f
        return intArrayOf(floorOf(x), floorOf(y), floorOf(z))
    }

    /** The first one in the box the ram sweeps is hit and knocked along the ram by its speed. */
    private fun knock(mob: GoalMob, cx: GoalContext) {
        if (hit) return
        val m = mob.mover
        val p = m.position
        val d = floatArrayOf(dest[0] - p[0], dest[1] - p[1], dest[2] - p[2])
        val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        val unit = if (length < 1e-4f) FloatArray(3) else FloatArray(3) { d[it] / length }
        val ahead = FloatArray(3) { p[it] + unit[it] * REACH_AHEAD }
        val b = m.bounds()
        val low = FloatArray(3) { minOf(b[it], ahead[it]) }
        val high = FloatArray(3) { maxOf(b[it + 3], ahead[it]) }
        fun touches(seen: Seen): Boolean {
            val half = seen.width / 2f
            val t = floatArrayOf(seen.feet[0] - half, seen.feet[1], seen.feet[2] - half, seen.feet[0] + half, seen.feet[1] + seen.height, seen.feet[2] + half)
            return (0..2).all { t[it] < high[it] && t[it + 3] > low[it] }
        }
        val struck = cx.world.players.asSequence().filter { it.visible } + cx.world.kin.asSequence().filter { it.id != mob.id }.map { it.seen() }
        val seen = struck.firstOrNull(::touches) ?: return
        horn = false
        val v = m.velocity
        val speed = sqrt((v[0] * 20f) * (v[0] * 20f) + (v[1] * 20f) * (v[1] * 20f) + (v[2] * 20f) * (v[2] * 20f))
        var strength = minOf(maxOf(speed / SPEED_DIV, MIN_STRENGTH), MAX_STRENGTH)
        var f = force
        if (mob.traits.baby) f = maxOf(f * babyModifier, BABY_MIN_KNOCK)
        strength *= f
        cx.acts += GoalAct.Ram(seen.id, -direction[0], -direction[1], KNOCK_POWER * strength, height * strength, KNOCK_CAP)
        hit = true
        impactSound?.let { cx.acts += GoalAct.Sound(it) }
    }

    private companion object {
        const val PATH_TIME = 160L
        const val WIND_UP = 20L
        const val RAM_TIME = 140L
        const val SETTLE = 2L
        const val AT_START2 = 0.1024f
        const val AT_START_Y = 0.5f
        const val FACED = 1f
        const val TARGET_STILL = 1f
        const val END_REACH2 = 0.01f
        const val SLOW_DIST2 = 4f
        const val SLOW_SPEED = 0.75f
        const val ARRIVED = 0.7f
        const val REACH_AHEAD = 1.1f
        const val SPEED_DIV = 12f
        const val MIN_STRENGTH = 0.2f
        const val MAX_STRENGTH = 3f
        const val KNOCK_POWER = 0.4f
        const val KNOCK_CAP = 3f
        const val BABY_MIN_KNOCK = 1f
        const val LOOK_YAW = 10f
        const val LOOK_PITCH = 80f
        // The directions in BDS's order: -z, +z, -x, +x.
        const val MINUS_Z = 0
        const val PLUS_Z = 1
        const val MINUS_X = 2
        const val PLUS_X = 3
    }
}

private fun centre(p: FloatArray) = floatArrayOf(floor(p[0]) + 0.5f, floor(p[1]) + 0.5f, floor(p[2]) + 0.5f)

/** Rounds half away from zero, as Rust's round. */
private fun roundAway(v: Float) = (if (v < 0f) -floor(-v + 0.5f) else floor(v + 0.5f)).toInt()

private fun wrap180(a: Float): Float {
    var v = a % 360f
    if (v < 0f) v += 360f
    return abs(v - 180f)
}

/** A solid block below, and room for the mob's height. */
private fun pathable(mob: GoalMob, cx: GoalContext, x: Float, y: Float, z: Float): Boolean {
    val (bx, by, bz) = Triple(floorOf(x), floorOf(y), floorOf(z))
    if (cx.terrain.block(bx, by - 1, bz)?.solid != true) return false
    val h = ceil(mob.mover.height).toInt()
    return (0 until h).all { k -> cx.terrain.block(bx, by + k, bz)?.shape?.isEmpty() == true }
}

/** The woods whose logs break a goat's horn off. */
private val WOODS = setOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar")

/** The blocks a goat's horn breaks off against: the woods' logs unstripped, and stone, packed ice and the coal, copper, iron and emerald ores. */
private val HORN_BLOCKS = setOf("minecraft:stone", "minecraft:packed_ice", "minecraft:coal_ore", "minecraft:copper_ore", "minecraft:iron_ore", "minecraft:emerald_ore")

private fun hornBlock(cx: GoalContext, at: IntArray): Boolean {
    val name = cx.terrain.block(at[0], at[1], at[2])?.name ?: return false
    val log = name.removePrefix("minecraft:").takeIf { name.startsWith("minecraft:") && it.endsWith("_log") }?.removeSuffix("_log")
    return name in HORN_BLOCKS || log != null && log in WOODS
}
