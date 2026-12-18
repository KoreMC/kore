package org.koremc.world

import org.koremc.registry.ItemCooldown
import org.koremc.registry.ItemStack
import org.koremc.registry.LOYALTY
import org.koremc.registry.levelOf
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** How fast something thrown leaves the hand, in blocks a tick. */
const val THROW_SPEED = 1.5f

/** How much faster a snowball or an egg falls each tick, in blocks a tick, and how much of its speed the air takes each tick. */
private const val GRAVITY = 0.03
private const val DRAG = 0.01

/** How much faster an ender pearl falls each tick, which the air doesn't slow. */
private const val ENDER_PEARL_GRAVITY = 0.025

/** How much faster an arrow falls each tick, and a trident. */
private const val ARROW_GRAVITY = 0.05
private const val TRIDENT_GRAVITY = 0.1

/** How wide and tall a projectile is, and a trident, taller. */
internal const val PROJECTILE_SIZE = 0.25f
private const val TRIDENT_HEIGHT = 0.35f

/** How far below its thrower's eyes a snowball or an arrow leaves their hand. */
private const val EYE_DROP = 0.1f

/** How far past a projectile's path its thrower must be before it can hit them, as BDS's look for its owner grows the path. */
private const val LEFT_THROWER_BY = 1.0

/** How much further than their box a projectile hits someone, each way. */
private const val HIT_REACH = 0.3

/** The furthest a projectile goes between looks at the blocks in its way, in blocks, so it can't pass through one. */
private const val STEP = 0.2

/** How little of a block a projectile must reach into for it to count. */
private const val EDGE = 1e-4

/** How far below the world a projectile falls before it's gone. */
private const val VOID_DEPTH = 64

/** How long an arrow stays stuck in a block before it's gone, in ticks: a minute. */
private const val ARROW_LIFETIME = 60 * 20

/** How much of its speed an arrow keeps, back the way it came, as it bounces off someone it didn't hurt. */
private const val BOUNCE = -0.1f

/** How long a Flame bow's arrow burns, in ticks. */
const val ARROW_FIRE_TICKS = 100

/** How long an arrow that's been through lava burns, in ticks, as BDS's did. */
const val LAVA_FIRE_TICKS = 160

/** How much of its speed a trident keeps falling away from someone it hurt, back the way it came, across and up and down. */
private const val FALL_AWAY_ACROSS = -0.01f
private const val FALL_AWAY_UP = -0.1f

/** How long a trident with Loyalty lies where it landed before it heads back, in ticks, and how it flies back, by each level of Loyalty. */
private const val LOYALTY_WAIT = 4
private const val LOYALTY_RISE = 0.015
private const val LOYALTY_PULL = 0.05
private const val LOYALTY_KEPT = 0.95

/** How long an ender pearl's thrower waits to throw another, in ticks: a second, and how much it hurts them where it takes them, as a fall does. */
private const val ENDER_PEARL_COOLDOWN = 20
const val ENDER_PEARL_DAMAGE = 5f

/** How long a wind charge's thrower waits to throw another, in ticks: half a second, how big it is, and how hard it hits whoever it hits. */
private const val WIND_CHARGE_COOLDOWN = 10
private const val WIND_CHARGE_SIZE = 0.3125f
private const val WIND_CHARGE_DAMAGE = 1f

/**
 * How far above the top of the world a wind charge, which nothing pulls
 * down, flies before it bursts, as the game has it, and how long one flies
 * at most, in ticks, a minute, where the game would leave it behind in a
 * part of the world nobody's near.
 */
private const val WIND_CHARGE_CEILING = 30
private const val WIND_CHARGE_LIFETIME = 60 * 20

/** How fast a thrown potion leaves the hand, in blocks a tick, how far above the way its thrower looks, in degrees, and how much faster it falls each tick. */
private const val POTION_SPEED = 0.5f
private const val POTION_TILT = -20f
private const val POTION_GRAVITY = 0.05

/** How long a projectile that can be turned back can't be again, once thrown or turned back, in ticks: half a second. */
private const val DEFLECT_IMMUNITY = 10

/** How many ticks ahead clients are shown a fireball or a wither's skull, as Geyser shows them. */
internal const val SHOWN_AHEAD = 3

/**
 * A ghast's fireball sets off at 0.1 blocks a tick, gains 0.1 along its way
 * each tick and keeps 95% of its speed, as Java's does: about 4 blocks in
 * its first half second, so it can be hit back, and near 1.9 at its fastest.
 */
private const val FIREBALL_ACCELERATION = 0.1f
private const val FIREBALL_DRAG = 0.05

/** How big a ghast's fireball is, and a blaze's, llama spit and the dragon's, a shulker's bullet and a wither's skull, as their entity files have them. */
private const val FIREBALL_SIZE = 1f
private const val SMALL_FIREBALL_SIZE = 0.31f
private const val SHULKER_BULLET_SIZE = 0.625f
private const val WITHER_SKULL_SIZE = 0.15f

/** How hard a ghast's fireball hits whoever it hits, a blaze's, llama spit, a shulker's bullet and a breeze's wind charge, as their `impact_damage` has it. */
private const val FIREBALL_DAMAGE = 6f
private const val SMALL_FIREBALL_DAMAGE = 5f
private const val LLAMA_SPIT_DAMAGE = 1f
private const val SHULKER_BULLET_DAMAGE = 4f
private const val BREEZE_CHARGE_DAMAGE = 1f

/** How much faster llama spit falls each tick, and a shulker's bullet with nobody to follow. */
private const val LLAMA_SPIT_GRAVITY = 0.06
private const val SHULKER_BULLET_GRAVITY = 0.05

/** How fast a shulker's bullet flies after whoever it follows, in blocks a tick, and how much of the way toward them it turns each tick. */
private const val SHULKER_BULLET_SPEED = 0.4f
/**
 * A shulker bullet's course, as Basalt ports BDS's ProjectileComponent: it
 * steers a fifth of the way to its course's speed each tick, that speed
 * growing by 1.025 a tick up to 1 an axis; it heads straight at its target
 * within this squared distance of it, else a block at a time, each course
 * lasting 10 to 50 ticks at 0.15 a tick.
 */
