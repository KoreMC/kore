package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.max

/*
 * A farmer's and a librarian's block goals, after Basalt's port of the
 * game's: `harvest_farm_block` breaks grown crops and plants seeds from its
 * inventory on empty farmland, `fertilize_farm_block` uses its bone meal
 * on crops still growing, and `inspect_bookshelf` stands by a bookshelf
 * and looks at it.
 */

/** How fast the farm goals turn to look, and the bookshelf's. */
private const val FARM_TURN = 10f
private const val BOOKSHELF_TURN = 40f

/** The crops a farmer harvests and fertilizes, grown at growth 7. */
private val CROPS = setOf("minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroot")
private const val GROWN = 7
private const val FARMLAND = "minecraft:farmland"
private const val BOOKSHELF = "minecraft:bookshelf"

/** What a farmer plants, by item, and the crop each grows. */
val FARM_SEEDS = mapOf(
    "minecraft:wheat_seeds" to "minecraft:wheat",
    "minecraft:beetroot_seeds" to "minecraft:beetroot",
    "minecraft:carrot" to "minecraft:carrots",
    "minecraft:potato" to "minecraft:potatoes",
)
const val BONE_MEAL = "minecraft:bone_meal"

private fun named(cx: GoalContext, at: IntArray, name: String) = cx.terrain.block(at[0], at[1], at[2])?.name == name

/** A crop at a block, and whether it's grown; null for none. */
private fun crop(cx: GoalContext, x: Int, y: Int, z: Int): Boolean? {
    val block = cx.terrain.block(x, y, z)?.takeIf { it.name in CROPS } ?: return null
    return ((block.properties["growth"] as? Number)?.toInt() ?: 0) >= GROWN
}

private fun air(cx: GoalContext, x: Int, y: Int, z: Int) = cx.terrain.block(x, y, z)?.isAir ?: true

private fun lookAtFarm(mob: GoalMob, at: IntArray) = mob.mover.lookAt(floatArrayOf(at[0] + 0.5f, at[1] + 1f, at[2] + 0.5f), FARM_TURN, MAX_HEAD_PITCH)

private fun seconds(v: JsonElement?, key: String, fallback: Float) = (v.at(key).float(fallback) * 20f).toInt()

/**
 * The walk to the farmland: to its own block's middle, as Kore's pathfinder
 * stands a mob on farmland in the farmland's block, as on a slab; a walk to
 * the block over it would end beside the field.
 */
private fun MoveToBlock.walkOnto(mob: GoalMob, cx: GoalContext) {
    val t = targetBlock()
    mob.mover.moveTo(cx.finder, cx.terrain, floatArrayOf(t[0] + 0.5f, t[1].toFloat(), t[2] + 0.5f), speed)
}

