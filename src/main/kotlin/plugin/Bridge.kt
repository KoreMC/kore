package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.graalvm.polyglot.Value
import org.koremc.gameModeTitled
import org.koremc.protocol.SetHud
import org.koremc.protocol.Text
import org.koremc.title
import org.koremc.world.BlockPos
import org.koremc.world.DamageCause
import org.koremc.world.Dimension
import org.koremc.world.DynamicProperties
import org.koremc.MOST_MAX_HEALTH
import org.koremc.world.Face
import org.koremc.world.Display
import org.koremc.world.DisplaySlot
import org.koremc.world.Objective
import org.koremc.world.Participant
import org.koremc.world.Vec3

// How the server and plugins talk, after Basalt's scripts: the server writes what an event is about
// as JSON, a player as { "$player": ... }, a block as { "$block": ... } and a block's kind as
// { "$permutation": ... }, which @kore-bds/core makes its classes of; and their methods call
// back into the server by name, with plain values, through [PluginOps].

/** A player as plugins are given them. */
/** What's shown of an objective to plugins. */
private fun objectiveRef(objective: Objective) = buildJsonObject {
    put("id", objective.name)
    put("displayName", objective.displayName)
}

/** Script API's `ScoreboardIdentityType`, by a participant's type. */
private val IDENTITY_TYPES = mapOf(1 to "Player", 2 to "Entity", 3 to "FakePlayer")

internal fun playerRef(player: PluginPlayer): JsonObject = buildJsonObject {
    putJsonObject("\$player") {
        put("id", player.entityId.toString())
        put("name", player.name)
        put("xuid", player.xuid)
    }
}

/** The block at [pos] as plugins are given it, which reads what's there as they ask. */
internal fun blockRef(pos: BlockPos, dimension: Dimension = Dimension.OVERWORLD): JsonObject = buildJsonObject {
    putJsonObject("\$block") {
        put("x", pos.x)
        put("y", pos.y)
        put("z", pos.z)
        put("dimension", dimension.scriptName)
    }
}

/** [dimension] as an event gives it, for a `Dimension`. */
internal fun dimensionRef(dimension: Dimension): JsonObject = buildJsonObject { put("\$dimension", dimension.scriptName) }

/** A kind of block, the block called [name] as Script API's `BlockPermutation`, which keeps it. */
internal fun permutationRef(name: String): JsonObject = buildJsonObject { put("\$permutation", name) }

/** [vector] as Script API's `Vector3`. */
internal fun vectorOf(vector: Vec3): JsonObject = buildJsonObject {
    put("x", vector.x)
    put("y", vector.y)
    put("z", vector.z)
}

/** What a call into the server failed with, as the error @kore-bds/core throws for it, by its class's name. */
internal class CallFailure(val kind: String, message: String) : Exception(message)

/**
 * What plugins call into the server by: Script API's methods on players,
 * blocks and the world, each by name, with plain values, answering with
 * JSON, `{ "ok": value }` or `{ "error": kind, "message": why }`, which
 * @kore-bds/core turns into what the method returns or throws. Until the
 * world opens there's no [server] to call, as at startup. Dynamic
 * properties the plugin keeps are [plugin]'s own, which others never see.
 */
