package org.koremc.world

import org.koremc.entity.LeashPreset
import org.koremc.entity.Seen
import org.koremc.entity.moveTo
import org.koremc.entity.moveToMob
import org.koremc.entity.stopNav
import kotlin.math.sqrt
import kotlin.random.Random

/** The lead, as an item. */
const val LEAD = "minecraft:lead"

/** How fast a mob walks after whoever holds its lead, how hard the lead pulls it past its hard distance, and how often it looks again for the way. */
private const val LEAD_SPEED = 1f
private const val PULL = 0.2f
private const val REPATH_EVERY = 10

/**
 * How near a caravan's llama follows the one ahead, how far across and up
 * it looks for one to join, the nearest it joins one, how far back it
 * hurries, how much faster and for how long, and how often it looks.
 */
private const val CARAVAN_FOLLOW = 2f
private const val CARAVAN_SEARCH = 9f
private const val CARAVAN_HEIGHT = 4f
private const val CARAVAN_NEAREST = 2f
private const val CARAVAN_CATCH_UP = 26f
private const val CARAVAN_SPEED_UP = 1.2f
private const val CARAVAN_FASTEST = 1.5f
private const val CARAVAN_CATCH_UP_TICKS = 40
private const val CARAVAN_EVERY = 20

/** How high a knot sits on its fence post, in from the bottom of the block. */
private const val KNOT_HEIGHT = 0.25f

/** Whether a block takes a lead tied to it: a fence, though not a gate. */
fun takesLead(name: String) = name.endsWith("_fence") && !name.endsWith("_gate")

/** Where a knot on the fence at [pos] sits. */
fun knotAt(pos: BlockPos) = Vec3(pos.x + 0.5f, pos.y + KNOT_HEIGHT, pos.z + 0.5f)

/** Drops a lead at [at], as a lead let go of does. */
internal fun FlatWorld.dropLead(at: Vec3, items: org.koremc.registry.ItemStacks, random: Random) {
    val lead = items.of(LEAD) ?: return
    spawnItem(lead, at, Vec3(random.nextFloat() * 0.2f - 0.1f, 0.2f, random.nextFloat() * 0.2f - 0.1f), pickupDelay = 10)
}

/** The knot on the fence at [pos], tying one there if there's none: its entity ID. */
fun FlatWorld.knotOn(pos: BlockPos): Long = knots.entries.firstOrNull { it.value == pos }?.key ?: newEntityId().also { knots[it] = pos }

/** The mobs whose leads are held by [holder], a player, knot or mob. */
fun FlatWorld.leashedTo(holder: Long): List<Mob> = mobs.filter { !it.dead && it.leashHolder == holder }

/**
 * The knot [id] going, as it does when hit or its fence breaks: the mobs
 * tied to it are let go, each dropping its lead.
 */
fun FlatWorld.breakKnot(id: Long, items: org.koremc.registry.ItemStacks, random: Random) {
    knots.remove(id) ?: return
    for (mob in leashedTo(id)) {
        mob.leashHolder = null
        dropLead(mob.position, items, random)
    }
}

/**
 * The leads on mobs, a tick, after Basalt's and the game's: a led mob
 * walks after whoever holds its lead past its soft distance, is pulled past
 * its hard distance, and the lead breaks, dropping, past its max, or when
 * its holder's gone: a player who died or left, a knot whose fence broke.
 * Knots no lead's tied to go. Llamas follow a led llama, or one following
 * one, in a caravan, as their files' `follow_caravan` has it.
 */
internal fun FlatWorld.tickLeads(players: List<Seen>, minds: Minds, items: org.koremc.registry.ItemStacks, random: Random) {
    for ((id, pos) in knots.toList()) if (stateAt(pos)?.name?.let(::takesLead) != true) breakKnot(id, items, random)
    for (mob in mobs.filter { !it.dead }) {
        mob.pendingKnot?.let { at ->
            // It waits for its fence's chunk.
            val state = stateAt(at) ?: return@let
            mob.pendingKnot = null
            if (takesLead(state.name)) mob.leashHolder = knotOn(at)
        }
        mob.tiedAt = mob.leashHolder?.let { knots[it] }
        followCaravan(mob, minds)
        // A lead saved held by a player goes back to them as they're in the world again.
        mob.leashOwner?.takeIf { mob.leashHolder == null }?.let { owner -> players.firstOrNull { it.uuid == owner }?.let { mob.leashHolder = it.id } }
        val holder = mob.leashHolder ?: continue
        val player = players.firstOrNull { it.id == holder }
        mob.leashOwner = player?.uuid?.takeIf { it.isNotEmpty() } ?: mob.leashOwner?.takeIf { mob.leashHolder != null && knots[holder] == null && mobWith(holder) == null }
        // One whose holder's left keeps its lead for when they're back.
        if (player == null && mob.leashOwner != null && mob.leashHolder == holder) continue
        val at = player?.let { Vec3(it.feet[0], it.feet[1], it.feet[2]) }
            ?: knots[holder]?.let(::knotAt)
            ?: mobWith(holder)?.takeIf { !it.dead }?.position
        val preset = mob.traits.leashable?.presets?.firstOrNull { it.filter == null } ?: LeashPreset()
        val d = at?.distanceTo(mob.position)
        if (at == null || d == null || d > preset.max) {
            mob.leashHolder = null
            dropLead(mob.position, items, random)
            continue
        }
        if (mob.sitting) continue
        if (d > preset.soft && (mob.mover.nav.done || (mobTicks + mob.id) % REPATH_EVERY == 0L)) {
            mob.mover.moveToMob(minds.finder, minds.terrain, floatArrayOf(at.x, at.y, at.z), LEAD_SPEED)
        }
        if (d > preset.hard) {
            val v = mob.mover.velocity
            val dx = (at.x - mob.position.x) / d
            val dy = (at.y - mob.position.y) / d
            val dz = (at.z - mob.position.z) / d
            v[0] += kotlin.math.abs(dx) * dx * PULL
            v[1] += kotlin.math.abs(dy) * dy * PULL
            v[2] += kotlin.math.abs(dz) * dz * PULL
        }
    }
    val held = mobs.mapNotNullTo(HashSet()) { if (it.dead) null else it.leashHolder }
    knots.keys.retainAll(held)
}

