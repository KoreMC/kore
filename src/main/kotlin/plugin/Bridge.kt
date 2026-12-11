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
