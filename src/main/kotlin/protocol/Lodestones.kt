package org.koremc.protocol

import io.netty.buffer.ByteBuf
import org.cloudburstmc.nbt.NbtMap

internal const val POSITION_TRACKING_BROADCAST = 153
internal const val POSITION_TRACKING_REQUEST = 154

/** A client asking where the lodestone a compass's tracking handle [trackingId] names is. */
data class PositionTrackingRequest(val trackingId: Int) : ClientPacket

internal fun decodePositionTrackingRequest(buffer: ByteBuf): PositionTrackingRequest {
    buffer.readUnsignedByte() // The action, which is only ever a query
    return PositionTrackingRequest(buffer.readVarInt())
}

/**
 * Where the lodestone a tracking handle [trackingId] names is, as BDS's
 * PositionTrackingDBServerBroadcast tells clients: [action] is an update,
 * its lodestone gone, or no such handle, with the handle's record.
 */
data class PositionTrackingBroadcast(val action: Int, val trackingId: Int, val record: NbtMap) : ServerPacket {
    override val id get() = POSITION_TRACKING_BROADCAST

    override fun encodeBody(out: ByteBuf) {
        out.writeByte(action)
        out.writeVarInt(trackingId)
        out.writeNbt(record)
    }

    companion object {
        const val UPDATE = 0
        const val DESTROY = 1
        const val NOT_FOUND = 2
    }
}
