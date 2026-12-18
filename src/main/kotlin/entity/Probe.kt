package org.koremc.entity

import kotlin.random.Random

/**
 * What filter tests and Molang can ask of an entity run by its
 * definition, which the server's own entity answers: its definition and
 * where it stands in it, and what's true of it now.
 */
interface EntityView {
    val definition: EntityDefinition
    val state: EntityState
    val traits: Traits
    val health: Float
    val inWater: Boolean get() = false
    val underwater: Boolean get() = false
    val inLava: Boolean get() = false
    /** Whether it touches water: in it, or out in the rain. */
    val inContactWithWater: Boolean get() = inWater
    /** In water, or out in the rain under the open sky at its eyes. */
    val inWaterOrRain: Boolean get() = inWater
    val onFire: Boolean get() = false
    val onGround: Boolean get() = true
    val riding: Boolean get() = false
    val riders: Int get() = 0
    /** Who last hurt it, by entity ID. */
    val lastHurtBy: Long? get() = null
    /** `behavior.panic` is running. */
    val panicking: Boolean get() = false

    /** Whether a player rides it in its controlling seat. */
    val controlledByPlayer: Boolean get() = false
    val hasTarget: Boolean get() = false
    /** Whether it's hurt, below its most health. */
    val missingHealth: Boolean get() = health < traits.maxHealth
    /** How far its target is, if it has one. */
    val targetDistance: Float? get() = null
    val leashed: Boolean get() = false
    /** The effects on it, by name, as `speed`. */
    val effectNames: Set<String> get() = emptySet()
    /** Who holds its lead, by entity ID, which `is_leashed_to` asks. */
    val leashHolder: Long? get() = null
    /** Its `avoid_mob_type` is running, which `is_avoiding_mobs` asks. */
    val avoidingMobs: Boolean get() = false
    /** Whether it has any trade left, which `has_trade_supply` asks. */
    val hasTradeSupply: Boolean get() = false

    /** What it holds in its main hand, `minecraft:air` for nothing. */
    val heldItem: String get() = AIR
    /** How bright it is where it is, 0 to 1. */
    val brightness: Float get() = 1f

    /** What it wears, head, chest, legs, feet and body, `minecraft:air` where nothing. */
    val armour: List<String> get() = emptyList()

    /** Whether it sits, as a camel does. */
    val sitting: Boolean get() = false

    /** Whether it's tame, and who owns it, by entity ID. */
    val tamed: Boolean get() = traits.flag(28)
    val owner: Long? get() = null
    /** How far its owner is, squared, while they're here. */
    val ownerDistance2: Float? get() = null

    /** What its inventory holds, by name, a horse's saddle and armour. */
    val inventoryItems: List<String> get() = emptyList()

    /** The players it trusts, by UUID, with `minecraft:trust`. */
    val trusted: Set<String> get() = emptySet()
    /** Asleep, as a fox naps. */
    val sleeping: Boolean get() = false
    /** No open sky above its eyes, or null where that isn't known. */
    val underground: Boolean? get() = null
    /** The weather falling where it stands: `clear`, or `rain`, and `thunderstorm` with it, or `snow`. */
    val weatherHere: Set<String>? get() = null

    /** Its colour, by its place in [DYE_COLOURS]. */
    val colour: Int get() = traits.colour ?: 0
    val tags: Set<String> get() = emptySet()
}

/** What filter tests can ask of a player, as an entity's `other`. */
interface PlayerView {
    val heldItem: String get() = AIR
    val health: Float get() = 20f
    /** The effects on them, by name, as `slowness`. */
    val effectNames: Set<String> get() = emptySet()
    val armour: List<String> get() = emptyList()
    val inWater: Boolean get() = false
    val underwater: Boolean get() = false
    val riding: Boolean get() = false
    val sneaking: Boolean get() = false
    val sprinting: Boolean get() = false
    /** Their entity ID, which `was_last_hurt_by` asks of, and their UUID, which a fox trusts them by. */
    val id: Long? get() = null
    val uuid: String? get() = null
    /** What they hold in their other hand. */
    val offhandItem: String get() = AIR
    /**
     * What's in the hand they're interacting with: the off-hand, if that's
     * the hand they use, with the Off-hand Parity experiment on, as its
     * `interaction_hand` tests ask.
     */
    val interactionItem: String get() = heldItem
    /** What they hold carries Silk Touch, which a bee's block sensor asks. */
    val silkTouch: Boolean get() = false
    /** They have a chest or another container open, which a piglin's `has_container_open` asks. */
    val containerOpen: Boolean get() = false
    /** Their abilities, by the names `has_ability` asks of, as `instabuild` in creative. */
    val abilities: Set<String> get() = emptySet()
}