private const val STEER_GROWTH = 1.025f
private const val STEER_SHARE = 0.2f
private const val BULLET_NEAR = 4f
private const val BULLET_STEP = 0.15f
private const val COURSE_TICKS = 10
private const val COURSE_SPREAD = 5

/** The game's egg, and its climate variant, which its look goes by, as the game's own egg entity has them. */
const val EGG_ENTITY = "minecraft:egg"
const val CLIMATE_VARIANT = "minecraft:climate_variant"
val CLIMATE_VARIANTS = listOf("temperate", "warm", "cold")

/**
 * What flies: the item it's thrown from, if it's thrown, and the entity it
 * flies as, as the game names them, and what the entity's called, as the
 * game's own entities have them: how much faster it falls each tick, how
 * much of its speed the air takes, how far below its thrower's eyes it
 * leaves them, the wait before its thrower can throw another, if there is
 * one, an egg's climate variant, by its place in [CLIMATE_VARIANTS],
 * whether it sticks in a block it hits, as an arrow does, rather than
 * breaking, how wide and tall it is, how hard it hits whoever it hits, if
 * it hurts, whether a hit turns it back, as one turns a wind charge, and
 * how much speed it gains along its way each tick, as a ghast's fireball,
 * and whether clients are shown where it'll be a few ticks on, as a
 * fireball or a wither's skull is, so they draw it where it is.
 */
enum class ProjectileKind(
    val item: String?,
    val entity: String,
    val title: String,
    val gravity: Double = GRAVITY,
    val drag: Double = DRAG,
    val drop: Float = 0f,
    val cooldown: ItemCooldown? = null,
    val climate: Int? = null,
    val sticks: Boolean = false,
    val width: Float = PROJECTILE_SIZE,
    val height: Float = PROJECTILE_SIZE,
    val impact: Float = 0f,
    val deflects: Boolean = false,
    val speed: Float = THROW_SPEED,
    val tilt: Float = 0f,
    val uncertainty: Float = 0f,
    val uncertaintyPerDifficulty: Float = 0f,
    val deflectImmunity: Int = DEFLECT_IMMUNITY,
    val homing: Boolean = false,
    val breaksWhenHit: Boolean = false,
    val mobShot: Boolean = false,
    val acceleration: Float = 0f,
    val shownAhead: Boolean = false,
) {
    SNOWBALL("minecraft:snowball", "minecraft:snowball", "Snowball", drop = EYE_DROP),
    // A frostbite's, which flies as a snowball does, and does nobody harm either, but breaks into bits of ice.
    ICE_BALL("minecraft:ice_ball", "minecraft:ice_ball", "Ice Ball", drop = EYE_DROP),
    EGG("minecraft:egg", EGG_ENTITY, "Egg", climate = 0),
    BROWN_EGG("minecraft:brown_egg", EGG_ENTITY, "Egg", climate = 1),
    BLUE_EGG("minecraft:blue_egg", EGG_ENTITY, "Egg", climate = 2),
    ENDER_PEARL(
        "minecraft:ender_pearl", "minecraft:ender_pearl", "Ender Pearl", ENDER_PEARL_GRAVITY, drag = 0.0, cooldown = ItemCooldown("ender_pearl", ENDER_PEARL_COOLDOWN),
    ),
    ARROW(null, "minecraft:arrow", "Arrow", ARROW_GRAVITY, drop = EYE_DROP, sticks = true),
    TRIDENT(null, "minecraft:thrown_trident", "Trident", TRIDENT_GRAVITY, drop = EYE_DROP, sticks = true, height = TRIDENT_HEIGHT),
    WIND_CHARGE(
        "minecraft:wind_charge", "minecraft:wind_charge_projectile", "Wind Charge", gravity = 0.0, drag = 0.0, cooldown = ItemCooldown("wind_charge", WIND_CHARGE_COOLDOWN),
        width = WIND_CHARGE_SIZE, height = WIND_CHARGE_SIZE, impact = WIND_CHARGE_DAMAGE, deflects = true,
    ),
    // It flies until it bursts, through whoever's in its way, and along whatever blocks are.
    FIREWORK(null, "minecraft:fireworks_rocket", "Firework Rocket", gravity = 0.0, drag = 0.0),
    SPLASH_POTION("minecraft:splash_potion", "minecraft:splash_potion", "Potion", POTION_GRAVITY, drop = EYE_DROP, speed = POTION_SPEED, tilt = POTION_TILT),
    LINGERING_POTION("minecraft:lingering_potion", "minecraft:lingering_potion", "Lingering Potion", POTION_GRAVITY, drop = EYE_DROP, speed = POTION_SPEED, tilt = POTION_TILT),
    // A bottle o' enchanting, thrown as a potion is, which breaks into experience.
    XP_BOTTLE("minecraft:experience_bottle", "minecraft:xp_bottle", "Bottle o' Enchanting", POTION_GRAVITY, drop = EYE_DROP, speed = POTION_SPEED, tilt = POTION_TILT, mobShot = true),
    // What mobs shoot, as their entity files have it: a ghast's fireball, which a hit turns back, and explodes; a blaze's,
    // which sets alight what it hits; a llama's spit; a shulker's bullet, which follows whoever it's shot at, and a hit
    // breaks; a wither's skulls, the blue one slower, and turned back by a hit; and a breeze's wind charge.
    FIREBALL(
        null, "minecraft:fireball", "Fireball", gravity = 0.0, drag = FIREBALL_DRAG, width = FIREBALL_SIZE, height = FIREBALL_SIZE, impact = FIREBALL_DAMAGE,
        deflects = true, speed = FIREBALL_ACCELERATION, deflectImmunity = 0, mobShot = true, acceleration = FIREBALL_ACCELERATION, shownAhead = true,
    ),
    SMALL_FIREBALL(
        null, "minecraft:small_fireball", "Small Fireball", gravity = 0.0, drag = 0.0, width = SMALL_FIREBALL_SIZE, height = SMALL_FIREBALL_SIZE,
        impact = SMALL_FIREBALL_DAMAGE, deflects = true, speed = 1.3f, uncertainty = 10f, deflectImmunity = 0, mobShot = true, shownAhead = true,
    ),
    LLAMA_SPIT(
        null, "minecraft:llama_spit", "Llama Spit", LLAMA_SPIT_GRAVITY, drag = 0.0, width = SMALL_FIREBALL_SIZE, height = SMALL_FIREBALL_SIZE,
        impact = LLAMA_SPIT_DAMAGE, deflects = true, speed = 1.5f, uncertainty = 10f, uncertaintyPerDifficulty = 4f, deflectImmunity = 0, mobShot = true,
    ),
    SHULKER_BULLET(
        null, "minecraft:shulker_bullet", "Shulker Bullet", SHULKER_BULLET_GRAVITY, drag = 0.0, width = SHULKER_BULLET_SIZE, height = SHULKER_BULLET_SIZE,
        impact = SHULKER_BULLET_DAMAGE, speed = SHULKER_BULLET_SPEED, homing = true, breaksWhenHit = true, mobShot = true,
    ),
    WITHER_SKULL(
        null, "minecraft:wither_skull", "Wither Skull", gravity = 0.0, drag = 0.0, width = WITHER_SKULL_SIZE, height = WITHER_SKULL_SIZE,
        speed = 1.2f, uncertainty = 7.5f, uncertaintyPerDifficulty = 1f, mobShot = true, shownAhead = true,
    ),
    WITHER_SKULL_DANGEROUS(
        null, "minecraft:wither_skull_dangerous", "Wither Skull", gravity = 0.0, drag = 0.0, width = WITHER_SKULL_SIZE, height = WITHER_SKULL_SIZE,
        deflects = true, speed = 0.6f, uncertainty = 7.5f, uncertaintyPerDifficulty = 1f, deflectImmunity = 0, mobShot = true, shownAhead = true,
    ),
    BREEZE_WIND_CHARGE(
        null, "minecraft:breeze_wind_charge_projectile", "Wind Charge", gravity = 0.0, drag = 0.0, width = WIND_CHARGE_SIZE, height = WIND_CHARGE_SIZE,
        impact = BREEZE_CHARGE_DAMAGE, deflects = true, speed = 0.7f, uncertainty = 5f, uncertaintyPerDifficulty = 4f, mobShot = true,
    ),
    ;

    /** Whether it's an egg, of any colour. */
    val egg get() = entity == EGG_ENTITY

    /** Whether it's a thrown potion, which carries the potion it is as its [Projectile.item]. */
    val thrownPotion get() = this == SPLASH_POTION || this == LINGERING_POTION

    /** Whether it's a wind charge, a player's or a breeze's, which bursts. */
    val windCharge get() = this == WIND_CHARGE || this == BREEZE_WIND_CHARGE

    /** Whether it's a wither's skull, of either colour. */
    val witherSkull get() = this == WITHER_SKULL || this == WITHER_SKULL_DANGEROUS

    /** Whether nothing pulls it down, so it flies on until it hits something, or goes after a minute. */
    val floats get() = gravity == 0.0 && this != FIREWORK

    companion object {
        /** What [item] is thrown as, or null for an item that isn't thrown. */
        fun thrownFrom(item: String) = entries.find { it.item == item }
    }
}