internal class PluginOps(
    private val plugin: String,
    private val server: () -> PluginServer?,
    /** Where what becomes of a form the plugin showed goes, by the token the plugin gave it. */
    private val formAnswered: (Int, FormAnswer) -> Unit = { _, _ -> },
    /** What the plugin hears of the virtual container it made by each ID. */
    private val virtualListener: (Int) -> VirtualContainerListener = { object : VirtualContainerListener {} },
) {
    /** The virtual containers the plugin made, by ID. */
    private val virtuals = HashMap<Int, VirtualContainer>()
    private var lastVirtual = 0

    /** Closes every virtual container the plugin made, for good, as it stops. */
    fun discardVirtuals() {
        virtuals.values.forEach(VirtualContainer::discard)
        virtuals.clear()
    }

    fun call(op: String, args: List<Value>): String = try {
        JsonObject(mapOf("ok" to run(op, args))).toString()
    } catch (e: CallFailure) {
        JsonObject(mapOf("error" to JsonPrimitive(e.kind), "message" to JsonPrimitive(e.message))).toString()
    } catch (e: IllegalArgumentException) {
        JsonObject(mapOf("error" to JsonPrimitive("Error"), "message" to JsonPrimitive(e.message))).toString()
    }

    private fun run(op: String, args: List<Value>): JsonElement {
        val server = server() ?: throw CallFailure("Error", "The world isn't open yet: reach it from an event, or a timer, once the server's started")
        fun text(at: Int) = args.getOrNull(at)?.takeIf { it.isString }?.asString() ?: throw IllegalArgumentException("$op needs text as its argument ${at + 1}")
        fun number(at: Int) = args.getOrNull(at)?.takeIf { it.isNumber }?.asDouble() ?: throw IllegalArgumentException("$op needs a number as its argument ${at + 1}")
        fun playerAt(at: Int): PluginPlayer = text(at).toLongOrNull()?.let(server::player) ?: throw CallFailure("InvalidEntityError", "The player is no longer in the game")
        fun player(): PluginPlayer = playerAt(0)
        fun virtual(): VirtualContainer = virtuals[number(0).toInt()] ?: throw IllegalArgumentException("There's no such virtual container")
        fun block() = BlockPos(number(0).toInt(), number(1).toInt(), number(2).toInt())
        fun dimension(at: Int) = args.getOrNull(at)?.takeIf { it.isString }?.asString()?.let { dimensionNamed(it) ?: throw IllegalArgumentException("There's no dimension called $it") } ?: Dimension.OVERWORLD
        fun message(kind: Int, at: Int) = Text(if (text(kind) == "json") Text.OBJECT else Text.RAW, text(at))
        fun screen(kind: Int, at: Int) = ScreenText(text(at), raw = text(kind) == "json")
        fun ticks(at: Int) = number(at).let { if (it.isFinite() && it >= 0 && it <= Int.MAX_VALUE) it.toInt() else throw CallFailure("ArgumentOutOfBoundsError", "A title's times are ticks, none or more") }
        fun barProgress(at: Int) = number(at).let { if (it.isFinite() && it >= 0 && it <= 100) it.toFloat() else throw CallFailure("ArgumentOutOfBoundsError", "A boss bar's progress is 0 to 100, not $it") }
        fun barColor(at: Int) = number(at).toInt().takeIf { it in 0..7 } ?: throw IllegalArgumentException("${number(at)} isn't a BossBarColor")
        fun lines(at: Int): List<String> {
            val list = args.getOrNull(at)?.takeIf { it.hasArrayElements() } ?: throw IllegalArgumentException("$op needs a list of lines")
            if (list.arraySize > Sidebar.MAX_LINES) throw CallFailure("ArgumentOutOfBoundsError", "A sidebar has at most ${Sidebar.MAX_LINES} lines, not ${list.arraySize}")
            return (0 until list.arraySize).map { line -> list.getArrayElement(line).takeIf { it.isString }?.asString() ?: throw IllegalArgumentException("A sidebar's lines are plain text") }
        }
        val board = server.scoreboard
        fun objective(at: Int) = board.objective(text(at)) ?: throw IllegalArgumentException("The objective ${text(at)} has been removed")
        // A participant comes as a pair: a player by their ID, a scoreboard identity by its own, or a fake player's name.
        fun participant(at: Int): Participant {
            val pair = args.getOrNull(at)?.takeIf { it.hasArrayElements() && it.arraySize == 2L } ?: throw IllegalArgumentException("$op needs a participant")
            val of = pair.getArrayElement(1)
            return when (pair.getArrayElement(0).asString()) {
                "player" -> of.asString().toLongOrNull()?.let(server::player)?.let { Participant.Player(it.uniqueId) }
                    ?: throw CallFailure("InvalidEntityError", "The player is no longer in the game")
                "identity" -> board.participant(of.asLong()) ?: throw IllegalArgumentException("The scoreboard identity ${of.asLong()} is no longer valid")
                else -> Participant.Fake(of.asString())
            }
        }
        fun slotIn(at: Int, size: Int) = number(at).let { if (it == Math.floor(it) && it >= 0 && it < size) it.toInt() else throw CallFailure("ArgumentOutOfBoundsError", "A slot is a whole number from 0 to ${size - 1}, not $it") }
        fun hearts(at: Int, least: Float, what: String) = number(at).let {
            if (it.isFinite() && it >= least && it <= MOST_MAX_HEALTH) it.toFloat() else throw CallFailure("ArgumentOutOfBoundsError", "$what is $least to ${MOST_MAX_HEALTH.toInt()}, not $it")
        }
        // An item comes as its JSON, from @kore-bds/core's ItemStack, with what the plugin keeps on it.
        fun item(at: Int): PluginItem? {
            val raw = args.getOrNull(at)?.takeIf { it.isString }?.asString() ?: return null
            val wire = org.koremc.settingsJson.parseToJsonElement(raw) as? JsonObject ?: throw IllegalArgumentException("$op needs an ItemStack")
            return PluginItem(
                typeId = wire["typeId"]?.text ?: throw IllegalArgumentException("$op needs an ItemStack"),
                amount = wire["amount"]?.wholeNumber?.toInt() ?: 1,
                nameTag = wire["nameTag"]?.text,
                lore = (wire["lore"] as? JsonArray)?.mapNotNull { it.text }.orEmpty(),
                properties = mapOf(plugin to ((wire["properties"] as? JsonObject)?.mapNotNull { (key, value) -> propertyValue(value)?.let { key to it } }?.toMap().orEmpty())),
                data = wire["data"]?.text,
            )
        }
        fun equipmentSlot(at: Int) = EquipmentSlot.named(text(at)) ?: throw IllegalArgumentException("${text(at)} isn't an EquipmentSlot")
        // A property's value comes as its JSON, or nothing to take it away.
        fun property(at: Int): JsonElement? {
            val raw = args.getOrNull(at)?.takeIf { it.isString }?.asString() ?: return null
            return propertyValue(org.koremc.settingsJson.parseToJsonElement(raw)) ?: throw IllegalArgumentException("A dynamic property is true or false, a number, text or a Vector3")
        }
        fun properties(of: DynamicProperties) = JsonObject(of[plugin])
        fun score(at: Int) = number(at).let { if (it.isFinite() && it >= Int.MIN_VALUE && it <= Int.MAX_VALUE) it.toInt() else throw CallFailure("ArgumentOutOfBoundsError", "A score is a whole number that fits in 32 bits, not $it") }
        fun slot(at: Int) = when (text(at)) {
            "Sidebar" -> DisplaySlot.SIDEBAR
            "BelowName" -> DisplaySlot.BELOW_NAME
            else -> throw IllegalArgumentException("${text(at)} isn't a DisplaySlotId")
        }
        fun identity(id: Long) = buildJsonObject {
            val holder = board.participant(id)
            val online = (holder as? Participant.Player)?.let { player -> server.players.find { it.uniqueId == player.uniqueId } }
            put("id", id)
            put("type", IDENTITY_TYPES[holder?.type])
            put(
                "displayName",
                when (holder) {
                    is Participant.Fake -> holder.name
                    is Participant.Entity -> holder.uniqueId.toString()
                    // As BDS names an offline player's score.
                    else -> online?.name ?: "Player Offline"
                },
            )
            online?.let { put("player", playerRef(it)) }
        }
        return when (op) {
            "scoreboard.addObjective" -> {
                val id = text(0).takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("An objective's ID isn't empty")
                val shown = args.getOrNull(1)?.takeIf { it.isString }?.asString() ?: id
                objectiveRef(board.addObjective(id, shown) ?: throw IllegalArgumentException("There's already an objective called $id"))
            }
            "scoreboard.removeObjective" -> JsonPrimitive(board.removeObjective(text(0)))
            "scoreboard.objective" -> board.objective(text(0))?.let(::objectiveRef) ?: JsonNull
            "scoreboard.objectives" -> JsonArray(board.all.map(::objectiveRef))
            "scoreboard.display" -> board.display(slot(0))?.let { shown ->
                buildJsonObject {
                    put("objective", objectiveRef(shown.objective))
                    put("sortOrder", if (shown.ascending) 0 else 1)
                }
            } ?: JsonNull
            "scoreboard.setDisplay" -> {
                val slot = slot(0)
                val shown = args.getOrNull(1)?.takeIf { it.isString }?.let { Display(objective(1), ascending = number(2) == 0.0) }
                board.setDisplay(slot, shown)?.let { objectiveRef(it.objective) } ?: JsonNull
            }
            "scoreboard.participants" -> {
                val of = args.getOrNull(0)?.takeIf { it.isString }?.let { objective(0) }
                JsonArray(board.participants(of).map(::identity))
            }
            "scoreboard.score" -> board.score(objective(0), participant(1))?.let(::JsonPrimitive) ?: JsonNull
            "scoreboard.scores" -> JsonArray(
                objective(0).scores.map { (id, score) ->
                    buildJsonObject {
                        put("participant", identity(id))
                        put("score", score)
                    }
                },
            )
            "scoreboard.setScore" -> board.setScore(objective(0), participant(1), score(2)).let { JsonNull }
            // Past the most a score can be, it wraps, as BDS's do.
            "scoreboard.addScore" -> {
                val objective = objective(0)
                val holder = participant(1)
                val now = (board.score(objective, holder) ?: 0) + score(2)
                board.setScore(objective, holder, now)
                JsonPrimitive(now)
            }
            "scoreboard.removeParticipant" -> JsonPrimitive(board.removeScore(objective(0), participant(1)))
            "player.scoreboardIdentity" -> board.idOf(Participant.Player(player().uniqueId))?.let(::identity) ?: JsonNull
            "world.players" -> JsonArray(server.players.map(::playerRef))
            "world.sendMessage" -> server.tellEveryone(message(0, 1)).let { JsonNull }
            "world.runCommand" -> JsonPrimitive(server.runCommand(text(0)).successes)
            "player.valid" -> JsonPrimitive(text(0).toLongOrNull()?.let(server::player) != null)
            "player.location" -> vectorOf(player().feet)
            "player.rotation" -> player().let { buildJsonObject { put("x", it.pitch); put("y", it.yaw) } }
            "player.gameMode" -> JsonPrimitive(player().gameMode.title)
            "player.setGameMode" -> {
                val mode = gameModeTitled(text(1)) ?: throw IllegalArgumentException("There's no game mode called ${text(1)}")
                player().changeGameMode(mode)
                JsonNull
            }
            "player.isOperator" -> JsonPrimitive(player().isOperator)
            "player.world" -> JsonPrimitive(player().worldName)
            "player.transfer" -> player().transfer(text(1), number(2).toInt()).let { JsonNull }
            "server.worlds" -> JsonArray(server.worldNames.map(::JsonPrimitive))
            "server.moveToWorld" -> JsonPrimitive(server.moveToWorld(player(), text(1)))
            "player.addTag" -> JsonPrimitive(player().addTag(text(1)))
            "player.removeTag" -> JsonPrimitive(player().tags.remove(text(1)))
            "player.hasTag" -> JsonPrimitive(text(1) in player().tags)
            "player.tags" -> JsonArray(player().tags.map(::JsonPrimitive))
            // A title's texts come as their kind, "raw" or "json", and the text, as messages do.
            "player.setTitle" -> {
                val player = player()
                val subtitle = if (args.getOrNull(3)?.isString == true) screen(3, 4) else null
                val times = if (args.getOrNull(5)?.isNumber == true) TitleTimes(ticks(5), ticks(6), ticks(7)) else null
                player.setTitle(screen(1, 2), subtitle, times)
                JsonNull
            }
            "player.updateSubtitle" -> player().updateSubtitle(screen(1, 2)).let { JsonNull }
            "player.setActionBar" -> player().setActionBar(screen(1, 2)).let { JsonNull }
            "player.clearTitle" -> player().clearTitle(reset = false).let { JsonNull }
            "player.resetTitle" -> player().clearTitle(reset = true).let { JsonNull }
            "player.setHud" -> {
                val player = player()
                val hide = args.getOrNull(1)?.takeIf { it.isBoolean }?.asBoolean() ?: throw IllegalArgumentException("setHud takes whether to hide")
                val list = args.getOrNull(2)?.takeIf { it.hasArrayElements() } ?: throw IllegalArgumentException("setHud takes a list of HUD elements")
                val elements = (0 until list.arraySize).map { at ->
                    list.getArrayElement(at).takeIf { it.fitsInInt() }?.asInt()?.takeIf { it in 0..SetHud.LAST_ELEMENT }
                        ?: throw IllegalArgumentException("${list.getArrayElement(at)} isn't a HudElement")
                }
                player.setHudVisibility(hide, elements)
                JsonNull
            }
            "player.hiddenHud" -> JsonArray(player().hiddenHud.map(::JsonPrimitive))
            "player.popup" -> player().showHudText(Text.POPUP, text(1)).let { JsonNull }
            "player.jukeboxPopup" -> player().showHudText(Text.JUKEBOX_POPUP, text(1)).let { JsonNull }
            "player.tip" -> player().showHudText(Text.TIP, text(1)).let { JsonNull }
            "player.toast" -> player().showToast(text(1), text(2)).let { JsonNull }
            "form.show" -> {
                val json = text(1)
                if (json.length > LONGEST_FORM) throw CallFailure("Error", "A form's JSON can't be longer than $LONGEST_FORM characters")
                val token = number(2).toInt()
                player().showForm(json) { formAnswered(token, it) }
                JsonNull
            }
            "form.closeAll" -> player().closeForms().let { JsonNull }
            "virtual.create" -> {
                val size = number(0).takeIf { it == Math.floor(it) && it >= 1 && it <= VIRTUAL_CONTAINER_MOST }?.toInt()
                    ?: throw CallFailure("PropertyOutOfBoundsError", "A virtual container has from 1 to $VIRTUAL_CONTAINER_MOST slots, not ${number(0)}")
                val title = text(1)
                if (title.length > LONGEST_CONTAINER_TITLE) throw CallFailure("PropertyOutOfBoundsError", "A virtual container's title can't be longer than $LONGEST_CONTAINER_TITLE characters")
                val id = ++lastVirtual
                virtuals[id] = server.createVirtualContainer(size, title, virtualListener(id))
                JsonPrimitive(id)
            }
            "virtual.items" -> virtual().let { box -> JsonArray((0 until box.size).map { slot -> box.item(slot)?.let(::itemRef) ?: JsonNull }) }
            "virtual.item" -> virtual().let { box -> box.item(slotIn(1, box.size))?.let(::itemRef) ?: JsonNull }
            "virtual.setItem" -> virtual().let { box -> box.setItem(slotIn(1, box.size), item(2)) }.let { JsonNull }
            "virtual.addItem" -> JsonPrimitive(virtual().addItem(item(1) ?: throw IllegalArgumentException("addItem needs an ItemStack")))
            "virtual.viewers" -> JsonArray(virtual().viewers.map(::playerRef))
            "virtual.open" -> virtual().open(playerAt(1))?.let(::JsonPrimitive) ?: JsonNull
            "virtual.close" -> virtual().let { box -> JsonPrimitive(box.close(if (args.getOrNull(1)?.isNull != false) null else playerAt(1))) }
            "player.bossBar" -> player().bossBars[text(1)]?.let { bar ->
                buildJsonObject {
                    put("title", bar.title)
                    put("progress", bar.progress)
                    put("color", bar.color)
                }
            } ?: JsonNull
            "player.bossBars" -> JsonArray(player().bossBars.keys.map(::JsonPrimitive))
            "player.setBossBar" -> {
                val player = player()
                player.setBossBar(text(1), BossBar(text(2), barProgress(3), barColor(4)))
                JsonNull
            }
            // Only a bar the player has changes: one taken away since stays away.
            "player.changeBossBar" -> {
                val player = player()
                val id = text(1)
                val bar = player.bossBars[id] ?: throw CallFailure("InvalidBossBarError", "The player's boss bar $id has been taken away")
                val changed = when (text(2)) {
                    "title" -> bar.copy(title = text(3))
                    "progress" -> bar.copy(progress = barProgress(3))
                    "color" -> bar.copy(color = barColor(3))
                    else -> throw IllegalArgumentException("A boss bar has no ${text(2)}")
                }
                player.setBossBar(id, changed)
                JsonNull
            }
            "player.removeBossBar" -> {
                val player = player()
                val had = text(1) in player.bossBars
                player.setBossBar(text(1), null)
                JsonPrimitive(had)
            }
            "player.sidebar" -> player().sidebar?.let { sidebar ->
                buildJsonObject {
                    put("title", sidebar.title)
                    put("lines", JsonArray(sidebar.lines.map(::JsonPrimitive)))
                }
            } ?: JsonNull
            "player.setSidebar" -> {
                val player = player()
                player.setSidebar(Sidebar(text(1), lines(2)))
                JsonNull
            }
            // Only a sidebar the player has changes: one taken away since stays away.
            "player.changeSidebar" -> {
                val player = player()
                val sidebar = player.sidebar ?: throw CallFailure("InvalidSidebarError", "The player's sidebar has been taken away")
                val changed = when (text(1)) {
                    "title" -> sidebar.copy(title = text(2))
                    "lines" -> sidebar.copy(lines = lines(2))
                    // A line past the last comes after blank ones.
                    "line" -> {
                        val at = number(2).takeIf { it == Math.floor(it) && it >= 0 && it < Sidebar.MAX_LINES }?.toInt()
                            ?: throw CallFailure("ArgumentOutOfBoundsError", "A sidebar's lines are 0 to ${Sidebar.MAX_LINES - 1}, not ${number(2)}")
                        val lines = sidebar.lines.toMutableList()
                        while (lines.size <= at) lines += ""
                        lines[at] = text(3)
                        sidebar.copy(lines = lines)
                    }
                    else -> throw IllegalArgumentException("A sidebar has no ${text(1)}")
                }
                player.setSidebar(changed)
                JsonNull
            }
            "player.removeSidebar" -> {
                val player = player()
                val had = player.sidebar != null
                player.setSidebar(null)
                JsonPrimitive(had)
            }
            "player.setOperator" -> {
                val operator = args.getOrNull(1)?.takeIf { it.isBoolean }?.asBoolean() ?: throw IllegalArgumentException("setOperator takes true or false")
                JsonPrimitive(player().setOperator(operator))
            }
            "player.kick" -> {
                val player = player()
                player.kick(args.getOrNull(1)?.takeIf { it.isString }?.asString()?.takeIf { it.isNotEmpty() })
                JsonNull
            }
            "player.flight" -> player().let {
                buildJsonObject {
                    put("allowFlight", it.mayFly)
                    put("isFlying", it.isFlying)
                    put("horizontal", it.flySpeed)
                    put("vertical", it.verticalFlySpeed)
                }
            }
            "player.setAllowFlight" -> {
                val allowed = args.getOrNull(1)?.takeIf { it.isBoolean }?.asBoolean() ?: throw IllegalArgumentException("allowFlight is true or false")
                player().allowFlight(allowed)
                JsonNull
            }
            "player.resetAllowFlight" -> player().allowFlight(null).let { JsonNull }
            "player.setFlySpeed" -> {
                val player = player()
                val horizontal = number(1).toFloat()
                val vertical = number(2).toFloat()
                if (!horizontal.isFinite() || !vertical.isFinite() || horizontal < 0 || vertical < 0) throw IllegalArgumentException("Fly speeds are numbers, none or more")
                player.changeFlySpeed(horizontal, vertical)
                JsonNull
            }
            "player.sendMessage" -> player().message(message(1, 2)).let { JsonNull }
            "player.runCommand" -> JsonPrimitive(player().runCommand(text(1)).successes)
            "player.teleport" -> {
                val player = player()
                val pitch = args.getOrNull(4)?.takeIf { it.isNumber }?.asFloat() ?: player.pitch
                val yaw = args.getOrNull(5)?.takeIf { it.isNumber }?.asFloat() ?: player.yaw
                player.teleport(Vec3(number(1).toFloat(), number(2).toFloat(), number(3).toFloat()), yaw, pitch)
                JsonNull
            }
            // A block's dimension comes after where it is, the overworld if it's left out.
            "block.typeId" -> server.blockAt(block(), dimension(3))?.let(::JsonPrimitive) ?: JsonNull
            "block.setType" -> {
                val pos = block()
                val dimension = dimension(4)
                if (server.blockAt(pos, dimension) == null) throw CallFailure("LocationOutOfWorldBoundariesError", "${pos.x}, ${pos.y}, ${pos.z} is outside the ${dimension.title}")
                server.setBlock(pos, text(3).let { if (':' in it) it else "minecraft:$it" }, dimension)
                JsonNull
            }
            "player.dimension" -> JsonPrimitive(player().dimension.scriptName)
            "player.health" -> player().let {
                buildJsonObject {
                    put("current", it.health)
                    put("max", it.maxHealth)
                    put("base", it.baseMaxHealth)
                    put("absorption", it.absorption)
                }
            }
            "player.setHealth" -> {
                val health = number(1)
                if (!health.isFinite()) throw CallFailure("ArgumentOutOfBoundsError", "Health is a number, not $health")
                player().let { it.setHealth(health.coerceIn(0.0, it.maxHealth.toDouble()).toFloat()) }
                JsonNull
            }
            "player.setMaxHealth" -> {
                val max = if (args.getOrNull(1)?.isNull != false) null else hearts(1, 1f, "The most health a player can have")
                player().setBaseMaxHealth(max)
                JsonNull
            }
            "player.setAbsorption" -> player().setAbsorption(hearts(1, 0f, "Absorption")).let { JsonNull }
            "player.inventorySize" -> JsonPrimitive(player().inventorySize)
            "player.items" -> player().let { who -> JsonArray((0 until who.inventorySize).map { slot -> who.item(slot)?.let(::itemRef) ?: JsonNull }) }
            "player.item" -> player().let { who -> who.item(slotIn(1, who.inventorySize))?.let(::itemRef) ?: JsonNull }
            "player.setItem" -> player().let { who -> who.setItem(slotIn(1, who.inventorySize), item(2)) }.let { JsonNull }
            "player.addItem" -> JsonPrimitive(player().addItem(item(1) ?: throw IllegalArgumentException("addItem needs an ItemStack")))
            "player.equipment" -> player().equipment(equipmentSlot(1))?.let(::itemRef) ?: JsonNull
            "player.setEquipment" -> JsonPrimitive(player().setEquipment(equipmentSlot(1), item(2)))
            "player.armour" -> player().armour.let { (points, toughness) ->
                buildJsonObject {
                    put("armor", points)
                    put("toughness", toughness)
                }
            }
            "player.property" -> player().dynamicProperties[plugin][text(1)] ?: JsonNull
            "player.properties" -> properties(player().dynamicProperties)
            "player.setProperty" -> player().dynamicProperties.set(plugin, text(1), property(2)).let { JsonNull }
            "player.clearProperties" -> player().dynamicProperties.clear(plugin).let { JsonNull }
            "world.property" -> server.dynamicProperties[plugin][text(0)] ?: JsonNull
            "world.properties" -> properties(server.dynamicProperties)
            "world.setProperty" -> server.dynamicProperties.set(plugin, text(0), property(1)).let { JsonNull }
            "world.clearProperties" -> server.dynamicProperties.clear(plugin).let { JsonNull }
            "types" -> server.types.let { types ->
                buildJsonObject {
                    put("biomes", JsonObject(types.biomes.mapValues { (_, tags) -> JsonArray(tags.map(::JsonPrimitive)) }))
                    put("blocks", JsonArray(types.blocks.map(::JsonPrimitive)))
                    put("items", JsonArray(types.items.map(::JsonPrimitive)))
                    put("entities", JsonArray(types.entities.map(::JsonPrimitive)))
                    put("effects", JsonArray(types.effects.map(::JsonPrimitive)))
                    put("enchantments", JsonObject(types.enchantments.mapValues { (_, level) -> JsonPrimitive(level) }))
                    put("dimensions", JsonArray(types.dimensions.map(::JsonPrimitive)))
                }
            }
            "item.maxAmount" -> JsonPrimitive(server.maxAmountOf(text(0)) ?: throw CallFailure("TypeError", "There's no item called ${text(0)}"))
            else -> throw IllegalArgumentException("Kore has no $op")
        }
    }
}

