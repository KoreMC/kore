package org.koremc.plugin

import kotlinx.serialization.json.JsonElement
import org.koremc.command.CommandResult
import org.koremc.protocol.GameMode
import org.koremc.protocol.Text
import org.koremc.world.BlockPos
import org.koremc.world.Dimension
import org.koremc.world.DynamicProperties
import org.koremc.world.Scoreboard
import org.koremc.world.Vec3
import org.koremc.world.WeatherChange

/**
 * A player as plugins reach them, which each player's session is: who they
 * are, where, and what a plugin can do to them. Script API's `Player` is
 * this, by the player's [entityId].
 */
interface PluginPlayer {
    val entityId: Long
    val name: String
    /** Their XUID, or nothing, offline. */
    val xuid: String
    val feet: Vec3
    val yaw: Float
    val pitch: Float

    /** The dimension they're in. */
    val dimension: Dimension get() = Dimension.OVERWORLD
    val gameMode: GameMode
    val isOperator: Boolean
    val isInGame: Boolean
    /** Their tags, in the order they were given. */
    val tags: MutableSet<String>

    /** Gives them [tag], which every client then completes `/tag`'s names from. Returns whether they hadn't it. */
    fun addTag(tag: String): Boolean

    /** The name of the world they're in. */
    val worldName: String get() = ""

    /** Sends them to the server at [address] and [port], as `/transfer` does. */
    fun transfer(address: String, port: Int) {}

    /** Shows them [text]. */
    fun message(text: Text)

    /** Puts them in [mode]. Returns whether it did: not if a plugin stopped it. */
    fun changeGameMode(mode: GameMode): Boolean
    fun teleport(feet: Vec3, yaw: Float, pitch: Float)

    /** Runs the command [line] as them, as if they'd typed it, whatever they may run. */
    fun runCommand(line: String): CommandResult

    /** Whether they may fly: as their game mode lets them, unless a plugin says otherwise. */
    val mayFly: Boolean

    /** Whether they're flying. */
    val isFlying: Boolean

    /**
     * Lets them fly, or not, whatever their game mode, until it changes:
     * one stopped flying falls. With null, their game mode decides again.
     */
    fun allowFlight(allowed: Boolean?)

    /** How fast they fly, across and up and down. */
    val flySpeed: Float
    val verticalFlySpeed: Float

    /** Makes them fly at [horizontal] across and [vertical] up and down, until they leave. */
    fun changeFlySpeed(horizontal: Float, vertical: Float)

    /** Disconnects them, showing [reason] if there is one, as `/kick` does. */
    fun kick(reason: String?)

    /** Makes them an operator, or stops them being one, as `/op` and `/deop` do. Returns whether that changed anything. */
    fun setOperator(operator: Boolean): Boolean

    /**
     * Shows them [title], with [subtitle] under it if there is one, faded in,
     * kept and faded out over [times] if given, or as the client last had it.
     * An empty title takes the title off their screen.
     */
    fun setTitle(title: ScreenText, subtitle: ScreenText?, times: TitleTimes?)

    /** Changes the subtitle under the title they're shown, if they're shown one. */
    fun updateSubtitle(subtitle: ScreenText)

    /** Shows them [text] above the hotbar. */
    fun setActionBar(text: ScreenText)

    /** Takes the title off their screen, or with [reset], puts its times and subtitle back as the client has them too. */
    fun clearTitle(reset: Boolean)

    /** Hides [elements] of their HUD, or puts them back, each by its `HudElement` number. */
    fun setHudVisibility(hide: Boolean, elements: List<Int>)

    /** The elements of their HUD a plugin has hidden, by their `HudElement` numbers. */
    val hiddenHud: Set<Int>

    /** Shows them [text] over the hotbar, as a popup, a jukebox's "now playing" or a tip, by its `Text` type. */
    fun showHudText(type: Int, text: String)

    /** Slides a toast in at the top of their screen, with [title] over [message]. */
    fun showToast(title: String, message: String)

    /**
     * Shows them the form [json], as ModalFormRequest carries it. [answered]
     * runs once: with what they answered, or why they didn't.
     */
    fun showForm(json: String, answered: (FormAnswer) -> Unit) = answered(FormAnswer.Rejected(FormAnswer.PLAYER_QUIT))

    /** Closes every form they have up, each of which is answered as closed. */
    fun closeForms() {}

