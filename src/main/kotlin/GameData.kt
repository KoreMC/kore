package org.koremc

import org.koremc.protocol.GameMode
import org.koremc.protocol.BiomeDefinitionList
import org.koremc.protocol.BlockDefinitions
import org.koremc.protocol.CraftingData
import org.koremc.protocol.CreativeContent
import org.koremc.protocol.ItemRegistry
import org.koremc.protocol.ServerPacket
import org.koremc.protocol.VoxelShapes
import org.koremc.registry.BlockTraits
import org.koremc.registry.CreativeInventory
import org.koremc.registry.Enchantments
import org.koremc.registry.Fuel
import org.koremc.registry.ItemStacks
import org.koremc.registry.Recipes
import org.koremc.registry.Mining
import org.koremc.registry.VanillaData
import org.koremc.storage.PlayerSaves
import org.koremc.world.Dimension
import org.koremc.world.Drops
import org.koremc.world.FlatWorld
import kotlin.random.Random

/**
 * What every session shares: the world players join, the game's
 * definitions they're sent as they join, encoded once, the creative
 * inventory their requests are checked against, how blocks take to mining,
 * the items there are, to hand out, the recipes that make them, what
 * burns in a furnace, the enchantments there are, and the colours blocks
 * show on maps.
 */
class GameData(
    val world: FlatWorld,
    /** What follows `StartGame`: the item registry first, then the rest of the game's definitions. */
    val definitions: List<ServerPacket>,
    /** The blocks defined in data, which go in `StartGame`. */
    val blockDefinitions: BlockDefinitions,
    val creative: CreativeInventory,
    /** How each block takes to mining, by block name, which sets how long survival players take to break it. */
    val mining: Map<String, Mining>,
    /** What blocks drop when survival players break them. */
    val drops: Drops,
    /** Every item, to make stacks of by name, as commands do. */
    val items: ItemStacks = ItemStacks(emptyList(), creative, world.blocks),
    /** Every recipe, for crafting. */
    val recipes: Recipes = Recipes.NONE,
    /** What burns in a furnace, and for how long. */
    val fuel: Fuel = Fuel(recipes, items.of("minecraft:bucket"), items.of("minecraft:water_bucket")),
    /** Every enchantment, for anvils, grindstones and enchanting tables. */
    val enchantments: Enchantments = Enchantments.NONE,
    /** The colour each block state shows on maps, and the light it stops, which beacons' beams need through. */
    val traits: BlockTraits = BlockTraits.NONE,
    /** Where players' own data is kept between sessions. */
    val players: PlayerSaves = PlayerSaves.NONE,
    maxPlayers: Int = ServerConfig().maxPlayers,
    /** The collision shapes blocks name, which go before `StartGame`. */
    val voxelShapes: VoxelShapes = VoxelShapes(emptyList()),
    /** What chance gives the game, like how long a rocket flies before it bursts: tests give their own, to know. */
    val random: Random = Random.Default,
    /** The Nether and the End, besides the overworld, [world], if the server has them. */
    others: Map<Dimension, FlatWorld> = emptyMap(),
    /** The game as the overworld has it, for the game as another dimension has it, which [inside] makes. */
    private val home: GameData? = null,
    /** The name of the world's folder, which plugins and `/transfer` move players to it by. */
    name: String = "",
    /** The game mode players new to the world start in, or null for server.properties'. */
    gameMode: GameMode? = null,
) {
    /** The name of the world's folder, which plugins and `/transfer` move players to it by. */
    val name: String = home?.name ?: name

    /** The game mode players new to the world start in, or null for server.properties'. */
    val gameMode: GameMode? = home?.gameMode ?: gameMode

    /** Every dimension's world, the overworld first. */
    val worlds: Map<Dimension, FlatWorld> = home?.worlds ?: (mapOf(Dimension.OVERWORLD to world) + others)

    /** The most players on the server at once: server.properties says, until `/setmaxplayers` changes it. */
    @Volatile
    var maxPlayers = maxPlayers
        get() = home?.maxPlayers ?: field
        set(value) { if (home != null) home.maxPlayers = value else field = value }

    /** The game as the overworld has it. */
    val overworld: GameData get() = home ?: this

    private val views = HashMap<Dimension, GameData>()

    /**
     * The game as [dimension] has it: everything the same but the world,
     * which is that dimension's, or null if the server hasn't one.
     */
    fun inside(dimension: Dimension): GameData? {
        if (home != null) return home.inside(dimension)
        if (dimension == Dimension.OVERWORLD) return this
        val world = worlds[dimension] ?: return null
        return views.getOrPut(dimension) {
            GameData(
                world, definitions, blockDefinitions, creative, mining, drops, items, recipes, fuel, enchantments, traits, players,
                maxPlayers, voxelShapes, random, home = this,
            )
        }
    }

    /** The game as the dimension [world] is of has it. */
    fun inside(world: FlatWorld): GameData = inside(world.dimension) ?: this

    companion object {
        fun of(
            vanilla: VanillaData,
            world: FlatWorld,
            items: ItemStacks = ItemStacks(vanilla.items, vanilla.creative, vanilla.blocks),
            players: PlayerSaves = PlayerSaves.NONE,
            maxPlayers: Int = ServerConfig().maxPlayers,
            /** The Nether and the End. */
            others: Map<Dimension, FlatWorld> = emptyMap(),
            name: String = "",
            gameMode: GameMode? = null,
        ) = GameData(
            world = world,
            definitions = listOf(ItemRegistry(vanilla.items), BiomeDefinitionList(vanilla.biomes), CreativeContent(vanilla.creative), CraftingData(vanilla.recipes)),
            blockDefinitions = BlockDefinitions(vanilla.blockDefinitions),
            creative = vanilla.creative,
            mining = vanilla.mining,
            drops = Drops(vanilla.items, vanilla.creative, vanilla.blocks),
            items = items,
            recipes = vanilla.recipes,
            enchantments = vanilla.enchantments,
            traits = vanilla.traits,
            players = players,
            maxPlayers = maxPlayers,
            voxelShapes = VoxelShapes(vanilla.voxelShapes),
            others = others,
            name = name,
            gameMode = gameMode,
        )
    }
}
