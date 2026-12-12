package org.koremc.world

import org.koremc.entity.Rideable
import org.koremc.entity.Rider
import org.koremc.entity.Seat
import org.koremc.entity.Seen
import org.koremc.entity.Vehicle
import org.koremc.entity.exitPosition
import org.koremc.entity.ridePosition
import org.koremc.entity.stopNav
import org.koremc.inventory.Container
import org.koremc.registry.BlockState
import org.koremc.registry.Fuel
import org.koremc.registry.Recipes
import org.koremc.registry.ItemStacks
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Minecarts, after Basalt's entity/minecart.rs and level/mechanics/
 * minecarts.rs, which port BDS 1.26.60's Minecart classes and rail
 * movement systems: the plain cart, which seats one, the chest and hopper
 * carts with their slots, and the TNT cart. Placed on rails and dispensed,
 * moved in BDS's order, pushed by what walks into them, sensed by detector
 * rails and set off by activator rails, filled and emptied by hoppers,
 * opened, ridden, broken and saved with their chunk.
 */

/** Half a cart's 0.98 box, its height, and how far above the bottom of its box its position is. */
internal const val CART_HALF_WIDTH = 0.49f
internal const val CART_HEIGHT = 0.7f
internal const val CART_OFFSET = 0.35f

/** Lifts it clear of what the rail stands on. */
private const val ABOVE_RAIL = 0.00001f

private const val GRAVITY = 0.04f

/** rail_movement's default, in blocks a tick along one axis. */
private const val MAX_SPEED = 0.4f

/** Stops it gaining speed for ever on the rail. */
private const val RAIL_SPEED_CAP = 2.0

/** A rider slows the move of a cart, not its speed. */
private const val RIDDEN_SCALE = 0.75f

/** The slowdowns on rails; a cart with slots slows by [SLOW_FULL] and a little more for each signal below full. */
private const val SLOW_RIDDEN = 0.997f
private const val SLOW_EMPTY = 0.96f
private const val SLOW_FULL = 0.98f
private const val SLOW_PER_SIGNAL = 0.001f

/** What a slope adds a tick. */
private const val SLOPE_PUSH = 0.0078125f

/** A powered rail with no power halves the speed down to a squared [BRAKE_MIN], then stops it. */
private const val BRAKE = 0.5f
private const val BRAKE_MIN = 0.0009f

/** What a powered rail adds, the speed it needs to add it, and the kick it gives a cart at rest against a block. */
private const val BOOST = 0.06f
private const val BOOST_FROM = 0.01f
private const val KICK = 0.02f

/** The speed gained for each block fallen along the rail. */
private const val HILL_GAIN = 0.05f

/** Off rails on the ground. */
private const val GROUND_DRAG = 0.5f

/** A rider walking forward pushes it this much, up to a squared speed. */
private const val PUSH_INPUT = 0.1f
private const val PUSH_INPUT_LIMIT = 0.01f

/** How many degrees of turn in a tick means it now runs backwards, and the squared distance it must move to turn. */
private const val TURN_FLIP = 170f
private const val TURN_MOVED = 0.001f

/** What a cart starts with, how many times damage counts, and the shake's length. */
private const val CART_INTEGRITY = 40
private const val CART_HIT_SCALE = 8f
private const val CART_HURT_TIME = 10

/** A TNT cart's blast and fuse, and the fuse an explosion cuts it to, 10 to 29 ticks; a fall over 3.5 blocks sets it off. */
internal const val TNT_CART_POWER = 3f
internal const val TNT_CART_FUSE = 80
private const val TNT_BLAST_MIN = 10
private const val TNT_BLAST_EXTRA = 20
private const val TNT_FALL = 3.5f

/** rideable's seat, from entities/minecart.json. */
private const val CART_SEAT_Y = -0.2f

/** A hopper cart's hopper runs every this many ticks, and takes items lying this far outside its box. */
private const val HOPPER_EVERY = 4
private const val HOPPER_REACH = 0.25f

/** pushable_by_entity's legacy_minecart push, and a squared min_distance. */
private const val PUSH = 0.05f
private const val PUSH_MIN = 0.0001f

/** How far the box grows for what pushes it; how far along its rail a cart pushes others; how straight two carts must meet; what's left of their speed. */
private const val PUSH_REACH = 0.2f
private const val PUSH_ALONG = 0.2f
private const val PUSH_ALIGNED = 0.8f
private const val PUSH_KEEP = 0.2f

/** How far from the middle of the block a dispenser puts a cart. */
private const val DISPENSE_OUT = 0.125f

/** The pick-up delay of what a broken cart leaves. */
private const val CART_DROP_DELAY = 10

internal const val GOLDEN_RAIL = "minecraft:golden_rail"
internal const val ACTIVATOR_RAIL = "minecraft:activator_rail"
internal const val DETECTOR_RAIL = "minecraft:detector_rail"
private const val PLAIN_RAIL = "minecraft:rail"

/** A powered, activator or detector rail's state for being on. */
internal const val RAIL_DATA = "rail_data_bit"

/** BDS's rail table: for each direction, the two ends of a rail as x, y, z. */
private val RAIL_EXITS = arrayOf(
    intArrayOf(0, 0, -1, 0, 0, 1),
    intArrayOf(-1, 0, 0, 1, 0, 0),
    intArrayOf(-1, -1, 0, 1, 0, 0),
    intArrayOf(-1, 0, 0, 1, -1, 0),
    intArrayOf(0, 0, -1, 0, -1, 1),
    intArrayOf(0, -1, -1, 0, 0, 1),
    intArrayOf(0, 0, 1, 1, 0, 0),
    intArrayOf(0, 0, 1, -1, 0, 0),
    intArrayOf(0, 0, -1, -1, 0, 0),
    intArrayOf(0, 0, -1, 1, 0, 0),
)

