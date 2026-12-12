package org.koremc.world

import org.koremc.registry.ItemStacks
import kotlin.math.floor
import kotlin.random.Random

/*
 * Paintings, after Basalt's entity/painting.rs and level/mechanics/
 * paintings.rs, which port BDS 1.26.60's HangingActor and Painting:
 * placing picks one of the biggest motives that fit, a painting that no
 * longer fits comes down, and any hit or explosion takes one down. Unlike
 * Basalt's, one coming down drops its item, as a BDS probe showed: when
 * its wall went, an explosion took it or a survival player hit it, but not
 * when a creative player did.
 */

const val PAINTING = "minecraft:painting"

/** How far out from the middle of its wall block a painting hangs, and half its thickness. */
private const val OUT = 0.53125f
private const val THICK = 0.0625f

/** What's taken off every side of its box. */
private const val SHRINK = 1f / 32f

/** The size in pixels whose multiples sit between two blocks; a block is 16 pixels. */
private const val EVEN = 32
private const val PIXELS_IN_BLOCK = 16

/** The direction of a saved painting with none. */
private const val DEFAULT_DIRECTION = 2

/** A picture a painting can show: its name as the client knows it, its size in pixels, and whether placing one may pick it. */
data class Motive(val name: String, val width: Int, val height: Int, val placeable: Boolean = true) {
    /** Half its size in blocks, across and up. */
    val halfAcross get() = width.toFloat() / EVEN
    val halfUp get() = height.toFloat() / EVEN
}

private fun unplaced(name: String) = Motive(name, 32, 32, placeable = false)

/** BDS's motives in its order, which placing draws from. The first is what a painting with an unknown motive shows. */
val MOTIVES = listOf(
    Motive("Kebab", 16, 16), Motive("Aztec", 16, 16), Motive("Aztec2", 16, 16), Motive("Alban", 16, 16), Motive("Bomb", 16, 16),
    Motive("Plant", 16, 16), Motive("Wasteland", 16, 16), Motive("Pool", 32, 16), Motive("Courbet", 32, 16), Motive("Sea", 32, 16),
    Motive("Sunset", 32, 16), Motive("Creebet", 32, 16), Motive("Wanderer", 16, 32), Motive("Graham", 16, 32), Motive("Match", 32, 32),
    Motive("Bust", 32, 32), Motive("Stage", 32, 32), Motive("Void", 32, 32), Motive("SkullAndRoses", 32, 32), Motive("Wither", 32, 32),
    Motive("Fighters", 64, 32), Motive("Pointer", 64, 64), Motive("Pigscene", 64, 64), Motive("BurningSkull", 64, 64),
    Motive("Skeleton", 64, 48), Motive("DonkeyKong", 64, 48),
    unplaced("Earth"), unplaced("Wind"), unplaced("Fire"), unplaced("Water"),
    Motive("baroque", 32, 32), Motive("humble", 32, 32), Motive("meditative", 16, 16), Motive("prairie_ride", 16, 32),
    Motive("unpacked", 64, 64), Motive("backyard", 48, 64), Motive("bouquet", 48, 48), Motive("cavebird", 48, 48),
    Motive("changing", 64, 32), Motive("cotan", 48, 48), Motive("endboss", 48, 48), Motive("fern", 48, 48), Motive("finding", 64, 32),
    Motive("lowmist", 64, 32), Motive("orb", 64, 64), Motive("owlemons", 48, 48), Motive("passage", 64, 32), Motive("pond", 48, 64),
    Motive("tides", 48, 48), Motive("sunflowers", 48, 48), Motive("dennis", 48, 48),
)

/** A motive by name, else the first, as BDS falls back to Kebab. */
fun motiveNamed(name: String?) = MOTIVES.firstOrNull { it.name == name } ?: MOTIVES[0]

/** How far a painting of a size in pixels is moved to sit between blocks. */
private fun evenOffset(size: Int) = if (size % EVEN == 0) 0.5f else 0f

/** BDS's hanging direction for the side of a block clicked: 0 south, 1 west, 2 north, 3 east. The top and bottom have none. */
fun hangingDirection(face: Face): Int? = when (face) {
    Face.SOUTH -> 0
    Face.WEST -> 1
    Face.NORTH -> 2
    Face.EAST -> 3
    else -> null
}

/** The old `Dir` numbering BDS still writes and reads: south and north swapped. */
private fun oldDirection(direction: Int) = when (direction) {
    0 -> 2
    2 -> 0
    else -> direction
}

