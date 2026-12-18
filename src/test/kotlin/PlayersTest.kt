package org.koremc

import org.koremc.entity.KineticWeapon
import org.koremc.world.ANCHOR_BLAST
import org.koremc.world.Blast
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.auth.MultiplayerTokenVerifier
import org.koremc.auth.TestAuthority
import org.koremc.auth.ecKeyPair
import org.koremc.plugin.PluginPlayer
import org.koremc.plugin.ServerEvents
import org.koremc.protocol.ARMOUR_WINDOW
import org.koremc.protocol.ActorDataId
import org.koremc.protocol.ActorEvent
import org.koremc.protocol.ActorFlag
import org.koremc.protocol.AddEffectCloud
import org.koremc.protocol.AddProjectile
import org.koremc.protocol.Animate
import org.koremc.protocol.BatchCodec
import org.koremc.protocol.CompletedUsingItem
import org.koremc.protocol.DeathInfo
import org.koremc.protocol.Difficulty
import org.koremc.protocol.Disconnect
import org.koremc.protocol.FloatItem
import org.koremc.protocol.GameMode
import org.koremc.protocol.GameVersion
import org.koremc.protocol.InventoryContent
import org.koremc.protocol.InventorySlot
import org.koremc.protocol.LEVEL_SOUND_EVENT
import org.koremc.protocol.LevelEvent
import org.koremc.protocol.LevelSoundEvent
import org.koremc.protocol.MoveActorAbsolute
import org.koremc.protocol.MobEffect
import org.koremc.protocol.MovePlayer
import org.koremc.protocol.OFFHAND_WINDOW
import org.koremc.protocol.PlayerStartItemCooldown
import org.koremc.protocol.RemoveActor
import org.koremc.protocol.Respawn
import org.koremc.protocol.SetActorData
import org.koremc.protocol.SetActorMotion
import org.koremc.registry.vanillaData
import org.koremc.protocol.actorLink
import org.koremc.protocol.ShowArmour
import org.koremc.protocol.ShowEquipment
import org.koremc.protocol.Text
import org.koremc.protocol.clientDataToken
import org.koremc.protocol.connectionRequest
import org.koremc.protocol.encode
import org.koremc.protocol.flagsItem
import org.koremc.protocol.loginPacket
import org.koremc.protocol.readString
import org.koremc.protocol.readVarInt
import org.koremc.protocol.readVarUInt
import org.koremc.protocol.readVarULong
import org.koremc.protocol.readVec3
import org.koremc.protocol.secondFlagsItem
import org.koremc.protocol.tokenAuthentication
import org.koremc.protocol.writeBlockPos
import org.koremc.protocol.writeByteArray
import org.koremc.protocol.writeString
import org.koremc.protocol.writeVarInt
import org.koremc.protocol.writeVarUInt
import org.koremc.protocol.writeVarULong
import org.koremc.registry.AIR
import org.koremc.registry.BlockPalette
import org.koremc.registry.BlockState
import org.koremc.registry.CreativeInventory
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.ItemDefinition
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.ItemVersion
import org.koremc.registry.LOYALTY
import org.koremc.registry.MULTISHOT
import org.koremc.registry.RIPTIDE
import org.koremc.registry.THORNS
import org.koremc.registry.WIND_BURST
import org.koremc.registry.damage
import org.koremc.registry.withCustomName
import org.koremc.registry.withDamage
import org.koremc.registry.withEnchantments
import org.koremc.storage.PlayerSaves
import org.koremc.world.ArrowShot
import org.koremc.world.carriers
import org.koremc.world.tickProjectiles
import org.koremc.world.ProjectileHit
import org.koremc.world.vehicleBoxes
import org.koremc.world.BlockPos
import org.koremc.world.DamageCause
import org.koremc.world.Drops
import org.koremc.world.Effect
import org.koremc.world.Features
import org.koremc.world.FlatWorld
import org.koremc.world.MobKind
import org.koremc.world.savedActors
import org.koremc.world.restoreActor
import org.koremc.world.savedStand
import org.koremc.world.Mob
import org.koremc.world.restoreMob
import org.koremc.world.savedMob
import org.koremc.world.PLAYER_EYE_HEIGHT
import org.koremc.world.ProjectileKind
import org.koremc.world.Vec3
import org.koremc.world.spawnMob
import java.security.interfaces.ECPublicKey
import java.util.UUID
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PROTOCOL = 2259

// Packet IDs, for telling apart what a client got.
private const val ADD_PLAYER = 12
private const val REMOVE_ACTOR = 14
private const val PLAYER_LIST = 63
private const val MOB_EQUIPMENT = 31
private const val MOB_ARMOR_EQUIPMENT = 32
private const val SET_ACTOR_MOTION = 40
private const val MOB_EFFECT = 28
private const val SWIFTNESS = 14

/** The input flag set on every tick a player sneaks. */
private const val SNEAKING = 8
private const val START_SPIN_ATTACK = 56
private const val STOP_SPIN_ATTACK = 57

/** The network IDs of the diamond sword and iron axe the tests hit with. */
private const val SWORD = 4
private const val AXE = 5
private const val MACE = 6

/** The network IDs of the snowball and ender pearl the tests throw, and the bow and arrows they shoot. */
private const val SNOWBALL = 7
private const val FISHING_ROD_ID = 41
private const val SADDLE = 42
private const val GOLD_INGOT = 43
private const val SPEAR = 44
private const val ENDER_PEARL = 8
private const val BOW = 9
private const val ARROW = 10
private const val CROSSBOW = 11
private const val TRIDENT = 12
private const val WIND_CHARGE = 13
private const val SPLASH_POTION = 14
private const val LINGERING_POTION = 15
private const val FIREWORK = 16

/** The network IDs of the bucket and milk bucket the tests milk a cow with, and the wheat they feed it. */
private const val BUCKET = 17
private const val MILK_BUCKET = 18
private const val WHEAT = 19

/** The input flag set on the tick a player lands. */
private const val VERTICAL_COLLISION = 50

class PlayersTest {
    private val authority = TestAuthority()
    private val authenticator = LoginAuthenticator(MultiplayerTokenVerifier(keys = { authority.keys }), onlineMode = true)
    // Tests here move players far in one input to get them where they're wanted: the movement check is tested on its own.
    private var config = ServerConfig(protocol = PROTOCOL, viewDistance = 8, gameMode = GameMode.SURVIVAL, movementChecks = MovementChecks(reach = false, flying = false, vehicles = false))

    /** What plugins would hear of the players, with no plugins unless a test says. */
    private var events: ServerEvents = ServerEvents.NONE

