package org.koremc.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals

class ScoreboardTest {
    @Test
    fun `each score says which it is as Mojang's variant and again as its action, then its scoreboard ID`() {
        val expected = "6c" + "02" + // SetScore, two entries
            "03" + "03" + "01" + "0173" + "02000000" + "0141" + // A fake player's score: ID -1, on "s", 2, named "A"
            "00" + "00" + "03" + "01" + "0173" // Taking ID -2's score off "s", the objective there
        val packet = SetScore(listOf(ScoreEntry.FakePlayer(-1, "s", 2, "A"), ScoreEntry.Remove(-2, "s")))
        assertContentEquals(hex(expected), packet.encode())
    }

    private fun hex(digits: String) = ByteArray(digits.length / 2) { digits.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