/** Where a painting hangs on a wall block. */
internal fun paintingAt(wall: BlockPos, direction: Int, motive: Motive): FloatArray {
    val at = floatArrayOf(wall.x + 0.5f, wall.y + 0.5f + evenOffset(motive.height), wall.z + 0.5f)
    val side = evenOffset(motive.width)
    when (direction) {
        0 -> { at[2] += OUT; at[0] += side }
        1 -> { at[0] -= OUT; at[2] += side }
        2 -> { at[2] -= OUT; at[0] -= side }
        else -> { at[0] += OUT; at[2] -= side }
    }
    return at
}

/** A painting on a wall, facing [direction]: 0 south, 1 west, 2 north, 3 east. */
class Painting internal constructor(val id: Long, val position: FloatArray, val motive: Motive, direction: Int) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    val direction = direction and 3

    /** Ticks to its next look at whether it still hangs. */
    internal var check = 0

    val at get() = Vec3(position[0], position[1], position[2])

    /** The wall block behind it, as BDS's wouldSurvive finds it. */
    fun wall(): BlockPos {
        val at = position.copyOf()
        val side = evenOffset(motive.width)
        when (direction) {
            0 -> { at[2] -= OUT; at[0] -= side }
            1 -> { at[0] += OUT; at[2] -= side }
            2 -> { at[2] += OUT; at[0] += side }
            else -> { at[0] -= OUT; at[2] += side }
        }
        return BlockPos(floor(at[0]).toInt(), floor(at[1]).toInt(), floor(at[2]).toInt())
    }

    /** Its box, low corner then high. */
    fun bounds(): Pair<FloatArray, FloatArray> {
        val half = if (direction % 2 == 1) floatArrayOf(THICK, motive.halfUp, motive.halfAcross) else floatArrayOf(motive.halfAcross, motive.halfUp, THICK)
        return FloatArray(3) { position[it] - half[it] + SHRINK } to FloatArray(3) { position[it] + half[it] - SHRINK }
    }

    /** The blocks behind it, which must all be solid for it to hang. */
    fun backing(): List<BlockPos> {
        val wall = wall()
        val across = maxOf(motive.width / PIXELS_IN_BLOCK, 1)
        val up = maxOf(motive.height / PIXELS_IN_BLOCK, 1)
        val bottom = floor(position[1] - motive.halfUp).toInt()
        val sideways = direction % 2 == 1
        val first = floor((if (sideways) position[2] else position[0]) - motive.halfAcross).toInt()
        return (0 until across).flatMap { i ->
            (0 until up).map { j -> if (sideways) BlockPos(wall.x, bottom + j, first + i) else BlockPos(first + i, bottom + j, wall.z) }
        }
    }

    /** Its yaw as BDS saves it. */
    internal val yaw get() = when (direction) {
        0 -> 180f
        2 -> 0f
        else -> 90f * direction
    }

    /** Its direction in the old numbering BDS saves alongside. */
    internal val oldDirection get() = oldDirection(direction)
}

/** The direction a saved painting faces, by its `Direction`, or its old `Dir`. */
internal fun savedDirection(direction: Int?, old: Int?): Int = when {
    direction != null -> direction and 3
    old != null && old in 0..3 -> oldDirection(old)
    else -> DEFAULT_DIRECTION
}

/** The facing_direction a painting's direction faces, and the step to the block in front for each facing. */
private val FACING = intArrayOf(3, 4, 2, 5)

/** The torches whose torch_facing_direction a painting in front checks. */
private val TORCHES = setOf("minecraft:torch", "minecraft:soul_torch", "minecraft:copper_torch", "minecraft:redstone_torch", "minecraft:unlit_redstone_torch")

private fun overlaps(a: Pair<FloatArray, FloatArray>, b: Pair<FloatArray, FloatArray>) = (0..2).all { a.first[it] < b.second[it] && a.second[it] > b.first[it] }

/**
 * BDS's HangingActor survive check: no block's box in its box, every
 * block behind it solid and not a sign, frame or banner facing out its
 * way, none of those in front of it facing its way nor a torch there whose
 * direction turned about is its facing, and no other painting in its box.
 */