/** [item] as an event gives it, for an `ItemStack`. */
internal fun itemRef(item: PluginItem): JsonObject = buildJsonObject {
    putJsonObject("\$item") {
        put("typeId", item.typeId)
        put("amount", item.amount)
        item.nameTag?.let { put("nameTag", it) }
        if (item.lore.isNotEmpty()) put("lore", JsonArray(item.lore.map(::JsonPrimitive)))
        put("maxAmount", item.maxAmount)
        // Every plugin's, by its ID, of which @kore-bds/core gives each plugin only its own.
        if (item.properties.isNotEmpty()) put("properties", JsonObject(item.properties.mapValues { (_, values) -> JsonObject(values) }))
        item.data?.let { put("data", it) }
    }
}

/** The longest text a dynamic property, or its key, can be, as Script API's. */
internal const val LONGEST_PROPERTY = 32767

/** The longest a form's JSON can be, which is far more than a form shows. */
private const val LONGEST_FORM = 1 shl 20

/** The longest title a virtual container has, as the client takes it. */
private const val LONGEST_CONTAINER_TITLE = 256

/** [value] as a dynamic property keeps it, or null if it can't: true or false, a finite number, text, or a vector of finite numbers. */
internal fun propertyValue(value: JsonElement): JsonElement? = when {
    value is JsonObject -> {
        val parts = listOf("x", "y", "z").map { (value[it] as? JsonPrimitive)?.takeIf { part -> !part.isString }?.doubleOrNull?.takeIf(Double::isFinite) ?: return null }
        buildJsonObject {
            put("x", parts[0])
            put("y", parts[1])
            put("z", parts[2])
        }
    }
    value !is JsonPrimitive || value is JsonNull -> null
    value.isString -> value.takeIf { it.content.length <= LONGEST_PROPERTY }
    value.booleanOrNull != null -> value
    else -> value.doubleOrNull?.takeIf(Double::isFinite)?.let(::JsonPrimitive)
}

