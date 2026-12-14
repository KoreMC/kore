package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtMapBuilder
import org.cloudburstmc.nbt.NbtType
import kotlin.random.Random
import org.koremc.inventory.Container
import org.koremc.inventory.SlotStack
import org.koremc.registry.AIR
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks

/**
 * Where a world finds the chunks it doesn't hold yet, like those it saved
 * last time: each chunk's blocks, and what to put back with them once
 * they're in the world.
 */
fun interface ChunkLoader {
    fun load(pos: ChunkPos): LoadedChunk?

    companion object {
        /** A world saved nowhere, which makes every chunk afresh. */
        val NONE = ChunkLoader { null }
    }
}

/**
 * A chunk's blocks as they were saved, or null for a chunk whose blocks
 * weren't, which are the world's own, and what to put back in the world
 * with them once they're in, like the items lying there.
 */
class LoadedChunk(val chunk: Chunk?, val restore: FlatWorld.() -> Unit = {})

/** What the game saves of the items in a container and a machine's progress, which Kore keeps apart from a block's data. */
private val SAVED_APART = listOf("Items", "BurnTime", "CookTime", "BurnDuration", "StoredXPInt", "FuelAmount", "FuelTotal", "TransferCooldown")

/**
 * The game's name for the block entity of [state], one of the blocks Kore
 * keeps items, a machine or other data for apart from block entities, or
 * null for any other.
 */
private fun savedId(state: BlockState): String? = when {
    state.storage == Storage.SHULKER_BOX -> "ShulkerBox"
    state.storage == Storage.ENDER_CHEST -> "EnderChest"
    state.name == BEACON -> "Beacon"
    state.isComparator -> "Comparator"
    else -> blockEntityIdOf(state.name)
}

/**
 * Every block entity in the world as the game saves them, by chunk: what
 * each block keeps besides its state, with the items in chests, barrels,
 * shulker boxes and machines, how far along a furnace, brewing stand or
 * hopper is, the power a comparator gives, and a beacon's powers, even
 * with none chosen.
 */
internal fun FlatWorld.savedBlockEntities(): Map<ChunkPos, List<NbtMap>> {
    val positions = LinkedHashSet<BlockPos>()
    positions += blockEntityPositions
    positions += keptContainers.keys
    positions += keptMachines.keys
    positions += comparators
    positions += beacons.keys
    return positions.mapNotNull(::savedBlockEntity).groupBy { BlockPos(it.getInt("x"), it.getInt("y"), it.getInt("z")).chunk }
}

/**
 * Every block entity in the sub-chunk [index] up from the bottom of the
 * world of the chunk at [chunk], as the game saves them, as
 * [savedBlockEntities] has them, which is as clients are sent them too: a
 * furnace's whole, items and all, and one for every block that has one, a
 * furnace that's kept nothing yet included.
 */
internal fun FlatWorld.savedBlockEntitiesIn(chunk: ChunkPos, index: Int): List<NbtMap> {
    val bottom = MIN_Y + index * 16
    fun inside(pos: BlockPos) = pos.chunk == chunk && pos.y in bottom until bottom + 16
    val positions = LinkedHashSet<BlockPos>()
    for (data in blockEntitiesIn(chunk)) BlockPos(data.getInt("x"), data.getInt("y"), data.getInt("z")).takeIf(::inside)?.let(positions::add)
    for (pos in keptContainers.keys + keptMachines.keys + comparators + beacons.keys) if (inside(pos)) positions += pos
    // And the blocks with one that have kept nothing yet, like a furnace never opened, which keep their empty slots from now.
    val storage = chunkAt(chunk).subChunks.getOrNull(index)
    if (storage != null && storage.palette.any { blocks[it]?.let(::savedId) != null }) {
        for (block in 0 until SUB_CHUNK_VOLUME) {
            val state = blocks[storage[block]]?.takeIf { savedId(it) != null } ?: continue
            // Blocks are stored x, then z, then y, each in four bits.
            val pos = BlockPos(chunk.x * 16 + (block shr 8), bottom + (block and 0xF), chunk.z * 16 + (block shr 4 and 0xF))
            if (furnaceAt(pos) == null && brewingStandAt(pos) == null && hopperAt(pos) == null && dispenserAt(pos) == null && crafterAt(pos) == null &&
                state.storage != null && state.storage != Storage.ENDER_CHEST
            ) {
                containerAt(pos)
            }
            positions += pos
        }
    }
    return positions.mapNotNull(::savedBlockEntity)
}

