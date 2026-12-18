package org.koremc.command

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koremc.GameData
import org.koremc.ServerConfig
import org.koremc.Session
import org.koremc.dropBroken
import org.koremc.packetsFor
import org.koremc.protocol.CommandPermission.ADMIN
import org.koremc.protocol.CommandPermission.ANY
import org.koremc.protocol.CommandPermission.GAME_DIRECTORS
import org.koremc.protocol.CommandPermission.OWNER
import org.koremc.protocol.Difficulty
import org.koremc.protocol.GameMode
import org.koremc.protocol.PlaySound
import org.koremc.protocol.ProtocolEnums
import org.koremc.protocol.SetDifficulty
import org.koremc.protocol.UpdateSoftEnumPacket
import org.koremc.protocol.Transfer
import org.koremc.protocol.SetSpawnPosition
import org.koremc.protocol.SetTitle
import org.koremc.protocol.SpawnParticleEffect
import org.koremc.protocol.StopSound
import org.koremc.protocol.Text
import org.koremc.registry.AIR
import org.koremc.registry.BOOK
import org.koremc.registry.BlockState
import org.koremc.registry.Enchantment
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.enchantments
import org.koremc.registry.englishName
import org.koremc.registry.translatedName
import org.koremc.registry.withEnchantments
import org.koremc.showAround
import org.koremc.world.mobDefinition
import org.koremc.world.ARMOR_STAND
import org.koremc.world.STAND_HALF_WIDTH
import org.koremc.world.STAND_HEIGHT
import org.koremc.world.STAND_NAME
import org.koremc.world.BlockBox
import org.koremc.world.Dimension
import org.koremc.world.DAY_LENGTH
import org.koremc.world.EFFECT_KINDS
import org.koremc.world.Edited
import org.koremc.world.EffectLevel
import org.koremc.world.FALLING_BLOCK_SIZE
import org.koremc.world.FillMode
import org.koremc.world.GAME_RULES_IN_USE
import org.koremc.world.GAME_RULE_DEFAULTS
import org.koremc.world.INFINITE_EFFECT
import org.koremc.world.ITEM_SIZE
import org.koremc.world.MAX_Y
import org.koremc.world.MIN_Y
import org.koremc.world.MobKind
import org.koremc.world.PLAYER_EYE_HEIGHT
import org.koremc.world.Vec3
import org.koremc.world.clone
import org.koremc.world.compare
import org.koremc.world.fill
import org.koremc.world.isClear
import org.koremc.world.setWeather
import org.koremc.world.spawnMob
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import org.koremc.world.takeDownPainting
import org.koremc.world.killCart
import org.koremc.world.killBoat
import org.koremc.world.HOOK_HEIGHT
import org.koremc.world.FISHING_HOOK
import org.koremc.world.PAINTING
import org.koremc.world.TNT_HALF_SIZE
import org.koremc.world.TNT
import org.koremc.world.CART_OFFSET
import org.koremc.world.CART_HEIGHT
import org.koremc.world.CART_HALF_WIDTH
import org.koremc.world.BOAT_OFFSET
import org.koremc.world.BOAT_HEIGHT
import org.koremc.world.BOAT_HALF_WIDTH
import org.koremc.landRiders
import org.koremc.plugin.ALL_PLUGINS
import org.koremc.plugin.CommandNode
import org.koremc.plugin.ParamKind
import org.koremc.plugin.PluginCommand
import org.koremc.plugin.PluginParam
import org.koremc.plugin.playerRef
import org.koremc.plugin.vectorOf
import org.koremc.protocol.CommandPermission
import org.koremc.plugin.PluginControl
import org.koremc.plugin.PluginException
import org.koremc.plugin.Reload
import org.koremc.world.DUMMY_CRITERIA
import org.koremc.world.Display
import org.koremc.world.DisplaySlot
import org.koremc.world.Objective
import org.koremc.world.Participant

/** Which Kore this is, as its jar says; run from the build, there's no telling. */
private val KORE_VERSION = listOfNotNull("Kore", Commands::class.java.`package`?.implementationVersion).joinToString(" ")

/** The most of an item `/give` hands out at once. */
private const val MAX_GIVE = 32767

/** The highest aux value an item can have. */
private const val MAX_DATA = 32767

/** How many lines of usage each page of `/help` shows. */
private const val HELP_PAGE_LINES = 7

/** How far from the middle of the world anything can go, across. */
private const val WORLD_EDGE = 30_000_000f

/** The times of day `/time set` takes by name, in ticks into the day, which starts at sunrise. */
private val TIMES_OF_DAY = mapOf("day" to 1000, "noon" to 6000, "sunset" to 12000, "night" to 13000, "midnight" to 18000, "sunrise" to 23000)

/** The longest `/weather` sets the weather for, in ticks. */
private const val MAX_WEATHER_TICKS = 1_000_000

/** The game rule for day turning to night, and the time of day `/daylock` locks the day at: an hour before noon. */
private const val DAYLIGHT_CYCLE = "dodaylightcycle"
private const val LOCKED_TIME = 5000

/** The game's names for the kinds of entity commands pick out besides players, and what those that aren't items are called. */
private const val ITEM_TYPE = "minecraft:item"
private const val ORB_TYPE = "minecraft:xp_orb"
private const val ORB_NAME = "Experience Orb"
private const val FALLING_BLOCK_TYPE = "minecraft:falling_block"
private const val FALLING_BLOCK_NAME = "Falling Block"
private const val BOAT_NAME = "Boat"
private const val CART_NAME = "Minecart"
private const val TNT_NAME = "Primed TNT"
private const val PAINTING_NAME = "Painting"
private const val HOOK_NAME = "Fishing Hook"

/** How far up something other than a player its eyes are, as a share of its height. */
private const val EYES_UP = 0.85f

/** How long `/effect` gives an effect for if it doesn't say, the most it gives one for, in seconds, and the strongest it gives one at. */
private const val DEFAULT_EFFECT_SECONDS = 30
private const val MAX_EFFECT_SECONDS = 1_000_000
private const val MAX_AMPLIFIER = 255

private const val TICKS_PER_SECOND = 20

/** How far a sound at full volume carries, in blocks, a louder one further, and how far beside a player one too far away for them comes from. */
private const val SOUND_RANGE = 16f
private const val SOUND_BESIDE = 2f

/**
 * Items the creative inventory leaves out that commands still hand out:
 * command and structure blocks, barriers and light blocks, the bosses'
 * spawn eggs, the petrified oak slab and the like.
 */
/** The port `/transfer` sends a player to when it isn't given one: the game's own. */
private const val DEFAULT_PORT = 19132

/** Kore's own: `/transfer` moved a player to another world the server plays, or couldn't. */
private const val MOVED = "commands.transferserver.world"
private const val CANT_MOVE = "commands.transferserver.world.failed"

private val COMMAND_ONLY_ITEMS = listOf(
    "command_block", "chain_command_block", "repeating_command_block", "command_block_minecart", "structure_block",
    "structure_void", "jigsaw", "barrier", "border_block", "allow", "deny", "frosted_ice", "ender_dragon_spawn_egg",
    "wither_spawn_egg", "filled_map", "lodestone_compass", "petrified_oak_slab",
) + (0..15).map { "light_block_$it" }

/**
 * The game's commands that Kore has, as the game writes them, with what
 * each does. Players run them from the chat, and the console as the
 * server's owner. The commands an operator may run that a player may not,
 * and whose they are, are in [operators]; [shutDown] stops the server.
 */