/**
 * `behavior.follow_caravan`, after Basalt's port of the game's: a llama no
 * lead's on joins the back of a caravan whose front is led, the nearest
 * llama within nine blocks across and four up or down that's led or in
 * one, with nobody behind it, and at least two blocks off. It walks after
 * the one ahead, to two blocks behind it, at its file's speed, faster for
 * a while when it's fallen more than 26 blocks back, and nothing pulls it:
 * it's let go if it can't keep up, or the one ahead leaves the caravan.
 */
private fun FlatWorld.followCaravan(mob: Mob, minds: Minds) {
    val caravan = mob.traits.behaviors.firstOrNull { it.name == "follow_caravan" } ?: return
    val settings = caravan.settings as? kotlinx.serialization.json.JsonObject
    fun number(key: String, fallback: Float) = (settings?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content?.toFloatOrNull() ?: fallback
    val count = number("entity_count", 1f).toInt()
    val speed = number("speed_multiplier", 1f)
    if (mob.leashHolder != null || count <= 1) {
        mob.caravanHead = null
        return
    }
    val head = mob.caravanHead?.let(::mobWith)?.takeIf { !it.dead && (it.leashHolder != null || ledAhead(it, count)) }
    if (head == null) {
        if (mob.caravanHead != null) {
            mob.caravanHead = null
            mob.caravanSpeed = 0f
            mob.mover.stopNav()
        }
        if ((mobTicks + mob.id) % CARAVAN_EVERY != 0L) return
        val followed = mobs.mapNotNullTo(HashSet()) { it.caravanHead }
        val near = mobs.filter { other ->
            other !== mob && !other.dead && other.kind == mob.kind && other.id !in followed &&
                kotlin.math.abs(other.position.x - mob.position.x) <= CARAVAN_SEARCH + mob.width &&
                kotlin.math.abs(other.position.z - mob.position.z) <= CARAVAN_SEARCH + mob.width &&
                kotlin.math.abs(other.position.y - mob.position.y) <= CARAVAN_HEIGHT + mob.height
        }
        val lead = near.filter { it.caravanHead != null }.minByOrNull { it.position.distanceTo(mob.position) }
            ?: near.filter { it.leashHolder != null }.minByOrNull { it.position.distanceTo(mob.position) } ?: return
        if (lead.position.distanceTo(mob.position) < CARAVAN_NEAREST || lead.leashHolder == null && !ledAhead(lead, count) || chainHas(lead, mob.id)) return
        mob.caravanHead = lead.id
        mob.caravanSpeed = speed
        return
    }
    val d = head.position.distanceTo(mob.position)
    if (d > CARAVAN_CATCH_UP) {
        if (mob.caravanSpeed <= speed * CARAVAN_FASTEST) {
            mob.caravanSpeed *= CARAVAN_SPEED_UP
            mob.caravanCatchUp = CARAVAN_CATCH_UP_TICKS
        } else if (mob.caravanCatchUp == 0) {
            mob.caravanHead = null
            mob.caravanSpeed = 0f
            mob.mover.stopNav()
            return
        }
    }
    if (mob.caravanCatchUp > 0) mob.caravanCatchUp--
    if (d <= CARAVAN_FOLLOW) {
        mob.mover.stopNav()
        return
    }
    if (!mob.mover.nav.done && (mobTicks + mob.id) % REPATH_EVERY != 0L) return
    val k = d - CARAVAN_FOLLOW
    val to = floatArrayOf(
        mob.position.x + (head.position.x - mob.position.x) / d * k,
        mob.position.y + (head.position.y - mob.position.y) / d * k,
        mob.position.z + (head.position.z - mob.position.z) / d * k,
    )
    mob.mover.moveTo(minds.finder, minds.terrain, to, maxOf(speed, mob.caravanSpeed))
}

/** Whether a led llama is ahead of [from] in its caravan, within [count] of it. */
private fun FlatWorld.ledAhead(from: Mob, count: Int): Boolean {
    var next = from.caravanHead
    var i = 0
    while (true) {
        if (++i >= count - 1) return false
        val head = next?.let(::mobWith) ?: return false
        if (head.leashHolder != null) return true
        next = head.caravanHead
    }
}

/** How many llamas lead up to [mob] in its caravan, itself included. */
private fun FlatWorld.chainLength(mob: Mob): Int {
    var length = 1
    var at = mob
    while (true) {
        at = at.caravanHead?.let(::mobWith) ?: return length
        if (++length > 64) return length
    }
}

/** Whether [id] is ahead of [mob] in its caravan. */
private fun FlatWorld.chainHas(mob: Mob, id: Long): Boolean {
    var at = mob
    repeat(64) {
        if (at.id == id) return true
        at = at.caravanHead?.let(::mobWith) ?: return false
    }
    return false
}

/** The middle of something [height] tall standing at [feet], where a lead's sounds come from. */
fun middleOf(feet: Vec3, height: Float) = Vec3(feet.x, feet.y + height / 2, feet.z)

/** The distance between two points. */
private fun Vec3.distanceTo(o: Vec3): Float {
    val dx = x - o.x
    val dy = y - o.y
    val dz = z - o.z
    return sqrt(dx * dx + dy * dy + dz * dz)
}
