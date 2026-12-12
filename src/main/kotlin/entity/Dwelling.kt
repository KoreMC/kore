package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlin.math.abs
import kotlin.math.floor

/*
 * A mob that lives in a village, after Basalt's port of the game's
 * DwellerComponent and village goals: what the village has given it (a
 * bed, a meeting point and a job site), the day `minecraft:scheduler` runs,
 * and the goals that walk it to those places: sleeping, working, mingling
 * at the bell, and making babies.
 */

/** The kinds of place a village gives a dweller, the game's POI types, in its order. */
const val BED_POI = 0
const val MEETING_POI = 1
const val JOB_POI = 2
const val POI_KINDS = 3

/**
 * One of a dweller's places as its goals see it: the block, how near
 * counts as there, whether they aim at its box (a bed's), and the sound a
 * job site makes as it's worked, empty for none.
 */
data class PoiView(val x: Int, val y: Int, val z: Int, val radius: Float, val useBox: Boolean, val sound: String) {
    val corner get() = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())
    val box: Bounds get() = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat(), x + 1f, y + 1f, z + 1f)
}

/** `minecraft:dweller`: its role in its village, whether it looks for places and moves to other villages, its preferred profession, and how often it checks in. */
data class DwellerConfig(
    val role: String,
    val canFindPoi: Boolean,
    val canMigrate: Boolean,
    val preferredProfession: String,
    val updateBase: Int,
    val updateVariant: Int,
) {
    companion object {
        fun parse(v: JsonElement?) = DwellerConfig(
            v.at("dweller_role").text.orEmpty(), v.at("can_find_poi").boolean(false), v.at("can_migrate").boolean(false),
            v.at("preferred_profession").text.orEmpty(), v.at("update_interval_base").int(60), v.at("update_interval_variant").int(40),
        )
    }
}

/** Where a pair mingling at the bell have got to. */
enum class MingleState { NONE, SEARCHING, APPROACHING, PARTNERED, MINGLING }

/** A dweller's village state, which the village sets and its goals read. */
class Dweller {
    /** The tick it last worked at its job site. */
    var workedAt: Long? = null
    /** Its village, by number, and the box round its places, which keeps it near. */
    var village: Long? = null
    var bounds: Bounds? = null
    /** Its places, by kind, and how many trips to each failed. */
    val pois = arrayOfNulls<PoiView>(POI_KINDS)
    internal val fails = IntArray(POI_KINDS)
    /** The profession its job site gave it, before its file's preferred one. */
    var profession: String? = null
    /** Ticks to its next village update. */
    internal var timer = 0
    /** The scheduler's event that fired last, by its place. */
    var scheduled: Int? = null
    var mingle = MingleState.NONE
    var partner: Long? = null
    var lastPartner: Long? = null
    /** Its village has room for a baby: more beds than villagers. */
    var wantsBabies = false
    /** Its village's nearest bed no one has, which it falls back on to get in. */
    var freeBed: PoiView? = null
    /** Its love: whom it's paired with, whether it began the pairing, and fed by a player, so it needn't eat to breed. */
    var lovePartner: Long? = null
    var loveLeader = false
    var willing = false
    /** A bell rang near it, which sends it to hide in its bed, and whether it's hiding from a raid. */
    var hideTriggered = false
    var hiding = false

    fun poi(kind: Int): PoiView? = pois[kind]

    fun setPoi(kind: Int, poi: PoiView?) {
        pois[kind] = poi
        if (poi == null) fails[kind] = 0
    }

    /** The preferred profession: the one a job site gave it, else its file's. */
    fun profession(config: DwellerConfig?): String? = (profession ?: config?.preferredProfession)?.takeIf { it.isNotEmpty() }

    /** Its village update clock: true on the tick one's due, when it winds again. */
    fun due(config: DwellerConfig, random: kotlin.random.Random): Boolean {
        if (timer > 0) {
            timer--
            return false
        }
        timer = maxOf(1, config.updateBase) + random.nextInt(maxOf(0, config.updateVariant) + 1)
        return true
    }

    /** Forgets its village. */
    fun forget() {
        village = null
        bounds = null
        wantsBabies = false
        freeBed = null
        for (kind in 0 until POI_KINDS) setPoi(kind, null)
    }
}

/** BaseMoveToGoal's numbers: trying or staying longer than these gives up, the path's renewed every 100 ticks of trying, and the wait between looks. */
private const val GIVE_UP = 1200
private const val MAX_STAY = 1200
private const val REPATH = 100
private const val INTERVAL = 200
private const val TICKS = 20

