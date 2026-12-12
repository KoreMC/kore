package org.koremc.world

import org.koremc.registry.FIRE_ASPECT
import org.koremc.registry.ItemStack
import org.koremc.registry.levelOf
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * TNT, after Basalt's entity/tnt.rs and level/mechanics/tnt.rs, which port
 * BDS 1.26.60's TntBlock and PrimedTnt: power, flint and steel, a fire
 * charge, a Fire Aspect item, fire, a dispenser or another explosion
 * lights it, the block gives way to the lit entity, which hops, falls,
 * slides to a stop and goes off when its fuse runs out.
 */

const val TNT = "minecraft:tnt"

/** Half of lit TNT's 0.98 box, and how far above its feet it goes off: a sixteenth of its height. */
internal const val TNT_HALF_SIZE = 0.49f
private const val BLAST_HEIGHT = 0.06125f

/** The fuse when lit by power, fire or a player, and the bounds of one lit by an explosion: 4 seconds, and 0.5 to 2. */
const val TNT_FUSE = 80
private const val BLAST_FUSE_MIN = 10
private const val BLAST_FUSE_MAX = 40

/** Its explosion's power. */
const val TNT_POWER = 4f

/** A new one hops up, and a little to a random side. */
private const val HOP = 0.2f
private const val SPREAD = 0.02f
private const val GRAVITY = 0.04f
private const val DRAG = 0.98f
private const val GROUND_DRAG = 0.7f
private const val BOUNCE = -0.5f

/** How far above its block's floor a dispensed TNT's feet start. */
private const val DISPENSED_UP = 0.5f

/** Lit TNT: its feet are the middle of the bottom of its box. [owner] is the player who lit it, if anyone, whom its blast's harm is put down to. */
class PrimedTnt internal constructor(val id: Long, feet: Vec3, fuse: Int, angle: Float, val owner: Long? = null) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    val position = floatArrayOf(feet.x, feet.y, feet.z)
    val velocity: FloatArray = (angle * 2 * PI.toFloat()).let { a -> floatArrayOf(-sin(a) * SPREAD, HOP, -cos(a) * SPREAD) }
    var fuse = fuse
        internal set

    /** Whether its fuse burns: saved TNT may not. */
    var lit = true
        internal set
    var onGround = false
        internal set

    /** Whether it moved this tick, for those who see it. */
    var shifted = false
        internal set

    /** Where BDS shows it: the middle of its box, half its height above its feet. */
    val shown get() = Vec3(position[0], position[1] + TNT_HALF_SIZE, position[2])

    /** Its box, 0.98 each way, standing on its feet. */
    internal val box get() = Box(
        doubleArrayOf((position[0] - TNT_HALF_SIZE).toDouble(), position[1].toDouble(), (position[2] - TNT_HALF_SIZE).toDouble()),
        doubleArrayOf((position[0] + TNT_HALF_SIZE).toDouble(), (position[1] + 2 * TNT_HALF_SIZE).toDouble(), (position[2] + TNT_HALF_SIZE).toDouble()),
    )

    /** Puts it somewhere at rest, as a command's teleport does. */
    internal fun teleport(to: Vec3) {
        position[0] = to.x
        position[1] = to.y
        position[2] = to.z
        velocity.fill(0f)
        shifted = true
    }

    /** Where it goes off. */
    val blastCentre get() = Vec3(position[0], position[1] + BLAST_HEIGHT, position[2])

    fun shownAll() {
        shifted = false
    }
}

/** Whether [held] lights TNT: flint and steel, a fire charge, or anything with Fire Aspect. */
fun ignitesTnt(held: ItemStack?): Boolean {
    held ?: return false
    return held.item.name == FLINT_AND_STEEL || held.item.name == FIRE_CHARGE || held.levelOf(FIRE_ASPECT) > 0
}

/** Where TNT lit in a block stands. */
private fun feetIn(pos: BlockPos) = Vec3(pos.x + 0.5f, pos.y.toFloat(), pos.z + 0.5f)

/** Adds lit TNT with its feet at [feet], burning [fuse], with BDS's hop a random way round. */
internal fun FlatWorld.spawnTnt(feet: Vec3, fuse: Int, random: Random, owner: Long? = null): PrimedTnt =
    addTnt(PrimedTnt(newEntityId(), feet, fuse, random.nextFloat(), owner))

/** BDS's TNT lighting: the entity, and the hiss of the fuse where it is. */
private fun FlatWorld.lightTnt(feet: Vec3, random: Random, owner: Long? = null): PrimedTnt {
    val lit = spawnTnt(feet, TNT_FUSE, random, owner)
    fuseHisses += feet
    return lit
}

/**
 * Takes the TNT block at [pos] away and lights it, unless the
 * `tntexplodes` rule says TNT doesn't go off. The lit TNT, or null.
 */
