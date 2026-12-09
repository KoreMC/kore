package org.koremc.entity

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.truncate
import kotlin.random.Random

/**
 * What a Molang expression asks of the mob it's worked out for: its
 * `query.*` values, a source of chance, and the `variable.*` and
 * `context.*` values it holds.
 */
interface MolangContext {
    /** A `query.*` value. One Kore doesn't know is 0, as the game's are. */
    fun query(name: String): Float = 0f

    val random: Random

    /** A query given arguments, like `query.block_state('lit')`: by default, the query alone. */
    fun query(name: String, args: List<MolangValue>): MolangValue = MolangValue.Number(query(name))

    /** A `variable.*` value, if it was ever set. */
    fun variable(name: String): MolangValue? = null

    fun setVariable(name: String, value: MolangValue) {}

    /** A `context.*` value the caller gives, like `context.other`. */
    fun context(name: String): MolangValue? = null
}

/** What Molang works out: a number, or text in single quotes. */
sealed interface MolangValue {
    val number: Float

    data class Number(override val number: Float) : MolangValue

    data class Text(val text: String) : MolangValue {
        override val number get() = 0f
    }

    companion object {
        val ZERO = Number(0f)
    }
}

/**
 * The Molang the game's entity and block files use where the server reads
 * a value, as Basalt reads it: experience, chances, property defaults and
 * conditions. Numbers, `'text'`, `query.*` with or without arguments,
 * `math.*`, arithmetic, comparisons, `&&`, `||`, `!`, `? :` and `??`, and
 * statements split by `;` that set `variable.*` and `temp.*` and end in
 * `return`. An expression is read once and worked out for each mob.
 */
class Molang private constructor(private val node: Node) {
    fun eval(context: MolangContext): MolangValue {
        val run = Run(context)
        val value = run.eval(node)
        return run.returned ?: value
    }

    fun number(context: MolangContext): Float = eval(context).number

    override fun equals(other: Any?) = other is Molang && other.node == node
    override fun hashCode() = node.hashCode()

    companion object {
        /** Reads [source], or null if it isn't Molang Kore reads. */
        fun parse(source: String): Molang? {
            val parser = Parser(source)
            val node = parser.program() ?: return null
            parser.skip()
            return if (parser.at == source.length) Molang(node) else null
        }

        fun constant(value: Float) = Molang(Node.Num(value))
    }
}

private enum class Scope { VARIABLE, TEMP, CONTEXT }

private enum class Op { ADD, SUB, MUL, DIV, LESS, LESS_EQUAL, GREATER, GREATER_EQUAL, EQUAL, NOT_EQUAL, AND, OR, COALESCE }

private sealed interface Node {
    data class Num(val value: Float) : Node
    data class Text(val text: String) : Node
    data class Query(val name: String, val args: List<Node>) : Node
    data class Call(val name: String, val args: List<Node>) : Node
    data class Variable(val scope: Scope, val name: String) : Node
    data class Assign(val scope: Scope, val name: String, val value: Node) : Node
    data class Return(val value: Node) : Node

    /** Statements split by `;`: worth the first `return`'s value, or 0. */
    data class Statements(val statements: List<Node>) : Node
    data class Not(val inner: Node) : Node
    data class Negate(val inner: Node) : Node
    data class Binary(val op: Op, val left: Node, val right: Node) : Node
    data class Choose(val test: Node, val yes: Node, val no: Node) : Node
}

private fun truth(value: Float) = if (value != 0f) 1f else 0f
private fun truth(held: Boolean) = if (held) 1f else 0f

/** Working an expression out once: its `temp.*` values, the `variable.*` values it set, for a context that keeps none, and what a `return` gave. */
private class Run(val context: MolangContext) {
    val temps = HashMap<String, MolangValue>()
    val set = HashMap<String, MolangValue>()
    var returned: MolangValue? = null

    fun number(node: Node) = eval(node).number

    fun read(scope: Scope, name: String): MolangValue? = when (scope) {
        Scope.VARIABLE -> context.variable(name) ?: set[name]
        Scope.CONTEXT -> context.context(name)
        Scope.TEMP -> temps[name]
    }

