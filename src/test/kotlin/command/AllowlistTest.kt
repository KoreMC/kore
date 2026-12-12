package org.koremc.command

import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The allowlist: who it lets in, how an entry takes a player's XUID, and its file, as the game's dedicated server keeps it. */
class AllowlistTest {
    private val file = createTempDirectory("kore-allowlist").resolve("allowlist.json")

    @Test
    fun `everyone comes in while it's off`() {
        val list = Allowlist()
        assertTrue(list.allows("anyone", null))
        list.switch(true)
        assertFalse(list.allows("anyone", null))
    }

    @Test
    fun `a listed name takes the first XUID it joins with, which counts from then on`() {
        val list = Allowlist(enabled = true)
        assertTrue(list.add("Steve"))
        assertFalse(list.add("steve"), "already on it, whatever the case")
        assertTrue(list.allows("STEVE", "2535"))
        assertTrue(list.allows("Steve renamed", "2535"), "the XUID is what counts now")
        assertFalse(list.allows("Steve", "9999"), "someone else took the name")
        assertTrue(list.remove("steve"))
        assertFalse(list.allows("Steve", "2535"))
    }

    @Test
    fun `an entry that ignores the player limit lets them into a full server`() {
        file.writeText("""[{"ignoresPlayerLimit":true,"name":"Steve","xuid":"1"},{"ignoresPlayerLimit":false,"name":"Alex"}]""")
        val list = Allowlist(file)
        assertTrue(list.ignoresPlayerLimit("anyone", "1"))
        assertFalse(list.ignoresPlayerLimit("Alex", null))
        assertFalse(list.ignoresPlayerLimit("Herobrine", "2"))
    }

    @Test
    fun `the file is the dedicated server's, written for the owner, and reloads`() {
        val list = Allowlist(file, enabled = true)
        assertFalse(file.exists(), "nothing written until asked")
        list.writeIfMissing()
        assertEquals("[]\n", file.readText())
        list.add("Alex")
        assertEquals("[\n    {\n        \"ignoresPlayerLimit\": false,\n        \"name\": \"Alex\"\n    }\n]\n", file.readText())
        list.allows("Alex", "2222")
        assertTrue("\"xuid\": \"2222\"" in file.readText(), "the XUID it took is kept")
        file.writeText("""[{"ignoresPlayerLimit":false,"name":"Steve","xuid":"1"}]""")
        list.reload()
        assertEquals(listOf("Steve"), list.entries().map { it.name })
        assertEquals(listOf(true), Allowlist(file, enabled = true).let { listOf(it.allows("Steve", "1")) })
    }

    @Test
    fun `switching it on or off is kept for the next start`() {
        val kept = mutableListOf<Boolean>()
        val list = Allowlist(saveEnabled = { kept += it })
        list.switch(true)
        list.switch(false)
        assertEquals(listOf(true, false), kept)
    }
}
