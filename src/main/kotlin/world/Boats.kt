package org.koremc.world

import org.koremc.entity.Fluid
import org.koremc.entity.Rideable
import org.koremc.entity.Rider
import org.koremc.entity.Seat
import org.koremc.entity.Seen
import org.koremc.entity.Vehicle
import org.koremc.entity.exitPosition
import org.koremc.entity.ridePosition
import org.koremc.entity.stopNav
import org.koremc.inventory.Container
import org.koremc.registry.ItemStacks
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Boats and chest boats, after Basalt's entity/boat.rs and
 * level/mechanics/boats.rs, which port BDS 1.26.60's Boat classes: placed
 * on top of a block, floated on the water, ridden by a driver and a
 * passenger, steered by the driver's own client, opened as a chest, broken
 * and saved with their chunk.
 *
 * A boat someone steers is predicted by that player's client, as BDS's
 * are: Kore takes its place from the driver. One no one steers moves by
 * itself, as the game floats it.
 */

/** A boat's box: half its width, its height, and how far above its bottom its position is (Boat::reloadHardcoded's height offset). */
internal const val BOAT_HALF_WIDTH = 0.7f
internal const val BOAT_HEIGHT = 0.455f
internal const val BOAT_OFFSET = 0.375f

/** What a boat starts with and comes back to, a point a tick; how much a point of damage takes off it; and how long a hit shakes it. */
private const val INTEGRITY = 40
private const val HIT_SCALE = 10f
private const val HURT_TIME = 10

/** What BoatItem adds to the player's yaw for the boat's. */
private const val BOAT_TURN = 90f

/** The seats of entities/boat.json: one rider in the middle, two side by side; a raft's sit higher. Chest boats have only the front seat. */
private const val SEAT_Y = -0.2f
private const val RAFT_SEAT_Y = 0.1f
private const val SEAT_FRONT = 0.2f
private const val SEAT_BACK = -0.6f
private const val SEAT_LOCK = 90f
private const val SEAT_TURN = -90f
private const val MAX_WIDTH = 1.375f

/** The raft's wood, whose seats sit higher. */
internal const val RAFT_WOOD = 7

/** A chest boat's slots: entities/chest_boat.json's inventory, 27 of them. */
const val CHEST_BOAT_SLOTS = 27

/** The boat woods by their number, as BDS registers its boat items and counts the boat's Variant. */
private val WOODS = listOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "bamboo", "cherry", "pale_oak")

private const val BOAT = "minecraft:boat"
private const val CHEST_BOAT = "minecraft:chest_boat"

/** The item of a boat of [wood], with a chest or not. */
fun boatItemName(wood: Int, chest: Boolean): String {
    val of = if (wood in WOODS.indices) wood else 0
    if (of == RAFT_WOOD) return if (chest) "minecraft:bamboo_chest_raft" else "minecraft:bamboo_raft"
    return "minecraft:${WOODS[of]}_${if (chest) "chest_boat" else "boat"}"
}

/** Which boat the item [name] places: its wood, and whether it has a chest. */
fun boatOfItem(name: String): Pair<Int, Boolean>? = WOODS.indices.firstNotNullOfOrNull { wood ->
    when (name) {
        boatItemName(wood, false) -> wood to false
        boatItemName(wood, true) -> wood to true
        else -> null
    }
}

/** The entity a boat with a chest or not is. */
fun boatIdentifier(chest: Boolean) = if (chest) CHEST_BOAT else BOAT

private fun seat(x: Float, y: Float, min: Int, max: Int) = Seat(listOf(x, y, 0f), min, max, lockRotation = SEAT_LOCK, rotateBy = SEAT_TURN)

private fun rules(seats: List<Seat>) = Rideable(
    seatCount = seats.maxOf { it.maxRiders }, controllingSeat = 0, crouchingSkipInteract = true, riderCanInteract = false, pullIn = true,
    passengerMaxWidth = MAX_WIDTH, familyTypes = emptyList(), seats = seats, interactText = "action.interact.ride.boat",
    enterEvent = null, exitEvent = null, dismountOnTop = false,
)