/**
 * What an arrow carries from what shot it: its [damage] at a block a tick,
 * which it hurts by the more the faster it goes, whether it's [critical],
 * shot from a bow drawn all the way or a crossbow, the [punch] of the bow's
 * Punch, whether it [burns], from Flame, whether picking it up once it
 * lands gives the arrow back, [returned], as it does unless it was spared
 * being used up, the [potion] it's tipped with, if it is, and how many it
 * passes through, as [piercing], from a crossbow's Piercing.
 */
data class ArrowShot(
    val damage: Float,
    val critical: Boolean = false,
    val punch: Int = 0,
    val burns: Boolean = false,
    val returned: Boolean = true,
    val potion: Int? = null,
    val piercing: Int = 0,
)

/**
 * Something thrown or shot, flying through the world: the entity [id], a
 * [kind], thrown by the entity [thrower], with its bottom at [position],
 * moving at [velocity] blocks a tick, for an arrow, what it was shot with,
 * [arrow], and for a trident, its [item], as worn and enchanted as it was,
 * and whether it was thrown in creative, [fromCreative], which gives
 * nothing back. A thrown potion or firework rocket is its [item] too, and
 * a rocket bursts once it's flown for its [fuse], in ticks. One launched
 * by hand [climbs], faster and faster, rather than flying straight on, as
 * one shot from a crossbow does. A shulker's bullet follows its [target].
 */
