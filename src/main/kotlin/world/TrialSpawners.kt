package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.entity.Death
import org.koremc.entity.clipBlocks
import org.koremc.protocol.Difficulty
import org.koremc.registry.BlockState
import org.koremc.registry.Enchantments
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

internal const val TRIAL_SPAWNER = "minecraft:trial_spawner"
private const val TRIAL_STATE = "trial_spawner_state"
private const val OMINOUS = "ominous"

/** A trial spawner's states, as its block's `trial_spawner_state` numbers them. */
private const val INACTIVE = 0
private const val WAITING = 1
private const val ACTIVE = 2
private const val WAITING_FOR_REWARD = 3
private const val EJECTING = 4
private const val COOLDOWN = 5

/** How far off a trial spawner finds players, unless its block entity says otherwise. */
private const val PLAYER_RANGE = 14

/** How far its mobs may go before it forgets them. */
private const val MOB_REACH = 47f

/** How far it sees a spot it spawns a mob at. */
private const val SPOT_SIGHT = 200f

/** How long Trial Omen lasts for each level of the Bad Omen it comes from. */
private const val TRIAL_OMEN_TICKS = 18000

/** How long after a trial its reward's drawn, and how often a player's reward comes out. */
private const val REWARD_DELAY = 40L
private const val EJECT_EVERY = 30L

/** How often an ominous trial spawner hangs an item over its trial. */
private const val OMINOUS_DROP_EVERY = 160L

/** How long a trial spawner waits after finding new players before its next mob comes, at least. */
private const val FOUND_WAIT = 40L

/** The game's events of a trial spawner finding players, spawning a mob, putting out a reward, and turning ominous. */
private const val DETECTED = 3611
private const val SPAWNED = 3612
private const val EJECTED = 3613
private const val TURNED_OMINOUS = 3616

/** What a mob's gear, a reward or an item it dropped waits before it can be picked up. */
private const val TRIAL_PICKUP_DELAY = 10

private const val MELEE = "loot_tables/equipment/trial_chamber_melee.json"
private const val RANGED = "loot_tables/equipment/trial_chamber_ranged.json"

/** One of a trial spawner's mobs, or the one it's drawn: by weight, its kind, the table it wears, whether a baby, and a slime's size. */
internal data class Potential(val weight: Int, val type: String, val equipment: String? = null, val baby: Boolean = false, val size: Int? = null) {
    /** As BDS saves its SpawnData. */
    fun data(): NbtMap {
        val data = NbtMap.builder().putInt("Weight", weight).putString("TypeId", type).putByte("IsBaby", bit(baby))
        size?.let { data.putInt("Size", it) }
        equipment?.let { data.putCompound("equipment", NbtMap.builder().putString("loot_table", it).build()) }
        return data.build()
    }

    companion object {
        fun of(data: NbtMap) = Potential(
            (data["Weight"] as? Number)?.toInt() ?: 1,
            data.getString("TypeId", ""),
            data.getCompound("equipment", null)?.getString("loot_table", null),
            (data["IsBaby"] as? Number)?.toInt()?.let { it != 0 } ?: false,
            (data["Size"] as? Number)?.toInt(),
        )
    }
}

/**
 * How a trial spawner runs a trial, as BDS's config has it: how many mobs
 * in all and at once, and how many more for each player past the first,
 * its cooldown, how far off it spawns, how often, the mobs it may spawn,
 * the tables its rewards are drawn from, by weight, and what it hangs over
 * an ominous trial.
 */
