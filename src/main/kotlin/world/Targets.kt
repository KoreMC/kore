package org.koremc.world

import kotlin.math.abs
import kotlin.math.sqrt

/*
 * The target block, after Basalt's circuit/sensors.rs: something thrown or
 * shot that hits it makes it give off power for a while, the stronger the
 * nearer the middle of the face it hit, and otherwise it carries power as
 * any solid block does.
 */

const val TARGET = "minecraft:target"

/** How long a target stays on after a hit, and after an arrow or trident, in ticks. */
private const val TARGET_TICKS = 8
private const val TARGET_ARROW_TICKS = 20

/** The distance from the middle of a face to its corner, and what a hit at the very middle works out to, before the cap of 15. */
private val TARGET_SPAN = sqrt(2f) / 2f
private const val TARGET_STEPS = 16f

/** How close to the largest of the three distances one counts as the same, BDS's float epsilon. */
private const val TARGET_EDGE = 1.1920929e-7f

/**
 * The power a hit at [hit] on the target at [pos] gives, as BDS works it
 * out: 15 at the middle of the face it hit, less the further off it, down
 * to 1 at its corners. The face is the way the hit is furthest from the
 * middle of the block; on an edge or corner, where ways tie, fewer are left.
 */
fun targetSignal(pos: BlockPos, hit: Vec3): Int {
    val d = floatArrayOf(hit.x - pos.x - 0.5f, hit.y - pos.y - 0.5f, hit.z - pos.z - 0.5f)
    val far = maxOf(abs(d[0]), abs(d[1]), abs(d[2]))
    val left = FloatArray(2)
    var n = 0
    for (v in d) if (abs(far - abs(v)) > TARGET_EDGE) left[n++] = v
    if (n == 0) left[0] = d[1]
    val offCentre = sqrt(left[0] * left[0] + left[1] * left[1])
    return ((TARGET_SPAN - offCentre) * TARGET_STEPS / TARGET_SPAN).toInt().coerceIn(1, MAX_POWER)
}

/**
 * Something thrown or shot hitting the target at [pos] at [hit], an
 * arrow or trident if [pointed]: it gives off its power for a while, 20
 * ticks for an arrow or trident and 8 for the rest. Returns whether it was
 * a target that took the hit; with redstone off, none does.
 */
internal fun FlatWorld.hitTarget(pos: BlockPos, hit: Vec3, pointed: Boolean): Boolean {
    if (!features.redstone || stateAt(pos)?.name != TARGET) return false
    // Where it hit, on the block's face.
    val on = Vec3(
        hit.x.coerceIn(pos.x.toFloat(), pos.x + 1f),
        hit.y.coerceIn(pos.y.toFloat(), pos.y + 1f),
        hit.z.coerceIn(pos.z.toFloat(), pos.z + 1f),
    )
    val ticks = if (pointed) TARGET_ARROW_TICKS else TARGET_TICKS
    targetHits[pos] = TargetHit(targetSignal(pos, on), blockTicks + ticks)
    powerChanges += pos
    schedule(pos, ticks, BlockUpdate.TARGET)
    return true
}

/** What a hit on a target gives, and until when. */
internal class TargetHit(val signal: Int, val until: Long)

/** The power the target at [pos] gives off from a hit, or null if it isn't giving any. */
internal fun FlatWorld.targetPower(pos: BlockPos): Int? = targetHits[pos]?.takeIf { it.until > blockTicks }?.signal

/** The target at [pos] stops giving off power, if its last hit's time is up. */
internal fun FlatWorld.endTargetHit(pos: BlockPos) {
    val hit = targetHits[pos] ?: return
    if (hit.until > blockTicks) return
    targetHits.remove(pos)
    powerChanges += pos
}
