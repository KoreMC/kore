package org.koremc.entity

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * How a mob moves, as Basalt ports the game's movement pipeline: each tick
 * it jumps if it was asked to, works out how it travels (on the ground, in
 * the air, in water or in lava) and how fast, adds what it wants to walk
 * to its velocity, and sweeps its box through the blocks' collision boxes,
 * stepping up what's low enough; then drag, gravity and friction take
 * their share of what's left for the next tick.
 *
 * Numbers are floats throughout, as the game keeps them, so a mob falls
 * and walks exactly as far as it does there.
 */

/** How much speed a block's friction leaves something sliding over air: 0.6 × 0.91. */
internal const val AIR_FRICTION = 0.546_000_06f
private const val BLOCK_FRICTION_SCALE = 0.91f
/** The float epsilon the game compares moves with. */
internal const val EPS = 1.1920929e-7f
private const val MAX_MOVE = 16f
/** The share of its input a mob keeps from one tick to the next. */
private const val INPUT_DECAY = 0.98f
private val LAVA_SHRINK = floatArrayOf(0.1f, 0.4f, 0.1f)
private val WATER_SHRINK = floatArrayOf(0.001f, 0.001f, 0.001f)
private const val CLIP_EPS = 1e-6f
/** How deep into a block a mob may be before the sweep stops pushing it out and lets it through. */
private const val DEPENETRATION_EPS = 1f
private const val AUTO_CLIMB_SPEED = 0.2f
internal const val WATER_DRAG = 0.8f
private const val LIQUID_GRAVITY = -0.02f
private const val AIR_GRAVITY = -0.08f
private const val GRAVITY_DRAG = 0.98f
private const val UNIFORM_AIR_DRAG = 0.91f
private const val CLIMB_OUT_SPEED = 0.3f
private const val LIQUID_JUMP = 0.04f
private const val WEAK_LIQUID_JUMP = 0.028f
private const val LOW_JUMP_FACTOR = 0.6f
internal const val GROUND_JUMP = 0.42f
private const val VARIANT_JUMP = 0.1f
private const val JUMP_DELAY = 10
/** The share of a falling chicken's or parrot's speed its wings take. */
private const val WING_FLAP_DRAG = 0.399_999_98f
/** A climber falls no faster than this. */
private const val CLIMB_FALL = -0.2f

private const val DEPENETRATED_ONCE = 2
private const val DEPENETRATED_TWICE = 4
private const val DEPENETRATE_TOWARD = 0x10
private const val DEPENETRATION_KEEP = 0x19

/** The share left after a loss, between none and all. */
private fun keep(loss: Float) = if (loss < 0f) 1f else 1f - min(loss, 1f)

/** How a mob is travelling this tick. */
enum class Travel { GROUND, AIR, WATER, LAVA }

/**
 * A mob's body as it moves through the world: where it is, which way it
 * faces, how fast it goes, and what the movement pipeline keeps from tick
 * to tick. Its [traits] say how its body moves; its [controls] and [nav]
 * steer it.
 *
 * [kind] is the identifier the game runs it as, which picks a few things
 * no component says, like a chicken's flapping wings.
 */
class Mover(traits: Traits, x: Float, y: Float, z: Float, val kind: String = "") {
    var traits: Traits = traits
        set(value) {
            field = value
            nav.takeUp(value.pathing)
        }

    val position = floatArrayOf(x, y, z)
    val velocity = FloatArray(3)
    var yaw = 0f
    var headYaw = 0f
    var bodyYaw = 0f
    var pitch = 0f
    var onGround = false
    var inWater = false
    var touchingWater = false
    var headInWater = false
    var inLava = false
    /** How far it has fallen since it last stood on something. */
    var fall = 0f
    /** Its own movement speed, drawn from its definition's range; the definition's without one. */
    var ownSpeed: Float? = null
    /** A goal keeps it from sinking in liquids. */
    var noSink = false

