package org.koremc.entity

import kotlinx.serialization.json.JsonElement

/*
 * The guardians' beam, `behavior.guardian_attack`, as Basalt ports BDS's
 * GuardianAttackGoal: staring at a target it can see, a guardian charges
 * its beam, then hits with its attack damage and magic damage on top.
 */

/** The entity identifier of the elder guardian, whose beam is quicker and stronger and keeps on near its target. */
const val ELDER_GUARDIAN = "minecraft:elder_guardian"

/** The actor event the client plays a guardian's beam sound by, as the beam starts. */
const val GUARDIAN_BEAM_EVENT = 28

/** How long a guardian's beam charges, and an elder's, in ticks. */
private const val BEAM_TICKS = 80
private const val ELDER_BEAM_TICKS = 60

/** `behavior.guardian_attack`. */
class GuardianAttackGoal(v: JsonElement?) : Goal(MOVE or LOOK) {
    /** The magic damage, and what hard and an elder add, which the world, knowing its difficulty, works out. */
    val magicDamage = v.at("magic_damage").int(1)
    val hardExtra = v.at("hard_mode_extra_magic_damage").int(2)
    val elderExtra = v.at("elder_extra_magic_damage").int(2)
    private val soundDelay = v.at("sound_delay_time").seconds(0.5f)
    private val pitchTurn = v.at("x_max_rotation").float(90f)
    private val yawTurn = v.at("y_max_head_rotation").float(90f)
    private val minDistance = v.at("min_distance").float(3f)
    private var timer = 0
    private var sinks = true

    private fun target(mob: GoalMob, cx: GoalContext) = mob.brain.target?.let(cx.world::find)?.takeIf { it.health > 0f }

    private fun elder(mob: GoalMob) = mob.identifier == ELDER_GUARDIAN

    override fun canUse(mob: GoalMob, cx: GoalContext) = target(mob, cx) != null

    /** An elder keeps on at any distance, a guardian only past `min_distance`. */
    override fun canContinue(mob: GoalMob, cx: GoalContext): Boolean {
        val seen = target(mob, cx) ?: return false
        if (elder(mob)) return true
        val p = mob.mover.position
        val d2 = (0..2).sumOf { ((seen.feet[it] - p[it]) * (seen.feet[it] - p[it])).toDouble() }
        return d2 > minDistance * minDistance
    }

    /** It stops, and stops sinking, and looks at its target. */
    override fun start(mob: GoalMob, cx: GoalContext) {
        timer = -soundDelay
        sinks = !mob.mover.noSink
        mob.mover.noSink = true
        mob.mover.stopNav()
        target(mob, cx)?.let { mob.mover.lookAt(it.eye, yawTurn, pitchTurn) }
    }

    /** It drops its target, and so its beam, and may sink again as it could. */
    override fun stop(mob: GoalMob, cx: GoalContext) {
        mob.brain.target = null
        mob.mover.noSink = !sinks
    }

    /**
     * Staring at a target it sees, the beam charges from the sound's delay,
     * its sound playing as it starts; charged, it hits, and the guardian
     * drops its target. One it can't see any more it drops at once.
     */
    override fun tick(mob: GoalMob, cx: GoalContext) {
        val seen = target(mob, cx) ?: return
        mob.mover.stopNav()
        mob.mover.lookAt(seen.eye, yawTurn, pitchTurn)
        if ((!seen.visible && !seen.mob) || !cx.terrain.clearBetween(mob.mover.eye(), seen.eye)) {
            mob.brain.target = null
            return
        }
        timer++
        if (timer == 0) {
            cx.acts += GoalAct.ActorEvent(GUARDIAN_BEAM_EVENT)
            return
        }
        if (timer < if (elder(mob)) ELDER_BEAM_TICKS else BEAM_TICKS) return
        if (mob.traits.attack == null) return
        cx.acts += GoalAct.GuardianBeam(seen.id, magicDamage, hardExtra, if (elder(mob)) elderExtra else 0)
        mob.brain.target = null
    }
}
