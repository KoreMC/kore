package org.koremc.entity

import kotlin.math.abs
import kotlin.random.Random

/*
 * A mob's goals, as Basalt ports the game's goal selector: each
 * `minecraft:behavior.*` component is a goal with a priority, lower first.
 * Target goals run first, then the rest. A goal starts when no running goal
 * it shares a control with (moving, looking, jumping) outranks it, and
 * stops when it can't go on or a better one needs its controls.
 */

/** The controls a goal takes. */
const val MOVE = 1
const val LOOK = 2
const val JUMP = 4

/** How far a goal tilts a mob's head up or down a tick as it looks at something. */
internal const val MAX_HEAD_PITCH = 40f
private const val LAND_TRIES = 10
private const val SCORE_FLOOR = -99999f
private const val DEGREES = 57.295_776f

/** A player, or another mob, as a mob's goals see them. */
data class Seen(
    val id: Long,
    val feet: FloatArray,
    val width: Float = 0.6f,
    val height: Float = 1.8f,
    /** How high its eyes are above its feet. */
    val eyeHeight: Float = 1.62f,
    /** What they hold, and what's in their offhand, by item name. */
    val held: String = AIR,
    val offhand: String = AIR,
    /** Alive and not a spectator, so mobs look at and follow them. */
    val visible: Boolean = true,
    val health: Float = 20f,
    /** A player's sprinting, sneaking, riding, and in spectator, as an armadillo's sensor asks. */
    val sprinting: Boolean = false,
    val sneaking: Boolean = false,
    val riding: Boolean = false,
    val spectator: Boolean = false,
    /** A player swimming, and how they move a tick, as a dolphin swimming beside them reads. */
    val swimming: Boolean = false,
    val motion: FloatArray = FloatArray(3),
    /** Its pitch and yaw, which a tempted mob that scares reads. */
    val pitch: Float = 0f,
    val yaw: Float = 0f,
    /** A mob, not a player. */
    val mob: Boolean = false,
    /** A player in creative, whom monsters leave be. */
    val creative: Boolean = false,
    /** Who they are, across sessions, by their UUID, which a lead they hold is saved by. */
    val uuid: String = "",
    /** The parrots on a player's shoulders. */
    val shoulders: Int = 0,
    /** What a player holds carries Silk Touch. */
    val silkTouch: Boolean = false,
    /** The effects on them, by name, which a witch picks its potion by. */
    val effects: Set<String> = emptySet(),
    /** What a player wears, head to feet, by name, which a piglin's gold armour test asks. */
    val armour: List<String> = emptyList(),
    /** A player has a chest or another container open. */
    val containerOpen: Boolean = false,
    /** Its families, as `is_family` tests them: a player's is `player`. */
    val families: List<String> = if (mob) emptyList() else listOf("player"),
    /**
     * A player's fights, as their pets' owner goals read them: the mob that
     * last hurt them, the one they last hit, and a count of their hits that
     * tells a new one.
     */
    val hurtBy: Long? = null,
    val hurtMob: Long? = null,
    val hits: Int = 0,
) {
    val eye get() = floatArrayOf(feet[0], feet[1] + eyeHeight, feet[2])
}

/** Another mob as the breed and follow-parent goals see it. */
data class Kin(
    val id: Long,
    /** The identifier it runs as. */
    val kind: String,
    val feet: FloatArray,
    val width: Float,
    val height: Float,
    val baby: Boolean = false,
    val inLove: Boolean = false,
    /** It could breed now: grown, and its breeding cooldown over. */
    val ready: Boolean = true,
    /** Its families, as `is_family` tests them. */
    val families: List<String> = emptyList(),
    /** Whether it's alive. */
    val alive: Boolean = true,
    /** Its `minecraft:rideable`, and how many ride it, for a mob looking for a mount. */
    val rideable: Rideable? = null,
    val riders: Int = 0,
    val inWater: Boolean = false,
    /** Its target, which the mount it rides walks after. */
    val target: Long? = null,
    val health: Float = 1f,
    /** Its flock, as one looking for a flock to join sees it. */
    val flock: FlockPeer? = null,
    /** The mob it rides, if one. */
    val vehicle: Long? = null,
    /** It's on a lead. */
    val leashed: Boolean = false,
    /** How many more of an item, by name, it wants than it holds in its hand, from its shareables; none, and it wants nothing. */
    val wants: ((String) -> Int)? = null,
    /** Whether it's chasing another at play. */
    val chasing: Boolean = false,
    /** How many of its kind its `minecraft:group_size` counts about it, itself too. */
    val group: Int = 1,
) {
    /** It as goals see it, made once and kept, since every mob about may look at it each tick. */
    fun seen() = seen

    private val seen by lazy(LazyThreadSafetyMode.NONE) { Seen(id, feet, width, height, height * 0.85f, mob = true, families = families, health = if (alive) health else 0f) }
}