    /** What it wants to walk: sideways, up and forwards. */
    val input = FloatArray(3)
    var jumping = false
    /** The next jump in a liquid is the weaker one, as a goal floating it asks. */
    var weakJump = false
    internal var noJumpDelay = 0
    var travel = Travel.GROUND
        private set
    private var liquid = false
    internal val prePosition = floatArrayOf(x, y, z)
    /** The travel speed its last move took. */
    var travelSpeed = 0f
        private set
    private var friction = 1f
    private var autoClimb = false
    private var depenetration = 0
    private val delta = FloatArray(3)
    private var done = FloatArray(3)
    /** It bumped into something sideways this tick, along x and z. */
    val horizontal = BooleanArray(2)
    /** It bumped into something up or down this tick. */
    var vertical = false
        private set
    /** It climbs walls, as the climbing navigation has it while it bumps one. */
    var wallClimbing = false
    /** No drag or friction while it flies, as a jump to a block has it. */
    var discardFriction = false
    /** A push waiting for the next move. */
    val impulse = FloatArray(3)
    private var nearUnloaded = false
    /** The last move stepped up. */
    var autoStepped = false
        private set
    private var step = 0f
    private var landed: Float? = null
    private val shapes = ArrayList<Bounds>()
    private val low = ArrayList<Bounds>()
    private val clip = Clip()

    val controls = Controls()
    val nav = Navigation(traits.pathing)

    /** Where its eyes are up its box, and where it breathes from: up its box by a share of its height and forward by one of its width. */
    private val eyeShare = 0.9f
    internal val breath: FloatArray = breathOf(kind)
    private val wingFlap = kind == "minecraft:chicken" || kind == "minecraft:parrot"
    /** Whether its head turns all the way round its body, as a shulker's does from its shell, which never turns. */
    internal val freeHead = kind == "minecraft:shulker"
    /** The way it faces to shoot: a shulker's head, as its body never turns, else its body's turn. */
    internal val facing get() = if (freeHead) headYaw else yaw

    val width get() = traits.scaledWidth * (boxScale ?: 1f)
    val height get() = traits.scaledHeight * (boxScale ?: 1f)

    /** What `jump_to_block` shrinks its box by while it leaps, or null for its own size. */
    var boxScale: Float? = null
        private set

    /** Shrinks its box by [scale] for a leap, or back to its own size for null, keeping its middle where it was. */
    fun jumpBox(scale: Float?) {
        val before = height
        boxScale = scale
        position[1] += (before - height) * 0.5f
    }

    /** It bumped into something sideways this tick. */
    val bumped get() = horizontal[0] || horizontal[1]

    /** Its movement attribute, at least 0, by [speedScale]. */
    fun speed() = max(0f, ownSpeed ?: traits.body.movement) * speedScale

    /** What a boost multiplies its movement by: 1 when it isn't boosting. */
    var speedScale = 1f

    /**
     * The speed setting a mob steered by its rider's control item travels by
     * on the ground this tick, its movement's base, not the boosted value.
     * Taken by the move.
     */
    var steerGround: Float? = null

    /** The speed a rider's keys steer it at off the ground this tick, a tenth of its ground speed. */
    var steerAir: Float? = null

    /** Gravity as it is now: the flying navigation turns it off while it follows a path, hovering and the float navigation for good. */
    fun hasGravity() = weighs() && !nav.lifted && nav.kind != NavKind.FLOAT

    /** The HasGravity actor flag: gravity not turned off, which a floating navigation leaves on. */
    fun gravityFlag() = weighs() && !nav.lifted

    /** Its physics gives it gravity, and it isn't hovering. */
    fun weighs() = traits.gravity && !controls.hovering

    /** The float navigation slows it up and down as it does sideways. */
    fun floats() = nav.kind == NavKind.FLOAT

    /** Its collision box where it stands. */
    fun bounds(): Bounds {
        val half = width / 2f
        return floatArrayOf(position[0] - half, position[1], position[2] - half, position[0] + half, position[1] + height, position[2] + half)
    }

    fun eye() = floatArrayOf(position[0], position[1] + height * eyeShare, position[2])

    /** Where its last move took it from where it was. */
    fun lastMove() = FloatArray(3) { position[it] - prePosition[it] }

    /** Put somewhere by a teleport: it has made no move from there yet. */
    fun teleport(x: Float, y: Float, z: Float) {
        position[0] = x; position[1] = y; position[2] = z
        position.copyInto(prePosition)
        velocity.fill(0f)
    }

    private fun feetBlock() = intArrayOf(floorOf(position[0]), floorOf(position[1]), floorOf(position[2]))