/** The rideable component of entities/minecart.json: one seat, its lock 181 degrees as BDS sent its rider. */
internal val CART_RULES = Rideable(
    seatCount = 1, controllingSeat = 0, crouchingSkipInteract = true, riderCanInteract = false, pullIn = true,
    passengerMaxWidth = 0f, familyTypes = emptyList(), seats = listOf(Seat(listOf(0f, CART_SEAT_Y, 0f), 0, 1, lockRotation = 181f, rotateBy = 0f)),
    interactText = "action.interact.ride.minecart", enterEvent = null, exitEvent = null, dismountOnTop = false,
)

/** The kinds of cart: its entity, which is also its item; the block's item a broken one leaves besides a minecart; its slots; its window. */
enum class CartKind(val identifier: String, val block: String?, val slots: Int, val window: Int) {
    PLAIN("minecraft:minecart", null, 0, 0),
    CHEST("minecraft:chest_minecart", "minecraft:chest", 27, 0),
    HOPPER("minecraft:hopper_minecart", "minecraft:hopper", 5, 8),
    TNT("minecraft:tnt_minecart", "minecraft:tnt", 0, 0),
    ;

    companion object {
        fun of(identifier: String) = entries.firstOrNull { it.identifier == identifier }
    }
}

/** What a rail is to a cart. */
internal enum class RailKind { PLAIN, GOLDEN, DETECTOR, ACTIVATOR }

internal val BlockState.railKind: RailKind? get() = when (name) {
    PLAIN_RAIL -> RailKind.PLAIN
    GOLDEN_RAIL -> RailKind.GOLDEN
    DETECTOR_RAIL -> RailKind.DETECTOR
    ACTIVATOR_RAIL -> RailKind.ACTIVATOR
    else -> null
}

/** A rail's direction, held to the table. */
private val BlockState.railDir get() = (properties[RAIL_DIRECTION] as? Int)?.takeIf { it in RAIL_EXITS.indices } ?: 0

/** A powered, activator or detector rail that's on. */
internal val BlockState.railOn get() = properties[RAIL_DATA] == 1.toByte()

/** A cart on the rails, or off them. */
class Minecart internal constructor(val id: Long, val kind: CartKind, at: Vec3) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    /** Its position, [CART_OFFSET] above the bottom of its box. */
    val position = floatArrayOf(at.x, at.y, at.z)
    val velocity = FloatArray(3)
    var yaw = 0f
        internal set
    var pitch = 0f
        internal set
    var onGround = false
        internal set
    private var flipped = false

    /** How far it went in its last tick. */
    internal val moved = FloatArray(3)

    var hurtTime = 0
        internal set
    var hurtSide = 1
        internal set
    var integrity = CART_INTEGRITY
        internal set

    /** A chest or hopper cart's slots. */
    val slots: Container? = if (kind.slots > 0) Container(kind.slots) else null

    /** An activator rail stopped its hopper; the ticks to its next go. */
    internal var hopperOff = false
    internal var hopperWait = 0

    /** A TNT cart's fuse. */
    var lit = false
        internal set
    var fuse = 0
        internal set

    /** How far it has fallen since it was last on something, and how far it fell before it came down this tick. */
    internal var fall = 0f
    internal var landed = 0f

    /** A plain cart's riders. */
    val seats: Vehicle? = if (kind == CartKind.PLAIN) Vehicle(CART_RULES) else null

    /** What its rider presses this tick: forward on their controls, and where they look. */
    internal var steer: FloatArray? = null

    /** Its name, from a name tag. */
    var nameTag: String? = null

    /** The players it let off, and where they land, for their sessions to put them there. */
    internal val thrownOff = HashMap<Long, FloatArray>()

    /** Whether it moved or turned this tick, what it shows of a hit or its fuse changed, and it was lit this tick, for those who see it. */
    var shifted = false
        internal set
    var shaken = false
        internal set
    var primed = false
        internal set

    val at get() = Vec3(position[0], position[1], position[2])

    internal fun low() = floatArrayOf(position[0] - CART_HALF_WIDTH, position[1] - CART_OFFSET, position[2] - CART_HALF_WIDTH)
    internal fun high() = floatArrayOf(position[0] + CART_HALF_WIDTH, position[1] - CART_OFFSET + CART_HEIGHT, position[2] + CART_HALF_WIDTH)

    /** The height of the top of its box, which a rider with nowhere else lands on. */
    internal val top get() = position[1] - CART_OFFSET + CART_HEIGHT

    /** BDS's Minecart::_hurt: the shake, and what a hit takes off. Whether nothing is left. */
    internal fun hurt(damage: Float): Boolean {
        hurtSide = if (hurtSide == 0) 1 else -hurtSide
        hurtTime = CART_HURT_TIME
        integrity = (integrity - damage * CART_HIT_SCALE).toInt()
        shaken = true
        return integrity <= 0
    }

    /** Lights a TNT cart unless it's lit. Whether it now is. */
    internal fun prime(fuse: Int): Boolean {
        if (kind != CartKind.TNT || lit) return false
        lit = true
        this.fuse = fuse
        primed = true
        shaken = true
        return true
    }

    /** Takes its place from a saved one. */
    internal fun restore(velocity: List<Float>, yaw: Float, pitch: Float, fuse: Int, lit: Boolean) {
        velocity.take(3).forEachIndexed { n, v -> this.velocity[n] = v }
        this.yaw = yaw
        this.pitch = pitch
        this.fuse = fuse
        this.lit = lit && kind == CartKind.TNT
    }

    /** Puts it somewhere at rest, as a command's teleport does. */
    internal fun teleport(to: Vec3) {
        position[0] = to.x
        position[1] = to.y
        position[2] = to.z
        velocity.fill(0f)
        moved.fill(0f)
        shifted = true
    }

    /** Everyone's been shown how it moved and shook this tick. */
    fun shown() {
        shifted = false
        shaken = false
        primed = false
    }

    /** BDS's postNormalTick rotation: it faces the way it moves, and flips over rather than turn right round. */
    internal fun turn(from: FloatArray, to: FloatArray) {
        var turned = yaw
        val dx = from[0] - to[0]
        val dz = from[2] - to[2]
        if (dx * dx + dz * dz > TURN_MOVED) {
            turned = Math.toDegrees(atan2(dz.toDouble(), dx.toDouble())).toFloat()
            if (flipped) turned += 180f
        }
        val change = wrapDegrees(turned - yaw)
        if (change < -TURN_FLIP || change >= TURN_FLIP) {
            turned += 180f
            flipped = !flipped
        }
        yaw = wrapDegrees(turned)
    }
}

