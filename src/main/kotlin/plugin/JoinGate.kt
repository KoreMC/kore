package org.koremc.plugin

import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("org.koremc.plugin.JoinGate")

/** How long plugins have to answer for a player at the door before they're turned away: 10 seconds, in ticks. */
const val JOIN_TIMEOUT_TICKS = 200

/** What a player turned away by a plugin, without a reason, or by `allow-player-joining`, is shown: "You are not invited to play on this server." */
const val NOT_ALLOWED_TO_JOIN = "disconnectionScreen.notAllowed"

/** What a player turned away for plugins taking too long is shown. */
const val JOIN_TIMED_OUT = "The server took too long to let you in. Try joining again."

/**
 * A player at the door, as @kore-bds/admin's `asyncPlayerJoin` has them:
 * logged in, before the resource packs, waiting on every plugin that heard
 * of them. The first refusal turns them away, at once, with its message.
 * Otherwise, once every plugin has answered, they come in, unless
 * [allowPlayerJoining] is off and no plugin let them. [decide] hears which,
 * once: true to let them in, or false with the message to turn them away
 * with.
 */
class JoinGate(
    /** Their name, the name they signed in with. */
    val name: String,
    /** What they're known by from one session to the next: the UUID their sign-in gives them. */
    val persistentId: String,
    /** Their XUID, or null for a player who isn't signed in to Xbox Live, in offline mode. */
    val xuid: String?,
    private val allowPlayerJoining: Boolean,
    private val decide: (admitted: Boolean, message: String) -> Unit,
) {
    private val waitingOn = linkedSetOf<String>()
    private val whenClosed = mutableListOf<() -> Unit>()
    private var allowed = false
    private var sealed = false

    /** Whether they're still waiting: not let in, turned away, or gone. */
    var isOpen = true
        private set

    /** The plugins, by ID, they still wait on. */
    val waiting: Set<String> get() = waitingOn.toSet()

    /** Runs [action] once the gate closes, however it does. */
    fun whenClosed(action: () -> Unit) {
        if (isOpen) whenClosed += action else action()
    }

    /** The plugin [plugin] heard of them, and they wait on its answer. */
    fun heardBy(plugin: String) {
        if (isOpen) waitingOn += plugin
    }

    /** A plugin lets them in, which only counts with `allow-player-joining` off. */
    fun allow() {
        if (isOpen) allowed = true
    }

    /** Turns them away now, showing [message], or the game's own "not invited" for none. */
    fun refuse(message: String?) {
        if (!isOpen) return
        close()
        decide(false, message?.takeIf { it.isNotEmpty() } ?: NOT_ALLOWED_TO_JOIN)
    }

    /** The plugin [plugin] has answered, or stopped: they wait on it no more. */
    fun answered(plugin: String) {
        if (waitingOn.remove(plugin)) settle()
    }

    /** Every plugin that heard of them has said so: once they've all answered, they're decided. */
    fun seal() {
        sealed = true
        settle()
    }

    /** Plugins took too long: turns them away, saying which plugins hadn't answered. */
    fun timeOut() {
        if (!isOpen) return
        log.warn("Turned away {}: {} didn't answer asyncPlayerJoin in time", name, waitingOn.joinToString())
        refuse(JOIN_TIMED_OUT)
    }

    /** They left while they waited: nothing's decided, and nobody's told. */
    fun abandon() {
        if (isOpen) close()
    }

    private fun settle() {
        if (!isOpen || !sealed || waitingOn.isNotEmpty()) return
        if (!allowPlayerJoining && !allowed) return refuse(null)
        close()
        decide(true, "")
    }

    private fun close() {
        isOpen = false
        waitingOn.clear()
        whenClosed.toList().also { whenClosed.clear() }.forEach { it() }
    }
}