    /** The block under its box, whose friction counts. */
    private fun groundBlock() = intArrayOf(floorOf(position[0]), floorOf(position[1] - 0.1f), floorOf(position[2]))

    private fun Terrain.at(p: IntArray) = block(p[0], p[1], p[2])

    /**
     * Whether it is in water, as the game senses it: any water in its box
     * shrunk 0.4 from top and bottom; and whether its eyes are under it.
     */
    fun senseWater(terrain: Terrain) {
        val b = bounds()
        val inner = shrink(floatArrayOf(b[0], b[1] + 0.4f, b[2], b[3], b[4] - 0.4f, b[5]), WATER_SHRINK)
        inWater = containsFluid(terrain, inner, Fluid.WATER)
        touchingWater = waterAbove(terrain, shrink(b, WATER_SHRINK))
        val eye = eye()
        val top = headWaterTop(terrain, floorOf(eye[0]), floorOf(eye[1]), floorOf(eye[2]))
        headInWater = top != null && top > eye[1]
        inLava = touchesLava(terrain)
    }

    /**
     * One tick of moving, in the game's order: it senses the water it's in,
     * its navigation and move control steer it, its head turns, it moves,
     * and its body turns under its head. The distance it fell, if it landed.
     */
    fun tick(terrain: Terrain): Float? {
        senseWater(terrain)
        navTick(terrain)
        moveControl()
        lookControl()
        val landed = physics(terrain)
        bodyControl()
        return landed
    }

    /** Whether lava touches its shrunk box. */
    fun touchesLava(terrain: Terrain) = containsFluid(terrain, shrink(bounds(), LAVA_SHRINK), Fluid.LAVA)

    /**
     * One movement tick, in the game's order: the jump, then the move.
     * The distance it fell, if it landed this tick, for fall damage.
     */
    fun physics(terrain: Terrain): Float? {
        val wasFalling = velocity[1] + impulse[1] < 0f
        for (axis in 0..2) input[axis] *= INPUT_DECAY
        if (jumping) {
            noJumpDelay = max(noJumpDelay - 1, 0)
            jump(terrain)
        } else {
            noJumpDelay = 0
        }
        jumping = false
        for (axis in 0..2) velocity[axis] += impulse[axis]
        impulse.fill(0f)
        delta.fill(0f)
        senseTravel(terrain)
        setTravelSpeed(terrain)
        steerGround = null
        steerAir = null
        travelMove(terrain)
        position.copyInto(prePosition)
        for (axis in 0..2) delta[axis] += velocity[axis]
        moveCollide(terrain)
        // A floating mob that keeps gravity leaves the ground on its first tick.
        if (floats() && traits.gravity) onGround = false
        fallDistance()
        afterMove(terrain)
        // A chicken or a parrot off the ground and already falling keeps only part of its new speed down: its wings slow it.
        if (wingFlap && !onGround && !inWater && wasFalling) velocity[1] *= keep(WING_FLAP_DRAG * traits.body.airDrag)
        return landed.also { landed = null }
    }

    /** Water, lava, the air when off the ground, else the ground. */
    private fun senseTravel(terrain: Terrain) {
        val lava = !inWater && touchesLava(terrain)
        liquid = inWater || lava
        travel = when {
            inWater -> Travel.WATER
            lava -> Travel.LAVA
            !onGround -> Travel.AIR
            else -> Travel.GROUND
        }
    }

    /** The friction of the block under its box. */
    private fun groundFriction(terrain: Terrain): Float {
        val block = terrain.at(groundBlock()) ?: return AIR_FRICTION
        if (block.isAir) return AIR_FRICTION
        val friction = block.friction * BLOCK_FRICTION_SCALE
        return if (friction == 0f) AIR_FRICTION else friction
    }

    /** The travel speeds: on the ground cubed by how slippery it is, in the air, in water and in lava. */
    private fun setTravelSpeed(terrain: Terrain) {
        val body = traits.body
        travelSpeed = when (travel) {
            Travel.GROUND -> {
                val k = AIR_FRICTION / groundFriction(terrain)
                (controls.walkSpeed ?: steerGround ?: speed()) * k * k * k
            }
            Travel.AIR -> steerAir ?: body.flying
            Travel.WATER -> body.underwater
            Travel.LAVA -> body.lava
        }
    }

