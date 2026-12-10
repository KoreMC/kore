package org.koremc.entity

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * What riding needs to know of a rider, after Basalt: how far its position
 * is above its feet, [heightOffset], 1.62 for a player, whose position is
 * their eyes; the game's offset added to that in a seat, [ridingOffset],
 * -0.4 for a player; its size, and its families, which a vehicle's
 * `family_types` let on.
 */
data class RiderBody(
    val heightOffset: Float,
    val ridingOffset: Float,
    val width: Float,
    val height: Float,
    val families: List<String>,
)

/** One rider, by its entity ID, a player or a mob. */
data class Rider(val id: Long, val body: RiderBody, val player: Boolean)

/** A player as a rider sits: their eyes 1.62 above their feet, and sat 0.4 lower. */
val PLAYER_RIDER = RiderBody(heightOffset = 1.62f, ridingOffset = -0.4f, width = 0.6f, height = 1.8f, families = listOf("player"))

/**
 * The riders of one vehicle, by its `minecraft:rideable`, as Basalt keeps
 * them after the game: who may get on, which seat each takes, and where
 * that is. The rules may change, as another group brings the component,
 * and its riders stay.
 */
class Vehicle(var rules: Rideable) {
    private val seated = mutableListOf<Rider>()

    /** Who rides it, first rider first. */
    val riders: List<Rider> get() = seated

    fun has(id: Long) = seated.any { it.id == id }

    /** Whether it rides behind the first rider, which the game links as a passenger. */
    fun passenger(id: Long) = seated.indexOfFirst { it.id == id } > 0

    val full get() = seated.size >= rules.seatCount

    /** The rider in the seat that steers, if anyone's in it. */
    val controller: Rider? get() = seated.getOrNull(rules.controllingSeat)

    /**
     * The game's canAddPassenger: a seat free, and a rider of the right
     * family that fits. Whether the rider is on something else is the
     * caller's to know.
     */
    fun canAdd(rider: Rider): Boolean {
        if (full || has(rider.id)) return false
        if (rules.passengerMaxWidth != 0f && rules.passengerMaxWidth <= rider.body.width) return false
        return rules.familyTypes.isEmpty() || rider.body.families.any { it in rules.familyTypes }
    }

    /**
     * Seats [rider], if it may get on. A player goes in front of a first
     * rider that isn't one, taking the seat that steers, as the game's
     * addPassenger does.
     */
    fun add(rider: Rider): Boolean {
        if (!canAdd(rider)) return false
        if (rider.player && seated.firstOrNull()?.player == false) seated.add(0, rider) else seated += rider
        return true
    }

    /** Takes a rider off; those behind it move up a seat. */
    fun remove(id: Long): Rider? {
        val at = seated.indexOfFirst { it.id == id }
        return if (at < 0) null else seated.removeAt(at)
    }

    /**
     * The game's getSeatDescriptionOfPassenger: of the seats in use with
     * this many riders, the one at the rider's place, or none.
     */
    fun seat(id: Long): Seat? {
        val index = seated.indexOfFirst { it.id == id }
        if (index < 0) return null
        return rules.seats.filter { (it.minRiders == 0 && it.maxRiders == 0) || seated.size in it.minRiders..it.maxRiders }.getOrNull(index)
    }

    /**
     * What the game keeps as a rider's seat offset: the seat, with the
     * rider's own height and riding offset added. A rider's position is
     * above its feet by its height offset.
     */
    fun seatOffset(id: Long): FloatArray {
        val body = seated.firstOrNull { it.id == id }?.body
        val at = seat(id)?.position ?: listOf(0f, 0f, 0f)
        val height = body?.let { it.heightOffset + it.ridingOffset } ?: 0f
        return floatArrayOf(at[0], at[1] + height, at[2])
    }
}

/**
 * The game's getNewPassengerPosition: where [seatOffset] puts a rider on a
 * vehicle at [position] that has turned to [yaw] degrees.
 */
/** What a player riding a mob presses: their move keys, sideways and forwards, where they look, and whether they hold jump and sprint. */
data class RideInput(val rider: Long, val strafe: Float, val forward: Float, val pitch: Float, val yaw: Float, val jump: Boolean, val sprint: Boolean)

/**
 * The game's RideJumpTriggerSystem: while the jump key is held its count
 * goes up a tick at a time; let go, the strength, in hundredths, is a tenth
 * a tick for nine ticks, then 0.8 and a falling share of 0.2. The count
 * waits at -10 after. [ticks] is the count; the strength let go, or null.
 */
fun jumpCharge(ticks: IntArray, held: Boolean): Int? {
    if (held) {
        ticks[0]++
        return null
    }
    if (ticks[0] <= 0) {
        ticks[0] = minOf(ticks[0], 0)
        return null
    }
    val count = ticks[0] - 1
    val strength = if (count > 8) 2f / (count - 8) * 0.1f + 0.8f else (count + 1) * 0.1f
    ticks[0] = -10
    return (strength * 100f).toInt()
}

/** How much of a dash a let-go jump of [strength] gives: 0.4 and up to 0.4 more by 90, all of it from 90. */
fun jumpScale(strength: Int) = if (strength >= 90) 1f else 0.4f + strength * 0.4f / 90f

fun ridePosition(position: FloatArray, yaw: Float, seatOffset: FloatArray): FloatArray {
    val angle = yaw.toDouble() * -Math.PI / 180.0
    val s = sin(angle).toFloat()
    val c = cos(angle).toFloat()
    val (x, y, z) = Triple(seatOffset[0], seatOffset[1], seatOffset[2])
    return floatArrayOf(position[0] + x * c + z * s, position[1] + y, position[2] + z * c - x * s)
}

