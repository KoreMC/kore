package org.koremc.entity

import kotlinx.serialization.json.JsonElement

/**
 * How an entity's body moves, as its components set it: its speeds on
 * land, under water, in lava and in the air, the step it walks up, and how
 * friction, drag and gravity take it.
 */
data class Body(
    /** The `minecraft:movement` attribute. */
    val movement: Float = 0.25f,
    /** `minecraft:underwater_movement`, `minecraft:lava_movement` and `minecraft:flying_speed`: 0.02 each without the component. */
    val underwater: Float = 0.02f,
    val lava: Float = 0.02f,
    val flying: Float = 0.02f,
    /** The step it walks up without jumping, `minecraft:variable_max_auto_step`'s base, controlled and jump-prevented values. */
    val step: Float = DEFAULT_STEP,
    val stepControlled: Float = DEFAULT_STEP,
    val stepJumpPrevented: Float = DEFAULT_STEP,
    /** `minecraft:can_climb`: up ladders and vines. */
    val canClimb: Boolean = false,
    /** The navigation's `can_sink`: gravity pulls it down through liquids. */
    val sinks: Boolean = true,
    val legacyFriction: Boolean = false,
    /** `minecraft:uses_uniform_air_drag`: the air slows a fall by 0.91 rather than 0.98. */
    val uniformAirDrag: Boolean = false,
    /** The `friction_modifier`, `air_drag_modifier` and `bounciness` attributes. */
    val friction: Float = 1f,
    val airDrag: Float = 1f,
    val restitution: Float = 0f,
    /** `minecraft:water_movement`'s drag factor, in place of the usual 0.8. */
    val waterDrag: Float? = null,
) {
    companion object {
        const val DEFAULT_STEP = 0.5625f

        /** Reads the body from an entity's components, by name. */
        fun of(get: (String) -> JsonElement?, sinks: Boolean): Body {
            fun speed(name: String, fallback: Float) = get(name)?.valueOf(fallback)?.first ?: fallback
            val step = get("minecraft:variable_max_auto_step")?.obj
            fun step(key: String) = if (step == null) DEFAULT_STEP else step[key].float(DEFAULT_STEP)
            fun value(name: String, fallback: Float) = get(name)?.obj?.get("value").float(fallback)
            return Body(
                movement = speed("minecraft:movement", 0f),
                underwater = speed("minecraft:underwater_movement", 0.02f),
                lava = speed("minecraft:lava_movement", 0.02f),
                flying = speed("minecraft:flying_speed", 0.02f),
                step = step("base_value"),
                stepControlled = step("controlled_value"),
                stepJumpPrevented = step("jump_prevented_value"),
                canClimb = get("minecraft:can_climb") != null,
                sinks = sinks,
                legacyFriction = get("minecraft:uses_legacy_friction") != null,
                uniformAirDrag = get("minecraft:uses_uniform_air_drag") != null,
                friction = value("minecraft:friction_modifier", 1f),
                airDrag = value("minecraft:air_drag_modifier", 1f),
                restitution = value("minecraft:bounciness", 0f),
                waterDrag = get("minecraft:water_movement")?.obj?.get("drag_factor")?.float(WATER_DRAG),
            )
        }
    }
}

/** Which `minecraft:navigation.*` an entity has. */
enum class NavKind { WALK, CLIMB, GENERIC, FLOAT, SWIM, FLY, HOVER }

/** The navigation switches the pathfinder reads, in the game's bit order. */
object PathFlags {
    const val CAN_PASS_DOORS = 0x001
    const val CAN_OPEN_DOORS = 0x002
    const val CAN_OPEN_IRON_DOORS = 0x004
    const val AVOID_WATER = 0x008
    const val AVOID_DAMAGE = 0x010
    const val PATH_OVER_WATER = 0x020
    const val PATH_OVER_LAVA = 0x040
    const val WALK_IN_LAVA = 0x080
    const val AMPHIBIOUS = 0x100
    const val AVOID_PORTALS = 0x200
    /** Air over water is a node of its own for swimmers. */
    const val CAN_BREACH = 0x400
    const val CAN_JUMP = 0x800
}

/** What an entity's `minecraft:navigation.*` says of how it finds its way. */
data class Pathing(
    val kind: NavKind = NavKind.WALK,
    val flags: Int = PathFlags.CAN_PASS_DOORS or PathFlags.CAN_JUMP,
    val avoidSun: Boolean = false,
    val sinks: Boolean = true,
    val canSwim: Boolean = false,
    val canWalk: Boolean = true,
    val fromAir: Boolean = false,
    /** It has a navigation component at all. */
    val present: Boolean = false,
) {
    val climbs get() = kind == NavKind.CLIMB

    fun has(flag: Int) = flags and flag != 0

    companion object {
        /** Reads `minecraft:navigation.<kind>` from its component, as Basalt does. */
        fun of(kind: String, value: JsonElement?): Pathing {
            val settings = value?.obj
            fun on(key: String, default: Boolean) = settings?.get(key).boolean(default)
            val nav = when (kind) {
                "walk" -> NavKind.WALK
                "climb" -> NavKind.CLIMB
                "generic" -> NavKind.GENERIC
                "float" -> NavKind.FLOAT
                "swim" -> NavKind.SWIM
                "fly" -> NavKind.FLY
                else -> NavKind.HOVER
            }
            val float = on("can_float", false)
            var bits = listOf(
                on("can_pass_doors", true) to PathFlags.CAN_PASS_DOORS,
                on("can_open_doors", false) to PathFlags.CAN_OPEN_DOORS,
                on("can_open_iron_doors", false) to PathFlags.CAN_OPEN_IRON_DOORS,
                on("avoid_water", false) to PathFlags.AVOID_WATER,
                on("avoid_damage_blocks", false) to PathFlags.AVOID_DAMAGE,
                (on("can_path_over_water", float) || float) to PathFlags.PATH_OVER_WATER,
                on("can_path_over_lava", false) to PathFlags.PATH_OVER_LAVA,
                on("can_walk_in_lava", false) to PathFlags.WALK_IN_LAVA,
                on("is_amphibious", false) to PathFlags.AMPHIBIOUS,
                on("avoid_portals", false) to PathFlags.AVOID_PORTALS,
                on("can_jump", true) to PathFlags.CAN_JUMP,
                on("can_breach", false) to PathFlags.CAN_BREACH,
            ).filter { it.first }.fold(0) { all, (_, bit) -> all or bit }
            // The swimming navigation never avoids water, and always paths over it.
            if (nav == NavKind.SWIM) bits = (bits and (PathFlags.AVOID_WATER or PathFlags.AVOID_DAMAGE).inv()) or PathFlags.PATH_OVER_WATER
            return Pathing(
                kind = nav, flags = bits, avoidSun = on("avoid_sun", false), sinks = on("can_sink", true),
                canSwim = on("can_swim", false), canWalk = on("can_walk", true), fromAir = on("can_path_from_air", false), present = true,
            )
        }
    }
}
