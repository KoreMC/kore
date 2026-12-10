package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * The goals of the mobs that live in and out of the water, as Basalt ports
 * BDS's: walking into a liquid or out of one, a frog's croak and tongue, a
 * pregnant mob laying its eggs, a turtle going home, and an axolotl
 * playing dead.
 */

/** Actor flags: Pregnant, LayingEgg, PlayingDead, Croaking and EatingMob. */
const val PREGNANT_FLAG = 59
const val LAYING_EGG_FLAG = 60
const val PLAYING_DEAD_FLAG = 98
const val CROAKING_FLAG = 101
const val EATING_MOB_FLAG = 102

internal const val TURTLE_EGG = "minecraft:turtle_egg"
internal const val FROG_SPAWN_BLOCK = "minecraft:frog_spawn"

/** Effects by the game's numbers: jump boost and regeneration. */
private const val JUMP_BOOST_EFFECT = 8
private const val REGENERATION_EFFECT = 10

private fun floor3(p: FloatArray) = intArrayOf(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())

/** The liquid at a block, its own or the one inside it. */
private fun liquidAt(terrain: Terrain, x: Int, y: Int, z: Int): Fluid? = terrain.fluid(x, y, z)?.fluid

/** Air, with no liquid in it. */
private fun airAt(terrain: Terrain, x: Int, y: Int, z: Int) = terrain.block(x, y, z)?.isAir == true && terrain.fluid(x, y, z) == null

/** Its time drawn in a range of seconds, in ticks. */
private fun ticksIn(cx: GoalContext, range: Pair<Float, Float>): Long {
    val (low, high) = range
    val seconds = if (high > low) low + (high - low) * cx.random.nextFloat() else low
    return (seconds * 20f).toLong()
}

/** Whether it's pregnant: its file's flag, or one breeding gave it. */
internal fun GoalMob.pregnant() = brain.flag(PREGNANT_FLAG) || traits.flag(PREGNANT_FLAG)

/** The search fields every move-to goal shares: its range, height and count. */
private class Search(v: JsonElement?) {
    val range = v.at("search_range").int(0)
    val height = v.at("search_height").int(1)
    val count = v.at("search_count").int(10)
}

/**
 * `behavior.move_to_water`, `move_to_lava` and `move_to_liquid`: a mob out
 * of its liquid walks to the nearest block of it, one up over its width,
 * with air above, that a path reaches. Any other material never starts.
 */
class MoveToLiquidGoal(v: JsonElement?, default: Fluid?) : Goal(MOVE or LOOK) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0.5f))
    private val search = Search(v)
    private val material: Fluid? = when (val kind = v.at("material_type")?.text?.lowercase()) {
        null -> default
        "water" -> Fluid.WATER
        "lava" -> Fluid.LAVA
        else -> null
    }

    private fun outside(mob: GoalMob, terrain: Terrain): Boolean {
        val wanted = material ?: return false
        val at = floor3(mob.mover.position)
        return liquidAt(terrain, at[0], at[1], at[2]) != wanted
    }

    /** The liquid one up over its width, with air over it. */
    private fun valid(mob: GoalMob, terrain: Terrain, p: IntArray): Boolean {
        val wanted = material ?: return false
        val n = floor(mob.width).toInt()
        for (i in 0..n) for (j in 0..n) {
            val x = p[0] + i
            val y = p[1] + 1
            val z = p[2] + j
            if (liquidAt(terrain, x, y, z) != wanted) return false
            if (terrain.block(x, y + 1, z)?.isAir == false) return false
        }
        return true
    }

    private fun find(mob: GoalMob, cx: GoalContext): Boolean {
        val wanted = material ?: return false
        val hits = regionSearch(cx.terrain, floor3(mob.mover.position), search.range, search.height) { it.fluid == wanted }.sortedBy { it.second }
        for ((at, _) in hits) {
            if (valid(mob, cx.terrain, at) && base.reachable(mob, cx, at)) {
                base.aim = floatArrayOf(at[0].toFloat(), at[1].toFloat(), at[2].toFloat())
                return true
            }
        }
        return false
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = outside(mob, cx.terrain) && base.canStart(cx) && find(mob, cx)
    override fun canContinue(mob: GoalMob, cx: GoalContext) = outside(mob, cx.terrain) && base.keep(mob, valid(mob, cx.terrain, base.targetBlock()))
    override fun start(mob: GoalMob, cx: GoalContext) = base.begin(mob, cx)
    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)
    override fun tick(mob: GoalMob, cx: GoalContext) = base.tick(mob, cx)
}

