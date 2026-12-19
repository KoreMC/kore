package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.floor

/** Where a block's corner is, as a block position. */
private fun floorOf3(p: FloatArray) = intArrayOf(floor(p[0]).toInt(), floor(p[1]).toInt(), floor(p[2]).toInt())

private fun blockDist2(a: IntArray, b: IntArray): Float = (0..2).sumOf { ((a[it] - b[it]) * (a[it] - b[it])).toLong() }.toFloat()

/** The search loops' step: 0, 1, -1, 2, -2, ... */
private fun ringNext(v: Int) = if (v <= 0) 1 - v else -v

/** Where a path to [target] ends, if there's one. */
internal fun Mover.pathEndTo(finder: PathFinder, target: FloatArray): IntArray? =
    finder.find(pathSettings(), target)?.points?.lastOrNull()?.let { intArrayOf(it.x, it.y, it.z) }

/**
 * Whether nothing solid stands between [from] and [to], stepping a quarter
 * of a block at a time, as a mob's sight is tested.
 */
internal fun Terrain.clearBetween(from: FloatArray, to: FloatArray): Boolean {
    val d = (0..2).map { to[it] - from[it] }
    val length = kotlin.math.sqrt(d.sumOf { (it * it).toDouble() }).toFloat()
    val steps = (length / 0.25f).toInt().coerceAtLeast(1)
    for (i in 1 until steps) {
        val t = i.toFloat() / steps
        val x = floor(from[0] + d[0] * t).toInt()
        val y = floor(from[1] + d[1] * t).toInt()
        val z = floor(from[2] + d[2] * t).toInt()
        val block = block(x, y, z) ?: continue
        if (block.solid && block.outline.contentEquals(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f))) return false
    }
    return true
}

/** Whether [mob] can see [seen]: from its eyes to theirs, with nothing solid between. */
internal fun GoalMob.canSee(cx: GoalContext, seen: Seen) = cx.terrain.clearBetween(mover.eye(), seen.eye)

/**
 * The game's base move-to goal, after Basalt: the walk to a target block
 * and the stay there that the move-to goals share. A goal keeps one, says
 * what a valid target is, and how it walks there.
 */
internal class MoveToBlock(val speed: Float, radius: Float) {
    val radius2 = radius * radius
    var interval = INTERVAL
    var rest = REST
    private var tries = 0
    private var stay = 0
    private var nextStart = 0
    private var cooldown = 0
    var reached = false
        private set
    private var last = IntArray(3)
    var aim = FloatArray(3)
    var offset = floatArrayOf(0f, 1f, 0f)

    /** Counts down a rest after being stuck, for a goal that searches on its own clock: whether it's still resting. */
    fun resting(): Boolean {
        if (cooldown == 0) return false
        cooldown--
        return true
    }

    /** The base's start test without the search: a rest after being stuck, then every interval to twice it. */
    fun canStart(cx: GoalContext): Boolean {
        if (cooldown != 0) {
            cooldown--
            return false
        }
        if (nextStart > 0) {
            nextStart--
            return false
        }
        nextStart = interval + cx.random.nextInt(maxOf(interval, 1))
        return true
    }

    fun keepLite(valid: Boolean) = cooldown == 0 && stay <= MAX_STAY && tries <= GIVE_UP && valid

    /** The block the valid test is asked about. */
    fun targetBlock() = floorOf3(aim)

    fun targetPos() = FloatArray(3) { aim[it] + offset[it] }