    /** The boss bars plugins show them, by the IDs the plugins gave them, in the order they were first shown. */
    val bossBars: Map<String, BossBar>

    /**
     * Shows them [bar] at the top of their screen as the bar [id], in place
     * of the bar [id] they had, where it was, or with null takes it away.
     */
    fun setBossBar(id: String, bar: BossBar?)

    /** Their unique ID, which lasts between sessions: what the world's scoreboard knows them by. */
    val uniqueId: Long

    /** The sidebar a plugin shows them, if any. */
    val sidebar: Sidebar?

    /** Shows them [sidebar] down the side of their screen, in place of the one they had, or with null takes it away. */
    fun setSidebar(sidebar: Sidebar?)

    /** Their health, in half hearts. */
    val health: Float get() = 20f

    /** The most health they can have, in half hearts: [baseMaxHealth], and what Health Boost adds. */
    val maxHealth: Float get() = baseMaxHealth

    /** The most health they can have without Health Boost: 20 unless a plugin set it. */
    val baseMaxHealth: Float get() = 20f

    /** Sets their health to [health], at most [maxHealth]: none kills them. */
    fun setHealth(health: Float) {}

    /** Lets them have up to [max] health without Health Boost, cutting what they have down to it, or with null, 20 again. */
    fun setBaseMaxHealth(max: Float?) {}

    /** Their absorption hearts, in half hearts, which a hurt takes first. */
    val absorption: Float get() = 0f

    /** Gives them [amount] absorption, in place of what they had. */
    fun setAbsorption(amount: Float) {}

    /** What plugins keep on them, which lasts as long as their save does. */
    val dynamicProperties: DynamicProperties get() = DynamicProperties()

    /** How many slots their inventory has: the hotbar's first, then the rest. */
    val inventorySize: Int get() = 0

    /** What's in [slot] of their inventory, if anything. */
    fun item(slot: Int): PluginItem? = null

    /** Puts [item] in [slot] of their inventory, or empties it, as the client's then told. */
    fun setItem(slot: Int, item: PluginItem?) {}

    /** Puts [item] among their items, onto stacks of the same kind first, then into empty slots. Returns how many didn't fit. */
    fun addItem(item: PluginItem): Int = item.amount

    /** What they wear, or hold, in [slot]. */
    fun equipment(slot: EquipmentSlot): PluginItem? = null

    /** Puts [item] in [slot], or empties it. Returns whether it could: armour only goes where it's worn. */
    fun setEquipment(slot: EquipmentSlot, item: PluginItem?): Boolean = false

    /** Their armour's points and toughness. */
    val armour: Pair<Int, Int> get() = 0 to 0
}

/** Where a player wears or holds something, as Script API's `EquipmentSlot` names it. */
/** What became of a form a player was shown. */
sealed interface FormAnswer {
    /** They answered, with [json]: a button's index, `true` or `false`, or the values of the form's fields. */
    data class Answered(val json: String) : FormAnswer

    /** They closed it, or, if [busy], it couldn't be shown, as something else was up on their screen. */
    data class Cancelled(val busy: Boolean) : FormAnswer

    /** There'll be no answer, for [reason], one of these companion's: Script API's `FormRejectReason`. */
    data class Rejected(val reason: String) : FormAnswer

    companion object {
        /** They left the world, or the server. */
        const val PLAYER_QUIT = "PlayerQuit"

        /** The server stopped. */
        const val SERVER_SHUTDOWN = "ServerShutdown"
    }
}

/**
 * A plugin's virtual container, as Script API's `VirtualContainer`: [size]
 * slots that are nowhere in the world, which players see under [title] in
 * a chest's screen, and move items in and out of as they would a chest's.
 * The server keeps what's in it, for as long as the plugin that made it is
 * running.
 */
interface VirtualContainer {
    val size: Int
    val title: String

    /** What's in [slot], if anything. */
    fun item(slot: Int): PluginItem?

    /** Puts [item] in [slot], or empties it. Anyone looking in sees it. */
    fun setItem(slot: Int, item: PluginItem?)

    /** Puts [item] in, onto stacks of the same kind first, then into empty slots. Returns how many didn't fit. */
    fun addItem(item: PluginItem): Int

    /** The players looking into it. */
    val viewers: List<PluginPlayer>

    /**
     * Shows it to [player]. Returns why it can't, as Script API's
     * `VirtualContainerOpenErrorReason` names it, or null once it's shown.
     */
    fun open(player: PluginPlayer): String?

