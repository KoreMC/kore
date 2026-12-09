package org.koremc.world

import org.koremc.entity.Other
import org.koremc.entity.Seen
import org.koremc.entity.Teleport
import org.koremc.entity.brightness
import org.koremc.entity.stopNav
import org.koremc.entity.targetable
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * The enderman's own parts, after Basalt's port of the game's:
 * `minecraft:teleport`, which takes it elsewhere at once, and
 * `minecraft:looked_at`, which angers it at whoever stares at it.
 */

/** The level event of an enderman's teleport, heard where it left and where it landed. */
const val ENDERMAN_TELEPORT_EVENT = 1018

/** What the teleport and looked-at components keep between ticks: the ticks to its next random teleport, how long the current look has lasted, and how long before it looks again. */
internal class Ender {
    var timer = 0
    var looked = 0
    var cooldown = 0
}

/**
 * `minecraft:teleport` a tick: out of bright light under the open sky, or
 * in the dark, a chance to go somewhere at random; with a far target, a
 * chance to go towards them; with none, every so often at random.
 */
internal fun Mob.teleportTick(world: FlatWorld, players: List<Seen>, random: Random, news: MutableList<MobNews>) {
    val config = traits.teleport ?: return
    if (dead) return
    if (config.lightChance > 0f || config.darkChance > 0f) {
        val x = floor(position.x).toInt()
        val y = floor(position.y).toInt()
        val z = floor(position.z).toInt()
        val lit = brightness(world.mobTerrain.light(x, y, z), false) > 0.5f
        val odds = when {
            lit && world.mobTerrain.seesSky(x, y, z) -> config.lightChance
            lit -> 0f
            else -> config.darkChance
        }
        if (odds > 0f && odds > random.nextFloat()) {
            randomTeleport(world, random, config, news)
            return
        }
    }
    val target = brain.target?.let { id -> players.firstOrNull { it.id == id } }
    if (target != null) {
        val dx = target.feet[0] - position.x
        val dy = target.feet[1] - position.y
        val dz = target.feet[2] - position.z
        if (dx * dx + dy * dy + dz * dz > config.targetDistance * config.targetDistance && config.targetChance > random.nextFloat()) {
            teleportTowards(world, random, target, news)
        }
        return
    }
    if (!config.random) return
    if (ender.timer > 1) {
        ender.timer--
        return
    }
    val spread = config.maxTime - config.minTime
    randomTeleport(world, random, config, news)
    ender.timer = config.minTime + if (spread > 0) random.nextInt(spread) else 0
}

/** Goes somewhere in the cube around it, if it can stand there. Whether it went. */
internal fun Mob.randomTeleport(world: FlatWorld, random: Random, config: Teleport, news: MutableList<MobNews>): Boolean {
    val to = Vec3(
        position.x + (random.nextFloat() - 0.5f) * config.cube[0],
        position.y + (random.nextFloat() - 0.5f) * config.cube[1],
        position.z + (random.nextFloat() - 0.5f) * config.cube[2],
    )
    return teleportToGround(world, to, news)
}

/** Goes to a spot near it, sixteen blocks nearer its target. */
private fun Mob.teleportTowards(world: FlatWorld, random: Random, target: Seen, news: MutableList<MobNews>) {
    var dx = position.x - target.feet[0]
    var dy = position.y + height / 2 - target.eye[1]
    var dz = position.z - target.feet[2]
    val x = (random.nextFloat() - 0.5f) * 8f + position.x
    val y = (random.nextInt(16) - 8).toFloat() + position.y
    val z = (random.nextFloat() - 0.5f) * 8f + position.z
    val length = sqrt(dx * dx + dy * dy + dz * dz)
    if (length >= 0.0001f) {
        dx /= length
        dy /= length
        dz /= length
    } else {
        dx = 0f
        dy = 0f
        dz = 0f
    }
    teleportToGround(world, Vec3(x - dx * 16f, y - dy * 16f, z - dz * 16f), news)
}