/** Something a goal has the world do. */
sealed interface GoalAct {
    /** `behavior.breed`'s couple are close enough: they have a baby. */
    data class Breed(val partner: Long) : GoalAct
    /** `behavior.eat_block` bows its head to eat: the eat-grass actor event. */
    data object EatGrass : GoalAct
    /** `behavior.eat_block` eats a block, leaving [replace] in its place. */
    data class Eat(val x: Int, val y: Int, val z: Int, val replace: String) : GoalAct
    /** `behavior.melee_attack` hits [target]. */
    /** A hit at [target]; a box attack's starts its anger over, as BDS shows: an enderman stays angry while it keeps hitting. */
    data class Melee(val target: Long, val boxed: Boolean = false) : GoalAct
    /** `behavior.guardian_attack`'s charged beam on [target]: the attack damage, then magic damage, more on hard and for an elder. */
    data class GuardianBeam(val target: Long, val magic: Int, val hardExtra: Int, val elderExtra: Int) : GoalAct
    /** An actor event the mob plays, by its number, as a guardian's beam sound. */
    data class ActorEvent(val event: Int) : GoalAct
    /** `behavior.ranged_attack` shoots at the point [at], the middle of its target, [target]; `behavior.fire_at_target` shoots [def], rather than what its `minecraft:shooter` shoots. */
    data class Shoot(val at: FloatArray, val target: Long, val def: String? = null) : GoalAct
    /** `behavior.admire_item` starting, holding up what it admires in its other hand, or stopping, putting it away. */
    data class Admire(val on: Boolean) : GoalAct
    /** `behavior.barter`: its barter table's loot thrown out. */
    data object Barter : GoalAct
    /** `behavior.charge_held_item` loaded the crossbow in its hand with [ammo]; null for a shot that emptied it. */
    data class LoadCrossbow(val ammo: String?) : GoalAct
    /** A sound at the middle of its box, of no mob's, as a crossbow loading. */
    data class LevelSound(val name: String) : GoalAct
    /** A sound event, by name, at the mob. */
    data class Sound(val name: String) : GoalAct
    /** A particle effect, by name, at the mob. */
    data class Particle(val name: String) : GoalAct
    /** The follow-flock goal joins a flock near it. */
    data object JoinFlock : GoalAct
    /** An event of the mob's file, by name, as sitting down runs `minecraft:start_sitting`. */
    data class Event(val name: String) : GoalAct
    /** `behavior.take_block` picks up the block at a spot, as an enderman does. */
    data class TakeBlock(val x: Int, val y: Int, val z: Int) : GoalAct
    /** `behavior.place_block` puts what it carries down at a spot. */
    data class PlaceBlock(val x: Int, val y: Int, val z: Int) : GoalAct
    /** `behavior.silverfish_merge_with_stone` hides in the block at a spot, which turns [infested]. */
    data class Hide(val x: Int, val y: Int, val z: Int, val infested: String) : GoalAct
    /** `behavior.silverfish_wake_up_friends` calls out the silverfish hiding around a spot. */
    data class WakeFriends(val x: Int, val y: Int, val z: Int) : GoalAct
    /** `behavior.skeleton_horse_trap` springs for the player [player]. */
    data class SpringTrap(val player: Long) : GoalAct
    /** It's gone, as a trap horse whose time ran out. */
    data object Vanish : GoalAct
    /** `behavior.find_mount` gets on the mob [vehicle]. */
    data class Ride(val vehicle: Long) : GoalAct
    /** `behavior.raid_garden` eats from the crop at a block: it grows back a stage. */
    data class Raid(val x: Int, val y: Int, val z: Int) : GoalAct
    /** `behavior.stomp_turtle_egg` jumps on the egg at a block: a thud on the [beat], cracks once it's begun, and it [broken]. */
    data class StompEgg(val x: Int, val y: Int, val z: Int, val beat: Boolean, val crack: Boolean, val broken: Boolean) : GoalAct
    /** `behavior.eat_mob`'s tongue pulls [target] in at [velocity]. */
    data class Pull(val target: Long, val velocity: FloatArray) : GoalAct
    /** `behavior.eat_mob` ate [prey]: it's gone, and [table] is rolled at [at]. */
    data class EatPrey(val prey: Long, val table: String?, val at: FloatArray) : GoalAct
    /** `behavior.lay_egg` lays [block] at a spot: a turtle egg with [count] + 1 eggs. */
    data class LayEgg(val x: Int, val y: Int, val z: Int, val block: String, val count: Int) : GoalAct
    /** An effect on the mob itself, as `play_dead`'s regeneration. */
    data class Effect(val id: Int, val ticks: Int, val amplifier: Int = 0) : GoalAct
    /** The block-breaking particles of the block at a spot, as `lay_egg` digs. */
    data class Dust(val x: Int, val y: Int, val z: Int) : GoalAct
    /** `behavior.ram_attack` hits [target], pushing it [power] along the ram's way, [dx] and [dz], and up by [lift], to at most [cap]. */
    data class Ram(val target: Long, val dx: Float, val dz: Float, val power: Float, val lift: Float, val cap: Float) : GoalAct
    /** A goat's horn breaks off against what it rammed, dropping at [at]. */
    data class DropHorn(val at: FloatArray) : GoalAct
    /** `behavior.pickup_items` takes [count] of the item [item] off the ground, for `equip_item` to put on. */
    data class TakeItem(val item: Long, val count: Int, val store: Boolean = false, val toHand: Boolean = true) : GoalAct
    /** `behavior.equip_item` puts on what it took, dropping what was in its place. */
    data object Equip : GoalAct
    /** The eating effect of what it holds, as a fox or a panda chews. */
    data object Chew : GoalAct
    /** It's done eating what it holds: one of it is gone. */
    data object EatHeld : GoalAct
    /** It drops what it holds, as a panda done snacking does. */
    data object DropHeld : GoalAct
    /** A panda's snack: one of the item [item] off the ground into its paw. */
    data class Snatch(val item: Long) : GoalAct
    /** A panda's sneeze: its particle at [at], [jumpers] jump, and [table] drops, if one. */
    data class Sneeze(val at: FloatArray, val jumpers: List<Long>, val table: String?) : GoalAct
    /** A trigger aimed at the block at a place, which only a beehive takes: a bee going in. */
    data class BlockEvent(val x: Int, val y: Int, val z: Int, val event: String) : GoalAct
    /** `minecraft:grows_crop` grows the crop at a place a stage. */
    data class GrowCrop(val x: Int, val y: Int, val z: Int) : GoalAct
    /** It takes a share out of its inventory into its hand. */
    data class HoldShare(val offer: ShareOffer) : GoalAct
    /** It puts what it holds back in its inventory, a share it didn't throw. */
    data object StowHeld : GoalAct
    /** It throws what it holds towards a point, as a villager sharing food. */
    data class ThrowHeld(val toward: FloatArray) : GoalAct
    /** A farmer breaks the grown crop at a block, which drops what it grew. */
    data class Harvest(val x: Int, val y: Int, val z: Int) : GoalAct
    /** A farmer plants the seed in a slot of its inventory at a block, on farmland. */
    data class Plant(val x: Int, val y: Int, val z: Int, val slot: Int) : GoalAct
    /** A farmer uses the bone meal in a slot of its inventory on the crop at a block. */
    data class Fertilize(val x: Int, val y: Int, val z: Int, val slot: Int) : GoalAct
    /** It opens or shuts the door at a block, as `annotation.open_door` has it. */
    /** `minecraft:spawn_entity`'s entry [entry] brings its mobs, as a wandering trader its llamas. */
    data class Bring(val entry: Int) : GoalAct

