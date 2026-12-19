package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.atan2

/** One of a target goal's `entity_types`: who it may target, and how far off. */
private class TargetType(val filters: Filter?, val maxDist: Float?, val mustSee: Boolean?)

private fun targetTypes(v: JsonElement?) = v.at("entity_types").objects().map { entry ->
    TargetType(Filter.of(entry["filters"]), entry["max_dist"]?.float(0f), entry["must_see"]?.boolean(false))
}

/** Whether [seen] may be a mob's target at all: alive, seen, and not in creative. */
internal fun targetable(seen: Seen) = seen.visible && seen.health > 0 && !seen.creative

/** The mobs that leave players be on peaceful, though their files would have them attack: a hoglin, as the game fixed (MCPE-71939). */
private val SPARE_ON_PEACEFUL = setOf("minecraft:hoglin")

/** Whether [seen] is a player this mob leaves be, it being one that spares them on peaceful, and the world peaceful. */
internal fun GoalMob.spares(cx: GoalContext, seen: Seen) = cx.world.peaceful && identifier in SPARE_ON_PEACEFUL && cx.world.players.any { it.id == seen.id }

/** Who a mob's target is now, as the world sees them, if they're still there to target. */
internal fun GoalMob.targetSeen(cx: GoalContext) = brain.target?.let(cx.world::find)?.takeIf { targetable(it) && !spares(cx, it) }

/**
 * `behavior.nearest_attackable_target`, after Basalt and the game's: every
 * `scan_interval` ticks, each mob on its own beat, or with an
 * `attack_interval`, by chance once in that many seconds, the mob picks
 * the nearest player or mob its `entity_types` let it, within their
 * `max_dist` or its `within_radius`, and seen if it must see them; it keeps
 * them while it can, forgetting one it hasn't seen for
 * `must_see_forget_duration`.
 */
class NearestAttackableTargetGoal(v: JsonElement?) : Goal(0) {
    override val isTarget get() = true
    private val types = targetTypes(v)
    private val radius = v.at("within_radius").float(0f)
    private val mustSee = v.at("must_see").boolean(false)
    private val forget = v.at("must_see_forget_duration").seconds(3f)
    private val scanInterval = v.at("scan_interval").int(DEFAULT_SCAN_INTERVAL).coerceAtLeast(1)
    /** `attack_interval`, seconds as ticks, by the larger end of its range, as the game draws on it. */
    private val randomInterval = v.at("attack_interval").range(0f to 0f).let { (low, high) -> (maxOf(low, high) * TICKS_PER_SECOND).toInt() }
    private val reselect = v.at("reselect_targets").boolean(false)
    private var unseen = 0

    private fun reach(type: TargetType) = type.maxDist?.takeIf { it > 0f } ?: radius.takeIf { it > 0f } ?: DEFAULT_REACH

    /** The farthest any entry reaches, beyond which nothing's worth testing. */
    private val farthest = types.maxOfOrNull(::reach) ?: 0f

    /** Whether the mob searches this tick: by chance with an `attack_interval`, else on its own beat of `scan_interval` ticks. */
    private fun due(mob: GoalMob, cx: GoalContext) =
        if (randomInterval > 0) cx.random.nextInt(randomInterval) == 0 else Math.floorMod(mob.id + cx.world.tick, scanInterval.toLong()) == 0L

