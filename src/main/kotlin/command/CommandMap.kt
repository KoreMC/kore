package org.koremc.command

import org.koremc.protocol.AvailableCommands
import org.koremc.protocol.ChainedSubcommands
import org.koremc.protocol.CommandData
import org.koremc.protocol.CommandEnum
import org.koremc.protocol.CommandMessage
import org.koremc.protocol.CommandParameter
import org.koremc.protocol.CommandPermission
import org.koremc.protocol.SoftEnum

/** How much of the line a syntax error quotes either side of the piece that didn't fit. */
private const val SYNTAX_ERROR_CONTEXT = 10

/**
 * The commands there are, by name and by the other names they go by. It
 * runs command lines against them, and lists for each player the commands
 * they may run, besides those the client has its own of. Whoever runs a
 * command needs its permission, and a cheat needs cheats on, except for
 * the server's owner, at the console.
 */
class CommandMap(val commands: List<Command>, allowCheats: Boolean) {
    private val byName: Map<String, Command> = commands.flatMap { command -> (listOf(command.name) + command.aliases).map { it to command } }.toMap()

    /** Each permission's list of commands, made once for as long as [allowCheats] stays as it is. */
    private val available = HashMap<CommandPermission, AvailableCommands>()

    /** Whether players may run cheats, as `changesetting allow-cheats` switches it while the server runs. */
    var allowCheats = allowCheats
        set(value) {
            field = value
            available.clear()
        }

    /** The commands someone with [permission] may run, by name. */
    fun runnableBy(permission: CommandPermission): List<Command> = commands.filter { mayRun(it, permission) }.sortedBy { it.name }

    /** How `/help` shows the ways to write [command] that someone with [permission] may. */
    fun usagesFor(command: Command, permission: CommandPermission): List<String> = command.usages { mayRun(command, it, permission) }

    /** The command called [name], or going by it, if someone with [permission] may run it. */
    fun find(name: String, permission: CommandPermission): Command? = byName[name.lowercase()]?.takeIf { it.permission <= permission }

    private fun mayRun(command: Command, permission: CommandPermission) = command.overloads.any { mayRun(command, it, permission) }

    /** Whether someone with [permission] may write [command] as [overload]: they need its permission, and a cheat needs cheats on. */
    private fun mayRun(command: Command, overload: Overload, permission: CommandPermission) =
        (overload.permission ?: command.permission) <= permission && (!(overload.cheat ?: command.cheat) || allowCheats || permission >= CommandPermission.OWNER)

    /**
     * Runs [line], like `/gamemode creative` (the slash is optional), for
     * [source]. A command they may not run is as unknown to them as one
     * that doesn't exist. A line that fits none of the ways to write the
     * command is a syntax error, at the piece furthest along that didn't fit.
     */
    fun run(source: CommandSource, line: String): CommandResult {
        val text = line.trim().removePrefix("/")
        val reader = CommandReader(text)
        val name = reader.word()
        val command = byName[name.lowercase()]?.takeIf { it.permission <= source.permission }
            ?: return failed("commands.generic.unknown", name)
        if (!mayRun(command, source.permission)) return failed("commands.generic.disabled")
        val (overload, values) = try {
            match(command, text, reader.cursor, source.permission)?.also { (overload, values) -> checkRest(command, overload, values, source.permission) }
        } catch (e: SyntaxError) {
            return syntaxError(text, e)
        } ?: return failed("commands.generic.unknown", name)
        return invoke(command, overload, values, source)
    }

    /**
     * Goes on with [rest] of a line [command] started, as one of its
     * chained subcommands, like `/execute`'s `at @s`, run by [source]. The
     * whole line was read when it was first run, so it fits.
     */
    fun runChained(command: String, rest: Rest, source: CommandSource): CommandResult {
        val chained = byName.getValue(command)
        val (overload, values) = try {
            match(chained, rest.line, rest.start, source.permission)
        } catch (e: SyntaxError) {
            return syntaxError(rest.line, e)
        } ?: return failed("commands.generic.unknown", command)
        return invoke(chained, overload, values, source)
    }

    private fun invoke(command: Command, overload: Overload, values: Map<String, Any>, source: CommandSource): CommandResult {
        if (!mayRun(command, overload, source.permission)) return failed("commands.generic.disabled")
        val call = CommandCall(source, values)
        try {
            overload.run(call)
        } catch (e: CommandFailure) {
            call.messages += CommandMessage(e.key, success = false, e.params)
        }
        return CommandResult(call.messages, call.successes)
    }

    /**
     * The first way to write [command] that the line from [from] fits, with
     * its parameters' values, or null if someone with [permission] may write
     * it no way. A line that fits none throws the syntax error that got
     * furthest into it.
     */
    private fun match(command: Command, text: String, from: Int, permission: CommandPermission): Pair<Overload, Map<String, Any>>? {
        var furthest: SyntaxError? = null
        for (overload in command.overloads) {
            // A way to write it they may not is as unknown to them, as a subcommand only operators may run is to the rest.
            if ((overload.permission ?: command.permission) > permission) continue
            try {
                return overload to parse(overload, CommandReader(text, from))
            } catch (e: SyntaxError) {
                if (furthest == null || e.start > furthest.start) furthest = e
            }
        }
        throw furthest ?: return null
    }

