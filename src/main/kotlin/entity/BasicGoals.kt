package org.koremc.entity

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The goals the farm animals have, as Basalt ports them from the game:
 * floating in water, panicking when hurt, breeding, following a player
 * holding their food, a baby keeping near its parent, strolling, looking
 * at players and about, and a sheep eating grass.
 */

private const val DEGREES = 57.295_776f

/** The goals Kore can run, by their behaviour component. */
object Goals {
    /** The goal a `minecraft:behavior.*` component makes, or null for one Kore doesn't run yet. */
    fun of(behavior: Behavior): Goal? {
        val v = behavior.settings
        return when (behavior.name) {
            "float" -> FloatGoal(v)
            "panic" -> PanicGoal(v)
            "breed" -> BreedGoal(speed(v))
            "tempt" -> TemptGoal(v)
            "follow_parent" -> FollowParentGoal(speed(v))
            "random_stroll" -> StrollGoal(speed(v), v.at("interval").int(120), v.at("xz_dist").int(10), v.at("y_dist").int(7))
            "look_at_player" -> LookAtPlayerGoal(v)
            "random_look_around" -> RandomLookGoal(v)
            "eat_block" -> EatBlockGoal(v)
            "avoid_mob_type" -> AvoidMobTypeGoal(v)
            "avoid_block" -> AvoidBlockGoal(v)
            "rise_to_liquid_level" -> RiseToLiquidLevelGoal(v)
            "admire_item" -> AdmireItemGoal(v)
            "barter" -> BarterGoal()
            "charge_held_item" -> ChargeHeldItemGoal(v)
            "use_kinetic_weapon" -> UseKineticWeaponGoal(v)
            "raid_garden" -> RaidGardenGoal(v)
            "stomp_turtle_egg" -> StompEggGoal(v)
            "trade_with_player" -> TradeWithPlayerGoal(v)
            "sleep" -> SleepGoal(v)
            "work" -> WorkGoal(v)
            "work_composter" -> WorkGoal(v, composter = true)
            "mingle" -> MingleGoal(v)
            "make_love" -> MakeLoveGoal()
            "receive_love" -> ReceiveLoveGoal()
            "look_at_trading_player" -> LookAtTradingPlayerGoal()
            "controlled_by_player" -> ControlledByPlayerGoal(v)
            "run_around_like_crazy" -> RunAroundLikeCrazyGoal(v)
            "player_ride_tamed" -> PlayerRideTamedGoal()
            "random_look_around_and_sit" -> RandomLookSitGoal(v)
            "nearest_attackable_target" -> NearestAttackableTargetGoal(v)
            "hurt_by_target" -> HurtByTargetGoal(v)
            "melee_attack" -> MeleeAttackGoal(v, boxed = false)
            "melee_box_attack" -> MeleeAttackGoal(v, boxed = true)
            "silverfish_merge_with_stone" -> SilverfishMergeGoal()
            "find_mount" -> FindMountGoal(v)
            "move_towards_target" -> MoveTowardsTargetGoal(v)
            "stomp_attack" -> StompAttackGoal(v)
            "skeleton_horse_trap" -> SkeletonHorseTrapGoal(v)
            "move_through_village", "defend_village_target", "offer_flower", "target_when_pushed" -> IdleGoal()
            "move_towards_dwelling_restriction" -> TowardsVillageGoal(v)
            "harvest_farm_block" -> HarvestFarmGoal(v)
            "fertilize_farm_block" -> FertilizeFarmGoal(v)
            "inspect_bookshelf" -> InspectBookshelfGoal(v)
            "hide" -> HideGoal(v)
            "move_indoors" -> MoveIndoorsGoal(v)
            "share_items" -> ShareItemsGoal(v)
            "play" -> PlayGoal(v)
            "move_outdoors" -> MoveOutdoorsGoal(v)
            "explore_outskirts" -> ExploreOutskirtsGoal(v)
            "trade_interest" -> TradeInterestGoal(v)
            "mount_pathing" -> MountPathingGoal(v)
            "swim_idle" -> SwimIdleGoal(v)
            "float_wander" -> FloatWanderGoal(v)
            "squid_idle", "squid_dive", "squid_out_of_water", "squid_move_away_from_ground", "squid_flee" -> SquidGoal(behavior.name, v)
            "follow_flock" -> FollowFlockGoal(v.at("speed").float(0.1f))
            "move_to_water" -> MoveToLiquidGoal(v, Fluid.WATER)
            "move_to_lava" -> MoveToLiquidGoal(v, Fluid.LAVA)
            "move_to_liquid" -> MoveToLiquidGoal(v, null)
            "move_to_land" -> MoveToLandGoal(v)
            "croak" -> CroakGoal(v)
            "eat_mob" -> EatMobGoal(v)
            "jump_to_block" -> JumpToBlockGoal(v)
            "lay_egg" -> LayEggGoal(v)
            "go_home" -> GoHomeGoal(v)
            "play_dead" -> PlayDeadGoal(v)
            "swim_up_for_breath" -> SwimUpForBreathGoal(v)
            "random_breach" -> RandomBreachGoal(v)
            "swim_with_entity" -> SwimWithEntityGoal(v)
            "swim_wander" -> SwimWanderGoal(v)
            "random_swim" -> RandomSwimGoal(v)
            "silverfish_wake_up_friends" -> SilverfishWakeGoal()
            "ranged_attack" -> RangedAttackGoal(v)
            "fire_at_target" -> FireAtTargetGoal(v)
            "jump_around_target" -> JumpAroundTargetGoal(v)
            "move_around_target" -> MoveAroundTargetGoal(v)
            "flee_sun" -> FleeSunGoal(v)
            "leap_at_target" -> LeapAtTargetGoal(v)
            "swell" -> SwellGoal(v)
            "drink_potion" -> DrinkPotionGoal(v)
            "drink_milk" -> DrinkMilkGoal(v)
            "slime_keep_on_jumping" -> SlimeKeepOnJumpingGoal(v)
            "slime_float" -> SlimeFloatGoal(v)
            "slime_random_direction" -> SlimeRandomDirectionGoal(v)
            "slime_attack" -> SlimeAttackGoal(v)
            "take_block" -> TakeBlockGoal(v)
            "place_block" -> PlaceBlockGoal(v)
            "nearest_prioritized_attackable_target" -> NearestAttackableTargetGoal(v)
            "stay_while_sitting" -> SitGoal()
            "follow_owner" -> FollowOwnerGoal(v)
            "circle_around_anchor" -> CircleAroundAnchorGoal(v)
            "swoop_attack" -> SwoopAttackGoal(v)
            "guardian_attack" -> GuardianAttackGoal(v)
            "stay_near_noteblock" -> StayNearNoteblockGoal(v)
            "go_and_give_items_to_noteblock" -> GiveToNoteblockGoal(v)
            "go_and_give_items_to_owner" -> GiveToOwnerGoal(v)
            "random_fly" -> RandomFlyGoal(v)
            "move_to_block" -> MoveToBlockGoal(v)
            "move_towards_home_restriction" -> TowardsHomeGoal(v)
            "timer_flag_1" -> TimerFlagGoal(1, v)
            "timer_flag_2" -> TimerFlagGoal(2, v)
            "timer_flag_3" -> TimerFlagGoal(3, v)
            "random_hover" -> RandomHoverGoal(v)
            "follow_mob" -> FollowMobGoal(v)
            "teleport_to_owner" -> TeleportToOwnerGoal(v)
            "owner_hurt_by_target" -> OwnerTargetGoal(hits = false)
            "owner_hurt_target" -> OwnerTargetGoal(hits = true)
            "beg" -> BegGoal(v)
            "ocelotattack" -> OcelotAttackGoal(v)
            "ocelot_sit_on_block" -> OcelotSitOnBlockGoal(v)
            "ram_attack" -> RamAttackGoal(v)
            // A cat sleeping with its owner, and the gift it brings when they wake, wait for players sleeping in beds.
            "pet_sleep_with_owner", "drop_item_for" -> IdleGoal()
            "nap" -> NapGoal(v)
            "find_cover" -> FindCoverGoal(v)
            "stalk_and_pounce_on_target" -> StalkAndPounceGoal(v)
            "eat_carried_item" -> EatCarriedItemGoal(v)
            "defend_trusted_target" -> DefendTrustedTargetGoal(v)
            "pickup_items" -> PickupItemsGoal(v)
            "equip_item" -> EquipItemGoal()
            // A fox wandering to a village at night waits for villages.
            "stroll_towards_village" -> IdleGoal()
            "lay_down" -> LayDownGoal(v)
            "scared" -> ScaredGoal(v)
            "sneeze" -> SneezeGoal(v)
            "random_sitting" -> RandomSittingGoal(v)
            "roll" -> RollGoal(v)
            "snacking" -> SnackingGoal(v)
            else -> null
        }
    }