    /** Closes it for [player], or with none, for everyone looking in. Returns how many it closed it for. */
    fun close(player: PluginPlayer?): Int

    /** Closes it for everyone, for good: the plugin that made it has stopped. */
    fun discard() {}
}

/**
 * What the plugin that made a [VirtualContainer] hears of it: players
 * changing what's in it, which it can stop, and closing it, each with why,
 * as Script API's `VirtualContainerCloseReason` names it.
 */
interface VirtualContainerListener {
    /** A player about to change [slot] from [before] to [after]. Returns whether they may. */
    fun changing(player: PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?): Boolean = true
    fun changed(player: PluginPlayer, slot: Int, before: PluginItem?, after: PluginItem?) {}

    /** A player who stopped looking in, for [reason], leaving [items] in it. */
    fun closed(player: PluginPlayer, items: List<PluginItem?>, reason: String) {}

    companion object {
        const val PLAYER_CLOSED = "PlayerClosed"
        const val PLAYER_DIED = "PlayerDied"
        const val PLAYER_LEFT = "PlayerLeft"
        const val PLAYER_SPECTATING = "PlayerSpectating"
        const val SERVER_CLOSED = "ServerClosed"
        const val USER_BUSY = "UserBusy"
    }
}

enum class EquipmentSlot(val scriptName: String) {
    HEAD("Head"),
    CHEST("Chest"),
    LEGS("Legs"),
    FEET("Feet"),
    MAINHAND("Mainhand"),
    OFFHAND("Offhand"),
    ;

    companion object {
        fun named(name: String) = entries.find { it.scriptName == name }
    }
}

/** A plugin's sidebar for one player: [title] over [lines], top first, as many as [MAX_LINES]. */
data class Sidebar(val title: String, val lines: List<String>) {
    companion object {
        /** The most lines the client shows in a sidebar. */
        const val MAX_LINES = 15
    }
}

/**
 * A boss bar at the top of a player's screen: [title] over it, filled
 * [progress] out of 100, in [color], a `BossBarColor` from pink, 0, to
 * white, 7.
 */
data class BossBar(val title: String, val progress: Float, val color: Int)

/** Text for a player's screen: plain, or rawtext, as JSON, when [raw]. */
data class ScreenText(val text: String, val raw: Boolean = false)

/** How long a title takes to fade in, stays, and takes to fade out, in ticks. */
data class TitleTimes(val fadeIn: Int, val stay: Int, val fadeOut: Int)

/**
 * What plugins reach of the running server, once its world is open: the
 * players in the game, the world's blocks, and commands. The sessions are it.
 */
interface PluginServer {
    /** The players in the game. */
    val players: List<PluginPlayer>

    /** The player in the game with the entity ID [id], if there is one. */
    fun player(id: Long): PluginPlayer? = players.find { it.entityId == id }

    /** Shows everyone in the game [text]. */
    fun tellEveryone(text: Text)

    /** Runs the command [line] as the server, as the console does. */
    fun runCommand(line: String): CommandResult

    /** The name of the block at [pos] in [dimension], or null outside the world, or in a dimension it hasn't got. */
    fun blockAt(pos: BlockPos, dimension: Dimension = Dimension.OVERWORLD): String?

    /**
     * Puts the block called [name], in its default state, at [pos], for
     * everyone to see, as `/setblock` does. Throws [IllegalArgumentException]
     * for a block the game hasn't got, or a spot outside the world.
     */
    fun setBlock(pos: BlockPos, name: String, dimension: Dimension = Dimension.OVERWORLD)

    /** The world's scoreboard, whose changes the server shows players as they're made. */
    val scoreboard: Scoreboard

    /** The names of the worlds the server plays, the one players join first. */
    val worldNames: List<String> get() = emptyList()

    /**
     * Moves [player] to the world called [name], which they arrive in as
     * they left it, or new to it. Returns whether they're on their way: not
     * if they're in it already, dead, partway through another move or a
     * change of dimension, or it's full. Throws [IllegalArgumentException]
     * for a world the server doesn't play.
     */
    fun moveToWorld(player: PluginPlayer, name: String): Boolean = throw IllegalArgumentException("There's no world called $name that the server plays")

