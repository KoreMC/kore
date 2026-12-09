package org.koremc.world

import org.koremc.entity.BoostItem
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
import org.koremc.entity.PropValue
import org.koremc.entity.PropertyKind
import org.koremc.entity.ProbeWorld
import org.koremc.entity.Seen
import org.koremc.entity.Trigger
import org.koremc.entity.aiTick
import org.koremc.entity.stopNav
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import kotlin.math.ceil
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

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
private const val SADDLED_FLAG = 8
private const val CHESTED_FLAG = 36
private const val GROUND_CONTROLLED_FLAG = 44
private const val SITTING_FLAG = 24
private const val DASH_COOLDOWN_FLAG = 108
private const val AIMING_FLAG = 88

/** The hurts armour softens on a mob. */
private val ARMOURED_CAUSES = setOf("entity_attack", "projectile", "entity_explosion", "block_explosion", "lightning", "fire", "lava", "thorns")

/** How often a mob drops a piece of gear it came with, and how near an item must be for one that picks things up to take it. */
private const val GEAR_DROP_CHANCE = 0.085f
private const val PICKUP_REACH = 1.0f
private const val IGNITED_FLAG = 10
private const val LEASHED_FLAG = 30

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
private val NIGHT = 13000L until 23000L

/** Gives [mob] what its file's equipment table rolls, as it first appears. */
private fun FlatWorld.gear(mob: Mob, items: ItemStacks, random: Random) {
    val table = mob.traits.equipmentTable?.takeIf { loot[it] != null }
    if (table == null) {
        mob.geared = true
        return
    }
    mob.equip(loot.roll(table, mob.death(), random).mapNotNull { items.of(it.name, it.count, it.data) })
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
 * its `minecraft:shooter` says, as a stray's with slowness.
 */
private fun FlatWorld.mobShoot(mob: Mob, at: FloatArray, random: Random, news: MutableList<MobNews>) {
    val shooter = mob.traits.shooter
    val trident = shooter?.def == "minecraft:thrown_trident"
    if (shooter != null && shooter.def != "minecraft:arrow" && !trident) return
    val speed = shooter?.power?.takeIf { it > 0f } ?: MOB_ARROW_SPEED
    val eye = mob.mover.eye().let { Vec3(it[0], it[1], it[2]) }
    val dx = at[0] - eye.x
    val dz = at[2] - eye.z
    val flat = kotlin.math.hypot(dx, dz)
    if (flat < 1e-6f) return
    val dy = (at[1] - eye.y).toDouble()
    val v2 = (speed * speed).toDouble()
    val gh = MOB_ARROW_GRAVITY * flat
    val disc = v2 * v2 - MOB_ARROW_GRAVITY * (2 * dy * v2 + gh * flat)
    val pitch = if (disc >= 0) {
        val root = kotlin.math.sqrt(disc)
        -Math.toDegrees(minOf(kotlin.math.atan2(v2 - root, gh), kotlin.math.atan2(v2 + root, gh))).toFloat()
    } else {
        -45f
    }
    val yaw = Math.toDegrees(kotlin.math.atan2(-dx, dz).toDouble()).toFloat()
    val aim = lookVector(yaw, pitch)
    val spread = maxOf(0f, AIM_UNCERTAINTY - AIM_PER_DIFFICULTY * difficulty.ordinal) * 0.0075f
    fun off() = (java.util.Random(random.nextLong()).nextGaussian() * spread).toFloat()
    val velocity = Vec3((aim.x + off()) * speed, (aim.y + off()) * speed, (aim.z + off()) * speed)
    val start = Vec3(eye.x + dx / flat, eye.y, eye.z + dz / flat)
    val damage = MOB_ARROW_DAMAGE + MOB_ARROW_PER_DIFFICULTY * difficulty.ordinal
    val potion = shooter?.aux?.takeIf { it > 0 }?.let { it - 1 }
    if (trident) {
        // A drowned's trident flies, but gives nobody anything back; it swings as it throws.
        spawnProjectile(ProjectileKind.TRIDENT, mob.id, start, velocity, item = mob.mainhand ?: return, fromCreative = true)
        news += MobNews(mob, sound = TRIDENT_THROW, doing = MobDoing.SWING)
        return
    }
    spawnProjectile(ProjectileKind.ARROW, mob.id, start, velocity, ArrowShot(damage, returned = false, potion = potion))
    news += MobNews(mob, sound = BOW)
}

/** A mob's sound as it shoots its bow, and throws its trident. */
private const val BOW = "bow"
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
    ;

    /** Whether Kore had it before mobs ran their files, so it starts as Kore's always did, grown or a baby, never by chance. */
    internal val original get() = ordinal <= CHICKEN.ordinal

    /** The spawn egg that makes one. */
    val spawnEgg = "${entity}_spawn_egg"

    companion object {
        /** The kind the game's [entity] is, or null for one Kore doesn't have. */
        fun of(entity: String): MobKind? = entries.find { it.entity == entity }

        /** The kind [spawnEgg] makes, or null if it's no spawn egg of Kore's. */
        fun hatchedFrom(spawnEgg: String): MobKind? = entries.find { it.spawnEgg == spawnEgg }
    }
}