    /** Whether Kore runs a behaviour component. */
    fun runs(name: String) = name in setOf("float", "panic", "breed", "tempt", "follow_parent", "random_stroll", "look_at_player", "random_look_around", "eat_block", "avoid_mob_type", "avoid_block", "rise_to_liquid_level", "admire_item", "barter", "charge_held_item", "use_kinetic_weapon", "stomp_turtle_egg", "raid_garden", "controlled_by_player", "run_around_like_crazy", "player_ride_tamed", "random_look_around_and_sit", "nearest_attackable_target", "hurt_by_target", "melee_attack", "melee_box_attack", "ranged_attack", "fire_at_target", "jump_around_target", "move_around_target", "flee_sun", "leap_at_target", "swell", "drink_potion", "drink_milk", "nearest_prioritized_attackable_target", "slime_keep_on_jumping", "slime_float", "slime_random_direction", "slime_attack", "take_block", "place_block", "silverfish_merge_with_stone", "silverfish_wake_up_friends", "find_mount", "mount_pathing", "move_towards_target", "stomp_attack", "skeleton_horse_trap",
    "swim_idle", "swim_wander", "random_swim", "follow_flock", "float_wander",
    "squid_idle", "squid_dive", "squid_out_of_water", "squid_move_away_from_ground", "squid_flee",
    "move_to_water", "move_to_lava", "move_to_liquid", "move_to_land", "croak", "eat_mob", "jump_to_block", "lay_egg", "go_home", "play_dead",
    "swim_up_for_breath", "random_breach", "swim_with_entity",
    "stay_while_sitting", "follow_owner", "circle_around_anchor", "swoop_attack", "guardian_attack", "stay_near_noteblock", "go_and_give_items_to_noteblock", "go_and_give_items_to_owner", "random_fly", "random_hover", "follow_mob", "move_to_block", "move_towards_home_restriction", "timer_flag_1", "timer_flag_2", "timer_flag_3", "teleport_to_owner", "owner_hurt_by_target", "owner_hurt_target", "beg", "ocelotattack", "ocelot_sit_on_block", "ram_attack",
    "pet_sleep_with_owner", "drop_item_for",
    "nap", "find_cover", "stalk_and_pounce_on_target", "eat_carried_item", "defend_trusted_target", "pickup_items", "equip_item", "stroll_towards_village",
    "lay_down", "scared", "sneeze", "random_sitting", "roll", "snacking",
    "move_through_village", "defend_village_target", "move_towards_dwelling_restriction", "offer_flower", "target_when_pushed",
    "sleep", "work", "work_composter", "mingle", "make_love", "receive_love", "harvest_farm_block", "fertilize_farm_block", "inspect_bookshelf", "trade_with_player", "look_at_trading_player", "move_towards_dwelling_restriction", "hide", "move_indoors", "share_items", "play", "move_outdoors", "explore_outskirts", "trade_interest")
}

