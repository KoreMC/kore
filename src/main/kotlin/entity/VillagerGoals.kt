package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * More of a villager's goals, after Basalt's port of the game's:
 * share_items, play, move_outdoors, explore_outskirts and trade_interest.
 */

/** Something a mob may share: the inventory slot it comes from, none for its hand, and what it gives. */
data class ShareOffer(val slot: Int?, val item: String, val count: Int)

private fun kinOf(cx: GoalContext, id: Long?) = id?.let { cx.world.kin.firstOrNull { k -> k.id == it } }

/** Whether a box reaches within [d] of another, each as low x, y, z then high. */
private fun within(a: FloatArray, b: FloatArray, d: FloatArray) = (0..2).all { b[it] <= a[it + 3] + d[it] && b[it + 3] >= a[it] - d[it] }

private fun Seen.box() = floatArrayOf(feet[0] - width / 2, feet[1], feet[2] - width / 2, feet[0] + width / 2, feet[1] + height, feet[2] + width / 2)

private fun Kin.box() = floatArrayOf(feet[0] - width / 2, feet[1], feet[2] - width / 2, feet[0] + width / 2, feet[1] + height, feet[2] + width / 2)

/** The share goal's numbers: the ticks before the throw, past which it gives up, the squared distance it keeps to, and its look speed. */
private const val SHARE_THROW_WAIT = 20
private const val SHARE_GIVE_UP = -20
private const val SHARE_KEEP2 = 16f
private const val SHARE_LOOK = 30f
/** pickup_items' repath waits, which the share walk uses too. */
private const val SHARE_FIRST_REPATH = 0
private const val SHARE_REPATH_FAIL = 15

/** `behavior.share_items`: a villager walks to another that wants what it has too much of, and throws it over. */
class ShareItemsGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val filters = v.at("entity_types").objects().map { Filter.of(it["filters"]) }
    private val radius2 = v.at("goal_radius").float(0.5f).let { it * it }
    private val maxDist = v.at("max_dist").int(1).toFloat()
    private val speed = v.at("speed_multiplier").float(1f)
    private var holding = false
    private var offer: ShareOffer? = null
    private var target: Long? = null
    private var timer = 0
    private var repath = 0

    private fun shareable(mob: GoalMob) = mob.traits.shareables != null && mob.traits.inventory != null

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!shareable(mob)) return false
        val offers = mob.shareOffers().takeIf { it.isNotEmpty() } ?: return false
        val box = mob.mover.bounds()
        val d = floatArrayOf(maxDist, maxDist, maxDist)
        val p = mob.mover.position
        val near = cx.world.kin.filter { it.id != mob.id && within(box, it.box(), d) }.sortedBy { dist2(p, it.feet) }
        for (filter in filters) for (other in near) {
            val wants = other.wants ?: continue
            if (filter != null && !mob.passesWith(filter, other.seen())) continue
            val offer = offers.firstOrNull { wants(it.item) > 0 } ?: continue
            target = other.id
            this.offer = offer
            return true
        }
        return false
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (!shareable(mob) || timer < SHARE_GIVE_UP) return false
        val kin = kinOf(cx, target) ?: return false
        return dist2(kin.feet, mob.mover.position) <= SHARE_KEEP2
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        val feet = kinOf(cx, target)?.feet ?: return
        // The share is taken as it starts, not as it's looked for: a search that doesn't start takes nothing.
        offer?.let {
            cx.acts += GoalAct.HoldShare(it)
            holding = true
        }
        offer = null
        timer = SHARE_THROW_WAIT
        if (mob.mover.moveToMob(cx.finder, cx.terrain, feet, speed)) repath = SHARE_FIRST_REPATH
    }

    /** A share not thrown goes back. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        if (holding) cx.acts += GoalAct.StowHeld
        holding = false
        mob.mover.stopNav()
        timer = 0
        target = null
    }

    /** The game measures the throw from the target to itself, so with a goal radius above 0 the share is thrown once the count runs out, however far off. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val other = kinOf(cx, target) ?: return
        val feet = other.feet
        mob.mover.lookAt(floatArrayOf(feet[0], feet[1] + other.height * 0.85f, feet[2]), SHARE_LOOK, SHARE_LOOK)
        repath--
        if (!holding || 0f < radius2) {
            val old = timer--
            when {
                old <= 0 && !holding -> return
                old <= 0 -> timer = 0
                old != 1 -> return
            }
            if (!holding) return
            holding = false
            cx.acts += GoalAct.ThrowHeld(feet.copyOf())
            return
        }
        if (repath > 0) return
        val dy = mob.mover.position[1] - feet[1]
        val wait = when {
            dy * dy > 1024f -> 14
            dy * dy > 256f -> 9
            else -> 4
        }
        repath = cx.random.nextInt(7) + wait
        if (!mob.mover.moveToMob(cx.finder, cx.terrain, feet, speed)) repath += SHARE_REPATH_FAIL
    }
}

/** `behavior.play`: a child picks the nearest of its kind passing `friend_types` and chases it, or runs to random spots with none, for a while. */
class PlayGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(1f)
    private val duration = (v.at("max_play_duration_seconds").float(50f) * 20f).toInt()
    private val chance = v.at("chance_to_start").float(0.0025f)
    private val follow = v.at("follow_distance").int(2)
    private val friends = v.at("friend_types").objects().map { Filter.of(it["filters"]) }
    private val area = v.at("friend_search_area").let { a -> floatArrayOf(a.list?.getOrNull(0).float(6f), a.list?.getOrNull(1).float(3f), a.list?.getOrNull(2).float(6f)) }
    private val rangeXz = v.at("random_pos_search_range").int(16)
    private val rangeY = v.at("random_pos_search_height").int(3)
    private var friend: Long? = null
    private var timer = 0

    /** The nearest of its kind in the box that isn't chasing and passes a friend type; on a tie the later one. */
    private fun findFriend(mob: GoalMob, cx: GoalContext): Long? {
        val box = mob.mover.bounds()
        var best: Pair<Float, Long>? = null
        for (kin in cx.world.kin) {
            if (kin.id == mob.id || kin.kind != mob.identifier || kin.chasing || !within(box, kin.box(), area)) continue
            val friendly = friends.any { it == null || mob.passesWith(it, kin.seen()) }
            val d = dist2(kin.feet, mob.mover.position)
            if (friendly && (best == null || d <= best.first)) best = d to kin.id
        }
        return best?.second
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cx.random.nextFloat() > chance) return false
        findFriend(mob, cx)?.let {
            friend = it
            return true
        }
        if (mob.randomPosition(cx, rangeXz, rangeY) == null) return false
        friend = null
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = timer > 0

    override fun start(mob: GoalMob, cx: GoalContext) {
        if (kinOf(cx, friend) != null) mob.chasing = true
        timer = duration
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.chasing = false
        friend = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        timer--
        kinOf(cx, friend)?.let { other ->
            if (dist2(mob.mover.position, other.feet) > (follow * follow).toFloat()) mob.mover.moveToMob(cx.finder, cx.terrain, other.feet, speed)
            return
        }
        if (!mob.mover.nav.done) return
        mob.randomPosition(cx, rangeXz, rangeY)?.let { mob.mover.moveTo(cx.finder, cx.terrain, it, speed) }
    }
}