internal data class TrialConfig(
    val totalMobs: Float = 6f,
    val simultaneousMobs: Float = 2f,
    val totalPerPlayer: Float = 2f,
    val simultaneousPerPlayer: Float = 1f,
    val cooldown: Long = 36000,
    val spawnRange: Int = 4,
    val ticksBetweenSpawn: Long = 20,
    val potentials: List<Potential> = emptyList(),
    val eject: List<Pair<String, Int>> = listOf("loot_tables/spawners/trial_chamber/key.json" to 1, "loot_tables/spawners/trial_chamber/consumables.json" to 1),
    val ominousDrops: String = "loot_tables/spawners/trial_chamber/items_to_drop_when_ominous.json",
) {
    companion object {
        /** A config BDS registers by name: the normal and ominous ones of each of a trial chamber's spawners. */
        fun named(name: String): TrialConfig? {
            val kindAndMode = name.removePrefix("minecraft:trial_chamber/").takeIf { it != name } ?: return null
            val ominous = kindAndMode.endsWith("/ominous")
            val kind = if (ominous) kindAndMode.removeSuffix("/ominous") else kindAndMode.removeSuffix("/normal").takeIf { it != kindAndMode } ?: return null
            fun counts(total: Float, simultaneous: Float, perPlayer: Float, simultaneousPerPlayer: Float, between: Long = 20) =
                TrialConfig(total, simultaneous, perPlayer, simultaneousPerPlayer, ticksBetweenSpawn = between)
            val equipment = { table: String -> table.takeIf { ominous } }
            val (config, potentials) = when (kind) {
                "breeze" -> (if (ominous) counts(4f, 2f, 1f, 0.5f) else counts(2f, 1f, 1f, 0.5f)) to listOf(Potential(1, "minecraft:breeze"))
                "melee/husk", "melee/zombie", "melee/spider", "small_melee/cave_spider", "small_melee/silverfish", "small_melee/slime" -> {
                    val crowd = ominous && kind in setOf("melee/spider", "small_melee/cave_spider", "small_melee/silverfish")
                    val mob = "minecraft:" + kind.substringAfter('/')
                    val gear = if (kind == "melee/husk" || kind == "melee/zombie") equipment(MELEE) else null
                    val potentials = if (mob == "minecraft:slime") listOf(Potential(3, mob, size = 1), Potential(1, mob, size = 2)) else listOf(Potential(1, mob, gear))
                    (if (crowd) counts(12f, 4f, 2f, 0.5f) else counts(6f, 3f, 2f, 0.5f)) to potentials
                }
                "small_melee/baby_zombie" -> counts(6f, 2f, 2f, 0.5f) to listOf(Potential(1, "minecraft:zombie", equipment(MELEE), baby = true))
                "ranged/poison_skeleton", "ranged/skeleton", "ranged/stray", "slow_ranged/poison_skeleton", "slow_ranged/skeleton", "slow_ranged/stray" -> {
                    val (speed, which) = kind.split('/')
                    val mob = when (which) {
                        "poison_skeleton" -> "minecraft:bogged"
                        "skeleton" -> "minecraft:skeleton"
                        else -> "minecraft:stray"
                    }
                    (if (speed == "slow_ranged") counts(6f, 4f, 2f, 2f, between = 160) else counts(6f, 3f, 2f, 0.5f)) to listOf(Potential(1, mob, equipment(RANGED)))
                }
                else -> return null
            }
            val eject = if (ominous) listOf("loot_tables/spawners/ominous/trial_chamber/key.json" to 3, "loot_tables/spawners/ominous/trial_chamber/consumables.json" to 7) else config.eject
            return config.copy(potentials = potentials, eject = eject)
        }

        /** A config its block entity writes out; what it leaves out keeps BDS's default. */
        fun of(data: NbtMap): TrialConfig {
            val plain = TrialConfig()
            fun float(name: String, default: Float) = data[name] as? Float ?: default
            fun long(name: String, default: Long) = (data[name] as? Number)?.toLong() ?: default
            val weight = { entry: NbtMap -> (entry["weight"] as? Number)?.toInt() ?: 1 }
            val potentials = if ("spawn_potentials" in data) {
                data.getList("spawn_potentials", NbtType.COMPOUND, emptyList()).mapNotNull { entry ->
                    val spawn = entry.getCompound("data", null) ?: return@mapNotNull null
                    val type = spawn.getCompound("entity", null)?.getString("id", null) ?: return@mapNotNull null
                    Potential(weight(entry), type, spawn.getCompound("equipment", null)?.getString("loot_table", null))
                }
            } else {
                plain.potentials
            }
            val eject = if ("loot_tables_to_eject" in data) {
                data.getList("loot_tables_to_eject", NbtType.COMPOUND, emptyList()).mapNotNull { entry -> entry.getString("data", null)?.let { lootPath(it) to weight(entry) } }
            } else {
                plain.eject
            }
            return TrialConfig(
                float("total_mobs", plain.totalMobs), float("simultaneous_mobs", plain.simultaneousMobs),
                float("total_mobs_added_per_player", plain.totalPerPlayer), float("simultaneous_mobs_added_per_player", plain.simultaneousPerPlayer),
                long("target_cooldown_length", plain.cooldown), long("spawn_range", plain.spawnRange.toLong()).toInt(), long("ticks_between_spawn", plain.ticksBetweenSpawn),
                potentials, eject, data.getString("items_to_drop_when_ominous", null)?.let(::lootPath) ?: plain.ominousDrops,
            )
        }

        /** A config as a block entity keeps it: by name, written out, or not there, for BDS's default. */
        fun saved(saved: Any?): TrialConfig = when (saved) {
            is String -> named(saved) ?: TrialConfig()
            is NbtMap -> of(saved)
            else -> TrialConfig()
        }
    }
}

