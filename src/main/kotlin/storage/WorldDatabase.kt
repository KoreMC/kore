package org.koremc.storage

import org.koremc.world.Dimension
import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.DB
import org.iq80.leveldb.Options
import org.iq80.leveldb.impl.Iq80DBFactory
import org.koremc.world.ChunkPos
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path

/**
 * A world's LevelDB database, the `db` folder the game keeps a world's
 * chunks, entities, maps and players in. It writes as the game does, its
 * blocks compressed with raw deflate, and reads whatever the game wrote.
 */
class WorldDatabase private constructor(private val db: DB) : AutoCloseable {
    /**
     * The writes made while the files are held, which wait here, the
     * newest for each key, null for one deleted, until they're let through,
     * and which reads see meanwhile.
     */
    private var waiting: LinkedHashMap<Key, ByteArray?>? = null

    /** Whether the files are held, as for a backup to copy them. */
    val held: Boolean
        @Synchronized get() = waiting != null

    @Synchronized
    operator fun get(key: ByteArray): ByteArray? {
        val waiting = waiting
        if (waiting != null && Key(key) in waiting) return waiting[Key(key)]
        return db.get(key)
    }

    /** Makes every change [changes] makes, all together, or none if it fails. */
    @Synchronized
    fun write(changes: Changes.() -> Unit) {
        val waiting = waiting
        if (waiting != null) {
            Changes { key, value -> waiting[Key(key)] = value }.changes()
            return
        }
        db.createWriteBatch().use { batch ->
            Changes { key, value -> if (value != null) batch.put(key, value) else batch.delete(key) }.changes()
            db.write(batch)
        }
    }

    /** Every key starting with [prefix], with its value, in order. */
    @Synchronized
    fun startingWith(prefix: ByteArray): List<Pair<ByteArray, ByteArray>> {
        val found = sortedMapOf<Key, ByteArray>()
        db.iterator().use { entries ->
            entries.seek(prefix)
            while (entries.hasNext()) {
                val (key, value) = entries.next().let { it.key to it.value }
                if (!key.startsWith(prefix)) break
                found[Key(key)] = value
            }
        }
        waiting?.forEach { (key, value) ->
            if (!key.bytes.startsWith(prefix)) return@forEach
            if (value != null) found[key] = value else found.remove(key)
        }
        return found.map { (key, value) -> key.bytes to value }
    }

    /**
     * Holds the files as they are, for a backup to copy them, as the game's
     * dedicated server's `save hold` does: compaction waits, and so do
     * writes, in memory, till [resume]. Returns false if they're held already.
     */
    @Synchronized
    fun hold(): Boolean {
        if (waiting != null) return false
        db.suspendCompactions()
        waiting = LinkedHashMap()
        return true
    }

    /** Lets the writes made while the files were held reach them, and compaction go on. Returns false if they weren't held. */
    @Synchronized
    fun resume(): Boolean {
        val waited = waiting ?: return false
        waiting = null
        if (waited.isNotEmpty()) {
            db.createWriteBatch().use { batch ->
                for ((key, value) in waited) if (value != null) batch.put(key.bytes, value) else batch.delete(key.bytes)
                db.write(batch)
            }
        }
        db.resumeCompactions()
        return true
    }

    @Synchronized
    override fun close() {
        resume()
        db.close()
    }

    /** The changes one [write] makes, each a key with its new value, or null to delete it. */
    class Changes(private val change: (ByteArray, ByteArray?) -> Unit) {
        operator fun set(key: ByteArray, value: ByteArray) {
            change(key, value)
        }

        fun delete(key: ByteArray) {
            change(key, null)
        }
    }

    /** A key, compared by its bytes, unsigned, as LevelDB orders them. */
    private class Key(val bytes: ByteArray) : Comparable<Key> {
        override fun equals(other: Any?) = other is Key && bytes.contentEquals(other.bytes)
        override fun hashCode() = bytes.contentHashCode()
        override fun compareTo(other: Key): Int = java.util.Arrays.compareUnsigned(bytes, other.bytes)
    }

