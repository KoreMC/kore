package org.koremc

import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.cloudburstmc.nbt.NbtMap
import org.koremc.auth.MultiplayerTokenVerifier
import org.koremc.auth.TestAuthority
import org.koremc.auth.ecKeyPair
import org.koremc.command.Commands
import org.koremc.command.Allowlist
import org.koremc.command.Backup
import org.koremc.command.ConsoleSource
import org.koremc.command.Operators
import org.koremc.command.english
import org.koremc.protocol.BatchCodec
import org.koremc.protocol.BlockDefinitions
import org.koremc.protocol.CommandMessage
import org.koremc.protocol.CommandPermission
import org.koremc.protocol.CommandParameter
import org.koremc.protocol.Disconnect
import org.koremc.protocol.Difficulty
import org.koremc.protocol.GameMode
import org.koremc.protocol.GameRulesChanged
import org.koremc.protocol.LevelEvent
import org.koremc.protocol.MobEffect
import org.koremc.protocol.MovePlayer
import org.koremc.protocol.PlaySound
import org.koremc.protocol.SetDifficulty
import org.koremc.protocol.SetSpawnPosition
import org.koremc.protocol.SetTitle
import org.koremc.protocol.SpawnParticleEffect
import org.koremc.protocol.StopSound
import org.koremc.protocol.SetTime
import org.koremc.protocol.SetPlayerGameType
import org.koremc.protocol.Text
import org.koremc.protocol.UpdatePlayerGameType
import org.koremc.protocol.clientDataToken
import org.koremc.protocol.connectionRequest
import org.koremc.protocol.encode
import org.koremc.protocol.loginPacket
import org.koremc.protocol.readList
import org.koremc.protocol.readString
import org.koremc.protocol.readVarUInt
import org.koremc.protocol.tokenAuthentication
import org.koremc.protocol.writeString
import org.koremc.protocol.writeUuid
import org.koremc.protocol.writeVarInt
import org.koremc.protocol.writeVarUInt
import org.koremc.protocol.writeVarULong
import org.koremc.registry.AIR
import org.koremc.registry.BlockPalette
import org.koremc.registry.BlockState
import org.koremc.registry.CreativeCategory
import org.koremc.registry.CreativeGroup
import org.koremc.registry.CreativeInventory
import org.koremc.registry.CreativeItem
import org.koremc.registry.Cost
import org.koremc.registry.Enchantment
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.Enchantments
import org.koremc.registry.ItemDefinition
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.ItemVersion
import org.koremc.registry.damage
import org.koremc.registry.enchantments
import org.koremc.world.ArrowShot
import org.koremc.world.BlockPos
import org.koremc.world.Drops
import org.koremc.world.FlatWorld
import org.koremc.world.MobKind
import org.koremc.world.Mob
import org.koremc.world.ProjectileKind
import org.koremc.world.Vec3
import org.koremc.world.tickProjectiles
import java.security.interfaces.ECPublicKey
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.koremc.command.CommandResult
import org.koremc.inventory.SlotStack
import org.koremc.plugin.CommandAnswer
import org.koremc.plugin.CommandRegistry
import org.koremc.plugin.PluginCommand
import org.koremc.plugin.PluginControl
import org.koremc.plugin.PluginException
import org.koremc.plugin.PluginManifest
import org.koremc.plugin.Reload
import org.koremc.plugin.playerRef
import org.koremc.protocol.CommandPermission.ADMIN
import org.koremc.protocol.CommandPermission.ANY
import org.koremc.protocol.CommandPermission.OWNER
import org.koremc.world.PrimedTnt
import org.koremc.world.CartKind
import org.koremc.world.Display
import org.koremc.world.DisplaySlot
import org.koremc.world.Participant
import org.koremc.command.TAG_NAMES
import org.koremc.protocol.UpdateSoftEnumPacket
import org.koremc.protocol.ProtocolEnums
import org.koremc.protocol.ScoreEntry
import org.koremc.protocol.SetScore

private const val PROTOCOL = 2259

// Packet IDs, for telling apart what a client got.
private const val DISCONNECT = 5
private const val MOVE_PLAYER = 19
private const val INVENTORY_SLOT = 50
private const val AVAILABLE_COMMANDS = 76
private const val COMMAND_OUTPUT = 79
private const val UPDATE_ABILITIES = 187
private const val UPDATE_BLOCK = 21

/** The input flag set on the tick after the client moved its player where a teleport put them. */
private const val HANDLED_TELEPORT = 37

class CommandsTest {
    private val authority = TestAuthority()
    private val authenticator = LoginAuthenticator(MultiplayerTokenVerifier(keys = { authority.keys }), onlineMode = true)
    // Tests here move players far in one input to get them where they're wanted: the movement check is tested on its own.
    private var config = ServerConfig(protocol = PROTOCOL, viewDistance = 8, gameMode = GameMode.SURVIVAL, movementChecks = MovementChecks(reach = false, flying = false, vehicles = false))

    private val stone = BlockState("minecraft:stone", NbtMap.EMPTY, version = 18168865)
    private val palette = BlockPalette(listOf(BlockState(AIR, NbtMap.EMPTY, version = 18168865), stone))
    private val world = FlatWorld(palette, listOf(stone))

    private val diamond = ItemDefinition("minecraft:diamond", 304, componentBased = false, ItemVersion.NONE)
    private val sword = ItemDefinition("minecraft:diamond_sword", 307, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 1561, enchantCategories = setOf("sharp_weapon"))
    private val stoneItem = ItemDefinition("minecraft:stone", 1, componentBased = false, ItemVersion.NONE)
    private val items = listOf(
        ItemDefinition(AIR, -158, componentBased = false, ItemVersion.NONE), diamond, sword, stoneItem,
        ItemDefinition("minecraft:chest_minecart", 400, componentBased = false, ItemVersion.NONE),
        ItemDefinition("minecraft:oak_boat", 401, componentBased = false, ItemVersion.NONE),
        ItemDefinition("minecraft:barrier", -161, componentBased = false, ItemVersion.NONE),
        ItemDefinition("minecraft:wall_sign", -192, componentBased = false, ItemVersion.NONE),
    )
    private val creative = CreativeInventory(
        listOf(CreativeGroup(CreativeCategory.CONSTRUCTION, "", icon = null)),
        listOf(CreativeItem(ItemStack(stoneItem, block = stone), group = 0), CreativeItem(ItemStack(diamond), group = 0), CreativeItem(ItemStack(sword), group = 0)),
    )
    private val enchantments = Enchantments(
        listOf(
            Enchantment(9, "sharpness", 5, Cost(11, -10), Cost(11, 10), 10, treasure = false, curse = false, setOf("smite"), { "sharp_weapon" in it.enchantCategories }),
            Enchantment(10, "smite", 5, Cost(8, -3), Cost(8, 17), 5, treasure = false, curse = false, setOf("sharpness"), { "sharp_weapon" in it.enchantCategories }),
        ),
    )
    private val game = GameData(
        world, emptyList(), BlockDefinitions(emptyList()), creative, emptyMap(), Drops(items, creative, palette), ItemStacks(items, creative, palette),
        enchantments = enchantments,
    )

    private val permissions = createTempDirectory("kore-commands").resolve("permissions.json")
    private val operators = Operators(permissions)
    private var stopped = false
    private var allowlist = Allowlist()
    private var backup: Backup = Backup.NONE
    private val commands by lazy {
        Commands(config, game, { clients.map { it.session } }, operators, shutDown = { stopped = true }, plugins = plugins, allowlist = allowlist, backup = backup)
    }
    private val console = ConsoleSource(Vec3(0f, 0f, 0f))

    /** The plugins `/about` and `/reload` see, which a test sets before its first command. */
    private var plugins: PluginControl = PluginControl.NONE

    /** Two plugins, the second failing to reload, which keeps it as it was, and what each reload asked for. */
    private inner class TwoPlugins : PluginControl {
        val asked = mutableListOf<String?>()
        override val manifests = listOf(
            PluginManifest("lobby-tools", "Lobby Tools", "Keeps the lobby tidy", "1.2.0", "index.ts", listOf("Ana", "Ben")),
            PluginManifest("timer", "Timer", "", "0.0.0", "index.ts", emptyList()),
        )

        override fun reload(id: String?): List<Reload> {
            asked += id
            if (id == "nope") throw PluginException("There's no plugin called \"nope\" in plugins")
            return listOf(
                Reload("lobby-tools", "Lobby Tools", "1.2.0", Reload.Outcome.RELOADED),
                Reload("timer", "Timer", "0.0.0", Reload.Outcome.FAILED, "index.ts: Unexpected token (3:1)"),
                Reload("fresh", "Fresh", "0.1.0", Reload.Outcome.LOADED),
                Reload("old", "Old", "2.0.0", Reload.Outcome.STOPPED, "its folder is gone"),
            ).filter { id == null || id == "all" || it.id == id }
        }
    }

    private val clients = mutableListOf<Client>()