/** How full a cart's slots are, as a comparator reads a container: null for one with none. */
internal fun Minecart.signal(): Int? {
    val slots = slots ?: return null
    var full = 0f
    for (slot in slots.contents()) slot?.let { full += it.stack.count.toFloat() / it.stack.item.maxStackSize }
    full /= slots.size
    return if (full == 0f) 0 else 1 + (full * 14).toInt()
}

private fun wrapDegrees(v: Float): Float {
    val w = v % 360f
    return when {
        w >= 180f -> w - 360f
        w < -180f -> w + 360f
        else -> w
    }
}

private fun overlaps(low: FloatArray, high: FloatArray, otherLow: FloatArray, otherHigh: FloatArray) = (0..2).all { high[it] > otherLow[it] && low[it] < otherHigh[it] }

private fun Mob.low() = floatArrayOf(position.x - width / 2, position.y, position.z - width / 2)
private fun Mob.high() = floatArrayOf(position.x + width / 2, position.y + height, position.z + width / 2)

private fun floorPos(at: FloatArray) = BlockPos(floor(at[0]).toInt(), floor(at[1]).toInt(), floor(at[2]).toInt())

/** The rail in a block, if there is one. */
internal fun FlatWorld.railAt(pos: BlockPos): BlockState? = stateAt(pos)?.takeIf { it.railKind != null }

/** The block a cart at [position] is on: its own, or the one under it if only that is a rail. */
internal fun FlatWorld.railBlock(position: FloatArray): BlockPos {
    val at = floorPos(position)
    val below = BlockPos(at.x, at.y - 1, at.z)
    return if (railAt(at) == null && railAt(below) != null) below else at
}

/** Block::isSolid, as far as Kore has it: a whole block. */
private fun FlatWorld.solid(pos: BlockPos) = stateAt(pos)?.isFullCube == true

/**
 * One tick of movement in BDS's order: the hurt counters and gravity, then
 * the rail systems around the actor move, then it turns the way it went.
 */
internal fun FlatWorld.stepCart(cart: Minecart, ridden: Boolean) {
    val start = cart.position.copyOf()
    if (cart.hurtTime > 0) {
        cart.hurtTime--
        cart.shaken = true
    }
    cart.velocity[1] -= GRAVITY
    if (railAt(railBlock(cart.position)) != null) {
        // BDS's applyNaturalSlowdown, which also takes away what gravity gave it.
        val signal = cart.signal()
        val scale = when {
            signal != null -> SLOW_FULL + (MAX_POWER - signal) * SLOW_PER_SIGNAL
            ridden -> SLOW_RIDDEN
            else -> SLOW_EMPTY
        }
        cart.velocity[0] *= scale
        cart.velocity[1] = 0f
        cart.velocity[2] *= scale
    }
    val position = travel(cart, start, ridden)
    for (n in 0..2) cart.moved[n] = position[n] - start[n]
    cart.turn(start, position)
    for (n in 0..2) cart.position[n] = position[n]
    cart.fall = if (cart.moved[1] < 0f) cart.fall - cart.moved[1] else 0f
    cart.landed = if (cart.onGround) cart.fall.also { cart.fall = 0f } else 0f
}

/** BDS's MinecartCanSnapOnRailSystem: the rail under the cart, looking as far down as it falls this tick, stopped by anything solid. */
private fun FlatWorld.findRail(cart: Minecart, position: FloatArray): Pair<BlockPos, BlockState>? {
    var at = floorPos(position)
    val depth = if (cart.velocity[1] < 0f) ceil(-cart.velocity[1]).toInt() else 1
    repeat(depth + 1) {
        val state = stateAt(at) ?: return null
        if (state.railKind != null) return at to state
        if (state.isFullCube) return null
        at = BlockPos(at.x, at.y - 1, at.z)
    }
    return null
}

