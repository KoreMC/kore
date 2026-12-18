package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The health and size of an entity with none of the components that give them, as the game has it. */
private const val DEFAULT_HEALTH = 10f
private const val DEFAULT_SIZE = 1f

/** The box of an entity with no `minecraft:collision_box` at all. */
private const val BARE_WIDTH = 0.6f
private const val BARE_HEIGHT = 1.8f
private const val DEFAULT_FOLLOW_RANGE = 16f

/** The marker components and the actor flag each raises, by the flag's number. */
val MARKER_FLAGS = mapOf(
    "minecraft:is_baby" to 11, "minecraft:is_tamed" to 28, "minecraft:is_saddled" to 8, "minecraft:is_chested" to 36,
    "minecraft:is_sheared" to 31, "minecraft:is_pregnant" to 59, "minecraft:is_shaking" to 40, "minecraft:is_ignited" to 10,
    "minecraft:is_charged" to 9, "minecraft:is_stackable" to 37, "minecraft:fire_immune" to 50,
    "minecraft:input_ground_controlled" to 44, "minecraft:can_power_jump" to 45, "minecraft:dash_action" to 46,
    "minecraft:body_rotation_blocked" to 118, "minecraft:is_hidden_when_invisible" to 89, "minecraft:out_of_control" to 96,
    "minecraft:renders_when_invisible" to 119, "minecraft:rotation_axis_aligned" to 120, "minecraft:is_collidable" to 121,
    "minecraft:body_rotation_always_follows_head" to 124, "minecraft:rotation_locked_to_vehicle" to 126,
    "minecraft:uses_legacy_friction" to 127, "minecraft:uses_uniform_air_drag" to 128, "minecraft:not_pickable_from_inside" to 130,
)

/** `minecraft:breathable`: its air in ticks, what it breathes, and the air at or below which it's hurt. Without one, 15 seconds of air, breathing air and lava. */
data class Breathable(
    val present: Boolean = false,
    val total: Int = 300,
    val breathesAir: Boolean = true,
    val breathesWater: Boolean = false,
    val breathesLava: Boolean = true,
    val breathesSolids: Boolean = false,
    val generatesBubbles: Boolean = true,
    val suffocate: Int = -20 * 20,
)

/** Whether a damage sensor's trigger lets the damage through: yes, no, or none but its event and sound, or none but its push and flash. */
enum class Deals { YES, NO, NO_BUT_SIDE_EFFECTS, NO_BUT_ENTITY_EFFECTS }

/** One of `minecraft:damage_sensor`'s triggers: the cause it's for, null for every one, what it lets through, and the event it fires. */
data class DamageTrigger(
    val cause: String?,
    val deals: Deals,
    val multiplier: Float,
    val modifier: Float,
    val onDamage: Trigger?,
    /** The `on_damage` filters, which decide whether the trigger applies at all. */
    val filters: Filter?,
    /** The sound it makes when it applies, `on_damage_sound_event`. */
    val sound: String? = null,
)

/** One of `minecraft:hurt_on_condition`'s conditions: when, of what cause, and how much a tick. */
data class HurtCondition(val filters: Filter?, val cause: String, val damage: Float)

/** `minecraft:ageable`: a baby grows up after [duration] ticks, and what it's fed brings that on. */
data class Ageable(
    val duration: Int,
    val growUp: Trigger?,
    val dropItems: List<String>,
    val feedItems: List<String>,
    /** Each feed item's share of its time as a baby it grows by. */
    val feedGrowth: List<Float>,
    val pauseItems: List<String>,
    val resetItems: List<String>,
    val onPause: Trigger?,
    val onReset: Trigger?,
)

/** `minecraft:explode`: its fuse, in ticks, its blast's power, whether it's lit as it's added, sets fires, and breaks blocks. */
data class Explode(val fuse: Pair<Int, Int>, val power: Float, val lit: Boolean, val causesFire: Boolean, val breaksBlocks: Boolean)

/** `minecraft:target_nearby_sensor`: its ranges, whether it must see the target, and its events. */
data class TargetSensor(val inside: Float, val outside: Float, val mustSee: Boolean, val onInside: Trigger?, val onOutside: Trigger?, val onVisionLost: Trigger?)

/** `minecraft:tameable` or `minecraft:trusting`: its items, the chance each has, and the event when it works. */
/** One entry of `minecraft:shareables`' items; an amount not given is -1. */
data class Shareable(
    val item: ItemDescriptor,
    val wantAmount: Int = -1,
    val surplusAmount: Int = -1,
    val maxAmount: Int = -1,
    val pickupLimit: Int = -1,
    val priority: Int = 0,
    val storedInInventory: Boolean = false,
    val consumeItem: Boolean = false,
    /** It only picks this up, and never shares it. */
    val pickupOnly: Boolean = false,
    /** What it shares this as, crafted, as a farmer its wheat as bread. */
    val craftInto: String? = null,
    /** A piglin holds this up to admire it as it picks it up, and barters this. */
    val admire: Boolean = false,
    val barter: Boolean = false,
)

/** `minecraft:shareables`: items match top to bottom, the first entry that matches the only one. */
data class Shareables(
    val items: List<Shareable>,
    val allItems: Boolean = false,
    val allItemsMaxAmount: Int = -1,
    val singularPickup: Boolean = false,
    val allItemsWantAmount: Int = -1,
    val allItemsSurplusAmount: Int = -1,
)

/**
 * `minecraft:home`: the radius its moves keep within, -1 for none, what
 * the radius holds (`random_movement` or `all_movement`), and the blocks
 * its home must be, or it's forgotten.
 */
data class HomeConfig(val radius: Int, val restriction: String, val blocks: List<String>)

/** `minecraft:block_sensor`: the radius it hears a block break in, the filters one of which the breaker passes, and each block list's event. */
data class BlockSensor(val radius: Float, val sources: List<Filter>, val onBreak: List<Pair<List<String>, Trigger>>)

/** `minecraft:grows_crop`: how many crops it may grow, and the odds each tick over one. */
data class GrowsCrop(val charges: Int, val chance: Float)

/** `minecraft:equip_item`: what it won't wear, and whether it wears armour at all. */
data class EquipConfig(val excluded: List<ItemDescriptor>, val canWearArmor: Boolean)

data class Tameable(val probability: Float, val items: List<String>, val event: Trigger?)

/** An effect a heal item gives: its name, ticks, amplifier and chance. */
data class HealEffect(val name: String, val ticks: Int, val amplifier: Int, val chance: Float)

/** One of `minecraft:healable`'s items: how much it heals, and the effects it gives. */
data class HealItem(val item: String, val heal: Float, val effects: List<HealEffect>)

/** `minecraft:healable`: its items, whether one's used up at full health, and filters it must pass. */
data class Healable(val items: List<HealItem>, val forceUse: Boolean, val filters: Filter?)

/** `minecraft:attack_cooldown`: a time in ticks drawn from [time] after its last attack, and the event then. */
data class AttackCooldown(val time: Pair<Int, Int>, val complete: Trigger?)

/** An inclusive allele range, unset when either end is negative. */
data class AlleleRange(val low: Int, val high: Int) {
    val set get() = low >= 0 && high >= 0
    fun has(v: Int) = v in low..high
    fun draw(random: kotlin.random.Random) = if (high <= low) low else low + random.nextInt(high - low + 1)

    companion object {
        fun of(v: JsonElement?): AlleleRange = when {
            v is JsonPrimitive -> v.int(-1).let { AlleleRange(it, it) }
            v is JsonObject -> AlleleRange(v["range_min"].int(-1), v["range_max"].int(-1))
            else -> AlleleRange(-1, -1)
        }
    }
}

/** One of a gene's `genetic_variants`: the birth event its alleles run. */
data class GeneVariant(val main: AlleleRange, val hidden: AlleleRange, val either: AlleleRange, val both: AlleleRange, val birth: Trigger?) {
    fun fits(main: Int, hidden: Int): Boolean {
        val tests = listOf(
            this.main to this.main.has(main),
            this.hidden to this.hidden.has(hidden),
            either to (either.has(main) || either.has(hidden)),
            both to (both.has(main) && both.has(hidden)),
        ).filter { it.first.set }
        return tests.isNotEmpty() && tests.all { it.second }
    }
}

data class Gene(val name: String, val alleles: AlleleRange, val variants: List<GeneVariant>, val simplified: Boolean, val mutationRate: Float?)

/**
 * `minecraft:genetics`, as Basalt's: a new mob draws its alleles, a bred
 * one crosses its parents', and the birth events of the variants they fit
 * run, as a goat's default or screaming.
 */
data class Genetics(val mutationRate: Float, val genes: List<Gene>) {
    /** A new mob's alleles, main and hidden, each drawn from its gene's range. */
    fun draw(random: kotlin.random.Random) = genes.map { intArrayOf(it.alleles.draw(random), it.alleles.draw(random)) }