    private fun pick(mob: GoalMob, cx: GoalContext): Seen? {
        val at = mob.mover.position
        // Only what's within the farthest reach is tested, as the game's search takes what's in a box that far around.
        val far = farthest * farthest
        // Players and the other mobs alike, as Basalt's candidates: a golem's monsters, a zombie's golems.
        val mobs = cx.world.kinNear(at, farthest).asSequence().filter { it.alive && it.id != mob.id && dist2(at, it.feet) <= far }.map { it.seen() }
        return (cx.world.players.asSequence().filter { dist2(at, it.feet) <= far && targetable(it) && !mob.spares(cx, it) } + mobs).mapNotNull { seen ->
            val type = types.firstOrNull { type -> type.filters?.let { mob.passesWith(it, seen) } != false } ?: return@mapNotNull null
            val r = reach(type)
            if (dist2(at, seen.feet) > r * r) return@mapNotNull null
            if ((type.mustSee ?: mustSee) && !mob.canSee(cx, seen)) return@mapNotNull null
            seen
        }.minByOrNull { dist2(at, it.feet) }
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (types.isEmpty()) return false
        if (!due(mob, cx)) return false
        val seen = pick(mob, cx) ?: return false
        mob.brain.target = seen.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = mob.targetSeen(cx) ?: return false
        val r = types.maxOf(::reach)
        if (dist2(mob.mover.position, seen.feet) > r * r) return false
        if (mustSee) {
            unseen = if (mob.canSee(cx, seen)) 0 else unseen + 1
            if (unseen > forget) return false
        }
        // A closer one takes its place, with `reselect_targets`.
        if (reselect) pick(mob, cx)?.let { mob.brain.target = it.id }
        return true
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        unseen = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.target = null
    }

    private companion object {
        const val DEFAULT_REACH = 16f
        const val DEFAULT_SCAN_INTERVAL = 10
    }
}

/**
 * `behavior.hurt_by_target`: the mob turns on the player who last hurt it,
 * if its `entity_types` let it, and keeps them while they're there.
 */
class HurtByTargetGoal(v: JsonElement?) : Goal(0) {
    override val isTarget get() = true
    private val types = targetTypes(v)
    private var answered: Long? = null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val (by, at) = mob.brain.hurtBy ?: return false
        if (at == answered) return false
        val seen = (cx.world.players.find { it.id == by }?.takeIf { targetable(it) && !mob.spares(cx, it) } ?: cx.world.kin(by)?.takeIf { it.alive }?.seen()) ?: return false
        if (types.isNotEmpty() && types.none { type -> type.filters?.let { mob.passesWith(it, seen) } != false }) return false
        answered = at
        mob.brain.target = seen.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = mob.targetSeen(cx) ?: return false
        return dist2(mob.mover.position, seen.feet) <= FOLLOW * FOLLOW
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.target = null
    }

    private companion object {
        const val FOLLOW = 32f
    }
}

/**
 * `behavior.melee_attack` and `behavior.melee_box_attack`, after Basalt's
 * and the game's: the mob paths to its target every 4 to 11 ticks, longer
 * the further they are, and hits once its cooldown is over and they're in
 * reach: by distance, or for the box attack when its box, grown sideways,
 * meets theirs. Its first hit waits a second.
 */
