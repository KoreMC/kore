package org.koremc.protocol

import io.netty.buffer.ByteBuf
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.registry.ItemStack
import org.koremc.world.Vec3

private const val ADD_ACTOR = 13
private const val REMOVE_ACTOR = 14
private const val ADD_ITEM_ACTOR = 15
private const val TAKE_ITEM_ACTOR = 17
private const val MOVE_ACTOR_ABSOLUTE = 18
internal const val ACTOR_EVENT = 27
private const val SET_ACTOR_MOTION = 40
private const val MOTION_PREDICTION_HINTS = 157
private const val SYNC_ACTOR_PROPERTY = 165
private const val COMPLETED_USING_ITEM = 142
private const val INVENTORY_SLOT = 50

/** The window and container ID of a player's own items: the hotbar and the rest of the inventory. */
const val INVENTORY_WINDOW = 0

/** The windows of the player's offhand and armour. */
const val OFFHAND_WINDOW = 119
const val ARMOUR_WINDOW = 120

/** An item entity's size, a quarter of a block each way. */
private const val ITEM_SIZE = 0.25f

/** The actor data every item entity has: it falls, and it's an item's size. */
private val ITEM_DATA = listOf(
    flagsItem(setOf(ActorFlag.HAS_GRAVITY, ActorFlag.CAN_CLIMB)),
    FloatItem(ActorDataId.WIDTH, ITEM_SIZE),
    FloatItem(ActorDataId.HEIGHT, ITEM_SIZE),
)

/**
 * An item lying in the world, appearing to the client: the entity
 * [entityId], with the [stack] it holds, at [position] and moving at
 * [velocity] blocks a tick. Kore gives entities the same unique and
 * runtime IDs.
 */
data class AddItemActor(val entityId: Long, val stack: ItemStack, val position: Vec3, val velocity: Vec3) : ServerPacket {
    override val id get() = ADD_ITEM_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeItemInstance(stack)
        out.writeVec3(position)
        out.writeVec3(velocity)
        out.writeActorData(ITEM_DATA)
        out.writeBoolean(false) // Whether it came from fishing
    }
}

/**
 * An experience orb appearing to the client: the entity [entityId], worth
 * [value], at [position] and moving at [velocity] blocks a tick.
 */
data class AddExperienceOrb(val entityId: Long, val position: Vec3, val velocity: Vec3, val value: Int) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString("minecraft:xp_orb")
        out.writeVec3(position)
        out.writeVec3(velocity)
        out.writeFloatLE(0f).writeFloatLE(0f) // Pitch and yaw
        out.writeFloatLE(0f) // Head yaw
        out.writeFloatLE(0f) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(listOf(flagsItem(setOf(ActorFlag.HAS_GRAVITY)), IntItem(ActorDataId.VALUE, value), FloatItem(ActorDataId.WIDTH, ITEM_SIZE), FloatItem(ActorDataId.HEIGHT, ITEM_SIZE)))
        out.writeVarUInt(0) // Int properties
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

/**
 * A falling block appearing to the client: the entity [entityId], drawn
 * as the block [block], by its network ID, [size] each way, at [position]
 * and moving at [velocity] blocks a tick.
 */
data class AddFallingBlock(val entityId: Long, val block: Int, val position: Vec3, val velocity: Vec3, val size: Float) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString("minecraft:falling_block")
        out.writeVec3(position)
        out.writeVec3(velocity)
        out.writeFloatLE(0f).writeFloatLE(0f) // Pitch and yaw
        out.writeFloatLE(0f) // Head yaw
        out.writeFloatLE(0f) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(
            listOf(
                // Falling, but not colliding: the server says where it is, and it starts inside the block it was.
                flagsItem(setOf(ActorFlag.HAS_GRAVITY)),
                IntItem(ActorDataId.VARIANT, block),
                FloatItem(ActorDataId.WIDTH, size),
                FloatItem(ActorDataId.HEIGHT, size),
            ),
        )
        out.writeVarUInt(0) // Int properties
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

/**
 * An area effect cloud, as a lingering potion leaves, the entity
 * [entityId], lying at [position], spreading [radius] blocks across, its
 * particles in [colour], ARGB. Kore shrinks it, so the client is told it
 * lasts for ever and barely shrinks, and hears of its radius as it changes.
 */
