package org.koremc

import org.koremc.command.Allowlist
import org.koremc.command.Commands
import kotlin.test.assertSame
import org.koremc.protocol.CommandMessage
import org.cloudburstmc.nbt.NbtType
import org.koremc.protocol.ChangeDimension
import org.koremc.storage.PlayerSaves
import java.util.UUID
import org.koremc.protocol.readVarInt
import org.koremc.protocol.VirtualContainerClosePacket
import org.koremc.protocol.readVarULong
import org.koremc.world.Dimension
import org.koremc.world.mobSpawnerShown
import org.koremc.protocol.ContainerName
import org.koremc.world.trialSpawnerShown
import org.koremc.registry.withCustomName
import org.koremc.protocol.StringItem
import org.koremc.world.savedMob
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import org.koremc.world.spawnMob
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufOutputStream
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtUtils
import org.koremc.auth.MultiplayerTokenVerifier
import org.koremc.auth.TestAuthority
import org.koremc.auth.XUID
import org.koremc.auth.ecKeyPair
import org.koremc.inventory.HOTBAR_SIZE
import org.koremc.inventory.SlotStack
import org.koremc.plugin.BlockClick
import org.koremc.plugin.FormAnswer
import org.koremc.plugin.VirtualContainerListener
import org.koremc.plugin.PluginItem
import org.koremc.plugin.PluginPlayer
import org.koremc.plugin.ServerEvents
import org.koremc.protocol.ARMOUR_WINDOW
import org.koremc.protocol.ActorDataId
import org.koremc.protocol.ActorEvent
import org.koremc.protocol.ActorFlag
import org.koremc.protocol.AddLightning
import org.koremc.protocol.Animate
import org.koremc.protocol.Attribute
import org.koremc.protocol.BatchCodec
import org.koremc.protocol.BiomeDefinitionList
import org.koremc.protocol.BlockActorData
import org.koremc.protocol.BlockDefinitions
import org.koremc.protocol.BlockEvent
import org.koremc.protocol.ContainerClose
import org.koremc.protocol.ContainerOpen
import org.koremc.protocol.Interact
import org.koremc.protocol.actorLink
import org.koremc.protocol.DeathInfo
import org.koremc.protocol.EnumProperty
import org.koremc.protocol.FloatItem
import org.koremc.protocol.GameMode
import org.koremc.protocol.GameVersion
import org.koremc.protocol.InventoryContent
import org.koremc.protocol.InventorySlot
import org.koremc.protocol.ItemRegistry
import org.koremc.protocol.LevelEvent
import org.koremc.protocol.LevelSoundEvent
import org.koremc.protocol.MobEffect
import org.koremc.protocol.OFFHAND_WINDOW
import org.koremc.protocol.OpenSign
import org.koremc.protocol.PlaySound
import org.koremc.protocol.PlayerStartItemCooldown
import org.koremc.protocol.RecordStarted
import org.koremc.protocol.RemoveActor
import org.koremc.protocol.ResourcePackStack
import org.koremc.protocol.Respawn
import org.koremc.protocol.SetSpawnPosition
import org.koremc.protocol.SetActorData
import org.koremc.protocol.SetTime
import org.koremc.protocol.ShowEquipment
import org.koremc.protocol.SubChunk
import org.koremc.protocol.SubChunkEntry
import org.koremc.protocol.SubChunkOffset
import org.koremc.protocol.SubChunkResult
import org.koremc.protocol.SyncActorProperty
import org.koremc.protocol.TakeItemActor
import org.koremc.protocol.Text
import org.koremc.protocol.UpdateAttributes
import org.koremc.protocol.UpdateBlock
import org.koremc.protocol.UpdateSoundData
import org.koremc.protocol.clientDataToken
import org.koremc.protocol.connectionRequest
import org.koremc.protocol.encode
import org.koremc.protocol.flagsItem
import org.koremc.protocol.loginPacket
import org.koremc.protocol.readString
import org.koremc.protocol.readVarUInt
import org.koremc.protocol.subChunkPayload
import org.koremc.protocol.tokenAuthentication
import org.koremc.protocol.writeBlockPos
import org.koremc.protocol.writeByteArray
import org.koremc.protocol.writeString
import org.koremc.protocol.writeVarInt
import org.koremc.protocol.writeVarUInt
import org.koremc.protocol.writeVarULong
import org.koremc.registry.AIR
import org.koremc.registry.AIR_NETWORK_ID
import org.koremc.registry.BiomeDefinition
import org.koremc.registry.BlockDefinition
import org.koremc.registry.BlockPalette
import org.koremc.registry.BlockState
import org.koremc.registry.CreativeCategory
import org.koremc.registry.CreativeGroup
import org.koremc.registry.CreativeInventory
import org.koremc.registry.CreativeItem
import org.koremc.registry.EnchantmentLevel
import org.koremc.registry.Food
import org.koremc.registry.FoodAction
import org.koremc.registry.ItemCooldown
import org.koremc.registry.ItemDefinition
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.ItemVersion
import org.koremc.registry.MENDING
import org.koremc.registry.Mining
import org.koremc.registry.ToolKind
import org.koremc.registry.damage
import org.koremc.registry.dyedColour
import org.koremc.registry.withDamage
import org.koremc.registry.withEnchantments
import org.koremc.registry.DYNAMIC_PROPERTIES
import org.koremc.registry.SHARPNESS
import org.koremc.registry.customName
import org.koremc.registry.dynamicProperties
import org.koremc.registry.enchantments
import org.koremc.registry.lore
import org.koremc.registry.withDynamicProperties
import org.koremc.plugin.EquipmentSlot
import org.koremc.plugin.pluginItemOf
import org.koremc.plugin.stackOf
import org.koremc.world.DynamicProperties
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.koremc.world.BlockPos
import org.koremc.world.ChunkPos
import org.koremc.world.DamageCause
import org.koremc.world.Drops
import org.koremc.world.Effect
import org.koremc.world.EffectLevel
import org.koremc.world.Face
import org.koremc.world.Features
import org.koremc.world.FlatWorld
import org.koremc.world.MobKind
import org.koremc.world.PLAYER_EYE_HEIGHT
import org.koremc.world.PLAYER_MAX_AIR
import org.koremc.world.Vec3
import org.koremc.world.blockStateNbt
import org.koremc.world.centre
import org.koremc.world.chunksAround
import org.koremc.world.frameData
import org.koremc.world.frameItem
import org.koremc.world.plantInPot
import org.koremc.world.side
import org.koremc.world.signData
import org.koremc.world.strike
import org.koremc.world.tickItems
import org.slf4j.LoggerFactory
import java.security.interfaces.ECPublicKey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.koremc.plugin.BossBar
import org.koremc.plugin.JOIN_TIMED_OUT
import org.koremc.plugin.JOIN_TIMEOUT_TICKS
import org.koremc.plugin.JoinGate
import org.koremc.plugin.NOT_ALLOWED_TO_JOIN
import org.koremc.plugin.ScreenText
import org.koremc.plugin.Sidebar
import org.koremc.plugin.TitleTimes
import org.koremc.protocol.Ability
import org.koremc.protocol.AddMob
import org.koremc.protocol.BossEventPacket
import org.koremc.protocol.CorrectPlayerMovePrediction
import org.koremc.protocol.Disconnect
import org.koremc.protocol.MovePlayer
import org.koremc.protocol.MovementEffectPacket
import org.koremc.protocol.MoveActorAbsolute
import org.koremc.protocol.PermissionLevel
import org.koremc.protocol.ProtocolEnums
import org.koremc.protocol.ProtocolTypes
import org.koremc.protocol.RemoveObjectivePacket
import org.koremc.protocol.ScoreEntry
import org.koremc.protocol.SetDisplayObjectivePacket
import org.koremc.protocol.SetHud
import org.koremc.protocol.SetScore
import org.koremc.protocol.SetTitle
import org.koremc.protocol.ToastRequestPacket
import org.koremc.protocol.UpdateAbilities
import org.koremc.protocol.UpdateSoftEnumPacket
import org.koremc.protocol.abilitiesFor
import org.koremc.world.Display
import org.koremc.world.DisplaySlot
import org.koremc.world.PLAYER_WALK_SPEED
import org.koremc.world.Participant

private const val PROTOCOL = 2259

// Packet IDs, for telling apart what the client got.
private const val ADD_ACTOR = 13
private const val REMOVE_ACTOR = 14

// Input flags, by their numbers in PlayerAuthInput.
private const val SNEAKING = 8
private const val START_SPRINTING = 25
private const val STOP_SPRINTING = 26
private const val START_SWIMMING = 29
private const val STOP_SWIMMING = 30
private const val START_JUMPING = 31
private const val START_GLIDING = 32
private const val STOP_GLIDING = 33
private const val START_FLYING = 42
private const val VERTICAL_COLLISION = 50

/** The runtime IDs of the oak planks, oak door, oak fence, wooden pickaxe, stone hoe, poppy, bucket, music disc and leather cap items. */
private const val PLANKS_ITEM = 5
private const val DOOR_ITEM = 324
private const val FENCE_ITEM = 85
private const val PICKAXE_ITEM = 310
private const val HOE_ITEM = 333
private const val POPPY_ITEM = 38
private const val WATER_BUCKET_ITEM = 362
private const val BUCKET_ITEM = 361
private const val DISC_ITEM = 545
private const val HELMET_ITEM = 338
private const val ZOMBIE_HEAD_ITEM = 339
private const val APPLE_ITEM = 257
private const val FIREWORK_ITEM = 529
private const val ELYTRA_ITEM = 607
private const val HORIZONTAL_COLLISION = 49

/** Swapping hands, with Off-hand Parity: the input flag, and the player action. */
private const val SWAP_OFFHAND_INPUT = 65
private const val SWAP_OFFHAND_ACTION = 38
private const val STEW_ITEM = 260
private const val BOWL_ITEM = 281
private const val POTION_ITEM = 427
private const val GLASS_BOTTLE_ITEM = 428
private const val MILK_ITEM = 393
private const val CHORUS_ITEM = 597
private const val CANDLE_ITEM = 662
private const val SWORD_ITEM = 320
private const val TOTEM_ITEM = 568
private const val COW_EGG_ITEM = 450
private const val OAK_BOAT_ITEM = 451
private const val OAK_CHEST_BOAT_ITEM = 452
private const val PAINTING_ITEM = 453
private const val MINECART_ITEM = 454
private const val NAME_TAG_ITEM = 451

/** The PlayerAction for breaking a block in creative. */
private const val CREATIVE_DESTROY_BLOCK = 13
private const val CHANGE_DIMENSION_ACK = 14

// The steps of breaking a block in survival, numbered as PlayerActions are.
private const val START_DESTROY = 0
private const val ABORT_DESTROY = 1
private const val STOP_DESTROY = 2
private const val CRACK = 18

class SessionTest {
    private val authority = TestAuthority()
    private val client = ecKeyPair()
    private val clientKey = client.public as ECPublicKey
    private val authenticator = LoginAuthenticator(MultiplayerTokenVerifier(keys = { authority.keys }), onlineMode = true)

    /** Survival, unless a test switches to creative before the session starts. */
    // Tests here move players far in one input to get them where they're wanted: the movement check is tested on its own.
    private var config = ServerConfig(protocol = PROTOCOL, viewDistance = 8, gameMode = GameMode.SURVIVAL, movementChecks = MovementChecks(reach = false, flying = false, vehicles = false))

    /** What plugins would hear of the player, with no plugins unless a test says. */
    private var events: ServerEvents = ServerEvents.NONE

    /** The allowlist the session's commands share: off, unless a test switches it on. */
    private var allowlist = Allowlist()
    private val itemRegistry = ItemRegistry(listOf(ItemDefinition("minecraft:stick", 323, componentBased = false, ItemVersion.NONE)))
    private val biomes = BiomeDefinitionList(listOf(BiomeDefinition("minecraft:plains", null, 0.8f, 0.4f, 0f, 0.125f, 0.05f, 0, rain = true, listOf("plains"))))

    // A world of one layer of stone, and a creative inventory of oak planks.
    private val air = BlockState(AIR, NbtMap.EMPTY, version = 18168865)
    private val stone = BlockState("minecraft:stone", NbtMap.EMPTY, version = 18168865)
    private val planks = BlockState("minecraft:oak_planks", NbtMap.EMPTY, version = 18168865)
    private val planksItem = ItemDefinition("minecraft:oak_planks", PLANKS_ITEM, componentBased = false, ItemVersion.NONE)
    private val torch = BlockState("minecraft:torch", NbtMap.builder().putString("torch_facing_direction", "east").build(), version = 18168865)
    private val levers = (0..1).map { on -> state("minecraft:lever", "lever_direction" to "up_east_west", "open_bit" to on.toByte()) }
    private val buttons = (0..1).map { pressed -> state("minecraft:wooden_button", "button_pressed_bit" to pressed.toByte(), "facing_direction" to 1) }
    private val doors = listOf("south", "west", "north", "east").flatMap { direction ->
        (0..7).map { bits ->
            state(
                "minecraft:wooden_door",
                "minecraft:cardinal_direction" to direction,
                "door_hinge_bit" to (bits and 1).toByte(),
                "open_bit" to (bits shr 1 and 1).toByte(),
                "upper_block_bit" to (bits shr 2).toByte(),
            )
        }
    }
    /** Oak fences, joined to the east, the west, both or neither. */
    private val fences = (0..3).map { joins ->
        state(
            "minecraft:oak_fence",
            "minecraft:connection_north" to 0.toByte(),
            "minecraft:connection_east" to (joins and 1).toByte(),
            "minecraft:connection_south" to 0.toByte(),
            "minecraft:connection_west" to (joins shr 1).toByte(),
        )
    }
    private val sand = BlockState("minecraft:sand", NbtMap.EMPTY, version = 18168865)
    private val water = listOf("minecraft:water", "minecraft:flowing_water").map { BlockState(it, NbtMap.builder().putInt("liquid_depth", 0).build(), version = 18168865) }
    /** An oak sign on the floor, facing south. */
    private val sign = state("minecraft:standing_sign", "ground_sign_direction" to 0)
    private val grass = BlockState("minecraft:grass_block", NbtMap.EMPTY, version = 18168865)
    private val farmland = state("minecraft:farmland", "moisturized_amount" to 0)
    private val dirt = BlockState("minecraft:dirt", NbtMap.EMPTY, version = 18168865)
    private val wheat = state("minecraft:wheat", "growth" to 0)
    /** An item frame on the floor, and a flower pot, empty and full. */
    private val frame = state("minecraft:frame", "facing_direction" to 1, "item_frame_map_bit" to 0.toByte(), "item_frame_photo_bit" to 0.toByte())
    private val pots = (0..1).map { full -> state("minecraft:flower_pot", "update_bit" to full.toByte()) }
    /** Cake with each number of bites out of it, and cake with a candle, out and lit. */
    private val cakes = (0..6).map { bites -> state("minecraft:cake", "bite_counter" to bites) }
    private val candleCakes = (0..1).map { lit -> state("minecraft:candle_cake", "lit" to lit.toByte()) }
    private val poppy = BlockState("minecraft:poppy", NbtMap.EMPTY, version = 18168865)
    /** A cauldron at each level of water, by level, a jukebox and a note block. */
    private val cauldrons = (0..6).map { level -> state("minecraft:cauldron", "cauldron_liquid" to "water", "fill_level" to level) }
    private val jukebox = BlockState("minecraft:jukebox", NbtMap.EMPTY, version = 18168865)
    private val noteBlock = BlockState("minecraft:noteblock", NbtMap.EMPTY, version = 18168865)
    private val fire = state("minecraft:fire", "age" to 0)
    private val zombieHead = state("minecraft:zombie_head", "facing_direction" to 1)
    private val furnace = state("minecraft:furnace", "minecraft:cardinal_direction" to "north")
    /** A rail running north and south. */
    private val railNorthSouth = state("minecraft:rail", "rail_direction" to 0)
    private val mobSpawner = BlockState("minecraft:mob_spawner", NbtMap.EMPTY, version = 18168865)
    private val endPortal = BlockState("minecraft:end_portal", NbtMap.EMPTY, version = 18168865)
    private val chargedAnchor = BlockState("minecraft:respawn_anchor", NbtMap.fromMap(mapOf("respawn_anchor_charge" to 1)), version = 18168865)
    private val trialSpawners = (0..5).flatMap { phase -> (0..1).map { state("minecraft:trial_spawner", "ominous" to it.toByte(), "trial_spawner_state" to phase) } }
    private val palette = BlockPalette(listOf(air, stone, planks, torch, sand, sign, grass, farmland, dirt, wheat, frame, poppy, jukebox, noteBlock, fire, zombieHead, furnace, railNorthSouth) + pots + cauldrons + levers + buttons + doors + fences + water + cakes + candleCakes + trialSpawners + mobSpawner + endPortal + chargedAnchor)
    private val world = FlatWorld(palette, listOf(stone))
    /** The End, void but for what tests put there, with its arrival on the middle of where its platform would be. */
    private val end = FlatWorld(palette, listOf(air), spawn = BlockPos(0, 1, 0), dimension = Dimension.THE_END, home = world)
    /** The Nether, of stone like the overworld, for what's only so there. */
    private val nether = FlatWorld(palette, listOf(stone), dimension = Dimension.NETHER, home = world)
    private val creative = CreativeInventory(
        listOf(CreativeGroup(CreativeCategory.CONSTRUCTION, "", icon = null)),
        listOf(
            CreativeItem(ItemStack(planksItem, block = planks), group = 0),
            // Door items place their door, without a block state of their own.
            CreativeItem(ItemStack(ItemDefinition("minecraft:wooden_door", DOOR_ITEM, componentBased = false, ItemVersion.NONE)), group = 0),
            CreativeItem(ItemStack(ItemDefinition("minecraft:oak_fence", FENCE_ITEM, componentBased = false, ItemVersion.NONE), block = fences[0]), group = 0),
        ),
    )

