package org.koremc.world

import org.koremc.registry.AIR
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import kotlin.math.floor
import kotlin.random.Random

/*
 * Armour stands, as Basalt ported BDS 1.26.60's ArmorStand: placed from
 * their item facing back at the player, dressed and undressed by a click
 * at the height of the slot, turned through their thirteen poses by a
 * sneaking click or a redstone signal, wobbled by a hit and broken by a
 * second within a quarter second, burnt by fire and blown apart.
 */

const val ARMOR_STAND = "minecraft:armor_stand"

/** What commands call one. */
const val STAND_NAME = "Armor Stand"

/** Poses go round 0 to 12. */
const val STAND_POSES = 13

/** Its box: half a block across, just under two high. */
const val STAND_HALF_WIDTH = 0.25f
const val STAND_HEIGHT = 1.975f

/** Its health, which only fire takes from. */
private const val STAND_HEALTH = 6f

/** A second hit within this many ticks of the first breaks it. */
private const val HIT_WINDOW = 5L

/** The wobble a first hit starts, and the structural value BDS sets with it. */
const val STAND_WOBBLE_TICKS = 10
const val STAND_STRUCTURAL = -10

/** Fire sets it burning this long; standing in fire costs it this much health a tick, and burning this much each second. */
private const val FIRE_TICKS = 100
private const val IN_FIRE_BURN = 0.05f
private const val BURN = 1f
private const val BURN_EVERY = 20

/** Its own item drops this far above its feet, and what's thrown out can't be picked up for this long. */
private const val DROP_UP = 1f
private const val DROP_PICKUP_DELAY = 10

/** How a stand falls, as a mob does. */
private const val GRAVITY = 0.08f
private const val DRAG = 0.98f
private const val GROUND_DRAG = 0.5f

/** A fall this far or more is one it lands hard from, and BDS plays its fall. */
private const val HARD_FALL = 3f

/** The highest clicked height still read as from its feet: the client's click may be a world position. */
private const val AIM_RELATIVE = 2.5f

/** Where on a stand something's worn or held. */
enum class StandSlot { HEAD, CHEST, LEGS, FEET, MAINHAND, OFFHAND }

/** An armour stand, at [position], its feet, facing [yaw]. */
class ArmorStand internal constructor(val id: Long, val position: FloatArray, var yaw: Float) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    /** What it wears, head to feet. */
    val armour = arrayOfNulls<ItemStack>(4)
    var mainhand: ItemStack? = null
    var offhand: ItemStack? = null
    var pose = 0
        internal set

    /** The last redstone signal it took a pose from. */
    internal var lastSignal = 0

    /** The tick of its last wobbling hit. */
    internal var lastHit: Long? = null

    /** The wobble's ticks left, and BDS's hurt direction, turned over each wobble. */
    var hurt = 0
        internal set
    var hurtDirection = 1
        internal set
    internal var health = STAND_HEALTH
    var fireTicks = 0
        internal set
    var nameTag: String? = null

    internal val velocity = FloatArray(3)
    internal var onGround = false
    internal var fallDistance = 0f

    /** What changed this tick, for those who see it: where it is, its pose, its wobble, what it wears or holds, and whether it burns. */
    var shifted = false
        internal set
    var posed = false
        internal set
    var wobbled = false
        internal set
    var dressed = false
        internal set
    var fireChanged = false
        internal set

    val at get() = Vec3(position[0], position[1], position[2])

    internal val box get() = Box.of(at, 2 * STAND_HALF_WIDTH, STAND_HEIGHT)

    val burning get() = fireTicks > 0

    /** What's on it in [slot]. */
    operator fun get(slot: StandSlot): ItemStack? = when (slot) {
        StandSlot.MAINHAND -> mainhand
        StandSlot.OFFHAND -> offhand
        else -> armour[slot.ordinal]
    }

    operator fun set(slot: StandSlot, stack: ItemStack?) {
        when (slot) {
            StandSlot.MAINHAND -> mainhand = stack
            StandSlot.OFFHAND -> offhand = stack
            else -> armour[slot.ordinal] = stack
        }
        dressed = true
    }

    internal fun turnTo(to: Int) {
        pose = to.mod(STAND_POSES)
        posed = true
    }

    /** The pose a redstone [signal] puts it in, when the signal changed: signal - 1, up to 12. Whether it took one. */
    internal fun signal(signal: Int): Boolean {
        if (signal <= 0) {
            lastSignal = 0
            return false
        }
        val changed = signal != lastSignal
        lastSignal = signal
        val to = minOf(signal, STAND_POSES) - 1
        if (!changed || to == pose) return false
        turnTo(to)
        return true
    }

    /** Clears what changed, once those who see it have been told. */
    fun shown() {
        shifted = false
        posed = false
        wobbled = false
        dressed = false
        fireChanged = false
    }

    /** Puts it back in the pose it was saved in, and the signal it last took one from. */
    internal fun restorePose(saved: Int, signal: Int) {
        pose = saved.mod(STAND_POSES)
        lastSignal = signal
    }

    /** Moves it, feet first, to [to], as a command does. */
    fun teleport(to: Vec3) {
        position[0] = to.x
        position[1] = to.y
        position[2] = to.z
        velocity.fill(0f)
        fallDistance = 0f
        shifted = true
    }

    internal fun setOnFire(ticks: Int) {
        if (ticks <= 0) return
        if (fireTicks == 0) fireChanged = true
        fireTicks = maxOf(fireTicks, ticks)
    }
}