    /** Adds its input, turned to the way it faces, to its velocity. */
    private fun moveRelative() {
        val (x, y, z) = Triple(input[0], input[1], input[2])
        val l2 = z * z + (x * x + y * y)
        if (l2 < 0.0001f) return
        val k = travelSpeed / max(sqrt(l2), 1f)
        val (mx, my, mz) = Triple(x * k, y * k, z * k)
        val angle = yaw * 0.017_453_292f
        val (s, c) = sin(angle) to cos(angle)
        velocity[0] += mx * c - mz * s
        velocity[1] += my
        velocity[2] += mz * c + mx * s
    }

    /** Wall climbers always climb; climbers when on a climbable block. */
    private fun climbing(terrain: Terrain) = wallClimbing || traits.body.canClimb && terrain.at(feetBlock())?.climbable == true

    private fun travelMove(terrain: Terrain) {
        moveRelative()
        if (travel == Travel.WATER || travel == Travel.LAVA) return
        friction = 1f
        if (onGround) friction = terrain.at(groundBlock())?.takeUnless { it.isAir }?.friction ?: BlockFacts.DEFAULT_BLOCK_FRICTION
        if (climbing(terrain)) {
            // Climbing slows a fall.
            fall = 0f
            velocity[1] = max(velocity[1], CLIMB_FALL)
        }
    }

    /** The region the move gathers collision boxes from: the swept box, the step regions, and the box with 0.2 below and 0.08 above. */
    private fun fetchRegion(b: Bounds): Bounds {
        val swept = expand(b, delta)
        val up = expand(expand(b, floatArrayOf(0f, step, 0f)), floatArrayOf(delta[0], step + delta[1], delta[2]))
        val down = expand(offset(b, floatArrayOf(0f, -step * 1.01f, 0f)), delta)
        val tall = b.copyOf()
        tall[1] += -0.2f - abs(delta[1])
        tall[4] += 0.08f
        return union(union(union(swept, up), down), tall)
    }

    /** The move: clamped, swept through the blocks, and stepped up what's low enough. */
    private fun moveCollide(terrain: Terrain) {
        val l2 = delta[2] * delta[2] + (delta[0] * delta[0] + delta[1] * delta[1])
        if (l2 > MAX_MOVE * MAX_MOVE) {
            val l = sqrt(l2)
            for (axis in 0..2) delta[axis] = delta[axis] / l * MAX_MOVE
        }
        val start = bounds()
        step = maxAutoStep(terrain)
        // Without collision it goes through blocks.
        if (!traits.collision) {
            autoStepped = false
            return finalize(delta.copyOf(), delta.copyOf(), offset(start, delta))
        }
        nearUnloaded = collisionBoxes(terrain, fetchRegion(start), shapes)
        val eps = if (depenetration and (1 or DEPENETRATED_TWICE or DEPENETRATE_TOWARD) == 0) DEPENETRATION_EPS else 0f
        val wanted = delta.copyOf()
        val steps = arrayOf(floatArrayOf(0f, wanted[1], 0f), floatArrayOf(wanted[0], 0f, 0f), floatArrayOf(0f, 0f, wanted[2]))
        var swept = sweep(start, steps, shapes, eps)
        depenetration = if (traits.pushTowardsClosestSpace) depenetration or DEPENETRATE_TOWARD else depenetration and DEPENETRATE_TOWARD.inv()
        depenetration = when {
            swept.depth < CLIP_EPS -> depenetration and DEPENETRATION_KEEP
            depenetration and DEPENETRATED_ONCE == 0 -> depenetration or DEPENETRATED_ONCE
            else -> depenetration or DEPENETRATED_TWICE
        }
        autoStepped = false
        if (autoStepWanted(wanted, swept.total)) swept = autoStep(start, wanted, swept, eps)
        finalize(wanted, swept.total, swept.box)
    }

    /** A mob blocked sideways steps up when on the ground or landing. */
    private fun autoStepWanted(wanted: FloatArray, done: FloatArray): Boolean {
        if (step <= 0f || wanted[0] == done[0] && wanted[2] == done[2]) return false
        return done[1] != wanted[1] && wanted[1] < 0f || onGround
    }