/**
 * A trial spawner, as BDS's TrialSpawner keeps it: how far off it finds
 * players, the players of its trial and the mobs it's spawned, by who they
 * are, when its cooldown ends and its next mob comes, how many it's
 * spawned, the mob it spawns, the table its reward's drawn from, and its
 * normal and ominous configs. What else its block entity had is kept.
 */
internal class TrialSpawner(
    var playerRange: Int = PLAYER_RANGE,
    val registered: MutableList<Long> = mutableListOf(),
    val current: MutableList<Long> = mutableListOf(),
    var cooldownEndAt: Long = 0,
    var nextSpawnAt: Long = 0,
    var totalSpawned: Int = 0,
    var spawnData: Potential? = null,
    var selectedLoot: String? = null,
    val normal: TrialConfig = TrialConfig(),
    val ominousConfig: TrialConfig = TrialConfig(),
    var saved: NbtMap = NbtMap.EMPTY,
) {
    /** Whether its block's ominous, as it was last looked at. */
    var ominous = false

    /** Just loaded: its mobs aren't looked for at once, as they may not be back yet. */
    var fresh = false

    val config get() = if (ominous) ominousConfig else normal

    /** The players past the first. */
    val additional get() = maxOf(0, registered.size - 1).toFloat()

    /** Its block entity, as BDS saves it, over what it was loaded with. */
    fun data(): NbtMap {
        fun ids(list: List<Long>) = list.map { NbtMap.builder().putLong("uuid", it).build() }
        val data = if (saved.isEmpty()) NbtMap.builder().putString("id", "TrialSpawner") else saved.toBuilder()
        data.remove("spawn_data")
        data.putInt("required_player_range", playerRange)
            .putList("registered_players", NbtType.COMPOUND, ids(registered))
            .putList("current_mobs", NbtType.COMPOUND, ids(current))
            .putInt("total_mobs_spawned", totalSpawned)
            .putLong("next_mob_spawns_at", nextSpawnAt)
            .putLong("cooldown_end_at", cooldownEndAt)
        spawnData?.let { data.putCompound("spawn_data", it.data()) }
        data.putString("selected_loot_table", selectedLoot.orEmpty())
        return data.build()
    }

    /** What clients are sent of it, as BDS sends it: only its mob's kind and weight. */
    fun clientData(): NbtMap = NbtMap.builder().apply {
        spawnData?.let { putCompound("spawn_data", NbtMap.builder().putString("TypeId", it.type).putInt("Weight", it.weight).build()) }
    }.build()

    /** Its mob, drawn from its config's by weight if it hasn't one. Whether it has one now. */
    fun drawSpawnData(random: Random): Boolean {
        if (spawnData == null) {
            val potentials = config.potentials
            val total = potentials.sumOf { it.weight }
            var roll = if (total > 0) random.nextInt(total) else 0
            spawnData = potentials.firstOrNull {
                roll -= it.weight
                roll < 0
            }
        }
        return spawnData != null
    }

    /** Forgets its trial: its players, its times, and how many it spawned. */
    fun reset() {
        registered.clear()
        cooldownEndAt = 0
        nextSpawnAt = 0
        totalSpawned = 0
    }

    companion object {
        /** The trial spawner its block entity, [data], describes. */
        fun of(data: NbtMap): TrialSpawner {
            fun ids(name: String) = data.getList(name, NbtType.COMPOUND, emptyList()).mapNotNull { (it["uuid"] as? Number)?.toLong() }.toMutableList()
            return TrialSpawner(
                (data["required_player_range"] as? Number)?.toInt() ?: PLAYER_RANGE,
                ids("registered_players"),
                ids("current_mobs"),
                (data["cooldown_end_at"] as? Number)?.toLong() ?: 0,
                (data["next_mob_spawns_at"] as? Number)?.toLong() ?: 0,
                (data["total_mobs_spawned"] as? Number)?.toInt() ?: 0,
                data.getCompound("spawn_data", null)?.let(Potential::of),
                data.getString("selected_loot_table", "").ifEmpty { null },
                TrialConfig.saved(data["normal_config"]),
                TrialConfig.saved(data["ominous_config"]),
                data,
            ).also { it.fresh = true }
        }
    }
}

/** A player a trial spawner may find: who they are, for good and to clients, where their eyes and feet are, their Bad Omen's amplifier, if they have it, and whether they have Trial Omen. */
data class TrialPlayer(val uniqueId: Long, val runtimeId: Long, val eyes: Vec3, val feet: Vec3, val badOmen: Int? = null, val trialOmen: Boolean = false)

/** An item an ominous trial spawner hangs over its trial, the entity [id], which falls when its ticks run out, or is shot down. */
class OminousItem(val id: Long, val position: Vec3, val stack: ItemStack, var left: Int)

