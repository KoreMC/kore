package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.koremc.entity.Death
import org.koremc.registry.BlockState
import org.koremc.registry.Enchantments
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import kotlin.random.Random

internal const val BRUSH = "minecraft:brush"

/** What each block a brush works on turns into once it's brushed clean. */
private val BRUSHED_INTO = mapOf("minecraft:suspicious_sand" to "minecraft:sand", "minecraft:suspicious_gravel" to "minecraft:gravel")

val BlockState.isBrushable get() = name in BRUSHED_INTO

private const val PROGRESS = "brushed_progress"

/** How often a brush strokes a block, at most, and how many strokes brush it clean. */
private const val STROKE_TICKS = 10
private const val STROKES = 10

/** How long a stroke keeps a block busy, how soon it looks again while it is, and how its brushing fades after. */
private const val BUSY_TICKS = 40
private const val BUSY_RETICK = 20
private const val FADE_TICKS = 10
private const val FADE_STEP = 2

/** A block's brushing that hasn't a side yet. */
private const val NO_SIDE = 6

/** How long an item brushed out waits before it can be picked up. */
private const val BRUSHED_PICKUP_DELAY = 10

/** The game's event of a block's dust without its breaking sound. */
private const val DUST_NO_SOUND = 2021

/**
 * A suspicious block being brushed, as BDS's BrushableBlockActor keeps it:
 * what's buried in it, how many strokes it's had, the side it's brushed
 * from, the loot table that's still to fill it, and, while it's worked on,
 * when the next stroke may come and how long it's busy.
 */
internal class Brushable(
    var item: ItemStack?,
    var count: Int,
    var side: Int,
    var lootTable: String?,
    var nextStroke: Long? = null,
    var busyUntil: Long = 0,
) {
    /** Its block entity, as BDS saves it. */
    fun data(): NbtMap {
        val data = NbtMap.builder().putString("id", "BrushableBlock").putInt("brush_count", count).putByte("brush_direction", side.toByte())
        item?.let { data.putCompound("item", ItemStacks.nbtOf(it, 0).toBuilder().apply { remove("Slot") }.build()) }
        lootTable?.let { data.putString("LootTable", it) }
        return data.build()
    }

    companion object {
        /** A suspicious block's brushing as its block entity, [data], kept it, made with [items]. */
        fun of(data: NbtMap?, items: ItemStacks) = Brushable(
            data?.getCompound("item", null)?.takeIf { it.isNotEmpty() }?.let(items::fromNbt)?.second,
            data?.getInt("brush_count", 0) ?: 0,
            data?.getByte("brush_direction", NO_SIDE.toByte())?.toInt() ?: NO_SIDE,
            data?.getString("LootTable", null),
        )
    }
}

/** How brushed a block looks for [count] strokes: not at all, then three steps, as BDS shows it. */
private fun progressOf(count: Int) = when {
    count <= 0 -> 0
    count <= 2 -> 1
    count <= 5 -> 2
    else -> 3
}

/**
 * A stroke of a brush on the [face] of the suspicious block [state] at
 * [pos], as BDS's BrushableBlockActor takes it: at most one every half
 * second, the first keeping the side it's brushed from and filling it from
 * the loot table a structure gave it, rolled by [random] and made with
 * [items] and [enchantments]. Each stroke shows it a step more brushed;
 * the tenth brushes it clean: what was buried in it comes out on the side
 * brushed, it's sand or gravel again, with its sound and dust, and the
 * brush wears. Left alone, its brushing fades. Null for a stroke too soon.
 */
fun FlatWorld.brush(pos: BlockPos, state: BlockState, face: Face, items: ItemStacks, enchantments: Enchantments, random: Random = Random.Default): ItemUsedOn? {
    val into = BRUSHED_INTO[state.name] ?: return null
    val block = brushing.getOrPut(pos) { Brushable.of(blockEntityAt(pos), items) }
    if (block.nextStroke?.let { blockTicks <= it } == true) return null
    if (block.side == NO_SIDE) block.side = face.ordinal
    block.nextStroke = (block.nextStroke ?: blockTicks) + STROKE_TICKS
    block.lootTable?.let { table ->
        block.lootTable = null
        val drop = loot.roll(table, Death(difficulty = difficulty.ordinal), random).firstOrNull()
        block.item = drop?.let { items.stackOf(it, enchantments, random) }
    }
    if (++block.count >= STROKES) {
        brushing.remove(pos)
        block.item?.let { found ->
            val out = Face.entries.getOrNull(block.side)?.let(pos::side) ?: pos
            spawnItem(found, out.centre, Vec3(0f, 0f, 0f), BRUSHED_PICKUP_DELAY)
        }
        setBlockEntity(pos, null)
        set(pos, blocks.defaultOf(into) ?: return null)
        return ItemUsedOn(
            listOf(pos),
            BlockSound(pos, "brush_completed", state.networkId),
            HeldAfter.WORN,
            events = listOf(WorldEvent(pos, DUST_NO_SOUND, state.networkId, centred = false)),
        )
    }
    block.busyUntil = blockTicks + BUSY_TICKS
    schedule(pos, BUSY_TICKS, BlockUpdate.BRUSH)
    showBrushing(pos, state, block)
    return ItemUsedOn(listOf(pos))
}

/** The suspicious block [state] at [pos] shows how brushed [block] is, and keeps it in its block entity. */
private fun FlatWorld.showBrushing(pos: BlockPos, state: BlockState, block: Brushable) {
    setBlockEntity(pos, block.data())
    unsaved += pos.chunk
    val progress = progressOf(block.count)
    if (state.properties[PROGRESS] != progress) blocks.find(state.name, state.properties + (PROGRESS to progress))?.let { set(pos, it) }
}

/**
 * A suspicious block's brushing looked at again: while it's still busy
 * from a stroke, again later; once not, it fades two strokes at a time,
 * until it's forgotten, and its side with it. Whether it looks different.
 */
internal fun FlatWorld.fadeBrushing(pos: BlockPos, state: BlockState): Boolean {
    val block = brushing[pos] ?: return false
    if (!state.isBrushable) {
        brushing.remove(pos)
        return false
    }
    if (blockTicks < block.busyUntil) {
        schedule(pos, BUSY_RETICK, BlockUpdate.BRUSH)
        return false
    }
    block.count = maxOf(0, block.count - FADE_STEP)
    if (block.count == 0) {
        block.side = NO_SIDE
        block.nextStroke = null
        brushing.remove(pos)
    } else {
        schedule(pos, FADE_TICKS, BlockUpdate.BRUSH)
    }
    val before = state.properties[PROGRESS]
    showBrushing(pos, state, block)
    return before != progressOf(block.count)
}
