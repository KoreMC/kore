package org.koremc.world

import org.koremc.entity.Rider
import org.koremc.entity.Seen
import org.koremc.entity.Traits
import org.koremc.entity.Vehicle
import org.koremc.entity.RiderBody
import org.koremc.entity.ridePosition
import org.koremc.entity.stopNav

/** Mobs that sit low in a seat, as Basalt's LOW_RIDERS: grown, half a block lower. */
private val LOW_RIDERS = setOf(
    "minecraft:zombie", "minecraft:zombie_villager", "minecraft:zombie_villager_v2", "minecraft:husk", "minecraft:drowned",
    "minecraft:skeleton", "minecraft:stray", "minecraft:wither_skeleton", "minecraft:bogged", "minecraft:parched",
    "minecraft:piglin", "minecraft:piglin_brute", "minecraft:pillager", "minecraft:vindicator", "minecraft:evocation_illager",
)
private const val LOW_RIDING_OFFSET = -0.5f

/** A mob as a rider sits, as Basalt's mob_body: its position is its feet, and a grown low rider sits lower. */
internal fun Mob.riderBody() = RiderBody(
    heightOffset = 0f,
    ridingOffset = if (kind.entity in LOW_RIDERS && !baby) LOW_RIDING_OFFSET else 0f,
    width = width, height = height, families = traits.families,
)

/** Seats [rider] on [vehicle], as Basalt's ride_mob: a free seat its rideable gives it, with the mount sound. Whether it got on. */
internal fun FlatWorld.rideMob(vehicle: Mob, rider: Mob, news: MutableList<MobNews>): Boolean {
    if (rider.vehicleId != null || vehicle.dead || rider.dead || vehicle === rider) return false
    val seats = vehicle.seats ?: return false
    if (!seats.add(Rider(rider.id, rider.riderBody(), player = false))) return false
    rider.vehicleId = vehicle.id
    rider.mover.stopNav()
    seatMobRiders(vehicle)
    news += MobNews(vehicle, sound = "mount")
    return true
}

/** Puts the mobs riding [vehicle] in their seats, as it stands now. */
internal fun FlatWorld.seatMobRiders(vehicle: Mob) {
    val seats = vehicle.seats ?: return
    for (rider in seats.riders) {
        if (rider.player) continue
        val on = mobWith(rider.id) ?: continue
        val at = ridePosition(vehicle.mover.position, vehicle.mover.bodyYaw, seats.seatOffset(rider.id))
        on.sitAt(at, vehicle.onGround)
    }
}

/** Lets go the riders whose mount is gone or dead, and takes off the seats the mobs no longer there had. */
internal fun FlatWorld.keepMobRiders() {
    for (mob in mobs) {
        val seats = mob.seats ?: continue
        for (rider in seats.riders.filter { !it.player }) {
            val on = mobWith(rider.id)
            if (on == null || on.dead || on.vehicleId != mob.id || mob.dead) {
                seats.remove(rider.id)
                on?.vehicleId = null
            }
        }
    }
    for (mob in mobs) {
        val vehicle = mob.vehicleId?.let(::mobWith)
        // A parrot on a player's shoulder is kept by its seat there, and a mob in a boat by the boat.
        if (vehicle == null && shoulders[mob.vehicleId]?.has(mob.id) == true) continue
        if (vehicle == null && mob.vehicleId?.let(::boatWith)?.seats?.has(mob.id) == true) continue
        if (vehicle == null && mob.vehicleId?.let(::cartWith)?.seats?.has(mob.id) == true) continue
        if (vehicle == null || vehicle.seats?.has(mob.id) != true) mob.vehicleId = null else seatMobRiders(vehicle)
    }
}

/**
 * `minecraft:addrider`, as Basalt's add_riders: a new mob that comes with
 * riders has each made where it stands, by its spawn event, and seated, a
 * spider jockey's skeleton or a camel husk's husk.
 */
internal fun FlatWorld.addRiders(vehicle: Mob, random: kotlin.random.Random) {
    for ((entity, event) in vehicle.traits.addRiders) {
        val seats = vehicle.seats ?: return
        if (seats.riders.size >= (vehicle.traits.rideable?.seatCount ?: 0)) return
        val kind = MobKind.entries.firstOrNull { it.entity == namespacedEntity(entity) } ?: continue
        val rider = spawnMob(kind, vehicle.position, vehicle.mover.bodyYaw, random = random, spawnEvent = event ?: org.koremc.entity.EntityDefinition.SPAWNED)
        if (!rideMob(vehicle, rider, mutableListOf())) removeMob(rider.id)
    }
}

private fun namespacedEntity(name: String) = if (':' in name) name else "minecraft:$name"

/*
 * Parrots on players' shoulders, as Basalt ports them: a tamed parrot's
 * find_mount takes a player as a mob it may ride, by the player's rideable
 * (player.json), whose two seats are for the parrot_tame family. A parrot
 * sits there as its player moves, until the player jumps.
 */

/** find_mount's boarding of a player: the parrot takes the next shoulder. Whether it got on. */
internal fun FlatWorld.shoulderMount(player: Seen, rider: Mob): Boolean {
    if (rider.vehicleId != null || rider.dead) return false
    val seats = shoulders.getOrPut(player.id) { Vehicle(Traits.PLAYER_RIDEABLE) }
    if (!seats.add(Rider(rider.id, rider.riderBody(), player = false))) {
        if (seats.riders.isEmpty()) shoulders.remove(player.id)
        return false
    }
    rider.vehicleId = player.id
    rider.mover.stopNav()
    seatShoulder(player, rider)
    return true
}

/** Sits a parrot on its shoulder as its player stands now. */
private fun FlatWorld.seatShoulder(player: Seen, rider: Mob) {
    val seats = shoulders[player.id] ?: return
    val eye = floatArrayOf(player.feet[0], player.feet[1] + player.eyeHeight, player.feet[2])
    rider.sitAt(ridePosition(eye, player.yaw, seats.seatOffset(rider.id)), false)
}

/** Keeps the parrots on their shoulders as their players move, and forgets the seats of parrots, or players, gone. */
internal fun FlatWorld.keepShoulders(players: List<Seen>) {
    if (shoulders.isEmpty()) return
    val iterator = shoulders.entries.iterator()
    while (iterator.hasNext()) {
        val (id, seats) = iterator.next()
        val player = players.firstOrNull { it.id == id }
        for (rider in seats.riders.toList()) {
            val on = mobWith(rider.id)
            if (on == null || on.dead || on.vehicleId != id || player == null) {
                seats.remove(rider.id)
                if (on?.vehicleId == id) on.vehicleId = null
            }
        }
        if (seats.riders.isEmpty()) iterator.remove() else for (rider in seats.riders) mobWith(rider.id)?.let { seatShoulder(player!!, it) }
    }
}

/** Lets the parrots off a player's shoulders where they sit: they jumped, or left. */
fun FlatWorld.shouldersOff(player: Long) {
    val seats = shoulders.remove(player) ?: return
    for (rider in seats.riders) mobWith(rider.id)?.takeIf { it.vehicleId == player }?.vehicleId = null
}