private fun plainRules(y: Float) = rules(listOf(seat(0f, y, 0, 1), seat(SEAT_FRONT, y, 2, 2), seat(SEAT_BACK, y, 2, 2)))
private fun chestRules(y: Float) = rules(listOf(seat(SEAT_FRONT, y, 0, 1)))

private val BOAT_RULES = plainRules(SEAT_Y)
private val RAFT_RULES = plainRules(RAFT_SEAT_Y)
private val CHEST_BOAT_RULES = chestRules(SEAT_Y)
private val CHEST_RAFT_RULES = chestRules(RAFT_SEAT_Y)

/** The rideable of a boat of [wood], with a chest or not. */
internal fun boatRules(wood: Int, chest: Boolean) = when {
    wood == RAFT_WOOD && chest -> CHEST_RAFT_RULES
    wood == RAFT_WOOD -> RAFT_RULES
    chest -> CHEST_BOAT_RULES
    else -> BOAT_RULES
}

/**
 * `BuoyancyData` as BDS 1.26.60 hands it to clients: the client floats a
 * boat it steers, and shows one it does not, by these; without them a
 * boat sinks. JsonCpp's FastWriter writes the keys in order, with no
 * spaces and a closing newline.
 */
const val BOAT_BUOYANCY = "{\"apply_gravity\":true,\"base_buoyancy\":1.0,\"big_wave_probability\":0.029999999329447746," +
    "\"big_wave_speed\":10.0,\"can_auto_step_from_liquid\":false,\"drag_down_on_buoyancy_removed\":0.0," +
    "\"liquid_blocks\":[\"minecraft:water\",\"minecraft:flowing_water\"],\"movement_type\":\"waves\"}\n"

/** A boat or chest boat: its wood, 0 oak to 9 pale oak, 7 the raft, as BDS saves its Variant. */
class Boat internal constructor(val id: Long, val wood: Int, val chest: Boolean, at: Vec3, var yaw: Float) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    /** Its position, [BOAT_OFFSET] above the bottom of its box. */
    val position = floatArrayOf(at.x, at.y, at.z)
    val velocity = FloatArray(3)
    var onGround = false
        internal set

    /** The buoyancy wave timer. */
    internal var timer = 0.0

    /** How far it went in its last tick, for where a rider getting off lands. */
    internal val moved = FloatArray(3)

    /** Where a new boat was asked to stand: its first tick it stays where it's put. */
    internal var spawnedAt: FloatArray? = floatArrayOf(at.x, at.y - BOAT_OFFSET, at.z)

    var hurtTime = 0
        internal set
    var hurtSide = 1
        internal set
    var integrity = INTEGRITY
        internal set

    /** Its name, from a name tag. */
    var nameTag: String? = null

    /** A chest boat's slots; a plain boat has none. */
    val slots: Container? = if (chest) Container(CHEST_BOAT_SLOTS) else null

    /** Who rides it. */
    val seats = Vehicle(boatRules(wood, chest))

    /** Players who just got off, who don't push it until they've stepped clear. */
    internal val left = HashSet<Long>()

    /** Whether it moved or turned this tick, and whether what it shows of a hit changed, for those who see it. */
    var shifted = false
        internal set
    var shaken = false
        internal set

    val at get() = Vec3(position[0], position[1], position[2])

    /** The item it is. */
    val itemName get() = boatItemName(wood, chest)

    val identifier get() = boatIdentifier(chest)

    internal fun low() = floatArrayOf(position[0] - BOAT_HALF_WIDTH, position[1] - BOAT_OFFSET, position[2] - BOAT_HALF_WIDTH)
    internal fun high() = floatArrayOf(position[0] + BOAT_HALF_WIDTH, position[1] - BOAT_OFFSET + BOAT_HEIGHT, position[2] + BOAT_HALF_WIDTH)

    /** The height of the top of its box, which a rider with nowhere else lands on. */
    internal val top get() = position[1] - BOAT_OFFSET + BOAT_HEIGHT

    /** The riders' seats are all taken. */
    val full get() = seats.full

    /** BDS's Boat::_hurt: the shake, and damage times ten off its integrity. Whether nothing is left. */
    internal fun hurt(damage: Float): Boolean {
        hurtSide = if (hurtSide == 0) 1 else -hurtSide
        hurtTime = HURT_TIME
        integrity = (integrity - damage * HIT_SCALE).toInt()
        shaken = true
        return integrity <= 0
    }

    /** The hurt shake winding down, and the integrity coming back a point a tick. */
    internal fun recover() {
        if (hurtTime > 0) {
            hurtTime--
            shaken = true
        }
        if (integrity in 1 until INTEGRITY) {
            integrity++
            shaken = true
        }
    }

    /** Everyone's been shown how it moved and shook this tick. */
    fun shown() {
        shifted = false
        shaken = false
    }

    /** Takes its place from its driver's client, as BDS does. */
    internal fun drive(to: Vec3, turned: Float) {
        moved[0] = to.x - position[0]
        moved[1] = to.y - position[1]
        moved[2] = to.z - position[2]
        if (moved.any { it != 0f } || turned != yaw) shifted = true
        position[0] = to.x
        position[1] = to.y
        position[2] = to.z
        yaw = turned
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
}

