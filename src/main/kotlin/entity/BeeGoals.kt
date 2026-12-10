package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/*
 * The bee's goals, as Basalt ports BDS's: move_to_block, which takes a bee
 * to a flower and to its hive; move_towards_home_restriction, which brings
 * a mob that strayed back towards its home; and the timer flags, which
 * raise an actor flag a while. A trigger a goal fires at a block it went
 * to has that block as its `block`: one aimed at the block goes to it, as
 * a bee's going into its hive does.
 */

internal fun triggerList(value: JsonElement?): List<Trigger> = when (value) {
    null -> emptyList()
    is JsonArray -> value.mapNotNull(Trigger::parse)
    else -> listOfNotNull(Trigger.parse(value))
}

/**
 * A trigger fired with the block at [at] as its `block` subject: one aimed
 * at the mob runs its event, one aimed at the block goes to the block,
 * which only a beehive takes.
 */
internal fun GoalMob.fireAtBlock(cx: GoalContext, trigger: Trigger, at: IntArray) {
    val block = cx.terrain.block(at[0], at[1], at[2])
    val name = block?.name ?: "minecraft:air"
    val water = block?.let { cx.terrain.fluid(at[0], at[1], at[2])?.fluid == Fluid.WATER || it.fluid == Fluid.WATER } == true
    when (trigger.target) {
        Subject.SELF -> runTriggerAtBlock(trigger, name, water)
        Subject.BLOCK -> if (trigger.filters == null || passesWithBlock(trigger.filters, name, water)) cx.acts += GoalAct.BlockEvent(at[0], at[1], at[2], trigger.event)
        else -> {}
    }
}

/** MoveToBlockGoal's failed ticks before it gives up, the rest after a bad or stuck path, and the squared slack on its reach and path end tests. */
private const val MAX_FAILS = 1200
private const val MOVE_COOLDOWN = 160
private const val NEAR = 1.1f

/**
 * `behavior.move_to_block`: the mob goes to a block of a list, fires
 * on_reach there and on_stay_completed once it has stayed.
 */
class MoveToBlockGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val range = v.at("search_range").int(0)
    private val height = v.at("search_height").int(1)
    private val interval = v.at("tick_interval").int(20)
    private val stay = (v.at("stay_duration").float(0f) * 20f).toInt()
    private val radius2 = v.at("goal_radius").float(0.5f).let { it * it }
    private val chance = v.at("start_chance").float(1f)
    private val random = v.at("target_selection_method").text?.equals("random", ignoreCase = true) == true
    private val offset = (v.at("target_offset") as? JsonArray)?.let { a -> FloatArray(3) { a.getOrNull(it).float(0f) } } ?: FloatArray(3)
    private val onReach = triggerList(v.at("on_reach"))
    private val onStayCompleted = triggerList(v.at("on_stay_completed"))
    private val blocks = when (val b = v.at("target_blocks")) {
        is JsonArray -> b.mapNotNull { it.text }
        else -> listOfNotNull(b.text)
    }.map(::blockId).toSet()
    private val filters = Filter.of(v.at("target_block_filters"))
    private var target = IntArray(3)
    private var cooldown = 0
    private var wait = 0
    private var reached = false
    private var fired = false
    private var reachTime = 0
    private var fails = 0
    private var lastStart = IntArray(3)

    private fun listed(block: BlockFacts) = block.name in blocks

    /** The region search for its blocks, then a random hit or the nearest. */
    private fun find(mob: GoalMob, cx: GoalContext): Boolean {
        val p = mob.mover.position
        val hits = regionSearch(cx.terrain, intArrayOf(floorOf(p[0]), floorOf(p[1]), floorOf(p[2])), range, height, ::listed)
        if (hits.isEmpty()) return false
        target = if (random) hits[cx.random.nextInt(hits.size)].first else hits.minBy { it.second }.first
        return true
    }

    /** The block filters pass, and the block is still one of the list. */
    private fun valid(mob: GoalMob, cx: GoalContext): Boolean {
        val block = cx.terrain.block(target[0], target[1], target[2]) ?: return false
        if (filters != null) {
            val water = cx.terrain.fluid(target[0], target[1], target[2])?.fluid == Fluid.WATER || block.fluid == Fluid.WATER
            if (!mob.passesWithBlock(filters, block.name, water)) return false
        }
        return listed(block)
    }

    private fun centre() = FloatArray(3) { target[it] + 0.5f }

    private fun aim() = centre().let { c -> FloatArray(3) { c[it] + offset[it] } }

    /** The squared distance from the aimed point to the middle of the mob's box. */
    private fun distance(mob: GoalMob): Float {
        val p = mob.mover.position
        return dist2(aim(), floatArrayOf(p[0], p[1] + mob.mover.height * 0.5f, p[2]))
    }

    /** The last node of the path in hand isn't on the target block. */
    private fun endOff(mob: GoalMob): Boolean {
        val end = mob.mover.nav.heldEnd() ?: IntArray(3)
        return dist2(FloatArray(3) { end[it] + 0.5f }, centre()) > NEAR
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cooldown != 0) {
            cooldown--
            return false
        }
        if (wait > 0) {
            wait--
            return false
        }
        wait = interval + cx.random.nextInt(maxOf(interval, 1))
        return chance >= cx.random.nextFloat() && find(mob, cx)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (radius2 + NEAR <= distance(mob)) {
            if (!mob.mover.nav.held) return false
            if (endOff(mob)) {
                cooldown = MOVE_COOLDOWN
                return false
            }
        } else if (reachTime > stay) {
            return false
        }
        if (cooldown != 0 || fails > MAX_FAILS) return false
        return valid(mob, cx)
    }

    private fun walk(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, aim(), speed)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        walk(mob, cx)
        val p = mob.mover.position
        lastStart = intArrayOf(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
        reachTime = 0
        fails = 0
        fired = false
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        fails = 0
    }

    /** A new path, and the rest when it starts where the last one did. */
    private fun repath(mob: GoalMob, cx: GoalContext) {
        walk(mob, cx)
        val start = mob.mover.nav.heldStart()
        val stuck = when {
            start == null -> true
            !start.contentEquals(lastStart) -> {
                lastStart = start
                false
            }
            else -> true
        }
        if (stuck) cooldown = MOVE_COOLDOWN
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (!fired && reached) {
            onReach.forEach { mob.fireAtBlock(cx, it, target) }
            fired = true
        }
        if (reached && reachTime >= stay) onStayCompleted.forEach { mob.fireAtBlock(cx, it, target) }
        // A path followed to its end is still in hand, and still judged.
        val nav = mob.mover.nav
        val wanted = mob.mover.controls.wanted != null
        if (nav.held) {
            if (endOff(mob)) {
                cooldown = MOVE_COOLDOWN
                return
            }
            if (distance(mob) > radius2) {
                reached = false
                fails++
                if (nav.done && !wanted) repath(mob, cx)
            }
        }
        if (radius2 + NEAR >= distance(mob)) {
            reached = true
            reachTime++
        } else if (nav.done && !wanted) {
            repath(mob, cx)
        }
    }
}