    /** Up by the step and across, then back down; kept when it ends clear and goes further sideways than the plain move. */
    private fun autoStep(start: Bounds, wanted: FloatArray, plain: Sweep, eps: Float): Sweep {
        low.clear()
        shapes.filterTo(low) { it[1] < start[4] }
        val raised = sweep(start, arrayOf(floatArrayOf(0f, step, 0f), floatArrayOf(wanted[0], 0f, 0f), floatArrayOf(0f, 0f, wanted[2])), low, eps)
        val lowered = sweep(raised.box, arrayOf(floatArrayOf(0f, -raised.total[1], 0f)), low, eps)
        if (shapes.any { overlaps(lowered.box, it) }) return plain
        val total = FloatArray(3) { raised.total[it] + lowered.total[it] }
        val done = plain.total
        if (total[0] * total[0] + total[2] * total[2] <= done[0] * done[0] + done[2] * done[2]) return plain
        autoStepped = true
        return Sweep(total, 0f, lowered.box)
    }

    /** Whether a collision box of the last move tops out where [b] starts, under it. */
    private fun standsOn(b: Bounds) = shapes.any { shape ->
        abs(shape[4] - b[1]) <= EPS && b[0] < shape[3] && shape[0] < b[3] && b[2] < shape[5] && shape[2] < b[5]
    }

    /** Where the move left it, what it bumped into, and the velocity it lost to that. */
    private fun finalize(wanted: FloatArray, done: FloatArray, moved: Bounds) {
        position[0] = (moved[0] + moved[3]) * 0.5f
        position[1] = moved[1]
        position[2] = (moved[2] + moved[5]) * 0.5f
        horizontal[0] = abs(done[0] - wanted[0]) > EPS
        horizontal[1] = abs(wanted[2] - done[2]) > EPS
        val vertical = abs(wanted[1] - done[1]) > EPS
        this.vertical = vertical
        val was = onGround
        // Through a move neither up nor down a mob without gravity keeps the ground, and one with it only while it stands on something.
        onGround = if (!traits.collision) was else {
            val still = was && !vertical && wanted[1] == 0f
            vertical && wanted[1] < 0f || still && (!traits.gravity || standsOn(moved))
        }
        // Shapes gathered near an unloaded chunk don't stop it sideways.
        if (horizontal[0] && !nearUnloaded) velocity[0] = 0f
        if (horizontal[1] && !nearUnloaded) velocity[2] = 0f
        if (vertical) velocity[1] = 0f
        this.done = done
    }

    /** The fall it has made, and what it landed from. */
    private fun fallDistance() {
        landed = null
        when {
            inWater -> fall = 0f
            onGround -> {
                if (fall > 0f) landed = fall
                fall = 0f
            }
            done[1] < 0f -> fall -= done[1]
            else -> fall = 0f
        }
    }

    /** What comes after the move: climbing a wall it bumped, the drag of water and lava, gravity, the air's drag, and friction. */
    private fun afterMove(terrain: Terrain) {
        autoClimb = false
        val walking = travel == Travel.GROUND || travel == Travel.AIR
        if (bumped && walking && climbing(terrain)) {
            velocity[1] = AUTO_CLIMB_SPEED
            autoClimb = true
        }
        when (travel) {
            Travel.WATER -> scale(velocity, traits.body.waterDrag ?: WATER_DRAG)
            // Lava halves the speed of a mob that doesn't walk in it.
            Travel.LAVA -> if (!traits.pathing.has(PathFlags.WALK_IN_LAVA)) scale(velocity, 0.5f)
            else -> {}
        }
        if (!autoClimb) gravity(terrain)
        if (walking && !discardFriction) {
            val body = traits.body
            val drag = if (body.uniformAirDrag) UNIFORM_AIR_DRAG else if (hasGravity()) GRAVITY_DRAG else null
            if (drag != null && !autoClimb) velocity[1] *= keep((1f - drag) * body.airDrag)
            friction()
        }
        if (liquid && bumped) climbOutOfLiquid(terrain)
    }

