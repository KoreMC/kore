package org.koremc.protocol

import io.netty.buffer.ByteBuf
import org.koremc.world.BlockPos
import org.koremc.world.Vec3

private const val PLAY_SOUND = 86
private const val STOP_SOUND = 87
private const val SPAWN_PARTICLE_EFFECT = 118
private const val UPDATE_SOUND_DATA = 348
private const val RECORD_STARTED = 352

/** How finely a sound's position goes on the wire: in eighths of a block. */
private const val SOUND_POSITION_SCALE = 8

/** The kind of change to a sound that stops it, the first of those [UpdateSoundData] can make. */
private const val STOP = 0

/**
 * Plays the sound the game calls [sound], like `record.cat`, at
 * [position], at [volume] and [pitch]. A sound played with a [handle] can
 * be stopped by it later, with [UpdateSoundData].
 */
data class PlaySound(val sound: String, val position: Vec3, val volume: Float, val pitch: Float, val handle: Long? = null) : ServerPacket {
    override val id get() = PLAY_SOUND

    override fun encodeBody(out: ByteBuf) {
        out.writeString(sound)
        out.writeBlockPos(BlockPos((position.x * SOUND_POSITION_SCALE).toInt(), (position.y * SOUND_POSITION_SCALE).toInt(), (position.z * SOUND_POSITION_SCALE).toInt()))
        out.writeFloatLE(volume)
        out.writeFloatLE(pitch)
        out.writeVarInt(0) // How many times it plays again
        out.writeBoolean(false) // Whether players out of range hear it
        out.writeBoolean(handle != null)
        handle?.let(out::writeLongLE)
        out.writeBoolean(false) // A place in the sound to start from
        out.writeBoolean(false) // A wait before it starts
        out.writeBoolean(false) // An entity it follows
    }
}

/** Tells the client the jukebox at [position] has started the song it plays as [handle], which it ties to the jukebox. */
data class RecordStarted(val position: BlockPos, val handle: Long) : ServerPacket {
    override val id get() = RECORD_STARTED

    override fun encodeBody(out: ByteBuf) {
        out.writeBlockPos(position)
        out.writeLongLE(handle)
    }
}

/**
 * Stops the sound played as [handle], as a jukebox's song stops. The
 * packet carries one change to a sound: stopping it, or setting its volume,
 * pitch, fade or place in it, or pausing or resuming it, which Kore doesn't
 * need.
 */
data class UpdateSoundData(val handle: Long) : ServerPacket {
    override val id get() = UPDATE_SOUND_DATA

    override fun encodeBody(out: ByteBuf) {
        out.writeLongLE(handle)
        // The change: which of the kinds it is, then the kind's own fields, which for stopping are only its kind again, as a byte.
        // Item stack actions are laid out the same way.
        out.writeVarUInt(STOP)
        out.writeByte(STOP)
    }
}

/** Stops the sound the game calls [sound] wherever the player hears it, or every sound, for none. */
data class StopSound(val sound: String?) : ServerPacket {
    override val id get() = STOP_SOUND

    override fun encodeBody(out: ByteBuf) {
        out.writeString(sound.orEmpty())
        out.writeBoolean(sound == null)
        out.writeBoolean(false) // Whether the old music stops too
    }
}

/** Shows the particle effect the game calls [name], like `minecraft:heart_particle`, at [position], in the overworld. */
data class SpawnParticleEffect(val name: String, val position: Vec3, val molang: String? = null) : ServerPacket {
    override val id get() = SPAWN_PARTICLE_EFFECT

    override fun encodeBody(out: ByteBuf) {
        out.writeByte(0) // The overworld
        out.writeVarLong(-1) // No entity it follows
        out.writeVec3(position)
        out.writeString(name)
        // Molang variables to set for it, as JSON
        out.writeBoolean(molang != null)
        molang?.let(out::writeString)
    }
}