class Projectile(
    val id: Long,
    val kind: ProjectileKind,
    thrower: Long,
    position: Vec3,
    velocity: Vec3,
    val arrow: ArrowShot? = null,
    val item: ItemStack? = null,
    val fromCreative: Boolean = false,
    val fuse: Int = 0,
    val climbs: Boolean = false,
    val target: Long? = null,
) : Tagged {
    /** Its tags, which `/tag` and plugins give it, and selectors pick it out by, in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    /** A trident's Loyalty, which brings it back to whoever threw it. */
    val loyalty = item?.levelOf(LOYALTY) ?: 0

    /** The potion a thrown potion is, by its number. */
    val potion: Int? = item?.aux?.takeIf { kind.thrownPotion }

    /** Whoever threw it, or last turned it back. */
    var thrower = thrower
        private set

    var position = position
        private set

    var velocity = velocity
        private set

    /** Ticks since it was thrown, and how old it was when it was thrown, or last turned back. */
    var age = 0
        private set
    var thrownAt = 0
        private set
    /** Whether it keeps the speed it has, as a ghast's fireball does once it's turned back, rather than gaining. */
    internal var steady = false
        private set

    /** Whether it gains speed along its way now: a ghast's fireball, till it's turned back. */
    internal val accelerates get() = kind.acceleration > 0f && !steady

    /** Whether it has left whoever threw it, its path grown by a block clear of them, after which it can hit them, as BDS's HasLeftOwner. */
    internal var leftThrower = false

    /** Whether a hit would turn it back now, as it does a wind charge, but in the first half second after it's thrown, or turned back. */
    val deflectable get() = kind.deflects && age - thrownAt >= kind.deflectImmunity

    /** Which way it points, as the way it last flew: its yaw and pitch, in degrees. */
    var yaw = yawOf(velocity)
        private set
    var pitch = pitchOf(velocity)
        private set

    /** The block an arrow's stuck in, if it's landed, and for how many ticks. */
    var stuckIn: BlockPos? = null
        private set
    var stuckFor = 0
        private set

    /** Whether it moved in the last tick, or landed. */
    var moved = false
        private set

    /** Whether a command moved it since the last tick, and whether one had by this tick, which those who see it see it jump to. */
    private var jumped = false
    var snapped = false
        private set

    /** Those a piercing arrow's passed through, which it doesn't hit again. */
    val pierced = mutableSetOf<Long>()

    /** A shulker bullet's course: the speed it steers towards, the ticks until it picks a new course, and its axis, 0 x to 2 z, -1 before its first. */
    internal var steer = FloatArray(3)
    internal var steps = 0
    internal var axis = -1

    /** Whether a trident's hurt someone, and hurts nobody else until it lands. */
    var spent = false
        private set

    /** Whether a trident with Loyalty is flying back to whoever threw it, through whatever's in the way, and whether it set off this tick. */
    var returning = false
        private set
    var setOffBack = false
        private set

    /** Flies it a tick, to [to], moving at [velocity] now. */
    internal fun flown(to: Vec3, velocity: Vec3) {
        position = to
        this.velocity = velocity
        if (velocity.x != 0f || velocity.y != 0f || velocity.z != 0f) {
            yaw = yawOf(velocity)
            pitch = pitchOf(velocity)
        }
        age++
        moved = true
    }

    /** Sticks it at [at], in the block at [pos], still, pointing the way it flew in, and for a trident that fell away from someone, ready to hurt again. */
    internal fun stick(at: Vec3, pos: BlockPos) {
        position = at
        velocity = Vec3(0f, 0f, 0f)
        spent = false
        stuckIn = pos
        stuckFor = 0
        age++
        moved = true
    }

    /** Leaves it where it's stuck another tick, or where a command moved it. Returns how long it's been stuck. */
    internal fun stayStuck(): Int {
        moved = snapped
        return ++stuckFor
    }

    /** Frees it from the block it was stuck in, which went, to fall. */
    internal fun unstick() {
        stuckIn = null
        stuckFor = 0
    }

    /**
     * Puts it [at] a point, as a command does, and nothing else: one that's
     * flying flies on from there, and one that's landed stays landed, for
     * whoever's there to pick up at once, until the block it was stuck in
     * goes.
     */
    fun teleport(at: Vec3) {
        position = at
        jumped = true
    }

    /** How much longer a Flame bow's arrow burns, in ticks: five seconds from the bow, as on BDS. */
    var fireTicks = if (arrow?.burns == true) ARROW_FIRE_TICKS else 0
        internal set

    /** Whether it's burning, which lights TNT it hits and sets alight whoever it hurts. */
    val burning get() = fireTicks > 0

    /** Whether it caught fire or its fire went out this tick, for those who see it. */
    var fireChanged = false
        internal set

    /** Puts its fire out, as water does. */
    internal fun putOut() {
        if (fireTicks == 0) return
        fireTicks = 0
        fireChanged = true
    }

    /** Sets it alight for [ticks], as lava does, unless it's burning longer already. */
    internal fun catchFire(ticks: Int) {
        if (fireTicks == 0) fireChanged = true
        fireTicks = maxOf(fireTicks, ticks)
    }

    /**
     * What it last bounced off, which it passes by until it's clear of it,
     * rather than bouncing off it again every tick from its edge.
     */
    var bouncedOff: Long? = null
        internal set

    /** Bounces it back off [off], someone or something it didn't hurt, slower, as off a shield. */
    fun bounce(off: Long? = null) {
        velocity = Vec3(velocity.x * BOUNCE, velocity.y * BOUNCE, velocity.z * BOUNCE)
        bouncedOff = off
    }

    /** Turns it back, as the entity [by] hits it, flying [velocity] now, as theirs. */
    /**
     * Where it'll be [ticks] on, flying on as it does, through anything, as
     * Geyser shows Bedrock clients a fireball: they glide what they see to
     * where they're told over a few ticks, so one told where it is now draws
     * it behind, where nobody can hit it.
     */
    fun ahead(ticks: Int = SHOWN_AHEAD): Vec3 {
        var (x, y, z) = position
        var v = velocity
        repeat(ticks) {
            x += v.x; y += v.y; z += v.z
            if (steady) return@repeat
            val length = kotlin.math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
            val gain = if (length > 0f) kind.acceleration / length else 0f
            val keep = (1 - kind.drag).toFloat()
            v = Vec3((v.x + v.x * gain) * keep, (v.y + v.y * gain) * keep, (v.z + v.z * gain) * keep)
        }
        return Vec3(x, y, z)
    }

    fun deflect(by: Long, velocity: Vec3) {
        thrower = by
        this.velocity = velocity
        steady = true
        thrownAt = age
        leftThrower = false
    }

    /** Has a trident fall away from someone it hurt, hurting nobody else until it lands. */
    fun fallAway() {
        velocity = Vec3(velocity.x * FALL_AWAY_ACROSS, velocity.y * FALL_AWAY_UP, velocity.z * FALL_AWAY_ACROSS)
        spent = true
    }

    /** Sets a trident with Loyalty off back to whoever threw it. */
    internal fun setOffBack() {
        stuckIn = null
        stuckFor = 0
        returning = true
        setOffBack = true
    }

    /** Flies a returning trident a tick toward [eyes], whoever threw it, moving at [velocity], rising toward them by [rise]. */
    internal fun flyBack(velocity: Vec3, rise: Float) {
        flown(Vec3(position.x + velocity.x, position.y + rise + velocity.y, position.z + velocity.z), velocity)
    }

    /** Lets a returning trident whose thrower's gone fall where it is. */
    internal fun stopReturning() {
        returning = false
    }

    /** Starts a tick, forgetting what happened in the last. */
    internal fun startTick() {
        fireChanged = false
        if (fireTicks > 0 && --fireTicks == 0) fireChanged = true
        setOffBack = false
        snapped = jumped
        jumped = false
    }
}