class Commands(
    private val config: ServerConfig,
    home: GameData,
    /** Every player's session. */
    private val sessions: () -> Collection<Session>,
    val operators: Operators = Operators(),
    private val shutDown: () -> Unit = {},
    /** The plugins, which `/about` lists and `/reload` reloads. */
    private val plugins: PluginControl = PluginControl.NONE,
    /** The players let in while the allowlist is on. */
    val allowlist: Allowlist = Allowlist(onlineMode = config.onlineMode),
    /** The world's files, which `save hold` keeps still for a backup to copy. */
    private val backup: Backup = Backup.NONE,
    /** Every world the server plays, by name, which `/transfer` moves players to. */
    private val worlds: Map<String, GameData> = emptyMap(),
) {
    /** The game as the overworld of the world players join has it, where the console runs commands. */
    private val firstWorld = home.overworld

    /** The game as the overworld of the world the command runs in has it. */
    private var home = firstWorld

    /** The game as the dimension the command runs in has it: the player's running it, or the overworld. */
    private var game = this.home

    private val world get() = game.world

    /** The world's scoreboard, which `/scoreboard` changes. */
    private val board get() = world.scoreboard

    /** The players in the world the command runs in, which selectors pick from. */
    private val players get() = sessions().filter { it.isInGame && it.home === home }

    /** Every player in the game, in any world. */
    private val everyone get() = sessions().filter { it.isInGame }

    private val gameModes = EnumType("GameMode", listOf("default", "creative", "spectator", "survival", "adventure", "d", "c", "s", "a"))
    private val booleans = EnumType("Boolean", listOf("true", "false"))
    private val facing = EnumType("TeleportFacing", listOf("facing"))
    private val timeSet = EnumType("TimeSet", listOf("set"))
    private val query = EnumType("Query", listOf("query"))
    private val timesOfDay = EnumType("TimeSpec", TIMES_OF_DAY.keys.toList())
    private val timeQueries = EnumType("TimeQuery", listOf("daytime", "gametime", "day"))
    private val weathers = EnumType("WeatherType", listOf("clear", "rain", "thunder"))
    private val setBlockModes = EnumType("SetBlockMode", listOf("destroy", "keep", "replace"))
    private val fillModes = EnumType("FillMode", listOf("destroy", "hollow", "keep", "outline", "replace"))
    private val replaceMode = EnumType("ReplaceMode", listOf("replace"))
    private val maskModes = EnumType("MaskMode", listOf("masked", "replace"))
    private val filteredMode = EnumType("FilteredMode", listOf("filtered"))
    private val cloneModes = EnumType("CloneMode", listOf("force", "move", "normal"))

    /** The blocks, which the client completes by their short names, as it does items. */
    /** The tags there are, which the client offers as `/tag`'s names as they're given. */
    private val tagNames = SoftEnumType(TAG_NAMES, emptyList(), anyWord = true)

    private val blockNames = SoftEnumType("Block", world.blocks.states.map { it.name.removePrefix("minecraft:") }.distinct().sorted(), namespace = "minecraft")

    private val effectNames = EnumType("Effect", EFFECT_KINDS.map { it.name })
    private val clearWord = EnumType("ClearEffects", listOf("clear"))
    private val infiniteWord = EnumType("InfiniteDuration", listOf("infinite"))
    private val difficulties = EnumType("Difficulty", listOf("peaceful", "easy", "normal", "hard", "p", "e", "n", "h"))
    private val titleClear = EnumType("TitleClear", listOf("clear"))
    private val titleReset = EnumType("TitleReset", listOf("reset"))
    private val titleSet = EnumType("TitleSet", listOf("title", "subtitle", "actionbar"))
    private val titleTimes = EnumType("TitleTimes", listOf("times"))
    private val compareModes = EnumType("TestForBlocksMode", listOf("all", "masked"))

    /**
     * The game rules `/gamerule` offers, those that do something in Kore,
     * on or off apart from those that are numbers, as commands write them:
     * in lower case, as the client takes no keyword in a command that isn't.
     */
    private val rulesInUse = GAME_RULE_DEFAULTS.filterKeys { it in GAME_RULES_IN_USE }
    private val switchRules = EnumType("BoolGameRule", rulesInUse.filterValues { it is Boolean }.keys.map { it.lowercase() })
    private val numberRules = EnumType("IntGameRule", rulesInUse.filterValues { it is Int }.keys.map { it.lowercase() })

    /** The enchantments, by the names the game's commands call them, which leave the curses' `_curse` off. */
    private val enchantmentNames = game.enchantments.all.associateBy { it.name.removeSuffix("_curse") }
    private val enchants = EnumType("Enchant", enchantmentNames.keys.sorted())

    /**
     * The items commands hand out: those in the creative inventory, and the
     * few only commands do. The rest of the item list is blocks' own items,
     * like a wall sign or a crop, and Education Edition's. The client
     * completes them by their short names, as it does in the game, and
     * takes them with the namespace too.
     */
    private val items = SoftEnumType(
        "Item",
        (game.creative.items.map { it.stack.item.name } + COMMAND_ONLY_ITEMS.map { "minecraft:$it" }.filter { game.items[it] != null })
            .map { it.removePrefix("minecraft:") }.distinct().sorted(),
        namespace = "minecraft",
    )

    /** The mobs Kore has, which `/summon` makes, by their short names. */
    private val entityTypes = SoftEnumType("EntityType", MobKind.entries.map { it.commandName.removePrefix("minecraft:") }.sorted(), namespace = "minecraft")

    /** The commands plugins registered, by name, with what each of their ways to write it runs. */
    private val pluginCommands = HashMap<String, Command>()

    val map = CommandMap(vanilla(), config.allowCheats)

    /** Runs [line] for [source]. */
    fun run(source: CommandSource, line: String): CommandResult = within(source) { map.run(source, line) }

    /** Does [work] in the world and dimension [source] is in: the one `/execute` took it to, or a player's own. */
    private fun <T> within(source: CommandSource, work: () -> T): T {
        val before = game
        val beforeHome = home
        when (source) {
            is ExecuteSource -> {
                home = source.home ?: home
                game = home.inside(source.dimension) ?: home
            }
            is ConsoleSource -> source.home?.let {
                home = it.overworld
                game = home
            }
            else -> (source.entity as? Session)?.let {
                home = it.home
                game = home.inside(it.world)
            }
        }
        try {
            return work()
        } finally {
            game = before
            home = beforeHome
        }
    }

    private fun vanilla(): List<Command> {
        val commands = listOf(
            list(), me(), tell(), tellRaw(), say(), title(), titleRaw(), gameMode(), give(), clear(), teleport(), kill(), effect(), xp(), enchant(),
            time(), weather(), toggleDownfall(), dayLock(), difficulty(), gameRule(), setWorldSpawn(), spawnPoint(), clearSpawnPoint(),
            setBlock(), fill(), clone(), testForBlock(), testForBlocks(), testFor(), playSound(), stopSound(), particle(), summon(),
            tag(), execute(), kick(), op(), deop(), permission(), allowlist(), setMaxPlayers(), stop(), save(), transfer(), changeSetting(), scoreboard(),
        ) + listOfNotNull(about().takeIf { config.koreCommands.about }, reload().takeIf { config.koreCommands.reload })
        val all = commands + fromPlugins(commands.flatMap { listOf(it.name) + it.aliases }.toSet() + setOf("help", "?"))
        return all + help(all.flatMap { listOf(it.name) + it.aliases } + listOf("help", "?"))
    }

    /**
     * The commands plugins registered, each going by its name without its
     * namespace too, unless the game, Kore, or a plugin before it has
     * that name, [taken].
     */
    private fun fromPlugins(taken: Set<String>): List<Command> {
        val shortNames = taken.toMutableSet()
        return plugins.commands.map { registered ->
            val aliases = listOf(registered.shortName).filter { shortNames.add(it) }
            val overloads = mutableListOf<Overload>()
            fun walk(node: CommandNode, before: List<Param>, path: List<String>, values: List<PluginParam>, permission: CommandPermission, cheat: Boolean) {
                val here = before + node.mandatory.map { required(it.name, paramType(it, registered)) }
                val valuesHere = values + node.mandatory
                // Subcommands first, so a word that picks one isn't read as an optional parameter.
                for (sub in node.subcommands) {
                    val word = required(sub.word!!, EnumType("${registered.name}.${(path + sub.word).joinToString(".")}", listOf(sub.word)))
                    walk(sub, here + word, path + sub.word, valuesHere, sub.permission ?: permission, sub.cheats ?: cheat)
                }
                if (node.callback == null) return
                val params = valuesHere + node.optional
                overloads += Overload(here + node.optional.map { optional(it.name, paramType(it, registered)) }, permission, cheat) {
                    val answer = plugins.runCommand(registered, path, originOf(source), JsonArray(params.map { argument(it) }), home.name.ifEmpty { config.level })
                    when {
                        !answer.success -> error(answer.message?.ifBlank { null } ?: "/${registered.name} failed")
                        answer.message.isNullOrEmpty() -> successes++
                        else -> success(answer.message)
                    }
                }
            }
            walk(registered.root, emptyList(), emptyList(), emptyList(), registered.permission, registered.cheats)
            Command(
                registered.name,
                // As it's listed to those who may run any of it, and a cheat only if every way to write it is.
                permission = overloads.minOf { it.permission ?: registered.permission },
                cheat = overloads.all { it.cheat ?: registered.cheats },
                overloads = overloads,
                aliases = aliases,
                description = registered.description,
            ).also { pluginCommands[registered.name] = it }
        }
    }

    /** What a plugin command's [param] takes, as Kore reads it. */
    private fun paramType(param: PluginParam, command: PluginCommand): ParamType = when (param.kind) {
        ParamKind.BOOLEAN -> booleans
        ParamKind.INTEGER -> IntType
        ParamKind.FLOAT -> FloatType
        ParamKind.STRING -> StringType
        ParamKind.ENTITY_SELECTOR, ParamKind.PLAYER_SELECTOR -> TargetType
        ParamKind.LOCATION -> PositionType
        ParamKind.BLOCK_LOCATION -> BlockPositionType
        ParamKind.BLOCK_TYPE -> blockNames
        ParamKind.ITEM_TYPE -> items
        ParamKind.ENTITY_TYPE -> entityTypes
        ParamKind.ENUM -> EnumType(param.enumName!!, command.enums.getValue(param.enumName))
        ParamKind.MESSAGE -> MessageType
        ParamKind.JSON -> JsonType
    }

    /** Whoever ran a plugin's command, as Script API's `CustomCommandOrigin`. */
    private fun originOf(source: CommandSource): JsonObject = when (val entity = source.entity) {
        is Session -> JsonObject(mapOf("sourceType" to JsonPrimitive("Entity"), "sourceEntity" to playerRef(entity)))
        else -> JsonObject(mapOf("sourceType" to JsonPrimitive("Server")))
    }

    /** The value [param] took, as the plugin's callback is given it, or null, left out. */
    private fun CommandCall.argument(param: PluginParam): JsonElement {
        if (!has(param.name)) return JsonNull
        val name = param.name
        return when (param.kind) {
            ParamKind.BOOLEAN -> JsonPrimitive(string(name) == "true")
            ParamKind.INTEGER -> JsonPrimitive(int(name))
            ParamKind.FLOAT -> JsonPrimitive(value(name) as Double)
            ParamKind.STRING, ParamKind.MESSAGE, ParamKind.ENUM -> JsonPrimitive(string(name))
            ParamKind.JSON -> {
                val parsed = try {
                    Json.parseToJsonElement(string(name).ifBlank { fail("commands.tellraw.error.noData") })
                } catch (e: SerializationException) {
                    fail("commands.tellraw.jsonStringException")
                }
                JsonObject(mapOf("\$json" to parsed))
            }
            // Plugins have players so far, so a selector picks those.
            ParamKind.PLAYER_SELECTOR, ParamKind.ENTITY_SELECTOR -> JsonArray(players(name).map(::playerRef))
            ParamKind.LOCATION -> vectorOf(point(name))
            ParamKind.BLOCK_LOCATION -> block(name).let { JsonObject(mapOf("x" to JsonPrimitive(it.x), "y" to JsonPrimitive(it.y), "z" to JsonPrimitive(it.z))) }
            ParamKind.BLOCK_TYPE -> JsonObject(mapOf("\$blockType" to JsonPrimitive("minecraft:${string(name)}")))
            ParamKind.ITEM_TYPE -> JsonObject(mapOf("\$itemType" to JsonPrimitive(itemName(string(name)))))
            ParamKind.ENTITY_TYPE -> JsonObject(mapOf("\$entityType" to JsonPrimitive("minecraft:${string(name)}")))
        }
    }

    /**
     * Lists the commands, or how to write one. The client has a `/help` of
     * its own, which lists the commands it's been sent along with its own,
     * like `/gametips`, so players' clients don't hear of this one: sent it,
     * the client loses track of its own commands. The console runs it.
     */
    private fun help(names: List<String>) = command("help", ANY, cheat = false, aliases = listOf("?"), sentToClients = false) {
        overload(optional("command", EnumType("CommandName", names.sorted()))) {
            val name = stringOrNull("command") ?: return@overload helpPage(1)
            val command = map.find(name, source.permission) ?: fail("commands.generic.unknown", name)
            // In yellow, the command, with any other names, and what it does; then each way to write it.
            if (command.aliases.isEmpty()) success("§e${command.name}:") else success("§e%commands.help.command.aliases", command.name, command.aliases.joinToString(", "))
            // Kore's own commands describe themselves, as the client's language has nothing for them.
            success(if (command.description.startsWith("commands.")) "§e%${command.description}" else "§e${command.description}")
            success("commands.generic.usage.noparam")
            map.usagesFor(command, source.permission).forEach { success("- $it") }
        }
        overload(required("page", IntType)) { helpPage(int("page")) }
    }

    /** A page of the usage of every command the player may run, the last if there aren't that many. */
    private fun CommandCall.helpPage(page: Int) {
        val lines = map.runnableBy(source.permission).flatMap { map.usagesFor(it, source.permission) }
        val pages = (lines.size + HELP_PAGE_LINES - 1) / HELP_PAGE_LINES
        val shown = page.coerceIn(1, maxOf(pages, 1))
        success("§2%commands.help.header", shown, pages)
        lines.drop((shown - 1) * HELP_PAGE_LINES).take(HELP_PAGE_LINES).forEach { success(it) }
        success("§2%commands.help.footer")
    }

    private fun list() = command("list", ANY, cheat = false) {
        overload {
            val names = everyone.map { it.name }
            success("commands.players.list", names.size, game.maxPlayers)
            success("commands.players.list.names", names.joinToString(", "))
        }
    }

    private fun me() = command("me", ANY, cheat = false) {
        overload(required("message", MessageType)) {
            tellEveryone(Text(Text.TRANSLATION, "%chat.type.emote", parameters = listOf(source.name, expand(string("message"))), needsTranslation = true, xuid = xuidOf(source)))
            successes++
        }
    }

    /** A private message, which the players it's for see in grey italics, as does whoever sent it. */
    private fun tell() = command("tell", ANY, cheat = false, aliases = listOf("w", "msg")) {
        overload(required("target", TargetType), required("message", MessageType)) {
            val targets = players("target").filter { it !== source.entity }.ifEmpty { fail("commands.message.sameTarget") }
            val message = expand(string("message"))
            for (target in targets) {
                target.message(Text(Text.TRANSLATION, "§7§o%commands.message.display.incoming", parameters = listOf(source.name, message), needsTranslation = true, xuid = xuidOf(source)))
                val sender = source.entity as? Session
                if (sender == null) {
                    success("commands.message.display.outgoing", target.name, message)
                } else {
                    sender.message(Text(Text.TRANSLATION, "§7§o%commands.message.display.outgoing", parameters = listOf(target.name, message), needsTranslation = true))
                    successes++
                }
            }
        }
    }

    private fun say() = command("say", GAME_DIRECTORS, cheat = false) {
        overload(required("message", MessageType)) {
            tellEveryone(Text(Text.TRANSLATION, "%chat.type.announcement", parameters = listOf(source.name, expand(string("message"))), needsTranslation = true, xuid = xuidOf(source)))
            successes++
        }
    }

    private fun gameMode() = command("gamemode", GAME_DIRECTORS, cheat = true) {
        overload(required("gameMode", gameModes), optional("player", TargetType)) { setGameMode(checkNotNull(gameModeNamed(string("gameMode")))) }
        overload(required("gameMode", IntType), optional("player", TargetType)) {
            val id = int("gameMode")
            setGameMode(GameMode.entries.find { it.id == id } ?: fail("commands.gamemode.fail.invalid", id))
        }
    }

    /**
     * Puts the players the command names, or whoever ran it, in [mode]. The
     * default game mode is the world's. Someone else's player hears theirs
     * changed.
     */
    private fun CommandCall.setGameMode(mode: GameMode) {
        val resolved = if (mode == GameMode.DEFAULT) config.gameMode else mode
        val modeName = "%gameMode.${resolved.name.lowercase()}"
        for (target in playersOrSelf("player")) {
            // A plugin can keep someone in the mode they have.
            if (!target.changeGameMode(resolved)) continue
            if (target === source.entity) {
                success("commands.gamemode.success.self", modeName)
            } else {
                success("commands.gamemode.success.other", modeName, target.name)
                target.message(Text(Text.TRANSLATION, "%gameMode.changed", parameters = listOf(modeName), needsTranslation = true))
            }
        }
    }

    private fun give() = command("give", GAME_DIRECTORS, cheat = true) {
        overload(required("player", TargetType), required("itemName", items), optional("amount", IntType), optional("data", IntType)) {
            val targets = players("player")
            val amount = intOr("amount", 1)
            if (amount < 1) fail("commands.generic.num.tooSmall", amount, 1)
            if (amount > MAX_GIVE) fail("commands.generic.num.tooBig", amount, MAX_GIVE)
            val data = intOr("data", 0)
            if (data < 0) fail("commands.generic.num.tooSmall", data, 0)
            if (data > MAX_DATA) fail("commands.generic.num.tooBig", data, MAX_DATA)
            val name = itemName(string("itemName"))
            val stack = game.items.of(name, amount, data) ?: fail("commands.give.item.notFound", name)
            for (target in targets) {
                target.give(stack)
                success("commands.give.success", stack.item.displayName, amount, target.name)
                if (target !== source.entity) target.message(Text(Text.TRANSLATION, "%commands.give.successRecipient", parameters = listOf(stack.item.displayName, amount.toString()), needsTranslation = true))
            }
        }
    }

    /**
     * Takes items from the players the command names, or whoever ran it:
     * everything, or those of one item, and one variant of it, up to a
     * number of them. Taking none counts them instead.
     */
    private fun clear() = command("clear", GAME_DIRECTORS, cheat = true) {
        overload(optional("player", TargetType), optional("itemName", items), optional("data", IntType), optional("maxCount", IntType)) {
            val item = stringOrNull("itemName")?.let(::itemName)
            val data = intOr("data", -1)
            val maxCount = intOr("maxCount", -1)
            for (target in playersOrSelf("player")) {
                val count = target.clearItems(maxCount) { (item == null || it.item.name == item) && (data == -1 || it.aux == data) }
                when {
                    count == 0 -> error("commands.clear.failure.no.items", target.name)
                    maxCount == 0 -> success("commands.clear.testing", target.name, count)
                    else -> success("commands.clear.success", target.name, count)
                }
            }
        }
    }

    /**
     * Moves players and other entities, the one running the command or those
     * it names: to a point, a player turned the way the command says or
     * looking at a point or entity, or to another entity. Checking for
     * blocks leaves each where it is if it wouldn't fit where it's going.
     */
    private fun teleport() = command("teleport", GAME_DIRECTORS, cheat = true, aliases = listOf("tp"), description = "commands.tp.description") {
        val victim = required("victim", TargetType)
        val toPoint = required("destination", PositionType)
        val toEntity = required("destination", TargetType)
        val yRot = optional("yRot", RelativeFloatType)
        val xRot = optional("xRot", RelativeFloatType)
        val facingWord = required("facing", facing)
        val lookAtPoint = required("lookAtPosition", PositionType)
        val lookAtEntity = required("lookAtEntity", TargetType)
        val check = optional("checkForBlocks", booleans)
        val force = optional("forceProvidedPositionOnDimensionChange", booleans)

        overload(toPoint, check, force) { teleport(self(), point("destination")) }
        overload(toPoint, yRot, xRot, check, force) { teleport(self(), point("destination"), turnedBy()) }
        overload(toPoint, facingWord, lookAtPoint, check, force) { teleport(self(), point("destination"), lookingAt(point("lookAtPosition"))) }
        overload(toPoint, facingWord, lookAtEntity, check, force) { teleport(self(), point("destination"), lookingAt(eyesOf(onlyEntity("lookAtEntity")))) }
        overload(victim, toPoint, yRot, xRot, check, force) { teleport(entities("victim"), point("destination"), turnedBy()) }
        overload(victim, toPoint, check, force) { teleport(entities("victim"), point("destination")) }
        overload(victim, toPoint, facingWord, lookAtPoint, check, force) { teleport(entities("victim"), point("destination"), lookingAt(point("lookAtPosition"))) }
        overload(victim, toPoint, facingWord, lookAtEntity, check, force) {
            teleport(entities("victim"), point("destination"), lookingAt(eyesOf(onlyEntity("lookAtEntity"))))
        }
        overload(toEntity) { teleportTo(self(), onlyEntity("destination")) }
        overload(victim, toEntity, check, force) { teleportTo(entities("victim"), onlyEntity("destination")) }
    }

    /** How a teleport turns a player: from how they face now to how they'll face. */
    private fun interface Turn {
        fun of(player: Session, at: Vec3): Pair<Float, Float>
    }

    /** Turned by the command's `yRot` and `xRot`, each as it is or from where the player looks now. */
    private fun CommandCall.turnedBy() = Turn { player, _ ->
        val yaw = relative("yRot")?.from(player.yaw.toDouble())?.toFloat() ?: player.yaw
        val pitch = relative("xRot")?.from(player.pitch.toDouble())?.toFloat()?.coerceIn(-90f, 90f) ?: player.pitch
        yaw to pitch
    }

    /** Turned to look at [target] from their eyes once they're there. */
    private fun lookingAt(target: Vec3) = Turn { _, at ->
        val dx = (target.x - at.x).toDouble()
        val dy = (target.y - (at.y + PLAYER_EYE_HEIGHT)).toDouble()
        val dz = (target.z - at.z).toDouble()
        Math.toDegrees(atan2(-dx, dz)).toFloat() to Math.toDegrees(-atan2(dy, sqrt(dx * dx + dz * dz))).toFloat()
    }

    /** Where [entity] looks from: a player's eyes, and anything else's, most of the way up it. */
    private fun eyesOf(entity: Selectable) =
        Vec3(entity.feet.x, entity.feet.y + if (entity.isPlayer) PLAYER_EYE_HEIGHT else entity.height * EYES_UP, entity.feet.z)

    private fun CommandCall.teleport(victims: List<Selectable>, to: Vec3, turn: Turn = Turn { player, _ -> player.yaw to player.pitch }) {
        if (abs(to.x) > WORLD_EDGE || abs(to.z) > WORLD_EDGE) fail("commands.tp.outOfWorld")
        val coordinates = listOf(to.x, to.y, to.z).map { String.format(Locale.ROOT, "%.2f", it) }
        val moved = mutableListOf<String>()
        for (victim in victims) {
            if (!fits(victim, to)) {
                error("commands.tp.safeTeleportFail", victim.name, coordinates.joinToString(", "))
                continue
            }
            when (victim) {
                is Session -> turn.of(victim, to).let { (yaw, pitch) -> victim.teleport(to, yaw, pitch) }
                is WorldEntity -> victim.teleport(to)
            }
            moved += victim.name
        }
        if (moved.isNotEmpty()) success("commands.tp.success.coordinates", moved.joinToString(", "), coordinates[0], coordinates[1], coordinates[2])
    }

    private fun CommandCall.teleportTo(victims: List<Selectable>, destination: Selectable) {
        val moved = mutableListOf<String>()
        for (victim in victims) {
            if (!fits(victim, destination.feet)) {
                error("commands.tp.safeTeleportFail", victim.name, destination.name)
                continue
            }
            when (victim) {
                is Session -> victim.teleport(destination.feet, victim.yaw, victim.pitch)
                is WorldEntity -> victim.teleport(destination.feet)
            }
            moved += victim.name
        }
        if (moved.isNotEmpty()) success("commands.tp.success", moved.joinToString(", "), destination.name)
    }

    /** Whether [victim] fits at [feet], or the command doesn't care. */
    private fun CommandCall.fits(victim: Selectable, feet: Vec3) = stringOrNull("checkForBlocks") != "true" || world.isClear(feet, victim.width, victim.height)

    /**
     * Kills what the command names, or whoever ran it. A player dies, as
     * they would however they died, unless they're in creative, where
     * nothing kills them, and anything else is simply gone.
     */
    private fun kill() = command("kill", GAME_DIRECTORS, cheat = true) {
        overload(optional("target", TargetType)) {
            val killed = mutableListOf<String>()
            for (target in if (has("target")) entities("target") else self()) {
                when (target) {
                    is Session -> if (!target.kill()) {
                        error("commands.kill.attemptKillPlayerCreative")
                        continue
                    }
                    is WorldEntity -> target.remove()
                }
                killed += target.name
            }
            if (killed.isNotEmpty()) success("commands.kill.successful", killed.joinToString(", "))
        }
    }

    /**
     * Puts a block in place of the one at a point, with the states the
     * command gives, the rest as the block's default: replacing it, breaking
     * it, as mined, or only if it's air.
     */
    private fun setBlock() = command("setblock", GAME_DIRECTORS, cheat = true) {
        val position = required("position", BlockPositionType)
        val tileName = required("tileName", blockNames)
        val mode = optional("oldBlockHandling", setBlockModes)
        overload(position, tileName, required("blockStates", BlockStatesType), mode) { setBlock() }
        overload(position, tileName, mode) { setBlock() }
    }

    private fun CommandCall.setBlock() {
        val pos = block("position")
        if (pos.y !in MIN_Y..MAX_Y) fail("commands.setblock.outOfWorld")
        val edited = world.fill(BlockBox(pos, pos), blockState("tileName", "blockStates"), fillMode())
        if (edited.count == 0) fail("commands.setblock.noChange")
        show(edited)
        success("commands.setblock.success")
    }

    /**
     * Fills a box with a block, with the states the command gives: all of
     * it, breaking what was there, as mined, only the air in it, its outside
     * with air within, or its outside alone; or replacing only one block in
     * it, with the states the command gives, or any of its states.
     */
    private fun fill() = command("fill", GAME_DIRECTORS, cheat = true) {
        val from = required("from", BlockPositionType)
        val to = required("to", BlockPositionType)
        val tileName = required("tileName", blockNames)
        val states = required("blockStates", BlockStatesType)
        val mode = optional("oldBlockHandling", fillModes)
        val replace = required("oldBlockHandling", replaceMode)
        val replaceTileName = optional("replaceTileName", blockNames)
        val replaceStates = optional("replaceBlockStates", BlockStatesType)
        overload(from, to, tileName, states, mode) { fill() }
        overload(from, to, tileName, mode) { fill() }
        overload(from, to, tileName, states, replace, replaceTileName, replaceStates) { fill() }
        overload(from, to, tileName, replace, replaceTileName, replaceStates) { fill() }
    }

    private fun CommandCall.fill() {
        val box = BlockBox(block("from"), block("to"))
        val limit = config.commandLimits.fill
        if (limit != null && box.volume > limit) fail("commands.fill.tooManyBlocks", box.volume, limit)
        if (!box.inWorld) fail("commands.fill.outOfWorld")
        val state = blockState("tileName", "blockStates")
        val replacing = if (has("replaceTileName")) blockFilter("replaceTileName", "replaceBlockStates") else { _ -> true }
        val edited = world.fill(box, state, fillMode(), replacing)
        if (edited.count == 0) fail("commands.fill.failed")
        show(edited)
        success("commands.fill.success", edited.count)
    }

    /** How the command handles the blocks already where it puts its own: replacing them, unless it says otherwise. */
    private fun CommandCall.fillMode() = stringOrNull("oldBlockHandling")?.let { FillMode.valueOf(it.uppercase()) } ?: FillMode.REPLACE

    /**
     * Copies the blocks in a box so its lowest corner goes to a point: all
     * of them, those that aren't air, or only one block, with the states the
     * command gives, or any of its states. Moving them leaves air where they
     * were. The boxes can only overlap if the command forces it.
     */
    private fun clone() = command("clone", GAME_DIRECTORS, cheat = true) {
        val begin = required("begin", BlockPositionType)
        val end = required("end", BlockPositionType)
        val destination = required("destination", BlockPositionType)
        overload(begin, end, destination, optional("maskMode", maskModes), optional("cloneMode", cloneModes)) { clone() }
        overload(begin, end, destination, required("maskMode", filteredMode), required("cloneMode", cloneModes), required("tileName", blockNames), optional("blockStates", BlockStatesType)) {
            clone()
        }
    }

    private fun CommandCall.clone() {
        val source = BlockBox(block("begin"), block("end"))
        val target = source.movedTo(block("destination"))
        val limit = config.commandLimits.clone
        if (limit != null && source.volume > limit) fail("commands.clone.tooManyBlocks", source.volume, limit)
        if (!source.inWorld || !target.inWorld) fail("commands.generic.outOfWorld")
        val mode = stringOrNull("cloneMode") ?: "normal"
        if (mode != "force" && source.overlaps(target)) fail("commands.clone.noOverlap")
        val copies: (BlockState) -> Boolean = when (stringOrNull("maskMode")) {
            "masked" -> { state -> state.name != AIR }
            "filtered" -> blockFilter("tileName", "blockStates")
            else -> { _ -> true }
        }
        val edited = world.clone(source, target.min, move = mode == "move", game.items, copies)
        if (edited.count == 0) fail("commands.clone.failed")
        show(edited)
        success("commands.clone.success", edited.count)
    }

    /** Says whether the block at a point is the one the command names, with the states it gives, if any. */
    private fun testForBlock() = command("testforblock", GAME_DIRECTORS, cheat = true) {
        overload(required("position", BlockPositionType), required("tileName", blockNames), optional("blockStates", BlockStatesType)) {
            val pos = block("position")
            if (pos.y !in MIN_Y..MAX_Y) fail("commands.testforblock.outOfWorld")
            val there = world.stateAt(pos)?.name.orEmpty().removePrefix("minecraft:")
            if (there != string("tileName")) fail("commands.testforblock.failed.tile", pos.x, pos.y, pos.z, there, string("tileName"))
            if (!blockFilter("tileName", "blockStates")(world.stateAt(pos)!!)) fail("commands.testforblock.failed.data", pos.x, pos.y, pos.z)
            success("commands.testforblock.success", pos.x, pos.y, pos.z)
        }
    }

    /**
     * The state of the block the parameter called [name] names, with the
     * states the one called [statesName] gives, and the rest as the block's
     * default. A state the block doesn't have, or a value of the wrong kind
     * or not one it can take, fails the command.
     */
    private fun CommandCall.blockState(name: String, statesName: String): BlockState {
        val block = "minecraft:" + string(name)
        val default = world.blocks.defaultOf(block) ?: fail("commands.setblock.notFound", string(name))
        val given = blockStatesOrNull(statesName) ?: return default
        val properties = HashMap<String, Any>(default.properties)
        for ((state, value) in given) properties[state] = stateValue(block, default, state, value)
        return world.blocks.find(block, properties) ?: run {
            val states = world.blocks.states.filter { it.name == block }
            fail("commands.blockstate.valueError", given.keys.firstOrNull { key -> states.none { it.properties[key] == properties[key] } } ?: given.keys.first())
        }
    }

    /**
     * Whether a block is the one the parameter called [name] names, with the
     * states the one called [statesName] gives, whatever its others are, or
     * in any of its states, if it gives none.
     */
    private fun CommandCall.blockFilter(name: String, statesName: String): (BlockState) -> Boolean {
        val block = "minecraft:" + string(name)
        val default = world.blocks.defaultOf(block) ?: fail("commands.setblock.notFound", string(name))
        val wanted = blockStatesOrNull(statesName).orEmpty().mapValues { (state, value) -> stateValue(block, default, state, value) }
        return { it.name == block && wanted.all { (state, value) -> it.properties[state] == value } }
    }

    /**
     * [value], as the state [state] of [block] takes it: text, a whole
     * number, or true or false, which the game keeps as 1 or 0, and takes
     * written so too.
     */
    private fun CommandCall.stateValue(block: String, default: BlockState, state: String, value: Any): Any {
        val current = default.properties[state] ?: fail("commands.blockstate.stateError", state, block.removePrefix("minecraft:"))
        return when (current) {
            is String -> value as? String
            is Int -> value as? Int
            is Byte -> when (value) {
                is Boolean -> (if (value) 1 else 0).toByte()
                is Int -> value.takeIf { it == 0 || it == 1 }?.toByte()
                else -> null
            }
            else -> null
        } ?: fail("commands.blockstate.typeError", state)
    }

    /**
     * Shows everyone with the chunks the blocks a command [edited], drops
     * what it broke, as mined, and closes what anyone had open among them.
     */
    private fun show(edited: Edited) {
        val changes = edited.changes
        sessions().filter { it.isInGame }.showAround(world.packetsFor(changes))
        changes.broken.forEach { (pos, broken) -> game.dropBroken(pos, broken, harvested = true) }
        val changed = (changes.broken.keys + changes.reshaped).toSet()
        players.forEach { it.containerBroke(changed) }
    }

    /**
     * Gives experience to the players the command names, or whoever ran it:
     * points, which can't be fewer than none, or levels, written with an
     * `L`, which can, to take levels away.
     */
    private fun xp() = command("xp", GAME_DIRECTORS, cheat = true) {
        overload(required("amount", IntType), optional("player", TargetType)) {
            val amount = int("amount")
            if (amount < 0) fail("commands.xp.failure.widthdrawXp")
            for (target in playersOrSelf("player")) {
                target.addExperience(amount)
                success("commands.xp.success", amount, target.name)
            }
        }
        overload(required("amount", SuffixedIntType("L")), optional("player", TargetType)) {
            val levels = int("amount")
            for (target in playersOrSelf("player")) {
                target.addLevels(levels)
                if (levels < 0) success("commands.xp.success.negative.levels", -levels, target.name) else success("commands.xp.success.levels", levels, target.name)
            }
        }
    }

    /**
     * Enchants what the players the command names hold, by the
     * enchantment's number or name, at a level it goes to, 1 if the command
     * doesn't say. It must go on the item, and with what's on it already,
     * whose level of it it replaces.
     */
    private fun enchant() = command("enchant", GAME_DIRECTORS, cheat = true) {
        overload(required("player", TargetType), required("enchantmentId", IntType), optional("level", IntType)) {
            val id = int("enchantmentId")
            enchant(game.enchantments[id] ?: fail("commands.enchant.notFound", id))
        }
        overload(required("player", TargetType), required("enchantmentName", enchants), optional("level", IntType)) {
            enchant(enchantmentNames.getValue(string("enchantmentName")))
        }
    }

    private fun CommandCall.enchant(enchantment: Enchantment) {
        val level = intOr("level", 1)
        // As BDS: the number out of range first, then the enchantment, by the key the game's texts name it by, not going to it.
        if (level !in 1..enchantment.maxLevel) {
            if (level < 1) error("commands.generic.num.tooSmall", level, 1) else error("commands.generic.num.tooBig", level, enchantment.maxLevel)
            fail("commands.enchant.invalidLevel", translatedName(enchantment), level)
        }
        for (target in players("player")) {
            val held = target.heldStack
            if (held == null) {
                error("commands.enchant.noItem", target.name)
                continue
            }
            if (!enchantment.goesOn(held.item) || held.item.name == BOOK) {
                error("commands.enchant.cantEnchant", held.item.displayName)
                continue
            }
            val existing = held.enchantments
            val clash = existing.mapNotNull { game.enchantments[it.id] }.find { !enchantment.compatibleWith(it) }
            if (clash != null) {
                // BDS says only that it can't be added, naming the player; the game's own message for a clash reads better, by the English names.
                error("commands.enchant.cantCombine", englishName(enchantment), englishName(clash))
                continue
            }
            target.replaceHeld(held.withEnchantments(existing.filter { it.id != enchantment.id } + EnchantmentLevel(enchantment.id, level)))
            success("commands.enchant.success", target.name)
        }
    }

    /**
     * Sets the time of day, to a number of ticks or a time by name, adds to
     * it, or says what it is: the time of day, how long the world has run,
     * or which day it is. Every player's clock follows.
     */
    private fun time() = command("time", GAME_DIRECTORS, cheat = true) {
        overload(required("set", timeSet), required("amount", IntType)) { setTime(int("amount").toLong()) }
        overload(required("set", timeSet), required("time", timesOfDay)) { setTime(TIMES_OF_DAY.getValue(string("time")).toLong()) }
        overload(required("add", EnumType("TimeAdd", listOf("add"))), required("amount", IntType)) {
            world.time += int("amount")
            players.forEach { it.showTime() }
            success("commands.time.added", int("amount"))
        }
        overload(required("query", query), required("time", timeQueries)) {
            when (string("time")) {
                "daytime" -> success("commands.time.query.daytime", world.time % DAY_LENGTH)
                "gametime" -> success("commands.time.query.gametime", world.gameTime)
                else -> success("commands.time.query.day", world.time / DAY_LENGTH)
            }
        }
    }

    private fun CommandCall.setTime(time: Long) {
        world.time = time
        players.forEach { it.showTime() }
        success("commands.time.set", time)
    }

    /**
     * Sets the weather, clear, rain, or thunder with its rain, for as many
     * ticks as the command says, or for a while picked at random, and every
     * player sees it change. Or says what it is.
     */
    private fun weather() = command("weather", GAME_DIRECTORS, cheat = true) {
        overload(required("type", weathers), optional("duration", IntType)) {
            val duration = intOr("duration", 0)
            if (duration < 0) fail("commands.generic.num.tooSmall", duration, 0)
            if (duration > MAX_WEATHER_TICKS) fail("commands.generic.num.tooBig", duration, MAX_WEATHER_TICKS)
            val type = string("type")
            world.setWeather(raining = type != "clear", thundering = type == "thunder", ticks = duration.takeIf { it > 0 })
            players.forEach { it.showWeather() }
            success("commands.weather.$type")
        }
        overload(required("query", query)) {
            val now = when {
                world.weather.thundering -> "thunder"
                world.weather.raining -> "rain"
                else -> "clear"
            }
            success("commands.weather.query", "%commands.weather.query.$now")
        }
    }

    /** Starts rain, or stops whatever's falling. */
    private fun toggleDownfall() = command("toggledownfall", GAME_DIRECTORS, cheat = true) {
        overload {
            world.setWeather(raining = !world.weather.raining, thundering = false)
            players.forEach { it.showWeather() }
            success("commands.downfall.success")
        }
    }

    /**
     * Locks the day, as the Always Day option does: day turns to night no
     * more, and it's the middle of the morning; or unlocks it again.
     */
    private fun dayLock() = command("daylock", GAME_DIRECTORS, cheat = true, aliases = listOf("alwaysday")) {
        overload(optional("lock", booleans)) {
            val lock = stringOrNull("lock") != "false"
            world.rules.set(DAYLIGHT_CYCLE, !lock)
            if (lock) world.time = world.time - world.time % DAY_LENGTH + LOCKED_TIME
            players.forEach { it.showRules(mapOf(DAYLIGHT_CYCLE to !lock)); it.showTime() }
            success(if (lock) "commands.always.day.locked" else "commands.always.day.unlocked")
        }
    }

    /**
     * Sets a game rule, on or off, or to a number, which every player's
     * client hears of. Or says what one is, or with none named, lists them
     * all, as `rule = value`. Only the rules that do something in Kore.
     */
    private fun gameRule() = command("gamerule", GAME_DIRECTORS, cheat = true) {
        overload {
            success(rulesInUse.keys.joinToString(", ") { "$it = ${world.rules[it]}" })
        }
        overload(required("rule", switchRules), optional("value", booleans)) { setRule(stringOrNull("value")?.toBooleanStrict()) }
        // Until a rule that's a number does something, there's none to offer.
        if (numberRules.values.isNotEmpty()) {
            overload(required("rule", numberRules), optional("value", IntType)) { setRule(if (has("value")) int("value") else null) }
        }
    }

    /** Sets the rule the command names to [value], or says what it is, for none. */
    private fun CommandCall.setRule(value: Any?) {
        val rule = string("rule")
        if (value == null) return success("$rule = ${world.rules[rule]}")
        world.rules.set(rule, value)
        players.forEach { it.showRules(mapOf(rule to value)) }
        success("commands.gamerule.success", rule, value)
    }

    /**
     * Gives the players the command names an effect, at a strength, for
     * so many seconds, 30 if it doesn't say, or for ever, its particles
     * showing or not, whatever they had of it; for no seconds at all, takes
     * it away. Or takes one effect, or every effect, away. Only players have
     * effects.
     */
    private fun effect() = command("effect", GAME_DIRECTORS, cheat = true) {
        val player = required("player", TargetType)
        val kind = required("effect", effectNames)
        val amplifier = optional("amplifier", IntType)
        val hideParticles = optional("hideParticles", booleans)
        overload(player, required("mode", clearWord), optional("effect", effectNames)) { takeEffects() }
        overload(player, kind, optional("seconds", IntType), amplifier, hideParticles) { giveEffect(intOr("seconds", DEFAULT_EFFECT_SECONDS)) }
        overload(player, kind, required("infinite", infiniteWord), amplifier, hideParticles) { giveEffect(null) }
    }

    /** Gives the effect the command names for [seconds], or for ever, for null. */
    private fun CommandCall.giveEffect(seconds: Int?) {
        val kind = EFFECT_KINDS.first { it.name == string("effect") }
        val amplifier = intOr("amplifier", 0)
        if (seconds != null && seconds !in 0..MAX_EFFECT_SECONDS) fail(if (seconds < 0) "commands.generic.num.tooSmall" else "commands.generic.num.tooBig", seconds, if (seconds < 0) 0 else MAX_EFFECT_SECONDS)
        if (amplifier !in 0..MAX_AMPLIFIER) fail(if (amplifier < 0) "commands.generic.num.tooSmall" else "commands.generic.num.tooBig", amplifier, if (amplifier < 0) 0 else MAX_AMPLIFIER)
        val particles = stringOrNull("hideParticles") != "true"
        for (target in entities("player")) {
            if (target !is Session) {
                error("commands.effect.failure.notAMob", target.name)
                continue
            }
            when {
                seconds == 0 -> if (target.takeEffects(kind.id)) {
                    success("commands.effect.success.removed", kind.title, target.name)
                } else {
                    error("commands.effect.failure.notActive", kind.title, target.name)
                }
                seconds == null -> {
                    target.setEffect(EffectLevel(kind.id, amplifier), INFINITE_EFFECT, particles)
                    success("commands.effect.success.infinite", kind.title, amplifier, target.name)
                }
                else -> {
                    target.setEffect(EffectLevel(kind.id, amplifier), seconds * TICKS_PER_SECOND, particles)
                    success("commands.effect.success", kind.title, amplifier, target.name, seconds)
                }
            }
        }
    }

    /** Takes the effect the command names away, or all of them, if it names none. */
    private fun CommandCall.takeEffects() {
        val kind = stringOrNull("effect")?.let { name -> EFFECT_KINDS.first { it.name == name } }
        for (target in entities("player")) {
            when {
                target !is Session -> error("commands.effect.failure.notAMob", target.name)
                target.takeEffects(kind?.id) ->
                    if (kind == null) success("commands.effect.success.removed.all", target.name) else success("commands.effect.success.removed", kind.title, target.name)
                kind == null -> error("commands.effect.failure.notActive.all", target.name)
                else -> error("commands.effect.failure.notActive", kind.title, target.name)
            }
        }
    }

    /** Sets the world's difficulty, by name, its first letter, or its number, which every player hears of. */
    private fun difficulty() = command("difficulty", GAME_DIRECTORS, cheat = true) {
        overload(required("difficulty", difficulties)) {
            setDifficulty(Difficulty.entries.first { it.name.lowercase().startsWith(string("difficulty")) })
        }
        overload(required("difficulty", IntType)) {
            val id = int("difficulty")
            setDifficulty(Difficulty.entries.getOrNull(id) ?: fail("commands.generic.parameter.invalid", id))
        }
    }

    private fun CommandCall.setDifficulty(difficulty: Difficulty) {
        world.difficulty = difficulty
        players.forEach { it.tell(SetDifficulty(difficulty)) }
        success("commands.difficulty.success", "%options.difficulty.${difficulty.name.lowercase()}")
    }

    /** Makes a mob of a kind Kore has at a point, or where the command runs, unless mobs are switched off or it's a monster on peaceful. */
    private fun summon() = command("summon", GAME_DIRECTORS, cheat = true) {
        // A spawn event, as `minecraft:become_brown_adult` for a mooshroom, runs from its entity file once it's spawned.
        overload(required("entityType", entityTypes), optional("spawnPos", PositionType), optional("spawnEvent", StringType)) {
            val kind = MobKind.named("minecraft:" + string("entityType").removePrefix("minecraft:"))
            if (kind == null || !world.features.mobs) fail("commands.summon.failed")
            // Peaceful keeps monsters out, as the game's summon does.
            if (world.difficulty == Difficulty.PEACEFUL && world.mobDefinition(kind).hostile) fail("commands.summon.failed")
            val at = if (has("spawnPos")) point("spawnPos") else source.origin
            if (at.y < MIN_Y || at.y > MAX_Y + 1) fail("commands.summon.outOfWorld")
            val mob = world.spawnMob(kind, at, random = game.random)
            if (has("spawnEvent")) mob.runEvent(string("spawnEvent"))
            success("commands.summon.success")
        }
    }

    /** Moves the world's spawn, where new players appear and those without a spawn point respawn, to a block, or where the command runs. */
    private fun setWorldSpawn() = command("setworldspawn", GAME_DIRECTORS, cheat = true) {
        overload(optional("spawnPoint", BlockPositionType)) {
            val pos = if (has("spawnPoint")) block("spawnPoint") else source.origin.toBlockPos()
            if (pos.y !in MIN_Y..MAX_Y) fail("commands.generic.outOfWorld")
            world.spawn = pos
            players.forEach { it.tell(SetSpawnPosition(SetSpawnPosition.WORLD, pos)) }
            success("commands.setworldspawn.success", pos.x, pos.y, pos.z)
        }
    }

    /**
     * Sets where the players the command names, or whoever ran it, respawn:
     * at a block, or for each, where they stand.
     */
    private fun spawnPoint() = command("spawnpoint", GAME_DIRECTORS, cheat = true) {
        overload(optional("player", TargetType), optional("spawnPos", BlockPositionType)) {
            val targets = playersOrSelf("player")
            val given = if (has("spawnPos")) block("spawnPos") else null
            if (given != null && given.y !in MIN_Y..MAX_Y) fail("commands.generic.outOfWorld")
            targets.forEach { it.setSpawnPoint(given ?: it.feet.toBlockPos()) }
            val one = targets.singleOrNull()
            when {
                one != null -> one.spawnPoint!!.let { success("commands.spawnpoint.success.single", one.name, it.x, it.y, it.z) }
                given != null -> success("commands.spawnpoint.success.multiple.specific", targets.joinToString { it.name }, given.x, given.y, given.z)
                else -> success("commands.spawnpoint.success.multiple.generic", targets.joinToString { it.name })
            }
        }
    }

    /** Takes away the spawn points of the players the command names, or whoever ran it, who respawn at the world's spawn again. */
    private fun clearSpawnPoint() = command("clearspawnpoint", GAME_DIRECTORS, cheat = true) {
        overload(optional("player", TargetType)) {
            val targets = playersOrSelf("player")
            targets.forEach { it.setSpawnPoint(null) }
            val one = targets.singleOrNull()
            if (one != null) success("commands.clearspawnpoint.success.single", one.name) else success("commands.clearspawnpoint.success.multiple", targets.joinToString { it.name })
        }
    }

    /**
     * Shows the players the command names a title, a subtitle under it, or a
     * line above the hotbar, or sets how long titles fade in, stay and fade
     * out for, in ticks, or clears the title, or resets it all.
     */
    private fun title() = command("title", GAME_DIRECTORS, cheat = true) {
        titleOverloads(raw = false, required("titleText", MessageType))
    }

    /** As `/title` does, with rawtext, as `/tellraw` takes it. */
    private fun titleRaw() = command("titleraw", GAME_DIRECTORS, cheat = true) {
        titleOverloads(raw = true, required("raw json titleText", JsonType))
    }

    private fun CommandBuilder.titleOverloads(raw: Boolean, text: Param) {
        val player = required("player", TargetType)
        overload(player, required("clear", titleClear)) { showTitle(raw, SetTitle(SetTitle.CLEAR)) }
        overload(player, required("reset", titleReset)) { showTitle(raw, SetTitle(SetTitle.RESET)) }
        overload(player, required("titleLocation", titleSet), text) {
            val action = when (string("titleLocation")) {
                "title" -> SetTitle.TITLE
                "subtitle" -> SetTitle.SUBTITLE
                else -> SetTitle.ACTION_BAR
            }
            val written = string(text.name)
            showTitle(raw, if (raw) SetTitle(action + SetTitle.RAW, rawText(written)) else SetTitle(action, written))
        }
        overload(player, required("times", titleTimes), required("fadeIn", IntType), required("stay", IntType), required("fadeOut", IntType)) {
            showTitle(raw, SetTitle(SetTitle.TIMES, fadeIn = int("fadeIn"), stay = int("stay"), fadeOut = int("fadeOut")))
        }
    }

    private fun CommandCall.showTitle(raw: Boolean, title: SetTitle) {
        players("player").forEach { it.tell(title) }
        success(if (raw) "commands.titleraw.success" else "commands.title.success")
    }

    /** Sends the players the command names a message in rawtext, which the game puts together for each of them in their language. */
    private fun tellRaw() = command("tellraw", GAME_DIRECTORS, cheat = true) {
        overload(required("target", TargetType), required("raw json message", JsonType)) {
            val text = Text(Text.OBJECT, rawText(string("raw json message")))
            players("target").forEach { it.message(text) }
            successes++
        }
    }

    /**
     * The rawtext [json] gives, as `/tellraw` and `/titleraw` take it, with
     * each selector in it written out as the names of what it picks out,
     * which a client can't pick out for itself, and each score, which there
     * are none of yet, as nothing. Rawtext that isn't as the game has it
     * fails the command, saying how.
     */
    private fun CommandCall.rawText(json: String): String {
        if (json.isBlank()) fail("commands.tellraw.error.noData")
        val parsed = try {
            Json.parseToJsonElement(json)
        } catch (e: SerializationException) {
            fail("commands.tellraw.jsonStringException")
        }
        return resolved(parsed as? JsonObject ?: fail("commands.tellraw.jsonStringException")).toString()
    }

    private fun CommandCall.resolved(raw: JsonObject): JsonObject {
        val parts = raw["rawtext"] as? JsonArray ?: fail("commands.tellraw.error.notArray")
        fun JsonElement.text(error: String) = (this as? JsonPrimitive)?.takeIf { it.isString } ?: fail(error)
        val resolved = parts.map { part ->
            val piece = part as? JsonObject ?: fail("commands.tellraw.error.itemIsNotObject")
            val out = LinkedHashMap<String, JsonElement>()
            piece["text"]?.let { out["text"] = it.text("commands.tellraw.error.textNotString") }
            piece["translate"]?.let { out["translate"] = it.text("commands.tellraw.error.translateNotString") }
            piece["with"]?.let { with ->
                out["with"] = when (with) {
                    is JsonArray -> with
                    is JsonObject -> resolved(with)
                    else -> fail("commands.tellraw.error.withNotArrayOrRawText")
                }
            }
            piece["selector"]?.let { selector ->
                val target = runCatching { readTarget(CommandReader(selector.text("commands.tellraw.error.selectorNotString").content)) }
                    .getOrElse { fail("commands.tellraw.error.selectorNotString") }
                out["text"] = JsonPrimitive(pickEntities(target).joinToString { it.name })
            }
            piece["score"]?.let { score ->
                val asked = score as? JsonObject ?: fail("commands.tellraw.error.scoreNotObject")
                asked["name"]?.text("commands.tellraw.error.scoreNameNotString")
                asked["objective"]?.text("commands.tellraw.error.scoreObjectiveNotString")
                out["text"] = JsonPrimitive("")
            }
            JsonObject(out)
        }
        return JsonObject(mapOf("rawtext" to JsonArray(resolved)))
    }

    /**
     * Plays a sound to the players the command names, or whoever ran it:
     * from a point, or where each of them is, at a volume and pitch. Out of
     * its range, they hear it only if the command gives a least volume, at
     * which it comes from beside them.
     */
    private fun playSound() = command("playsound", GAME_DIRECTORS, cheat = true) {
        overload(
            required("sound", StringType), optional("player", TargetType), optional("position", PositionType),
            optional("volume", FloatType), optional("pitch", FloatType), optional("minimumVolume", FloatType),
        ) {
            val sound = string("sound")
            val volume = doubleOr("volume", 1.0).toFloat()
            val pitch = doubleOr("pitch", 1.0).toFloat()
            val least = doubleOr("minimumVolume", 0.0).toFloat()
            val heard = mutableListOf<String>()
            for (player in playersOrSelf("player")) {
                val from = if (has("position")) point("position") else player.feet
                val dx = from.x - player.feet.x
                val dy = from.y - player.feet.y
                val dz = from.z - player.feet.z
                val distance = sqrt(dx * dx + dy * dy + dz * dz)
                if (distance <= maxOf(volume, 1f) * SOUND_RANGE) {
                    player.tell(PlaySound(sound, from, volume, pitch))
                } else if (least > 0) {
                    val beside = Vec3(player.feet.x + dx / distance * SOUND_BESIDE, player.feet.y + dy / distance * SOUND_BESIDE, player.feet.z + dz / distance * SOUND_BESIDE)
                    player.tell(PlaySound(sound, beside, least, pitch))
                } else {
                    error("commands.playsound.playerTooFar", player.name)
                    continue
                }
                heard += player.name
            }
            if (heard.isNotEmpty()) success("commands.playsound.success", sound, heard.joinToString())
        }
    }

    /** Stops a sound for the players the command names, or every sound. */
    private fun stopSound() = command("stopsound", GAME_DIRECTORS, cheat = true) {
        overload(required("player", TargetType), optional("sound", StringType)) {
            val sound = stringOrNull("sound")
            players("player").forEach { it.tell(StopSound(sound)) }
            if (sound == null) success("commands.stopsound.success.all") else success("commands.stopsound.success", sound)
        }
    }

    /** Shows a particle effect at a point, or where the command runs, to everyone with the chunk. */
    private fun particle() = command("particle", GAME_DIRECTORS, cheat = true) {
        overload(required("effect", StringType), optional("position", PositionType)) {
            val at = if (has("position")) point("position") else source.origin
            sessions().filter { it.isInGame }.showAround(listOf(at.toBlockPos() to SpawnParticleEffect(string("effect"), at)))
            success("commands.particle.success", string("effect"), 1)
        }
    }

    /** Counts what a selector picks out, naming it. */
    private fun testFor() = command("testfor", GAME_DIRECTORS, cheat = true) {
        overload(required("victim", TargetType)) {
            val found = entities("victim")
            success("commands.testfor.success", found.joinToString { it.name })
            successes = found.size
        }
    }

    /** Says whether the blocks in one box are the same as those in another, all of them, or those that aren't air. */
    private fun testForBlocks() = command("testforblocks", GAME_DIRECTORS, cheat = true) {
        overload(required("begin", BlockPositionType), required("end", BlockPositionType), required("destination", BlockPositionType), optional("mode", compareModes)) {
            val source = BlockBox(block("begin"), block("end"))
            val target = source.movedTo(block("destination"))
            val limit = config.commandLimits.clone
            if (limit != null && source.volume > limit) fail("commands.compare.tooManyBlocks", source.volume, limit)
            if (!source.inWorld || !target.inWorld) fail("commands.generic.outOfWorld")
            val compared = world.compare(source, target.min, masked = stringOrNull("mode") == "masked") ?: fail("commands.compare.failed")
            success("commands.compare.success", compared)
        }
    }

    /**
     * `/tag`, as Bedrock's: adds, removes and lists the tags of entities,
     * which selectors pick them out by with `tag=`. Adding or removing
     * counts once, however many it changed, as BDS counts it.
     */
    private fun tag() = command("tag", GAME_DIRECTORS, cheat = true) {
        overload(required("entity", WildcardTargetType), required("action", EnumType("TagChangeAction", listOf("add", "remove"))), required("name", tagNames)) {
            val found = entities("entity")
            val tag = string("name")
            val adding = string("action") == "add"
            val changed = found.filter { entity -> entity.tags?.let { if (adding) it.add(tag) else it.remove(tag) } == true }
            val verb = if (adding) "add" else "remove"
            if (changed.isEmpty()) fail("commands.tag.$verb.failed")
            if (adding) everyone.forEach { it.tell(UpdateSoftEnumPacket(TAG_NAMES, listOf(tag), ProtocolEnums.SoftEnumUpdateType.ADD)) }
            if (found.size == 1) success("commands.tag.$verb.success.single", tag, changed.single().name) else success("commands.tag.$verb.success.multiple", tag, changed.size)
        }
        overload(required("entity", WildcardTargetType), required("action", EnumType("TagListAction", listOf("list")))) {
            val found = entities("entity")
            val all = found.flatMap { it.tags.orEmpty() }
            val listed = all.joinToString(", ")
            val single = found.singleOrNull()
            when {
                single != null && all.isEmpty() -> success("commands.tag.list.single.empty", single.name)
                single != null -> success("commands.tag.list.single.success", single.name, all.size, listed)
                all.isEmpty() -> success("commands.tag.list.multiple.empty", found.size)
                else -> success("commands.tag.list.multiple.success", found.size, all.size, listed)
            }
        }
    }

    /**
     * `/execute`, as Bedrock's, with its chained subcommands: each changes
     * who runs what follows, where, facing which way and in which
     * dimension, or tests something, and goes on with the rest of the line,
     * once for each entity it picks, till `run` runs a command. A test with
     * nothing after it says whether it passed. The whole line is read
     * first, so a mistake anywhere in it runs none of it.
     */
    private fun execute() = command("execute", GAME_DIRECTORS, cheat = true) {
        fun word(name: String, vararg words: String) = EnumType(name, words.toList())
        val asWord = word("Option_As", "as")
        val ifUnless = word("Option_If_Unless", "if", "unless")
        val positioned = word("Option_Positioned", "positioned")
        val rotated = word("Option_Rotated", "rotated")
        val facingWord = word("Option_Facing", "facing")
        val anchor = word("ActorLocation", "eyes", "feet")
        val chain = ChainedType(
            "ExecuteChainedOption_0",
            listOf(
                "as" to asWord, "at" to word("Option_At", "at"), "in" to word("Option_In", "in"), "positioned" to positioned,
                "rotated" to rotated, "facing" to facingWord, "align" to word("Option_Align", "align"), "anchored" to word("Option_Anchored", "anchored"),
                "if" to ifUnless, "unless" to ifUnless, "run" to word("Option_Run", "run"),
            ),
        )
        val next = required("chainedCommand", chain)
        val after = optional("chainedCommand", chain)
        val subcommand = "subcommand"
        val secondary = "secondary subcommand"

        overload(required(subcommand, asWord), required("origin", TargetType), next) {
            for (entity in entities("origin")) goOn(chainContext().copy(entity = entity))
        }
        overload(required(subcommand, word("Option_At", "at")), required("origin", TargetType), next) {
            val context = chainContext()
            for (entity in entities("origin")) {
                goOn(context.copy(origin = entity.feet, positionOf = entity, yaw = entity.yaw, pitch = entity.pitch, dimension = entity.dimension ?: context.dimension))
            }
        }
        overload(required(subcommand, word("Option_In", "in")), required("dimension", word("Dimension", "overworld", "nether", "the_end")), next) {
            val context = chainContext()
            val to = when (string("dimension")) {
                "nether" -> Dimension.NETHER
                "the_end" -> Dimension.THE_END
                else -> Dimension.OVERWORLD
            }
            // Into or out of the Nether, a step across is 8 times as far, as BDS scales x and z.
            val scale = when {
                context.dimension == Dimension.NETHER && to != Dimension.NETHER -> NETHER_SCALE
                context.dimension != Dimension.NETHER && to == Dimension.NETHER -> 1 / NETHER_SCALE
                else -> 1f
            }
            val at = context.origin
            goOn(context.copy(origin = Vec3(at.x * scale, at.y, at.z * scale), positionOf = null, dimension = to))
        }
        overload(required(subcommand, positioned), required("position", PositionType), next) {
            goOn(chainContext().copy(origin = point("position"), positionOf = null))
        }
        overload(required(subcommand, positioned), required(secondary, asWord), required("origin", TargetType), next) {
            val context = chainContext()
            for (entity in entities("origin")) goOn(context.copy(origin = entity.feet, positionOf = entity))
        }
        overload(required(subcommand, rotated), required("yaw", RelativeFloatType), required("pitch", RelativeFloatType), next) {
            val context = chainContext()
            goOn(context.copy(yaw = relative("yaw")!!.from(context.yaw.toDouble()).toFloat(), pitch = relative("pitch")!!.from(context.pitch.toDouble()).toFloat()))
        }
        overload(required(subcommand, rotated), required(secondary, asWord), required("origin", TargetType), next) {
            val context = chainContext()
            for (entity in entities("origin")) goOn(context.copy(yaw = entity.yaw, pitch = entity.pitch))
        }
        overload(required(subcommand, facingWord), required("position", PositionType), next) {
            val context = chainContext()
            val (yaw, pitch) = facing(context.origin, point("position"))
            goOn(context.copy(yaw = yaw, pitch = pitch))
        }
        overload(required(subcommand, facingWord), required(secondary, word("Option_Entity", "entity")), required("origin", TargetType), required("anchor", anchor), next) {
            val context = chainContext()
            for (entity in entities("origin")) {
                val (yaw, pitch) = facing(context.origin, anchorOf(entity, string("anchor") == "eyes"))
                goOn(context.copy(yaw = yaw, pitch = pitch))
            }
        }
        overload(required(subcommand, word("Option_Align", "align")), required("axes", StringType), next) {
            val axes = string("axes")
            if (axes.isEmpty() || axes.any { it !in "xyz" } || axes.toSet().size != axes.length) fail("commands.execute.align.invalidInput")
            val context = chainContext()
            val at = context.origin
            fun floored(axis: Char, value: Float) = if (axis in axes) kotlin.math.floor(value) else value
            goOn(context.copy(origin = Vec3(floored('x', at.x), floored('y', at.y), floored('z', at.z)), positionOf = null))
        }
        overload(required(subcommand, word("Option_Anchored", "anchored")), required("anchored", anchor), next) {
            val context = chainContext()
            val origin = context.positionOf?.let { anchorOf(it, string("anchored") == "eyes") } ?: context.origin
            goOn(context.copy(origin = origin, positionOf = null))
        }
        overload(required(subcommand, ifUnless), required(secondary, word("Option_Condition_Block", "block")), required("position", BlockPositionType), required("block", blockNames), after) {
            testBlock()
        }
        overload(
            required(subcommand, ifUnless), required(secondary, word("Option_Condition_Block", "block")), required("position", BlockPositionType), required("block", blockNames),
            required("blockStates", BlockStatesType), after,
        ) {
            testBlock()
        }
        overload(
            required(subcommand, ifUnless), required(secondary, word("Option_Condition_Blocks", "blocks")), required("begin", BlockPositionType), required("end", BlockPositionType),
            required("destination", BlockPositionType), required("scan mode", word("BlocksScanMode", "all", "masked")), after,
        ) {
            val source = BlockBox(block("begin"), block("end"))
            if (source.volume > MAX_EXECUTE_BLOCKS) {
                error("commands.execute.ifUnlessBlocks.tooManyBlocks", MAX_EXECUTE_BLOCKS, source.volume)
                return@overload condition(false, "blocks")
            }
            val target = source.movedTo(block("destination"))
            val count = if (source.inWorld && target.inWorld) world.compare(source, target.min, masked = string("scan mode") == "masked") else null
            condition(count != null, "blocks", count)
        }
        overload(required(subcommand, ifUnless), required(secondary, word("Option_Condition_Entity", "entity")), required("target", TargetType), after) {
            condition(pickEntities(target("target")).isNotEmpty(), "entity")
        }
        val scoreWord = word("Option_Condition_Score", "score")
        val objectives = SoftEnumType(OBJECTIVE_NAMES, emptyList(), anyWord = true)
        overload(
            required(subcommand, ifUnless), required(secondary, scoreWord), required("target", TargetType), required("objective", objectives),
            required("operation", CompareOperatorType), required("source", TargetType), required("objective", objectives, key = SOURCE_OBJECTIVE), after,
        ) {
            val mine = scoreFor(target("target"), string("objective"))
            val theirs = scoreFor(target("source"), string(SOURCE_OBJECTIVE))
            val compare = CompareOperatorType.comparisons.getValue(string("operation"))
            condition(mine != null && theirs != null && compare(mine, theirs), "score")
        }
        overload(
            required(subcommand, ifUnless), required(secondary, scoreWord), required("target", TargetType), required("objective", objectives),
            required("matches", word("ScoreRangeMode", "matches")), required("range", IntRangeType), after,
        ) {
            val score = scoreFor(target("target"), string("objective"))
            @Suppress("UNCHECKED_CAST")
            val (low, high) = value("range") as Pair<Int?, Int?>
            condition(score != null && (low == null || score >= low) && (high == null || score <= high), "score")
        }
        overload(required(subcommand, word("Option_Run", "run")), required("command", CommandLineType)) {
            runInChain((value("command") as Rest).text)
        }
        // The way to write it from before chained subcommands, which BDS still runs, though it doesn't tell clients of it. With
        // detect first, as the command line of the other would take it in.
        val legacyCommand = required("command", CommandLineType)
        unsentOverload(
            required("origin", TargetType), required("position", PositionType), required("detect", word("ExecuteDetect", "detect")), required("detectPos", BlockPositionType),
            required("block", blockNames), required("data", IntType), legacyCommand,
        ) {
            runLegacy()
        }
        unsentOverload(required("origin", TargetType), required("position", PositionType), legacyCommand) { runLegacy() }
    }

    /**
     * `/execute`'s old way: the command as each entity it picks, at the
     * position given, which `~` and `^` start from the entity, in its
     * dimension. With `detect`, it runs only where the block at the
     * position given, from there, is the one named with the data given, or
     * any of it with -1. A command that ran nowhere says so.
     */
    private fun CommandCall.runLegacy() {
        val outer = chainContext()
        val line = (value("command") as Rest).text
        val position = value("position") as Coordinates
        var ran = false
        for (entity in entities("origin")) {
            val at = position.point(entity.feet, entity.yaw, entity.pitch)
            val context = outer.copy(entity = entity, origin = at, yaw = entity.yaw, pitch = entity.pitch, dimension = entity.dimension ?: outer.dimension, positionOf = null)
            if (has("detectPos")) {
                val pos = (value("detectPos") as Coordinates).block(at, entity.yaw, entity.pitch)
                if (pos.y !in MIN_Y..MAX_Y) {
                    error("commands.execute.outRangedDetectPosition", pos.x, pos.y, pos.z)
                    continue
                }
                val matches = legacyBlockFilter()
                if (within(context) { world.stateAt(pos) }?.let(matches) != true) continue
            }
            val result = run(context, line)
            messages += result.messages
            successes += result.successes
            if (result.successes > 0) ran = true
        }
        if (!ran) fail("commands.execute.allInvocationsFailed", line)
    }

    /**
     * Whether a block is the one `detect` names, with the data it gives: any
     * of the block with -1; its default with 0, as a block's data 0 is; and
     * otherwise, its states counted in the order the game lists them.
     */
    private fun CommandCall.legacyBlockFilter(): (BlockState) -> Boolean {
        val block = "minecraft:" + string("block")
        val default = world.blocks.defaultOf(block) ?: fail("commands.setblock.notFound", string("block"))
        return when (val data = int("data")) {
            -1 -> { state -> state.name == block }
            0 -> { state -> state == default }
            else -> {
                val wanted = world.blocks.states.filter { it.name == block }.getOrNull(data)
                return { state -> state == wanted }
            }
        }
    }

    /** Where the chain is: the source, if it's partway through one, or else a new one from where it is. */
    private fun CommandCall.chainContext(): ExecuteSource = ExecuteSource.of(source, world.dimension, home)

    /** Goes on with the rest of the chain in [context], taking in what it said and did. */
    private fun CommandCall.goOn(context: ExecuteSource) {
        val result = within(context) { map.runChained("execute", value("chainedCommand") as Rest, context) }
        messages += result.messages
        successes += result.successes
    }

    /**
     * Ends a test: one that failed ends the chain, saying so, while one
     * that passed goes on, or with nothing after it, says it passed. `unless`
     * turns the test round. [count] is how many blocks `blocks` matched.
     */
    private fun CommandCall.condition(passed: Boolean, test: String, count: Int? = null) {
        val word = string("subcommand")
        if (passed == (word == "unless")) {
            if (count != null) fail("commands.execute.falseConditionWithCount", word, test, count) else fail("commands.execute.falseCondition", word, test)
        }
        when {
            has("chainedCommand") -> goOn(chainContext())
            count != null -> success("commands.execute.trueConditionWithCount", count)
            else -> success("commands.execute.trueCondition")
        }
    }

    /** `if block`: whether the block there is the one named, with the states given. One outside the world is never it. */
    private fun CommandCall.testBlock() {
        val pos = block("position")
        if (pos.y !in MIN_Y..MAX_Y) {
            error("commands.execute.outRangedDetectPosition", pos.x, pos.y, pos.z)
            return condition(false, "block")
        }
        val matches = blockFilter("block", "blockStates")
        condition(world.stateAt(pos)?.let(matches) == true, "block")
    }

    /**
     * [target]'s score on [objectiveName], for `if score`, or null, saying
     * why there's none: one target only, a player or an entity, from a
     * selector that picks one; a name no player online has is a fake
     * player's.
     */
    private fun CommandCall.scoreFor(target: Target, objectiveName: String): Int? {
        val holder = when (target) {
            is Target.Name -> pick(target).firstOrNull()?.let { Participant.Player(it.uniqueId) } ?: Participant.Fake(target.name)
            is Target.Selector -> {
                val found = pickEntities(target)
                if (found.size > 1) {
                    error("commands.execute.ifUnlessScore.targets.tooMany", found.size)
                    return null
                }
                participantOf(found.singleOrNull() ?: return null.also { error("commands.generic.noTargetMatch") })
            }
        }
        val objective = board.objective(objectiveName) ?: return null.also { error("commands.execute.ifUnlessScore.objectiveNotFound", objectiveName) }
        if (board.idOf(holder) == null) return null.also { error("commands.execute.ifUnlessScore.targets.empty", (target as? Target.Name)?.name ?: nameOf(holder)) }
        return board.score(objective, holder) ?: null.also { error("commands.execute.ifUnlessScore.score.notFound", objectiveName, nameOf(holder)) }
    }

    /**
     * `run`: runs [line] as the chain has it, taking in what it said. One
     * that did nothing it counts as done says so, naming who it ran as, or
     * `[Null]` for nobody.
     */
    private fun CommandCall.runInChain(line: String) {
        val context = chainContext()
        val result = run(context, line)
        messages += result.messages
        successes += result.successes
        if (result.successes == 0 && result.messages.isNotEmpty() && result.messages.none { it.success }) {
            val named = line.trim().removePrefix("/").substringBefore(' ').lowercase()
            val command = map.find(named, context.permission)?.name ?: named
            error("commands.execute.failed", command, context.entity?.name ?: "[Null]")
        }
    }

    /** Sets how many players can be on the server at once, while it runs, though never fewer than are on. */
    private fun setMaxPlayers() = command("setmaxplayers", ADMIN, cheat = false) {
        overload(required("maxPlayers", IntType)) {
            val asked = int("maxPlayers")
            val max = maxOf(asked, everyone.size, 1)
            game.maxPlayers = max
            success("commands.setmaxplayers.success", max)
            if (max > asked && everyone.size > asked) success("commands.setmaxplayers.success.lowerbound")
        }
    }

    /**
     * `/scoreboard`, as Bedrock's, on the world's scoreboard: its objectives,
     * added, removed, listed and shown, and players' scores. A name that's
     * no online player is a fake player's, and `*` is everyone with a score.
     * The pause screen's list isn't a slot, as Mojang's new pause screen no
     * longer shows scores.
     */
    private fun scoreboard() = command("scoreboard", GAME_DIRECTORS, cheat = true) {
        val objectives = EnumType("ScoreboardObjectivesCategory", listOf("objectives"))
        val playersWord = EnumType("ScoreboardPlayersCategory", listOf("players"))
        // The client hears of objectives' names as they change, to complete them. Kore reads any word, and says if there's no such objective.
        val objective = SoftEnumType(OBJECTIVE_NAMES, emptyList(), anyWord = true)

        overload(
            required("category", objectives), required("action", EnumType("ScoreboardAddAction", listOf("add"))), required("objective", objective),
            required("criteria", EnumType("ScoreboardCriteria", listOf(DUMMY_CRITERIA))), optional("displayName", MessageType),
        ) {
            val name = string("objective")
            if (name.length > MAX_OBJECTIVE_NAME) fail("commands.scoreboard.objectives.add.tooLong", name, MAX_OBJECTIVE_NAME)
            val shown = stringOrNull("displayName")?.trim()?.removeSurrounding("\"")?.ifEmpty { null } ?: name
            board.addObjective(name, shown) ?: fail("commands.scoreboard.objectives.add.alreadyExists", name)
            success("commands.scoreboard.objectives.add.success", name)
        }
        overload(required("category", objectives), required("action", EnumType("ScoreboardRemoveAction", listOf("remove"))), required("objective", objective)) {
            val name = string("objective")
            if (!board.removeObjective(name)) fail(NO_OBJECTIVE, name)
            success("commands.scoreboard.objectives.remove.success", name)
        }
        overload(required("category", objectives), required("action", EnumType("ScoreboardListAction", listOf("list")))) {
            if (board.all.isEmpty()) fail("commands.scoreboard.objectives.list.empty")
            success("commands.scoreboard.objectives.list.count", board.all.size)
            for (each in board.all) line("commands.scoreboard.objectives.list.entry", each.name, each.displayName, each.criteria)
        }
        val setDisplay = EnumType("ScoreboardDisplayAction", listOf("setdisplay"))
        overload(
            required("category", objectives), required("action", setDisplay), required("displaySlot", EnumType("DisplaySlot", listOf("sidebar"))),
            optional("objective", objective), optional("sortOrder", EnumType("ObjectiveSortOrder", listOf("ascending", "descending"))),
        ) {
            showIn(DisplaySlot.SIDEBAR, stringOrNull("objective"), ascending = stringOrNull("sortOrder") == "ascending")
        }
        overload(
            required("category", objectives), required("action", setDisplay), required("displaySlot", EnumType("DisplaySlotBelowName", listOf("belowname"))),
            optional("objective", objective),
        ) {
            showIn(DisplaySlot.BELOW_NAME, stringOrNull("objective"), ascending = false)
        }

        overload(required("category", playersWord), required("action", EnumType("ScoreboardPlayersList", listOf("list"))), optional("entity", WildcardTargetType)) {
            val target = targetOrNull("entity")
            if (target == null) {
                val holders = board.participants()
                if (holders.isEmpty()) fail("commands.scoreboard.players.list.empty")
                success("commands.scoreboard.players.list.count", holders.size)
                line(holders.joinToString(", ") { nameOf(board.participant(it)!!) })
                return@overload
            }
            for ((holder, name) in holders(target, null)) {
                val scores = board.all.mapNotNull { each -> board.score(each, holder)?.let { each to it } }
                if (scores.isEmpty()) {
                    success("commands.scoreboard.players.list.player.empty", name)
                    continue
                }
                success("commands.scoreboard.players.list.player.count", scores.size, name)
                for ((each, score) in scores) line("commands.scoreboard.players.list.player.entry", score, each.displayName, each.name)
            }
        }
        overload(required("category", playersWord), required("action", EnumType("ScoreboardPlayersReset", listOf("reset"))), required("entity", WildcardTargetType), optional("objective", objective)) {
            val only = stringOrNull("objective")?.let { board.objective(it) ?: fail(NO_OBJECTIVE, it) }
            for ((holder, name) in holders(target("entity"), only)) {
                if (only != null) {
                    board.removeScore(only, holder)
                    success("commands.scoreboard.players.resetscore.success", only.name, name)
                } else {
                    board.all.forEach { board.removeScore(it, holder) }
                    success("commands.scoreboard.players.reset.success", name)
                }
            }
        }
        overload(
            required("category", playersWord), required("action", EnumType("ScoreboardPlayersSet", listOf("set", "add", "remove"))), required("entity", WildcardTargetType),
            required("objective", objective), required("count", IntType),
        ) {
            val action = string("action")
            val on = objectiveNamed(string("objective"))
            val count = int("count")
            val found = holders(target("entity"), on)
            var now = 0
            for ((holder, _) in found) {
                val before = board.score(on, holder) ?: 0
                // Past the most a score can be, it wraps, as BDS's do.
                now = when (action) {
                    "set" -> count
                    "add" -> before + count
                    else -> before - count
                }
                board.setScore(on, holder, now)
            }
            val single = found.singleOrNull()?.second
            when {
                action == "set" && single != null -> success("commands.scoreboard.players.set.success", on.name, single, count)
                action == "set" -> success("commands.scoreboard.players.set.multiple.success", on.name, found.size, count)
                single != null -> success("commands.scoreboard.players.$action.success", count, on.name, single, now)
                else -> success("commands.scoreboard.players.$action.multiple.success", count, on.name, found.size)
            }
        }
        overload(
            required("category", playersWord), required("action", EnumType("ScoreboardPlayersRandom", listOf("random"))), required("entity", WildcardTargetType),
            required("objective", objective), required("min", IntType), required("max", IntType),
        ) {
            val on = objectiveNamed(string("objective"))
            val (least, most) = int("min") to int("max")
            if (least > most) fail("commands.scoreboard.players.random.invalidRange", least, most)
            val found = holders(target("entity"), on)
            var rolled = 0
            for ((holder, _) in found) {
                rolled = kotlin.random.Random.nextLong(least.toLong(), most.toLong() + 1).toInt()
                board.setScore(on, holder, rolled)
            }
            found.singleOrNull()?.let { (_, name) -> success("commands.scoreboard.players.set.success", on.name, name, rolled) }
                ?: success("commands.scoreboard.players.set.multiple.success", on.name, found.size, rolled)
        }
        overload(
            required("category", playersWord), required("action", EnumType("ScoreboardPlayersTest", listOf("test"))), required("entity", WildcardTargetType),
            required("objective", objective), required("min", WildcardIntType), optional("max", WildcardIntType),
        ) {
            val on = objectiveNamed(string("objective"))
            val least = value("min") as? Int ?: Int.MIN_VALUE
            val most = value("max") as? Int ?: Int.MAX_VALUE
            for ((holder, name) in holders(target("entity"), on)) {
                val score = board.score(on, holder) ?: fail("commands.scoreboard.players.score.notFound", on.name, name)
                if (score !in least..most) fail("commands.scoreboard.players.test.failed", score, least, most)
                success("commands.scoreboard.players.test.success", score, least, most)
            }
        }
        overload(
            required("category", playersWord), required("action", EnumType("ScoreboardPlayersOperation", listOf("operation"))), required("targetName", WildcardTargetType),
            required("targetObjective", objective), required("operation", OperatorType), required("selector", WildcardTargetType),
            required("objective", objective),
        ) {
            val on = objectiveNamed(string("targetObjective"))
            val from = objectiveNamed(string("objective"))
            val operation = string("operation")
            if (operation !in SCORE_OPERATIONS) fail("commands.scoreboard.players.operation.invalidOperation", operation)
            val targets = holders(target("targetName"), on)
            val sources = holders(target("selector"), from)
            for ((holder, _) in targets) {
                for ((other, otherName) in sources) {
                    val theirs = board.score(from, other) ?: fail("commands.scoreboard.players.operation.notFound", from.name, otherName)
                    val (mine, swapped) = operate(operation, board.score(on, holder) ?: 0, theirs)
                    board.setScore(on, holder, mine)
                    if (swapped != theirs) board.setScore(from, other, swapped)
                }
            }
            // One target is answered with its new score, as BDS answers one.
            targets.singleOrNull()?.let { (holder, name) -> success("commands.scoreboard.players.set.success", on.name, name, board.score(on, holder) ?: 0) }
                ?: success("commands.scoreboard.players.operation.success", on.name, targets.size)
        }
    }

    /** Shows the objective [name] in [slot], or with none, nothing there. */
    private fun CommandCall.showIn(slot: DisplaySlot, name: String?, ascending: Boolean) {
        if (name == null) {
            board.setDisplay(slot, null)
            return success("commands.scoreboard.objectives.setdisplay.successCleared", slot.wire)
        }
        board.setDisplay(slot, Display(board.objective(name) ?: fail(NO_OBJECTIVE, name), ascending))
        success("commands.scoreboard.objectives.setdisplay.successSet", slot.wire, name)
    }

    private fun CommandCall.objectiveNamed(name: String) = board.objective(name) ?: fail(NO_OBJECTIVE, name)

    /**
     * Who [target] means on the scoreboard, with the names messages show
     * them by: `*`, everyone with a score on [objective], or on any; a
     * selector, players and entities, which messages call by their unique
     * IDs, as BDS's do; an online player's name, them; and any other name, a
     * fake player.
     */
    private fun CommandCall.holders(target: Target, objective: Objective?): List<Pair<Participant, String>> {
        if (target is Target.Name && target.name == "*") {
            return board.participants(objective).map { id -> board.participant(id)!!.let { it to nameOf(it) } }.ifEmpty { fail("commands.generic.noTargetMatch") }
        }
        val found = if (target is Target.Name) pick(target) else pickEntities(target)
        if (found.isEmpty() && target is Target.Name) return listOf(Participant.Fake(target.name) to target.name)
        return found.ifEmpty { fail("commands.generic.noTargetMatch") }.map { participantOf(it).let { holder -> holder to if (holder is Participant.Entity) nameOf(holder) else it.name } }
    }

    /** Who [entity] is on the scoreboard: a player by their unique ID, and an entity by its, as BDS keeps them. */
    private fun participantOf(entity: Selectable): Participant = when (entity) {
        is Session -> Participant.Player(entity.uniqueId)
        is WorldEntity -> Participant.Entity(world.uniqueIdOf(entity.id))
        else -> error("Only players and entities hold scores")
    }

    /** What messages call [holder]: an online player's name, a fake player's own, or for anyone else, as BDS calls them. */
    private fun nameOf(holder: Participant): String = when (holder) {
        is Participant.Fake -> holder.name
        is Participant.Player -> players.find { it.uniqueId == holder.uniqueId }?.name ?: "%commands.scoreboard.players.offlinePlayerName"
        is Participant.Entity -> holder.uniqueId.toString()
    }

    private fun kick() = command("kick", GAME_DIRECTORS, cheat = false) {
        overload(required("name", TargetType), required("reason", MessageType)) {
            val target = target("name")
            val found = pickAnywhere(target).ifEmpty {
                if (target is Target.Name) fail("commands.kick.not.found", target.name) else fail("commands.generic.noTargetMatch")
            }
            val reason = string("reason")
            for (player in found) {
                if (player === source.entity) {
                    error("commands.kick.not.yourself")
                    continue
                }
                player.kick(reason.ifEmpty { null })
                if (reason.isEmpty()) success("commands.kick.success", player.name) else success("commands.kick.success.reason", player.name, reason)
            }
        }
    }

    private fun op() = command("op", ADMIN, cheat = false) {
        overload(required("player", TargetType)) {
            for (player in pickAnywhere(target("player")).ifEmpty { fail("commands.generic.noTargetMatch") }) {
                val identity = player.player ?: continue
                if (!operators.add(identity.displayName, identity.xuid)) {
                    error("commands.op.failed", player.name)
                    continue
                }
                player.permissionsChanged()
                player.message(Text(Text.TRANSLATION, "%commands.op.message", needsTranslation = true))
                success("commands.op.success", player.name)
            }
        }
    }

    /**
     * `permission`, which also goes by `ops`: lists `permissions.json` as
     * the game's dedicated server does, framed JSON a script can read,
     * reloads it, and sets a player's permission level. Kore has operators
     * and members so far, and not yet visitors, who may only look.
     */
    private fun permission() = command("permission", ADMIN, cheat = false, aliases = listOf("ops"), description = "commands.permissions.description") {
        val actions = EnumType("PermissionsAction", listOf("set", "list", "reload"))
        overload(required("action", actions)) {
            when (string("action")) {
                "list" -> listPermissions()
                "reload" -> {
                    try {
                        operators.reload()
                    } catch (e: IllegalStateException) {
                        fail("§c${e.message}")
                    }
                    players.forEach { it.permissionsChanged() }
                    success("commands.ops.reloaded")
                    success("commands.permissions.reloaded")
                }
                // Setting needs a player and a level: without them, the dedicated server says nothing.
                else -> {}
            }
        }
        overload(required("action", actions), required("player", TargetType), optional("permission", EnumType("PermissionLevel", listOf("visitor", "member", "operator")))) {
            when (string("action")) {
                "list" -> listPermissions()
                "set" -> {
                    val level = stringOrNull("permission") ?: return@overload
                    for (player in players("player")) {
                        val identity = player.player ?: continue
                        val changed = when (level) {
                            "operator" -> operators.add(identity.displayName, identity.xuid)
                            "member" -> operators.remove(identity.displayName, identity.xuid)
                            else -> {
                                error("commands.permissions.set.failed", level, player.name)
                                continue
                            }
                        }
                        if (changed) {
                            player.permissionsChanged()
                            player.message(Text(Text.TRANSLATION, if (level == "operator") "%commands.op.message" else "%commands.deop.message", needsTranslation = true))
                        }
                        success("commands.permissions.set.success", level, player.name)
                    }
                }
                else -> fail("commands.generic.syntax", "", string("action"), "")
            }
        }
    }

    /** `permission list`'s two lines: the operators' XUIDs, then every entry, each as the dedicated server frames its JSON. */
    private fun CommandCall.listPermissions() {
        fun framed(json: JsonElement) = "###* $json\n *###"
        val entries = operators.entries()
        val ops = entries.filter { it.second == "operator" }.map { (name, _, xuid) -> JsonPrimitive(xuid ?: name.orEmpty()) }
        val all = entries.map { (name, level, xuid) ->
            JsonObject(buildMap {
                put("permission", JsonPrimitive(level))
                if (xuid != null) put("xuid", JsonPrimitive(xuid)) else put("name", JsonPrimitive(name.orEmpty()))
            })
        }
        success(framed(JsonObject(mapOf("command" to JsonPrimitive("ops"), "result" to JsonArray(ops)))))
        success(framed(JsonObject(mapOf("command" to JsonPrimitive("permissions"), "result" to JsonArray(all)))))
    }

    /**
     * `allowlist`, the game's dedicated server's, which also goes by
     * `whitelist`, and only the console runs: switches it on or off, which
     * the next start keeps, lists or reloads it, and adds or removes a
     * player by name. One added while they're on takes their XUID at once.
     */
    private fun allowlist() = command("allowlist", OWNER, cheat = false, aliases = listOf("whitelist")) {
        overload(required("action", EnumType("AllowlistAction", listOf("on", "off", "list", "reload")))) {
            when (string("action")) {
                "on" -> {
                    if (!allowlist.onlineMode) fail("commands.allowlist.noOnlineAuth")
                    allowlist.switch(true)
                    success("commands.allowlist.enabled")
                }
                "off" -> {
                    allowlist.switch(false)
                    success("commands.allowlist.disabled")
                }
                "list" -> {
                    val names = allowlist.entries().map { it.name }
                    success("commands.allowlist.list", names.size, names.size)
                    if (names.isNotEmpty()) line(names.joinToString(", "))
                }
                else -> {
                    try {
                        allowlist.reload()
                    } catch (e: IllegalStateException) {
                        fail("§c${e.message}")
                    }
                    success("commands.allowlist.reloaded")
                }
            }
        }
        overload(required("action", EnumType("AllowlistEdit", listOf("add", "remove"))), required("name", StringType)) {
            val name = string("name")
            if (string("action") == "add") {
                val online = sessions().firstOrNull { it.player?.displayName.equals(name, ignoreCase = true) }?.player
                val named = online?.displayName ?: name
                if (allowlist.add(named, online?.xuid)) success("commands.allowlist.add.success", named) else fail("commands.allowlist.add.failed", named)
            } else {
                if (allowlist.remove(name)) success("commands.allowlist.remove.success", name) else fail("commands.allowlist.remove.failed", name)
            }
        }
    }

    /**
     * `save`, the game's dedicated server's, which only the console runs,
     * for backing the world up while the server runs: `hold` saves it and
     * keeps its files still, `query` lists them with the size of each to
     * copy, and `resume` lets them change again.
     */
    private fun save() = command("save", OWNER, cheat = false) {
        overload(required("mode", EnumType("SaveMode", listOf("query", "resume", "hold")))) {
            when (string("mode")) {
                "hold" -> if (backup.hold()) success("commands.save.start") else fail("commands.save-on.notDone")
                "resume" -> if (backup.resume()) success("commands.save-on.success") else fail("commands.save-on.notDone")
                else -> {
                    val files = backup.files() ?: fail("commands.save-on.notDone")
                    success("commands.save-all.success")
                    success(files.joinToString(", ") { (name, size) -> "$name:$size" })
                }
            }
        }
    }

    /**
     * `transfer`, which only the console runs, sending the player with the
     * name or XUID given to another server, on the game's own port if no
     * other is.
     */
    private fun transfer() = command("transfer", OWNER, cheat = false, description = "commands.transferserver.description") {
        overload(required("pfidOrMSA", StringType), required("server", StringType), optional("port", IntType)) {
            val port = intOr("port", DEFAULT_PORT)
            if (port !in 0..65535) fail("commands.transferserver.invalid.port")
            val who = string("pfidOrMSA")
            val player = everyone.firstOrNull { session -> session.player?.let { it.xuid == who || it.displayName.equals(who, ignoreCase = true) } == true }
                ?: fail("commands.generic.player.notFound")
            // Kore's own: a world the server plays, by name, without a port, moves them there instead.
            val world = worlds[string("server")]?.takeUnless { has("port") }
            if (world != null) {
                if (!player.moveToWorld(world)) fail(CANT_MOVE, player.name, string("server"))
                return@overload success(MOVED, player.name, string("server"))
            }
            player.tell(Transfer(string("server"), port))
            success("commands.transferserver.successful")
        }
    }

    /**
     * `changesetting`, which only the console runs, changing a setting
     * while the server runs, until it next starts: whether players may run
     * cheats, or the world's difficulty.
     */
    private fun changeSetting() = command("changesetting", OWNER, cheat = false, description = "commands.change-setting.description") {
        overload(required("setting", EnumType("BoolSettingName", listOf("allow-cheats"))), required("value", booleans)) {
            map.allowCheats = string("value") == "true"
            players.forEach { it.permissionsChanged() }
            success("commands.change-setting.success", "allow-cheats")
        }
        overload(required("setting", EnumType("DifficultySettingName", listOf("difficulty"))), required("value", difficulties)) {
            changeDifficulty(Difficulty.entries.first { it.name.lowercase().startsWith(string("value")) })
        }
        overload(required("setting", EnumType("DifficultySettingName", listOf("difficulty"))), required("value", IntType)) {
            val id = int("value")
            if (id > Difficulty.HARD.ordinal) fail("commands.generic.num.tooBig", id, Difficulty.HARD.ordinal)
            if (id < 0) fail("commands.generic.num.tooSmall", id, 0)
            changeDifficulty(Difficulty.entries[id])
        }
    }

    private fun CommandCall.changeDifficulty(difficulty: Difficulty) {
        world.difficulty = difficulty
        players.forEach { it.tell(SetDifficulty(difficulty)) }
        success("commands.change-setting.success", "difficulty")
    }

    private fun deop() = command("deop", ADMIN, cheat = false) {
        overload(required("player", TargetType)) {
            for (player in pickAnywhere(target("player")).ifEmpty { fail("commands.generic.noTargetMatch") }) {
                val identity = player.player ?: continue
                if (!operators.remove(identity.displayName, identity.xuid)) {
                    error("commands.deop.failed", player.name)
                    continue
                }
                player.permissionsChanged()
                player.message(Text(Text.TRANSLATION, "%commands.deop.message", needsTranslation = true))
                success("commands.deop.success", player.name)
            }
        }
    }

    /** The plugins' IDs, which the client completes: one added since the server started still reads, as a word. */
    private fun pluginIds(name: String, vararg more: String) = SoftEnumType(name, plugins.manifests.map { it.id } + more, anyWord = true)

    /** What the server runs on, and its plugins, or one plugin, by the ID in its plugin.json. */
    private fun about() = command("about", ANY, cheat = false, description = "Shows what the server runs on, and its plugins") {
        overload {
            success("§7This server is running §u$KORE_VERSION§7 for Minecraft §u${config.version}")
            val running = plugins.manifests
            if (running.isEmpty()) success("§7No plugins are running") else success("§7Plugins (§u${running.size}§7): ${running.joinToString("§7, ") { "§u${it.name}" }}")
        }
        overload(required("plugin", pluginIds("Plugin"))) {
            val id = string("plugin")
            val plugin = plugins.manifests.find { it.id.equals(id, ignoreCase = true) } ?: fail("§cThere's no plugin called \"$id\" running: /about lists them")
            success("§u${plugin.name} §7${plugin.version} §8(${plugin.id})")
            if (plugin.authors.isNotEmpty()) success("§7By §u${plugin.authors.joinToString("§7, §u")}")
            if (plugin.description.isNotEmpty()) success("§7${plugin.description}")
            val added = plugins.commands.filter { it.plugin == plugin.id }.mapNotNull { pluginCommands[it.name] }
            if (added.isNotEmpty()) success("§7Commands: ${added.joinToString("§7, ") { "§u/${it.aliases.firstOrNull() ?: it.name}" }}")
        }
    }

    /** Reloads every plugin, or one, by its ID, from the plugins folder as it is now, without touching the world. */
    private fun reload() = command("reload", ADMIN, cheat = false, description = "Reloads the plugins, or one plugin, from their files") {
        overload { reloaded(null) }
        overload(required("plugin", pluginIds("ReloadPlugin", ALL_PLUGINS))) { reloaded(string("plugin").lowercase()) }
    }

    private fun CommandCall.reloaded(id: String?) {
        val outcomes = try {
            plugins.reload(id)
        } catch (e: PluginException) {
            fail("§c${e.message}")
        }
        if (outcomes.isEmpty()) success("§7There are no plugins to reload")
        for (outcome in outcomes) {
            val named = "${outcome.name} ${outcome.version}".trim()
            when (outcome.outcome) {
                Reload.Outcome.RELOADED -> success("§7Reloaded §u$named")
                Reload.Outcome.LOADED -> success("§7Loaded §u$named§7, which is new")
                Reload.Outcome.STOPPED -> success("§7Stopped §u$named§7: ${outcome.why}")
                Reload.Outcome.FAILED -> error(
                    if (plugins.manifests.any { it.id == outcome.id }) "§cCouldn't reload $named, so it carries on as it was: ${outcome.why}" else "§cCouldn't load $named: ${outcome.why}",
                )
            }
            // Players' clients have the commands the server started with, so changed ones wait for a restart.
            if (outcome.changes.isNotEmpty()) {
                success("§eRestart the server to use ${outcome.changes.joinToString("§e, ") { "§u/${it.name}§e (${it.kind.title})" }}")
            }
        }
    }

    private fun stop() = command("stop", OWNER, cheat = true) {
        overload {
            // A player hears it's stopping; the console's log says so as the world saves.
            if (source.entity != null) success("commands.stop.start")
            shutDown()
        }
    }

    /** The players [target] means, for whoever runs the command, from where they are. */
    private fun CommandCall.pick(target: Target): List<Session> = target.select(players, source.entity as? Session, source.origin, source.yaw, source.pitch)

    /** What [target] means among every player in the game, in any world, for commands about the server, like `/kick`. */
    private fun CommandCall.pickAnywhere(target: Target): List<Session> = target.select(everyone, source.entity as? Session, source.origin, source.yaw, source.pitch)

    /** What [target] means among everything commands can pick out, for whoever runs the command, from where they are. */
    private fun CommandCall.pickEntities(target: Target): List<Selectable> = target.select(entities, source.entity, source.origin, source.yaw, source.pitch)

    /** The players the parameter called [name] means, of whom there must be one at least. */
    private fun CommandCall.players(name: String): List<Session> = pick(target(name)).ifEmpty { fail("commands.generic.noTargetMatch") }

    /** The players the parameter called [name] means, or if it's left out, whoever ran the command, who must be a player. */
    private fun CommandCall.playersOrSelf(name: String): List<Session> = if (has(name)) players(name) else self()

    /** Whoever ran the command, as a player. */
    private fun CommandCall.self(): List<Session> = listOfNotNull(source.entity as? Session).ifEmpty { fail("commands.generic.noTargetMatch") }

    /** The players and other entities the parameter called [name] means, of which there must be one at least. */
    private fun CommandCall.entities(name: String): List<Selectable> = pickEntities(target(name)).ifEmpty { fail("commands.generic.noTargetMatch") }

    /** The one player or other entity the parameter called [name] means. */
    private fun CommandCall.onlyEntity(name: String): Selectable = entities(name).singleOrNull() ?: fail("commands.generic.tooManyTargets")

    /**
     * Everything commands can pick out: the players in the game, and the
     * items, experience orbs, falling blocks, projectiles, mobs, armour
     * stands, boats, minecarts, lit TNT, paintings and fishing hooks in the
     * world.
     */
    private val entities: List<Selectable>
        get() = players + worldEntities()

    /** Everything commands can pick out but players, in the dimension the command runs in. */
    private fun worldEntities(): List<WorldEntity> = (
        world.items.map { WorldEntity(it.id, ITEM_TYPE, it.stack.item.displayName, it.position, ITEM_SIZE, ITEM_SIZE, it.tags, it::teleport) { world.removeItem(it.id) } } +
            world.orbs.map { WorldEntity(it.id, ORB_TYPE, ORB_NAME, it.position, ITEM_SIZE, ITEM_SIZE, it.tags, it::teleport) { world.removeOrb(it.id) } } +
            world.fallingBlocks.map {
                WorldEntity(it.id, FALLING_BLOCK_TYPE, FALLING_BLOCK_NAME, it.position, FALLING_BLOCK_SIZE, FALLING_BLOCK_SIZE, it.tags, it::teleport) { world.removeFallingBlock(it.id) }
            } +
            world.projectiles.map { WorldEntity(it.id, it.kind.entity, it.kind.title, it.position, it.kind.width, it.kind.height, it.tags, it::teleport) { world.removeProjectile(it.id) } } +
            // A mob killed dies, dropping what it drops.
            world.mobs.filter { !it.dead }.map { WorldEntity(it.id, it.kind.entity, it.kind.title, it.position, it.width, it.height, it.tags, it::teleport, it.yaw, it::kill) } +
            // An armour stand killed goes, dropping nothing, as BDS's does.
            world.stands.map { WorldEntity(it.id, ARMOR_STAND, STAND_NAME, it.at, 2 * STAND_HALF_WIDTH, STAND_HEIGHT, it.tags, it::teleport) { world.removeStand(it.id) } } +
            // As BDS's: a boat killed leaves nothing but a chest boat's items, a cart its own item whole and what was in it, lit TNT nothing.
            world.boats.map { boat ->
                val feet = Vec3(boat.position[0], boat.position[1] - BOAT_OFFSET, boat.position[2])
                WorldEntity(boat.id, boat.identifier, BOAT_NAME, feet, 2 * BOAT_HALF_WIDTH, BOAT_HEIGHT, boat.tags, boat::teleport) {
                    sessions().landRiders(world.killBoat(boat, game.items))
                }
            } +
            world.carts.map { cart ->
                val feet = Vec3(cart.position[0], cart.position[1] - CART_OFFSET, cart.position[2])
                WorldEntity(cart.id, cart.kind.identifier, CART_NAME, feet, 2 * CART_HALF_WIDTH, CART_HEIGHT, cart.tags, cart::teleport) {
                    sessions().landRiders(world.killCart(cart, game.items))
                }
            } +
            world.primedTnt.map {
                WorldEntity(it.id, TNT, TNT_NAME, Vec3(it.position[0], it.position[1], it.position[2]), 2 * TNT_HALF_SIZE, 2 * TNT_HALF_SIZE, it.tags, it::teleport) { world.removeTnt(it.id) }
            } +
            // A painting stays on its wall; killed, it comes down as broken.
            world.paintings.map {
                WorldEntity(it.id, PAINTING, PAINTING_NAME, it.at, it.motive.width.toFloat(), it.motive.height.toFloat(), it.tags, {}) { world.takeDownPainting(it, drops = true, game.items) }
            } +
            world.hooks.map { WorldEntity(it.id, FISHING_HOOK, HOOK_NAME, Vec3(it.position[0], it.position[1], it.position[2]), HOOK_HEIGHT, HOOK_HEIGHT, it.tags, it::teleport) { world.removeHook(it.id) } }
        ).onEach { it.dimension = world.dimension }

    /** [message] with each selector in it, like `@a`, written out as the names of what it means. */
    private fun CommandCall.expand(message: String): String = message.split(' ').joinToString(" ") { word ->
        val selector = if (word.startsWith('@')) runCatching { readTarget(CommandReader(word)) }.getOrNull() else null
        val found = selector?.let { pickEntities(it) }.orEmpty()
        if (found.isEmpty()) word else found.joinToString(", ") { it.name }
    }

    private fun tellEveryone(text: Text) = everyone.forEach { it.message(text) }

    private fun xuidOf(source: CommandSource) = (source.entity as? Session)?.player?.xuid.orEmpty()

    /** An item's full name, from the name a command gave, which can leave out the namespace. */
    private fun itemName(name: String) = if (':' in name) name else "minecraft:$name"
}