    /** 0.08 a tick on land and in the air; 0.02 in liquids, which a mob that doesn't sink floats in where it's wholly under. */
    private fun gravity(terrain: Terrain) {
        if (!hasGravity()) return
        when (travel) {
            Travel.GROUND, Travel.AIR -> velocity[1] += AIR_GRAVITY
            Travel.WATER, Travel.LAVA -> {
                if (!traits.body.sinks || noSink) {
                    val h = height * 0.5f
                    val (x, y, z) = Triple(floorOf(position[0]), position[1], floorOf(position[2]))
                    val top = terrain.block(x, floorOf(y + h), z)?.isAir == false
                    val bottom = terrain.block(x, floorOf(y - h), z)?.isAir == false
                    if (top && bottom) return
                }
                velocity[1] += LIQUID_GRAVITY
            }
        }
    }

    /** The friction of the ground, or of the air, slowing it sideways. */
    private fun friction() {
        val f = friction
        val body = traits.body
        val h = when {
            body.legacyFriction -> BLOCK_FRICTION_SCALE * (f * body.friction)
            travel == Travel.GROUND -> keep((1f - f) * body.friction) * keep(0.089_999_974f * body.airDrag)
            else -> keep((1f - f) * body.airDrag) * keep(0.089_999_974f * body.airDrag)
        }
        // A tiny speed is multiplied by 0, keeping its sign, as the game does.
        fun damp(v: Float) = if (abs(v) <= EPS) v * 0f else v * h
        velocity[0] = damp(velocity[0])
        velocity[2] = damp(velocity[2])
        if (floats()) velocity[1] = damp(velocity[1])
    }

    /** A mob in a liquid pressing against a bank lifts out when the space above is clear. */
    private fun climbOutOfLiquid(terrain: Terrain) {
        val lift = floatArrayOf(velocity[0], velocity[1] + 0.6f - position[1] + prePosition[1], velocity[2])
        val lifted = offset(bounds(), lift)
        if (containsFluid(terrain, lifted, Fluid.WATER) || containsFluid(terrain, lifted, Fluid.LAVA)) return
        collisionBoxes(terrain, lifted, shapes)
        if (shapes.none { overlaps(it, lifted) }) velocity[1] = CLIMB_OUT_SPEED
    }

    /** In a liquid it pushes up a little; on the ground it jumps, at most every ten ticks. */
    private fun jump(terrain: Terrain) {
        if (inWater || touchesLava(terrain)) {
            velocity[1] += if (weakJump) WEAK_LIQUID_JUMP else LIQUID_JUMP
            weakJump = false
            return
        }
        if (onGround && noJumpDelay == 0) {
            noJumpDelay = JUMP_DELAY
            val factor = jumpMultiplier(terrain)
            // A magma cube jumps higher the bigger it is; a slime, whatever its size, jumps as any mob does (as BDS shows).
            val variant = if (kind.removePrefix("minecraft:") == "slime") 0f else (traits.variant ?: 0).toFloat()
            velocity[1] = factor * (VARIANT_JUMP * variant + GROUND_JUMP)
        }
    }

    /** How high it jumps off the ground, weaker off honey. */
    fun jumpPower(terrain: Terrain) = jumpMultiplier(terrain) * GROUND_JUMP

    /** Weaker off honey at its feet, or just below them when its feet are on a block's edge. */
    private fun jumpMultiplier(terrain: Terrain) = if (onHoney(terrain)) LOW_JUMP_FACTOR else 1f

    private fun onHoney(terrain: Terrain): Boolean {
        val feet = feetBlock()
        val edge = feet[1].toFloat() >= position[1]
        return terrain.at(feet)?.honey == true || edge && terrain.block(feet[0], feet[1] - 1, feet[2])?.honey == true
    }

    /** The step up for this move: less on honey. */
    private fun maxAutoStep(terrain: Terrain) = if (onGround && onHoney(terrain)) traits.body.stepJumpPrevented else traits.body.step

