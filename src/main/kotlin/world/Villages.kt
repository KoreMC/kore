package org.koremc.world

import org.koremc.entity.BED_POI
import org.koremc.entity.JOB_POI
import org.koremc.entity.MEETING_POI
import org.koremc.entity.POI_KINDS
import org.koremc.entity.PoiView
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Villages, after Basalt's port of the game's VillageManager: the places
 * villagers claim (beds, bells and job sites), found by scanning round
 * each dweller, a bed founding a village where none is near, the rest
 * joining the nearest; and every so often the claims, which give a
 * villager a bed, a bell and a job site, and with the job site its
 * profession, which it loses with the site unless it has traded.
 *
 * Kore doesn't save villages: they're found again from their blocks as
 * their villagers look about, and a villager that has traded keeps its
 * profession all the same.
 */

/** How many dwellers may wait for a scan, and how many blocks a scan reads a tick. */
private const val QUERY_LIMIT = 64
private const val SCAN_PER_TICK = 1024
/** The scan box round a dweller: x and z from -16 to +15, y from -4 to +3. */
private const val SCAN_XZ = 16
private const val SCAN_BELOW = 4
private const val SCAN_ABOVE = 3
/** How far a place or a dweller looks for a village to join, and how far past a village's size a bed founds one of its own. */
private const val JOIN_RANGE = 64f
private const val FOUND_MARGIN = 16f
/** Claims run on ticks where tick % 30 == 15. */
private const val CLAIM_EVERY = 30L
private const val CLAIM_AT = 15L
/** How long a dweller stays without coming near, and how near counts. */
private const val INACTIVE_TICKS = 24_000L
private const val NEAR_RANGE = 48f
/** How long a village with no beds or dwellers lasts. */
private const val DEAD_TICKS = 120
private const val RADIUS_SCALE = 0.6f
/** The level event that shows a particle, and the particles: happy villagers over a claim, angry ones over a loss, which says no. */
const val PARTICLE_EVENT = 2009
private const val HAPPY_PARTICLE = 41
private const val HAPPY_COUNT = 4
private const val ANGRY_PARTICLE = 40
private const val LOST_COUNT = 5
private const val LOST_SOUND = "haggle.no"
private const val UNSKILLED = "minecraft:become_unskilled"
private const val INHABITANT = "inhabitant"

/** One kind of place: who uses it (the profession, for a job site), its kind, how many it takes, its weight in a random pick of jobs, how near counts, its sound, and the events it runs on its claimer. */
class PoiDef(
    val name: String, val kind: Int, val capacity: Int, val weight: Int, val radius: Float, val useBox: Boolean,
    val sound: String, val initEvent: String, val endEvent: String,
)

private fun job(name: String, weight: Int, sound: String, event: String) = PoiDef(name, JOB_POI, 1, weight, 2f, false, sound, event, UNSKILLED)

private val BED_DEF = PoiDef("villager", BED_POI, 1, 1, 0.75f, true, "", "", "")
private val BELL_DEF = PoiDef("villager", MEETING_POI, 20, 1, 7f, false, "", "", "")
private val ARMORER = job("armorer", 5, "block.blastfurnace.fire_crackle", "minecraft:become_armorer")
private val BUTCHER = job("butcher", 5, "block.smoker.smoke", "minecraft:become_butcher")
private val JOB_SITES = mapOf(
    "minecraft:composter" to job("farmer", 1, "block.composter.fill", "minecraft:become_farmer"),
    "minecraft:lectern" to job("librarian", 8, "item.book.put", "minecraft:become_librarian"),
    "minecraft:grindstone" to job("weaponsmith", 5, "block.grindstone.use", "minecraft:become_weaponsmith"),
    "minecraft:fletching_table" to job("fletcher", 5, "block.fletching_table.use", "minecraft:become_fletcher"),
    "minecraft:cartography_table" to job("cartographer", 6, "block.cartography_table.use", "minecraft:become_cartographer"),
    "minecraft:brewing_stand" to job("cleric", 8, "potion.brewed", "minecraft:become_cleric"),
    "minecraft:smithing_table" to job("toolsmith", 5, "block.smithing_table.use", "minecraft:become_toolsmith"),
    "minecraft:cauldron" to job("leatherworker", 5, "bucket.fill.water", "minecraft:become_leatherworker"),
    "minecraft:barrel" to job("fisherman", 3, "block.barrel.open", "minecraft:become_fisherman"),
    "minecraft:loom" to job("shepherd", 3, "block.loom.use", "minecraft:become_sheperd"),
    "minecraft:stonecutter_block" to job("mason", 3, "block.stonecutter.use", "minecraft:become_mason"),
    "minecraft:blast_furnace" to ARMORER, "minecraft:lit_blast_furnace" to ARMORER,
    "minecraft:smoker" to BUTCHER, "minecraft:lit_smoker" to BUTCHER,
)

