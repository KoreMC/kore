package org.koremc.entity

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The fox's goals, and the item goals it shares with other mobs, ported
 * from Basalt's fox.rs and items.rs: napping, finding cover, stalking and
 * pouncing, eating what it carries, defending who it trusts, and picking
 * up and putting on what it finds.
 */

const val SLEEPING_FLAG = 76
const val EATING_FLAG = 63
private const val STUNNED_FLAG = 83
private const val STALKING_FLAG = 91

/** The box around [mob] grown by [x] across and [y] up and down. */
private fun grown(mob: GoalMob, x: Float, y: Float): FloatArray {
    val b = mob.mover.bounds()
    return floatArrayOf(b[0] - x, b[1] - y, b[2] - x, b[3] + x, b[4] + y, b[5] + x)
}

private fun touches(a: FloatArray, b: FloatArray) = (0 until 3).all { a[it] < b[it + 3] && a[it + 3] > b[it] }

private fun Seen.bounds(): FloatArray {
    val h = width / 2f
    return floatArrayOf(feet[0] - h, feet[1], feet[2] - h, feet[0] + h, feet[1] + height, feet[2] + h)
}

/**
 * `behavior.nap`: the fox sleeps while `can_nap_filters` pass, it isn't in
 * a solid block and no mob but its `wake_mob_exceptions` comes within the
 * detect box, looked at every 20 ticks. BDS makes its cooldown range
 * unusable, so there's no cooldown.
 */
class NapGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val detectDist = v.at("mob_detect_dist").float(6f)
    private val detectHeight = v.at("mob_detect_height").float(6f)
    private val canNap = Filter.of(v.at("can_nap_filters"))
    private val exceptions = Filter.of(v.at("wake_mob_exceptions"))
    private var detect = 0L

    /** Someone in the box who isn't a creative player or one of the exceptions: a spectator wakes it too. */
    internal fun woken(mob: GoalMob, cx: GoalContext): Boolean {
        val area = grown(mob, detectDist, detectHeight)
        val players = cx.world.players.filter { (it.visible || it.spectator) && !it.creative && touches(it.bounds(), area) }
        val mobs = cx.world.kin.filter { it.id != mob.id && it.alive }.map { it.seen() }.filter { touches(it.bounds(), area) }
        return (players + mobs).any { exceptions == null || !mob.passesWith(exceptions, it) }
    }

    /** `can_nap_filters`, with its target as the other. */
    private fun filters(mob: GoalMob, cx: GoalContext): Boolean {
        val filter = canNap ?: return true
        val target = mob.brain.target?.let(cx.world::find)
        return if (target != null) mob.passesWith(filter, target) else mob.passesAlone(filter)
    }

    private fun inSolid(mob: GoalMob, cx: GoalContext): Boolean {
        val p = mob.mover.position
        return cx.terrain.block(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))?.solid == true
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = filters(mob, cx) && !woken(mob, cx) && !inSolid(mob, cx)

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.world.tick > detect) {
            detect = cx.world.tick + DETECT_EVERY
            if (woken(mob, cx)) return false
        }
        return filters(mob, cx) && !inSolid(mob, cx)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        mob.mover.velocity.fill(0f)
        mob.brain.setFlag(SLEEPING_FLAG, true)
        detect = cx.world.tick + DETECT_EVERY
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.setFlag(SLEEPING_FLAG, false)
        mob.mover.velocity.fill(0f)
    }

    private companion object {
        const val DETECT_EVERY = 20L
    }
}

/**
 * `behavior.find_cover`: a mob standing under the open sky walks to the
 * first of ten random spots under cover that it would rather not be at,
 * then rests `cooldown_time`.
 */
class FindCoverGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val cooldown = v.at("cooldown_time").seconds(0f).toLong()
    private var ready = 0L
    private var at = FloatArray(3)

    /** At or over the heightmap: the open sky above it, or over the build limit. */
    private fun open(cx: GoalContext, x: Int, y: Int, z: Int) = y >= cx.terrain.top || y >= cx.terrain.bottom && cx.terrain.seesSky(x, y, z)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.world.tick < ready) return false
        val p = mob.mover.position
        if (!open(cx, floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))) return false
        repeat(TRIES) {
            val z = floor(cx.random.nextInt(SPREAD) + p[2] - OFFSET_H).toInt()
            val y = cx.random.nextInt(HEIGHT)
            val x = floor(cx.random.nextInt(SPREAD) + p[0] - OFFSET_H).toInt()
            val yy = floor(y + p[1] - OFFSET_V).toInt()
            if (!open(cx, x, yy, z) && mob.walkTargetValue(cx, x, yy, z) < 0f) {
                at = floatArrayOf(x.toFloat(), yy.toFloat(), z.toFloat())
                return true
            }
        }
        return false
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, at, speed)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        ready = cx.world.tick + cooldown
    }

    private companion object {
        const val TRIES = 10
        const val SPREAD = 20
        const val HEIGHT = 6
        const val OFFSET_H = 10f
        const val OFFSET_V = 3f
    }
}

/** Mob::lookAt: the body turned towards a point by at most [yaw] and [pitch] degrees. */
private fun face(mob: GoalMob, at: FloatArray, yaw: Float, pitch: Float) {
    val m = mob.mover
    val eye = m.eye()
    val dx = at[0] - m.position[0]
    val dy = at[1] - eye[1]
    val dz = at[2] - m.position[2]
    val flat = sqrt(dx * dx + dz * dz)
    val wantYaw = Math.toDegrees(atan2(dz, dx).toDouble()).toFloat() - 90f
    val wantPitch = -Math.toDegrees(atan2(dy, flat).toDouble()).toFloat()
    m.pitch = approach(m.pitch, wantPitch, pitch)
    m.yaw = approach(m.yaw, wantYaw, yaw)
}

/**
 * `behavior.stalk_and_pounce_on_target`: the fox creeps up on its target,
 * crouches for `interest_time` once within `pounce_max_dist`, leaps when
 * the way is clear, strikes on landing within `strike_dist`, and lands
 * stuck in `stuck_blocks`, as snow.
 */
class StalkAndPounceGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private enum class Stalk { STALKING, INTERESTED, LEAPING, STUCK, DONE }

    private val stalkSpeed = v.at("stalk_speed").float(1.2f)
    private val maxStalk2 = v.at("max_stalk_dist").float(10f).let { it * it }
    private val leapHeight = v.at("leap_height").float(0.9f)
    private val leapDist = v.at("leap_dist").float(0.8f)
    private val pounce2 = v.at("pounce_max_dist").float(5f).let { it * it }
    private val strike2 = v.at("strike_dist").float(2f).let { it * it }
    private val interest = v.at("interest_time").seconds(2f).toLong()
    private val stuckTime = v.at("stuck_time").seconds(2f).toLong()
    private val stuckBlocks = Filter.of(v.at("stuck_blocks"))
    private var state = Stalk.DONE
    private var until = 0L

    /** Not in the air or stuck. */
    override val interruptible get() = state != Stalk.LEAPING && state != Stalk.STUCK

    private fun target(mob: GoalMob, cx: GoalContext) = mob.brain.target?.let(cx.world::find)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.mover.onGround) return false
        val target = target(mob, cx) ?: return false
        val d = dist2(target.feet, mob.mover.position)
        return d >= pounce2 && d <= maxStalk2
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        when (state) {
            Stalk.DONE -> return false
            Stalk.LEAPING, Stalk.STUCK -> return true
            else -> {}
        }
        val target = target(mob, cx) ?: return false
        if (dist2(target.feet, mob.mover.position) > maxStalk2) return false
        return state == Stalk.INTERESTED || !mob.mover.nav.done
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        state = Stalk.STALKING
        mob.brain.setFlag(STALKING_FLAG, true)
        until = 0
        val target = target(mob, cx)
        if (target == null) {
            state = Stalk.DONE
            return
        }
        face(mob, target.eye, LOOK_YAW, LOOK_PITCH)
        mob.mover.stopNav()
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.fallImmune = false
        for (flag in intArrayOf(STUNNED_FLAG, INTERESTED_FLAG, STALKING_FLAG)) mob.brain.setFlag(flag, false)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val p = mob.mover.position.copyOf()
        target(mob, cx)?.let { chase(mob, cx, it, p) }
        if (state == Stalk.LEAPING && mob.mover.onGround && target(mob, cx) == null) {
            if (stuckAt(mob, cx, p)) stick(mob, cx) else state = Stalk.DONE
        }
        if (state == Stalk.STUCK) struggle(mob, cx, p)
    }

    private fun chase(mob: GoalMob, cx: GoalContext, target: Seen, p: FloatArray) {
        if (state != Stalk.LEAPING && state != Stalk.STUCK) face(mob, target.eye, LOOK_YAW, LOOK_PITCH)
        val q = target.feet
        when (state) {
            Stalk.INTERESTED -> prepare(mob, cx, p, q)
            Stalk.LEAPING -> {
                if (!mob.mover.onGround && !mob.mover.inWater) return
                mob.brain.fallImmune = false
                if (dist2(p, q) <= strike2) {
                    cx.acts += GoalAct.Melee(target.id)
                    state = Stalk.DONE
                    return
                }
                if (!stuckAt(mob, cx, p)) {
                    state = Stalk.DONE
                    return
                }
                stick(mob, cx)
                mob.brain.target = null
            }
            Stalk.STALKING -> {
                if (dist2(q, p) <= pounce2) {
                    state = Stalk.INTERESTED
                    until = cx.world.tick + interest
                    mob.brain.setFlag(INTERESTED_FLAG, true)
                    mob.brain.setFlag(STALKING_FLAG, false)
                    mob.mover.stopNav()
                    return
                }
                if (mob.mover.nav.done && !mob.mover.moveTo(cx.finder, cx.terrain, q, stalkSpeed)) {
                    state = Stalk.DONE
                    mob.brain.target = null
                }
            }
            Stalk.STUCK, Stalk.DONE -> {}
        }
    }

    /** `stuck_blocks` at its block. */
    private fun stuckAt(mob: GoalMob, cx: GoalContext, p: FloatArray): Boolean {
        val filter = stuckBlocks ?: return false
        val block = cx.terrain.block(floorOf(p[0]), floorOf(p[1]), floorOf(p[2])) ?: return false
        return mob.passesWithBlock(filter, block.name)
    }

    private fun stick(mob: GoalMob, cx: GoalContext) {
        until = cx.world.tick + stuckTime
        state = Stalk.STUCK
        mob.brain.setFlag(STUNNED_FLAG, true)
        mob.mover.stopNav()
    }

    /** Held still, with the block's particles now and then, until the stuck time is over. */
    private fun struggle(mob: GoalMob, cx: GoalContext, p: FloatArray) {
        mob.mover.velocity.fill(0f)
        if (cx.world.tick >= until) {
            mob.brain.setFlag(STUNNED_FLAG, false)
            state = Stalk.DONE
            return
        }
        if (cx.random.nextFloat() < PARTICLE_ODDS) cx.acts += GoalAct.Dust(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
    }

    /** Past the interest time, with the way clear, it leaps at the target. */
    private fun prepare(mob: GoalMob, cx: GoalContext, p: FloatArray, q: FloatArray) {
        val m = mob.mover
        if (!m.onGround || dist2(q, p) > pounce2) {
            if (m.nav.done) {
                state = Stalk.STALKING
                mob.brain.setFlag(INTERESTED_FLAG, false)
                mob.brain.setFlag(STALKING_FLAG, true)
            }
            return
        }
        if (!m.nav.done) m.stopNav()
        if (cx.world.tick <= until) return
        if (!clear(cx, p, q)) {
            state = Stalk.DONE
            return
        }
        state = Stalk.LEAPING
        var dx = q[0] - p[0]
        val dy = q[1] - p[1]
        var dz = q[2] - p[2]
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-4f) {
            dx = 0f
            dz = 0f
        } else {
            dx /= l
            dz /= l
        }
        val jump = m.jumpPower(cx.terrain) / GROUND_JUMP
        m.velocity[0] += dx * leapDist
        m.velocity[1] += jump * leapHeight
        m.velocity[2] += dz * leapDist
        mob.brain.fallImmune = true
        mob.brain.setFlag(INTERESTED_FLAG, false)
    }

    /** The three blocks over six points along the leap are open; BDS steps along x, or along z when the line slopes. */
    private fun clear(cx: GoalContext, p: FloatArray, q: FloatArray): Boolean {
        val dx = q[0] - p[0]
        val dz = q[2] - p[2]
        if (abs(dx) < 1e-5f) return false
        val slope = dz / dx
        for (i in 0 until SAMPLES) {
            val f = i.toFloat() / SAMPLES
            val (ox, oz) = if (slope == 0f) f * dx to 0f else f * dz / slope to f * dz
            for (h in 1..CLEAR_HEIGHT) {
                val open = cx.terrain.block(floorOf(ox + p[0]), floorOf(h + p[1]), floorOf(oz + p[2]))
                if (open == null || !(open.isAir || open.fluid != null)) return false
            }
        }
        return true
    }

    private companion object {
        const val LOOK_YAW = 60f
        const val LOOK_PITCH = 30f
        const val SAMPLES = 6
        const val CLEAR_HEIGHT = 3
        const val PARTICLE_ODDS = 0.2f
    }
}