/** The numbers of entities/boat.json's buoyant component, and the game's gravity and float for it. */
private const val BUOYANCY = 1f
private const val BIG_WAVE_ODDS = 0.03f
private const val BIG_WAVE_SPEED = 10f
private const val TIMER_SPEED = 30f
private const val TIMER_STEP = 0.05f
private const val GRAVITY = 0.04f
private const val GRAVITY_DRAG = 0.98f
private const val FLOAT_SCALE = 0.9f
private const val FLOAT_LIFT = 0.1f
private const val WAVE_HEIGHT = 0.035f
private const val FLOAT_RATE = 0.15f
private const val FLOAT_KEEP = 0.7f
private const val FLOAT_SPEED = 0.05f
private const val WATER_DRAG = 0.9f
private const val STILL_SPEED2 = 1e-8f

/** Slime and honey's onStandOn: the block 0.2 under the box, what's kept of the slide and the share of the fall added, unless rising by 0.1 or more. */
private const val STAND_DEPTH = 0.2f
private const val STAND_KEEP = 0.4f
private const val STAND_FALL_SHARE = 0.2f
private const val STAND_RISE = 0.1f

/** How many levels deep a liquid can be, and the depth falling liquid starts at. */
private const val LIQUID_LEVELS = 9f
private const val LIQUID_FALLING = 8

/** The friction over a block that isn't loaded: air's, as BDS's default. */
private const val AIR_FRICTION = 0.6f

/**
 * One tick of a boat no one steers, as BDS's systems run in order: the
 * wave timer, gravity, the water lifting it to its waterline, the water or
 * ground slowing it, then the move itself through the blocks' boxes.
 * [random] is a fresh draw for the wave.
 */
