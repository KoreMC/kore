package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/*
 * The fliers' goals, as Basalt ports BDS's RandomFlyingGoal,
 * RandomHoverGoal and FollowMobGoal: a parrot strolls through the air and
 * now and then lands on top of a tree, a bee drifts to spots lifted off the
 * ground ahead of it, and a wild parrot follows the mobs about it.
 */

/** The random position helper's tries. */
private const val FLY_TRIES = 10

/**
 * `behavior.random_fly`: random_stroll for fliers, whose position may be a
 * perch on a tree. A mob idle long, as one far from any player, doesn't
 * take off.
 */
class RandomFlyGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val xz = max(v.at("xz_dist").int(10), 1)
    private val y = max(v.at("y_dist").int(7), 1)
    private val trees = v.at("can_land_on_trees").boolean(true)
    private var to = FloatArray(3)
    private var done = false

    private fun land(mob: GoalMob, cx: GoalContext) = mob.landPosition(cx, xz, y)

    private fun position(mob: GoalMob, cx: GoalContext): FloatArray? {
        if (RandomSwimGoal.overWater(mob, cx)) {
            val spot = land(mob, cx)
            if (!trees || cx.random.nextFloat() < PERCH_CHANCE) return spot ?: land(mob, cx)
        } else if (!trees || cx.random.nextFloat() < PERCH_CHANCE) {
            return land(mob, cx)
        }
        return perch(mob, cx) ?: land(mob, cx)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.riding || mob.idle > IDLE_LIMIT) return false
        if (cx.random.nextInt(INTERVAL) != 0) return false
        to = position(mob, cx) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !done

    override fun start(mob: GoalMob, cx: GoalContext) {
        done = !mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        done = false
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        done = mob.mover.nav.done
    }

    companion object {
        /** A mob idle longer than this doesn't take off. */
        const val IDLE_LIMIT = 99
        /** One start in this many ticks, whatever the component's interval. */
        const val INTERVAL = 120
        const val PERCH_CHANCE = 0.001f
    }
}

/** A tree block: one of the log groups, or leaves. */
private fun tree(cx: GoalContext, x: Int, y: Int, z: Int): Boolean {
    val name = cx.terrain.block(x, y, z)?.name ?: return false
    return "leaves" in name || perchable(name)
}

/** The game's two log groups, which parrots perch in: every wood's log and wood, stripped or not. */
internal fun perchable(name: String): Boolean {
    if (!name.startsWith("minecraft:")) return false
    val bare = name.removePrefix("minecraft:").removePrefix("stripped_")
    val wood = when {
        bare.endsWith("_log") -> bare.removeSuffix("_log")
        bare.endsWith("_wood") -> bare.removeSuffix("_wood")
        else -> return false
    }
    return wood in PERCH_WOODS
}

private val PERCH_WOODS = setOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar")

/** The first free spot on top of a tree block in the box round the mob, in x, then z, then y order: two blocks of air over the tree. */
private fun perch(mob: GoalMob, cx: GoalContext): FloatArray? {
    val p = mob.mover.position
    val at = intArrayOf(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
    fun air(x: Int, y: Int, z: Int) = cx.terrain.block(x, y, z)?.isAir == true
    for (x in at[0] - 3..at[0] + 2) for (z in at[2] - 3..at[2] + 2) for (y in at[1] - 6..at[1] + 5) {
        if (x == at[0] && y == at[1] && z == at[2] || !tree(cx, x, y - 1, z)) continue
        if (air(x, y, z) && air(x, y + 1, z)) return floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())
    }
    return null
}

/**
 * `behavior.random_hover`: drifts to random spots ahead of the mob, lifted
 * above the ground, and picks the next each time it arrives.
 */
class RandomHoverGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val interval = max(v.at("interval").int(120), 1)
    private val xz = v.at("xz_dist").int(10)
    private val y = v.at("y_dist").int(7)
    private val yOffset = v.at("y_offset").int(0)
    private val hover = v.at("hover_height").range(0f to 0f).let { it.first.toInt() to it.second.toInt() }
    private var to: FloatArray? = null

    /** Actor flag 23: a resting mob doesn't hover about. */
    private fun resting(mob: GoalMob) = mob.brain.flag(RESTING) || mob.traits.flag(RESTING)

    /** A spot on the ground lifted by the hover height, then one in the air, each kept only when the mob can head there. */
    private fun find(mob: GoalMob, cx: GoalContext) {
        to = null
        val yaw = Math.toRadians(mob.mover.headYaw.toDouble()).toFloat()
        val ahead = floatArrayOf(-sin(yaw), 0f, cos(yaw))
        for (air in listOf(false, true)) {
            val spot = mob.randomPosition(cx, xz, y, ahead, tries = FLY_TRIES, yOffset = yOffset, air = air, hover = hover) ?: continue
            if (mob.mover.canPathTo(cx.finder, spot)) {
                to = spot
                return
            }
        }
    }

    private fun go(mob: GoalMob, cx: GoalContext) {
        val at = to ?: return
        if (!mob.mover.moveTo(cx.finder, cx.terrain, at, speed)) to = null
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (resting(mob) || cx.random.nextInt(interval) != 0) return false
        find(mob, cx)
        return to != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !resting(mob) && to != null

    override fun start(mob: GoalMob, cx: GoalContext) = go(mob, cx)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (mob.mover.nav.done) {
            find(mob, cx)
            go(mob, cx)
        }
    }

    private companion object {
        const val RESTING = 23
    }
}

/**
 * `behavior.follow_mob`: now and then the mob picks a mob round it at
 * random, or the first of its preferred type, and follows it to within its
 * stop distance. Parrots follow other mobs.
 */
class FollowMobGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val stopDistance = v.at("stop_distance").float(2f)
    private val range = v.at("search_range").int(0)
    private val preferred = v.at("preferred_actor_type").text?.let { if (':' in it) it else "minecraft:$it" }
    private val filters = Filter.of(v.at("filters"))
    private var target: Long? = null
    private var timer = 0

    /** The game's default filter: not of the mob's own type family nor one it skips, and alive. */
    private fun plain(mob: GoalMob, kin: Kin): Boolean {
        val own = mob.identifier.removePrefix("minecraft:")
        return kin.families.none { it == own || it in SKIPPED } && kin.alive && kin.health > 0f
    }

    private fun keeps(mob: GoalMob, seen: Seen, kin: Kin?) = when {
        filters != null -> mob.passesWith(filters, seen)
        kin != null -> plain(mob, kin)
        else -> false
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.random.nextInt(CHANCE) != 0) return false
        val r = range.toFloat()
        val b = mob.mover.bounds()
        fun near(feet: FloatArray, width: Float, height: Float): Boolean {
            val h = width / 2f
            val o = floatArrayOf(feet[0] - h, feet[1], feet[2] - h, feet[0] + h, feet[1] + height, feet[2] + h)
            return (0..2).all { o[it + 3] >= b[it] - r && o[it] <= b[it + 3] + r }
        }
        val kept = ArrayList<Pair<Long, String>>()
        for (seen in cx.world.players) {
            if (seen.visible && near(seen.feet, seen.width, seen.height) && keeps(mob, seen, null)) kept += seen.id to "minecraft:player"
        }
        for (kin in cx.world.kin) {
            if (kin.id == mob.id || !near(kin.feet, kin.width, kin.height) || !keeps(mob, kin.seen(), kin)) continue
            kept += kin.id to kin.kind
        }
        if (kept.isEmpty()) return false
        target = preferred?.let { p -> kept.firstOrNull { it.second == p }?.first } ?: kept[cx.random.nextInt(kept.size)].first
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = target?.let(cx.world::find) ?: return false
        if (seen.health <= 0f || mob.mover.nav.done) return false
        return dist2(mob.mover.position, seen.feet) > stopDistance * stopDistance
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
        mob.mover.stopNav()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val id = target ?: return
        val seen = cx.world.find(id) ?: return
        if (cx.world.kin.any { it.id == id && it.leashed } || seen.health <= 0f) return
        mob.mover.lookAt(floatArrayOf(seen.feet[0], seen.feet[1] + seen.eyeHeight, seen.feet[2]), LOOK_YAW, LOOK_PITCH)
        timer--
        if (timer + 1 > 1) return
        timer = REPATH
        if (!seen.visible) {
            mob.mover.stopNav()
            target = null
            return
        }
        if (stopDistance * stopDistance >= dist2(seen.feet, mob.mover.position)) {
            mob.mover.stopNav()
            return
        }
        mob.mover.moveToMob(cx.finder, cx.terrain, seen.feet, speed)
    }

    private companion object {
        /** One search in this many ticks. */
        const val CHANCE = 30
        const val REPATH = 10
        const val LOOK_YAW = 10f
        const val LOOK_PITCH = 40f
        /** The families the game's default filter turns away besides the mob's own type. */
        val SKIPPED = setOf("player", "squid", "dolphin", "pufferfish", "salmon", "tropicalfish", "cod", "glow_squid", "tadpole")
    }
}