    /** A baby's alleles from its parents': one from each in a random order, each then mutated at the mutation rate. */
    fun cross(a: List<IntArray>, b: List<IntArray>, random: kotlin.random.Random): List<IntArray> = genes.mapIndexed { i, gene ->
        fun parent(of: List<IntArray>) = of.getOrNull(i)?.takeIf { gene.alleles.has(it[0]) && gene.alleles.has(it[1]) }?.let { it[0] to it[1] }
            ?: (gene.alleles.draw(random) to gene.alleles.draw(random))
        val pa = parent(a)
        val pb = parent(b)
        val (first, second) = if (random.nextFloat() < 0.5f) pa to pb else pb to pa
        var main = if (!gene.simplified && random.nextFloat() >= 0.5f) first.second else first.first
        var hidden = if (gene.simplified || random.nextFloat() < 0.5f) second.second else second.first
        val rate = gene.mutationRate ?: mutationRate
        if (random.nextFloat() <= rate) main = gene.alleles.draw(random)
        if (random.nextFloat() <= rate) hidden = gene.alleles.draw(random)
        intArrayOf(main, hidden)
    }

    /** The birth events the alleles run, in gene then variant order. */
    fun birthEvents(alleles: List<IntArray>): List<Trigger> = genes.zip(alleles).flatMap { (gene, pair) ->
        gene.variants.filter { it.fits(pair[0], pair[1]) }.mapNotNull { it.birth }
    }

    companion object {
        fun parse(v: JsonObject) = Genetics(
            v["mutation_rate"].float(0.03125f),
            v["genes"].objects().map { gene ->
                Gene(
                    gene["name"].text.orEmpty(),
                    AlleleRange.of(gene["allele_range"]),
                    gene["genetic_variants"].objects().map { g ->
                        GeneVariant(AlleleRange.of(g["main_allele"]), AlleleRange.of(g["hidden_allele"]), AlleleRange.of(g["either_allele"]), AlleleRange.of(g["both_allele"]), Trigger.parse(g["birth_event"]))
                    },
                    gene["use_simplified_breeding"].boolean(false),
                    (gene["mutation_rate"] as? JsonPrimitive)?.let { it.float(0f) },
                )
            },
        )
    }
}

/**
 * `minecraft:angry`: for how many seconds, give or take [delta], and what
 * it does as it calms; and whether it tells its friends within [range],
 * those of its kind or of the families [targets] names, as it gets angry
 * or is hit, so they join in.
 */
data class Angry(
    val duration: Int, val delta: Int, val calm: Trigger?,
    val broadcast: Boolean = false, val onAttacked: Boolean = false, val range: Int = 20,
    val targets: List<String> = emptyList(), val broadcastFilters: Filter? = null,
)

/** `minecraft:economy_trade_table`: its table, the name its window shows, and its curing discounts, low tier then high. */
data class TradeTableComponent(
    val table: String, val displayName: String,
    val curedDiscount: Pair<Int, Int>, val maxCuredDiscount: Pair<Int, Int>, val nearbyCuredDiscount: Int,
)

/** `minecraft:mob_effect`: the effect it gives players its filter takes within [range] of its box, for [ticks], every [cooldown] ticks. */
data class MobEffectAura(val range: Float, val effect: String, val ticks: Int, val cooldown: Int, val ambient: Boolean, val filter: Filter?)

/** `minecraft:entity_sensor`: whether its ranges reach out from the mob's box, whether it counts only players, and its subsensors. */
class EntitySensor(val relativeRange: Boolean, val playersOnly: Boolean, val subsensors: List<Subsensor>)

/** One of `minecraft:entity_sensor`'s subsensors: its reach across and up, the bounds of its count, the ticks it waits after sensing, and its event. */
class Subsensor(
    val range: Pair<Float, Float>, val yOffset: Float, val minimum: Int, val maximum: Int?, val cooldown: Long, val requireAll: Boolean,
    val event: Trigger?, val filters: Filter?,
)

/** `minecraft:trail`: the block a mob leaves in the air under it, as a snow golem its snow, where [filter] passes. */
class Trail(val block: String, val filter: Filter?, val offset: FloatArray)

/** `minecraft:shooter`: the projectile it shoots, the aux value it's shot with, and its power, if it sets one. */
data class Shooter(val def: String, val aux: Int, val power: Float, val projectiles: List<ShooterChoice> = emptyList())

/** `minecraft:teleport`: its random teleports, their times in ticks and the cube they're in, and its chances to go towards a far target, out of the light, the dark, or an arrow. */
data class Teleport(
    val random: Boolean, val minTime: Int, val maxTime: Int, val cube: List<Float>, val targetDistance: Float,
    val targetChance: Float, val lightChance: Float, val darkChance: Float, val onProjectileHit: Boolean,
)

/** `minecraft:looked_at`: how far it looks for lookers, how long a look must last in ticks, the seconds before it looks again, the field of view, whether a look makes the looker its target, who counts, and its events. */
data class LookedAt(
    val radius: Float, val minDuration: Int, val cooldown: Pair<Float, Float>, val fieldOfView: Float, val scaleByDistance: Boolean,
    val setTarget: String, val filters: Filter?, val lookedAtEvent: Trigger?, val notLookedAtEvent: Trigger?,
)

/** `minecraft:reflect_projectiles`: the projectiles it turns back, by entity name without the namespace, the yaw and pitch they turn by and the share of their speed they keep. */
data class Reflect(val projectiles: Set<String>, val azimuth: Molang, val elevation: Molang, val scale: Molang)

/** `minecraft:peek`: the events of a shell opening a little, closing, and opening wide when a target comes. */
data class Peek(val onOpen: Trigger?, val onClose: Trigger?, val onTargetOpen: Trigger?)

/** `minecraft:area_attack`: how far past its box it reaches, the ticks before it hurts the same one again, and whom. */
data class AreaAttack(val range: Float, val cooldown: Int, val filter: Filter?)

/** `minecraft:admire_item`, in ticks. */
data class Admire(val duration: Int, val cooldown: Int)

/** `minecraft:barter`: its loot table, and its cooldown after being hurt, in ticks. */
data class Barter(val table: String, val cooldown: Int)

/** `minecraft:celebrate_hunt`: whose kill starts it, whether those of its kind within [radius] join in, for how long in ticks, and its sound now and then, in seconds. */
data class Celebrate(val targets: Filter?, val broadcast: Boolean, val radius: Float, val duration: Int, val sound: String, val interval: Pair<Float, Float>)

/** `minecraft:group_size`: how far it counts its own kind, and the filters each counted one passes. */
data class GroupSize(val radius: Float, val filters: Filter?)

/** One of `minecraft:custom_hit_test`'s boxes: its low and high corners and its pivot, about the mob's position. */
class HitBox(val min: FloatArray, val max: FloatArray, val pivot: FloatArray)

/** One of `minecraft:shooter`'s `projectiles`: what it shoots when its [chance] comes up and its filters pass with the target as the other, and whether it forgets the target after, as a witch healing a raider does. */
data class ShooterChoice(val def: String, val aux: Int, val chance: Float, val filters: Filter?, val loseTarget: Boolean)

/** `minecraft:attack`: its damage, a number or a range, and the effect a hit gives for its seconds. */
data class Attack(val damage: Pair<Float, Float>, val effect: String?, val effectSeconds: Float)

/** One of breedable's mates: the baby they make, and the event the parent runs for it. */
data class BreedType(val mate: String, val baby: String, val event: Trigger?)

/** One of breedable's `environment_requirements`: [count] of its blocks within [radius]. */
data class BreedEnvironment(val blocks: List<String>, val count: Int, val radius: Float)

/** `minecraft:breedable`, with `minecraft:offspring`'s pairs filled in. */
data class Breedable(
    val requireTame: Boolean,
    val requireFullHealth: Boolean,
    val causesPregnancy: Boolean,
    val extraBabyChance: Float,
    /** Ticks after mating before it may fall in love again. */
    val cooldown: Int,
    /** The items it takes, each with what the item leaves, if anything. */
    val breedItems: List<Pair<String, String?>>,
    val breedsWith: List<BreedType>,
    val transformToItem: String?,
    val inheritTamed: Boolean,
    val allowSitting: Boolean,
    val combineColours: Boolean,
    val environment: List<BreedEnvironment>,
) {
    fun breedType(mate: String) = breedsWith.find { it.mate == mate }
}

/** `minecraft:offspring`: how a baby takes after its parents, and the properties it takes from them. */
data class Offspring(
    val blend: Boolean,
    val parentCentric: List<String>,
    /** `mutation_factor`'s variant, extra variant and colour. */
    val mutation: List<Float>,
    val random: Boolean,
    val variants: Pair<Int, Int>,
    val extraVariants: Pair<Int, Int>,
    /** `property_inheritance`: the properties a baby takes from a parent. */
    val inheritedProperties: List<String>,
)

/** One of leashable's presets: where it starts walking to its holder, where it's pulled, and where the lead breaks. */
data class LeashPreset(val soft: Float = 4f, val hard: Float = 6f, val max: Float = 10f, val filter: Filter? = null)

/** `minecraft:leashable`. */
data class Leashable(
    val presets: List<LeashPreset>,
    val canBeStolen: Boolean,
    /** `on_unleash` fires only when a player takes the lead off. */
    val onUnleashInteractOnly: Boolean,
    val onLeash: Trigger?,
    val onUnleash: Trigger?,
)

