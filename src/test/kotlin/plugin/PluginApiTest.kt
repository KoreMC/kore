package org.koremc.plugin

import org.koremc.command.CommandResult
import org.koremc.protocol.GameMode
import org.koremc.protocol.Text
import org.koremc.world.BlockPos
import org.koremc.world.Vec3
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A player as a plugin test has them: what's shown them, and what's done to them, kept. */
private class FakePlayer(override val entityId: Long, override val name: String) : PluginPlayer {
    override val xuid = "x$entityId"
    override var feet = Vec3(1.5f, -60f, 2.5f)
    override var yaw = 90f
    override var pitch = 10f
    override var gameMode = GameMode.SURVIVAL
    override val isOperator = entityId == 1L
    override val isInGame = true
    val shown = mutableListOf<Text>()
    val ran = mutableListOf<String>()

    override fun message(text: Text) {
        shown += text
    }

    override fun changeGameMode(mode: GameMode) {
        gameMode = mode
    }

    override fun teleport(feet: Vec3, yaw: Float, pitch: Float) {
        this.feet = feet
        this.yaw = yaw
        this.pitch = pitch
    }

    override fun runCommand(line: String): CommandResult {
        ran += line
        return CommandResult(emptyList(), successes = 1)
    }
}

/** A server as a plugin test has it: a few players, and a little world of blocks. */
private class FakeServer(override val players: MutableList<PluginPlayer>) : PluginServer {
    val blocks = HashMap<BlockPos, String>()
    val told = mutableListOf<Text>()
    val ran = mutableListOf<String>()

    override fun tellEveryone(text: Text) {
        told += text
    }

    override fun runCommand(line: String): CommandResult {
        ran += line
        return CommandResult(emptyList(), successes = 2)
    }

    override fun blockAt(pos: BlockPos) = if (pos.y in -64..319) blocks[pos] ?: "minecraft:air" else null

    override fun setBlock(pos: BlockPos, name: String) {
        require(name != "minecraft:moon_rock") { "There's no block called $name" }
        blocks[pos] = name
    }
}

/** Script API's world, players, blocks, events and timers, as plugins use them, against a fake server. */
class PluginApiTest {
    private val directory = createTempDirectory("kore-plugin-api")
    private var loaded: Plugins? = null
    private val steve = FakePlayer(1, "Steve")
    private val alex = FakePlayer(2, "Alex")
    private val server = FakeServer(mutableListOf(steve, alex))

    @AfterTest
    fun cleanUp() {
        loaded?.close()
        directory.toFile().deleteRecursively()
    }

    /** Loads plugins, each [id] to the code of its index.ts, attached to the fake server. */
    private fun load(vararg plugins: Pair<String, String>): Plugins {
        for ((id, code) in plugins) {
            val folder = directory.resolve(id).createDirectories()
            folder.resolve("plugin.json").writeText("""{ "id": "$id", "main": "index.ts" }""")
            folder.resolve("index.ts").writeText(code)
        }
        return Plugins.load(directory).also {
            loaded = it
            it.attach(server)
        }
    }

    /** What plugins logged to the world, as what they told everyone. */
    private fun told() = server.told.map { it.message }

    @Test
    fun `events give Script API's players and blocks, whose methods reach the server, and a before event's cancel stops what it's about`() {
        val plugins = load(
            "watcher" to """
                import { world, GameMode } from '@kore-bds/core';
                world.afterEvents.playerJoin.subscribe(({ playerId, playerName }) => world.sendMessage(`joined ${'$'}{playerName} ${'$'}{playerId}`));
                world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
                    const { x, y, z } = player.location;
                    player.sendMessage(`welcome ${'$'}{player.name} at ${'$'}{x} ${'$'}{y} ${'$'}{z} in ${'$'}{player.getGameMode()}, op ${'$'}{player.isOp()}, first ${'$'}{initialSpawn}`);
                    player.setGameMode(GameMode.Creative);
                    player.teleport({ x: 0, y: -60, z: 0 }, { rotation: { x: 5, y: 45 } });
                });
                world.beforeEvents.chatSend.subscribe((event) => {
                    if (event.message.includes('rude')) event.cancel = true;
                });
                world.afterEvents.chatSend.subscribe(({ sender, message }) => world.sendMessage({ rawtext: [{ text: sender.name + ': ' }, { translate: 'chat.said', with: [message] }] }));
                world.beforeEvents.playerBreakBlock.subscribe((event) => {
                    if (event.block.typeId === 'minecraft:bedrock') event.cancel = true;
                });
                world.afterEvents.playerBreakBlock.subscribe(({ player, block, brokenBlockPermutation }) =>
                    world.sendMessage(`${'$'}{player.name} broke ${'$'}{brokenBlockPermutation.type.id} at ${'$'}{block.x} ${'$'}{block.y} ${'$'}{block.z}, now ${'$'}{block.typeId}`));
                world.afterEvents.playerLeave.subscribe(({ playerName }) => world.sendMessage(`bye ${'$'}{playerName}`));
            """.trimIndent(),
        )

        plugins.playerJoined(steve)
        plugins.playerSpawned(steve, initial = true)
        assertEquals(listOf("joined Steve 1"), told())
        assertEquals("welcome Steve at 1.5 -60 2.5 in Survival, op true, first true", steve.shown.single().message)
        assertEquals(GameMode.CREATIVE, steve.gameMode)
        assertEquals(Triple(Vec3(0f, -60f, 0f), 45f, 5f), Triple(steve.feet, steve.yaw, steve.pitch))

        assertFalse(plugins.chatting(alex, "you're rude"))
        assertTrue(plugins.chatting(alex, "hello"))
        plugins.chatted(alex, "hello")
        val said = server.told.last()
        assertEquals(Text.OBJECT, said.type)
        assertEquals("""{"rawtext":[{"text":"Alex: "},{"translate":"chat.said","with":["hello"]}]}""", said.message)

        server.blocks[BlockPos(0, -64, 0)] = "minecraft:bedrock"
        assertFalse(plugins.breaking(steve, BlockPos(0, -64, 0), "minecraft:bedrock"))
        server.blocks[BlockPos(3, -61, 4)] = "minecraft:stone"
        assertTrue(plugins.breaking(steve, BlockPos(3, -61, 4), "minecraft:stone"))
        server.blocks.remove(BlockPos(3, -61, 4))
        plugins.broke(steve, BlockPos(3, -61, 4), "minecraft:stone")
        assertEquals("Steve broke minecraft:stone at 3 -61 4, now minecraft:air", told().last())

        plugins.playerLeft(2, "Alex")
        assertEquals("bye Alex", told().last())
    }

