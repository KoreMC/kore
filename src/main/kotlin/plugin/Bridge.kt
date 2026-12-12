package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.graalvm.polyglot.Value
import org.koremc.gameModeTitled
import org.koremc.protocol.SetHud
import org.koremc.protocol.Text
import org.koremc.title
import org.koremc.world.BlockPos
import org.koremc.world.Vec3

// How the server and plugins talk, after Basalt's scripts: the server writes what an event is about
// as JSON, a player as { "$player": ... }, a block as { "$block": ... } and a block's kind as
// { "$permutation": ... }, which @kore-bds/core makes its classes of; and their methods call
// back into the server by name, with plain values, through [PluginOps].

/** A player as plugins are given them. */
internal fun playerRef(player: PluginPlayer): JsonObject = buildJsonObject {
    putJsonObject("\$player") {
        put("id", player.entityId.toString())
        put("name", player.name)
        put("xuid", player.xuid)
    }
}

/** The block at [pos] as plugins are given it, which reads what's there as they ask. */
internal fun blockRef(pos: BlockPos): JsonObject = buildJsonObject {
    putJsonObject("\$block") {
        put("x", pos.x)
        put("y", pos.y)
        put("z", pos.z)
    }
}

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
 * world opens there's no [server] to call, as at startup.
 */
internal class PluginOps(private val server: () -> PluginServer?) {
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
        fun player(): PluginPlayer = text(0).toLongOrNull()?.let(server::player) ?: throw CallFailure("InvalidEntityError", "The player is no longer in the game")
        fun block() = BlockPos(number(0).toInt(), number(1).toInt(), number(2).toInt())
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
        return when (op) {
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
            "block.typeId" -> server.blockAt(block())?.let(::JsonPrimitive) ?: JsonNull
            "block.setType" -> {
                val pos = block()
                if (server.blockAt(pos) == null) throw CallFailure("LocationOutOfWorldBoundariesError", "${pos.x}, ${pos.y}, ${pos.z} is outside the world")
                server.setBlock(pos, text(3).let { if (':' in it) it else "minecraft:$it" })
                JsonNull
            }
            else -> throw IllegalArgumentException("Kore has no $op")
        }
    }
}
