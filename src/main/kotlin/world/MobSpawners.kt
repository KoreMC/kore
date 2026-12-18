package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.entity.EntityState
import org.koremc.entity.walkTargetValue
import org.koremc.protocol.Difficulty
import org.koremc.registry.Enchantments
import org.koremc.registry.ItemStacks
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.random.Random

/*
 * Monster spawners, as Basalt ports BDS's BaseMobSpawner. Each tick with a
 * survival or adventure player within its RequiredPlayerRange of its middle
 * (a negative range reaches everywhere), its delay counts down. At nought it
 * tries SpawnCount spots around it, each a block with nothing solid in it, at
 * most SpawnRange blocks off by steps. With MaxNearbyEntities of its mob
 * already in the box SpawnRange * 2 to the sides and 4 up and down, it only
 * starts its delay again. Otherwise the mob comes as a natural one, if its
 * own spawn check passes, and LevelEvent 2004 shows it at the spawner. After
 * a spawn, or with the box full, the delay is drawn again between
 * MinSpawnDelay and MaxSpawnDelay, the next SpawnData drawn from
 * SpawnPotentials by weight, and BlockEvent 1 tells clients.
 */

internal const val MOB_SPAWNER = "minecraft:mob_spawner"
private const val ENTITY_ID = "MobSpawner"

/** LevelEvent ParticlesMobSpawn, shown at the spawner as its mob comes. */
private const val SPAWN_EVENT = 2004

/** The block event that tells clients the delay was drawn again. */
private const val DELAY_EVENT = 1

/** The height of the box the spawner counts its mobs in, up and down. */
private const val COUNT_HEIGHT = 4f

/** The light a monster may spawn in at most, as the game has it. */
private const val SPAWNER_MONSTER_LIGHT = 7

/** The classes whose spawn check always finds it dark enough, as BDS's do. */
private val ALWAYS_DARK = setOf("blaze", "piglin", "piglin_brute", "ghast", "pillager")

/** The classes whose spawn check always passes. */
private val ALWAYS_SPAWN = setOf("warden", "creaking", "sulfur_cube")

/**
 * One monster spawner's block entity, as BDS's BaseMobSpawner keeps it: its
 * delay and the two it's drawn between, how many it tries at once, how many
 * of its mob may be near, how near a player must be, how far off it spawns,
 * its mob, and the SpawnData drawn from its potentials. [saved] is what it
 * was loaded from, which it writes back with its own fields over it.
 */
internal class MobSpawner(
    var delay: Int = 20,
    val minDelay: Int = 200,
    val maxDelay: Int = 800,
    val count: Int = 4,
    val maxNearby: Int = 6,
    val playerRange: Int = 16,
    val spawnRange: Int = 4,
    var identifier: String = "",
    internal var spawnData: Potential? = null,
    internal var potentials: List<Potential> = emptyList(),
    private val saved: NbtMap = NbtMap.EMPTY,
) {
    /** The mob it makes: its SpawnData's, or its own. */
    val mob: String get() = spawnData?.type?.takeIf { it.isNotEmpty() } ?: identifier

    /** As BDS saves it: what it was loaded from, with its own fields written over. */
    fun data(): NbtMap {
        val data = if (saved.isEmpty()) {
            NbtMap.builder().putString("id", ENTITY_ID).putFloat("DisplayEntityWidth", 0.8f).putFloat("DisplayEntityHeight", 1.8f).putFloat("DisplayEntityScale", 1f)
        } else {
            saved.toBuilder()
        }
        data.putString("EntityIdentifier", identifier)
            .putShort("Delay", delay.toShort())
            .putShort("MinSpawnDelay", minDelay.toShort())
            .putShort("MaxSpawnDelay", maxDelay.toShort())
            .putShort("SpawnCount", count.toShort())
            .putShort("MaxNearbyEntities", maxNearby.toShort())
            .putShort("RequiredPlayerRange", playerRange.toShort())
            .putShort("SpawnRange", spawnRange.toShort())
        data.remove("SpawnData")
        spawnData?.let { drawn ->
            // The potential it was drawn from goes back as it was saved, whatever else it held.
            val entry = saved.getList("SpawnPotentials", NbtType.COMPOUND, emptyList()).firstOrNull { Potential.of(it) == drawn }
            data.putCompound("SpawnData", entry ?: NbtMap.builder().putInt("Weight", drawn.weight).putString("TypeId", drawn.type).build())
        }
        if (potentials.isEmpty()) data.remove("SpawnPotentials")
        return data.build()
    }

    companion object {
        /** BDS's BaseMobSpawner::load: a field that's missing keeps its default. */
        fun of(data: NbtMap): MobSpawner {
            fun number(name: String, default: Int) = (data[name] as? Number)?.toInt() ?: default
            return MobSpawner(
                number("Delay", 20), number("MinSpawnDelay", 200), number("MaxSpawnDelay", 800), number("SpawnCount", 4),
                number("MaxNearbyEntities", 6), number("RequiredPlayerRange", 16), number("SpawnRange", 4),
                data.getString("EntityIdentifier", ""),
                data.getCompound("SpawnData", null)?.let(Potential::of),
                data.getList("SpawnPotentials", NbtType.COMPOUND, emptyList()).map(Potential::of),
                data,
            )
        }
    }
}