/** The armour slot, head to feet, that the item called [item] is worn in, or null if it's held instead. */
fun wornSlotOf(item: String): Int? = when {
    item.endsWith("_helmet") || item == "minecraft:carved_pumpkin" || item.endsWith("_skull") || item.endsWith("_head") -> 0
    item.endsWith("_chestplate") || item == "minecraft:elytra" -> 1
    item.endsWith("_leggings") -> 2
    item.endsWith("_boots") -> 3
    else -> null
}

/**
 * The slot an empty hand reaches at [height] above a stand's feet, in BDS's
 * order of tests: feet, chest (the main hand first when it holds
 * something), legs, head. Null below its feet.
 */
fun ArmorStand.slotAt(height: Float): StandSlot? = when {
    height >= 0.1f && height < 0.55f -> StandSlot.FEET
    height >= 0.9f && height < 1.6f && mainhand != null -> StandSlot.MAINHAND
    height >= 0.9f && height < 1.6f -> StandSlot.CHEST
    height >= 0.4f && height < 1.2f -> StandSlot.LEGS
    height >= 1.6f -> StandSlot.HEAD
    else -> null
}

/** Where a held [item] goes on a stand: something worn into its armour slot, anything else in the hand. */
fun standSlotFor(item: String): StandSlot = wornSlotOf(item)?.let { StandSlot.entries[it] } ?: StandSlot.MAINHAND

/** What a player's click on a stand did. */
sealed interface StandUse {
    /** A sneaking click turned its pose on by one. */
    data object Posed : StandUse

    /** One of what they hold went on, and the rest stays in their hand; in creative, nothing's taken. */
    data class PutOne(val usedUp: Boolean) : StandUse

    /** What they held went on, and their hand now holds [hand], what was there. */
    data class Swapped(val hand: ItemStack?) : StandUse
}

/**
 * A player's click on [stand], holding [held], as BDS's ArmorStand
 * interaction has it: [sneaking] turns its pose on by one; otherwise what
 * they hold goes on, in its slot, or with an empty hand what's at the
 * height [click] (from its feet, or a world height) comes off. BDS refuses
 * it when the hand and the slot hold the same, or two or more when the
 * slot's taken. Null if nothing happened.
 */
