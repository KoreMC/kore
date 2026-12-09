package org.koremc.entity

import kotlinx.serialization.json.JsonObject
import kotlin.math.sqrt

/*
 * `minecraft:flocking` and the goal that follows a flock, as Basalt ports
 * BDS's FlockingComponent and FollowFlockGoal, which the cod, salmon and
 * tropical fish classes add themselves.
 *
 * A flock is a leader holding its members, itself among them. The leader's
 * navigation gives the flock its goal; each tick the world works out, for
 * every member, a steer from the leader's move, the goal, separation from
 * close members, cohesion towards the flock's middle, the blocks round it
 * and the water's surface, and the goal moves each member by its steer.
 */

/** The goal looks for a flock every second tick. */
private const val FOLLOW_INTERVAL = 2
/** A tick's steer goes 0.22 of the way from the mob's move to the wanted one. */
private const val STEER_BLEND = 0.22f

/** The priority and speed of the follow-flock goal a class adds itself: the fish's at 2. */
fun followFlockGoal(identifier: String): Pair<Int, Float>? = when (identifier) {
    "minecraft:cod" -> 2 to 0.09f
    "minecraft:salmon" -> 2 to 0.12f
    "minecraft:tropicalfish" -> 2 to 0.05f
    "minecraft:dolphin" -> 3 to 0.1f
    else -> null
}

/** `minecraft:flocking`, as Basalt reads it. */
class Flocking(
    val inWater: Boolean,
    val matchVariants: Boolean,
    val useCentreOfMass: Boolean,
    val lowLimit: Int,
    val highLimit: Int,
    val goalWeight: Float,
    val lonerChance: Float,
    val influenceRadius: Float,
    val breachInfluence: Float,
    val separationWeight: Float,
    val separationThreshold: Float,
    val cohesionWeight: Float,
    val cohesionThreshold: Float,
    val innerCohesionThreshold: Float,
    val minHeight: Float,
    val maxHeight: Float,
    val blockDistance: Float,
    val blockWeight: Float,
) {
    companion object {
        fun parse(v: JsonObject): Flocking {
            fun f(name: String, fallback: Float) = v[name].float(fallback)
            fun b(name: String) = v[name].boolean(false)
            return Flocking(
                inWater = b("in_water"), matchVariants = b("match_variants"), useCentreOfMass = b("use_center_of_mass"),
                lowLimit = v["low_flock_limit"].int(0), highLimit = v["high_flock_limit"].int(0),
                goalWeight = f("goal_weight", 0f), lonerChance = f("loner_chance", 0f), influenceRadius = f("influence_radius", 0f),
                breachInfluence = f("breach_influence", 0f), separationWeight = f("separation_weight", 1f), separationThreshold = f("separation_threshold", 2f),
                cohesionWeight = f("cohesion_weight", 1f), cohesionThreshold = f("cohesion_threshold", 1f),
                // The definition's own spelling.
                innerCohesionThreshold = f("innner_cohesion_threshold", 0f),
                minHeight = f("min_height", 0f), maxHeight = f("max_height", 0f), blockDistance = f("block_distance", 0f), blockWeight = f("block_weight", 0f),
            )
        }
    }
}

/**
 * A mob's flock as it holds it: whether it leads or belongs to one,
 * whether it may (a loner never), its flock's size limit, the members a
 * leader holds, itself among them, and what the world worked out.
 */
class Flock(var joinable: Boolean, var limit: Int) {
    var leader = false
    var inFlock = false
    /** The leader's navigation has somewhere to go, which the members take on. */
    var hasGoal = false
    val members = ArrayList<Long>()
    var centre = FloatArray(3)
    /** The leader's last move, which each member matches. */
    var leaderMove = FloatArray(3)
    var goal = FloatArray(3)
    /** The steer the world gave this member, a unit vector or none. */
    var steer = FloatArray(3)
    /** Past the cohesion threshold from the flock's middle: it goes at twice its speed. */
    var far = false