private fun grown(b: Bounds, d: Float) = floatArrayOf(b[0] - d, b[1] - d, b[2] - d, b[3] + d, b[4] + d, b[5] + d)
private fun middleOf(b: Bounds) = floatArrayOf((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2)
private fun floorOf3(p: FloatArray) = IntArray(3) { floor(p[it]).toInt() }

/**
 * MoveToPOIGoal: the walk to one of the mob's own places, which the
 * sleep, work and mingle goals share. It looks every 10 to 20 seconds,
 * gives up after a minute of trying, and rests a while after a path that
 * went nowhere.
 */
internal class PoiTrip(val kind: Int, val speed: Float, rest: Float) {
    private val rest = abs(rest).toInt() * TICKS
    internal var cooldown = 0
    private var nextStart = 0
    internal var tries = 0
    internal var stay = 0
    /** How often a walk that hasn't arrived paths again, and the most it stays once there. */
    var repath = REPATH
    var maxStay = MAX_STAY
    var reached = false
    var aim = FloatArray(3)
    private var radius2 = 0f
    internal var useBox = false
    private var goalBox = FloatArray(6)
    /** A path whose end isn't at the place's height fails, as the work goal's does. */
    var sameY = false
    internal var last = IntArray(3)

    internal fun canStart(cx: GoalContext): Boolean {
        if (cooldown != 0) {
            cooldown--
            return false
        }
        if (nextStart > 0) {
            nextStart--
            return false
        }
        nextStart = INTERVAL + cx.random.nextInt(INTERVAL)
        return true
    }

    fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!canStart(cx)) return false
        val poi = mob.dweller?.poi(kind) ?: return false
        return begin(mob, cx, poi)
    }

    /** Aims at the place and asks whether it can be reached. */
    fun begin(mob: GoalMob, cx: GoalContext, poi: PoiView): Boolean {
        val m = mob.mover
        reached = false
        aim = poi.corner
        radius2 = poi.radius * poi.radius
        useBox = poi.useBox
        if (useBox) {
            aim = middleOf(poi.box)
            goalBox = grown(poi.box, radius2)
            if (overlaps(goalBox, m.bounds())) return true.also { reached = true }
        } else if (radius2 >= dist2(aim, m.position)) {
            return true.also { reached = true }
        }
        val path = cx.finder.find(m.pathSettings(), aim) ?: return false
        val end = path.points.lastOrNull() ?: return false
        if (sameY && end.y != floor(aim[1]).toInt()) return false
        val target = floorOf3(aim)
        if (end.x == target[0] && end.y == target[1] && end.z == target[2]) return true
        val c = floatArrayOf(end.x + 0.5f, end.y + 0.5f, end.z + 0.5f)
        if (!useBox) return radius2 >= dist2(c, aim)
        val b = m.bounds()
        val half = floatArrayOf((b[3] - b[0]) / 2, (b[4] - b[1]) / 2, (b[5] - b[2]) / 2)
        return overlaps(goalBox, floatArrayOf(c[0] - half[0], c[1] - half[1], c[2] - half[2], c[0] + half[0], c[1] + half[1], c[2] + half[2]))
    }

    /** Still going: not resting, not stayed or tried too long, and the place still its own. */
    fun keep(mob: GoalMob) = keepLite() && mob.dweller?.poi(kind) != null

    /** Still going, whether or not the place is its own. */
    fun keepLite() = cooldown == 0 && stay <= maxStay && tries <= GIVE_UP

    fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, aim, speed)
        last = floorOf3(mob.mover.position)
        tries = 0
        stay = 0
    }

    /** A trip that neither rested nor gave up went well, which clears its fails. */
    fun stop(mob: GoalMob) {
        val dweller = mob.dweller
        if (dweller?.poi(kind) != null) {
            if (cooldown == 0 && tries <= GIVE_UP) dweller.fails[kind] = 0 else dweller.fails[kind]++
        }
        mob.mover.stopNav()
        tries = 0
        useBox = false
    }

    fun tick(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        if (useBox) {
            if (overlaps(goalBox, m.bounds())) {
                reached = true
                stay++
                if (!m.nav.done) m.stopNav()
                return
            }
            reached = false
            tries++
            if (tries % repath != 0) return
        } else {
            val target = floatArrayOf(aim[0] + 0.5f, aim[1] + 0.5f, aim[2] + 0.5f)
            val b = m.bounds()
            val middle = floatArrayOf(m.position[0], (b[4] - b[1]) * 0.5f + b[1], m.position[2])
            if (dist2(target, middle) <= radius2) {
                reached = true
                stay++
                return
            }
            reached = false
            tries++
            if (!m.nav.done && tries % repath != 0) return
        }
        val moving = m.moveTo(cx.finder, cx.terrain, aim, speed)
        if (stuck(m, moving)) cooldown = rest
    }

    /** No path, or one from where the last began. */
    private fun stuck(m: Mover, moving: Boolean): Boolean {
        val start = m.nav.heldStart()?.takeIf { moving } ?: return true
        if (!start.contentEquals(last)) {
            last = start
            return false
        }
        return true
    }
}

