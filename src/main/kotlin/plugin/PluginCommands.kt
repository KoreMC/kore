package org.koremc.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.koremc.protocol.CommandPermission

/*
 * The commands plugins register as the server starts, on the startup event's
 * `commandRegistry`, as Script API's custom commands are, but as a tree: a
 * command, and each of its subcommands, has parameters, subcommands of its
 * own, and a callback, as the game's `/camera` does. Kore makes the ways to
 * write each command from the tree, which players' clients complete.
 */

/** What a plugin command's parameter takes: Script API's `CustomCommandParamType`, by its names, and Kore's own besides. */
enum class ParamKind(val title: String) {
    BOOLEAN("Boolean"),
    INTEGER("Integer"),
    FLOAT("Float"),
    STRING("String"),
    ENTITY_SELECTOR("EntitySelector"),
    PLAYER_SELECTOR("PlayerSelector"),
    LOCATION("Location"),
    BLOCK_TYPE("BlockType"),
    ITEM_TYPE("ItemType"),
    ENUM("Enum"),
    ENTITY_TYPE("EntityType"),

    /** Kore's own: the rest of the line, as `/say` takes it. */
    MESSAGE("Message"),

    /** Kore's own: JSON, the rest of the line, like the rawtext `/tellraw` takes. */
    JSON("Json"),

    /** Kore's own: a block, by three whole coordinates, which can be relative, as `/setblock` takes it. */
    BLOCK_LOCATION("BlockLocation"),
    ;

    /** Whether it takes the rest of the line, so nothing can come after it. */
    val takesRest get() = this == MESSAGE || this == JSON

    companion object {
        fun titled(title: String) = entries.find { it.title == title }
    }
}

/** A parameter of a plugin command: its [name], what it takes, and for an enum, which, by its name. */
data class PluginParam(val name: String, val kind: ParamKind, val enumName: String? = null)

/**
 * A plugin command, or one of its subcommands, by the [word] that picks it,
 * none for the command itself: the parameters it takes, those it must have
 * and those it can leave out, its subcommands, and the plugin's callback,
 * by its number in the plugin, if it runs as it is. Its [permission] and
 * [cheats] are its parent's, unless it says.
 */
data class CommandNode(
    val word: String?,
    val mandatory: List<PluginParam>,
    val optional: List<PluginParam>,
    val subcommands: List<CommandNode>,
    val callback: Int?,
    val permission: CommandPermission? = null,
    val cheats: Boolean? = null,
) {
    /** The same, as players see it: whether it has a callback, but not which. */
    val shape: CommandNode get() = copy(callback = callback?.let { 0 }, subcommands = subcommands.map { it.shape })

    /** The subcommand the words of [path] pick, from here. */
    fun at(path: List<String>): CommandNode? = if (path.isEmpty()) this else subcommands.find { it.word == path.first() }?.at(path.drop(1))
}

/**
 * A command the plugin [plugin] registered, by its [name], with its
 * namespace, like `kore:warp`: what it does, as `/help` says, who may run
 * it, whether it's a cheat, its tree, and the enums its parameters take.
 */
data class PluginCommand(
    val plugin: String,
    val name: String,
    val description: String,
    val permission: CommandPermission,
    val cheats: Boolean,
    val root: CommandNode,
    val enums: Map<String, List<String>>,
) {
    /** Its name without its namespace, which it goes by too, if nothing else does. */
    val shortName get() = name.substringAfter(':')

    /** Whether it's the same command as [other], as players see it, whatever its callbacks. */
    fun sameAs(other: PluginCommand) =
        name == other.name && description == other.description && permission == other.permission && cheats == other.cheats && root.shape == other.root.shape && enums == other.enums
}

/** A command a reload changed, which only a restart brings in. */
data class CommandChange(val name: String, val kind: Kind) {
    enum class Kind(val title: String) { EDITED("edited"), ADDED("added"), REMOVED("removed") }
}

/** What a plugin command's callback came to: whether it worked, and what to tell whoever ran it. */
data class CommandAnswer(val success: Boolean, val message: String? = null)

/** A command that can't be registered, saying why: one of @kore-bds/core's `CommandErrorReason`s. */
class CommandError(val reason: String, message: String) : IllegalArgumentException(message)

/** A command's name, or a namespace: lowercase letters, digits and underscores. */
private val COMMAND_WORD = Regex("[a-z0-9_]+")

/** A parameter's name: a letter, then letters, digits and underscores. */
private val PARAM_NAME = Regex("[A-Za-z][A-Za-z0-9_]*")