/** `behavior.move_outdoors`: it walks to a spot under the open sky, and there looks for another now and then. */
class MoveOutdoorsGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(0.5f), v.at("goal_radius").float(2f)).also {
        it.rest = kotlin.math.abs(v.at("timeout_cooldown").float(8f)).toInt() * 20
    }
    private val range = v.at("search_range").int(15)
    private val height = v.at("search_height").int(5)
    private val count = v.at("search_count").int(10)
    private var recheck = 0L

    private fun valid(cx: GoalContext, at: IntArray) = cx.terrain.seesSky(at[0], at[1] + 1, at[2])

    private fun find(mob: GoalMob, cx: GoalContext) =
        if (count > 0) base.findRandom(mob, cx, range, height, count, valid = { valid(cx, it) })
        else base.findBlock(mob, cx, range, height, valid = { valid(cx, it) })

    private fun nextCheck(cx: GoalContext) = cx.world.tick + cx.random.nextInt(100) + 100

    override fun canUse(mob: GoalMob, cx: GoalContext) = base.canStart(cx) && find(mob, cx)

    override fun canContinue(mob: GoalMob, cx: GoalContext) = base.keep(mob, valid(cx, base.targetBlock()))

    override fun start(mob: GoalMob, cx: GoalContext) {
        recheck = nextCheck(cx)
        base.begin(mob, cx)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (cx.world.tick > recheck && base.reached) {
            if (!find(mob, cx)) {
                base.stop(mob)
                return
            }
            recheck = nextCheck(cx)
        }
        base.tick(mob, cx)
    }
}

