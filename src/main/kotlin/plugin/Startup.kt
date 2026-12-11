package org.koremc.plugin

import org.koremc.NOT_IN_FOLDER_NAMES
import org.koremc.WorldOptions
import org.slf4j.LoggerFactory
import java.util.concurrent.CopyOnWriteArrayList

private val log = LoggerFactory.getLogger("org.koremc.plugin.Startup")

/*
 * What plugins reach as the server starts, shaped after Script API's
 * `system.beforeEvents.startup`, as @kore-bds/core types it for plugins:
 * the worlds they register there, with the settings each starts with, as
 * the game's custom dimensions are registered on its `dimensionRegistry`.
 */

/** A world registered twice, by the name of its folder. */
class WorldAlreadyRegisteredError(name: String) : IllegalStateException("The world \"$name\" is already registered")

/** A world registered after the server started, once the registry no longer takes them. */
class WorldInvalidRegistryError : IllegalStateException("Worlds can only be registered during the startup event")

/** A world registered by a name its folder can't be called. */
class WorldNameError(name: String) : IllegalArgumentException("\"$name\" can't be a world's name: it's its folder in worlds, so it can't be empty or have any of $NOT_IN_FOLDER_NAMES in it")

/**
 * The worlds plugins register as the server starts, by the names of their
 * folders, each with the settings it starts with. A world's config.json,
 * once there, has the last word: what a plugin registers is what a world
 * without one starts from, and what its config.json is missing.
 */
class WorldRegistry(
    /** Whether it lets worlds be registered, but keeps none: as a plugin reloads, as the worlds are set until the server restarts. */
    private val ignoring: Boolean = false,
) {
    private val worlds = LinkedHashMap<String, WorldOptions>()
    private var open = true

    /** Registers the world called [name], to start with [options]. Only during the startup event, and once a world. */
    fun registerWorld(name: String, options: WorldOptions = WorldOptions()) {
        if (!open) throw WorldInvalidRegistryError()
        if (ignoring) return
        if (name.isBlank() || name.any { it in NOT_IN_FOLDER_NAMES }) throw WorldNameError(name)
        if (name in worlds) throw WorldAlreadyRegisteredError(name)
        worlds[name] = options
    }

    /** The worlds registered, in the order they were. */
    val registered: Map<String, WorldOptions> get() = worlds

    /** Stops taking worlds, as the startup event is over. */
    internal fun close() {
        open = false
    }
}

/** What the startup event gives its subscribers: the registries that only take what's registered while the server starts. */
class StartupEvent(val worldRegistry: WorldRegistry, val commandRegistry: CommandRegistry = CommandRegistry())

/** Subscribes to the startup event, which fires once as the server starts, before it opens any world. */
class StartupBeforeEventSignal {
    private val callbacks = CopyOnWriteArrayList<(StartupEvent) -> Unit>()

    fun subscribe(callback: (StartupEvent) -> Unit): (StartupEvent) -> Unit = callback.also(callbacks::add)

    fun unsubscribe(callback: (StartupEvent) -> Unit) {
        callbacks.remove(callback)
    }

    /**
     * Fires the event at every subscriber, in the order they subscribed,
     * then closes its registries. A subscriber that fails is logged, and
     * the rest go on, as Script API's events do. Returns the registries,
     * with what was registered.
     */
    fun fire(): StartupEvent {
        val event = StartupEvent(WorldRegistry(), CommandRegistry())
        try {
            for (callback in callbacks) {
                try {
                    callback(event)
                } catch (e: RuntimeException) {
                    log.error("A startup event subscriber failed: {}", e.message, e)
                }
            }
        } finally {
            event.worldRegistry.close()
            event.commandRegistry.close()
        }
        return event
    }
}

/** The events that fire before something happens, as Script API's `SystemBeforeEvents`. */
class SystemBeforeEvents {
    val startup = StartupBeforeEventSignal()
}

/** What plugins reach of the server itself, as Script API's `system`. */
class KoreSystem {
    val beforeEvents = SystemBeforeEvents()
}
