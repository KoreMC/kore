package org.koremc.protocol

import io.netty.buffer.ByteBuf
import org.cloudburstmc.nbt.NbtMap

private const val SET_ACTOR_DATA = 39

/** Mojang's IDs for the actor data Kore sends. */
enum class ActorDataId(val id: Int) {
    /** A bitmask of [ActorFlag]s, the first 64 of them. */
    FLAGS(0),
    /** The colour of a sheep's wool, by its dye's number, as a byte. */
    COLOR(3),
    /** A mob's second colour, as a tropical fish's pattern's, as a byte. */
    COLOR_2(82),
    /** A goat's horns, which show on its head. */
    GOAT_HORN_COUNT(122),
    /** Which kind of an actor it is, like the block a falling block is, by its network ID. */
    VARIANT(2),
    /** A mob's second variant, like the flower a brown mooshroom last ate. */
    MARK_VARIANT(43),
    /** The skin a villager is drawn in, of its biome's. */
    SKIN_ID(104),
    /** A shulker's shell: how far it's open, 0 to 100; the face of its block it holds, 0 down to 5 east; whether it's attached, as a short; and the block it's in. */
    SHULKER_PEEK(64),
    SHULKER_ATTACH_FACE(65),
    SHULKER_ATTACHED(66),
    SHULKER_ATTACH_POS(67),
    /** Who a trader's trading with, by their entity ID, 0 for no one; its level, its last level, and its experience. */
    TRADE_TARGET(68),
    TRADE_TIER(101),
    MAX_TRADE_TIER(102),
    TRADE_EXPERIENCE(103),
    /** How long a hopping mob's hop animation lasts, in ticks, as a byte. */
    JUMP_DURATION(10),
    /** The name above an actor's head. */
    NAME(4),
    /** How much more a boat takes before it breaks, as an int. */
    STRUCTURAL_INTEGRITY(1),
    /** How long a boat shakes from a hit, and which way it rocks, as ints. */
    HURT_TIME(11),
    HURT_DIRECTION(12),
    /** How a boat floats, as the JSON of its `minecraft:buoyant`, which the client floats it by. */
    BUOYANCY_DATA(121),
    /** Whose an actor is, like whoever threw a projectile, by their entity ID. */
    OWNER(5),
    /** Who an actor's after, by their entity ID, which a skeleton raises its bow at. */
    TARGET(6),
    /** How far a ghast has charged its shot, as a byte: 1 shows its mouth open to fire. */
    CHARGE_AMOUNT(22),
    /** The block an enderman carries, by its network ID: air's when it carries none. */
    CARRY_BLOCK(23),
    /** A slime's jump state: 0 until it first leaves the ground, then 2 in the air and 1 landed, which its squish and splat show by. */
    SLIME_JUMP(24),
    /** A mob's custom hit boxes, which the client hits it by: a compound of `Hitboxes`, each box's corners and pivot about the mob. */
    HITBOX(118),
    /** Who holds an actor's lead, by their entity ID, -1 for nobody. */
    LEASH_HOLDER(37),
    /** The colour of the particles an area effect cloud gives off, as ARGB, and whether they're as faint as a beacon's, as a byte. */
    EFFECT_COLOR(8),
    EFFECT_AMBIENCE(9),
    /** The firework a rocket is, as its item's NBT, which the client bursts it into the stars of. */
    DISPLAY_FIREWORK(16),
    /** A mount's container: its window's type, its slots, and the slots a point of its strength adds. */
    CONTAINER_TYPE(44),
    CONTAINER_SIZE(45),
    CONTAINER_STRENGTH_SLOTS(46),
    /** A llama's strength, and the most it may be. */
    STRENGTH(75),
    STRENGTH_MAX(76),
    /** A horse's flags, as its mad bit, under the firework's number. */
    HORSE_FLAGS(16),
    /** What potion a tipped arrow shows it's tipped with, past the plain potions, as its number and 1, as a byte. */
    CUSTOM_DISPLAY(18),