data class AddEffectCloud(val entityId: Long, val position: Vec3, val radius: Float, val colour: Int) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString(AREA_EFFECT_CLOUD)
        out.writeVec3(position)
        out.writeVec3(Vec3(0f, 0f, 0f))
        out.writeFloatLE(0f).writeFloatLE(0f) // Pitch and yaw
        out.writeFloatLE(0f) // Head yaw
        out.writeFloatLE(0f) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(
            listOf(
                flagsItem(emptySet()),
                IntItem(ActorDataId.EFFECT_COLOR, colour),
                ByteItem(ActorDataId.EFFECT_AMBIENCE, 0),
                FloatItem(ActorDataId.CLOUD_RADIUS, radius),
                IntItem(ActorDataId.CLOUD_DURATION, Int.MAX_VALUE),
                FloatItem(ActorDataId.CLOUD_CHANGE_RATE, Float.MIN_VALUE),
                FloatItem(ActorDataId.CLOUD_CHANGE_ON_PICKUP, Float.MIN_VALUE),
            ),
        )
        out.writeVarUInt(0) // Int properties
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

/**
 * A boat or chest boat appearing to the client: the entity [entityId], of
 * the game's [type], at [position], moving at [velocity] blocks a tick,
 * facing [yaw], seen as [data] says, its wood and how it floats.
 */
data class AddBoat(val entityId: Long, val type: String, val position: Vec3, val velocity: Vec3, val yaw: Float, val data: List<DataItem>) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString(type)
        out.writeVec3(position)
        out.writeVec3(velocity)
        out.writeFloatLE(0f).writeFloatLE(yaw) // Pitch and yaw
        out.writeFloatLE(yaw) // Head yaw
        out.writeFloatLE(yaw) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(data)
        out.writeVarUInt(0) // Int properties
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

/** A lightning bolt striking, as the entity [entityId], which the client draws and flashes from [position] up. */
/** A leash knot on a fence appearing to the client: the entity [entityId], at [position]. */
data class AddLeashKnot(val entityId: Long, val position: Vec3) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString("minecraft:leash_knot")
        out.writeVec3(position)
        out.writeVec3(Vec3(0f, 0f, 0f))
        out.writeFloatLE(0f).writeFloatLE(0f) // Pitch and yaw
        out.writeFloatLE(0f) // Head yaw
        out.writeFloatLE(0f) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(listOf(flagsItem(emptySet())))
        out.writeVarUInt(0) // Int properties
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

data class AddLightning(val entityId: Long, val position: Vec3) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString(LIGHTNING_BOLT)
        out.writeVec3(position)
        out.writeVec3(Vec3(0f, 0f, 0f))
        out.writeFloatLE(0f).writeFloatLE(0f) // Pitch and yaw
        out.writeFloatLE(0f) // Head yaw
        out.writeFloatLE(0f) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(listOf(flagsItem(emptySet())))
        out.writeVarUInt(0) // Int properties
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

/**
 * A mob appearing to the client: the entity [entityId], of the game's
 * [type], like `minecraft:cow`, its feet at [position], moving at
 * [velocity] blocks a tick, facing [yaw], with [health] of its
 * [maxHealth], [flags] of its own, like a baby's, drawn [scale] times as
 * big, [width] across and [height] tall, a sheep's wool [colour]ed, and
 * [properties] of its entity's, by their place among them, like its
 * climate variant.
 */