    private val pickaxe = ItemDefinition("minecraft:wooden_pickaxe", PICKAXE_ITEM, componentBased = false, ItemVersion.NONE, maxDurability = 59)
    private val hoe = ItemDefinition("minecraft:stone_hoe", HOE_ITEM, componentBased = false, ItemVersion.NONE, maxDurability = 131)
    private val poppyItem = ItemDefinition("minecraft:poppy", POPPY_ITEM, componentBased = false, ItemVersion.NONE)
    private val waterBucket = ItemDefinition("minecraft:water_bucket", WATER_BUCKET_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val bucket = ItemDefinition("minecraft:bucket", BUCKET_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 16)
    private val disc = ItemDefinition("minecraft:music_disc_cat", DISC_ITEM, componentBased = true, ItemVersion.NONE, maxStackSize = 1)
    private val helmet = ItemDefinition("minecraft:leather_helmet", HELMET_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 55)
    private val zombieHeadItem = ItemDefinition("minecraft:zombie_head", ZOMBIE_HEAD_ITEM, componentBased = false, ItemVersion.NONE)
    private val apple = ItemDefinition("minecraft:apple", APPLE_ITEM, componentBased = false, ItemVersion.NONE, food = Food(4, 0.3f))
    private val rocket = ItemDefinition("minecraft:firework_rocket", FIREWORK_ITEM, componentBased = false, ItemVersion.NONE)
    private val elytra = ItemDefinition("minecraft:elytra", ELYTRA_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 432)
    private val stew = ItemDefinition("minecraft:mushroom_stew", STEW_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1, food = Food(6, 0.6f, leaves = "minecraft:bowl"))
    private val bowl = ItemDefinition("minecraft:bowl", BOWL_ITEM, componentBased = false, ItemVersion.NONE)
    private val potion = ItemDefinition(
        "minecraft:potion", POTION_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1,
        food = Food(0, 0f, canAlwaysEat = true, leaves = "minecraft:glass_bottle", action = FoodAction.POTION),
    )
    private val glassBottle = ItemDefinition("minecraft:glass_bottle", GLASS_BOTTLE_ITEM, componentBased = false, ItemVersion.NONE)
    private val milk = ItemDefinition(
        "minecraft:milk_bucket", MILK_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1,
        food = Food(0, 0f, canAlwaysEat = true, leaves = "minecraft:bucket", action = FoodAction.MILK),
    )
    private val chorusFruit = ItemDefinition(
        "minecraft:chorus_fruit", CHORUS_ITEM, componentBased = false, ItemVersion.NONE,
        food = Food(4, 0.3f, canAlwaysEat = true, action = FoodAction.CHORUS_TELEPORT, cooldown = ItemCooldown("chorusfruit", 20)),
    )
    private val candle = ItemDefinition("minecraft:candle", CANDLE_ITEM, componentBased = false, ItemVersion.NONE)
    private val sword = ItemDefinition("minecraft:iron_sword", SWORD_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1, maxDurability = 250)
    private val totem = ItemDefinition("minecraft:totem_of_undying", TOTEM_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val cowEgg = ItemDefinition("minecraft:cow_spawn_egg", COW_EGG_ITEM, componentBased = false, ItemVersion.NONE)
    private val nameTag = ItemDefinition("minecraft:name_tag", NAME_TAG_ITEM, componentBased = false, ItemVersion.NONE)
    private val oakBoat = ItemDefinition("minecraft:oak_boat", OAK_BOAT_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val minecartItem = ItemDefinition("minecraft:minecart", MINECART_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1)
    private val paintingItem = ItemDefinition("minecraft:painting", PAINTING_ITEM, componentBased = false, ItemVersion.NONE)
    private val oakChestBoat = ItemDefinition("minecraft:oak_chest_boat", OAK_CHEST_BOAT_ITEM, componentBased = false, ItemVersion.NONE, maxStackSize = 1)

    private val sent = mutableListOf<ByteArray>()

    /** Tasks the session has asked to run later, by how many ticks from then. Tests run them. */
    private val scheduled = mutableListOf<Pair<Int, () -> Unit>>()
    private val blockDefinitions = BlockDefinitions(listOf(BlockDefinition("minecraft:white_wool_stairs", NbtMap.builder().putInt("molangVersion", 13).build())))
    /** Stone takes 150 ticks to break by hand, as it needs a pickaxe. */
    private val mining = mapOf(stone.name to Mining(1.5, ToolKind.PICKAXE, harvestTier = 0))
    private val game = GameData(
        world, listOf(itemRegistry, biomes), blockDefinitions, creative, mining, Drops(creative.items.map { it.stack.item }, creative, palette),
        ItemStacks(creative.items.map { it.stack.item } + pickaxe + hoe + poppyItem + waterBucket + bucket + disc + helmet + zombieHeadItem + apple + rocket + elytra + stew + bowl + potion + glassBottle + milk + chorusFruit + candle + sword + totem + cowEgg + nameTag + oakBoat + oakChestBoat + paintingItem + minecartItem, creative, palette),
        others = mapOf(Dimension.NETHER to nether, Dimension.THE_END to end),
    )
    private val session: Session by lazy {
        // The only player, so the only one to see what they change.
        Session(
            config, game, networkId = "9876543210123456789", entityId = 7, offerKey = clientKey, authenticator,
            everyone = { listOf(session) },
            schedule = { ticks, task -> scheduled += ticks to task },
            commands = Commands(config, game, { listOf(session) }, allowlist = allowlist),
            events = events,
        ) { sent += it }
    }

    /** The client's side of batching, which switches on compression when NetworkSettings arrives. */
    private val batches = BatchCodec()

    /** Another world the server plays, called [name], whose players are kept in [saves], or the first world's, its overworld numbering its entities as the first's does. */
    private fun otherWorld(name: String, saves: MutableMap<UUID, NbtMap>?): GameData {
        val overworld = FlatWorld(palette, listOf(stone, stone), spawn = BlockPos(8, -62, 8), ids = world)
        val players = saves?.let {
            object : PlayerSaves {
                override fun load(player: UUID) = it[player]

                override fun save(player: UUID, data: NbtMap) {
                    it[player] = data
                }
            }
        } ?: game.players
        return GameData(
            overworld, listOf(itemRegistry, biomes), blockDefinitions, creative, mining, game.drops, game.items, players = players,
            others = mapOf(Dimension.NETHER to FlatWorld(palette, listOf(air), dimension = Dimension.NETHER, home = overworld)), name = name, gameMode = GameMode.CREATIVE,
        )
    }

    @Test
    fun `a player moved to another world is saved in the one they leave, and arrives as they left the new one, by a dimension between`() {
        val heard = mutableListOf<String>()
        events = object : ServerEvents {
            override fun playerLeaving(player: PluginPlayer) {
                heard += "leaving ${player.worldName}"
            }

            override fun playerLeft(entityId: Long, name: String, world: String) {
                heard += "left $world"
            }

            override fun playerSpawned(player: PluginPlayer, initial: Boolean) {
                heard += "spawned ${player.worldName} $initial"
            }
        }
        spawn()
        heard.clear()
        session.give(ItemStack(apple))
        val arenaSaves = HashMap<UUID, NbtMap>()
        val arena = otherWorld("arena", arenaSaves)
        val uuid = session.player!!.uuid
        arenaSaves[uuid] = NbtMap.builder()
            .putString("KoreWorld", "arena").putList("Pos", NbtType.FLOAT, listOf(3.5f, -61.38f, 3.5f)).putInt("DimensionId", 0)
            .putInt("PlayerGameMode", GameMode.ADVENTURE.id).putList("Inventory", NbtType.COMPOUND, listOf(ItemStacks.nbtOf(ItemStack(sword), 0)))
            .putLong("UniqueID", 12345)
            .build()
        val known = session.uniqueId

        assertTrue(session.moveToWorld(arena))
        assertSame(arena, session.home)
        assertEquals("arena", session.worldName)
        assertEquals(GameMode.ADVENTURE, session.gameMode)
        assertEquals(listOf("minecraft:iron_sword"), session.inventory.items.contents().mapNotNull { it?.stack?.item?.name })
        assertNear(Vec3(3.5f, -63f, 3.5f), session.feet)
        assertEquals(known, session.uniqueId, "the client knows them by the one it does")
        assertEquals(listOf("leaving Bedrock level", "left Bedrock level", "spawned arena true"), heard, "the plugins of each world hear of it")
        // Both worlds' overworlds, so the client goes by the Nether first, and into the overworld once it's acked.
        val there = Vec3(3.5f, -61.38f, 3.5f)
        val packets = receivedPackets().map { it.toList() }
        assertTrue(ChangeDimension(Dimension.NETHER.id, there, false, 0).encode().toList() in packets)
        assertFalse(ChangeDimension(Dimension.OVERWORLD.id, there, false, 1).encode().toList() in packets)
        assertFalse(session.moveToWorld(game), "not partway through a move")
        clientSends(playerAction(CHANGE_DIMENSION_ACK, BlockPos(0, 0, 0)))
        session.tickPortal()
        assertTrue(receivedPackets().any { it.contentEquals(ChangeDimension(Dimension.OVERWORLD.id, there, false, 1).encode()) })
        clientSends(playerAction(CHANGE_DIMENSION_ACK, BlockPos(0, 0, 0)))
        session.tickPortal()
        assertFalse(session.moveToWorld(arena), "not to the world they're in")

        // Back in the first world, which never saved them, they're new to it, and the arena has them as they left it.
        assertTrue(session.moveToWorld(game))
        assertEquals("arena", arenaSaves.getValue(uuid).getString("KoreWorld"))
        assertEquals("minecraft:iron_sword", arenaSaves.getValue(uuid).getList("Inventory", NbtType.COMPOUND).first().getString("Name"))
        assertTrue(session.inventory.items.contents().all { it == null })
        assertEquals(config.gameMode, session.gameMode)
        assertNear(world.spawn.let { Vec3(it.x + 0.5f, it.y.toFloat(), it.z + 0.5f) }, session.feet)
    }

    @Test
    fun `a world that keeps its players in the same save as another has them as they are, at its spawn, and transfer moves them there by name`() {
        spawn()
        session.give(ItemStack(apple))
        val lobby = otherWorld("lobby", saves = null)
        val commands = Commands(config, game, { listOf(session) }, allowlist = allowlist, worlds = mapOf(config.level to game, "lobby" to lobby))
        val console = org.koremc.command.ConsoleSource(Vec3(0f, 0f, 0f))

        assertEquals(listOf(CommandMessage("commands.transferserver.world", true, listOf(session.name, "lobby"))), commands.run(console, "transfer ${session.name} lobby").messages)
        assertSame(lobby, session.home)
        assertEquals(listOf("minecraft:apple"), session.inventory.items.contents().mapNotNull { it?.stack?.item?.name })
        assertNear(Vec3(8.5f, -62f, 8.5f), session.feet)
        assertEquals(
            listOf(CommandMessage("commands.transferserver.world.failed", false, listOf(session.name, "lobby"))),
            commands.run(console, "transfer ${session.name} lobby").messages,
            "not while they're on their way",
        )
    }

    @Test
    fun `an end portal takes a player to the End's platform behind a loading screen, and they're told it's done the tick after`() {
        spawn()
        val feet = session.feet
        world[BlockPos(kotlin.math.floor(feet.x).toInt(), kotlin.math.floor(feet.y).toInt(), kotlin.math.floor(feet.z).toInt())] = endPortal

        session.tickPortal()

        assertTrue(session.world === end)
        val change = receivedPackets().map { Unpooled.wrappedBuffer(it) }.single { it.readVarUInt() == 61 }
        assertEquals(2, change.readVarInt())
        assertEquals(Vec3(0.5f, 1f + PLAYER_EYE_HEIGHT, 0.5f), Vec3(change.readFloatLE(), change.readFloatLE(), change.readFloatLE()))
        assertEquals(false, change.readBoolean())
        assertEquals(true, change.readBoolean())
        assertEquals(0, change.readIntLE())

        session.tickPortal()
        val ack = receivedPackets().map { Unpooled.wrappedBuffer(it) }.single { it.readVarUInt() == 36 }
        assertEquals(7L, ack.readVarULong())
        assertEquals(14, ack.readVarInt())
    }

    @Test
    fun `a plugin can stop a trip through an end portal, which isn't tried again while the player stands in it, and hears of one it lets go`() {
        val heard = mutableListOf<String>()
        var allowed = false
        events = object : ServerEvents {
            override fun changingDimension(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String) =
                allowed.also { heard += "going $from to $to at $toFeet by $how" }
            override fun changedDimension(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String) { heard += "went to $to" }
        }
        spawn()
        val feet = session.feet
        val portal = BlockPos(kotlin.math.floor(feet.x).toInt(), kotlin.math.floor(feet.y).toInt(), kotlin.math.floor(feet.z).toInt())
        world[portal] = endPortal

        session.tickPortal()
        session.tickPortal()
        assertTrue(session.world === world, "a plugin kept them in the overworld")

        // Out of the portal and back in, they try again, and go.
        world[portal] = air
        repeat(10) { session.tickPortal() } // The portal's standing cooldown runs out.
        world[portal] = endPortal
        allowed = true
        session.tickPortal()
        assertTrue(session.world === end)
        val platform = Vec3(0.5f, 1f, 0.5f)
        assertEquals(listOf("going OVERWORLD to THE_END at $platform by Portal", "going OVERWORLD to THE_END at $platform by Portal", "went to THE_END"), heard)
    }

    @Test
    fun `a spawn point set in the End has the player respawn in the End, whether they die there or in the overworld`() {
        spawn()
        session.changeDimension(Dimension.THE_END, Vec3(0.5f, 1f, 0.5f))
        session.tickPortal()
        sent.clear()

        session.setSpawnPoint(BlockPos(3, 1, 3))
        assertEquals(Dimension.THE_END, session.spawnPointDimension)
        assertTrue(receivedPackets().any { it.contentEquals(SetSpawnPosition(SetSpawnPosition.PLAYER, BlockPos(3, 1, 3), BlockPos(3, 1, 3), Dimension.THE_END.id).encode()) })

        // Dying in the End, they respawn there.
        val ready = ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(45).writeZero(12).writeByte(Respawn.CLIENT_READY_TO_SPAWN).writeVarULong(7))
        assertTrue(session.kill())
        clientSends(ready)
        assertSame(end, session.world)
        assertEquals(Vec3(3.5f, 1f + PLAYER_EYE_HEIGHT, 3.5f), session.position)

        // Dying in the overworld, they're taken to the End once they've respawned.
        session.changeDimension(Dimension.OVERWORLD, Vec3(0.5f, -63f, 0.5f))
        session.tickPortal()
        assertSame(world, session.world)
        assertTrue(session.kill())
        clientSends(ready)
        repeat(30) { session.tickPortal() }
        assertSame(end, session.world)
        assertNear(Vec3(3.5f, 1f, 3.5f), session.feet)

        // Cleared, they respawn at the world's spawn, in the overworld.
        session.setSpawnPoint(null)
        assertEquals(Dimension.OVERWORLD, session.spawnPointDimension)
    }

    @Test
    fun `a spawn point is saved with its dimension, and loads in it`() {
        spawn()
        val arenaSaves = HashMap<UUID, NbtMap>()
        val arena = otherWorld("arena", arenaSaves)
        val uuid = session.player!!.uuid
        arenaSaves[uuid] = NbtMap.builder()
            .putString("KoreWorld", "arena").putList("Pos", NbtType.FLOAT, listOf(3.5f, -61.38f, 3.5f)).putInt("DimensionId", 0)
            .putInt("SpawnX", 4).putInt("SpawnY", 70).putInt("SpawnZ", 4).putInt("SpawnDimension", Dimension.NETHER.id)
            .build()

        assertTrue(session.moveToWorld(arena))
        assertEquals(BlockPos(4, 70, 4), session.spawnPoint)
        assertEquals(Dimension.NETHER, session.spawnPointDimension)
        repeat(2) {
            clientSends(playerAction(CHANGE_DIMENSION_ACK, BlockPos(0, 0, 0)))
            session.tickPortal()
        }

        // Leaving the arena saves it there as it was.
        assertTrue(session.moveToWorld(otherWorld("lobby", HashMap())))
        val saved = arenaSaves.getValue(uuid)
        assertEquals(listOf(4, 70, 4, Dimension.NETHER.id), listOf("SpawnX", "SpawnY", "SpawnZ", "SpawnDimension").map(saved::getInt))
    }

    @Test
    fun `plugins set a player's health, the most they can have under Health Boost, and their absorption, which the client's told`() {
        spawn()
        sent.clear()
        session.setBaseMaxHealth(40f)
        assertEquals(40f to 40f, session.baseMaxHealth to session.maxHealth)
        assertEquals(20f, session.health, "more room doesn't fill it")
        session.setHealth(35f)
        session.setAbsorption(6f)
        val shown = receivedPackets().map { it.toList() }
        assertTrue(UpdateAttributes(7, listOf(Attribute("minecraft:health", 0f, 40f, 35f, 40f), Attribute("minecraft:absorption", 0f, Float.MAX_VALUE, 6f, 0f))).encode().toList() in shown)

        // Health Boost adds to it, and ending takes the player back to it, not to 20.
        session.giveEffect(EffectLevel(Effect.HEALTH_BOOST, 0), 100, ambient = false)
        assertEquals(44f, session.maxHealth)
        session.setBaseMaxHealth(10f)
        assertEquals(14f to 14f, session.maxHealth to session.health, "health is cut down to the new most")
        session.setBaseMaxHealth(null)
        assertEquals(24f, session.maxHealth)

        session.setHealth(0f)
        assertTrue(session.dead, "none kills them")
    }

    @Test
    fun `an item goes to plugins and back with everything it was, each plugin's properties its own, which clients never see`() {
        spawn()
        val enchanted = ItemStack(sword).withEnchantments(listOf(EnchantmentLevel(SHARPNESS, 3))).withCustomName("Old")
        val first = enchanted.withDynamicProperties(
            DynamicProperties().apply {
                set("forge", "kills", JsonPrimitive(5.0))
                set("other", "secret", JsonPrimitive("hidden"))
            },
        )
        val seen = pluginItemOf(first)
        assertEquals(listOf("minecraft:iron_sword", "Old"), listOf(seen.typeId, seen.nameTag))
        assertEquals(mapOf("forge" to mapOf("kills" to JsonPrimitive(5.0)), "other" to mapOf("secret" to JsonPrimitive("hidden"))), seen.properties)

        // The forge plugin renames it, gives it lore and changes its own property: the rest stays as it was.
        val back = game.items.stackOf(seen.copy(nameTag = "Biter", lore = listOf("Sharp"), properties = mapOf("forge" to mapOf("kills" to JsonPrimitive(6.0)))))
        assertEquals(listOf(EnchantmentLevel(SHARPNESS, 3)), back.enchantments)
        assertEquals("Biter", back.customName)
        assertEquals(listOf("Sharp"), back.lore)
        assertEquals(mapOf("kills" to JsonPrimitive(6.0)), back.dynamicProperties["forge"])
        assertEquals(mapOf("secret" to JsonPrimitive("hidden")), back.dynamicProperties["other"])

        session.setItem(4, pluginItemOf(back))
        assertEquals(back, session.inventory.items[4]?.stack)
        val slot = receivedPackets().single { it.contentEquals(InventorySlot(4, back, session.inventory.items[4]!!.id).encode()) }
        assertFalse(String(slot, Charsets.ISO_8859_1).contains(DYNAMIC_PROPERTIES), "the client isn't sent what plugins keep")
        assertFailsWith<IllegalArgumentException> { game.items.stackOf(PluginItem("minecraft:moon_rock", 1)) }
    }

    @Test
    fun `plugins put armour on only where it's worn, read its points, and add items as picking them up does`() {
        spawn()
        val boots = pluginItemOf(ItemStack(helmet))
        assertFalse(session.setEquipment(EquipmentSlot.FEET, boots), "a helmet isn't worn on the feet")
        assertTrue(session.setEquipment(EquipmentSlot.HEAD, boots))
        assertEquals("minecraft:leather_helmet", session.equipment(EquipmentSlot.HEAD)?.typeId)
        assertEquals(1 to 0, session.armour)
        assertTrue(session.setEquipment(EquipmentSlot.MAINHAND, pluginItemOf(ItemStack(apple, 3))))
        assertEquals(3, session.inventory.items[session.heldSlot]?.stack?.count)

        assertEquals(0, session.addItem(PluginItem("minecraft:apple", 62)))
        assertEquals(64, session.inventory.items[session.heldSlot]?.stack?.count, "onto the stack of its kind first")
    }

    @Test
    fun `what plugins keep on a player and the most health they can have are saved, and load again`() {
        spawn()
        val arenaSaves = HashMap<UUID, NbtMap>()
        val arena = otherWorld("arena", arenaSaves)
        val uuid = session.player!!.uuid
        fun arrive() = repeat(2) {
            clientSends(playerAction(CHANGE_DIMENSION_ACK, BlockPos(0, 0, 0)))
            session.tickPortal()
        }
        assertTrue(session.moveToWorld(arena))
        arrive()
        val home = buildJsonObject {
            put("x", 1.0)
            put("y", 2.0)
            put("z", 3.0)
        }
        session.dynamicProperties.set("homes", "home", home)
        session.setBaseMaxHealth(30f)

        // Leaving the arena saves them there, and the lobby has them new, without either.
        assertTrue(session.moveToWorld(otherWorld("lobby", HashMap())))
        arrive()
        assertEquals(30f, arenaSaves.getValue(uuid).getFloat("KoreMaxHealth"))
        assertTrue(session.dynamicProperties.isEmpty)
        assertEquals(20f, session.baseMaxHealth)

        assertTrue(session.moveToWorld(arena))
        assertEquals(mapOf("home" to home), session.dynamicProperties["homes"])
        assertEquals(30f, session.baseMaxHealth)
        assertEquals(30f, session.maxHealth)
    }

    @Test
    fun `plugins' registries list what the world has, each by its identifier with minecraft, a biome with its tags`() {
        val desert = BiomeDefinitionList(listOf(BiomeDefinition("desert", null, 2f, 0f, 0f, 0.125f, 0.05f, 0, rain = false, listOf("desert", "warm"))))
        val types = pluginTypesOf(GameData(world, listOf(itemRegistry, desert), blockDefinitions, creative, mining, game.drops, game.items))
        assertEquals(mapOf("minecraft:desert" to listOf("desert", "warm")), types.biomes)
        assertTrue(stone.name in types.blocks)
        assertTrue(apple.name in types.items)
        assertTrue("minecraft:cow" in types.entities && "minecraft:player" in types.entities)
        assertTrue("minecraft:speed" in types.effects)
        assertEquals(listOf("minecraft:overworld", "minecraft:nether", "minecraft:the_end"), types.dimensions)
    }

    @Test
    fun `a charged respawn anchor used in the Nether sets the player's spawn there, which the client hears is the Nether's`() {
        spawn()
        session.changeDimension(Dimension.NETHER, Vec3(0.5f, -63f, 0.5f))
        session.tickPortal()
        sent.clear()
        nether[BlockPos(1, -63, 0)] = chargedAnchor

        clientSends(placeBlock(against = BlockPos(1, -63, 0), face = 1, slot = 0, held = 0))

        val packets = receivedPackets()
        val spawnSet = packets.map { Unpooled.wrappedBuffer(it) }.single { it.readVarUInt() == 43 }
        assertEquals(0, spawnSet.readVarInt())
        assertEquals(listOf(0, -63, 0), List(3) { spawnSet.readVarInt() })
        assertEquals(1, spawnSet.readVarInt(), "in the Nether")
        assertEquals(listOf(1, -63, 0), List(3) { spawnSet.readVarInt() }, "set by the anchor")
        assertTrue(packets.any { String(it, Charsets.ISO_8859_1).contains("tile.respawn_anchor.respawnSet") })
        assertEquals(chargedAnchor, nether.stateAt(BlockPos(1, -63, 0)), "it doesn't go off")
    }

    @Test
    fun `a matching protocol gets network settings`() {
        clientSends(requestNetworkSettings(PROTOCOL))

        assertContentEquals(bytes(0x8F, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00), receivedPacket())
    }

    @Test
    fun `a client on any version Kore speaks gets network settings`() {
        clientSends(requestNetworkSettings(GameVersion.OLDEST.protocol))

        assertContentEquals(bytes(0x8F, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00), receivedPacket())
    }

    @Test
    fun `older clients are told they're out of date`() {
        clientSends(requestNetworkSettings(PROTOCOL - 1))

        assertContentEquals(bytes(0x02, 0x00, 0x00, 0x00, 0x01), receivedPacket())
    }

    @Test
    fun `newer clients are told the server is out of date, and nothing more`() {
        clientSends(requestNetworkSettings(GameVersion.NEWEST.protocol + 1))
        clientSends(requestNetworkSettings(PROTOCOL))

        assertEquals(1, sent.size)
        assertContentEquals(bytes(0x02, 0x00, 0x00, 0x00, 0x02), receivedPacket())
    }

    @Test
    fun `an authenticated login gets login success and the pack list together`() {
        negotiateSettings()

        // The skin makes the batch big enough to be compressed, as real logins are.
        clientSends(login(authority.multiplayerToken(clientKey), skinData = "A".repeat(4096)))

        val player = session.player
        assertEquals("Steve", player?.displayName)
        assertEquals(XUID, player?.xuid)
        assertEquals(true, player?.verified)
        assertEquals("1.26.70", session.login?.clientInfo?.gameVersion)

        val (loginSuccess, packsInfo) = batches.decode(sent.single())
        assertContentEquals(bytes(0x02, 0x00, 0x00, 0x00, 0x00), loginSuccess)
        assertEquals(0x06, packsInfo[0].toInt())
    }

    @Test
    fun `resource packs end with start game, the egg's and farm animals' properties, the item registry and the biomes`() {
        logIn()

        clientSends(clientCacheStatus(supported = true))
        clientSends(packResponse(2, "downloadingfinished"))
        assertContentEquals(ResourcePackStack(baseGameVersion = "1.26.70").encode(), receivedPacket())
        assertFalse(session.isLoadingWorld)

        clientSends(packResponse(3, "resourcepackstackfinished"))
        val packets = batches.decode(sent.last())
        val (jigsaws, voxelShapes, startGame, properties) = packets
        val (registry, biomeList) = packets.subList(7, 9)
        // The client disconnects unless these two come before StartGame.
        assertEquals(0xB9, jigsaws[0].toInt() and 0xFF)
        assertEquals(0xD1, voxelShapes[0].toInt() and 0xFF)
        assertEquals(0x0B, startGame[0].toInt())
        assertEquals(0x0E, startGame[1].toInt()) // Entity ID 7, zigzagged
        assertTrue("minecraft:white_wool_stairs" in startGame.decodeToString()) // The block definitions are in there
        // The server's name, not the world's, which no packet can change once a player moves to another.
        assertTrue(config.name in startGame.decodeToString() && config.level !in startGame.decodeToString())
        val climates = EnumProperty("minecraft:climate_variant", listOf("temperate", "warm", "cold"))
        assertContentEquals(SyncActorProperty("minecraft:egg", listOf(climates)).encode(), properties)
        // A cow, pig and chicken have their climate variant too, and their voices.
        assertContentEquals(SyncActorProperty("minecraft:cow", listOf(climates, EnumProperty("minecraft:sound_variant", listOf("default", "moody")))).encode(), packets[4])
        assertContentEquals(SyncActorProperty("minecraft:chicken", listOf(climates, EnumProperty("minecraft:sound_variant", listOf("default", "picky")))).encode(), packets[6])
        assertContentEquals(itemRegistry.encode(), registry)
        assertContentEquals(biomes.encode(), biomeList)
        assertTrue(session.isLoadingWorld)
        assertTrue(session.cacheSupported)
    }

    @Test
    fun `the chunk radius is what the client asks for, within kore's view distance`() {
        loadWorld()

        clientSends(requestChunkRadius(radius = 6, maxRadius = 16))
        assertContentEquals(bytes(0x46, 0x0C), receivedPackets().first())

        clientSends(requestChunkRadius(radius = 32, maxRadius = 32))
        assertContentEquals(bytes(0x46, 0x10), receivedPackets().first())
        assertEquals(8, session.chunkRadius)

        clientSends(requestChunkRadius(radius = 12, maxRadius = 4))
        assertEquals(4, session.chunkRadius)
    }

    @Test
    fun `chunks in view go out nearest first, then the player may spawn`() {
        loadWorld()

        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        val packets = receivedPackets()

        // ChunkRadiusUpdated, NetworkChunkPublisherUpdate, the 13 chunks within two of the spawn, then PlayStatus.
        assertEquals(listOf(0x46, 0x79) + List(13) { 0x3A } + 0x02, packets.map { it[0].toInt() })
        assertContentEquals(bytes(0x3A, 0x00, 0x00), packets[2].copyOf(3)) // Chunk 0, 0 first
        assertContentEquals(bytes(0x02, 0x00, 0x00, 0x00, 0x03), packets.last()) // PLAYER_SPAWN
        assertFalse(session.isInGame)
    }

    @Test
    fun `a wider view sends only the chunks the client doesn't have`() {
        loadWorld()
        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        sent.clear()

        clientSends(requestChunkRadius(radius = 3, maxRadius = 3))

        // 29 chunks are in view now, and 13 of them went out already. The player doesn't spawn twice.
        assertEquals(listOf(0x46, 0x79) + List(16) { 0x3A }, receivedPackets().map { it[0].toInt() })
    }

    @Test
    fun `chunks right around the player go at once, and the rest of the view follows nearest first, at the player's rate`() {
        loadWorld()
        clientSends(requestChunkRadius(radius = 8, maxRadius = 8))

        // The 29 chunks within three of the spawn go now, and the other 168 of the 197 in view wait.
        assertEquals(29, receivedPackets().count { it[0].toInt() == 0x3A })
        assertEquals(168, session.chunksWaiting)

        sent.clear()
        // No more than the server lets go: the nearest of those waiting.
        assertEquals(8, session.sendWaitingChunks(most = 8))
        val chunks = receivedPackets().filter { it[0].toInt() == 0x3A }.map { Unpooled.wrappedBuffer(it, 1, it.size - 1).let { body -> body.readVarInt() to body.readVarInt() } }
        assertEquals(8, chunks.size)
        assertTrue(chunks.all { (x, z) -> x * x + z * z == 10 }, "the next nearest ring, $chunks")
        // 400 a second is 20 a tick, which builds up to 40 while the server holds them back, and no more.
        assertEquals(12 + 20, session.sendWaitingChunks(most = Int.MAX_VALUE))
        assertEquals(20, session.sendWaitingChunks(most = Int.MAX_VALUE))
        repeat(10) { session.sendWaitingChunks(most = Int.MAX_VALUE) }
        assertEquals(0, session.chunksWaiting)
    }

    @Test
    fun `the player is in the game once the client initialises its own runtime ID`() {
        loadWorld()
        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))

        clientSends(setLocalPlayerAsInitialised(runtimeId = 8))
        assertFalse(session.isInGame)

        clientSends(setLocalPlayerAsInitialised(runtimeId = 7))
        assertTrue(session.isInGame)

        // Then the client learns about its own player: its actor data, attributes and abilities, and the commands it may run; then the
        // time, and the weather, rain and thunder each stopped.
        assertEquals(listOf(0x27, 0x1D, 0xBB, 0x4C, 0x0A, 0x19, 0x19), batches.decode(sent.last()).map { it[0].toInt() and 0xFF })
    }

