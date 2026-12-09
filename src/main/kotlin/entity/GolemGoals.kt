package org.koremc.entity

import kotlinx.serialization.json.JsonElement

/**
 * `behavior.move_towards_target`, after Basalt's Towards: while its target
 * is within `within_radius`, the mob walks to a spot on the way there, up
 * to 16 blocks across and 7 up or down, as an iron golem closes in.
 */
class MoveTowardsTargetGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val within = v.at("within_radius").float(0f)
    private var to: FloatArray? = null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val target = mob.brain.target?.let(cx.world::find) ?: return false
        val p = mob.mover.position
        if (dist2(target.feet, p) > within * within) return false
        val towards = FloatArray(3) { target.feet[it] - p[it] }
        to = mob.randomPosition(cx, H, V, towards, collision = true) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        // A target that died ends it.
        val seen = mob.brain.target?.let(cx.world::find) ?: return false
        return seen.health > 0f && !mob.mover.nav.done && within * within > dist2(seen.feet, mob.mover.position)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        to?.let { mob.mover.moveTo(cx.finder, cx.terrain, it, speed) }
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
    }

    private companion object {
        const val H = 16
        const val V = 7
    }
}

/**
 * `behavior.skeleton_horse_trap`, after Basalt's: the trap horse waits out
 * its duration for a living player within its radius, then springs; once
 * the time's out unsprung, it's gone.
 */
class SkeletonHorseTrapGoal(v: JsonElement?) : Goal(0) {
    private val within = v.at("within_radius").float(0f)
    private var timer = (v.at("duration").float(1f) * 20f).toInt()

    /** The nearest living player closer than its radius, any distance when it's negative. */
    private fun nearest(mob: GoalMob, cx: GoalContext): Long? {
        val r2 = if (within >= 0f) within * within else Float.MAX_VALUE
        return cx.world.players.filter { it.health > 0f }.map { dist2(it.feet, mob.mover.position) to it.id }
            .filter { it.first < r2 }.minByOrNull { it.first }?.second
    }

    // Each ask counts the trap down.
    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (timer-- <= 0) {
            cx.acts += GoalAct.Vanish
            return false
        }
        return nearest(mob, cx) != null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        nearest(mob, cx)?.let { cx.acts += GoalAct.SpringTrap(it) }
    }
}

/**
 * A goal that never starts in Kore, as Basalt has them: BDS never starts
 * `move_through_village`; `defend_village_target`,
 * `move_towards_dwelling_restriction` and `offer_flower` need a village
 * and its villagers, and `target_when_pushed` a push, which Kore's mobs
 * don't give each other yet.
 */
class IdleGoal : Goal(0) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = false
}
