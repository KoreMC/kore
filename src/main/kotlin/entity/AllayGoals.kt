package org.koremc.entity

import kotlinx.serialization.json.JsonElement

/*
 * The allay's goals, after Basalt's port of the game's 1.26.60: staying by
 * the note block it heard, and carrying what it holds there or to its
 * owner.
 */


/**
 * The note block it heard, younger than [listen] ticks, whose block is
 * still a note block. An old memory is forgotten.
 */
private fun heard(mob: GoalMob, cx: GoalContext, listen: Long): IntArray? {
    val (at, tick) = mob.heardNote ?: return null
    if (cx.world.tick - tick > listen) {
        mob.heardNote = null
        return null
    }
    return at.takeIf { cx.terrain.block(it[0], it[1], it[2])?.name == "minecraft:noteblock" }
}

private fun centre(at: IntArray) = floatArrayOf(at[0] + 0.5f, at[1] + 0.5f, at[2] + 0.5f)

private fun listenTicks(v: JsonElement?) = maxOf(v.at("listen_time").int(30), 0).toLong() * 20

/**
 * `behavior.stay_near_noteblock`: farther than `start_distance` from the
 * note block it heard, it goes back, looking at it, a new path every 10
 * ticks, until within `stop_distance`.
 */
class StayNearNoteblockGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed").float(1f)
    private val start = v.at("start_distance").float(10f)
    private val stop = v.at("stop_distance").float(2f)
    private val listen = listenTicks(v)
    private var timer = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val at = heard(mob, cx, listen) ?: return false
        return start * start <= dist2(mob.mover.position, centre(at))
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val at = heard(mob, cx, listen) ?: return false
        return !mob.mover.nav.done && dist2(mob.mover.position, centre(at)) > stop * stop
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()

    /** The game reads the memory here without the listen check. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val (at, _) = mob.heardNote ?: return
        val c = centre(at)
        mob.mover.lookAt(c, LOOK_YAW, MAX_HEAD_PITCH)
        timer--
        if (timer + 1 > 1) return
        timer = REPATH
        mob.mover.moveTo(cx.finder, cx.terrain, c, speed)
    }

    private companion object {
        const val LOOK_YAW = 10f
        const val REPATH = 10
    }
}

/** What the two give goals share: how fast it goes, how near it throws from, the throw, and the events each throw fires. */
private class Give(v: JsonElement?, reachKey: String) {
    val speed = v.at("run_speed").float(1f)
    val reach = v.at(reachKey).float(3f)
    val force = v.at("throw_force").float(0.2f)
    val up = v.at("vertical_throw_mul").float(1.5f)
    val sound = v.at("throw_sound").nonEmptyText() ?: "item_thrown"
    val onThrow = triggerList(v.at("on_item_throw"))

    /** The throw events, then one of every filled slot towards [to]. */
    fun throwAll(mob: GoalMob, cx: GoalContext, to: FloatArray) {
        onThrow.forEach(mob::runTrigger)
        cx.acts += GoalAct.ThrowAll(to, force, up, sound)
    }
}

/**
 * `behavior.go_and_give_items_to_noteblock`: with items and a heard note
 * block a path reaches, it goes there and throws them onto it once within
 * `reach_block_distance`.
 */
class GiveToNoteblockGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val give = Give(v, "reach_block_distance")
    private val listen = listenTicks(v)
    private var done = true
    private var at = IntArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.carrying) return false
        val heard = heard(mob, cx, listen) ?: return false
        at = heard
        return mob.mover.canPathTo(cx.finder, centre(heard))
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !done && mob.carrying && !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, centre(at), give.speed)
        done = false
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (done) return
        if (give.reach * give.reach <= dist2(mob.mover.position, centre(at))) {
            if (mob.mover.nav.done) done = true
            return
        }
        give.throwAll(mob, cx, centre(intArrayOf(at[0], at[1] + 1, at[2])))
    }
}

/**
 * `behavior.go_and_give_items_to_owner`: with items and a player owner it
 * reaches or a path reaches, it flies to them, a new path every 10 ticks,
 * and throws them a block over their feet once within `reach_mob_distance`.
 */
class GiveToOwnerGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val give = Give(v, "reach_mob_distance")
    private var done = true
    private var lastPath = 0L

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val owner = mob.ownerSeen(cx) ?: return false
        if (!mob.carrying) return false
        val path = mob.mover.canPathTo(cx.finder, owner.feet)
        lastPath = cx.world.tick
        return give.reach * give.reach > dist2(mob.mover.position, owner.feet) || path
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !done && mob.ownerSeen(cx) != null && mob.carrying && !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.ownerSeen(cx)?.let { mob.mover.moveTo(cx.finder, cx.terrain, it.feet, give.speed) }
        done = false
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (done) return
        val owner = mob.ownerSeen(cx) ?: return
        if (give.reach * give.reach > dist2(mob.mover.position, owner.feet)) {
            give.throwAll(mob, cx, floatArrayOf(owner.feet[0], owner.feet[1] + 1f, owner.feet[2]))
            return
        }
        if (mob.mover.nav.done) {
            done = true
            return
        }
        val now = cx.world.tick
        if (lastPath + REPATH >= now) return
        if (!mob.mover.moveTo(cx.finder, cx.terrain, owner.feet, give.speed)) done = true
        lastPath = now
    }

    private companion object {
        const val REPATH = 10L
    }
}
