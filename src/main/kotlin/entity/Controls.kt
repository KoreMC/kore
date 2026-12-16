package org.koremc.entity

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.withSign

/*
 * The controls that turn where a mob wants to go and look into input, as
 * Basalt ports `minecraft:movement.basic`: it turns at most 30 degrees a
 * tick, eases its speed in, slows over its path's last block and jumps
 * for what it can't step up; a mob without gravity is pushed straight at
 * where it's going. The look control turns its head to what a goal looks
 * at, and the body control keeps its body under its head.
 */

/** `movement.basic`'s `max_turn`. */
internal const val MAX_TURN = 30f
/** The step a mob in water jumps for rather than walks up. */
private const val WATER_STEP = 0.009f
private const val DEGREES = 57.295_776f
/** How far a head turns from the body, and back towards it a tick when nothing's looked at; how far a moving body turns a tick. */
private const val MAX_HEAD_TURN = 75f
private const val HEAD_RETURN = 10f
private const val BODY_TURN = 25f
/** Ticks a still mob's head must hold before its body turns to follow, and the ticks that takes. */
private const val HEAD_STABLE_TICKS = 10
private const val BODY_CATCH_UP_TICKS = 10
/** Moves below this squared distance a tick don't count as moving. */
private const val MOVING2 = 2.5e-7f

/** The move, look and body controls' state. */
class Controls {
    /** Where the move control is heading, and at what speed modifier. */
    var wanted: FloatArray? = null
    var wantedSpeed = 0f
    /** The speed it last chose. */
    var moveSpeed = 0f
    /** The speed the basic move control set this tick, which ground travel moves by in place of the movement attribute. */
    var walkSpeed: Float? = null
    /** What the look control turns to this tick, and how fast: yaw then pitch. */
    var look: FloatArray? = null
    var lookYawSpeed = 0f
    var lookPitchSpeed = 0f
    internal var stableHead = 0f
    internal var stableTicks = 0
    internal val lastPosition = FloatArray(3)
    /** `minecraft:movement.skip`'s hops, a rabbit's. */
    internal val hopper = Hopper()
    /** `minecraft:movement.jump`'s ticks to its next hop, a slime's, drawn on its first tick, and the yaw a slime goal turns it to. */
    internal var slimeDelay: Int? = null
    var lookYaw: Float? = null
    /**
     * The hover control has run, and the mob hovers from then on without
     * gravity, as Basalt found BDS's bee did; and where it last headed,
     * which the hover control brakes by even once it stops heading anywhere.
     */
    var hovering = false
        internal set
    internal var lastWanted: FloatArray? = null
    /** A yaw and pitch the look control turns the head to this tick, as the glide asks. */
    internal var lookGlide: Pair<Float, Float>? = null
    /** `movement.glide`'s state: its speed, the wanted position it was first turned back from a wall at, and the bumps since. */
    internal val glider = Glider()
}

class Glider {
    internal var speed = 0f
    internal var saved: FloatArray? = null
    internal var bumped = 0
}

/**
 * One kind of hop: how far it carries (its speed modifier is 1.5 times
 * this), the ticks before the next, and the jump animation's length.
 */
data class JumpInfo(val distanceScale: Float, val delay: Int, val animation: Int)

/**
 * `minecraft:jump.dynamic`'s kinds of hop, by the dynamic jump control's
 * number: none and the take-off of a jump asked for are the game's own,
 * walk is `regular_skip_data` and sprint `fast_skip_data`.
 */
data class DynamicJump(val kinds: List<JumpInfo>) {
    companion object {
        fun parse(value: kotlinx.serialization.json.JsonElement): DynamicJump {
            fun skip(key: String): JumpInfo {
                val data = value.obj?.get(key)?.obj
                return JumpInfo(data?.get("distance_scale").float(1f), data?.get("jump_delay").int(30), data?.get("animation_duration").int(1))
            }
            return DynamicJump(listOf(JumpInfo(0f, 30, 1), skip("regular_skip_data"), JumpInfo(1f, 14, 5), skip("fast_skip_data")))
        }
    }
}