    fun begin(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, targetPos(), speed)
        beginFrom(mob)
    }

    /** The start after a goal's own walk. */
    fun beginFrom(mob: GoalMob) {
        last = floorOf3(mob.mover.position)
        tries = 0
        stay = 0
    }

    /** Its path ends within the goal radius of the target point, and the base's tests pass. */
    fun keep(mob: GoalMob, valid: Boolean): Boolean {
        val end = mob.mover.nav.end()
        val far = end != null && dist2(floatArrayOf(end.x.toFloat(), end.y.toFloat(), end.z.toFloat()), targetPos()) > radius2
        return !far && keepLite(valid)
    }

    /** Whether the path to the block plus the offset ends within the goal radius of it. */
    fun reachable(mob: GoalMob, cx: GoalContext, at: IntArray): Boolean {
        val point = FloatArray(3) { at[it] + offset[it] }
        val end = mob.mover.pathEndTo(cx.finder, point) ?: return false
        return radius2 >= dist2(floatArrayOf(end[0].toFloat(), end[1].toFloat(), end[2].toFloat()), point)
    }

    /**
     * The search for a target: rings out from the block it stands in,
     * [height] up from one below, the nearest valid block it can reach taken
     * as the aim; one within the goal radius ends it.
     */
    fun findBlock(mob: GoalMob, cx: GoalContext, range: Int, height: Int, valid: (IntArray) -> Boolean, reach: (IntArray) -> Boolean = { reachable(mob, cx, it) }): Boolean {
        if (height < 0 || range <= 0) return false
        val from = floorOf3(mob.mover.position)
        var found = false
        var best = FAR
        var k = 0
        while (k <= height) {
            for (i in 0 until range) {
                var x = 0
                while (x <= i) {
                    var z = if (x > -i && x < i) i else 0
                    while (z <= i) {
                        val at = intArrayOf(from[0] + x, from[1] - 1 + k, from[2] + z)
                        if (valid(at)) {
                            val d = blockDist2(from, at)
                            if (best > d && reach(at)) {
                                aim = floatArrayOf(at[0].toFloat(), at[1].toFloat(), at[2].toFloat())
                                found = true
                                best = d
                                if (d <= radius2) return true
                            }
                        }
                        z = ringNext(z)
                    }
                    x = ringNext(x)
                }
            }
            k = ringNext(k)
        }
        return found
    }

    /**
     * The search_count form: that many random spots around it, each the
     * block under a spot [range] across and [height] up or down, the nearest
     * that passes kept.
     */
    fun findRandom(mob: GoalMob, cx: GoalContext, range: Int, height: Int, count: Int, valid: (IntArray) -> Boolean, reach: (IntArray) -> Boolean = { reachable(mob, cx, it) }): Boolean {
        val from = floorOf3(mob.mover.position)
        var found = false
        var best = FAR
        repeat(count) {
            val p = mob.randomPosition(cx, range, height, collision = true, tries = 1) ?: return@repeat
            val at = floorOf3(floatArrayOf(p[0], p[1] - 1f, p[2]))
            if (!valid(at)) return@repeat
            val d = blockDist2(from, at)
            if (best > d && reach(at)) {
                aim = floatArrayOf(at[0].toFloat(), at[1].toFloat(), at[2].toFloat())
                found = true
                best = d
            }
        }
        return found
    }

    fun retryIn(ticks: Int) {
        nextStart = ticks
    }

    fun stop(mob: GoalMob) {
        mob.mover.stopNav()
        tries = 0
    }

    /**
     * There once its box's middle is within the goal radius; else the walk
     * again every 100 ticks or when the last is done, resting when the new
     * path starts where the last did.
     */
    fun tick(mob: GoalMob, cx: GoalContext, walk: (GoalMob, GoalContext) -> Unit = { m, c -> m.mover.moveTo(c.finder, c.terrain, targetPos(), speed) }) {
        val p = mob.mover.position
        if (dist2(targetPos(), floatArrayOf(p[0], p[1] + mob.mover.height * 0.5f, p[2])) <= radius2) {
            reached = true
            stay++
            return
        }
        reached = false
        tries++
        if (!mob.mover.nav.done && tries % REPATH != 0) return
        walk(mob, cx)
        val start = mob.mover.nav.path.firstOrNull()?.let { intArrayOf(it.x, it.y, it.z) }
        val stuck = when {
            start == null -> mob.mover.nav.done
            !start.contentEquals(last) -> {
                last = start
                false
            }
            else -> true
        }
        if (stuck) cooldown = rest
    }

    companion object {
        private const val GIVE_UP = 1200
        private const val MAX_STAY = 1200
        private const val REPATH = 100
        const val INTERVAL = 200
        private const val REST = 8 * 20
        private const val FAR = 99999.99f
    }
}

