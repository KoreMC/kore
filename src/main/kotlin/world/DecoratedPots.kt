package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.levelOf
import org.koremc.registry.sameKindAs

internal const val DECORATED_POT = "minecraft:decorated_pot"

private const val POT_ITEM = "item"
private const val SHERDS = "sherds"
private const val ANIMATION = "animation"

/** A decorated pot's wobble, as its block entity shows it: none, a refused item's, and an item going in's. */
private const val STILL: Byte = 0
private const val WOBBLE_REFUSED: Byte = 1
private const val WOBBLE: Byte = 2

/** The dust an item going in raises, a quarter above the pot's top. */
private const val DUST_PLUME = 2040
private const val PLUME_HEIGHT = 1.25f

/** How high an item going in sounds: higher the fuller the pot, from 0.7. */
private const val PITCH_BASE = 0.7f

/** What a pot's sides are, in order, and a plain side's brick. */
private const val SIDES = 4
private const val BRICK = "minecraft:brick"

/** The sherds on each side of a pot, by its block entity or its item's NBT, [data]: empty for a plain side. */
private fun sherdsOf(data: NbtMap?): List<String> = data?.getList(SHERDS, NbtType.STRING, emptyList()).orEmpty()

/**
 * A decorated pot's block entity, as BDS saves it: its sherds, from the
 * item it was placed from, [item], what it holds, nothing yet, and its
 * wobble, none.
 */
internal fun decoratedPotData(item: ItemStack?): NbtMap = NbtMap.builder()
    .putString("id", "DecoratedPot")
    .putList(SHERDS, NbtType.STRING, sherdsOf(item?.nbt))
    .putCompound(POT_ITEM, NbtMap.EMPTY)
    .putByte(ANIMATION, STILL)
    .build()

/** What the decorated pot's block entity, [data], holds, made with [items], or null for nothing. */
internal fun potItemOf(data: NbtMap, items: ItemStacks): ItemStack? =
    data.getCompound(POT_ITEM, null)?.takeIf { it.isNotEmpty() }?.let(items::fromNbt)?.second

/**
 * [held] put into the decorated pot at [pos], one at a time, as BDS's
 * DecoratedPotBlock does: one goes into an empty pot, or another of the
 * same while it isn't full, and the pot wobbles, sounding higher the fuller
 * it is, and dust rises out of it. Anything else, an empty hand included,
 * the pot refuses, with a smaller wobble and its sound. It always takes the
 * click.
 */
fun FlatWorld.useDecoratedPot(pos: BlockPos, held: ItemStack?): ItemUsedOn {
    val data = blockEntityAt(pos) ?: decoratedPotData(null)
    val inside = potItems[pos]
    val stored = when {
        held == null -> null
        inside == null -> held.copy(count = 1)
        inside.sameKindAs(held) && inside.count < inside.item.maxStackSize -> inside.copy(count = inside.count + 1)
        else -> null
    }
    if (stored == null) {
        setBlockEntity(pos, data.toBuilder().putByte(ANIMATION, WOBBLE_REFUSED).build())
        return ItemUsedOn(listOf(pos), BlockSound(pos, "block.decorated_pot.insert_fail", -1, centred = false))
    }
    potItems[pos] = stored
    setBlockEntity(pos, data.toBuilder().putCompound(POT_ITEM, itemData(stored)).putByte(ANIMATION, WOBBLE).build())
    unsaved += pos.chunk
    powerChanges += pos
    val pitch = ((stored.count * 0.5f / stored.item.maxStackSize + PITCH_BASE) * 1000).toInt()
    val plume = Vec3(pos.x + 0.5f, pos.y + PLUME_HEIGHT, pos.z + 0.5f)
    return ItemUsedOn(
        listOf(pos),
        BlockSound(pos, "block.decorated_pot.insert", pitch, centred = false),
        HeldAfter.USED_UP,
        events = listOf(WorldEvent(pos, DUST_PLUME, 0, at = plume)),
    )
}

/** An item as a block entity keeps one, without the slot a container's would have. */
private fun itemData(stack: ItemStack): NbtMap = ItemStacks.nbtOf(stack, 0).toBuilder().apply { remove("Slot") }.build()

/** The decorated pot's block entity, [data], still, as it's saved and as clients that see it afresh are sent it: a wobble is shown once. */
internal fun stillPot(data: NbtMap): NbtMap = if (data.getByte(ANIMATION, STILL) == STILL) data else data.toBuilder().putByte(ANIMATION, STILL).build()

/**
 * Whether [tool] shatters a decorated pot it breaks, as BDS's test has it:
 * a trident always, and any other tool, a sword, axe, pickaxe, shovel or
 * hoe, or a mace, without Silk Touch.
 */
internal fun shattersPot(tool: ItemStack?): Boolean {
    val name = tool?.item?.name ?: return false
    if (name == "minecraft:trident") return true
    val isTool = name == "minecraft:mace" || TOOL_ENDINGS.any(name::endsWith)
    return isTool && tool.levelOf(SILK_TOUCH) == 0
}

private val TOOL_ENDINGS = listOf("_sword", "_axe", "_pickaxe", "_shovel", "_hoe")

/**
 * What a decorated pot broken with its block entity [data] drops: shattered,
 * each side's sherd, or a brick for a plain side, and otherwise the pot
 * whole, keeping its sherds, as BDS's item carries them, and stacking with
 * plain pots if it has none.
 */
internal fun potDrops(data: NbtMap?, shattered: Boolean, stacks: ItemStacks): List<ItemStack> {
    val sherds = sherdsOf(data)
    if (shattered) return (0 until SIDES).mapNotNull { side -> stacks.of(sherds.getOrNull(side)?.ifEmpty { null } ?: BRICK) }
    val pot = stacks.of(DECORATED_POT) ?: return emptyList()
    if (sherds.none { it.isNotEmpty() }) return listOf(pot)
    return listOf(pot.copy(nbt = NbtMap.builder().putList(SHERDS, NbtType.STRING, sherds).build()))
}