/** The place a block is, if any: a bed by its head only. */
fun poiOf(block: org.koremc.registry.BlockState?): PoiDef? = when (block?.name) {
    null -> null
    "minecraft:bed" -> BED_DEF.takeIf { (block.properties["head_piece_bit"] as? Boolean) == true || (block.properties["head_piece_bit"] as? Number)?.toInt() == 1 }
    "minecraft:bell" -> BELL_DEF
    else -> JOB_SITES[block.name]
}

private class Poi(val at: BlockPos, val def: PoiDef) {
    /** Those who claimed it, in order. */
    val owners = mutableListOf<Long>()
    val full get() = owners.size >= def.capacity
    fun view() = PoiView(at.x, at.y, at.z, def.radius, def.useBox, def.sound)
}

private class Member(val id: Long, var seen: Long, val role: String) {
    /** Its claims, by kind. */
    val pois = arrayOfNulls<BlockPos>(POI_KINDS)
}

/** One village: its places and its dwellers, and the box round its places. */
class Village(val id: Long) {
    private val pois = List(POI_KINDS) { mutableListOf<Poi>() }
    private val members = mutableListOf<Member>()
    internal var dead = 0
    private var min = BlockPos(0, 0, 0)
    private var max = BlockPos(0, 0, 0)

    val beds get() = pois[BED_POI].size
    val bells get() = pois[MEETING_POI].map { it.at }
    val jobSites get() = pois[JOB_POI].map { it.at }
    val dwellers get() = members.map { it.id }
    val inhabitants get() = members.count { it.role == INHABITANT }

    fun centre() = floatArrayOf((min.x + max.x + 1) / 2f, (min.y + max.y + 1) / 2f, (min.z + max.z + 1) / 2f)

    /** Its rough size: 0.6 of its half width and half depth. */
    fun radius() = ((max.x - min.x + 1) / 2f + (max.z - min.z + 1) / 2f) * RADIUS_SCALE

    fun bounds() = floatArrayOf(min.x.toFloat(), min.y.toFloat(), min.z.toFloat(), max.x + 1f, max.y + 1f, max.z + 1f)

    internal fun inside(at: BlockPos) = at.x in min.x..max.x && at.y in min.y..max.y && at.z in min.z..max.z

    internal fun grow() {
        val all = pois.flatten().map { it.at }
        val first = all.firstOrNull() ?: return
        var (lx, ly, lz) = Triple(first.x, first.y, first.z)
        var (hx, hy, hz) = Triple(first.x, first.y, first.z)
        for (at in all) {
            lx = minOf(lx, at.x); ly = minOf(ly, at.y); lz = minOf(lz, at.z)
            hx = maxOf(hx, at.x); hy = maxOf(hy, at.y); hz = maxOf(hz, at.z)
        }
        min = BlockPos(lx, ly, lz)
        max = BlockPos(hx, hy, hz)
    }

    private fun member(id: Long) = members.find { it.id == id }
    private fun poi(kind: Int, at: BlockPos) = pois[kind].find { it.at == at }

    internal fun addPoi(at: BlockPos, def: PoiDef) {
        pois[def.kind] += Poi(at, def)
        grow()
    }

    internal fun join(id: Long, now: Long, role: String) {
        if (member(id) == null) members += Member(id, now, role)
    }

    /** Gives [mob] its village and claims as the village has them, and marks it near if it is. */
    internal fun sync(mob: Mob, now: Long) {
        val dweller = mob.dweller ?: return
        dweller.wantsBabies = maxOf(1, beds) > inhabitants
        val p = mob.position
        dweller.freeBed = pois[BED_POI].filter { !it.full }.minByOrNull { distance(it.at.middle(), p) }?.view()
        val member = member(mob.id) ?: return dweller.forget()
        val c = centre()
        val (dx, dz) = (c[0] - p.x) to (c[2] - p.z)
        if (dx * dx + dz * dz <= (radius() + NEAR_RANGE).let { it * it }) member.seen = now
        dweller.village = id
        dweller.bounds = bounds()
        for (kind in 0 until POI_KINDS) dweller.setPoi(kind, member.pois[kind]?.let { poi(kind, it) }?.view())
    }