/**
 * BDS's region block search, after Basalt: every block within [height] up
 * and down of [c] and a circle of [range] across that [wanted] keeps, the
 * block itself and then the liquid in it, chunk by chunk, with its squared
 * distance.
 */
internal fun regionSearch(terrain: Terrain, c: IntArray, range: Int, height: Int, wanted: (BlockFacts) -> Boolean): List<Pair<IntArray, Int>> {
    val r = range
    val h = height
    val low = maxOf(c[1] - h, terrain.bottom)
    val high = minOf(c[1] + h, terrain.top - 1)
    val hits = ArrayList<Pair<IntArray, Int>>()
    for (chunkX in ((c[0] - r) shr 4)..((c[0] + r) shr 4)) for (chunkZ in ((c[2] - r) shr 4)..((c[2] + r) shr 4)) {
        for (section in ((c[1] - h) shr 4)..((c[1] + h) shr 4)) for (layer in 0..1) {
            val ox = chunkX shl 4
            val oy = section shl 4
            val oz = chunkZ shl 4
            for (x in maxOf(ox, c[0] - r)..minOf(ox + 15, c[0] + r)) for (z in maxOf(oz, c[2] - r)..minOf(oz + 15, c[2] + r)) {
                val dx = x - c[0]
                val dz = z - c[2]
                if (dx * dx + dz * dz > r * r) continue
                for (y in maxOf(oy, low)..minOf(oy + 15, high)) {
                    val block = (if (layer == 0) terrain.block(x, y, z) else terrain.fluid(x, y, z)?.takeIf { terrain.block(x, y, z)?.fluid == null }) ?: continue
                    if (layer == 1 && block.isAir || !wanted(block)) continue
                    val dy = y - c[1]
                    hits += intArrayOf(x, y, z) to dx * dx + dy * dy + dz * dz
                }
            }
        }
    }
    return hits
}

/** One of `behavior.avoid_mob_type`'s entity types: who, how far it's noticed, and how fast it's fled. */
private class AvoidType(val filters: Filter?, val maxDist: Float?, val walk: Float, val sprint: Float, val outnumbered: Boolean = false)

/**
 * `minecraft:behavior.avoid_mob_type`, after Basalt: the nearest player or
 * mob its filters pick, within reach and in sight, is fled from to a spot
 * no nearer it, walking, or sprinting once it's close. An entry's own
 * `max_dist` is its reach; without one, the goal's.
 */
class AvoidMobTypeGoal(v: JsonElement?) : Goal(MOVE) {
    private val types = (v.at("entity_types") as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.obj }?.map { entry ->
        AvoidType(Filter.of(entry["filters"]), entry["max_dist"]?.float(0f), entry["walk_speed_multiplier"].float(1f), entry["sprint_speed_multiplier"].float(1f), entry["check_if_outnumbered"].boolean(false))
    }.orEmpty()
    private val ignoreVisibility = v.at("ignore_visibility").boolean(false)
    private val h = v.at("avoid_target_xz").int(16)
    private val vertical = v.at("avoid_target_y").int(7)
    private val maxDist = v.at("max_dist").float(3f)
    private val maxFlee = v.at("max_flee").float(10f)
    private val sprint2 = v.at("sprint_distance").float(7f).let { it * it }
    private val escape = v.at("on_escape_event").trigger()
    private var walk = 1f
    private var sprint = 1f
    private var threat: Long? = null
    private var to = FloatArray(3)