/** The rail systems around one actor move, in BDS's order: on to the rail, the speed along it, the move itself, back on to the rail and what a powered rail does. */
private fun FlatWorld.travel(cart: Minecart, start: FloatArray, ridden: Boolean): FloatArray {
    val v = cart.velocity
    val found = findRail(cart, start)
    if (found == null) {
        v[0] = v[0].coerceIn(-MAX_SPEED, MAX_SPEED)
        v[2] = v[2].coerceIn(-MAX_SPEED, MAX_SPEED)
        if (cart.onGround) {
            v[0] *= GROUND_DRAG
            v[2] *= GROUND_DRAG
        }
        return moveCart(cart, start, v.copyOf())
    }
    val (rail, state) = found
    // A cart on a rail has fallen no way.
    cart.fall = 0f
    val dir = state.railDir
    val onLine = railLine(rail, dir, start)
    val powered = state.railKind == RailKind.GOLDEN && state.railOn
    var brake = state.railKind == RailKind.GOLDEN && !powered
    // BDS's calculateMoveVelocity: slopes, the speed turned along the rail, a rider's push, the brake of a powered rail with no power.
    when (dir) {
        2 -> v[0] -= SLOPE_PUSH
        3 -> v[0] += SLOPE_PUSH
        4 -> v[2] += SLOPE_PUSH
        5 -> v[2] -= SLOPE_PUSH
    }
    val ex = RAIL_EXITS[dir]
    var dx = (ex[3] - ex[0]).toDouble()
    var dz = (ex[5] - ex[2]).toDouble()
    val vx = v[0].toDouble()
    val vz = v[2].toDouble()
    if (vx * dx + vz * dz < 0.0) {
        dx = -dx
        dz = -dz
    }
    val speed = minOf(sqrt(vx * vx + vz * vz), RAIL_SPEED_CAP)
    val length = sqrt(dx * dx + dz * dz)
    v[0] = (dx * speed / length).toFloat()
    v[2] = (dz * speed / length).toFloat()
    if (riderPush(cart)) brake = false
    if (brake) {
        if (v[0] * v[0] + v[2] * v[2] >= BRAKE_MIN) {
            v[0] *= BRAKE
            v[2] *= BRAKE
        } else {
            v[0] = 0f
            v[2] = 0f
        }
        v[1] = 0f
    }
    val scale = if (ridden) RIDDEN_SCALE else 1f
    val step = floatArrayOf((v[0] * scale).coerceIn(-MAX_SPEED, MAX_SPEED), 0f, (v[2] * scale).coerceIn(-MAX_SPEED, MAX_SPEED))
    val moved = moveCart(cart, onLine, step)
    val after = afterRail(cart, rail, start, dir, moved)
    if (powered && !brake) boost(cart, rail, dir)
    return after
}

/** A rider walking forward starts a cart that is almost still, the way they look. Whether it pushed. */
private fun riderPush(cart: Minecart): Boolean {
    val steer = cart.steer?.takeIf { it[0] > 0f } ?: return false
    val v = cart.velocity
    if (v[0] * v[0] + v[2] * v[2] >= PUSH_INPUT_LIMIT) return false
    val yaw = Math.toRadians(steer[1].toDouble())
    v[0] -= sin(yaw).toFloat() * PUSH_INPUT
    v[2] += cos(yaw).toFloat() * PUSH_INPUT
    return true
}

/** The actor move: stopped by the blocks' collision boxes, y first. */
private fun FlatWorld.moveCart(cart: Minecart, from: FloatArray, step: FloatArray): FloatArray {
    val position = from.copyOf()
    var box = Box(
        doubleArrayOf((from[0] - CART_HALF_WIDTH).toDouble(), (from[1] - CART_OFFSET).toDouble(), (from[2] - CART_HALF_WIDTH).toDouble()),
        doubleArrayOf((from[0] + CART_HALF_WIDTH).toDouble(), (from[1] - CART_OFFSET + CART_HEIGHT).toDouble(), (from[2] + CART_HALF_WIDTH).toDouble()),
    )
    var hitY = false
    for (axis in listOf(Axis.Y, Axis.X, Axis.Z)) {
        val a = axis.ordinal
        val by = clip(box, axis, step[a].toDouble()).toFloat()
        if (by != step[a]) {
            cart.velocity[a] = 0f
            if (axis == Axis.Y) hitY = true
        }
        box = box.shifted(axis, by.toDouble())
        position[a] += by
    }
    cart.onGround = hitY && step[1] < 0f
    return position
}

/** BDS's position before a rail move: on the line of the rail, above it. */
private fun railLine(rail: BlockPos, dir: Int, position: FloatArray): FloatArray {
    val ex = RAIL_EXITS[dir]
    var y = rail.y.toFloat()
    if (dir in 2..5) y += 1f
    val cx = rail.x + 0.5f
    val cz = rail.z + 0.5f
    val ax = ex[0] * 0.5f + cx
    val az = ex[2] * 0.5f + cz
    val dx = ex[3] * 0.5f + cx - ax
    val dz = ex[5] * 0.5f + cz - az
    val t = railAlong(dx, dz, position, rail, ax, az)
    return floatArrayOf(dx * t + ax, y + CART_OFFSET + ABOVE_RAIL, dz * t + az)
}

/** How far along a rail's line a position is. */
private fun railAlong(dx: Float, dz: Float, position: FloatArray, rail: BlockPos, ax: Float, az: Float): Float {
    if (dx == 0f) return position[2] - rail.z
    if (dz == 0f) return position[0] - rail.x
    val v = (position[0] - ax) * dx + (position[2] - az) * dz
    return v + v
}

/** BDS's getPos: the height of the rail at a position, if there is one there or one lower. */
private fun FlatWorld.railHeight(position: FloatArray): Float? {
    val at = railBlock(position)
    val state = railAt(at) ?: return null
    val ex = RAIL_EXITS[state.railDir]
    val centre = floatArrayOf(at.x + 0.5f, at.y + 0.5f, at.z + 0.5f)
    val start = FloatArray(3) { ex[it] * 0.5f + centre[it] }
    val d = FloatArray(3) { ex[it + 3] * 0.5f + centre[it] - start[it] }
    val rise = d[1] + d[1]
    val t = railAlong(d[0], d[2], position, at, start[0], start[2])
    val y = t * rise + start[1]
    return when {
        rise < 0f -> y + 1f
        rise > 0f -> y + 0.5f
        else -> y
    }
}