/** The abilities a player in creative has, by the names `has_ability` asks of. */
val CREATIVE_ABILITIES = setOf("instabuild", "mayfly", "invulnerable")

/** Who a test's `other` is, if anyone: a player, another entity, or only a family, like lightning's. */
sealed interface Other {
    data object Nobody : Other
    data class Player(val player: PlayerView) : Other
    data class Entity(val entity: EntityView, val id: Long? = null) : Other
    data class Family(val family: String) : Other
    /** A mob a goal sees, known only by its families. */
    data class Families(val families: List<String>, val id: Long? = null) : Other
}

/** What filter tests can ask of the world around an entity. */
interface ProbeWorld {
    val random: Random

    /** 0 for peaceful to 3 for hard. */
    val difficulty: Int get() = 2
    val daytime: Boolean get() = true
    val nether: Boolean get() = false
    /** Whether it's in the overworld, which `in_overworld` tests. */
    val overworld: Boolean get() = !nether

    /** The time of day, 0 to 23999. */
    val timeOfDay: Int get() = 0

    /** Whether [item] is among the item tag [tag]'s, as `minecraft:horse_armor`. */
    fun itemTagged(item: String, tag: String): Boolean = false

    /** The tags of the biome [entity] is in, or null if it isn't known. */
    fun biomeTags(entity: EntityView): Set<String>? = null

    /** The game's number for the biome [entity] is in, or null if it isn't known. */
    fun biomeId(entity: EntityView): Int? = null

    /** How far the nearest player who isn't a spectator is from [entity], or null for none. */
    fun nearestPlayer(entity: EntityView): Float? = null

    /** The temperature of the biome [entity] is in, or null if it isn't known. */
    fun temperature(entity: EntityView): Float? = null

    /** Whether snow falls in the biome [entity] is in, below 0.15, which an arctic fox is born to. */
    fun snowCovered(entity: EntityView): Boolean? = temperature(entity)?.let { it < SNOW_TEMPERATURE }
}

/** The temperature below which snow falls in place of rain. */
const val SNOW_TEMPERATURE = 0.15f

const val AIR = "minecraft:air"

/** The game's damage causes, by number from `override`, as `has_damage` names them. */
val DAMAGE_CAUSES = listOf(
    "override", "contact", "entity_attack", "projectile", "suffocation", "fall", "fire",
    "fire_tick", "lava", "drowning", "block_explosion", "entity_explosion", "void",
    "self_destruct", "magic", "wither", "starve", "anvil", "thorns", "falling_block", "piston",
    "fly_into_wall", "magma", "fireworks", "lightning", "charging", "temperature", "freezing",
    "stalactite", "stalagmite", "ram_attack", "sonic_boom", "campfire", "soul_campfire",
    "mace_smash", "all",
)

private val DIFFICULTIES = listOf("peaceful", "easy", "normal", "hard")

/** The legacy biome types `is_biome` names, by number. */
private val BIOME_TYPE_NAMES = listOf(
    "beach", "desert", "extreme_hills", "flat", "forest", "hell", "ice", "jungle", "mesa",
    "mushroom_island", "ocean", "plain", "river", "savanna", "stone_beach", "swamp", "taiga", "the_end",
)

/** The type a biome has without one of its own. */
private const val NO_BIOME_TYPE = 18