fun ArmorStand.clickedWith(held: ItemStack?, click: Float, sneaking: Boolean, creative: Boolean): StandUse? {
    if (sneaking) {
        turnTo(pose + 1)
        return StandUse.Posed
    }
    val slot = if (held == null) {
        val height = if (click in 0f..AIM_RELATIVE) click else click - position[1]
        slotAt(height) ?: return null
    } else {
        if (held.item.name == ARMOR_STAND) return null
        standSlotFor(held.item.name)
    }
    val worn = this[slot]
    if (worn == null && held == null) return null
    if (held != null && (worn != null && worn.count == held.count && worn.sameAs(held) || held.count >= 2 && worn != null)) return null
    return when {
        creative && held != null && worn == null -> {
            this[slot] = held.copy(count = 1)
            StandUse.PutOne(usedUp = false)
        }
        held != null && held.count >= 2 -> {
            this[slot] = held.copy(count = 1)
            StandUse.PutOne(usedUp = true)
        }
        else -> {
            this[slot] = held
            StandUse.Swapped(worn)
        }
    }
}

private fun ItemStack.sameAs(other: ItemStack) = item == other.item && aux == other.aux && block == other.block && nbt == other.nbt

/**
 * ArmorStandItem's use on the side [face] of the block [clicked], by a
 * player facing [yaw]: not on the bottom of a block; in the clicked block
 * if it can be built over, else beside it. That block and the one above
 * must be air or built over, with nothing in [blockers] or any mob in the
 * two. They're cleared, liquids staying, and the stand faces back at the
 * player in steps of 45 degrees. Null if it couldn't go there.
 */
internal fun FlatWorld.placeStand(clicked: BlockPos, face: Face, yaw: Float, blockers: List<Box> = emptyList()): ArmorStand? {
    if (face == Face.DOWN) return null
    fun buildsOver(pos: BlockPos) = pos.y in MIN_Y..MAX_Y && stateAt(pos).let { it == null || it.name == AIR || it.replaceable }
    val at = if (buildsOver(clicked)) clicked else clicked.side(face)
    val above = at.side(Face.UP)
    if (!buildsOver(at) || !buildsOver(above)) return null
    val space = Box(doubleArrayOf(at.x.toDouble(), at.y.toDouble(), at.z.toDouble()), doubleArrayOf(at.x + 1.0, at.y + 2.0, at.z + 1.0))
    if (blockers.any { it.overlaps(space) } || mobs.any { !it.dead && it.box.overlaps(space) } || stands.any { it.box.overlaps(space) }) return null
    for (pos in listOf(at, above)) {
        val there = stateAt(pos) ?: continue
        if (there.name != AIR && there.liquid == null) set(pos, blocks.stateOf(AIR))
    }
    val turned = floor((yaw.mod(360f) - 180f + 22.5f) / 45f) * 45f
    return addStand(floatArrayOf(at.x + 0.5f, at.y.toFloat(), at.z + 0.5f), turned)
}

/** How a hit on a stand went. */
enum class StandHit { WOBBLED, BROKEN }

/**
 * ArmorStand's hurt by a hit at tick [now]: a projectile's breaks it, and
 * so does a [creative] player's, leaving nothing; otherwise the first hit
 * wobbles it, and a second within a quarter second breaks it into its
 * item and what it had on, if mobs drop loot.
 */
fun FlatWorld.hitStand(stand: ArmorStand, projectile: Boolean, creative: Boolean, now: Long, items: ItemStacks, random: Random = Random.Default): StandHit {
    if (projectile || creative) {
        breakStand(stand, drops = !creative, items, random)
        return StandHit.BROKEN
    }
    val last = stand.lastHit
    if (last == null || now - last > HIT_WINDOW) {
        stand.lastHit = now
        stand.hurt = STAND_WOBBLE_TICKS
        stand.hurtDirection = -stand.hurtDirection
        stand.wobbled = true
        return StandHit.WOBBLED
    }
    breakStand(stand, drops = true, items, random)
    return StandHit.BROKEN
}

/** Takes [stand] down: with [drops], its own item and what it had on come out, if mobs drop loot. */
fun FlatWorld.breakStand(stand: ArmorStand, drops: Boolean, items: ItemStacks, random: Random = Random.Default) {
    if (drops && rules.doMobLoot) {
        items.of(ARMOR_STAND)?.let { throwFromStand(it, Vec3(stand.position[0], stand.position[1] + DROP_UP, stand.position[2]), random) }
        dropStandGear(stand, random)
    }
    removeStand(stand.id)
}