/** 1.26.60 lifts every landing by a little. */
private const val EXIT_UP = 0.001f

/** The squared distance below which a vehicle counts as not moving. */
private const val STILL_MOVED = 0.000_098_01f

/**
 * The game's ExitVehicleSystem, after Basalt: where a rider of [body] lands
 * from a vehicle at [at] that just went [moved], having sat at [seat], as
 * its position, above its feet. It tries beside the vehicle, then behind
 * and ahead of it, on the vehicle's level, then a block up and a block
 * down. With nowhere to stand, it lands on top of the vehicle, at [top].
 */
fun Terrain.exitPosition(body: RiderBody, at: FloatArray, moved: FloatArray, seat: FloatArray, top: Float): FloatArray {
    val (forward, right) = directions(moved)
    fun neg(v: FloatArray) = FloatArray(3) { -v[it] }
    fun add(a: FloatArray, b: FloatArray) = FloatArray(3) { a[it] + b[it] }
    val base = floatArrayOf(floor(at[0]) + 0.5f, floor(at[1]), floor(at[2]) + 0.5f)
    val pattern = listOf(
        right, neg(right), add(right, neg(forward)), add(neg(right), neg(forward)),
        add(right, forward), add(forward, neg(right)), neg(forward), forward,
    )
    for (layer in floatArrayOf(0f, 1f, -1f)) {
        for (each in pattern) {
            val step = each.copyOf().also { it[1] = layer }
            val height = canLand(body, add(base, step)) ?: continue
            return floatArrayOf(seat[0] + step[0], floor(at[1]) + height + layer + body.heightOffset + EXIT_UP, seat[2] + step[2])
        }
    }
    return floatArrayOf(at[0], top + body.heightOffset + EXIT_UP, at[2])
}

/** The game's calculateVehicleDirections: the way it moves along its main axis, and the way to its side. A vehicle at rest counts as going west. */
private fun directions(moved: FloatArray): Pair<FloatArray, FloatArray> {
    val (dx, dz) = moved[0] to moved[2]
    if (dx * dx + dz * dz <= STILL_MOVED) return floatArrayOf(-1f, 0f, 0f) to floatArrayOf(0f, 0f, -1f)
    fun sign(v: Float) = if (v < 0f) -1f else 1f
    val forward = if (abs(dx) > abs(dz)) floatArrayOf(sign(dx), 0f, 0f) else floatArrayOf(0f, 0f, sign(dz))
    return forward to floatArrayOf(-forward[2], 0f, forward[0])
}


/**
 * One place: there must be a floor, out of any liquid, and room for the
 * rider on it. How high the floor is. BDS put a player getting out of a
 * boat in water a block deep on top of the boat, not on the bed beside it.
 */
private fun Terrain.canLand(body: RiderBody, at: FloatArray): Float? {
    if (fluid(floorOf(at[0]), floorOf(at[1]), floorOf(at[2])) != null) return null
    val height = floorHeight(floorOf(at[0]), floorOf(at[1]), floorOf(at[2])) ?: return null
    val half = minOf(body.width, 1f) * 0.5f
    val low = floatArrayOf(at[0] - half, at[1] + height, at[2] - half)
    val high = floatArrayOf(at[0] + half, at[1] + height + body.height, at[2] + half)
    for (x in floorOf(low[0])..floorOf(high[0])) {
        for (y in floorOf(low[1])..floorOf(high[1])) {
            for (z in floorOf(low[2])..floorOf(high[2])) if (blocked(x, y, z, low, high)) return null
        }
    }
    return height
}

private fun Terrain.blocked(x: Int, y: Int, z: Int, low: FloatArray, high: FloatArray): Boolean {
    val bounds = bounds(x, y, z) ?: return false
    val corner = intArrayOf(x, y, z)
    for (n in 0..2) if (corner[n] + bounds[n + 3] <= low[n] || corner[n] + bounds[n] >= high[n]) return false
    return !passThrough(x, y, z)
}

/** The game's ignoredExitCollisionBlock: something climbed, that a rider may land in. */
private fun Terrain.passThrough(x: Int, y: Int, z: Int) = block(x, y, z)?.climbable == true

/**
 * The game's calculateBlockFloorHeight: how far above the bottom of the
 * block a rider would stand, if on anything. A block filling its height is
 * no floor unless it may be landed in; then, as with air, the block below
 * counts.
 */
private fun Terrain.floorHeight(x: Int, y: Int, z: Int): Float? {
    bounds(x, y, z)?.let { own ->
        if (own[4] < 1f) return own[4]
        if (!passThrough(x, y, z)) return null
    }
    val under = bounds(x, y - 1, z) ?: return null
    if (passThrough(x, y - 1, z)) return null
    // A block lower than a full one leaves the rider hanging, which the game doesn't allow.
    return (under[4] - 1f).takeIf { it >= 0f }
}

/** The one box around a block's boxes, as the game's getCollisionShape gives it. */
private fun Terrain.bounds(x: Int, y: Int, z: Int): FloatArray? {
    val boxes = block(x, y, z)?.shape?.takeIf { it.isNotEmpty() } ?: return null
    val all = boxes.first().copyOf()
    for (b in boxes.drop(1)) {
        for (n in 0..2) {
            all[n] = minOf(all[n], b[n])
            all[n + 3] = maxOf(all[n + 3], b[n + 3])
        }
    }
    return all
}