open class MeleeAttackGoal(v: JsonElement?, private val boxed: Boolean) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val track = v.at("track_target").boolean(false)
    private val reach = v.at("reach_multiplier").float(REACH)
    protected val cooldownTime = v.at("cooldown_time").seconds(1f)
    private val attackOnce = v.at("attack_once").boolean(false)
    private val fov = v.at("melee_fov").float(90f)
    private val pathTime = v.at("path_time").range(4f to 11f).let { it.first.toInt() to it.second.toInt() }
    private val inner = v.at("path_inner_boundary").float(16f)
    private val outer = v.at("path_outer_boundary").float(32f)
    private val innerIncrease = v.at("inner_boundary_time_increase").int(5)
    private val outerIncrease = v.at("outer_boundary_time_increase").int(10)
    private val failIncrease = v.at("path_fail_time_increase").int(15)
    private val yawTurn = v.at("y_max_head_rotation").float(30f)
    private val pitchTurn = v.at("x_max_rotation").float(30f)
    private val horizontalReach = v.at("horizontal_reach").float(BOX_REACH)
    private var target: Long? = null
    protected var cooldown = FIRST_COOLDOWN
    private var repath = 0
    private var done = false

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.traits.attack == null) return false
        val seen = mob.targetSeen(cx) ?: return false
        target = seen.id
        return mob.mover.canPathTo(cx.finder, seen.feet) || dist2(mob.mover.position, seen.feet) <= reach2(mob, seen)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (done) {
            mob.brain.target = null
            return false
        }
        val seen = mob.targetSeen(cx)?.takeIf { it.id == target } ?: return false
        // Close enough to hit, it stays on them though its path is done, as at their feet.
        return track || !mob.mover.nav.done || dist2(mob.mover.position, seen.feet) <= reach2(mob, seen) || boxed && touching(mob, seen)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        done = false
        repath = failIncrease
        mob.targetSeen(cx)?.let { mob.mover.moveToMob(cx.finder, cx.terrain, it.feet, speed) }
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
        mob.mover.stopNav()
    }

    protected fun reach2(mob: GoalMob, seen: Seen): Float {
        val w = maxOf(mob.mover.width, MIN_WIDTH)
        val r = reach * w
        return r * r + seen.width
    }

    /** Whether its box, grown [horizontalReach] sideways, meets [seen]'s. */
    private fun touching(mob: GoalMob, seen: Seen): Boolean {
        val b = mob.mover.bounds()
        val r = horizontalReach
        val half = seen.width / 2f
        val t = floatArrayOf(seen.feet[0] - half, seen.feet[1], seen.feet[2] - half, seen.feet[0] + half, seen.feet[1] + seen.height, seen.feet[2] + half)
        return b[3] + r > t[0] && t[3] > b[0] - r && b[1] < t[4] && t[1] < b[4] && b[2] - r < t[5] && t[2] < b[5] + r
    }

    /** Whether [seen] is within its [fov] ahead. */
    private fun ahead(mob: GoalMob, seen: Seen): Boolean {
        val p = mob.mover.position
        val toward = Math.toDegrees(atan2(-(seen.feet[0] - p[0]).toDouble(), (seen.feet[2] - p[2]).toDouble())).toFloat()
        return abs(wrapDegrees(toward - mob.mover.yaw)) <= fov / 2f + FOV_SLACK
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = mob.targetSeen(cx) ?: return
        val m = mob.mover
        m.lookAt(floatArrayOf(seen.feet[0], seen.feet[1] + seen.eyeHeight, seen.feet[2]), yawTurn, pitchTurn)
        repath--
        val visible = mob.canSee(cx, seen)
        val d2 = dist2(m.position, seen.feet)
        val inReach: Boolean
        if (boxed) {
            val ready = if (cooldown > 0) --cooldown == 0 else true
            inReach = ready && touching(mob, seen)
        } else {
            cooldown--
            inReach = cooldown <= 0 && d2 <= reach2(mob, seen)
        }
        if ((track || visible) && repath <= 0) chase(mob, cx, seen, d2)
        if (strikes(mob, cx, seen)) return
        // Right at their feet, which way they lie hardly matters.
        if (!inReach || !visible || !ahead(mob, seen) && d2 > NEAR * NEAR) return
        cooldown = cooldownTime
        cx.acts += GoalAct.Melee(seen.id, boxed)
        if (attackOnce) done = true
    }

    /** Its own way of striking in place of the plain hit, as a polar bear stomps; whether it took the tick. */
    protected open fun strikes(mob: GoalMob, cx: GoalContext, seen: Seen) = false

    private fun chase(mob: GoalMob, cx: GoalContext, seen: Seen, d2: Float) {
        repath = cx.random.between(pathTime)
        if (d2 > outer * outer) repath += outerIncrease else if (d2 > inner * inner) repath += innerIncrease
        if (!mob.mover.moveToMob(cx.finder, cx.terrain, seen.feet, speed)) repath += failIncrease
    }

    private companion object {
        const val REACH = 2f
        const val BOX_REACH = 0.8f
        const val FIRST_COOLDOWN = 20
        const val MIN_WIDTH = 0.5f
        const val NEAR = 1f
        /** How far past its field of view it still swings, its body lagging its head. */
        const val FOV_SLACK = 30f
    }
}

/**
 * `behavior.ranged_attack`, after Basalt's and the game's: the mob backs off
 * a target inside `attack_range`'s min, walks to one out of range, and
 * stands once it has seen them a second within range, aiming; then it
 * shoots `burst_shots` at a time, `burst_interval` apart, the wait to the
 * next burst going from `attack_interval`'s min to its max with the share
 * of its range they are off. With a `charge_shoot_trigger` it charges
 * while it sees them instead, as a ghast and a blaze do, showing it's
 * charged once past `charge_charged_trigger`, and loses its charge while
 * it doesn't.
 */
class RangedAttackGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val interval: Pair<Int, Int>
    private val radiusMin: Float
    private val radius: Float
    private val speed = v.at("speed_multiplier").float(1f)
    private val inSightTime = v.at("target_in_sight_time").seconds(1f)
    private val yawTurn = v.at("y_max_head_rotation").float(30f)
    private val pitchTurn = v.at("x_max_rotation").float(30f)
    private val fov = v.at("ranged_fov").float(90f)
    private val burstShots = v.at("burst_shots").int(1)
    private val burstInterval = v.at("burst_interval").seconds(0f)
    private val chargedTrigger = v.at("charge_charged_trigger").seconds(0f)
    private val shootTrigger = v.at("charge_shoot_trigger").seconds(0f)
    private var target: Long? = null
    private var seen = 0
    private var timer = 0
    private var burst = 0
    private var burstTimer = 0
    private var charge = 0

    init {
        val i = v.at("attack_interval")
        var low = (i as? kotlinx.serialization.json.JsonObject)?.get("min").float(i.float(0f))
        var high = (i as? kotlinx.serialization.json.JsonObject)?.get("max").float(i.float(0f))
        low = v.at("attack_interval_min").float(low)
        high = maxOf(v.at("attack_interval_max").float(high), low)
        interval = (low * 20).toInt() to (high * 20).toInt()
        val range = v.at("attack_range")
        radiusMin = v.at("attack_radius_min").float((range as? kotlinx.serialization.json.JsonObject)?.get("min").float(0f))
        radius = v.at("attack_radius").float((range as? kotlinx.serialization.json.JsonObject)?.get("max").float(0f))
    }

    private fun wait(d2: Float) = (interval.first + (interval.second - interval.first) * (kotlin.math.sqrt(d2) / radius)).toInt()

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = mob.targetSeen(cx) ?: return false.also { target = null }
        target = seen.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx) || !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.aim(true)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
        seen = 0
        charge = 0
        burst = 0
        mob.aim(false)
        mob.charge(false)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val them = mob.targetSeen(cx)?.takeIf { it.id == target } ?: return
        val m = mob.mover
        val d2 = dist2(m.position, them.feet)
        val visible = mob.canSee(cx, them)
        seen = if (visible) seen + 1 else 0
        when {
            d2 < radiusMin * radiusMin -> {
                // Too near: it backs away.
                val p = m.position
                val k = radiusMin - kotlin.math.sqrt(d2) + BACK_OFF
                val a = kotlin.math.atan2(p[2] - them.feet[2], p[0] - them.feet[0])
                m.moveToMob(cx.finder, cx.terrain, floatArrayOf(p[0] + kotlin.math.cos(a) * k, p[1], p[2] + kotlin.math.sin(a) * k), speed)
            }
            // It walks in to three quarters of its range before it stands to shoot, as it keeps on shooting while it closes in.
            d2 <= (radius * HOLD) * (radius * HOLD) && seen >= inSightTime -> m.stopNav()
            else -> m.moveToMob(cx.finder, cx.terrain, them.feet, speed)
        }
        m.lookAt(floatArrayOf(them.feet[0], them.feet[1] + them.eyeHeight, them.feet[2]), yawTurn, pitchTurn)
        if (burst <= 0) load(mob, cx, d2, visible) else fire(mob, cx, them, d2, visible)
    }

    /** Counts down to its next burst, or charges, as it sees its target, [visible], or not. */
    private fun load(mob: GoalMob, cx: GoalContext, d2: Float, visible: Boolean) {
        if (shootTrigger <= 0) {
            val was = timer--
            if (was == 1) {
                burst = burstShots
                burstTimer = 0
            } else if (was <= 0) {
                timer = wait(d2)
            }
            return
        }
        if (visible) {
            charge++
            if (charge >= shootTrigger) {
                burst = burstShots
                burstTimer = 0
                // It waits as long again as it charged before it charges again.
                charge -= 2 * shootTrigger
            }
        } else {
            charge--
        }
        mob.charge(charge > chargedTrigger)
        // A ghast cries out as it's about to shoot.
        if (charge == chargedTrigger && chargedTrigger > 0) cx.acts += GoalAct.Sound(WARN)
    }

    /** Shoots the next of its burst at [them], if it sees them in range and before it, and once its burst's done, waits for the next. */
    private fun fire(mob: GoalMob, cx: GoalContext, them: Seen, d2: Float, visible: Boolean) {
        val m = mob.mover
        val was = burstTimer--
        if (!visible || d2 > radius * radius || d2 < radiusMin * radiusMin || was >= 2) return
        val toward = Math.toDegrees(atan2(-(them.feet[0] - m.position[0]).toDouble(), (them.feet[2] - m.position[2]).toDouble())).toFloat()
        if (abs(wrapDegrees(toward - m.facing)) > fov / 2f + FOV_SLACK) return
        // A crossbow shoots only once it's loaded, and the shot empties it.
        val crossbow = mob.heldItem == CROSSBOW
        if (crossbow && !mob.crossbowLoaded) return
        cx.acts += GoalAct.Shoot(floatArrayOf(them.feet[0], them.feet[1] + them.height / 2f, them.feet[2]), them.id)
        if (crossbow) cx.acts += GoalAct.LoadCrossbow(null)
        if (shootTrigger <= 0) timer = wait(d2)
        if (burst-- >= 2) burstTimer = burstInterval
    }

    private companion object {
        const val BACK_OFF = 0.5f
        const val FOV_SLACK = 30f
        const val HOLD = 0.75f
        const val WARN = "warn"
    }
}

