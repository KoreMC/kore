package org.koremc.protocol

import io.netty.buffer.ByteBuf
import org.koremc.world.Vec3

internal const val CHANGE_DIMENSION = 61

/**
 * Takes the client to another dimension: [dimension], by its number,
 * showing it [position] behind the loading screen numbered [loadingScreen],
 * as one of a respawn out of the dimension the player died in, if
 * [respawn]. The client lets go of the chunks and entities it had, asks
 * for the new dimension's, and waits for [PlayerActionAck] to say it's in.
 */
class ChangeDimension(val dimension: Int, val position: Vec3, val respawn: Boolean, val loadingScreen: Int?) : ServerPacket {
    override val id get() = CHANGE_DIMENSION

    override fun encodeBody(out: ByteBuf) {
        out.writeVarInt(dimension)
        out.writeVec3(position)
        out.writeBoolean(respawn)
        out.writeBoolean(loadingScreen != null)
        loadingScreen?.let(out::writeIntLE)
    }
}

/**
 * Tells the client its player, by [runtimeId], is done changing
 * dimension, as BDS's PlayerAction with the dimension change ack, which
 * takes its loading screen away.
 */
class PlayerActionAck(val runtimeId: Long) : ServerPacket {
    override val id get() = PLAYER_ACTION

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(runtimeId)
        out.writeVarInt(PlayerAction.CHANGE_DIMENSION_ACK)
        repeat(2) { out.writeVarInt(0).writeVarUInt(0).writeVarInt(0) } // Where, and where it resulted: nowhere
        out.writeVarInt(0) // The face
    }
}
