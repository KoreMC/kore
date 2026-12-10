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

    /** A mount as find_mount follows it: where it is, how wide, alive, and whether it would take the mob now. */
    private class Mount(val at: FloatArray, val width: Float, val alive: Boolean, val takes: Boolean)

    /**
     * The mount it found, as the world sees it now: a mob, or a player. A
     * player's position is at their eyes, as the game keeps it: a parrot
     * meant to get within mount_distance of the feet hovered over its
     * player's head for good, Basalt found.
     */
    private fun mountOf(cx: GoalContext, rider: GoalMob): Mount? {
        val id = mount ?: return null
        cx.world.kin.firstOrNull { it.id == id }?.let { return Mount(it.feet, it.width, it.alive && it.health > 0f, it.takes(rider)) }
        val seen = cx.world.players.firstOrNull { it.id == id } ?: return null
        return Mount(seen.eye(), seen.width, seen.health > 0f, shoulderTakes(seen, rider, cx.world.players))
    }

    private fun reach2(mob: GoalMob, mount: Mount): Float {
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
        // Players are mobs to the search too.
        for (seen in cx.world.players) {
            val h = seen.width / 2
            val o = floatArrayOf(seen.feet[0] - h, seen.feet[1], seen.feet[2] - h, seen.feet[0] + h, seen.feet[1] + seen.height, seen.feet[2] + h)
            if (!(0 until 3).all { o[it + 3] >= low[it] - r && o[it] <= high[it] + r }) continue
            if (seen.health <= 0f || !shoulderTakes(seen, mob, cx.world.players)) continue
            if (avoidWater && seen.swimming) continue
            val d = dist2(seen.eye(), p)
            if (best < 0f || best > d) {
                best = d
                mount = seen.id
            }
        }
        return mountOf(cx, mob) != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val going = mountOf(cx, mob)?.let { it.alive && it.takes } == true && !mob.riding
        // What ends the goal clears its target.
        if (!going) mob.brain.target = null
        return going
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        val found = mountOf(cx, mob)
        hasPath = found != null && mob.mover.moveToMob(cx.finder, cx.terrain, found.at, 1f)
        val far = found == null || reach2(mob, found) <= dist2(mob.mover.position, found.at)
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
        val found = mountOf(cx, mob)?.takeIf { it.takes }
        if (found == null) {
            stop(mob, cx)
            delay = -BACKOFF * failed
            return
        }
        if (reach2(mob, found) > dist2(mob.mover.position, found.at) && found.alive) {
            cx.acts += GoalAct.Ride(mount ?: return)
            stop(mob, cx)
            failed = 0
            return
        }
        if (--repath > 0) return
        repath = cx.random.nextInt(REPATH_SPAN) + REPATH_MIN
        if (hasPath) {
            mob.mover.lookAt(found.at, LOOK_SPEED, LOOK_SPEED)
            mob.mover.moveToMob(cx.finder, cx.terrain, found.at, 1f)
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

/** Where a player's eyes are, which the game keeps as their position. */
internal fun Seen.eye() = floatArrayOf(feet[0], feet[1] + eyeHeight, feet[2])

/**
 * The game's Player::canAddPassenger for a mob: not a spectator, a parrot
 * not onto another player while its owner is about, then the player's
 * rideable: a free shoulder for a tamed parrot.
 */
fun shoulderTakes(seen: Seen, rider: GoalMob, players: List<Seen>): Boolean {
    if (!seen.visible || seen.mob) return false
    val owner = rider.owner?.let { id -> players.firstOrNull { it.id == id } }
    if (rider.identifier == "minecraft:parrot" && owner != null && owner.id != seen.id) return false
    val rules = Traits.PLAYER_RIDEABLE
    if (seen.shoulders >= rules.seatCount) return false
    if (rules.passengerMaxWidth != 0f && rules.passengerMaxWidth <= rider.width) return false
    return rules.familyTypes.isEmpty() || rider.traits.families.any { it in rules.familyTypes }
}
