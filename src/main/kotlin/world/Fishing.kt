package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.koremc.entity.Death
import org.koremc.entity.Drop
import org.koremc.inventory.enchantAt
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.Enchantments
import org.koremc.registry.enchantments
import org.koremc.registry.withEnchantments
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.withDamage
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Fishing, as Basalt ported BDS 1.26.60's from Helix: FishingRodItem::use
 * casts and reels in, and the FishingHook actor floats, hooks what it
 * flies into, and has fish come and bite, which reeling in catches from
 * the game's fishing tables. A hook is never saved, as BDS's is transient.
 */

const val FISHING_ROD = "minecraft:fishing_rod"
const val FISHING_HOOK = "minecraft:fishing_hook"

/** Its box, the definition's 0.15. */
private const val HALF = 0.075f
const val HOOK_HEIGHT = 0.15f

/** The cast: the projectile component's power, along the look exactly. */
private const val CAST_POWER = 1.3f

/** Where the cast starts: below the eyes and ahead of them, as the drop point is. */
private const val DROP_DOWN = 0.3f
private const val DROP_AHEAD = 0.15f

/** The slices of its box the water share is counted in. */
private const val WATER_SLICES = 5

/** What's left of its speed a tick, touching the ground or a wall, and the further share in water. */
private const val DRAG = 0.92f
private const val DRAG_TOUCHING = 0.5f
private const val DRAG_WATER = 0.9f

/** Added each tick downward out of water and upward fully in it. */
private const val SINK = 0.04f

/** The bobbing wave on the surface. */
private const val BOB_STEP = 0.1f
private const val BOB_SIZE = 0.035f

/** The float height with water above it too. */
private const val FULL_WATER = 1.01f

/** How fast it rises to its float height, at most this above its fall slowed so. */
private const val FLOAT_PULL = 0.15f
private const val FLOAT_SLOW = 0.8f
private const val FLOAT_MOST = 0.05f

/** Its projectile component's inertia, in water and out, and its gravity. */
private const val INERTIA = 0.99f
private const val INERTIA_WATER = 0.6f
private const val GRAVITY = 0.05f

/** The squared distance from its angler's feet at which it's gone. */
private const val OWNER_REACH2 = 1024f

/** The ticks it flies before it can hook its own angler. */
private const val OWNER_AGE = 5

/** How much a target's box grows for the hit check, and how high up the target it hangs. */
private const val TARGET_GROW = 0.3
private const val TARGET_HEIGHT = 0.8f

/** The fish: a lure time of 5 + a roll of 25 - 5 a level of Lure seconds, a quarter with water animals within 8, at least one. */
private const val LURE_BASE = 5
private const val LURE_RAND = 25
private const val LURE_PER_LEVEL = 5
private const val LURE_CROWD = 8f
private const val LURE_CROWD_CUT = 0.25f

/** Then it comes for 20 + a roll of 60 ticks and bites for 10 + a roll of 20. */
private const val COME_BASE = 20
private const val COME_RAND = 60
private const val BITE_BASE = 10
private const val BITE_RAND = 20

/** The coming fish's gaussian turn a tick, and how far off each tick left puts it. */
private const val ANGLE_STEP = 0.001953125f
private const val FISH_STEP = 0.1f

/** The random dip while a fish bites. */
private const val NIBBLE = 0.5f

/** The chances to fish twice as fast in an ocean or rain, and slower out of the sky's sight. */
private const val OCEAN_CHANCE = 0.25f
private const val RAIN_CHANCE = 0.25f
private const val SKY_CHANCE = 0.5f

/** Teasing bubbles: more likely as the lure time runs out, this far off. */
private const val TEASE_BASE = 0.15f
private const val TEASE_FAR = 25f
private const val TEASE_MORE = 35f

/** What reeling in pulls with, toward 0.9 over the angler's eyes; each block of the pull, square rooted, adds 0.08 upward. */
private const val PULL_SCALE = 0.1f
private const val PULL_ABOVE = 0.9f
private const val PULL_LIFT = 0.08f