    /** Drops the places whose block isn't theirs any more, taking them from their owners. */
    internal fun checkPois(world: FlatWorld, villages: Villages): Boolean {
        val gone = pois.flatten().filter { poi -> world.loaded(poi.at) && poiOf(world.stateAt(poi.at)) !== poi.def }
        for (poi in gone) {
            for (id in poi.owners) {
                member(id)?.pois?.set(poi.def.kind, null)
                world.mobWith(id)?.let { villages.lose(it, poi.def.kind, poi.def.endEvent) }
            }
            pois[poi.def.kind].remove(poi)
            villages.known -= poi.at
        }
        return gone.isNotEmpty()
    }

    /** Drops the dwellers that haven't come near for a day, or are gone. */
    internal fun dropInactive(world: FlatWorld, now: Long, villages: Villages): Boolean {
        val gone = members.filter { now - it.seen > INACTIVE_TICKS || world.mobWith(it.id)?.dead != false }
        for (member in gone) {
            members.remove(member)
            forget(member)
            if (villages.byDweller[member.id] == id) villages.byDweller -= member.id
        }
        return gone.isNotEmpty()
    }

    private fun forget(member: Member) {
        for ((kind, claim) in member.pois.withIndex()) claim?.let { poi(kind, it) }?.owners?.remove(member.id)
    }

    /** Takes everyone out, as the village goes. */
    internal fun disband(world: FlatWorld, villages: Villages) {
        for (member in members) {
            forget(member)
            villages.byDweller -= member.id
            world.mobWith(member.id)?.dweller?.forget()
        }
        members.clear()
        pois.flatten().forEach { villages.known -= it.at }
    }

    /**
     * Hands free places to its dwellers: a bed and a bell to any, and a
     * job site to a grown villager that isn't a nitwit: its profession's,
     * if it has one, else, unless it has traded, a random free one, the
     * more likely by its weight. A job site gives its profession, its
     * event turning it into one, and the claim shows happy particles.
     */
    internal fun claim(world: FlatWorld, villages: Villages, random: Random): Boolean {
        var changed = false
        for (member in members.toList()) {
            for (kind in 0 until POI_KINDS) {
                if (member.pois[kind] != null) continue
                val mob = world.mobWith(member.id)?.takeIf { !it.dead } ?: break
                val dweller = mob.dweller ?: break
                val wantsJob = !mob.baby && member.role == INHABITANT && "nitwit" !in mob.traits.families
                val profession = dweller.profession(mob.traits.dweller)
                val pick = when {
                    kind != JOB_POI -> pois[kind].firstOrNull { !it.full }
                    !wantsJob -> null
                    profession != null -> pois[JOB_POI].firstOrNull { !it.full && it.def.name == profession }
                    mob.trading.locked -> null
                    else -> weightedJob(random)
                } ?: continue
                pick.owners += member.id
                member.pois[kind] = pick.at
                dweller.setPoi(kind, pick.view())
                if (kind == JOB_POI && !mob.trading.locked) dweller.profession = pick.def.name
                if (pick.def.initEvent.isNotEmpty()) villages.events += mob.id to pick.def.initEvent
                repeat(HAPPY_COUNT) { villages.particles += HAPPY_PARTICLE to villages.bodySpot(mob, random) }
                changed = true
            }
        }
        return changed
    }

    private fun weightedJob(random: Random): Poi? {
        val free = pois[JOB_POI].filter { !it.full }
        val total = free.sumOf { maxOf(0, it.def.weight) }
        if (total <= 0) return null
        var n = random.nextInt(total)
        for (poi in free) {
            n -= maxOf(0, poi.def.weight)
            if (n < 0) return poi
        }
        return null
    }

    /** It ends once it's had no beds or no dwellers for long enough. */
    internal fun dying(): Boolean {
        if (beds == 0 || members.isEmpty()) return ++dead >= DEAD_TICKS
        dead = 0
        return false
    }
}

private fun BlockPos.middle() = Vec3(x + 0.5f, y.toFloat(), z + 0.5f)
private fun distance(a: Vec3, b: Vec3) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))

/** One dimension's villages. */
class Villages {
    val all = mutableListOf<Village>()
    internal val byDweller = HashMap<Long, Long>()
    /** The place blocks the villages hold. */
    internal val known = HashSet<BlockPos>()
    private val queue = ArrayDeque<Pair<Long, BlockPos>>()
    private var scan: Pair<Long, BlockPos>? = null
    private var cursor = 0
    private var lastId = 0L
    /** What the last tick did, for those about: the events run on dwellers, the particles shown, and where a loss said no. */
    internal val events = mutableListOf<Pair<Long, String>>()
    internal val particles = mutableListOf<Pair<Int, Vec3>>()
    internal val sounds = mutableListOf<Long>()