/**
 * `behavior.fire_at_target`, a breeze's: while it isn't walking anywhere
 * and sees its target within `attack_range`, it turns to them, winds up
 * for `pre_shoot_delay`, shoots `projectile_def` at them, if they're still
 * before it, `target_offset` above their feet, then waits out
 * `post_shoot_delay` and `attack_cooldown` before it winds up again.
 */
class FireAtTargetGoal(v: JsonElement?) : Goal(LOOK) {
    private val radiusMin: Float
    private val radius: Float
    private val cooldown = v.at("attack_cooldown").seconds(0.5f)
    private val before = v.at("pre_shoot_delay").seconds(0.75f)
    private val after = v.at("post_shoot_delay").seconds(0.2f)
    private val fov = v.at("ranged_fov").float(90f)
    private val def = v.at("projectile_def").nonEmptyText()
    private val lift = (v.at("target_offset") as? kotlinx.serialization.json.JsonArray)?.getOrNull(1).float(0f)
    private var target: Long? = null
    private var timer = 0
    private var wound = false

    init {
        val range = v.at("attack_range") as? kotlinx.serialization.json.JsonObject
        radiusMin = range?.get("min").float(0f)
        radius = range?.get("max").float(16f)
    }

    private fun inRange(mob: GoalMob, them: Seen): Boolean {
        val d2 = dist2(mob.mover.position, them.feet)
        return d2 <= radius * radius && d2 >= radiusMin * radiusMin
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (def == null || !mob.mover.nav.done) return false
        val them = mob.targetSeen(cx)?.takeIf { inRange(mob, it) && mob.canSee(cx, it) } ?: return false
        target = them.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.targetSeen(cx)?.takeIf { it.id == target && inRange(mob, it) } != null

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = before
        wound = true
        cx.acts += GoalAct.Sound(CHARGE)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val them = mob.targetSeen(cx)?.takeIf { it.id == target } ?: return
        val m = mob.mover
        m.lookAt(floatArrayOf(them.feet[0], them.feet[1] + them.eyeHeight, them.feet[2]), TURN, TURN)
        if (--timer > 0) return
        if (!wound) {
            // Rested: it winds up again.
            timer = before
            wound = true
            cx.acts += GoalAct.Sound(CHARGE)
            return
        }
        wound = false
        timer = after + cooldown
        val toward = Math.toDegrees(atan2(-(them.feet[0] - m.position[0]).toDouble(), (them.feet[2] - m.position[2]).toDouble())).toFloat()
        if (!mob.canSee(cx, them) || abs(wrapDegrees(toward - m.facing)) > fov / 2f + FOV_SLACK) return
        cx.acts += GoalAct.Shoot(floatArrayOf(them.feet[0], them.feet[1] + lift, them.feet[2]), them.id, def)
    }

    private companion object {
        const val FOV_SLACK = 30f
        const val TURN = 30f
        const val CHARGE = "charge"
    }
}