/**
 * `behavior.move_towards_home_restriction`: outside its home's radius, the
 * mob walks to a random spot on the way back.
 */
class TowardsHomeGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private var to = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val centre = mob.home ?: return false
        val radius = mob.traits.home?.radius ?: -1
        val p = mob.mover.position
        if (radius != 0) {
            val at = intArrayOf(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
            val d2 = (0..2).sumOf { (centre[it] - at[it]).toLong() * (centre[it] - at[it]) }
            if (d2 < radius.toLong() * radius) return false
        }
        val towards = FloatArray(3) { centre[it] - p[it] }
        to = mob.randomPosition(cx, TOWARDS_XZ, TOWARDS_Y, towards) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }

    private companion object {
        /** The restriction goals' search: 16 across, 7 up or down. */
        const val TOWARDS_XZ = 16
        const val TOWARDS_Y = 7
    }
}

/**
 * `behavior.timer_flag_1` to `_3`: actor flag 115, 116 or 117 raised for a
 * random time, then a random cooldown before it may run again.
 */
class TimerFlagGoal(which: Int, v: JsonElement?) : Goal(0) {
    private val flag = TIMER_FLAG_1 + which - 1
    private val cooldown = v.at("cooldown_range").secondsRange(0f to 0f)
    private val duration = v.at("duration_range").secondsRange(0f to 0f)
    private val onStart = Trigger.parse(v.at("on_start"))
    private val onEnd = Trigger.parse(v.at("on_end"))
    private var ready = 0L
    private var until = 0L

    /** The low end plus a roll below the span, past a span of one. */
    private fun between(cx: GoalContext, range: Pair<Int, Int>) =
        if (range.first < range.second - 1) range.first + cx.random.nextInt(range.second - range.first) else range.first

    override fun canUse(mob: GoalMob, cx: GoalContext) = cx.world.tick > ready

    override fun canContinue(mob: GoalMob, cx: GoalContext) = cx.world.tick <= until

    override fun start(mob: GoalMob, cx: GoalContext) {
        onStart?.let(mob::runTrigger)
        mob.brain.setFlag(flag, true)
        until = cx.world.tick + between(cx, duration)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        onEnd?.let(mob::runTrigger)
        mob.brain.setFlag(flag, false)
        ready = cx.world.tick + between(cx, cooldown)
    }

    private companion object {
        /** Actor flags 115 to 117, TimerFlag1 to 3. */
        const val TIMER_FLAG_1 = 115
    }
}