    @Test
    fun `everyone hears a player joined half a second after their loading screen closes`() {
        loadWorld()
        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        clientSends(loadingScreen(type = 1))
        assertTrue(scheduled.isEmpty())

        // The screen closing and the player being initialised come together, as the client sends them.
        clientSends(loadingScreen(type = 2), setLocalPlayerAsInitialised(runtimeId = 7))
        sent.clear()
        val (ticks, announce) = scheduled.single()
        assertEquals(10, ticks)

        announce()
        val joined = Text(Text.TRANSLATION, "\u00a7e%multiplayer.player.joined", parameters = listOf("Steve"), needsTranslation = true)
        assertContentEquals(joined.encode(), receivedPacket())
    }

    @Test
    fun `plugins hear a player loaded once they're in and their loading screen has closed, and only the once`() = playerLoads(screenFirst = false)

    @Test
    fun `plugins hear a player loaded with a loading screen closed before they're in, once they are`() = playerLoads(screenFirst = true)

    private fun playerLoads(screenFirst: Boolean) {
        val heard = mutableListOf<String>()
        events = object : ServerEvents {
            override fun playerSpawned(player: PluginPlayer, initial: Boolean) { heard += "spawn" }
            override fun playerLoaded(player: PluginPlayer) { heard += "load ${player.name}" }
        }
        loadWorld()
        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        if (screenFirst) {
            clientSends(loadingScreen(type = 2))
            assertEquals(emptyList(), heard, "not before they're in the game")
            clientSends(setLocalPlayerAsInitialised(runtimeId = 7))
        } else {
            clientSends(setLocalPlayerAsInitialised(runtimeId = 7))
            assertEquals(listOf("spawn"), heard, "not before their loading screen closes")
            clientSends(loadingScreen(type = 2))
        }
        clientSends(loadingScreen(type = 2))
        assertEquals(listOf("spawn", "load Steve"), heard)
    }

    @Test
    fun `every batch in and out goes to the packet log, and logins only by size`() {
        val packetLog = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger("org.koremc.packets") as Logger
        logger.addAppender(packetLog)
        try {
            loadWorld()
            clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        } finally {
            logger.detachAppender(packetLog)
        }

        val lines = packetLog.list.map { it.formattedMessage.substringBefore(" (") }
        assertTrue(lines.any { it.startsWith("<- network 9876543210123456789: Login(protocol=2259, ") })
        assertEquals(
            listOf(
                "<- Steve: RequestChunkRadius(radius=2, maxRadius=2)",
                "-> Steve: ChunkRadiusUpdated, NetworkChunkPublisherUpdate",
                "-> Steve: LevelChunk x13",
                "-> Steve: PlayStatus",
            ),
            lines.takeLast(4),
        )
    }

    @Test
    fun `moving within a chunk only updates where the player is`() {
        spawn()

        clientSends(playerAuthInput(Vec3(8.5f, -61.38f, 8.5f)))

        assertEquals(Vec3(8.5f, -61.38f, 8.5f), session.position)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `straying two chunks moves the view and sends the chunks that came into it`() {
        spawn()

        clientSends(playerAuthInput(Vec3(16.5f, -61.38f, 8.5f)))
        assertTrue(sent.isEmpty())

        clientSends(playerAuthInput(Vec3(32.5f, -61.38f, 8.5f)))
        val packets = receivedPackets()

        val cameIntoView = chunksAround(ChunkPos(2, 0), 2) - chunksAround(ChunkPos(0, 0), 2).toSet()
        // The view now centres on block 32, -62, 8, two chunks out (32 blocks), and has no saved chunks.
        assertContentEquals(bytes(0x79, 0x40, 0x7B, 0x10, 0x20, 0x00, 0x00, 0x00, 0x00), packets.first())
        assertEquals(List(cameIntoView.size) { 0x3A }, packets.drop(1).map { it[0].toInt() })
        assertEquals(8, cameIntoView.size)
    }

    @Test
    fun `stepping back and forth over a chunk border sends nothing`() {
        spawn()

        repeat(3) {
            clientSends(playerAuthInput(Vec3(16.5f, -61.38f, 16.5f))) // Diagonally into chunk 1, 1
            clientSends(playerAuthInput(Vec3(15.5f, -61.38f, 15.5f))) // And back into chunk 0, 0
        }

        assertTrue(sent.isEmpty())
    }

    @Test
    fun `once the view has moved, stepping back doesn't move it again`() {
        spawn()
        clientSends(playerAuthInput(Vec3(32.5f, -61.38f, 8.5f)))
        sent.clear()

        clientSends(playerAuthInput(Vec3(31.5f, -61.38f, 8.5f))) // Back into chunk 1, 0, one from the new centre
        clientSends(playerAuthInput(Vec3(32.5f, -61.38f, 8.5f)))

        assertTrue(sent.isEmpty())
    }

    @Test
    fun `impossible positions are ignored`() {
        spawn()
        val start = session.position

        clientSends(playerAuthInput(Vec3(Float.NaN, 0f, 0f)))
        clientSends(playerAuthInput(Vec3(4e7f, 0f, 0f)))

        assertEquals(start, session.position)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a move farther than the player can go is refused, and the client put back`() {
        config = config.copy(movementChecks = MovementChecks())
        spawn()
        val start = session.position

        clientSends(playerAuthInput(Vec3(start.x + 20f, start.y, start.z), tick = 120))

        assertEquals(start, session.position)
        val correction = CorrectPlayerMovePrediction(start, Vec3(0f, 0f, 0f), 0f, 0f, false, 120)
        assertTrue(receivedPackets().any { it.contentEquals(correction.encode()) })

        // Until the client has the correction, it goes on from where it was, quietly refused.
        clientSends(playerAuthInput(Vec3(start.x + 20.2f, start.y, start.z), tick = 121))
        assertEquals(start, session.position)
        assertTrue(sent.isEmpty())

        clientSends(playerAuthInput(Vec3(start.x + 0.2f, start.y, start.z), tick = 122))
        assertEquals(Vec3(start.x + 0.2f, start.y, start.z), session.position)
    }

    @Test
    fun `moving farther than the player can again and again gets them kicked`() {
        config = config.copy(movementChecks = MovementChecks())
        spawn()
        val start = session.position
        // Two seconds standing still, past what spawning lets go.
        repeat(40) { clientSends(playerAuthInput(start)) }

        repeat(5) {
            clientSends(playerAuthInput(Vec3(start.x, start.y + 30f, start.z)))
            repeat(9) { clientSends(playerAuthInput(start)) }
        }

        assertTrue(receivedPackets().any { it.contentEquals(Disconnect(Disconnect.Reason.KICKED_FOR_EXPLOIT, "Kicked for moving in ways the game doesn't allow").encode()) })
    }

    @Test
    fun `a jump with nothing under the player puts them back where they were last on the ground, but one off the ground doesn't`() {
        config = config.copy(movementChecks = MovementChecks(reach = false))
        spawn()
        clientSends(playerAuthInput(standing))
        clientSends(playerAuthInput(Vec3(standing.x, standing.y + 0.42f, standing.z), inputs = listOf(START_JUMPING)))
        assertNear(Vec3(standing.x, standing.y + 0.42f, standing.z), session.position)

        // Up in the air, and jumping again there, as a fly hack does.
        repeat(8) { clientSends(playerAuthInput(Vec3(standing.x, standing.y + 10f, standing.z))) }
        sent.clear()
        clientSends(playerAuthInput(Vec3(standing.x, standing.y + 10.4f, standing.z), inputs = listOf(START_JUMPING)))

        // Back where they were last near the ground: at the top of their real jump's first tick, a hair over it.
        val back = Vec3(standing.x, standing.y + 0.42f, standing.z)
        assertNear(back, session.position)
        assertTrue(receivedPackets().any { it.contentEquals(MovePlayer(7, session.position, 0f, 0f, 0f, onGround = false, teleport = true).encode()) })
    }

    @Test
    fun `with movement checks off, any move is taken`() {
        config = config.copy(movementChecks = MovementChecks(reach = false, flying = false, vehicles = false))
        spawn()
        val far = Vec3(session.position.x + 20f, session.position.y, session.position.z)

        clientSends(playerAuthInput(far))

        assertEquals(far, session.position)
    }

    @Test
    fun `sneaking shows in the player's flags and height, at the input's tick`() {
        spawn()

        clientSends(playerAuthInput(standing, inputs = listOf(SNEAKING), tick = 101))
        assertContentEquals(playerData(ActorFlag.SNEAKING, height = 1.49f, tick = 101), receivedPacket())
        assertTrue(session.sneaking)

        sent.clear()
        clientSends(playerAuthInput(standing, inputs = listOf(SNEAKING), tick = 102)) // Still holding it
        assertTrue(sent.isEmpty())

        clientSends(playerAuthInput(standing, tick = 103))
        assertContentEquals(playerData(height = 1.8f, tick = 103), receivedPacket())
        assertFalse(session.sneaking)
    }

    @Test
    fun `sprinting starts and stops with the client's flags`() {
        spawn()

        clientSends(playerAuthInput(standing, inputs = listOf(START_SPRINTING), tick = 101))
        assertContentEquals(playerData(ActorFlag.SPRINTING, height = 1.8f, tick = 101), receivedPacket())

        sent.clear()
        clientSends(playerAuthInput(standing, tick = 102)) // Still sprinting: there's no flag held for it
        assertTrue(sent.isEmpty())
        assertTrue(session.sprinting)

        clientSends(playerAuthInput(standing, inputs = listOf(STOP_SPRINTING), tick = 103))
        assertContentEquals(playerData(height = 1.8f, tick = 103), receivedPacket())
        assertFalse(session.sprinting)
    }

    @Test
    fun `swimming and gliding lie the player flat, as their flags and height say, or the client neither swims nor glides`() {
        spawn()

        clientSends(playerAuthInput(standing, inputs = listOf(START_SWIMMING), tick = 101))
        assertContentEquals(playerData(ActorFlag.SWIMMING, height = 0.6f, tick = 101), receivedPacket())
        clientSends(playerAuthInput(standing, inputs = listOf(STOP_SWIMMING), tick = 102))
        assertContentEquals(playerData(height = 1.8f, tick = 102), receivedPacket())
        clientSends(playerAuthInput(standing, inputs = listOf(START_GLIDING), tick = 103))
        assertContentEquals(playerData(ActorFlag.GLIDING, height = 0.6f, tick = 103), receivedPacket())
    }

    @Test
    fun `sneaking ends a sprint, except in flight`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()

        clientSends(playerAuthInput(standing, inputs = listOf(START_SPRINTING)))
        clientSends(playerAuthInput(standing, inputs = listOf(SNEAKING)))
        assertFalse(session.sprinting)
        assertTrue(session.sneaking)

        clientSends(playerAuthInput(standing, inputs = listOf(START_FLYING, START_SPRINTING)))
        clientSends(playerAuthInput(standing, inputs = listOf(SNEAKING))) // Descending
        assertTrue(session.sprinting)
        assertTrue(session.sneaking)
    }