internal fun FlatWorld.paintingFits(painting: Painting): Boolean {
    val bounds = painting.bounds()
    for (x in floor(bounds.first[0]).toInt()..floor(bounds.second[0]).toInt()) {
        for (y in floor(bounds.first[1]).toInt()..floor(bounds.second[1]).toInt()) {
            for (z in floor(bounds.first[2]).toInt()..floor(bounds.second[2]).toInt()) {
                for (box in collisionAt(BlockPos(x, y, z))) {
                    val low = FloatArray(3) { box.min[it].toFloat() }
                    val high = FloatArray(3) { box.max[it].toFloat() }
                    if (overlaps(bounds, low to high)) return false
                }
            }
        }
    }
    val facing = FACING[painting.direction]
    val step = Face.entries[facing]
    for (at in painting.backing()) {
        val block = stateAt(at) ?: return false
        // A block that isn't solid, as BDS's materials that aren't, has no box to hang on.
        if (collisionOf(block).isEmpty() || liquidOf(block) || facesOut(block.name, block.properties, facing)) return false
        val front = stateAt(BlockPos(at.x + step.dx, at.y + step.dy, at.z + step.dz))
        if (front != null && hangsInFront(front.name, front.properties, facing)) return false
    }
    return paintings.none { it.id != painting.id && overlaps(bounds, it.bounds()) }
}

private fun liquidOf(state: org.koremc.registry.BlockState) = state.name == "minecraft:water" || state.name == "minecraft:flowing_water" || state.name == "minecraft:lava" || state.name == "minecraft:flowing_lava"

/** A wall sign, item frame or wall banner whose facing_direction is [facing]. */
private fun facesOut(name: String, properties: Map<String, Any>, facing: Int): Boolean {
    val attached = name.endsWith("wall_sign") || name == "minecraft:frame" || name == "minecraft:glow_frame" || name == "minecraft:wall_banner"
    return attached && (properties["facing_direction"] as? Number)?.toInt() == facing
}

/** What in front of a painting keeps it off: one of those facing its way, or a torch whose direction turned about, six less it, is its facing. */
private fun hangsInFront(name: String, properties: Map<String, Any>, facing: Int): Boolean {
    if (facesOut(name, properties, facing)) return true
    if (name !in TORCHES) return false
    val index = listOf("unknown", "west", "east", "north", "south", "top").indexOf(properties["torch_facing_direction"])
    return index in 1..4 && 6 - index == facing
}

/** Painting's placement: of the placeable motives that fit on the wall, one of the biggest by area, at random. */
internal fun FlatWorld.pickMotive(wall: BlockPos, direction: Int, random: Random): Motive? {
    val fit = mutableListOf<Motive>()
    var best = 0
    for (motive in MOTIVES.filter { it.placeable }) {
        val area = motive.width * motive.height
        if (area >= best && paintingFits(Painting(-1, paintingAt(wall, direction, motive), motive, direction))) {
            fit += motive
            best = area
        }
    }
    fit.retainAll { it.width * it.height >= best }
    return fit.randomOrNull(random)
}

/** HangingActorItem::_useOn: a painting on the side [face] of [wall], with the biggest motive that fits. The painting, or null if none fits. */
internal fun FlatWorld.placePainting(wall: BlockPos, face: Face, random: Random): Painting? {
    val direction = hangingDirection(face) ?: return null
    val motive = pickMotive(wall, direction, random) ?: return null
    return hangPainting(wall, direction, motive)
}

/** A painting checks it still hangs every 100 ticks, give or take a fifth. */
private const val CHECK_LEAST = 80
private const val CHECK_SPREAD = 40

/** How long a dropped painting waits before it can be picked up, in ticks. */
private const val PAINTING_DROP_DELAY = 10

/** [painting] taken down, dropping its item if [drops] and the doentitydrops rule let it. */
internal fun FlatWorld.takeDownPainting(painting: Painting, drops: Boolean, items: ItemStacks) {
    removePainting(painting.id)
    if (drops && rules.doEntityDrops) items.of(PAINTING)?.let { spawnItem(it, painting.at, Vec3(0f, 0f, 0f), PAINTING_DROP_DELAY) }
}

/** HangingActor's tick: every 80 to 119 ticks, a painting that no longer fits comes down. The paintings that came down. */
internal fun FlatWorld.tickPaintings(items: ItemStacks, random: Random): List<Painting> {
    val down = mutableListOf<Painting>()
    for (painting in paintings.toList()) {
        if (--painting.check >= 0) continue
        painting.check = CHECK_LEAST + random.nextInt(CHECK_SPREAD)
        if (!paintingFits(painting)) {
            takeDownPainting(painting, drops = true, items)
            down += painting
        }
    }
    return down
}

/** An explosion takes down every painting whose middle is within twice its [power] of [centre]. The paintings it took down. */
internal fun FlatWorld.blastPaintings(centre: Vec3, power: Float, items: ItemStacks): List<Painting> {
    val reach = power * 2
    val hit = paintings.filter { painting ->
        val (low, high) = painting.bounds()
        Vec3((low[0] + high[0]) / 2, (low[1] + high[1]) / 2, (low[2] + high[2]) / 2).distanceTo(centre) <= reach
    }
    hit.forEach { takeDownPainting(it, drops = true, items) }
    return hit
}