/** The block entity at [pos] as the game saves it, with all a container or machine keeps, or null for a block that keeps nothing. */
internal fun FlatWorld.savedBlockEntity(pos: BlockPos): NbtMap? {
    val state = stateAt(pos) ?: return null
    val data = blockEntityAt(pos)?.toBuilder() ?: NbtMap.builder().putString("id", savedId(state) ?: return null)
    data.putInt("x", pos.x).putInt("y", pos.y).putInt("z", pos.z)
    when {
        state.isLectern -> {}
        // A chiseled bookshelf keeps all six slots, in order, an empty one as an empty item, as BDS saves it.
        state.name == CHISELED_BOOKSHELF -> keptContainers[pos]?.let { shelf ->
            data.putList("Items", NbtType.COMPOUND, (0 until BOOKSHELF_SLOTS).map { slot -> shelf[slot]?.let { ItemStacks.nbtOf(it.stack, slot) } ?: EMPTY_ITEM })
        }
        else -> keptContainers[pos]?.let(data::putItems)
    }
    if (state.name == DECORATED_POT) return stillPot(data.build())
    when (val machine = keptMachines[pos]) {
        is Furnace -> data.putItems(machine.slots)
            .putShort("BurnTime", machine.litTime.toShort())
            .putShort("BurnDuration", machine.litDuration.toShort())
            .putShort("CookTime", machine.cookTime.toShort())
            .putInt("StoredXPInt", machine.experience.toInt())
        is BrewingStand -> data.putItems(machine.slots)
            .putShort("CookTime", machine.brewTime.toShort())
            .putShort("FuelAmount", machine.fuel.toShort())
            .putShort("FuelTotal", (if (machine.fuel > 0) BREWS_PER_FUEL else 0).toShort())
        is Hopper -> data.putItems(machine.slots).putInt("TransferCooldown", machine.cooldown)
        is Dispenser -> data.putItems(machine.slots)
        is Crafter -> data.putItems(machine.slots).putShort("disabled_slots", machine.disabled.toShort())
        null -> {}
    }
    campfires[pos]?.let { data.putAll(it.data()) }
    trialSpawners[pos]?.let { return it.data().toBuilder().putInt("x", pos.x).putInt("y", pos.y).putInt("z", pos.z).build() }
    mobSpawners[pos]?.let { return it.data().toBuilder().putInt("x", pos.x).putInt("y", pos.y).putInt("z", pos.z).build() }
    vaults[pos]?.let { return it.data().toBuilder().putInt("x", pos.x).putInt("y", pos.y).putInt("z", pos.z).build() }
    if (pos in comparators) data.putInt("OutputSignal", comparatorPower[pos] ?: 0)
    if (state.name == BEACON && "primary" !in data) data.putInt("primary", 0).putInt("secondary", 0)
    return data.build()
}

/** Each item in [container] as the game saves one, with its slot, the empty ones left out. */
private fun NbtMapBuilder.putItems(container: Container): NbtMapBuilder =
    putList("Items", NbtType.COMPOUND, container.contents().mapIndexedNotNull { slot, there -> there?.let { ItemStacks.nbtOf(it.stack, slot) } })

/**
 * Puts back what the block entity [data] keeps, as the game saved it,
 * once the chunk it's in is in the world, making its items with [items]:
 * a container's items and a machine's progress, kept apart from the rest
 * of its data, a comparator's power, a lectern's book, a piston's arm, and
 * that a daylight detector is there, for the sky to power it.
 * A block a piston was moving lands where it was going.
 */
internal fun FlatWorld.restoreBlockEntity(data: NbtMap, items: ItemStacks) {
    val pos = BlockPos(data.getInt("x"), data.getInt("y"), data.getInt("z"))
    val state = stateAt(pos)?.takeIf { it.name != AIR } ?: return
    when (data.getString("id")) {
        "MovingBlock" -> return landSaved(pos, data, items)
        "Comparator" -> {
            comparators += pos
            data.getInt("OutputSignal", 0).takeIf { it > 0 }?.let { comparatorPower[pos] = it }
            return
        }
        "PistonArm" -> if (state.isPiston) {
            val arm = pistonArm(pos, state)
            arm.extending = data.getByte("State", 0) in 1..2
            arm.progress = if (arm.extending) 1f else 0f
            arm.lastProgress = arm.progress
            setBlockEntity(pos, arm.data())
            return
        }
        "Beacon" -> beacons[pos] = 0
        "DaylightDetector" -> daylightDetectors += pos
        "DecoratedPot" -> if (state.name == DECORATED_POT) potItemOf(data, items)?.let { potItems[pos] = it }
        "ChiseledBookshelf" -> if (state.name == CHISELED_BOOKSHELF) {
            val shelf = bookshelfAt(pos)
            data.getList("Items", NbtType.COMPOUND, emptyList()).take(BOOKSHELF_SLOTS).forEachIndexed { slot, saved ->
                items.fromNbt(saved)?.second?.let { shelf[slot] = SlotStack(it, newStackId()) }
            }
            setBlockEntity(pos, bookshelfData(data.getInt(LAST_SLOT, 0)))
            return
        }
        "MobSpawner" -> if (state.name == MOB_SPAWNER) {
            mobSpawners[pos] = MobSpawner.of(data)
            setBlockEntity(pos, data)
            return
        }
        "TrialSpawner" -> if (state.name == TRIAL_SPAWNER) {
            trialSpawners[pos] = TrialSpawner.of(data)
            setBlockEntity(pos, data)
            return
        }
        "Vault" -> if (state.name == VAULT) {
            vaults[pos] = Vault.of(data, state.properties["ominous"] == bit(true), items)
            setBlockEntity(pos, data)
            return
        }
        "Campfire" -> if (state.isCampfire) Cooking.of(data, items).takeUnless { it.isEmpty }?.let { campfires[pos] = it }
        "Beehive" -> hiveRestored(pos, data)
        "Lectern" -> data.getCompound("book", null)?.let(items::fromNbt)?.let { (_, book) -> lecternAt(pos)[0] = SlotStack(book, newStackId()) }
    }
    val machine = furnaceAt(pos) ?: brewingStandAt(pos) ?: hopperAt(pos) ?: dispenserAt(pos) ?: crafterAt(pos)
    val container = if (state.storage != null && state.storage != Storage.ENDER_CHEST) containerAt(pos) else machine?.slots
    if (container != null) {
        for (saved in data.getList("Items", NbtType.COMPOUND, emptyList())) {
            val (slot, stack) = items.fromNbt(saved) ?: continue
            if (slot in 0 until container.size) container[slot] = SlotStack(stack, newStackId())
        }
    }
    when (machine) {
        is Furnace -> machine.restore(data.getShort("BurnTime", 0).toInt(), data.getShort("BurnDuration", 0).toInt(), data.getShort("CookTime", 0).toInt(), data.getInt("StoredXPInt", 0).toFloat())
        is BrewingStand -> machine.restore(data.getShort("CookTime", 0).toInt(), data.getShort("FuelAmount", 0).toInt())
        is Hopper -> machine.cooldown = data.getInt("TransferCooldown", 0)
        is Crafter -> machine.disabled = data.getShort("disabled_slots", 0).toInt() and 0x1FF
        else -> {}
    }
    setBlockEntity(pos, data.toBuilder().apply { SAVED_APART.forEach(::remove) }.build())
}