    fun village(id: Long) = all.find { it.id == id }

    /** The village whose box holds a point, if any. */
    fun villageAt(at: BlockPos) = all.find { it.inside(at) }

    private fun closest(at: Vec3, limit: Float): Pair<Village, Float>? {
        var best: Pair<Village, Float>? = null
        for (village in all) {
            val c = village.centre()
            val d = distance(Vec3(c[0], c[1], c[2]), at)
            if (d <= (best?.second ?: limit)) best = village to d
        }
        return best
    }

    /** A random point over a dweller, where its claim's particles show. */
    internal fun bodySpot(mob: Mob, random: Random): Vec3 {
        val w = mob.width
        return Vec3(mob.position.x + random.nextFloat() * w * 2 - w, mob.position.y + random.nextFloat() * mob.height + 1f, mob.position.z + random.nextFloat() * w * 2 - w)
    }

    /**
     * A dweller's check-in, every few seconds: it asks for a scan round it
     * if it looks for places, joins the nearest village if it may move and
     * has none, and gets its village and claims as the village has them.
     */
    internal fun dwellerTick(mob: Mob, now: Long) {
        val config = mob.traits.dweller ?: return
        val dweller = mob.dweller ?: return
        if (config.canFindPoi) submit(mob.id, mob.position.toBlockPos())
        if (mob.id !in byDweller) {
            val joined = dweller.village?.let(::village) ?: closest(mob.position, JOIN_RANGE)?.first?.takeIf { config.canMigrate }
            if (joined != null) {
                joined.join(mob.id, now, config.role)
                byDweller[mob.id] = joined.id
            }
        }
        val village = byDweller[mob.id]?.let(::village) ?: return dweller.forget()
        village.sync(mob, now)
    }

    private fun submit(id: Long, at: BlockPos) {
        if (queue.size < QUERY_LIMIT && scan?.first != id && queue.none { it.first == id }) queue.addLast(id to at)
    }

    /** A loaded dweller's place going: it forgets it, and its profession unless it has traded, and shows its anger. */
    internal fun lose(mob: Mob, kind: Int, end: String) {
        val dweller = mob.dweller ?: return
        dweller.setPoi(kind, null)
        if (!(mob.trading.locked && dweller.profession(mob.traits.dweller) != null)) {
            dweller.profession = null
            if (end.isNotEmpty()) events += mob.id to end
        }
        repeat(LOST_COUNT) { particles += ANGRY_PARTICLE to bodySpot(mob, Random.Default) }
        sounds += mob.id
    }

    /** The villages' tick: a step of the scan under way, then each village: its places, and every 30 ticks its dwellers and claims. */
    internal fun tick(world: FlatWorld, now: Long, random: Random) {
        scanStep(world, random)
        for (village in all.toList()) {
            var changed = village.checkPois(world, this)
            if (now % CLAIM_EVERY == CLAIM_AT) {
                changed = village.dropInactive(world, now, this) or changed
                changed = village.claim(world, this, random) or changed
            }
            if (changed) village.grow()
            if (village.dying()) {
                village.disband(world, this)
                all.remove(village)
            }
        }
    }

    /** Up to 1024 blocks of the scan under way. */
    private fun scanStep(world: FlatWorld, random: Random) {
        if (scan == null) {
            scan = queue.removeFirstOrNull() ?: return
            cursor = 0
        }
        val centre = scan?.second ?: return
        val side = 2 * SCAN_XZ
        val height = SCAN_BELOW + SCAN_ABOVE + 1
        val total = side * height * side
        val end = minOf(cursor + SCAN_PER_TICK, total)
        while (cursor < end) {
            val i = cursor++
            val at = BlockPos(centre.x - SCAN_XZ + i % side, centre.y - SCAN_BELOW + (i / side) % height, centre.z - SCAN_XZ + i / (side * height))
            if (at in known || !world.loaded(at)) continue
            poiOf(world.stateAt(at))?.let { found(at, it, random) }
        }
        if (cursor >= total) scan = null
    }

    /** A place a scan found: a bed founds a village unless one is near, and the rest join the nearest. */
    private fun found(at: BlockPos, def: PoiDef, random: Random) {
        val closest = closest(at.middle(), JOIN_RANGE)
        var village = closest?.first
        val far = closest != null && closest.second > closest.first.radius() + FOUND_MARGIN && closest.first.beds > 0 && !closest.first.inside(at)
        if (def.kind == BED_POI && (closest == null || far)) village = Village(++lastId).also { all += it }
        village?.addPoi(at, def) ?: return
        known += at
    }
}
