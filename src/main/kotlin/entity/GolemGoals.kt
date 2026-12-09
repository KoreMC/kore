package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.sqrt

/**
 * `behavior.move_towards_target`, after Basalt's Towards: while its target
 * is within `within_radius`, the mob walks to a spot on the way there, up
 * to 16 blocks across and 7 up or down, as an iron golem closes in.
 */
class MoveTowardsTargetGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val within = v.at("within_radius").float(0f)
    private var to: FloatArray? = null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val target = mob.brain.target?.let(cx.world::find) ?: return false
        val p = mob.mover.position
        if (dist2(target.feet, p) > within * within) return false
        val towards = FloatArray(3) { target.feet[it] - p[it] }
        to = mob.randomPosition(cx, H, V, towards, collision = true) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        // A target that died ends it.
        val seen = mob.brain.target?.let(cx.world::find) ?: return false
        return seen.health > 0f && !mob.mover.nav.done && within * within > dist2(seen.feet, mob.mover.position)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        to?.let { mob.mover.moveTo(cx.finder, cx.terrain, it, speed) }
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
    }

    private companion object {
        const val H = 16
        const val V = 7
    }
}

/**
 * `behavior.skeleton_horse_trap`, after Basalt's: the trap horse waits out
 * its duration for a living player within its radius, then springs; once
 * the time's out unsprung, it's gone.
 */
class SkeletonHorseTrapGoal(v: JsonElement?) : Goal(0) {
    private val within = v.at("within_radius").float(0f)
    private var timer = (v.at("duration").float(1f) * 20f).toInt()

    /** The nearest living player closer than its radius, any distance when it's negative. */
    private fun nearest(mob: GoalMob, cx: GoalContext): Long? {
        val r2 = if (within >= 0f) within * within else Float.MAX_VALUE
        return cx.world.players.filter { it.health > 0f }.map { dist2(it.feet, mob.mover.position) to it.id }
            .filter { it.first < r2 }.minByOrNull { it.first }?.second
    }

    // Each ask counts the trap down.
    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (timer-- <= 0) {
            cx.acts += GoalAct.Vanish
            return false
        }
        return nearest(mob, cx) != null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        nearest(mob, cx)?.let { cx.acts += GoalAct.SpringTrap(it) }
    }
}

/**
 * A goal that never starts in Kore, as Basalt has them: BDS never starts
 * `move_through_village`; `defend_village_target`,
 * `move_towards_dwelling_restriction` and `offer_flower` need a village
 * and its villagers, and `target_when_pushed` a push, which Kore's mobs
 * don't give each other yet.
 */
class IdleGoal : Goal(0) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = false
}

/**
 * `behavior.float_wander`, as Basalt's FloatWander: a floating mob keeps a
 * point in the air to drift to, pushed at it by its speed a tick, picking
 * another when it's there, out of reach or not air, or, with
 * `random_reselect`, when its float duration runs out. It runs unless the
 * mob is resting.
 */
class FloatWanderGoal(v: JsonElement?) : Goal(if (v.at("float_wander_has_move_control").boolean(true)) MOVE else 0) {
    private val xz = v.at("xz_dist").int(10)
    private val y = v.at("y_dist").int(7)
    private val yOffset = v.at("y_offset").float(0f)
    private val mustReach = v.at("must_reach").boolean(false)
    private val randomReselect = v.at("random_reselect").boolean(false)
    private val homeRestriction = v.at("use_home_position_restriction").boolean(true)
    private val duration = v.at("float_duration").range(0f to 0f)
    private val surfaceXz = v.at("surface_xz_dist").int(8)
    private val surfaceY = v.at("surface_y_dist").int(8)
    private val collisionBuffer = v.at("additional_collision_buffer").boolean(false)
    private val aroundSurface = v.at("navigate_around_surface").boolean(false)
    private val throughLiquids = v.at("allow_navigating_through_liquids").boolean(false)
    private var target: FloatArray? = null
    private var timer = 0