/** The legacy biome types by biome number, as the game registers its biomes. Any other biome has none. */
private val BIOME_TYPES = mapOf(
    0 to 10, 1 to 11, 2 to 1, 3 to 2, 4 to 4, 5 to 16, 6 to 15, 7 to 12, 8 to 5, 9 to 17, 10 to 10,
    11 to 12, 12 to 6, 13 to 6, 14 to 9, 15 to 9, 16 to 0, 17 to 1, 18 to 4, 19 to 16, 20 to 2,
    21 to 7, 22 to 7, 23 to 7, 24 to 10, 25 to 14, 26 to 0, 27 to 4, 28 to 4, 29 to 4, 30 to 16,
    31 to 16, 32 to 16, 33 to 16, 34 to 2, 35 to 13, 36 to 13, 37 to 8, 38 to 8, 39 to 8, 40 to 10,
    41 to 10, 42 to 10, 43 to 10, 44 to 10, 45 to 10, 46 to 10, 47 to 10, 48 to 7, 49 to 7,
    129 to 11, 130 to 1, 131 to 2, 132 to 4, 133 to 16, 134 to 15, 140 to 6, 149 to 7, 151 to 7,
    155 to 4, 156 to 4, 157 to 4, 158 to 16, 160 to 16, 162 to 2, 163 to 13, 164 to 13, 165 to 8,
    166 to 8, 167 to 8,
)

/** The armour domains `has_equipment` names, by their place in [EntityView.armour]. */
private val ARMOUR_DOMAINS = listOf("head", "torso", "leg", "feet", "body")

/**
 * An entity in its world, as one check of its definition sees it: Kore's
 * answers to its filter tests and Molang queries, as Basalt gives them. A
 * test Kore doesn't know, or of a subject that isn't there, fails. The
 * responses and triggers its events leave for the server to carry out
 * gather in [responses] and [triggers].
 */
