package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.sin

/*
 * The phantom's goals, after Basalt's port of the game's 1.26.60:
 * `circle_around_anchor` glides round a point high over its target or the
 * ground, and `swoop_attack` now and then dives at the target and bites.
 */

private const val RAD_PER_DEG = 0.017_453_292f
private const val SIN_SCALE = 10_430.378f
private const val SIN_QUARTER = 16_384f
/** The sea level the anchor stays above. */
private const val SEA_LEVEL = 62

/** The game's table sine, by its 16-bit index. */
private fun tableSin(i: Int): Float = sin((i and 0xFFFF) * Math.PI * 2.0 / 65536.0).toFloat()

private fun lerp(cx: GoalContext, range: Pair<Float, Float>): Float {
    val (low, high) = range
    return if (high - low > 0f) low + (high - low) * cx.random.nextFloat() else low
}

/** One above the column's highest block that isn't air, or the world's floor. */
internal fun heightAt(terrain: Terrain, x: Int, z: Int): Int {
    for (y in terrain.top - 1 downTo terrain.bottom) {
        val block = terrain.block(x, y, z)
        if (block != null && block.name != "minecraft:air") return y + 1
    }
    return terrain.bottom
}

/** `behavior.circle_around_anchor` (CircleAroundAnchorGoal). */
class CircleAroundAnchorGoal(v: JsonElement?) : Goal(MOVE) {
    private val radiusChange = v.at("radius_change").float(1f)
    private val radiusChance = v.at("radius_adjustment_chance").float(0.004f)
    private val heightChance = v.at("height_adjustment_chance").float(0.002857f)
    private val goalRadius = v.at("goal_radius").float(0.25f)
    private val speed = v.at("speed_multiplier").float(1f)
    private val angleChange = v.at("angle_change").float(15f)
    private val radiusRange = v.at("radius_range").range(5f to 15f)
    private val heightOffset = v.at("height_offset_range").range(0f to 0f)
    private val heightAbove = v.at("height_above_target_range").range(0f to 0f)
    private var dir = 1f
    private var angle = 0f
    private var height = 0f
    private var radius = 0f
    private var anchor = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext) = true
    override fun canContinue(mob: GoalMob, cx: GoalContext) = true

    private fun aboveTarget(target: FloatArray, cx: GoalContext) {
        val (low, high) = heightAbove
        var y = target[1] + low
        if (high - low > 0f) y = target[1] + low + (high - low) * cx.random.nextFloat()
        if (SEA_LEVEL.toFloat() >= y) y = (SEA_LEVEL + 1).toFloat()
        anchor = floatArrayOf(target[0], y, target[2])
    }

    private fun aboveGround(mob: GoalMob, cx: GoalContext) {
        val above = lerp(cx, heightAbove)
        val p = mob.mover.position
        val x = floorOf(p[0])
        val z = floorOf(p[2])
        val y = maxOf(heightAt(cx.terrain, x, z) + maxOf(above, 0f).toInt(), SEA_LEVEL + 1)
        anchor = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())
    }

    private fun next(mob: GoalMob) {
        angle += dir * angleChange * RAD_PER_DEG
        val a = angle * SIN_SCALE
        val point = floatArrayOf(
            tableSin((a + SIN_QUARTER).toInt()) * radius + anchor[0],
            height + anchor[1],
            radius * tableSin(a.toInt()) + anchor[2],
        )
        mob.mover.setWanted(point, speed)
    }

    private fun target(mob: GoalMob, cx: GoalContext) = mob.brain.target?.let(cx.world::find)?.feet

    override fun start(mob: GoalMob, cx: GoalContext) {
        val (low, high) = radiusRange
        radius = (high - low) * cx.random.nextFloat() + low
        height = lerp(cx, heightOffset)
        dir = if (cx.random.nextInt(2) == 1) 1f else -1f
        val target = target(mob, cx)
        if (target != null) aboveTarget(target, cx) else aboveGround(mob, cx)
        next(mob)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = mob.mover.clearWanted()

    override fun tick(mob: GoalMob, cx: GoalContext) {
        target(mob, cx)?.let { aboveTarget(it, cx) }
        val (hLow, hHigh) = heightOffset
        if (hHigh > hLow && heightChance > cx.random.nextFloat()) height = lerp(cx, heightOffset)
        val (low, high) = radiusRange
        if (high > low && radiusChance > cx.random.nextFloat()) {
            radius += radiusChange
            if (radius > high) {
                radius = low
                dir = -dir
            }
        }
        dodgeGround(mob, cx)
        val wanted = mob.mover.controls.wanted
        if (wanted == null || goalRadius > dist2(mob.mover.position, wanted)) next(mob)
    }

    /** Near the point on the flat, it climbs off the ground below or drops from a ceiling above. */
    private fun dodgeGround(mob: GoalMob, cx: GoalContext) {
        var w = mob.mover.controls.wanted ?: return
        val p = mob.mover.position
        val dx = p[0] - w[0]
        val dz = p[2] - w[2]
        val near = goalRadius > dx * dx + dz * dz
        fun solid(x: Int, y: Int, z: Int) = cx.terrain.block(x, y, z)?.let { it.name != "minecraft:air" } == true
        val bx = floorOf(p[0])
        val by = floorOf(p[1])
        val bz = floorOf(p[2])
        if (near && p[1] > w[1] && solid(bx, by - 1, bz)) {
            height = maxOf(height, 1f)
            next(mob)
        }
        w = mob.mover.controls.wanted ?: return
        if (near && w[1] > p[1] && solid(bx, by + 1, bz)) {
            height = minOf(height, -1f)
            next(mob)
        }
    }
}

/**
 * `behavior.swoop_attack` (SwoopAttackGoal): every so often it dives at its
 * target's middle and bites once it's within `damage_reach`.
 */
class SwoopAttackGoal(v: JsonElement?) : Goal(MOVE) {
    private val reach = v.at("damage_reach").float(0.2f)
    private val speed = v.at("speed_multiplier").float(1f)
    private val delayRange = v.at("delay_range").range(200f to 400f)
    private var hit = false
    private var delay = 0

    private fun target(mob: GoalMob, cx: GoalContext) = mob.brain.target?.let(cx.world::find)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (target(mob, cx) == null) return false
        if (delay > 0) {
            delay--
            return false
        }
        val (low, high) = delayRange
        delay = (cx.random.nextFloat() * ((high - low) * 20f) + low).toInt()
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val hurt = mob.brain.hurtAt?.let { it + 1 >= cx.world.tick } == true
        return target(mob, cx) != null && !hit && !mob.mover.bumped && !hurt
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        hit = false
        cx.acts += GoalAct.Sound(SOUND)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = mob.mover.clearWanted()

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val target = target(mob, cx) ?: return
        val f = target.feet
        val b = floatArrayOf(f[0] - target.width / 2, f[1], f[2] - target.width / 2, f[0] + target.width / 2, f[1] + target.height, f[2] + target.width / 2)
        val eye = target.feet[1] + target.eyeHeight
        mob.mover.setWanted(floatArrayOf(f[0], eye + (b[4] - b[1]) * -0.5f, f[2]), speed)
        val mb = mob.mover.bounds()
        val touches = (0..2).all { mb[it] - reach <= b[it + 3] && mb[it + 3] + reach >= b[it] }
        if (touches) {
            cx.acts += GoalAct.Melee(target.id)
            hit = true
        }
    }

    private companion object {
        /** LevelSoundEvent 238, the phantom's swoop. */
        const val SOUND = "swoop"
    }
}