internal fun JsonElement?.at(key: String) = this?.obj?.get(key)

private fun speed(v: JsonElement?) = v.at("speed_multiplier").float(1f)

private fun seconds(v: JsonElement?, fallback: Float) = (v.float(fallback) * 20f).toInt()

private fun tickRange(v: JsonElement?, fallback: Pair<Float, Float>): Pair<Int, Int> {
    val (low, high) = v.range(fallback)
    return (low * 20f).toInt() to (high * 20f).toInt()
}

/** The point a goal looks at on someone: their eyes, over their feet. */
private fun lookPoint(seen: Seen) = floatArrayOf(seen.feet[0], seen.feet[1] + seen.eyeHeight, seen.feet[2])

/**
 * `behavior.float`: a mob in water or lava jumps to stay afloat, by
 * `chance_per_tick_to_float`, unless it sinks with its riders.
 */
class FloatGoal(v: JsonElement? = null) : Goal(JUMP) {
    private val sinkWithPassengers = v.at("sink_with_passengers").boolean(false)
    private val chance = v.at("chance_per_tick_to_float").float(0.8f)

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.mover.inWater || mob.mover.inLava

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (cx.random.nextFloat() < chance && (!mob.ridden || !sinkWithPassengers)) mob.mover.jumping = true
    }
}