internal fun FlatWorld.primeTnt(pos: BlockPos, random: Random, owner: Long? = null): PrimedTnt? {
    if (!rules.tntExplodes || stateAt(pos)?.name != TNT) return null
    set(pos, blocks.stateOf(org.koremc.registry.AIR))
    return lightTnt(feetIn(pos), random, owner)
}

/** TNT dispensed into the block [front], lit, half a block up. */
internal fun FlatWorld.dispenseTnt(front: BlockPos, random: Random): PrimedTnt {
    val feet = feetIn(front)
    return lightTnt(Vec3(feet.x, feet.y + DISPENSED_UP, feet.z), random)
}

/** An explosion, set off by [owner] if anyone, took the TNT block at [pos]: it lights with a short fuse, which sets off chains, theirs too. */
internal fun FlatWorld.tntExploded(pos: BlockPos, random: Random, owner: Long? = null) {
    if (!rules.tntExplodes) return
    val fuse = BLAST_FUSE_MIN + random.nextInt(BLAST_FUSE_MAX - BLAST_FUSE_MIN + 1)
    spawnTnt(feetIn(pos), fuse, random, owner)
}

/**
 * Every lit TNT's tick: BDS's movement for primed TNT, then its fuse.
 * The blasts of those whose fuse ran out, which are gone. On BDS TNT
 * falling for its whole fuse went off 80 ticks after it was lit, its last
 * tick's move before the blast.
 */
internal fun FlatWorld.tickTnt(): List<Blast> {
    val blasts = mutableListOf<Blast>()
    for (lit in primedTnt.sortedBy { it.id }) {
        val v = lit.velocity
        val before = lit.position.copyOf()
        v[1] -= GRAVITY
        val p = lit.position
        var box = lit.box
        var hitY = false
        for (axis in listOf(Axis.Y, Axis.X, Axis.Z)) {
            val a = axis.ordinal
            val by = clip(box, axis, v[a].toDouble()).toFloat()
            if (by != v[a]) {
                if (axis == Axis.Y) hitY = true else v[a] = 0f
            }
            box = box.shifted(axis, by.toDouble())
        }
        lit.onGround = hitY && v[1] < 0f
        if (hitY) v[1] = 0f
        p[0] = ((box.min[0] + box.max[0]) / 2).toFloat()
        p[1] = box.min[1].toFloat()
        p[2] = ((box.min[2] + box.max[2]) / 2).toFloat()
        for (n in 0..2) v[n] *= DRAG
        if (lit.onGround) {
            v[0] *= GROUND_DRAG
            v[1] *= BOUNCE
            v[2] *= GROUND_DRAG
        }
        if (!before.contentEquals(p)) lit.shifted = true
        if (!lit.lit) continue
        if (lit.fuse > 0) {
            lit.fuse--
            continue
        }
        removeTnt(lit.id)
        if (rules.tntExplodes) blasts += Blast(lit.blastCentre, TNT_POWER, fire = false, breaks = true, tnt = true, owner = lit.owner)
    }
    return blasts
}

/**
 * A player using [held], which lights TNT, on the TNT block at [pos]: it
 * lights. Flint and steel wears; BDS doesn't use up a fire charge here, nor
 * anything with Fire Aspect. Null if it isn't TNT or TNT doesn't go off.
 */
fun FlatWorld.lightTntWith(pos: BlockPos, held: ItemStack, random: Random = Random.Default, owner: Long? = null): ItemUsedOn? {
    if (!ignitesTnt(held) || primeTnt(pos, random, owner) == null) return null
    return ItemUsedOn(listOf(pos), held = if (held.item.name == FLINT_AND_STEEL) HeldAfter.WORN else HeldAfter.KEPT)
}

/**
 * Whether [projectile] hitting the block at [pos] lights TNT there: a
 * burning arrow does, while TNT goes off, and flies on rather than sticking,
 * to bounce off the TNT it lit, as on BDS.
 */
internal fun FlatWorld.lightsTnt(projectile: Projectile, pos: BlockPos) =
    projectile.kind == ProjectileKind.ARROW && projectile.burning && rules.tntExplodes && stateAt(pos)?.name == TNT

/**
 * A burning [arrow], shot by [shooter] if a player shot it, hitting the
 * block at [pos]: TNT there lights, as BDS's TntBlock does, and the arrow
 * bounces straight back off it, rather than waiting a tick to meet the lit
 * TNT. The lit TNT, or null.
 */
internal fun FlatWorld.burningShotIn(arrow: Projectile, pos: BlockPos, random: Random, shooter: Long? = null): PrimedTnt? {
    if (stateAt(pos)?.name != TNT) return null
    val lit = primeTnt(pos, random, shooter) ?: return null
    arrow.bounce(lit.id)
    return lit
}