data class AddMob(
    val entityId: Long,
    val type: String,
    val position: Vec3,
    val velocity: Vec3,
    val yaw: Float,
    val health: Float,
    val maxHealth: Float,
    val flags: Set<ActorFlag>,
    val scale: Float,
    val width: Float,
    val height: Float,
    val colour: Int?,
    val properties: List<Pair<Int, Int>>,
    /** Its float properties, by their place among those synced, as [properties]. */
    val floatProperties: List<Pair<Int, Float>> = emptyList(),
    /** Its variant and mark variant, a brown mooshroom's or a rabbit's coat, and how long its last hop's animation lasts. */
    val variant: Int = 0,
    val markVariant: Int = 0,
    val jumpDuration: Int = 0,
    /** Its file's marker components, as saddled or tamed, by their flag numbers. */
    val markers: Set<Int> = emptySet(),
    /** Its movement, which a rider's client steers it by, and a horse's jump strength and the most it may be. */
    val movement: Float? = null,
    val jump: Pair<Float, Float>? = null,
    /** More of what's seen of it, as a horse's flags. */
    val extra: List<DataItem> = emptyList(),
    /** Its air, full: its `minecraft:breathable`'s total. */
    val air: Int = MOB_AIR.toInt(),
) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString(type)
        out.writeVec3(position)
        out.writeVec3(velocity)
        out.writeFloatLE(0f).writeFloatLE(yaw) // Pitch and yaw
        out.writeFloatLE(yaw) // Head yaw
        out.writeFloatLE(yaw) // Body yaw
        // Its health, as BDS sends first of a mob's attributes, each its name, least, now and most.
        out.writeVarUInt(1 + (if (movement != null) 1 else 0) + (if (jump != null) 1 else 0))
        out.writeString(HEALTH_ATTRIBUTE).writeFloatLE(0f).writeFloatLE(health).writeFloatLE(maxHealth)
        movement?.let { out.writeString(MOVEMENT_ATTRIBUTE).writeFloatLE(0f).writeFloatLE(it).writeFloatLE(Float.MAX_VALUE) }
        jump?.let { (strength, most) -> out.writeString(JUMP_ATTRIBUTE).writeFloatLE(0f).writeFloatLE(strength).writeFloatLE(most) }
        out.writeActorData(mobData(flags, scale, width, height, colour, variant, markVariant, jumpDuration, markers, air) + extra)
        out.writeVarUInt(properties.size)
        for ((index, value) in properties) out.writeVarUInt(index).writeVarInt(value)
        out.writeVarUInt(floatProperties.size)
        for ((index, value) in floatProperties) out.writeVarUInt(index).writeFloatLE(value)
        out.writeRidesNothing()
    }

    private companion object {
        const val HEALTH_ATTRIBUTE = "minecraft:health"
        const val MOVEMENT_ATTRIBUTE = "minecraft:movement"
        const val JUMP_ATTRIBUTE = "minecraft:horse.jump_strength"
    }
}

/** The flags every mob has: it falls, bumps into things, walks, climbs and breathes. */

/** A mob's air, full, as BDS sends every mob's, so the client never takes it for drowning. */
private const val MOB_AIR: Short = 300

/** A mob's actor data: its [flags], with every mob's, its air, its size, and a sheep's [colour]. */
fun mobData(
    flags: Set<ActorFlag>,
    scale: Float,
    width: Float,
    height: Float,
    colour: Int?,
    variant: Int = 0,
    markVariant: Int = 0,
    jumpDuration: Int = 0,
    markers: Set<Int> = emptySet(),
    air: Int = MOB_AIR.toInt(),
): List<DataItem> = listOfNotNull(
    // Its file's marker components, as saddled or tamed, are flags by number.
    LongItem(ActorDataId.FLAGS, flagsItem(flags).value or bits(markers, from = 0)),
    bits(markers, from = Long.SIZE_BITS).takeIf { it != 0L }?.let { LongItem(ActorDataId.FLAGS_2, it) },
    ShortItem(ActorDataId.AIR_SUPPLY, air.toShort()),
    ShortItem(ActorDataId.AIR_SUPPLY_MAX, air.toShort()),
    FloatItem(ActorDataId.SCALE, scale),
    FloatItem(ActorDataId.WIDTH, width),
    FloatItem(ActorDataId.HEIGHT, height),
    colour?.let { ByteItem(ActorDataId.COLOR, it.toByte()) },
    IntItem(ActorDataId.VARIANT, variant),
    IntItem(ActorDataId.MARK_VARIANT, markVariant),
    jumpDuration.takeIf { it > 0 }?.let { ByteItem(ActorDataId.JUMP_DURATION, it.toByte()) },
)

/** The flag numbers among [flags] from [from], for as many as a long holds, as bits. */
private fun bits(flags: Set<Int>, from: Int) = flags.filter { it - from in 0 until Long.SIZE_BITS }.fold(0L) { all, flag -> all or (1L shl (flag - from)) }

/**
 * [rider] getting on or off [vehicle], by their unique IDs: as the one
 * that steers, or a passenger behind them, or off.
 */
