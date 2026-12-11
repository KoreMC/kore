package org.koremc.world

import org.koremc.registry.AIR
import org.koremc.registry.BlockState
import kotlin.random.Random

/*
 * Sponges, as Basalt ports BDS's SpongeBlock:
 *
 * - A dry sponge takes the water around it: from the sponge outwards, up to
 *   seven steps and 64 blocks, water becomes air, a bubble column goes, and
 *   a block holding water loses it. Then it's a wet sponge, with four drops
 *   rising from it, water's particles and the sound of it soaking.
 * - In a hot biome, a temperature of 1 or more, a wet sponge waits 1800 to
 *   3580 ticks; when the time comes it takes water as a dry one does, if
 *   there's any, waits again if it's raining on the block over it, and dries
 *   otherwise, with a puff of smoke.
 *
 * BDS soaks the moment a sponge is put down; Kore does on the next tick,
 * when it looks at what changed.
 */

internal const val SPONGE = "minecraft:sponge"
internal const val WET_SPONGE = "minecraft:wet_sponge"
private const val BUBBLE_COLUMN = "minecraft:bubble_column"

/** Steps out a block taken still looks on from, and the most blocks a sponge takes. */
private const val LOOKS_ON = 5
private const val MOST = 64

/** Level events: water's particles as a sponge soaks it up, and the smoke of a sponge drying. */
private const val EVENT_SOAKED = 2021
private const val EVENT_DRIED = 3501

/** How a wet sponge in a hot biome waits to dry: this, and up to 89 more times [DRY_STEP]. */
private const val DRY_WAIT = 1800
private const val DRY_STEP = 20
private const val DRY_STEPS = 90

/** How high over the sponge's floor its drops start, and the biome temperature a wet sponge dries at. */
private const val SOAK_RISE = 0.25f
private const val HOT = 1f

private const val SOAK_SOUND = "sponge.absorb"
private const val SOAK_PARTICLE = "minecraft:sponge_absorb_water_particle"

/** Whether this is a sponge, dry or wet. */
internal val BlockState.isSponge get() = name == SPONGE || name == WET_SPONGE

/** What soaking and drying sponges change and show, which a block tick gathers. */
internal class SpongeWork(
    val changed: MutableList<BlockPos>,
    val sounds: MutableList<BlockSound>,
    val events: MutableList<WorldEvent>,
    val particles: MutableList<BlockParticle>,
)

/** Whether a wet sponge here would dry: the biome is hot. */
private val FlatWorld.hot get() = climate.temperature >= HOT

/** A sponge was put at [at]: a dry one soaks up the water around it, and in a hot biome a wet one waits to dry. */
internal fun FlatWorld.spongePlaced(at: BlockPos, work: SpongeWork, random: Random) {
    val state = stateAt(at)?.takeIf { it.isSponge } ?: return
    if (state.name == WET_SPONGE && hot) waitToDry(at, random)
    soak(at, work, random)
}

/** A sponge's queued tick: a wet one in a hot biome soaks, waits for the rain or dries, and a dry one soaks. */
internal fun FlatWorld.spongeTick(at: BlockPos, state: BlockState, work: SpongeWork, random: Random) {
    if (state.name == WET_SPONGE && hot) {
        when {
            takeWater(at, work, random) -> showSoaking(at, work, random)
            rainingAt(at.side(Face.UP)) -> waitToDry(at, random)
            else -> drySponge(at, work)
        }
    }
    soak(at, work, random)
}

/** A block beside the sponge at [at] changed: a dry one looks again next tick, and in a hot biome a wet one waits to dry. */
internal fun FlatWorld.spongeNeighbourChanged(at: BlockPos, state: BlockState) {
    if (state.name == SPONGE) schedule(at, 1, BlockUpdate.SPONGE)
    if (state.name == WET_SPONGE && hot) waitToDry(at, Random.Default)
}