/** What reeling in wears the rod by: an entity, a catch, the hook in the ground. */
const val WEAR_ENTITY = 3
const val WEAR_CATCH = 1
const val WEAR_GROUND = 2

/** The most experience a catch gives, at least one, how far ahead of the angler's body its orbs appear, and the catch's pickup delay. */
private const val CATCH_XP = 5
private const val XP_AHEAD = 0.5f
private const val CATCH_DELAY = 10

private const val RADIANS_TO_DEGREES = 57.295776f

const val FISHING_TABLE = "loot_tables/gameplay/fishing.json"
const val JUNGLE_FISHING_TABLE = "loot_tables/gameplay/jungle_fishing.json"

/** BDS's WaterAnimal types, a crowd of which shortens the lure time. */
private val WATER_ANIMALS = setOf(
    "minecraft:cod", "minecraft:salmon", "minecraft:pufferfish", "minecraft:tropicalfish", "minecraft:squid", "minecraft:glow_squid", "minecraft:dolphin",
)

/** The biomes with the ocean and jungle tags, by ID. */
private val OCEANS = setOf(0, 10, 24, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50)
private val JUNGLES = setOf(21, 22, 23, 48, 49, 168, 169)

/** What a hook may hook or answer to: a player in the game, by where they are and whether they hold a rod. */
class Angler(val id: Long, val feet: Vec3, val eyes: Vec3, val yaw: Float, val pitch: Float, val holdsRod: Boolean, val visible: Boolean, val vehicle: Long? = null)

/** Something a hook did that those around see. */
sealed interface HookNews {
    /** It hooked the player or mob [target], which flinches and is pushed from [from]. */
    data class Hooked(val target: Long, val player: Boolean, val from: Vec3) : HookNews

    /** The coming fish is at [x], [z] from the hook, at [angle], seen with the bubbles of [event]. */
    data class Fish(val x: Float, val z: Float, val angle: Float?, val event: Int?) : HookNews

    /** A fish bit. */
    data object Bite : HookNews
}

/** The actor events of a coming fish's trail, a bite, and a teasing fish's bubbles. */
const val FISHHOOK_FISHPOS = 12
const val FISHHOOK_HOOKTIME = 13
const val FISHHOOK_TEASE = 14

/** A cast fishing hook, of [owner]'s, with the rod's [lure] level and the angler's [luck], fishing from [table]. */
class FishingHook internal constructor(val id: Long, val owner: Long, start: Vec3, velocity: Vec3, val lure: Int, val luck: Float, val table: String) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    val position = floatArrayOf(start.x, start.y, start.z)
    val velocity = floatArrayOf(velocity.x, velocity.y, velocity.z)
    var pitch = 0f
        internal set
    var yaw = 0f
        internal set

    /** What it hooked, by entity ID, and whether that's a player. */
    var target: Long? = null
        internal set
    var targetIsPlayer = false
        internal set
    internal var age = 0
    internal var bob = 0f
    internal var fishAngle = 0f
    internal var untilHooked = 0
    internal var untilLured = 0
    var biting = 0
        internal set
    var inGround = false
        internal set
    internal var stuck = false
    var onGround = false
        internal set
    internal var against = false

    /** Whether it shows gravity and collision: not while it hangs on something. */
    var gravity = true
        internal set

    /** Shown at the end of its second tick, as BDS's hook came invisible and was shown a tick on. */
    internal var ticked = false
    var shown = false
        internal set

    /** What changed this tick, for those who see it: its flags, where it is, and what it did. */
    var flagsChanged = false
        internal set
    var moved = false
        internal set
    var reappeared = false
        internal set
    val news = mutableListOf<HookNews>()

    val at get() = Vec3(position[0], position[1], position[2])

    /** Clears what changed, once those who see it have been told. */
    /** Puts it somewhere at rest, as a command's teleport does. */
    internal fun teleport(to: Vec3) {
        position[0] = to.x
        position[1] = to.y
        position[2] = to.z
        velocity.fill(0f)
        moved = true
    }

    fun shownAll() {
        flagsChanged = false
        moved = false
        reappeared = false
        news.clear()
    }

    internal fun turnAlong() {
        val (vx, vy, vz) = Triple(velocity[0], velocity[1], velocity[2])
        pitch = Math.toDegrees(atan2(vy.toDouble(), hypot(vx.toDouble(), vz.toDouble()))).toFloat()
        if (vx != 0f || vz != 0f) yaw = Math.toDegrees(atan2(vx.toDouble(), vz.toDouble())).toFloat()
    }
}

