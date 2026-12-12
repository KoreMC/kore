package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.ItemStack
import org.koremc.registry.sameKindAs
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

/** How long an item lies in the world before it's gone, in ticks: five minutes. */
private const val ITEM_LIFETIME = 6000

/** How long an item that drops from a block waits before anyone can pick it up, in ticks. */
internal const val DROPPED_PICKUP_DELAY = 10

/** How far below the world an item falls before it's gone. */
private const val VOID_DEPTH = 64

// How items move each tick, as in the game: they fall, slow in the air, and slow more along the ground, by how slippery it is.
private const val GRAVITY = 0.04
private const val DRAG = 0.98

/** An item entity's size, a quarter of a block each way, as an experience orb's is. */
const val ITEM_SIZE = 0.25f

/** Half an item's width, and its height. */
private const val HALF_WIDTH = 0.125
private const val HEIGHT = 0.25

/** How far across an item reaches for others to merge with, beyond its own sides. */
private const val MERGE_REACH = 0.5

/** How often, in ticks of its age, an item on the ground looks for others to merge with: once a second. */
private const val MERGE_PERIOD = 20

// How items move in water and lava, as in the game: deeper in than this, they float up, by a little each tick,
// while they rise slower than the limit, and slow more across, in lava most.
private const val FLOATS_DEEPER_THAN = 0.1
private const val RISE = 5e-4
private const val RISE_LIMIT = 0.06
private const val WATER_DRAG = 0.99
private const val LAVA_DRAG = 0.95

// How hard flowing water and lava push an item along, and the least push that moves one lying still.
private const val WATER_PUSH = 0.014
private const val LAVA_PUSH = 0.0023333333333333335
private const val LEAST_PUSH = 0.0045
private const val STILL = 0.003

/** How shallow a liquid's push is weakened at, by how deep it is. */
private const val SHALLOW = 0.4

/** How much harm an item takes before it's gone, and from lava each tick, and fire, soul fire, and burning once a second. */
private const val ITEM_HEALTH = 5
private const val LAVA_HARM = 4
private const val FIRE_HARM = 1
private const val SOUL_FIRE_HARM = 2

/** How long an item burns on, in ticks, after it's touched lava, or fire, and how often burning harms it. */
private const val LAVA_BURNS = 15 * 20
private const val FIRE_BURNS = 8 * 20
private const val BURN_PERIOD = 20

/**
 * An item lying in the world: a stack anyone can pick up once its pickup
 * delay has run out. [position] is the middle of its bottom, and
 * [velocity] is in blocks a tick.
 */