internal fun FlatWorld.floatBoat(boat: Boat, random: Float) {
    val pos = boat.position
    val v = boat.velocity
    val flat = sqrt(v[0] * v[0] + v[2] * v[2])
    boat.timer += ((flat * TIMER_SPEED + 1f) * (if (random <= BIG_WAVE_ODDS) BIG_WAVE_SPEED else 1f) * TIMER_STEP).toDouble()
    val x = floor(pos[0]).toInt()
    val y = floor(pos[1]).toInt()
    val z = floor(pos[2]).toInt()
    val (floats, resurface) = boatFloat(x, y, z, pos[1])
    v[1] = (v[1] - GRAVITY) * GRAVITY_DRAG
    if (floats || resurface) {
        var sub = 1f
        var waves = 0f
        if (floats) {
            val depth = BUOYANCY - (pos[1] - floor(pos[1]))
            sub = (depth * FLOAT_SCALE + FLOAT_LIFT).coerceIn(0f, 1f)
            waves = (sin(boat.timer).toFloat() + 1f) * WAVE_HEIGHT
        }
        if (sub != 0f) v[1] = minOf((sub - waves - FLOAT_LIFT) * FLOAT_RATE, v[1] * FLOAT_KEEP + FLOAT_SPEED)
    }
    // On slime or honey a boat keeps 0.4 and a fifth of its fall of its slide.
    val under = mobTerrain.block(floor(pos[0]).toInt(), floor(pos[1] - BOAT_OFFSET - STAND_DEPTH).toInt(), floor(pos[2]).toInt())
    if (boat.onGround && v[1] < STAND_RISE && (under?.name == "minecraft:slime" || under?.honey == true)) {
        val keep = abs(v[1]) * STAND_FALL_SHARE + STAND_KEEP
        v[0] *= keep
        v[2] *= keep
    }
    // The slow down comes twice a tick: BDS's boat kept 0.81 a tick in water.
    val friction = boatFriction(x, y, z, floats || resurface, boat.onGround)
    repeat(2) {
        v[0] *= friction
        v[2] *= friction
    }
    if (v[0] * v[0] + v[1] * v[1] + v[2] * v[2] < STILL_SPEED2 && boat.onGround) {
        v.fill(0f)
        return
    }
    var box = Box(
        doubleArrayOf((pos[0] - BOAT_HALF_WIDTH).toDouble(), (pos[1] - BOAT_OFFSET).toDouble(), (pos[2] - BOAT_HALF_WIDTH).toDouble()),
        doubleArrayOf((pos[0] + BOAT_HALF_WIDTH).toDouble(), (pos[1] - BOAT_OFFSET + BOAT_HEIGHT).toDouble(), (pos[2] + BOAT_HALF_WIDTH).toDouble()),
    )
    var hitY = false
    for (axis in listOf(Axis.Y, Axis.X, Axis.Z)) {
        val a = axis.ordinal
        val by = clip(box, axis, v[a].toDouble()).toFloat()
        if (by != v[a]) {
            if (axis == Axis.Y) hitY = true else v[a] = 0f
        }
        box = box.shifted(axis, by.toDouble())
        pos[a] += by
    }
    boat.onGround = hitY && v[1] < 0f
    if (hitY) v[1] = 0f
}

/** Whether the block at a position is one of the boat's liquid blocks: water, still or flowing. */
private fun FlatWorld.boatWater(x: Int, y: Int, z: Int) = mobTerrain.block(x, y, z)?.fluid == Fluid.WATER

/** BlockUtils::getLiquidBlockHeight: the top of the block less a ninth per level of depth, still and falling water reaching the top. */
private fun FlatWorld.liquidHeight(x: Int, y: Int, z: Int): Float {
    val depth = (mobTerrain.block(x, y, z)?.depth ?: 0).let { if (it >= LIQUID_FALLING) 0 else it }
    return y + 1f - depth / LIQUID_LEVELS
}

/**
 * BuoyancyComponent's canFloat and needToResurface, for a boat whose feet
 * are at [feet] in the block at a position: it floats when the water there
 * reaches above its feet with none over it, and comes up when water is
 * over it too.
 */
private fun FlatWorld.boatFloat(x: Int, y: Int, z: Int, feet: Float): Pair<Boolean, Boolean> {
    if (!boatWater(x, y, z)) return false to false
    if (boatWater(x, y + 1, z)) return false to true
    return (liquidHeight(x, y, z) > feet) to false
}

/**
 * BoatMoveFrictionSystem's slow down: the water's, floating or coming up;
 * in any other block, water's, or on the ground the friction of what it
 * rests on; in air, on the ground the friction of the block below, over
 * water the water's, else none.
 */
