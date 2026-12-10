package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The panda's goals, ported from Basalt's panda.rs: lying down, sitting,
 * snacking, rolling, sneezing and hiding from thunder.
 */

const val PANDA_SITTING_FLAG = 24
const val TRANSITION_SITTING_FLAG = 62
private const val LAYING_DOWN_FLAG = 64
private const val SNEEZING_FLAG = 65
const val ROLLING_FLAG = 67
private const val SCARED_FLAG = 68

/** Entry [i] of BDS's 65536-entry sine table. */
private fun tableSin(i: Float): Float = sin((i.toInt() and 0xFFFF) * (2.0 * Math.PI / 65536.0)).toFloat()

private const val SIN_SCALE = 10_430.378f
private const val SIN_QUARTER = 16_384f
private const val RAD = 0.017_453_292f

/** `behavior.lay_down`: one in `interval` ticks out of water it lies down, and one in `random_stop_interval` it gets up. */
class LayDownGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val interval = v.at("interval").int(120)
    private val stopInterval = v.at("random_stop_interval").int(120)

    override fun canUse(mob: GoalMob, cx: GoalContext) = !mob.mover.inWater && (interval == 0 || cx.random.nextInt(interval) == 0)
    override fun canContinue(mob: GoalMob, cx: GoalContext) = stopInterval != 0 && cx.random.nextInt(stopInterval) != 0
    override fun start(mob: GoalMob, cx: GoalContext) = mob.brain.setFlag(LAYING_DOWN_FLAG, true)
    override fun stop(mob: GoalMob, cx: GoalContext) = mob.brain.setFlag(LAYING_DOWN_FLAG, false)
}

/** `behavior.scared`: through a thunderstorm it covers its eyes, left sitting after; one in `sound_interval` ticks it plays the scared sound. */
class ScaredGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val soundInterval = v.at("sound_interval").int(0)

    override fun canUse(mob: GoalMob, cx: GoalContext) = !mob.brain.flag(PANDA_SITTING_FLAG) && cx.world.thundering
    override fun canContinue(mob: GoalMob, cx: GoalContext) = cx.world.thundering

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(SCARED_FLAG, true)
        if (mob.brain.flag(TRANSITION_SITTING_FLAG)) mob.brain.setFlag(PANDA_SITTING_FLAG, false)
        mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(SCARED_FLAG, false)
        mob.brain.setFlag(PANDA_SITTING_FLAG, true)
        mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (soundInterval > 0 && cx.random.nextInt(soundInterval) == 0) cx.acts += GoalAct.Sound("scared")
    }
}

/**
 * `behavior.sneeze`: by `probability` a tick once its cooldown is over it
 * gets ready for `prepare_time`, then sneezes: the sneeze particle in front
 * of its eyes, the mobs its filters take within the radius jump, and by
 * `drop_item_chance` its loot table drops.
 */
class SneezeGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val cooldownTime = v.at("cooldown_time").seconds(0f)
    private val probability = v.at("probability").float(0.02f)
    private val dropChance = v.at("drop_item_chance").float(1f)
    private val loot = v.at("loot_table").text
    private val sound = v.at("sound").text
    private val prepareSound = v.at("prepare_sound").text
    private val prepare = v.at("prepare_time").float(1f).toInt() * 20
    private val types: List<Filter?> = when (val t = v.at("entity_types")) {
        is JsonArray -> t.map { Filter.of(it.at("filters")) }
        is JsonObject -> listOf(Filter.of(t["filters"]))
        else -> emptyList()
    }
    private val radius = v.at("within_radius").float(0f)
    private var cooldown = cooldownTime
    private var timer = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cooldown > 0) {
            cooldown--
            return false
        }
        return cx.random.nextFloat() <= probability
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = timer > 0

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(SNEEZING_FLAG, true)
        prepareSound?.let { cx.acts += GoalAct.Sound(it) }
        timer = prepare
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(SNEEZING_FLAG, false)
        cooldown = cooldownTime
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (timer > 0) {
            timer--
            if (timer != 0) return
        }
        sound?.let { cx.acts += GoalAct.Sound(it) }
        val m = mob.mover
        val p = m.position
        val r = (m.width + 1f) * 0.5f
        val a = m.bodyYaw * RAD * SIN_SCALE
        val at = floatArrayOf(p[0] - tableSin(a) * r, m.eye()[1] - PARTICLE_DROP, r * tableSin(a + SIN_QUARTER) + p[2])
        val jumpers = if (types.isEmpty()) emptyList() else startled(mob, cx)
        val table = loot?.takeIf { dropChance > 0f && dropChance >= cx.random.nextFloat() }
        cx.acts += GoalAct.Sneeze(at, jumpers, table)
    }

    /** Every mob its filters take near the sneeze jumps, unless it rides the panda or the panda rides it. */
    private fun startled(mob: GoalMob, cx: GoalContext): List<Long> {
        val b = mob.mover.bounds()
        val jumpers = ArrayList<Long>()
        for (kin in cx.world.kin) {
            if (kin.id == mob.id) continue
            val seen = kin.seen()
            val h = seen.width / 2f
            val near = seen.feet[0] + h >= b[0] - radius && seen.feet[0] - h <= b[3] + radius &&
                seen.feet[1] + seen.height >= b[1] - radius && seen.feet[1] <= b[4] + radius &&
                seen.feet[2] + h >= b[2] - radius && seen.feet[2] - h <= b[5] + radius
            if (!near) continue
            val ridden = mob.seated.any { it.id == kin.id } || kin.vehicle == mob.id
            for (filter in types) {
                if (filter != null && !mob.passesWith(filter, seen)) continue
                if (!ridden) jumpers += kin.id
            }
        }
        return jumpers
    }

    private companion object {
        const val PARTICLE_DROP = 0.1f
    }
}