    private val stone = BlockState("minecraft:stone", NbtMap.EMPTY, version = 18168865)
    private val palette = BlockPalette(listOf(BlockState(AIR, NbtMap.EMPTY, version = 18168865), stone))
    private val world = FlatWorld(palette, listOf(stone))
    private val creative = CreativeInventory(emptyList(), emptyList())
    private val helmet = ItemDefinition("minecraft:iron_helmet", 1, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 165)
    private val chestplate = item("minecraft:iron_chestplate", 2)
    private val shield = ItemDefinition("minecraft:shield", 3, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 336)
    private val sword = ItemDefinition("minecraft:diamond_sword", SWORD, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 1561)
    private val axe = ItemDefinition("minecraft:iron_axe", AXE, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 250)
    private val mace = ItemDefinition("minecraft:mace", MACE, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 501)
    private val snowball = ItemDefinition("minecraft:snowball", SNOWBALL, componentBased = false, ItemVersion.NONE, maxStackSize = 16)
    private val rod = ItemDefinition("minecraft:fishing_rod", FISHING_ROD_ID, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 384)
    private val enderPearl = ItemDefinition("minecraft:ender_pearl", ENDER_PEARL, componentBased = false, ItemVersion.NONE, maxStackSize = 16)
    private val bow = ItemDefinition("minecraft:bow", BOW, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 385)
    private val arrow = ItemDefinition("minecraft:arrow", ARROW, componentBased = false, ItemVersion.NONE)
    private val crossbow = ItemDefinition("minecraft:crossbow", CROSSBOW, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 466)
    private val trident = ItemDefinition("minecraft:trident", TRIDENT, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 251)
    private val windCharge = ItemDefinition("minecraft:wind_charge", WIND_CHARGE, componentBased = false, ItemVersion.NONE)
    private val splashPotion = ItemDefinition("minecraft:splash_potion", SPLASH_POTION, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val lingeringPotion = ItemDefinition("minecraft:lingering_potion", LINGERING_POTION, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val firework = ItemDefinition("minecraft:firework_rocket", FIREWORK, componentBased = false, ItemVersion.NONE)
    private val bucket = ItemDefinition("minecraft:bucket", BUCKET, componentBased = false, ItemVersion.NONE, maxStackSize = 16)
    private val milkBucket = ItemDefinition("minecraft:milk_bucket", MILK_BUCKET, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val wheat = ItemDefinition("minecraft:wheat", WHEAT, componentBased = false, ItemVersion.NONE)
    private val saddle = ItemDefinition("minecraft:saddle", SADDLE, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val goldIngot = ItemDefinition("minecraft:gold_ingot", GOLD_INGOT, componentBased = false, ItemVersion.NONE)
    private val spear = vanillaData.items.first { it.name == "minecraft:iron_spear" }.copy(runtimeId = SPEAR)

    /** Chance that always rolls the most it can: rockets fly their longest before they burst, so tests know where. */
    private val longestRolls = object : Random() {
        override fun nextBits(bitCount: Int) = -1 ushr (32 - bitCount)

        override fun nextInt(until: Int) = until - 1
    }

    /** What every player had when they last left, or null for players new to the world. */
    private var saved: NbtMap? = null

    /** What the last save of a player saved. */
    private var lastSave: NbtMap? = null
    private val game = GameData(
        world, emptyList(), org.koremc.protocol.BlockDefinitions(emptyList()), creative, emptyMap(), Drops(emptyList(), creative, palette),
        items = ItemStacks(listOf(helmet, chestplate, shield, sword, axe, mace, snowball, rod, enderPearl, bow, arrow, crossbow, trident, windCharge, splashPotion, lingeringPotion, firework, bucket, milkBucket, wheat, saddle, goldIngot, spear),
            creative, palette,
        ),
        players = object : PlayerSaves {
            override fun load(player: UUID) = saved

            override fun save(player: UUID, data: NbtMap) {
                lastSave = data
            }
        },
        random = longestRolls,
    )

    private fun item(name: String, id: Int) = ItemDefinition(name, id, componentBased = false, ItemVersion.NONE, maxStackSize = 1)

    private val clients = mutableListOf<Client>()

    /** Tasks the sessions have asked to run later. Tests run them. */
    private val scheduled = mutableListOf<() -> Unit>()

    /** One player's client, with its own session on the shared server. */
    private inner class Client(val entityId: Long, val name: String, xuid: String) {
        private val key = ecKeyPair()
        private val batches = BatchCodec()
        private val sent = mutableListOf<ByteArray>()
        val session: Session = Session(
            config, game, networkId = "network-$entityId", entityId, key.public as ECPublicKey, authenticator,
            everyone = { clients.map { it.session } },
            schedule = { _, task -> scheduled += task },
            events = events,
        ) { sent += it }

        /** Every packet the client got as it joined. */
        val joining: List<ByteArray>

        init {
            clients += this
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(193).writeInt(PROTOCOL)))
            batches.enableCompression(256)
            sent.clear() // The network settings, from before compression
            val token = authority.multiplayerToken(key.public as ECPublicKey, xuid = xuid, displayName = name)
            sends(loginPacket(PROTOCOL, connectionRequest(tokenAuthentication(token), clientDataToken(key.private))))
            sends(packResponse(2, "downloadingfinished"))
            sends(packResponse(3, "resourcepackstackfinished"))
            sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(69).writeVarInt(2).writeByte(2)))
            // The loading screen closes as the player is initialised, in one batch.
            session.receive(
                batches.encode(
                    listOf(
                        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(312).writeVarInt(2).writeBoolean(false)),
                        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(113).writeVarULong(entityId)),
                    ),
                ),
            )
            joining = received()
        }

        fun sends(packet: ByteArray) = session.receive(batches.encode(listOf(packet)))

        /** Every packet the client got since the last look. */
        fun received(): List<ByteArray> = sent.flatMap { batches.decode(it) }.also { sent.clear() }

        /** Moves the player's eyes to [position], looking the way [pitch] and [yaw] say, with the input flags numbered in [inputs], moving [delta] on. */
        fun moves(position: Vec3, pitch: Float = 0f, yaw: Float = 0f, inputs: List<Int> = emptyList(), delta: Vec3 = Vec3(0f, 0f, 0f)) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer()
                    .writeVarUInt(144)
                    .writeFloatLE(pitch).writeFloatLE(yaw).writeFloatLE(position.x).writeFloatLE(position.y).writeFloatLE(position.z)
                    .writeZero(8).writeFloatLE(yaw) // Move vector, then head yaw
                    .writeVarUInt(inputs.size).apply { inputs.forEach { writeVarInt(it) } }
                    .writeVarUInt(1).writeVarUInt(0).writeVarInt(1).writeZero(8)
                    .writeVarULong(100).writeFloatLE(delta.x).writeFloatLE(delta.y).writeFloatLE(delta.z).writeZero(5).writeZero(28),
            ),
        )

        /** Hits the player [target] with the item [held] in hotbar [slot], or a bare hand, for 0, as the client says. */
        fun attacks(target: Long, held: Int = 0, slot: Int = 0) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(3).writeVarUInt(0)
                    .writeVarULong(target).writeVarInt(1).writeVarInt(slot).writeByte(0) // The main hand
                    .writeShortLE(held).writeShortLE(if (held == 0) 0 else 1).writeVarUInt(0).writeBoolean(false).writeVarUInt(0).writeByteArray(ByteArray(0))
                    .writeZero(24), // Where they stood, and where they hit
            ),
        )

        /** Uses the item [held] in hotbar [slot] on the entity [target], as milking or feeding it does. */
        fun usesOn(target: Long, held: Int, slot: Int = 0) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(3).writeVarUInt(0)
                    .writeVarULong(target).writeVarInt(0).writeVarInt(slot).writeByte(0)
                    .writeShortLE(held).writeShortLE(1).writeVarUInt(0).writeBoolean(false).writeVarUInt(0).writeByteArray(ByteArray(0))
                    .writeZero(24),
            ),
        )

        /** Uses the item [held], in hotbar slot 0, in the air, as throwing it does. */
        fun throws(held: Int) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(2).writeVarUInt(0)
                    .writeVarInt(1).writeByte(1).writeBlockPos(BlockPos(0, 0, 0)).writeByte(255).writeVarInt(0).writeByte(0).heldItem(held)
                    .writeZero(24) // Where they stood, and where they clicked, which is nowhere
                    .writeVarUInt(0).writeBoolean(false).writeByte(0),
            ),
        )

        /** Lets go of the item [held], in hotbar slot 0, after using it, as loosing a drawn bow does. */
        fun releases(held: Int) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(4).writeVarUInt(0)
                    .writeVarInt(0).writeVarInt(0).heldItem(held).writeZero(12), // Released, from slot 0, where they stood
            ),
        )

        /** Drops the item [held], the one of it in hotbar slot 0, as the drop key does. */
        fun drops(held: Int) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(0).writeVarUInt(2)
                    .writeVarUInt(2).writeBoolean(false).writeBoolean(true).writeVarUInt(0).writeVarUInt(0).heldItem(0).heldItem(held) // Into the world
                    .writeVarUInt(0).writeBoolean(true).writeByte(0).writeBoolean(false).writeVarUInt(0).heldItem(held).heldItem(0), // Out of slot 0
            ),
        )

        /** Clicks the top of the block at [pos], holding the item numbered [held] in hotbar slot 0, from the spawn. */
        fun clicks(pos: BlockPos, held: Int) = sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(2).writeVarUInt(0)
                    .writeVarInt(0).writeByte(1).writeBlockPos(pos).writeByte(1).writeVarInt(0).writeByte(0).heldItem(held)
                    .writeFloatLE(0.5f).writeFloatLE(-61.38f).writeFloatLE(0.5f) // Where they stood
                    .writeFloatLE(0.5f).writeFloatLE(1f).writeFloatLE(0.5f) // Where on the block they clicked
                    .writeVarUInt(world.blockAt(pos)).writeBoolean(true).writeByte(0),
            ),
        )

        private fun packResponse(tag: Int, name: String) =
            ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(8).writeVarUInt(tag).writeString(name))
    }

    /** A tick of showing players to each other, as the server runs it. */
    private fun tick() = clients.forEach { it.session.syncPlayers() }

    @Test
    fun `players and mobs keep their tags, saved as the game saves them`() {
        saved = NbtMap.builder().putList("Tags", NbtType.STRING, listOf("red", "blue")).build()
        val steve = Client(1, "Steve", "1111")
        assertEquals(listOf("red", "blue"), steve.session.tags.toList())
        steve.session.tags += "green"
        steve.session.savePlayer()
        assertEquals(listOf("red", "blue", "green"), assertNotNull(lastSave).getList("Tags", NbtType.STRING))

        val cow = world.addMob(Mob(world.newEntityId(), MobKind.COW, Vec3(3.5f, -63f, 3.5f), 0f))
        cow.tags += "pet"
        val data = savedMob(cow, 1)
        assertEquals(listOf("pet"), data.getList("Tags", NbtType.STRING))
        world.removeMob(cow.id)
        assertEquals(setOf("pet"), world.restoreMob(MobKind.COW, data, Vec3(3.5f, -63f, 3.5f), Vec3(0f, 0f, 0f), game.items).tags)

        // Every entity keeps its tags, and its unique ID, which its scores are kept by.
        val stand = world.addStand(floatArrayOf(5.5f, -63f, 5.5f), 0f)
        stand.tags += "statue"
        val saved = savedStand(stand, 77)
        world.removeStand(stand.id)
        assertTrue(world.restoreActor(saved, game.items))
        val back = world.stands.single()
        assertEquals(setOf("statue"), back.tags)
        assertEquals(77, world.uniqueIdOf(back.id))
        assertEquals(back.id, world.entityIdOf(77))
        val written = world.savedActors(world::uniqueIdOf).values.flatten().single { it.getString("identifier") == "minecraft:armor_stand" }
        assertEquals(77, written.getLong("UniqueID"))
        assertEquals(listOf("statue"), written.getList("Tags", NbtType.STRING))
    }

    @Test
    fun `players see mobs appear, hurt and knock them back with a hit, milk a grown cow and feed one, which falls in love`() {
        val steve = Client(1, "Steve", "1111")
        val cow = world.spawnMob(MobKind.COW, Vec3(1.5f, -63f, 0.5f), random = game.random)
        clients.forEach { it.session.syncMobs() }
        val appeared = steve.received()
        assertEquals(listOf(addMob(cow).encode().toList()), appeared.map { it.toList() })

        steve.session.give(ItemStack(sword))
        steve.received()
        steve.attacks(cow.id, held = SWORD)
        assertEquals(10f - 8f, cow.health)
        assertTrue(cow.velocity.x > 0, "knocked away from Steve")
        val hurt = steve.received()
        assertTrue(hurt.any { it.contentEquals(ActorEvent(cow.id, ActorEvent.HURT, 0).encode()) })
        assertTrue(hurt.any { it.contentEquals(LevelSoundEvent("hurt", cow.eyes, -1, "minecraft:cow", entityId = cow.id).encode()) })

        steve.session.give(ItemStack(bucket))
        steve.usesOn(cow.id, held = BUCKET, slot = 1)
        assertEquals("minecraft:milk_bucket", steve.session.heldStack?.item?.name)
        assertTrue(steve.received().any { it.contentEquals(LevelSoundEvent("milk", cow.eyes, -1, "minecraft:cow", entityId = cow.id).encode()) })

        steve.session.give(ItemStack(wheat, 2))
        steve.usesOn(cow.id, held = WHEAT, slot = 2)
        assertTrue(cow.inLove > 0)
        assertEquals(1, steve.session.heldStack?.count)
        clients.forEach { it.session.syncMobs() }
        assertTrue(steve.received().any { it.contentEquals(ActorEvent(cow.id, ActorEvent.LOVE_HEARTS, 0).encode()) })
        // Fed again, it's still in love, and eats nothing.
        steve.usesOn(cow.id, held = WHEAT, slot = 2)
        assertEquals(1, steve.session.heldStack?.count)
    }

    @Test
    fun `gold handed to a piglin is held up to admire and used up`() {
        world.entities = vanillaData.entities
        val steve = Client(1, "Steve", "1111")
        val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(1.5f, -63f, 0.5f), random = game.random, spawnEvent = "spawn_adult_melee_no_hunting")
        tick()
        clients.forEach { it.session.syncMobs() }
        steve.session.give(ItemStack(goldIngot, 2))
        steve.usesOn(piglin.id, held = GOLD_INGOT)
        assertEquals(1, steve.session.heldStack?.count, "one used up")
        repeat(2) { clients.map { it.session }.tickMobs(game) }
        assertEquals("minecraft:gold_ingot", piglin.offhand?.item?.name, "held up")
    }

    @Test
    fun `a saddle put on a strider doesn't also get the player on it, but another use does`() {
        world.entities = vanillaData.entities
        val steve = Client(1, "Steve", "1111")
        val strider = world.spawnMob(MobKind.STRIDER, Vec3(1.5f, -63f, 0.5f), random = game.random)
        strider.runEvent("spawn_adult")
        tick()
        clients.forEach { it.session.syncMobs() }
        steve.session.give(ItemStack(saddle))
        steve.usesOn(strider.id, held = SADDLE)
        assertTrue(strider.traits.flag(8), "saddled")
        assertNull(steve.session.riding, "not on it yet")
        // Held, the client sends the use again: still not on it.
        steve.usesOn(strider.id, held = 0)
        assertNull(steve.session.riding)
        repeat(20) { clients.map { it.session }.tickMobs(game) }
        steve.usesOn(strider.id, held = 0)
        assertEquals(strider.id, steve.session.riding, "a fresh use gets on")
    }

    @Test
    fun `a player gets on a saddled pig empty handed, which everyone sees, sits on it as it goes, and gets off as their client asks`() {
        world.entities = vanillaData.entities
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        val pig = world.spawnMob(MobKind.PIG, Vec3(1.5f, -63f, 0.5f), random = game.random)
        pig.runEvent("minecraft:on_saddled")
        tick()
        clients.forEach { it.session.syncMobs() }
        steve.received()
        alex.received()

        steve.usesOn(pig.id, held = 0)
        assertEquals(pig.id, steve.session.riding)
        clients.forEach {
            it.session.followVehicle()
            it.session.syncLinks()
        }
        val on = actorLink(pig.id, steve.entityId, on = true).encode()
        assertTrue(steve.received().any { it.contentEquals(on) }, "Steve rides it")
        assertTrue(alex.received().any { it.contentEquals(on) }, "Alex sees him on it")
        // Their eyes are on its seat: 0.63 up, sat 0.4 low.
        assertEquals(-63f + 0.63f + 1.62f - 0.4f, steve.session.position.y, 1e-4f)

        // Once shown, the link isn't sent again.
        clients.forEach { it.session.syncLinks() }
        assertTrue(steve.received().none { it.contentEquals(on) })

        steve.sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(33).writeByte(3).writeVarULong(pig.id)))
        assertNull(steve.session.riding)
        assertEquals(0, pig.riders)
        clients.forEach { it.session.syncLinks() }
        val off = actorLink(pig.id, steve.entityId, on = false).encode()
        assertTrue(steve.received().any { it.contentEquals(off) })
        assertTrue(alex.received().any { it.contentEquals(off) })
    }

    @Test
    fun `a rider asking for their inventory on a tame horse gets its window, saying what its saddle and armour slots take`() {
        world.entities = vanillaData.entities
        val steve = Client(1, "Steve", "1111")
        val horse = world.spawnMob(MobKind.HORSE, Vec3(1.5f, -63f, 0.5f), random = game.random)
        horse.runEvent("minecraft:spawn_tame_adult")
        tick()
        steve.session.syncMobs()
        steve.received()

        steve.usesOn(horse.id, held = 0)
        assertEquals(horse.id, steve.session.riding)
        steve.received()
        steve.sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(33).writeByte(6).writeVarULong(steve.entityId)))
        // UpdateEquip, packet 81, opens the horse screen, type 12.
        val equip = steve.received().first { it[0] == 81.toByte() }
        assertEquals(12, equip[2].toInt())
        val nbt = String(equip, Charsets.ISO_8859_1)
        assertTrue("minecraft:saddle" in nbt && "minecraft:iron_horse_armor" in nbt, "it names the slots' items")
    }

    @Test
    fun `a rider's window on a camel, a donkey and a llama takes their equip slots`() {
        world.entities = vanillaData.entities
        val steve = Client(1, "Steve", "1111")
        for ((kind, event) in listOf(MobKind.CAMEL to "minecraft:spawn_adult", MobKind.DONKEY to "minecraft:spawn_tame_adult", MobKind.LLAMA to "minecraft:spawn_tame_adult")) {
            val mob = world.spawnMob(kind, Vec3(1.5f, -63f, 0.5f), random = game.random)
            mob.runEvent(event)
            tick()
            steve.session.syncMobs()
            steve.received()
            steve.usesOn(mob.id, held = 0)
            assertEquals(mob.id, steve.session.riding, "$kind")
            steve.sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(33).writeByte(6).writeVarULong(steve.entityId)))
            val slot = mob.traits.equippable.first().slot
            assertNotNull(steve.session.inventory.locate(27, slot), "$kind's slot $slot, of ${mob.inventory.size}")
            // Its window is its equip slots alone: no chest yet.
            assertNotNull(steve.session.inventory.locate(27, 0))
            assertNull(steve.session.inventory.locate(7, 1), "$kind")
            steve.session.leaveVehicle(land = false)
            world.removeMob(mob.id)
        }
    }

    @Test
    fun `a full server turns away anyone else who joins, telling them so, until someone leaves`() {
        game.maxPlayers = 1
        val steve = Client(1, "Steve", "1111")

        val alex = Client(2, "Alex", "2222")
        assertFalse(alex.session.isInGame)
        assertContentEquals(Disconnect(Disconnect.Reason.SERVER_FULL, "disconnectionScreen.serverFull").encode(), alex.joining.single())

        steve.session.leave()
        assertTrue(Client(3, "Alex", "2222").session.isInGame)
    }

    @Test
    fun `players in the game are on each other's lists, and appear to those who have their chunk`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        // A moment after each loading screen closes, everyone in the game hears who joined.
        assertTrue(steve.received().isEmpty())
        scheduled.forEach { it() }
        assertEquals(listOf(joined("Steve"), joined("Alex")).map { it.toList() }, steve.received().map { it.toList() })
        assertEquals(listOf(joined("Steve"), joined("Alex")).map { it.toList() }, alex.received().map { it.toList() })

        tick()

        // Each list has both players, the client's own included, before the other appears.
        val (list, added) = steve.received()
        assertEquals(listOf(PLAYER_LIST, ADD_PLAYER), listOf(idOf(list), idOf(added)))
        assertEquals(listOf(PLAYER_LIST, ADD_PLAYER), alex.received().map(::idOf))
        // Alex stands at spawn: their feet on the stone, where moves would give their eyes.
        val feet = positionIn(added)
        assertEquals(-63f, feet.y, 0.001f)
        tick()
        assertTrue(steve.received().isEmpty()) // Nothing changed
    }

    @Test
    fun `players see each other move, sneak, change what they hold and swing`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        steve.received()

        alex.moves(Vec3(2.5f, -61.38f, 3.5f), pitch = 10f, yaw = 90f, inputs = listOf(SNEAKING))
        alex.sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(31).writeVarULong(2).writeZero(8).writeByte(3).writeByte(3).writeByte(0)))
        tick()

        val sneaking = setOf(ActorFlag.BREATHING, ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.CAN_CLIMB, ActorFlag.SHOW_NAME, ActorFlag.ALWAYS_SHOW_NAME, ActorFlag.SNEAKING)
        val expected = listOf(
            MovePlayer(2, Vec3(2.5f, -61.38f, 3.5f), 10f, 90f, 90f, onGround = false),
            SetActorData(2, listOf(flagsItem(sneaking), FloatItem(ActorDataId.HEIGHT, 1.49f))),
            ShowEquipment(2, stack = null, slot = 3),
        )
        assertEquals(expected.map { it.encode().toList() }, steve.received().map { it.toList() })

        alex.received()

        // Swinging at nothing, as when mining.
        alex.sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(44).writeByte(1).writeVarULong(2).writeFloatLE(0f).writeBoolean(true).writeString("mine").writeBoolean(false)))
        assertContentEquals(Animate(Animate.SWING_ARM, 2, swingSource = "mine").encode(), steve.received().single())
        assertTrue(alex.received().isEmpty()) // Their own client already showed it
    }

    @Test
    fun `a player hits another with what they hold, hurting them by it and knocking them away, and the weapon wears`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(2.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(sword))
        alex.received()
        val next = world.newStackId()

        steve.attacks(2, held = SWORD)
        assertEquals(12f, alex.session.vitals.health)
        assertEquals(1, steve.session.heldStack?.damage)
        // The client doesn't foresee the wear, so it's told, under a new stack ID, which it takes notice of.
        assertTrue(steve.received().any { it.contentEquals(InventorySlot(0, ItemStack(sword).withDamage(1), next + 1).encode()) })
        val got = alex.received()
        assertTrue(got.any { it.contentEquals(ActorEvent(2, ActorEvent.HURT, DamageCause.ATTACK.id).encode()) })
        assertTrue(got.any { it.contentEquals(SetActorMotion(2, Vec3(0.45f, 0.3608f, 0f)).encode()) })

        // Straight after, in the grace, a hit no harder does nothing.
        steve.attacks(2, held = SWORD)
        assertEquals(12f, alex.session.vitals.health)
    }

    @Test
    fun `a player sneaking with a shield raises it, which blocks hits from in front once it's up, wearing for it and knocking the hitter back`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.session.give(ItemStack(shield))
        // East of Steve, facing west, toward him.
        alex.moves(Vec3(2.5f, -61.38f, 0.5f), yaw = 90f, inputs = listOf(SNEAKING))
        steve.session.give(ItemStack(sword))
        tick()
        steve.received()
        alex.session.tickHealth()
        tick()
        assertTrue(steve.received().any { it.contentEquals(SetActorData(2, listOf(secondFlagsItem(setOf(ActorFlag.BLOCKING)))).encode()) })

        // Only just up, it doesn't block yet.
        steve.attacks(2, held = SWORD)
        assertEquals(12f, alex.session.vitals.health)

        // A quarter of a second on, and after the grace from that hit, it does.
        repeat(10) { alex.session.tickHealth() }
        val health = alex.session.vitals.health
        steve.received()
        alex.received()
        val next = world.newStackId()
        steve.attacks(2, held = SWORD)
        assertEquals(health, alex.session.vitals.health)
        assertEquals(8, alex.session.heldStack?.damage)
        assertTrue(alex.received().any { it.contentEquals(InventorySlot(0, ItemStack(shield).withDamage(8), next + 1).encode()) })
        val got = steve.received()
        assertTrue(got.any { it.contentEquals(SetActorMotion(1, Vec3(-0.45f, 0.3608f, 0f)).encode()) })
        assertTrue(got.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.SHIELD_BLOCK, alex.session.position, -1).encode()) })
    }

    @Test
    fun `a shield doesn't cover hits from behind, and an axe's hit disables it for five seconds`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.session.give(ItemStack(shield))
        // East of Steve, facing east, away from him.
        alex.moves(Vec3(2.5f, -61.38f, 0.5f), yaw = -90f, inputs = listOf(SNEAKING))
        steve.session.give(ItemStack(axe))
        tick()
        repeat(10) { alex.session.tickHealth() }
        steve.attacks(2, held = AXE)
        assertEquals(14f, alex.session.vitals.health)

        // Facing him, the shield blocks the axe once, wearing for it, and is disabled.
        alex.moves(Vec3(2.5f, -61.38f, 0.5f), yaw = 90f, inputs = listOf(SNEAKING))
        repeat(10) { alex.session.tickHealth() }
        alex.received()
        val health = alex.session.vitals.health
        steve.attacks(2, held = AXE)
        assertEquals(health, alex.session.vitals.health)
        assertEquals(6, alex.session.heldStack?.damage)
        assertTrue(alex.received().any { it.contentEquals(PlayerStartItemCooldown("shield", 100).encode()) })

        // Down, it lets the next hit through.
        steve.attacks(2, held = AXE)
        assertEquals(health - 6f, alex.session.vitals.health)
    }

    @Test
    fun `armour with Thorns pricks whoever hurts its wearer, knocking them back, wearing for it, and may kill them`() {
        // Everyone wears a helmet with seven levels of Thorns, which prick every time.
        val thorny = ItemStack(helmet).withEnchantments(listOf(EnchantmentLevel(THORNS, 7)))
        saved = NbtMap.builder().putList("Armor", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(thorny, 0))).build()
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(2.5f, -61.38f, 0.5f))
        tick()
        steve.received()
        alex.received()
        val next = world.newStackId()

        steve.attacks(2)
        // Between 1 and 5, less a little for Steve's own helmet.
        val pricked = 20f - steve.session.vitals.health
        assertTrue(pricked > 0.9f && pricked < 5f, "Steve lost $pricked")
        val got = steve.received()
        assertTrue(got.any { it.contentEquals(SetActorMotion(1, Vec3(-0.45f, 0.3608f, 0f)).encode()) })
        assertTrue(got.any { it.contentEquals(ActorEvent(1, ActorEvent.HURT, DamageCause.THORNS.id).encode()) })
        assertTrue(got.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.THORNS, steve.session.position, -1).encode()) })
        // The hit wears Alex's helmet a use, and the prick two more.
        assertTrue(alex.received().any { it.contentEquals(InventorySlot(0, thorny.withDamage(3), next + 2, ARMOUR_WINDOW).encode()) })

        repeat(10) { steve.session.tickHealth() }
        repeat(10) { alex.session.tickHealth() }
        steve.session.vitals.health = 0.5f
        steve.attacks(2)
        assertTrue(steve.session.dead)
        assertTrue(steve.received().any { it.contentEquals(DeathInfo("death.attack.thorns", listOf("Steve", "Alex")).encode()) })
    }

    @Test
    fun `a fall counts from the highest the player got, so going back up, as a Riptide launch does, starts it over`() {
        val steve = Client(1, "Steve", "1111")
        // Ten blocks down, launched four back up, then fourteen down to the ground.
        steve.moves(Vec3(0.5f, -41.38f, 0.5f))
        steve.moves(Vec3(0.5f, -51.38f, 0.5f))
        steve.moves(Vec3(0.5f, -47.38f, 0.5f), delta = Vec3(0f, 1f, 0f))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), inputs = listOf(VERTICAL_COLLISION))

        assertEquals(9f, steve.session.vitals.health, "hurt by the fourteen blocks, but the first three")
    }

    @Test
    fun `a mace's hit from a fall smashes, harder for the fall, which then does the wielder no harm, and Wind Burst launches them back up`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(2.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(mace).withEnchantments(listOf(EnchantmentLevel(WIND_BURST, 1))))

        // Six blocks down, Steve smashes Alex in the air for 6, 18 more for the fall, and half again, critically.
        steve.moves(Vec3(0.5f, -55.38f, 0.5f))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f))
        steve.received()
        steve.attacks(2, held = MACE)
        assertTrue(alex.session.dead)
        val got = steve.received()
        assertTrue(got.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.MACE_SMASH_AIR, alex.session.position, -1).encode()) })
        assertTrue(got.any { it.contentEquals(SetActorMotion(1, Vec3(0f, 1.2f, 0f)).encode()) })

        // Landing, the six blocks he fell do him no harm.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), inputs = listOf(VERTICAL_COLLISION))
        assertEquals(20f, steve.session.vitals.health)
    }

    @Test
    fun `a snowball flies at whoever it's thrown at, and knocks them back, hurting them by nothing`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(4.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(snowball, 2))
        alex.received()

        // Steve, at the spawn, throws east, at Alex.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(SNOWBALL)
        assertEquals(1, steve.session.heldStack?.count)
        val thrown = world.projectiles.single()
        // Both hear the snowball's own throw, from Steve's hand, a little under his eyes and ahead of him.
        val throwSound = LevelSoundEvent(LevelSoundEvent.THROW, Vec3(0.65f, -61.38f - 0.2f, 0.5f), -1, entityType = "minecraft:snowball", entityId = thrown.id)
        assertTrue(alex.received().any { it.contentEquals(throwSound.encode()) })
        assertTrue(steve.received().any { it.contentEquals(throwSound.encode()) })
        repeat(3) { clients.map { it.session }.flyProjectiles(game) }

        assertTrue(thrown !in world.projectiles)
        assertEquals(20f, alex.session.vitals.health)
        val got = alex.received()
        assertTrue(got.any { it.contentEquals(ActorEvent(2, ActorEvent.HURT, DamageCause.PROJECTILE.id).encode()) })
        assertTrue(got.any { it.contentEquals(SetActorMotion(2, Vec3(0.45f, 0.3608f, 0f)).encode()) })
    }

    @Test
    fun `a blaze's fireball hurts whoever it hits by five and sets them alight, llama spit by one without knocking them back, and a shulker's bullet lifts them`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(4.5f, -61.38f, 0.5f))
        tick()
        alex.received()
        val players = clients.map { it.session }

        world.spawnProjectile(ProjectileKind.SMALL_FIREBALL, thrower = 99, Vec3(2.5f, -62.5f, 0.5f), Vec3(1.3f, 0f, 0f))
        repeat(3) { players.flyProjectiles(game) }
        assertEquals(15f, alex.session.vitals.health)
        assertTrue(alex.session.vitals.fireTicks > 0, "alight")
        alex.session.vitals.fireTicks = 0
        assertTrue(motionsOf(alex.received(), 2).isNotEmpty(), "knocked back")

        repeat(20) { alex.session.tickHealth() }
        world.spawnProjectile(ProjectileKind.LLAMA_SPIT, thrower = 99, Vec3(2.5f, -62.5f, 0.5f), Vec3(1.5f, 0f, 0f))
        val before = alex.session.vitals.health
        repeat(3) { players.flyProjectiles(game) }
        assertEquals(before - 1f, alex.session.vitals.health)
        assertTrue(motionsOf(alex.received(), 2).isEmpty(), "not knocked back")

        repeat(20) { alex.session.tickHealth() }
        world.spawnProjectile(ProjectileKind.SHULKER_BULLET, thrower = 99, Vec3(2.5f, -62.5f, 0.5f), Vec3(0.4f, 0f, 0f), target = 2)
        repeat(10) { players.flyProjectiles(game) }
        assertTrue(alex.received().any { it.contentEquals(MobEffect(2, MobEffect.ADD, Effect.LEVITATION, 0, 200).encode()) }, "lifted for ten seconds")
        assertTrue(world.projectiles.isEmpty())

        // One that kills them doesn't set their body burning after.
        repeat(20) { alex.session.tickHealth() }
        alex.session.vitals.health = 3f
        world.spawnProjectile(ProjectileKind.SMALL_FIREBALL, thrower = 99, Vec3(2.5f, -62.5f, 0.5f), Vec3(1.3f, 0f, 0f))
        repeat(3) { players.flyProjectiles(game) }
        assertTrue(alex.session.dead)
        assertEquals(0, alex.session.vitals.fireTicks, "not burning")
    }

    @Test
    fun `a ghast's fireball explodes where it hits, a hit turns it back as fast as it came, and a hit breaks a shulker's bullet`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(6.5f, -61.38f, 0.5f))
        tick()
        alex.received()
        val players = clients.map { it.session }

        // Hit, Alex takes its six; its blast, the same moment, can't hurt him more just after.
        world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(3.5f, -62.5f, 0.5f), Vec3(1.6f, 0f, 0f))
        repeat(3) { players.flyProjectiles(game) }
        assertEquals(14f, alex.session.vitals.health)
        // Its blast throws him back, the last push he's given, as its impact has none of its own.
        val pushed = motionsOf(alex.received(), 2).last()
        assertTrue(pushed.x > 0.2f, "blown east: $pushed")
        // One that hits Steve, beside him, blows up, which hurts him too.
        repeat(20) { alex.session.tickHealth() }
        alex.session.vitals.health = 20f
        steve.moves(Vec3(0.5f, -61.38f, 0.5f))
        alex.moves(Vec3(0.5f, -61.38f, 1.6f))
        world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(-3.5f, -63f, 0.5f), Vec3(1.6f, 0f, 0f))
        repeat(3) { players.flyProjectiles(game) }
        assertEquals(14f, steve.session.vitals.health, "hit")
        assertTrue(alex.session.vitals.health < 20f, "hurt by the blast: ${alex.session.vitals.health}")

        // Steve, facing west, hits one flying at him, which flies back west a block a tick, as his.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = 90f)
        val fireball = world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(2.5f, -61f, 0.5f), Vec3(-1.6f, 0f, 0f))
        steve.attacks(fireball.id)
        assertEquals(1L, fireball.thrower)
        assertEquals(-1f, fireball.velocity.x, 1e-4f)

        val bullet = world.spawnProjectile(ProjectileKind.SHULKER_BULLET, thrower = 99, Vec3(2.5f, -61f, 0.5f), Vec3(-0.4f, 0f, 0f), target = 1)
        steve.received()
        steve.attacks(bullet.id)
        assertTrue(bullet !in world.projectiles, "broken")
        assertTrue(steve.received().any { it.contentEquals(LevelEvent(LevelEvent.PARTICLES_CRIT, bullet.position, 15).encode()) }, "in crit sparks")
    }

    @Test
    fun `a ghast's fireball a player turned back kills a ghast outright, but a ghast's own doesn't`() {
        Client(1, "Steve", "1111")
        tick()
        val players = clients.map { it.session }
        val ghast = world.spawnMob(MobKind.GHAST, Vec3(10.5f, -55f, 0.5f))
        world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(6.5f, -53f, 0.5f), Vec3(1f, 0f, 0f))
        repeat(5) { players.flyProjectiles(game) }
        assertFalse(ghast.dead, "another ghast's doesn't")
        val other = world.spawnMob(MobKind.GHAST, Vec3(10.5f, -55f, 20.5f))
        world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 1, Vec3(6.5f, -53f, 20.5f), Vec3(1f, 0f, 0f))
        repeat(5) { players.flyProjectiles(game) }
        assertTrue(other.dead, "one turned back by a player does")
    }

    @Test
    fun `a swing through a ghast's fireball turns it back though the client didn't say it hit it, and one well off it doesn't`() {
        val steve = Client(1, "Steve", "1111")
        tick()
        // Facing west, at a fireball two blocks off, coming at him.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = 90f)
        val fireball = world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(-1.5f, -61.6f, 0.5f), Vec3(1f, 0f, 0f))
        steve.sends(Animate(Animate.SWING_ARM, 1, swingSource = "attack").encode())
        assertEquals(1L, fireball.thrower, "turned back")
        assertEquals(-1f, fireball.velocity.x, 1e-4f)

        // Facing east, away from one coming at him from the west, it isn't.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        val other = world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(-1.5f, -61.6f, 3.5f), Vec3(1f, 0f, 0f))
        steve.sends(Animate(Animate.SWING_ARM, 1, swingSource = "attack").encode())
        assertEquals(99L, other.thrower)
    }

    @Test
    fun `a thrown bottle o' enchanting breaks into three to eleven experience`() {
        val steve = Client(1, "Steve", "1111")
        tick()
        world.spawnProjectile(ProjectileKind.XP_BOTTLE, thrower = 1, Vec3(3.5f, -62.9f, 0.5f), Vec3(0f, -0.5f, 0f))
        repeat(3) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(world.projectiles.isEmpty())
        assertTrue(world.orbs.sumOf { it.value } in 3..11, "${world.orbs.map { it.value }}")
    }

    @Test
    fun `a fishing rod casts a hook with the bobber's own throw, not an eye of ender's, and reels it back in`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        steve.session.give(ItemStack(rod))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        alex.received()
        steve.throws(FISHING_ROD_ID)
        val hook = world.hooks.single()
        val cast = LevelSoundEvent(LevelSoundEvent.THROW, hook.at, -1, entityType = "minecraft:fishing_hook", entityId = hook.id)
        assertTrue(alex.received().any { it.contentEquals(cast.encode()) }, "Alex hears the bobber's throw")
        assertTrue(steve.received().any { it.contentEquals(cast.encode()) })
        // A use in the same tick is the same use; the next tick's reels in.
        world.gameTime++
        steve.throws(FISHING_ROD_ID)
        assertTrue(world.hooks.isEmpty(), "reeled in")
    }

    @Test
    fun `a wind charge hurts whoever it hits by a point, and bursts, blowing them back, and its thrower waits half a second to throw another`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(3.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(windCharge, 3))
        steve.received()
        alex.received()

        // Steve, at the spawn, throws east, at Alex, then straight away again, which waits.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(WIND_CHARGE)
        steve.throws(WIND_CHARGE)
        assertEquals(2, steve.session.heldStack?.count)
        assertTrue(steve.received().any { it.contentEquals(PlayerStartItemCooldown("wind_charge", 10).encode()) })
        val thrown = world.projectiles.single()
        repeat(3) { clients.map { it.session }.flyProjectiles(game) }

        assertTrue(thrown !in world.projectiles)
        assertEquals(19f, alex.session.vitals.health)
        val got = alex.received()
        assertTrue(got.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.WIND_CHARGE_BURST, thrown.position, -1).encode()) })
        // Bursting level with his eyes, at his front, it blows him straight back, east, by a little over a quarter of its knockback.
        val blown = motionsOf(got, 2)
        assertEquals(2, blown.size, "knocked back by the hit, and blown back by the burst")
        assertEquals(0.34f, blown.last().x, 0.01f)
        assertEquals(0f, blown.last().y)
        assertTrue(motionsOf(steve.received(), 1).isEmpty(), "Steve's out of its reach")
    }

    @Test
    fun `a wind charge thrown at the ground underfoot launches the player, and the fall they'd made does them no harm`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(windCharge))
        // Ten blocks down, a block above the ground, throwing straight down.
        steve.moves(Vec3(0.5f, -50.38f, 0.5f))
        steve.moves(Vec3(0.5f, -60.38f, 0.5f), pitch = 90f)
        steve.received()
        steve.throws(WIND_CHARGE)
        repeat(2) { clients.map { it.session }.flyProjectiles(game) }

        val launched = motionsOf(steve.received(), 1).single()
        assertTrue(launched.y > 0.6f && launched.x == 0f && launched.z == 0f, "straight up: $launched")
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), pitch = 90f, inputs = listOf(VERTICAL_COLLISION))
        assertEquals(20f, steve.session.vitals.health)
    }

    @Test
    fun `a wind charge thrown down while falling carries the fall with it, outruns its thrower, and spares them the fall`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(windCharge))
        // Falling a block and six tenths a tick, twenty blocks down, three blocks and seven tenths above the ground, throwing straight down.
        steve.moves(Vec3(0.5f, -37.68f, 0.5f))
        steve.moves(Vec3(0.5f, -57.68f, 0.5f), pitch = 90f, delta = Vec3(0f, -1.6f, 0f))
        steve.throws(WIND_CHARGE)
        val charge = world.projectiles.single()
        assertEquals(-3.1f, charge.velocity.y, 1e-5f)

        clients.map { it.session }.flyProjectiles(game)
        steve.moves(Vec3(0.5f, -59.28f, 0.5f), pitch = 90f, delta = Vec3(0f, -1.65f, 0f))
        clients.map { it.session }.flyProjectiles(game)
        assertTrue(charge !in world.projectiles, "it burst on the ground first")
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), pitch = 90f, inputs = listOf(VERTICAL_COLLISION))
        assertEquals(20f, steve.session.vitals.health)
    }

    @Test
    fun `a snowball thrown on the ground carries the thrower's movement across, but not their weight`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(snowball))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f, inputs = listOf(VERTICAL_COLLISION), delta = Vec3(0f, -0.0784f, 0.2f))
        steve.throws(SNOWBALL)
        val thrown = world.projectiles.single()
        assertEquals(1.5f, thrown.velocity.x, 1e-5f)
        assertEquals(0f, thrown.velocity.y, 1e-5f)
        assertEquals(0.2f, thrown.velocity.z, 1e-5f)
    }

    @Test
    fun `a wind charge hit turns back the way the hitter looks, as theirs, and hurts whoever threw it`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        // Far enough east for it to be hit back, facing west.
        alex.moves(Vec3(17.5f, -61.38f, 0.5f), yaw = 90f)
        tick()
        steve.session.give(ItemStack(windCharge))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(WIND_CHARGE)
        val charge = world.projectiles.single()
        repeat(10) { clients.map { it.session }.flyProjectiles(game) }

        alex.attacks(charge.id)
        assertEquals(2, charge.thrower)
        assertEquals(-1f, charge.velocity.x)
        assertEquals(0f, charge.velocity.z, 1e-6f)
        repeat(16) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(charge !in world.projectiles)
        assertEquals(19f, steve.session.vitals.health)
        assertEquals(20f, alex.session.vitals.health)
    }

    @Test
    fun `a splash potion bursts on whoever it hits, giving them all of its effects, and those near less, the further off`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(2.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(splashPotion, aux = SWIFTNESS))
        steve.received()
        alex.received()

        // Steve, at the spawn, throws east, at Alex, two blocks off.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(SPLASH_POTION)
        assertNull(steve.session.heldStack)
        val thrown = world.projectiles.single()
        repeat(5) { clients.map { it.session }.flyProjectiles(game) }

        assertTrue(thrown !in world.projectiles)
        val toAlex = alex.received()
        assertTrue(toAlex.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.GLASS, thrown.position, -1).encode()) })
        assertEquals(mapOf(Effect.SPEED to 3600), effectsGiven(toAlex, 2), "all of it, on whoever it hit")
        val steveGot = effectsGiven(steve.received(), 1).getValue(Effect.SPEED)
        assertTrue(steveGot in 1000..2500, "a couple of blocks off, about half: $steveGot")
    }

    @Test
    fun `a ghast's fireball is shown in flames, and three ticks ahead, so the client draws it where it is`() {
        val steve = Client(1, "Steve", "1111")
        tick()
        val fireball = world.spawnProjectile(ProjectileKind.FIREBALL, thrower = 99, Vec3(20.5f, -55f, 0.5f), Vec3(1.6f, 0f, 0f))
        steve.received()
        steve.session.syncProjectiles()
        val shown = AddProjectile(fireball.id, "minecraft:fireball", 99, fireball.position, fireball.velocity, fireball.pitch, fireball.yaw, setOf(ActorFlag.ON_FIRE), width = 1f, height = 1f)
        assertTrue(steve.received().any { it.contentEquals(shown.encode(GameVersion.OLDEST)) }, "in flames")
        clients.map { it.session }.flyProjectiles(game)
        steve.session.syncProjectiles()
        // Three ticks on, gaining speed: from 22.1, 1.615, 1.6293 and 1.6428 further.
        assertEquals(26.987f, fireball.ahead().x, 1e-3f)
        assertTrue(steve.received().any { it.contentEquals(MoveActorAbsolute(fireball.id, fireball.ahead(), onGround = false, pitch = fireball.pitch, yaw = fireball.yaw).encode()) }, "shown three ticks ahead")
    }

    @Test
    fun `a lingering potion splashes nobody, but leaves a cloud that gives a quarter of it to whoever's in it`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(lingeringPotion, aux = SWIFTNESS))
        // Straight down, at Steve's feet.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), pitch = 90f)
        steve.throws(LINGERING_POTION)
        val thrown = world.projectiles.single()
        steve.received()
        steve.session.syncProjectiles()
        val bottle = AddProjectile(thrown.id, "minecraft:lingering_potion", 1, thrown.position, thrown.velocity, thrown.pitch, thrown.yaw, setOf(ActorFlag.LINGERING), bottle = SWIFTNESS)
        assertTrue(steve.received().any { it.contentEquals(bottle.encode(GameVersion.OLDEST)) }, "shown as a lingering potion of swiftness")
        repeat(5) { clients.map { it.session }.flyProjectiles(game) }
        val cloud = world.clouds.single()
        steve.session.syncClouds()
        val shown = steve.received()
        assertTrue(effectsGiven(shown, 1).isEmpty(), "no splash")
        assertTrue(shown.any { it.contentEquals(AddEffectCloud(cloud.id, cloud.position, 3f, 0xFF33EBFF.toInt()).encode(GameVersion.OLDEST)) })

        repeat(10) { clients.map { it.session }.tickClouds(game) }
        assertEquals(mapOf(Effect.SPEED to 900), effectsGiven(steve.received(), 1))
    }

    @Test
    fun `a splash of water puts out whoever's burning near where it lands`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(splashPotion, aux = 0))
        steve.session.vitals.fireTicks = 100
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), pitch = 90f)
        steve.throws(SPLASH_POTION)
        repeat(5) { clients.map { it.session }.flyProjectiles(game) }
        assertEquals(0, steve.session.vitals.fireTicks)
    }

    /** The effects [packets] give the entity [entityId], by number, and for how long. */
    private fun effectsGiven(packets: List<ByteArray>, entityId: Long) = packets.mapNotNull { packet ->
        val buffer = Unpooled.wrappedBuffer(packet)
        if (buffer.readVarUInt() != MOB_EFFECT || buffer.readVarULong() != entityId || buffer.readByte().toInt() != MobEffect.ADD) return@mapNotNull null
        val effect = buffer.readVarInt()
        buffer.readVarInt() // Amplifier
        buffer.readBoolean() // Particles
        effect to buffer.readVarInt()
    }.toMap()

    /** The motions [packets] set on the entity [entityId]. */
    private fun motionsOf(packets: List<ByteArray>, entityId: Long) = packets.mapNotNull { packet ->
        val buffer = Unpooled.wrappedBuffer(packet)
        if (buffer.readVarUInt() != SET_ACTOR_MOTION || buffer.readVarULong() != entityId) return@mapNotNull null
        Vec3(buffer.readFloatLE(), buffer.readFloatLE(), buffer.readFloatLE())
    }

    @Test
    fun `an ender pearl takes whoever threw it where it lands, hurting them as a fall does, and they wait a second to throw another`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(enderPearl, 2))
        steve.received()

        // Straight down, onto the stone.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), pitch = 90f)
        steve.throws(ENDER_PEARL)
        assertTrue(steve.received().any { it.contentEquals(PlayerStartItemCooldown("ender_pearl", 20).encode()) })
        // Not another straight after.
        steve.throws(ENDER_PEARL)
        val pearl = world.projectiles.single()
        repeat(3) { clients.map { it.session }.flyProjectiles(game) }

        assertTrue(world.projectiles.isEmpty())
        assertEquals(15f, steve.session.vitals.health)
        // His feet where it landed, just above the stone.
        assertEquals(pearl.position.y + PLAYER_EYE_HEIGHT, steve.session.position.y, 0.001f)
    }

    @Test
    fun `a bow drawn and let go shoots an arrow as hard as it was drawn, which hurts whoever it hits, and is used up as the bow wears`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(8.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(bow))
        steve.session.give(ItemStack(arrow, 2))

        // Steve, at the spawn, draws east, at Alex, for a second, all the way.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(BOW)
        repeat(20) { steve.session.tickHealth() }
        steve.releases(BOW)
        assertEquals(1, steve.session.clearItems(0) { it.item == arrow })
        assertEquals(1, steve.session.heldStack?.damage)
        val shot = world.projectiles.single()
        assertTrue(shot.arrow!!.critical)
        repeat(4) { clients.map { it.session }.flyProjectiles(game) }

        assertTrue(shot !in world.projectiles)
        val lost = 20f - alex.session.vitals.health
        assertTrue(lost in 6f..10f, "Alex lost $lost")
        assertTrue(alex.received().any { it.contentEquals(ActorEvent(2, ActorEvent.HURT, DamageCause.ARROW.id).encode()) })
    }

    /** Steve raises his spear facing Alex, both run at each other, and the hurt Alex took. */
    private fun spearCharge(pvp: Boolean = true): Float {
        world.rules.set("pvp", pvp)
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.moves(Vec3(0.5f, -61.38f, 0.5f))
        alex.moves(Vec3(0.5f, -61.38f, 10.5f))
        tick()
        steve.session.give(ItemStack(spear))
        steve.throws(SPEAR)
        val sessions = clients.map { it.session }
        // Still, through the spear's wind-up: Alex is out of reach.
        repeat(15) { sessions.tickCharges() }
        assertEquals(20f, alex.session.vitals.health)
        for (step in 1..12) {
            steve.moves(Vec3(0.5f, -61.38f, 0.5f + 0.28f * step), delta = Vec3(0f, 0f, 0.28f))
            alex.moves(Vec3(0.5f, -61.38f, 10.5f - 0.28f * step), yaw = 180f, delta = Vec3(0f, 0f, -0.28f))
            sessions.tickCharges()
            if (alex.session.vitals.health < 20f) break
        }
        return 20f - alex.session.vitals.health
    }

    @Test
    fun `a raised spear charged at a player hurts them by how fast the two close, and wears`() {
        val lost = spearCharge()
        // 11.2 blocks a second closing: the iron spear's multiplier of that, floored, and the player's 1.
        val multiplier = KineticWeapon.of(spear.components)!!.multiplier
        assertEquals(kotlin.math.floor(multiplier * 11.2f) + 1f, lost, 0.01f)
        assertEquals(1, clients.first().session.heldStack?.damage)
    }

    @Test
    fun `a spear charge leaves players be with pvp off`() {
        assertEquals(0f, spearCharge(pvp = false))
    }

    @Test
    fun `a spear let go charges no more`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.moves(Vec3(0.5f, -61.38f, 0.5f))
        alex.moves(Vec3(0.5f, -61.38f, 10.5f))
        tick()
        steve.session.give(ItemStack(spear))
        steve.throws(SPEAR)
        steve.releases(SPEAR)
        val sessions = clients.map { it.session }
        repeat(15) { sessions.tickCharges() }
        for (step in 1..12) {
            alex.moves(Vec3(0.5f, -61.38f, 10.5f - 0.28f * step), yaw = 180f, delta = Vec3(0f, 0f, -0.28f))
            sessions.tickCharges()
        }
        assertEquals(20f, alex.session.vitals.health)
    }

    @Test
    fun `a bow dropped while it's drawn drops as gently as anything, and is drawn no more, back in hand`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(bow))
        steve.session.give(ItemStack(arrow, 2))
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(BOW)
        repeat(20) { steve.session.tickHealth() }

        steve.drops(BOW)
        val dropped = world.items.single()
        val speed = dropped.velocity.let { sqrt(it.x * it.x + it.z * it.z) }
        assertTrue(speed < 0.5f, "it left their hand at $speed blocks a tick")

        steve.session.give(ItemStack(bow))
        steve.releases(BOW)
        assertTrue(world.projectiles.isEmpty(), "letting go of the bow they took up again shoots nothing")
    }

    @Test
    fun `a crossbow loads a firework rocket from the offhand, firing it slowly for three times the wear, through whoever's in its way, to burst once it's flown`() {
        val star = NbtMap.builder().putByte("FireworkType", 1).putBoolean("FireworkFlicker", false).build()
        val rocket = ItemStack(firework).copy(
            nbt = NbtMap.builder().putCompound("Fireworks", NbtMap.builder().putByte("Flight", 1).putList("Explosions", NbtType.COMPOUND, listOf(star)).build()).build(),
        )
        saved = NbtMap.builder()
            .putList("Inventory", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(ItemStack(crossbow), 0)))
            .putList("Offhand", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(rocket, 0)))
            .build()
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(6.5f, -61.38f, 0.5f))
        tick()

        // Steve, at the spawn, loads, then fires east, at Alex, six blocks off.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(CROSSBOW)
        repeat(25) { steve.session.tickHealth() }
        val charged = steve.session.heldStack!!.nbt.getCompound("chargedItem")
        assertEquals("minecraft:firework_rocket", charged.getString("Name"))
        assertEquals(rocket.nbt, charged.getCompound("tag"))
        steve.throws(CROSSBOW)
        val shot = world.projectiles.single()
        assertEquals(ProjectileKind.FIREWORK, shot.kind)
        assertEquals(0.5f, shot.velocity.x, 1e-5f)
        assertEquals(rocket.nbt, shot.item?.nbt)
        assertEquals(3, steve.session.heldStack?.damage)
        val shotFrom = Vec3(0.5f, -61.38f - 0.15f, 0.5f)
        assertTrue(alex.received().any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.LAUNCH, shotFrom, -1, entityType = "minecraft:fireworks_rocket").encode()) })
        alex.session.syncProjectiles()
        // The client takes the rocket's flight and stars, as its item's NBT has them, and hears it go.
        val flying = AddProjectile(shot.id, "minecraft:fireworks_rocket", 1, shot.position, shot.velocity, shot.pitch, shot.yaw, firework = rocket.nbt)
        val launched = alex.received()
        assertTrue(launched.any { it.contentEquals(flying.encode(GameVersion.OLDEST)) }, "shown as the rocket it is")
        repeat(19) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(shot in world.projectiles && shot.position.x > 7f, "through Alex, at ${shot.position}")

        repeat(13) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(shot !in world.projectiles)
        val got = alex.received()
        assertTrue(got.any { it.contentEquals(ActorEvent(shot.id, ActorEvent.FIREWORKS_EXPLODE, 0).encode()) })
        assertTrue(got.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.LARGE_BLAST, shot.position, -1, entityType = "minecraft:fireworks_rocket").encode()) })
        assertTrue(shot.position.x in 10f..17f, "a dozen blocks or so off, at ${shot.position}")
        assertEquals(20f, alex.session.vitals.health, "too far off by then")
    }

    @Test
    fun `a firework rocket's burst hurts whoever's near, the less the further off, but nobody in peace`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(2.5f, -61.38f, 0.5f))
        tick()
        val star = NbtMap.builder().putByte("FireworkType", 0).putBoolean("FireworkFlicker", false).build()
        val rocket = ItemStack(firework).copy(
            nbt = NbtMap.builder().putCompound("Fireworks", NbtMap.builder().putByte("Flight", 1).putList("Explosions", NbtType.COMPOUND, listOf(star)).build()).build(),
        )

        // Bursting at once, at the height of Alex's feet, two blocks from him.
        world.spawnProjectile(ProjectileKind.FIREWORK, thrower = 1, Vec3(0.5f, -63f, 0.5f), Vec3(0f, 0f, 0f), item = rocket, fuse = 0)
        clients.map { it.session }.flyProjectiles(game)
        assertEquals(20f - 7f * kotlin.math.sqrt(0.6f), alex.session.vitals.health, 1e-4f)
        assertEquals(13f, steve.session.vitals.health, "right on Steve, all seven")

        world.difficulty = Difficulty.PEACEFUL
        repeat(20) { alex.session.tickHealth() }
        val health = alex.session.vitals.health
        world.spawnProjectile(ProjectileKind.FIREWORK, thrower = 1, Vec3(0.5f, -63f, 0.5f), Vec3(0f, 0f, 0f), item = rocket, fuse = 0)
        clients.map { it.session }.flyProjectiles(game)
        assertEquals(health, alex.session.vitals.health)
    }

    @Test
    fun `a firework rocket used on the ground launches from there, climbing faster and faster, to burst in the air once it's flown`() {
        val steve = Client(1, "Steve", "1111")
        val star = NbtMap.builder().putByte("FireworkType", 0).putBoolean("FireworkFlicker", true).build()
        steve.session.give(
            ItemStack(firework).copy(nbt = NbtMap.builder().putCompound("Fireworks", NbtMap.builder().putByte("Flight", 1).putList("Explosions", NbtType.COMPOUND, listOf(star)).build()).build()),
        )
        steve.received()

        // On top of the stone four blocks east.
        steve.clicks(BlockPos(4, -64, 0), held = FIREWORK)
        val launched = world.projectiles.single()
        assertTrue(launched.climbs)
        assertEquals(4.5f, launched.position.x, 0.01f)
        assertEquals(-62.85f, launched.position.y, 1e-4f)
        assertNull(steve.session.heldStack, "used up")
        assertTrue(steve.received().any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.LAUNCH, launched.position, -1, entityType = "minecraft:fireworks_rocket").encode()) })

        repeat(10) { clients.map { it.session }.flyProjectiles(game) }
        assertEquals(0.45f, launched.velocity.y, 1e-5f)
        assertTrue(launched.position.y > -60.5f, "climbing, at ${launched.position}")
        steve.received()
        repeat(22) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(launched !in world.projectiles)
        val burst = steve.received()
        assertTrue(burst.any { it.contentEquals(ActorEvent(launched.id, ActorEvent.FIREWORKS_EXPLODE, 0).encode()) })
        assertTrue(burst.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.TWINKLE, launched.position, -1, entityType = "minecraft:fireworks_rocket").encode()) })
    }

    @Test
    fun `a crossbow loads once it's held long enough, fires a critical arrow on the next use, straight away, and loads again held down after`() {
        val steve = Client(1, "Steve", "1111")
        val stackId = world.newStackId() + 1
        steve.session.give(ItemStack(crossbow))
        steve.session.give(ItemStack(arrow, 3))
        steve.received()

        // The client uses it once, and holds it: it loads a second and a quarter on, with no more word from the client.
        steve.throws(CROSSBOW)
        repeat(25) { steve.session.tickHealth() }
        assertTrue(steve.session.heldStack!!.nbt.containsKey("chargedItem"))
        // Loaded, under the stack's own ID, then done charging, then done using it, as Mojang's server says, with nothing
        // of it after, so the client stops drawing it back while use is held down.
        val loaded = steve.received().map { it.toList() }
        val slot = loaded.indexOf(InventorySlot(0, steve.session.heldStack, stackId).encode().toList())
        assertTrue(slot >= 0 && loaded.getOrNull(slot + 1) == ActorEvent(1, ActorEvent.FINISHED_CHARGING_ITEM, 0).encode().toList(), "the crossbow loaded, then done charging")
        assertEquals(CompletedUsingItem(crossbow.runtimeId, CompletedUsingItem.LOADED_CROSSBOW).encode().toList(), loaded.getOrNull(slot + 2), "then done using it")
        assertEquals(slot, loaded.lastIndexOf(InventorySlot(0, steve.session.heldStack, stackId).encode().toList()), "and not again")
        assertEquals(2, steve.session.clearItems(0) { it.item == arrow })

        steve.throws(CROSSBOW)
        val shot = world.projectiles.single()
        assertTrue(shot.arrow!!.critical)
        assertFalse(steve.session.heldStack!!.nbt.containsKey("chargedItem"))
        assertEquals(1, steve.session.heldStack?.damage)

        // Held down still, the client starts loading it again, and it loads.
        steve.throws(CROSSBOW)
        repeat(25) { steve.session.tickHealth() }
        assertTrue(steve.session.heldStack!!.nbt.containsKey("chargedItem"))
        steve.throws(CROSSBOW)
        assertFalse(steve.session.heldStack!!.nbt.containsKey("chargedItem"))

        // Let go as the client's own count finishes, a tick or two before the server's, it loads then.
        steve.throws(CROSSBOW)
        repeat(23) { steve.session.tickHealth() }
        steve.releases(CROSSBOW)
        assertTrue(steve.session.heldStack!!.nbt.containsKey("chargedItem"))
        steve.throws(CROSSBOW)

        // Let go too soon, it doesn't.
        steve.throws(CROSSBOW)
        steve.throws(CROSSBOW)
        repeat(10) { steve.session.tickHealth() }
        steve.releases(CROSSBOW)
        steve.throws(CROSSBOW)
        assertFalse(steve.session.heldStack!!.nbt.containsKey("chargedItem"))
    }

    @Test
    fun `a crossbow with Multishot fires three arrows, of which only the middle one gives an arrow back`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(crossbow).withEnchantments(listOf(EnchantmentLevel(MULTISHOT, 1))))
        steve.session.give(ItemStack(arrow))
        steve.throws(CROSSBOW)
        repeat(25) { steve.session.tickHealth() }
        steve.throws(CROSSBOW)

        assertEquals(listOf(true, false, false), world.projectiles.map { it.arrow!!.returned })
        assertEquals(3, steve.session.heldStack?.damage)
    }

    @Test
    fun `a trident drawn back and let go flies from the hand, worn a use, hurts whoever it hits, falls away, and is picked up again`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(8.5f, -61.38f, 0.5f))
        tick()
        steve.session.give(ItemStack(trident))

        // Steve, at the spawn, throws east, at Alex, drawn back half a second.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = -90f)
        steve.throws(TRIDENT)
        repeat(10) { steve.session.tickHealth() }
        steve.releases(TRIDENT)
        assertEquals(null, steve.session.heldStack)
        val thrown = world.projectiles.single()
        assertEquals(1, thrown.item?.damage)
        repeat(20) { clients.map { it.session }.flyProjectiles(game) }

        assertEquals(12f, alex.session.vitals.health)
        assertTrue(alex.received().any { it.contentEquals(ActorEvent(2, ActorEvent.HURT, DamageCause.TRIDENT.id).encode()) })
        assertTrue(thrown.stuckIn != null && thrown.position.x < 9f, "it fell away and landed by Alex, at ${thrown.position}")

        // Anyone picks up one with no Loyalty.
        alex.session.collectProjectiles()
        assertEquals(ItemStack(trident).withDamage(1), alex.session.heldStack)
        assertTrue(world.projectiles.isEmpty())
    }

    @Test
    fun `a trident with Loyalty comes back to whoever threw it, into their hand`() {
        val steve = Client(1, "Steve", "1111")
        steve.session.give(ItemStack(trident).withEnchantments(listOf(EnchantmentLevel(LOYALTY, 3))))
        // Straight down, onto the stone.
        steve.moves(Vec3(0.5f, -61.38f, 0.5f), pitch = 90f)
        steve.throws(TRIDENT)
        repeat(10) { steve.session.tickHealth() }
        steve.releases(TRIDENT)
        repeat(40) {
            clients.map { it.session }.flyProjectiles(game)
            steve.session.collectProjectiles()
        }

        assertTrue(world.projectiles.isEmpty())
        assertEquals("minecraft:trident", steve.session.heldStack?.item?.name)
    }

    @Test
    fun `a Riptide spin hurts whoever it ends on, as a hit with the trident that their shield stops from in front, and others see it spin`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.session.give(ItemStack(shield))
        // Facing south, toward Steve, behind his shield.
        alex.moves(Vec3(0.5f, -61.38f, 0.5f), yaw = 0f, inputs = listOf(SNEAKING))
        steve.session.give(ItemStack(trident).withEnchantments(listOf(EnchantmentLevel(RIPTIDE, 3))))
        steve.moves(Vec3(8.5f, -61.38f, 2.5f))
        tick()
        repeat(10) { alex.session.tickHealth() }

        // A spin that ends with nobody near hurts nobody, nor one that ends a little over a block from Alex.
        steve.moves(Vec3(8.5f, -61.38f, 2.5f), inputs = listOf(START_SPIN_ATTACK), delta = Vec3(0f, 0f, -1.6f))
        tick()
        assertTrue(alex.received().any { it.contentEquals(SetActorData(1, listOf(flagsItem(shownFlags(ActorFlag.DAMAGE_NEARBY_MOBS)), FloatItem(ActorDataId.HEIGHT, 1.8f))).encode()) })
        steve.moves(Vec3(8.5f, -61.38f, 2.82f), inputs = listOf(STOP_SPIN_ATTACK), delta = Vec3(0f, 0f, 0.29f))
        steve.moves(Vec3(0.5f, -61.38f, 2.4f), inputs = listOf(START_SPIN_ATTACK), delta = Vec3(0f, 0f, 1.6f))
        steve.moves(Vec3(0.5f, -61.38f, 2.6f), inputs = listOf(STOP_SPIN_ATTACK), delta = Vec3(0f, 0f, 0.29f))
        assertEquals(20f, alex.session.vitals.health)

        // Under a block in front of Alex, heading away, Steve's client bounces back off him all the same, and his shield takes it.
        steve.moves(Vec3(0.5f, -61.38f, 1.5f), inputs = listOf(START_SPIN_ATTACK), delta = Vec3(0f, 0f, 1.7f))
        steve.moves(Vec3(0.5f, -61.38f, 1.26f), inputs = listOf(STOP_SPIN_ATTACK), delta = Vec3(0f, 0f, -0.13f))
        assertEquals(20f, alex.session.vitals.health)
        assertTrue(alex.session.heldStack!!.damage > 0, "the shield wears for it")

        // From behind him, it hurts him.
        steve.moves(Vec3(0.5f, -61.38f, -0.5f), inputs = listOf(START_SPIN_ATTACK), delta = Vec3(0f, 0f, -1.7f))
        steve.moves(Vec3(0.5f, -61.38f, -0.26f), inputs = listOf(STOP_SPIN_ATTACK), delta = Vec3(0f, 0f, 0.13f))
        assertEquals(11f, alex.session.vitals.health)
        assertEquals(1, steve.session.heldStack?.damage)
    }

    @Test
    fun `a Riptide spin that ends as it starts ends on whoever was near its thrower as Riptide launched them`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(0.5f, -61.38f, 0.5f))
        steve.session.give(ItemStack(trident).withEnchantments(listOf(EnchantmentLevel(RIPTIDE, 3))))
        // Standing still, nine tenths of a block from Alex's side.
        steve.moves(Vec3(2.0f, -61.38f, 0.5f), yaw = 90f, inputs = listOf(VERTICAL_COLLISION))
        tick()

        steve.moves(Vec3(2.3f, -61.38f, 0.5f), yaw = 90f, inputs = listOf(START_SPIN_ATTACK, STOP_SPIN_ATTACK), delta = Vec3(0.27f, 0f, 0f))
        assertEquals(11f, alex.session.vitals.health)
    }

    /** A player's flags as others see them, standing, with [extra]. */
    private fun shownFlags(vararg extra: ActorFlag) =
        setOf(ActorFlag.BREATHING, ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.CAN_CLIMB, ActorFlag.SHOW_NAME, ActorFlag.ALWAYS_SHOW_NAME) + extra

    @Test
    fun `an arrow stuck in a block is picked up, but one shot in creative or with Infinity only by a player in creative, giving nothing`() {
        val steve = Client(1, "Steve", "1111")
        val landed = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(4.5f, -62.5f, 0.5f), Vec3(0f, -1f, 0f), ArrowShot(2f))
        val spared = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(4.5f, -62.5f, 1f), Vec3(0f, -1f, 0f), ArrowShot(2f, returned = false))
        repeat(10) { clients.map { it.session }.flyProjectiles(game) }

        // Steve walks up to where they landed.
        steve.moves(Vec3(4.5f, -61.38f, 0.5f))
        steve.session.collectProjectiles()
        assertEquals(1, steve.session.clearItems(0) { it.item == arrow })
        assertTrue(landed !in world.projectiles)
        assertTrue(spared in world.projectiles, "a player in survival leaves it")

        steve.session.changeGameMode(GameMode.CREATIVE)
        steve.session.collectProjectiles()
        assertTrue(spared !in world.projectiles, "one in creative clears it")
        assertEquals(1, steve.session.clearItems(0) { it.item == arrow }, "and gets no arrow for it")
    }

    @Test
    fun `an arrow hits a boat and shakes it, and a burning one sets off a TNT minecart at once`() {
        Client(1, "Steve", "1111")
        val boat = world.spawnBoat(0, chest = false, Vec3(4.5f, -63f + 0.375f, 0.5f), 0f)
        val arrow = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(4.5f, -60f, 0.5f), Vec3(0f, -1f, 0f), ArrowShot(2f))
        repeat(5) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(arrow !in world.projectiles, "the arrow's gone")
        assertTrue(boat.hurtTime > 0, "the boat shook")

        val cart = world.spawnCart(org.koremc.world.CartKind.TNT, Vec3(8.5f, -63f + 0.35f, 0.5f))
        world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(8.5f, -60f, 0.5f), Vec3(0f, -1f, 0f), ArrowShot(2f, burns = true))
        repeat(5) { clients.map { it.session }.flyProjectiles(game) }
        assertTrue(cart.lit || cart !in world.carts, "the cart went off")
    }

    @Test
    fun `nobody's arrow hits the boat they're riding`() {
        val boat = world.spawnBoat(0, chest = false, Vec3(4.5f, -63f + 0.375f, 0.5f), 0f)
        assertTrue(boat.seats.add(org.koremc.entity.Rider(9, org.koremc.entity.PLAYER_RIDER, player = true)))
        val arrow = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(4.5f, -62.5f, 0.5f), Vec3(0f, -0.5f, 0f), ArrowShot(2f))
        val hits = world.tickProjectiles(world.vehicleBoxes(), carriers = world.carriers())
        assertTrue(hits.none { it is ProjectileHit.Entity }, "it passed its own boat: $hits")
        assertTrue(arrow in world.projectiles)
    }

    @Test
    fun `a hit struck falling is critical, half again harder, with sparks for everyone to see and its own sound`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        alex.moves(Vec3(2.5f, -61.38f, 0.5f))
        tick()
        steve.moves(Vec3(0.5f, -59.38f, 0.5f))
        steve.moves(Vec3(0.5f, -60.38f, 0.5f))
        alex.received()

        steve.attacks(2)
        assertEquals(18.5f, alex.session.vitals.health)
        val seen = alex.received()
        assertTrue(seen.any { it.contentEquals(Animate(Animate.CRITICAL_HIT, 2, 55f).encode()) })
        // It sounds critical, not as a plain hit.
        val eyes = alex.session.position
        assertTrue(seen.any { it.contentEquals(LevelSoundEvent("attack.critical", eyes, -1, entityType = "minecraft:player").encode()) })
        assertFalse(seen.any { it.contentEquals(LevelSoundEvent("attack.strong", eyes, -1, entityType = "minecraft:player").encode()) })
    }

    @Test
    fun `a player killed by another was slain by them, as everyone hears`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        alex.session.vitals.health = 1f
        steve.received()

        steve.attacks(2)
        assertTrue(alex.session.dead)
        val slain = Text(Text.TRANSLATION, "%death.attack.player", parameters = listOf("Alex", "Steve"), needsTranslation = true)
        assertTrue(steve.received().any { it.contentEquals(slain.encode()) })
    }

    @Test
    fun `a player a respawn anchor kills was killed by the game's design, as BDS says, and one TNT nobody lit kills blew up`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        steve.received()

        alex.session.vitals.health = 1f
        alex.session.blownUpBy(Blast(alex.session.feet, ANCHOR_BLAST, fire = true, breaks = true, byBlock = true), null)
        assertTrue(alex.session.dead)
        val anchored = Text(Text.TRANSLATION, "%death.attack.explosion.by.bed", parameters = listOf("Alex"), needsTranslation = true)
        assertTrue(steve.received().any { it.contentEquals(anchored.encode()) })

        steve.session.vitals.health = 1f
        steve.session.blownUpBy(Blast(steve.session.feet, 4f, fire = false, breaks = true, tnt = true), null)
        val blew = Text(Text.TRANSLATION, "%death.attack.explosion", parameters = listOf("Steve"), needsTranslation = true)
        assertTrue(alex.received().any { it.contentEquals(blew.encode()) })
    }

    @Test
    fun `a player who respawns gets up for those who saw them die, rather than going and coming back, which loses skins`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        alex.session.vitals.health = 1f
        steve.attacks(2)
        steve.received()

        alex.sends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(45).writeZero(12).writeByte(Respawn.CLIENT_READY_TO_SPAWN).writeVarULong(2)))
        tick()
        val got = steve.received()
        assertTrue(got.any { it.contentEquals(ActorEvent(2, ActorEvent.SPAWN_ALIVE, 0).encode()) })
        assertTrue(got.none { it.contentEquals(RemoveActor(2).encode()) })
        assertFalse(alex.session.dead)
        // Their size again, which the client shrank as they fell, or their hitbox stays down by their feet.
        val standing = setOf(ActorFlag.BREATHING, ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.CAN_CLIMB, ActorFlag.SHOW_NAME, ActorFlag.ALWAYS_SHOW_NAME)
        val size = SetActorData(2, listOf(flagsItem(standing), FloatItem(ActorDataId.WIDTH, 0.6f), FloatItem(ActorDataId.HEIGHT, 1.8f)))
        assertTrue(got.any { it.contentEquals(size.encode()) })
    }

    @Test
    fun `a player killed with a named weapon was slain using it, by its name`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        steve.session.give(ItemStack(sword).withCustomName("Super Swatter"))
        alex.session.vitals.health = 1f
        steve.received()

        steve.attacks(2, held = SWORD)
        val slain = Text(Text.TRANSLATION, "%death.attack.player.item", parameters = listOf("Alex", "Steve", "Super Swatter"), needsTranslation = true)
        assertTrue(steve.received().any { it.contentEquals(slain.encode()) })
    }

    @Test
    fun `with the pvp rule off, or combat switched off, a hit does nothing`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()

        world.rules.set("pvp", false)
        steve.attacks(2)
        assertEquals(20f, alex.session.vitals.health)

        world.rules.set("pvp", true)
        world.features = Features(combat = false)
        steve.attacks(2)
        assertEquals(20f, alex.session.vitals.health)
    }

    @Test
    fun `players see what each other wear and hold in their offhand, as they appear and as it changes`() {
        // Everyone joins with the helmet and shield they left with, and a chestplate in hand.
        saved = NbtMap.builder()
            .putList("Inventory", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(ItemStack(chestplate), 0)))
            .putList("Armor", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(ItemStack(helmet), 0)))
            .putList("Offhand", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(ItemStack(shield), 0)))
            .build()
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()

        val seen = steve.received()
        assertEquals(listOf(PLAYER_LIST, ADD_PLAYER, MOB_EQUIPMENT, MOB_ARMOR_EQUIPMENT), seen.map(::idOf))
        assertContentEquals(ShowEquipment(2, ItemStack(shield), 0, OFFHAND_WINDOW).encode(), seen[2])
        assertContentEquals(ShowArmour(2, listOf(ItemStack(helmet), null, null, null)).encode(), seen[3])

        // Alex puts the chestplate on, using it from their hand.
        alex.sends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(30).writeVarInt(-38388).writeBoolean(false).writeVarUInt(2)
                    .writeVarUInt(1).writeVarUInt(0).writeBoolean(true).writeByte(0).writeBoolean(false).writeVarUInt(0).heldItem(2).heldItem(0)
                    .writeVarInt(1).writeByte(1).writeBlockPos(BlockPos(0, 0, 0)).writeByte(255).writeVarInt(0).writeByte(0)
                    .heldItem(2)
                    .writeFloatLE(0.5f).writeFloatLE(-61.38f).writeFloatLE(0.5f)
                    .writeFloatLE(0f).writeFloatLE(0f).writeFloatLE(0f)
                    .writeVarUInt(0).writeBoolean(false).writeByte(0),
            ),
        )
        tick()
        // Steve hears it go on, then sees it.
        val shown = steve.received()
        assertEquals(LEVEL_SOUND_EVENT, idOf(shown[0]))
        assertEquals(
            listOf(ShowEquipment(2, null, 0).encode().toList(), ShowArmour(2, listOf(ItemStack(helmet), ItemStack(chestplate), null, null)).encode().toList()),
            shown.drop(1).map { it.toList() },
        )
    }

    @Test
    fun `clearing the offhand tells the client all of it, which it takes notice of, as it may not of the one slot`() {
        saved = NbtMap.builder().putList("Offhand", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(ItemStack(shield), 0))).build()
        val steve = Client(1, "Steve", "1111")
        steve.received()

        assertEquals(1, steve.session.clearItems(-1) { true })
        assertTrue(steve.received().any { it.contentEquals(InventoryContent(OFFHAND_WINDOW, listOf(null)).encode()) })
    }

    /** A stack of one of the item [id], as the client describes what it holds, the first stack it was given, or nothing for 0. */
    private fun ByteBuf.heldItem(id: Int): ByteBuf = writeShortLE(id).writeShortLE(if (id == 0) 0 else 1).writeVarUInt(0).writeBoolean(id != 0)
        .apply { if (id != 0) writeVarInt(1) }.writeVarUInt(0).writeByteArray(ByteArray(10))

    @Test
    fun `players go from view when they walk out of it, and from the list when they leave`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        tick()
        steve.received()

        // Steve sees five chunks across, so 100 blocks away is out of view.
        alex.moves(Vec3(100.5f, -61.38f, 0.5f))
        tick()
        assertContentEquals(RemoveActor(2).encode(), steve.received().single())

        // Alex's session ends, and Steve hears Alex left, then sees Alex go from the list.
        clients.remove(alex)
        alex.session.leave()
        assertContentEquals(
            Text(Text.TRANSLATION, "\u00a7e%multiplayer.player.left", parameters = listOf("Alex"), needsTranslation = true).encode(),
            steve.received().single(),
        )
        tick()
        assertEquals(listOf(PLAYER_LIST), steve.received().map(::idOf))
    }

    @Test
    fun `as the server stops, nobody hears that the others left, as everyone's leaving`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.received()

        alex.session.disconnect(Disconnect.Reason.SHUTDOWN, "Server closed")
        assertTrue(steve.received().isEmpty())
        assertFalse(alex.session.isInGame)
    }

    @Test
    fun `chat goes to everyone in the game, under the name the player logged in with`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.received()

        alex.sends(Text(Text.CHAT, "  hello  ", sourceName = "Notch").encode())

        // Alex sees it too: the client only shows its own messages once the server sends them back.
        val expected = Text(Text.CHAT, "hello", sourceName = "Alex", xuid = "2222").encode()
        assertContentEquals(expected, steve.received().single())
        assertContentEquals(expected, alex.received().single())

        alex.sends(Text(Text.CHAT, "   ").encode())
        assertTrue(steve.received().isEmpty())
    }

    @Test
    fun `plugins hear players spawn, chat and leave, and can keep a chat message from going out`() {
        val heard = mutableListOf<String>()
        events = object : ServerEvents {
            override fun playerSpawned(player: PluginPlayer, initial: Boolean) { heard += "spawned ${player.name} $initial" }
            override fun chatting(player: PluginPlayer, message: String) = (message != "secret").also { heard += "chatting $message" }
            override fun chatted(player: PluginPlayer, message: String) { heard += "chatted $message" }
            override fun playerLeaving(player: PluginPlayer) { heard += "leaving ${player.name}" }
            override fun playerLeft(entityId: Long, name: String, world: String) { heard += "left $entityId $name" }
        }
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.received()

        alex.sends(Text(Text.CHAT, "secret").encode())
        assertTrue(steve.received().isEmpty(), "a plugin stopped it")
        alex.sends(Text(Text.CHAT, "hello").encode())
        assertContentEquals(Text(Text.CHAT, "hello", sourceName = "Alex", xuid = "2222").encode(), steve.received().single())
        alex.session.leave()

        assertEquals(
            listOf("spawned Steve true", "spawned Alex true", "chatting secret", "chatting hello", "chatted hello", "leaving Alex", "left 2 Alex"),
            heard,
        )
    }

    private fun joined(name: String) = Text(Text.TRANSLATION, "\u00a7e%multiplayer.player.joined", parameters = listOf(name), needsTranslation = true).encode()

    @Test
    fun `the sounds a player makes, like the block they're mining being hit, reach everyone around, them too`() {
        val steve = Client(1, "Steve", "1111")
        val alex = Client(2, "Alex", "2222")
        steve.received()
        alex.received()
        val near = Vec3(world.spawn.x + 1.5f, world.spawn.y - 0.5f, world.spawn.z + 0.5f)

        alex.sends(LevelSoundEvent("hit", near, 0x1234, entityType = "", entityId = 2).encode())

        val heard = LevelSoundEvent("hit", near, 0x1234, entityType = "", entityId = 2).encode()
        assertContentEquals(heard, steve.received().single())
        assertContentEquals(heard, alex.received().single())

        // One far beyond what the player reaches goes nowhere.
        alex.sends(LevelSoundEvent("hit", Vec3(near.x + 100f, near.y, near.z), 0x1234).encode())
        assertTrue(steve.received().isEmpty())
    }

    private fun idOf(packet: ByteArray) = Unpooled.wrappedBuffer(packet).readVarUInt() and 0x3FF

    /** Where an AddPlayer puts its player: after the ID, UUID, name, runtime ID and platform chat ID. */
    private fun positionIn(addPlayer: ByteArray): Vec3 {
        val buffer = Unpooled.wrappedBuffer(addPlayer)
        buffer.readVarUInt()
        buffer.skipBytes(16)
        buffer.readString()
        buffer.readVarULong()
        buffer.readString()
        return buffer.readVec3()
    }
}
