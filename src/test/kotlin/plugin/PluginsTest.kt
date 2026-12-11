package org.koremc.plugin

import org.koremc.WorldConfig
import org.koremc.WorldGenerator
import org.koremc.protocol.Difficulty
import org.koremc.protocol.GameMode
import org.koremc.world.Features
import org.koremc.worldConfigIn
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginsTest {
    private val directory = createTempDirectory("kore-plugins")
    private val pluginsFolder = directory.resolve("plugins")
    private var loaded: Plugins? = null

    @AfterTest
    fun cleanUp() {
        loaded?.close()
        directory.toFile().deleteRecursively()
    }

    /** A plugin [id] in its own folder, starting from [main], with [files] beside it by their paths. */
    private fun plugin(id: String, main: String = "src/index.ts", manifest: String? = null, files: Map<String, String>) {
        val folder = pluginsFolder.resolve(id).createDirectories()
        folder.resolve("plugin.json").writeText(
            manifest ?: """{ "id": "$id", "name": "${id.replaceFirstChar(Char::uppercase)}", "version": [1, 2, 3], "main": "$main", "authors": ["Kore"] }""",
        )
        for ((path, text) in files) folder.resolve(path).also { it.parent.createDirectories() }.writeText(text)
    }

    /** Loads the plugins, fires the startup event, and gives back what was registered. */
    private fun startUp(): Map<String, org.koremc.WorldOptions> {
        val plugins = Plugins.load(pluginsFolder).also { loaded = it }
        val system = KoreSystem()
        plugins.subscribeTo(system)
        return system.beforeEvents.startup.fire().worldRegistry.registered
    }

    @Test
    fun `a TypeScript plugin registers a world at startup as Script API registers dimensions, and the world's config json starts from it`() {
        plugin(
            "example-plugin",
            files = mapOf(
                "src/index.ts" to """
                    import { Difficulty, Experiment, GameMode, Generator, system, type WorldOptions } from '@kore-bds/core';
                    import { lobby } from './worlds';
                    import settings from '../settings.json';

                    interface Named { name: string }
                    const level: Named = { name: settings.level };
                    enum Count { Ten = 10 }

                    system.beforeEvents.startup.subscribe((data) => {
                        data.worldRegistry.registerWorld(level.name, {
                            gameMode: GameMode.Survival,
                            maxPlayers: Count.Ten as number,
                            difficulty: Difficulty.Peaceful,
                            generator: Generator.Flat,
                            experiments: [Experiment.GameTest],
                        } satisfies WorldOptions);
                        data.worldRegistry.registerWorld('Lobby', lobby);
                    });
                    console.log('ready', { worlds: 2 });
                """.trimIndent(),
                "src/worlds.ts" to """
                    import { Generator, GameMode } from '@kore-bds/core';
                    export const lobby = { gameMode: GameMode.Adventure, generator: Generator.Void, biome: 'cherry_grove', seed: '12345678901234567890', plugins: ['example-plugin'], features: { mobs: false } };
                """.trimIndent(),
                "settings.json" to """{ "level": "Bedrock level" }""",
            ),
        )

        val registered = startUp()

        assertEquals(listOf("Bedrock level", "Lobby"), registered.keys.toList())
        val level = registered.getValue("Bedrock level")
        assertEquals(GameMode.SURVIVAL, level.gameMode)
        assertEquals(10, level.maxPlayers)
        assertEquals(Difficulty.PEACEFUL, level.difficulty)
        assertEquals(WorldGenerator.FLAT, level.generator)
        assertEquals(listOf("gametest"), level.experiments)
        val lobby = registered.getValue("Lobby")
        assertEquals(Features(mobs = false), lobby.features)
        assertEquals("12345678901234567890".hashCode().toLong(), lobby.seed, "text that isn't a whole number in range is hashed, as the game does")

        val world = directory.resolve("worlds/Lobby")
        val config = worldConfigIn(world, WorldConfig(), lobby)
        assertEquals(GameMode.ADVENTURE, config.gameMode)
        assertEquals(WorldGenerator.VOID, config.generator)
        assertTrue("\"biome\": \"cherry_grove\"" in world.resolve("config.json").readText())
        assertTrue(config.runsPlugin("example-plugin"))
    }

    @Test
    fun `registering wrongly throws Script API style errors the plugin can catch by class, and a failing subscriber doesn't stop the rest`() {
        plugin(
            "errors",
            files = mapOf(
                "src/index.ts" to """
                    import { system, WorldAlreadyRegisteredError, WorldNameError, WorldOptionsError, WorldInvalidRegistryError } from '@kore-bds/core';
                    let saved;
                    system.beforeEvents.startup.subscribe(() => { throw new Error('broken on purpose'); });
                    system.beforeEvents.startup.subscribe(({ worldRegistry }) => {
                        saved = worldRegistry;
                        worldRegistry.registerWorld('One');
                        const caught = (attempt: () => void) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name + (e instanceof Error ? '' : '?'); } };
                        worldRegistry.registerWorld('dup-' + caught(() => worldRegistry.registerWorld('One')));
                        worldRegistry.registerWorld('name-' + caught(() => worldRegistry.registerWorld('a/b')));
                        worldRegistry.registerWorld('biome-' + caught(() => worldRegistry.registerWorld('Two', { biome: 'moon' } as any)));
                        worldRegistry.registerWorld('key-' + caught(() => worldRegistry.registerWorld('Three', { colour: 'blue' } as any)));
                        worldRegistry.registerWorld('type-' + caught(() => worldRegistry.registerWorld(5 as any)));
                    });
                    export const later = () => saved;
                """.trimIndent(),
            ),
        )

        val registered = startUp()

        assertEquals(
            listOf("One", "dup-WorldAlreadyRegisteredError", "name-WorldNameError", "biome-WorldOptionsError", "key-WorldOptionsError", "type-TypeError"),
            registered.keys.toList(),
        )
    }

    @Test
    fun `plugins are sandboxed from the server, its files and its Java, and import only the core module and their own files`() {
        plugin(
            "sandboxed",
            main = "index.js",
            files = mapOf(
                "index.js" to """
                    const { system } = require('@kore-bds/core');
                    const tried = (attempt) => { try { attempt(); return 'yes'; } catch (e) { return 'no'; } };
                    const results = [
                        'java-' + (typeof Java === 'undefined' ? 'no' : 'yes'),
                        'polyglot-' + (typeof Polyglot === 'undefined' ? 'no' : 'yes'),
                        'fs-' + tried(() => require('fs')),
                        'outside-' + tried(() => require('../other/secret.js')),
                        'missing-' + tried(() => require('./nothing')),
                        'load-' + (typeof load === 'undefined' ? 'no' : 'yes'),
                    ];
                    system.beforeEvents.startup.subscribe(({ worldRegistry }) => results.forEach((name) => worldRegistry.registerWorld(name)));
                """.trimIndent(),
            ),
        )
        pluginsFolder.resolve("other").createDirectories().resolve("secret.js").writeText("module.exports = 1;")

        val registered = startUp()

        assertEquals(listOf("java-no", "polyglot-no", "fs-no", "outside-no", "missing-no", "load-no"), registered.keys.toList())
    }

    @Test
    fun `a plugin that can't be read or fails as it starts is left out, and the rest load`() {
        plugin("broken", files = mapOf("src/index.ts" to "throw new Error('no thanks');"))
        plugin("syntax", files = mapOf("src/index.ts" to "const = ;"))
        plugin("no-main", manifest = """{ "id": "no-main" }""", files = emptyMap())
        plugin("bad-id", manifest = """{ "id": "Bad Id", "main": "a.js" }""", files = mapOf("a.js" to ""))
        plugin("twin-a", manifest = """{ "id": "twin", "main": "a.js" }""", files = mapOf("a.js" to ""))
        plugin("twin-b", manifest = """{ "id": "twin", "main": "a.js" }""", files = mapOf("a.js" to ""))
        pluginsFolder.resolve("not-a-plugin").createDirectories()
        plugin("works", files = mapOf("src/index.ts" to "import { system } from '@kore-bds/core'; system.beforeEvents.startup.subscribe((e) => e.worldRegistry.registerWorld('Works'));"))

        val registered = startUp()

        assertEquals(listOf("works"), loaded!!.all.map { it.manifest.id })
        assertEquals(listOf("Works"), registered.keys.toList())
        assertEquals("1.2.3", loaded!!.all.single().manifest.version)
    }

    @Test
    fun `with no plugins no engine starts, and the folder is made`() {
        val plugins = Plugins.load(pluginsFolder)
        assertTrue(plugins.all.isEmpty())
        assertFalse(plugins.engineStarted)
        assertTrue(pluginsFolder.exists())
    }

    @Test
    fun `plugins the world played doesn't name stop`() {
        plugin("kept", files = mapOf("src/index.ts" to "export {};"))
        plugin("dropped", files = mapOf("src/index.ts" to "export {};"))
        startUp()
        loaded!!.keepOnly(WorldConfig(plugins = listOf("kept"))::runsPlugin, "Bedrock level")
        assertEquals(listOf("kept"), loaded!!.all.map { it.manifest.id })
        assertNull(loaded!!.all.find { it.manifest.id == "dropped" })
    }

    @Suppress("unused")
    private fun unused(path: Path) = path
}