/**
 * `behavior.move_to_land`: a mob in water walks to ground that blocks
 * motion with air over it, aiming two blocks past its top's middle.
 */
class MoveToLandGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0.5f))
    private val search = Search(v)

    private fun valid(terrain: Terrain, p: IntArray): Boolean {
        val block = terrain.block(p[0], p[1], p[2]) ?: return false
        val blocks = block.fluid == null && terrain.fluid(p[0], p[1], p[2]) == null && block.solid
        return blocks && airAt(terrain, p[0], p[1] + 1, p[2])
    }

    private fun walk(mob: GoalMob, cx: GoalContext) {
        val t = base.targetBlock()
        val c = floatArrayOf(t[0] + 0.5f, t[1] + 1f, t[2] + 0.5f)
        val p = mob.mover.position
        val d = FloatArray(3) { c[it] - p[it] }
        val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        val past = if (length > 0f) FloatArray(3) { d[it] / length * LAND_PAST } else FloatArray(3)
        mob.mover.moveTo(cx.finder, cx.terrain, FloatArray(3) { c[it] + past[it] }, base.speed)
    }

    private fun find(mob: GoalMob, cx: GoalContext): Boolean = if (search.count > 0) {
        base.findRandom(mob, cx, search.range, search.height, search.count, valid = { valid(cx.terrain, it) })
    } else {
        base.findBlock(mob, cx, search.range, search.height, valid = { valid(cx.terrain, it) })
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.mover.inWater && base.canStart(cx) && find(mob, cx)
    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.mover.inWater && base.keep(mob, valid(cx.terrain, base.targetBlock()))
    override fun start(mob: GoalMob, cx: GoalContext) {
        walk(mob, cx)
        base.beginFrom(mob)
    }
    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)
    override fun tick(mob: GoalMob, cx: GoalContext) = base.tick(mob, cx, ::walk)

    private companion object {
        const val LAND_PAST = 2f
    }
}

/** `behavior.croak`: the frog croaks now and then while its filters pass. */
class CroakGoal(v: JsonElement?) : Goal(0) {
    private var interval = v.at("interval").range(INTERVAL)
    private var duration = v.at("duration").range(DURATION)
    private val filters = Filter.of(v.at("filters"))
    private var next = 0L
    private var until = 0L

    private fun passes(mob: GoalMob) = filters == null || mob.passesAlone(filters)

    /** The next croak is drawn the first time the filters pass, and dropped when they fail. */
    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!passes(mob)) {
            next = 0
            return false
        }
        if (interval.first > interval.second) interval = INTERVAL
        if (next == 0L) next = cx.world.tick + ticksIn(cx, interval)
        return cx.world.tick >= next
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = passes(mob) && cx.world.tick < until

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(CROAKING_FLAG, true)
        if (duration.first > duration.second) duration = DURATION
        until = cx.world.tick + ticksIn(cx, duration)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(CROAKING_FLAG, false)
        next = 0
        until = 0
    }

    private companion object {
        val INTERVAL = 10f to 20f
        val DURATION = 4.5f to 4.5f
    }
}

/**
 * `behavior.eat_mob`: the frog walks up to its target, pulls it in with its
 * tongue and eats it, its loot table rolled where the prey was.
 */
class EatMobGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private enum class State { MOVING, EATING, DONE }

    private val runSpeed = v.at("run_speed").float(1f)
    private val eatTime = v.at("eat_animation_time").float(1f)
    private val pull = v.at("pull_in_force").float(1f)
    private val reach = v.at("reach_mob_distance").float(1f)
    private val sound = v.at("eat_mob_sound").nonEmptyText()
    private val loot = v.at("loot_table").nonEmptyText()
    private var prey: Long? = null
    private var state = State.DONE
    private var end = 0L
    /** When it last looked for a path: long ago at first, so the first look finds one. */
    private var repath = Long.MIN_VALUE / 2
    private var hasPath = false
    private var eaten = false
    private var drop = FloatArray(3)

    /** The path made here is kept for ten ticks, so a canUse soon after is false. */
    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val target = mob.brain.target?.let(cx.world::find) ?: return false
        if (target.health <= 0f || !target.mob) return false
        val now = cx.world.tick
        if (repath + REPATH < now) hasPath = mob.mover.canPathTo(cx.finder, target.feet)
        repath = now
        return hasPath
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val alive = mob.brain.target?.let(cx.world::find)?.let { it.health > 0f } == true
        return alive && state != State.DONE && !mob.mover.nav.done
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        state = State.DONE
        val target = mob.brain.target?.let(cx.world::find) ?: return
        prey = target.id
        state = State.MOVING
        if (hasPath) mob.mover.moveToMob(cx.finder, cx.terrain, target.feet, runSpeed)
        hasPath = false
    }

    /** An eaten prey drops its loot and is gone. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        val eatenPrey = prey?.takeIf { eaten }
        if (eatenPrey != null && cx.world.find(eatenPrey) != null) cx.acts += GoalAct.EatPrey(eatenPrey, loot, drop)
        eaten = false
        prey = null
        mob.brain.setFlag(EATING_MOB_FLAG, false)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val target = prey?.let(cx.world::find) ?: run {
            state = State.DONE
            return
        }
        when (state) {
            State.EATING -> if (cx.world.tick > end) state = State.DONE
            State.MOVING -> {
                val at = mob.mover.position
                val to = target.feet
                val d = FloatArray(3) { at[it] - to[it] }
                val l = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
                if (l >= reach) return follow(mob, cx, to)
                mob.brain.setFlag(EATING_MOB_FLAG, true)
                end = cx.world.tick + (eatTime * 20f).toInt()
                drop = floatArrayOf(to[0], to[1] + 1f, to[2])
                val velocity = if (l >= MIN_PULL) FloatArray(3) { d[it] / l * pull } else FloatArray(3)
                cx.acts += GoalAct.Pull(target.id, velocity)
                eaten = true
                state = State.EATING
                sound?.let { cx.acts += GoalAct.Sound(it) }
            }
            State.DONE -> {}
        }
    }

    /** Keeps walking to the prey, with a new path every ten ticks. */
    private fun follow(mob: GoalMob, cx: GoalContext, at: FloatArray) {
        if (mob.mover.nav.done) {
            state = State.DONE
            return
        }
        val now = cx.world.tick
        if (repath + REPATH >= now) return
        if (!mob.mover.moveToMob(cx.finder, cx.terrain, at, runSpeed)) state = State.DONE
        repath = now
    }

    private companion object {
        const val REPATH = 10L
        const val MIN_PULL = 0.0001f
    }
}

/**
 * Whether frog spawn can stay at a spot: inside the world, over a water
 * source, the spot itself frog spawn or air.
 */
internal fun frogSpawnSurvives(terrain: Terrain, x: Int, y: Int, z: Int): Boolean {
    if (y < terrain.bottom || y >= terrain.top) return false
    val water = terrain.fluid(x, y - 1, z) ?: return false
    if (water.fluid != Fluid.WATER || water.depth != 0) return false
    val here = terrain.block(x, y, z) ?: return false
    return here.name == FROG_SPAWN_BLOCK || here.isAir
}

/**
 * Whether a turtle egg can go on the block over a nest: another egg there,
 * or a floor below whose top holds it, which isn't a fence or magma.
 */
private fun mayPlaceEgg(terrain: Terrain, nest: IntArray): Boolean {
    if (terrain.block(nest[0], nest[1] + 1, nest[2])?.name == TURTLE_EGG) return true
    val below = terrain.block(nest[0], nest[1], nest[2]) ?: return false
    val o = below.outline
    val topHolds = below.solid && o[4] >= 1f && o[0] <= 0f && o[2] <= 0f && o[3] >= 1f && o[5] >= 1f
    return topHolds && !below.fence && !below.magma
}

/**
 * `behavior.lay_egg`: a pregnant mob walks to a nest block with room above
 * it and lays its eggs on top, kicking up the block's dust as it digs.
 */
class LayEggGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0.5f)).also {
        it.interval = v.at("search_count").int(MoveToBlock.INTERVAL)
    }
    private val range = v.at("search_range").int(0)
    private val height = v.at("search_height").int(1)
    private val targets: List<String> = v.at("target_blocks")?.items() ?: listOf("minecraft:sand")
    /** target_materials_above_block: "air", "water", or null for any. */
    private val above: List<String?> = v.at("target_materials_above_block")?.strings()?.map { if (it == "any") null else if (it == "water") "water" else "air" } ?: listOf("air")
    private val fromBelow = v.at("allow_laying_from_below").boolean(false)
    private val animation = v.at("use_default_animation").boolean(true)
    private val layTicks = v.at("lay_seconds").float(10f) * 20f
    private val egg = v.at("egg_type").nonEmptyText() ?: TURTLE_EGG
    private val sound = v.at("lay_egg_sound").nonEmptyText() ?: "lay_egg"
    private val onLay = v.at("on_lay").let { if (it is JsonArray) it.firstOrNull()?.let(Trigger::parse) else Trigger.parse(it) }
    private var target: IntArray? = null
    private var counter = 0

    private fun materialAbove(terrain: Terrain, at: IntArray): String {
        val block = terrain.block(at[0], at[1] + 1, at[2]) ?: return "other"
        return when {
            block.fluid == Fluid.WATER -> "water"
            block.isAir -> "air"
            else -> "other"
        }
    }

    private fun aboveOk(terrain: Terrain, at: IntArray): Boolean {
        val material = materialAbove(terrain, at)
        return above.any { it == null || it == material }
    }

    private fun named(block: BlockFacts?) = block != null && block.name in targets

    private fun targetBlock(terrain: Terrain, at: IntArray) = named(terrain.block(at[0], at[1], at[2]))

    private fun valid(terrain: Terrain, at: IntArray) = aboveOk(terrain, at) && targetBlock(terrain, at)

    /** The egg block's own test of the block over the nest; another block the goal knows only by name is taken as placeable. */
    private fun mayPlace(terrain: Terrain, nest: IntArray) = when (egg) {
        TURTLE_EGG -> mayPlaceEgg(terrain, nest)
        FROG_SPAWN_BLOCK -> frogSpawnSurvives(terrain, nest[0], nest[1] + 1, nest[2])
        else -> true
    }

    /**
     * The nest blocks round it in search order, each with the egg placeable
     * on top and a path that reaches it; a spot only wins when more than a
     * block nearer than the one already held.
     */
    private fun find(mob: GoalMob, cx: GoalContext): Boolean {
        val hits = regionSearch(cx.terrain, floor3(mob.mover.position), range, height) { it.name in targets }
        var found = false
        for ((at, _) in hits) {
            if (!aboveOk(cx.terrain, at) || !mayPlace(cx.terrain, at)) continue
            val held = target?.let { floatArrayOf(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) } ?: FloatArray(3)
            val p = mob.mover.position
            if (dist2(p, held) <= dist2(p, floatArrayOf(at[0].toFloat(), at[1].toFloat(), at[2].toFloat())) + 1f) continue
            val on = floatArrayOf(at[0].toFloat(), at[1] + 1f, at[2].toFloat())
            val end = mob.mover.pathEndTo(cx.finder, on) ?: continue
            val complete = end.contentEquals(floor3(on))
            if (complete || fromBelow && end.contentEquals(at)) {
                target = at
                found = true
            }
        }
        if (found) target?.let { base.aim = floatArrayOf(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) }
        return found
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.pregnant() && base.canStart(cx) && find(mob, cx)

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.pregnant()) return false
        val valid = valid(cx.terrain, base.targetBlock())
        return if (counter <= 0) base.keep(mob, valid) else valid
    }

    /** Onto the nest, with a tight reach when the path ends there. */
    private fun walk(mob: GoalMob, cx: GoalContext) {
        val on = base.targetPos()
        mob.mover.moveTo(cx.finder, cx.terrain, on, base.speed)
        val end = mob.mover.nav.end()
        if (end != null && end.x == floor(on[0]).toInt() && end.y == floor(on[1]).toInt() && end.z == floor(on[2]).toInt()) mob.mover.nav.lastReach2 = REACH2
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        walk(mob, cx)
        base.beginFrom(mob)
        counter = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        base.stop(mob)
        mob.brain.setFlag(LAYING_EGG_FLAG, false)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx, ::walk)
        if (!base.reached) return
        val nest = base.targetBlock()
        if (counter <= 0) {
            mob.brain.setFlag(LAYING_EGG_FLAG, true)
        } else if (counter > layTicks) {
            lay(mob, cx, nest)
        }
        mob.mover.lookAt(base.targetPos(), LOOK, MAX_HEAD_PITCH)
        if (!mob.brain.flag(LAYING_EGG_FLAG)) {
            counter = 0
            return
        }
        counter++
        if (animation && counter % DUST_EVERY == 0 && targetBlock(cx.terrain, nest)) cx.acts += GoalAct.Dust(nest[0], nest[1], nest[2])
    }

    /** The eggs on the nest: a turtle egg with a random count of one to four. */
    private fun lay(mob: GoalMob, cx: GoalContext, nest: IntArray) {
        mob.mover.velocity.fill(0f)
        cx.acts += GoalAct.Sound(sound)
        val count = if (egg == TURTLE_EGG) cx.random.nextInt(4) else -1
        cx.acts += GoalAct.LayEgg(nest[0], nest[1] + 1, nest[2], egg, count)
        mob.brain.setFlag(PREGNANT_FLAG, false)
        mob.brain.setFlag(LAYING_EGG_FLAG, false)
        onLay?.let(mob::runTrigger)
    }

    private companion object {
        const val LOOK = 10f
        const val REACH2 = 0.01f
        const val DUST_EVERY = 5
    }
}

