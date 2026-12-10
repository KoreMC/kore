package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.registry.ItemStacks
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Beehives and bee nests, as Basalt ports the game's BeehiveBlock and
 * BeehiveBlockActor: up to three bees inside, kept in the hive's block
 * entity, each let out when its stay is up on a fair day, a bee that
 * brought nectar filling the honey a level; shears or a bottle take a full
 * hive's honey, and bees not calmed by a lit campfire below come out
 * angry, as they do when the hive is broken without Silk Touch or burns.
 */

private const val MAX_OCCUPANTS = 3
const val FULL_HONEY = 5
private const val HONEY = "honey_level"
/** The ticks a bee stays as it goes in: with nectar, else without; and for the bees a new nest is made with. */
private const val STAY_WITH_NECTAR = 2400
private const val STAY = 600
private const val STAY_SPAWNED = 100
private const val ENTER = "block.beehive.enter"
private const val EXIT = "block.beehive.exit"
private const val WORK = "block.beehive.work"
private const val HIVE_SHEAR = "block.beehive.shear"
private const val RETURNED = "minecraft:bee_returned_to_hive"
private const val OCCUPANTS = "Occupants"
private const val SPAWN_BEES = "ShouldSpawnBees"
private const val HAS_NECTAR = "minecraft:has_nectar"
/** The faces as the game's direction state turns them, and each face's step: down, up, north, south, west, east. */
private val FACING = intArrayOf(3, 4, 2, 5)
private val STEP = arrayOf(intArrayOf(0, -1, 0), intArrayOf(0, 1, 0), intArrayOf(0, 0, -1), intArrayOf(0, 0, 1), intArrayOf(-1, 0, 0), intArrayOf(1, 0, 0))
/** How far down a campfire calms the bees: the blocks below, through air, up to five. */
private const val SMOKE_REACH = 5

fun isHive(name: String) = name == "minecraft:beehive" || name == "minecraft:bee_nest"

/** One bee inside: its identifier, what it was saved as (none for a bee the nest was made with), and its ticks left to stay. */
private class Occupant(val identifier: String, val data: NbtMap?, var ticks: Int)

private fun occupantsOf(data: NbtMap?): MutableList<Occupant> =
    data?.getList(OCCUPANTS, NbtType.COMPOUND, emptyList()).orEmpty().mapTo(ArrayList()) { entry ->
        Occupant(entry.getString("ActorIdentifier", "minecraft:bee"), entry.getCompound("SaveData", null)?.takeIf { it.isNotEmpty() }, entry.getInt("TicksLeftToStay", 0))
    }

private fun occupantNbt(o: Occupant) = NbtMap.builder()
    .putString("ActorIdentifier", o.identifier)
    .putCompound("SaveData", o.data ?: NbtMap.EMPTY)
    .putInt("TicksLeftToStay", o.ticks)
    .build()

private fun FlatWorld.hiveAt(at: BlockPos) = stateAt(at)?.takeIf { isHive(it.name) }

/** Keeps the bees of the hive at [at] in its block entity, and ticks it while it has bees to let out. */
private fun FlatWorld.putHive(at: BlockPos, occupants: List<Occupant>, spawnBees: Boolean) {
    val data = (blockEntityAt(at)?.toBuilder() ?: NbtMap.builder().putString("id", "Beehive"))
        .putList(OCCUPANTS, NbtType.COMPOUND, occupants.map(::occupantNbt))
        .putByte(SPAWN_BEES, if (spawnBees) 1 else 0)
        .build()
    setBlockEntity(at, data)
    if (occupants.isNotEmpty() || spawnBees) hives += at else hives -= at
}

/** A hive just read from a save, whose bees, or bees to come, it ticks. */
internal fun FlatWorld.hiveRestored(at: BlockPos, data: NbtMap) {
    if (data.getList(OCCUPANTS, NbtType.COMPOUND, emptyList()).isNotEmpty() || data.getByte(SPAWN_BEES, 0).toInt() != 0) hives += at
}

/** How many bees the hive at [at] holds. */
fun FlatWorld.beesIn(at: BlockPos) = occupantsOf(blockEntityAt(at)).size

private fun step(at: BlockPos, face: Int) = STEP[face].let { BlockPos(at.x + it[0], at.y + it[1], at.z + it[2]) }