/** Lands the block a piston was moving to [pos] when the world was saved, as [data] has it, with whatever it kept. */
private fun FlatWorld.landSaved(pos: BlockPos, data: NbtMap, items: ItemStacks) {
    val moving = data.getCompound("movingBlock", NbtMap.EMPTY)
    val landed = blocks.find(moving.getString("name"), moving.getCompound("states", NbtMap.EMPTY)) ?: return
    setBlockEntity(pos, null)
    set(pos, landed)
    data.getCompound("movingEntity", null)?.takeIf { !landed.isPiston }?.let {
        restoreBlockEntity(it.toBuilder().putInt("x", pos.x).putInt("y", pos.y).putInt("z", pos.z).build(), items)
    }
}

/** The updates that wait on the power reaching a block, which [FlatWorld.redstoneDue] keeps from being due twice at once. */
private val POWER_UPDATES = setOf(
    BlockUpdate.TORCH, BlockUpdate.REPEATER, BlockUpdate.COMPARATOR, BlockUpdate.PISTON, BlockUpdate.OBSERVER, BlockUpdate.LAMP, BlockUpdate.LECTERN,
)

/**
 * The blocks due to be looked at again, as the game saves the ticks
 * they're due, by chunk: where each is, the block, and the block tick it's
 * due on. Those whose block has gone since are left out.
 */
internal fun FlatWorld.savedTicks(): Map<ChunkPos, List<NbtMap>> {
    val ticks = LinkedHashMap<Pair<BlockPos, Long>, NbtMap>()
    for ((tick, due) in scheduled) {
        for ((pos, update) in due) {
            val state = stateAt(pos)?.takeIf { update in it.dueFor } ?: continue
            ticks.getOrPut(pos to tick) { pendingTick(pos, state, tick) }
        }
    }
    return ticks.values.groupBy { BlockPos(it.getInt("x"), it.getInt("y"), it.getInt("z")).chunk }
}

/** The tick the block [state] at [pos] is due on [time], as the game saves one. */
private fun pendingTick(pos: BlockPos, state: BlockState, time: Long) = NbtMap.builder()
    .putInt("x", pos.x).putInt("y", pos.y).putInt("z", pos.z)
    .putLong("time", time)
    .putCompound("blockState", blockStateNbt(state))
    .build()

/**
 * Sets the blocks due ticks in [saved], a chunk's ticks as the game saves
 * them, to be looked at again as long after the chunk's back in the world
 * as they had to go, for what Kore looks at each for. A tick for a block
 * that's gone since goes too. Returns those for blocks Kore doesn't tick,
 * each with how long it had to go.
 */
internal fun FlatWorld.restoreTicks(saved: NbtMap): List<Pair<NbtMap, Long>> {
    val savedOn = saved.getInt("currentTick", 0).toLong()
    val others = mutableListOf<Pair<NbtMap, Long>>()
    for (tick in saved.getList("tickList", NbtType.COMPOUND, emptyList())) {
        val pos = BlockPos(tick.getInt("x"), tick.getInt("y"), tick.getInt("z"))
        val name = tick.getCompound("blockState", NbtMap.EMPTY).getString("name", "")
        val state = stateAt(pos)?.takeIf { it.name == name } ?: continue
        val wait = (tick.getLong("time", savedOn) - savedOn).coerceIn(1, Int.MAX_VALUE.toLong())
        val updates = state.dueFor
        if (updates.isEmpty()) others += tick to wait
        for (update in updates) {
            if (update in POWER_UPDATES) redstoneDue += pos
            schedule(pos, wait.toInt(), update)
        }
    }
    return others
}

// The game's names for the entities Kore keeps in the world.
private const val ITEM = "minecraft:item"
private const val ORB = "minecraft:xp_orb"
private const val FALLING = "minecraft:falling_block"

/** Where the game keeps the block a falling block is. */
private const val FALLING_STATE = "FallingBlock"

/** How much an orb is worth, as the game saves it. */
private const val ORB_VALUE = "experience value"

/**
 * The items, orbs, falling blocks and mobs in the world, as the game saves
 * entities, by the chunk each is in, each under the unique ID [uniqueId]
 * gives its number.
 */
