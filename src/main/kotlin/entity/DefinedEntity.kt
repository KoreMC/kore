package org.koremc.entity

import kotlin.random.Random

/** Something an entity's components did this tick, for the server to carry out. */
sealed interface SensorAct {
    /** `spawn_entity`'s entry laid its item, or brought its entity, a chicken's egg. */
    data class Lay(val entry: SpawnEntity) : SensorAct

    /** A baby grew up. */
    data object GrewUp : SensorAct

    /** Growing up dropped this, a turtle's scute. */
    data class DropItem(val item: String) : SensorAct
}

/** What the damage sensor makes of a hurt: the damage to deal, and whether only the hit's push and flash apply. */
data class SensedDamage(val damage: Float, val effectsOnly: Boolean = false)

/**
 * An entity run by its definition, as Basalt runs the game's: where it
 * stands in it, the [Traits] that makes it, and the timers its components
 * keep, which fire its events: a baby growing up, `spawn_entity`'s eggs,
 * `minecraft:timer`, and the ambient sound it picks. Its events and tests
 * go through a [Probe] of it in its world, which the server makes.
 */
class DefinedEntity(val definition: EntityDefinition) {
    val state = EntityState(definition)

    var traits: Traits = definition.traits(state)
        private set

    /** A baby's ticks of growing, and whether its growing is paused. */
    var age = 0
    var growthPaused = false

    /** Ticks until each `spawn_entity` entry lays, once they've started. */
    private var spawns: IntArray? = null

    /** The timer's end tick, its time, and whether it went off once already. */
    private var timer: Triple<Long, Int, Boolean>? = null

    private var ambientTicks = 0

    /** The ambient sound it makes now, as its conditions last picked it. */
    var ambientEvent: String? = null
        private set

    /** Works out its Molang property defaults and runs its spawn [event], if any. */
    fun init(event: String?, probe: Probe): Traits? {
        state.init(definition, event, probe)
        return refresh()
    }

    /** Runs the event called [name]. Returns false if its file has no such event. */
    fun runEvent(name: String, probe: Probe): Boolean = state.execute(definition, name, probe).also { refresh() }

    /** Runs [trigger] if its filters pass: on itself, or left in [Probe.triggers] for whoever it's aimed at. */
    fun runTrigger(trigger: Trigger, probe: Probe) {
        if (trigger.event.isEmpty() || !trigger.passes(probe)) return
        if (trigger.target == Subject.SELF) runEvent(trigger.event, probe) else probe.trigger(trigger)
    }

    /**
     * Takes up what its groups now make it, if they changed. Returns the
     * traits it had before, for the server to see what changed, or null if
     * nothing did.
     */
    fun refresh(): Traits? {
        if (!state.takeChanged()) return null
        val now = definition.traits(state)
        if (now === traits) return null
        val old = traits
        traits = now
        if (old.timer != now.timer) timer = null
        if (old.spawnEntity != now.spawnEntity) spawns = null
        if (now.ambient == null) ambientEvent = null
        return old
    }

    /**
     * Its components' tick, at the world's [tick]: properties set last tick
     * land, its timer, a baby's growing up, `spawn_entity`'s laying and its
     * ambient sound's pick. Returns what the server should carry out.
     */
    /** Which timer [timer] times, so a new one starts afresh. */
    private var timing: Timer? = null

    /** `minecraft:timer`: its time drawn as it's added, and its event as it runs out, again if it loops. Losing it stops it. */
    fun tickTimer(tick: Long, probe: Probe) {
        val timer = traits.timer
        if (timer !== timing) {
            timing = timer
            this.timer = null
        }
        timer ?: return
        val (end, time, fired) = this.timer ?: timerTime(timer, probe.random).let { drawn ->
            Triple(tick + maxOf(0, drawn), drawn, false).also { this.timer = it }
        }
        if (tick >= end && (timer.looping || !fired)) {
            val next = if (timer.randomInterval) timerTime(timer, probe.random) else time
            this.timer = Triple(tick + maxOf(0, next), next, true)
            timer.event?.let { runTrigger(it, probe) }
        }
    }