/** `behavior.random_sitting`: now and then, past its cooldown, it sits for at least `min_sit_time`, then by `stop_chance` a tick gets up. */
class RandomSittingGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val startChance = v.at("start_chance").float(0.1f)
    private val stopChance = v.at("stop_chance").float(0.3f)
    private val cooldown = maxOf(1f, v.at("cooldown").float(100f) * 20f).toInt().toLong()
    private val minSit = (v.at("min_sit_time").float(10f) * 20f).toInt().toLong()
    private var next = 0L
    private var sitUntil = 0L

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val now = cx.world.tick
        if (next == 0L) next = now + cooldown + cx.random.nextInt(FIRST_SPREAD)
        if (mob.traits.baby || mob.brain.flag(PANDA_SITTING_FLAG) || mob.mover.inWater || next >= now) return false
        return startChance > cx.random.nextFloat()
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.world.tick < sitUntil) return true
        return !mob.mover.inWater && stopChance <= cx.random.nextFloat()
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        if (mob.brain.flag(TRANSITION_SITTING_FLAG)) mob.brain.setFlag(PANDA_SITTING_FLAG, false)
        mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
        sitUntil = cx.world.tick + minSit
    }

    /** BDS raises the sitting flag here, as written. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(PANDA_SITTING_FLAG, true)
        mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
        next = cx.world.tick + cooldown + cx.random.nextInt(STOP_SPREAD)
        next += cx.random.nextInt(STOP_SPREAD)
    }

    private companion object {
        const val FIRST_SPREAD = 1000
        const val STOP_SPREAD = 400
    }
}

/**
 * `behavior.roll`: now and then it rolls forward in four hops over 32
 * ticks, at once beside a drop, stairs or a slab; a roll always finishes.
 */
class RollGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val probability = v.at("probability").float(0.01f)
    private var saved = FloatArray(2)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val m = mob.mover
        val a = m.yaw * RAD * SIN_SCALE
        val s = tableSin(a)
        val c = tableSin(a + SIN_QUARTER)
        val dx = if (abs(s) > FACING) (-s / abs(s)).toInt() else 0
        val dz = if (abs(c) > FACING) (c / abs(c)).toInt() else 0
        val p = m.position
        val x = floorOf(p[0])
        val y = floorOf(p[1])
        val z = floorOf(p[2])
        val below = cx.terrain.block(x + dx, y - 1, z + dz)
        val low = below == null || below.isAir || below.stairs || below.slab
        val fence = cx.terrain.block(x + dx, y, z + dz)?.fence == true
        var ok = true
        if (!low) {
            val v = FloatArray(3)
            val s2 = FloatArray(2)
            val to = p.copyOf()
            for (i in 0..STEPS) {
                step(mob, i, v, s2)
                to[0] += v[0]
                to[2] += v[2]
            }
            val width = ceil(m.width).toInt()
            ok = walksDirectly(mob, cx.terrain, p, to, intArrayOf(width, ceil(m.height).toInt(), width))
        }
        if (!canContinue(mob, cx) || mob.riding || fence || m.inWater) return false
        if (!low && probability < cx.random.nextFloat()) return false
        return ok
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.rollCounter < STEPS

    override fun start(mob: GoalMob, cx: GoalContext) = mob.brain.setFlag(ROLLING_FLAG, true)
    override fun stop(mob: GoalMob, cx: GoalContext) = mob.brain.setFlag(ROLLING_FLAG, false)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        step(mob, mob.rollCounter, mob.mover.velocity, saved)
    }

    /** The roll's motion on step [i]: a push forward and a hop, a stop with a hop on the ground at the hop steps, and the push kept between. */
    private fun step(mob: GoalMob, i: Int, v: FloatArray, saved: FloatArray) {
        if (i > STEPS) return
        if (i == 0) {
            v[1] = HOP
            val a = mob.mover.yaw * RAD * SIN_SCALE
            val speed = if (mob.traits.baby) SPEED_BABY else SPEED
            v[0] -= tableSin(a) * speed
            v[2] += speed * tableSin(a + SIN_QUARTER)
            saved[0] = v[0]
            saved[1] = v[2]
        } else if (i in HOPS) {
            if (mob.mover.onGround) v[1] = HOP
            v[0] = 0f
            v[2] = 0f
        } else {
            v[0] = saved[0]
            v[2] = saved[1]
        }
    }

    private companion object {
        const val STEPS = 32
        const val HOP = 0.27f
        const val SPEED = 0.2f
        const val SPEED_BABY = 0.1f
        const val FACING = 0.5f
        val HOPS = intArrayOf(7, 15, 23)
    }
}