/** What hurt someone, as Script API's `EntityDamageCause` names it. */
internal val DamageCause.scriptName: String
    get() = when (this) {
        DamageCause.FALL -> "fall"
        DamageCause.VOID -> "void"
        DamageCause.LAVA -> "lava"
        DamageCause.FIRE -> "fire"
        DamageCause.BURNING -> "fireTick"
        DamageCause.MAGMA -> "magma"
        DamageCause.CACTUS, DamageCause.BERRY_BUSH -> "contact"
        DamageCause.SUFFOCATION -> "suffocation"
        DamageCause.DROWNING -> "drowning"
        DamageCause.LIGHTNING -> "lightning"
        DamageCause.ATTACK, DamageCause.MOB -> "entityAttack"
        DamageCause.THORNS -> "thorns"
        DamageCause.EXPLOSION -> "entityExplosion"
        DamageCause.BLAST, DamageCause.BAD_RESPAWN_POINT -> "blockExplosion"
        DamageCause.PROJECTILE, DamageCause.ARROW, DamageCause.TRIDENT, DamageCause.FIREBALL -> "projectile"
        DamageCause.MAGIC -> "magic"
        DamageCause.FIREWORKS -> "fireworks"
        DamageCause.WITHER -> "wither"
        DamageCause.STARVATION -> "starve"
        DamageCause.FLY_INTO_WALL -> "flyIntoWall"
    }