internal fun FlatWorld.savedActors(uniqueId: (Long) -> Long = { it }): Map<ChunkPos, List<NbtMap>> {
    val items = items.map { item ->
        item.position.toBlockPos().chunk to actor(ITEM, uniqueId(item.id), item.position, item.velocity, item.onGround)
            .putCompound("Item", ItemStacks.nbtOf(item.stack, 0))
            .putShort("Age", item.age.toShort())
            .putShort("Health", ITEM_HEALTH)
            .putLong("PickupDelay", item.pickupDelay.toLong())
            .putTags(item.tags)
            .build()
    }
    val orbs = orbs.map { orb ->
        orb.position.toBlockPos().chunk to actor(ORB, uniqueId(orb.id), orb.position, orb.velocity, orb.onGround)
            .putInt(ORB_VALUE, orb.value)
            .putShort("Age", orb.age.toShort())
            .putTags(orb.tags)
            .build()
    }
    val falling = fallingBlocks.map { falling ->
        falling.position.toBlockPos().chunk to actor(FALLING, uniqueId(falling.id), falling.position, falling.velocity, onGround = false)
            .putCompound(FALLING_STATE, blockStateNbt(falling.state))
            .putByte("Time", minOf(falling.age, Byte.MAX_VALUE.toInt()).toByte())
            .putTags(falling.tags)
            .build()
    }
    val mobs = mobs.filter { !it.dead }.map { mob ->
        mob.position.toBlockPos().chunk to savedMob(mob, uniqueId(mob.id))
    }
    val boats = boats.map { boat -> boat.at.toBlockPos().chunk to savedBoat(boat, uniqueId(boat.id)) } +
        carts.map { cart -> cart.at.toBlockPos().chunk to savedCart(cart, uniqueId(cart.id)) } +
        primedTnt.map { lit -> lit.shown.toBlockPos().chunk to savedTnt(lit, uniqueId(lit.id)) }
    val paintings = paintings.map { painting -> painting.at.toBlockPos().chunk to savedPainting(painting, uniqueId(painting.id)) } +
        stands.map { stand -> stand.at.toBlockPos().chunk to savedStand(stand, uniqueId(stand.id)) }
    // The loaded entities that have gone needn't keep their unique IDs.
    forgetUniqueIds(
        buildSet {
            this@savedActors.items.mapTo(this) { it.id }
            this@savedActors.orbs.mapTo(this) { it.id }
            fallingBlocks.mapTo(this) { it.id }
            this@savedActors.mobs.mapTo(this) { it.id }
            this@savedActors.boats.mapTo(this) { it.id }
            carts.mapTo(this) { it.id }
            primedTnt.mapTo(this) { it.id }
            this@savedActors.paintings.mapTo(this) { it.id }
            stands.mapTo(this) { it.id }
        },
    )
    return (items + orbs + falling + mobs + boats + paintings).groupBy({ it.first }, { it.second })
}

/** [painting] as BDS saves one: its motive, and its direction in both its numberings. */
internal fun savedPainting(painting: Painting, id: Long): NbtMap = NbtMap.builder()
    .putString("identifier", PAINTING)
    .putLong("UniqueID", id)
    .putList("Pos", NbtType.FLOAT, painting.position.toList())
    .putList("Rotation", NbtType.FLOAT, listOf(painting.yaw, 0f))
    .putString("Motive", painting.motive.name)
    .putByte("Direction", painting.direction.toByte())
    .putByte("Dir", painting.oldDirection.toByte())
    .putTags(painting.tags)
    .build()

/** [boat] as BDS saves one: its wood as its Variant, its name, and a chest boat's items. */
internal fun savedBoat(boat: Boat, id: Long): NbtMap = NbtMap.builder()
    .putString("identifier", boat.identifier)
    .putLong("UniqueID", id)
    .putList("Pos", NbtType.FLOAT, boat.position.toList())
    .putList("Motion", NbtType.FLOAT, boat.velocity.toList())
    .putList("Rotation", NbtType.FLOAT, listOf(boat.yaw, 0f))
    .putBoolean("OnGround", boat.onGround)
    .putInt("Variant", boat.wood)
    .apply { boat.nameTag?.let { putString("CustomName", it) } }
    .apply { boat.slots?.let(::putItems) }
    .putTags(boat.tags)
    .build()

/** [stand] as BDS saves an armour stand: what it wears and holds as a mob's, and its Pose compound. */
internal fun savedStand(stand: ArmorStand, id: Long): NbtMap = NbtMap.builder()
    .putString("identifier", ARMOR_STAND)
    .putLong("UniqueID", id)
    .putList("Pos", NbtType.FLOAT, stand.position.toList())
    .putList("Motion", NbtType.FLOAT, stand.velocity.toList())
    .putList("Rotation", NbtType.FLOAT, listOf(stand.yaw, 0f))
    .putBoolean("OnGround", stand.onGround)
    .putShort("Fire", stand.fireTicks.coerceIn(0, Short.MAX_VALUE.toInt()).toShort())
    .apply { stand.nameTag?.let { putString("CustomName", it) } }
    .putList("Armor", NbtType.COMPOUND, stand.armour.toList().mapIndexedNotNull { slot, stack -> stack?.let { ItemStacks.nbtOf(it, slot) } })
    .putList("Mainhand", NbtType.COMPOUND, listOfNotNull(stand.mainhand?.let { ItemStacks.nbtOf(it, 0) }))
    .putList("Offhand", NbtType.COMPOUND, listOfNotNull(stand.offhand?.let { ItemStacks.nbtOf(it, 0) }))
    .putCompound("Pose", NbtMap.builder().putInt("PoseIndex", stand.pose).putInt("LastSignal", stand.lastSignal).build())
    .putTags(stand.tags)
    .build()

