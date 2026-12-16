package org.koremc.world

import org.koremc.entity.Trigger
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random

/**
 * A shulker's hold on its block, as Basalt ports BDS's Shulker: the face
 * of the block it holds, 0 down to 5 east, the block it sits in, and its
 * shell, which `minecraft:peek` opens now and then, and wide for a target.
 */
class Shell {
    var face = 0
    var attach = IntArray(3)
    var attached = false
    /** How far it's open, 0 shut to 100. */
    var peek = 0
    /** Ticks left of a random peek, and whether it had a target last tick. */
    internal var left = 0
    internal var hadTarget = false

    /**
     * The peek's tick: with no target it opens now and then for 20 to 60
     * ticks, opens wide when a target comes, and shuts once its time runs out
     * with no target. What it did, if anything.
     */
    internal fun peekTick(hasTarget: Boolean, random: Random): PeekStep? {
        var step: PeekStep? = null
        if (!hasTarget && left <= 0 && random.nextInt(OPEN_CHANCE) == 0) {
            left = OPEN_TICKS * (random.nextInt(OPEN_STEPS) + 1)
            peek = PEEK
            step = PeekStep.OPENED
        }
        var done = left == 0
        if (left > 0) {
            left--
            done = left == 0
        }
        if (done && !hasTarget) {
            hadTarget = false
            if (peek != 0) {
                peek = 0
                return PeekStep.CLOSED
            }
            return step
        }
        if (hasTarget && !hadTarget) {
            peek = PEEK_TARGET
            step = PeekStep.TARGET_OPENED
        }
        hadTarget = hasTarget
        return step
    }
}

/** What a peek tick did: a random peek opened it a little, it shut, or a target opened it wide. */
internal enum class PeekStep { OPENED, CLOSED, TARGET_OPENED }

/** A random peek is 1 in 40 ticks, for 20 ticks times 1 to 3, opening it 30; a target opens it all the way. */
private const val OPEN_CHANCE = 40
private const val OPEN_TICKS = 20
private const val OPEN_STEPS = 3
private const val PEEK = 30
private const val PEEK_TARGET = 100

/** Shulker::getArmorValue: shut, 20 points of armour. */
internal const val SHELL_ARMOUR = 20

/** Shulker::hurt: below half its health, a hurt sends it away one time in this many. */
internal const val SHELL_HURT_TELEPORT = 4

/** Shulker::teleportSomewhere: five tries at a block up to 8 off each way. */
private const val TELEPORT_TRIES = 5
private const val TELEPORT_REACH = 8

/** A bullet's hit on an open shulker that sends it away clones it, less likely the more shulkers share the box 8 of its heights wide round it: by (count - 1) / 5. */
private const val CLONE_BOX = 8f
private const val CLONE_SHARE = 5f

/** The colour each of its variants is, as its `turn_` events name them. */
private val SHELL_COLOURS = listOf(
    "black", "red", "green", "brown", "blue", "purple", "cyan", "silver", "gray", "pink", "lime", "yellow", "light_blue", "magenta", "orange", "white",
)

/** The way to the block a face holds: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east. */
private fun faceDir(face: Int) = when (face) {
    0 -> intArrayOf(0, -1, 0)
    1 -> intArrayOf(0, 1, 0)
    2 -> intArrayOf(0, 0, -1)
    3 -> intArrayOf(0, 0, 1)
    4 -> intArrayOf(-1, 0, 0)
    else -> intArrayOf(1, 0, 0)
}

private fun offset(at: IntArray, face: Int, by: Int): IntArray {
    val d = faceDir(face)
    return IntArray(3) { at[it] + d[it] * by }
}

/** Shulker::_canStayAt's block test: the block must be solid. */
private fun FlatWorld.holds(at: IntArray) = mobTerrain.block(at[0], at[1], at[2])?.solid == true

private fun FlatWorld.solidAt(at: IntArray) = mobTerrain.block(at[0], at[1], at[2])?.solid != false

/** The block a mob's in, its feet half a block under. */
private fun blockOf(position: Vec3) = intArrayOf(floor(position.x).toInt(), floor(position.y + 0.5f).toInt(), floor(position.z).toInt())

/** Another shulker sits in the block [at]. */
private fun FlatWorld.shulkerIn(at: IntArray, except: Long) = mobs.any { other ->
    other.shell != null && other.id != except && !other.dead &&
        floor(other.position.x).toInt() == at[0] && floor(other.position.y).toInt() == at[1] && floor(other.position.z).toInt() == at[2]
}

/** Shulker::findAttachableSurface: the first face, down to east, whose block holds it with room on the other side and no shulker there. */
private fun FlatWorld.surface(mob: Mob, at: IntArray): Int? = (0 until 6).firstOrNull { face ->
    val opposite = offset(at, face, -1)
    holds(offset(at, face, 1)) && !solidAt(opposite) && !shulkerIn(opposite, mob.id)
}

/**
 * The shulker's tick, as Shulker's: its block set once, and again where
 * it's moved to, then its hold
 * checked, another face found or a teleport tried, and it put in the middle
 * of its block's floor, still; then its peek; and a bad hurt or a bullet's
 * hit sends it away.
 */
