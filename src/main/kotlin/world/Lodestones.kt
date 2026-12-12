package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.protocol.PositionTrackingBroadcast
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.customName
import org.koremc.registry.enchantments
import org.koremc.registry.withCustomName
import org.koremc.registry.withEnchantments
import java.util.TreeMap

/*
 * Lodestones and the compasses bound to them, as Basalt ports BDS's:
 *
 * - A compass used on a lodestone becomes a lodestone compass, keeping its
 *   enchantments and name: one comes off the stack (none in creative), and
 *   the new one takes its place or goes among the player's items. A
 *   lodestone compass used on one is bound to it where it is.
 * - Binding gives the lodestone a tracking handle from the world's position
 *   tracking records the first time, writes it as the item's
 *   `trackingHandle`, and plays the link sound at the lodestone's middle.
 * - The records hand out handles from `PositionTrackDB-LastId` and keep one
 *   for each under `PosTrackDB-0x%08x`: its version, handle, place,
 *   dimension and status. Clients hear of each change, and ask for a handle
 *   they don't know. A lodestone taken away destroys its record.
 */

internal const val LODESTONE = "minecraft:lodestone"
internal const val LODESTONE_COMPASS = "minecraft:lodestone_compass"
private const val ENTITY_ID = "Lodestone"
internal const val TRACKING_HANDLE = "trackingHandle"
private const val LINK_SOUND = "lodestone_compass.link_compass_to_lodestone"

/** The key BDS keeps the last tracking handle it handed out under, and what each handle's record's key starts with. */
internal val LAST_TRACKING_ID_KEY = "PositionTrackDB-LastId".toByteArray()
internal val TRACKING_RECORD_PREFIX = "PosTrackDB-".toByteArray()

/** A record's status: tracked, or its lodestone gone. */
private const val TRACKED = 0
private const val DESTROYED = 2

/** Where a tracking handle's lodestone is, in which dimension, and whether it's still there. */
internal data class TrackingRecord(val pos: BlockPos, val dimension: Int, val status: Int) {
    val destroyed get() = status == DESTROYED
}

/**
 * BDS's PositionTrackingDB: the last handle handed out, which wraps from
 * the largest unsigned one to 1, and each handle's record. [unsaved] are
 * the handles whose records changed since the world last saved, and
 * [changed] those clients haven't heard of yet.
 */
internal class PositionTracking {
    var lastId = 0
    val records = TreeMap<Int, TrackingRecord>()
    var lastIdUnsaved = false
    val unsaved = LinkedHashSet<Int>()
    val changed = LinkedHashSet<Int>()

    /** The next handle, as BDS hands them out. */
    fun allocate(): Int {
        lastId = if (lastId == -1) 1 else lastId + 1
        lastIdUnsaved = true
        return lastId
    }

    /** A new record for a lodestone at [pos] in the overworld, under a new handle. */
    fun track(pos: BlockPos): Int {
        val id = allocate()
        records[id] = TrackingRecord(pos, 0, TRACKED)
        unsaved += id
        changed += id
        return id
    }

    /** BDS's destroy: the record's lodestone is gone, its key goes, and clients hear. */
    fun destroy(id: Int) {
        val record = records[id] ?: return
        records[id] = record.copy(status = DESTROYED)
        unsaved += id
        changed += id
    }

    /** What clients are told of [id]: where it is, that it's gone, or that there's no such handle. */
    fun broadcast(id: Int): PositionTrackingBroadcast {
        val record = records[id] ?: return PositionTrackingBroadcast(PositionTrackingBroadcast.NOT_FOUND, id, NbtMap.EMPTY)
        return PositionTrackingBroadcast(if (record.destroyed) PositionTrackingBroadcast.DESTROY else PositionTrackingBroadcast.UPDATE, id, recordNbt(id, record))
    }

    /** The broadcasts clients are owed, which they're then no longer owed. */
    fun takeChanges(): List<PositionTrackingBroadcast> = changed.map(::broadcast).also { changed.clear() }