    data class ToggleDoor(val x: Int, val y: Int, val z: Int) : GoalAct
    /** `behavior.make_love`'s pair have a baby, beside [partner]. */
    data class VillagerBaby(val partner: Long) : GoalAct
    /** A farmer's use of the composter at a block: emptying it if full and it may, then filling it with [count] from its inventory's [slot], making [sound]. */
    data class Compost(val x: Int, val y: Int, val z: Int, val empty: Boolean, val slot: Int?, val count: Int, val sound: String) : GoalAct
    /** One of everything it carries thrown towards [to], at [force], [up] times that upwards, with now and then [sound]. */
    class ThrowAll(val to: FloatArray, val force: Float, val up: Float, val sound: String) : GoalAct
}

/** The world as a mob's goals see it this tick. */
class GoalWorld(
    val players: List<Seen> = emptyList(),
    val kin: List<Kin> = emptyList(),
    val tick: Long = 0,
    /** How far night has darkened the sky, 0 to 11. */
    val skyDarkness: Int = 0,
    val nether: Boolean = false,
    /** Whether mobs may change blocks, as the mobGriefing game rule has it. */
    val mobGriefing: Boolean = true,
    /** A thunderstorm's on, its thunder past 0.9, as a panda hides from. */
    val thundering: Boolean = false,
    /** It's raining, which keeps villagers from working out in it. */
    val raining: Boolean = false,
    /** The world's on peaceful, where a hoglin leaves players be. */
    val peaceful: Boolean = false,
) {
    /** The mobs by ID, as goals look them up, made the first time one asks. */
    private val kinById by lazy(LazyThreadSafetyMode.NONE) { HashMap<Long, Kin>(kin.size * 2).also { map -> kin.forEach { map.putIfAbsent(it.id, it) } } }

    fun find(id: Long): Seen? = players.firstOrNull { it.id == id } ?: kinById[id]?.seen()
    fun kin(id: Long): Kin? = kinById[id]

    /** Where each mob is in [kin], by the column of [KIN_CELL] blocks its feet were in at the start of the tick. */
    private val kinCells by lazy(LazyThreadSafetyMode.NONE) {
        HashMap<Long, MutableList<Int>>().also { map ->
            kin.forEachIndexed { i, it -> map.getOrPut(cellKey(cellOf(it.feet[0]), cellOf(it.feet[2]))) { ArrayList(4) }.add(i) }
        }
    }

    /** How far past a search's reach the cells go: a mob's own width, and how far it may have moved since. */
    private val kinMargin by lazy(LazyThreadSafetyMode.NONE) { (kin.maxOfOrNull { it.width } ?: 0f) / 2 + KIN_DRIFT }

    /**
     * The mobs that may be within [reach] of [at] across, in [kin]'s order:
     * those in the columns around it, which callers still test for distance.
     * A search of a handful of mobs, or one reaching most of them, looks at all.
     */
    fun kinNear(at: FloatArray, reach: Float): List<Kin> {
        if (kin.size <= KIN_SCAN) return kin
        val r = reach + kinMargin
        val (x0, x1) = cellOf(at[0] - r) to cellOf(at[0] + r)
        val (z0, z1) = cellOf(at[2] - r) to cellOf(at[2] + r)
        if ((x1 - x0 + 1).toLong() * (z1 - z0 + 1) > kinCells.size) return kin
        val picked = ArrayList<Int>()
        for (x in x0..x1) for (z in z0..z1) kinCells[cellKey(x, z)]?.let(picked::addAll)
        picked.sort()
        return picked.map { kin[it] }
    }

    private companion object {
        const val KIN_CELL = 16
        const val KIN_DRIFT = 2f
        const val KIN_SCAN = 64

        fun cellOf(v: Float) = Math.floorDiv(kotlin.math.floor(v).toInt(), KIN_CELL)
        fun cellKey(x: Int, z: Int) = (x.toLong() shl 32) or (z.toLong() and 0xFFFFFFFFL)
    }
}