/**
 * `behavior.panic`: for two seconds after a hurt of one of its
 * `damage_sources` (any by default) the mob runs to a spot up to 5 blocks
 * off, away from whoever hurt it, picking another when it gets there.
 * With `ignore_mob_damage` a hurt by a player or mob never sets it off;
 * `force` runs it with no hurt at all; `panic_sound` plays now and then.
 */
class PanicGoal(v: JsonElement? = null) : Goal(MOVE) {
    private val speed = speed(v)
    private val force = v.at("force").boolean(false)
    private val ignoreMobDamage = v.at("ignore_mob_damage").boolean(false)
    private val sources: List<String>? = v.at("damage_sources")?.strings()?.takeUnless { "all" in it }
    private val sound = v.at("panic_sound").text
    private val soundInterval = v.at("sound_interval").range(0f to 0f)
    private var attacker: Long? = null
    private var to = FloatArray(3)
    private var nextPath = 0L
    private var nextSound = 0L

    private fun recent(cx: GoalContext, tick: Long) = cx.world.tick - tick <= HURT_TICKS

    private fun triggered(mob: GoalMob, cx: GoalContext): Boolean {
        val hurtBy = mob.brain.hurtBy
        if (hurtBy != null && cx.world.find(hurtBy.first) != null) {
            attacker = hurtBy.first
            return !ignoreMobDamage && recent(cx, hurtBy.second)
        }
        mob.brain.hurtBy = null
        attacker = null
        val cause = mob.brain.hurtCause ?: return false
        if (sources != null && cause !in sources) return false
        return mob.brain.hurtAt?.let { recent(cx, it) } ?: false
    }

    private fun pick(mob: GoalMob, cx: GoalContext): Boolean {
        val from = attacker?.let { cx.world.find(it) }
        val spot = if (from != null) mob.awayPosition(cx, H, V, from.feet) else mob.landPosition(cx, H, V)
        to = spot ?: return false
        return true
    }

    override fun canUse(mob: GoalMob, cx: GoalContext) = (force || triggered(mob, cx)) && pick(mob, cx)

    override fun canContinue(mob: GoalMob, cx: GoalContext) = triggered(mob, cx) || !mob.mover.nav.done

    override fun start(mob: GoalMob, cx: GoalContext) {
        mob.brain.panicking = true
        mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.panicking = false
        mob.mover.stopNav()
        mob.mover.nav.speed = 1f
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val now = cx.world.tick
        if (nextSound < now) {
            sound?.let { cx.acts += GoalAct.Sound(it) }
            val (low, high) = soundInterval
            nextSound = now + (((high - low) * cx.random.nextFloat() + low) * 20f).toLong()
        }
        if (nextPath < now) {
            if (mob.mover.nav.done) pick(mob, cx)
            mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
            nextPath = now + REPATH
        }
    }

    private companion object {
        const val HURT_TICKS = 40
        const val H = 5
        const val V = 4
        const val REPATH = 8
    }
}

/**
 * `behavior.breed`: a mob in love walks to the nearest partner in love it
 * can mate with, and once they've been close for long enough they have a
 * baby.
 */
class BreedGoal(private val speed: Float = 1f) : Goal(MOVE or LOOK) {
    private var partner: Long? = null
    private var timer = 0