/** The yaw and pitch something moving at [velocity] points along, in degrees. */
private fun yawOf(velocity: Vec3) = Math.toDegrees(atan2(velocity.x.toDouble(), velocity.z.toDouble())).toFloat()
private fun pitchOf(velocity: Vec3) = Math.toDegrees(atan2(velocity.y.toDouble(), hypot(velocity.x.toDouble(), velocity.z.toDouble()))).toFloat()

/** What a projectile hit, where it stopped: [at], its bottom there. */
sealed interface ProjectileHit {
    val projectile: Projectile
    val at: Vec3

    /** It hit the block at [pos]. */
    data class Block(override val projectile: Projectile, override val at: Vec3, val pos: BlockPos) : ProjectileHit

    /** It hit the entity [entityId]. */
    data class Entity(override val projectile: Projectile, override val at: Vec3, val entityId: Long) : ProjectileHit

    /** It burst in the open air, as a wind charge flown too high does, or a firework rocket that's flown its fuse. */
    data class Air(override val projectile: Projectile, override val at: Vec3) : ProjectileHit
}

/**
 * The way something leaves the hand of someone looking as [yaw] and
 * [pitch] say, tipped [tilt] degrees up and down, a block long, as the game
 * aims a throw: the tilt only lifts it, rather than turning the whole way.
 */
fun throwVector(yaw: Float, pitch: Float, tilt: Float): Vec3 {
    if (tilt == 0f) return lookVector(yaw, pitch)
    val turn = Math.toRadians(yaw.toDouble())
    val tip = Math.toRadians(pitch.toDouble())
    val x = -sin(turn) * cos(tip)
    val y = -sin(Math.toRadians((pitch + tilt).toDouble()))
    val z = cos(turn) * cos(tip)
    val length = sqrt(x * x + y * y + z * z)
    return Vec3((x / length).toFloat(), (y / length).toFloat(), (z / length).toFloat())
}

/** The way someone looking as [yaw] and [pitch] say looks, a block long. */
fun lookVector(yaw: Float, pitch: Float): Vec3 {
    val turn = Math.toRadians(yaw.toDouble())
    val tilt = Math.toRadians(pitch.toDouble())
    return Vec3((-sin(turn) * cos(tilt)).toFloat(), (-sin(tilt)).toFloat(), (cos(turn) * cos(tilt)).toFloat())
}

/**
 * Flies every projectile a tick: the air slows it, it falls a little
 * faster, and it goes as far as it's going, unless it hits a block, or one
 * of [targets], boxes by their entity's ID, on the way there, but for
 * whoever threw it while it leaves their hand. One that hits stops where it
 * hit and goes, as one that falls out of the world does, but for an arrow
 * or a trident: one that hits a block sticks in it, until the block goes,
 * an arrow for a minute, and one that hits someone stays, to go once it's
 * hurt them, or bounce off. A trident with Loyalty heads back to whoever
 * threw it, by their [eyes], once it's landed, or fallen out of the world,
 * flying through whatever's in the way. A wind charge bursts in the air
 * high enough above the world, and goes after a minute, and a firework
 * rocket flies as [flyRocket] has it. Returns what each that hit, hit.
 */