fun actorLink(vehicle: Long, rider: Long, on: Boolean, passenger: Boolean = false, immediate: Boolean = false) =
    org.koremc.protocol.SetActorLinkPacket(
        org.koremc.protocol.ProtocolTypes.ActorLink(
            org.koremc.protocol.ProtocolTypes.ActorUniqueID(vehicle),
            org.koremc.protocol.ProtocolTypes.ActorUniqueID(rider),
            type = when {
                !on -> LINK_REMOVE
                passenger -> LINK_PASSENGER
                else -> LINK_RIDER
            },
            immediate = immediate,
            passengerInitiated = true,
            vehicleAngularVelocity = 0f,
        ),
    )

/** SetActorLink's kinds. */
private const val LINK_REMOVE = 0
private const val LINK_RIDER = 1
private const val LINK_PASSENGER = 2

/** That an entity appearing rides nothing: no entity, nor a block, as someone sitting on one would. */
internal fun ByteBuf.writeRidesNothing() {
    writeVarUInt(0) // Entities it rides or is ridden by
    writeBoolean(false) // A block it rides
}

/**
 * Something thrown or shot appearing to the client: the entity [entityId],
 * of the game's [type], like `minecraft:snowball`, thrown by the entity
 * [thrower], its bottom at [position], moving at [velocity] blocks a tick,
 * pointing the way [pitch] and [yaw] say, with [flags] of its own, like an
 * arrow's sparks, and [properties] of its entity set, by their place among
 * its properties, like an egg's climate variant, for a tipped arrow, the
 * [potion] it's tipped with, for a thrown potion, the potion it is,
 * [bottle], and for a firework rocket, its item's NBT, [firework], which
 * it bursts into the stars of. It's a quarter of a block each way, as an
 * item is.
 */
data class AddProjectile(
    val entityId: Long,
    val type: String,
    val thrower: Long,
    val position: Vec3,
    val velocity: Vec3,
    val pitch: Float = 0f,
    val yaw: Float = 0f,
    val flags: Set<ActorFlag> = emptySet(),
    val properties: List<Pair<Int, Int>> = emptyList(),
    val potion: Int? = null,
    val bottle: Int? = null,
    val firework: NbtMap? = null,
    /** Its box, which the client aims at it by: a ghast's fireball is a block across, a shulker's bullet over half one. */
    val width: Float = ITEM_SIZE,
    val height: Float = ITEM_SIZE,
) : ServerPacket {
    override val id get() = ADD_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
        out.writeVarULong(entityId)
        out.writeString(type)
        out.writeVec3(position)
        out.writeVec3(velocity)
        out.writeFloatLE(pitch).writeFloatLE(yaw)
        out.writeFloatLE(yaw) // Head yaw
        out.writeFloatLE(yaw) // Body yaw
        out.writeVarUInt(0) // Attributes
        out.writeActorData(
            listOfNotNull(
                flagsItem(setOf(ActorFlag.HAS_GRAVITY, ActorFlag.CAN_CLIMB) + flags),
                LongItem(ActorDataId.OWNER, thrower),
                FloatItem(ActorDataId.WIDTH, width),
                FloatItem(ActorDataId.HEIGHT, height),
                potion?.let { ShortItem(ActorDataId.AUX_VALUE_DATA, it.toShort()) },
                potion?.takeIf { it > LAST_PLAIN_POTION }?.let { ByteItem(ActorDataId.CUSTOM_DISPLAY, (it + 1).toByte()) },
                bottle?.let { ShortItem(ActorDataId.AUX_VALUE_DATA, it.toShort()) },
                firework?.let { NbtItem(ActorDataId.DISPLAY_FIREWORK, it) },
            ),
        )
        out.writeVarUInt(properties.size)
        for ((index, value) in properties) out.writeVarUInt(index).writeVarInt(value)
        out.writeVarUInt(0) // Float properties
        out.writeRidesNothing()
    }
}

/**
 * The properties an entity of the game's [type] has, like an egg's climate
 * variant, which the client must hear of before it can show one: each an
 * enum, by its [EnumProperty.name], with the values it takes. The client
 * names them by their place in [properties].
 */
data class SyncActorProperty(val type: String, val properties: List<SyncedProperty>) : ServerPacket {
    override val id get() = SYNC_ACTOR_PROPERTY

