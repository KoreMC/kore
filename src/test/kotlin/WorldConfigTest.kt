package org.koremc

import org.koremc.plugin.StartupBeforeEventSignal
import org.koremc.plugin.WorldAlreadyRegisteredError
import org.koremc.plugin.WorldInvalidRegistryError
import org.koremc.plugin.WorldNameError
import org.koremc.plugin.WorldRegistry
import org.koremc.protocol.Difficulty
import org.koremc.protocol.GameMode
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import org.koremc.storage.FlatLayers
import org.koremc.storage.FlatPreset
import org.koremc.storage.LevelDat
import org.koremc.storage.LevelType
import org.koremc.world.BlockPos
import org.koremc.world.Features
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldConfigTest {
    private val directory = createTempDirectory("kore-world")
    private val file = directory.resolve(WORLD_CONFIG)

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a new world's config json starts from the server's defaults, with what a plugin registered over them, and reads back the same`() {
        val defaults = WorldConfig.defaultsOf(ServerConfig(difficulty = Difficulty.HARD, seed = 42))
        val options = WorldOptions(gameMode = GameMode.CREATIVE, maxPlayers = 5, generator = WorldGenerator.VOID, biome = "desert", plugins = listOf("lobby"))

        val config = worldConfigIn(directory, defaults, options)

        assertEquals(
            WorldConfig(GameMode.CREATIVE, Difficulty.HARD, 5, 42, WorldGenerator.VOID, FlatPreset.CLASSIC_FLAT, "desert", plugins = listOf("lobby")),
            config,
        )
        val written = file.readText()
        assertTrue(written.startsWith("{\n\t\"gameMode\": \"Creative\",\n\t\"difficulty\": \"Hard\",\n\t\"maxPlayers\": 5,\n\t\"seed\": \"42\",\n\t\"generator\": \"Void\""), written)
        assertEquals(config, worldConfigIn(directory, WorldConfig()))
        assertTrue(config.runsPlugin("lobby"))
        assertFalse(config.runsPlugin("minigames"))
        assertTrue(WorldConfig().runsPlugin("anything"), "with none named, every plugin runs")
    }

    @Test
    fun `the file has the last word over what a plugin registers, and settings it lacks are added`() {
        file.writeText("""{ "gameMode": "adventure", "features": { "mobs": false }, }""")

        val config = worldConfigIn(directory, WorldConfig(), WorldOptions(gameMode = GameMode.CREATIVE, difficulty = Difficulty.PEACEFUL))

        assertEquals(GameMode.ADVENTURE, config.gameMode, "the file's, in any case")
        assertEquals(Difficulty.PEACEFUL, config.difficulty, "what the file lacks, as the plugin registered it")
        assertEquals(Features(mobs = false), config.features)
        val written = file.readText()
        assertTrue("\"gameMode\": \"adventure\"" in written && "\"difficulty\": \"Peaceful\"" in written && "\"redstone\": true" in written, written)
    }

    @Test
    fun `a world keeps its players in another world's save when it says so, which it writes only then`() {
        val config = worldConfigIn(directory, WorldConfig(), WorldOptions(playersFrom = "Bedrock level"))

        assertEquals("Bedrock level", config.playersFrom)
        assertTrue("\"playersFrom\": \"Bedrock level\"" in file.readText())
        assertEquals(config, worldConfigIn(directory, WorldConfig()))
        assertFalse("playersFrom" in WorldConfig().toJson().toString(), "its own, when it doesn't")
    }

    @Test
    fun `a mistake in the file stops Kore, saying what's wrong, and leaves the file as it was`() {
        for (wrong in listOf(
            """{ "gameMode": "hardcore" }""", """{ "difficulty": 3 }""", """{ "biome": "minecraft:moon" }""", """{ "maxPlayers": 0 }""",
            """{ "flatPreset": "the void" }""", """{ "generator": "Amplified" }""", """{ "plugins": "lobby" }""", """{ "colour": "blue" }""", """{ "playersFrom": " " }""",
        )) {
            file.writeText(wrong)
            assertFailsWith<IllegalStateException>(wrong) { worldConfigIn(directory, WorldConfig()) }
            assertEquals(wrong, file.readText())
        }
    }

    @Test
    fun `a seed is read as a number, as text holding one, or as other text by its hash`() {
        file.writeText("""{ "seed": 7 }""")
        assertEquals(7L, worldConfigIn(directory, WorldConfig()).seed)
        file.writeText("""{ "seed": "-9007199254740993" }""")
        assertEquals(-9007199254740993L, worldConfigIn(directory, WorldConfig()).seed)
        file.writeText("""{ "seed": "glacier" }""")
        assertEquals("glacier".hashCode().toLong(), worldConfigIn(directory, WorldConfig()).seed)
    }

    @Test
    fun `a world made before, with no config json yet, keeps its own game mode, unless forced, and its seed`() {
        LevelDat.create("Old", FlatLayers(emptyList()), BlockPos(0, 0, 0), GameMode.CREATIVE, Difficulty.EASY, 1234, true, "1.26.70", 2259).write(directory.resolve("level.dat"))

        val kept = worldConfigIn(directory, WorldConfig(gameMode = GameMode.SURVIVAL, seed = 99))
        assertEquals(GameMode.CREATIVE, kept.gameMode)
        assertEquals(1234L, kept.seed)

        file.toFile().delete()
        assertEquals(GameMode.SURVIVAL, worldConfigIn(directory, WorldConfig(gameMode = GameMode.SURVIVAL), forceGameMode = true).gameMode)
    }

    @Test
    fun `a world's generator picks its layers, a void world being The Void and one by the default generator classic flat, in its biome`() {
        assumeGameData()
        val blocks = vanillaData.blocks
        assertEquals(FlatPreset.THE_VOID.layers(blocks), WorldConfig(generator = WorldGenerator.VOID, flatPreset = FlatPreset.DESERT).layers(blocks))
        assertEquals(FlatPreset.CLASSIC_FLAT.layers(blocks), WorldConfig(generator = WorldGenerator.DEFAULT, flatPreset = FlatPreset.DESERT).layers(blocks))
        assertEquals(FlatPreset.DESERT.layers(blocks), WorldConfig(flatPreset = FlatPreset.DESERT).layers(blocks))
        assertEquals(192, WorldConfig(biome = "minecraft:cherry_grove").layers(blocks).biome)
        assertEquals(LevelType.FLAT, WorldGenerator.VOID.levelType)
        assertEquals(LevelType.DEFAULT, WorldGenerator.DEFAULT.levelType)
    }

    @Test
    fun `a world's experiments are on in its level dat, marked as ever used, and none leaves it empty`() {
        val made = LevelDat.create("New", FlatLayers(emptyList()), BlockPos(0, 0, 0), GameMode.SURVIVAL, Difficulty.EASY, 1, true, "1.26.70", 2259, listOf("gametest"))
        val experiments = made.data.getCompound("experiments")
        assertTrue(experiments.getBoolean("gametest") && experiments.getBoolean("experiments_ever_used") && experiments.getBoolean("saved_with_toggled_experiments"))
        val plain = LevelDat.create("New", FlatLayers(emptyList()), BlockPos(0, 0, 0), GameMode.SURVIVAL, Difficulty.EASY, 1, true, "1.26.70", 2259)
        assertTrue(plain.data.getCompound("experiments").isEmpty())
    }

    @Test
    fun `a world's options refuse a game mode, player count or biome it can't have`() {
        assertFailsWith<IllegalArgumentException> { WorldOptions(gameMode = GameMode.DEFAULT) }
        assertFailsWith<IllegalArgumentException> { WorldOptions(maxPlayers = 0) }
        assertFailsWith<IllegalArgumentException> { WorldOptions(biome = "moon") }
        WorldOptions(biome = "minecraft:cherry_grove")
    }

    @Test
    fun `plugins register worlds at startup, once each, by names a folder can have, and not after`() {
        val startup = StartupBeforeEventSignal()
        var late: WorldRegistry? = null
        startup.subscribe { event ->
            event.worldRegistry.registerWorld("Bedrock level", WorldOptions(gameMode = GameMode.SURVIVAL, maxPlayers = 10, difficulty = Difficulty.PEACEFUL))
            assertFailsWith<WorldAlreadyRegisteredError> { event.worldRegistry.registerWorld("Bedrock level") }
            assertFailsWith<WorldNameError> { event.worldRegistry.registerWorld("lobby/2") }
            assertFailsWith<WorldNameError> { event.worldRegistry.registerWorld(" ") }
            late = event.worldRegistry
        }
        startup.subscribe { throw IllegalStateException("a broken plugin") }
        startup.subscribe { it.worldRegistry.registerWorld("Lobby") }
        val skipped: (org.koremc.plugin.StartupEvent) -> Unit = { it.worldRegistry.registerWorld("Skipped") }
        startup.subscribe(skipped)
        startup.unsubscribe(skipped)

        val registered = startup.fire().worldRegistry.registered

        assertEquals(listOf("Bedrock level", "Lobby"), registered.keys.toList(), "a broken subscriber doesn't stop the rest")
        assertEquals(10, registered["Bedrock level"]?.maxPlayers)
        assertFailsWith<WorldInvalidRegistryError> { late!!.registerWorld("Later") }
    }
}
