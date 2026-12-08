package org.koremc.world

import org.koremc.registry.ItemStacks
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

/** How much faster a mob falls each tick, how much of its fall the air takes, and how much of its slide it keeps, in the air and on the ground before the block's own friction. */
private const val MOB_GRAVITY = 0.08
private const val MOB_DRAG = 0.98
private const val MOB_SLIDE = 0.91

/** How much of its fall a chicken keeps each tick as it flaps, which floats it down. */
private const val CHICKEN_FLAP = 0.6

/** How much of its speed a mob keeps each tick in water or lava, and how much faster it sinks. */
private const val MOB_SWIM_DRAG = 0.8
private const val MOB_SINKING = 0.02

/** How far below the world a mob falls before it's gone. */
private const val MOB_VOID_DEPTH = 64

/** How long after a hurt a mob takes no more of the same, in ticks, as Bedrock has it: half a second. */
private const val MOB_GRACE = 10

/** How long a mob lies dying before it's gone, in ticks: a second. */
private const val DYING_TICKS = 20

/** How hard a hit knocks a mob back, across and up, in blocks a tick. */
private const val MOB_KNOCKBACK = 0.4f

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

/** How long a fed mob stays in love, how long after breeding before it can again, and how far it finds a mate. */
const val LOVE_TICKS = 600
const val BREED_COOLDOWN = 6000
private const val MATE_RANGE = 8.0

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
 * The mobs Kore has, the game's farm animals, as their entity files have
 * them: the entity, its name, its health, how wide and tall a grown one
 * is, whether it comes in its climate's variant, the voices it may have,
 * what it eats, to breed or grow, and what it drops when it dies. A baby
 * is half the size, and drops nothing.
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
    ;

    /** The spawn egg that makes one. */
    val spawnEgg = "${entity}_spawn_egg"

    companion object {
        /** The kind the game's [entity] is, or null for one Kore doesn't have. */
        fun of(entity: String): MobKind? = entries.find { it.entity == entity }

        /** The kind [spawnEgg] makes, or null if it's no spawn egg of Kore's. */
        fun hatchedFrom(spawnEgg: String): MobKind? = entries.find { it.spawnEgg == spawnEgg }
    }
}

/** What happened to a mob that those around it see: hurt, dying, or hearts, as one in love or born has. */
enum class MobDoing { HURT, DIED, HEARTS }

/** Something a mob did this tick, for those around: a [sound], by the name the game gives it for the mob's kind, or something to see. */
class MobNews(val mob: Mob, val sound: String? = null, val doing: MobDoing? = null)

/**
 * A mob, one of the game's farm animals, standing still, as Kore gives them
 * no minds of their own yet: of [kind], from its [climate], by its place
 * in [CLIMATE_VARIANTS], speaking in its [voice], by its place among its
 * kind's, a [baby] or grown, and a sheep [colour]ed, by its place in
 * [COLOURS]. [position] is the middle of its feet, and [velocity] is in
 * blocks a tick. It falls and is knocked about, is hurt and dies, burns,
 * grows up, falls in love and breeds, and a chicken lays eggs.
 */