/**
 * `behavior.flee_sun`: a mob burning in daylight under the open sky, with
 * nothing on its head, runs for the nearest shade it finds within ten
 * blocks.
 */
class FleeSunGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private var to: FloatArray? = null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.burning || mob.helmeted || cx.world.skyDarkness > DAY_DARKNESS) return false
        val p = mob.mover.position
        if (!cx.terrain.seesSky(p[0].toInt(), (p[1] + 1).toInt(), p[2].toInt())) return false
        to = shade(mob, cx) ?: return false
        return true
    }

    private fun shade(mob: GoalMob, cx: GoalContext): FloatArray? {
        val p = mob.mover.position
        repeat(TRIES) {
            val x = kotlin.math.floor(p[0]).toInt() + cx.random.nextInt(-RANGE, RANGE + 1)
            val y = kotlin.math.floor(p[1]).toInt() + cx.random.nextInt(-HEIGHT, HEIGHT + 1)
            val z = kotlin.math.floor(p[2]).toInt() + cx.random.nextInt(-RANGE, RANGE + 1)
            if (!cx.terrain.seesSky(x, y + 1, z)) {
                val at = floatArrayOf(x + 0.5f, y.toFloat(), z + 0.5f)
                if (mob.mover.canPathTo(cx.finder, at)) return at
            }
        }
        return null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        to?.let { mob.mover.moveTo(cx.finder, cx.terrain, it, speed) }
    }

    private companion object {
        const val TRIES = 10
        const val RANGE = 10
        const val HEIGHT = 3
        const val DAY_DARKNESS = 3
    }
}

/** How far apart two boxes are, by their nearest sides: nothing if they touch. */
internal fun boxDistance(feet: FloatArray, width: Float, height: Float, other: Seen): Float {
    val a = floatArrayOf(feet[0] - width / 2, feet[1], feet[2] - width / 2, feet[0] + width / 2, feet[1] + height, feet[2] + width / 2)
    val b = floatArrayOf(other.feet[0] - other.width / 2, other.feet[1], other.feet[2] - other.width / 2, other.feet[0] + other.width / 2, other.feet[1] + other.height, other.feet[2] + other.width / 2)
    var d = 0f
    for (axis in 0..2) {
        if (a[axis] > b[axis + 3]) d += (a[axis] - b[axis + 3]).let { it * it }
        else if (b[axis] > a[axis + 3]) d += (b[axis] - a[axis + 3]).let { it * it }
    }
    return kotlin.math.sqrt(d)
}

/**
 * `behavior.leap_at_target`, after Basalt's: a mob two to four blocks from
 * its target now and then leaps at it, up by `yd`, and on the way.
 */
class LeapAtTargetGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val yd = v.at("yd").float(0.2f)
    private val onGround = v.at("must_be_on_ground").boolean(true)
    private var target: Long? = null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val them = mob.targetSeen(cx) ?: return false
        val d2 = dist2(mob.mover.position, them.feet)
        if (d2 !in MIN2..MAX2 || onGround && !mob.mover.onGround) return false
        if (cx.random.nextInt(CHANCE) != 0) return false
        target = them.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.onGround

    override fun start(mob: GoalMob, cx: GoalContext) {
        val them = mob.targetSeen(cx)?.takeIf { it.id == target } ?: return
        val m = mob.mover
        val dx = them.feet[0] - m.position[0]
        val dz = them.feet[2] - m.position[2]
        val d = kotlin.math.sqrt(dx * dx + dz * dz)
        if (d > 0f) {
            m.velocity[0] += dx / d * 0.4f + m.velocity[0] * 0.2f
            m.velocity[2] += dz / d * 0.4f + m.velocity[2] * 0.2f
        }
        m.velocity[1] = yd
    }

    private companion object {
        const val MIN2 = 4f
        const val MAX2 = 16f
        const val CHANCE = 5
    }
}

/**
 * `behavior.swell`, after Basalt's: a creeper whose target is within
 * `start_distance` and in sight holds still while its fuse burns, until
 * they're past `stop_distance`.
 */