    companion object {
        /** Opens the database in [directory], making it if it isn't there. */
        fun open(directory: Path): WorldDatabase {
            val options = Options().createIfMissing(true).compressionType(CompressionType.ZLIB_RAW)
            return WorldDatabase(Iq80DBFactory.factory.open(directory.toFile(), options))
        }
    }
}

private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

// The tags a chunk's records are keyed by, after its position, as the game names them.

/** The chunk's format version, a byte. */
internal const val VERSION: Byte = 0x2C

/** The version before [VERSION] took its place, which the game still reads. */
internal const val OLD_VERSION: Byte = 0x76

/** A height map, then the chunk's biomes, a storage for each sub-chunk. */
internal const val DATA_3D: Byte = 0x2B

/** One sub-chunk's blocks, keyed by its height in sub-chunks too. */
internal const val SUB_CHUNK: Byte = 0x2F

/** The chunk's block entities, as NBT one after another. */
internal const val BLOCK_ENTITIES: Byte = 0x31

/** The chunk's entities as the game kept them before each had a record of its own. */
internal const val OLD_ENTITIES: Byte = 0x32

/** The ticks the chunk's blocks are due, as NBT: the tick the chunk was saved on, and each block with the tick it's due on. */
internal const val PENDING_TICKS: Byte = 0x33

/** How far the chunk got being made, as a little-endian int: 2 for done. */
internal const val FINALISED: Byte = 0x36

/** Checksums of the chunk's records, from older versions, which a change makes wrong. */
internal const val CHECKSUMS: Byte = 0x3B

/**
 * The chunk's position as its keys start: its x then its z, each a
 * little-endian int, and in a dimension other than the overworld, its
 * number after, as BDS writes them.
 */
internal fun chunkIndex(pos: ChunkPos, dimension: Dimension = Dimension.OVERWORLD): ByteArray =
    if (dimension == Dimension.OVERWORLD) ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(pos.x).putInt(pos.z).array()
    else ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(pos.x).putInt(pos.z).putInt(dimension.id).array()

/** The key of the record tagged [tag] of the overworld chunk at [pos], for a sub-chunk with its height [subChunk]. */
internal fun chunkKey(pos: ChunkPos, tag: Byte, subChunk: Int? = null): ByteArray = chunkKey(Dimension.OVERWORLD, pos, tag, subChunk)

/** The key of the record tagged [tag] of the chunk at [pos] in [dimension], for a sub-chunk with its height [subChunk]. */
internal fun chunkKey(dimension: Dimension, pos: ChunkPos, tag: Byte, subChunk: Int? = null): ByteArray =
    chunkIndex(pos, dimension) + tag + listOfNotNull(subChunk?.toByte())

/** The key listing the entities in the chunk at [pos] in [dimension], by unique ID, each a little-endian long. */
internal fun entityListKey(pos: ChunkPos, dimension: Dimension = Dimension.OVERWORLD): ByteArray = "digp".toByteArray() + chunkIndex(pos, dimension)

/** The key of the entity with the unique ID [id]. */
internal fun entityKey(id: Long): ByteArray = "actorprefix".toByteArray() + ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(id).array()

/** The key of the map numbered [id]. */
internal fun mapKey(id: Long): ByteArray = "map_$id".toByteArray()

/** What every map's key starts with. */
internal val MAP_PREFIX = "map_".toByteArray()

/** The key the world's scoreboard is saved under, as BDS saves it. */
internal val SCOREBOARD_KEY = "scoreboard".toByteArray()

/** Where Kore keeps what plugins keep on the world. */
internal val DYNAMIC_PROPERTIES_KEY = "KoreDynamicProperties".toByteArray()

/** The wandering trader's schedule, as the game keeps it. */
internal val TRADER_SCHEDULE_KEY = "schedulerWT".toByteArray()
