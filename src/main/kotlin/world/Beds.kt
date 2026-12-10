package org.koremc.world

import org.koremc.registry.AIR
import kotlin.random.Random

/*
 * Sleeping in beds, as Basalt ports BDS 1.26.60's BedBlock,
 * Player::startSleepInBed and the ServerPlayerSleepManager: using a bed
 * at night or in a thunderstorm sets the player's spawn and lies them
 * down, and once enough of those online have slept long enough, the night
 * and the weather end.
 */

internal const val BED = "minecraft:bed"
internal const val STRAW_BED = "minecraft:straw_bed"
/** The cardinal state's values in `direction`'s order. */
private val CARDINALS = listOf("south", "west", "north", "east")
private const val OCCUPIED = "occupied_bit"
/** The way each `direction` points: south, west, north, east. */
private val STEPS = arrayOf(intArrayOf(0, 1), intArrayOf(-1, 0), intArrayOf(0, -1), intArrayOf(1, 0))
/** The yaw a sleeper lies at for each `direction`. */
internal val SLEEP_YAWS = floatArrayOf(0f, 90f, -180f, -90f)
/** How dark the sky must be to sleep: nights, and darker storms. */
private const val SLEEP_DARKNESS = 4
/** The ticks in bed before a sleeper has slept enough for the night to end. */
internal const val SLEEP_TICKS = 100
/** How far from a bed's head a player may sleep in it: 3 across, 4 up or down. */
internal const val BED_REACH_SIDE = 3f
internal const val BED_REACH_UP = 4f
private const val DAY = 24_000L

fun isBed(name: String?) = name == BED || name == STRAW_BED

private fun Any?.number() = (this as? Number)?.toInt()

/** The way a bed faces, by its `direction`, or a straw bed's cardinal direction. */
internal fun bedDirection(state: org.koremc.registry.BlockState): Int {
    (state.properties[CARDINAL] as? String)?.let { cardinal -> return CARDINALS.indexOf(cardinal).coerceAtLeast(0) }
    return Math.floorMod(state.properties["direction"].number() ?: 0, 4)
}

private fun isHead(state: org.koremc.registry.BlockState) = (state.properties[HEAD_PIECE].number() ?: 0) != 0

private fun step(at: BlockPos, direction: Int, by: Int) = BlockPos(at.x + STEPS[direction][0] * by, at.y, at.z + STEPS[direction][1] * by)

/** The bed whose halves both stand here: its head, its foot, and the head's block. */
internal fun FlatWorld.bedHalves(at: BlockPos): Triple<BlockPos, BlockPos, org.koremc.registry.BlockState>? {
    val block = stateAt(at)?.takeIf { isBed(it.name) } ?: return null
    val otherAt = step(at, bedDirection(block), if (isHead(block)) -1 else 1)
    val other = stateAt(otherAt)?.takeIf { it.name == block.name } ?: return null
    if (bedDirection(other) != bedDirection(block) || isHead(other) == isHead(block)) return null
    return if (isHead(block)) Triple(at, otherAt, block) else Triple(otherAt, at, other)
}

/** Marks the bed at [head] occupied, or not, in both its halves. Returns where blocks changed. */
internal fun FlatWorld.setOccupied(head: BlockPos, occupied: Boolean): List<BlockPos> {
    val (h, f, _) = bedHalves(head) ?: return emptyList()
    val changed = mutableListOf<BlockPos>()
    for (at in listOf(h, f)) {
        val block = stateAt(at) ?: continue
        val value: Any = if (block.properties[OCCUPIED] is Byte) (if (occupied) 1 else 0).toByte() else if (occupied) 1 else 0
        blocks.find(block.name, block.properties + (OCCUPIED to value))?.let {
            this[at] = it
            changed += at
        }
    }
    return changed
}

/** Who sleeps, by entity ID, and the head of their bed; and the ticks since the last of them lay down. */
class Sleepers {
    val beds = LinkedHashMap<Long, BlockPos>()
    var asleepFor = 0
}

/** The game's test of the time to sleep: the sky darkened by 4 or more, at night or in a thunderstorm. */
internal fun FlatWorld.maySleep() = skyDarkening() >= SLEEP_DARKNESS

/** How many of [online] must sleep for the night to end, by `playersSleepingPercentage`. */
internal fun FlatWorld.sleepersNeeded(online: Int): Int {
    val percent = (rules["playersSleepingPercentage"] as? Number)?.toInt() ?: 100
    return maxOf(((maxOf(online, 1) * percent) + 99) / 100, 1)
}

