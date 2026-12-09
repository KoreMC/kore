package org.koremc.entity

import kotlin.math.floor

/** One stroll start in this many tries hides instead. */
private const val MERGE_CHANCE = 10
/** Ticks from the hit to its friends waking. */
private const val WAKE_DELAY = 20
/** How long a hit counts as the last hurt by a mob. */
private const val HURT_MEMORY = 100L
/** The six facings, as BDS orders them: down, up, north, south, west, east. */
private val FACINGS = arrayOf(intArrayOf(0, -1, 0), intArrayOf(0, 1, 0), intArrayOf(0, 0, -1), intArrayOf(0, 0, 1), intArrayOf(-1, 0, 0), intArrayOf(1, 0, 0))

/** The infested block that hides in [name], if silverfish hide in it. */
fun infestedOf(name: String): String? = when (name) {
    "minecraft:stone", "minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:mossy_stone_bricks",
    "minecraft:cracked_stone_bricks", "minecraft:chiseled_stone_bricks", "minecraft:deepslate",
    -> "minecraft:infested_" + name.removePrefix("minecraft:")
    else -> null
}

/** The block an infested block passes for. */
fun hostOf(name: String): String? = name.takeIf { it.startsWith("minecraft:infested_") }?.let { "minecraft:" + it.removePrefix("minecraft:infested_") }?.takeIf { infestedOf(it) != null }

/**
 * `behavior.silverfish_merge_with_stone`, after Basalt's: idle, with mob
 * griefing on, one try in ten picks a side and hides in the block there if
 * silverfish hide in it; else it strolls as `random_stroll`'s defaults.
 */
class SilverfishMergeGoal : Goal(MOVE) {
    private val stroll = StrollGoal()
    private var spot = IntArray(3)
    private var merging = false

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.brain.target != null || !mob.mover.nav.done) return false
        if (cx.world.mobGriefing && cx.random.nextInt(MERGE_CHANCE) == 0) {
            val p = mob.mover.position
            val (dx, dy, dz) = FACINGS[cx.random.nextInt(FACINGS.size)].let { Triple(it[0], it[1], it[2]) }
            spot = intArrayOf(floor(p[0]).toInt() + dx, floor(p[1] + 0.5f).toInt() + dy, floor(p[2]).toInt() + dz)
            if (cx.terrain.block(spot[0], spot[1], spot[2])?.name?.let(::infestedOf) != null) {
                merging = true
                return true
            }
        }
        merging = false
        return stroll.canUse(mob, cx)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !merging && stroll.canContinue(mob, cx)

    override fun start(mob: GoalMob, cx: GoalContext) {
        if (!merging) return stroll.start(mob, cx)
        val infested = cx.terrain.block(spot[0], spot[1], spot[2])?.name?.let(::infestedOf) ?: return
        cx.acts += GoalAct.Hide(spot[0], spot[1], spot[2], infested)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = stroll.stop(mob, cx)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (!merging) stroll.tick(mob, cx)
    }
}

/**
 * `behavior.silverfish_wake_up_friends`, after Basalt's: hit, it counts
 * down a second, then the infested blocks around it give up their silverfish.
 */
class SilverfishWakeGoal : Goal(0) {
    private var countdown = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val hurt = mob.brain.hurtBy?.let { (id, at) -> cx.world.tick - at <= HURT_MEMORY && cx.world.find(id) != null } == true
        if (hurt) {
            if (countdown <= 0) countdown = WAKE_DELAY
            return true
        }
        return countdown > 0
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val left = countdown--
        if (left <= 1) {
            val p = mob.mover.position
            cx.acts += GoalAct.WakeFriends(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())
        }
    }
}
