package org.koremc.command

import org.koremc.GameData
import org.koremc.protocol.CommandPermission
import org.koremc.world.Dimension
import org.koremc.world.Vec3
import kotlin.math.atan2
import kotlin.math.sqrt

/** How far above a player's feet `anchored eyes` puts the command, as BDS puts it. */
private const val PLAYER_EYES = 1.52f

/** How far up anything else's eyes are for `anchored eyes`, as a share of its height. */
private const val MOB_EYES = 0.9f

/**
 * What a command `/execute` runs runs as: [outer], who ran `/execute`,
 * whose permission it keeps, as [entity], which `@s` means, at [origin],
 * facing the way [yaw] and [pitch] say, in [dimension]. [positionOf] is
 * the entity the position was taken from, if it was, whose eyes or feet
 * `anchored` moves it to. [home] is the overworld's game of the world it
 * runs in.
 */
data class ExecuteSource(
    val outer: CommandSource,
    override val entity: Selectable?,
    override val origin: Vec3,
    override val yaw: Float,
    override val pitch: Float,
    val dimension: Dimension,
    val positionOf: Selectable?,
    val home: GameData? = null,
) : CommandSource {
    /** What runs is named for whoever it runs as, or else for who ran `/execute`. */
    override val name get() = entity?.name ?: outer.name
    override val permission: CommandPermission get() = outer.permission

    companion object {
        /** A chain's start: [source] as it is, in [dimension] of the world [home] is the overworld of, unless it's a chain already. */
        fun of(source: CommandSource, dimension: Dimension, home: GameData? = null): ExecuteSource = source as? ExecuteSource
            ?: ExecuteSource(source, source.entity, source.origin, source.yaw, source.pitch, source.entity?.dimension ?: dimension, source.entity, home)
    }
}

/** Where [entity]'s eyes are, or its feet, for `anchored` and `facing entity`. */
internal fun anchorOf(entity: Selectable, eyes: Boolean): Vec3 {
    if (!eyes) return entity.feet
    val up = if (entity.isPlayer) PLAYER_EYES else entity.height * MOB_EYES
    return Vec3(entity.feet.x, entity.feet.y + up, entity.feet.z)
}

/** The yaw and pitch that look from [from] at [to], as BDS's `facing` works them out, which for the same spot is -90 and 0. */
internal fun facing(from: Vec3, to: Vec3): Pair<Float, Float> {
    val dx = (to.x - from.x).toDouble()
    val dy = (to.y - from.y).toDouble()
    val dz = (to.z - from.z).toDouble()
    val length = sqrt(dx * dx + dy * dy + dz * dz)
    if (length < 0.0001) return -90f to 0f
    val yaw = Math.toDegrees(atan2(dz, dx)) - 90
    val pitch = -Math.toDegrees(atan2(dy, sqrt(dx * dx + dz * dz)))
    return yaw.toFloat() to pitch.toFloat()
}
