package org.koremc.entity

import kotlinx.serialization.json.JsonElement

/*
 * The slime's goals, after Basalt's port of the game's: they hold the move
 * control's speed and turn it straight, and its hop control does the rest.
 */

/** Keeps the move control going at [speed] times its movement, where it's headed or straight on. */
private fun GoalMob.keepMoving(speed: Float) {
    val at = mover.controls.wanted ?: mover.position.copyOf()
    mover.setWanted(at, speed)
}

/** `behavior.slime_keep_on_jumping`: it always hops on. */
class SlimeKeepOnJumpingGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val speed = v.at("speed_multiplier").float(1f)
    override fun canUse(mob: GoalMob, cx: GoalContext) = true
    override fun tick(mob: GoalMob, cx: GoalContext) = mob.keepMoving(speed)
}

/** `behavior.slime_float`: in water or lava it jumps now and then, and hops on. */
class SlimeFloatGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val chance = v.at("jump_chance_percentage").float(0.8f)
    private val speed = v.at("speed_multiplier").float(1.2f)
    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.mover.inWater || mob.mover.inLava
    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (chance > cx.random.nextFloat()) mob.mover.jumping = true
        mob.keepMoving(speed)
    }
}

/** `behavior.slime_random_direction`: with no target, it turns a new way every few seconds. */
class SlimeRandomDirectionGoal(v: JsonElement?) : Goal(LOOK) {
    private val minTime = (v.at("min_change_direction_time").float(2f) * 20).toInt()
    private val addTime = v.at("add_random_time_range").int(3) * 20
    private val turnRange = v.at("turn_range").int(360)
    private var timer = 0
    private var yaw = 0f

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.brain.target == null && (mob.mover.onGround || mob.mover.inWater || mob.mover.inLava)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (timer-- < 2) {
            timer = minTime + cx.random.nextInt(maxOf(1, addTime))
            yaw = cx.random.nextInt(maxOf(1, turnRange)).toFloat()
        }
        mob.mover.controls.lookYaw = yaw
    }
}

/** `behavior.slime_attack`: it faces its target and hops after it, tiring after a while. */
class SlimeAttackGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val cooldown = (v.at("grow_tired_cooldown_time").float(15f) * 20).toInt()
    private var timer = 0

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.targetSeen(cx) != null

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.targetSeen(cx) != null && timer-- >= 2

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = cooldown
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val them = mob.targetSeen(cx) ?: return
        mob.mover.lookAt(them.eye, 10f, 10f)
        mob.mover.moveToMob(cx.finder, cx.terrain, them.feet, speed)
    }
}