    private fun canMate(mob: GoalMob, kin: Kin): Boolean {
        val breedable = mob.traits.breedable ?: return false
        return kin.id != mob.id && mob.breedCooldown <= 0 && kin.ready && breedable.breedType(kin.kind) != null && mob.loving && kin.inLove
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.loving) return false
        val reach = BOX + mob.mover.width
        val at = mob.mover.position
        partner = cx.world.kin.filter { kin -> (0..2).all { abs(kin.feet[it] - at[it]) <= reach } && canMate(mob, kin) }
            .minByOrNull { dist2(it.feet, at) }?.id
        return partner != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = partner?.let { cx.world.kin(it) }?.inLove == true && timer < EVERY

    override fun stop(mob: GoalMob, cx: GoalContext) {
        partner = null
        timer = 0
        mob.mover.stopNav()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        val partner = partner?.let { cx.world.kin(it) } ?: return
        mob.mover.lookAt(floatArrayOf(partner.feet[0], partner.feet[1] + partner.height * 0.85f, partner.feet[2]), LOOK_YAW, MAX_HEAD_PITCH)
        mob.mover.moveToMob(cx.finder, cx.terrain, partner.feet, speed)
        timer++
        if (timer % EVERY == 0 && closeEnough(mob.mover, partner)) cx.acts += GoalAct.Breed(partner.id)
    }

    companion object {
        private const val BOX = 8f
        const val EVERY = 60
        private const val LOOK_YAW = 10f

        /**
         * The game's breeding reach. For mobs half a block or bigger, each
         * axis takes the point halfway between the two, clamps it into each
         * box, and the clamped points must be within 0.4; otherwise their
         * middles must be within 0.6 of their two half sizes.
         */
        fun closeEnough(mob: Mover, partner: Kin): Boolean {
            val at = mob.position
            val size = floatArrayOf(mob.width, mob.height)
            val other = partner.feet
            val otherSize = floatArrayOf(partner.width, partner.height)
            val h1 = max(size[0], size[1]) * 0.5f
            val h2 = max(otherSize[0], otherSize[1]) * 0.5f
            if (h1 >= 0.5f || h2 >= 0.5f) {
                fun clamp(v: Float, c: Float, h: Float) = if (c + h < v) c + h else max(v, c - h)
                fun gap(axis: Int, side: Int): Float {
                    val mid = (other[axis] + at[axis]) * 0.5f
                    return clamp(mid, other[axis], otherSize[side] * 0.5f) - clamp(mid, at[axis], size[side] * 0.5f)
                }
                val (gx, gy, gz) = Triple(gap(0, 0), gap(1, 1), gap(2, 0))
                return gz * gz + (gx * gx + gy * gy) <= 0.160_000_01f
            }
            return sqrt(dist2(at, other)) - (h1 + h2) <= 0.6f
        }
    }
}

/**
 * `behavior.tempt`: the mob follows the nearest player within its radius
 * holding its food, stopping `stop_distance` short of them, and waits five
 * seconds before it can be tempted again. With `can_get_scared`, a near
 * player who moves or turns scares it off.
 */