private fun FlatWorld.boatFriction(x: Int, y: Int, z: Int, inWater: Boolean, onGround: Boolean): Float {
    if (inWater) return WATER_DRAG
    val block = mobTerrain.block(x, y, z) ?: return 1f
    fun frictionBelow() = mobTerrain.block(x, y - 1, z)?.friction ?: AIR_FRICTION
    if (!block.isAir) return when {
        block.fluid == Fluid.WATER -> WATER_DRAG
        onGround && block.shape.isEmpty() -> frictionBelow()
        onGround -> block.friction
        else -> 1f
    }
    if (onGround) return frictionBelow()
    return if (boatWater(x, y - 1, z)) WATER_DRAG else 1f
}

/** boat.json's legacy_boat push: its strength, the least distance it pushes from, its own share, and how far the pusher's box grows sideways. */
private const val PUSH_STRENGTH = 0.1f
private const val PUSH_MIN = 0.55f
private const val PUSH_SELF = 0.5f
private const val PUSH_REACH = 0.2f

private fun overlaps(low: FloatArray, high: FloatArray, otherLow: FloatArray, otherHigh: FloatArray) = (0..2).all { high[it] > otherLow[it] && low[it] < otherHigh[it] }

private fun Mob.low() = floatArrayOf(position.x - width / 2, position.y, position.z - width / 2)
private fun Mob.high() = floatArrayOf(position.x + width / 2, position.y + height, position.z + width / 2)

/** What happened to the boats in a tick that those around hear: mobs getting in, by where. */
class BoatNews(val boat: Boat, val sound: String)

/**
 * Every boat's tick: what it shows of a hit wears off, it lets go of the
 * mobs that died, and one no one steers takes on the mobs it touches, is
 * pushed by players and mobs against it, and floats. [players] are those
 * in the game; a boat whose driver is one of them is where their client
 * puts it.
 */
fun FlatWorld.tickBoats(players: List<Seen>, random: Random): List<BoatNews> {
    val news = mutableListOf<BoatNews>()
    for (boat in boats.toList()) {
        boat.recover()
        val driver = boat.seats.controller
        val driven = driver != null && driver.player && players.any { it.id == driver.id }
        val before = boat.position.copyOf()
        val yaw = boat.yaw
        // Its first tick it stays where it was put: BDS's boat spawned in the air fell from its second.
        val spawned = boat.spawnedAt
        if (spawned != null) {
            boat.spawnedAt = null
            for (n in 0..2) boat.moved[n] = boat.position[n] - spawned[n]
        } else if (driven) {
            boat.velocity.fill(0f)
        } else {
            pullIntoBoat(boat, news)
            pushBoat(boat, players)
            floatBoat(boat, random.nextFloat())
            for (n in 0..2) boat.moved[n] = boat.position[n] - before[n]
        }
        if (!before.contentEquals(boat.position) || yaw != boat.yaw) boat.shifted = true
        seatBoatMobs(boat)
    }
    return news
}

/**
 * BDS's Mob::pushActors from each player's and mob's side with the boat's
 * legacy push: one touching the boat, its box grown 0.2 sideways, pushes it
 * away along the line between them. Not one riding, a sneaking player, a
 * spectator, one closer than 0.55, or one that just got off until they've
 * parted. Other boats don't push it.
 */