/**
 * `behavior.eat_carried_item`: food in its mouth for `delay_before_eating`
 * of its canUse calls (BDS counts calls, not seconds), it chews, showing the
 * eating effect every fifth tick, and at 41 eats it.
 */
class EatCarriedItemGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val delay = v.at("delay_before_eating").float(0f).toLong()
    private var calls = 0L

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.holdsFood) return false
        calls++
        return calls >= delay
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.holdsFood

    override fun start(mob: GoalMob, cx: GoalContext) {
        calls = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        calls = 0
        mob.brain.setFlag(EATING_FLAG, false)
        mob.eatCounter = 0
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (!mob.holdsFood) return
        if (!mob.brain.flag(EATING_FLAG)) {
            mob.brain.setFlag(EATING_FLAG, true)
            return
        }
        val c = mob.eatCounter
        if (c % EFFECT_EVERY == 0) cx.acts += GoalAct.Chew
        if (c >= DONE) {
            cx.acts += GoalAct.EatHeld
            mob.brain.setFlag(EATING_FLAG, false)
        }
        mob.eatCounter = c + 1
    }

    private companion object {
        const val DONE = 41
        const val EFFECT_EVERY = 5
    }
}

/**
 * `behavior.defend_trusted_target`: a mob with `minecraft:trust` goes for
 * the nearest mob that hurt a player it trusts, within its follow range,
 * unless that's someone it trusts too.
 */
class DefendTrustedTargetGoal(v: JsonElement?) : Goal(0) {
    override val isTarget get() = true
    private val mustSee = v.at("must_see").boolean(false)
    private val forget = v.at("must_see_forget_duration").seconds(3f)
    private val sound = v.at("aggro_sound").text
    private val onStart = Trigger.parse(v.at("on_defend_start"))
    private val unseen = IntArray(1)
    private var candidate: Long? = null

    private fun attacker(mob: GoalMob, cx: GoalContext): Long? {
        val range = mob.traits.followRange
        var best = Float.MAX_VALUE
        var found: Long? = null
        for (friend in cx.world.players) {
            if (friend.uuid !in mob.trusted) continue
            val attacker = friend.hurtBy?.let(cx.world::find) ?: continue
            val d = dist2(mob.mover.position, attacker.feet)
            if (d > range * range) {
                mob.brain.target = null
                continue
            }
            if (!attacker.mob && attacker.uuid in mob.trusted) continue
            if (d < best) {
                best = d
                found = attacker.id
            }
        }
        return found
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.traits.hasComponent("minecraft:trust")) return false
        if (mob.brain.target?.let(cx.world::find) != null) return false
        candidate = attacker(mob, cx)
        return candidate != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = keepTarget(mob, cx, mustSee, forget, unseen)