/** BDS's position after a rail move: up or down a slope at its end, the speed the change in height gives, and the speed turned on to the next block's line. */
private fun FlatWorld.afterRail(cart: Minecart, rail: BlockPos, before: FloatArray, dir: Int, moved: FloatArray): FloatArray {
    val position = moved.copyOf()
    val ex = RAIL_EXITS[dir]
    val fx = floor(position[0]).toInt()
    val fz = floor(position[2]).toInt()
    if ((dir == 2 || dir == 5) && fx - rail.x == ex[0] && fz - rail.z == ex[2]) {
        position[1] += ex[1]
    } else if ((dir == 3 || dir == 4) && fx - rail.x == ex[3] && fz - rail.z == ex[5]) {
        position[1] += ex[4]
    }
    val was = railHeight(before)
    val now = railHeight(position)
    val v = cart.velocity
    if (was != null && now != null) {
        val h = sqrt(v[0] * v[0] + v[2] * v[2])
        if (h > 0f) {
            val scale = ((was - now) * HILL_GAIN + h) / h
            v[0] *= scale
            v[2] *= scale
        }
        position[1] = now
    }
    val nx = floor(position[0]).toInt()
    if (nx != rail.x || fz != rail.z) {
        val h = sqrt(v[0] * v[0] + v[2] * v[2])
        v[0] = (nx - rail.x) * h
        v[2] = (fz - rail.z) * h
    }
    return position
}

/** BDS's calculateGoldenRailSpeedIncrease: more speed if moving, and if not, a push away from a solid block behind it. */
private fun FlatWorld.boost(cart: Minecart, rail: BlockPos, dir: Int) {
    val v = cart.velocity
    val h = sqrt(v[0] * v[0] + v[2] * v[2])
    if (h > BOOST_FROM) {
        v[0] += v[0] / h * BOOST
        v[2] += v[2] / h * BOOST
        return
    }
    val (axis, back, ahead) = when (dir) {
        1 -> Triple(0, BlockPos(rail.x - 1, rail.y, rail.z), BlockPos(rail.x + 1, rail.y, rail.z))
        0 -> Triple(2, BlockPos(rail.x, rail.y, rail.z - 1), BlockPos(rail.x, rail.y, rail.z + 1))
        else -> return
    }
    if (kicksOff(back)) v[axis] = KICK else if (kicksOff(ahead)) v[axis] = -KICK
}

/** Block::isSolidBlockingBlockAndNotSignalSource: a whole block that gives no power. */
private fun FlatWorld.kicksOff(pos: BlockPos): Boolean {
    val state = stateAt(pos) ?: return false
    return state.isFullCube && state.name != "minecraft:redstone_block" && state.name != OBSERVER && state.name != "minecraft:target"
}

/** What happened to the carts in a tick that those around see and hear: a mob getting in, a TNT cart lit, one going off. */
class CartNews(val cart: Minecart, val sound: String? = null, val blast: Blast? = null)

/**
 * Every cart's tick, in BDS's order: its riders settled, its movement,
 * what touches it, the rails it is on, then what kind of cart it is.
 * [players] are those in the game. What those around see and hear of it.
 */
internal fun FlatWorld.tickCarts(players: List<Seen>, recipes: Recipes, fuel: Fuel, changed: MutableList<BlockPos> = mutableListOf()): List<CartNews> {
    val news = mutableListOf<CartNews>()
    for (cart in carts.sortedBy { it.id }) {
        if (cartWith(cart.id) == null) continue
        cart.seats?.let { seats -> for (rider in seats.riders.filter { !it.player }) if (mobWith(rider.id)?.takeIf { !it.dead && it.vehicleId == cart.id } == null) seats.remove(rider.id) }
        val before = cart.position.copyOf()
        val yaw = cart.yaw
        val first = cart.seats?.controller
        if (first?.player != true) cart.steer = null
        stepCart(cart, ridden = first != null)
        pushCart(cart, players)
        pullIntoCart(cart, news)
        val rail = railBlock(cart.position)
        detectRail(cart)?.let(changed::add)
        activatorRail(cart, rail, news)
        when (cart.kind) {
            CartKind.HOPPER -> tickHopperCart(cart, recipes, fuel)
            CartKind.TNT -> if (!tickTntCart(cart, news)) continue
            else -> {}
        }
        seatCartMobs(cart)
        if (!before.contentEquals(cart.position) || yaw != cart.yaw) cart.shifted = true
    }
    return news
}

/**
 * What touches the cart: players and mobs walking into it push it (BDS's
 * Mob::pushActors from their side), and it pushes other carts it runs
 * into along its rail.
 */
private fun FlatWorld.pushCart(cart: Minecart, players: List<Seen>) {
    val low = cart.low()
    val high = cart.high()
    val wideLow = floatArrayOf(low[0] - PUSH_REACH, low[1], low[2] - PUSH_REACH)
    val wideHigh = floatArrayOf(high[0] + PUSH_REACH, high[1], high[2] + PUSH_REACH)
    val riding = { id: Long -> cart.seats?.has(id) == true }
    val pushers = mutableListOf<Pair<Long, FloatArray>>()
    for (player in players) {
        if (riding(player.id) || player.spectator || player.riding) continue
        val half = player.width / 2
        val (x, y, z) = Triple(player.feet[0], player.feet[1], player.feet[2])
        if (overlaps(wideLow, wideHigh, floatArrayOf(x - half, y, z - half), floatArrayOf(x + half, y + player.height, z + half))) {
            pushers += player.id to floatArrayOf(x, cart.position[1], z)
        }
    }
    // The cart's push is the same whoever pushes.
    for (mob in mobs) {
        if (mob.dead || riding(mob.id) || mob.vehicleId != null) continue
        if (overlaps(wideLow, wideHigh, mob.low(), mob.high())) pushers += mob.id to floatArrayOf(mob.position.x, cart.position[1], mob.position.z)
    }
    // By ID, as the pushes add up in the order they come.
    for ((_, at) in pushers.sortedBy { it.first }) {
        val push = pushBetween(cart.position, at) ?: continue
        for (n in 0..2) cart.velocity[n] -= push[n]
    }
    val along = pushAlong(cart.position)
    val reachLow = FloatArray(3) { low[it] - along[it] }
    val reachHigh = FloatArray(3) { high[it] + along[it] }
    for (other in carts) {
        if (other !== cart && overlaps(reachLow, reachHigh, other.low(), other.high())) pushedBy(other, cart)
    }
}