private fun FlatWorld.pushBoat(boat: Boat, players: List<Seen>) {
    val low = boat.low()
    val high = boat.high()
    val touching = mutableListOf<Triple<Long, Boolean, FloatArray>>()
    for (player in players) {
        val half = player.width / 2 + PUSH_REACH
        val (x, y, z) = Triple(player.feet[0], player.feet[1], player.feet[2])
        if (overlaps(low, high, floatArrayOf(x - half, y, z - half), floatArrayOf(x + half, y + player.height, z + half))) {
            touching += Triple(player.id, player.spectator || player.sneaking || player.riding, floatArrayOf(x - boat.position[0], z - boat.position[2]))
        }
    }
    boat.left.retainAll(touching.mapTo(HashSet()) { it.first })
    for (mob in mobs) {
        if (mob.dead || mob.vehicleId != null || mob.leftVehicle == boat.id) continue
        val mLow = mob.low().also { it[0] -= PUSH_REACH; it[2] -= PUSH_REACH }
        val mHigh = mob.high().also { it[0] += PUSH_REACH; it[2] += PUSH_REACH }
        if (overlaps(low, high, mLow, mHigh)) touching += Triple(mob.id, false, floatArrayOf(mob.position.x - boat.position[0], mob.position.z - boat.position[2]))
    }
    // By ID, as the pushes add up in the order they come.
    for ((id, skips, d) in touching.sortedBy { it.first }) {
        val distance = sqrt(d[0] * d[0] + d[1] * d[1])
        if (skips || id in boat.left || distance < PUSH_MIN) continue
        val push = minOf(1f / distance, 1f) * PUSH_STRENGTH * PUSH_SELF / distance
        boat.velocity[0] -= d[0] * push
        boat.velocity[2] -= d[1] * push
    }
}

/**
 * The rideable's pull_in_entities: a boat takes on board each mob it
 * touches that isn't riding, on a lead or the one that last left it, and
 * is narrower than its seats allow, while a seat is free. A mob forgets
 * the boat it left once they're apart.
 */
private fun FlatWorld.pullIntoBoat(boat: Boat, news: MutableList<BoatNews>) {
    val low = boat.low().also { it[0] -= PUSH_REACH; it[2] -= PUSH_REACH }
    val high = boat.high().also { it[0] += PUSH_REACH; it[2] += PUSH_REACH }
    for (mob in mobs) if (mob.leftVehicle == boat.id && !overlaps(low, high, mob.low(), mob.high())) mob.leftVehicle = null
    if (boat.full) return
    val found = mobs.filter { !it.dead && it.vehicleId == null && it.leftVehicle != boat.id && it.leashHolder == null && overlaps(low, high, it.low(), it.high()) }
    for (mob in found.sortedBy { it.id }) {
        if (boat.full) break
        if (rideBoat(boat, mob)) news += BoatNews(boat, "mount")
    }
}

/** Seats [mob] in [boat]. Whether it got on. */
internal fun FlatWorld.rideBoat(boat: Boat, mob: Mob): Boolean {
    if (mob.vehicleId != null || mob.dead) return false
    if (!boat.seats.add(Rider(mob.id, mob.riderBody(), player = false))) return false
    mob.vehicleId = boat.id
    mob.mover.stopNav()
    seatBoatMobs(boat)
    return true
}

/** Puts the mobs riding [boat] in their seats, and lets go of those that died or are gone. */
internal fun FlatWorld.seatBoatMobs(boat: Boat) {
    for (rider in boat.seats.riders.filter { !it.player }) {
        val mob = mobWith(rider.id)?.takeIf { !it.dead && it.vehicleId == boat.id }
        if (mob == null) {
            boat.seats.remove(rider.id)
            continue
        }
        mob.sitAt(ridePosition(boat.position, boat.yaw, boat.seats.seatOffset(rider.id)), boat.onGround)
    }
}

/**
 * Takes the rider [id] off [boat] and lands it where the game's
 * ExitVehicleSystem does, or, the boat broken under it, [broken], where
 * the boat was. Where it lands, or null if it wasn't on.
 */
internal fun FlatWorld.leaveBoat(boat: Boat, id: Long, broken: Boolean = false): FloatArray? {
    if (!boat.seats.has(id)) return null
    val seat = ridePosition(boat.position, boat.yaw, boat.seats.seatOffset(id))
    val rider = boat.seats.remove(id) ?: return null
    if (rider.player) boat.left += id
    val exit = mobTerrain.exitPosition(rider.body, boat.position, boat.moved, seat, boat.top)
    // One broken under its rider drops them where it was: BDS put a player off a killed boat at its place on the ground.
    val at = if (broken) floatArrayOf(boat.position[0], exit[1], boat.position[2]) else exit
    mobWith(id)?.let { mob ->
        mob.vehicleId = null
        mob.leftVehicle = boat.id
        mob.teleport(at)
    }
    return at
}