    fun eval(node: Node): MolangValue = when (node) {
        is Node.Num -> MolangValue.Number(node.value)
        is Node.Text -> MolangValue.Text(node.text)
        is Node.Query -> context.query(node.name, node.args.map { eval(it) })
        is Node.Call -> {
            val values = FloatArray(3)
            for (i in 0 until min(3, node.args.size)) values[i] = number(node.args[i])
            MolangValue.Number(call(node.name, values[0], values[1], values[2], context.random))
        }
        is Node.Variable -> read(node.scope, node.name) ?: MolangValue.ZERO
        is Node.Assign -> {
            val value = eval(node.value)
            when (node.scope) {
                Scope.VARIABLE -> {
                    set[node.name] = value
                    context.setVariable(node.name, value)
                }
                Scope.TEMP -> temps[node.name] = value
                Scope.CONTEXT -> {}
            }
            MolangValue.ZERO
        }
        is Node.Return -> eval(node.value).also { returned = it }
        is Node.Statements -> {
            var value: MolangValue = MolangValue.ZERO
            for (statement in node.statements) {
                eval(statement)
                returned?.let { value = it }
                if (returned != null) break
            }
            value
        }
        is Node.Not -> MolangValue.Number(1f - truth(number(node.inner)))
        is Node.Negate -> MolangValue.Number(-number(node.inner))
        is Node.Choose -> if (number(node.test) != 0f) eval(node.yes) else eval(node.no)
        is Node.Binary -> binary(node)
    }

    fun binary(node: Node.Binary): MolangValue {
        when (node.op) {
            Op.AND -> {
                val a = number(node.left)
                return MolangValue.Number(truth(a * truth(number(node.right))))
            }
            Op.OR -> return MolangValue.Number(if (number(node.left) != 0f) 1f else truth(number(node.right)))
            // `a ?? b`: b when a is a variable never set.
            Op.COALESCE -> {
                val left = node.left
                val held = if (left is Node.Variable) read(left.scope, left.name) else eval(left)
                return held ?: eval(node.right)
            }
            else -> {}
        }
        val a = eval(node.left)
        val b = eval(node.right)
        if (a is MolangValue.Text && b is MolangValue.Text) {
            return MolangValue.Number(
                when (node.op) {
                    Op.EQUAL -> truth(a.text == b.text)
                    Op.NOT_EQUAL -> truth(a.text != b.text)
                    else -> 0f
                },
            )
        }
        val x = a.number
        val y = b.number
        return MolangValue.Number(
            when (node.op) {
                Op.ADD -> x + y
                Op.SUB -> x - y
                Op.MUL -> x * y
                Op.DIV -> if (y == 0f) 0f else x / y
                Op.LESS -> truth(x < y)
                Op.LESS_EQUAL -> truth(x <= y)
                Op.GREATER -> truth(x > y)
                Op.GREATER_EQUAL -> truth(x >= y)
                Op.EQUAL -> truth(x == y)
                Op.NOT_EQUAL -> truth(x != y)
                Op.AND, Op.OR, Op.COALESCE -> error("worked out above")
            },
        )
    }
}

/** A whole number below [bound], or 0 when there's none. */
private fun Random.below(bound: Int) = if (bound <= 0) 0 else nextInt(bound)

private fun call(name: String, a: Float, b: Float, c: Float, random: Random): Float = when (name) {
    "math.random" -> a + random.nextFloat() * (b - a)
    "math.random_integer" -> {
        val low = a.roundToInt()
        val high = b.roundToInt()
        (low + random.below(high - low + 1)).toFloat()
    }
    "math.die_roll" -> (0 until max(a, 0f).toInt()).sumOf { (b + random.nextFloat() * (c - b)).toDouble() }.toFloat()
    "math.abs" -> abs(a)
    "math.floor" -> floor(a)
    "math.ceil" -> ceil(a)
    "math.round" -> roundHalfAway(a)
    "math.trunc" -> truncate(a)
    "math.min" -> min(a, b)
    "math.max" -> max(a, b)
    "math.clamp" -> a.coerceIn(min(b, c), max(c, b))
    "math.sqrt" -> sqrt(max(a, 0f))
    "math.mod" -> if (b != 0f) a % b else 0f
    "math.lerp" -> a + (b - a) * c
    else -> 0f
}

/** Rounds halves away from zero, as Rust's `round` and the game's Molang do. */
private fun roundHalfAway(value: Float): Float = if (value < 0) -floor(-value + 0.5f) else floor(value + 0.5f)

private class Parser(val text: String) {
    var at = 0

    fun skip() {
        while (at < text.length && text[at].isAsciiWhitespace()) at++
    }

    fun eat(token: String): Boolean {
        skip()
        val found = text.startsWith(token, at)
        if (found) at += token.length
        return found
    }