class TemptGoal(v: JsonElement? = null) : Goal(MOVE or LOOK) {
    private val speed = speed(v)
    private val items = v.at("items").items()
    private val within = v.at("within_radius").float(RADIUS).let { if (it > 0f) it else RADIUS }
    private val stopDistance = v.at("stop_distance").float(STOP).let { if (it < 0f) STOP else it }
    private val canGetScared = v.at("can_get_scared").boolean(false)
    private val vertically = v.at("can_tempt_vertically").boolean(false)
    private val whileRidden = v.at("can_tempt_while_ridden").boolean(false)
    private val sound = v.at("tempt_sound").text
    private val soundInterval = v.at("sound_interval").range(3f to 8f)
    private val onStart = v.at("on_tempt_start").trigger()
    private val onEnd = v.at("on_tempt_end").trigger()
    private var player: Long? = null
    private var cooldown = 0
    private var repath = 0
    private var avoidedWater = false
    private var lastFeet = FloatArray(3)
    private var lastRotation = FloatArray(2)
    private var nextSound = 0L

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (cooldown > 0) {
            cooldown--
            return false
        }
        if (mob.ridden && !whileRidden) return false
        val r2 = within * within
        player = cx.world.players.filter { it.visible && items.any { item -> item == it.held || item == it.offhand } }
            .map { dist2(it.feet, mob.mover.position) to it.id }
            .filter { r2 > it.first }
            .minByOrNull { it.first }?.second
        return player != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        if (canGetScared) {
            val seen = player?.let { cx.world.find(it) } ?: return false
            if (dist2(seen.feet, mob.mover.position) >= SCARE_DIST2) {
                lastFeet = seen.feet
            } else if (dist2(seen.feet, lastFeet) > SCARE_MOVE2 || abs(seen.pitch - lastRotation[0]) > SCARE_TURN || abs(seen.yaw - lastRotation[1]) > SCARE_TURN) {
                return false
            }
            lastRotation = floatArrayOf(seen.pitch, seen.yaw)
        }
        return canUse(mob, cx)
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        player?.let { cx.world.find(it) }?.let { seen ->
            lastFeet = seen.feet
            lastRotation = floatArrayOf(seen.pitch, seen.yaw)
            mob.brain.tempted = true
            onStart?.let(mob::runTrigger)
        }
        // A tempted mob follows its food into water it'd otherwise keep out of.
        avoidedWater = mob.mover.nav.flags and PathFlags.AVOID_WATER != 0
        mob.mover.nav.flags = mob.mover.nav.flags and PathFlags.AVOID_WATER.inv()
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        player = null
        cooldown = COOLDOWN
        mob.brain.tempted = false
        onEnd?.let(mob::runTrigger)
        mob.mover.stopNav()
        val nav = mob.mover.nav
        nav.flags = if (avoidedWater) nav.flags or PathFlags.AVOID_WATER else nav.flags and PathFlags.AVOID_WATER.inv()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        repath--
        val seen = player?.let { cx.world.find(it) } ?: return
        val m = mob.mover
        m.lookAt(lookPoint(seen), LOOK_YAW, MAX_HEAD_PITCH)
        val p = m.position
        val dx = seen.feet[0] - p[0]
        val dz = seen.feet[2] - p[2]
        val dy = if (vertically) seen.feet[1] + seen.height * 0.5f - p[1] else 0f
        val stop = (seen.width + m.width) * 0.5f + stopDistance
        if (dz * dz + (dx * dx + dy * dy) >= stop * stop) {
            if (repath <= 0) {
                m.moveToMob(cx.finder, cx.terrain, seen.feet, speed)
                repath = cx.random.nextInt(4) + 8
            }
        } else {
            m.stopNav()
        }
        val now = cx.world.tick
        if (nextSound < now) {
            sound?.let { cx.acts += GoalAct.Sound(it) }
            val (low, high) = soundInterval
            nextSound = now + (((high - low) * cx.random.nextFloat() + low) * 20f).toLong()
        }
    }

    private companion object {
        const val COOLDOWN = 100
        const val RADIUS = 16f
        const val STOP = 1.5f
        const val SCARE_DIST2 = 36f
        const val SCARE_MOVE2 = 0.01f
        const val SCARE_TURN = 5f
        const val LOOK_YAW = 30f
    }
}

/**
 * `behavior.follow_parent`: a baby keeps near the closest grown mob of its
 * kind within 8 blocks, walking to it once it's more than 3 away.
 */
class FollowParentGoal(private val speed: Float = 1f) : Goal(MOVE) {
    private var parent: Long? = null
    private var repath = 0

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (!mob.traits.baby) return false
        val at = mob.mover.position
        val nearest = cx.world.kin.filter { it.kind == mob.identifier && !it.baby && it.id != mob.id }
            .filter { kin -> abs(kin.feet[0] - at[0]) <= SEARCH && abs(kin.feet[1] - at[1]) <= SEARCH / 2f && abs(kin.feet[2] - at[2]) <= SEARCH }
            .minByOrNull { dist2(it.feet, at) }
            ?.takeIf { dist2(it.feet, at) >= NEAR2 } ?: return false
        parent = nearest.id
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val parent = parent?.let { cx.world.kin(it) } ?: return false
        return mob.traits.baby && dist2(parent.feet, mob.mover.position) in NEAR2..FAR2
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        repath = 0
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        parent = null
        mob.mover.stopNav()
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        if (--repath > 0) return
        repath = 10
        val parent = parent?.let { cx.world.kin(it) } ?: return
        mob.mover.moveToMob(cx.finder, cx.terrain, parent.feet, speed)
    }

    private companion object {
        const val SEARCH = 8f
        const val NEAR2 = 9f
        const val FAR2 = 256f
    }
}

