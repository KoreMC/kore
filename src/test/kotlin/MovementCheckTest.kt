package org.koremc

import org.koremc.MovementCheck.Verdict
import org.koremc.world.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

class MovementCheckTest {
    private val walking = Reach.of(flying = false, flyScale = 1f, speed = 0, jumpBoost = 0, levitation = 0)
    private val at = Vec3(0f, 64f, 0f)

    private fun MovementCheck.judgeBy(dx: Float = 0f, dy: Float = 0f, reach: Reach = walking) = judge(at, Vec3(at.x + dx, at.y + dy, at.z), reach)

    @Test
    fun `a sprint jump is taken, a jump of blocks isn't`() {
        val check = MovementCheck()
        assertEquals(Verdict.TAKEN, check.judgeBy(dx = 0.6f, dy = 0.42f))
        assertEquals(Verdict.COUNTED, check.judgeBy(dx = 10f))
        assertEquals(1, check.count)
    }

    @Test
    fun `a fall at full speed is taken, rising far isn't`() {
        assertEquals(Verdict.TAKEN, MovementCheck().judgeBy(dy = -3.92f))
        assertEquals(Verdict.COUNTED, MovementCheck().judgeBy(dy = 6f))
    }

    @Test
    fun `flying, Speed and gliding go farther`() {
        assertEquals(Verdict.TAKEN, MovementCheck().judgeBy(dx = 7f, reach = Reach.of(flying = true, flyScale = 1f, speed = 0, jumpBoost = 0, levitation = 0)))
        assertEquals(Verdict.TAKEN, MovementCheck().judgeBy(dx = 14f, reach = Reach.of(flying = true, flyScale = 2f, speed = 0, jumpBoost = 0, levitation = 0)))
        assertEquals(Verdict.TAKEN, MovementCheck().judgeBy(dx = 5f, reach = Reach.of(flying = false, flyScale = 1f, speed = 4, jumpBoost = 0, levitation = 0)))
        assertEquals(Verdict.TAKEN, MovementCheck().judgeBy(dx = 12f, dy = -10f, reach = Reach.LAUNCHED))
    }

    @Test
    fun `a speed the player had carries over, wearing off`() {
        val check = MovementCheck()
        assertEquals(Verdict.TAKEN, check.judgeBy(dx = 12f, reach = Reach.LAUNCHED))
        // Landing from a glide: 12 blocks an input, kept but for the air's drag.
        assertEquals(Verdict.TAKEN, check.judgeBy(dx = 10.9f))
        assertEquals(Verdict.COUNTED, check.judgeBy(dx = 12f))
    }

    @Test
    fun `a push from the server adds its speed, and a move past it then isn't counted`() {
        val check = MovementCheck()
        check.pushed(Vec3(4f, 3f, 0f))
        assertEquals(Verdict.TAKEN, check.judgeBy(dx = 7.5f))
        assertEquals(Verdict.CORRECTED, check.judgeBy(dx = 30f))
        assertEquals(0, check.count)
    }

    @Test
    fun `after a correction, the client's moves from before it are refused quietly`() {
        val check = MovementCheck()
        assertEquals(Verdict.COUNTED, check.judgeBy(dx = 20f))
        repeat(9) { assertEquals(Verdict.REFUSED, check.judgeBy(dx = 20f)) }
        assertEquals(Verdict.COUNTED, check.judgeBy(dx = 20f))
        assertEquals(2, check.count)
    }

    @Test
    fun `refused moves close together kick, spread out they don't`() {
        val check = MovementCheck(kickAfter = 3)
        repeat(2) {
            assertEquals(Verdict.COUNTED, check.judgeBy(dx = 20f))
            repeat(9) { check.judgeBy() }
        }
        assertEquals(Verdict.KICKED, check.judgeBy(dx = 20f))

        val patient = MovementCheck(kickAfter = 3)
        repeat(5) {
            assertEquals(Verdict.COUNTED, patient.judgeBy(dx = 20f))
            repeat(60) { patient.judgeBy() }
        }
    }

    @Test
    fun `with no kick, refused moves only put the player back`() {
        val check = MovementCheck(kickAfter = 0)
        repeat(10) {
            assertEquals(Verdict.COUNTED, check.judgeBy(dx = 20f))
            repeat(9) { check.judgeBy() }
        }
    }
}
