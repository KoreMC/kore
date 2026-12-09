package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Who a filter test or a trigger looks at, by the game's own numbers for them, in order. */
enum class Subject(val title: String) {
    SELF("self"), OTHER("other"), PLAYER("player"), TARGET("target"), PARENT("parent"),
    BABY("baby"), BLOCK("block"), DAMAGER("damager"), HOLDER("holder"), ITEM("item"),
    ;

    companion object {
        /** A subject by name, or by number, as files the game wrote back out hold it. */
        fun parse(value: JsonElement?): Subject? {
            value.text?.let { name -> return entries.find { it.title == name } }
            return value.whole?.let { entries.getOrNull(it.toInt()) }
        }
    }
}

/** A test's comparison, by the game's own numbers for them, in order. */
enum class Operator {
    EQUALS, NOT_EQUALS, GREATER, LESS, GREATER_OR_EQUAL, LESS_OR_EQUAL;

    fun compare(a: Float, b: Float): Boolean = when (this) {
        EQUALS -> a == b
        NOT_EQUALS -> a != b
        GREATER -> a > b
        LESS -> a < b
        GREATER_OR_EQUAL -> a >= b
        LESS_OR_EQUAL -> a <= b
    }

    /** For bools and names: equal or not, the ordered operators putting false before true. */
    fun compare(a: Boolean, b: Boolean) = compare(if (a) 1f else 0f, if (b) 1f else 0f)

    companion object {
        fun parse(value: JsonElement?): Operator? {
            value.text?.let { name ->
                return when (name) {
                    "=", "==", "equals" -> EQUALS
                    "not", "!=", "<>" -> NOT_EQUALS
                    ">" -> GREATER
                    "<" -> LESS
                    ">=" -> GREATER_OR_EQUAL
                    "<=" -> LESS_OR_EQUAL
                    else -> null
                }
            }
            return value.whole?.let { entries.getOrNull(it.toInt()) }
        }
    }
}

/** One filter test as written: its name, who it looks at, how it compares, and its `domain` and `value` as they are. */
data class FilterTest(
    val name: String,
    val subject: Subject = Subject.SELF,
    val operator: Operator = Operator.EQUALS,
    val domain: JsonElement? = null,
    val value: JsonElement? = null,
) {
    /** The value as a bool: true when there's none, as the game's bool tests have it. */
    val boolValue: Boolean
        get() = value.bool ?: value.number?.let { it != 0.0 } ?: value.text?.let { it != "false" } ?: true

    fun numberValue(fallback: Float): Float =
        value.number?.toFloat() ?: value.text?.let { it.toFloatOrNull() ?: fallback } ?: value.bool?.let { if (it) 1f else 0f } ?: fallback

    val textValue: String get() = value.text ?: ""

    val domainText: String get() = domain.text ?: ""
}

/**
 * What runs filter tests, knowing who each subject is: null when the
 * subject or the test isn't there, which fails the test whatever its group.
 */
fun interface Tester {
    fun test(test: FilterTest): Boolean?
}

enum class FilterCollection { ALL, ANY, NONE }

/**
 * A filter group, as the game reads `filters`: `all_of`, `any_of` and
 * `none_of` groups of tests and of other groups. Kore runs the tests
 * themselves through a [Tester], and one nobody answers fails.
 */
data class Filter(
    val collection: FilterCollection = FilterCollection.ALL,
    val groups: MutableList<Filter> = mutableListOf(),
    val tests: MutableList<FilterTest> = mutableListOf(),
) {
    /** Whether it passes: the groups first, then the tests, stopping once it's known. */
    fun eval(tester: Tester): Boolean = when (collection) {
        FilterCollection.ALL -> groups.all { it.eval(tester) } && tests.all { tester.test(it) == true }
        FilterCollection.ANY -> groups.any { it.eval(tester) } || tests.any { tester.test(it) == true }
        FilterCollection.NONE -> groups.none { it.eval(tester) } && tests.none { tester.test(it) == true }
    }

    /** Reads on until it meets something it can't read, as the game does, keeping what came before but the group it failed in. Returns whether it read it all. */
    private fun read(value: JsonElement): Boolean = when (value) {
        is JsonArray -> value.all { read(it) }
        is JsonObject -> when {
            "test" in value -> readTest(value)
            value.size > 1 && collection == FilterCollection.ANY -> {
                val group = Filter()
                group.read(value).also { if (it) groups += group }
            }
            else -> value.keys.sorted().all { member(it, value.getValue(it)) }
        }
        is JsonNull -> false
        else -> true
    }

    private fun member(key: String, value: JsonElement): Boolean {
        if (value is JsonNull) return false
        val collection = when (key) {
            "all_of", "all", "AND" -> FilterCollection.ALL
            "any_of", "any", "OR" -> FilterCollection.ANY
            "none_of", "NOT" -> FilterCollection.NONE
            else -> return false
        }
        if (collection == this.collection) return read(value)
        val group = Filter(collection)
        return group.read(value).also { if (it) groups += group }
    }

    private fun readTest(value: JsonObject): Boolean {
        val name = value["test"].text ?: return false
        val subject = if ("subject" in value) Subject.parse(value["subject"]) ?: return false else Subject.SELF
        val operator = if ("operator" in value) Operator.parse(value["operator"]) ?: return false else Operator.EQUALS
        tests += FilterTest(name, subject, operator, value["domain"], value["value"])
        return true
    }

    companion object {
        /** Reads `filters` into a new all-of group. */
        fun parse(value: JsonElement): Filter = Filter().also { it.read(value) }

        /** Reads `filters` that may not be there. */
        fun of(value: JsonElement?): Filter? = value?.let { parse(it) }
    }
}