/** What happened to a mob that those around it see: hurt, dying, hearts, as one in love or born has, or a sheep bowing its head to eat grass. */
enum class MobDoing { HURT, DIED, HEARTS, EAT_GRASS, TAME_FAILED, TAMED, SWING }

/**
 * Something a mob did this tick, for those around: a [sound], by the name
 * the game gives it for the mob's kind, something to see, a block it
 * [changed], as a sheep eats grass.
 */
class MobNews(val mob: Mob, val sound: String? = null, val doing: MobDoing? = null, val changed: BlockPos? = null, val hit: Long? = null, val blast: Blast? = null, val took: Long? = null)

/** An explosion a mob set off, as a creeper's: where, how strong, whether it sets fires, and whether it breaks blocks. */
class Blast(val at: Vec3, val power: Float, val fire: Boolean, val breaks: Boolean)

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
) : GoalMob, EntityView {
    private val probeWorld = MobProbeWorld(random, itemTags)
    private val run = DefinedEntity(definition)
    override val brain = Brain()

    var baby = baby
        private set

    override val mover = Mover(run.traits, position.x, position.y, position.z, kind.entity).also {
        it.yaw = yaw
        it.headYaw = yaw
        it.bodyYaw = yaw
    }

    init {
        // Kore's first four start by the groups for a grown one or a baby, as the game's spawn and birth events add them;
        // the others by their file's own spawn event, which may make one a baby.
        val grown = if (!kind.original) EntityDefinition.SPAWNED else if (kind == MobKind.SHEEP) "spawn_adult" else "minecraft:spawn_adult"
        run.init(if (baby) EntityDefinition.BORN else grown, probe())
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

    /** Whether it's tame, by its file's `minecraft:is_tamed`. */
    val tamed get() = traits.flag(TAMED_FLAG)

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

    /** Who tamed it, by their entity ID. */
    var owner: Long? = null
        internal set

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
    val shownMarkers get() = traits.flags + listOfNotNull(SITTING_FLAG.takeIf { sitting }, DASH_COOLDOWN_FLAG.takeIf { dashCooling }, AIMING_FLAG.takeIf { aiming }, IGNITED_FLAG.takeIf { fuse > 0 }, LEASHED_FLAG.takeIf { shownHolder != null })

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

    /** Ticks it's been with no player within its file's least despawn distance. */
    internal var lonely = 0

    /** Who holds its lead: a player, a knot or a mob, by entity ID. */
    var leashHolder: Long? = null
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

    /** Ticks its file's transformation has waited. */
    internal var transformingFor = 0

    /** Ticks left of `minecraft:angry`, null while it isn't. */
    private var angryLeft: Int? = null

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
        // A transformation waits out its delay, shaking, as a zombie that's drowning does.
        transformingFor = if (traits.transformation != null) transformingFor + 1 else 0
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
            angryLeft == null -> angryLeft = (angry.duration + if (angry.delta > 0) cx.random.nextInt(-angry.delta, angry.delta + 1) else 0) * 20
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

    /** Whether it's aiming at its target to shoot, a skeleton's bow raised. */
    private var aiming = false

    override fun aim(on: Boolean) {
        if (aiming == on) return
        aiming = on
        reshaped = true
    }

    override val burning get() = fireTicks > 0
    override val helmeted get() = worn[0] != null

    /** What it holds, as a skeleton its bow, and wears, head to feet, from its file's `minecraft:equipment` or as saved. */
    var mainhand: ItemStack? = null
        private set
    val worn = arrayOfNulls<ItemStack>(4)

    /** Whether it's been given its gear yet: once, the first tick it's in the world, or as it was saved. */
    internal var geared = false

    /** Whether what it holds or wears changed, which those who see it are shown. */
    internal var gearChanged = false

    override val heldItem get() = mainhand?.item?.name ?: AIR_ITEM
    override val armour get() = worn.map { it?.item?.name ?: AIR_ITEM }

    /** Which of its gear it picked up, hand first then head to feet, which it always drops. */
    internal val pickedUp = BooleanArray(5)

    /**
     * Takes up [stack] if it's better than what it has where it would go:
     * armour with more points, or a weapon that hits harder. Returns what it
     * let go of, or [stack] itself if it didn't want it, and null if it took
     * it into an empty place.
     */
    internal fun offer(stack: ItemStack): ItemStack? {
        val slot = armourSlotOf(stack.item.name)
        if (slot != null) {
            val old = worn[slot]
            if (old != null && armourOf(old.item.name).first >= armourOf(stack.item.name).first) return stack
            worn[slot] = stack
            pickedUp[slot + 1] = true
            gearChanged = true
            return old
        }
        // An archer keeps its bow.
        if (mainhand?.item?.name.let { it == "minecraft:bow" || it == "minecraft:crossbow" }) return stack
        if (attackDamage(stack) <= attackDamage(mainhand)) return stack
        val old = mainhand
        mainhand = stack
        pickedUp[0] = true
        gearChanged = true
        return old
    }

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

    /** Tells it the world's difficulty and whether it's day, which its file's filters test. */
    internal fun sense(difficulty: Int, daytime: Boolean) {
        probeWorld.difficulty = difficulty
        probeWorld.daytime = daytime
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
        mover.speedScale = boost?.let { (1f + it.multiplier) * if (sprinting) SPRINT_BOOST else 1f } ?: 1f
    }

    override val identifier get() = kind.entity
    override val state get() = run.state
    override val traits get() = run.traits
    override val riding get() = false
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
    override var colour = colour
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
    val fallsSafely get() = kind.fallsSafely || traits.damageSensor.any { it.cause == "fall" && it.deals == Deals.NO }

    /** What its file turns it into, once a group with `minecraft:transformation` is added: a sheared mooshroom's cow. */
    val transformation get() = traits.transformation

    /** Where it can be hit. */
    internal val box get() = Box.of(position, width, height)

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
        mover.traits = run.traits
        seatsFromTraits()
        // Tamed, a donkey or llama has slots it hadn't wild.
        if (inventorySize() > inventory.size) inventory = inventory.copyOf(inventorySize())
        if (!kind.original && baby != run.traits.baby) {
            baby = run.traits.baby
            growingFor = if (baby) GROW_UP_TICKS else 0
            reshaped = true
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
            run.state.properties.mapIndexedNotNull { i, value ->
                when (value) {
                    is PropValue.Enum -> i to value.index
                    is PropValue.Number -> if (definition.properties[i].kind == PropertyKind.FLOAT) null else i to value.value.toInt()
                }
            }
        }

    /** What a roll of its loot asks of it. */
    internal fun death(byPlayer: Boolean = killedByPlayer) = Death(byPlayer = byPlayer, onFire = fireTicks > 0, baby = baby, colour = colour, variant = variant, markVariant = markVariant)

    /** It as the goals of those about it see it. */
    internal fun kin() = Kin(id, identifier, mover.position.copyOf(), mover.width, mover.height, baby, inLove > 0, !dead, traits.families)

    override fun passesWith(filter: Filter, seen: Seen): Boolean {
        val other = if (seen.mob) {
            Other.Families(seen.families)
        } else {
            Other.Player(object : PlayerView {
                override val heldItem get() = seen.held
            })
        }
        return filter.eval(Probe(this, probeWorld, other))
    }

    /**
     * Moves it along a tick, and all it does over time, a chicken's eggs
     * made with [items], its mind thinking with [minds], adding what those
     * around should see or hear to [news]. Returns whether it's still
     * there, and what its goals did, for the world to carry out.
     */
    internal fun tick(world: FlatWorld, items: ItemStacks, minds: Minds, news: MutableList<MobNews>): List<GoalAct>? {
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
        burnInDaylight(world, minds.random)
        burn(world, news)
        if (dead) return acts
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
        sense(world, cx, news)
        if (mover.controls.hopper.hops != hops) reshaped = true
        if (landed != null && !fallsSafely && landed > SAFE_FALL && world.rules.fallDamage) hurt(ceil(landed - SAFE_FALL), news, cause = "fall")
        settle()
        moved = snapped || !before.contentEquals(mover.position) || turned != Triple(mover.yaw, mover.headYaw, mover.pitch)
        return cx.acts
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

    /** Lava hurts it and sets it burning, and fire sets it burning, which hurts it a point a second, unless it's in water. */
    private fun burn(world: FlatWorld, news: MutableList<MobNews>) {
        val around = world.surroundings(position, height, Vec3(position.x, position.y + height * EYES, position.z))
        val wasBurning = fireTicks > 0
        if (around.lava) {
            if (world.rules.fireDamage) hurt(LAVA_DAMAGE, news, cause = "lava")
            fireTicks = maxOf(fireTicks, LAVA_BURN_TICKS)
        } else if (around.fire > 0) {
            fireTicks = maxOf(fireTicks, FIRE_BURN_TICKS)
        }
        if (around.water) fireTicks = 0
        if (fireTicks > 0) {
            if (fireTicks % BURN_EVERY == 0 && world.rules.fireDamage) hurt(1f, news, cause = "fire_tick")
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
        // What it wears softens a blow, an arrow or a blast, as a player's does.
        val softened = if (cause in ARMOURED_CAUSES && worn.any { it != null }) damageAfter(damage, DamageCause.MOB, worn.toList(), 0) else damage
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
        if (attacker != null) brain.hurtBy = attacker to now
        health = maxOf(0f, health - taken)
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
    fun teleport(at: Vec3) {
        mover.teleport(at.x, at.y, at.z)
        mover.stopNav()
        snapped = true
        moved = true
    }

    /** Falls in love, for [LOVE_TICKS], as fed. */
    internal fun fallInLove() {
        inLove = LOVE_TICKS
        reshaped = true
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

    internal fun shown() {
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
fun FlatWorld.spawnMob(kind: MobKind, position: Vec3, yaw: Float = 0f, baby: Boolean = false, random: Random = Random.Default, variant: Int = climate.farmAnimals): Mob {
    val colour = if (kind == MobKind.SHEEP && !baby) weighted(SHEEP_COLOURS[variant], random) else WHITE
    val voice = if (kind.voices.isEmpty()) 0 else random.nextInt(kind.voices.size)
    return addMob(Mob(newEntityId(), kind, position, yaw, if (kind.climate) variant else 0, voice, baby, colour, mobDefinition(kind), random, itemTags))
}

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
fun FlatWorld.tickMobs(items: ItemStacks, random: Random = Random.Default, players: List<Seen> = emptyList()): List<MobNews> {
    val news = mutableListOf<MobNews>()
    tickLeads(players, Minds(mobTerrain, mobFinder, GoalWorld(players), random), items, random)
    val darkness = skyDarkening()
    val minds = Minds(mobTerrain, mobFinder, GoalWorld(players, mobs.map { it.kin() }, ++mobTicks, skyDarkness = darkness, mobGriefing = rules.mobGriefing), random)
    val day = (time % DAY_TICKS) !in NIGHT
    for (mob in mobs.toList()) {
        mob.sense(difficulty.ordinal, day)
        if (!mob.geared) gear(mob, items, random)
        if (despawned(mob, players, random)) {
            removeMob(mob.id)
            continue
        }
        val acts = mob.tick(this, items, minds, news)
        if (acts == null) {
            // A lead on one that dies drops where it was held: at the knot, if it was tied.
            if (mob.dead && mob.leashHolder != null) dropLead(mob.leashHolder?.let { knots[it] }?.let(::knotAt) ?: mob.position, items, random)
            if (mob.dead) dropLoot(mob, items, random)
            removeMob(mob.id)
            continue
        }
        for (act in acts) carryOut(mob, act, news, random)
        if (rules.mobGriefing && mob.traits.behaviors.any { it.name == "pickup_items" } && !mob.baby) pickUp(mob, news)
        val into = mob.transformation
        if (into != null && !mob.dead && mob.transformingFor >= into.delay) transform(mob)?.let { made ->
            into.sounds.forEach { news += MobNews(made, sound = it) }
        }
    }
    return news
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

/**
 * [mob] becoming what its file's `minecraft:transformation` says, as a
 * sheared mooshroom becomes a cow: the new one stands where it stood,
 * facing its way, as hurt as it was, a baby if it was, and it's gone.
 */
fun FlatWorld.transform(mob: Mob): Mob? {
    val into = mob.transformation ?: return null
    val identifier = into.into.substringBefore('<')
    val kind = MobKind.of(identifier) ?: return null
    removeMob(mob.id)
    val made = addMob(Mob(newEntityId(), kind, mob.position, mob.yaw, mob.climate, mob.voice, mob.baby, mob.colour, mobDefinition(kind)))
    into.into.substringAfter('<', "").removeSuffix(">").takeIf { it.isNotEmpty() }?.let(made::runEvent)
    made.health = minOf(made.maxHealth, mob.health)
    made.despawns = mob.despawns
    if (into.preserveEquipment) made.restoreGear(mob.mainhand, mob.worn.toList())
    return made
}

/** What [mob]'s goals did: breeding with a mate, eating the block under it, or a sound. */
private fun FlatWorld.carryOut(mob: Mob, act: GoalAct, news: MutableList<MobNews>, random: Random) {
    when (act) {
        is GoalAct.Breed -> mobWith(act.partner)?.let { breed(mob, it, news, random) }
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
        // It swings, sounds its attack and hits.
        is GoalAct.Melee -> news += MobNews(mob, sound = ATTACK, doing = MobDoing.SWING, hit = act.target)
        is GoalAct.Shoot -> mobShoot(mob, act.at, random, news)
        is GoalAct.Event -> mob.runEvent(act.name)
        is GoalAct.Raid -> raid(mob, BlockPos(act.x, act.y, act.z), news)
    }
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
        loot.roll(table, mob.death(), random).map { Triple(it.name, it.count, it.data) }
    } else {
        val own = mob.kind.loot.map { it to random.nextInt(it.min, it.max + 1) } +
            listOfNotNull((Loot(woolOf(mob.colour), 1, 1) to 1).takeIf { mob.kind == MobKind.SHEEP && !mob.sheared })
        own.map { (loot, count) -> Triple(if (mob.fireTicks > 0) loot.cooked ?: loot.item else loot.item, count, 0) }
    }
    for ((name, count, data) in drops) {
        if (count <= 0) continue
        val item = items.of(name, count, data) ?: continue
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
    val between = Vec3((mob.position.x + mate.position.x) / 2, maxOf(mob.position.y, mate.position.y), (mob.position.z + mate.position.z) / 2)
    val parent = if (random.nextBoolean()) mob else mate
    val baby = spawnMob(kind, between, mob.yaw, baby = true, random = random, variant = parent.climate)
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

/** [mob] taking up a better weapon or piece of armour lying within reach, letting go of what it had. */
private fun FlatWorld.pickUp(mob: Mob, news: MutableList<MobNews>) {
    val box = mob.box
    for (item in items.toList()) {
        if (item.pickupDelay > 0) continue
        val p = item.position
        if (p.x < box.min[0] - PICKUP_REACH || p.x > box.max[0] + PICKUP_REACH || p.y < box.min[1] - PICKUP_REACH || p.y > box.max[1] + PICKUP_REACH ||
            p.z < box.min[2] - PICKUP_REACH || p.z > box.max[2] + PICKUP_REACH) continue
        val stack = item.stack
        if (stack.count != 1) continue
        val left = mob.offer(stack)
        if (left === stack) continue
        news += MobNews(mob, took = item.id)
        removeItem(item.id)
        left?.let { spawnItem(it, mob.position, Vec3(0f, 0.2f, 0f), pickupDelay = 40) }
        return
    }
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
private val MONSTER_WEIGHTS = listOf(MobKind.ZOMBIE to 100, MobKind.SKELETON to 100, MobKind.SPIDER to 100, MobKind.CREEPER to 100)
private val PACKS = mapOf(MobKind.ZOMBIE to 2..4, MobKind.SKELETON to 1..3, MobKind.SPIDER to 1..2, MobKind.CREEPER to 1..1)

/**
 * Monsters appearing in the dark near the players standing at [players],
 * as the game's spawn rules have them, unless the world's peaceful: now
 * and then a pack of zombies, skeletons, spiders or a creeper, 24 to 44
 * blocks from one of them, on solid ground where no block lights them and
 * the sky, less night, is dim, until fifteen are near. A desert's zombies
 * are mostly husks, and a snowy place's skeletons strays. They despawn
 * when nobody's near.
 */
fun FlatWorld.spawnMonsters(players: List<Vec3>, random: Random = Random.Default): List<Mob> {
    if (difficulty == Difficulty.PEACEFUL) return emptyList()
    val spawned = mutableListOf<Mob>()
    for (player in players) {
        if (random.nextInt(MONSTER_EVERY) != 0) continue
        if (mobs.count { it.despawns && it.position.distanceTo(player) <= CAP_RANGE } >= MONSTER_CAP) continue
        var kind = MobKind.entries[weighted(MONSTER_WEIGHTS.map { it.first.ordinal to it.second }, random)]
        if (kind == MobKind.ZOMBIE && !climate.wet && climate.temperature >= 1.5f && random.nextInt(5) != 0) kind = MobKind.HUSK
        if (kind == MobKind.SKELETON && (climate.snowCover > 0 || climate.temperature < 0.15f) && random.nextInt(5) != 0) kind = MobKind.STRAY
        val angle = random.nextDouble(0.0, 2 * Math.PI)
        val distance = random.nextInt(MONSTER_NEAREST, MONSTER_FURTHEST + 1)
        val centreX = player.x + kotlin.math.cos(angle) * distance
        val centreZ = player.z + kotlin.math.sin(angle) * distance
        val pack = PACKS.getValue(MobKind.entries.first { it == kind || it == MobKind.ZOMBIE && kind == MobKind.HUSK || it == MobKind.SKELETON && kind == MobKind.STRAY })
        repeat(random.nextInt(pack.first, pack.last + 1)) {
            val x = kotlin.math.floor(centreX).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
            val z = kotlin.math.floor(centreZ).toInt() + random.nextInt(-PACK_SPREAD, PACK_SPREAD + 1)
            val (ground, wet) = darkGround(x, kotlin.math.floor(player.y).toInt(), z) ?: return@repeat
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
 * The height of solid ground in the column [x], [z], near [y], dark enough
 * for a monster above it, and whether it's under water at least two deep,
 * where the drowned appear, or null if there's none.
 */
private fun FlatWorld.darkGround(x: Int, y: Int, z: Int): Pair<Int, Boolean>? {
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
        return (height to (water >= 2)).takeIf { blockLightAt(above) == 0 && internalLightAt(above) <= MONSTER_LIGHT }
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