/** Entry [i] of BDS's sine table of 65536 a turn. */
private fun tableSin(i: Float): Float = sin(i.toInt().toUShort().toFloat() * (2 * Math.PI.toFloat()) / 65536f)

/** The way FishingRodItem::use aims the cast, from its sine table, as BDS's casts matched to the last bit. */
internal fun castLook(yaw: Float, pitch: Float): Vec3 {
    val units = 10430.378f
    val quarter = 16384f
    val y = (yaw * -0.017453292f + -Math.PI.toFloat()) * units
    val p = (-0.017453292f * pitch) * units
    val flat = -tableSin(p + quarter)
    return Vec3(tableSin(y) * flat, tableSin(p), flat * tableSin(y + quarter))
}

/** A normally spread number, by Box and Muller. */
private fun gaussian(random: Random): Float {
    val a = random.nextFloat().coerceAtLeast(Float.MIN_VALUE)
    val b = random.nextFloat()
    return sqrt(-2f * ln(a)) * cos(2 * Math.PI.toFloat() * b)
}

/** The velocity a pull gives from [from] toward [to]: the way there times the scale, plus the square root of that step's length times 0.08 upward, so a long pull arcs. */
fun pullVelocity(from: Vec3, to: Vec3, scale: Float = PULL_SCALE): Vec3 {
    val x = (to.x - from.x) * scale
    val y = (to.y - from.y) * scale
    val z = (to.z - from.z) * scale
    return Vec3(x, y + sqrt(sqrt(x * x + y * y + z * z)) * PULL_LIFT, z)
}

private fun hookBox(at: Vec3) = Box(doubleArrayOf(at.x - HALF.toDouble(), at.y.toDouble(), at.z - HALF.toDouble()), doubleArrayOf(at.x + HALF.toDouble(), at.y + HOOK_HEIGHT.toDouble(), at.z + HALF.toDouble()))

private fun playerBox(feet: Vec3) = Box.of(feet, 0.6f, PLAYER_HEIGHT)

/** The hook [owner] has out, if any. */
fun FlatWorld.hookOf(owner: Long): FishingHook? = hooks.firstOrNull { it.owner == owner }

/**
 * A cast by [angler], moving at [motion], with a rod of [lure] and [luck]:
 * a hook at their drop point plus their speed, flying where they look at
 * 1.3 a tick, fishing from the jungle's table in a jungle.
 */
fun FlatWorld.castHook(angler: Angler, motion: Vec3, lure: Int, luck: Float): FishingHook {
    val start = castStart(angler, motion)
    val look = castLook(angler.yaw, angler.pitch)
    val length = sqrt(look.x * look.x + look.y * look.y + look.z * look.z)
    val velocity = Vec3(look.x / length * CAST_POWER, look.y / length * CAST_POWER, look.z / length * CAST_POWER)
    val table = if (biome in JUNGLES) JUNGLE_FISHING_TABLE else FISHING_TABLE
    val hook = addHook(angler.owner(), start, velocity, lure, luck, table)
    hook.turnAlong()
    return hook
}

private fun Angler.owner() = id