/** One of `minecraft:interact`'s interactions: who may, and what it does to the item and the entity. */
data class Interaction(
    /** Ticks before the entity takes another. */
    val cooldown: Int,
    val afterAttacked: Int,
    val onInteract: Trigger?,
    val useItem: Boolean,
    val hurtItem: Int,
    val healthAmount: Float,
    /** The loot table whose items the entity gives, and the one whose go to the player, a mooshroom's stew. */
    val spawnItems: String?,
    val addItems: String?,
    val transformToItem: String?,
    val sounds: List<String>,
    val swing: Boolean,
    val interactText: String,
    val equipSlot: String?,
    val dropSlot: String?,
    /** How far above its feet what [dropSlot] drops comes out. */
    val dropOffset: Float = 0f,
    val giveItem: Boolean,
    val takeItem: Boolean,
    /** A piglin holds up what it's handed to admire, and barters it. */
    val admire: Boolean = false,
    val barter: Boolean = false,
)

/** One of rideable's seats. */
data class Seat(
    val position: List<Float>,
    val minRiders: Int,
    val maxRiders: Int,
    /** How far the rider may turn, if it's held. */
    val lockRotation: Float?,
    val rotateBy: Float,
)

/** `minecraft:rideable`. */
data class Rideable(
    val seatCount: Int,
    val controllingSeat: Int,
    val crouchingSkipInteract: Boolean,
    val riderCanInteract: Boolean,
    val pullIn: Boolean,
    val passengerMaxWidth: Float,
    val familyTypes: List<String>,
    val seats: List<Seat>,
    val interactText: String,
    val enterEvent: String?,
    val exitEvent: String?,
    val dismountOnTop: Boolean,
)

/** One of `minecraft:boostable`'s items: the wear a boost gives it, and what it becomes once broken. */
data class BoostItem(val item: String, val damage: Int, val replace: String?)

/** `minecraft:boostable`: how much faster a boost goes, and for how many ticks. */
data class Boostable(val multiplier: Float, val duration: Int, val items: List<BoostItem>)

/**
 * `minecraft:transformation`: what it turns into, after how long, in ticks:
 * its delay and a draw in its range, a tick less now and then for each of its
 * assisting blocks near, up to its most, by their chance.
 */
data class Transformation(
    val into: String,
    val delay: Int,
    val range: Pair<Int, Int>,
    val assistChance: Float = 0f,
    val assistRadius: Int = 0,
    val assistMax: Int = 0,
    val blockChance: Float = 0f,
    val assistBlocks: List<String> = emptyList(),
    val dropEquipment: Boolean,
    val preserveEquipment: Boolean,
    val keepLevel: Boolean,
    val beginSound: String?,
    val sounds: List<String>,
    /** The component groups the new entity starts with. */
    val add: List<String>,
)

/** One of `minecraft:spell_effects`' effects: which, how strong, for how many ticks, and how it shows. */
data class SpellEffect(val effect: String, val amplifier: Int, val ticks: Int, val particles: Boolean, val ambient: Boolean)

/** `minecraft:spell_effects`: the effects it gets and those taken off it as the component comes, as a zombie villager being cured. */
data class SpellEffects(val add: List<SpellEffect>, val remove: List<String>)

/** One of `minecraft:spawn_entity`'s entries: an item laid every so often, or entities brought. */
data class SpawnEntity(
    /** In ticks. */
    val wait: Pair<Int, Int>,
    val item: String,
    val sound: String,
    val filters: Filter?,
    /** The entity it brings in place of an item, and the event that one's made with. */
    val entity: String?,
    val event: String,
    val method: String,
    val count: Int,
    val singleUse: Boolean,
    val shouldLeash: Boolean,
)

/** `minecraft:timer`: an event after a time drawn in ticks, or one of the weighted choices. */
data class Timer(
    val looping: Boolean,
    val randomInterval: Boolean,
    val time: Pair<Int, Int>,
    val choices: List<Pair<Int, Int>>,
    val event: Trigger?,
)

/** `minecraft:ambient_sound_interval`: how often it sounds, in ticks, and the sound the first condition that holds picks. */
data class AmbientSound(val event: String, val every: Int, val range: Float, val picks: List<Pair<Molang, String>>)

/** `minecraft:nameable`: whether a name tag renames it, and what each name runs. */
data class Nameable(val renames: Boolean, val actions: List<Pair<List<String>, Trigger?>>, val defaultTrigger: Trigger?)

/** `minecraft:despawn`: the rules for when it goes by itself. Its [filters], if any, take their place. */
data class Despawn(
    val fromDistance: Boolean,
    val minDistance: Float,
    val maxDistance: Float,
    val fromInactivity: Boolean,
    /** In ticks. */
    val inactivity: Int,
    val fromChance: Boolean,
    val chance: Int,
    val fromEdge: Boolean,
    val filters: Filter?,
    val removeChildren: Boolean,
)

/** One `minecraft:behavior.*`: its goal's name, its priority, and the component as written. */
data class Behavior(val name: String, val priority: Int, val settings: JsonElement)

/**
 * What an entity's components make it, read once for each kind and stack
 * of component groups and shared by every entity of them, as Basalt reads
 * them from the game's: its health, size and physics, families, breathing,
 * what it drops and its experience, how it's fed, bred, grows up, ridden,
 * led and named, the sensors and timers that fire its events, and its
 * goals. A tick only reads them.
 */
