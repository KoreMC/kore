package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * The enderman's block goals, after Basalt's port of the game's: now and
 * then it picks up a block of its list near it, and puts what it carries
 * down again.
 */

/** A goal's `xz_range` or `y_range`, whole blocks, both ends in. */
private fun span(v: JsonElement?, fallback: Pair<Int, Int>): IntRange {
    val o = v as? JsonObject ?: return fallback.first..fallback.second
    return o["min"].int(fallback.first)..o["max"].int(fallback.second)
}

private fun IntRange.draw(random: kotlin.random.Random) = if (last > first) first + random.nextInt(last - first + 1) else first

/** A spot near the mob for a block goal: its x, y and z offsets drawn in that order. */
private fun spot(mob: GoalMob, cx: GoalContext, xz: IntRange, y: IntRange): IntArray {
    val p = mob.mover.position
    val x = floorOf(p[0]) + xz.draw(cx.random)
    val dy = floorOf(p[1]) + y.draw(cx.random)
    val z = floorOf(p[2]) + xz.draw(cx.random)
    return intArrayOf(x, dy, z)
}

/** Whether nothing stands between the mob's eyes and the middle of the block at [at] but that block. */
private fun seesBlock(mob: GoalMob, cx: GoalContext, at: IntArray): Boolean {
    val from = mob.mover.eye()
    val to = floatArrayOf(at[0] + 0.5f, at[1] + 0.5f, at[2] + 0.5f)
    val steps = (kotlin.math.sqrt((0..2).sumOf { ((to[it] - from[it]) * (to[it] - from[it])).toDouble() }) / 0.2).toInt().coerceAtLeast(1)
    for (i in 0 until steps) {
        val t = i.toFloat() / steps
        val x = floorOf(from[0] + (to[0] - from[0]) * t)
        val y = floorOf(from[1] + (to[1] - from[1]) * t)
        val z = floorOf(from[2] + (to[2] - from[2]) * t)
        if (x == at[0] && y == at[1] && z == at[2]) return true
        if (cx.terrain.block(x, y, z)?.solid == true) return false
    }
    return true
}

/** `behavior.take_block`: with nothing in hand, now and then it picks up a block of its list near it that it can see. */
class TakeBlockGoal(v: JsonElement?) : Goal(0) {
    private val blocks = v.at("blocks").list.orEmpty().mapNotNull { it.text?.let(::namespaced) }.toSet()
    private val xz = span(v.at("xz_range"), -2 to 2)
    private val y = span(v.at("y_range"), 0 to 3)
    private val chance = v.at("chance").float(1f)
    private val griefing = v.at("affected_by_griefing_rule").boolean(true)
    private val lineOfSight = v.at("requires_line_of_sight").boolean(true)

    override fun canUse(mob: GoalMob, cx: GoalContext) =
        mob.heldItem == AIR && !(griefing && !cx.world.mobGriefing) && chance > 0f && (chance >= 1f || cx.random.nextFloat() < chance)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val at = spot(mob, cx, xz, y)
        val block = cx.terrain.block(at[0], at[1], at[2]) ?: return
        if (block.name == AIR || blocks.isNotEmpty() && block.name !in blocks) return
        if (lineOfSight && !seesBlock(mob, cx, at)) return
        cx.acts += GoalAct.TakeBlock(at[0], at[1], at[2])
    }
}

/** `behavior.place_block`: now and then it puts what it carries down near it, on air over a solid block. */
class PlaceBlockGoal(v: JsonElement?) : Goal(0) {
    private val xz = span(v.at("xz_range"), -2 to 2)
    private val y = span(v.at("y_range"), 0 to 3)
    private val chance = v.at("chance").float(1f)
    private val griefing = v.at("affected_by_griefing_rule").boolean(true)

    override fun canUse(mob: GoalMob, cx: GoalContext) =
        mob.heldItem != AIR && !(griefing && !cx.world.mobGriefing) && chance > 0f && (chance >= 1f || cx.random.nextFloat() < chance)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val at = spot(mob, cx, xz, y)
        if (cx.terrain.block(at[0], at[1], at[2])?.name != AIR) return
        val below = cx.terrain.block(at[0], at[1] - 1, at[2]) ?: return
        if (below.name == AIR || !below.solid) return
        cx.acts += GoalAct.PlaceBlock(at[0], at[1], at[2])
    }
}