class ItemEntity(val id: Long, stack: ItemStack, position: Vec3, velocity: Vec3, pickupDelay: Int) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    var stack = stack
        set(value) {
            field = value
            restacked = true
        }

    var position = position
        private set
    var velocity = velocity
        private set

    /** Ticks until it can be picked up. */
    var pickupDelay = pickupDelay
        private set

    var onGround = false
        private set

    /** Whether it moved in the last tick, so those who see it need to hear where it is now. */
    var moved = false
        private set

    /** Whether a piston or a command moved it this tick, which holds it up until the piston's done. */
    private var pushed = false

    /**
     * Whether a piston or a command moved it in the last tick, so those who
     * see it need to see it there at once, keeping up with the piston,
     * rather than have it glide there after.
     */
    var snapped = false
        private set

    /**
     * Whether its stack changed since the last tick began, by merging or
     * being partly picked up, so those who see it need to hear how many it
     * holds now.
     */
    var restacked = false
        internal set

    internal var age = 0

    /** How much more harm it can take before it's gone, from lava or fire. */
    private var health = ITEM_HEALTH

    /** How many more ticks it burns for, having touched lava or fire. */
    private var burning = 0

    /** Whether lava harmed it in the last tick, which fizzes. */
    var fizzed = false
        private set

    /**
     * Whether it can take in more items, or go into another stack: it's
     * landed, it isn't about to go, and its stack isn't full. Items in the
     * air pass each other by.
     */
    private val mergeable get() = onGround && age < ITEM_LIFETIME && stack.count < stack.item.maxStackSize

    /** Whether lava and fire leave it be: netherite, and ancient debris. */
    private val fireproof get() = "netherite" in stack.item.name || stack.item.name == "minecraft:ancient_debris"

    /**
     * Moves the item on a tick, as the game does: it falls, or floats up in
     * water or lava, which carry it along as they flow, and slows. Lava
     * harms it, with a fizz, and fire, and it burns on a while after,
     * unless it's in water, or fireproof. Returns whether it's still there:
     * one that's lain long enough, fallen out of the world, or burned is gone.
     */
    internal fun tick(world: FlatWorld): Boolean {
        age++
        fizzed = false
        if (pickupDelay > 0) pickupDelay--
        if (age >= ITEM_LIFETIME || position.y < MIN_Y - VOID_DEPTH) return false

        var (vx, vy, vz) = velocity.toDoubles()
        val water = world.liquidAround(Box.around(position), Liquid.WATER, vx, vz)
        val lava = world.liquidAround(Box.around(position), Liquid.LAVA, vx, vz)
        vx += water.push[0] + lava.push[0]
        vy += water.push[1] + lava.push[1]
        vz += water.push[2] + lava.push[2]
        val drag = when {
            water.depth > FLOATS_DEEPER_THAN -> WATER_DRAG
            lava.depth > FLOATS_DEEPER_THAN -> LAVA_DRAG
            else -> null
        }
        when {
            pushed -> {}
            drag != null -> {
                vx *= drag
                vz *= drag
                if (vy < RISE_LIMIT) vy += RISE
            }
            else -> vy -= GRAVITY
        }
        if (!burn(world, water.depth > 0, lava.depth > 0)) return false

        val start = position
        val travelled = world.move(Box.around(position), vx, vy, vz)
        onGround = vy < 0 && travelled.stoppedY
        // Hitting something stops the item that way.
        if (travelled.stoppedY) vy = 0.0
        if (travelled.stoppedX) vx = 0.0
        if (travelled.stoppedZ) vz = 0.0
        val friction = if (onGround) DRAG * world.frictionUnder(travelled.box) else DRAG
        velocity = Vec3((vx * friction).toFloat(), (vy * DRAG).toFloat(), (vz * friction).toFloat())
        position = travelled.box.bottom()
        moved = pushed || position != start
        snapped = pushed
        pushed = false
        return true
    }

    /**
     * Harms the item as the game does: [inLava], every tick, with a fizz,
     * and in fire, soul fire more, each setting it burning, which harms it once a second
     * after, but in lava, until it's out or [inWater] puts it out. Returns
     * whether it's still there.
     */
    private fun burn(world: FlatWorld, inWater: Boolean, inLava: Boolean): Boolean {
        if (fireproof) return true
        if (inLava) {
            burning = maxOf(burning, LAVA_BURNS)
            health -= LAVA_HARM
            fizzed = true
        }
        val fire = world.fireHarm(Box.around(position))
        if (fire > 0) {
            burning = maxOf(burning, FIRE_BURNS)
            health -= fire
        }
        if (inWater) burning = 0
        if (burning > 0) {
            if (burning % BURN_PERIOD == 0 && !inLava) health -= FIRE_HARM
            burning--
        }
        return health > 0
    }

    /**
     * Pushes it [by] along [axis], as a piston does, as far as the blocks in
     * its way let it, stopping it that way and holding it up for the tick,
     * so it keeps pace with the piston.
     */
    internal fun pushBy(world: FlatWorld, axis: Axis, by: Double) {
        position = world.pushed(position, axis, by)
        velocity = velocity.stoppedAlong(axis)
        pushed = true
    }

    /** Pushes it [by], as a wind charge's burst does, on top of how it was moving. */
    internal fun push(by: Vec3) {
        velocity = Vec3(velocity.x + by.x, velocity.y + by.y, velocity.z + by.z)
    }

    /** Puts it [at] a point, stopped, as a command does. */
    fun teleport(at: Vec3) {
        position = at
        velocity = Vec3(0f, 0f, 0f)
        pushed = true
    }

    /**
     * Once a second, merges this item with those of its kind close enough,
     * as the game does, until it goes into one of them: both must be on the
     * ground, and the side of one's box must come within [MERGE_REACH] of
     * the other's, at a height they share. Of two that merge, the smaller
     * stack goes into the larger, and into the other of two the same size.
     * They only merge when they fit in one stack. Returns the items that
     * went.
     */
    internal fun mergeWithNeighbours(world: FlatWorld): List<ItemEntity> {
        if (age % MERGE_PERIOD != 0 || !mergeable) return emptyList()
        val gone = mutableListOf<ItemEntity>()
        for (other in world.items) {
            if (other === this || !other.mergeable || !closeTo(other)) continue
            if (!other.stack.sameKindAs(stack) || other.stack.count + stack.count > stack.item.maxStackSize) continue
            if (other.stack.count < stack.count) {
                absorb(other)
                gone += other
            } else {
                other.absorb(this)
                gone += this
                break
            }
        }
        return gone
    }

    private fun closeTo(other: ItemEntity) =
        abs(other.position.x - position.x) < 2 * HALF_WIDTH + MERGE_REACH &&
            abs(other.position.z - position.z) < 2 * HALF_WIDTH + MERGE_REACH &&
            abs(other.position.y - position.y) < HEIGHT

    /** Takes in [other]'s items. The stack waits as long as either did to be picked up, and lasts as long as the newer. */
    private fun absorb(other: ItemEntity) {
        stack = stack.copy(count = stack.count + other.stack.count)
        pickupDelay = maxOf(pickupDelay, other.pickupDelay)
        age = minOf(age, other.age)
    }
}