/** Where [angler]'s cast starts: their drop point, below and ahead of their eyes, plus how they're moving. */
fun castStart(angler: Angler, motion: Vec3): Vec3 {
    val facing = Math.toRadians(angler.yaw.toDouble())
    return Vec3(
        (angler.eyes.x - sin(facing) * DROP_AHEAD).toFloat() + motion.x,
        angler.eyes.y - DROP_DOWN + motion.y,
        (angler.eyes.z + cos(facing) * DROP_AHEAD).toFloat() + motion.z,
    )
}

/**
 * The hooks' tick, in BDS's order: floating and sinking, then hanging on
 * the target, or the hit check and the move with the fish in water, then
 * the angler checks, and last its place on its target.
 */
internal fun FlatWorld.tickHooks(anglers: List<Angler>, random: Random = Random.Default) {
    for (hook in hooks.sortedBy { it.id }) {
        if (hook.position[1] < MIN_Y - 64) {
            removeHook(hook.id)
            continue
        }
        hook.age++
        val inWater = isWet(hook.at.toBlockPos())
        val hung = hook.target != null
        if (!float(hook)) {
            removeHook(hook.id)
            continue
        }
        var position = hook.at
        val target = hook.target
        if (target != null) {
            val place = targetPlace(target, hook.targetIsPlayer, anglers)
            if (place == null) {
                removeHook(hook.id)
                continue
            }
            position = place.first
        } else {
            setGravity(hook, true)
            val hit = !hook.inGround && hitCheck(hook, anglers)
            if (!hit && hook.target == null) {
                position = moveHook(hook)
                hook.turnAlong()
                if (waterShare(position) > 0f) fish(hook, position, random)
            }
        }
        val owner = anglers.firstOrNull { it.id == hook.owner }
        val d2 = owner?.let { (position.x - it.feet.x).let { d -> d * d } + (position.y - it.feet.y).let { d -> d * d } + (position.z - it.feet.z).let { d -> d * d } }
        if (owner == null || !owner.visible || !owner.holdsRod || d2!! > OWNER_REACH2) {
            removeHook(hook.id)
            continue
        }
        hook.target?.let { now ->
            targetPlace(now, hook.targetIsPlayer, anglers)?.let { (feet, box) -> position = Vec3(feet.x, (box.min[1] + (box.max[1] - box.min[1]) * TARGET_HEIGHT).toFloat(), feet.z) }
        }
        if (hook.target == null) position = fly(hook, position, inWater) else if (!hung) hook.moved = true
        if (position != hook.at && hook.target == null) hook.moved = true
        hook.position[0] = position.x
        hook.position[1] = position.y
        hook.position[2] = position.z
        if (!hook.ticked) {
            hook.ticked = true
        } else if (!hook.shown) {
            hook.shown = true
            hook.reappeared = true
            hook.flagsChanged = true
        }
    }
}

/** Where a hooked player or mob is, its feet and its box. Null once it's gone or dead. */
private fun FlatWorld.targetPlace(target: Long, player: Boolean, anglers: List<Angler>): Pair<Vec3, Box>? {
    if (player) {
        val seen = anglers.firstOrNull { it.id == target && it.visible } ?: return null
        return seen.feet to playerBox(seen.feet)
    }
    val mob = mobWith(target)?.takeIf { !it.dead } ?: return null
    return mob.position to mob.box
}

/** The start of the tick: the drag, lava taking the hook back, and in water the rise to the surface with its bobbing. False if lava took it. */
private fun FlatWorld.float(hook: FishingHook): Boolean {
    var drag = if (hook.onGround || hook.against) DRAG_TOUCHING else DRAG
    hook.bob += BOB_STEP
    val at = hook.at.toBlockPos()
    val here = liquidHere(at)?.liquid
    if (here == Liquid.LAVA) return false
    var level = 0f
    var dip = 0f
    if (here == Liquid.WATER) {
        if (liquidHere(at.side(Face.UP))?.liquid == Liquid.WATER) {
            level = FULL_WATER
        } else {
            level = at.y - hook.position[1] + 1f
            dip = (sin(hook.bob) + 1f) * BOB_SIZE
        }
    }
    var vy = (waterShare(hook.at) * 2f - 1f) * SINK + hook.velocity[1]
    if (level != 0f) {
        drag *= DRAG_WATER
        vy = minOf((level - dip) * FLOAT_PULL, vy * FLOAT_SLOW + FLOAT_MOST)
    }
    hook.velocity[0] *= drag
    hook.velocity[1] = vy * drag
    hook.velocity[2] *= drag
    return true
}

