package org.koremc.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JoinGateTest {
    private val decided = mutableListOf<String>()

    private fun gate(allowPlayerJoining: Boolean = true) =
        JoinGate("Steve", "uuid", "1234", allowPlayerJoining) { admitted, message -> decided += if (admitted) "in" else "out $message" }

    @Test
    fun `with no plugin listening, a player comes in once it's sealed`() {
        val gate = gate()
        assertTrue(decided.isEmpty())
        gate.seal()
        assertEquals(listOf("in"), decided)
        assertFalse(gate.isOpen)
    }

    @Test
    fun `a player waits on every plugin that heard of them, then comes in`() {
        val gate = gate()
        gate.heardBy("bans")
        gate.heardBy("ranks")
        gate.seal()
        gate.answered("bans")
        assertTrue(decided.isEmpty())
        assertEquals(setOf("ranks"), gate.waiting)
        gate.answered("ranks")
        assertEquals(listOf("in"), decided)
    }

    @Test
    fun `the first refusal turns them away at once, and nothing after changes it`() {
        val gate = gate()
        gate.heardBy("bans")
        gate.heardBy("ranks")
        gate.seal()
        gate.refuse("You're banned")
        gate.refuse("Again")
        gate.answered("ranks")
        gate.allow()
        assertEquals(listOf("out You're banned"), decided)
    }

    @Test
    fun `a refusal without a reason shows the game's own not invited screen`() {
        val gate = gate()
        gate.heardBy("bans")
        gate.refuse("")
        assertEquals(listOf("out $NOT_ALLOWED_TO_JOIN"), decided)
    }

    @Test
    fun `with joining switched off, only a player a plugin let in comes in`() {
        gate(allowPlayerJoining = false).seal()
        val let = gate(allowPlayerJoining = false)
        let.heardBy("staff")
        let.seal()
        let.allow()
        let.answered("staff")
        assertEquals(listOf("out $NOT_ALLOWED_TO_JOIN", "in"), decided)
    }

    @Test
    fun `plugins that take too long have them turned away, and one who left is never decided`() {
        val slow = gate()
        slow.heardBy("bans")
        slow.seal()
        slow.timeOut()
        assertEquals(listOf("out $JOIN_TIMED_OUT"), decided)

        var closed = false
        val gone = gate()
        gone.whenClosed { closed = true }
        gone.heardBy("bans")
        gone.seal()
        gone.abandon()
        gone.answered("bans")
        gone.timeOut()
        assertTrue(closed)
        assertFalse(gone.isOpen)
        assertEquals(listOf("out $JOIN_TIMED_OUT"), decided)
    }
}
