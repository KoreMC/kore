package org.koremc.world

import org.koremc.entity.Flock
import org.koremc.entity.Flocking
import org.koremc.entity.Fluid
import org.koremc.entity.aboveTopSolid
import org.koremc.entity.clipBlocks
import org.koremc.entity.grownBounds
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * The flocks mobs with `minecraft:flocking` keep, as Basalt ports BDS's
 * FlockingSystem: each tick, before the mobs think, every flocking mob
 * keeps or leaves its flock, and each leader takes its navigation's next
 * node as the flock's goal, takes in flocks it meets, hands its doings on
 * to its members, and works out each one's steer.
 */

private const val FLOOR_REACH = 20f
private const val SURFACE_GAP = 1.5f

private fun Mob.touches(b: FloatArray): Boolean {
    val o = mover.bounds()
    return (0..2).all { o[it + 3] > b[it] && o[it] < b[it + 3] }
}

private fun normalize(v: FloatArray): FloatArray {
    val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    return if (l < 1.0e-4f) FloatArray(3) else FloatArray(3) { v[it] / l }
}

private fun sub(a: FloatArray, b: FloatArray) = FloatArray(3) { a[it] - b[it] }
private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

/** Every flocking mob's flock, a tick, in the order of their IDs. */
internal fun FlatWorld.flockTick(random: Random) {
    for (mob in mobs.filter { it.traits.flocking != null }.sortedBy { it.id }) flockSystem(mob, random)
}

private fun FlatWorld.flockSystem(mob: Mob, random: Random) {
    val flocking = mob.traits.flocking ?: return
    val flock = mob.flock ?: Flock.of(flocking, random).also { mob.flock = it }
    if (!flock.joinable || mob.dead || flocking.inWater && !mob.mover.inWater) return
    keepFlock(mob, flocking)
    if (!flock.leader) return
    val node = mob.mover.nav.node()
    flock.hasGoal = node != null
    flock.goal = node?.let { floatArrayOf(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) } ?: FloatArray(3)
    mergeFlocks(mob, flocking)
    handOn(mob)
    steerFlock(mob, flocking)
}

/** A leader lets go of members gone out of reach; a member out of reach of its leader leaves; a flock of one breaks up. */
private fun FlatWorld.keepFlock(mob: Mob, flocking: Flocking) {
    val flock = mob.flock ?: return
    if (flock.leader) {
        val b = grownBounds(mob.mover, flocking.influenceRadius)
        val it = flock.members.iterator()
        while (it.hasNext()) {
            val id = it.next()
            val other = mobWith(id)
            val near = other?.touches(b) == true
            val leaves = id != mob.id && !near && other?.flock?.leader == false
            if (leaves) {
                other!!.flock!!.leader = false
                other.flock!!.inFlock = false
                handOn(other)
                other.flock!!.members.clear()
                it.remove()
            }
        }
    } else if (flock.inFlock) {
        val b = grownBounds(mob.mover, flocking.influenceRadius * 2f)
        val led = mobs.any { other -> other.identifier == mob.identifier && other.touches(b) && other.flock?.let { it.leader && mob.id in it.members } == true }
        if (!led) return leaveFlock(mob)
    }
    if (flock.inFlock) {
        if (flock.members.size == 1) leaveFlock(mob)
    } else {
        flock.members.clear()
    }
}

private fun FlatWorld.leaveFlock(mob: Mob) {
    val flock = mob.flock ?: return
    flock.leader = false
    flock.inFlock = false
    handOn(mob)
    flock.members.clear()
}

/** A leader's goal, place in a flock and move go to its members. */
private fun FlatWorld.handOn(mob: Mob) {
    val flock = mob.flock ?: return
    val moved = mob.mover.lastMove()
    flock.leaderMove = moved
    for (id in flock.members) {
        if (id == mob.id) continue
        val other = mobWith(id)?.flock ?: continue
        other.hasGoal = flock.hasGoal
        other.inFlock = flock.inFlock
        other.goal = flock.goal
        other.joinable = flock.joinable
        other.leaderMove = moved
    }
}

/** A leader takes in the flocks of leaders it meets, while they fit under its limit. */
private fun FlatWorld.mergeFlocks(mob: Mob, flocking: Flocking) {
    val b = grownBounds(mob.mover, flocking.influenceRadius)
    val own = mob.looks
    val leaders = mobs.filter { other ->
        other.identifier == mob.identifier && other.touches(b) && other.flock?.leader == true && (!flocking.matchVariants || other.looks == own)
    }.map { it.id }.sorted()
    for (id in leaders) {
        val flock = mob.flock ?: return
        val other = mobWith(id)?.flock ?: continue
        if (other.members.size + flock.members.size > flock.limit) continue
        val theirs = other.members.toList()
        for (member in theirs) mobWith(member)?.flock?.limit = flock.limit
        flock.members += theirs
        other.leader = false
        other.members.clear()
    }
}

/**
 * Joins a flock, as the follow-flock goal asks: a leader's near it that
 * has room, or else it leads a flock with the first free mob it's alike.
 */