/**
 * `behavior.go_home`: now and then, on a one-in-`interval` roll, a mob with
 * a home within its follow range walks there; `on_home` fires once it's
 * within the goal radius, and `on_failed` when its paths stop short twice
 * at the same place, or the home is out of range.
 */
class GoHomeGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val interval = v.at("interval").int(120)
    private val radius2 = v.at("goal_radius").float(0.5f).let { it * it }
    private val newPathRadius = v.at("calculate_new_path_radius").float(2f)
    private val onHome = triggers(v.at("on_home"))
    private val onFailed = triggers(v.at("on_failed"))
    private var lastEnd: IntArray? = null

    private fun triggers(value: JsonElement?): List<Trigger> = when (value) {
        null -> emptyList()
        is JsonArray -> value.mapNotNull(Trigger::parse)
        else -> listOfNotNull(Trigger.parse(value))
    }

    /** Its triggers, with the home as their `block`: the bee's on_home tells its hive. */
    private fun fire(mob: GoalMob, cx: GoalContext, triggers: List<Trigger>) {
        val home = mob.home
        if (home == null) triggers.forEach(mob::runTrigger) else triggers.forEach { mob.fireAtBlock(cx, it, home) }
    }

    private fun homeDist2(mob: GoalMob, home: IntArray) = dist2(floatArrayOf(home[0] + 0.5f, home[1] + 0.5f, home[2] + 0.5f), mob.mover.position)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val home = mob.home ?: return false
        if (interval != 0 && cx.random.nextInt(interval) != 0) return false
        val range = mob.traits.followRange
        if (homeDist2(mob, home) <= range * range) return true
        fire(mob, cx, onFailed)
        return false
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.home?.let { radius2 < homeDist2(mob, it) } == true

    private fun walk(mob: GoalMob, cx: GoalContext) {
        val home = mob.home ?: return
        mob.mover.moveTo(cx.finder, cx.terrain, floatArrayOf(home[0].toFloat(), home[1].toFloat(), home[2].toFloat()), speed)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        walk(mob, cx)
        lastEnd = null
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        val home = mob.home ?: return
        if (radius2 >= homeDist2(mob, home)) fire(mob, cx, onHome)
    }

    /** Near the end of a path that stops short of home, a new path; the same end twice fails. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val nav = mob.mover.nav
        val end = nav.heldEnd() ?: return walk(mob, cx)
        if (!nav.done && !pathNear(mob, end)) return
        if (end.contentEquals(mob.home)) return
        if (end.contentEquals(lastEnd)) {
            fire(mob, cx, onFailed)
        } else {
            lastEnd = end
            walk(mob, cx)
        }
    }

    /** Its path is done, or its end's middle is within the new path radius. */
    private fun pathNear(mob: GoalMob, end: IntArray): Boolean {
        if (mob.mover.nav.done) return true
        return newPathRadius * newPathRadius > dist2(floatArrayOf(end[0] + 0.5f, end[1] + 0.5f, end[2] + 0.5f), mob.mover.position)
    }
}

