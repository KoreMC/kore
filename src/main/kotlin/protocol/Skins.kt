package org.koremc.protocol

import io.netty.buffer.ByteBuf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import org.koremc.auth.string
import java.util.Base64
import java.util.UUID

/** An image in a skin: RGBA pixels, four bytes each, row by row. */
class SkinImage(val width: Int, val height: Int, val pixels: ByteArray) {
    companion object {
        val NONE = SkinImage(0, 0, ByteArray(0))
    }
}

/** An animation a skin plays by itself, like blinking: its frames, side by side in one image. */
class SkinAnimation(val image: SkinImage, val type: Int, val frames: Float, val expression: Int)

/**
 * A piece a persona skin is made of, as hair or a top: its ID, its type by
 * the game's number for it, the pack it's from, whether it's one every
 * player has, and the product it came with.
 */
data class PersonaPiece(val id: String, val type: Int, val packId: UUID, val isDefault: Boolean, val productId: String)

/** The colours a persona skin tints a piece of [type] with, by the game's name for the type, as "Eyes", each ARGB. */
data class PieceTint(val type: String, val colours: List<Int>)

/**
 * How a player looks to everyone else, as their client described it when
 * they logged in: the skin's image and the geometry that wraps it around
 * them, any animations and cape, and a few flags.
 *
 * A persona skin, made in the game's character creator, comes with the
 * pieces it's made of and their tints too, which the client draws it from:
 * without them, it draws no one.
 */
class Skin(
    /** What the skin is called, which the client knows it by. */
    val fullId: String,
    val playFabId: String,
    /** JSON naming the geometry and any animations to use. */
    val resourcePatch: ByteArray,
    val image: SkinImage,
    val animations: List<SkinAnimation>,
    val cape: SkinImage,
    val capeId: String,
    /** The JSON geometry, or "{}" for the one the resource patch names from the game. */
    val geometry: ByteArray,
    val geometryEngineVersion: ByteArray,
    val animationData: ByteArray,
    val slimArms: Boolean,
    /** The skin's base colour, as ARGB. */
    val colour: Int,
    val premium: Boolean,
    val persona: Boolean,
    val capeOnClassicSkin: Boolean,
    val profileHash: String,
    /**
     * A name for this copy of the skin. Each player's skin gets one of its
     * own, so a client that has seen another skin of the same name doesn't
     * mistake one for the other.
     */
    val id: String = UUID.randomUUID().toString(),
    val personaPieces: List<PersonaPiece> = emptyList(),
    val tints: List<PieceTint> = emptyList(),
) {
    /** This skin, carrying [playFabId], as the player list does for whoever wears it. */
    fun carrying(playFabId: String) = Skin(
        fullId, playFabId, resourcePatch, image, animations, cape, capeId, geometry, geometryEngineVersion, animationData, slimArms, colour,
        premium, persona, capeOnClassicSkin, profileHash, id, personaPieces, tints,
    )
}

/**
 * The skin described by a client's [clientData]. An image the wrong size
 * for its width and height is left out: a skin without one, which the
 * client draws as a default skin, or no cape, or one animation fewer. A
 * skin that doesn't say which version of the game its geometry needs is
 * taken to need [gameVersion].
 */
