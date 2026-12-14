package org.koremc.protocol

import io.netty.buffer.ByteBuf
import org.koremc.registry.ItemStack

internal const val VIRTUAL_CONTAINER_OPEN = 366
internal const val VIRTUAL_CONTAINER_CLOSE = 367

/**
 * Opens a chest's screen onto a plugin's virtual container, which is
 * nowhere in the world, as window [window]: its [title], and every slot,
 * each stack with its ID, which say how many slots it has. Every close of
 * it, either way, names it by [session].
 */
data class VirtualContainerOpen(val window: Int, val session: Long, val title: String, val slots: List<Pair<ItemStack, Int>?>) : ServerPacket {
    override val id get() = VIRTUAL_CONTAINER_OPEN

    override fun encodeBody(out: ByteBuf) {
        out.writeByte(window)
        out.writeVarULong(session)
        out.writeString(title)
        out.writeVarUInt(slots.size)
        for (slot in slots) out.writeItemInstance(slot?.first, slot?.second ?: 0)
    }
}
