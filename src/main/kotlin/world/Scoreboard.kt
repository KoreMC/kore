package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import java.util.EnumMap
import java.util.TreeMap

/** The only criteria Bedrock has: scores that change only when they're set. */
const val DUMMY_CRITERIA = "dummy"

/** Who holds a score: a player or an entity, by their unique ID, which lasts between sessions, or a fake player, only a name. */
sealed interface Participant {
    /** Its type in the saved scoreboard, and in Script API's `ScoreboardIdentityType`. */
    val type: Int

    data class Player(val uniqueId: Long) : Participant {
        override val type get() = 1
    }

    data class Entity(val uniqueId: Long) : Participant {
        override val type get() = 2
    }

    data class Fake(val name: String) : Participant {
        override val type get() = 3
    }
}

/** An objective: scores by the scoreboard IDs of who holds them, under [displayName] where it's shown. */
class Objective internal constructor(val name: String, val displayName: String, val criteria: String) {
    internal val held = LinkedHashMap<Long, Int>()

    /** Its scores, by their holders' scoreboard IDs, in the order they were first set. */
    val scores: Map<Long, Int> get() = held
}

/** Where on players' screens an objective's shown. The pause screen's list is kept as worlds have it, but no longer shown by the client. */
enum class DisplaySlot(val wire: String) {
    LIST("list"),
    SIDEBAR("sidebar"),
    BELOW_NAME("belowname"),
}

/** An objective shown in a slot, its scores lowest first if [ascending]. */
data class Display(val objective: Objective, val ascending: Boolean)

/** Hears what changed on a [Scoreboard] that players may need to see. */
interface ScoreboardListener {
    /** An objective was added or removed. */
    fun objectivesChanged() {}

    /** An objective was shown, or stopped being shown, in a slot. */
    fun displaysChanged()

    /** The score of [id] on [objective] is now [score], or with null it has none there. */
    fun scoreChanged(objective: Objective, id: Long, score: Int?)
}

/**
 * The world's scoreboard, as BDS keeps it: objectives, each with scores,
 * the participants who hold them by scoreboard ID, and what's shown where.
 * It's saved in the world's database under `scoreboard`, as BDS saves it.
 */
class Scoreboard {
    private val objectives = LinkedHashMap<String, Objective>()
    private val identities = TreeMap<Long, Participant>()
    private val ids = HashMap<Participant, Long>()
    private val displays = EnumMap<DisplaySlot, Display>(DisplaySlot::class.java)

    /** The last scoreboard ID given out, which the next one counts on from. */
    private var lastId = 0L

    /** Whether it's changed since it was last saved. */
    var unsaved = false

    var listener: ScoreboardListener? = null

    /** Its objectives, in the order they were added. */
    val all: Collection<Objective> get() = objectives.values

    fun objective(name: String): Objective? = objectives[name]

    /** Adds the objective [name], shown as [displayName], or gives null if there is one by that name. */
    fun addObjective(name: String, displayName: String = name): Objective? {
        if (name in objectives) return null
        unsaved = true
        return Objective(name, displayName, DUMMY_CRITERIA).also {
            objectives[name] = it
            listener?.objectivesChanged()
        }
    }

    /** Takes the objective [name] away, with its scores and wherever it's shown, and says whether there was one. */
    fun removeObjective(name: String): Boolean {
        val objective = objectives.remove(name) ?: return false
        unsaved = true
        if (displays.values.removeIf { it.objective === objective }) listener?.displaysChanged()
        listener?.objectivesChanged()
        return true
    }

    fun display(slot: DisplaySlot): Display? = displays[slot]

    /** Shows [display] in [slot], or with null shows nothing there, and gives what was shown before. */
    fun setDisplay(slot: DisplaySlot, display: Display?): Display? {
        display?.let { require(objectives[it.objective.name] === it.objective) { "The objective ${it.objective.name} has been removed" } }
        val before = if (display == null) displays.remove(slot) else displays.put(slot, display)
        if (before != display) {
            unsaved = true
            listener?.displaysChanged()
        }
        return before
    }

    /** The scoreboard ID of [participant], if it has one. */
    fun idOf(participant: Participant): Long? = ids[participant]

    fun participant(id: Long): Participant? = identities[id]

    /** The scoreboard IDs of every participant with a score on any objective, or on [objective]. */
    fun participants(objective: Objective? = null): List<Long> =
        if (objective != null) objective.held.keys.toList() else identities.keys.filter { id -> objectives.values.any { id in it.held } }