data class Traits(
    val maxHealth: Float = DEFAULT_HEALTH,
    /** The health a new entity starts with: a range, when the file gives one. */
    val health: Pair<Float, Float> = DEFAULT_HEALTH to DEFAULT_HEALTH,
    /** `minecraft:movement`'s speed, a range a new entity draws its own from. */
    val speed: Pair<Float, Float> = 0f to 0f,
    val width: Float = BARE_WIDTH,
    val height: Float = BARE_HEIGHT,
    val scale: Float = 1f,
    /** Whether entities walking into it push it, and whether pistons do. */
    val pushable: Boolean = false,
    val pushableByBlock: Boolean = false,
    val gravity: Boolean = true,
    val collision: Boolean = true,
    val pushTowardsClosestSpace: Boolean = false,
    /** How its body moves: its speeds, step, friction and drag. */
    val body: Body = Body(),
    /** What its navigation says of how it finds its way. */
    val pathing: Pathing = Pathing(),
    /** `minecraft:preferred_path`: what its paths cost over each block. */
    val preferredPath: PreferredPath? = null,
    /** Which `minecraft:movement.*` it moves by, `basic` without one. */
    val movement: String = "basic",
    /** `minecraft:movement.glide`'s `start_speed` and `speed_when_turning`. */
    val glide: Pair<Float, Float> = 0.1f to 0.2f,
    /** Which `minecraft:jump.*` it jumps by, if any. */
    val jump: String? = null,
    /** `minecraft:jump.dynamic`'s hops, a rabbit's, if it hops. */
    val dynamicJump: DynamicJump? = null,
    /** `minecraft:movement.jump`'s wait between hops, in seconds, least and most: a slime's. */
    val jumpDelay: Pair<Float, Float> = 0f to 0f,
    /** `minecraft:teleport`: when it goes somewhere else at once, as an enderman does. */
    val teleport: Teleport? = null,
    /** `minecraft:looked_at`: what being looked at does to it, an enderman's anger. */
    val lookedAt: LookedAt? = null,
    /** `minecraft:area_attack`: who it hurts by touching them, as a slime does. */
    val areaAttack: AreaAttack? = null,
    /** `minecraft:admire_item`: how long a piglin admires gold, and how long after it's hurt it won't, in ticks. */
    val admire: Admire? = null,
    /** `minecraft:barter`: the loot table a piglin barters from, and how long after it's hurt it won't, in ticks. */
    val barter: Barter? = null,
    /** `minecraft:celebrate_hunt`: a piglin's dance once it's killed what it hunts. */
    val celebrate: Celebrate? = null,
    /** `minecraft:group_size`: how far it counts its own kind, and which of them count, for `check_if_outnumbered`. */
    val groupSize: GroupSize? = null,
    /** `minecraft:custom_hit_test`: the boxes it's hit by in place of its own, about its position, as a hoglin's. */
    val hitBoxes: List<HitBox> = emptyList(),
    /** `minecraft:reflect_projectiles`: what it turns back when shot, as a breeze does. */
    val reflect: Reflect? = null,
    /** `minecraft:peek`: the events of a shulker's shell opening, closing, and opening wide for a target. */
    val peek: Peek? = null,
    val canClimb: Boolean = false,
    val canFly: Boolean = false,
    val followRange: Float = DEFAULT_FOLLOW_RANGE,
    val families: List<String> = emptyList(),
    val breathable: Breathable = Breathable(),
    val burnsInDaylight: Boolean = false,
    /** `minecraft:explode`: a fuse that, lit, ends in its blast, as a creeper's. */
    val explode: Explode? = null,
    /** `minecraft:target_nearby_sensor`: events as its target comes near, goes off, or out of sight near. */
    val targetSensor: TargetSensor? = null,
    /** `minecraft:on_target_acquired` and `minecraft:on_target_escape`: events as it takes a target and loses it. */
    val onTargetAcquired: Trigger? = null,
    val onTargetEscape: Trigger? = null,
    /** `minecraft:angry`: how long it stays angry, and the event as it calms. */
    val angry: Angry? = null,
    /** `minecraft:on_friendly_anger`: what it runs as a friend's anger sets it on someone. */
    val onFriendlyAnger: Trigger? = null,
    /** `minecraft:mob_effect`, as a puffed-up pufferfish's poison. */
    val mobEffect: MobEffectAura? = null,
    /** `minecraft:mob_effect_immunity`: the effects it never takes, by name. */
    val effectImmune: Set<String> = emptySet(),
    /** `minecraft:economy_trade_table`, which makes it a trader. */
    val tradeTable: TradeTableComponent? = null,
    /** `minecraft:dweller`, which makes it one of a village's. */
    val dweller: DwellerConfig? = null,
    /** `minecraft:scheduler`'s events, each with the filters that pick it: a villager's day. */
    val scheduler: List<Trigger> = emptyList(),
    /** `minecraft:skin_id`, which picks the skin it's drawn in, as a villager's. */
    val skinId: Int? = null,
    /** `minecraft:combat_regeneration`'s ticks of Regeneration for the player who kills what it was fighting, as an axolotl gives. */
    val combatRegeneration: Int? = null,
    /** `minecraft:shooter`: what it shoots, as a skeleton its arrows, and the potion a stray's are tipped with, by `aux_val`. */
    val shooter: Shooter? = null,
    /** `minecraft:equipment`'s loot table, which gives it what it holds and wears as it appears. */
    val equipmentTable: String? = null,
    /** `minecraft:attack`: how hard it hits, and the effect a hit gives, as a husk's hunger. */
    val attack: Attack? = null,
    val fireImmune: Boolean = false,
    val knockbackResistance: Float = 0f,
    /** Far players are sent fewer of its moves. */
    val bandwidthOptimized: Boolean = false,
    /** `minecraft:game_event_movement_tracking`: whether its flaps, steps and swimming are heard. */
    val emitFlap: Boolean = false,
    val emitMove: Boolean = true,
    val emitSwim: Boolean = true,
    /** The loot table it drops when it dies. */
    val loot: String? = null,
    val experience: Molang? = null,
    val bredExperience: Molang? = null,
    val interactions: List<Interaction> = emptyList(),
    val damageSensor: List<DamageTrigger> = emptyList(),
    val hurtConditions: List<HurtCondition> = emptyList(),
    val environmentSensor: List<Trigger> = emptyList(),
    val onHurt: Trigger? = null,
    val onHurtByPlayer: Trigger? = null,
    val rideable: Rideable? = null,
    /** `minecraft:apply_knockback_rules`' first preset: its melee push along the ground and up, as an iron golem throws. */
    val knockback: Pair<Float, Float>? = null,
    /** `minecraft:flocking`. */
    val flocking: Flocking? = null,
    /** `minecraft:drying_out_timer`: how long it lasts out of water, as an axolotl or dolphin. */
    val dryingOut: DryingOut? = null,
    /** `minecraft:damage_over_time`: the hurt, and the ticks between. */
    val damageOverTime: Pair<Float, Int>? = null,
    /** `minecraft:entity_sensor`: its subsensors, each firing its event when the count of those round it its filters pass is within bounds. */
    val entitySensor: EntitySensor? = null,
    /** `minecraft:trail`, unshaped: the block it leaves, the filter where, and the offset turned to its facing. */
    val trail: Trail? = null,
    /** `minecraft:addrider`'s riders: the entity each is, and the event it comes into the world by. */
    val addRiders: List<Pair<String, String?>> = emptyList(),
    /** `minecraft:item_controllable`'s items, which steer it, and `minecraft:boostable`. */
    val controlItems: List<String> = emptyList(),
    val boostable: Boostable? = null,
    /** `minecraft:horse.jump_strength`, a range a new horse draws its own from. */
    val jumpStrength: Pair<Float, Float>? = null,
    /** `minecraft:equippable`'s slots, the first of its inventory, `minecraft:inventory` and `minecraft:tamemount`. */
    val equippable: List<EquipSlot> = emptyList(),
    val inventory: MobInventory? = null,
    val tamemount: Tamemount? = null,
    /** `minecraft:strength`: a llama's, and the most it may be. */
    val strength: Pair<Int, Int>? = null,
    /** `minecraft:dash_action`, a camel's dash. */
    val dash: Dash? = null,
    val transformation: Transformation? = null,
    val spellEffects: SpellEffects? = null,
    val ageable: Ageable? = null,
    val breedable: Breedable? = null,
    val offspring: Offspring? = null,
    val leashable: Leashable? = null,
    val nameable: Nameable? = null,
    val despawn: Despawn? = null,
    val spawnEntity: List<SpawnEntity> = emptyList(),
    val timer: Timer? = null,
    val ambient: AmbientSound? = null,
    /** `minecraft:color`, `minecraft:variant` and `minecraft:mark_variant`, as the group bringing them sets them. */
    val colour: Int? = null,
    /** `minecraft:color2`, a tropical fish's second colour. */
    val colour2: Int? = null,
    val variant: Int? = null,
    val markVariant: Int? = null,
    /** `minecraft:is_dyeable`'s text, when a dye colours it. */
    val dyeable: String? = null,
    /** `minecraft:tameable` and `minecraft:trusting`: the items a player tames it, or wins its trust, with, at what chance, and the event then. */
    /** `minecraft:shareables`, what it picks up, and `minecraft:equip_item`, what it puts on. */
    val shareables: Shareables? = null,
    val equipItem: EquipConfig? = null,
    val home: HomeConfig? = null,
    val blockSensor: BlockSensor? = null,
    val growsCrop: GrowsCrop? = null,
    val tameable: Tameable? = null,
    val trusting: Tameable? = null,
    /** `minecraft:healable`: the items that heal it, by how much, and the effects they give. */
    val healable: Healable? = null,
    /** `minecraft:attack_cooldown`: how long after its last attack, drawn in ticks, and the event once over. */
    val attackCooldown: AttackCooldown? = null,
    /** `minecraft:genetics`: its genes, and the birth events their alleles run. */
    val genetics: Genetics? = null,
    /** The actor flags its marker components raise. */
    val flags: Set<Int> = emptySet(),
    /** Its goals, in the order their components came. */
    val behaviors: List<Behavior> = emptyList(),
    /** Every component it has, by name, for `has_component`. */
    val components: Set<String> = emptySet(),
) {
    fun hasFamily(family: String) = family in families

    fun hasComponent(name: String) = namespaced(name) in components

    fun flag(flag: Int) = flag in flags

    val baby get() = flag(11)

    /** Its box as its scale leaves it. */
    val scaledWidth get() = width * scale
    val scaledHeight get() = height * scale

    companion object {
        /** Works out what [components], in the order they were added, make an entity. */
        fun of(components: List<Pair<String, JsonElement>>): Traits {
            val byName = components.toMap()
            fun get(name: String) = byName[name]
            fun has(name: String) = name in byName
            val health = get("minecraft:health")
            val (low, high) = health?.valueOf(DEFAULT_HEALTH) ?: (DEFAULT_HEALTH to DEFAULT_HEALTH)
            val maxHealth = maxOf(1f, health?.obj?.get("max").float(high))
            val box = get("minecraft:collision_box")
            fun dimension(key: String, bare: Float) = maxOf(0f, box?.obj?.get(key).float(if (box != null) DEFAULT_SIZE else bare))
            val physics = get("minecraft:physics")?.obj
            val navigation = components.firstOrNull { it.first.startsWith("minecraft:navigation.") }
            val pathing = navigation?.let { Pathing.of(it.first.removePrefix("minecraft:navigation."), it.second) } ?: Pathing()
            val movement = components.firstOrNull { it.first.startsWith("minecraft:movement.") }
            val jump = components.firstOrNull { it.first.startsWith("minecraft:jump.") }
            val tracking = get("minecraft:game_event_movement_tracking")?.obj
            val pushable = get("minecraft:pushable")?.unwrapped()?.obj
            return Traits(
                maxHealth = maxHealth,
                health = minOf(low, maxHealth) to minOf(high, maxHealth),
                speed = get("minecraft:movement")?.valueOf(0f) ?: (0f to 0f),
                width = dimension("width", BARE_WIDTH),
                height = dimension("height", BARE_HEIGHT),
                scale = get("minecraft:scale")?.unwrapped().float(1f),
                pushable = has("minecraft:pushable_by_entity") || pushable?.get("is_pushable").boolean(false) == true,
                pushableByBlock = has("minecraft:pushable_by_block") || (pushable != null && pushable["is_pushable_by_piston"].boolean(true)),
                gravity = physics == null || physics["has_gravity"].boolean(true),
                collision = physics == null || physics["has_collision"].boolean(true),
                pushTowardsClosestSpace = physics?.get("push_towards_closest_space").boolean(false),
                body = Body.of(::get, sinks = pathing.sinks),
                pathing = pathing,
                preferredPath = PreferredPath.parse(get("minecraft:preferred_path")),
                movement = movement?.first?.removePrefix("minecraft:movement.") ?: "basic",
                glide = get("minecraft:movement.glide").let { g -> g.at("start_speed").float(0.1f) to g.at("speed_when_turning").float(0.2f) },
                jump = jump?.first?.removePrefix("minecraft:jump."),
                dynamicJump = get("minecraft:jump.dynamic")?.let(DynamicJump::parse),
                jumpDelay = get("minecraft:movement.jump")?.obj?.get("jump_delay").let { d ->
                    (d as? kotlinx.serialization.json.JsonArray)?.let { it.getOrNull(0).float(0f) to it.getOrNull(1).float(0f) } ?: d.float(0f).let { it to it }
                },
                teleport = get("minecraft:teleport")?.obj?.let { t ->
                    val cube = t["random_teleport_cube"].list?.takeIf { it.size == 3 }?.map { it.float(0f) } ?: listOf(32f, 16f, 32f)
                    Teleport(
                        t["random_teleports"].boolean(true), (t["min_random_teleport_time"].float(0f) * 20).toInt(), (t["max_random_teleport_time"].float(20f) * 20).toInt(),
                        cube, t["target_distance"].float(16f), t["target_teleport_chance"].float(1f), t["light_teleport_chance"].float(0.01f),
                        t["dark_teleport_chance"].float(0.01f), t["teleports_on_projectile_hit"].boolean(false),
                    )
                },
                reflect = get("minecraft:reflect_projectiles")?.obj?.let { r ->
                    Reflect(
                        r["reflected_projectiles"].list.orEmpty().mapNotNull { it.text?.removePrefix("minecraft:") }.toSet(),
                        molang(r["azimuth_angle"]) ?: Molang.constant(180f), molang(r["elevation_angle"]) ?: Molang.constant(0f), molang(r["reflection_scale"]) ?: Molang.constant(1f),
                    )
                },
                peek = get("minecraft:peek")?.obj?.let { p -> Peek(Trigger.parse(p["on_open"]), Trigger.parse(p["on_close"]), Trigger.parse(p["on_target_open"])) },
                lookedAt = get("minecraft:looked_at")?.obj?.let { l ->
                    LookedAt(
                        l["search_radius"].float(10f), (l["min_looked_at_duration"].float(0f) * 20).toInt(), l["looked_at_cooldown"].range(0f to 0f),
                        l["field_of_view"].float(26f), l["scale_fov_by_distance"].boolean(true), l["set_target"].text ?: "once_and_stop_scanning",
                        Filter.of(l["filters"]), Trigger.parse(l["looked_at_event"]), Trigger.parse(l["not_looked_at_event"]),
                    )
                },
                admire = get("minecraft:admire_item")?.obj?.let { a -> Admire(a["duration"].int(10) * 20, a["cooldown_after_being_attacked"].int(10) * 20) }
                    ?: if (has("minecraft:admire_item")) Admire(200, 200) else null,
                barter = get("minecraft:barter")?.obj?.let { b -> Barter(b["barter_table"].text.orEmpty(), b["cooldown_after_being_attacked"].int(10) * 20) },
                celebrate = get("minecraft:celebrate_hunt")?.obj?.let { c ->
                    Celebrate(
                        Filter.of(c["celebration_targets"]), c["broadcast"].boolean(false), c["radius"].float(0f), c["duration"].int(0) * 20,
                        c["celebrate_sound"].nonEmptyText() ?: "celebrate", c["sound_interval"].range(0f to 0f),
                    )
                },
                groupSize = get("minecraft:group_size")?.obj?.let { g -> GroupSize(g["radius"].float(0f), Filter.of(g["filters"])) },
                hitBoxes = get("minecraft:custom_hit_test")?.obj?.get("hitboxes").objects().map { h ->
                    val half = maxOf(h["width"].float(0f), 0f) / 2
                    val up = maxOf(h["height"].float(0f), 0f) / 2
                    val pivot = (h["pivot"] as? kotlinx.serialization.json.JsonArray)?.takeIf { it.size == 3 }?.map { it.float(0f) } ?: listOf(0f, 0f, 0f)
                    HitBox(
                        floatArrayOf(pivot[0] - half, pivot[1] - up, pivot[2] - half),
                        floatArrayOf(pivot[0] + half, pivot[1] + up, pivot[2] + half),
                        pivot.toFloatArray(),
                    )
                },
                areaAttack = get("minecraft:area_attack")?.obj?.let { a ->
                    AreaAttack(a["damage_range"].float(0.2f), (a["damage_cooldown"].float(0f) * 20).toInt(), Filter.of(a["entity_filter"]))
                },
                canClimb = has("minecraft:can_climb"),
                canFly = has("minecraft:can_fly"),
                followRange = get("minecraft:follow_range")?.valueOf(DEFAULT_FOLLOW_RANGE)?.first ?: DEFAULT_FOLLOW_RANGE,
                families = get("minecraft:type_family")?.obj?.get("family").strings(),
                breathable = get("minecraft:breathable")?.obj?.let(::breathable) ?: Breathable(),
                burnsInDaylight = has("minecraft:burns_in_daylight"),
                explode = get("minecraft:explode")?.obj?.let { e ->
                    Explode(e["fuse_length"].secondsRange(0f to 0f), e["power"].float(3f), e["fuse_lit"].boolean(false), e["causes_fire"].boolean(false), e["breaks_blocks"].boolean(true))
                },
                targetSensor = get("minecraft:target_nearby_sensor")?.obj?.let { t ->
                    TargetSensor(t["inside_range"].float(1f), t["outside_range"].float(5f), t["must_see"].boolean(false), Trigger.parse(t["on_inside_range"]), Trigger.parse(t["on_outside_range"]), Trigger.parse(t["on_vision_lost_inside_range"]))
                },
                onTargetAcquired = get("minecraft:on_target_acquired")?.let { Trigger.parse(it) },
                onTargetEscape = get("minecraft:on_target_escape")?.let { Trigger.parse(it) },
                angry = get("minecraft:angry")?.obj?.let { a ->
                    Angry(
                        a["duration"].int(25), a["duration_delta"].int(0), Trigger.parse(a["calm_event"]),
                        broadcast = a["broadcast_anger"].boolean(false), onAttacked = a["broadcast_anger_on_being_attacked"].boolean(false),
                        range = a["broadcast_range"].int(20), targets = a["broadcast_targets"].strings(), broadcastFilters = Filter.of(a["broadcast_filters"]),
                    )
                },
                onFriendlyAnger = get("minecraft:on_friendly_anger")?.let { Trigger.parse(it) },
                mobEffect = get("minecraft:mob_effect")?.obj?.let { e ->
                    MobEffectAura(
                        e["effect_range"].float(0f), e["mob_effect"].text.orEmpty().removePrefix("minecraft:"), (e["effect_time"].float(0f) * 20).toInt(),
                        (e["cooldown_time"].float(0f) * 20).toInt(), e["ambient"].boolean(false), Filter.of(e["entity_filter"]),
                    )
                },
                tradeTable = get("minecraft:economy_trade_table")?.obj?.let { t ->
                    // The discounts left out are -25 for the low tiers and -20 for the high, and -20 for a cure nearby.
                    fun pair(key: String) = t[key].range(-25f to -20f).let { it.first.toInt() to it.second.toInt() }
                    t["table"].text?.let { TradeTableComponent(it, t["display_name"].text.orEmpty(), pair("cured_discount"), pair("max_cured_discount"), t["nearby_cured_discount"].int(-20)) }
                },
                dweller = get("minecraft:dweller")?.let(DwellerConfig::parse),
                scheduler = get("minecraft:scheduler")?.obj?.get("scheduled_events").objects().mapNotNull { Trigger.parse(it) },
                skinId = get("minecraft:skin_id")?.unwrapped()?.int(0),
                combatRegeneration = get("minecraft:combat_regeneration")?.obj?.let { (it["regeneration_duration"].float(5f) * 20).toInt() },
                effectImmune = get("minecraft:mob_effect_immunity")?.obj?.get("mob_effects").strings().mapTo(HashSet()) { it.removePrefix("minecraft:") },
                shooter = get("minecraft:shooter")?.obj?.let { s -> Shooter(
                        s["def"].text?.let(::namespaced) ?: "minecraft:arrow", s["aux_val"].int(-1), s["power"].float(0f),
                        s["projectiles"]?.objects().orEmpty().map { p ->
                            ShooterChoice(p["def"].text?.let(::namespaced) ?: "minecraft:arrow", p["aux_val"].int(-1), p["chance"].float(1f), Filter.of(p["filters"]), p["lose_target"].boolean(false))
                        },
                    )
                },
                equipmentTable = get("minecraft:equipment")?.obj?.get("table").text,
                attack = get("minecraft:attack")?.obj?.let { a ->
                    Attack(a["damage"].range(0f to 0f), a["effect_name"].text?.let(::namespaced), a["effect_duration"].float(0f))
                } ?: get("minecraft:attack_damage")?.let { a ->
                    // A cat's and ocelot's `attack_damage` sets the same attack damage, as their pounce hits by.
                    a.unwrapped().float(0f).let { Attack(it to it, null, 0f) }
                },
                fireImmune = has("minecraft:fire_immune"),
                knockbackResistance = get("minecraft:knockback_resistance")?.unwrapped().float(0f),
                bandwidthOptimized = has("minecraft:conditional_bandwidth_optimization"),
                emitFlap = tracking?.get("emit_flap").boolean(false),
                emitMove = tracking == null || tracking["emit_move"].boolean(true),
                emitSwim = tracking == null || tracking["emit_swim"].boolean(true),
                loot = get("minecraft:loot")?.obj?.get("table").text,
                experience = molang(get("minecraft:experience_reward")?.obj?.get("on_death")),
                bredExperience = molang(get("minecraft:experience_reward")?.obj?.get("on_bred")),
                interactions = get("minecraft:interact")?.let(::interactions).orEmpty(),
                damageSensor = get("minecraft:damage_sensor")?.let(::damageTriggers).orEmpty(),
                hurtConditions = get("minecraft:hurt_on_condition")?.let(::hurtConditions).orEmpty(),
                environmentSensor = get("minecraft:environment_sensor")?.obj?.get("triggers").objects().mapNotNull { Trigger.parse(it) },
                onHurt = get("minecraft:on_hurt").trigger(),
                onHurtByPlayer = get("minecraft:on_hurt_by_player").trigger(),
                rideable = get("minecraft:rideable")?.obj?.let(::rideable),
                addRiders = get("minecraft:addrider")?.obj?.let(::addRiders).orEmpty(),
                trail = get("minecraft:trail")?.obj?.let(::trail),
                entitySensor = get("minecraft:entity_sensor")?.obj?.let(::entitySensor),
                flocking = get("minecraft:flocking")?.obj?.let(Flocking::parse),
                dryingOut = get("minecraft:drying_out_timer")?.obj?.let { d ->
                    DryingOut(
                        (d["total_time"].float(0f) * 20).toInt(), (d["water_bottle_refill_time"].float(0f) * 20).toInt(),
                        Trigger.parse(d["dried_out_event"]), Trigger.parse(d["stopped_drying_out_event"]), Trigger.parse(d["recover_after_dried_out_event"]),
                    )
                },
                damageOverTime = get("minecraft:damage_over_time")?.obj?.let { d -> d["damage_per_hurt"].int(1).toFloat() to (d["time_between_hurt"].float(0f) * 20).toInt() },
                knockback = get("minecraft:apply_knockback_rules")?.obj?.get("presets").objects().firstOrNull()?.let {
                    it["horizontal_power"].float(0f) to it["vertical_power"].float(0f)
                },
                controlItems = get("minecraft:item_controllable")?.obj?.get("control_items").items(),
                boostable = get("minecraft:boostable")?.obj?.let(::boostable),
                jumpStrength = get("minecraft:horse.jump_strength")?.valueOf(0.7f),
                equippable = get("minecraft:equippable")?.obj?.let(EquipSlot::all).orEmpty(),
                inventory = get("minecraft:inventory")?.obj?.let(MobInventory::of),
                tamemount = get("minecraft:tamemount")?.obj?.let(Tamemount::of),
                strength = get("minecraft:strength")?.obj?.let { it["value"].int(1) to it["max"].int(5) },
                dash = get("minecraft:dash_action")?.obj?.let(Dash::of),
                transformation = get("minecraft:transformation")?.obj?.let(::transformation),
                spellEffects = get("minecraft:spell_effects")?.obj?.let(::spellEffects),
                ageable = get("minecraft:ageable")?.obj?.let(::ageable),
                breedable = get("minecraft:breedable")?.obj?.let { breedable(it, get("minecraft:offspring")?.obj) },
                offspring = get("minecraft:offspring")?.obj?.let(::offspring),
                leashable = get("minecraft:leashable")?.obj?.let(::leashable),
                nameable = get("minecraft:nameable")?.obj?.let(::nameable),
                despawn = get("minecraft:despawn")?.obj?.let(::despawn),
                spawnEntity = get("minecraft:spawn_entity")?.obj?.let(::spawnEntity).orEmpty(),
                timer = get("minecraft:timer")?.obj?.let(::timer),
                ambient = get("minecraft:ambient_sound_interval")?.obj?.let(::ambient),
                colour = get("minecraft:color")?.unwrapped()?.int(0)?.coerceIn(0, 15),
                colour2 = get("minecraft:color2")?.unwrapped()?.int(0)?.coerceIn(0, 15),
                variant = get("minecraft:variant")?.unwrapped()?.int(0),
                markVariant = get("minecraft:mark_variant")?.unwrapped()?.int(0),
                dyeable = get("minecraft:is_dyeable")?.obj?.get("interact_text").text ?: if (has("minecraft:is_dyeable")) "" else null,
                shareables = get("minecraft:shareables")?.obj?.let { sh ->
                    Shareables(
                        (sh["items"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
                            val o = e.obj ?: return@mapNotNull null
                            Shareable(
                                ItemDescriptor.parse(o["item"]) ?: return@mapNotNull null,
                                o["want_amount"].int(-1), o["surplus_amount"].int(-1), o["max_amount"].int(-1), o["pickup_limit"].int(-1),
                                o["priority"].int(0), o["stored_in_inventory"].boolean(false), o["consume_item"].boolean(false),
                                o["pickup_only"].boolean(false), o["craft_into"].text,
                                o["admire"].boolean(false), o["barter"].boolean(false),
                            )
                        },
                        sh["all_items"].boolean(false), sh["all_items_max_amount"].int(-1), sh["singular_pickup"].boolean(false),
                        sh["all_items_want_amount"].int(-1), sh["all_items_surplus_amount"].int(-1),
                    )
                },
                equipItem = get("minecraft:equip_item")?.let { e ->
                    EquipConfig(ItemDescriptor.all(e.obj?.get("excluded_items")), e.obj?.get("can_wear_armor").boolean(true))
                },
                home = get("minecraft:home")?.let { h ->
                    val o = h.obj
                    HomeConfig(o?.get("restriction_radius").int(-1), o?.get("restriction_type").text ?: "none", o?.get("home_block_list").strings().map(::blockId))
                },
                blockSensor = get("minecraft:block_sensor")?.obj?.let { b ->
                    val sources = when (val v = b["sources"]) {
                        is kotlinx.serialization.json.JsonArray -> v.mapNotNull { Filter.of(it) }
                        else -> listOfNotNull(Filter.of(v))
                    }
                    val onBreak = b["on_break"].objects().mapNotNull { entry ->
                        val blocks = (entry["block_list"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                            .mapNotNull { it.text ?: it.obj?.get("name").text }.map(::blockId)
                        Trigger.parse(entry["on_block_broken"])?.let { blocks to it }
                    }
                    BlockSensor(b["sensor_radius"].float(0f), sources, onBreak)
                },
                growsCrop = get("minecraft:grows_crop")?.obj?.let { GrowsCrop(it["charges"].int(10), it["chance"].float(0f)) },
                tameable = get("minecraft:tameable")?.obj?.let { Tameable(it["probability"].float(1f), it["tame_items"].items(), Trigger.parse(it["tame_event"])) },
                trusting = get("minecraft:trusting")?.obj?.let { Tameable(it["probability"].float(1f), it["trust_items"].items(), Trigger.parse(it["trust_event"])) },
                healable = get("minecraft:healable")?.obj?.let(::healable),
                attackCooldown = get("minecraft:attack_cooldown")?.obj?.let { c ->
                    AttackCooldown(c["attack_cooldown_time"].secondsRange(0f to 0f), Trigger.parse(c["attack_cooldown_complete_event"]))
                },
                genetics = get("minecraft:genetics")?.obj?.let(Genetics::parse),
                flags = MARKER_FLAGS.filterKeys { has(it) }.values.toSet(),
                behaviors = components.filter { it.first.startsWith("minecraft:behavior.") }
                    .map { (name, settings) -> Behavior(name.removePrefix("minecraft:behavior."), settings.obj?.get("priority").int(0), settings) },
                components = byName.keys,
            )
        }

        private fun healable(h: JsonObject) = Healable(
            items = h["items"].objects().mapNotNull { entry ->
                val item = entry["item"].text?.let { itemName(it) } ?: return@mapNotNull null
                val effects = entry["effects"].objects().mapNotNull { e ->
                    HealEffect(e["name"].text ?: return@mapNotNull null, e["duration"].int(0), e["amplifier"].int(0), e["chance"].float(1f))
                }
                HealItem(item, entry["heal_amount"].float(0f), effects)
            },
            forceUse = h["force_use"].boolean(false),
            filters = Filter.of(h["filters"]),
        )

        private fun molang(value: JsonElement?): Molang? = value.text?.let { Molang.parse(it) } ?: value.number?.let { Molang.constant(it.toFloat()) }

        private fun breathable(b: JsonObject): Breathable {
            val base = Breathable()
            // The bee's and allay's files spell these totalSupply and suffocateTime, which the game takes.
            fun seconds(key: String, camel: String, default: Float) = ((b[key] ?: b[camel]).float(default) * TICKS_PER_SECOND).toInt()
            return Breathable(
                present = true,
                total = seconds("total_supply", "totalSupply", 15f),
                breathesAir = b["breathes_air"].boolean(base.breathesAir),
                breathesWater = b["breathes_water"].boolean(base.breathesWater),
                breathesLava = b["breathes_lava"].boolean(base.breathesLava),
                breathesSolids = b["breathes_solids"].boolean(base.breathesSolids),
                generatesBubbles = b["generates_bubbles"].boolean(base.generatesBubbles),
                suffocate = seconds("suffocate_time", "suffocateTime", -20f),
            )
        }

        private fun interactions(value: JsonElement): List<Interaction> = value.unwrapped().obj?.get("interactions").objects().map { entry ->
            Interaction(
                cooldown = entry["cooldown"].seconds(0f),
                afterAttacked = maxOf(0, entry["cooldown_after_being_attacked"].seconds(0f)),
                // A milking's on_interact has filters and no event: the filters still decide it.
                onInteract = entry["on_interact"]?.let { on -> Trigger.parse(on) ?: on.obj?.get("filters")?.let { Trigger("", filters = Filter.parse(it)) } },
                useItem = entry["use_item"].bool ?: false,
                hurtItem = entry["hurt_item"].number?.toInt() ?: 0,
                healthAmount = entry["health_amount"].float(0f),
                spawnItems = entry["spawn_items"].obj?.get("table").text,
                addItems = entry["add_items"].obj?.get("table").text,
                transformToItem = entry["transform_to_item"].text?.let { itemName(it) },
                sounds = entry["play_sounds"].strings(),
                swing = entry["swing"].boolean(false),
                interactText = entry["interact_text"].nonEmptyText() ?: "",
                equipSlot = entry["equip_item_slot"].text,
                dropSlot = entry["drop_item_slot"].text,
                dropOffset = entry["drop_item_y_offset"].float(0f),
                giveItem = entry["give_item"].boolean(false),
                takeItem = entry["take_item"].boolean(false),
                admire = entry["admire"].boolean(false),
                barter = entry["barter"].boolean(false),
            )
        }

        private fun damageTriggers(value: JsonElement): List<DamageTrigger> = value.obj?.get("triggers").objects().map { t ->
            val dealt = t["deals_damage"]
            val deals = when {
                dealt.bool == false -> Deals.NO
                dealt.text == "no" -> Deals.NO
                dealt.text == "no_but_side_effects_apply" -> Deals.NO_BUT_SIDE_EFFECTS
                dealt.text == "no_but_entity_effects_apply" -> Deals.NO_BUT_ENTITY_EFFECTS
                else -> Deals.YES
            }
            val onDamage = t["on_damage"]
            DamageTrigger(
                cause = t["cause"].text?.takeIf { it != "all" },
                deals = deals,
                multiplier = t["damage_multiplier"].float(1f),
                modifier = t["damage_modifier"].float(0f),
                onDamage = Trigger.parse(onDamage),
                filters = Filter.of(onDamage.obj?.get("filters")),
                sound = t["on_damage_sound_event"].text,
            )
        }

        /** The causes `minecraft:hurt_on_condition` hurts with. Lava's is left to the world's own hurt. */
        private val HURT_CAUSES = mapOf(
            "drowning" to "drowning", "fire" to "fire", "fire_tick" to "fire", "contact" to "contact", "magic" to "magic",
            "wither" to "wither", "suffocation" to "suffocation", "temperature" to "temperature",
        )

        private fun hurtConditions(value: JsonElement): List<HurtCondition> = value.obj?.get("damage_conditions").list.orEmpty().mapNotNull { condition ->
            val cause = HURT_CAUSES[condition.obj?.get("cause").nonEmptyText() ?: "none"] ?: return@mapNotNull null
            HurtCondition(Filter.of(condition.obj?.get("filters")), cause, condition.obj?.get("damage_per_tick").float(1f))
        }

        /** `minecraft:entity_sensor`, as Basalt reads it. */
        private fun entitySensor(value: JsonObject) = EntitySensor(
            relativeRange = value["relative_range"].boolean(true),
            playersOnly = value["find_players_only"].boolean(false),
            subsensors = value["subsensors"].objects().map { entry ->
                val (xz, y) = entry["range"].range(10f to 10f)
                val most = entry["maximum_count"].int(-1)
                Subsensor(
                    range = xz to y,
                    yOffset = entry["y_offset"].float(0f),
                    minimum = entry["minimum_count"].int(1),
                    maximum = most.takeIf { it >= 0 },
                    cooldown = maxOf(0f, entry["cooldown"].float(-1f) * 20f).toLong(),
                    requireAll = entry["require_all"].boolean(false),
                    event = Trigger.parse(entry["event"]),
                    filters = Filter.of(entry["event_filters"]),
                )
            },
        )

        /** `minecraft:trail`, as Basalt's: none for a shaped one, the cold sulfur cube's. */
        private fun trail(value: JsonObject): Trail? {
            if (listOf("shape", "extent", "placement_conditions", "placement_checks", "place_only_on_block_position_change").any { it in value }) return null
            val block = value["block_type"].text ?: "minecraft:air"
            val axes = (value["offset"] ?: value["spawn_offset"]).list.orEmpty()
            val offset = FloatArray(3) { axis -> axes.getOrNull(axis).float(0f).toInt().coerceIn(-16, 16).toFloat() }
            return Trail(if (':' in block) block else "minecraft:$block", Filter.of(value["placement_filter"] ?: value["spawn_filter"]), offset)
        }

        /** `minecraft:addrider`: its `riders` list, or the older single `entity_type` and `spawn_event`. */
        private fun addRiders(value: JsonObject): List<Pair<String, String?>> {
            val listed = value["riders"].objects().mapNotNull { rider -> rider["entity_type"].text?.let { it to rider["spawn_event"].text } }
            return listed.ifEmpty { listOfNotNull(value["entity_type"].text?.let { it to value["spawn_event"].text }) }
        }

        /**
         * The player's `minecraft:rideable`, as player.json gives it: two
         * shoulder seats for a tamed parrot, the second taken by the second.
         */
        val PLAYER_RIDEABLE: Rideable by lazy {
            rideable(
                kotlinx.serialization.json.Json.parseToJsonElement(
                    """{"family_types":["parrot_tame"],"pull_in_entities":true,"seat_count":2,"seats":[""" +
                        """{"lock_rider_rotation":0,"min_rider_count":0,"max_rider_count":0,"position":[0.4,-0.2,-0.1]},""" +
                        """{"lock_rider_rotation":0,"min_rider_count":1,"max_rider_count":2,"position":[-0.4,-0.2,-0.1]}]}""",
                ) as JsonObject,
            )
        }

        private fun rideable(value: JsonObject): Rideable {
            val seats = value["seats"].objects().map { seat ->
                val at = seat["position"].list
                Seat(
                    position = List(3) { at?.getOrNull(it).float(0f) },
                    minRiders = maxOf(0, seat["min_rider_count"].int(0)),
                    maxRiders = maxOf(0, seat["max_rider_count"].int(0)),
                    lockRotation = seat["lock_rider_rotation"]?.float(181f),
                    rotateBy = seat["rotate_rider_by"].float(0f),
                )
            }
            return Rideable(
                seatCount = maxOf(0, value["seat_count"].int(1)),
                controllingSeat = maxOf(0, value["controlling_seat"].int(0)),
                crouchingSkipInteract = value["crouching_skip_interact"].boolean(true),
                riderCanInteract = value["rider_can_interact"].boolean(false),
                pullIn = value["pull_in_entities"].boolean(false),
                passengerMaxWidth = value["passenger_max_width"].float(0f),
                familyTypes = value["family_types"].strings(),
                seats = seats,
                interactText = value["interact_text"].nonEmptyText() ?: "",
                enterEvent = value["on_rider_enter_event"].nonEmptyText(),
                exitEvent = value["on_rider_exit_event"].nonEmptyText(),
                dismountOnTop = value["dismount_mode"].text == "on_top_center",
            )
        }

        private fun boostable(value: JsonObject) = Boostable(
            multiplier = value["speed_multiplier"].float(0f),
            duration = value["duration"].seconds(0f),
            items = value["boost_items"].objects().mapNotNull { entry ->
                BoostItem(itemName(entry["item"].nonEmptyText() ?: return@mapNotNull null), entry["damage"].int(0), entry["replace_item"].nonEmptyText()?.let { itemName(it) })
            },
        )

        private fun spellEffects(value: JsonObject) = SpellEffects(
            add = value["add_effects"].objects().mapNotNull { entry ->
                SpellEffect(entry["effect"].nonEmptyText() ?: return@mapNotNull null, entry["amplifier"].int(0), entry["duration"].int(0) * 20, entry["visible"].boolean(true), entry["ambient"].boolean(false))
            },
            remove = value["remove_effects"].strings(),
        )

        private fun transformation(value: JsonObject): Transformation {
            val delay = value["delay"]
            val delayObject = delay.obj
            return Transformation(
                into = value["into"].text ?: "",
                delay = if (delayObject != null) delayObject["value"].seconds(0f) else delay.seconds(0f),
                range = if (delayObject != null) delayObject["range_min"].seconds(0f) to delayObject["range_max"].seconds(0f) else 0 to 0,
                assistChance = delayObject?.get("block_assist_chance").float(0f),
                assistRadius = delayObject?.get("block_radius").int(0),
                assistMax = delayObject?.get("block_max").int(0),
                blockChance = delayObject?.get("block_chance").float(0f),
                assistBlocks = delayObject?.get("block_types").strings(),
                dropEquipment = value["drop_equipment"].boolean(false),
                preserveEquipment = value["preserve_equipment"].boolean(false),
                keepLevel = value["keep_level"].boolean(false),
                beginSound = value["begin_transform_sound"].nonEmptyText(),
                sounds = value["transformation_sound"].strings(),
                add = value["add"].obj?.get("component_groups").strings(),
            )
        }

        /** A feed item's growth, when it gives its own: a tenth of the way up otherwise. */
        private fun feedGrowths(value: JsonElement?): List<Float> = when (value) {
            null -> emptyList()
            is kotlinx.serialization.json.JsonArray -> value.map { it.obj?.get("growth").float(0.1f) }
            else -> listOf(value.obj?.get("growth").float(0.1f))
        }

        private fun ageable(value: JsonObject) = Ageable(
            duration = value["duration"].seconds(1200f),
            growUp = value["grow_up"].trigger(),
            dropItems = value["drop_items"].items(),
            feedItems = value["feed_items"].items(),
            feedGrowth = feedGrowths(value["feed_items"]),
            pauseItems = value["pause_growth_items"].items(),
            resetItems = value["reset_growth_items"].items(),
            onPause = value["on_pause_growth"].trigger(),
            onReset = value["on_reset_growth"].trigger(),
        )

        /** A feed or breed item list: names, or objects with an `item` and a `result_item`. */
        private fun itemsWithResults(value: JsonElement?): List<Pair<String, String?>> {
            fun one(v: JsonElement): Pair<String, String?>? {
                val name = v.text ?: v.obj?.get("item").text ?: return null
                return itemName(name) to v.obj?.get("result_item").text?.let { itemName(it) }
            }
            return when (value) {
                null -> emptyList()
                is kotlinx.serialization.json.JsonArray -> value.mapNotNull(::one)
                else -> listOfNotNull(one(value))
            }
        }

        private fun breedable(value: JsonObject, offspring: JsonObject?): Breedable {
            val breedsWith = mutableListOf<BreedType>()
            fun legacy(o: JsonElement) = BreedType(o.obj?.get("mate_type").text ?: "", o.obj?.get("baby_type").text ?: "", o.obj?.get("breed_event").trigger())
            val mates = value["breeds_with"]
            when {
                mates is kotlinx.serialization.json.JsonArray -> breedsWith += mates.map(::legacy)
                mates is JsonObject && "mate_type" in mates -> breedsWith += legacy(mates)
                mates is JsonObject -> for ((mate, event) in mates.entries.sortedBy { it.key }) {
                    breedsWith += BreedType(mate, "", event.obj?.takeIf { it.isNotEmpty() }?.let { Trigger.parse(it) })
                }
            }
            offspring?.get("offspring_pairs").obj?.forEach { (mate, baby) ->
                val babyName = baby.text ?: return@forEach
                breedsWith.replaceAll { if (it.mate == mate) it.copy(baby = babyName) else it }
            }
            return Breedable(
                requireTame = value["require_tame"].boolean(true),
                requireFullHealth = value["require_full_health"].boolean(false),
                causesPregnancy = value["causes_pregnancy"].boolean(false),
                extraBabyChance = value["extra_baby_chance"].float(0f),
                cooldown = value["breed_cooldown"].seconds(60f),
                breedItems = itemsWithResults(value["breed_items"]),
                breedsWith = breedsWith,
                transformToItem = value["transform_to_item"].text?.let { itemName(it) },
                inheritTamed = (offspring?.get("inherit_tamed") ?: value["inherit_tamed"]).boolean(true),
                allowSitting = value["allow_sitting"].boolean(false),
                combineColours = offspring?.get("combine_parent_colors").boolean(false),
                environment = value["environment_requirements"].objects().map { o ->
                    BreedEnvironment(o["blocks"].strings(), o["count"].int(0), o["radius"].float(0f))
                },
            )
        }

        private fun offspring(value: JsonObject): Offspring {
            fun factor(key: String) = value["mutation_factor"].obj?.get(key).float(0f)
            fun range(key: String): Pair<Int, Int> {
                val pair = value[key].list?.takeIf { it.size == 2 } ?: return 0 to 0
                return (pair[0].number?.toInt() ?: 0) to (pair[1].number?.toInt() ?: 0)
            }
            return Offspring(
                blend = value["blend_attributes"].boolean(true),
                parentCentric = value["parent_centric_attribute_blending"].strings(),
                mutation = listOf(factor("variant"), factor("extra_variant"), factor("color")),
                random = value["mutation_strategy"].text == "random",
                variants = range("random_variant_mutation_interval"),
                extraVariants = range("random_extra_variant_mutation_interval"),
                inheritedProperties = value["property_inheritance"].obj?.keys?.sorted().orEmpty(),
            )
        }

        private fun leashable(value: JsonObject): Leashable {
            fun preset(o: JsonObject) = LeashPreset(o["soft_distance"].float(4f), o["hard_distance"].float(6f), o["max_distance"].float(10f), Filter.of(o["filter"]))
            val presets = value["presets"].objects().map(::preset).toMutableList()
            // An older file keeps its distances at the top, read as one more preset.
            if (listOf("soft_distance", "hard_distance", "max_distance").any { it in value }) presets += preset(value).copy(filter = null)
            return Leashable(
                presets = presets,
                canBeStolen = value["can_be_stolen"].boolean(true),
                onUnleashInteractOnly = value["on_unleash_interact_only"].boolean(false),
                onLeash = value["on_leash"].trigger(),
                onUnleash = value["on_unleash"].trigger(),
            )
        }

        private fun nameable(value: JsonObject) = Nameable(
            renames = value["allow_name_tag_renaming"].boolean(true),
            actions = value["name_actions"].objects().map { it["name_filter"].strings() to it["on_named"].trigger() },
            defaultTrigger = value["default_trigger"].trigger(),
        )

        private fun despawn(value: JsonObject): Despawn {
            val distance = value["despawn_from_distance"]?.obj
            return Despawn(
                fromDistance = "despawn_from_distance" in value,
                minDistance = distance?.get("min_distance").float(32f),
                maxDistance = distance?.get("max_distance").float(128f),
                fromInactivity = value["despawn_from_inactivity"].boolean(true),
                inactivity = value["min_range_inactivity_timer"].int(30) * 20,
                fromChance = value["despawn_from_chance"].boolean(true),
                chance = value["min_range_random_chance"].int(800),
                fromEdge = value["despawn_from_simulation_edge"].boolean(true),
                filters = Filter.of(value["filters"]),
                removeChildren = value["remove_child_entities"].boolean(false),
            )
        }

        private fun spawnEntity(value: JsonObject): List<SpawnEntity> = (value["entities"]?.objects() ?: listOf(value)).map { e ->
            SpawnEntity(
                wait = e["min_wait_time"].seconds(300f) to e["max_wait_time"].seconds(600f),
                item = itemName(e["spawn_item"].text ?: "egg"),
                sound = e["spawn_sound"].text ?: "plop",
                filters = Filter.of(e["filters"]),
                entity = e["spawn_entity"].nonEmptyText(),
                event = e["spawn_event"].nonEmptyText() ?: EntityDefinition.BORN,
                method = e["spawn_method"].nonEmptyText() ?: "born",
                count = e["num_to_spawn"].int(1),
                singleUse = e["single_use"].boolean(false),
                shouldLeash = e["should_leash"].boolean(false),
            )
        }

        private fun timer(value: JsonObject) = Timer(
            looping = value["looping"].boolean(true),
            randomInterval = value["randomInterval"].boolean(true),
            time = value["time"].secondsRange(0f to 0f),
            choices = value["random_time_choices"].objects().map { it["weight"].int(0) to it["value"].seconds(0f) },
            event = value["time_down_event"].trigger(),
        )

        /** Every `value` seconds, at half again, rounded, as the game's ambient sound system counts. */
        private fun ambient(value: JsonObject) = AmbientSound(
            event = value["event_name"].nonEmptyText() ?: "ambient",
            every = Math.round(20f * value["value"].float(8f) * 0.5f),
            range = value["range"].float(16f),
            picks = value["event_names"].list.orEmpty().mapNotNull { it.obj }.map { entry ->
                (Molang.parse(entry["condition"].nonEmptyText() ?: "") ?: Molang.constant(0f)) to (entry["event_name"].nonEmptyText() ?: "")
            },
        )
    }
}

/** A block's name as a list writes it, with its namespace. */
internal fun blockId(name: String) = if (':' in name) name else "minecraft:$name"
