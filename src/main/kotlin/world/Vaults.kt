package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.entity.Death
import org.koremc.registry.BlockState
import org.koremc.registry.Enchantments
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import kotlin.random.Random

internal const val VAULT = "minecraft:vault"
private const val VAULT_STATE = "vault_state"
private const val INACTIVE = "inactive"
private const val ACTIVE = "active"
private const val UNLOCKING = "unlocking"
private const val EJECTING = "ejecting"

/** How often a vault looks for players, changes what it shows, or puts out an item. */
private const val VAULT_STEP = 20L

/** How long after a key goes in its items start coming out. */
private const val UNLOCK_TICKS = 14L

/** How often, at most, a vault plays the sound of refusing what it's given. */
private const val FAIL_SOUND_TICKS = 15L

/** How far each way, at most, an item a vault puts out is pushed sideways. */
private const val EJECT_SPREAD = 0.034455f

/** How long an item a vault puts out waits before it can be picked up. */
private const val EJECT_PICKUP_DELAY = 10

/** The game's events of a vault turning on, turning off, and putting out an item. */
private const val VAULT_ACTIVATE = 9811
private const val VAULT_DEACTIVATE = 9812
private const val VAULT_EJECT = 9813

/** The wildcard data a vault's key may have, or be given with, which any matches. */
private const val ANY_DATA = 0x7FFF

/** A loot table as a vault's or a trial spawner's NBT may name it, `minecraft:chests/…`, as the path tables are kept by. */
internal fun lootPath(name: String): String {
    val table = name.removePrefix("minecraft:")
    return if (table != name && !table.endsWith(".json")) "loot_tables/$table.json" else name
}

/** A player near a vault: who they are, for good, who they are to clients, and where their eyes are. */
data class VaultPlayer(val uniqueId: Long, val runtimeId: Long, val eyes: Vec3)

/**
 * A vault, as BDS's VaultBlockActor keeps it: its config, the loot table it
 * rewards from, perhaps another it shows, the ranges it turns on and off
 * at and the key it takes; and what it's doing, the players it's rewarded,
 * when it next does something, what it still has to put out and how many
 * that was, what it shows, the players it's connected to, and when it last
 * refused something. What else its block entity had is kept as it was.
 */
