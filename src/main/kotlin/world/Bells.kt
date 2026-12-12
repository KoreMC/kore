package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.koremc.registry.BlockState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/*
 * Bells, ported from Basalt's, as Helix has them from BDS: a player
 * clicking the right side, or power coming, rings one; its `Bell` block
 * entity swings for 50 counts, two a tick while ringing. A projectile
 * doesn't ring one: BDS's BellBlock::onProjectileHit rings only for an
 * item entity.
 */

const val BELL_BLOCK = "minecraft:bell"

/** Where a bell's count stops it, BDS's. */
private const val RING_TICKS = 50
private const val BELL_ID = "Bell"
private const val TOGGLE = "toggle_bit"

/** How far a bell's alarm reaches, across and up or down, and how long before the same bell calls again. */
private const val CALL_ACROSS = 32f
private const val CALL_UP = 12f
private const val CALL_WAIT = 300
private const val HIDE = "minecraft:hide"

/** The sound a bell rings with, at its block. */
private const val BELL_HIT = "block.bell.hit"

/** A bell swinging: its count, the way it swings, by a `direction` state's number, and whether it's still ringing. */
internal class Bell(var ticks: Int, val direction: Int, var ringing: Boolean)

/**
 * A player at [yaw] clicking the bell at [pos]: one on the floor rings
 * from its front and back, one on a wall from its sides, a hanging one from
 * anywhere, swinging away from them. Null if the click doesn't ring it.
 */
internal fun FlatWorld.ringBell(pos: BlockPos, yaw: Float): ItemUsedOn? {
    val state = stateAt(pos)?.takeIf { it.name == BELL_BLOCK } ?: return null
    val look = lookOf(yaw)
    val lengthwise = look.alongZ == Face.ofLegacyIndex(state.number(DIRECTION))?.alongZ
    when (state.properties[ATTACHMENT]) {
        "hanging" -> {}
        "standing" -> if (!lengthwise) return null
        "side", "multiple" -> if (lengthwise) return null
        else -> return null
    }
    return ring(pos, state, look.opposite.legacyIndex, alarm = true)
}

/** Notes whether power reaches the bell at [pos], [powered]; it rings as power comes, the way it faces. */
internal fun FlatWorld.powerBell(pos: BlockPos, state: BlockState, powered: Boolean): ItemUsedOn? {
    if (!powered) {
        poweredBells -= pos
        return null
    }
    if (!poweredBells.add(pos)) return null
    return ring(pos, state, state.number(DIRECTION), alarm = true)
}

/**
 * Rings a bell: its sound, its toggle, which tells what's around it, and
 * its block entity, so everyone swings it the same way. A player's ring,
 * or power's, is an [alarm], which sends the villagers within 32 blocks
 * across and 12 up or down to hide, then not again from that bell for 15
 * seconds.
 */
private fun FlatWorld.ring(pos: BlockPos, state: BlockState, direction: Int, alarm: Boolean = false): ItemUsedOn {
    if (alarm && calmBells.putIfAbsent(pos, CALL_WAIT) == null) {
        val low = floatArrayOf(pos.x - CALL_ACROSS, pos.y - CALL_UP, pos.z - CALL_ACROSS)
        val high = floatArrayOf(pos.x + 1 + CALL_ACROSS, pos.y + 1 + CALL_UP, pos.z + 1 + CALL_ACROSS)
        for (mob in mobs) {
            val b = mob.mover.bounds()
            if ((0..2).all { b[it] < high[it] && b[it + 3] > low[it] } && mob.traits.hasComponent(HIDE)) mob.dweller?.hideTriggered = true
        }
    }
    val bell = Bell(0, direction, ringing = true)
    swingingBells[pos] = bell
    blocks.find(state.name, state.properties + (TOGGLE to bit(state.properties[TOGGLE] != 1.toByte())))?.let { set(pos, it) }
    setBlockEntity(pos, bellData(bell))
    return ItemUsedOn(listOf(pos), BlockSound(pos, BELL_HIT, -1))
}

/** The count of every swinging bell: two a tick while ringing; at the end it stops, still. */
internal fun FlatWorld.tickBells() {
    if (calmBells.isNotEmpty()) calmBells.entries.removeIf { e -> e.setValue(e.value - 1); e.value <= 0 }
    if (swingingBells.isEmpty()) return
    val stopped = mutableListOf<BlockPos>()
    for ((pos, bell) in swingingBells) {
        bell.ticks += if (bell.ringing) 2 else 1
        if (bell.ticks >= RING_TICKS) stopped += pos
    }
    for (pos in stopped) {
        val bell = swingingBells.remove(pos) ?: continue
        if (stateAt(pos)?.name == BELL_BLOCK) setBlockEntity(pos, bellData(Bell(0, bell.direction, ringing = false)))
    }
}

/** Whether the bell at [pos] is swinging from a ring. */
internal fun FlatWorld.bellRinging(pos: BlockPos) = swingingBells[pos]?.ringing == true

private fun bellData(bell: Bell): NbtMap = NbtMap.builder()
    .putString("id", BELL_ID)
    .putByte("Ringing", bit(bell.ringing))
    .putInt("Ticks", bell.ticks)
    .putInt("Direction", bell.direction)
    .build()

private val Face.alongZ get() = this == Face.NORTH || this == Face.SOUTH

/** The way BDS's bell takes a player to look: the larger of the sine and cosine of the yaw, by its sine table, the cosine on a tie. */
internal fun lookOf(yaw: Float): Face {
    val units = yaw * DEGREE_RADIANS * UNITS_PER_RADIAN
    val s = tableSin(units)
    val c = tableSin(units + SINE_QUARTER)
    return when {
        abs(s) <= abs(c) -> if (c < 0f) Face.NORTH else Face.SOUTH
        s <= 0f -> Face.EAST
        else -> Face.WEST
    }
}

private const val UNITS_PER_RADIAN = 10430.378f
private const val DEGREE_RADIANS = 0.017453292f
private const val SINE_QUARTER = 16384f

private fun tableSin(units: Float): Float = sin((units.toInt() and 0xFFFF) * 2 * PI / 65536.0).toFloat()