/** `behavior.harvest_farm_block`: a farmer harvests grown crops, and plants seeds on empty farmland. */
class HarvestFarmGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(0.5f), v.at("goal_radius").float(1.5f))
    private val range = v.at("search_range").int(16)
    private val height = v.at("search_height").int(1)
    private val beforeSearch = seconds(v, "max_seconds_before_search", 1f)
    private val searchWait = seconds(v, "search_cooldown_max_seconds", 8f)
    private val newTask = seconds(v, "seconds_until_new_task", 0.5f)
    private var wait = 0
    private var seed: Int? = null
    private var harvest: Boolean? = null

    /** Farmland with room to plant, or with a grown crop. */
    private fun valid(cx: GoalContext, seeds: Boolean, at: IntArray): Boolean {
        if (!named(cx, at, FARMLAND)) return false
        return (seeds && air(cx, at[0], at[1] + 1, at[2])) || crop(cx, at[0], at[1] + 1, at[2]) == true
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (base.resting()) return false
        if (wait > 0) {
            wait--
            return false
        }
        wait = cx.random.nextInt(max(beforeSearch, 1))
        if (mob.traits.inventory == null || !cx.world.mobGriefing) return false
        harvest = null
        seed = mob.slotOf(FARM_SEEDS.keys)
        val seeds = seed != null
        if (base.findBlock(mob, cx, range, height, valid = { valid(cx, seeds, it) })) {
            val t = base.targetBlock()
            if (seeds && air(cx, t[0], t[1] + 1, t[2])) {
                harvest = false
                return true
            }
            if (crop(cx, t[0], t[1] + 1, t[2]) == true) {
                harvest = true
                return true
            }
        }
        wait = cx.random.nextInt(max(searchWait, 1))
        return false
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = harvest != null && base.keep(mob, valid(cx, seed != null, base.targetBlock()))

    override fun start(mob: GoalMob, cx: GoalContext) {
        base.walkOnto(mob, cx)
        base.beginFrom(mob)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)

    /** A grown crop is harvested even with no seeds; only the planting needs them. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx) { m, c -> base.walkOnto(m, c) }
        val t = base.targetBlock()
        lookAtFarm(mob, t)
        if (!base.reached) return
        val (x, y, z) = Triple(t[0], t[1] + 1, t[2])
        if (harvest == true) {
            if (crop(cx, x, y, z) != true) {
                harvest = null
                wait = newTask
                return
            }
            cx.acts += GoalAct.Harvest(x, y, z)
        }
        val slot = seed
        wait = when {
            slot != null -> {
                cx.acts += GoalAct.Plant(x, y, z, slot)
                newTask
            }
            harvest == false -> 0
            else -> newTask
        }
        harvest = null
    }
}

/** `behavior.fertilize_farm_block`: a farmer uses bone meal on crops still growing. */
class FertilizeFarmGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(0.5f), v.at("goal_radius").float(1.5f))
    private val range = v.at("search_range").int(1)
    private val height = v.at("search_height").int(1)
    private val count = v.at("search_count").int(9)
    private val most = v.at("max_fertilizer_usage").int(1)
    private val searchWait = seconds(v, "search_cooldown_max_seconds", 8f)
    private var next = 0L
    private var slot: Int? = null
    private var used = 0

    /** Farmland under a crop still growing. */
    private fun valid(cx: GoalContext, at: IntArray) = named(cx, at, FARMLAND) && crop(cx, at[0], at[1] + 1, at[2]) == false

    private fun rest(cx: GoalContext) {
        next = cx.world.tick + cx.random.nextInt(max(searchWait, 1))
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (base.resting() || cx.world.tick < next) return false
        rest(cx)
        if (mob.traits.inventory == null || !cx.world.mobGriefing) return false
        slot = mob.slotOf(setOf(BONE_MEAL)) ?: return false
        return if (count > 0) base.findRandom(mob, cx, range, height, count, valid = { valid(cx, it) })
        else base.findBlock(mob, cx, range, height, valid = { valid(cx, it) })
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = slot != null && used < most && base.keep(mob, valid(cx, base.targetBlock()))

    override fun start(mob: GoalMob, cx: GoalContext) {
        base.walkOnto(mob, cx)
        base.beginFrom(mob)
        used = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        base.stop(mob)
        rest(cx)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx) { m, c -> base.walkOnto(m, c) }
        val t = base.targetBlock()
        lookAtFarm(mob, t)
        val slot = slot?.takeIf { base.reached } ?: return
        if (crop(cx, t[0], t[1] + 1, t[2]) != false) {
            this.slot = null
            return
        }
        cx.acts += GoalAct.Fertilize(t[0], t[1] + 1, t[2], slot)
        used++
    }
}

/** The sides a librarian stands on, from a random start. */
private val SIDES = arrayOf(-1 to 0, 0 to -1, 1 to 0, 0 to 1)

/** `behavior.inspect_bookshelf`: a librarian stands by a bookshelf and looks at it. */
class InspectBookshelfGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0f))
    private val range = v.at("search_range").int(0)
    private val height = v.at("search_height").int(0)
    private var shelf = IntArray(3)

    /** A bookshelf, then a side of it on the ground in reach. */
    private fun find(mob: GoalMob, cx: GoalContext): Boolean {
        if (!base.findBlock(mob, cx, range, height, valid = { named(cx, it, BOOKSHELF) }, reach = { true })) return false
        shelf = base.targetBlock()
        val start = cx.random.nextInt(SIDES.size)
        val reach = (range * range).toFloat()
        for (i in SIDES.indices) {
            val (dx, dz) = SIDES[(start + i) % SIDES.size]
            val x = shelf[0] + dx
            val z = shelf[2] + dz
            val y = heightAt(cx.terrain, x, z)
            if (named(cx, intArrayOf(x, y - 1, z), BOOKSHELF)) continue
            val at = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())
            if (reach > dist2(mob.mover.position, at)) {
                base.aim = at
                return true
            }
        }
        return false
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = base.canStart(cx) && find(mob, cx)

    override fun canContinue(mob: GoalMob, cx: GoalContext) = named(cx, shelf, BOOKSHELF)

    override fun start(mob: GoalMob, cx: GoalContext) = base.begin(mob, cx)

    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx)
        mob.mover.lookAt(floatArrayOf(shelf[0] + 0.5f, shelf[1] + 0.5f, shelf[2] + 0.5f), BOOKSHELF_TURN, MAX_HEAD_PITCH)
    }
}