/**
 * A hopper's state: the jump kind, the ticks before the next hop, its
 * jumping, which a hop keeps until it lands, and the animation its last
 * hop asked for, which those who see it are sent.
 */
class Hopper {
    internal var kind = HOP_NONE
    internal var delay = 0
    internal var jumping = false
    internal var wasOnGround = false
    var animation = 0
        internal set
    /** Each hop started, for those who see it to animate. */
    var hops = 0
        internal set
}

private const val HOP_NONE = 0
private const val HOP_WALK = 1
private const val HOP_TAKE_OFF = 2
private const val HOP_SPRINT = 3

/** Past this speed modifier a hopper's hops are a sprint's. */
private const val SPRINT_HOP_SPEED = 0.8f

/** Turns [from] towards [to] by at most [max] degrees, the short way round. */
fun approach(from: Float, to: Float, max: Float): Float {
    var d = (to - from + 180f) % 360f
    if (d < 0f) d += 360f
    return (d - 180f).coerceIn(-max, max) + from
}

/** An angle in -180 to 180. */
private fun wrap(degrees: Float): Float {
    val wrapped = degrees % 360f
    return when {
        wrapped >= 180f -> wrapped - 360f
        wrapped < -180f -> wrapped + 360f
        else -> wrapped
    }
}

/** Heads the move control for [at], at [speed] times its movement. */
fun Mover.setWanted(at: FloatArray, speed: Float) {
    controls.wanted = at
    controls.wantedSpeed = speed
}

fun Mover.clearWanted() {
    controls.wanted = null
}

/** Asks the look control to turn to a point this tick. A later ask the same tick loses. */
fun Mover.lookAt(point: FloatArray, yawSpeed: Float, pitchSpeed: Float) {
    if (controls.look != null) return
    controls.look = point
    controls.lookYawSpeed = yawSpeed
    controls.lookPitchSpeed = pitchSpeed
}

/**
 * The speed it walks at towards a point: slower over its path's last
 * block, else easing up by a tenth of the speed a tick.
 */
private fun Mover.moveSpeedTo(at: FloatArray, speed: Float): Float {
    val end = nav.heldEnd() ?: return controls.moveSpeed
    val from = if (!onGround) bounds().let { floatArrayOf((it[0] + it[3]) * 0.5f, (it[1] + it[4]) * 0.5f, (it[2] + it[5]) * 0.5f) } else position
    val d2 = (from[0] - at[0]) * (from[0] - at[0]) + (from[1] - at[1]) * (from[1] - at[1]) + (from[2] - at[2]) * (from[2] - at[2])
    val current = controls.moveSpeed
    val last = floorOf(at[0]) == end[0] && floorOf(at[1]) == end[1] && floorOf(at[2]) == end[2] && d2 < 1f
    var s = when {
        last -> max(0.5f * speed, speed - (1f - d2) * speed)
        speed > current -> min(speed, 0.1f * speed + current)
        else -> speed
    }
    if (s > 0.25f && position[1] > at[1]) {
        val movement = speed()
        val v = if (current > movement) max(movement, current - 0.1f * speed) else 0.25f
        s = min(v, 0.25f)
    }
    controls.moveSpeed = s
    return s
}

/** The yaw a walking mob turns to for a move: faster while speeding up, and not at all for a tiny move. */
private fun Mover.turnYaw(dx: Float, dz: Float, newSpeed: Float): Float {
    val w = width * 0.25f
    val r = if (w > 0.25f) 0.25f else max(w, 0.05f)
    if (dz * dz + dx * dx <= r * r) return yaw
    val target = atan2(dz, dx) * DEGREES - 90f
    val current = controls.moveSpeed
    var turn = MAX_TURN
    if (newSpeed > current && newSpeed > 0f && current > 0f) {
        val t = MAX_TURN / (current / newSpeed)
        turn = if (2f * MAX_TURN < t) 2f * MAX_TURN else max(t, MAX_TURN)
    }
    return approach(yaw, target, turn)
}

private const val GLIDE_TURN = 4f
private const val GLIDE_LOOK_YAW = 60f
private const val GLIDE_LOOK_PITCH = 20f
private const val GLIDE_EASE = 0.2f
private const val RAD = 0.017_453_292f
private const val SIN_SCALE = 10_430.378f
private const val SIN_QUARTER = 16_384f