    companion object {
        /** Where a kind breathes from, up its box by a share of its height and forward by one of its width. */
        fun breathOf(kind: String): FloatArray = when (kind.removePrefix("minecraft:")) {
            "cow", "chicken", "pig", "sheep", "wolf", "rabbit", "ocelot", "cat", "llama", "trader_llama", "polar_bear", "panda", "bee", "goat",
            "camel", "camel_husk", "sniffer", "horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "fox", "frog", "axolotl", "mooshroom",
            "strider", "parrot", "turtle", "villager", "villager_v2", "creaking" -> floatArrayOf(0.85f, 0f)
            "armadillo" -> floatArrayOf(0.84f, 0f)
            "happy_ghast" -> floatArrayOf(0.2f, 0.45f)
            "breeze" -> floatArrayOf(0.76f, 0f)
            "pufferfish" -> floatArrayOf(0.5f, 0f)
            "ender_dragon" -> floatArrayOf(0.25f, 0f)
            "ghast" -> floatArrayOf(0.2f, 0.5f)
            "nautilus" -> floatArrayOf(0.2f, -0.5f)
            else -> floatArrayOf(0.9f, 0f)
        }
    }
}

/** What one sweep came to: how far it went, how deep into blocks it found itself, and the box where it ended. */
internal class Sweep(val total: FloatArray, val depth: Float, val box: Bounds)

/** What one clip found: the push-out depth when the boxes overlap, and the move with the shape ignored and applied. */
private class Clip {
    var depth = 0f
    val free = FloatArray(3)
    val clipped = FloatArray(3)
}

private fun scale(v: FloatArray, k: Float) {
    for (axis in v.indices) v[axis] *= k
}

internal fun offset(b: Bounds, v: FloatArray) = floatArrayOf(b[0] + v[0], b[1] + v[1], b[2] + v[2], b[3] + v[0], b[4] + v[1], b[5] + v[2])

/** Grows a box towards a move on each axis. */
private fun expand(b: Bounds, v: FloatArray): Bounds {
    val out = b.copyOf()
    for (axis in 0..2) if (v[axis] < 0f) out[axis] += v[axis] else out[axis + 3] += v[axis]
    return out
}

private fun union(a: Bounds, b: Bounds) = floatArrayOf(min(a[0], b[0]), min(a[1], b[1]), min(a[2], b[2]), max(a[3], b[3]), max(a[4], b[4]), max(a[5], b[5]))

internal fun overlaps(a: Bounds, b: Bounds) = (0..2).all { a[it] < b[it + 3] && b[it] < a[it + 3] }

/** Each side moves in by [d]; an axis turned inside out collapses to its middle. */
internal fun shrink(b: Bounds, d: FloatArray): Bounds {
    val out = b.copyOf()
    for (axis in 0..2) {
        val (low, high) = b[axis] + d[axis] to b[axis + 3] - d[axis]
        if (low > high) {
            val middle = (b[axis] + b[axis + 3]) * 0.5f
            out[axis] = middle; out[axis + 3] = middle
        } else {
            out[axis] = low; out[axis + 3] = high
        }
    }
    return out
}

/**
 * The game's swept box test of a moving box against a shape: apart on
 * exactly one axis, the move along it stops at contact; overlapping, it's
 * pushed out along the shallowest axis.
 */
private fun clip(s: Bounds, moving: Bounds, v: FloatArray, out: Clip) {
    out.depth = 0f
    v.copyInto(out.free)
    v.copyInto(out.clipped)
    if (s[0] >= s[3] || s[1] >= s[4] || s[2] >= s[5]) return
    val pen = FloatArray(3)
    val dir = FloatArray(3)
    var gapLength = 0f
    var gapDir = 0f
    var apart = -1
    for (axis in 0..2) {
        var up = s[axis + 3] - moving[axis]
        var down = moving[axis + 3] - s[axis]
        if (abs(up) <= CLIP_EPS) up = 0f
        if (abs(down) <= CLIP_EPS) down = 0f
        up = max(up, 0f)
        down = max(down, 0f)
        if (down == 0f || up == 0f) {
            if (apart >= 0) return
            if (down == 0f) {
                gapLength = moving[axis + 3] - s[axis]; gapDir = -1f
            } else {
                gapLength = s[axis + 3] - moving[axis]; gapDir = 1f
            }
            apart = axis
        } else {
            pen[axis] = min(down, up)
            dir[axis] = if (up > down) -1f else 1f
        }
    }
    if (apart >= 0) {
        val g = if (abs(gapLength) <= CLIP_EPS) 0f else gapLength
        if (g - v[apart] * gapDir > 0f) {
            out.free[apart] = gapDir * g
            out.clipped[apart] = gapDir * g
        }
        return
    }
    out.depth = min(pen[2], min(pen[1], min(pen[0], Float.MAX_VALUE)))
    val first = if (pen[0] > pen[1]) 1 else 0
    val axis = if (pen[first] <= pen[2]) first else 2
    val current = v[axis]
    val push = pen[axis] * dir[axis]
    out.clipped[axis] = if (push <= 0f) min(push, current) else max(push, current)
}