    /** Makes a [VirtualContainer] of [size] slots, from 1 to [VIRTUAL_CONTAINER_MOST], under [title], whose plugin hears of it through [listener]. */
    fun createVirtualContainer(size: Int, title: String, listener: VirtualContainerListener): VirtualContainer =
        throw UnsupportedOperationException("This server has no virtual containers")

    /** What plugins keep on the world, which it saves. */
    val dynamicProperties: DynamicProperties

    /** The most of the item called [typeId] a stack holds, or null if there's no such item. */
    fun maxAmountOf(typeId: String): Int? = 64

    /** What the server has of each kind, for Script API's `BiomeTypes`, `BlockTypes` and the rest. */
    val types: PluginTypes get() = PluginTypes()
}

/**
 * What a server has of each kind, by identifier, like `minecraft:stone`:
 * its biomes, with their tags, blocks, items, the entities it can summon,
 * effects, enchantments, with the highest level of each, and dimensions.
 */
data class PluginTypes(
    val biomes: Map<String, List<String>> = emptyMap(),
    val blocks: List<String> = emptyList(),
    val items: List<String> = emptyList(),
    val entities: List<String> = emptyList(),
    val effects: List<String> = emptyList(),
    val enchantments: Map<String, Int> = emptyMap(),
    val dimensions: List<String> = emptyList(),
)

/**
 * An item as plugins see it: its [typeId], how many, the name it was
 * given, if any, the [lore] under it, and the most a stack of it holds.
 * What plugins keep on it is [properties], by plugin: from a plugin, only
 * its own, which take the place of what it kept. Everything else the item
 * is, like its enchantments and wear, is [data], which the server made
 * and reads back.
 */
data class PluginItem(
    val typeId: String,
    val amount: Int,
    val nameTag: String? = null,
    val lore: List<String> = emptyList(),
    val maxAmount: Int = 64,
    val properties: Map<String, Map<String, JsonElement>> = emptyMap(),
    val data: String? = null,
)

/**
 * A click on a block: the [face] clicked, as Script API's `Direction`
 * names it, where on it, [faceLocation], from the block's lowest north-west
 * corner, and whether it's the press of the button, [first], rather than
 * the client trying again as it's held.
 */
data class BlockClick(val face: String, val faceLocation: Vec3, val first: Boolean)

/**
 * What happens in the server that plugins hear of, as Script API's world
 * events: each `before` one can stop what it's about, by returning false,
 * and each after one only hears of it. The sessions say each, on their own
 * thread, as it happens, and [tick] once a tick, which runs plugins' timers.
 */
interface ServerEvents {
    fun tick() {}

    /**
     * A player at the door, logged in, before the resource packs: plugins
     * that listen say so on [gate], and answer on it, letting them in or
     * turning them away. With none listening, they come in once it's sealed.
     */
    fun playerJoining(gate: JoinGate) {}
    fun playerSpawned(player: PluginPlayer, initial: Boolean) {}

    /** A player who joined has finished loading: their loading screen has closed, and they see and play in the world. */
    fun playerLoaded(player: PluginPlayer) {}
    fun playerLeaving(player: PluginPlayer) {}

    /** A player, by their [entityId] and [name], left the [world], for another or the server. */
    fun playerLeft(entityId: Long, name: String, world: String = "") {}

    /** A player about to say [message] in chat. Returns whether they may. */
    fun chatting(player: PluginPlayer, message: String): Boolean = true
    fun chatted(player: PluginPlayer, message: String) {}

    /** A player about to break [block] at [pos]. Returns whether they may. */
    fun breaking(player: PluginPlayer, pos: BlockPos, block: String): Boolean = true
    fun broke(player: PluginPlayer, pos: BlockPos, block: String) {}

    /** A player about to place [block] at [pos], where [replaced] is now. Returns whether they may. */
    fun placing(player: PluginPlayer, pos: BlockPos, block: String, replaced: String): Boolean = true
    fun placed(player: PluginPlayer, pos: BlockPos, block: String) {}

    /** A player about to go from game mode [from] to [to]. Returns whether they may. */
    fun changingGameMode(player: PluginPlayer, from: GameMode, to: GameMode): Boolean = true
    fun changedGameMode(player: PluginPlayer, from: GameMode, to: GameMode) {}

    /** A player about to click the block at [pos] with [item], or nothing, as [click] has it. Returns whether they may. */
    fun interactingWithBlock(player: PluginPlayer, pos: BlockPos, click: BlockClick, item: PluginItem?): Boolean = true