private fun tableSin(i: Float): Float = kotlin.math.sin((i.toInt() and 0xFFFF) * (2.0 * Math.PI / 65536.0)).toFloat()

/**
 * `minecraft:movement.glide`, the phantom's, after Basalt's port of the
 * game's: it swoops towards the wanted position, turning at most 4 degrees
 * a tick, slowing in turns and turning back from a wall, by easing its
 * velocity a fifth of the way to the speed along the way. Its travel then
 * takes the usual drag.
 */
private fun Mover.glideControl() {
    val (start, turning) = traits.glide
    val glider = controls.glider
    val wanted = controls.wanted ?: return
    val modifier = controls.wantedSpeed
    if (glider.speed == 0f) glider.speed = start
    var check = glider.bumped > 3
    if (bumped) {
        yaw += 180f
        glider.speed = start
        if (glider.bumped == 0) glider.saved = wanted.copyOf()
        glider.bumped++
        check = glider.bumped > 3
    }
    if (check) {
        if (glider.saved?.contentEquals(wanted) == true) controls.wanted = null
        glider.bumped = 0
    }
    if (controls.wanted == null) return
    var dx = wanted[0] - position[0]
    val dy = wanted[1] - position[1]
    var dz = wanted[2] - position[2]
    val flat0 = dx * dx + dz * dz
    val f = if (flat0 != 0f) 1f - abs(0.7f * dy) / sqrt(flat0) else 1f
    dx *= f
    dz *= f
    val flat = sqrt(dx * dx + dz * dz)
    val dist = sqrt(dy * dy + flat * flat)

    val before = yaw
    val current = wrap(before + 90f)
    val target = wrap(atan2(dz, dx) * DEGREES)
    val turn = wrap(target - current)
    val turned0 = approach(current, turn + current, GLIDE_TURN) - 90f
    yaw = turned0
    bodyYaw = turned0

    val turned = wrap(before - turned0)
    val cruise = speed() * modifier
    glider.speed = if (abs(turned) >= 3f) {
        approachLinear(glider.speed, turning * modifier, 0.025f)
    } else {
        approachLinear(glider.speed, cruise, abs(1.8f / glider.speed * 0.005f))
    }
    val speed = glider.speed
    val pitch = atan2(-dy, flat) * DEGREES
    if (controls.look == null) controls.lookGlide = turned0 to -pitch
    val along = (turned0 + 90f) * RAD * SIN_SCALE
    val push = if (abs(dist) >= 1.192_092_9e-7f) floatArrayOf(
        abs(dx / dist) * (tableSin(along + SIN_QUARTER) * speed),
        abs(dy / dist) * (tableSin(pitch * -RAD * SIN_SCALE) * speed),
        abs(dz / dist) * (tableSin(along) * speed),
    ) else FloatArray(3)
    for (axis in 0..2) velocity[axis] += (push[axis] - velocity[axis]) * GLIDE_EASE
    fall = 0f
}

/** Moves [from] towards [to] by at most [step], as BDS's linear approach. */
private fun approachLinear(from: Float, to: Float, step: Float) = if (from < to) minOf(from + step, to) else maxOf(from - step, to)

/** The move control its `minecraft:movement.*` component gives it. Kore has the basic one so far, which every walker uses. */
fun Mover.moveControl() {
    val jump = traits.dynamicJump
    when {
        traits.movement == "skip" && jump != null -> hopControl(jump)
        traits.movement == "jump" -> slimeControl()
        // movement.sway is the swim control plus a sway every vanilla fish sets to nothing.
        traits.movement == "swim" || traits.movement == "sway" -> swimControl()
        traits.movement == "dolphin" -> dolphinControl()
        traits.movement == "amphibious" && inWater -> amphibiousControl()
        traits.movement == "fly" -> flyControl()
        traits.movement == "hover" -> hoverControl()
        traits.movement == "glide" -> glideControl()
        else -> basicControl()
    }
}