    /** A minecart's block shown in it, how far up, and a lit TNT cart's fuse. */
    DISPLAY_BLOCK(16),
    DISPLAY_OFFSET(17),
    FUSE_TIME(55),
    /** What potion a tipped arrow's tipped with, or a thrown potion is, by its number, as a short. */
    AUX_VALUE_DATA(36),
    AIR_SUPPLY(7),
    /** How much experience an orb holds, which sets how big it looks. */
    VALUE(15),
    SCALE(38),
    AIR_SUPPLY_MAX(42),
    WIDTH(53),
    HEIGHT(54),
    /**
     * How far across an area effect cloud spreads, as a float, how long it
     * lasts, as an int, and how much it shrinks a tick and as it's used, as
     * floats, which the client would shrink it by itself.
     */
    CLOUD_RADIUS(61),
    CLOUD_DURATION(95),
    CLOUD_CHANGE_RATE(97),
    CLOUD_CHANGE_ON_PICKUP(98),
    /** Whether the name shows even when the actor is hidden from view, as a byte. */
    ALWAYS_SHOW_NAME(81),
    /** The rest of the [ActorFlag]s, from bit 64 up. */
    FLAGS_2(92),
    /** An armour stand's pose, 0 to 12, as an int. */
    ARMOR_STAND_POSE(79),
    /** Where a fishing hook's coming fish is, from the hook, and its angle, as floats. */
    FISH_X(33),
    FISH_Z(34),
    FISH_ANGLE(35),
    /** A player's flags, as a byte: their sleeping bit. */
    PLAYER_FLAGS(26),
    /** The bed a player sleeps in, as a block position. */
    BED_POSITION(28),
    /** Where a player stood as they got into bed, as a vector. */
    ENTER_BED_POSITION(133),
    /** The effects whose particles show around an actor, packed into a long. */
    VISIBLE_MOB_EFFECTS(131),
    /** Where a rider sits on what it rides, from the vehicle's position, as a vector. */
    SEAT_OFFSET(56),
    /** Whether a rider's turning is held, and by how many degrees, and how far the seat turns it. */
    SEAT_LOCK_ROTATION(57),
    SEAT_LOCK_DEGREES(58),
    SEAT_ROTATION_OFFSET(59),
    SEAT_ROTATION_DEGREES(60),
}

/** Bits in an actor's [ActorDataId.FLAGS]: what it's doing, and what the game should do with it. */
enum class ActorFlag(val bit: Int) {
    ON_FIRE(0),
    SNEAKING(1),
    SPRINTING(3),
    /** A horse rearing up on its back legs. */
    STANDING(39),
    /** A mob in love, fed, which gives off hearts. */
    IN_LOVE(7),
    /** A young mob, drawn small with a big head. */
    BABY(11),
    /** An arrow shot from a bow drawn all the way, which trails sparks. */
    CRITICAL(13),
    /** Using what it holds, like eating. */
    USING_ITEM(4),
    INVISIBLE(5),
    SHOW_NAME(14),
    ALWAYS_SHOW_NAME(15),
    /** A mob that stands still, as the client neither moves nor animates it. */
    NO_AI(16),
    /** An actor that makes no sound. */
    SILENT(17),
    CAN_CLIMB(19),
    CAN_WALK(22),
    /** A sheep with its wool sheared off. */
    SHEARED(31),
    /** Flying with an elytra. */
    GLIDING(32),
    /** An elder guardian's: its beam's quicker and stronger. */
    ELDER(33),
    /** A guardian on its way somewhere, which keeps its spikes in. */
    MOVING(34),

    /** A lit TNT cart's. */
    IGNITED(10),
    /** Without this, the client counts the player's air down as though they were underwater. */
    BREATHING(35),
    /** A thrown potion that's lingering, which the client draws as one. */
    LINGERING(47),
    HAS_COLLISION(48),
    /** Without this, the player floats rather than falls. */
    HAS_GRAVITY(49),
    /** A trident thrown with an enchantment, which shines, and one flying back to whoever threw it, by its Loyalty. */
    ENCHANTED(52),
    RETURN_TRIDENT(53),
    /** Spinning, launched by Riptide, which hurts whoever the actor spins into. */
    DAMAGE_NEARBY_MOBS(56),
    SWIMMING(57),
    /** Holding up a shield. */
    BLOCKING(72),
    SLEEPING(76),
}

/** One item of an actor's synced data: an ID, and a value of one of the types Mojang allows. */
sealed interface DataItem {
    val id: ActorDataId
}