    /** A player who clicked the block at [pos], holding [before] as they did and [item] now. */
    fun interactedWithBlock(player: PluginPlayer, pos: BlockPos, click: BlockClick, before: PluginItem?, item: PluginItem?) {}

    /** A player about to use [item] in the air. Returns whether they may. */
    fun usingItem(player: PluginPlayer, item: PluginItem): Boolean = true
    fun usedItem(player: PluginPlayer, item: PluginItem) {}

    /** A player who went from holding hotbar slot [from] to [to], which has [item], or nothing. */
    fun selectedSlot(player: PluginPlayer, from: Int, to: Int, item: PluginItem?) {}

    /** A player hurt by [damage], by [cause], as Script API names it, and by [by], if another player did it. */
    fun hurt(player: PluginPlayer, damage: Float, cause: String, by: PluginPlayer?) {}

    /** A player who died of [cause], as Script API names it, by [by], if another player did it. */
    fun died(player: PluginPlayer, cause: String, by: PluginPlayer?) {}

    /** A player who pushed the button at [pos]. */
    fun pushedButton(player: PluginPlayer, pos: BlockPos) {}

    /** A player who pulled the lever at [pos], [powered] now or not. */
    fun pulledLever(player: PluginPlayer, pos: BlockPos, powered: Boolean) {}

    /** The weather in the world [world] went from [from] to [to], each "Clear", "Rain" or "Thunder". */
    fun weatherChanged(world: String, from: String, to: String) {}

    /** The weather in the world [world] about to change, as [change] has it, which plugins can change, or stop. */
    fun changingWeather(world: String, change: WeatherChange) {}

    /** A player about to be hurt by [damage], as [hurt] has it. Returns the damage they take, or null for none. */
    fun hurting(player: PluginPlayer, damage: Float, cause: String, by: PluginPlayer?): Float? = damage

    /** A player about to heal by [amount], of [cause], as Script API's `EntityHealCause` names it. Returns how much they heal, or null for not at all. */
    fun healing(player: PluginPlayer, amount: Float, cause: String): Float? = amount
    fun healed(player: PluginPlayer, amount: Float, cause: String) {}

    /** A player whose health went from [from] to [to]. */
    fun healthChanged(player: PluginPlayer, from: Float, to: Float) {}

    /** A player about to be given the effect [effect], by its name, at [amplifier], for [ticks]. Returns how long they have it, or null for not at all. */
    fun addingEffect(player: PluginPlayer, effect: String, amplifier: Int, ticks: Int): Int? = ticks
    fun addedEffect(player: PluginPlayer, effect: String, amplifier: Int, ticks: Int) {}

    /** A player who picked up [items]. */
    fun pickedUp(player: PluginPlayer, items: List<PluginItem>) {}

    /** A player who started sneaking, if [started], or stopped. */
    fun sneaking(player: PluginPlayer, started: Boolean) {}

    /**
     * A player one of Kore's movement checks, [check], caught doing
     * [detail], which [kicks] them, if it's once too often. Returns whether
     * it stands: if not, what they did is let be, and doesn't count.
     */
    fun violating(player: PluginPlayer, check: String, detail: String, kicks: Boolean): Boolean = true

    /** A player, by their [entityId] and [name], joining the [world], from outside the server or another world. */
    fun playerJoined(entityId: Long, name: String, world: String) {}

    /** A player who started breaking [block] at [pos], hitting its [face], as Script API's `Direction` names it, with [item], or nothing. */
    fun startedBreaking(player: PluginPlayer, pos: BlockPos, block: String, face: String, item: PluginItem?) {}

    /** A player about to go from [from], at [fromFeet], to [to], at [toFeet], by [how]. Returns whether they may. */
    fun changingDimension(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String): Boolean = true

    /** A player who went from [from], at [fromFeet], to [to], at [toFeet], by [how], as Script API's `PlayerDimensionChangeSource` names it. */
    fun changedDimension(player: PluginPlayer, from: Dimension, fromFeet: Vec3, to: Dimension, toFeet: Vec3, how: String) {}

    companion object {
        /** Nobody listening, as for a server without plugins. */
        val NONE = object : ServerEvents {}
    }
}

/** The most slots a virtual container has: six rows of nine, as a large chest's. */
const val VIRTUAL_CONTAINER_MOST = 54
