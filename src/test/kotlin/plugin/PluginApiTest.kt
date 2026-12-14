package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koremc.command.CommandResult
import org.koremc.protocol.GameMode
import org.koremc.protocol.Text
import org.koremc.world.BlockPos
import org.koremc.world.Dimension
import org.koremc.world.DynamicProperties
import org.koremc.world.WeatherChange
import org.koremc.world.Vec3
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.koremc.plugin.ScreenText
import org.koremc.plugin.TitleTimes
import org.koremc.world.Scoreboard

/** A player as a plugin test has them: what's shown them, and what's done to them, kept. */
private class FakePlayer(override val entityId: Long, override val name: String) : PluginPlayer {
    override val xuid = "x$entityId"
    override val uniqueId = entityId * 100
    override var feet = Vec3(1.5f, -60f, 2.5f)
    override var yaw = 90f
    override var pitch = 10f
    override var dimension = Dimension.OVERWORLD
    override var gameMode = GameMode.SURVIVAL
    override var isOperator = entityId == 1L
    var kicked: String? = "not kicked"
    override val isInGame = true
    override val tags = LinkedHashSet<String>()
    val shown = mutableListOf<Text>()

    override fun addTag(tag: String) = tags.add(tag)

    override var worldName = "Bedrock level"

    /** Where they were sent, by address and port. */
    val transferred = mutableListOf<Pair<String, Int>>()

    override fun transfer(address: String, port: Int) {
        transferred += address to port
    }
    val ran = mutableListOf<String>()

    override fun message(text: Text) {
        shown += text
    }

    override fun changeGameMode(mode: GameMode): Boolean {
        gameMode = mode
        return true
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

    var allowed: Boolean? = null
    override val mayFly get() = allowed ?: (gameMode == GameMode.CREATIVE)
    override var isFlying = false
    override var flySpeed = 0.05f
    override var verticalFlySpeed = 1f

    override fun allowFlight(allowed: Boolean?) {
        this.allowed = allowed
        if (!mayFly) isFlying = false
    }

    override fun changeFlySpeed(horizontal: Float, vertical: Float) {
        flySpeed = horizontal
        verticalFlySpeed = vertical
    }

    override fun kick(reason: String?) {
        kicked = reason
    }

    override fun setOperator(operator: Boolean) = (isOperator != operator).also { isOperator = operator }

    /** What the plugin put on their screen, as it would show. */
    val screen = mutableListOf<String>()
    override val hiddenHud = sortedSetOf<Int>()

    private fun ScreenText.shown() = if (raw) "json $text" else text

    override fun setTitle(title: ScreenText, subtitle: ScreenText?, times: TitleTimes?) {
        screen += "title ${title.shown()} / ${subtitle?.shown()} / $times"
    }

    override fun updateSubtitle(subtitle: ScreenText) { screen += "subtitle ${subtitle.shown()}" }
    override fun setActionBar(text: ScreenText) { screen += "action bar ${text.shown()}" }
    override fun clearTitle(reset: Boolean) { screen += if (reset) "reset" else "clear" }

    override fun setHudVisibility(hide: Boolean, elements: List<Int>) {
        if (hide) hiddenHud += elements else hiddenHud -= elements.toSet()
        screen += "${if (hide) "hide" else "show"} $elements"
    }

    override fun showHudText(type: Int, text: String) { screen += "text $type $text" }
    override fun showToast(title: String, message: String) { screen += "toast $title / $message" }

    /** The forms it was shown, by their JSON, each with what to call with what becomes of it. */
    val forms = mutableListOf<Pair<String, (FormAnswer) -> Unit>>()
    var formsClosed = 0
    override fun showForm(json: String, answered: (FormAnswer) -> Unit) { forms += json to answered }
    override fun closeForms() { formsClosed++ }

    private var shownSidebar: Sidebar? = null
    override val sidebar get() = shownSidebar
    override fun setSidebar(sidebar: Sidebar?) {
        shownSidebar = sidebar
        screen += "sidebar $sidebar"
    }

    override val bossBars = linkedMapOf<String, BossBar>()
    override fun setBossBar(id: String, bar: BossBar?) {
        if (bar == null) bossBars.remove(id) else bossBars[id] = bar
        screen += "boss bar $id $bar"
    }

    private var hearts = 20f
    override val health get() = hearts
    override var baseMaxHealth = 20f
    /** What Health Boost adds, as a test has it. */
    var boost = 0f
    override val maxHealth get() = baseMaxHealth + boost
    private var golden = 0f
    override val absorption get() = golden
    var died = false

    override fun setHealth(health: Float) {
        if (health <= 0f) died = true
        hearts = minOf(health, maxHealth)
    }

    override fun setBaseMaxHealth(max: Float?) {
        baseMaxHealth = max ?: 20f
        hearts = minOf(hearts, maxHealth)
    }

    override fun setAbsorption(amount: Float) {
        golden = amount
    }

    override val dynamicProperties = DynamicProperties()

    /** Their inventory: what plugins put there, as they put it. */
    val items = arrayOfNulls<PluginItem>(36)
    override val inventorySize = 36
    override fun item(slot: Int) = items[slot]
    override fun setItem(slot: Int, item: PluginItem?) {
        items[slot] = item?.let { it.copy(maxAmount = fakeMaxAmount(it.typeId)!!) }
    }

    override fun addItem(given: PluginItem): Int {
        val item = given.copy(maxAmount = fakeMaxAmount(given.typeId)!!)
        var left = item.amount
        for (slot in items.indices) {
            val there = items[slot]
            val fits = when {
                there == null -> item.maxAmount
                there.copy(amount = item.amount) == item -> item.maxAmount - there.amount
                else -> 0
            }.coerceAtMost(left)
            if (fits <= 0) continue
            items[slot] = item.copy(amount = (there?.amount ?: 0) + fits)
            left -= fits
            if (left == 0) break
        }
        return left
    }

    val worn = HashMap<EquipmentSlot, PluginItem>()
    override fun equipment(slot: EquipmentSlot) = worn[slot]
    override fun setEquipment(slot: EquipmentSlot, item: PluginItem?): Boolean {
        if (item != null && slot == EquipmentSlot.FEET && !item.typeId.endsWith("_boots")) return false
        if (item == null) worn.remove(slot) else worn[slot] = item
        return true
    }

    override val armour get() = worn.size * 2 to 1
}

/** The most of an item a stack holds, as the fake server has it, or null for an item there's no such. */
private fun fakeMaxAmount(typeId: String) = when (typeId) {
    "minecraft:diamond_sword", "minecraft:iron_boots" -> 1
    "minecraft:ender_pearl" -> 16
    "minecraft:moon_rock" -> null
    else -> 64
}

/** A server as a plugin test has it: a few players, and a little world of blocks. */
private class FakeServer(override val players: MutableList<PluginPlayer>) : PluginServer {
    val blocks = HashMap<BlockPos, String>()
    override val scoreboard = Scoreboard()
    override val dynamicProperties = DynamicProperties()

    override fun maxAmountOf(typeId: String) = fakeMaxAmount(typeId)

    override val types = PluginTypes(
        biomes = mapOf("minecraft:plains" to listOf("overworld", "plains"), "minecraft:desert" to listOf("overworld", "desert", "warm")),
        blocks = listOf("minecraft:dirt", "minecraft:stone"),
        items = listOf("minecraft:apple", "minecraft:diamond_sword"),
        entities = listOf("minecraft:cow", "minecraft:player"),
        effects = listOf("minecraft:speed"),
        enchantments = mapOf("minecraft:sharpness" to 5),
        dimensions = listOf("minecraft:overworld", "minecraft:nether", "minecraft:the_end"),
    )
    val told = mutableListOf<Text>()
    val ran = mutableListOf<String>()

    /** What running a command also does, as a test has it. */
    var onCommand: () -> Unit = {}

    override fun tellEveryone(text: Text) {
        told += text
    }

    override fun runCommand(line: String): CommandResult {
        ran += line
        onCommand()
        return CommandResult(emptyList(), successes = 2)
    }

    /** The virtual containers plugins made, in order. */
    val virtuals = mutableListOf<FakeVirtualContainer>()

    /** What happens to each virtual container as it's made. */
    var onCreate: (FakeVirtualContainer) -> Unit = {}

    override fun createVirtualContainer(size: Int, title: String, listener: VirtualContainerListener) =
        FakeVirtualContainer(size, title, listener).also { virtuals += it; onCreate(it) }

    /** The Nether's blocks: the test's world has no End. */
    val nether = HashMap<BlockPos, String>()

    override fun blockAt(pos: BlockPos, dimension: Dimension) = when (dimension) {
        Dimension.OVERWORLD -> if (pos.y in -64..319) blocks[pos] ?: "minecraft:air" else null
        Dimension.NETHER -> if (pos.y in 0..127) nether[pos] ?: "minecraft:netherrack" else null
        Dimension.THE_END -> null
    }

    override fun setBlock(pos: BlockPos, name: String, dimension: Dimension) {
        require(name != "minecraft:moon_rock") { "There's no block called $name" }
        if (dimension == Dimension.NETHER) nether[pos] = name else blocks[pos] = name
    }

    override val worldNames = listOf("Bedrock level", "arena")

    /** The worlds players were moved to, by their names. */
    val moved = mutableListOf<Pair<String, String>>()

    override fun moveToWorld(player: PluginPlayer, name: String): Boolean {
        require(name in worldNames) { "There's no world called $name that the server plays" }
        moved += player.name to name
        return name != "Bedrock level"
    }
}

/** A virtual container as a plugin test has it: its slots, and who's looking in, which [refusal] stops anyone joining. */
private class FakeVirtualContainer(override val size: Int, override val title: String, val listener: VirtualContainerListener) : VirtualContainer {
    val items = arrayOfNulls<PluginItem>(size)
    val looking = mutableListOf<PluginPlayer>()
    var refusal: String? = null
    var discarded = false

    override fun item(slot: Int) = items[slot]

    override fun setItem(slot: Int, item: PluginItem?) {
        items[slot] = item
    }

    override fun addItem(item: PluginItem): Int {
        val slot = items.indexOfFirst { it == null }
        if (slot < 0) return item.amount
        items[slot] = item
        return 0
    }

    override val viewers get() = looking.toList()

    override fun open(player: PluginPlayer): String? = refusal ?: null.also { looking += player }

    override fun close(player: PluginPlayer?): Int {
        val closing = if (player == null) looking.toList() else looking.filter { it === player }
        closing.forEach { looking -= it; listener.closed(it, items.toList(), VirtualContainerListener.SERVER_CLOSED) }
        return closing.size
    }

