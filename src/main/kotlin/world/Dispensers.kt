package org.koremc.world

import org.koremc.protocol.ContainerType
import org.koremc.registry.BlockState
import org.koremc.registry.Fuel
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.Recipes
import org.koremc.registry.worn
import kotlin.random.Random

/**
 * The blocks that fire items out of their front when power reaches them:
 * a dispenser, which uses some items as well as dropping them, and a
 * dropper, which drops them, or passes them into the container it faces.
 */
enum class DispenserKind(val block: String, val window: Int) {
    DISPENSER("minecraft:dispenser", ContainerType.DISPENSER),
    DROPPER("minecraft:dropper", ContainerType.DROPPER),
}

/** The kind of dispenser this is, or null if it isn't one. */
val BlockState.dispenserKind: DispenserKind? get() = DispenserKind.entries.find { it.block == name }

/** How many slots a dispenser or dropper has: three by three. */
const val DISPENSER_SLOTS = 9

/** A dispenser's state for having been powered, which it keeps until the power goes, so that it fires only once for it. */
internal const val TRIGGERED = "triggered_bit"

/** How long after power reaches it a dispenser fires, in ticks. */
internal const val DISPENSE_DELAY = 4

/** How far an item a dispenser drops starts out from its middle, just past its front. */
private const val DISPENSE_OUT = 0.7

/** How far off true an item a dispenser drops flies, at most, each way. */
private const val DISPENSE_SPREAD = 0.103365

/** A dispenser or dropper of [kind], and whether it's about to fire. */
class Dispenser(val kind: DispenserKind) : Machine(DISPENSER_SLOTS) {
    /** Ticks until it fires, now that power has reached it, or 0 if it isn't about to. */
    internal var fireIn = 0
}

/**
 * A dispenser or dropper at [pos] firing out of its [facing] side, as
 * players see and hear it: an item coming out, with smoke, or, with
 * nothing in it to fire, a click, and what bone meal it fired [grew].
 */
data class Fired(val pos: BlockPos, val facing: Face, val dispensed: Boolean, val grew: ItemUsedOn? = null, val shot: Boolean = false)

/**
 * Items a dispenser does more with than drop, which wait in it until Kore
 * does that too: what it shoots, like arrows and potions, places, like TNT
 * and shulker boxes, or uses on what's in front of it, like bone meal and
 * shears. Full buckets wait too; spawn eggs hatch.
 */
private val HELD = setOf(
    "splash_potion", "lingering_potion", "firework_rocket",
    "wind_charge", "trident", "shears", "brush", "carved_pumpkin",
    "wither_skeleton_skull",
)
private val HELD_ENDINGS = listOf("_spawn_egg", "shulker_box")

/**
 * Fires the dispenser or dropper at [pos], once the power that reached it
 * has had time to: one item, from a slot picked at random of those with
 * any, goes out of its front. A dropper passes it into the container it
 * faces, if there is one, by the face it reaches, as a hopper would, and
 * keeps it while that's full. Otherwise the item drops out, flying from
 * the front. A dispenser uses bone meal on what's in front of it, or the
 * seabed under the water there, as a player does, or clicks and keeps it
 * if nothing grows, and what dropped out of what grew is made with
 * [items]. It drops what Kore doesn't do more with yet, and keeps the
 * rest. A minecart goes onto a rail in front. With nothing in
 * it, it clicks. Returns what players see and hear, if anything: passing
 * an item into a container is quiet.
 */