/**
 * `minecraft:movement.jump`, the slime move control, after Basalt's port of
 * the game's: it turns to what a goal turns it to, or looks at, and on the
 * ground waits out a random delay standing still, then hops forward.
 */
private fun Mover.slimeControl() {
    val (low, high) = traits.jumpDelay
    fun draw() = (((high - low) * kotlin.random.Random.nextFloat() + low) * 20).toInt()
    if (controls.slimeDelay == null) controls.slimeDelay = draw()
    val turnTo = controls.lookYaw ?: controls.look?.let { atan2(it[2] - position[2], it[0] - position[0]) * DEGREES - 90f }
        ?: controls.wanted?.takeIf { (it[0] - position[0]) * (it[0] - position[0]) + (it[2] - position[2]) * (it[2] - position[2]) > 0.01f }
            ?.let { atan2(it[2] - position[2], it[0] - position[0]) * DEGREES - 90f }
    controls.lookYaw = null
    if (turnTo != null) yaw = approach(yaw, turnTo, MAX_TURN)
    headYaw = yaw
    bodyYaw = yaw
    controls.walkSpeed = null
    if (controls.wanted == null) {
        input[2] = 0f
        return
    }
    val modifier = controls.wantedSpeed
    controls.wanted = null
    input[2] = modifier * speed()
    if (!onGround) return
    val left = controls.slimeDelay ?: 0
    controls.slimeDelay = left - 1
    if (left > 1) {
        input[2] = 0f
        return
    }
    controls.slimeDelay = draw()
    jumping = true
}

/** A hop: the speed set to 1.5 times its kind's reach, and its animation. */
private fun Mover.hop(jump: DynamicJump) {
    val info = jump.kinds[controls.hopper.kind]
    setHopSpeed(info.distanceScale * 1.5f)
    controls.hopper.animation = info.animation
    controls.hopper.hops++
}

private fun Mover.setHopSpeed(speed: Float) {
    controls.moveSpeed = speed
    if (controls.wanted != null) controls.wantedSpeed = speed
}

/**
 * `minecraft:movement.skip` with `minecraft:jump.dynamic`, the game's hop
 * move control and dynamic jump control, after Basalt: a rabbit only moves
 * while a hop lasts, and lands to wait its kind's delay before the next.
 */
private fun Mover.hopControl(jump: DynamicJump) {
    val hopper = controls.hopper
    val modifier = if (controls.wanted != null) controls.wantedSpeed else 0f
    hopper.kind = if (modifier > SPRINT_HOP_SPEED) HOP_SPRINT else HOP_WALK
    if (hopper.delay > 0) hopper.delay--
    if (onGround) {
        if (!hopper.wasOnGround) {
            hopper.jumping = false
            hopper.delay = jump.kinds[hopper.kind].delay
            hopper.kind = HOP_NONE
        }
        val node = nav.node()
        if (node != null && hopper.delay == 0) {
            yaw = atan2(node.z + 0.5f - position[2], node.x + 0.5f - position[0]) * DEGREES - 90f
            hopper.jumping = true
            hop(jump)
        }
    }
    if (onGround && !hopper.jumping) setHopSpeed(0f)
    hopMoves()
    if (jumping) {
        hopper.kind = HOP_TAKE_OFF
        hop(jump)
        hopper.jumping = true
    }
    jumping = hopper.jumping
    hopper.wasOnGround = onGround
}

/** The hop control's walk once a hop is under way: the basic control's, with no easing of its speed. */
private fun Mover.hopMoves() {
    if (hasGravity()) input[2] = 0f
    controls.walkSpeed = null
    val wanted = controls.wanted ?: return
    val modifier = controls.wantedSpeed
    val dx = wanted[0] - position[0]
    val dz = wanted[2] - position[2]
    val dy = wanted[1] - position[1]
    val d2 = dx * dx + dy * dy + dz * dz
    if (!hasGravity()) return fly3d(floatArrayOf(dx, dy, dz), d2, modifier)
    if (d2 < 0.1f) {
        controls.wanted = null
        return
    }
    val w = width * 0.25f
    val r = if (w > 0.25f) 0.25f else max(w, 0.05f)
    if (dz * dz + dx * dx > r * r) yaw = approach(yaw, atan2(dz, dx) * DEGREES - 90f, MAX_TURN)
    val speed = speed() * modifier
    controls.moveSpeed = speed
    // Unlike the basic control's walk, a hop's speed isn't in its travel: the ground push is the mob's own speed.
    input[2] = speed
    if (dy > 0.009f && max(width, 1f) > dx * dx + dz * dz) jumping = true
}