/** `behavior.explore_outskirts`: a villager walks out past its village's edge and wanders there a while. Its settings default as the game's documentation has them. */
class ExploreOutskirtsGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val nextXz = v.at("next_xz").int(5)
    private val nextY = v.at("next_y").int(3)
    private val minWait = (v.at("min_wait_time").float(3f) * 20f).toInt()
    private val maxWait = (v.at("max_wait_time").float(0f) * 20f).toInt()
    private val maxTravel = (v.at("max_travel_time").float(60f) * 20f).toInt()
    private val speed = v.at("speed_multiplier").float(1f)
    private val exploreDist = v.at("explore_dist").float(5f)
    private val minPerimeter = v.at("min_perimeter").float(1f)
    private val minDist = v.at("min_dist_from_target").float(2.2f)
    private val timerRatio = v.at("timer_ratio").float(2f)
    private val boundary = v.at("dist_from_boundary").let { a -> floatArrayOf(a.list?.getOrNull(0).float(5f), a.list?.getOrNull(1).float(0f), a.list?.getOrNull(2).float(5f)) }
    private var done = false
    private var travelling = false
    private var waitFor = 0
    private var waited = 0
    private var travelled = 0
    private var target = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val b = mob.dweller?.bounds ?: return false
        if (b[3] < b[0] || b[4] < b[1] || b[5] < b[2]) return false
        // The box moved in by the distance on each side, a crossed axis collapsing to its middle.
        val inner = b.copyOf()
        for (axis in 0..2) {
            val low = b[axis] + boundary[axis]
            val high = b[axis + 3] - boundary[axis]
            val mid = (b[axis] + b[axis + 3]) * 0.5f
            if (low > high) {
                inner[axis] = mid
                inner[axis + 3] = mid
            } else {
                inner[axis] = low
                inner[axis + 3] = high
            }
        }
        val p = mob.mover.position
        if ((0..2).all { p[it] >= inner[it] && p[it] <= inner[it + 3] }) return false
        val perimeter = ((b[5] - b[2]) + (b[3] - b[0])) * 2f
        if (minPerimeter > perimeter.toInt().toFloat() || perimeter.toInt() <= 0) return false
        val (x, z) = edgePoint(b, cx.random.nextInt(perimeter.toInt()))
        val centre = floatArrayOf((b[0] + b[3]) * 0.5f, (b[1] + b[4]) * 0.5f, (b[2] + b[5]) * 0.5f)
        val to = floatArrayOf(x - centre[0], p[1] - centre[1], z - centre[2])
        val length = sqrt(to[0] * to[0] + to[1] * to[1] + to[2] * to[2])
        val dir = if (length > 0f) FloatArray(3) { to[it] / length } else FloatArray(3)
        val tx = x + dir[0] * exploreDist
        val tz = z + dir[2] * exploreDist
        target = floatArrayOf(tx, heightAt(cx.terrain, floorOf(tx), floorOf(tz)).toFloat(), tz)
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = when {
        done -> false
        travelling -> travelled < maxTravel
        else -> waited < maxWait
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, target, speed)
        travelling = true
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        done = false
        travelling = false
        waitFor = 0
        waited = 0
        travelled = 0
    }

    private fun randomInt(cx: GoalContext, low: Int, high: Int) = if (high > low) low + cx.random.nextInt(high - low) else low

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val idle = mob.mover.nav.done
        if (!travelling) {
            waited++
            if (waited > waitFor && idle) {
                mob.randomPosition(cx, nextXz, nextY, tries = 10)?.let {
                    target = it
                    mob.mover.moveTo(cx.finder, cx.terrain, it, speed)
                }
                waitFor = randomInt(cx, (minWait / timerRatio).toInt(), (maxWait / timerRatio).toInt())
            }
            return
        }
        if (idle) {
            if (minDist <= dist2(target, mob.mover.position)) {
                if (travelled < maxTravel && !mob.mover.moveTo(cx.finder, cx.terrain, target, speed)) {
                    done = true
                    return
                }
            } else {
                travelling = false
                waitFor = randomInt(cx, minWait, maxWait)
            }
        }
        travelled++
    }
}

/** [r] blocks round the village's edge: along its low z, up its high x, back along its high z, down its low x. */
private fun edgePoint(b: FloatArray, start: Int): Pair<Float, Float> {
    var r = start
    val w = b[3] - b[0]
    val d = b[5] - b[2]
    if (w > r) return b[0] + r to b[2]
    r -= w.toInt()
    if (d > r) return b[3] to b[2] + r
    r -= d.toInt()
    if (w > r) return b[3] - r to b[5]
    r -= w.toInt()
    if (d > r) return b[0] to b[5] - r
    return b[0] to b[2]
}

/** The time it spends while the player looks at it at most, and the look test's numbers: its body point raised by 0.343, a look counting within 0.02 over the distance of straight on. */
private const val LOOKED_AT_TICKS = 450
private const val LOOK_RAISE = 0.343f
private const val LOOK_SLACK = 0.02f
private const val TRADE_LOOK = 60f

/** Whether a player looks straight at it, within the slack. */
private fun looksAt(mob: GoalMob, seen: Seen): Boolean {
    val pitch = Math.toRadians(seen.pitch.toDouble()).toFloat()
    val yaw = Math.toRadians(seen.yaw.toDouble()).toFloat()
    val view = floatArrayOf(-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))
    val p = mob.mover.position
    val body = floatArrayOf(p[0], p[1] + mob.mover.height * 0.5f + LOOK_RAISE, p[2])
    val eye = seen.eye
    val d = FloatArray(3) { body[it] - eye[it] }
    val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
    if (length < 1e-4f) return false
    val dot = (0..2).sumOf { (view[it] * d[it] / length).toDouble() }.toFloat()
    return dot > 1f - LOOK_SLACK / length
}