/** Throws out what [stand] wears, then its hands', each scattered half a block across and a quarter to one and three quarters up, if mobs drop loot. */
internal fun FlatWorld.dropStandGear(stand: ArmorStand, random: Random) {
    if (!rules.doMobLoot) return
    for (slot in StandSlot.entries) {
        val stack = stand[slot] ?: continue
        stand[slot] = null
        val (x, y, z) = Triple(stand.position[0], stand.position[1], stand.position[2])
        throwFromStand(stack, Vec3(x + random.nextFloat() * 0.5f - 0.25f, y + random.nextFloat() * 1.5f + 0.25f, z + random.nextFloat() * 0.5f - 0.25f), random)
    }
}

private fun FlatWorld.throwFromStand(stack: ItemStack, at: Vec3, random: Random) {
    spawnItem(stack, at, Vec3(random.nextFloat() * 0.2f - 0.1f, 0.2f, random.nextFloat() * 0.2f - 0.1f), DROP_PICKUP_DELAY)
}

/** A blast at [centre] of [power]: the stands it reaches come apart, what they had on thrown out but not their own item, as BDS's do. */
internal fun FlatWorld.blastStands(centre: Vec3, power: Float, random: Random): List<ArmorStand> {
    val reach = power * 2
    val hit = stands.filter { Vec3(it.position[0], it.position[1] + STAND_HEIGHT / 2, it.position[2]).distanceTo(centre) <= reach }
    for (stand in hit) {
        dropStandGear(stand, random)
        removeStand(stand.id)
    }
    return hit
}

/** The strongest redstone signal into the block at [pos]. */
private fun FlatWorld.signalInto(pos: BlockPos): Int = Face.entries.maxOf { signal(pos.side(it), it.opposite) }

/** What happened to a stand in its tick that those around see. */
enum class StandNews { LANDED_HARD, BURNT_UP }

/**
 * ArmorStand's tick, for each stand: it falls, its wobble counts down, fire
 * and lava set it burning and burn it, and a redstone signal at its block
 * or the one under it puts it in pose signal - 1 when the signal changes.
 * The stands with news, by what.
 */
internal fun FlatWorld.tickStands(random: Random = Random.Default): List<Pair<ArmorStand, StandNews>> {
    val news = mutableListOf<Pair<ArmorStand, StandNews>>()
    for (stand in stands.toList()) {
        val v = stand.velocity
        val before = stand.position.copyOf()
        v[1] -= GRAVITY
        var box = stand.box
        var hitY = false
        for (axis in listOf(Axis.Y, Axis.X, Axis.Z)) {
            val a = axis.ordinal
            val by = clip(box, axis, v[a].toDouble()).toFloat()
            if (by != v[a]) {
                if (axis == Axis.Y) hitY = true else v[a] = 0f
            }
            box = box.shifted(axis, by.toDouble())
        }
        val landed = hitY && v[1] < 0f
        if (hitY) v[1] = 0f
        stand.position[0] = ((box.min[0] + box.max[0]) / 2).toFloat()
        stand.position[1] = box.min[1].toFloat()
        stand.position[2] = ((box.min[2] + box.max[2]) / 2).toFloat()
        for (n in 0..2) v[n] *= DRAG
        if (landed) {
            v[0] *= GROUND_DRAG
            v[2] *= GROUND_DRAG
            if (!stand.onGround && stand.fallDistance >= HARD_FALL) news += stand to StandNews.LANDED_HARD
            stand.fallDistance = 0f
        } else if (before[1] > stand.position[1]) {
            stand.fallDistance += before[1] - stand.position[1]
        }
        stand.onGround = landed
        if (!before.contentEquals(stand.position)) stand.shifted = true
        if (stand.position[1] < MIN_Y - 64) {
            removeStand(stand.id)
            continue
        }

        if (stand.hurt > 0) {
            stand.hurt--
            stand.wobbled = true
        }
        if (burnStand(stand)) {
            dropStandGear(stand, random)
            removeStand(stand.id)
            news += stand to StandNews.BURNT_UP
            continue
        }
        val feet = stand.at.toBlockPos()
        val signal = signalInto(feet).takeIf { it > 0 } ?: signalInto(feet.side(Face.DOWN))
        stand.signal(signal)
    }
    return news
}

