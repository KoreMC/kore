package org.koremc.world

/**
 * The things in [all] by the chunk each is in, built once a tick so that
 * every player looks through only the chunks they have, rather than all of
 * them through everything in the world.
 */
internal class ChunkIndex<T>(all: Collection<T>, at: (T) -> Vec3) {
    private val things = all.toList()
    private val chunks = Array(things.size) { at(things[it]).toBlockPos().chunk }

    /** Where each chunk's things are in [things], in order. */
    private val byChunk = HashMap<ChunkPos, IntList>().also { map ->
        chunks.forEachIndexed { i, chunk -> map.getOrPut(chunk) { IntList() }.add(i) }
    }

    /** The things in the chunks of [sent], in the order they were given. */
    fun inView(sent: Set<ChunkPos>): List<T> {
        // Few enough things to check them all, which keeps their order as it is.
        if (things.size <= sent.size) return things.filterIndexed { i, _ -> chunks[i] in sent }
        val picked = IntList()
        for (chunk in sent) byChunk[chunk]?.let(picked::addAll)
        picked.sort()
        return List(picked.size) { things[picked[it]] }
    }

    private class IntList {
        private var items = IntArray(4)
        var size = 0
            private set

        operator fun get(i: Int) = items[i]

        fun add(value: Int) {
            if (size == items.size) items = items.copyOf(size * 2)
            items[size++] = value
        }

        fun addAll(other: IntList) {
            if (size + other.size > items.size) items = items.copyOf(maxOf(size + other.size, size * 2))
            other.items.copyInto(items, size, 0, other.size)
            size += other.size
        }

        fun sort() = items.sort(0, size)
    }
}
