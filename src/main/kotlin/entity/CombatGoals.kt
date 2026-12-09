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

/** Who a mob's target is now, as the world sees them, if they're still there to target. */
internal fun GoalMob.targetSeen(cx: GoalContext) = brain.target?.let { id -> cx.world.players.find { it.id == id } }?.takeIf(::targetable)

/**
 * `behavior.nearest_attackable_target`, after Basalt and the game's: now
 * and then, by its `attack_interval`, the mob picks the nearest player its
 * `entity_types` let it, within their `max_dist` or its `within_radius`,
 * and seen if it must see them; it keeps them while it can, forgetting one
 * it hasn't seen for `must_see_forget_duration`.
 */
class NearestAttackableTargetGoal(v: JsonElement?) : Goal(0) {
    override val isTarget get() = true
    private val types = targetTypes(v)
    private val radius = v.at("within_radius").float(0f)
    private val mustSee = v.at("must_see").boolean(false)
    private val forget = v.at("must_see_forget_duration").seconds(3f)
    private val interval = v.at("attack_interval").int(0)
    private val reselect = v.at("reselect_targets").boolean(false)
    private var unseen = 0

    private fun reach(type: TargetType) = type.maxDist?.takeIf { it > 0f } ?: radius.takeIf { it > 0f } ?: DEFAULT_REACH

    private fun pick(mob: GoalMob, cx: GoalContext): Seen? {
        val at = mob.mover.position
        return cx.world.players.filter(::targetable).mapNotNull { seen ->
            val type = types.firstOrNull { type -> type.filters?.let { mob.passesWith(it, seen) } != false } ?: return@mapNotNull null
            val r = reach(type)
            if (dist2(at, seen.feet) > r * r) return@mapNotNull null
            if ((type.mustSee ?: mustSee) && !mob.canSee(cx, seen)) return@mapNotNull null
            seen
        }.minByOrNull { dist2(at, it.feet) }
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (types.isEmpty()) return false
        if (interval > 0 && cx.random.nextInt(interval) != 0) return false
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
        val seen = cx.world.players.find { it.id == by }?.takeIf(::targetable) ?: return false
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
class MeleeAttackGoal(v: JsonElement?, private val boxed: Boolean) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val track = v.at("track_target").boolean(false)
    private val reach = v.at("reach_multiplier").float(REACH)
    private val cooldownTime = v.at("cooldown_time").seconds(1f)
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
    private var cooldown = FIRST_COOLDOWN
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

    private fun reach2(mob: GoalMob, seen: Seen): Float {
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
        // Right at their feet, which way they lie hardly matters.
        if (!inReach || !visible || !ahead(mob, seen) && d2 > NEAR * NEAR) return
        cooldown = cooldownTime
        cx.acts += GoalAct.Melee(seen.id)
        if (attackOnce) done = true
    }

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