/** How far along its rail a cart pushes others: nothing on a curve or off rails. */
private fun FlatWorld.pushAlong(position: FloatArray): FloatArray {
    val state = railAt(railBlock(position)) ?: return FloatArray(3)
    return when (state.railDir) {
        1, 2, 3 -> floatArrayOf(PUSH_ALONG, 0f, 0f)
        0, 4, 5 -> floatArrayOf(0f, 0f, PUSH_ALONG)
        else -> FloatArray(3)
    }
}

/** The legacy_minecart push between two positions: BDS's direction, scaled down within a block. */
private fun pushBetween(from: FloatArray, to: FloatArray): FloatArray? {
    val dx = to[0] - from[0]
    val dz = to[2] - from[2]
    val d2 = dx * dx + dz * dz
    if (d2 < PUSH_MIN) return null
    val length = sqrt(d2)
    val scale = minOf(1f / length, 1f) / length * PUSH
    return floatArrayOf(dx * scale, 0f, dz * scale)
}

/** PushableComponent's minecart rule between carts: only when they meet along the way this one faces, and then they mostly share their speed. */
private fun pushedBy(cart: Minecart, other: Minecart) {
    val push = pushBetween(cart.position, other.position) ?: return
    val yaw = Math.toRadians(cart.yaw.toDouble())
    val length = sqrt(push[0] * push[0] + push[2] * push[2])
    val dx = push[0] / length
    val dz = push[2] / length
    if (kotlin.math.abs(dx * cos(yaw).toFloat() + dz * sin(yaw).toFloat()) < PUSH_ALIGNED) return
    for (c in listOf(cart, other)) {
        c.velocity[0] *= PUSH_KEEP
        c.velocity[2] *= PUSH_KEEP
    }
    val ax = (cart.velocity[0] + other.velocity[0]) / 2
    val az = (cart.velocity[2] + other.velocity[2]) / 2
    cart.velocity[0] += ax - push[0]
    cart.velocity[2] += az - push[2]
    other.velocity[0] += ax + push[0]
    other.velocity[2] += az + push[2]
}

/**
 * rideable's pull_in_entities: a plain cart takes on board each mob it
 * touches, unless the mob last left it, isn't riding or on a lead; a mob
 * forgets the vehicle it left once it no longer touches it.
 */
private fun FlatWorld.pullIntoCart(cart: Minecart, news: MutableList<CartNews>) {
    val seats = cart.seats ?: return
    val low = cart.low().also { it[0] -= PUSH_REACH; it[2] -= PUSH_REACH }
    val high = cart.high().also { it[0] += PUSH_REACH; it[2] += PUSH_REACH }
    for (mob in mobs) if (mob.leftVehicle == cart.id && !overlaps(low, high, mob.low(), mob.high())) mob.leftVehicle = null
    if (seats.full) return
    val found = mobs.filter { !it.dead && it.vehicleId == null && it.leftVehicle != cart.id && it.leashHolder == null && overlaps(low, high, it.low(), it.high()) }
    for (mob in found.sortedBy { it.id }) {
        if (seats.full) break
        if (rideCart(cart, mob)) news += CartNews(cart, sound = "mount")
    }
}

/** Seats [mob] in [cart]. Whether it got on. */
internal fun FlatWorld.rideCart(cart: Minecart, mob: Mob): Boolean {
    val seats = cart.seats ?: return false
    if (mob.vehicleId != null || mob.dead) return false
    if (!seats.add(Rider(mob.id, mob.riderBody(), player = false))) return false
    mob.vehicleId = cart.id
    mob.mover.stopNav()
    seatCartMobs(cart)
    return true
}

/** Puts the mobs riding [cart] in their seats. */
internal fun FlatWorld.seatCartMobs(cart: Minecart) {
    val seats = cart.seats ?: return
    for (rider in seats.riders.filter { !it.player }) {
        val mob = mobWith(rider.id)?.takeIf { !it.dead && it.vehicleId == cart.id } ?: continue
        mob.sitAt(ridePosition(cart.position, cart.yaw, seats.seatOffset(rider.id)), cart.onGround)
    }
}

/**
 * Takes the rider [id] off [cart] and lands it where the game's
 * ExitVehicleSystem does, or, the cart broken under it, [broken], where
 * the cart was. Where it lands, or null if it wasn't on.
 */
internal fun FlatWorld.leaveCart(cart: Minecart, id: Long, broken: Boolean = false): FloatArray? {
    val seats = cart.seats ?: return null
    if (!seats.has(id)) return null
    val seat = ridePosition(cart.position, cart.yaw, seats.seatOffset(id))
    val rider = seats.remove(id) ?: return null
    val exit = mobTerrain.exitPosition(rider.body, cart.position, cart.moved, seat, cart.top)
    // One broken under its rider drops them where it was.
    val at = if (broken) floatArrayOf(cart.position[0], exit[1], cart.position[2]) else exit
    mobWith(id)?.let { mob ->
        mob.vehicleId = null
        mob.leftVehicle = cart.id
        mob.teleport(at)
    }
    if (rider.player) cart.thrownOff[id] = at
    return at
}