    /** Out of any flock, its members let go. */
    fun reset() {
        leader = false
        inFlock = false
        members.clear()
    }

    fun peer(looks: List<Int>) = FlockPeer(leader, inFlock, joinable, limit, members.size, looks)

    companion object {
        /** A new one: a loner by `loner_chance`, and a size limit drawn from the low to the high flock limit. */
        fun of(flocking: Flocking, random: kotlin.random.Random): Flock {
            val joinable = flocking.lonerChance.coerceIn(0f, 1f) <= random.nextFloat()
            val (low, high) = flocking.lowLimit to flocking.highLimit
            return Flock(joinable, if (high > low) low + random.nextInt(high - low) else low)
        }
    }
}

/** What another mob's flock looks like to one looking for a flock to join, and its variant, mark variant and colours. */
data class FlockPeer(val leader: Boolean, val inFlock: Boolean, val joinable: Boolean, val limit: Int, val members: Int, val looks: List<Int>)

/**
 * The follow-flock goal, as Basalt's FollowFlock: every second ask, a mob
 * off the ground near a flock that would take it, or a flock-less mob,
 * joins one, and follows its steer.
 */
class FollowFlockGoal(private val speed: Float) : Goal(MOVE or LOOK) {
    private var counter = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val due = counter >= FOLLOW_INTERVAL
        counter++
        if (!due) return false
        counter = 0
        val flock = mob.flock ?: return false
        val flocking = mob.traits.flocking ?: return false
        if (mob.mover.onGround || flock.inFlock || flock.leader) return false
        val b = grownBounds(mob.mover, flocking.influenceRadius)
        val own = mob.looks
        return cx.world.kin.any { kin ->
            val peer = kin.flock ?: return@any false
            if (kin.id == mob.id || kin.kind != mob.identifier || kin.baby || !touches(kin, b)) return@any false
            val alike = !flocking.matchVariants || peer.looks == own
            if (!peer.inFlock) !peer.leader && peer.joinable && alike else peer.leader && alike && peer.limit >= peer.members
        }
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.flock?.let { it.inFlock && !it.leader } == true && !mob.mover.onGround

    /** Joins a flock, which the world does; the navigation stops and takes its speed. */
    override fun start(mob: GoalMob, cx: GoalContext) {
        cx.acts += GoalAct.JoinFlock
        mob.mover.stopNav()
        mob.mover.nav.speed = speed
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.flock?.reset()
    }

    /** With a goal for the flock, the move control heads 0.22 of the way from its move to the steer, at twice its speed far from the flock, the steer held to twice its speed. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val flock = mob.flock ?: return
        if (flock.goal.all { it == 0f } || !flock.hasGoal) return
        val m = mob.mover
        val most = speed * 2f
        val modifier = if (m.controls.wanted != null) m.controls.wantedSpeed else 1f
        val s = (if (flock.far) most else speed) * modifier
        var wanted = FloatArray(3) { flock.steer[it] * s }
        val length = sqrt(wanted.fold(0f) { sum, v -> sum + v * v })
        if (length > most) wanted = FloatArray(3) { wanted[it] / length * most }
        val v = m.velocity
        m.setWanted(FloatArray(3) { (wanted[it] - v[it]) * STEER_BLEND + v[it] + m.position[it] }, 1f)
    }
}

/** A mover's box grown by a margin. */
fun grownBounds(mover: Mover, by: Float): FloatArray {
    val b = mover.bounds()
    return floatArrayOf(b[0] - by, b[1] - by, b[2] - by, b[3] + by, b[4] + by, b[5] + by)
}

private fun touches(kin: Kin, b: FloatArray): Boolean {
    val w = kin.width / 2
    val o = floatArrayOf(kin.feet[0] - w, kin.feet[1], kin.feet[2] - w, kin.feet[0] + w, kin.feet[1] + kin.height, kin.feet[2] + w)
    return (0..2).all { o[it + 3] > b[it] && o[it] < b[it + 3] }
}