/**
 * The walker's straight line test with loose block checks: a box of [size]
 * blocks moves from [from] to [to] with nothing ahead of it that blocks
 * motion and ground under every step.
 */
private fun walksDirectly(mob: GoalMob, terrain: Terrain, from: FloatArray, to: FloatArray, size: IntArray): Boolean {
    var dx = to[0] - from[0]
    var dz = to[2] - from[2]
    val d2 = dx * dx + dz * dz
    if (d2 < 1e-6f) return false
    val l = sqrt(d2)
    dx /= l
    dz /= l
    var x = floorOf(from[0])
    val y = floorOf(from[1])
    var z = floorOf(from[2])
    if (!boxFree(mob, terrain, x, y, z, intArrayOf(size[0] + 2, size[1], size[2] + 2), dx, dz, from)) return false
    var stepX = 1
    var stepZ = 1
    var tdx = Float.POSITIVE_INFINITY
    var tdz = Float.POSITIVE_INFINITY
    var tx = Float.POSITIVE_INFINITY
    var tz = Float.POSITIVE_INFINITY
    if (dx > 0f) {
        tdx = 1f / dx
        tx = ((x + 1) - from[0]) / dx
    } else if (dx < 0f) {
        stepX = -1
        tdx = -1f / dx
        tx = (x - from[0]) / dx
    }
    if (dz > 0f) {
        tdz = 1f / dz
        tz = ((z + 1) - from[2]) / dz
    } else if (dz < 0f) {
        stepZ = -1
        tdz = -1f / dz
        tz = (z - from[2]) / dz
    }
    val ex = floorOf(to[0])
    val ez = floorOf(to[2])
    while ((ex - x) * stepX > 0 || (ez - z) * stepZ > 0) {
        if (tz <= tx) {
            tz += tdz
            z += stepZ
        } else {
            tx += tdx
            x += stepX
        }
        if (!boxFree(mob, terrain, x, y, z, size, dx, dz, from)) return false
    }
    return true
}

private fun boxFree(mob: GoalMob, terrain: Terrain, cx: Int, cy: Int, cz: Int, size: IntArray, dx: Float, dz: Float, from: FloatArray): Boolean {
    val x0 = cx - size[0] / 2
    val z0 = cz - size[2] / 2
    fun ahead(x: Int, z: Int) = (x + 0.5f - from[0]) * dx + (z + 0.5f - from[2]) * dz >= 0f
    val fireImmune = mob.traits.fireImmune
    for (x in x0 until x0 + size[0]) for (z in z0 until z0 + size[2]) {
        if (!ahead(x, z)) continue
        for (y in cy until cy + size[1]) {
            val b = terrain.block(x, y, z) ?: return false
            val passable = if (b.fluid == Fluid.LAVA) fireImmune else b.shape.isEmpty()
            if (!passable && !b.isAir) return false
        }
    }
    for (x in x0 until x0 + size[0]) for (z in z0 until z0 + size[2]) {
        if (!ahead(x, z)) continue
        val b = terrain.block(x, cy - 1, z) ?: return false
        val floor = (!b.magma || fireImmune) && (mob.mover.inWater || b.fluid != Fluid.WATER) && b.fluid != Fluid.LAVA
        if (b.isAir || b.door || !floor) return false
    }
    return true
}

/**
 * `behavior.snacking`: a grown panda not sitting picks up food lying within
 * six blocks, sits and eats it, and drops what's left.
 */
class SnackingGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val items: List<String> = (v.at("items") as? JsonArray)?.mapNotNull { (it.text ?: it.at("name").text)?.let { name -> itemName(name) } }.orEmpty()
    private val cooldown = maxOf(1, (v.at("snacking_cooldown").float(7.5f) * 20f).toInt())
    private val cooldownMin = maxOf(1, (v.at("snacking_cooldown_min").float(0.5f) * 20f).toInt())
    /** `snacking_stop_chance` cut to a whole number as BDS keeps it: 0 below 1. */
    private val stopChance = v.at("snacking_stop_chance").float(1f / 600f).coerceIn(0f, 1f).toInt()
    private var next = 0L
    private var target: Long? = null

    private fun food(name: String) = name in items

    private fun nearby(mob: GoalMob, cx: GoalContext): List<GroundItem> {
        val b = mob.mover.bounds()
        return cx.terrain.groundItems(
            floatArrayOf(b[0] - REACH, b[1] - REACH, b[2] - REACH),
            floatArrayOf(b[3] + REACH, b[4] + REACH, b[5] + REACH),
        )
    }

    private fun find(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.traits.hasComponent("minecraft:inventory") || items.isEmpty()) return false
        if (food(mob.heldItem)) return true
        val ground = nearby(mob, cx).firstOrNull { food(it.name) } ?: return false
        target = ground.id
        return true
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) =
        next <= cx.world.tick && !mob.traits.baby && !mob.brain.flag(PANDA_SITTING_FLAG) && !mob.mover.inWater && find(mob, cx)

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.heldItem == AIR) {
            val alive = target?.let(cx.terrain::groundItem) != null
            if (!alive || mob.mover.nav.done) return false
        }
        return !mob.mover.inWater && stopChance <= cx.random.nextFloat()
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        if (nearby(mob, cx).isNotEmpty() && mob.heldItem == AIR) {
            target?.let(cx.terrain::groundItem)?.let { mob.mover.moveToMob(cx.finder, cx.terrain, it.position, SPEED) }
        } else if (mob.heldItem != AIR) {
            mob.brain.setFlag(PANDA_SITTING_FLAG, false)
            mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
            mob.brain.target = null
        }
        next = 0
    }

    /** The food is dropped and the next snack waits its cooldown. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        if (mob.heldItem != AIR) {
            cx.acts += GoalAct.DropHeld
            // BDS multiplies its tick cooldowns by 20 once more here.
            val d = abs(cooldownMin + cx.random.nextInt(cooldown))
            next = cx.world.tick + 20L * d
        }
        mob.brain.setFlag(PANDA_SITTING_FLAG, true)
        mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
        mob.brain.setFlag(EATING_FLAG, false)
        mob.eatCounter = 0
        target = null
        mob.mover.stopNav()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (mob.heldItem == AIR) {
            if (!mob.mover.nav.done) walk(mob, cx)
            return
        }
        val food = food(mob.heldItem)
        val b = mob.brain
        if (b.flag(PANDA_SITTING_FLAG) && !b.flag(EATING_FLAG) && food && cx.random.nextInt(START_ODDS) == 0) {
            b.setFlag(EATING_FLAG, true)
            return
        }
        if (!b.flag(EATING_FLAG)) {
            if (!b.flag(PANDA_SITTING_FLAG) && !b.flag(TRANSITION_SITTING_FLAG)) b.setFlag(TRANSITION_SITTING_FLAG, true)
            return
        }
        val c = mob.eatCounter
        if (c % EFFECT_EVERY == 0) cx.acts += GoalAct.Chew
        if (c >= DONE && food && cx.random.nextInt(FINISH_ODDS) == 0) {
            cx.acts += GoalAct.EatHeld
            b.setFlag(EATING_FLAG, false)
        }
        mob.eatCounter = c + 1
    }

    /** On the way to food: once near, it picks one of it up and sits. */
    private fun walk(mob: GoalMob, cx: GoalContext) {
        val ground = target?.let(cx.terrain::groundItem) ?: return
        mob.mover.lookAt(ground.position, TURN, TURN)
        val q = floatArrayOf(ground.position[0], ground.bottom, ground.position[2])
        if (dist2(mob.mover.position, q) > PICKUP2) return
        cx.acts += GoalAct.Snatch(ground.id)
        target = null
        mob.brain.setFlag(PANDA_SITTING_FLAG, false)
        mob.brain.setFlag(TRANSITION_SITTING_FLAG, true)
        mob.mover.stopNav()
    }

    private companion object {
        const val REACH = 6f
        const val SPEED = 1.2f
        const val PICKUP2 = 4f
        const val START_ODDS = 80
        const val FINISH_ODDS = 20
        const val DONE = 101
        const val EFFECT_EVERY = 5
        const val TURN = 30f
    }
}
