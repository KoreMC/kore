package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import org.cloudburstmc.nbt.NbtMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * A spear's charge, after Basalt's port of the game's: the item's
 * `minecraft:kinetic_weapon`, the charge a mob carries while it runs, and
 * `behavior.use_kinetic_weapon`, which has a mob holding a spear close in,
 * charge through its target, run past it and turn for another go.
 */

/** One of `minecraft:kinetic_weapon`'s conditions: the least speed along its look, the least closing speed, both a second, and the ticks past the delay it holds for, null for ever. */
data class KineticConditions(val minSpeed: Float, val minRelativeSpeed: Float, val maxDuration: Int?) {
    /** Both speeds at least their least (an unset one, none) and the time not out. */
    fun met(speed: Float, relative: Float, ticks: Int, delay: Int): Boolean {
        fun atLeast(value: Float, least: Float) = value >= least || kotlin.math.abs(least) <= UNSET
        return atLeast(speed, minSpeed) && atLeast(relative, minRelativeSpeed) && (maxDuration == null || ticks < delay + maxDuration)
    }

    fun scaled(by: Float) = copy(minSpeed = minSpeed * by, minRelativeSpeed = minRelativeSpeed * by)

    private companion object {
        const val UNSET = 0.00000011920929f
    }
}

/**
 * An item's `minecraft:kinetic_weapon`, a spear's: how long after it's
 * raised it may hit, the reach along the look it hits in, the margin
 * targets' boxes grow by, how the closing speed turns into damage, and the
 * conditions for damage, a push and a dismount.
 */
data class KineticWeapon(
    val delay: Int,
    val reach: Pair<Float, Float>,
    /** The reach a player in creative hits in, if it differs. */
    val creativeReach: Pair<Float, Float>? = null,
    val margin: Float,
    val multiplier: Float,
    val modifier: Float,
    val damage: KineticConditions?,
    val knockback: KineticConditions?,
    val dismount: KineticConditions?,
) {
    companion object {
        private const val KINETIC = "minecraft:kinetic_weapon"
        private val parsed = ConcurrentHashMap<NbtMap, Any>()

        /** The weapon an item's components make it, or null for an item that isn't one. */
        fun of(components: NbtMap): KineticWeapon? = parsed.getOrPut(components) { parse(components) ?: Unit } as? KineticWeapon

        private fun parse(components: NbtMap): KineticWeapon? {
            val outer = components.getCompound("components", NbtMap.EMPTY).getCompound(KINETIC, null) ?: return null
            // The item data wraps the component in another of its name.
            val c = outer.getCompound(KINETIC, null) ?: outer
            fun NbtMap.number(name: String, fallback: Float) = (get(name) as? Number)?.toFloat() ?: fallback
            fun range(name: String) = c.getCompound(name, null)?.let { it.number("min", 0f) to it.number("max", 0f) }
            fun conditions(name: String) = c.getCompound(name, null)?.let {
                KineticConditions(it.number("min_speed", 0f), it.number("min_relative_speed", 0f), (it.get("max_duration") as? Number)?.toInt())
            }
            return KineticWeapon(
                maxOf(c.number("delay", 0f).toInt(), 0), range("reach") ?: (0f to 3f), range("creative_reach"), c.number("hitbox_margin", 0f),
                c.number("damage_multiplier", 1f), c.number("damage_modifier", 0f),
                conditions("damage_conditions"), conditions("knockback_conditions"), conditions("dismount_conditions"),
            )
        }
    }
}

/** What a charge does to one target this tick: the damage the closing speed adds, if the damage conditions hold, and whether it pushes and dismounts. */
data class KineticOutcome(val damage: Float?, val knockback: Boolean, val dismount: Boolean) {
    val any get() = damage != null || knockback || dismount
}

/**
 * The charge a mob carries while it runs, the game's
 * DealKineticDamageComponent: the weapon with its least speeds scaled, its
 * ticks, and when each target was last hit.
 */
