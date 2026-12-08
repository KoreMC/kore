package org.koremc.registry

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * How a biome tints a block, where the block's own colour doesn't settle
 * it: grass, leaves and water take the biome's colours, birch and spruce
 * leaves colours of their own, and redstone dust its power's.
 */
enum class Tint { NONE, GRASS, DEFAULT_FOLIAGE, BIRCH_FOLIAGE, EVERGREEN_FOLIAGE, DRY_FOLIAGE, WATER, STEM, REDSTONE_WIRE }

/**
 * What a block does when water or lava flows into it: stops it, breaks
 * and drops as its item ([POPPED]), breaks and drops nothing ([BROKEN]), or
 * lets it in, as air does, and levers and repeaters, which water then
 * fills ([NO_REACTION]).
 */
enum class LiquidReaction { BLOCKING, POPPED, BROKEN, NO_REACTION }

/** One box of a block's collision shape, from its least corner to its greatest, in blocks from the block's own corner. */
data class CollisionBox(val minX: Double, val minY: Double, val minZ: Double, val maxX: Double, val maxY: Double, val maxZ: Double)

/** How slippery most blocks are to what slides over them: what's left of its speed each tick, before the air slows it too. */
const val DEFAULT_FRICTION = 0.6f

/** What the game says of one block state besides its name and properties, as far as Kore needs it. */
data class BlockTrait(
    /** The colour the block shows on maps, as ARGB, where a transparent one shows what's under it. */
    val mapColour: Int,
    val tint: Tint,
    /** How much of the light reaching the block it stops, from none to all of it, 15. */
    val lightDampening: Int,
    val liquidReaction: LiquidReaction = LiquidReaction.BLOCKING,
    /** Whether water can be inside the block, as in a fence or stairs, which the game keeps in a second layer. */
    val holdsWater: Boolean = false,
    /** How bright the light the block gives off is, from none to 15, as a torch's 14. */
    val lightEmission: Int = 0,
    /** How readily fire beside the block catches on it, spreading to the air around it, from none up. */
    val flameOdds: Int = 0,
    /** How readily fire beside the block burns it away, from none up. */
    val burnOdds: Int = 0,
    /** The boxes things bump into and stand on, as a fence's post and bars, or null where the data doesn't say. Empty for what's walked through. */
    val collision: List<CollisionBox>? = null,
    /** How slippery the block is to what slides over it, as ice is more than most: what's left of its speed each tick. */
    val friction: Float = DEFAULT_FRICTION,
)

/**
 * What the game says of every block state besides its name and
 * properties, by network ID: the colour it shows on maps, how much light
 * it stops and gives off, what liquid does to it, and how it burns. A
 * block state with nothing said shows nothing on maps, stops no light and
 * gives off none, stops liquid and holds none, and doesn't burn.
 */
class BlockTraits(private val byNetworkId: Map<Int, BlockTrait>) {
    operator fun get(networkId: Int): BlockTrait = byNetworkId[networkId] ?: NOTHING

    /** Whether the game says anything of the block state [networkId]. */
    operator fun contains(networkId: Int) = networkId in byNetworkId

    companion object {
        private val NOTHING = BlockTrait(0, Tint.NONE, 0)

        /** No block states at all, as in tests that don't need them. */
        val NONE = BlockTraits(emptyMap())
    }
}

private val json = Json { ignoreUnknownKeys = true }

/** An entry in AllayMC's `block_states.json`, which says much more about each state than Kore reads. */
@Serializable
private class StateEntry(
    val blockStateHash: Long,
    val name: String = "",
    val mapColor: String,
    val tintMethod: String,
    val lightDampening: Int,
    val lightEmission: Int = 0,
    val liquidReactionOnTouch: String = "BLOCKING",
    val canContainLiquidSource: Boolean = false,
    val flameOdds: Int = 0,
    val burnOdds: Int = 0,
    val collisionShape: List<List<Double>>? = null,
    val friction: Float? = null,
)

/** What blocks do when liquid flows into them, by the names AllayMC's data gives them. */
private val LIQUID_REACTIONS = mapOf(
    "BLOCKING" to LiquidReaction.BLOCKING, "POPPED" to LiquidReaction.POPPED, "BROKEN" to LiquidReaction.BROKEN, "NOREACTION" to LiquidReaction.NO_REACTION,
)