    /** The last handle as BDS saves it. */
    fun lastIdNbt(): NbtMap = NbtMap.builder().putByte("version", 1).putString("id", idText(lastId)).build()

    /** Reads the last handle as BDS saved it. */
    fun loadLastId(saved: NbtMap) {
        parseId(saved.getString("id", ""))?.let { lastId = it }
    }

    /** Reads a record as BDS saved it. */
    fun load(saved: NbtMap) {
        val id = parseId(saved.getString("id", "")) ?: return
        val pos = saved.getList("pos", NbtType.INT, emptyList()).takeIf { it.size == 3 } ?: return
        records[id] = TrackingRecord(BlockPos(pos[0], pos[1], pos[2]), saved.getInt("dim", 0), saved.getByte("status", 0).toInt())
    }

    companion object {
        /** A handle as BDS writes it into keys and records: `0x` and eight hex digits. */
        fun idText(id: Int) = "0x%08x".format(id)

        fun parseId(text: String): Int? = text.removePrefix("0x").takeIf { it != text }?.toLongOrNull(16)?.toInt()

        fun recordKey(id: Int): ByteArray = TRACKING_RECORD_PREFIX + idText(id).toByteArray()

        /** A record as BDS saves it, and sends it to clients. */
        fun recordNbt(id: Int, record: TrackingRecord): NbtMap = NbtMap.builder()
            .putByte("version", 1)
            .putString("id", idText(id))
            .putList("pos", NbtType.INT, listOf(record.pos.x, record.pos.y, record.pos.z))
            .putInt("dim", record.dimension)
            .putByte("status", record.status.toByte())
            .build()
    }
}

/** The lodestone's block entity, with its tracking handle once a compass is bound to it. */
internal fun lodestoneData(handle: Int): NbtMap = NbtMap.builder().putString("id", ENTITY_ID).apply { if (handle != 0) putInt(TRACKING_HANDLE, handle) }.build()

/** The tracking handle of the lodestone at [pos], or none. */
internal fun FlatWorld.lodestoneHandle(pos: BlockPos): Int = blockEntityAt(pos)?.getInt(TRACKING_HANDLE, 0) ?: 0

/**
 * A compass or lodestone compass, [held], used on the lodestone at [pos],
 * as BDS's CompassItem: a compass gives a lodestone compass bound to it,
 * keeping its enchantments and name, for one off the stack, none in
 * creative; a lodestone compass is bound to it in place. Null for anything
 * else.
 */
internal fun FlatWorld.useCompassOn(pos: BlockPos, held: ItemStack?, creative: Boolean, items: ItemStacks): ItemUsedOn? {
    val name = held?.item?.name ?: return null
    if (name != COMPASS && name != LODESTONE_COMPASS || stateAt(pos)?.name != LODESTONE) return null
    val sound = BlockSound(pos, LINK_SOUND, -1)
    if (name == LODESTONE_COMPASS) return ItemUsedOn(emptyList(), sound, HeldAfter.CHANGED, given = bindCompass(pos, held), count = held.count)
    val made = items[LODESTONE_COMPASS] ?: return null
    var compass = ItemStack(made).withEnchantments(held.enchantments)
    held.customName?.let { compass = compass.withCustomName(it) }
    compass = bindCompass(pos, compass)
    return if (creative) ItemUsedOn(emptyList(), sound, given = compass) else ItemUsedOn(emptyList(), sound, HeldAfter.SWAPPED, given = compass)
}

/** [compass] bound to the lodestone at [pos], which gets its handle first, if it hasn't one. */
private fun FlatWorld.bindCompass(pos: BlockPos, compass: ItemStack): ItemStack {
    var handle = lodestoneHandle(pos)
    if (handle == 0) {
        handle = tracking.track(pos)
        setBlockEntity(pos, lodestoneData(handle))
        unsaved += pos.chunk
    }
    if (compass.nbt.getInt(TRACKING_HANDLE, 0) == handle) return compass
    return compass.copy(nbt = compass.nbt.toBuilder().putInt(TRACKING_HANDLE, handle).build())
}