internal fun FlatWorld.shulkerTick(mob: Mob, random: Random, news: MutableList<MobNews>) {
    val shell = mob.shell ?: return
    if (mob.riding) {
        if (shell.face != 0) {
            shell.face = 0
            mob.reshaped = true
        }
        return
    }
    // Set once, and again wherever it was moved to, as by a teleport, which it then holds to if it can, else it goes off where it can.
    val now = blockOf(mob.position)
    if (!shell.attached || !now.contentEquals(shell.attach)) {
        shell.attach = now
        shell.attached = true
        mob.reshaped = true
    }
    val at = shell.attach
    val holds = holds(offset(at, shell.face, 1))
    val opposite = offset(at, shell.face, -1)
    var lost = shulkerIn(at, mob.id)
    val room = !solidAt(opposite) && !shulkerIn(opposite, mob.id)
    if (!(room && holds)) {
        when (val face = surface(mob, at)) {
            null -> lost = true
            shell.face -> {}
            else -> {
                shell.face = face
                mob.reshaped = true
            }
        }
    }
    if (lost) shulkerTeleport(mob, random, news)
    if (mob.shellAway) {
        mob.shellAway = false
        shulkerTeleport(mob, random, news)
    }
    if (mob.bulletStruck) {
        mob.bulletStruck = false
        bulletSendsAway(mob, random, news)
    }
    snapShulker(mob)
    peek(mob, random, news)
}

/** It sits in the middle of its block's floor, still, its body never turning, as the game's shulker body control does nothing: only its head looks round. */
private fun snapShulker(mob: Mob) {
    val shell = mob.shell ?: return
    mob.mover.yaw = 0f
    mob.mover.bodyYaw = 0f
    val at = shell.attach
    val to = Vec3(at[0] + 0.5f, at[1].toFloat(), at[2] + 0.5f)
    val v = mob.mover.velocity
    v[0] = 0f
    v[1] = 0f
    v[2] = 0f
    if (mob.position != to) mob.mover.teleport(to.x, to.y, to.z)
}

/** `minecraft:peek` a tick: the shell's sounds and events as it opens and shuts. */
private fun peek(mob: Mob, random: Random, news: MutableList<MobNews>) {
    val shell = mob.shell ?: return
    val peek = mob.traits.peek ?: return
    val step = shell.peekTick(mob.brain.target != null, random) ?: return
    mob.reshaped = true
    val (sound, trigger: Trigger?) = when (step) {
        PeekStep.OPENED -> "shulker.open" to peek.onOpen
        PeekStep.CLOSED -> "shulker.close" to peek.onClose
        PeekStep.TARGET_OPENED -> "shulker.open" to peek.onTargetOpen
    }
    news += MobNews(mob, sound = sound)
    trigger?.let(mob::runTrigger)
}

/**
 * Shulker::teleportSomewhere: five tries at a block up to 8 off each way
 * from the block it's in: air above the world's floor, with no shulker in
 * it and a face to hold. It forgets its target, and its shell shuts. Whether
 * it went.
 */
internal fun FlatWorld.shulkerTeleport(mob: Mob, random: Random, news: MutableList<MobNews>): Boolean {
    if (mob.dead) return true
    val shell = mob.shell ?: return false
    val base = blockOf(mob.position)
    repeat(TELEPORT_TRIES) {
        val at = IntArray(3) { base[it] + random.nextInt(TELEPORT_REACH * 2 + 1) - TELEPORT_REACH }
        val air = mobTerrain.block(at[0], at[1], at[2])?.isAir == true
        if (!air || at[1] <= MIN_Y || shulkerIn(at, mob.id)) return@repeat
        val face = surface(mob, at) ?: return@repeat
        val from = mob.position
        shell.face = face
        shell.attach = at
        shell.attached = true
        shell.peek = 0
        mob.brain.target = null
        mob.teleport(Vec3(at[0] + 0.5f, at[1].toFloat(), at[2] + 0.5f))
        mob.reshaped = true
        news += MobNews(mob, teleportedFrom = from)
        return true
    }
    return false
}

/**
 * Shulker::hurt's bullet branch: a shulker bullet's hit on an open shell
 * sends it away, and may leave a clone of it where it was, of its colour,
 * less likely the more shulkers are near.
 */
private fun FlatWorld.bulletSendsAway(mob: Mob, random: Random, news: MutableList<MobNews>) {
    val from = mob.position
    if (!shulkerTeleport(mob, random, news)) return
    val reach = mob.height * CLONE_BOX / 2
    val count = mobs.count { other ->
        other.kind == MobKind.SHULKER && !other.dead && abs(other.position.x - from.x) <= reach && abs(other.position.z - from.z) <= reach &&
            abs(other.position.y - (from.y + mob.height / 2)) <= reach
    } + 1
    if ((count - 1) / CLONE_SHARE > random.nextFloat()) return
    val colour = SHELL_COLOURS.getOrNull(mob.variant)
    val clone = spawnMob(MobKind.SHULKER, from, random = random, spawnEvent = colour?.let { "minecraft:turn_$it" })
    if (!mob.despawns) clone.despawns = false
}