/** What a mob's goals work with: the blocks, the world, chance, the pathfinder, and where what they do goes. */
class GoalContext(
    val terrain: Terrain,
    val world: GoalWorld,
    val random: Random,
    val finder: PathFinder,
    val acts: MutableList<GoalAct> = ArrayList(),
)

/**
 * A mob as its goals act on it. Kore's mobs give their own: how they move,
 * what they've been through, and their breeding.
 */
interface GoalMob {
    val id: Long
    /** The identifier it runs as. */
    val identifier: String
    val mover: Mover
    val brain: Brain
    val traits: Traits get() = mover.traits
    val loving: Boolean get() = false
    /** Ticks before it can breed again. */
    val breedCooldown: Int get() = 0
    /** Something rides it, or it rides something. */
    val ridden: Boolean get() = false
    val riding: Boolean get() = false
    /** Ticks since it last had a player near, as the game's no-action time. */
    val idle: Int get() = 0
    /** Who rides it, first rider first. */
    val seated: List<Rider> get() = emptyList()

    /** What it holds in its main hand, `minecraft:air` for nothing. */
    val heldItem: String get() = AIR
    /** Levitation is on it, which no swim goal runs under. */
    val levitating: Boolean get() = false
    /** Resting, the actor flag a bat or a cat rests by, which `float_wander` waits out. */
    val resting: Boolean get() = false
    /** A squid's swim, which its goals set and its step follows. */
    val squidSwim: SquidSwim? get() = null
    /** Its flock, with `minecraft:flocking`. */
    val flock: Flock? get() = null
    /** Its variant, mark variant and colours, which `match_variants` compares. */
    val looks: List<Int> get() = emptyList()

    /** Whether it sits, as a camel does, and its sitting down or getting up. */
    val sitting: Boolean get() = false
    /** The player trading with it, by entity ID, as a villager's window has them. */
    val tradingWith: Long? get() = null
    /** Its village state, with `minecraft:dweller`. */
    val dweller: Dweller? get() = null
    /** Another mob of its world, by entity ID, as a villager's partner. */
    fun mob(id: Long): GoalMob? = null
    /** Whether it has food enough to breed, as a villager: three bread, or twelve carrots, potatoes or beetroots. */
    val hasBreedFood: Boolean get() = false
    /** Eats the food it breeds with. */
    fun eatBreedFood() {}
    /** The last slot of its inventory with something compostable, of which it has more than [keep], and how many more. */
    fun compostable(keep: Int): Pair<Int, Int>? = null
    /** What it may share, with `minecraft:shareables`: with an empty hand some of each kind of item in its inventory it has too much of, else what it holds. */
    fun shareOffers(): List<ShareOffer> = emptyList()
    /** Whether it's chasing another at play, which another at play won't chase. */
    var chasing: Boolean
        get() = false
        set(_) {}
    /** How many trade offers it has, as `trade_interest` scans them. */
    val offerCount: Int get() = 0
    /** Offer [index]'s sell item, as a key that tells one from another, while it's in stock, unlocked, and buys [held] first; else null. */
    fun offerSelling(index: Int, held: String): String? = null
    /** Holds up offer [index]'s sell item, or with null nothing, as `trade_interest` shows it. */
    fun carryOffer(index: Int?) {}
    /** The first slot of its inventory holding one of [names]. */
    fun slotOf(names: Set<String>): Int? = null
    /** Heals it all the way, as a night's sleep does. */
    fun healFully() {}
    /** Its health now. */
    val healthNow: Float get() = 1f
    /** Its air, in ticks, which `swim_up_for_breath` watches. */
    val air: Int get() = 300
    /** Its home block, with `minecraft:home`. */
    var home: IntArray?
        get() = null
        set(_) {}
    /** The level of an effect on it, 0 for none. */
    fun effectLevel(effect: Int): Int = 0
    /** Its box's width and height. */
    val width: Float get() = 0.6f
    val height: Float get() = 1.8f
    /** Who tamed it, by entity ID, while they're here, and whether it's tame. */
    val owner: Long? get() = null
    val tamed: Boolean get() = false
    /** Whether a lead holds it. */
    val onLead: Boolean get() = false
    /** Puts it at [to], its feet's middle, at once. */
    fun teleport(to: FloatArray) {}
    /** A goat's horns, which a ram breaks off. */
    val horns: Int get() = 0
    /** Whether its fuse burns, as a creeper's does. */
    val fuseLit: Boolean get() = false
    fun sit(on: Boolean) {}