    fun score(objective: Objective, participant: Participant): Int? = ids[participant]?.let { objective.held[it] }

    /** Sets [participant]'s score on [objective], giving them a scoreboard ID if they haven't one. */
    fun setScore(objective: Objective, participant: Participant, score: Int) {
        require(objectives[objective.name] === objective) { "The objective ${objective.name} has been removed" }
        val id = ids.getOrPut(participant) { (++lastId).also { identities[it] = participant } }
        objective.held[id] = score
        unsaved = true
        listener?.scoreChanged(objective, id, score)
    }

    /** Takes [participant]'s score off [objective], and says whether they had one. */
    fun removeScore(objective: Objective, participant: Participant): Boolean {
        val id = ids[participant] ?: return false
        objective.held.remove(id) ?: return false
        unsaved = true
        listener?.scoreChanged(objective, id, null)
        return true
    }

    /** The scoreboard as BDS saves it, keeping only the participants with a score. */
    fun toNbt(): NbtMap {
        val held = objectives.values.flatMapTo(HashSet()) { it.held.keys }
        val entries = identities.filterKeys { it in held }.map { (id, participant) ->
            val entry = NbtMap.builder().putByte("IdentityType", participant.type.toByte()).putLong("ScoreboardId", id)
            when (participant) {
                is Participant.Player -> entry.putLong("PlayerId", participant.uniqueId)
                is Participant.Entity -> entry.putLong("EntityID", participant.uniqueId)
                is Participant.Fake -> entry.putString("FakePlayerName", participant.name)
            }
            entry.build()
        }
        val saved = objectives.values.map { objective ->
            NbtMap.builder()
                .putString("Criteria", objective.criteria)
                .putString("DisplayName", objective.displayName)
                .putString("Name", objective.name)
                .putList("Scores", NbtType.COMPOUND, objective.held.map { (id, score) -> NbtMap.builder().putInt("Score", score).putLong("ScoreboardId", id).build() })
                .build()
        }
        val shown = displays.map { (slot, display) ->
            NbtMap.builder()
                .putString("Name", slot.wire)
                .putString("ObjectiveName", display.objective.name)
                .putByte("SortOrder", if (display.ascending) 0 else 1)
                .build()
        }
        return NbtMap.builder()
            .putList("Criteria", NbtType.COMPOUND, emptyList())
            .putList("DisplayObjectives", NbtType.COMPOUND, shown)
            .putList("Entries", NbtType.COMPOUND, entries)
            .putLong("LastUniqueID", lastId)
            .putList("Objectives", NbtType.COMPOUND, saved)
            .build()
    }

    companion object {
        /** The scoreboard BDS, or Kore, saved as [saved]. */
        fun fromNbt(saved: NbtMap): Scoreboard {
            val board = Scoreboard()
            board.lastId = saved.getLong("LastUniqueID", 0)
            for (entry in saved.getList("Entries", NbtType.COMPOUND, emptyList())) {
                val id = entry.getLong("ScoreboardId", 0)
                val participant = when (entry.getByte("IdentityType", 0).toInt()) {
                    1 -> Participant.Player(entry.getLong("PlayerId", 0))
                    2 -> Participant.Entity(entry.getLong("EntityID", 0))
                    3 -> Participant.Fake(entry.getString("FakePlayerName", ""))
                    else -> continue
                }
                board.identities[id] = participant
                board.ids[participant] = id
                board.lastId = maxOf(board.lastId, id)
            }
            for (saved in saved.getList("Objectives", NbtType.COMPOUND, emptyList())) {
                val name = saved.getString("Name", "").takeIf { it.isNotEmpty() } ?: continue
                val objective = Objective(name, saved.getString("DisplayName", name), saved.getString("Criteria", DUMMY_CRITERIA))
                for (score in saved.getList("Scores", NbtType.COMPOUND, emptyList())) {
                    val id = score.getLong("ScoreboardId", 0)
                    if (id in board.identities) objective.held[id] = score.getInt("Score", 0)
                }
                board.objectives[name] = objective
            }
            for (display in saved.getList("DisplayObjectives", NbtType.COMPOUND, emptyList())) {
                val slot = DisplaySlot.entries.find { it.wire == display.getString("Name", "") } ?: continue
                val objective = board.objectives[display.getString("ObjectiveName", "")] ?: continue
                board.displays[slot] = Display(objective, ascending = display.getByte("SortOrder", 1).toInt() == 0)
            }
            return board
        }
    }
}