/** A bed's yaw and the spot in its block a sleeper lies at, for each of its directions. */
private val SLEEP_YAW = floatArrayOf(180f, 270f, 0f, 90f)
private val SLEEP_OFFSET = arrayOf(floatArrayOf(0.5f, -0.125f), floatArrayOf(1.125f, 0.5f), floatArrayOf(0.5f, 1.125f), floatArrayOf(-0.125f, 0.5f))
/** The way each bed direction points from its head to its foot is the opposite of these. */
private val BED_STEPS = arrayOf(intArrayOf(0, 1), intArrayOf(-1, 0), intArrayOf(0, -1), intArrayOf(1, 0))
private const val BED = "minecraft:bed"

/** `behavior.sleep`: to its bed while its schedule says, lying in it, and up beside it, healed, when it ends. */
class SleepGoal(v: JsonElement?) : Goal(MOVE or LOOK or JUMP) {
    private val trip = PoiTrip(BED_POI, v.at("speed_multiplier").float(1f), v.at("timeout_cooldown").float(8f))
    private val yOffset = v.at("sleep_y_offset").float(0f)
    private val cooldownTime = v.at("cooldown_time").float(0f)
    private val whileRiding = v.at("can_sleep_while_riding").boolean(false)
    private var bed = IntArray(3)
    private var spot = FloatArray(3)
    private var laidFrom = FloatArray(3)
    private var yaw = 0f
    private var resting = false
    private var rest = 0

    private fun direction(cx: GoalContext, at: IntArray): Int? {
        val block = cx.terrain.block(at[0], at[1], at[2]) ?: return null
        if (block.name != BED) return null
        return (block.properties["direction"] as? Number)?.toInt() ?: 0
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!trip.canUse(mob, cx) || !whileRiding && mob.riding) return false
        val poi = mob.dweller?.poi(BED_POI) ?: return false
        if (resting) {
            rest++
            if (rest <= cooldownTime) return false
            resting = false
        }
        bed = intArrayOf(poi.x, poi.y, poi.z)
        val way = Math.floorMod(direction(cx, bed) ?: return false, 4)
        spot = floatArrayOf(bed[0] + SLEEP_OFFSET[way][0], bed[1] + yOffset, bed[2] + SLEEP_OFFSET[way][1])
        yaw = SLEEP_YAW[way]
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = if (trip.reached) mob.dweller?.poi(BED_POI) != null else trip.keep(mob)

    override fun start(mob: GoalMob, cx: GoalContext) = trip.start(mob, cx)

    override fun stop(mob: GoalMob, cx: GoalContext) {
        if (mob.brain.flag(SLEEPING_FLAG)) {
            mob.healFully()
            var at = floorOf3(spot)
            if (direction(cx, bed) != null) {
                at[1]++
                standUpSpot(cx)?.let { at = it }
            }
            mob.teleport(floatArrayOf(at[0] + 0.5f, at[1] + 0.5f, at[2] + 0.5f))
            resting = true
            mob.brain.setFlag(SLEEPING_FLAG, false)
        }
        rest = 0
        trip.stop(mob)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        trip.tick(mob, cx)
        if (!mob.brain.flag(SLEEPING_FLAG)) {
            if (!trip.reached) return
            laidFrom = mob.mover.position.copyOf()
            mob.brain.setFlag(SLEEPING_FLAG, true)
            mob.mover.stopNav()
        }
        mob.teleport(spot)
        mob.mover.yaw = yaw
        mob.mover.headYaw = yaw
    }

    /** Where it gets out of bed: the free spot beside either half nearest where it lay down from, with room for feet and head over something solid. */
    private fun standUpSpot(cx: GoalContext): IntArray? {
        val way = Math.floorMod(direction(cx, bed) ?: return null, 4)
        val (dx, dz) = BED_STEPS[way].let { it[0] to it[1] }
        val foot = intArrayOf(bed[0] - dx, bed[1], bed[2] - dz)
        var best: Pair<Float, IntArray>? = null
        for (half in listOf(bed, foot)) for (x in -1..1) for (z in -1..1) {
            val at = intArrayOf(half[0] + x, half[1], half[2] + z)
            if (at.contentEquals(bed) || at.contentEquals(foot) || !standable(cx, at)) continue
            val fx = at[0] + 0.5f - laidFrom[0]
            val fz = at[2] + 0.5f - laidFrom[2]
            val d = fx * fx + fz * fz
            if (best == null || d < best.first) best = d to at
        }
        return best?.second
    }

    private fun standable(cx: GoalContext, at: IntArray): Boolean {
        val floor = cx.terrain.block(at[0], at[1] - 1, at[2])?.solid == true
        fun open(y: Int) = cx.terrain.block(at[0], y, at[2])?.solid == false
        return floor && open(at[1]) && open(at[1] + 1)
    }
}

private const val WORK_LOOK = 30f
private const val WORK_LOOK_Y = 1.5f

/**
 * `behavior.work`, and `behavior.work_composter`: to the job site by day,
 * working there for its active time, now and then making the site's
 * sound, its arrival events going off as it begins, which restocks a
 * villager's trades. A farmer at its composter empties a full one and
 * fills it from the crops it has to spare.
 */
