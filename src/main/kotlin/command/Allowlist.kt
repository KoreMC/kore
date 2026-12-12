package org.koremc.command

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private val json = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
    explicitNulls = false
    encodeDefaults = true
}

/** An entry in `allowlist.json`: whether they may join a full server, their gamertag, and their XUID once it's known, in that order. */
@Serializable
data class AllowEntry(val ignoresPlayerLimit: Boolean = false, val name: String = "", val xuid: String? = null)

/**
 * The players let in while the allowlist is on, kept in [file] as the
 * game's dedicated server keeps them in its `allowlist.json`. An entry
 * added by name takes the XUID of the first player to join with that name,
 * and from then on it's the XUID that counts, so the player keeps their
 * place through a change of gamertag and nobody else can take it by
 * taking the name. [saveEnabled] keeps the allowlist switched on or off
 * for the next start, as `allow-list` in server.properties. Without a file,
 * the list lasts only as long as the server.
 */
class Allowlist(
    private val file: Path? = null,
    enabled: Boolean = false,
    /** Whether players are signed in to Xbox Live, without which the allowlist can't be switched on. */
    val onlineMode: Boolean = true,
    private val saveEnabled: (Boolean) -> Unit = {},
) {
    private var entries: MutableList<AllowEntry> = file?.takeIf { it.exists() }?.let(::read)?.toMutableList() ?: mutableListOf()

    /** Whether only the players on the list may join. */
    @Volatile
    var enabled = enabled
        private set

    /** Writes the file empty if there's none yet, as the game's dedicated server does, for the owner to fill in. */
    fun writeIfMissing() {
        if (file != null && !file.exists()) save()
    }

    /** Switches it on or off, for now and the next start. */
    @Synchronized
    fun switch(on: Boolean) {
        enabled = on
        saveEnabled(on)
    }

    /**
     * Whether the player called [name], with [xuid] if they have one, may
     * join: anyone while it's off, else those on the list. An entry with no
     * XUID yet that names them takes theirs.
     */
    @Synchronized
    fun allows(name: String, xuid: String?): Boolean = !enabled || find(name, xuid, learn = true) != null

    /** Whether the player called [name], with [xuid] if they have one, is on the list and may join a full server. */
    @Synchronized
    fun ignoresPlayerLimit(name: String, xuid: String?): Boolean = find(name, xuid, learn = false)?.ignoresPlayerLimit == true

    /** Puts the player called [name] on the list, with [xuid] if it's known. Returns whether they weren't on it. */
    @Synchronized
    fun add(name: String, xuid: String? = null): Boolean {
        if (entries.any { it.name.equals(name, ignoreCase = true) || xuid != null && it.xuid == xuid }) return false
        entries += AllowEntry(name = name, xuid = xuid)
        save()
        return true
    }

    /** Takes the player called [name] off the list. Returns whether they were on it. */
    @Synchronized
    fun remove(name: String): Boolean {
        if (!entries.removeIf { it.name.equals(name, ignoreCase = true) }) return false
        save()
        return true
    }

    /** The list as it stands. */
    @Synchronized
    fun entries(): List<AllowEntry> = entries.toList()

    /** Reads the list from its file again, as someone may have changed it. Throws if the file isn't a list Kore can read. */
    @Synchronized
    fun reload() {
        entries = file?.takeIf { it.exists() }?.let(::read)?.toMutableList() ?: mutableListOf()
    }

    /** Their entry: by XUID, or by name where the entry has no XUID yet, which then, with [learn], takes [xuid]. */
    private fun find(name: String, xuid: String?, learn: Boolean): AllowEntry? {
        if (xuid != null) entries.firstOrNull { it.xuid == xuid }?.let { return it }
        val index = entries.indexOfFirst { it.xuid == null && it.name.equals(name, ignoreCase = true) }
        if (index < 0) return null
        if (learn && xuid != null) {
            entries[index] = entries[index].copy(xuid = xuid)
            save()
        }
        return entries[index]
    }

    private fun save() {
        file?.writeText(json.encodeToString(entries.toList()) + "\n")
    }

    private companion object {
        fun read(file: Path): List<AllowEntry> {
            val text = file.readText()
            if (text.isBlank()) return emptyList()
            return try {
                json.decodeFromString(text)
            } catch (e: SerializationException) {
                throw IllegalStateException("$file isn't an allowlist Kore can read: ${e.message}", e)
            } catch (e: IllegalArgumentException) {
                throw IllegalStateException("$file isn't an allowlist Kore can read: ${e.message}", e)
            }
        }
    }
}
