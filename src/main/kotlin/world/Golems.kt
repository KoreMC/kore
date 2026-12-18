package org.koremc.world

import org.koremc.protocol.Difficulty
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** How far from the middle of a mob the four trail blocks are taken. */
private const val TRAIL_SPREAD = 0.25f

/**
 * `minecraft:trail`, as Basalt's leave_trail: with mob griefing on and its
 * filter passing, the block goes into the air under the four corners a
 * quarter block round the mob, moved by the offset turned to its facing,
 * where the block below holds it up. A snow golem leaves snow.
 */
internal fun FlatWorld.leaveTrail(mob: Mob, news: MutableList<MobNews>) {
    val trail = mob.traits.trail ?: return
    if (!rules.mobGriefing || mob.dead) return
    val state = blocks.defaultOf(trail.block) ?: return
    val offset = trail.offset
    // A solid trail is only left at an offset, so it never fills the mob's own block; snow, under a block high, isn't one.
    if (offset.all { it == 0f } && !state.replaceable && state.name != "minecraft:snow_layer") return
    if (trail.filter != null && !mob.passesAlone(trail.filter)) return
    val yaw = Math.toRadians(mob.mover.headYaw.toDouble())
    val fx = -sin(yaw).toFloat()
    val fz = cos(yaw).toFloat()
    val p = mob.mover.position
    for (i in 0 until 4) {
        val x = floor((2 * (i and 1) - 1) * TRAIL_SPREAD + p[0])
        val z = floor((2 * ((i shr 1) and 1) - 1) * TRAIL_SPREAD + p[2])
        val (px, pz) = when {
            kotlin.math.abs(fx) <= kotlin.math.abs(fz) && fz <= 0f -> (x + offset[0]) to (z - offset[2])
            kotlin.math.abs(fx) <= kotlin.math.abs(fz) -> (x - offset[0]) to (z + offset[2])
            fx <= 0f -> (x - offset[2]) to (z - offset[0])
            else -> (x + offset[2]) to (z + offset[0])
        }
        val at = BlockPos(floor(px).toInt(), floor(p[1] + offset[1]).toInt(), floor(pz).toInt())
        if (stateAt(at)?.name != "minecraft:air") continue
        if (!holdsUp(BlockPos(at.x, at.y - 1, at.z), Face.UP, state)) continue
        this[at] = state
        news += MobNews(mob, changed = at)
    }
}

private val PUMPKINS = setOf("minecraft:carved_pumpkin", "minecraft:lit_pumpkin")
private const val IRON = "minecraft:iron_block"
private const val SNOW = "minecraft:snow"
private const val AIR = "minecraft:air"

/** How far above the bottom snow block a built snow golem stands. */
private const val SNOW_LIFT = 0.05f

/**
 * A golem built of blocks, as Basalt's golem_built and the game's carved
 * pumpkin's onPlace: a pumpkin on two snow blocks becomes a snow golem,
 * and one on a T of iron blocks, air in the four corners, an iron golem,
 * made by `minecraft:from_player`. The blocks break with their particles;
 * what broke is returned, with what was there, and the golem.
 */
internal fun FlatWorld.golemBuilt(at: BlockPos): Pair<List<Pair<BlockPos, BlockState>>, Mob>? {
    val top = stateAt(at) ?: return null
    if (top.name !in PUMPKINS) return null
    fun isAt(pos: BlockPos, name: String) = stateAt(pos)?.name == name
    val column = listOf(BlockPos(at.x, at.y - 1, at.z), BlockPos(at.x, at.y - 2, at.z))
    if (column.all { isAt(it, SNOW) }) {
        val broken = breakForGolem(listOf(at) + column)
        val feet = Vec3(column[1].x + 0.5f, column[1].y + SNOW_LIFT, column[1].z + 0.5f)
        return broken to spawnMob(MobKind.SNOW_GOLEM, feet)
    }
    for ((dx, dz, yaw) in listOf(Triple(1, 0, 0f), Triple(0, 1, 90f))) {
        fun side(pos: BlockPos, s: Int) = BlockPos(pos.x + dx * s, pos.y, pos.z + dz * s)
        val body = BlockPos(at.x, at.y - 1, at.z)
        val legs = BlockPos(at.x, at.y - 2, at.z)
        val iron = listOf(body, side(body, 1), side(body, -1), legs)
        val air = listOf(side(at, 1), side(at, -1), side(legs, 1), side(legs, -1))
        if (!iron.all { isAt(it, IRON) } || !air.all { isAt(it, AIR) }) continue
        val broken = breakForGolem(listOf(at) + iron)
        val feet = Vec3(legs.x + 0.5f, legs.y.toFloat(), legs.z + 0.5f)
        return broken to spawnMob(MobKind.IRON_GOLEM, feet, yaw, spawnEvent = "minecraft:from_player")
    }
    return null
}