open class WorkGoal(v: JsonElement?, private val composter: Boolean = false) : Goal(MOVE or LOOK) {
    private val trip = PoiTrip(JOB_POI, v.at("speed_multiplier").float(0.5f), 0f).also { it.sameY = true }
    private val soundDelay = v.at("sound_delay_min").int(0) to v.at("sound_delay_max").int(0)
    private val goalCooldown = v.at("goal_cooldown").int(0)
    private val activeTime = v.at("active_time").int(0)
    private val inRain = v.at("can_work_in_rain").boolean(false)
    private val rainTolerance = v.at("work_in_rain_tolerance").int(-1)
    private val onArrival = v.at("on_arrival").let { e -> if (e is kotlinx.serialization.json.JsonArray) e.objects().mapNotNull(Trigger::parse) else listOfNotNull(Trigger.parse(e)) }
    private val useWait = v.at("use_block_min").int(100) to v.at("use_block_max").int(200)
    private val usesMax = v.at("block_interaction_max").int(1)
    private val canEmpty = v.at("can_empty_composter").boolean(true)
    private val canFill = v.at("can_fill_composter").boolean(true)
    private val perUse = v.at("items_per_use_max").int(20).let { if (it == -1) Int.MAX_VALUE else it }
    private val keep = v.at("min_item_count").int(10)
    private var rest = 0
    private var worked = 0
    private var soundTime = 0
    private var nextSound = 0
    private var rainCheck = 0
    private var arrived = false
    private var sound = ""
    private var uses = 0
    private var nextUse = 0L

    private fun soundWait(cx: GoalContext) = soundDelay.first + cx.random.nextInt(maxOf(0, soundDelay.second - soundDelay.first) + 1)

    private fun raining(cx: GoalContext): Boolean {
        val (x, y, z) = floorOf3(trip.aim).let { Triple(it[0], it[1], it[2]) }
        return cx.world.raining && cx.terrain.seesSky(x, y + 1, z)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (rest > 0) {
            rest--
            if (rest != 0) return false
        }
        if (!trip.canUse(mob, cx)) return false
        val poi = mob.dweller?.poi(JOB_POI) ?: return false
        trip.aim = poi.corner
        if (!inRain && raining(cx)) return false
        sound = poi.sound
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (!trip.keep(mob)) return false
        val left = activeTime - worked
        if (activeTime > 0 && left < 0) return false
        if (inRain) return true
        val check = rainCheck++
        if (check < 0) return true
        rainCheck = 0
        if (rainTolerance >= 0 && left <= rainTolerance) return true
        return !raining(cx)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        trip.start(mob, cx)
        rest = 0
        worked = 0
        soundTime = 0
        arrived = false
        nextSound = soundWait(cx)
        uses = 0
        nextUse = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        soundTime = 0
        rest = goalCooldown
        rainCheck = 0
        sound = ""
        trip.stop(mob)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val (x, y, z) = trip.aim.let { Triple(it[0], it[1], it[2]) }
        mob.mover.lookAt(floatArrayOf(x + 0.5f, y + WORK_LOOK_Y, z + 0.5f), WORK_LOOK, WORK_LOOK)
        trip.tick(mob, cx)
        if (!trip.reached) return
        if (soundTime > nextSound) {
            nextSound = soundWait(cx)
            soundTime = 0
            if (sound.isNotEmpty()) cx.acts += GoalAct.Sound(sound)
        }
        soundTime++
        if (composter) compost(mob, cx, floorOf3(trip.aim))
        worked++
        mob.dweller?.workedAt = cx.world.tick
        if (!arrived) {
            arrived = true
            onArrival.forEach(mob::runTrigger)
        }
    }

    /** Its use of its composter every so often while there, up to so many times a trip: emptying a full one, and filling it from what it has to spare. */
    private fun compost(mob: GoalMob, cx: GoalContext, at: IntArray) {
        val now = cx.world.tick
        fun wait() = (useWait.first + if (useWait.second > useWait.first) cx.random.nextInt(useWait.second - useWait.first) else 0).coerceAtLeast(0)
        if (nextUse == 0L) nextUse = now + wait()
        if (uses >= usesMax || now < nextUse) return
        val fill = if (canFill && perUse > 0) mob.compostable(keep)?.let { (slot, spare) -> slot to minOf(spare, perUse) } else null
        cx.acts += GoalAct.Compost(at[0], at[1], at[2], canEmpty, fill?.first, fill?.second ?: 0, sound)
        uses++
        nextUse = now + wait()
    }
}

private const val MINGLE_SCAN = 10
private const val MINGLE_LOOK = 30f
private const val MINGLE_SOUND = "haggle.yes"
private const val MINGLE_SOUND_MIN = 50
private const val MINGLE_SOUND_SPAN = 50

