package org.koremc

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

    @Test
    fun `a plugin's excuse takes a refusal back, and the move stands`() {
        val check = MovementCheck(kickAfter = 2)
        assertEquals(Verdict.COUNTED, check.judgeBy(dx = 20f))
        check.excuse(at, Vec3(at.x + 20f, at.y, at.z))
        assertEquals(0, check.count)
        // No correction is on its way, and the speed carries on.
        assertEquals(Verdict.TAKEN, check.judgeBy(dx = 18f))
    }

    private val ground = Vec3(0f, 65.62f, 0f)
    private fun FlightCheck.input(y: Float, supported: Boolean = false, explained: Boolean = false, jumped: Boolean = false) =
        judge(Vec3(0f, y, 0f), supported, explained, jumped)

    @Test
    fun `a jump off the ground is taken, one well into the air isn't`() {
        val check = FlightCheck()
        assertEquals(Verdict.TAKEN, check.input(ground.y, supported = true))
        // Bunny-hopping: off the ground, and a jump again the moment they land.
        assertEquals(Verdict.TAKEN, check.input(ground.y + 0.42f, jumped = true))
        repeat(4) { assertEquals(Verdict.TAKEN, check.input(ground.y + 1f)) }
        assertEquals(Verdict.TAKEN, check.input(ground.y + 0.2f, jumped = true), "still within a few inputs of the ground")
        repeat(10) { check.input(ground.y + 3f) }
        assertEquals(Verdict.COUNTED, check.input(ground.y + 3f, jumped = true))
        assertEquals(ground, check.safe)
    }

    @Test
    fun `water, a ladder or flying explain a jump in the air, and a push or a glide's start lets one be`() {
        val check = FlightCheck()
        repeat(20) { check.input(70f) }
        assertEquals(Verdict.TAKEN, check.input(70f, explained = true, jumped = true))
        repeat(20) { check.input(70f) }
        check.excused()
        assertEquals(Verdict.TAKEN, check.input(70f, jumped = true))
    }

    @Test
    fun `jumps off nothing close together kick`() {
        val check = FlightCheck(kickAfter = 2)
        repeat(10) { check.input(70f) }
        assertEquals(Verdict.COUNTED, check.input(70f, jumped = true))
        check.putBack()
        repeat(10) { check.input(70f) }
        assertEquals(Verdict.KICKED, check.input(70f, jumped = true))
    }

    @Test
    fun `a vehicle may go far, but not farther than any goes, nor is its first move judged`() {
        val check = VehicleCheck()
        assertEquals(Verdict.TAKEN, check.judge(1, at, Vec3(at.x + 50f, at.y, at.z)), "the first move after getting on")
        assertEquals(Verdict.TAKEN, check.judge(1, at, Vec3(at.x + 3.6f, at.y + 1f, at.z)))
        assertEquals(Verdict.COUNTED, check.judge(1, at, Vec3(at.x + 20f, at.y, at.z)))
        assertEquals(Verdict.REFUSED, check.judge(1, at, Vec3(at.x + 20f, at.y, at.z)))
        assertEquals(Verdict.TAKEN, check.judge(2, at, Vec3(at.x + 20f, at.y, at.z)), "another vehicle starts over")
    }
}