/** The game's last refusal: a monster whose box touches 8 blocks across and 5 up or down from the bed's head. */
internal fun FlatWorld.monstersNear(head: BlockPos): Boolean {
    val low = floatArrayOf(head.x - 8f, head.y - 5f, head.z - 8f)
    val high = floatArrayOf(head.x + 8f, head.y + 5f, head.z + 8f)
    return mobs.any { mob ->
        if (mob.dead || "monster" !in mob.traits.families) return@any false
        val b = mob.mover.bounds()
        (0..2).all { b[it] < high[it] && b[it + 3] > low[it] }
    }
}

/**
 * Ends the night for those who slept through it: the clock goes on to the
 * next sunrise, and with the weather cycle on, rain and thunder stop at
 * once, each drawing a clear spell.
 */
internal fun FlatWorld.skipNight(random: Random) {
    if (rules.doDaylightCycle) time += DAY - Math.floorMod(time, DAY)
    if (rules.doWeatherCycle && (weather.raining || weather.thundering)) setWeather(raining = false, thundering = false, random = random)
}

/** The game's stand-up spots around a bed's head, and how they turn for each facing. */
private val STAND_UP_SPOTS = arrayOf(
    intArrayOf(1, 0, 0), intArrayOf(1, 0, 1), intArrayOf(1, 0, 2), intArrayOf(0, 0, 2), intArrayOf(-1, 0, 2), intArrayOf(-1, 0, 1),
    intArrayOf(-1, 0, 0), intArrayOf(-1, 0, -1), intArrayOf(0, 0, -1), intArrayOf(1, 0, -1), intArrayOf(0, 1, 0), intArrayOf(0, 1, 1),
)
private val STAND_UP_TURN = intArrayOf(2, 3, 0, 1)
/** Blocks nobody is stood up on or in when anywhere else will do. */
private val DANGEROUS = setOf(
    "minecraft:wither_rose", "minecraft:fire", "minecraft:soul_fire", "minecraft:magma", "minecraft:campfire", "minecraft:soul_campfire",
    "minecraft:cactus", "minecraft:sweet_berry_bush", "minecraft:lava", "minecraft:flowing_lava",
)

/**
 * Where someone gets up from the bed at [head]: the first of twelve spots
 * around it, turned for its facing, with something to stand on and room
 * to stand, the safe ones first. Null if there's none.
 */
internal fun FlatWorld.standUpSpot(head: BlockPos): BlockPos? {
    val block = stateAt(head)?.takeIf { isBed(it.name) } ?: return null
    val turn = STAND_UP_TURN[bedDirection(block)]
    var fallback: BlockPos? = null
    for ((x, y, z) in STAND_UP_SPOTS.map { Triple(it[0], it[1], it[2]) }) {
        val (dx, dy, dz) = when (turn) {
            1 -> Triple(-z, y, x)
            2 -> Triple(-x, y, -z)
            3 -> Triple(z, y, -x)
            else -> Triple(x, y, z)
        }
        val at = BlockPos(head.x + dx, head.y + dy, head.z + dz)
        val below = BlockPos(at.x, at.y - 1, at.z)
        if (collisionAt(below).isEmpty()) continue
        val here = stateAt(at) ?: continue
        val inBed = isBed(here.name)
        val portal = here.name == "minecraft:end_portal" || here.name == "minecraft:end_portal_frame"
        if (!inBed && (collisionAt(at).isNotEmpty() || portal)) continue
        if (stateAt(BlockPos(at.x, at.y + 1, at.z))?.name != AIR) continue
        if (inBed && stateAt(BlockPos(at.x, at.y + 2, at.z))?.name != AIR) continue
        if (here.name !in DANGEROUS && stateAt(below)?.name !in DANGEROUS) return at
        if (fallback == null) fallback = at
    }
    return fallback
}

/** What a dead player's bed gives: where to stand, nowhere as it's boxed in (kept), or nothing as it's gone (forgotten). */
sealed interface BedRespawn {
    data class At(val feet: Vec3) : BedRespawn
    data object Blocked : BedRespawn
    data object Gone : BedRespawn
}

/** Where a player whose spawn is the bed at [head] gets up. */
fun FlatWorld.bedRespawn(head: BlockPos): BedRespawn {
    if (bedHalves(head) == null) return BedRespawn.Gone
    val at = standUpSpot(head) ?: return BedRespawn.Blocked
    return BedRespawn.At(Vec3(at.x + 0.5f, at.y.toFloat(), at.z + 0.5f))
}
