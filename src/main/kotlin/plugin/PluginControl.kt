package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** What came of reloading one plugin, by its [id] and [name]: [why], for one that failed or stopped. */
data class Reload(
    val id: String,
    val name: String,
    val version: String,
    val outcome: Outcome,
    val why: String = "",
    /** The commands the reload edited, added or took out, which only a restart brings in. */
    val changes: List<CommandChange> = emptyList(),
) {
    enum class Outcome {
        /** Running again, from its files as they are now. */
        RELOADED,

        /** New since the server started, or since the last reload, and running now. */
        LOADED,

        /** Running no more: its folder's gone, or the world doesn't run it. */
        STOPPED,

        /** Couldn't start: one that was running carries on as it was. */
        FAILED,
    }
}

/** What Kore's own commands, `/about` and `/reload`, see of the plugins. */
interface PluginControl {
    /** The plugins running, in the order they load. */
    val manifests: List<PluginManifest>

    /**
     * Reloads the plugin [id], or with none, every plugin, from the plugins
     * folder as it is now, picking up plugins added since and stopping those
     * taken away. A plugin's new copy takes over only once it's started, so
     * one that fails carries on as it was.
     *
     * @throws PluginException for a plugin there isn't, or reloading from a plugin.
     */
    fun reload(id: String? = null): List<Reload>

    /** The commands plugins registered as the server started, which are the commands until it restarts. */
    val commands: List<PluginCommand> get() = emptyList()

    /**
     * Runs [command]'s callback, for the subcommand the words of [path]
     * pick, as whoever ran it, [origin], with [arguments], as plugins are
     * given them, by the copy of its plugin in the [world] it runs in. A
     * command a reload changed or took out only says so.
     */
    fun runCommand(command: PluginCommand, path: List<String>, origin: JsonObject, arguments: JsonArray, world: String = ""): CommandAnswer =
        CommandAnswer(false, "/${command.name}'s plugin isn't running")

    companion object {
        /** No plugins, and nothing to reload them from. */
        val NONE = object : PluginControl {
            override val manifests = emptyList<PluginManifest>()
            override fun reload(id: String?) = throw PluginException("Kore has no plugins folder to reload plugins from")
        }
    }
}
