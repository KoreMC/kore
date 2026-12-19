package org.koremc

import org.koremc.world.mobDefinition
import org.koremc.world.anchorRespawn
import org.koremc.world.AnchorRespawn
import org.koremc.protocol.PlayerActionAck
import org.koremc.protocol.ChangeDimension
import org.koremc.world.ANCHOR_BLAST
import org.koremc.world.findPortal
import org.koremc.world.portalLanding
import org.koremc.world.netherTrip
import org.koremc.world.portalAt
import org.koremc.world.InPortal
import org.koremc.world.Dimension
import org.koremc.protocol.PositionTrackingBroadcast
import org.koremc.protocol.PositionTrackingRequest
import org.koremc.world.useCompassOn
import org.koremc.world.LODESTONE_COMPASS
import org.koremc.world.COMPASS
import org.koremc.world.LODESTONE
import org.koremc.world.tickMobSpawners
import org.koremc.world.mobSpawnerShown
import org.koremc.world.setMobSpawnerMob
import org.koremc.world.MobSpawnersDid
import org.koremc.world.MOB_SPAWNER
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.command.Allowlist
import org.koremc.command.Backup
import org.koremc.command.CommandSource
import org.koremc.command.Commands
import org.koremc.command.ConsoleSource
import org.koremc.command.Operators
import org.koremc.command.Selectable
import org.koremc.command.logOutput
import org.koremc.inventory.CURSOR_SLOT
import org.koremc.inventory.Container
import org.koremc.inventory.Crafted
import org.koremc.inventory.Crafter
import org.koremc.inventory.ENCHANTING_INPUT_SLOT
import org.koremc.inventory.EnchantingOffer
import org.koremc.inventory.HOTBAR_SIZE
import org.koremc.inventory.Location
import org.koremc.inventory.MAX_BOOKSHELVES
import org.koremc.inventory.OpenContainer
import org.koremc.inventory.PairedContainer
import org.koremc.inventory.PlayerInventory
import org.koremc.inventory.SlotStack
import org.koremc.inventory.StackRequestHandler
import org.koremc.inventory.Workstation
import org.koremc.inventory.offersFor
import org.koremc.inventory.runes
import org.koremc.inventory.writeInBook
import org.koremc.network.DisconnectReason
import org.koremc.network.NetherNetConnection
import org.koremc.protocol.ARMOUR_WINDOW
import org.koremc.protocol.Ability
import org.koremc.protocol.ActorDataId
import org.koremc.protocol.ActorEvent
import org.koremc.protocol.ActorFlag
import org.koremc.protocol.AddEffectCloud
import org.koremc.protocol.AddExperienceOrb
import org.koremc.protocol.AddFallingBlock
import org.koremc.protocol.AddItemActor
import org.koremc.protocol.AddLightning
import org.koremc.protocol.AddMob
import org.koremc.protocol.AddPlayer
import org.koremc.protocol.AddProjectile
import org.koremc.protocol.Animate
import org.koremc.protocol.Attribute
import org.koremc.protocol.BatchCodec
import org.koremc.protocol.BlockAction
import org.koremc.protocol.BlockActorData
import org.koremc.protocol.BlockEvent
import org.koremc.protocol.BlockPick
import org.koremc.protocol.ActorPick
import org.koremc.protocol.AddLeashKnot
import org.koremc.protocol.AddBoat
import org.koremc.protocol.AddPaintingPacket
import org.koremc.protocol.BookAction
import org.koremc.protocol.BookEdit
import org.koremc.protocol.ByteItem
import org.koremc.protocol.ChunkRadiusUpdated
import org.koremc.protocol.ClientCacheStatus
import org.koremc.protocol.ClientPacket
import org.koremc.protocol.ClientboundMapItemData
import org.koremc.protocol.CommandOutput
import org.koremc.protocol.CommandPermission
import org.koremc.protocol.CommandRequest
import org.koremc.protocol.CompletedUsingItem
import org.koremc.protocol.ContainerClose
import org.koremc.protocol.ContainerName
import org.koremc.protocol.ContainerOpen
import org.koremc.protocol.ContainerSetData
import org.koremc.protocol.ContainerType
import org.koremc.protocol.DeathInfo
import org.koremc.protocol.Difficulty
import org.koremc.protocol.CorrectPlayerMovePrediction
import org.koremc.protocol.Disconnect
import org.koremc.protocol.EditedBlockData
import org.koremc.protocol.EnchantOption
import org.koremc.protocol.EnumProperty
import org.koremc.protocol.FloatItem
import org.koremc.protocol.GameMode
import org.koremc.protocol.GameRulesChanged
import org.koremc.protocol.GameVersion
import org.koremc.protocol.InputFlag
import org.koremc.protocol.Interact
import org.koremc.protocol.InventoryAction
import org.koremc.protocol.InventoryContent
import org.koremc.protocol.InventorySlot
import org.koremc.protocol.InventoryTransaction
import org.koremc.protocol.ItemFrameDropItem
import org.koremc.protocol.ItemStackRequest
import org.koremc.protocol.ItemStackResponse
import org.koremc.protocol.ItemUse
import org.koremc.protocol.ItemUseAction
import org.koremc.plugin.PluginControl
import org.koremc.plugin.JOIN_TIMEOUT_TICKS
import org.koremc.plugin.JoinGate
import org.koremc.plugin.NOT_ALLOWED_TO_JOIN
import org.koremc.plugin.BlockClick
import org.koremc.plugin.PluginItem
import org.koremc.plugin.EquipmentSlot
import org.koremc.plugin.PluginTypes
import org.koremc.plugin.FormAnswer
import org.koremc.plugin.VIRTUAL_CONTAINER_MOST
import org.koremc.plugin.VirtualContainer
import org.koremc.plugin.VirtualContainerListener
import org.koremc.plugin.pluginItemOf
import org.koremc.plugin.stackOf
import org.koremc.world.DynamicProperties
import org.koremc.plugin.PluginPlayer
import org.koremc.plugin.ServerEvents
import org.koremc.plugin.scriptName
import org.koremc.plugin.PluginServer
import org.koremc.protocol.ItemUseOnEntity
import org.koremc.protocol.MAIN_HAND
import org.koremc.protocol.OFF_HAND
import org.koremc.protocol.JigsawStructureData
import org.koremc.protocol.LIGHTNING_BOLT
import org.koremc.protocol.LecternUpdate
import org.koremc.protocol.ModalFormResponse
import org.koremc.protocol.ModalFormRequestPacket
import org.koremc.protocol.VirtualContainerClosePacket
import org.koremc.protocol.VirtualContainerOpen
import org.koremc.protocol.ClientboundCloseFormPacket
import org.koremc.protocol.LevelChunk
import org.koremc.protocol.LevelEvent
import org.koremc.protocol.SpawnParticleEffect
import org.koremc.protocol.LevelSoundEvent
import org.koremc.protocol.LoadingScreen
import org.koremc.protocol.Login
import org.koremc.protocol.LoginRequest
import org.koremc.protocol.LongItem
import org.koremc.protocol.MapCreateLockedCopy
import org.koremc.protocol.MapInfoRequest
import org.koremc.protocol.MapPatch
import org.koremc.protocol.MobEffect
import org.koremc.protocol.MobEquipment
import org.koremc.protocol.MoveActorAbsolute
import org.koremc.protocol.MovePlayer
import org.koremc.protocol.NetworkChunkPublisherUpdate
import org.koremc.protocol.NetworkSettings
import org.koremc.protocol.OFFHAND_WINDOW
import org.koremc.protocol.OfferedEnchantment
import org.koremc.protocol.OpenSign
import org.koremc.protocol.PacketException
import org.koremc.protocol.PacketViolation
import org.koremc.protocol.PermissionLevel
import org.koremc.protocol.PlaySound
import org.koremc.protocol.PlayStatus
import org.koremc.protocol.PlayerAction
import org.koremc.protocol.PlayerAuthInput
import org.koremc.protocol.PlayerEnchantOptions
import org.koremc.protocol.PlayerList
import org.koremc.protocol.PlayerListEntry
import org.koremc.protocol.PlayerSkin
import org.koremc.protocol.PlayerStartItemCooldown
import org.koremc.protocol.RecordStarted
import org.koremc.protocol.RemoveActor
import org.koremc.protocol.RequestChunkRadius
import org.koremc.protocol.RequestNetworkSettings
import org.koremc.protocol.ResourcePackClientResponse
import org.koremc.protocol.ResourcePackStack
import org.koremc.protocol.ResourcePacksInfo
import org.koremc.protocol.Respawn
import org.koremc.protocol.ServerPacket
import org.koremc.protocol.Transfer
import org.koremc.protocol.SetDifficulty
import org.koremc.protocol.SetActorData
import org.koremc.protocol.SetActorMotion
import org.koremc.protocol.SetLocalPlayerAsInitialised
import org.koremc.protocol.SetPlayerGameType
import org.koremc.protocol.SetSpawnPosition
import org.koremc.protocol.SetTime
import org.koremc.protocol.ShortItem
import org.koremc.protocol.ShowArmour
import org.koremc.protocol.ShowEquipment
import org.koremc.protocol.Skin
import org.koremc.protocol.StackRequest
import org.koremc.protocol.StartGame
import org.koremc.protocol.StringItem
import org.koremc.protocol.SubChunk
import org.koremc.protocol.SubChunkEntry
import org.koremc.protocol.SubChunkOffset
import org.koremc.protocol.SubChunkRequest
import org.koremc.protocol.SubChunkResult
import org.koremc.protocol.SyncActorProperty
import org.koremc.protocol.TakeItemActor
import org.koremc.protocol.Text
import org.koremc.protocol.ToggleCrafterSlot
import org.koremc.protocol.UI_WINDOW
import org.koremc.protocol.UpdateAbilities
import org.koremc.protocol.UpdateAttributes
import org.koremc.protocol.UpdateBlock
import org.koremc.protocol.UpdatePlayerGameType
import org.koremc.protocol.UpdateSoundData
import org.koremc.protocol.abilitiesFor
import org.koremc.protocol.decodeClientPacket
import org.koremc.protocol.encode
import org.koremc.protocol.flagsItem
import org.koremc.protocol.mobData
import org.koremc.protocol.parseConnectionRequest
import org.koremc.protocol.secondFlagsItem
import org.koremc.protocol.skinFrom
import org.koremc.protocol.subChunkPayload
import org.koremc.registry.AIR
import org.koremc.registry.AIR_NETWORK_ID
import org.koremc.registry.BREACH
import org.koremc.registry.BlockState
import org.koremc.registry.CHANNELING
import org.koremc.registry.DENSITY
import org.koremc.registry.EFFICIENCY
import org.koremc.registry.FIRE_ASPECT
import org.koremc.registry.FIRE_PROTECTION
import org.koremc.registry.FLAME
import org.koremc.registry.FROST_WALKER
import org.koremc.registry.Food
import org.koremc.registry.FoodAction
import org.koremc.registry.IMPALING
import org.koremc.registry.INFINITY
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.KNOCKBACK
import org.koremc.registry.MENDING
import org.koremc.registry.MULTISHOT
import org.koremc.registry.PIERCING
import org.koremc.registry.POWER
import org.koremc.registry.PUNCH
import org.koremc.registry.QUICK_CHARGE
import org.koremc.registry.RESPIRATION
import org.koremc.registry.RIPTIDE
import org.koremc.registry.THORNS
import org.koremc.registry.VANISHING
import org.koremc.registry.WIND_BURST
import org.koremc.registry.customName
import org.koremc.registry.damage
import org.koremc.registry.durability
import org.koremc.registry.enchantments
import org.koremc.registry.levelOf
import org.koremc.registry.mendedBy
import org.koremc.registry.sameKindAs
import org.koremc.registry.suspiciousStewEffect
import org.koremc.registry.worn
import org.koremc.world.ARROW_DAMAGE
import org.koremc.world.ATTACK_EXHAUSTION
import org.koremc.world.ArrowShot
import org.koremc.world.Blast
import org.koremc.world.ENDERMAN_TELEPORT_EVENT
import org.koremc.world.LEAD
import org.koremc.world.randomTeleport
import org.koremc.world.breakKnot
import org.koremc.world.dropLead
import org.koremc.world.knotAt
import org.koremc.world.knotOn
import org.koremc.world.leashedTo
import org.koremc.world.middleOf
import org.koremc.world.takesLead
import org.koremc.world.exposure
import org.koremc.world.awayFrom
import org.koremc.world.explosionImpact
import org.koremc.world.reaches
import org.koremc.world.explosionBlocks
import org.koremc.world.BARREL
import org.koremc.world.BARREL_OPEN
import org.koremc.world.BEACON_INTERVAL
import org.koremc.world.BONE_MEAL
import org.koremc.world.BOOK_PUT
import org.koremc.world.BOW_SPEED
import org.koremc.world.BREAK_EXHAUSTION
import org.koremc.world.BREWING_BOTTLES
import org.koremc.world.BREWING_FUEL
import org.koremc.world.BREWING_REAGENT
import org.koremc.world.BREWING_STAND
import org.koremc.world.BREWS_PER_FUEL
import org.koremc.world.BlockPos
import org.koremc.world.BlockSound
import org.koremc.world.Box
import org.koremc.world.BrewingStand
import org.koremc.world.BrokenBlock
import org.koremc.world.CAKE_NUTRITION
import org.koremc.world.CAKE_SATURATION
import org.koremc.world.CLIMATE_VARIANT
import org.koremc.world.CLIMATE_VARIANTS
import org.koremc.world.COLOURS
import org.koremc.world.CRAFTER_SLOTS
import org.koremc.world.CRITICAL_HIT_PARTICLES
import org.koremc.world.CROSSBOW_FIREWORK_SPEED
import org.koremc.world.CROSSBOW_FIREWORK_WEAR
import org.koremc.world.CROSSBOW_SPEED
import org.koremc.world.Cartographed
import org.koremc.world.Changes
import org.koremc.world.ChunkIndex
import org.koremc.world.ChunkPos
import org.koremc.world.Crafter as CrafterMachine
import org.koremc.world.DISPENSER_SLOTS
import org.koremc.world.DYE_COLOURS
import org.koremc.world.ramMob
import org.koremc.world.DamageCause
import org.koremc.world.Dispenser
import org.koremc.world.EFFECT_KINDS
import org.koremc.protocol.BiomeDefinitionList
import org.koremc.world.EGG_ENTITY
import org.koremc.world.EMPTY_MAP
import org.koremc.world.ENCHANTED_HIT_PARTICLES
import org.koremc.world.ENDER_EYE
import org.koremc.world.ENDER_PEARL_DAMAGE
import org.koremc.world.Effect
import org.koremc.world.EffectLevel
import org.koremc.world.PotionEffect
import org.koremc.world.Effects
import org.koremc.world.ExperienceOrb
import org.koremc.world.FALLING_BLOCK_SIZE
import org.koremc.world.FILLED_MAP
import org.koremc.world.FIREWORK_ROCKET
import org.koremc.world.FIRE_ASPECT_TICKS
import org.koremc.world.FIRE_CHARGE
import org.koremc.world.FLAME_TICKS
import org.koremc.world.FLINT_AND_STEEL
import org.koremc.world.FURNACE_FUEL
import org.koremc.world.FURNACE_INPUT
import org.koremc.world.FURNACE_OUTPUT
import org.koremc.world.Face
import org.koremc.world.Fired
import org.koremc.world.FlatWorld
import org.koremc.world.Furnace
import org.koremc.world.GROWTH
import org.koremc.world.HEAVY_SMASH_FALL
import org.koremc.world.HOPPER
import org.koremc.world.HOPPER_SLOTS
import org.koremc.world.HUNGER_EFFECT_EXHAUSTION
import org.koremc.world.HURT_EXHAUSTION
import org.koremc.world.HeldAfter
import org.koremc.world.Hopper
import org.koremc.world.Hunger
import org.koremc.world.INFINITE_EFFECT
import org.koremc.world.ItemEntity
import org.koremc.world.ItemUsedOn
import org.koremc.world.JUMP_EXHAUSTION
import org.koremc.world.KNOCKBACK_FORCE
import org.koremc.world.KNOCKBACK_HEIGHT
import org.koremc.world.HitPush
import org.koremc.world.meleePush
import org.koremc.world.LAUNCH_DRIFT
import org.koremc.world.LOCATOR
import org.koremc.world.Liquid
import org.koremc.world.MAX_BERRY_GROWTH
import org.koremc.world.MAX_FOOD
import org.koremc.world.MAX_HEALTH
import org.koremc.world.MAX_OMINOUS_AMPLIFIER
import org.koremc.world.MAX_Y
import org.koremc.world.MILK
import org.koremc.world.MIN_Y
import org.koremc.world.MULTISHOT_SPREAD
import org.koremc.world.Machine
import org.koremc.world.MapData
import org.koremc.world.Mob
import org.koremc.world.Boat
import org.koremc.world.TNT
import org.koremc.world.PROJECTILE_SIZE
import org.koremc.world.arrowPresses
import org.koremc.world.hitTarget
import org.koremc.world.burningShotLights
import org.koremc.world.vehicleBoxes
import org.koremc.world.carriers
import org.koremc.world.breaksOnHit
import org.koremc.world.projectileTilts
import org.koremc.world.burningShotIn
import org.koremc.world.TNT_HALF_SIZE
import org.koremc.world.ignitesTnt
import org.koremc.world.lightTntWith
import org.koremc.world.tickTnt
import org.koremc.world.Angler
import org.koremc.world.FISHING_HOOK
import org.koremc.world.FISHING_ROD
import org.koremc.world.FishingHook
import org.koremc.world.HookNews
import org.koremc.world.castHook
import org.koremc.world.hookOf
import org.koremc.world.retrieve
import org.koremc.world.tickHooks
import org.koremc.registry.LURE
import org.koremc.registry.LUCK_OF_THE_SEA
import org.koremc.world.ARMOR_STAND
import org.koremc.world.ArmorStand
import org.koremc.world.STAND_HEIGHT
import org.koremc.world.STAND_STRUCTURAL
import org.koremc.world.StandHit
import org.koremc.world.StandNews
import org.koremc.world.StandUse
import org.koremc.world.blastStands
import org.koremc.world.clickedWith
import org.koremc.world.hitStand
import org.koremc.world.placeStand
import org.koremc.world.tickStands
import org.koremc.world.tntExploded
import org.koremc.world.CART_HALF_WIDTH
import org.koremc.world.CART_HEIGHT
import org.koremc.world.CartKind
import org.koremc.world.CartNews
import org.koremc.world.Minecart
import org.koremc.world.TNT_CART_FUSE
import org.koremc.world.blastCart
import org.koremc.world.breakCart
import org.koremc.world.leaveCart
import org.koremc.world.placeCart
import org.koremc.world.primeCart
import org.koremc.world.tickCarts
import org.koremc.world.PAINTING
import org.koremc.world.Painting
import org.koremc.world.blastPaintings
import org.koremc.world.placePainting
import org.koremc.world.takeDownPainting
import org.koremc.world.tickPaintings
import org.koremc.world.BOAT_BUOYANCY
import org.koremc.world.BOAT_HALF_WIDTH
import org.koremc.world.BOAT_HEIGHT
import org.koremc.world.CHEST_BOAT_SLOTS
import org.koremc.world.boatOfItem
import org.koremc.world.breakBoat
import org.koremc.world.leaveBoat
import org.koremc.world.placeBoat
import org.koremc.world.tickBoats
import org.koremc.entity.Other
import org.koremc.entity.EntityDefinition
import org.koremc.entity.collisionBoxes
import org.koremc.entity.jumpScale
import org.koremc.entity.jumpCharge
import org.koremc.entity.RideInput
import org.koremc.protocol.ProtocolTypes
import org.koremc.protocol.UpdateEquipPacket
import org.koremc.protocol.MovementEffectPacket
import org.koremc.protocol.UpdateTradePacket
import org.koremc.entity.EquipSlot
import org.koremc.protocol.DataItem
import org.koremc.protocol.IntItem
import org.koremc.entity.HORSE_CLASS
import org.koremc.protocol.actorLink
import org.koremc.protocol.Vec3Item
import org.koremc.entity.ridePosition
import org.koremc.entity.exitPosition
import org.koremc.entity.Rider
import org.koremc.entity.PLAYER_RIDER
import org.koremc.entity.PlayerView
import org.koremc.entity.Seen
import org.koremc.entity.itemName
import org.koremc.world.MobDoing
import org.koremc.world.MobKind
import org.koremc.world.MobNews
import org.koremc.world.NOTE_SOUND
import org.koremc.world.OMINOUS_TICKS
import org.koremc.world.PISTON_MOVE_TICKS
import org.koremc.world.PLAYER_EYE_HEIGHT
import org.koremc.world.PLAYER_HEIGHT
import org.koremc.world.PLAYER_MAX_AIR
import org.koremc.world.PLAYER_SNEAKING_HEIGHT
import org.koremc.world.PLAYER_SWIMMING_EYE_HEIGHT
import org.koremc.world.PLAYER_SWIMMING_HEIGHT
import org.koremc.world.PLAYER_FLY_SPEED
import org.koremc.world.PLAYER_VERTICAL_FLY_SPEED
import org.koremc.world.PLAYER_WALK_SPEED
import org.koremc.world.PLAYER_WIDTH
import org.koremc.world.PUNCH_PER_LEVEL
import org.koremc.world.Placer
import org.koremc.world.PlayerExperience
import org.koremc.world.Projectile
import org.koremc.world.ProjectileHit
import org.koremc.world.ProjectileKind
import org.koremc.world.REGENERATION_EXHAUSTION
import org.koremc.world.ROCKET_START
import org.koremc.world.SHEAR
import org.koremc.world.SHIELD
import org.koremc.world.SHIELD_COOLDOWN
import org.koremc.world.SHIELD_DISABLED_TICKS
import org.koremc.world.SHIELD_RAISE_TICKS
import org.koremc.world.SMASH_FALL
import org.koremc.world.SNOW_LAYER
import org.koremc.world.SOUND_VARIANT
import org.koremc.world.SPRINT_EXHAUSTION
import org.koremc.world.SPRINT_JUMP_EXHAUSTION
import org.koremc.world.STARTING_SATURATION
import org.koremc.world.STORAGE_SLOTS
import org.koremc.world.SUB_CHUNK_COUNT
import org.koremc.world.SWEET_BERRY_BUSH
import org.koremc.world.SWIM_EXHAUSTION
import org.koremc.world.SongChange
import org.koremc.world.Storage
import org.koremc.world.Surroundings
import org.koremc.world.THORNS_WEAR
import org.koremc.world.THROW_SPEED
import org.koremc.world.TIPPED_SHARE
import org.koremc.world.TRIDENT_CHARGE_TICKS
import org.koremc.world.TRIDENT_DAMAGE
import org.koremc.world.TRIDENT_SPEED
import org.koremc.world.Vec3
import org.koremc.world.Vitals
import org.koremc.world.WATER_POTION
import org.koremc.world.WELL_FED
import org.koremc.world.WRITABLE_BOOK
import org.koremc.world.WRITTEN_BOOK
import org.koremc.world.WorldEvent
import org.koremc.world.armourOf
import org.koremc.world.armourWear
import org.koremc.world.arrowDamage
import org.koremc.world.attackDamage
import org.koremc.world.beaconLevel
import org.koremc.world.bit
import org.koremc.world.biteCake
import org.koremc.world.blockPlacedBy
import org.koremc.world.blowOn
import org.koremc.world.bowForce
import org.koremc.world.breakBlock
import org.koremc.world.breakTicks
import org.koremc.world.breaksInCreative
import org.koremc.world.burstsLarge
import org.koremc.world.cauldronNudge
import org.koremc.world.centre
import org.koremc.world.chestHalves
import org.koremc.world.chunksAround
import org.koremc.world.clearBetween
import org.koremc.world.collisionAt
import org.koremc.world.corner
import org.koremc.world.critical
import org.koremc.world.critsWith
import org.koremc.world.crossbowChargeTicks
import org.koremc.world.crossbowMiddleTick
import org.koremc.world.damageAfter
import org.koremc.world.disablesShields
import org.koremc.world.dispenserKind
import org.koremc.world.douse
import org.koremc.world.drawMap
import org.koremc.world.dropExperience
import org.koremc.world.dropFromBlock
import org.koremc.world.emptyBucket
import org.koremc.world.facesFront
import org.koremc.world.facing
import org.koremc.world.fertilize
import org.koremc.world.fertilizeSeabed
import org.koremc.world.BlockBox
import org.koremc.world.fill
import org.koremc.world.fillBucket
import org.koremc.world.fillPortalFrame
import org.koremc.world.fireworkDamage
import org.koremc.world.fireworkDisplay
import org.koremc.world.fireworkFuse
import org.koremc.world.fireworkStars
import org.koremc.world.furnaceKind
import org.koremc.world.givesPower
import org.koremc.world.goesOnLectern
import org.koremc.world.enteredAlong
import org.koremc.world.grown
import org.koremc.world.harvests
import org.koremc.world.hasCandle
import org.koremc.world.hasGlowBerries
import org.koremc.world.hatchEgg
import org.koremc.world.heightMap
import org.koremc.world.ignite
import org.koremc.world.impalingDamage
import org.koremc.world.isBlockedOpen
import org.koremc.world.isCake
import org.koremc.world.isCandle
import org.koremc.world.isCauldron
import org.koremc.world.isClear
import org.koremc.world.isComposter
import org.koremc.world.isCrafter
import org.koremc.world.isFlowerPot
import org.koremc.world.isItemFrame
import org.koremc.world.isJukebox
import org.koremc.world.isLectern
import org.koremc.world.isNoteBlock
import org.koremc.world.isPlainPotion
import org.koremc.world.isSign
import org.koremc.world.isWet
import org.koremc.world.knockBookOff
import org.koremc.world.knockbackResistance
import org.koremc.world.landOn
import org.koremc.world.lecternBook
import org.koremc.world.less
import org.koremc.world.liquid
import org.koremc.world.lookAtBeacons
import org.koremc.world.lookVector
import org.koremc.world.mapId
import org.koremc.world.markSign
import org.koremc.world.movingFrom
import org.koremc.world.number
import org.koremc.world.opensOnClick
import org.koremc.world.otherHalf
import org.koremc.world.pick
import org.koremc.world.pickedItem
import org.koremc.world.pistonMotions
import org.koremc.world.place
import org.koremc.world.playNote
import org.koremc.world.potionColour
import org.koremc.world.potionEffects
import org.koremc.world.tippedEffects
import org.koremc.world.powerDamage
import org.koremc.world.pressPlates
import org.koremc.world.putCandleOn
import org.koremc.world.putOnLectern
import org.koremc.world.putOutCandle
import org.koremc.world.putOutFire
import org.koremc.world.rainingAt
import org.koremc.world.reachedByWindBurst
import org.koremc.world.restoreBlockData
import org.koremc.world.savedBlockEntitiesIn
import org.koremc.world.setBeaconPowers
import org.koremc.world.settle
import org.koremc.world.sharpnessDamage
import org.koremc.world.shieldCovers
import org.koremc.world.shieldWear
import org.koremc.world.showing
import org.koremc.world.side
import org.koremc.world.signWaxed
import org.koremc.world.smashDamage
import org.koremc.world.smashesWith
import org.koremc.world.smokeDirection
import org.koremc.world.snapsUp
import org.koremc.world.songTitleIn
import org.koremc.world.spawnAnimals
import org.koremc.world.spawnMonsters
import org.koremc.world.tickWanderingTrader
import org.koremc.world.spawnMob
import org.koremc.world.stepOn
import org.koremc.world.storage
import org.koremc.world.strike
import org.koremc.world.strikeMobs
import org.koremc.world.surroundings
import org.koremc.world.takeFromFrame
import org.koremc.world.thornsPrick
import org.koremc.world.throwVector
import org.koremc.world.tickBlocks
import org.koremc.world.tickEffectClouds
import org.koremc.world.tickItems
import org.koremc.world.tickMobs
import org.koremc.world.shouldersOff
import org.koremc.world.isHive
import org.koremc.world.useHive
import org.koremc.world.isBed
import org.koremc.world.bedHalves
import org.koremc.world.BED_REACH_SIDE
import org.koremc.world.BED_REACH_UP
import org.koremc.world.standUpSpot
import org.koremc.world.STRAW_BED
import org.koremc.world.maySleep
import org.koremc.world.monstersNear
import org.koremc.world.setOccupied
import org.koremc.world.SLEEP_YAWS
import org.koremc.world.bedDirection
import org.koremc.world.sleepersNeeded
import org.koremc.world.skipNight
import org.koremc.world.SLEEP_TICKS
import org.koremc.world.bedRespawn
import org.koremc.world.replaceable
import org.koremc.world.BedRespawn
import org.koremc.protocol.BlockPosItem
import org.koremc.protocol.LevelEventGeneric
import org.koremc.world.hiveBroken
import org.koremc.world.INSOMNIA_TICKS
import org.koremc.world.releaseSilverfish
import org.koremc.world.golemBuilt
import org.koremc.world.mobHitsMob
import org.koremc.world.mobSpearsMob
import org.koremc.entity.KineticCharge
import org.koremc.entity.KineticOutcome
import org.koremc.entity.KineticWeapon
import org.koremc.entity.lookOf
import org.koremc.entity.segmentEnters
import org.koremc.entity.speedAlong
import org.koremc.world.tickOrbs
import org.koremc.world.tickProjectiles
import org.koremc.world.tickRandomly
import org.koremc.world.tickSky
import org.koremc.world.toggleCrafterSlot
import org.koremc.world.tuneNote
import org.koremc.world.turnPage
import org.koremc.world.twinkles
import org.koremc.world.updatePower
import org.koremc.world.usable
import org.koremc.world.use
import org.koremc.world.useCauldron
import org.koremc.world.useComposter
import org.koremc.world.useFrame
import org.koremc.world.useJukebox
import org.koremc.world.useCampfire
import org.koremc.protocol.NbtItem
import org.koremc.world.BlockParticle
import org.koremc.world.trialSpawnerShown
import org.koremc.world.setTrialSpawnerMob
import org.koremc.world.tickOminousItems
import org.koremc.world.tickTrialSpawners
import org.koremc.world.TrialPlayer
import org.koremc.world.TrialsDid
import org.koremc.world.TRIAL_SPAWNER
import org.koremc.world.tickVaults
import org.koremc.world.useVault
import org.koremc.world.VaultPlayer
import org.koremc.world.VaultsDid
import org.koremc.world.VAULT
import org.koremc.world.isBrushable
import org.koremc.world.brush
import org.koremc.world.BRUSH
import org.koremc.world.setFire
import org.koremc.world.useAnchor
import org.koremc.world.AnchorUse
import org.koremc.world.RESPAWN_ANCHOR
import org.koremc.world.shattersPot
import org.koremc.world.useBookshelf
import org.koremc.world.useDecoratedPot
import org.koremc.world.BOOKSHELF_BOOKS
import org.koremc.world.CHISELED_BOOKSHELF
import org.koremc.world.DECORATED_POT
import org.koremc.world.cookOnCampfires
import org.koremc.world.isCampfire
import org.koremc.world.usePot
import org.koremc.world.useToolOn
import org.koremc.world.wearFromBreaking
import org.koremc.world.wearFromHitting
import org.koremc.world.wholeExperience
import org.koremc.world.windBurstLift
import org.koremc.world.windBurstPush
import org.koremc.world.withBlockData
import org.koremc.world.withStrength
import org.koremc.world.woolOf
import org.koremc.world.writeSign
import org.slf4j.LoggerFactory
import java.security.interfaces.ECPublicKey
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.koremc.command.OBJECTIVE_NAMES
import org.koremc.command.TAG_NAMES
import org.koremc.plugin.BossBar
import org.koremc.plugin.ScreenText
import org.koremc.plugin.Sidebar
import org.koremc.plugin.TitleTimes
import org.koremc.protocol.BossEventPacket
import org.koremc.protocol.ProtocolEnums
import org.koremc.protocol.RemoveObjectivePacket
import org.koremc.protocol.ScoreEntry
import org.koremc.protocol.SetDisplayObjectivePacket
import org.koremc.protocol.SetHud
import org.koremc.protocol.SetScore
import org.koremc.protocol.SetTitle
import org.koremc.protocol.ToastRequestPacket
import org.koremc.protocol.UpdateSoftEnumPacket
import org.koremc.world.stackOf
import org.koremc.world.ArmourTaker
import org.koremc.world.tickBells
import org.koremc.world.ringBell
import org.koremc.world.BELL_BLOCK
import org.koremc.world.DisplaySlot
import org.koremc.world.Objective
import org.koremc.world.Participant
import org.koremc.world.Scoreboard
import org.koremc.world.ScoreboardListener

private val log = LoggerFactory.getLogger(Session::class.java)

/** Every batch in and out, by packet. The console leaves it out, and each run's log file has it all. */
private val packetLog = LoggerFactory.getLogger(PACKET_LOG)

/** Batches this size or larger are compressed. Small ones cost more to compress than they save. */
/** The bed's messages, of which one shows also as a respawn finds the bed gone. */
/** How long a client has to say it closed a virtual container's screen the server asked it to, before another can open anyway. */
private const val VIRTUAL_CLOSE_WAIT = 40

/** What a form's JSON has in it for a button's image from the web. */
private const val WEB_IMAGE = "\"type\":\"url\""

/** The ticks after a form with an image from the web is shown at which the player's attributes go again, so the client fetches it. */
private val FORM_IMAGE_NUDGES = listOf(2, 10, 20)

private const val BED_NOT_VALID = "tile.bed.notValid"
private const val ANCHOR_NOT_VALID = "tile.respawn_anchor.notValid"

/** How far over a block's top feet can be and still stand on it, as BDS rounds them for a respawn anchor's spawn. */
private const val STAND_SLACK = 0.01f

/** How long a change of dimension waits for the client's ack before taking its movement again, as Basalt waits. */
private const val DIMENSION_CHANGE_TICKS = 200

/** How far around the player, in chunks, the client is sent the dimension between worlds, as Basalt sends it. */
private const val HOP_RADIUS = 2

/** Kore's own, in a player's save: the world they were saved in, which their position is in. */
private const val SAVED_WORLD = "KoreWorld"

/** How long a dead player who respawned waits for the client to say so before going across to the dimension they respawn in. */
private const val RESPAWN_ACROSS_TICKS = 20

/** Standing in a portal keeps the cooldown one below this; outside it runs down a tick at a time. */
private const val PORTAL_STANDING_COOLDOWN = 10

/** The cooldown a trip through a nether portal leaves. */
private const val PORTAL_TRAVEL_COOLDOWN = 300

/** How long a survival or adventure player stands in a nether portal before it takes them, and how fast that time falls once out. */
private const val SURVIVAL_PORTAL_TIME = 80
private const val PORTAL_TIME_DECAY = 4

/** How high above a bed's head block a sleeper's eyes lie, and the size of a sleeper's box. */
private const val BED_HEIGHT = 0.90625f
private const val SLEEP_SIZE = 0.2f

/** A player's flags' sleep bit. */
private const val PLAYER_FLAG_SLEEP: Byte = 0x2

/** How far over the spot beside the bed a sleeper is stood up. */
private const val STAND_LIFT = 0.1f

/** What a still guardian's spikes do to whoever hits it. */
private const val GUARDIAN_SPIKES = 2f

/** An elder guardian's curse: Mining Fatigue III for 6000 ticks, kept if 1200 are left, over 50 blocks, with its actor event. */
private const val CURSE_LEVEL = 2
private const val CURSE_TICKS = 6000
private const val CURSE_KEPT = 1200
private const val ELDER_CURSE_REACH = 50f
private const val ELDER_CURSE_EVENT = 35

/** The name tag, and the component that lets a mob take its own kind's spawn egg for a baby. */
private const val NAME_TAG = "minecraft:name_tag"
private const val SPAWN_EGG_INTERACTION = "minecraft:spawn_egg_interaction"

private const val COMPRESSION_THRESHOLD = 256

/** How long the game's tick is. */
private const val TICK_MILLIS = 50L

/** How many of the client's reports of where the player is to log after a piston moves them, to see how far it took them. */
private const val PISTON_WATCH = 10

/** How long an item a player throws waits, long enough for it to clear them: two seconds. */
private const val THROWN_PICKUP_DELAY = 40

/** How fast a thrown item leaves the player's hand, in blocks a tick, and the lift it gets. */
private const val DROP_SPEED = 0.3

/** A glide's fall, falling slower than [DIVE_SPEED] a tick, and the speed a gliding player falls past it at. */
private const val GLIDE_FALL = 1f
private const val DIVE_SPEED = -0.5f

/** A crash into a wall hurts by the speed across it cost, times this, less the second. */
private const val CRASH_DAMAGE = 10f
private const val CRASH_FREE = 3f

/** The movement effect of a firework rocket's boost to a glide. */
private const val GLIDE_BOOST = 0

/** What a player the movement checks kick is told. */
private const val MOVED_TOO_FAR = "Kicked for moving in ways the game doesn't allow"

/**
 * How far either way of the player's feet, and how far under and over
 * them, a block's top holds them up, for a jump: their half width and as
 * much again, and more than a step behind the client, either way.
 */
private const val GROUND_SIDE = 0.6f
private const val GROUND_BELOW = 0.6f
private const val GROUND_ABOVE = 0.1f

/** How near a boat, a cart or a mob a player's feet are to be standing on it, across, and twice that up or down. */
private const val ENTITY_FOOTING = 2f

/** What holds a player up, or slows them, besides what they climb: they may jump in it. */
private val HOLDS_UP = setOf("minecraft:web", "minecraft:powder_snow", "minecraft:honey_block", "minecraft:slime")
private const val DROP_LIFT = 0.1f

/** How high above where an item lies the client puts it, an eighth of a block. */
private const val ITEM_NETWORK_OFFSET = 0.125f

/** How high above where a falling block's bottom is the client puts it, about half its height, as it draws the block around that point. */
private const val FALLING_BLOCK_NETWORK_OFFSET = 0.49f

/** What snow that falls where it can't land drops. */
private const val SNOWBALL = "minecraft:snowball"

/** What a snowball does to a blaze. */
private const val SNOWBALL_BLAZE_DAMAGE = 3f

/** How far under a player's feet the block they land on is looked for: a little, so that farmland, a little short of a block, counts. */
private const val LANDING_DEPTH = 0.2f

/** What players climb, and so don't fall on: ladders, vines and scaffolding. */
private val CLIMBABLE = setOf(
    "minecraft:ladder", "minecraft:vine", "minecraft:scaffolding", "minecraft:cave_vines", "minecraft:cave_vines_body_with_berries",
    "minecraft:cave_vines_head_with_berries", "minecraft:twisting_vines", "minecraft:weeping_vines",
)

/** How long after knocking an item out of a frame a break of that frame is the same hit, reported again, in milliseconds. */
private const val KNOCK_OUT_MILLIS = 250L

/** What the client says swung a player's arm as they used something on a block. */
private const val INTERACT_SWING = "interact"
private const val ATTACK_SWING = "attack"

/** The box an ominous trial spawner's hanging item has, as BDS gives it. */
private const val OMINOUS_ITEM_WIDTH = 0.6f
private const val OMINOUS_ITEM_HEIGHT = 1.8f

/** How often the brush's sound plays, at most, for one player brushing. */
private const val BRUSH_SOUND_TICKS = 8

/** The game's message for what a jukebox has just started playing, which the song's title fills in. */
private const val NOW_PLAYING = "record.nowPlaying"

/** How loud a jukebox's song plays: four times as far as a sound at full volume carries. */
private const val JUKEBOX_VOLUME = 4f

/** Where the weather happens, which is everywhere: the client takes no notice of the point. */
private val ORIGIN = Vec3(0f, 0f, 0f)

/** How hard rain and thunder come down, of 65535. */
private const val FULL_WEATHER = 65535

// The sounds of lightning striking: its thunder, by the bolt, and its blast.
private const val THUNDER = "thunder"
private const val EXPLODE = "explode"

/** How often players hear what the time is, in ticks, to keep their clocks in step. */
private const val TIME_SYNC_TICKS = 20

/** How the names of armour end, by the armour slot each piece goes in, from the head down. */
private val ARMOUR_PIECES = listOf("_helmet", "_chestplate", "_leggings", "_boots")

private const val ELYTRA = "minecraft:elytra"

/** The armour slot an elytra is worn in, the chest's, and the gliding ticks it wears a use in. */
private const val ELYTRA_SLOT = 1
private const val ELYTRA_WEAR_TICKS = 20

/**
 * What [home] has of each kind, for plugins' `BiomeTypes`, `BlockTypes` and
 * the rest, each by its identifier, with `minecraft:`.
 */
internal fun pluginTypesOf(home: GameData) = PluginTypes(
    biomes = home.definitions.filterIsInstance<BiomeDefinitionList>().firstOrNull()?.biomes.orEmpty().associate { (if (':' in it.name) it.name else "minecraft:${it.name}") to it.tags },
    blocks = home.world.blocks.states.map { it.name }.distinct().sorted(),
    items = home.items.names.sorted(),
    // What /summon makes, and players.
    entities = (MobKind.entries.map { it.commandName } + "minecraft:player").distinct().sorted(),
    effects = EFFECT_KINDS.map { "minecraft:${it.name}" },
    enchantments = home.enchantments.all.associate { "minecraft:${it.name}" to it.maxLevel },
    dimensions = Dimension.entries.map { "minecraft:${it.title}" },
)

/** Where a player's save keeps the most health a plugin let them have, without Health Boost, if it isn't 20. */
private const val BASE_MAX_HEALTH = "KoreMaxHealth"

/** Where a player's save keeps what plugins keep on them. */
private const val DYNAMIC_PROPERTIES_SAVED = "KoreDynamicProperties"

/** The most health a plugin can let a player have, or give them absorption, in half hearts. */
const val MOST_MAX_HEALTH = 1024f

/** The armour slot the item called [name] is worn in, or null for something that isn't worn. */
private fun armourSlotFor(name: String): Int? = if (name == ELYTRA) ELYTRA_SLOT else ARMOUR_PIECES.indexOfFirst(name::endsWith).takeIf { it >= 0 }

/** A player eating: the item, from the hotbar [slot] they hold, or their [offhand], and the client's tick they started on. */
private class Eating(val slot: Int, val item: String, val since: Long, val offhand: Boolean = false)

/** Buckets: empty, and full of each liquid. */
private const val BUCKET = "minecraft:bucket"
private val BUCKET_LIQUIDS = mapOf("minecraft:water_bucket" to Liquid.WATER, "minecraft:lava_bucket" to Liquid.LAVA)
private val LIQUID_BUCKETS = BUCKET_LIQUIDS.entries.associate { (bucket, liquid) -> liquid to bucket }
private val BUCKETS = BUCKET_LIQUIDS.keys + BUCKET

/** How far players reach to pick items up: a block either way of the item, and half a block up and down. */
private const val PICKUP_REACH = 1f
private const val PICKUP_REACH_UP = 0.5f

/** An item entity's half width and height. */
private const val ITEM_HALF_WIDTH = 0.125f
private const val ITEM_HEIGHT = 0.25f

/** The smallest view distance Kore settles on, whatever the client asks for. */
private const val MIN_CHUNK_RADIUS = 2

/** Chunks per batch, so the client can start building terrain before the last of them arrives. */
private const val CHUNKS_PER_BATCH = 16

/** No real world reaches this far out, and it keeps block and chunk coordinates well inside an Int. */
private const val MAX_COORDINATE = 30_000_000f

/**
 * How many chunks a player can stray from the centre of their view before
 * it follows them. Players often step back and forth over a chunk border;
 * if the view followed every step, each one would resend the same row of
 * chunks. Strays of less than this send nothing.
 */
private const val RECENTRE_DISTANCE = 2

/** An empty slot, as the game saves one in a list of slots that keeps their order. */
private val EMPTY_SLOT = NbtMap.builder().putString("Name", "").putByte("Count", 0).putShort("Damage", 0).putByte("WasPickedUp", 0).build()

/** How often the world saves by itself, in ticks: every minute. */
private const val AUTOSAVE_TICKS = 60 * 20L

/** The window and container type of a player's own inventory. */
private const val INVENTORY_WINDOW = 0
private const val INVENTORY_CONTAINER = 0xFF

/** The window a client closes when chat opens over a container. It gets no reply. */
private const val CHAT_WINDOW = 0xFF

/** The window of a screen with none of its own, like a lectern's book, which the client closes as [CHAT_WINDOW]. */
private const val NO_WINDOW = -1

/** The highest window ID a container gets, after which they start from 1 again. */
private const val LAST_WINDOW = 99

/** The workstations players open, by block, with the screen the client shows for each. */
private val WORKSTATIONS = mapOf(
    "crafting_table" to (Workstation.CRAFTING_TABLE to ContainerType.WORKBENCH),
    "stonecutter_block" to (Workstation.STONECUTTER to ContainerType.STONECUTTER),
    "smithing_table" to (Workstation.SMITHING_TABLE to ContainerType.SMITHING_TABLE),
    "anvil" to (Workstation.ANVIL to ContainerType.ANVIL),
    "chipped_anvil" to (Workstation.ANVIL to ContainerType.ANVIL),
    "damaged_anvil" to (Workstation.ANVIL to ContainerType.ANVIL),
    "grindstone" to (Workstation.GRINDSTONE to ContainerType.GRINDSTONE),
    "loom" to (Workstation.LOOM to ContainerType.LOOM),
    "enchanting_table" to (Workstation.ENCHANTING_TABLE to ContainerType.ENCHANTMENT),
    "beacon" to (Workstation.BEACON to ContainerType.BEACON),
    "cartography_table" to (Workstation.CARTOGRAPHY_TABLE to ContainerType.CARTOGRAPHY),
).mapKeys { "minecraft:${it.key}" }

/** What an anvil wears into each time it does, until a damaged one breaks. */
private val WORN_ANVILS = mapOf("minecraft:anvil" to "minecraft:chipped_anvil", "minecraft:chipped_anvil" to "minecraft:damaged_anvil")

/** The chance an anvil wears each time a player outside creative uses it. */
private const val ANVIL_WEAR_CHANCE = 0.12f

private const val BOOKSHELF = "minecraft:bookshelf"

/** How long a player waits after picking up an experience orb before they can pick up another, in ticks. */
private const val ORB_PICKUP_DELAY = 2

/** The sound of a player reaching a level that's a multiple of five. */
private const val LEVEL_UP = "levelup"

/** The sound of a brewing stand finishing a brew. */
private const val BREWED = "potion.brewed"

/** The sound of an item burning in lava, and of the fire on a player going out in water or rain. */
private const val FIZZ = "fizz"

/** The sound of a beacon taking the powers a player paid for. */
private const val BEACON_POWER = "beacon.power"

/** The pitch of a dispenser's click as it fires, and with nothing to fire, in thousandths. */
private const val CLICK_PITCH = 1000
private const val CLICK_FAIL_PITCH = 1200

/**
 * How far players reach to build and break, from their eyes to the
 * block's middle, in and out of creative. These are a little beyond the
 * game's own reach, so a client at its limit isn't turned down.
 */
private const val SURVIVAL_REACH = 8f

/** How far a player may be from a boat to use, hit or look into it, as BDS lets them. */
private const val BOAT_REACH = 12f

/** How far a player may be from a minecart to use, hit or look into it, as BDS lets them. */
private const val CART_REACH = 12f
private const val CREATIVE_REACH = 14f

/** How far cracks have to spread for a block to break, in the units `LevelEvent` counts their pace in. */
private const val CRACKED = 65535

/**
 * How near to where a teleport put a player the client has to say they
 * are, if it doesn't say it moved them there, for Kore to believe it.
 */
private const val TELEPORT_SLACK = 4f

/** How far from a player's eyes the sounds they make can be, a little beyond what they reach. */
private const val SOUND_REACH = 16f

/** How long after a player's loading screen closes everyone hears they joined, in ticks. */
private const val JOIN_MESSAGE_DELAY = 10

/** The messages, in each client's own language, that a player joined or left: yellow, with their name filled in. */
private const val JOINED = "\u00a7e%multiplayer.player.joined"
private const val LEFT = "\u00a7e%multiplayer.player.left"

/** How far from a player's eyes they can hit another, in blocks, and further in creative, as the client reaches. */
private const val ATTACK_REACH = 8f
private const val CREATIVE_ATTACK_REACH = 14f

/**
 * How far a swing reaches a projectile it passes through, as the client
 * reaches, 3 blocks and 5 in creative, and a little over; how much round
 * its box it's drawn; and how near one must be to log a miss of it.
 */
private const val SWING_REACH = 3.5f
private const val CREATIVE_SWING_REACH = 5.5f
private const val SWING_SLACK = 0.5f
private const val SWING_LOGGED = 8f

/** The sounds of a hit that hurts, a critical one, and one that doesn't, as a player makes them. */
private const val ATTACK_STRONG = "attack.strong"
private const val ATTACK_CRITICAL = "attack.critical"
private const val ATTACK_NO_DAMAGE = "attack.nodamage"
private const val PLAYER_ENTITY = "minecraft:player"

/** How far under a player's eyes and ahead of them something they throw leaves their hand, where its sound comes from. */
private const val THROW_SOUND_DROP = 0.2f
private const val THROW_SOUND_AHEAD = 0.15

/** A bow, and a crossbow, and what they shoot, as the game names them, and where a loaded crossbow's NBT keeps what it's loaded with. */
private const val BOW = "minecraft:bow"
private const val CROSSBOW = "minecraft:crossbow"
private const val TRIDENT = "minecraft:trident"
private const val ARROW = "minecraft:arrow"
private const val CHARGED_ITEM = "chargedItem"

/** How much sooner than it should be loaded a crossbow's client's word that it is is taken, in ticks. */
private const val CROSSBOW_CHARGE_SLACK = 3

/** The message for a player who died, as `/kill` kills them. */
private const val DIED = "death.attack.generic"

/** A Totem of Undying, and what it gives the player it saves, for how many ticks, as Bedrock has it. */
private const val TOTEM = "minecraft:totem_of_undying"
private val TOTEM_EFFECTS = listOf(
    EffectLevel(Effect.REGENERATION, 1) to 45 * 20,
    EffectLevel(Effect.FIRE_RESISTANCE) to 40 * 20,
    EffectLevel(Effect.ABSORPTION, 1) to 5 * 20,
)

/** Which way a player faces as they join and respawn: south, toward positive z, looking straight ahead. */
private const val SPAWN_YAW = 0f
private const val SPAWN_PITCH = 0f

/** The game's names for a player's health and hunger, as attributes. */
private const val HEALTH = "minecraft:health"
private const val ABSORPTION = "minecraft:absorption"
private const val FOOD = "minecraft:player.hunger"
private const val SATURATION = "minecraft:player.saturation"
private const val EXHAUSTION = "minecraft:player.exhaustion"

/** The most exhaustion the client shows, at which a point of saturation or food goes. */
private const val SHOWN_MAX_EXHAUSTION = 5f

/** The furthest a player moves in a tick that tires them: anything further is a teleport. */
private const val MAX_TIRING_STEP = 4f

/** How long a player lies dead before others stop seeing them, in ticks: long enough to fall over. */
private const val DEAD_BODY_TICKS = 22

/** How far below their eyes a player drops what they had as they die, and how far out it flies, at most, and how long before anyone can pick it up. */
private const val DEATH_DROP_BELOW_EYES = 0.3f
private const val DEATH_DROP_SPREAD = 0.5f
private const val DEATH_PICKUP_DELAY = 40

/** How much of their experience a player drops as they die: so much a level, up to a limit. */
private const val DEATH_EXPERIENCE_PER_LEVEL = 7
private const val MAX_DEATH_EXPERIENCE = 100

/** How far below the world the void starts hurting players, and how much it hurts them a time. */
private const val VOID_DEPTH = 17
private const val VOID_DAMAGE = 4f

/** How much lava hurts a player a time, and how long it and fire set them burning for, in ticks, which hurts them once a second. */
private const val LAVA_DAMAGE = 4f
private const val LAVA_BURNS = 15 * 20
private const val FIRE_BURNS = 8 * 20
private const val BURN_INTERVAL = 20

/** How far a player falls before it hurts them, and how much less a fall onto hay or honey, or a bed, hurts. */
private const val SAFE_FALL = 3f
private const val FALL_SLACK = 0.01f
private const val SOFT_LANDING = 0.2f
private const val BED_LANDING = 0.5f

/** How much drowning hurts a player once their breath runs out, how many ticks apart, and how much breath they get back a tick above water. */
private const val DROWNING_DAMAGE = 2f
private const val DROWNING_INTERVAL = 20
private const val BREATH_REGAINED = 4

/** How often, in ticks, a player heals by themselves while well fed, and in peace. */
private const val REGENERATION_INTERVAL = 80
private const val PEACEFUL_REGENERATION_INTERVAL = 20

/** How often, in ticks, a player's food bar fills again by a point, in peace. */
private const val PEACEFUL_FEEDING_INTERVAL = 10

/** How far starving takes a player's health down at each difficulty but hard, where it kills them. */
private val STARVES_DOWN_TO = mapOf(Difficulty.PEACEFUL to MAX_HEALTH, Difficulty.EASY to 10f, Difficulty.NORMAL to 1f)

/** How far up the item's network ID goes in the data of the event of a player eating it. */
private const val EATING_ITEM_SHIFT = 16

/** How many ticks short of the time a food takes to eat the client may finish, as its ticks and the server's drift apart. */
private const val EATING_SLACK = 2

private const val TICKS_PER_SECOND = 20

/** The sounds of a player finishing what they eat, and of chorus fruit teleporting them. */
private const val BURP = "burp"
private const val TELEPORT_SOUND = "teleport"

/** How far chorus fruit teleports a player at most, each way, and how many places it tries. */
private const val CHORUS_RANGE = 8
private const val CHORUS_TRIES = 16

/** How often, in ticks, Regeneration heals, poison hurts and wither hurts at level I, twice as often a level up. */
private const val REGENERATION_EVERY = 50
private const val POISON_EVERY = 25
private const val WITHER_EVERY = 40

/** How much Instant Health heals and Instant Damage hurts at level I, twice as much a level up. */
private const val INSTANT_HEALTH = 4f
private const val INSTANT_DAMAGE = 6f

/** How much more health Health Boost gives, and Absorption gives on top of it, a level. */
private const val BOOST_PER_LEVEL = 4f

/** How many times an effect's strength doubles at most, level on level, before it's more than a number holds. */
private const val MAX_DOUBLINGS = 24

/** How hard lightning hurts the players it strikes near, and how near, across. */
private const val LIGHTNING_DAMAGE = 5f
private const val LIGHTNING_REACH = 3f

/** How little a player must move across to be pricked by a berry bush they're in. */
private const val BERRY_PRICK_MOVE = 0.003f

/** How much shorter each level of Fire Protection makes a player burn, in hundredths. */
private const val FIRE_PROTECTION_SHARE = 15

/** The armour slots of a player's head and feet. */
/** What a player milks a cow with, and what they get, and shears a sheep with. */
private const val MILK_BUCKET = "minecraft:milk_bucket"
private const val SHEARS = "minecraft:shears"

/** The sound of a mob eating what it's fed. */
private const val EAT = "eat"

/** The container type of a mount's window, and how far off its mob may be before it shuts. */
private const val HORSE_CONTAINER = "horse"
private const val MOUNT_WINDOW_REACH = 8f

/**
 * A mob's inventory, a horse's saddle and armour, as a window shows it:
 * each slot is what the mob carries, with an ID for the client, and what
 * the player puts in or takes out goes straight to the mob, running its
 * equip events.
 */
private class MobSlots(private val mob: Mob, size: Int, private val newId: () -> Int) : Container(size) {
    private val shown = arrayOfNulls<SlotStack>(size)

    override fun get(slot: Int): SlotStack? {
        val now = mob.inventory.getOrNull(slot)
        if (shown[slot]?.stack != now) shown[slot] = now?.let { SlotStack(it, newId()) }
        return shown[slot]
    }

    override fun set(slot: Int, stack: SlotStack?) {
        shown[slot] = stack
        mob.putInSlot(slot, stack?.stack)
    }
}

/** What `UpdateEquip` tells a client of a mount's equip [slots]: each slot's number, what it takes, and what it shows empty. */
private fun equipData(slots: List<EquipSlot>): NbtMap {
    fun descriptor(name: String) = NbtMap.builder().putString("Name", name).putShort("Aux", Short.MAX_VALUE).build()
    val entries = slots.map { slot ->
        NbtMap.builder().putInt("slotNumber", slot.slot)
            .putList("acceptedItems", NbtType.COMPOUND, slot.accepted.map { NbtMap.builder().putCompound("slotItem", descriptor(it)).build() })
            .apply { slot.item?.let { putCompound("item", descriptor(it)) } }
            .build()
    }
    return NbtMap.builder().putList("slots", NbtType.COMPOUND, entries).build()
}

/** A trader's haggling as its window opens, and at each trade. */
private const val TRADE_OPEN = "haggle"
private const val TRADE_YES = "haggle.yes"

/** How far over a trader's feet the experience a trade gives comes out. */
private const val TRADE_ORB_RISE = 0.5f

/** The sounds of getting on a mob, and of a boost item speeding it up, as mobs make them. */
private const val MOUNT = "mount"
private const val BOOST = "boost"

/** The pop of items given to a player by command. */
private const val GIVEN_POP = "pop"

/** The sound of a map made from an empty one. */
private const val MAP_MADE = "ui.cartography_table.take_result"

private const val HEAD_SLOT = 0

/** How far under the eyes a helmet put on sounds. */
private const val HELMET_SOUND_DROP = 0.1f

/** The sound of a piece of armour, named [name], put on: its material's, or generic. */
internal fun armourEquipSound(name: String): String {
    if (name == "minecraft:elytra") return LevelSoundEvent.ARMOR_EQUIP_ELYTRA
    val piece = name.removePrefix("minecraft:")
    val material = listOf("_helmet", "_chestplate", "_leggings", "_boots").firstOrNull { piece.endsWith(it) }?.let { piece.removeSuffix(it) }
    return when (material) {
        "leather" -> LevelSoundEvent.ARMOR_EQUIP_LEATHER
        "chainmail" -> LevelSoundEvent.ARMOR_EQUIP_CHAIN
        "iron" -> LevelSoundEvent.ARMOR_EQUIP_IRON
        "golden" -> LevelSoundEvent.ARMOR_EQUIP_GOLD
        "diamond" -> LevelSoundEvent.ARMOR_EQUIP_DIAMOND
        "netherite" -> LevelSoundEvent.ARMOR_EQUIP_NETHERITE
        "copper" -> LevelSoundEvent.ARMOR_EQUIP_COPPER
        else -> LevelSoundEvent.ARMOR_EQUIP_GENERIC
    }
}
private const val FEET_SLOT = 3

/** What a player turned away from a full server is told, in their own language. */
private const val SERVER_FULL = "disconnectionScreen.serverFull"

/** A plugin's boss bar is one smooth bar, the progress overlay: the notched ones aren't Script API's or needed yet. */
private const val BAR_OVERLAY = 0

/** Plugins' sidebars' objective, which only its player is sent, in the sidebar, with the only criteria Bedrock has. */
private const val SIDEBAR = "kore_sidebar"

/** How an objective's scores run where it's shown: lowest, or highest, first. */
private const val SORT_ASCENDING = 0
private const val SORT_DESCENDING = 1

/** Where sidebars' lines' scoreboard IDs count up from. */
private const val FIRST_LINE_ID = 1L shl 40
private const val SIDEBAR_SLOT = "sidebar"
private const val DUMMY_CRITERIA = "dummy"

/** Colour codes, which draw nothing at the end of a line. */
private const val HIDDEN_CODES = "0123456789abcdef"

/** What plugins' boss bars' entities are: a mob the client has, with no sounds of its own while it stands still. */
private const val BAR_ENTITY = "minecraft:creeper"

/** A boss bar's entity's health, full and least: its bar's progress, out of 100. */
private const val BAR_MOST = 100f
private const val BAR_LEAST = 0.001f

/** How far under the bottom of the world a boss bar's entity is kept, out of sight, and how far the player goes before it follows. */
private const val BAR_DEPTH = 10
private const val BAR_FOLLOW = 8f
/** The device a player plays on, when their client doesn't say. */
private const val UNKNOWN_PLATFORM = -1

/** The flags a player always has: they breathe, fall, collide and climb. */
private val PLAYER_FLAGS = setOf(ActorFlag.BREATHING, ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.CAN_CLIMB)

/**
 * One player's protocol session. It owns the batch codec, so it decides
 * when compression switches on, and walks the login sequence one packet
 * at a time:
 *
 * 1. `RequestNetworkSettings` names the client's protocol. One Kore doesn't
 *    speak gets a failed `PlayStatus`; one it does gets `NetworkSettings`,
 *    after which every batch is compressed, and every packet is as the
 *    client's version lays it out.
 * 2. `Login` carries the client's identity and client data, which must
 *    authenticate. A login that doesn't gets a `Disconnect`. One that does
 *    gets `PlayStatus(LOGIN_SUCCESS)` straight away: NetherNet has no
 *    encryption handshake, since DTLS already covers it.
 * 3. Resource packs. Kore offers none, the client answers that it has them
 *    all, Kore sends the (vanilla) pack stack, and the client confirms it
 *    has applied it.
 * 4. `StartGame` sets up the world. The jigsaw structure data and voxel
 *    shapes go just before it, as the client insists, and the game's
 *    definitions just after:
 *    the `ItemRegistry`, with every item and the runtime ID it travels by,
 *    then the biomes and the creative inventory.
 * 5. The client asks how far it can see. Kore settles on a chunk radius,
 *    sends every chunk within it, nearest first, then
 *    `PlayStatus(PLAYER_SPAWN)`.
 * 6. Once its player is in the world, the client sends
 *    `SetLocalPlayerAsInitialised`, and the player is in the game. Kore
 *    tells the client about its player: that it breathes and falls, its
 *    attributes, and what its game mode lets it do.
 *
 * From then on, `PlayerAuthInput` reports where the client predicts its
 * player is, every tick. Kore takes its word for it, as Mojang's movement
 * guide allows a server without physics to, and moves the player's view
 * with them once they stray from its centre, sending the chunks that come
 * into it. Its flags say when the player sprints and sneaks, which Kore
 * mirrors in the player's actor data.
 *
 * Players build and break as the client predicts, which Kore checks and
 * then shows to everyone who has the chunk. Placing comes as an inventory
 * transaction using the held item on a block. Breaking comes as one riding
 * in `PlayerAuthInput`, or in creative as a `PlayerAction`. Clicking a
 * lever, button, door, trapdoor or fence gate uses it instead of placing
 * against it, unless the player sneaks with something in hand.
 *
 * A survival player's input also carries the steps of breaking a block:
 * starting, a crack every tick, and stopping. Kore shows everyone with the
 * chunk the cracks spreading at the pace the block breaks at, and checks a
 * reported break didn't come too soon after the player started on it. The
 * sounds of the block being hit come from the client, for everyone around
 * to hear, the player too.
 *
 * Players see each other. Each tick, the client hears who's on the player
 * list, with their skins, and sees the players in the chunks it has appear,
 * move, sneak, change what they hold and go. Their arm swings reach it as
 * they come in. Their chat reaches it too, as do players joining and
 * leaving.
 *
 * Players open chests, barrels, shulker boxes and ender chests, and
 * crafting tables, and craft. Everyone looking into the same chest sees
 * the items others move in and out of it, and its lid stays open until the
 * last of them closes it. They open furnaces and brewing stands, and watch
 * them work, and the workstations: stonecutters, smithing tables, anvils,
 * grindstones, looms, enchanting tables and cartography tables. They pick
 * up the experience orbs that fly to them, and spend levels at anvils and
 * enchanting tables. They pay beacons for powers, which beacons give them
 * as effects, and draw maps of the world as they hold them.
 *
 * Players run commands from the chat, as themselves. Each has their own
 * game mode, which starts as the world's and commands can change, and is
 * an operator or not, which sets the commands they may run.
 *
 * Runs on the UDP event loop, with the connection callbacks that drive it.
 */
class Session(
    private val config: ServerConfig,
    /** The world and the game's definitions, shared by every session: the game as the dimension the player is in has it. */
    private var game: GameData,
    private val networkId: String,
    /** The player's entity ID, unique across the server. */
    override val entityId: Long,
    /** The key the client proved when it connected, which its login must match. */
    private val offerKey: ECPublicKey?,
    private val authenticator: LoginAuthenticator,
    /** Every player's session, this one included, for showing them what this player changes in the world, those in the same dimension. */
    private val everyone: () -> Collection<Session>,
    /** Runs a task a number of ticks from now, on the same thread as the sessions, like telling everyone a player joined. */
    private val schedule: (ticks: Int, task: () -> Unit) -> Unit,
    /** The commands players run, which the whole server shares. */
    private val commands: Commands = Commands(config, game, everyone),
    /** What plugins hear of what the player does, which may stop some of it. */
    private val events: ServerEvents = ServerEvents.NONE,
    private val send: (ByteArray) -> Unit,
) : CommandSource, Selectable, PluginPlayer {
    private enum class State { AWAITING_NETWORK_SETTINGS_REQUEST, AWAITING_LOGIN, AWAITING_JOIN, NEGOTIATING_RESOURCE_PACKS, LOADING_WORLD, SPAWNING, IN_GAME, CLOSED }

    private val batches = BatchCodec()

    /** The version of the game the client is on, which its packets are laid out as, both ways. */
    private var gameVersion = GameVersion.OLDEST
    /** The world of the dimension the player is in. */
    internal val world: FlatWorld get() = game.world

    /** Everyone in the same dimension as the player, the player too. */
    private fun viewers() = everyone().filter { it.world === world }
    internal val inventory = PlayerInventory(world::newStackId)

    /** The player's experience: their level, and how far into the next. */
    private var experience = PlayerExperience()

    /** Picks what enchanting tables offer the player, until they next enchant something. */
    private var enchantmentSeed = Random.nextInt()

    /** The crafts at workstations the requests just handled made, to carry out once they're answered. */
    private val crafts = mutableListOf<Crafted>()

    private val stackRequests = StackRequestHandler(
        inventory, game.creative, creativeMode = { gameMode == GameMode.CREATIVE }, onDrop = ::throwItem, recipes = game.recipes,
        enchantments = game.enchantments,
        crafter = object : Crafter {
            override val experienceLevel get() = experience.level

            override fun enchantingOffers(stack: ItemStack) = this@Session.enchantingOffers(stack)

            override fun beaconGives(primary: Int, secondary: Int): Boolean {
                val beacon = window?.pos?.takeIf { inventory.workstation == Workstation.BEACON } ?: return false
                return org.koremc.world.beaconGives(world.beaconLevel(beacon), primary, secondary)
            }

            override fun cartograph(input: ItemStack?, additional: ItemStack?, name: String?): Cartographed? {
                val copy = lockedCopy?.takeIf { (mapId, _) -> mapId == input?.mapId || mapId == additional?.mapId }?.second
                return org.koremc.world.cartograph(input, additional, name, world.maps, copy)
            }

            override fun tradeOffer(netId: Int): Pair<Int, org.koremc.world.Offer>? {
                val trader = trader() ?: return null
                val priced = pricedOffers(trader) ?: return null
                return priced.list.withIndex().find { it.value.netId == netId }?.let { it.index to it.value }
            }

            override val tradeTier get() = trader()?.trading?.tier ?: 0
        },
        onCrafted = crafts::add,
        vet = ::vetVirtual,
    )

    /** The player's ender chest, the same whichever ender chest they open. */
    private val enderChest = Container(STORAGE_SLOTS)

    /** The window open besides the inventory, if any. */
    private var window: Window? = null

    private var lastWindowId = 0

    /**
     * A window open besides the inventory: a container's, which shows the
     * items in [view] of the blocks at [blocks], a furnace's, brewing
     * stand's, hopper's, dispenser's or dropper's, which shows its
     * [machine] at work too, or a workstation's.
     */
    private class Window(
        val id: Int,
        val type: Int,
        val pos: BlockPos,
        val storage: Storage?,
        val blocks: List<BlockPos>,
        val view: Container?,
        val machine: Machine? = null,
        /** The mob whose inventory it shows, a horse's. */
        val mob: Mob? = null,
        /** The chest boat whose chest it shows. */
        val boat: Boat? = null,
        /** The chest or hopper cart whose slots it shows. */
        val cart: Minecart? = null,
        /** The plugin's virtual container it shows, and the session that names its opening. */
        val virtual: WorldVirtualContainer? = null,
        val session: Long = 0,
    ) {
        /** What the client was last shown of the container: each slot, and each number a machine's screen shows. */
        var shownSlots: List<SlotStack?>? = null
        var shownData: List<Int> = emptyList()
    }

    /** The item in the open enchanting table that the client was last told the offers for. */
    private var offeredFor: ItemStack? = null

    /** Ticks until the player can pick up another experience orb. */
    private var orbPickupDelay = 0

    /** The orbs the client has been shown, by entity ID. */
    private val shownOrbs = HashSet<Long>()

    /** The falling blocks the client has been shown, by entity ID. */
    private val shownFallingBlocks = HashSet<Long>()
    private var state = State.AWAITING_NETWORK_SETTINGS_REQUEST

    /** The player, once their login has authenticated. */
    var player: PlayerIdentity? = null
        private set

    /** The authenticated login, kept for its client data: settings, skin and so on, which only the player's key vouches for. */
    var login: LoginRequest? = null
        private set

    /** Whether the client can reuse chunk data it has cached, as it said once logged in. */
    var cacheSupported = false
        private set

    /** Whether `StartGame` has gone out and the client is loading the world. */
    val isLoadingWorld get() = state == State.LOADING_WORLD

    /** Whether the player has spawned. */
    override val isInGame get() = state == State.IN_GAME

    /** How many chunks around the player to send, once the client has asked. */
    var chunkRadius: Int? = null
        private set

    /** The chunks the client has, as far as Kore knows. */
    private val sentChunks = HashSet<ChunkPos>()

    /** The chunks in view the client's still to be sent, beyond those right around it, which go out a few a tick. */
    private val waitingChunks = ChunkQueue(ChunkRate(config.chunkSending.perPlayer))

    /** How many chunks in view the client's still to be sent. */
    internal val chunksWaiting: Int get() = waitingChunks.size

    /** How far the player's moves go, which the movement check holds them to. */
    private val moveCheck = MovementCheck(config.movementChecks.kickAfter)

    /** Where the player last stood, and their jumps since, which the fly check holds them to. */
    private val flightCheck = FlightCheck(config.movementChecks.kickAfter)

    /** How far the vehicle the player steers goes, which the vehicle check holds it to. */
    private val vehicleCheck = VehicleCheck(config.movementChecks.kickAfter)

    /** Whether [position] is being set from what the client said, not by the server moving the player itself. */
    private var takingMove = false

    /** The client's tick of the last input it sent, which what the server says of the player's own movement goes by. */
    private var inputTick = 0L

    /** How far the player's eyes went in the last move taken, which a glide's fall and a crash go by. */
    private var lastMove = Vec3(0f, 0f, 0f)

    /** Ticks the player has been gliding, which their elytra wears by. */
    private var glideTicks = 0

    /** Where the player's eyes are, as the client last reported. */
    var position = Vec3(world.spawn.x + 0.5f, world.spawn.y + PLAYER_EYE_HEIGHT, world.spawn.z + 0.5f)
        private set(value) {
            field = value
            // The server moving the player: their client goes on saying where it had them till it hears, which isn't counted against it.
            if (!takingMove) moveCheck.moved()
        }

    /** Whether the player is sprinting, as their input last said. */
    var sprinting = false
        private set

    /** Whether the player is sneaking, as their input last said. */
    var sneaking = false
        private set

    /** Whether the player is flying, where sneaking means descending rather than slowing down. */
    private var flying = false

    /** Whether a plugin lets the player fly, or doesn't, whatever their game mode, until it changes; null for their game mode to say. */
    private var flightAllowed: Boolean? = null

    /** How fast the player flies, across and up and down, as a plugin may change it. */
    override var flySpeed = PLAYER_FLY_SPEED
        private set
    override var verticalFlySpeed = PLAYER_VERTICAL_FLY_SPEED
        private set

    override val mayFly get() = flightAllowed ?: (Ability.MAY_FLY in abilitiesFor(gameMode))

    override val isFlying get() = flying

    // Each change the client hears of carries whether the player's flying, as the server last heard: sent as they stop, it
    // would have them take off again for a moment. So what changes nothing, like a plugin setting the same every tick, sends nothing.
    override fun allowFlight(allowed: Boolean?) {
        val before = mayFly
        flightAllowed = allowed
        if (mayFly == before) return
        if (!mayFly) flying = false
        if (isInGame) send(abilities())
    }

    override fun changeFlySpeed(horizontal: Float, vertical: Float) {
        if (horizontal == flySpeed && vertical == verticalFlySpeed) return
        flySpeed = horizontal
        verticalFlySpeed = vertical
        if (isInGame) send(abilities())
    }

    /** Whether the player is swimming, or gliding with an elytra, lying flat either way. */
    private var swimming = false
    private var gliding = false

    /** Which way the player looks, around the vertical, as the client last reported. Blocks they place turn by it. */
    override var yaw = 0f
        private set

    /** How far the player looks up or down, as the client last reported. Items they throw go that way. */
    override var pitch = 0f
        private set

    /** The player's game mode, which starts as the world's. */
    override var gameMode = config.gameMode
        private set

    /** Where a teleport put the player's eyes, until the client says it has moved them there. */
    private var teleportedTo: Vec3? = null

    /** Whether the player has died and not yet respawned. */
    var dead = false
        private set

    /** Whether the player has lain dead long enough for others to stop seeing them. */
    private var bodyGone = false

    /** The player's health, breath and fire. */
    val vitals = Vitals()

    /** The player's food bar, saturation and exhaustion. */
    val hunger = Hunger()

    /** What the player's eating, while they eat. */
    private var eating: Eating? = null

    /** When the player can next use an item of each kind with a wait between uses, by the game's name for the kind, in [aliveTicks]. */
    private val cooldowns = HashMap<String, Int>()

    /** The bow the player's drawing, while they hold use down. */
    private var drawing: Drawing? = null

    /** A bow drawn, or a crossbow loading, in hotbar [slot], or the [offhand], since when, in [aliveTicks]. */
    private class Drawing(val slot: Int, val since: Int, val offhand: Boolean = false)

    /**
     * Whether the item being used is the one in the player's off-hand, as
     * the client says of each use with the Off-hand Parity experiment on.
     * It's only so while that use, or one started in the off-hand before,
     * is handled: otherwise the hand is the hotbar slot held. Kore's uses
     * all go through [hand] and [handSlot], so each works from either hand.
     */
    private var offhandInUse = false

    /** The container of the hand the item being used is in, its slot there, and the window the client knows it by. */
    private val hand: Container get() = if (offhandInUse) inventory.offhand else inventory.items
    private val handSlot: Int get() = if (offhandInUse) 0 else heldSlot
    private val handWindow: Int get() = if (offhandInUse) OFFHAND_WINDOW else INVENTORY_WINDOW

    /** What tells the client what the hand in use holds now. */
    private fun handShown(): ServerPacket = slotPacket(handSlot, hand[handSlot], handWindow)

    /** Takes [count] of what's in the hand in use. */
    private fun takeFromHand(count: Int = 1) {
        val there = hand[handSlot] ?: return
        hand[handSlot] = there.less(count)
    }

    /**
     * Takes the hotbar slot a use names as the one the player holds, as the
     * client may have changed it without saying. A use of the off-hand names
     * the off-hand's slot instead, 0, which isn't the hotbar slot held: taken
     * for it, swapping hands would swap with the first slot, and go on doing
     * so until the player picked another.
     */
    private fun holdUsedSlot(slot: Int) {
        if (!offhandInUse && slot in 0 until HOTBAR_SIZE) heldSlot = slot
    }

    /** Runs [block] with the item used in the [offhand], or the hand held. */
    private inline fun <T> withHand(offhand: Boolean, block: () -> T): T {
        val was = offhandInUse
        offhandInUse = offhand
        try {
            return block()
        } finally {
            offhandInUse = was
        }
    }

    /** Whether the world has the Off-hand Parity experiment on, which lets players use what's in their off-hand, and swap it with their hand. */
    private val offhandParity get() = OFFHAND_PARITY in config.experiments

    /** The crossbow the player's loading, while they hold use down. */
    private var loading: Drawing? = null

    /** Whether the use the client asked for has already told it what it holds now, which its answer then needn't again. */
    private var heldShown = false

    /** When the player raised the shield they hold up, in [aliveTicks], while they hold it up. */
    private var shieldRaisedAt: Int? = null

    /** Whether the player's spinning, launched by Riptide, and where their feet were the tick before, around which a spin ends on whoever's there. */
    private var spinning = false
    private var lastFeet: Vec3? = null

    /** The food and saturation the client last heard the player has. */
    private var shownHunger = MAX_FOOD to STARTING_SATURATION

    /** Ticks since the player last healed by themselves, and since they joined, for effects that last for ever to count by. */
    private var sinceRegeneration = 0
    private var aliveTicks = 0

    /** Where the player respawns, as `/spawnpoint` set it, or null for the world's spawn. */
    var spawnPoint: BlockPos? = null
        private set

    /** The dimension [spawnPoint] is in: the one the player was in as it was set. */
    var spawnPointDimension = Dimension.OVERWORLD
        private set

    /** Where the player's told their spawn is, for a `/spawnpoint` spot: in its own dimension. */
    private fun spawnPointShown(pos: BlockPos) = SetSpawnPosition(SetSpawnPosition.PLAYER, pos, pos, spawnPointDimension.id)

    /**
     * Blocks the player sees otherwise while a piston moves them through
     * the player, and the block tick by which it's done, when they see them
     * as they are.
     */
    private val hiddenByPistons = HashMap<BlockPos, Long>()

    /** How the player last moved, as the client reported it. */
    private var delta = Vec3(0f, 0f, 0f)

    /** The spear the player has raised to charge with, and the hotbar slot it's in, while use is held. */
    private var spear: KineticCharge? = null
    private var spearSlot = -1

    /** How far the player has fallen since they last stood on something, in blocks. */
    private var fallDistance = 0f

    /** Whether the player has a lectern's book open, which closes with no window of its own. */
    private var reading = false

    /** The effects on the player, like the powers of a beacon they're near. */
    private val effects = Effects()

    /** The maps the client has asked about, which it hears of whenever they change. */
    internal val knownMaps = HashSet<Long>()

    /** The map the client last picked a number for a locked copy of, at a cartography table, with that number. */
    private var lockedCopy: Pair<Long, Long>? = null

    /** How pistons last moved the player, until they're done with them. */
    private var pistonMotion: Vec3? = null

    /** How many more of the client's reports of where the player is to log, after a piston moved them. */
    private var pistonWatch = 0

    /** The player's name, or their network's until they've logged in. */
    override val name get() = player?.displayName ?: "network $networkId"

    /** Where the player's feet are. */
    override val feet get() = Vec3(position.x, position.y - PLAYER_EYE_HEIGHT, position.z)

    /** Commands the player runs start from their feet. */
    override val origin get() = feet

    /** The player's experience level, which selectors can pick them out by. */
    override val level get() = experience.level

    /** The tags `/tag` gave the player, which selectors pick them out by, kept with the player, in the order they were given. */
    override val tags = LinkedHashSet<String>()

    override val dimension get() = world.dimension

    /** Whether the player is one of the server's operators. */
    override val isOperator get() = player?.let { commands.operators.contains(it.displayName, it.xuid) } == true

    override val xuid get() = player?.xuid.orEmpty()

    override fun runCommand(line: String) = commands.run(this, line)

    /** What the player may do with commands: an operator's commands, or everyone's. */
    override val permission get() = if (isOperator) CommandPermission.ADMIN else CommandPermission.ANY

    private val permissionLevel get() = if (isOperator) PermissionLevel.OPERATOR else PermissionLevel.MEMBER

    /** Which way the player's head faces, around the vertical, which can be a little off their body's. */
    var headYaw = 0f
        private set

    /** Whether the player stood on something, as their input last said. */
    var onGround = false
        private set

    /** How the player looks to everyone else, from their login. */
    private var skin: Skin? = null

    /** Whether the client's loading screen has closed since it joined. */
    private var loadingScreenClosed = false

    /** Plugins deciding whether the player comes in, while they wait at the door. */
    private var joinGate: JoinGate? = null

    /** Whether plugins have heard the player finished loading. */
    private var loadedTold = false

    /** Whether everyone has been told the player joined, or soon will be. */
    private var joinAnnounced = false

    /** The players on the client's player list, by entity ID. */
    private val listedPlayers = HashMap<Long, UUID>()

    /** What the client was last shown of each other player in view, by entity ID. */
    private val shownPlayers = HashMap<Long, Look>()

    /** The items the client has been shown, by entity ID. */
    private val shownItems = HashSet<Long>()

    /** The hotbar slot the player holds, as the client last said. Plugins hear of it changing, in the game. */
    var heldSlot = 0
        private set(value) {
            val was = field
            field = value
            if (value != was && isInGame) events.selectedSlot(this, was, value, pluginItem(inventory.items[value]?.stack))
        }

    /** [stack] as plugins see it. */
    private fun pluginItem(stack: ItemStack?) = stack?.let(::pluginItemOf)

    /** The block a survival player is breaking, from the client tick they started, and how many ticks it takes. */
    private var breaking: Breaking? = null

    private class Breaking(val pos: BlockPos, val startTick: Long, val ticks: Int?)

    /** Whether the player's inventory is open, which the client can't do without Kore's say-so. */
    private var inventoryOpen = false

    /** The chunk the player's view is centred on. */
    private var viewCentre = world.spawn.chunk

    fun receive(message: ByteArray) {
        val packets = try {
            batches.decode(message).map { decodeClientPacket(it, gameVersion) }
        } catch (e: PacketException) {
            log.warn("Dropped a batch from network {}: {}", networkId, e.message)
            return
        }
        // Movement arrives every tick in game, so batches of nothing else only go to trace.
        if (state == State.IN_GAME && packets.all { it is PlayerAuthInput && it.onlyMoves }) {
            packetLog.trace("<- {}: {} ({} bytes)", who, packets.joinToString(), message.size)
        } else {
            packetLog.debug("<- {}: {} ({} bytes)", who, packets.joinToString(), message.size)
        }
        packets.forEach(::handle)
    }

    private fun handle(packet: ClientPacket) {
        // Whatever the client is doing, a packet it found wrong is worth knowing of.
        if (packet is PacketViolation) return log.warn("Network {} found packet {} from Kore wrong: {}", networkId, packet.packetId, packet.context)
        when (state) {
            State.AWAITING_NETWORK_SETTINGS_REQUEST -> if (packet is RequestNetworkSettings) onRequestNetworkSettings(packet) else unexpected(packet)
            State.AWAITING_LOGIN -> if (packet is Login) onLogin(packet) else unexpected(packet)
            // Waiting at the door for plugins, the client has nothing to say, but what it says first after a login.
            State.AWAITING_JOIN -> if (packet is ClientCacheStatus) cacheSupported = packet.supported else unexpected(packet)
            State.NEGOTIATING_RESOURCE_PACKS -> when (packet) {
                is ClientCacheStatus -> cacheSupported = packet.supported
                is ResourcePackClientResponse -> onResourcePackResponse(packet)
                else -> unexpected(packet)
            }
            State.LOADING_WORLD -> when (packet) {
                is RequestChunkRadius -> onRequestChunkRadius(packet)
                is SubChunkRequest -> onSubChunkRequest(packet)
                is LoadingScreen -> {} // The loading screen opening, as the world loads
                else -> unexpected(packet)
            }
            State.SPAWNING, State.IN_GAME -> when (packet) {
                // A dead player lies where they fell, doing nothing, until they respawn.
                is PlayerAuthInput -> if (!dead) {
                    onMove(packet)
                    // The item use first: a block breaking this tick is checked against when the player
                    // started on it, before the step that ends the breaking clears that.
                    packet.itemUse?.let { onTransaction(it, packet.tick) }
                    packet.stackRequest?.let { onStackRequests(listOf(it)) }
                    onBlockActions(packet.blockActions, packet.tick)
                }
                is Interact -> when (packet.action) {
                    // A rider asking for their inventory gets their mount's window, if it has one.
                    Interact.OPEN_INVENTORY -> if (riding?.let(world::boatWith)?.let(::openBoat) != true && riding?.let(world::mobWith)?.let(::openMount) != true) openInventory()
                    // The client names what it rides; asking to leave anything else, it stays on.
                    Interact.STOP_RIDING -> if (packet.targetRuntimeId == riding) leaveVehicle(land = true)
                }
                is ContainerClose -> onContainerClose(packet)
                is ItemStackRequest -> onStackRequests(packet.requests)
                is InventoryTransaction -> onTransaction(packet)
                is PlayerAction -> when (packet.action) {
                    PlayerAction.CREATIVE_DESTROY_BLOCK -> onBreak(packet.position, creativeOnly = true)
                    PlayerAction.STOP_SLEEPING -> wake()
                    PlayerAction.SWAP_OFFHAND -> swapOffhand()
                    PlayerAction.CHANGE_DIMENSION_ACK -> changingDimension = null
                    PlayerAction.DONE_RESPAWNING -> respawnAcross()
                }
                is MobEquipment -> onEquip(packet)
                is ActorEvent -> if (packet.event == ActorEvent.EATING_ITEM) onEating()
                is Animate -> if (packet.action == Animate.SWING_ARM) {
                    viewers().forEach { it.showSwing(entityId, packet.swingSource, packet.hand) }
                    if (packet.swingSource == ATTACK_SWING) swungAtProjectile()
                }
                is PlayerSkin -> onSkinChange(packet)
                is LevelSoundEvent -> onSound(packet)
                is LecternUpdate -> onLecternUpdate(packet)
                is VirtualContainerClosePacket -> onVirtualContainerClose(packet)
                is ModalFormResponse -> onFormResponse(packet)
                is EditedBlockData -> onEditedBlockData(packet)
                is ItemFrameDropItem -> knockOutOfFrame(packet.position)
                is BookEdit -> onBookEdit(packet)
                is ToggleCrafterSlot -> onToggleCrafterSlot(packet)
                is MapInfoRequest -> onMapInfoRequest(packet)
                is PositionTrackingRequest -> if (state == State.IN_GAME) send(world.tracking.broadcast(packet.trackingId))
                is MapCreateLockedCopy -> onLockedCopy(packet)
                is BlockPick -> onBlockPick(packet)
                is ActorPick -> onActorPick(packet)
                is Respawn -> onRespawn(packet)
                is Text -> onChat(packet)
                is CommandRequest -> onCommand(packet)
                is RequestChunkRadius -> onRequestChunkRadius(packet)
                is SubChunkRequest -> onSubChunkRequest(packet)
                is SetLocalPlayerAsInitialised -> if (state == State.SPAWNING) onPlayerInitialised(packet) else unexpected(packet)
                is LoadingScreen -> if (packet.type == LoadingScreen.END) {
                    loadingScreenClosed = true
                    announceJoin()
                    loaded()
                    if (barsLost) showBarsAgain()
                }
                // Movement and the rest of gameplay arrive many times a second, and Kore has nothing for them yet.
                else -> log.trace("Ignored {} from network {}", packet, networkId)
            }
            State.CLOSED -> unexpected(packet)
        }
    }

    private fun onRequestNetworkSettings(packet: RequestNetworkSettings) {
        if (!acceptsProtocol(packet.protocol)) return

        // NetworkSettings itself goes out uncompressed. Compression starts with the next batch, both ways.
        send(NetworkSettings(compressionThreshold = COMPRESSION_THRESHOLD))
        batches.enableCompression(COMPRESSION_THRESHOLD)
        state = State.AWAITING_LOGIN
    }

    private fun onLogin(packet: Login) {
        if (!acceptsProtocol(packet.protocol)) return

        val request = try {
            parseConnectionRequest(packet.connectionRequest)
        } catch (e: PacketException) {
            log.warn("Network {} sent a login Kore can't read: {}", networkId, e.message)
            reject()
            return
        }

        val player = try {
            authenticator.authenticate(request, offerKey)
        } catch (e: AuthenticationException) {
            // The reason stays in the log. The player only learns that they couldn't be verified.
            log.info("Rejected the login from network {}, claiming to be {}: {}", networkId, request.identity.displayName, e.message)
            reject()
            return
        }
        // While the allowlist is on, only those on it come in, before plugins hear of them.
        if (!commands.allowlist.allows(player.displayName, player.xuid)) {
            log.info("Turned away {}: they aren't on the allowlist", player.displayName)
            send(Disconnect(Disconnect.Reason.NOT_ALLOWED, NOT_ALLOWED_TO_JOIN))
            state = State.CLOSED
            return
        }
        // One whose allowlist entry ignores the player limit comes in even when the server's full.
        if (everyone().count { it !== this && it.player != null && it.state != State.CLOSED } >= game.maxPlayers &&
            !commands.allowlist.ignoresPlayerLimit(player.displayName, player.xuid)
        ) {
            log.info("Turned away {}: the server is full, with {} players", player.displayName, game.maxPlayers)
            send(Disconnect(Disconnect.Reason.SERVER_FULL, SERVER_FULL))
            state = State.CLOSED
            return
        }
        this.player = player
        game.players.load(player.uuid)?.let(::restoreFrom)
        if (uniqueId == 0L || uniqueId == -1L) uniqueId = Random.nextLong()
        login = request
        skin = skinFrom(request.clientData, config.version)

        val client = request.clientInfo
        log.debug(
            "{} ({}, {}) logged in on network {}{}: {} {}, OS {}, {}",
            player.displayName, player.xuid ?: "no XUID", player.uuid, networkId,
            if (player.verified) "" else " without verification (offline mode)",
            request.authenticationType ?: "unknown sign-in", client.gameVersion, client.deviceOs, client.languageCode,
        )

        // Plugins listening to asyncPlayerJoin have them wait at the door, and may turn them away.
        val gate = JoinGate(player.displayName, player.xuid, config.allowPlayerJoining) { admitted, message ->
            joinGate = null
            if (state != State.AWAITING_JOIN) return@JoinGate
            if (admitted) return@JoinGate admit()
            log.info("Turned away {}{}", player.displayName, if (message == NOT_ALLOWED_TO_JOIN) "" else ": $message")
            send(Disconnect(Disconnect.Reason.NOT_ALLOWED, message))
            state = State.CLOSED
        }
        joinGate = gate
        state = State.AWAITING_JOIN
        events.playerJoining(gate)
        gate.seal()
        if (gate.isOpen) schedule(JOIN_TIMEOUT_TICKS) { gate.timeOut() }
    }

    /** Lets the player in, past the door: on to the resource packs. */
    private fun admit() {
        // The pack list follows login success in the same batch, as the client asks for it next anyway.
        send(PlayStatus(PlayStatus.Status.LOGIN_SUCCESS), ResourcePacksInfo())
        state = State.NEGOTIATING_RESOURCE_PACKS
    }

    private fun onResourcePackResponse(packet: ResourcePackClientResponse) {
        when (packet.response) {
            ResourcePackClientResponse.Response.DOWNLOADING_FINISHED -> send(ResourcePackStack(baseGameVersion = gameVersion.baseGameVersion, experiments = config.experiments.associateWith { true }))

            // Kore offered nothing, so there's nothing to download. Carry on as though the client had everything.
            ResourcePackClientResponse.Response.DOWNLOADING -> {
                log.debug("Network {} asked for packs Kore never offered: {}", networkId, packet.packs)
                send(ResourcePackStack(baseGameVersion = gameVersion.baseGameVersion, experiments = config.experiments.associateWith { true }))
            }

            ResourcePackClientResponse.Response.RESOURCE_PACK_STACK_FINISHED -> startGame()

            ResourcePackClientResponse.Response.CANCEL -> {
                log.info("{} cancelled joining during resource packs", player?.displayName)
                state = State.CLOSED
            }
        }
    }

    private fun startGame() {
        val spawn = world.spawn
        send(
            JigsawStructureData,
            game.voxelShapes,
            StartGame(
                entityId = entityId,
                runtimeId = entityId,
                playerGameMode = gameMode,
                position = position,
                seed = config.seed ?: 0,
                worldGameMode = config.gameMode,
                difficulty = world.difficulty,
                playerPermissions = permissionLevel,
                worldSpawn = spawn,
                dimension = world.dimension.id,
                // The server's name, not its world's: the client keeps what it's sent here, which a move to another world can't change.
                worldName = config.name,
                serverVersion = config.version,
                baseGameVersion = gameVersion.baseGameVersion,
                blockDefinitions = game.blockDefinitions,
                time = world.gameTime,
                rainLevel = if (world.weather.raining) 1f else 0f,
                lightningLevel = if (world.weather.thundering) 1f else 0f,
                gameRules = world.rules.all,
                experiments = config.experiments,
            ),
            // The client can't show an egg without hearing of its climate variant first.
            SyncActorProperty(EGG_ENTITY, listOf(EnumProperty(CLIMATE_VARIANT, CLIMATE_VARIANTS))),
            // Nor a cow, pig or chicken without their climate variant and voice, which their AddActor names by these places.
            *MobKind.entries.filter { it.climate }.map {
                SyncActorProperty(it.entity, listOf(EnumProperty(CLIMATE_VARIANT, CLIMATE_VARIANTS), EnumProperty(SOUND_VARIANT, it.voices)))
            }.toTypedArray(),
            // And every other entity whose file has `client_sync` properties, as BDS sends them: an armadillo's rolled-up state.
            *syncedPropertyPackets(world.entities, MobKind.entries.filter { it.climate }.map { it.entity }.toSet() + EGG_ENTITY).toTypedArray(),
            *game.definitions.toTypedArray(),
        )
        state = State.LOADING_WORLD
        log.debug("{} is loading the world, spawning at {}", player?.displayName, spawn)
    }

    /**
     * Settles the view distance: what the client wants, within what it can
     * handle and what Kore allows. Then sends the chunks in view that the
     * client doesn't have, and the first time, lets the player spawn.
     */
    private fun onRequestChunkRadius(packet: RequestChunkRadius) {
        val wanted = if (packet.maxRadius > 0) minOf(packet.radius, packet.maxRadius) else packet.radius
        val radius = wanted.coerceIn(MIN_CHUNK_RADIUS, config.viewDistance)
        chunkRadius = radius
        val sent = updateView(radius, ChunkRadiusUpdated(radius))
        log.debug("{} asked for {} chunks and gets {}, {} of them new", player?.displayName, packet.radius, radius, sent)

        if (state == State.LOADING_WORLD) {
            send(PlayStatus(PlayStatus.Status.PLAYER_SPAWN))
            state = State.SPAWNING
        }
    }

    /**
     * Takes the client's word for where its player is. Straying far enough
     * from the centre of their view moves it onto them, which sends the
     * chunks coming into it.
     */
    private fun onMove(packet: PlayerAuthInput) {
        inputTick = packet.tick
        val reported = packet.position
        if (!reported.isPlausible()) {
            log.debug("{} reported an impossible position, {}", player?.displayName, reported)
            return
        }
        // Until the client's done changing dimension, what it says of its movement is from before.
        if (changingDimension != null) {
            lastFeet = null
            onInputs(packet)
            return
        }
        // Until the client has moved its player where a teleport put them, it reports where they were.
        teleportedTo?.let { to ->
            if (InputFlag.HANDLED_TELEPORT !in packet.inputs && !reported.within(TELEPORT_SLACK, to)) {
                lastFeet = null
                onInputs(packet)
                return
            }
            teleportedTo = null
        }
        if (riding != null) return rideInput(packet)
        if (!moveAllowed(packet)) {
            yaw = packet.yaw
            pitch = packet.pitch
            headYaw = packet.headYaw
            onInputs(packet)
            return
        }
        val fellFrom = feet.y
        val from = position
        lastFeet = feet
        takingMove = true
        position = reported
        takingMove = false
        delta = packet.delta
        if (pistonWatch > 0) {
            pistonWatch--
            log.debug("{} is at {}, moving {}, at tick {}", player?.displayName, feet, delta, packet.tick)
        }
        yaw = packet.yaw
        pitch = packet.pitch
        headYaw = packet.headYaw
        onGround = InputFlag.VERTICAL_COLLISION in packet.inputs
        onInputs(packet)
        fall(fellFrom)
        tire(from)
        crash(from, packet)
        if (putBackFromFlight(packet)) return

        val chunk = reported.toBlockPos().chunk
        val radius = chunkRadius ?: return
        val dx = chunk.x - viewCentre.x
        val dz = chunk.z - viewCentre.z
        if (dx * dx + dz * dz < RECENTRE_DISTANCE * RECENTRE_DISTANCE) return

        viewCentre = chunk
        val sent = updateView(radius)
        log.debug("{}'s view moved to chunk {}, {}, so {} chunks came into it", player?.displayName, chunk.x, chunk.z, sent)
    }

    /**
     * Whether the player may have gone where [packet] says, in one input.
     * A move farther than any way of moving goes is refused: the player
     * stays where the server has them, and their client is put back there,
     * once a round trip. Each refused move counts against them, unless the
     * server had just moved or pushed them, and too many close together get
     * them kicked, as kore.json's `movementChecks` says.
     */
    private fun moveAllowed(packet: PlayerAuthInput): Boolean {
        if (!config.movementChecks.reach) return true
        val to = packet.position
        val verdict = moveCheck.judge(position, to, moveReach())
        if (verdict == Verdict.TAKEN) return true
        if (verdict == Verdict.REFUSED) return false
        val dx = to.x - position.x
        val dz = to.z - position.z
        val detail = "moved %.1f blocks across and %.1f up in one input".format(sqrt(dx * dx + dz * dz), to.y - position.y)
        if (verdict != Verdict.CORRECTED && excused(MoveCheck.REACH, detail, verdict)) {
            moveCheck.excuse(position, to)
            return true
        }
        send(CorrectPlayerMovePrediction(position, delta, packet.pitch, packet.yaw, onGround, packet.tick))
        if (verdict == Verdict.CORRECTED) {
            log.debug("{} moved from {} to {} just after the server moved them, and was put back", name, position, to)
            return false
        }
        caught(MoveCheck.REACH, detail, verdict, moveCheck.count)
        return false
    }

    /**
     * Whether a plugin lets be what [check] caught the player doing,
     * [detail], which [verdict] says would kick them or not: if so, it
     * stands, and doesn't count against them.
     */
    private fun excused(check: MoveCheck, detail: String, verdict: Verdict): Boolean {
        if (events.violating(this, check.scriptName, detail, kicks = verdict == Verdict.KICKED)) return false
        log.debug("{} {}, which a plugin let be", name, detail)
        return true
    }

    /**
     * Says in the log what [check] caught the player doing, [detail], for
     * which they were put back, the [count]th time in five seconds, and
     * kicks them if [verdict] says it's once too often.
     */
    private fun caught(check: MoveCheck, detail: String, verdict: Verdict, count: Int) {
        log.warn("{} {}, and was put back by the {} check, {} times in five seconds", name, detail, check.scriptName, count)
        if (verdict != Verdict.KICKED) return
        log.info("{} was kicked by the {} check, put back again and again", name, check.scriptName)
        disconnect(Disconnect.Reason.KICKED_FOR_EXPLOIT, MOVED_TOO_FAR)
    }

    /**
     * Whether the player jumped off nothing, as a fly hack does, and was put
     * back on the last ground they stood on: a jump well into the air, with
     * nothing under them, nor anything else to explain it, as
     * [airExplained] has it. A start of a glide lets a jump be for a little
     * while, as its flag can come a few inputs after the jump.
     */
    private fun putBackFromFlight(packet: PlayerAuthInput): Boolean {
        if (!config.movementChecks.flying) return false
        if (InputFlag.START_GLIDING in packet.inputs) flightCheck.excused()
        val verdict = flightCheck.judge(position, standing(), airExplained(), InputFlag.START_JUMPING in packet.inputs)
        if (verdict == Verdict.TAKEN) return false
        val back = flightCheck.safe ?: return false
        val detail = "jumped with nothing under them, %.1f blocks above where they last stood".format(position.y - back.y)
        if (excused(MoveCheck.FLYING, detail, verdict)) {
            flightCheck.excuse()
            return false
        }
        flightCheck.putBack()
        teleport(Vec3(back.x, back.y - PLAYER_EYE_HEIGHT, back.z), yaw, pitch)
        caught(MoveCheck.FLYING, detail, verdict, flightCheck.count)
        return true
    }

    /**
     * Whether something is under the player's feet, a little either way, as
     * a jump needs: the top of a block's collision box a little below them,
     * or a chunk not loaded, which may have one.
     */
    private fun standing(): Boolean {
        val at = feet
        val region = floatArrayOf(at.x - GROUND_SIDE, at.y - GROUND_BELOW, at.z - GROUND_SIDE, at.x + GROUND_SIDE, at.y + GROUND_ABOVE, at.z + GROUND_SIDE)
        val boxes = ArrayList<FloatArray>()
        if (collisionBoxes(world.mobTerrain, region, boxes)) return true
        return boxes.any { it[4] <= at.y + GROUND_ABOVE }
    }

    /**
     * Whether something other than flying explains the player being in the
     * air, or jumping there: flying, or being let fly, gliding, spinning on
     * Riptide or holding a trident, Levitation, water or lava, something they
     * climb or stick in, or a boat, cart or mob they could be standing on.
     */
    private fun airExplained(): Boolean {
        if (flying || mayFly || gliding || spinning || riding != null || dead) return true
        if (effects[Effect.LEVITATION] != null || heldStack?.item?.name == TRIDENT) return true
        val around = world.surroundings(feet, playerHeight(), eyes())
        if (around.water || around.lava) return true
        val at = feet.toBlockPos()
        for (dy in -1..1) {
            val name = world.stateAt(BlockPos(at.x, at.y + dy, at.z))?.name
            if (name in CLIMBABLE || name in HOLDS_UP) return true
        }
        fun near(there: FloatArray) = abs(there[0] - feet.x) <= ENTITY_FOOTING && abs(there[2] - feet.z) <= ENTITY_FOOTING && abs(there[1] - feet.y) <= ENTITY_FOOTING * 2
        return world.boats.any { near(it.position) } || world.carts.any { near(it.position) } || world.mobs.any { near(it.mover.position) }
    }

    /**
     * The farthest the player can go in an input now, before a speed they
     * had or the server gave them: far, gliding, spinning on a Riptide
     * trident or holding one, else as far as they fly, if they may, or walk,
     * jump and levitate, at the speed their effects and flying speed give.
     */
    private fun moveReach(): Reach {
        val trident = heldStack?.takeIf { it.item.name == TRIDENT }
        if (gliding || spinning || (trident?.levelOf(RIPTIDE) ?: 0) > 0) return Reach.LAUNCHED
        return Reach.of(
            flying = flying || mayFly,
            flyScale = max(flySpeed / PLAYER_FLY_SPEED, verticalFlySpeed / PLAYER_VERTICAL_FLY_SPEED),
            speed = effects.level(Effect.SPEED),
            jumpBoost = effects.level(Effect.JUMP_BOOST),
            levitation = effects.level(Effect.LEVITATION),
        )
    }

    /**
     * Counts how far the player falls, their feet having been at [fromY]:
     * every block down while they're off the ground, from the highest they
     * got, so going back up, launched by Riptide or a mace's Wind Burst,
     * starts it over, and none in water, on something they climb, or flying.
     * Once they land, they land on what's under them, having fallen that far.
     */
    private fun fall(fromY: Float) {
        val at = feet.toBlockPos()
        when {
            flying || gameMode == GameMode.SPECTATOR || world.isWet(at) || world.stateAt(at)?.name in CLIMBABLE -> fallDistance = 0f
            // A glide falling slower than half a block a tick keeps a block of fall, as BDS's has it, so only a dive lands hard.
            gliding && !onGround -> {
                if (lastMove.y > DIVE_SPEED) fallDistance = GLIDE_FALL
                if (feet.y < fromY) fallDistance += fromY - feet.y
            }
            onGround && delta.y <= 0f -> {
                if (fallDistance > 0f) landOn(fallDistance)
                fallDistance = 0f
            }
            feet.y < fromY -> fallDistance += fromY - feet.y
            feet.y > fromY -> fallDistance = 0f
        }
    }

    /**
     * A gliding player running into a wall, having moved from [from], their
     * eyes, as [packet] says: hurt by the speed across it cost them, ten for
     * each block a tick, but for the first three, as the game has it.
     */
    private fun crash(from: Vec3, packet: PlayerAuthInput) {
        val before = lastMove
        lastMove = Vec3(position.x - from.x, position.y - from.y, position.z - from.z)
        if (!gliding || InputFlag.HORIZONTAL_COLLISION !in packet.inputs) return
        val lost = hypot(before.x, before.z) - hypot(lastMove.x, lastMove.z)
        val damage = lost * CRASH_DAMAGE - CRASH_FREE
        if (damage <= 0f) return
        log.debug("{} glided into a wall, losing {} blocks a tick", name, "%.2f".format(lost))
        hurt(damage, DamageCause.FLY_INTO_WALL)
    }

    /**
     * Tires the player for moving from [from], where their eyes were, to
     * where they are: swimming, or under water, by every block they went,
     * wading by every block across, and sprinting on the ground by every
     * block across, as the game counts it. A move too far to have been a
     * step, like a teleport, doesn't tire them.
     */
    private fun tire(from: Vec3) {
        val dx = position.x - from.x
        val dy = position.y - from.y
        val dz = position.z - from.z
        val across = sqrt(dx * dx + dz * dz)
        val moved = sqrt(dx * dx + dy * dy + dz * dz)
        if (moved == 0f || moved > MAX_TIRING_STEP) return
        when {
            swimming || world.isWet(eyes().toBlockPos()) -> exhaust(SWIM_EXHAUSTION * moved)
            world.isWet(feet.toBlockPos()) -> exhaust(SWIM_EXHAUSTION * across)
            sprinting && onGround -> exhaust(SPRINT_EXHAUSTION * across)
        }
    }

    /**
     * The player landing, having fallen [distance] blocks, on the block just
     * under their feet: farmland may be trampled back to dirt, which breaks
     * the crop on it a tick later, as everyone with the chunk sees. And the
     * fall hurts them, but for the first three blocks of it, and Jump Boost's
     * level, less onto hay, honey or a bed, not at all onto slime, unless
     * they sneak, nor with Slow Falling.
     */
    private fun landOn(distance: Float) {
        val on = BlockPos(floor(feet.x).toInt(), floor(feet.y - LANDING_DEPTH).toInt(), floor(feet.z).toInt())
        hurtByFall(distance, world.stateAt(on)?.name)
        if (!world.landOn(on, distance)) return
        val changes = world.settle(listOf(on))
        showAround(world.packetsFor(Changes(emptyMap(), (listOf(on) + changes.reshaped).distinct())))
        log.debug("{} trampled the farmland at {}", player?.displayName, on)
    }

    /**
     * Follows the player's sprinting, swimming and gliding, from the
     * client's flags for starting and stopping each, and their sneaking,
     * from the flag set while they sneak. Starting to sneak ends a sprint,
     * unless the player is flying. A change goes back to the client as the
     * player's actor data, tagged with the input's tick so the client
     * applies it at the moment it predicted it: without it, the client
     * doesn't swim or glide, lying flat.
     *
     * The sprint's speed boost is left to the client, which already applies
     * it: with Kore sending a walking speed of 0.1, a logged test measured
     * sprint-jumping at the vanilla 7.1 blocks a second.
     */
    private fun onInputs(packet: PlayerAuthInput) {
        val inputs = packet.inputs
        val wasSprinting = sprinting
        val wasSneaking = sneaking
        val wasSwimming = swimming
        val wasGliding = gliding

        if (InputFlag.SWAP_OFFHAND in inputs) swapOffhand()
        // Only a player who may fly does: a plugin can have stopped them.
        if (InputFlag.START_FLYING in inputs && mayFly) flying = true
        if (InputFlag.STOP_FLYING in inputs) flying = false
        if (InputFlag.START_SWIMMING in inputs) swimming = true
        if (InputFlag.STOP_SWIMMING in inputs) swimming = false
        if (InputFlag.START_GLIDING in inputs) gliding = true
        if (InputFlag.STOP_GLIDING in inputs) gliding = false
        if (InputFlag.START_JUMPING in inputs) {
            exhaust(if (sprinting) SPRINT_JUMP_EXHAUSTION else JUMP_EXHAUSTION)
            // A jump throws the parrots off their shoulders.
            world.shouldersOff(entityId)
        }
        if (InputFlag.START_SPIN_ATTACK in inputs) startSpinning()
        if (InputFlag.STOP_SPIN_ATTACK in inputs && spinning) stopSpinning()
        if (InputFlag.START_SPRINTING in inputs) {
            sprinting = true
            sneaking = false
        }
        if (InputFlag.STOP_SPRINTING in inputs) sprinting = false
        if (InputFlag.SNEAKING in inputs != sneaking) {
            sneaking = !sneaking
            if (sneaking && !flying) sprinting = false
        }

        if (sneaking != wasSneaking) events.sneaking(this, sneaking)
        if (sprinting == wasSprinting && sneaking == wasSneaking && swimming == wasSwimming && gliding == wasGliding) return
        send(SetActorData(entityId, listOf(flagsItem(playerFlags()), FloatItem(ActorDataId.HEIGHT, playerHeight())), packet.tick))
        log.debug("{} is now {}", player?.displayName, listOf("sprinting" to sprinting, "sneaking" to sneaking, "swimming" to swimming, "gliding" to gliding).joinToString { (what, doing) -> if (doing) what else "not $what" })
    }

    private fun hurtByFall(distance: Float, landedOn: String?) {
        if (!world.rules.fallDamage || effects[Effect.SLOW_FALLING] != null) return
        val share = when (landedOn) {
            "minecraft:hay_block", "minecraft:honey_block" -> SOFT_LANDING
            "minecraft:slime" -> if (sneaking) 1f else 0f
            else -> if (landedOn?.endsWith("bed") == true) BED_LANDING else 1f
        }
        // A hair over a whole number of blocks, as a float has it, isn't another block.
        val damage = ceil((distance - SAFE_FALL - effects.level(Effect.JUMP_BOOST)) * share - FALL_SLACK)
        if (damage > 0) hurt(damage, DamageCause.FALL)
    }

    /**
     * The player's own flags: those every player has, but for breathing,
     * which they stop doing under water, and whether they sprint, sneak,
     * swim, glide, burn or eat.
     */
    private fun playerFlags(): Set<ActorFlag> = PLAYER_FLAGS - ActorFlag.BREATHING +
        listOfNotNull(
            ActorFlag.BREATHING.takeIf { breathing }, ActorFlag.SPRINTING.takeIf { sprinting }, ActorFlag.SNEAKING.takeIf { sneaking },
            ActorFlag.ON_FIRE.takeIf { vitals.fireTicks > 0 }, ActorFlag.SWIMMING.takeIf { swimming }, ActorFlag.GLIDING.takeIf { gliding },
            ActorFlag.USING_ITEM.takeIf { eating != null || drawing != null || loading != null || spear != null }, ActorFlag.BLOCKING.takeIf { shieldRaisedAt != null },
            ActorFlag.DAMAGE_NEARBY_MOBS.takeIf { spinning }, ActorFlag.SLEEPING.takeIf { sleepingIn != null },
        )

    /** Whether the player breathes, rather than holding their breath underwater. */
    private var breathing = true

    private fun playerHeight() = when {
        swimming || gliding -> PLAYER_SWIMMING_HEIGHT
        sneaking -> PLAYER_SNEAKING_HEIGHT
        else -> PLAYER_HEIGHT
    }

    /** Where the player's eyes are: lower than where the client says the player is, which stays the standing height above their feet, while they swim or glide. */
    private fun eyes(): Vec3 = if (swimming || gliding) Vec3(feet.x, feet.y + PLAYER_SWIMMING_EYE_HEIGHT, feet.z) else position

    /**
     * Centres the client's view on [viewCentre], after any packets in
     * [first], then sends the chunks in view that the client doesn't have,
     * nearest first, each for the client to ask for its sub-chunks. Returns
     * how many.
     */
    private fun updateView(radius: Int, vararg first: ServerPacket): Int {
        // Between worlds, the client is shown nothing of the world it's going to till it's on its way into it.
        if (hopping) {
            waitingChunks.clear()
            return 0
        }
        send(*first, NetworkChunkPublisherUpdate(position.toBlockPos(), radius * 16))

        val inView = chunksAround(viewCentre, radius)
        // The client drops chunks that fall out of view, so those need sending again if they come back.
        sentChunks.retainAll(inView.toSet())
        val unsent = inView.filter { it !in sentChunks }
        // Those right around the player go now, nearest first, as all do with no rate; the rest wait their turn.
        val limited = config.chunkSending.perPlayer > 0 || config.chunkSending.total > 0
        val near = if (limited) unsent.takeWhile { it.within(NEAR_CHUNKS, viewCentre) } else unsent
        sendChunks(near)
        waitingChunks.replace(unsent.drop(near.size))
        return unsent.size
    }

    /** Whether this chunk is within [distance] chunks of [centre], in a circle. */
    private fun ChunkPos.within(distance: Int, centre: ChunkPos): Boolean {
        val dx = x - centre.x
        val dz = z - centre.z
        return dx * dx + dz * dz <= distance * distance
    }

    /** Sends the client [chunks], in their order, which it has from then on. */
    private fun sendChunks(chunks: List<ChunkPos>) {
        sentChunks += chunks
        chunks.chunked(CHUNKS_PER_BATCH).forEach { batch -> send(*batch.map { LevelChunk(it, world.chunkAt(it), world.dimension) }.toTypedArray()) }
    }

    /**
     * Sends the client the next of the chunks in view it's waiting on,
     * nearest first, as many as its rate lets go and no more than [most],
     * and says how many went. Run once a tick.
     */
    internal fun sendWaitingChunks(most: Int): Int {
        waitingChunks.rate.tick()
        if (hopping || waitingChunks.size == 0) return 0
        val chunks = waitingChunks.take(most)
        sendChunks(chunks)
        return chunks.size
    }

    /**
     * The sub-chunks the client asks for, of the chunks it's been sent, as
     * [subChunkEntry] has them. Those of chunks it hasn't been sent, or
     * outside the world, don't come.
     */
    private fun onSubChunkRequest(request: SubChunkRequest) {
        val heightMaps = HashMap<ChunkPos, IntArray>()
        val entries = request.offsets.map { offset ->
            val at = ChunkPos(request.x + offset.x, request.z + offset.z)
            val index = request.y + offset.y - MIN_Y / 16
            val dimension = world.dimension
            when {
                index - dimension.firstSubChunk !in 0 until dimension.subChunks -> SubChunkEntry(offset, SubChunkResult.OUT_OF_WORLD)
                at !in sentChunks -> SubChunkEntry(offset, SubChunkResult.NO_CHUNK)
                else -> subChunkEntry(at, index, offset, heightMaps.getOrPut(at) { world.heightMap(at) })
            }
        }
        send(SubChunk(request.x, request.y, request.z, entries, world.dimension))
    }

    /**
     * The sub-chunk [index] up from the bottom of the world of the chunk at
     * [at], at [offset], as it is now: its blocks and the data they keep, as
     * the game saves it, a furnace's items and all, so the client has them, or
     * that it's all air, with where the chunk's [heightMap] is in it, in
     * each column, which the client lights it by.
     */
    private fun subChunkEntry(at: ChunkPos, index: Int, offset: SubChunkOffset, heightMap: IntArray): SubChunkEntry {
        val chunk = world.chunkAt(at)
        val bottom = MIN_Y + index * 16
        val heights = heightMap.map { height ->
            when {
                height >= bottom + 16 -> 16
                height < bottom -> -1
                else -> height - bottom
            }.toByte()
        }.toByteArray()
        val blocks = chunk.subChunks.getOrNull(index)?.takeUnless { it.palette == listOf(AIR_NETWORK_ID) }
            ?: return SubChunkEntry(offset, SubChunkResult.ALL_AIR, heights = heights)
        val blockEntities = world.savedBlockEntitiesIn(at, index)
        return SubChunkEntry(offset, SubChunkResult.FOUND, subChunkPayload(index, blocks, chunk.liquids.getOrNull(index), blockEntities), heights)
    }

    private fun Vec3.within(distance: Float, of: Vec3) = abs(x - of.x) <= distance && abs(y - of.y) <= distance && abs(z - of.z) <= distance

    private fun Vec3.isPlausible() =
        listOf(x, y, z).all { it.isFinite() } && abs(x) <= MAX_COORDINATE && abs(z) <= MAX_COORDINATE

    /**
     * Opens the player's inventory, which with server-authoritative
     * inventories the client only does when Kore says so. The client can
     * ask again before the first answer arrives, and two answers crash it.
     */
    private fun openInventory() {
        if (inventoryOpen) return
        inventoryOpen = true
        send(ContainerOpen(INVENTORY_WINDOW, INVENTORY_CONTAINER, position.toBlockPos(), entityId = -1))
    }

    /**
     * Agrees to the client closing a window, except one closed by chat
     * opening, which needs no answer. What the player left on the cursor or
     * in the crafting grid goes back among their items. A lectern's book
     * closes with the same window as chat, and gets its answer.
     */
    private fun onContainerClose(packet: ContainerClose) {
        when (packet.windowId) {
            INVENTORY_WINDOW -> {
                inventoryOpen = false
                returnCraftingItems()
                send(ContainerClose(INVENTORY_WINDOW, containerType = 0))
            }
            CHAT_WINDOW -> if (reading) {
                reading = false
                send(ContainerClose(packet.windowId, packet.containerType))
            } else {
                inventoryOpen = false
                closeWindow(reply = false)
            }
            window?.id -> if (window?.virtual != null) {
                closeWindow(reply = false)
                send(ContainerClose(packet.windowId, packet.containerType))
            } else {
                closeWindow(reply = true)
            }
            else -> send(ContainerClose(packet.windowId, packet.containerType))
        }
    }

    /**
     * Carries out the player's item stack requests, and answers them. When
     * they change a container others are looking into too, those others see
     * the change.
     */
    private fun onStackRequests(requests: List<StackRequest>) {
        val before = window?.view?.contents()
        val worn = inventory.armour.contents().map { it?.id }
        virtualChanges.clear()
        val responses = requests.map(stackRequests::handle)
        val changed = virtualChanges.toList().also { virtualChanges.clear() }
        send(ItemStackResponse(responses))
        // A piece moved on in the inventory sounds as one used on does, as BDS's did.
        inventory.armour.contents().forEachIndexed { slot, piece -> if (piece != null && piece.id != worn[slot]) armourSound(piece.stack.item.name, slot) }
        crafts.toList().also { crafts.clear() }.forEach(::afterCraft)
        val open = window ?: return
        // The client knows what its requests changed already, though not what else did since it last saw, like a hopper.
        val shown = open.shownSlots
        if (before != null && shown != null) open.shownSlots = open.view!!.contents().mapIndexed { slot, now -> if (now != before[slot]) now else shown[slot] }
        open.virtual?.let { virtual -> changed.forEach { virtual.listener.changed(this, it.slot, it.before, it.after) } }
        open.machine?.let { machine ->
            // Taking what a furnace made takes the experience it earned.
            val tookOutput = responses.any { response -> response.accepted && response.containers.any { it.container == ContainerName.FURNACE_RESULT } }
            if (machine is Furnace && tookOutput) wholeExperience(machine.takeExperience()).takeIf { it > 0 }?.let { world.dropExperience(position, it) }
        }
        if (inventory.workstation == Workstation.ENCHANTING_TABLE) offerEnchantments()
        val storage = open.storage ?: return
        if (storage == Storage.ENDER_CHEST) return
        if (responses.none { response -> response.accepted && response.containers.any { it.container == storage.containerName } }) return
        viewers().filter { it !== this }.forEach { it.refreshWindow(open.blocks) }
    }

    /**
     * Opens the chest, barrel, shulker box or ender chest at [pos], of
     * [storage], for the player, if they can: they're in reach, aren't a
     * spectator, and nothing blocks it, like a solid block on a chest. A
     * chest beside another opens with it, as one window. The first player
     * to open it shows everyone with the chunk it opening, and they hear it.
     */
    private fun openStorage(pos: BlockPos, storage: Storage) {
        if (gameMode == GameMode.SPECTATOR || !inReach(pos) || world.isBlockedOpen(pos)) {
            log.debug("{} can't open {} at {}", name, world.stateAt(pos)?.name, pos)
            return
        }
        closeWindow(reply = true)
        val blocks = if (storage == Storage.CHEST) world.chestHalves(pos) else listOf(pos)
        val view = when {
            storage == Storage.ENDER_CHEST -> enderChest
            blocks.size == 2 -> PairedContainer(world.containerAt(blocks[0]), world.containerAt(blocks[1]))
            else -> world.containerAt(pos)
        }
        val first = blocks.none(::seenByOthers)
        val opened = Window(nextWindowId(), ContainerType.CONTAINER, pos, storage, blocks, view)
        opened.shownSlots = view.contents()
        window = opened
        inventory.opened = OpenContainer.named(storage.containerName, view)
        send(ContainerOpen(opened.id, ContainerType.CONTAINER, pos, entityId = -1), contentsOf(opened))
        if (first) showOpening(opened, opening = true)
        log.debug("{} opened {} at {}", name, world.stateAt(pos)?.name, pos)
    }

    /**
     * Opens the [workstation] at [pos] for the player, whose screen the
     * client shows as [type]: a crafting table's grid, three by three, or a
     * stonecutter, smithing table, anvil, grindstone, loom, enchanting
     * table, beacon or cartography table.
     */
    private fun openWorkstation(pos: BlockPos, workstation: Workstation, type: Int) {
        if (gameMode == GameMode.SPECTATOR || !inReach(pos)) return
        closeWindow(reply = true)
        val opened = Window(nextWindowId(), type, pos, storage = null, blocks = listOf(pos), view = null)
        window = opened
        inventory.workstation = workstation
        offeredFor = null
        send(ContainerOpen(opened.id, type, pos, entityId = -1))
        log.debug("{} opened {} at {}", name, world.stateAt(pos)?.name, pos)
    }

    /**
     * Opens the furnace, brewing stand, hopper, dispenser, dropper or
     * crafter at [pos] for the player, which they see at work for as long
     * as it's open, whoever else is looking.
     */
    private fun openMachine(pos: BlockPos) {
        if (gameMode == GameMode.SPECTATOR || !inReach(pos)) return
        val machine: Machine = world.furnaceAt(pos) ?: world.brewingStandAt(pos) ?: world.hopperAt(pos) ?: world.dispenserAt(pos) ?: world.crafterAt(pos) ?: return
        closeWindow(reply = true)
        val (type, names) = when (machine) {
            is Furnace -> machine.kind.window to mapOf(
                machine.kind.ingredient to FURNACE_INPUT..FURNACE_INPUT,
                ContainerName.FURNACE_FUEL to FURNACE_FUEL..FURNACE_FUEL,
                ContainerName.FURNACE_RESULT to FURNACE_OUTPUT..FURNACE_OUTPUT,
            )
            is BrewingStand -> ContainerType.BREWING_STAND to mapOf(
                ContainerName.BREWING_INPUT to BREWING_REAGENT..BREWING_REAGENT,
                ContainerName.BREWING_RESULT to BREWING_BOTTLES,
                ContainerName.BREWING_FUEL to BREWING_FUEL..BREWING_FUEL,
            )
            is Hopper -> ContainerType.HOPPER to mapOf(ContainerName.LEVEL_ENTITY to (0 until HOPPER_SLOTS))
            is Dispenser -> machine.kind.window to mapOf(ContainerName.LEVEL_ENTITY to (0 until DISPENSER_SLOTS))
            is CrafterMachine -> ContainerType.CRAFTER to mapOf(ContainerName.CRAFTER to (0 until CRAFTER_SLOTS), ContainerName.LEVEL_ENTITY to (0 until CRAFTER_SLOTS))
        }
        val opened = Window(nextWindowId(), type, pos, storage = null, blocks = listOf(pos), view = machine.slots, machine = machine)
        window = opened
        inventory.opened = OpenContainer(machine.slots, names, limitsOf(machine))
        send(ContainerOpen(opened.id, type, pos, entityId = -1))
        syncWindow()
        log.debug("{} opened {} at {}", name, world.stateAt(pos)?.name, pos)
    }

    /** The trader whose window the player has open, if any. */
    private fun trader(): Mob? = window?.takeIf { it.type == ContainerType.TRADE }?.mob

    /** [trader]'s offers as priced for this player: their Hero of the Village, and its curing discounts. */
    private fun pricedOffers(trader: Mob): org.koremc.world.Offers? {
        val offers = trader.trading.offers ?: return null
        val hero = effects[Effect.HERO_OF_THE_VILLAGE]?.amplifier
        return offers.pricedFor(hero, trader.trading.cured(trader.traits.tradeTable))
    }

    /** Tells the client what [trader] offers, at its level, priced for them, in the window it has open. */
    private fun sendOffers(trader: Mob) {
        val open = window?.takeIf { it.mob === trader } ?: return
        val priced = pricedOffers(trader) ?: return
        val name = trader.traits.tradeTable?.displayName.orEmpty()
        send(
            UpdateTradePacket(
                open.id, ContainerType.TRADE, 0, trader.trading.tier, ProtocolTypes.ActorUniqueID(trader.id), ProtocolTypes.ActorUniqueID(-1),
                name, useNewTradeScreen = true, usingEconomyTrade = true, data = priced.nbt(window = true),
            ),
        )
    }

    /**
     * A trader used by one not crouching opens its trade window, as a
     * villager's: one with a trade table and offers, grown, alive, and not
     * trading with someone else. It stands for them, and haggles.
     * Returns whether it opened.
     */
    private fun openTrade(mob: Mob): Boolean {
        if (mob.traits.tradeTable == null || mob.trading.offers.let { it == null || it.list.isEmpty() }) return false
        if (mob.baby || mob.dead || sneaking || gameMode == GameMode.SPECTATOR) return false
        if (mob.trading.player.let { it != null && it != entityId }) return false
        closeWindow(reply = true)
        val opened = Window(nextWindowId(), ContainerType.TRADE, mob.position.toBlockPos(), storage = null, blocks = emptyList(), view = null, mob = mob)
        window = opened
        inventory.workstation = Workstation.TRADE
        mob.trading.player = entityId
        mob.reshaped = true
        sendOffers(mob)
        viewers().showMobNews(listOf(MobNews(mob, sound = TRADE_OPEN)))
        log.debug("{} opened {}'s trades", name, mob.kind.title)
        return true
    }

    /**
     * The trade window's offer at [index] made [times] over: each use told
     * to the trader, which may go up a level, the player's experience
     * dropped by it, and its haggle; and its offers sent again, as their
     * uses and level changed.
     */
    private fun traded(index: Int, times: Int) {
        val trader = trader() ?: return
        var orbs = 0
        repeat(times) {
            val done = trader.trading.traded(index, trader.baby, game.random) ?: return@repeat
            orbs += done.orbs
            viewers().showMobNews(listOf(MobNews(trader, sound = TRADE_YES)))
        }
        if (orbs > 0) world.dropExperience(Vec3(trader.position.x, trader.position.y + TRADE_ORB_RISE, trader.position.z), orbs)
        trader.reshaped = true
        sendOffers(trader)
        log.debug("{} traded with {} {} times", name, trader.kind.title, times)
    }

    /**
     * Opens [mob]'s window, a tame horse's, as the game's
     * Horse::openContainerComponent does: to its rider, or to anyone when
     * no one rides it. `UpdateEquip` opens it, saying what each equip slot
     * takes, and its slots follow. Returns whether it opened.
     */
    private fun openMount(mob: Mob): Boolean {
        if (mob.traits.inventory?.container != HORSE_CONTAINER || mob.dead || gameMode == GameMode.SPECTATOR) return false
        val first = mob.seated.firstOrNull()?.id
        if (first != null && first != entityId) return false
        closeWindow(reply = true)
        val equip = mob.traits.equippable
        // Its window holds only the slots it shows: a donkey's 16 without a chest are its one saddle slot, as the client counts them.
        val slots = MobSlots(mob, mob.windowSlots, inventory::newStackId)
        val opened = Window(nextWindowId(), ContainerType.HORSE, mob.position.toBlockPos(), storage = null, blocks = emptyList(), view = slots, mob = mob)
        window = opened
        // Its chest's slots, while it carries one, follow its equip slots, as the client numbers them.
        val names = mapOf(ContainerName.HORSE_EQUIP to equip.indices, ContainerName.LEVEL_ENTITY to (equip.size until mob.windowSlots))
        inventory.opened = OpenContainer(
            slots, names,
            // An equip slot holds one of what it takes, and nothing else.
            limit = { slot, stack -> mob.equipSlot(slot)?.let { if (it.takes(stack.item.name)) 1 else 0 } ?: stack.item.maxStackSize },
            // The client names an equip slot by its place, a llama's carpet's 0; its number, 1, is taken too.
            remap = { name, slot -> if (name == ContainerName.HORSE_EQUIP && slot !in equip.indices) equip.indexOfFirst { it.slot == slot }.takeIf { it >= 0 } else slot },
        )
        send(UpdateEquipPacket(opened.id, ContainerType.HORSE, 0, ProtocolTypes.ActorUniqueID(mob.id), equipData(mob.traits.equippable)))
        syncWindow()
        log.debug("{} opened a {}'s window", name, mob.kind.title)
        return true
    }

    /** How much of each stack each of [machine]'s slots holds, as the game's rules for it say. */
    private fun limitsOf(machine: Machine): (Int, ItemStack) -> Int = { slot, stack -> machine.limit(slot, stack, game.recipes, game.fuel) }

    /**
     * Shows the client how the container it has open is getting on: what's
     * in the slots that changed since it last saw, whoever changed them,
     * like a hopper, and for a furnace or brewing stand, the numbers its
     * screen shows, like how far along cooking is. Run once a tick.
     */
    fun syncWindow() {
        val open = window ?: return
        // A mount's window shuts once it's gone, dead, or too far off.
        open.mob?.let { mob ->
            if (mob.dead || world.mobWith(mob.id) == null || eyes().distanceTo(mob.position) > MOUNT_WINDOW_REACH) return closeWindow(reply = true, byServer = true)
            // A trader's shuts once it's lost its trades or its player, as a villager its profession.
            if (open.type == ContainerType.TRADE && (mob.trading.player != entityId || mob.trading.offers == null)) return closeWindow(reply = true, byServer = true)
        }
        // A chest boat's shuts once it's broken, or too far off.
        open.boat?.let { boat ->
            if (world.boatWith(boat.id) == null || eyes().distanceTo(boat.at) > BOAT_REACH) return closeWindow(reply = true, byServer = true)
        }
        // A cart's shuts once it's broken, or too far off.
        open.cart?.let { cart ->
            if (world.cartWith(cart.id) == null || eyes().distanceTo(cart.at) > CART_REACH) return closeWindow(reply = true, byServer = true)
        }
        val view = open.view ?: return
        val slots = view.contents()
        val shown = open.shownSlots
        val packets = mutableListOf<ServerPacket>()
        if (shown == null) {
            packets += contentsOf(open)
        } else {
            slots.forEachIndexed { slot, stack -> if (stack != shown[slot]) packets += InventorySlot(slot, stack?.stack, stack?.id ?: 0, open.id) }
        }
        open.shownSlots = slots
        val data = when (val machine = open.machine) {
            is Furnace -> listOf(machine.cookTime, machine.litTime, machine.litDuration)
            is BrewingStand -> listOf(machine.brewTime, machine.fuel, BREWS_PER_FUEL)
            is Hopper, is Dispenser, is CrafterMachine, null -> emptyList()
        }
        data.forEachIndexed { property, value -> if (open.shownData.getOrNull(property) != value) packets += ContainerSetData(open.id, property, value) }
        open.shownData = data
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** What the enchanting table the player has open offers for [stack], by the bookshelves around it and the player's seed. */
    private fun enchantingOffers(stack: ItemStack): List<EnchantingOffer> {
        val table = window?.pos?.takeIf { inventory.workstation == Workstation.ENCHANTING_TABLE } ?: return emptyList()
        return game.enchantments.offersFor(stack, bookshelvesAround(table), enchantmentSeed)
    }

    /**
     * How many bookshelves power the enchanting table at [table], up to
     * fifteen: those two blocks out from it, on its level or the one above,
     * with nothing but air between.
     */
    private fun bookshelvesAround(table: BlockPos): Int {
        var shelves = 0
        fun shelf(x: Int, y: Int, z: Int) = world.stateAt(BlockPos(table.x + x, table.y + y, table.z + z))?.name == BOOKSHELF
        for (x in -1..1) for (z in -1..1) for (y in 0..1) {
            if (x == 0 && z == 0) continue
            if (world.blockAt(BlockPos(table.x + x, table.y + y, table.z + z)) != AIR_NETWORK_ID) continue
            if (shelf(x * 2, y, z * 2)) shelves++
            if (x != 0 && z != 0) {
                if (shelf(x * 2, y, z)) shelves++
                if (shelf(x, y, z * 2)) shelves++
            }
        }
        return minOf(shelves, MAX_BOOKSHELVES)
    }

    /**
     * Tells the client what the enchanting table it has open offers for the
     * item in it, whenever that item changes: three offers, each in runes,
     * or none for an item the table can't enchant.
     */
    private fun offerEnchantments() {
        val stack = inventory.ui[ENCHANTING_INPUT_SLOT]?.stack
        if (stack == offeredFor) return
        offeredFor = stack
        val runes = Random(enchantmentSeed)
        val options = stack?.let(::enchantingOffers).orEmpty().mapIndexedNotNull { index, offer ->
            if (offer.enchantments.isEmpty()) return@mapIndexedNotNull null
            EnchantOption(offer.cost, index, offer.enchantments.map { OfferedEnchantment(it.id, it.level) }, runes(runes), game.recipes.nextNetworkId + index)
        }
        send(PlayerEnchantOptions(options))
    }

    /**
     * Carries out what a craft at a workstation did besides moving items,
     * once its request has been answered: the levels it cost, the
     * experience it gave back, and an anvil's clang and wear. Enchanting
     * changes what tables offer the player next, paying a beacon gives it
     * its powers, and a map a cartography table zoomed out or locked is a
     * new map.
     */
    private fun afterCraft(crafted: Crafted) {
        if (crafted.levels > 0) addLevels(-crafted.levels)
        if (crafted.experience > 0) world.dropExperience(position, crafted.experience)
        when (crafted.workstation) {
            Workstation.ANVIL -> useAnvil()
            Workstation.ENCHANTING_TABLE -> enchantmentSeed = Random.nextInt()
            Workstation.BEACON -> crafted.beaconPowers?.let { (primary, secondary) -> powerBeacon(primary, secondary) }
            Workstation.CARTOGRAPHY_TABLE -> {
                crafted.newMaps.forEach(world.maps::add)
                crafted.made?.let(::showMade)
            }
            Workstation.TRADE -> crafted.trade?.let { (index, times) -> traded(index, times) }
            else -> {}
        }
        log.debug("{} crafted at {}, for {} levels", name, crafted.workstation, crafted.levels)
    }

    /**
     * Shows the client the items like [made] it has, wherever the request
     * that made them put them: on the cursor or among the player's items.
     * The client makes a cartography table's maps its own way, and those
     * Kore made, with numbers of their own, are the ones that count.
     */
    private fun showMade(made: ItemStack) {
        val packets = mutableListOf<ServerPacket>()
        inventory.items.contents().forEachIndexed { slot, there -> if (there != null && there.stack.sameKindAs(made)) packets += slotOf(slot) }
        inventory.ui[CURSOR_SLOT]?.takeIf { it.stack.sameKindAs(made) }?.let { packets += InventorySlot(CURSOR_SLOT, it.stack, it.id, UI_WINDOW) }
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** Gives the beacon the player has open the powers they paid for, which everyone with its chunk sees in its data, and hears. */
    private fun powerBeacon(primary: Int, secondary: Int) {
        val pos = window?.pos ?: return
        world.setBeaconPowers(pos, primary, secondary)
        showAround(pos, BlockActorData(pos, world.blockEntityAt(pos)!!), LevelSoundEvent(BEACON_POWER, pos.centre, -1))
        log.debug("{} gave the beacon at {} the powers {} and {}", player?.displayName, pos, primary, secondary)
    }

    /**
     * The anvil the player has open clangs for everyone with its chunk.
     * Outside creative, it may wear, chipped and then damaged, until a
     * damaged one breaks, which closes it for whoever had it open.
     */
    private fun useAnvil() {
        val pos = window?.pos ?: return
        val state = world.stateAt(pos) ?: return
        if (!creative && Random.nextFloat() < ANVIL_WEAR_CHANCE) {
            val worn = WORN_ANVILS[state.name]?.let { world.blocks.find(it, state.properties) }
            if (worn == null) {
                val changes = world.breakBlock(pos)
                showAround(world.packetsFor(changes) + (pos to LevelEvent(LevelEvent.SOUND_ANVIL_BREAK, pos.centre, 0)))
                changes.broken.filterKeys { it != pos }.forEach { (at, broken) -> game.dropBroken(at, broken, harvested = true) }
                viewers().forEach { it.containerBroke(changes.broken.keys) }
                return
            }
            world[pos] = worn
            showAround(pos, UpdateBlock(pos, world.blockAt(pos)))
        }
        showAround(pos, LevelEvent(LevelEvent.SOUND_ANVIL_USE, pos.centre, 0))
    }

    private fun nextWindowId(): Int {
        lastWindowId = lastWindowId % LAST_WINDOW + 1
        return lastWindowId
    }

    /**
     * Closes the window the player has open besides the inventory, telling
     * the client so if [reply], and with [byServer] if it's Kore closing it.
     * What they left in the crafting grid goes back among their items. The
     * last player to close a container shows everyone it closing.
     */
    /**
     * Closes the player's window, telling the client to if [reply]. A
     * plugin's virtual container's plugin hears of it, with [why], as
     * Script API's `VirtualContainerCloseReason` names it.
     */
    private fun closeWindow(
        reply: Boolean,
        byServer: Boolean = false,
        why: String = if (reply) VirtualContainerListener.SERVER_CLOSED else VirtualContainerListener.PLAYER_CLOSED,
    ) {
        val open = window ?: return
        window = null
        // A trader's let go, free to walk off.
        open.mob?.takeIf { open.type == ContainerType.TRADE && it.trading.player == entityId }?.let { it.trading.player = null }
        returnCraftingItems()
        inventory.opened = null
        inventory.workstation = null
        val virtual = open.virtual
        if (reply && virtual != null) {
            virtualClosing = open.session
            virtualClosingTicks = VIRTUAL_CLOSE_WAIT
            send(VirtualContainerClosePacket(open.session, ProtocolEnums.VirtualContainerCloseKind.REQUEST, ProtocolEnums.VirtualContainerCloseCause.SERVER_REQUESTED))
        } else if (reply) {
            send(ContainerClose(open.id, open.type, serverInitiated = byServer))
        }
        if (open.storage != null && open.blocks.none(::seenByOthers)) showOpening(open, opening = false)
        if (virtual != null) {
            virtual.looking -= this
            virtual.listener.closed(this, virtual.contents(), why)
        }
    }

    /** The virtual container session the server asked the client to close, until it says it has, or [VIRTUAL_CLOSE_WAIT] ticks pass. */
    private var virtualClosing: Long? = null
    private var virtualClosingTicks = 0

    private var lastVirtualSession = 0L

    /**
     * Opens [container], a plugin's virtual container, for the player, as
     * a chest's screen. Returns why it can't, as Script API's
     * `VirtualContainerOpenErrorReason` names it, or null once it's open.
     */
    internal fun openVirtual(container: WorldVirtualContainer): String? {
        val refused = when {
            !isInGame -> "PlayerNotReady"
            dead -> "PlayerDead"
            gameMode == GameMode.SPECTATOR -> "PlayerSpectating"
            sleepingIn != null -> "PlayerSleeping"
            virtualClosing != null -> "PreviousScreenClosing"
            window != null || inventoryOpen -> "ContainerScreenOpen"
            else -> null
        }
        if (refused != null) return refused
        val slots = container.slots.contents()
        val opened = Window(
            nextWindowId(), ContainerType.CONTAINER, BlockPos(0, 0, 0), storage = null, blocks = emptyList(), view = container.slots,
            virtual = container, session = ++lastVirtualSession,
        )
        opened.shownSlots = slots
        window = opened
        inventory.opened = OpenContainer.named(ContainerName.VIRTUAL_CONTAINER, container.slots)
        container.looking += this
        send(VirtualContainerOpen(opened.id, opened.session, container.title, slots.map { slot -> slot?.let { it.stack to it.id } }))
        log.debug("{} opened a virtual container, {}", name, container.title)
        return null
    }

    /** Closes [container], a plugin's virtual container, if it's the player's window. */
    internal fun closeVirtual(container: WorldVirtualContainer) {
        if (window?.virtual === container) closeWindow(reply = true, byServer = true)
    }

    /**
     * Hears the client close a virtual container's screen, or fail to open
     * it, and confirms it: a close the server asked for, or its own.
     */
    private fun onVirtualContainerClose(packet: VirtualContainerClosePacket) {
        if (packet.kind != ProtocolEnums.VirtualContainerCloseKind.CLOSED) return
        if (packet.sessionId == virtualClosing) virtualClosing = null
        val open = window
        if (open?.virtual != null && open.session == packet.sessionId) {
            val busy = packet.cause == ProtocolEnums.VirtualContainerCloseCause.USER_BUSY || packet.cause == ProtocolEnums.VirtualContainerCloseCause.CLIENT_NOT_READY
            closeWindow(reply = false, why = if (busy) VirtualContainerListener.USER_BUSY else VirtualContainerListener.PLAYER_CLOSED)
        }
        send(VirtualContainerClosePacket(packet.sessionId, ProtocolEnums.VirtualContainerCloseKind.CONFIRMED, ProtocolEnums.VirtualContainerCloseCause.UNKNOWN))
    }

    /** A change to a slot of a virtual container, as plugins see it. */
    private class VirtualChange(val slot: Int, val before: PluginItem?, val after: PluginItem?)

    /** The changes the player's accepted requests made to the virtual container they have open, for its plugin to hear of once they're answered. */
    private val virtualChanges = mutableListOf<VirtualChange>()

    /**
     * Asks the plugin of the virtual container the player has open whether
     * a request may change it as it would: [changed] has each slot it
     * changed, with what it held. A request it stops is rejected.
     */
    private fun vetVirtual(changed: Map<Location, SlotStack?>): Boolean {
        val virtual = window?.virtual ?: return true
        val changes = changed.mapNotNull { (at, was) ->
            val now = at.container[at.slot]?.stack
            if (at.container !== virtual.slots || now == was?.stack) null else VirtualChange(at.slot, pluginItem(was?.stack), pluginItem(now))
        }
        if (changes.any { !virtual.listener.changing(this, it.slot, it.before, it.after) }) return false
        virtualChanges += changes
        return true
    }

    /** Whether another player in the game is looking into the block at [pos]. */
    private fun seenByOthers(pos: BlockPos) = viewers().any { it !== this && it.isInGame && it.window?.blocks?.contains(pos) == true }

    /**
     * Shows everyone with the chunk a container opening, or closing: a
     * chest's, shulker box's or ender chest's lid, or a barrel's state, with
     * the sound it makes.
     */
    private fun showOpening(open: Window, opening: Boolean) {
        val storage = open.storage ?: return
        if (world.stateAt(open.pos)?.storage != storage) return
        if (opening) world.openChests += open.blocks else world.openChests -= open.blocks.toSet()
        val sound = open.pos to LevelSoundEvent(if (opening) storage.openSound else storage.closeSound, open.pos.centre, world.blockAt(open.pos))
        if (storage.lid) {
            showAround(open.blocks.map { it to BlockEvent(it, BlockEvent.CHANGE_STATE, if (opening) 1 else 0) } + sound)
            return
        }
        val barrel = world.stateAt(open.pos)?.takeIf { it.name == BARREL } ?: return
        world.blocks.find(barrel.name, barrel.properties + (BARREL_OPEN to bit(opening)))?.let { world[open.pos] = it }
        showAround(listOf(open.pos to UpdateBlock(open.pos, world.blockAt(open.pos)), sound))
    }

    /** What every slot of the container [open] shows holds, for the client. */
    private fun contentsOf(open: Window) = InventoryContent(open.id, open.view!!.contents().map { slot -> slot?.let { it.stack to it.id } })

    /** Shows the client what the container it has open holds now, if it shows a block at [blocks]. */
    private fun refreshWindow(blocks: List<BlockPos>) {
        val open = window ?: return
        if (open.view == null || open.blocks.none { it in blocks }) return
        send(contentsOf(open))
        open.shownSlots = open.view.contents()
    }

    /** Closes the player's window if it shows a block that broke, or that a piston moved away, at one of [positions]. */
    internal fun containerBroke(positions: Collection<BlockPos>) {
        if (window?.blocks?.any { it in positions } == true) closeWindow(reply = true, byServer = true)
    }

    /**
     * Puts what the player left on the cursor, in the crafting grids and in
     * the workstation they have open back among their items, as closing the
     * screen does, and drops what doesn't fit.
     */
    private fun returnCraftingItems() {
        val changed = mutableListOf<ServerPacket>()
        for (slot in inventory.heldInScreen) {
            val there = inventory.ui[slot] ?: continue
            inventory.ui[slot] = null
            changed += InventorySlot(slot, null, 0, UI_WINDOW)
            val (filled, left) = inventory.add(there.stack)
            changed += filled.map(::slotOf)
            if (left > 0) throwItem(there.stack.copy(count = left))
        }
        if (changed.isNotEmpty()) send(*changed.toTypedArray())
    }

    /** Follows the hotbar slot the player holds. The offhand reports its item this way too, and changes nothing. */
    private fun onEquip(packet: MobEquipment) {
        if (packet.windowId != INVENTORY_WINDOW || packet.selectedSlot !in 0 until HOTBAR_SIZE) return
        heldSlot = packet.selectedSlot
        // Holding something else stops them using what they held.
        if (stopUsingWhatsGone()) send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
    }

    /**
     * Swaps what the player holds with what's in their off-hand, as the swap
     * key does with the Off-hand Parity experiment on, which both the
     * player's input and a player action can say: once a tick, if both do.
     * The client hears both slots, and everyone who sees the player, what
     * each hand holds now. Whatever either hand was being used for stops.
     */
    private fun swapOffhand() {
        if (!offhandParity || gameMode == GameMode.SPECTATOR || dead || swappedOn == aliveTicks) return
        swappedOn = aliveTicks
        inventory.items[heldSlot] = inventory.offhand[0].also { inventory.offhand[0] = inventory.items[heldSlot] }
        send(slotOf(heldSlot), slotPacket(0, inventory.offhand[0], OFFHAND_WINDOW))
        if (stopUsingWhatsGone()) send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
    }

    /** The tick the player last swapped hands on, in [aliveTicks]. */
    private var swappedOn = -1

    /**
     * Stops the player eating, drawing or loading what they no longer hold,
     * dropped, moved or swapped for something else, which their client lets
     * go of without a word. Left, they'd be shown still using it, and their
     * client would take it up again by itself when they next held it.
     * Returns whether they stopped.
     */
    private fun stopUsingWhatsGone(): Boolean {
        val was = eating != null || drawing != null || loading != null
        if (eating?.let { withHand(it.offhand) { it.slot != handSlot || it.item != heldStack?.item?.name } } == true) eating = null
        if (drawing?.let { withHand(it.offhand) { val held = heldStack?.item?.name; it.slot != handSlot || (held != BOW && held != TRIDENT) } } == true) drawing = null
        if (loading?.let { withHand(it.offhand) { it.slot != handSlot || heldStack?.item?.name != CROSSBOW } } == true) loading = null
        if (spear != null && (spearSlot != heldSlot || heldStack?.item?.components?.let(KineticWeapon::of) == null)) spear = null
        return was && eating == null && drawing == null && loading == null
    }

    /**
     * The player picking the block they look at, with a middle click, as
     * the game has it: the hotbar slot holding its item, if one does, or
     * else its item moved into their hotbar from the rest of their items,
     * into the first empty slot, or the one they hold if none is, swapping
     * places with what was there. In creative, a block they
     * have none of goes into their hand that way, what was there moving
     * among their other items, and with control held, it carries what the
     * block keeps, like a chest's items. They're shown the slots that
     * changed, and hold the one with the block's item.
     */
    private fun onBlockPick(packet: BlockPick) {
        val pos = packet.position
        if (gameMode == GameMode.SPECTATOR || !inReach(pos)) return
        if (packet.hotbarSlot in 0 until HOTBAR_SIZE) heldSlot = packet.hotbarSlot
        val state = world.stateAt(pos) ?: return
        var picked = pickedItem(state, world.blockEntityAt(pos), game.items) ?: return
        if (packet.withData && creative) picked = world.withBlockData(picked, pos) ?: picked
        pickInto(picked)
        log.debug("{} picked {} at {}, into slot {}", player?.displayName, picked.item.name, pos, heldSlot)
    }

    /** A pick on a mob: its spawn egg, as a block pick gives a block. */
    private fun onActorPick(packet: ActorPick) {
        if (gameMode == GameMode.SPECTATOR) return
        val mob = world.mobWith(packet.actorId)?.takeIf { it.id in shownMobs } ?: return
        val egg = game.items.of("${mob.kind.entity}_spawn_egg") ?: return
        pickInto(egg)
        log.debug("{} picked a {}'s spawn egg, into slot {}", player?.displayName, mob.kind.title, heldSlot)
    }

    /**
     * Puts [picked] in the player's hand: the hotbar slot that has it, or
     * one swapped in from the rest of the inventory, or in creative, a new
     * one, in the first empty hotbar slot or the one held.
     */
    private fun pickInto(picked: ItemStack) {
        val items = inventory.items
        val found = (0 until items.size).firstOrNull { slot ->
            items[slot]?.stack?.let { it.item == picked.item && it.aux == picked.aux && it.nbt == picked.nbt } == true
        }
        val changed = mutableListOf<Int>()
        when {
            found != null && found < HOTBAR_SIZE -> heldSlot = found
            // The slot's filled before it's held, for plugins to see what's in it.
            found != null -> {
                val slot = hotbarSlotForPick()
                items[slot] = items[found].also { items[found] = items[slot] }
                changed += listOf(slot, found)
                heldSlot = slot
            }
            !creative -> return
            else -> {
                val slot = hotbarSlotForPick()
                val free = (0 until items.size).firstOrNull { items[it] == null }
                if (items[slot] != null && free != null) {
                    items[free] = items[slot]
                    changed += free
                }
                items[slot] = SlotStack(picked, inventory.newStackId())
                changed += slot
                heldSlot = slot
            }
        }
        send(*changed.map(::slotOf).toTypedArray(), ShowEquipment(entityId, items[heldSlot]?.stack, heldSlot))
    }

    /** The hotbar slot a picked item goes in: the first empty one, from the left, or else the one held. */
    private fun hotbarSlotForPick(): Int = (0 until HOTBAR_SIZE).firstOrNull { inventory.items[it] == null } ?: heldSlot

    /**
     * A transaction from before item stack requests, which the client still
     * sends for a few things, or the item use riding in the player's input
     * at the client's [tick]. When a use changes what the player holds in a
     * way the client didn't predict, like wearing out a tool it thought had
     * a use left, the client hears what the slot holds now.
     */
    private fun onTransaction(packet: InventoryTransaction, tick: Long? = null) = withHand(offhandParity && (packet.use?.hand ?: packet.useOnEntity?.hand) == OFF_HAND) {
        val held = hand[handSlot]
        heldShown = false
        if (offhandInUse) {
            val said = packet.use?.heldItem ?: packet.useOnEntity?.heldItem
            log.debug("{} used their off-hand's {}, which their client says is item {}", player?.displayName, held?.stack?.item?.name ?: "nothing", said)
        }
        when (packet.type) {
            InventoryTransaction.USE_ITEM -> packet.use?.let { onItemUse(it, tick, packet.legacyRequestId) }
            // What's let go of is what was drawn or loading, in whichever hand it was.
            InventoryTransaction.RELEASE_ITEM -> {
                eating = null
                spear = null
                drawing?.let { drawn -> withHand(drawn.offhand) { if (hand[drawn.slot]?.stack?.item?.name == TRIDENT) throwTrident(drawn) else loose(drawn) } }
                drawing = null
                loading?.let { withHand(it.offhand) { loadOnRelease() } }
                loading = null
            }
            // Attacks are with the main hand, whichever the client names.
            InventoryTransaction.USE_ITEM_ON_ENTITY -> packet.useOnEntity?.let { if (it.action == ItemUseOnEntity.ATTACK) withHand(false) { attack(it) } else if (it.action == ItemUseOnEntity.INTERACT) interactWith(it) }
            InventoryTransaction.NORMAL -> onDropFromSlot(packet.actions)
        }
        val acknowledged = if (packet.legacyRequestId != 0) acknowledge(packet) else emptyList()
        if (packet.type == InventoryTransaction.USE_ITEM && hand[handSlot] != held && (offhandInUse || heldSlot !in acknowledged) && !heldShown) send(handShown())
    }

    /**
     * Tells the client what the slots of the player's items [transaction]
     * changed hold now, with their stacks' IDs. Until it hears, the client
     * names those stacks by the transaction's legacy request ID, which Kore
     * remembers for the item stack requests that do, like moving the items
     * placing a candle on a candle left behind, or the tool that just broke
     * a block. Returns the slots the client heard about.
     */
    private fun acknowledge(transaction: InventoryTransaction): List<Int> {
        val slots = transaction.actions
            .filter { it.source == InventoryAction.CONTAINER && it.windowId == INVENTORY_WINDOW && it.slot in 0 until inventory.items.size }
            .map { it.slot }
            .distinct()
        if (slots.isEmpty()) return slots
        stackRequests.rememberLegacy(transaction.legacyRequestId, slots)
        send(*slots.map(::slotOf).toTypedArray())
        return slots
    }

    /**
     * Throws items from one of the player's slots, as pressing Q outside
     * the inventory screen does: one item, or the whole stack with Ctrl. On
     * mobile, the slot needn't be the one held. The client sends it as two
     * slot changes it has already made, the items leaving the slot and going
     * into the world, rather than as an item stack request. Kore throws them
     * if what it has in the slot is what the client had there. Either way,
     * the client hears what the slot holds now, which puts back a drop Kore
     * refused.
     */
    private fun onDropFromSlot(actions: List<InventoryAction>) {
        val drop = actions.singleOrNull { it.source == InventoryAction.WORLD && it.slot == InventoryAction.DROP_SLOT }
        val from = actions.singleOrNull { it.source == InventoryAction.CONTAINER && it.windowId == INVENTORY_WINDOW }
        if (actions.size != 2 || drop == null || from == null || from.slot !in 0 until inventory.items.size) {
            log.debug("Ignored a transaction of {} from {}", actions, player?.displayName)
            return
        }
        val there = inventory.items[from.slot]
        val count = drop.after.count
        // The client's stack must be Kore's: the same item, and as many of it.
        val same = there != null && there.stack.item.runtimeId == from.before.runtimeId && there.stack.count == from.before.count
        if (same && count in 1..there.stack.count && gameMode != GameMode.SPECTATOR) {
            inventory.remove(from.slot, count)
            throwItem(there.stack.copy(count = count))
        } else {
            log.debug("Refused {} dropping {} of {} from slot {}", player?.displayName, count, there?.stack?.item?.name, from.slot)
        }
        send(slotOf(from.slot))
        if (stopUsingWhatsGone()) send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
    }

    /**
     * The player using their item, at the client's [tick] when it came in
     * their input, in a transaction the client names the stacks it changes
     * by, [legacyRequestId], if it isn't 0.
     */
    private fun onItemUse(use: ItemUse, tick: Long? = null, legacyRequestId: Int = 0) {
        when (use.action) {
            ItemUseAction.PLACE -> onClick(use)
            ItemUseAction.DESTROY -> onBreak(use.position, creativeOnly = false, tick)
            ItemUseAction.USE -> useInAir(use, tick, legacyRequestId)
            // Attacking with an item is for later.
            ItemUseAction.USE_AS_ATTACK -> {}
        }
    }

    /**
     * The player using what they hold in the air. Armour goes on, swapping
     * places with what they wore there, as the client has it already, naming
     * the piece it put on by [legacyRequestId]. An empty map becomes a map of
     * the square of the world they're in, which they draw as they hold it,
     * and an empty locator map a locator map, in creative too. With more than
     * one empty map, the map goes among their items, or drops at their feet
     * if there's no room. Food is eaten, as [eatFrom] has it, by the client's
     * [tick], snowballs, eggs and ender pearls are thrown, and a bow drawn.
     */
    private fun useInAir(use: ItemUse, tick: Long?, legacyRequestId: Int) {
        holdUsedSlot(use.hotbarSlot)
        val held = hand[handSlot]?.takeIf { (offhandInUse || use.hotbarSlot == heldSlot) && it.stack.item.runtimeId == use.heldItem } ?: return
        if (gameMode == GameMode.SPECTATOR) return
        // Plugins hear of it, and can stop it: the client's shown the items it may have used, or worn, as they are.
        val item = PluginItem(held.stack.item.name, held.stack.count, held.stack.customName)
        if (!events.usingItem(this, item)) return showAllItems()
        useHeld(held, tick, legacyRequestId)
        events.usedItem(this, item)
    }

    /** What the player holds, [held], used in the air, as [useInAir] has it. */
    private fun useHeld(held: SlotStack, tick: Long?, legacyRequestId: Int) {
        if (boostMount(held.stack.item.name)) return
        armourSlotFor(held.stack.item.name)?.let { return putOn(it, held, legacyRequestId) }
        held.stack.item.food?.let { return eatFrom(held, it, tick ?: aliveTicks.toLong()) }
        ProjectileKind.thrownFrom(held.stack.item.name)?.let { return throwHeld(it) }
        if (held.stack.item.name == FISHING_ROD) return useRod()
        if (held.stack.item.name == BOW || held.stack.item.name == TRIDENT) return draw(held)
        KineticWeapon.of(held.stack.item.components)?.let { return raiseSpear(it) }
        if (held.stack.item.name == CROSSBOW) return useCrossbow(held)
        if (held.stack.item.name == FIREWORK_ROCKET) return boostGlide(held)
        if (held.stack.item.name != EMPTY_MAP) return
        val blank = game.items.of(FILLED_MAP) ?: return
        val map = world.maps.start(floor(position.x).toInt(), floor(position.z).toInt(), showsPlayers = held.stack.aux == LOCATOR)
        val drawn = blank.showing(map)
        world.drawMap(map, position.x, position.z, game.traits)
        swapHeld(drawn)
        // As BDS, a map made sounds as one taken from a cartography table, at the eyes.
        showAround(position.toBlockPos(), LevelSoundEvent(MAP_MADE, position, -1))
        log.debug("{} started map {}, around {}, {}", player?.displayName, map.id, map.centreX, map.centreZ)
    }

    /**
     * Throws one of what the player holds, as [kind], from their eyes the
     * way they look, a potion a little above it, as fast as its kind flies,
     * carrying the player's own movement with it, but up and down only while
     * they're off the ground, as the game has it, so one thrown down as they
     * fall outruns them. Nothing's thrown with projectiles switched off, or
     * while they're still waiting to throw another of its kind, as after an
     * ender pearl, which they then wait a moment to throw again. Everyone
     * around hears it.
     */
    private fun throwHeld(kind: ProjectileKind) {
        if (!world.features.projectiles) return
        val held = heldStack ?: return
        val cooldown = kind.cooldown
        if (cooldown != null && (cooldowns[cooldown.category] ?: 0) > aliveTicks) return
        val way = throwVector(yaw, pitch, kind.tilt)
        val from = eyes()
        val falling = if (onGround) 0f else delta.y
        val thrown = world.spawnProjectile(
            kind, entityId, Vec3(from.x, from.y - kind.drop, from.z),
            Vec3(way.x * kind.speed + delta.x, way.y * kind.speed + falling, way.z * kind.speed + delta.z), item = held.copy(count = 1).takeIf { kind.thrownPotion },
        )
        if (cooldown != null) {
            cooldowns[cooldown.category] = aliveTicks + cooldown.ticks
            send(PlayerStartItemCooldown(cooldown.category, cooldown.ticks))
        }
        if (!creative) takeFromHand()
        // What's thrown makes the sound, its own since 1.26.60, a snowball's whoosh, an ice ball's crackle, from the thrower's hand. As the player's,
        // the client plays an eye of ender's launch.
        val facing = Math.toRadians(yaw.toDouble())
        val hand = Vec3((from.x - sin(facing) * THROW_SOUND_AHEAD).toFloat(), from.y - THROW_SOUND_DROP, (from.z + cos(facing) * THROW_SOUND_AHEAD).toFloat())
        showAround(hand.toBlockPos(), LevelSoundEvent(LevelSoundEvent.THROW, hand, -1, entityType = kind.entity, entityId = thrown.id))
        log.debug("{} threw {}", name, kind.name.lowercase())
    }

    /**
     * The player starting to draw back the bow or trident they hold, [held],
     * unless projectiles are switched off, they've no arrow to shoot from a
     * bow, outside creative, or the trident's worn to its last use. The
     * client goes on asking while they hold use down, which doesn't start it
     * over.
     */
    private fun draw(held: SlotStack) {
        if (!world.features.projectiles) return
        val bow = held.stack.item.name == BOW
        if (bow && !creative && arrowToShoot() == null) return
        if (!bow && held.stack.damage >= held.stack.item.maxDurability - 1) return
        if (drawing?.let { it.slot == handSlot && it.offhand == offhandInUse } != true) drawing = Drawing(handSlot, aliveTicks, offhandInUse)
    }

    /**
     * The player raising the spear they hold to charge with it, as the
     * game's item use copies its `minecraft:kinetic_weapon` onto them, the
     * creative reach in creative. Holding use doesn't start it over.
     */
    private fun raiseSpear(weapon: KineticWeapon) {
        if (!world.features.combat || spear != null && spearSlot == heldSlot) return
        spear = KineticCharge(weapon, 1f, creative)
        spearSlot = heldSlot
    }

    /**
     * The player's spear charge for the tick, as Basalt ports the game's
     * DealKineticDamageSystem: past its delay, every mob, and every player
     * with PvP on, that the segment of their look from the near to the far
     * reach passes through, boxes grown by the margin and short of the
     * first block, may be dismounted, hit and pushed by how fast the player
     * closes on them along their look. A hit is the player's attack with
     * the closing speed's damage on top, Strength, Weakness and Sharpness
     * counted; it tires them and wears the spear, outside creative.
     */
    internal fun chargeTick(players: Collection<Session>) {
        val charge = spear ?: return
        if (dead || gameMode == GameMode.SPECTATOR) {
            spear = null
            return
        }
        if (charge.active) {
            val eye = eyes()
            val look = lookOf(pitch, yaw)
            val (near, far) = charge.reach
            val from = floatArrayOf(eye.x + look[0] * near, eye.y + look[1] * near, eye.z + look[2] * near)
            val to = floatArrayOf(eye.x + look[0] * far, eye.y + look[1] * far, eye.z + look[2] * far)
            val moved = floatArrayOf(delta.x, delta.y, delta.z)
            val speed = speedAlong(moved, look)
            val margin = charge.weapon.margin
            fun enters(low: FloatArray, high: FloatArray) =
                segmentEnters(from, to, FloatArray(3) { low[it] - margin }, FloatArray(3) { high[it] + margin })?.let { t -> Vec3(from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t, from[2] + (to[2] - from[2]) * t) }
            if (world.features.mobs) for (mob in world.mobs.toList()) {
                if (mob.dead || mob.id !in shownMobs || !charge.mayHit(mob.id)) continue
                val b = mob.mover.bounds()
                val entry = enters(floatArrayOf(b[0], b[1], b[2]), floatArrayOf(b[3], b[4], b[5])) ?: continue
                val outcome = charge.outcome(speed, speed - speedAlong(mob.mover.velocity, look), mob.vehicleId != null)
                if (!outcome.any || !world.clearBetween(eye, entry)) continue
                spearMob(mob, outcome)
                charge.hit(mob.id)
            }
            if (world.features.combat && world.rules.pvp) for (other in players) {
                if (other === this || !other.isInGame || other.dead || other.gameMode == GameMode.SPECTATOR || other.entityId !in shownPlayers) continue
                if (!charge.mayHit(other.entityId)) continue
                val f = other.feet
                val half = PLAYER_WIDTH / 2f
                val entry = enters(floatArrayOf(f.x - half, f.y, f.z - half), floatArrayOf(f.x + half, f.y + other.playerHeight(), f.z + half)) ?: continue
                val outcome = charge.outcome(speed, speed - speedAlong(floatArrayOf(other.delta.x, other.delta.y, other.delta.z), look), other.riding != null)
                if (!outcome.any || !world.clearBetween(eye, entry)) continue
                spearPlayer(other, outcome)
                charge.hit(other.entityId)
            }
        }
        charge.ticks++
        if (charge.done) spear = null
    }

    /** The damage of a spear charge's hit: the player's attack, with the closing speed's [bonus], Strength, Weakness and Sharpness. */
    private fun chargeDamage(bonus: Float, held: ItemStack?) =
        withStrength(1f + bonus, effects.level(Effect.STRENGTH), effects.level(Effect.WEAKNESS)) + sharpnessDamage(held)

    /** The player's charge hitting [mob]. */
    private fun spearMob(mob: Mob, outcome: KineticOutcome) {
        if (outcome.dismount) mob.vehicleId?.let(world::mobWith)?.seats?.remove(mob.id)
        val held = heldStack
        val fresh = !mob.inGrace
        val news = mutableListOf<MobNews>()
        val hurt = outcome.damage?.let { bonus ->
            mob.hurt(chargeDamage(bonus, held), news, byPlayer = true, attacker = entityId).also {
                hurtMob = mob.id
                mobHits++
                showAround(mob.position.toBlockPos(), LevelSoundEvent(if (it) ATTACK_STRONG else ATTACK_NO_DAMAGE, mob.eyes, -1, entityType = PLAYER_ENTITY))
            }
        }
        viewers().showMobNews(news)
        if (outcome.knockback && fresh && hurt != false) mob.pushed(feet, meleePush(held?.levelOf(KNOCKBACK) ?: 0, false))
        log.debug("{} speared a {}{}", name, mob.kind.title, outcome.damage?.let { ", for $it more" }.orEmpty())
        chargeHit(held)
    }

    /** The player's charge hitting [target], another player. */
    private fun spearPlayer(target: Session, outcome: KineticOutcome) {
        if (outcome.dismount && target.riding != null) target.leaveVehicle(land = true)
        val held = heldStack
        val fresh = !target.vitals.inGrace
        val hurt = outcome.damage?.let { bonus ->
            target.hurt(chargeDamage(bonus, held), DamageCause.ATTACK, by = this, weapon = held).also {
                showAround(target.feet.toBlockPos(), LevelSoundEvent(if (it) ATTACK_STRONG else ATTACK_NO_DAMAGE, target.eyes(), -1, entityType = PLAYER_ENTITY))
            }
        }
        if (outcome.knockback && fresh && hurt != false) target.knockBack(feet, meleePush(held?.levelOf(KNOCKBACK) ?: 0, false))
        log.debug("{} speared {}{}", name, target.name, outcome.damage?.let { ", for $it more" }.orEmpty())
        chargeHit(held)
    }

    /** A charge's hit tires the player and wears the spear, outside creative. */
    private fun chargeHit(held: ItemStack?) {
        exhaust(ATTACK_EXHAUSTION)
        if (!creative && held != null) wearHeld(wearFromHitting(held.item.name), unforeseen = true)
    }

    /** Whether the player's in water or out in the rain, where Impaling hurts them more and Riptide launches them. */
    private val inWaterOrRain get() = world.isWet(feet.toBlockPos()) || world.isWet(position.toBlockPos()) || world.rainingAt(position.toBlockPos())

    /**
     * Throws the trident the player [drawn] back, as they let go: unless
     * they let go too soon, it flies from a little below their eyes, the way
     * they look, worn a use, leaving their hand, but in creative, where it
     * stays. A trident with Riptide isn't thrown, but launches them, in
     * water or rain, which their client does itself, and wears it nothing,
     * as it does in Java. Everyone around hears it.
     */
    private fun throwTrident(drawn: Drawing) {
        val held = hand[drawn.slot]?.takeIf { drawn.slot == handSlot && it.stack.item.name == TRIDENT } ?: return
        if (aliveTicks - drawn.since < TRIDENT_CHARGE_TICKS) return
        val riptide = held.stack.levelOf(RIPTIDE)
        if (riptide > 0) {
            if (!inWaterOrRain) return
            showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.TRIDENT_RIPTIDE[minOf(riptide, 3) - 1], position, -1))
            log.debug("{} spun off by Riptide {}", name, riptide)
            return
        }
        val trident = if (creative) held.stack else held.stack.worn(1) ?: return
        val look = lookVector(yaw, pitch)
        val from = eyes()
        world.spawnProjectile(
            ProjectileKind.TRIDENT, entityId, Vec3(from.x, from.y - ProjectileKind.TRIDENT.drop, from.z),
            Vec3(look.x * TRIDENT_SPEED, look.y * TRIDENT_SPEED, look.z * TRIDENT_SPEED), item = trident, fromCreative = creative,
        )
        if (!creative) {
            hand[handSlot] = null
            send(handShown())
        }
        showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.TRIDENT_THROW, position, -1))
        log.debug("{} threw their trident", name)
    }

    /**
     * The player using the crossbow they hold, [held], unless projectiles
     * are switched off: one that's loaded fires, straight away, and one
     * that isn't starts loading, unless they've no arrow, or firework rocket
     * in their offhand, outside creative. While it loads, the client goes on asking once each time a
     * load would have finished, and the first to come once it has, loads
     * it. Held down after firing, the client starts it loading again a
     * moment later.
     */
    private fun useCrossbow(held: SlotStack) {
        if (!world.features.projectiles) return
        if (held.stack.nbt.containsKey(CHARGED_ITEM)) return fireCrossbow(held)
        val started = loading?.takeIf { it.slot == handSlot && it.offhand == offhandInUse }
        val quickCharge = held.stack.levelOf(QUICK_CHARGE)
        if (started == null) {
            if (!creative && crossbowAmmo() == null) return
            loading = Drawing(handSlot, aliveTicks, offhandInUse)
            send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
            val sound = if (quickCharge > 0) LevelSoundEvent.CROSSBOW_QUICK_CHARGE_START else LevelSoundEvent.CROSSBOW_LOADING_START
            showAround(position.toBlockPos(), LevelSoundEvent(sound, position, -1))
        } else if (aliveTicks - started.since >= crossbowChargeTicks(quickCharge) - CROSSBOW_CHARGE_SLACK) {
            loadCrossbow(held)
        }
    }

    /**
     * Sounds the crossbow the player's loading partway through, for everyone
     * around to hear, as Quick Charge has it, and loads it once they've held
     * it long enough, telling the client it's done using it, as Mojang's
     * server does: the client doesn't use it again to say so. Run once a tick.
     */
    private fun tickLoading() {
        val started = loading ?: return
        withHand(started.offhand) { tickLoading(started) }
    }

    private fun tickLoading(started: Drawing) {
        val held = hand[started.slot]?.takeIf { started.slot == handSlot && it.stack.item.name == CROSSBOW } ?: return
        val quickCharge = held.stack.levelOf(QUICK_CHARGE)
        val drawn = aliveTicks - started.since
        if (drawn >= crossbowChargeTicks(quickCharge)) return loadCrossbow(held, completed = true)
        if (drawn != crossbowMiddleTick(quickCharge)) return
        val sound = if (quickCharge > 0) LevelSoundEvent.CROSSBOW_QUICK_CHARGE_MIDDLE else LevelSoundEvent.CROSSBOW_LOADING_MIDDLE
        showAround(position.toBlockPos(), LevelSoundEvent(sound, position, -1))
    }

    /**
     * Loads the crossbow the player lets go of, if they held it about long
     * enough: the client lets go as it finishes loading by its own count,
     * which can come a tick or two before the server's.
     */
    private fun loadOnRelease() {
        val started = loading ?: return
        val held = hand[started.slot]?.takeIf { started.slot == handSlot && it.stack.item.name == CROSSBOW } ?: return
        if (aliveTicks - started.since >= crossbowChargeTicks(held.stack.levelOf(QUICK_CHARGE)) - CROSSBOW_CHARGE_SLACK) loadCrossbow(held, completed = true)
    }

    /**
     * Loads the crossbow the player holds, [held], with the arrow they'd
     * shoot, or the firework rocket in their offhand, which it uses up,
     * outside creative, where it's a plain arrow if they have neither. The client hears all of it together, and nothing of
     * what it holds after: the arrow gone, the crossbow loaded, under its
     * stack's own ID, that it's done charging, and that the player's no
     * longer using it. Hearing of it otherwise, it takes the crossbow up
     * again while use is held down, and draws it back again. Everyone around
     * hears it load. Loaded as the player held it [completed], the client
     * hears it's done using it, too.
     */
    private fun loadCrossbow(held: SlotStack, completed: Boolean = false) {
        loading = null
        val loaded = crossbowAmmo()
        val arrow = loaded?.let { (container, slot) -> container[slot] }
        val ammo = arrow?.stack?.copy(count = 1) ?: game.items.of(ARROW)?.takeIf { creative } ?: return
        val packets = mutableListOf<ServerPacket>()
        if (!creative && loaded != null && arrow != null) {
            val (container, slot, window) = loaded
            packets += replaceSlot(container, slot, window, arrow.stack.copy(count = arrow.stack.count - 1).takeIf { it.count > 0 })
        }
        val charged = NbtMap.builder().putString("Name", ammo.item.name).putByte("Count", 1).putShort("Damage", ammo.aux.toShort()).putByte("WasPickedUp", 0)
            .apply { if (ammo.nbt.isNotEmpty()) putCompound("tag", ammo.nbt) }.build()
        hand[handSlot] = held.copy(stack = held.stack.copy(nbt = held.stack.nbt.toBuilder().putCompound(CHARGED_ITEM, charged).build()))
        packets += handShown()
        packets += ActorEvent(entityId, ActorEvent.FINISHED_CHARGING_ITEM, 0)
        if (completed) packets += CompletedUsingItem(held.stack.item.runtimeId, CompletedUsingItem.LOADED_CROSSBOW)
        packets += SetActorData(entityId, listOf(flagsItem(playerFlags())))
        send(*packets.toTypedArray())
        heldShown = true
        val sound = if (held.stack.levelOf(QUICK_CHARGE) > 0) LevelSoundEvent.CROSSBOW_QUICK_CHARGE_END else LevelSoundEvent.CROSSBOW_LOADING_END
        showAround(position.toBlockPos(), LevelSoundEvent(sound, position, -1))
        log.debug("{} loaded their crossbow with {}", name, ammo.item.name)
    }

    /**
     * Fires the crossbow the player holds, [held]: its arrow, critical, from
     * a little below their eyes, the way they look, and with Multishot, two
     * more either side, which can't be picked up again, and with Piercing,
     * through as many more as its level. A firework rocket flies off from a
     * little lower, much slower, to burst once it's flown, and Multishot
     * fires two more of it. It wears for
     * each arrow, and three times as much for each rocket, under the same
     * stack ID, as the use that fired it is answered, and everyone around
     * hears it.
     */
    private fun fireCrossbow(held: SlotStack) {
        val crossbow = held.stack
        val ammo = crossbow.nbt.getCompound(CHARGED_ITEM)
        val potion = ammo.getShort("Damage").toInt().takeIf { it > 0 }?.minus(1)
        val rocket = game.items.of(FIREWORK_ROCKET)?.takeIf { ammo.getString("Name") == FIREWORK_ROCKET }?.copy(nbt = ammo.getCompound("tag", NbtMap.EMPTY))
        val turns = if (crossbow.levelOf(MULTISHOT) > 0) listOf(0f, -MULTISHOT_SPREAD, MULTISHOT_SPREAD) else listOf(0f)
        val from = eyes()
        for (turn in turns) {
            val look = lookVector(yaw + turn, pitch)
            if (rocket != null) {
                launchRocket(rocket, Vec3(from.x, from.y - FIREWORK_DROP, from.z), Vec3(look.x * CROSSBOW_FIREWORK_SPEED, look.y * CROSSBOW_FIREWORK_SPEED, look.z * CROSSBOW_FIREWORK_SPEED))
                continue
            }
            val shot = ArrowShot(ARROW_DAMAGE, critical = true, returned = !creative && turn == 0f, potion = potion, piercing = crossbow.levelOf(PIERCING))
            world.spawnProjectile(
                ProjectileKind.ARROW, entityId, Vec3(from.x, from.y - ProjectileKind.ARROW.drop, from.z),
                Vec3(look.x * CROSSBOW_SPEED, look.y * CROSSBOW_SPEED, look.z * CROSSBOW_SPEED), shot,
            )
        }
        val unloaded = crossbow.copy(nbt = crossbow.nbt.toBuilder().apply { remove(CHARGED_ITEM) }.build())
        val worn = if (creative) unloaded else unloaded.worn(turns.size * if (rocket != null) CROSSBOW_FIREWORK_WEAR else 1)
        hand[handSlot] = worn?.let { held.copy(stack = it) }
        if (worn == null) showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.BREAK, position, -1))
        showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.CROSSBOW_SHOOT, position, -1))
        log.debug("{} fired their crossbow", name)
    }

    /**
     * Sends the firework rocket [rocket] off from [at], moving at
     * [velocity], as the player's, to fly its fuse and burst, climbing, if
     * it [climbs]. Everyone around hears it go.
     */
    private fun launchRocket(rocket: ItemStack, at: Vec3, velocity: Vec3, climbs: Boolean = false) {
        world.spawnProjectile(ProjectileKind.FIREWORK, entityId, at, velocity, item = rocket, fuse = fireworkFuse(rocket, game.random), climbs = climbs)
        showAround(at.toBlockPos(), LevelSoundEvent(LevelSoundEvent.LAUNCH, at, -1, entityType = ProjectileKind.FIREWORK.entity))
    }

    /**
     * Launches the firework rocket the player holds, [held], from where they
     * clicked the block at [pos], a little off its [face], to climb, faster
     * and faster, and burst, drifting a little either way across. Outside
     * creative, it's used up.
     */
    private fun launchFirework(use: ItemUse, pos: BlockPos, face: Face, held: ItemStack): ItemUsedOn {
        val click = use.clickPosition
        val at = Vec3(pos.x + click.x + face.dx * LAUNCH_OFF, pos.y + click.y + face.dy * LAUNCH_OFF, pos.z + click.z + face.dz * LAUNCH_OFF)
        fun drift() = ((Random.nextDouble() - Random.nextDouble()) * LAUNCH_DRIFT).toFloat()
        launchRocket(held.copy(count = 1), at, Vec3(drift(), ROCKET_START, drift()), climbs = true)
        return ItemUsedOn(emptyList(), held = HeldAfter.USED_UP)
    }

    /**
     * A firework rocket, [held], used in the air: while the player glides,
     * it speeds them on for as long as it would fly, which their client
     * does, told how long, and outside creative it's used up. Not gliding,
     * it does nothing.
     */
    private fun boostGlide(held: SlotStack) {
        if (!gliding) return
        val fuse = fireworkFuse(held.stack, game.random)
        send(MovementEffectPacket(ProtocolTypes.ActorRuntimeID(entityId), GLIDE_BOOST, fuse, ProtocolTypes.PlayerInputTick(inputTick)))
        if (!creative) takeFromHand()
        val at = feet
        showAround(at.toBlockPos(), LevelSoundEvent(LevelSoundEvent.LAUNCH, at, -1, entityType = ProjectileKind.FIREWORK.entity))
        log.debug("{} boosted their glide with a firework rocket, for {} ticks", name, fuse)
    }

    /** Where what a crossbow the player holds would load is: a firework rocket in their offhand, or else the arrow they'd shoot, as its container, slot and window. */
    private fun crossbowAmmo(): Triple<Container, Int, Int>? {
        if (inventory.offhand[0]?.stack?.item?.name == FIREWORK_ROCKET) return Triple(inventory.offhand, 0, OFFHAND_WINDOW)
        return arrowToShoot()
    }

    /** Where the arrow the player would shoot is: in their offhand, or else the first slot of their items with one, as its container, slot and window. */
    private fun arrowToShoot(): Triple<Container, Int, Int>? {
        if (inventory.offhand[0]?.stack?.item?.name == ARROW) return Triple(inventory.offhand, 0, OFFHAND_WINDOW)
        val slot = (0 until inventory.items.size).firstOrNull { inventory.items[it]?.stack?.item?.name == ARROW } ?: return null
        return Triple(inventory.items, slot, INVENTORY_WINDOW)
    }

    /**
     * Looses an arrow from the bow the player [drawn], as they let go: from
     * a little below their eyes, the way they look, as fast as how far they
     * drew it, unless they let go too soon, or it's left their hand. A bow
     * drawn all the way shoots a critical arrow. Power makes it hurt more,
     * Punch knock back further and Flame burn, and Infinity keeps a plain
     * arrow from being used up, as creative does any, though neither's can
     * be picked up again. The bow wears, and everyone around hears it.
     */
    private fun loose(drawn: Drawing) {
        val bow = hand[drawn.slot]?.stack?.takeIf { drawn.slot == handSlot && it.item.name == BOW } ?: return
        val force = bowForce(aliveTicks - drawn.since) ?: return
        val loaded = arrowToShoot()
        val arrow = loaded?.let { (container, slot) -> container[slot] }
        if (arrow == null && !creative) return
        val potion = arrow?.stack?.aux?.takeIf { it > 0 }?.minus(1)
        val spared = creative || (bow.levelOf(INFINITY) > 0 && potion == null)
        val shot = ArrowShot(
            ARROW_DAMAGE + powerDamage(bow.levelOf(POWER)), critical = force >= 1f, punch = bow.levelOf(PUNCH), burns = bow.levelOf(FLAME) > 0,
            returned = !spared, potion = potion,
        )
        val look = lookVector(yaw, pitch)
        val speed = force * BOW_SPEED
        val from = eyes()
        world.spawnProjectile(ProjectileKind.ARROW, entityId, Vec3(from.x, from.y - ProjectileKind.ARROW.drop, from.z), Vec3(look.x * speed, look.y * speed, look.z * speed), shot)
        if (!spared && loaded != null && arrow != null) {
            val (container, slot, window) = loaded
            send(replaceSlot(container, slot, window, arrow.stack.copy(count = arrow.stack.count - 1).takeIf { it.count > 0 }))
        }
        if (!creative) wearHeld(1, unforeseen = true)
        showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.BOW, position, -1))
        log.debug("{} shot an arrow, at {} force{}", name, force, if (shot.critical) ", critically" else "")
    }

    /**
     * The player eating or drinking [food], [held], as the client says, by
     * its [tick]: the first use starts them eating, unless their food bar's
     * full and it isn't a food they can always eat, though in creative and
     * in peace any food can be eaten whenever, or they're still waiting to
     * eat another of its kind. Once it's taken as long as the food takes,
     * the next use finishes it, and starts on the next of it while they
     * hold the button down. Nothing's eaten with food switched off.
     */
    private fun eatFrom(held: SlotStack, food: Food, tick: Long) {
        if (!world.features.food) return
        val meal = eating
        if (meal == null || meal.slot != handSlot || meal.offhand != offhandInUse || meal.item != held.stack.item.name) {
            if (eatsOnlyHungry() && hunger.full && !food.canAlwaysEat) return
            if (food.cooldown?.let { (cooldowns[it.category] ?: 0) > aliveTicks } == true) return
            eating = Eating(handSlot, held.stack.item.name, tick, offhandInUse)
            return
        }
        if (tick - meal.since < food.ticks - EATING_SLACK) return
        eating = null
        eat(held, food)
        // Holding the button down, the client goes straight on to the next of them, if there is one, and
        // the use that finishes that is the next it sends. Its wait between chorus fruit doesn't stop it.
        if (!dead && hand[handSlot]?.stack?.item?.name == meal.item) eating = Eating(handSlot, meal.item, tick, offhandInUse)
    }

    /**
     * The player finishing [food], [held]: it fills their food bar, gives
     * its effects, each by its chance, cures what it cures, and does what
     * more it does, like a potion's effects, then it's gone from their
     * hand, but in creative, leaving what it leaves, like a bowl or a glass
     * bottle. Their wait for another of its kind starts. Food makes them
     * burp, for everyone around to hear, and a drink doesn't.
     */
    private fun eat(held: SlotStack, food: Food) {
        if (food.feeds) hunger.eat(food.nutrition, food.saturationModifier)
        for (effect in food.effects) {
            if (Random.nextFloat() < effect.chance) giveEffect(EffectLevel(effect.effect, effect.amplifier), effect.seconds * TICKS_PER_SECOND, ambient = false)
        }
        food.cures.forEach { takeEffects(it) }
        val aux = held.stack.aux
        when (food.action) {
            FoodAction.CHORUS_TELEPORT -> chorusTeleport()
            FoodAction.SUSPICIOUS_STEW -> suspiciousStewEffect(aux)?.let { (effect, ticks) -> giveEffect(EffectLevel(effect), ticks, ambient = false) }
            FoodAction.POTION -> potionEffects(aux).forEach { giveEffect(it.level, it.ticks, ambient = false) }
            FoodAction.MILK -> takeEffects()
            FoodAction.OMINOUS -> giveEffect(EffectLevel(Effect.BAD_OMEN, aux.coerceIn(0, MAX_OMINOUS_AMPLIFIER)), OMINOUS_TICKS, ambient = false)
            null -> {}
        }
        food.cooldown?.let {
            cooldowns[it.category] = aliveTicks + it.ticks
            send(PlayerStartItemCooldown(it.category, it.ticks))
        }
        if (!creative) {
            val leaves = food.leaves?.let { game.items.of(it) }
            if (leaves != null) swapHeld(leaves) else takeFromHand()
        }
        if (food.feeds) showAround(position.toBlockPos(), LevelSoundEvent(BURP, position, -1))
        sendHunger()
        log.debug("{} ate {}, and has {} food and {} saturation", name, held.stack.item.name, hunger.food, hunger.saturation)
    }

    /** Whether the player only eats while they're hungry: in survival or adventure, but not in peace. */
    private fun eatsOnlyHungry() = (gameMode == GameMode.SURVIVAL || gameMode == GameMode.ADVENTURE) && world.difficulty != Difficulty.PEACEFUL

    /**
     * The player clicking the cake [cake]: a candle in hand goes on top of
     * it while it's whole, if they can build, a lit candle on it goes out,
     * and otherwise they eat a slice of it. Flint and steel or a fire charge
     * lights a candle on it instead, as [useItemOn] has it. Everyone with
     * the chunk sees and hears it. Returns whether anything happened.
     */
    private fun useCake(use: ItemUse, cake: BlockState): Boolean {
        if (use.hotbarSlot !in 0 until HOTBAR_SIZE || !inReach(use.position)) return false
        holdUsedSlot(use.hotbarSlot)
        val held = hand[handSlot]?.stack?.item?.name.takeIf { use.heldItem != 0 }
        if (cake.hasCandle && (held == FLINT_AND_STEEL || held == FIRE_CHARGE)) return false
        val candle = held?.takeIf { isCandle(it) && canBuild() }
        val used = candle?.let { world.putCandleOn(use.position, cake, it) } ?: world.putOutCandle(use.position, cake) ?: return eatCake(use, cake)
        showUsed(used, use.position)
        log.debug("{} used {} on {} at {}", player?.displayName, held ?: "their hand", cake.name, use.position)
        return true
    }

    /**
     * The player eating a slice of the cake they clicked, [cake], unless
     * food's switched off, or they're full and only eat while hungry. A
     * slice feeds them, a candle on it drops, and they burp, for everyone
     * around to hear. Returns whether they ate.
     */
    private fun eatCake(use: ItemUse, cake: BlockState): Boolean {
        if (!world.features.food || (eatsOnlyHungry() && hunger.full)) return false
        val used = world.biteCake(use.position, cake, game.items) ?: return false
        showUsed(used, use.position)
        hunger.eat(CAKE_NUTRITION, CAKE_SATURATION)
        sendHunger()
        showAround(position.toBlockPos(), LevelSoundEvent(BURP, position, -1))
        log.debug("{} ate cake at {}, and has {} food and {} saturation", name, use.position, hunger.food, hunger.saturation)
        return true
    }

    /**
     * Teleports the player somewhere near at random, as chorus fruit does:
     * up to eight blocks away each way, down onto whatever's under them
     * there, where they fit, trying sixteen times before giving up. Everyone
     * around both places hears it.
     */
    private fun chorusTeleport() {
        repeat(CHORUS_TRIES) {
            val x = feet.x + Random.nextFloat() * 2 * CHORUS_RANGE - CHORUS_RANGE
            val z = feet.z + Random.nextFloat() * 2 * CHORUS_RANGE - CHORUS_RANGE
            var below = BlockPos(floor(x).toInt(), (floor(feet.y).toInt() + Random.nextInt(-CHORUS_RANGE, CHORUS_RANGE + 1)).coerceIn(MIN_Y + 1, MAX_Y) - 1, floor(z).toInt())
            while (below.y > MIN_Y && world.collisionAt(below).isEmpty()) below = below.side(Face.DOWN)
            if (world.collisionAt(below).isEmpty()) return@repeat
            val to = Vec3(x, world.collisionAt(below).maxOf { it.max[1] }.toFloat(), z)
            if (!world.isClear(to, PLAYER_WIDTH, PLAYER_HEIGHT) || world.isWet(to.toBlockPos())) return@repeat
            showAround(position.toBlockPos(), LevelSoundEvent(TELEPORT_SOUND, position, -1))
            teleport(to, yaw, pitch)
            showAround(position.toBlockPos(), LevelSoundEvent(TELEPORT_SOUND, position, -1))
            return
        }
    }

    /**
     * Puts on the armour the player holds, [held], in the armour slot
     * [slot], and puts what they wore there in their hand. Until it hears
     * otherwise, the client names the piece it put on by [legacyRequestId].
     */
    private fun putOn(slot: Int, held: SlotStack, legacyRequestId: Int) {
        val worn = inventory.armour[slot]
        inventory.armour[slot] = held
        hand[handSlot] = worn
        if (legacyRequestId != 0) stackRequests.rememberLegacyAt(legacyRequestId, listOf(Location(inventory.armour, slot)))
        send(InventorySlot(slot, held.stack, held.id, ARMOUR_WINDOW))
        armourSound(held.stack.item.name, slot)
        log.debug("{} put on {}", player?.displayName, held.stack.item.name)
    }

    /**
     * The sound of [name] put on in the armour slot [slot], however it went
     * on, for everyone around to hear, as BDS plays it: where it goes, a
     * helmet just under the eyes, boots at the feet, the rest at the middle.
     */
    private fun armourSound(name: String, slot: Int) {
        val height = when (slot) {
            HEAD_SLOT -> position.y - HELMET_SOUND_DROP
            FEET_SLOT -> feet.y
            else -> feet.y + PLAYER_HEIGHT / 2
        }
        val at = Vec3(position.x, height, position.z)
        showAround(at.toBlockPos(), LevelSoundEvent(armourEquipSound(name), at, -1, PLAYER_ENTITY, entityId = entityId))
    }

    /**
     * The client picking the number of the locked copy of a map a
     * cartography table would make, as a glass pane goes in beside the map.
     * The copy is made then, for the client to show as what the table makes,
     * and to give the player if they take it.
     */
    private fun onLockedCopy(packet: MapCreateLockedCopy) {
        val map = world.maps[packet.mapId]?.takeIf { !it.locked } ?: return
        if (packet.copyId == 0L || packet.copyId == -1L || packet.copyId in world.maps) return
        val copy = map.lockedCopy(packet.copyId)
        world.maps.add(copy)
        lockedCopy = map.id to copy.id
        knownMaps += copy.id
        send(world.mapData(copy, copy.patch()))
    }

    /**
     * The client asking what a map shows, which it hears whole, and of every
     * change to it from then on. It learns of the maps it zooms out to with
     * it, and never asks about those, so it hears of their changes too.
     */
    private fun onMapInfoRequest(packet: MapInfoRequest) {
        val map = world.maps[packet.mapId] ?: return
        knownMaps += world.maps.lineage(map)
        send(world.mapData(map, map.patch()))
    }

    /** Sends [packets] about a map the client has asked about. */
    internal fun showMap(packets: List<ServerPacket>) = send(*packets.toTypedArray())

    /** Draws the maps the player holds, in either hand, as they go. Run once a tick. */
    fun drawHeldMaps() {
        if (!isInGame) return
        val held = listOfNotNull(inventory.items[heldSlot]?.stack?.mapId, inventory.offhand[0]?.stack?.mapId).distinct().mapNotNull(world.maps::get)
        held.forEach { world.drawMap(it, position.x, position.z, game.traits) }
    }

    /**
     * Gives the player [given] for [ticks], as a beacon or a potion does,
     * unless they have as much of it already. They see it start, or change.
     * Instant Health and Instant Damage heal or hurt them at once instead.
     * The client moves its player by its effects itself: Speed quickens
     * their walk, sprinting or not, which the walking speed Kore gives them
     * would undo.
     */
    internal fun giveEffect(given: EffectLevel, asked: Int, ambient: Boolean) {
        if (tookInstantly(given)) return
        val name = effectName(given.effect)
        // Plugins hear of it, and can change how long it lasts, or stop it.
        val ticks = name?.let { events.addingEffect(this, it, given.amplifier, asked) ?: return } ?: asked
        val had = effects[given.effect] != null
        val visible = effects.visible()
        if (!effects.give(given, ticks, ambient)) return
        send(MobEffect(entityId, if (had) MobEffect.MODIFY else MobEffect.ADD, given.effect, given.amplifier, ticks, ambient))
        if (effects.visible() != visible) send(visibleEffects())
        effectStarted(given)
        name?.let { events.addedEffect(this, it, given.amplifier, ticks) }
    }

    /** The effect numbered [effect], by its name with the game's namespace, as Script API names effects. */
    private fun effectName(effect: Int) = EFFECT_KINDS.find { it.id == effect }?.let { "minecraft:${it.name}" }

    /**
     * Gives the player [given] for [ticks], or for ever, for
     * [INFINITE_EFFECT], whatever they had of it, as `/effect` does, its
     * [particles] showing or not. They see it start, or change. Instant
     * Health and Instant Damage heal or hurt them at once, and are gone.
     */
    fun setEffect(given: EffectLevel, asked: Int, particles: Boolean) {
        if (tookInstantly(given)) return
        val name = effectName(given.effect)
        val ticks = name?.let { events.addingEffect(this, it, given.amplifier, asked) ?: return } ?: asked
        val had = effects[given.effect] != null
        effects.set(given, ticks, particles)
        send(MobEffect(entityId, if (had) MobEffect.MODIFY else MobEffect.ADD, given.effect, given.amplifier, ticks, particles = particles), visibleEffects())
        effectStarted(given)
        name?.let { events.addedEffect(this, it, given.amplifier, ticks) }
    }

    /**
     * Heals or hurts the player at once, for Instant Health or Instant
     * Damage, [given], [share] as strongly as drinking it, rounded to the
     * nearest point, as a splash further off is, the hurt by [by], if they
     * threw it. Returns whether it was one of them.
     */
    private fun tookInstantly(given: EffectLevel, share: Double = 1.0, by: Session? = null): Boolean {
        // Doubling a level at a time, as far as a number goes.
        val strength = 1 shl minOf(given.amplifier, MAX_DOUBLINGS)
        fun shared(amount: Float) = floor(share * amount * strength + 0.5).toFloat()
        when (given.effect) {
            Effect.INSTANT_HEALTH -> shared(INSTANT_HEALTH).takeIf { it > 0 }?.let { heal(it, "Heal") }
            Effect.INSTANT_DAMAGE -> shared(INSTANT_DAMAGE).takeIf { it > 0 }?.let { hurt(it, DamageCause.MAGIC, by = by) }
            else -> return false
        }
        return true
    }

    /**
     * The player splashed by the potion numbered [potion], thrown by
     * [thrower], [share] of the way in from four blocks off to where it
     * burst, or right on them: each effect of it lasts that share of as long
     * as drinking it would, if that's longer than a second, and an instant
     * one is that share as strong. Another player's Instant Damage does
     * nothing while the pvp rule says no. A potion of no effects, like water,
     * puts out their fire.
     */
    internal fun splashedBy(potion: Int, share: Double, thrower: Session?) {
        if (isPlainPotion(potion)) return extinguish()
        val harmless = thrower != null && thrower !== this && !world.rules.pvp
        for (effect in potionEffects(potion)) {
            if (effect.level.effect == Effect.INSTANT_DAMAGE && harmless) continue
            if (tookInstantly(effect.level, share, thrower)) continue
            val ticks = (share * effect.ticks + 0.5).toInt()
            if (ticks > SPLASH_LEAST_TICKS) giveEffect(effect.level, ticks, ambient = false)
        }
    }

    /**
     * The player reached by a cloud of the potion numbered [potion], left by
     * [owner]: each effect of it lasts a quarter as long as drinking it
     * would, and an instant one is half as strong. Another player's Instant
     * Damage does nothing while the pvp rule says no. A cloud of a potion of
     * no effects, like water, puts out their fire.
     */
    internal fun cloudedBy(potion: Int, owner: Session?) {
        if (isPlainPotion(potion)) return extinguish()
        val harmless = owner != null && owner !== this && !world.rules.pvp
        for (effect in potionEffects(potion)) {
            if (effect.level.effect == Effect.INSTANT_DAMAGE && harmless) continue
            if (tookInstantly(effect.level, CLOUD_INSTANT_SHARE, owner)) continue
            giveEffect(effect.level, maxOf(1, effect.ticks / CLOUD_SHARE), ambient = false)
        }
    }

    /** Puts out the player's fire, if they're burning, which they and everyone who sees them see. */
    private fun extinguish() {
        if (vitals.fireTicks <= 0) return
        vitals.fireTicks = 0
        send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
    }

    /** Takes [effect] from the player, or every effect, for null. Returns whether they had any to take. */
    fun takeEffects(effect: Int? = null): Boolean {
        val taken = if (effect == null) effects.clear() else listOfNotNull(effect.takeIf(effects::remove))
        if (taken.isEmpty()) return false
        send(*taken.map { MobEffect(entityId, MobEffect.REMOVE, it) }.toTypedArray(), visibleEffects())
        effectsEnded(taken)
        return true
    }

    /** Wears the player's effects down a tick. They see those that wear off end. Run once a tick. */
    fun tickEffects() {
        val ended = effects.tick()
        for (effect in ended) send(MobEffect(entityId, MobEffect.REMOVE, effect))
        if (ended.isNotEmpty()) send(visibleEffects())
        effectsEnded(ended)
    }

    /** What [given] does to the player's hearts as it starts: Health Boost adds to how many they can have, and Absorption puts more on top. */
    private fun effectStarted(given: EffectLevel) {
        when (given.effect) {
            Effect.HEALTH_BOOST -> vitals.maxHealth = baseMaxHealth + BOOST_PER_LEVEL * (given.amplifier + 1)
            Effect.ABSORPTION -> vitals.absorption = maxOf(vitals.absorption, BOOST_PER_LEVEL * (given.amplifier + 1))
            else -> return
        }
        sendHealth()
    }

    /** What the [ended] effects leave of the player's hearts: no more than they could have without Health Boost, and no Absorption. */
    private fun effectsEnded(ended: List<Int>) {
        if (Effect.HEALTH_BOOST in ended) vitals.maxHealth = baseMaxHealth
        if (Effect.ABSORPTION in ended) vitals.absorption = 0f
        if (Effect.HEALTH_BOOST in ended || Effect.ABSORPTION in ended) sendHealth()
    }

    /** The particles of the effects on the player, which everyone else sees as the player list syncs. */
    private fun visibleEffects() = SetActorData(entityId, listOf(LongItem(ActorDataId.VISIBLE_MOB_EFFECTS, effects.visible())))


    /**
     * A click on a block, with whatever the player holds, which the client
     * reports once it has predicted what happens. Clicking a block that
     * does something, like a lever, uses it, and clicking one that opens a
     * screen, like a chest, places nothing. Otherwise, or when the player
     * sneaks with something in hand, the click places what they hold.
     *
     * The client checks some things Kore doesn't, like whether a torch has
     * a face to stand on, or whether a block would go inside its player.
     * When it finds a click does nothing, it changes nothing, and Kore
     * leaves it at that. While the player holds the button down, the
     * client tries again every frame, so that's often. It leaves some uses
     * to the server, though, and finds they do nothing: a hoe tilling, or
     * an axe stripping a log. Kore does those, when the player clicks.
     */
    /** Whether [use] puts a mob or player head on top of [clicked], a note block, which places the head rather than tuning the note block. */
    private fun headOnNoteBlock(use: ItemUse, clicked: BlockState?): Boolean {
        if (clicked?.isNoteBlock != true || Face.of(use.face) != Face.UP) return false
        if (use.hotbarSlot !in 0 until HOTBAR_SIZE) return false
        val held = inventory.items[use.hotbarSlot]?.stack?.item?.takeIf { it.runtimeId == use.heldItem } ?: return false
        return held.name.endsWith("_head") || held.name.endsWith("_skull")
    }

    /**
     * A click on a block, which plugins hear of, and can stop: the block,
     * and the one beside it something would go in, are shown as they are,
     * and the player's items, which the client may have used. Clicks on no
     * face, and a spectator's, they don't hear of.
     */
    private fun onClick(use: ItemUse) {
        val face = Face.of(use.face)
        if (face == null || dead || gameMode == GameMode.SPECTATOR) return clickBlock(use)
        val click = BlockClick(face.scriptName, use.clickPosition, first = !use.repeated)
        val before = pluginItem(heldStack?.takeIf { it.item.runtimeId == use.heldItem })
        if (!events.interactingWithBlock(this, use.position, click, before)) {
            val beside = use.position.side(face)
            send(UpdateBlock(use.position, world.blockAt(use.position)), UpdateBlock(beside, world.blockAt(beside)))
            showAllItems()
            return
        }
        clickBlock(use)
        events.interactedWithBlock(this, use.position, click, before, pluginItem(heldStack))
    }

    private fun clickBlock(use: ItemUse) {
        val clicked = world.stateAt(use.position)
        // A fence clicked ties the player's leads to it.
        if (clicked != null && takesLead(clicked.name) && world.features.mobs && !dead && gameMode != GameMode.SPECTATOR && tieLeads(use.position)) {
            send(Animate(Animate.SWING_ARM, entityId, swingSource = INTERACT_SWING))
            viewers().forEach { it.showSwing(entityId, INTERACT_SWING) }
            return
        }
        // A brush works on a block for as long as the button's held, each use the client sends a stroke.
        if (clicked != null && clicked.name != AIR && heldStack?.item?.takeIf { it.runtimeId == use.heldItem }?.name == BRUSH) return useBrush(use, clicked)
        // With something in hand, sneaking passes over what a block does when it's clicked, but not what the item does to it.
        val blockFirst = !sneaking || use.heldItem == 0
        if (blockFirst && isBed(clicked?.name)) {
            // Not each time the client tries again, as the button's held.
            if (!use.repeated) useBed(use.position)
            return
        }
        // A spawn egg sets a trial or monster spawner's mob, whether or not the client foresaw it, as it does.
        if (clicked?.name == TRIAL_SPAWNER || clicked?.name == MOB_SPAWNER) heldSpawnEgg(use)?.let { kind -> Face.of(use.face)?.let { return useSpawnEgg(use, it, kind) } }
        if (!use.predictedToWork) {
            // A spawn egg is the server's to use, whatever the client foresaw.
            heldSpawnEgg(use)?.let { kind -> Face.of(use.face)?.let { return useSpawnEgg(use, it, kind) } }
            heldBoat(use)?.let { (wood, chest) -> Face.of(use.face)?.let { return useBoatItem(use, it, wood, chest) } }
            heldCart(use)?.let { return useCartItem(use, it) }
            if (heldStack?.item?.takeIf { it.runtimeId == use.heldItem }?.name == PAINTING) Face.of(use.face)?.let { return usePainting(use, it) }
            if (heldStack?.item?.takeIf { it.runtimeId == use.heldItem }?.name == ARMOR_STAND) Face.of(use.face)?.let { return useStandItem(use, it) }
            // Not each time the client tries again, which would scrape copper bare as the button's held.
            if (!use.repeated && clicked != null) useItemOn(use, clicked, blockFirst)
            return
        }
        when {
            blockFirst && clicked?.usable == true -> useBlock(use.position)
            blockFirst && clicked?.isLectern == true && useLectern(use) -> {}
            // A chest, anvil or the like opens for the client, which Kore can't show yet. Either way, nothing's placed.
            blockFirst && clicked?.storage != null -> openStorage(use.position, clicked.storage!!)
            blockFirst && clicked?.name in WORKSTATIONS -> WORKSTATIONS.getValue(clicked!!.name).let { (workstation, type) -> openWorkstation(use.position, workstation, type) }
            blockFirst && (clicked?.furnaceKind != null || clicked?.name == BREWING_STAND || clicked?.name == HOPPER || clicked?.dispenserKind != null || clicked?.isCrafter == true) ->
                openMachine(use.position)
            blockFirst && clicked?.isSign == true -> useSign(use, clicked)
            blockFirst && clicked?.isCake == true && useCake(use, clicked) -> {}
            clicked != null && useItemOn(use, clicked, blockFirst) -> {}
            blockFirst && clicked?.opensOnClick == true && !headOnNoteBlock(use, clicked) ->
                log.debug("{} clicked {} at {}, which Kore can't open yet", player?.displayName, clicked.name, use.position)
            else -> onPlace(use)
        }
    }

    /** This player as a trial spawner finds them, or null for one it doesn't: only those playing in survival or adventure, alive. */
    internal fun trialPlayer(): TrialPlayer? {
        if (!isInGame || dead || (gameMode != GameMode.SURVIVAL && gameMode != GameMode.ADVENTURE)) return null
        return TrialPlayer(uniqueId, entityId, eyes(), feet, effects[Effect.BAD_OMEN]?.amplifier, effects[Effect.TRIAL_OMEN] != null)
    }

    /** Where the lodestones compasses are bound to went, [told], as BDS tells every player. */
    internal fun hearTracking(told: List<PositionTrackingBroadcast>) = send(*told.toTypedArray())

    /** Bad Omen traded for Trial Omen, for [ticks], as a trial spawner found this player with it. */
    internal fun takeTrialOmen(ticks: Int) {
        takeEffects(Effect.BAD_OMEN)
        giveEffect(EffectLevel(Effect.TRIAL_OMEN, 0), ticks, ambient = false)
    }

    /** This player as a vault sees them. */
    internal fun vaultPlayer() = VaultPlayer(uniqueId, entityId, eyes())

    /** The block tick the brush's sound may next play at for this player, as BDS plays it at most every eight. */
    private var brushSoundDue = 0L

    /**
     * A brush used on [clicked], as BDS's brush is, each use the client
     * sends as the button's held: a suspicious block gets a stroke, as
     * [brush] has it, and any block makes the brush's sound, at most every
     * eight ticks, as the block it is plainly.
     */
    private fun useBrush(use: ItemUse, clicked: BlockState) {
        val face = Face.of(use.face) ?: return
        val pos = use.position
        if (!canBuild() || !inReach(pos)) return
        val used = if (clicked.isBrushable) world.brush(pos, clicked, face, game.items, game.enchantments, game.random) else null
        if (world.blockTicks >= brushSoundDue) {
            brushSoundDue = world.blockTicks + BRUSH_SOUND_TICKS
            showAround(listOf(pos to LevelSoundEvent("brush", pos.centre, (world.blocks.defaultOf(clicked.name) ?: clicked).networkId)))
        }
        used?.let { showUsed(it, pos.side(face)) }
    }

    /**
     * What the player holds, used on the block they clicked, [clicked], if
     * [blockFirst]: picking ripe berries, into an item frame, flower pot,
     * jukebox, composter or cauldron, or on a note block, which a click
     * tunes, but for a head put on its top. Whether or not, bone meal grows
     * what it grows, as [fertilize] has it, an eye of ender goes into an end
     * portal frame, flint and steel or a fire charge starts a fire, as
     * [ignite] has it, and a tool or honeycomb works on the block, as
     * [useToolOn] has it. Everyone with the chunk sees and hears it, and a
     * disc going into a jukebox says what's playing. Outside creative, what's
     * used up goes from the player's hand, or swaps for what's left of it,
     * and a tool wears. Returns whether it did anything, if the player can
     * build and reach the block.
     */
    private fun useItemOn(use: ItemUse, clicked: BlockState, blockFirst: Boolean): Boolean {
        val face = Face.of(use.face) ?: return false
        holdUsedSlot(use.hotbarSlot)
        val held = hand[handSlot]?.stack?.takeIf { (offhandInUse || use.hotbarSlot == heldSlot) && it.item.runtimeId == use.heldItem }
        if ((use.heldItem != 0 && held == null) || !canBuild() || !inReach(use.position)) return false
        val pos = use.position
        val headOnTop = headOnNoteBlock(use, clicked)
        val boneMeal = held?.item?.name == BONE_MEAL
        val used = when {
            // Bone meal on a bush with room to grow grows it, rather than picking what's on it.
            blockFirst && clicked.name == SWEET_BERRY_BUSH && !(boneMeal && clicked.number(GROWTH) < MAX_BERRY_GROWTH) -> world.pick(pos, clicked, game.items)
            blockFirst && clicked.hasGlowBerries -> world.pick(pos, clicked, game.items)
            blockFirst && clicked.isItemFrame -> world.useFrame(pos, clicked, held)
            blockFirst && clicked.isFlowerPot -> world.usePot(pos, clicked, held, held?.let { it.block ?: world.blocks.blockPlacedBy(it.item) }, game.items)
            blockFirst && clicked.isNoteBlock && !headOnTop -> ItemUsedOn(emptyList(), notes = listOfNotNull(world.tuneNote(pos)))
            blockFirst && clicked.name == BELL_BLOCK -> world.ringBell(pos, yaw)
            blockFirst && clicked.isJukebox -> world.useJukebox(pos, held, game.items)
            blockFirst && clicked.name == DECORATED_POT -> world.useDecoratedPot(pos, held)
            clicked.name == LODESTONE && (held?.item?.name == COMPASS || held?.item?.name == LODESTONE_COMPASS) -> world.useCompassOn(pos, held, creative, game.items)
            blockFirst && clicked.name == VAULT -> {
                val did = VaultsDid()
                val players = viewers().vaultPlayers()
                world.useVault(pos, clicked, held, vaultPlayer(), players, game.items, game.enchantments, game.random, did).also { viewers().showVaults(world, did) }
            }
            blockFirst && clicked.name == RESPAWN_ANCHOR -> when (val anchor = world.useAnchor(pos, clicked, held, world.rules.respawnBlocksExplode, setsSpawn = world.dimension == Dimension.NETHER)) {
                is AnchorUse.Charged -> anchor.used
                AnchorUse.SetsSpawn -> ItemUsedOn(emptyList()).also { setAnchorSpawn(pos) }
                is AnchorUse.Exploded -> {
                    showAround(world.packetsFor(Changes(emptyMap(), anchor.changed)))
                    viewers().explode(anchor.blast, null, game)
                    ItemUsedOn(emptyList())
                }
                null -> null
            }
            blockFirst && clicked.name == CHISELED_BOOKSHELF -> world.useBookshelf(pos, clicked, face, use.clickPosition, held, game.recipes.tagged(BOOKSHELF_BOOKS))
            blockFirst && clicked.isCampfire && held?.item?.name != FLINT_AND_STEEL && held?.item?.name != FIRE_CHARGE -> world.useCampfire(pos, clicked, held, game.recipes)
            blockFirst && clicked.isComposter -> world.useComposter(pos, clicked, held, game.items)
            blockFirst && clicked.isCauldron -> world.useCauldron(pos, clicked, held, game.items)
            blockFirst && isHive(clicked.name) && held != null -> world.useHive(pos, held.item.name, game.items, game.random)
            boneMeal -> world.fertilize(pos, clicked, game.items) ?: if (face == Face.UP) world.fertilizeSeabed(pos) else null
            held?.item?.name == ENDER_EYE -> world.fillPortalFrame(pos, clicked)
            clicked.name == TNT && ignitesTnt(held) -> world.lightTntWith(pos, held!!, game.random, entityId)
            held?.item?.name == FLINT_AND_STEEL || held?.item?.name == FIRE_CHARGE -> world.ignite(pos, face, held)
            held?.item?.name == FIREWORK_ROCKET && world.features.projectiles -> launchFirework(use, pos, face, held)
            held != null -> world.useToolOn(pos, face, held, facing(yaw), game.items)
            else -> null
        } ?: return false
        showUsed(used, pos.side(face))
        if (clicked.isJukebox && used.held == HeldAfter.USED_UP) {
            world.nowPlaying(pos)?.let { showAround(listOf(it)) }
        }
        // Nor does the client swing the player's arm for a use it left to Kore, so Kore swings it, for them and everyone around.
        if (!use.predictedToWork) {
            send(Animate(Animate.SWING_ARM, entityId, swingSource = INTERACT_SWING))
            viewers().forEach { it.showSwing(entityId, INTERACT_SWING) }
        }
        log.debug("{} used {} on {} at {}", player?.displayName, held?.item?.name ?: "their hand", clicked.name, pos)
        return true
    }

    /**
     * Shows everyone with the chunk what using an item on a block did, [used],
     * and settles the player's hand: what changed, like leather dyed, is
     * swapped for its new self, and outside creative, what was used up goes,
     * or swaps for what it handed back, and a tool wears, which the client
     * hears of as the use is answered. What came out of the block drops at
     * [out], unless it says where, and anything else the player was handed
     * goes among their items.
     */
    private fun showUsed(used: ItemUsedOn, out: BlockPos) {
        showAround(world.packetsFor(Changes(emptyMap(), used.changed, listOfNotNull(used.sound), events = used.events, notes = used.notes, songs = used.songs)))
        when {
            used.held == HeldAfter.CHANGED -> used.given?.let { swapHeld(it, used.count) }
            creative -> {}
            used.held == HeldAfter.USED_UP -> takeFromHand(used.count)
            used.held == HeldAfter.WORN -> wearHeld(1)
            used.held == HeldAfter.SWAPPED -> used.given?.let { swapHeld(it, used.count) }
        }
        if (used.dropped.isNotEmpty()) world.dropFromBlock(used.dropAt ?: out, used.dropped)
        if (used.held == HeldAfter.KEPT) used.given?.let(::give)
    }

    /**
     * Swaps [count] of what the player holds for [swapped], as a bucket
     * emptied swaps for an empty one: into the held slot, if that was all
     * of it, and among their items otherwise, or thrown, if there's no
     * room. The client hears of the slots that changed.
     */
    private fun swapHeld(swapped: ItemStack, count: Int = 1) {
        val held = hand[handSlot] ?: return
        if (held.stack.count <= count) {
            hand[handSlot] = SlotStack(swapped, inventory.newStackId())
            send(handShown())
            return
        }
        hand[handSlot] = held.less(count)
        val (filled, left) = inventory.add(swapped)
        send(*(if (offhandInUse) filled.distinct().map(::slotOf) + handShown() else (filled + heldSlot).distinct().map(::slotOf)).toTypedArray())
        if (left > 0) throwItem(swapped.copy(count = left))
    }

    /**
     * A click on the sign [sign]: a dye, glow ink sac, ink sac or honeycomb
     * marks the side the player sees, as [markSign] has it, and anything
     * else opens that side to write on. A waxed sign does neither, and says
     * so.
     */
    private fun useSign(use: ItemUse, sign: BlockState) {
        val pos = use.position
        if (gameMode == GameMode.SPECTATOR || !inReach(pos)) return
        val front = facesFront(pos, sign, position)
        holdUsedSlot(use.hotbarSlot)
        val held = hand[handSlot]?.stack?.takeIf { (offhandInUse || use.hotbarSlot == heldSlot) && it.item.runtimeId == use.heldItem }
        val marked = if (canBuild()) world.markSign(pos, front, held) else null
        when {
            marked != null -> showUsed(marked, pos)
            !world.signWaxed(pos) && canBuild() -> send(OpenSign(pos, front))
        }
    }

    /**
     * What the player wrote on a sign, as their client sends it back: it
     * goes on the sign, if they can reach it and it isn't waxed, and
     * everyone with the chunk sees it. Otherwise, the client hears what the
     * sign says.
     */
    private fun onEditedBlockData(packet: EditedBlockData) {
        val pos = packet.position
        val written = world.stateAt(pos)?.isSign == true && canBuild() && inReach(pos) && world.writeSign(pos, packet.data)
        val now = world.blockEntityAt(pos) ?: return
        if (written) {
            showAround(pos, BlockActorData(pos, now))
            log.debug("{} wrote on the sign at {}", player?.displayName, pos)
        } else {
            log.debug("Refused {} writing on {} at {}", player?.displayName, world.stateAt(pos)?.name, pos)
            send(BlockActorData(pos, now))
        }
    }

    /** When the player last knocked an item out of a frame, and which, to tell the break the client reports with it from another. */
    private var knockedOut: Pair<BlockPos, Long>? = null

    /**
     * Knocks the item out of the frame at [pos], as hitting it does, if the
     * player can reach it: it drops, outside creative, and everyone with the
     * chunk sees the frame empty and hears it. Returns whether there was one.
     */
    private fun knockOutOfFrame(pos: BlockPos): Boolean {
        if (!canBuild() || !inReach(pos)) return false
        val item = world.takeFromFrame(pos, game.items) ?: return false
        knockedOut = pos to System.currentTimeMillis()
        showAround(world.packetsFor(Changes(emptyMap(), listOf(pos), listOf(BlockSound(pos, "block.itemframe.remove_item", -1)))))
        if (!creative) world.dropFromBlock(pos, listOf(item))
        log.debug("{} knocked {} out of the frame at {}", player?.displayName, item.item.name, pos)
        return true
    }

    /**
     * A click on a lectern. A lectern with a book opens it to read, which
     * the client then reads from the lectern's block entity, without a
     * window of its own. With a book and quill or a written book in hand,
     * and none on the lectern, the book goes on it, open at the first page,
     * out of the player's hand outside creative, and everyone with the
     * chunk sees it and hears it. Returns whether the lectern took the
     * click: with neither, the player places what they hold against it.
     */
    private fun useLectern(use: ItemUse): Boolean {
        val pos = use.position
        if (world.lecternBook(pos) != null) {
            if (gameMode != GameMode.SPECTATOR && inReach(pos)) {
                reading = true
                send(ContainerOpen(NO_WINDOW, ContainerType.LECTERN, pos, entityId = -1))
            }
            return true
        }
        holdUsedSlot(use.hotbarSlot)
        val held = hand[handSlot]?.takeIf { (offhandInUse || use.hotbarSlot == heldSlot) && it.stack.item.runtimeId == use.heldItem }
        if (held?.stack?.goesOnLectern != true) return false
        if (gameMode == GameMode.SPECTATOR || !inReach(pos) || !world.putOnLectern(pos, held.stack)) return true
        if (!creative) hand[handSlot] = held.less(1)
        send(handShown())
        showAround(pos, BlockActorData(pos, world.blockEntityAt(pos)!!), LevelSoundEvent(BOOK_PUT, pos.centre, -1))
        log.debug("{} put {} on the lectern at {}", player?.displayName, held.stack.item.name, pos)
        return true
    }

    /**
     * A player reading the book on a lectern turning a page, which
     * everyone else with the chunk sees, and which pulses redstone from the
     * lectern.
     */
    private fun onLecternUpdate(packet: LecternUpdate) {
        val pos = packet.position
        if (gameMode == GameMode.SPECTATOR || !inReach(pos) || !world.turnPage(pos, packet.page, packet.totalPages)) return
        showAround(pos, UpdateBlock(pos, world.blockAt(pos)), BlockActorData(pos, world.blockEntityAt(pos)!!))
    }

    /**
     * A player writing in the book and quill in one of their slots, or
     * signing it, which makes it a written book in their name. The client
     * shows what it wrote already, and hears of the book only once it's
     * signed. What Bedrock's limits don't allow changes nothing.
     */
    private fun onBookEdit(packet: BookEdit) {
        val there = inventory.items[packet.slot]?.takeIf { it.stack.item.name == WRITABLE_BOOK } ?: return
        val written = game.items.of(WRITTEN_BOOK) ?: return
        val edited = writeInBook(there.stack, packet.action, written, player?.xuid.orEmpty()) ?: return
        inventory.items[packet.slot] = there.copy(stack = edited)
        if (packet.action is BookAction.Sign) {
            send(slotOf(packet.slot))
            log.debug("{} signed a book, \"{}\"", player?.displayName, packet.action.title)
        }
    }

    /**
     * A player with a crafter open switching one of its empty slots off,
     * or back on, which everyone with the chunk sees in the crafter's data.
     */
    private fun onToggleCrafterSlot(packet: ToggleCrafterSlot) {
        val pos = packet.position
        if (window?.pos != pos || !world.toggleCrafterSlot(pos, packet.slot, packet.disabled)) return
        showAround(pos, BlockActorData(pos, world.blockEntityAt(pos)!!))
    }

    /**
     * Uses the block at [pos], if the player can reach it and isn't a
     * spectator. Everyone with the chunk sees what changes and hears it. A
     * pressed button pops back out on its own, later. A use Kore refuses
     * puts back what the client predicted.
     */
    private fun useBlock(pos: BlockPos) {
        val used = if (gameMode != GameMode.SPECTATOR && inReach(pos)) world.use(pos, facing(yaw)) else null
        if (used == null) {
            log.debug("Refused {} using {} at {}", player?.displayName, world.stateAt(pos)?.name, pos)
            send(UpdateBlock(pos, world.blockAt(pos)))
            return
        }
        if (used.changed.isNotEmpty()) {
            val updates = used.changed.map { UpdateBlock(it, world.blockAt(it)) }
            val sound = used.sound?.let { LevelSoundEvent(it, pos.centre, used.soundData) }
            showAround(pos, *(updates + listOfNotNull(sound)).toTypedArray())
            // Plugins hear of a lever pulled, or a button pushed in.
            world.stateAt(pos)?.let { now ->
                when {
                    now.name == "minecraft:lever" -> events.pulledLever(this, pos, now.givesPower)
                    now.name.endsWith("button") -> events.pushedButton(this, pos)
                }
            }
        }
        log.debug("{} used {} at {}", player?.displayName, world.stateAt(pos)?.name, pos)
    }

    /**
     * A sound the player made, which the client leaves to the server to
     * play, like the block they're mining being hit: everyone with the
     * chunk hears it, the player too. One from beyond the player's reach
     * goes nowhere.
     */
    private fun onSound(sound: LevelSoundEvent) {
        if (state != State.IN_GAME || sound.sound.isBlank() || !sound.position.isPlausible() || !sound.position.within(SOUND_REACH, position)) {
            log.debug("Ignored {} from {}", sound, name)
            return
        }
        showAround(sound.position.toBlockPos(), sound)
    }

    /**
     * Places the block the player holds against the face they clicked, as
     * the client predicted, if they can: their game mode builds, the spot
     * is in reach, and the client's item is the block item Kore has in
     * that hotbar slot. Everyone with the chunk sees the block appear and
     * hears it go down, along with any blocks around it that join it, like
     * fences. Outside creative, placing uses up one of the stack.
     *
     * Kore's rules for where blocks go and which way they turn don't cover
     * all of the client's. So the client also hears what's really at both
     * spots it may have changed, the block clicked and the space beyond the
     * face, which puts right any guess that differed.
     */
    private fun onPlace(use: ItemUse) {
        val face = Face.of(use.face) ?: return
        holdUsedSlot(use.hotbarSlot)
        // The client's item must be the one Kore has in the slot.
        val stack = hand[handSlot]?.stack?.takeIf { (offhandInUse || use.hotbarSlot == heldSlot) && it.item.runtimeId == use.heldItem }
        if (stack?.item?.name in BUCKETS) return useBucket(use, face, stack!!)
        heldSpawnEgg(use)?.let { return useSpawnEgg(use, face, it) }
        heldBoat(use)?.let { (wood, chest) -> return useBoatItem(use, face, wood, chest) }
        heldCart(use)?.let { return useCartItem(use, it) }
        if (stack?.item?.name == PAINTING) return usePainting(use, face)
        if (stack?.item?.name == ARMOR_STAND) return useStandItem(use, face)
        if (stack?.item?.name == FISHING_ROD) return useRod()
        val block = stack?.let { it.block ?: world.blocks.blockPlacedBy(it.item) }
        val placer = Placer(facing(yaw), yaw, position, sneaking)
        // An item whose block placer names the blocks it goes on goes only on those.
        val allowed = stack?.item?.placesOn.orEmpty().let { it.isEmpty() || world.stateAt(use.position)?.name in it }
        // A plugin can stop it, given the block to place and what it would replace: the block clicked, if it gives way, or the one beyond.
        val target = use.position.takeIf { world.stateAt(it)?.replaceable == true } ?: use.position.side(face)
        val placed = if (block != null && allowed && canBuild() && inReach(use.position.side(face)) && events.placing(this, target, block.name, world.stateAt(target)?.name ?: AIR)) {
            world.place(block, use.position, face, use.clickPosition.y, placer, stack)
        } else {
            emptyList()
        }

        if (placed.isEmpty()) {
            log.debug("Refused {} placing {} against {} {}", player?.displayName, block?.name ?: "item ${use.heldItem}", use.position, face)
        } else {
            val first = placed.first()
            val sound = first to LevelSoundEvent(LevelSoundEvent.PLACE, first.centre, world.blockAt(first))
            // A block picked with its data puts it back: a chest its items, a sign its writing.
            val restored = world.restoreBlockData(first, stack!!, game.items)
            val changes = world.settle(placed)
            showAround(placed.flatMap(world::withData) + sound + world.packetsFor(changes))
            if (world.stateAt(first)?.storage == Storage.SHULKER_BOX) fillShulkerBox(first, stack)
            // A pumpkin set on two snow blocks, or a T of iron, comes to life as a golem.
            if (world.features.mobs) world.golemBuilt(first)?.let { (broken, golem) ->
                showAround(broken.flatMap { (pos, was) -> world.withData(pos) + (pos to LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos.centre, was.networkId)) })
                log.debug("{} built a {} at {}", player?.displayName, golem.kind.title, golem.position)
            }
            // A sign just put up opens to write on, on its front, which faces the player, unless it came written.
            if (world.stateAt(first)?.isSign == true && !restored) send(OpenSign(first, front = true))
            if (!creative) takeFromHand()
            log.debug("{} placed {} at {}", player?.displayName, world.stateAt(first)?.let { it.name + it.properties }, first)
            world.stateAt(first)?.let { events.placed(this, first, it.name) }
        }
        val corrections = (listOf(use.position, use.position.side(face)) - placed.toSet()).map { UpdateBlock(it, world.blockAt(it)) }
        if (corrections.isNotEmpty()) send(*corrections.toTypedArray())
        // Outside creative, the client used up the item it placed, which it gets back if nothing was placed.
        if (placed.isEmpty() && !creative) send(handShown())
    }

    private val creative get() = gameMode == GameMode.CREATIVE

    /**
     * The player using a bucket on the block they clicked, if they can
     * build and reach it. An empty one takes in a water or lava source, or
     * the water inside a block, and a full one empties as a source, into
     * the block if it holds water, or the space beyond the face, as
     * [emptyBucket] has it. Everyone with the chunk sees and hears it. In
     * creative, the bucket stays as it was; otherwise it's filled or
     * emptied, one of a stack of empty ones going among the player's items.
     * What the client guessed and Kore refused is put right.
     */
    private fun useBucket(use: ItemUse, face: Face, held: ItemStack) {
        val broken = linkedMapOf<BlockPos, BrokenBlock>()
        val filling = held.item.name == BUCKET
        val liquid = BUCKET_LIQUIDS[held.item.name]
        val reach = if (filling) use.position else use.position.side(face)
        val at: BlockPos?
        var taken: Liquid? = null
        if (!canBuild() || !inReach(reach)) {
            at = null
        } else if (filling) {
            val filled = world.fillBucket(use.position, face)
            taken = filled?.first
            at = filled?.second
        } else {
            at = world.emptyBucket(liquid!!, use.position, face, broken)
        }
        if (at == null) {
            log.debug("Refused {} using {} on {} {}", player?.displayName, held.item.name, use.position, face)
            send(*listOf(use.position, use.position.side(face)).flatMap { listOf(UpdateBlock(it, world.blockAt(it)), UpdateBlock(it, world.liquidAt(it)?.networkId ?: AIR_NETWORK_ID, layer = 1)) }.toTypedArray())
            send(handShown())
            return
        }
        val sound = if (filling) "bucket.fill.${taken!!.name.lowercase()}" else "bucket.empty.${liquid!!.name.lowercase()}"
        val changes = world.settle(listOf(at))
        showAround(world.packetsFor(Changes(broken + changes.broken, (listOf(at) + changes.reshaped).distinct())) + (at to LevelSoundEvent(sound, at.centre, -1)))
        broken.forEach { (pos, block) -> game.dropBroken(pos, block, harvested = !creative) }
        if (!creative) {
            val swapped = if (filling) game.items.of(LIQUID_BUCKETS.getValue(taken!!)) else game.items.of(BUCKET)
            swapped?.let(::swapHeld)
        }
        log.debug("{} used {} at {}", player?.displayName, held.item.name, at)
    }

    /** Puts the items the shulker box item [stack] held in the shulker box placed from it at [pos]. */
    private fun fillShulkerBox(pos: BlockPos, stack: ItemStack) {
        val container = world.containerAt(pos)
        for (held in stack.nbt.getList(ItemStacks.ITEMS, NbtType.COMPOUND, emptyList())) {
            val (slot, item) = game.items.fromNbt(held) ?: continue
            if (slot in 0 until container.size) container[slot] = SlotStack(item, inventory.newStackId())
        }
    }

    /** Where the player's feet are, if they're in the game and standing on something. */
    internal val standingAt: Vec3? get() = if (isInGame && onGround && !dead) Vec3(position.x, position.y - PLAYER_EYE_HEIGHT, position.z) else null

    /** A bed's message to the player, in grey but for a few, as the game shows them. */
    private fun bedMessage(key: String, values: List<String> = emptyList(), grey: Boolean = true) =
        send(Text(Text.TRANSLATION, if (grey) "§7%$key" else "%$key", parameters = values, needsTranslation = true))

    /**
     * Uses the bed at [pos], as the game's BedBlock and startSleepInBed:
     * one someone else sleeps in is occupied; then the bed under water, the
     * reach, somewhere to get up, the spawn point, which a coloured bed
     * sets, the time of day, and last, out of creative and peaceful,
     * monsters near. A bed that may be slept in lies the player down.
     */
    private fun useBed(pos: BlockPos) {
        if (dead || gameMode == GameMode.SPECTATOR) return
        if (world.dimension != Dimension.OVERWORLD) return bedGoesOff(pos)
        val (head, _, headBlock) = world.bedHalves(pos) ?: return bedMessage(BED_NOT_VALID)
        if (world.sleepers.beds.any { (who, bed) -> bed == head && who != entityId }) return bedMessage("tile.bed.occupied")
        val flooded = world.liquidAt(head)?.name?.endsWith("water") == true && effects[Effect.WATER_BREATHING] == null
        if (flooded || sleepingIn != null) return
        val feetY = position.y - PLAYER_EYE_HEIGHT
        val near = kotlin.math.abs(position.x - head.x) <= BED_REACH_SIDE && kotlin.math.abs(feetY - head.y) <= BED_REACH_UP && kotlin.math.abs(position.z - head.z) <= BED_REACH_SIDE
        if (!near) return bedMessage("tile.bed.tooFar")
        if (world.standUpSpot(head) == null) return bedMessage("tile.bed.obstructed")
        // Every use sets the spawn, but only a move of it says so. A straw bed sets none.
        if (headBlock.name != STRAW_BED && spawnBed != head) {
            val stand = BlockPos(kotlin.math.floor(position.x).toInt(), kotlin.math.ceil(feetY).toInt(), kotlin.math.floor(position.z).toInt())
            spawnBed = head
            bedStand = stand
            spawnPoint = null
            spawnAnchor = null
            anchorStand = null
            send(SetSpawnPosition(SetSpawnPosition.PLAYER, stand, head))
            bedMessage("tile.bed.respawnSet")
        }
        if (!world.maySleep()) return bedMessage("tile.bed.noSleep")
        if (!creative && world.difficulty != Difficulty.PEACEFUL && world.monstersNear(head)) return bedMessage("tile.bed.notSafe")
        lieDown(head, headBlock)
    }

    /**
     * Lies the player down in the bed at [head]: the bed occupied, them on
     * it, turned the way it lies, with a sleeper's flags and box, the count
     * on everyone's bed screen, and a word to those awake of how many more
     * must sleep.
     */
    private fun lieDown(head: BlockPos, headBlock: BlockState) {
        world.sleepers.beds[entityId] = head
        world.sleepers.asleepFor = 0
        showAround(world.packetsFor(Changes(emptyMap(), world.setOccupied(head, true))))
        val entered = position
        enteredBed = entered
        sleepingIn = head
        yaw = SLEEP_YAWS[bedDirection(headBlock)]
        headYaw = yaw
        position = Vec3(head.x + 0.5f, head.y + BED_HEIGHT, head.z + 0.5f)
        teleportedTo = position
        fallDistance = 0f
        send(MovePlayer(entityId, position, pitch, yaw, yaw, onGround = false, teleport = true))
        send(SetActorData(entityId, listOf(
            ByteItem(ActorDataId.PLAYER_FLAGS, PLAYER_FLAG_SLEEP), BlockPosItem(ActorDataId.BED_POSITION, head),
            FloatItem(ActorDataId.WIDTH, SLEEP_SIZE), FloatItem(ActorDataId.HEIGHT, SLEEP_SIZE), Vec3Item(ActorDataId.ENTER_BED_POSITION, entered),
            secondFlagsItem(playerFlags()),
        )))
        val everyone = viewers().filter { it.isInGame }
        everyone.showSleepers(world)
        val still = maxOf(world.sleepersNeeded(everyone.size) - world.sleepers.beds.size, 0)
        everyone.filter { it.sleepingIn == null }.forEach { it.send(Text(Text.TRANSLATION, "%chat.type.sleeping", parameters = listOf(name, still.toString()), needsTranslation = true)) }
        log.debug("{} lay down in the bed at {}", name, head)
    }

    /**
     * Gets the player out of bed, if they're in one, as the game's
     * stopSleepInBed: the bed left empty, a straw bed used up, the getting
     * up shown, the flag and box back, and them standing a little over the
     * spot beside the bed where there's room.
     */
    fun wake() {
        val head = sleepingIn ?: return
        world.sleepers.beds.remove(entityId)
        sleepingIn = null
        enteredBed = null
        val stand = world.standUpSpot(head)
        if (head !in world.sleepers.beds.values) {
            showAround(world.packetsFor(Changes(emptyMap(), world.setOccupied(head, false))))
            useUpStrawBed(head)
        }
        send(Animate(Animate.WAKE_UP, entityId))
        send(SetActorData(entityId, listOf(ByteItem(ActorDataId.PLAYER_FLAGS, 0), flagsItem(playerFlags()), secondFlagsItem(playerFlags()))))
        send(SetActorData(entityId, listOf(FloatItem(ActorDataId.WIDTH, PLAYER_WIDTH), FloatItem(ActorDataId.HEIGHT, playerHeight()))))
        stand?.let {
            position = Vec3(it.x + 0.5f, it.y + STAND_LIFT + PLAYER_EYE_HEIGHT, it.z + 0.5f)
            teleportedTo = position
            send(MovePlayer(entityId, position, pitch, yaw, headYaw, onGround = false, teleport = true))
        }
        viewers().filter { it.isInGame }.showSleepers(world)
        log.debug("{} got out of bed", name)
    }

    /** A straw bed slept in falls apart as its sleeper gets up, both halves going, nothing dropped. */
    private fun useUpStrawBed(head: BlockPos) {
        val (h, f, block) = world.bedHalves(head) ?: return
        if (block.name != STRAW_BED) return
        val air = world.blocks.stateOf(AIR)
        world[h] = air
        world[f] = air
        showAround(world.packetsFor(Changes(emptyMap(), listOf(h, f))) + (h to LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, Vec3(h.x.toFloat(), h.y.toFloat(), h.z.toFloat()), block.networkId)))
    }

    /**
     * Breaks the block at [pos], as the client predicted, if the player
     * can: their game mode breaks blocks and it's in reach. A [creativeOnly]
     * break, like creative's instant one, needs the player to be in
     * creative, and not to hold a weapon that only hits, like a sword.
     * Outside creative, the block mustn't be one only creative players
     * break, and a break reported at the client's [tick] mustn't come too
     * soon after the player started on it.
     *
     * Everyone with the chunk sees the block go, with its particles and
     * sound: the player too, since the client leaves those to the server.
     * So do any torches the block held up, and blocks around it that joined
     * it, like fences, change. A break Kore refuses puts the block back.
     */
    private fun onBreak(pos: BlockPos, creativeOnly: Boolean, tick: Long? = null) {
        val state = world.stateAt(pos)
        // Air is what a break leaves, so it's a break the client has already reported another way. Nor can anyone break
        // water or lava, which a block holding water leaves when it breaks.
        if (state?.name == AIR || state?.liquid != null) return
        // Hitting a frame with an item in it knocks the item out, and leaves the frame, which the client may report as the frame breaking.
        if (state?.isItemFrame == true && (knockOutOfFrame(pos) || knockedOut?.let { (at, time) -> at == pos && System.currentTimeMillis() - time < KNOCK_OUT_MILLIS } == true)) {
            send(*world.withData(pos).map { it.second }.toTypedArray())
            return
        }

        val ticks = state?.let { ticksToBreak(it.name) }
        val unbreakable = state != null && game.mining[state.name]?.unbreakable == true
        // Checked before the cracks stop, which forgets when the player started.
        val early = !creative && tooSoon(pos, ticks, tick)
        if (!creative) stopBreaking()
        val weapon = creative && !breaksInCreative(heldStack?.item?.name)
        if (state == null || !canBuild() || !inReach(pos) || weapon || (!creative && (creativeOnly || unbreakable || early))) {
            log.debug("Refused {} breaking {} at {}", player?.displayName, state?.name, pos)
            send(UpdateBlock(pos, world.blockAt(pos)))
            return
        }
        // A plugin can stop it, and the client sees the block back, with what it holds, like a sign's writing.
        if (!events.breaking(this, pos, state.name)) {
            log.debug("A plugin stopped {} breaking {} at {}", player?.displayName, state.name, pos)
            send(*world.withData(pos).map { it.second }.toTypedArray())
            return
        }
        // A bed broken wakes whoever sleeps in it.
        if (isBed(state.name)) world.bedHalves(pos)?.first?.let { head -> viewers().filter { it.sleepingIn == head }.forEach { it.wake() } }
        // A hive broken without Silk Touch sends its bees out angry, and the bees about hear it.
        val silk = (heldStack?.levelOf(org.koremc.world.SILK_TOUCH) ?: 0) > 0
        world.hiveBroken(pos, state.name, creative, silk, game.items, game.random)
        val breaker = seenByMobs().copy(silkTouch = silk)
        world.mobs.toList().forEach { it.heardBreak(pos.centre, breaker, state.name) }
        val changes = world.breakBlock(pos)
        // A decorated pot breaks with its own sound, or shatters, as a tool breaks it.
        if (state.name == DECORATED_POT) showAround(listOf(pos to LevelSoundEvent(if (!creative && shattersPot(heldStack)) "shatter_pot" else "break_pot", pos.corner, -1)))
        showAround(world.packetsFor(changes))
        val held = heldItem()
        changes.broken.forEach { (at, broken) ->
            // What the player broke drops only if what they hold harvests it, as the tool has it drop. What fell with it always drops.
            val byHand = at == pos || broken.state.otherHalf(at) == pos
            val harvested = !creative && (!byHand || game.mining[broken.state.name]?.let { harvests(it, held) } != false)
            game.dropBroken(at, broken, harvested, tool = heldStack.takeIf { byHand })
            if (byHand && harvested && world.rules.doTileDrops) game.drops.experienceOf(broken.state, heldStack).takeIf { it > 0 }?.let { world.dropExperience(at.centre, it) }
        }
        viewers().forEach { it.containerBroke(changes.broken.keys) }
        log.debug("{} broke {} at {}", player?.displayName, state.name, pos)
        events.broke(this, pos, state.name)
        if (creative) return
        wearHeld(game.mining[state.name]?.let { wearFromBreaking(it, held) } ?: 0)
        exhaust(BREAK_EXHAUSTION)
    }

    /**
     * Wears the item the player holds [uses] down, as breaking a block with
     * a tool does. One that wears out breaks, which everyone around hears.
     * The client hears what the slot holds once the use that wore it is
     * answered, or at once for wear it doesn't foresee, [unforeseen], like a
     * hit's.
     */
    private fun wearHeld(uses: Int, unforeseen: Boolean = false) {
        val held = hand[handSlot] ?: return
        val worn = held.stack.worn(uses)
        if (worn == held.stack) return
        if (unforeseen) send(replaceSlot(hand, handSlot, handWindow, worn)) else hand[handSlot] = worn?.let { held.copy(stack = it) }
        if (worn == null) {
            showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.BREAK, position, -1))
            log.debug("{}'s {} broke", player?.displayName, held.stack.item.name)
        }
    }


    /**
     * Throws [stack] the way the player looks, from just below their eyes,
     * as dropping an item from the inventory does.
     */
    private fun throwItem(stack: ItemStack) {
        val yaw = Math.toRadians(yaw.toDouble())
        val pitch = Math.toRadians(pitch.toDouble())
        val velocity = Vec3(
            (-sin(yaw) * cos(pitch) * DROP_SPEED).toFloat(),
            (-sin(pitch) * DROP_SPEED).toFloat() + DROP_LIFT,
            (cos(yaw) * cos(pitch) * DROP_SPEED).toFloat(),
        )
        world.spawnItem(stack, Vec3(position.x, position.y - 0.3f, position.z), velocity, THROWN_PICKUP_DELAY)
        log.debug("{} dropped {} {}", player?.displayName, stack.count, stack.item.name)
    }

    /**
     * Picks up every item in the player's reach that's ready to be, as much
     * of each as fits. The player sees their slots fill, and everyone with
     * the chunk sees the item fly to them. Run once a tick.
     */
    fun collectItems() {
        if (state != State.IN_GAME || gameMode == GameMode.SPECTATOR || dead) return
        for (item in world.items.toList()) {
            if (item.pickupDelay > 0 || !inPickupReach(item)) continue
            val (slots, left) = inventory.add(item.stack)
            if (slots.isEmpty()) continue
            send(*slots.map(::slotOf).toTypedArray())
            showAround(item.position.toBlockPos(), TakeItemActor(item.id, entityId))
            log.debug("{} picked up {} {}", player?.displayName, item.stack.count - left, item.stack.item.name)
            val picked = item.stack.copy(count = item.stack.count - left)
            if (left == 0) world.removeItem(item.id) else item.stack = item.stack.copy(count = left)
            events.pickedUp(this, listOfNotNull(pluginItem(picked)))
        }
    }

    /**
     * Picks up an experience orb that touches the player, if they're ready
     * to: one at a time, a moment apart. They hear its chime, as does
     * everyone with the chunk. Run once a tick.
     */
    fun collectOrbs() {
        if (state != State.IN_GAME || gameMode == GameMode.SPECTATOR || dead) return
        if (orbPickupDelay > 0) {
            orbPickupDelay--
            return
        }
        val orb = world.orbs.firstOrNull(::touches) ?: return
        world.removeOrb(orb.id)
        orbPickupDelay = ORB_PICKUP_DELAY
        showAround(position.toBlockPos(), LevelEvent(LevelEvent.SOUND_EXPERIENCE_ORB, position, 0))
        mend(orb.value).takeIf { it > 0 }?.let(::addExperience)
    }

    /**
     * Mends one of the worn items with Mending that the player holds or
     * wears, picked at random, with experience [points]: two uses for each.
     * Returns the points left over, which go to the player.
     */
    private fun mend(points: Int): Int {
        val slots = listOf(Triple(inventory.items, heldSlot, INVENTORY_WINDOW), Triple(inventory.offhand, 0, OFFHAND_WINDOW)) +
            (0 until inventory.armour.size).map { Triple(inventory.armour, it, ARMOUR_WINDOW) }
        val (container, slot, window) = slots.filter { (container, slot) ->
            container[slot]?.stack?.let { it.damage > 0 && it.levelOf(MENDING) > 0 } == true
        }.randomOrNull() ?: return points
        val there = container[slot]!!
        val (mended, used) = there.stack.mendedBy(points)
        send(replaceSlot(container, slot, window, mended))
        log.debug("{}'s {} was mended to {} damage", player?.displayName, mended.item.name, mended.damage)
        return points - used
    }

    /** Whether [orb]'s box meets the player's. */
    private fun touches(orb: ExperienceOrb): Boolean {
        val feet = position.y - PLAYER_EYE_HEIGHT
        val across = PLAYER_WIDTH / 2 + ITEM_HALF_WIDTH
        return abs(orb.position.x - position.x) < across && abs(orb.position.z - position.z) < across &&
            orb.position.y < feet + playerHeight() && orb.position.y + ITEM_HEIGHT > feet
    }

    /** Where experience orbs fly to this player from, their feet, if they're in the game and pick orbs up. */
    internal val orbTarget: Vec3? get() = if (isInGame && gameMode != GameMode.SPECTATOR && !dead) feet else null

    /**
     * Shows the client the experience orbs in the chunks it has: those it
     * hasn't seen appear, those that moved move, and those that are gone
     * go. Run once a tick.
     */
    fun syncOrbs() {
        if (state != State.IN_GAME) return
        val inView = world.orbs.filter { it.position.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownOrbs.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (orb in inView) {
            val shown = Vec3(orb.position.x, orb.position.y + ITEM_NETWORK_OFFSET, orb.position.z)
            if (orb.id !in shownOrbs) packets += AddExperienceOrb(orb.id, shown, orb.velocity, orb.value)
            else if (orb.moved) packets += MoveActorAbsolute(orb.id, shown, orb.onGround, teleport = orb.snapped)
        }
        shownOrbs.retainAll(ids)
        shownOrbs += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * Shows the client the blocks falling in the chunks it has: those it
     * hasn't seen appear, and those that moved move. Run once a tick, before
     * the blocks that started falling go from where they were, so the
     * client never has neither.
     */
    fun showFallingBlocks() {
        if (state != State.IN_GAME) return
        val packets = mutableListOf<ServerPacket>()
        for (falling in world.fallingBlocks.filter { it.position.toBlockPos().chunk in sentChunks }) {
            val shown = Vec3(falling.position.x, falling.position.y + FALLING_BLOCK_NETWORK_OFFSET, falling.position.z)
            if (shownFallingBlocks.add(falling.id)) packets += AddFallingBlock(falling.id, falling.state.networkId, shown, falling.velocity, FALLING_BLOCK_SIZE)
            else if (falling.moved) packets += MoveActorAbsolute(falling.id, shown, onGround = false)
        }
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * Takes away the falling blocks the client has that landed, or are out
     * of view. Run once a tick, after the blocks that landed show where they
     * landed, so the client never has neither.
     */
    fun hideFallingBlocks() {
        if (state != State.IN_GAME) return
        val inView = world.fallingBlocks.filter { it.position.toBlockPos().chunk in sentChunks }.mapTo(HashSet()) { it.id }
        val gone = shownFallingBlocks.filter { it !in inView }
        if (gone.isEmpty()) return
        shownFallingBlocks.removeAll(gone.toSet())
        send(*gone.map(::RemoveActor).toTypedArray())
    }

    /** The lightning bolts the client has been shown, by their entity IDs. */
    private val shownBolts = HashSet<Long>()

    /** What the client hears of the weather as it is: rain and thunder starting, at full strength, or stopping. */
    private fun weatherNow(): Array<ServerPacket> {
        val weather = world.weather
        val rain = if (weather.raining) LevelEvent(LevelEvent.START_RAIN, ORIGIN, FULL_WEATHER) else LevelEvent(LevelEvent.STOP_RAIN, ORIGIN, 0)
        val thunder = if (weather.thundering) LevelEvent(LevelEvent.START_THUNDER, ORIGIN, FULL_WEATHER) else LevelEvent(LevelEvent.STOP_THUNDER, ORIGIN, 0)
        return arrayOf(rain, thunder)
    }

    /** Shows the client the weather as it is now, once it's changed. */
    fun showWeather() {
        if (state == State.IN_GAME) send(*weatherNow())
    }

    /** Tells the client the time, which it keeps up itself in between, while the daylight cycle's on. */
    fun showTime() {
        if (state == State.IN_GAME) send(SetTime(world.time))
    }

    /** Tells the client of the game rules that changed, [rules]. */
    fun showRules(rules: Map<String, Any>) {
        if (state == State.IN_GAME) send(GameRulesChanged(rules))
    }

    /**
     * Shows the client the lightning that's struck in its chunks since, with
     * its thunder, and takes away the bolts that are gone. Run once a tick.
     */
    fun showLightning() {
        if (state != State.IN_GAME) return
        val packets = mutableListOf<ServerPacket>()
        val inView = world.lightning.filter { it.position.toBlockPos().chunk in sentChunks }
        for (bolt in inView) {
            if (!shownBolts.add(bolt.id)) continue
            packets += AddLightning(bolt.id, bolt.position)
            packets += LevelSoundEvent(THUNDER, bolt.position, -1, entityType = LIGHTNING_BOLT)
            packets += LevelSoundEvent(EXPLODE, bolt.position, -1)
        }
        val gone = shownBolts - inView.mapTo(HashSet()) { it.id }
        shownBolts -= gone
        packets += gone.map(::RemoveActor)
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The player's experience level, which anvils and enchanting cost. */
    val experienceLevel get() = experience.level

    /**
     * Gives the player [points] of experience, which fills their bar and
     * levels them up. Reaching a level that's a multiple of five sounds a
     * fanfare.
     */
    fun addExperience(points: Int) {
        val before = experience.level
        experience.add(points)
        sendExperience()
        val level = experience.level
        if (level > before && level / 5 > before / 5) {
            showAround(position.toBlockPos(), LevelSoundEvent(LEVEL_UP, position, 0x10000000 * (minOf(level, 30) / 5)))
        }
    }

    /** Gives the player [levels], or takes them away for fewer than none, though never below level 0. */
    fun addLevels(levels: Int) {
        experience.addLevels(levels)
        sendExperience()
    }

    private fun sendExperience() {
        if (isInGame) send(UpdateAttributes(entityId, experienceAttributes()))
    }

    private fun experienceAttributes() = listOf(
        Attribute("minecraft:player.level", 0f, Int.MAX_VALUE.toFloat(), experience.level.toFloat(), default = 0f),
        Attribute("minecraft:player.experience", 0f, 1f, experience.progress, default = 0f),
    )

    /** Whether [item] is in the player's reach: its box, grown by [PICKUP_REACH] across and [PICKUP_REACH_UP] up and down, meets theirs. */
    private fun inPickupReach(item: ItemEntity): Boolean {
        val feet = position.y - PLAYER_EYE_HEIGHT
        val across = PLAYER_WIDTH / 2 + ITEM_HALF_WIDTH + PICKUP_REACH
        return abs(item.position.x - position.x) < across && abs(item.position.z - position.z) < across &&
            item.position.y - PICKUP_REACH_UP < feet + playerHeight() && item.position.y + ITEM_HEIGHT + PICKUP_REACH_UP > feet
    }

    /**
     * Shows the client the items lying in the chunks it has: those it hasn't
     * seen appear, those that moved move, those whose stacks changed size
     * change, and those that are gone, picked up, merged or out of view, go.
     * Run once a tick.
     */
    fun syncItems() {
        if (state != State.IN_GAME) return
        val inView = world.itemIndex?.inView(sentChunks) ?: world.items.filter { it.position.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownItems.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (item in inView) {
            if (item.id !in shownItems) {
                packets += AddItemActor(item.id, item.stack, item.position, item.velocity)
                continue
            }
            if (item.moved) packets += MoveActorAbsolute(item.id, Vec3(item.position.x, item.position.y + ITEM_NETWORK_OFFSET, item.position.z), item.onGround, teleport = item.snapped)
            if (item.restacked) packets += ActorEvent(item.id, ActorEvent.UPDATE_STACK_SIZE, item.stack.count)
        }
        shownItems.retainAll(ids)
        shownItems += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The items ominous trial spawners hang that the client has been shown. */
    private val shownOminousItems = HashSet<Long>()

    /**
     * Shows the client the items ominous trial spawners hang over their
     * trials in the chunks it has, as BDS adds them: each its item and the
     * ticks it has left, which the client counts down to its fall. Those
     * gone go. Run once a tick.
     */
    fun syncOminousItems() {
        if (state != State.IN_GAME || (shownOminousItems.isEmpty() && world.ominousItems.isEmpty())) return
        val inView = world.ominousItems.filter { it.position.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownOminousItems.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (item in inView) {
            if (item.id in shownOminousItems) continue
            val data = listOf(
                flagsItem(emptySet()),
                NbtItem(ActorDataId.DISPLAY_FIREWORK, ItemStacks.nbtOf(item.stack, 0).toBuilder().apply { remove("Slot") }.build()),
                IntItem(ActorDataId.DISPLAY_OFFSET, item.left),
                FloatItem(ActorDataId.WIDTH, OMINOUS_ITEM_WIDTH),
                FloatItem(ActorDataId.HEIGHT, OMINOUS_ITEM_HEIGHT),
                FloatItem(ActorDataId.SCALE, 1f),
            )
            packets += AddBoat(item.id, "minecraft:ominous_item_spawner", item.position, Vec3(0f, 0f, 0f), 0f, data)
        }
        shownOminousItems.retainAll(ids)
        shownOminousItems += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The projectiles the client has been shown, and the clouds lingering potions left. */
    private val shownProjectiles = HashSet<Long>()
    private val shownClouds = HashSet<Long>()

    /** The mobs the client has been shown, by their entity IDs. */
    private val shownMobs = HashSet<Long>()

    /** The mob the player rides, by its entity ID, if they ride one. */
    internal var riding: Long? = null
        private set

    /**
     * The player getting on [mob], by its file's `minecraft:rideable`, as
     * the game's RideableComponent seats a player: unless they crouch and it
     * skips a crouching player, and only into a free seat its families and
     * width let them have. One riding something else moves straight over.
     * Its `on_rider_enter_event` runs. Returns whether they got on.
     */
    private fun mount(mob: Mob): Boolean {
        val seats = mob.seats ?: return false
        if (mob.dead || riding == mob.id || mob.traits.rideable == null) return false
        if (seats.rules.crouchingSkipInteract && sneaking) return false
        val rider = Rider(entityId, PLAYER_RIDER, player = true)
        if (!seats.canAdd(rider)) return false
        leaveVehicle(land = false)
        seats.add(rider)
        riding = mob.id
        fallDistance = 0f
        seats.rules.enterEvent?.let(mob::runEvent)
        followVehicle()
        log.debug("{} got on a {}", name, mob.kind.title)
        return true
    }

    /**
     * The player getting off what they ride: landing beside it, [land], as
     * the game's ExitVehicleSystem finds them a place, which their client
     * finds for itself, or only let go, going somewhere else. Its
     * `on_rider_exit_event` runs, and those behind them move up a seat.
     */
    internal fun leaveVehicle(land: Boolean) {
        val id = riding ?: return
        world.boatWith(id)?.let { return leaveBoat(it, land) }
        world.cartWith(id)?.let { return leaveCart(it, land) }
        riding = null
        val mob = world.mobWith(id) ?: return
        val seats = mob.seats ?: return
        val seat = ridePosition(mob.mover.position, mob.mover.bodyYaw, seats.seatOffset(entityId))
        seats.remove(entityId) ?: return
        if (mob.rideInput?.rider == entityId) mob.rideInput = null
        // Its rider's client may have stood it up itself while driving it; its flags, sent again, set it straight.
        mob.reshaped = true
        seats.rules.exitEvent?.let(mob::runEvent)
        log.debug("{} got off a {}", name, mob.kind.title)
        if (!land) return
        val at = mob.mover.position
        val exit = world.mobTerrain.exitPosition(PLAYER_RIDER, at, mob.mover.velocity, seat, at[1] + mob.height)
        position = Vec3(exit[0], exit[1], exit[2])
        fallDistance = 0f
    }

    /**
     * Keeps a riding player on their seat as what they ride moves, as the
     * game places a rider; one whose mount died is thrown off beside it, and
     * one whose mount is gone is let go. Run once a tick, once mobs have moved.
     */
    fun followVehicle() {
        val id = riding ?: return
        world.cartWith(id)?.let { cart ->
            // An activator rail threw them out: they land where it put them.
            cart.thrownOff.remove(entityId)?.let { at ->
                riding = null
                position = Vec3(at[0], at[1], at[2])
                landing = position
                fallDistance = 0f
                return
            }
            val seats = cart.seats
            if (seats == null || !seats.has(entityId)) {
                riding = null
                return
            }
            val at = ridePosition(cart.position, cart.yaw, seats.seatOffset(entityId))
            position = Vec3(at[0], at[1], at[2])
            fallDistance = 0f
            return
        }
        world.boatWith(id)?.let { boat ->
            if (!boat.seats.has(entityId)) {
                riding = null
                return
            }
            val at = ridePosition(boat.position, boat.yaw, boat.seats.seatOffset(entityId))
            position = Vec3(at[0], at[1], at[2])
            fallDistance = 0f
            return
        }
        val mob = world.mobWith(id)
        val seats = mob?.seats
        if (mob == null || seats == null || !seats.has(entityId)) {
            riding = null
            // Thrown off, as a horse that won't be tamed throws its rider: they land beside it once they're told they're off.
            if (mob != null && !mob.dead) {
                val at = mob.mover.position
                val exit = world.mobTerrain.exitPosition(PLAYER_RIDER, at, mob.mover.velocity, floatArrayOf(position.x, position.y, position.z), at[1] + mob.height)
                position = Vec3(exit[0], exit[1], exit[2])
                landing = position
            }
            return
        }
        if (mob.dead) return leaveVehicle(land = true)
        val at = ridePosition(mob.mover.position, mob.mover.bodyYaw, seats.seatOffset(entityId))
        position = Vec3(at[0], at[1], at[2])
        fallDistance = 0f
    }

    /**
     * A riding player's input: they're on their seat whatever their client
     * says, as the game has it, and only look and press keys, which a mob
     * they steer reads.
     */
    private fun rideInput(packet: PlayerAuthInput) {
        // A boat's driver's client predicts it, sending the boat's own place, which it takes, as BDS does.
        val boat = riding?.let(world::boatWith)
        if (boat != null && packet.predictedVehicle == boat.id && boat.seats.controller?.id == entityId) {
            val at = Vec3(boat.position[0], boat.position[1], boat.position[2])
            val velocity = Vec3(boat.velocity[0], boat.velocity[1], boat.velocity[2])
            if (driveAllowed(boat.id, at, velocity, boat.yaw, boat.onGround, packet)) {
                boat.drive(packet.position, packet.vehicleRotation?.second ?: packet.yaw)
                followVehicle()
            }
        }
        // A cart's rider walking forward pushes it, the way they look.
        riding?.let(world::cartWith)?.takeIf { it.seats?.controller?.id == entityId }?.let { cart ->
            cart.steer = floatArrayOf(packet.moveVector.second, packet.yaw)
        }
        // A client predicting its vehicle, a tame saddled horse, sends the vehicle's own place, which it takes.
        val mob = riding?.let(world::mobWith)
        if (mob != null && packet.predictedVehicle == mob.id && mob.clientDriven(entityId)) {
            val vehicleYaw = packet.vehicleRotation?.second ?: packet.yaw
            val at = Vec3(mob.mover.position[0], mob.mover.position[1], mob.mover.position[2])
            val velocity = Vec3(mob.mover.velocity[0], mob.mover.velocity[1], mob.mover.velocity[2])
            if (driveAllowed(mob.id, at, velocity, mob.yaw, mob.mover.onGround, packet)) {
                mob.drive(packet.position, vehicleYaw)
                followVehicle()
            }
        }
        if (mob != null) {
            // What they press steers a camel, and a jump let go dashes it.
            val jump = InputFlag.JUMP_DOWN in packet.inputs
            mob.rideInput = RideInput(entityId, packet.moveVector.first, packet.moveVector.second, packet.pitch, packet.yaw, jump, InputFlag.SPRINTING in packet.inputs)
            jumpCharge(rideJump, jump)?.let { strength -> if (mob.controllingPlayer() == entityId) mob.dash(jumpScale(strength)) }
        }
        yaw = packet.yaw
        pitch = packet.pitch
        headYaw = packet.headYaw
        delta = Vec3(0f, 0f, 0f)
        onInputs(packet)
    }

    /**
     * Whether the vehicle [id] the player steers may go from [at], where it
     * is, to where [packet] says. One driven farther than any vehicle goes in
     * one input stays, and the client is put back to it there, going at
     * [velocity], turned to [vehicleYaw], once a round trip, which counts
     * against the player.
     */
    private fun driveAllowed(id: Long, at: Vec3, velocity: Vec3, vehicleYaw: Float, standing: Boolean, packet: PlayerAuthInput): Boolean {
        if (!config.movementChecks.vehicles) return true
        val to = packet.position
        val verdict = vehicleCheck.judge(id, at, to)
        if (verdict == Verdict.TAKEN) return true
        if (verdict == Verdict.REFUSED) return false
        val dx = to.x - at.x
        val dz = to.z - at.z
        val detail = "drove their vehicle %.1f blocks across and %.1f up in one input".format(sqrt(dx * dx + dz * dz), to.y - at.y)
        if (excused(MoveCheck.VEHICLE, detail, verdict)) {
            vehicleCheck.excuse()
            return true
        }
        send(CorrectPlayerMovePrediction(at, velocity, 0f, vehicleYaw, standing, packet.tick, vehicle = true))
        caught(MoveCheck.VEHICLE, detail, verdict, vehicleCheck.count)
        return false
    }

    /** The paintings the client has been shown, by their entity IDs. */
    private val shownPaintings = HashSet<Long>()

    /** Shows the client the paintings in the chunks it has: those it hasn't seen appear, and those gone go. Run once a tick. */
    fun syncPaintings() {
        if (state != State.IN_GAME) return
        val inView = world.paintings.filter { it.at.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownPaintings.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (painting in inView) if (painting.id !in shownPaintings) {
            packets += AddPaintingPacket(
                ProtocolTypes.ActorUniqueID(painting.id), ProtocolTypes.ActorRuntimeID(painting.id),
                ProtocolTypes.Vec3(painting.position[0], painting.position[1], painting.position[2]), painting.direction, painting.motive.name,
            )
        }
        shownPaintings.retainAll(ids)
        shownPaintings += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * The player hanging a painting on the side [face] of the block [use]
     * clicks, as BDS's HangingActorItem does: one of the biggest pictures
     * that fit there, within reach. Outside creative, the painting is used up.
     */
    private fun usePainting(use: ItemUse, face: Face) {
        if (use.repeated || !inReach(use.position) || gameMode == GameMode.SPECTATOR || gameMode == GameMode.ADVENTURE) return
        val painting = world.placePainting(use.position, face, game.random) ?: return
        useUpHeld()
        val at = use.position
        showAround(listOf(at to LevelEvent(PAINTING_PLACED, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()), 0)))
        log.debug("{} hung a painting of {} at {}", name, painting.motive.name, at)
    }

    /** The boats the client has been shown, by their entity IDs. */
    private val shownBoats = HashSet<Long>()

    /**
     * Shows the client the boats in the chunks it has: those it hasn't seen
     * appear, the rest move and shake from hits, and those gone go. A boat
     * this player drives is where their client put it. Run once a tick.
     */
    fun syncBoats() {
        if (state != State.IN_GAME) return
        val inView = world.boats.filter { it.at.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownBoats.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (boat in inView) {
            if (boat.id !in shownBoats) {
                packets += AddBoat(boat.id, boat.identifier, boat.at, Vec3(boat.velocity[0], boat.velocity[1], boat.velocity[2]), boat.yaw, boatData(boat))
                continue
            }
            val drives = riding == boat.id && boat.seats.controller?.id == entityId
            if (boat.shifted && !drives) packets += MoveActorAbsolute(boat.id, boat.at, boat.onGround, yaw = boat.yaw, headYaw = boat.yaw)
            if (boat.shaken) packets += SetActorData(boat.id, hurtData(boat))
        }
        shownBoats.retainAll(ids)
        shownBoats += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The wood boat or chest boat the player uses on a block, by the item the client names, as its wood and whether it has a chest. */
    private fun heldBoat(use: ItemUse): Pair<Int, Boolean>? {
        val held = hand[handSlot]?.stack?.item?.takeIf { it.runtimeId == use.heldItem } ?: return null
        return boatOfItem(held.name)
    }

    /**
     * The player putting a boat of [wood], with a chest or not, on the top
     * of the block [use] clicks, as BDS's BoatItem does: at the point
     * clicked, turned their way plus 90, with air above it and no other boat
     * in the way, within reach. Outside creative, the item is used up.
     */
    private fun useBoatItem(use: ItemUse, face: Face, wood: Int, chest: Boolean) {
        if (use.repeated || !inReach(use.position) || gameMode == GameMode.SPECTATOR) return
        if (gameMode == GameMode.ADVENTURE) return
        val boat = world.placeBoat(wood, chest, use.position, face, use.clickPosition, yaw) ?: return
        useUpHeld()
        log.debug("{} put a {} at {}", name, boat.itemName, boat.at)
    }

    /**
     * The player using [boat]: with a chest boat, crouching opens its chest;
     * otherwise they get in, unless they crouch, into a free seat, the
     * front one first, and one riding something else moves straight over.
     */
    private fun useBoat(boat: Boat) {
        if (eyes().distanceTo(boat.at) > BOAT_REACH) return
        if (boat.chest && sneaking) {
            openBoat(boat)
            return
        }
        if (sneaking || riding == boat.id) return
        val rider = Rider(entityId, PLAYER_RIDER, player = true)
        if (!boat.seats.canAdd(rider)) return
        leaveVehicle(land = false)
        boat.seats.add(rider)
        riding = boat.id
        fallDistance = 0f
        followVehicle()
        // The mount sound at the boat, as BDS plays it.
        showAround(listOf(boat.at.toBlockPos() to LevelSoundEvent("mount", boat.at, -1, boat.identifier, false, boat.id)))
        log.debug("{} got in a {}", name, boat.itemName)
    }

    /** The player getting out of [boat]: beside it, [land], as the game finds them a place, or only let go, going somewhere else. */
    private fun leaveBoat(boat: Boat, land: Boolean) {
        riding = null
        if (!land) {
            boat.seats.remove(entityId)
            return
        }
        val exit = world.leaveBoat(boat, entityId) ?: return
        position = Vec3(exit[0], exit[1], exit[2])
        // Their client is put where Kore landed them, on top of the boat with nowhere beside it to stand.
        landing = position
        fallDistance = 0f
        log.debug("{} got out of a {}", name, boat.itemName)
    }

    /**
     * The player's hit on [boat]: it shakes, and breaks once it's taken
     * enough, or at once for a player in creative, who gets nothing from
     * it. Its riders land where it was, and a chest boat's items spill.
     */
    private fun hitBoat(boat: Boat) {
        val held = heldStack
        val damage = withStrength(attackDamage(held), effects.level(Effect.STRENGTH), effects.level(Effect.WEAKNESS))
        val broke = boat.hurt(damage)
        if (!broke && !creative) return
        val off = world.breakBoat(boat, drops = !creative, game.items)
        for ((id, at) in off) viewers().find { it.entityId == id }?.let { rider ->
            rider.riding = null
            rider.position = Vec3(at[0], at[1], at[2])
            rider.landing = rider.position
        }
        log.debug("{} broke a {}", name, boat.itemName)
    }

    /** The armour stands the client has been shown, by entity ID. */
    private val shownStands = HashSet<Long>()

    /**
     * Shows the client the armour stands in the chunks it has: new ones
     * appear with what they have on, the rest move, pose, wobble, burn and
     * change what they wear, and those gone go. Run once a tick.
     */
    fun syncStands() {
        if (state != State.IN_GAME) return
        val inView = world.stands.filter { it.at.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownStands.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (stand in inView) {
            if (stand.id !in shownStands) {
                packets += AddBoat(stand.id, ARMOR_STAND, stand.at, Vec3(0f, 0f, 0f), stand.yaw, standData(stand))
                packets += standGear(stand)
                continue
            }
            if (stand.shifted) packets += MoveActorAbsolute(stand.id, stand.at, stand.onGround, yaw = stand.yaw, headYaw = stand.yaw)
            val data = listOfNotNull(
                IntItem(ActorDataId.ARMOR_STAND_POSE, stand.pose).takeIf { stand.posed },
                IntItem(ActorDataId.HURT_DIRECTION, stand.hurtDirection).takeIf { stand.wobbled },
                IntItem(ActorDataId.HURT_TIME, stand.hurt).takeIf { stand.wobbled },
                IntItem(ActorDataId.STRUCTURAL_INTEGRITY, STAND_STRUCTURAL).takeIf { stand.wobbled },
                standFlags(stand).takeIf { stand.fireChanged },
            )
            if (data.isNotEmpty()) packets += SetActorData(stand.id, data)
            if (stand.dressed) packets += standGear(stand)
        }
        shownStands.retainAll(ids)
        shownStands += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * The player putting an armour stand from their hand on the side [face]
     * of the block [use] clicks, as BDS's ArmorStandItem does, with no one
     * in the way, within reach. Outside creative, the item is used up.
     */
    private fun useStandItem(use: ItemUse, face: Face) {
        if (use.repeated || !inReach(use.position) || gameMode == GameMode.SPECTATOR || gameMode == GameMode.ADVENTURE) return
        val blockers = viewers().filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }.map { it.hitbox }
        val stand = world.placeStand(use.position, face, yaw, blockers) ?: return
        useUpHeld()
        showAround(stand.at.toBlockPos(), LevelEvent(STAND_PLACED, stand.at, 0))
        log.debug("{} put an armour stand at {}", name, stand.at)
    }

    /**
     * The player clicking [stand]: sneaking turns its pose, otherwise what
     * they hold goes on it, or what's where they clicked comes off into
     * their empty hand, as BDS's ArmorStand does, with the sound of it.
     */
    private fun useStand(stand: ArmorStand, use: ItemUseOnEntity) {
        if (gameMode == GameMode.ADVENTURE) return
        val held = heldStack?.takeIf { it.item.runtimeId == use.heldItem }
        if (held == null && use.heldItem != 0) return
        val done = stand.clickedWith(held, use.clickPosition.y, sneaking, creative) ?: return
        when (done) {
            StandUse.Posed -> return
            is StandUse.PutOne -> if (done.usedUp) useUpHeld()
            is StandUse.Swapped -> {
                hand[handSlot] = done.hand?.let { SlotStack(it, inventory.newStackId()) }
                send(handShown())
            }
        }
        val at = Vec3(stand.position[0], stand.position[1] + 0.5f, stand.position[2])
        showAround(stand.at.toBlockPos(), PlaySound(STAND_DRESSED, at, 1f, 1f))
    }

    /** The world tick the player last used a fishing rod in: a click on a block and one in the air may both come for one use. */
    private var rodUsedAt = -1L

    /** The player as a fishing hook sees them. */
    /** This player as a dispenser sees them: putting armour on fills the slot, the client hears of it, and everyone hears it go on. */
    internal fun armourTaker() = ArmourTaker(entityId, feet, { inventory.armour[it] == null }) { slot, stack ->
        val put = SlotStack(stack, inventory.newStackId())
        inventory.armour[slot] = put
        send(InventorySlot(slot, put.stack, put.id, ARMOUR_WINDOW))
        armourSound(stack.item.name, slot)
    }

    internal fun angler() = Angler(
        entityId, feet, eyes(), yaw, pitch, holdsRod = heldStack?.item?.name == FISHING_ROD,
        visible = isInGame && !dead && gameMode != GameMode.SPECTATOR, vehicle = riding,
    )

    /**
     * The player using the fishing rod they hold, as BDS's FishingRodItem
     * does: with a hook out it reels in, a hooked player or mob pulled their
     * way and a biting fish caught, and the rod wears by what that did;
     * without one it casts, with the rod's Lure and Luck of the Sea.
     */
    private fun useRod() {
        if (!world.features.projectiles || rodUsedAt == world.gameTime) return
        rodUsedAt = world.gameTime
        world.hookOf(entityId)?.let { hook ->
            val anglers = viewers().filter { it.isInGame }.map { it.angler() }
            val reeled = world.retrieve(hook, angler(), game.items, game.enchantments, anglers, game.random)
            reeled.pulledPlayer?.let { id -> viewers().find { it.entityId == id }?.pulledBy(reeled.pull!!) }
            if (reeled.wear > 0 && !creative) wearHeld(reeled.wear, unforeseen = true)
            log.debug("{} reeled in", name)
            return
        }
        val rod = heldStack ?: return
        val hook = world.castHook(angler(), delta, rod.levelOf(LURE), rod.levelOf(LUCK_OF_THE_SEA).toFloat())
        // The cast is the hook's own throw, the bobber's whoosh, from where it starts. As the player's, the client plays an eye of ender's launch.
        showAround(hook.at.toBlockPos(), LevelSoundEvent(LevelSoundEvent.THROW, hook.at, -1, entityType = FISHING_HOOK, entityId = hook.id))
        log.debug("{} cast a hook from {}", name, hook.at)
    }

    /** The player pulled at [velocity] by a fishing rod reeling them in, which their client moves them by. */
    internal fun pulledBy(velocity: Vec3) = send(SetActorMotion(entityId, velocity))

    /** The player hooked by a fishing hook at [from]: they flinch, as from a projectile, and are pushed away from it. */
    internal fun hookedFrom(from: Vec3) {
        viewers().forEach { it.showHurt(entityId, DamageCause.PROJECTILE) }
        knockBack(from)
    }

    /** The fishing hooks the client has been shown, by entity ID. */
    private val shownHooks = HashSet<Long>()

    /**
     * Shows the client the fishing hooks in the chunks it has: new ones
     * appear with their line to their angler, the rest move, hook what
     * they hit, and show their fish coming and biting, and those gone go.
     * Run once a tick.
     */
    fun syncHooks() {
        if (state != State.IN_GAME) return
        val inView = world.hooks.filter { it.at.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownHooks.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (hook in inView) {
            if (hook.id !in shownHooks) {
                packets += AddBoat(hook.id, FISHING_HOOK, hook.at, Vec3(hook.velocity[0], hook.velocity[1], hook.velocity[2]), hook.yaw, hookData(hook))
                continue
            }
            if (hook.flagsChanged) packets += SetActorData(hook.id, listOfNotNull(hookFlags(hook), hook.target?.let { LongItem(ActorDataId.TARGET, it) }))
            for (news in hook.news) when (news) {
                is HookNews.Fish -> {
                    packets += SetActorData(hook.id, listOfNotNull(FloatItem(ActorDataId.FISH_X, news.x), FloatItem(ActorDataId.FISH_Z, news.z), news.angle?.let { FloatItem(ActorDataId.FISH_ANGLE, it) }))
                    news.event?.let { packets += ActorEvent(hook.id, it, 0) }
                }
                HookNews.Bite -> packets += ActorEvent(hook.id, org.koremc.world.FISHHOOK_HOOKTIME, 0)
                is HookNews.Hooked -> {}
            }
            // BDS sends no moves of a hook hanging on something, which players place themselves.
            if (hook.moved && hook.target == null) packets += MoveActorAbsolute(hook.id, hook.at, hook.onGround, pitch = hook.pitch, yaw = hook.yaw, headYaw = hook.yaw)
        }
        shownHooks.retainAll(ids)
        shownHooks += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The lit TNT the client has been shown, by entity ID. */
    private val shownTnt = HashSet<Long>()

    /** Shows the client the lit TNT in the chunks it has: new TNT appears, the rest moves and burns its fuse, and what's gone goes. Run once a tick. */
    fun syncTnt() {
        if (state != State.IN_GAME) return
        val inView = world.primedTnt.filter { it.shown.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownTnt.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (lit in inView) {
            if (lit.id !in shownTnt) {
                packets += AddBoat(lit.id, TNT, lit.shown, Vec3(lit.velocity[0], lit.velocity[1], lit.velocity[2]), 0f, tntData(lit))
                continue
            }
            if (lit.shifted) packets += MoveActorAbsolute(lit.id, lit.shown, lit.onGround, yaw = 0f, headYaw = 0f)
            packets += SetActorData(lit.id, listOf(IntItem(ActorDataId.FUSE_TIME, lit.fuse)))
        }
        shownTnt.retainAll(ids)
        shownTnt += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The minecarts the client has been shown, by their entity IDs. */
    private val shownCarts = HashSet<Long>()

    /**
     * Shows the client the carts in the chunks it has: those it hasn't seen
     * appear, the rest move, shake from hits and burn their fuses, and those
     * gone go. Run once a tick.
     */
    fun syncCarts() {
        if (state != State.IN_GAME) return
        val inView = world.carts.filter { it.at.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownCarts.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (cart in inView) {
            if (cart.id !in shownCarts) {
                packets += AddBoat(cart.id, cart.kind.identifier, cart.at, Vec3(cart.velocity[0], cart.velocity[1], cart.velocity[2]), cart.yaw, cartData(cart, world))
                continue
            }
            if (cart.shifted) packets += MoveActorAbsolute(cart.id, cart.at, cart.onGround, yaw = cart.yaw, headYaw = cart.yaw)
            // A TNT cart lit shows its prime, and its flags and fuse with it.
            if (cart.primed) packets += ActorEvent(cart.id, CART_PRIMED, 0)
            if (cart.shaken) packets += SetActorData(cart.id, cartHurtData(cart))
        }
        shownCarts.retainAll(ids)
        shownCarts += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The kind of minecart the player uses on a block, by the item the client names. */
    private fun heldCart(use: ItemUse): CartKind? {
        val held = heldStack?.item?.takeIf { it.runtimeId == use.heldItem } ?: return null
        return CartKind.of(held.name)
    }

    /**
     * The player putting a minecart on the rail [use] clicks, as BDS's
     * MinecartItem does: in the middle of its block, with no cart in the
     * way. Outside creative, the item is used up.
     */
    private fun useCartItem(use: ItemUse, kind: CartKind) {
        if (use.repeated || !inReach(use.position) || gameMode == GameMode.SPECTATOR || gameMode == GameMode.ADVENTURE) return
        val cart = world.placeCart(kind, use.position) ?: return
        useUpHeld()
        log.debug("{} put a {} at {}", name, kind.identifier, cart.at)
    }

    /**
     * The player using [cart]: getting in a plain one, unless crouching,
     * opening a chest or hopper cart, or lighting a TNT cart with flint and
     * steel, which wears by one.
     */
    private fun useCart(cart: Minecart) {
        if (eyes().distanceTo(cart.at) > CART_REACH) return
        when (cart.kind) {
            CartKind.PLAIN -> {
                val seats = cart.seats ?: return
                if (sneaking || riding == cart.id) return
                val rider = Rider(entityId, PLAYER_RIDER, player = true)
                if (!seats.canAdd(rider)) return
                if (riding != null) leaveVehicle(land = false)
                seats.add(rider)
                riding = cart.id
                fallDistance = 0f
                followVehicle()
                showAround(listOf(cart.at.toBlockPos() to LevelSoundEvent("mount", cart.at, -1, cart.kind.identifier, false, cart.id)))
                log.debug("{} got in a minecart", name)
            }
            CartKind.CHEST, CartKind.HOPPER -> openCart(cart)
            CartKind.TNT -> {
                if (heldStack?.item?.name != FLINT_AND_STEEL) return
                val news = mutableListOf<CartNews>()
                world.primeCart(cart, TNT_CART_FUSE, news)
                if (news.isEmpty()) return
                viewers().showCartNews(news, game)
                if (!creative) wearHeld(1)
            }
        }
    }

    /** The player put off what they rode at [at], by its breaking, and told where they are. */
    internal fun landOff(at: FloatArray) {
        riding = null
        position = Vec3(at[0], at[1], at[2])
        landing = position
        fallDistance = 0f
    }

    /** The player getting out of [cart]: beside it, [land], as the game finds them a place, or only let go, going somewhere else. */
    private fun leaveCart(cart: Minecart, land: Boolean) {
        riding = null
        if (!land) {
            cart.seats?.remove(entityId)
            return
        }
        val exit = world.leaveCart(cart, entityId) ?: return
        cart.thrownOff.remove(entityId)
        position = Vec3(exit[0], exit[1], exit[2])
        landing = position
        fallDistance = 0f
        log.debug("{} got out of a minecart", name)
    }

    /**
     * The player's hit on [cart]: it shakes, and breaks once it's taken
     * enough, or at once for a player in creative, who gets nothing from
     * it. Its rider lands where it was, and what's inside spills.
     */
    private fun hitCart(cart: Minecart) {
        val damage = withStrength(attackDamage(heldStack), effects.level(Effect.STRENGTH), effects.level(Effect.WEAKNESS))
        val broke = cart.hurt(damage)
        if (!broke && !creative) return
        viewers().landRiders(world.breakCart(cart, drops = !creative, game.items))
        log.debug("{} broke a {}", name, cart.kind.identifier)
    }

    /** Opens [cart]'s slots for the player, a chest cart's as a chest's window and a hopper cart's as a hopper's, naming the cart. Whether it opened. */
    private fun openCart(cart: Minecart): Boolean {
        val slots = cart.slots ?: return false
        if (gameMode == GameMode.SPECTATOR || dead) return false
        closeWindow(reply = true)
        val pos = cart.at.toBlockPos()
        val type = if (cart.kind == CartKind.HOPPER) ContainerType.HOPPER else ContainerType.CONTAINER
        val opened = Window(nextWindowId(), type, pos, storage = null, blocks = emptyList(), view = slots, cart = cart)
        opened.shownSlots = slots.contents()
        window = opened
        inventory.opened = OpenContainer.named(ContainerName.LEVEL_ENTITY, slots)
        send(ContainerOpen(opened.id, type, pos, entityId = cart.id), contentsOf(opened))
        log.debug("{} opened a {}", name, cart.kind.identifier)
        return true
    }

    /** Opens [boat]'s chest for the player, as a plain chest's window naming the boat. Whether it opened. */
    private fun openBoat(boat: Boat): Boolean {
        val slots = boat.slots ?: return false
        if (gameMode == GameMode.SPECTATOR || dead) return false
        closeWindow(reply = true)
        val pos = boat.at.toBlockPos()
        val opened = Window(nextWindowId(), ContainerType.CONTAINER, pos, storage = null, blocks = emptyList(), view = slots, boat = boat)
        opened.shownSlots = slots.contents()
        window = opened
        inventory.opened = OpenContainer.named(ContainerName.LEVEL_ENTITY, slots)
        send(ContainerOpen(opened.id, ContainerType.CONTAINER, pos, entityId = boat.id), contentsOf(opened))
        log.debug("{} opened a {}", name, boat.itemName)
        return true
    }

    /**
     * A riding player using [held], a carrot on a stick on a pig: their
     * mount boosts, if it's `minecraft:boostable` by it, with the boost
     * sound, and the stick wears by the boost item's damage, becoming its
     * replacement, a fishing rod, once it breaks. Returns whether it did.
     */
    private fun boostMount(held: String): Boolean {
        val mob = riding?.let(world::mobWith) ?: return false
        val boosted = mob.boost(held) ?: return false
        viewers().showMobNews(listOf(MobNews(mob, sound = BOOST)))
        if (!creative && boosted.damage > 0) {
            wearHeld(boosted.damage, unforeseen = true)
            if (heldStack == null) boosted.replace?.let(game.items::of)?.let { replaced ->
                hand[handSlot] = SlotStack(replaced, inventory.newStackId())
                send(handShown())
            }
        }
        log.debug("{} boosted their {}", name, mob.kind.title)
        return true
    }

    /** How long the riding player has held jump, the game's RideJumpTriggerSystem's count. */
    private val rideJump = IntArray(1)

    /** Where a rider thrown off is put, sent once they're told they're off. */
    private var landing: Vec3? = null

    /** One rider's link as a client was shown it: what it rides, whether behind the first rider, and where its seat is. */
    private data class ShownLink(val vehicle: Long, val passenger: Boolean, val seat: Vec3)

    /** The riders the client has been shown on what they ride, by their entity IDs. */
    private val shownLinks = HashMap<Long, ShownLink>()

    /**
     * Shows the client who rides the mobs it sees, as the game links them:
     * players it sees, or this one, getting on, off, or moving to another
     * seat, each with its seat before its link. A rider or vehicle gone from
     * view goes without a word. Run once a tick, after mobs and players are
     * shown.
     */
    fun syncLinks() {
        if (state != State.IN_GAME) return
        val wanted = HashMap<Long, ShownLink>()
        for (mob in world.mobs) {
            val seats = mob.seats ?: continue
            if (mob.id !in shownMobs) continue
            for (rider in seats.riders) {
                if (rider.id != entityId && rider.id !in shownPlayers && rider.id !in shownMobs) continue
                val o = seats.seatOffset(rider.id)
                wanted[rider.id] = ShownLink(mob.id, seats.passenger(rider.id), Vec3(o[0], o[1], o[2]))
            }
        }
        // Who rides the boats it sees.
        for (boat in world.boats) {
            if (boat.id !in shownBoats) continue
            for (rider in boat.seats.riders) {
                if (rider.id != entityId && rider.id !in shownPlayers && rider.id !in shownMobs) continue
                val o = boat.seats.seatOffset(rider.id)
                wanted[rider.id] = ShownLink(boat.id, boat.seats.passenger(rider.id), Vec3(o[0], o[1], o[2]))
            }
        }
        // Who rides the carts it sees.
        for (cart in world.carts) {
            if (cart.id !in shownCarts) continue
            val seats = cart.seats ?: continue
            for (rider in seats.riders) {
                if (rider.id != entityId && rider.id !in shownPlayers && rider.id !in shownMobs) continue
                val o = seats.seatOffset(rider.id)
                wanted[rider.id] = ShownLink(cart.id, seats.passenger(rider.id), Vec3(o[0], o[1], o[2]))
            }
        }
        // The parrots on the shoulders of players it sees, or this one's.
        for ((player, seats) in world.shoulders) {
            if (player != entityId && player !in shownPlayers) continue
            for (rider in seats.riders) {
                if (rider.id !in shownMobs) continue
                val o = seats.seatOffset(rider.id)
                wanted[rider.id] = ShownLink(player, seats.passenger(rider.id), Vec3(o[0], o[1], o[2]))
            }
        }
        val packets = mutableListOf<ServerPacket>()
        for ((rider, was) in shownLinks) {
            val now = wanted[rider]
            val seen = rider == entityId || rider in shownPlayers || rider in shownMobs
            val vehicleSeen = was.vehicle in shownMobs || was.vehicle in shownBoats || was.vehicle in shownCarts || was.vehicle == entityId || was.vehicle in shownPlayers
            if (now?.vehicle != was.vehicle && vehicleSeen && seen) packets += actorLink(was.vehicle, rider, on = false)
        }
        for ((rider, now) in wanted) {
            if (shownLinks[rider] == now) continue
            val seat = (world.mobWith(now.vehicle)?.seats ?: world.boatWith(now.vehicle)?.seats ?: world.cartWith(now.vehicle)?.seats ?: world.shoulders[now.vehicle])?.seat(rider)
            packets += SetActorData(
                rider,
                listOf(
                    Vec3Item(ActorDataId.SEAT_OFFSET, now.seat),
                    ByteItem(ActorDataId.SEAT_LOCK_ROTATION, if (seat?.lockRotation != null) 1 else 0),
                    FloatItem(ActorDataId.SEAT_LOCK_DEGREES, seat?.lockRotation ?: 0f),
                    ByteItem(ActorDataId.SEAT_ROTATION_OFFSET, if (seat != null && seat.rotateBy != 0f) 1 else 0),
                    FloatItem(ActorDataId.SEAT_ROTATION_DEGREES, seat?.rotateBy ?: 0f),
                ),
            )
            packets += actorLink(now.vehicle, rider, on = true, passenger = now.passenger)
        }
        shownLinks.clear()
        shownLinks.putAll(wanted)
        landing?.let { packets += MovePlayer(entityId, it, pitch, yaw, yaw, onGround = false, teleport = true) }
        landing = null
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * Shows the client the mobs in the chunks it has: those it hasn't seen
     * appear, the rest move, and change as they grow up, are sheared or dyed,
     * fall in love or burn, and those gone go. Run once a tick.
     */
    fun syncMobs() {
        if (state != State.IN_GAME) return
        val inView = if (!world.features.mobs) emptyList() else world.mobIndex?.inView(sentChunks) ?: world.mobs.filter { it.position.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownMobs.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (mob in inView) {
            if (mob.id !in shownMobs) {
                packets += addMob(mob)
                mob.bodyArmour?.let { packets += ShowArmour(mob.id, emptyList(), it) }
                packets += gearOf(mob)
                continue
            }
            // A horse this player's client drives is where their client put it.
            val drives = riding == mob.id && mob.clientDriven(entityId)
            if (mob.moved && !drives) packets += MoveActorAbsolute(mob.id, mob.position, mob.onGround, teleport = mob.snapped, pitch = mob.pitch, yaw = mob.yaw, headYaw = mob.headYaw)
            if (mob.reshaped) {
                val data = mobData(flagsOf(mob), mob.scale, mob.width, mob.height, mob.shownColour, mob.variant, mob.markVariant, mob.jumpDuration, mob.shownMarkers, mob.traits.breathable.total)
                packets += SetActorData(mob.id, data + mobExtra(mob), properties = mob.shownProperties, floatProperties = mob.shownFloatProperties)
            }
            // Its health as it's hurt or heals, as BDS sends it with each, which an iron golem's cracks show.
            if (mob.healthChanged && !mob.dead) packets += UpdateAttributes(mob.id, listOf(Attribute(MOB_HEALTH, 0f, mob.maxHealth, mob.health, mob.maxHealth)))
            if (mob.armourChanged) packets += ShowArmour(mob.id, emptyList(), mob.bodyArmour)
            if (mob.gearChanged) packets += gearOf(mob)
        }
        shownMobs.retainAll(ids)
        shownMobs += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * Shows the client the clouds lingering potions left in the chunks it
     * has: they appear, in their potion's colour, shrink as they do, and go.
     * Run once a tick.
     */
    /** The leash knots the client's been shown. */
    private val shownKnots = HashSet<Long>()

    /** Shows the client the leash knots on fences in the chunks it has: they appear, and go. Run once a tick, before mobs, whose leads they hold. */
    fun syncKnots() {
        if (state != State.IN_GAME) return
        val inView = world.knots.filter { it.value.chunk in sentChunks }
        val packets = shownKnots.filter { it !in inView }.map(::RemoveActor).toMutableList<ServerPacket>()
        for ((id, pos) in inView) if (id !in shownKnots) packets += AddLeashKnot(id, knotAt(pos))
        shownKnots.retainAll(inView.keys)
        shownKnots += inView.keys
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    fun syncClouds() {
        if (state != State.IN_GAME) return
        val inView = world.clouds.filter { it.position.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownClouds.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (cloud in inView) {
            when {
                cloud.id !in shownClouds -> packets += AddEffectCloud(cloud.id, cloud.position, cloud.radius, potionColour(cloud.potion))
                cloud.reshaped -> packets += SetActorData(cloud.id, listOf(FloatItem(ActorDataId.CLOUD_RADIUS, cloud.radius)))
            }
        }
        shownClouds.retainAll(ids)
        shownClouds += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * Shows the client what's been thrown and is flying in the chunks it
     * has: those it hasn't seen appear, the rest move, and those gone go.
     * Run once a tick.
     */
    fun syncProjectiles() {
        if (state != State.IN_GAME) return
        val inView = world.projectileIndex?.inView(sentChunks) ?: world.projectiles.filter { it.position.toBlockPos().chunk in sentChunks }
        val ids = inView.mapTo(HashSet()) { it.id }
        val packets = shownProjectiles.filter { it !in ids }.map(::RemoveActor).toMutableList<ServerPacket>()
        for (projectile in inView) {
            if (projectile.id !in shownProjectiles) {
                // An egg's climate variant is the egg entity's only property.
                val properties = listOfNotNull(projectile.kind.climate?.let { 0 to it })
                packets += AddProjectile(
                    projectile.id, projectile.kind.entity, projectile.thrower, projectile.position, projectile.velocity, projectile.pitch, projectile.yaw,
                    flagsOf(projectile), properties, projectile.arrow?.potion, projectile.potion,
                    projectile.item?.takeIf { projectile.kind == ProjectileKind.FIREWORK }?.let(::fireworkDisplay),
                    projectile.kind.width, projectile.kind.height,
                )
                continue
            }
            // An arrow that caught fire, or whose fire went out, is seen to.
            if (projectile.fireChanged && !projectile.moved) packets += SetActorData(projectile.id, listOf(flagsItem(setOf(ActorFlag.HAS_GRAVITY, ActorFlag.CAN_CLIMB) + flagsOf(projectile))))
            if (!projectile.moved) continue
            val landed = projectile.stuckIn != null
            // A fireball's shown a few ticks ahead, so the client, gliding it there, draws it where it is.
            val shownAt = if (projectile.kind.shownAhead && !landed) projectile.ahead() else projectile.position
            packets += MoveActorAbsolute(projectile.id, shownAt, onGround = false, teleport = landed || projectile.snapped, pitch = projectile.pitch, yaw = projectile.yaw)
            // An arrow that's landed trails no sparks, and a trident setting off back shows it.
            if ((landed && projectile.arrow?.critical == true) || projectile.setOffBack || projectile.fireChanged) {
                packets += SetActorData(projectile.id, listOf(flagsItem(setOf(ActorFlag.HAS_GRAVITY, ActorFlag.CAN_CLIMB) + flagsOf(projectile))))
            }
        }
        shownProjectiles.retainAll(ids)
        shownProjectiles += ids
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /** The flags of [projectile]'s own: an arrow's sparks, while it flies, and its fire, a ghast fireball's flames, a trident's shine, and flying back, and a lingering potion's look. */
    private fun flagsOf(projectile: Projectile) = setOfNotNull(
        ActorFlag.CRITICAL.takeIf { projectile.arrow?.critical == true && projectile.stuckIn == null },
        // A ghast's fireball is drawn in flames, as the game shows it.
        ActorFlag.ON_FIRE.takeIf { projectile.burning || projectile.kind == ProjectileKind.FIREBALL },
        ActorFlag.ENCHANTED.takeIf { projectile.item?.enchantments?.isNotEmpty() == true },
        ActorFlag.RETURN_TRIDENT.takeIf { projectile.returning },
        ActorFlag.LINGERING.takeIf { projectile.kind == ProjectileKind.LINGERING_POTION },
    )

    /** Where the player can be hit, as tall as they are now. */
    internal val hitbox: Box get() = Box.of(feet, PLAYER_WIDTH, playerHeight())

    /**
     * The player hit by [projectile], thrown by [thrower]: unless their
     * shield's up and covers it, or it's another player's and the pvp rule
     * says no, it hurts them, by as much as its kind does, a snowball, egg
     * or ender pearl by nothing, and knocks them back the way it flew, if
     * it's the first hurt in a while. A wind charge knocks them back even
     * through their shield.
     */
    internal fun hitBy(projectile: Projectile, thrower: Session?) {
        if (thrower != null && thrower !== this && !world.rules.pvp) return
        val flew = projectile.velocity
        val from = Vec3(feet.x - flew.x, feet.y, feet.z - flew.z)
        if (blocks(projectile.position, weapon = null, damage = 0f)) {
            if (projectile.kind.windCharge) knockBack(from)
            return
        }
        val fresh = !vitals.inGrace
        if (hurt(projectile.kind.impact, DamageCause.PROJECTILE, by = thrower) && fresh) knockBack(from)
    }

    /**
     * The player caught in a firework rocket's burst at [at], shot by
     * [shooter], which hurts them by [damage], and knocks them back, if it's
     * the first hurt in a while, unless their shield covers it, or it's
     * another player's and the pvp rule says no.
     */
    internal fun caughtInFirework(at: Vec3, damage: Float, shooter: Session?) {
        if (shooter != null && shooter !== this && !world.rules.pvp) return
        if (blocks(at, weapon = null, damage)) return
        val fresh = !vitals.inGrace
        if (hurt(damage, DamageCause.FIREWORKS, by = shooter) && fresh) knockBack(at)
    }

    /**
     * The player caught in a wind charge's burst at [at]: pushed away from
     * it, on top of how they were moving, the harder the nearer, unless
     * they're flying in creative, and the fall they've made so far does them
     * no harm.
     */
    internal fun blownFrom(at: Vec3) {
        if (flying && gameMode == GameMode.CREATIVE) return
        val push = world.windBurstPush(at, feet, eyes(), hitbox) ?: return
        fallDistance = 0f
        send(SetActorMotion(entityId, Vec3(delta.x + push.x, delta.y + push.y, delta.z + push.z)))
        log.debug("{} was blown {} by a wind charge", name, push)
    }

    /**
     * The player shot by [arrow], by [shooter]: unless it's another player's
     * and the pvp rule says no, or their shield covers it, it hurts them by
     * how fast it went, and if it's their first hurt in a while, knocks them
     * back the way it flew, the further for Punch. One that burns sets them
     * burning, and a tipped one gives them a share of its potion's effects.
     * The Thorns on what they wear may prick whoever shot it. Returns
     * whether it hurt them: one that didn't bounces off.
     */
    internal fun shotBy(arrow: Projectile, shooter: Session?, killer: String? = null): Boolean {
        val shot = arrow.arrow ?: return false
        if (shooter != null && shooter !== this && !world.rules.pvp) return false
        val flew = arrow.velocity
        val damage = arrowDamage(shot.damage, sqrt(flew.x * flew.x + flew.y * flew.y + flew.z * flew.z), shot.critical)
        if (shot.piercing == 0 && blocks(arrow.position, weapon = null, damage)) return false
        val fresh = !vitals.inGrace
        if (!hurt(damage, DamageCause.ARROW, by = shooter, killer = killer)) return false
        if (fresh) knockBack(Vec3(feet.x - flew.x, feet.y, feet.z - flew.z), HitPush(KNOCKBACK_FORCE + shot.punch * PUNCH_PER_LEVEL, KNOCKBACK_HEIGHT))
        if (arrow.burning) setOnFire(FLAME_TICKS)
        // A tipped one gives its potion's effects, for an eighth as long; a mob's only its first.
        for (effect in tippedEffects(shot.potion, byMob = killer != null)) if (!tookInstantly(effect.level, by = shooter)) giveEffect(effect.level, effect.ticks, ambient = false)
        if (shooter != null && shooter !== this && !dead) prick(shooter)
        return true
    }

    /**
     * The player hit by what a mob shot, [shot], or a player turned back,
     * [thrower]: unless it's another player's and the pvp rule says no, or
     * their shield covers it, it hurts them as hard as it hits, the message
     * naming [killer], the mob that shot it, and if it's their first hurt in
     * a while, knocks them back the way it flew, but for llama spit. A
     * blaze's fireball sets them alight, a shulker's bullet lifts them off
     * their feet, and a wither's skull withers them, the longer the harder
     * the world. Returns whether it reached them.
     */
    internal fun struckBy(shot: Projectile, thrower: Session?, killer: String?): Boolean {
        if (thrower != null && thrower !== this && !world.rules.pvp) return false
        val kind = shot.kind
        if (blocks(shot.position, weapon = null, damage = kind.impact)) return false
        if (kind.impact > 0f) {
            val fresh = !vitals.inGrace
            val fireball = kind == ProjectileKind.FIREBALL || kind == ProjectileKind.SMALL_FIREBALL
            if (!hurt(kind.impact, if (fireball) DamageCause.FIREBALL else DamageCause.PROJECTILE, by = thrower, killer = killer)) return false
            val flew = shot.velocity
            // A ghast's fireball pushes by its blast alone, as its impact_damage has no knockback.
            if (fresh && kind != ProjectileKind.LLAMA_SPIT && kind != ProjectileKind.FIREBALL) knockBack(Vec3(feet.x - flew.x, feet.y, feet.z - flew.z))
        }
        when {
            kind == ProjectileKind.SMALL_FIREBALL -> setOnFire(SHOT_FIRE_TICKS)
            kind == ProjectileKind.SHULKER_BULLET -> giveEffect(EffectLevel(Effect.LEVITATION), LEVITATION_TICKS, ambient = false)
            kind.witherSkull -> witherTicks(world.difficulty)?.let { giveEffect(EffectLevel(Effect.WITHER, 1), it, ambient = false) }
        }
        return true
    }

    /**
     * The player hit by [trident], thrown by [thrower]: unless it's another
     * player's and the pvp rule says no, or their shield covers it, it hurts
     * them, the more for Impaling if they're in water or rain, and if it's
     * their first hurt in a while, knocks them back the way it flew. The
     * Thorns on what they wear may prick whoever threw it. Returns whether
     * it hurt them: one that did falls away, and one that didn't bounces off.
     */
    internal fun stabbedBy(trident: Projectile, thrower: Session?): Boolean {
        if (thrower != null && thrower !== this && !world.rules.pvp) return false
        val impaling = if (inWaterOrRain) impalingDamage(trident.item?.levelOf(IMPALING) ?: 0) else 0f
        val damage = TRIDENT_DAMAGE + impaling
        if (blocks(trident.position, weapon = null, damage)) return false
        val fresh = !vitals.inGrace
        if (!hurt(damage, DamageCause.TRIDENT, by = thrower)) return false
        val flew = trident.velocity
        if (fresh) knockBack(Vec3(feet.x - flew.x, feet.y, feet.z - flew.z))
        if (thrower != null && thrower !== this && !dead) prick(thrower)
        return true
    }

    /** Whether lightning would strike the player for a trident's Channeling: out in the rain, in a thunderstorm. */
    internal val channelsLightning get() = world.weather.thundering && world.rainingAt(position.toBlockPos())

    /**
     * Picks up the arrows stuck in blocks within the player's reach: one
     * that was used up shooting it goes among their items, as their arrow,
     * tipped as it was, as there's room for it, and one spared being used
     * up, by creative or Infinity, goes, giving them nothing. Those around
     * see it fly to them. Tridents are picked up too, as they were thrown,
     * by anyone, but one with Loyalty, or thrown in creative, which gives
     * nothing back, only by whoever threw it, who picks up one flying back
     * to them as it reaches them. Run once a tick.
     */
    fun collectProjectiles() {
        if (state != State.IN_GAME || gameMode == GameMode.SPECTATOR || dead) return
        val reach = hitbox.grown(ARROW_PICKUP_ACROSS, ARROW_PICKUP_UP)
        for (projectile in world.projectiles.filter(::canPickUp)) {
            if (!reach.overlaps(Box.around(projectile.position))) continue
            val stack = when {
                projectile.arrow?.returned == true -> game.items.of(ARROW, aux = projectile.arrow.potion?.plus(1) ?: 0) ?: continue
                projectile.kind == ProjectileKind.TRIDENT && !projectile.fromCreative -> projectile.item ?: continue
                // One shot in creative or with Infinity gives nothing back, and only a player in creative clears it, as on BDS.
                gameMode != GameMode.CREATIVE -> continue
                else -> null
            }
            if (stack != null) {
                val (slots, left) = inventory.add(stack)
                if (left > 0) continue
                send(*slots.map(::slotOf).toTypedArray())
            }
            showAround(projectile.position.toBlockPos(), TakeItemActor(projectile.id, entityId))
            world.removeProjectile(projectile.id)
        }
    }

    /** Whether the player could pick [projectile] up, coming within reach of it: an arrow or a trident that's landed, or flying back to them. */
    private fun canPickUp(projectile: Projectile) = when (projectile.kind) {
        ProjectileKind.ARROW -> projectile.stuckIn != null && projectile.stuckFor > ARROW_PICKUP_DELAY
        ProjectileKind.TRIDENT -> {
            val theirs = projectile.thrower == entityId
            (theirs || (projectile.loyalty == 0 && !projectile.fromCreative)) && (projectile.returning || (projectile.stuckIn != null && projectile.stuckFor > ARROW_PICKUP_DELAY))
        }
        else -> false
    }

    /** Takes the player to [at], where an ender pearl they threw landed, which hurts them as a fall does, unless they've died since. */
    internal fun arriveByPearl(at: Vec3) {
        if (dead || !isInGame) return
        showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.TELEPORT, position, -1))
        teleport(at, yaw, pitch)
        hurt(ENDER_PEARL_DAMAGE, DamageCause.FALL)
    }

    /**
     * What others see of a player at a moment: where they are and which way
     * they look, whether they sneak or sprint, and what they hold.
     */
    private data class Look(
        val position: Vec3,
        val pitch: Float,
        val yaw: Float,
        val headYaw: Float,
        val onGround: Boolean,
        val sneaking: Boolean,
        val sprinting: Boolean,
        val swimming: Boolean,
        val gliding: Boolean,
        val heldSlot: Int,
        val held: ItemStack?,
        val offhand: ItemStack?,
        /** What they wear, from the head down. */
        val armour: List<ItemStack?>,
        /** The effects whose particles show around them. */
        val effects: Long,
        /** Whether Invisibility hides them, whether they burn, whether they eat or draw a bow, and whether they hold up a shield. */
        val invisible: Boolean,
        val onFire: Boolean,
        val eating: Boolean,
        val shieldUp: Boolean,
        /** Whether they spin, launched by Riptide. */
        val spinning: Boolean,
        /** The head of the bed they sleep in. */
        val sleeping: BlockPos? = null,
    )

    /**
     * A mob's melee hit, by its `minecraft:attack`: its damage, less on easy
     * and more on hard as the game scales a monster's, none on peaceful,
     * knocking them back from it, with the effect its hit gives, as a
     * husk's hunger.
     */
    /**
     * The player caught in [blast], set off by [by]: hurt by how near and
     * open to it they are, by the world's difficulty, and thrown away from
     * it.
     */
    internal fun blownUpBy(blast: Blast, by: Mob?, lighter: Session? = null) {
        if (!reaches(blast.power, blast.at.distanceTo(feet))) return
        val seen = world.exposure(blast.at, hitbox)
        val (base, impact) = explosionImpact(blast.power, blast.at.distanceTo(feet), seen) ?: return
        val damage = when (world.difficulty) {
            Difficulty.PEACEFUL -> 0f
            Difficulty.EASY -> minOf(base / 2f + 1f, base)
            Difficulty.NORMAL -> base
            Difficulty.HARD -> base * 1.5f
        }
        if (damage > 0f) {
            val killer = by?.let { "%entity.${it.kind.entity.removePrefix("minecraft:")}.name" }
            when {
                killer != null || lighter != null -> hurt(damage, DamageCause.EXPLOSION, by = lighter.takeIf { by == null }, killer = killer)
                // A block going off, a respawn anchor's, is the game's design, as BDS's message puts it.
                blast.byBlock -> hurt(damage, DamageCause.BAD_RESPAWN_POINT)
                else -> hurt(damage, DamageCause.BLAST)
            }
        }
        if (flying && gameMode == GameMode.CREATIVE) return
        val push = awayFrom(eyes(), blast.at, impact)
        send(SetActorMotion(entityId, Vec3(delta.x + push.x, delta.y + push.y, delta.z + push.z)))
    }

    /** The mob that last hurt the player, the one they last hit, and how many hits they've made, which their pets' owner goals read. */
    private var hurtByMob: Long? = null
    private var hurtMob: Long? = null
    private var mobHits = 0

    internal fun hitByMob(mob: Mob, random: kotlin.random.Random) {
        val attack = mob.traits.attack ?: return
        val (low, high) = attack.damage
        // A weapon in its hand hits harder by as much as it would for a player.
        val weapon = mob.mainhand?.let { attackDamage(it) - attackDamage(null) } ?: 0f
        val base = (if (high > low) low + random.nextFloat() * (high - low) else low) + weapon
        val damage = when (world.difficulty) {
            Difficulty.PEACEFUL -> 0f
            Difficulty.EASY -> minOf(base / 2f + 1f, base)
            Difficulty.NORMAL -> base
            Difficulty.HARD -> base * 1.5f
        }
        if (damage <= 0f) return
        val fresh = !vitals.inGrace
        if (!hurt(damage, DamageCause.MOB, killer = "%entity.${mob.kind.entity.removePrefix("minecraft:")}.name")) return
        hurtByMob = mob.id
        if (fresh) knockBack(mob.position, mob.traits.knockback?.let { (force, lift) -> HitPush(force, lift) } ?: HitPush.PLAIN)
        val effect = attack.effect?.removePrefix("minecraft:")?.let { name -> EFFECT_KINDS.find { it.name == name } } ?: return
        if (attack.effectSeconds > 0f) giveEffect(EffectLevel(effect.id), (attack.effectSeconds * TICKS_PER_SECOND).toInt(), ambient = false)
    }

    /**
     * A mob's spear charge hitting the player, as Basalt ports the game's:
     * thrown off what they ride if it was fast enough; then its attack and
     * the damage the closing speed adds, scaled by the difficulty, and its
     * push, each only if the charge's conditions held.
     */
    internal fun spearedByMob(mob: Mob, hit: org.koremc.entity.KineticOutcome) {
        if (hit.dismount && riding != null) leaveVehicle(land = true)
        val bonus = hit.damage
        val fresh = !vitals.inGrace
        if (bonus != null) {
            val base = (mob.traits.attack?.damage?.first ?: 1f) + bonus
            val damage = when (world.difficulty) {
                Difficulty.PEACEFUL -> 0f
                Difficulty.EASY -> minOf(base / 2f + 1f, base)
                Difficulty.NORMAL -> base
                Difficulty.HARD -> base * 1.5f
            }
            if (damage > 0f && hurt(damage, DamageCause.MOB, killer = "%entity.${mob.kind.entity.removePrefix("minecraft:")}.name")) hurtByMob = mob.id
            else if (!hit.knockback) return
        }
        if (hit.knockback && fresh) knockBack(mob.position, mob.traits.knockback?.let { (force, lift) -> HitPush(force, lift) } ?: HitPush.PLAIN)
    }

    /** A mob, [by], hit by [guardian]'s spikes. */
    internal fun spikeMob(by: Long, guardian: Mob) {
        val attacker = world.mobWith(by) ?: return
        val news = mutableListOf<MobNews>()
        attacker.hurt(GUARDIAN_SPIKES, news, attacker = guardian.id, cause = "thorns")
        viewers().showMobNews(news)
    }

    /** Hurts the player by [amount] of [cause] past the grace after their last hurt, as a guardian's beam's magic does. */
    internal fun hurtPastGrace(amount: Float, cause: DamageCause) {
        vitals.endGrace()
        hurt(amount, cause)
    }

    /**
     * An elder guardian's curse, as the game's Guardian: Mining Fatigue III
     * for five minutes, unless one as strong with a minute or more left is
     * on them already, and the elder's face across their screen, with its
     * sound. Only those in survival or adventure are cursed.
     */
    internal fun cursedByElder() {
        if (dead || gameMode == GameMode.CREATIVE || gameMode == GameMode.SPECTATOR) return
        val had = effects[Effect.MINING_FATIGUE]
        if (had != null && had.amplifier >= CURSE_LEVEL && (had.ticksLeft >= CURSE_KEPT || had.ticksLeft == INFINITE_EFFECT)) return
        giveEffect(EffectLevel(Effect.MINING_FATIGUE, CURSE_LEVEL), CURSE_TICKS, ambient = false)
        send(ActorEvent(entityId, ELDER_CURSE_EVENT, 0))
    }

    /** An axolotl's thanks for a kill it fought for: Regeneration for [ticks] more than any left, and no more Mining Fatigue. */
    internal fun combatRegenerated(ticks: Int) {
        val left = effects[Effect.REGENERATION]?.ticksLeft?.takeIf { it != INFINITE_EFFECT } ?: 0
        setEffect(EffectLevel(Effect.REGENERATION), ticks + left, particles = true)
        takeEffects(Effect.MINING_FATIGUE)
    }

    /** The player as mobs' minds see them: where they stand, what they hold, and whether they can be seen. */
    internal fun seenByMobs() = Seen(
        entityId, floatArrayOf(feet.x, feet.y, feet.z), held = heldStack?.item?.name ?: AIR, offhand = inventory.offhand[0]?.stack?.item?.name ?: AIR,
        visible = gameMode != GameMode.SPECTATOR && effects[Effect.INVISIBILITY] == null, health = vitals.health, pitch = pitch, yaw = yaw,
        creative = gameMode == GameMode.CREATIVE, uuid = player?.uuid?.toString().orEmpty(),
        effects = effects.all.keys.mapNotNullTo(HashSet()) { id -> EFFECT_KINDS.find { it.id == id }?.name },
        sprinting = sprinting, sneaking = sneaking, riding = riding != null, spectator = gameMode == GameMode.SPECTATOR,
        swimming = swimming, motion = floatArrayOf(delta.x, delta.y, delta.z),
        hurtBy = hurtByMob, hurtMob = hurtMob, hits = mobHits,
        armour = inventory.armour.contents().map { it?.stack?.item?.name ?: AIR }, containerOpen = window != null,
    )

    /**
     * A goat's ram hitting the player, as Basalt's ram_hit: the goat's
     * attack damage, a whole number in its range, by the world's
     * difficulty, and the ram's [push].
     */
    internal fun rammedBy(goat: Mob, push: FloatArray, random: kotlin.random.Random) {
        val (low, high) = goat.traits.attack?.damage ?: (0f to 0f)
        val base = low + random.nextInt((high - low).toInt() + 1)
        val damage = when (world.difficulty) {
            Difficulty.PEACEFUL -> 0f
            Difficulty.EASY -> minOf(base / 2f + 1f, base)
            Difficulty.NORMAL -> base
            Difficulty.HARD -> base * 1.5f
        }
        if (damage > 0f && !hurt(damage, DamageCause.MOB, killer = "%entity.${goat.kind.entity.removePrefix("minecraft:")}.name")) return
        hurtByMob = goat.id
        if (flying && gameMode == GameMode.CREATIVE) return
        send(SetActorMotion(entityId, Vec3(push[0], push[1], push[2])))
    }

    private fun look() = Look(
        position, pitch, yaw, headYaw, onGround, sneaking, sprinting, swimming, gliding, heldSlot, inventory.items[heldSlot]?.stack,
        inventory.offhand[0]?.stack, inventory.armour.contents().map { it?.stack }, effects.visible(), effects[Effect.INVISIBILITY] != null,
        vitals.fireTicks > 0, eating != null || drawing != null || loading != null || spear != null, shieldRaisedAt != null, spinning, sleepingIn,
    )

    /**
     * Shows the client the other players. Everyone in the game is on its
     * player list, this player included, which is where the client finds
     * their skins. Those in the chunks it has appear, move, sneak, sprint,
     * change what they hold and wear, and go, as they do. Run once a tick.
     */
    fun syncPlayers() {
        if (state != State.IN_GAME) return
        val players = everyone().filter { it.isInGame }
        val packets = mutableListOf<ServerPacket>()

        val ids = players.mapTo(HashSet()) { it.entityId }
        val entries = mutableListOf<PlayerListEntry>()
        listedPlayers.entries.removeIf { (id, uuid) -> (id !in ids).also { gone -> if (gone) entries += PlayerListEntry.Remove(uuid) } }
        for (other in players) {
            if (other.entityId in listedPlayers) continue
            val entry = other.listEntry()
            listedPlayers[other.entityId] = entry.uuid
            entries += entry
        }
        if (entries.isNotEmpty()) packets += PlayerList(entries)

        val inView = players.filter { it !== this && !it.bodyGone && it.world === world && it.position.toBlockPos().chunk in sentChunks }
        val viewIds = inView.mapTo(HashSet()) { it.entityId }
        for (gone in shownPlayers.keys.filter { it !in viewIds }) {
            shownPlayers.remove(gone)
            packets += RemoveActor(gone)
        }
        for (other in inView) {
            val now = other.look()
            val before = shownPlayers.put(other.entityId, now)
            if (before == null) {
                packets += other.addPlayer(now)
                if (now.offhand != null) packets += ShowEquipment(other.entityId, now.offhand, 0, OFFHAND_WINDOW)
                if (now.armour.any { it != null }) packets += ShowArmour(other.entityId, now.armour)
                if (now.sleeping != null) packets += SetActorData(other.entityId, sleepData(now))
                log.debug("{} sees {}", player?.displayName, other.player?.displayName)
                continue
            }
            if (now.position != before.position || now.pitch != before.pitch || now.yaw != before.yaw || now.headYaw != before.headYaw || now.onGround != before.onGround) {
                packets += MovePlayer(other.entityId, now.position, now.pitch, now.yaw, now.headYaw, now.onGround)
            }
            if (now.sneaking != before.sneaking || now.sprinting != before.sprinting || now.swimming != before.swimming || now.gliding != before.gliding ||
                now.invisible != before.invisible || now.onFire != before.onFire || now.eating != before.eating || now.spinning != before.spinning
            ) {
                packets += SetActorData(other.entityId, listOf(flagsItem(shownFlags(now)), FloatItem(ActorDataId.HEIGHT, heightOf(now))))
            }
            if (now.held != before.held || now.heldSlot != before.heldSlot) packets += ShowEquipment(other.entityId, now.held, now.heldSlot)
            if (now.offhand != before.offhand) packets += ShowEquipment(other.entityId, now.offhand, 0, OFFHAND_WINDOW)
            if (now.armour != before.armour) packets += ShowArmour(other.entityId, now.armour)
            if (now.effects != before.effects) packets += SetActorData(other.entityId, listOf(LongItem(ActorDataId.VISIBLE_MOB_EFFECTS, now.effects)))
            if (now.shieldUp != before.shieldUp) packets += SetActorData(other.entityId, listOf(secondFlagsItem(shownFlags(now))))
            if (now.sleeping != before.sleeping) packets += SetActorData(other.entityId, sleepData(now))
        }
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * The player changing skin, as they pick another in the Dressing Room:
     * everyone sees them in it, they too, and whoever joins later. Their
     * PlayFab ID stays as their login gave it, and a skin for anyone else is
     * passed over.
     */
    private fun onSkinChange(change: PlayerSkin) {
        val identity = player ?: return
        if (change.uuid != identity.uuid) return
        val now = change.skin.carrying(skin?.playFabId.orEmpty())
        skin = now
        val shown = PlayerSkin(identity.uuid, now, change.newName, change.oldName)
        viewers().filter { it.isInGame }.forEach { it.send(shown) }
        log.debug("{} changed skin to {}", identity.displayName, change.newName)
    }

    /** This player's entry on everyone's player list. They must have logged in. */
    private fun listEntry(): PlayerListEntry.Add {
        val identity = checkNotNull(player) { "a player in the game has logged in" }
        return PlayerListEntry.Add(
            identity.uuid, entityId, identity.displayName, identity.xuid.orEmpty(),
            platform = login?.clientInfo?.deviceOs ?: UNKNOWN_PLATFORM,
            skin = checkNotNull(skin) { "a player in the game has a skin from their login" },
        )
    }

    /** This player, appearing to someone else as they [look]. */
    private fun addPlayer(look: Look): AddPlayer {
        val identity = checkNotNull(player) { "a player in the game has logged in" }
        val data = listOf(
            flagsItem(shownFlags(look)),
            secondFlagsItem(shownFlags(look)),
            StringItem(ActorDataId.NAME, identity.displayName),
            ByteItem(ActorDataId.ALWAYS_SHOW_NAME, 1),
            FloatItem(ActorDataId.SCALE, 1f),
            FloatItem(ActorDataId.WIDTH, PLAYER_WIDTH),
            FloatItem(ActorDataId.HEIGHT, heightOf(look)),
            LongItem(ActorDataId.VISIBLE_MOB_EFFECTS, look.effects),
        )
        val feet = Vec3(look.position.x, look.position.y - PLAYER_EYE_HEIGHT, look.position.z)
        return AddPlayer(
            identity.uuid, identity.displayName, entityId, feet, look.pitch, look.yaw, look.headYaw, look.held,
            gameMode, data, abilitiesFor(gameMode), platform = login?.clientInfo?.deviceOs ?: UNKNOWN_PLATFORM, permissions = permissionLevel,
        )
    }

    /**
     * The flags others see a player with as they [look]: their own, that
     * their name shows above them, whether they can't be seen, whether they
     * burn, whether they eat, and whether they hold up a shield.
     */
    private fun shownFlags(look: Look) = PLAYER_FLAGS + ActorFlag.SHOW_NAME + ActorFlag.ALWAYS_SHOW_NAME +
        listOfNotNull(ActorFlag.SPRINTING.takeIf { look.sprinting }, ActorFlag.SNEAKING.takeIf { look.sneaking }, ActorFlag.INVISIBLE.takeIf { look.invisible }, ActorFlag.ON_FIRE.takeIf { look.onFire },
            ActorFlag.SWIMMING.takeIf { look.swimming }, ActorFlag.GLIDING.takeIf { look.gliding }, ActorFlag.USING_ITEM.takeIf { look.eating },
            ActorFlag.BLOCKING.takeIf { look.shieldUp }, ActorFlag.DAMAGE_NEARBY_MOBS.takeIf { look.spinning }, ActorFlag.SLEEPING.takeIf { look.sleeping != null },
        )

    /** What shows of a player asleep: their flags, their bed, and a sleeper's small box, or a standing player's. */
    private fun sleepData(look: Look) = listOfNotNull(
        flagsItem(shownFlags(look)), secondFlagsItem(shownFlags(look)), ByteItem(ActorDataId.PLAYER_FLAGS, if (look.sleeping != null) PLAYER_FLAG_SLEEP else 0),
        look.sleeping?.let { BlockPosItem(ActorDataId.BED_POSITION, it) },
        FloatItem(ActorDataId.WIDTH, if (look.sleeping != null) SLEEP_SIZE else PLAYER_WIDTH), FloatItem(ActorDataId.HEIGHT, if (look.sleeping != null) SLEEP_SIZE else heightOf(look)),
    )

    private fun heightOf(look: Look) = when {
        look.swimming || look.gliding -> PLAYER_SWIMMING_HEIGHT
        look.sneaking -> PLAYER_SNEAKING_HEIGHT
        else -> PLAYER_HEIGHT
    }

    /** Shows the client the player [entityId] swinging their arm, for [source], with [hand], or the main one, if it can see them. */
    private fun showSwing(entityId: Long, source: String?, hand: Int = MAIN_HAND) {
        if (entityId in shownPlayers) send(Animate(Animate.SWING_ARM, entityId, swingSource = source, hand = hand))
    }

    /**
     * Puts [stack] in [slot] of [container], [window] to the client, changed
     * from what was there by something the client didn't do or foresee,
     * like wear, under a new stack ID, and returns what tells the client.
     * The client takes no notice of a stack it has changing under the ID it
     * already knows it by.
     */
    private fun replaceSlot(container: Container, slot: Int, window: Int, stack: ItemStack?): ServerPacket {
        val replaced = stack?.let { SlotStack(it, inventory.newStackId()) }
        container[slot] = replaced
        return slotPacket(slot, replaced, window)
    }

    /**
     * What tells the client [slot] of its [window] holds [there] now: that
     * slot, but for the offhand, all of it, as the game's own server sends
     * it, since the client can take no notice of the offhand's one slot.
     */
    private fun slotPacket(slot: Int, there: SlotStack?, window: Int): ServerPacket =
        if (window == OFFHAND_WINDOW) InventoryContent(OFFHAND_WINDOW, listOf(there?.let { it.stack to it.id }))
        else InventorySlot(slot, there?.stack, there?.id ?: 0, window)

    /** The slot of the player's items numbered [slot], as it is now, for the client. */
    private fun slotOf(slot: Int) = inventory.items[slot].let { InventorySlot(slot, it?.stack, it?.id ?: 0) }

    private fun heldItem() = hand[handSlot]?.stack?.item?.name

    /**
     * Whether a break the client reported at its [tick] came sooner after
     * the player started on the block at [pos] than the [ticks] it takes.
     * The client counts its own ticks, so the gap is exact, but a quarter's
     * slack covers anything Kore's reckoning leaves out. A block that
     * breaks at once, or a break that came without a tick, isn't checked.
     */
    private fun tooSoon(pos: BlockPos, ticks: Int?, tick: Long?): Boolean {
        if (ticks == null || ticks <= 1 || tick == null) return false
        val started = breaking?.takeIf { it.pos == pos }
        val took = started?.let { tick - it.startTick }
        log.debug("{} broke a block at {} {} ticks after starting, of the {} it takes", player?.displayName, pos, took ?: "unknown", ticks)
        return took == null || took < ticks * 3 / 4
    }

    /**
     * Follows a survival player breaking blocks, from the steps their input
     * carries at the client's [tick]. Everyone with the chunk sees cracks
     * spread over a block the player starts on, at the pace it breaks at,
     * and bits fly off it each tick. In creative, blocks break at once, so
     * there's nothing to see. Starting on a block with fire on the face
     * they hit puts the fire out instead, in creative too.
     */
    private fun onBlockActions(actions: List<BlockAction>, tick: Long) {
        for (action in actions) {
            if (action.action == PlayerAction.START_DESTROY_BLOCK && putOutFire(action.position, action.face)) continue
            if (gameMode != GameMode.SURVIVAL) continue
            when (action.action) {
                PlayerAction.START_DESTROY_BLOCK -> startBreaking(action.position, tick, action.face)
                PlayerAction.CRACK_BLOCK -> crack(action.position, action.face)
                PlayerAction.ABORT_DESTROY_BLOCK, PlayerAction.STOP_DESTROY_BLOCK -> stopBreaking()
            }
        }
    }

    /** Puts out the fire on the [face] of the block at [pos], for everyone around to see and hear, if the player can. Returns whether there was fire there. */
    private fun putOutFire(pos: BlockPos, face: Int): Boolean {
        val side = Face.of(face) ?: return false
        if (!canBuild() || !inReach(pos)) return false
        val changes = world.putOutFire(pos, side) ?: return false
        showAround(world.packetsFor(changes))
        log.debug("{} put out the fire at {}", player?.displayName, pos.side(side))
        return true
    }

    private fun startBreaking(pos: BlockPos, tick: Long, face: Int = -1) {
        stopBreaking()
        val state = world.stateAt(pos)?.takeIf { it.name != AIR } ?: return
        // In Bedrock, punching a lectern knocks its book off, and punching a frame with an item in it knocks the item out, leaving the frame.
        if (state.isLectern && world.knockBookOff(pos)) showAround(pos, BlockActorData(pos, world.blockEntityAt(pos)!!))
        if (state.isItemFrame && knockOutOfFrame(pos)) return
        // Punching a note block plays it, as it starts to break.
        if (state.isNoteBlock) world.playNote(pos)?.let { showAround(world.packetsFor(Changes(emptyMap(), emptyList(), notes = listOf(it)))) }
        val ticks = ticksToBreak(state.name)
        breaking = Breaking(pos, tick, ticks)
        if (ticks != null && ticks > 0) showAround(pos, LevelEvent(LevelEvent.START_BLOCK_CRACKING, pos.corner, CRACKED / ticks))
        Face.of(face)?.let { events.startedBreaking(this, pos, state.name, it.scriptName, pluginItem(heldStack)) }
    }

    private fun crack(pos: BlockPos, face: Int) {
        if (face !in Face.entries.indices || world.stateAt(pos)?.name in listOf(null, AIR)) return
        showAround(pos, LevelEvent(LevelEvent.PARTICLES_CRACK_BLOCK_DOWN + face, pos.corner, world.blockAt(pos)))
    }

    /** Stops the cracks spreading over the block the player was breaking, if any. */
    private fun stopBreaking() {
        val stopped = breaking ?: return
        breaking = null
        showAround(stopped.pos, LevelEvent(LevelEvent.STOP_BLOCK_CRACKING, stopped.pos.corner, 0))
    }

    /** How many ticks the player takes to break the block called [name], with what they hold, if Kore knows. */
    private fun ticksToBreak(name: String): Int? =
        game.mining[name]?.let { breakTicks(it, heldItem(), heldStack?.levelOf(EFFICIENCY) ?: 0, effects.level(Effect.HASTE)) }

    private fun canBuild() = gameMode == GameMode.SURVIVAL || gameMode == GameMode.CREATIVE

    private fun inReach(pos: BlockPos): Boolean {
        val reach = if (gameMode == GameMode.CREATIVE) CREATIVE_REACH else SURVIVAL_REACH
        val centre = pos.centre
        val dx = centre.x - position.x
        val dy = centre.y - position.y
        val dz = centre.z - position.z
        return dx * dx + dy * dy + dz * dz <= reach * reach
    }

    /** Sends [packets] about the block at [pos] to every player who has its chunk, this one included. */
    private fun showAround(pos: BlockPos, vararg packets: ServerPacket) = showAround(packets.map { pos to it })

    /**
     * Sends each packet, about the block it's paired with, to every player
     * who has that block's chunk, this one included: one batch for each
     * chunk, in order. The blocks a change reaches, like a torch on a
     * neighbour's side, can be in the next chunk.
     */
    private fun showAround(packets: List<Pair<BlockPos, ServerPacket>>) = viewers().showAround(packets)

    /** The block at [pos] as it is now, for the clients that have it. */
    private fun updateOf(pos: BlockPos): Pair<BlockPos, ServerPacket> = pos to UpdateBlock(pos, world.blockAt(pos))

    /** Sends [packets] about the chunk at [chunk], if the client has it. Without it, there's nothing for them to change. */
    fun show(chunk: ChunkPos, vararg packets: ServerPacket) {
        if (chunk in sentChunks) send(*packets)
    }

    /**
     * What the player sees of [packets] about blocks changing: all of them,
     * but for blocks a piston's moving, and its head, that the player's
     * inside, until the piston's done, when they see them as they are. The
     * client takes those for whole blocks where they end up, and would push
     * the player up on top of them rather than let the piston carry them.
     * A moving block is drawn instead from where it started, which the
     * player isn't inside, sliding along from there as a block the piston
     * pulled would, and a head is left out, as the piston draws it anyway.
     * The block drawn from where it started stays a tick after the one it
     * stood for lands, which the client takes a moment to draw, so that
     * it doesn't flicker out in between.
     */
    internal fun pistonView(packets: List<Pair<BlockPos, ServerPacket>>): List<Pair<BlockPos, ServerPacket>> {
        if (packets.isEmpty() && hiddenByPistons.isEmpty()) return packets
        val now = world.blockTicks
        val done = hiddenByPistons.filterValues { it <= now }.keys.toList()
        hiddenByPistons.keys -= done.toSet()
        val shown = packets + done.filter { pos -> packets.none { it.first == pos } }.flatMap { world.withData(it) }
        if (!isInGame) return shown
        val instead = LinkedHashMap<BlockPos, List<ServerPacket>>()
        val drawnFrom = HashSet<BlockPos>()
        for ((pos, packet) in shown) {
            if (packet !is UpdateBlock || pos in instead || !world.snapsUp(pos, feet)) continue
            instead[pos] = listOf(UpdateBlock(pos, AIR_NETWORK_ID))
            world.movingFrom(pos, feet)?.takeIf { (from, _) -> from !in instead }?.let { (from, data) ->
                instead[from] = listOf(UpdateBlock(from, world.blockAt(pos)), BlockActorData(from, data))
                drawnFrom += from
            }
        }
        if (instead.isEmpty()) return shown
        for (pos in instead.keys) hiddenByPistons[pos] = now + PISTON_MOVE_TICKS + if (pos in drawnFrom) 1 else 0
        val replaced = HashSet<BlockPos>()
        val seen = shown.flatMap { (pos, packet) ->
            val view = instead[pos] ?: return@flatMap listOf(pos to packet)
            if (replaced.add(pos)) view.map { pos to it } else emptyList()
        }
        return seen + instead.filterKeys { it !in replaced }.flatMap { (pos, view) -> view.map { pos to it } }
    }

    /**
     * Moves the player by [motion], as pistons push them or carry them
     * along, or stops them once the pistons are done with them, so they
     * end up where the blocks do rather than sliding on. Along the axes no
     * piston pushes them, they go on as the client last said they were
     * going, so they can still walk about.
     */
    internal fun pushedByPistons(motion: Vec3?) {
        val pushed = motion ?: pistonMotion ?: return
        pistonMotion = motion
        val push = motion ?: Vec3(0f, 0f, 0f)
        fun along(by: Float, axis: Float, own: Float) = if (axis != 0f) by else own
        val sent = Vec3(along(push.x, pushed.x, delta.x), along(push.y, pushed.y, delta.y), along(push.z, pushed.z, delta.z))
        send(SetActorMotion(entityId, sent))
        pistonWatch = PISTON_WATCH
        log.debug("{} at {} {} by pistons, set moving {}", player?.displayName, feet, if (motion == null) "stopped" else "pushed", sent)
    }

    private fun onPlayerInitialised(packet: SetLocalPlayerAsInitialised) {
        if (packet.runtimeId != entityId) {
            log.debug("Network {} initialised runtime ID {}, but its player's is {}", networkId, packet.runtimeId, entityId)
            return
        }
        state = State.IN_GAME
        // Plugins hear of their health changing from what it is as they come in.
        heardHealth = vitals.health
        send(*playerState(), commands.map.availableTo(permission), SetTime(world.time), *weatherNow())
        if (world.scoreboard.all.isNotEmpty()) objectiveNamesChanged()
        tagNamesChanged()
        spawnPoint?.let { send(spawnPointShown(it)) }
        spawnBed?.let { bed -> send(SetSpawnPosition(SetSpawnPosition.PLAYER, bedStand ?: bed, bed)) }
        spawnAnchor?.let { anchor -> send(SetSpawnPosition(SetSpawnPosition.PLAYER, anchorStand ?: anchor, anchor, Dimension.NETHER.id)) }
        viewers().showSleepers(world)
        showSavedItems()
        showSavedEffects()
        log.info("{} joined the game", player?.displayName)
        showScoreboard()
        everyone().filter { it !== this && it.home === home }.forEach { it.scoreHolderCame(this) }
        announceJoin()
        events.playerJoined(entityId, name, worldName)
        events.playerSpawned(this, initial = true)
        loaded()
    }

    /**
     * Tells plugins the player has finished loading, once they're in the
     * game and their loading screen has closed, which the client reports in
     * either order: after they've joined and spawned, and only the once.
     */
    private fun loaded() {
        if (state != State.IN_GAME || !loadingScreenClosed || loadedTold) return
        loadedTold = true
        events.playerLoaded(this)
    }

    /**
     * Tells everyone the player joined, once they're in the game and their
     * loading screen has closed, which the client reports together. The
     * message waits a moment more: a client that hears its own join message
     * as it comes out of loading sometimes shows it twice.
     */
    private fun announceJoin() {
        val identity = player ?: return
        if (state != State.IN_GAME || !loadingScreenClosed || joinAnnounced) return
        joinAnnounced = true
        schedule(JOIN_MESSAGE_DELAY) {
            if (state == State.IN_GAME) tellEveryone(Text(Text.TRANSLATION, JOINED, parameters = listOf(identity.displayName), needsTranslation = true))
        }
    }

    /**
     * A message the player typed in chat, which everyone in the game sees:
     * the player too, since the client shows its own messages only once the
     * server sends them back. It goes out under the name and XUID the
     * player logged in with, whatever the client put. A blank message goes
     * nowhere, as there's nothing in it to show.
     */
    private fun onChat(packet: Text) {
        val identity = player ?: return
        if (packet.type != Text.CHAT) return
        val message = packet.message.trim()
        if (message.isEmpty()) {
            log.debug("Refused a blank chat message from {}", identity.displayName)
            return
        }
        // A plugin can keep it from going out at all.
        if (!events.chatting(this, message)) return log.debug("A plugin stopped {} saying {}", identity.displayName, message)
        if (config.logs.chat) chatLog.info("{} said {}", identity.displayName, message)
        tellEveryone(Text(Text.CHAT, message, sourceName = identity.displayName, xuid = identity.xuid.orEmpty()))
        events.chatted(this, message)
    }

    /**
     * A command the player typed, which Kore runs as them. The client shows
     * what came of it, under the request it made.
     */
    private fun onCommand(packet: CommandRequest) {
        if (state != State.IN_GAME) return
        if (config.logs.commands) commandLog.info("{} ran {}", name, packet.command)
        val result = commands.run(this, packet.command)
        send(CommandOutput(packet.origin, result.messages, result.successes))
    }

    /** Shows the player [text], if they're in the game. */
    override fun message(text: Text) {
        if (isInGame) send(text)
    }

    /**
     * Puts the player in [mode]. The client changes what its player can do,
     * and everyone hears of it, which changes how they see the player.
     * Plugins can stop a change to another mode. Returns whether it did.
     */
    override fun changeGameMode(mode: GameMode): Boolean {
        val was = gameMode
        if (mode != was && !events.changingGameMode(this, was, mode)) return false
        gameMode = mode
        if (mode != GameMode.SURVIVAL) stopBreaking()
        // Spectators can't look into a plugin's virtual container.
        if (mode == GameMode.SPECTATOR && window?.virtual != null) closeWindow(reply = true, byServer = true, why = VirtualContainerListener.PLAYER_SPECTATING)
        // What a plugin let them do, or not, was for the game mode they had.
        flightAllowed = null
        if (!mayFly) flying = false
        send(SetPlayerGameType(mode), abilities())
        everyone().filter { it.isInGame }.forEach { it.send(UpdatePlayerGameType(mode, entityId)) }
        log.info("{} is now in {} mode", name, mode.name.lowercase())
        if (mode != was) events.changedGameMode(this, was, mode)
        return true
    }

    /**
     * Tells the client what the player may do now that they've become an
     * operator, or stopped being one: their abilities, and the commands
     * they may run.
     */
    /** The elements of the player's HUD plugins have hidden, by their `HudElement` numbers. */
    override val hiddenHud = sortedSetOf<Int>()

    override fun setTitle(title: ScreenText, subtitle: ScreenText?, times: TitleTimes?) {
        if (title.text.isEmpty()) return tell(SetTitle(SetTitle.CLEAR))
        val packets = mutableListOf<ServerPacket>()
        times?.let { packets += SetTitle(SetTitle.TIMES, fadeIn = it.fadeIn, stay = it.stay, fadeOut = it.fadeOut) }
        subtitle?.takeIf { it.text.isNotEmpty() }?.let { packets += titlePacket(SetTitle.SUBTITLE, it) }
        packets += titlePacket(SetTitle.TITLE, title)
        tell(*packets.toTypedArray())
    }

    override fun updateSubtitle(subtitle: ScreenText) = tell(titlePacket(SetTitle.SUBTITLE, subtitle))

    override fun setActionBar(text: ScreenText) = tell(titlePacket(SetTitle.ACTION_BAR, text))

    override fun clearTitle(reset: Boolean) = tell(SetTitle(if (reset) SetTitle.RESET else SetTitle.CLEAR))

    /** [text] as a title of [action]'s: plain, or its rawtext form. */
    private fun titlePacket(action: Int, text: ScreenText) = SetTitle(if (text.raw) action + SetTitle.RAW else action, text.text)

    override fun showHudText(type: Int, text: String) {
        require(type == Text.POPUP || type == Text.JUKEBOX_POPUP || type == Text.TIP) { "Text type $type isn't shown over the hotbar" }
        tell(Text(type, text))
    }

    override fun showToast(title: String, message: String) = tell(ToastRequestPacket(title, message))

    private val shownBars = linkedMapOf<String, BossBar>()
    override val bossBars: Map<String, BossBar> get() = shownBars

    /**
     * The entity each of plugins' boss bars the client has is shown on, by
     * the bar's ID: the client only draws a bar for an entity it knows, so
     * each has one of its own, too small to see, silent and still, under the
     * world beneath the player, where [tickScreen] keeps it.
     */
    private val barEntities = mutableMapOf<String, Long>()

    /** Where the bars' entities were last put. */
    private var barsAt: Vec3? = null

    override fun setBossBar(id: String, bar: BossBar?) {
        val shown = shownBars[id]
        if (bar == null) shownBars.remove(id) else shownBars[id] = bar
        // A bar set before the player's in the game goes to them once they are.
        if (!isInGame) return
        val entity = barEntities[id]
        val update = ProtocolEnums.BossEventUpdateType
        when {
            bar == null -> if (entity != null && shown != null) {
                barEntities.remove(id)
                tell(barEvent(entity, update.REMOVE, shown), RemoveActor(entity))
            }
            entity == null -> showBar(id, bar)
            shown == null -> return
            // Only what changed, as each update the client takes is one thing about the bar.
            else -> tell(
                *listOfNotNull(
                    barEvent(entity, update.UPDATE_NAME, bar).takeIf { bar.title != shown.title },
                    barHealth(entity, bar).takeIf { bar.progress != shown.progress },
                    barEvent(entity, update.UPDATE_PERCENT, bar).takeIf { bar.progress != shown.progress },
                    barEvent(entity, update.UPDATE_STYLE, bar).takeIf { bar.color != shown.color },
                ).toTypedArray(),
            )
        }
    }

    /** Sends the client [bar] on an entity of its own, which the bar's ADD must come after. */
    private fun showBar(id: String, bar: BossBar) {
        val entity = world.newEntityId()
        barEntities[id] = entity
        val at = barSpot().also { barsAt = it }
        tell(
            AddMob(
                entity, BAR_ENTITY, at, Vec3(0f, 0f, 0f), 0f, barHealthOf(bar), BAR_MOST,
                // No gravity, collision or walking: it hangs where it's put, and with no AI and silent it neither moves nor makes a sound.
                flags = setOf(ActorFlag.INVISIBLE, ActorFlag.NO_AI, ActorFlag.SILENT),
                scale = 0f, width = 0f, height = 0f, colour = null, properties = emptyList(),
                extra = listOf(StringItem(ActorDataId.NAME, bar.title)),
            ),
            barEvent(entity, ProtocolEnums.BossEventUpdateType.ADD, bar),
        )
    }

    /**
     * Whether the client's let go of plugins' boss bars in a change of
     * dimension, and is still to be shown them again: it drops every entity
     * it has, the bars' too, and any bar it's sent before its loading screen
     * closes, so they wait for that.
     */
    private var barsLost = false

    /**
     * Shows the client each of plugins' boss bars again once its loading
     * screen into a new dimension has closed: each bar goes first, as the
     * client may still keep its entry, then comes back on a new entity.
     */
    private fun showBarsAgain() {
        barsLost = false
        if (barEntities.isEmpty()) return
        val gone = barEntities.toMap()
        barEntities.clear()
        for ((id, entity) in gone) {
            val bar = shownBars[id] ?: continue
            // The entity's taken away too, in case the client still had it.
            tell(barEvent(entity, ProtocolEnums.BossEventUpdateType.REMOVE, bar), RemoveActor(entity))
            showBar(id, bar)
        }
    }

    /**
     * Sends the sidebar and bars set before the player was in the game, and keeps the
     * bars' entities under them, as the client lets a bar go once its entity
     * is too far away.
     */
    internal fun tickScreen() {
        if (!isInGame) return
        tickFormImages()
        if (virtualClosing != null && --virtualClosingTicks <= 0) virtualClosing = null
        sidebar?.let { if (!sidebarSent) showSidebar(it, again = false) }
        for ((id, bar) in shownBars) if (id !in barEntities) showBar(id, bar)
        if (barEntities.isEmpty()) return
        val at = barSpot()
        val last = barsAt
        if (last != null && (at.x - last.x) * (at.x - last.x) + (at.z - last.z) * (at.z - last.z) < BAR_FOLLOW * BAR_FOLLOW) return
        barsAt = at
        tell(*barEntities.values.map { MoveActorAbsolute(it, at, onGround = false, teleport = true) }.toTypedArray())
    }

    private fun barSpot() = Vec3(position.x, (world.dimension.minY - BAR_DEPTH).toFloat(), position.z)

    private fun barEvent(entity: Long, type: Int, bar: BossBar) =
        BossEventPacket(ProtocolTypes.ActorUniqueID(entity), type, bar.title, bar.title, bar.progress / 100f, bar.color, BAR_OVERLAY)

    /** The client fills a bar from its entity's health, which goes out before the bar's percent. */
    private fun barHealth(entity: Long, bar: BossBar) =
        UpdateAttributes(entity, listOf(Attribute("minecraft:health", 0f, BAR_MOST, barHealthOf(bar), BAR_MOST)))

    // Never none at all, so the client never takes the entity for dead.
    private fun barHealthOf(bar: BossBar) = bar.progress.coerceAtLeast(BAR_LEAST)

    override var sidebar: Sidebar? = null
        private set

    /** Whether the client has been sent [sidebar], and the scoreboard IDs of its lines, top first. */
    private var sidebarSent = false
    private val sidebarIds = mutableListOf<Long>()

    /** The scoreboard IDs of sidebars' lines, counted up from far past the world's scoreboard's, as -1 is the client's for none. */
    private var lastLineId = FIRST_LINE_ID

    override val dynamicProperties = DynamicProperties()

    /** The most health the player can have without Health Boost: 20 unless a plugin set it. */
    override var baseMaxHealth = MAX_HEALTH
        private set

    override val health: Float get() = vitals.health
    override val maxHealth: Float get() = vitals.maxHealth
    override val absorption: Float get() = vitals.absorption

    override fun setHealth(health: Float) {
        if (dead) return
        if (health <= 0f) {
            // As /kill, it can't kill a player in creative.
            if (gameMode == GameMode.CREATIVE) return
            die(DIED)
            events.died(this, "none", null)
            return
        }
        vitals.health = minOf(health, vitals.maxHealth)
        sendHealth()
    }

    override fun setBaseMaxHealth(max: Float?) {
        baseMaxHealth = max ?: MAX_HEALTH
        vitals.maxHealth = baseMaxHealth + (effects[Effect.HEALTH_BOOST]?.let { BOOST_PER_LEVEL * (it.amplifier + 1) } ?: 0f)
        sendHealth()
    }

    override fun setAbsorption(amount: Float) {
        if (dead) return
        vitals.absorption = amount
        sendHealth()
    }

    override val inventorySize: Int get() = inventory.items.size

    override fun item(slot: Int): PluginItem? = pluginItem(inventory.items[slot]?.stack)

    override fun setItem(slot: Int, item: PluginItem?) {
        inventory.items[slot] = item?.let { SlotStack(game.items.stackOf(it), inventory.newStackId()) }
        send(slotOf(slot))
    }

    override fun addItem(item: PluginItem): Int {
        val (slots, left) = inventory.add(game.items.stackOf(item))
        if (slots.isNotEmpty()) send(*slots.map(::slotOf).toTypedArray())
        return left
    }

    /** Where [slot] is among the player's containers, and the window the client knows it by. */
    private fun equipped(slot: EquipmentSlot): Triple<Container, Int, Int> = when (slot) {
        EquipmentSlot.HEAD -> Triple(inventory.armour, 0, ARMOUR_WINDOW)
        EquipmentSlot.CHEST -> Triple(inventory.armour, 1, ARMOUR_WINDOW)
        EquipmentSlot.LEGS -> Triple(inventory.armour, 2, ARMOUR_WINDOW)
        EquipmentSlot.FEET -> Triple(inventory.armour, 3, ARMOUR_WINDOW)
        EquipmentSlot.MAINHAND -> Triple(inventory.items, heldSlot, INVENTORY_WINDOW)
        EquipmentSlot.OFFHAND -> Triple(inventory.offhand, 0, OFFHAND_WINDOW)
    }

    override fun equipment(slot: EquipmentSlot): PluginItem? = equipped(slot).let { (container, at) -> pluginItem(container[at]?.stack) }

    override fun setEquipment(slot: EquipmentSlot, item: PluginItem?): Boolean {
        val stack = item?.let(game.items::stackOf)
        val (container, at, window) = equipped(slot)
        // Armour goes where it's worn, and the head takes heads and carved pumpkins too.
        if (stack != null && container === inventory.armour) {
            val name = stack.item.name
            val worn = armourSlotFor(name) == at || (at == 0 && (name.endsWith("_head") || name.endsWith("_skull") || name == "minecraft:carved_pumpkin"))
            if (!worn) return false
        }
        container[at] = stack?.let { SlotStack(it, inventory.newStackId()) }
        send(slotPacket(at, container[at], window))
        return true
    }

    override val armour: Pair<Int, Int>
        get() = inventory.armour.contents().filterNotNull().map { armourOf(it.stack.item.name) }.let { worn -> worn.sumOf { it.first } to worn.sumOf { it.second } }

    override fun setSidebar(sidebar: Sidebar?) {
        val shown = this.sidebar.takeIf { sidebarSent }
        this.sidebar = sidebar
        // A sidebar set before the player's in the game goes to them once they are.
        if (!isInGame) return
        when {
            sidebar == null -> if (shown != null) {
                sidebarSent = false
                sidebarIds.clear()
                tell(RemoveObjectivePacket(SIDEBAR))
                // The world's sidebar shows again.
                showScoreboard()
            }
            // A new title is a new objective: the client can't rename one.
            shown == null || shown.title != sidebar.title -> {
                showSidebar(sidebar, again = shown != null)
                // In place of the world's sidebar.
                if (shown == null) showScoreboard()
            }
            else -> changeLines(shown.lines, sidebar.lines)
        }
    }

    /**
     * Sends the client [sidebar] as an objective of its own in the sidebar,
     * each line a fake player's score, counting up from the top.
     */
    private fun showSidebar(sidebar: Sidebar, again: Boolean) {
        sidebarIds.clear()
        val lines = lineNames(sidebar.lines).mapIndexed { at, name ->
            ScoreEntry.FakePlayer(++lastLineId, SIDEBAR, at + 1, name).also { sidebarIds += it.scoreboardId }
        }
        sidebarSent = true
        tell(
            *listOfNotNull(
                RemoveObjectivePacket(SIDEBAR).takeIf { again },
                SetDisplayObjectivePacket(SIDEBAR_SLOT, SIDEBAR, sidebar.title, DUMMY_CRITERIA, ProtocolEnums.ObjectiveSortOrder.ASCENDING),
                SetScore(lines).takeIf { lines.isNotEmpty() },
            ).toTypedArray(),
        )
    }

    /** Sends only the lines that changed, as a line's text is its fake player's name: the old one's taken off and the new one set. */
    private fun changeLines(old: List<String>, new: List<String>) {
        val was = lineNames(old)
        val now = lineNames(new)
        val entries = mutableListOf<ScoreEntry>()
        for (at in 0 until maxOf(was.size, now.size)) {
            if (was.getOrNull(at) == now.getOrNull(at)) continue
            if (at < was.size) entries += ScoreEntry.Remove(sidebarIds[at], SIDEBAR)
            if (at < now.size) {
                val line = ScoreEntry.FakePlayer(++lastLineId, SIDEBAR, at + 1, now[at])
                if (at < sidebarIds.size) sidebarIds[at] = line.scoreboardId else sidebarIds += line.scoreboardId
                entries += line
            }
        }
        while (sidebarIds.size > now.size) sidebarIds.removeAt(sidebarIds.lastIndex)
        if (entries.isNotEmpty()) tell(SetScore(entries))
    }

    /**
     * [lines] as their fake players' names, each different and none empty,
     * as the client needs: a blank line, or one like a line above, has
     * hidden colour codes after it.
     */
    private fun lineNames(lines: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        return lines.mapIndexed { at, line ->
            var code = at
            var name = line.ifEmpty { "§" + HIDDEN_CODES[code++ % HIDDEN_CODES.length] }
            while (!seen.add(name)) name += "§" + HIDDEN_CODES[code++ % HIDDEN_CODES.length]
            name
        }
    }

    /** The player's unique ID, which lasts between sessions, as BDS saves a player's: what the world's scoreboard knows them by. */
    override var uniqueId = 0L
        private set

    /** The world's objectives the client has been sent, as it's shown each somewhere. */
    private val shownObjectives = mutableSetOf<String>()

    /**
     * Sends the client what the world's scoreboard shows, and its scores,
     * in place of what it was sent before: the pause screen's list isn't
     * shown since Mojang's new pause screen, and the sidebar isn't while a
     * plugin shows them a sidebar of their own.
     */
    /** Tells the client the objectives' names, which it completes `/scoreboard`'s from, in place of those it knew. */
    internal fun objectiveNamesChanged() {
        if (isInGame) send(UpdateSoftEnumPacket(OBJECTIVE_NAMES, world.scoreboard.all.map { it.name }, ProtocolEnums.SoftEnumUpdateType.REPLACE))
    }

    /** Tells the client every tag players and entities have, which it completes `/tag`'s names from, in place of those it knew. */
    private fun tagNamesChanged() {
        val players = everyone()
        val tags = players.flatMapTo(sortedSetOf()) { it.tags } + players.map { it.world }.plus(world).distinct().flatMap { it.entityTags() }
        if (isInGame && tags.isNotEmpty()) send(UpdateSoftEnumPacket(TAG_NAMES, tags.distinct(), ProtocolEnums.SoftEnumUpdateType.REPLACE))
    }

    /** Gives the player [tag], as `/tag` does, which every client then completes. Returns whether they hadn't it. */
    override fun addTag(tag: String): Boolean {
        if (!tags.add(tag)) return false
        for (player in everyone()) if (player.isInGame) player.send(UpdateSoftEnumPacket(TAG_NAMES, listOf(tag), ProtocolEnums.SoftEnumUpdateType.ADD))
        return true
    }

    internal fun showScoreboard() {
        if (!isInGame) return
        val board = world.scoreboard
        val packets = mutableListOf<ServerPacket>()
        shownObjectives.forEach { packets += RemoveObjectivePacket(it) }
        shownObjectives.clear()
        for (slot in DisplaySlot.entries) {
            if (slot == DisplaySlot.LIST || slot == DisplaySlot.SIDEBAR && sidebar != null) continue
            val (objective, ascending) = board.display(slot) ?: continue
            packets += SetDisplayObjectivePacket(slot.wire, objective.name, objective.displayName, objective.criteria, if (ascending) SORT_ASCENDING else SORT_DESCENDING)
            if (shownObjectives.add(objective.name)) {
                val scores = objective.scores.mapNotNull { (id, score) -> scoreEntry(objective, id, score) }
                if (scores.isNotEmpty()) packets += SetScore(scores)
            }
        }
        if (packets.isNotEmpty()) tell(*packets.toTypedArray())
    }

    /**
     * The score of [id] on [objective] as the client takes it: a fake
     * player's by name, an online player's by their entity, an entity's by
     * its own, while it's in the world, and nobody else's.
     */
    private fun scoreEntry(objective: Objective, id: Long, score: Int): ScoreEntry? = when (val holder = world.scoreboard.participant(id)) {
        is Participant.Fake -> ScoreEntry.FakePlayer(id, objective.name, score, holder.name)
        is Participant.Player -> everyone().find { it.isInGame && it.uniqueId == holder.uniqueId }?.let { ScoreEntry.Player(id, objective.name, score, it.entityId) }
        is Participant.Entity -> world.entityIdOf(holder.uniqueId)?.takeIf(world::hasEntity)?.let { ScoreEntry.Entity(id, objective.name, score, it) }
        null -> null
    }

    /** The score of [id] on [objective] is now [score], or none: the client hears if it's shown the objective. */
    internal fun scoreChanged(objective: Objective, id: Long, score: Int?) {
        if (objective.name !in shownObjectives) return
        val entry = if (score == null) ScoreEntry.Remove(id, objective.name) else scoreEntry(objective, id, score) ?: return
        tell(SetScore(listOf(entry)))
    }

    /** [other] came into the game: their scores on what the client's shown appear. */
    private fun scoreHolderCame(other: Session) {
        val id = world.scoreboard.idOf(Participant.Player(other.uniqueId)) ?: return
        val scores = shownObjectives.mapNotNull { name ->
            world.scoreboard.objective(name)?.let { objective -> objective.scores[id]?.let { ScoreEntry.Player(id, name, it, other.entityId) } }
        }
        if (scores.isNotEmpty()) tell(SetScore(scores))
    }

    /** [other] left: their scores on what the client's shown go, as an offline player's aren't shown. */
    private fun scoreHolderWent(other: Session) {
        val id = world.scoreboard.idOf(Participant.Player(other.uniqueId)) ?: return
        val scores = shownObjectives.filter { name -> world.scoreboard.objective(name)?.scores?.containsKey(id) == true }.map { ScoreEntry.Remove(id, it) }
        if (scores.isNotEmpty()) tell(SetScore(scores))
    }

    override fun setHudVisibility(hide: Boolean, elements: List<Int>) {
        if (elements.isEmpty()) return
        if (hide) hiddenHud += elements else hiddenHud -= elements.toSet()
        tell(SetHud(elements.distinct(), hide))
    }

    override fun setOperator(operator: Boolean): Boolean {
        val identity = player ?: return false
        val changed = if (operator) commands.operators.add(identity.displayName, identity.xuid) else commands.operators.remove(identity.displayName, identity.xuid)
        if (!changed) return false
        permissionsChanged()
        message(Text(Text.TRANSLATION, if (operator) "%commands.op.message" else "%commands.deop.message", needsTranslation = true))
        return true
    }

    fun permissionsChanged() {
        if (!isInGame) return
        send(abilities(), commands.map.availableTo(permission))
        if (world.scoreboard.all.isNotEmpty()) objectiveNamesChanged()
        tagNamesChanged()
        log.info("{} is {}", name, if (isOperator) "an operator" else "no longer an operator")
    }

    /**
     * Moves the player's [feet] where a command says, facing the way [yaw]
     * and [pitch] say. Their view follows, and the client gets the chunks
     * around them it doesn't have.
     */
    override fun teleport(feet: Vec3, yaw: Float, pitch: Float) {
        wake()
        leaveVehicle(land = false)
        position = Vec3(feet.x, feet.y + PLAYER_EYE_HEIGHT, feet.z)
        this.yaw = yaw
        this.pitch = pitch
        headYaw = yaw
        teleportedTo = position
        fallDistance = 0f
        send(MovePlayer(entityId, position, pitch, yaw, yaw, onGround = false, teleport = true))
        viewCentre = position.toBlockPos().chunk
        chunkRadius?.let { updateView(it) }
        log.debug("{} was teleported to {}", name, feet)
    }

    /** The last loading screen's number, which each change of dimension counts up. */
    private var loadingScreens = 0

    /** Ticks since a change of dimension the client hasn't acked yet, till which what it says of its movement is from before. */
    private var changingDimension: Int? = null

    /** Whether the player changed dimension and the client's still to be told it's done. */
    private var arriving = false

    /** The dimension a dead player comes back to life in, once the client says they've respawned, where, and how long it's been waiting to. */
    private var respawnInto: Dimension? = null
    private var respawnFeet = Vec3(0f, 0f, 0f)
    private var respawnWait = 0

    /** How long the player has stood in a nether portal, and how long before a portal takes them again. */
    private var portalTime = 0
    private var portalCooldown = 0

    /** Whether the player is anywhere in a change of dimension, still to be placed. */
    private val travelling get() = changingDimension != null || arriving || hopping

    /** Whether the client is in a dimension between, on the way to the same dimension of another world, till it acks it. */
    private var hopping = false

    /** The game as the overworld of the world the player's in has it. */
    internal val home: GameData get() = game.overworld

    override val worldName: String get() = home.name.ifEmpty { config.level }

    override fun transfer(address: String, port: Int) = tell(Transfer(address, port))

    /**
     * Moves the player to the world [target] is the overworld of, as
     * Basalt's worlds.rs does: whatever they had open shuts, they leave
     * their bed or vehicle, and they're saved in the world they leave. The
     * client lets go of everything it was shown of it, then they're loaded
     * in the new world as they last left it, or new to it, at its spawn,
     * and the client is sent what a join sends of a world. A world that
     * keeps its players in the same save as the one they leave has them
     * as they are, at its spawn. A change of dimension takes them in, and
     * one into the dimension the client's in already goes by another first,
     * as the client keeps what it has of a dimension it doesn't leave.
     * They keep the unique ID the client knows them by. Returns whether
     * they're on their way: not if they're in the world already, dead,
     * travelling, or it's full.
     */
    internal fun moveToWorld(target: GameData): Boolean {
        val identity = player ?: return false
        val target = target.overworld
        if (state != State.IN_GAME || dead || travelling || target === home) return false
        if (everyone().count { it.isInGame && it.home === target } >= target.maxPlayers) return false
        val from = worldName
        val left = home
        val clientDimension = world.dimension
        // The plugins of the world left hear them go, and those of the world they go to, them arrive.
        events.playerLeaving(this)
        if (window != null) closeWindow(reply = true, byServer = true, why = VirtualContainerListener.PLAYER_LEFT)
        // The plugins of the world left won't hear what they answer, so their forms go.
        if (forms.isNotEmpty()) {
            send(ClientboundCloseFormPacket())
            dropForms(FormAnswer.PLAYER_QUIT)
        }
        wake()
        leaveVehicle(land = false)
        game.players.save(identity.uuid, savedData())
        forgetDimension()
        if (effects.all.isNotEmpty()) send(*effects.all.keys.map { MobEffect(entityId, MobEffect.REMOVE, it, 0, 0, false) }.toTypedArray())
        val shared = target.players === game.players
        if (shared) {
            game = target
            position = target.world.spawn.let { Vec3(it.x + 0.5f, it.y + PLAYER_EYE_HEIGHT, it.z + 0.5f) }
        } else {
            val known = uniqueId
            startAfresh(target)
            target.players.load(identity.uuid)?.let(::restoreFrom)
            uniqueId = known
        }
        viewCentre = position.toBlockPos().chunk
        teleportedTo = null
        fallDistance = 0f
        barsLost = true
        // What a join sends of the world, which the client still has of the one left.
        val spawn = world.spawn
        send(
            SetPlayerGameType(gameMode), *playerState(), SetDifficulty(world.difficulty), GameRulesChanged(world.rules.all),
            SetTime(world.time), *weatherNow(), SetSpawnPosition(SetSpawnPosition.WORLD, spawn),
        )
        spawnPoint?.let { send(spawnPointShown(it)) }
        spawnBed?.let { bed -> send(SetSpawnPosition(SetSpawnPosition.PLAYER, bedStand ?: bed, bed)) }
        spawnAnchor?.let { anchor -> send(SetSpawnPosition(SetSpawnPosition.PLAYER, anchorStand ?: anchor, anchor, Dimension.NETHER.id)) }
        showAllItems()
        showSavedEffects()
        showScoreboard()
        objectiveNamesChanged()
        tagNamesChanged()
        if (world.dimension == clientDimension) hop() else enterDimension()
        log.info("{} moved from {} to {}", identity.displayName, from, worldName)
        // Those in the world left stop seeing their scores, and those in the world they go to start.
        everyone().filter { it !== this && it.home === left }.forEach { it.scoreHolderWent(this) }
        everyone().filter { it !== this && it.home === home }.forEach { it.scoreHolderCame(this) }
        events.playerLeft(entityId, identity.displayName, from)
        // Their health in the new world is where its plugins start from.
        heardHealth = vitals.health
        events.playerJoined(entityId, identity.displayName, worldName)
        events.playerSpawned(this, initial = true)
        return true
    }

    /** The player as new to the world [target] is the overworld of: at its spawn, in its game mode, with nothing, whole and fed. */
    private fun startAfresh(target: GameData) {
        game = target
        position = target.world.spawn.let { Vec3(it.x + 0.5f, it.y + PLAYER_EYE_HEIGHT, it.z + 0.5f) }
        gameMode = target.gameMode ?: config.gameMode
        heldSlot = 0
        for (container in listOf(inventory.items, inventory.armour, inventory.offhand, enderChest)) container.empty()
        experience = PlayerExperience()
        tags.clear()
        spawnPoint = null
        spawnPointDimension = Dimension.OVERWORLD
        spawnBed = null
        bedStand = null
        spawnAnchor = null
        anchorStand = null
        effects.clear()
        sinceRest = 0
        baseMaxHealth = MAX_HEALTH
        vitals.maxHealth = MAX_HEALTH
        dynamicProperties.clearAll()
        vitals.reset()
        hunger.reset()
        vitals.air = PLAYER_MAX_AIR.toInt()
        vitals.fireTicks = 0
    }

    /** Shows the client every slot of the player's inventory, armour and offhand, empty ones too, in place of what it had. */
    private fun showAllItems() {
        val windows = listOf(INVENTORY_WINDOW to inventory.items, OFFHAND_WINDOW to inventory.offhand, ARMOUR_WINDOW to inventory.armour)
        send(*windows.map { (window, container) -> InventoryContent(window, container.contents().map { slot -> slot?.let { it.stack to it.id } }) }.toTypedArray())
    }

    /**
     * Takes the client to a dimension between, the Nether, or the overworld
     * from the Nether, with the chunks around the player of the new world's
     * there, and tells it it's there: it lets go of what it had of the
     * dimension the player's going to, and once it acks, they go into it.
     */
    private fun hop() {
        val between = if (world.dimension == Dimension.OVERWORLD) Dimension.NETHER else Dimension.OVERWORLD
        val centre = position.toBlockPos()
        val chunks = home.inside(between)?.world?.let { there ->
            chunksAround(centre.chunk, HOP_RADIUS).map { LevelChunk(it, there.chunkAt(it), between) }
        }.orEmpty()
        send(ChangeDimension(between.id, position, false, loadingScreens++), NetworkChunkPublisherUpdate(centre, HOP_RADIUS * 16), *chunks.toTypedArray(), PlayerActionAck(entityId))
        changingDimension = 0
        hopping = true
    }

    /** Takes the client into the dimension the player's in, whose chunks around them it's sent, behind a loading screen. */
    private fun enterDimension() {
        hopping = false
        viewCentre = position.toBlockPos().chunk
        send(ChangeDimension(world.dimension.id, position, false, loadingScreens++))
        changingDimension = 0
        arriving = true
        chunkRadius?.let { updateView(it) }
    }

    /**
     * Takes the player to [dimension] with their feet at [feet], as BDS's
     * PlayerDimensionTransferer: whatever they had open shuts, they leave
     * their bed or vehicle, the client drops everything it had of the old
     * dimension, and behind a loading screen, it's sent the new one's chunks
     * around them. The client is told it's done once they're sent, the tick
     * after. In the same dimension, it's a teleport. [respawn] marks one made
     * by respawning out of another dimension.
     */
    internal fun changeDimension(dimension: Dimension, feet: Vec3, respawn: Boolean = false) {
        val target = game.overworld.inside(dimension) ?: return
        if (target.world === world) return teleport(feet, yaw, pitch)
        val from = world.dimension
        val fromFeet = feet
        if (window != null) closeWindow(reply = true, byServer = true)
        wake()
        leaveVehicle(land = false)
        forgetDimension()
        barsLost = true
        game = target
        position = Vec3(feet.x, feet.y + PLAYER_EYE_HEIGHT, feet.z)
        teleportedTo = null
        fallDistance = 0f
        viewCentre = position.toBlockPos().chunk
        // Loading screens are numbered from 0, as BDS numbered a client's first.
        send(ChangeDimension(dimension.id, position, respawn, loadingScreens++))
        changingDimension = 0
        arriving = true
        chunkRadius?.let { updateView(it) }
        log.info("{} went from the {} to the {}", name, from.title, dimension.title)
        events.changedDimension(this, from, fromFeet, dimension, feet, if (respawn) "PlayerRespawn" else "Portal")
    }

    /**
     * Lets go of everything the client was shown of the dimension the player
     * leaves: its entities are taken away first, as BDS takes them, since the
     * client keeps any it isn't told to drop, and its chunks are forgotten.
     */
    private fun forgetDimension() {
        val shown = listOf(shownOrbs, shownFallingBlocks, shownItems, shownBolts, shownOminousItems, shownProjectiles, shownClouds, shownMobs, shownPaintings, shownBoats, shownStands, shownHooks, shownTnt, shownCarts, shownKnots)
        val gone = shown.flatten() + shownPlayers.keys
        if (gone.isNotEmpty()) send(*gone.distinct().map { RemoveActor(it) }.toTypedArray())
        shown.forEach { it.clear() }
        shownPlayers.clear()
        shownLinks.clear()
        sentChunks.clear()
        waitingChunks.clear()
    }

    /**
     * Ticks a change of dimension along, and the player's time in a portal,
     * as BDS's actor portal tick does: a survival player standing in a
     * nether portal for 80 ticks goes through it, a creative player at once,
     * and an end portal takes anyone at once; a trip through a nether portal
     * leaves 300 ticks before another, and standing in one keeps that from
     * running out. Run once a tick.
     */
    internal fun tickPortal() {
        if (state != State.IN_GAME) return
        changingDimension?.let { ticks -> changingDimension = (ticks + 1).takeIf { it <= DIMENSION_CHANGE_TICKS } }
        // In the dimension between worlds, once the client acks it, or has had long enough to, the player goes on into theirs.
        if (hopping) {
            if (changingDimension == null) enterDimension()
            return
        }
        // The chunks around went with the change, so by the tick after, it's done.
        if (arriving) {
            arriving = false
            send(MovePlayer(entityId, position, pitch, yaw, yaw, onGround = false, teleport = true), PlayerActionAck(entityId))
        }
        // A client that never says it's respawned goes across all the same, a second on.
        if (respawnInto != null && ++respawnWait > RESPAWN_ACROSS_TICKS) respawnAcross()
        if (dead || travelling || riding != null || gameMode == GameMode.SPECTATOR) return
        val inside = world.portalAt(feet)
        if (inside == InPortal.END && portalCooldown == 0) {
            portalCooldown = PORTAL_STANDING_COOLDOWN
            return throughEndPortal()
        }
        if (inside != InPortal.NETHER) {
            portalTime = (portalTime - PORTAL_TIME_DECAY).coerceAtLeast(0)
            portalCooldown = (portalCooldown - 1).coerceAtLeast(0)
            return
        }
        if (portalCooldown > 0) {
            portalCooldown = PORTAL_STANDING_COOLDOWN - 1
            return
        }
        val needed = if (creative) 0 else SURVIVAL_PORTAL_TIME
        if (portalTime++ < needed) return
        portalTime = needed
        portalCooldown = PORTAL_TRAVEL_COOLDOWN
        throughNetherPortal()
    }

    /** Takes a player who respawned in another dimension than they died in to it. */
    private fun respawnAcross() {
        val home = respawnInto ?: return
        respawnInto = null
        // Plugins hear of it, but can't stop it: the player's respawned already.
        mayTravel(home, respawnFeet, "PlayerRespawn")
        changeDimension(home, respawnFeet, respawn = true)
    }

    /**
     * Whether plugins let the player go to [to], at [toFeet], by [how], as
     * Script API's `PlayerDimensionChangeSource` names it. A player who's
     * stopped stays where they are, and waits to try again till they step
     * out of the portal, as after a trip.
     */
    private fun mayTravel(to: Dimension, toFeet: Vec3, how: String) = events.changingDimension(this, world.dimension, feet, to, toFeet, how)

    /** Through a nether portal to the matching spot in the other dimension, where a portal is found or built to come out of. */
    private fun throughNetherPortal() {
        val (to, target) = netherTrip(world.dimension, feet)
        val there = game.overworld.inside(to)?.world ?: return
        // Plugins can stop the trip before a portal's built to come out of, for which they're told the spot it's built near.
        val found = there.findPortal(target)
        if (!mayTravel(to, (found ?: target).let { Vec3(it.x + 0.5f, it.y.toFloat(), it.z + 0.5f) }, "Portal")) return
        val (landing, built) = there.portalLanding(target)
        if (built.isNotEmpty()) everyone().filter { it.isInGame && it.world === there }.showAround(there.packetsFor(Changes(emptyMap(), built)))
        changeDimension(to, Vec3(landing.x + 0.5f, landing.y.toFloat(), landing.z + 0.5f))
    }

    /** Through an end portal: into the End, onto its platform, or out of it, to where the player respawns. */
    private fun throughEndPortal() {
        if (world.dimension == Dimension.THE_END) {
            val eyes = spawnEyes()
            val home = Vec3(eyes.x, eyes.y - PLAYER_EYE_HEIGHT, eyes.z)
            if (!mayTravel(Dimension.OVERWORLD, home, "Portal")) return
            return changeDimension(Dimension.OVERWORLD, home)
        }
        val end = game.overworld.inside(Dimension.THE_END)?.world ?: return
        val spawn = end.spawn
        val platform = Vec3(spawn.x + 0.5f, spawn.y.toFloat(), spawn.z + 0.5f)
        if (!mayTravel(Dimension.THE_END, platform, "Portal")) return
        pitch = 0f
        changeDimension(Dimension.THE_END, platform)
    }

    /**
     * A bed used outside the overworld goes off, as the game's do, if the
     * respawnBlocksExplode rule says so: both halves are gone, and a blast
     * as strong as a respawn anchor's, that starts fires, goes off at its head.
     */
    private fun bedGoesOff(pos: BlockPos) {
        if (!world.rules.respawnBlocksExplode) return
        val (head, foot, _) = world.bedHalves(pos) ?: return
        val air = world.blocks.stateOf(AIR)
        world[foot] = air
        world[head] = air
        showAround(world.packetsFor(Changes(emptyMap(), listOf(head, foot))))
        viewers().explode(Blast(head.centre, ANCHOR_BLAST, fire = true, breaks = true, byBlock = true), null, game)
    }

    /** Whether anything can hurt the player: not in creative or spectator, nor with the damage system off. */
    private val hurtable get() = world.features.damage && gameMode != GameMode.CREATIVE && gameMode != GameMode.SPECTATOR

    /**
     * Hurts the player by [amount] of [cause], as the game does, unless they
     * can't be hurt, or the grace after their last hurt holds it off: armour,
     * Resistance and protection lessen it, as [damageAfter] works out, and
     * armour wears from it. They and everyone who sees them see them flinch,
     * but from a harder hurt in the grace, and if it's the end of them, they
     * die of it, at the hands of [by], if another player hit them, with
     * [weapon], unless a Totem of Undying saves them, as anything but the
     * void can be saved from. Returns whether it hurt them.
     */
    fun hurt(amount: Float, cause: DamageCause, by: Session? = null, weapon: ItemStack? = null, killer: String? = null): Boolean {
        if (!isInGame || dead || !hurtable) return false
        val armoured = damageAfter(amount, cause, inventory.armour.contents().map { it?.stack }, effects.level(Effect.RESISTANCE), breach = weapon?.levelOf(BREACH) ?: 0)
        // Plugins hear of a hurt that would land, and can change how much it is, or stop it.
        if (!vitals.wouldHurt(armoured)) return false
        val damage = events.hurting(this, armoured, cause.scriptName, by) ?: return false
        val fresh = !vitals.inGrace
        vitals.hurt(damage) ?: return false
        if (cause.armour && amount > 0) {
            wearArmour(armourWear(amount))
            exhaust(HURT_EXHAUSTION)
        }
        sendHealth()
        if (fresh) viewers().filter { it.isInGame }.forEach { it.showHurt(entityId, cause) }
        log.debug("{} was hurt by {} of {}, down to {}", name, damage, cause.name.lowercase(), vitals.health)
        events.hurt(this, damage, cause.scriptName, by)
        if (!vitals.isDead) return true
        // The void takes a player whatever they hold.
        if (!cause.void && useTotem()) return true
        die(cause.message, killer = by?.name ?: killer, weapon = weapon?.customName)
        events.died(this, cause.scriptName, by)
        return true
    }

    /**
     * Saves the player from dying with a Totem of Undying, in their offhand
     * or else their hand, which it uses up: they're left with half a heart
     * and none of their effects, but Regeneration II, Fire Resistance and
     * Absorption II from the totem. They see it rise before their eyes, and
     * everyone around sees its particles and hears it. Returns whether it
     * saved them.
     */
    private fun useTotem(): Boolean {
        val (container, slot, window) = listOf(Triple(inventory.offhand, 0, OFFHAND_WINDOW), Triple(inventory.items, heldSlot, INVENTORY_WINDOW))
            .firstOrNull { (container, slot) -> container[slot]?.stack?.item?.name == TOTEM } ?: return false
        container[slot] = null
        send(slotPacket(slot, null, window))
        vitals.health = 1f
        takeEffects()
        for ((effect, ticks) in TOTEM_EFFECTS) giveEffect(effect, ticks, ambient = false)
        sendHealth()
        viewers().filter { it.isInGame }.forEach { it.showTotem(entityId) }
        showAround(position.toBlockPos(), LevelEvent(LevelEvent.SOUND_TOTEM_USED, position, 0))
        log.debug("{} was saved by a totem", name)
        return true
    }

    /** Shows the client the player [entityId] saved by a totem, if it's its own player or one it can see. */
    private fun showTotem(entityId: Long) {
        if (entityId == this.entityId || entityId in shownPlayers) send(ActorEvent(entityId, ActorEvent.TALISMAN_ACTIVATE, 0))
    }

    /**
     * A swing of the player's: if their look passes through a projectile a
     * hit turns back or breaks, a ghast's fireball or a shulker's bullet,
     * within their reach, as the client draws it, it's hit, though the
     * client didn't say it hit it, as it often misses a fast one. The
     * nearest is logged, how wide the look went, for finding out why.
     */
    private fun swungAtProjectile() {
        if (dead || gameMode == GameMode.SPECTATOR || !world.features.projectiles) return
        val reach = if (gameMode == GameMode.CREATIVE) CREATIVE_SWING_REACH else SWING_REACH
        val eye = eyes()
        val look = lookVector(yaw, pitch)
        val end = Vec3(eye.x + look.x * reach, eye.y + look.y * reach, eye.z + look.z * reach)
        val hittable = world.projectiles.filter { (it.kind.deflects || it.kind.breaksWhenHit) && it.stuckIn == null && eye.distanceTo(it.position) <= SWING_LOGGED }
        if (hittable.isEmpty()) return
        // What the client draws, its box from where it is up, and as far again round it, as a fireball's picture is twice its box.
        fun drawn(p: Projectile) = Box.of(Vec3(p.position.x, p.position.y - SWING_SLACK, p.position.z), p.kind.width + 2 * SWING_SLACK, p.kind.height + 2 * SWING_SLACK)
        val struck = hittable.mapNotNull { p -> drawn(p).enteredAlong(eye, end)?.let { p to it } }.minByOrNull { it.second }?.first
        if (struck != null) {
            log.debug("{} swung through a {}", name, struck.kind.title)
            deflect(struck, reach + struck.kind.width + SWING_SLACK * 2)
            return
        }
        val nearest = hittable.minBy { eye.distanceTo(it.position) }
        val to = Vec3(nearest.position.x - eye.x, nearest.position.y + nearest.kind.height / 2 - eye.y, nearest.position.z - eye.z)
        val ahead = to.x * look.x + to.y * look.y + to.z * look.z
        val wide = kotlin.math.sqrt(maxOf(0f, to.x * to.x + to.y * to.y + to.z * to.z - ahead * ahead))
        log.debug("{} swung {} wide of a {} {} away", name, String.format(Locale.ROOT, "%.2f", wide), nearest.kind.title, String.format(Locale.ROOT, "%.2f", eye.distanceTo(nearest.position)))
    }

    /**
     * The player hitting another player, [use]'s target, with what they
     * hold, unless combat's switched off, the pvp rule says no, either of
     * them is dead, or the other's out of sight or reach. The hit's as hard
     * as the weapon, by Strength and Weakness, more for Sharpness, more for
     * how far the player fell if it's a mace's smash, and half again more if
     * it's critical, struck falling. Everyone around hears it.
     * If it hurts, it knocks the other back, the further for Knockback or a
     * sprint, unless they're still in the grace after their last hurt, and
     * sets them burning for Fire Aspect; the weapon wears, the player tires,
     * and the Thorns on what the other wears may prick them.
     */
    private fun attack(use: ItemUseOnEntity) {
        if (dead || gameMode == GameMode.SPECTATOR) return
        holdUsedSlot(use.hotbarSlot)
        val reach = if (gameMode == GameMode.CREATIVE) CREATIVE_ATTACK_REACH else ATTACK_REACH
        world.projectiles.find { it.id == use.target }?.let { return deflect(it, reach) }
        // A knot hit comes off its fence, letting go of the leads tied to it.
        world.knots[use.target]?.let { pos ->
            if (eyes().distanceTo(knotAt(pos)) <= KNOT_REACH) {
                world.breakKnot(use.target, game.items, game.random)
                showAround(listOf(pos to LevelSoundEvent("leashknot.break", knotAt(pos), -1)))
            }
            return
        }
        world.mobWith(use.target)?.let { mob ->
            if (world.features.mobs && !mob.dead && use.target in shownMobs && eyes().distanceTo(mob.position) <= reach) strikeMob(mob)
            return
        }
        world.boatWith(use.target)?.let { boat ->
            if (use.target in shownBoats && eyes().distanceTo(boat.at) <= BOAT_REACH) hitBoat(boat)
            return
        }
        world.cartWith(use.target)?.let { cart ->
            if (use.target in shownCarts && eyes().distanceTo(cart.at) <= CART_REACH) hitCart(cart)
            return
        }
        world.standWith(use.target)?.let { stand ->
            if (use.target in shownStands && eyes().distanceTo(stand.at) <= reach) {
                val creative = gameMode == GameMode.CREATIVE
                val how = world.hitStand(stand, projectile = false, creative, world.gameTime, game.items, game.random)
                showAround(standHit(stand, how, hitFirst = !creative))
            }
            return
        }
        // Any hit takes a painting down.
        world.paintingWith(use.target)?.let { painting ->
            if (use.target in shownPaintings && eyes().distanceTo(painting.at) <= reach) {
                world.takeDownPainting(painting, drops = gameMode != GameMode.CREATIVE, game.items)
                showAround(paintingDown(painting, world))
                log.debug("{} took down a painting of {}", name, painting.motive.name)
            }
            return
        }
        if (!world.features.combat || !world.rules.pvp) return
        val target = viewers().find { it.entityId == use.target && it !== this && it.isInGame && !it.dead } ?: return
        if (use.target !in shownPlayers || eyes().distanceTo(target.feet) > reach) return
        strike(target)
    }

    /**
     * The player hitting [projectile], within [reach]: a wind charge turns
     * back the way they look, a block a tick, as theirs, unless it was
     * thrown or turned back in the last half second, or projectiles are
     * switched off.
     */
    private fun deflect(projectile: Projectile, reach: Float) {
        if (!world.features.projectiles || eyes().distanceTo(projectile.position) > reach) return
        // A shulker's bullet breaks.
        if (projectile.kind.breaksWhenHit) {
            world.removeProjectile(projectile.id)
            // It shows its crit sparks going, as its crit_particle_on_hurt has it.
            showAround(projectile.position.toBlockPos(), LevelSoundEvent(BULLET_HIT, projectile.position, -1), LevelEvent(LevelEvent.PARTICLES_CRIT, projectile.position, BULLET_CRITS))
            log.debug("{} broke a {}", name, projectile.kind.title)
            return
        }
        if (!projectile.deflectable) return
        // A wind charge and a ghast's fireball fly back a block a tick, the fireball no faster after; a blaze's as fast as it came.
        val look = lookVector(yaw, pitch)
        val speed = if (projectile.kind.windCharge || projectile.kind.acceleration > 0f) 1f else projectile.kind.speed
        projectile.deflect(entityId, Vec3(look.x * speed, look.y * speed, look.z * speed))
        log.debug("{} turned back a {}", name, projectile.kind.title)
    }

    /** The player's hit on [target], as [attack] has it, from a spin or not, [spun]. */
    private fun strike(target: Session, spun: Boolean = false) {
        // Hitting lowers the player's own shield, which takes as long to block again as raising it did.
        if (shieldRaisedAt != null) shieldRaisedAt = aliveTicks
        val held = heldStack
        val crit = canCrit(held)
        val fallen = fallDistance.takeIf { canSmash(held) }
        val sharpness = sharpnessDamage(held)
        // A harder hit in the grace after the last hurts by as much harder as it is, but knocks nobody back.
        val fresh = !target.vitals.inGrace
        val impaling = if (target.inWaterOrRain) impalingDamage(held?.levelOf(IMPALING) ?: 0) else 0f
        val damage = withStrength(attackDamage(held), effects.level(Effect.STRENGTH), effects.level(Effect.WEAKNESS)) + sharpness + impaling +
            (fallen?.let { smashDamage(it, held?.levelOf(DENSITY) ?: 0) } ?: 0f)
        if (target.blocks(feet, held, if (crit) critical(damage) else damage)) {
            // Fire Aspect sets them burning all the same, and the shield knocks the player back.
            held?.levelOf(FIRE_ASPECT)?.takeIf { it > 0 }?.let { target.setOnFire(it * FIRE_ASPECT_TICKS) }
            knockBack(target.feet)
            log.debug("{}'s shield blocked {}'s hit", target.name, name)
            return
        }
        val hurt = target.hurt(if (crit) critical(damage) else damage, DamageCause.ATTACK, by = this, weapon = held)
        val sound = if (!hurt) ATTACK_NO_DAMAGE else if (crit) ATTACK_CRITICAL else ATTACK_STRONG
        showAround(target.feet.toBlockPos(), LevelSoundEvent(sound, target.eyes(), -1, entityType = PLAYER_ENTITY))
        log.debug(
            "{} hit {} with {}, for {}{}{}{}", name, target.name, held?.item?.name ?: "their hand", damage, if (crit) ", critically" else "",
            fallen?.let { ", smashing from $it blocks" }.orEmpty(), if (spun) ", spinning" else "",
        )
        if (!hurt) return
        fallen?.let { smash(target, it, held) }
        if (crit) viewers().forEach { it.showHit(target.entityId, Animate.CRITICAL_HIT, CRITICAL_HIT_PARTICLES) }
        if (sharpness > 0) viewers().forEach { it.showHit(target.entityId, Animate.MAGIC_CRITICAL_HIT, ENCHANTED_HIT_PARTICLES) }
        if (fresh) target.knockBack(feet, meleePush(held?.levelOf(KNOCKBACK) ?: 0, sprinting))
        held?.levelOf(FIRE_ASPECT)?.takeIf { it > 0 }?.let { target.setOnFire(it * FIRE_ASPECT_TICKS) }
        if (!creative && held != null) wearHeld(wearFromHitting(held.item.name), unforeseen = true)
        exhaust(ATTACK_EXHAUSTION)
        target.prick(this)
    }

    /**
     * The player's hit on [mob], as on a player: by the weapon, Strength and
     * Weakness, Sharpness, half again for a critical hit, knocking it back,
     * the further for Knockback or a sprint, unless it's in the grace after
     * its last hurt, and setting it burning for Fire Aspect. The weapon
     * wears, and the player tires. Everyone around hears and sees it.
     */
    private fun strikeMob(mob: Mob) {
        if (shieldRaisedAt != null) shieldRaisedAt = aliveTicks
        val held = heldStack
        val crit = canCrit(held)
        val sharpness = sharpnessDamage(held)
        val damage = withStrength(attackDamage(held), effects.level(Effect.STRENGTH), effects.level(Effect.WEAKNESS)) + sharpness
        val fresh = !mob.inGrace
        val news = mutableListOf<MobNews>()
        val hurt = mob.hurt(if (crit) critical(damage) else damage, news, byPlayer = true, attacker = entityId)
        hurtMob = mob.id
        mobHits++
        val sound = if (!hurt) ATTACK_NO_DAMAGE else if (crit) ATTACK_CRITICAL else ATTACK_STRONG
        showAround(mob.position.toBlockPos(), LevelSoundEvent(sound, mob.eyes, -1, entityType = PLAYER_ENTITY))
        viewers().showMobNews(news)
        log.debug("{} hit a {} with {}, for {}{}", name, mob.kind.title, held?.item?.name ?: "their hand", damage, if (crit) ", critically" else "")
        if (!hurt) return
        if (crit) viewers().forEach { it.showHit(mob.id, Animate.CRITICAL_HIT, CRITICAL_HIT_PARTICLES) }
        if (sharpness > 0) viewers().forEach { it.showHit(mob.id, Animate.MAGIC_CRITICAL_HIT, ENCHANTED_HIT_PARTICLES) }
        if (fresh) mob.pushed(feet, meleePush(held?.levelOf(KNOCKBACK) ?: 0, sprinting))
        held?.levelOf(FIRE_ASPECT)?.takeIf { it > 0 }?.let { mob.setOnFire(it * FIRE_ASPECT_TICKS) }
        if (!creative && held != null) wearHeld(wearFromHitting(held.item.name), unforeseen = true)
        exhaust(ATTACK_EXHAUSTION)
    }

    /**
     * The player using what they hold on a mob, within reach: a spawn egg of
     * its kind makes a baby of it, and then the first of its file's
     * interactions whose filters pass, as [interactByFile] has it: a bucket
     * milks a grown cow, shears shear a grown sheep's wool, a bowl takes a
     * mooshroom's stew. In a world without the game's files, a bucket milks a
     * cow and shears shear a sheep as Kore always had them. Dye colours a
     * sheep. What a mob eats feeds it: a baby grows up a little, and a grown
     * one that can breed falls in love. Everyone around sees and hears it,
     * and what's used is used up, outside creative.
     */
    private fun interactWith(use: ItemUseOnEntity) {
        if (dead || gameMode == GameMode.SPECTATOR) return
        holdUsedSlot(use.hotbarSlot)
        world.boatWith(use.target)?.let { boat ->
            if (use.target in shownBoats) useBoat(boat)
            return
        }
        world.cartWith(use.target)?.let { cart ->
            if (use.target in shownCarts) useCart(cart)
            return
        }
        world.standWith(use.target)?.let { stand ->
            if (use.target in shownStands && eyes().distanceTo(stand.at) <= CREATIVE_ATTACK_REACH) useStand(stand, use)
            return
        }
        if (!world.features.mobs) return
        // A knot used hands the leads tied to it to the player, and comes off.
        world.knots[use.target]?.let { pos ->
            if (eyes().distanceTo(knotAt(pos)) > KNOT_REACH) return
            val tied = world.leashedTo(use.target)
            tied.forEach { it.leashHolder = entityId }
            // The same click, or holding it, doesn't tie them straight back to the fence.
            untiedAt = world.mobTicks
            world.knots.remove(use.target)
            val sounds = listOf(pos to LevelSoundEvent("leashknot.break", knotAt(pos), -1)) + listOfNotNull((pos to LevelSoundEvent("lead.leash", middleOf(feet, playerHeight()), -1)).takeIf { tied.isNotEmpty() })
            showAround(sounds)
            return
        }
        world.mobWith(use.target)?.takeIf { !it.dead && it.id in shownMobs && eyes().distanceTo(it.position) <= CREATIVE_ATTACK_REACH }?.let { mob ->
            if (leash(mob)) return
        }
        val mob = world.mobWith(use.target)?.takeIf { !it.dead && it.id in shownMobs } ?: return
        if (eyes().distanceTo(mob.position) > CREATIVE_ATTACK_REACH) return
        val held = heldStack
        val item = held?.item?.name ?: AIR
        val news = mutableListOf<MobNews>()
        val sounds = mutableListOf<String>()
        when {
            // A mob with spawn_egg_interaction takes its own kind's egg: a baby of it comes by its born event, half a block over its feet, unturned.
            MobKind.hatchedFrom(item) == mob.kind && SPAWN_EGG_INTERACTION in mob.traits.components -> {
                val at = Vec3(mob.position.x, mob.position.y + 0.5f, mob.position.z)
                val baby = world.spawnMob(mob.kind, at, 0f, baby = true, random = game.random, variant = mob.climate, spawnEvent = EntityDefinition.BORN)
                baby.colour = mob.colour
                useUpHeld()
                send(Animate(Animate.SWING_ARM, entityId, swingSource = INTERACT_SWING))
                viewers().forEach { it.showSwing(entityId, INTERACT_SWING) }
            }
            item == NAME_TAG && nameMob(mob, held!!) -> {
                useUpHeld()
                send(Animate(Animate.SWING_ARM, entityId, swingSource = INTERACT_SWING))
                viewers().forEach { it.showSwing(entityId, INTERACT_SWING) }
            }
            interactByFile(mob, sounds) -> {
                usedOn = mob.id to world.mobTicks
                // The client leaves a use its file gives to Kore, and doesn't swing for it, so Kore swings the player's arm, for them and everyone around.
                send(Animate(Animate.SWING_ARM, entityId, swingSource = INTERACT_SWING))
                viewers().forEach { it.showSwing(entityId, INTERACT_SWING) }
            }
            mob.traits.interactions.isEmpty() && mob.kind == MobKind.COW && item == BUCKET && mob.grown -> {
                val milk = game.items.of(MILK_BUCKET) ?: return
                if (creative) give(milk) else swapHeld(milk)
                sounds += MILK
            }
            mob.traits.interactions.isEmpty() && mob.kind == MobKind.SHEEP && item == SHEARS && mob.grown && !mob.sheared -> {
                mob.shear()
                game.items.of(woolOf(mob.colour), game.random.nextInt(1, 4))?.let { world.spawnItem(it, Vec3(mob.position.x, mob.position.y + mob.height, mob.position.z), Vec3(0f, 0.1f, 0f), pickupDelay = 10) }
                if (!creative) wearHeld(1, unforeseen = true)
                sounds += SHEAR
            }
            mob.kind == MobKind.SHEEP && item in DYE_COLOURS -> {
                val colour = COLOURS.indexOf(item.removePrefix("minecraft:").removeSuffix("_dye"))
                if (colour < 0 || colour == mob.colour) return
                mob.colour = colour
                mob.reshaped = true
                useUpHeld()
            }
            // A wild mob's tame items, then its trust items, then what heals it, before feeding, in BDS's order.
            mob.tameWith(item, entityId, player?.uuid?.toString(), { id -> world.mobWith(id)?.owner == entityId }, news) != null -> useUpHeld()
            mob.trustWith(item, news) != null -> useUpHeld()
            mob.healWith(item)?.also { effects ->
                for (effect in effects) {
                    val kind = EFFECT_KINDS.find { it.name == effect.name.removePrefix("minecraft:") } ?: continue
                    mob.effects.set(EffectLevel(kind.id, effect.amplifier), effect.ticks)
                    mob.reshaped = true
                }
            } != null -> useUpHeld()
            item in mob.food && mob.baby -> {
                mob.feedBaby(item)
                viewers().showAround(listOf(mob.position.toBlockPos() to ActorEvent(mob.id, ActorEvent.BABY_AGE, 0)))
                sounds += EAT
                useUpHeld()
            }
            item in mob.food && mob.canFallInLove -> {
                mob.fallInLove(player?.uuid?.toString())
                news += MobNews(mob, doing = MobDoing.HEARTS)
                sounds += EAT
                useUpHeld()
            }
            // A dye of another colour dyes a mob that takes one, a wolf's or cat's collar.
            mob.traits.dyeable != null && mob.kind != MobKind.SHEEP && item in DYE_COLOURS -> {
                val colour = COLOURS.indexOf(item.removePrefix("minecraft:").removeSuffix("_dye"))
                if (colour < 0 || colour == mob.colour) return
                mob.colour = colour
                mob.reshaped = true
                useUpHeld()
            }
            mob.feedMount(item, news)?.let { fed ->
                if (fed) {
                    sounds += EAT
                    useUpHeld()
                }
                true
            } == true -> {}
            // A trader opens its window to one not crouching.
            openTrade(mob) -> return
            // A use straight after its file's, as the client sends holding the button, doesn't also get on: a strider's saddled, then ridden by another click.
            usedOn?.takeIf { it.first == mob.id && world.mobTicks - it.second < MOUNT_AFTER_USE }?.let { usedOn = mob.id to world.mobTicks } != null -> return
            mount(mob) -> sounds += MOUNT
            // Its owner sits it down, or stands it up.
            mob.sitFor(entityId) -> {}
            // One crouching by a tame horse, which won't take them so, opens its window.
            openMount(mob) -> return
            else -> return
        }
        viewers().showMobNews(news + sounds.map { MobNews(mob, sound = it) })
        log.debug("{} used {} on a {}", name, item, mob.kind.title)
    }

    /**
     * A lead used on [mob], or the hand on one it holds: a lead in hand ties
     * a mob that takes one and isn't led to the player, using it up but in
     * creative, and the player's own takes it off, dropping it. Its file's
     * leash and unleash events fire. Returns whether either happened.
     */
    private fun leash(mob: Mob): Boolean {
        val leashable = mob.traits.leashable ?: return false
        val at = middleOf(mob.position, mob.height)
        when {
            mob.leashHolder == null && heldStack?.item?.name == LEAD -> {
                mob.caravanHead = null
                mob.leashHolder = entityId
                if (!creative) useUpHeld()
                leashable.onLeash?.let { mob.runTrigger(it, seenAsOther()) }
                showAround(listOf(at.toBlockPos() to LevelSoundEvent("lead.leash", at, -1)))
            }
            mob.leashHolder == entityId -> {
                mob.leashHolder = null
                world.dropLead(mob.position, game.items, game.random)
                leashable.onUnleash?.let { mob.runTrigger(it, seenAsOther()) }
                showAround(listOf(at.toBlockPos() to LevelSoundEvent("lead.unleash", at, -1)))
            }
            else -> return false
        }
        send(Animate(Animate.SWING_ARM, entityId, swingSource = INTERACT_SWING))
        viewers().forEach { it.showSwing(entityId, INTERACT_SWING) }
        log.debug("{} {} a {}", name, if (mob.leashHolder == entityId) "leashed" else "unleashed", mob.kind.title)
        return true
    }

    /**
     * The player clicking the fence at [pos]: the mobs they lead within
     * reach of it are tied there, to a knot, one already there or a new one.
     * Returns whether any were.
     */
    /** The mob the player last used something on by its file, as a saddle, and when, by the mobs' tick. */
    private var usedOn: Pair<Long, Long>? = null

    /** When the player last took leads off a knot, by the mobs' tick. */
    private var untiedAt = Long.MIN_VALUE / 2

    private fun tieLeads(pos: BlockPos): Boolean {
        if (world.mobTicks - untiedAt < RETIE_WAIT) return false
        val centre = Vec3(pos.x + 0.5f, pos.y + 0.5f, pos.z + 0.5f)
        val near = world.leashedTo(entityId).filter { it.position.distanceTo(centre) <= (it.traits.leashable?.presets?.firstOrNull()?.max ?: 10f) }
        if (near.isEmpty()) return false
        val knot = world.knotOn(pos)
        near.forEach { it.leashHolder = knot }
        showAround(listOf(pos to LevelSoundEvent("leashknot.place", knotAt(pos), -1)))
        return true
    }

    /** The player as a mob's filters see them, as the other in a use of something on it. */
    private fun seenAsOther() = Other.Player(object : PlayerView {
        override val heldItem get() = heldStack?.item?.name ?: AIR
        override val sneaking get() = this@Session.sneaking
        override val sprinting get() = this@Session.sprinting
        override val riding get() = this@Session.riding != null
        override val offhandItem get() = inventory.offhand[0]?.stack?.item?.name ?: AIR
        override val interactionItem get() = hand[handSlot]?.stack?.item?.name ?: AIR
    })

    /**
     * The first of [mob]'s file's `minecraft:interact` interactions the
     * player may run, after Basalt: its cooldown over, and its filters
     * passing with the player as the other. It fires its event and does its
     * item work: the items it spawns at the mob and adds to the player, its
     * [sounds], the wear of what they hold, and what that's used up for or
     * turns into, as a bucket fills with milk. Returns whether one ran.
     */
    private fun interactByFile(mob: Mob, sounds: MutableList<String>): Boolean {
        val other = seenAsOther()
        val interaction = mob.traits.interactions.firstOrNull { interaction ->
            !(interaction.cooldown > 0 && mob.interactCooling) &&
                !(interaction.afterAttacked > 0 && mob.hurtWithin(interaction.afterAttacked)) &&
                interaction.onInteract?.let { mob.passes(it, other) } != false
        } ?: return false
        // What it hands over is rolled on the mob as it was, before its event changes it.
        val added = interaction.addItems?.let { world.loot.roll(it, mob.death(byPlayer = false), game.random) }.orEmpty()
            .mapNotNull { game.items.stackOf(it, game.enchantments, game.random) }
        interaction.onInteract?.let { mob.runTrigger(it, other) }
        mob.interacted(interaction.cooldown)
        if (interaction.healthAmount > 0) mob.health = minOf(mob.maxHealth, mob.health + interaction.healthAmount)
        interaction.spawnItems?.let { table ->
            for (drop in world.loot.roll(table, mob.death(byPlayer = false), game.random)) {
                val stack = game.items.stackOf(drop, game.enchantments, game.random) ?: continue
                val drift = { game.random.nextFloat() * 0.2f - 0.1f }
                world.spawnItem(stack, Vec3(mob.position.x, mob.position.y + 0.5f, mob.position.z), Vec3(drift(), 0.2f, drift()), pickupDelay = 10)
            }
        }
        sounds += interaction.sounds
        // An equip slot takes one of what the player holds, as a saddle on a tame horse; a drop slot gives up what's there, as shears take it off.
        interaction.equipSlot?.toIntOrNull()?.let { slot ->
            val held = heldStack ?: return@let
            mob.putInSlot(slot, held.copy(count = 1))?.let(::give)
            useUpHeld()
        }
        interaction.dropSlot?.toIntOrNull()?.let { slot ->
            val dropped = mob.putInSlot(slot, null) ?: return@let
            world.spawnItem(dropped, Vec3(mob.position.x, mob.position.y + interaction.dropOffset, mob.position.z), Vec3(0f, 0.2f, 0f), pickupDelay = 10)
        }
        if (interaction.hurtItem > 0 && !creative) wearHeld(interaction.hurtItem, unforeseen = true)
        // give_item: an empty hand takes one of what the player holds; take_item: the player's empty hand takes what it holds.
        val held = heldStack
        when {
            interaction.giveItem && held != null -> if (mob.takeGiven(held, entityId, player?.uuid?.toString())) {
                sounds += "item_given"
                useUpHeld()
            }
            interaction.takeItem && held == null -> mob.giveUpHeld()?.let { taken ->
                hand[handSlot] = SlotStack(taken, inventory.newStackId())
                send(handShown())
                sounds += "item_taken"
            }
        }
        // A piglin handed gold holds one up and barters it once it's done admiring, as Basalt's.
        val handed = heldStack
        if (interaction.admire && handed != null) mob.startAdmiring(handed.copy(count = 1))
        if (interaction.barter) mob.handOver()
        val transformed = interaction.transformToItem?.let { game.items.of(itemName(it)) }
        val given = added.toMutableList()
        when {
            transformed != null -> if (creative) give(transformed) else swapHeld(transformed)
            interaction.useItem -> {
                val first = given.removeFirstOrNull()
                when {
                    first == null -> useUpHeld()
                    creative -> give(first)
                    else -> swapHeld(first)
                }
            }
        }
        given.forEach(::give)
        mob.afterInteraction()
        return true
    }

    /** The kind of mob the spawn egg [use] is made with makes, if it's one of Kore's, in the hotbar slot it names. */
    private fun heldSpawnEgg(use: ItemUse): MobKind? {
        holdUsedSlot(use.hotbarSlot)
        val held = hand[handSlot]?.stack?.takeIf { it.item.runtimeId == use.heldItem } ?: return null
        return MobKind.hatchedFrom(held.item.name)
    }

    /**
     * A renamed name tag on [mob], as the game's NameableComponent: one its
     * file lets be renamed takes the name, keeps from despawning, and runs
     * what its file says for that name, or its default. Returns whether it
     * was named: not by a tag with no name, or the one it has.
     */
    private fun nameMob(mob: Mob, tag: ItemStack): Boolean {
        val nameable = mob.traits.nameable?.takeIf { it.renames } ?: return false
        val name = tag.customName?.takeIf { it.isNotEmpty() && it != mob.nameTag } ?: return false
        mob.nameTag = name
        val trigger = nameable.actions.firstOrNull { (names, _) -> name in names }?.second ?: nameable.defaultTrigger
        trigger?.let(mob::runTrigger)
        log.debug("{} named a {} {}", this.name, mob.kind.title, name)
        return true
    }

    /** Uses up one of what the player holds, outside creative, telling their client. */
    private fun useUpHeld() {
        if (creative) return
        takeFromHand()
        send(handShown())
    }

    /**
     * The player using a spawn egg of [kind] on the face [face] of the block
     * [use] clicks: the mob appears in the space beyond it, or in the water
     * clicked, standing on
     * whatever's there, facing the player, unless mobs are switched off or
     * it's out of reach. Outside creative, the egg is used up.
     */
    private fun useSpawnEgg(use: ItemUse, face: Face, kind: MobKind) {
        // Only the first click: the client tries again every frame the button's held.
        if (use.repeated || !world.features.mobs || !inReach(use.position)) return
        // A monster's egg makes nothing on peaceful, as the game's, and isn't used up.
        if (world.difficulty == Difficulty.PEACEFUL && world.mobDefinition(kind).hostile && world.stateAt(use.position)?.name != MOB_SPAWNER) return
        // Only survival and creative players hatch eggs, as in BDS, whatever CanPlaceOn says.
        if (gameMode != GameMode.SURVIVAL && gameMode != GameMode.CREATIVE) return
        // A monster spawner clicked spawns that mob from now on, as BDS's does, in survival too.
        if (world.stateAt(use.position)?.name == MOB_SPAWNER) {
            if (world.setMobSpawnerMob(use.position, kind.entity)) {
                world.mobSpawnerShown(use.position)?.let { shown -> viewers().showAround(listOf(use.position to BlockActorData(use.position, shown))) }
                useUpHeld()
            }
            return
        }
        // A trial spawner clicked spawns that mob from now on.
        if (world.stateAt(use.position)?.name == TRIAL_SPAWNER) {
            if (world.setTrialSpawnerMob(use.position, kind.entity)) {
                world.trialSpawnerShown(use.position)?.let { shown -> viewers().showAround(listOf(use.position to BlockActorData(use.position, shown))) }
                useUpHeld()
            }
            return
        }
        // Water clicked has the mob hatch in it, as BDS does; anything else, in the space beyond the face clicked.
        val at = if (world.stateAt(use.position)?.liquid != null) use.position else use.position.side(face)
        val ground = world.collisionAt(at).maxOfOrNull { it.max[1] }?.toFloat() ?: at.y.toFloat()
        // It faces any way, as BDS turns it, and wears the name the egg was given.
        val mob = world.spawnMob(kind, Vec3(at.x + 0.5f, ground, at.z + 0.5f), game.random.nextFloat() * 360f, random = game.random)
        heldStack?.customName?.let { mob.nameTag = it }
        useUpHeld()
        log.debug("{} made a {} at {}", name, kind.title, mob.position)
    }

    /** The player starting to spin, launched by Riptide, as their client says, with a trident with Riptide in hand. Everyone who sees them sees them spin. */
    private fun startSpinning() {
        if ((heldStack?.takeIf { it.item.name == TRIDENT }?.levelOf(RIPTIDE) ?: 0) <= 0) return
        spinning = true
        log.debug("{} started spinning", name)
    }

    /**
     * The player's spin, launched by Riptide, ending, as their client says.
     * Their client ends it as it finds someone near them at the start of a
     * tick, and bounces them back off, itself, telling Kore nothing more, so
     * Kore looks where they were the tick before, as their client did: each
     * player that near takes their hit, as a hit with what they hold, which
     * a shield they face stops, as it does any hit, unless combat or
     * projectiles are switched off, or the pvp rule says no.
     */
    private fun stopSpinning() {
        spinning = false
        val from = lastFeet ?: return
        if (!world.features.combat || !world.features.projectiles || !world.rules.pvp || dead || gameMode == GameMode.SPECTATOR) return
        val near = Box.of(from, PLAYER_WIDTH, PLAYER_HEIGHT).grown(SPIN_REACH)
        val struck = viewers().filter { it !== this && it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR && it.entityId in shownPlayers && it.hitbox.overlaps(near) }
        log.debug("{} stopped spinning, having been at {}, into {}", name, from, struck.map { it.name })
        for (target in struck) {
            strike(target, spun = true)
            if (dead) return
        }
    }

    /**
     * Pricks [attacker], who just hurt the player, with the Thorns on what
     * the player wears: each piece with it may, by chance, which hurts them
     * and knocks them back, and wears the piece for it. The grace after the
     * first prick keeps the rest from hurting more than the hardest of them.
     * Everyone around hears each.
     */
    private fun prick(attacker: Session) {
        for (slot in 0 until inventory.armour.size) {
            val piece = inventory.armour[slot] ?: continue
            val damage = thornsPrick(piece.stack.levelOf(THORNS)) ?: continue
            val worn = piece.stack.worn(THORNS_WEAR)
            if (worn != piece.stack) send(replaceSlot(inventory.armour, slot, ARMOUR_WINDOW, worn))
            if (worn == null) showAround(feet.toBlockPos(), LevelSoundEvent(LevelSoundEvent.BREAK, position, -1))
            showAround(attacker.feet.toBlockPos(), LevelSoundEvent(LevelSoundEvent.THORNS, attacker.position, -1))
            val fresh = !attacker.vitals.inGrace
            if (attacker.hurt(damage, DamageCause.THORNS, by = this) && fresh) attacker.knockBack(feet)
            if (attacker.dead) return
        }
    }

    /**
     * Whether a hit the player makes now with [held] smashes: with a mace,
     * having fallen a block and a half or more, and not slowed by Slow
     * Falling. Gliding doesn't stop it, as it does in Java.
     */
    private fun canSmash(held: ItemStack?) = smashesWith(held?.item?.name) && fallDistance >= SMASH_FALL && !onGround && effects[Effect.SLOW_FALLING] == null

    /**
     * Lands the player's smash on [target], from a fall of [fallen] blocks,
     * with [mace]: the fall does them no harm once they land, everyone
     * around hears it, and the ground bursts into dust if the other stood on
     * it. Wind Burst on the mace launches the player back up.
     */
    private fun smash(target: Session, fallen: Float, mace: ItemStack?) {
        fallDistance = 0f
        val sound = when {
            !target.onGround -> LevelSoundEvent.MACE_SMASH_AIR
            fallen > HEAVY_SMASH_FALL -> LevelSoundEvent.MACE_HEAVY_SMASH_GROUND
            else -> LevelSoundEvent.MACE_SMASH_GROUND
        }
        showAround(target.feet.toBlockPos(), LevelSoundEvent(sound, target.position, -1))
        if (target.onGround) showAround(target.feet.toBlockPos(), LevelEvent(LevelEvent.PARTICLES_SMASH_GROUND_DUST, target.feet, 0))
        val windBurst = mace?.levelOf(WIND_BURST) ?: 0
        if (windBurst <= 0) return
        send(SetActorMotion(entityId, Vec3(0f, windBurstLift(windBurst), 0f)))
        showAround(feet.toBlockPos(), LevelEvent(LevelEvent.PARTICLES_WIND_EXPLOSION, feet, 0), LevelSoundEvent(LevelSoundEvent.WIND_CHARGE_BURST, position, -1))
    }

    /**
     * Raises the shield the player holds while they sneak, in their hand or
     * else their offhand, and lowers it once they stop, or it leaves their
     * hands, or an axe disables it, which they and everyone who sees them
     * see.
     */
    private fun raiseShield() {
        val raised = sneaking && gameMode != GameMode.SPECTATOR && heldShield() != null && (cooldowns[SHIELD_COOLDOWN] ?: 0) <= aliveTicks
        if (raised == (shieldRaisedAt != null)) return
        shieldRaisedAt = if (raised) aliveTicks else null
        send(SetActorData(entityId, listOf(secondFlagsItem(playerFlags()))))
    }

    /** The shield the player would block with: one in their hand, or else their offhand, as its container, slot and window. */
    private fun heldShield(): Triple<Container, Int, Int>? =
        listOf(Triple(inventory.items, heldSlot, INVENTORY_WINDOW), Triple(inventory.offhand, 0, OFFHAND_WINDOW))
            .firstOrNull { (container, slot) -> container[slot]?.stack?.item?.name == SHIELD }

    /**
     * Blocks a hit of [damage] from [from], with [weapon], with the player's
     * shield, if it's been up long enough and the hit comes from in front of
     * them: it does nothing to them, but wears the shield, and an axe
     * disables it for a while. Everyone around hears it. Returns whether it
     * blocked the hit.
     */
    private fun blocks(from: Vec3, weapon: ItemStack?, damage: Float): Boolean {
        val raisedAt = shieldRaisedAt ?: return false
        if (aliveTicks - raisedAt < SHIELD_RAISE_TICKS || !shieldCovers(feet, yaw, from)) return false
        val (container, slot, window) = heldShield() ?: return false
        val shield = container[slot] ?: return false
        val worn = shield.stack.worn(shieldWear(damage))
        if (worn != shield.stack) send(replaceSlot(container, slot, window, worn))
        val disabled = disablesShields(weapon?.item?.name)
        showAround(feet.toBlockPos(), LevelSoundEvent(LevelSoundEvent.SHIELD_BLOCK, position, -1))
        if (worn == null || disabled) showAround(feet.toBlockPos(), LevelSoundEvent(LevelSoundEvent.BREAK, position, -1))
        if (disabled) {
            cooldowns[SHIELD_COOLDOWN] = aliveTicks + SHIELD_DISABLED_TICKS
            send(PlayerStartItemCooldown(SHIELD_COOLDOWN, SHIELD_DISABLED_TICKS))
            raiseShield()
        }
        return true
    }

    /**
     * Whether a hit the player makes now is critical: struck falling, with
     * [held], not a spear, and not flying, gliding, in water, on something
     * they climb, blind, or slowed or lifted by Slow Falling or Levitation.
     * Sprinting doesn't stop it, as it does in Java.
     */
    private fun canCrit(held: ItemStack?): Boolean {
        val at = feet.toBlockPos()
        return critsWith(held?.item?.name) && fallDistance > 0 && !onGround && !flying && !gliding && !world.isWet(at) &&
            world.stateAt(at)?.name !in CLIMBABLE && effects[Effect.SLOW_FALLING] == null && effects[Effect.BLINDNESS] == null &&
            effects[Effect.LEVITATION] == null
    }

    /**
     * Shows the client the player or mob [entityId] hit, by [action], like
     * the sparks of a critical hit, as many [particles] of them, if it's its
     * own player or one it can see.
     */
    private fun showHit(entityId: Long, action: Int, particles: Int) {
        if (entityId == this.entityId || entityId in shownPlayers || entityId in shownMobs) send(Animate(action, entityId, particles.toFloat()))
    }

    /**
     * Knocks the player back from [from], where whoever hit them stood:
     * away from there and up, by [push], less for the netherite they wear.
     * The client moves its player by it.
     */
    private fun knockBack(from: Vec3, push: HitPush = HitPush.PLAIN) {
        var dx = feet.x - from.x
        var dz = feet.z - from.z
        val across = sqrt(dx * dx + dz * dz)
        if (across > 0f) {
            dx /= across
            dz /= across
        }
        val kept = 1f - knockbackResistance(inventory.armour.contents().map { it?.stack })
        val force = push.force * kept
        send(SetActorMotion(entityId, Vec3(dx * force, push.lift * kept, dz * force)))
    }

    /** Sets the player burning for [ticks], as Fire Aspect does, which they and everyone who sees them see at once. */
    private fun setOnFire(ticks: Int) {
        val burning = vitals.fireTicks > 0
        ignite(ticks)
        if (!burning && vitals.fireTicks > 0) send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
    }

    /**
     * Heals the player by [amount], up to as many hearts as they can have,
     * of [cause], as Script API's `EntityHealCause` names it. Plugins hear
     * of it, and can change how much it is, or stop it.
     */
    fun heal(amount: Float, cause: String = "Heal") {
        if (dead || vitals.health >= vitals.maxHealth) return
        val healing = events.healing(this, amount, cause) ?: return
        if (!vitals.heal(healing)) return
        sendHealth()
        events.healed(this, healing, cause)
    }

    /**
     * Shows the client the player [entityId] flinching from [cause], if
     * it's its own player or one it can see. The client sounds the hurt by
     * its cause: the sound of burning, say, rather than the usual one.
     */
    private fun showHurt(entityId: Long, cause: DamageCause) {
        if (entityId == this.entityId || entityId in shownPlayers) send(ActorEvent(entityId, ActorEvent.HURT, cause.id))
    }

    /**
     * The player gliding another tick: their elytra wears a use every
     * second of it, on the twentieth tick, as the game has it, unless
     * they're in creative.
     */
    private fun tickGlide() {
        if (!gliding) {
            glideTicks = 0
            return
        }
        if (glideTicks % ELYTRA_WEAR_TICKS == ELYTRA_WEAR_TICKS - 1 && !creative) wearElytra()
        glideTicks++
    }

    /**
     * Wears the elytra the player has on by a use, which Unbreaking may
     * spare. An elytra doesn't break: with one use left, it stops flying,
     * and wears no further.
     */
    private fun wearElytra() {
        val chest = inventory.armour[ELYTRA_SLOT]?.takeIf { it.stack.item.name == ELYTRA } ?: return
        if (chest.stack.durability <= 1) return
        val worn = chest.stack.worn(1) ?: return
        if (worn != chest.stack) send(replaceSlot(inventory.armour, ELYTRA_SLOT, ARMOUR_WINDOW, worn))
    }

    /** Wears each piece of armour the player has on by [uses], as a blow does. One that wears out breaks, which everyone around hears. */
    private fun wearArmour(uses: Int) {
        val changed = mutableListOf<ServerPacket>()
        for (slot in 0 until inventory.armour.size) {
            val there = inventory.armour[slot]?.takeIf { armourOf(it.stack.item.name).first > 0 } ?: continue
            val worn = there.stack.worn(uses)
            if (worn == there.stack) continue
            changed += replaceSlot(inventory.armour, slot, ARMOUR_WINDOW, worn)
            if (worn == null) showAround(position.toBlockPos(), LevelSoundEvent(LevelSoundEvent.BREAK, position, -1))
        }
        if (changed.isNotEmpty()) send(*changed.toTypedArray())
    }

    /**
     * Sets the player burning for [ticks], unless they already burn for
     * longer, less a share for each level of Fire Protection they wear. A
     * dead one doesn't catch, as the blaze's fireball that killed them
     * would set their body burning on.
     */
    private fun ignite(ticks: Int) {
        if (dead) return
        val protection = inventory.armour.contents().sumOf { it?.stack?.levelOf(FIRE_PROTECTION) ?: 0 }
        vitals.fireTicks = maxOf(vitals.fireTicks, ticks - ticks * protection * FIRE_PROTECTION_SHARE / 100)
    }

    /**
     * Hurts the player by lightning that struck at [at], if it struck near
     * them, which sets them burning too.
     */
    fun struckNear(at: Vec3) {
        if (abs(feet.x - at.x) > LIGHTNING_REACH || abs(feet.z - at.z) > LIGHTNING_REACH || feet.y + playerHeight() < at.y || feet.y > at.y + LIGHTNING_REACH * 2) return
        if (!hurtable) return
        ignite(FIRE_BURNS)
        hurt(LIGHTNING_DAMAGE, DamageCause.LIGHTNING)
    }

    /**
     * What hurts and heals the player this tick, unless nothing can hurt
     * them: the void below the world; lava and fire, which set them burning,
     * and burning itself, once a second, unless Fire Resistance keeps them
     * from harm; a lit campfire or magma they don't sneak on; a cactus, a
     * berry bush they move through, and a block they're inside; water they
     * hold their breath under, once it runs out; poison, wither and
     * Regeneration; and their own healing, while they're well fed. Water and
     * rain put out their fire. They see what changes of their breath and fire.
     * Run once a tick.
     */
    /** The head of the bed the player sleeps in, and where they stood as they got in. */
    internal var sleepingIn: BlockPos? = null
        private set
    private var enteredBed: Vec3? = null

    /** The bed the player respawns at, by its head, which takes the place of a `/spawnpoint` spot, and where they stood as they set it. */
    private var spawnBed: BlockPos? = null
    private var bedStand: BlockPos? = null

    /** The respawn anchor in the Nether the player respawns at, which takes the place of a bed or a `/spawnpoint` spot, and where they stood as they set it. */
    private var spawnAnchor: BlockPos? = null
    private var anchorStand: BlockPos? = null

    /** The ticks since the player rested, as the game keeps them for its phantoms. */
    internal var sinceRest = 0
        private set

    fun tickHealth() {
        // Health that changed without being sent, as a player respawns.
        heedHealth()
        if (state != State.IN_GAME || dead) return
        aliveTicks++
        // The ticks since they rested, which phantoms come by, back to one asleep or without doInsomnia.
        if (gameMode != GameMode.SPECTATOR) sinceRest = if (sleepingIn != null || !world.rules.doInsomnia) 1 else (sinceRest + 1).coerceAtMost(Int.MAX_VALUE - 1)
        vitals.tick()
        val flags = playerFlags()
        val air = vitals.air
        if (hurtable) {
            val around = world.surroundings(feet, playerHeight(), eyes())
            hurtByWorld(around)
            breathe(around.underwater)
            if (!dead) effectsOnHealth()
            if (!dead) regenerate()
        } else {
            vitals.fireTicks = 0
            breathe(underwater = false)
        }
        if (dead) return
        tickGlide()
        tickHunger()
        stopUsingWhatsGone()
        raiseShield()
        tickLoading()
        if (playerFlags() != flags || vitals.air != air) {
            send(SetActorData(entityId, listOf(flagsItem(playerFlags()), ShortItem(ActorDataId.AIR_SUPPLY, maxOf(vitals.air, 0).toShort()))))
        }
        if (hunger.food to hunger.saturation != shownHunger) sendHunger()
    }

    /**
     * What the player's hunger does this tick: in peace, their food bar
     * fills again a point every half second, the Hunger effect tires them,
     * and Saturation feeds them. With hunger switched off, the bar stays
     * full.
     */
    private fun tickHunger() {
        if (!world.features.hunger) {
            hunger.reset()
        } else {
            if (world.difficulty == Difficulty.PEACEFUL && aliveTicks % PEACEFUL_FEEDING_INTERVAL == 0 && !hunger.full) hunger.food++
            effects[Effect.HUNGER]?.let { exhaust(HUNGER_EFFECT_EXHAUSTION * (it.amplifier + 1)) }
        }
        effects[Effect.SATURATION]?.let { if (world.features.food) hunger.eat(it.amplifier + 1, 1f) }
    }

    /**
     * The client saying its player is eating or drinking, as it does every
     * few ticks while it does: the sound of it, and the bits of food from
     * their mouth, for them and everyone who sees them, by what they hold.
     * The client shows its own player eating only as the server says, so
     * it's heard in step with what the client shows, whatever Kore makes of
     * the eating itself.
     */
    private fun onEating() {
        if (!world.features.food || dead) return
        val held = withHand(eating?.offhand == true) { hand[handSlot] }?.stack?.takeIf { it.item.food != null } ?: return
        val event = ActorEvent(entityId, ActorEvent.EATING_ITEM, (held.item.runtimeId shl EATING_ITEM_SHIFT) or held.aux)
        viewers().filter { it.isInGame }.forEach { it.showEating(entityId, event) }
    }

    /** Shows the client the player [entityId] eating, [event], if it's its own player or one it can see. */
    private fun showEating(entityId: Long, event: ActorEvent) {
        if (entityId == this.entityId || entityId in shownPlayers) send(event)
    }

    /** Tires the player by [amount], unless their hunger is switched off, or they're in creative or spectator. */
    private fun exhaust(amount: Float) {
        if (!world.features.hunger || (gameMode != GameMode.SURVIVAL && gameMode != GameMode.ADVENTURE)) return
        hunger.exhaust(amount, peace = world.difficulty == Difficulty.PEACEFUL)
    }

    private fun hurtByWorld(around: Surroundings) {
        val rules = world.rules
        val burns = rules.fireDamage && effects[Effect.FIRE_RESISTANCE] == null
        if (feet.y < world.dimension.minY - VOID_DEPTH) hurt(VOID_DAMAGE, DamageCause.VOID)
        if (around.lava) {
            ignite(LAVA_BURNS)
            if (burns) hurt(LAVA_DAMAGE, DamageCause.LAVA)
        }
        if (around.fire > 0) {
            ignite(FIRE_BURNS)
            if (burns) hurt(around.fire.toFloat(), DamageCause.FIRE)
        }
        if (around.campfire > 0 && !sneaking && burns) hurt(around.campfire.toFloat(), DamageCause.FIRE)
        val frostWalker = inventory.armour[FEET_SLOT]?.stack?.levelOf(FROST_WALKER) ?: 0
        if (around.magma && onGround && !sneaking && frostWalker == 0 && burns) hurt(1f, DamageCause.MAGMA)
        if (around.cactus) hurt(1f, DamageCause.CACTUS)
        if (around.berryBush && (abs(delta.x) >= BERRY_PRICK_MOVE || abs(delta.z) >= BERRY_PRICK_MOVE)) hurt(1f, DamageCause.BERRY_BUSH)
        if (around.suffocating) hurt(1f, DamageCause.SUFFOCATION)
        if (vitals.fireTicks > 0 && (around.water || world.rainingAt(position.toBlockPos()))) {
            vitals.fireTicks = 0
            showAround(position.toBlockPos(), LevelSoundEvent(FIZZ, position, -1))
        }
        if (vitals.fireTicks > 0) {
            if (vitals.fireTicks % BURN_INTERVAL == 0 && !around.lava && burns) hurt(1f, DamageCause.BURNING)
            vitals.fireTicks--
        }
    }

    /**
     * The player breathing, or holding their breath [underwater], unless
     * Water Breathing or Conduit Power lets them breathe there, which runs out
     * a tick at a time, less often with Respiration, and then drowns them a
     * little every second. Above water, they get their breath back quickly.
     */
    private fun breathe(underwater: Boolean) {
        breathing = !underwater || effects[Effect.WATER_BREATHING] != null || effects[Effect.CONDUIT_POWER] != null
        if (breathing) {
            vitals.air = minOf(PLAYER_MAX_AIR.toInt(), vitals.air + BREATH_REGAINED)
            return
        }
        val respiration = inventory.armour[HEAD_SLOT]?.stack?.levelOf(RESPIRATION) ?: 0
        if (respiration > 0 && Random.nextInt(respiration + 1) > 0) return
        if (--vitals.air > -DROWNING_INTERVAL) return
        vitals.air = 0
        if (world.rules.drowningDamage) hurt(DROWNING_DAMAGE, DamageCause.DROWNING)
    }

    /**
     * What the player's effects do to their health: Regeneration heals them
     * and poison and wither hurt them, each so many ticks apart, twice as
     * often a level up. Poison leaves them half a heart, but fatal poison doesn't.
     */
    private fun effectsOnHealth() {
        fun due(effect: Int, every: Int): Boolean {
            val on = effects[effect] ?: return false
            val interval = every shr on.amplifier
            val ticks = if (on.ticksLeft == INFINITE_EFFECT) aliveTicks else on.ticksLeft
            return interval <= 0 || ticks % interval == 0
        }
        if (due(Effect.REGENERATION, REGENERATION_EVERY)) heal(1f, "Regeneration")
        if (due(Effect.POISON, POISON_EVERY) && vitals.health > 1) hurt(1f, DamageCause.MAGIC)
        if (due(Effect.FATAL_POISON, POISON_EVERY)) hurt(1f, DamageCause.MAGIC)
        if (due(Effect.WITHER, WITHER_EVERY)) hurt(1f, DamageCause.WITHER)
    }

    /**
     * The player healing by themselves, as the rules let them: a point every
     * four seconds while they have 18 food or more, which tires them, and
     * every second in peace. Or, with no food at all, starving a point
     * every four seconds, down to five hearts on easy and half a heart on
     * normal, and to death on hard.
     */
    private fun regenerate() {
        val rules = world.rules
        val difficulty = world.difficulty
        if (difficulty == Difficulty.PEACEFUL && rules.naturalRegeneration && aliveTicks % PEACEFUL_REGENERATION_INTERVAL == 0) heal(1f, "SelfHeal")
        val regenerating = rules.naturalRegeneration && hunger.food >= WELL_FED && vitals.health < vitals.maxHealth
        val starving = hunger.food <= 0
        if (!regenerating && !starving) {
            sinceRegeneration = 0
            return
        }
        if (++sinceRegeneration < REGENERATION_INTERVAL) return
        sinceRegeneration = 0
        if (regenerating) {
            heal(1f, "SelfHeal")
            exhaust(REGENERATION_EXHAUSTION)
        } else if (difficulty == Difficulty.HARD || vitals.health > STARVES_DOWN_TO.getValue(difficulty)) {
            hurt(1f, DamageCause.STARVATION)
        }
    }

    /** The player's health and absorption, as their client shows them: in whole half hearts, rounded up, as the game shows them. */
    private fun healthAttributes() = listOf(
        Attribute(HEALTH, 0f, vitals.maxHealth, ceil(vitals.health), default = baseMaxHealth),
        Attribute(ABSORPTION, 0f, Float.MAX_VALUE, ceil(vitals.absorption), default = 0f),
    )

    private fun sendHealth() {
        if (isInGame) send(UpdateAttributes(entityId, healthAttributes()))
        heedHealth()
    }

    /** The player's health as plugins last heard of it. */
    private var heardHealth: Float? = null

    /** Tells plugins the player's health changed, if it has since they last heard, in the game. */
    private fun heedHealth() {
        if (!isInGame) return
        val now = vitals.health
        val was = heardHealth
        heardHealth = now
        if (was != null && was != now) events.healthChanged(this, was, now)
    }

    /** The player's food bar, saturation and exhaustion, as their client shows them. */
    private fun hungerAttributes() = listOf(
        Attribute(FOOD, 0f, MAX_FOOD.toFloat(), hunger.food.toFloat(), default = MAX_FOOD.toFloat()),
        Attribute(SATURATION, 0f, MAX_FOOD.toFloat(), hunger.saturation, default = MAX_FOOD.toFloat()),
        Attribute(EXHAUSTION, 0f, SHOWN_MAX_EXHAUSTION, hunger.exhaustion.coerceAtMost(SHOWN_MAX_EXHAUSTION), default = 0f),
    )

    private fun sendHunger() {
        if (!isInGame) return
        send(UpdateAttributes(entityId, hungerAttributes()))
        shownHunger = hunger.food to hunger.saturation
    }

    /** Kills the player, as `/kill` does, unless they're in creative, where nothing can. Returns whether they died. */
    fun kill(): Boolean {
        if (gameMode == GameMode.CREATIVE) return false
        if (!dead) {
            die(DIED)
            events.died(this, "selfDestruct", null)
        }
        return true
    }

    /**
     * The player dying, of [cause], the key of the message that says so, at
     * the hands of [killer], if another player killed them, with [weapon],
     * if it has a name of its own, which the message says too. Everyone
     * around sees them fall over, and a moment later they're gone, and
     * everyone hears how they died, if the rules say to. They drop what they
     * had, but what's cursed to vanish, which goes, and some of their
     * experience, unless the rules keep it, and their effects end. Their
     * screen says how they died, and waits for them to respawn.
     */
    private fun die(cause: String, killer: String? = null, weapon: String? = null) {
        wake()
        val message = if (killer != null && weapon != null) "$cause.item" else cause
        val parameters = listOfNotNull(name, killer, weapon.takeIf { killer != null })
        leaveVehicle(land = false)
        dead = true
        // The leads they held drop.
        for (led in world.leashedTo(entityId)) {
            led.leashHolder = null
            world.dropLead(led.position, game.items, game.random)
        }
        eating = null
        drawing = null
        loading = null
        spinning = false
        cooldowns.clear()
        if (shieldRaisedAt != null) {
            shieldRaisedAt = null
            send(SetActorData(entityId, listOf(secondFlagsItem(playerFlags()))))
        }
        stopBreaking()
        closeWindow(reply = true, byServer = true, why = VirtualContainerListener.PLAYER_DIED)
        vitals.health = 0f
        // Their fire goes out, which they're shown, or their body burns on as it falls.
        val burning = vitals.fireTicks > 0
        vitals.fireTicks = 0
        if (burning) send(SetActorData(entityId, listOf(flagsItem(playerFlags()))))
        sendHealth()
        viewers().filter { it.isInGame }.forEach { it.showDeath(entityId) }
        if (world.rules.showDeathMessages) tellEveryone(Text(Text.TRANSLATION, "%$message", parameters = parameters, needsTranslation = true))
        if (!world.rules.keepInventory) dropEverything()
        val ended = effects.clear()
        if (ended.isNotEmpty()) send(*ended.map { MobEffect(entityId, MobEffect.REMOVE, it) }.toTypedArray(), visibleEffects())
        effectsEnded(ended)
        val shownSpawn = spawnPointElsewhere()?.second?.let { Vec3(it.x, it.y + PLAYER_EYE_HEIGHT, it.z) } ?: spawnEyes()
        send(DeathInfo(message, parameters), Respawn(shownSpawn, Respawn.SEARCHING_FOR_SPAWN, entityId))
        schedule(DEAD_BODY_TICKS) { if (dead) bodyGone = true }
        log.debug("{} died: {}", name, message)
    }

    /** Shows the client the player [entityId] dying, if it's its own player or one it can see. */
    private fun showDeath(entityId: Long) {
        if (entityId == this.entityId || entityId in shownPlayers) send(ActorEvent(entityId, ActorEvent.DEATH, 0))
    }

    /**
     * Drops everything the player had, as dying does, around where they
     * were, but what's cursed to vanish, which goes; and some of their
     * experience, the rest of which they lose.
     */
    private fun dropEverything() {
        val from = Vec3(position.x, position.y - DEATH_DROP_BELOW_EYES, position.z)
        val windows = listOf(INVENTORY_WINDOW to inventory.items, OFFHAND_WINDOW to inventory.offhand, ARMOUR_WINDOW to inventory.armour)
        for ((_, container) in windows) {
            for (slot in 0 until container.size) {
                val there = container[slot] ?: continue
                container[slot] = null
                if (there.stack.levelOf(VANISHING) > 0) continue
                val spread = Random.nextFloat() * DEATH_DROP_SPREAD
                val angle = Random.nextDouble(2 * PI)
                world.spawnItem(there.stack, from, Vec3((-sin(angle) * spread).toFloat(), 0.2f, (cos(angle) * spread).toFloat()), DEATH_PICKUP_DELAY)
            }
        }
        send(*windows.map { (window, container) -> InventoryContent(window, List(container.size) { null }) }.toTypedArray())
        val dropped = minOf(experience.level * DEATH_EXPERIENCE_PER_LEVEL, MAX_DEATH_EXPERIENCE)
        experience = PlayerExperience()
        sendExperience()
        if (dropped > 0) world.dropExperience(feet, dropped)
    }

    /** Where the player respawns, at their eyes: the middle of their spawn point, or of the world's spawn. */
    private fun spawnEyes(): Vec3 {
        // The overworld's spawn for the player, wherever they died: a /spawnpoint spot in another dimension isn't, as [respawnSpot] has it.
        val world = game.overworld.world
        // A bed's spawn stands them up beside it; one found gone is forgotten, and one boxed in kept, the world's spawn taking its place.
        spawnBed?.let { head ->
            when (val found = world.bedRespawn(head)) {
                is BedRespawn.At -> return Vec3(found.feet.x, found.feet.y + PLAYER_EYE_HEIGHT, found.feet.z)
                BedRespawn.Blocked -> bedMessage(BED_NOT_VALID, grey = false)
                BedRespawn.Gone -> {
                    bedMessage(BED_NOT_VALID, grey = false)
                    spawnBed = null
                    bedStand = null
                }
            }
            return world.spawn.let { Vec3(it.x + 0.5f, it.y + PLAYER_EYE_HEIGHT, it.z + 0.5f) }
        }
        val spawn = spawnPoint?.takeIf { spawnPointDimension == Dimension.OVERWORLD } ?: world.spawn
        return Vec3(spawn.x + 0.5f, spawn.y + PLAYER_EYE_HEIGHT, spawn.z + 0.5f)
    }

    /**
     * Where the player's `/spawnpoint` spot has them respawn, by their feet,
     * if it's in a dimension other than the overworld that the world has.
     */
    private fun spawnPointElsewhere(): Pair<Dimension, Vec3>? {
        val spot = spawnPoint ?: return null
        if (spawnPointDimension == Dimension.OVERWORLD || game.overworld.inside(spawnPointDimension) == null) return null
        return spawnPointDimension to Vec3(spot.x + 0.5f, spot.y.toFloat(), spot.z + 0.5f)
    }

    /**
     * Where the player respawns, and in which dimension, by their feet: at
     * their respawn anchor in the Nether, if it works, which takes a charge,
     * at their `/spawnpoint` spot in the dimension it was set in, or else in
     * the overworld, at their bed or the world's spawn.
     */
    private fun respawnSpot(): Pair<Dimension, Vec3> =
        anchorFeet()?.let { Dimension.NETHER to it } ?: spawnPointElsewhere() ?: spawnEyes().let { Dimension.OVERWORLD to Vec3(it.x, it.y - PLAYER_EYE_HEIGHT, it.z) }

    /**
     * Where the player respawns at their respawn anchor, by their feet, if
     * it's set and still works, taking a charge, which everyone in the Nether
     * with its chunk sees. One gone is forgotten; one empty or blocked is kept,
     * and the player told, as BDS tells them.
     */
    private fun anchorFeet(): Vec3? {
        val anchor = spawnAnchor ?: return null
        val nether = game.overworld.inside(Dimension.NETHER)?.world ?: return null
        return when (val found = nether.anchorRespawn(anchor, anchorStand ?: anchor)) {
            is AnchorRespawn.At -> found.feet.also { everyone().filter { it.isInGame && it.world === nether }.showAround(nether.packetsFor(found.changes)) }
            AnchorRespawn.Blocked -> null.also { bedMessage(ANCHOR_NOT_VALID, grey = false) }
            AnchorRespawn.Gone -> null.also {
                bedMessage(ANCHOR_NOT_VALID, grey = false)
                spawnAnchor = null
                anchorStand = null
            }
        }
    }

    /**
     * Sets the player's spawn at the respawn anchor at [anchor], as BDS's
     * Player::setSpawnPoint for one: unless it's their spawn already, the
     * anchor and where they stand take the place of any bed or `/spawnpoint`
     * spot, the client hears it's in the Nether, and everyone around hears
     * the anchor's set_spawn sound, and the player the message.
     */
    private fun setAnchorSpawn(anchor: BlockPos) {
        if (spawnAnchor == anchor) return
        val feetY = position.y - PLAYER_EYE_HEIGHT
        // Feet a hair over a block's top stand on it, and those sunk into one, like soul sand, on the block above.
        val stand = BlockPos(kotlin.math.floor(position.x).toInt(), kotlin.math.ceil(feetY - STAND_SLACK).toInt(), kotlin.math.floor(position.z).toInt())
        spawnAnchor = anchor
        anchorStand = stand
        spawnBed = null
        bedStand = null
        spawnPoint = null
        send(SetSpawnPosition(SetSpawnPosition.PLAYER, stand, anchor, Dimension.NETHER.id))
        showAround(world.packetsFor(Changes(emptyMap(), emptyList(), listOf(BlockSound(anchor, "respawn_anchor.set_spawn", -1)))))
        bedMessage("tile.respawn_anchor.respawnSet")
    }

    /**
     * Sets where the player respawns, as `/spawnpoint` does, in the
     * dimension they're in, or, for null, back to the world's spawn.
     */
    fun setSpawnPoint(pos: BlockPos?) {
        spawnPoint = pos
        spawnPointDimension = if (pos != null) world.dimension else Dimension.OVERWORLD
        spawnBed = null
        bedStand = null
        spawnAnchor = null
        anchorStand = null
        tell(pos?.let(::spawnPointShown) ?: SetSpawnPosition(SetSpawnPosition.PLAYER, game.overworld.world.spawn))
    }

    /** The forms plugins showed the player that they've yet to answer, by the IDs they were sent with. */
    private val forms = HashMap<Int, (FormAnswer) -> Unit>()
    private var lastFormId = 0

    /**
     * Ticks since a form with an image from the web went to the player, while they've yet to answer it, or null.
     * The client only fetches such an image once their attributes change with the form up, so
     * their experience is sent again, as it is, at each of [FORM_IMAGE_NUDGES].
     */
    private var formImageTicks: Int? = null

    /** The form [formImageTicks] counts from. */
    private var formImageId = 0

    override fun showForm(json: String, answered: (FormAnswer) -> Unit) {
        if (!isInGame) return answered(FormAnswer.Rejected(FormAnswer.PLAYER_QUIT))
        val id = ++lastFormId
        forms[id] = answered
        send(ModalFormRequestPacket(id, json))
        if (WEB_IMAGE in json) {
            formImageTicks = 0
            formImageId = id
        }
    }

    /** Nudges the client into fetching a form's images from the web, a few ticks after it's shown. */
    private fun tickFormImages() {
        val ticks = formImageTicks ?: return
        if (formImageId !in forms || ticks > FORM_IMAGE_NUDGES.last()) {
            formImageTicks = null
            return
        }
        if (ticks in FORM_IMAGE_NUDGES) sendExperience()
        formImageTicks = ticks + 1
    }

    override fun closeForms() = tell(ClientboundCloseFormPacket())

    /** A form answered, closed, or not shown as the player was busy. An answer to a form not waiting on one is let be. */
    private fun onFormResponse(packet: ModalFormResponse) {
        val answered = forms.remove(packet.formId) ?: return
        answered(
            when {
                packet.cancelReason != null -> FormAnswer.Cancelled(busy = packet.cancelReason == ModalFormResponse.USER_BUSY)
                packet.response == null -> FormAnswer.Cancelled(busy = false)
                else -> FormAnswer.Answered(packet.response)
            },
        )
    }

    /** Gives up on the forms the player has yet to answer, for [reason]: they won't be answered in this world. */
    private fun dropForms(reason: String) {
        val waiting = forms.values.toList()
        forms.clear()
        waiting.forEach { it(FormAnswer.Rejected(reason)) }
    }

    /** Sends the client [packets], if it's in the game, as commands show players titles and sounds, and where spawns are. */
    fun tell(vararg packets: ServerPacket) {
        if (isInGame) send(*packets)
    }

    /**
     * Brings the player back to life at the world's spawn, once they've
     * chosen to respawn and the client is ready: whole again, facing south
     * and looking straight ahead, where everyone sees them get up again.
     */
    private fun onRespawn(packet: Respawn) {
        if (!dead || packet.state != Respawn.CLIENT_READY_TO_SPAWN) return
        dead = false
        bodyGone = false
        vitals.reset()
        hunger.reset()
        breathing = true
        // A respawn anchor's spawn is in the Nether, wherever they died, and a /spawnpoint spot's in its own dimension; without either, the overworld's.
        val (home, feet) = respawnSpot()
        val eyes = Vec3(feet.x, feet.y + PLAYER_EYE_HEIGHT, feet.z)
        send(Respawn(eyes, Respawn.READY_TO_SPAWN, entityId), *playerState())
        if (world.dimension != home) {
            // From another dimension, they go across once the client says they've respawned, as BDS takes them.
            respawnInto = home
            respawnFeet = feet
            respawnWait = 0
        } else {
            teleport(feet, SPAWN_YAW, SPAWN_PITCH)
        }
        // Anyone still seeing them lie dead sees them get up, and go to where they respawned as players sync. Taking them
        // away and showing them afresh instead, so soon after, loses their skin on some clients, which show them as Steve.
        val look = look()
        viewers().forEach { it.showAlive(entityId, look) }
        log.debug("{} respawned", name)
        events.playerSpawned(this, initial = false)
    }

    /**
     * Shows the client the player [entityId], whom it saw die, alive again,
     * if it still shows them, as they [look] now. Their size goes with it:
     * the client keeps the one it shrank them to as they fell, which leaves
     * their hitbox and name down by their feet.
     */
    private fun showAlive(entityId: Long, look: Look) {
        if (entityId !in shownPlayers) return
        val size = listOf(flagsItem(shownFlags(look)), FloatItem(ActorDataId.WIDTH, PLAYER_WIDTH), FloatItem(ActorDataId.HEIGHT, heightOf(look)))
        send(ActorEvent(entityId, ActorEvent.SPAWN_ALIVE, 0), SetActorData(entityId, size))
    }

    /** What the player holds, if anything. */
    val heldStack: ItemStack? get() = hand[handSlot]?.stack

    /** Puts [stack] in the player's hand in place of what they held, as the same stack, changed. */
    fun replaceHeld(stack: ItemStack) {
        val held = hand[handSlot] ?: return
        hand[handSlot] = SlotStack(stack, inventory.newStackId())
        send(handShown())
        log.debug("{}'s {} is now {}", name, held.stack.item.name, stack)
    }

    /** Gives the player [stack]: as much as fits among their items, with the rest dropped at their feet. */
    fun give(stack: ItemStack) {
        val (slots, left) = inventory.add(stack)
        if (slots.isNotEmpty()) send(*slots.map(::slotOf).toTypedArray())
        var dropping = left
        while (dropping > 0) {
            val count = minOf(dropping, stack.item.maxStackSize)
            world.spawnItem(stack.copy(count = count), feet, Vec3(0f, 0f, 0f), pickupDelay = 0)
            dropping -= count
        }
        // As BDS, it pops at their eyes, for everyone around to hear.
        showAround(position.toBlockPos(), LevelSoundEvent(GIVEN_POP, position, -1))
        log.debug("{} was given {} {}", name, stack.count, stack.item.name)
    }

    /**
     * Takes the player's items that [matching] picks out, from their
     * inventory, offhand and armour, up to [maxCount] of them, or all with a
     * negative count. A count of none takes nothing. Returns how many it
     * took, or with none, how many there are.
     */
    fun clearItems(maxCount: Int, matching: (ItemStack) -> Boolean): Int {
        var found = 0
        val changed = mutableListOf<ServerPacket>()
        for ((container, window) in listOf(inventory.items to INVENTORY_WINDOW, inventory.offhand to OFFHAND_WINDOW, inventory.armour to ARMOUR_WINDOW)) {
            for (slot in 0 until container.size) {
                val there = container[slot]?.takeIf { matching(it.stack) } ?: continue
                if (maxCount == 0) {
                    found += there.stack.count
                    continue
                }
                val taking = if (maxCount < 0) there.stack.count else minOf(there.stack.count, maxCount - found)
                if (taking == 0) continue
                container[slot] = if (taking < there.stack.count) there.copy(stack = there.stack.copy(count = there.stack.count - taking)) else null
                found += taking
                changed += slotPacket(slot, container[slot], window)
            }
        }
        if (changed.isNotEmpty()) send(*changed.toTypedArray())
        return found
    }

    /** Disconnects the player, for [reason] if there is one, as a command kicking them does. Everyone hears they left. */
    override fun kick(reason: String?) {
        log.info("{} was kicked{}", name, reason?.let { ": $it" }.orEmpty())
        disconnect(Disconnect.Reason.KICKED, reason)
    }

    /**
     * Disconnects the player, for [reason], with [message] to show them if
     * there is one. Everyone hears they left, unless the server's stopping,
     * when everyone's leaving, and the log has no need to say so of each.
     */
    fun disconnect(reason: Disconnect.Reason, message: String? = null) {
        if (state == State.CLOSED) return
        send(Disconnect(reason, message))
        leave(announce = reason != Disconnect.Reason.SHUTDOWN)
        state = State.CLOSED
    }

    /** Saves where the player got to, if they're in the game, as an autosave does. */
    fun savePlayer() {
        val identity = player ?: return
        if (state == State.IN_GAME) game.players.save(identity.uuid, savedData())
    }

    /**
     * What's kept of the player between sessions, as the game saves a
     * player: where their eyes are and which way they look, their game
     * mode, their items, by slot, in their inventory, armour, offhand and
     * ender chest, the hotbar slot they hold, their experience, where they
     * respawn, if `/spawnpoint` set it, and their health, breath and fire.
     */
    private fun savedData(): NbtMap {
        fun listed(container: Container) = (0 until container.size).map { slot -> container[slot]?.let { ItemStacks.nbtOf(it.stack, slot) } ?: EMPTY_SLOT }
        return NbtMap.builder()
            .putString("identifier", "minecraft:player")
            .putLong("UniqueID", uniqueId)
            .putList("Pos", NbtType.FLOAT, listOf(position.x, position.y, position.z))
            .putInt("DimensionId", world.dimension.id)
            .putString(SAVED_WORLD, worldName)
            .putList("Rotation", NbtType.FLOAT, listOf(yaw, pitch))
            .putInt("PlayerGameMode", gameMode.id)
            .putInt("SelectedInventorySlot", heldSlot)
            .putList("Inventory", NbtType.COMPOUND, listed(inventory.items))
            .putList("Armor", NbtType.COMPOUND, listed(inventory.armour))
            .putList("Offhand", NbtType.COMPOUND, listed(inventory.offhand))
            .putList("EnderChestInventory", NbtType.COMPOUND, listed(enderChest))
            .putInt("PlayerLevel", experience.level)
            .putFloat("PlayerLevelProgress", experience.progress)
            .apply { spawnPoint?.let { putInt("SpawnX", it.x).putInt("SpawnY", it.y).putInt("SpawnZ", it.z).putInt("SpawnDimension", spawnPointDimension.id) } }
            .apply {
                spawnBed?.let { bed ->
                    val stand = bedStand ?: bed
                    putInt("SpawnBlockPositionX", bed.x).putInt("SpawnBlockPositionY", bed.y).putInt("SpawnBlockPositionZ", bed.z)
                    putInt("SpawnX", stand.x).putInt("SpawnY", stand.y).putInt("SpawnZ", stand.z)
                    putInt("SpawnDimension", Dimension.OVERWORLD.id)
                }
                spawnAnchor?.let { anchor ->
                    val stand = anchorStand ?: anchor
                    putInt("SpawnBlockPositionX", anchor.x).putInt("SpawnBlockPositionY", anchor.y).putInt("SpawnBlockPositionZ", anchor.z)
                    putInt("SpawnX", stand.x).putInt("SpawnY", stand.y).putInt("SpawnZ", stand.z)
                    putInt("SpawnDimension", Dimension.NETHER.id)
                }
            }
            .putList("Attributes", NbtType.COMPOUND, savedAttributes())
            .putShort("Air", vitals.air.coerceAtLeast(0).toShort())
            .putShort("Fire", vitals.fireTicks.toShort())
            .putInt("TimeSinceRest", sinceRest)
            .putList("ActiveEffects", NbtType.COMPOUND, savedEffects())
            .apply { if (tags.isNotEmpty()) putList("Tags", NbtType.STRING, tags.toList()) }
            .apply { if (baseMaxHealth != MAX_HEALTH) putFloat(BASE_MAX_HEALTH, baseMaxHealth) }
            .apply { if (!dynamicProperties.isEmpty) putCompound(DYNAMIC_PROPERTIES_SAVED, dynamicProperties.toNbt()) }
            .build()
    }

    /** The player's effects, as the game saves them, each lasting as long on every difficulty. */
    private fun savedEffects(): List<NbtMap> = effects.all.entries.sortedBy { it.key }.map { (effect, on) ->
        NbtMap.builder()
            .putByte("Id", effect.toByte())
            .putByte("Amplifier", on.amplifier.toByte())
            .putInt("Duration", on.ticksLeft)
            .putInt("DurationEasy", on.ticksLeft).putInt("DurationNormal", on.ticksLeft).putInt("DurationHard", on.ticksLeft)
            .putBoolean("Ambient", on.ambient)
            .putBoolean("ShowParticles", on.particles)
            .putBoolean("DisplayOnScreenTextureAnimation", false)
            .build()
    }

    /** The player's health, absorption and hunger, as the game saves them among their attributes. */
    private fun savedAttributes(): List<NbtMap> = listOf(
        savedAttribute(HEALTH, vitals.health, MAX_HEALTH, vitals.maxHealth),
        savedAttribute(ABSORPTION, vitals.absorption, 0f, Float.MAX_VALUE),
        savedAttribute(FOOD, hunger.food.toFloat(), MAX_FOOD.toFloat(), MAX_FOOD.toFloat()),
        savedAttribute(SATURATION, hunger.saturation, MAX_FOOD.toFloat(), MAX_FOOD.toFloat()),
        savedAttribute(EXHAUSTION, hunger.exhaustion, 0f, SHOWN_MAX_EXHAUSTION),
    )

    private fun savedAttribute(name: String, current: Float, base: Float, max: Float): NbtMap = NbtMap.builder()
        .putString("Name", name)
        .putFloat("Base", base).putFloat("Current", current)
        .putFloat("Min", 0f).putFloat("Max", max)
        .putFloat("DefaultMin", 0f).putFloat("DefaultMax", max)
        .build()

    /**
     * Picks up where the player left off last time, as [savedData] kept it,
     * for whatever it kept that Kore can use, but which way they looked:
     * they face south again, looking straight ahead, as they do joining for
     * the first time.
     */
    private fun restoreFrom(data: NbtMap) {
        uniqueId = data.getLong("UniqueID", 0)
        // Where they were is in the dimension they were in, if the server has it, else the overworld's spawn stands in: in the world
        // they were saved in, as a save worlds share is in each, and so one saved in another world has them at this one's spawn.
        val savedIn = data.getString(SAVED_WORLD, "")
        val dimension = Dimension.of(data.getInt("DimensionId", 0))?.takeIf { savedIn.isEmpty() || savedIn == worldName }
        val there = dimension?.let { game.overworld.inside(it) }
        if (there != null) game = there
        data.getList("Pos", NbtType.FLOAT, emptyList()).takeIf { it.size == 3 && there != null }?.let { Vec3(it[0], it[1], it[2]) }?.takeIf { it.isPlausible() }?.let {
            position = it
            viewCentre = it.toBlockPos().chunk
        }
        GameMode.entries.find { it.id == data.getInt("PlayerGameMode", -1) && it != GameMode.DEFAULT }?.let { gameMode = it }
        heldSlot = data.getInt("SelectedInventorySlot", 0).coerceIn(0, HOTBAR_SIZE - 1)
        for ((name, container) in listOf("Inventory" to inventory.items, "Armor" to inventory.armour, "Offhand" to inventory.offhand, "EnderChestInventory" to enderChest)) {
            data.getList(name, NbtType.COMPOUND, emptyList()).forEachIndexed { index, saved ->
                val (slot, stack) = game.items.fromNbt(saved) ?: return@forEachIndexed
                // Armour and the offhand go by their order, as the game lists them.
                val at = if (name == "Armor" || name == "Offhand") index else slot
                if (at in 0 until container.size) container[at] = SlotStack(stack, inventory.newStackId())
            }
        }
        experience = PlayerExperience(data.getInt("PlayerLevel", 0).coerceAtLeast(0), data.getFloat("PlayerLevelProgress", 0f).coerceIn(0f, 1f))
        tags += data.getList("Tags", NbtType.STRING, emptyList())
        // A bed's spawn, if one's saved, takes the place of a /spawnpoint spot.
        val bed = listOf("SpawnBlockPositionX", "SpawnBlockPositionY", "SpawnBlockPositionZ")
        if (bed.all(data::containsKey) && bed.none { data.getInt(it) == Int.MIN_VALUE }) {
            val block = BlockPos(data.getInt(bed[0]), data.getInt(bed[1]), data.getInt(bed[2]))
            val stand = if (listOf("SpawnX", "SpawnY", "SpawnZ").all(data::containsKey)) BlockPos(data.getInt("SpawnX"), data.getInt("SpawnY"), data.getInt("SpawnZ")) else null
            // A spawn in the Nether is a respawn anchor's.
            if (data.getInt("SpawnDimension", Dimension.OVERWORLD.id) == Dimension.NETHER.id) {
                spawnAnchor = block
                anchorStand = stand
            } else {
                spawnBed = block
                bedStand = stand
            }
        } else if (listOf("SpawnX", "SpawnY", "SpawnZ").all(data::containsKey)) {
            spawnPoint = BlockPos(data.getInt("SpawnX"), data.getInt("SpawnY"), data.getInt("SpawnZ"))
            spawnPointDimension = Dimension.of(data.getInt("SpawnDimension", Dimension.OVERWORLD.id)) ?: Dimension.OVERWORLD
        }
        baseMaxHealth = data.getFloat(BASE_MAX_HEALTH, MAX_HEALTH).takeIf { it.isFinite() && it >= 1f && it <= MOST_MAX_HEALTH } ?: MAX_HEALTH
        vitals.maxHealth = baseMaxHealth
        dynamicProperties.clearAll()
        DynamicProperties.fromNbt(data.getCompound(DYNAMIC_PROPERTIES_SAVED, NbtMap.EMPTY)).let { read -> read.plugins.forEach { dynamicProperties.replace(it, read[it]) } }
        restoreEffects(data.getList("ActiveEffects", NbtType.COMPOUND, emptyList()))
        sinceRest = data.getInt("TimeSinceRest", 0).coerceAtLeast(0)
        val attributes = data.getList("Attributes", NbtType.COMPOUND, emptyList()).associateBy { it.getString("Name") }
        attributes[HEALTH]?.let { vitals.health = it.getFloat("Current", MAX_HEALTH).coerceIn(0f, vitals.maxHealth) }
        attributes[ABSORPTION]?.let { vitals.absorption = it.getFloat("Current", 0f).coerceAtLeast(0f) }
        attributes[FOOD]?.let { hunger.food = it.getFloat("Current", MAX_FOOD.toFloat()).toInt().coerceIn(0, MAX_FOOD) }
        attributes[SATURATION]?.let { hunger.saturation = it.getFloat("Current", STARTING_SATURATION).coerceIn(0f, hunger.food.toFloat()) }
        attributes[EXHAUSTION]?.let { hunger.exhaustion = it.getFloat("Current", 0f).coerceIn(0f, SHOWN_MAX_EXHAUSTION) }
        // Health saved as none is a player who left dead, back as if they'd respawned.
        if (vitals.isDead) {
            effects.clear()
            vitals.maxHealth = baseMaxHealth
            vitals.reset()
            hunger.reset()
        }
        vitals.air = data.getShort("Air", PLAYER_MAX_AIR).toInt().coerceIn(0, PLAYER_MAX_AIR.toInt())
        vitals.fireTicks = data.getShort("Fire", 0).toInt().coerceAtLeast(0)
        log.debug("{} picks up at {}, in {}", player?.displayName, position, gameMode)
    }

    /**
     * Puts back the effects the player had, [saved], for as long as they
     * had left of each, but any Kore doesn't know or that had run out. Health
     * Boost gives them back the hearts it adds, for their health to fill.
     */
    private fun restoreEffects(saved: List<NbtMap>) {
        val known = EFFECT_KINDS.map { it.id }.toSet()
        for (effect in saved) {
            val id = effect.getByte("Id").toInt()
            val ticks = effect.getInt("Duration", 0)
            if (id !in known || (ticks <= 0 && ticks != INFINITE_EFFECT)) continue
            val amplifier = effect.getByte("Amplifier").toInt() and 0xFF
            effects.set(EffectLevel(id, amplifier), ticks, effect.getBoolean("ShowParticles", true), effect.getBoolean("Ambient"))
        }
        effects[Effect.HEALTH_BOOST]?.let { vitals.maxHealth = baseMaxHealth + BOOST_PER_LEVEL * (it.amplifier + 1) }
    }

    /** Shows the client the effects the player had when they were last saved, which it starts out without. */
    private fun showSavedEffects() {
        if (effects.all.isEmpty()) return
        val shown = effects.all.entries.sortedBy { it.key }.map { (effect, on) ->
            MobEffect(entityId, MobEffect.ADD, effect, on.amplifier, on.ticksLeft, on.ambient, particles = on.particles)
        }
        send(*shown.toTypedArray(), visibleEffects())
    }

    /** Shows the client the items the player had when they were last saved, which it starts out without. */
    private fun showSavedItems() {
        val windows = listOf(INVENTORY_WINDOW to inventory.items, OFFHAND_WINDOW to inventory.offhand, ARMOUR_WINDOW to inventory.armour)
        val packets = windows.filter { (_, container) -> container.contents().any { it != null } }
            .map { (window, container) -> InventoryContent(window, container.contents().map { slot -> slot?.let { it.stack to it.id } }) }
        if (packets.isNotEmpty()) send(*packets.toTypedArray())
    }

    /**
     * Saves where the player got to, once their session has ended, and if
     * [announce], tells the log and everyone still in the game that they left.
     */
    fun leave(announce: Boolean = true) {
        val identity = player ?: return
        // One who left at the door was never in.
        joinGate?.abandon()
        joinGate = null
        if (state != State.IN_GAME) return
        events.playerLeaving(this)
        dropForms(if (announce) FormAnswer.PLAYER_QUIT else FormAnswer.SERVER_SHUTDOWN)
        closeWindow(reply = false, why = if (announce) VirtualContainerListener.PLAYER_LEFT else VirtualContainerListener.SERVER_CLOSED)
        leaveVehicle(land = false)
        wake()
        // A player who leaves dead comes back as if they'd respawned.
        if (dead) {
            val (home, feet) = spawnPointElsewhere() ?: (Dimension.OVERWORLD to spawnEyes().let { Vec3(it.x, it.y - PLAYER_EYE_HEIGHT, it.z) })
            game = game.overworld.inside(home) ?: game.overworld
            position = Vec3(feet.x, feet.y + PLAYER_EYE_HEIGHT, feet.z)
            vitals.reset()
            hunger.reset()
        }
        game.players.save(identity.uuid, savedData())
        state = State.CLOSED
        everyone().filter { it.home === home }.forEach { it.scoreHolderWent(this) }
        // One fewer online, the share that must sleep may be fewer too.
        viewers().showSleepers(world)
        events.playerLeft(entityId, identity.displayName, worldName)
        if (!announce) return log.debug("{} left as the server stopped", identity.displayName)
        log.info("{} left the game", identity.displayName)
        tellEveryone(Text(Text.TRANSLATION, LEFT, parameters = listOf(identity.displayName), needsTranslation = true))
    }

    /** Sends [text] to every player in the game. */
    private fun tellEveryone(text: Text) = everyone().filter { it.isInGame }.forEach { it.send(text) }

    /**
     * What the client needs to know about its own player to move it like
     * the game does. Without the flags, the client treats its player as
     * something that doesn't breathe or fall. The attributes give it its
     * health, full hunger (sprinting needs food) and its walking speed.
     */
    private fun playerState(): Array<ServerPacket> = arrayOf(
        SetActorData(
            entityId,
            listOf(
                flagsItem(playerFlags()),
                ShortItem(ActorDataId.AIR_SUPPLY, maxOf(vitals.air, 0).toShort()),
                ShortItem(ActorDataId.AIR_SUPPLY_MAX, PLAYER_MAX_AIR),
                FloatItem(ActorDataId.SCALE, 1f),
                FloatItem(ActorDataId.WIDTH, PLAYER_WIDTH),
                FloatItem(ActorDataId.HEIGHT, playerHeight()),
            ),
        ),
        UpdateAttributes(
            entityId,
            healthAttributes() + listOf(
                Attribute("minecraft:movement", 0f, Float.MAX_VALUE, PLAYER_WALK_SPEED),
            ) + hungerAttributes() + experienceAttributes(),
        ),
        abilities(),
    )

    /**
     * What the player may do: in their game mode, as an operator or not, and
     * with commands, and whether they may fly and are, as a plugin may say,
     * at the speeds they fly.
     */
    private fun abilities(): UpdateAbilities {
        val flight = setOfNotNull(Ability.MAY_FLY.takeIf { mayFly }, Ability.FLYING.takeIf { mayFly && (flying || gameMode == GameMode.SPECTATOR) })
        val abilities = abilitiesFor(gameMode) - Ability.MAY_FLY - Ability.FLYING + flight
        return UpdateAbilities(entityId, permissionLevel, abilities, PLAYER_WALK_SPEED, flySpeed, verticalFlySpeed, permission)
    }

    private fun reject() {
        send(Disconnect(Disconnect.Reason.NOT_AUTHENTICATED))
        state = State.CLOSED
    }

    /**
     * Takes the client to be on the version of the game that speaks
     * [clientProtocol], if Kore speaks it, and turns away clients on any
     * other, telling them whose version is behind.
     */
    private fun acceptsProtocol(clientProtocol: Int): Boolean {
        GameVersion.of(clientProtocol)?.let {
            gameVersion = it
            return true
        }

        log.info("Network {} speaks protocol {}, but Kore speaks {}", networkId, clientProtocol, GameVersion.entries.joinToString { "${it.protocol} (${it.title})" })
        val status = if (clientProtocol < GameVersion.NEWEST.protocol) PlayStatus.Status.LOGIN_FAILED_CLIENT_OLD else PlayStatus.Status.LOGIN_FAILED_SERVER_OLD
        send(PlayStatus(status))
        state = State.CLOSED
        return false
    }

    private fun unexpected(packet: ClientPacket) {
        log.debug("Ignored {} from network {} while {}", packet, networkId, state)
    }

    /** Sends [packets] together in one batch. */
    private fun send(vararg packets: ServerPacket) {
        // A speed the server gives the player, which their moves may add for a while.
        for (packet in packets) {
            if (packet !is SetActorMotion || packet.entityId != entityId) continue
            moveCheck.pushed(packet.motion)
            flightCheck.excused()
        }
        val batch = batches.encode(packets.map { it.encode(gameVersion) })
        packetLog.debug("-> {}: {} ({} bytes)", who, names(packets), batch.size)
        send(batch)
    }

    /** Who the logs call this session: the player once they've logged in, their network until then. */
    private val who get() = player?.displayName ?: "network $networkId"
}

/**
 * Sends each packet, about the block it's paired with, to every one of
 * these players who has that block's chunk: one batch for each chunk, in
 * order.
 */
internal fun Collection<Session>.showAround(packets: List<Pair<BlockPos, ServerPacket>>) {
    for ((chunk, inChunk) in packets.groupBy { (pos, _) -> pos.chunk }) {
        val batch = inChunk.map { (_, packet) -> packet }.toTypedArray()
        forEach { it.show(chunk, *batch) }
    }
}

/**
 * Flies what's been thrown a tick, at the players in the game, and lands
 * what hits something: it bursts where it hit for everyone around to see,
 * a player it hit is hit by it, an ender pearl takes whoever threw it
 * there, and a wind charge blows away what's near.
 */
internal fun Collection<Session>.flyProjectiles(game: GameData) {
    val players = filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }
    val mobs = if (game.world.features.mobs) game.world.mobs.filter { !it.dead } else emptyList()
    // Boats and minecarts are hit too, as anything pickable is on BDS.
    val targets = players.associate { it.entityId to it.hitbox } + mobs.associate { it.id to it.hitBox } + game.world.vehicleBoxes()
    val hits = game.world.tickProjectiles(targets, players.associate { it.entityId to it.position }, game.world.primedTnt.associate { it.id to it.box }, game.world.carriers(), game.random)
    // A trident setting off back to whoever threw it calls out.
    for (trident in game.world.projectiles.filter { it.setOffBack }) showAround(listOf(trident.position.toBlockPos() to LevelSoundEvent(LevelSoundEvent.TRIDENT_RETURN, trident.position, -1)))
    // An arrow in a wooden button's way, flying or stuck, presses it.
    val clicks = mutableListOf<BlockSound>()
    val pressed = game.world.projectiles.toList().mapNotNull { game.world.arrowPresses(it, clicks) }
    if (pressed.isNotEmpty()) showAround(game.world.packetsFor(Changes(emptyMap(), pressed, clicks)))
    // What's thrown or shot at a target makes it give off power, for longer from an arrow or trident.
    for (hit in hits.filterIsInstance<ProjectileHit.Block>()) {
        val pointed = hit.projectile.kind == ProjectileKind.ARROW || hit.projectile.kind == ProjectileKind.TRIDENT
        game.world.hitTarget(hit.pos, Vec3(hit.at.x, hit.at.y + PROJECTILE_SIZE / 2, hit.at.z), pointed)
        // A burning arrow lights a campfire or candle that's out.
        if (hit.projectile.burning && game.world.burningShotLights(hit.pos)) showAround(game.world.packetsFor(Changes(emptyMap(), listOf(hit.pos))))
        // A big dripleaf's leaf tips right over.
        game.world.projectileTilts(hit.pos)?.let { showAround(game.world.packetsFor(Changes(emptyMap(), listOf(hit.pos), listOf(it)))) }
        // A decorated pot shatters and a chorus flower breaks, and a trident snaps pointed dripstone.
        val state = game.world.stateAt(hit.pos) ?: continue
        if (game.world.rules.projectilesCanBreakBlocks && breaksOnHit(state, hit.projectile.kind)) {
            if (state.name == "minecraft:decorated_pot") showAround(listOf(hit.pos to LevelSoundEvent("shatter_pot", hit.pos.centre, -1)))
            val changes = game.world.breakBlock(hit.pos)
            showAround(game.world.packetsFor(changes))
            forEach { it.containerBroke(changes.broken.keys) }
            changes.broken.forEach { (pos, broken) -> game.dropBroken(pos, broken, harvested = true, shattered = pos == hit.pos) }
        }
    }
    for (hit in hits) {
        val projectile = hit.projectile
        val thrower = players.find { it.entityId == projectile.thrower }
        val target = (hit as? ProjectileHit.Entity)?.let { struck -> players.find { it.entityId == struck.entityId } }
        val mob = (hit as? ProjectileHit.Entity)?.let { struck -> mobs.find { it.id == struck.entityId } }
        if (projectile.kind.mobShot) {
            landShot(hit, target, mob, thrower, game)
            continue
        }
        if (mob != null) {
            hitMob(hit, mob, thrower, game)
            continue
        }
        if (hit is ProjectileHit.Entity && shotVehicle(hit, thrower, game)) continue
        if (projectile.kind == ProjectileKind.TRIDENT) {
            landTrident(hit, target, thrower, game)
            continue
        }
        if (projectile.kind == ProjectileKind.ARROW) {
            // An arrow that hurts its target goes, and one that doesn't bounces off. One that hits a block quivers in it.
            if (hit is ProjectileHit.Entity) {
                val archer = mobs.find { it.id == projectile.thrower }?.let { "%entity.${it.kind.entity.removePrefix("minecraft:")}.name" }
                val hurt = target?.shotBy(projectile, thrower, archer) == true
                val piercing = projectile.arrow?.piercing ?: 0
                when {
                    !hurt -> projectile.bounce(hit.entityId)
                    // A piercing arrow goes on through, as many as its Piercing lets it.
                    projectile.pierced.size < piercing -> projectile.pierced += hit.entityId
                    else -> game.world.removeProjectile(projectile.id)
                }
            }
            // A burning arrow that sticks in TNT lights it, put down to the player who shot it.
            if (hit is ProjectileHit.Block && projectile.burning) {
                val shooter = projectile.thrower.takeIf { id -> any { it.entityId == id } }
                if (game.world.burningShotIn(projectile, hit.pos, game.random, shooter) != null) showAround(game.world.packetsFor(Changes(emptyMap(), listOf(hit.pos))))
            }
            val sounds = listOf(LevelSoundEvent(LevelSoundEvent.BOW_HIT, hit.at, -1)) + listOfNotNull(ActorEvent(projectile.id, ActorEvent.ARROW_SHAKE, ARROW_SHAKE_TICKS).takeIf { hit is ProjectileHit.Block && projectile.stuckIn != null })
            showAround(sounds.map { hit.at.toBlockPos() to it })
            continue
        }
        if (projectile.kind.thrownPotion) {
            splashPotion(hit, target, thrower, game)
            continue
        }
        if (projectile.kind == ProjectileKind.FIREWORK) {
            burstFirework(projectile, hit.at, thrower, game)
            continue
        }
        target?.hitBy(projectile, thrower)
        if (projectile.kind == ProjectileKind.WIND_CHARGE) {
            windBurst(hit.at, game)
            continue
        }
        showAround(burst(projectile.kind, hit.at, game).map { hit.at.toBlockPos() to it })
        if (projectile.kind == ProjectileKind.ENDER_PEARL) thrower?.arriveByPearl(hit.at)
        hatch(projectile, hit.at, game)
    }
}

/**
 * What mobs shoot, [hit] landing, as its entity file has it: it reaches
 * the player or mob it hit, as [Session.struckBy] and [shotMob] have it;
 * a ghast's fireball and a wither's skull explode, the fireball setting
 * fires; a blaze's fireball sets alight the block it hit, unless
 * mobGriefing says no; a breeze's wind charge bursts; a shulker's bullet
 * pops; and a bottle o' enchanting breaks into experience. One a player
 * turned back is theirs, [thrower], as a ghast's own fireball that kills
 * it.
 */
private fun Collection<Session>.landShot(hit: ProjectileHit, target: Session?, mob: Mob?, thrower: Session?, game: GameData) {
    val shot = hit.projectile
    val kind = shot.kind
    val world = game.world
    val shooter = world.mobs.find { it.id == shot.thrower }
    val killer = shooter?.let { "%entity.${it.kind.entity.removePrefix("minecraft:")}.name" }
    target?.struckBy(shot, thrower, killer)
    if (mob != null && mob !== shooter) shotMob(shot, mob, thrower, shooter, world.difficulty)
    val at = hit.at
    val middle = Vec3(at.x, at.y + kind.height / 2, at.z)
    val here = middle.toBlockPos()
    when {
        kind == ProjectileKind.FIREBALL || kind.witherSkull ->
            explode(Blast(middle, SHOT_BLAST_POWER, fire = kind == ProjectileKind.FIREBALL, breaks = true, owner = thrower?.entityId), shooter, game)
        kind == ProjectileKind.SMALL_FIREBALL && hit is ProjectileHit.Block && world.rules.mobGriefing -> {
            // It sets fire where it came from, just short of the block it hit.
            val v = shot.velocity
            val length = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).takeIf { it > 1e-6f } ?: 1f
            val before = Vec3(middle.x - v.x / length * FIRE_BACK, middle.y - v.y / length * FIRE_BACK, middle.z - v.z / length * FIRE_BACK).toBlockPos()
            if (world.stateAt(before)?.name == AIR) world.setFire(before, 0, game.random).takeIf { it.isNotEmpty() }?.let { showAround(world.packetsFor(Changes(emptyMap(), it))) }
        }
        kind.windCharge -> windBurst(at, game)
        kind == ProjectileKind.SHULKER_BULLET -> showAround(listOf(here to LevelSoundEvent(BULLET_HIT, middle, -1)))
        kind == ProjectileKind.XP_BOTTLE -> {
            showAround(listOf(here to LevelEvent(LevelEvent.PARTICLES_POTION_SPLASH, middle, XP_SPLASH_COLOUR), here to LevelSoundEvent(LevelSoundEvent.GLASS, middle, -1)))
            world.dropExperience(middle, XP_BOTTLE_LEAST + game.random.nextInt(XP_BOTTLE_SPREAD) + game.random.nextInt(XP_BOTTLE_SPREAD))
        }
    }
}

/**
 * [mob] hit by what a mob, [shooter], shot, [shot], or a player turned
 * back, [thrower]: it hurts it as hard as it hits, a ghast its own
 * fireball turned back by a player to death, and knocks it back,
 * but for llama spit, unless it shrugs it off; a blaze's fireball sets it
 * alight, unless fire can't hurt it, a shulker's bullet lifts it, and a
 * wither's skull withers it. Whoever's to blame is the one it turns on.
 */
private fun Collection<Session>.shotMob(shot: Projectile, mob: Mob, thrower: Session?, shooter: Mob?, difficulty: Difficulty) {
    val kind = shot.kind
    if (kind == ProjectileKind.SMALL_FIREBALL && mob.traits.fireImmune) return
    val news = mutableListOf<MobNews>()
    val flew = shot.velocity
    val fresh = !mob.inGrace
    // A ghast's own fireball, turned back at it by a player, kills it outright.
    val impact = if (kind == ProjectileKind.FIREBALL && mob.kind == MobKind.GHAST && thrower != null) RETURNED_FIREBALL_DAMAGE else kind.impact
    if (impact > 0f) {
        if (!mob.hurt(impact, news, byPlayer = thrower != null, attacker = thrower?.entityId ?: shooter?.id, cause = "projectile")) return showMobNews(news)
        if (fresh && kind != ProjectileKind.LLAMA_SPIT) mob.knockBack(Vec3(mob.position.x - flew.x, mob.position.y, mob.position.z - flew.z))
    }
    when {
        kind == ProjectileKind.SMALL_FIREBALL -> mob.setOnFire(SHOT_FIRE_TICKS)
        kind == ProjectileKind.SHULKER_BULLET -> {
            mob.takeTipped(listOf(PotionEffect(EffectLevel(Effect.LEVITATION), LEVITATION_TICKS)), news)
            // A shulker its bullet reached, its shell open, goes elsewhere, and may leave a clone.
            if (mob.shell != null) mob.bulletStruck = true
        }
        kind.witherSkull -> witherTicks(difficulty)?.let { mob.takeTipped(listOf(PotionEffect(EffectLevel(Effect.WITHER, 1), it)), news) }
    }
    showMobNews(news)
}

/** How long a wither's skull withers whoever it hits, by the world's difficulty, as its `mob_effect` has it: not at all on easy. */
private fun witherTicks(difficulty: Difficulty): Int? = when (difficulty) {
    Difficulty.NORMAL -> WITHER_SKULL_TICKS
    Difficulty.HARD -> WITHER_SKULL_HARD_TICKS
    else -> null
}

/** The crit sparks a struck shulker bullet shows going, as BDS sends them. */
private const val BULLET_CRITS = 15

/** What a ghast's fireball a player turned back does to a ghast it hits: enough to kill it outright, as the game's Return to Sender has it. */
private const val RETURNED_FIREBALL_DAMAGE = 1000f

/** How long a blaze's fireball sets alight whoever it hits, in ticks, and how long a shulker's bullet lifts them. */
private const val SHOT_FIRE_TICKS = 100
private const val LEVITATION_TICKS = 200

/** How long a wither's skull withers whoever it hits, in ticks, on normal and on hard. */
private const val WITHER_SKULL_TICKS = 200
private const val WITHER_SKULL_HARD_TICKS = 800

/** How strong the blast of a ghast's fireball or a wither's skull is. */
private const val SHOT_BLAST_POWER = 1f

/** How far back along its way a blaze's fireball sets fire, from where it hit a block. */
private const val FIRE_BACK = 0.3f

/** The sound of a shulker's bullet hitting something, or breaking as it's hit. */
private const val BULLET_HIT = "bullet.hit"

/** The colour a bottle o' enchanting splashes, and the least experience it gives, which two rolls under this spread add to: 3 to 11. */
private const val XP_SPLASH_COLOUR = 0xFF385DC6.toInt()
private const val XP_BOTTLE_LEAST = 3
private const val XP_BOTTLE_SPREAD = 5

/** An egg that broke at [at] may hatch chicks, of its climate, unless mobs are switched off. */
private fun hatch(egg: Projectile, at: Vec3, game: GameData) {
    val climate = egg.kind.climate ?: return
    if (game.world.features.mobs) game.world.hatchEgg(Vec3(at.x, at.y, at.z), climate, game.random)
}

/**
 * The projectile that made [hit] hitting [mob], thrown or shot by
 * [thrower]: an arrow hurts it by how fast it flew, setting it burning if
 * it burns, and goes, unless it pierces on, and a trident hurts it and
 * falls away, as on a player, each bouncing off if it didn't hurt it. A
 * firework or potion bursts there, as against a block, and anything else
 * thrown knocks it back, as a snowball does, and breaks, an egg perhaps
 * hatching. Everyone around sees and hears it.
 */
private fun Collection<Session>.hitMob(hit: ProjectileHit, mob: Mob, thrower: Session?, game: GameData) {
    val projectile = hit.projectile
    val flew = projectile.velocity
    val from = Vec3(mob.position.x - flew.x, mob.position.y, mob.position.z - flew.z)
    val news = mutableListOf<MobNews>()
    val byPlayer = thrower != null
    when {
        // An enderman goes elsewhere rather than be shot, and the arrow flies on.
        (projectile.kind == ProjectileKind.ARROW || projectile.kind == ProjectileKind.TRIDENT) && mob.traits.teleport?.onProjectileHit == true -> {
            val teleport = mob.traits.teleport ?: return
            for (attempt in 0 until 64) if (mob.randomTeleport(game.world, game.random, teleport, news)) break
        }
        projectile.kind == ProjectileKind.ARROW -> {
            val shot = projectile.arrow ?: return
            val damage = arrowDamage(shot.damage, sqrt(flew.x * flew.x + flew.y * flew.y + flew.z * flew.z), shot.critical)
            val fresh = !mob.inGrace
            if (mob.hurt(damage, news, byPlayer, thrower?.entityId, "projectile")) {
                if (fresh) mob.knockBack(from, shot.punch * PUNCH_PER_LEVEL)
                if (projectile.burning) mob.setOnFire(FLAME_TICKS)
                // A tipped one gives its potion's effects, all or none; a mob's only its first.
                mob.takeTipped(tippedEffects(shot.potion, byMob = game.world.mobs.any { it.id == projectile.thrower }), news)
                if (projectile.pierced.size < shot.piercing) projectile.pierced += mob.id else game.world.removeProjectile(projectile.id)
            } else {
                projectile.bounce(mob.id)
            }
            showAround(listOf(hit.at.toBlockPos() to LevelSoundEvent(LevelSoundEvent.BOW_HIT, hit.at, -1)))
        }
        projectile.kind == ProjectileKind.TRIDENT -> {
            showAround(listOf(hit.at.toBlockPos() to LevelSoundEvent(LevelSoundEvent.TRIDENT_HIT, hit.at, -1)))
            val fresh = !mob.inGrace
            if (mob.hurt(TRIDENT_DAMAGE, news, byPlayer, thrower?.entityId, "projectile")) {
                if (fresh) mob.knockBack(from)
                projectile.fallAway()
            } else {
                projectile.bounce(mob.id)
            }
        }
        projectile.kind.thrownPotion -> splashPotion(hit, null, thrower, game)
        projectile.kind == ProjectileKind.FIREWORK -> burstFirework(projectile, hit.at, thrower, game)
        projectile.kind == ProjectileKind.WIND_CHARGE -> windBurst(hit.at, game)
        else -> {
            // A snowball hurts the blaze family, 3, as its on_hit's impact_damage. Any other it hits, as an egg does,
            // only flinches, flashing as if hurt, and is shoved, as Basalt and BDS have it: it takes nothing, nor turns on whoever threw it.
            val fresh = !mob.inGrace
            val hurts = projectile.kind == ProjectileKind.SNOWBALL && "blaze" in mob.traits.families
            if (hurts) {
                mob.hurt(SNOWBALL_BLAZE_DAMAGE, news, byPlayer, thrower?.entityId ?: projectile.thrower, "projectile")
            } else if (projectile.kind == ProjectileKind.SNOWBALL || projectile.kind.entity == EGG_ENTITY) {
                news += MobNews(mob, doing = MobDoing.HURT)
            }
            if (fresh) mob.knockBack(from)
            showAround(burst(projectile.kind, hit.at, game).map { hit.at.toBlockPos() to it })
            if (projectile.kind == ProjectileKind.ENDER_PEARL) thrower?.arriveByPearl(hit.at)
            hatch(projectile, hit.at, game)
        }
    }
    showMobNews(news)
}

/**
 * The thrown potion that made [hit] bursting, thrown by [thrower], for
 * everyone around to see and hear, in its colour: a splash potion splashes
 * everyone whose box comes within four blocks across and two up and down
 * of it, and whose feet are within four blocks, the more of it the nearer,
 * and all of it on [target], whom it hit. A lingering potion splashes
 * nobody, but leaves a cloud of itself there. Water douses the fire where
 * it hits a block, and on each side.
 */
private fun Collection<Session>.splashPotion(hit: ProjectileHit, target: Session?, thrower: Session?, game: GameData) {
    val projectile = hit.projectile
    val potion = projectile.potion ?: WATER_POTION
    val at = hit.at
    val here = at.toBlockPos()
    showAround(listOf(here to LevelEvent(LevelEvent.PARTICLES_POTION_SPLASH, at, potionColour(potion)), here to LevelSoundEvent(LevelSoundEvent.GLASS, at, -1)))
    if (potion == WATER_POTION && hit is ProjectileHit.Block) game.world.douse(here)?.let { showAround(game.world.packetsFor(it)) }
    if (projectile.kind == ProjectileKind.LINGERING_POTION) {
        game.world.spawnCloud(potion, at, projectile.thrower)
        return
    }
    val reach = Box.around(at).grown(SPLASH_REACH_ACROSS, SPLASH_REACH_UP)
    for (player in filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }) {
        val off = player.feet.distanceTo(at)
        if (off >= SPLASH_REACH || !player.hitbox.overlaps(reach)) continue
        player.splashedBy(potion, if (player === target) 1.0 else 1.0 - off / SPLASH_REACH, thrower)
    }
    // Mobs near take it too, all of it if it hit them.
    if (isPlainPotion(potion)) return
    val news = mutableListOf<org.koremc.world.MobNews>()
    for (mob in game.world.mobs.filter { !it.dead }) {
        val off = mob.position.distanceTo(at)
        val hitIt = hit is ProjectileHit.Entity && hit.entityId == mob.id
        if (!hitIt && off >= SPLASH_REACH) continue
        mob.takePotion(potion, if (hitIt) 1.0 else 1.0 - off / SPLASH_REACH, news)
    }
    showMobNews(news)
}

/**
 * The firework [rocket] bursting at [at], once it's flown its fuse, shot
 * by [shooter]: everyone around sees it burst there into its stars, and
 * hears each, a large ball louder, and a twinkling one twinkle. One with
 * stars hurts everyone within five blocks of it, whose feet or middle it
 * can see, as [fireworkDamage] has it, but nobody in peace, as in Bedrock.
 */
private fun Collection<Session>.burstFirework(rocket: Projectile, at: Vec3, shooter: Session?, game: GameData) {
    val stars = rocket.item?.fireworkStars.orEmpty()
    val here = at.toBlockPos()
    val rocketEntity = ProjectileKind.FIREWORK.entity
    val sounds = stars.flatMap { star ->
        listOfNotNull(
            LevelSoundEvent(if (star.burstsLarge) LevelSoundEvent.LARGE_BLAST else LevelSoundEvent.BLAST, at, -1, entityType = rocketEntity),
            LevelSoundEvent(LevelSoundEvent.TWINKLE, at, -1, entityType = rocketEntity).takeIf { star.twinkles },
        )
    }
    val burst = listOf(MoveActorAbsolute(rocket.id, at, onGround = false, teleport = true, pitch = rocket.pitch, yaw = rocket.yaw), ActorEvent(rocket.id, ActorEvent.FIREWORKS_EXPLODE, 0))
    showAround((burst + sounds).map { here to it })
    if (game.world.difficulty == Difficulty.PEACEFUL) return
    for (player in filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }) {
        val damage = fireworkDamage(stars.size, player.feet.distanceTo(at).toDouble()) ?: continue
        val middle = Vec3(player.feet.x, player.feet.y + player.hitbox.let { (it.max[1] - it.min[1]).toFloat() } / 2, player.feet.z)
        if (!game.world.clearBetween(at, player.feet) && !game.world.clearBetween(at, middle)) continue
        player.caughtInFirework(at, damage, shooter)
    }
}

/**
 * Ticks the clouds lingering potions left, at the players in the game: each
 * one a cloud reaches is reached by it. Run once a tick.
 */
/** Where a mob's eyes are, which its sounds come from. */
internal val Mob.eyes get() = Vec3(position.x, position.y + height * MOB_EYES, position.z)

/** How high up a mob its eyes are, as a share of its height. */
private const val MOB_EYES = 0.85f

/** A sheep's colour, which the client shows of a sheep only. */
internal val Mob.shownColour get() = colour.takeIf { kind == MobKind.SHEEP || traits.colour != null || colour != 0 }

/** The flags of [mob]'s own: a baby's, a sheared sheep's, one in love's, one burning's, and a guardian's. */
internal fun flagsOf(mob: Mob) = setOfNotNull(
    ActorFlag.ELDER.takeIf { mob.kind == MobKind.ELDER_GUARDIAN },
    ActorFlag.MOVING.takeIf { mob.isGuardian && mob.guardianMoving },
    ActorFlag.SPRINTING.takeIf { mob.sprinting },
    ActorFlag.STANDING.takeIf { mob.standing },
    ActorFlag.BABY.takeIf { mob.baby },
    ActorFlag.SHEARED.takeIf { mob.sheared },
    ActorFlag.IN_LOVE.takeIf { mob.inLove > 0 },
    ActorFlag.ON_FIRE.takeIf { mob.fireTicks > 0 },
)

/** [mob] appearing to a client: with its climate variant and voice, for a kind that has them, as their place among its properties. */
internal fun addMob(mob: Mob) = AddMob(
    mob.id, mob.kind.entity, mob.position, mob.velocity, mob.yaw, mob.health, mob.maxHealth, flagsOf(mob), mob.scale, mob.width, mob.height,
    mob.shownColour, mob.shownProperties, mob.shownFloatProperties, mob.variant, mob.markVariant, mob.jumpDuration, mob.shownMarkers,
    movement = mob.movement.takeIf { mob.jumpStrength != null }, jump = mob.jumpStrength, extra = mobExtra(mob), air = mob.traits.breathable.total,
)

/** What's seen of [mob] beyond every mob's: a horse's flags. */
internal fun mobExtra(mob: Mob): List<DataItem> {
    val horse = IntItem(ActorDataId.HORSE_FLAGS, mob.horseFlags).takeIf { mob.kind.entity in HORSE_CLASS }
    // A mount's container: its window's type, and its size, which the client's window puts items in by.
    val container = mob.traits.inventory?.takeIf { it.container == HORSE_CONTAINER }?.let {
        listOf(
            ByteItem(ActorDataId.CONTAINER_TYPE, ContainerType.HORSE.toByte()),
            IntItem(ActorDataId.CONTAINER_SIZE, it.size),
            IntItem(ActorDataId.CONTAINER_STRENGTH_SLOTS, it.perStrength),
        )
    }.orEmpty()
    // A llama's strength, which its chest's size goes by.
    val strength = mob.strength?.let { (value, most) -> listOf(IntItem(ActorDataId.STRENGTH, value), IntItem(ActorDataId.STRENGTH_MAX, most)) }.orEmpty() +
        listOfNotNull(LongItem(ActorDataId.LEASH_HOLDER, mob.shownHolder ?: -1L).takeIf { mob.traits.leashable != null || mob.shownHolder != null })
    val target = LongItem(ActorDataId.TARGET, mob.brain.target ?: 0L).takeIf { mob.traits.attack != null || mob.traits.shooter != null }
    val effects = LongItem(ActorDataId.VISIBLE_MOB_EFFECTS, mob.effects.visible()).takeIf { mob.effects.all.isNotEmpty() || mob.effectsShown }
    // An enderman's block shows in its hands, and a slime squishes and splats as it hops and lands.
    val carried = mob.carriedBlock?.let { IntItem(ActorDataId.CARRY_BLOCK, it) }
    val slime = ByteItem(ActorDataId.SLIME_JUMP, mob.slimeJump.toByte()).takeIf { mob.traits.movement == "jump" }
    // A tropical fish's second colour, which its pattern's drawn in.
    val colour2 = mob.traits.colour2?.let { ByteItem(ActorDataId.COLOR_2, it.toByte()) }
    // A pet's owner, and a goat's horns.
    val owner = mob.owner?.let { LongItem(ActorDataId.OWNER, it) }
    val horns = IntItem(ActorDataId.GOAT_HORN_COUNT, mob.horns).takeIf { mob.kind == MobKind.GOAT }
    // The name it was given, which shows over it as a player looks at it.
    val name = mob.nameTag?.let { StringItem(ActorDataId.NAME, it) }
    // A villager's skin, and a trader's trading: who with, its level and its experience.
    val skin = mob.traits.skinId?.let { IntItem(ActorDataId.SKIN_ID, it) }
    val trading = if (mob.traits.tradeTable != null || mob.trading.offers != null) listOf(
        LongItem(ActorDataId.TRADE_TARGET, mob.trading.player ?: 0L),
        IntItem(ActorDataId.TRADE_TIER, mob.trading.tier),
        IntItem(ActorDataId.MAX_TRADE_TIER, mob.trading.maxTier),
        IntItem(ActorDataId.TRADE_EXPERIENCE, mob.trading.experience),
    ) else emptyList()
    // A ghast's mouth opens as it charges its shot.
    val charge = ByteItem(ActorDataId.CHARGE_AMOUNT, (if (mob.charged) 1 else 0).toByte()).takeIf { mob.kind == MobKind.GHAST }
    // A shulker's shell: how far it's open, the face it holds, and the block it's in.
    val shell = mob.shell?.let {
        listOf(
            IntItem(ActorDataId.SHULKER_PEEK, it.peek),
            ByteItem(ActorDataId.SHULKER_ATTACH_FACE, it.face.toByte()),
            ShortItem(ActorDataId.SHULKER_ATTACHED, (if (it.attached) 1 else 0).toShort()),
            BlockPosItem(ActorDataId.SHULKER_ATTACH_POS, BlockPos(it.attach[0], it.attach[1], it.attach[2])),
        )
    }.orEmpty()
    return listOfNotNull(horse, target, effects, carried, slime, colour2, owner, horns, name, skin, charge, hitBoxesOf(mob)) + container + strength + trading + shell
}

/** [mob]'s custom hit boxes, as the client hits it by them, if its file gives any. */
internal fun hitBoxesOf(mob: Mob): NbtItem? {
    if (mob.traits.hitBoxes.isEmpty()) return null
    val boxes = mob.traits.hitBoxes.map { box ->
        NbtMap.builder()
            .putFloat("MinX", box.min[0]).putFloat("MinY", box.min[1]).putFloat("MinZ", box.min[2])
            .putFloat("MaxX", box.max[0]).putFloat("MaxY", box.max[1]).putFloat("MaxZ", box.max[2])
            .putFloat("PivotX", box.pivot[0]).putFloat("PivotY", box.pivot[1]).putFloat("PivotZ", box.pivot[2])
            .build()
    }
    return NbtItem(ActorDataId.HITBOX, NbtMap.builder().putList("Hitboxes", NbtType.COMPOUND, boxes).build())
}

/** What those around see and hear of [news]: each sound as the mob's kind makes it, from its eyes, and its flinch, fall or hearts. */
private const val MOB_HEALTH = "minecraft:health"

/** What [mob] holds and wears, for those who see it, if anything. */
private fun gearOf(mob: Mob): List<ServerPacket> = if (mob.kind == MobKind.ENDERMAN) emptyList() else listOfNotNull(
    // A witch's potion shows in its hand as it drinks, and the hand empties after.
    (mob.shownHand ?: mob.mainhand)?.let { ShowEquipment(mob.id, it, 0) } ?: ShowEquipment(mob.id, null, 0).takeIf { mob.gearChanged },
    // What a piglin admires shows in its other hand.
    mob.offhand?.let { ShowEquipment(mob.id, it, 1, OFFHAND_WINDOW) } ?: ShowEquipment(mob.id, null, 1, OFFHAND_WINDOW).takeIf { mob.gearChanged && mob.hands != null },
    ShowArmour(mob.id, mob.worn.toList(), mob.bodyArmour).takeIf { mob.worn.any { it != null } },
)

/** The actor events for a wolf shaking itself dry, and for its shake cut short. */
private const val SHAKE_WETNESS_EVENT = 8
private const val SHAKE_STOP_EVENT = 79

/** The actor event for a squid's ink cloud, which the client draws. */
private const val SQUID_INK_EVENT = 15

/**
 * What guardians did to those about them: a still one's spikes hurt
 * whoever hit it close up, 2 as thorns, and an elder's curse reaches the
 * players within 50 blocks; and the effects mobs' `mob_effect` gave, as a
 * pufferfish's poison.
 */
private fun Collection<Session>.guardianNews(news: List<MobNews>) {
    for (told in news) {
        told.spiked?.let { by ->
            val player = find { it.entityId == by && it.isInGame }
            if (player != null) player.hurt(GUARDIAN_SPIKES, DamageCause.THORNS)
            else firstOrNull { it.isInGame }?.spikeMob(by, told.mob)
        }
        if (told.curse) {
            val at = told.mob.position
            filter { it.isInGame && it.feet.distanceTo(at) < ELDER_CURSE_REACH }.forEach { it.cursedByElder() }
        }
        told.aura?.let { (player, aura) ->
            val kind = EFFECT_KINDS.find { it.name == aura.effect } ?: return@let
            find { it.entityId == player && it.isInGame && !it.dead }?.giveEffect(EffectLevel(kind.id), aura.ticks, ambient = aura.ambient)
        }
        told.regenerates?.let { (player, ticks) -> find { it.entityId == player && it.isInGame && !it.dead }?.combatRegenerated(ticks) }
    }
}

internal fun Collection<Session>.showMobNews(news: List<MobNews>) {
    if (news.isEmpty()) return
    guardianNews(news)
    showAround(
        news.flatMap { told ->
            val mob = told.mob
            val at = mob.position.toBlockPos()
            listOfNotNull(
                told.sound?.let { at to LevelSoundEvent(it, mob.eyes, -1, mob.kind.entity, mob.baby, mob.id) },
                told.blockSound?.let { (pos, sound, data) -> pos to LevelSoundEvent(sound, pos.centre, data) },
                told.doing?.let {
                    val event = when (it) {
                        MobDoing.HURT -> ActorEvent.HURT
                        MobDoing.DIED -> ActorEvent.DEATH
                        MobDoing.HEARTS -> ActorEvent.LOVE_HEARTS
                        MobDoing.EAT_GRASS -> ActorEvent.EAT_GRASS
                        MobDoing.TAME_FAILED -> ActorEvent.TAME_FAIL
                        MobDoing.TAMED -> ActorEvent.TAME_SUCCESS
                        MobDoing.SWING -> ActorEvent.SWING
                        MobDoing.DRINK -> ActorEvent.DRINK_POTION
                        MobDoing.DRINK_MILK -> ActorEvent.DRINK_MILK
                        MobDoing.MERGE -> ActorEvent.SILVERFISH_MERGE
                        MobDoing.SQUID_INK -> SQUID_INK_EVENT
                        MobDoing.SHAKE -> SHAKE_WETNESS_EVENT
                        MobDoing.SHAKE_STOP -> SHAKE_STOP_EVENT
                    }
                    at to ActorEvent(mob.id, event, 0)
                },
                // Its health shown at none, the client sees it dead, and once it's gone it goes up in a puff of smoke.
                (at to UpdateAttributes(mob.id, listOf(Attribute(MOB_HEALTH, 0f, mob.maxHealth, 0f, mob.maxHealth)))).takeIf { told.doing == MobDoing.DIED },
                // A block a silverfish broke out of goes up in dust.
                told.broke?.let { (pos, state) -> pos to LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos.centre, state.networkId) },
                told.particle?.let { at to SpawnParticleEffect(it, mob.position) },
                told.chew?.let { at to ActorEvent(mob.id, ActorEvent.EATING_ITEM, it) },
                told.event?.let { (event, where, data) -> at to LevelEvent(event, where, data) },
                told.actorEvent?.let { at to ActorEvent(mob.id, it, 0) },
            ) + told.teleportedFrom?.let { from ->
                // An enderman's teleport is heard where it left and where it landed.
                listOf(from.toBlockPos() to LevelEvent(ENDERMAN_TELEPORT_EVENT, from, 0), at to LevelEvent(ENDERMAN_TELEPORT_EVENT, mob.position, 0))
            }.orEmpty()
        },
    )
}

/**
 * Runs the world's mobs a tick, for everyone around to see and hear,
 * unless mobs are switched off, and lets animals appear near players by
 * themselves, if the game rule says so.
 */
internal fun Collection<Session>.tickMobs(game: GameData) {
    val world = game.world
    if (!world.features.mobs) return
    val news = world.tickMobs(game.items, game.random, filter { it.isInGame && !it.dead }.map { it.seenByMobs() })
    showMobNews(news)
    for (blown in news) blown.blast?.let { explode(it, blown.mob, game) }
    // A sprung skeleton trap calls lightning down where it stood.
    for (called in news) called.bolt?.let { at ->
        val changed = mutableListOf<BlockPos>()
        val events = mutableListOf<WorldEvent>()
        val bolt = world.strike(at.toBlockPos(), changed, events, game.random)
        showAround(world.packetsFor(Changes(emptyMap(), changed.distinct(), events = events)))
        forEach { it.struckNear(bolt.position) }
        showMobNews(world.strikeMobs(bolt.position))
    }
    // An item a mob took goes to it, for everyone who sees it.
    val taken = news.mapNotNull { told -> told.took?.let { told.mob.position.toBlockPos() to TakeItemActor(it, told.mob.id) } }
    if (taken.isNotEmpty()) showAround(taken)
    val struck = mutableListOf<MobNews>()
    for (hit in news) {
        val target = hit.hit ?: continue
        if (hit.mob.dead) continue
        val player = find { it.entityId == target }
        val ram = hit.ram
        val speared = hit.speared
        when {
            speared != null && player != null -> player.spearedByMob(hit.mob, speared)
            speared != null -> world.mobWith(target)?.let { world.mobSpearsMob(hit.mob, it, speared, struck) }
            ram != null && player != null -> player.rammedBy(hit.mob, ram, game.random)
            ram != null -> world.mobWith(target)?.let { world.ramMob(hit.mob, it, ram, game.random, struck) }
            player != null -> {
                player.hitByMob(hit.mob, game.random)
                // A guardian's beam's magic damage comes on top, whatever grace the hit started.
                hit.magic?.let { player.hurtPastGrace(it, DamageCause.MAGIC) }
            }
            else -> world.mobWith(target)?.let { victim ->
                world.mobHitsMob(hit.mob, victim, game.random, struck)
                hit.magic?.let { magic ->
                    victim.endGrace()
                    victim.hurt(magic, struck, attacker = hit.mob.id, cause = "magic")
                }
            }
        }
    }
    showMobNews(struck)
    val eaten = news.mapNotNull { it.changed } + world.hiveChanges
    world.hiveChanges.clear()
    if (eaten.isNotEmpty()) showAround(world.packetsFor(Changes(emptyMap(), eaten.distinct())))
    // The hives' hum, and bees going in and out.
    if (world.hiveSounds.isNotEmpty()) showAround(world.hiveSounds.map { (sound, at) -> at.toBlockPos() to PlaySound(sound, at, 1f, 1f) })
    world.hiveSounds.clear()
    if (world.rules.doMobSpawning) {
        val awake = filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }
        val feet = awake.map { it.feet }
        world.spawnAnimals(feet, game.random)
        // Phantoms come over those who haven't rested in three days.
        val insomniacs = awake.filter { it.sinceRest > INSOMNIA_TICKS }.map { it.position to it.sinceRest }
        world.spawnMonsters(feet, game.random, insomniacs)
        world.tickWanderingTrader(feet, game.random)
    }
}

/**
 * What's thrown or shot hitting a boat or minecart, as BDS's
 * ProjectileComponent hits anything pickable: it takes the hit's damage, an
 * arrow's as it would hurt a mob, a trident's whole and a snowball's none,
 * and breaks once it's taken enough, or at once from a player in creative,
 * who gets nothing back. A burning arrow sets off a TNT cart at once,
 * while TNT goes off. An arrow that hits one goes, and a trident falls
 * away; anything else lands as it would on anyone. Returns whether the hit
 * was on a boat or minecart and is over.
 */
private fun Collection<Session>.shotVehicle(hit: ProjectileHit.Entity, thrower: Session?, game: GameData): Boolean {
    val world = game.world
    val projectile = hit.projectile
    // Anything shot breaks an armour stand into its item and what it had on, as BDS's does.
    world.standWith(hit.entityId)?.let { stand ->
        val how = world.hitStand(stand, projectile = true, creative = false, world.gameTime, game.items, game.random)
        showAround(standHit(stand, how, hitFirst = false))
        when (projectile.kind) {
            ProjectileKind.ARROW -> world.removeProjectile(projectile.id)
            ProjectileKind.TRIDENT -> projectile.fallAway()
            else -> return false
        }
        return true
    }
    val boat = world.boatWith(hit.entityId)
    val cart = world.cartWith(hit.entityId)
    if (boat == null && cart == null) return false
    val flew = projectile.velocity
    if (cart != null && projectile.burning && cart.kind == CartKind.TNT && world.rules.tntExplodes) {
        val news = mutableListOf<CartNews>()
        world.primeCart(cart, 0, news)
        showCartNews(news, game)
        world.removeProjectile(projectile.id)
        return true
    }
    val damage = when (projectile.kind) {
        ProjectileKind.ARROW -> projectile.arrow?.let { arrowDamage(it.damage, sqrt(flew.x * flew.x + flew.y * flew.y + flew.z * flew.z), it.critical) } ?: 0f
        ProjectileKind.TRIDENT -> TRIDENT_DAMAGE
        else -> projectile.kind.impact
    }
    val creative = thrower?.gameMode == GameMode.CREATIVE
    if (boat != null && (boat.hurt(damage) || creative)) landRiders(world.breakBoat(boat, drops = !creative, game.items))
    if (cart != null && (cart.hurt(damage) || creative)) landRiders(world.breakCart(cart, drops = !creative, game.items))
    when (projectile.kind) {
        ProjectileKind.ARROW -> {
            world.removeProjectile(projectile.id)
            showAround(listOf(hit.at.toBlockPos() to LevelSoundEvent(LevelSoundEvent.BOW_HIT, hit.at, -1)))
        }
        ProjectileKind.TRIDENT -> {
            projectile.fallAway()
            showAround(listOf(hit.at.toBlockPos() to LevelSoundEvent(LevelSoundEvent.TRIDENT_HIT, hit.at, -1)))
        }
        else -> return false
    }
    return true
}

/** The sound event a fishing hook's bobber splashes with, which the client plays as its own. */
private const val HOOK_SPLASH = "splash"

/** A fishing hook's flags: invisible its first tick, then showing its name, and moving while it is; gravity and collision unless it hangs on something. */
private fun hookFlags(hook: FishingHook) = LongItem(
    ActorDataId.FLAGS,
    flagsItem(
        setOfNotNull(
            ActorFlag.INVISIBLE.takeIf { !hook.shown },
            ActorFlag.SHOW_NAME.takeIf { hook.shown },
            ActorFlag.HAS_GRAVITY.takeIf { hook.gravity },
            ActorFlag.HAS_COLLISION.takeIf { hook.gravity },
        ),
    ).value,
)

/** A fishing hook's actor data, as BDS adds one: its flags, its angler, so the line is drawn, what it hooked, and its box. */
private fun hookData(hook: FishingHook): List<DataItem> = listOf(
    hookFlags(hook),
    LongItem(ActorDataId.OWNER, hook.owner),
    LongItem(ActorDataId.TARGET, hook.target ?: 0L),
    FloatItem(ActorDataId.WIDTH, 0.5f),
    FloatItem(ActorDataId.HEIGHT, 0.5f),
    FloatItem(ActorDataId.SCALE, 1f),
)

/** Runs the world's fishing hooks a tick, and what they hook flinches and is pushed away. */
internal fun Collection<Session>.tickHooks(game: GameData) {
    val world = game.world
    if (world.hooks.isEmpty()) return
    world.tickHooks(filter { it.isInGame }.map { it.angler() }, game.random)
    for (hook in world.hooks) for (news in hook.news) {
        // A bite splashes, the bobber's own splash.
        if (news == HookNews.Bite) showAround(listOf(hook.at.toBlockPos() to LevelSoundEvent(HOOK_SPLASH, hook.at, -1, entityType = FISHING_HOOK, entityId = hook.id)))
        if (news !is HookNews.Hooked) continue
        if (news.player) {
            find { it.entityId == news.target }?.hookedFrom(news.from)
            continue
        }
        // A shulker's closed shell shrugs it off, as it does anything shot at it.
        val mob = world.mobWith(news.target)?.takeUnless { it.shellClosed } ?: continue
        mob.knockBack(news.from)
        showAround(listOf(mob.position.toBlockPos() to ActorEvent(mob.id, ActorEvent.HURT, 0)))
    }
}

/** The level events of an armour stand broken, hit, landing hard and put down, its break particles, and the sound of dressing one. */
private const val STAND_BROKEN = 1060
private const val STAND_HIT = 1061
private const val STAND_FELL = 1062
private const val STAND_PLACED = 1063
private const val STAND_PARTICLES = 2017
private const val STAND_DRESSED = "mob.armor_stand.place"

/** An armour stand's flags: it falls and collides, and burns when it does. */
private fun standFlags(stand: ArmorStand) =
    LongItem(ActorDataId.FLAGS, flagsItem(setOfNotNull(ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.ON_FIRE.takeIf { stand.burning })).value)

/** An armour stand's actor data, as BDS sends it: its flags, size, pose and name. */
private fun standData(stand: ArmorStand): List<DataItem> = listOfNotNull(
    standFlags(stand),
    FloatItem(ActorDataId.WIDTH, 2 * org.koremc.world.STAND_HALF_WIDTH),
    FloatItem(ActorDataId.HEIGHT, STAND_HEIGHT),
    FloatItem(ActorDataId.SCALE, 1f),
    IntItem(ActorDataId.ARMOR_STAND_POSE, stand.pose),
    stand.nameTag?.let { StringItem(ActorDataId.NAME, it) },
)

/** What an armour stand wears and holds, as those who see it are shown. */
private fun standGear(stand: ArmorStand): List<ServerPacket> = listOf(
    ShowArmour(stand.id, stand.armour.toList()),
    ShowEquipment(stand.id, stand.mainhand, 0),
    ShowEquipment(stand.id, stand.offhand, 0, OFFHAND_WINDOW),
)

/** An armour stand coming apart, as BDS shows it: its bits flying, and the sound of it. */
private fun standDown(stand: ArmorStand): List<Pair<BlockPos, ServerPacket>> {
    val here = stand.at.toBlockPos()
    return listOf(here to LevelEvent(STAND_PARTICLES, stand.at, STAND_HEIGHT.toInt()), here to LevelEvent(STAND_BROKEN, stand.at, 0))
}

/** What those around see of a hit on [stand]: the knock of it, if [hitFirst], then it wobbling or coming apart. */
private fun standHit(stand: ArmorStand, how: StandHit, hitFirst: Boolean): List<Pair<BlockPos, ServerPacket>> {
    val here = stand.at.toBlockPos()
    val knock = listOf(here to LevelEvent(STAND_HIT, stand.at, 0)).takeIf { hitFirst }.orEmpty()
    return knock + if (how == StandHit.BROKEN) standDown(stand) else emptyList()
}

/** Runs the world's armour stands a tick: they fall, wobble, burn and pose, and those around see one land hard. One that burns up BDS takes away without a sound. */
internal fun Collection<Session>.tickStands(game: GameData) {
    val news = game.world.tickStands(game.random)
    showAround(news.filter { it.second == StandNews.LANDED_HARD }.map { (stand, _) -> stand.at.toBlockPos() to LevelEvent(STAND_FELL, stand.at, 0) })
}

/** Lit TNT's actor data, as BDS sends it: lit, its fuse, and its size. */
private fun tntData(lit: org.koremc.world.PrimedTnt): List<DataItem> = listOf(
    LongItem(ActorDataId.FLAGS, flagsItem(setOf(ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.IGNITED)).value),
    IntItem(ActorDataId.FUSE_TIME, lit.fuse),
    FloatItem(ActorDataId.WIDTH, 2 * TNT_HALF_SIZE),
    FloatItem(ActorDataId.HEIGHT, 2 * TNT_HALF_SIZE),
    FloatItem(ActorDataId.SCALE, 1f),
)

/** Runs the world's lit TNT a tick, its fuses hissing where it was lit, and what burns down goes off. */
internal fun Collection<Session>.tickTnt(game: GameData) {
    val world = game.world
    val hisses = world.fuseHisses.toList()
    world.fuseHisses.clear()
    if (hisses.isNotEmpty()) showAround(hisses.map { it.toBlockPos() to LevelEvent(FUSE_HISS, it, 0) })
    for (blast in world.tickTnt()) explode(blast, null, game)
}

/** A TNT cart's prime, as an actor event, and the hiss of its fuse, as a level event. */
private const val CART_PRIMED = 31
private const val FUSE_HISS = 1005

/**
 * Runs the world's carts a tick: they move on and off their rails, take on
 * the mobs they touch, press detector rails and are set off by activator
 * rails, and a lit TNT cart burns down and goes off.
 */
internal fun Collection<Session>.tickCarts(game: GameData) {
    val changed = mutableListOf<BlockPos>()
    val news = game.world.tickCarts(filter { it.isInGame && !it.dead }.map { it.seenByMobs() }, game.recipes, game.fuel, changed)
    if (changed.isNotEmpty()) showAround(game.world.packetsFor(Changes(emptyMap(), changed)))
    showCartNews(news, game)
}

/** What happened to the carts, for everyone around: mobs getting in, TNT carts lit, and those going off. */
internal fun Collection<Session>.showCartNews(news: List<CartNews>, game: GameData) {
    for (item in news) {
        val at = item.cart.at
        when (item.sound) {
            "mount" -> showAround(listOf(at.toBlockPos() to LevelSoundEvent("mount", at, -1, item.cart.kind.identifier, false, item.cart.id)))
            "fuse" -> showAround(listOf(at.toBlockPos() to LevelEvent(FUSE_HISS, at, 0)))
        }
        item.blast?.let { explode(it, null, game) }
    }
}

/** Puts the players a broken cart let off where they land. */
internal fun Collection<Session>.landRiders(off: Map<Long, FloatArray>) {
    for ((id, at) in off) find { it.entityId == id }?.landOff(at)
}

/** A cart's container type, as its actor data names it: a chest cart's and a hopper cart's. */
private const val CHEST_CART_CONTAINER = 10
private const val HOPPER_CART_CONTAINER = 11

/** Where in a cart its shown block sits, with none in it. */
private const val CART_DISPLAY_OFFSET = 6

/**
 * The actor data a cart is shown with, as a probe client got BDS's: its
 * flags, size, hurt, the display block air at offset 6, its container's
 * kind and size, and a lit TNT cart's fuse.
 */
private fun cartData(cart: Minecart, world: FlatWorld): List<DataItem> = listOfNotNull(
    cartFlags(cart),
    FloatItem(ActorDataId.WIDTH, 2 * CART_HALF_WIDTH),
    FloatItem(ActorDataId.HEIGHT, CART_HEIGHT),
    FloatItem(ActorDataId.SCALE, 1f),
    IntItem(ActorDataId.STRUCTURAL_INTEGRITY, cart.integrity),
    IntItem(ActorDataId.HURT_TIME, cart.hurtTime),
    IntItem(ActorDataId.HURT_DIRECTION, cart.hurtSide),
    IntItem(ActorDataId.DISPLAY_BLOCK, world.blocks.defaultOf("minecraft:air")?.networkId ?: 0),
    IntItem(ActorDataId.DISPLAY_OFFSET, CART_DISPLAY_OFFSET),
    ByteItem(ActorDataId.CUSTOM_DISPLAY, 0),
    ByteItem(ActorDataId.CONTAINER_TYPE, (when (cart.kind) { CartKind.CHEST -> CHEST_CART_CONTAINER; CartKind.HOPPER -> HOPPER_CART_CONTAINER; else -> 0 }).toByte()),
    IntItem(ActorDataId.CONTAINER_SIZE, cart.kind.slots),
    if (cart.lit) IntItem(ActorDataId.FUSE_TIME, cart.fuse) else null,
    cart.nameTag?.let { StringItem(ActorDataId.NAME, it) },
)

private fun cartFlags(cart: Minecart) = LongItem(
    ActorDataId.FLAGS,
    flagsItem(setOfNotNull(ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION, ActorFlag.IGNITED.takeIf { cart.lit })).value or (1L shl STACKABLE_FLAG),
)

/** How a hit cart shakes and how much more it takes, and a lit one's flags and fuse. */
private fun cartHurtData(cart: Minecart): List<DataItem> = listOfNotNull(
    IntItem(ActorDataId.HURT_TIME, cart.hurtTime),
    IntItem(ActorDataId.HURT_DIRECTION, cart.hurtSide),
    IntItem(ActorDataId.STRUCTURAL_INTEGRITY, cart.integrity),
    if (cart.lit) cartFlags(cart) else null,
    if (cart.lit) IntItem(ActorDataId.FUSE_TIME, cart.fuse) else null,
)

/** Every player's spear charge, as the game's DealKineticDamageSystem runs each tick. */
internal fun Collection<Session>.tickCharges() {
    for (session in this) if (session.isInGame) session.chargeTick(this)
}

/** Runs the world's boats a tick: those no one steers float and take on the mobs they touch, which everyone around hears get in. */

internal fun Collection<Session>.tickBoats(game: GameData) {
    val news = game.world.tickBoats(filter { it.isInGame && !it.dead }.map { it.seenByMobs() }, game.random)
    if (news.isNotEmpty()) showAround(news.map { it.boat.at.toBlockPos() to LevelSoundEvent(it.sound, it.boat.at, -1, it.boat.identifier, false, it.boat.id) })
}

/** The level events of a painting hung and taken down, and its break particles. */
private const val PAINTING_PLACED = 1040
private const val PAINTING_BROKEN = 1041
private const val PAINTING_PARTICLES = 2021

/** A painting coming down, as BDS shows it: its sound, and oak planks' bits flying. */
private fun paintingDown(painting: Painting, world: FlatWorld): List<Pair<BlockPos, ServerPacket>> {
    val here = painting.at.toBlockPos()
    return listOfNotNull(
        here to LevelEvent(PAINTING_BROKEN, painting.at, 0),
        world.blocks.defaultOf("minecraft:oak_planks")?.let { here to LevelEvent(PAINTING_PARTICLES, painting.at, it.networkId) },
    )
}

/** The flag a boat stacks by, and the one, in the second flags, that has the client stand players on it, as BDS sets for both kinds. */
private const val STACKABLE_FLAG = 37
private const val COLLIDABLE_FLAG = 121

/** The chest boat's container type, as its actor data names it. */
private const val CHEST_BOAT_CONTAINER = 34

/**
 * The actor data a boat is shown with, as BDS sends it: its wood, its
 * size, how it floats, so the client floats it, a chest boat's container,
 * and the collidable flag, without which players fall through it.
 */
private fun boatData(boat: Boat): List<DataItem> = listOfNotNull(
    LongItem(ActorDataId.FLAGS, flagsItem(setOf(ActorFlag.HAS_GRAVITY, ActorFlag.HAS_COLLISION)).value or (1L shl STACKABLE_FLAG)),
    LongItem(ActorDataId.FLAGS_2, 1L shl (COLLIDABLE_FLAG - Long.SIZE_BITS)),
    IntItem(ActorDataId.VARIANT, boat.wood),
    FloatItem(ActorDataId.WIDTH, 2 * BOAT_HALF_WIDTH),
    FloatItem(ActorDataId.HEIGHT, BOAT_HEIGHT),
    FloatItem(ActorDataId.SCALE, 1f),
    IntItem(ActorDataId.STRUCTURAL_INTEGRITY, boat.integrity),
    StringItem(ActorDataId.BUOYANCY_DATA, BOAT_BUOYANCY),
    if (boat.chest) ByteItem(ActorDataId.CONTAINER_TYPE, CHEST_BOAT_CONTAINER.toByte()) else null,
    if (boat.chest) IntItem(ActorDataId.CONTAINER_SIZE, CHEST_BOAT_SLOTS) else null,
    boat.nameTag?.let { StringItem(ActorDataId.NAME, it) },
)

/** How a hit boat shakes, and how much more it takes. */
private fun hurtData(boat: Boat): List<DataItem> = listOf(
    IntItem(ActorDataId.HURT_TIME, boat.hurtTime),
    IntItem(ActorDataId.HURT_DIRECTION, boat.hurtSide),
    IntItem(ActorDataId.STRUCTURAL_INTEGRITY, boat.integrity),
)

internal fun Collection<Session>.tickClouds(game: GameData) {
    val players = filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }
    for (touch in game.world.tickEffectClouds(players.associate { it.entityId to it.hitbox })) {
        players.find { it.entityId == touch.entityId }?.cloudedBy(touch.cloud.potion, players.find { it.entityId == touch.cloud.owner })
    }
}

/**
 * [blast] going off, set off by [by], as the game's explosions do: the
 * blocks its rays reach break, unless mobGriefing says no, each dropping
 * one time in its power, and a blast that sets fires sets some where
 * blocks went; the players and mobs near are hurt and thrown; and
 * everyone around hears and sees it.
 */
internal fun Collection<Session>.explode(blast: Blast, by: Mob?, game: GameData) {
    val world = game.world
    val here = blast.at.toBlockPos()
    showAround(listOf(here to LevelSoundEvent("explode", blast.at, -1), here to LevelEvent(EXPLOSION_PARTICLES, blast.at, blast.power.toInt())))
    // Lit TNT's blast is put down to the player who lit it, if they're still here.
    val owner = blast.owner?.let { id -> firstOrNull { it.entityId == id } }
    filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }.forEach { it.blownUpBy(blast, by, owner.takeIf { o -> o !== it }) }
    val news = mutableListOf<MobNews>()
    for (mob in world.mobs.filter { !it.dead && it !== by }) {
        // Only what's within its reach, before the rays to it, which are long and many for what's far off.
        if (!reaches(blast.power, blast.at.distanceTo(mob.position))) continue
        val seen = world.exposure(blast.at, mob.box)
        val (damage, impact) = explosionImpact(blast.power, blast.at.distanceTo(mob.position), seen) ?: continue
        mob.hurt(damage, news, byPlayer = by == null && owner != null, attacker = by?.id ?: owner?.entityId, cause = "entity_explosion")
        val push = awayFrom(mob.eyes, blast.at, impact)
        mob.knockedTo(Vec3(mob.mover.velocity[0] + push.x, mob.mover.velocity[1] + push.y, mob.mover.velocity[2] + push.z))
    }
    showMobNews(news)
    // It pushes and hurts the carts near it, lighting a TNT cart with a short fuse.
    val cartNews = mutableListOf<CartNews>()
    for (cart in world.carts.toList()) {
        if (!reaches(blast.power, blast.at.distanceTo(cart.at))) continue
        val seen = world.exposure(blast.at, Box(doubleArrayOf((cart.position[0] - CART_HALF_WIDTH).toDouble(), (cart.position[1] - 0.35).toDouble(), (cart.position[2] - CART_HALF_WIDTH).toDouble()), doubleArrayOf((cart.position[0] + CART_HALF_WIDTH).toDouble(), (cart.position[1] - 0.35 + CART_HEIGHT).toDouble(), (cart.position[2] + CART_HALF_WIDTH).toDouble())))
        val (damage, impact) = explosionImpact(blast.power, blast.at.distanceTo(cart.at), seen) ?: continue
        val off = world.blastCart(cart, damage, awayFrom(cart.at, blast.at, impact), game.items, game.random, cartNews)
        landRiders(off)
    }
    showCartNews(cartNews, game)
    // It throws lit TNT near it.
    for (lit in world.primedTnt) {
        if (!reaches(blast.power, blast.at.distanceTo(lit.shown))) continue
        val (_, impact) = explosionImpact(blast.power, blast.at.distanceTo(lit.shown), world.exposure(blast.at, lit.box)) ?: continue
        val push = awayFrom(lit.shown, blast.at, impact)
        lit.velocity[0] += push.x
        lit.velocity[1] += push.y
        lit.velocity[2] += push.z
    }
    // It takes down the paintings near it.
    showAround(world.blastPaintings(blast.at, blast.power, game.items).flatMap { paintingDown(it, world) })
    // It blows apart the armour stands near it, which BDS takes away without a sound.
    world.blastStands(blast.at, blast.power, game.random)
    if (!blast.breaks || (!blast.tnt && !blast.byBlock && !world.rules.mobGriefing)) return
    val broken = linkedMapOf<BlockPos, BrokenBlock>()
    val reshaped = mutableListOf<BlockPos>()
    for (pos in world.explosionBlocks(blast.at, blast.power, { game.mining[it]?.resistance ?: 0.0 }, game.random)) {
        if (game.mining[world.stateAt(pos)?.name]?.unbreakable == true) continue
        // TNT the blast takes lights with a short fuse, dropping nothing, which sets off chains.
        val tnt = world.stateAt(pos)?.name == TNT
        val changes = world.breakBlock(pos)
        if (tnt) {
            reshaped += changes.broken.keys
            world.tntExploded(pos, game.random, blast.owner)
        } else {
            broken += changes.broken
        }
        reshaped += changes.reshaped
    }
    // A blast that sets fires sets one in a third of the places it emptied that fire can burn, as BDS's do.
    if (blast.fire) {
        for (pos in broken.keys.toList()) if (world.stateAt(pos)?.name == AIR && game.random.nextInt(EXPLOSION_FIRE_ODDS) == 0) reshaped += world.setFire(pos, 0, game.random)
    }
    if (broken.isEmpty() && reshaped.isEmpty()) return
    showAround(world.packetsFor(Changes(emptyMap(), (broken.keys + reshaped).distinct())))
    forEach { it.containerBroke(broken.keys) }
    // TNT's blast drops all it breaks unless tntExplosionDropDecay is on; other blasts drop one in their power.
    val all = blast.tnt && !world.rules.tntExplosionDropDecay
    broken.forEach { (pos, block) -> game.dropBroken(pos, block, harvested = all || game.random.nextFloat() < 1f / blast.power) }
}

/** How near a player must be to hit or use a leash knot. */
private const val KNOT_REACH = 6f

/** How long after taking leads off a knot a fence click doesn't tie them back, in ticks. */
private const val RETIE_WAIT = 10

/** How long after a use its file gives a mob, as a saddle, another doesn't get on it, in ticks: the client sends uses again while the button's held. */
private const val MOUNT_AFTER_USE = 10

/** One in this many places a blast that sets fires empties catches fire. */
private const val EXPLOSION_FIRE_ODDS = 3

/** The explosion's burst of smoke, as the game shows it. */
private const val EXPLOSION_PARTICLES = 2025

/**
 * A wind charge bursting at [at], for everyone around to see and hear: the
 * players and items near it are blown away from it, and the doors,
 * trapdoors, fence gates, buttons and levers it reaches are toggled, and
 * candles put out, as everyone with their chunk sees and hears.
 */
private fun Collection<Session>.windBurst(at: Vec3, game: GameData) {
    val world = game.world
    val here = at.toBlockPos()
    showAround(listOf(here to LevelEvent(LevelEvent.PARTICLES_WIND_EXPLOSION, at, 0), here to LevelSoundEvent(LevelSoundEvent.WIND_CHARGE_BURST, at, -1)))
    filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }.forEach { it.blownFrom(at) }
    for (item in world.items) {
        val eyes = Vec3(item.position.x, item.position.y + ITEM_EYE_HEIGHT, item.position.z)
        world.windBurstPush(at, item.position, eyes, Box.around(item.position))?.let(item::push)
    }
    val toggled = HashSet<BlockPos>()
    val packets = mutableListOf<Pair<BlockPos, ServerPacket>>()
    for (pos in world.reachedByWindBurst(at)) {
        if (pos in toggled) continue
        val used = world.blowOn(pos) ?: continue
        toggled += used.changed
        packets += used.changed.map { it to UpdateBlock(it, world.blockAt(it)) }
        used.sound?.let { packets += pos to LevelSoundEvent(it, pos.centre, used.soundData) }
    }
    showAround(packets)
}

/**
 * Lands the trident that made [hit] on [target], thrown by [thrower]: one
 * that hurts them falls away, calling lightning down on them with
 * Channeling, if they're out in the rain in a thunderstorm, and one that
 * doesn't bounces off. Everyone around hears it hit, or hit the ground.
 */
private fun Collection<Session>.landTrident(hit: ProjectileHit, target: Session?, thrower: Session?, game: GameData) {
    val trident = hit.projectile
    val sound = if (hit is ProjectileHit.Entity) LevelSoundEvent.TRIDENT_HIT else LevelSoundEvent.TRIDENT_HIT_GROUND
    showAround(listOf(hit.at.toBlockPos() to LevelSoundEvent(sound, hit.at, -1)))
    if (hit !is ProjectileHit.Entity) return
    if (target?.stabbedBy(trident, thrower) != true) return trident.bounce(hit.entityId)
    trident.fallAway()
    if ((trident.item?.levelOf(CHANNELING) ?: 0) == 0 || !target.channelsLightning) return
    val changed = mutableListOf<BlockPos>()
    val events = mutableListOf<WorldEvent>()
    val bolt = game.world.strike(target.feet.toBlockPos(), changed, events)
    showAround(game.world.packetsFor(Changes(emptyMap(), changed.distinct(), events = events)))
    showAround(listOf(hit.at.toBlockPos() to LevelSoundEvent(LevelSoundEvent.TRIDENT_THUNDER, hit.at, -1)))
    forEach { it.struckNear(bolt.position) }
    showMobNews(game.world.strikeMobs(bolt.position))
}

/** How long an arrow quivers as it sticks in a block, in ticks. */
private const val ARROW_SHAKE_TICKS = 7

/** How long a stuck arrow lies before it can be picked up, in ticks, and how far beyond a player's box they reach it, across and up and down. */
private const val ARROW_PICKUP_DELAY = 5
private const val ARROW_PICKUP_ACROSS = 1.0
private const val ARROW_PICKUP_UP = 0.5

/**
 * How far beyond a spinning player's box their client finds whoever they
 * spin into, each way, in blocks. Logged tests bear it out: everyone a spin
 * ended on was within it, the furthest 0.91 off, and everyone it passed,
 * beyond it.
 */
private const val SPIN_REACH = 1.0

/**
 * How far a splash potion reaches: whoever's feet are within four blocks of
 * where it burst, their box within four blocks across and two up and down.
 */
private const val SPLASH_REACH = 4.0
private const val SPLASH_REACH_ACROSS = 4.0
private const val SPLASH_REACH_UP = 2.0

/** How long a splash must give an effect for, in ticks, more than a second, for it to give it at all. */
private const val SPLASH_LEAST_TICKS = 20

/** How much of drinking it a lingering potion's cloud gives each time it reaches someone: a quarter as long, and half as strong, for an instant effect. */
private const val CLOUD_SHARE = 4
private const val CLOUD_INSTANT_SHARE = 0.5

/** How far below a crossbow's wielder's eyes a firework rocket leaves it, and how far off the face clicked a rocket launched by hand starts. */
private const val FIREWORK_DROP = 0.15f
private const val LAUNCH_OFF = 0.15f

/** How high an item's eyes are, which a burst pushes it toward, as the game has them. */
private const val ITEM_EYE_HEIGHT = 0.2125f

/** How many bits a snowball or an egg bursts into where it hits. */
private const val BURST_PARTICLES = 6

/** What everyone around sees and hears of [kind] landing [at]: a snowball's puff, an egg smashing, in bits of its own colour, an ice ball shattering, or an ender pearl's flash. */
private fun burst(kind: ProjectileKind, at: Vec3, game: GameData): List<ServerPacket> = when {
    kind == ProjectileKind.SNOWBALL -> List(BURST_PARTICLES) { LevelEvent(LevelEvent.PARTICLE_SNOWBALL_POOF, at, 0) }
    kind == ProjectileKind.ICE_BALL -> List(BURST_PARTICLES) { LevelEvent(LevelEvent.PARTICLE_OF_TYPE, at, LevelEvent.ICE_BALL_BREAK) } +
        LevelSoundEvent(LevelSoundEvent.LAND, at, -1, entityType = kind.entity)
    kind.egg -> {
        val egg = (kind.item?.let { game.items.of(it) }?.item?.runtimeId ?: 0) shl Short.SIZE_BITS
        List(BURST_PARTICLES) { LevelEvent(LevelEvent.PARTICLE_ITEM_BREAK, at, egg) }
    }
    else -> listOf(LevelEvent(LevelEvent.PARTICLES_TELEPORT, at, 0), LevelSoundEvent(LevelSoundEvent.TELEPORT, at, -1))
}

/**
 * Ticks the blocks in [game]'s world, for these players to see if they
 * have the chunks: blocks that lost what held them up a tick ago break,
 * scaffolding moves along, sand and the like fall, coral out of water
 * dies, big dripleaves tip under the players and items standing on them,
 * pressure plates press under the players, items and orbs on them,
 * pressed buttons pop back out, and pistons move, and push or carry the
 * players in the way of what they move, or on top of it. Spectators press
 * nothing. What breaks drops what it drops, if [dropItems], and what it
 * held either way, and falling blocks that can't land drop as items. Run
 * once a tick.
 */
internal fun Collection<Session>.tickBlocks(game: GameData, dropItems: Boolean) {
    val world = game.world
    val stood = world.stepOn(mapNotNull { it.standingAt } + world.items.filter { it.onGround }.map { it.position })
    val pressed = world.pressPlates(filter { it.isInGame && it.gameMode != GameMode.SPECTATOR && !it.dead }.map { it.feet })
    val ticked = world.tickBlocks()
    val changes = Changes(
        ticked.broken, (stood + pressed.reshaped + ticked.reshaped).distinct(), pressed.sounds + ticked.sounds, ticked.data,
        events = ticked.events, particles = ticked.particles,
    )
    val packets = if (changes.isEmpty) emptyList() else world.packetsFor(changes)
    // A block that starts falling shows falling before it goes from where it was, and one that lands shows where it landed before it stops falling.
    forEach { it.showFallingBlocks() }
    forEach { listOf(it).showAround(it.pistonView(packets)) }
    forEach { it.hideFallingBlocks() }
    if (ticked.broken.isNotEmpty() || ticked.moved.isNotEmpty()) forEach { it.containerBroke(ticked.broken.keys + ticked.moved) }
    val players = filter { it.isInGame }
    val motions = world.pistonMotions(players.associate { it.entityId to it.feet })
    players.forEach { it.pushedByPistons(motions[it.entityId]) }
    changes.broken.forEach { (pos, broken) -> game.dropBroken(pos, broken, harvested = dropItems) }
    ticked.dropped.forEach { (at, state) -> game.dropFallen(at, state) }
}

/**
 * Drops the block [state] that fell to [at] and couldn't land there, as
 * its item, as the game does whatever the game mode: snow as a single
 * snowball, however deep it was.
 */
private fun GameData.dropFallen(at: Vec3, state: BlockState) {
    val stacks = if (state.name == SNOW_LAYER) listOfNotNull(items.of(SNOWBALL)) else drops.of(state)
    world.dropFromBlock(at.toBlockPos(), stacks)
}

/**
 * Drops what the [broken] block at [pos] leaves in the world: the block,
 * if it was [harvested] and the `doTileDrops` rule lets blocks drop, with
 * the data it kept, as broken with [tool], and what it held, even if not,
 * a shulker box keeping that inside itself as it drops, and any other
 * container dropping it loose. The experience a furnace's work earned that
 * nobody took drops too. A decorated pot [shattered], as by a projectile,
 * drops its sherds.
 */
internal fun GameData.dropBroken(pos: BlockPos, broken: BrokenBlock, harvested: Boolean, tool: ItemStack? = null, shattered: Boolean = false) {
    val keepsItems = broken.state.storage == Storage.SHULKER_BOX
    val dropping = harvested && world.rules.doTileDrops
    // An infested block broken lets its silverfish out, unless silk touch took it whole.
    if (dropping && org.koremc.entity.hostOf(broken.state.name) != null && (tool == null || tool.levelOf(org.koremc.world.SILK_TOUCH) == 0)) world.releaseSilverfish(pos)
    if (dropping || (keepsItems && broken.contents.any { it != null })) world.dropFromBlock(pos, drops.of(broken.state, broken.blockEntity, broken.contents, tool, shattered))
    if (!keepsItems) world.dropFromBlock(pos, broken.contents.filterNotNull())
    wholeExperience(broken.experience).takeIf { it > 0 }?.let { world.dropExperience(pos.centre, it) }
}

/**
 * Works the furnaces, brewing stands, hoppers, dispensers and droppers in
 * [game]'s world for a tick, for these players to see if they have the
 * chunks: furnaces lighting up and going out, the bottles on brewing
 * stands, the sound of a brew finishing, dispensers firing, and what
 * their bone meal grew, composters filling and emptying, and jukeboxes
 * playing what hoppers put in them, and what's playing. Run once a tick, after items move, so that the items
 * hoppers take in go from the world as players see it.
 */
internal fun Collection<Session>.tickMachines(game: GameData) {
    val world = game.world
    val brewed = mutableListOf<BlockPos>()
    val fired = mutableListOf<Fired>()
    val sounds = mutableListOf<BlockSound>()
    val songs = mutableListOf<SongChange>()
    world.armourTakers = filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }.map { it.armourTaker() }
    val changed = world.tickMachines(game.recipes, game.fuel, brewed, fired, sounds, game.items, songs)
    // Trial spawners run their trials, and the items ominous ones hang fall, while mobs do.
    if (world.features.mobs) {
        val trials = TrialsDid()
        world.tickTrialSpawners(mapNotNull { it.trialPlayer() }, game.items, game.enchantments, game.random, trials)
        world.tickOminousItems(game.random, trials)
        showTrials(world, trials)
        // Everyone hears where the lodestones compasses are bound to went.
        world.tracking.takeChanges().takeIf { it.isNotEmpty() }?.let { told -> filter { it.isInGame }.forEach { it.hearTracking(told) } }
        // Monster spawners count down near survival and adventure players, and spawn around them.
        val spawners = MobSpawnersDid()
        world.tickMobSpawners(mapNotNull { it.trialPlayer()?.eyes }, game.items, game.enchantments, game.random, spawners)
        showMobSpawners(world, spawners)
    }
    // Vaults look for players and put out what they give whatever else runs.
    val did = VaultsDid()
    world.tickVaults(vaultPlayers(), game.items, game.enchantments, game.random, did)
    showVaults(world, did)
    // Campfires cook as furnaces do, and clients draw the food on them from their data.
    val cooked = if (world.features.machines) world.cookOnCampfires(game.recipes, sounds) else emptyList()
    showAround(
        changed.map { it to UpdateBlock(it, world.blockAt(it)) } + cooked.mapNotNull { at -> world.blockEntityAt(at)?.let { at to BlockActorData(at, it) } } + songs.mapNotNull { (at) -> world.blockEntityAt(at)?.let { at to BlockActorData(at, it) } } +
            brewed.map { it to LevelSoundEvent(BREWED, it.centre, -1) } + fired.flatMap(::firing) +
            fired.mapNotNull { it.grew }.flatMap { world.packetsFor(Changes(emptyMap(), it.changed, events = it.events)) } +
            sounds.map { it.pos to LevelSoundEvent(it.sound, it.pos.centre, it.data) } + songs.flatMap(::songPackets) + songs.mapNotNull { world.nowPlaying(it.pos) },
    )
}

/** Shows everyone with the chunk what trial spawners did: their blocks and what they show, their sounds, events and particles, and the players' Trial Omen. */
internal fun Collection<Session>.showTrials(world: FlatWorld, did: TrialsDid) {
    for ((id, ticks) in did.omens) find { it.entityId == id }?.takeTrialOmen(ticks)
    if (did.changed.isEmpty() && did.shown.isEmpty() && did.sounds.isEmpty() && did.events.isEmpty() && did.particles.isEmpty()) return
    showAround(
        world.packetsFor(Changes(emptyMap(), did.changed.toList(), particles = did.particles.map { (at, name) -> BlockParticle(at.toBlockPos(), name, at) })) +
            did.shown.mapNotNull { at -> world.trialSpawnerShown(at)?.let { at to BlockActorData(at, it) } } +
            did.sounds.map { (at, sound, data) -> at.toBlockPos() to LevelSoundEvent(sound, at, data) } +
            did.events.map { (at, event, data) -> at.toBlockPos() to LevelEvent(event, at, data) },
    )
}

/** Shows everyone with the chunk what monster spawners did: the mobs they drew, their delays drawn again, and the smoke where a mob came. */
internal fun Collection<Session>.showMobSpawners(world: FlatWorld, did: MobSpawnersDid) {
    if (did.shown.isEmpty() && did.delays.isEmpty() && did.spawned.isEmpty()) return
    showAround(
        did.shown.mapNotNull { at -> world.mobSpawnerShown(at)?.let { at to BlockActorData(at, it) } } +
            did.delays.map { at -> at to BlockEvent(at, MOB_SPAWNER_DELAY_EVENT, 0) } +
            did.spawned.map { (at, data) -> at to LevelEvent(MOB_SPAWNED_EVENT, Vec3(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()), data) },
    )
}

/** The block event that tells clients a monster spawner's delay was drawn again, and the level event of the smoke where its mob came. */
private const val MOB_SPAWNER_DELAY_EVENT = 1
private const val MOB_SPAWNED_EVENT = 2004

/** The players a vault may see: those playing, alive and not spectating, by who they are and where their eyes are. */
internal fun Collection<Session>.vaultPlayers() = filter { it.isInGame && !it.dead && it.gameMode != GameMode.SPECTATOR }.map { it.vaultPlayer() }

/** Shows everyone with the chunk what vaults did: their blocks and what they show, then their sounds and events. */
internal fun Collection<Session>.showVaults(world: FlatWorld, did: VaultsDid) {
    if (did.shown.isEmpty() && did.changed.isEmpty() && did.sounds.isEmpty() && did.events.isEmpty()) return
    showAround(
        world.packetsFor(Changes(emptyMap(), did.changed.toList(), sounds = did.sounds, events = did.events)) +
            did.shown.mapNotNull { at -> world.vaults[at]?.let { at to BlockActorData(at, it.clientData()) } },
    )
}

/**
 * Every [BEACON_INTERVAL] ticks, looks at the beacons in [game]'s world:
 * everyone with the chunk hears those whose beams come on or go out, and
 * the players those shining reach, spectators aside, get their powers.
 */
internal fun Collection<Session>.tickBeacons(game: GameData) {
    val world = game.world
    if (world.blockTicks % BEACON_INTERVAL != 0L) return
    val looked = world.lookAtBeacons(game.traits)
    showAround(looked.sounds.map { it.pos to LevelSoundEvent(it.sound, it.pos.centre, it.data) })
    val players = filter { it.isInGame && it.gameMode != GameMode.SPECTATOR && !it.dead }
    for (beacon in looked.shining) {
        for (player in players.filter { beacon.reaches(it.feet) }) beacon.effects.forEach { player.giveEffect(it, beacon.ticks, ambient = true) }
    }
}

/**
 * Shows the players who've asked about each map in [world] what changed on
 * it since they last saw, and on a locator map, where the players on it,
 * spectators aside, are now. Run once a tick, after the players holding
 * maps have drawn on them.
 */
internal fun Collection<Session>.syncMaps(world: FlatWorld) {
    val players = filter { it.isInGame && it.gameMode != GameMode.SPECTATOR }
    for (map in world.maps.all) {
        val patches = map.takeChanges()
        val markers = if (map.showsPlayers) players.mapNotNull { map.markerFor(it.feet.x, it.feet.z, it.yaw) } else emptyList()
        if (patches.isEmpty() && markers == map.shownMarkers) continue
        map.shownMarkers = markers
        val viewers = filter { map.id in it.knownMaps }
        if (viewers.isEmpty()) continue
        val packets = patches.map { world.mapData(map, it) }.ifEmpty { listOf(world.mapData(map, patch = null)) }
        viewers.forEach { it.showMap(packets) }
    }
}

/**
 * What [map] shows: the pixels in [patch], if any, where the players on it
 * are, if it shows them, and the maps it zooms out to.
 */
private fun FlatWorld.mapData(map: MapData, patch: MapPatch?) = ClientboundMapItemData(
    map.id, BlockPos(map.centreX, 0, map.centreZ), map.scale, map.locked, map.shownMarkers.takeIf { map.showsPlayers }, patch, maps.lineage(map),
)

/**
 * Ticks the sky over [game]'s world, around these players, for them to see
 * what it does: the weather changing, lightning striking, with what it did
 * to the blocks it struck and the players near it, snow settling, water freezing, cauldrons
 * filling with rain or snow, and daylight detectors changing. They hear the time once a second. Run once a tick,
 * before redstone, which answers what the sky powered.
 */
/**
 * The sleep count on the bed screens of those of these players in bed,
 * the only ones who see it: whether one may sleep, how many must, and how
 * many do.
 */
internal fun Collection<Session>.showSleepers(world: FlatWorld) {
    val online = filter { it.isInGame }
    val asleep = online.filter { it.sleepingIn != null }
    if (asleep.isEmpty()) return
    val needed = world.sleepersNeeded(online.size)
    val data = org.cloudburstmc.nbt.NbtMap.builder().putInt("ableToSleep", 1).putInt("overworldPlayerCount", needed).putInt("sleepingPlayerCount", world.sleepers.beds.size).build()
    asleep.forEach { it.tell(LevelEventGeneric(LevelEventGeneric.SLEEPING_PLAYERS, data)) }
}

/**
 * Ends the night once enough of those online have slept long enough, as
 * the game's ServerPlayerSleepManager: the clock goes on to sunrise, the
 * rain stops, and everyone gets up. Run once a tick.
 */
internal fun Collection<Session>.tickSleep(game: GameData) {
    val world = game.world
    val sleepers = world.sleepers
    // Whoever's gone is asleep no longer.
    sleepers.beds.keys.retainAll(filter { it.isInGame && it.sleepingIn != null }.mapTo(HashSet()) { it.entityId })
    if (sleepers.beds.isEmpty()) return
    sleepers.asleepFor++
    val online = count { it.isInGame }
    if (sleepers.asleepFor < SLEEP_TICKS || sleepers.beds.size < world.sleepersNeeded(online) || !world.maySleep()) return
    world.skipNight(game.random)
    forEach { it.showTime() }
    forEach { it.showWeather() }
    filter { it.sleepingIn != null }.forEach { it.wake() }
}

internal fun Collection<Session>.tickSky(game: GameData) {
    val world = game.world
    val sky = world.tickSky(filter { it.isInGame }.map { it.feet.toBlockPos().chunk })
    if (sky.weatherChanged) forEach { it.showWeather() }
    val changes = Changes(emptyMap(), sky.changed.distinct(), events = sky.events)
    if (!changes.isEmpty) showAround(world.packetsFor(changes))
    forEach { it.showLightning() }
    for (bolt in sky.strikes) {
        forEach { it.struckNear(bolt.position) }
        showMobNews(world.strikeMobs(bolt.position))
    }
    if (world.gameTime % TIME_SYNC_TICKS == 0L) forEach { it.showTime() }
}

/**
 * Gives random ticks to the blocks around these players in [game]'s world,
 * for them to see what grows, spreads, dries, decays, melts or weathers.
 * What breaks drops what it drops, if [dropItems], like leaves decaying.
 * Run once a tick.
 */
internal fun Collection<Session>.tickGrowth(game: GameData, dropItems: Boolean) {
    val world = game.world
    val grown = world.tickRandomly(filter { it.isInGame }.map { it.feet.toBlockPos().chunk })
    if (grown.isEmpty) return
    showAround(world.packetsFor(grown))
    grown.broken.forEach { (pos, broken) -> game.dropBroken(pos, broken, harvested = dropItems) }
}

/**
 * Brings what redstone powers in [game]'s world in line with what changed
 * since it last looked, for these players to see if they have the chunks:
 * doors, trapdoors and fence gates swinging, with their sounds, and the
 * states of dispensers, droppers and hoppers. Run once a tick, after the
 * machines, so a dispenser that power reaches waits its four ticks from
 * the next.
 */
internal fun Collection<Session>.tickPower(game: GameData) {
    val changes = game.world.updatePower()
    if (!changes.isEmpty) showAround(game.world.packetsFor(changes))
}

/** The level event of a dispenser shooting, and its pitch, as BDS sends them. */
private const val DISPENSER_SHOOT = 1002
private const val DISPENSER_SHOOT_PITCH = 78642

/** What players see and hear of a dispenser or dropper firing: a click, or a bow's sound for what it shoots, and smoke out of its front, or a higher click with nothing to fire. */
private fun firing(fired: Fired): List<Pair<BlockPos, ServerPacket>> {
    val at = fired.pos.centre
    if (!fired.dispensed) return listOf(fired.pos to LevelEvent(LevelEvent.SOUND_CLICK_FAIL, at, CLICK_FAIL_PITCH))
    // What it shoots goes with a bow's sound, and the smoke, as on BDS.
    if (fired.shot) return listOf(fired.pos to LevelEvent(DISPENSER_SHOOT, at, DISPENSER_SHOOT_PITCH), fired.pos to LevelEvent(LevelEvent.PARTICLES_SHOOT, at, smokeDirection(fired.facing)))
    return listOf(fired.pos to LevelEvent(LevelEvent.SOUND_CLICK, at, CLICK_PITCH), fired.pos to LevelEvent(LevelEvent.PARTICLES_SHOOT, at, smokeDirection(fired.facing)))
}

/** What everyone around the jukebox at [pos] is told as a song starts: what's playing. Null if it has no disc. */
private fun FlatWorld.nowPlaying(pos: BlockPos): Pair<BlockPos, ServerPacket>? =
    songTitleIn(pos)?.let { pos to Text(Text.JUKEBOX_POPUP, NOW_PLAYING, parameters = listOf(it), needsTranslation = true) }

/**
 * What players see of [changes]: blocks going, with the particles and
 * sound of their breaking, and what took their place, like water, blocks
 * changing shape, with any data they keep, the sounds blocks made, and
 * the data blocks keep that changed by itself, like a piston's arm moving
 * out, the notes note blocks played, and the songs jukeboxes started or
 * stopped, and particles shown at blocks.
 */
internal fun FlatWorld.packetsFor(changes: Changes): List<Pair<BlockPos, ServerPacket>> =
    changes.broken.flatMap { (pos, broken) ->
        withData(pos) + (pos to LevelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos.centre, broken.state.networkId))
    } + changes.reshaped.flatMap(::withData) + changes.sounds.map { it.pos to LevelSoundEvent(it.sound, if (it.centred) it.pos.centre else it.pos.corner, it.data) } +
        changes.events.map { it.pos to LevelEvent(it.event, it.at ?: if (it.centred) it.pos.centre else it.pos.corner, it.data) } +
        changes.data.mapNotNull { pos -> blockEntityAt(pos)?.let { pos to BlockActorData(pos, it) } } +
        changes.notes.flatMap { played ->
            val (pos, instrument, note) = played
            // The note sounds, and rises out of the block in its colour, but a mob's sound shows no note.
            listOfNotNull(pos to LevelSoundEvent(NOTE_SOUND, pos.centre, instrument shl 8 or note), (pos to BlockEvent(pos, instrument, note)).takeIf { played.tuned })
        } +
        changes.songs.flatMap(::songPackets) +
        changes.particles.map { it.pos to SpawnParticleEffect(it.name, it.at, it.molang) }

/**
 * What players hear of a jukebox's song starting, [change], played by its
 * handle and tied to the jukebox, as a jukebox's songs play since 26.50, so
 * they can be told to stop it by the handle. Stopping it is the handle alone.
 */
private fun songPackets(change: SongChange): List<Pair<BlockPos, ServerPacket>> {
    val (pos, handle, song) = change
    if (song == null) return listOf(pos to UpdateSoundData(handle))
    return listOf(pos to PlaySound(song, pos.centre, JUKEBOX_VOLUME, 1f, handle), pos to RecordStarted(pos, handle))
}

/**
 * The block at [pos] as it is now, with the water inside it, if there is
 * any or was lately, followed by the data it keeps, if any.
 */
private fun FlatWorld.withData(pos: BlockPos): List<Pair<BlockPos, ServerPacket>> {
    val inside = liquidAt(pos)?.networkId ?: AIR_NETWORK_ID
    return listOfNotNull(
        // The client draws a cauldron's water afresh only as its block changes, so a cauldron changes twice, to show its colour.
        cauldronNudge(pos)?.let { pos to UpdateBlock(pos, it) },
        pos to UpdateBlock(pos, blockAt(pos)),
        (pos to UpdateBlock(pos, inside, layer = 1)).takeIf { inside != AIR_NETWORK_ID || pos in liquidChanges },
        blockEntityAt(pos)?.let { pos to BlockActorData(pos, it) },
    )
}

/** Packet names, with a run of the same packet counted rather than repeated: `LevelChunk x16`. */
private fun names(packets: Array<out ServerPacket>): String {
    val runs = mutableListOf<Pair<String, Int>>()
    for (packet in packets) {
        val name = packet::class.simpleName.orEmpty()
        val last = runs.lastOrNull()
        if (last != null && last.first == name) runs[runs.lastIndex] = name to last.second + 1 else runs += name to 1
    }
    return runs.joinToString { (name, count) -> if (count == 1) name else "$name x$count" }
}

/**
 * Every connected player's session, driven by the transport's connection
 * callbacks on the UDP event loop. The game ticks on the same thread, 20
 * times a second: items move, players pick up those in reach, then each
 * player sees what changed. The commands players run are shared, and the
 * console runs them too. Every minute, and as the server stops, the world
 * and its players are saved.
 */
class Sessions(
    private val config: ServerConfig,
    private val game: GameData,
    private val authenticator: LoginAuthenticator,
    /** The thread the sessions run on, which runs what the world does later, too. */
    private val loop: ScheduledExecutorService,
    /** Shuts the server down, once `/stop` has disconnected everyone. */
    private val stop: () -> Unit = {},
    /** Saves the world, besides its players, which the sessions save. */
    private val saveWorld: () -> Unit = {},
    /** What plugins hear of the game, ticked with it. */
    private val events: ServerEvents = ServerEvents.NONE,
    /** The plugins, which `/about` lists and `/reload` reloads. */
    private val plugins: PluginControl = PluginControl.NONE,
    /** The players let in while the allowlist is on, which the `allowlist` command changes. */
    allowlist: Allowlist = Allowlist(onlineMode = config.onlineMode),
    /** The world's files, which `save hold` keeps still for a backup to copy. */
    backup: Backup = Backup.NONE,
    /** The other worlds the server plays, by name, which players can be moved to. */
    others: Map<String, GameData> = emptyMap(),
) : PluginServer {
    /** Every world the server plays, by name, the one players join first. */
    private val worlds: Map<String, GameData> = linkedMapOf(game.name.ifEmpty { config.level } to game) + others

    /** The players in the world [home] is the overworld of. */
    private fun Collection<Session>.inWorld(home: GameData) = filter { it.home === home }

    /** How many times the game has ticked, which it saves every [AUTOSAVE_TICKS] of. */
    private var ticks = 0L
    private val sessions = HashMap<NetherNetConnection, Session>()

    /** How many players are in the game, as of the last tick, which the server list and LAN discovery read from their own threads. */
    @Volatile
    var playerCount = 0
        private set
    private val commands = Commands(config, game, { sessions.values }, Operators(config.permissionsFile), shutDown = ::stopAll, plugins = plugins, allowlist = allowlist, worlds = worlds,
        // Everything is saved first, players too, so the files held are the world as it is.
        backup = object : Backup by backup {
            override fun hold(): Boolean {
                save()
                return backup.hold()
            }
        },
    )

    /** The console runs commands from the middle of the world's spawn. */
    private val console = ConsoleSource(game.world.spawn.let { Vec3(it.x + 0.5f, it.y.toFloat(), it.z + 0.5f) })

    init {
        loop.scheduleAtFixedRate({ runCatching(::tick).onFailure { log.error("A tick failed", it) } }, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS)
    }

    /** The chunks all players together may be sent, beyond those right around each. */
    private val chunkRate = ChunkRate(config.chunkSending.total)

    /**
     * Sends players the chunks in view they're waiting on, nearest first,
     * each at their own rate, all together at the server's, starting with a
     * different player each tick so none waits behind the rest.
     */
    private fun sendWaitingChunks() {
        chunkRate.tick()
        val players = sessions.values.toList()
        if (players.isEmpty()) return
        val first = (ticks % players.size).toInt()
        for (i in players.indices) {
            val sent = players[(first + i) % players.size].sendWaitingChunks(chunkRate.now)
            chunkRate.spend(sent)
        }
    }

    private fun tick() {
        if (++ticks % AUTOSAVE_TICKS == 0L) save()
        sendWaitingChunks()
        playerCount = sessions.values.count { it.isInGame }
        // Each dimension's world ticks with the players in it, the overworld first, which runs the clock the others share, world by world.
        fun dimensions() = worlds.values.flatMap { home -> home.worlds.keys.map { dimension -> home.inside(dimension)!! } }
            .map { inside -> inside to sessions.values.filter { it.world === inside.world } }
        var dimensions = dimensions()
        for ((game, sessions) in dimensions) {
            sessions.tickBlocks(game, dropItems = config.gameMode != GameMode.CREATIVE)
            // Items burning in lava fizz, for everyone around to hear.
            sessions.showAround(game.world.tickItems().map { it.toBlockPos() to LevelSoundEvent(FIZZ, it, -1) })
            sessions.tickMachines(game)
            game.world.tickBells()
            sessions.tickSky(game)
        }
        // Everyone sleeping in a world's overworld skips the night for every dimension, which share its clock.
        for (home in worlds.values) sessions.values.inWorld(home).tickSleep(home)
        for ((game, sessions) in dimensions) {
            sessions.tickGrowth(game, dropItems = config.gameMode != GameMode.CREATIVE)
            sessions.tickPower(game)
        }
        sessions.values.forEach { it.tickHealth() }
        sessions.values.forEach { it.tickEffects() }
        sessions.values.forEach { it.tickScreen() }
        sessions.values.forEach { it.tickPortal() }
        // Whoever went through a portal is in the dimension it took them to from here on.
        dimensions = dimensions()
        for ((game, sessions) in dimensions) {
            sessions.tickBeacons(game)
            game.world.tickOrbs(sessions.mapNotNull { it.orbTarget })
            sessions.flyProjectiles(game)
            sessions.tickHooks(game)
            sessions.tickClouds(game)
            sessions.tickMobs(game)
            sessions.tickCharges()
            sessions.tickBoats(game)
            sessions.tickCarts(game)
            sessions.tickTnt(game)
            sessions.tickStands(game)
            // A painting that no longer fits on its wall comes down.
            sessions.showAround(game.world.tickPaintings(game.items, game.random).flatMap { paintingDown(it, game.world) })
        }
        sessions.values.forEach { it.followVehicle() }
        sessions.values.forEach { it.collectItems() }
        sessions.values.forEach { it.collectProjectiles() }
        sessions.values.forEach { it.collectOrbs() }
        allWorlds().forEach { it.itemIndex = ChunkIndex(it.items) { item -> item.position } }
        sessions.values.forEach { it.syncItems() }
        allWorlds().forEach { it.itemIndex = null }
        sessions.values.forEach { it.syncOrbs() }
        allWorlds().forEach { it.projectileIndex = ChunkIndex(it.projectiles) { projectile -> projectile.position } }
        sessions.values.forEach { it.syncProjectiles() }
        allWorlds().forEach { it.projectileIndex = null }
        sessions.values.forEach { it.syncOminousItems() }
        sessions.values.forEach { it.syncHooks() }
        allWorlds().forEach { world -> world.hooks.forEach { it.shownAll() } }
        sessions.values.forEach { it.syncClouds() }
        sessions.values.forEach { it.syncKnots() }
        allWorlds().forEach { it.mobIndex = ChunkIndex(it.mobs) { mob -> mob.position } }
        sessions.values.forEach { it.syncMobs() }
        allWorlds().forEach { it.mobIndex = null }
        allWorlds().forEach { world -> world.mobs.forEach { it.shown() } }
        sessions.values.forEach { it.syncBoats() }
        sessions.values.forEach { it.syncCarts() }
        sessions.values.forEach { it.syncTnt() }
        sessions.values.forEach { it.syncPaintings() }
        sessions.values.forEach { it.syncStands() }
        allWorlds().forEach { world -> world.stands.forEach { it.shown() } }
        allWorlds().forEach { world -> world.boats.forEach { it.shown() } }
        allWorlds().forEach { world -> world.carts.forEach { it.shown() } }
        allWorlds().forEach { world -> world.primedTnt.forEach { it.shownAll() } }
        sessions.values.forEach { it.syncWindow() }
        sessions.values.forEach { it.syncPlayers() }
        sessions.values.forEach { it.syncLinks() }
        sessions.values.forEach { it.drawHeldMaps() }
        for (home in worlds.values) sessions.values.inWorld(home).syncMaps(home.world)
        // Everyone's been shown where the water inside blocks changed.
        allWorlds().forEach { world -> world.liquidChanges.clear() }
        // Plugins hear of each world's weather changing, by its cycle or a command.
        for ((name, home) in worlds) {
            val now = home.world.weather.let { if (it.thundering) "Thunder" else if (it.raining) "Rain" else "Clear" }
            val was = weathers.put(name, now)
            if (was != null && was != now) events.weatherChanged(name, was, now)
        }
        // Plugins' timers run last, seeing the tick done.
        events.tick()
    }

    /** Each world's weather, by its name, as plugins last heard of it. */
    private val weathers = HashMap<String, String>()

    /**
     * What a plugin in the world [home] is the overworld of reaches: its
     * players, blocks and scoreboard, and commands run in it. Moving players
     * between worlds reaches every world.
     */
    private inner class WorldServer(private val home: GameData) : PluginServer {
        private val inGame get() = sessions.values.filter { it.isInGame }.inWorld(home)

        /** Commands a plugin runs run from the middle of its world's spawn, as the console's do. */
        private val console = ConsoleSource(home.world.spawn.let { Vec3(it.x + 0.5f, it.y.toFloat(), it.z + 0.5f) }, home)

        override val players: List<PluginPlayer> get() = inGame

        override val scoreboard: Scoreboard get() = home.world.scoreboard

        override val dynamicProperties: DynamicProperties get() = home.world.dynamicProperties

        override fun maxAmountOf(typeId: String): Int? = home.items[typeId]?.maxStackSize

        override val types: PluginTypes by lazy { pluginTypesOf(home) }

        override val worldNames: List<String> get() = worlds.keys.toList()

        override fun moveToWorld(player: PluginPlayer, name: String): Boolean {
            val target = worlds[name] ?: throw IllegalArgumentException("There's no world called $name that the server plays")
            return (player as Session).moveToWorld(target)
        }

        override fun createVirtualContainer(size: Int, title: String, listener: VirtualContainerListener): VirtualContainer {
            require(size in 1..VIRTUAL_CONTAINER_MOST) { "A virtual container has from 1 to $VIRTUAL_CONTAINER_MOST slots, not $size" }
            return WorldVirtualContainer(size, title, listener, home.items, home.world::newStackId)
        }

        override fun tellEveryone(text: Text) = inGame.forEach { it.message(text) }

        override fun runCommand(line: String) = commands.run(console, line)

        override fun blockAt(pos: BlockPos, dimension: Dimension): String? = home.inside(dimension)?.world?.stateAt(pos)?.name

        override fun setBlock(pos: BlockPos, name: String, dimension: Dimension) {
            val there = home.inside(dimension) ?: throw IllegalArgumentException("This world has no ${dimension.title}")
            require(pos.y in dimension.minY..dimension.maxY) { "${pos.x}, ${pos.y}, ${pos.z} is outside the ${dimension.title}" }
            val state = there.world.blocks.defaultOf(name) ?: throw IllegalArgumentException("There's no block called $name")
            val changes = there.world.fill(BlockBox(pos, pos), state).changes
            // As /setblock shows its change: to everyone in the dimension with the chunk, what broke with it dropping, and any window on it closing.
            inGame.filter { it.world === there.world }.showAround(there.world.packetsFor(changes))
            changes.broken.forEach { (at, broken) -> there.dropBroken(at, broken, harvested = true) }
            val changed = (changes.broken.keys + changes.reshaped).toSet()
            sessions.values.forEach { it.containerBroke(changed) }
        }
    }

    /** What plugins reach of each world, by its name. */
    private val worldServers = worlds.mapValues { (_, home) -> WorldServer(home) }

    init {
        // Plugins hear of each world's weather about to change, and can change it, or stop it.
        for ((name, home) in worlds) home.world.weatherChanging = { events.changingWeather(name, it) }
    }

    /** What plugins in the world called [name] reach, or the world players join, for a name the server doesn't play. */
    fun pluginServer(name: String): PluginServer = worldServers[name] ?: worldServers.values.first()

    // As Sessions itself, what plugins reach is the world players join.
    private val firstServer get() = worldServers.values.first()

    override val players: List<PluginPlayer> get() = firstServer.players

    /** Every dimension of every world. */
    private fun allWorlds() = worlds.values.flatMap { it.worlds.values }

    override val scoreboard: Scoreboard get() = firstServer.scoreboard

    override val dynamicProperties: DynamicProperties get() = firstServer.dynamicProperties

    override fun maxAmountOf(typeId: String): Int? = firstServer.maxAmountOf(typeId)

    override val types: PluginTypes get() = firstServer.types

    init {
        // Players see what changes on their world's scoreboard as it does.
        for (home in worlds.values) {
            home.world.scoreboard.listener = object : ScoreboardListener {
                override fun objectivesChanged() = sessions.values.inWorld(home).forEach { it.objectiveNamesChanged() }

                override fun displaysChanged() = sessions.values.inWorld(home).forEach { it.showScoreboard() }

                override fun scoreChanged(objective: Objective, id: Long, score: Int?) = sessions.values.inWorld(home).forEach { it.scoreChanged(objective, id, score) }
            }
        }
    }

    override val worldNames: List<String> get() = firstServer.worldNames

    override fun moveToWorld(player: PluginPlayer, name: String) = firstServer.moveToWorld(player, name)

    override fun tellEveryone(text: Text) = firstServer.tellEveryone(text)

    override fun runCommand(line: String) = firstServer.runCommand(line)

    override fun blockAt(pos: BlockPos, dimension: Dimension) = firstServer.blockAt(pos, dimension)

    override fun setBlock(pos: BlockPos, name: String, dimension: Dimension) = firstServer.setBlock(pos, name, dimension)

    fun connect(connection: NetherNetConnection) {
        sessions[connection] = Session(
            config, game, connection.networkId, game.world.newEntityId(), connection.clientKey, authenticator,
            everyone = { sessions.values },
            // A task that throws would otherwise fail quietly, in a future nobody looks at.
            schedule = { ticks, task -> loop.schedule({ runCatching(task).onFailure { log.error("A scheduled task failed", it) } }, ticks * TICK_MILLIS, TimeUnit.MILLISECONDS) },
            commands = commands,
            events = events,
        ) { message ->
            // A connection that's gone takes nothing more, as what a leaving player's window gives back.
            try {
                connection.send(message)
            } catch (gone: IllegalStateException) {
                log.debug("Dropped a message to network {}, whose connection is gone: {}", connection.networkId, gone.message)
            }
        }
    }

    fun receive(connection: NetherNetConnection, message: ByteArray) {
        sessions[connection]?.receive(message)
    }

    fun disconnect(connection: NetherNetConnection, reason: DisconnectReason) {
        sessions.remove(connection)?.leave()
        log.debug("Session for network {} ended: {}", connection.networkId, reason)
    }

    /** Runs [line], typed at the console, on the sessions' thread, and shows what it came to. */
    fun runConsole(line: String) {
        loop.execute {
            runCatching { logOutput(commands.run(console, line)) }.onFailure { log.error("The console's command failed: {}", line, it) }
        }
    }

    /** Disconnects everyone, as the server is shutting down, then shuts it down, once the command that asked has finished. */
    private fun stopAll() {
        shutDown()
        loop.execute(stop)
    }

    /**
     * Saves the world and every player in it, then disconnects everyone,
     * with the shutdown message. Run on the sessions' thread as the server
     * stops, however it does.
     */
    fun shutDown() {
        save()
        sessions.values.forEach { it.disconnect(Disconnect.Reason.SHUTDOWN, config.shutdownMessage) }
    }

    /** Saves the world, and every player in it. Run on the sessions' thread. */
    fun save() {
        runCatching {
            sessions.values.forEach(Session::savePlayer)
            saveWorld()
        }.onFailure { log.error("Couldn't save the world", it) }
    }
}

/**
 * A SyncActorProperty for each entity file with any `client_sync` property
 * but those in [skip], its synced properties by name, as BDS sends them
 * after StartGame: the client can't run an entity's Molang without them.
 */
internal fun syncedPropertyPackets(entities: org.koremc.entity.EntityDefinitions, skip: Set<String>): List<SyncActorProperty> =
    entities.all.filter { it.identifier !in skip }.mapNotNull { definition ->
        val synced = definition.properties.filter { it.clientSync }.sortedBy { it.name }
        if (synced.isEmpty()) return@mapNotNull null
        SyncActorProperty(definition.identifier, synced.map { property ->
            when (property.kind) {
                org.koremc.entity.PropertyKind.ENUM -> EnumProperty(property.name, property.values)
                org.koremc.entity.PropertyKind.INT -> org.koremc.protocol.IntProperty(property.name, property.range.start.toInt(), property.range.endInclusive.toInt())
                org.koremc.entity.PropertyKind.FLOAT -> org.koremc.protocol.FloatProperty(property.name, property.range.start, property.range.endInclusive)
                org.koremc.entity.PropertyKind.BOOL -> org.koremc.protocol.BoolProperty(property.name)
            }
        })
    }