/** Of five slices of its box from the bottom, the share that touch water. */
private fun FlatWorld.waterShare(at: Vec3): Float {
    val box = hookBox(at)
    val step = (box.max[1] - box.min[1]) / WATER_SLICES
    var share = 0f
    for (n in 0 until WATER_SLICES) {
        val bottom = box.min[1] + n * step
        val top = bottom + step
        if (touchesWater(box.min[0], bottom, box.min[2], box.max[0], top, box.max[2])) share += 1f / WATER_SLICES
    }
    return share
}

private fun FlatWorld.touchesWater(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double): Boolean {
    for (x in floor(x0).toInt()..floor(x1).toInt()) for (y in floor(y0).toInt()..floor(y1).toInt()) for (z in floor(z0).toInt()..floor(z1).toInt()) {
        if (y in MIN_Y..MAX_Y && isWet(BlockPos(x, y, z))) return true
    }
    return false
}

private fun setGravity(hook: FishingHook, on: Boolean) {
    if (hook.gravity == on) return
    hook.gravity = on
    hook.flagsChanged = true
}

/**
 * The hook's look along this tick's flight: a block first, then the
 * nearest player or mob whose box, grown by 0.3, the flight enters before
 * it, leaving out the angler's vehicle and whatever rides the angler, and
 * the angler in its first five ticks. A hit entity becomes its target; a
 * block leaves it in the ground. Either way it doesn't move this tick.
 */
private fun FlatWorld.hitCheck(hook: FishingHook, anglers: List<Angler>): Boolean {
    val from = hook.at
    val to = Vec3(from.x + hook.velocity[0], from.y + hook.velocity[1], from.z + hook.velocity[2])
    val block = firstBlockAlong(from, to)
    var limit = block ?: 2.0
    fun entered(box: Box): Double? {
        val grown = box.grown(TARGET_GROW)
        val inside = from.x >= grown.min[0] && from.x <= grown.max[0] && from.y >= grown.min[1] && from.y <= grown.max[1] && from.z >= grown.min[2] && from.z <= grown.max[2]
        return if (inside) 0.0 else grown.enteredAlong(from, to)
    }
    val ownerVehicle = anglers.firstOrNull { it.id == hook.owner }?.vehicle
    var best: Long? = null
    var player = false
    for (seen in anglers.filter { it.visible }) {
        if ((seen.id == hook.owner && hook.age < OWNER_AGE) || seen.id == ownerVehicle || seen.vehicle == hook.owner) continue
        val along = entered(playerBox(seen.feet)) ?: continue
        if (along < limit) {
            limit = along
            best = seen.id
            player = true
        }
    }
    for (mob in mobs) {
        if (mob.dead || mob.id == ownerVehicle) continue
        val along = entered(mob.box) ?: continue
        if (along < limit) {
            limit = along
            best = mob.id
            player = false
        }
    }
    if (best != null) {
        hook.target = best
        hook.targetIsPlayer = player
        hook.gravity = false
        hook.flagsChanged = true
        hook.news += HookNews.Hooked(best, player, from)
        return true
    }
    if (block != null) {
        hook.inGround = true
        return true
    }
    return false
}