/** The game's tint methods, by the names AllayMC's data gives them. */
private val TINTS = mapOf(
    "None" to Tint.NONE, "Grass" to Tint.GRASS, "DefaultFoliage" to Tint.DEFAULT_FOLIAGE, "BirchFoliage" to Tint.BIRCH_FOLIAGE,
    "EvergreenFoliage" to Tint.EVERGREEN_FOLIAGE, "DryFoliage" to Tint.DRY_FOLIAGE, "Water" to Tint.WATER, "Stem" to Tint.STEM,
    "RedStoneWire" to Tint.REDSTONE_WIRE,
)

/**
 * Reads AllayMC's `block_states.json`, which names each state by its
 * network ID, unsigned, and gives its map colour as `#rrggbbaa`, and its
 * collision shape as boxes `[minX, minY, minZ, maxX, maxY, maxZ]`. States
 * it doesn't name, as those of blocks a release adds before AllayMC dumps
 * it, take what [probed] says of them, Kore's `blockProbe` tool having
 * asked the game's own server, written the same way. The server doesn't
 * say their shapes or how slippery they are, so they take those of a
 * block of their kind with the same properties, as [kindOf] has it: a
 * calcite stair a stone one's. States of [palette] neither names take what
 * AllayMC says of another state of their block.
 */
internal fun readBlockTraits(text: String, palette: BlockPalette? = null, probed: String? = null): BlockTraits {
    val allay = json.decodeFromString<List<StateEntry>>(text)
    val named = allay.mapTo(HashSet()) { it.blockStateHash }
    val entries = allay + probed?.let { json.decodeFromString<List<StateEntry>>(it) }.orEmpty().filter { it.blockStateHash !in named }
    // Many states share a shape, which they share one copy of.
    val shapes = HashMap<List<List<Double>>, List<CollisionBox>>()
    fun shape(boxes: List<List<Double>>) = shapes.getOrPut(boxes) { boxes.filter { it.size == 6 }.map { CollisionBox(it[0], it[1], it[2], it[3], it[4], it[5]) } }
    val byNetworkId = entries.associateTo(HashMap()) { entry ->
        val rgba = entry.mapColor.removePrefix("#").toLong(16).toInt()
        val argb = (rgba ushr 8) or (rgba shl 24)
        entry.blockStateHash.toInt() to BlockTrait(
            argb, TINTS[entry.tintMethod] ?: Tint.NONE, entry.lightDampening,
            LIQUID_REACTIONS[entry.liquidReactionOnTouch] ?: LiquidReaction.BLOCKING, entry.canContainLiquidSource, entry.lightEmission,
            entry.flameOdds, entry.burnOdds, entry.collisionShape?.let(::shape), entry.friction ?: DEFAULT_FRICTION,
        )
    }
    if (palette != null) borrowShapes(byNetworkId, entries, palette)
    if (palette == null) return BlockTraits(byNetworkId)

    val byName = entries.reversed().associate { it.name to byNetworkId.getValue(it.blockStateHash.toInt()) }
    val missing = palette.states.filter { it.networkId !in byNetworkId }.mapNotNull { state -> byName[state.name]?.let { state.networkId to it } }
    return BlockTraits(byNetworkId + missing)
}

/** The kind of block [name] is, by the last word of its name: "stairs", "slab", or "ice" for brittle ice. */
internal fun kindOf(name: String) = name.substringAfter(':').substringAfterLast('_')

/**
 * Gives each state in [traits] that has no collision shape that of a state
 * of a block of its kind with the same properties, the shape most of them
 * share, and how slippery that one is.
 */
private fun borrowShapes(traits: MutableMap<Int, BlockTrait>, entries: List<StateEntry>, palette: BlockPalette) {
    val byNetworkId = palette.states.associateBy { it.networkId }
    val like = HashMap<Pair<String, Map<String, Any>>, MutableList<BlockTrait>>()
    for (entry in entries) {
        val trait = traits[entry.blockStateHash.toInt()]?.takeIf { it.collision != null } ?: continue
        val state = byNetworkId[entry.blockStateHash.toInt()] ?: continue
        like.getOrPut(kindOf(state.name) to state.properties) { mutableListOf() } += trait
    }
    for ((id, trait) in traits) {
        if (trait.collision != null) continue
        val state = byNetworkId[id] ?: continue
        val those = like[kindOf(state.name) to state.properties] ?: continue
        val shape = those.groupingBy { it.collision }.eachCount().maxBy { it.value }.key
        val friction = those.filter { it.collision == shape }.groupingBy { it.friction }.eachCount().maxBy { it.value }.key
        traits[id] = trait.copy(collision = shape, friction = friction)
    }
}
