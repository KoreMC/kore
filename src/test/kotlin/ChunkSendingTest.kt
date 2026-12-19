package org.koremc

import org.koremc.world.ChunkPos
import kotlin.test.Test
import kotlin.test.assertEquals

class ChunkSendingTest {
    @Test
    fun `a rate lets a tick's worth go each tick, saving up two ticks' worth at most`() {
        val rate = ChunkRate(perSecond = 30)
        assertEquals(0, rate.now)

        rate.tick()
        assertEquals(1, rate.now) // 1.5 a tick
        rate.tick()
        assertEquals(3, rate.now)
        rate.tick()
        assertEquals(3, rate.now) // No more than two ticks' worth

        rate.spend(3)
        rate.tick()
        assertEquals(1, rate.now)
    }

    @Test
    fun `no rate lets any number go`() {
        val rate = ChunkRate(perSecond = 0)
        rate.tick()
        rate.spend(1000)
        assertEquals(Int.MAX_VALUE, rate.now)
    }

    @Test
    fun `a queue gives its chunks in order, as many as the rate and the caller let go`() {
        val queue = ChunkQueue(ChunkRate(perSecond = 100))
        queue.replace(List(20) { ChunkPos(it, 0) })
        queue.rate.tick()

        assertEquals(listOf(ChunkPos(0, 0), ChunkPos(1, 0)), queue.take(most = 2))
        assertEquals((2..4).map { ChunkPos(it, 0) }, queue.take(most = 10)) // Five a tick, two of them gone
        assertEquals(emptyList(), queue.take(most = 10))
        assertEquals(15, queue.size)

        queue.replace(listOf(ChunkPos(9, 9)))
        assertEquals(1, queue.size)
    }
}