class Mob(
    val id: Long,
    val kind: MobKind,
    position: Vec3,
    var yaw: Float,
    val climate: Int = 0,
    val voice: Int = 0,
    baby: Boolean = false,
    colour: Int = WHITE,
) {
    var position = position
        private set
    var velocity = Vec3(0f, 0f, 0f)
        private set
    var onGround = false
        private set
    var health = kind.maxHealth
        internal set
    var baby = baby
        private set

    /** How long until a baby grows up, in ticks. */
    var growingFor = if (baby) GROW_UP_TICKS else 0
        internal set
    var colour = colour
        internal set
    var sheared = false
        internal set

    /** How long it stays in love, in ticks, and how long until it can breed again. */
    var inLove = 0
        internal set
    var breedCooldown = 0
        internal set

    /** How long until a chicken lays its next egg. */
    internal var eggIn = EGG_WAIT + Random.nextInt(EGG_WAIT_MORE)

    /** How long it burns, in ticks. */
    var fireTicks = 0
        internal set

    /** How far it's fallen since it last stood on something. */
    internal var fallDistance = 0f

    /** How long since it was last hurt, in ticks, and by how much, which a hit in the grace after it must beat. */
    private var sinceHurt = MOB_GRACE
    private var lastDamage = 0f

    /** The player who last hit it, and when, by its age, so it drops experience only for them. */
    private var hitByPlayerAt = -PLAYER_KILL_TICKS.toLong()
    private var age = 0L

    /** How long it's lain dying, in ticks, or -1 while it's alive. */
    var dying = -1
        private set
    val dead get() = dying >= 0

    private var ambientIn = AMBIENT_WAIT + Random.nextInt(AMBIENT_WAIT_MORE)

    /** Whether it moved in the last tick, so those who see it need to hear where it is now, and whether it was put there at once. */
    var moved = false
        private set
    var snapped = false
        private set

    /** Whether what's shown of it, its size, wool, colour, love or fire, changed in the last tick. */
    var reshaped = false
        internal set

    /** How big it is: half the size for a baby. */
    val scale get() = if (baby) 0.5f else 1f
    val width get() = kind.width * scale
    val height get() = kind.height * scale

    /** Where it can be hit. */
    internal val box get() = Box.of(position, width, height)

    /** Whether the sheep's wool can be sheared, the cow milked, or it bred: only grown ones. */
    val grown get() = !baby

    /** Whether it can be fed to fall in love: grown, alive, not in love already, and not waiting to breed again. */
    val canFallInLove get() = grown && !dead && inLove == 0 && breedCooldown == 0

    /**
     * Moves it along a tick, and all it does over time, a chicken's eggs
     * made with [items], adding what those around should see or hear to
     * [news]. Returns whether it's still there.
     */
    internal fun tick(world: FlatWorld, items: ItemStacks, news: MutableList<MobNews>): Boolean {
        age++
        news += queued
        queued.clear()
        if (dead) return ++dying < DYING_TICKS
        if (position.y < MIN_Y - MOB_VOID_DEPTH) return false
        sinceHurt++
        fall(world, news)
        if (dead) return true
        burn(world, news)
        if (dead) return true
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
        return true
    }

    /** Falls and slides a tick, landing hurts it if it fell far, unless it's a chicken. */
    private fun fall(world: FlatWorld, news: MutableList<MobNews>) {
        val wet = world.isWet(position.toBlockPos()) || world.liquidAt(position.toBlockPos()) != null
        var vx = velocity.x.toDouble()
        var vy = velocity.y - if (wet) MOB_SINKING else MOB_GRAVITY
        var vz = velocity.z.toDouble()
        if (kind == MobKind.CHICKEN && !onGround && vy < 0) vy *= CHICKEN_FLAP
        val start = position
        val travelled = world.move(box, vx, vy, vz)
        val landed = vy < 0 && travelled.stoppedY
        if (travelled.stoppedY) vy = 0.0
        if (travelled.stoppedX) vx = 0.0
        if (travelled.stoppedZ) vz = 0.0
        position = travelled.box.bottom()
        val dropped = start.y - position.y
        if (wet) {
            fallDistance = 0f
        } else if (dropped > 0) {
            fallDistance += dropped
        }
        if (landed) {
            if (!kind.fallsSafely && fallDistance > SAFE_FALL && world.rules.fallDamage) hurt(ceil(fallDistance - SAFE_FALL), news)
            fallDistance = 0f
        }
        onGround = landed
        val slide = when {
            wet -> MOB_SWIM_DRAG
            onGround -> MOB_SLIDE * world.frictionUnder(travelled.box)
            else -> MOB_SLIDE
        }
        val drag = if (wet) MOB_SWIM_DRAG else MOB_DRAG
        velocity = Vec3((vx * slide).toFloat(), (vy * drag).toFloat(), (vz * slide).toFloat()).settled()
        moved = position != start || snapped
    }

    /** Lava hurts it and sets it burning, and fire sets it burning, which hurts it a point a second, unless it's in water. */
    private fun burn(world: FlatWorld, news: MutableList<MobNews>) {
        val around = world.surroundings(position, height, Vec3(position.x, position.y + height * EYES, position.z))
        val wasBurning = fireTicks > 0
        if (around.lava) {
            if (world.rules.fireDamage) hurt(LAVA_DAMAGE, news)
            fireTicks = maxOf(fireTicks, LAVA_BURN_TICKS)
        } else if (around.fire > 0) {
            fireTicks = maxOf(fireTicks, FIRE_BURN_TICKS)
        }
        if (around.water) fireTicks = 0
        if (fireTicks > 0) {
            if (fireTicks % BURN_EVERY == 0 && world.rules.fireDamage) hurt(1f, news)
            fireTicks--
        }
        if ((fireTicks > 0) != wasBurning) reshaped = true
    }

    /**
     * Hurts it by [damage]: in the grace after its last hurt only by as much
     * more as this is, if more. Hurt by a player, [byPlayer], it drops its
     * experience if it dies soon. Returns whether it was hurt.
     */
    internal fun hurt(damage: Float, news: MutableList<MobNews>, byPlayer: Boolean = false): Boolean {
        if (dead || damage <= 0) return false
        val fresh = sinceHurt >= MOB_GRACE
        val taken = if (fresh) damage else damage - lastDamage
        if (taken <= 0) return false
        if (fresh) {
            sinceHurt = 0
            lastDamage = damage
        } else {
            lastDamage = damage
        }
        if (byPlayer) hitByPlayerAt = age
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
        velocity = Vec3(
            (velocity.x / 2 + dx / across * strength).toFloat(),
            minOf(MOB_KNOCKBACK, velocity.y / 2 + MOB_KNOCKBACK),
            (velocity.z / 2 + dz / across * strength).toFloat(),
        )
    }

    /** Sets it moving at [velocity], as it was saved. */
    internal fun knockedTo(velocity: Vec3) {
        this.velocity = velocity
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
        position = at
        velocity = Vec3(0f, 0f, 0f)
        snapped = true
        moved = true
    }

    /** Falls in love, for [LOVE_TICKS], as fed. */
    internal fun fallInLove() {
        inLove = LOVE_TICKS
        reshaped = true
    }

    /** Feeds a baby, which grows a tenth of the way up. */
    internal fun feedBaby() {
        growingFor -= FED_GROWTH
        if (growingFor <= 0) growUp()
    }

    private fun growUp() {
        baby = false
        growingFor = 0
        reshaped = true
    }

    /** Puts back what it was doing as it was saved: its health, how long until a baby grows up, its wool, its love and its fire. */
    internal fun restore(health: Float, growingFor: Int, sheared: Boolean, inLove: Int, breedCooldown: Int, fireTicks: Int) {
        this.health = health.coerceIn(0f, kind.maxHealth).takeIf { it > 0 } ?: kind.maxHealth
        if (baby) this.growingFor = growingFor.coerceIn(1, GROW_UP_TICKS)
        this.sheared = sheared
        this.inLove = inLove.coerceAtLeast(0)
        this.breedCooldown = breedCooldown.coerceAtLeast(0)
        this.fireTicks = fireTicks.coerceAtLeast(0)
    }

    /** Lets the next tick go by without telling anyone it moved or changed. */
    internal fun shown() {
        moved = false
        snapped = false
        reshaped = false
    }

    companion object {
        /** How high up a mob its eyes are, as a share of its height. */
        private const val EYES = 0.85f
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

/** A velocity with what's too slow to notice taken out, so a mob at rest stops. */
private fun Vec3.settled(): Vec3 = Vec3(if (kotlin.math.abs(x) < 0.003f) 0f else x, y, if (kotlin.math.abs(z) < 0.003f) 0f else z)

/**
 * A new mob of [kind] at [position], facing [yaw], as one appears in the
 * world: of the world's climate, or the [variant] given, by its place in
 * [CLIMATE_VARIANTS], if its kind comes in one, speaking in one of its
 * voices, and a sheep in its climate's colours, a [baby] or grown.
 */
fun FlatWorld.spawnMob(kind: MobKind, position: Vec3, yaw: Float = 0f, baby: Boolean = false, random: Random = Random.Default, variant: Int = climate.farmAnimals): Mob {
    val colour = if (kind == MobKind.SHEEP && !baby) weighted(SHEEP_COLOURS[variant], random) else WHITE
    val voice = if (kind.voices.isEmpty()) 0 else random.nextInt(kind.voices.size)
    return addMob(Mob(newEntityId(), kind, position, yaw, if (kind.climate) variant else 0, voice, baby, colour))
}

private fun weighted(choices: List<Pair<Int, Int>>, random: Random): Int {
    var roll = random.nextInt(choices.sumOf { it.second })
    for ((choice, weight) in choices) {
        roll -= weight
        if (roll < 0) return choice
    }
    return choices.first().first
}

/**
 * Moves every mob along a tick, and all they do over time: those that
 * died lie a moment, then drop what they drop and are gone, and those in
 * love near another of their kind in love breed. Returns what those
 * around should see and hear.
 */
fun FlatWorld.tickMobs(items: ItemStacks, random: Random = Random.Default): List<MobNews> {
    val news = mutableListOf<MobNews>()
    for (mob in mobs.toList()) {
        if (mob.tick(this, items, news)) continue
        if (mob.dead) dropLoot(mob, items, random)
        removeMob(mob.id)
    }
    breed(news, random)
    return news
}

/** What [mob], dead, drops, unless the game rule says no: its loot, cooked if it burned, and experience if a player killed it. Babies drop nothing. */
private fun FlatWorld.dropLoot(mob: Mob, items: ItemStacks, random: Random) {
    if (mob.baby || !rules.doMobLoot) return
    val drops = mob.kind.loot.map { it to random.nextInt(it.min, it.max + 1) } +
        listOfNotNull((Loot(woolOf(mob.colour), 1, 1) to 1).takeIf { mob.kind == MobKind.SHEEP && !mob.sheared })
    for ((loot, count) in drops) {
        if (count <= 0) continue
        val item = items.of(if (mob.fireTicks > 0) loot.cooked ?: loot.item else loot.item, count) ?: continue
        spawnItem(item, mob.position, Vec3(random.nextDouble(-0.1, 0.1).toFloat(), 0.2f, random.nextDouble(-0.1, 0.1).toFloat()), pickupDelay = 10)
    }
    if (mob.killedByPlayer) dropExperience(mob.position, random.nextInt(1, 4))
}

/** The wool of the colour numbered [colour]. */
fun woolOf(colour: Int) = "minecraft:${COLOURS.getOrElse(colour) { COLOURS[WHITE] }}_wool"

/**
 * Mobs in love finding a mate: one of their kind, in love too, within
 * eight blocks. The two have a baby between them, from one or the other's
 * climate, and a sheep the colour of one or the other, and won't again for
 * five minutes, and experience pops out for whoever fed them.
 */
private fun FlatWorld.breed(news: MutableList<MobNews>, random: Random) {
    val loving = mobs.filter { it.inLove > 0 && it.grown && !it.dead }
    val paired = HashSet<Long>()
    for (mob in loving) {
        if (mob.id in paired) continue
        val mate = loving.firstOrNull { it !== mob && it.kind == mob.kind && it.id !in paired && it.position.distanceTo(mob.position) <= MATE_RANGE } ?: continue
        paired += mob.id
        paired += mate.id
        for (parent in listOf(mob, mate)) {
            parent.inLove = 0
            parent.breedCooldown = BREED_COOLDOWN
            parent.reshaped = true
        }
        val between = Vec3((mob.position.x + mate.position.x) / 2, maxOf(mob.position.y, mate.position.y), (mob.position.z + mate.position.z) / 2)
        val parent = if (random.nextBoolean()) mob else mate
        val baby = spawnMob(mob.kind, between, mob.yaw, baby = true, random = random, variant = parent.climate)
        baby.colour = (if (random.nextBoolean()) mob else mate).colour
        news += MobNews(baby, doing = MobDoing.HEARTS)
        dropExperience(between, random.nextInt(1, 8))
    }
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
