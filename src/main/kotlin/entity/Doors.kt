package org.koremc.entity

/*
 * `minecraft:annotation.open_door`, after Basalt's port of the game's
 * OpenDoorAnnotationSystem: every tick a mob that has it opens a door on
 * the path node it walks to, and shuts the doors it opened once it's past
 * them. The game's quirks are kept: with no path every door is forgotten
 * but only the oldest shut, and shutting flips, so a door a player shut
 * opens again.
 */

/** Past this squared distance from the oldest door's middle it shuts it, and within this one from the next node's it opens one there. */
private const val DOOR_LEAVE_REACH2 = 2.25f
private const val DOOR_ENTER_REACH2 = 1f
/** Each way back, by its number. */
private val OPPOSITE_WAY = intArrayOf(2, 3, 0, 1)

private fun flatDistance2(p: FloatArray, at: IntArray): Float {
    val dx = p[0] - (at[0] + 0.5f)
    val dz = p[2] - (at[2] + 0.5f)
    return dx * dx + dz * dz
}

/** The doors a mob opened on its way, oldest first. */
class DoorsOpened {
    internal val doors = mutableListOf<IntArray>()
}

/** The door at a block, either half: true for an iron one, null for none. */
private fun doorAt(terrain: Terrain, at: IntArray): Boolean? {
    val block = terrain.block(at[0], at[1], at[2]) ?: return null
    return if (block.door) block.ironDoor else null
}

private fun Any?.isOn() = this == true || (this as? Number)?.toInt() == 1

/** A door's facing (0 to 3), whether it's open and whether it's hinged on the right: the facing and open bit from its lower half, the hinge from its upper. */
private fun doorState(terrain: Terrain, at: IntArray): Triple<Int, Boolean, Boolean> {
    fun props(y: Int) = terrain.block(at[0], y, at[2])?.properties.orEmpty()
    val here = props(at[1])
    val (lower, upper) = if (here["upper_block_bit"].isOn()) props(at[1] - 1) to here else here to props(at[1] + 1)
    val facing = when (val way = lower["minecraft:cardinal_direction"]) {
        "west" -> 1
        "north" -> 2
        "east" -> 3
        is String -> 0
        else -> (lower["direction"] as? Number)?.toInt() ?: 0
    }
    return Triple(facing, lower["open_bit"].isOn(), upper["door_hinge_bit"].isOn())
}

/** The way of a step: 0 and 2 along z, 1 and 3 along x. */
private fun way(dx: Int, dz: Int) = if (kotlin.math.abs(dx) <= kotlin.math.abs(dz)) (if (dz > 0) 2 else 0) else if (dx <= 0) 3 else 1

/** The side a door's panel blocks, from its facing, whether it's open, and its hinge. */
private fun doorSide(facing: Int, open: Boolean, hinge: Boolean): Int? {
    val h = if (hinge) 1 else 0
    return when (facing to open) {
        0 to false -> 3
        0 to true -> 2 * h
        1 to false -> 0
        1 to true -> 2 * h + 1
        2 to false -> 1
        2 to true -> 2 * (h xor 1)
        3 to false -> 2
        3 to true -> 2 * (h xor 1) + 1
        else -> null
    }
}

/** Whether its box stays out of a block. */
private fun Mover.clearOf(at: IntArray): Boolean {
    val b = bounds()
    return !(0..2).all { b[it + 3] > at[it] && b[it] < at[it] + 1f }
}

/** Whether it can go through the door at path node [index] towards the next: its panel that way, or it clear of the door's block. */
private fun Mover.passesDoor(terrain: Terrain, index: Int): Boolean {
    val next = nav.path.getOrNull(index + 1) ?: return false
    val at = nav.path[index]
    val way = way(next.x - at.x, next.z - at.z)
    val (facing, open, hinge) = doorState(terrain, intArrayOf(at.x, at.y, at.z))
    val side = doorSide(facing, open, hinge) ?: return way == 0 && clearOf(intArrayOf(at.x, at.y, at.z))
    if (side == way) return true
    return OPPOSITE_WAY[side] == way && clearOf(intArrayOf(at.x, at.y, at.z))
}

/** `annotation.open_door`'s tick: the door on the node it walks to opened, and those it's past shut. */
fun Mover.openDoorsTick(terrain: Terrain, opened: DoorsOpened, acts: MutableList<GoalAct>) {
    val doors = opened.doors
    fun shutOldest() {
        val door = doors.removeFirstOrNull() ?: return
        if (doorAt(terrain, door) != null) acts += GoalAct.ToggleDoor(door[0], door[1], door[2])
    }
    if (nav.done) {
        shutOldest()
        doors.clear()
        return
    }
    if (doors.firstOrNull()?.let { flatDistance2(position, it) > DOOR_LEAVE_REACH2 } == true) shutOldest()
    val index = minOf(nav.index, nav.path.size - 1)
    val node = nav.path[index]
    val at = intArrayOf(node.x, node.y, node.z)
    val iron = doorAt(terrain, at) ?: return
    val flags = nav.flags
    if (flatDistance2(position, at) >= DOOR_ENTER_REACH2 || flags and PathFlags.CAN_PASS_DOORS == 0) return
    if (flags and (if (iron) PathFlags.CAN_OPEN_IRON_DOORS else PathFlags.CAN_OPEN_DOORS) == 0) return
    if (passesDoor(terrain, index)) acts += GoalAct.ToggleDoor(at[0], at[1], at[2])
    if (doors.lastOrNull()?.contentEquals(at) != true) doors += at
}
