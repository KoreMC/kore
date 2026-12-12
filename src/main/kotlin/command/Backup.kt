package org.koremc.command

/**
 * What the `save` command asks of the world's files, so a backup can copy
 * them while the server runs, as the game's dedicated server lets one.
 */
interface Backup {
    /** Saves the world and holds its files as they are, writes waiting in memory. Returns false if they're held already. */
    fun hold(): Boolean

    /** Lets the files change again, writing what waited. Returns false if they weren't held. */
    fun resume(): Boolean

    /** Each file to copy, by its path from the worlds folder, with the size to copy of it, or null if the files aren't held. */
    fun files(): List<Pair<String, Long>>?

    companion object {
        /** No world files, as for a server with nothing saved: nothing to hold. */
        val NONE = object : Backup {
            override fun hold() = false
            override fun resume() = false
            override fun files(): List<Pair<String, Long>>? = null
        }
    }
}