/** What monster spawners did in a tick: the block entities to show clients again, their block events, and where mobs came, with the event's data. */
internal class MobSpawnersDid {
    val shown = LinkedHashSet<BlockPos>()
    val delays = mutableListOf<BlockPos>()
    val spawned = mutableListOf<Pair<BlockPos, Int>>()
}

/** The monster spawner at [pos], as its block entity has it, or a new one. Null if there's none there. */
internal fun FlatWorld.mobSpawnerAt(pos: BlockPos): MobSpawner? {
    stateAt(pos)?.takeIf { it.name == MOB_SPAWNER } ?: return null
    return mobSpawners.getOrPut(pos) { blockEntityAt(pos)?.takeIf { it.getString("id", "") == ENTITY_ID }?.let(MobSpawner::of) ?: MobSpawner() }
}

/**
 * A spawn egg of [type] used on the monster spawner at [pos], as BDS's
 * MobSpawnerBlockActor::setMob: it makes that mob from now on, whatever it
 * drew from before. False if there's no monster spawner there.
 */
fun FlatWorld.setMobSpawnerMob(pos: BlockPos, type: String): Boolean {
    val spawner = mobSpawnerAt(pos) ?: return false
    spawner.identifier = type
    spawner.spawnData = null
    spawner.potentials = emptyList()
    setBlockEntity(pos, spawner.data())
    unsaved += pos.chunk
    return true
}

/**
 * What the monster spawner at [pos] shows clients, if there's one there:
 * its whole block entity, as BDS sends it, with where it is, without which
 * the client draws no mob in it.
 */
fun FlatWorld.mobSpawnerShown(pos: BlockPos): NbtMap? = mobSpawners[pos]?.data()?.toBuilder()?.putInt("x", pos.x)?.putInt("y", pos.y)?.putInt("z", pos.z)?.build()

/** Whether a survival or adventure player's eyes, of [players], are within [range] of the block's middle: anywhere, for a negative range. */
private fun playerWithin(pos: BlockPos, range: Int, players: List<Vec3>): Boolean {
    val middle = pos.centre
    return players.any { range < 0 || it.distanceTo(middle) < range }
}

/**
 * Runs each monster spawner a tick, as BDS's BaseMobSpawner does, near the
 * survival and adventure players whose eyes are at [players]: its delay
 * counts down while one is in range, and at nought it spawns its mob
 * around it, as a natural one, wearing its SpawnData's table, then waits
 * again. Peaceful keeps monsters from coming, as their spawn check does.
 * What they did goes into [did].
 */