class KineticCharge(weapon: KineticWeapon, speedScale: Float, creative: Boolean = false) {
    val weapon = weapon.copy(
        damage = weapon.damage?.scaled(speedScale), knockback = weapon.knockback?.scaled(speedScale), dismount = weapon.dismount?.scaled(speedScale),
    )
    /** The reach it hits in: the creative one for a player in creative. */
    val reach = weapon.creativeReach?.takeIf { creative } ?: weapon.reach
    var ticks = 0
    private val hits = HashMap<Long, Int>()
    /** Where it was last tick, for its speed. */
    var last: FloatArray? = null

    /** Past its delay, it may hit. */
    val active get() = ticks >= weapon.delay

    /** Every condition's time is out; one for ever never is. */
    val done: Boolean get() {
        var longest = 0
        for (c in listOfNotNull(weapon.damage, weapon.knockback, weapon.dismount)) longest = maxOf(longest, c.maxDuration ?: return false)
        return ticks >= weapon.delay + longest
    }

    /** A target hit within the last ten ticks is passed over. */
    fun mayHit(target: Long) = hits[target]?.let { ticks - it > REHIT_TICKS } ?: true

    fun hit(target: Long) {
        hits[target] = ticks
    }

    /** The conditions on a target, by its own speed along its look and the closing speed, both a second; the dismount only for a target that rides. */
    fun outcome(speed: Float, relative: Float, rides: Boolean): KineticOutcome {
        val w = weapon
        fun met(c: KineticConditions?) = c?.met(speed, relative, ticks, w.delay) == true
        val damage = if (met(w.damage)) maxOf(floor(w.multiplier * relative + w.modifier), 0f) else null
        return KineticOutcome(damage, met(w.knockback), rides && met(w.dismount))
    }

    private companion object {
        const val REHIT_TICKS = 10
    }
}

/** A tick's move as a speed along a unit look, a second. */
fun speedAlong(moved: FloatArray, look: FloatArray) = (0..2).sumOf { (moved[it] * TICKS_A_SECOND * look[it]).toDouble() }.toFloat()

/** The way a pitch and yaw, in degrees, look. */
fun lookOf(pitch: Float, yaw: Float): FloatArray {
    val p = Math.toRadians(pitch.toDouble())
    val y = Math.toRadians(yaw.toDouble())
    return floatArrayOf((-sin(y) * kotlin.math.cos(p)).toFloat(), (-sin(p)).toFloat(), (kotlin.math.cos(y) * kotlin.math.cos(p)).toFloat())
}

/** Where along [from] to [to], 0 to 1, the segment enters the box [low] to [high], if it meets it. */
fun segmentEnters(from: FloatArray, to: FloatArray, low: FloatArray, high: FloatArray): Float? {
    var near = 0f
    var far = 1f
    for (axis in 0..2) {
        val d = to[axis] - from[axis]
        if (kotlin.math.abs(d) < 1e-7f) {
            if (from[axis] < low[axis] || from[axis] > high[axis]) return null
            continue
        }
        val a = (low[axis] - from[axis]) / d
        val b = (high[axis] - from[axis]) / d
        near = maxOf(near, minOf(a, b))
        far = minOf(far, maxOf(a, b))
        if (near > far) return null
    }
    return near
}

private const val TICKS_A_SECOND = 20f

/**
 * `behavior.use_kinetic_weapon`: melee's chase for a mob holding a spear,
 * which closes to `approach_distance`, raises it and charges through the
 * target, runs past it and turns for another charge, and backs off once
 * the charge runs out.
 */
class UseKineticWeaponGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val track = v.at("track_target").boolean(false)
    private val cooldownTime = v.at("cooldown_time").seconds(1f)
    private val fov = v.at("melee_fov").float(90f)
    private val pathTime = v.at("path_time").range(4f to 11f).let { it.first.toInt() to it.second.toInt() }
    private val inner = v.at("path_inner_boundary").float(16f)
    private val outer = v.at("path_outer_boundary").float(32f)
    private val innerIncrease = v.at("inner_boundary_time_increase").int(5)
    private val outerIncrease = v.at("outer_boundary_time_increase").int(10)
    private val failIncrease = v.at("path_fail_time_increase").int(15)
    private val yawTurn = v.at("y_max_head_rotation").float(30f)
    private val pitchTurn = v.at("x_max_rotation").float(30f)
    private val approach = v.at("approach_distance").float(8f)
    private val reposition = v.at("reposition_distance").range(2f to 2f)
    private val repositionSpeed = v.at("reposition_speed_multiplier").float(1f)
    private val cooldownDistance = v.at("cooldown_distance").range(8f to 8f)
    private val reachScale = v.at("weapon_reach_multiplier").float(1f)
    private val speedScale = v.at("weapon_min_speed_multiplier").float(1f)

    private enum class State { APPROACH, CHARGE, REPOSITION, COOLDOWN }

    private var state = State.APPROACH
    private var reach = 0f to 3f
    private var spot: FloatArray? = null
    private var cooldownEnd: Long? = null
    private var target: Long? = null
    private var repath = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.traits.attack == null || mob.kineticWeapon == null) return false
        val seen = mob.targetSeen(cx) ?: return false
        target = seen.id
        return mob.mover.canPathTo(cx.finder, seen.feet) || dist2(mob.mover.position, seen.feet) <= approach * approach
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.kineticWeapon != null && mob.targetSeen(cx)?.id == target

    override fun start(mob: GoalMob, cx: GoalContext) {
        repath = failIncrease
        mob.targetSeen(cx)?.let { mob.mover.moveToMob(cx.finder, cx.terrain, it.feet, speed) }
        readWeapon(mob)
        spot = null
        state = State.APPROACH
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.spearCharge(null)
        target = null
        mob.mover.stopNav()
    }

    /** The held spear's reach times the multiplier. */
    private fun readWeapon(mob: GoalMob) {
        val (low, high) = mob.kineticWeapon?.reach ?: return
        reach = low * reachScale to high * reachScale
    }

    private fun mid2(): Float {
        val h = (reach.first + reach.second) * 0.5f
        return h * h
    }

    private fun flat2(mob: GoalMob, seen: Seen): Float {
        val dx = seen.feet[0] - mob.mover.position[0]
        val dz = seen.feet[2] - mob.mover.position[2]
        return dx * dx + dz * dz
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = target?.let(cx.world::find) ?: return
        val alive = seen.health > 0f
        when (state) {
            State.APPROACH -> {
                val flat2 = flat2(mob, seen)
                if (approach * approach <= flat2) return step(mob, cx, seen, flat2)
                spot = null
                state = State.CHARGE
                readWeapon(mob)
                if (!mob.charging) mob.spearCharge(speedScale)
            }
            State.CHARGE -> {
                if (!alive || !mob.charging) return cooldown(mob, cx, seen)
                if (mid2() <= flat2(mob, seen)) return step(mob, cx, seen, dist2(mob.mover.position, seen.feet))
                // Through them: it runs on past.
                state = State.REPOSITION
                past(mob, cx, seen, reposition)
                walk(mob, cx)
            }
            State.REPOSITION -> {
                if (!alive || !mob.charging) return cooldown(mob, cx, seen)
                follow(mob, cx)
                if (!mob.mover.nav.done) return
                if (mid2() <= dist2(mob.mover.position, seen.feet)) {
                    spot = null
                    state = State.APPROACH
                    return
                }
                wander(mob, cx, reposition)
            }
            State.COOLDOWN -> {
                follow(mob, cx)
                val over = cooldownEnd?.let { cx.world.tick > it } ?: true
                if (mob.mover.nav.done) {
                    if (over) {
                        spot = null
                        state = State.APPROACH
                    } else {
                        wander(mob, cx, cooldownDistance)
                    }
                }
            }
        }
    }

    /** Melee's step: the look at the target, and the chase once the repath timer runs out. */
    private fun step(mob: GoalMob, cx: GoalContext, seen: Seen, d2: Float) {
        mob.mover.lookAt(floatArrayOf(seen.feet[0], seen.feet[1] + seen.eyeHeight, seen.feet[2]), yawTurn, pitchTurn)
        repath--
        if (!track && !mob.canSee(cx, seen)) return
        if (repath > 0) return
        repath = cx.random.between(pathTime)
        if (d2 > outer * outer) repath += outerIncrease else if (d2 > inner * inner) repath += innerIncrease
        if (!mob.mover.moveToMob(cx.finder, cx.terrain, seen.feet, speed)) repath += failIncrease
    }

    /** The charge over: it runs on past the target for the melee cooldown. */
    private fun cooldown(mob: GoalMob, cx: GoalContext, seen: Seen) {
        state = State.COOLDOWN
        cooldownEnd = cx.world.tick + maxOf(cooldownTime, 0)
        mob.spearCharge(null)
        past(mob, cx, seen, cooldownDistance)
        walk(mob, cx)
    }

    /** The walk to the spot; a failed path adds the fail increase. */
    private fun walk(mob: GoalMob, cx: GoalContext) {
        repath--
        val moved = spot?.let { mob.mover.moveToMob(cx.finder, cx.terrain, it, repositionSpeed) } == true
        if (!moved) repath += failIncrease
    }

    /** Once the repath timer runs out the walk is made again, unless a path still runs and the roll keeps it. */
    private fun follow(mob: GoalMob, cx: GoalContext) {
        val old = repath
        repath--
        if (old > 1) return
        if (spot != null && !mob.mover.nav.done && cx.random.nextFloat() >= KEEP_PATH) return
        walk(mob, cx)
    }

    /**
     * A block a random distance in [range] from the target, meant to lie
     * past it from the mob, turned by up to half its field of view. The
     * game turns the angle, already in radians, from degrees once more, so
     * the spot ends up near the target's +z whichever way; kept as it is.
     */
    private fun past(mob: GoalMob, cx: GoalContext, seen: Seen, range: Pair<Float, Float>) {
        fun table(i: Float) = sin((i.toInt() and 0xFFFF) * (2 * Math.PI) / 65536.0).toFloat()
        val p = mob.mover.position
        val q = seen.feet
        val d = floatArrayOf(q[0] - p[0], q[1] - p[1], q[2] - p[2])
        val l = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        val (nx, nz) = if (l >= 0.0001f) d[0] / l to d[2] / l else 0f to 0f
        val half = fov / DEGREES * 0.5f
        val a = (half + half) * cx.random.nextFloat() - half + atan2(nz, nx)
        val far = (range.second - range.first) * cx.random.nextFloat() + range.first
        val i = (-Math.PI.toFloat() - a / DEGREES) * SIN_SCALE
        spot = floatArrayOf(floor(q[0] - table(i) * far), floor(q[1]), floor(q[2] - table(i + 16384f) * far))
    }

    /** A random spot on land about it, its reach the distance's ends plus the reach's middle, then the walk there. */
    private fun wander(mob: GoalMob, cx: GoalContext, range: Pair<Float, Float>) {
        val h = (reach.first + reach.second) * 0.5f
        val at = mob.landPosition(cx, (range.first + h).toInt(), (range.second + h).toInt()) ?: return
        spot = floatArrayOf(floor(at[0]), floor(at[1]), floor(at[2]))
        walk(mob, cx)
    }

    private companion object {
        /** Below this roll a running path to the spot is made again. */
        const val KEEP_PATH = 0.05f
        const val DEGREES = 57.29578f
        const val SIN_SCALE = 10430.378f
    }
}