    /** The players it trusts, by UUID, with `minecraft:trust`. */
    val trusted: Set<String> get() = emptySet()
    /** How many it holds in its main hand, and whether that's food. */
    val heldCount: Int get() = 0
    val holdsFood: Boolean get() = false
    /** Its count of ticks eating, as a fox or a panda chews, and of a panda's roll. */
    var eatCounter: Int
        get() = 0
        set(_) {}
    val rollCounter: Int get() = 0
    /** It rolled, as it came into the world, to pick up loot, which `pickup_based_on_chance` asks. */
    val picksUpLoot: Boolean get() = false
    /** `pickup_items` took something `equip_item` hasn't put on yet. */
    val equipPending: Boolean get() = false
    /** Whether `minecraft:shareables` and its hand take [item]: `pickup_items`' test of it. */
    fun pickupWanted(item: GroundItem, anyItem: Boolean, toHand: Boolean, sameItems: Boolean): Boolean = false
    /** With `pickup_same_items_as_in_hand`: it holds something, and its inventory has room for more of it. */
    val roomForHeld: Boolean get() = false
    /** Its `minecraft:inventory` holds something, which an allay gives away. */
    val carrying: Boolean get() = false
    /** The note block it last heard, and the tick it did, which an allay stays by. */
    var heardNote: Pair<IntArray, Long>?
        get() = null
        set(_) {}

    /** The potion it's drinking, by its number, or [MILK_DRINK], as a witch does, or null for none: it holds it up, and drinks it as [finishDrinking] says. */
    var drinking: Int?
        get() = null
        set(_) {}
    /** It's done drinking: the potion works on it. */
    fun finishDrinking() {}

    /** Whether it aims at its target to shoot, which shows: a skeleton's bow raised. */
    /** A piglin's admiring and bartering, with `minecraft:admire_item` or `minecraft:barter`. */
    val hands: Hands? get() = null
    /** The crossbow in its hand is loaded. */
    val crossbowLoaded: Boolean get() = false
    /** The spear in its hand, as a `minecraft:kinetic_weapon`. */
    val kineticWeapon: KineticWeapon? get() = null
    /** Its spear's charge is running. */
    val charging: Boolean get() = false
    /** Raises its spear to charge, its least speeds scaled by [speedScale], or lowers it, for null. */
    fun spearCharge(speedScale: Float?) {}
    /** It's drawing what it holds, a crossbow it loads. */
    fun loadingItem(on: Boolean) {}
    /** How many of its kind its `minecraft:group_size` counts about it, itself too. */
    val group: Int get() = 1
    fun aim(on: Boolean) {}
    /** Whether it's charged to shoot, which shows: a ghast's open mouth, a blaze's flames. */
    fun charge(on: Boolean) {}

    /** Its kind's own step before it moves, as a blaze keeps its height over its target. */
    fun preTravel(cx: GoalContext) {}
    /** Whether it's burning, which a mob fleeing the sun flees for. */
    val burning: Boolean get() = false
    /** Whether something on its head shields it from the sun. */
    val helmeted: Boolean get() = false

    /** Its steering by the keys of a player riding it, as a camel's, between its move control and its move. */
    fun rideSteer() {}
    /** Fires a trigger of its definition's, such as `on_eat` or `on_tempt_start`. */
    fun runTrigger(trigger: Trigger) {}
    /** Works out a Molang value as it stands. */
    fun evaluate(molang: Molang): Float = 0f

    /** Whether [filter] passes with it as the subject and [seen] as the other. With nothing to test it by, it doesn't. */
    fun passesWith(filter: Filter, seen: Seen): Boolean = false
    /** Whether [filter] passes with it as the subject and nobody as the other. */
    fun passesAlone(filter: Filter): Boolean = false
    /** Whether the item [name] of [aux] is one [descriptor] names, by name or item tag. */
    fun itemMatches(descriptor: ItemDescriptor, name: String, aux: Int): Boolean = descriptor.matches(name, aux) { _, _ -> false }
    /** Whether [filter] passes of the block called [block], as `stuck_blocks` asks. */
    fun passesWithBlock(filter: Filter, block: String, water: Boolean = false): Boolean = false