/** `behavior.trade_interest`: a villager holds up what it would sell for the item a player near it holds, switching between the offers that want it. */
class TradeInterestGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val radius = v.at("within_radius").float(0f)
    private val interest = (v.at("interest_time").float(45f) * 20f).toInt()
    private val remove = (v.at("remove_item_time").float(1f) * 20f).toInt()
    private val switch = (v.at("carried_item_switch_time").float(2f) * 20f).toInt()
    private val cool = (v.at("cooldown").float(2f) * 20f).toInt()
    private var player: Long? = null
    /** The offer whose item it shows, by its sell item's key, and whether a scan found no other offer to switch to. */
    private var carried: String? = null
    private var onlyTarget = false
    private var index = 0
    private var elapsed = 0
    private var removing = 0
    private var switching = 0
    private var cooled = cool

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cooled < cool) {
            cooled++
            return false
        }
        if (mob.traits.tradeTable == null) return false
        val b = mob.mover.bounds()
        val area = floatArrayOf(b[0] - radius, b[1] - radius, b[2] - radius, b[3] + radius, b[4] + radius, b[5] + radius)
        var best: Triple<Float, Seen, Int>? = null
        for (seen in cx.world.players) {
            if (!seen.visible || seen.held == AIR || !overlaps(area, seen.box())) continue
            val d2 = dist2(mob.mover.position, seen.feet)
            if (best != null && best.first <= d2) continue
            val offer = (0 until mob.offerCount).firstOrNull { mob.offerSelling(it, seen.held) != null } ?: continue
            best = Triple(d2, seen, offer)
        }
        val (_, seen, offer) = best ?: run {
            cooled = 0
            return false
        }
        player = seen.id
        carried = mob.offerSelling(offer, seen.held)
        switching = 0
        removing = 0
        mob.carryOffer(offer)
        return true
    }

    /** The wait before the shown item is put away. */
    private fun keepRemoving(): Boolean {
        if (removing <= remove) {
            removing++
            return true
        }
        return false
    }

    /** One scan round the offers from the current one for another that buys the held item; looking at it holds the current one. */
    private fun scan(mob: GoalMob, held: String, looking: Boolean): Pair<Int?, String?> {
        val n = mob.offerCount
        if (index >= n) index = 0
        var same: String? = null
        repeat(n) {
            mob.offerSelling(index, held)?.let { sell ->
                if (looking) {
                    switching = 0
                    elapsed = minOf(elapsed, LOOKED_AT_TICKS)
                    return index to same
                }
                if (sell != carried || switching < switch) {
                    switching++
                    return index to same
                }
                same = carried
            }
            index = (index + 1) % n
        }
        return null to same
    }

    /** Each call with the player holding something counts towards the interest time once, and once more when it scans the offers. */
    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = cx.world.players.firstOrNull { it.id == player } ?: return false
        if (!seen.visible || elapsed > interest || sqrt(dist2(mob.mover.position, seen.feet)) > radius || !mob.canSee(cx, seen)) return false
        if (seen.held == AIR) return keepRemoving()
        if (mob.traits.tradeTable == null) return false
        elapsed++
        val looking = looksAt(mob, seen)
        // The game matches the shown item, not the last held one, against what's held now.
        if (onlyTarget && carried != null && (0 until mob.offerCount).any { mob.offerSelling(it, seen.held) == carried }) {
            switching = 0
            if (looking) elapsed = minOf(elapsed, LOOKED_AT_TICKS)
            return true
        }
        elapsed++
        val (show, same) = scan(mob, seen.held, looking)
        if (show == null) {
            if (same != null) {
                carried = same
                onlyTarget = true
                return true
            }
            onlyTarget = false
            return keepRemoving()
        }
        val sell = mob.offerSelling(show, seen.held)
        if (sell != carried) {
            carried = sell
            mob.carryOffer(show)
            switching = 0
        }
        removing = 0
        onlyTarget = false
        return true
    }

    override fun start(mob: GoalMob, cx: GoalContext) = mob.mover.stopNav()

    /** The remove timer and the offer index carry over to the next use, as in the game. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        player = null
        carried = null
        onlyTarget = false
        switching = 0
        elapsed = 0
        cooled = 0
        mob.carryOffer(null)
    }

    /** It looks at the player's middle. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = cx.world.players.firstOrNull { it.id == player } ?: return
        mob.mover.lookAt(floatArrayOf(seen.feet[0], seen.feet[1] + seen.height / 2f, seen.feet[2]), TRADE_LOOK, MAX_HEAD_PITCH)
    }
}