    @Test
    fun `the inventory opens when the client asks, once`() {
        spawn()

        clientSends(interact(action = 6, target = 7))
        // The player's own inventory, at the block they're in: in this one-layer world, their eyes start at 0.5, -61.38, 0.5.
        assertContentEquals(ContainerOpen(0, 0xFF, BlockPos(0, -62, 0), entityId = -1).encode(), receivedPacket())

        sent.clear()
        clientSends(interact(action = 6, target = 7)) // Asked again before the answer arrived
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a form goes to the player, each answer goes to whoever showed it, and leaving gives up on the rest`() {
        spawn()
        val answers = mutableListOf<Pair<Int, FormAnswer>>()
        for (form in 1..4) session.showForm("""{"type":"form","title":"$form"}""") { answers += form to it }
        val requests = receivedPackets().map { Unpooled.wrappedBuffer(it) }.filter { it.readVarUInt() == 100 }
        assertEquals((1..4).map { it to """{"type":"form","title":"$it"}""" }, requests.map { it.readVarUInt() to it.readString() })

        clientSends(modalFormResponse(2, "0"))
        clientSends(modalFormResponse(1, null, cancel = 1))
        clientSends(modalFormResponse(3, "null"))
        clientSends(modalFormResponse(2, "1")) // Answered already
        clientSends(modalFormResponse(9, "0")) // Never shown
        session.closeForms()
        assertEquals(310, Unpooled.wrappedBuffer(receivedPacket()).readVarUInt())
        session.leave()

        assertEquals(
            listOf(
                2 to FormAnswer.Answered("0"), 1 to FormAnswer.Cancelled(busy = true), 3 to FormAnswer.Answered("null"),
                4 to FormAnswer.Rejected(FormAnswer.PLAYER_QUIT),
            ),
            answers,
        )
    }

    @Test
    fun `a form with an image from the web has the player's experience sent again as it's up, so the client fetches the image`() {
        spawn()
        var shown = 0
        fun nudgedAt(json: String, answerAfter: Int? = null): List<Int> {
            session.showForm(json) {}
            val id = ++shown
            sent.clear()
            return (0 until 25).filter { tick ->
                if (tick == answerAfter) clientSends(modalFormResponse(id, "0"))
                session.tickScreen()
                receivedPackets().any { Unpooled.wrappedBuffer(it).readVarUInt() == 29 }
            }
        }

        val web = """{"type":"form","elements":[{"type":"button","text":"A","image":{"type":"url","data":"https://example.com/a.png"}}]}"""
        assertEquals(listOf(2, 10, 20), nudgedAt(web))
        assertEquals(listOf(2), nudgedAt(web, answerAfter = 5))
        assertEquals(emptyList(), nudgedAt("""{"type":"form","elements":[{"type":"button","text":"A","image":{"type":"path","data":"textures/a"}}]}"""))
    }

    @Test
    fun `a virtual container opens as a chest's screen, its plugin hears what's moved and can stop it, and either side closes it`() {
        spawn()
        val heard = mutableListOf<String>()
        val listener = object : VirtualContainerListener {
            override fun changing(player: org.koremc.plugin.PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?): Boolean {
                heard += "changing $slot ${before?.amount} ${after?.amount}"
                return slot != 8
            }

            override fun changed(player: org.koremc.plugin.PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?) {
                heard += "changed $slot ${before?.amount} ${after?.amount}"
            }

            override fun closed(player: org.koremc.plugin.PluginPlayer, items: List<PluginItem?>, reason: String) {
                heard += "closed ${items.mapNotNull { it?.amount }} $reason"
            }
        }
        var ids = 5000
        val shop = WorldVirtualContainer(9, "Shop", listener, game.items) { ids++ }
        shop.setItem(0, PluginItem("minecraft:apple", 2))

        assertNull(shop.open(session))
        val opened = Unpooled.wrappedBuffer(receivedPackets().single { Unpooled.wrappedBuffer(it).readVarUInt() == 366 })
        opened.readVarUInt()
        opened.readUnsignedByte()
        assertEquals(1L, opened.readVarULong())
        assertEquals("Shop", opened.readString())
        assertEquals(9, opened.readVarUInt())
        assertEquals("ContainerScreenOpen", shop.open(session))
        assertEquals(listOf<Any>(session), shop.viewers)

        clientSends(move(-1, ContainerName.VIRTUAL_CONTAINER, 0, ContainerName.HOTBAR, 3, stackId = shop.slots[0]!!.id))
        assertTrue(accepted())
        assertEquals(1, shop.slots[0]?.stack?.count)
        clientSends(move(-3, ContainerName.HOTBAR, 3, ContainerName.VIRTUAL_CONTAINER, 8, stackId = session.inventory.items[3]!!.id))
        assertFalse(accepted())
        assertNull(shop.slots[8])
        assertEquals(1, session.inventory.items[3]?.stack?.count)

        // The server closes it, and waits on the client to say it has before another opens.
        assertEquals(1, shop.close(null))
        assertTrue(receivedPackets().any { it.contentEquals(VirtualContainerClosePacket(1, 0, 2).encode()) })
        assertEquals("PreviousScreenClosing", shop.open(session))
        clientSends(virtualClose(1, kind = 1, cause = 2))
        assertTrue(receivedPackets().any { it.contentEquals(VirtualContainerClosePacket(1, 2, 0).encode()) })

        // The client couldn't show it, as the player was busy.
        assertNull(shop.open(session))
        clientSends(virtualClose(2, kind = 1, cause = 3))
        assertEquals(emptyList(), shop.viewers)

        // Spectators can't look in.
        assertNull(shop.open(session))
        session.changeGameMode(GameMode.SPECTATOR)
        assertEquals("PlayerSpectating", shop.open(session))

        assertEquals(
            listOf("changing 0 2 1", "changed 0 2 1", "changing 8 null 1", "closed [1] ServerClosed", "closed [1] UserBusy", "closed [1] PlayerSpectating"),
            heard,
        )
    }

    @Test
    fun `closing the inventory is agreed to, and it can open again`() {
        spawn()
        clientSends(interact(action = 6, target = 7))

        clientSends(containerClose(window = 0, type = 0xFF))
        assertContentEquals(ContainerClose(0, 0).encode(), receivedPacket())

        clientSends(interact(action = 6, target = 7))
        assertEquals(0x2E, receivedPacket()[0].toInt())
    }

    @Test
    fun `chat closing the inventory needs no answer`() {
        spawn()
        clientSends(interact(action = 6, target = 7))
        sent.clear()

        clientSends(containerClose(window = 0xFF, type = 0xFF))
        assertTrue(sent.isEmpty())

        clientSends(interact(action = 6, target = 7))
        assertEquals(0x2E, receivedPacket()[0].toInt())
    }

    @Test
    fun `in game, the packet log only quietens movement`() {
        spawn()
        val packetLog = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger("org.koremc.packets") as Logger
        logger.level = ch.qos.logback.classic.Level.TRACE
        logger.addAppender(packetLog)
        try {
            clientSends(playerAuthInput(standing))
            clientSends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(351).writeZero(4))) // A packet Kore doesn't handle
        } finally {
            logger.detachAppender(packetLog)
            logger.level = null
        }

        assertEquals(listOf("TRACE", "DEBUG"), packetLog.list.map { it.level.toString() })
    }

    @Test
    fun `item stack requests get an answer each`() {
        spawn()

        // Request -1 picks the first creative item. This player isn't in creative mode, so it's turned down.
        val request = ByteBufUtil.getBytes(
            Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(-1)
                .writeVarUInt(1).writeVarUInt(12).writeByte(14).writeVarUInt(1).writeByte(1)
                .writeVarUInt(0).writeIntLE(0),
        )
        clientSends(request)

        // ItemStackResponse: one response, rejected (1), for request -1 (zigzagged to 1), with no containers.
        assertContentEquals(bytes(0x94, 0x01, 0x01, 0x01, 0x01, 0x00), receivedPacket())
    }

    @Test
    fun `a plugin stopping a break or a placing leaves the block as it was, and the client sees it back, and one that lets them hears of it after`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        val heard = mutableListOf<String>()
        var allowed = false
        events = object : ServerEvents {
            override fun breaking(player: PluginPlayer, pos: BlockPos, block: String) = allowed.also { heard += "breaking $block at $pos" }
            override fun broke(player: PluginPlayer, pos: BlockPos, block: String) { heard += "broke $block" }
            override fun placing(player: PluginPlayer, pos: BlockPos, block: String, replaced: String) = allowed.also { heard += "placing $block over $replaced at $pos" }
            override fun placed(player: PluginPlayer, pos: BlockPos, block: String) { heard += "placed $block" }
        }
        spawn()
        pickPlanksIntoHotbar()

        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(1, -64, 0)))
        assertEquals(stone.networkId, world.blockAt(BlockPos(1, -64, 0)))
        assertTrue(receivedPackets().any { it.contentEquals(UpdateBlock(BlockPos(1, -64, 0), stone.networkId).encode()) })
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0))
        assertEquals(AIR_NETWORK_ID, world.blockAt(BlockPos(1, -63, 0)))

        allowed = true
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0))
        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(2, -64, 0)))
        assertEquals(planks.networkId, world.blockAt(BlockPos(1, -63, 0)))
        assertEquals(
            listOf(
                "breaking minecraft:stone at ${BlockPos(1, -64, 0)}", "placing minecraft:oak_planks over minecraft:air at ${BlockPos(1, -63, 0)}",
                "placing minecraft:oak_planks over minecraft:air at ${BlockPos(1, -63, 0)}", "placed minecraft:oak_planks",
                "breaking minecraft:stone at ${BlockPos(2, -64, 0)}", "broke minecraft:stone",
            ),
            heard,
        )
    }

    @Test
    fun `plugins hear game mode changes, clicks, levers, hotbar slots, hurts and deaths, and can stop a change or a click`() {
        val heard = mutableListOf<String>()
        var allowed = false
        events = object : ServerEvents {
            override fun changingGameMode(player: PluginPlayer, from: GameMode, to: GameMode) = allowed.also { heard += "changing $from to $to" }
            override fun changedGameMode(player: PluginPlayer, from: GameMode, to: GameMode) { heard += "changed $from to $to" }
            override fun interactingWithBlock(player: PluginPlayer, pos: BlockPos, click: BlockClick, item: PluginItem?) =
                allowed.also { heard += "clicking $pos ${click.face} ${click.faceLocation.y} ${click.first} ${item?.typeId}" }
            override fun interactedWithBlock(player: PluginPlayer, pos: BlockPos, click: BlockClick, before: PluginItem?, item: PluginItem?) { heard += "clicked $pos" }
            override fun pulledLever(player: PluginPlayer, pos: BlockPos, powered: Boolean) { heard += "lever $pos $powered" }
            override fun selectedSlot(player: PluginPlayer, from: Int, to: Int, item: PluginItem?) { heard += "slot $from to $to" }
            override fun hurt(player: PluginPlayer, damage: Float, cause: String, by: PluginPlayer?) { heard += "hurt $damage $cause" }
            override fun died(player: PluginPlayer, cause: String, by: PluginPlayer?) { heard += "died $cause" }
        }
        spawn()

        assertFalse(session.changeGameMode(GameMode.CREATIVE))
        assertEquals(GameMode.SURVIVAL, session.gameMode)
        val lever = BlockPos(1, -63, 0)
        world[lever] = levers[0]
        receivedPackets()
        clientSends(placeBlock(against = lever, face = 1, slot = 0, held = 0))
        assertEquals(levers[0], world.stateAt(lever), "a plugin stopped the click")
        assertTrue(receivedPackets().any { it.contentEquals(UpdateBlock(lever, levers[0].networkId).encode()) }, "the client sees the lever as it was")

        allowed = true
        clientSends(placeBlock(against = lever, face = 1, slot = 0, held = 0))
        assertEquals(levers[1], world.stateAt(lever))
        clientSends(mobEquipment(slot = 4))
        session.hurt(4f, DamageCause.FALL)
        session.kill()
        assertEquals(
            listOf(
                "changing SURVIVAL to CREATIVE", "clicking $lever Up 1.0 true null",
                "clicking $lever Up 1.0 true null", "lever $lever true", "clicked $lever",
                "slot 0 to 4", "hurt 4.0 fall", "died selfDestruct",
            ),
            heard,
        )
        heard.clear()
        assertTrue(session.changeGameMode(GameMode.CREATIVE))
        assertEquals(listOf("changing SURVIVAL to CREATIVE", "changed SURVIVAL to CREATIVE"), heard)
    }

    @Test
    fun `plugins change how much a player is hurt and healed and how long an effect lasts, or stop them, and hear of joins, health and sneaking`() {
        val heard = mutableListOf<String>()
        var healingAllowed = false
        events = object : ServerEvents {
            override fun hurting(player: PluginPlayer, damage: Float, cause: String, by: PluginPlayer?) = (damage / 2).also { heard += "hurting $damage $cause" }
            override fun healing(player: PluginPlayer, amount: Float, cause: String) = amount.takeIf { healingAllowed }.also { heard += "healing $amount $cause" }
            override fun healed(player: PluginPlayer, amount: Float, cause: String) { heard += "healed $amount" }
            override fun healthChanged(player: PluginPlayer, from: Float, to: Float) { heard += "health $from to $to" }
            override fun addingEffect(player: PluginPlayer, effect: String, amplifier: Int, ticks: Int) = 40.also { heard += "adding $effect $amplifier $ticks" }
            override fun addedEffect(player: PluginPlayer, effect: String, amplifier: Int, ticks: Int) { heard += "added $effect $ticks" }
            override fun playerJoined(entityId: Long, name: String, world: String) { heard += "join $entityId" }
            override fun sneaking(player: PluginPlayer, started: Boolean) { heard += "sneaking $started" }
        }
        spawn()

        assertTrue(session.hurt(4f, DamageCause.FALL))
        assertEquals(18f, session.vitals.health, "a plugin halved it")
        session.heal(1f, "Regeneration")
        assertEquals(18f, session.vitals.health, "a plugin stopped it")
        healingAllowed = true
        session.heal(1f)
        assertEquals(19f, session.vitals.health)
        session.setEffect(EffectLevel(Effect.SPEED, 1), 600, particles = true)
        clientSends(playerAuthInput(standing, inputs = listOf(SNEAKING)))
        clientSends(playerAuthInput(standing))
        assertEquals(
            listOf(
                "join 7", "hurting 4.0 fall", "health 20.0 to 18.0", "healing 1.0 Regeneration", "healing 1.0 Heal", "health 18.0 to 19.0", "healed 1.0",
                "adding minecraft:speed 1 600", "added minecraft:speed 40", "sneaking true", "sneaking false",
            ),
            heard,
        )
    }

    @Test
    fun `a plugin can let a survival player fly, at its own speeds, until their game mode changes, and stop them`() {
        spawn()
        receivedPackets()
        clientSends(playerAuthInput(standing, inputs = listOf(START_FLYING)))
        assertFalse(session.isFlying, "a survival player can't fly unless a plugin lets them")
        receivedPackets()

        session.allowFlight(true)
        assertTrue(session.mayFly)
        val survival = abilitiesFor(GameMode.SURVIVAL)
        assertContentEquals(UpdateAbilities(7, PermissionLevel.MEMBER, survival + Ability.MAY_FLY, PLAYER_WALK_SPEED, 0.05f, 1f).encode(), receivedPackets().single())

        session.changeFlySpeed(0.2f, 0.5f)
        assertContentEquals(UpdateAbilities(7, PermissionLevel.MEMBER, survival + Ability.MAY_FLY, PLAYER_WALK_SPEED, 0.2f, 0.5f).encode(), receivedPackets().single())
        // The same again changes nothing, so the client hears nothing: told while they land, it would have them fly on for a moment.
        session.changeFlySpeed(0.2f, 0.5f)
        session.allowFlight(true)
        assertTrue(receivedPackets().isEmpty())

        // Their game mode decides again once it changes, but the speeds stay.
        session.changeGameMode(GameMode.ADVENTURE)
        assertFalse(session.mayFly)
        val adventure = UpdateAbilities(7, PermissionLevel.MEMBER, abilitiesFor(GameMode.ADVENTURE), PLAYER_WALK_SPEED, 0.2f, 0.5f).encode()
        assertTrue(receivedPackets().any { it.contentEquals(adventure) })

        session.changeGameMode(GameMode.CREATIVE)
        session.allowFlight(false)
        assertFalse(session.mayFly)
        assertContentEquals(
            UpdateAbilities(7, PermissionLevel.MEMBER, abilitiesFor(GameMode.CREATIVE) - Ability.MAY_FLY, PLAYER_WALK_SPEED, 0.2f, 0.5f).encode(),
            receivedPackets().last(),
        )
        clientSends(playerAuthInput(standing, inputs = listOf(START_FLYING)))
        assertFalse(session.isFlying, "nor a creative one a plugin stopped")
        session.allowFlight(null)
        assertTrue(session.mayFly)
        receivedPackets()
        // Letting a creative player fly, who may anyway, changes nothing.
        session.allowFlight(true)
        assertTrue(receivedPackets().isEmpty())
    }

    @Test
    fun `creative players break blocks, and see them go with particles`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()

        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(1, -64, 0)))

        val (update, particles) = batches.decode(sent.single())
        assertContentEquals(UpdateBlock(BlockPos(1, -64, 0), AIR_NETWORK_ID).encode(), update)
        assertContentEquals(LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, Vec3(1.5f, -63.5f, 0.5f), stone.networkId).encode(), particles)
        assertEquals(AIR_NETWORK_ID, world.blockAt(BlockPos(1, -64, 0)))

        // The client can report the same break twice, and the second changes nothing.
        sent.clear()
        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(1, -64, 0)))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `in creative, a sword only hits, so a break with one is put back`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        session.give(ItemStack(sword))
        sent.clear()

        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(1, -64, 0)))
        assertEquals(stone.networkId, world.blockAt(BlockPos(1, -64, 0)))
        assertContentEquals(UpdateBlock(BlockPos(1, -64, 0), stone.networkId).encode(), receivedPacket())
    }

    @Test
    fun `a block holding water leaves it when broken, which the client reporting the break twice doesn't break too`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        val pos = BlockPos(1, -63, 0)
        world[pos] = planks
        world.setLiquid(pos, water[0])

        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, pos))
        assertEquals(water[1], world.stateAt(pos))
        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, pos))
        assertEquals(water[1], world.stateAt(pos), "water doesn't break")
    }

    @Test
    fun `a torch falls a tick after the block holding it up, though it's in the next chunk`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        // Chunk 0, 0 starts at x 0, so the torch is in chunk -1, 0.
        world[BlockPos(0, -63, 1)] = stone
        world[BlockPos(-1, -63, 1)] = torch

        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(0, -63, 1)))
        assertEquals(torch, world.stateAt(BlockPos(-1, -63, 1)))
        listOf(session).tickBlocks(game, dropItems = false)

        val (block, fallen) = sent.map { batches.decode(it) }
        assertContentEquals(UpdateBlock(BlockPos(0, -63, 1), AIR_NETWORK_ID).encode(), block[0])
        assertContentEquals(UpdateBlock(BlockPos(-1, -63, 1), AIR_NETWORK_ID).encode(), fallen[0])
        assertContentEquals(LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, Vec3(-0.5f, -62.5f, 1.5f), torch.networkId).encode(), fallen[1])
    }

    @Test
    fun `a block that starts falling shows falling before it goes from where it was, and where it lands before it stops falling`() {
        spawn()
        val from = BlockPos(1, -60, 0)
        world[from] = sand
        fun packetId(packet: ByteArray) = Unpooled.wrappedBuffer(packet).readVarUInt() and 0x3FF

        repeat(3) { listOf(session).tickBlocks(game, dropItems = false) }
        val started = sent.flatMap { batches.decode(it) }
        val appeared = started.indexOfFirst { packetId(it) == ADD_ACTOR }
        val left = started.indexOfFirst { it.contentEquals(UpdateBlock(from, AIR_NETWORK_ID).encode()) }
        assertTrue(appeared in 0 until left, "the falling block appears at $appeared, before the block goes at $left")

        sent.clear()
        while (world.fallingBlocks.isNotEmpty()) listOf(session).tickBlocks(game, dropItems = false)
        val landed = sent.flatMap { batches.decode(it) }
        val placed = landed.indexOfFirst { it.contentEquals(UpdateBlock(BlockPos(1, -63, 0), sand.networkId).encode()) }
        val gone = landed.indexOfFirst { packetId(it) == REMOVE_ACTOR }
        assertTrue(placed in 0 until gone, "the block lands at $placed, before the falling block goes at $gone")
    }

    @Test
    fun `breaks kore refuses are put back`() {
        spawn()

        // A creative break, from a player in survival.
        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(1, -64, 0)))
        assertContentEquals(UpdateBlock(BlockPos(1, -64, 0), stone.networkId).encode(), receivedPacket())

        // A block 19 away, past even creative reach.
        clientSends(playerAction(CREATIVE_DESTROY_BLOCK, BlockPos(20, -64, 0)))
        assertContentEquals(UpdateBlock(BlockPos(20, -64, 0), stone.networkId).encode(), receivedPacket())
        assertEquals(stone.networkId, world.blockAt(BlockPos(1, -64, 0)))
    }

    @Test
    fun `a held block is placed, heard, and the client is told what's at both spots`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickPlanksIntoHotbar()

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0))

        val (shown, corrections) = sent.map { batches.decode(it) }
        assertContentEquals(UpdateBlock(BlockPos(1, -63, 0), planks.networkId).encode(), shown[0])
        assertContentEquals(LevelSoundEvent(LevelSoundEvent.PLACE, Vec3(1.5f, -62.5f, 0.5f), planks.networkId).encode(), shown[1])
        assertContentEquals(UpdateBlock(BlockPos(1, -64, 0), stone.networkId).encode(), corrections.single()) // The block clicked
        assertEquals(planks.networkId, world.blockAt(BlockPos(1, -63, 0)))
    }

    @Test
    fun `without the block in hand, nothing is placed, and the client is put right`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0))

        val corrections = batches.decode(sent.single())
        assertContentEquals(UpdateBlock(BlockPos(1, -64, 0), stone.networkId).encode(), corrections[0])
        assertContentEquals(UpdateBlock(BlockPos(1, -63, 0), AIR_NETWORK_ID).encode(), corrections[1])
        assertEquals(AIR_NETWORK_ID, world.blockAt(BlockPos(1, -63, 0)))
    }

    @Test
    fun `a placement the client found doesn't work is left alone, without an answer`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickPlanksIntoHotbar()

        // Planks going inside the player, say. The client tries again every frame while the button is held.
        repeat(3) { clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, predictedToWork = false)) }

        assertTrue(sent.isEmpty())
        assertEquals(AIR_NETWORK_ID, world.blockAt(BlockPos(1, -63, 0)))
    }

    @Test
    fun `clicking a lever flips it, for everyone with the chunk to see and hear`() {
        spawn()
        val lever = BlockPos(1, -63, 0)
        world[lever] = levers[0]

        clientSends(placeBlock(against = lever, face = 1, slot = 0, held = 0)) // With nothing in hand

        val (update, sound) = batches.decode(sent.single())
        assertContentEquals(UpdateBlock(lever, levers[1].networkId).encode(), update)
        assertContentEquals(LevelSoundEvent("power.on", Vec3(1.5f, -62.5f, 0.5f), levers[1].networkId).encode(), sound)
    }

    @Test
    fun `a hoe tills grass on a click the client leaves to the server, but not each time it tries again as the button's held`() {
        spawn()
        session.give(ItemStack(hoe))
        val tilled = BlockPos(1, -64, 0)
        world[tilled] = grass
        sent.clear()

        // The client finds tilling does nothing, as it leaves it to the server.
        clientSends(placeBlock(against = tilled, face = 1, slot = 0, held = HOE_ITEM, predictedToWork = false))
        assertEquals(farmland, world.stateAt(tilled))
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(UpdateBlock(tilled, farmland.networkId).encode()) })
        assertTrue(packets.any { it.contentEquals(InventorySlot(0, ItemStack(hoe).withDamage(1), stackId = 1).encode()) }) // Worn a use
        assertTrue(packets.any { it.contentEquals(Animate(Animate.SWING_ARM, 7, swingSource = "interact").encode()) }) // Swinging the player's arm

        val held = BlockPos(2, -64, 0)
        world[held] = grass
        clientSends(placeBlock(against = held, face = 1, slot = 0, held = HOE_ITEM, predictedToWork = false, repeated = true))
        assertEquals(grass, world.stateAt(held))
    }

    @Test
    fun `a player falling onto farmland from high enough tramples it back to dirt, and the crop on it breaks, but walking on it doesn't`() {
        spawn()
        val field = BlockPos(0, -64, 0)
        world[field] = farmland
        world[field.side(Face.UP)] = wheat
        val top = field.y + 15 / 16f + PLAYER_EYE_HEIGHT // A player's eyes, standing on farmland

        // Walking onto it, no fall.
        clientSends(playerAuthInput(Vec3(0.5f, top, 0.5f), inputs = listOf(VERTICAL_COLLISION)))
        assertEquals(farmland, world.stateAt(field))

        // Two blocks fallen before the tick they land, which, as in the game, doesn't count.
        clientSends(playerAuthInput(Vec3(0.5f, top + 3, 0.5f)))
        clientSends(playerAuthInput(Vec3(0.5f, top + 2, 0.5f)))
        clientSends(playerAuthInput(Vec3(0.5f, top + 1, 0.5f)))
        sent.clear()
        clientSends(playerAuthInput(Vec3(0.5f, top, 0.5f), inputs = listOf(VERTICAL_COLLISION)))
        assertEquals(dirt, world.stateAt(field))
        assertTrue(receivedPackets().any { it.contentEquals(UpdateBlock(field, dirt.networkId).encode()) })
        listOf(session).tickBlocks(game, dropItems = false)
        assertEquals(air, world.stateAt(field.side(Face.UP)))
    }

    @Test
    fun `punching a frame in survival knocks its item out, and leaves the frame`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = frame
        world.setBlockEntity(at, frameData(frame).toBuilder().putCompound("Item", ItemStacks.nbtOf(creative.items[0].stack.copy(count = 1), 0)).build())
        sent.clear()

        // The client starts breaking it and stops at once.
        clientSends(breakingInput(tick = 200, START_DESTROY to at, ABORT_DESTROY to at))

        assertNull(world.frameItem(at, game.items))
        assertEquals(frame, world.stateAt(at))
        assertEquals("minecraft:oak_planks", world.items.single().stack.item.name)
    }

    @Test
    fun `a full flower pot takes a click with a plant, rather than the plant going beside it`() {
        spawn()
        session.give(ItemStack(poppyItem, block = poppy))
        val pot = BlockPos(1, -63, 0)
        world[pot] = pots[1]
        world.setBlockEntity(pot, NbtMap.builder().putString("id", "FlowerPot").putCompound("PlantBlock", blockStateNbt(poppy)).build())

        clientSends(placeBlock(against = pot, face = 1, slot = 0, held = POPPY_ITEM))

        assertEquals(AIR, world.stateAt(pot.side(Face.UP))?.name)
        assertEquals(poppy, world.plantInPot(pot))
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `a water bucket emptied into a cauldron swaps for an empty one in the player's hand`() {
        spawn()
        session.give(ItemStack(waterBucket))
        val at = BlockPos(1, -63, 0)
        world[at] = cauldrons[0]
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = WATER_BUCKET_ITEM))

        assertEquals(cauldrons[6], world.stateAt(at))
        assertEquals("minecraft:bucket", session.heldStack?.item?.name)
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(LevelEvent(3506, Vec3(1.5f, -62.5f, 0.5f), 0).encode()) }) // The sound of it filling
        assertTrue(packets.any { it.contentEquals(InventorySlot(0, ItemStack(bucket), stackId = 2).encode()) })
    }

    @Test
    fun `leather dipped in dyed water comes out dyed, in creative too, and the client sees the cauldron afresh`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        session.give(ItemStack(helmet))
        val at = BlockPos(1, -63, 0)
        world[at] = cauldrons[6]
        val red = 0xFFB02E26.toInt()
        world.setBlockEntity(at, NbtMap.builder().putString("id", "Cauldron").putShort("PotionId", -1).putShort("PotionType", -1).putInt("CustomColor", red).build())
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = HELMET_ITEM))

        assertEquals(red, session.heldStack?.dyedColour)
        assertEquals(cauldrons[5], world.stateAt(at))
        // The client draws the water afresh only as the block changes, so it sees it change twice.
        val updates = receivedPackets().filter { it[0].toInt() == 21 }
        assertContentEquals(UpdateBlock(at, cauldrons[6].networkId).encode(), updates[0])
        assertContentEquals(UpdateBlock(at, cauldrons[5].networkId).encode(), updates[1])
    }

    @Test
    fun `a disc put in a jukebox plays, and everyone around is told what's playing`() {
        spawn()
        session.give(ItemStack(disc))
        val at = BlockPos(1, -63, 0)
        world[at] = jukebox
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = DISC_ITEM))

        assertNull(session.heldStack)
        val packets = receivedPackets()
        // The song plays by a handle, the world's first, tied to the jukebox, as songs play since 26.50.
        assertTrue(packets.any { it.contentEquals(PlaySound("record.cat", Vec3(1.5f, -62.5f, 0.5f), 4f, 1f, handle = 1).encode()) })
        assertTrue(packets.any { it.contentEquals(RecordStarted(at, 1).encode()) })
        val popup = Text(Text.JUKEBOX_POPUP, "record.nowPlaying", parameters = listOf("%item.record_cat.desc"), needsTranslation = true)
        assertTrue(packets.any { it.contentEquals(popup.encode()) })
    }

    @Test
    fun `taking a disc out of a jukebox stops its song, by the handle it plays by`() {
        spawn()
        session.give(ItemStack(disc))
        val at = BlockPos(1, -63, 0)
        world[at] = jukebox
        clientSends(placeBlock(against = at, face = 1, slot = 0, held = DISC_ITEM))
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))

        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(UpdateSoundData(1).encode()) })
    }

    @Test
    fun `a spawn egg used on a block makes its mob on top, once however long it's held, which the client then sees`() {
        spawn()
        session.give(ItemStack(cowEgg, 2))
        sent.clear()

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = COW_EGG_ITEM))
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = COW_EGG_ITEM, repeated = true))
        val cow = world.mobs.single()
        assertEquals(MobKind.COW, cow.kind)
        assertEquals(Vec3(1.5f, -63f, 0.5f), cow.position)
        session.syncMobs()
        assertTrue(receivedPackets().any { it.contentEquals(addMob(cow).encode()) })
    }

    @Test
    fun `a spawn egg used on a trial spawner sets its mob, as the client foresaw, and hatches nothing`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = trialSpawners.first()
        session.give(ItemStack(cowEgg, 2))
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = COW_EGG_ITEM))
        assertEquals("minecraft:cow", world.trialSpawners[at]?.spawnData?.type)
        assertTrue(world.mobs.isEmpty())
        assertEquals(1, session.heldStack?.count, "the egg's used")
        assertTrue(receivedPackets().any { it.contentEquals(BlockActorData(at, world.trialSpawnerShown(at)!!).encode()) }, "the client sees its mob")
    }

    @Test
    fun `a spawn egg used on a monster spawner sets its mob, in survival too, and hatches nothing`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = mobSpawner
        session.give(ItemStack(cowEgg, 2))
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = COW_EGG_ITEM))
        assertEquals("minecraft:cow", world.mobSpawners[at]?.mob)
        assertTrue(world.mobs.isEmpty())
        assertEquals(1, session.heldStack?.count, "the egg's used")
        assertTrue(receivedPackets().any { it.contentEquals(BlockActorData(at, world.mobSpawnerShown(at)!!).encode()) }, "the client sees its mob")
    }

    @Test
    fun `a boat used on the ground goes there, the player gets in, and a creative player's hit breaks it, landing them, with nothing left`() {
        spawn()
        session.give(ItemStack(oakBoat, 1))
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = OAK_BOAT_ITEM))
        val boat = world.boats.single()
        assertEquals("minecraft:oak_boat", boat.itemName)
        assertEquals(Vec3(1.5f, -63f + 0.375f, 0.5f), boat.at)
        assertNull(session.heldStack, "the boat's used up")
        session.syncBoats()
        assertTrue(receivedPackets().isNotEmpty(), "the client sees it")

        clientSends(useOn(boat.id, 0))
        assertEquals(boat.id, session.riding)
        assertTrue(boat.seats.has(7))
        session.syncLinks()
        assertTrue(receivedPackets().any { it.contentEquals(actorLink(boat.id, 7, on = true).encode()) }, "the client's told it's in")

        session.changeGameMode(GameMode.CREATIVE)
        clientSends(hitOn(boat.id))
        assertTrue(world.boats.isEmpty(), "it broke")
        assertNull(session.riding)
        assertTrue(world.items.isEmpty(), "a creative player's break leaves nothing")
    }

    @Test
    fun `a minecart used on a rail goes on it, the player gets in, and a creative player's hit breaks it, landing them, with nothing left`() {
        spawn()
        world[BlockPos(1, -63, 0)] = railNorthSouth
        session.give(ItemStack(minecartItem, 1))
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = MINECART_ITEM))
        assertTrue(world.carts.isEmpty(), "not off a rail")
        clientSends(placeBlock(against = BlockPos(1, -63, 0), face = 1, slot = 0, held = MINECART_ITEM))
        val cart = world.carts.single()
        assertEquals(Vec3(1.5f, -62.5f, 0.5f), cart.at)
        assertNull(session.heldStack, "the minecart's used up")
        session.syncCarts()
        assertTrue(receivedPackets().isNotEmpty(), "the client sees it")

        clientSends(useOn(cart.id, 0))
        assertEquals(cart.id, session.riding)
        session.syncLinks()
        assertTrue(receivedPackets().any { it.contentEquals(actorLink(cart.id, 7, on = true).encode()) }, "the client's told it's in")

        session.changeGameMode(GameMode.CREATIVE)
        clientSends(hitOn(cart.id))
        assertTrue(world.carts.isEmpty(), "it broke")
        assertNull(session.riding)
        assertTrue(world.items.isEmpty(), "a creative player's break leaves nothing")
    }

    @Test
    fun `a painting used on the side of a block hangs there, the client sees it, and a hit takes it down`() {
        spawn()
        world[BlockPos(1, -63, 0)] = stone
        session.give(ItemStack(paintingItem, 2))
        clientSends(placeBlock(against = BlockPos(1, -63, 0), face = 1, slot = 0, held = PAINTING_ITEM))
        assertTrue(world.paintings.isEmpty(), "not on the top of a block")
        clientSends(placeBlock(against = BlockPos(1, -63, 0), face = 3, slot = 0, held = PAINTING_ITEM))
        val painting = world.paintings.single()
        assertEquals(0, painting.direction, "facing south")
        assertEquals(16, painting.motive.width, "only a one-block picture fits")
        assertEquals(1, session.heldStack?.count)
        sent.clear()
        session.syncPaintings()
        assertEquals(1, receivedPackets().size, "the client's shown it")

        clientSends(hitOn(painting.id))
        assertTrue(world.paintings.isEmpty())
        assertEquals(listOf("minecraft:painting"), world.items.map { it.stack.item.name }, "a survival hit drops it, as in BDS")
    }

    @Test
    fun `a rider of a chest boat asking for their inventory opens its chest`() {
        spawn()
        session.give(ItemStack(oakChestBoat, 1))
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = OAK_CHEST_BOAT_ITEM))
        val boat = world.boats.single()
        session.syncBoats()
        clientSends(useOn(boat.id, 0))
        assertEquals(boat.id, session.riding)
        sent.clear()
        clientSends(interact(Interact.OPEN_INVENTORY, boat.id))
        val opened = receivedPackets()
        assertTrue(opened.any { it.contentEquals(ContainerOpen(1, 0, boat.at.toBlockPos(), entityId = boat.id).encode()) }, "its chest opens, naming it")
    }

    @Test
    fun `a renamed spawn egg names its mob, which keeps the name when saved, and an adventure player hatches nothing`() {
        spawn()
        session.give(ItemStack(cowEgg, 1).withCustomName("Daisy"))
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = COW_EGG_ITEM))
        val cow = world.mobs.single()
        assertEquals("Daisy", cow.nameTag)
        assertFalse(cow.despawns)
        assertTrue(mobExtra(cow).contains(StringItem(ActorDataId.NAME, "Daisy")))
        assertEquals("Daisy", savedMob(cow, 1).getString("CustomName"))

        world.removeMob(cow.id)
        session.changeGameMode(GameMode.ADVENTURE)
        session.give(ItemStack(cowEgg, 1))
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = COW_EGG_ITEM))
        assertTrue(world.mobs.isEmpty())
    }

    @Test
    fun `a spawn egg clicked on water hatches in the water, but used in the air hatches nothing, as in BDS`() {
        spawn()
        session.give(ItemStack(cowEgg, 2))
        world[BlockPos(1, -64, 0)] = water[0]
        // Looking straight at the water, but using the egg in the air.
        session.teleport(Vec3(0.5f, -62.38f, 0.5f), yaw = -90f, pitch = 45f)
        clientSends(usesInAir(held = COW_EGG_ITEM))
        assertTrue(world.mobs.isEmpty())

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, held = COW_EGG_ITEM))
        val cow = world.mobs.single()
        assertEquals(Vec3(1.5f, -64f, 0.5f), cow.position)
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `a renamed name tag names a mob and is used up, but one with no name does nothing`() {
        assumeGameData()
        world.entities = vanillaData.entities
        spawn()
        val cow = world.spawnMob(MobKind.COW, Vec3(1.5f, -63f, 0.5f), random = kotlin.random.Random(1))
        session.syncMobs()
        session.give(ItemStack(nameTag, 1))
        clientSends(useOn(cow.id, NAME_TAG_ITEM))
        assertNull(cow.nameTag)
        assertEquals(1, session.heldStack?.count)

        session.give(ItemStack(nameTag, 1).withCustomName("Bessie"))
        clientSends(useOn(cow.id, NAME_TAG_ITEM, slot = 1))
        assertEquals("Bessie", cow.nameTag)
        assertNull(session.heldStack, "used up")
    }

    @Test
    fun `a cow's own egg used on it brings a calf over its feet`() {
        assumeGameData()
        world.entities = vanillaData.entities
        spawn()
        val cow = world.spawnMob(MobKind.COW, Vec3(1.5f, -63f, 0.5f), random = kotlin.random.Random(1))
        session.syncMobs()
        session.give(ItemStack(cowEgg, 2))
        clientSends(useOn(cow.id, COW_EGG_ITEM))
        val calf = world.mobs.single { it !== cow }
        assertTrue(calf.baby)
        assertEquals(Vec3(1.5f, -62.5f, 0.5f), calf.position)
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `armour moved on in the inventory sounds as it goes on, as BDS's did, and moved off makes no sound`() {
        spawn()
        session.give(ItemStack(helmet))
        val eyes = session.position
        sent.clear()
        val equipped = LevelSoundEvent("armor.equip_leather", Vec3(eyes.x, eyes.y - 0.1f, eyes.z), -1, "minecraft:player", entityId = session.entityId)

        // Request -3 places the helmet, stack 1 in the first hotbar slot, in the head slot.
        clientSends(move(-3, ContainerName.HOTBAR, 0, ContainerName.ARMOR, 0, stackId = 1))
        assertEquals(helmet.name, session.inventory.armour[0]?.stack?.item?.name)
        assertTrue(receivedPackets().any { it.contentEquals(equipped.encode()) })

        clientSends(move(-5, ContainerName.ARMOR, 0, ContainerName.HOTBAR, 0, stackId = 1))
        assertNull(session.inventory.armour[0])
        assertFalse(receivedPackets().any { it.contentEquals(equipped.encode()) })
    }

    /** Request [id] placing one from [fromSlot] of [from], whose stack is [stackId], in the empty [toSlot] of [to]. */
    private fun move(id: Int, from: Int, fromSlot: Int, to: Int, toSlot: Int, stackId: Int) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(id).writeVarUInt(1)
            .writeVarUInt(1).writeByte(1).writeByte(1)
            .writeByte(from).writeBoolean(false).writeByte(fromSlot).writeIntLE(stackId)
            .writeByte(to).writeBoolean(false).writeByte(toSlot).writeIntLE(0)
            .writeVarUInt(0).writeIntLE(0),
    )

    @Test
    fun `using armour puts it on, and the client can go on naming it as it did`() {
        spawn()
        session.give(ItemStack(helmet))
        val eyes = session.position
        assertTrue(receivedPackets().any { it.contentEquals(LevelSoundEvent("pop", eyes, -1).encode()) })
        sent.clear()

        clientSends(useInAir(slot = 0, held = HELMET_ITEM, legacyRequestId = -38388))
        assertNull(session.heldStack)
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(InventorySlot(0, ItemStack(helmet), stackId = 1, window = ARMOUR_WINDOW).encode()) })
        // It sounds of leather, just under the eyes.
        val equipped = LevelSoundEvent("armor.equip_leather", Vec3(eyes.x, eyes.y - 0.1f, eyes.z), -1, "minecraft:player", entityId = session.entityId)
        assertTrue(packets.any { it.contentEquals(equipped.encode()) })

        // Request -9 drops the helmet from the armour slot, which the client names -38388.
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(-9).writeVarUInt(1)
                    .writeVarUInt(3).writeByte(3).writeByte(1).writeByte(6).writeBoolean(false).writeByte(0).writeIntLE(-38388).writeBoolean(false)
                    .writeVarUInt(0).writeIntLE(0),
            ),
        )
        assertEquals(0, receivedPacket()[3].toInt()) // The response's result: accepted
    }

    @Test
    fun `each piece of armour sounds of what it's made of`() {
        assertEquals("armor.equip_chain", armourEquipSound("minecraft:chainmail_boots"))
        assertEquals("armor.equip_gold", armourEquipSound("minecraft:golden_chestplate"))
        assertEquals("armor.equip_netherite", armourEquipSound("minecraft:netherite_leggings"))
        assertEquals("armor.equip_copper", armourEquipSound("minecraft:copper_helmet"))
        assertEquals("armor.equip_elytra", armourEquipSound("minecraft:elytra"))
        assertEquals("armor.equip_generic", armourEquipSound("minecraft:turtle_helmet"))
    }

    @Test
    fun `players see lightning strike in their chunks, with its thunder, until it's gone, and hear the time once a second`() {
        spawn()
        val bolt = world.strike(BlockPos(3, -63, 3), mutableListOf(), mutableListOf())
        sent.clear()

        listOf(session).tickSky(game)
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(AddLightning(bolt.id, Vec3(3.5f, -63f, 3.5f)).encode()) })
        assertTrue(packets.any { it.contentEquals(LevelSoundEvent("thunder", Vec3(3.5f, -63f, 3.5f), -1, entityType = "minecraft:lightning_bolt").encode()) })

        repeat(19) { listOf(session).tickSky(game) }
        val later = receivedPackets()
        assertTrue(later.any { it.contentEquals(RemoveActor(bolt.id).encode()) })
        assertTrue(later.any { it.contentEquals(SetTime(world.time).encode()) })
    }

    @Test
    fun `clicking a note block tunes it and plays it, the note rising out of it`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = noteBlock
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))

        val packets = receivedPackets()
        // Stone below plays the bass drum.
        assertTrue(packets.any { it.contentEquals(LevelSoundEvent("note", Vec3(1.5f, -62.5f, 0.5f), 1 shl 8 or 1).encode()) })
        assertTrue(packets.any { it.contentEquals(BlockEvent(at, 1, 1).encode()) })
    }

    @Test
    fun `a head used on top of a note block goes on it, without sneaking, rather than tuning it`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = noteBlock
        session.give(ItemStack(zombieHeadItem, block = zombieHead))
        sent.clear()

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = ZOMBIE_HEAD_ITEM))

        assertEquals("minecraft:zombie_head", world.stateAt(at.side(Face.UP))?.name)
        assertNull(world.blockEntityAt(at)?.getByte("note")?.takeIf { it > 0 }, "not tuned")
    }

    @Test
    fun `clicking a sign opens the side the player sees to write on, and what they write goes on it for everyone`() {
        spawn()
        // North of the player, facing south, so they see its front.
        val at = BlockPos(1, -63, -1)
        world[at] = sign
        world.setBlockEntity(at, signData(sign))

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertContentEquals(OpenSign(at, front = true).encode(), receivedPacket())
        sent.clear()

        clientSends(blockActorData(at, NbtMap.builder().putCompound("FrontText", NbtMap.builder().putString("Text", "Hello").build()).build()))
        val written = world.blockEntityAt(at)!!
        assertEquals("Hello", written.getCompound("FrontText").getString("Text"))
        assertEquals("", written.getCompound("BackText").getString("Text"))
        assertContentEquals(BlockActorData(at, written).encode(), receivedPacket())
    }

    @Test
    fun `a waxed sign doesn't open, but says so, and what a client writes on it anyway is put back`() {
        spawn()
        val at = BlockPos(1, -63, -1)
        world[at] = sign
        world.setBlockEntity(at, signData(sign).toBuilder().putBoolean("IsWaxed", true).build())

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertContentEquals(LevelSoundEvent("block.sign.waxed_interact_fail", Vec3(1.5f, -62.5f, -0.5f), -1).encode(), receivedPacket())
        sent.clear()

        clientSends(blockActorData(at, NbtMap.builder().putCompound("FrontText", NbtMap.builder().putString("Text", "Hello").build()).build()))
        val kept = world.blockEntityAt(at)!!
        assertEquals("", kept.getCompound("FrontText").getString("Text"))
        assertContentEquals(BlockActorData(at, kept).encode(), receivedPacket())
    }

    @Test
    fun `a pressed button pops back out by itself`() {
        spawn()
        val button = BlockPos(1, -63, 0)
        world[button] = buttons[0]
        clientSends(placeBlock(against = button, face = 1, slot = 0, held = 0))
        assertEquals(buttons[1], world.stateAt(button))
        sent.clear()

        // A wooden button stays in for 30 ticks.
        repeat(29) { listOf(session).tickBlocks(game, dropItems = false) }
        assertEquals(buttons[1], world.stateAt(button))
        assertTrue(sent.isEmpty())
        listOf(session).tickBlocks(game, dropItems = false)

        val (update, sound) = batches.decode(sent.single())
        assertContentEquals(UpdateBlock(button, buttons[0].networkId).encode(), update)
        assertContentEquals(LevelSoundEvent(LevelSoundEvent.BUTTON_CLICK_OFF, Vec3(1.5f, -62.5f, 0.5f), buttons[0].networkId).encode(), sound)
    }

    @Test
    fun `sneaking with a block in hand places it, rather than using the block clicked`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickIntoHotbar(creativeItem = 1, slot = 0)
        val lever = BlockPos(1, -63, 0)
        world[lever] = levers[0]
        clientSends(playerAuthInput(standing, inputs = listOf(SNEAKING)))
        sent.clear()

        clientSends(placeBlock(against = lever, face = 5, slot = 0))

        assertEquals(levers[0], world.stateAt(lever))
        assertEquals(planks, world.stateAt(lever.side(Face.EAST)))
    }

    @Test
    fun `a door item places its door, both halves`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickIntoHotbar(creativeItem = 2, slot = 1)

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 1, held = DOOR_ITEM))

        val (lower, upper) = listOf(BlockPos(1, -63, 0), BlockPos(1, -62, 0)).map { world.stateAt(it) }
        assertEquals("minecraft:wooden_door", lower?.name)
        assertEquals(1.toByte(), upper?.properties?.get("upper_block_bit"))
        assertEquals(3, batches.decode(sent.first()).size) // Both halves and the sound
    }

    @Test
    fun `a fence placed beside another joins it, and the other joins back`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickIntoHotbar(creativeItem = 3, slot = 2)
        world[BlockPos(2, -63, 0)] = fences[0]

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 2, held = FENCE_ITEM))

        // The new fence, its sound, then the fence it joined, all in the one batch for their chunk.
        val shown = batches.decode(sent.first())
        assertContentEquals(UpdateBlock(BlockPos(1, -63, 0), fences[1].networkId).encode(), shown[0])
        assertContentEquals(UpdateBlock(BlockPos(2, -63, 0), fences[2].networkId).encode(), shown[2])
        assertEquals(3, shown.size)
    }

    @Test
    fun `in survival, cracks spread over a block at the pace it breaks, and bits fly off it`() {
        spawn()
        val ground = BlockPos(1, -64, 0)

        clientSends(breakingInput(tick = 200, START_DESTROY to ground))
        // Stone by hand takes 150 ticks, so the cracks get 65535 / 150 of the way each tick.
        assertContentEquals(LevelEvent(LevelEvent.START_BLOCK_CRACKING, Vec3(1f, -64f, 0f), 436).encode(), receivedPacket())

        clientSends(breakingInput(tick = 201, CRACK to ground))
        assertContentEquals(LevelEvent(LevelEvent.PARTICLES_CRACK_BLOCK_DOWN + 1, Vec3(1f, -64f, 0f), stone.networkId).encode(), receivedPacket())

        clientSends(breakingInput(tick = 202, ABORT_DESTROY to ground))
        assertContentEquals(LevelEvent(LevelEvent.STOP_BLOCK_CRACKING, Vec3(1f, -64f, 0f), 0).encode(), receivedPacket())
    }

    @Test
    fun `hitting a block with fire on the face hit puts the fire out, with its sound, and leaves the block, in creative too`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        val ground = BlockPos(1, -64, 0)
        val onTop = ground.side(Face.UP)
        world[onTop] = fire
        sent.clear()

        clientSends(breakingInput(tick = 200, START_DESTROY to ground))
        assertEquals(air, world.stateAt(onTop))
        assertEquals(stone, world.stateAt(ground))
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(UpdateBlock(onTop, air.networkId).encode()) })
        assertTrue(packets.any { it.contentEquals(LevelSoundEvent("extinguish.fire", onTop.centre, -1).encode()) })
    }

    @Test
    fun `a survival break that comes too soon is put back, and one that took long enough isn't`() {
        spawn()
        val ground = BlockPos(1, -64, 0)

        // Ten ticks in, of the 150 stone takes by hand.
        clientSends(breakingInput(tick = 200, START_DESTROY to ground))
        clientSends(breakingInput(tick = 210, STOP_DESTROY to ground, destroying = ground))
        assertEquals(stone.networkId, world.blockAt(ground))
        assertContentEquals(UpdateBlock(ground, stone.networkId).encode(), receivedPacket())

        clientSends(breakingInput(tick = 300, START_DESTROY to ground))
        clientSends(breakingInput(tick = 450, STOP_DESTROY to ground, destroying = ground))
        assertEquals(AIR_NETWORK_ID, world.blockAt(ground))
    }

    /** A middle click on the block at [at], with control held for [withData], holding hotbar [slot]. */
    private fun blockPick(at: BlockPos, withData: Boolean = false, slot: Int = 0) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(34).writeVarInt(at.x).writeVarInt(at.y).writeVarInt(at.z).writeBoolean(withData).writeByte(slot),
    )

    @Test
    fun `in creative, picking a block puts its item in the first empty hotbar slot and holds it, and picking it again holds that slot`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        session.give(ItemStack(hoe)) // In slot 0, which they hold
        val at = BlockPos(1, -63, 0)
        world[at] = planks
        val planksStack = ItemStack(creative.items[0].stack.item, block = planks)
        sent.clear()

        clientSends(blockPick(at, slot = 4)) // Into the first empty slot, not the held one
        val packets = receivedPackets()
        assertEquals(1, packets.count { it[0].toInt() == 50 }) // One slot filled
        assertTrue(packets.any { it.contentEquals(ShowEquipment(7, planksStack, 1).encode()) })

        clientSends(blockPick(at, slot = 1))
        assertEquals(listOf(ShowEquipment(7, planksStack, 1).encode().toList()), receivedPackets().map { it.toList() })
    }

    @Test
    fun `in survival, picking a block with the hotbar full swaps its item from the rest of the inventory with the held one, and picks nothing they don't have`() {
        spawn()
        session.give(ItemStack(hoe, count = 64 * HOTBAR_SIZE)) // A full hotbar
        val planksStack = ItemStack(creative.items[0].stack.item, block = planks)
        session.give(planksStack) // In slot 9
        val at = BlockPos(1, -63, 0)
        world[at] = planks
        sent.clear()

        clientSends(blockPick(at, slot = 5))
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(InventorySlot(5, planksStack, stackId = 10).encode()) })
        assertTrue(packets.any { it.contentEquals(InventorySlot(9, ItemStack(hoe, count = 64), stackId = 6).encode()) })
        assertTrue(packets.any { it.contentEquals(ShowEquipment(7, planksStack, 5).encode()) })

        world[at] = torch
        clientSends(blockPick(at))
        assertTrue(receivedPackets().isEmpty())
    }

    @Test
    fun `picking a block moves its item from the rest of the inventory into the first empty hotbar slot, even left of the held one`() {
        spawn()
        session.give(ItemStack(hoe, count = 64 * HOTBAR_SIZE))
        val planksStack = ItemStack(creative.items[0].stack.item, block = planks)
        session.give(planksStack) // In slot 9
        clientSends(dropFromSlot(slot = 2, had = 64, dropping = 64, item = HOE_ITEM)) // Slot 2 emptied
        val at = BlockPos(1, -63, 0)
        world[at] = planks
        sent.clear()

        clientSends(blockPick(at, slot = 5))
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(InventorySlot(2, planksStack, stackId = 10).encode()) })
        assertTrue(packets.any { it.contentEquals(InventorySlot(9, stack = null, stackId = 0).encode()) })
        assertTrue(packets.any { it.contentEquals(ShowEquipment(7, planksStack, 2).encode()) })
    }

    @Test
    fun `the client gets the sub-chunks it asks for, with the heights to light them by, all air above the ground, and none of chunks it wasn't sent`() {
        spawn()
        sent.clear()
        // From the bottom sub-chunk of chunk 0, 0: itself, the one above, and one in a chunk far out of view.
        val offsets = listOf(SubChunkOffset(0, 0, 0), SubChunkOffset(0, 1, 0), SubChunkOffset(100, 0, 0))
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(175).writeVarInt(0).writeVarUInt(offsets.size)
                    .apply { offsets.forEach { writeByte(it.x).writeByte(it.y).writeByte(it.z) } }
                    .writeIntLE(0).writeIntLE(-4).writeIntLE(0),
            ),
        )

        // The stone at the bottom lets no light through, so the heightmap is a block up from the bottom of the world.
        val stoneLayer = world.chunkAt(ChunkPos(0, 0)).subChunks[0]
        val expected = SubChunk(
            0, -4, 0,
            listOf(
                SubChunkEntry(offsets[0], SubChunkResult.FOUND, subChunkPayload(0, stoneLayer, null, emptyList()), ByteArray(256) { 1 }),
                SubChunkEntry(offsets[1], SubChunkResult.ALL_AIR, heights = ByteArray(256) { -1 }),
                SubChunkEntry(offsets[2], SubChunkResult.NO_CHUNK),
            ),
        )
        assertContentEquals(expected.encode(), receivedPacket())
    }

    @Test
    fun `a furnace comes with its block entity in its sub-chunk, items and all, though no one's opened it, for the client to open`() {
        spawn()
        world[BlockPos(1, -63, 0)] = furnace
        sent.clear()
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(175).writeVarInt(0).writeVarUInt(1).writeByte(0).writeByte(0).writeByte(0)
                    .writeIntLE(0).writeIntLE(-4).writeIntLE(0),
            ),
        )
        val reply = String(receivedPacket(), Charsets.ISO_8859_1)
        assertTrue("Furnace" in reply && "Items" in reply && "BurnTime" in reply, reply)
    }

    @Test
    fun `a player killed falls over, drops what they had, is told how they died, and once they choose to, respawns at the spawn, facing south`() {
        spawn()
        session.give(ItemStack(hoe))
        clientSends(playerAuthInput(standing, pitch = -40f, yaw = 120f))
        assertEquals(120f to -40f, session.yaw to session.pitch)
        sent.clear()

        assertTrue(session.kill())
        val dying = receivedPackets()
        assertTrue(dying.any { it.contentEquals(ActorEvent(7, ActorEvent.DEATH, 0).encode()) })
        assertTrue(dying.any { it.contentEquals(DeathInfo("death.attack.generic", listOf(session.name)).encode()) })
        assertEquals(listOf(ItemStack(hoe)), world.items.map { it.stack })
        assertNull(session.heldStack)
        assertTrue(session.dead)

        clientSends(ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(45).writeZero(12).writeByte(Respawn.CLIENT_READY_TO_SPAWN).writeVarULong(7)))
        val eyes = Vec3(world.spawn.x + 0.5f, world.spawn.y + PLAYER_EYE_HEIGHT, world.spawn.z + 0.5f)
        assertTrue(receivedPackets().any { it.contentEquals(Respawn(eyes, Respawn.READY_TO_SPAWN, 7).encode()) })
        assertFalse(session.dead)
        assertEquals(eyes, session.position)
        assertEquals(0f to 0f, session.yaw to session.pitch, "looking straight ahead, toward positive z")
    }

    @Test
    fun `a fall hurts a player but for its first three blocks, and they and everyone see them flinch, but not in creative`() {
        spawn()
        // Up ten blocks, then down eight, a tick at a time, and onto the ground.
        for (feet in listOf(-53f, -55f, -57f, -59f, -61f)) clientSends(playerAuthInput(Vec3(0.5f, feet + PLAYER_EYE_HEIGHT, 0.5f)))
        sent.clear()
        clientSends(playerAuthInput(standing, inputs = listOf(VERTICAL_COLLISION)))
        assertEquals(15f, session.vitals.health)
        assertTrue(receivedPackets().any { it.contentEquals(ActorEvent(7, ActorEvent.HURT, DamageCause.FALL.id).encode()) })

        session.changeGameMode(GameMode.CREATIVE)
        for (feet in listOf(-53f, -57f, -61f)) clientSends(playerAuthInput(Vec3(0.5f, feet + PLAYER_EYE_HEIGHT, 0.5f)))
        clientSends(playerAuthInput(standing, inputs = listOf(VERTICAL_COLLISION)))
        assertEquals(15f, session.vitals.health)
    }

    @Test
    fun `a player under water holds their breath, and once it's gone drowns a little every second, until they die of it`() {
        spawn()
        world.rules.set("naturalRegeneration", false)
        world[BlockPos(0, -63, 0)] = water[0]
        world[BlockPos(0, -62, 0)] = water[0]

        repeat(PLAYER_MAX_AIR + 19) { session.tickHealth() }
        assertEquals(20f, session.vitals.health)
        session.tickHealth()
        assertEquals(18f, session.vitals.health)
        sent.clear()
        repeat(9 * 20) { session.tickHealth() }
        assertTrue(session.dead)
        assertTrue(receivedPackets().any { it.contentEquals(DeathInfo("death.attack.drown", listOf(session.name)).encode()) })
    }

    @Test
    fun `a swimming player's eyes are down by their feet, so water there is over their head, though not a standing player's`() {
        spawn()
        world.rules.set("naturalRegeneration", false)
        world[BlockPos(0, -63, 0)] = water[0]

        repeat(PLAYER_MAX_AIR + 20) { session.tickHealth() }
        assertEquals(20f, session.vitals.health)
        clientSends(playerAuthInput(standing, inputs = listOf(START_SWIMMING)))
        repeat(PLAYER_MAX_AIR + 20) { session.tickHealth() }
        assertEquals(18f, session.vitals.health)
    }

    @Test
    fun `a burning player's hurt carries its cause, for the client to sound it as burning, and the fire on them fizzes out in water`() {
        spawn()
        sent.clear()
        session.hurt(1f, DamageCause.BURNING)
        // The client sounds a hurt by its cause, burning as burning.
        assertTrue(receivedPackets().any { it.contentEquals(ActorEvent(7, ActorEvent.HURT, DamageCause.BURNING.id).encode()) })

        session.vitals.fireTicks = 100
        world[BlockPos(0, -63, 0)] = water[0]
        session.tickHealth()
        assertEquals(0, session.vitals.fireTicks)
        assertTrue(receivedPackets().any { it.contentEquals(LevelSoundEvent("fizz", standing, -1).encode()) })
    }

    @Test
    fun `a Totem of Undying in hand saves a player from dying, used up, with its effects, but not from the void`() {
        spawn()
        session.give(ItemStack(totem))
        session.vitals.health = 2f
        sent.clear()

        session.hurt(5f, DamageCause.FALL)
        assertFalse(session.dead)
        assertEquals(1f, session.vitals.health)
        assertEquals(8f, session.vitals.absorption)
        assertNull(session.heldStack)
        val got = receivedPackets()
        assertTrue(got.any { it.contentEquals(ActorEvent(7, ActorEvent.TALISMAN_ACTIVATE, 0).encode()) })
        assertTrue(got.any { it.contentEquals(MobEffect(7, MobEffect.ADD, Effect.REGENERATION, 1, 900).encode()) })

        session.give(ItemStack(totem))
        session.hurt(100f, DamageCause.VOID)
        assertTrue(session.dead)
    }

    @Test
    fun `nothing kills a player in creative`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        assertFalse(session.kill())
        assertFalse(session.dead)
    }

    @Test
    fun `a hungry player eats what they hold once it's taken as long as it takes, which fills their food bar and uses it up`() {
        spawn()
        session.give(ItemStack(apple, count = 2))
        session.hunger.food = 10
        session.hunger.saturation = 0f

        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        repeat(20) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0)) // Too soon: they're still eating
        assertEquals(10, session.hunger.food)
        repeat(12) { session.tickHealth() }
        sent.clear()
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))

        assertEquals(14, session.hunger.food)
        assertEquals(4 * 0.3f * 2, session.hunger.saturation)
        assertEquals(1, session.heldStack?.count)
        val hunger = UpdateAttributes(
            7,
            listOf(
                Attribute("minecraft:player.hunger", 0f, 20f, 14f, default = 20f),
                Attribute("minecraft:player.saturation", 0f, 20f, 4 * 0.3f * 2, default = 20f),
                Attribute("minecraft:player.exhaustion", 0f, 5f, 0f, default = 0f),
            ),
        )
        assertTrue(receivedPackets().any { it.contentEquals(hunger.encode()) })
    }

    @Test
    fun `with Off-hand Parity, a player eats from their off-hand when the client says so, leaving their hand alone`() {
        config = config.copy(experiments = listOf(OFFHAND_PARITY))
        spawn()
        session.inventory.offhand[0] = SlotStack(ItemStack(apple, count = 2), 900)
        session.give(ItemStack(planksItem, count = 3, block = planks))
        session.hunger.food = 10

        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0, hand = 1))
        repeat(32) { session.tickHealth() }
        sent.clear()
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0, hand = 1))

        assertEquals(14, session.hunger.food)
        assertEquals(1, session.inventory.offhand[0]?.stack?.count)
        assertEquals(3, session.heldStack?.count, "the planks in hand")
        val offhand = InventoryContent(OFFHAND_WINDOW, listOf(session.inventory.offhand[0]!!.let { it.stack to it.id }))
        assertTrue(receivedPackets().any { it.contentEquals(offhand.encode()) }, "the client hears what's left in the off-hand")
    }

    @Test
    fun `a firework rocket used gliding boosts the glide and is used up, from either hand, and does nothing on foot`() {
        config = config.copy(experiments = listOf(OFFHAND_PARITY))
        spawn()
        session.give(ItemStack(rocket, count = 2))
        session.inventory.offhand[0] = SlotStack(ItemStack(rocket, count = 2), 900)

        clientSends(useInAir(slot = 0, held = FIREWORK_ITEM, legacyRequestId = 0))
        assertEquals(2, session.heldStack?.count, "not gliding, a rocket does nothing")

        clientSends(playerAuthInput(standing, inputs = listOf(START_GLIDING), tick = 150))
        sent.clear()
        clientSends(useInAir(slot = 0, held = FIREWORK_ITEM, legacyRequestId = 0))
        assertEquals(1, session.heldStack?.count)
        // The boost, for the player, at their last input's tick: its length is the rocket's flight, which varies.
        val boost = MovementEffectPacket(ProtocolTypes.ActorRuntimeID(7), 0, 0, ProtocolTypes.PlayerInputTick(150)).encode()
        assertTrue(receivedPackets().any { it.size == boost.size && it.take(4) == boost.take(4) && it.last() == boost.last() })

        clientSends(useInAir(slot = 0, held = FIREWORK_ITEM, legacyRequestId = 0, hand = 1))
        assertEquals(1, session.inventory.offhand[0]?.stack?.count, "the off-hand's rocket used up")
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `an elytra wears a use every second of gliding, but not in creative, and stops at its last`() {
        spawn()
        session.inventory.armour[1] = SlotStack(ItemStack(elytra), 900)
        clientSends(playerAuthInput(Vec3(0.5f, -50f, 0.5f), inputs = listOf(START_GLIDING)))

        repeat(19) { session.tickHealth() }
        assertEquals(0, session.inventory.armour[1]?.stack?.damage)
        session.tickHealth()
        assertEquals(1, session.inventory.armour[1]?.stack?.damage)
        repeat(40) { session.tickHealth() }
        assertEquals(3, session.inventory.armour[1]?.stack?.damage)

        session.inventory.armour[1] = SlotStack(ItemStack(elytra).withDamage(431), 901)
        repeat(40) { session.tickHealth() }
        assertEquals(431, session.inventory.armour[1]?.stack?.damage, "an elytra with one use left doesn't break")

        session.inventory.armour[1] = SlotStack(ItemStack(elytra), 902)
        session.changeGameMode(GameMode.CREATIVE)
        repeat(40) { session.tickHealth() }
        assertEquals(0, session.inventory.armour[1]?.stack?.damage)
    }

    @Test
    fun `gliding into a wall hurts by the speed it cost, but for the first three`() {
        spawn()
        clientSends(playerAuthInput(Vec3(0.5f, 0f, 0.5f), inputs = listOf(START_GLIDING)))
        clientSends(playerAuthInput(Vec3(1.5f, 0f, 0.5f)))
        clientSends(playerAuthInput(Vec3(1.6f, 0f, 0.5f), inputs = listOf(HORIZONTAL_COLLISION)))
        // A block a tick down to a tenth: 9 lost, less 3.
        assertEquals(14f, session.vitals.health)

        clientSends(playerAuthInput(Vec3(1.65f, 0f, 0.5f), inputs = listOf(HORIZONTAL_COLLISION)))
        assertEquals(14f, session.vitals.health, "a bump at a crawl doesn't hurt")
    }

    @Test
    fun `a glide lands softly, but a dive into the ground hurts as the fall`() {
        spawn()
        clientSends(playerAuthInput(Vec3(0.5f, -50f, 0.5f), inputs = listOf(START_GLIDING)))
        // Gliding down slowly, a few blocks across a tenth down at a time, onto the ground.
        for (step in 1..10) clientSends(playerAuthInput(Vec3(0.5f + step, -50f - step * 0.1f, 0.5f)))
        clientSends(playerAuthInput(Vec3(11.5f, -61.38f, 0.5f), inputs = listOf(VERTICAL_COLLISION, STOP_GLIDING)))
        assertEquals(20f, session.vitals.health)

        clientSends(playerAuthInput(Vec3(11.5f, -45f, 0.5f), inputs = listOf(START_GLIDING)))
        for (feet in listOf(-47f, -50f, -53f, -56f, -59f)) clientSends(playerAuthInput(Vec3(11.5f, feet + PLAYER_EYE_HEIGHT, 0.5f)))
        clientSends(playerAuthInput(Vec3(11.5f, -61.38f, 0.5f), inputs = listOf(VERTICAL_COLLISION)))
        assertTrue(session.vitals.health < 20f, "diving hurts")
    }

    @Test
    fun `without Off-hand Parity, a use the client says is the off-hand's is the hand's`() {
        spawn()
        session.inventory.offhand[0] = SlotStack(ItemStack(apple, count = 2), 900)
        session.hunger.food = 10

        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0, hand = 1))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0, hand = 1))

        assertEquals(10, session.hunger.food)
        assertEquals(2, session.inventory.offhand[0]?.stack?.count)
    }

    @Test
    fun `with Off-hand Parity, a block in the off-hand is placed from it`() {
        config = config.copy(experiments = listOf(OFFHAND_PARITY))
        spawn()
        session.inventory.offhand[0] = SlotStack(ItemStack(planksItem, count = 2, block = planks), 900)

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, hand = 1))

        assertEquals(planks.networkId, world.blockAt(BlockPos(1, -63, 0)))
        assertEquals(1, session.inventory.offhand[0]?.stack?.count)
        assertNull(session.heldStack)
    }

    @Test
    fun `with Off-hand Parity, the swap key swaps the hand and off-hand, once a tick however the client says it, and only with the experiment`() {
        config = config.copy(experiments = listOf(OFFHAND_PARITY))
        spawn()
        session.give(ItemStack(planksItem, count = 3, block = planks))
        session.inventory.offhand[0] = SlotStack(ItemStack(apple, count = 2), 900)

        clientSends(playerAuthInput(standing, inputs = listOf(SWAP_OFFHAND_INPUT), tick = 101), playerAction(SWAP_OFFHAND_ACTION, BlockPos(0, 0, 0)))

        assertEquals(apple, session.heldStack?.item)
        assertEquals(planksItem, session.inventory.offhand[0]?.stack?.item)
        session.tickHealth()
        clientSends(playerAction(SWAP_OFFHAND_ACTION, BlockPos(0, 0, 0)))
        assertEquals(planksItem, session.heldStack?.item, "a tick on, it swaps back")
    }

    @Test
    fun `with Off-hand Parity, a use of the off-hand leaves the hotbar slot held alone, so the swap key swaps with that slot`() {
        config = config.copy(experiments = listOf(OFFHAND_PARITY))
        spawn()
        clientSends(mobEquipment(slot = 4))
        session.inventory.items[4] = SlotStack(ItemStack(apple, count = 2), 901)
        session.inventory.offhand[0] = SlotStack(ItemStack(planksItem, count = 2, block = planks), 900)

        // The off-hand's use names its own slot, 0, not the hotbar slot held.
        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, hand = 1))
        assertEquals(4, session.heldSlot)
        clientSends(playerAction(SWAP_OFFHAND_ACTION, BlockPos(0, 0, 0)))

        assertEquals(planksItem, session.inventory.items[4]?.stack?.item)
        assertEquals(apple, session.inventory.offhand[0]?.stack?.item)
        assertNull(session.inventory.items[0])
    }

    @Test
    fun `without Off-hand Parity, the swap key does nothing`() {
        spawn()
        session.give(ItemStack(planksItem, count = 3, block = planks))
        session.inventory.offhand[0] = SlotStack(ItemStack(apple, count = 2), 900)

        clientSends(playerAction(SWAP_OFFHAND_ACTION, BlockPos(0, 0, 0)))

        assertEquals(planksItem, session.heldStack?.item)
    }

    @Test
    fun `a full player can't start eating, and a bowl of stew eaten leaves the bowl in their hand`() {
        spawn()
        session.give(ItemStack(stew))

        clientSends(useInAir(slot = 0, held = STEW_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = STEW_ITEM, legacyRequestId = 0))
        assertEquals("minecraft:mushroom_stew", session.heldStack?.item?.name)

        session.hunger.food = 10
        clientSends(useInAir(slot = 0, held = STEW_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = STEW_ITEM, legacyRequestId = 0))
        assertEquals(16, session.hunger.food)
        assertEquals("minecraft:bowl", session.heldStack?.item?.name)
    }

    @Test
    fun `letting go of the use button stops a player eating, so the next use starts afresh`() {
        spawn()
        session.give(ItemStack(apple))
        session.hunger.food = 10

        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        repeat(20) { session.tickHealth() }
        clientSends(releaseItem(slot = 0, held = APPLE_ITEM))
        repeat(12) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        assertEquals(10, session.hunger.food)

        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        assertEquals(14, session.hunger.food)
    }

    @Test
    fun `with food switched off, food is only an item, and with hunger switched off, the food bar stays full`() {
        world.features = Features(hunger = false, food = false)
        spawn()
        session.give(ItemStack(apple))
        session.hunger.food = 10

        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        assertEquals(1, session.heldStack?.count)
        assertEquals(20, session.hunger.food)

        session.hunger.food = 10
        world[BlockPos(1, -63, 0)] = cakes[0]
        clientSends(placeBlock(against = BlockPos(1, -63, 0), face = 1, slot = 1, held = 0))
        assertEquals(cakes[0], world.stateAt(BlockPos(1, -63, 0)))
    }

    @Test
    fun `a well-fed player heals a point every four seconds, which tires them, and a starving one is hurt, down to half a heart on normal`() {
        spawn()
        session.vitals.health = 10f
        repeat(80) { session.tickHealth() }
        assertEquals(11f, session.vitals.health)
        assertEquals(4f, session.hunger.saturation) // Healing's 6 exhaustion took a point

        session.hunger.food = 0
        session.hunger.saturation = 0f
        session.vitals.health = 2f
        repeat(80) { session.tickHealth() }
        assertEquals(1f, session.vitals.health)
        repeat(160) { session.tickHealth() }
        assertEquals(1f, session.vitals.health)
    }

    @Test
    fun `sprinting on the ground tires a player by the block, which takes their saturation before their food, but a teleport doesn't`() {
        spawn()
        clientSends(playerAuthInput(standing, inputs = listOf(START_SPRINTING, VERTICAL_COLLISION), tick = 101))
        for (step in 1..45) clientSends(playerAuthInput(Vec3(standing.x + step, standing.y, standing.z), inputs = listOf(VERTICAL_COLLISION), tick = 101L + step))
        assertEquals(4f, session.hunger.saturation)
        assertEquals(20, session.hunger.food)

        val tired = session.hunger.exhaustion
        clientSends(playerAuthInput(Vec3(standing.x + 145, standing.y, standing.z), inputs = listOf(VERTICAL_COLLISION), tick = 200))
        assertEquals(tired, session.hunger.exhaustion)
    }

    @Test
    fun `a potion drunk gives its effects and leaves its bottle, though it doesn't feed, and a healing one heals at once`() {
        spawn()
        session.give(ItemStack(potion, aux = 28)) // Regeneration
        sent.clear()

        clientSends(useInAir(slot = 0, held = POTION_ITEM, legacyRequestId = 0)) // A full player can still drink
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = POTION_ITEM, legacyRequestId = 0))
        assertTrue(receivedPackets().any { it.contentEquals(MobEffect(7, MobEffect.ADD, Effect.REGENERATION, 0, 900).encode()) })
        assertEquals("minecraft:glass_bottle", session.heldStack?.item?.name)
        assertEquals(5f, session.hunger.saturation)

        session.give(ItemStack(potion, aux = 22)) // Healing II
        clientSends(useInAir(slot = 1, held = POTION_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        session.vitals.health = 10f
        clientSends(useInAir(slot = 1, held = POTION_ITEM, legacyRequestId = 0))
        assertEquals(18f, session.vitals.health)
    }

    @Test
    fun `milk takes every effect away, and leaves the bucket`() {
        spawn()
        session.setEffect(EffectLevel(Effect.SPEED), 600, particles = true)
        session.give(ItemStack(milk))
        sent.clear()

        clientSends(useInAir(slot = 0, held = MILK_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = MILK_ITEM, legacyRequestId = 0))
        assertTrue(receivedPackets().any { it.contentEquals(MobEffect(7, MobEffect.REMOVE, Effect.SPEED).encode()) })
        assertEquals("minecraft:bucket", session.heldStack?.item?.name)
    }

    @Test
    fun `chorus fruit can't be started on again until its wait is over, which the client hears of`() {
        spawn()
        session.give(ItemStack(chorusFruit, count = 3))
        sent.clear()

        clientSends(useInAir(slot = 0, held = CHORUS_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = CHORUS_ITEM, legacyRequestId = 0))
        assertEquals(2, session.heldStack?.count)
        assertTrue(receivedPackets().any { it.contentEquals(PlayerStartItemCooldown("chorusfruit", 20).encode()) })

        clientSends(releaseItem(slot = 0, held = CHORUS_ITEM))
        clientSends(useInAir(slot = 0, held = CHORUS_ITEM, legacyRequestId = 0)) // Too soon to start another
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = CHORUS_ITEM, legacyRequestId = 0)) // So this only starts it
        assertEquals(2, session.heldStack?.count)
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = CHORUS_ITEM, legacyRequestId = 0))
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `holding the use button down eats one after another, each use that finishes one starting on the next`() {
        spawn()
        session.give(ItemStack(apple, count = 3))
        session.hunger.food = 5

        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        assertEquals(9, session.hunger.food)
        repeat(32) { session.tickHealth() }
        clientSends(useInAir(slot = 0, held = APPLE_ITEM, legacyRequestId = 0))
        assertEquals(13, session.hunger.food)
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `the client's eating goes back to it and everyone around, by what the player holds, so they hear it`() {
        spawn()
        session.give(ItemStack(potion, aux = 5))
        sent.clear()

        clientSends(eatingEvent(data = 0))
        assertTrue(receivedPackets().any { it.contentEquals(ActorEvent(7, ActorEvent.EATING_ITEM, POTION_ITEM shl 16 or 5).encode()) })

        clientSends(mobEquipment(slot = 1)) // Nothing to eat in hand
        clientSends(eatingEvent(data = 0))
        assertTrue(receivedPackets().none { it.contentEquals(ActorEvent(7, ActorEvent.EATING_ITEM, POTION_ITEM shl 16 or 5).encode()) })
    }

    @Test
    fun `a hungry player eats cake a slice at a time, the last slice taking the cake, but a full one can't`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = cakes[0]

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertEquals(cakes[0], world.stateAt(at))

        session.hunger.food = 10
        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertEquals(cakes[1], world.stateAt(at))
        assertEquals(12, session.hunger.food)
        assertEquals(5f + 2 * 0.1f * 2, session.hunger.saturation)

        world[at] = cakes[6]
        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertEquals(AIR, world.stateAt(at)?.name)
    }

    @Test
    fun `a lit candle on a cake goes out at a click, and the next eats a slice, popping the candle off`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = candleCakes[1]
        session.hunger.food = 10

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertEquals(candleCakes[0], world.stateAt(at))
        assertEquals(10, session.hunger.food)

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = 0))
        assertEquals(cakes[1], world.stateAt(at))
        assertEquals(listOf(ItemStack(candle)), world.items.map { it.stack })
    }

    @Test
    fun `a candle goes on a whole cake, used up, but a bitten one is eaten instead`() {
        spawn()
        val at = BlockPos(1, -63, 0)
        world[at] = cakes[0]
        session.give(ItemStack(candle, count = 2))
        session.hunger.food = 10

        clientSends(placeBlock(against = at, face = 1, slot = 0, held = CANDLE_ITEM))
        assertEquals(candleCakes[0], world.stateAt(at))
        assertEquals(1, session.heldStack?.count)
        assertEquals(10, session.hunger.food)

        world[at] = cakes[1]
        clientSends(placeBlock(against = at, face = 1, slot = 0, held = CANDLE_ITEM))
        assertEquals(cakes[2], world.stateAt(at))
        assertEquals(1, session.heldStack?.count)
    }

    @Test
    fun `with the doTileDrops rule off, a survival break drops nothing`() {
        spawn()
        world.rules.set("doTileDrops", false)
        val block = BlockPos(1, -63, 0)
        world[block] = planks
        clientSends(breakingInput(tick = 200, START_DESTROY to block))
        clientSends(breakingInput(tick = 260, STOP_DESTROY to block, destroying = block))
        assertEquals(AIR_NETWORK_ID, world.blockAt(block))
        assertTrue(world.items.isEmpty())
    }

    @Test
    fun `a survival break drops the block, which the player sees land and picks up`() {
        spawn()
        val block = BlockPos(1, -63, 0)
        world[block] = planks
        clientSends(breakingInput(tick = 200, START_DESTROY to block))
        clientSends(breakingInput(tick = 260, STOP_DESTROY to block, destroying = block))

        val dropped = world.items.single()
        assertEquals(ItemStack(creative.items[0].stack.item, block = planks), dropped.stack)
        sent.clear()
        session.syncItems()
        assertEquals(0x0F, receivedPacket()[0].toInt()) // AddItemActor

        // It can't be picked up for ten ticks. It pops out a random way, so the player then walks over to it.
        session.collectItems()
        assertTrue(world.items.isNotEmpty())
        repeat(10) { world.tickItems() }
        clientSends(playerAuthInput(Vec3(dropped.position.x, dropped.position.y + 1.62f, dropped.position.z)))
        sent.clear()
        session.collectItems()

        val (slot, taken) = sent.map { batches.decode(it).single() }
        assertContentEquals(InventorySlot(0, dropped.stack, stackId = 1).encode(), slot)
        assertContentEquals(TakeItemActor(dropped.id, takerId = 7).encode(), taken)
        assertTrue(world.items.isEmpty())
        sent.clear()
        session.syncItems()
        assertContentEquals(RemoveActor(dropped.id).encode(), receivedPacket())
    }

    @Test
    fun `breaking a block wears the tool it's broken with, which the client hears`() {
        spawn()
        val ground = BlockPos(1, -64, 0)
        session.give(ItemStack(pickaxe))

        // A wooden pickaxe takes 23 ticks over stone. The client didn't predict the wear here.
        clientSends(breakingInput(tick = 200, START_DESTROY to ground))
        sent.clear()
        clientSends(breakingInput(tick = 223, STOP_DESTROY to ground, destroying = ground, held = PICKAXE_ITEM))

        assertEquals(AIR_NETWORK_ID, world.blockAt(ground))
        assertEquals(1, session.heldStack?.damage)
        val slot = InventorySlot(0, ItemStack(pickaxe).withDamage(1), stackId = 1).encode()
        assertEquals(1, receivedPackets().count { it.contentEquals(slot) })
    }

    @Test
    fun `the tool a break wears goes by the break's legacy request ID until the client hears what it is now`() {
        spawn()
        val ground = BlockPos(1, -64, 0)
        session.give(ItemStack(pickaxe))
        clientSends(breakingInput(tick = 200, START_DESTROY to ground))
        sent.clear()

        clientSends(breakingInput(tick = 223, STOP_DESTROY to ground, destroying = ground, held = PICKAXE_ITEM, legacyRequestId = -5062))
        val slot = InventorySlot(0, ItemStack(pickaxe).withDamage(1), stackId = 1).encode()
        assertEquals(1, receivedPackets().count { it.contentEquals(slot) }) // Once, not again for the acknowledgement

        // Request -9 drops the pickaxe the client still names -5062.
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(-9).writeVarUInt(1)
                    .writeVarUInt(3).writeByte(3).writeByte(1).writeByte(28).writeBoolean(false).writeByte(0).writeIntLE(-5062).writeBoolean(false)
                    .writeVarUInt(0).writeIntLE(0),
            ),
        )
        assertEquals(0, receivedPacket()[3].toInt()) // The response's result: accepted
        assertNull(session.heldStack)
    }

    @Test
    fun `a tool worn out breaks, which everyone around hears`() {
        spawn()
        val ground = BlockPos(1, -64, 0)
        session.give(ItemStack(pickaxe).withDamage(59))
        clientSends(breakingInput(tick = 200, START_DESTROY to ground))
        sent.clear()

        clientSends(breakingInput(tick = 223, STOP_DESTROY to ground, destroying = ground, held = PICKAXE_ITEM))

        assertNull(session.heldStack)
        val packets = receivedPackets()
        assertTrue(packets.any { it.contentEquals(LevelSoundEvent(LevelSoundEvent.BREAK, standing, -1).encode()) })
        assertTrue(packets.any { it.contentEquals(InventorySlot(0, stack = null, stackId = 0).encode()) })
    }

    @Test
    fun `an orb mends a worn item with Mending, rather than give the player experience`() {
        spawn()
        val mending = ItemStack(pickaxe).withDamage(10).withEnchantments(listOf(EnchantmentLevel(MENDING, 1)))
        session.give(mending)
        clientSends(playerAuthInput(standing))
        world.spawnOrb(3, Vec3(standing.x, standing.y - 1.62f, standing.z), Vec3(0f, 0f, 0f))
        sent.clear()

        session.collectOrbs()

        // Two uses a point, and none of the three left over, under a new stack ID, for the client to take notice of.
        val mended = mending.withDamage(4)
        assertEquals(mended, session.heldStack)
        val expected = listOf(LevelEvent(LevelEvent.SOUND_EXPERIENCE_ORB, standing, 0), InventorySlot(0, mended, stackId = 2))
        assertEquals(expected.map { it.encode().toList() }, receivedPackets().map { it.toList() })
    }

    @Test
    fun `a dropped item is thrown from the player, out of their reach for two seconds`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickPlanksIntoHotbar()

        // Request -3 drops 10 of the stack in hotbar slot 0, which is stack 1.
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(-3).writeVarUInt(1)
                    .writeVarUInt(3).writeByte(3).writeByte(10).writeByte(28).writeBoolean(false).writeByte(0).writeIntLE(1).writeBoolean(false)
                    .writeVarUInt(0).writeIntLE(0),
            ),
        )

        val thrown = world.items.single()
        assertEquals(10, thrown.stack.count)
        assertEquals(40, thrown.pickupDelay)
        assertEquals(standing.y - 0.3f, thrown.position.y, 0.001f) // From just below the player's eyes
        assertTrue(thrown.velocity.z > 0) // The way they look: south, with a yaw of 0
    }

    @Test
    fun `items that merge go from the client's world but one, which it hears holds them all`() {
        spawn()
        val stack = ItemStack(creative.items[0].stack.item, block = planks)
        val smaller = world.spawnItem(stack, Vec3(5.5f, -63f, 5.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        val larger = world.spawnItem(stack.copy(count = 2), Vec3(5.5f, -63f, 6f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        session.syncItems()
        sent.clear()

        repeat(20) { world.tickItems() } // On the ground, they look for each other once a second
        session.syncItems()

        val expected = listOf(RemoveActor(smaller.id), ActorEvent(larger.id, ActorEvent.UPDATE_STACK_SIZE, 3))
        assertEquals(expected.map { it.encode().toList() }, receivedPackets().map { it.toList() })
    }

    @Test
    fun `pressing Q throws from a hotbar slot, if the client had there what Kore has`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickPlanksIntoHotbar()
        val planksStack = creative.items[0].stack

        clientSends(dropFromSlot(slot = 0, had = 64, dropping = 1))
        val thrown = world.items.single()
        assertEquals(1, thrown.stack.count)
        assertEquals(40, thrown.pickupDelay)
        assertContentEquals(InventorySlot(0, planksStack.copy(count = 63), stackId = 1).encode(), receivedPacket())

        // A client that still counts 64 is out of step: nothing is thrown, and it hears what the slot holds.
        clientSends(dropFromSlot(slot = 0, had = 64, dropping = 64))
        assertEquals(1, world.items.size)
        assertContentEquals(InventorySlot(0, planksStack.copy(count = 63), stackId = 1).encode(), receivedPacket())

        // Ctrl+Q throws the whole stack.
        clientSends(dropFromSlot(slot = 0, had = 63, dropping = 63))
        assertEquals(63, world.items.last().stack.count)
        assertContentEquals(InventorySlot(0, stack = null, stackId = 0).encode(), receivedPacket())
    }

    @Test
    fun `a transaction with a legacy request ID gets the slots it changed back, which go by that ID meanwhile`() {
        config = config.copy(gameMode = GameMode.CREATIVE)
        spawn()
        pickPlanksIntoHotbar()

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0, legacyRequestId = -6058))
        val slot = InventorySlot(0, creative.items[0].stack.copy(count = 64), stackId = 1).encode()
        assertTrue(sent.flatMap { batches.decode(it) }.any { it.contentEquals(slot) })

        // Request -9 destroys one of the stack the client still names -6058.
        sent.clear()
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(-9).writeVarUInt(1)
                    .writeVarUInt(4).writeByte(4).writeByte(1).writeByte(28).writeBoolean(false).writeByte(0).writeIntLE(-6058)
                    .writeVarUInt(0).writeIntLE(0),
            ),
        )
        assertEquals(0, receivedPacket()[3].toInt()) // The response's result: accepted
    }

    @Test
    fun `placing in survival uses up the stack, and the client is put right if a placement fails`() {
        spawn()
        world.spawnItem(ItemStack(creative.items[0].stack.item, count = 2, block = planks), Vec3(1f, -63f, 0.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        session.collectItems()

        clientSends(placeBlock(against = BlockPos(1, -64, 0), face = 1, slot = 0))
        clientSends(placeBlock(against = BlockPos(2, -64, 0), face = 1, slot = 0))
        assertEquals(planks, world.stateAt(BlockPos(2, -63, 0)))

        // Both are used up, so a third placement fails, and the client hears its slot is empty.
        sent.clear()
        clientSends(placeBlock(against = BlockPos(3, -64, 0), face = 1, slot = 0))
        assertEquals(AIR_NETWORK_ID, world.blockAt(BlockPos(3, -63, 0)))
        assertContentEquals(InventorySlot(0, stack = null, stackId = 0).encode(), receivedPacket())
    }

    @Test
    fun `the held slot follows the client`() {
        spawn()

        clientSends(mobEquipment(slot = 3))
        assertEquals(3, session.heldSlot)

        clientSends(mobEquipment(slot = 12)) // Not in the hotbar
        assertEquals(3, session.heldSlot)
    }

    @Test
    fun `a client that cancels during resource packs goes no further`() {
        logIn()

        clientSends(packResponse(0, "cancel"))
        clientSends(packResponse(2, "downloadingfinished"))

        assertTrue(sent.isEmpty())
        assertFalse(session.isLoadingWorld)
    }

    @Test
    fun `a plugin listening to asyncPlayerJoin has the player wait at the door, before the packs, until it lets them in`() {
        var waiting: JoinGate? = null
        events = object : ServerEvents {
            override fun playerJoining(gate: JoinGate) {
                gate.heardBy("bans")
                waiting = gate
            }
        }
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        val gate = assertNotNull(waiting)
        assertEquals("Steve", gate.name)
        assertEquals(XUID, gate.xuid)
        assertTrue(sent.isEmpty(), "nothing until the plugin answers")
        assertEquals(JOIN_TIMEOUT_TICKS, scheduled.single().first)

        gate.answered("bans")
        val (loginSuccess, packsInfo) = batches.decode(sent.single())
        assertContentEquals(bytes(0x02, 0x00, 0x00, 0x00, 0x00), loginSuccess)
        assertEquals(0x06, packsInfo[0].toInt())

        // The timeout, once they're in, does nothing.
        sent.clear()
        scheduled.single().second()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a plugin turning a player away at the door disconnects them with its reason, and plugins too slow time out`() {
        var waiting: JoinGate? = null
        events = object : ServerEvents {
            override fun playerJoining(gate: JoinGate) {
                gate.heardBy("bans")
                waiting = gate
            }
        }
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        assertNotNull(waiting).refuse("Banned")
        assertContentEquals(Disconnect(Disconnect.Reason.NOT_ALLOWED, "Banned").encode(), receivedPacket())
        assertFalse(session.isInGame)

        sent.clear()
        clientSends(packResponse(3, "resourcepackstackfinished"))
        assertTrue(sent.isEmpty(), "a player turned away gets no further")
    }

    @Test
    fun `plugins too slow to answer have the player turned away, and one who leaves at the door is let go`() {
        var waiting: JoinGate? = null
        events = object : ServerEvents {
            override fun playerJoining(gate: JoinGate) {
                gate.heardBy("bans")
                waiting = gate
            }
        }
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        scheduled.single().second()
        assertContentEquals(Disconnect(Disconnect.Reason.NOT_ALLOWED, JOIN_TIMED_OUT).encode(), receivedPacket())
        assertFalse(assertNotNull(waiting).isOpen)
    }

    @Test
    fun `a player who leaves while they wait at the door is never decided`() {
        var waiting: JoinGate? = null
        events = object : ServerEvents {
            override fun playerJoining(gate: JoinGate) {
                gate.heardBy("bans")
                waiting = gate
            }
        }
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        session.leave()
        val gate = assertNotNull(waiting)
        assertFalse(gate.isOpen)
        gate.answered("bans")
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `with the allowlist on, a player who isn't on it is turned away before plugins hear of them`() {
        var heard = false
        events = object : ServerEvents {
            override fun playerJoining(gate: JoinGate) {
                heard = true
            }
        }
        allowlist = Allowlist(enabled = true).also { it.add("Alex") }
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        assertContentEquals(Disconnect(Disconnect.Reason.NOT_ALLOWED, NOT_ALLOWED_TO_JOIN).encode(), receivedPacket())
        assertFalse(heard)
    }

    @Test
    fun `a player on the allowlist comes in, and their entry takes their XUID`() {
        allowlist = Allowlist(enabled = true).also { it.add("steve") }
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        val refused = Disconnect(Disconnect.Reason.NOT_ALLOWED, NOT_ALLOWED_TO_JOIN).encode().toList()
        val packets = receivedPackets()
        assertTrue(packets.isNotEmpty() && packets.none { it.toList() == refused }, "they're let in")
        assertEquals(listOf(XUID), allowlist.entries().map { it.xuid })
    }

    @Test
    fun `with allow-player-joining off, nobody comes in unless a plugin lets them`() {
        config = config.copy(allowPlayerJoining = false)
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        assertContentEquals(Disconnect(Disconnect.Reason.NOT_ALLOWED, NOT_ALLOWED_TO_JOIN).encode(), receivedPacket())
    }

    @Test
    fun `a plugin's titles go to the player as the title command sends them, with their times first and an empty one clearing it`() {
        spawn()
        sent.clear()

        session.setTitle(ScreenText("Chapter 1"), ScreenText("{\"rawtext\":[{\"text\":\"Trouble\"}]}", raw = true), TitleTimes(2, 100, 4))
        assertEquals(
            listOf(
                SetTitle(SetTitle.TIMES, fadeIn = 2, stay = 100, fadeOut = 4),
                SetTitle(SetTitle.SUBTITLE + SetTitle.RAW, "{\"rawtext\":[{\"text\":\"Trouble\"}]}"),
                SetTitle(SetTitle.TITLE, "Chapter 1"),
            ).map { it.encode().toList() },
            batches.decode(sent.single()).map { it.toList() },
        )

        sent.clear()
        session.setTitle(ScreenText(""), null, null)
        session.setActionBar(ScreenText("hi"))
        session.clearTitle(reset = true)
        assertEquals(
            listOf(SetTitle(SetTitle.CLEAR), SetTitle(SetTitle.ACTION_BAR, "hi"), SetTitle(SetTitle.RESET)).map { it.encode().toList() },
            receivedPackets().map { it.toList() },
        )
    }

    @Test
    fun `a plugin's popups, tips and toasts go to the player as the client shows them`() {
        spawn()
        sent.clear()

        session.showHudText(Text.POPUP, "pop")
        session.showHudText(Text.TIP, "tip")
        session.showToast("Title", "Message")
        assertEquals(
            listOf(Text(Text.POPUP, "pop"), Text(Text.TIP, "tip"), ToastRequestPacket("Title", "Message")).map { it.encode().toList() },
            receivedPackets().map { it.toList() },
        )
        assertFailsWith<IllegalArgumentException> { session.showHudText(Text.CHAT, "not over the hotbar") }
    }

    @Test
    fun `plugins' boss bars each go on a hidden, silent, still entity of their own, change only what changed, and go`() {
        spawn()
        // The world's next two entity IDs, which the bars take, as no entity is made in between.
        val raidId = world.newEntityId() + 1
        val xpId = raidId + 1
        fun event(on: Long, type: Int, title: String, progress: Float, color: Int) =
            BossEventPacket(ProtocolTypes.ActorUniqueID(on), type, title, title, progress, color, 0).encode().toList()
        fun entity(on: Long, title: String, health: Float) = AddMob(
            on, "minecraft:creeper", Vec3(session.position.x, -74f, session.position.z), Vec3(0f, 0f, 0f), 0f, health, 100f,
            flags = setOf(ActorFlag.INVISIBLE, ActorFlag.NO_AI, ActorFlag.SILENT), scale = 0f, width = 0f, height = 0f, colour = null,
            properties = emptyList(), extra = listOf(StringItem(ActorDataId.NAME, title)),
        ).encode().toList()
        fun health(on: Long, value: Float) = UpdateAttributes(on, listOf(Attribute("minecraft:health", 0f, 100f, value, 100f))).encode().toList()
        val update = ProtocolEnums.BossEventUpdateType

        session.setBossBar("raid", BossBar("Raid", 100f, 2))
        session.setBossBar("xp", BossBar("Double XP", 75f, 4))
        assertEquals(
            listOf(entity(raidId, "Raid", 100f), event(raidId, update.ADD, "Raid", 1f, 2), entity(xpId, "Double XP", 75f), event(xpId, update.ADD, "Double XP", 0.75f, 4)),
            receivedPackets().map { it.toList() },
        )

        session.setBossBar("raid", BossBar("Raid", 40f, 2))
        session.setBossBar("raid", BossBar("Wave 2", 40f, 1))
        assertEquals(
            listOf(
                health(raidId, 40f), event(raidId, update.UPDATE_PERCENT, "Raid", 0.4f, 2),
                event(raidId, update.UPDATE_NAME, "Wave 2", 0.4f, 1), event(raidId, update.UPDATE_STYLE, "Wave 2", 0.4f, 1),
            ),
            receivedPackets().map { it.toList() },
        )
        assertEquals(listOf("raid", "xp"), session.bossBars.keys.toList())

        session.tickScreen()
        assertEquals(emptyList(), receivedPackets(), "the entities stay put while the player hasn't gone far")
        session.teleport(Vec3(100f, 10f, 50f), 0f, 0f)
        sent.clear()
        session.tickScreen()
        assertEquals(
            listOf(raidId, xpId).map { MoveActorAbsolute(it, Vec3(100f, -74f, 50f), onGround = false, teleport = true).encode().toList() },
            receivedPackets().map { it.toList() },
        )

        session.setBossBar("raid", null)
        session.setBossBar("raid", null)
        assertEquals(listOf(event(raidId, update.REMOVE, "Wave 2", 0.4f, 1), RemoveActor(raidId).encode().toList()), receivedPackets().map { it.toList() })
        assertEquals(listOf("xp"), session.bossBars.keys.toList())
    }

    @Test
    fun `plugins' boss bars come back on new entities once the client's loading screen into another dimension closes, as they were`() {
        spawn()
        val first = world.newEntityId() + 1
        // Each new bar takes the world's next entity ID, as none is made in between.
        val second = first + 1
        fun event(on: Long, type: Int) = BossEventPacket(ProtocolTypes.ActorUniqueID(on), type, "Raid", "Raid", 0.4f, 2, 0).encode().toList()
        fun entity(on: Long) = AddMob(
            on, "minecraft:creeper", Vec3(0.5f, -10f, 0.5f), Vec3(0f, 0f, 0f), 0f, 40f, 100f,
            flags = setOf(ActorFlag.INVISIBLE, ActorFlag.NO_AI, ActorFlag.SILENT), scale = 0f, width = 0f, height = 0f, colour = null,
            properties = emptyList(), extra = listOf(StringItem(ActorDataId.NAME, "Raid")),
        ).encode().toList()
        // Only what's of the bar: its entity coming and going, and the bar's own events.
        val removals = listOf(RemoveActor(first), RemoveActor(second)).map { it.encode().toList() }
        fun barPackets() = receivedPackets().map { it.toList() }.filter { it[0].toInt() == 13 || it[0].toInt() == 74 || it in removals }
        val update = ProtocolEnums.BossEventUpdateType
        session.setBossBar("raid", BossBar("Raid", 40f, 2))
        sent.clear()

        session.changeDimension(Dimension.NETHER, Vec3(0.5f, 64f, 0.5f))
        session.tickPortal()
        clientSends(loadingScreen(1))
        clientSends(playerAction(CHANGE_DIMENSION_ACK, BlockPos(0, 0, 0)))
        assertEquals(emptyList(), barPackets(), "not while the client's loading screen is up, as it drops what it's sent then")

        clientSends(loadingScreen(2))
        assertEquals(listOf(event(first, update.REMOVE), RemoveActor(first).encode().toList(), entity(second), event(second, update.ADD)), barPackets())
        assertEquals(mapOf("raid" to BossBar("Raid", 40f, 2)), session.bossBars)

        clientSends(loadingScreen(2))
        assertEquals(emptyList(), barPackets(), "only once a change")
    }

    @Test
    fun `a plugin's sidebar is an objective of its own, its lines fake players, sending only the lines that change`() {
        spawn()
        val base = 1L shl 40
        fun display(title: String) = SetDisplayObjectivePacket("sidebar", "kore_sidebar", title, "dummy", 0).encode().toList()
        fun line(id: Long, score: Int, name: String) = ScoreEntry.FakePlayer(id, "kore_sidebar", score, name)
        fun off(id: Long) = ScoreEntry.Remove(id, "kore_sidebar")
        fun scores(vararg entries: ScoreEntry) = SetScore(entries.toList()).encode().toList()
        val removed = RemoveObjectivePacket("kore_sidebar").encode().toList()

        session.setSidebar(Sidebar("Mistvale", listOf("Coins: 120", "", "")))
        assertEquals(
            listOf(display("Mistvale"), scores(line(base + 1, 1, "Coins: 120"), line(base + 2, 2, "§1"), line(base + 3, 3, "§2"))),
            receivedPackets().map { it.toList() },
            "a blank line has a hidden colour code, as no line's name is empty",
        )

        session.setSidebar(Sidebar("Mistvale", listOf("Coins: 125", "", "")))
        session.setSidebar(Sidebar("Mistvale", listOf("Coins: 125", "")))
        session.setSidebar(Sidebar("Mistvale", listOf("Coins: 125", "", "site")))
        assertEquals(
            listOf(scores(off(base + 1), line(base + 4, 1, "Coins: 125")), scores(off(base + 3)), scores(line(base + 5, 3, "site"))),
            receivedPackets().map { it.toList() },
        )

        session.setSidebar(Sidebar("Mistvale 2", listOf("Coins: 125")))
        assertEquals(listOf(removed, display("Mistvale 2"), scores(line(base + 6, 1, "Coins: 125"))), receivedPackets().map { it.toList() }, "a new title is a new objective")

        session.setSidebar(null)
        session.setSidebar(null)
        assertEquals(listOf(removed), receivedPackets().map { it.toList() })
        assertNull(session.sidebar)
    }

    @Test
    fun `the world's scoreboard shows its slots and online players' scores by their entities, and gives way to a plugin's sidebar`() {
        spawn()
        val board = world.scoreboard
        val kills = board.addObjective("kills", "Kills")!!
        board.setScore(kills, Participant.Player(session.uniqueId), 5)
        board.setScore(kills, Participant.Fake("Herobrine"), 10)
        board.setScore(kills, Participant.Player(12345), 1)
        board.setDisplay(DisplaySlot.SIDEBAR, Display(kills, ascending = false))
        board.setDisplay(DisplaySlot.LIST, Display(kills, ascending = false))
        fun display(objective: String, title: String, sort: Int) = SetDisplayObjectivePacket("sidebar", objective, title, "dummy", sort).encode().toList()
        fun scores(vararg entries: ScoreEntry) = SetScore(entries.toList()).encode().toList()
        val shown = listOf(display("kills", "Kills", 1), scores(ScoreEntry.Player(1, "kills", 5, 7), ScoreEntry.FakePlayer(2, "kills", 10, "Herobrine")))

        session.showScoreboard()
        assertEquals(shown, receivedPackets().map { it.toList() }, "only the sidebar, not the pause screen's list, and no offline player's score")

        session.scoreChanged(kills, 2, 11)
        session.scoreChanged(kills, 2, null)
        assertEquals(
            listOf(scores(ScoreEntry.FakePlayer(2, "kills", 11, "Herobrine")), scores(ScoreEntry.Remove(2, "kills"))),
            receivedPackets().map { it.toList() },
        )

        session.setSidebar(Sidebar("Mine", emptyList()))
        assertEquals(listOf(display("kore_sidebar", "Mine", 0), RemoveObjectivePacket("kills").encode().toList()), receivedPackets().map { it.toList() })
        session.scoreChanged(kills, 2, 12)
        assertEquals(emptyList(), receivedPackets(), "the world's sidebar isn't the player's while a plugin shows them their own")

        session.setSidebar(null)
        assertEquals(listOf(RemoveObjectivePacket("kore_sidebar").encode().toList()) + shown, receivedPackets().map { it.toList() })
        board.addObjective("deaths")
        session.objectiveNamesChanged()
        assertEquals(
            listOf(UpdateSoftEnumPacket("ScoreboardObjectives", listOf("kills", "deaths"), 2).encode().toList()),
            receivedPackets().map { it.toList() },
            "the client completes /scoreboard's objectives from their names",
        )
    }

    @Test
    fun `a boss bar set before the player's in the game goes to them once they are`() {
        loadWorld()
        session.setBossBar("early", BossBar("Early", 50f, 0))
        session.setSidebar(Sidebar("Early", listOf("line")))
        session.tickScreen()
        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        clientSends(setLocalPlayerAsInitialised(runtimeId = 7))
        sent.clear()
        session.tickScreen()
        assertEquals(listOf(107, 108, 13, 74), receivedPackets().map { it[0].toInt() }, "the sidebar and its lines, then the bar's entity and the bar")
    }

    @Test
    fun `a plugin hides parts of the player's HUD and puts them back, and Kore keeps track of which are hidden`() {
        spawn()
        sent.clear()

        session.setHudVisibility(hide = true, listOf(8, 6, 8))
        assertEquals(sortedSetOf(6, 8), session.hiddenHud)
        // SetHud (308): two elements, each an int, then Hide (0).
        assertContentEquals(bytes(0xB4, 0x02, 0x02, 8, 0, 0, 0, 6, 0, 0, 0, 0x00), receivedPacket())

        session.setHudVisibility(hide = false, listOf(6))
        assertEquals(sortedSetOf(8), session.hiddenHud)
        assertContentEquals(SetHud(listOf(6), hide = false).encode(), receivedPacket())
    }

    @Test
    fun `a login that doesn't authenticate is disconnected`() {
        negotiateSettings()

        clientSends(login(TestAuthority().multiplayerToken(clientKey)))
        clientSends(login(authority.multiplayerToken(clientKey)))

        // Disconnect (5) with reason NotAuthenticated (46, zigzagged to 92) and no custom message.
        assertContentEquals(bytes(0x05, 0x5C, 0x01), receivedPacket())
        assertEquals(1, sent.size)
        assertNull(session.player)
    }

    @Test
    fun `packets out of order are ignored`() {
        clientSends(login(authority.multiplayerToken(clientKey)))

        assertNull(session.player)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a malformed batch doesn't derail the session`() {
        negotiateSettings()

        session.receive(bytes(0x05, 0x01))
        clientSends(login(authority.multiplayerToken(clientKey)))

        assertEquals("Steve", session.player?.displayName)
    }

    private fun negotiateSettings() {
        clientSends(requestNetworkSettings(PROTOCOL))
        sent.clear()
        batches.enableCompression(256)
    }

    private fun logIn() {
        negotiateSettings()
        clientSends(login(authority.multiplayerToken(clientKey)))
        sent.clear()
    }

    private fun loadWorld() {
        logIn()
        clientSends(packResponse(2, "downloadingfinished"))
        clientSends(packResponse(3, "resourcepackstackfinished"))
        sent.clear()
    }

    private fun requestChunkRadius(radius: Int, maxRadius: Int) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(69).writeVarInt(radius).writeByte(maxRadius))

    private fun clientCacheStatus(supported: Boolean) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(129).writeBoolean(supported))

    private fun packResponse(tag: Int, name: String) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(8).writeVarUInt(tag).writeString(name))

    private fun clientSends(vararg packets: ByteArray) = session.receive(batches.encode(packets.toList()))

    /** The client's loading screen opening (1) or closing (2), with no ID. */
    private fun loadingScreen(type: Int) = ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(312).writeVarInt(type).writeBoolean(false))

    private fun receivedPacket() = batches.decode(sent.last()).single()

    /** Every packet sent since the last look, in order, across however many batches carried them. */
    private fun receivedPackets() = sent.flatMap { batches.decode(it) }.also { sent.clear() }

    /** That [actual] is [expected], give or take what floats lose. */
    private fun assertNear(expected: Vec3, actual: Vec3) {
        val near = kotlin.math.abs(expected.x - actual.x) < 0.01f && kotlin.math.abs(expected.y - actual.y) < 0.01f && kotlin.math.abs(expected.z - actual.z) < 0.01f
        assertTrue(near, "expected $expected, but was $actual")
    }

    /** Spawns the player into a view two chunks wide, and forgets what was sent on the way. */
    private fun spawn() {
        loadWorld()
        clientSends(requestChunkRadius(radius = 2, maxRadius = 2))
        clientSends(setLocalPlayerAsInitialised(runtimeId = 7))
        sent.clear()
    }

    /** A PlayerAuthInput with the player at [position], the input flags numbered in [inputs] set, and nothing else going on. */
    private fun playerAuthInput(position: Vec3, inputs: List<Int> = emptyList(), tick: Long = 100, pitch: Float = 0f, yaw: Float = 0f) = ByteBufUtil.getBytes(
        Unpooled.buffer()
            .writeVarUInt(144)
            .writeFloatLE(pitch).writeFloatLE(yaw).writeFloatLE(position.x).writeFloatLE(position.y).writeFloatLE(position.z)
            .writeZero(12).writeVarUInt(inputs.size).apply { inputs.forEach { writeVarInt(it) } }
            .writeVarUInt(1).writeVarUInt(0).writeVarInt(1).writeZero(8)
            .writeVarULong(tick).writeZero(12).writeZero(5).writeZero(28),
    )

    /** The player's actor data as Kore sends it when they start or stop sprinting or sneaking. */
    private fun playerData(vararg flags: ActorFlag, height: Float, tick: Long): ByteArray {
        val always = setOf(ActorFlag.BREATHING, ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.CAN_CLIMB)
        return SetActorData(7, listOf(flagsItem(always + flags), FloatItem(ActorDataId.HEIGHT, height)), tick).encode()
    }

    private val standing = Vec3(0.5f, -61.38f, 0.5f)

    /** Uses the item [held], in hotbar [slot], on the mob [target], as a right click does. */
    private fun useOn(target: Long, held: Int, slot: Int = 0) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(3).writeVarUInt(0)
            .writeVarULong(target).writeVarInt(0).writeVarInt(slot).writeByte(0)
            .writeShortLE(held).writeShortLE(1).writeVarUInt(0).writeBoolean(false).writeVarUInt(0).writeByteArray(ByteArray(0))
            .writeZero(24),
    )

    /** Hits the entity [target] with what's in hotbar slot 0, as a left click does. */
    private fun hitOn(target: Long) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(3).writeVarUInt(0)
            .writeVarULong(target).writeVarInt(1).writeVarInt(0).writeByte(0)
            .writeShortLE(0).writeShortLE(0).writeVarUInt(0).writeBoolean(false).writeVarUInt(0).writeByteArray(ByteArray(0))
            .writeZero(24),
    )

    private fun interact(action: Int, target: Long) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(33).writeByte(action).writeVarULong(target).writeBoolean(false))

    private fun containerClose(window: Int, type: Int) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(47).writeByte(window).writeByte(type).writeBoolean(false))

    /**
     * A PlayerAuthInput for the player standing still at the client's
     * [tick], carrying the steps of breaking a block in [actions], each
     * against its upper face, and [destroying] a block, if it's set.
     */
    private fun breakingInput(tick: Long, vararg actions: Pair<Int, BlockPos>, destroying: BlockPos? = null, held: Int = 0, legacyRequestId: Int = 0) = ByteBufUtil.getBytes(
        Unpooled.buffer()
            .writeVarUInt(144)
            .writeZero(8).writeFloatLE(standing.x).writeFloatLE(standing.y).writeFloatLE(standing.z)
            .writeZero(12).writeVarUInt(0)
            .writeVarUInt(1).writeVarUInt(0).writeVarInt(1).writeZero(8)
            .writeVarULong(tick).writeZero(12)
            .writeBoolean(destroying != null)
            .apply {
                if (destroying != null) {
                    writeVarInt(legacyRequestId).writeBoolean(false)
                    // A legacy request names the slot it changes, hotbar slot 0, wearing what's held there.
                    if (legacyRequestId == 0) writeVarUInt(0) else writeVarUInt(1).writeVarUInt(0).writeBoolean(true).writeByte(0).writeBoolean(false).writeVarUInt(0).heldItem(held).heldItem(held)
                    writeVarInt(2).writeByte(1).writeBlockPos(destroying).writeByte(1).writeVarInt(0).writeByte(0) // Destroy, from hotbar slot 0
                    heldItem(held)
                    writeZero(24).writeVarUInt(stone.networkId).writeByte(1).writeByte(0)
                }
            }
            .writeBoolean(false) // No item stack request
            .writeBoolean(actions.isNotEmpty())
            .apply {
                if (actions.isNotEmpty()) {
                    writeVarUInt(actions.size)
                    actions.forEach { (action, pos) -> writeVarInt(action).writeBlockPos(pos).writeVarInt(1) }
                }
            }
            .writeZero(2).writeZero(28), // No vehicle, then the move vectors and camera
    )

    private fun playerAction(action: Int, position: BlockPos) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(36).writeVarULong(7).writeVarInt(action).writeBlockPos(position).writeBlockPos(BlockPos(0, 0, 0)).writeVarInt(1),
    )

    /** A player's answer to form [id]: [json], or, with none, why: [cancel]. */
    private fun modalFormResponse(id: Int, json: String?, cancel: Int? = null) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(101).writeVarUInt(id)
            .writeBoolean(json != null).also { if (json != null) it.writeString(json) }
            .writeBoolean(cancel != null).also { if (cancel != null) it.writeByte(cancel) },
    )

    /** The client's word on virtual container session [id]: closed, or not opened, of [kind], for [cause]. */
    private fun virtualClose(id: Long, kind: Int, cause: Int) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(367).writeVarULong(id).writeByte(kind).writeByte(cause),
    )

    /** Whether the last item stack response the client was sent accepted its one request. */
    private fun accepted() = receivedPackets().last { Unpooled.wrappedBuffer(it).readVarUInt() == 148 }[3].toInt() == 0

    /** A block's data, [data], as a client sends back a sign it's written on. */
    private fun blockActorData(position: BlockPos, data: NbtMap) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(56).writeBlockPos(position).also { NbtUtils.createNetworkWriter(ByteBufOutputStream(it)).writeTag(data) },
    )

    /** Picks a stack of oak planks from the creative inventory into hotbar slot 0, and forgets the answer. */
    private fun pickPlanksIntoHotbar() = pickIntoHotbar(creativeItem = 1, slot = 0)

    /** Picks a stack of [creativeItem] from the creative inventory into an empty hotbar [slot], and forgets the answer. */
    private fun pickIntoHotbar(creativeItem: Int, slot: Int) {
        clientSends(
            ByteBufUtil.getBytes(
                Unpooled.buffer().writeVarUInt(147).writeVarUInt(1).writeVarInt(-1).writeVarUInt(2)
                    .writeVarUInt(12).writeByte(14).writeVarUInt(creativeItem).writeByte(1) // The creative item, once
                    .writeVarUInt(0).writeByte(0).writeByte(64) // Taking all 64
                    .writeByte(60).writeBoolean(false).writeByte(50).writeIntLE(-1) // From the created output
                    .writeByte(28).writeBoolean(false).writeByte(slot).writeIntLE(0) // Into the hotbar
                    .writeVarUInt(0).writeIntLE(0),
            ),
        )
        sent.clear()
    }

    /**
     * An inventory transaction clicking [face] of the block at [against] in
     * the middle, holding the item [held] in hotbar [slot]: oak planks,
     * unless it says otherwise, or nothing for 0. The client found the
     * click works unless [predictedToWork] says otherwise, and the player
     * clicked, rather than holding the button down, unless [repeated] does.
     */
    private fun placeBlock(
        against: BlockPos, face: Int, slot: Int, held: Int = PLANKS_ITEM, predictedToWork: Boolean = true, legacyRequestId: Int = 0, repeated: Boolean = false, hand: Int = 0,
    ) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(legacyRequestId).writeBoolean(false).writeVarUInt(2)
            .apply {
                // A legacy request names the slot it changes, here unchanged, as a creative player's is.
                if (legacyRequestId == 0) writeVarUInt(0) else writeVarUInt(1).writeVarUInt(0).writeBoolean(true).writeByte(0).writeBoolean(false).writeVarUInt(slot).heldItem(held).heldItem(held)
            }
            .writeVarInt(0).writeByte(if (repeated) 2 else 1).writeBlockPos(against).writeByte(face).writeVarInt(slot).writeByte(hand)
            .heldItem(held)
            .writeFloatLE(standing.x).writeFloatLE(standing.y).writeFloatLE(standing.z)
            .writeFloatLE(0.5f).writeFloatLE(1f).writeFloatLE(0.5f)
            .writeVarUInt(stone.networkId).writeBoolean(predictedToWork).writeByte(0),
    )

    /**
     * An inventory transaction using the item [held], one of it, in hotbar
     * [slot] in the air, by legacy request [legacyRequestId], as putting on
     * armour does: the client has emptied the slot already.
     */
    private fun useInAir(slot: Int, held: Int, legacyRequestId: Int, hand: Int = 0) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(legacyRequestId).writeBoolean(false).writeVarUInt(2)
            .writeVarUInt(1).writeVarUInt(0).writeBoolean(true).writeByte(0).writeBoolean(false).writeVarUInt(slot).heldItem(held, 1).heldItem(0)
            .writeVarInt(1).writeByte(1).writeBlockPos(BlockPos(0, 0, 0)).writeByte(255).writeVarInt(slot).writeByte(hand)
            .heldItem(held, 1)
            .writeFloatLE(standing.x).writeFloatLE(standing.y).writeFloatLE(standing.z)
            .writeFloatLE(0f).writeFloatLE(0f).writeFloatLE(0f)
            .writeVarUInt(0).writeBoolean(false).writeByte(0),
    )

    /** Uses the item [held], in hotbar slot 0, in the air, with no legacy request, as throwing a snowball does. */
    private fun usesInAir(held: Int) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(2).writeVarUInt(0)
            .writeVarInt(1).writeByte(1).writeBlockPos(BlockPos(0, 0, 0)).writeByte(255).writeVarInt(0).writeByte(0).heldItem(held, 1)
            .writeZero(24)
            .writeVarUInt(0).writeBoolean(false).writeByte(0),
    )

    /** An inventory transaction letting go of the use button with [held] in hotbar [slot], as stopping eating does. */
    private fun releaseItem(slot: Int, held: Int) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(4).writeVarUInt(0)
            .writeVarUInt(0).writeVarInt(slot).heldItem(held, 1).writeZero(12),
    )

    /** The client saying its player is eating, as it does every few ticks while it eats, with [data] about what. */
    private fun eatingEvent(data: Int) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(27).writeVarULong(7).writeByte(ActorEvent.EATING_ITEM).writeVarInt(data).writeBoolean(false))

    private fun mobEquipment(slot: Int) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(31).writeVarULong(7).heldItem(PLANKS_ITEM).writeByte(slot).writeByte(slot).writeByte(0),
    )

    /**
     * An inventory transaction dropping [dropping] of the [had] of [item],
     * oak planks unless said, in hotbar [slot], as pressing Q does: they
     * leave the slot and go into the world.
     */
    private fun dropFromSlot(slot: Int, had: Int, dropping: Int, item: Int = PLANKS_ITEM) = ByteBufUtil.getBytes(
        Unpooled.buffer().writeVarUInt(30).writeVarInt(0).writeBoolean(false).writeVarUInt(0).writeVarUInt(2)
            .writeVarUInt(2).writeBoolean(false).writeBoolean(true).writeVarUInt(0).writeVarUInt(0) // Into the world, dropped
            .heldItem(0).heldItem(item, dropping)
            .writeVarUInt(0).writeBoolean(true).writeByte(0).writeBoolean(false).writeVarUInt(slot) // Out of the inventory
            .heldItem(item, had).heldItem(if (had > dropping) item else 0, had - dropping),
    )

    /** A stack of [count] of the item [id], as the client describes what it holds. */
    private fun ByteBuf.heldItem(id: Int, count: Int = if (id == 0) 0 else 64): ByteBuf =
        writeShortLE(id).writeShortLE(count).writeVarUInt(0).writeBoolean(id != 0).apply { if (id != 0) writeVarInt(1) }
            .writeVarUInt(if (id == PLANKS_ITEM) planks.networkId else 0)
            .writeByteArray(ByteArray(10))

    private fun state(name: String, vararg properties: Pair<String, Any>) = BlockState(name, NbtMap.fromMap(mapOf(*properties)), version = 18168865)

    private fun setLocalPlayerAsInitialised(runtimeId: Long) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(113).writeVarULong(runtimeId))

    private fun requestNetworkSettings(protocol: Int) =
        ByteBufUtil.getBytes(Unpooled.buffer().writeVarUInt(193).writeInt(protocol))

    private fun login(token: String, skinData: String = "") =
        loginPacket(PROTOCOL, connectionRequest(tokenAuthentication(token), clientDataToken(client.private, skinData)))

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
