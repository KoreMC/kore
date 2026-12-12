package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * The wandering trader's schedule, as the game keeps it under
 * `schedulerWT`: when it next rolls whether one comes, whether one's due,
 * the days since the last came, and the one out now, by entity ID.
 */
class TraderSchedule {
    var nextCheck = 0L
    var spawning = false
    var days = 0
    var existing: Long? = null
    /** Whether it changed since it was last saved. */
    var unsaved = false

    /** The record as the game writes it; `existingWT` only while that trader is in the world. */
    fun toNbt(traderAlive: Boolean): NbtMap {
        val builder = NbtMap.builder().putInt("daysSinceLastWTSpawn", days)
        existing?.takeIf { traderAlive }?.let { builder.putLong("existingWT", it) }
        return builder.putByte("isSpawningWT", if (spawning) 1 else 0).putLong("nextWTSpawnCheckTick", nextCheck).build()
    }

    companion object {
        fun fromNbt(tag: NbtMap) = TraderSchedule().apply {
            nextCheck = tag.getLong("nextWTSpawnCheckTick", 0)
            spawning = tag.getByte("isSpawningWT", 0).toInt() != 0
            days = tag.getInt("daysSinceLastWTSpawn", 0)
            existing = if (tag.containsKey("existingWT")) tag.getLong("existingWT") else null
        }
    }
}

/** A day: the next roll comes this many ticks after the last. */
private const val CHECK_TICKS = 24_000L

/** The chance a roll brings a trader, by the days since the last one; past the end the last stands. */
private val CHANCES = floatArrayOf(0f, 0.25f, 0.5f, 0.75f)

/** A trader already out stays while a player is this close to it. */
private const val KEPT_NEAR = 24f

/** How far from the player the open-ground spots are, and how many are tried. */
private const val SPOT_REACH = 24f
private const val SPOT_TRIES = 10

/** Away from a village a spot is looked for on this small a share of ticks. */
private const val WILD_CHANCE = 0.0001f

/**
 * A tick of the wandering trader's schedule, as BDS's: once a day it rolls
 * whether a trader comes, by the days since the last, and while one's due
 * it looks each tick for a spot near one of [players], by their feet, at
 * random: beside the bell of a village near them, or now and then open
 * ground 24 blocks off. The one out stays while a player's near it, and
 * goes when the next comes. Only the overworld has them.
 */
internal fun FlatWorld.tickWanderingTrader(players: List<Vec3>, random: Random) {
    if (dimension != Dimension.OVERWORLD) return
    val schedule = traders
    if (!schedule.spawning && gameTime >= schedule.nextCheck) {
        schedule.nextCheck = gameTime + CHECK_TICKS
        val chance = CHANCES[schedule.days.coerceIn(0, CHANCES.size - 1)]
        if (chance <= random.nextFloat()) {
            schedule.days++
        } else {
            schedule.spawning = true
            schedule.days = 0
        }
        schedule.unsaved = true
    }
    if (schedule.spawning) trySpawnTrader(players, random)
}

private fun FlatWorld.trySpawnTrader(players: List<Vec3>, random: Random) {
    val player = when (players.size) {
        0 -> return
        1 -> players[0]
        else -> players[random.nextInt(players.size)]
    }
    val existing = traders.existing?.let(::mobWith)
    if (existing != null) {
        val at = existing.position
        val near = players.any { p ->
            val dx = p.x - floor(at.x)
            val dy = p.y - floor(at.y)
            val dz = p.z - floor(at.z)
            dx * dx + dy * dy + dz * dz <= KEPT_NEAR * KEPT_NEAR
        }
        if (near) return
    }
    val spot = traderSpot(player, random) ?: return
    if (existing != null) {
        leashedTo(existing.id).forEach { removeMob(it.id) }
        removeMob(existing.id)
    }
    traders.existing = null
    val trader = spawnMob(MobKind.WANDERING_TRADER, Vec3(spot.x + 0.5f, spot.y.toFloat(), spot.z + 0.5f), random.nextFloat() * 360f, random = random, spawnEvent = "minecraft:scheduled")
    trader.despawns = true
    traders.existing = trader.id
    traders.spawning = false
    traders.unsaved = true
}

/**
 * Where the trader comes: beside the bell nearest the player of the
 * village within 24 of them that's nearest, 1 or 2 blocks off at a random
 * turn, drawn in degrees and used in radians as the game does; else, on a
 * rare tick, the first of ten open spots 24 off.
 */
private fun FlatWorld.traderSpot(player: Vec3, random: Random): BlockPos? {
    bellNear(player)?.let { bell ->
        val reach = (random.nextInt(2) + 1).toFloat()
        val turn = random.nextFloat() * 360f
        traderGround(bell.x + floor(cos(turn) * reach).toInt(), bell.z + floor(sin(turn) * reach).toInt())?.let { return it }
    }
    if (random.nextFloat() >= WILD_CHANCE) return null
    val px = floor(player.x).toInt()
    val pz = floor(player.z).toInt()
    repeat(SPOT_TRIES) {
        val turn = random.nextFloat() * 360f
        traderGround(px + floor(cos(turn) * SPOT_REACH).toInt(), pz + floor(sin(turn) * SPOT_REACH).toInt())?.let { return it }
    }
    return null
}

/** The column's ground, if a trader can stand there: the block under it solid and dry, the two it takes free. */
private fun FlatWorld.traderGround(x: Int, z: Int): BlockPos? {
    val top = topOf(x, z)
    val below = stateAt(BlockPos(x, top.y - 1, z)) ?: return null
    if (below.solidHeights() == null || below.liquid != null) return null
    for (up in 0..1) {
        val block = stateAt(BlockPos(x, top.y + up, z)) ?: return null
        if (block.solidHeights() != null || block.liquid != null) return null
    }
    return top
}

/** The bell nearest the player of the nearest village within 24 of them. */
private fun FlatWorld.bellNear(player: Vec3): BlockPos? {
    val p = floatArrayOf(player.x, player.y, player.z)
    fun gap2(bounds: FloatArray) = (0..2).sumOf { axis ->
        val gap = maxOf(bounds[axis] - p[axis], p[axis] - bounds[axis + 3], 0f)
        (gap * gap).toDouble()
    }
    val village = villages.all.map { gap2(it.bounds()) to it }.filter { it.first <= KEPT_NEAR * KEPT_NEAR }.minByOrNull { it.first }?.second ?: return null
    return village.bells.minByOrNull { bell ->
        val dx = bell.x + 0.5f - p[0]
        val dy = bell.y + 0.5f - p[1]
        val dz = bell.z + 0.5f - p[2]
        dx * dx + dy * dy + dz * dz
    }
}
