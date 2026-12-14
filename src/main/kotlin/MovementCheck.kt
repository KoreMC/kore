package org.koremc

import kotlinx.serialization.Serializable
import org.koremc.world.Vec3
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Kore's checks on how players move, as kore.json sets them. Kore doesn't
 * run the player's physics, so it refuses only what no way of moving
 * reaches in one input, with room to spare, and a real player is never put
 * back.
 */
@Serializable
data class MovementChecks(
    /** Whether a move farther than the player can go in one input is refused, and they're put back where they were. */
    val enabled: Boolean = true,
    /** How many refused moves within five seconds get the player kicked. 0 never kicks: they're only put back. */
    val kickAfter: Int = 5,
)

/** The farthest one input may move the player: sideways, up and down. */
internal data class Reach(val flat: Float, val rise: Float, val fall: Float) {
    companion object {
        /**
         * Gliding, spinning on a Riptide trident, or holding one that could
         * launch them: rockets, dives and Riptide in rain go far.
         */
        val LAUNCHED = Reach(GLIDE_REACH, GLIDE_REACH, GLIDE_REACH)

        /**
         * How far a player goes, flying or not, with flying [flyScale] times
         * the usual speed, and the levels of the Speed, Jump Boost and
         * Levitation they have.
         */
        fun of(flying: Boolean, flyScale: Float, speed: Int, jumpBoost: Int, levitation: Int): Reach {
            val faster = max(1f, 1f + SPEED_PER_LEVEL * speed)
            val lift = JUMP_LIFT + JUMP_BOOST_LIFT * jumpBoost + LEVITATION_LIFT * levitation
            if (flying) {
                val reach = FLY_REACH * max(1f, flyScale)
                return Reach(reach * faster, max(reach, lift + RISE_REACH), reach)
            }
            return Reach(WALK_REACH * faster, lift + RISE_REACH, FALL_REACH)
        }
    }
}

/**
 * Follows how far one player's moves go, as Basalt's movement check does,
 * which BDS's own correction of moves past its threshold is the model of:
 * each move is held to the player's [Reach], with a speed they had carried
 * over, and one the server gave them, by a knockback or a launch, added.
 */
internal class MovementCheck(private val kickAfter: Int = MovementChecks().kickAfter) {
    /** What became of a move. */
    enum class Verdict {
        /** Within reach: the player is where the client says. */
        TAKEN,

        /** Too far, but a correction is already on its way, which the client hasn't had yet. */
        REFUSED,

        /** Too far, so the client is put back, not counted against it: the server had just moved or pushed the player. */
        CORRECTED,

        /** Too far: the client is put back, and it counts. */
        COUNTED,

        /** Too far, once too often: the player is kicked. */
        KICKED,
    }

    /** Inputs left in which moves past reach aren't counted, after the server moved or pushed the player. */
    private var grace = 0

    /** The speed the server last gave the player, which their moves may add while the [grace] lasts. */
    private var push = 0f

    /** How far the last move taken went sideways, and down. */
    private var carriedFlat = 0f
    private var carriedFall = 0f

    /** Inputs left in which no other correction is sent: those the client sent before it had the last one still start from where it was. */
    private var quiet = 0

    /** Inputs judged so far. */
    private var inputs = 0L

    /** The inputs of the refused moves counted against the player in the last [COUNTED_INPUTS]. */
    private val counted = ArrayDeque<Long>()

    /** How many refused moves count against the player now. */
    val count get() = counted.size

    /** The server moved the player itself, by a teleport, a respawn or leaving a bed or a vehicle. */
    fun moved() {
        grace = PUSH_GRACE
    }

    /** The server gave the player a speed of [motion], by a knockback, a launch or a pull. */
    fun pushed(motion: Vec3) {
        moved()
        val speed = sqrt(motion.x * motion.x + motion.y * motion.y + motion.z * motion.z)
        if (speed.isFinite()) push = max(push, speed)
    }

    /** Whether the player may go from [from] to [to], their eyes, in one input, going [reach] at most. */
    fun judge(from: Vec3, to: Vec3, reach: Reach): Verdict {
        quiet = max(0, quiet - 1)
        inputs++
        while (counted.isNotEmpty() && inputs - counted.first() >= COUNTED_INPUTS) counted.removeFirst()
        if (grace == 0) push = 0f
        val pushedNow = grace > 0
        grace = max(0, grace - 1)
        val flat = hypot(to.x - from.x, to.z - from.z)
        val rise = to.y - from.y
        val allowedFlat = max(reach.flat, carriedFlat * AIR_DRAG + SPEED_SLACK) + push
        val allowedRise = max(reach.rise, -carriedFall) + push
        val allowedFall = max(reach.fall, carriedFall * FALL_DRAG + SPEED_SLACK) + push
        if (flat <= allowedFlat && rise <= allowedRise && -rise <= allowedFall) {
            carriedFlat = flat
            carriedFall = -rise
            return Verdict.TAKEN
        }
        if (quiet > 0) return Verdict.REFUSED
        quiet = QUIET_INPUTS
        if (pushedNow) return Verdict.CORRECTED
        counted.addLast(inputs)
        return if (kickAfter > 0 && count >= kickAfter) Verdict.KICKED else Verdict.COUNTED
    }
}

/** Blocks a move may go sideways on foot, in an input: a sprint jump on blue ice under a low ceiling stays well under it. */
private const val WALK_REACH = 3f

/** Blocks a move may rise, besides a jump's lift: a slime block's or a bubble column's stays under it. */
private const val RISE_REACH = 4f

/** Blocks a move may drop: gravity's 0.08 a tick against a drag of 0.02 ends at 3.92. */
private const val FALL_REACH = 5f

/** Each way, for a player flying at the usual speed. */
private const val FLY_REACH = 8f

/** Each way, gliding or launched by Riptide. */
private const val GLIDE_REACH = 16f

/** What each level of Speed adds to the walking speed. */
private const val SPEED_PER_LEVEL = 0.2f

/** A jump's lift, and what each Jump Boost and Levitation level adds. */
private const val JUMP_LIFT = 0.42f
private const val JUMP_BOOST_LIFT = 0.1f
private const val LEVITATION_LIFT = 0.05f

/** How much of a sideways speed carries to the next input in the air, the least friction there is, and how much a fall keeps. */
private const val AIR_DRAG = 0.91f
private const val FALL_DRAG = 0.98f
private const val SPEED_SLACK = 0.1f

/** Inputs after the server moves or pushes the player in which a move past reach isn't counted: two seconds. */
private const val PUSH_GRACE = 40

/** Inputs after a correction before another is sent: the round trip of a slow connection, half a second. */
private const val QUIET_INPUTS = 10

/** Inputs a refused move counts against the player for: five seconds. */
private const val COUNTED_INPUTS = 100