private fun Mover.averageSize() = (height + width * 2f) / 3f

/** A mob that doesn't fall is pushed at where it's going, facing the way it goes. */
private fun Mover.fly3d(delta: FloatArray, d2: Float, modifier: Float) {
    val d = sqrt(d2)
    if (averageSize() > d) {
        controls.wanted = null
        for (axis in 0..2) velocity[axis] *= 0.5f
        return
    }
    for (axis in 0..2) velocity[axis] += delta[axis] / d * 0.05f * modifier
    yaw = approach(yaw, atan2(-velocity[0], velocity[2]) * DEGREES, MAX_TURN)
    bodyYaw = yaw
}

/** `minecraft:movement.fly`: the velocity pushed at the target by the movement attribute, facing the way it goes. The navigation sets the target again each tick. */
private fun Mover.flyControl() {
    val wanted = controls.wanted ?: return
    controls.wanted = null
    val modifier = controls.wantedSpeed
    val delta = FloatArray(3) { wanted[it] - position[it] }
    val d2 = delta.fold(0f) { sum, v -> sum + v * v }
    val d = sqrt(d2)
    if (averageSize() > d) for (axis in 0..2) velocity[axis] *= 0.25f
    if (d2 != 0f) {
        val push = 0.05f * modifier * speed() / d
        for (axis in 0..2) velocity[axis] += delta[axis] * push
    }
    yaw = atan2(-velocity[0], velocity[2]) * DEGREES
    bodyYaw = yaw
}

/**
 * `minecraft:movement.hover`: no fall, the box's middle aimed at the
 * target, braking near it, at the flying speed. The brake reads where it
 * last headed even once it has stopped.
 */
private fun Mover.hoverControl() {
    onGround = false
    fall = 0f
    input.fill(0f)
    val centre = floatArrayOf(position[0], position[1] + height * 0.5f, position[2])
    controls.hovering = true
    controls.wanted?.let { controls.lastWanted = it }
    val last = controls.lastWanted ?: centre.also { controls.lastWanted = it }
    val (dx, dy, dz) = Triple(last[0] - centre[0], last[1] - centre[1], last[2] - centre[2])
    val a = averageSize()
    val brake = if (a * a > dx * dx + dz * dz) 0.35f else 0.95f
    for (axis in 0..2) velocity[axis] *= brake
    val wanted = controls.wanted ?: run {
        controls.moveSpeed = 0f
        return
    }
    if (dz * dz + (dx * dx + dy * dy) < 0.01f) {
        controls.wanted = null
        return
    }
    val air = when {
        inWater -> speed()
        inLava -> traits.body.lava
        else -> traits.body.flying
    }
    if (air <= 0f) return
    val s = air * controls.wantedSpeed
    val speed = moveSpeedTo(wanted, s)
    yaw = turnYaw(dx, dz, s)
    val up = if (dy * dy > 0.0001f) min(abs(dy), s).withSign(dy) else 0f
    val forward = if (dx * dx + dz * dz > 0.0001f) speed else 0f
    input[0] = 0f
    input[1] = up
    input[2] = forward
}

/** `minecraft:movement.basic`. */
private fun Mover.basicControl() {
    if (hasGravity()) input[2] = 0f
    controls.walkSpeed = null
    val wanted = controls.wanted ?: run {
        controls.moveSpeed = 0f
        return
    }
    val modifier = controls.wantedSpeed
    val dx = wanted[0] - position[0]
    val dz = wanted[2] - position[2]
    val dy = wanted[1] - position[1]
    val d2 = dx * dx + dy * dy + dz * dz
    if (!hasGravity()) return fly3d(floatArrayOf(dx, dy, dz), d2, modifier)
    if (d2 < 0.1f && dy < 0.25f) {
        controls.wanted = null
        return
    }
    val full = speed() * modifier
    yaw = turnYaw(dx, dz, full)
    val speed = moveSpeedTo(wanted, full)
    input[2] = speed
    // The speed counts in the travel as well as the input.
    controls.walkSpeed = speed
    val step = if (inWater) WATER_STEP else traits.body.step
    if (dy > step && max(width, 1f) > dx * dx + dz * dz) jumping = true
}

