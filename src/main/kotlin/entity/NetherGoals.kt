package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.floor

/*
 * The goals the Nether's mobs bring, after Basalt's ports of the game's: a
 * hoglin's running from warped fungus, portals and respawn anchors, a
 * strider's bobbing at the top of the lava it walks, and a piglin's
 * admiring gold, bartering it, and loading its crossbow.
 */

/** How far across and up and down `behavior.avoid_block` looks for a spot to flee to. */
private const val AVOID_ACROSS = 16
private const val AVOID_UP = 7

/**
 * `behavior.avoid_block`: every `tick_interval` to twice it, the nearest
 * (or a random) block of its list within `search_range` across and
 * `search_height` up and down is run from, to a spot no nearer it it can
 * reach, sprinting while it's within range. It drops its target as it
 * goes, and its `on_escape` runs once it's away.
 */
class AvoidBlockGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val walk = v.at("walk_speed_modifier").float(1f)
    private val sprint = v.at("sprint_speed_modifier").float(1f)
    private val range = v.at("search_range").int(0)
    private val height = v.at("search_height").int(0)
    private val interval = v.at("tick_interval").int(1)
    private val random = v.at("target_selection_method").text.equals("random", ignoreCase = true)
    private val blocks = v.at("target_blocks").strings().map { if (':' in it) it else "minecraft:$it" }.toSet()
    private val escape = v.at("on_escape").objects().mapNotNull { it.trigger() }
    private val sound = v.at("avoid_block_sound").text
    private val soundInterval = v.at("sound_interval").range(3f to 8f)
    private var block = IntArray(3)
    private var flee = FloatArray(3)
    private var nextCheck = 0L
    private var nextSound = 0L

    private fun find(mob: GoalMob, cx: GoalContext): Boolean {
        val p = mob.mover.position
        val hits = regionSearch(cx.terrain, intArrayOf(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt()), range, height) { it.name in blocks }
        if (hits.isEmpty()) return false
        block = if (random) hits[cx.random.nextInt(hits.size)].first else hits.minBy { it.second }.first
        return true
    }

    private fun gap(x: Float, y: Float, z: Float): Int {
        val dx = floor(x).toInt() - block[0]
        val dy = floor(y).toInt() - block[1]
        val dz = floor(z).toInt() - block[2]
        return dx * dx + dy * dy + dz * dz
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val now = cx.world.tick
        if (nextCheck > now || !find(mob, cx)) return false
        val every = maxOf(interval, 1)
        nextCheck = now + every + cx.random.nextInt(every)
        val from = floatArrayOf(block[0] + 0.5f, block[1] + 0.5f, block[2] + 0.5f)
        flee = mob.awayPosition(cx, AVOID_ACROSS, AVOID_UP, from) ?: return false
        val p = mob.mover.position
        if (gap(flee[0], flee[1], flee[2]) < gap(p[0], p[1], p[2])) return false
        return mob.mover.pathEndTo(cx.finder, flee) != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, flee, walk)
        mob.brain.target = null
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.nav.speed = walk
        escape.forEach(mob::runTrigger)
        mob.brain.target = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val near = (range * range).toFloat() > dist2(mob.mover.position, floatArrayOf(block[0].toFloat(), block[1].toFloat(), block[2].toFloat()))
        mob.mover.nav.speed = if (near) sprint else walk
        val now = cx.world.tick
        if (nextSound < now) {
            sound?.let { cx.acts += GoalAct.Sound(it) }
            val (low, high) = soundInterval
            nextSound = now + (((high - low) * cx.random.nextFloat() + low) * 20f).toLong()
        }
    }
}

/** Where `behavior.rise_to_liquid_level` starts looking for the top, over its box's bottom, and the step it climbs by. */
private const val RISE_SCAN_START = 0.5f
private const val RISE_SCAN_STEP = 0.1f
private const val RISE_SURFACE = 0.75f
/** How near the level it wants it's left alone. */
private const val RISE_DEAD_ZONE = 0.4f
/** From this depth the liquid falls and fills its block. */
private const val RISE_FULL_DEPTH = 8

/**
 * `behavior.rise_to_liquid_level`: in water or lava it finds the top of the
 * liquid over the middle of its box and rises by `rise_delta` a tick, or
 * sinks by `sink_delta`, until its bottom is `liquid_y_offset` under the
 * level, give or take, as a strider stands in lava.
 */