/** `behavior.mingle`: villagers meet at the bell and chat in pairs. */
class MingleGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val trip = PoiTrip(
        when (v.at("poi_type").text) { "bed" -> BED_POI; "jobsite" -> JOB_POI; else -> MEETING_POI },
        v.at("speed_multiplier").float(1f), v.at("timeout_cooldown").float(8f),
    )
    private val cooldown = (v.at("cooldown_time").float(0f) * TICKS).toInt()
    private val duration = (v.at("duration").float(1f) * TICKS).toInt()
    private val partnerKind = v.at("mingle_partner_type").text
    private val distance2 = v.at("mingle_distance").float(2f).let { it * it }
    private var waited = 0
    private var left = 0
    private var search = 0
    private var soundIn = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val was = waited++
        return was >= cooldown && trip.canUse(mob, cx)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val dweller = mob.dweller ?: return false
        if (left <= 0 || !trip.keep(mob)) return false
        return when (dweller.mingle) {
            MingleState.NONE -> !trip.reached
            MingleState.SEARCHING -> true
            MingleState.APPROACHING -> partnerIs(mob, cx, MingleState.PARTNERED, false)
            MingleState.PARTNERED -> partnerIs(mob, cx, MingleState.APPROACHING, false)
            MingleState.MINGLING -> partnerIs(mob, cx, MingleState.MINGLING, true)
        }
    }

    /** The partner is in [state] with this mob as its partner, and near enough if [near]. */
    private fun partnerIs(mob: GoalMob, cx: GoalContext, state: MingleState, near: Boolean): Boolean {
        val id = mob.dweller?.partner ?: return false
        val other = mob.mob(id)?.dweller ?: return false
        val at = cx.world.kin(id)?.feet ?: return false
        return other.mingle == state && other.partner == mob.id && (!near || distance2 > dist2(mob.mover.position, at))
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        trip.start(mob, cx)
        mob.dweller?.mingle = MingleState.NONE
        left = duration
        search = cooldown
        soundIn = MINGLE_SOUND_MIN + cx.random.nextInt(MINGLE_SOUND_SPAN)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        val dweller = mob.dweller
        if (dweller != null) {
            dweller.partner?.let { mob.mob(it)?.dweller }?.let {
                it.mingle = MingleState.NONE
                it.partner = null
            }
            if (dweller.mingle == MingleState.SEARCHING) dweller.lastPartner = null
            dweller.mingle = MingleState.NONE
            dweller.partner = null
        }
        waited = 0
        trip.stop(mob)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val dweller = mob.dweller ?: return
        trip.tick(mob, cx)
        val partner = dweller.partner?.let { cx.world.kin(it) }
        when (dweller.mingle) {
            MingleState.NONE -> if (trip.reached) {
                dweller.mingle = MingleState.SEARCHING
                mob.mover.stopNav()
            }
            MingleState.SEARCHING -> {
                if (search <= 0) {
                    dweller.mingle = MingleState.NONE
                    return
                }
                search--
                if (search % MINGLE_SCAN == 0) scan(mob, cx, dweller)
            }
            MingleState.APPROACHING -> {
                val other = partner ?: return
                if (distance2 <= dist2(mob.mover.position, other.feet)) {
                    if (mob.mover.nav.done) mob.mover.moveToMob(cx.finder, cx.terrain, other.feet, trip.speed)
                    return
                }
                dweller.mingle = MingleState.MINGLING
                mob.mob(other.id)?.dweller?.let {
                    it.mingle = MingleState.MINGLING
                    it.partner = mob.id
                }
                mob.mover.stopNav()
            }
            MingleState.PARTNERED -> {
                mob.mover.stopNav()
                partner?.let { mob.mover.lookAt(it.seen().eye, MINGLE_LOOK, MINGLE_LOOK) }
            }
            MingleState.MINGLING -> {
                left--
                partner?.let { mob.mover.lookAt(it.seen().eye, MINGLE_LOOK, MINGLE_LOOK) }
                if (soundIn > 0 && left % soundIn == 0) {
                    cx.acts += GoalAct.Sound(MINGLE_SOUND)
                    soundIn = MINGLE_SOUND_MIN + cx.random.nextInt(MINGLE_SOUND_SPAN)
                }
            }
        }
    }

    /** A look round the bell for another villager searching, which waits as this one walks over. */
    private fun scan(mob: GoalMob, cx: GoalContext, dweller: Dweller) {
        val poi = dweller.poi(MEETING_POI) ?: return
        val r = poi.radius
        val c = floatArrayOf(poi.x + 0.5f, poi.y + 0.5f, poi.z + 0.5f)
        val found = cx.world.kin.firstOrNull { kin ->
            val inside = (0..2).all { kin.feet[it] >= c[it] - r && kin.feet[it] <= c[it] + r }
            val other = if (inside && kin.id != mob.id && kin.kind == partnerKind && !kin.baby) mob.mob(kin.id)?.dweller else null
            other != null && other.mingle == MingleState.SEARCHING && other.lastPartner != mob.id && kin.id != dweller.lastPartner
        } ?: return
        if (!mob.mover.moveToMob(cx.finder, cx.terrain, found.feet, trip.speed)) return
        mob.mob(found.id)?.dweller?.let {
            it.lastPartner = it.partner
            it.mingle = MingleState.PARTNERED
            it.partner = mob.id
        }
        dweller.mingle = MingleState.APPROACHING
        dweller.lastPartner = dweller.partner
        dweller.partner = found.id
    }
}