internal fun FlatWorld.tickMobSpawners(players: List<Vec3>, items: ItemStacks, enchantments: Enchantments, random: Random, did: MobSpawnersDid) {
    if (mobSpawners.isEmpty()) return
    for (pos in mobSpawners.keys.sortedWith(compareBy({ it.x }, { it.y }, { it.z }))) {
        if (stateAt(pos)?.name != MOB_SPAWNER) {
            mobSpawners.remove(pos)
            continue
        }
        val spawner = mobSpawners[pos] ?: continue
        if (spawner.mob.isEmpty() || !playerWithin(pos, spawner.playerRange, players)) continue
        if (spawner.delay > 0) {
            spawner.delay--
            continue
        }
        if (spawner.delay == -1) {
            resetSpawnerDelay(pos, spawner, random, did)
            continue
        }
        val name = spawner.mob.substringBefore('<')
        val event = spawner.mob.substringAfter('<', "").removeSuffix(">").ifEmpty { null }
        val kind = MobKind.of(name) ?: continue
        var spawned = false
        for (attempt in 0 until spawner.count) {
            val spot = spawnerSpot(pos, spawner.spawnRange, random) ?: continue
            val side = spawner.spawnRange * 2f
            val crowd = mobs.count { mob ->
                mob.kind == kind && !mob.dead &&
                    mob.position.x + mob.kind.width / 2 > pos.x - side && mob.position.x - mob.kind.width / 2 < pos.x + side &&
                    mob.position.y + mob.kind.height > pos.y - COUNT_HEIGHT && mob.position.y < pos.y + COUNT_HEIGHT &&
                    mob.position.z + mob.kind.width / 2 > pos.z - side && mob.position.z - mob.kind.width / 2 < pos.z + side
            }
            if (crowd >= spawner.maxNearby) {
                resetSpawnerDelay(pos, spawner, random, did)
                spawned = false
                break
            }
            if (!spawnerCheck(kind, spot, random)) continue
            val mob = spawnMob(kind, spot, random.nextFloat() * 360f, random = random, spawnEvent = event)
            mob.despawns = true
            spawner.spawnData?.equipment?.takeIf { loot[it] != null }?.let { table ->
                mob.equip(loot.roll(table, mob.death(), random).mapNotNull { items.stackOf(it, enchantments, random) })
            }
            did.spawned += pos to (ceil(kind.width).toInt() + (ceil(kind.height).toInt() shl 8))
            spawned = true
        }
        if (spawned) resetSpawnerDelay(pos, spawner, random, did)
    }
}

/** One spot a spawner at [pos] draws, if its block holds nothing solid and it's within [range] of the spawner by steps. */
private fun FlatWorld.spawnerSpot(pos: BlockPos, range: Int, random: Random): Vec3? {
    val x = pos.x + (random.nextFloat() - random.nextFloat()) * range + 0.5f
    val y = (pos.y + random.nextInt(3) - 1).toFloat()
    val z = pos.z + (random.nextFloat() - random.nextFloat()) * range + 0.5f
    val block = BlockPos(floor(x).toInt(), y.toInt(), floor(z).toInt())
    if (stateAt(block) == null || collisionAt(block).isNotEmpty()) return null
    val steps = abs(block.x - pos.x) + abs(block.y - pos.y) + abs(block.z - pos.z)
    return Vec3(x, y, z).takeIf { steps <= range }
}

/**
 * The check BDS's Spawner::spawnMob runs for a spawner's mob, as Basalt
 * ports it: a slime in a flat world passes one time in four; a monster
 * wants the dark, and none comes in peaceful; no mob that fire hurts comes
 * over magma or a campfire; and the spot must be one it'd walk to.
 */
private fun FlatWorld.spawnerCheck(kind: MobKind, at: Vec3, random: Random): Boolean {
    val bare = kind.entity.removePrefix("minecraft:")
    val definition = mobDefinition(kind)
    val monster = definition.spawnCategory == "monster"
    if ((monster || definition.hostile) && difficulty == Difficulty.PEACEFUL) return false
    if (bare in ALWAYS_SPAWN) return true
    if (kind == MobKind.SLIME && random.nextInt(4) != 1) return false
    val feet = at.toBlockPos()
    if (monster && bare !in ALWAYS_DARK && (blockLightAt(feet) != 0 || internalLightAt(feet) > SPAWNER_MONSTER_LIGHT)) return false
    val fireImmune = definition.traits(EntityState(definition)).fireImmune
    val under = mobTerrain.block(feet.x, feet.y - 1, feet.z)
    if (!fireImmune && (under?.magma == true || under?.campfire == true)) return false
    return walkTargetValue(kind.entity, fireImmune, mobTerrain, feet.x, feet.y, feet.z, nether = false) >= 0f
}

/** BDS's BaseMobSpawner::delay: a new wait between the two delays, the next SpawnData drawn from its potentials by weight, and clients told. */
private fun FlatWorld.resetSpawnerDelay(pos: BlockPos, spawner: MobSpawner, random: Random, did: MobSpawnersDid) {
    spawner.delay = spawner.minDelay + if (spawner.maxDelay > spawner.minDelay) random.nextInt(spawner.maxDelay - spawner.minDelay) else 0
    if (spawner.potentials.isNotEmpty()) {
        val total = spawner.potentials.sumOf { it.weight }
        var roll = if (total > 0) random.nextInt(total) else 0
        val before = spawner.mob
        spawner.spawnData = spawner.potentials.firstOrNull {
            roll -= it.weight
            roll < 0
        }
        if (spawner.mob != before) did.shown += pos
    }
    setBlockEntity(pos, spawner.data())
    unsaved += pos.chunk
    did.delays += pos
}