/** How much of the way from [from] to [to] a point goes before it meets a block's solid part, or null for a clear way. */
private fun FlatWorld.firstBlockAlong(from: Vec3, to: Vec3): Double? {
    var best: Double? = null
    for (x in floor(minOf(from.x, to.x)).toInt()..floor(maxOf(from.x, to.x)).toInt()) {
        for (y in floor(minOf(from.y, to.y)).toInt()..floor(maxOf(from.y, to.y)).toInt()) {
            if (y !in MIN_Y..MAX_Y) continue
            for (z in floor(minOf(from.z, to.z)).toInt()..floor(maxOf(from.z, to.z)).toInt()) {
                for (box in collisionAt(BlockPos(x, y, z))) {
                    val along = box.enteredAlong(from, to) ?: continue
                    if (best == null || along < best) best = along
                }
            }
        }
    }
    return best
}

/** Moves the hook by its speed through the blocks' boxes, y then x then z; a blocked axis loses its speed. */
private fun FlatWorld.moveHook(hook: FishingHook): Vec3 {
    hook.onGround = false
    hook.against = false
    var box = hookBox(hook.at)
    for (axis in listOf(Axis.Y, Axis.X, Axis.Z)) {
        val a = axis.ordinal
        val moved = clip(box, axis, hook.velocity[a].toDouble()).toFloat()
        if (moved != hook.velocity[a]) {
            if (axis == Axis.Y) hook.onGround = hook.velocity[1] < 0f else hook.against = true
            hook.velocity[a] = 0f
        }
        box = box.shifted(axis, moved.toDouble())
    }
    return box.bottom()
}

/**
 * The hook's projectile component's tick, after the hook's own: it flies
 * on by the hook's speed, and sticks where that meets a block; in flight
 * it then keeps its inertia of that speed and falls by its gravity. So a
 * hook flies twice its speed a tick, as BDS's did.
 */
private fun FlatWorld.fly(hook: FishingHook, from: Vec3, inWater: Boolean): Vec3 {
    if (hook.stuck) return from
    val v = hook.velocity
    val to = Vec3(from.x + v[0], from.y + v[1], from.z + v[2])
    firstBlockAlong(from, to)?.let { along ->
        val at = Vec3((from.x + v[0] * along).toFloat(), (from.y + v[1] * along).toFloat(), (from.z + v[2] * along).toFloat())
        hook.stuck = true
        hook.onGround = true
        v.fill(0f)
        return at
    }
    val inertia = if (inWater) INERTIA_WATER else INERTIA
    for (n in 0..2) v[n] *= inertia
    v[1] -= GRAVITY
    return to
}

/** How fast the fish come this tick: one, two by chance in an ocean or in rain, one less by chance where the sky isn't seen. */
private fun FlatWorld.lureSpeed(at: Vec3, random: Random): Int {
    val up = at.toBlockPos().side(Face.UP)
    var speed = 1
    if (random.nextFloat() < OCEAN_CHANCE && biome in OCEANS) speed = 2
    if (random.nextFloat() < RAIN_CHANCE && weather.raining && underOpenSky(up)) speed = 2
    if (random.nextFloat() < SKY_CHANCE && !underOpenSky(up)) speed--
    return speed
}

