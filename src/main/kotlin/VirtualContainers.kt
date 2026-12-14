package org.koremc

import org.koremc.inventory.Container
import org.koremc.inventory.SlotStack
import org.koremc.plugin.PluginItem
import org.koremc.plugin.PluginPlayer
import org.koremc.plugin.VirtualContainer
import org.koremc.plugin.VirtualContainerListener
import org.koremc.plugin.pluginItemOf
import org.koremc.plugin.stackOf
import org.koremc.registry.ItemStacks

/**
 * A plugin's [VirtualContainer], as a world keeps it: [slots], which a
 * player's window onto it shows and changes as a chest's does, whose
 * stacks get IDs from [newStackId], and the players looking in.
 */
internal class WorldVirtualContainer(
    override val size: Int,
    override val title: String,
    val listener: VirtualContainerListener,
    private val items: ItemStacks,
    private val newStackId: () -> Int,
) : VirtualContainer {
    val slots = Container(size)

    /** The players looking in, who each have a window onto [slots]. */
    val looking = LinkedHashSet<Session>()

    /** Whether the plugin that made it has stopped, which leaves it closed for good. */
    var discarded = false
        private set

    override fun item(slot: Int): PluginItem? = slots[slot]?.stack?.let(::pluginItemOf)

    // Those looking in see it change with their next tick, as they would a hopper's change to a chest.
    override fun setItem(slot: Int, item: PluginItem?) {
        slots[slot] = item?.let { SlotStack(items.stackOf(it), newStackId()) }
    }

    override fun addItem(item: PluginItem): Int = slots.add(items.stackOf(item), newStackId).second

    override val viewers: List<PluginPlayer> get() = looking.toList()

    override fun open(player: PluginPlayer): String? {
        check(!discarded) { "The plugin that made it has stopped" }
        return (player as Session).openVirtual(this)
    }

    override fun close(player: PluginPlayer?): Int {
        val closing = if (player == null) looking.toList() else listOfNotNull((player as Session).takeIf { it in looking })
        closing.forEach { it.closeVirtual(this) }
        return closing.size
    }

    override fun discard() {
        discarded = true
        close(null)
    }

    /** What's in every slot, as plugins see it. */
    fun contents(): List<PluginItem?> = slots.contents().map { it?.stack?.let(::pluginItemOf) }
}