/**
 * Drops [stacks] from the block at [pos], as a block breaking does: each
 * somewhere near the block's middle, popping up and out a little.
 */
fun FlatWorld.dropFromBlock(pos: BlockPos, stacks: List<ItemStack>) {
    for (stack in stacks) {
        fun jitter() = Random.nextDouble(-0.25, 0.25).toFloat()
        val at = Vec3(pos.x + 0.5f + jitter(), (pos.y + 0.5 - HEIGHT / 2).toFloat() + jitter(), pos.z + 0.5f + jitter())
        val velocity = Vec3(Random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, Random.nextDouble(-0.1, 0.1).toFloat())
        spawnItem(stack, at, velocity, DROPPED_PICKUP_DELAY)
    }
}

/**
 * Moves every item along a tick: they fall, slide and land on blocks, and
 * merge with items of their kind close by. One that's lain for five
 * minutes, or fallen out of the world, is gone.
 */
fun FlatWorld.tickItems(): List<Vec3> {
    // Before any item moves, since one may merge into another that has yet to.
    items.forEach { it.restacked = false }
    val fizzes = mutableListOf<Vec3>()
    for (item in items.toList()) {
        if (itemWith(item.id) == null) continue // Merged into another this tick
        val alive = item.tick(this)
        if (item.fizzed) fizzes += item.position
        if (!alive) {
            removeItem(item.id)
            continue
        }
        item.mergeWithNeighbours(this).forEach { removeItem(it.id) }
    }
    return fizzes
}

/** How deep a liquid reaches up an item, from its bottom, and the way it pushes the item, in blocks a tick. */
private class InLiquid(val depth: Double, val push: DoubleArray)

/**
 * How deep [liquid] reaches up [box], and how it pushes what's in it, as
 * the game has it: the way it flows in each block of it the box is in,
 * less where it's shallow, together, at the liquid's own strength, or a
 * little more for an item lying still, moving [vx] and [vz] across.
 */
