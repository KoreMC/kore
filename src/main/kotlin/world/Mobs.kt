package org.koremc.world

import org.koremc.entity.Hands
import org.koremc.entity.recentlyHurt
import org.koremc.storage.BIOME_IDS
import org.koremc.entity.Dweller
import org.koremc.entity.ShareOffer
import org.koremc.entity.MILK_DRINK
import org.koremc.entity.openDoorsTick
import org.koremc.entity.BoostItem
import org.koremc.entity.Angry
import org.koremc.entity.Brain
import org.koremc.entity.Vehicle
import org.koremc.entity.RideInput
import org.koremc.entity.wrapDegrees
import org.koremc.entity.HORSE_CLASS
import org.koremc.entity.mountSlots
import org.koremc.entity.wornOnBody
import org.koremc.entity.Filter
import org.koremc.entity.PlayerView
import org.koremc.entity.Deals
import org.koremc.entity.Death
import org.koremc.entity.Other
import org.koremc.entity.DefinedEntity
import org.koremc.entity.EntityDefinition
import org.koremc.entity.EntityDefinitions
import org.koremc.entity.EntityView
import org.koremc.entity.GoalAct
import org.koremc.entity.GoalContext
import org.koremc.entity.dist2
import org.koremc.protocol.Difficulty
import org.koremc.entity.boxDistance
import org.koremc.entity.canSee
import org.koremc.entity.GoalMob
import org.koremc.entity.GoalWorld
import org.koremc.entity.Kin
import org.koremc.entity.Molang
import org.koremc.entity.Mover
import org.koremc.entity.PathFinder
import org.koremc.entity.Probe
import org.koremc.entity.GOAT_HORNS
import org.koremc.entity.PropValue
import org.koremc.entity.PropertyKind
import org.koremc.entity.ProbeWorld
import org.koremc.entity.Seen
import org.koremc.entity.Trigger
import org.koremc.entity.aiTick
import org.koremc.entity.stopNav
import org.koremc.entity.fishStep
import org.koremc.registry.ItemStack
import org.koremc.registry.damage
import org.koremc.registry.sameKindAs
import org.koremc.registry.ItemStacks
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import org.koremc.entity.Drop

/** How far below the world a mob falls before it's gone. */
private const val MOB_VOID_DEPTH = 64

/** How long after a hurt a mob takes no more of the same, in ticks, as Bedrock has it: half a second. */
private const val MOB_GRACE = 10

/** How long a mob lies dying before it's gone, in ticks: a second. */
private const val DYING_TICKS = 20

/** How hard a hit knocks a mob back, across and up, in blocks a tick. */
private const val MOB_KNOCKBACK = 0.4f

/** How long a player rides an untamed mount before each try, and how long a horse is mad and stands. */
private const val TAME_RIDE_TICKS = 60
private const val MAD_TICKS = 30
private const val STAND_TICKS = 20

/** A horse's mad bit, in its flags, and the marker flags of a tame and a saddled mob. */
private const val HORSE_MAD = 128
private const val TAMED_FLAG = 28
/** The trusting flag, `minecraft:trusting`'s. */
private const val TRUSTING_FLAG = 66
private const val SADDLED_FLAG = 8
private const val CHESTED_FLAG = 36
private const val GROUND_CONTROLLED_FLAG = 44
private const val SITTING_FLAG = 24
private const val DASH_COOLDOWN_FLAG = 108
private const val AIMING_FLAG = 88
private const val CHARGED_FLAG = 27

/** The hurts armour softens on a mob. */
/** The causes a fire immune mob takes no harm from. */
private val FIRE_CAUSES = setOf("fire", "fire_tick", "lava", "magma", "campfire", "soul_campfire")
private val ARMOURED_CAUSES = setOf("entity_attack", "projectile", "entity_explosion", "block_explosion", "lightning", "fire", "lava", "thorns")

/** How often a mob drops a piece of gear it came with. */
private const val GEAR_DROP_CHANCE = 0.085f
private const val IGNITED_FLAG = 10
private const val LEASHED_FLAG = 30
private const val USING_ITEM_FLAG = 4
/** The actor flags of a piglin admiring gold, and dancing after a hunt, the one in ten special. */
private const val ADMIRING_FLAG = 94
private const val CELEBRATING_FLAG = 93
private const val CELEBRATING_SPECIAL_FLAG = 95
/** A loaded crossbow's tag naming what it's loaded with. */
internal const val CHARGED_ITEM_TAG = "chargedItem"
private const val ANGRY_FLAG = 25
private const val TEMPTED_FLAG = 6
/** A polar bear reared up to stomp. */
private const val STANDING_FLAG = 39
private const val SWIMMING_FLAG = 57
/** The share of its rise or fall a bat keeps a tick. */
private const val BAT_LIFT_KEEP = 0.6f

/**
 * A blaze's step before it moves (Blaze's AI step, as Basalt ports it):
 * each 100 ticks it picks again how high over its target's head it keeps,
 * a gaussian times 3 plus 0.5; with a target it rises or sinks 0.1 a tick
 * to there, holding within 0.05 of it; without one, it keeps 0.6 of a fall.
 * One tick in 24 its fire crackles.
 */
/** How near a ghast's target must be for it to face them. */
private const val GHAST_LOOK = 64f
private const val BLAZE_OFFSET_TICKS = 100
private const val BLAZE_OFFSET_SPREAD = 3f
private const val BLAZE_OFFSET_BASE = 0.5f
private const val BLAZE_CLIMB = 0.1f
private const val BLAZE_LEVEL = 0.05f
private const val BLAZE_FALL = 0.6f
private const val BLAZE_CRACKLE = 24
/** Levitation's effect ID, which keeps a fish from swimming. */
private const val LEVITATION_ID = 24
private const val WALL_CLIMBING_FLAG = 18
private const val CAN_CLIMB_FLAG = 19
private const val CAN_SWIM_FLAG = 20
private const val CAN_FLY_FLAG = 21
private const val CAN_WALK_FLAG = 22
private const val MOVING_FLAG = 34
private const val BREATHING_FLAG = 35
private const val HAS_COLLISION_FLAG = 48
private const val HAS_GRAVITY_FLAG = 49
private const val TRANSFORMING_FLAG = 55

/** A potion, as an item, and how much an instant one heals or hurts a mob at its first level. */
private const val POTION_ITEM = "minecraft:potion"
private const val MOB_INSTANT = 4

/** How fast a witch walks while it drinks: its drink_potion's speed_modifier, -0.25. */
private const val DRINKING_SPEED = 0.75f

/** A creeper's hiss as its fuse is lit. */
private const val FUSE = "fuse"

/** Nothing, as a hand or an armour slot holds it. */
private const val AIR_ITEM = "minecraft:air"

/** The armour slot, head to feet, that an item's worn in, or null if it's not armour. */
private fun armourSlotOf(item: String): Int? = when {
    item.endsWith("_helmet") || item == "minecraft:carved_pumpkin" || item.endsWith("_skull") || item.endsWith("_head") -> 0
    item.endsWith("_chestplate") || item == "minecraft:elytra" -> 1
    item.endsWith("_leggings") -> 2
    item.endsWith("_boots") -> 3
    else -> null
}

/** A camel's sound once it can dash again. */
private const val DASH_READY = "dash_ready"

/** The attributes a baby blends from its parents, in the order [Mob.inherit] takes them. */
private val BLENDED = listOf("minecraft:health", "minecraft:movement", "minecraft:horse.jump_strength")

/** How much of an attribute's range a parent-centric blend may stray, and the chance a llama's strength goes up a point. */
private const val BLEND_SPREAD = 0.15f
private const val STRENGTH_UP = 0.03f

/** Whether a baby follows a parent's look past `mutation_factor`, the chance it mutates instead. */
private fun inherits(random: Random, factor: Float) = factor < 1f && (factor <= -1e-6f || random.nextFloat() > factor)

/** A draw in `[low, high)`, as `random_variant_mutation_interval` gives one. */
private fun drawBetween(random: Random, range: Pair<Int, Int>) = if (range.first < range.second - 1) range.first + random.nextInt(range.second - range.first) else range.first

/**
 * A baby's [name]d attribute from its parents' [a] and [b]: a plain blend
 * averages them with its own [baby]'s draw; a parent-centric one lands
 * about their middle, straying by a share of the file's [range] and their
 * difference, reflected back into the range.
 */
internal fun blendAttribute(name: String, baby: Float, a: Float?, b: Float?, range: Pair<Float, Float>, parentCentric: List<String>, random: Random): Float {
    if (name !in parentCentric) return when {
        a != null && b != null -> (a + b + baby) / 3f
        a != null || b != null -> ((a ?: b)!! + baby) * 0.5f
        else -> baby
    }
    val first = a ?: b ?: return baby
    val second = b ?: a ?: return baby
    val (low, high) = if (range.first > range.second) range.second to range.first else range
    if (high - low <= 1e-6f) return baby
    val (x, y) = first.coerceIn(low, high) to second.coerceIn(low, high)
    val spread = (high - low) * BLEND_SPREAD
    val draws = (0 until 3).sumOf { random.nextFloat().toDouble() }
    val value = ((draws / 3.0).toFloat() - 0.5f) * (spread + spread + abs(x - y)) + (x + y) * 0.5f
    return when {
        value > high -> high - (value - high)
        value < low -> low + (low - value)
        else -> value
    }
}

/** How long the sun sets an undead mob burning, and the brightest light. */
private const val DAYLIGHT_BURN_TICKS = 160
private const val FULL_SKY_LIGHT = 15

/** A mob's sound as it hits. */
private const val ATTACK = "attack"

/** A day's ticks, and the part of it that's night, as the `is_daytime` filter has it. */
private const val DAY_TICKS = 24000L

/** A guardian's flop off the ground out of water: half its 0.42 jump up, and up to 0.4 either way. */
private const val GUARDIAN_JUMP = 0.42f
private const val FLOP_UP = 0.5f
private const val FLOP_SIDE = 0.4f

/** How often an elder guardian curses the players near, in ticks. */
private const val CURSE_EVERY = 100
private val NIGHT = 13000L until 23000L

/** Gives [mob] what its file's equipment table rolls, as it first appears. */
private fun FlatWorld.gear(mob: Mob, items: ItemStacks, random: Random) {
    val table = mob.traits.equipmentTable?.takeIf { loot[it] != null }
    if (table == null) {
        mob.geared = true
        return
    }
    mob.equip(loot.roll(table, mob.death(), random).mapNotNull { items.stackOf(it, enchantments, random) })
}

/** How fast a mob's arrow leaves its bow, how far off its aim goes at each difficulty, and how hard it hits. */
private const val MOB_ARROW_SPEED = 1.6f
private const val MOB_ARROW_GRAVITY = 0.05
private const val AIM_UNCERTAINTY = 16f
private const val AIM_PER_DIFFICULTY = 4f
private const val MOB_ARROW_DAMAGE = 2f
private const val MOB_ARROW_PER_DIFFICULTY = 0.11f

/**
 * A mob's shot at [at], after Basalt's and the game's: an arrow from its
 * eyes, pitched to land there, less true the easier the world, tipped as
 * its `minecraft:shooter` says, as a stray's with slowness, or what else
 * it shoots, [def], if its goal names it, as a breeze's wind charge: what
 * nothing pulls down flies straight at them, from in front of the mob, as
 * a ghast's fireball does, and a shulker's bullet follows them.
 */
private fun FlatWorld.mobShoot(mob: Mob, at: FloatArray, target: Long, items: ItemStacks, random: Random, players: List<Seen>, news: MutableList<MobNews>, named: String? = null) {
    val shooter = mob.traits.shooter
    // The first of its projectiles whose chance comes up and whose filters pass with its target, else its own, as a witch picks its potion.
    val seen = players.firstOrNull { it.id == target }
    val choice = shooter?.projectiles?.takeIf { named == null }?.firstOrNull { random.nextFloat() < it.chance && (it.filters == null || seen != null && mob.passesWith(it.filters, seen)) }
    val def = named ?: choice?.def ?: shooter?.def
    val aux = choice?.aux ?: shooter?.aux ?: -1
    if (choice?.loseTarget == true) mob.brain.target = null
    val thrown = def == "minecraft:splash_potion" || def == "minecraft:lingering_potion"
    val trident = def == "minecraft:thrown_trident"
    // A snow golem's snowball, power 1.5 and no uncertainty, as Basalt's shot.
    val snowball = def == "minecraft:snowball"
    // Anything else mobs shoot flies as its entity file has it.
    val other = ProjectileKind.entries.firstOrNull { it.mobShot && it.entity == def }
    if (def != null && def != "minecraft:arrow" && !trident && !thrown && !snowball && other == null) return
    val speed = shooter?.power?.takeIf { it > 0f } ?: other?.speed ?: if (snowball) MOB_SNOWBALL_SPEED else if (thrown) MOB_POTION_SPEED else MOB_ARROW_SPEED
    val eye = mob.mover.eye().let { Vec3(it[0], it[1], it[2]) }
    val dx = at[0] - eye.x
    val dz = at[2] - eye.z
    val flat = kotlin.math.hypot(dx, dz)
    if (flat < 1e-6f) return
    if (other != null) return shootStraight(mob, other, eye, at, target, speed, random, news)
    val dy = (at[1] - eye.y).toDouble()
    val v2 = (speed * speed).toDouble()
    val gravity = if (snowball) ProjectileKind.SNOWBALL.gravity else MOB_ARROW_GRAVITY
    val gh = gravity * flat
    val disc = v2 * v2 - gravity * (2 * dy * v2 + gh * flat)
    val pitch = if (disc >= 0) {
        val root = kotlin.math.sqrt(disc)
        -Math.toDegrees(minOf(kotlin.math.atan2(v2 - root, gh), kotlin.math.atan2(v2 + root, gh))).toFloat()
    } else {
        -45f
    }
    val yaw = Math.toDegrees(kotlin.math.atan2(-dx, dz).toDouble()).toFloat()
    val aim = lookVector(yaw, pitch)
    val spread = if (thrown || snowball) 0f else maxOf(0f, AIM_UNCERTAINTY - AIM_PER_DIFFICULTY * difficulty.ordinal) * 0.0075f
    fun off() = (java.util.Random(random.nextLong()).nextGaussian() * spread).toFloat()
    val velocity = Vec3((aim.x + off()) * speed, (aim.y + off()) * speed, (aim.z + off()) * speed)
    val start = Vec3(eye.x + dx / flat, eye.y, eye.z + dz / flat)
    val damage = MOB_ARROW_DAMAGE + MOB_ARROW_PER_DIFFICULTY * difficulty.ordinal
    if (thrown) {
        // A potion's thrown as it is, its number the aux value.
        val kind = if (def == "minecraft:lingering_potion") ProjectileKind.LINGERING_POTION else ProjectileKind.SPLASH_POTION
        val bottle = items.of(def, 1, maxOf(0, aux)) ?: return
        spawnProjectile(kind, mob.id, start, velocity, item = bottle, fromCreative = true)
        news += MobNews(mob, sound = THROW)
        return
    }
    if (snowball) {
        spawnProjectile(ProjectileKind.SNOWBALL, mob.id, start, velocity, fromCreative = true)
        news += MobNews(mob, sound = THROW)
        return
    }
    val potion = aux.takeIf { it > 0 }?.let { it - 1 }
    if (trident) {
        // A drowned's trident flies, but gives nobody anything back; it swings as it throws.
        spawnProjectile(ProjectileKind.TRIDENT, mob.id, start, velocity, item = mob.mainhand ?: return, fromCreative = true)
        news += MobNews(mob, sound = TRIDENT_THROW, doing = MobDoing.SWING)
        return
    }
    spawnProjectile(ProjectileKind.ARROW, mob.id, start, velocity, ArrowShot(damage, returned = false, potion = potion))
    news += MobNews(mob, sound = BOW)
}

/**
 * A mob's shot of [kind] from its eyes, [eye], at [at], [speed] fast: what
 * falls, as llama spit, pitched up to land there, and what doesn't
 * straight at it, each off true by its uncertainty, the less the harder
 * the world. It leaves from just outside the mob, however big, as a
 * ghast's fireball does, and a shulker's bullet follows [target].
 */
private fun FlatWorld.shootStraight(mob: Mob, kind: ProjectileKind, eye: Vec3, at: FloatArray, target: Long, speed: Float, random: Random, news: MutableList<MobNews>) {
    val dx = at[0] - eye.x
    val dy = at[1] - eye.y
    val dz = at[2] - eye.z
    val flat = kotlin.math.hypot(dx, dz)
    val length = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
    // A falling one is aimed above them by as much as it falls on the way, as the game's shooters aim.
    val lift = if (kind.gravity > 0.0) (flat * AIM_LIFT).toFloat() else 0f
    val aim = Vec3(dx, dy + lift, dz).let { v -> val l = kotlin.math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z); Vec3(v.x / l, v.y / l, v.z / l) }
    val spread = maxOf(0f, kind.uncertainty - kind.uncertaintyPerDifficulty * difficulty.ordinal) * 0.0075f
    fun off() = (java.util.Random(random.nextLong()).nextGaussian() * spread).toFloat()
    // A homing one, a shulker's bullet, sets off still and keeps to its course, as the game's homing makes its launch power 0.
    val velocity = if (kind.homing) Vec3(0f, 0f, 0f) else Vec3((aim.x + off()) * speed, (aim.y + off()) * speed, (aim.z + off()) * speed)
    val out = maxOf(1f, mob.mover.width / 2f + kind.width / 2f + OUT_PAST)
    val start = Vec3(eye.x + dx / length * out, eye.y + dy / length * out - kind.height / 2, eye.z + dz / length * out)
    spawnProjectile(kind, mob.id, start, velocity, fromCreative = true, target = target.takeIf { kind.homing })
    news += MobNews(mob, sound = SHOOT)
}

/** How far above a target a falling shot from a mob aims, for each block it's off across, and how far past the edge of the mob a shot leaves it. */
private const val AIM_LIFT = 0.2
private const val OUT_PAST = 0.1f

/** The events that make a llama angry, at whoever hurt it and at a wolf, as the game's llama runs them. */
private const val LLAMA_ANGRY = "minecraft:become_angry"
private const val LLAMA_ANGRY_AT_WOLF = "minecraft:mad_at_wolf"

/** A mob's sound as it shoots what isn't an arrow, as a ghast its fireball. */
private const val SHOOT = "shoot"

/** A mob's sound as it shoots its bow, and throws its trident. */
private const val BOW = "bow"
private const val THROW = "throw"

/** How fast a mob's snowball leaves it. */
private const val MOB_SNOWBALL_SPEED = 1.5f

/** How fast a mob's thrown potion leaves its hand. */
private const val MOB_POTION_SPEED = 0.5f
private const val TRIDENT_THROW = "item.trident.throw"

/** What a chested mount drops of its chest. */
private const val CHEST = "minecraft:chest"

/** A horse's sound when it rears up. */
private const val MAD = "mad"

/** How much faster a sprint makes a boosted mob. */
private const val SPRINT_BOOST = 1.3f

/** The family lightning is to the damage sensors it reaches, how much it hurts, and how long it sets what it hurts burning, in ticks. */
private const val LIGHTNING_FAMILY = "lightning"
private const val LIGHTNING_HURT = 5f
private const val LIGHTNING_BURNS = 8 * 20

/** How far lightning reaches mobs from where it struck, across, as it does players, and up. */
private const val LIGHTNING_REACH = 3f

/**
 * Lightning that struck at [at] reaching the mobs near it, as it does
 * players: within three blocks across, and six up. What it did to them, for
 * those around to see.
 */
internal fun FlatWorld.strikeMobs(at: Vec3): List<MobNews> {
    val news = mutableListOf<MobNews>()
    for (mob in mobs.toList()) {
        val p = mob.position
        if (abs(p.x - at.x) > LIGHTNING_REACH || abs(p.z - at.z) > LIGHTNING_REACH || p.y + mob.height < at.y || p.y > at.y + LIGHTNING_REACH * 2) continue
        mob.struckByLightning(news)
    }
    return news
}

/** How far a mob falls before landing hurts it, and the damage a tick lava does, as the game's mobs have it. */
private const val SAFE_FALL = 3f
private const val LAVA_DAMAGE = 4f

/** How long lava and fire set a mob burning, in ticks, and how often burning hurts it. */
private const val LAVA_BURN_TICKS = 300
private const val FIRE_BURN_TICKS = 160
private const val BURN_EVERY = 20

/** How long a baby takes to grow up, in ticks: twenty minutes. Feeding it takes a tenth of that off. */
const val GROW_UP_TICKS = 24000
private const val FED_GROWTH = GROW_UP_TICKS / 10

/** How long a fed mob stays in love, and how long after breeding before it can again. */
const val LOVE_TICKS = 600
const val BREED_COOLDOWN = 6000

/** How long a chicken waits between eggs, in ticks: five to ten minutes. */
private const val EGG_WAIT = 6000
private const val EGG_WAIT_MORE = 6000

/** How long a mob waits before it makes its sound again, as the game's ambient sound interval has it: eight seconds, and up to sixteen more. */
private const val AMBIENT_WAIT = 160
private const val AMBIENT_WAIT_MORE = 320

/** How long after a player's hit a mob that dies counts as killed by them, for its experience. */
private const val PLAYER_KILL_TICKS = 100

/** The chance an egg hatches a chick, and that it hatches four. */
private const val HATCH_CHANCE = 0.125
private const val FOUR_CHICKS_CHANCE = 0.03125

/** The game's mob properties, as the entities' own files name them: the climate they're from, and their voice. */
const val SOUND_VARIANT = "minecraft:sound_variant"

/** The dye colours by number, as wool and sheep are coloured. */
val COLOURS = listOf(
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
    "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
)

private const val WHITE = 0
private const val PINK = 6
private const val GRAY = 7
private const val LIGHT_GRAY = 8
private const val BROWN = 12
private const val BLACK = 15

/**
 * The colours a sheep that appears in each climate comes in, as the
 * game's sheep file weighs them: mostly white where it's temperate, black
 * where it's cold and brown where it's warm, and a few pink.
 */
private val SHEEP_COLOURS = listOf(
    listOf(WHITE to 81836, BLACK to 5000, LIGHT_GRAY to 5000, GRAY to 5000, BROWN to 3000, PINK to 164),
    listOf(BROWN to 81836, GRAY to 5000, LIGHT_GRAY to 5000, WHITE to 5000, BLACK to 3000, PINK to 164),
    listOf(BLACK to 81836, LIGHT_GRAY to 5000, GRAY to 5000, WHITE to 5000, BROWN to 3000, PINK to 164),
)

/** What a mob drops: an item, between [min] and [max] of it, and the item it cooks into if the mob was burning. */
class Loot(val item: String, val min: Int, val max: Int, val cooked: String? = null)

/**
 * The mobs Kore runs: the entity, its name, and, for a world made without
 * the game's files, what they'd say: its health, how wide and tall a grown
 * one is, what it eats, to breed or grow, and what it drops when it dies.
 * Whether it comes in its climate's variant and the voices it may have are
 * its properties. With the files, a mob's own file says the rest.
 */