internal fun FlatWorld.fire(pos: BlockPos, dispenser: Dispenser, recipes: Recipes, fuel: Fuel, items: ItemStacks? = null): Fired? {
    val state = stateAt(pos) ?: return null
    val facing = Face.of(state.properties[FACING_DIRECTION] as? Int ?: Face.DOWN.ordinal) ?: Face.DOWN
    val slot = (0 until DISPENSER_SLOTS).filter { dispenser.slots[it] != null }.randomOrNull() ?: return Fired(pos, facing, dispensed = false)
    val there = dispenser.slots[slot]!!
    val front = pos.side(facing)
    if (dispenser.kind == DispenserKind.DISPENSER && there.stack.item.name == BONE_MEAL) {
        val inFront = stateAt(front) ?: return Fired(pos, facing, dispensed = false)
        val grew = items?.let { fertilize(front, inFront, it) } ?: if (isWaterSource(front)) fertilizeSeabed(front.side(Face.DOWN)) else null
        if (grew == null) return Fired(pos, facing, dispensed = false)
        dispenser.slots[slot] = there.less(1)
        if (grew.dropped.isNotEmpty()) dropFromBlock(grew.dropAt ?: front, grew.dropped)
        return Fired(pos, facing, dispensed = true, grew = grew)
    }
    // A spawn egg's mob comes out in front of a dispenser, as BDS's does.
    if (dispenser.kind == DispenserKind.DISPENSER) MobKind.hatchedFrom(there.stack.item.name)?.let { kind ->
        dispenser.slots[slot] = there.less(1)
        spawnMob(kind, eggFeet(pos, front, kind.height), spawnEvent = org.koremc.entity.EntityDefinition.SPAWNED)
        return Fired(pos, facing, dispensed = true)
    }
    // Flint and steel strikes in front of a dispenser, as BDS's FlintAndSteelItem does: TNT lights, a campfire or candle lights, or fire starts in the air. It wears, and fails with nothing caught.
    if (dispenser.kind == DispenserKind.DISPENSER && there.stack.item.name == FLINT_AND_STEEL) {
        val changed = strikeFlint(front, Random.Default) ?: return Fired(pos, facing, dispensed = false)
        val worn = there.stack.worn(1)
        dispenser.slots[slot] = worn?.let { there.copy(stack = it) }
        return Fired(pos, facing, dispensed = true, grew = ItemUsedOn(changed))
    }
    // Armour goes on an armour stand in front that has its slot free, as BDS's does.
    if (dispenser.kind == DispenserKind.DISPENSER && dressStandFrom(pos, facing, there.stack)) {
        dispenser.slots[slot] = there.less(1)
        return Fired(pos, facing, dispensed = true)
    }
    // An arrow, snowball, egg, bottle o' enchanting or fire charge shoots out of a dispenser's front, as BDS's does.
    if (dispenser.kind == DispenserKind.DISPENSER) shotOf(there.stack.item.name)?.let { (kind, power, uncertainty) ->
        dispenser.slots[slot] = there.less(1)
        shoot(pos, facing, kind, power, uncertainty, there.stack.aux)
        return Fired(pos, facing, dispensed = true, shot = true)
    }
    // TNT comes out lit in front of a dispenser, as BDS's does, while TNT goes off; otherwise it drops out as an item.
    if (dispenser.kind == DispenserKind.DISPENSER && there.stack.item.name == TNT && rules.tntExplodes) {
        dispenser.slots[slot] = there.less(1)
        dispenseTnt(front, Random.Default)
        return Fired(pos, facing, dispensed = true)
    }
    // A boat goes out onto the water in front of a dispenser, from where it shoots, as BDS's does; with none there, it drops out as an item.
    if (dispenser.kind == DispenserKind.DISPENSER) {
        val from = Vec3(pos.x + 0.5f + facing.dx * EJECT_REACH, pos.y + 0.5f + facing.dy * EJECT_REACH, pos.z + 0.5f + facing.dz * EJECT_REACH)
        if (dispenseBoat(there.stack.item.name, front, from, facing) != null) {
            dispenser.slots[slot] = there.less(1)
            return Fired(pos, facing, dispensed = true)
        }
        // A minecart goes onto a rail in front, or one under the empty block in front, as BDS's MinecartItem dispenses; else it drops out.
        if (dispenseCart(there.stack.item.name, front, facing) != null) {
            dispenser.slots[slot] = there.less(1)
            return Fired(pos, facing, dispensed = true)
        }
    }
    if (dispenser.kind == DispenserKind.DROPPER) {
        val target = hopperReach(front, facing.opposite, recipes, fuel)
        if (target != null) {
            if (passOne(target, there.stack)) dispenser.slots[slot] = there.less(1)
            return null
        }
    } else if (!dropsAsIs(there.stack, front)) {
        return null
    }
    dispenser.slots[slot] = there.less(1)
    dropOut(pos, facing, there.stack.copy(count = 1))
    return Fired(pos, facing, dispensed = true)
}

/** How far from a dispenser's middle toward its front what it shoots comes from. */
private const val EJECT_REACH = 0.7f

/** How far from a dispenser's middle toward its front a mob it hatches comes out. */
private const val EGG_REACH = 0.95f

/**
 * Where the feet of a mob [height] tall a dispenser at [pos] hatches out
 * of a spawn egg go, facing [front]: nearly a block out of its middle, up
 * on the block in front's top, out of its top, or hanging out of its
 * bottom.
 */
private fun FlatWorld.eggFeet(pos: BlockPos, front: BlockPos, height: Float): Vec3 {
    fun spot(n: Int, p: Int, f: Int) = p + 0.5f + (f - p) * EGG_REACH
    var y = spot(1, pos.y, front.y)
    when {
        front.y > pos.y -> y = front.y.toFloat()
        front.y < pos.y -> y = pos.y - height
        else -> collisionAt(front).maxOfOrNull { it.max[1] }?.let { y = maxOf(y, it.toFloat()) }
    }
    return Vec3(spot(0, pos.x, front.x), y, spot(2, pos.z, front.z))
}

