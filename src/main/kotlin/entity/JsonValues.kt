package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Reading the game's entity files as they're written, where a number, a
 * bool and a string are each only themselves: "1" is no number, and 1 no
 * string.
 */

/** The text, if it's a string. */
internal val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The number, if it's one. */
internal val JsonElement?.number: Double? get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

/** The bool, if it's one. */
internal val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull }?.booleanOrNull

/** The whole number, if it's one and not below 0. */
internal val JsonElement?.whole: Long? get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.takeIf { it >= 0 }

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.list: JsonArray? get() = this as? JsonArray