    /** The nearest player or mob any entry picks, entries in order, within each one's reach grown by [flee]. */
    private fun find(mob: GoalMob, cx: GoalContext, flee: Boolean): Seen? {
        if (types.isEmpty()) return null
        val p = mob.mover.position
        // Only what's within the farthest entry's reach, nearest first.
        val farthest = if (flee) maxFlee else types.maxOf { it.maxDist ?: maxDist }
        val far = farthest * farthest
        val near = ArrayList<Pair<Float, Seen>>()
        for (seen in cx.world.players) if (seen.visible && seen.health > 0) dist2(p, seen.feet).let { if (it <= far) near += it to seen }
        for (kin in cx.world.kinNear(p, farthest)) if (kin.id != mob.id) dist2(p, kin.feet).let { if (it <= far) near += it to kin.seen() }
        near.sortBy { it.first }
        for (type in types) {
            val r = if (flee) maxFlee else type.maxDist ?: maxDist
            val found = near.firstOrNull { (d2, seen) ->
                d2 <= r * r && type.filters?.let { mob.passesWith(it, seen) } != false &&
                    // check_if_outnumbered: only what's in a bigger group than its own, as a hoglin flees piglins.
                    !(type.outnumbered && mob.group >= (cx.world.kin(seen.id)?.group ?: 1))
            }?.second ?: continue
            walk = type.walk
            sprint = type.sprint
            return found
        }
        return null
    }

    /** A spot away from [seen], no nearer them, with a path there. */
    private fun flee(mob: GoalMob, cx: GoalContext, seen: Seen?): Boolean {
        seen ?: return false
        threat = seen.id
        if (!ignoreVisibility && !mob.canSee(cx, seen)) return false
        to = mob.awayPosition(cx, h, vertical, seen.feet) ?: return false
        if (dist2(seen.feet, mob.mover.position) > dist2(seen.feet, to)) return false
        return mob.mover.pathEndTo(cx.finder, to) != null
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = flee(mob, cx, find(mob, cx, flee = false))

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val found = find(mob, cx, flee = true) ?: return false
        if (!mob.mover.nav.done) return true
        return flee(mob, cx, found)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, to, walk)
        mob.brain.avoidingMobs = true
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.nav.speed = walk
        mob.brain.avoidingMobs = false
        if (find(mob, cx, flee = false) == null) escape?.let(mob::runTrigger)
        threat = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = threat?.let { cx.world.find(it) } ?: return
        mob.mover.nav.speed = if (sprint2 <= dist2(mob.mover.position, seen.feet)) walk else sprint
    }
}

/** The crops a mob may raid. */
private val CROPS = setOf("minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroot")

/**
 * Whether a block may be raided, as the game's crops and berry bushes
 * answer by their growth: a crop past its first stage, a bush from its
 * second, cave vines with berries always.
 */
internal fun raidable(block: BlockFacts): Boolean {
    val growth = (block.properties["growth"] as? Number)?.toInt() ?: 0
    return when (block.name) {
        in CROPS -> growth > 0
        "minecraft:sweet_berry_bush" -> growth >= 2
        "minecraft:cave_vines_head_with_berries", "minecraft:cave_vines_body_with_berries" -> true
        else -> false
    }
}

/**
 * `minecraft:behavior.raid_garden`, after Basalt: with mobGriefing on, it
 * walks to one of its crops, ripe enough, and once there and its wait is
 * over, eats from it, which takes the crop back a stage, as a rabbit does
 * carrots.
 */
class RaidGardenGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0.5f))
    private val searchRange = v.at("search_range").int(0)
    private val searchHeight = v.at("search_height").int(0)
    private val blocks = v.at("blocks").items()
    private val maxToEat = v.at("max_to_eat").int(0)
    private val fullDelay = v.at("full_delay").int(0)
    private val eatDelay = v.at("eat_delay").int(0)
    private val initialEatDelay = v.at("initial_eat_delay").int(0)
    private var eaten = 0
    private var eat = 0
    private var filled = 0

    /** The block above [at] is one of its blocks, ripe enough to raid. */
    private fun valid(cx: GoalContext, at: IntArray): Boolean {
        val above = cx.terrain.block(at[0], at[1] + 1, at[2]) ?: return false
        return above.name in blocks && raidable(above)
    }

    private fun full() = maxToEat > 0 && eaten >= maxToEat

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!cx.world.mobGriefing) return false
        if (full() && filled > 0) {
            filled--
            return false
        }
        if (!base.canStart(cx)) return false
        return base.findBlock(mob, cx, searchRange, searchHeight, valid = { valid(cx, it) })
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !full() && base.keep(mob, valid(cx, base.targetBlock()))

    override fun start(mob: GoalMob, cx: GoalContext) {
        base.begin(mob, cx)
        eat = initialEatDelay
        filled = fullDelay
        if (eaten >= maxToEat) eaten = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx)
        val target = base.targetBlock()
        mob.mover.lookAt(floatArrayOf(target[0] + 0.5f, target[1] + 1f, target[2] + 0.5f), FARM_LOOK, MAX_HEAD_PITCH)
        if (!base.reached) return
        if (eat > 0) {
            eat--
            return
        }
        if (!valid(cx, target)) {
            base.retryIn(RAID_RETRY)
            return
        }
        cx.acts += GoalAct.Raid(target[0], target[1] + 1, target[2])
        eaten++
        eat = eatDelay
    }

    private companion object {
        const val FARM_LOOK = 10f
        const val RAID_RETRY = 10
    }
}