    override fun start(mob: GoalMob, cx: GoalContext) {
        candidate?.takeIf { cx.world.find(it) != null }?.let { mob.brain.target = it }
        unseen[0] = 0
        sound?.let { cx.acts += GoalAct.Sound(it) }
        onStart?.let(mob::runTrigger)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        candidate = null
    }
}

/**
 * An item descriptor: a name, with an aux value or not, or item tags, all
 * of them or with `any` one. A bare name also matches the items of the tag
 * so named, as the fox's `minecraft:is_food`, which no item is called.
 */
sealed interface ItemDescriptor {
    data class Name(val name: String, val aux: Int?) : ItemDescriptor
    data class Tags(val tags: List<String>, val any: Boolean) : ItemDescriptor

    /** Whether the item [name] of [aux] is one, [tagged] saying which tags an item has. */
    fun matches(name: String, aux: Int, tagged: (String, String) -> Boolean): Boolean = when (this) {
        is Name -> if (this.aux != null) name == this.name && aux == this.aux else name == this.name || tagged(name, this.name)
        is Tags -> if (any) tags.any { tagged(name, it) } else tags.all { tagged(name, it) }
    }

    companion object {
        /** A string, `{"item": ...}`, `{"name": ...}` or `{"tags": "q.all_tags(...)"}`. */
        fun parse(value: JsonElement?): ItemDescriptor? {
            value.at("tags").text?.let { return molangTags(it) }
            val text = value.text ?: value.at("item").text ?: value.at("name").text ?: return null
            val full = if (':' in text) text else "minecraft:$text"
            val aux = full.substringAfterLast(':').toIntOrNull()?.takeIf { full.count { it == ':' } >= 2 }
            return Name(if (aux != null) full.substringBeforeLast(':') else full, aux)
        }

        /** `q.all_tags('a', 'b')` or `q.any_tag(...)`. */
        private fun molangTags(text: String): ItemDescriptor? {
            val open = text.indexOf('(').takeIf { it >= 0 } ?: return null
            val tags = text.substring(open + 1).trimEnd(')').split(',').map { it.trim().trim('\'', '"') }.filter { it.isNotEmpty() }
            return Tags(tags, "any_tag" in text.substring(0, open))
        }

        fun all(value: JsonElement?): List<ItemDescriptor> = (value as? JsonArray)?.mapNotNull { parse(it) } ?: listOfNotNull(parse(value))
    }
}

/**
 * `behavior.pickup_items`: it walks to an item its shareables want and
 * takes it once within `goal_radius` of the item's bottom, for
 * `equip_item` to put on.
 */
class PickupItemsGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val excluded = ItemDescriptor.all(v.at("excluded_items"))
    private val speed = v.at("speed_multiplier").float(1f)
    private val trackTarget = v.at("track_target").boolean(false)
    private val maxDist = v.at("max_dist").int(1)
    private val searchHeight = v.at("search_height").int(1)
    private val goalRadius2 = v.at("goal_radius").float(0.5f).let { it * it }
    private val basedOnChance = v.at("pickup_based_on_chance").boolean(false)
    private val anyItem = v.at("can_pickup_any_item").boolean(false)
    private val hurtCooldown = v.at("cooldown_after_being_attacked").int(0) * 20
    private val sameItems = v.at("pickup_same_items_as_in_hand").boolean(false)
    private val stopIfHolding = v.at("stop_if_holding_item").boolean(false)
    private val toHand = v.at("can_pickup_to_hand_or_equipment").boolean(true)
    private val onStart = Trigger.parse(v.at("on_pickup_item_start"))
    private val onEnd = Trigger.parse(v.at("on_pickup_item_end"))
    private var target: Long? = null
    private val queue = ArrayDeque<Long>()
    private var last = FloatArray(3)
    private var timer = 0

    /** The chance roll, then with `pickup_same_items_as_in_hand` room in the inventory for the hand, else the shareables. */
    private fun allowed(mob: GoalMob): Boolean {
        if (basedOnChance && !mob.picksUpLoot) return false
        if (sameItems) return mob.roomForHeld
        return mob.traits.shareables != null
    }

    private fun calm(mob: GoalMob, cx: GoalContext) = mob.brain.hurtAt?.let { cx.world.tick >= it + hurtCooldown } ?: true

    private fun search(mob: GoalMob, cx: GoalContext) {
        val b = mob.mover.bounds()
        val low = floatArrayOf(b[0] - maxDist, b[1] - searchHeight, b[2] - maxDist)
        val high = floatArrayOf(b[3] + maxDist, b[4] + searchHeight, b[5] + maxDist)
        val p = mob.mover.position
        for (item in cx.terrain.groundItems(low, high).sortedBy { dist2(p, it.position) }) {
            if (item.pickupDelay <= 0 && mob.pickupWanted(item, anyItem, toHand, sameItems)) queue += item.id
        }
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        // A stack equip_item hasn't put on yet holds it back.
        if (!allowed(mob) || mob.equipPending || !cx.world.mobGriefing || !calm(mob, cx)) return false
        if (queue.isEmpty()) search(mob, cx)
        val id = queue.removeFirstOrNull() ?: return false
        val item = cx.terrain.groundItem(id) ?: return false
        if (stopIfHolding && mob.heldItem != AIR) return false
        val end = mob.mover.pathEndTo(cx.finder, item.position)
        if (excluded.any { mob.itemMatches(it, item.name, item.aux) }) return false
        val at = floatArrayOf(item.position[0], item.bottom, item.position[2])
        if (end != null) {
            val e = floatArrayOf(end[0].toFloat(), end[1].toFloat(), end[2].toFloat())
            val r = mob.mover.width * 0.5f + sqrt(dist2(item.position, e))
            if (goalRadius2 <= r * r) return false
        } else if (goalRadius2 < dist2(mob.mover.position, at)) {
            return false
        }
        target = id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (!allowed(mob) || !calm(mob, cx)) return false
        val id = target ?: return false
        return cx.terrain.groundItem(id) != null && !mob.mover.nav.done
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        target?.let(cx.terrain::groundItem)?.let { mob.mover.moveToMob(cx.finder, cx.terrain, it.position, speed) }
        timer = FIRST_REPATH
        onStart?.let(mob::runTrigger)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        onEnd?.let(mob::runTrigger)
        target = null
        queue.clear()
        mob.mover.stopNav()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val item = target?.let(cx.terrain::groundItem) ?: return
        mob.mover.lookAt(item.position, TURN, TURN)
        val at = floatArrayOf(item.position[0], item.bottom, item.position[2])
        val d2 = dist2(mob.mover.position, at)
        val old = timer
        timer--
        // Either trigger also needs the item to have moved goal_radius since the last path.
        val due = if (trackTarget) old <= 1 else cx.terrain.clearBetween(mob.mover.eye(), item.position) && timer <= 0
        if (due && goalRadius2 <= dist2(item.position, last)) {
            last = item.position.copyOf()
            val wait = when {
                d2 > 1024f -> 14
                d2 > 256f -> 9
                else -> 4
            }
            timer = cx.random.nextInt(7) + wait
            if (!mob.mover.moveToMob(cx.finder, cx.terrain, item.position, speed)) timer += REPATH_FAIL_WAIT
        }
        if (goalRadius2 < d2) return
        if (stopIfHolding && mob.heldItem != AIR) return
        cx.acts += GoalAct.TakeItem(item.id, item.count, store = sameItems, toHand = toHand)
        target = null
    }

    private companion object {
        const val TURN = 30f
        const val FIRST_REPATH = 10
        const val REPATH_FAIL_WAIT = 15
    }
}

/** `behavior.equip_item`: what `pickup_items` took goes on, and what was in its place is dropped or stacked with it. */
class EquipItemGoal : Goal(MOVE or LOOK) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.equipPending

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (mob.equipPending) cx.acts += GoalAct.Equip
    }
}