/**
 * The landing: down from [to] to the first solid block, and there only if
 * its box meets no block and no liquid. Those around hear it go and land.
 */
private fun Mob.teleportToGround(world: FlatWorld, to: Vec3, news: MutableList<MobNews>): Boolean {
    val bx = floor(to.x).toInt()
    var by = floor(to.y).toInt()
    val bz = floor(to.z).toInt()
    val terrain = world.mobTerrain
    while (true) {
        if (by <= MIN_Y) return false
        val below = terrain.block(bx, by - 1, bz) ?: return false
        if (below.solid) break
        by--
    }
    val landing = Vec3(to.x, by.toFloat(), to.z)
    val half = width / 2
    for (x in floor(landing.x - half).toInt()..floor(landing.x + half).toInt()) {
        for (y in by..floor(landing.y + height - 0.0001f).toInt()) {
            for (z in floor(landing.z - half).toInt()..floor(landing.z + half).toInt()) {
                if (terrain.fluid(x, y, z) != null) return false
                val block = terrain.block(x, y, z) ?: return false
                val meets = block.shape.any { s ->
                    x + s[0] < landing.x + half && x + s[3] > landing.x - half && y + s[1] < landing.y + height && y + s[4] > landing.y &&
                        z + s[2] < landing.z + half && z + s[5] > landing.z - half
                }
                if (meets) return false
            }
        }
    }
    val from = position
    teleport(landing)
    news += MobNews(this, teleportedFrom = from)
    return true
}

/**
 * `minecraft:looked_at` a tick: after its cooldown, unless it has a target
 * and stops scanning then, the nearest player looking at it, whose look
 * lasts long enough, becomes its target, fires its event and makes it
 * stare. Nobody looking fires its other event.
 */
internal fun Mob.lookedAtTick(players: List<Seen>, world: FlatWorld, random: Random, news: MutableList<MobNews>) {
    val config = traits.lookedAt ?: return
    if (dead) return
    if (ender.cooldown > 0) {
        ender.cooldown--
        return
    }
    val target = brain.target?.let { id -> players.firstOrNull { it.id == id } }
    if (target != null && config.setTarget == "once_and_stop_scanning") return
    val r2 = if (config.radius < 0f) Float.MAX_VALUE else config.radius * config.radius
    val looker = players.filter { seen ->
        val dx = seen.eye[0] - position.x
        val dy = seen.eye[1] - position.y
        val dz = seen.eye[2] - position.z
        dx * dx + dy * dy + dz * dz < r2 && looksAt(seen, world, config)
    }.minByOrNull { seen ->
        val dx = seen.eye[0] - position.x
        val dz = seen.eye[2] - position.z
        dx * dx + dz * dz
    }
    if (looker == null) {
        config.notLookedAtEvent?.let { runTrigger(it, Other.Nobody) }
        ender.looked = 0
        return
    }
    if (ender.looked < config.minDuration) {
        ender.looked++
        return
    }
    if (target == null && config.setTarget != "never") brain.target = looker.id
    config.lookedAtEvent?.let { runTrigger(it, Other.Nobody) }
    news += MobNews(this, sound = "stare")
    val (low, high) = config.cooldown
    ender.cooldown = ((low + (high - low) * random.nextFloat()) * 20).toInt()
    ender.looked = 0
}

/** Whether [seen] looks at its head, within the field of view, narrowed by distance, with nothing between, and its filters take them. */
private fun Mob.looksAt(seen: Seen, world: FlatWorld, config: org.koremc.entity.LookedAt): Boolean {
    if (!targetable(seen)) return false
    val pitch = Math.toRadians(seen.pitch.toDouble())
    val yaw = Math.toRadians(seen.yaw.toDouble())
    val view = floatArrayOf((-sin(yaw) * cos(pitch)).toFloat(), (-sin(pitch)).toFloat(), (cos(yaw) * cos(pitch)).toFloat())
    val point = mover.eye()
    val d = FloatArray(3) { point[it] - seen.eye[it] }
    val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
    if (length < 0.0001f) return false
    val dot = (view[0] * d[0] + view[1] * d[1] + view[2] * d[2]) / length
    val cosHalf = cos(Math.toRadians(config.fieldOfView / 2.0)).toFloat()
    val scale = if (config.scaleByDistance) 1f / length else 1f
    if (dot <= 1f - (1f - cosHalf) * scale) return false
    if (!clearSight(world, seen.eye, point)) return false
    return config.filters?.let { passesWith(it, seen) } != false
}

