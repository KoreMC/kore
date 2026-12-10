package org.koremc.entity

import kotlin.math.floor

/** A box, its low corner then its high one: x, y, z, x, y, z. */
typealias Bounds = FloatArray

/** The two liquids, as moving things and the pathfinder tell them apart. */
enum class Fluid { WATER, LAVA }

/**
 * What moving entities and the pathfinder read of one block state: its
 * name and states, its collision boxes from its own corner, how slippery
 * it is, and the liquid it is, if any, and how deep.
 *
 * A world makes one of these for each block state and keeps it.
 */
class BlockFacts(
    val name: String,
    val properties: Map<String, Any?> = emptyMap(),
    /** The collision boxes, from the block's corner. Empty for what's walked through. */
    val shape: List<Bounds> = emptyList(),
    val friction: Float = DEFAULT_BLOCK_FRICTION,
    val fluid: Fluid? = null,
    /** How deep the liquid is: 0 for a source, 8 and up for falling. */
    val depth: Int = 0,
) {
    private val bare = name.removePrefix("minecraft:")

    val isAir = bare == "air" || bare == "cave_air" || bare == "void_air"

    /** Ladders and vines, which a mob with `minecraft:can_climb` goes up. */
    val climbable = bare == "ladder" || bare == "vine" || bare == "scaffolding" || bare.endsWith("_vines") || bare.endsWith("_vines_plant") ||
        bare == "cave_vines_body_with_berries" || bare == "cave_vines_head_with_berries"

    val door = bare.endsWith("_door") || bare == "wooden_door"
    val ironDoor = bare == "iron_door"
    val trapdoor = bare.endsWith("trapdoor")
    val fenceGate = bare.endsWith("fence_gate")
    val fence = !fenceGate && (bare.endsWith("_fence") || bare.endsWith("_wall") || bare == "fence" || bare.endsWith("_bars") || bare == "iron_bars")
    val stairs = bare.endsWith("_stairs")
    val slab = bare.endsWith("_slab") && !bare.endsWith("double_slab")
    val carpet = bare.endsWith("carpet")
    val honey = bare == "honey_block"
    val powderSnow = bare == "powder_snow"
    val magma = bare == "magma"
    val campfire = bare == "campfire" || bare == "soul_campfire"
    val portal = bare == "portal" || bare == "end_portal" || bare == "end_gateway"
    val chest = bare.endsWith("chest")

    /** Its open bit, for a door, gate or trapdoor. */
    val open = (door || fenceGate || trapdoor) && properties["open_bit"].isOn()

    /** A campfire put out. */
    val extinguished = campfire && properties["extinguished"].isOn()

    /** It hurts what touches it: cactus and berry bushes. */
    val hurtsOnContact = bare == "cactus" || bare == "sweet_berry_bush"

    /** It hurts what stands in or on it, lit or not: what `avoid_damage_blocks` keeps a path off. */
    val hurts = hurtsOnContact || magma || campfire || bare == "fire" || bare == "soul_fire" || bare == "wither_rose" || bare == "pointed_dripstone" || fluid == Fluid.LAVA

    /** Ground a mob can be put on: a whole block it can't walk through. */
    val ground get() = fluid == null && shape.isNotEmpty() && outline.contentEquals(FULL_BLOCK)

    /** Whether it has any collision box. */
    val solid = shape.isNotEmpty()

    /** All of its boxes in one, from its corner; zeroes for none. */
    val outline: Bounds = shape.fold(null as Bounds?) { all, box ->
        all?.let { floatArrayOf(minOf(it[0], box[0]), minOf(it[1], box[1]), minOf(it[2], box[2]), maxOf(it[3], box[3]), maxOf(it[4], box[4]), maxOf(it[5], box[5])) } ?: box.copyOf()
    } ?: FloatArray(6)

    /** BDS's `canBePathedThrough`: anything without a box, and open doors and gates. */
    val pathable get() = !hasVolume(outline) || open && (door || fenceGate)

    override fun toString() = name

    companion object {
        /** How slippery most blocks are. */
        const val DEFAULT_BLOCK_FRICTION = 0.6f

        val AIR = BlockFacts("minecraft:air")

        /** What a block not loaded is to anything moving: a wall. */
        val UNLOADED = BlockFacts("kore:unloaded", shape = listOf(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)))
    }
}

private val FULL_BLOCK = floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)

private fun Any?.isOn() = this == true || this == 1.toByte() || this == 1 || this == "true"

/** Whether a box takes up any space. */
internal fun hasVolume(b: Bounds) = b[0] < b[3] && b[1] < b[4] && b[2] < b[5]

/**
 * The blocks a moving entity is among, as it and its pathfinder read
 * them. Kore's worlds give one; tests can give their own.
 */
interface Terrain {
    /** The block at a position, or null where nothing is loaded, which is a wall to anything moving. */
    fun block(x: Int, y: Int, z: Int): BlockFacts?

    /** The liquid at a position: the block itself if it's one, else the water inside it, as in a waterlogged fence. */
    fun fluid(x: Int, y: Int, z: Int): BlockFacts?

    /** How light it is at a position, 0 to 15, as mobs judge where to walk: the block's own light, or the sky's less what night takes off it. */
    fun light(x: Int, y: Int, z: Int): Int = 15

    /** Whether the open sky is above a position, as a mob fleeing the sun looks for shade. */
    fun seesSky(x: Int, y: Int, z: Int): Boolean = true

    /** Whether a player has the chest at a position open, which a cat won't sit on. */
    fun chestOpen(x: Int, y: Int, z: Int): Boolean = false

    /** The items lying on the ground whose middles are in the box from [low] to [high], as a fox looks for food. */
    fun groundItems(low: FloatArray, high: FloatArray): List<GroundItem> = emptyList()

    /** The item lying on the ground as [id], while it's there. */
    fun groundItem(id: Long): GroundItem? = null

    /** The lowest height blocks can be at, and the one above the highest. */
    val bottom: Int
    val top: Int
}

internal fun floorOf(v: Float) = floor(v).toInt()

/**
 * An item lying on the ground, as a mob's goals see it: the middle of its
 * box, the bottom, what it is, by name and aux value, how many, how worn,
 * and the ticks before it can be picked up.
 */
class GroundItem(
    val id: Long,
    val position: FloatArray,
    val bottom: Float,
    val name: String,
    val aux: Int = 0,
    val count: Int = 1,
    val damage: Int = 0,
    val pickupDelay: Int = 0,
)

/** How deep [fluid] is at a position, or null where it isn't. */
internal fun Terrain.depthOf(x: Int, y: Int, z: Int, fluid: Fluid): Int? = fluid(x, y, z)?.takeIf { it.fluid == fluid }?.depth