/** The fish in water: a bite counting down, the fish coming with its trail of bubbles, the lure time with its teasing bubbles, or a new lure time. */
private fun FlatWorld.fish(hook: FishingHook, at: Vec3, random: Random) {
    if (hook.biting > 0) {
        hook.biting--
        if (hook.biting == 0) {
            hook.untilHooked = 0
            hook.untilLured = 0
        }
        hook.velocity[1] -= random.nextFloat() * random.nextFloat() * random.nextFloat() * NIBBLE
        return
    }
    val speed = lureSpeed(at, random)
    if (hook.untilHooked > 0) {
        hook.untilHooked -= speed
        if (hook.untilHooked > 0) {
            hook.fishAngle += gaussian(random) * ANGLE_STEP
            // BDS turns the angle to degrees, then takes the sine of that as radians.
            val degrees = hook.fishAngle * RADIANS_TO_DEGREES
            val fx = sin(degrees) * hook.untilHooked * FISH_STEP
            val fz = cos(degrees) * hook.untilHooked * FISH_STEP
            val trail = isWet(Vec3(at.x + fx, at.y, at.z + fz).toBlockPos())
            hook.news += HookNews.Fish(fx, fz, degrees, FISHHOOK_FISHPOS.takeIf { trail })
            return
        }
        // The bite neither dips the hook nor splashes, as BDS's float went on as before into its first nibble.
        hook.biting = random.nextInt(BITE_RAND) + BITE_BASE
        hook.news += HookNews.Bite
    } else if (hook.untilLured > 0) {
        hook.untilLured -= speed
        val left = hook.untilLured
        var chance = TEASE_BASE
        when {
            left < 20 -> chance += (20 - left) * 0.05f
            left < 40 -> chance += (40 - left) * 0.02f
            left < 60 -> chance += (60 - left) * 0.01f
        }
        if (chance > random.nextFloat()) {
            val angle = random.nextFloat() * 360f * RADIANS_TO_DEGREES
            val distance = random.nextFloat() * TEASE_MORE + TEASE_FAR
            hook.news += HookNews.Fish(sin(angle) * distance * FISH_STEP + at.x, cos(angle) * distance * FISH_STEP + at.z, null, FISHHOOK_TEASE)
        }
        if (hook.untilLured <= 0) {
            hook.fishAngle = random.nextFloat() * 360f
            hook.untilHooked = random.nextInt(COME_RAND) + COME_BASE
        }
    } else {
        var until = LURE_BASE - LURE_PER_LEVEL * hook.lure + random.nextInt(LURE_RAND)
        if (waterAnimalsNear(at)) until = floor(until * LURE_CROWD_CUT).toInt()
        hook.untilLured = 20 * maxOf(until, 1)
    }
}

private fun FlatWorld.waterAnimalsNear(at: Vec3): Boolean {
    val near = hookBox(at).grown(LURE_CROWD.toDouble())
    return mobs.any { mob ->
        !mob.dead && mob.kind.entity in WATER_ANIMALS &&
            mob.position.x >= near.min[0] && mob.position.x <= near.max[0] && mob.position.y >= near.min[1] && mob.position.y <= near.max[1] &&
            mob.position.z >= near.min[2] && mob.position.z <= near.max[2]
    }
}

/** What reeling a hook in did. */
class Reeled(
    /** What the rod wears by. */
    val wear: Int,
    /** The hooked player to pull, and with what speed. */
    val pulledPlayer: Long? = null,
    val pull: Vec3? = null,
)

/**
 * FishingHook::retrieve, by [angler]: a hooked mob is pulled toward them,
 * and a hooked player told to be, a biting fish is caught, thrown to them
 * with experience, and the hook goes. What the rod wears by: three for
 * something hooked, one for a catch, two for a hook in the ground.
 */
fun FlatWorld.retrieve(hook: FishingHook, angler: Angler, items: ItemStacks, enchantments: Enchantments, anglers: List<Angler>, random: Random = Random.Default): Reeled {
    val pullTo = Vec3(angler.eyes.x, angler.eyes.y + PULL_ABOVE, angler.eyes.z)
    var wear = 0
    var pulledPlayer: Long? = null
    var pull: Vec3? = null
    val target = hook.target
    if (target != null && targetPlace(target, hook.targetIsPlayer, anglers) != null) {
        if (hook.targetIsPlayer) {
            val seen = anglers.first { it.id == target }
            pulledPlayer = target
            pull = pullVelocity(seen.eyes, pullTo)
        } else {
            mobWith(target)?.let { mob -> mob.pull(pullVelocity(mob.position, pullTo)) }
        }
        wear = WEAR_ENTITY
    } else if (hook.biting > 0 && catchFish(hook, angler, pullTo, items, enchantments, random)) {
        wear = WEAR_CATCH
    }
    if (hook.inGround) wear = WEAR_GROUND
    removeHook(hook.id)
    return Reeled(wear, pulledPlayer, pull)
}

