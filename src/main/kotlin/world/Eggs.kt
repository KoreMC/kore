package org.koremc.world

import kotlin.random.Random
import org.koremc.entity.FROG_SPAWN_BLOCK
import org.koremc.entity.TURTLE_EGG
import org.koremc.entity.frogSpawnSurvives
import org.koremc.registry.AIR

/*
 * What `lay_egg` puts down, as Basalt ports BDS's blocks: a turtle's eggs,
 * which crack before dawn and hatch baby turtles, and a frog's spawn,
 * which hatches tadpoles.
 */

/** The sands turtle eggs hatch on. */
private val SANDS = setOf("minecraft:sand", "minecraft:red_sand", "minecraft:suspicious_sand")
private val CRACKS = listOf("no_cracks", "cracked", "max_cracked")
private val EGG_COUNTS = listOf("one_egg", "two_egg", "three_egg", "four_egg")

/** Level event 2001, the block's breaking particles. */
private const val DESTROY_EVENT = 2001

/** A turtle egg looks again in 1000 ticks, then 750 to 1499; frog spawn hatches in 3600 to 11999. */
private const val EGG_FIRST = 1000
private const val EGG_NEXT = 750
private const val SPAWN_WAIT = 3600
private const val SPAWN_WAIT_MORE = 8400

/** The ticks of the day before dawn, the sun's angle between 0.65 and 0.69, when eggs crack. */
private val BEFORE_DAWN = 21061L..21904L
private const val EGG_DAY = 24000L

/** An egg block was put at [at]: it starts waiting to crack, or to hatch. */
internal fun FlatWorld.eggLaid(at: BlockPos) {
    when (stateAt(at)?.name) {
        TURTLE_EGG -> schedule(at, EGG_FIRST, BlockUpdate.HATCH)
        FROG_SPAWN_BLOCK -> schedule(at, SPAWN_WAIT + Random.nextInt(SPAWN_WAIT_MORE), BlockUpdate.HATCH)
    }
}

/** Whether an egg at [at] sits on sand. */
private fun FlatWorld.onSand(at: BlockPos) = stateAt(at.side(Face.DOWN))?.name in SANDS

/**
 * An egg block's queued tick. A turtle egg on sand, before dawn or one
 * time in 500, cracks, and once cracked through hatches a baby turtle an
 * egg, its home there. Frog spawn that can't stay goes; else two to six
 * tadpoles hatch from it.
 */
internal fun FlatWorld.hatchTick(at: BlockPos, sounds: MutableList<BlockSound>, events: MutableList<WorldEvent>, changed: MutableList<BlockPos>, random: Random) {
    val state = stateAt(at) ?: return
    val air = blocks.defaultOf(AIR) ?: return
    when (state.name) {
        TURTLE_EGG -> {
            val dawn = (time % EGG_DAY) in BEFORE_DAWN
            if ((dawn || random.nextInt(500) == 0) && onSand(at)) {
                val crack = CRACKS.indexOf(state.properties["cracked_state"]).coerceAtLeast(0)
                if (crack <= 1) {
                    sounds += BlockSound(at, "block.turtle_egg.crack", -1)
                    blocks.find(state.name, state.properties + ("cracked_state" to CRACKS[crack + 1]))?.let { this[at] = it }
                    changed += at
                } else {
                    val eggs = EGG_COUNTS.indexOf(state.properties["turtle_egg_count"]).coerceAtLeast(0)
                    sounds += BlockSound(at, "block.turtle_egg.hatch", -1)
                    repeat(eggs + 1) {
                        events += WorldEvent(at, DESTROY_EVENT, state.networkId)
                        val turtle = spawnMob(MobKind.TURTLE, Vec3(at.x + 0.5f, at.y.toFloat(), at.z + 0.5f), baby = true, random = random, spawnEvent = "minecraft:entity_born")
                        turtle.home = intArrayOf(at.x, at.y, at.z)
                    }
                    this[at] = air
                    changed += at
                    return
                }
            }
            schedule(at, EGG_NEXT + random.nextInt(EGG_NEXT), BlockUpdate.HATCH)
        }
        FROG_SPAWN_BLOCK -> {
            if (!frogSpawnSurvives(mobTerrain, at.x, at.y, at.z)) {
                this[at] = air
                changed += at
                return
            }
            sounds += BlockSound(at, "block.frog_spawn.hatch", -1)
            repeat(random.nextInt(5) + 2) {
                events += WorldEvent(at, DESTROY_EVENT, state.networkId)
                spawnMob(MobKind.TADPOLE, Vec3(at.x + random.nextFloat(), at.y.toFloat(), at.z + random.nextFloat()), random = random, spawnEvent = "minecraft:entity_born")
            }
            this[at] = air
            changed += at
        }
    }
}