class RiseToLiquidLevelGoal(v: JsonElement?) : Goal(JUMP) {
    private val yOffset = v.at("liquid_y_offset").float(0f)
    private val rise = v.at("rise_delta").float(0f)
    private val sink = v.at("sink_delta").float(0f)

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.mover.inWater || mob.mover.inLava

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        if (!m.inWater && !m.inLava) return
        val box = m.bounds()
        val x = floor((box[0] + box[3]) * 0.5f).toInt()
        val z = floor((box[2] + box[5]) * 0.5f).toInt()
        fun liquid(y: Float): BlockFacts? {
            val at = floor(y).toInt()
            return cx.terrain.block(x, at, z)?.takeIf { it.fluid != null } ?: cx.terrain.fluid(x, at, z)?.takeIf { it.fluid != null }
        }
        var top = -1f
        var y = box[1] + RISE_SCAN_START
        while (liquid(y) != null) {
            top = y
            y += RISE_SCAN_STEP
        }
        val depth = liquid(top)?.depth ?: RISE_FULL_DEPTH
        val h = if (depth < RISE_FULL_DEPTH) (depth + 1).toFloat() else 1f
        val want = top + (h / -9f + 1f) - RISE_SURFACE - yOffset
        when {
            abs(box[1] - want) <= RISE_DEAD_ZONE -> m.velocity[1] = 0f
            box[1] > want -> m.velocity[1] -= sink
            else -> m.velocity[1] += rise
        }
    }
}

/**
 * A piglin's hands as `minecraft:admire_item` and `minecraft:barter` have
 * them, after Basalt's port of the game's: whether it's admiring what it
 * holds up, till when, and a barter due, now or once it's done admiring.
 */
class Hands {
    var admiring = false
    var end = 0L
    var barter = false
    var barterAfter = false
}

/** Whether [mob] was hurt by anything within [ticks] of [now]. */
internal fun GoalMob.recentlyHurt(ticks: Int, now: Long) = brain.hurtBy?.let { (_, at) -> now < at + maxOf(ticks, 0) } == true

/**
 * `behavior.admire_item`: with something to admire, and not just hurt, it
 * holds it up in its other hand until its time's up, its sound now and
 * then; then it puts it away, and a barter that waited begins.
 */
class AdmireItemGoal(v: JsonElement?) : Goal(0) {
    private val sound = v.at("admire_item_sound").nonEmptyText()
    private val soundInterval = v.at("sound_interval").range(0f to 0f)
    private val onStart = v.at("on_admire_item_start").trigger()
    private val onStop = v.at("on_admire_item_stop").trigger()
    private var nextSound = 0L

    override fun canUse(mob: GoalMob, cx: GoalContext) =
        mob.hands?.admiring == true && !mob.recentlyHurt(mob.traits.admire?.cooldown ?: 0, cx.world.tick)

    override fun start(mob: GoalMob, cx: GoalContext) {
        cx.acts += GoalAct.Admire(true)
        onStart?.let(mob::runTrigger)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        cx.acts += GoalAct.Admire(false)
        onStop?.let(mob::runTrigger)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val now = cx.world.tick
        mob.hands?.let { if (it.admiring && it.end < now) it.admiring = false }
        if (nextSound >= now) return
        sound?.let { cx.acts += GoalAct.Sound(it) }
        val (low, high) = soundInterval
        nextSound = now + ((low + (high - low) * cx.random.nextFloat()) * 20f).toLong()
    }
}

/** `behavior.barter`: what it was handed is bartered, its barter table's loot thrown out, unless it was just hurt, which drops the barter. */
class BarterGoal : Goal(0) {
    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val hands = mob.hands ?: return false
        if (mob.recentlyHurt(mob.traits.barter?.cooldown ?: 0, cx.world.tick)) {
            hands.barter = false
            return false
        }
        return hands.barter
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (mob.traits.barter != null) cx.acts += GoalAct.Barter
        mob.hands?.barter = false
    }
}

/** How long a mob draws a crossbow before it's loaded, in ticks, as the game's crossbow without Quick Charge. */
private const val CROSSBOW_LOAD_TICKS = 25

/**
 * `behavior.charge_held_item`: with a target and an unloaded crossbow in
 * hand, it draws it for the crossbow's load time, with its sounds, and
 * loads it with one of the goal's items, as a piglin's. A loaded crossbow
 * is what its ranged attack shoots.
 */
class ChargeHeldItemGoal(v: JsonElement?) : Goal(0) {
    private val items = v.at("items").strings()
    private var timer = 0

    private fun unloaded(mob: GoalMob) = mob.heldItem == CROSSBOW && !mob.crossbowLoaded

    override fun canUse(mob: GoalMob, cx: GoalContext) = unloaded(mob) && items.isNotEmpty() && mob.brain.target?.let(cx.world::find) != null

    override fun canContinue(mob: GoalMob, cx: GoalContext) = unloaded(mob)

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = CROSSBOW_LOAD_TICKS
        mob.loadingItem(true)
        cx.acts += GoalAct.LevelSound("crossbow.loading.start")
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        timer = 0
        mob.loadingItem(false)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        timer--
        if (timer == CROSSBOW_LOAD_TICKS / 2) cx.acts += GoalAct.LevelSound("crossbow.loading.middle")
        if (timer > 0) return
        cx.acts += GoalAct.LoadCrossbow(items[cx.random.nextInt(items.size)].let { if (':' in it) it else "minecraft:$it" })
        cx.acts += GoalAct.LevelSound("crossbow.loading.end")
    }
}

internal const val CROSSBOW = "minecraft:crossbow"