/** The sound of a hive at a point, for those near to hear. */
private fun FlatWorld.hiveSound(name: String, at: Vec3) {
    hiveSounds += name to at
}

/**
 * The hives' tick, as BeehiveBlockActor's: a new nest's two or three bees
 * go in while mobs may spawn, a hive with bees hums now and then, and each
 * bee whose stay is up may come out.
 */
internal fun FlatWorld.tickHives(items: ItemStacks, random: Random, news: MutableList<MobNews>) {
    hiveItems = items
    for (at in hives.sortedWith(compareBy({ it.x }, { it.y }, { it.z }))) {
        if (hiveAt(at) == null) {
            hives -= at
            continue
        }
        val data = blockEntityAt(at)
        val occupants = occupantsOf(data)
        var spawnBees = (data?.getByte(SPAWN_BEES, 0)?.toInt() ?: 0) != 0
        var changed = false
        if (spawnBees && rules.doMobSpawning) {
            repeat(2 + random.nextInt(2)) { occupants += Occupant("minecraft:bee", null, STAY_SPAWNED) }
            spawnBees = false
            changed = true
        }
        if (occupants.isNotEmpty() && random.nextInt(1000) <= 4) hiveSound(WORK, at.centre)
        val before = occupants.size
        occupants.removeAll { releaseOnTime(at, it, items, random, news) }
        // The stays counted down, kept for the next tick.
        changed = changed || before > 0
        if (changed) putHive(at, occupants, spawnBees) else if (occupants.isEmpty() && !spawnBees) hives -= at
    }
}

/** A clear day: it's day, and no rain. */
private fun FlatWorld.fairDay() = skyDarkening() < 4 && !weather.raining

/** The bee's stay counts down; once it's up, on a fair day, one tick in 20 it comes out the front if that's open. True if it left. */
private fun FlatWorld.releaseOnTime(at: BlockPos, occupant: Occupant, items: ItemStacks, random: Random, news: MutableList<MobNews>): Boolean {
    if (occupant.ticks != 0) occupant.ticks--
    if (!fairDay()) return false
    if (occupant.ticks != 0 || random.nextInt(20) != 0) return false
    val hive = hiveAt(at) ?: return false
    val direction = (hive.properties["direction"] as? Number)?.toInt()?.takeIf { it in 0..3 }
    val face = direction?.let { FACING[it] } ?: 3
    if (stateAt(step(at, face))?.name != "minecraft:air") return false
    val bee = releaseBee(at, occupant, face, items) ?: return false
    if (bee.boolProperty(HAS_NECTAR)) fillHoney(at)
    hiveSound(EXIT, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()))
    bee.runEvent("minecraft:exited_hive")
    return true
}

/** A bee back out of the hive by a face: in the middle of the block there, its home the hive, turned away from it. */
private fun FlatWorld.releaseBee(at: BlockPos, occupant: Occupant, face: Int, items: ItemStacks): Mob? {
    val front = step(at, face)
    val feet = Vec3(front.x + 0.5f, front.y + 0.5f, front.z + 0.5f)
    val kind = MobKind.of(occupant.identifier) ?: return null
    val bee = occupant.data?.let { restoreMob(kind, it, feet, Vec3(0f, 0f, 0f), items) } ?: spawnMob(kind, feet)
    bee.teleport(feet)
    bee.home = intArrayOf(at.x, at.y, at.z)
    val (dx, dy, dz) = STEP[face].let { Triple(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) }
    val yaw = Math.toDegrees(atan2(dz, dx).toDouble()).toFloat() - 90f
    val pitch = -Math.toDegrees(atan2(dy, sqrt(dx * dx + dz * dz)).toDouble()).toFloat()
    bee.face(yaw, pitch)
    return bee
}

/** The honey a level up, to full. */
private fun FlatWorld.fillHoney(at: BlockPos) {
    val hive = hiveAt(at) ?: return
    val level = (hive.properties[HONEY] as? Number)?.toInt() ?: return
    if (level < FULL_HONEY) blocks.find(hive.name, hive.properties + (HONEY to level + 1))?.let {
        this[at] = it
        hiveChanges += at
    }
}

/**
 * `minecraft:bee_returned_to_hive` at a hive: with room, the bee goes in for
 * 2400 ticks if it brought nectar or 600 if not, and is gone; a full hive
 * sends it `minecraft:hive_full`. True if it went in.
 */