/**
 * What trial spawners did in a tick: the blocks to show again, the block
 * entities to show clients, the sounds and events where they were, with
 * their data, the particles they showed, and the players whose Bad Omen
 * became Trial Omen, by entity ID, for how many ticks.
 */
class TrialsDid {
    val changed = LinkedHashSet<BlockPos>()
    val shown = LinkedHashSet<BlockPos>()
    val sounds = mutableListOf<Triple<Vec3, String, Int>>()
    val events = mutableListOf<Triple<Vec3, Int, Int>>()
    val particles = mutableListOf<Pair<Vec3, String>>()
    val omens = mutableListOf<Pair<Long, Int>>()
}

private val BlockState.trialState get() = properties[TRIAL_STATE] as? Int ?: 0

private val BlockState.trialOminous get() = properties[OMINOUS] == bit(true)

/** The phase of a trial spawner's search for players, by where it is, as BDS mixes it, so spawners don't all look at once. */
private fun phase(pos: BlockPos): Long {
    val v = (pos.y xor (pos.x * 3_129_871) xor (pos.z * 116_129_781)).toLong()
    return v * (v * 42_317_861 + 11)
}

/** A normal draw, as BDS's nextGaussian. */
private fun polarGaussian(random: Random): Float {
    while (true) {
        val a = random.nextFloat() * 2 - 1
        val b = random.nextFloat() * 2 - 1
        val s = a * a + b * b
        if (s < 1f && s != 0f) return a * sqrt(-2 * ln(s) / s)
    }
}

private fun distanceSquared(a: Vec3, b: Vec3): Float {
    val x = a.x - b.x
    val y = a.y - b.y
    val z = a.z - b.z
    return x * x + y * y + z * z
}

private fun blockOf(at: Vec3) = BlockPos(floor(at.x).toInt(), floor(at.y).toInt(), floor(at.z).toInt())

/** The trial spawner at [pos], as its block entity has it, or a new one. Null if there's none there. */
internal fun FlatWorld.trialSpawnerAt(pos: BlockPos): TrialSpawner? {
    stateAt(pos)?.takeIf { it.name == TRIAL_SPAWNER } ?: return null
    return trialSpawners.getOrPut(pos) { blockEntityAt(pos)?.let(TrialSpawner::of) ?: TrialSpawner() }
}

/** A spawn egg of [type] used on the trial spawner at [pos], as BDS's sets its mob: it spawns that from now on. False if there's no trial spawner there. */
fun FlatWorld.setTrialSpawnerMob(pos: BlockPos, type: String): Boolean {
    val spawner = trialSpawnerAt(pos) ?: return false
    spawner.spawnData = Potential(1, type)
    setBlockEntity(pos, spawner.data())
    unsaved += pos.chunk
    return true
}

/** What the trial spawner at [pos] shows clients, if there's one there. */
fun FlatWorld.trialSpawnerShown(pos: BlockPos): NbtMap? = trialSpawners[pos]?.clientData()

/** The trial spawner's state set to [next], and its ominous too, if [ominous] says. */
private fun FlatWorld.setTrialState(pos: BlockPos, next: Int, did: TrialsDid, ominous: Boolean? = null) {
    val state = stateAt(pos)?.takeIf { it.name == TRIAL_SPAWNER } ?: return
    var properties = state.properties + (TRIAL_STATE to next)
    if (ominous != null) properties = properties + (OMINOUS to bit(ominous))
    blocks.find(state.name, properties)?.let { set(pos, it) }
    did.changed += pos
}

/** Whether a line from [from] to the trial spawner's middle meets the spawner before anything else. */
private fun FlatWorld.sees(pos: BlockPos, from: Vec3): Boolean {
    val middle = floatArrayOf(pos.x + 0.5f, pos.y + 0.5f, pos.z + 0.5f)
    val start = floatArrayOf(from.x, from.y, from.z)
    val hit = clipBlocks(mobTerrain, start, middle) ?: return false
    val way = FloatArray(3) { middle[it] - start[it] }
    val length = sqrt(way.sumOf { (it * it).toDouble() }).toFloat()
    if (length <= 0f) return true
    return blockOf(Vec3(hit[0] + way[0] / length * 0.001f, hit[1] + way[1] / length * 0.001f, hit[2] + way[2] / length * 0.001f)) == pos
}

/**
 * Runs each trial spawner a tick, as BDS's TrialSpawner does, finding
 * [players]: waiting, it starts a trial once it sees a survival or
 * adventure player within its range; active, it spawns its mobs, a few at
 * a time, more for each player past the first, until all have spawned and
 * died; then it draws a table and puts a reward out for each of its
 * players, and cools down. A player with Bad Omen trades it for Trial
 * Omen, which turns the spawner ominous, with its own mobs and rewards,
 * hanging items over the trial. Peaceful, or doMobSpawning off, stops a
 * trial where it is. What they did goes into [did].
 */