internal fun FlatWorld.tickProjectiles(
    targets: Map<Long, Box>,
    eyes: Map<Long, Vec3> = emptyMap(),
    arrowTargets: Map<Long, Box> = emptyMap(),
    carriers: Map<Long, Long> = emptyMap(),
    random: kotlin.random.Random = kotlin.random.Random,
): List<ProjectileHit> {
    val hits = mutableListOf<ProjectileHit>()
    for (projectile in projectiles.toList()) {
        projectile.startTick()
        val home = eyes[projectile.thrower]
        if (projectile.returning) {
            if (home != null) {
                flyBack(projectile, home)
                continue
            }
            projectile.stopReturning()
        }
        val stuck = projectile.stuckIn
        if (stuck != null) {
            if (collisionAt(stuck).isNotEmpty()) {
                douseOrLight(projectile)
                val stuckFor = projectile.stayStuck()
                if (projectile.loyalty > 0 && home != null && stuckFor > LOYALTY_WAIT) projectile.setOffBack()
                else if (projectile.kind == ProjectileKind.ARROW && stuckFor > ARROW_LIFETIME) removeProjectile(projectile.id)
                continue
            }
            projectile.unstick()
        }
        val v = projectile.velocity
        val kind = projectile.kind
        val followed = projectile.target?.takeIf { kind.homing }?.let(targets::get)
        val velocity = if (projectile.climbs) {
            Vec3(v.x * ROCKET_SPREAD, v.y + ROCKET_CLIMB, v.z * ROCKET_SPREAD)
        } else if (followed != null) {
            val aim = aimOf(projectile, followed, eyes)
            if (projectile.axis < 0) course(projectile, aim, -1, random)
            steerBullet(projectile)
        } else if (projectile.steady) {
            // Turned back, it keeps along at the speed it was hit to, as Bedrock's does.
            v
        } else if (kind.acceleration > 0f) {
            // A ghast's fireball gains speed along its way each tick and keeps 95% of it, from 0.1 up to near 1.9, as Java's does.
            val length = kotlin.math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
            val gain = if (length > 0f) kind.acceleration / length else 0f
            val keep = (1 - kind.drag).toFloat()
            Vec3((v.x + v.x * gain) * keep, (v.y + v.y * gain) * keep, (v.z + v.z * gain) * keep)
        } else {
            Vec3((v.x * (1 - kind.drag)).toFloat(), (v.y * (1 - kind.drag) - kind.gravity).toFloat(), (v.z * (1 - kind.drag)).toFloat())
        }
        val from = projectile.position
        // A ghast's fireball moves at the speed it had, then gains, as Java's does: its first move is its launch.
        val step = if (projectile.accelerates) v else velocity
        val to = Vec3(from.x + step.x, from.y + step.y, from.z + step.z)
        if (kind == ProjectileKind.FIREWORK) {
            flyRocket(projectile, velocity, hits)
            continue
        }
        if ((kind.floats || kind.homing) && projectile.age >= WIND_CHARGE_LIFETIME) {
            removeProjectile(projectile.id)
            continue
        }
        if (kind.floats && to.y > MAX_Y + WIND_CHARGE_CEILING) {
            projectile.flown(to, velocity)
            if (kind.windCharge) hits += ProjectileHit.Air(projectile, to)
            removeProjectile(projectile.id)
            continue
        }
        val blocked = firstBlockBetween(from, to)
        // It can hit its thrower once its path, grown by a block, is clear of them, so a ghast's slow fireball doesn't hit the ghast; with them gone, at once.
        if (!projectile.leftThrower) {
            val ends = listOf(floatArrayOf(from.x, from.y, from.z), floatArrayOf(to.x, to.y, to.z))
            val path = Box(DoubleArray(3) { minOf(ends[0][it], ends[1][it]) - LEFT_THROWER_BY }, DoubleArray(3) { maxOf(ends[0][it], ends[1][it]) + LEFT_THROWER_BY })
            projectile.leftThrower = targets[projectile.thrower]?.overlaps(path) != true
        }
        // Arrows hit lit TNT too, and bounce off it, as on BDS.
        val struck = (if (kind == ProjectileKind.ARROW) targets + arrowTargets else targets).asSequence()
            .filter { (id, _) -> (id != projectile.thrower || projectile.leftThrower) && id !in projectile.pierced && !projectile.spent }
            .filter { (id, box) -> id != projectile.bouncedOff || box.grown(HIT_REACH).enteredAlong(from, from) == null }
            // Nobody shoots the boat or cart they're riding.
            .filter { (id, _) -> id != carriers[projectile.thrower] }
            // One bigger than most, as a ghast's fireball, reaches the further for it.
            .mapNotNull { (id, box) -> box.grown(HIT_REACH + maxOf(0f, kind.width - PROJECTILE_SIZE) / 2).enteredAlong(from, to)?.let { id to it } }
            .minByOrNull { it.second }
        val hit = when {
            struck != null && (blocked == null || struck.second <= blocked.first) -> ProjectileHit.Entity(projectile, along(from, to, struck.second), struck.first)
            blocked != null -> ProjectileHit.Block(projectile, along(from, to, blocked.first), blocked.second)
            else -> null
        }
        if (hit is ProjectileHit.Entity && reflected(projectile, hit, velocity, random)) continue
        if (hit is ProjectileHit.Block && kind.sticks && !lightsTnt(projectile, hit.pos)) projectile.stick(hit.at, hit.pos) else projectile.flown(hit?.at ?: to, velocity)
        douseOrLight(projectile)
        if (followed != null && hit == null) bulletMoved(projectile, aimOf(projectile, followed, eyes), random)
        if (hit != null) hits += hit
        val fallenOut = to.y < MIN_Y - VOID_DEPTH
        if (fallenOut && projectile.loyalty > 0 && home != null) projectile.setOffBack()
        else if ((hit != null && !kind.sticks) || fallenOut) removeProjectile(projectile.id)
    }
    return hits
}

/**
 * `minecraft:reflect_projectiles`, as Basalt has a breeze's: a projectile
 * it lists isn't hit but turned by its azimuth from the yaw it points with,
 * and by its elevation, keeping the scale's share of its speed. It flies on
 * from where it struck and doesn't hit that mob again. Whether it was.
 */
private fun FlatWorld.reflected(projectile: Projectile, hit: ProjectileHit.Entity, velocity: Vec3, random: kotlin.random.Random): Boolean {
    val reflect = mobWith(hit.entityId)?.takeIf { !it.dead }?.traits?.reflect ?: return false
    if (projectile.kind.entity.removePrefix("minecraft:") !in reflect.projectiles) return false
    val context = object : org.koremc.entity.MolangContext {
        override val random = random
    }
    val speed = sqrt(velocity.x * velocity.x + velocity.y * velocity.y + velocity.z * velocity.z) * reflect.scale.number(context)
    val yaw = Math.toRadians((projectile.yaw - reflect.azimuth.number(context)).toDouble())
    val pitch = Math.toRadians((projectile.pitch + reflect.elevation.number(context)).toDouble())
    val turned = Vec3((sin(yaw) * cos(pitch) * speed).toFloat(), (sin(pitch) * speed).toFloat(), (cos(yaw) * cos(pitch) * speed).toFloat())
    projectile.pierced += hit.entityId
    projectile.flown(hit.at, turned)
    return true
}

/**
 * Flies a firework [rocket] a tick, moving at [velocity], as Bedrock's do:
 * through whoever's in its way, and against a block, stopping only as far
 * as the block holds it back, to slide on along it the other ways. Once
 * it's flown its fuse, it bursts where it is, added to [hits].
 */
