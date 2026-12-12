package org.koremc.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals

class ScoreboardTest {
    @Test
    fun `each score says which it is as Mojang's variant and again by name, then its scoreboard ID`() {
        val expected = "6c" + "02" + // SetScore, two entries
            "03" + "10" + "6368616e676566616b65706c61796572" + "02" + "0173" + "02000000" + "0141" + // changefakeplayer: ID 1, on "s", 2, named "A"
            "00" + "06" + "72656d6f7665" + "04" + "01" + "0173" // remove: ID 2's score off "s", the objective there
        val packet = SetScore(listOf(ScoreEntry.FakePlayer(1, "s", 2, "A"), ScoreEntry.Remove(2, "s")))
        assertContentEquals(hex(expected), packet.encode())
    }

    private fun hex(digits: String) = ByteArray(digits.length / 2) { digits.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