/** Whether a dispenser drops [stack] as it is, with the block at [front] in front of it, rather than doing more with it. */
private fun FlatWorld.dropsAsIs(stack: ItemStack, front: BlockPos): Boolean {
    val name = stack.item.name.removePrefix("minecraft:")
    return when {
        name in HELD || HELD_ENDINGS.any(name::endsWith) -> false
        name.endsWith("_bucket") -> name == "milk_bucket"
        else -> true
    }
}

/**
 * Drops [stack] out of the [facing] side of the block at [pos], as
 * dispensers and droppers do: from just past its front, flying on at a
 * fifth to three tenths of a block a tick, up at a fifth, and a little
 * off true each way.
 */
internal fun FlatWorld.dropOut(pos: BlockPos, facing: Face, stack: ItemStack) {
    val position = Vec3(
        (pos.x + 0.5 + facing.dx * DISPENSE_OUT).toFloat(),
        (pos.y + 0.5 + facing.dy * DISPENSE_OUT - if (facing.dy != 0) 0.125 else 0.15625).toFloat(),
        (pos.z + 0.5 + facing.dz * DISPENSE_OUT).toFloat(),
    )
    val speed = Random.nextDouble() * 0.1 + 0.2
    fun offTrue(mean: Double) = (mean + DISPENSE_SPREAD * (Random.nextDouble() - Random.nextDouble())).toFloat()
    spawnItem(stack, position, Vec3(offTrue(facing.dx * speed), offTrue(0.2), offTrue(facing.dz * speed)), DROPPED_PICKUP_DELAY)
}

/**
 * Which way smoke puffs out of a dispenser firing out of its [facing]
 * side, as the client numbers it: across in threes from north-west to
 * south-east, with 4 for up or down.
 */
fun smokeDirection(facing: Face) = facing.dx + 1 + (facing.dz + 1) * 3

/** How far up a dispenser aims above its front, and how far off a gaussian on each axis sends what it shoots, times its uncertainty. */
private const val SHOOT_LIFT = 0.1f
private const val SHOOT_SPREAD = 0.0075f

/**
 * What a dispenser shoots, by the item, as BDS's Spawner::spawnProjectile
 * has it: the projectile, the speed it goes at, and its uncertainty.
 */
private fun shotOf(item: String): Triple<ProjectileKind, Float, Float>? = when (item) {
    "minecraft:arrow" -> Triple(ProjectileKind.ARROW, 1.1f, 16f)
    "minecraft:snowball" -> Triple(ProjectileKind.SNOWBALL, 1.5f, 0f)
    "minecraft:ice_ball" -> Triple(ProjectileKind.ICE_BALL, 1.5f, 0f)
    "minecraft:egg" -> Triple(ProjectileKind.EGG, 1.5f, 0f)
    "minecraft:brown_egg" -> Triple(ProjectileKind.BROWN_EGG, 1.5f, 0f)
    "minecraft:blue_egg" -> Triple(ProjectileKind.BLUE_EGG, 1.5f, 0f)
    "minecraft:experience_bottle" -> Triple(ProjectileKind.XP_BOTTLE, 0.5f, 0f)
    // A fire charge goes out as a blaze's fireball.
    "minecraft:fire_charge" -> Triple(ProjectileKind.SMALL_FIREBALL, 1.3f, 10f)
    else -> null
}

/**
 * The dispenser at [pos], facing [facing], shooting [kind] from its
 * front, along its face and a little up, [power] fast, off its course by
 * a gaussian times [uncertainty]. Nobody shot it, so an arrow may be
 * picked up; a tipped one, an [aux] past 0, carries its potion.
 */
private fun FlatWorld.shoot(pos: BlockPos, facing: Face, kind: ProjectileKind, power: Float, uncertainty: Float, aux: Int, random: java.util.Random = java.util.Random()) {
    val from = Vec3(pos.x + 0.5f + facing.dx * EJECT_REACH, pos.y + 0.5f + facing.dy * EJECT_REACH, pos.z + 0.5f + facing.dz * EJECT_REACH)
    val aim = floatArrayOf(facing.dx.toFloat(), facing.dy + SHOOT_LIFT, facing.dz.toFloat())
    val length = kotlin.math.sqrt(aim[0] * aim[0] + aim[1] * aim[1] + aim[2] * aim[2])
    val v = FloatArray(3) { (if (length < 0.001f) 0f else aim[it] / length) + random.nextGaussian().toFloat() * SHOOT_SPREAD * uncertainty }
    val arrow = if (kind == ProjectileKind.ARROW) ArrowShot(ARROW_DAMAGE, potion = (aux - 1).takeIf { aux > 0 }) else null
    spawnProjectile(kind, thrower = 0, Vec3(from.x, from.y - PROJECTILE_SIZE / 2, from.z), Vec3(v[0] * power, v[1] * power, v[2] * power), arrow)
}