private fun FlatWorld.breakForGolem(at: List<BlockPos>): List<Pair<BlockPos, BlockState>> {
    val air = blocks.defaultOf(AIR) ?: return emptyList()
    return at.mapNotNull { pos ->
        val was = stateAt(pos) ?: return@mapNotNull null
        this[pos] = air
        pos to was
    }
}

/**
 * A mob's melee hit on another mob, as Basalt's mob_hits_mob_with: its
 * attack's damage, a held weapon's on top, unscaled by difficulty, and its
 * `apply_knockback_rules` push, else the plain one. An iron golem's throws.
 */
internal fun FlatWorld.mobHitsMob(attacker: Mob, victim: Mob, random: kotlin.random.Random, news: MutableList<MobNews>) {
    if (victim.dead) return
    val attack = attacker.traits.attack ?: return
    val (low, high) = attack.damage
    val damage = if (high > low) low + random.nextFloat() * (high - low) else low
    if (damage <= 0f) return
    val fresh = !victim.inGrace
    if (!victim.hurt(damage, news, false, attacker.id, "entity_attack")) return
    if (!fresh) return
    val rules = attacker.traits.knockback
    if (rules != null) victim.pushed(attacker.position, HitPush(rules.first, rules.second)) else victim.knockBack(attacker.position)
}

/** [attacker]'s spear charge hitting [victim]: thrown off what it rides if fast enough, then its attack and the closing speed's damage, and its push, as the charge's conditions held. */
internal fun FlatWorld.mobSpearsMob(attacker: Mob, victim: Mob, hit: org.koremc.entity.KineticOutcome, news: MutableList<MobNews>) {
    if (victim.dead) return
    if (hit.dismount) victim.vehicleId?.let(::mobWith)?.seats?.remove(victim.id)
    val fresh = !victim.inGrace
    val bonus = hit.damage
    if (bonus != null) {
        val damage = (attacker.traits.attack?.damage?.first ?: 1f) + bonus
        if (!victim.hurt(damage, news, false, attacker.id, "entity_attack") && !hit.knockback) return
    }
    if (!hit.knockback || !fresh) return
    val rules = attacker.traits.knockback
    if (rules != null) victim.pushed(attacker.position, HitPush(rules.first, rules.second)) else victim.knockBack(attacker.position)
}

private const val TRAP_HORSES = 4
private const val TRAP_EVENT = "minecraft:spring_trap"
private const val TRAP_PUSH = 0.5f

/**
 * SkeletonHorseTrapGoal's springing, as Basalt's spring_trap: lightning at
 * the trap, then four skeleton horses tamed to [player], each with a
 * skeleton in an iron helmet on it off peaceful; the trap horse is gone.
 */
internal fun FlatWorld.springTrap(trap: Mob, player: Long, items: ItemStacks, random: kotlin.random.Random, news: MutableList<MobNews>) {
    news += MobNews(trap, bolt = trap.position)
    val gauss = java.util.Random(random.nextLong())
    repeat(TRAP_HORSES) {
        val horse = spawnMob(MobKind.SKELETON_HORSE, trap.position, trap.mover.bodyYaw, random = random, spawnEvent = TRAP_EVENT)
        horse.mover.velocity[0] += gauss.nextGaussian().toFloat() * TRAP_PUSH
        horse.mover.velocity[2] += gauss.nextGaussian().toFloat() * TRAP_PUSH
        horse.tameTo(player)
        if (difficulty == Difficulty.PEACEFUL) return@repeat
        val rider = spawnMob(MobKind.SKELETON, horse.position, trap.mover.bodyYaw, random = random, spawnEvent = TRAP_EVENT)
        items.of("minecraft:iron_helmet")?.let { rider.equip(listOf(it)) }
        rideMob(horse, rider, news)
    }
    trap.hidden = true
}
