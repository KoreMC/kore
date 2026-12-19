package org.koremc.world

import org.koremc.registry.AIR
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

/** How far an explosion's rays go at a step, how much a step weakens them, and how much more a block's resistance does. */
private const val STEP = 0.3
private const val STEP_LOSS = 0.22500001
private const val RESISTANCE_ADD = 0.3

/** How many rays go out along each edge of the cube they leave through, and how much stronger or weaker than the power each starts. */
private const val GRID = 16
private const val LEAST = 0.7
private const val SPREAD = 0.6

/**
 * The blocks an explosion of [power] at [at] breaks, as the game's do, in
 * the order its rays find them: rays go out every way, each a little
 * stronger or weaker than its power, fading a step at a time and more
 * through each block, by its [resistance]. A block a ray reaches with
 * strength left breaks. Air and liquids aren't broken, but a liquid's
 * resistance holds the rays back, so an explosion in water breaks little.
 */
internal fun FlatWorld.explosionBlocks(at: Vec3, power: Float, resistance: (String) -> Double, random: Random = Random.Default): List<BlockPos> {
    val found = LinkedHashSet<BlockPos>()
    val edge = GRID - 1
    for (i in 0..edge) for (j in 0..edge) for (k in 0..edge) {
        if (i != 0 && i != edge && j != 0 && j != edge && k != 0 && k != edge) continue
        val dx = i.toDouble() / edge * 2 - 1
        val dy = j.toDouble() / edge * 2 - 1
        val dz = k.toDouble() / edge * 2 - 1
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        var strength = power * (LEAST + random.nextDouble() * SPREAD)
        var x = at.x.toDouble()
        var y = at.y.toDouble()
        var z = at.z.toDouble()
        while (strength > 0) {
            val pos = BlockPos(floor(x).toInt(), floor(y).toInt(), floor(z).toInt())
            if (pos.y !in MIN_Y..MAX_Y) break
            val state = stateAt(pos) ?: break
            if (state.name != AIR) {
                strength -= (resistance(state.name) + RESISTANCE_ADD) * STEP
                if (strength > 0 && state.liquid == null) found += pos
            }
            strength -= STEP_LOSS
            x += dx / length * STEP
            y += dy / length * STEP
            z += dz / length * STEP
        }
    }
    return found.toList()
}

/**
 * What an explosion of [power] does to something [distance] from it, with
 * [seen] of it open to the blast: the damage, before the world's
 * difficulty, and the impact, from 0 to 1, which throws it. Null beyond
 * twice the power.
 */
/** Whether an explosion of [power] reaches something [distance] off at all: up to twice its power. */
fun reaches(power: Float, distance: Float): Boolean = distance <= power * 2

fun explosionImpact(power: Float, distance: Float, seen: Double): Pair<Float, Float>? {
    if (!reaches(power, distance)) return null
    val reach = power * 2
    val impact = ((1 - distance / reach) * seen).toFloat()
    val damage = (impact * impact + impact) / 2 * 7 * reach + 1
    return damage to impact
}

/** A push of [impact] away from [centre], toward [at]. */
fun awayFrom(at: Vec3, centre: Vec3, impact: Float): Vec3 {
    val dx = at.x - centre.x
    val dy = at.y - centre.y
    val dz = at.z - centre.z
    val length = sqrt(dx * dx + dy * dy + dz * dz)
    if (length < 1e-4f || impact == 0f) return Vec3(0f, 0f, 0f)
    return Vec3(dx / length * impact, dy / length * impact, dz / length * impact)
}