internal fun FlatWorld.beeToHive(mob: Mob, at: BlockPos, event: String, news: MutableList<MobNews>): Boolean {
    if (event != RETURNED || hiveAt(at) == null || mob.dead || mobWith(mob.id) !== mob) return false
    val data = blockEntityAt(at)
    val occupants = occupantsOf(data)
    val spawnBees = (data?.getByte(SPAWN_BEES, 0)?.toInt() ?: 0) != 0
    if (occupants.size >= MAX_OCCUPANTS) {
        mob.runEvent("minecraft:hive_full")
        return false
    }
    val ticks = if (mob.boolProperty(HAS_NECTAR)) STAY_WITH_NECTAR else STAY
    occupants += Occupant(mob.kind.entity, savedMob(mob, mob.id), ticks)
    putHive(at, occupants, spawnBees)
    hiveSound(ENTER, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()))
    removeMob(mob.id)
    return true
}

/** Every bee out of the hive at once, by a random open face, or a random side when none is: angry when disturbed, else fleeing a fire. */
fun FlatWorld.emptyHive(at: BlockPos, angry: Boolean, items: ItemStacks, random: Random = Random.Default) {
    val data = blockEntityAt(at)
    val occupants = occupantsOf(data)
    if (occupants.isEmpty()) return
    val spawnBees = (data?.getByte(SPAWN_BEES, 0)?.toInt() ?: 0) != 0
    val open = listOf(2, 5, 3, 4, 1, 0).filter { stateAt(step(at, it))?.name == "minecraft:air" }
    val event = if (angry) "minecraft:exited_disturbed_hive" else "minecraft:exited_hive_on_fire"
    for (occupant in occupants) {
        val face = if (open.isEmpty()) random.nextInt(4) + 2 else open[random.nextInt(open.size)]
        releaseBee(at, occupant, face, items)?.runEvent(event)
    }
    putHive(at, emptyList(), spawnBees)
}

/** A lit campfire under the hive, through no more than air, up to five down. */
private fun FlatWorld.smoked(at: BlockPos): Boolean {
    for (down in 1..SMOKE_REACH) {
        val block = stateAt(BlockPos(at.x, at.y - down, at.z)) ?: return false
        if (block.name == "minecraft:campfire" || block.name == "minecraft:soul_campfire") return (block.properties["extinguished"] as? Number)?.toInt() != 1
        if (block.name != "minecraft:air") return false
    }
    return false
}

/**
 * BeehiveBlock's use: on a full hive, shears take three honeycomb and a
 * glass bottle is filled with honey, the honey then gone; the bees come
 * out angry unless a lit campfire smokes the hive from below. Null when
 * the item does nothing here.
 */
fun FlatWorld.useHive(at: BlockPos, item: String, items: ItemStacks, random: Random = Random.Default): ItemUsedOn? {
    val hive = hiveAt(at) ?: return null
    if ((hive.properties[HONEY] as? Number)?.toInt() != FULL_HONEY) return null
    val shears = item == "minecraft:shears"
    if (!shears && item != "minecraft:glass_bottle") return null
    val honey = if (shears) null else items.of("minecraft:honey_bottle") ?: return null
    if (!smoked(at)) emptyHive(at, true, items, random)
    hiveAt(at)?.let { now -> blocks.find(now.name, now.properties + (HONEY to 0))?.let { this[at] = it } }
    if (honey != null) return ItemUsedOn(listOf(at), held = HeldAfter.SWAPPED, given = honey)
    hiveSound(HIVE_SHEAR, at.centre)
    return ItemUsedOn(listOf(at), held = HeldAfter.WORN, dropped = listOfNotNull(items.of("minecraft:honeycomb")?.copy(count = 3)))
}

/** A hive broken by a player: without Silk Touch, and not in creative, the bees come out angry. */
fun FlatWorld.hiveBroken(at: BlockPos, name: String, creative: Boolean, silkTouch: Boolean, items: ItemStacks, random: Random = Random.Default) {
    if (!isHive(name)) return
    if (!creative && !silkTouch) emptyHive(at, true, items, random)
    hives -= at
}

/** Fire burning a hive sends the bees out fleeing. */
fun FlatWorld.hiveBurning(at: BlockPos, items: ItemStacks, random: Random = Random.Default) {
    if (hiveAt(at) != null) emptyHive(at, false, items, random)
}
