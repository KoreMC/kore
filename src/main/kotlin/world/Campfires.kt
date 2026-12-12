package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.koremc.registry.BlockState
import org.koremc.registry.FIRE_ASPECT
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.Recipes
import org.koremc.registry.levelOf
import kotlin.random.Random

/** How many things a campfire cooks at once. */
internal const val CAMPFIRE_SPOTS = 4

/** How long a campfire takes to cook something: half a minute. */
internal const val CAMPFIRE_COOK_TICKS = 600

/** How often a lit campfire crackles: a tick in fifty. */
private const val CRACKLE_ODDS = 1f / 50

private const val CRACKLE = "block.campfire.crackle"
private const val EXTINGUISH = "extinguish.fire"
private const val IGNITE = "ignite"

/** The game's event of food going on a campfire. */
private const val FOOD_ADDED = 1040

private const val SOUL_CAMPFIRE_BLOCK = "minecraft:soul_campfire"

val BlockState.isCampfire get() = name == "minecraft:campfire" || name == SOUL_CAMPFIRE_BLOCK

/** Whether this campfire is lit. */
private val BlockState.campfireLit get() = properties[CAMPFIRE_OUT] != bit(true)

/** The recipes a campfire of this kind cooks by, as the game's recipes name its block. */
private val BlockState.cooksAs get() = if (name == SOUL_CAMPFIRE_BLOCK) "soul_campfire" else "campfire"

/**
 * What cooks on a campfire, as BDS's campfire block entity keeps it: what's
 * on each of its four spots, if anything, and how long it's cooked there.
 */
internal class Cooking(val food: Array<ItemStack?> = arrayOfNulls(CAMPFIRE_SPOTS), val times: IntArray = IntArray(CAMPFIRE_SPOTS)) {
    val isEmpty get() = food.all { it == null }

    /** The campfire's block entity, as BDS saves it and as clients draw the food from: each spot's time, and its item, if it has one. */
    fun data(): NbtMap {
        val data = NbtMap.builder().putString("id", "Campfire")
        for (spot in 0 until CAMPFIRE_SPOTS) {
            data.putInt("ItemTime${spot + 1}", times[spot])
            food[spot]?.let { data.putCompound("Item${spot + 1}", ItemStacks.nbtOf(it, 0).toBuilder().apply { remove("Slot") }.build()) }
        }
        return data.build()
    }

    companion object {
        /** What a campfire's saved block entity, [data], had cooking, made with [items]. */
        fun of(data: NbtMap, items: ItemStacks) = Cooking(
            Array(CAMPFIRE_SPOTS) { spot -> data.getCompound("Item${spot + 1}", null)?.let(items::fromNbt)?.second },
            IntArray(CAMPFIRE_SPOTS) { spot -> data.getInt("ItemTime${spot + 1}", 0) },
        )
    }
}

/**
 * Uses [held] on the campfire [state] at [pos], as BDS's CampfireBlock::use
 * does: a shovel puts out a lit one, a Fire Aspect item lights one that's
 * out, unless it's in water, each wearing the item, and food the campfire
 * cooks, by [recipes], goes on its first free spot, one at a time, unless
 * it's in water. Flint and steel lights it as [ignite] has it. Null for a
 * use that does none of that, like food on a campfire with no room.
 */
fun FlatWorld.useCampfire(pos: BlockPos, state: BlockState, held: ItemStack?, recipes: Recipes): ItemUsedOn? {
    held ?: return null
    if (held.item.name.endsWith("_shovel")) {
        if (!state.campfireLit) return null
        set(pos, blocks.find(state.name, state.properties + (CAMPFIRE_OUT to bit(true))) ?: return null)
        return ItemUsedOn(listOf(pos), BlockSound(pos, EXTINGUISH, -1, centred = false), HeldAfter.WORN)
    }
    if (held.levelOf(FIRE_ASPECT) > 0) {
        if (state.campfireLit || isWet(pos)) return null
        set(pos, blocks.find(state.name, state.properties + (CAMPFIRE_OUT to bit(false))) ?: return null)
        return ItemUsedOn(listOf(pos), BlockSound(pos, IGNITE, -1, centred = false), HeldAfter.WORN)
    }
    if (isWet(pos) || recipes.cook(state.cooksAs, held) == null) return null
    val cooking = campfires.getOrPut(pos) { Cooking() }
    val spot = cooking.food.indexOfFirst { it == null }.takeIf { it >= 0 } ?: return null
    cooking.food[spot] = held.copy(count = 1)
    cooking.times[spot] = 0
    setBlockEntity(pos, cooking.data())
    unsaved += pos.chunk
    return ItemUsedOn(listOf(pos), held = HeldAfter.USED_UP, events = listOf(WorldEvent(pos, FOOD_ADDED, 0, centred = false)))
}

/**
 * Cooks on every campfire with food on it for a tick, by [recipes], as
 * BDS's campfire ticks: on a lit one, each thing cooks a tick, and drops
 * off cooked once it's had [CAMPFIRE_COOK_TICKS], and now and then the
 * campfire crackles, in [sounds]. One that's out forgets how long its food
 * has cooked. Returns where campfires' food changed, for clients to draw.
 */
internal fun FlatWorld.cookOnCampfires(recipes: Recipes, sounds: MutableList<BlockSound>, random: Random = Random.Default): List<BlockPos> {
    val changed = mutableListOf<BlockPos>()
    for ((pos, cooking) in campfires.entries.map { it.key to it.value }) {
        val state = stateAt(pos)?.takeIf { it.isCampfire }
        if (state == null) {
            campfires.remove(pos)
            continue
        }
        if (!state.campfireLit) {
            cooking.times.fill(0)
            continue
        }
        var done = false
        for (spot in 0 until CAMPFIRE_SPOTS) {
            val food = cooking.food[spot] ?: continue
            if (++cooking.times[spot] < CAMPFIRE_COOK_TICKS) continue
            cooking.food[spot] = null
            cooking.times[spot] = 0
            recipes.cook(state.cooksAs, food)?.let { dropFromBlock(pos, listOf(it)) }
            done = true
        }
        if (done) {
            setBlockEntity(pos, cooking.data())
            unsaved += pos.chunk
            changed += pos
        }
        if (random.nextFloat() < CRACKLE_ODDS) sounds += BlockSound(pos, CRACKLE, -1)
        if (cooking.isEmpty) campfires.remove(pos)
    }
    return changed
}

/**
 * Water coming into, or over, the campfire at [pos]: a lit one goes out,
 * with its sound, in [sounds], and water in its own block throws off what
 * was cooking on it. Whether the campfire changed.
 */
internal fun FlatWorld.soakCampfire(pos: BlockPos, sounds: MutableList<BlockSound>): Boolean {
    val state = stateAt(pos)?.takeIf { it.isCampfire } ?: return false
    val inside = isWet(pos)
    if (!inside && !isWet(pos.side(Face.UP))) return false
    var changed = false
    if (state.campfireLit) {
        set(pos, blocks.find(state.name, state.properties + (CAMPFIRE_OUT to bit(true))) ?: return false)
        sounds += BlockSound(pos, EXTINGUISH, -1, centred = false)
        changed = true
    }
    if (inside) {
        val food = campfires.remove(pos)?.food?.filterNotNull().orEmpty()
        if (food.isNotEmpty()) {
            dropFromBlock(pos, food)
            setBlockEntity(pos, Cooking().data())
            changed = true
        }
    }
    return changed
}
