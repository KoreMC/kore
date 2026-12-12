package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.max

/**
 * Tamed mobs' goals and the cat's and ocelot's, ported from Basalt's
 * pet.rs and cat.rs: sitting, keeping by the owner and on their side,
 * begging, the ocelot's stalk and pounce, and a tame cat sitting on a
 * chest, a lit furnace or a bed.
 */

/** The actor flag begging shows, and the sneaking and sprinting an ocelot's stalk shows. */
const val INTERESTED_FLAG = 26
private const val SNEAKING_FLAG = 1
private const val SPRINTING_FLAG = 3

/** The yaw a following pet turns its head by a tick. */
private const val FOLLOW_LOOK_YAW = 10f

/** A following pet this far (squared) behind teleports. */
private const val TELEPORT2 = 144f
private const val FOLLOW_REPATH = 10

/** The target goals' must_see_forget_duration, which the owner goals keep (3 s). */
private const val FORGET = 60

/** Where its owner is now, while they're a player here. */
internal fun GoalMob.ownerSeen(cx: GoalContext): Seen? = owner?.let { id -> cx.world.players.firstOrNull { it.id == id } }

private fun lookPoint(seen: Seen) = floatArrayOf(seen.feet[0], seen.feet[1] + seen.eyeHeight, seen.feet[2])

/**
 * BDS's teleport spot search, as Basalt has it: the blocks [ring] to
 * [ring] + 1 out from the owner on their feet's level, with ground under
 * them and room for two blocks, taken shuffled and jittered by up to 0.05.
 */
internal fun teleportSpot(cx: GoalContext, owner: Seen, ring: Int): FloatArray? {
    val cx0 = floorOf(owner.feet[0])
    val cz0 = floorOf(owner.feet[2])
    val feet = floorOf(owner.feet[1])
    val outer = ring + 1
    val spots = ArrayList<FloatArray>()
    fun open(b: BlockFacts?) = b != null && !b.solid && b.fluid == null
    for (x in -outer..outer) {
        val outX = x < -ring || x > ring
        for (z in -outer..outer) {
            if (!outX && z in -ring..ring) continue
            val (bx, bz) = cx0 + x to cz0 + z
            val ground = cx.terrain.block(bx, feet - 1, bz)?.solid == true
            if (!ground || !open(cx.terrain.block(bx, feet, bz)) || !open(cx.terrain.block(bx, feet + 1, bz))) continue
            spots += floatArrayOf(bx + 0.5f, feet.toFloat(), bz + 0.5f)
        }
    }
    if (spots.isEmpty()) return null
    for (i in 1 until spots.size) {
        val j = cx.random.nextInt(i + 1)
        val t = spots[i]
        spots[i] = spots[j]
        spots[j] = t
    }
    val spot = spots[0]
    val jx = cx.random.nextFloat() * 0.1f - 0.05f
    val jz = cx.random.nextFloat() * 0.1f - 0.05f
    return floatArrayOf(spot[0] + jx, spot[1], spot[2] + jz)
}

/** `behavior.stay_while_sitting`: a sitting mob stops and keeps still. */
class SitGoal : Goal(MOVE or JUMP) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.sitting
    override fun start(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()
}

/**
 * `behavior.follow_owner`: a pet walks after its owner once they're
 * `start_distance` off, until within `stop_distance`, and teleports 3 to 4
 * blocks from them when it falls 12 behind. While it follows, its path may
 * go through water and not through portals.
 */
class FollowOwnerGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val startDistance = v.at("start_distance").float(10f)
    private val stopDistance = v.at("stop_distance").float(2f)
    private val maxDistance = v.at("max_distance").float(60f)
    private val canTeleport = v.at("can_teleport").boolean(true)
    private var owner: Long? = null
    private var repath = 0
    private var saved = 0

    private fun owner(cx: GoalContext) = owner?.let { id -> cx.world.players.firstOrNull { it.id == id && it.visible } }

    /** A teleporting pet always may; else the owner is within `max_distance` with a path. */
    private fun reachable(mob: GoalMob, cx: GoalContext, owner: Seen): Boolean {
        if (canTeleport) return true
        return dist2(mob.mover.position, owner.feet) <= maxDistance * maxDistance && mob.mover.pathEndTo(cx.finder, owner.feet) != null
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val owner = mob.ownerSeen(cx) ?: return false
        val near = startDistance * startDistance > dist2(mob.mover.position, owner.feet)
        if (!owner.visible || mob.sitting || near) return false
        if (!reachable(mob, cx, owner)) return false
        this.owner = owner.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.sitting) return false
        val owner = owner(cx) ?: return false
        if (stopDistance * stopDistance >= dist2(mob.mover.position, owner.feet)) return false
        return !mob.mover.nav.done && reachable(mob, cx, owner)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        repath = 0
        val nav = mob.mover.nav
        saved = nav.flags and (PathFlags.AVOID_WATER or PathFlags.AVOID_PORTALS)
        nav.flags = nav.flags and PathFlags.AVOID_WATER.inv() or PathFlags.AVOID_PORTALS
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        owner = null
        mob.mover.stopNav()
        val nav = mob.mover.nav
        nav.flags = nav.flags and (PathFlags.AVOID_WATER or PathFlags.AVOID_PORTALS).inv() or saved
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val owner = owner(cx) ?: return
        mob.mover.lookAt(lookPoint(owner), FOLLOW_LOOK_YAW, MAX_HEAD_PITCH)
        if (mob.sitting || mob.riding) return
        repath--
        if (repath + 1 > 0) return
        repath = FOLLOW_REPATH
        if (mob.mover.moveToMob(cx.finder, cx.terrain, owner.feet, speed)) return
        if (canTeleport && !mob.onLead && dist2(mob.mover.position, owner.feet) >= TELEPORT2) {
            val to = teleportSpot(cx, owner, RING) ?: return
            mob.teleport(to)
            mob.mover.stopNav()
            if (dist2(mob.mover.position, owner.feet) > stopDistance * stopDistance) mob.mover.moveToMob(cx.finder, cx.terrain, owner.feet, speed)
        }
    }

    private companion object {
        const val RING = 3
    }
}

/**
 * `behavior.teleport_to_owner`: once a cooldown, when its filters pass, a
 * free pet jumps to a spot 1 to 2 blocks from its owner. It runs for one tick.
 */
class TeleportToOwnerGoal(v: JsonElement?) : Goal(MOVE) {
    private val filters = Filter.of(v.at("filters"))
    private val cooldown = v.at("cooldown").int(20)
    private var next = 0L
    private var to = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.world.tick < next) return false
        next = cx.world.tick + maxOf(cooldown, 0)
        val owner = mob.ownerSeen(cx) ?: return false
        if (mob.onLead || mob.sitting || mob.riding) return false
        if (filters != null && !mob.passesAlone(filters)) return false
        to = teleportSpot(cx, owner, 1) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = false

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.teleport(to)
        mob.mover.stopNav()
    }
}

/**
 * `behavior.owner_hurt_by_target` and `behavior.owner_hurt_target`: a
 * tamed pet with no target, not sitting, goes after the mob that last
 * hurt its owner, or the one its owner last hit, once a hit and never a
 * creeper.
 */
class OwnerTargetGoal(private val hits: Boolean) : Goal(0) {
    override val isTarget get() = true
    private var candidate: Long? = null
    private var stamp = 0
    private val unseen = IntArray(1)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val hasTarget = mob.brain.target?.let(cx.world::find) != null
        if (!mob.tamed || hasTarget || mob.sitting) return false
        val owner = mob.ownerSeen(cx) ?: return false
        val id = if (hits) {
            if (owner.hits == stamp) return false
            owner.hurtMob
        } else owner.hurtBy
        val seen = id?.let(cx.world::find) ?: return false
        if (hits && cx.world.kin(seen.id)?.kind == "minecraft:creeper") return false
        if (!canAttack(mob, seen)) return false
        candidate = seen.id
        if (hits) stamp = owner.hits
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.brain.target?.let(cx.world::find) == null) return false
        return keepTarget(mob, cx, false, FORGET, unseen)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        candidate?.let(cx.world::find)?.let { mob.brain.target = it.id }
        unseen[0] = 0
    }
}

/** Whether a mob may attack [seen]: there, alive, not itself, and not its owner. */
internal fun canAttack(mob: GoalMob, seen: Seen) = targetable(seen) && seen.id != mob.id && seen.health > 0f && mob.owner != seen.id

/**
 * Basalt's keep: the target alive, targetable, within its follow range,
 * and, if it must be seen, not out of sight for [forget] ticks; a target
 * that fails is dropped. [unseen] counts the ticks out of sight.
 */