    @Test
    fun `each plugin sees a before event cancelled by one before it, and can let it go again`() {
        val plugins = load(
            "a-strict" to "import { world } from '@kore-bds/core'; world.beforeEvents.chatSend.subscribe((e) => { e.cancel = true; });",
            "b-lenient" to """
                import { world } from '@kore-bds/core';
                world.beforeEvents.chatSend.subscribe((e) => {
                    world.sendMessage('cancelled ' + e.cancel);
                    if (e.sender.isOp()) e.cancel = false;
                });
            """.trimIndent(),
        )

        assertFalse(plugins.chatting(alex, "hi"))
        assertTrue(plugins.chatting(steve, "hi"), "the second plugin let an operator through")
        assertEquals(listOf("cancelled true", "cancelled true"), told())
    }

    @Test
    fun `timers run by the server's ticks, once, after a wait, and over and over until cleared`() {
        val plugins = load(
            "timers" to """
                import { system, world } from '@kore-bds/core';
                system.run(() => world.sendMessage('run at ' + system.currentTick));
                system.runTimeout(() => world.sendMessage('timeout at ' + system.currentTick), 3);
                const every = system.runInterval(() => {
                    world.sendMessage('interval at ' + system.currentTick);
                    if (system.currentTick >= 4) system.clearRun(every);
                }, 2);
                system.runInterval(() => { throw new Error('broken'); });
            """.trimIndent(),
        )

        repeat(6) { plugins.tick() }

        assertEquals(listOf("run at 1", "interval at 2", "timeout at 3", "interval at 4"), told())
    }

    @Test
    fun `blocks, players and commands reach the server, and what fails throws Script API's errors`() {
        val plugins = load(
            "reach" to """
                import { world, BlockPermutation, InvalidEntityError, LocationOutOfWorldBoundariesError } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerJoin.subscribe(() => {
                    const overworld = world.getDimension('overworld');
                    const block = overworld.getBlock({ x: 5.7, y: -61, z: -2.2 });
                    block.setType('stone');
                    world.sendMessage(`${'$'}{block.typeId} ${'$'}{block.permutation.matches('stone')} ${'$'}{block.isAir} at ${'$'}{JSON.stringify(block.location)}`);
                    block.setPermutation(BlockPermutation.resolve('minecraft:dirt'));
                    world.sendMessage('outside ' + (overworld.getBlock({ x: 0, y: 400, z: 0 }) === undefined));
                    world.sendMessage('moon ' + caught(() => block.setType('moon_rock')));
                    world.sendMessage('commands ' + overworld.runCommand('/time set day').successCount + ' ' + world.getAllPlayers()[1].runCommand('me waves').successCount);
                    world.sendMessage('players ' + world.getPlayers().map((p) => p.name).join(' ') + ' same ' + (world.getAllPlayers()[0] === world.getAllPlayers()[0]));
                });
                world.beforeEvents.playerLeave.subscribe(({ player }) => {
                    world.sendMessage('leaving ' + player.isValid);
                    system.run(() => world.sendMessage('after ' + player.isValid + ' ' + caught(() => player.location) + ' ' + player.name));
                });
                import { system } from '@kore-bds/core';
            """.trimIndent(),
        )

        plugins.playerJoined(steve)
        assertEquals("minecraft:dirt", server.blocks[BlockPos(5, -61, -3)])
        assertEquals(
            listOf(
                "minecraft:stone true false at {\"x\":5,\"y\":-61,\"z\":-3}",
                "outside true",
                "moon Error",
                "commands 2 1",
                "players Steve Alex same true",
            ),
            told(),
        )
        assertEquals(listOf("time set day"), server.ran)
        assertEquals(listOf("me waves"), alex.ran)

        plugins.playerLeaving(alex)
        server.players.remove(alex)
        plugins.playerLeft(2, "Alex")
        plugins.tick()
        assertEquals(listOf("leaving true", "after false InvalidEntityError Alex"), told().takeLast(2))
    }

    @Test
    fun `the world can't be reached as the server starts, before it's open`() {
        val folder = directory.resolve("early").createDirectories()
        folder.resolve("plugin.json").writeText("""{ "id": "early", "main": "index.ts" }""")
        folder.resolve("index.ts").writeText(
            """
            import { system, world } from '@kore-bds/core';
            system.beforeEvents.startup.subscribe(() => {
                try { world.getAllPlayers(); } catch (e) { system.run(() => world.sendMessage('early: ' + e.message)); }
            });
            """.trimIndent(),
        )
        val plugins = Plugins.load(directory).also { loaded = it }
        val system = KoreSystem()
        plugins.subscribeTo(system)
        system.beforeEvents.startup.fire()
        plugins.attach(server)
        plugins.tick()
        assertTrue(told().single().startsWith("early: The world isn't open yet"))
    }
}