fun skinFrom(clientData: JsonObject, gameVersion: String): Skin {
    fun bytes(key: String) = clientData.string(key)?.let(::decodeBase64) ?: ByteArray(0)
    fun int(key: String) = (clientData[key] as? JsonPrimitive)?.intOrNull ?: 0
    fun flag(key: String) = (clientData[key] as? JsonPrimitive)?.booleanOrNull ?: false

    val animations = (clientData["AnimatedImageData"] as? JsonArray).orEmpty().mapNotNull { element ->
        val animation = element as? JsonObject ?: return@mapNotNull null
        fun number(key: String) = animation[key] as? JsonPrimitive
        val image = image(number("ImageWidth")?.intOrNull ?: 0, number("ImageHeight")?.intOrNull ?: 0, animation.string("Image")?.let(::decodeBase64))
            ?: return@mapNotNull null
        SkinAnimation(image, number("Type")?.intOrNull ?: 0, number("Frames")?.floatOrNull ?: 1f, number("AnimationExpression")?.intOrNull ?: 0)
    }
    return Skin(
        fullId = clientData.string("SkinId").orEmpty(),
        playFabId = clientData.string("PlayFabId").orEmpty(),
        resourcePatch = bytes("SkinResourcePatch"),
        image = image(int("SkinImageWidth"), int("SkinImageHeight"), bytes("SkinData")) ?: SkinImage.NONE,
        animations = animations,
        cape = image(int("CapeImageWidth"), int("CapeImageHeight"), bytes("CapeData")) ?: SkinImage.NONE,
        capeId = clientData.string("CapeId").orEmpty(),
        geometry = bytes("SkinGeometryData").takeIf { it.isNotEmpty() } ?: "{}".encodeToByteArray(),
        geometryEngineVersion = bytes("SkinGeometryDataEngineVersion").takeIf { it.isNotEmpty() } ?: gameVersion.encodeToByteArray(),
        animationData = bytes("SkinAnimationData"),
        slimArms = clientData.string("ArmSize") == "slim",
        colour = colour(clientData.string("SkinColor")),
        premium = flag("PremiumSkin"),
        persona = flag("PersonaSkin"),
        capeOnClassicSkin = flag("CapeOnClassicSkin"),
        profileHash = clientData.string("ProfileHash").orEmpty(),
        personaPieces = (clientData["PersonaPieces"] as? JsonArray).orEmpty().mapNotNull { element ->
            val piece = element as? JsonObject ?: return@mapNotNull null
            PersonaPiece(
                piece.string("PieceId").orEmpty(),
                pieceType(piece.string("PieceType")),
                piece.string("PackId")?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: UUID(0, 0),
                (piece["IsDefault"] as? JsonPrimitive)?.booleanOrNull ?: false,
                piece.string("ProductId").orEmpty(),
            )
        },
        tints = (clientData["PieceTintColors"] as? JsonArray).orEmpty().mapNotNull { element ->
            val tint = element as? JsonObject ?: return@mapNotNull null
            val colours = (tint["Colors"] as? JsonArray).orEmpty().map { colour((it as? JsonPrimitive)?.content) }
            PieceTint(PIECE_TYPES[pieceType(tint.string("PieceType"))], List(TINT_COLOURS) { colours.getOrElse(it) { 0 } })
        },
    )
}

/**
 * The game's names for the types of persona piece, by their numbers, as
 * Mojang's protocol docs have them. A client's login names them in lower
 * case, with "persona_" before them, as "persona_facial_hair".
 */
private val PIECE_TYPES = listOf(
    "Unknown", "Skeleton", "Body", "Skin", "Bottom", "Feet", "Dress", "Top", "High_Pants", "Hands", "Outerwear", "FacialHair", "Mouth", "Eyes",
    "Hair", "Hood", "Back", "FaceAccessory", "Head", "Legs", "LeftLeg", "RightLeg", "Arms", "LeftArm", "RightArm", "Capes", "ClassicSkin",
    "Emote", "CoCo", "Unsupported",
)
private val UNSUPPORTED_PIECE = PIECE_TYPES.indexOf("Unsupported")

/** The number of the type of piece a login names, as "persona_eyes", or the one for a type the game doesn't support. */
private fun pieceType(name: String?): Int {
    val plain = name?.removePrefix("persona_")?.replace("_", "")?.lowercase() ?: return UNSUPPORTED_PIECE
    val index = PIECE_TYPES.indexOfFirst { it.replace("_", "").lowercase() == plain || it.lowercase() + "s" == plain || it.lowercase() == plain + "s" }
    return if (index < 0) UNSUPPORTED_PIECE else index
}

// How many colours each tint has.
private const val TINT_COLOURS = 4

/** An image of [width] by [height] pixels, or null if [pixels] isn't that many, four bytes each. */
private fun image(width: Int, height: Int, pixels: ByteArray?): SkinImage? =
    pixels?.takeIf { width >= 0 && height >= 0 && it.size.toLong() == width.toLong() * height * 4 }?.let { SkinImage(width, height, it) }

private fun decodeBase64(text: String): ByteArray? = try {
    Base64.getDecoder().decode(text)
} catch (e: IllegalArgumentException) {
    null
}

/**
 * A colour written as `#rrggbb`, which is opaque, or `#aarrggbb`, as ARGB.
 * Anything else, like the `#0` that stands for none, is read as it is.
 */
private fun colour(text: String?): Int {
    val digits = text?.removePrefix("#") ?: return 0
    val value = digits.toLongOrNull(16) ?: return 0
    return if (digits.length == 6) (0xFF000000 or value).toInt() else value.toInt()
}