internal class Vault(
    var lootTable: String,
    var displayTable: String? = null,
    var activationRange: Float = 4f,
    var deactivationRange: Float = 4.5f,
    var keyItem: String,
    var keyCount: Int = 1,
    var keyData: Int = 0,
) {
    val rewarded = mutableListOf<Long>()
    var resumesAt = 0L
    val toEject = ArrayList<ItemStack>()
    var totalEjections = 0L
    var display: ItemStack? = null
    var connected: List<VaultPlayer> = emptyList()
    var lastFail = Long.MIN_VALUE / 2
    var saved: NbtMap = NbtMap.EMPTY

    /** Its block entity, as BDS saves it: what it was loaded with, with its config and what it's doing written over. */
    fun data(): NbtMap {
        val key = NbtMap.builder().putString("Name", keyItem).putByte("Count", keyCount.toByte()).putShort("Damage", keyData.toShort()).putByte("WasPickedUp", 0).build()
        val config = NbtMap.builder()
            .putString("loot_table", lootTable)
            .putFloat("activation_range", activationRange)
            .putFloat("deactivation_range", deactivationRange)
            .putCompound("key_item", key)
            .putString("override_loot_table_to_display", displayTable.orEmpty())
            .build()
        val data = NbtMap.builder()
        display?.let { data.putCompound("display_item", item(it)) }
        data.putLong("state_updating_resumes_at", resumesAt)
        data.putList("items_to_eject", NbtType.COMPOUND, toEject.map(::item))
        data.putList("rewarded_players", NbtType.LONG, rewarded.toList())
        if (totalEjections > 0) data.putLong("total_ejections_needed", totalEjections)
        val out = if (saved.isEmpty()) NbtMap.builder().putInt("BlockEntityVersion", 0).putString("id", "Vault") else saved.toBuilder()
        out.remove("shared_data")
        return out.putCompound("config", config).putCompound("data", data.build()).build()
    }

    /** What clients are sent of it, as BDS sends it: the range its particles reach players in, those players, and what it shows. */
    fun clientData(): NbtMap = NbtMap.builder()
        .putFloat("connected_particle_range", deactivationRange)
        .putList("connected_players", NbtType.LONG, connected.map { it.runtimeId })
        .putCompound("display_item", display?.let(::item) ?: NOTHING_SHOWN)
        .build()

    companion object {
        private val NOTHING_SHOWN = NbtMap.builder().putByte("Count", 0).putShort("Damage", 0).putString("Name", "").putByte("WasPickedUp", 0).build()

        private fun item(stack: ItemStack) = ItemStacks.nbtOf(stack, 0).toBuilder().apply { remove("Slot") }.build()

        /** A vault set down, with BDS's config: an ominous one's table and key if [ominous]. */
        fun plain(ominous: Boolean) = if (ominous) {
            Vault("loot_tables/chests/trial_chambers/reward_ominous.json", keyItem = "minecraft:ominous_trial_key")
        } else {
            Vault("loot_tables/chests/trial_chambers/reward.json", keyItem = "minecraft:trial_key")
        }

        /** The vault its block entity, [data], describes, made with [items]; its config falls back on BDS's, by [ominous]. */
        fun of(data: NbtMap, ominous: Boolean, items: ItemStacks): Vault {
            val vault = plain(ominous)
            data.getCompound("config", null)?.let { config ->
                config.getString("loot_table", "").takeIf { it.isNotEmpty() }?.let { vault.lootTable = lootPath(it) }
                vault.displayTable = config.getString("override_loot_table_to_display", "").takeIf { it.isNotEmpty() }?.let(::lootPath)
                (config["activation_range"] as? Float)?.let { vault.activationRange = it }
                (config["deactivation_range"] as? Float)?.let { vault.deactivationRange = it }
                config.getCompound("key_item", null)?.let { key ->
                    // BDS's item, or a Java template's id and count.
                    (key.getString("Name", "").ifEmpty { key.getString("id", "") }).takeIf { it.isNotEmpty() }?.let { vault.keyItem = it }
                    vault.keyCount = ((key["Count"] ?: key["count"]) as? Number)?.toInt()?.coerceIn(1, 64) ?: 1
                    vault.keyData = (key["Damage"] as? Number)?.toInt() ?: 0
                }
            }
            data.getCompound("data", null)?.let { saved ->
                vault.resumesAt = (saved["state_updating_resumes_at"] as? Number)?.toLong() ?: 0
                vault.totalEjections = (saved["total_ejections_needed"] as? Number)?.toLong() ?: 0
                (saved["rewarded_players"] as? List<*>)?.forEach { (it as? Number)?.let { id -> vault.rewarded += id.toLong() } }
                saved.getList("items_to_eject", NbtType.COMPOUND, emptyList()).mapNotNullTo(vault.toEject) { items.fromNbt(it)?.second }
                vault.display = saved.getCompound("display_item", null)?.takeIf { it.getString("Name", "").isNotEmpty() }?.let { items.fromNbt(it)?.second }
            }
            vault.saved = data
            return vault
        }
    }
}

private val BlockState.vaultState get() = properties[VAULT_STATE] as? String ?: INACTIVE

private val BlockState.ominous get() = properties["ominous"] == bit(true)

/** The vault at [pos], as its block entity describes it, or BDS's own if it hasn't one yet. Null if there's no vault there. */
internal fun FlatWorld.vaultAt(pos: BlockPos, items: ItemStacks): Vault? {
    val state = stateAt(pos)?.takeIf { it.name == VAULT } ?: return null
    return vaults.getOrPut(pos) { blockEntityAt(pos)?.let { Vault.of(it, state.ominous, items) } ?: Vault.plain(false) }
}

/** What vaults did in a tick, or with a key: the vaults to show again, the sounds and events they made. */
class VaultsDid {
    val shown = LinkedHashSet<BlockPos>()
    val changed = LinkedHashSet<BlockPos>()
    val sounds = mutableListOf<BlockSound>()
    val events = mutableListOf<WorldEvent>()
}