    /** A whole expression: one, or statements split by `;`. */
    fun program(): Node? {
        val first = statement() ?: return null
        if (!eat(";")) return first
        val statements = mutableListOf(first)
        while (true) {
            skip()
            if (at == text.length) return Node.Statements(statements)
            statements += statement() ?: return null
            if (!eat(";")) return Node.Statements(statements)
        }
    }

    fun statement(): Node? {
        skip()
        val start = at
        if (text.length - start > 6 && text.regionMatches(start, "return", 0, 6, ignoreCase = true) && !isWord(text.getOrNull(start + 6))) {
            at += 6
            return Node.Return(choose() ?: return null)
        }
        val target = primary()
        if (target is Node.Variable && target.scope != Scope.CONTEXT) {
            skip()
            if (text.getOrNull(at) == '=' && text.getOrNull(at + 1) != '=') {
                at++
                return Node.Assign(target.scope, target.name, choose() ?: return null)
            }
        }
        at = start
        return choose()
    }

    fun choose(): Node? {
        val test = binary(0) ?: return null
        if (!eat("?")) return test
        val yes = choose() ?: return null
        val no = if (eat(":")) choose() ?: return null else Node.Num(0f)
        return Node.Choose(test, yes, no)
    }

    /** Binary operators by precedence, loosest first. */
    fun binary(level: Int): Node? {
        if (level >= LEVELS.size) return unary()
        var left = binary(level + 1) ?: return null
        more@ while (true) {
            for ((token, op) in LEVELS[level]) {
                if (eat(token)) {
                    val right = binary(level + 1) ?: return null
                    left = Node.Binary(op, left, right)
                    continue@more
                }
            }
            return left
        }
    }

    fun unary(): Node? {
        if (eat("!")) return Node.Not(unary() ?: return null)
        if (eat("-")) return Node.Negate(unary() ?: return null)
        return primary()
    }

    fun primary(): Node? {
        skip()
        val start = at
        val first = text.getOrNull(start) ?: return null
        if (eat("(")) {
            val inner = choose() ?: return null
            return if (eat(")")) inner else null
        }
        if (first == '\'') {
            val end = text.indexOf('\'', start + 1).takeIf { it >= 0 } ?: return null
            at = end + 1
            return Node.Text(text.substring(start + 1, end))
        }
        if (first.isAsciiDigit() || first == '.') {
            while (at < text.length && (text[at].isAsciiDigit() || text[at] == '.')) at++
            val digits = text.substring(start, at)
            if (at < text.length && (text[at] == 'f' || text[at] == 'F')) at++
            return digits.toFloatOrNull()?.let { Node.Num(it) }
        }
        while (at < text.length && (isWord(text[at]) || text[at] == '.')) at++
        if (at == start) return null
        val word = text.substring(start, at).lowercase()
        val dot = word.indexOf('.')
        val space = if (dot < 0) "" else word.substring(0, dot)
        val member = if (dot < 0) word else word.substring(dot + 1)
        val full = when (space) {
            "q", "query" -> "query.$member"
            "math" -> "math.$member"
            "v", "variable" -> return Node.Variable(Scope.VARIABLE, member)
            "t", "temp" -> return Node.Variable(Scope.TEMP, member)
            "c", "context" -> return Node.Variable(Scope.CONTEXT, member)
            else -> return when (word) {
                "true" -> Node.Num(1f)
                "false" -> Node.Num(0f)
                else -> null
            }
        }
        if (eat("(")) {
            val args = mutableListOf<Node>()
            if (!eat(")")) {
                while (true) {
                    args += choose() ?: return null
                    if (eat(")")) break
                    if (!eat(",")) return null
                }
            }
            return if (full.startsWith("query.")) Node.Query(full, args) else Node.Call(full, args)
        }
        return if (full.startsWith("query.")) Node.Query(full, emptyList()) else Node.Num(0f)
    }

    private fun isWord(c: Char?) = c != null && (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_')

    private fun Char.isAsciiDigit() = this in '0'..'9'

    private fun Char.isAsciiWhitespace() = this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '\u000C'

    companion object {
        val LEVELS: List<List<Pair<String, Op>>> = listOf(
            listOf("??" to Op.COALESCE),
            listOf("||" to Op.OR),
            listOf("&&" to Op.AND),
            listOf("<=" to Op.LESS_EQUAL, ">=" to Op.GREATER_EQUAL, "==" to Op.EQUAL, "!=" to Op.NOT_EQUAL, "<" to Op.LESS, ">" to Op.GREATER),
            listOf("+" to Op.ADD, "-" to Op.SUB),
            listOf("*" to Op.MUL, "/" to Op.DIV),
        )
    }
}