internal fun keepTarget(mob: GoalMob, cx: GoalContext, mustSee: Boolean, forget: Int, unseen: IntArray): Boolean {
    val fit = run {
        val target = mob.brain.target?.let(cx.world::find) ?: return@run false
        if (!targetable(target)) return@run false
        val range = mob.traits.followRange
        if (dist2(mob.mover.position, target.feet) > range * range) return@run false
        if (mustSee) {
            if (mob.canSee(cx, target)) unseen[0] = 0 else if (++unseen[0] >= forget) return@run false
        }
        true
    }
    if (!fit) mob.brain.target = null
    return fit
}

/**
 * `behavior.beg`: the mob stares, interested, at the nearest player within
 * `look_distance` holding one of its items, for `look_time`.
 */
class BegGoal(v: JsonElement?) : Goal(0) {
    private val items = v.at("items").objects().mapNotNull { it["name"].text }.map { itemName(it) } +
        (v.at("items") as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.text }?.map { itemName(it) }.orEmpty()
    private val lookDistance = v.at("look_distance").float(8f)
    private val lookTime = v.at("look_time").range(2f to 4f).let { (low, high) -> (low * 20).toInt() to (high * 20).toInt() }
    private var player: Long? = null
    private var timer = 0

    private fun wants(seen: Seen) = seen.held in items
    private fun player(cx: GoalContext) = player?.let { id -> cx.world.players.firstOrNull { it.id == id } }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val d = lookDistance
        val r2 = if (d < 0f) Float.MAX_VALUE else d * d
        var best = Float.MAX_VALUE
        var near: Seen? = null
        for (seen in cx.world.players) {
            if (!seen.visible) continue
            val d2 = dist2(seen.feet, mob.mover.position)
            if (r2 > d2 && best > d2) {
                best = d2
                near = seen
            }
        }
        val found = near?.takeIf(::wants) ?: return false
        player = found.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = player(cx)?.takeIf { it.visible && it.health > 0f } ?: return false
        return dist2(mob.mover.position, seen.feet) <= lookDistance * lookDistance && timer > 0 && wants(seen)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(INTERESTED_FLAG, true)
        val (low, high) = lookTime
        timer = if (high > low) low + cx.random.nextInt(high - low) else low
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(INTERESTED_FLAG, false)
        player = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = player(cx)?.takeIf { it.health > 0f } ?: return
        mob.mover.lookAt(seen.eye, LOOK_YAW, MAX_HEAD_PITCH)
        timer--
    }

    private companion object {
        const val LOOK_YAW = 10f
    }
}

/**
 * `behavior.ocelotattack`: it sneaks up on its target, sprints the last
 * stretch and hits. The ranges widen or narrow by half a block while it
 * waits, sprints or sneaks.
 */
class OcelotAttackGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val cooldown = v.at("cooldown_time").seconds(1f)
    private val pitch = v.at("x_max_rotation").float(30f)
    private val yaw = v.at("y_max_head_rotation").float(30f)
    private val maxDistance = v.at("max_distance").float(15f)
    private val sneakRange = v.at("max_sneak_range").float(15f)
    private val sprintRange = v.at("max_sprint_range").float(4f)
    private val reach = v.at("reach_multiplier").float(2f)
    private val sneakSpeed = v.at("sneak_speed_multiplier").float(0.6f)
    private val sprintSpeed = v.at("sprint_speed_multiplier").float(1.33f)
    private val walkSpeed = v.at("walk_speed_multiplier").float(0.8f)
    private var timer = 0

    private fun target(mob: GoalMob, cx: GoalContext) = mob.brain.target?.let(cx.world::find)

    override fun canUse(mob: GoalMob, cx: GoalContext) = target(mob, cx) != null

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val target = target(mob, cx)?.takeIf { it.health > 0f } ?: return false
        return dist2(mob.mover.position, target.feet) <= maxDistance * maxDistance
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        mob.brain.setFlag(SNEAKING_FLAG, false)
        mob.brain.setFlag(SPRINTING_FLAG, false)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val target = target(mob, cx) ?: return
        mob.mover.lookAt(lookPoint(target), yaw, pitch)
        val p = mob.mover.position
        val dx = p[0] - target.feet[0]
        val dy = p[1] - target.feet[1]
        val dz = p[2] - target.feet[2]
        val d2 = dz * dz + (dx * dx + dy * dy)
        val reach = mob.mover.width * reach
        val (r, sneak, sprint) = when {
            timer > 0 -> Triple(reach + PAD, sneakRange + PAD, sprintRange + PAD)
            mob.brain.flag(SPRINTING_FLAG) -> Triple(reach - PAD, sneakRange + PAD, sprintRange + PAD)
            mob.brain.flag(SNEAKING_FLAG) -> Triple(reach - PAD, sneakRange + PAD, sprintRange - PAD)
            else -> Triple(reach, sneakRange, sprintRange)
        }
        val (speed, sneaking, sprinting) = when {
            r * r > d2 -> Triple(walkSpeed, false, false)
            sprint * sprint > d2 -> Triple(sprintSpeed, false, true)
            sneak * sneak > d2 -> Triple(sneakSpeed, true, false)
            else -> Triple(walkSpeed, false, false)
        }
        mob.brain.setFlag(SNEAKING_FLAG, sneaking)
        mob.brain.setFlag(SPRINTING_FLAG, sprinting)
        mob.mover.moveToMob(cx.finder, cx.terrain, target.feet, speed)
        timer = max(timer, 1) - 1
        if (d2 > reach * reach || timer != 0) return
        timer = cooldown
        cx.acts += GoalAct.Melee(target.id)
    }

    private companion object {
        const val PAD = 0.5f
    }
}