/** Rolls what a vault shows or gives: its table's items, by [random], with [items] and [enchantments]. */
private fun FlatWorld.rollVault(table: String, items: ItemStacks, enchantments: Enchantments, random: Random): List<ItemStack> =
    loot.roll(table, Death(difficulty = difficulty.ordinal), random).mapNotNull { items.stackOf(it, enchantments, random) }

/**
 * Runs each vault a tick, as BDS's VaultBlockActor does, with [players]
 * the players it may see: an inactive one turns on as one it hasn't
 * rewarded comes within its activation range, and off once they've all
 * left its deactivation range, looking every second; an active one shows
 * an item of its table, a new one each second; one unlocked opens its
 * shutter after 14 ticks and puts out its items one a second, the next
 * shown, then closes and goes on or off. Its sounds, events and what it
 * shows go into [did].
 */
internal fun FlatWorld.tickVaults(players: List<VaultPlayer>, items: ItemStacks, enchantments: Enchantments, random: Random, did: VaultsDid) {
    if (vaults.isEmpty()) return
    val now = gameTime
    for (pos in vaults.keys.toList()) {
        val state = stateAt(pos)?.takeIf { it.name == VAULT }
        val vault = vaults[pos] ?: continue
        if (state == null) {
            vaults.remove(pos)
            continue
        }
        val was = state.vaultState
        var changed = false
        if (now % VAULT_STEP == 0L && was == ACTIVE) {
            showNext(vault, items, enchantments, random)
            changed = true
            did.shown += pos
        }
        if (now >= vault.resumesAt) {
            changed = true
            when (was) {
                UNLOCKING -> {
                    vault.resumesAt = now + VAULT_STEP
                    setVaultState(pos, state, EJECTING, vault, items, enchantments, random, did)
                }
                EJECTING -> if (vault.toEject.isNotEmpty()) {
                    eject(pos, vault, vault.toEject.removeAt(vault.toEject.lastIndex), random, did)
                } else {
                    vault.totalEjections = 0
                    connect(pos, vault, players, vault.deactivationRange, did)
                    vault.resumesAt = now + VAULT_STEP
                    setVaultState(pos, state, if (vault.connected.isEmpty()) INACTIVE else ACTIVE, vault, items, enchantments, random, did)
                }
                else -> {
                    connect(pos, vault, players, if (was == ACTIVE) vault.deactivationRange else vault.activationRange, did)
                    vault.resumesAt = now + VAULT_STEP
                    val next = if (vault.connected.isEmpty()) INACTIVE else ACTIVE
                    if (next != was) setVaultState(pos, state, next, vault, items, enchantments, random, did)
                }
            }
        }
        if (changed) {
            setBlockEntity(pos, vault.data())
            unsaved += pos.chunk
        }
    }
}

/** The players within [range] of the vault's middle it hasn't rewarded, now connected to it. */
private fun connect(pos: BlockPos, vault: Vault, players: List<VaultPlayer>, range: Float, did: VaultsDid) {
    val middle = pos.centre
    val near = players.filter { it.uniqueId !in vault.rewarded && distanceSquared(it.eyes, middle) <= range * range }.sortedBy { it.uniqueId }
    if (near.map { it.uniqueId } != vault.connected.map { it.uniqueId }) {
        vault.connected = near
        did.shown += pos
    }
}

private fun distanceSquared(a: Vec3, b: Vec3): Float {
    val (x, y, z) = Triple(a.x - b.x, a.y - b.y, a.z - b.z)
    return x * x + y * y + z * z
}

/** An item of the table it shows, by [random], or nothing. */
private fun FlatWorld.showNext(vault: Vault, items: ItemStacks, enchantments: Enchantments, random: Random) {
    val rolled = rollVault(vault.displayTable ?: vault.lootTable, items, enchantments, random)
    vault.display = if (rolled.isEmpty()) null else rolled[random.nextInt(rolled.size)]
}

