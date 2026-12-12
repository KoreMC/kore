package org.koremc.storage

import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The world's database holding its files still for a backup, as `save hold` asks. */
class WorldDatabaseTest {
    private val directory = createTempDirectory("kore-db")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    /** Each file in the database's folder, with its size. */
    private fun files() = directory.toFile().listFiles().orEmpty().associate { it.name to it.length() }

    @Test
    fun `held files wait for writes, which reads still see, and resuming writes them`() {
        WorldDatabase.open(directory).use { db ->
            db.write {
                set("kept".toByteArray(), byteArrayOf(1))
                set("key_a".toByteArray(), byteArrayOf(2))
            }
            assertFalse(db.resume(), "nothing to resume")
            assertTrue(db.hold())
            assertFalse(db.hold(), "held already")
            assertTrue(db.held)
            val before = files()

            db.write {
                set("key_b".toByteArray(), byteArrayOf(3))
                delete("kept".toByteArray())
                set("key_a".toByteArray(), byteArrayOf(4))
            }
            assertEquals(before, files(), "the files don't change while they're held")
            assertContentEquals(byteArrayOf(3), db["key_b".toByteArray()])
            assertNull(db["kept".toByteArray()])
            assertEquals(listOf("key_a" to 4.toByte(), "key_b" to 3.toByte()), db.startingWith("key_".toByteArray()).map { (key, value) -> String(key) to value.single() })

            assertTrue(db.resume())
            assertFalse(db.held)
        }
        WorldDatabase.open(directory).use { db ->
            assertContentEquals(byteArrayOf(4), db["key_a".toByteArray()])
            assertContentEquals(byteArrayOf(3), db["key_b".toByteArray()])
            assertNull(db["kept".toByteArray()])
        }
    }

    @Test
    fun `closing while held writes what waited`() {
        WorldDatabase.open(directory).use { db ->
            db.hold()
            db.write { set("later".toByteArray(), byteArrayOf(5)) }
        }
        WorldDatabase.open(directory).use { db -> assertContentEquals(byteArrayOf(5), db["later".toByteArray()]) }
    }
}
