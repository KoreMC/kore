package org.koremc.entity

import kotlinx.serialization.json.JsonElement

/**
 * `behavior.find_mount`, after Basalt's FindMount: a mob looks for the
 * nearest mob whose `minecraft:rideable` would take it, walks there and
 * gets on, as a baby zombie onto a chicken.
 */
class FindMountGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val withinRadius = v.at("within_radius").float(0f)
    private val startDelay = v.at("start_delay").int(0)
    private val avoidWater = v.at("avoid_water").boolean(false)
    private val targetNeeded = v.at("target_needed").boolean(false)
    private val mountDistance = v.at("mount_distance").float(-1f)
    private val maxFailed = v.at("max_failed_attempts").int(20)
    private var mount: Long? = null
    private var delay = 0
    private var failed = 0
    private var repath = 0
    private var hasPath = false

    private fun mountOf(cx: GoalContext, rider: GoalMob): Kin? = mount?.let { id -> cx.world.kin.firstOrNull { it.id == id } }

    private fun reach2(mob: GoalMob, mount: Kin): Float {
        if (mountDistance >= 0f) return mountDistance
        val d = mob.width + mob.width + mount.width + REACH_SLACK
        return d * d
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.riding) return false
        if (targetNeeded && mob.brain.target?.let(cx.world::find) == null) return false
        if (delay < startDelay) {
            delay++
            return false
        }
        // Each search starts the wait again, found or not.
        delay = 0
        val r = withinRadius
        val p = mob.mover.position
        val half = mob.width / 2
        val low = floatArrayOf(p[0] - half, p[1], p[2] - half)
        val high = floatArrayOf(p[0] + half, p[1] + mob.height, p[2] + half)
        var best = -1f
        for (kin in cx.world.kin) {
            if (kin.id == mob.id || !kin.alive || !kin.takes(mob)) continue
            val h = kin.width / 2
            val kLow = floatArrayOf(kin.feet[0] - h, kin.feet[1], kin.feet[2] - h)
            val kHigh = floatArrayOf(kin.feet[0] + h, kin.feet[1] + kin.height, kin.feet[2] + h)
            if (!(0 until 3).all { kHigh[it] >= low[it] - r && kLow[it] <= high[it] + r }) continue
            if (avoidWater && kin.inWater) continue
            val d = dist2(kin.feet, p)
            if (best < 0f || best > d) {
                best = d
                mount = kin.id
            }
        }
        return mountOf(cx, mob) != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val going = mountOf(cx, mob)?.let { it.alive && it.takes(mob) } == true && !mob.riding
        // What ends the goal clears its target.
        if (!going) mob.brain.target = null
        return going
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        val found = mountOf(cx, mob)
        hasPath = found != null && mob.mover.moveToMob(cx.finder, cx.terrain, found.feet, 1f)
        val far = found == null || reach2(mob, found) <= dist2(mob.mover.position, found.feet)
        if (far && !hasPath) {
            stop(mob, cx)
            delay = -BACKOFF * failed
        }
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        if (failed < maxFailed) failed++
        hasPath = false
        mount = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val found = mountOf(cx, mob)?.takeIf { it.takes(mob) }
        if (found == null) {
            stop(mob, cx)
            delay = -BACKOFF * failed
            return
        }
        if (reach2(mob, found) > dist2(mob.mover.position, found.feet) && found.alive) {
            cx.acts += GoalAct.Ride(found.id)
            stop(mob, cx)
            failed = 0
            return
        }
        if (--repath > 0) return
        repath = cx.random.nextInt(REPATH_SPAN) + REPATH_MIN
        if (hasPath) {
            mob.mover.lookAt(found.feet, LOOK_SPEED, LOOK_SPEED)
            mob.mover.moveToMob(cx.finder, cx.terrain, found.feet, 1f)
            hasPath = false
        }
    }

    private companion object {
        const val REPATH_MIN = 4
        const val REPATH_SPAN = 7
        const val BACKOFF = 20
        const val REACH_SLACK = 2f
        const val LOOK_SPEED = 30f
    }
}

/** The game's canAddPassenger for [rider] onto this mob: a seat free, a family it takes, and room for its width. */
fun Kin.takes(rider: GoalMob): Boolean {
    val rules = rideable ?: return false
    if (riders >= rules.seatCount) return false
    if (rules.passengerMaxWidth != 0f && rules.passengerMaxWidth <= rider.width) return false
    return rules.familyTypes.isEmpty() || rider.traits.families.any { it in rules.familyTypes }
}

/**
 * `behavior.mount_pathing`, after Basalt's: a mount whose rider is a mob
 * walks after the rider's target, repathing every 4 to 10 ticks.
 */
class MountPathingGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val targetDist = v.at("target_dist").float(0f)
    private val track = v.at("track_target").boolean(false)
    private var target: Long? = null
    private var repath = 0

    private fun riderTarget(mob: GoalMob, cx: GoalContext): Seen? {
        val rider = mob.seated.firstOrNull()?.takeIf { !it.player } ?: return null
        val kin = cx.world.kin.firstOrNull { it.id == rider.id } ?: return null
        return kin.target?.let(cx.world::find)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = riderTarget(mob, cx) ?: return false
        target = seen.id
        repath = cx.random.nextInt(REPATH) + REPATH_BASE
        return mob.mover.moveToMob(cx.finder, cx.terrain, seen.feet, speed)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (riderTarget(mob, cx) == null) return false
        val seen = target?.let(cx.world::find) ?: return false
        if (seen.health <= 0f) return false
        return track || !mob.mover.nav.done
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        repath = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
        mob.mover.stopNav()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        // It needs only its rider; it looks at the target first.
        if (mob.seated.firstOrNull()?.takeIf { !it.player } == null) return
        val seen = target?.let(cx.world::find)
        if (seen != null) mob.mover.lookAt(seen.eye, LOOK_SPEED, LOOK_SPEED)
        if (!track && (seen == null || !mob.canSee(cx, seen))) return
        if (--repath + 1 > 1) return
        repath = cx.random.nextInt(REPATH) + REPATH_BASE
        if (seen == null) return
        val w = mob.width
        val reach = (w + w) * (w + w) + seen.width + targetDist * targetDist
        if (reach <= dist2(mob.mover.position, seen.feet)) mob.mover.moveToMob(cx.finder, cx.terrain, seen.feet, speed)
    }

    private companion object {
        const val REPATH = 7
        const val REPATH_BASE = 4
        const val LOOK_SPEED = 30f
    }
}