data class ByteItem(override val id: ActorDataId, val value: Byte) : DataItem

data class ShortItem(override val id: ActorDataId, val value: Short) : DataItem

data class IntItem(override val id: ActorDataId, val value: Int) : DataItem

data class FloatItem(override val id: ActorDataId, val value: Float) : DataItem

data class LongItem(override val id: ActorDataId, val value: Long) : DataItem

data class Vec3Item(override val id: ActorDataId, val value: org.koremc.world.Vec3) : DataItem

data class StringItem(override val id: ActorDataId, val value: String) : DataItem

data class BlockPosItem(override val id: ActorDataId, val value: org.koremc.world.BlockPos) : DataItem

data class NbtItem(override val id: ActorDataId, val value: NbtMap) : DataItem

/** The flags item for [flags], of those below bit 64, which it holds. */
fun flagsItem(flags: Set<ActorFlag>) = LongItem(ActorDataId.FLAGS, bitsOf(flags, from = 0))

/** The second flags item for [flags], of those from bit 64 up, which it holds. */
fun secondFlagsItem(flags: Set<ActorFlag>) = LongItem(ActorDataId.FLAGS_2, bitsOf(flags, from = Long.SIZE_BITS))

/** [flags] as bits of a long, of those from bit [from] for as many as a long holds. */
private fun bitsOf(flags: Set<ActorFlag>, from: Int) =
    flags.filter { it.bit - from in 0 until Long.SIZE_BITS }.fold(0L) { bits, flag -> bits or (1L shl (flag.bit - from)) }

/**
 * Changes an actor's synced data. [tick] ties the change to one of the
 * client's input ticks, so it can rewind to apply it; 0 applies it now.
 */
data class SetActorData(
    val runtimeId: Long,
    val items: List<DataItem>,
    val tick: Long = 0,
    /** Its entity's synced properties now, by their place among them, as an armadillo's rolled-up state. */
    val properties: List<Pair<Int, Int>> = emptyList(),
    val floatProperties: List<Pair<Int, Float>> = emptyList(),
) : ServerPacket {
    override val id get() = SET_ACTOR_DATA

    override fun encodeBody(out: ByteBuf) {
        out.writeVarULong(runtimeId)
        out.writeActorData(items)
        out.writeVarUInt(properties.size)
        for ((index, value) in properties) out.writeVarUInt(index).writeVarInt(value)
        out.writeVarUInt(floatProperties.size)
        for ((index, value) in floatProperties) out.writeVarUInt(index).writeFloatLE(value)
        out.writeVarULong(tick)
    }

}

// Each value's type, as Mojang numbers them.
private const val BYTE = 0
private const val SHORT = 1
private const val INT = 2
private const val FLOAT = 3
private const val STRING = 4
private const val COMPOUND = 5
private const val BLOCK_POS = 6
private const val LONG = 7
private const val VEC3 = 8

/** [items] as an actor's synced data list, as both `SetActorData` and the packets adding actors carry it. */
internal fun ByteBuf.writeActorData(items: List<DataItem>): ByteBuf {
    writeVarUInt(items.size)
    // In order of ID, which some of the client's handling relies on.
    for (item in items.sortedBy { it.id.id }) {
        writeVarUInt(item.id.id)
        when (item) {
            is ByteItem -> writeType(BYTE).writeByte(item.value.toInt())
            is ShortItem -> writeType(SHORT).writeShortLE(item.value.toInt())
            is IntItem -> writeType(INT).writeVarInt(item.value)
            is FloatItem -> writeType(FLOAT).writeFloatLE(item.value)
            is LongItem -> writeType(LONG).writeVarLong(item.value)
            is Vec3Item -> writeType(VEC3).writeFloatLE(item.value.x).writeFloatLE(item.value.y).writeFloatLE(item.value.z)
            is StringItem -> writeType(STRING).writeString(item.value)
            is BlockPosItem -> writeType(BLOCK_POS).writeBlockPos(item.value)
            is NbtItem -> writeType(COMPOUND).writeNbt(item.value)
        }
    }
    return this
}

/** A value's type goes out twice: as a varint, then again as a single byte, which 1.26.40 added. */
private fun ByteBuf.writeType(type: Int): ByteBuf = writeVarUInt(type).writeByte(type)
