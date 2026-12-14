package org.koremc

import kotlinx.serialization.Serializable
import org.koremc.world.Vec3
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Kore's checks on how players move, as kore.json sets them. Kore doesn't
 * run the player's physics, so it refuses only what no way of moving does,
 * with room to spare, and a real player is never put back.
 */
@Serializable
data class MovementChecks(
    /** Whether a move farther than the player can go in one input is refused, and they're put back where they were. */
    val reach: Boolean = true,
    /** Whether a jump off nothing, as a fly hack makes, puts the player back on the last ground they stood on. */
    val flying: Boolean = true,
    /** Whether a vehicle the player steers going farther than any goes in one input is refused, and put back. */
    val vehicles: Boolean = true,
    /** How many times one check puts the player back within five seconds before they're kicked. 0 never kicks: they're only put back. */
    val kickAfter: Int = 5,
)

/** The checks, by the names plugins know them by. */
internal enum class MoveCheck(val scriptName: String) {
    /** A move farther than the player can go. */
    REACH("reach"),

    /** A jump off nothing. */
    FLYING("flying"),

    /** A vehicle steered farther than it goes. */
    VEHICLE("vehicle"),
}

/** What became of what a check judged. */
internal enum class Verdict {
    /** Nothing wrong: what the client says stands. */
    TAKEN,

    /** Refused, but a correction is already on its way, which the client hasn't had yet. */
    REFUSED,

    /** Refused, so the client is put back, not counted against it: the server had just moved or pushed the player. */
    CORRECTED,

    /** Refused: the client is put back, and it counts. */
    COUNTED,

    /** Refused, once too often: the player is kicked. */
    KICKED,
}

/**
 * The times one check refused a player, which wear off after
 * [COUNTED_INPUTS] of its inputs: [kickAfter] at once kicks them, unless
 * it's 0.
 */
internal class Violations(private val kickAfter: Int) {
    /** Inputs judged so far. */
    private var inputs = 0L

    /** The inputs of the refusals counted in the last [COUNTED_INPUTS]. */
    private val counted = ArrayDeque<Long>()

    /** How many refusals count against the player now. */
    val count get() = counted.size

    /** Another input judged, which may wear the oldest refusal off. */
    fun input() {
        inputs++
        while (counted.isNotEmpty() && inputs - counted.first() >= COUNTED_INPUTS) counted.removeFirst()
    }

    /** A refusal that counts: [Verdict.KICKED] if it's one too many, else [Verdict.COUNTED]. */
    fun count(): Verdict {
        counted.addLast(inputs)
        return if (kickAfter > 0 && count >= kickAfter) Verdict.KICKED else Verdict.COUNTED
    }

    /** Takes back the last refusal, which a plugin excused. */
    fun excuse() {
        counted.removeLastOrNull()
    }
}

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
internal class MovementCheck(kickAfter: Int = MovementChecks().kickAfter) {
    /** Inputs left in which moves past reach aren't counted, after the server moved or pushed the player. */
    private var grace = 0

    /** The speed the server last gave the player, which their moves may add while the [grace] lasts. */
    private var push = 0f

    /** How far the last move taken went sideways, and down. */
    private var carriedFlat = 0f
    private var carriedFall = 0f

    /** Inputs left in which no other correction is sent: those the client sent before it had the last one still start from where it was. */
    private var quiet = 0

    private val violations = Violations(kickAfter)

    /** How many refused moves count against the player now. */
    val count get() = violations.count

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
        violations.input()
        if (grace == 0) push = 0f
        val pushedNow = grace > 0
        grace = max(0, grace - 1)
        val flat = hypot(to.x - from.x, to.z - from.z)
        val rise = to.y - from.y
        val allowedFlat = max(reach.flat, carriedFlat * AIR_DRAG + SPEED_SLACK) + push
        val allowedRise = max(reach.rise, -carriedFall) + push
        val allowedFall = max(reach.fall, carriedFall * FALL_DRAG + SPEED_SLACK) + push
        if (flat <= allowedFlat && rise <= allowedRise && -rise <= allowedFall) {
            carry(from, to)
            return Verdict.TAKEN
        }
        if (quiet > 0) return Verdict.REFUSED
        quiet = QUIET_INPUTS
        if (pushedNow) return Verdict.CORRECTED
        return violations.count()
    }

    /** Takes back the last refusal, of a move from [from] to [to], which a plugin excused: the move stands. */
    fun excuse(from: Vec3, to: Vec3) {
        violations.excuse()
        quiet = 0
        carry(from, to)
    }

    private fun carry(from: Vec3, to: Vec3) {
        carriedFlat = hypot(to.x - from.x, to.z - from.z)
        carriedFall = from.y - to.y
    }
}