/**
 * `minecraft:behavior.stomp_turtle_egg`, after Basalt: with mobGriefing
 * on, now and then it looks for a turtle egg with air above it, walks
 * there and jumps on it until, after 61 ticks of stomping, it breaks, as a
 * zombie does.
 */
class StompEggGoal(v: JsonElement?) : Goal(MOVE or JUMP) {
    private val base = MoveToBlock(v.at("speed_multiplier").float(1f), v.at("goal_radius").float(0.5f)).also { it.interval = v.at("interval").int(120) }
    private val searchRange = v.at("search_range").int(0)
    private val searchHeight = v.at("search_height").int(1)
    private var counter = 0

    /** An egg with air over it: the block itself, or, under a block it walks through, the egg over that. */
    private fun valid(cx: GoalContext, at: IntArray): Boolean {
        val here = cx.terrain.block(at[0], at[1], at[2]) ?: return false
        val up = cx.terrain.block(at[0], at[1] + 1, at[2])
        if (here.shape.isEmpty()) return up?.name == EGG && cx.terrain.block(at[0], at[1] + 2, at[2])?.isAir == true
        return here.name == EGG && up?.isAir == true
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!cx.world.mobGriefing || !base.canStart(cx)) return false
        return base.findBlock(mob, cx, searchRange, searchHeight, valid = { valid(cx, it) }, reach = { reachable(mob, cx, it) })
    }

    /** Its path to the egg ends in a block beside it, or on it, as Basalt's stomp has it. */
    private fun reachable(mob: GoalMob, cx: GoalContext, at: IntArray): Boolean {
        val end = mob.mover.pathEndTo(cx.finder, floatArrayOf(at[0].toFloat(), at[1].toFloat(), at[2].toFloat())) ?: return false
        val dx = end[0] - at[0]
        val dz = end[2] - at[2]
        return dx * dx + dz * dz < NEAR
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = base.keep(mob, valid(cx, base.targetBlock()))

    override fun start(mob: GoalMob, cx: GoalContext) {
        base.begin(mob, cx)
        counter = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) = base.stop(mob)

    override fun tick(mob: GoalMob, cx: GoalContext) {
        base.tick(mob, cx)
        if (!base.reached) return
        val egg = base.targetBlock().let { if (cx.terrain.block(it[0], it[1], it[2])?.name == EGG) it else intArrayOf(it[0], it[1] + 1, it[2]) }
        val at = floorOf3(mob.mover.position)
        if (at[0] != egg[0] || at[2] != egg[2] || (egg[1] != at[1] && egg[1] != at[1] + 1)) {
            counter++
            return
        }
        val v = mob.mover.velocity
        when (counter % BEAT) {
            DOWN -> { v[0] = 0f; v[1] = -HOP; v[2] = 0f }
            0 -> if (mob.mover.onGround) { v[0] = 0f; v[1] = HOP; v[2] = 0f }
        }
        cx.acts += GoalAct.StompEgg(egg[0], egg[1], egg[2], beat = counter % BEAT == 0, crack = counter > 0, broken = counter >= BREAK_AT)
        counter++
    }

    private companion object {
        const val EGG = "minecraft:turtle_egg"
        const val BREAK_AT = 61
        const val BEAT = 6
        const val DOWN = 3
        const val HOP = 0.3f
        const val NEAR = 2
    }
}