/** One of an enum's values, which the client takes in lowercase. */
private val ENUM_VALUE = Regex("[a-z0-9_][a-z0-9_.:-]*")

/** The permission levels plugins name, as Script API's `CommandPermissionLevel`. */
private val PERMISSION_LEVELS = mapOf(
    "Any" to CommandPermission.ANY, "GameDirectors" to CommandPermission.GAME_DIRECTORS, "Admin" to CommandPermission.ADMIN,
    "Host" to CommandPermission.HOST, "Owner" to CommandPermission.OWNER,
)

/**
 * The commands plugins register as the server starts, and the enums their
 * parameters take, each by a name with a namespace. A reload's registry
 * knows the commands and enums of every other plugin, as [taken] and
 * [known], so its plugin can't take another's.
 */
class CommandRegistry(private val taken: Set<String> = emptySet(), private val known: Map<String, List<String>> = emptyMap()) {
    private val commands = LinkedHashMap<String, PluginCommand>()
    private val enums = LinkedHashMap<String, List<String>>()
    private var open = true

    /** The commands registered, in the order they were. */
    val registered: List<PluginCommand> get() = commands.values.toList()

    /** The enums registered, by their names. */
    val registeredEnums: Map<String, List<String>> get() = enums

    /** Registers the enum [name], with [values], for any plugin's commands to take. */
    fun registerEnum(name: String, values: JsonElement) {
        readOnlyCheck()
        namespaced(name, "An enum")
        if (name in enums || name in known) throw CommandError("AlreadyRegistered", "The enum \"$name\" is already registered")
        val words = (values as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
        if (words == null || words.isEmpty() || words.any { it == null || !ENUM_VALUE.matches(it) }) {
            throw CommandError("InvalidEnum", "The enum \"$name\" needs values, each lowercase letters, digits, and _, ., : or - after the first")
        }
        if (words.toSet().size != words.size) throw CommandError("InvalidEnum", "The enum \"$name\" has a value twice")
        enums[name] = words.filterNotNull()
    }

    /** Registers the command [definition] describes, for [plugin], with its callbacks by number. */
    fun registerCommand(plugin: String, definition: JsonObject) {
        readOnlyCheck()
        val name = definition.text("name") ?: throw CommandError("InvalidName", "A command needs a name, like \"kore:warp\"")
        namespaced(name, "A command")
        if (name in commands || name in taken) throw CommandError("AlreadyRegistered", "The command \"/$name\" is already registered")
        val description = definition.text("description") ?: throw CommandError("InvalidName", "/$name needs a description, which /help shows")
        val permission = permissionOf(definition, name) ?: CommandPermission.ANY
        val cheats = cheatsOf(definition, name) ?: true
        val used = LinkedHashMap<String, List<String>>()
        val root = node(definition, word = null, "/$name", used, emptySet(), isRoot = true)
        commands[name] = PluginCommand(plugin, name, description, permission, cheats, root, used)
    }

    /** Stops taking commands and enums, as the startup event is over. */
    internal fun close() {
        open = false
    }

    private fun readOnlyCheck() {
        if (!open) throw CommandError("RegistryReadOnly", "Commands can only be registered during the startup event")
    }

    private fun namespaced(name: String, what: String) {
        val namespace = name.substringBefore(':', "")
        val rest = name.substringAfter(':', "")
        if (namespace.isEmpty()) throw CommandError("NamespaceRequired", "$what's name needs a namespace, like \"kore:${name.ifEmpty { "name" }}\"")
        if (!COMMAND_WORD.matches(namespace) || !COMMAND_WORD.matches(rest)) {
            throw CommandError("InvalidName", "\"$name\" can't be a name: it's a namespace and a name, each lowercase letters, digits and _, like \"kore:warp\"")
        }
        if (namespace == "minecraft") throw CommandError("InvalidName", "\"$name\" can't be a name: the minecraft namespace is the game's")
    }

    private fun permissionOf(json: JsonObject, where: String): CommandPermission? {
        val level = json["permissionLevel"] ?: return null
        val title = (level as? JsonPrimitive)?.contentOrNull
        return PERMISSION_LEVELS[title] ?: throw CommandError("InvalidName", "$where: \"$title\" isn't a permission level: it's one of ${PERMISSION_LEVELS.keys.joinToString()}")
    }

    private fun cheatsOf(json: JsonObject, where: String): Boolean? {
        val value = json["cheatsRequired"] ?: return null
        return (value as? JsonPrimitive)?.booleanOrNull ?: throw CommandError("InvalidName", "$where: cheatsRequired is true or false")
    }

    /**
     * The command, or subcommand, [json] describes, picked by [word], at
     * [where] (for errors), noting the enums it takes in [used]. [above] is
     * the names its parents' parameters and subcommands have, which none of
     * its own can.
     */
    private fun node(json: JsonObject, word: String?, where: String, used: MutableMap<String, List<String>>, above: Set<String>, isRoot: Boolean): CommandNode {
        val names = above.toMutableSet()
        fun params(key: String): List<PluginParam> {
            val list = json[key] ?: return emptyList()
            if (list is JsonNull) return emptyList()
            val array = list as? JsonArray ?: throw CommandError("InvalidParameter", "$where: $key is a list of parameters")
            return array.map { element ->
                val param = element as? JsonObject ?: throw CommandError("InvalidParameter", "$where: each of $key is a parameter, { name, type }")
                val name = param.text("name")?.takeIf(PARAM_NAME::matches)
                    ?: throw CommandError("InvalidParameter", "$where: a parameter's name is a letter, then letters, digits and _")
                if (!names.add(name)) throw CommandError("InvalidParameter", "$where: there's a parameter or subcommand called \"$name\" already, on the way to it")
                val type = param.text("type")
                val kind = type?.let(ParamKind::titled)
                    ?: throw CommandError("InvalidParameter", "$where: \"$type\" isn't a parameter type: it's one of ${ParamKind.entries.joinToString { it.title }}")
                val enumName = if (kind == ParamKind.ENUM) {
                    val enum = param.text("enumName") ?: throw CommandError("EnumDependencyMissing", "$where: the Enum parameter \"$name\" needs an enumName")
                    used[enum] = enums[enum] ?: known[enum] ?: throw CommandError("EnumDependencyMissing", "$where: there's no enum called \"$enum\": register it first")
                    enum
                } else {
                    null
                }
                PluginParam(name, kind, enumName)
            }
        }
        val mandatory = params("mandatoryParameters")
        val optional = params("optionalParameters")
        val list = json["subcommands"]?.takeIf { it !is JsonNull }
        val array = list?.let { it as? JsonArray ?: throw CommandError("InvalidSubcommand", "$where: subcommands is a list") }.orEmpty()
        // The names on the way to each subcommand: its parents' and this one's parameters, and its own word.
        val here = names.toSet()
        val words = HashSet<String>()
        val subcommands = array.map { element ->
            val sub = element as? JsonObject ?: throw CommandError("InvalidSubcommand", "$where: each subcommand is an object, { name, ... }")
            val subWord = sub.text("name")?.takeIf(COMMAND_WORD::matches)
                ?: throw CommandError("InvalidSubcommand", "$where: a subcommand's name is one word, lowercase letters, digits and _")
            if (subWord in here || !words.add(subWord)) throw CommandError("InvalidSubcommand", "$where: there's a parameter or subcommand called \"$subWord\" already, on the way to it")
            node(sub, subWord, "$where $subWord", used, here + subWord, isRoot = false)
        }
        val callback = json["callback"]?.let { (it as? JsonPrimitive)?.intOrNull }
        if (callback == null && subcommands.isEmpty()) throw CommandError("MissingCallback", "$where needs a callback, subcommands, or both")
        val all = mandatory + optional
        all.dropLast(1).find { it.kind.takesRest }?.let { throw CommandError("InvalidParameter", "$where: \"${it.name}\" takes the rest of the line, so it must be the last parameter") }
        mandatory.lastOrNull()?.takeIf { it.kind.takesRest && subcommands.isNotEmpty() }?.let {
            throw CommandError("InvalidParameter", "$where: \"${it.name}\" takes the rest of the line, so no subcommand can come after it")
        }
        return CommandNode(
            word, mandatory, optional, subcommands, callback,
            permission = if (isRoot) null else permissionOf(json, where), cheats = if (isRoot) null else cheatsOf(json, where),
        )
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** How [old] and [new], a plugin's commands at startup and after a reload, differ: those edited, added and taken out. */
fun changes(old: List<PluginCommand>, new: List<PluginCommand>): List<CommandChange> {
    val before = old.associateBy { it.name }
    val after = new.associateBy { it.name }
    return new.mapNotNull { command ->
        val was = before[command.name]
        when {
            was == null -> CommandChange(command.name, CommandChange.Kind.ADDED)
            !was.sameAs(command) -> CommandChange(command.name, CommandChange.Kind.EDITED)
            else -> null
        }
    } + old.filter { it.name !in after }.map { CommandChange(it.name, CommandChange.Kind.REMOVED) }
}