/**
 * Something in the world besides a player that commands can pick out, by
 * the game's name for its kind, and what it's called, which for an item is
 * the item's name, as wide and tall as it is, with its tags, which
 * [teleport] moves and [remove] takes away.
 */
private class WorldEntity(
    /** Its entity ID. */
    val id: Long,
    override val type: String,
    override val name: String,
    override val feet: Vec3,
    override val width: Float,
    override val height: Float,
    override val tags: MutableSet<String>,
    val teleport: (Vec3) -> Unit,
    override val yaw: Float = 0f,
    val remove: () -> Unit,
) : Selectable {
    override val pitch get() = 0f
    override val gameMode: GameMode? get() = null
    override var dimension: Dimension? = null
}

/** The soft enum of the tags there are, which players' clients complete `/tag`'s names from. */
const val TAG_NAMES = "TagValues"

/** Where `/execute if score` keeps the source's objective, as both its objectives are named `objective`. */
private const val SOURCE_OBJECTIVE = "sourceObjective"

/** How much farther a step in the overworld goes than one in the Nether, as `/execute in` scales positions across. */
private const val NETHER_SCALE = 8f

/** The most blocks `/execute if blocks` compares, as BDS's cap. */
private const val MAX_EXECUTE_BLOCKS = 32768

/** The soft enum of the objectives' names, which players' clients complete `/scoreboard`'s objectives from. */
const val OBJECTIVE_NAMES = "ScoreboardObjectives"

/** The longest objective name Bedrock takes. */
private const val MAX_OBJECTIVE_NAME = 32

private const val NO_OBJECTIVE = "commands.scoreboard.objectiveNotFound"

/** How `/scoreboard players operation` can put two scores together. */
private val SCORE_OPERATIONS = listOf("+=", "-=", "*=", "/=", "%=", "=", "<", ">", "><")

/**
 * [operation] on a target's score, [mine], and another's, [theirs], as
 * BDS's do: what each is after. Dividing by 0 leaves the score, and `/=`
 * and `%=` go toward 0, as -7 / 2 is -3. Only `><` changes theirs, swapping.
 */
internal fun operate(operation: String, mine: Int, theirs: Int): Pair<Int, Int> = when (operation) {
    "+=" -> mine + theirs to theirs
    "-=" -> mine - theirs to theirs
    "*=" -> mine * theirs to theirs
    "/=" -> (if (theirs == 0) mine else mine / theirs) to theirs
    "%=" -> (if (theirs == 0) mine else mine % theirs) to theirs
    "=" -> theirs to theirs
    "<" -> minOf(mine, theirs) to theirs
    ">" -> maxOf(mine, theirs) to theirs
    else -> theirs to mine
}