    /** Runs [trigger] with a block as its `block` subject, by name, and whether water's in it. */
    fun runTriggerAtBlock(trigger: Trigger, block: String, water: Boolean) {}
}

/** What a mob's goals remember of it, and the goals themselves. */
class Brain {
    /** Who last hurt it and on which tick, which `panic` reads. */
    var hurtBy: Pair<Long, Long>? = null
    /** When it was last hurt by anything, and the cause as entity files name it. */
    var hurtAt: Long? = null
    var hurtCause: String? = null
    /** `behavior.panic` is running, which the `is_panicking` filter reads. */
    var panicking = false
    /** `behavior.tempt` is following a player. */
    var tempted = false
    /** `behavior.stomp_attack` has it reared up, the Standing flag. */
    var standing = false
    /** `behavior.avoid_mob_type` is running, which the `is_avoiding_mobs` filter reads. */
    var avoidingMobs = false
    /** Who it means to attack, by entity ID, as its target goals chose. */
    var target: Long? = null
    /** How much the last hurt took. */
    var hurtAmount = 0f
    /** A fox's pounce has it take no hurt from its landing. */
    var fallImmune = false
    /** The actor flags its goals raise, as a frog's croaking or a turtle's pregnancy. */
    val flags = HashSet<Int>()

    fun setFlag(flag: Int, on: Boolean) {
        if (on) flags += flag else flags -= flag
    }

    fun flag(flag: Int) = flag in flags
    internal var goals: List<GoalEntry> = emptyList()
    /** The behaviours its goals were made from, to tell when its components change. */
    internal var madeFrom: List<Behavior>? = null

    /** Its goals by name, and whether each is running. */
    fun goals(): List<Pair<Goal, Boolean>> = goals.map { it.goal to it.running }

    /** Gives it these goals in place of what its components give, for tests that want only some. */
    fun setGoals(goals: List<Pair<Int, Goal>>, behaviors: List<Behavior>) {
        this.goals = goals.map { (priority, goal) -> GoalEntry(priority, goal) }
        madeFrom = behaviors
    }
}

/** One goal in the selector. */
class GoalEntry(val priority: Int, val goal: Goal) {
    var running = false
        internal set
    internal var toStart = false
}

/** A goal: when it can start and go on, and what it does as it starts, stops and runs each tick. */
abstract class Goal(
    /** The controls it takes, of [MOVE], [LOOK] and [JUMP]. */
    val controls: Int,
) {
    open val isTarget: Boolean get() = false
    open val interruptible: Boolean get() = true
    abstract fun canUse(mob: GoalMob, cx: GoalContext): Boolean
    open fun canContinue(mob: GoalMob, cx: GoalContext) = canUse(mob, cx)
    open fun start(mob: GoalMob, cx: GoalContext) {}
    open fun stop(mob: GoalMob, cx: GoalContext) {}
    open fun tick(mob: GoalMob, cx: GoalContext) {}
}

/** Whether a goal may not run beside [other]: an equal or worse one sharing a control, or any one beside a goal that can't be interrupted. */
private fun blocks(entry: GoalEntry, other: GoalEntry) =
    if (entry.priority >= other.priority) entry.goal.isTarget == other.goal.isTarget && entry.goal.controls and other.goal.controls != 0
    else !other.goal.interruptible

private fun blocked(entries: List<GoalEntry>, i: Int) = entries.indices.any { j -> j != i && entries[j].running && blocks(entries[i], entries[j]) }

/**
 * A mob's goals for this tick: they're made afresh when its components
 * change, then started, stopped and run, target goals first.
 */
fun GoalMob.think(cx: GoalContext) {
    // A change of components that leaves its behaviours as they were, as a camel's sitting down, leaves its goals running.
    if (brain.madeFrom !== traits.behaviors) {
        if (brain.madeFrom == traits.behaviors) brain.madeFrom = traits.behaviors else rebuildGoals(cx)
    }
    val entries = brain.goals
    for (target in listOf(true, false)) {
        tryStart(entries, cx, target)
        for (entry in entries) {
            if (entry.goal.isTarget != target) continue
            if (entry.toStart) {
                entry.goal.start(this, cx)
                entry.toStart = false
            }
            if (entry.running) entry.goal.tick(this, cx)
        }
    }
}

private fun GoalMob.tryStart(entries: List<GoalEntry>, cx: GoalContext, target: Boolean) {
    var started = false
    for (i in entries.indices) {
        val entry = entries[i]
        if (entry.goal.isTarget != target) continue
        if (entry.running) {
            if (!blocked(entries, i) && entry.goal.canContinue(this, cx)) continue
            entry.goal.stop(this, cx)
            entry.running = false
        }
        if (!blocked(entries, i) && entry.goal.canUse(this, cx)) {
            entry.running = true
            entry.toStart = true
            started = true
        }
    }
    if (!started) return
    for (i in entries.indices) {
        val entry = entries[i]
        if (entry.running && blocked(entries, i)) {
            entry.goal.stop(this, cx)
            entry.running = false
            entry.toStart = false
        }
    }
}