/** Takes everyone off, last rider first as BDS's ejectAllPassengers does. */
internal fun FlatWorld.emptyCart(cart: Minecart, broken: Boolean) {
    val seats = cart.seats ?: return
    for (rider in seats.riders.reversed()) leaveCart(cart, rider.id, broken)
}

/**
 * BDS's RailActivatorSystem: every tick on an activator rail. Power
 * throws out a rider, stops a hopper and lights TNT; a rail with no power
 * starts a hopper again.
 */
private fun FlatWorld.activatorRail(cart: Minecart, at: BlockPos, news: MutableList<CartNews>) {
    val state = railAt(at)?.takeIf { it.railKind == RailKind.ACTIVATOR } ?: return
    val on = state.railOn
    when (cart.kind) {
        CartKind.PLAIN -> if (on) emptyCart(cart, broken = false)
        CartKind.HOPPER -> cart.hopperOff = on
        CartKind.TNT -> if (on) primeCart(cart, TNT_CART_FUSE, news)
        else -> {}
    }
}

/** Lights a TNT cart, unless it's lit or `tntexplodes` says no, with the fuse's hiss. */
internal fun FlatWorld.primeCart(cart: Minecart, fuse: Int, news: MutableList<CartNews>) {
    if (!rules.tntExplodes || !cart.prime(fuse)) return
    news += CartNews(cart, sound = "fuse")
}

/**
 * A TNT cart's tick: a long fall lights it at once, and a lit one burns
 * its fuse and goes off at the end. False once it has.
 */
private fun FlatWorld.tickTntCart(cart: Minecart, news: MutableList<CartNews>): Boolean {
    if (cart.landed > TNT_FALL) primeCart(cart, 0, news)
    if (!cart.lit) return true
    if (cart.fuse > 0) {
        cart.fuse--
        cart.shaken = true
        return true
    }
    removeCart(cart.id)
    if (rules.tntExplodes) news += CartNews(cart, blast = Blast(cart.at, TNT_CART_POWER, fire = false, breaks = true, tnt = true))
    return false
}

/**
 * A hopper cart's hopper, every four ticks unless an activator rail
 * stopped it: it takes one item from the container above where its
 * middle is, or, with none, an item lying at the cart.
 */
private fun FlatWorld.tickHopperCart(cart: Minecart, recipes: Recipes, fuel: Fuel) {
    if (cart.hopperOff) return
    if (cart.hopperWait > 0) {
        cart.hopperWait--
        return
    }
    cart.hopperWait = HOPPER_EVERY - 1
    val slots = cart.slots ?: return
    val own = HopperReach(slots, (0 until slots.size).toList())
    val low = cart.low()
    val high = cart.high()
    val centre = BlockPos(floor(cart.position[0]).toInt(), floor((low[1] + high[1]) / 2).toInt(), floor(cart.position[2]).toInt())
    val above = BlockPos(centre.x, centre.y + 1, centre.z)
    val source = hopperReach(above, Face.DOWN, recipes, fuel)
    if (source != null && source.slots !== slots) {
        for (slot in source.outOf) {
            val there = source.slots[slot] ?: continue
            if (!source.canTake(slot, there.stack) || own.put(there.stack, 1, ::newStackId) == 0) continue
            source.slots[slot] = there.less(1)
            return
        }
        return
    }
    val reachLow = floatArrayOf(low[0] - HOPPER_REACH, low[1], low[2] - HOPPER_REACH)
    val reachHigh = floatArrayOf(high[0] + HOPPER_REACH, high[1], high[2] + HOPPER_REACH)
    val half = ITEM_SIZE / 2
    for (item in items.sortedBy { it.id }) {
        val p = item.position
        if (!overlaps(reachLow, reachHigh, floatArrayOf(p.x - half, p.y - half, p.z - half), floatArrayOf(p.x + half, p.y + half, p.z + half))) continue
        val taken = own.put(item.stack, item.stack.count, ::newStackId)
        if (taken == 0) return
        if (taken == item.stack.count) removeItem(item.id) else item.stack = item.stack.copy(count = item.stack.count - taken)
        return
    }
}

/** The carts whose boxes overlap a block's space. */
internal fun FlatWorld.cartsInBlock(pos: BlockPos): List<Minecart> {
    val low = floatArrayOf(pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat())
    val high = floatArrayOf(pos.x + 1f, pos.y + 1f, pos.z + 1f)
    return carts.filter { overlaps(low, high, it.low(), it.high()) }.sortedBy { it.id }
}

/** The first cart with slots in a block's space, as hoppers see containers there. */
internal fun FlatWorld.cartWithSlotsAt(pos: BlockPos): Minecart? = cartsInBlock(pos).firstOrNull { it.slots != null }

/** How far into a detector rail's block a cart must be to press it. */
private const val DETECTOR_INSET = 0.2f

/** How long a pressed detector rail waits to look again whether a cart is still on it. */
private const val DETECTOR_DELAY = 20

/** The carts in a detector rail's box, by what a comparator reads of each: -1 for one with no slots. */
internal fun FlatWorld.detectorCarts(pos: BlockPos): List<Int> {
    val low = floatArrayOf(pos.x + DETECTOR_INSET, pos.y.toFloat(), pos.z + DETECTOR_INSET)
    val high = floatArrayOf(pos.x + 1 - DETECTOR_INSET, pos.y + 1 - DETECTOR_INSET, pos.z + 1 - DETECTOR_INSET)
    return carts.filter { overlaps(low, high, it.low(), it.high()) }.sortedBy { it.id }.map { it.signal() ?: -1 }
}