internal fun FlatWorld.tickTrialSpawners(players: List<TrialPlayer>, items: ItemStacks, enchantments: Enchantments, random: Random, did: TrialsDid) {
    if (trialSpawners.isEmpty()) return
    for (pos in trialSpawners.keys.toList()) {
        val state = stateAt(pos)?.takeIf { it.name == TRIAL_SPAWNER }
        val spawner = trialSpawners[pos] ?: continue
        if (state == null) {
            trialSpawners.remove(pos)
            continue
        }
        spawner.ominous = state.trialOminous
        val before = spawner.spawnData?.type
        val changed = runTrial(pos, spawner, state.trialState, players, items, enchantments, random, did)
        val drawn = spawner.spawnData?.type != before
        if (changed || drawn) {
            setBlockEntity(pos, spawner.data())
            unsaved += pos.chunk
        }
        if (drawn) did.shown += pos
    }
}

/** One tick of a trial spawner's trial. Whether what it keeps changed. */
private fun FlatWorld.runTrial(pos: BlockPos, spawner: TrialSpawner, state: Int, players: List<TrialPlayer>, items: ItemStacks, enchantments: Enchantments, random: Random, did: TrialsDid): Boolean {
    if (!spawner.drawSpawnData(random)) return false
    var changed = forgetMobs(pos, spawner)
    val now = gameTime
    val runs = difficulty != Difficulty.PEACEFUL && rules.doMobSpawning
    when (state) {
        WAITING -> {
            if (!runs) {
                spawner.reset()
                return true
            }
            changed = findPlayers(pos, spawner, state, players, random, did) || changed
            if (spawner.registered.isNotEmpty()) {
                spawner.totalSpawned = 0
                setTrialState(pos, ACTIVE, did)
                changed = true
            }
        }
        ACTIVE -> {
            if (!runs) {
                spawner.reset()
                setTrialState(pos, WAITING, did)
                return true
            }
            changed = findPlayers(pos, spawner, state, players, random, did) || changed
            if (spawner.ominous) hangOminousItem(pos, spawner, players, items, enchantments, random, did)
            val config = spawner.config
            val total = (config.totalPerPlayer * spawner.additional + config.totalMobs).toInt()
            val alive = (spawner.additional * config.simultaneousPerPlayer + config.simultaneousMobs).toInt()
            if (spawner.totalSpawned < total) {
                if (spawner.current.size < alive && now >= spawner.nextSpawnAt) {
                    spawnTrialMob(pos, spawner, items, enchantments, random, did)?.let { mob ->
                        spawner.current += mob
                        spawner.totalSpawned++
                        spawner.nextSpawnAt = now + config.ticksBetweenSpawn
                        changed = true
                    }
                }
            } else if (spawner.current.isEmpty()) {
                did.sounds += Triple(pos.corner, "trial_spawner.open_shutter", -1)
                spawner.cooldownEndAt = now + config.cooldown
                setTrialState(pos, WAITING_FOR_REWARD, did)
                changed = true
            }
        }
        WAITING_FOR_REWARD -> {
            val started = spawner.cooldownEndAt - spawner.config.cooldown
            if (now < started + REWARD_DELAY) return changed
            val eject = spawner.config.eject
            val total = eject.sumOf { it.second }
            var roll = if (total > 0) random.nextInt(total) else 0
            spawner.selectedLoot = eject.firstOrNull {
                roll -= it.second
                roll < 0
            }?.first
            setTrialState(pos, EJECTING, did)
            changed = true
        }
        EJECTING -> {
            val started = spawner.cooldownEndAt - spawner.config.cooldown
            if (Math.floorMod(now - started, EJECT_EVERY) != 0L) return changed
            if (spawner.registered.isEmpty()) {
                did.sounds += Triple(pos.corner, "trial_spawner.close_shutter", -1)
                setTrialState(pos, COOLDOWN, did)
            } else {
                ejectReward(pos, spawner, items, enchantments, random, did)
                did.events += Triple(pos.corner, EJECTED, if (spawner.ominous) 1 else 0)
                spawner.registered.removeAt(spawner.registered.lastIndex)
            }
            changed = true
        }
        COOLDOWN -> {
            changed = findPlayers(pos, spawner, state, players, random, did) || changed
            if (spawner.registered.isNotEmpty()) {
                spawner.totalSpawned = 0
                setTrialState(pos, ACTIVE, did)
                return true
            }
            if (now < spawner.cooldownEndAt) return changed
            spawner.reset()
            spawner.current.clear()
            spawner.spawnData = null
            spawner.fresh = false
            spawner.ominous = false
            setTrialState(pos, WAITING, did, ominous = false)
            changed = true
        }
        INACTIVE -> {
            setTrialState(pos, WAITING, did)
            changed = true
        }
        else -> {
            spawner.reset()
            setTrialState(pos, WAITING, did)
            changed = true
        }
    }
    return changed
}