/** Lit TNT as BDS saves it: the middle of its box, as it's shown, and its fuse. */
internal fun savedTnt(lit: PrimedTnt, id: Long): NbtMap = NbtMap.builder()
    .putString("identifier", TNT)
    .putLong("UniqueID", id)
    .putList("Pos", NbtType.FLOAT, listOf(lit.shown.x, lit.shown.y, lit.shown.z))
    .putList("Motion", NbtType.FLOAT, lit.velocity.toList())
    .putList("Rotation", NbtType.FLOAT, listOf(0f, 0f))
    .putByte("Fuse", lit.fuse.coerceIn(0, 255).toByte())
    .putBoolean("IsFuseLit", lit.lit)
    .putTags(lit.tags)
    .build()

/** [cart] as BDS saves one: a chest or hopper cart's items, and a TNT cart's fuse. */
internal fun savedCart(cart: Minecart, id: Long): NbtMap = NbtMap.builder()
    .putString("identifier", cart.kind.identifier)
    .putLong("UniqueID", id)
    .putList("Pos", NbtType.FLOAT, cart.position.toList())
    .putList("Motion", NbtType.FLOAT, cart.velocity.toList())
    .putList("Rotation", NbtType.FLOAT, listOf(cart.yaw, cart.pitch))
    .apply { cart.nameTag?.let { putString("CustomName", it) } }
    .apply { cart.slots?.let(::putItems) }
    .apply {
        if (cart.kind == CartKind.TNT) {
            putByte("Fuse", cart.fuse.coerceIn(0, 255).toByte())
            putBoolean("IsFuseLit", cart.lit)
        }
    }
    .putTags(cart.tags)
    .build()

/**
 * [mob] as the game saves one: its health as an attribute, the parts of
 * its entity's definition it has, grown or a baby, its properties, like
 * its climate variant, by their values' names, and its wool, love and fire.
 */
internal fun savedMob(mob: Mob, id: Long): NbtMap {
    val entity = mob.kind.entity
    val definitions = listOf("+$entity") + mob.savedGroups
    val properties = NbtMap.builder()
    if (mob.kind.climate) {
        properties.putString(CLIMATE_VARIANT, CLIMATE_VARIANTS[mob.climate])
        properties.putString(SOUND_VARIANT, mob.kind.voices[mob.voice])
    }
    // A kind run by its file keeps its file's properties, as a bee's nectar.
    for ((name, value) in mob.savedProperties()) when (value) {
        is String -> properties.putString(name, value)
        is Boolean -> properties.putBoolean(name, value)
        is Int -> properties.putInt(name, value)
        is Float -> properties.putFloat(name, value)
    }
    val health = NbtMap.builder()
        .putString("Name", HEALTH).putFloat("Base", mob.maxHealth).putFloat("Current", mob.health)
        .putFloat("Max", mob.maxHealth).putFloat("Min", 0f)
        .build()
    // A horse's own speed and jump strength, which it drew, go with its health.
    val movement = mob.mover.ownSpeed?.let { attribute(MOVEMENT, it, Float.MAX_VALUE) }
    val jump = mob.jumpStrength?.let { (strength, most) -> attribute(JUMP, strength, most) }
    return actor(entity, id, mob.position, mob.velocity, mob.onGround)
        .putList("Rotation", NbtType.FLOAT, listOf(mob.yaw, 0f))
        .putList("Attributes", NbtType.COMPOUND, listOfNotNull(health, movement, jump))
        .putList("ChestItems", NbtType.COMPOUND, mob.inventory.toList().mapIndexedNotNull { slot, stack -> stack?.let { ItemStacks.nbtOf(it, slot) } })
        .apply { mob.temper?.let { putInt("Temper", it) } }
        .putList("Mainhand", NbtType.COMPOUND, listOfNotNull(mob.mainhand?.let { ItemStacks.nbtOf(it, 0) }))
        .putList("Armor", NbtType.COMPOUND, mob.worn.toList().mapIndexedNotNull { slot, stack -> stack?.let { ItemStacks.nbtOf(it, slot) } })
        .putList("definitions", NbtType.STRING, definitions)
        .putCompound("properties", properties.build())
        .putBoolean("IsBaby", mob.baby)
        .putInt("Variant", mob.variant)
        .putInt("MarkVariant", mob.markVariant)
        .apply { mob.strength?.let { putInt("Strength", it.first) } }
        .putInt(GROWING, mob.growingFor)
        .putByte("Color", mob.colour.toByte())
        .putBoolean("Sheared", mob.sheared)
        .putInt("InLove", mob.inLove)
        .putInt("BreedCooldown", mob.breedCooldown)
        .putBoolean("IsPregnant", mob.brain.flag(org.koremc.entity.PREGNANT_FLAG))
        .apply { mob.home?.let { putList("HomePos", NbtType.FLOAT, it.map(Int::toFloat)) } }
        // A pet's owner, by their UUID, and its sitting, a goat's horns, and its genes, as BDS keeps them.
        .apply { mob.ownerUuid?.let { putString("OwnerUUID", it) } }
        .putBoolean("Sitting", mob.sitting)
        .apply { if (mob.kind == MobKind.GOAT) putInt("GoatHornCount", mob.horns) }
        // A shulker's AttachFace and AttachPos, as Shulker's save writes them.
        .apply { mob.shell?.let { shell -> putByte("AttachFace", shell.face.toByte()); if (shell.attached) putList("AttachPos", NbtType.INT, shell.attach.toList()) } }
        .apply { if (mob.trusted.isNotEmpty()) putList("TrustedPlayerUUIDs", org.cloudburstmc.nbt.NbtType.STRING, mob.trusted.toList()) }
        .apply { if (mob.picksUpRolled) putBoolean("canPickupItems", mob.picksUpLoot) }
        .apply {
            if (mob.genes.isNotEmpty()) putList("GeneArray", NbtType.COMPOUND, mob.genes.map { NbtMap.builder().putInt("MainAllele", it[0]).putInt("HiddenAllele", it[1]).build() })
        }
        .putShort("Fire", minOf(mob.fireTicks, Short.MAX_VALUE.toInt()).toShort())
        .putFloat("FallDistance", mob.fallDistance)
        .putBoolean("Persistent", !mob.despawns)
        .apply { mob.nameTag?.let { putString("CustomName", it) } }
        .putTags(mob.tags)
        .apply { mob.leashOwner?.takeIf { mob.leashHolder != null }?.let { putString("LeasherUUID", it) } }
        .apply { mob.tiedAt?.takeIf { mob.leashHolder != null }?.let { putList("LeashFence", NbtType.INT, listOf(it.x, it.y, it.z)) } }
        // A trader's level, experience and offers.
        .apply { mob.trading.save(this) }
        // A villager's profession from its job site, which it keeps.
        .apply { mob.dwelling.profession?.let { putString("PreferredProfession", it) } }
        .build()
}