    /**
     * Reads on through what [values] leave to read, as chained subcommands
     * and command lines, as `/execute` leaves them, so that a mistake
     * anywhere in the line is a syntax error before any of it runs, as the
     * game has it. A command line naming a command there isn't is one too.
     */
    private fun checkRest(command: Command, overload: Overload, values: Map<String, Any>, permission: CommandPermission) {
        for (param in overload.params) {
            val rest = values[param.key] as? Rest ?: continue
            val next = when (param.type) {
                is ChainedType -> command
                CommandLineType -> {
                    val reader = CommandReader(rest.line, rest.start)
                    val start = reader.skipSpaces().cursor
                    val named = reader.word().removePrefix("/")
                    val found = byName[named.lowercase()]?.takeIf { it.permission <= permission } ?: reader.failAt(start)
                    match(found, rest.line, reader.cursor, permission)?.let { (inner, innerValues) -> checkRest(found, inner, innerValues, permission) }
                    continue
                }
                else -> continue
            }
            val (inner, innerValues) = match(next, rest.line, rest.start, permission) ?: continue
            checkRest(next, inner, innerValues, permission)
        }
    }

    private fun syntaxError(text: String, error: SyntaxError): CommandResult {
        val before = text.substring(maxOf(0, error.start - SYNTAX_ERROR_CONTEXT), error.start)
        val after = text.substring(error.end, minOf(text.length, error.end + SYNTAX_ERROR_CONTEXT))
        return failed("commands.generic.syntax", before, text.substring(error.start, error.end), after)
    }

    /** The values of [overload]'s parameters, read from [reader], which must leave nothing over. Optional ones can stop early. */
    private fun parse(overload: Overload, reader: CommandReader): Map<String, Any> {
        val values = HashMap<String, Any>()
        for (param in overload.params) {
            if (param.optional && reader.atEnd) break
            values[param.key] = param.type.read(reader)
        }
        if (!reader.atEnd) reader.failAt(reader.cursor)
        return values
    }

    private fun failed(key: String, vararg params: String) = CommandResult(listOf(CommandMessage(key, success = false, params.toList())), successes = 0)

    /**
     * The commands someone with [permission] may run, as the client wants
     * them, besides those it has its own of. Each enum goes in once, under
     * its name, and each word once.
     */
    fun availableTo(permission: CommandPermission): AvailableCommands =
        available.getOrPut(permission) { describe(runnableBy(permission).filter { it.sentToClients }, permission) }

    private fun describe(commands: List<Command>, permission: CommandPermission): AvailableCommands {
        val words = LinkedHashMap<String, Int>()
        val enums = LinkedHashMap<String, CommandEnum>()
        val softEnums = LinkedHashMap<String, SoftEnum>()
        fun enumIndex(name: String, values: List<String>): Int {
            enums.getOrPut(name) { CommandEnum(name, values.map { words.getOrPut(it) { words.size } }) }
            return enums.keys.indexOf(name)
        }
        fun softEnumIndex(name: String, values: List<String>): Int {
            softEnums.getOrPut(name) { SoftEnum(name, values) }
            return softEnums.keys.indexOf(name)
        }
        val chainedWords = LinkedHashMap<String, Int>()
        val chained = LinkedHashMap<String, ChainedSubcommands>()
        fun chainedIndex(type: ChainedType): Int {
            chained.getOrPut(type.name) {
                ChainedSubcommands(type.name, type.words.map { (word, enum) -> chainedWords.getOrPut(word) { chainedWords.size } to enumIndex(enum.name, enum.values) })
            }
            return chained.keys.indexOf(type.name)
        }
        val described = commands.map { command ->
            // A command's other names go in an enum with its own, or the client stops showing the one it was given.
            val aliases = if (command.aliases.isEmpty()) -1 else enumIndex("${command.name.replaceFirstChar(Char::uppercaseChar)}Aliases", listOf(command.name) + command.aliases)
            // The client can't take a number with a suffix, so the ways to write a command with one are left to Kore, as are those the client isn't to hear of.
            val overloads = command.overloads.filter { overload ->
                overload.sentToClients && overload.params.none { it.type is SuffixedIntType } && mayRun(command, overload, permission)
            }.map { overload ->
                overload.params.map { param ->
                    when (val type = param.type) {
                        is EnumType -> CommandParameter(param.name, CommandParameter.VALID or CommandParameter.ENUM or enumIndex(type.name, type.values), param.optional)
                        is SoftEnumType -> CommandParameter(param.name, CommandParameter.VALID or CommandParameter.SOFT_ENUM or softEnumIndex(type.name, type.values), param.optional)
                        // As BDS marks them: a chained subcommand with option 4, a command line with 2.
                        is ChainedType -> CommandParameter(param.name, CommandParameter.VALID or CommandParameter.CHAINED or chainedIndex(type), param.optional, options = 4)
                        CommandLineType -> CommandParameter(param.name, CommandParameter.VALID or CommandLineType.symbol, param.optional, options = 2)
                        is BasicType -> CommandParameter(param.name, CommandParameter.VALID or type.symbol, param.optional)
                        is SuffixedIntType -> error("${command.name} goes to the client with a suffixed parameter")
                    }
                }
            }
            val sets = command.overloads.flatMap { it.params }.mapNotNull { it.type as? ChainedType }.distinctBy { it.name }.map(::chainedIndex)
            CommandData(command.name, command.description, command.permission, aliases, overloads, sets)
        }
        return AvailableCommands(words.keys.toList(), enums.values.toList(), described, softEnums.values.toList(), chainedWords.keys.toList(), chained.values.toList())
    }
}
