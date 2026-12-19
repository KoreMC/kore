package org.koremc

import org.koremc.storage.FlatPreset
import org.koremc.world.CommandLimits
import org.koremc.world.Features
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KoreSettingsTest {
    private val directory = createTempDirectory("kore-settings")
    private val file = directory.resolve("kore.json")
    private val older = directory.resolve("kore.jsonc")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `with no kore json, a new file has Kore's own settings at their defaults, plainly, a tab in, and reads back the same`() {
        assertEquals(ServerConfig(), ServerConfig().withKoreSettings(file))

        assertEquals(
            "{\n" +
                "\t\"shutdownMessage\": \"Server closed\",\n" +
                "\t\"network\": {\n" +
                "\t\t\"advertisedAddresses\": [],\n" +
                "\t\t\"stunServers\": [\n" +
                "\t\t\t\"stun.l.google.com:19302\",\n" +
                "\t\t\t\"stun.cloudflare.com:3478\"\n" +
                "\t\t],\n" +
                "\t\t\"upnp\": false,\n" +
                "\t\t\"operatorDomain\": \"localhost\"\n" +
                "\t},\n" +
                "\t\"chunkSending\": {\n" +
                "\t\t\"perPlayer\": 400,\n" +
                "\t\t\"total\": 1200\n" +
                "\t},\n" +
                "\t\"movementChecks\": {\n" +
                "\t\t\"reach\": true,\n" +
                "\t\t\"flying\": true,\n" +
                "\t\t\"vehicles\": true,\n" +
                "\t\t\"kickAfter\": 5\n" +
                "\t},\n" +
                "\t\"commandLimits\": {\n" +
                "\t\t\"fill\": 32768,\n" +
                "\t\t\"clone\": 655360\n" +
                "\t},\n" +
                "\t\"koreCommands\": {\n" +
                "\t\t\"about\": true,\n" +
                "\t\t\"reload\": true\n" +
                "\t},\n" +
                "\t\"logs\": {\n" +
                "\t\t\"debug\": false,\n" +
                "\t\t\"chat\": true,\n" +
                "\t\t\"commands\": true\n" +
                "\t}\n" +
                "}\n",
            file.readText(),
        )
        assertEquals(ServerConfig(), ServerConfig().withKoreSettings(file))
    }

    @Test
    fun `a command limit is a number, true for the game's own, or false for none, which stays false in the file`() {
        file.writeText("""{ "commandLimits": { "fill": 400000 } }""")
        assertEquals(CommandLimits(fill = 400000, clone = 655360), ServerConfig().withKoreSettings(file).commandLimits)

        file.writeText("""{ "commandLimits": { "fill": false, "clone": true } }""")
        assertEquals(CommandLimits(fill = null, clone = 655360), ServerConfig().withKoreSettings(file).commandLimits)
        assertTrue("\"fill\": false" in file.readText())

        for (refused in listOf("0", "-5", "\"lots\"", "1.5")) {
            file.writeText("""{ "commandLimits": { "fill": $refused } }""")
            assertFailsWith<IllegalStateException>(refused) { ServerConfig().withKoreSettings(file) }
        }
    }

    @Test
    fun `with no command limit, the file says so with false`() {
        assertEquals(CommandLimits(fill = null, clone = 655360), ServerConfig(commandLimits = CommandLimits(fill = null)).withKoreSettings(file).commandLimits)
        assertTrue("\"fill\": false" in file.readText(), file.readText())
    }

    @Test
    fun `Kore's own commands can be switched off one by one, and an older file gets them, on`() {
        val file = directory.resolve("kore.json")
        file.writeText("{ \"koreCommands\": { \"reload\": false } }")
        assertEquals(KoreCommands(about = true, reload = false), ServerConfig().withKoreSettings(file).koreCommands)
        file.writeText("{ \"shutdownMessage\": \"Bye\" }")
        assertEquals(KoreCommands(), ServerConfig().withKoreSettings(file).koreCommands)
        assertTrue("\"koreCommands\"" in file.readText())
    }

    @Test
    fun `the logs can show detail in the console, and leave out chat and commands`() {
        file.writeText("""{ "logs": { "debug": true, "chat": false } }""")
        assertEquals(LogSettings(debug = true, chat = false, commands = true), ServerConfig().withKoreSettings(file).logs)
        assertTrue("\"commands\": true" in file.readText())
    }

    @Test
    fun `Kore's own settings are read from the file, with comments of any kind and a comma after the last`() {
        file.writeText(
            """
            {
                // Where players find us
                "network": { "advertisedAddresses": ["203.0.113.7", "play.example.com"], /* Ours */ "operatorDomain": "example.com" },
                "shutdownMessage": "Back soon!", // Restarting nightly
            }
            """.trimIndent(),
        )

        val config = ServerConfig().withKoreSettings(file)

        assertEquals(listOf("203.0.113.7", "play.example.com"), config.advertisedAddresses)
        assertEquals("example.com", config.operatorDomain)
        assertEquals("Back soon!", config.shutdownMessage)
    }

    @Test
    fun `a file without some settings has them added at their defaults, keeping what it had`() {
        file.writeText("""{ "someoneElses": 1, "network": { "operatorDomain": "example.com" } }""")

        val config = ServerConfig().withKoreSettings(file)

        assertEquals("example.com", config.operatorDomain)
        val written = file.readText()
        assertTrue("\"shutdownMessage\": \"Server closed\"" in written && "\"advertisedAddresses\": []" in written, written)
        assertTrue(written.indexOf("shutdownMessage") < written.indexOf("network") && written.indexOf("network") < written.indexOf("logs"), "Kore's in its own order")
        assertTrue(written.indexOf("logs") < written.indexOf("\"someoneElses\": 1"), "then the rest")
    }

    @Test
    fun `an older kore jsonc moves to kore json, its network settings grouped, its world settings handed on to the worlds, and is kept as old`() {
        older.writeText(
            """
            {
                // Comments and all
                "advertisedAddresses": ["play.example.com"],
                "operatorDomain": "example.com",
                "flatWorldPreset": "The Void",
                "features": { "redstone": false },
                "logs": { "chat": false },
            }
            """.trimIndent(),
        )

        val config = ServerConfig().withKoreSettings(file, older)

        assertEquals(listOf("play.example.com"), config.advertisedAddresses)
        assertEquals("example.com", config.operatorDomain)
        assertEquals(FlatPreset.THE_VOID, config.flatWorldPreset, "for new worlds' config.json")
        assertEquals(Features(redstone = false), config.features, "for new worlds' config.json")
        assertFalse(config.logs.chat)
        val written = file.readText()
        assertTrue("\"operatorDomain\": \"example.com\"" in written && "flatWorldPreset" !in written && "features" !in written && "//" !in written, written)
        assertFalse(older.exists())
        assertTrue(directory.resolve("kore.jsonc.old").exists())
        assertEquals(ServerConfig(advertisedAddresses = listOf("play.example.com"), operatorDomain = "example.com", logs = LogSettings(chat = false)), ServerConfig().withKoreSettings(file, older))
    }

    @Test
    fun `an older kore json, with its settings at the top, is written again with them grouped`() {
        file.writeText("""{ "operatorDomain": "example.com", "flatWorldPreset": "Desert" }""")
        val config = ServerConfig().withKoreSettings(file)
        assertEquals("example.com", config.operatorDomain)
        assertEquals(FlatPreset.DESERT, config.flatWorldPreset)
        assertTrue("\"network\"" in file.readText() && "flatWorldPreset" !in file.readText(), file.readText())

        file.writeText("""{ "flatWorldPreset": "the void" }""")
        val refused = assertFailsWith<IllegalStateException> { ServerConfig().withKoreSettings(file) }
        assertTrue("\"the void\"" in refused.message!! && "\"The Void\"" in refused.message!!, refused.message)
    }

    @Test
    fun `a file Kore can't read stops it, saying why`() {
        file.writeText("""{ "network": { "operatorDomain": ["not", "text"] } }""")
        assertFailsWith<IllegalStateException> { ServerConfig().withKoreSettings(file) }

        file.writeText("not JSON")
        assertFailsWith<IllegalStateException> { ServerConfig().withKoreSettings(file) }
    }
}