/** A block's face, as Script API's `Direction` names it. */
internal val Face.scriptName: String get() = name.lowercase().replaceFirstChar(Char::uppercase)

/** The dimension, as Script API names it. */
internal val Dimension.scriptName: String get() = "minecraft:$title"

/** The dimension Script API names [name], with or without its namespace. */
internal fun dimensionNamed(name: String): Dimension? = Dimension.entries.find { it.scriptName == name || it.title == name }

/** The weather's kinds, as Script API's `WeatherType` names them. */
internal val WEATHER_TYPES = setOf("Clear", "Rain", "Thunder")

/** The weather, [raining], and [thundering] with it, as Script API's `WeatherType` names it. */
internal fun weatherType(raining: Boolean, thundering: Boolean) = if (raining && thundering) "Thunder" else if (raining) "Rain" else "Clear"

/** [this] as text, if it's text. */
internal val JsonElement.text: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** [this] as a whole number, if it's one. */
internal val JsonElement.wholeNumber: Long?
    get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it == Math.floor(it) && kotlin.math.abs(it) <= Long.MAX_VALUE }?.toLong()

/** Whether [value] is an amount of health: a number, none or more. */
internal fun amount(value: JsonElement) = (value as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { it.isFinite() && it >= 0 && it <= Float.MAX_VALUE } == true