    fun tick(tick: Long, probe: Probe): List<SensorAct> {
        state.settle()
        val acts = mutableListOf<SensorAct>()
        val random = probe.random
        tickTimer(tick, probe)
        val ageable = traits.ageable
        if (ageable != null && traits.baby && !growthPaused && ++age >= ageable.duration) {
            age = 0
            ageable.growUp?.let { runTrigger(it, probe) }
            acts += SensorAct.GrewUp
            ageable.dropItems.forEach { acts += SensorAct.DropItem(it) }
        }
        lay(probe, acts)
        traits.ambient?.let { ambient ->
            if (++ambientTicks > ambient.every) {
                ambientTicks = 0
                ambientEvent = ambient.picks.firstOrNull { (condition, _) -> condition.number(probe) > Math.ulp(1f) }?.second ?: ambient.event
            } else if (ambientEvent == null) {
                ambientEvent = ambient.event
            }
        }
        return acts
    }

    /** Each `spawn_entity` entry counts down, and lays if its filters pass then. */
    private fun lay(probe: Probe, acts: MutableList<SensorAct>) {
        val entries = traits.spawnEntity
        if (entries.isEmpty()) return
        val waits = spawns ?: IntArray(entries.size) { wait(entries[it], probe.random) }.also { spawns = it }
        for (i in 0 until minOf(waits.size, entries.size)) {
            if (--waits[i] > 0) continue
            val entry = entries[i]
            waits[i] = if (entry.singleUse) Int.MAX_VALUE else wait(entry, probe.random)
            if (entry.filters?.eval(probe) != false) acts += SensorAct.Lay(entry)
        }
    }

    /** Lays soon, as the game has it after a chicken is born from an egg, each entry starting from a tick. */
    fun laySoon() {
        spawns = IntArray(traits.spawnEntity.size) { 1 }
    }

    /** `minecraft:environment_sensor`'s triggers, each run if its filters pass, after it moves. */
    fun senseEnvironment(probe: Probe) {
        for (trigger in traits.environmentSensor) runTrigger(trigger, probe)
    }

    /**
     * The causes and damage of `minecraft:hurt_on_condition`'s conditions
     * that hold this tick, lava's left to the world's own hurt.
     */
    fun hurtConditions(probe: Probe): List<HurtCondition> = traits.hurtConditions.filter { it.filters?.eval(probe) != false }

    /**
     * The damage sensor's say over a hurt of [damage] by [cause]: its first
     * trigger for the cause whose filters pass, checked by [probe], which
     * carries the hurt as [Probe.damage]. A trigger that stops the damage
     * fires its event. Returns null when it's stopped.
     */
    fun senseDamage(cause: String, damage: Float, probe: (Pair<String, Boolean>) -> Probe, health: Float): SensedDamage? {
        val checking = probe(cause to (damage >= health))
        val trigger = traits.damageSensor.firstOrNull { (it.cause == null || it.cause == cause) && it.filters?.eval(checking) != false }
            ?: return SensedDamage(damage)
        if (trigger.deals != Deals.YES) trigger.onDamage?.let { runTrigger(it.copy(filters = null), checking) }
        return when (trigger.deals) {
            Deals.NO, Deals.NO_BUT_SIDE_EFFECTS -> null
            Deals.NO_BUT_ENTITY_EFFECTS -> SensedDamage(0f, effectsOnly = true)
            Deals.YES -> {
                val dealt = maxOf(0f, damage + trigger.modifier)
                SensedDamage(if (dealt == 0f) 0f else maxOf(1f, dealt * trigger.multiplier))
            }
        }
    }

    private fun wait(entry: SpawnEntity, random: Random): Int {
        val (low, high) = entry.wait
        return low + random.nextInt(maxOf(1, high - low))
    }

    private fun timerTime(timer: Timer, random: Random): Int {
        if (timer.choices.isEmpty()) {
            val (low, high) = timer.time
            return low + random.nextInt(maxOf(1, high - low))
        }
        val total = timer.choices.sumOf { it.first }
        var roll = if (total > 0) random.nextInt(total) else 0
        for ((weight, time) in timer.choices) {
            roll -= weight
            if (roll < 0) return time
        }
        return 0
    }
}