/**
 * The game rebuilds a mob's goals when its components change: the running
 * goals that aren't target goals stop, and the new list takes the old
 * one's place. A running target goal the new list has too goes on.
 */
private fun GoalMob.rebuildGoals(cx: GoalContext) {
    val behaviors = traits.behaviors
    val goals = behaviors.mapNotNull { behavior -> Goals.of(behavior)?.let { GoalEntry(behavior.priority, it) } }.toMutableList()
    for (entry in brain.goals.filter { it.running }) {
        if (!entry.goal.isTarget) {
            entry.goal.stop(this, cx)
            continue
        }
        val slot = goals.indexOfFirst { it.priority == entry.priority && !it.running && it.goal::class == entry.goal::class }
        if (slot >= 0) goals[slot] = entry
    }
    brain.goals = goals
    brain.madeFrom = behaviors
}

/** The squared distance between two points, summed as the game does. */
internal fun dist2(a: FloatArray, b: FloatArray): Float {
    val (dx, dy, dz) = Triple(b[0] - a[0], b[1] - a[1], b[2] - a[2])
    return dz * dz + (dx * dx + dy * dy)
}

/** The game's random integer: [range]'s start plus a draw below its width, or the start. */
internal fun Random.between(range: Pair<Int, Int>) = if (range.second > range.first) range.first + nextInt(range.second - range.first) else range.first

/** How bright a light level looks, as the game ramps it. */
internal fun brightness(light: Int, nether: Boolean): Float {
    val f = light.coerceIn(0, 15) / 15f
    return (f / (4f - 3f * f) + if (nether) 0.1f else 0f).coerceIn(0f, 1f)
}

/** How much a mob would like to walk to a block, as its class has it: an animal loves grass and the light, a monster the dark. */
fun GoalMob.walkTargetValue(cx: GoalContext, x: Int, y: Int, z: Int): Float =
    walkTargetValue(identifier, traits.fireImmune, cx.terrain, x, y, z, cx.world.nether)

/** How much a mob of [identifier] would like to walk to a block of [terrain], as its class has it, before there's a mob of it. */
internal fun walkTargetValue(identifier: String, fireImmune: Boolean, terrain: Terrain, x: Int, y: Int, z: Int, nether: Boolean): Float {
    val bare = identifier.removePrefix("minecraft:")
    val under = terrain.block(x, y - 1, z)
    fun lit() = brightness(terrain.light(x, y, z), nether)
    val magma = !fireImmune && under?.magma == true
    return when (bare) {
        in ANIMALS -> when {
            under?.name == "minecraft:grass_block" -> 10f
            magma -> -0.5f
            else -> lit() - 0.5f
        }
        in MONSTERS -> if (magma) -0.5f else 0.5f - lit()
        else -> 0f
    }
}

private val ANIMALS = setOf(
    "cow", "chicken", "pig", "sheep", "wolf", "rabbit", "ocelot", "cat", "llama", "trader_llama", "polar_bear", "panda", "bee", "goat",
    "camel", "sniffer", "armadillo", "horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "fox", "frog", "happy_ghast", "mooshroom",
)
private val MONSTERS = setOf(
    "zombie", "husk", "drowned", "zombie_villager", "zombie_villager_v2", "skeleton", "stray", "wither_skeleton", "bogged", "parched", "spider",
    "cave_spider", "creeper", "enderman", "endermite", "witch", "blaze", "breeze", "creaking", "zoglin", "zombie_pigman", "piglin", "piglin_brute",
    "evocation_illager", "vex", "ravager", "guardian", "elder_guardian", "phantom", "warden", "wither", "ender_dragon",
)

/**
 * The game's random position helper: random offsets around the mob, the
 * height range moved by [yOffset], flipped to point along [towards] when
 * given, snapped to the ground and lifted by random_hover's [hover] height,
 * and the one it would most like to walk to kept. An [air] search counts
 * the mob a flier, which isn't snapped.
 */
