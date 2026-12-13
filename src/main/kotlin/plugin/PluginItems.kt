package org.koremc.plugin

import io.netty.buffer.ByteBufInputStream
import io.netty.buffer.ByteBufOutputStream
import io.netty.buffer.Unpooled
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtUtils
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.customName
import org.koremc.registry.dynamicProperties
import org.koremc.registry.lore
import org.koremc.registry.withCustomName
import org.koremc.registry.withDynamicProperties
import org.koremc.registry.withLore
import java.util.Base64

/** [stack] as plugins see it: everything it is, as data the server reads back, besides what plugins change themselves. */
fun pluginItemOf(stack: ItemStack): PluginItem {
    val properties = stack.dynamicProperties
    return PluginItem(
        stack.item.name, stack.count, stack.customName, stack.lore, stack.item.maxStackSize,
        properties.plugins.associateWith { properties[it] }, encodeItem(ItemStacks.nbtOf(stack.copy(count = 1), 0)),
    )
}

/**
 * The item [item] is: what its data says, if it says the same item, or a
 * new stack of its type, with as many, the name, lore, and what each plugin
 * it names keeps on it, as it has them. Throws [IllegalArgumentException]
 * for an item there's no such.
 */
fun ItemStacks.stackOf(item: PluginItem): ItemStack {
    val saved = item.data?.let { data -> runCatching { fromNbt(decodeItem(data)) }.getOrNull()?.second }?.takeIf { it.item.name == item.typeId }
    val base = saved ?: of(item.typeId) ?: throw IllegalArgumentException("There's no item called ${item.typeId}")
    val properties = base.dynamicProperties.also { kept -> item.properties.forEach { (plugin, values) -> kept.replace(plugin, values) } }
    return base.copy(count = item.amount.coerceIn(1, MAX_AMOUNT)).withCustomName(item.nameTag).withLore(item.lore).withDynamicProperties(properties)
}

/** The most items a stack plugins make can hold, as Script API's. */
const val MAX_AMOUNT = 255

private fun encodeItem(tag: NbtMap): String {
    val out = Unpooled.buffer()
    try {
        NbtUtils.createWriterLE(ByteBufOutputStream(out)).writeTag(tag)
        return Base64.getEncoder().encodeToString(ByteArray(out.readableBytes()).also(out::readBytes))
    } finally {
        out.release()
    }
}

private fun decodeItem(data: String): NbtMap {
    val input = Unpooled.wrappedBuffer(Base64.getDecoder().decode(data))
    try {
        return NbtUtils.createReaderLE(ByteBufInputStream(input)).readTag() as NbtMap
    } finally {
        input.release()
    }
}