/** The love hearts actor event. */
private const val LOVE_HEARTS = 21
private const val LOVE_SEARCH_XZ = 8f
private const val LOVE_SEARCH_Y = 3f
/** One tick in this many a villager looks for a mate. */
private const val LOVE_CHANCE = 500
/** The ticks the pair stay together before the baby. */
private const val LOVE_TIME = 300
private const val LOVE_NEAR2 = 2.25f
private const val LOVE_FOLLOW2 = 9f
private const val LOVE_WALK_SPEED = 0.25f
private const val LOVE_PATH_SPEED = 0.6f
private const val LOVE_LOOK_YAW = 10f
private const val LOVE_LOOK_PITCH = 30f
private const val LOVE_HEART_CHANCE = 35

/** A villager could breed: fed by a player, or with enough food on it. */
private fun ready(mob: GoalMob) = mob.dweller?.willing == true || mob.hasBreedFood

/** No village, or one with room for a baby. */
private fun villageOk(mob: GoalMob) = mob.traits.dweller == null || mob.dweller?.wantsBabies == true

private fun pathEndsUnder(mob: GoalMob, at: FloatArray): Boolean {
    val end = mob.mover.nav.end() ?: return false
    return end.x == floor(at[0]).toInt() && end.z == floor(at[2]).toInt()
}

/** `behavior.receive_love`: the one asked walks to the other, hearts showing. */
class ReceiveLoveGoal : Goal(MOVE or LOOK) {
    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.dweller?.lovePartner != null && mob.dweller?.loveLeader == false

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val partner = mob.dweller?.lovePartner?.let { cx.world.kin(it) } ?: return
        mob.mover.lookAt(partner.seen().eye, LOVE_LOOK_YAW, LOVE_LOOK_PITCH)
        if (dist2(mob.mover.position, partner.feet) > LOVE_FOLLOW2) mob.mover.moveToMob(cx.finder, cx.terrain, partner.feet, LOVE_WALK_SPEED)
        if (cx.random.nextInt(LOVE_HEART_CHANCE) == 0) cx.acts += GoalAct.ActorEvent(LOVE_HEARTS)
    }
}

/**
 * `behavior.make_love`: a grown villager now and then pairs up with
 * another near it, where their village has room, one of them with food
 * enough or fed, and after a while together they have a baby.
 */
class MakeLoveGoal : Goal(MOVE or LOOK) {
    private var timer = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val dweller = mob.dweller ?: return false
        if (dweller.lovePartner != null && !dweller.loveLeader || mob.traits.baby) return false
        if (cx.random.nextInt(LOVE_CHANCE) != 0 || !villageOk(mob)) return false
        val partner = find(mob, cx) ?: return false
        dweller.lovePartner = partner
        dweller.loveLeader = true
        mob.mob(partner)?.dweller?.let {
            it.lovePartner = mob.id
            it.loveLeader = false
        }
        return true
    }

    /** One already paired with it, or the nearest free one it can walk to. */
    private fun find(mob: GoalMob, cx: GoalContext): Long? {
        val b = mob.mover.bounds()
        val low = floatArrayOf(b[0] - LOVE_SEARCH_XZ, b[1] - LOVE_SEARCH_Y, b[2] - LOVE_SEARCH_XZ)
        val high = floatArrayOf(b[3] + LOVE_SEARCH_XZ, b[4] + LOVE_SEARCH_Y, b[5] + LOVE_SEARCH_XZ)
        var best: Pair<Long, Float>? = null
        for (other in cx.world.kin) {
            val ob = floatArrayOf(other.feet[0] - other.width / 2, other.feet[1], other.feet[2] - other.width / 2, other.feet[0] + other.width / 2, other.feet[1] + other.height, other.feet[2] + other.width / 2)
            val touches = (0..2).all { ob[it] <= high[it] && ob[it + 3] >= low[it] }
            if (other.id == mob.id || other.kind != mob.identifier || !touches) continue
            val them = mob.mob(other.id) ?: continue
            val theirs = them.dweller ?: continue
            if (theirs.lovePartner != null) {
                if (theirs.lovePartner == mob.id) return other.id
                continue
            }
            val d = dist2(other.feet, mob.mover.position)
            if (best != null && d > best.second || other.baby || !ready(them)) continue
            if (!mob.mover.moveToMob(cx.finder, cx.terrain, other.feet, LOVE_PATH_SPEED) || !pathEndsUnder(mob, other.feet)) continue
            best = other.id to d
        }
        return best?.first
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val dweller = mob.dweller ?: return false
        if (timer < 0 || mob.traits.baby || !villageOk(mob)) return false
        val id = dweller.lovePartner ?: return false
        val partner = mob.mob(id)?.takeIf(::ready) ?: return false
        val feet = cx.world.kin(id)?.feet ?: return false
        if (dist2(mob.mover.position, feet) <= LOVE_NEAR2 || pathEndsUnder(mob, feet)) return partner.dweller != null
        return mob.mover.moveToMob(cx.finder, cx.terrain, feet, LOVE_PATH_SPEED) && pathEndsUnder(mob, feet)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = LOVE_TIME
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        val dweller = mob.dweller ?: return
        dweller.lovePartner?.let { mob.mob(it)?.dweller }?.lovePartner = null
        dweller.lovePartner = null
        dweller.loveLeader = false
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        timer--
        val dweller = mob.dweller ?: return
        val id = dweller.lovePartner ?: return
        val kin = cx.world.kin(id) ?: return
        val partner = mob.mob(id) ?: return
        mob.mover.lookAt(kin.seen().eye, LOVE_LOOK_YAW, LOVE_LOOK_PITCH)
        if (timer == 0 && dist2(mob.mover.position, kin.feet) <= LOVE_NEAR2) {
            cx.acts += GoalAct.VillagerBaby(id)
            partner.dweller?.let { theirs ->
                if (!theirs.willing) partner.eatBreedFood()
                theirs.willing = false
            }
            if (!dweller.willing) mob.eatBreedFood()
            dweller.willing = false
        }
        if (cx.random.nextInt(LOVE_HEART_CHANCE) == 0) cx.acts += GoalAct.ActorEvent(LOVE_HEARTS)
    }
}