/**
 * `minecraft:movement.swim` and `.sway`, as Basalt's swim_control: it
 * turns to where it's going, and swims along its pitch, the input lifting
 * it as steeply as the way up or down asks, looking two blocks ahead.
 */
private fun Mover.swimControl() {
    val wanted = controls.wanted ?: run {
        input.fill(0f)
        controls.moveSpeed = 0f
        return
    }
    controls.wanted = null
    val modifier = controls.wantedSpeed
    val dx = wanted[0] - position[0]
    val dy = wanted[1] - position[1]
    val dz = wanted[2] - position[2]
    val d = sqrt(dx * dx + dy * dy + dz * dz)
    if (d < 0.0005f) return
    if (dx * dx + dz * dz >= 0.05f) {
        yaw = approach(yaw, atan2(dz, dx) * DEGREES - 90f, MAX_TURN)
        bodyYaw = yaw
    }
    val s = speed() * modifier
    controls.moveSpeed = s
    val sine = sin(pitch / DEGREES)
    val lift = max(abs(sine), min(abs(dy * 5f), 1.25f))
    val sign = if (sine < 0f) 1f else if (sine > 0f) -1f else 0f
    input[0] = 0f
    input[1] = sign * lift * s
    input[2] = cos(pitch / DEGREES) * s
    // The lift cancels the sinking of liquid gravity, so a swimmer that floats instead gets none.
    if (inWater && hasGravity() && traits.body.sinks && !noSink) velocity[1] += 0.02f
    val eye = eye()
    lookAt(floatArrayOf(dx / d * 2f + position[0], eye[1] + dy / d, dz / d * 2f + position[2]), 10f, 40f)
}

/**
 * The dolphin's move control, as Basalt's dolphin_control: it turns to
 * where it's going 10 degrees a tick, its head and body with it, looks
 * along the slope there, at most 85 degrees up or down, and swims along
 * its pitch.
 */
private fun Mover.dolphinControl() {
    val wanted = controls.wanted ?: run {
        input.fill(0f)
        controls.moveSpeed = 0f
        return
    }
    controls.wanted = null
    val modifier = controls.wantedSpeed
    val dx = wanted[0] - position[0]
    val dy = wanted[1] - position[1]
    val dz = wanted[2] - position[2]
    if (sqrt(dx * dx + dy * dy + dz * dz) < 0.000_000_25f) return
    yaw = approach(yaw, atan2(dz, dx) * DEGREES - 90f, 10f)
    bodyYaw = yaw
    headYaw = yaw
    val s = speed() * modifier
    controls.moveSpeed = s
    val flat = sqrt(dx * dx + dz * dz)
    val slope = (atan2(dy, flat) * DEGREES).coerceIn(-85f, 85f)
    // The look control turns the pitch to what it is shown, from the breathing point.
    val from = breathingPoint()
    val hx = if (flat > 0f) dx / flat else 0f
    val hz = if (flat > 0f) dz / flat else 0f
    val rise = kotlin.math.tan(slope / DEGREES)
    lookAt(floatArrayOf(from[0] + hx, from[1] + rise, from[2] + hz), 10f, 5f)
    val p = pitch / DEGREES
    input[0] = 0f
    input[1] = -sin(p) * s
    input[2] = cos(p) * s
}

/**
 * `minecraft:movement.amphibious` in water, as Basalt's
 * amphibious_control: it swims along its path at its underwater speed,
 * lifted or sunk towards the next node.
 */
