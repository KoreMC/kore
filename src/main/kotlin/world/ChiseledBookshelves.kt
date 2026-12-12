package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.koremc.inventory.SlotStack
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStack

internal const val CHISELED_BOOKSHELF = "minecraft:chiseled_bookshelf"

/** How many books a chiseled bookshelf holds: two rows of three. */
internal const val BOOKSHELF_SLOTS = 6

/** The slot a comparator reads, one more than the slot last used, and none for 0. */
internal const val LAST_SLOT = "LastInteractedSlot"

private const val BOOKS_STORED = "books_stored"
private const val ENCHANTED_BOOK = "minecraft:enchanted_book"

/** Where across a chiseled bookshelf's front one column ends and the next starts, and where its top row starts. */
private const val FIRST_COLUMN = 0.3125f
private const val LAST_COLUMN = 0.6875f
private const val TOP_ROW = 0.5f

/** The item tag of what a chiseled bookshelf holds: books, enchanted, written and to write in. */
const val BOOKSHELF_BOOKS = "minecraft:bookshelf_books"

/** A chiseled bookshelf's block entity, the slot last used, [last], kept in it, and its books kept apart, as a container's are. */
internal fun bookshelfData(last: Int = 0): NbtMap = NbtMap.builder().putString("id", "ChiseledBookshelf").putInt(LAST_SLOT, last).build()

/**
 * The slot of a chiseled bookshelf facing out of [front] a click at
 * [click] on its front picks, as BDS has them: thirds across, split at
 * 0.3125 and 0.6875, the top row from half way up, a click on an edge
 * picking the first slot it's on. Null for a click off the front.
 */
internal fun bookSlot(front: Face, click: Vec3): Int? {
    val across = when (front) {
        Face.NORTH -> 1f - click.x
        Face.SOUTH -> click.x
        Face.WEST -> click.z
        Face.EAST -> 1f - click.z
        else -> return null
    }
    val column = when {
        across < 0f || across > 1f -> return null
        across <= FIRST_COLUMN -> 0
        across <= LAST_COLUMN -> 1
        else -> 2
    }
    val row = when {
        click.y < 0f || click.y > 1f -> return null
        click.y >= TOP_ROW -> 0
        else -> 1
    }
    return row * 3 + column
}

/**
 * A click on the chiseled bookshelf [state] at [pos], on its [face], at
 * [click] across it, holding [held], as BDS's ChiseledBookshelfBlock takes
 * it: only its front takes clicks. A slot with a book gives it to the
 * player; an empty one takes one of what's held, if it's among [books],
 * and otherwise the click does nothing. The slot used is the one a
 * comparator reads, and the books each slot holds show on the front. Null
 * for a click that isn't on its front.
 */
fun FlatWorld.useBookshelf(pos: BlockPos, state: BlockState, face: Face, click: Vec3, held: ItemStack?, books: Set<String>): ItemUsedOn? {
    val front = (state.properties[DIRECTION] as? Int)?.let(Face::ofLegacyIndex) ?: return null
    if (face != front) return null
    val slot = bookSlot(front, inBlock(pos, click)) ?: return null
    val shelf = bookshelfAt(pos)
    val book = shelf[slot]?.stack
    if (book != null) {
        shelf[slot] = null
        shelved(pos, state, slot)
        val enchanted = if (book.item.name == ENCHANTED_BOOK) ".enchanted" else ""
        return ItemUsedOn(listOf(pos), BlockSound(pos, "block.chiseled_bookshelf.pickup$enchanted", state.networkId), given = book)
    }
    if (held == null || held.item.name !in books) return ItemUsedOn(emptyList())
    shelf[slot] = SlotStack(held.copy(count = 1), newStackId())
    shelved(pos, state, slot)
    val enchanted = if (held.item.name == ENCHANTED_BOOK) ".enchanted" else ""
    return ItemUsedOn(listOf(pos), BlockSound(pos, "block.chiseled_bookshelf.insert$enchanted", state.networkId), HeldAfter.USED_UP)
}

/** A click as the client gives it, inside the block at [pos], from its lowest corner, whether it came that way or as a point in the world. */
private fun inBlock(pos: BlockPos, click: Vec3) = Vec3(
    if (click.x in 0f..1f) click.x else click.x - pos.x,
    if (click.y in 0f..1f) click.y else click.y - pos.y,
    if (click.z in 0f..1f) click.z else click.z - pos.z,
)

/** After [slot] of the chiseled bookshelf [state] at [pos] took or gave a book: it's the slot last used, and the front shows the books there are. */
private fun FlatWorld.shelved(pos: BlockPos, state: BlockState, slot: Int) {
    setBlockEntity(pos, bookshelfData(slot + 1))
    val shelf = bookshelfAt(pos)
    val stored = (0 until BOOKSHELF_SLOTS).filter { shelf[it] != null }.fold(0) { bits, it -> bits or (1 shl it) }
    blocks.find(state.name, state.properties + (BOOKS_STORED to stored))?.takeIf { it != state }?.let { set(pos, it) }
    unsaved += pos.chunk
    powerChanges += pos
}

/** The slot a comparator reads from the chiseled bookshelf at [pos]: the one last used, counting from 1, or 0. */
internal fun FlatWorld.lastShelfSlot(pos: BlockPos): Int = blockEntityAt(pos)?.getInt(LAST_SLOT, 0) ?: 0