/** Whether no solid block stands between two points. */
private fun clearSight(world: FlatWorld, from: FloatArray, to: FloatArray): Boolean {
    val d = FloatArray(3) { to[it] - from[it] }
    val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
    val steps = (length / 0.25f).toInt().coerceAtLeast(1)
    for (i in 1 until steps) {
        val t = i.toFloat() / steps
        val block = world.mobTerrain.block(floor(from[0] + d[0] * t).toInt(), floor(from[1] + d[1] * t).toInt(), floor(from[2] + d[2] * t).toInt())
        if (block?.solid == true) return false
    }
    return true
}

/** It picks up the block at [at], as an enderman does: it's gone from the world, and in its hand, which it always drops. */
internal fun FlatWorld.takeBlock(mob: Mob, at: BlockPos, items: org.koremc.registry.ItemStacks, news: MutableList<MobNews>) {
    if (!rules.mobGriefing || mob.mainhand != null) return
    val state = stateAt(at) ?: return
    val stack = items.of(state.name) ?: return
    this[at] = blocks.defaultOf("minecraft:air") ?: return
    mob.carry(stack, state.networkId)
    news += MobNews(mob, changed = at)
}

/** It puts what it carries down at [at], if it's a block. */
internal fun FlatWorld.placeBlock(mob: Mob, at: BlockPos, news: MutableList<MobNews>) {
    if (!rules.mobGriefing) return
    val carried = mob.mainhand ?: return
    val state = blocks.defaultOf(carried.item.name) ?: return
    if (stateAt(at)?.name != "minecraft:air") return
    this[at] = state
    mob.carry(null, blocks.defaultOf("minecraft:air")?.networkId)
    news += MobNews(mob, changed = at)
}

/** How far a hit silverfish's call reaches: across, and up and down. */
private const val WAKE_REACH_XZ = 10
private const val WAKE_REACH_Y = 5

/** The order the box around a silverfish is walked in: out from the middle, below first. */
private fun ring(reach: Int) = generateSequence(0) { v -> if (v <= 0) 1 - v else -v }.takeWhile { kotlin.math.abs(it) <= reach }

/**
 * Every infested block within reach of [at] gives up its silverfish, out
 * from the middle and below first, until a coin flip after one says stop,
 * as Basalt's wake_silverfish has it. With mob griefing off the block only
 * turns back into what it passed for.
 */
internal fun FlatWorld.wakeSilverfish(mob: Mob, at: BlockPos, random: Random, news: MutableList<MobNews>) {
    for (y in ring(WAKE_REACH_Y)) for (x in ring(WAKE_REACH_XZ)) for (z in ring(WAKE_REACH_XZ)) {
        val p = BlockPos(at.x + x, at.y + y, at.z + z)
        val state = stateAt(p) ?: continue
        val host = org.koremc.entity.hostOf(state.name) ?: continue
        if (rules.mobGriefing) {
            this[p] = blocks.defaultOf("minecraft:air") ?: return
            news += MobNews(mob, changed = p, broke = p to state)
            releaseSilverfish(p)
        } else {
            this[p] = blocks.defaultOf(host) ?: continue
            news += MobNews(mob, changed = p)
        }
        if (random.nextInt(2) == 1) return
    }
}

/** An infested block broken lets its silverfish out at its corner, to stay. */
internal fun FlatWorld.releaseSilverfish(at: BlockPos) {
    spawnMob(MobKind.SILVERFISH, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()))
}