/** Each step clipped against every shape, last to first, a shape sunk into deeper than [eps] ignored. */
private fun sweep(start: Bounds, steps: Array<FloatArray>, shapes: List<Bounds>, eps: Float): Sweep {
    var moving = start
    val total = FloatArray(3)
    var depth = 0f
    val clip = Clip()
    for (step in steps) {
        var v = step.copyOf()
        for (i in shapes.indices.reversed()) {
            clip(shapes[i], moving, v, clip)
            v = (if (eps < clip.depth) clip.free else clip.clipped).copyOf()
            depth += clip.depth
        }
        for (axis in 0..2) total[axis] += v[axis]
        moving = offset(moving, v)
    }
    return Sweep(total, depth, moving)
}

/** The collision boxes of the blocks touching a region, into [out]. A block not loaded is a full block; the answer is whether one was. */
internal fun collisionBoxes(terrain: Terrain, region: Bounds, out: MutableList<Bounds>): Boolean {
    out.clear()
    var unloaded = false
    for (x in floorOf(region[0])..floorOf(region[3])) for (z in floorOf(region[2])..floorOf(region[5])) for (y in floorOf(region[1])..floorOf(region[4])) {
        if (y < terrain.bottom || y >= terrain.top) continue
        val block = terrain.block(x, y, z)
        if (block == null) unloaded = true
        for (shape in (block ?: BlockFacts.UNLOADED).shape) {
            val placed = floatArrayOf(x + shape[0], y + shape[1], z + shape[2], x + shape[3], y + shape[4], z + shape[5])
            if ((0..2).all { placed[it] <= region[it + 3] && region[it] <= placed[it + 3] }) out.add(placed)
        }
    }
    return unloaded
}

/** Whether any block's collision box cuts into a box; a block not loaded does. */
fun collides(terrain: Terrain, b: Bounds): Boolean {
    val shapes = ArrayList<Bounds>()
    collisionBoxes(terrain, b, shapes)
    return shapes.any { overlaps(it, b) }
}

/** Whether a liquid is in any block a box touches. */
internal fun containsFluid(terrain: Terrain, b: Bounds, fluid: Fluid): Boolean {
    for (x in floorOf(b[0])..floorOf(b[3])) for (y in floorOf(b[1])..floorOf(b[4])) for (z in floorOf(b[2])..floorOf(b[5])) {
        if (terrain.depthOf(x, y, z, fluid) != null) return true
    }
    return false
}

/** Where a liquid's top is in its block: the whole block under more of it, else lower as it thins from its source's eight ninths. */
internal fun liquidTop(terrain: Terrain, x: Int, y: Int, z: Int, fluid: Fluid): Float? {
    val depth = terrain.depthOf(x, y, z, fluid) ?: return null
    val covered = terrain.depthOf(x, y + 1, z, fluid) != null
    val height = if (covered || depth >= 8) 1f else 1f - (depth + 1f) / 9f
    return y + height
}

/** Where water in a block ends for a head in it: a source fills the block, and each depth takes a ninth off the top. */
private fun headWaterTop(terrain: Terrain, x: Int, y: Int, z: Int): Float? {
    val depth = terrain.depthOf(x, y, z, Fluid.WATER) ?: return null
    return y + if (depth >= 8) 1f else 1f - depth / 9f
}

/** Whether water reaches above the bottom of a box in any block it touches. */
private fun waterAbove(terrain: Terrain, b: Bounds): Boolean {
    for (x in floorOf(b[0])..floorOf(b[3])) for (y in floorOf(b[1])..floorOf(b[4])) for (z in floorOf(b[2])..floorOf(b[5])) {
        val top = liquidTop(terrain, x, y, z, Fluid.WATER)
        if (top != null && top > b[1]) return true
    }
    return false
}