    override fun encodeBody(out: ByteBuf) {
        val listed = properties.map { property ->
            val nbt = NbtMap.builder().putString("name", property.name)
            when (property) {
                is EnumProperty -> nbt.putInt("type", ENUM_PROPERTY).putList("enum", NbtType.STRING, property.values)
                is IntProperty -> nbt.putInt("type", INT_PROPERTY).putInt("min", property.min).putInt("max", property.max)
                is FloatProperty -> nbt.putInt("type", FLOAT_PROPERTY).putFloat("min", property.min).putFloat("max", property.max)
                is BoolProperty -> nbt.putInt("type", BOOL_PROPERTY)
            }
            nbt.build()
        }
        out.writeNbt(NbtMap.builder().putList("properties", NbtType.COMPOUND, listed).putString("type", type).build())
    }

    private companion object {
        /** How the game numbers each type of property. */
        const val INT_PROPERTY = 0
        const val FLOAT_PROPERTY = 1
        const val BOOL_PROPERTY = 2
        const val ENUM_PROPERTY = 3
    }
}

/** An entity's property, called [name], as the client is told of it. */
sealed interface SyncedProperty {
    val name: String
}

/** An entity's property that's one of [values], called [name]. */
data class EnumProperty(override val name: String, val values: List<String>) : SyncedProperty
data class IntProperty(override val name: String, val min: Int, val max: Int) : SyncedProperty
data class FloatProperty(override val name: String, val min: Float, val max: Float) : SyncedProperty
data class BoolProperty(override val name: String) : SyncedProperty

/** The last of the potions with no effect of their own, like an awkward potion, which a tipped arrow shows nothing of. */
private const val LAST_PLAIN_POTION = 4

/** The game's name for lightning bolts, which the sound of their thunder names too. */
const val LIGHTNING_BOLT = "minecraft:lightning_bolt"

/** The game's name for the cloud a lingering potion leaves. */
private const val AREA_EFFECT_CLOUD = "minecraft:area_effect_cloud"

/** An entity gone from the client's world, by its unique ID. */
data class RemoveActor(val entityId: Long) : ServerPacket {
    override val id get() = REMOVE_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarLong(entityId)
    }
}

/** The item entity [itemId] flying to the entity [takerId] that picked it up. The client shows it, then the item goes. */
data class TakeItemActor(val itemId: Long, val takerId: Long) : ServerPacket {
    override val id get() = TAKE_ITEM_ACTOR

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(itemId)
        out.writeVarULong(takerId)
    }
}

/**
 * An entity at a new [position], which the client moves it to smoothly
 * over a few ticks, or, for a [teleport], puts it at at once. The
 * position is the client's for the entity, which for an item is an
 * eighth of a block above where it lies.
 */
data class MoveActorAbsolute(
    val entityId: Long,
    val position: Vec3,
    val onGround: Boolean,
    val teleport: Boolean = false,
    val pitch: Float = 0f,
    val yaw: Float = 0f,
    /** Which way its head turns, for a mob that looks about; the way it faces otherwise. */
    val headYaw: Float = yaw,
) : ServerPacket {
    override val id get() = MOVE_ACTOR_ABSOLUTE

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(entityId)
        out.writeByte((if (onGround) ON_GROUND else 0) or (if (teleport) TELEPORT else 0))
        out.writeVec3(position)
        // Pitch, yaw and head yaw, a byte each, of 256 to the turn.
        out.writeByte(angleByte(pitch)).writeByte(angleByte(yaw)).writeByte(angleByte(headYaw))
    }

    private companion object {
        const val ON_GROUND = 0b1
        const val TELEPORT = 0b10
    }
}

/** [degrees] as a byte, of 256 to the turn. */
private fun angleByte(degrees: Float) = (degrees * 256 / 360).toInt()

/**
 * The entity [entityId] set moving by [motion], in blocks a tick, as a
 * knock or a push sets it going, which the client carries on from as it
 * moves the entity, its own player too.
 */
data class SetActorMotion(val entityId: Long, val motion: Vec3) : ServerPacket {
    override val id get() = SET_ACTOR_MOTION

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(entityId)
        out.writeVec3(motion)
        out.writeVarULong(0) // The server's tick, which only matters to corrections of where the client's player is
    }
}

/**
 * Tells the client the entity [entityId] goes on at [motion] a tick, so it
 * carries it on itself between moves rather than trailing behind them, as
 * every projectile's use_motion_prediction_hints asks.
 */