private fun FlatWorld.flyRocket(rocket: Projectile, velocity: Vec3, hits: MutableList<ProjectileHit>) {
    if (rocket.age >= rocket.fuse) {
        hits += ProjectileHit.Air(rocket, rocket.position)
        removeProjectile(rocket.id)
        return
    }
    val moved = move(Box.around(rocket.position), velocity.x.toDouble(), velocity.y.toDouble(), velocity.z.toDouble())
    fun held(stopped: Boolean, wanted: Float) = if (stopped) 0f else wanted
    rocket.flown(moved.box.bottom(), Vec3(held(moved.stoppedX, velocity.x), held(moved.stoppedY, velocity.y), held(moved.stoppedZ, velocity.z)))
}

/** What a bullet aims at: its target's feet, a player's eyes as their place, and its box's width and height. */
private class Aim(val at: FloatArray, val width: Float, val height: Float)

private fun aimOf(bullet: Projectile, box: Box, eyes: Map<Long, Vec3>): Aim {
    val feet = box.bottom()
    val at = bullet.target?.let(eyes::get) ?: feet
    return Aim(floatArrayOf(at.x, at.y, at.z), (box.max[0] - box.min[0]).toFloat(), (box.max[1] - box.min[1]).toFloat())
}

/** The way to the block a face holds: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east. */
private val FACE_DIRS = arrayOf(intArrayOf(0, -1, 0), intArrayOf(0, 1, 0), intArrayOf(0, 0, -1), intArrayOf(0, 0, 1), intArrayOf(-1, 0, 0), intArrayOf(1, 0, 0))

private fun FlatWorld.airAt(x: Int, y: Int, z: Int) = mobTerrain.block(x, y, z)?.isAir == true

/** The bullet's turn before it moves: towards its course's speed, which grows. */
private fun steerBullet(bullet: Projectile): Vec3 {
    val steer = bullet.steer
    for (i in 0..2) steer[i] = (steer[i] * STEER_GROWTH).coerceIn(-1f, 1f)
    val v = bullet.velocity
    return Vec3(v.x + (steer[0] - v.x) * STEER_SHARE, v.y + (steer[1] - v.y) * STEER_SHARE, v.z + (steer[2] - v.z) * STEER_SHARE)
}

/**
 * After its move: a new course once this one's ticks run out, the next
 * block along its axis is solid, or it's level with its target along that
 * axis. BDS reads the axis as a face there, 0 down to 2 north.
 */
private fun FlatWorld.bulletMoved(bullet: Projectile, aim: Aim, random: kotlin.random.Random) {
    if (bullet.steps > 0 && --bullet.steps == 0) course(bullet, aim, bullet.axis, random)
    val axis = bullet.axis.takeIf { it >= 0 } ?: return
    val p = bullet.position
    val at = intArrayOf(floor(p.x).toInt(), floor(p.y).toInt(), floor(p.z).toInt())
    val d = FACE_DIRS[axis]
    if (mobTerrain.block(at[0] + d[0], at[1] + d[1], at[2] + d[2])?.solid != false) {
        course(bullet, aim, axis, random)
        return
    }
    if (at[axis] == floor(aim.at[axis]).toInt()) course(bullet, aim, axis, random)
}

/**
 * ProjectileComponent's choice of course: the middle of the target's block
 * at half its box's diagonal over it. Further than two blocks off, a step
 * along an axis other than the last, towards the target into air, one of
 * those at random, else a random face with air; nearer, straight at it.
 */
private fun FlatWorld.course(bullet: Projectile, aim: Aim, last: Int, random: kotlin.random.Random) {
    val p = floatArrayOf(bullet.position.x, bullet.position.y, bullet.position.z)
    val half = hypot(aim.width, aim.height) * 0.5f
    val goal = intArrayOf(floor(aim.at[0]).toInt(), floor(aim.at[1] + half).toInt(), floor(aim.at[2]).toInt())
    val point = floatArrayOf(goal[0] + 0.5f, goal[1] + half, goal[2] + 0.5f)
    var face = random.nextInt(6)
    val far = (0..2).sumOf { ((point[it] - p[it]) * (point[it] - p[it])).toDouble() } >= BULLET_NEAR
    val heading = if (far) {
        val at = IntArray(3) { floor(p[it]).toInt() }
        val picks = mutableListOf<Int>()
        // Each axis' faces, towards then away from the far end: east and west, up and down, south and north.
        for ((axis, ahead, back) in listOf(Triple(0, 5, 4), Triple(1, 1, 0), Triple(2, 3, 2))) {
            if (last == axis || at[axis] == goal[axis]) continue
            val toward = if (at[axis] < goal[axis]) ahead else back
            val d = FACE_DIRS[toward]
            if (airAt(at[0] + d[0], at[1] + d[1], at[2] + d[2])) picks += toward
        }
        if (picks.isEmpty()) {
            for (reroll in 5 downTo 0) {
                val d = FACE_DIRS[face]
                if (airAt(at[0] + d[0], at[1] + d[1], at[2] + d[2]) || reroll == 0) break
                face = random.nextInt(6)
            }
        } else {
            face = picks[random.nextInt(picks.size)]
        }
        val d = FACE_DIRS[face]
        FloatArray(3) { p[it] + d[it] }
    } else {
        point
    }
    bullet.axis = when (face) {
        4, 5 -> 0
        0, 1 -> 1
        else -> 2
    }
    val way = FloatArray(3) { heading[it] - p[it] }
    val length = sqrt(way.sumOf { (it * it).toDouble() }).toFloat()
    bullet.steer = if (length == 0f) FloatArray(3) else FloatArray(3) { way[it] / length * BULLET_STEP }
    bullet.steps = COURSE_TICKS * random.nextInt(COURSE_SPREAD) + COURSE_TICKS
}