/** The mobs it spawned that are gone, dead, or more than 47 blocks off are let go of; none just after it's loaded. Whether any were. */
private fun FlatWorld.forgetMobs(pos: BlockPos, spawner: TrialSpawner): Boolean {
    if (spawner.fresh) {
        spawner.fresh = false
        return false
    }
    if (spawner.current.isEmpty()) return false
    val corner = pos.corner
    return spawner.current.removeAll { id ->
        val mob = mobWith(id)
        mob == null || mob.dead || sqrt(distanceSquared(corner, mob.position)) > MOB_REACH
    }
}

/**
 * Once a second, by the spawner's phase, the players in its range: the
 * first must be in its sight. A player's Bad Omen becomes Trial Omen, and
 * Trial Omen turns the spawner ominous. Whether what it keeps changed.
 */
private fun FlatWorld.findPlayers(pos: BlockPos, spawner: TrialSpawner, state: Int, players: List<TrialPlayer>, random: Random, did: TrialsDid): Boolean {
    val now = gameTime
    if (difficulty == Difficulty.PEACEFUL || Math.floorMod(now + phase(pos), 20L) != 0L) return false
    if (state == COOLDOWN && spawner.ominous) return false
    val corner = pos.corner
    val range = spawner.playerRange.toFloat()
    val found = mutableListOf<TrialPlayer>()
    var omened = false
    for (player in players.sortedBy { it.runtimeId }) {
        if (distanceSquared(corner, player.eyes) > range * range) continue
        if (spawner.registered.isEmpty() && !sees(pos, player.eyes)) continue
        if (player.badOmen != null) {
            did.omens += player.runtimeId to maxOf(0, TRIAL_OMEN_TICKS * player.badOmen + TRIAL_OMEN_TICKS)
            omened = true
        } else if (player.trialOmen) {
            omened = true
        }
        found += player
    }
    val transformed = !spawner.ominous && omened
    var changed = false
    if (transformed) {
        for (player in found) did.particles += player.eyes to "minecraft:trial_omen_single"
        turnOminous(pos, spawner, state, random, did)
        changed = true
    }
    if (state > ACTIVE && !transformed) return changed
    val before = spawner.registered.size
    for (player in found) if (player.uniqueId !in spawner.registered) spawner.registered += player.uniqueId
    if (spawner.registered.size != before) {
        did.events += Triple(corner, DETECTED + if (spawner.ominous) 4 else 0, spawner.registered.size)
        spawner.nextSpawnAt = maxOf(spawner.nextSpawnAt, now + FOUND_WAIT)
        changed = true
    }
    return changed
}

/** The spawner turns ominous: its mobs vanish in a puff, dropping what they picked up, and its count starts again, after the ominous config's wait. */
private fun FlatWorld.turnOminous(pos: BlockPos, spawner: TrialSpawner, state: Int, random: Random, did: TrialsDid) {
    spawner.ominous = true
    setTrialState(pos, state, did, ominous = true)
    did.events += Triple(pos.corner, TURNED_OMINOUS, 0)
    for (id in spawner.current.toList()) {
        val mob = mobWith(id) ?: continue
        did.events += Triple(mob.position, SPAWNED, 0)
        did.sounds += Triple(mob.position, "trial_spawner.spawn_mob", -1)
        for (stack in mob.pickedUpGear()) spawnItem(stack, mob.position, Vec3(random.nextFloat() * 0.2f - 0.1f, 0.2f, random.nextFloat() * 0.2f - 0.1f), TRIAL_PICKUP_DELAY)
        removeMob(id)
    }
    spawner.current.clear()
    if (spawner.ominousConfig.potentials.isNotEmpty()) {
        spawner.spawnData = null
        spawner.drawSpawnData(random)
    }
    spawner.totalSpawned = 0
    spawner.nextSpawnAt = gameTime + spawner.ominousConfig.ticksBetweenSpawn
}

/**
 * One mob at a spot drawn within the spawner's range: free, near enough by
 * steps, and in its sight. It's made from its spawn data without the
 * checks of mobs appearing by themselves, wearing its table's gear, and
 * stays. Its entity ID, or null if the spot wouldn't do.
 */
