package org.koremc.world

import kotlin.math.floor
import kotlin.math.sqrt

/*
 * What the allay does beyond its goals, as Basalt ports the game's: its
 * vibration listener, which hears note blocks, the vibration flying to it a
 * block a tick, and minecraft:interact's give_item and take_item.
 */

/** The listener's range. */
private const val LISTEN_RANGE = 16f
/** Within this many ticks of hearing one note block, only that note block refreshes the memory. */
private const val LISTEN_MEMORY = 600L
/** A live allay heals a point each tenth tick of its age. */
internal const val ALLAY_HEAL_EVERY = 10

/** A vibration a mob took: where it was, and how far it flies. */
internal class Heard(val at: Vec3, val distance: Float)

/**
 * A mob's `minecraft:vibration_listener`: the nearest vibration of a tick
 * is its candidate, which flies on the next at a block a tick and is heard
 * as it arrives. Nothing new is taken while one flies.
 */
internal class Hearing {
    private var candidate: Pair<Heard, Long>? = null
    private var flight: Pair<Heard, Int>? = null

    fun consider(heard: Heard, now: Long) {
        if (flight != null) return
        candidate?.let { (held, tick) -> if (tick != now || held.distance <= heard.distance) return }
        candidate = heard to now
    }

    /** The listener's tick: what arrived, if anything. */
    fun tick(now: Long): Heard? {
        val c = candidate
        if (flight == null && c != null && c.second != now) {
            candidate = null
            flight = c.first to c.first.distance.toInt()
        }
        val (heard, ticks) = flight ?: return null
        if (ticks - 1 > 0) {
            flight = heard to ticks - 1
            return null
        }
        flight = null
        return heard
    }

    val idle get() = candidate == null && flight == null
}

private fun centreOf(v: Vec3) = Vec3(floor(v.x) + 0.5f, floor(v.y) + 0.5f, floor(v.z) + 0.5f)

/** The distance a vibration flies, from block middle to block middle. */
private fun blockDistance(from: Vec3, to: Vec3): Float {
    val a = centreOf(from)
    val b = centreOf(to)
    return sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))
}

/** A note block played at [pos]: allays within 16 blocks take it as their listener's candidate. */
internal fun FlatWorld.allaysHear(pos: BlockPos) {
    val at = pos.centre
    for (mob in mobs) {
        if (mob.kind != MobKind.ALLAY || mob.dead) continue
        val p = mob.position
        val d2 = (p.x - at.x) * (p.x - at.x) + (p.y - at.y) * (p.y - at.y) + (p.z - at.z) * (p.z - at.z)
        if (d2 > LISTEN_RANGE * LISTEN_RANGE) continue
        mob.hearing.consider(Heard(at, blockDistance(at, p)), mobTicks)
    }
}

/** The allay's listener's tick: a note block's vibration that reached it is remembered, unless it heard another within its memory. */
internal fun FlatWorld.allayListens(mob: Mob) {
    val heard = mob.hearing.tick(mobTicks) ?: return
    val pos = intArrayOf(floor(heard.at.x).toInt(), floor(heard.at.y).toInt(), floor(heard.at.z).toInt())
    val busy = mob.heardNote?.let { (was, tick) -> !was.contentEquals(pos) && mobTicks - tick <= LISTEN_MEMORY } == true
    if (!busy) mob.heardNote = pos to mobTicks
}