/** `behavior.random_stroll`: one tick in [interval] the mob walks to a random spot up to [xz] blocks away and [y] up or down. */
class StrollGoal(private val speed: Float = 1f, private val interval: Int = 120, private val xz: Int = 10, private val y: Int = 7) : Goal(MOVE) {
    private var to = FloatArray(3)
    private var done = false

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        if (mob.riding || interval != 0 && cx.random.nextInt(interval) != 0) return false
        to = mob.landPosition(cx, max(xz, 1), max(y, 1)) ?: return false
        return true
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = !done

    override fun start(mob: GoalMob, cx: GoalContext) {
        done = !mob.mover.moveTo(cx.finder, cx.terrain, to, speed)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.mover.stopNav()
        done = false
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        done = mob.mover.nav.done
    }
}

/**
 * `behavior.look_at_player`: by a chance a tick, the mob looks for two to
 * four seconds at the nearest player within its distance and its view.
 */
class LookAtPlayerGoal(v: JsonElement? = null) : Goal(LOOK) {
    private val distance = v.at("look_distance").float(8f)
    private val probability = v.at("probability").float(0.02f)
    private val horizontal = v.at("angle_of_view_horizontal").int(360) / 2
    private val vertical = v.at("angle_of_view_vertical").int(360) / 2
    private val time = tickRange(v.at("look_time"), 2f to 4f)
    private var target: Long? = null
    private var timer = 0

    /** The angle of view test from the mob's eyes to theirs, from its head. */
    private fun inView(mob: Mover, seen: Seen): Boolean {
        if (horizontal > FULL_VIEW && vertical > FULL_VIEW) return true
        val e = mob.eye()
        val t = seen.eye
        val (dx, dy, dz) = Triple(t[0] - e[0], t[1] - e[1], t[2] - e[2])
        val flat = sqrt(dx * dx + dz * dz)
        val yaw = kotlin.math.atan2(dz, dx) * DEGREES - 90f - mob.headYaw
        val pitch = kotlin.math.atan2(dy, flat) * DEGREES
        fun fold(a: Float) = abs(((a % 360f) + 360f) % 360f - 180f)
        return horizontal >= fold(yaw + 180f) && vertical >= fold(180f - pitch)
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        // A ridden mob looks where it's going, not round at its rider.
        if (mob.seated.isNotEmpty() || cx.random.nextFloat() >= probability) return false
        val m = mob.mover
        val b = m.bounds()
        fun inside(p: FloatArray) = (0..2).all { p[it] >= b[it] - distance && p[it] <= b[it + 3] + distance }
        target = cx.world.players.filter { inside(it.feet) }.sortedBy { dist2(m.position, it.feet) }
            .firstOrNull { it.visible && !it.mob && inView(m, it) }?.id
        return target != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = target?.let { cx.world.find(it) } ?: return false
        if (mob.seated.isNotEmpty()) return false
        return seen.visible && seen.health > 0f && dist2(mob.mover.position, seen.feet) <= distance * distance && inView(mob.mover, seen) && timer > 0
    }

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = cx.random.between(time)
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        target = null
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        target?.let { cx.world.find(it) }?.let { mob.mover.lookAt(it.eye, YAW, MAX_HEAD_PITCH) }
        timer--
    }

    private companion object {
        const val YAW = 10f
        /** A half angle of view above this skips the view test. */
        const val FULL_VIEW = 359
    }
}

/** `behavior.random_look_around`: by a chance a tick, the mob looks a random way within its angles of its body for one to two seconds. */
class RandomLookGoal(v: JsonElement? = null) : Goal(LOOK) {
    private val time = v.at("look_time")?.let { tickRange(it, 1f to 2f) } ?: (v.at("min_look_time").int(20) to v.at("max_look_time").int(40))
    private val angle = v.at("min_angle_of_view_horizontal").float(-180f) to v.at("max_angle_of_view_horizontal").float(180f)
    private val probability = v.at("probability").float(0.02f)
    private var yaw = 0f
    private var timer = 0