/** Flies a returning [trident] a tick toward [eyes], whoever threw it: it rises toward them, and is drawn their way, the harder for each level of Loyalty. */
private fun flyBack(trident: Projectile, eyes: Vec3) {
    val dx = (eyes.x - trident.position.x).toDouble()
    val dy = (eyes.y - trident.position.y).toDouble()
    val dz = (eyes.z - trident.position.z).toDouble()
    val length = sqrt(dx * dx + dy * dy + dz * dz).takeIf { it > 0 } ?: 1.0
    val pull = LOYALTY_PULL * trident.loyalty
    val v = trident.velocity
    val velocity = Vec3((v.x * LOYALTY_KEPT + dx / length * pull).toFloat(), (v.y * LOYALTY_KEPT + dy / length * pull).toFloat(), (v.z * LOYALTY_KEPT + dz / length * pull).toFloat())
    trident.flyBack(velocity, (dy * LOYALTY_RISE * trident.loyalty).toFloat())
}

/** The point [share] of the way from [from] to [to]. */
private fun along(from: Vec3, to: Vec3, share: Double) =
    Vec3((from.x + (to.x - from.x) * share).toFloat(), (from.y + (to.y - from.y) * share).toFloat(), (from.z + (to.z - from.z) * share).toFloat())

/**
 * The first block whose solid part something a quarter of a block each
 * way meets going from [from] to [to], its bottom there, and how much of
 * the way it gets before it does, or null for a clear way.
 */
private fun FlatWorld.firstBlockBetween(from: Vec3, to: Vec3): Pair<Double, BlockPos>? {
    val length = sqrt(((to.x - from.x) * (to.x - from.x) + (to.y - from.y) * (to.y - from.y) + (to.z - from.z) * (to.z - from.z)).toDouble())
    val steps = maxOf(1, ceil(length / STEP).toInt())
    for (step in 1..steps) {
        val share = step.toDouble() / steps
        solidIn(Box.around(along(from, to, share)))?.let { return (step - 1).toDouble() / steps to it }
    }
    return null
}

/** The first block whose solid part [box] overlaps, or null if it's clear of every one. */
private fun FlatWorld.solidIn(box: Box): BlockPos? {
    for (x in blocksIn(box, 0)) for (y in blocksIn(box, 1)) for (z in blocksIn(box, 2)) {
        val pos = BlockPos(x, y, z)
        if (collisionAt(pos).any { it.overlaps(box) }) return pos
    }
    return null
}

/** The blocks [box] reaches into along [axis], but one it only touches the edge of. */
private fun blocksIn(box: Box, axis: Int) = floor(box.min[axis]).toInt()..floor(box.max[axis] - EDGE).toInt()

/** This box, [by] further each way. */
internal fun Box.grown(by: Double) = Box(DoubleArray(3) { min[it] - by }, DoubleArray(3) { max[it] + by })

/** This box, [across] further each way across and [up] further up and down. */
internal fun Box.grown(across: Double, up: Double) = Box(
    doubleArrayOf(min[0] - across, min[1] - up, min[2] - across),
    doubleArrayOf(max[0] + across, max[1] + up, max[2] + across),
)

/** How much of the way from [from] to [to] a line goes before it enters this box, or null if it misses it. */
internal fun Box.enteredAlong(from: Vec3, to: Vec3): Double? {
    val start = doubleArrayOf(from.x.toDouble(), from.y.toDouble(), from.z.toDouble())
    val delta = doubleArrayOf((to.x - from.x).toDouble(), (to.y - from.y).toDouble(), (to.z - from.z).toDouble())
    var enter = 0.0
    var exit = 1.0
    for (axis in 0..2) {
        if (abs(delta[axis]) < 1e-9) {
            if (start[axis] < min[axis] || start[axis] > max[axis]) return null
            continue
        }
        val near = (min[axis] - start[axis]) / delta[axis]
        val far = (max[axis] - start[axis]) / delta[axis]
        enter = maxOf(enter, minOf(near, far))
        exit = minOf(exit, maxOf(near, far))
        if (enter > exit) return null
    }
    return enter
}

/**
 * Whether [kind] hitting the block [state] breaks it, while the
 * `projectilesCanBreakBlocks` rule is on, as each block's projectile hit
 * has it on BDS: anything breaks a decorated pot or a chorus flower, and
 * a trident pointed dripstone.
 */
internal fun breaksOnHit(state: org.koremc.registry.BlockState, kind: ProjectileKind): Boolean = when (state.name) {
    "minecraft:decorated_pot", "minecraft:chorus_flower" -> true
    "minecraft:pointed_dripstone" -> kind == ProjectileKind.TRIDENT
    else -> false
}

/** The boxes of the boats and minecarts, which what's thrown or shot hits too, by their entity IDs. */
internal fun FlatWorld.vehicleBoxes(): Map<Long, Box> {
    fun box(low: FloatArray, high: FloatArray) = Box(DoubleArray(3) { low[it].toDouble() }, DoubleArray(3) { high[it].toDouble() })
    return boats.associate { it.id to box(it.low(), it.high()) } + carts.associate { it.id to box(it.low(), it.high()) } + stands.associate { it.id to it.box }
}

/** What each rider of a boat or minecart rides, by the rider's entity ID. */
internal fun FlatWorld.carriers(): Map<Long, Long> =
    boats.flatMap { boat -> boat.seats.riders.map { it.id to boat.id } }.toMap() +
        carts.flatMap { cart -> cart.seats?.riders.orEmpty().map { it.id to cart.id } }.toMap()

/** An arrow in water has its fire put out, and one in lava catches fire, as on BDS. */
private fun FlatWorld.douseOrLight(projectile: Projectile) {
    if (projectile.kind != ProjectileKind.ARROW) return
    val p = projectile.position
    when (liquidHere(Vec3(p.x, p.y + PROJECTILE_SIZE / 2, p.z).toBlockPos())?.liquid) {
        Liquid.WATER -> projectile.putOut()
        Liquid.LAVA -> projectile.catchFire(LAVA_FIRE_TICKS)
        else -> {}
    }
}