data class MotionHint(val entityId: Long, val motion: Vec3, val onGround: Boolean = false) : ServerPacket {
    override val id get() = MOTION_PREDICTION_HINTS

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(entityId)
        out.writeVec3(motion)
        out.writeBoolean(onGround)
    }
}

/**
 * Tells the client its player is done using the item [itemId], as [method]
 * has it, like [LOADED_CROSSBOW] once a crossbow's loaded by holding it
 * long enough, so it stops drawing it back.
 */
data class CompletedUsingItem(val itemId: Int, val method: Int) : ServerPacket {
    override val id get() = COMPLETED_USING_ITEM

    override fun encodeBody(out: ByteBuf) {
        out.writeShortLE(itemId)
        out.writeIntLE(method)
    }

    companion object {
        /** A crossbow, loaded as its use ran out, as Mojang's server says it. */
        const val LOADED_CROSSBOW = -1
    }
}

/**
 * Something happening to the entity [entityId] that the client shows, like
 * [UPDATE_STACK_SIZE], with [data] about it. The client sends some of its
 * own player's, like [EATING_ITEM], for the server to show everyone, its
 * own player too.
 */
data class ActorEvent(val entityId: Long, val event: Int, val data: Int) : ServerPacket, ClientPacket {
    override val id get() = ACTOR_EVENT

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(entityId)
        out.writeByte(event)
        out.writeVarInt(data)
        out.writeBoolean(false) // A point to fire at, which only some events aim for
    }

    companion object {
        /** An entity hurt: it flinches, tinted red, and a player's view shakes. */
        const val HURT = 2

        /** An entity dying: it falls over, tinted red. */
        const val DEATH = 3

        /** A mob's attack: it swings its arms. */
        const val SWING = 4
        /** A mob drinking a potion, as a witch does. */
        const val DRINK_POTION = 29
        /** A mob drinking milk, as a wandering trader does. */
        const val DRINK_MILK = 78
        /** A silverfish hiding in a block: its merge puff. */
        const val SILVERFISH_MERGE = 27

        /** An entity that died coming back to life, as a player respawning does: it stands up again, whole. */
        const val SPAWN_ALIVE = 18

        /** A firework rocket bursting into the stars its [ActorDataId.DISPLAY_FIREWORK] has. */
        const val FIREWORKS_EXPLODE = 25

        /** An arrow quivering as it sticks in a block. The data is for how many ticks. */
        const val ARROW_SHAKE = 39

        /** Smoke from a mount that threw its rider, and hearts from one tamed. */
        const val TAME_FAIL = 6
        const val TAME_SUCCESS = 7

        /** A sheep bowing its head to eat the grass under it. */
        const val EAT_GRASS = 10

        /** Hearts rising from a mob, as one fed falls in love, or one's born. */
        const val LOVE_HEARTS = 21

        /** A baby mob fed, which gives off the happy villager's sparkles. */
        const val BABY_AGE = 60

        /** A Totem of Undying saving an entity: its particles, and for the player it saved, the totem rising before their eyes. */
        const val TALISMAN_ACTIVATE = 65

        /**
         * A player eating or drinking, which the client sends every few
         * ticks while it does: the sound of it, and the bits of what they
         * eat that fly from their mouth. The data is the item's network ID,
         * shifted up 16 bits, and its data value.
         */
        const val EATING_ITEM = 57

        /** An item entity's stack changing size, as when items merge. The data is how many it holds now. */
        const val UPDATE_STACK_SIZE = 69

        /** What the player charges, like a crossbow loading, being done charging, which stops them drawing it back again while they hold use down. */
        const val FINISHED_CHARGING_ITEM = 74
    }
}

/**
 * A slot of the player's own items holding [stack], with the ID [stackId],
 * or nothing. The client takes it as it is, as it does when the server
 * changes items outside a request of its own, like picking one up. The
 * [window] is the player's inventory, or their offhand or armour.
 */
data class InventorySlot(val slot: Int, val stack: ItemStack?, val stackId: Int, val window: Int = INVENTORY_WINDOW) : ServerPacket {
    override val id get() = INVENTORY_SLOT

    override fun encodeBody(out: ByteBuf) {
        out.writeVarUInt(window)
        out.writeVarUInt(slot)
        out.writeBoolean(false) // A container within the window, which the player's own items don't need
        out.writeBoolean(false) // A storage item, like a bundle, to put it in
        out.writeItemInstance(stack, stackId)
    }
}
