package org.koremc.world

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScoreboardTest {
    @Test
    fun `a scoreboard is saved as BDS saves it, keeping only those with a score, and read back`() {
        val board = Scoreboard()
        val kills = board.addObjective("kills", "Kills")!!
        board.setScore(kills, Participant.Player(-4294967295), 5)
        board.setScore(kills, Participant.Fake("Herobrine"), 10)
        board.setScore(kills, Participant.Entity(77), 1)
        board.removeScore(kills, Participant.Entity(77))
        board.setDisplay(DisplaySlot.SIDEBAR, Display(kills, ascending = true))
        board.setDisplay(DisplaySlot.LIST, Display(kills, ascending = false))

        val saved = board.toNbt()
        assertEquals(3, saved.getLong("LastUniqueID"))
        assertEquals(listOf(1L, 2L), saved.getList("Entries", org.cloudburstmc.nbt.NbtType.COMPOUND).map { it.getLong("ScoreboardId") })
        assertEquals(-4294967295, saved.getList("Entries", org.cloudburstmc.nbt.NbtType.COMPOUND)[0].getLong("PlayerId"))

        val read = Scoreboard.fromNbt(saved)
        val readKills = read.objective("kills")!!
        assertEquals("Kills", readKills.displayName)
        assertEquals(5, read.score(readKills, Participant.Player(-4294967295)))
        assertEquals(10, read.score(readKills, Participant.Fake("Herobrine")))
        assertEquals(Display(readKills, ascending = true), read.display(DisplaySlot.SIDEBAR))
        assertEquals(Display(readKills, ascending = false), read.display(DisplaySlot.LIST), "the pause screen's list is kept as it was")
        read.setScore(readKills, Participant.Fake("Notch"), 1)
        assertEquals(4, read.idOf(Participant.Fake("Notch")), "new IDs count on from the last given")
    }

    @Test
    fun `taking an objective away takes it off where it's shown, and tells the listener`() {
        val board = Scoreboard()
        val heard = mutableListOf<String>()
        board.listener = object : ScoreboardListener {
            override fun displaysChanged() {
                heard += "displays"
            }

            override fun scoreChanged(objective: Objective, id: Long, score: Int?) {
                heard += "${objective.name} $id $score"
            }
        }
        val kills = board.addObjective("kills")!!
        assertNull(board.addObjective("kills"))
        board.setScore(kills, Participant.Fake("A"), 1)
        board.setDisplay(DisplaySlot.BELOW_NAME, Display(kills, ascending = false))
        board.setDisplay(DisplaySlot.BELOW_NAME, Display(kills, ascending = false))
        assertTrue(board.removeObjective("kills"))
        assertNull(board.display(DisplaySlot.BELOW_NAME))
        assertEquals(listOf("kills 1 1", "displays", "displays"), heard)
        assertEquals(emptyList(), board.participants())
    }
}