/** An attribute as the game saves one, at [value] from 0 to [most]. */
private fun attribute(name: String, value: Float, most: Float) =
    NbtMap.builder().putString("Name", name).putFloat("Base", value).putFloat("Current", value).putFloat("Max", most).putFloat("Min", 0f).build()

/** The name the game saves health under, among an entity's attributes, and how long Kore's babies have to grow up. */
private const val HEALTH = "minecraft:health"
private const val MOVEMENT = "minecraft:movement"
private const val JUMP = "minecraft:horse.jump_strength"
private const val GROWING = "KoreGrowingFor"

/**
 * Puts back the mob of [kind] the game saved as [data], at [position], as
 * [savedMob] has it, or as the game itself saved it, which says a baby is
 * one by the definitions it has.
 */
internal fun FlatWorld.restoreMob(kind: MobKind, data: NbtMap, position: Vec3, velocity: Vec3, items: ItemStacks): Mob {
    val properties = data.getCompound("properties", NbtMap.EMPTY)
    val climate = CLIMATE_VARIANTS.indexOf(properties.getString(CLIMATE_VARIANT, "")).coerceAtLeast(0)
    val voice = kind.voices.indexOf(properties.getString(SOUND_VARIANT, "")).coerceAtLeast(0)
    val definitions = data.getList("definitions", NbtType.STRING, emptyList())
    val baby = data.getBoolean("IsBaby", false) || "+${kind.entity}_baby" in definitions
    val yaw = data.getList("Rotation", NbtType.FLOAT, emptyList()).firstOrNull() ?: 0f
    val colour = data.getByte("Color", 0).toInt().coerceIn(0, COLOURS.size - 1)
    val mob = addMob(Mob(newEntityId(), kind, position, yaw, climate, voice, baby, colour, mobDefinition(kind), itemTags = itemTags))
    mob.restoreGroups(definitions.filter { it != "+${kind.entity}" })
    mob.restoreProperties(properties)
    // Its own colour, as a dyed collar, over the one its groups bring.
    if (data.containsKey("Color")) mob.colour = colour
    val attributes = data.getList("Attributes", NbtType.COMPOUND, emptyList())
    fun base(name: String) = attributes.find { it.getString("Name") == name }?.getFloat("Base", Float.NaN)?.takeIf { it.isFinite() }
    mob.restoreMount(
        maxHealth = base(HEALTH).takeIf { mob.traits.health.let { (low, high) -> low < high } }, speed = base(MOVEMENT), jump = base(JUMP),
        carried = data.getList("ChestItems", NbtType.COMPOUND, emptyList()).mapNotNull(items::fromNbt), temper = data.getInt("Temper", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
    )
    fun int(key: String) = if (data.containsKey(key)) data.getInt(key) else null
    val held = data.getList("Mainhand", NbtType.COMPOUND, emptyList()).mapNotNull(items::fromNbt).firstOrNull()?.second
    val worn = arrayOfNulls<org.koremc.registry.ItemStack>(4)
    for ((slot, stack) in data.getList("Armor", NbtType.COMPOUND, emptyList()).mapNotNull(items::fromNbt)) if (slot in worn.indices) worn[slot] = stack
    mob.restoreGear(held, worn.toList())
    // An enderman carries its block again, shown in its hands, and drops it if it dies.
    if (mob.kind == MobKind.ENDERMAN && held != null) blocks.defaultOf(held.item.name)?.let { mob.carry(held, it.networkId) }
    if (data.containsKey("Persistent") && !data.getBoolean("Persistent")) mob.despawns = true
    data.getString("CustomName", "").takeIf { it.isNotEmpty() }?.let { mob.nameTag = it }
    mob.tags += data.getList("Tags", NbtType.STRING, emptyList())
    data.getString("LeasherUUID", "").takeIf { it.isNotEmpty() }?.let { mob.leashOwner = it }
    data.getList("LeashFence", NbtType.INT, emptyList()).takeIf { it.size == 3 }?.let { mob.pendingKnot = BlockPos(it[0], it[1], it[2]) }
    mob.restoreLooks(int("Variant"), int("MarkVariant"), int("Strength"))
    mob.shell?.let { shell ->
        shell.face = (if (data.containsKey("AttachFace")) data.getByte("AttachFace").toInt() else 0).coerceIn(0, 5)
        data.getList("AttachPos", NbtType.INT, emptyList()).takeIf { it.size == 3 }?.let { at ->
            shell.attach = at.toIntArray()
            shell.attached = true
        }
    }
    val health = attributes.find { it.getString("Name") == HEALTH }?.getFloat("Current", mob.maxHealth)
    mob.restore(
        health ?: mob.maxHealth, data.getInt(GROWING, GROW_UP_TICKS), data.getBoolean("Sheared", false), data.getInt("InLove", 0),
        data.getInt("BreedCooldown", 0), data.getShort("Fire", 0).toInt(),
    )
    mob.fallDistance = data.getFloat("FallDistance", 0f)
    if (data.getBoolean("IsPregnant", false)) mob.brain.setFlag(org.koremc.entity.PREGNANT_FLAG, true)
    data.getList("HomePos", NbtType.FLOAT, emptyList()).takeIf { it.size == 3 }?.let { p -> mob.home = IntArray(3) { kotlin.math.floor(p[it]).toInt() } }
    data.getString("OwnerUUID", "").takeIf { it.isNotEmpty() }?.let { mob.ownerUuid = it }
    if (data.getBoolean("Sitting", false)) mob.sit(true)
    if (data.containsKey("GoatHornCount")) mob.horns = data.getInt("GoatHornCount")
    mob.trusted += data.getList("TrustedPlayerUUIDs", org.cloudburstmc.nbt.NbtType.STRING, emptyList())
    mob.trading.load(data, items)
    data.getString("PreferredProfession", "").takeIf { it.isNotEmpty() }?.let { mob.dwelling.profession = it }
    if (data.containsKey("canPickupItems")) {
        mob.picksUpLoot = data.getBoolean("canPickupItems")
        mob.picksUpRolled = true
    }
    mob.genes = data.getList("GeneArray", NbtType.COMPOUND, emptyList()).map { intArrayOf(it.getInt("MainAllele", 0), it.getInt("HiddenAllele", 0)) }
    if (velocity.y != 0f || velocity.x != 0f || velocity.z != 0f) mob.knockedTo(velocity)
    return mob
}

/** [state] as the game saves a block's state: its name, its properties and the version it's from. */
internal fun blockStateNbt(state: BlockState): NbtMap =
    NbtMap.builder().putString("name", state.name).putCompound("states", state.properties).putInt("version", state.version).build()

/** Puts [tags] in as the game saves an entity's, if it has any. */
private fun NbtMapBuilder.putTags(tags: Set<String>): NbtMapBuilder = apply { if (tags.isNotEmpty()) putList("Tags", NbtType.STRING, tags.toList()) }

/** The health the game gives an item lying in the world. */
private const val ITEM_HEALTH: Short = 5

/** The data every entity the game saves has: what kind it is, its number, where it is, how it moves, and whether it's landed. */
private fun actor(identifier: String, id: Long, position: Vec3, velocity: Vec3, onGround: Boolean) = NbtMap.builder()
    .putString("identifier", identifier)
    .putLong("UniqueID", id)
    .putList("Pos", NbtType.FLOAT, listOf(position.x, position.y, position.z))
    .putList("Motion", NbtType.FLOAT, listOf(velocity.x, velocity.y, velocity.z))
    .putList("Rotation", NbtType.FLOAT, listOf(0f, 0f))
    .putBoolean("OnGround", onGround)

/**
 * Puts the entity the game saved as [data] back in the world, with its
 * tags, under the unique ID it was saved with, making an item's stack
 * with [items]. Returns whether it was one Kore has.
 */
internal fun FlatWorld.restoreActor(data: NbtMap, items: ItemStacks): Boolean {
    val position = data.getList("Pos", NbtType.FLOAT, emptyList()).takeIf { it.size == 3 }?.let { Vec3(it[0], it[1], it[2]) } ?: return false
    val velocity = data.getList("Motion", NbtType.FLOAT, emptyList()).takeIf { it.size == 3 }?.let { Vec3(it[0], it[1], it[2]) } ?: Vec3(0f, 0f, 0f)
    val restored: Pair<Long, Tagged> = when (data.getString("identifier")) {
        ITEM -> {
            val (_, stack) = items.fromNbt(data.getCompound("Item", NbtMap.EMPTY)) ?: return true
            val item = spawnItem(stack, position, velocity, data.getLong("PickupDelay", 0).toInt().coerceAtLeast(0))
            item.age = data.getShort("Age", 0).toInt()
            item.id to item
        }
        ORB -> {
            val value = data.getInt(ORB_VALUE, data.getInt("Value", 0)).takeIf { it > 0 } ?: return true
            spawnOrb(value, position, velocity).also { it.age = data.getShort("Age", 0).toInt() }.let { it.id to it }
        }
        FALLING -> {
            val saved = data.getCompound(FALLING_STATE, NbtMap.EMPTY)
            val state = blocks.find(saved.getString("name", ""), saved.getCompound("states", NbtMap.EMPTY)) ?: return true
            spawnFallingBlock(state, position, position.toBlockPos().y, velocity).also { it.age = data.getByte("Time", 0).toInt() }.let { it.id to it }
        }
        PAINTING -> {
            val name = data.getString("Motive", data.getString("Motif", ""))
            val direction = if (data.containsKey("Direction")) data.getByte("Direction").toInt() else null
            val old = if (data.containsKey("Dir")) data.getByte("Dir").toInt() else null
            hangPainting(floatArrayOf(position.x, position.y, position.z), savedDirection(direction, old), motiveNamed(name)).let { it.id to it }
        }
        ARMOR_STAND -> {
            val rotation = data.getList("Rotation", NbtType.FLOAT, emptyList())
            val stand = addStand(floatArrayOf(position.x, position.y, position.z), rotation.getOrNull(0) ?: 0f)
            stand.velocity[0] = velocity.x
            stand.velocity[1] = velocity.y
            stand.velocity[2] = velocity.z
            stand.nameTag = data.getString("CustomName", "").takeIf { it.isNotEmpty() }
            for ((slot, stack) in data.getList("Armor", NbtType.COMPOUND, emptyList()).mapNotNull(items::fromNbt)) if (slot in stand.armour.indices) stand.armour[slot] = stack
            stand.mainhand = data.getList("Mainhand", NbtType.COMPOUND, emptyList()).mapNotNull(items::fromNbt).firstOrNull()?.second
            stand.offhand = data.getList("Offhand", NbtType.COMPOUND, emptyList()).mapNotNull(items::fromNbt).firstOrNull()?.second
            val pose = data.getCompound("Pose", NbtMap.EMPTY)
            stand.restorePose(pose.getInt("PoseIndex", 0), pose.getInt("LastSignal", 0))
            stand.setOnFire(data.getShort("Fire", 0).toInt().coerceAtLeast(0))
            stand.id to stand
        }
        TNT -> {
            val lit = spawnTnt(Vec3(position.x, position.y - TNT_HALF_SIZE, position.z), data.getByte("Fuse", 0).toInt() and 0xFF, Random.Default)
            lit.lit = data.getBoolean("IsFuseLit")
            lit.velocity[0] = velocity.x
            lit.velocity[1] = velocity.y
            lit.velocity[2] = velocity.z
            lit.id to lit
        }
        in CartKind.entries.map { it.identifier } -> {
            val cart = spawnCart(CartKind.of(data.getString("identifier"))!!, position)
            val rotation = data.getList("Rotation", NbtType.FLOAT, emptyList())
            val fuse = data.getByte("Fuse", 0).toInt() and 0xFF
            cart.restore(listOf(velocity.x, velocity.y, velocity.z), rotation.getOrNull(0) ?: 0f, rotation.getOrNull(1) ?: 0f, fuse, data.getBoolean("IsFuseLit"))
            cart.nameTag = data.getString("CustomName", "").takeIf { it.isNotEmpty() }
            cart.slots?.let { slots ->
                for (saved in data.getList("Items", NbtType.COMPOUND, emptyList())) {
                    val (slot, stack) = items.fromNbt(saved) ?: continue
                    if (slot in 0 until slots.size) slots[slot] = SlotStack(stack, newStackId())
                }
            }
            cart.id to cart
        }
        boatIdentifier(false), boatIdentifier(true) -> {
            val rotation = data.getList("Rotation", NbtType.FLOAT, emptyList())
            val boat = spawnBoat(data.getInt("Variant", 0), data.getString("identifier") == boatIdentifier(true), position, rotation.firstOrNull() ?: 0f)
            boat.spawnedAt = null
            boat.nameTag = data.getString("CustomName", "").takeIf { it.isNotEmpty() }
            boat.slots?.let { slots ->
                for (saved in data.getList("Items", NbtType.COMPOUND, emptyList())) {
                    val (slot, stack) = items.fromNbt(saved) ?: continue
                    if (slot in 0 until slots.size) slots[slot] = SlotStack(stack, newStackId())
                }
            }
            boat.id to boat
        }
        else -> {
            val kind = MobKind.of(data.getString("identifier")) ?: return false
            restoreMob(kind, data, position, velocity, items).let { it.id to it }
        }
    }
    val (id, entity) = restored
    entity.tags += data.getList("Tags", NbtType.STRING, emptyList())
    keepUniqueId(id, data.getLong("UniqueID", 0))
    return true
}

/** An empty slot as BDS saves one among a chiseled bookshelf's six. */
private val EMPTY_ITEM: NbtMap = NbtMap.builder().putByte("Count", 0).putShort("Damage", 0).putString("Name", "").putByte("WasPickedUp", 0).build()