/** The restriction goals' search: 16 across, 7 up or down. */
private const val TOWARDS_XZ = 16
private const val TOWARDS_Y = 7

/** `behavior.move_towards_dwelling_restriction`: back towards its village when outside the box round its places, to a random spot that way. */
class TowardsVillageGoal(v: JsonElement?) : Goal(MOVE) {
    private val speed = v.at("speed_multiplier").float(1f)
    private var to = FloatArray(3)

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.dweller?.lovePartner != null) return false
        val b = mob.dweller?.bounds ?: return false
        val p = mob.mover.position
        if ((0..2).all { p[it] >= b[it] && p[it] <= b[it + 3] }) return false
        val towards = FloatArray(3) { floor(b[it] + (b[it + 3] - b[it]) * 0.5f) - p[it] }
        to = mob.randomPosition(cx, TOWARDS_XZ, TOWARDS_Y, towards) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }
}

/** The hide goal's repath interval, the failed trips after which its own bed is skipped, and those after which the call to hide ends. */
private const val HIDE_REPATH = 40
private const val HIDE_MAX_TRIES = 2
private const val HIDE_MAX_FAILED = 3

/**
 * `behavior.hide`: a villager runs to its bed, as a bell rung near it
 * calls it to, staying there a while. Raids, which keep villagers hiding
 * while they go on, don't come to Kore yet.
 */
class HideGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val kind = when (v.at("poi_type").text) {
        "jobsite" -> JOB_POI
        "bed", null -> BED_POI
        else -> MEETING_POI
    }
    private val trip = PoiTrip(kind, v.at("speed_multiplier").float(1f), v.at("timeout_cooldown").float(8f)).also { it.repath = HIDE_REPATH }
    private val duration = (v.at("duration").float(1f) * TICKS).toInt()
    private var failed = 0

    init {
        trip.maxStay = duration
    }

    /** Its own place while it can get there, else its village's nearest free bed. */
    private fun lookup(mob: GoalMob, cx: GoalContext): PoiView? {
        val dweller = mob.dweller ?: return null
        dweller.poi(kind)?.takeIf { failed < HIDE_MAX_TRIES }?.let { poi ->
            if (cx.finder.find(mob.mover.pathSettings(), poi.corner) != null) return poi
        }
        return if (kind == BED_POI) dweller.freeBed else null
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val dweller = mob.dweller ?: return false
        if (!mob.traits.hasComponent(HIDE)) return false
        // A villager trading with a player doesn't hide.
        if (mob.tradingWith != null) {
            if (dweller.hideTriggered && trip.stay++ >= trip.maxStay) {
                dweller.hiding = false
                dweller.hideTriggered = false
                trip.stay = 0
            }
            return false
        }
        if (!dweller.hideTriggered) {
            dweller.hiding = false
            return false
        }
        if (!trip.canStart(cx)) return false
        val poi = lookup(mob, cx) ?: return false
        return trip.begin(mob, cx, poi)
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = trip.keepLite()

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.mover.moveTo(cx.finder, cx.terrain, trip.aim, trip.speed)
        trip.last = floorOf3(mob.mover.position)
        trip.cooldown = 0
        trip.tries = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        val dweller = mob.dweller
        val reset = when {
            dweller?.hiding == true -> true
            dweller?.hideTriggered == true -> trip.stay > trip.maxStay || failed > HIDE_MAX_FAILED || false.also { failed++ }
            else -> failed > HIDE_MAX_FAILED
        }
        if (reset && dweller != null) {
            dweller.hiding = false
            dweller.hideTriggered = false
            failed = 0
        }
        mob.mover.stopNav()
        trip.tries = 0
        trip.useBox = false
        trip.stay = 0
        trip.maxStay = duration
    }

    override fun tick(mob: GoalMob, cx: GoalContext) = trip.tick(mob, cx)

    private companion object {
        const val HIDE = "minecraft:hide"
    }
}