enum class MobKind(
    val entity: String,
    val title: String,
    val maxHealth: Float,
    val width: Float,
    val height: Float,
    val climate: Boolean,
    val voices: List<String>,
    val food: Set<String>,
    val loot: List<Loot>,
    /** Whether a fall does it no harm, as a chicken flaps down. */
    val fallsSafely: Boolean = false,
    /** Its spawn egg, when the egg isn't named for its entity, as a zombie villager's isn't. */
    egg: String? = null,
    /** The name commands know it by, when that isn't its entity's, as a zombie villager's isn't. */
    command: String? = null,
) {
    COW(
        "minecraft:cow", "Cow", 10f, 0.9f, 1.3f, climate = true, voices = listOf("default", "moody"), food = setOf("minecraft:wheat"),
        loot = listOf(Loot("minecraft:leather", 0, 2), Loot("minecraft:beef", 1, 3, "minecraft:cooked_beef")),
    ),
    PIG(
        "minecraft:pig", "Pig", 10f, 0.9f, 0.9f, climate = true, voices = listOf("default", "big", "mini"),
        food = setOf("minecraft:carrot", "minecraft:beetroot", "minecraft:potato"),
        loot = listOf(Loot("minecraft:porkchop", 1, 3, "minecraft:cooked_porkchop")),
    ),
    SHEEP(
        "minecraft:sheep", "Sheep", 8f, 0.9f, 1.3f, climate = false, voices = emptyList(), food = setOf("minecraft:wheat"),
        loot = listOf(Loot("minecraft:mutton", 1, 2, "minecraft:cooked_mutton")),
    ),
    CHICKEN(
        "minecraft:chicken", "Chicken", 4f, 0.6f, 0.8f, climate = true, voices = listOf("default", "picky"),
        food = setOf(
            "minecraft:wheat_seeds", "minecraft:beetroot_seeds", "minecraft:melon_seeds", "minecraft:pumpkin_seeds", "minecraft:pitcher_pod",
            "minecraft:torchflower_seeds",
        ),
        loot = listOf(Loot("minecraft:feather", 0, 2), Loot("minecraft:chicken", 1, 1, "minecraft:cooked_chicken")),
        fallsSafely = true,
    ),
    MOOSHROOM(
        "minecraft:mooshroom", "Mooshroom", 10f, 0.9f, 1.3f, climate = false, voices = emptyList(), food = setOf("minecraft:wheat"),
        loot = listOf(Loot("minecraft:leather", 0, 2), Loot("minecraft:beef", 1, 3, "minecraft:cooked_beef")),
    ),
    RABBIT(
        "minecraft:rabbit", "Rabbit", 3f, 0.49f, 0.6f, climate = false, voices = emptyList(),
        food = setOf("minecraft:golden_carrot", "minecraft:carrot", "minecraft:dandelion"),
        loot = listOf(Loot("minecraft:rabbit_hide", 0, 1), Loot("minecraft:rabbit", 0, 1, "minecraft:cooked_rabbit")),
    ),
    HORSE("minecraft:horse", "Horse", 30f, 1.4f, 1.6f, climate = false, voices = emptyList(), food = emptySet(), loot = listOf(Loot("minecraft:leather", 0, 2))),
    DONKEY("minecraft:donkey", "Donkey", 30f, 1.4f, 1.6f, climate = false, voices = emptyList(), food = emptySet(), loot = listOf(Loot("minecraft:leather", 0, 2))),
    MULE("minecraft:mule", "Mule", 30f, 1.4f, 1.6f, climate = false, voices = emptyList(), food = emptySet(), loot = listOf(Loot("minecraft:leather", 0, 2))),
    LLAMA("minecraft:llama", "Llama", 30f, 0.9f, 1.87f, climate = false, voices = emptyList(), food = emptySet(), loot = listOf(Loot("minecraft:leather", 0, 2))),
    CAMEL("minecraft:camel", "Camel", 32f, 1.7f, 2.375f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    DROWNED("minecraft:drowned", "Drowned", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SPIDER("minecraft:spider", "Spider", 16f, 1.4f, 0.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    CAVE_SPIDER("minecraft:cave_spider", "Cave Spider", 12f, 0.7f, 0.5f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    CREEPER("minecraft:creeper", "Creeper", 20f, 0.6f, 1.7f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SKELETON("minecraft:skeleton", "Skeleton", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    STRAY("minecraft:stray", "Stray", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ZOMBIE("minecraft:zombie", "Zombie", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    HUSK("minecraft:husk", "Husk", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    BOGGED("minecraft:bogged", "Bogged", 16f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PARCHED("minecraft:parched", "Parched", 16f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ZOMBIE_VILLAGER(
        "minecraft:zombie_villager_v2", "Zombie Villager", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList(),
        egg = "minecraft:zombie_villager_spawn_egg", command = "minecraft:zombie_villager",
    ),
    VILLAGER(
        "minecraft:villager_v2", "Villager", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList(),
        egg = "minecraft:villager_spawn_egg", command = "minecraft:villager",
    ),
    WANDERING_TRADER("minecraft:wandering_trader", "Wandering Trader", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    WITCH("minecraft:witch", "Witch", 26f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SILVERFISH("minecraft:silverfish", "Silverfish", 8f, 0.4f, 0.3f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ENDERMITE("minecraft:endermite", "Endermite", 8f, 0.4f, 0.3f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SLIME("minecraft:slime", "Slime", 16f, 2.08f, 2.08f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ENDERMAN("minecraft:enderman", "Enderman", 40f, 0.6f, 2.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SNOW_GOLEM("minecraft:snow_golem", "Snow Golem", 4f, 0.7f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    IRON_GOLEM("minecraft:iron_golem", "Iron Golem", 100f, 1.4f, 2.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    POLAR_BEAR("minecraft:polar_bear", "Polar Bear", 30f, 1.4f, 1.4f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ARMADILLO("minecraft:armadillo", "Armadillo", 12f, 0.7f, 0.65f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    CAMEL_HUSK("minecraft:camel_husk", "Camel Husk", 32f, 1.7f, 2.375f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ZOMBIE_HORSE("minecraft:zombie_horse", "Zombie Horse", 25f, 1.4f, 1.6f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SKELETON_HORSE("minecraft:skeleton_horse", "Skeleton Horse", 15f, 1.4f, 1.6f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    TRADER_LLAMA("minecraft:trader_llama", "Trader Llama", 30f, 0.9f, 1.87f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    COD("minecraft:cod", "Cod", 3f, 0.6f, 0.3f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    SALMON("minecraft:salmon", "Salmon", 3f, 0.5f, 0.5f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PUFFERFISH("minecraft:pufferfish", "Pufferfish", 3f, 0.8f, 0.8f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    TROPICAL_FISH("minecraft:tropicalfish", "Tropical Fish", 3f, 0.4f, 0.4f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList(), egg = "minecraft:tropical_fish_spawn_egg"),
    SQUID("minecraft:squid", "Squid", 10f, 0.8f, 0.8f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    GLOW_SQUID("minecraft:glow_squid", "Glow Squid", 10f, 0.8f, 0.8f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    TADPOLE("minecraft:tadpole", "Tadpole", 6f, 0.8f, 0.6f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    BAT("minecraft:bat", "Bat", 6f, 0.5f, 0.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    FROG("minecraft:frog", "Frog", 10f, 0.5f, 0.55f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    TURTLE("minecraft:turtle", "Turtle", 30f, 1.2f, 0.4f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    AXOLOTL("minecraft:axolotl", "Axolotl", 14f, 0.75f, 0.42f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    DOLPHIN("minecraft:dolphin", "Dolphin", 10f, 0.9f, 0.6f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    GUARDIAN("minecraft:guardian", "Guardian", 30f, 0.85f, 0.85f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ELDER_GUARDIAN("minecraft:elder_guardian", "Elder Guardian", 80f, 1.99f, 1.99f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    WOLF("minecraft:wolf", "Wolf", 8f, 0.6f, 0.8f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    CAT("minecraft:cat", "Cat", 10f, 0.6f, 0.7f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    OCELOT("minecraft:ocelot", "Ocelot", 10f, 0.6f, 0.7f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    GOAT("minecraft:goat", "Goat", 10f, 0.9f, 1.3f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    FOX("minecraft:fox", "Fox", 10f, 0.6f, 0.7f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PANDA("minecraft:panda", "Panda", 20f, 1.3f, 1.25f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PARROT("minecraft:parrot", "Parrot", 6f, 0.5f, 1f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    BEE("minecraft:bee", "Bee", 10f, 0.55f, 0.5f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PHANTOM("minecraft:phantom", "Phantom", 20f, 0.9f, 0.5f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ALLAY("minecraft:allay", "Allay", 20f, 0.35f, 0.6f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    GHAST("minecraft:ghast", "Ghast", 10f, 4.02f, 4f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList(), fallsSafely = true),
    BLAZE("minecraft:blaze", "Blaze", 20f, 0.5f, 1.8f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList(), fallsSafely = true),
    SHULKER("minecraft:shulker", "Shulker", 30f, 1f, 1f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    BREEZE("minecraft:breeze", "Breeze", 30f, 0.6f, 1.77f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList(), fallsSafely = true),
    HOGLIN("minecraft:hoglin", "Hoglin", 40f, 1.4f, 1.4f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ZOGLIN("minecraft:zoglin", "Zoglin", 40f, 1.4f, 1.4f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    STRIDER("minecraft:strider", "Strider", 20f, 0.9f, 1.7f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    MAGMA_CUBE("minecraft:magma_cube", "Magma Cube", 16f, 2.08f, 2.08f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PIGLIN("minecraft:piglin", "Piglin", 16f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    PIGLIN_BRUTE("minecraft:piglin_brute", "Piglin Brute", 50f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ZOMBIE_PIGMAN("minecraft:zombie_pigman", "Zombified Piglin", 20f, 0.6f, 1.9f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    WITHER_SKELETON("minecraft:wither_skeleton", "Wither Skeleton", 20f, 0.72f, 2.01f, climate = false, voices = emptyList(), food = emptySet(), loot = emptyList()),
    ;

    /** Whether Kore had it before mobs ran their files, so it starts as Kore's always did, grown or a baby, never by chance. */
    internal val original get() = ordinal <= CHICKEN.ordinal

    /** The spawn egg that makes one. */
    val spawnEgg = egg ?: "${entity}_spawn_egg"

    /**
     * The name `/summon` and `type=` know it by. BDS's `/summon zombie_villager` makes a zombie_villager_v2, the
     * zombie villager of today, whose own file isn't summonable, and a search for zombie_villager finds the v2s.
     */
    val commandName = command ?: entity

    /** A fish, which flops about out of the water. */
    val fish get() = this == COD || this == SALMON || this == PUFFERFISH || this == TROPICAL_FISH

    companion object {
        /** The kind the game's [entity] is, or null for one Kore doesn't have. */
        fun of(entity: String): MobKind? = entries.find { it.entity == entity }

        /** The kind a command names, as `/summon` and `type=` give it. */
        fun named(name: String): MobKind? = entries.find { it.commandName == name }

        /** The kind [spawnEgg] makes, or null if it's no spawn egg of Kore's. */
        fun hatchedFrom(spawnEgg: String): MobKind? = entries.find { it.spawnEgg == spawnEgg }
    }
}

/** What happened to a mob that those around it see: hurt, dying, hearts, as one in love or born has, or a sheep bowing its head to eat grass. */
enum class MobDoing { HURT, DIED, HEARTS, EAT_GRASS, TAME_FAILED, TAMED, SWING, DRINK, DRINK_MILK, MERGE, SQUID_INK, SHAKE, SHAKE_STOP }

/** The bucket a mob drinking milk holds up. */
private const val MILK_BUCKET_ITEM = "minecraft:milk_bucket"

/**
 * Something a mob did this tick, for those around: a [sound], by the name
 * the game gives it for the mob's kind, something to see, a block it
 * [changed], as a sheep eats grass.
 */
class MobNews(
    val mob: Mob, val sound: String? = null, val doing: MobDoing? = null, val changed: BlockPos? = null, val hit: Long? = null, val blast: Blast? = null,
    val took: Long? = null,
    /** Where it was before it teleported, as an enderman does. */
    val teleportedFrom: Vec3? = null,
    /** Where it called lightning down, as a skeleton trap springs. */
    val bolt: Vec3? = null,
    /** A block it broke, and what was there, for the dust of its breaking. */
    val broke: Pair<BlockPos, org.koremc.registry.BlockState>? = null,
    /** A particle effect at it, by name, as a fleeing squid's. */
    val particle: String? = null,
    /** A ram's hit on [hit]: the push it gives, along the ram and up. */
    val ram: FloatArray? = null,
    /** The eating effect of what it holds, as the item's runtime ID and aux the client shows. */
    val chew: Int? = null,
    /** A level event at a point, as a panda's sneeze: the event, where, and its data. */
    val event: Triple<Int, Vec3, Int>? = null,
    /** An actor event it plays, by number, as a guardian's beam sound. */
    val actorEvent: Int? = null,
    /** Magic damage on top of its hit on [hit], which no grace after a hurt holds off, as a guardian's beam. */
    val magic: Float? = null,
    /** Who its spikes hurt as they hit it, as a still guardian's. */
    val spiked: Long? = null,
    /** An elder guardian's curse on the players about it. */
    val curse: Boolean = false,
    /** The player its `mob_effect` reaches, by entity ID, and the effect, as a puffed-up pufferfish poisons. */
    val aura: Pair<Long, org.koremc.entity.MobEffectAura>? = null,
    /** The player, by entity ID, who killed what it fought, and the ticks of Regeneration they get for it, as an axolotl's `combat_regeneration` gives. */
    val regenerates: Pair<Long, Int>? = null,
    /** A spear charge's hit on [hit]: the damage the closing speed adds, if any, and whether it pushes or dismounts. */
    val speared: org.koremc.entity.KineticOutcome? = null,
    /** A sound a block it used made, as a door it opened: where, the sound, and the block's network ID. */
    val blockSound: Triple<BlockPos, String, Int>? = null,
)

/**
 * An explosion a mob set off, as a creeper's: where, how strong, whether
 * it sets fires, and whether it breaks blocks. TNT's, and a block's, like
 * a respawn anchor's, [byBlock], break blocks whatever mobGriefing says.
 */
class Blast(val at: Vec3, val power: Float, val fire: Boolean, val breaks: Boolean, val tnt: Boolean = false, val owner: Long? = null, val byBlock: Boolean = false)

/**
 * What a mob's mind needs of the world this tick, shared by every mob:
 * the blocks as its body and pathfinder read them, the players and mobs
 * about it, and the world's tick, which its goals time things by.
 */
class Minds(val terrain: MobTerrain, val finder: PathFinder, val world: GoalWorld, val random: Random) {
    /** [mob]'s goals' context, with its own list of what they did. */
    internal fun context() = GoalContext(terrain, world, random, finder, ArrayList())
}

/** The world a mob's definition runs its events and tests in. */
private class MobProbeWorld(override val random: Random, private val tags: Map<String, Set<String>>) : ProbeWorld {
    override fun itemTagged(item: String, tag: String) = item in tags[tag].orEmpty()
    /** The world's difficulty, by its number, and whether it's day, as the world last told it. */
    override var difficulty = 2
    override var daytime = true
    /** Which dimension it's in, which `in_nether` and `in_overworld` test. */
    var dimension = Dimension.OVERWORLD
    override val nether get() = dimension == Dimension.NETHER
    override val overworld get() = dimension == Dimension.OVERWORLD
    /** The world's one climate's temperature. */
    var heat: Float? = null
    /** The time of day, 0 to 23999, which the scheduler's `hourly_clock_time` reads. */
    override var timeOfDay = 0
    override fun temperature(entity: EntityView) = heat
    /** How far the nearest player who isn't a spectator was, as the world last told it. */
    var nearest: Float? = null
    override fun nearestPlayer(entity: EntityView) = nearest
}

/**
 * A mob, one of the game's farm animals: of [kind], from its [climate], by
 * its place in [CLIMATE_VARIANTS], speaking in its [voice], by its place
 * among its kind's, a [baby] or grown, and a sheep [colour]ed, by its place
 * in [COLOURS]. It runs its entity file's [definition], as the game does:
 * its components give it its body, which falls, walks, swims and steps up
 * as the game's do, and its goals, which the game's goal selector runs, so
 * it strolls about, panics when hurt, follows a player holding its food,
 * looks about and comes together with a mate in love. [position] is the
 * middle of its feet, and [velocity] is in blocks a tick. It's hurt and
 * dies, burns, grows up, falls in love and breeds, and a chicken lays eggs.
 */
class Mob(
    override val id: Long,
    val kind: MobKind,
    position: Vec3,
    yaw: Float,
    val climate: Int = 0,
    val voice: Int = 0,
    baby: Boolean = false,
    colour: Int = WHITE,
    override val definition: EntityDefinition = plainDefinition(kind),
    /** The chance its file's events roll by. */
    random: Random = Random.Default,
    /** The items in each item tag, which its filters ask of, as horse armour. */
    itemTags: Map<String, Set<String>> = emptyMap(),
    /** The event it comes into the world by, when not its file's own spawn event: a rider's `minecraft:addrider` names one. */
    spawnEvent: String? = null,
    /** The player a tame parent's baby is born tame to, before its born event, which reads `is_tamed`. */
    tamedBy: Long? = null,
    /** The world's temperature, which its spawn event's filters read, as a fox's `is_snow_covered`. */
    heat: Float? = null,
    /** Who its spawn event's filters ask after as `other`: the mob it was, for `minecraft:entity_transformed`. */
    spawnOther: Other? = null,
) : GoalMob, EntityView, Tagged {
    private val probeWorld = MobProbeWorld(random, itemTags).also { it.heat = heat }
    private val run = DefinedEntity(definition)
    override val brain = Brain()

    var baby = baby
        private set

    override val mover = Mover(run.traits, position.x, position.y, position.z, kind.entity).also {
        it.yaw = yaw
        it.headYaw = yaw
        it.bodyYaw = yaw
    }

    /** The tamed flag set on its own, as a tame parent's baby is born with it. */
    private var petTamed = tamedBy != null

    /** Who tamed it, by entity ID, while they're here, and by UUID, which it's saved by. */
    override var owner: Long? = tamedBy
        internal set
    internal var ownerUuid: String? = null

    init {
        // Kore's first four start by the groups for a grown one or a baby, as the game's spawn and birth events add them;
        // the others by their file's own spawn event, which may make one a baby.
        val grown = if (!kind.original) EntityDefinition.SPAWNED else if (kind == MobKind.SHEEP) "spawn_adult" else "minecraft:spawn_adult"
        run.init(spawnEvent ?: if (baby) EntityDefinition.BORN else grown, if (spawnOther != null) Probe(this, probeWorld, spawnOther) else probe())
        mover.traits = run.traits
        if (!kind.original) this.baby = run.traits.baby
    }

    /** Its own most health, speed and jump strength, as a new mob draws them from its file's ranges, or null for its file's own. */
    internal var ownMaxHealth: Float? = null
    internal var ownJump: Float? = null

    /** A new mob's draw of what its file gives as ranges, a horse's health, speed and jump, as the game's spawn does. */
    private fun drawAttributes(random: Random) {
        val (low, high) = traits.health
        if (low < high) ownMaxHealth = low + random.nextInt((high - low).toInt() + 1)
        val (slow, fast) = traits.speed
        if (slow < fast) mover.ownSpeed = slow + random.nextFloat() * (fast - slow)
        traits.jumpStrength?.let { (weak, strong) -> if (weak < strong) ownJump = weak + random.nextFloat() * (strong - weak) }
        health = maxHealth
    }

    /** Its movement, as those who see it are told it: its own, or its file's. */
    val movement get() = mover.ownSpeed ?: traits.body.movement

    /** Its jump strength and the most its file gives, if it's a horse that jumps. */
    val jumpStrength get() = traits.jumpStrength?.let { (weak, strong) -> (ownJump ?: weak).let { it to maxOf(strong, it) } }

    /** What it carries, `minecraft:equippable`'s slots first, as a saddle and horse armour. */
    var inventory: Array<ItemStack?> = emptyArray()
        private set

    private fun inventorySize() = maxOf(traits.equippable.size, traits.inventory?.size ?: 0)

    /** What it carries, by name, as filters ask, with nothing in empty slots. */
    override val inventoryItems get() = inventory.mapNotNull { it?.item?.name }

    /** The equip slot of [slot] of its inventory, if it's one. */
    internal fun equipSlot(slot: Int) = traits.equippable.getOrNull(slot)

    /**
     * Puts [stack] in [slot] of what it carries, or takes it out with null,
     * running the slot's equip or unequip event as the game does when what's
     * there changes. Returns what was there.
     */
    internal fun putInSlot(slot: Int, stack: ItemStack?): ItemStack? {
        if (slot !in inventory.indices) return stack
        val was = inventory[slot]
        inventory[slot] = stack
        if (was?.item?.name != stack?.item?.name) {
            val equip = equipSlot(slot)
            val trigger = if (stack != null && equip?.takes(stack.item.name) == true) equip.onEquip else equip?.onUnequip
            trigger?.let { runTrigger(it, Other.Nobody) }
            reshaped = true
            // Only body armour shows on it: a saddle shows by its flag.
            if (listOfNotNull(was, stack).any { wornOnBody(it.item.name) }) armourChanged = true
        }
        return was
    }

    /** Whether what it wears on its body changed, for those who see it. */
    internal var armourChanged = false

    /** What it wears on its body: horse armour, or a llama's carpet, from its equip slots. */
    val bodyArmour get() = inventory.take(traits.equippable.size).firstOrNull { it != null && wornOnBody(it.item.name) }

    /** Whether it carries a chest, by its file's `minecraft:is_chested`. */
    val chested get() = traits.flag(CHESTED_FLAG)

    /** How many of its slots its window shows: its equip slots, and a chest's while it has one. */
    val windowSlots get() = traits.inventory?.let { mountSlots(traits.equippable.size, it.size, it.perStrength, strength?.first ?: 0, chested) }?.coerceAtMost(inventory.size) ?: 0

    /** A horse's temper, drawn once taming asks, and how long a player has sat on it untamed. */
    internal var temper: Int? = null
        private set
    private var riddenFor = 0

    private fun temper(random: Random): Int {
        val tame = traits.tamemount ?: return 0
        return temper ?: (if (tame.minTemper >= tame.maxTemper) tame.minTemper else tame.minTemper + random.nextInt(tame.maxTemper - tame.minTemper)).also { temper = it }
    }

    /** Puts back what a saved mount drew and carried: its own most health, speed and jump, what's in each slot, and its temper. */
    internal fun restoreMount(maxHealth: Float?, speed: Float?, jump: Float?, carried: List<Pair<Int, ItemStack>>, temper: Int?) {
        maxHealth?.let { ownMaxHealth = it }
        speed?.let { mover.ownSpeed = it }
        jump?.let { if (traits.jumpStrength != null) ownJump = it }
        // Straight in, with no equip events: the groups they ran are saved already.
        for ((slot, stack) in carried) if (slot in inventory.indices) inventory[slot] = stack
        this.temper = temper
    }

    /** Whether it's tame, by its file's `minecraft:is_tamed`, or born tame. */
    override val tamed get() = petTamed || traits.flag(TAMED_FLAG)

    /**
     * `minecraft:tamemount`'s feeding, as the game's MountTamingComponent: a
     * mount no one rides takes [held]'s temper, if it's a feed item, or
     * refuses it, rearing up, if it's one it rejects. True if fed, false if
     * refused, null if it's neither.
     */
    internal fun feedMount(held: String, news: MutableList<MobNews>): Boolean? {
        val tame = traits.tamemount ?: return null
        if (ridden || dead) return null
        tame.feed[held]?.let { add ->
            temper = temper(rideRandom) + add
            return true
        }
        if (held !in tame.reject) return null
        makeMad(news)
        return false
    }

    /**
     * The game's tickMountTamingComponent: a player who has ridden it untamed
     * for three seconds is thrown off by a draw at or above its temper, which
     * goes up, and it rears up; a lower draw tames it to them.
     */
    private fun tameTick(news: MutableList<MobNews>) {
        val tame = traits.tamemount ?: return
        val rider = seats?.riders?.firstOrNull()
        if (rider == null) {
            riddenFor = 0
            return
        }
        if (tamed || !rider.player || ++riddenFor < TAME_RIDE_TICKS) return
        riddenFor = 0
        val temper = temper(rideRandom)
        val draw = if (tame.minTemper >= tame.maxTemper) tame.minTemper else tame.minTemper + rideRandom.nextInt(tame.maxTemper - tame.minTemper)
        if (draw >= temper) {
            this.temper = temper + tame.attemptTemperMod
            seats?.remove(rider.id)
            makeMad(news)
            news += MobNews(this, doing = MobDoing.TAME_FAILED)
            return
        }
        owner = rider.id
        news += MobNews(this, doing = MobDoing.TAMED)
        tame.tameEvent?.let { runTrigger(it, Other.Nobody) }
    }

    /** Tamed to [player], as a sprung trap's horses are. */
    internal fun tameTo(player: Long, uuid: String? = null) {
        owner = player
        ownerUuid = uuid ?: ownerUuid
    }

    /** Where its owner stands this tick, when they're here, which `owner_distance` reads. */
    internal var ownerAt: Vec3? = null

    override val ownerDistance2: Float? get() = ownerAt?.let { o -> (o.x - position.x).let { it * it } + (o.y - position.y).let { it * it } + (o.z - position.z).let { it * it } }

    /** A goat's horns, which show, and which a ram breaks off. */
    override var horns = 0
        internal set

    /** Its alleles, main and hidden, by `minecraft:genetics`'s genes. */
    internal var genes: List<IntArray> = emptyList()

    /**
     * Its genes, as GeneticsComponent's start gives them: drawn new, or
     * crossed from a bred one's parents', then the birth events they fit
     * run, which make a goat a screamer or not.
     */
    internal fun startGenes(random: Random, parents: Pair<List<IntArray>, List<IntArray>>? = null) {
        val genetics = traits.genetics ?: return
        genes = parents?.let { (a, b) -> genetics.cross(a, b, random) } ?: genetics.draw(random)
        for (trigger in genetics.birthEvents(genes)) runTrigger(trigger)
    }

    /**
     * One of a wild mob's tame items from [player], as TameableComponent:
     * at its chance it's theirs, drops them, or one of theirs, as its target,
     * and runs its tame event; else smoke. Null if it isn't a tame item.
     */
    internal fun tameWith(held: String, player: Long, uuid: String?, theirs: (Long) -> Boolean, news: MutableList<MobNews>): Boolean? {
        val tameable = traits.tameable ?: return null
        if (tamed || dead || held !in tameable.items) return null
        if (rideRandom.nextFloat() >= tameable.probability) {
            news += MobNews(this, doing = MobDoing.TAME_FAILED)
            return false
        }
        tameTo(player, uuid)
        despawns = false
        brain.target?.let { if (it == player || theirs(it)) brain.target = null }
        news += MobNews(this, doing = MobDoing.TAMED)
        tameable.event?.let(::runTrigger)
        reshaped = true
        return true
    }

    /** One of its trust items while it doesn't trust yet, as `minecraft:trusting`: at its chance, hearts, the trusting flag and its trust event; else smoke. */
    internal fun trustWith(held: String, news: MutableList<MobNews>): Boolean? {
        val trusting = traits.trusting ?: return null
        if (brain.flag(TRUSTING_FLAG) || dead || held !in trusting.items) return null
        if (rideRandom.nextFloat() >= trusting.probability) {
            news += MobNews(this, doing = MobDoing.TAME_FAILED)
            return false
        }
        despawns = false
        news += MobNews(this, doing = MobDoing.TAMED)
        brain.setFlag(TRUSTING_FLAG, true)
        trusting.event?.let(::runTrigger)
        reshaped = true
        return true
    }

    /**
     * `minecraft:healable`'s item: one it's missing health for, or one it
     * takes anyway, heals it and gives its effects at their chances. The
     * effects it gives, or null if it took nothing.
     */
    internal fun healWith(held: String): List<org.koremc.entity.HealEffect>? {
        val healable = traits.healable ?: return null
        if (health >= maxHealth && !healable.forceUse) return null
        if (healable.filters?.let { !it.eval(probe()) } == true) return null
        val item = healable.items.firstOrNull { it.item == held } ?: return null
        health = minOf(maxHealth, health + item.heal)
        return item.effects.filter { it.chance == 1f || rideRandom.nextFloat() <= it.chance }
    }

    /** Its owner sits it down, or stands it up, as SittableComponent; whether it was theirs to. */
    internal fun sitFor(player: Long): Boolean {
        if (!traits.hasComponent("minecraft:sittable") || owner != player) return false
        sit(!sitting)
        mover.stopNav()
        brain.target = null
        return true
    }

    /** When it last hit something, by the mobs' tick, which `attack_cooldown` counts from, and the tick that's over. */
    internal var attackedAt: Long? = null
    private var attackCooldownOver: Long? = null

    /** AttackCooldownComponent: over the drawn time after its last attack, at once for one that never attacked. */
    private fun attackCooldownTick(cx: GoalContext) {
        val cooldown = traits.attackCooldown
        if (cooldown == null) {
            attackCooldownOver = null
            return
        }
        val over = attackCooldownOver ?: run {
            val (low, high) = cooldown.time
            val drawn = low + cx.random.nextInt(maxOf(high - low, 1))
            (attackedAt?.let { it + maxOf(drawn, 0) } ?: 0L).also { attackCooldownOver = it }
        }
        if (now >= over) {
            attackCooldownOver = null
            cooldown.complete?.let(::runTrigger)
            takeUpTraits()
        }
    }

    /** A wolf's wet coat, the shake it gives it, and the shake's progress. */
    private var coatWet = false
    private var shaking = false
    private var shake = 0f

    /**
     * A wolf's shake: wet from water or rain, it shakes once out of both,
     * on the ground at the end of its path, telling those who see it; a
     * soaking cuts the shake off.
     */
    private fun shakeTick(news: MutableList<MobNews>) {
        if (mover.inWater || rainedOn) {
            coatWet = true
            if (shaking) {
                shaking = false
                shake = 0f
                news += MobNews(this, doing = MobDoing.SHAKE_STOP)
            }
        } else if (coatWet && !shaking && shake == 0f && onGround && mover.nav.done) {
            shaking = true
            shake = 0f
            news += MobNews(this, doing = MobDoing.SHAKE)
        }
        if (shaking) {
            shake += 0.05f
            if (shake > 2f) {
                coatWet = false
                shaking = false
                shake = 0f
            }
        }
    }

    /** The chance taming draws by. */
    private val rideRandom = random

    /** A horse's flags, the game's actor data 16, and how long it's been mad and standing. */
    var horseFlags = 0
        private set
    private var mad = 0
    private var stand = 0

    /** Whether it stands on its back legs, rearing up. */
    val standing get() = stand > 0

    /**
     * The game's Horse::makeMad: a horse rears up, mad for a moment-and-a-half,
     * with its mad sound. Only the horse family rears.
     */
    internal fun makeMad(news: MutableList<MobNews>) {
        if (kind.entity !in HORSE_CLASS) return
        stand = 1
        mad = 1
        horseFlags = horseFlags or HORSE_MAD
        reshaped = true
        news += MobNews(this, sound = MAD)
    }

    /** A horse's mad flag and its rearing count down. */
    private fun horseTick() {
        if (mad > 0 && mad++ >= MAD_TICKS) {
            mad = 0
            horseFlags = horseFlags and HORSE_MAD.inv()
            reshaped = true
        }
        if (stand > 0 && stand++ >= STAND_TICKS) {
            stand = 0
            reshaped = true
        }
    }

    /** Whether [player]'s client drives it: a tame, saddled horse with them in its controlling seat, as the game lets a client predict one. */
    fun clientDriven(player: Long): Boolean {
        val seats = seats ?: return false
        if (kind.entity !in HORSE_CLASS || !tamed || !traits.flag(SADDLED_FLAG)) return false
        return seats.riders.getOrNull(seats.rules.controllingSeat)?.id == player
    }

    /** What the player riding it last pressed, which a camel steers by. */
    internal var rideInput: RideInput? = null

    /** The player in its controlling seat, by their entity ID. */
    fun controllingPlayer(): Long? = seats?.let { s -> s.riders.getOrNull(s.rules.controllingSeat)?.takeIf { it.player }?.id }

    /**
     * The game's DesiredMoveDirectionSystem for a mob steered with its
     * rider's keys, `minecraft:input_ground_controlled`, that their client
     * doesn't drive, as a camel: it turns most of the way to where they
     * look, the more the closer, and takes half their sideways keys, their
     * forward keys and a quarter of backing up, at its movement, a tenth more
     * while they sprint with its dash ready, and a tenth of it in the air.
     */
    override fun rideSteer() {
        val input = rideInput ?: return
        val player = controllingPlayer()
        if (player == null || player != input.rider || !traits.flag(GROUND_CONTROLLED_FLAG) || clientDriven(player)) return
        val diff = wrapDegrees(input.yaw - yaw)
        val share = maxOf((45f - minOf(abs(diff), 45f)) / 90f, 0.18f) * 0.7f
        yaw = wrapDegrees(yaw + diff * share)
        mover.pitch = wrapDegrees(input.pitch * 0.5f)
        val forward = if (input.forward > 0f) input.forward else input.forward * 0.25f
        mover.input[0] = input.strafe * 0.5f
        mover.input[1] = 0f
        mover.input[2] = forward
        var speed = mover.speed()
        if (input.sprint && traits.dash != null && dashCooldown <= 0) speed += 0.1f
        mover.controls.walkSpeed = speed
        mover.steerAir = speed * 0.1f
    }

    /** The ticks before it can dash again. */
    private var dashCooldown = 0

    /** Whether its dash is cooling down, which it shows. */
    val dashCooling get() = dashCooldown > 0

    /**
     * The game's DashActionSystem: a jump of [strength] let go on a mob with
     * `minecraft:dash_action`, on the ground or in water if it may, and its
     * dash ready, pushes it its way and up, then its cooldown starts.
     * Returns whether it dashed.
     */
    internal fun dash(strength: Float): Boolean {
        val dash = traits.dash ?: return false
        if (dashCooldown > 0 || strength <= 0f || dead) return false
        if (!(onGround || dash.underwater && mover.inWater)) return false
        val push = dash.horizontal * strength * mover.speed()
        val angle = yaw * 0.017_453_292f
        mover.velocity[0] -= kotlin.math.sin(angle) * push
        mover.velocity[1] += dash.vertical * strength
        mover.velocity[2] += kotlin.math.cos(angle) * push
        dashCooldown = dash.cooldown
        reshaped = true
        return true
    }

    /** Its dash cooldown counts down; once it's over its dash is ready, which it sounds. */
    private fun dashTick(news: MutableList<MobNews>) {
        if (dashCooldown <= 0 || --dashCooldown > 0) return
        reshaped = true
        news += MobNews(this, sound = DASH_READY)
    }

    /** Whether it sits, as a camel sits down to look about. */
    override var sitting = false
        private set

    /** Sitting down or getting up runs its file's `minecraft:start_sitting` or `minecraft:stop_sitting`. */
    override fun sit(on: Boolean) {
        if (sitting == on) return
        sitting = on
        reshaped = true
    }

    /** The marker flags it shows: its file's, and its sitting and its dash cooling down. */
    val shownMarkers get() = traits.flags + bodyFlags + listOfNotNull(USING_ITEM_FLAG.takeIf { drinking != null || handGiven || loadingCrossbow || spear != null }, ADMIRING_FLAG.takeIf { offhand != null && ownHands.admiring }, celebrating.takeIf { it > 0 }, ANGRY_FLAG.takeIf { angryShown }, SITTING_FLAG.takeIf { sitting }, DASH_COOLDOWN_FLAG.takeIf { dashCooling }, AIMING_FLAG.takeIf { aiming }, CHARGED_FLAG.takeIf { charged }, IGNITED_FLAG.takeIf { fuse > 0 }, LEASHED_FLAG.takeIf { shownHolder != null })

    /** How bright it is where it stands, 0 to 1, as its file's `is_brightness` tests. */
    private var light = 1f
    override val brightness get() = light

    /** Whether its eyes are under water, as its file's `is_underwater` tests. */
    private var eyesUnder = false
    override val underwater get() = eyesUnder

    /** How long its fuse has burned, 0 for not lit, and how long it burns to its blast. */
    private var fuse = 0
    private var fuseEnd = 0
    override val fuseLit get() = fuse > 0

    /**
     * Whether it may go by itself, as its file's `minecraft:despawn` says:
     * a monster that appeared in the dark, until it's tamed or ridden.
     * Everything else stays.
     */
    var despawns = false
        internal set

    /** The tags `/tag` gave it, which selectors pick it out by and its file's `has_tag` filters test, kept in the order they were given, as the game saves them. */
    override val tags = LinkedHashSet<String>()

    /** The name it was given, by a name tag or a renamed spawn egg, which shows over it and keeps it from despawning. */
    var nameTag: String? = null
        set(value) {
            field = value?.takeIf { it.isNotEmpty() }
            if (field != null) despawns = false
            reshaped = true
        }

    /** Ticks it's been with no player within its file's least despawn distance. */
    internal var lonely = 0

    /** Who holds its lead: a player, a knot or a mob, by entity ID. */
    override var leashHolder: Long? = null
        set(value) {
            if (field != value) reshaped = true
            // Let go of, it's nobody's to come back to.
            if (value == null) leashOwner = null
            field = value
        }

    /** The llama ahead of it in a caravan, which it follows on an unseen lead. */
    var caravanHead: Long? = null
        set(value) {
            if (field != value) reshaped = true
            field = value
        }

    /** The fence it's tied to, if it is, as it's saved. */
    internal var tiedAt: BlockPos? = null

    /** How fast it follows its caravan, and how long it may hurry to catch up. */
    internal var caravanSpeed = 0f
    internal var caravanCatchUp = 0

    /** The fence it was saved tied to, tied again as it's first ticked. */
    internal var pendingKnot: BlockPos? = null

    /** Who those who see it see holding its lead. */
    val shownHolder get() = leashHolder

    /** The UUID of the player holding its lead, which it's saved by, and goes back to as they return. */
    internal var leashOwner: String? = null

    /** Ticks its file's transformation has left, drawn as the component comes. */
    internal var transformLeft: Int? = null

    /** Each `spawn_entity` entry's ticks left, those that bring mobs, drawn as the component comes. */
    private var bringIn: IntArray? = null
    private var bringFrom: List<org.koremc.entity.SpawnEntity>? = null

    /** The spell effects it last took, which a group bringing others gives anew. */
    private var spellsFrom: org.koremc.entity.SpellEffects? = null

    /** What it trades, if its file makes it a trader, as a villager. */
    val trading = Trading()

    /** The doors it opened on its way, which it shuts behind it. */
    private val doorsOpened = org.koremc.entity.DoorsOpened()

    /** Its village state, kept whether or not its file makes it a dweller now. */
    internal val dwelling = Dweller()

    override val dweller get() = dwelling.takeIf { traits.dweller != null }

    override fun mob(id: Long): org.koremc.entity.GoalMob? = others(id)

    override val hasBreedFood get() = breedFoodSlot() != null

    /** The first slot with food enough to breed: three bread, or twelve carrots, potatoes or beetroots. */
    private fun breedFoodSlot() = inventory.indices.firstOrNull { slot -> inventory[slot]?.let { breedNeed(it.item.name)?.let { need -> it.count >= need } } == true }

    override fun eatBreedFood() {
        val slot = breedFoodSlot() ?: return
        val stack = inventory[slot] ?: return
        val need = breedNeed(stack.item.name) ?: return
        inventory[slot] = stack.copy(count = stack.count - need).takeIf { it.count > 0 }
    }

    override var chasing = false

    override val offerCount get() = trading.offers?.list?.size ?: 0

    override fun offerSelling(index: Int, held: String): String? {
        val offer = trading.offers?.list?.getOrNull(index) ?: return null
        val stocked = offer.maxUses < 0 || offer.uses < offer.maxUses
        if (!stocked || offer.tier > trading.tier || offer.buyA.item.name != held) return null
        return "${offer.sell.item.name}:${offer.sell.aux}:${offer.sell.count}"
    }

    override fun carryOffer(index: Int?) {
        val shown = index?.let { trading.offers?.list?.getOrNull(it)?.sell }
        if (shownHand == shown) return
        shownHand = shown
        gearChanged = true
    }

    /** How many of [name] it wants from its shareables, less what its inventory holds. */
    private fun wantAmount(name: String): Int {
        val shareables = traits.shareables ?: return 0
        var want = entryOf(shareables, name, 0)?.wantAmount ?: 0
        if (want == 0) {
            if (!shareables.allItems) return 0
            want = shareables.allItemsWantAmount
        }
        if (want <= 0) return 0
        return maxOf(0, want - inventory.sumOf { if (it?.item?.name == name) it.count else 0 })
    }

    /** How many of [stack] it shares, and what: some of its surplus, up to a third of what it keeps, a crafted share counted by its recipe. */
    private fun shareOf(stack: ItemStack, withCount: Boolean): ShareOffer? {
        val shareables = traits.shareables ?: return null
        val entry = entryOf(shareables, stack.item.name, stack.aux)
        if (entry?.pickupOnly == true) return null
        val want = entry?.wantAmount ?: if (shareables.allItems) shareables.allItemsWantAmount else 0
        val surplus = when {
            entry != null -> entry.surplusAmount
            shareables.allItems -> shareables.allItemsSurplusAmount
            withCount -> stack.count
            else -> 0
        }
        val keep = maxOf(surplus, 0) + want
        val have = inventory.sumOf { if (it != null && it.sameKindAs(stack)) it.count else 0 }
        if (have <= keep) return null
        val n = minOf(have - keep, (keep * SHARE_THIRD).toInt())
        entry?.craftInto?.let { into ->
            val per = CRAFTED_SHARES[into] ?: return null
            return ShareOffer(null, into, n / per).takeIf { it.count > 0 }
        }
        return ShareOffer(null, stack.item.name, minOf(n, stack.item.maxStackSize)).takeIf { it.count > 0 }
    }

    override fun shareOffers(): List<ShareOffer> {
        mainhand?.let { held -> return listOfNotNull(shareOf(held, true)?.let { ShareOffer(null, held.item.name, held.count) }) }
        val offers = mutableListOf<ShareOffer>()
        for ((slot, stack) in inventory.withIndex()) {
            if (stack == null || offers.any { it.item == stack.item.name }) continue
            shareOf(stack, false)?.let { offers += it.copy(slot = slot) }
        }
        return offers
    }

    /**
     * Takes [offer] out of its slot into its hand: the slot's own item by
     * count, a crafted one by its recipe's share of the slot's item. An offer
     * of what it held is kept in hand, or, if that went back to its
     * inventory as its goals were made anew, taken from there again.
     */
    internal fun holdShare(offer: ShareOffer, items: ItemStacks) {
        if (offer.slot == null && mainhand?.item?.name == offer.item) return
        val slot = (offer.slot ?: inventory.indexOfFirst { it?.item?.name == offer.item }).takeIf { it in inventory.indices } ?: return
        val stack = inventory[slot] ?: return
        val taken = if (offer.item == stack.item.name) offer.count else offer.count * (CRAFTED_SHARES[offer.item] ?: return)
        var left = taken
        for (i in inventory.indices) {
            val there = inventory[i]?.takeIf { it.sameKindAs(stack) } ?: continue
            val n = minOf(left, there.count)
            inventory[i] = there.copy(count = there.count - n).takeIf { it.count > 0 }
            left -= n
            if (left == 0) break
        }
        val held = if (offer.item == stack.item.name) stack.copy(count = offer.count) else items.of(offer.item, offer.count) ?: return
        hold(held)
    }

    /** Puts what it holds back in its inventory, dropping none of it: what doesn't fit stays held. */
    internal fun stowHeld() {
        val held = mainhand ?: return
        val stored = store(held, held.count)
        mainhand = held.copy(count = held.count - stored).takeIf { it.count > 0 }
        gearChanged = true
    }

    override fun slotOf(names: Set<String>) = inventory.indices.firstOrNull { inventory[it]?.item?.name in names }

    /** Takes one from [slot] of what it carries, as a farmer planting or using bone meal does. */
    internal fun useOne(slot: Int) {
        val stack = inventory.getOrNull(slot) ?: return
        inventory[slot] = stack.copy(count = stack.count - 1).takeIf { it.count > 0 }
    }

    override fun compostable(keep: Int): Pair<Int, Int>? {
        for (slot in inventory.indices.reversed()) {
            val stack = inventory[slot] ?: continue
            if (!composts(stack.item.name)) continue
            val total = inventory.sumOf { other -> other?.takeIf { it.item.name == stack.item.name }?.count ?: 0 }
            val spare = total - keep
            if (spare > 0) return slot to minOf(spare, stack.count)
        }
        return null
    }

    override fun healFully() {
        health = maxHealth
    }

    override val tradingWith get() = trading.player

    /** Its trading as those around were last shown it: who it trades with, its level, its last level and its experience. */
    private var tradeShown: List<Any?> = emptyList()

    /** Whether its trading changed since it was last shown, which shows it again. */
    internal fun tradeChanged(): Boolean {
        val now = listOf(trading.player, trading.tier, trading.maxTier, trading.experience)
        return (now != tradeShown).also { tradeShown = now }
    }

    /** Ticks left of `minecraft:angry`, null while it isn't. */
    private var angryLeft: Int? = null

    /** Its anger's time starts again, if it's angry. */
    internal fun restartAngry(random: Random) {
        val angry = traits.angry ?: return
        if (angryLeft == null) return
        angryLeft = angryTime(angry, random)
    }

    private fun angryTime(angry: Angry, random: Random) = (angry.duration + if (angry.delta > 0) random.nextInt(-angry.delta, angry.delta + 1) else 0) * 20

    /**
     * `minecraft:scheduler`, a villager's day: the event that fired last
     * stays while its filters pass; else the first whose filters pass
     * fires, which moves it on to working, wandering, gathering or bed.
     */
    private var scheduleFrom: List<org.koremc.entity.Trigger>? = null

    private fun scheduleTick() {
        val events = traits.scheduler
        if (events.isEmpty()) {
            dwelling.scheduled = null
            return
        }
        // A new schedule, as a new profession brings, starts afresh.
        if (scheduleFrom !== events) {
            scheduleFrom = events
            dwelling.scheduled = null
        }
        dwelling.scheduled?.let { current -> if (events.getOrNull(current)?.passes(probe()) == true) return }
        dwelling.scheduled = null
        for ((i, trigger) in events.withIndex()) {
            if (!trigger.passes(probe())) continue
            dwelling.scheduled = i
            runTrigger(trigger)
            return
        }
    }

    /** Who it was after last tick, and what its target sensor last found: seen, inside and outside. */
    private var hadTarget: Long? = null
    private var sensed = Triple(false, false, false)

    /** The blast it set off, which ends it. */
    internal var blast: Blast? = null
        private set

    /**
     * Its file's sensors, a tick: `environment_sensor`'s triggers, the
     * target it took or lost, `target_nearby_sensor`, `angry` running out,
     * and `explode`'s fuse, lit as it's added and burning to the blast.
     */
    private fun sense(world: FlatWorld, cx: GoalContext, news: MutableList<MobNews>) {
        // What its events set last tick lands now, as the game's set_property does.
        run.state.settle()
        val eye = mover.eye()
        eyesUnder = world.mobTerrain.fluid(kotlin.math.floor(eye[0]).toInt(), kotlin.math.floor(eye[1]).toInt(), kotlin.math.floor(eye[2]).toInt())?.fluid == org.koremc.entity.Fluid.WATER
        light = world.internalLightAt(BlockPos(kotlin.math.floor(position.x).toInt(), kotlin.math.floor(position.y + 0.5f).toInt(), kotlin.math.floor(position.z).toInt())) / FULL_SKY_LIGHT.toFloat()
        if (traits.environmentSensor.isNotEmpty()) {
            run.senseEnvironment(probe())
            takeUpTraits()
        }
        if (traits.timer != null) {
            run.tickTimer(now, probe())
            takeUpTraits()
        }
        scheduleTick()
        entitySensorTick(cx)
        auraTick(cx, news)
        rollCounter = if (brain.flag(org.koremc.entity.ROLLING_FLAG)) rollCounter + 1 else 0
        val ex = kotlin.math.floor(eye[0]).toInt()
        val ez = kotlin.math.floor(eye[2]).toInt()
        skyOverEyes = world.mobTerrain.seesSky(ex, kotlin.math.floor(eye[1]).toInt(), ez)
        val falling = world.weather.raining && world.mobTerrain.seesSky(ex, kotlin.math.floor(position.y).toInt(), ez)
        weather = when {
            !falling -> setOf("clear")
            (probeWorld.heat ?: 1f) < org.koremc.entity.SNOW_TEMPERATURE -> setOf("snow")
            world.weather.thundering -> setOf("rain", "thunderstorm")
            else -> setOf("rain")
        }
        // HomeComponent's home, first where it came into the world.
        if (home == null && traits.hasComponent("minecraft:home")) home = intArrayOf(kotlin.math.floor(position.x).toInt(), kotlin.math.floor(position.y).toInt(), kotlin.math.floor(position.z).toInt())
        rainedOn = world.weather.raining && world.mobTerrain.seesSky(kotlin.math.floor(eye[0]).toInt(), kotlin.math.floor(eye[1]).toInt(), kotlin.math.floor(eye[2]).toInt())
        dryingSense()
        attackCooldownTick(cx)
        if (kind == MobKind.WOLF) shakeTick(news)
        // DamageOverTimeComponent's tick: the timer starts full, and a dead mob's keeps where it was.
        val dot = traits.damageOverTime
        if (dot != decayFrom) {
            decayFrom = dot
            decay = dot?.second ?: 0
        }
        if (dot != null) {
            val left = decay - 1
            if (left > 0) {
                decay = left
            } else if (!dead) {
                decay = dot.second
                hurt(dot.first, news, cause = "magic")
            }
        }
        // SpellEffectsComponent gives its effects the first tick it's there, once.
        val spells = traits.spellEffects
        if (spells != spellsFrom) {
            spellsFrom = spells
            if (spells != null) takeSpells(spells, news)
        }
        transformationTick(world, cx.random, news)
        val target = brain.target
        if (target != hadTarget) {
            val trigger = if (target != null && hadTarget == null) traits.onTargetAcquired else if (target == null) traits.onTargetEscape else null
            hadTarget = target
            trigger?.let(::runTrigger)
        }
        val seen = target?.let { cx.world.find(it) }
        val sensor = traits.targetSensor
        if (sensor != null && seen != null) {
            val d = boxDistance(mover.position, width, height, seen)
            val sees = sensor.mustSee && canSee(cx, seen)
            val inside = d < sensor.inside
            val outside = d > sensor.outside
            val (wasSeen, wasInside, wasOutside) = sensed
            val fireInside = if (sensor.mustSee) inside && sees && (!wasInside || !wasSeen) else inside && !wasInside
            val fireLost = sensor.mustSee && !outside && !sees && wasSeen
            sensed = Triple(sees, inside, outside)
            if (fireInside) sensor.onInside?.let(::runTrigger)
            if (outside && !wasOutside) sensor.onOutside?.let(::runTrigger)
            if (fireLost) sensor.onVisionLost?.let(::runTrigger)
        } else if (seen == null) {
            sensed = Triple(false, false, false)
        }
        val angry = traits.angry
        when {
            angry == null -> angryLeft = null
            angryLeft == null -> {
                angryLeft = angryTime(angry, cx.random)
                if (angry.broadcast || angry.onAttacked && brain.hurtBy != null) alertFriends(world, angry)
            }
            angry.duration >= 0 -> {
                val left = angryLeft!! - 1
                angryLeft = left
                if (left <= 0) {
                    angryLeft = null
                    brain.target = null
                    angry.calm?.let(::runTrigger)
                }
            }
        }
        val explode = traits.explode
        when {
            explode != null && fuse > 0 -> if (++fuse >= fuseEnd) blast = Blast(Vec3(position.x, position.y + height / 2, position.z), explode.power, explode.causesFire, explode.breaksBlocks)
            explode != null && explode.lit -> {
                val (low, high) = explode.fuse
                fuseEnd = if (high > low) cx.random.nextInt(low, high + 1) else low
                fuse = 1
                reshaped = true
                news += MobNews(this, sound = FUSE)
            }
            explode == null && fuse > 0 -> {
                fuse = 0
                reshaped = true
            }
        }
    }

    /**
     * `minecraft:drying_out_timer`, as Basalt's: a timer that comes again
     * starts full; in water or rain it stops drying out for good, else it
     * counts down to its dried-out event.
     */
    private fun dryingSense() {
        val timer = traits.dryingOut
        if (timer != dryingFrom) {
            dryingFrom = timer
            drying = null
        }
        if (timer == null) return
        val state = drying ?: org.koremc.entity.Drying(timer.total, org.koremc.entity.Drying.State.DRYING_OUT).also { drying = it }
        val trigger = org.koremc.entity.dryingTick(timer, state, mover.inWater || rainedOn, !dead && health > 0f, splashed = false) ?: return
        runTrigger(trigger)
    }

    /**
     * `minecraft:breathable`, as Basalt's: out of the water, or breathing
     * what it's in, its air fills at once; else one goes a tick, and at its
     * suffocate time it's hurt by 2, drowning or suffocating, and its air
     * starts over.
     */
    private fun breathe(world: FlatWorld, news: MutableList<MobNews>) {
        val eye = mover.eye()
        val at = world.mobTerrain.block(kotlin.math.floor(eye[0]).toInt(), kotlin.math.floor(eye[1]).toInt(), kotlin.math.floor(eye[2]).toInt())
        inSolid = !mover.headInWater && at?.ground == true
        val b = traits.breathable
        val breathing = when {
            mover.headInWater -> b.breathesWater
            inSolid -> b.breathesSolids
            else -> b.breathesAir
        }
        if (breathing) {
            air = b.total
            return
        }
        air--
        if (air <= b.suffocate) {
            air = 0
            hurt(2f, news, cause = if (mover.headInWater) "drowning" else "suffocation")
        }
    }

    /** Whether it's aiming at its target to shoot, a skeleton's bow raised. */
    private var aiming = false

    override fun aim(on: Boolean) {
        if (aiming == on) return
        aiming = on
        reshaped = true
    }

    /** Whether it's charged to shoot, a ghast's mouth open, a blaze's flames up. */
    internal var charged = false
        private set

    override fun charge(on: Boolean) {
        if (charged == on) return
        charged = on
        reshaped = true
    }

    /** A shulker's hold on its block and its shell. */
    internal val shell = if (kind == MobKind.SHULKER) Shell() else null

    /** Whether it's a shulker with its shell shut, which shrugs off what's shot at it and is armoured. */
    val shellClosed get() = shell?.peek == 0

    /** A shulker sent away by a bad hurt, or by a shulker bullet's hit on its open shell, on its next tick. */
    internal var shellAway = false
    internal var bulletStruck = false

    /**
     * A ghast's look, as the game's: it faces its target within 64 blocks,
     * else the way it drifts, its whole body turning, as it has no head of
     * its own.
     */
    private fun ghastTurn(cx: org.koremc.entity.GoalContext) {
        val m = mover
        val target = brain.target?.let(cx.world::find)?.takeIf { dist2(it.feet, m.position) < GHAST_LOOK * GHAST_LOOK }
        val (dx, dz) = if (target != null) target.feet[0] - m.position[0] to target.feet[2] - m.position[2] else m.velocity[0] to m.velocity[2]
        if (dx * dx + dz * dz < 1e-6f) return
        val yaw = -Math.toDegrees(kotlin.math.atan2(dx, dz).toDouble()).toFloat()
        m.yaw = yaw
        m.headYaw = yaw
        m.bodyYaw = yaw
    }

    /** A blaze's height over its target's head, and the ticks until it's picked again. */
    private var blazeOffset = 0f
    private var blazeChange = 0

    override fun preTravel(cx: org.koremc.entity.GoalContext) {
        if (kind == MobKind.GHAST) ghastTurn(cx)
        if (kind != MobKind.BLAZE) return
        if (--blazeChange <= 0) {
            blazeChange = BLAZE_OFFSET_TICKS
            blazeOffset = (java.util.Random(cx.random.nextLong()).nextGaussian() * BLAZE_OFFSET_SPREAD).toFloat() + BLAZE_OFFSET_BASE
        }
        val eye = brain.target?.let(cx.world::find)?.eye?.get(1)
        val v = mover.velocity
        if (eye != null) {
            val own = mover.eye()[1] + blazeOffset
            v[1] = when {
                abs(eye - own) <= BLAZE_LEVEL -> 0f
                eye <= own -> -BLAZE_CLIMB
                else -> BLAZE_CLIMB
            }
        } else if (v[1] < 0f && !mover.onGround) {
            v[1] *= BLAZE_FALL
        }
    }

    override val burning get() = fireTicks > 0
    override val helmeted get() = worn[0] != null

    /** What it holds, as a skeleton its bow, and wears, head to feet, from its file's `minecraft:equipment` or as saved. */
    var mainhand: ItemStack? = null
        private set

    /** What it holds in its other hand: the gold a piglin admires. */
    var offhand: ItemStack? = null
        internal set

    /** A piglin's admiring and bartering, after Basalt's port of the game's, and what it was handed to admire. */
    private val ownHands = Hands()
    override val hands get() = ownHands.takeIf { traits.admire != null || traits.barter != null }
    private var admired: ItemStack? = null

    /**
     * [stack] given to it to admire, by a player's hand or picked up, as
     * the game's AdmireItemComponent: not while it's just been hurt. Returns
     * whether it took it.
     */
    internal fun startAdmiring(stack: ItemStack): Boolean {
        val admire = traits.admire ?: return false
        if (recentlyHurt(admire.cooldown, now)) return false
        ownHands.admiring = true
        ownHands.end = now + admire.duration
        admired = stack
        return true
    }

    /** What it was given handed over to barter for, unless it's just been hurt: at once, or once it's done admiring. Returns whether it took it. */
    internal fun handOver(): Boolean {
        val barter = traits.barter ?: return false
        if (recentlyHurt(barter.cooldown, now)) return false
        if (ownHands.admiring) ownHands.barterAfter = true else ownHands.barter = true
        return true
    }

    /** Its admiring starting, holding up what it was given, or stopping: put away, stored if it keeps it, and a barter that waited begins. */
    internal fun admire(on: Boolean) {
        if (on) {
            offhand = admired
        } else {
            val item = admired
            offhand = null
            admired = null
            ownHands.admiring = false
            if (ownHands.barterAfter) {
                ownHands.barterAfter = false
                if (traits.barter != null && !recentlyHurt(traits.barter!!.cooldown, now)) ownHands.barter = true
            }
            if (item != null && storesPickup(item, toHand = false)) store(item, item.count)
        }
        gearChanged = true
        reshaped = true
    }

    /** Its spear's charge, while it runs. */
    internal var spear: org.koremc.entity.KineticCharge? = null
        private set

    override val kineticWeapon get() = mainhand?.item?.components?.let(org.koremc.entity.KineticWeapon::of)
    override val charging get() = spear != null

    override fun spearCharge(speedScale: Float?) {
        val weapon = kineticWeapon
        spear = if (speedScale == null || weapon == null) null else spear ?: org.koremc.entity.KineticCharge(weapon, speedScale)
        reshaped = true
    }

    /** Drawing its crossbow to load it. */
    private var loadingCrossbow = false

    override fun loadingItem(on: Boolean) {
        if (loadingCrossbow == on) return
        loadingCrossbow = on
        reshaped = true
    }

    override val crossbowLoaded get() = mainhand?.takeIf { it.item.name == org.koremc.entity.CROSSBOW }?.nbt?.containsKey(CHARGED_ITEM_TAG) == true

    /** The crossbow in its hand loaded with [ammo], as the game marks a loaded one, or emptied, for null. */
    internal fun loadCrossbow(ammo: String?) {
        val bow = mainhand?.takeIf { it.item.name == org.koremc.entity.CROSSBOW } ?: return
        val tag = bow.nbt.toBuilder().apply {
            if (ammo == null) remove(CHARGED_ITEM_TAG)
            else putCompound(CHARGED_ITEM_TAG, org.cloudburstmc.nbt.NbtMap.builder().putString("Name", ammo).putByte("Count", 1).putShort("Damage", 0).putByte("WasPickedUp", 0).build())
        }.build()
        mainhand = bow.copy(nbt = tag)
        charge(ammo != null)
        gearChanged = true
    }

    /** How many of its kind its `minecraft:group_size` counted about it, itself too, and the tick it counts again. */
    internal var groupCount = 1
    internal var groupDue = 0L
    override val group get() = groupCount

    /** A piglin's dance after a hunt: the flag it shows, 0 for none, till when, and when its sound's next. */
    internal var celebrating = 0
    internal var celebrateEnd = 0L
    internal var celebrateSound = 0L

    val worn = arrayOfNulls<ItemStack>(4)

    /** Whether it's been given its gear yet: once, the first tick it's in the world, or as it was saved. */
    internal var geared = false

    /** Whether what it holds or wears changed, which those who see it are shown. */
    internal var gearChanged = false

    override val heldItem get() = shownHand?.item?.name ?: mainhand?.item?.name ?: AIR_ITEM

    /** What it holds up for a while over what's in its hand, as a witch its potion. */
    internal var shownHand: ItemStack? = null

    /** The players it trusts, by UUID, with `minecraft:trust`: a fox those who fed its parents. */
    override val trusted: MutableSet<String> = LinkedHashSet()
    override val heldCount get() = mainhand?.count ?: 0
    override val holdsFood get() = mainhand?.item?.food?.feeds == true
    override var eatCounter = 0
    /** How far a panda is into its roll, counted while it rolls. */
    override var rollCounter = 0
        private set

    /** Its roll to pick up loot, made the first tick it's in the world, which `pickup_based_on_chance` asks. */
    override var picksUpLoot = false
        internal set
    internal var picksUpRolled = false

    /** What `pickup_items` took for `equip_item` to put on. */
    internal var pendingEquip: ItemStack? = null
    override val equipPending get() = pendingEquip != null

    override val sleeping get() = brain.flag(org.koremc.entity.SLEEPING_FLAG)
    /** The open sky over its eyes, and the weather falling where it stands, as it last sensed them. */
    private var skyOverEyes = true
    private var weather: Set<String> = setOf("clear")
    override val underground get() = !skyOverEyes
    override val weatherHere get() = weather

    override fun itemMatches(descriptor: org.koremc.entity.ItemDescriptor, name: String, aux: Int) =
        descriptor.matches(name, aux) { item, tag -> probeWorld.itemTagged(item, tag) }

    override fun passesWithBlock(filter: org.koremc.entity.Filter, block: String, water: Boolean) = filter.eval(Probe(this, probeWorld, block = block, blockWater = water))

    override fun runTriggerAtBlock(trigger: Trigger, block: String, water: Boolean) {
        run.runTrigger(trigger, Probe(this, probeWorld, block = block, blockWater = water))
        takeUpTraits()
    }

    internal fun entryOf(shareables: org.koremc.entity.Shareables, name: String, aux: Int) = shareables.items.firstOrNull { itemMatches(it.item, name, aux) }
    private fun priorityOf(shareables: org.koremc.entity.Shareables, stack: ItemStack?) =
        stack?.let { entryOf(shareables, it.item.name, it.aux)?.priority } ?: Int.MAX_VALUE

    /** Whether the item [name] of [aux], worn [damage], beats [current]: a better priority, the same item less worn, or with [orEmpty] nothing at all. */
    private fun better(shareables: org.koremc.entity.Shareables, current: ItemStack?, name: String, aux: Int, damage: Int, orEmpty: Boolean): Boolean {
        val entry = entryOf(shareables, name, aux)
        if (entry != null && entry.priority < priorityOf(shareables, current)) return true
        if (current != null && current.item.name == name && damage < current.damage) return true
        return orEmpty && current == null
    }

    /**
     * `pickup_items`' test of an item on the ground, as Basalt ports BDS's:
     * the shareables' test when it has shareables, and with
     * `pickup_same_items_as_in_hand` the hand's rule: a stackable hand takes
     * what stacks with it, any other the same item and variant.
     */
    override fun pickupWanted(item: org.koremc.entity.GroundItem, anyItem: Boolean, toHand: Boolean, sameItems: Boolean): Boolean {
        if (traits.shareables != null && !shareablesWant(item, anyItem, toHand)) return false
        if (!sameItems) return traits.shareables != null
        val held = mainhand ?: return false
        return held.item.name == item.name && held.aux == item.aux
    }

    /** With `pickup_same_items_as_in_hand`: it holds something, and its inventory has room for more of it. */
    override val roomForHeld get() = traits.inventory != null && mainhand?.let { held -> inventory.any { it == null || it.sameKindAs(held) && it.count < it.item.maxStackSize } } == true

    override val carrying get() = traits.inventory != null && inventory.any { it != null }

    override var heardNote: Pair<IntArray, Long>? = null

    /** It was given what it holds, by `minecraft:interact`'s give_item, which shows as using it. */
    internal var handGiven = false

    /**
     * `give_item`: an empty hand takes one of [held], an allay taking the
     * giver, [by] of [uuid], as its owner. Whether it did.
     */
    internal fun takeGiven(held: ItemStack, by: Long, uuid: String?): Boolean {
        if (mainhand != null) return false
        mainhand = held.copy(count = 1)
        handGiven = true
        gearChanged = true
        reshaped = true
        if (kind == MobKind.ALLAY) {
            owner = by
            ownerUuid = uuid
        }
        return true
    }

    /** `take_item`: what it holds, handed over, an allay forgetting its owner. */
    internal fun giveUpHeld(): ItemStack? {
        val held = mainhand ?: return null
        mainhand = null
        handGiven = false
        gearChanged = true
        reshaped = true
        if (kind == MobKind.ALLAY) {
            owner = null
            ownerUuid = null
        }
        return held
    }

    /** Its `minecraft:vibration_listener`, which an allay hears note blocks by. */
    internal val hearing = Hearing()

    /** Stores up to [n] of [stack] in its inventory, stacking first. Returns how many went in. */
    internal fun store(stack: ItemStack, n: Int): Int {
        var left = n
        for (pass in 0..1) for (slot in inventory.indices) {
            if (left == 0) break
            val there = inventory[slot]
            val room = when {
                pass == 0 && there != null && there.sameKindAs(stack) -> there.item.maxStackSize - there.count
                pass == 1 && there == null -> stack.item.maxStackSize
                else -> 0
            }
            val put = minOf(room, left)
            if (put <= 0) continue
            inventory[slot] = (there ?: stack).copy(count = (there?.count ?: 0) + put)
            left -= put
        }
        return n - left
    }

    /**
     * Whether what it picks up goes into its inventory: always when it may
     * not take it to its hand, else for a `stored_in_inventory` entry that
     * doesn't beat what it wears or holds, as a villager keeps its crops.
     */
    internal fun storesPickup(stack: ItemStack, toHand: Boolean) = storesPickup(stack.item.name, stack.aux, stack.damage, toHand)

    private fun storesPickup(name: String, aux: Int, damage: Int, toHand: Boolean): Boolean {
        if (traits.inventory == null) return false
        if (!toHand) return true
        val shareables = traits.shareables ?: return false
        if (shareables.items.none { it.storedInInventory && itemMatches(it.item, name, aux) }) return false
        armourSlotOf(name)?.let { slot -> return !better(shareables, worn[slot], name, aux, damage, orEmpty = false) }
        val held = mainhand
        if (held == null || held.item.name != name || held.aux != aux || held.count >= held.item.maxStackSize) return !better(shareables, held, name, aux, damage, orEmpty = false)
        return false
    }

    /** Whether its inventory has room for one of an item: an empty slot, or one of the same with room. */
    private fun roomFor(name: String, aux: Int) = inventory.any { it == null || it.item.name == name && it.aux == aux && it.count < it.item.maxStackSize }

    /** The shareables' test: one it may take to its hand or wear. */
    private fun shareablesWant(item: org.koremc.entity.GroundItem, anyItem: Boolean, toHand: Boolean): Boolean {
        val shareables = traits.shareables ?: return false
        val entry = entryOf(shareables, item.name, item.aux)
        val maxAmount = entry?.maxAmount ?: shareables.allItemsMaxAmount
        val consume = entry?.consumeItem ?: false
        if (!anyItem && entry == null && !shareables.allItems) return false
        val store = storesPickup(item.name, item.aux, item.damage, toHand)
        val slot = armourSlotOf(item.name)
        val held = mainhand
        val tail = if (store) {
            // Into its inventory: while it has room, up to its max amount.
            if (maxAmount < 0) return roomFor(item.name, item.aux)
            val have = inventory.sumOf { if (it?.item?.name == item.name && it.aux == item.aux) it.count else 0 }
            if (maxAmount > have && roomFor(item.name, item.aux)) return true
            maxAmount < have
        } else if (slot != null) {
            val armour = worn[slot]
            if (armour == null && shareables.singularPickup && held == null) return true
            armour == null || armour.item.name != item.name || item.damage < armour.damage
        } else {
            if (maxAmount >= 0 && consume) return true
            if (handRoom(item, held, maxAmount, shareables.singularPickup)) return true
            held == null || held.item.name != item.name || held.aux != item.aux || item.damage < held.damage
        }
        if (!tail || entry == null) return false
        return when {
            slot != null -> better(shareables, worn[slot], item.name, item.aux, item.damage, anyItem)
            store -> inventory.any { better(shareables, it, item.name, item.aux, item.damage, anyItem) }
            else -> better(shareables, held, item.name, item.aux, item.damage, anyItem)
        }
    }

    /** Room in the hand for the item. */
    private fun handRoom(item: org.koremc.entity.GroundItem, hand: ItemStack?, maxAmount: Int, singular: Boolean): Boolean {
        if (maxAmount == 0) return false
        if (hand == null) return true
        if (maxAmount > 0 && maxAmount <= hand.count) return false
        val stacks = hand.item.name == item.name && hand.aux == item.aux
        if (singular && stacks) return false
        return stacks && hand.count < hand.item.maxStackSize
    }

    /** How many of [stack] it takes: up to its max amount less what it holds, at most the pickup limit. */
    internal fun pickupCount(stack: ItemStack): Int {
        val shareables = traits.shareables
        val entry = shareables?.let { entryOf(it, stack.item.name, stack.aux) }
        val maxAmount = entry?.maxAmount ?: shareables?.allItemsMaxAmount ?: -1
        val limit = entry?.pickupLimit ?: -1
        var n = stack.count
        if (maxAmount >= 0) n = minOf(n, maxAmount - (mainhand?.takeIf { it.item == stack.item }?.count ?: 0))
        if (limit >= 0) n = minOf(n, limit)
        return n
    }

    /** It takes [n] of [stack] off the ground: what `equip_item` will put on. */
    internal fun took(stack: ItemStack, n: Int) {
        val consume = traits.shareables?.let { entryOf(it, stack.item.name, stack.aux) }?.consumeItem == true
        if (traits.equipItem != null && !consume && n != 0) pendingEquip = stack.copy(count = n)
    }

    /** `equip_item` puts on what it took; what was in its place it gives back, to drop. */
    internal fun equipPendingStack(): List<ItemStack> {
        var stack = pendingEquip ?: return emptyList()
        pendingEquip = null
        val dropped = ArrayList<ItemStack>()
        val slot = armourSlotOf(stack.item.name)
        if (slot != null) {
            worn[slot]?.let { dropped += it }
        } else {
            mainhand?.let { current ->
                if (current.sameKindAs(stack)) stack = stack.copy(count = minOf(stack.count + current.count, current.item.maxStackSize))
                else dropped += current
            }
        }
        val allowed = traits.equipItem?.let { config -> config.canWearArmor && config.excluded.none { itemMatches(it, stack.item.name, stack.aux) } } == true
        if (slot != null && allowed) {
            worn[slot] = stack
            pickedUp[slot + 1] = true
        } else {
            mainhand = stack
            pickedUp[0] = true
        }
        despawns = false
        gearChanged = true
        return dropped
    }

    /** One of what it holds is eaten. */
    internal fun eatHeld() {
        val held = mainhand ?: return
        mainhand = if (held.count > 1) held.copy(count = held.count - 1) else null
        gearChanged = true
    }

    /** It lets go of what it holds, given back to drop. */
    internal fun dropHeld(): ItemStack? {
        val held = mainhand ?: return null
        mainhand = null
        gearChanged = true
        return held
    }

    /** It takes [stack] in its paw, as a panda its snack. */
    internal fun hold(stack: ItemStack) {
        mainhand = stack
        gearChanged = true
    }

    /** The effects on it, from potions it drank or was splashed with. */
    val effects = Effects()

    /** Whether those who see it were shown effects on it, to clear when they end. */
    internal var effectsShown = false

    override val effectNames get() = effects.all.keys.mapNotNullTo(HashSet()) { id -> EFFECT_KINDS.find { it.id == id }?.name }
    override val hasTarget get() = brain.target != null
    override val missingHealth get() = health < maxHealth

    /** Where its target stood this tick, which `target_distance` reads. */
    private var targetFeet: FloatArray? = null
    override val targetDistance get() = targetFeet?.let { kotlin.math.sqrt(dist2(mover.position, it)) }

    override val avoidingMobs get() = brain.avoidingMobs
    override val hasTradeSupply get() = trading.hasSupply

    override var drinking: Int? = null
        set(value) {
            field = value
            drinkShown = false
        }

    /** Whether its hand's been shown holding what it drinks. */
    private var drinkShown = true

    override fun finishDrinking() {
        val potion = drinking ?: return
        drank = potion
    }

    /** A potion it finished, to take, and show taken, this tick. */
    private var drank: Int? = null

    /**
     * Whether [effect] can take hold of it, as BDS's has it: a wither takes
     * only instant ones, an ender dragon none, a spider or cave spider no
     * poison, a wither skeleton no wither, and the undead no regeneration
     * or poison. Nothing takes hold of the dead.
     */
    internal fun canTake(effect: Int): Boolean = when {
        kind.entity == "minecraft:wither" -> effect == Effect.INSTANT_HEALTH || effect == Effect.INSTANT_DAMAGE
        kind.entity == "minecraft:ender_dragon" -> false
        (kind == MobKind.SPIDER || kind == MobKind.CAVE_SPIDER) && effect == Effect.POISON -> false
        kind.entity == "minecraft:wither_skeleton" && effect == Effect.WITHER -> false
        dead -> false
        traits.effectImmune.isNotEmpty() && EFFECT_KINDS.find { it.id == effect }?.name in traits.effectImmune -> false
        else -> !((effect == Effect.REGENERATION || effect == Effect.POISON) && "undead" in traits.families)
    }

    /**
     * `minecraft:spawn_entity`'s entries that bring mobs count down, and
     * bring them if their filters pass then; a single-use one only once.
     * A chicken's eggs, the entries that lay items, are its own.
     */
    private fun bringTick(cx: GoalContext) {
        val entries = traits.spawnEntity
        if (entries !== bringFrom) {
            bringFrom = entries
            bringIn = IntArray(entries.size) { val (low, high) = entries[it].wait; low + cx.random.nextInt(maxOf(1, high - low)) }
        }
        val waits = bringIn ?: return
        for ((i, entry) in entries.withIndex()) {
            if (entry.entity == null || --waits[i] > 0) continue
            val (low, high) = entry.wait
            waits[i] = if (entry.singleUse) Int.MAX_VALUE else low + cx.random.nextInt(maxOf(1, high - low))
            if (entry.filters == null || passesAlone(entry.filters)) cx.acts += GoalAct.Bring(i)
        }
    }

    /**
     * `minecraft:transformation`'s countdown, shaking, as a zombie that's
     * drowning does: drawn as the component comes, with its begin sound, a
     * tick at a time and faster near its assisting blocks.
     */
    private fun transformationTick(world: FlatWorld, random: Random, news: MutableList<MobNews>) {
        val t = traits.transformation
        if (t == null) {
            transformLeft = null
            return
        }
        val left = transformLeft ?: run {
            t.beginSound?.let { news += MobNews(this, sound = it) }
            val (low, high) = t.range
            (if (high > low) low + random.nextInt(high - low) else low) + t.delay
        }
        var step = 1
        if (random.nextFloat() < t.assistChance) step += transformAssist(world, t, random)
        transformLeft = left - step
    }

    /** Its assisting blocks round it, up to its most: each takes a tick off by its chance. */
    private fun transformAssist(world: FlatWorld, t: org.koremc.entity.Transformation, random: Random): Int {
        val x0 = position.x.toInt()
        val y0 = position.y.toInt()
        val z0 = position.z.toInt()
        val r = t.assistRadius
        var found = 0
        var extra = 0
        for (x in x0 - r until x0 + r) for (y in y0 - r until y0 + r) for (z in z0 - r until z0 + r) {
            if (found >= t.assistMax) return extra
            val name = world.mobTerrain.block(x, y, z)?.name ?: continue
            if (name !in t.assistBlocks) continue
            if (random.nextFloat() < t.blockChance) extra++
            found++
        }
        return extra
    }

    /** `minecraft:spell_effects`: its effects taken off, then its own given, an instant one at once. */
    private fun takeSpells(spells: org.koremc.entity.SpellEffects, news: MutableList<MobNews>) {
        for (name in spells.remove) spellKind(name)?.let { effects.remove(it.id) }
        val undead = "undead" in traits.families
        for (spell in spells.add) {
            val kind = spellKind(spell.effect) ?: continue
            if (!canTake(kind.id)) continue
            when (kind.id) {
                Effect.INSTANT_HEALTH, Effect.INSTANT_DAMAGE -> {
                    val amount = (MOB_INSTANT shl spell.amplifier).toFloat()
                    if ((kind.id == Effect.INSTANT_HEALTH) != undead) health = minOf(maxHealth, health + amount) else hurt(amount * 1.5f, news, cause = "magic")
                }
                else -> effects.set(EffectLevel(kind.id, spell.amplifier), spell.ticks, spell.particles, spell.ambient)
            }
        }
        reshaped = true
    }

    /**
     * A tipped arrow's [effects] taking hold of it, once it's hurt it: all
     * or none, if it can't take one of them. An instant one works at full
     * strength.
     */
    internal fun takeTipped(effects: List<PotionEffect>, news: MutableList<MobNews>) {
        if (effects.isEmpty() || !effects.all { canTake(it.level.effect) }) return
        val undead = "undead" in traits.families
        for (effect in effects) {
            val level = effect.level
            when (level.effect) {
                Effect.INSTANT_HEALTH, Effect.INSTANT_DAMAGE -> {
                    val amount = (MOB_INSTANT shl level.amplifier).toFloat()
                    if ((level.effect == Effect.INSTANT_HEALTH) != undead) health = minOf(maxHealth, health + amount) else hurt(amount * 1.5f, news, cause = "magic")
                }
                else -> this.effects.give(level, effect.ticks)
            }
        }
        reshaped = true
    }

    /**
     * [potion], the number of one, working on it, at [share] of its
     * strength, as one drunk or splashed: healing heals, harming hurts, the
     * other way about for the undead, and the rest last a while.
     */
    internal fun takePotion(potion: Int, share: Double, news: MutableList<MobNews>) {
        val undead = "undead" in traits.families
        for (effect in potionEffects(potion)) {
            val level = effect.level
            when (level.effect) {
                Effect.INSTANT_HEALTH, Effect.INSTANT_DAMAGE -> {
                    val amount = (MOB_INSTANT shl level.amplifier) * share.toFloat()
                    if ((level.effect == Effect.INSTANT_HEALTH) != undead) {
                        health = minOf(maxHealth, health + amount)
                    } else {
                        hurt(amount * 1.5f, news, cause = "magic")
                    }
                }
                else -> (effect.ticks * share).toInt().takeIf { it > 20 && canTake(level.effect) }?.let { effects.give(level, it) }
            }
        }
        reshaped = true
    }

    /** What its effects do over a tick: regeneration heals, poison hurts, down to a point, and they wear off. */
    private fun tickEffects(news: MutableList<MobNews>) {
        if (effects.all.isEmpty()) return
        effects[Effect.REGENERATION]?.let { if (age % maxOf(1, 50 shr it.amplifier) == 0L && health < maxHealth) health = minOf(maxHealth, health + 1f) }
        effects[Effect.POISON]?.let { if ("undead" !in traits.families && age % maxOf(1, 25 shr it.amplifier) == 0L && health > 1f) hurt(1f, news, cause = "magic") }
        if (effects.tick().isNotEmpty()) reshaped = true
        effectsShown = effects.all.isNotEmpty()
    }

    /** What its speed and slowness make its movement: a fifth more a level, or 15 percent less. */
    private val effectSpeed get() = maxOf(0f, (1f + 0.2f * effects.level(Effect.SPEED)) * (1f - 0.15f * effects.level(Effect.SLOWNESS))) *
        if (drinking != null && drinking != MILK_DRINK) DRINKING_SPEED else 1f
    override val armour get() = worn.map { it?.item?.name ?: AIR_ITEM }

    /** Puts [stack] on in armour [slot], as a dispenser does. */
    internal fun wear(slot: Int, stack: ItemStack) {
        worn[slot] = stack
        gearChanged = true
    }

    /** Which of its gear it picked up, hand first then head to feet, which it always drops. */
    internal val pickedUp = BooleanArray(5)

    /** The gear it picked up, hand first then head to feet. */
    internal fun pickedUpGear(): List<ItemStack> = (listOf(mainhand) + worn).filterIndexed { slot, _ -> pickedUp[slot] }.filterNotNull()

    /** Puts on what its equipment table gave it: a weapon in its hand, armour where it's worn. */
    internal fun equip(stacks: List<ItemStack>) {
        for (stack in stacks) {
            val slot = armourSlotOf(stack.item.name)
            if (slot != null) {
                if (worn[slot] == null) worn[slot] = stack
            } else if (mainhand == null) {
                mainhand = stack
            }
        }
        geared = true
        gearChanged = true
    }

    /** Its gear as saved. */
    internal fun restoreGear(held: ItemStack?, wearing: List<ItemStack?>) {
        mainhand = held
        for (i in worn.indices) worn[i] = wearing.getOrNull(i)
        geared = true
    }

    /** Tells it how far the nearest of [players] who isn't a spectator is, which `distance_to_nearest_player` reads. */
    internal fun senseNearest(players: List<Seen>) {
        probeWorld.nearest = players.filter { it.visible }.minOfOrNull { kotlin.math.sqrt(dist2(mover.position, it.feet)) }
    }

    /** Tells it the world's difficulty and whether it's day, which its file's filters test. */
    internal fun sense(difficulty: Int, daytime: Boolean, temperature: Float? = null, dimension: Dimension = Dimension.OVERWORLD, timeOfDay: Int = 0) {
        probeWorld.timeOfDay = timeOfDay
        probeWorld.difficulty = difficulty
        probeWorld.daytime = daytime
        probeWorld.dimension = dimension
        probeWorld.heat = temperature
    }

    /** Whether its rider's client moved it this tick, so it doesn't move itself. */
    private var driven = false

    /**
     * Its rider's client moving it to [at], facing [yaw], as a client drives
     * a horse it predicts: it takes the place for this tick in place of its
     * own move.
     */
    internal fun drive(at: Vec3, yaw: Float) {
        if (!at.x.isFinite() || !at.y.isFinite() || !at.z.isFinite()) return
        mover.position[0] = at.x
        mover.position[1] = at.y
        mover.position[2] = at.z
        mover.velocity.fill(0f)
        fallDistance = 0f
        this.yaw = yaw
        driven = true
    }

    /** Who rides it, by its file's `minecraft:rideable`, while it has one, or anyone still does. */
    internal var seats: Vehicle? = null
        private set

    /** Its seats take up the rules its file gives it now, keeping who rides it. */
    private fun seatsFromTraits() {
        val rules = traits.rideable
        seats = when {
            rules != null -> seats?.also { it.rules = rules } ?: Vehicle(rules)
            seats?.riders.isNullOrEmpty() -> null
            else -> seats
        }
    }

    override val seated get() = seats?.riders.orEmpty()
    override val riders get() = seated.size
    override val ridden get() = seated.isNotEmpty()

    /** A boost from its rider's boost item, `minecraft:boostable`'s: the ticks so far, its length, and how much faster. */
    private class Boost(var time: Int, val total: Int, val multiplier: Float)

    private var boost: Boost? = null

    /** It sprints while a boost lasts, as everyone sees. */
    var sprinting = false
        private set

    /**
     * Its rider's use of [held], a carrot on a stick for a pig: a boostable
     * mob not boosting yet starts, its file's multiplier on its movement
     * until the boost's length is out. The boost item it took, whose wear
     * and replacement the rider's stack takes, or null.
     */
    internal fun boost(held: String): BoostItem? {
        val boostable = traits.boostable ?: return null
        if (boost != null || dead) return null
        val item = boostable.items.firstOrNull { it.item == held } ?: return null
        // It first counts the tick after, as the game's system does.
        boost = Boost(-1, boostable.duration, boostable.multiplier)
        return item
    }

    /** The game's BoostableSystem: once the boost has run its length it ends, and it sprints while it lasts, which shows, and is faster still. */
    private fun boostTick() {
        val now = boost ?: return
        val t = now.time++
        if (t >= now.total) boost = null
        val running = t in 0 until now.total
        if (running != sprinting) {
            sprinting = running
            reshaped = true
        }
        mover.speedScale = (boost?.let { (1f + it.multiplier) * if (sprinting) SPRINT_BOOST else 1f } ?: 1f) * effectSpeed
    }

    override val identifier get() = kind.entity
    override val state get() = run.state
    override val traits get() = run.traits
    override val riding get() = vehicleId != null

    /** The mob it rides, by its entity ID: a baby zombie its chicken. */
    internal var vehicleId: Long? = null

    /** The boat it last got out of, which doesn't take it back on until they've parted. */
    internal var leftVehicle: Long? = null
    override val onGround get() = mover.onGround
    override val inWater get() = mover.inWater
    override val inLava get() = mover.inLava
    override val onFire get() = fireTicks > 0
    override val loving get() = inLove > 0

    val position get() = Vec3(mover.position[0], mover.position[1], mover.position[2])
    val velocity get() = Vec3(mover.velocity[0], mover.velocity[1], mover.velocity[2])

    /** Which way it faces, its body, and its head, which may look elsewhere. */
    var yaw: Float
        get() = mover.yaw
        set(value) {
            mover.yaw = value
            mover.bodyYaw = value
            mover.headYaw = value
        }
    val headYaw get() = mover.headYaw
    val pitch get() = mover.pitch

    /** Its most health, its own draw or its file's. */
    val maxHealth get() = ownMaxHealth ?: traits.maxHealth

    override var health = run.traits.maxHealth
        internal set

    /** How long until a baby grows up, in ticks. */
    var growingFor = if (this.baby) GROW_UP_TICKS else 0
        internal set
    // Its file's `minecraft:color`, as a wolf's red collar, unless it's a sheep or was given its own.
    override var colour = if (kind != MobKind.SHEEP && colour == WHITE) run.traits.colour ?: colour else colour
        internal set
    var sheared = false
        internal set

    /** How long it stays in love, in ticks, and how long until it can breed again. */
    var inLove = 0
        internal set
    override var breedCooldown = 0
        internal set

    /** How long until a chicken lays its next egg. */
    internal var eggIn = EGG_WAIT + Random.nextInt(EGG_WAIT_MORE)

    /** How long it burns, in ticks. */
    var fireTicks = 0
        internal set

    /** How far it's fallen since it last stood on something. */
    internal var fallDistance: Float
        get() = mover.fall
        set(value) {
            mover.fall = value
        }

    /** How long since it was last hurt, in ticks, and by how much, which a hit in the grace after it must beat. */
    private var sinceHurt = MOB_GRACE
    private var lastDamage = 0f

    /** The player who last hit it, and when, by its age, so it drops experience only for them. */
    private var hitByPlayerAt = -PLAYER_KILL_TICKS.toLong()
    private var age = 0L

    /** The world's tick as its mind last saw it, which its hurts are timed by. */
    private var now = 0L

    /** How long it's lain dying, in ticks, or -1 while it's alive. */
    var dying = -1
        private set
    val dead get() = dying >= 0

    private var ambientIn = AMBIENT_WAIT + Random.nextInt(AMBIENT_WAIT_MORE)

    /** Whether it moved or turned in the last tick, so those who see it need to hear where it is now, and whether it was put there at once. */
    var moved = false
        private set
    var snapped = false
        private set

    /** Whether what's shown of it, its size, wool, colour, love or fire, changed in the last tick. */
    var reshaped = false
        internal set

    /** How big it's drawn, and how wide and tall its box is, as its file has them: a baby's smaller. */
    val scale get() = traits.scale
    override val width get() = mover.width
    override val height get() = mover.height

    /** Its variant and mark variant, as its file's groups give them: a brown mooshroom's, a rabbit's coat. */
    val variant get() = ownVariant ?: traits.variant ?: 0
    val markVariant get() = ownMark ?: traits.markVariant ?: 0

    /** The coat and markings it took from its parents, over its file's. */
    private var ownVariant: Int? = null
    private var ownMark: Int? = null

    /** Its strength, a llama's, as it took it from a parent or its file gave it, and the most it may be. */
    val strength get() = traits.strength?.let { (value, most) -> (ownStrength ?: value) to most }
    private var ownStrength: Int? = null

    /**
     * Takes after its [parent], whose `minecraft:offspring` it follows, and
     * their [partner], after Basalt's: its health, speed and jump blend
     * theirs, its coat and markings are one of theirs or mutate, and its
     * strength is one of theirs, sometimes a point more.
     */
    internal fun inherit(parent: Mob, partner: Mob, random: Random) {
        val offspring = parent.traits.offspring?.takeIf { it.blend } ?: return
        val ranges = listOf(traits.health, traits.speed, traits.jumpStrength ?: (0f to 0f))
        fun blended(mob: Mob) = listOf(mob.maxHealth, mob.movement, mob.jumpStrength?.first)
        val (mine, theirs, others) = Triple(blended(this), blended(parent), blended(partner))
        for (i in 0..2) {
            val baby = mine[i] ?: continue
            val value = blendAttribute(BLENDED[i], baby, theirs[i], others[i], ranges[i], offspring.parentCentric, random)
            if (value == baby) continue
            when (i) {
                0 -> { ownMaxHealth = value; health = value }
                1 -> mover.ownSpeed = value
                else -> ownJump = value
            }
        }
        fun pick() = if (random.nextFloat() < 0.5f) parent else partner
        // A newborn's file gives it no coat yet: of its parent's kind, it takes one as they have them.
        val coated = { own: Int?, theirs: Int? -> own != null || theirs != null && kind == parent.kind }
        if (coated(traits.variant, parent.traits.variant)) {
            if (inherits(random, offspring.mutation[0])) ownVariant = pick().variant
            else if (offspring.random) ownVariant = drawBetween(random, offspring.variants)
        }
        if (coated(traits.markVariant, parent.traits.markVariant)) {
            if (inherits(random, offspring.mutation[1])) ownMark = pick().markVariant
            else if (offspring.random) ownMark = drawBetween(random, offspring.extraVariants)
        }
        if (parent.strength != null && traits.strength != null) {
            val (value, most) = pick().strength ?: (0 to 0)
            ownStrength = minOf(value + if (random.nextFloat() < STRENGTH_UP) 1 else 0, most)
        }
        reshaped = true
    }

    /** Its coat, markings and strength as saved, where they differ from its file's. */
    internal fun restoreLooks(variant: Int?, mark: Int?, strength: Int?) {
        if (variant != null && variant != (traits.variant ?: 0)) ownVariant = variant
        if (mark != null && mark != (traits.markVariant ?: 0)) ownMark = mark
        if (traits.strength != null && strength != null && strength != traits.strength?.first) ownStrength = strength
    }

    /** What it eats, to breed if it's grown or grow if it's a baby. */
    val food: Set<String>
        get() {
            val eats = if (baby) traits.ageable?.feedItems.orEmpty() else traits.breedable?.breedItems?.map { it.first }.orEmpty()
            return eats.toSet().ifEmpty { kind.food }
        }

    /** Whether a fall does it no harm, as a chicken flaps down. */
    val fallsSafely get() = kind.fallsSafely || kind == MobKind.SLIME || traits.damageSensor.any { it.cause == "fall" && it.deals == Deals.NO }

    /** What its file turns it into, once a group with `minecraft:transformation` is added: a sheared mooshroom's cow. */
    val transformation get() = traits.transformation

    /** Where it can be hit. */
    internal val box get() = Box.of(position, width, height)

    /**
     * What a projectile hits of it: its file's custom hit box, which the
     * client hits it by too, as a hoglin's wider and taller one, or else its
     * own box. The game's mobs have one hit box at most.
     */
    internal val hitBox: Box get() {
        val hit = traits.hitBoxes.firstOrNull() ?: return box
        return Box(
            doubleArrayOf((position.x + hit.min[0]).toDouble(), (position.y + hit.min[1]).toDouble(), (position.z + hit.min[2]).toDouble()),
            doubleArrayOf((position.x + hit.max[0]).toDouble(), (position.y + hit.max[1]).toDouble(), (position.z + hit.max[2]).toDouble()),
        )
    }

    /** Whether the sheep's wool can be sheared, the cow milked, or it bred: only grown ones. */
    val grown get() = !baby

    /** Whether it can be fed to fall in love: grown, alive, not in love already, and not waiting to breed again. */
    val canFallInLove get() = grown && !dead && inLove == 0 && breedCooldown == 0 && (traits.breedable?.requireTame != true || tamed)

    private fun probe() = Probe(this, probeWorld)

    override fun runTrigger(trigger: Trigger) {
        run.runTrigger(trigger, probe())
        takeUpTraits()
    }

    override fun evaluate(molang: Molang) = molang.number(probe())

    /** Runs its file's event [name], and takes up what it makes it. */
    internal fun runEvent(name: String) {
        run.runEvent(name, probe())
        takeUpTraits()
    }

    /** Runs [trigger], with [other] as its other, as a player using something on it is. */
    internal fun runTrigger(trigger: Trigger, other: Other) {
        run.runTrigger(trigger, Probe(this, probeWorld, other))
        takeUpTraits()
    }

    /** Takes up what its file's groups now make it: its body's traits, and for a kind new to Kore, whether it's a baby. */
    private fun takeUpTraits() {
        // New traits may be a new coat or size, which those who see it are shown.
        if (mover.traits !== run.traits) reshaped = true
        // A group bringing a new `minecraft:color` colours it, as taming a wolf gives it a red collar.
        run.traits.colour?.takeIf { it != mover.traits.colour && kind != MobKind.SHEEP }?.let { colour = it }
        mover.traits = run.traits
        seatsFromTraits()
        // Tamed, a donkey or llama has slots it hadn't wild.
        if (inventorySize() > inventory.size) inventory = inventory.copyOf(inventorySize())
        if (!kind.original && baby != run.traits.baby) {
            baby = run.traits.baby
            growingFor = if (baby) GROW_UP_TICKS else 0
            reshaped = true
            // A goat grown up has both its horns.
            if (!baby && kind == MobKind.GOAT) horns = GOAT_HORNS
        }
    }

    /** Whether [trigger]'s filters pass, with [other] as its other. */
    internal fun passes(trigger: Trigger, other: Other) = trigger.passes(Probe(this, probeWorld, other))

    /** Puts back the groups its file's events had added and removed, by name, as it was saved. Returns whether any were its file's. */
    internal fun restoreGroups(names: List<String>): Boolean {
        val steps = names.mapNotNull { step ->
            val added = step.startsWith("+")
            val index = definition.groups.indexOfFirst { it.first == step.drop(1) }
            if (index < 0) null else index to added
        }
        if (steps.isEmpty()) return false
        run.state.restoreGroups(steps)
        run.refresh()
        takeUpTraits()
        return true
    }

    /** Its groups after the base, as the game saves them: each added with a plus, and removed with a minus. */
    internal val savedGroups get() = run.state.groups.map { (index, added) -> (if (added) "+" else "-") + definition.groups[index].first }

    /** How long its last hop's animation lasts, for a hopper, in ticks. */
    val jumpDuration get() = mover.controls.hopper.animation

    /**
     * Its file's properties as those who see it are sent them, by their
     * place among its properties: an enum's by its value's place, a number
     * or flag as an int. Kore's first four send their climate and voice.
     */
    val shownProperties: List<Pair<Int, Int>>
        get() = if (kind.original) {
            if (kind.climate) listOf(0 to climate, 1 to voice) else emptyList()
        } else {
            synced().mapIndexedNotNull { place, (property, value) ->
                when (value) {
                    is PropValue.Enum -> place to value.index
                    is PropValue.Number -> if (property.kind == PropertyKind.FLOAT) null else place to value.value.toInt()
                }
            }
        }

    /** Its float properties as those who see it are sent them, likewise. */
    val shownFloatProperties: List<Pair<Int, Float>>
        get() = if (kind.original) emptyList() else synced().mapIndexedNotNull { place, (property, value) ->
            (value as? PropValue.Number)?.takeIf { property.kind == PropertyKind.FLOAT }?.let { place to it.value }
        }

    /**
     * Its `client_sync` properties and their values, in name order, as
     * Basalt's synced: each is sent by its place among these, as the
     * client's SyncActorProperty lists them.
     */
    private fun synced() = definition.properties.zip(run.state.properties).filter { it.first.clientSync }

    /** The synced property values last shown, so a change shows. */
    private var propertiesShown: List<PropValue>? = null

    /** Whether its synced properties changed since last shown, as an armadillo rolls up. */
    internal fun propertiesChanged(): Boolean {
        val now = synced().map { it.second }
        if (now == propertiesShown) return false
        val first = propertiesShown == null
        propertiesShown = now
        return !first
    }

    /** What a roll of its loot asks of it. */
    internal fun death(byPlayer: Boolean = killedByPlayer) = Death(byPlayer = byPlayer, onFire = fireTicks > 0, baby = baby, colour = colour, variant = variant, markVariant = markVariant)

    /** It as the goals of those about it see it. */
    internal fun kin() = Kin(
        id, identifier, mover.position.copyOf(), mover.width, mover.height, baby, inLove > 0, !dead, traits.families,
        alive = !dead, rideable = traits.rideable.takeIf { seats != null }, riders = seated.size, inWater = mover.inWater, target = brain.target, health = health,
        flock = flock?.peer(looks), vehicle = vehicleId, leashed = leashHolder != null,
        wants = traits.shareables?.let { { name: String -> wantAmount(name) - (mainhand?.count ?: 0) } }, chasing = chasing, group = groupCount,
    )

    override fun passesWith(filter: Filter, seen: Seen): Boolean {
        return filter.eval(Probe(this, probeWorld, otherOf(seen)))
    }

    /** [seen] as a filter's other. */
    private fun otherOf(seen: Seen): Other = if (seen.mob) {
        others(seen.id)?.let { Other.Entity(it, seen.id) } ?: Other.Families(seen.families, seen.id)
    } else {
        Other.Player(object : PlayerView {
            override val heldItem get() = seen.held
            override val health get() = seen.health
            override val effectNames get() = seen.effects
            override val sprinting get() = seen.sprinting
            override val sneaking get() = seen.sneaking
            override val riding get() = seen.riding
            override val id get() = seen.id
            override val uuid get() = seen.uuid
            override val silkTouch get() = seen.silkTouch
            override val abilities get() = if (seen.creative) org.koremc.entity.CREATIVE_ABILITIES else emptySet()
            override val offhandItem get() = seen.offhand
            override val armour get() = seen.armour
            override val containerOpen get() = seen.containerOpen
        })
    }

    /** The other mobs of its world by ID, which its filters ask of as their `other`. */
    internal var others: (Long) -> Mob? = { null }

    override val lastHurtBy get() = brain.hurtBy?.first
    override val levitating get() = effects.all.containsKey(LEVITATION_ID)

    override val squidSwim = if (kind == MobKind.SQUID || kind == MobKind.GLOW_SQUID) org.koremc.entity.SquidSwim() else null

    /** Its flock, with `minecraft:flocking`, made as the world first flocks it. */
    override var flock: org.koremc.entity.Flock? = null
    override val looks get() = listOf(variant, markVariant, colour, traits.colour2 ?: 0)
    override val panicking get() = brain.panicking
    override val healthNow get() = health
    override fun effectLevel(effect: Int) = effects.level(effect)

    /** Its air, in ticks: full out of the water, or breathing what it's in; under it, one less a tick. */
    override var air = run.traits.breathable.total
        internal set

    /** Its eyes in a block it can't breathe in. */
    private var inSolid = false

    /** Its home block, with `minecraft:home`: first where it came into the world. */
    override var home: IntArray? = if (run.traits.hasComponent("minecraft:home")) intArrayOf(kotlin.math.floor(position.x).toInt(), kotlin.math.floor(position.y).toInt(), kotlin.math.floor(position.z).toInt()) else null

    /** Out in the rain under the open sky at its eyes, which `in_water_or_rain` reads. */
    private var rainedOn = false
    override val inWaterOrRain get() = mover.inWater || rainedOn

    /** Its drying-out timer, with `minecraft:drying_out_timer`, and the ticks until `damage_over_time` hurts it next. */
    private var drying: org.koremc.entity.Drying? = null
    private var dryingFrom: org.koremc.entity.DryingOut? = null
    private var decay = 0
    private var decayFrom: Pair<Float, Int>? = null

    /** When each `entity_sensor` subsensor may sense next, by world tick. */
    private var senses = LongArray(0)

    /**
     * `minecraft:entity_sensor`, as Basalt's entity_sensor_tick: each
     * subsensor past its cooldown counts the players not spectating, and
     * unless `find_players_only` the mobs, whose boxes meet its range round
     * the mob, its box with `relative_range`, and pass its filters; within
     * its bounds, its event goes off, a count of none too. An armadillo
     * rolls up and unrolls by it.
     */
    private fun entitySensorTick(cx: GoalContext) {
        val sensor = traits.entitySensor ?: return
        if (senses.size != sensor.subsensors.size) senses = LongArray(sensor.subsensors.size)
        val b = mover.bounds()
        val (centre, half) = if (sensor.relativeRange) {
            val h = floatArrayOf((b[3] - b[0]) / 2, (b[4] - b[1]) / 2, (b[5] - b[2]) / 2)
            floatArrayOf(b[0] + h[0], b[1] + h[1], b[2] + h[2]) to h
        } else {
            mover.position.copyOf() to FloatArray(3)
        }
        val tick = cx.world.tick
        for ((i, sub) in sensor.subsensors.withIndex()) {
            if (senses[i] > tick) continue
            senses[i] = tick + sub.cooldown + 1
            val (xz, y) = sub.range
            val low = floatArrayOf(centre[0] - xz - half[0], centre[1] + minOf(sub.yOffset - y, sub.yOffset + y) - half[1], centre[2] - xz - half[2])
            val high = floatArrayOf(centre[0] + xz + half[0], centre[1] + maxOf(sub.yOffset - y, sub.yOffset + y) + half[1], centre[2] + xz + half[2])
            fun meets(s: Seen): Boolean {
                val w = s.width / 2
                val o = floatArrayOf(s.feet[0] - w, s.feet[1], s.feet[2] - w, s.feet[0] + w, s.feet[1] + s.height, s.feet[2] + w)
                return (0 until 3).all { low[it] < o[it + 3] && o[it] < high[it] }
            }
            var count = 0
            var failed = false
            val near = cx.world.players.filter { !it.spectator } +
                if (sensor.playersOnly) emptyList() else cx.world.kinNear(centre, xz + maxOf(half[0], half[2])).filter { it.id != id && it.alive }.map { it.seen() }
            for (seen in near) {
                if (!meets(seen)) continue
                if (sub.filters == null || sub.filters.eval(Probe(this, probeWorld, otherOf(seen)))) count++ else if (sub.requireAll) failed = true
            }
            val within = count >= sub.minimum && (sub.maximum == null || count <= sub.maximum)
            if (!failed && within && sub.event != null) {
                runTrigger(sub.event, Other.Nobody)
                takeUpTraits()
            }
        }
    }

    override fun passesAlone(filter: Filter) = filter.eval(Probe(this, probeWorld, Other.Nobody))

    /** The tick its `mob_effect` next reaches out, for one with a cooldown. */
    private var auraReady = 0L

    /** MobEffectComponent's tick: the players its filter takes within its box grown by its range get its effect. */
    private fun auraTick(cx: GoalContext, news: MutableList<MobNews>) {
        val aura = traits.mobEffect ?: return
        if (dead || aura.effect.isEmpty()) return
        if (aura.cooldown != 0) {
            if (cx.world.tick < auraReady) return
            auraReady = cx.world.tick + aura.cooldown
        }
        val b = mover.bounds()
        val r = aura.range
        for (seen in cx.world.players) {
            if (seen.spectator) continue
            val w = seen.width / 2
            val touches = seen.feet[0] - w < b[3] + r && seen.feet[0] + w > b[0] - r &&
                seen.feet[1] < b[4] + r && seen.feet[1] + seen.height > b[1] - r &&
                seen.feet[2] - w < b[5] + r && seen.feet[2] + w > b[2] - r
            if (!touches) continue
            if (aura.filter != null && !aura.filter.eval(Probe(this, probeWorld, otherOf(seen)))) continue
            news += MobNews(this, aura = seen.id to aura)
        }
    }

    /**
     * AngryComponent's alertFriendsToAnger: those of its kind, or of the
     * families it broadcasts to, within its range, with no target of their
     * own and not tame, take its target, and run their `on_friendly_anger`,
     * as a wolf's pack joins in.
     */
    private fun alertFriends(world: FlatWorld, angry: org.koremc.entity.Angry) {
        val target = brain.target ?: brain.hurtBy?.first ?: return
        val r = angry.range.toFloat()
        val p = position
        for (other in world.mobs.toList()) {
            if (other === this || other.dead || other.brain.target != null || other.tamed) continue
            val friend = if (angry.targets.isEmpty()) other.kind == kind else angry.targets.any { it in other.traits.families }
            if (!friend) continue
            val o = other.position
            if (kotlin.math.abs(o.x - p.x) > r + width || kotlin.math.abs(o.z - p.z) > r + width || o.y > p.y + height + r || o.y + other.height < p.y - r) continue
            if (angry.broadcastFilters != null && !angry.broadcastFilters.eval(Probe(other, other.probeWorld, Other.Entity(this, id)))) continue
            other.brain.target = target
            other.traits.onFriendlyAnger?.let {
                other.runTrigger(it)
                other.takeUpTraits()
            }
        }
    }

    /**
     * Moves it along a tick, and all it does over time, a chicken's eggs
     * made with [items], its mind thinking with [minds], adding what those
     * around should see or hear to [news]. Returns whether it's still
     * there, and what its goals did, for the world to carry out.
     */
    internal fun tick(world: FlatWorld, items: ItemStacks, minds: Minds, news: MutableList<MobNews>): List<GoalAct>? {
        val start = position
        age++
        now = minds.world.tick
        news += queued
        queued.clear()
        if (dead) return if (++dying < DYING_TICKS) emptyList() else null
        if (position.y < MIN_Y - MOB_VOID_DEPTH) return null
        sinceHurt++
        boostTick()
        horseTick()
        tameTick(news)
        dashTick(news)
        // A new target shows: a skeleton raises its bow at it.
        if (brain.target != shownTarget) {
            shownTarget = brain.target
            reshaped = true
        }
        val acts = if (driven) emptyList<GoalAct>().also {
            driven = false
            moved = true
        } else live(world, minds, news)
        blast?.let {
            news += MobNews(this, blast = it)
            return null
        }
        if (dead) return acts
        targetFeet = brain.target?.let { id -> minds.world.players.find { it.id == id }?.feet }
        areaAttack(minds.world.players, news)
        hurtOnCondition(world, news)
        lookedAtTick(minds.world.players, world, minds.random, news)
        teleportTick(world, minds.world.players, minds.random, news)
        // A hurt an enderman lives through sends it away at random, as the game's actuallyHurt does.
        if (kind == MobKind.ENDERMAN && !dead && brain.hurtAt == now) traits.teleport?.let { randomTeleport(world, minds.random, it, news) }
        if (angryShown != angryWasShown) {
            angryWasShown = angryShown
            reshaped = true
        }
        hopped = hopped || !mover.onGround
        if (traits.movement == "jump" && slimeJump != jumpShown) {
            jumpShown = slimeJump
            reshaped = true
        }
        val end = position
        moving = (end.x - start.x).let { it * it } + (end.y - start.y).let { it * it } + (end.z - start.z).let { it * it } > 0.001f
        // Any flag it shows changed: those who see it are shown it again.
        val markers = shownMarkers.toSet()
        if (markers != markersShown) {
            markersShown = markers
            reshaped = true
        }
        if (propertiesChanged()) reshaped = true
        drinkTick(items, news)
        tickEffects(news)
        if (dead) return acts
        burnInDaylight(world, minds.random)
        burn(world, news)
        if (dead) return acts
        breathe(world, news)
        if (dead) return acts
        if (kind == MobKind.BLAZE && minds.random.nextInt(BLAZE_CRACKLE) == 0) news += MobNews(this, sound = "fire")
        // A bat that isn't resting keeps 0.6 of its rise or fall a tick, as Bat::normalTick.
        if (kind == MobKind.BAT && !resting) mover.velocity[1] *= BAT_LIFT_KEEP
        // A fish out of the water flops about on the ground, as Basalt's fish_step.
        if (kind.fish && !riding && mover.fishStep(world.mobTerrain, minds.random)) news += MobNews(this, sound = "flop")
        if (inLove > 0 && --inLove == 0) reshaped = true
        if (breedCooldown > 0) breedCooldown--
        if (baby && --growingFor <= 0) growUp()
        if (kind == MobKind.CHICKEN && grown && --eggIn <= 0) {
            eggIn = EGG_WAIT + Random.nextInt(EGG_WAIT_MORE)
            items.of(CLIMATE_EGGS[climate])?.let { world.spawnItem(it, position, Vec3(0f, 0.2f, 0f), pickupDelay = 10) }
            news += MobNews(this, sound = PLOP)
        }
        if (--ambientIn <= 0) {
            ambientIn = AMBIENT_WAIT + Random.nextInt(AMBIENT_WAIT_MORE)
            news += MobNews(this, sound = AMBIENT)
        }
        return acts
    }

    /** Whether it's a llama, a trader's or not, which the game's own code makes angry, rather than its file. */
    private val llama get() = kind == MobKind.LLAMA || kind == MobKind.TRADER_LLAMA

    /** The target a llama last had, which it's angry at, if it's a wolf. */
    private var llamaTarget: Long? = null

    /** A llama that takes a wild wolf as its target is angry at it, and spits at it, as the game's llama is. */
    private fun llamaTargetTick(world: FlatWorld) {
        val target = brain.target
        if (target == llamaTarget) return
        llamaTarget = target
        if (target != null && world.mobs.any { it.id == target && "wolf" in it.traits.families }) runEvent(LLAMA_ANGRY_AT_WOLF)
    }

    /**
     * A tick of its mind and body, as [aiTick] has them: its goals think,
     * and it moves as they steer it. Landing hurts it if it fell far,
     * unless it's a chicken. Returns what its goals did.
     */
    private fun live(world: FlatWorld, minds: Minds, news: MutableList<MobNews>): List<GoalAct> {
        val before = mover.position.copyOf()
        val turned = Triple(mover.yaw, mover.headYaw, mover.pitch)
        val hops = mover.controls.hopper.hops
        val cx = minds.context()
        val landed = aiTick(cx)
        if (llama) llamaTargetTick(world)
        if (shell != null) world.shulkerTick(this, cx.random, news)
        // A villager opens the doors on its way, and shuts them behind it.
        if (traits.hasComponent(OPEN_DOOR)) mover.openDoorsTick(world.mobTerrain, doorsOpened, cx.acts)
        growCropTick(cx)
        homeTick(cx)
        // The allay hears note blocks, and heals a point each tenth tick of its age.
        if (kind == MobKind.ALLAY) {
            world.allayListens(this)
            if (age % ALLAY_HEAL_EVERY == 0L && health < maxHealth) {
                health = minOf(maxHealth, health + 1f)
                reshaped = true
            }
        }
        if (isGuardian) guardianTick(world, cx.random, news)
        bringTick(cx)
        sense(world, cx, news)
        if (mover.controls.hopper.hops != hops) reshaped = true
        // Its damage sensor weighs a fall's hurt, as a frog's takes 5 off.
        if (landed != null && !fallsSafely && !brain.fallImmune && landed > SAFE_FALL && world.rules.fallDamage) {
            run.senseDamage("fall", ceil(landed - SAFE_FALL), { Probe(this, probeWorld, Other.Nobody, it) }, health)?.let { sensed ->
                takeUpTraits()
                if (sensed.damage > 0f) hurt(sensed.damage, news, cause = "fall")
            }
        }
        settle()
        moved = snapped || !before.contentEquals(mover.position) || turned != Triple(mover.yaw, mover.headYaw, mover.pitch)
        return cx.acts
    }

    /** Its file's properties by name, as the game saves them: an enum's value's name, a flag, a whole number or a float. None for a kind Kore made its own. */
    internal fun savedProperties(): Map<String, Any> {
        if (kind.original) return emptyMap()
        val out = LinkedHashMap<String, Any>()
        for (property in run.definition.properties) {
            val value = run.state.property(run.definition, property.name) ?: continue
            out[property.name] = when {
                value is PropValue.Enum -> property.values.getOrNull(value.index) ?: continue
                value !is PropValue.Number -> continue
                property.kind == PropertyKind.BOOL -> value.value != 0f
                property.kind == PropertyKind.INT -> value.value.toInt()
                else -> value.value
            }
        }
        return out
    }

    /** Puts back its file's properties as [savedProperties] has them. */
    internal fun restoreProperties(saved: Map<String, Any?>) {
        if (kind.original) return
        run.definition.properties.forEachIndexed { index, property ->
            val value = when (val v = saved[property.name]) {
                is String -> property.values.indexOf(v).takeIf { it >= 0 }?.let { PropValue.Enum(it) }
                is Boolean -> PropValue.Number(if (v) 1f else 0f)
                is Byte -> PropValue.Number(v.toFloat())
                is Number -> PropValue.Number(v.toFloat())
                else -> null
            } ?: return@forEachIndexed
            run.state.setProperty(index, value)
        }
    }

    /** `minecraft:grows_crop`'s charges left, and the crop it last grew, from when it first had the component. */
    private var grows: Pair<Int, IntArray?>? = null

    /**
     * `minecraft:grows_crop`, as the game's GrowCropSystem: with charges
     * left, a crop it's in or over that isn't the last it grew, by its
     * chance, is grown a stage.
     */
    private fun growCropTick(cx: org.koremc.entity.GoalContext) {
        val config = traits.growsCrop ?: return
        val (charges, last) = grows ?: (config.charges to null).also { grows = it }
        if (charges <= 0) return
        val p = mover.position
        val at = intArrayOf(kotlin.math.floor(p[0]).toInt(), kotlin.math.floor(p[1]).toInt(), kotlin.math.floor(p[2]).toInt())
        val spot = listOf(at, intArrayOf(at[0], at[1] - 1, at[2])).firstOrNull { spot ->
            !spot.contentEquals(last) && cx.terrain.block(spot[0], spot[1], spot[2])?.let(::growable) == true
        } ?: return
        if (config.chance < cx.random.nextFloat()) return
        val block = cx.terrain.block(spot[0], spot[1], spot[2]) ?: return
        if (block.name !in BEE_VINES && ((block.properties["growth"] as? Number)?.toInt() ?: 0) > 6) return
        grows = charges - 1 to spot
        cx.acts += GoalAct.GrowCrop(spot[0], spot[1], spot[2])
    }

    private var homeCheck = 0

    /** `minecraft:home`'s check: every 100 ticks, a home whose block isn't one of `home_block_list` is forgotten. */
    private fun homeTick(cx: org.koremc.entity.GoalContext) {
        if (homeCheck++ < HOME_CHECK) return
        homeCheck = 0
        val at = home ?: return
        val blocks = traits.home?.blocks.orEmpty()
        if (blocks.isEmpty()) return
        if (cx.terrain.block(at[0], at[1], at[2])?.name !in blocks) home = null
    }

    /** Takes out what's too slow to notice of its slide, so a mob at rest stops. */
    private fun settle() {
        val v = mover.velocity
        if (kotlin.math.abs(v[0]) < 0.003f) v[0] = 0f
        if (kotlin.math.abs(v[2]) < 0.003f) v[2] = 0f
    }

    /**
     * `minecraft:burns_in_daylight`, as the game's undead burn: in daylight
     * bright enough, under the open sky and out of the rain and water, a
     * grown one now and then catches fire for eight seconds, the brighter
     * the sooner.
     */
    private fun burnInDaylight(world: FlatWorld, random: Random) {
        if (!traits.burnsInDaylight || baby || helmeted || mover.inWater || world.weather.raining) return
        val eyes = BlockPos(kotlin.math.floor(position.x).toInt(), kotlin.math.floor(position.y + height * EYES).toInt(), kotlin.math.floor(position.z).toInt())
        if (world.skyLightAt(eyes) < FULL_SKY_LIGHT) return
        val light = (FULL_SKY_LIGHT - world.skyDarkening()).coerceAtLeast(0) / FULL_SKY_LIGHT.toFloat()
        val brightness = light / (4f - 3f * light)
        if (brightness <= 0.5f || random.nextFloat() * 30f >= (brightness - 0.4f) * 2f) return
        if (fireTicks < DAYLIGHT_BURN_TICKS) reshaped = true
        fireTicks = maxOf(fireTicks, DAYLIGHT_BURN_TICKS)
    }

    /** What its teleport and looked-at components keep. */
    internal val ender = Ender()

    /** Puts [stack] in its hand, or empties it, as an enderman carries a block, which it always drops. */
    internal fun carry(stack: ItemStack?, block: Int?) {
        mainhand = stack
        pickedUp[0] = stack != null
        carriedBlock = block
        gearChanged = true
        reshaped = true
    }

    /** The network ID of the block it carries, as those who see it are shown it: air's once it's put one down. */
    var carriedBlock: Int? = null
        private set

    /**
     * The flags its body and doings raise, as Basalt's `flags()` has them: walking, swimming and
     * flying by its navigation, gravity, collision, climbing and breathing by its components,
     * moving while a tick takes it anywhere, climbing a wall, tempted, and transforming.
     */
    private val bodyFlags: Set<Int> get() = buildSet {
        val path = traits.pathing
        var walks = false
        var swims = false
        var flies = false
        if (path.present) when (path.kind) {
            org.koremc.entity.NavKind.GENERIC -> { walks = path.canWalk; swims = path.canSwim }
            org.koremc.entity.NavKind.SWIM -> swims = true
            org.koremc.entity.NavKind.FLY, org.koremc.entity.NavKind.HOVER -> flies = true
            else -> walks = true
        }
        if (walks) add(CAN_WALK_FLAG)
        if (swims) add(CAN_SWIM_FLAG)
        if (flies || traits.canFly) add(CAN_FLY_FLAG)
        if (traits.gravity) add(HAS_GRAVITY_FLAG)
        if (traits.collision) add(HAS_COLLISION_FLAG)
        if (traits.canClimb) add(CAN_CLIMB_FLAG)
        if (traits.breathable.present) add(BREATHING_FLAG)
        if (moving) add(MOVING_FLAG)
        if (mover.wallClimbing) add(WALL_CLIMBING_FLAG)
        if (brain.tempted) add(TEMPTED_FLAG)
        if (brain.standing) add(STANDING_FLAG)
        if (mover.nav.swimming) add(SWIMMING_FLAG)
        addAll(brain.flags)
        if (traits.transformation != null) add(TRANSFORMING_FLAG)
    }

    /** It hid in a block, as a silverfish does, and is gone. */
    internal var hidden = false

    /** Whether its last tick took it anywhere, more than 0.001 squared, as BDS's moving flag has it. */
    private var moving = false
    private var markersShown: Set<Int> = emptySet()

    /** Whether it shows angry, as `minecraft:angry` has it at a target: an enderman's open mouth. */
    val angryShown get() = traits.angry != null && brain.target != null
    private var angryWasShown = false

    /** Whether it's left the ground since it was made, for a slime's jump state. */
    private var hopped = false
    private var jumpShown = 0
    /** A slime's jump state, as those who see it are shown it. */
    val slimeJump get() = if (!hopped) 0 else if (mover.onGround) 1 else 2

    /** Whether it touches water, standing in it or out in the rain under the open sky. */
    private var wet = false
    override val inContactWithWater get() = wet

    /** Its file's `minecraft:hurt_on_condition`: what hurts it each tick while it's so, as water does an enderman. Lava's its own. */
    private fun hurtOnCondition(world: FlatWorld, news: MutableList<MobNews>) {
        if (traits.hurtConditions.isEmpty()) return
        wet = mover.inWater || world.weather.raining &&
            world.mobTerrain.seesSky(kotlin.math.floor(position.x).toInt(), kotlin.math.floor(position.y + height).toInt(), kotlin.math.floor(position.z).toInt())
        for (condition in run.hurtConditions(probe())) {
            if (condition.cause == "lava") continue
            hurt(condition.damage, news, cause = condition.cause)
        }
    }

    /** Who its area attack last hurt, and the tick they may be hurt again. */
    private val areaHits = HashMap<Long, Long>()

    /**
     * `minecraft:area_attack`, after Basalt's port of the game's: each
     * player its filter takes, touching its box grown by the attack's reach,
     * is hurt, then not again until its cooldown is over, as by a slime.
     */
    private fun areaAttack(players: List<Seen>, news: MutableList<MobNews>) {
        val attack = traits.areaAttack ?: return
        areaHits.values.removeIf { it <= age }
        val half = width / 2 + attack.range
        for (seen in players) {
            if (!org.koremc.entity.targetable(seen) || seen.id in areaHits) continue
            val sh = seen.width / 2
            val touches = seen.feet[0] - sh < position.x + half && seen.feet[0] + sh > position.x - half &&
                seen.feet[2] - sh < position.z + half && seen.feet[2] + sh > position.z - half &&
                seen.feet[1] < position.y + height + attack.range && seen.feet[1] + seen.height > position.y - attack.range
            if (!touches || attack.filter?.let { passesWith(it, seen) } == false) continue
            if (attack.cooldown > 0) areaHits[seen.id] = age + attack.cooldown
            news += MobNews(this, hit = seen.id)
        }
    }

    /** Its potion held up as it starts drinking, and drunk, its hand emptied, as it's done. */
    private fun drinkTick(items: ItemStacks, news: MutableList<MobNews>) {
        drank?.let { potion ->
            drank = null
            drinking = null
            if (potion == MILK_DRINK) {
                // Milk clears every effect on it.
                effects.clear()
                news += MobNews(this, doing = MobDoing.DRINK_MILK)
            } else {
                takePotion(potion, 1.0, news)
                news += MobNews(this, doing = MobDoing.DRINK)
            }
        }
        if (!drinkShown) {
            drinkShown = true
            shownHand = drinking?.let { if (it == MILK_DRINK) items.of(MILK_BUCKET_ITEM, 1) else items.of(POTION_ITEM, 1, it) }
            gearChanged = true
            reshaped = true
        }
    }

    /** Lava hurts it and sets it burning, and fire sets it burning, which hurts it a point a second, unless it's in water. */
    private fun burn(world: FlatWorld, news: MutableList<MobNews>) {
        val around = world.surroundings(position, height, Vec3(position.x, position.y + height * EYES, position.z))
        val wasBurning = fireTicks > 0
        val resists = effects[Effect.FIRE_RESISTANCE] != null
        // One its file makes fire immune, as a strider or magma cube, neither burns nor catches fire.
        if (traits.fireImmune) {
            if (fireTicks > 0) {
                fireTicks = 0
                reshaped = true
            }
            return
        }
        if (around.lava) {
            if (world.rules.fireDamage && !resists) hurt(LAVA_DAMAGE, news, cause = "lava")
            fireTicks = maxOf(fireTicks, LAVA_BURN_TICKS)
        } else if (around.fire > 0) {
            fireTicks = maxOf(fireTicks, FIRE_BURN_TICKS)
        }
        if (around.water) fireTicks = 0
        if (fireTicks > 0) {
            if (fireTicks % BURN_EVERY == 0 && world.rules.fireDamage && !resists) hurt(1f, news, cause = "fire_tick")
            fireTicks--
        }
        if ((fireTicks > 0) != wasBurning) reshaped = true
    }

    /**
     * Hurts it by [damage], of the game's [cause]: in the grace after its
     * last hurt only by as much more as this is, if more. Hurt by a player,
     * [byPlayer], it drops its experience if it dies soon. Hurt by the
     * entity [attacker], it panics away from them, and anything else that
     * hurts it panics it too. Returns whether it was hurt.
     */
    internal fun hurt(damage: Float, news: MutableList<MobNews>, byPlayer: Boolean = false, attacker: Long? = null, cause: String = "entity_attack"): Boolean {
        if (dead || damage <= 0) return false
        if (traits.fireImmune && cause in FIRE_CAUSES) return false
        // A still guardian's spikes hurt whoever hits it close up, before it takes the hit.
        if (attacker != null && cause == "entity_attack" && isGuardian && !guardianMoving) news += MobNews(this, spiked = attacker)
        // A shulker's closed shell shrugs off what's shot at it.
        if (cause == "projectile" && shellClosed) return false
        // What it wears softens a blow, an arrow or a blast, as a player's does, and a closed shell is 20 points of armour.
        val shellArmour = if (shellClosed) SHELL_ARMOUR else 0
        val softened = if (cause in ARMOURED_CAUSES && (worn.any { it != null } || shellArmour > 0)) damageAfter(damage, DamageCause.MOB, worn.toList(), 0, extraArmour = shellArmour) else damage
        val fresh = sinceHurt >= MOB_GRACE
        val taken = if (fresh) softened else softened - lastDamage
        if (taken <= 0) return false
        if (fresh) {
            sinceHurt = 0
            lastDamage = softened
        } else {
            lastDamage = softened
        }
        if (byPlayer) hitByPlayerAt = age
        brain.hurtAt = now
        brain.hurtCause = cause
        brain.hurtAmount = taken
        if (attacker != null) brain.hurtBy = attacker to now
        // A llama hurt by someone is angry, and spits at them, as the game's llama is.
        if (attacker != null && llama) runEvent(LLAMA_ANGRY)
        health = maxOf(0f, health - taken)
        // A shulker below half its health goes elsewhere one hurt in four.
        if (shell != null && health > 0f && health < maxHealth / 2 && Random.nextInt(SHELL_HURT_TELEPORT) == 0) shellAway = true
        // Hurt by an entity, a squid squirts its ink, as BDS's.
        if (attacker != null && squidSwim != null) {
            news += MobNews(this, sound = if (kind == MobKind.GLOW_SQUID) "glow_squid.ink_squirt" else "squid.ink_squirt", doing = MobDoing.SQUID_INK)
        }
        if (health <= 0f) {
            dying = 0
            news += MobNews(this, sound = DEATH, doing = MobDoing.DIED)
        } else {
            news += MobNews(this, sound = HURT_SOUND, doing = MobDoing.HURT)
        }
        return true
    }

    /** Whether it's still in the grace after its last hurt, when a hit doesn't knock it back. */
    val inGrace get() = sinceHurt < MOB_GRACE

    /** Ends the grace after its last hurt, as a guardian's magic beam goes past it. */
    internal fun endGrace() {
        sinceHurt = MOB_GRACE
        lastDamage = 0f
    }

    val isGuardian get() = kind == MobKind.GUARDIAN || kind == MobKind.ELDER_GUARDIAN

    /** Whether a guardian's on its way somewhere, which keeps its spikes in. */
    internal var guardianMoving = false
        private set

    /** Whether a guardian out of water fell onto a block, which it flops off. */
    private var flopped = false

    /**
     * What the game's Guardian adds each tick: its spikes in while it's on
     * its way somewhere; with a target, its body turned to where its head
     * looks; out of water, flopping about the ground with none; and an
     * elder's curse on the players near every five seconds.
     */
    private fun guardianTick(world: FlatWorld, random: Random, news: MutableList<MobNews>) {
        val moving = mover.controls.wanted != null
        if (moving != guardianMoving) {
            guardianMoving = moving
            reshaped = true
        }
        if (brain.target != null) mover.yaw = mover.headYaw
        if (!mover.inWater) {
            val rising = mover.velocity[1]
            if (rising > 0f && flopped) news += MobNews(this, sound = "flop")
            flopped = rising < 0f && world.collisionAt(BlockPos(floor(position.x).toInt(), floor(position.y).toInt() - 1, floor(position.z).toInt())).isNotEmpty()
            if (brain.target == null && mover.onGround) {
                mover.velocity[1] += GUARDIAN_JUMP * FLOP_UP
                mover.velocity[0] += (random.nextFloat() * 2f - 1f) * FLOP_SIDE
                mover.velocity[2] += (random.nextFloat() * 2f - 1f) * FLOP_SIDE
                mover.yaw = random.nextFloat() * 360f
                mover.onGround = false
            }
        }
        if (kind == MobKind.ELDER_GUARDIAN && Math.floorMod(age + id, CURSE_EVERY.toLong()) == 0L) news += MobNews(this, curse = true)
    }

    /**
     * Lightning reaching it, as the game's bolt does: its damage sensor
     * weighs the hit first, with the bolt as the other, firing the event of
     * the trigger that applies, which turns a mooshroom brown or back red,
     * and its sound. Unless that stops the damage, the bolt hurts it and sets
     * it burning.
     */
    internal fun struckByLightning(news: MutableList<MobNews>) {
        if (dead) return
        val probe = Probe(this, probeWorld, Other.Family(LIGHTNING_FAMILY), "entity_attack" to (LIGHTNING_HURT >= health))
        val trigger = traits.damageSensor.firstOrNull { (it.cause == null || it.cause == "entity_attack") && it.filters?.eval(probe) != false }
        if (trigger != null) {
            trigger.onDamage?.let { run.runTrigger(it.copy(filters = null), probe) }
            takeUpTraits()
            trigger.sound?.let { news += MobNews(this, sound = it) }
            if (trigger.deals != Deals.YES) return
        }
        setOnFire(LIGHTNING_BURNS)
        hurt(LIGHTNING_HURT, news, cause = "lightning")
    }

    /** Whether a player hit it lately enough for its death to be theirs. */
    internal val killedByPlayer get() = age - hitByPlayerAt <= PLAYER_KILL_TICKS

    /** Sets it moving at [velocity], nothing of its fall kept, as a fishing rod reeling it in does. */
    fun pull(velocity: Vec3) {
        val v = mover.velocity
        v[0] = velocity.x
        v[1] = velocity.y
        v[2] = velocity.z
        mover.onGround = false
    }

    /** Knocks it back away from [from], the further by [extra], as a hit does. */
    fun knockBack(from: Vec3, extra: Float = 0f) {
        var dx = (position.x - from.x).toDouble()
        var dz = (position.z - from.z).toDouble()
        val distance = sqrt(dx * dx + dz * dz)
        if (distance < 1e-4) {
            dx = Random.nextDouble(-1.0, 1.0)
            dz = Random.nextDouble(-1.0, 1.0)
        }
        val across = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-4)
        val strength = MOB_KNOCKBACK + extra
        val v = mover.velocity
        v[0] = (v[0] / 2 + dx / across * strength).toFloat()
        v[1] = minOf(MOB_KNOCKBACK, v[1] / 2 + MOB_KNOCKBACK)
        v[2] = (v[2] / 2 + dz / across * strength).toFloat()
        mover.onGround = false
    }

    /**
     * Knocks it back from [from], where whoever hit it stood, as a melee hit
     * does, the classic way: away from there and up by [push], whatever it
     * was doing, less its knockback resistance.
     */
    fun pushed(from: Vec3, push: HitPush) {
        var dx = position.x - from.x
        var dz = position.z - from.z
        val across = sqrt(dx * dx + dz * dz)
        if (across > 0f) {
            dx /= across
            dz /= across
        }
        val kept = (1f - traits.knockbackResistance).coerceAtLeast(0f)
        val v = mover.velocity
        v[0] = dx * push.force * kept
        v[1] = push.lift * kept
        v[2] = dz * push.force * kept
        mover.onGround = false
    }

    /** Sets it moving at [velocity], as it was saved. */
    internal fun knockedTo(velocity: Vec3) {
        mover.velocity[0] = velocity.x
        mover.velocity[1] = velocity.y
        mover.velocity[2] = velocity.z
    }

    /** Sets it burning for [ticks], unless it burns longer already. */
    fun setOnFire(ticks: Int) {
        if (ticks > fireTicks) {
            if (fireTicks == 0) reshaped = true
            fireTicks = ticks
        }
    }

    /** What happened to it between ticks, as a command killing it, for those around to see next tick. */
    private val queued = mutableListOf<MobNews>()

    /** Kills it outright, as `/kill` does, which those around see next tick. */
    fun kill() {
        if (dead) return
        health = 0f
        dying = 0
        queued += MobNews(this, sound = DEATH, doing = MobDoing.DIED)
    }

    /** Puts it [at] a point, stopped, as a command does. */
    /** It sits in its seat at [at], still, as its mount's ground holds it. */
    internal fun sitAt(at: FloatArray, ground: Boolean) {
        if (at.indices.any { mover.position[it] != at[it] }) moved = true
        at.copyInto(mover.position)
        mover.velocity.fill(0f)
        mover.onGround = ground
        fallDistance = 0f
    }

    override fun teleport(to: FloatArray) = teleport(Vec3(to[0], to[1], to[2]))

    override val onLead get() = leashHolder != null
    override val idle get() = lonely

    /** Turns it, head and body, to [yaw] and [pitch]. */
    internal fun face(yaw: Float, pitch: Float) {
        mover.yaw = yaw
        mover.headYaw = yaw
        mover.bodyYaw = yaw
        mover.pitch = pitch
        moved = true
    }

    /**
     * `minecraft:block_sensor` hearing [block] broken at [at] by [breaker]:
     * one within its radius, the breaker passing one of its sources, runs
     * the events of the lists the block is in.
     */
    internal fun heardBreak(at: Vec3, breaker: Seen?, block: String) {
        val sensor = traits.blockSensor ?: return
        val b = mover.bounds()
        val d2 = (0..2).sumOf { val m = (b[it] + b[it + 3]) * 0.5f - floatArrayOf(at.x, at.y, at.z)[it]; (m * m).toDouble() }
        if (d2 > sensor.radius * sensor.radius) return
        val other = breaker?.let(::otherOf) ?: Other.Nobody
        val heard = sensor.sources.isEmpty() || sensor.sources.any { it.eval(Probe(this, probeWorld, other)) }
        if (!heard) return
        for ((blocks, trigger) in sensor.onBreak) if (block in blocks) runTrigger(trigger, other)
    }

    /** A flag property of its file, false when it has none. */
    fun boolProperty(name: String) = (run.state.property(run.definition, name) as? PropValue.Number)?.let { it.value != 0f } == true

    fun teleport(at: Vec3) {
        mover.teleport(at.x, at.y, at.z)
        mover.stopNav()
        snapped = true
        moved = true
    }

    /** The player who last fed it into love, by UUID, whom a baby with `minecraft:trust` trusts. */
    internal var loveCause: String? = null

    /** Falls in love, for [LOVE_TICKS], as fed, by [by] if a player fed it. */
    internal fun fallInLove(by: String? = null) {
        inLove = LOVE_TICKS
        reshaped = true
        if (by != null) loveCause = by
    }

    /**
     * Feeds a baby [item], which grows it the share of the way up its file's
     * `feed_items` give it, as a hay bale grows a foal far more than wheat;
     * a tenth without one.
     */
    internal fun feedBaby(item: String? = null) {
        val ageable = traits.ageable
        val share = ageable?.feedItems?.indexOf(item)?.takeIf { it >= 0 }?.let { ageable.feedGrowth.getOrNull(it) }
        growingFor -= share?.let { (it * GROW_UP_TICKS).toInt() } ?: FED_GROWTH
        if (growingFor <= 0) growUp()
    }

    private fun growUp() {
        val growUp = traits.ageable?.growUp
        baby = false
        growingFor = 0
        reshaped = true
        if (growUp != null) runTrigger(growUp) else runEvent("minecraft:ageable_grow_up")
    }

    /** The mob tick its next interaction may come on, by its file's cooldown. */
    private var interactReady = 0L

    /** Whether its file's interactions are cooling down. */
    internal val interactCooling get() = now < interactReady

    /** Whether something hurt it in the last [ticks]. */
    internal fun hurtWithin(ticks: Int) = brain.hurtAt?.let { now - it < ticks } ?: false

    /** A player used something on it by its file, which it won't take again for [cooldown] ticks. */
    internal fun interacted(cooldown: Int) {
        interactReady = now + maxOf(0, cooldown)
    }

    /**
     * What an interaction changed of it shows: a sheep sheared by its
     * file's event is sheared, and what's seen of it is sent.
     */
    internal fun afterInteraction() {
        if (kind == MobKind.SHEEP) sheared = definition.groups.indexOfFirst { it.first == "minecraft:sheep_sheared" }.let { i -> i >= 0 && run.state.groups.lastOrNull { it.first == i }?.second == true }
        reshaped = true
    }

    /** Shears its wool, as shears do a grown sheep. */
    internal fun shear() {
        sheared = true
        reshaped = true
        runEvent("minecraft:on_sheared")
    }

    /** Eats the grass under it, as a sheep does, which grows its wool back. */
    internal fun ateGrass() {
        runEvent("minecraft:on_eat_block")
        if (sheared) {
            sheared = false
            reshaped = true
        }
        if (baby) feedBaby()
    }

    /** Puts back what it was doing as it was saved: its health, how long until a baby grows up, its wool, its love and its fire. */
    internal fun restore(health: Float, growingFor: Int, sheared: Boolean, inLove: Int, breedCooldown: Int, fireTicks: Int) {
        this.health = health.coerceIn(0f, maxHealth).takeIf { it > 0 } ?: maxHealth
        if (baby) this.growingFor = growingFor.coerceIn(1, GROW_UP_TICKS)
        if (sheared && !this.sheared) shear()
        this.inLove = inLove.coerceAtLeast(0)
        this.breedCooldown = breedCooldown.coerceAtLeast(0)
        this.fireTicks = fireTicks.coerceAtLeast(0)
    }

    /** Lets the next tick go by without telling anyone it moved or changed. */
    /** Who it's after, as those who see it were last shown. */
    internal var shownTarget: Long? = null

    /** Its health as those who see it were last shown, so a hurt or a heal shows, as an iron golem's cracks. */
    private var shownHealth = Float.NaN

    /** Whether its health changed since it was last shown. */
    internal val healthChanged get() = health != shownHealth

    internal fun shown() {
        shownHealth = health
        moved = false
        snapped = false
        reshaped = false
        armourChanged = false
        gearChanged = false
    }

    // Last, once every property has its start: what its file gives it to begin with.
    init {
        seatsFromTraits()
        drawAttributes(random)
        inventory = arrayOfNulls(inventorySize())
    }

    companion object {
        /** How high up a mob its eyes are, as a share of its height. */
        private const val EYES = 0.85f

        /**
         * A body of [kind] with no file of its own, for a world made without
         * the game's entity files: it falls and is pushed about, but has no
         * goals.
         */
        fun plainDefinition(kind: MobKind): EntityDefinition = plain.getOrPut(kind) {
            val file = """{"format_version":"1.21.0","minecraft:entity":{"description":{"identifier":"${kind.entity}"},"components":{""" +
                """"minecraft:physics":{},"minecraft:collision_box":{"width":${kind.width},"height":${kind.height}},"minecraft:health":{"value":${kind.maxHealth}},""" +
                """"minecraft:movement":{"value":0.25}},"component_groups":{"baby":{"minecraft:is_baby":{},"minecraft:scale":{"value":0.5}}},""" +
                """"events":{"${EntityDefinition.BORN}":{"add":{"component_groups":["baby"]}},"minecraft:ageable_grow_up":{"remove":{"component_groups":["baby"]}}}}}"""
            EntityDefinitions.parse(kind.entity, file).getOrThrow()
        }

        private val plain = java.util.concurrent.ConcurrentHashMap<MobKind, EntityDefinition>()
    }
}

/** The sounds a mob makes, by the names the game gives them for each kind. */
const val AMBIENT = "ambient"
const val HURT_SOUND = "hurt"
const val DEATH = "death"
const val PLOP = "plop"
const val MILK = "milk"
const val SHEAR = "shear"

/** The egg a chicken of each climate lays, by its place in [CLIMATE_VARIANTS]. */
private val CLIMATE_EGGS = listOf("minecraft:egg", "minecraft:brown_egg", "minecraft:blue_egg")

/**
 * A new mob of [kind] at [position], facing [yaw], as one appears in the
 * world: of the world's climate, or the [variant] given, by its place in
 * [CLIMATE_VARIANTS], if its kind comes in one, speaking in one of its
 * voices, and a sheep in its climate's colours, a [baby] or grown.
 */
fun FlatWorld.spawnMob(
    kind: MobKind, position: Vec3, yaw: Float = 0f, baby: Boolean = false, random: Random = Random.Default, variant: Int = climate.farmAnimals,
    spawnEvent: String? = null,
    /** The owner a tame parent's baby is born tame to. */
    tamedBy: Long? = null,
    /** A bred baby's parents' genes, which it crosses in place of drawing its own. */
    parentGenes: Pair<List<IntArray>, List<IntArray>>? = null,
): Mob {
    val colour = if (kind == MobKind.SHEEP && !baby) weighted(SHEEP_COLOURS[variant], random) else WHITE
    val voice = if (kind.voices.isEmpty()) 0 else random.nextInt(kind.voices.size)
    val mob = addMob(Mob(newEntityId(), kind, position, yaw, if (kind.climate) variant else 0, voice, baby, colour, mobDefinition(kind), random, itemTags, spawnEvent, tamedBy, climate.temperature))
    // A goat's horns: none on a baby, both on a grown one, or now and then one.
    if (kind == MobKind.GOAT) mob.horns = if (mob.baby) 0 else if (random.nextInt(ONE_HORN_ODDS) == 0) 1 else GOAT_HORNS
    mob.startGenes(random, parentGenes)
    addRiders(mob, random)
    return mob
}

/** One goat in ten grows only one horn. */
private const val ONE_HORN_ODDS = 10

private fun weighted(choices: List<Pair<Int, Int>>, random: Random): Int {
    var roll = random.nextInt(choices.sumOf { it.second })
    for ((choice, weight) in choices) {
        roll -= weight
        if (roll < 0) return choice
    }
    return choices.first().first
}

/** The game's file for [kind], or a plain body without one, for a world made without the game's entity files. */
internal fun FlatWorld.mobDefinition(kind: MobKind): EntityDefinition = entities[kind.entity] ?: Mob.plainDefinition(kind)

/**
 * Moves every mob along a tick, their minds seeing [players], and all
 * they do over time: those that died lie a moment, then drop what they
 * drop and are gone, those in love that came together breed, and sheep
 * eat grass. Returns what those around should see and hear.
 */
fun FlatWorld.tickMobs(items: ItemStacks, random: Random = Random.Default, seen: List<Seen> = emptyList()): List<MobNews> {
    val news = mutableListOf<MobNews>()
    // The players, with the parrots on their shoulders counted.
    val players = if (shoulders.isEmpty()) seen else seen.map { p -> shoulders[p.id]?.let { p.copy(shoulders = it.riders.size) } ?: p }
    tickLeads(players, Minds(mobTerrain, mobFinder, GoalWorld(players), random), items, random)
    val darkness = skyDarkening()
    flockTick(random)
    val minds = Minds(mobTerrain, mobFinder, GoalWorld(players, mobs.map { it.kin() }, ++mobTicks, skyDarkness = darkness, mobGriefing = rules.mobGriefing, thundering = weather.thundering, raining = weather.raining, peaceful = difficulty == Difficulty.PEACEFUL), random)
    val day = (time % DAY_TICKS) !in NIGHT
    val others: (Long) -> Mob? = ::mobWith
    for (mob in mobs.toList()) {
        mob.others = others
        // Its owner, by the UUID it's saved by, and where they stand while they're here.
        mob.ownerUuid?.let { uuid -> players.firstOrNull { it.uuid == uuid }?.let { mob.owner = it.id } }
        mob.ownerAt = mob.owner?.let { id -> players.firstOrNull { it.id == id } }?.let { Vec3(it.feet[0], it.feet[1], it.feet[2]) }
        mob.sense(difficulty.ordinal, day, climate.temperature, dimension, (time % DAY_TICKS).toInt())
        mob.senseNearest(players)
        if (!mob.geared) gear(mob, items, random)
        // Its roll to pick up loot, once: the regional difficulty's special multiplier times 0.55. Only a mob that picks up
        // loot by chance rolls, so the others draw on chance as they did.
        if (!mob.picksUpRolled && mob.traits.behaviors.any { it.name == "pickup_items" }) {
            mob.picksUpLoot = org.koremc.entity.regional(difficulty.ordinal, time) * PICKUP_LOOT_CHANCE > random.nextFloat()
            mob.picksUpRolled = true
        }
        // Peaceful takes monsters away at once, however they came: a hoglin turned zoglin, or one there before.
        if (difficulty == Difficulty.PEACEFUL && "monster" in mob.traits.families && !mob.dead) {
            removeMob(mob.id)
            continue
        }
        if (despawned(mob, players, random)) {
            removeMob(mob.id)
            // remove_child_entities takes those on its leads with it, as a wandering trader its llamas.
            if (mob.traits.despawn?.removeChildren == true) leashedTo(mob.id).forEach { removeMob(it.id) }
            continue
        }
        // Just dead: what fought it thanks its killer, as an axolotl does.
        if (mob.dying == 0) {
            combatRegeneration(mob, news)
            celebrateKill(mob, random)
        }
        countGroup(mob)
        celebrateTick(mob, random, news)
        if (mob.traits.tradeTable != null || mob.trading.offers != null) tradeTick(mob, items, random)
        // A dweller checks in with its village every few seconds.
        mob.traits.dweller?.let { config -> if (mob.dwelling.due(config, random)) villages.dwellerTick(mob, mobTicks) }
        val acts = mob.tick(this, items, minds, news)
        if (acts == null) {
            // A lead on one that dies drops where it was held: at the knot, if it was tied.
            if (mob.dead && mob.leashHolder != null) dropLead(mob.leashHolder?.let { knots[it] }?.let(::knotAt) ?: mob.position, items, random)
            if (mob.dead) dropLoot(mob, items, random)
            if (mob.dead) splitSlime(mob, random)
            removeMob(mob.id)
            continue
        }
        for (act in acts) carryOut(mob, act, news, random, items, players)
        chargeTick(mob, players, news)
        seatMobRiders(mob)
        leaveTrail(mob, news)
        // A silverfish that hid in a block is gone into it.
        if (mob.hidden) {
            removeMob(mob.id)
            continue
        }
        val into = mob.transformation
        if (into != null && !mob.dead && (mob.transformLeft ?: 1) <= 0) transform(mob, random)?.let { made ->
            into.sounds.forEach { news += MobNews(made, sound = it) }
        }
    }
    keepMobRiders()
    keepShoulders(players)
    tickHives(items, random, news)
    tickVillages(random, news)
    return news
}

/** The size groups a slime's file gives it by its size. */
private fun slimeSize(size: Int) = when {
    size <= 1 -> "spawn_small"
    size == 2 -> "spawn_medium"
    else -> "spawn_large"
}

/**
 * A slime or magma cube of size 2 or more that died leaving two to four of half its
 * size, as the game's does, after Basalt's port: at the middle of the
 * block it died at, facing its way, whole, and as persistent as it was.
 */
private fun FlatWorld.splitSlime(mob: Mob, random: Random) {
    if (mob.kind != MobKind.SLIME && mob.kind != MobKind.MAGMA_CUBE) return
    val size = mob.traits.variant ?: return
    if (size < 2) return
    val at = Vec3(kotlin.math.floor(mob.position.x) + 0.5f, kotlin.math.floor(mob.position.y), kotlin.math.floor(mob.position.z) + 0.5f)
    repeat(2 + random.nextInt(3)) {
        val child = spawnMob(mob.kind, at, mob.yaw, random = random)
        child.runEvent(slimeSize(size / 2))
        child.health = child.maxHealth
        child.despawns = mob.despawns
    }
}

/** [mob] eating from the crop at [at], with mobGriefing on: it grows back a stage, as a rabbit eats carrots. */
private fun FlatWorld.raid(mob: Mob, at: BlockPos, news: MutableList<MobNews>) {
    if (!rules.mobGriefing) return
    val crop = stateAt(at) ?: return
    val growth = (crop.properties["growth"] as? Number)?.toInt() ?: return
    val eaten = blocks.find(crop.name, crop.properties + ("growth" to maxOf(growth, 1) - 1)) ?: return
    this[at] = eaten
    news += MobNews(mob, changed = at)
}

/** A share is at most a third of what a mob keeps, and is thrown this hard, this much upwards, not to be picked up for half a second. */
private const val SHARE_THIRD = 0.33333334f
private const val SHARE_FORCE = 0.2f
private const val SHARE_UP = 1.5f
private const val SHARE_PICKUP_DELAY = 10

/** What a mob crafts its shares into, and how many of what it has each takes: three wheat a loaf of bread. */
private val CRAFTED_SHARES = mapOf("minecraft:bread" to 3)

/** The annotation that has a mob open the doors on its way. */
private const val OPEN_DOOR = "minecraft:annotation.open_door"

/** What a villager breeds with: three bread, or twelve carrots, potatoes or beetroots. */
private fun breedNeed(item: String) = when (item) {
    "minecraft:bread" -> 3
    "minecraft:carrot", "minecraft:potato", "minecraft:beetroot" -> 12
    else -> null
}

/**
 * The villages' part of the world's tick: each village, its scan, claims
 * and losses, then the events those run on their villagers, and the
 * particles and sounds they show.
 */
private fun FlatWorld.tickVillages(random: Random, news: MutableList<MobNews>) {
    villages.tick(this, mobTicks, random)
    for ((id, event) in villages.events) mobWith(id)?.runEvent(event)
    villages.events.clear()
    val anyone = mobs.firstOrNull()
    for ((particle, at) in villages.particles) anyone?.let { news += MobNews(it, event = Triple(PARTICLE_EVENT, at, particle)) }
    villages.particles.clear()
    for (id in villages.sounds) mobWith(id)?.let { news += MobNews(it, sound = "haggle.no") }
    villages.sounds.clear()
}

/** Regeneration I for 200 ticks, a trader's reward for going up a level. */
private const val LEVEL_UP_REGENERATION = 200

/**
 * [mob]'s trade component's part of its tick: its offers kept in step
 * with its table, made from the world's tables with its own filters, and
 * the Regeneration it gets a little after going up a level.
 */
internal fun FlatWorld.tradeTick(mob: Mob, items: ItemStacks, random: Random) {
    mob.trading.tick(mob.traits.tradeTable, mob.traits.hasComponent("minecraft:trade_resupply")) { path ->
        trades[path]?.let { table -> Offers.generate(path, table, items, enchantments, random) { mob.passesAlone(it) } }
    }
    if (mob.trading.takeReward()) {
        mob.effects.give(EffectLevel(Effect.REGENERATION), LEVEL_UP_REGENERATION)
        mob.reshaped = true
    }
    if (mob.tradeChanged()) mob.reshaped = true
}

/**
 * CombatRegenerationComponent's part for players: when a player kills what
 * a mob with it was fighting, as an axolotl, they get its Regeneration.
 */
private fun FlatWorld.combatRegeneration(dead: Mob, news: MutableList<MobNews>) {
    val killer = dead.lastHurtBy?.takeIf { dead.killedByPlayer } ?: return
    for (helper in mobs) {
        val ticks = helper.traits.combatRegeneration ?: continue
        if (helper.brain.target == dead.id && !helper.dead) news += MobNews(helper, regenerates = killer to ticks)
    }
}

/** Level events for a turtle egg cracking under a stomping mob, and breaking. */
private const val EGG_CRACK_EVENT = 2018
private const val EGG_DESTROY_EVENT = 2019

/** [mob] stomping on the turtle egg at [act]'s block: a thud on the beat, cracks, and at last it breaks. */
private fun FlatWorld.stompEgg(mob: Mob, act: GoalAct.StompEgg, news: MutableList<MobNews>) {
    if (!rules.mobGriefing) return
    val at = BlockPos(act.x, act.y, act.z)
    val egg = stateAt(at)?.takeIf { it.name == "minecraft:turtle_egg" } ?: return
    val point = Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat())
    if (act.crack) news += MobNews(mob, event = Triple(EGG_CRACK_EVENT, point, egg.networkId))
    if (act.beat) news += MobNews(mob, sound = "block.turtle_egg.attack")
    if (act.broken) {
        this[at] = blocks.defaultOf("minecraft:air") ?: return
        news += MobNews(mob, changed = at, sound = "block.turtle_egg.break", event = Triple(EGG_DESTROY_EVENT, point, egg.networkId))
    }
}

/**
 * [mob] becoming what its file's `minecraft:transformation` says, as a
 * sheared mooshroom becomes a cow: the new one stands where it stood,
 * facing its way, as hurt as it was, a baby if it was, and it's gone.
 * Its file's `minecraft:entity_transformed` asks after the old one, as a
 * cured zombie villager's farmer stays a farmer; `drop_equipment` throws
 * out what it held and wore, `keep_level` keeps its trade level, and its
 * curing discounts go along. A zombie villager cured gives its discounts.
 */
fun FlatWorld.transform(mob: Mob, random: Random = Random.Default): Mob? {
    val into = mob.transformation ?: return null
    val identifier = into.into.substringBefore('<')
    val kind = MobKind.of(identifier) ?: return null
    val definition = mobDefinition(kind)
    val named = into.into.substringAfter('<', "").removeSuffix(">").takeIf { it.isNotEmpty() }
    val transformed = EntityDefinition.TRANSFORMED.takeIf { named == null && definition.event(it) != null }
    removeMob(mob.id)
    if (into.dropEquipment) {
        listOfNotNull(mob.dropHeld(), *mob.worn).forEach { dropFrom(mob, it, random) }
        mob.worn.fill(null)
    }
    val made = addMob(Mob(newEntityId(), kind, mob.position, mob.yaw, mob.climate, mob.voice, mob.baby, mob.colour, definition, spawnEvent = transformed, spawnOther = Other.Entity(mob, mob.id)))
    named?.let(made::runEvent)
    made.health = minOf(made.maxHealth, mob.health)
    made.despawns = mob.despawns
    made.nameTag = mob.nameTag
    if (into.preserveEquipment) made.restoreGear(mob.mainhand, mob.worn.toList())
    if (into.keepLevel) {
        made.trading.tier = mob.trading.tier
        made.trading.maxTier = mob.trading.maxTier
        made.trading.experience = mob.trading.experience
    }
    mob.trading.cured.copyInto(made.trading.cured)
    if (mob.kind == MobKind.ZOMBIE_VILLAGER) cureDiscounts(made)
    return made
}

/**
 * A `spawn_entity` entry's mobs coming: its sound, then its count of
 * them by its method and event, a born one in the middle of the mob's
 * block, a summoned one facing nowhere in particular, else at the mob
 * with its turn, each on the mob's lead with `should_leash`.
 */
private fun FlatWorld.bring(mob: Mob, entry: org.koremc.entity.SpawnEntity, random: Random, news: MutableList<MobNews>) {
    val name = entry.entity ?: return
    val kind = MobKind.of(if (':' in name) name else "minecraft:$name") ?: return
    if (entry.sound.isNotEmpty()) news += MobNews(mob, sound = entry.sound)
    val p = mob.position
    val at = if (entry.method == "born") Vec3(floor(p.x) + 0.5f, floor(p.y), floor(p.z) + 0.5f) else p
    val yaw = if (entry.method == "summoned") 0f else mob.yaw
    repeat(entry.count) {
        val child = spawnMob(kind, at, yaw, baby = entry.event == EntityDefinition.BORN, random = random, spawnEvent = entry.event)
        if (entry.shouldLeash && child.traits.leashable != null) child.leashHolder = mob.id
    }
}

/**
 * A zombie villager turned villager: it takes its cure's discount, and
 * every villager within 16 blocks along each axis of it, itself too, the
 * nearby one.
 */
private fun FlatWorld.cureDiscounts(cured: Mob) {
    cured.traits.tradeTable?.let {
        cured.trading.takeCure(it)
        cured.trading.takeNearbyCure(it)
    }
    val at = cured.position
    for (mob in mobs) {
        if (mob.kind != MobKind.VILLAGER || abs(mob.position.x - at.x) > CURE_NEARBY || abs(mob.position.y - at.y) > CURE_NEARBY || abs(mob.position.z - at.z) > CURE_NEARBY) continue
        if (mob === cured) continue
        mob.traits.tradeTable?.let(mob.trading::takeNearbyCure)
    }
}

/** How far, along each axis, villagers hear of a cure. */
private const val CURE_NEARBY = 16f

/** What [mob]'s goals did: breeding with a mate, eating the block under it, or a sound. */
private fun FlatWorld.carryOut(mob: Mob, act: GoalAct, news: MutableList<MobNews>, random: Random, items: ItemStacks, players: List<Seen>) {
    when (act) {
        is GoalAct.Breed -> mobWith(act.partner)?.let { breed(mob, it, news, random) }
        is GoalAct.VillagerBaby -> mobWith(act.partner)?.takeIf { !it.dead }?.let {
            val baby = spawnMob(mob.kind, mob.position, random.nextFloat() * 360f, baby = true, random = random, spawnEvent = "minecraft:entity_born")
            news += MobNews(baby, doing = MobDoing.HEARTS)
        }
        is GoalAct.Compost -> {
            val slot = act.slot
            val stack = slot?.let { mob.inventory.getOrNull(it) }
            val (emptied, used) = villagerComposts(BlockPos(act.x, act.y, act.z), act.empty, stack, act.count, mob.position, items, random)
            if (stack != null && used > 0) mob.inventory[slot] = stack.copy(count = stack.count - used).takeIf { it.count > 0 }
            if (emptied || used > 0) news += MobNews(mob, changed = BlockPos(act.x, act.y, act.z))
            else if (act.sound.isNotEmpty()) news += MobNews(mob, sound = act.sound)
        }
        GoalAct.EatGrass -> news += MobNews(mob, doing = MobDoing.EAT_GRASS)
        is GoalAct.Eat -> {
            val at = BlockPos(act.x, act.y, act.z)
            if (rules.mobGriefing) {
                val replacement = blocks.defaultOf(act.replace) ?: return
                this[at] = replacement
                news += MobNews(mob, changed = at)
            }
            mob.ateGrass()
        }
        is GoalAct.Sound -> news += MobNews(mob, sound = act.name)
        is GoalAct.Particle -> news += MobNews(mob, particle = act.name)
        GoalAct.JoinFlock -> joinFlock(mob)
        // It swings, sounds its attack and hits.
        is GoalAct.Hide -> if (rules.mobGriefing) {
            val at = BlockPos(act.x, act.y, act.z)
            val infested = blocks.defaultOf(act.infested)
            if (infested != null) {
                this[at] = infested
                mob.hidden = true
                news += MobNews(mob, doing = MobDoing.MERGE, changed = at)
            }
        }
        is GoalAct.WakeFriends -> wakeSilverfish(mob, BlockPos(act.x, act.y, act.z), random, news)
        is GoalAct.GrowCrop -> beeGrowsCrop(mob, BlockPos(act.x, act.y, act.z), items, random, news)
        is GoalAct.BlockEvent -> beeToHive(mob, BlockPos(act.x, act.y, act.z), act.event, news)
        is GoalAct.Ride -> mobWith(act.vehicle)?.let { rideMob(it, mob, news) } ?: players.firstOrNull { it.id == act.vehicle }?.let { shoulderMount(it, mob) }
        is GoalAct.SpringTrap -> if (!mob.hidden) springTrap(mob, act.player, items, random, news)
        GoalAct.Vanish -> mob.hidden = true
        is GoalAct.GuardianBeam -> {
            val magic = act.magic + (if (difficulty == org.koremc.protocol.Difficulty.HARD) act.hardExtra else 0) + act.elderExtra
            news += MobNews(mob, hit = act.target, magic = magic.toFloat())
        }
        is GoalAct.ActorEvent -> news += MobNews(mob, actorEvent = act.event)
        is GoalAct.Melee -> {
            mob.attackedAt = mobTicks
            if (act.boxed) mob.restartAngry(random)
            news += MobNews(mob, sound = ATTACK, doing = MobDoing.SWING, hit = act.target)
        }
        is GoalAct.Shoot -> mobShoot(mob, act.at, act.target, items, random, players, news, act.def)
        is GoalAct.Admire -> mob.admire(act.on)
        GoalAct.Barter -> barter(mob, players, items, random)
        is GoalAct.LoadCrossbow -> mob.loadCrossbow(act.ammo)
        is GoalAct.LevelSound -> news += MobNews(mob, blockSound = Triple(mob.position.toBlockPos(), act.name, -1))
        is GoalAct.Event -> mob.runEvent(act.name)
        is GoalAct.Raid -> raid(mob, BlockPos(act.x, act.y, act.z), news)
        is GoalAct.StompEgg -> stompEgg(mob, act, news)
        is GoalAct.HoldShare -> mob.holdShare(act.offer, items)
        GoalAct.StowHeld -> mob.stowHeld()
        is GoalAct.ThrowHeld -> mob.dropHeld()?.let { stack ->
            val from = mob.mover.eye()
            val d = FloatArray(3) { act.toward[it] - from[it] }
            val length = maxOf(kotlin.math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), 1e-4f)
            spawnItem(stack, Vec3(from[0], from[1], from[2]), Vec3(d[0] / length * SHARE_FORCE, d[1] / length * SHARE_FORCE * SHARE_UP, d[2] / length * SHARE_FORCE), pickupDelay = SHARE_PICKUP_DELAY)
        }
        is GoalAct.Harvest -> if (rules.mobGriefing) farmerHarvests(mob, BlockPos(act.x, act.y, act.z), news)
        is GoalAct.Plant -> farmerPlants(mob, BlockPos(act.x, act.y, act.z), act.slot, news)
        is GoalAct.Fertilize -> farmerFertilizes(mob, BlockPos(act.x, act.y, act.z), act.slot, items, random, news)
        is GoalAct.Bring -> mob.traits.spawnEntity.getOrNull(act.entry)?.let { bring(mob, it, random, news) }
        is GoalAct.ToggleDoor -> {
            val at = BlockPos(act.x, act.y, act.z)
            toggleDoor(at)?.let { used ->
                used.changed.forEach { news += MobNews(mob, changed = it) }
                used.sound?.let { news += MobNews(mob, blockSound = Triple(at, it, used.soundData)) }
            }
        }
        is GoalAct.TakeBlock -> takeBlock(mob, BlockPos(act.x, act.y, act.z), items, news)
        is GoalAct.PlaceBlock -> placeBlock(mob, BlockPos(act.x, act.y, act.z), news)
        is GoalAct.Pull -> mobWith(act.target)?.mover?.velocity?.let { act.velocity.copyInto(it) }
        is GoalAct.EatPrey -> eatPrey(mob, act, items, random)
        is GoalAct.LayEgg -> layEgg(mob, BlockPos(act.x, act.y, act.z), act.block, act.count, news)
        is GoalAct.Effect -> EFFECT_KINDS.find { it.id == act.id }?.let { mob.effects.set(EffectLevel(act.id, act.amplifier), act.ticks); mob.reshaped = true }
        is GoalAct.Dust -> stateAt(BlockPos(act.x, act.y, act.z))?.let { news += MobNews(mob, broke = BlockPos(act.x, act.y, act.z) to it) }
        is GoalAct.Ram -> {
            mob.attackedAt = mobTicks
            // The push along the ram, lifted up to its cap.
            val length = kotlin.math.sqrt(act.dx * act.dx + act.dz * act.dz)
            val (ux, uz) = if (length >= 1e-4f) act.dx / length to act.dz / length else 0f to 0f
            news += MobNews(mob, hit = act.target, ram = floatArrayOf(-ux * act.power, minOf(act.lift, act.cap), -uz * act.power))
        }
        is GoalAct.DropHorn -> dropHorn(mob, act.at, items, news)
        is GoalAct.TakeItem -> takeItem(mob, act.item, news, act.store, act.toHand)
        is GoalAct.ThrowAll -> throwAll(mob, act, random, news)
        is GoalAct.Equip -> mob.equipPendingStack().forEach { dropFrom(mob, it, random) }
        is GoalAct.Chew -> mob.mainhand?.let { news += MobNews(mob, chew = (it.item.runtimeId shl 16) or it.aux) }
        is GoalAct.EatHeld -> mob.eatHeld()
        is GoalAct.DropHeld -> mob.dropHeld()?.let { dropFrom(mob, it, random) }
        is GoalAct.Snatch -> itemWith(act.item)?.let { ground ->
            // BDS makes the new stack from the item alone, so its aux is 0.
            mob.hold(ItemStack(ground.stack.item))
            takeOff(mob, ground, 1, news)
        }
        is GoalAct.Sneeze -> {
            news += MobNews(mob, event = Triple(SNEEZE_EVENT, Vec3(act.at[0], act.at[1], act.at[2]), SNEEZE_PARTICLE))
            for (id in act.jumpers) mobWith(id)?.mover?.jumping = true
            act.table?.takeIf { loot[it] != null }?.let { table ->
                for (drop in loot.roll(table, mob.death(byPlayer = false), random)) {
                    if (drop.count <= 0) continue
                    val item = items.stackOf(drop, enchantments, random) ?: continue
                    spawnItem(item, mob.position, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10)
                }
            }
        }
    }
}

/**
 * A goat's horn breaking off where its ram ended, as Basalt's drop_horn:
 * with mob loot on and a horn left, it loses one, and a goat horn comes
 * out there, with the horn break sound.
 */
private fun FlatWorld.dropHorn(goat: Mob, at: FloatArray, items: ItemStacks, news: MutableList<MobNews>) {
    if (!rules.doMobLoot || goat.horns <= 0) return
    goat.horns--
    goat.reshaped = true
    items.of(GOAT_HORN)?.let { spawnItem(it, Vec3(at[0], at[1], at[2]), Vec3(0f, 0.2f, 0f), pickupDelay = 10) }
    news += MobNews(goat, sound = HORN_BREAK)
}

private const val GOAT_HORN = "minecraft:goat_horn"
private const val HORN_BREAK = "horn_break"

/**
 * A ram's hit on another mob, as Basalt's ram_hit: the goat's attack
 * damage, a whole number in its range, and the push the ram gives.
 */
internal fun FlatWorld.ramMob(goat: Mob, victim: Mob, push: FloatArray, random: Random, news: MutableList<MobNews>) {
    if (victim.dead) return
    val (low, high) = goat.traits.attack?.damage ?: (0f to 0f)
    val damage = low + random.nextInt((high - low).toInt() + 1)
    victim.hurt(damage, news, false, goat.id, "ram_attack")
    push.copyInto(victim.mover.velocity)
}

/**
 * `behavior.eat_mob`'s meal, as Basalt's: the prey is gone and the frog's
 * table is rolled where it was, the frog the roller and the prey what it
 * killed, as a magma cube gives a froglight by the frog's variant.
 */
/** The share of the regional difficulty that's a mob's chance to pick up loot. */
private const val PICKUP_LOOT_CHANCE = 0.55f

/** LevelEvent ParticleGenericSpawn, with the sneeze particle. */
private const val SNEEZE_EVENT = 2009
private const val SNEEZE_PARTICLE = 62

/** The item lying as [id], while it's there. */
private fun FlatWorld.itemWith(id: Long) = items.firstOrNull { it.id == id }

/** [mob] takes [n] of [ground] off the ground: all of it goes to the mob for those who see it, else the rest stays. */
private fun FlatWorld.takeOff(mob: Mob, ground: ItemEntity, n: Int, news: MutableList<MobNews>) {
    if (n <= 0) return
    if (n >= ground.stack.count) {
        news += MobNews(mob, took = ground.id)
        removeItem(ground.id)
    } else {
        ground.stack = ground.stack.copy(count = ground.stack.count - n)
    }
}

/** `pickup_items`' take, once at the item: how many come off the ground, for `equip_item`. */
private fun FlatWorld.takeItem(mob: Mob, id: Long, news: MutableList<MobNews>, store: Boolean = false, toHand: Boolean = true) {
    val ground = itemWith(id) ?: return
    val stack = ground.stack
    // A piglin holds up the gold it picks up to admire, and barters what it barters once it's done, as Basalt's pick-up.
    val entry = mob.traits.shareables?.let { mob.entryOf(it, stack.item.name, stack.aux) }
    if (entry != null && (entry.admire && mob.traits.admire != null || entry.barter && mob.traits.barter != null)) {
        if (mob.hands?.admiring == true) return
        val n = minOf(maxOf(mob.pickupCount(stack), 0), stack.count)
        if (n <= 0) return
        val admiring = entry.admire && mob.startAdmiring(stack.copy(count = n))
        val bartered = entry.barter && mob.handOver()
        if (!admiring && !bartered) return
        mob.despawns = false
        takeOff(mob, ground, n, news)
        return
    }
    // pickup_same_items_as_in_hand takes the stack into the inventory, what doesn't fit left on the ground, as does a mob that keeps it there.
    if (store || mob.storesPickup(stack, toHand)) {
        val n = mob.store(stack, if (mob.traits.shareables != null) mob.pickupCount(stack) else stack.count)
        if (n <= 0) return
        mob.despawns = false
        takeOff(mob, ground, n, news)
        return
    }
    var n = if (mob.traits.shareables != null) mob.pickupCount(stack) else stack.count
    mob.mainhand?.takeIf { it.sameKindAs(stack) }?.let { n = minOf(n, it.item.maxStackSize - it.count) }
    n = maxOf(0, n)
    mob.despawns = false
    mob.took(stack, n)
    takeOff(mob, ground, n, news)
}

/**
 * One of every filled slot of [mob]'s inventory thrown towards the act's
 * point from its eyes, as an allay gives what it gathered: the throw sound
 * plays on ticks that divide by 7, by a 0.9 roll.
 */
private fun FlatWorld.throwAll(mob: Mob, act: GoalAct.ThrowAll, random: Random, news: MutableList<MobNews>) {
    for (slot in mob.inventory.indices) {
        val stack = mob.inventory[slot] ?: continue
        mob.inventory[slot] = if (stack.count > 1) stack.copy(count = stack.count - 1) else null
        val p = mob.position
        val d = floatArrayOf(act.to[0] - p.x, act.to[1] - p.y, act.to[2] - p.z)
        val l = kotlin.math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        val n = if (l < 1e-4f) FloatArray(3) else floatArrayOf(d[0] / l, d[1] / l, d[2] / l)
        spawnItem(stack.copy(count = 1), mob.mover.eye().let { Vec3(it[0], it[1], it[2]) }, Vec3(n[0] * act.force, n[1] * act.up * act.force, n[2] * act.force), pickupDelay = 10)
        if (mobTicks % 7 == 0L && random.nextFloat() < 0.9f) news += MobNews(mob, sound = act.sound)
    }
}

/** How far about a piglin a player its barter's thrown to may be, beyond its box; and how hard and how high it's thrown, or pushed about with no one near. */
private const val BARTER_REACH = 10f
private const val BARTER_SPEED = 0.2f
private const val BARTER_UP = 0.3f
private const val BARTER_SPREAD = 0.4f

/**
 * [mob]'s barter, as Basalt ports the game's BarterGoal: its barter table
 * rolled, each stack thrown from a block over it towards the nearest
 * player within reach, or pushed a random way with none.
 */
private fun FlatWorld.barter(mob: Mob, players: List<Seen>, items: ItemStacks, random: Random) {
    val table = mob.traits.barter?.table?.takeIf { loot[it] != null } ?: return
    val drops = loot.roll(table, mob.death(byPlayer = false), random)
    val box = mob.mover.bounds()
    val p = mob.position
    val near = players.filter { seen -> (0..2).all { seen.feet[it] >= box[it] - BARTER_REACH && seen.feet[it] <= box[it + 3] + BARTER_REACH } }
        .minByOrNull { dist2(floatArrayOf(p.x, p.y, p.z), it.feet) }
    val velocity = if (near == null) {
        Vec3(random.nextFloat() * BARTER_SPREAD - BARTER_SPREAD / 2, BARTER_UP, random.nextFloat() * BARTER_SPREAD - BARTER_SPREAD / 2)
    } else {
        val d = floatArrayOf(near.feet[0] - p.x, near.feet[1] - p.y, near.feet[2] - p.z)
        val l = kotlin.math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        if (l < 1e-4f) Vec3(0f, BARTER_UP, 0f) else Vec3(d[0] / l * BARTER_SPEED, BARTER_UP, d[2] / l * BARTER_SPEED)
    }
    for (drop in drops) {
        if (drop.count <= 0) continue
        val stack = items.stackOf(drop, enchantments, random) ?: continue
        spawnItem(stack, Vec3(p.x, p.y + 1f, p.z), velocity, pickupDelay = 40)
    }
}

/**
 * A mob's spear charge for the tick, as Basalt ports the game's
 * DealKineticDamageSystem: past its delay, everyone its look's segment
 * from the near to the far reach passes through, boxes grown by the
 * margin and short of the first block, may be hit, pushed or dismounted by
 * how fast it closes on them along its look; then its count goes up, and
 * it's lowered once every condition has run out.
 */
private fun FlatWorld.chargeTick(mob: Mob, players: List<Seen>, news: MutableList<MobNews>) {
    val charge = mob.spear ?: return
    if (mob.dead) return mob.spearCharge(null)
    val p = mob.mover.position
    val moved = charge.last?.let { last -> FloatArray(3) { p[it] - last[it] } } ?: FloatArray(3)
    charge.last = p.copyOf()
    if (charge.active) {
        val eye = mob.mover.eye()
        val look = org.koremc.entity.lookOf(mob.mover.pitch, mob.mover.headYaw)
        val (near, far) = charge.reach
        val from = FloatArray(3) { eye[it] + look[it] * near }
        val to = FloatArray(3) { eye[it] + look[it] * far }
        val speed = org.koremc.entity.speedAlong(moved, look)
        val margin = charge.weapon.margin
        class Target(val id: Long, val low: FloatArray, val high: FloatArray, val moved: FloatArray, val rides: Boolean)
        val targets = mobs.filter { it !== mob && !it.dead }.map { other ->
            val b = other.mover.bounds()
            Target(other.id, floatArrayOf(b[0], b[1], b[2]), floatArrayOf(b[3], b[4], b[5]), other.mover.velocity.copyOf(), other.vehicleId != null)
        } + players.filter { !it.spectator && it.health > 0f }.map { seen ->
            val half = seen.width / 2f
            Target(seen.id, floatArrayOf(seen.feet[0] - half, seen.feet[1], seen.feet[2] - half),
                floatArrayOf(seen.feet[0] + half, seen.feet[1] + seen.height, seen.feet[2] + half), seen.motion, seen.riding)
        }
        for (target in targets) {
            if (!charge.mayHit(target.id)) continue
            val t = org.koremc.entity.segmentEnters(from, to, FloatArray(3) { target.low[it] - margin }, FloatArray(3) { target.high[it] + margin }) ?: continue
            val outcome = charge.outcome(speed, speed - org.koremc.entity.speedAlong(target.moved, look), target.rides)
            if (!outcome.any) continue
            // Those past the first block its look meets are left out.
            val entry = FloatArray(3) { from[it] + (to[it] - from[it]) * t }
            if (!clearBetween(Vec3(eye[0], eye[1], eye[2]), Vec3(entry[0], entry[1], entry[2]))) continue
            news += MobNews(mob, hit = target.id, speared = outcome)
            charge.hit(target.id)
        }
    }
    charge.ticks++
    if (charge.done) mob.spearCharge(null)
}

/** How often a mob counts its group, in ticks. */
private const val GROUP_EVERY = 10

/** [mob]'s `minecraft:group_size` count, every half second: itself and each of its kind whose box is within the radius, passing its filters. */
private fun FlatWorld.countGroup(mob: Mob) {
    val config = mob.traits.groupSize ?: return
    if (mob.groupDue > mobTicks) return
    val r = config.radius
    val p = mob.position
    mob.groupCount = 1 + mobs.count { other ->
        if (other === mob || other.kind != mob.kind || other.dead) return@count false
        val b = other.mover.bounds()
        b[3] > p.x - r && b[0] < p.x + r && b[4] > p.y - r && b[1] < p.y + r && b[5] > p.z - r && b[2] < p.z + r &&
            config.filters?.let(other::passesAlone) != false
    }
    mob.groupDue = mobTicks + GROUP_EVERY
}

/**
 * A kill [dead]'s killer celebrates, with `minecraft:celebrate_hunt`, if
 * [dead] is what it hunts: a dance for the duration, one in ten special,
 * and with broadcast, those of its kind whose box is within its radius
 * join in, as a piglin's after a hoglin.
 */
private fun FlatWorld.celebrateKill(dead: Mob, random: Random) {
    val killer = dead.lastHurtBy?.let(::mobWith)?.takeIf { !it.dead } ?: return
    val config = killer.traits.celebrate ?: return
    if (config.targets?.let(dead::passesAlone) == false) return
    val flag = if (random.nextInt(10) == 1) CELEBRATING_SPECIAL_FLAG else CELEBRATING_FLAG
    val b = killer.mover.bounds()
    val r = config.radius
    val joined = listOf(killer) + if (config.broadcast) mobs.filter { other ->
        if (other === killer || other.kind != killer.kind || other.dead) return@filter false
        val o = other.mover.bounds()
        o[3] > b[0] - r && o[0] < b[3] + r && o[4] > b[1] - r && o[1] < b[4] + r && o[5] > b[2] - r && o[2] < b[5] + r
    } else emptyList()
    for (mob in joined) {
        if (mob.traits.celebrate == null) continue
        mob.celebrating = flag
        mob.celebrateEnd = mobTicks + config.duration
        mob.reshaped = true
    }
}

/** [mob]'s dance going on, its sound now and then, until it's over or it has a target. */
private fun FlatWorld.celebrateTick(mob: Mob, random: Random, news: MutableList<MobNews>) {
    if (mob.celebrating == 0) return
    val config = mob.traits.celebrate
    if (config == null || mobTicks > mob.celebrateEnd || mob.brain.target != null) {
        mob.celebrating = 0
        mob.reshaped = true
        return
    }
    if (mob.celebrateSound >= mobTicks) return
    val (low, high) = config.interval
    mob.celebrateSound = mobTicks + ((low + (high - low) * random.nextFloat()) * 20f).toLong()
    news += MobNews(mob, sound = config.sound)
}

/** [stack] dropped by [mob], as what it let go of. */
private fun FlatWorld.dropFrom(mob: Mob, stack: ItemStack, random: Random) {
    spawnItem(stack, mob.position, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 40)
}

private fun FlatWorld.eatPrey(frog: Mob, act: GoalAct.EatPrey, items: ItemStacks, random: Random) {
    val eaten = mobWith(act.prey) ?: return
    removeMob(eaten.id)
    val table = act.table?.takeIf { loot[it] != null } ?: return
    val at = Vec3(act.at[0], act.at[1], act.at[2])
    for (drop in loot.roll(table, frog.death(byPlayer = false).copy(killed = eaten.kind.entity), random)) {
        if (drop.count <= 0) continue
        val item = items.stackOf(drop, enchantments, random) ?: continue
        spawnItem(item, at, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10)
    }
}

/**
 * `behavior.lay_egg`'s eggs on top of the nest: a turtle egg with
 * [count] + 1 eggs, or frog spawn, which starts waiting to hatch.
 */
private fun FlatWorld.layEgg(mob: Mob, at: BlockPos, block: String, count: Int, news: MutableList<MobNews>) {
    val eggs = listOf("one_egg", "two_egg", "three_egg", "four_egg").getOrNull(count)
    val state = (if (eggs != null) blocks.find(block, mapOf("cracked_state" to "no_cracks", "turtle_egg_count" to eggs)) else null) ?: blocks.defaultOf(block) ?: return
    this[at] = state
    news += MobNews(mob, changed = at)
    eggLaid(at)
}

/**
 * What [mob], dead, drops, unless the game rule says no: its file's loot
 * table, rolled for how it died, its meat cooked if it burned, or with no
 * tables, Kore's own list of it. Experience comes out if a player killed
 * it. Babies drop nothing.
 */
private fun FlatWorld.dropLoot(mob: Mob, items: ItemStacks, random: Random) {
    if (!rules.doMobLoot) return
    // What it carries, a horse's saddle and armour, comes out where it died, unless it's kept.
    if (mob.traits.inventory?.private != true || mob.chested) for (stack in mob.inventory.filterNotNull()) {
        spawnItem(stack, mob.position, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10)
    }
    // A chested mount's chest comes off a block up.
    // Its gear: what it picked up always, what it came with now and then.
    (listOf(mob.mainhand) + mob.worn.toList()).forEachIndexed { i, stack ->
        if (stack != null && (mob.pickedUp[i] || random.nextFloat() < GEAR_DROP_CHANCE)) {
            spawnItem(stack, mob.position, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10)
        }
    }
    if (mob.chested) items.of(CHEST)?.let { spawnItem(it, Vec3(mob.position.x, mob.position.y + 1f, mob.position.z), Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10) }
    if (mob.baby) return
    val table = mob.traits.loot?.takeIf { loot[it] != null }
    val drops = if (table != null) {
        loot.roll(table, mob.death(), random)
    } else {
        val own = mob.kind.loot.map { it to random.nextInt(it.min, it.max + 1) } +
            listOfNotNull((Loot(woolOf(mob.colour), 1, 1) to 1).takeIf { mob.kind == MobKind.SHEEP && !mob.sheared })
        own.map { (loot, count) -> Drop(if (mob.fireTicks > 0) loot.cooked ?: loot.item else loot.item, count) }
    }
    for (drop in drops) {
        if (drop.count <= 0) continue
        val item = items.stackOf(drop, enchantments, random) ?: continue
        spawnItem(item, mob.position, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10)
    }
    if (mob.killedByPlayer) dropExperience(mob.position, random.nextInt(1, 4))
}

/** The wool of the colour numbered [colour]. */
fun woolOf(colour: Int) = "minecraft:${COLOURS.getOrElse(colour) { COLOURS[WHITE] }}_wool"

/**
 * [mob] and [mate], come together in love, breeding: the two have a baby
 * between them, from one or the other's climate, and a sheep the colour of
 * one or the other, and won't again for five minutes, and experience pops
 * out for whoever fed them.
 */
private fun FlatWorld.breed(mob: Mob, mate: Mob, news: MutableList<MobNews>, random: Random) {
    // Its file names who it breeds with and what they have: a horse and a donkey, a mule.
    val type = mob.traits.breedable?.breedType(mate.kind.entity)
    if (mob.kind != mate.kind && type == null) return
    if (mob.inLove == 0 || mate.inLove == 0 || mob.dead || mate.dead || mob.baby || mate.baby) return
    val kind = type?.baby?.takeIf { it.isNotEmpty() }?.let { baby -> MobKind.entries.find { it.entity == baby } } ?: mob.kind
    for (parent in listOf(mob, mate)) {
        parent.inLove = 0
        parent.breedCooldown = BREED_COOLDOWN
        parent.reshaped = true
    }
    // A pregnancy makes no baby: the mob runs its breed event, takes the Pregnant flag, and lays its young as its file says.
    val breedable = mob.traits.breedable
    if (breedable?.causesPregnancy == true) {
        (type ?: breedable.breedType(mob.kind.entity))?.event?.let { mob.runTrigger(it) }
        mob.brain.setFlag(org.koremc.entity.PREGNANT_FLAG, true)
        news += MobNews(mob, doing = MobDoing.HEARTS)
        dropExperience(mob.position, random.nextInt(1, 8))
        return
    }
    val between = Vec3((mob.position.x + mate.position.x) / 2, maxOf(mob.position.y, mate.position.y), (mob.position.z + mate.position.z) / 2)
    val parent = if (random.nextBoolean()) mob else mate
    // A tame parent's baby is tame and its owner's before its born event, which reads is_tamed.
    val tamedBy = mob.owner?.takeIf { breedable?.inheritTamed == true && mob.tamed }
    val baby = spawnMob(kind, between, mob.yaw, baby = true, random = random, variant = parent.climate, tamedBy = tamedBy, parentGenes = mob.genes to mate.genes)
    if (tamedBy != null) baby.ownerUuid = mob.ownerUuid
    // A baby with minecraft:trust trusts the players who fed its parents.
    if (baby.traits.hasComponent("minecraft:trust")) listOfNotNull(mob.loveCause, mate.loveCause).forEach { baby.trusted += it }
    baby.colour = (if (random.nextBoolean()) mob else mate).colour
    baby.inherit(mob, mate, random)
    news += MobNews(baby, doing = MobDoing.HEARTS)
    dropExperience(between, random.nextInt(1, 8))
}

/** How often, on average, animals try to appear near each player, in ticks: every twenty seconds, as the game tries. */
private const val SPAWN_EVERY = 400

/** How many animals may be near a player, within [CAP_RANGE] blocks, before no more appear. */
private const val ANIMAL_CAP = 10
private const val CAP_RANGE = 128.0

/** How near and far from a player animals appear, how far up and down from their feet the ground's looked for, and how far apart a pack spreads. */
private const val SPAWN_NEAREST = 24
private const val SPAWN_FURTHEST = 48
private const val GROUND_SEARCH = 16
private const val PACK_SPREAD = 4

/** The animals that appear on grass, and how often each, as the game's spawn rules weigh them. */
private val ANIMAL_WEIGHTS = listOf(MobKind.SHEEP to 12, MobKind.PIG to 10, MobKind.CHICKEN to 10, MobKind.COW to 8)

/**
 * Animals appearing by themselves near the players standing at [players]:
 * now and then a pack of two to four of one kind, on grass, between 24 and
 * 48 blocks from one of them, where there's room, until ten are near them.
 * They stay, as the game's farm animals do.
 */
fun FlatWorld.spawnAnimals(players: List<Vec3>, random: Random = Random.Default): List<Mob> {
    val spawned = mutableListOf<Mob>()
    for (player in players) {
        if (random.nextInt(SPAWN_EVERY) != 0) continue
        if (mobs.count { it.position.distanceTo(player) <= CAP_RANGE } >= ANIMAL_CAP) continue
        val kind = MobKind.entries[weighted(ANIMAL_WEIGHTS.map { it.first.ordinal to it.second }, random)]
        val angle = random.nextDouble(0.0, 2 * Math.PI)
        val distance = random.nextInt(SPAWN_NEAREST, SPAWN_FURTHEST + 1)
        val centreX = player.x + kotlin.math.cos(angle) * distance
        val centreZ = player.z + kotlin.math.sin(angle) * distance
        repeat(random.nextInt(2, 5)) {
            val x = kotlin.math.floor(centreX).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
            val z = kotlin.math.floor(centreZ).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
            val ground = grassUnder(x, kotlin.math.floor(player.y).toInt(), z) ?: return@repeat
            val at = Vec3(x + 0.5f, ground + 1f, z + 0.5f)
            if (!isClear(at, kind.width, kind.height)) return@repeat
            spawned += spawnMob(kind, at, random.nextFloat() * 360, baby = random.nextInt(20) == 0, random = random)
        }
    }
    return spawned
}

/**
 * Whether [mob] goes, by its file's `minecraft:despawn`, as the game's
 * do: at once past its furthest distance from every player, and past its
 * least, after a while with nobody near, now and then. Only one that
 * [Mob.despawns] goes, and nothing goes while nobody's in the world.
 */
private fun despawned(mob: Mob, players: List<Seen>, random: Random): Boolean {
    val rule = mob.traits.despawn ?: return false
    if (!mob.despawns || mob.tamed || mob.ridden || players.isEmpty()) return false
    // Filters, where its file gives them, take the place of the distance and chance rules.
    rule.filters?.let { return mob.passesAlone(it) }
    val nearest = players.minOf { kotlin.math.sqrt(dist2(mob.mover.position, it.feet)) }
    if (rule.fromDistance && nearest > rule.maxDistance) return true
    if (nearest <= rule.minDistance) {
        mob.lonely = 0
        return false
    }
    mob.lonely++
    if (rule.fromInactivity && mob.lonely < rule.inactivity) return false
    return rule.fromChance && random.nextInt(maxOf(1, rule.chance)) == 0
}

/** How many monsters may be near a player, within [CAP_RANGE] blocks, before no more appear, and how often a pack tries to, in ticks. */
private const val MONSTER_CAP = 15
private const val MONSTER_EVERY = 10

/** How near and far from a player monsters appear. */
private const val MONSTER_NEAREST = 24
private const val MONSTER_FURTHEST = 44

/** The darkest a block must be, by the sky less night and its own light, for a monster to appear in it. */
private const val MONSTER_LIGHT = 7

/** The monsters that appear in the dark, how often each, and how many come together. */
private val MONSTER_WEIGHTS = listOf(
    MobKind.ZOMBIE to 95, MobKind.ZOMBIE_VILLAGER to 5, MobKind.SKELETON to 100, MobKind.SPIDER to 100, MobKind.CREEPER to 100,
    MobKind.SLIME to 100, MobKind.ENDERMAN to 10, MobKind.WITCH to 5, MobKind.PHANTOM to 100,
)
private val PACKS = mapOf(
    MobKind.ZOMBIE to 2..4, MobKind.ZOMBIE_VILLAGER to 1..1, MobKind.SKELETON to 1..3, MobKind.SPIDER to 1..2, MobKind.CREEPER to 1..1,
    MobKind.SLIME to 4..4, MobKind.ENDERMAN to 1..4, MobKind.WITCH to 1..1, MobKind.PHANTOM to 1..1,
)

/**
 * The Nether's monsters, as its spawn rules have them for each of its
 * biomes, by the tags the game gives them: ghasts in any light, no more
 * than two near; an enderman in the dark, or the warped forest's in any
 * light; magma cubes, many in the basalt deltas; hoglins in fours in the
 * crimson forest; striders on lava; zombified piglins where it's no
 * brighter than 11, and piglins, most in the crimson forest. Brutes and
 * wither skeletons come only with bastions and fortresses. The End's are endermen in fours
 * in any light.
 */
private class NetherSpawn(val kind: MobKind, val weight: Int, val pack: IntRange, val tag: String?)

private val NETHER_SPAWNS = listOf(
    NetherSpawn(MobKind.GHAST, 40, 1..1, "spawn_ghast"),
    NetherSpawn(MobKind.ENDERMAN, 6, 1..1, "spawn_endermen"),
    NetherSpawn(MobKind.ENDERMAN, 10, 1..1, "warped_forest"),
    NetherSpawn(MobKind.MAGMA_CUBE, 10, 1..4, "spawn_magma_cubes"),
    NetherSpawn(MobKind.MAGMA_CUBE, 100, 2..5, "spawn_many_magma_cubes"),
    NetherSpawn(MobKind.HOGLIN, 20, 4..4, "crimson_forest"),
    NetherSpawn(MobKind.STRIDER, 20, 2..4, null),
    NetherSpawn(MobKind.ZOMBIE_PIGMAN, 100, 2..4, "spawn_zombified_piglin"),
    NetherSpawn(MobKind.ZOMBIE_PIGMAN, 1, 2..4, "spawn_few_zombified_piglins"),
    NetherSpawn(MobKind.PIGLIN, 5, 2..4, "spawn_piglin"),
    NetherSpawn(MobKind.PIGLIN, 15, 4..4, "spawn_few_piglins"),
)

/** The tags the game gives each Nether biome that its spawn rules ask for. */
private val NETHER_TAGS = mapOf(
    "hell" to setOf("spawn_ghast", "spawn_endermen", "spawn_magma_cubes", "spawn_zombified_piglin", "spawn_few_piglins"),
    "crimson_forest" to setOf("crimson_forest", "spawn_piglin", "spawn_few_zombified_piglins"),
    "warped_forest" to setOf("warped_forest", "spawn_endermen"),
    "soulsand_valley" to setOf("spawn_ghast"),
    "basalt_deltas" to setOf("spawn_ghast", "spawn_many_magma_cubes"),
)

/** How bright it may be where a zombified piglin appears: the Nether has no sky light, so block light alone. */
private const val ZOMBIFIED_PIGLIN_LIGHT = 11

/** Blocks the Nether's hoglins, magma cubes, piglins and zombified piglins won't appear on. */
private val NETHER_SPAWN_BARRED = setOf("minecraft:nether_wart_block", "minecraft:shroomlight")

private val END_WEIGHTS = listOf(MobKind.ENDERMAN to 10)
private val END_PACKS = mapOf(MobKind.ENDERMAN to 4..4)
private const val GHAST_LIMIT = 2

/** The player's `minecraft:insomnia`: three days without rest, in ticks, before phantoms come. */
const val INSOMNIA_TICKS = 3 * 24_000

/**
 * A phantom over the sleepless, as Basalt ports the game's
 * Phantom::checkSpawnRules: a dark surface spot near [player], then each
 * insomniac in turn, until one fails, within 100 blocks of it, at or over
 * the ground below the sky, and awake long enough (a roll under their
 * ticks since resting reaching three days), moves it 20 to 34 blocks over
 * them and up to 10 aside, onto a block's corner, with no more than 4
 * phantoms within 48 blocks there; it spawns at the last such spot if
 * that's dark and clear.
 */
private fun FlatWorld.phantomOver(player: Vec3, insomniacs: List<Pair<Vec3, Int>>, random: Random): Mob? {
    if (insomniacs.isEmpty()) return null
    val angle = random.nextDouble(0.0, 2 * Math.PI)
    val distance = random.nextInt(MONSTER_NEAREST, MONSTER_FURTHEST + 1)
    val x = kotlin.math.floor(player.x + kotlin.math.cos(angle) * distance).toInt()
    val z = kotlin.math.floor(player.z + kotlin.math.sin(angle) * distance).toInt()
    val (ground, wet) = darkGround(x, kotlin.math.floor(player.y).toInt(), z) ?: return null
    if (wet) return null
    var position = Vec3(x + 0.5f, ground + 1f, z + 0.5f)
    var passed = false
    for ((eye, rest) in insomniacs) {
        if (position.distanceTo(eye) >= 100f) break
        val at = eye.toBlockPos()
        if (at.y < MAX_Y) {
            if (at.y < MIN_Y) break
            if (skyLightAt(at) < 15) break
        }
        if (random.nextInt(rest) < INSOMNIA_TICKS) break
        val spot = Vec3(
            kotlin.math.floor(eye.x + random.nextInt(21) - 10),
            kotlin.math.floor(eye.y + random.nextInt(15) + 20),
            kotlin.math.floor(eye.z + random.nextInt(21) - 10),
        )
        val crowd = mobs.count { it.kind == MobKind.PHANTOM && !it.dead && kotlin.math.abs(it.position.x - spot.x) <= 48f && kotlin.math.abs(it.position.y - spot.y) <= 48f && kotlin.math.abs(it.position.z - spot.z) <= 48f }
        if (crowd > 4) break
        position = spot
        val above = spot.toBlockPos()
        passed = blockLightAt(above) == 0 && internalLightAt(above) <= MONSTER_LIGHT && isClear(spot, MobKind.PHANTOM.width, MobKind.PHANTOM.height)
        if (!passed) break
    }
    if (!passed) return null
    return spawnMob(MobKind.PHANTOM, position, random.nextFloat() * 360, random = random).also { it.despawns = true }
}

/** The swamps, by the numbers the game gives biomes, where the bogged come among the skeletons. */
private val SWAMPS = setOf(6, 134, 191)

/** How high a slime chunk's slimes appear, and how much rarer they are in a flat world, as the game has it. */
private const val SLIME_TOP = 38
private const val FLAT_SLIME_ODDS = 4

/**
 * A slime chunk, where slimes appear deep down in any light, as the game
 * picks them, after Basalt's port: the first draw of a Mersenne Twister
 * seeded by the chunk's place is a multiple of ten.
 */
fun slimeChunk(cx: Int, cz: Int): Boolean {
    val mt = IntArray(398)
    mt[0] = cz xor (cx * 522133279)
    for (i in 1 until mt.size) mt[i] = 1812433253 * (mt[i - 1] xor (mt[i - 1] ushr 30)) + i
    val y = (mt[0] and 0x80000000.toInt()) or (mt[1] and 0x7fffffff)
    var v = mt[397] xor (y ushr 1)
    if (y and 1 != 0) v = v xor 0x9908b0df.toInt()
    v = v xor (v ushr 11)
    v = v xor ((v shl 7) and 0x9d2c5680.toInt())
    v = v xor ((v shl 15) and 0xefc60000.toInt())
    v = v xor (v ushr 18)
    return Integer.toUnsignedLong(v) % 10 == 0L
}

/**
 * Monsters appearing in the dark near the players standing at [players],
 * as the game's spawn rules have them, unless the world's peaceful: now
 * and then a pack of zombies, skeletons, spiders or a creeper, 24 to 44
 * blocks from one of them, on solid ground where no block lights them and
 * the sky, less night, is dim, until fifteen are near. A desert's zombies
 * are mostly husks, and a snowy place's skeletons strays. They despawn
 * when nobody's near.
 */
fun FlatWorld.spawnMonsters(players: List<Vec3>, random: Random = Random.Default, insomniacs: List<Pair<Vec3, Int>> = emptyList()): List<Mob> {
    if (difficulty == Difficulty.PEACEFUL) return emptyList()
    val spawned = mutableListOf<Mob>()
    for (player in players) {
        if (random.nextInt(MONSTER_EVERY) != 0) continue
        if (mobs.count { it.despawns && it.position.distanceTo(player) <= CAP_RANGE } >= MONSTER_CAP) continue
        if (dimension != Dimension.OVERWORLD) {
            spawned += otherMonsters(player, players, random)
            continue
        }
        var kind = MobKind.entries[weighted(MONSTER_WEIGHTS.map { it.first.ordinal to it.second }, random)]
        if (kind == MobKind.ZOMBIE && !climate.wet && climate.temperature >= 1.5f && random.nextInt(5) != 0) kind = MobKind.HUSK
        if (kind == MobKind.SKELETON && (climate.snowCover > 0 || climate.temperature < 0.15f) && random.nextInt(5) != 0) kind = MobKind.STRAY
        if (kind == MobKind.SKELETON && biome in SWAMPS && random.nextBoolean()) kind = MobKind.BOGGED
        // Slimes come deep in slime chunks, in any light, and in a flat world a quarter as often.
        val slime = kind == MobKind.SLIME
        if (slime && random.nextInt(FLAT_SLIME_ODDS) != 0) continue
        if (kind == MobKind.PHANTOM) {
            phantomOver(player, insomniacs, random)?.let { spawned += it }
            continue
        }
        val angle = random.nextDouble(0.0, 2 * Math.PI)
        val distance = random.nextInt(MONSTER_NEAREST, MONSTER_FURTHEST + 1)
        val centreX = player.x + kotlin.math.cos(angle) * distance
        val centreZ = player.z + kotlin.math.sin(angle) * distance
        val pack = PACKS.getValue(MobKind.entries.first { it == kind || it == MobKind.ZOMBIE && kind == MobKind.HUSK || it == MobKind.SKELETON && (kind == MobKind.STRAY || kind == MobKind.BOGGED) })
        repeat(random.nextInt(pack.first, pack.last + 1)) {
            val x = kotlin.math.floor(centreX).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
            val z = kotlin.math.floor(centreZ).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
            val (ground, wet) = darkGround(x, kotlin.math.floor(player.y).toInt(), z, dark = !slime) ?: return@repeat
            if (slime && (wet || ground + 1 > SLIME_TOP || !slimeChunk(x shr 4, z shr 4))) return@repeat
            // Under water, the drowned come instead.
            val made = if (wet) MobKind.DROWNED else kind
            val at = Vec3(x + 0.5f, ground + 1f, z + 0.5f)
            if (!wet && !isClear(at, made.width, made.height) || players.any { it.distanceTo(at) < MONSTER_NEAREST }) return@repeat
            val mob = spawnMob(made, at, random.nextFloat() * 360, baby = (made == MobKind.ZOMBIE || made == MobKind.DROWNED) && random.nextInt(20) == 0, random = random)
            mob.despawns = true
            spawned += mob
        }
    }
    return spawned
}

/**
 * A pack of the Nether's or the End's monsters, 24 to 44 blocks from
 * [player], on solid ground with room for them: ghasts and the End's
 * endermen in any light, the Nether's endermen in the dark.
 */
private fun FlatWorld.otherMonsters(player: Vec3, players: List<Vec3>, random: Random): List<Mob> {
    val nether = dimension == Dimension.NETHER
    val (kind, pack, dark) = if (nether) {
        val tags = NETHER_TAGS[BIOME_IDS.entries.firstOrNull { it.value == biome }?.key] ?: NETHER_TAGS.getValue("hell")
        val spawns = NETHER_SPAWNS.filter { it.tag == null || it.tag in tags }
        val spawn = spawns[weighted(spawns.indices.map { it to spawns[it].weight }, random)]
        Triple(spawn.kind, spawn.pack, spawn.kind == MobKind.ENDERMAN && spawn.tag != "warped_forest")
    } else {
        val kind = MobKind.entries[weighted(END_WEIGHTS.map { it.first.ordinal to it.second }, random)]
        Triple(kind, END_PACKS.getValue(kind), false)
    }
    if (kind == MobKind.GHAST && mobs.count { it.kind == MobKind.GHAST && !it.dead && it.position.distanceTo(player) <= CAP_RANGE } >= GHAST_LIMIT) return emptyList()
    val angle = random.nextDouble(0.0, 2 * Math.PI)
    val distance = random.nextInt(MONSTER_NEAREST, MONSTER_FURTHEST + 1)
    val centreX = player.x + kotlin.math.cos(angle) * distance
    val centreZ = player.z + kotlin.math.sin(angle) * distance
    val spawned = mutableListOf<Mob>()
    repeat(random.nextInt(pack.first, pack.last + 1)) {
        val x = kotlin.math.floor(centreX).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
        val z = kotlin.math.floor(centreZ).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
        val at = if (kind == MobKind.STRIDER) {
            // Striders appear on top of lava.
            val top = lavaTop(x, kotlin.math.floor(player.y).toInt(), z) ?: return@repeat
            Vec3(x + 0.5f, top + 1f, z + 0.5f)
        } else {
            val (ground, wet) = darkGround(x, kotlin.math.floor(player.y).toInt(), z, dark = dark) ?: return@repeat
            if (wet) return@repeat
            if (kind != MobKind.GHAST && kind != MobKind.ENDERMAN && stateAt(BlockPos(x, ground, z))?.name in NETHER_SPAWN_BARRED) return@repeat
            val above = BlockPos(x, ground + 1, z)
            if (kind == MobKind.ZOMBIE_PIGMAN && blockLightAt(above) > ZOMBIFIED_PIGLIN_LIGHT) return@repeat
            Vec3(x + 0.5f, ground + 1f, z + 0.5f)
        }
        if (!isClear(at, kind.width, kind.height) || players.any { it.distanceTo(at) < MONSTER_NEAREST }) return@repeat
        spawned += spawnMob(kind, at, random.nextFloat() * 360, random = random).also { it.despawns = true }
    }
    return spawned
}

/** The height of the lava at the top of the column [x], [z], near [y], with air over it, or null if there's none. */
private fun FlatWorld.lavaTop(x: Int, y: Int, z: Int): Int? {
    for (height in minOf(MAX_Y - 1, y + GROUND_SEARCH) downTo maxOf(MIN_Y, y - GROUND_SEARCH)) {
        val name = stateAt(BlockPos(x, height, z))?.name
        if (name != "minecraft:lava" && name != "minecraft:flowing_lava") continue
        return height.takeIf { mobTerrain.block(x, height + 1, z)?.isAir != false }
    }
    return null
}

/**
 * The height of solid ground in the column [x], [z], near [y], dark enough
 * for a monster above it, and whether it's under water at least two deep,
 * where the drowned appear, or null if there's none.
 */
private fun FlatWorld.darkGround(x: Int, y: Int, z: Int, dark: Boolean = true): Pair<Int, Boolean>? {
    var water = 0
    for (height in minOf(MAX_Y, y + GROUND_SEARCH) downTo maxOf(MIN_Y, y - GROUND_SEARCH)) {
        val pos = BlockPos(x, height, z)
        val liquid = liquidAt(pos)
        if (liquid != null) {
            if (stateAt(pos)?.name != "minecraft:water" && stateAt(pos)?.name != "minecraft:flowing_water") return null
            water++
            continue
        }
        if (collisionAt(pos).isEmpty()) {
            if (water > 0) return null
            continue
        }
        if (collisionAt(pos).none { it.max[1] >= height + 1.0 }) return null
        if (water in 1 until 2) return null
        val above = BlockPos(x, height + 1, z)
        return (height to (water >= 2)).takeIf { !dark || blockLightAt(above) == 0 && internalLightAt(above) <= MONSTER_LIGHT }
    }
    return null
}

/** The height of the grass block at the top of the column [x], [z], near [y], with nothing solid or wet over it, or null if there's none. */
private fun FlatWorld.grassUnder(x: Int, y: Int, z: Int): Int? {
    for (height in minOf(MAX_Y, y + GROUND_SEARCH) downTo maxOf(MIN_Y, y - GROUND_SEARCH)) {
        val pos = BlockPos(x, height, z)
        // Grass and flowers growing on it are walked through, but not water.
        if (collisionAt(pos).isEmpty() && liquidAt(pos) == null) continue
        return height.takeIf { stateAt(pos)?.name == GRASS_BLOCK }
    }
    return null
}

/**
 * An egg thrown by a player breaking at [at]: an eighth of the time a chick
 * hatches from it, of the egg's [climate], and a thirty-second of those
 * times, four.
 */
fun FlatWorld.hatchEgg(at: Vec3, climate: Int, random: Random = Random.Default): List<Mob> {
    if (random.nextDouble() >= HATCH_CHANCE) return emptyList()
    val count = if (random.nextDouble() < FOUR_CHICKS_CHANCE) 4 else 1
    return List(count) { spawnMob(MobKind.CHICKEN, at, random.nextFloat() * 360, baby = true, random = random, variant = climate) }
}

/** The blocks a bee's `minecraft:grows_crop` grows: those with the crop tag, the stems, and cave vines. */
private val BEE_CROPS = setOf(
    "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroot", "minecraft:torchflower_crop", "minecraft:pitcher_crop",
    "minecraft:melon_stem", "minecraft:pumpkin_stem",
)
private val BEE_VINES = setOf("minecraft:cave_vines", "minecraft:cave_vines_body_with_berries", "minecraft:cave_vines_head_with_berries")

private fun growable(block: org.koremc.entity.BlockFacts) = block.name in BEE_CROPS || block.name in BEE_VINES

/** Ticks between a home's checks that its block is still one it may be. */
private const val HOME_CHECK = 100

/** A bee's grows_crop at [at]: cave vines grow as bone meal grows them, a crop or stem a stage; the growth particles show either way. */
internal fun FlatWorld.beeGrowsCrop(mob: Mob, at: BlockPos, items: ItemStacks, random: Random, news: MutableList<MobNews>) {
    val state = stateAt(at) ?: return
    if (state.name in BEE_VINES) {
        fertilize(at, state, items, random)
    } else {
        val grown = ((state.properties["growth"] as? Number)?.toInt() ?: 0) + 1
        blocks.find(state.name, state.properties + ("growth" to grown))?.let { this[at] = it }
    }
    news += MobNews(mob, changed = at, event = Triple(CROP_GROWTH, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()), 0))
}

/** A farmer breaks a grown crop, with its dust, and what it grew drops. */
private fun FlatWorld.farmerHarvests(mob: Mob, at: BlockPos, news: MutableList<MobNews>) {
    val state = stateAt(at) ?: return
    val changes = breakBlock(at)
    if (changes.broken.isEmpty()) return
    news += MobNews(mob, changed = at, broke = at to state)
    drops?.let { dropFromBlock(at, it.of(state)) }
}

/** A farmer plants the seed in [slot] on the farmland under [at], and the slot loses one. */
private fun FlatWorld.farmerPlants(mob: Mob, at: BlockPos, slot: Int, news: MutableList<MobNews>) {
    val crop = mob.inventory.getOrNull(slot)?.item?.name?.let { org.koremc.entity.FARM_SEEDS[it] } ?: return
    if (stateAt(at)?.name != "minecraft:air" || stateAt(at.side(Face.DOWN))?.name != "minecraft:farmland") return
    val planted = blocks.defaultOf(crop) ?: return
    this[at] = planted
    mob.useOne(slot)
    news += MobNews(mob, changed = at)
}

/** A farmer uses the bone meal in [slot] on the crop at [at], and the slot loses one. */
private fun FlatWorld.farmerFertilizes(mob: Mob, at: BlockPos, slot: Int, items: ItemStacks, random: Random, news: MutableList<MobNews>) {
    if (mob.inventory.getOrNull(slot)?.item?.name != org.koremc.entity.BONE_MEAL) return
    val state = stateAt(at) ?: return
    fertilize(at, state, items, random) ?: return
    mob.useOne(slot)
    news += MobNews(mob, changed = at, event = Triple(CROP_GROWTH, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()), 0))
}

/** LevelEvent 2005, the bone meal particles. */
private const val CROP_GROWTH = 2005