private fun FlatWorld.liquidAround(box: Box, liquid: Liquid, vx: Double, vz: Double): InLiquid {
    val inner = Box(DoubleArray(3) { box.min[it] + 0.001 }, DoubleArray(3) { box.max[it] - 0.001 })
    var depth = 0.0
    val flow = DoubleArray(3)
    var flowing = 0
    for (x in floor(inner.min[0]).toInt() until ceil(inner.max[0]).toInt()) {
        for (y in floor(inner.min[1]).toInt() until ceil(inner.max[1]).toInt()) {
            for (z in floor(inner.min[2]).toInt() until ceil(inner.max[2]).toInt()) {
                if (y !in MIN_Y..MAX_Y) continue
                val pos = BlockPos(x, y, z)
                val here = liquidHere(pos)?.takeIf { it.liquid == liquid } ?: continue
                // Liquid with more of it above fills its block.
                val top = liquidTop(pos, here)
                if (top < inner.min[1]) continue
                depth = maxOf(depth, top - inner.min[1])
                val way = flowAt(pos, liquid, here.depth)
                val weight = if (depth < SHALLOW) depth else 1.0
                for (axis in 0..2) flow[axis] += way[axis] * weight
                flowing++
            }
        }
    }
    val length = sqrt(flow.sumOf { it * it })
    if (length == 0.0) return InLiquid(depth, DoubleArray(3))
    var push = DoubleArray(3) { flow[it] / length * if (liquid == Liquid.WATER) WATER_PUSH else LAVA_PUSH }
    if (abs(vx) < STILL && abs(vz) < STILL && sqrt(push.sumOf { it * it }) < LEAST_PUSH) push = DoubleArray(3) { flow[it] / length * LEAST_PUSH }
    return InLiquid(depth, push)
}

/**
 * The way [liquid] at [pos], [depth] steps from its source, flows, as the
 * game works it out: from it toward where beside it is lower, or empty,
 * with liquid lower still below, and falling liquid down a wall beside it.
 * Unit length, or none for still liquid.
 */
private fun FlatWorld.flowAt(pos: BlockPos, liquid: Liquid, depth: Int): DoubleArray {
    val own = liquidHeight(depth)
    var x = 0.0
    var z = 0.0
    for (side in AROUND) {
        val next = pos.side(side)
        val there = liquidHere(next)
        if (there != null && there.liquid != liquid) continue
        val beside = there?.let { liquidHeight(it.depth) } ?: 0.0
        val drop = when {
            beside > 0 -> own - beside
            stateAt(next)?.solidHeights() != null -> 0.0
            else -> liquidHere(next.side(Face.DOWN))?.takeIf { it.liquid == liquid }?.let { own - (liquidHeight(it.depth) - 8 / 9.0) } ?: 0.0
        }
        x += side.dx * drop
        z += side.dz * drop
    }
    var y = 0.0
    if (depth >= FALLING_DEPTH && AROUND.any { side -> listOf(pos.side(side), pos.side(side).side(Face.UP)).any { stateAt(it)?.hasFullFace(side.opposite) == true } }) {
        val across = sqrt(x * x + z * z)
        if (across > 0) {
            x /= across
            z /= across
        }
        y = -6.0
    }
    val length = sqrt(x * x + y * y + z * z)
    return if (length == 0.0) DoubleArray(3) else doubleArrayOf(x / length, y / length, z / length)
}

/** How much the fire [box] is in harms it a tick: soul fire more than fire, and none out of it. */
private fun FlatWorld.fireHarm(box: Box): Int {
    var harm = 0
    for (x in floor(box.min[0]).toInt()..floor(box.max[0] - TOUCHING).toInt()) {
        for (y in floor(box.min[1]).toInt()..floor(box.max[1] - TOUCHING).toInt()) {
            for (z in floor(box.min[2]).toInt()..floor(box.max[2] - TOUCHING).toInt()) {
                if (y !in MIN_Y..MAX_Y) continue
                val state = stateAt(BlockPos(x, y, z)) ?: continue
                if (state.isFire) harm = maxOf(harm, if (state.name == SOUL_FIRE) SOUL_FIRE_HARM else FIRE_HARM)
            }
        }
    }
    return harm
}

private fun Vec3.toDoubles() = Triple(x.toDouble(), y.toDouble(), z.toDouble())