/** The vault's state set to [next], from [state], with its sound or event. */
private fun FlatWorld.setVaultState(pos: BlockPos, state: BlockState, next: String, vault: Vault, items: ItemStacks, enchantments: Enchantments, random: Random, did: VaultsDid) {
    blocks.find(state.name, state.properties + (VAULT_STATE to next))?.let { set(pos, it) }
    did.changed += pos
    if (state.vaultState == EJECTING) did.sounds += BlockSound(pos, "vault.close_shutter", -1, centred = false)
    when (next) {
        INACTIVE -> {
            vault.display = null
            did.events += WorldEvent(pos, VAULT_DEACTIVATE, 0, centred = false)
        }
        ACTIVE -> {
            if (vault.display == null) showNext(vault, items, enchantments, random)
            did.events += WorldEvent(pos, VAULT_ACTIVATE, 0, centred = false)
        }
        UNLOCKING -> did.sounds += BlockSound(pos, "vault.insert_item", -1, centred = false)
        else -> did.sounds += BlockSound(pos, "vault.open_shutter", -1, centred = false)
    }
    did.shown += pos
}

/** One item out of the vault's top, the next shown, its sound pitched by how far along it is. */
private fun FlatWorld.eject(pos: BlockPos, vault: Vault, item: ItemStack, random: Random, did: VaultsDid) {
    val total = maxOf(vault.totalEjections, 1L).toFloat()
    val left = vault.toEject.size.toFloat()
    val pitch = if (total <= 1f) 1000 else ((1f - left / (total - 1f)) * 1000).toInt()
    random.nextFloat()
    fun spread() = (random.nextFloat() - random.nextFloat()) * EJECT_SPREAD
    spawnItem(item, Vec3(pos.x + 0.5f, pos.y + 1.075f, pos.z + 0.5f), Vec3(spread(), spread() + 0.2f, spread()), EJECT_PICKUP_DELAY)
    did.sounds += BlockSound(pos, "vault.eject_item", pitch, centred = false)
    vault.display = vault.toEject.lastOrNull()
    did.events += WorldEvent(pos, VAULT_EJECT, 0, centred = false)
    vault.resumesAt = gameTime + VAULT_STEP
    did.shown += pos
}

/**
 * [held] used on the vault [state] at [pos] by the player [user], as BDS's
 * VaultBlock takes it: nothing in hand leaves the click be, and an
 * inactive vault takes nothing. An active one takes its key, at least as
 * many as it asks, from a player it hasn't rewarded: its table's rolled
 * for them, they're rewarded, and it unlocks. Anything else, or a player
 * it's rewarded already, gets a refusing sound, at most every 15 ticks.
 * Null when it leaves the click to the item.
 */
fun FlatWorld.useVault(pos: BlockPos, state: BlockState, held: ItemStack?, user: VaultPlayer, players: List<VaultPlayer>, items: ItemStacks, enchantments: Enchantments, random: Random, did: VaultsDid): ItemUsedOn? {
    if (held == null) return null
    if (state.vaultState == INACTIVE) return ItemUsedOn(emptyList())
    val vault = vaultAt(pos, items) ?: return null
    val now = gameTime
    fun refuse(sound: String): ItemUsedOn {
        if (now >= vault.lastFail + FAIL_SOUND_TICKS) {
            did.sounds += BlockSound(pos, sound, -1, centred = false)
            vault.lastFail = now
        }
        return ItemUsedOn(emptyList())
    }
    val dataFits = held.aux == vault.keyData || held.aux == ANY_DATA || vault.keyData == ANY_DATA
    if (held.item.name != vault.keyItem || !dataFits || held.count < vault.keyCount) return refuse("vault.insert_item_fail")
    if (user.uniqueId in vault.rewarded) return refuse("vault.reject_rewarded_player")
    val rolled = rollVault(vault.lootTable, items, enchantments, random)
    if (rolled.isEmpty()) return ItemUsedOn(emptyList())
    vault.totalEjections = rolled.size.toLong()
    vault.toEject.clear()
    vault.toEject += rolled
    vault.display = rolled.last()
    vault.resumesAt = now + UNLOCK_TICKS
    vault.rewarded += user.uniqueId
    setVaultState(pos, state, UNLOCKING, vault, items, enchantments, random, did)
    connect(pos, vault, players, vault.deactivationRange, did)
    setBlockEntity(pos, vault.data())
    unsaved += pos.chunk
    return ItemUsedOn(emptyList(), held = HeldAfter.USED_UP, count = vault.keyCount)
}