/** move_indoors' numbers: the squared distance within which it paths straight to its bed, the step towards a far one, and a dry mob's look for cover. */
private const val INDOORS_BED_REACH2 = 256f
private const val INDOORS_TOWARDS_XZ = 14
private const val INDOORS_TOWARDS_Y = 3
private const val INDOORS_COVER_ODDS = 80
private const val INDOORS_COVER_TRIES = 8
private const val INDOORS_COVER_XZ = 8
private const val INDOORS_COVER_Y = 1
private const val INDOORS_NEAR = 2f

/** `behavior.move_indoors`: a villager caught in the rain goes to its bed, or now and then, out of it, to a covered spot nearby. */
class MoveIndoorsGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    private val speed = v.at("speed_multiplier").float(0f)
    private val timeout = (abs(v.at("timeout_cooldown").float(0f)) * TICKS).toInt()
    private var waiting = false
    private var waited = 0
    private var target: PoiView? = null
    private var start: IntArray? = null

    private fun rainOver(cx: GoalContext) = cx.world.raining
    private fun rainOn(mob: GoalMob, cx: GoalContext): Boolean {
        val at = floorOf3(mob.mover.position)
        return cx.world.raining && cx.terrain.seesSky(at[0], at[1], at[2])
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (waiting && waited < timeout) {
            waited++
            return false
        }
        waiting = false
        val dweller = mob.dweller ?: return false
        if (dweller.lovePartner != null || cx.world.nether || !rainOver(cx)) return false
        target = dweller.poi(BED_POI) ?: dweller.freeBed
        return target != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !waiting && (rainOver(cx) || !mob.mover.nav.done)

    override fun start(mob: GoalMob, cx: GoalContext) {
        waited = 0
        waiting = false
        path(mob, cx)
        start = floorOf3(mob.mover.position)
    }

    /** In the rain to its bed, by a step towards it when it's more than 16 blocks off; dry, one tick in 80, to a covered spot, without passing doors. */
    private fun path(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        if (rainOn(mob, cx)) {
            val bed = target ?: return
            val centre = floatArrayOf(bed.x + 0.5f, bed.y + 0.5f, bed.z + 0.5f)
            val moved = if (dist2(m.position, bed.corner) <= INDOORS_BED_REACH2) {
                m.moveTo(cx.finder, cx.terrain, centre, speed)
            } else {
                val towards = FloatArray(3) { centre[it] - m.position[it] }
                val to = mob.randomPosition(cx, INDOORS_TOWARDS_XZ, INDOORS_TOWARDS_Y, towards) ?: return
                m.moveTo(cx.finder, cx.terrain, to, speed)
            }
            waiting = stuck(m, moved)
            return
        }
        if (cx.random.nextInt(INDOORS_COVER_ODDS) != 0) return
        repeat(INDOORS_COVER_TRIES) {
            val to = mob.randomPosition(cx, INDOORS_COVER_XZ, INDOORS_COVER_Y) ?: return@repeat
            val at = floorOf3(to)
            if (cx.terrain.seesSky(at[0], at[1], at[2]) || !cx.terrain.clearBetween(m.eye(), to)) return@repeat
            val flags = m.nav.flags
            m.nav.flags = flags and PathFlags.CAN_PASS_DOORS.inv()
            m.moveTo(cx.finder, cx.terrain, to, speed)
            m.nav.flags = flags
        }
    }

    /** No path, or one from where the last began. */
    private fun stuck(m: Mover, moved: Boolean): Boolean {
        val begin = m.nav.heldStart()?.takeIf { moved } ?: return true
        if (!begin.contentEquals(start)) {
            start = begin
            return false
        }
        return true
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        waited = 0
        target = null
        start = null
    }

    /** At its bed, or near the path's end, out of the rain, it's done; a finished path gets a new one. */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val m = mob.mover
        val bed = target?.takeIf { cx.terrain.block(it.x, it.y, it.z)?.name == BED }
        val there = if (bed != null) overlaps(bed.box, m.bounds()) else {
            val end = m.nav.end()
            end != null && !m.nav.done && INDOORS_NEAR * INDOORS_NEAR > dist2(floatArrayOf(end.x + 0.5f, end.y + 0.5f, end.z + 0.5f), m.position)
        }
        if (there && !rainOn(mob, cx)) stop(mob, cx)
        if (m.nav.done) path(mob, cx)
    }
}
