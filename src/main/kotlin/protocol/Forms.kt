package org.koremc.protocol

import io.netty.buffer.ByteBuf

internal const val MODAL_FORM_RESPONSE = 101

/**
 * A player's answer to the form the server sent as [formId]: the JSON
 * they answered with, [response], or why there's none, [cancelReason], one
 * of [ModalFormResponse.USER_CLOSED] and [ModalFormResponse.USER_BUSY].
 */
data class ModalFormResponse(val formId: Int, val response: String?, val cancelReason: Int?) : ClientPacket {
    companion object {
        /** They closed it. */
        const val USER_CLOSED = 0

        /** It couldn't be shown, as they had another form or a screen like chat up. */
        const val USER_BUSY = 1
    }
}

internal fun decodeModalFormResponse(buffer: ByteBuf) = ModalFormResponse(
    formId = buffer.readVarUInt(),
    response = if (buffer.readBoolean()) buffer.readString() else null,
    cancelReason = if (buffer.readBoolean()) buffer.readUnsignedByte().toInt() else null,
)