internal fun FlatWorld.joinFlock(mob: Mob) {
    val flocking = mob.traits.flocking ?: return
    val flock = mob.flock ?: return
    if (flock.inFlock || flock.leader) return
    val b = grownBounds(mob.mover, flocking.influenceRadius)
    val own = mob.looks
    var partner: Mob? = null
    for (other in mobs.filter { it.identifier == mob.identifier && !it.baby && it.touches(b) }.sortedBy { it.id }) {
        val theirs = other.flock ?: continue
        val alike = !flocking.matchVariants || other.looks == own
        if (theirs.inFlock && theirs.leader && alike && theirs.limit >= theirs.members.size) {
            theirs.members += mob.id
            flock.leader = false
            flock.inFlock = true
            handOn(other)
            return
        }
        val free = !theirs.inFlock && !theirs.leader && theirs.joinable
        if (partner == null && free && alike && flock.limit >= flock.members.size) partner = other
    }
    val leader = partner ?: return
    val theirs = leader.flock ?: return
    theirs.members += mob.id
    theirs.members += leader.id
    theirs.inFlock = true
    theirs.limit = flock.limit
    theirs.leader = true
    flock.leader = false
    flock.inFlock = true
    handOn(leader)
}

/** Each member's steer, from the leader's move, the goal, its distance from the others and the middle, the blocks round it, and the surface. */
private fun FlatWorld.steerFlock(leader: Mob, flocking: Flocking) {
    val flock = leader.flock ?: return
    val members = flock.members.toList()
    fun position(id: Long) = if (id == leader.id) leader.mover.position else mobWith(id)?.mover?.position
    var centre = FloatArray(3)
    if (flocking.useCentreOfMass) {
        var count = members.size.toFloat()
        for (id in members) {
            val at = position(id)
            if (at == null) count -= 1f else for (i in 0..2) centre[i] += at[i]
        }
        if (count > 0f) centre = FloatArray(3) { centre[it] / count }
    } else {
        centre = leader.mover.position.copyOf()
    }
    flock.centre = centre
    for (id in members) {
        val at = position(id)?.copyOf() ?: continue
        var apart = FloatArray(3)
        for (other in members) {
            if (other == id) continue
            val there = position(other) ?: continue
            val d = sub(at, there)
            if (flocking.separationThreshold * flocking.separationThreshold > dot(d, d)) apart = FloatArray(3) { apart[it] + d[it] }
        }
        apart = normalize(apart)
        val steered = if (id == leader.id) leader else mobWith(id) ?: continue
        val theirs = steered.traits.flocking ?: continue
        val theirFlock = steered.flock ?: continue
        val ownMove = steered.mover.lastMove()
        val goal = if (flock.hasGoal) sub(flock.goal, at).also { flock.goal = it }.let(::normalize) else flock.goal
        val toCentre = sqrt(dot(sub(at, centre), sub(at, centre)))
        val (cohesion, far) = if (toCentre <= flocking.innerCohesionThreshold) FloatArray(3) to false else normalize(sub(centre, at)) to (toCentre > flocking.cohesionThreshold)
        val avoid = flockAvoid(at, steered.mover.inWater, flocking.blockDistance)
        val align = sub(flock.leaderMove, ownMove)
        val breach = if (flocking.inWater) flockBreach(leader, at, flocking) else 0f
        val total = FloatArray(3) { i ->
            val push = if (i == 1) breach else 0f
            align[i] + (goal[i] * flocking.goalWeight + (push + apart[i] * theirs.separationWeight + cohesion[i] * theirs.cohesionWeight)) + avoid[i] * flocking.blockWeight
        }
        theirFlock.far = far
        theirFlock.steer = normalize(total)
    }
}

/** The way away from the solid blocks round a member, and in water the air, that a line out to them meets. */
private fun FlatWorld.flockAvoid(at: FloatArray, inWater: Boolean, distance: Float): FloatArray {
    val sum = FloatArray(3)
    val start = (-distance).toInt().toFloat()
    var x = start
    while (distance >= x) {
        var y = start
        while (distance >= y) {
            var z = start
            while (distance >= z) {
                val cell = floatArrayOf(x + at[0], y + at[1], z + at[2])
                val block = mobTerrain.block(floor(cell[0]).toInt(), floor(cell[1]).toInt(), floor(cell[2]).toInt())
                if (block != null) {
                    val blocks = block.solid && block.fluid == null
                    val air = block.isAir && mobTerrain.fluid(floor(cell[0]).toInt(), floor(cell[1]).toInt(), floor(cell[2]).toInt()) == null
                    if (blocks || inWater && air) {
                        val n = normalize(sub(at, cell))
                        // As BDS has it, the line runs out from the world's origin.
                        if (clipBlocks(mobTerrain, at, FloatArray(3) { n[it] * -distance }) != null) for (i in 0..2) sum[i] += n[i]
                    }
                }
                z += 1f
            }
            y += 1f
        }
        x += 1f
    }
    return sum
}

/** A push down by `breach_influence` for a member near the surface over the leader's water. */
private fun FlatWorld.flockBreach(leader: Mob, at: FloatArray, flocking: Flocking): Float {
    val p = leader.mover.position
    val (x, y, z) = Triple(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())
    val floorY = aboveTopSolid(mobTerrain, x, y, z)
    val ceiling = mobTerrain.top
    var top = floorY.toFloat()
    if (y < ceiling) {
        while (true) {
            val tested = top.toInt()
            if (mobTerrain.block(x, tested, z)?.fluid != Fluid.WATER) {
                top -= 1f
                break
            }
            top += 1f
            if (tested >= ceiling) break
        }
    }
    val floorF = floorY.toFloat()
    val lowest = maxOf(p[1] - flocking.maxHeight, floorF - FLOOR_REACH)
    val low = if (lowest > floorF) lowest else floorF + 0.5f
    if (low <= top - SURFACE_GAP && mobTerrain.block(floor(at[0]).toInt(), floor(at[1] + 1f).toInt(), floor(at[2]).toInt())?.fluid == Fluid.WATER) return 0f
    return -flocking.breachInfluence
}