/**
 * `behavior.play_dead`: a hurt axolotl plays dead for a while, once a hit,
 * by a cause it takes, its filters passing: always below
 * `force_below_health`, else by chance when the hit took enough, with
 * regeneration while it lies there.
 */
class PlayDeadGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val duration = (v.at("duration").float(1f) * 20f).toInt()
    private val chance = v.at("random_start_chance").float(1f)
    private val belowHealth = v.at("force_below_health").int(0)
    private val damageRange = v.at("random_damage_range").let { it.at("min").int(0) to it.at("max").int(0) }
    private val sources: List<String>? = v.at("damage_sources").strings().let { s -> if (s.isEmpty() || "all" in s) null else s }
    private val regeneration = v.at("apply_regeneration").boolean(false)
    private val filters = Filter.of(v.at("filters"))
    private var stamp: Long? = null
    private var until = 0L

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val hurtAt = mob.brain.hurtAt ?: return false
        if (hurtAt == stamp) return false
        stamp = hurtAt
        val cause = mob.brain.hurtCause
        if (sources != null && cause !in sources) return false
        if (filters != null && !mob.passesAlone(filters)) return false
        if (mob.healthNow.toInt() < belowHealth) return true
        if (chance <= cx.random.nextFloat()) return false
        val (low, high) = damageRange
        val d = if (high > low) low + cx.random.nextInt(high - low + 1) else low
        return mob.brain.hurtAmount > d
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = cx.world.tick < until

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        if (regeneration) cx.acts += GoalAct.Effect(REGENERATION_EFFECT, maxOf(duration, 0))
        mob.brain.setFlag(PLAYING_DEAD_FLAG, true)
        until = cx.world.tick + maxOf(duration, 0)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(PLAYING_DEAD_FLAG, false)
        mob.brain.target = null
    }
}

/** `minecraft:drying_out_timer`: its time out of water, a water bottle's refill, and its events. */
data class DryingOut(val total: Int, val refill: Int, val driedOut: Trigger?, val stopped: Trigger?, val recovered: Trigger?)

/** A drying-out timer's run: the ticks left, and where it stands. */
class Drying(var left: Int, var state: State) {
    enum class State { DRYING_OUT, DRIED_OUT, IN_WATER }
}

/**
 * The timer's tick, as Basalt's: in water or rain it stops drying out for
 * good; a water bottle's splash puts back its refill time, up to the
 * total, and ends a dry spell; else it counts down, and at the end it's
 * dried out. Returns the trigger to fire, if any.
 */
internal fun dryingTick(timer: DryingOut, drying: Drying, wet: Boolean, alive: Boolean, splashed: Boolean): Trigger? {
    if (!alive || drying.state == Drying.State.IN_WATER) return null
    if (wet) {
        drying.state = Drying.State.IN_WATER
        return timer.stopped
    }
    var fired: Trigger? = null
    if (timer.refill != 0 && splashed) {
        drying.left = minOf(drying.left + timer.refill, timer.total)
        if (drying.state == Drying.State.DRIED_OUT) {
            drying.state = Drying.State.DRYING_OUT
            fired = timer.recovered
        }
    }
    if (drying.left > 0) {
        drying.left--
        if (drying.left > 0) return fired
    }
    if (drying.state == Drying.State.DRYING_OUT) {
        drying.state = Drying.State.DRIED_OUT
        return timer.driedOut
    }
    return fired
}

/** Jump boost's level on it, for `jump_to_block`'s leap. */
internal fun GoalMob.jumpBoost() = effectLevel(JUMP_BOOST_EFFECT)