/** Fire and lava on [stand] for a tick: whether it burnt up. */
private fun FlatWorld.burnStand(stand: ArmorStand): Boolean {
    val inFire = burnsIn(stand.box)
    if (inFire) {
        if (stand.fireTicks <= 0) stand.setOnFire(FIRE_TICKS)
        stand.health -= IN_FIRE_BURN
    }
    if (stand.fireTicks > 0) {
        if (isWet(stand.at.toBlockPos())) {
            stand.fireTicks = 0
            stand.fireChanged = true
        } else {
            if (stand.fireTicks % BURN_EVERY == 0) stand.health -= if (inFire) IN_FIRE_BURN else BURN
            if (--stand.fireTicks == 0) stand.fireChanged = true
        }
    }
    return stand.health <= 0f
}

/** Whether [box] is in fire or lava. */
private fun FlatWorld.burnsIn(box: Box): Boolean {
    for (x in floor(box.min[0]).toInt()..floor(box.max[0] - TOUCHING).toInt()) {
        for (y in floor(box.min[1]).toInt()..floor(box.max[1] - TOUCHING).toInt()) {
            for (z in floor(box.min[2]).toInt()..floor(box.max[2] - TOUCHING).toInt()) {
                if (y !in MIN_Y..MAX_Y) continue
                val pos = BlockPos(x, y, z)
                if (stateAt(pos)?.isFire == true || liquidHere(pos)?.liquid == Liquid.LAVA) return true
            }
        }
    }
    return false
}

/**
 * A dispenser at [pos] facing [facing] putting [stack], which is worn, on
 * the first stand in the block in front whose slot for it is empty, as
 * BDS's HumanoidArmorItem's dispense does. Whether one took it.
 */
internal fun FlatWorld.dressStandFrom(pos: BlockPos, facing: Face, stack: ItemStack): Boolean {
    val slot = wornSlotOf(stack.item.name) ?: return false
    val front = pos.side(facing)
    val space = Box(doubleArrayOf(front.x.toDouble(), front.y.toDouble(), front.z.toDouble()), doubleArrayOf(front.x + 1.0, front.y + 1.0, front.z + 1.0))
    val one = stack.copy(count = 1)
    // As BDS's HumanoidArmorItem::dispense: a player who isn't spectating first, by their ID, then a humanoid monster or armour stand.
    armourTakers.sortedBy { it.id }.firstOrNull { it.free(slot) && Box.player(it.feet).overlaps(space) }?.let {
        it.put(slot, one)
        return true
    }
    val mob = mobs.filter { !it.dead && it.kind.entity in HUMANOID_MONSTERS && it.worn[slot] == null && it.box.overlaps(space) }.minByOrNull { it.id }
    val stand = stands.filter { it.armour[slot] == null && it.box.overlaps(space) }.minByOrNull { it.id }
    when {
        mob != null && (stand == null || mob.id < stand.id) -> mob.wear(slot, one)
        stand != null -> stand[StandSlot.entries[slot]] = one
        else -> return false
    }
    return true
}

/** A player a dispenser can put armour on: where they stand, whether their armour [slot][free] is empty, and how to [put] a piece on. */
class ArmourTaker(val id: Long, val feet: Vec3, val free: (Int) -> Boolean, val put: (Int, ItemStack) -> Unit)

/**
 * The mobs BDS's dispenser dresses: those whose class is both a monster and
 * a humanoid, the zombies, skeletons, witches, illagers and piglins.
 */
private val HUMANOID_MONSTERS = setOf(
    "minecraft:zombie", "minecraft:husk", "minecraft:drowned", "minecraft:frostbite", "minecraft:zombie_pigman",
    "minecraft:zombie_villager", "minecraft:zombie_villager_v2", "minecraft:skeleton", "minecraft:stray",
    "minecraft:wither_skeleton", "minecraft:bogged", "minecraft:parched", "minecraft:witch", "minecraft:vindicator",
    "minecraft:evocation_illager", "minecraft:pillager", "minecraft:piglin", "minecraft:piglin_brute",
)