/** Rolls the hook's table with the angler's luck and throws each item to the angler, with 1 to 5 experience for each ahead of them. False if the table isn't there. */
private fun FlatWorld.catchFish(hook: FishingHook, angler: Angler, to: Vec3, items: ItemStacks, enchantments: Enchantments, random: Random): Boolean {
    if (loot[hook.table] == null) return false
    val drops = loot.roll(hook.table, Death(difficulty = difficulty.ordinal, luck = hook.luck), random)
    val pitch = Math.toRadians(angler.pitch.toDouble())
    val yaw = Math.toRadians(angler.yaw.toDouble())
    val body = Vec3(angler.feet.x, angler.feet.y + PLAYER_HEIGHT / 2, angler.feet.z)
    val orbsAt = Vec3(
        (body.x - sin(yaw) * cos(pitch) * XP_AHEAD).toFloat(),
        (body.y - sin(pitch) * XP_AHEAD).toFloat(),
        (body.z + cos(yaw) * cos(pitch) * XP_AHEAD).toFloat(),
    )
    val velocity = pullVelocity(hook.at, to)
    for (drop in drops) {
        val stack = items.stackOf(drop, enchantments, random) ?: continue
        spawnItem(stack, hook.at, velocity, CATCH_DELAY)
        val orb = Vec3(random.nextFloat() * 0.2f - 0.1f, 0.2f, random.nextFloat() * 0.2f - 0.1f)
        spawnOrb(random.nextInt(CATCH_XP) + 1, orbsAt, orb)
    }
    return true
}

/** The stack a loot [drop] gives: its count and data, worn to the durability a function left, enchanted as functions said, and trimmed. */
fun ItemStacks.stackOf(drop: Drop, enchantments: Enchantments, random: Random): ItemStack? {
    var stack = of(drop.name, drop.count, drop.data) ?: return null
    val max = stack.item.maxDurability
    drop.durability?.let { left -> if (max > 0) stack = stack.withDamage(floor(max * (1f - left.coerceIn(0f, 1f))).toInt().coerceIn(0, max - 1)) }
    drop.enchantLevel?.let { level -> stack = enchantments.enchantAt(stack, level, drop.treasure, random, of("minecraft:enchanted_book")) }
    // Named enchantments go on as they are, over any of the same already there; a book takes them as an enchanted book.
    val named = drop.enchants.mapNotNull { (name, level) -> enchantments.named(name)?.let { EnchantmentLevel(it.id, level) } }
    if (named.isNotEmpty()) {
        if (stack.item.name == "minecraft:book") stack = of("minecraft:enchanted_book", stack.count) ?: return stack
        stack = stack.withEnchantments(stack.enchantments.filter { have -> named.none { it.id == have.id } } + named)
    }
    // One enchantment it takes, at any of its levels; a book takes any, as an enchanted book.
    drop.randomEnchant?.let { treasure ->
        val book = stack.item.name == "minecraft:book"
        val fits = enchantments.all.filter { (treasure || !it.treasure) && (book || it.goesOn(stack.item)) && stack.enchantments.none { have -> have.id == it.id } }
        if (fits.isNotEmpty()) {
            val chosen = fits[random.nextInt(fits.size)]
            if (book) stack = of("minecraft:enchanted_book", stack.count) ?: return stack
            stack = stack.withEnchantments(stack.enchantments + EnchantmentLevel(chosen.id, 1 + random.nextInt(maxOf(1, chosen.maxLevel))))
        }
    }
    drop.trim?.let { (material, pattern) ->
        stack = stack.copy(nbt = stack.nbt.toBuilder().putCompound("Trim", NbtMap.builder().putString("Material", material).putString("Pattern", pattern).build()).build())
    }
    return stack
}