/** [skin] as the player list carries it, its PlayFab ID aside, which the entry carries itself. */
internal fun ByteBuf.writeSkin(skin: Skin): ByteBuf {
    writeString(skin.id)
    writeByteArray(skin.resourcePatch)
    writeSkinImage(skin.image)
    writeVarUInt(skin.animations.size)
    for (animation in skin.animations) {
        writeSkinImage(animation.image)
        writeVarUInt(animation.type)
        writeFloatLE(animation.frames)
        writeVarUInt(animation.expression)
    }
    writeSkinImage(skin.cape)
    writeByteArray(skin.geometry)
    writeByteArray(skin.geometryEngineVersion)
    writeByteArray(skin.animationData)
    writeString(skin.capeId)
    writeString(skin.fullId)
    writeByte(if (skin.slimArms) SLIM_ARMS else WIDE_ARMS)
    writeIntLE(skin.colour)
    writeVarUInt(skin.personaPieces.size)
    for (piece in skin.personaPieces) {
        writeString(piece.id)
        writeIntLE(piece.type)
        writeUuid(piece.packId)
        writeBoolean(piece.isDefault)
        writeString(piece.productId)
    }
    writeVarUInt(skin.tints.size)
    for (tint in skin.tints) {
        writeString(tint.type) // By name, as the trusted flag is
        repeat(TINT_COLOURS) { writeIntLE(tint.colours.getOrElse(it) { 0 }) }
    }
    writeBoolean(skin.premium)
    writeBoolean(skin.persona)
    writeBoolean(skin.capeOnClassicSkin)
    writeBoolean(false) // Whether it's the primary user's, on a client with split screen
    writeBoolean(true) // Whether it overrides how the player looks otherwise
    // Whether the skin is trusted, by the name of one of the game's three values, Unset, False and True. A client that shows only
    // trusted skins, as it does unless its player says otherwise, draws any other as a default skin, "true" included.
    writeString(TRUSTED)
    return writeString(skin.profileHash)
}

/**
 * A skin as [writeSkin] lays it out, as a client sends it when its player
 * changes skin, carrying [playFabId], which the player list carries apart.
 * The client's word on whether it's trusted is passed over, as that's for
 * the server to say. An image the wrong size is left out, as at login.
 */
internal fun ByteBuf.readSkin(playFabId: String): Skin {
    val id = readString() // The client's name for this copy of it
    val resourcePatch = readByteArray()
    val image = readSkinImage() ?: SkinImage.NONE
    val animations = List(readLength(readVarUInt())) {
        val frames = readSkinImage()
        val type = readVarUInt()
        val count = readFloatLE()
        val expression = readVarUInt()
        frames?.let { SkinAnimation(it, type, count, expression) }
    }.filterNotNull()
    val cape = readSkinImage() ?: SkinImage.NONE
    val geometry = readByteArray()
    val geometryEngineVersion = readByteArray()
    val animationData = readByteArray()
    val capeId = readString()
    val fullId = readString()
    val slimArms = readUnsignedByte().toInt() == SLIM_ARMS
    val colour = readIntLE()
    val pieces = List(readLength(readVarUInt())) { PersonaPiece(readString(), readIntLE(), readUuid(), readBoolean(), readString()) }
    val tints = List(readLength(readVarUInt())) { PieceTint(readString(), List(TINT_COLOURS) { readIntLE() }) }
    val premium = readBoolean()
    val persona = readBoolean()
    val capeOnClassicSkin = readBoolean()
    readBoolean() // Whether it's the primary user's, on a client with split screen
    readBoolean() // Whether it overrides how the player looks otherwise
    readString() // Whether the client trusts it, which is for the server to say
    return Skin(
        fullId, playFabId, resourcePatch, image, animations, cape, capeId, geometry.takeIf { it.isNotEmpty() } ?: "{}".encodeToByteArray(),
        geometryEngineVersion, animationData, slimArms, colour, premium, persona, capeOnClassicSkin, profileHash = readString(), id, pieces, tints,
    )
}

private fun ByteBuf.readSkinImage(): SkinImage? = image(readIntLE(), readIntLE(), readByteArray())

private fun ByteBuf.writeSkinImage(image: SkinImage): ByteBuf = writeIntLE(image.width).writeIntLE(image.height).writeByteArray(image.pixels)

// The name of the trusted-skin flag's value for a skin the server vouches for.
private const val TRUSTED = "True"

// How wide a skin's arms are.
private const val SLIM_ARMS = 0
private const val WIDE_ARMS = 1