private fun FlatWorld.waitToDry(at: BlockPos, random: Random) {
    if (!isScheduled(at, BlockUpdate.SPONGE)) schedule(at, DRY_WAIT + DRY_STEP * random.nextInt(DRY_STEPS), BlockUpdate.SPONGE)
}

private fun FlatWorld.drySponge(at: BlockPos, work: SpongeWork) {
    set(at, blocks.defaultOf(SPONGE) ?: return)
    work.changed += at
    work.events += WorldEvent(at, EVENT_DRIED, 0)
}

/** A dry sponge at [at] that took water is wet, and looks again next tick. */
private fun FlatWorld.soak(at: BlockPos, work: SpongeWork, random: Random) {
    if (stateAt(at)?.name != SPONGE || !takeWater(at, work, random)) return
    set(at, blocks.defaultOf(WET_SPONGE) ?: return)
    work.changed += at
    schedule(at, 1, BlockUpdate.SPONGE)
    showSoaking(at, work, random)
}

/**
 * Takes the water around [at], outwards by steps, each block's sides in an
 * order shuffled by [random]: water goes, a bubble column goes, and a block
 * holding water loses it. Returns whether any went.
 */
private fun FlatWorld.takeWater(at: BlockPos, work: SpongeWork, random: Random): Boolean {
    val air = blocks.defaultOf(AIR) ?: return false
    val queue = ArrayDeque(listOf(at to 0))
    var taken = 0
    while (queue.isNotEmpty()) {
        val (from, steps) = queue.removeFirst()
        for (face in shuffledSides(random)) {
            val side = from.side(face)
            if (side.y !in MIN_Y..MAX_Y) continue
            val state = stateAt(side) ?: continue
            when {
                state.liquid == Liquid.WATER || state.name == BUBBLE_COLUMN -> {
                    if (liquidAt(side) != null) setLiquid(side, null)
                    set(side, air)
                }
                liquidAt(side)?.liquid == Liquid.WATER -> setLiquid(side, null)
                else -> continue
            }
            work.changed += side
            if (++taken >= MOST) return true
            if (steps <= LOOKS_ON) queue.addLast(side to steps + 1)
        }
    }
    return taken > 0
}

/** The six sides, down, up, north, south, west, east, shuffled as BDS does, by five draws. */
private fun shuffledSides(random: Random): Array<Face> {
    val sides = Face.entries.toTypedArray()
    fun swap(a: Int, b: Int) {
        val kept = sides[a]
        sides[a] = sides[b]
        sides[b] = kept
    }
    if (random.nextInt() and 1 == 0) swap(0, 1)
    for (last in 2 until sides.size) swap(last, random.nextInt(last + 1))
    return sides
}

/**
 * Four drops rising over the sponge at [at], each from a random spot across
 * it, going a little aside, then water's particles and the sound of soaking,
 * at its corner.
 */
private fun FlatWorld.showSoaking(at: BlockPos, work: SpongeWork, random: Random) {
    repeat(4) {
        val spot = Vec3(at.x + random.nextFloat(), at.y + SOAK_RISE, at.z + random.nextFloat())
        val dx = random.nextFloat() * 0.5f - 0.25f
        val dz = random.nextFloat() * 0.5f - 0.25f
        work.particles += BlockParticle(at, SOAK_PARTICLE, spot, directionMolang(dx, 1f, dz))
    }
    val water = liquidState(Liquid.WATER, 0)
    work.events += WorldEvent(at, EVENT_SOAKED, water.networkId, centred = false)
    work.sounds += BlockSound(at, SOAK_SOUND, -1, centred = false)
}

/** The Molang the drop particle reads which way it goes: `variable.direction`, its x, y and z. */
private fun directionMolang(x: Float, y: Float, z: Float): String {
    fun member(name: String, value: Float) = """{"name":"$name","value":{"type":"float","value":$value}}"""
    return """[{"name":"variable.direction","value":{"type":"member_array","value":[${member(".x", x)},${member(".y", y)},${member(".z", z)}]}}]"""
}