/**
 * Follows one player's jumps, as Basalt's fly check does: a player jumps
 * off something, so a jump when nothing has been under them for a while,
 * and nothing else explains being in the air, is a fly hack jumping off a
 * block of its own making. They're put back on the last ground they stood
 * on.
 */
internal class FlightCheck(kickAfter: Int = MovementChecks().kickAfter) {
    /** Where the player's eyes last were on the ground, or anywhere the air was explained. */
    var safe: Vec3? = null
        private set

    /** Inputs in a row with nothing under the player. */
    private var airborne = 0

    /** Inputs left in which a jump isn't judged: after a push of the server's, or a start of a glide, which can come a little after its jump. */
    private var grace = 0

    private val violations = Violations(kickAfter)

    /** How many jumps off nothing count against the player now. */
    val count get() = violations.count

    /** The server pushed the player, or they started gliding: a jump isn't judged for a little while. */
    fun excused() {
        grace = FLIGHT_GRACE
    }

    /**
     * The player's input, with their eyes at [eyes]: [supported] if
     * something's under them, [explained] if something else explains being
     * in the air, like water, a ladder or flying, and [jumped] if they
     * jumped.
     */
    fun judge(eyes: Vec3, supported: Boolean, explained: Boolean, jumped: Boolean): Verdict {
        violations.input()
        grace = max(0, grace - 1)
        if (supported || explained) {
            safe = eyes
            airborne = 0
            return Verdict.TAKEN
        }
        airborne++
        // A jump this soon off the ground is off an edge, or the ground the client went by: only one well into the air is flight.
        if (!jumped || airborne <= GROUND_GRACE || grace > 0) return Verdict.TAKEN
        return violations.count()
    }

    /** The player put back on [safe]: they start over there. */
    fun putBack() {
        airborne = 0
    }

    /** Takes back the last jump off nothing, which a plugin excused. */
    fun excuse() {
        violations.excuse()
    }
}

/**
 * Follows how far a vehicle one player steers goes, as Basalt holds it: a
 * vehicle the client drives, a boat or a tame horse, may go far, but none
 * goes [VEHICLE_REACH] blocks any way in one input.
 */
internal class VehicleCheck(kickAfter: Int = MovementChecks().kickAfter) {
    /** The vehicle last judged, whose first move after the player gets on isn't: the client may start from where it had it. */
    private var vehicle: Long? = null

    /** Inputs left in which no other correction is sent. */
    private var quiet = 0

    private val violations = Violations(kickAfter)

    /** How many refused drives count against the player now. */
    val count get() = violations.count

    /** Whether the vehicle [id] may go from [from] to [to] in one input. */
    fun judge(id: Long, from: Vec3, to: Vec3): Verdict {
        quiet = max(0, quiet - 1)
        violations.input()
        if (vehicle != id) {
            vehicle = id
            return Verdict.TAKEN
        }
        if (abs(to.x - from.x) <= VEHICLE_REACH && abs(to.y - from.y) <= VEHICLE_REACH && abs(to.z - from.z) <= VEHICLE_REACH) return Verdict.TAKEN
        if (quiet > 0) return Verdict.REFUSED
        quiet = QUIET_INPUTS
        return violations.count()
    }

    /** Takes back the last refused drive, which a plugin excused. */
    fun excuse() {
        violations.excuse()
        quiet = 0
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

/** Inputs after a push or a glide's start in which a jump isn't judged. */
private const val FLIGHT_GRACE = 10

/**
 * Inputs a jump stays a jump off the ground after leaving it: off an edge,
 * a step behind the client, or bunny-hopping. A fly hack is in the air far
 * longer, so this kills false alarms without sparing it.
 */
private const val GROUND_GRACE = 6

/** Blocks a vehicle may go any way in one input: a boat on blue ice or a horse's jump stays far under it. */
private const val VEHICLE_REACH = 8f

/** Inputs after a correction before another is sent: the round trip of a slow connection, half a second. */
private const val QUIET_INPUTS = 10

/** Inputs a refusal counts against the player for: five seconds. */
private const val COUNTED_INPUTS = 100
