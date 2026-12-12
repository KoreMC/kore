package org.koremc.protocol

import io.netty.buffer.ByteBuf

private const val SET_SCORE = 108

/**
 * Scores set on objectives, or taken off them. Since 26.70 each entry
 * says what it is, so one packet can take scores off and set others: as a
 * variant, its place in Mojang's list, then by name, as gophertunnel,
 * which knows 26.70, writes them.
 */
data class SetScore(val entries: List<ScoreEntry>) : ServerPacket {
    override val id get() = SET_SCORE

    override fun encodeBody(out: ByteBuf) {
        out.writeVarUInt(entries.size)
        for (entry in entries) {
            out.writeVarUInt(entry.kind).writeString(KINDS[entry.kind])
            out.writeVarLong(entry.scoreboardId)
            when (entry) {
                // Only off this objective, which is optional, so it's there: with none, off every one.
                is ScoreEntry.Remove -> out.writeBoolean(true).writeString(entry.objective)
                is ScoreEntry.Player -> out.writeString(entry.objective).writeIntLE(entry.score).writeVarLong(entry.entityId)
                is ScoreEntry.Entity -> out.writeString(entry.objective).writeIntLE(entry.score).writeVarLong(entry.entityId)
                is ScoreEntry.FakePlayer -> out.writeString(entry.objective).writeIntLE(entry.score).writeString(entry.name)
            }
        }
    }

    private companion object {
        val KINDS = listOf("remove", "changeplayer", "changeentity", "changefakeplayer")
    }
}

/** One score in a [SetScore], by the scoreboard ID of whoever holds it. */
sealed interface ScoreEntry {
    val kind: Int
    val scoreboardId: Long
    val objective: String

    /** Takes [scoreboardId]'s score off [objective]. */
    data class Remove(override val scoreboardId: Long, override val objective: String) : ScoreEntry {
        override val kind get() = 0
    }

    /** Sets the score of the player whose entity, to the client, is [entityId], on [objective]. */
    data class Player(override val scoreboardId: Long, override val objective: String, val score: Int, val entityId: Long) : ScoreEntry {
        override val kind get() = 1
    }

    /** Sets the score of the entity that, to the client, is [entityId], on [objective]. */
    data class Entity(override val scoreboardId: Long, override val objective: String, val score: Int, val entityId: Long) : ScoreEntry {
        override val kind get() = 2
    }

    /** Sets the score of a holder that's only a [name], not a player or an entity, on [objective]. */
    data class FakePlayer(override val scoreboardId: Long, override val objective: String, val score: Int, val name: String) : ScoreEntry {
        override val kind get() = 3
    }
}