/**
 * BDS's BoatItem::_useOn: only on the top of a block with air above, at
 * the point clicked, turned to the player's [yaw] plus 90, and only where
 * no other boat is in the way. The boat, or null if it couldn't go there.
 */
internal fun FlatWorld.placeBoat(wood: Int, chest: Boolean, clicked: BlockPos, face: Face, click: Vec3, yaw: Float): Boat? {
    if (face != Face.UP || mobTerrain.block(clicked.x, clicked.y + 1, clicked.z)?.isAir != true) return null
    val point = floatArrayOf(clicked.x + click.x, clicked.y + click.y, clicked.z + click.z)
    // BDS builds its room check from the boat's size, x and z by half its height, y up by its width.
    val half = BOAT_HEIGHT / 2
    val low = floatArrayOf(point[0] - half, point[1], point[2] - half)
    val high = floatArrayOf(point[0] + half, point[1] + 2 * BOAT_HALF_WIDTH, point[2] + half)
    if (boats.any { overlaps(low, high, it.low(), it.high()) }) return null
    return spawnBoat(wood, chest, Vec3(point[0], point[1] + BOAT_OFFSET, point[2]), yaw + BOAT_TURN)
}

/**
 * BoatItem's dispense: with water in front, or air there over water, a
 * boat of the item's wood comes out 0.8 further along the face and 0.3
 * times its rise plus one up from where a dispenser shoots, turned to the
 * face. Null with no water, so the boat is thrown out as an item.
 */
internal fun FlatWorld.dispenseBoat(item: String, front: BlockPos, from: Vec3, face: Face): Boat? {
    val (wood, chest) = boatOfItem(item) ?: return null
    val water = { at: BlockPos -> mobTerrain.block(at.x, at.y, at.z)?.fluid == Fluid.WATER }
    val open = mobTerrain.block(front.x, front.y, front.z)?.isAir == true
    if (!water(front) && !(open && water(BlockPos(front.x, front.y - 1, front.z)))) return null
    val spot = Vec3(from.x + face.dx * 0.8f, from.y + face.dy * 0.3f + 1f, from.z + face.dz * 0.8f)
    // BDS's yaw by face: north -90, south 90, west 180, and 0 for east, up and down.
    val yaw = when (face) {
        Face.NORTH -> -90f
        Face.SOUTH -> 90f
        Face.WEST -> 180f
        else -> 0f
    }
    return spawnBoat(wood, chest, spot, yaw)
}

/** How long before the items a broken boat leaves may be picked up. */
private const val BOAT_DROP_DELAY = 10

/**
 * [boat] breaking, as BDS's destroy does: its riders get off where it was,
 * a chest boat's items spill, then with [drops] the boat leaves its own
 * item, while `doEntityDrops` is on. The riders who were players, and
 * where they land.
 */
/** [boat] killed, as by `/kill`: as BDS's, a chest boat's items spill but the boat leaves nothing of its own. */
internal fun FlatWorld.killBoat(boat: Boat, items: ItemStacks): Map<Long, FloatArray> = breakBoat(boat, drops = false, items)

internal fun FlatWorld.breakBoat(boat: Boat, drops: Boolean, items: ItemStacks): Map<Long, FloatArray> {
    val off = HashMap<Long, FloatArray>()
    for (rider in boat.seats.riders.reversed()) leaveBoat(boat, rider.id, broken = true)?.let { if (rider.player) off[rider.id] = it }
    val at = boat.at
    boat.slots?.empty()?.filterNotNull()?.forEach { spawnItem(it, at, Vec3(0f, 0f, 0f), BOAT_DROP_DELAY) }
    if (drops && rules.doEntityDrops) items.of(boat.itemName)?.let { spawnItem(it, at, Vec3(0f, 0f, 0f), BOAT_DROP_DELAY) }
    removeBoat(boat.id)
    return off
}