private fun FlatWorld.spawnTrialMob(pos: BlockPos, spawner: TrialSpawner, items: ItemStacks, enchantments: Enchantments, random: Random, did: TrialsDid): Long? {
    val range = spawner.config.spawnRange
    val x = pos.x + (random.nextFloat() - random.nextFloat()) * range + 0.5f
    val y = (pos.y + random.nextInt(3) - 1).toFloat()
    val z = pos.z + (random.nextFloat() - random.nextFloat()) * range + 0.5f
    val position = Vec3(x, y, z)
    val spot = blockOf(position)
    if (stateAt(spot) == null || collisionAt(spot).isNotEmpty()) return null
    val steps = abs(spot.x - pos.x) + abs(spot.y - pos.y) + abs(spot.z - pos.z)
    if (steps > range || sqrt(distanceSquared(pos.centre, position)) > SPOT_SIGHT || !sees(pos, position)) return null
    if (!spawner.drawSpawnData(random)) return null
    val data = spawner.spawnData ?: return null
    val name = data.type.substringBefore('<')
    val event = data.type.substringAfter('<', "").removeSuffix(">").ifEmpty { null }
    val kind = MobKind.of(name) ?: return null
    val mob = spawnMob(kind, position, random.nextFloat() * 360f, baby = data.baby, random = random, spawnEvent = event)
    when (data.size) {
        0 -> "spawn_small"
        1 -> "spawn_medium"
        2 -> "spawn_large"
        else -> null
    }?.let(mob::runEvent)
    data.equipment?.takeIf { loot[it] != null }?.let { table -> mob.equip(loot.roll(table, mob.death(), random).mapNotNull { items.stackOf(it, enchantments, random) }) }
    val ominous = if (spawner.ominous) 1 else 0
    did.sounds += Triple(position, "trial_spawner.spawn_mob", -1)
    did.events += Triple(position, SPAWNED, ominous)
    did.events += Triple(pos.corner, SPAWNED, ominous)
    return mob.id
}

/** A player's reward out of the top: the drawn table's items, thrown up and out, with the sound naming the block. */
private fun FlatWorld.ejectReward(pos: BlockPos, spawner: TrialSpawner, items: ItemStacks, enchantments: Enchantments, random: Random, did: TrialsDid) {
    val table = spawner.selectedLoot?.takeIf { loot[it] != null } ?: return
    val from = Vec3(pos.x + 0.5f, pos.y + 0.875f, pos.z + 0.5f)
    for (drop in loot.roll(table, Death(difficulty = difficulty.ordinal, time = time), random)) {
        val stack = items.stackOf(drop, enchantments, random) ?: continue
        val speed = (random.nextFloat() * 0.05f + 0.1f) * 0.5f
        spawnItem(stack, from, Vec3(polarGaussian(random) * 0.045f + speed, polarGaussian(random) * 0.045f + 0.2f, polarGaussian(random) * 0.045f + speed), TRIAL_PICKUP_DELAY)
    }
    did.sounds += Triple(Vec3(pos.x + 0.5f, pos.y + 1f, pos.z + 0.5f), "trial_spawner.eject_item", stateAt(pos)?.networkId ?: -1)
}

/** How high a player's head is over their feet, which an ominous item hangs over. */
private const val PLAYER_HEAD = 1.52f

/** How high a mob's head is, as a share of its height. */
private const val MOB_HEAD = 0.85f

/**
 * Every eight seconds, with one of its players in range, an ominous
 * spawner hangs an item of its table over one of its mobs, or one of its
 * players when it has none or a coin says so, drawn from the table's roll
 * by count.
 */
private fun FlatWorld.hangOminousItem(pos: BlockPos, spawner: TrialSpawner, players: List<TrialPlayer>, items: ItemStacks, enchantments: Enchantments, random: Random, did: TrialsDid) {
    if (Math.floorMod(gameTime, OMINOUS_DROP_EVERY) != 0L) return
    val middle = pos.centre
    val reach = (spawner.playerRange * spawner.playerRange).toFloat()
    val near = players.filter { it.uniqueId in spawner.registered && distanceSquared(it.feet, middle) < reach }.sortedBy { it.runtimeId }
    if (near.isEmpty()) return
    val overMobs = random.nextFloat() < 0.5f && spawner.current.isNotEmpty()
    val heads = if (overMobs) {
        spawner.current.mapNotNull(::mobWith).filter { !it.dead && distanceSquared(it.position, middle) < reach }
            .map { Vec3(it.position.x, it.position.y + it.kind.height * MOB_HEAD, it.position.z) }
    } else {
        near.map { Vec3(it.feet.x, it.feet.y + PLAYER_HEAD, it.feet.z) }
    }
    if (heads.isEmpty()) return
    val head = heads[if (heads.size == 1) 0 else random.nextInt(heads.size)]
    val spot = ominousSpot(head, random) ?: return
    val drops = loot.roll(spawner.config.ominousDrops, Death(difficulty = difficulty.ordinal), random).mapNotNull { items.stackOf(it, enchantments, random) }
    val total = drops.sumOf { it.count }
    if (total == 0) return
    var roll = random.nextInt(total)
    val stack = drops.firstOrNull {
        roll -= it.count
        roll < 0
    } ?: return
    ominousItems += OminousItem(newEntityId(), spot, stack, ITEM_HANGS + random.nextInt(ITEM_HANGS_MORE + 1))
    did.sounds += Triple(spot, "ominous_item_spawner.spawn_item_begin", -1)
    did.events += Triple(pos.corner, SPAWNED, 1)
}