    override fun discard() {
        discarded = true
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

    /** Writes [code] as the index.ts of the plugin [id], making its folder and plugin.json if they aren't there. */
    private fun write(id: String, code: String, version: String = "1.0.0") {
        val folder = directory.resolve(id).createDirectories()
        folder.resolve("plugin.json").writeText("""{ "id": "$id", "main": "index.ts", "version": "$version" }""")
        folder.resolve("index.ts").writeText(code)
    }

    /** A plugin that says [word] whenever anyone chats. */
    private fun echo(word: String) = "import { world } from '@kore-bds/core'; world.afterEvents.chatSend.subscribe(() => world.sendMessage('$word'));"

    /** What plugins logged to the world, as what they told everyone. */
    private fun told() = server.told.map { it.message }

    @Test
    fun `a plugin hears of a movement check catching a player, and can let what they did be`() {
        val plugins = load(
            "pads" to """
                import { world } from '@kore-bds/core';
                world.beforeEvents.playerViolation.subscribe((event) => {
                    world.sendMessage(`${'$'}{event.player.name} ${'$'}{event.check} ${'$'}{event.kicks}: ${'$'}{event.detail}`);
                    if (event.check === 'flying') event.cancel = true;
                });
            """.trimIndent(),
        )

        assertTrue(plugins.violating(steve, "reach", "moved 20.0 blocks across and 0.0 up in one input", kicks = true))
        assertFalse(plugins.violating(steve, "flying", "jumped with nothing under them", kicks = false))
        assertEquals(listOf("Steve reach true: moved 20.0 blocks across and 0.0 up in one input", "Steve flying false: jumped with nothing under them"), told())
    }

    @Test
    fun `events give Script API's players and blocks, whose methods reach the server, and a before event's cancel stops what it's about`() {
        val plugins = load(
            "watcher" to """
                import { world, GameMode } from '@kore-bds/core';
                world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
                    if (initialSpawn) world.sendMessage(`joined ${'$'}{player.name} ${'$'}{player.id} ${'$'}{player.xuid}`);
                    const { x, y, z } = player.location;
                    player.sendMessage(`welcome ${'$'}{player.name} at ${'$'}{x} ${'$'}{y} ${'$'}{z} in ${'$'}{player.getGameMode()}, op ${'$'}{player.isOperator()}, first ${'$'}{initialSpawn}`);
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

        plugins.playerSpawned(steve, initial = true)
        assertEquals(listOf("joined Steve 1 x1"), told())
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
                    if (e.sender.isOperator()) e.cancel = false;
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
                world.afterEvents.playerSpawn.subscribe(() => {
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

        plugins.playerSpawned(steve, initial = true)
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
    fun `reloading every plugin picks up their files as they are now, plugins added and taken away, and reaches the world straight away`() {
        val plugins = load("alpha" to echo("alpha 1"), "beta" to echo("beta"))
        plugins.chatted(steve, "hi")
        assertEquals(listOf("alpha 1", "beta"), told())

        write("alpha", echo("alpha 2") + " world.sendMessage('started with ' + world.getAllPlayers().length + ' players');", version = "2.0.0")
        write("gamma", echo("gamma"))
        directory.resolve("beta").toFile().deleteRecursively()
        val outcomes = plugins.reload()

        assertEquals(
            listOf(
                Reload("alpha", "alpha", "2.0.0", Reload.Outcome.RELOADED),
                Reload("gamma", "gamma", "1.0.0", Reload.Outcome.LOADED),
                Reload("beta", "beta", "0.0.0", Reload.Outcome.STOPPED, "its folder is gone"),
            ),
            outcomes,
        )
        assertEquals(listOf("alpha", "gamma"), plugins.manifests.map { it.id })
        server.told.clear()
        plugins.chatted(steve, "hi")
        assertEquals(listOf("alpha 2", "gamma"), told())
        assertEquals(listOf(Reload("gamma", "gamma", "1.0.0", Reload.Outcome.RELOADED)), plugins.reload("gamma"))
        assertEquals(plugins.reload(), plugins.reload(ALL_PLUGINS).map { it })
    }

    @Test
    fun `a plugin whose new copy fails carries on as it was, and one that isn't there can't be reloaded`() {
        val plugins = load("steady" to echo("steady"))
        write("steady", "import { world } from '@kore-bds/core';\nworld.afterEvents.chatSend.subscribe(() => {")
        val failed = plugins.reload("steady").single()

        assertEquals(Reload.Outcome.FAILED, failed.outcome)
        assertTrue("index.ts" in failed.why, failed.why)
        plugins.chatted(steve, "hi")
        assertEquals(listOf("steady"), told())

        directory.resolve("steady").resolve("plugin.json").writeText("{ broken")
        assertEquals(Reload.Outcome.FAILED, plugins.reload().single().outcome)
        assertEquals(listOf("steady"), plugins.manifests.map { it.id }, "a plugin.json that can't be read leaves it running")
        val missing = runCatching { plugins.reload("nowhere") }.exceptionOrNull()
        assertTrue(missing is PluginException && "nowhere" in missing.message!!)
    }

    @Test
    fun `a plugin can't reload plugins, as it would close itself as it ran`() {
        val plugins = load("sneaky" to "import { world } from '@kore-bds/core'; world.afterEvents.chatSend.subscribe(() => world.getDimension('overworld').runCommand('reload'));")
        var refused: Throwable? = null
        server.onCommand = { refused = runCatching { plugins.reload() }.exceptionOrNull() }

        plugins.chatted(steve, "hi")

        assertTrue(refused is PluginException && "can't reload" in refused!!.message!!, "$refused")
        assertEquals(listOf("sneaky"), plugins.manifests.map { it.id })
    }

    @Test
    fun `a plugin reloaded counts the server's ticks on, and its old timers stop`() {
        val timer = "import { system, world } from '@kore-bds/core'; system.runInterval(() => world.sendMessage('VERSION at ' + system.currentTick), 2);"
        val plugins = load("timer" to timer.replace("VERSION", "first"))
        repeat(3) { plugins.tick() }
        write("timer", timer.replace("VERSION", "second"))
        plugins.reload("timer")
        repeat(2) { plugins.tick() }

        assertEquals(listOf("first at 2", "second at 5"), told())
    }

    @Test
    fun `a reload keeps to the plugins the worlds run`() {
        val plugins = load("kept" to echo("kept"), "other" to echo("other"))
        plugins.runIn(mapOf("Lobby" to { it == "kept" }))
        write("kept", echo("kept again"))

        assertEquals(listOf(Reload("kept", "kept", "1.0.0", Reload.Outcome.RELOADED)), plugins.reload())
        assertEquals(listOf("kept"), plugins.manifests.map { it.id })
        val refused = runCatching { plugins.reload("other") }.exceptionOrNull()
        assertTrue(refused is PluginException && "No world runs other" in refused.message!!, "$refused")
    }

    @Test
    fun `each world runs its own copy of the plugins it names, which hears and reaches only that world`() {
        val arena = FakeServer(mutableListOf())
        val counter = """
            import { system, world } from '@kore-bds/core';
            let heard = 0;
            system.beforeEvents.startup.subscribe(({ commandRegistry }) => {
                commandRegistry.registerCommand({ name: 'kore:count', description: 'Counts' }, () => ({ message: 'heard ' + heard }));
            });
            world.afterEvents.chatSend.subscribe(({ sender }) => {
                heard++;
                world.sendMessage(sender.name + ' ' + heard + ' of ' + world.getPlayers().map((p) => p.name).join(','));
            });
        """.trimIndent()
        val plugins = load("both" to counter, "lobby" to echo("lobby"), "nowhere" to echo("nowhere"))
        startUp(plugins)
        plugins.runIn(linkedMapOf("Bedrock level" to { id: String -> id != "nowhere" }, "arena" to { id: String -> id == "both" }))
        plugins.attach { name -> if (name == "arena") arena else server }
        alex.worldName = "arena"
        server.players.remove(alex)
        arena.players += alex
        fun count(world: String) = plugins.runCommand(plugins.commands.single(), emptyList(), JsonObject(mapOf("sourceType" to JsonPrimitive("Server"))), JsonArray(emptyList()), world).message

        plugins.chatted(steve, "hi")
        plugins.chatted(alex, "hi")
        plugins.chatted(steve, "again")

        assertEquals(listOf("Steve 1 of Steve", "lobby", "Steve 2 of Steve", "lobby"), told())
        assertEquals(listOf("Alex 1 of Alex"), arena.told.map { it.message })
        assertEquals("heard 2", count("Bedrock level"))
        assertEquals("heard 1", count("arena"))
        assertEquals(listOf("both", "lobby"), plugins.manifests.map { it.id })
        assertEquals(listOf("kore:count"), plugins.commands.map { it.name }, "the commands of a plugin no world runs go")

        // A reload starts every world's copy afresh, said once.
        assertEquals(listOf(Reload("both", "both", "0.0.0", Reload.Outcome.RELOADED)), plugins.reload("both"))
        plugins.chatted(alex, "back")
        assertEquals(listOf("Alex 1 of Alex", "Alex 1 of Alex"), arena.told.map { it.message })
        assertEquals("heard 0", count("Bedrock level"))
        val refused = runCatching { plugins.reload("nowhere") }.exceptionOrNull()
        assertTrue(refused is PluginException && "No world runs nowhere" in refused.message!!, "$refused")
    }

    @Test
    fun `no plugin can have the ID all, which reload takes for every plugin`() {
        val plugins = load("all" to echo("all"))
        assertTrue(plugins.manifests.isEmpty())
    }

    /** Fires the startup event at the plugins, as the server does as it starts, for them to register their commands. */
    private fun startUp(plugins: Plugins) {
        val system = KoreSystem()
        plugins.subscribeTo(system)
        system.beforeEvents.startup.fire()
    }

    /** What a plugin's command, by [name], comes to, run by [path], as [origin], with [arguments]. */
    private fun Plugins.run(name: String, path: List<String>, arguments: JsonArray, origin: JsonObject = JsonObject(mapOf("sourceType" to JsonPrimitive("Server")))) =
        runCommand(commands.single { it.name == name }, path, origin, arguments)

    private val camera = """
        import { CommandParamType, CommandPermissionLevel, CommandSource, CommandStatus, system } from '@kore-bds/core';
        system.beforeEvents.startup.subscribe(({ commandRegistry }) => {
            commandRegistry.registerEnum('kore:preset', ['free', 'first_person']);
            commandRegistry.registerCommand({
                name: 'kore:cam',
                description: "Moves players' cameras",
                permissionLevel: CommandPermissionLevel.GameDirectors,
                mandatoryParameters: [{ name: 'players', type: CommandParamType.PlayerSelector }],
                subcommands: [
                    { name: 'clear', callback: (origin, players) => ({ status: CommandStatus.Success, message: 'cleared ' + players.map((p) => p.name).join(' ') }) },
                    {
                        name: 'set',
                        mandatoryParameters: [{ name: 'preset', type: CommandParamType.Enum, enumName: 'kore:preset' }],
                        callback: (origin, players, preset) => ({ message: `set ${'$'}{preset} by ${'$'}{origin.sourceType === CommandSource.Entity ? origin.sourceEntity.name : 'the server'}` }),
                        subcommands: [{
                            name: 'pos',
                            mandatoryParameters: [{ name: 'position', type: CommandParamType.Location }],
                            optionalParameters: [{ name: 'block', type: CommandParamType.BlockType }, { name: 'data', type: CommandParamType.Json }],
                            callback: (origin, players, preset, position, block, data) =>
                                ({ message: `${'$'}{players[0].name} ${'$'}{preset} ${'$'}{position.x},${'$'}{position.y},${'$'}{position.z} ${'$'}{block?.id} ${'$'}{JSON.stringify(data)} ${'$'}{block === undefined}` }),
                        }],
                    },
                ],
            });
        });
    """.trimIndent()

    @Test
    fun `plugins register commands with subcommands in subcommands, whose callbacks get Script API's values`() {
        val plugins = load("cams" to camera)
        startUp(plugins)

        val cam = plugins.commands.single()
        assertEquals("kore:cam", cam.name)
        assertEquals(org.koremc.protocol.CommandPermission.GAME_DIRECTORS, cam.permission)
        assertTrue(cam.cheats, "a command is a cheat unless it says")
        assertEquals(mapOf("kore:preset" to listOf("free", "first_person")), cam.enums)
        assertEquals(listOf("clear", "set"), cam.root.subcommands.map { it.word })
        assertEquals(listOf("pos"), cam.root.at(listOf("set"))!!.subcommands.map { it.word })

        val players = JsonArray(listOf(playerRef(steve)))
        assertEquals(CommandAnswer(true, "cleared Steve"), plugins.run("kore:cam", listOf("clear"), JsonArray(listOf(players))))
        assertEquals(
            CommandAnswer(true, "set free by Alex"),
            plugins.run("kore:cam", listOf("set"), JsonArray(listOf(players, JsonPrimitive("free"))), JsonObject(mapOf("sourceType" to JsonPrimitive("Entity"), "sourceEntity" to playerRef(alex)))),
        )
        val position = JsonObject(mapOf("x" to JsonPrimitive(1.5), "y" to JsonPrimitive(-60), "z" to JsonPrimitive(2)))
        val block = JsonObject(mapOf("\$blockType" to JsonPrimitive("minecraft:stone")))
        val data = JsonObject(mapOf("\$json" to JsonObject(mapOf("rawtext" to JsonArray(listOf(JsonObject(mapOf("\$player" to JsonPrimitive("not revived")))))))))
        assertEquals(
            CommandAnswer(true, "Steve free 1.5,-60,2 minecraft:stone {\"rawtext\":[{\"${'$'}player\":\"not revived\"}]} false"),
            plugins.run("kore:cam", listOf("set", "pos"), JsonArray(listOf(players, JsonPrimitive("free"), position, block, data))),
        )
        assertEquals(
            CommandAnswer(true, "Steve free 1.5,-60,2 undefined undefined true"),
            plugins.run("kore:cam", listOf("set", "pos"), JsonArray(listOf(players, JsonPrimitive("free"), position, JsonNull, JsonNull))),
        )
    }

    @Test
    fun `a callback that throws, or fails, says why, and one that returns nothing worked`() {
        val plugins = load(
            "moody" to """
                import { CommandStatus, system } from '@kore-bds/core';
                system.beforeEvents.startup.subscribe(({ commandRegistry }) => {
                    commandRegistry.registerCommand({ name: 'kore:boom', description: 'Throws' }, () => { throw new Error('kaboom'); });
                    commandRegistry.registerCommand({ name: 'kore:nope', description: 'Fails' }, () => ({ status: CommandStatus.Failure, message: 'not today' }));
                    commandRegistry.registerCommand({ name: 'kore:quiet', description: 'Says nothing' }, () => {});
                });
            """.trimIndent(),
        )
        startUp(plugins)

        assertEquals(CommandAnswer(false, "kaboom"), plugins.run("kore:boom", emptyList(), JsonArray(emptyList())))
        assertEquals(CommandAnswer(false, "not today"), plugins.run("kore:nope", emptyList(), JsonArray(emptyList())))
        assertEquals(CommandAnswer(true, null), plugins.run("kore:quiet", emptyList(), JsonArray(emptyList())))
    }

    @Test
    fun `what can't be registered throws a CommandError saying why, and nothing can be once the server's started`() {
        val plugins = load(
            "picky" to """
                import { CommandParamType, system } from '@kore-bds/core';
                const reasons = [];
                let later;
                const attempt = (register) => { try { register(); reasons.push('ok'); } catch (e) { reasons.push(e.name + ':' + e.reason); } };
                system.beforeEvents.startup.subscribe(({ commandRegistry }) => {
                    later = commandRegistry;
                    const run = () => {};
                    attempt(() => commandRegistry.registerCommand({ name: 'warp', description: 'x' }, run));
                    attempt(() => commandRegistry.registerCommand({ name: 'minecraft:warp', description: 'x' }, run));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:warp', description: 'x' }, run));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:warp', description: 'again' }, run));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:odd', description: 'x', mandatoryParameters: [{ name: 'mode', type: CommandParamType.Enum, enumName: 'kore:none' }] }, run));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:empty', description: 'x' }));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:twice', description: 'x', mandatoryParameters: [{ name: 'a', type: CommandParamType.Integer }], subcommands: [{ name: 'a', callback: run }] }));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:rest', description: 'x', mandatoryParameters: [{ name: 'text', type: CommandParamType.Message }, { name: 'n', type: CommandParamType.Integer }] }, run));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:type', description: 'x', mandatoryParameters: [{ name: 'n', type: 'Number' }] }, run));
                    attempt(() => commandRegistry.registerEnum('kore:Bad', ['x']));
                    attempt(() => commandRegistry.registerEnum('kore:colours', ['Red']));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:reasons', description: 'x' }, () => ({ message: reasons.join(' ') })));
                    attempt(() => commandRegistry.registerCommand({ name: 'kore:later', description: 'x' }, () => {
                        try { later.registerCommand({ name: 'kore:late', description: 'x' }, run); return { message: 'registered' }; } catch (e) { return { message: e.reason }; }
                    }));
                });
            """.trimIndent(),
        )
        startUp(plugins)

        assertEquals(
            "CommandError:NamespaceRequired CommandError:InvalidName ok CommandError:AlreadyRegistered CommandError:EnumDependencyMissing " +
                "CommandError:MissingCallback CommandError:InvalidSubcommand CommandError:InvalidParameter CommandError:InvalidParameter " +
                "CommandError:InvalidName CommandError:InvalidEnum ok ok",
            plugins.run("kore:reasons", emptyList(), JsonArray(emptyList())).message,
        )
        assertEquals(listOf("kore:warp", "kore:reasons", "kore:later"), plugins.commands.map { it.name })
        assertEquals("RegistryReadOnly", plugins.run("kore:later", emptyList(), JsonArray(emptyList())).message)
    }

    @Test
    fun `a reload runs commands with the new copy's callbacks, and those it changed wait for a restart, saying so`() {
        fun code(says: String, extra: String = "", description: String = "Says") = """
            import { system } from '@kore-bds/core';
            system.beforeEvents.startup.subscribe(({ commandRegistry, worldRegistry }) => {
                worldRegistry.registerWorld('Ignored on reload');
                commandRegistry.registerCommand({ name: 'kore:say', description: 'Says' }, () => ({ message: '$says' }));
                commandRegistry.registerCommand({ name: 'kore:edited', description: '$description' }, () => ({ message: 'edited $says' }));
                $extra
            });
        """.trimIndent()
        val plugins = load("talker" to code("first", "commandRegistry.registerCommand({ name: 'kore:gone', description: 'x' }, () => ({ message: 'still here' }));"))
        startUp(plugins)
        val gone = plugins.commands.single { it.name == "kore:gone" }

        write("talker", code("second", "commandRegistry.registerCommand({ name: 'kore:fresh', description: 'x' }, () => {});", description = "Says more"))
        val reloaded = plugins.reload("talker").single()

        assertEquals(
            listOf(CommandChange("kore:edited", CommandChange.Kind.EDITED), CommandChange("kore:fresh", CommandChange.Kind.ADDED), CommandChange("kore:gone", CommandChange.Kind.REMOVED)),
            reloaded.changes,
        )
        assertEquals(CommandAnswer(true, "second"), plugins.run("kore:say", emptyList(), JsonArray(emptyList())))
        assertEquals(listOf("kore:say", "kore:edited", "kore:gone"), plugins.commands.map { it.name }, "the commands stay as they started until a restart")
        assertTrue(plugins.run("kore:edited", emptyList(), JsonArray(emptyList())).message!!.contains("restart the server to use it"))
        assertTrue(plugins.runCommand(gone, emptyList(), JsonObject(mapOf("sourceType" to JsonPrimitive("Server"))), JsonArray(emptyList())).message!!.contains("restart the server"))

        write("talker", code("third"))
        assertEquals(listOf(CommandChange("kore:gone", CommandChange.Kind.REMOVED)), plugins.reload().single().changes, "edited back, it runs again")
        assertEquals(CommandAnswer(true, "edited third"), plugins.run("kore:edited", emptyList(), JsonArray(emptyList())))
    }

    @Test
    fun `a plugin transfers a player to another server, or another world the server plays, by name`() {
        val plugins = load(
            "mover" to """
                import { server } from '@kore-bds/admin';
                import { world } from '@kore-bds/core';
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const said = [server.getWorlds().join(','), player.worldName, server.transferPlayer(player, { world: 'arena' }), server.transferPlayer(player, { world: 'Bedrock level' })];
                    server.transferPlayer(player, { hostname: 'play.example.com' });
                    server.transferPlayer(player, { hostname: '10.0.0.2', port: 19133 });
                    for (const wrong of [{ world: 'nowhere' }, { hostname: 'x', port: 70000 }, { netherNetId: '1' }, 'arena']) {
                        try {
                            server.transferPlayer(player, wrong);
                        } catch (e) {
                            said.push(e.message);
                        }
                    }
                    world.sendMessage(said.join(' | '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            listOf(
                "Bedrock level,arena | Bedrock level | true | false | There's no world called nowhere that the server plays | A port is a whole number from 1 to 65535 | " +
                    "Kore can't transfer a player by NetherNet ID | transferPlayer takes { world } or { hostname, port }",
            ),
            told(),
        )
        assertEquals(listOf("Steve" to "arena", "Steve" to "Bedrock level"), server.moved)
        assertEquals(listOf("play.example.com" to 19132, "10.0.0.2" to 19133), steve.transferred)
    }

    @Test
    fun `a plugin gives a player tags, takes them off, and reads them`() {
        val plugins = load(
            "tags" to """
                import { world } from '@kore-bds/core';
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const said = [player.addTag('red'), player.addTag('red'), player.addTag('blue'), player.hasTag('red'), player.removeTag('red'), player.removeTag('red')];
                    world.sendMessage(said.join(' ') + ' ' + player.getTags().join(','));
                    try {
                        player.addTag(5);
                    } catch (e) {
                        world.sendMessage(e.message);
                    }
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(listOf("true false true true true false blue", "A tag is text"), told())
        assertEquals(setOf("blue"), steve.tags)
    }

    @Test
    fun `a plugin can kick a player, and make them an operator or not`() {
        val plugins = load(
            "admin" to """
                import { world } from '@kore-bds/core';
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const said = [player.setOperator(false), player.isOperator(), player.setOperator(false), player.setOperator(true)];
                    player.kick('Bye');
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(listOf("true false false true"), told())
        assertEquals("Bye", steve.kicked)
        assertTrue(steve.isOperator)
    }

    @Test
    fun `asyncPlayerJoin has a player wait on every plugin's promise, and lets them in once all have settled`() {
        val plugins = load(
            "slow" to """
                import { server } from '@kore-bds/admin';
                import { system, world } from '@kore-bds/core';
                server.beforeEvents.asyncPlayerJoin.subscribe((event) => new Promise((resolve) => {
                    world.sendMessage(`waiting ${'$'}{event.name} ${'$'}{event.xuid} ${'$'}{'persistentId' in event} ${'$'}{event.isValid()}`);
                    system.runTimeout(resolve, 2);
                }));
            """.trimIndent(),
            "quick" to """
                import { server } from '@kore-bds/admin';
                server.beforeEvents.asyncPlayerJoin.subscribe(async () => {});
                const quiet = async () => {};
                server.beforeEvents.asyncPlayerJoin.subscribe(quiet);
                if (!server.beforeEvents.asyncPlayerJoin.unsubscribe(quiet) || server.beforeEvents.asyncPlayerJoin.unsubscribe(quiet)) throw new Error('unsubscribe');
            """.trimIndent(),
        )
        val decided = mutableListOf<String>()
        val gate = JoinGate("Alex", "2222", allowPlayerJoining = true) { admitted, message -> decided += if (admitted) "in" else "out $message" }

        plugins.playerJoining(gate)
        gate.seal()
        assertEquals(listOf("waiting Alex 2222 false true"), told())
        assertEquals(setOf("slow"), gate.waiting, "quick has answered, slow is waiting on a timer")
        plugins.tick()
        assertTrue(decided.isEmpty())
        plugins.tick()
        assertEquals(listOf("in"), decided)
    }

    @Test
    fun `asyncPlayerJoin turns a player away by disallowJoin, a rejected promise, or a thrown error, and throws DisconnectedError once they're gone`() {
        val plugins = load(
            "bans" to """
                import { server, DisconnectedError } from '@kore-bds/admin';
                import { world, system } from '@kore-bds/core';
                server.beforeEvents.asyncPlayerJoin.subscribe(async (event) => {
                    if (event.name === 'Griefer') event.disallowJoin('Banned for griefing');
                    if (event.name === 'Broken') throw new Error('the ban list is broken');
                    if (event.name === 'Griefer') {
                        try { event.allowJoin(); } catch (e) { world.sendMessage(`${'$'}{e instanceof DisconnectedError} ${'$'}{e.name} ${'$'}{event.isValid()}`); }
                    }
                });
            """.trimIndent(),
        )
        val decided = mutableListOf<String>()
        fun knock(name: String) = JoinGate(name, null, allowPlayerJoining = true) { admitted, message -> decided += if (admitted) "$name in" else "$name out $message" }
            .also { plugins.playerJoining(it); it.seal() }

        knock("Griefer")
        knock("Broken")
        knock("Steve")

        assertEquals(listOf("Griefer out Banned for griefing", "Broken out $NOT_ALLOWED_TO_JOIN", "Steve in"), decided)
        assertEquals(listOf("true DisconnectedError false"), told())
    }

    @Test
    fun `a plugin reloaded or stopped while a player waits on it doesn't strand them`() {
        write("waits", "import { server } from '@kore-bds/admin'; server.beforeEvents.asyncPlayerJoin.subscribe(() => new Promise(() => {}));")
        val plugins = Plugins.load(directory).also { loaded = it; it.attach(server) }
        val decided = mutableListOf<String>()
        val gate = JoinGate("Alex", null, allowPlayerJoining = true) { admitted, _ -> decided += if (admitted) "in" else "out" }

        plugins.playerJoining(gate)
        gate.seal()
        assertEquals(setOf("waits"), gate.waiting)
        plugins.reload("waits")
        assertEquals(listOf("in"), decided)
    }

    @Test
    fun `a player's screen display shows titles, subtitles and the action bar, and hides and shows the HUD`() {
        val plugins = load(
            "screen" to """
                import { world, HudElement, HudVisibility } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const screen = player.onScreenDisplay;
                    screen.setTitle('Welcome');
                    screen.setTitle({ translate: 'chapter.one' }, { fadeInDuration: 2, stayDuration: 100, fadeOutDuration: 4, subtitle: ['Trouble in ', { text: 'Block Town' }] });
                    screen.setTitle('Get ready!', { fadeInDuration: 0, stayDuration: 20, fadeOutDuration: 0 });
                    screen.updateSubtitle('10');
                    screen.setActionBar('§aReady');
                    screen.clearTitle();
                    screen.resetTitle();
                    screen.setHudVisibility(HudVisibility.Hide, [HudElement.Hunger, HudElement.Health]);
                    const hidden = [JSON.stringify(screen.getHiddenHudElements()), screen.isForcedHidden(HudElement.Health), screen.isForcedHidden(HudElement.Hotbar)];
                    screen.hideAllExcept([HudElement.Hotbar, HudElement.Crosshair]);
                    hidden.push(screen.getHiddenHudElements().length);
                    screen.resetHudElementsVisibility();
                    hidden.push(screen.getHiddenHudElements().length, player.onScreenDisplay === screen, screen.isValid);
                    hidden.push(
                        caught(() => screen.setTitle('x', { stayDuration: 5 })),
                        caught(() => screen.setTitle('x', { fadeInDuration: -1, stayDuration: 5, fadeOutDuration: 1 })),
                        caught(() => screen.setHudVisibility(HudVisibility.Hide, [13])),
                        caught(() => screen.setHudVisibility(true)),
                    );
                    world.sendMessage(hidden.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            listOf(
                "title Welcome / null / null",
                "title json {\"rawtext\":[{\"translate\":\"chapter.one\"}]} / json {\"rawtext\":[{\"text\":\"Trouble in \"},{\"text\":\"Block Town\"}]} / TitleTimes(fadeIn=2, stay=100, fadeOut=4)",
                "title Get ready! / null / TitleTimes(fadeIn=0, stay=20, fadeOut=0)",
                "subtitle 10",
                "action bar §aReady",
                "clear",
                "reset",
                "hide [8, 6]",
                "show [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]",
                "hide [0, 1, 2, 3, 6, 7, 8, 9, 10, 11, 12]",
                "show [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]",
            ),
            steve.screen,
        )
        assertEquals(listOf("[6,8] true false 11 0 true true TypeError ArgumentOutOfBoundsError Error TypeError"), told())
    }

    @Test
    fun `a player's screen display shows popups, jukebox popups, tips and toasts, in plain text`() {
        val plugins = load(
            "hud" to """
                import { world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const screen = player.onScreenDisplay;
                    screen.setPopup('§eA popup');
                    screen.setJukeboxPopup('Now playing: Pigstep');
                    screen.setTip('Sneak to descend');
                    screen.setToast('Achievement', 'Built a house');
                    world.sendMessage([caught(() => screen.setPopup({ text: 'raw' })), caught(() => screen.setToast('only a title'))].join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(listOf("text 3 §eA popup", "text 4 Now playing: Pigstep", "text 5 Sneak to descend", "toast Achievement / Built a house"), steve.screen)
        assertEquals(listOf("TypeError TypeError"), told())
    }

    @Test
    fun `a player's boss bars are set by ID, changed through the bars they give back, listed, and taken away`() {
        val plugins = load(
            "boss" to """
                import { world, BossBar, BossBarColor, InvalidBossBarError } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const screen = player.onScreenDisplay;
                    const said = [screen.getBossBar('raid') === undefined, screen.getBossBars().length];
                    const raid = screen.setBossBar('raid', { title: '§cThe Raid', color: BossBarColor.Red });
                    said.push(raid instanceof BossBar, raid.id, raid.title, raid.progress, raid.color, raid.isValid, screen.getBossBar('raid') === raid);
                    const xp = screen.setBossBar('xp', { title: 'Double XP', progress: 75 });
                    raid.progress = 40;
                    raid.title = 'Wave 2';
                    raid.color = BossBarColor.Blue;
                    said.push(raid.progress, raid.title, raid.color, xp.progress, xp.color);
                    said.push(screen.getBossBars().map((bar) => bar.id).join('+'), screen.getBossBars()[1] === xp);
                    said.push(
                        caught(() => { raid.progress = 101; }),
                        caught(() => { raid.progress = '50'; }),
                        caught(() => { raid.color = 'Orange'; }),
                        caught(() => screen.setBossBar('raid', { progress: 5 })),
                        caught(() => screen.setBossBar({ title: 'No ID' })),
                        caught(() => screen.setBossBar('', { title: 'Empty ID' })),
                    );
                    screen.setBossBar('raid', { title: 'Plain' });
                    said.push(raid.color, raid.progress, screen.getBossBars().map((bar) => bar.id).join('+'));
                    said.push(screen.removeBossBar('raid'), screen.removeBossBar('raid'));
                    said.push(raid.isValid, xp.isValid, screen.getBossBar('raid') === undefined, caught(() => raid.title), caught(() => { raid.progress = 5; }));
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            listOf(
                "true 0 true raid §cThe Raid 100 Red true true 40 Wave 2 Blue 75 Purple raid+xp true " +
                    "ArgumentOutOfBoundsError TypeError TypeError TypeError TypeError TypeError " +
                    "Purple 100 raid+xp true false false true true InvalidBossBarError InvalidBossBarError",
            ),
            told(),
        )
        assertEquals(
            listOf(
                "boss bar raid BossBar(title=§cThe Raid, progress=100.0, color=2)",
                "boss bar xp BossBar(title=Double XP, progress=75.0, color=5)",
                "boss bar raid BossBar(title=§cThe Raid, progress=40.0, color=2)",
                "boss bar raid BossBar(title=Wave 2, progress=40.0, color=2)",
                "boss bar raid BossBar(title=Wave 2, progress=40.0, color=1)",
                "boss bar raid BossBar(title=Plain, progress=100.0, color=5)",
                "boss bar raid null",
                "boss bar raid null",
            ),
            steve.screen,
        )
    }

    @Test
    fun `a player's sidebar is set, read and changed through the sidebar it gives back, and taken away`() {
        val plugins = load(
            "side" to """
                import { world, Sidebar } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const screen = player.onScreenDisplay;
                    const said = [screen.getSidebar() === undefined];
                    const sidebar = screen.setSidebar({ title: '§6Mistvale', lines: ['Coins: 120', 'Rank: VIP'] });
                    said.push(sidebar instanceof Sidebar, sidebar.title, sidebar.lines.join('|'), sidebar.getLine(1), sidebar.isValid, screen.getSidebar() === sidebar);
                    sidebar.setLine(0, 'Coins: 125');
                    sidebar.setLine(3, 'site');
                    said.push(sidebar.lines.join('|'));
                    sidebar.lines = ['A', 'B'];
                    sidebar.title = 'New';
                    said.push(
                        caught(() => { sidebar.lines[0] = 'x'; }),
                        caught(() => sidebar.setLine(15, 'x')),
                        caught(() => sidebar.setLine(-1, 'x')),
                        caught(() => { sidebar.lines = Array(16).fill('x'); }),
                        caught(() => { sidebar.title = { rawtext: [] }; }),
                        caught(() => screen.setSidebar({ lines: [] })),
                    );
                    said.push(screen.removeSidebar(), screen.removeSidebar(), sidebar.isValid, caught(() => sidebar.title), caught(() => sidebar.setLine(0, 'x')));
                    screen.setSidebar({ title: 'Only a title' });
                    said.push(sidebar.isValid, sidebar.lines.length);
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            listOf(
                "true true §6Mistvale Coins: 120|Rank: VIP Rank: VIP true true Coins: 125|Rank: VIP||site " +
                    "TypeError ArgumentOutOfBoundsError ArgumentOutOfBoundsError ArgumentOutOfBoundsError TypeError TypeError " +
                    "true false false InvalidSidebarError InvalidSidebarError true 0",
            ),
            told(),
        )
        assertEquals(
            listOf(
                "sidebar Sidebar(title=§6Mistvale, lines=[Coins: 120, Rank: VIP])",
                "sidebar Sidebar(title=§6Mistvale, lines=[Coins: 125, Rank: VIP])",
                "sidebar Sidebar(title=§6Mistvale, lines=[Coins: 125, Rank: VIP, , site])",
                "sidebar Sidebar(title=§6Mistvale, lines=[A, B])",
                "sidebar Sidebar(title=New, lines=[A, B])",
                "sidebar null",
                "sidebar null",
                "sidebar Sidebar(title=Only a title, lines=[])",
            ),
            steve.screen,
        )
    }

    @Test
    fun `world scoreboard keeps objectives and scores of players and fake players, shows them in its two slots, and takes them away`() {
        val plugins = load(
            "scores" to """
                import { world, DisplaySlotId, ObjectiveSortOrder, ScoreboardIdentityType, ScoreboardObjective } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const board = world.scoreboard;
                    const said = [player.scoreboardIdentity === undefined];
                    const kills = board.addObjective('kills', '§cKills');
                    said.push(kills instanceof ScoreboardObjective, kills.id, kills.displayName, board.addObjective('deaths').displayName, caught(() => board.addObjective('kills')));
                    kills.setScore(player, 3);
                    said.push(kills.addScore(player, 2.7), kills.addScore('Herobrine', 10), kills.getScore(player), kills.getScore('nobody') === undefined, kills.hasParticipant('Herobrine'));
                    said.push(kills.getScores().map(({ participant, score }) => participant.displayName + '=' + score + ':' + participant.type).join(','));
                    const me = player.scoreboardIdentity;
                    said.push(me.type === ScoreboardIdentityType.Player, me.getEntity()?.name, kills.getScore(me), me.isValid);
                    said.push(board.setObjectiveAtDisplaySlot(DisplaySlotId.Sidebar, { objective: kills }) === undefined);
                    const shown = board.getObjectiveAtDisplaySlot(DisplaySlotId.Sidebar);
                    said.push(shown.objective.id, shown.sortOrder === ObjectiveSortOrder.Descending);
                    said.push(board.setObjectiveAtDisplaySlot(DisplaySlotId.Sidebar, { objective: board.getObjective('deaths'), sortOrder: ObjectiveSortOrder.Ascending }).id);
                    said.push(caught(() => board.setObjectiveAtDisplaySlot('List', { objective: kills })), caught(() => kills.setScore(player, Infinity)), caught(() => kills.setScore(42, 1)));
                    said.push(board.clearObjectiveAtDisplaySlot(DisplaySlotId.Sidebar).id, board.getObjectiveAtDisplaySlot(DisplaySlotId.Sidebar) === undefined);
                    said.push(board.getParticipants().length, kills.removeParticipant('Herobrine'), kills.removeParticipant('Herobrine'), board.getParticipants().length);
                    said.push(board.getObjectives().map((objective) => objective.id).join('+'));
                    said.push(board.removeObjective(kills), kills.isValid, caught(() => kills.setScore(player, 1)), board.removeObjective('kills'), me.isValid);
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            listOf(
                "true true kills §cKills deaths Error 5 10 5 true true Steve=5:Player,Herobrine=10:FakePlayer true Steve 5 true " +
                    "true kills true kills TypeError TypeError TypeError deaths true 2 true false 1 kills+deaths true false Error false false",
            ),
            told(),
        )
        assertEquals(setOf("deaths"), server.scoreboard.all.map { it.name }.toSet())
    }

    @Test
    fun `system waitTicks resolves after the ticks it's given, and waits at least one`() {
        val plugins = load(
            "waits" to """
                import { system, world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(async () => {
                    world.sendMessage('start ' + system.currentTick + ' ' + caught(() => system.waitTicks(0)) + ' ' + caught(() => system.waitTicks()));
                    await system.waitTicks(1);
                    world.sendMessage('one ' + system.currentTick);
                    await system.waitTicks(3);
                    world.sendMessage('three more ' + system.currentTick);
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)
        assertEquals(listOf("start 0 TypeError TypeError"), told())
        plugins.tick()
        assertEquals(listOf("start 0 TypeError TypeError", "one 1"), told())
        repeat(2) { plugins.tick() }
        assertEquals(2, told().size)
        plugins.tick()
        assertEquals(listOf("start 0 TypeError TypeError", "one 1", "three more 4"), told())
    }

    @Test
    fun `system runJob steps a generator each tick until it's done or cleared, and one that throws stops alone`() {
        val plugins = load(
            "jobs" to """
                import { system, world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                const placed = [];
                function* build() {
                    for (let i = 0; i < 3; i++) {
                        placed.push(i);
                        yield;
                    }
                    world.sendMessage('built ' + placed.join(','));
                }
                let spins = 0;
                function* forever() { while (true) { spins++; yield; } }
                function* broken() { yield; throw new Error('the job broke'); }
                world.afterEvents.playerSpawn.subscribe(() => {
                    system.runJob(build());
                    const spinning = system.runJob(forever());
                    system.runJob(broken());
                    world.sendMessage('queued ' + placed.length + ' ' + caught(() => system.runJob(() => {})));
                    system.runTimeout(() => {
                        system.clearJob(spinning);
                        const stopped = spins;
                        system.run(() => world.sendMessage('cleared ' + (spins === stopped) + ' ' + (stopped > 0)));
                    }, 2);
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)
        assertEquals(listOf("queued 0 TypeError"), told(), "a job starts on the next tick")
        // How far a job gets in a tick's slice depends on the machine, so this only says where they all end up.
        repeat(10) { plugins.tick() }
        assertEquals(setOf("queued 0 TypeError", "built 0,1,2", "cleared true true"), told().toSet())
    }

    @Test
    fun `plugins hear a player loaded, with the player`() {
        val plugins = load(
            "loads" to """
                import { world } from '@kore-bds/core';
                world.afterEvents.playerLoad.subscribe(({ player }) => world.sendMessage('loaded ' + player.name + ' ' + player.isValid));
            """.trimIndent(),
        )

        plugins.playerLoaded(steve)

        assertEquals(listOf("loaded Steve true"), told())
    }

    @Test
    fun `plugins hear game mode changes, block clicks and item use, and their before events can stop them`() {
        val plugins = load(
            "rules" to """
                import { world, Direction, GameMode, ItemStack } from '@kore-bds/core';
                world.beforeEvents.playerGameModeChange.subscribe((event) => {
                    if (event.toGameMode === GameMode.Creative && !event.player.isOperator()) event.cancel = true;
                });
                world.afterEvents.playerGameModeChange.subscribe(({ player, fromGameMode, toGameMode }) =>
                    world.sendMessage(`${'$'}{player.name} ${'$'}{fromGameMode} to ${'$'}{toGameMode}`));
                world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
                    if (event.block.typeId === 'minecraft:chest' && !event.player.hasTag('trusted')) event.cancel = true;
                });
                world.afterEvents.playerInteractWithBlock.subscribe(({ player, block, blockFace, faceLocation, beforeItemStack, itemStack, isFirstEvent }) =>
                    world.sendMessage(`${'$'}{player.name} clicked ${'$'}{block.typeId} ${'$'}{blockFace === Direction.Up} ${'$'}{faceLocation.y} with ${'$'}{beforeItemStack?.typeId} x${'$'}{beforeItemStack?.amount}, now ${'$'}{itemStack?.amount}, first ${'$'}{isFirstEvent}`));
                world.beforeEvents.itemUse.subscribe((event) => {
                    if (event.itemStack.nameTag === 'Cursed') event.cancel = true;
                });
                world.afterEvents.itemUse.subscribe(({ source, itemStack }) => {
                    const copy = itemStack.clone();
                    copy.amount = 64;
                    world.sendMessage(`${'$'}{source.name} used ${'$'}{itemStack.typeId} ${'$'}{itemStack.amount} ${'$'}{itemStack instanceof ItemStack} ${'$'}{copy.amount}`);
                });
            """.trimIndent(),
        )

        alex.isOperator = false
        assertFalse(plugins.changingGameMode(alex, GameMode.SURVIVAL, GameMode.CREATIVE))
        assertTrue(plugins.changingGameMode(steve, GameMode.SURVIVAL, GameMode.CREATIVE))
        plugins.changedGameMode(steve, GameMode.SURVIVAL, GameMode.CREATIVE)
        assertEquals("Steve Survival to Creative", told().last())

        server.blocks[BlockPos(5, -60, 5)] = "minecraft:chest"
        val click = BlockClick("Up", Vec3(0.5f, 1f, 0.5f), first = true)
        assertFalse(plugins.interactingWithBlock(alex, BlockPos(5, -60, 5), click, null))
        alex.addTag("trusted")
        assertTrue(plugins.interactingWithBlock(alex, BlockPos(5, -60, 5), click, null))
        plugins.interactedWithBlock(alex, BlockPos(5, -60, 5), click, PluginItem("minecraft:torch", 3), PluginItem("minecraft:torch", 2))
        assertEquals("Alex clicked minecraft:chest true 1 with minecraft:torch x3, now 2, first true", told().last())

        assertFalse(plugins.usingItem(steve, PluginItem("minecraft:apple", 1, "Cursed")))
        assertTrue(plugins.usingItem(steve, PluginItem("minecraft:apple", 5)))
        plugins.usedItem(steve, PluginItem("minecraft:apple", 5))
        assertEquals("Steve used minecraft:apple 5 true 64", told().last())
    }

    @Test
    fun `plugins hear hotbar slots, hurts and deaths, buttons, levers and the weather`() {
        val plugins = load(
            "watch" to """
                import { world, EntityDamageCause, WeatherType } from '@kore-bds/core';
                world.afterEvents.playerHotbarSelectedSlotChange.subscribe(({ player, previousSlotSelected, newSlotSelected, itemStack }) =>
                    world.sendMessage(`${'$'}{player.name} slot ${'$'}{previousSlotSelected} to ${'$'}{newSlotSelected}, ${'$'}{itemStack?.typeId ?? 'empty'}`));
                world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) =>
                    world.sendMessage(`${'$'}{hurtEntity.name} hurt ${'$'}{damage} by ${'$'}{damageSource.cause} from ${'$'}{damageSource.damagingEntity?.name}`));
                world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) =>
                    world.sendMessage(`${'$'}{deadEntity.name} died of ${'$'}{damageSource.cause === EntityDamageCause.fall ? 'falling' : damageSource.cause}`));
                world.afterEvents.buttonPush.subscribe(({ source, block, dimension }) =>
                    world.sendMessage(`${'$'}{source.name} pushed ${'$'}{block.typeId} in ${'$'}{dimension.id}`));
                world.afterEvents.leverAction.subscribe(({ player, block, isPowered }) =>
                    world.sendMessage(`${'$'}{player.name} pulled ${'$'}{block.x} ${'$'}{block.y} ${'$'}{block.z} ${'$'}{isPowered}`));
                world.afterEvents.weatherChange.subscribe(({ previousWeather, newWeather, dimension }) =>
                    world.sendMessage(`weather ${'$'}{previousWeather} to ${'$'}{newWeather === WeatherType.Thunder ? 'thunder' : newWeather} over ${'$'}{dimension.id}`));
            """.trimIndent(),
        )

        plugins.selectedSlot(steve, 0, 4, PluginItem("minecraft:bow", 1))
        plugins.selectedSlot(steve, 4, 5, null)
        assertEquals(listOf("Steve slot 0 to 4, minecraft:bow", "Steve slot 4 to 5, empty"), told().takeLast(2))

        plugins.hurt(alex, 3f, "entityAttack", steve)
        plugins.hurt(steve, 20f, "fall", null)
        plugins.died(steve, "fall", null)
        assertEquals(listOf("Alex hurt 3 by entityAttack from Steve", "Steve hurt 20 by fall from undefined", "Steve died of falling"), told().takeLast(3))

        server.blocks[BlockPos(1, -60, 1)] = "minecraft:stone_button"
        plugins.pushedButton(alex, BlockPos(1, -60, 1))
        plugins.pulledLever(alex, BlockPos(2, -60, 1), powered = true)
        assertEquals(listOf("Alex pushed minecraft:stone_button in minecraft:overworld", "Alex pulled 2 -60 1 true"), told().takeLast(2))

        plugins.weatherChanged("", "Clear", "Thunder")
        assertEquals("weather Clear to thunder over minecraft:overworld", told().last())
    }

    @Test
    fun `before events can change hurts, healing, effects and the weather, each plugin seeing what those before did, and what can't be is left`() {
        val plugins = load(
            "halves" to """
                import { world, EntityDamageCause, EntityHealCause, WeatherType } from '@kore-bds/core';
                world.beforeEvents.entityHurt.subscribe((event) => {
                    if (event.damageSource.cause === EntityDamageCause.fall) event.damage /= 2;
                    if (event.hurtEntity.hasTag('god')) event.cancel = true;
                });
                world.beforeEvents.entityHeal.subscribe((event) => {
                    if (event.healSource.cause === EntityHealCause.Regeneration) event.healing = 'lots';
                    else event.healing *= 3;
                });
                world.beforeEvents.effectAdd.subscribe((event) => {
                    if (event.effectType === 'minecraft:poison') event.cancel = true;
                    else event.duration = 100;
                });
                world.beforeEvents.weatherChange.subscribe((event) => {
                    if (event.previousWeather === WeatherType.Clear && event.newWeather === WeatherType.Rain) {
                        event.newWeather = WeatherType.Thunder;
                        event.duration = 1200;
                    }
                    if (event.newWeather === WeatherType.Clear) event.cancel = true;
                });
            """.trimIndent(),
            "adds" to """
                import { world } from '@kore-bds/core';
                world.beforeEvents.entityHurt.subscribe((event) => { event.damage += 1; });
            """.trimIndent(),
        )

        // Plugins run in the order of their IDs, adds before halves.
        assertEquals(5.5f, plugins.hurting(steve, 10f, "fall", null), "one more, then halved")
        assertEquals(5f, plugins.hurting(steve, 4f, "entityAttack", alex))
        alex.addTag("god")
        assertEquals(null, plugins.hurting(alex, 4f, "fall", null))

        assertEquals(6f, plugins.healing(steve, 2f, "SelfHeal"))
        assertEquals(1f, plugins.healing(steve, 1f, "Regeneration"), "healing can't be text, so it's left")

        assertEquals(null, plugins.addingEffect(steve, "minecraft:poison", 0, 200))
        assertEquals(100, plugins.addingEffect(steve, "minecraft:speed", 1, 200))

        val rain = WeatherChange(raining = true, thundering = false, ticks = 6000, wasRaining = false, wasThundering = false)
        plugins.changingWeather("", rain)
        assertEquals(Triple(true, true, 1200), Triple(rain.raining, rain.thundering, rain.ticks))
        assertFalse(rain.cancelled)
        val clear = WeatherChange(raining = false, thundering = false, ticks = 6000, wasRaining = true, wasThundering = false)
        plugins.changingWeather("", clear)
        assertTrue(clear.cancelled)
    }

    @Test
    fun `plugins hear healing, health, effects, pickups, sneaking, joins, breaking and dimension changes, and reach other dimensions' blocks`() {
        val plugins = load(
            "watch" to """
                import { world, Effect, ItemStack, PlayerDimensionChangeSource } from '@kore-bds/core';
                const say = (text) => world.sendMessage(text);
                world.afterEvents.entityHeal.subscribe(({ healedEntity, healing, healSource }) => say(`${'$'}{healedEntity.name} healed ${'$'}{healing} by ${'$'}{healSource.cause}`));
                world.afterEvents.entityHealthChanged.subscribe(({ entity, oldValue, newValue }) => say(`${'$'}{entity.name} health ${'$'}{oldValue} to ${'$'}{newValue}`));
                world.afterEvents.effectAdd.subscribe(({ entity, effect }) =>
                    say(`${'$'}{entity.name} got ${'$'}{effect.typeId} ${'$'}{effect.amplifier} ${'$'}{effect.duration} ${'$'}{effect instanceof Effect}`));
                world.afterEvents.entityItemPickup.subscribe(({ entity, items }) =>
                    say(`${'$'}{entity.name} picked up ${'$'}{items.map((item) => item.amount + ' ' + item.typeId).join(', ')} ${'$'}{items[0] instanceof ItemStack}`));
                world.afterEvents.entityStartSneaking.subscribe(({ entity }) => say(`${'$'}{entity.name} sneaks`));
                world.afterEvents.entityStopSneaking.subscribe(({ entity }) => say(`${'$'}{entity.name} stands`));
                world.afterEvents.playerJoin.subscribe(({ playerId, playerName }) => say(`join ${'$'}{playerName} ${'$'}{playerId}`));
                world.afterEvents.playerStartBreakingBlock.subscribe(({ player, block, blockPermutation, face, heldItemStack }) =>
                    say(`${'$'}{player.name} hits ${'$'}{blockPermutation.type.id} ${'$'}{face} in ${'$'}{block.dimension.id} with ${'$'}{heldItemStack?.typeId}`));
                world.beforeEvents.playerDimensionChange.subscribe((event) => {
                    if (event.toDimension.id === 'minecraft:the_end') event.cancel = true;
                });
                world.afterEvents.playerDimensionChange.subscribe(({ player, fromDimension, toDimension, toLocation, source }) => {
                    const nether = world.getDimension('nether');
                    say(`${'$'}{player.name} ${'$'}{fromDimension.id} to ${'$'}{toDimension.id} at ${'$'}{toLocation.y} by portal ${'$'}{source === PlayerDimensionChangeSource.Portal}, there ${'$'}{toDimension === nether}, in ${'$'}{player.dimension.id}`);
                    nether.getBlock({ x: 1, y: 70, z: 1 }).setType('glowstone');
                    say(`nether has ${'$'}{nether.getBlock({ x: 1, y: 70, z: 1 }).typeId}, ${'$'}{nether.getBlock({ x: 1, y: 200, z: 1 })}, ${'$'}{nether.getPlayers().map((p) => p.name)}`);
                    say(`end ${'$'}{world.getDimension('minecraft:the_end').getBlock({ x: 0, y: 64, z: 0 })}`);
                });
            """.trimIndent(),
        )

        plugins.healed(steve, 2f, "SelfHeal")
        plugins.healthChanged(steve, 18f, 20f)
        plugins.addedEffect(steve, "minecraft:speed", 1, 600)
        plugins.pickedUp(alex, listOf(PluginItem("minecraft:apple", 3)))
        plugins.sneaking(alex, started = true)
        plugins.sneaking(alex, started = false)
        plugins.playerJoined(3, "Sam", "")
        assertEquals(
            listOf(
                "Steve healed 2 by SelfHeal", "Steve health 18 to 20", "Steve got minecraft:speed 1 600 true", "Alex picked up 3 minecraft:apple true",
                "Alex sneaks", "Alex stands", "join Sam 3",
            ),
            told(),
        )

        assertFalse(plugins.changingDimension(steve, Dimension.OVERWORLD, Vec3(1f, -60f, 1f), Dimension.THE_END, Vec3(0.5f, 64f, 0.5f), "Portal"))
        assertTrue(plugins.changingDimension(steve, Dimension.OVERWORLD, Vec3(1f, -60f, 1f), Dimension.NETHER, Vec3(8f, 64f, 8f), "Portal"))
        steve.dimension = Dimension.NETHER
        plugins.startedBreaking(steve, BlockPos(2, 60, 2), "minecraft:netherrack", "Up", PluginItem("minecraft:wooden_pickaxe", 1))
        plugins.changedDimension(steve, Dimension.OVERWORLD, Vec3(1f, -60f, 1f), Dimension.NETHER, Vec3(8f, 64f, 8f), "Portal")
        assertEquals(
            listOf(
                "Steve hits minecraft:netherrack Up in minecraft:nether with minecraft:wooden_pickaxe",
                "Steve minecraft:overworld to minecraft:nether at 64 by portal true, there true, in minecraft:nether",
                "nether has minecraft:glowstone, undefined, Steve", "end undefined",
            ),
            told().takeLast(4),
        )
        assertEquals("minecraft:glowstone", server.nether[BlockPos(1, 70, 1)])
    }

    @Test
    fun `a player's flight component lets them fly or not, and changes how fast, and getComponent has nothing it doesn't know`() {
        val plugins = load(
            "flight" to """
                import { EntityComponentTypes, EntityFlightComponent, world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const flight = player.getComponent(EntityComponentTypes.Flight);
                    const said = [flight instanceof EntityFlightComponent, flight.typeId, flight.allowFlight, flight.isFlying, JSON.stringify(flight.getFlySpeed())];
                    flight.allowFlight = true;
                    flight.setFlySpeed({ horizontal: 0.1 });
                    said.push(flight.allowFlight, JSON.stringify(flight.getFlySpeed()));
                    flight.setFlySpeed({ horizontal: 0, vertical: 0 });
                    said.push(JSON.stringify(player.getComponent('flight').getFlySpeed()));
                    flight.resetFlySpeed();
                    said.push(JSON.stringify(flight.getFlySpeed()), caught(() => flight.setFlySpeed({ vertical: -1 })), caught(() => { flight.allowFlight = 'yes'; }));
                    said.push(player.getComponent('minecraft:breathable') === undefined, player.hasComponent('kore:flight'), player.getComponents().length);
                    world.sendMessage(said.join(' '));
                });
                world.beforeEvents.playerLeave.subscribe(({ player }) => {
                    player.getComponent(EntityComponentTypes.Flight).allowFlight = false;
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            "true kore:flight false false {\"horizontal\":0.05,\"vertical\":1} true {\"horizontal\":0.1,\"vertical\":1} " +
                "{\"horizontal\":0,\"vertical\":0} {\"horizontal\":0.05,\"vertical\":1} TypeError TypeError true true 5",
            told().single(),
        )
        assertEquals(true, steve.mayFly)
        steve.allowed = null
        plugins.playerLeaving(alex)
        assertEquals(false, alex.mayFly)
    }

    @Test
    fun `a player's health component reads and sets their health and the most they can have, and absorption gives golden hearts`() {
        val plugins = load(
            "hearts" to """
                import { EntityAbsorptionComponent, EntityAttributeComponent, EntityComponentTypes, EntityHealthComponent, world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const health = player.getComponent(EntityComponentTypes.Health);
                    if (player.name === 'Alex') return health.resetToMinValue();
                    const said = [health instanceof EntityHealthComponent, health instanceof EntityAttributeComponent, health.typeId, health.currentValue, health.defaultValue, health.effectiveMax, health.effectiveMin];
                    health.setMaxValue(40);
                    said.push(health.effectiveMax, health.defaultValue, health.currentValue);
                    health.resetToMaxValue();
                    said.push(health.currentValue, health.setCurrentValue(100), health.currentValue);
                    health.setMaxValue(10);
                    said.push(health.currentValue);
                    health.resetMaxValue();
                    said.push(health.effectiveMax, health.currentValue);
                    const absorption = player.getComponent('absorption');
                    absorption.setCurrentValue(8);
                    said.push(absorption instanceof EntityAbsorptionComponent, absorption.typeId, absorption.currentValue, absorption.effectiveMax);
                    absorption.resetToDefaultValue();
                    said.push(absorption.currentValue);
                    said.push(caught(() => health.setMaxValue(0)), caught(() => health.setMaxValue(2000)), caught(() => health.setCurrentValue('full')));
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )
        steve.boost = 4f

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            "true true minecraft:health 20 20 24 0 44 40 20 44 true 44 14 24 14 true kore:absorption 8 1024 0 " +
                "ArgumentOutOfBoundsError ArgumentOutOfBoundsError TypeError",
            told().single(),
        )
        assertEquals(20f, steve.baseMaxHealth)
        plugins.playerSpawned(alex, initial = true)
        assertTrue(alex.died, "none kills them")
    }

    @Test
    fun `a player's inventory and equipment hold full ItemStacks, with names, lore and properties, that plugins move about`() {
        val plugins = load(
            "inv" to """
                import { Container, ContainerSlot, EntityComponentTypes, EntityEquippableComponent, EntityInventoryComponent, EquipmentSlot, ItemStack, world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    if (player.name !== 'Steve') return;
                    const inventory = player.getComponent(EntityComponentTypes.Inventory);
                    const container = inventory.container;
                    const said = [inventory instanceof EntityInventoryComponent, container instanceof Container, inventory.inventorySize, container.size, container.emptySlotsCount, container.firstItem() ?? 'none'];
                    const sword = new ItemStack('diamond_sword', 5);
                    sword.nameTag = 'Biter';
                    sword.setLore(['Sharp', 'Old']);
                    sword.setDynamicProperty('kills', 3);
                    said.push(sword.amount, sword.maxAmount, sword.isStackable, sword.matches('diamond_sword'));
                    container.setItem(0, sword);
                    const back = container.getItem(0);
                    said.push(back.typeId, back.nameTag, back.getLore().join('/'), back.getDynamicProperty('kills'), back !== sword);
                    // A stack holds no more than its item's most: 16 pearls, so three go in, to fill two slots and part of another.
                    const pearls = new ItemStack('ender_pearl', 40);
                    container.addItem(pearls);
                    container.addItem(pearls);
                    pearls.amount = 8;
                    said.push(container.addItem(pearls) === undefined, container.getItem(1).amount, container.getItem(2).amount, container.getItem(3).amount, container.emptySlotsCount);
                    said.push(container.find(new ItemStack('ender_pearl')), container.findLast(new ItemStack('ender_pearl')), container.contains(new ItemStack('ender_pearl', 16)), container.firstEmptySlot());
                    container.moveItem(3, 10, container);
                    said.push(container.getItem(3) === undefined, container.getItem(10).amount);
                    container.swapItems(0, 10, container);
                    said.push(container.getItem(0).typeId, container.getItem(10).nameTag);
                    const theirs = world.getAllPlayers().find((other) => other.name === 'Alex').getComponent('inventory').container;
                    said.push(container.transferItem(0, theirs) === undefined, container.getItem(0) === undefined, theirs.getItem(0).amount);
                    const slot = container.getSlot(10);
                    slot.nameTag = 'Gnasher';
                    slot.setLore(['New']);
                    said.push(slot instanceof ContainerSlot, slot.typeId, slot.amount, container.getItem(10).nameTag, container.getItem(10).getLore().join('/'));
                    said.push(caught(() => container.getItem(36)), caught(() => container.setItem(0, 'dirt')), caught(() => new ItemStack('moon_rock')), caught(() => { container.getSlot(5).amount = 2; }));
                    const gear = player.getComponent(EntityComponentTypes.Equippable);
                    said.push(gear instanceof EntityEquippableComponent, gear.setEquipment(EquipmentSlot.Feet, new ItemStack('iron_boots')), gear.setEquipment(EquipmentSlot.Feet, new ItemStack('stick')));
                    said.push(gear.getEquipment(EquipmentSlot.Feet).typeId, gear.getEquipment(EquipmentSlot.Head) === undefined, gear.totalArmor, gear.totalToughness);
                    gear.getEquipmentSlot(EquipmentSlot.Feet).setItem(undefined);
                    said.push(gear.getEquipment('Feet') === undefined, caught(() => gear.getEquipment('Hat')));
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            "true true 36 36 36 none 1 1 false true minecraft:diamond_sword Biter Sharp/Old 3 true true 16 16 8 32 1 3 true 4 true 8 " +
                "minecraft:ender_pearl Biter true true 8 true minecraft:diamond_sword 1 Gnasher New " +
                "ArgumentOutOfBoundsError TypeError TypeError Error true true false minecraft:iron_boots true 2 1 true TypeError",
            told().single(),
        )
        val kept = steve.items[10]!!
        assertEquals(listOf("minecraft:diamond_sword", "Gnasher", "New"), listOf(kept.typeId, kept.nameTag, kept.lore.single()))
        assertEquals(mapOf("inv" to mapOf("kills" to JsonPrimitive(3.0))), kept.properties)
        assertEquals("minecraft:ender_pearl", alex.items[0]?.typeId)
    }

    @Test
    fun `plugins keep dynamic properties on the world, players and items, each plugin its own`() {
        val plugins = load(
            "keeper" to """
                import { world } from '@kore-bds/core';
                const caught = (attempt) => { try { attempt(); return 'none'; } catch (e) { return e.constructor.name; } };
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    world.setDynamicProperty('opened', true);
                    world.setDynamicProperties({ visits: 2, motto: 'hi', spawn: { x: 1, y: 2, z: 3 } });
                    player.setDynamicProperty('home', { x: 4.5, y: 64, z: -2 });
                    player.setDynamicProperty('coins', 10);
                    player.setDynamicProperty('coins', undefined);
                    const said = [world.getDynamicProperty('opened'), world.getDynamicProperty('visits'), JSON.stringify(world.getDynamicProperty('spawn')), world.getDynamicPropertyIds().join(','),
                        world.getDynamicPropertyTotalByteCount(), JSON.stringify(player.getDynamicProperty('home')), player.getDynamicProperty('coins') === undefined, player.getDynamicPropertyIds().join(',')];
                    said.push(caught(() => world.setDynamicProperty('', 1)), caught(() => world.setDynamicProperty('x', null)), caught(() => world.setDynamicProperty('x', NaN)),
                        caught(() => world.setDynamicProperty('x', 'a'.repeat(32768))));
                    world.sendMessage(said.join(' '));
                });
                world.afterEvents.itemUse.subscribe(({ itemStack }) => world.sendMessage(`keeper sees ${'$'}{itemStack.getDynamicPropertyIds().join(',')} ${'$'}{itemStack.getDynamicProperty('owner')}`));
            """.trimIndent(),
            "snoop" to """
                import { world } from '@kore-bds/core';
                world.afterEvents.playerSpawn.subscribe(({ player }) => world.sendMessage(`snoop sees ${'$'}{world.getDynamicPropertyIds().length} ${'$'}{player.getDynamicPropertyIds().length}`));
                world.afterEvents.itemUse.subscribe(({ itemStack }) => world.sendMessage(`snoop sees ${'$'}{itemStack.getDynamicPropertyIds().join(',')}`));
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            listOf(
                "true 2 {\"x\":1,\"y\":2,\"z\":3} opened,visits,motto,spawn 67 {\"x\":4.5,\"y\":64,\"z\":-2} true home TypeError TypeError TypeError ArgumentOutOfBoundsError",
                "snoop sees 0 0",
            ),
            told(),
        )
        assertEquals(listOf("opened", "visits", "motto", "spawn"), server.dynamicProperties["keeper"].keys.toList())
        assertEquals(setOf("keeper"), steve.dynamicProperties.plugins)

        val owned = mapOf("keeper" to mapOf("owner" to JsonPrimitive("Steve")), "other" to mapOf("secret" to JsonPrimitive(1.0)))
        plugins.usedItem(steve, PluginItem("minecraft:apple", 1, properties = owned))
        assertEquals(listOf("keeper sees owner Steve", "snoop sees "), told().takeLast(2))
    }

    @Test
    fun `forms show players buttons, a yes or no, or fields, and their promises give what the player answered`() {
        val plugins = load(
            "forms" to """
                import { world } from '@kore-bds/core';
                import { ActionFormData, MessageFormData, ModalFormData } from '@kore-bds/ui';
                world.afterEvents.playerSpawn.subscribe(async ({ player }) => {
                    const action = await new ActionFormData().title('Warps').body({ translate: 'kore.where' }).header('Worlds')
                        .button('Spawn').divider().button('Arena', 'textures/items/diamond_sword').button('Web', 'https://example.com/a.png').show(player);
                    world.sendMessage(`action ${'$'}{action.canceled} ${'$'}{action.selection}`);
                    const message = await new MessageFormData().title('Sure?').body('Really').button1('Yes').button2('No').show(player);
                    world.sendMessage(`message ${'$'}{message.selection}`);
                    const modal = await new ModalFormData().title('Settings').label('Pick')
                        .textField('Name', 'Steve', { defaultValue: 'Alex' }).toggle('PvP', { defaultValue: true })
                        .slider('Volume', 0, 10, { valueStep: 2, defaultValue: 4 }).dropdown('Colour', ['Red', 'Blue'], { defaultValueIndex: 1 })
                        .submitButton('Save').show(player);
                    world.sendMessage(`modal ${'$'}{JSON.stringify(modal.formValues.map((value) => value ?? null))}`);
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)
        val (action, answerAction) = steve.forms.single()
        assertEquals(
            """{"type":"form","title":"Warps","content":{"rawtext":[{"translate":"kore.where"}]},"elements":[{"type":"header","text":"Worlds"},""" +
                """{"type":"button","text":"Spawn"},{"type":"divider","text":""},{"type":"button","text":"Arena","image":{"type":"path","data":"textures/items/diamond_sword"}},""" +
                """{"type":"button","text":"Web","image":{"type":"url","data":"https://example.com/a.png"}}]}""",
            action,
        )
        answerAction(FormAnswer.Answered("1"))
        assertEquals(
            """{"type":"modal","title":"Sure?","content":"Really","button1":"Yes","button2":"No"}""",
            steve.forms[1].first,
        )
        steve.forms[1].second(FormAnswer.Answered("false"))
        assertEquals(
            """{"type":"custom_form","title":"Settings","content":[{"type":"label","text":"Pick"},{"type":"input","text":"Name","placeholder":"Steve","default":"Alex"},""" +
                """{"type":"toggle","text":"PvP","default":true},{"type":"slider","text":"Volume","min":0,"max":10,"step":2,"default":4},""" +
                """{"type":"dropdown","text":"Colour","options":["Red","Blue"],"default":1}],"submit":"Save"}""",
            steve.forms[2].first,
        )
        steve.forms[2].second(FormAnswer.Answered("""[null,"Herobrine",false,6,0]"""))

        assertEquals(listOf("action false 1", "message 1", """modal [null,"Herobrine",false,6,0]"""), told())
    }

    @Test
    fun `a form closed or not shown resolves as canceled, and one that won't be answered rejects with why`() {
        val plugins = load(
            "forms" to """
                import { world } from '@kore-bds/core';
                import { ActionFormData, FormRejectError, ModalFormData, uiManager } from '@kore-bds/ui';
                const say = (response) => world.sendMessage(`${'$'}{response.canceled} ${'$'}{response.cancelationReason} ${'$'}{response.selection ?? response.formValues}`);
                const failed = (error) => world.sendMessage(`${'$'}{error instanceof FormRejectError} ${'$'}{error.reason}`);
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    for (let shown = 0; shown < 4; shown++) new ActionFormData().button('Go').show(player).then(say, failed);
                    new ModalFormData().toggle('On').show(player).then(say, failed);
                    new ActionFormData().button('Go').show(player).then(say, failed);
                    uiManager.closeAllForms(player);
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)
        steve.forms[0].second(FormAnswer.Cancelled(busy = true))
        steve.forms[1].second(FormAnswer.Cancelled(busy = false))
        steve.forms[2].second(FormAnswer.Answered("null"))
        steve.forms[3].second(FormAnswer.Answered("7"))
        steve.forms[4].second(FormAnswer.Answered("[3]"))
        steve.forms[5].second(FormAnswer.Rejected(FormAnswer.PLAYER_QUIT))
        // What's settled already stays as it was.
        steve.forms[0].second(FormAnswer.Answered("0"))

        assertEquals(1, steve.formsClosed)
        assertEquals(
            listOf(
                "true UserBusy undefined", "true UserClosed undefined", "true UserClosed undefined",
                "true MalformedResponse", "true MalformedResponse", "true PlayerQuit",
            ),
            told(),
        )
    }

    @Test
    fun `a form that can't be made throws as it's built, and a form's answer reaches no plugin that's been reloaded`() {
        val plugins = load(
            "forms" to """
                import { world } from '@kore-bds/core';
                import { ActionFormData, ModalFormData } from '@kore-bds/ui';
                const tries = [
                    () => new ModalFormData().slider('Volume', 10, 0),
                    () => new ModalFormData().slider('Volume', 0, 10, { valueStep: 0 }),
                    () => new ModalFormData().dropdown('Colour', 'Red'),
                    () => new ModalFormData().toggle('On', { defaultValue: 'yes' }),
                    () => new ActionFormData().button(7),
                    () => new ActionFormData().show({ id: '1' }),
                ];
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    world.sendMessage(tries.map((attempt) => { try { attempt(); return 'made'; } catch (e) { return e.name; } }).join(' '));
                    new ActionFormData().button('Go').show(player).then(() => world.sendMessage('answered'));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)
        plugins.reload(null)
        steve.forms.single().second(FormAnswer.Answered("0"))

        assertEquals(listOf("RangeError RangeError TypeError TypeError TypeError TypeError"), told())
    }

    @Test
    fun `plugins make virtual containers, fill them, show them to players and close them`() {
        val plugins = load(
            "shop" to """
                import { ItemStack, PropertyOutOfBoundsError, VirtualContainer, VirtualContainerOpenError, world } from '@kore-bds/core';
                const say = (text) => world.sendMessage(String(text));
                world.afterEvents.playerSpawn.subscribe(({ player }) => {
                    const shop = world.virtualContainerManager.create({ size: 27, title: 'Shop' });
                    say(`${'$'}{shop instanceof VirtualContainer} ${'$'}{shop.title} ${'$'}{shop.size} ${'$'}{shop.isValid}`);
                    shop.setItem(4, new ItemStack('minecraft:apple', 3));
                    say(shop.addItem(new ItemStack('minecraft:diamond_sword')) ?? 'all in');
                    say(`${'$'}{shop.getItem(4).amount} ${'$'}{shop.firstEmptySlot()} ${'$'}{shop.emptySlotsCount}`);
                    shop.open(player);
                    say(shop.getViewers().map((viewer) => viewer.name).join());
                    say(shop.close());
                    for (const options of [{ size: 0 }, { size: 55 }, { size: 2.5 }, { size: 9, title: 'x'.repeat(257) }]) {
                        try { world.virtualContainerManager.create(options); } catch (e) { say(e instanceof PropertyOutOfBoundsError); }
                    }
                    const full = world.virtualContainerManager.create({ size: 9 });
                    globalThis.full = full;
                    try { full.open(player); } catch (e) { say(`${'$'}{e instanceof VirtualContainerOpenError} ${'$'}{e.reason}`); }
                });
                world.afterEvents.virtualContainerClose.subscribe(({ player, container, items, reason }) =>
                    say(`closed ${'$'}{player.name} ${'$'}{container.title} ${'$'}{items[4].typeId} ${'$'}{items[1]} ${'$'}{reason}`));
            """.trimIndent(),
        )
        server.onCreate = { if (it.size == 9) it.refusal = "PlayerSleeping" }

        plugins.playerSpawned(steve, initial = true)

        val shop = server.virtuals.first()
        assertEquals("Shop", shop.title)
        assertEquals("minecraft:diamond_sword", shop.items[0]?.typeId)
        assertEquals(
            listOf(
                "true Shop 27 true", "all in", "3 1 25", "Steve", "closed Steve Shop minecraft:apple undefined ServerClosed", "1",
                "true", "true", "true", "true", "true PlayerSleeping",
            ),
            told(),
        )
    }

    @Test
    fun `players changing a virtual container are heard of by the plugin that made it, which can stop them`() {
        val plugins = load(
            "menu" to """
                import { world } from '@kore-bds/core';
                const say = (text) => world.sendMessage(String(text));
                let menu, other;
                world.afterEvents.playerSpawn.subscribe(() => {
                    menu = world.virtualContainerManager.create({ size: 9, title: 'Menu' });
                    other = world.virtualContainerManager.create({ size: 9, title: 'Other' });
                    world.beforeEvents.virtualContainerItemChange.subscribe((event) => {
                        try { event.container.setItem(0, undefined); } catch (e) { say('locked'); }
                        event.cancel = event.slot === 0;
                    }, { containers: [menu] });
                    world.afterEvents.virtualContainerItemChange.subscribe(({ player, container, slot, beforeItemStack, itemStack }) =>
                        say(`${'$'}{player.name} ${'$'}{container === menu} ${'$'}{slot} ${'$'}{beforeItemStack?.typeId} ${'$'}{itemStack?.amount}`));
                });
            """.trimIndent(),
            "nosy" to """
                import { world } from '@kore-bds/core';
                world.afterEvents.virtualContainerItemChange.subscribe(() => world.sendMessage('nosy'));
            """.trimIndent(),
        )
        plugins.playerSpawned(steve, initial = true)
        val (menu, other) = server.virtuals
        val apple = PluginItem("minecraft:apple", 2)

        assertEquals(false, menu.listener.changing(steve, 0, null, apple))
        assertEquals(true, menu.listener.changing(steve, 3, null, apple))
        assertEquals(true, other.listener.changing(steve, 0, null, apple))
        menu.listener.changed(steve, 3, apple, null)
        other.listener.changed(steve, 5, null, apple)

        assertEquals(listOf("locked", "locked", "Steve true 3 minecraft:apple undefined", "Steve false 5 undefined 2"), told())
    }

    @Test
    fun `a plugin's virtual containers close for good as it's reloaded`() {
        val plugins = load(
            "shop" to """
                import { world } from '@kore-bds/core';
                world.afterEvents.playerSpawn.subscribe(() => world.virtualContainerManager.create({ size: 9 }));
            """.trimIndent(),
        )
        plugins.playerSpawned(steve, initial = true)

        plugins.reload(null)

        assertEquals(listOf(true), server.virtuals.map { it.discarded })
    }

    @Test
    fun `plugins import the game's identifiers from vanilla-data, and look up what the server has by Script API's registries`() {
        val plugins = load(
            "types" to """
                import { BiomeType, BiomeTypes, BlockTypes, DimensionTypes, EffectTypes, EnchantmentTypes, EntityTypes, ItemType, ItemTypes, world } from '@kore-bds/core';
                import { MinecraftBiomeTypes, MinecraftEntityTypes, MinecraftItemTypes } from '@kore-bds/vanilla-data';
                world.afterEvents.playerSpawn.subscribe(() => {
                    const plains = BiomeTypes.get(MinecraftBiomeTypes.Plains);
                    const said = [MinecraftBiomeTypes.Plains, MinecraftItemTypes.MusicDisc11, MinecraftEntityTypes.Cow, Object.isFrozen(MinecraftItemTypes)];
                    said.push(plains instanceof BiomeType, plains.id, plains.getTags().join('/'), plains.hasTags(['plains', 'overworld']), plains.hasTags(['warm']), BiomeTypes.get('plains') === plains);
                    said.push(BiomeTypes.getAll().map((biome) => biome.id).join('/'), BlockTypes.get('stone')?.id, BlockTypes.get('moon_rock') === undefined, BlockTypes.getAll().length);
                    said.push(ItemTypes.get(MinecraftItemTypes.DiamondSword) instanceof ItemType, ItemTypes.get(MinecraftItemTypes.Stick) === undefined, EntityTypes.get('cow')?.id);
                    said.push(EffectTypes.get('speed')?.getName(), EnchantmentTypes.get('sharpness')?.maxLevel, DimensionTypes.getAll().map((dimension) => dimension.typeId).join('/'));
                    world.sendMessage(said.join(' '));
                });
            """.trimIndent(),
        )

        plugins.playerSpawned(steve, initial = true)

        assertEquals(
            "minecraft:plains minecraft:music_disc_11 minecraft:cow true true minecraft:plains overworld/plains true false true " +
                "minecraft:plains/minecraft:desert minecraft:stone true 2 true true minecraft:cow minecraft:speed 5 " +
                "minecraft:overworld/minecraft:nether/minecraft:the_end",
            told().single(),
        )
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