fun GoalMob.randomPosition(
    cx: GoalContext, h: Int, v: Int, towards: FloatArray? = null, collision: Boolean = false, tries: Int = LAND_TRIES,
    yOffset: Int = 0, air: Boolean = false, hover: Pair<Int, Int> = 0 to 0,
): FloatArray? {
    val m = mover
    val base = intArrayOf(floorOf(m.position[0]), floorOf(m.position[1]), floorOf(m.position[2]))
    // A home within reach of the search keeps it inside the home's radius.
    val bound = homeRestriction()?.takeIf { (centre, radius) ->
        val d2 = (0..2).sumOf { (centre[it] - base[it]).toLong() * (centre[it] - base[it]) }
        val reach = h.toFloat() + radius
        d2.toFloat() < reach * reach - 4f
    }
    val flier = air || traits.canFly || traits.flag(21)
    val swimmer = traits.flag(20)
    var best = SCORE_FLOOR
    var found: IntArray? = null
    fun draw(d: Int) = if (d >= 0) cx.random.nextInt(2 * d + 1) else 0
    repeat(tries) {
        var dx = draw(h) - h
        var dz = draw(h) - h
        val dy = draw(v) + yOffset - v
        if (towards != null && dx * towards[0] + dz * towards[2] < 0f) {
            dx = -dx
            dz = -dz
        }
        if (bound != null && h >= 2) {
            fun lean(axis: Int): Int {
                val n = cx.random.nextInt(h shr 1)
                return if (m.position[axis] > bound.first[axis]) -n else n
            }
            dx += lean(0)
            dz += lean(2)
        }
        val at = intArrayOf(base[0] + dx, base[1] + dy, base[2] + dz)
        if (!flier && !swimmer && !m.inLava && !m.inWater) {
            val lift = if (hover.second > hover.first) hover.first + cx.random.nextInt(hover.second - hover.first) else hover.first
            val y = snap(cx.terrain, at, base[1] - v, base[1] + v, collision) ?: return@repeat
            at[1] = raise(cx.terrain, at, y, lift, collision) ?: return@repeat
        }
        if (bound != null) {
            val (centre, radius) = bound
            if ((0..2).sumOf { (at[it] - centre[it]).toLong() * (at[it] - centre[it]) } >= radius.toLong() * radius) return@repeat
        }
        if (swimmer && cx.terrain.block(at[0], at[1], at[2])?.solid == true) return@repeat
        val value = walkTargetValue(cx, at[0], at[1], at[2])
        if (value > best) {
            best = value
            found = at
        }
    }
    return found?.let { floatArrayOf(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) }
}

/** Its home and the radius random moves keep within, while `restriction_type` is `random_movement` and there's a radius. */
fun GoalMob.homeRestriction(): Pair<IntArray, Int>? {
    val config = traits.home ?: return null
    val at = home ?: return null
    return if (config.restriction == "random_movement" && config.radius != -1) at to config.radius else null
}

/** A random spot on land to walk to. */
fun GoalMob.landPosition(cx: GoalContext, h: Int, v: Int) = randomPosition(cx, h, v)

/** A random spot away from [from]. */
fun GoalMob.awayPosition(cx: GoalContext, h: Int, v: Int, from: FloatArray) =
    randomPosition(cx, h, v, FloatArray(3) { mover.position[it] - from[it] }, collision = true)

/** Lifts a spot [n] blocks off the ground, through free blocks only. */
private fun raise(terrain: Terrain, at: IntArray, from: Int, n: Int, collision: Boolean): Int? {
    var y = from
    repeat(n) {
        val above = terrain.block(at[0], y + 1, at[2])?.let { if (collision) it.solid else it.ground } ?: false
        if (above) return null
        y++
    }
    return y
}

/** Moves a spot to the nearest height between [low] and [high] a mob can stand at, down first, then up: the free block on the ground. */
private fun snap(terrain: Terrain, at: IntArray, low: Int, high: Int, collision: Boolean): Int? {
    fun ground(y: Int) = terrain.block(at[0], y, at[2])?.let { if (collision) it.solid else it.ground } ?: false
    val current = ground(at[1])
    var above = ground(at[1] + 1)
    if (current && !above) return at[1] + 1
    if (at[1] >= low) {
        var y = at[1]
        while (true) {
            val g = ground(y)
            if (g && !above) return y + 1
            above = g
            if (y <= low) break
            y--
        }
    }
    var previous = current
    var y = at[1]
    while (y < high) {
        y++
        val g = ground(y)
        if (!g && previous) return y
        previous = g
    }
    return null
}

/** Whether a point is within [fov] degrees of the way the body faces. */
internal fun Mover.inView(at: FloatArray, fov: Float): Boolean {
    val yaw = kotlin.math.atan2(at[2] - position[2], at[0] - position[0]) * DEGREES - 90f - bodyYaw
    var v = (yaw + 180f) % 360f
    if (v < 0f) v += 360f
    return abs(v - 180f) <= fov * 0.5f
}

/**
 * One tick of a mob's mind and body, in the game's order: it senses the
 * water it's in, its goals think, its navigation and move control steer
 * it, its head turns, it moves, and its body turns under its head. The
 * distance it fell, if it landed.
 */
fun GoalMob.aiTick(cx: GoalContext): Float? {
    val m = mover
    m.senseWater(cx.terrain)
    think(cx)
    m.navTick(cx.terrain)
    m.moveControl()
    rideSteer()
    m.lookControl()
    preTravel(cx)
    val landed = m.physics(cx.terrain)
    // A squid steers its own swim after it moves.
    squidSwim?.let { m.squidStep(it, levitating) }
    m.bodyControl()
    return landed
}

/** What a mob drinking milk drinks, in place of a potion's number, as the wandering trader does. */
const val MILK_DRINK = -1