/** How long an ominous item hangs before it falls: at least this, and up to this much more. */
private const val ITEM_HANGS = 60
private const val ITEM_HANGS_MORE = 60

/** Where an ominous item hangs: 2 to 5 blocks over [head], or under a ceiling met on the way up; not in the head's own block, nor in one with a box. */
private fun FlatWorld.ominousSpot(head: Vec3, random: Random): Vec3? {
    val rise = (random.nextInt(4) + 2).toFloat()
    val top = Vec3(head.x, head.y + rise, head.z)
    val hit = clipBlocks(mobTerrain, floatArrayOf(head.x, head.y, head.z), floatArrayOf(top.x, top.y, top.z))
    val spot = if (hit != null) {
        val ceiling = blockOf(Vec3(hit[0], hit[1] + 0.001f, hit[2]))
        Vec3(ceiling.x + 0.5f, ceiling.y - 0.5f, ceiling.z + 0.5f)
    } else {
        top
    }
    val block = blockOf(spot)
    if (block == blockOf(head)) return null
    if (stateAt(block) == null || collisionAt(block).isNotEmpty()) return null
    return spot
}

/** The ticks left on an ominous item when it plays that it's about to fall. */
private const val ABOUT_TO_DROP = 35

/** How far off its course each unit of uncertainty sends a shot, on each axis. */
private const val SHOT_SPREAD = 0.0075f

/**
 * Each hanging ominous item a tick nearer falling: 35 ticks before, it
 * plays that it's about to; at the end it's shot straight down, if it's
 * something shot, or falls as one item, and is gone.
 */
internal fun FlatWorld.tickOminousItems(random: Random, did: TrialsDid) {
    if (ominousItems.isEmpty()) return
    val done = mutableListOf<OminousItem>()
    for (item in ominousItems) {
        item.left--
        if (item.left == ABOUT_TO_DROP) did.sounds += Triple(item.position, "ominous_item_spawner.about_to_spawn_item", -1)
        if (item.left <= 0) done += item
    }
    ominousItems.removeAll(done.toSet())
    for (item in done) {
        dropOminousItem(item.position, item.stack, random)
        did.sounds += Triple(item.position, "ominous_item_spawner.spawn_item", -1)
    }
}

/** What an ominous item is shot as, how fast, and how far off course, as BDS's dispensing shoots it. Anything else falls. */
private val OMINOUS_SHOTS = mapOf(
    "minecraft:arrow" to Triple(ProjectileKind.ARROW, 1.1f, 16f),
    "minecraft:splash_potion" to Triple(ProjectileKind.SPLASH_POTION, 0.5f, 0f),
    "minecraft:lingering_potion" to Triple(ProjectileKind.LINGERING_POTION, 0.5f, 0f),
    "minecraft:wind_charge" to Triple(ProjectileKind.WIND_CHARGE, 1.5f, 1f),
)

private fun FlatWorld.dropOminousItem(position: Vec3, stack: ItemStack, random: Random) {
    val shot = OMINOUS_SHOTS[stack.item.name]
    if (shot == null) {
        spawnItem(stack.copy(count = 1), position, Vec3(0f, 0f, 0f), 0)
        return
    }
    val (kind, power, uncertainty) = shot
    val way = FloatArray(3) { (if (it == 1) -1f else 0f) + polarGaussian(random) * SHOT_SPREAD * uncertainty }
    val arrow = if (kind == ProjectileKind.ARROW) ArrowShot(ARROW_DAMAGE, returned = false, potion = (stack.aux - 1).takeIf { stack.aux > 0 }) else null
    val item = stack.copy(count = 1).takeIf { kind == ProjectileKind.SPLASH_POTION || kind == ProjectileKind.LINGERING_POTION }
    spawnProjectile(kind, thrower = 0, position, Vec3(way[0] * power, way[1] * power, way[2] * power), arrow, item)
}
