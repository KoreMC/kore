package org.koremc.world

/**
 * The game's three dimensions, by the number the protocol and saves give
 * them, with the heights the client draws each between: the overworld from
 * y -64 to 319, the Nether from 0 to 127, and the End from 0 to 255. Kore
 * keeps every dimension's blocks over the overworld's heights, and sends
 * the client the part of them its dimension has.
 */
enum class Dimension(val id: Int, val title: String, val minY: Int, val height: Int) {
    OVERWORLD(0, "overworld", MIN_Y, SUB_CHUNK_COUNT * 16),
    NETHER(1, "nether", 0, 128),
    THE_END(2, "the_end", 0, 256),
    ;

    /** The highest block the client draws. */
    val maxY get() = minY + height - 1

    /** How many sub-chunks the client draws, and how far up Kore's the first of them is. */
    val subChunks get() = height / 16
    val firstSubChunk get() = (minY - MIN_Y) / 16

    companion object {
        fun of(id: Int): Dimension? = entries.find { it.id == id }
    }
}