    override fun canUse(mob: GoalMob, cx: GoalContext) = !mob.resting
    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)

    private fun air(cx: GoalContext, at: FloatArray) = cx.terrain.block(floorOf(at[0]), floorOf(at[1]), floorOf(at[2]))?.isAir == true

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        val p = m.position
        val aim = target ?: p.copyOf().also { target = it }
        var d = FloatArray(3) { aim[it] - p[it] }
        var dist = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        var ok = dist >= MIN_DIST && air(cx, aim) && dist <= m.traits.followRange
        if (randomReselect) {
            timer--
            if (timer + 1 <= 0) {
                val (low, high) = duration
                timer = (((high - low) * cx.random.nextFloat() + low) * 20f).toInt()
                ok = false
            }
        }
        if (mustReach) ok = reaches(mob, cx, aim, dist) && ok
        if (!ok) {
            var next = pick(mob, cx)
            d = FloatArray(3) { next[it] - p[it] }
            dist = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
            ok = true
            if (mustReach && !reaches(mob, cx, next, dist)) {
                next = p.copyOf()
                ok = false
            }
            if (!air(cx, next)) ok = false
            target = next
        }
        if (ok) {
            val k = m.speed() / maxOf(dist, MIN_SPEED_DIST)
            for (axis in 0..2) m.velocity[axis] += d[axis] * k
        }
    }

    private fun pick(mob: GoalMob, cx: GoalContext): FloatArray {
        var t = next(mob, cx)
        if (!aroundSurface) return t
        repeat(REROLLS) {
            if (surfaceXz <= 0 || surfaceY <= 0 || nearSurface(cx, t)) return t
            t = next(mob, cx)
        }
        val (x, z) = floorOf(t[0]) to floorOf(t[2])
        val height = (cx.terrain.top - 1 downTo cx.terrain.bottom).firstOrNull { cx.terrain.block(x, it, z)?.isAir == false }?.plus(1)
        if (height != null && height > cx.terrain.bottom && t[1] > height) {
            val y = mob.mover.position[1]
            t[1] = y - kotlin.math.abs(y - t[1])
        }
        return t
    }

    private fun next(mob: GoalMob, cx: GoalContext): FloatArray {
        if (homeRestriction) return mob.landPosition(cx, xz, y) ?: mob.mover.position.copyOf()
        val p = mob.mover.position
        fun spread(reach: Float) = (2f * cx.random.nextFloat() - 1f) * reach
        val x = spread(xz.toFloat()) + p[0]
        val ny = (spread(y.toFloat()) + yOffset) + p[1]
        val z = spread(xz.toFloat()) + p[2]
        return floatArrayOf(x, ny, z)
    }

    /** Air here, and something not air within the surface distances straight up or down, or out along the four sides. */
    private fun nearSurface(cx: GoalContext, at: FloatArray): Boolean {
        val (bx, by, bz) = Triple(floorOf(at[0]), floorOf(at[1]), floorOf(at[2]))
        fun air(x: Int, y: Int, z: Int) = cx.terrain.block(bx + x, by + y, bz + z)?.isAir == true
        if (!air(0, 0, 0)) return false
        if (surfaceY >= 2 && ((1 until surfaceY).any { !air(0, it, 0) } || (1 until surfaceY).any { !air(0, -it, 0) })) return true
        if (surfaceXz < 2) return false
        return listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0).any { (dx, dz) -> (1 until surfaceXz).any { !air(dx * it, 0, dz * it) } }
    }

    /** The mob's box moved a block at a time toward the point meets no block, nor liquid unless allowed. */
    private fun reaches(mob: GoalMob, cx: GoalContext, to: FloatArray, dist: Float): Boolean {
        if (dist <= 1f) return true
        val p = mob.mover.position
        val step = FloatArray(3) { (to[it] - p[it]) / dist }
        val b = mob.mover.bounds()
        var i = 1f
        while (true) {
            for (axis in 0..2) {
                b[axis] += step[axis]
                b[axis + 3] += step[axis]
            }
            if (dist - 1f == i && collisionBuffer) for (axis in 0..2) {
                b[axis] -= 1f
                b[axis + 3] += 1f
            }
            var liquid = false
            var solid = false
            for (x in floorOf(b[0])..floorOf(b[3])) for (y in floorOf(b[1])..floorOf(b[4])) for (z in floorOf(b[2])..floorOf(b[5])) {
                val block = cx.terrain.block(x, y, z)
                if (block == null) { solid = true; continue }
                if (cx.terrain.fluid(x, y, z) != null) liquid = true
                for (s in block.shape) {
                    if (s[0] + x < b[3] && s[3] + x > b[0] && s[1] + y < b[4] && s[4] + y > b[1] && s[2] + z < b[5] && s[5] + z > b[2]) solid = true
                }
            }
            if (!throughLiquids && liquid) return false
            if (solid) return false
            i += 1f
            if (dist <= i) return true
        }
    }

    private companion object {
        const val MIN_DIST = 1f
        const val MIN_SPEED_DIST = 0.1f
        const val REROLLS = 64
    }
}