/** What a comparator reads from a detector rail: the first cart in it that holds items, or nothing. */
internal fun FlatWorld.detectorSignal(pos: BlockPos): Int = detectorCarts(pos).firstOrNull { it >= 0 } ?: 0

/** A detector rail that's up looks for carts when one is inside it. Where it went down, if it did. */
private fun FlatWorld.detectRail(cart: Minecart): BlockPos? {
    val pos = floorPos(cart.position)
    val state = stateAt(pos)?.takeIf { it.railKind == RailKind.DETECTOR && !it.railOn } ?: return null
    return pos.takeIf { checkDetector(pos, state) }
}

/**
 * BDS's _checkPressed and _handlePressed: a cart in the rail's box presses
 * it and keeps it looking again while one is there; with none it comes up.
 * Whether it changed.
 */
internal fun FlatWorld.checkDetector(pos: BlockPos, state: BlockState): Boolean {
    if (state.railKind != RailKind.DETECTOR) return false
    val pressed = detectorCarts(pos).isNotEmpty()
    if (pressed) schedule(pos, DETECTOR_DELAY, BlockUpdate.DETECTOR)
    if (pressed == state.railOn) return false
    if (!features.redstone) return false
    blocks.find(state.name, state.properties + (RAIL_DATA to bit(pressed)))?.let { set(pos, it) } ?: return false
    return true
}

/**
 * BDS's MinecartItem::_useOn: on a rail with no cart in the way, in the
 * middle of its block. The cart, or null if it couldn't go there.
 */
internal fun FlatWorld.placeCart(kind: CartKind, clicked: BlockPos): Minecart? {
    if (railAt(clicked) == null || cartsInBlock(clicked).isNotEmpty()) return null
    return spawnCart(kind, Vec3(clicked.x + 0.5f, clicked.y + 0.5f, clicked.z + 0.5f))
}

/**
 * BDS's MinecartItem::dispense: a rail in front, or a rail under an empty
 * block in front. Null throws the item out as any other.
 */
internal fun FlatWorld.dispenseCart(item: String, front: BlockPos, face: Face): Minecart? {
    val kind = CartKind.of(item) ?: return null
    var y = front.y.toFloat()
    if (railAt(front) == null) {
        val below = BlockPos(front.x, front.y - 1, front.z)
        if (stateAt(front)?.name != "minecraft:air" || railAt(below) == null) return null
        y -= 1f
    }
    return spawnCart(kind, Vec3(front.x + 0.5f + face.dx * DISPENSE_OUT, y + 0.5f, front.z + 0.5f + face.dz * DISPENSE_OUT))
}

/**
 * [cart] breaking, as BDS's destroy does: its riders get off where it was,
 * what's inside spills, then with [drops] the cart leaves a minecart and
 * its block's item, while `doEntityDrops` is on. The riders who were
 * players, and where they land.
 */
internal fun FlatWorld.breakCart(cart: Minecart, drops: Boolean, items: ItemStacks): Map<Long, FloatArray> {
    val off = HashMap<Long, FloatArray>()
    cart.seats?.riders?.reversed()?.forEach { rider -> leaveCart(cart, rider.id, broken = true)?.let { if (rider.player) off[rider.id] = it } }
    cart.thrownOff.clear()
    val at = cart.at
    cart.slots?.empty()?.filterNotNull()?.forEach { spawnItem(it, at, Vec3(0f, 0f, 0f), CART_DROP_DELAY) }
    if (drops && rules.doEntityDrops) {
        cart.kind.block?.let(items::of)?.let { spawnItem(it, if (cart.kind == CartKind.TNT) Vec3(at.x, at.y + 1f, at.z) else at, Vec3(0f, 0f, 0f), CART_DROP_DELAY) }
        items.of(CartKind.PLAIN.identifier)?.let { spawnItem(it, at, Vec3(0f, 0f, 0f), CART_DROP_DELAY) }
    }
    removeCart(cart.id)
    return off
}

/**
 * [cart] killed, as by `/kill`: as BDS's, what's inside spills and the
 * cart leaves its own item whole, a chest minecart as one, while
 * `doEntityDrops` is on. A TNT cart doesn't go off.
 */
internal fun FlatWorld.killCart(cart: Minecart, items: ItemStacks): Map<Long, FloatArray> {
    val at = cart.at
    val off = breakCart(cart, drops = false, items)
    if (rules.doEntityDrops) items.of(cart.kind.identifier)?.let { spawnItem(it, at, Vec3(0f, 0f, 0f), CART_DROP_DELAY) }
    return off
}

/** What an explosion does to a cart near it: a push, and a TNT cart lights with a short fuse while any other is hurt, and may break. */
internal fun FlatWorld.blastCart(cart: Minecart, damage: Float, push: Vec3, items: ItemStacks, random: Random, news: MutableList<CartNews>): Map<Long, FloatArray> {
    cart.velocity[0] += push.x
    cart.velocity[1] += push.y
    cart.velocity[2] += push.z
    if (cart.kind == CartKind.TNT) {
        val fuse = TNT_BLAST_MIN + (random.nextFloat() * TNT_BLAST_EXTRA).toInt()
        if (cart.lit) cart.fuse = fuse
        primeCart(cart, fuse, news)
        return emptyMap()
    }
    if (damage <= 0f || !cart.hurt(damage)) return emptyMap()
    return breakCart(cart, drops = true, items)
}