/**
 * `behavior.ocelot_sit_on_block`: a tame cat walks to a chest no one has
 * open, a lit furnace or a bed's foot, with air above, and sits on it, put
 * in the middle of the block's top.
 */
class OcelotSitOnBlockGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0.5f))
    private val range = v.at("search_range").int(0)
    private val height = v.at("search_height").int(1)
    private val count = v.at("search_count").int(10)

    private fun valid(cx: GoalContext, at: IntArray): Boolean {
        if (cx.terrain.block(at[0], at[1] + 1, at[2])?.name != AIR) return false
        val block = cx.terrain.block(at[0], at[1], at[2]) ?: return false
        return when (block.name) {
            "minecraft:chest" -> !cx.terrain.chestOpen(at[0], at[1], at[2])
            "minecraft:lit_furnace" -> true
            "minecraft:bed" -> block.properties["head_piece_bit"].let { it != true && it != 1.toByte() && it != 1 && it != "true" }
            else -> false
        }
    }

    /** The path check aims at the top of the block's collision. */
    private fun reachable(mob: GoalMob, cx: GoalContext, at: IntArray): Boolean {
        val top = cx.terrain.block(at[0], at[1], at[2])?.shape?.maxOfOrNull { it[4] } ?: 0f
        base.offset = floatArrayOf(0f, top, 0f)
        return base.reachable(mob, cx, at)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.tamed || mob.sitting || !base.canStart(cx)) return false
        return if (count > 0) base.findRandom(mob, cx, range, height, count, { valid(cx, it) }) { reachable(mob, cx, it) }
        else base.findBlock(mob, cx, range, height, { valid(cx, it) }) { reachable(mob, cx, it) }
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = base.keep(mob, valid(cx, base.targetBlock()))

    override fun start(mob: GoalMob, cx: GoalContext) = base.begin(mob, cx)

    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx)
        if (!base.reached) return
        mob.sit(true)
        val t = base.targetBlock()
        mob.teleport(floatArrayOf(t[0] + 0.5f, t[1] + 1f, t[2] + 0.5f))
    }
}

/**
 * `minecraft:behavior.trade_with_player`: a trader stands still while a
 * player has its window open, when its filters pass, as on the ground and
 * out of the water.
 */
class TradeWithPlayerGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val filters = Filter.of(v.at("filters"))

    private fun trading(mob: GoalMob) = mob.tradingWith != null && (filters == null || mob.passesAlone(filters))

    override fun canUse(mob: GoalMob, cx: GoalContext) = trading(mob)
    override fun canContinue(mob: GoalMob, cx: GoalContext) = trading(mob)
    override fun start(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()
}

/** `minecraft:behavior.look_at_trading_player`: a trader looks at the player who has its window open. */
class LookAtTradingPlayerGoal : Goal(LOOK) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.tradingWith?.let { cx.world.find(it) } != null
    override fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        mob.tradingWith?.let { cx.world.find(it) }?.let { mob.mover.lookAt(it.eye, LOOK_YAW, MAX_HEAD_PITCH) }
    }

    private companion object {
        const val LOOK_YAW = 10f
    }
}