private fun Mover.amphibiousControl() {
    val wanted = controls.wanted
    if (wanted == null || nav.done) {
        controls.moveSpeed = 0f
        input[2] = 0f
        return
    }
    val modifier = controls.wantedSpeed
    val half = height * 0.5f
    val dx = wanted[0] - position[0]
    val dy = wanted[1] - position[1]
    val dz = wanted[2] - position[2]
    val up = dy + if (dy > 0f) half else -half
    val rise = up / sqrt(dz * dz + (dx * dx + up * up))
    yaw = approach(yaw, atan2(dz, dx) * DEGREES - 90f, MAX_TURN)
    bodyYaw = yaw
    val speed = moveSpeedTo(wanted, modifier * traits.body.underwater)
    input[2] = speed
    velocity[1] += speed * rise * 0.1f
}

/** Its breathing point: up its box by a share of its height and forward by one of its width, turned with its body. */
fun Mover.breathingPoint(): FloatArray {
    val ahead = breath[1] * width
    val angle = Math.toRadians(-bodyYaw.toDouble())
    return floatArrayOf(position[0] + ahead * kotlin.math.sin(angle).toFloat(), position[1] + breath[0] * height, position[2] + ahead * kotlin.math.cos(angle).toFloat())
}

/**
 * The look control: the head and pitch turn, from its breathing point, to
 * what was looked at, else both ease back 10 degrees a tick, the head to
 * the body and the pitch to level; the head stays within 75 degrees of the
 * body.
 */
fun Mover.lookControl() {
    val look = controls.look
    controls.look = null
    val glided = controls.lookGlide
    controls.lookGlide = null
    if (look == null && glided != null) {
        pitch = approach(pitch, glided.second, GLIDE_LOOK_PITCH)
        headYaw = approach(headYaw, glided.first, GLIDE_LOOK_YAW)
    } else if (look != null) {
        val from = breathingPoint()
        val (dx, dy, dz) = Triple(look[0] - from[0], look[1] - from[1], look[2] - from[2])
        val flat = sqrt(dx * dx + dz * dz)
        pitch = approach(pitch, -(atan2(dy, flat) * DEGREES), controls.lookPitchSpeed)
        headYaw = approach(headYaw, atan2(dz, dx) * DEGREES - 90f, controls.lookYawSpeed)
    } else {
        pitch = approach(pitch, 0f, HEAD_RETURN)
        headYaw = approach(headYaw, bodyYaw, HEAD_RETURN)
    }
    if (freeHead) return
    val offset = wrap(headYaw - bodyYaw)
    if (offset > MAX_HEAD_TURN) headYaw = bodyYaw + MAX_HEAD_TURN else if (offset < -MAX_HEAD_TURN) headYaw = bodyYaw - MAX_HEAD_TURN
}

/**
 * The body control: a moving body turns towards the way it faces, at most
 * 25 degrees a tick; a still one keeps within 75 degrees of its head, and
 * once the head has held within 15 degrees for 10 ticks that closes to
 * nothing over the next 10.
 */
fun Mover.bodyControl() {
    val c = controls
    val dx = position[0] - c.lastPosition[0]
    val dz = position[2] - c.lastPosition[2]
    position.copyInto(c.lastPosition)
    if (dx * dx + dz * dz > MOVING2) {
        bodyYaw = approach(bodyYaw, yaw, BODY_TURN)
        c.stableHead = headYaw
        c.stableTicks = 0
        return
    }
    if (abs(headYaw - c.stableHead) > 15f) {
        c.stableTicks = 0
        c.stableHead = headYaw
        bodyYaw = headYaw + wrap(bodyYaw - headYaw).coerceIn(-MAX_HEAD_TURN, MAX_HEAD_TURN)
        return
    }
    c.stableTicks++
    if (c.stableTicks > HEAD_STABLE_TICKS) {
        val share = ((c.stableTicks - HEAD_STABLE_TICKS).toFloat() / BODY_CATCH_UP_TICKS).coerceIn(0f, 1f)
        val limit = MAX_HEAD_TURN * (1f - share)
        bodyYaw = headYaw + wrap(bodyYaw - headYaw).coerceIn(-limit, limit)
    }
    // Standing still, the body's turn is the mob's, which its move control turns from.
    if (c.wanted == null) yaw = bodyYaw
}