    override fun canUse(mob: GoalMob, cx: GoalContext) = mob.seated.isEmpty() && probability > cx.random.nextFloat()

    override fun canContinue(mob: GoalMob, cx: GoalContext) = mob.seated.isEmpty() && timer >= 0

    override fun start(mob: GoalMob, cx: GoalContext) {
        val (low, high) = angle
        yaw = (high - low) * cx.random.nextFloat() + low + mob.mover.bodyYaw
        timer = cx.random.between(time)
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        timer--
        // A point a block off its eyes, the way it turned.
        val (s, c) = sin(yaw / DEGREES) to cos(yaw / DEGREES)
        val eye = mob.mover.eye()
        mob.mover.lookAt(floatArrayOf(eye[0] - s, eye[1], eye[2] + c), TURN, TURN)
    }

    private companion object {
        const val TURN = 180f
    }
}

/**
 * `behavior.eat_block`: by chance, a mob standing in or on a block it eats
 * bows its head, and after `time_until_eat` eats it, leaving the other
 * block of the pair, then fires `on_eat`.
 */
class EatBlockGoal(v: JsonElement? = null) : Goal(MOVE or LOOK or JUMP) {
    private val chance: Molang? = v.at("success_chance")?.let { c -> c.text?.let { Molang.parse(it) } ?: Molang.constant(c.float(CHANCE)) }
    private val time = seconds(v.at("time_until_eat"), 1.8f)
    private val pairs: List<Pair<String, String>> = v.at("eat_and_replace_block_pairs").objects()
        .mapNotNull { pair -> pair["eat_block"].text?.let { blockName(it) to blockName(pair["replace_block"].text ?: "air") } }
        .ifEmpty { listOf("grass" to "dirt", "short_grass" to "air", "fern" to "air").map { (eat, replace) -> blockName(eat) to blockName(replace) } }
    private val onEat: List<Trigger> = v.at("on_eat").let { e -> if (e is JsonPrimitive) listOfNotNull(e.trigger()) else e.objects().mapNotNull { Trigger.parse(it) } }
    private var timer = 0

    private fun eats(cx: GoalContext, x: Int, y: Int, z: Int): Int? {
        val block = cx.terrain.block(x, y, z) ?: return null
        return pairs.indexOfFirst { it.first == block.name }.takeIf { it >= 0 }
    }

    override fun canUse(mob: GoalMob, cx: GoalContext): Boolean {
        val roll = cx.random.nextFloat()
        if (roll >= (chance?.let(mob::evaluate) ?: CHANCE)) return false
        val p = mob.mover.position
        val (x, y, z) = Triple(floorOf(p[0]), floorOf(p[1]), floorOf(p[2]))
        return eats(cx, x, y, z) != null || eats(cx, x, y - 1, z) != null
    }

    override fun canContinue(mob: GoalMob, cx: GoalContext) = timer > 0

    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = time
        cx.acts += GoalAct.EatGrass
        mob.mover.stopNav()
    }

    override fun stop(mob: GoalMob, cx: GoalContext) {
        timer = 0
    }

    override fun tick(mob: GoalMob, cx: GoalContext) {
        timer = max(timer, 1) - 1
        if (timer != 0) return
        val p = mob.mover.position
        val (x, z) = floorOf(p[0]) to floorOf(p[2])
        var y = floorOf(p[1])
        val pair = eats(cx, x, y, z) ?: eats(cx, x, --y, z) ?: return
        cx.acts += GoalAct.Eat(x, y, z, pairs[pair].second)
        onEat.forEach(mob::runTrigger)
    }

    private companion object {
        const val CHANCE = 0.02f

        /** A block name as entity files write it, today's: the old `grass` and `tallgrass` renamed. */
        fun blockName(raw: String) = "minecraft:" + when (val bare = raw.removePrefix("minecraft:")) {
            "grass" -> "grass_block"
            "tallgrass" -> "short_grass"
            else -> bare
        }
    }
}
