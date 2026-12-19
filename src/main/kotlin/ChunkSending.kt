package org.koremc

import kotlinx.serialization.Serializable
import org.koremc.world.ChunkPos

/**
 * How fast chunks go out to players, as kore.json sets them. The chunks
 * right around a player go at once, so they're never left standing in
 * nothing; the rest of their view follows, nearest first, at these rates,
 * so a crowd joining or teleporting at once doesn't stall the server. 0
 * for either is no limit.
 */
@Serializable
data class ChunkSending(
    /** The most chunks a second each player is sent, beyond those right around them. */
    val perPlayer: Int = 400,
    /** The most chunks a second all players together are sent, beyond those right around each. */
    val total: Int = 1200,
)

/** How far around the centre of a player's view, in chunks, the chunks go at once, whatever the rates: enough to stand on and see around. */
internal const val NEAR_CHUNKS = 3

/** Ticks' worth of chunks a rate may save up while it has none to send, so they go out a little at a time rather than in a burst. */
private const val SAVED_TICKS = 2

/**
 * Chunks going out at [perSecond]: how many may go now. Each tick adds a
 * tick's worth, which builds up to [SAVED_TICKS] ticks' worth at most.
 * With no rate, any number may go.
 */
internal class ChunkRate(private val perSecond: Int) {
    private var allowed = 0.0

    /** Adds a tick's worth. Run once a tick. */
    fun tick() {
        if (perSecond > 0) allowed = minOf(allowed + perSecond / TICKS_PER_SECOND, perSecond * SAVED_TICKS / TICKS_PER_SECOND)
    }

    /** How many chunks may go now. */
    val now: Int get() = if (perSecond > 0) allowed.toInt() else Int.MAX_VALUE

    /** Counts [count] chunks gone. */
    fun spend(count: Int) {
        if (perSecond > 0) allowed -= count
    }
}

private const val TICKS_PER_SECOND = 20.0

/** The chunks one player's still to be sent, nearest first, at their [rate]. */
internal class ChunkQueue(val rate: ChunkRate) {
    private val waiting = ArrayDeque<ChunkPos>()

    /** How many chunks are waiting. */
    val size: Int get() = waiting.size

    /** Waits on [chunks] instead of what was waiting, in their order. */
    fun replace(chunks: List<ChunkPos>) {
        waiting.clear()
        waiting.addAll(chunks)
    }

    fun clear() = waiting.clear()

    /** The next chunks, as many as the rate lets go now and no more than [most], which are gone from the queue. */
    fun take(most: Int): List<ChunkPos> {
        val count = minOf(rate.now, most, waiting.size)
        rate.spend(count)
        return List(count) { waiting.removeFirst() }
    }
}