class Probe(
    val entity: EntityView,
    val world: ProbeWorld,
    val other: Other = Other.Nobody,
    /** The hurt a damage sensor weighs: its cause, and whether it would kill. */
    val damage: Pair<String, Boolean>? = null,
    /** The block a block filter asks of, by name, as a fox's `stuck_blocks`, and whether water's in it. */
    val block: String? = null,
    val blockWater: Boolean = false,
) : EventHost {
    val responses = mutableListOf<Response>()
    val triggers = mutableListOf<Trigger>()

    override val random: Random get() = world.random

    override fun respond(response: Response) {
        responses += response
    }

    override fun trigger(trigger: Trigger) {
        triggers += trigger
    }

    /** The entity [subject] means, if it's one run by a definition. */
    private fun entityOf(subject: Subject): EntityView? = when (subject) {
        Subject.SELF -> entity
        Subject.OTHER, Subject.DAMAGER -> (other as? Other.Entity)?.entity
        else -> null
    }

    private fun playerOf(subject: Subject): PlayerView? = when (subject) {
        Subject.OTHER, Subject.DAMAGER, Subject.PLAYER -> (other as? Other.Player)?.player
        else -> null
    }

    private fun otherId(): Long? = when (other) {
        is Other.Player -> other.player.id
        is Other.Families -> other.id
        is Other.Entity -> other.id
        else -> null
    }

    private fun families(subject: Subject): List<String>? = when (subject) {
        Subject.SELF -> entity.traits.families
        Subject.OTHER, Subject.DAMAGER -> when (other) {
            Other.Nobody -> null
            is Other.Player -> listOf("player")
            is Other.Entity -> other.entity.traits.families
            is Other.Family -> listOf(other.family)
            is Other.Families -> other.families
        }
        else -> null
    }

    override fun test(test: FilterTest): Boolean? {
        val op = test.operator
        fun flag(held: Boolean) = op.compare(held, test.boolValue)
        fun has(held: Boolean) = op.compare(held, true)
        val subject = entityOf(test.subject)
        val player = playerOf(test.subject)
        return when (test.name) {
            "is_family" -> families(test.subject)?.let { has(test.textValue in it) }
            // Whether the other was the last to hurt this one, as Basalt's.
            "was_last_hurt_by" -> otherId()?.let { has(entity.lastHurtBy == it) }
            "has_ability" -> player?.let { has(test.textValue in it.abilities) } ?: subject?.let { has(false) }
            // An effect on it counts as a component, `minecraft:effect.weakness`, as a zombie villager's cure asks.
            "has_component" -> subject?.let {
                val effect = test.textValue.removePrefix("minecraft:").removePrefix("effect.").takeIf { name -> name != test.textValue.removePrefix("minecraft:") }
                has(if (effect != null) effect in it.effectNames else it.traits.hasComponent(test.textValue))
            }
            "has_property" -> subject?.let { has(it.definition.property(test.textValue) != null) }
            "is_baby" -> subject?.let { flag(it.traits.baby) } ?: player?.let { flag(false) }
            "in_water" -> subject?.let { flag(it.inWater) } ?: player?.let { flag(it.inWater) }
            "is_underwater" -> subject?.let { flag(it.underwater) } ?: player?.let { flag(it.underwater) }
            "is_riding" -> subject?.let { flag(it.riding) } ?: player?.let { flag(it.riding) }
            "is_panicking" -> subject?.let { flag(it.panicking) } ?: player?.let { flag(false) }
            "in_lava" -> subject?.let { flag(it.inLava) }
            "in_contact_with_water" -> subject?.let { flag(it.inContactWithWater) }
            "in_water_or_rain" -> subject?.let { flag(it.inWaterOrRain) }
            "on_fire" -> subject?.let { flag(it.onFire) }
            "on_ground" -> subject?.let { flag(it.onGround) }
            "has_target" -> subject?.let { flag(it.hasTarget) }
            "is_leashed" -> subject?.let { flag(it.leashed) }
            // It's leashed to the other, whichever subject's named, as the game's test has it.
            "is_leashed_to" -> otherId()?.let { flag(entity.leashHolder == it) }
            "is_visible" -> subject?.let { flag("invisibility" !in it.effectNames) }
            "is_avoiding_mobs" -> subject?.let { flag(it.avoidingMobs) }
            "has_trade_supply" -> subject?.let { flag(it.hasTradeSupply) }
            "is_sneak_held", "is_sneaking" -> player?.let { flag(it.sneaking) } ?: subject?.let { flag(false) }
            "is_sprinting" -> player?.let { flag(it.sprinting) } ?: subject?.let { flag(false) }
            "has_container_open" -> player?.let { flag(it.containerOpen) } ?: subject?.let { flag(false) }
            "rider_count" -> subject?.let { op.compare(it.riders.toFloat(), test.numberValue(0f)) }
            // The first rider steers, and only a player's family is known of a rider.
            "is_controlling_passenger_family" -> subject?.let { has(it.controlledByPlayer && test.textValue == "player") }
            "actor_health" -> subject?.let { op.compare(it.health, test.numberValue(0f)) } ?: player?.let { op.compare(it.health, test.numberValue(0f)) }
            "has_mob_effect" -> subject?.let { has(test.textValue in it.effectNames) } ?: player?.let { has(test.textValue in it.effectNames) }
            "is_missing_health" -> subject?.let { flag(it.missingHealth) }
            "target_distance" -> subject?.let { it.targetDistance?.let { d -> op.compare(d, test.numberValue(0f)) } ?: false }
            // Raids are to come.
            "is_raider" -> subject?.let { flag(false) } ?: player?.let { flag(false) }
            "on_hot_block" -> subject?.let { flag(false) }
            "is_color" -> subject?.let { has(DYE_COLOURS.getOrNull(it.colour) == test.textValue) }
            "is_variant" -> subject?.let { op.compare((it.traits.variant ?: 0).toFloat(), test.numberValue(0f)) }
            "is_mark_variant" -> subject?.let { op.compare((it.traits.markVariant ?: 0).toFloat(), test.numberValue(0f)) }
            "has_tag" -> subject?.let { flag(test.textValue in it.tags) }
            "has_equipment" -> hasEquipment(test, subject, player)
            // A mob's hands, armour or inventory, or a player's hands.
            "all_slots_empty" -> when {
                subject != null -> when (test.textValue) {
                    "hand", "interaction_hand" -> has(subject.heldItem == AIR)
                    "armor" -> has(subject.armour.all { it == AIR })
                    "inventory" -> has(subject.inventoryItems.isEmpty())
                    "any" -> has(subject.heldItem == AIR && subject.armour.all { it == AIR } && subject.inventoryItems.isEmpty())
                    else -> null
                }
                player != null && test.textValue == "hand" -> has(player.heldItem == AIR && player.offhandItem == AIR)
                player != null && test.textValue == "interaction_hand" -> has(player.interactionItem == AIR)
                else -> null
            }
            "has_equipment_tag" -> hasEquipment(test, subject, player, tagged = true)
            "is_sitting" -> subject?.let { flag(it.sitting) }
            "is_tamed" -> subject?.let { flag(it.tamed) }
            // The subject is a player it trusts, by `minecraft:trust`; it never trusts itself or a mob.
            "trusts" -> when (val other = other) {
                is Other.Player -> if (test.subject == Subject.SELF) flag(false)
                    else flag(entity.traits.hasComponent("minecraft:trust") && other.player.uuid?.let { it in entity.trusted } == true)
                else -> flag(false)
            }
            "has_silk_touch" -> when (val other = other) {
                is Other.Player -> if (test.subject == Subject.OTHER) flag(other.player.silkTouch) else null
                else -> null
            }
            "is_waterlogged" -> if (test.subject == Subject.BLOCK) block?.let { flag(blockWater) } else null
            "is_block" -> block?.let { has(it == "minecraft:" + test.textValue.removePrefix("minecraft:")) }
            "is_sleeping" -> subject?.let { flag(it.sleeping) } ?: player?.let { flag(false) }
            "is_underground" -> subject?.underground?.let(::flag)
            "weather_at_position", "is_weather" -> subject?.weatherHere?.let { has(test.textValue in it) }
            "is_snow_covered" -> world.snowCovered(entity)?.let(::flag)
            // The squared distance to its owner against the value's square; false with no owner here.
            "owner_distance" -> subject?.let { it.ownerDistance2?.let { d2 -> test.numberValue(0f).let { v -> op.compare(d2, v * v) } } ?: false }
            // The other is its owner, who must be here.
            "is_owner" -> flag(otherId()?.let { it == entity.owner } == true)
            "is_brightness" -> subject?.let { op.compare(it.brightness, test.numberValue(0f)) }
            "has_ranged_weapon" -> subject?.let { flag(it.heldItem == "minecraft:bow" || it.heldItem == "minecraft:crossbow") }
            "bool_property" -> property(test, subject, PropertyKind.BOOL)
            "enum_property" -> property(test, subject, PropertyKind.ENUM)
            "int_property" -> property(test, subject, PropertyKind.INT)
            "float_property" -> property(test, subject, PropertyKind.FLOAT)
            "is_difficulty" -> DIFFICULTIES.indexOf(test.textValue).takeIf { it >= 0 }?.let { op.compare(world.difficulty.toFloat(), it.toFloat()) }
            "is_daytime" -> flag(world.daytime)
            "in_nether" -> flag(world.nether)
            "in_overworld" -> flag(world.overworld)
            "hourly_clock_time" -> op.compare(world.timeOfDay.toFloat(), test.numberValue(0f))
            "random_chance" -> has(world.random.nextInt(maxOf(1, test.numberValue(1f).toInt())) == 0)
            "distance_to_nearest_player" -> world.nearestPlayer(entity)?.let { op.compare(it, test.numberValue(0f)) }
            "has_biome_tag" -> world.biomeTags(entity)?.let { has(test.textValue in it) }
            "is_temperature_value" -> world.temperature(entity)?.let { op.compare(it, test.numberValue(0f)) }
            "is_biome" -> world.biomeId(entity)?.let { biome ->
                val wanted = BIOME_TYPE_NAMES.indexOf(test.textValue)
                op.compare((BIOME_TYPES[biome] ?: NO_BIOME_TYPE).toFloat(), wanted.toFloat())
            }
            // The hurt a damage sensor weighs: fatal, or of a cause. Fire's is fire, standing in it.
            "has_damage" -> damage?.let { (cause, fatal) -> has(if (test.textValue == "fatal") fatal else cause == test.textValue) }
            "taking_fire_damage" -> damage?.let { (cause, _) -> op.compare(cause == "fire", test.boolValue) }
            else -> null
        }
    }

    private fun hasEquipment(test: FilterTest, subject: EntityView?, player: PlayerView?, tagged: Boolean = false): Boolean? {
        val wanted = if (tagged) test.textValue else itemName(test.textValue)
        val domain = test.domainText
        val armourSlot = ARMOUR_DOMAINS.indexOf(domain)
        val worn = when {
            domain == "" || domain == "hand" || domain == "main_hand" || domain == "any" -> listOf(subject?.heldItem ?: player?.heldItem ?: return null)
            // A mob has the one hand.
            domain == "interaction_hand" -> listOf(subject?.heldItem ?: player?.interactionItem ?: return null)
            domain == "armor" -> subject?.armour ?: player?.armour ?: return null
            armourSlot >= 0 -> listOf((subject?.armour ?: player?.armour ?: return null).getOrElse(armourSlot) { AIR })
            domain == "inventory" -> subject?.inventoryItems ?: return null
            else -> return null
        }
        val has = if (tagged) worn.any { world.itemTagged(it, wanted) } else worn.any { matches(wanted, it) }
        return test.operator.compare(has, true)
    }

    private fun property(test: FilterTest, subject: EntityView?, kind: PropertyKind): Boolean? {
        val holder = subject ?: return null
        val index = holder.definition.property(test.domainText) ?: return null
        val values = holder.definition.properties[index].values
        val value = holder.state.properties.getOrNull(index) ?: return null
        return when {
            kind == PropertyKind.ENUM && value is PropValue.Enum -> test.operator.compare(values.getOrNull(value.index) == test.textValue, true)
            kind == PropertyKind.BOOL && value is PropValue.Number -> test.operator.compare(value.value != 0f, test.boolValue)
            (kind == PropertyKind.INT || kind == PropertyKind.FLOAT) && value is PropValue.Number -> test.operator.compare(value.value, test.numberValue(0f))
            else -> null
        }
    }

    override fun query(name: String): Float {
        val traits = entity.traits
        fun of(held: Boolean) = if (held) 1f else 0f
        return when (name) {
            "query.is_baby" -> of(traits.baby)
            "query.health" -> entity.health
            "query.max_health" -> traits.maxHealth
            "query.is_on_fire" -> of(entity.onFire)
            "query.is_in_water" -> of(entity.inWater)
            "query.is_on_ground" -> of(entity.onGround)
            "query.is_riding" -> of(entity.riding)
            "query.has_rider" -> of(entity.riders > 0)
            "query.is_saddled" -> of(traits.flag(8))
            "query.is_sheared" -> of(traits.flag(31))
            "query.is_tamed" -> of(entity.tamed)
            "query.is_leashed" -> of(entity.leashed)
            "query.variant" -> (traits.variant ?: 0).toFloat()
            "query.mark_variant" -> (traits.markVariant ?: 0).toFloat()
            "query.color" -> entity.colour.toFloat()
            "query.is_daytime" -> of(world.daytime)
            else -> 0f
        }
    }

    override fun query(name: String, args: List<MolangValue>): MolangValue {
        if (name == "query.property" || name == "query.has_property") {
            val property = (args.firstOrNull() as? MolangValue.Text)?.text ?: return MolangValue.ZERO
            val index = entity.definition.property(property)
            if (name == "query.has_property") return MolangValue.Number(if (index != null) 1f else 0f)
            index ?: return MolangValue.ZERO
            val definition = entity.definition.properties[index]
            return when (val value = entity.state.properties[index]) {
                is PropValue.Enum -> MolangValue.Text(definition.values.getOrElse(value.index) { "" })
                is PropValue.Number -> MolangValue.Number(value.value)
            }
        }
        return MolangValue.Number(query(name))
    }

    companion object {
        /** Whether an item fits a name as a file wrote it: the same item, or for the old `carpet` any carpet. */
        fun matches(descriptor: String, item: String) =
            descriptor == item || descriptor == "minecraft:carpet" && DYE_COLOURS.any { item == "minecraft:${it}_carpet" }
    }
}