class SwellGoal(v: JsonElement?) : Goal(MOVE) {
    private val start = v.at("start_distance").float(10f)
    private val stop = v.at("stop_distance").float(2f)

    private fun near(mob: GoalMob, cx: GoalContext, within: Float): Boolean {
        val them = mob.targetSeen(cx) ?: return false
        return boxDistance(mob.mover.position, mob.width, mob.height, them) < within && mob.canSee(cx, them)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = near(mob, cx, start) || mob.fuseLit && near(mob, cx, stop)

    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)

    override fun start(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()

    override fun tick(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()
}

/**
 * `behavior.drink_potion`, the witch's, after Basalt's port of the game's:
 * every sixth try, the first of its potions whose chance comes up and whose
 * filters pass, with its target as the other, goes up to its mouth, and it
 * drinks it over a potion's 32 ticks, slowed meanwhile, then it works.
 */
class DrinkPotionGoal(v: JsonElement?) : Goal(0) {
    private class Potion(val id: Int, val chance: Float, val filters: Filter?)

    private val potions = v.at("potions").objects().map { Potion(it["id"].int(0), it["chance"].float(0f), Filter.of(it["filters"])) }
    private var calls = 0
    private var left = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (calls++ < DRINK_EVERY) return false
        calls = 0
        val target = mob.brain.target?.let(cx.world::find)
        val potion = potions.firstOrNull { p ->
            cx.random.nextFloat() < p.chance && (p.filters == null || if (target != null) mob.passesWith(p.filters, target) else mob.passesAlone(p.filters))
        } ?: return false
        mob.drinking = potion.id
        left = DRINK_TICKS
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.drinking != null && left > 0

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (--left <= 0) mob.finishDrinking()
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        // Stopped before it was done, it puts the potion away undrunk.
        if (left > 0) mob.drinking = null
    }

    private companion object {
        const val DRINK_EVERY = 5
        const val DRINK_TICKS = 32
    }
}

/**
 * `behavior.drink_milk`, the wandering trader's, after Basalt's port of the
 * game's: once a cooldown, when its filters pass on it alone, it holds up a
 * bucket of milk and drinks it over 32 ticks, which clears its effects.
 */
class DrinkMilkGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val cooldown = (v.at("cooldown_seconds").float(0f) * 20).toInt().coerceAtLeast(0)
    private val filters = Filter.of(v.at("filters"))
    private var next = 0L
    private var left = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.world.tick < next) return false
        next = cx.world.tick + cooldown
        return filters == null || mob.passesAlone(filters)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.drinking == MILK_DRINK && left > 0

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.drinking = MILK_DRINK
        left = MILK_TICKS
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (--left <= 0) mob.finishDrinking()
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        if (left > 0) mob.drinking = null
    }

    private companion object {
        const val MILK_TICKS = 32
    }
}

/**
 * `behavior.stomp_attack`, after Basalt's StompAttack: melee_attack's
 * chase, but within the stomp range, twice the mob's width, it rears up
 * (the Standing flag) and comes down on its target once its cooldown is
 * over; nearer than [noDamage] times that it only rears.
 */
class StompAttackGoal(v: JsonElement?) : MeleeAttackGoal(v, boxed = false) {
    private val stomp = v.at("stomp_range_multiplier").float(2f)
    private val noDamage = v.at("no_damage_range_multiplier").float(2f)

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.standing = false
        super.stop(mob, cx)
    }

    override fun strikes(mob: GoalMob, cx: GoalContext, seen: Seen): Boolean {
        // The plain hit's cooldown already went down this tick.
        val d = dist2(mob.mover.position, seen.feet)
        val reach = mob.mover.width * stomp
        val s = reach * reach + seen.width
        val standing = mob.brain.standing
        if (s >= d && cooldown <= 0 && standing) {
            cooldown = cooldownTime
            mob.brain.standing = false
            cx.acts += GoalAct.Melee(seen.id)
        } else if (s * noDamage >= d) {
            if (cooldown <= 0) {
                cooldown = cooldownTime
                mob.brain.standing = false
            }
            if (cooldown <= cooldownTime shr 1) mob.brain.standing = true
        } else if (standing) {
            cooldown = cooldownTime
            mob.brain.standing = false
        }
        return true
    }
}