    /** One player's client, with its own session on the shared server. */
    private inner class Client(val entityId: Long, val name: String, val xuid: String, keepJoining: Boolean = false) {
        private val key = ecKeyPair()
        private val batches = BatchCodec()
        private val sent = mutableListOf<ByteArray>()
        val session: Session = Session(
            config, game, networkId = "network-$entityId", entityId, key.public as ECPublicKey, authenticator,
            everyone = { clients.map { it.session } },
            schedule = { _, _ -> },
            commands = commands,
        ) { sent += it }

        init {
            clients += this
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(193).writeInt(PROTOCOL)))
            batches.enableCompression(256)
            val token = authority.multiplayerToken(key.public as ECPublicKey, xuid = xuid, displayName = name)
            sends(loginPacket(PROTOCOL, connectionRequest(tokenAuthentication(token), clientDataToken(key.private))))
            sends(packResponse(2, "downloadingfinished"))
            sends(packResponse(3, "resourcepackstackfinished"))
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(69).writeVarInt(2).writeByte(2)))
            sent.clear()
            // What the player hears once they're in the game, which a test can keep.
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(113).writeVarULong(entityId)))
            if (!keepJoining) sent.clear()
        }

        fun sends(packet: ByteArray) = session.receive(batches.encode(listOf(packet)))

        /** Types [command] in the chat. */
        fun runs(command: String) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(77).writeString(command)
                    .writeString("player").writeUuid(ORIGIN).writeString("").writeLongLE(0) // Where it came from
                    .writeBoolean(false).writeString("52"), // Not internal, and the command version
            ),
        )

        /** Every packet the client got since the last look. */
        fun received(): List<ByteArray> = sent.flatMap { batches.decode(it) }.also { sent.clear() }

        /** What the last command the player ran came to, from the packets they got since the last look. */
        fun output(): List<CommandMessage> = outputOf(received())

        /** Moves the player's eyes to [position], with the input flags numbered in [inputs]. */
        fun moves(position: Vec3, inputs: List<Int> = emptyList()) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer()
                    .writeVarUInt(144)
                    .writeFloatLE(0f).writeFloatLE(0f).writeFloatLE(position.x).writeFloatLE(position.y).writeFloatLE(position.z)
                    .writeZero(8).writeFloatLE(0f)
                    .writeVarUInt(inputs.size).apply { inputs.forEach { writeVarInt(it) } }
                    .writeVarUInt(1).writeVarUInt(0).writeVarInt(1).writeZero(8)
                    .writeVarULong(100).writeZero(12).writeZero(5).writeZero(28),
            ),
        )

        private fun packResponse(tag: Int, name: String) =
            ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(8).writeVarUInt(tag).writeString(name))
    }

    private fun steveAndAlex(steveIsOperator: Boolean = true): Pair<Client, Client> {
        if (steveIsOperator) operators.add("Steve", "1111")
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.received()
        return steve to alex
    }

    @Test
    fun `an operator changes their own game mode, and everyone hears of it`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/gamemode c")
        val received = steve.received()
        assertEquals(listOf(CommandMessage("commands.gamemode.success.self", true, listOf("%gameMode.creative"))), outputOf(received))
        assertTrue(received.any { it.contentEquals(SetPlayerGameType(GameMode.CREATIVE).encode()) })
        assertTrue(received.any { idOf(it) == UPDATE_ABILITIES })
        assertEquals(GameMode.CREATIVE, steve.session.gameMode)
        assertTrue(alex.received().any { it.contentEquals(UpdatePlayerGameType(GameMode.CREATIVE, 1).encode()) })
    }

    @Test
    fun `a game mode by number, and for someone else, who hears theirs changed`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/gamemode 1 Alex")
        assertEquals(listOf(CommandMessage("commands.gamemode.success.other", true, listOf("%gameMode.creative", "Alex"))), steve.output())
        val heard = Text(Text.TRANSLATION, "%gameMode.changed", parameters = listOf("%gameMode.creative"), needsTranslation = true).encode()
        assertTrue(alex.received().any { it.contentEquals(heard) })
        assertEquals(GameMode.CREATIVE, alex.session.gameMode)

        steve.runs("/gamemode 3")
        assertEquals(listOf(CommandMessage("commands.gamemode.fail.invalid", false, listOf("3"))), steve.output())
        // The default is the world's.
        steve.runs("/gamemode d @a")
        assertEquals(GameMode.SURVIVAL, alex.session.gameMode)
    }

    @Test
    fun `a player who isn't an operator can't run an operator's command, as though it didn't exist`() {
        val (_, alex) = steveAndAlex()

        alex.runs("/gamemode c")
        assertEquals(listOf(CommandMessage("commands.generic.unknown", false, listOf("gamemode"))), alex.output())
        assertEquals(GameMode.SURVIVAL, alex.session.gameMode)
    }

    @Test
    fun `tag adds, removes and lists the tags of players and mobs, which selectors pick them out by`() {
        val (steve, alex) = steveAndAlex()
        val cow = world.addMob(Mob(world.newEntityId(), MobKind.COW, Vec3(5.5f, -63f, 5.5f), 0f))

        steve.runs("/tag Alex add red")
        assertEquals(listOf(CommandMessage("commands.tag.add.success.single", true, listOf("red", "Alex"))), steve.output())
        steve.runs("/tag Alex add red")
        assertEquals(listOf(CommandMessage("commands.tag.add.failed", false)), steve.output())
        steve.runs("/tag @e add blue")
        assertEquals(listOf(CommandMessage("commands.tag.add.success.multiple", true, listOf("blue", "3"))), steve.output())
        assertEquals(setOf("blue"), cow.tags)

        steve.runs("/tag @e[tag=red] list")
        assertEquals(listOf(CommandMessage("commands.tag.list.single.success", true, listOf("Alex", "2", "red, blue"))), steve.output())
        steve.runs("/testfor @e[tag=!red]")
        assertEquals(listOf(CommandMessage("commands.testfor.success", true, listOf("Steve, Cow"))), steve.output())
        steve.runs("/tag @e[type=cow] remove blue")
        assertEquals(listOf(CommandMessage("commands.tag.remove.success.single", true, listOf("blue", "Cow"))), steve.output())
        steve.runs("/testfor @e[tag=]")
        assertEquals(listOf(CommandMessage("commands.testfor.success", true, listOf("Cow"))), steve.output(), "no tags")
        steve.runs("/tag Steve remove red")
        assertEquals(listOf(CommandMessage("commands.tag.remove.failed", false)), steve.output())
        steve.runs("/tag @a list")
        assertEquals(listOf(CommandMessage("commands.tag.list.multiple.success", true, listOf("2", "3", "blue, red, blue"))), steve.output())
        alex.received()
    }

    @Test
    fun `execute runs a command as and at each entity it picks, from where it puts it`() {
        val (steve, alex) = steveAndAlex()
        alex.moves(Vec3(20.5f, -63 + 1.62f, 3.5f))

        // As each player, a command that takes no player is for them.
        commands.run(console, "execute as @a run gamemode c")
        assertEquals(listOf(GameMode.CREATIVE, GameMode.CREATIVE), listOf(steve.session.gameMode, alex.session.gameMode))
        // At Alex, ~ is where Alex is.
        steve.runs("/execute at Alex run setblock ~ ~ ~ stone")
        assertEquals(listOf(CommandMessage("commands.setblock.success", true)), steve.output())
        assertEquals(stone, world.stateAt(BlockPos(20, -63, 3)))
        // As Alex, @s is Alex, but the position stays the runner's.
        steve.runs("/execute as Alex run tp @s ~ ~5 ~")
        assertNear(Vec3(steve.session.feet.x, -58f, steve.session.feet.z), alex.session.feet)
        steve.runs("/execute positioned 10 -60 10 align xz positioned ~2 ~ ~ run setblock ~ ~ ~ stone")
        assertEquals(stone, world.stateAt(BlockPos(12, -60, 10)))
        steve.runs("/execute positioned as Alex anchored eyes run tp Steve ~ ~ ~")
        assertNear(Vec3(alex.session.feet.x, alex.session.feet.y + 1.52f, alex.session.feet.z), steve.session.feet)
        steve.runs("/execute align xx run say x")
        assertEquals(listOf(CommandMessage("commands.execute.align.invalidInput", false)), steve.output())
        alex.received()
    }

    @Test
    fun `execute's tests stop the chain or let it go on, and alone say whether they passed`() {
        val (steve, alex) = steveAndAlex()
        steve.runs("/tag Alex add red")
        steve.output()

        steve.runs("/execute if entity @a[tag=red]")
        assertEquals(listOf(CommandMessage("commands.execute.trueCondition", true)), steve.output())
        steve.runs("/execute unless entity @a[tag=red]")
        assertEquals(listOf(CommandMessage("commands.execute.falseCondition", false, listOf("unless", "entity"))), steve.output())
        steve.runs("/execute if block 0 -64 0 stone run setblock 0 -60 0 stone")
        assertEquals(listOf(CommandMessage("commands.setblock.success", true)), steve.output())
        steve.runs("/execute if block 0 -60 1 stone run setblock 0 -59 0 stone")
        assertEquals(listOf(CommandMessage("commands.execute.falseCondition", false, listOf("if", "block"))), steve.output())
        steve.runs("/execute if blocks 0 -64 0 1 -64 0 5 -64 5 all")
        assertEquals(listOf(CommandMessage("commands.execute.trueConditionWithCount", true, listOf("2"))), steve.output())

        steve.runs("/scoreboard objectives add points dummy")
        steve.runs("/scoreboard players set Alex points 4")
        steve.runs("/scoreboard players set Steve points 9")
        steve.output()
        steve.runs("/execute if score Alex points matches 1..5")
        assertEquals(listOf(CommandMessage("commands.execute.trueCondition", true)), steve.output())
        steve.runs("/execute if score Alex points > Steve points")
        assertEquals(listOf(CommandMessage("commands.execute.falseCondition", false, listOf("if", "score"))), steve.output())
        steve.runs("/execute as @a if score @s points matches 9.. run tag @s add winner")
        assertEquals(setOf("winner"), steve.session.tags)
        assertFalse("winner" in alex.session.tags)
        steve.runs("/execute if score Alex nothing matches 1")
        assertEquals(
            listOf(CommandMessage("commands.execute.ifUnlessScore.objectiveNotFound", false, listOf("nothing")), CommandMessage("commands.execute.falseCondition", false, listOf("if", "score"))),
            steve.output(),
        )
        alex.received()
    }

    @Test
    fun `players' clients get execute's chained subcommands, as BDS sends them, so they complete the chain`() {
        val available = commands.map.availableTo(CommandPermission.ADMIN)
        assertEquals(listOf("as", "at", "in", "positioned", "rotated", "facing", "align", "anchored", "if", "unless", "run"), available.chainedValues)
        val chain = available.chained.single()
        assertEquals("ExecuteChainedOption_0", chain.name)
        assertEquals(listOf("Option_If_Unless", "Option_If_Unless"), chain.words.drop(8).take(2).map { (_, enum) -> available.enums[enum].name })
        val execute = available.commands.single { it.name == "execute" }
        assertEquals(listOf(0), execute.chained)
        assertEquals(18, execute.overloads.size)
        val first = execute.overloads.first()
        assertEquals(CommandParameter.VALID or CommandParameter.CHAINED, first.last().symbol)
        assertEquals("command" to 2, execute.overloads.last().last().let { it.name to it.options })
    }

    @Test
    fun `every kind of entity has tags, and entities hold scores, by their unique IDs, which execute tests`() {
        val (steve, alex) = steveAndAlex()
        val cow = world.addMob(Mob(world.newEntityId(), MobKind.COW, Vec3(5.5f, -63f, 5.5f), 0f))
        val stand = world.addStand(floatArrayOf(7.5f, -63f, 7.5f), 0f)
        steve.runs("/tag @e[type=armor_stand] add statue")
        assertEquals(setOf("statue"), stand.tags)
        steve.runs("/testfor @e[tag=statue]")
        assertEquals(listOf(CommandMessage("commands.testfor.success", true, listOf("Armor Stand"))), steve.output())

        steve.runs("/scoreboard objectives add points dummy")
        steve.runs("/scoreboard objectives setdisplay sidebar points")
        steve.output()
        steve.runs("/scoreboard players set @e[type=cow] points 3")
        val unique = world.uniqueIdOf(cow.id)
        assertEquals(listOf(CommandMessage("commands.scoreboard.players.set.success", true, listOf("points", unique.toString(), "3"))), steve.output())
        assertEquals(3, world.scoreboard.score(world.scoreboard.objective("points")!!, Participant.Entity(unique)))
        val id = world.scoreboard.idOf(Participant.Entity(unique))!!
        alex.received()
        alex.session.showScoreboard()
        assertTrue(alex.received().any { it.contentEquals(SetScore(listOf(ScoreEntry.Entity(id, "points", 3, cow.id))).encode()) }, "the sidebar shows it, by the entity the client knows")
        steve.runs("/execute if score @e[type=cow] points matches 3")
        assertEquals(listOf(CommandMessage("commands.execute.trueCondition", true)), steve.output())
        steve.runs("/execute as @e[type=cow] if score @s points matches 2..")
        assertEquals(listOf(CommandMessage("commands.execute.trueCondition", true)), steve.output())
        assertEquals(unique, world.uniqueIdOf(cow.id), "it keeps its unique ID")
    }

    @Test
    fun `execute's old way runs a command as each entity, at a position from it, and detect tests the block there`() {
        val (steve, alex) = steveAndAlex()
        alex.moves(Vec3(20.5f, -63 + 1.62f, 3.5f))

        steve.runs("/execute @a ~ ~ ~ tag @s add old")
        assertEquals(setOf("old"), steve.session.tags)
        assertEquals(setOf("old"), alex.session.tags)
        steve.output()
        steve.runs("/execute Alex ~ ~2 ~ setblock ~ ~ ~ stone")
        assertEquals(listOf(CommandMessage("commands.setblock.success", true)), steve.output())
        assertEquals(stone, world.stateAt(BlockPos(20, -61, 3)))
        // The layer under the players is stone.
        steve.runs("/execute Alex ~ ~ ~ detect ~ ~-1 ~ stone 0 tag @s add onStone")
        assertEquals(setOf("old", "onStone"), alex.session.tags)
        steve.output()
        steve.runs("/execute @a ~ ~ ~ detect ~ ~-1 ~ stone -1 tag @s add any")
        assertTrue("any" in steve.session.tags && "any" in alex.session.tags)
        steve.output()
        steve.runs("/execute Alex ~ ~ ~ detect ~ ~-1 ~ stone 3 tag @s add three")
        assertEquals(listOf(CommandMessage("commands.execute.allInvocationsFailed", false, listOf("tag @s add three"))), steve.output())
        steve.runs("/execute Alex ~ ~ ~ detect ~ ~-500 ~ stone -1 say low")
        assertEquals(
            listOf(CommandMessage("commands.execute.outRangedDetectPosition", false, listOf("20", "-563", "3")), CommandMessage("commands.execute.allInvocationsFailed", false, listOf("say low"))),
            steve.output(),
        )
        // The client hears only of the new way, as BDS tells it, while help shows both.
        steve.runs("/help execute")
        val help = steve.output().map { it.message }
        assertTrue("- /execute <origin: target> <position: x y z> detect <detectPos: x y z> <block: Block> <data: int> <command: command>" in help)
        alex.received()
    }

    @Test
    fun `a player who joins hears every tag there is, to complete, and an unknown block is a mistake in the line`() {
        val (steve, alex) = steveAndAlex()
        world.addMob(Mob(world.newEntityId(), MobKind.COW, Vec3(5.5f, -63f, 5.5f), 0f)).tags += "pet"
        steve.runs("/tag Alex add red")
        alex.received()

        val joined = Client(3, "Herobrine", "3333", keepJoining = true)
        assertTrue(joined.received().any { it.contentEquals(UpdateSoftEnumPacket(TAG_NAMES, listOf("red", "pet"), ProtocolEnums.SoftEnumUpdateType.REPLACE).encode()) })

        steve.output()
        steve.runs("/execute if block 0 -64 0 nope run say hi")
        assertEquals(listOf(CommandMessage("commands.generic.syntax", false, listOf("k 0 -64 0 ", "nope", " run say h"))), steve.output())
    }

    @Test
    fun `a mistake anywhere in an execute line runs none of it, and a command that fails says who it failed as`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/execute as @a in mars run tag @s add x")
        assertEquals(listOf(CommandMessage("commands.generic.syntax", false, listOf(" as @a in ", "mars", " run tag @"))), steve.output())
        steve.runs("/execute as @a run nope")
        assertEquals(listOf(CommandMessage("commands.generic.syntax", false, listOf("as @a run ", "nope", ""))), steve.output())
        assertTrue(steve.session.tags.isEmpty())

        assertEquals(
            listOf(CommandMessage("commands.generic.noTargetMatch", false), CommandMessage("commands.execute.failed", false, listOf("kill", "[Null]"))),
            commands.run(console, "execute run kill @e[type=cow]").messages,
        )
        alex.received()
    }

    @Test
    fun `save holds the world's files for a backup, lists them, and lets them change again, for the console alone`() {
        var held = false
        backup = object : Backup {
            override fun hold() = !held.also { held = true }
            override fun resume() = held.also { held = false }
            override fun files() = if (held) listOf("Bedrock level/db/000003.log" to 120L, "Bedrock level/level.dat" to 2400L) else null
        }
        val (steve, _) = steveAndAlex()

        assertEquals(listOf(CommandMessage("commands.save-on.notDone", false)), commands.run(console, "save query").messages)
        assertEquals(listOf(CommandMessage("commands.save.start", true)), commands.run(console, "save hold").messages)
        assertEquals(listOf(CommandMessage("commands.save-on.notDone", false)), commands.run(console, "save hold").messages)
        assertEquals(
            listOf(
                CommandMessage("commands.save-all.success", true),
                CommandMessage("Bedrock level/db/000003.log:120, Bedrock level/level.dat:2400", true),
            ),
            commands.run(console, "save query").messages,
        )
        steve.runs("/save resume")
        assertFalse(steve.output().single().success, "an operator can't")
        assertEquals(listOf(CommandMessage("commands.save-on.success", true)), commands.run(console, "save resume").messages)
        assertEquals(listOf(CommandMessage("commands.save-on.notDone", false)), commands.run(console, "save resume").messages)
    }

    @Test
    fun `transfer sends a player, by name or XUID, to another server, on the game's port unless told another`() {
        val (_, alex) = steveAndAlex()
        alex.received()

        assertEquals(listOf(CommandMessage("commands.transferserver.successful", true)), commands.run(console, "transfer alex play.example.net").messages)
        val sent = Unpooled.wrappedBuffer(alex.received().single { idOf(it) == 85 })
        sent.readVarUInt()
        assertEquals("play.example.net", sent.readString())
        assertEquals(19132, sent.readUnsignedShortLE())
        assertEquals(listOf(false, false), listOf(sent.readBoolean(), sent.readBoolean()))

        commands.run(console, "transfer 2222 10.0.0.2 19140")
        val again = Unpooled.wrappedBuffer(alex.received().single { idOf(it) == 85 })
        again.readVarUInt()
        assertEquals("10.0.0.2" to 19140, again.readString() to again.readUnsignedShortLE())

        assertEquals(listOf(CommandMessage("commands.transferserver.invalid.port", false)), commands.run(console, "transfer Alex 10.0.0.2 70000").messages)
        assertEquals(listOf(CommandMessage("commands.generic.player.notFound", false)), commands.run(console, "transfer Herobrine 10.0.0.2").messages)
    }

    @Test
    fun `changesetting switches cheats and the difficulty while the server runs`() {
        config = config.copy(allowCheats = false)
        val (steve, alex) = steveAndAlex(steveIsOperator = true)

        assertEquals(listOf(CommandMessage("commands.change-setting.success", true, listOf("allow-cheats"))), commands.run(console, "changesetting allow-cheats true").messages)
        assertTrue(steve.received().any { idOf(it) == AVAILABLE_COMMANDS }, "players get the commands they may run now")
        steve.runs("/gamemode c")
        assertEquals(GameMode.CREATIVE, steve.session.gameMode)
        commands.run(console, "changesetting allow-cheats false")
        steve.received()
        steve.runs("/gamemode s")
        assertEquals(listOf(CommandMessage("commands.generic.disabled", false)), steve.output())

        assertEquals(listOf(CommandMessage("commands.change-setting.success", true, listOf("difficulty"))), commands.run(console, "changesetting difficulty hard").messages)
        assertEquals(Difficulty.HARD, world.difficulty)
        commands.run(console, "changesetting difficulty 1")
        assertEquals(Difficulty.EASY, world.difficulty)
        assertEquals(listOf(CommandMessage("commands.generic.num.tooBig", false, listOf("4", "3"))), commands.run(console, "changesetting difficulty 4").messages)
        alex.received()
    }

    @Test
    fun `permission lists permissions json as the dedicated server frames it, reloads it, and sets a player's level`() {
        val (steve, alex) = steveAndAlex()

        assertEquals(
            listOf(
                CommandMessage("###* {\"command\":\"ops\",\"result\":[\"1111\"]}\n *###", true),
                CommandMessage("###* {\"command\":\"permissions\",\"result\":[{\"permission\":\"operator\",\"xuid\":\"1111\"}]}\n *###", true),
            ),
            commands.run(console, "permission list").messages,
        )
        steve.runs("/ops set Alex operator")
        assertEquals(listOf(CommandMessage("commands.permissions.set.success", true, listOf("operator", "Alex"))), steve.output())
        assertTrue(alex.session.isOperator)
        commands.run(console, "permission set Alex member")
        assertFalse(alex.session.isOperator)
        assertEquals(listOf(CommandMessage("commands.permissions.set.failed", false, listOf("visitor", "Alex"))), commands.run(console, "permission set Alex visitor").messages)
        assertTrue(commands.run(console, "permission set Alex").messages.isEmpty(), "without a level it says nothing")

        permissions.writeText("""[{"permission":"operator","xuid":"2222"}]""")
        assertEquals(
            listOf(CommandMessage("commands.ops.reloaded", true), CommandMessage("commands.permissions.reloaded", true)),
            commands.run(console, "permission reload").messages,
        )
        assertTrue(alex.session.isOperator)
        assertFalse(steve.session.isOperator)
    }

    @Test
    fun `the console's allowlist adds and removes players, one who's on by their XUID, and switches it on and off`() {
        val (steve, alex) = steveAndAlex()

        assertEquals(listOf(CommandMessage("commands.allowlist.add.success", true, listOf("Alex"))), commands.run(console, "allowlist add alex").messages)
        assertEquals("2222", allowlist.entries().single().xuid, "Alex is on, so their XUID is known")
        assertEquals(listOf(CommandMessage("commands.allowlist.add.failed", false, listOf("Alex"))), commands.run(console, "allowlist add Alex").messages)
        commands.run(console, "allowlist add \"Some One\"")
        assertEquals(
            listOf(CommandMessage("commands.allowlist.list", true, listOf("2", "2")), CommandMessage("Alex, Some One", true)),
            commands.run(console, "allowlist list").messages,
        )
        assertEquals(listOf(CommandMessage("commands.allowlist.enabled", true)), commands.run(console, "whitelist on").messages)
        assertTrue(allowlist.enabled)
        assertTrue(allowlist.allows("Alex", "2222"))
        assertFalse(allowlist.allows("Steve", "1111"))
        assertEquals(listOf(CommandMessage("commands.allowlist.remove.success", true, listOf("Some One"))), commands.run(console, "allowlist remove \"Some One\"").messages)
        commands.run(console, "allowlist off")
        assertFalse(allowlist.enabled)

        // It's the console's alone, as the dedicated server has it, even for an operator.
        steve.runs("/allowlist on")
        assertFalse(steve.output().single().success)
        assertFalse(allowlist.enabled)
        alex.received()
    }

    @Test
    fun `the allowlist won't switch on without online mode, as anyone could join by a listed name`() {
        allowlist = Allowlist(onlineMode = false)
        assertEquals(listOf(CommandMessage("commands.allowlist.noOnlineAuth", false)), commands.run(ConsoleSource(Vec3(0f, 0f, 0f)), "allowlist on").messages)
        assertFalse(allowlist.enabled)
    }

    @Test
    fun `without cheats, players can't run cheats, but the console can`() {
        config = config.copy(allowCheats = false)
        val (steve, _) = steveAndAlex()

        steve.runs("/gamemode c")
        assertEquals(listOf(CommandMessage("commands.generic.disabled", false)), steve.output())
        commands.run(ConsoleSource(Vec3(0f, 0f, 0f)), "gamemode c Steve")
        assertEquals(GameMode.CREATIVE, steve.session.gameMode)
    }

    @Test
    fun `a line that fits no way to write the command is a syntax error, quoting the line around it`() {
        val (steve, _) = steveAndAlex()

        steve.runs("/give @s dimond 5")
        assertEquals(listOf(CommandMessage("commands.generic.syntax", false, listOf("give @s ", "dimond", " 5"))), steve.output())
        steve.runs("/gamemode")
        assertEquals(listOf(CommandMessage("commands.generic.syntax", false, listOf("gamemode", "", ""))), steve.output())
    }

    @Test
    fun `give fills a slot at a time, as many as the item stacks to, and drops what doesn't fit`() {
        val (steve, _) = steveAndAlex()

        steve.runs("/give @s diamond_sword 3")
        assertEquals(listOf(CommandMessage("commands.give.success", true, listOf("Diamond Sword", "3", "Steve"))), outputOf(steve.received()))
        steve.runs("/give Steve minecraft:diamond 2300")
        val slots = steve.received().count { idOf(it) == INVENTORY_SLOT }
        assertEquals(33, slots) // The 33 slots the swords left fill with 2112 diamonds, and the other 188 drop
        assertEquals(listOf(60, 64, 64), world.items.map { it.stack.count }.sorted())
    }

    @Test
    fun `give's data is how worn an item that wears is`() {
        val (steve, _) = steveAndAlex()

        steve.runs("/give @s diamond_sword 1 1500")
        val given = steve.session.heldStack!!
        assertEquals(1500, given.damage)
        assertEquals(0, given.aux)
    }

    @Test
    fun `clear takes items, all of them or some, and counts them when asked to take none`() {
        val (steve, _) = steveAndAlex()
        steve.runs("/give @s diamond 10")
        steve.runs("/give @s diamond_sword")
        steve.received()

        steve.runs("/clear @s diamond -1 0")
        assertEquals(listOf(CommandMessage("commands.clear.testing", true, listOf("Steve", "10"))), steve.output())
        steve.runs("/clear @s diamond -1 4")
        assertEquals(listOf(CommandMessage("commands.clear.success", true, listOf("Steve", "4"))), steve.output())
        steve.runs("/clear")
        assertEquals(listOf(CommandMessage("commands.clear.success", true, listOf("Steve", "7"))), steve.output())
        steve.runs("/clear")
        assertEquals(listOf(CommandMessage("commands.clear.failure.no.items", false, listOf("Steve"))), steve.output())
    }

    @Test
    fun `teleporting moves the player there, and their view follows, believing the client once it's caught up`() {
        val (steve, _) = steveAndAlex()
        val before = steve.session.position

        steve.runs("/tp 100 -60 100")
        val received = steve.received()
        val eyes = Vec3(100.5f, -60 + 1.62f, 100.5f)
        assertTrue(received.any { it.contentEquals(MovePlayer(1, eyes, 0f, 0f, 0f, onGround = false, teleport = true).encode()) })
        assertTrue(received.count { idOf(it) == 58 } > 0) // The chunks around where they are now
        assertEquals(listOf(CommandMessage("commands.tp.success.coordinates", true, listOf("Steve", "100.50", "-60.00", "100.50"))), outputOf(received))

        // Input sent before the client heard still has the player where they were.
        steve.moves(before)
        assertEquals(eyes, steve.session.position)
        val landed = Vec3(100.5f, -61 + 1.62f, 100.5f)
        steve.moves(landed, inputs = listOf(HANDLED_TELEPORT))
        assertEquals(landed, steve.session.position)
    }

    @Test
    fun `time sets, adds to and tells the time, and everyone's clock follows`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/time set noon")
        assertEquals(listOf(CommandMessage("commands.time.set", true, listOf("6000"))), steve.output())
        assertTrue(alex.received().any { it.contentEquals(SetTime(6000).encode()) })

        world.time += 2 * 24000
        steve.runs("/time add 500")
        assertEquals(listOf(CommandMessage("commands.time.added", true, listOf("500"))), steve.output())
        steve.runs("/time query daytime")
        assertEquals(listOf(CommandMessage("commands.time.query.daytime", true, listOf("6500"))), steve.output())
        steve.runs("/time query day")
        assertEquals(listOf(CommandMessage("commands.time.query.day", true, listOf("2"))), steve.output())
    }

    @Test
    fun `weather sets the weather for a while, thunder bringing rain, and says what it is`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/weather thunder 200")
        assertEquals(listOf(CommandMessage("commands.weather.thunder", true)), steve.output())
        assertTrue(world.weather.raining && world.weather.thundering)
        assertEquals(200, world.weather.rainTime)
        assertTrue(alex.received().any { it.contentEquals(LevelEvent(LevelEvent.START_THUNDER, Vec3(0f, 0f, 0f), 65535).encode()) })

        steve.runs("/weather query")
        assertEquals(listOf(CommandMessage("commands.weather.query", true, listOf("%commands.weather.query.thunder"))), steve.output())
        steve.runs("/weather clear 2000000")
        assertEquals(listOf(CommandMessage("commands.generic.num.tooBig", false, listOf("2000000", "1000000"))), steve.output())
        steve.runs("/toggledownfall")
        assertEquals(listOf(CommandMessage("commands.downfall.success", true)), steve.output())
        assertFalse(world.weather.raining || world.weather.thundering)
    }

    @Test
    fun `gamerule sets a rule, on or off or a number, which every client hears of, or says what it is`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/gamerule dodaylightcycle false")
        assertEquals(listOf(CommandMessage("commands.gamerule.success", true, listOf("dodaylightcycle", "false"))), steve.output())
        assertFalse(world.rules.doDaylightCycle)
        assertTrue(alex.received().any { it.contentEquals(GameRulesChanged(mapOf("dodaylightcycle" to false)).encode()) })

        steve.runs("/gamerule showCoordinates true")
        assertEquals(listOf(CommandMessage("commands.gamerule.success", true, listOf("showcoordinates", "true"))), steve.output()) // As commands write it
        steve.runs("/gamerule showcoordinates")
        assertEquals(listOf(CommandMessage("showcoordinates = true", true)), steve.output())

        steve.runs("/gamerule randomtickspeed 3")
        assertEquals(listOf(CommandMessage("commands.gamerule.success", true, listOf("randomtickspeed", "3"))), steve.output())
        assertEquals(3, world.rules.randomTickSpeed)

        // Rules that do nothing in Kore yet aren't offered, though the world keeps them.
        steve.runs("/gamerule functioncommandlimit 5")
        assertEquals("commands.generic.syntax", steve.output().single().message)
        assertEquals(10000, world.rules["functionCommandLimit"])
    }

    @Test
    fun `daylock stops the day at an hour before noon, and lets it go again`() {
        val (steve, _) = steveAndAlex()
        world.time = 24000 + 15000

        steve.runs("/daylock")
        assertEquals(listOf(CommandMessage("commands.always.day.locked", true)), steve.output())
        assertEquals(24000L + 5000, world.time)
        assertFalse(world.rules.doDaylightCycle)

        steve.runs("/alwaysday false")
        assertEquals(listOf(CommandMessage("commands.always.day.unlocked", true)), steve.output())
        assertTrue(world.rules.doDaylightCycle)
    }

    @Test
    fun `players teleport to other players, and the ones a command names, relative to where it runs`() {
        val (steve, alex) = steveAndAlex()
        alex.moves(Vec3(20.5f, -63 + 1.62f, 3.5f))

        steve.runs("/tp Alex")
        assertEquals(listOf(CommandMessage("commands.tp.success", true, listOf("Steve", "Alex"))), steve.output())
        assertNear(alex.session.feet, steve.session.feet)

        steve.runs("/tp Alex ~ ~10 ~-3")
        assertNear(Vec3(20.5f, -53f, 0.5f), alex.session.feet)
        steve.runs("/tp @a[name=!Steve] 0 -50 0 checkForBlocks")
        assertEquals(listOf(CommandMessage("commands.generic.syntax", false, listOf("] 0 -50 0 ", "checkForBlocks", ""))), steve.output())
        // Stone fills the layer under the spawn, so a player doesn't fit there.
        steve.runs("/tp Alex 0 -64 0 true")
        assertEquals(listOf(CommandMessage("commands.tp.safeTeleportFail", false, listOf("Alex", "0.50, -64.00, 0.50"))), steve.output())
    }

    @Test
    fun `op makes a player an operator, who gets an operator's commands, and the server remembers`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/op Alex")
        assertEquals(listOf(CommandMessage("commands.op.success", true, listOf("Alex"))), steve.output())
        val received = alex.received()
        assertTrue(received.any { idOf(it) == UPDATE_ABILITIES })
        assertTrue(received.any { idOf(it) == AVAILABLE_COMMANDS })
        assertTrue(alex.session.isOperator)
        assertTrue("\"name\": \"Alex\",\n        \"permission\": \"operator\",\n        \"xuid\": \"2222\"" in permissions.readText(), "name, permission, then XUID")
        assertTrue(Operators(permissions).contains("Alex", "2222"))

        steve.runs("/op Alex")
        assertEquals(listOf(CommandMessage("commands.op.failed", false, listOf("Alex"))), steve.output())
        steve.runs("/deop Alex")
        assertEquals(listOf(CommandMessage("commands.deop.success", true, listOf("Alex"))), steve.output())
        assertFalse(alex.session.isOperator)
        assertFalse(Operators(permissions).contains("Alex", "2222"))
    }

    @Test
    fun `an operator's XUID is who they are, so someone else can't take their name`() {
        operators.add("Steve", "1111")

        assertTrue(operators.contains("steve", "1111"))
        assertFalse(operators.contains("Steve", "9999"))
        assertFalse(operators.contains("Steve", null))
    }

    @Test
    fun `scoreboard adds, shows and removes objectives, and sets, adds to and resets players' and fake players' scores`() {
        val (steve, alex) = steveAndAlex()
        fun ok(key: String, vararg params: Any) = CommandMessage(key, true, params.map(Any::toString))
        fun no(key: String, vararg params: Any) = CommandMessage(key, false, params.map(Any::toString))
        val board = world.scoreboard

        steve.runs("/scoreboard objectives list")
        assertEquals(listOf(no("commands.scoreboard.objectives.list.empty")), steve.output())
        steve.runs("/scoreboard objectives add kills dummy \"§cKills\"")
        assertEquals(listOf(ok("commands.scoreboard.objectives.add.success", "kills")), steve.output())
        assertEquals("§cKills", board.objective("kills")!!.displayName)
        steve.runs("/scoreboard objectives add kills dummy")
        assertEquals(listOf(no("commands.scoreboard.objectives.add.alreadyExists", "kills")), steve.output())
        steve.runs("/scoreboard objectives add ${"a".repeat(33)} dummy")
        assertEquals(listOf(no("commands.scoreboard.objectives.add.tooLong", "a".repeat(33), 32)), steve.output())
        steve.runs("/scoreboard objectives add deaths dummy")
        steve.runs("/scoreboard objectives list")
        assertEquals(
            listOf(
                ok("commands.scoreboard.objectives.list.count", 2),
                ok("commands.scoreboard.objectives.list.entry", "kills", "§cKills", "dummy"),
                ok("commands.scoreboard.objectives.list.entry", "deaths", "deaths", "dummy"),
            ),
            steve.output(),
        )

        steve.runs("/scoreboard objectives setdisplay sidebar kills ascending")
        assertEquals(listOf(ok("commands.scoreboard.objectives.setdisplay.successSet", "sidebar", "kills")), steve.output())
        assertEquals(Display(board.objective("kills")!!, ascending = true), board.display(DisplaySlot.SIDEBAR))
        steve.runs("/scoreboard objectives setdisplay belowname deaths")
        assertEquals(Display(board.objective("deaths")!!, ascending = false), board.display(DisplaySlot.BELOW_NAME))
        steve.runs("/scoreboard objectives setdisplay belowname")
        assertEquals(listOf(ok("commands.scoreboard.objectives.setdisplay.successCleared", "belowname")), steve.output())
        assertNull(board.display(DisplaySlot.BELOW_NAME))
        steve.runs("/scoreboard objectives setdisplay list kills")
        assertTrue(steve.output().single().message == "commands.generic.syntax")
        steve.runs("/scoreboard objectives setdisplay sidebar nothing")
        assertEquals(listOf(no("commands.scoreboard.objectiveNotFound", "nothing")), steve.output())

        steve.runs("/scoreboard players set @a kills 3")
        assertEquals(listOf(ok("commands.scoreboard.players.set.multiple.success", "kills", 2, 3)), steve.output())
        steve.runs("/scoreboard players add Alex kills 2")
        assertEquals(listOf(ok("commands.scoreboard.players.add.success", 2, "kills", "Alex", 5)), steve.output())
        steve.runs("/scoreboard players remove Herobrine kills 4")
        assertEquals(listOf(ok("commands.scoreboard.players.remove.success", 4, "kills", "Herobrine", -4)), steve.output())
        assertEquals(5, board.score(board.objective("kills")!!, Participant.Player(alex.session.uniqueId)))
        assertEquals(-4, board.score(board.objective("kills")!!, Participant.Fake("Herobrine")))
        steve.runs("/scoreboard players add * kills 1")
        assertEquals(listOf(ok("commands.scoreboard.players.add.multiple.success", 1, "kills", 3)), steve.output())
        steve.runs("/scoreboard players set Steve kills ${Int.MAX_VALUE}")
        steve.runs("/scoreboard players add Steve kills 1")
        assertEquals(listOf(ok("commands.scoreboard.players.add.success", 1, "kills", "Steve", Int.MIN_VALUE)), steve.output())

        steve.runs("/scoreboard players operation Alex deaths = Alex kills")
        assertEquals(listOf(ok("commands.scoreboard.players.set.success", "deaths", "Alex", 6)), steve.output())
        steve.runs("/scoreboard players operation Alex deaths /= Herobrine kills")
        assertEquals(listOf(ok("commands.scoreboard.players.set.success", "deaths", "Alex", -2)), steve.output())
        steve.runs("/scoreboard players operation Alex deaths >< Herobrine kills")
        assertEquals(listOf(ok("commands.scoreboard.players.set.success", "deaths", "Alex", -3)), steve.output())
        assertEquals(-2, board.score(board.objective("kills")!!, Participant.Fake("Herobrine")))
        steve.runs("/scoreboard players operation Alex deaths ** Alex kills")
        assertEquals(listOf(no("commands.scoreboard.players.operation.invalidOperation", "**")), steve.output())
        steve.runs("/scoreboard players operation Alex deaths += Nobody kills")
        assertEquals(listOf(no("commands.scoreboard.players.operation.notFound", "kills", "Nobody")), steve.output())

        steve.runs("/scoreboard players test Alex kills 0 *")
        assertEquals(listOf(ok("commands.scoreboard.players.test.success", 6, 0, Int.MAX_VALUE)), steve.output())
        steve.runs("/scoreboard players test Alex kills 7")
        assertEquals(listOf(no("commands.scoreboard.players.test.failed", 6, 7, Int.MAX_VALUE)), steve.output())
        steve.runs("/scoreboard players random Alex deaths 4 4")
        assertEquals(listOf(ok("commands.scoreboard.players.set.success", "deaths", "Alex", 4)), steve.output())
        steve.runs("/scoreboard players random Alex deaths 5 4")
        assertEquals(listOf(no("commands.scoreboard.players.random.invalidRange", 5, 4)), steve.output())

        steve.runs("/scoreboard players list Alex")
        assertEquals(
            listOf(
                ok("commands.scoreboard.players.list.player.count", 2, "Alex"),
                ok("commands.scoreboard.players.list.player.entry", 6, "§cKills", "kills"),
                ok("commands.scoreboard.players.list.player.entry", 4, "deaths", "deaths"),
            ),
            steve.output(),
        )
        steve.runs("/scoreboard players list")
        assertEquals(listOf(ok("commands.scoreboard.players.list.count", 3), ok("Steve, Alex, Herobrine")), steve.output())
        steve.runs("/scoreboard players reset Alex kills")
        assertEquals(listOf(ok("commands.scoreboard.players.resetscore.success", "kills", "Alex")), steve.output())
        steve.runs("/scoreboard players reset Alex")
        assertEquals(listOf(ok("commands.scoreboard.players.reset.success", "Alex")), steve.output())
        steve.runs("/scoreboard players list Alex")
        assertEquals(listOf(ok("commands.scoreboard.players.list.player.empty", "Alex")), steve.output())

        steve.runs("/scoreboard objectives remove kills")
        assertEquals(listOf(ok("commands.scoreboard.objectives.remove.success", "kills")), steve.output())
        assertNull(board.display(DisplaySlot.SIDEBAR))
        steve.runs("/scoreboard objectives remove kills")
        assertEquals(listOf(no("commands.scoreboard.objectiveNotFound", "kills")), steve.output())
    }

    @Test
    fun `kick disconnects a player, with the reason, and everyone hears they left`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/kick Steve")
        assertEquals(listOf(CommandMessage("commands.kick.not.yourself", false)), steve.output())
        steve.runs("/kick Alex griefing")
        assertEquals(listOf(CommandMessage("commands.kick.success.reason", true, listOf("Alex", "griefing"))), steve.output())
        assertTrue(alex.received().any { it.contentEquals(Disconnect(Disconnect.Reason.KICKED, "griefing").encode()) })
        assertFalse(alex.session.isInGame)
        steve.runs("/kick Nobody")
        assertEquals(listOf(CommandMessage("commands.kick.not.found", false, listOf("Nobody"))), steve.output())
    }

    @Test
    fun `tell whispers to the players it names, and say and me tell everyone, with selectors written out`() {
        val (steve, alex) = steveAndAlex(steveIsOperator = false)

        steve.runs("/w Alex hello there")
        val whisper = Text(Text.TRANSLATION, "§7§o%commands.message.display.incoming", parameters = listOf("Steve", "hello there"), needsTranslation = true, xuid = "1111")
        assertTrue(alex.received().any { it.contentEquals(whisper.encode()) })
        val outgoing = Text(Text.TRANSLATION, "§7§o%commands.message.display.outgoing", parameters = listOf("Alex", "hello there"), needsTranslation = true)
        assertTrue(steve.received().any { it.contentEquals(outgoing.encode()) })
        steve.runs("/tell @s hi")
        assertEquals(listOf(CommandMessage("commands.message.sameTarget", false)), steve.output())

        steve.runs("/me waves at @a")
        val emote = Text(Text.TRANSLATION, "%chat.type.emote", parameters = listOf("Steve", "waves at Steve, Alex"), needsTranslation = true, xuid = "1111")
        assertTrue(alex.received().any { it.contentEquals(emote.encode()) })
        // Only operators may say things for everyone.
        steve.runs("/say hi")
        assertEquals(listOf(CommandMessage("commands.generic.unknown", false, listOf("say"))), steve.output())
    }

    @Test
    fun `list names the players in the game, and help pages through the commands a player may run`() {
        val (_, alex) = steveAndAlex()

        alex.runs("/list")
        assertEquals(
            listOf(CommandMessage("commands.players.list", true, listOf("2", "10")), CommandMessage("commands.players.list.names", true, listOf("Steve, Alex"))),
            alex.output(),
        )
        alex.runs("/help")
        val help = alex.output()
        assertEquals(CommandMessage("§2%commands.help.header", true, listOf("1", "1")), help.first())
        assertEquals(CommandMessage("§2%commands.help.footer", true), help.last())
        assertTrue(CommandMessage("/tell <target: target> <message: message>", true) in help)
        assertTrue(help.none { it.message.startsWith("/gamemode") })
        alex.runs("/? tell")
        assertEquals(
            listOf(
                CommandMessage("§e%commands.help.command.aliases", true, listOf("tell", "w, msg")),
                CommandMessage("§e%commands.tell.description", true),
                CommandMessage("commands.generic.usage.noparam", true),
                CommandMessage("- /tell <target: target> <message: message>", true),
            ),
            alex.output(),
        )
        alex.runs("/help list")
        assertEquals(CommandMessage("§elist:", true), alex.output().first())
    }

    @Test
    fun `a player who becomes an operator gets the commands an operator may run, which complete item names`() {
        val (steve, _) = steveAndAlex()

        val available = commands.map.availableTo(steve.session.permission)
        assertTrue(available.commands.any { it.name == "give" })
        // Items go by their short names, in a list the client doesn't add its own to. Blocks' own items
        // aren't for handing out, but those only commands hand out are.
        val items = available.softEnums.single { it.name == "Item" }.values
        assertEquals(listOf("barrier", "diamond", "diamond_sword", "stone"), items)
        val give = available.commands.single { it.name == "give" }.overloads.single()
        assertEquals(0x4100000 or available.softEnums.indexOfFirst { it.name == "Item" }, give[1].symbol)
        // The client has a /help of its own.
        assertTrue(available.commands.none { it.name == "help" })
        val teleport = available.commands.single { it.name == "teleport" }
        assertEquals(listOf("teleport", "tp"), available.enums[teleport.aliases].values.map { available.enumValues[it] })
        // The client drops any keyword that isn't in lower case.
        assertEquals(emptyList(), available.enumValues.filter { it != it.lowercase() })
    }

    @Test
    fun `xp gives points, which fill the bar, or levels written with an L, which can take levels away too`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/xp 10")
        assertEquals(listOf(CommandMessage("commands.xp.success", true, listOf("10", "Steve"))), steve.output())
        assertEquals(1, steve.session.experienceLevel)
        steve.runs("/xp 5L Alex")
        assertEquals(listOf(CommandMessage("commands.xp.success.levels", true, listOf("5", "Alex"))), steve.output())
        steve.runs("/xp -2l Alex")
        assertEquals(listOf(CommandMessage("commands.xp.success.negative.levels", true, listOf("2", "Alex"))), steve.output())
        assertEquals(3, alex.session.experienceLevel)
        steve.runs("/xp -1")
        assertEquals(listOf(CommandMessage("commands.xp.failure.widthdrawXp", false)), steve.output())

        // The client can't take the levels with their L, so it only hears of the points.
        val available = commands.map.availableTo(steve.session.permission)
        assertEquals(listOf(listOf(0x100001, 0x100008)), available.commands.single { it.name == "xp" }.overloads.map { overload -> overload.map { it.symbol } })
    }

    @Test
    fun `enchant enchants what a player holds, at a level the enchantment goes to, alongside what's on it already`() {
        val (steve, alex) = steveAndAlex()
        steve.runs("/give @s diamond_sword")
        steve.received()

        steve.runs("/enchant @s sharpness 3")
        assertEquals(listOf(CommandMessage("commands.enchant.success", true, listOf("Steve"))), steve.output())
        assertEquals(listOf(EnchantmentLevel(9, 3)), steve.session.heldStack?.enchantments)
        steve.runs("/enchant @s 10")
        assertEquals(listOf(CommandMessage("commands.enchant.cantCombine", false, listOf("Smite", "Sharpness"))), steve.output())
        steve.runs("/enchant @s sharpness 6")
        assertEquals(
            listOf(
                CommandMessage("commands.generic.num.tooBig", false, listOf("6", "5")),
                CommandMessage("commands.enchant.invalidLevel", false, listOf("%enchantment.damage.all", "6")),
            ),
            steve.output(),
        )
        steve.runs("/enchant @s 99")
        assertEquals(listOf(CommandMessage("commands.enchant.notFound", false, listOf("99"))), steve.output())
        steve.runs("/enchant Alex sharpness")
        assertEquals(listOf(CommandMessage("commands.enchant.noItem", false, listOf("Alex"))), steve.output())
        assertEquals(null, alex.session.heldStack)
    }

    @Test
    fun `about says the server runs on Kore, and its plugins, or one of them by its ID, for anyone`() {
        plugins = TwoPlugins()
        val (_, alex) = steveAndAlex()

        alex.runs("/about")
        assertEquals(
            listOf(CommandMessage("§7This server is running §uKore§7 for Minecraft §u${config.version}", true), CommandMessage("§7Plugins (§u2§7): §uLobby Tools§7, §uTimer", true)),
            alex.output(),
        )
        alex.runs("/about lobby-tools")
        assertEquals(
            listOf(CommandMessage("§uLobby Tools §71.2.0 §8(lobby-tools)", true), CommandMessage("§7By §uAna§7, §uBen", true), CommandMessage("§7Keeps the lobby tidy", true)),
            alex.output(),
        )
        alex.runs("/about missing")
        assertEquals(listOf(CommandMessage("§cThere's no plugin called \"missing\" running: /about lists them", false)), alex.output())
        assertEquals("§7No plugins are running", Commands(config, game, { emptyList() }).run(ConsoleSource(Vec3(0f, 0f, 0f)), "about").messages.last().message)
    }

    @Test
    fun `reload reloads every plugin, all of them, or one, for operators and the console, saying how each went`() {
        val two = TwoPlugins()
        plugins = two
        val (steve, alex) = steveAndAlex()

        alex.runs("/reload")
        assertEquals(listOf(CommandMessage("commands.generic.unknown", false, listOf("reload"))), alex.output())
        steve.runs("/reload")
        assertEquals(
            listOf(
                CommandMessage("§7Reloaded §uLobby Tools 1.2.0", true),
                CommandMessage("§cCouldn't reload Timer 0.0.0, so it carries on as it was: index.ts: Unexpected token (3:1)", false),
                CommandMessage("§7Loaded §uFresh 0.1.0§7, which is new", true),
                CommandMessage("§7Stopped §uOld 2.0.0§7: its folder is gone", true),
            ),
            steve.output(),
        )
        steve.runs("/reload ALL")
        steve.runs("/reload lobby-tools")
        assertEquals(listOf(CommandMessage("§7Reloaded §uLobby Tools 1.2.0", true)), steve.output().takeLast(1))
        // One that isn't running yet still reads, for a plugin added since the server started.
        val result = commands.run(ConsoleSource(Vec3(0f, 0f, 0f)), "reload nope")
        assertEquals(listOf(CommandMessage("§cThere's no plugin called \"nope\" in plugins", false)), result.messages)
        assertEquals(listOf(null, "all", "lobby-tools", "nope"), two.asked)
    }

    @Test
    fun `kore json can switch Kore's own commands off, leaving the game's`() {
        plugins = TwoPlugins()
        config = config.copy(koreCommands = KoreCommands(about = false, reload = false))
        val (steve, _) = steveAndAlex()

        steve.runs("/about")
        assertEquals(listOf(CommandMessage("commands.generic.unknown", false, listOf("about"))), steve.output())
        steve.runs("/reload")
        assertEquals(listOf(CommandMessage("commands.generic.unknown", false, listOf("reload"))), steve.output())
    }

    /** A plugin's commands, registered as plugins register them, with their callbacks by number, and what running them asked. */
    private inner class PluginCommands : PluginControl {
        override val manifests = listOf(PluginManifest("cams", "Cams", "", "1.0.0", "index.ts", emptyList()))
        override val commands: List<PluginCommand>
        val ran = mutableListOf<Pair<String, List<String>>>()
        val arguments = mutableListOf<JsonArray>()
        val origins = mutableListOf<JsonObject>()
        var answer = CommandAnswer(true, "done")

        init {
            val registry = CommandRegistry()
            registry.registerEnum("kore:preset", Json.parseToJsonElement("""["free", "first_person"]"""))
            listOf(
                """{ "name": "kore:cam", "description": "Moves cameras", "permissionLevel": "GameDirectors", "cheatsRequired": false,
                     "mandatoryParameters": [{ "name": "players", "type": "PlayerSelector" }],
                     "subcommands": [
                       { "name": "clear", "callback": 1 },
                       { "name": "set", "mandatoryParameters": [{ "name": "preset", "type": "Enum", "enumName": "kore:preset" }], "callback": 2,
                         "subcommands": [{ "name": "pos", "mandatoryParameters": [{ "name": "position", "type": "Location" }], "callback": 3,
                           "subcommands": [{ "name": "rot", "mandatoryParameters": [{ "name": "xRot", "type": "Float" }, { "name": "yRot", "type": "Float" }], "callback": 4 }] }] }] }""",
                """{ "name": "kore:warp", "description": "Warps", "cheatsRequired": false, "optionalParameters": [{ "name": "place", "type": "String" }], "callback": 5,
                     "subcommands": [
                       { "name": "set", "permissionLevel": "Admin", "mandatoryParameters": [{ "name": "spot", "type": "String" }], "callback": 6 },
                       { "name": "list", "callback": 7 }] }""",
                """{ "name": "kore:list", "description": "Lists", "cheatsRequired": false, "callback": 8 }""",
                """{ "name": "kore:shout", "description": "Shouts", "cheatsRequired": false,
                     "mandatoryParameters": [{ "name": "loud", "type": "Boolean" }, { "name": "at", "type": "BlockLocation" }, { "name": "text", "type": "Message" }], "callback": 9 }""",
            ).forEach { registry.registerCommand("cams", Json.parseToJsonElement(it).jsonObject) }
            commands = registry.registered
        }

        override fun reload(id: String?) = emptyList<Reload>()

        override fun runCommand(command: PluginCommand, path: List<String>, origin: JsonObject, arguments: JsonArray, world: String): CommandAnswer {
            ran += command.name to path
            this.arguments += arguments
            origins += origin
            return answer
        }
    }

    @Test
    fun `plugin commands run their subcommands in subcommands, by their names with and without their namespace, given what was typed`() {
        val cams = PluginCommands()
        plugins = cams
        val (steve, alex) = steveAndAlex()

        steve.runs("/cam Alex set free pos 1.25 2.5 3.75 rot 4 5")
        assertEquals(listOf(CommandMessage("done", true)), steve.output())
        steve.runs("/kore:cam @s clear")
        assertEquals(listOf("kore:cam" to listOf("set", "pos", "rot"), "kore:cam" to listOf("clear")), cams.ran)
        assertEquals(
            listOf(
                JsonArray(listOf(JsonArray(listOf(playerRef(alex.session))), JsonPrimitive("free"), JsonObject(mapOf("x" to JsonPrimitive(1.25f), "y" to JsonPrimitive(2.5f), "z" to JsonPrimitive(3.75f))), JsonPrimitive(4.0), JsonPrimitive(5.0))),
                JsonArray(listOf(JsonArray(listOf(playerRef(steve.session))))),
            ),
            cams.arguments,
        )
        assertEquals(JsonObject(mapOf("sourceType" to JsonPrimitive("Entity"), "sourceEntity" to playerRef(steve.session))), cams.origins.first())

        // Kore's /list keeps its name, so the plugin's goes by its namespace alone.
        assertEquals(emptyList(), commands.map.find("kore:list", OWNER)!!.aliases)
        assertEquals("list", commands.map.find("list", OWNER)!!.name)
        assertEquals(listOf("cam"), commands.map.find("kore:cam", OWNER)!!.aliases)

        val console = ConsoleSource(Vec3(0f, 0f, 0f))
        cams.answer = CommandAnswer(true, null)
        val shouted = commands.run(console, "shout true ~ ~1 ~ hello there")
        assertEquals(CommandResult(emptyList(), successes = 1), shouted)
        assertEquals(
            JsonArray(listOf(JsonPrimitive(true), JsonObject(mapOf("x" to JsonPrimitive(0), "y" to JsonPrimitive(1), "z" to JsonPrimitive(0))), JsonPrimitive("hello there"))),
            cams.arguments.last(),
        )
        assertEquals(JsonObject(mapOf("sourceType" to JsonPrimitive("Server"))), cams.origins.last())
        cams.answer = CommandAnswer(false, "not here")
        assertEquals(listOf(CommandMessage("not here", false)), commands.run(console, "kore:list").messages)
    }

    @Test
    fun `a plugin command's subcommand can need more than the command, which is hidden from those who may not run it`() {
        val cams = PluginCommands()
        plugins = cams
        val (steve, alex) = steveAndAlex()

        alex.runs("/warp")
        alex.runs("/warp home")
        alex.runs("/warp list")
        alex.runs("/warp set home")
        steve.runs("/warp set home")
        assertEquals(listOf("kore:warp" to emptyList(), "kore:warp" to emptyList(), "kore:warp" to listOf("list"), "kore:warp" to listOf("set")), cams.ran)
        assertEquals(listOf(JsonArray(listOf(JsonNull)), JsonArray(listOf(JsonPrimitive("home")))), cams.arguments.take(2))

        fun overloads(permission: org.koremc.protocol.CommandPermission) = commands.map.availableTo(permission).commands.single { it.name == "kore:warp" }.overloads.size
        assertEquals(2, overloads(ANY))
        assertEquals(3, overloads(ADMIN))
        assertEquals(listOf("/kore:warp list", "/kore:warp [place: string]"), commands.map.usagesFor(commands.map.find("warp", ANY)!!, ANY))
        // Only operators may run /cam at all, so it's unknown to everyone else.
        alex.runs("/cam @s clear")
        assertEquals(listOf(CommandMessage("commands.generic.unknown", false, listOf("cam"))), alex.output().takeLast(1))
    }

    @Test
    fun `about lists the commands a plugin added`() {
        plugins = PluginCommands()
        val (steve, _) = steveAndAlex()

        steve.runs("/about cams")
        assertEquals(CommandMessage("§7Commands: §u/cam§7, §u/warp§7, §u/kore:list§7, §u/shout", true), steve.output().last())
    }

    @Test
    fun `stop asks the server to shut down, which disconnects everyone, with no reply in the console, whose log says it`() {
        steveAndAlex()

        val result = commands.run(ConsoleSource(Vec3(0f, 0f, 0f)), "stop")
        assertEquals(emptyList(), result.messages)
        assertTrue(stopped)
    }

    @Test
    fun `selectors pick out items, which teleport to a player and can be killed, while nothing kills a creative player`() {
        val (steve, _) = steveAndAlex()
        world.spawnItem(ItemStack(diamond), Vec3(20.5f, -63f, 20.5f), Vec3(0f, 0f, 0f), pickupDelay = 100)

        steve.runs("/tp @e[type=item] @s")
        assertEquals(listOf(CommandMessage("commands.tp.success", true, listOf("Diamond", "Steve"))), steve.output())
        assertEquals(steve.session.feet, world.items.single().position)
        steve.runs("/kill @e[type=item,name=diamond]")
        assertEquals(listOf(CommandMessage("commands.kill.successful", true, listOf("Diamond"))), steve.output())
        assertTrue(world.items.isEmpty())

        steve.runs("/gamemode c")
        steve.runs("/kill")
        assertEquals(listOf(CommandMessage("commands.kill.attemptKillPlayerCreative", false)), steve.output())
    }

    @Test
    fun `selectors pick out armour stands, which teleport and are killed leaving nothing`() {
        val (steve, _) = steveAndAlex()
        val stand = world.addStand(floatArrayOf(20.5f, -63f, 20.5f), 0f)
        stand.mainhand = ItemStack(diamond)

        steve.runs("/tp @e[type=armor_stand] @s")
        assertEquals(listOf(CommandMessage("commands.tp.success", true, listOf("Armor Stand", "Steve"))), steve.output())
        assertEquals(steve.session.feet, stand.at)
        steve.runs("/kill @e[type=armor_stand]")
        assertEquals(listOf(CommandMessage("commands.kill.successful", true, listOf("Armor Stand"))), steve.output())
        assertTrue(world.stands.isEmpty())
        assertTrue(world.items.isEmpty(), "it drops nothing, not even what it held")
    }

    @Test
    fun `selectors pick out boats, carts, lit TNT and fishing hooks, which teleport and die as BDS's do`() {
        val (steve, _) = steveAndAlex()
        val boat = world.spawnBoat(0, chest = true, Vec3(10.5f, -63f, 10.5f), 0f)
        boat.slots!![0] = SlotStack(ItemStack(diamond, 3), 1)
        val cart = world.spawnCart(CartKind.CHEST, Vec3(14.5f, -63f, 10.5f))
        cart.slots!![0] = SlotStack(ItemStack(diamond, 2), 2)
        world.addTnt(PrimedTnt(world.newEntityId(), Vec3(18.5f, -63f, 10.5f), 80, 0f))

        steve.runs("/tp @e[type=tnt] @s")
        assertEquals(steve.session.feet, world.primedTnt.single().position.let { Vec3(it[0], it[1], it[2]) })
        steve.output()
        steve.runs("/kill @e[type=chest_boat]")
        assertTrue(world.boats.isEmpty())
        // A chest boat leaves its items, not itself.
        assertEquals(listOf("minecraft:diamond" to 3), world.items.map { it.stack.item.name to it.stack.count })
        world.items.toList().forEach { world.removeItem(it.id) }
        steve.runs("/kill @e[type=chest_minecart]")
        assertTrue(world.carts.isEmpty())
        // A chest minecart leaves itself whole, and what was in it.
        assertEquals(setOf("minecraft:diamond" to 2, "minecraft:chest_minecart" to 1), world.items.map { it.stack.item.name to it.stack.count }.toSet())
        world.items.toList().forEach { world.removeItem(it.id) }
        steve.runs("/kill @e[type=tnt]")
        assertTrue(world.primedTnt.isEmpty())
        assertTrue(world.items.isEmpty(), "lit TNT just goes")
    }

    @Test
    fun `selectors pick out projectiles by their kind, which all teleport at once, a landed arrow picked up there, and can be killed`() {
        val (steve, alex) = steveAndAlex()
        val spared = ArrowShot(2f, returned = false)
        val flying = world.spawnProjectile(ProjectileKind.ARROW, thrower = 1, Vec3(0.5f, -50f, 0.5f), Vec3(0f, 0f, 1f), spared)
        val landed = world.spawnProjectile(ProjectileKind.ARROW, thrower = 1, Vec3(4.5f, -62.5f, 0.5f), Vec3(0f, -1f, 0f), spared)
        repeat(10) { world.tickProjectiles(emptyMap()) }
        assertTrue(landed.stuckIn != null && flying.stuckIn == null)
        world.spawnProjectile(ProjectileKind.SNOWBALL, thrower = 1, Vec3(8.5f, -50f, 0.5f), Vec3(0f, 0f, 1f))

        steve.runs("/tp @e[type=arrow] Alex")
        assertEquals(listOf(CommandMessage("commands.tp.success", true, listOf("Arrow, Arrow", "Alex"))), steve.output())
        assertEquals(alex.session.feet, landed.position)
        assertTrue(landed.stuckIn != null, "it stays landed")
        world.tickProjectiles(emptyMap())
        assertTrue(landed.snapped && landed.moved, "it's seen to jump there")
        // One that gives no arrow back only a player in creative clears.
        alex.session.changeGameMode(GameMode.CREATIVE)
        alex.session.collectProjectiles()
        assertTrue(landed !in world.projectiles, "Alex picks it up at once")

        steve.runs("/kill @e[type=arrow]")
        assertEquals(listOf(CommandMessage("commands.kill.successful", true, listOf("Arrow"))), steve.output())
        assertEquals(listOf(ProjectileKind.SNOWBALL), world.projectiles.map { it.kind })
    }

    @Test
    fun `effect gives an effect for a while or for ever, takes one or all away, and only players have effects`() {
        val (steve, alex) = steveAndAlex()

        steve.runs("/effect Alex speed 10 2")
        assertEquals(listOf(CommandMessage("commands.effect.success", true, listOf("%potion.moveSpeed", "2", "Alex", "10"))), steve.output())
        assertTrue(alex.received().any { it.contentEquals(MobEffect(2, MobEffect.ADD, 1, 2, 200).encode()) })
        steve.runs("/effect @s night_vision infinite 0 true")
        assertEquals(listOf(CommandMessage("commands.effect.success.infinite", true, listOf("%potion.nightVision", "0", "Steve"))), steve.output())

        steve.runs("/effect Alex clear")
        assertEquals(listOf(CommandMessage("commands.effect.success.removed.all", true, listOf("Alex"))), steve.output())
        steve.runs("/effect Alex clear speed")
        assertEquals(listOf(CommandMessage("commands.effect.failure.notActive", false, listOf("%potion.moveSpeed", "Alex"))), steve.output())
        world.spawnItem(ItemStack(diamond), Vec3(0.5f, -63f, 0.5f), Vec3(0f, 0f, 0f), pickupDelay = 100)
        steve.runs("/effect @e[type=item] speed")
        assertEquals(listOf(CommandMessage("commands.effect.failure.notAMob", false, listOf("Diamond"))), steve.output())
    }

    @Test
    fun `difficulty sets the world's difficulty by name, letter or number, which everyone hears of`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/difficulty h")
        assertEquals(listOf(CommandMessage("commands.difficulty.success", true, listOf("%options.difficulty.hard"))), steve.output())
        assertEquals(Difficulty.HARD, world.difficulty)
        assertTrue(alex.received().any { it.contentEquals(SetDifficulty(Difficulty.HARD).encode()) })
        steve.runs("/difficulty 0")
        assertEquals(Difficulty.PEACEFUL, world.difficulty)
        steve.runs("/difficulty 7")
        assertEquals(listOf(CommandMessage("commands.generic.parameter.invalid", false, listOf("7"))), steve.output())
    }

    @Test
    fun `summon makes no monster on peaceful, but other mobs, and monsters on any other difficulty`() {
        org.koremc.registry.assumeGameData()
        world.entities = org.koremc.registry.vanillaData.entities
        val (steve, _) = steveAndAlex()
        world.difficulty = Difficulty.PEACEFUL
        steve.runs("/summon zoglin")
        assertEquals(listOf(CommandMessage("commands.summon.failed", false, emptyList())), steve.output())
        steve.runs("/summon zombie_villager")
        assertEquals(listOf(CommandMessage("commands.summon.failed", false, emptyList())), steve.output())
        assertTrue(world.mobs.isEmpty())
        steve.runs("/summon pig")
        assertEquals(listOf(CommandMessage("commands.summon.success", true, emptyList())), steve.output())
        world.difficulty = Difficulty.EASY
        steve.runs("/summon zoglin")
        assertEquals(listOf(CommandMessage("commands.summon.success", true, emptyList())), steve.output())
    }

    @Test
    fun `setworldspawn moves the world's spawn, and spawnpoint sets where players respawn, which clearspawnpoint takes away`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/setworldspawn 5 -60 5")
        assertEquals(listOf(CommandMessage("commands.setworldspawn.success", true, listOf("5", "-60", "5"))), steve.output())
        assertEquals(BlockPos(5, -60, 5), world.spawn)
        assertTrue(alex.received().any { it.contentEquals(SetSpawnPosition(SetSpawnPosition.WORLD, BlockPos(5, -60, 5)).encode()) })

        steve.runs("/spawnpoint Alex 10 -62 10")
        assertEquals(listOf(CommandMessage("commands.spawnpoint.success.single", true, listOf("Alex", "10", "-62", "10"))), steve.output())
        assertEquals(BlockPos(10, -62, 10), alex.session.spawnPoint)
        steve.runs("/spawnpoint @a")
        assertEquals(listOf(CommandMessage("commands.spawnpoint.success.multiple.generic", true, listOf("Steve, Alex"))), steve.output())
        steve.runs("/clearspawnpoint Alex")
        assertEquals(listOf(CommandMessage("commands.clearspawnpoint.success.single", true, listOf("Alex"))), steve.output())
        assertEquals(null, alex.session.spawnPoint)
    }

    @Test
    fun `title shows a title, and tellraw and titleraw send rawtext, with its selectors written out as names`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/title Alex title Hello there")
        assertEquals(listOf(CommandMessage("commands.title.success", true)), steve.output())
        assertTrue(alex.received().any { it.contentEquals(SetTitle(SetTitle.TITLE, "Hello there").encode()) })
        steve.runs("""/tellraw @a {"rawtext":[{"text":"Hi "},{"selector":"@a"}]}""")
        assertTrue(alex.received().any { it.contentEquals(Text(Text.OBJECT, """{"rawtext":[{"text":"Hi "},{"text":"Steve, Alex"}]}""").encode()) })
        steve.runs("""/titleraw Alex actionbar {"rawtext":[{"translate":"gui.ok"}]}""")
        assertTrue(alex.received().any { it.contentEquals(SetTitle(SetTitle.ACTION_BAR + SetTitle.RAW, """{"rawtext":[{"translate":"gui.ok"}]}""").encode()) })

        steve.runs("""/tellraw @a {"rawtext":{"text":"no"}}""")
        assertEquals(listOf(CommandMessage("commands.tellraw.error.notArray", false)), steve.output())
        steve.runs("/tellraw @a {not json")
        assertEquals(listOf(CommandMessage("commands.tellraw.jsonStringException", false)), steve.output())
    }

    @Test
    fun `playsound plays to the players in range, stopsound stops it, and particle shows an effect`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/playsound random.levelup Alex")
        assertEquals(listOf(CommandMessage("commands.playsound.success", true, listOf("random.levelup", "Alex"))), steve.output())
        assertTrue(alex.received().any { it.contentEquals(PlaySound("random.levelup", alex.session.feet, 1f, 1f).encode()) })
        steve.runs("/playsound random.levelup Alex 100 -60 100")
        assertEquals(listOf(CommandMessage("commands.playsound.playerTooFar", false, listOf("Alex"))), steve.output())
        steve.runs("/stopsound Alex")
        assertEquals(listOf(CommandMessage("commands.stopsound.success.all", true)), steve.output())
        assertTrue(alex.received().any { it.contentEquals(StopSound(null).encode()) })

        steve.runs("/particle minecraft:heart_particle 0 -62 0")
        assertEquals(listOf(CommandMessage("commands.particle.success", true, listOf("minecraft:heart_particle", "1"))), steve.output())
        assertTrue(alex.received().any { it.contentEquals(SpawnParticleEffect("minecraft:heart_particle", Vec3(0.5f, -62f, 0.5f)).encode()) })
    }

    @Test
    fun `setblock and fill change blocks for everyone to see, within their limits, and testfor and testforblocks look`() {
        val (steve, alex) = steveAndAlex()
        alex.received()

        steve.runs("/setblock 0 -60 0 stone")
        assertEquals(listOf(CommandMessage("commands.setblock.success", true)), steve.output())
        assertEquals(stone, world.stateAt(BlockPos(0, -60, 0)))
        assertTrue(alex.received().any { idOf(it) == UPDATE_BLOCK })
        steve.runs("/setblock 0 -60 0 stone")
        assertEquals(listOf(CommandMessage("commands.setblock.noChange", false)), steve.output())
        steve.runs("""/setblock 0 -60 0 stone ["no"=1]""")
        assertEquals(listOf(CommandMessage("commands.blockstate.stateError", false, listOf("no", "stone"))), steve.output())
        steve.runs("/fill 0 -60 0 2 -60 2 stone keep")
        assertEquals(listOf(CommandMessage("commands.fill.success", true, listOf("8"))), steve.output())
        steve.runs("/fill 0 -60 0 100 -50 100 stone")
        assertEquals(listOf(CommandMessage("commands.fill.tooManyBlocks", false, listOf("112211", "32768"))), steve.output())

        steve.runs("/testfor @a")
        assertEquals(listOf(CommandMessage("commands.testfor.success", true, listOf("Steve, Alex"))), steve.output())
        steve.runs("/testforblocks 0 -60 0 3 -60 0 10 -60 0")
        assertEquals(listOf(CommandMessage("commands.compare.failed", false)), steve.output())
        steve.runs("/testforblocks 0 -60 0 3 -60 0 10 -60 0 masked")
        assertEquals(listOf(CommandMessage("commands.compare.failed", false)), steve.output())
        steve.runs("/clone 0 -60 0 3 -60 0 10 -60 0")
        steve.runs("/testforblocks 0 -60 0 3 -60 0 10 -60 0")
        assertEquals(listOf(CommandMessage("commands.compare.success", true, listOf("4"))), steve.output())
        steve.runs("/testforblocks 0 -60 0 3 -60 0 10 -60 0 masked")
        assertEquals(listOf(CommandMessage("commands.compare.success", true, listOf("3"))), steve.output())
    }

    @Test
    fun `setmaxplayers sets how many can be on at once, though never fewer than are`() {
        val (steve, _) = steveAndAlex()

        steve.runs("/setmaxplayers 1")
        assertEquals(listOf(CommandMessage("commands.setmaxplayers.success", true, listOf("2")), CommandMessage("commands.setmaxplayers.success.lowerbound", true)), steve.output())
        assertEquals(2, game.maxPlayers)
        steve.runs("/setmaxplayers 10")
        assertEquals(10, game.maxPlayers)
    }

    @Test
    fun `the console shows output in English, with the keys in it filled in`() {
        assertEquals(
            "Set Steve's game mode to Creative Mode",
            english(CommandMessage("commands.gamemode.success.other", true, listOf("%gameMode.creative", "Steve"))),
        )
        assertEquals("Gave Diamond * 3 to Steve", english(CommandMessage("commands.give.success", true, listOf("Diamond", "3", "Steve"))))
        assertEquals("/list", english(CommandMessage("/list", true)))
        assertEquals("§2--- Showing help page 1 of 4 (/help <page>) ---", english(CommandMessage("§2%commands.help.header", true, listOf("1", "4"))))
        assertEquals("§eSets a player's game mode.", english(CommandMessage("§e%commands.gamemode.description", true)))
        assertEquals("Gave Speed * 2 to Alex for 10 seconds", english(CommandMessage("commands.effect.success", true, listOf("%potion.moveSpeed", "2", "Alex", "10"))))
    }

    private fun idOf(packet: ByteArray) = Unpooled.wrappedBuffer(packet).readVarUInt() and 0x3FF

    /** Points a hair apart are the same: a player's eyes and feet are 1.62 apart, which a float doesn't hold exactly. */
    private fun assertNear(expected: Vec3, actual: Vec3) =
        assertTrue(listOf(expected.x - actual.x, expected.y - actual.y, expected.z - actual.z).all { kotlin.math.abs(it) < 0.001f }, "$actual isn't $expected")

    private fun outputOf(packets: List<ByteArray>): List<CommandMessage> {
        val buffer = Unpooled.wrappedBuffer(assertNotNull(packets.lastOrNull { idOf(it) == COMMAND_OUTPUT }, "a command output"))
        buffer.readVarUInt()
        assertEquals("player", buffer.readString())
        assertEquals(ORIGIN, UUID(buffer.readLongLE(), buffer.readLongLE()))
        buffer.readString() // Request ID
        buffer.readLongLE() // Player ID
        assertEquals("alloutput", buffer.readString())
        buffer.readIntLE() // How many times it worked
        return buffer.readList { readMessage() }.also { buffer.readBoolean() }
    }

    private fun ByteBuf.readMessage() = CommandMessage(readString(), readBoolean(), readList { readString() }).also { if (readBoolean()) readString() } // Rawtext

    private companion object {
        /** The UUID the client gives every command it sends in these tests. */
        val ORIGIN = UUID(1, 2)
    }
}
