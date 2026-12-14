/**
 * @packageDocumentation
 * Kore's API for plugins, shaped after Script API's `@minecraft/server`, so
 * that what works there reads the same here: the same classes, events and
 * enums, by the same names and values, with Kore's own beside them.
 *
 * Kore provides this module to plugins as they run, as the game provides
 * `@minecraft/server`: this package only types it. Kore runs a plugin's
 * TypeScript as it is, stripping the types as it loads it, so a plugin
 * needs no build step; one that bundles itself should leave
 * `@kore-bds/core` out, as it would `@minecraft/server`.
 *
 * @example registerWorld.ts
 * ```typescript
 * import { Difficulty, Experiment, GameMode, Generator, system } from '@kore-bds/core';
 *
 * system.beforeEvents.startup.subscribe(({ worldRegistry }) => {
 *     worldRegistry.registerWorld('Bedrock level', {
 *         gameMode: GameMode.Survival,
 *         maxPlayers: 10,
 *         difficulty: Difficulty.Peaceful,
 *         generator: Generator.Flat,
 *         experiments: [Experiment.GameTest],
 *     });
 * });
 * ```
 */

/**
 * The game's difficulty levels, by the same values as Script API's
 * `Difficulty`.
 */
export enum Difficulty {
    /**
     * Hostile mobs spawn, and do little damage.
     */
    Easy = 'Easy',
    /**
     * Hostile mobs do the most damage, and hunger can starve a player to death.
     */
    Hard = 'Hard',
    /**
     * Hostile mobs spawn, and do the game's usual damage.
     */
    Normal = 'Normal',
    /**
     * No hostile mobs, health comes back by itself, and nobody goes hungry.
     */
    Peaceful = 'Peaceful',
}

/**
 * The game's experiments a world can have on, by the names its level.dat
 * gives them. They can't be turned off in the game once a world is made.
 * Any other experiment's level.dat name can be given as text.
 */
export enum Experiment {
    /** Beta APIs: the `-beta` versions of Script API's modules. */
    GameTest = 'gametest',
    /** Upcoming Creator Features: actor properties and adjustable fog. */
    UpcomingCreatorFeatures = 'upcoming_creator_features',
    /** Experimental Creator Camera Features. */
    CreatorCameras = 'experimental_creator_cameras',
    /** Villager Trade Rebalancing. */
    VillagerTradesRebalance = 'villager_trades_rebalance',
    /** Off-hand Parity: players use what's in their off-hand, as in Java, and swap it with their hand by a key. */
    OffhandParity = 'offhand_parity',
}

/**
 * The game's flat world presets, by the names the game gives them as it
 * offers them for a new world.
 */
export enum FlatPreset {
    /**
     * Grass on three layers of dirt and two of cobblestone, with no bedrock beneath.
     */
    BottomlessPit = 'Bottomless Pit',
    /**
     * Grass on two layers of dirt and bedrock: the game's default flat world.
     */
    ClassicFlat = 'Classic Flat',
    /**
     * Eight layers of sand on sandstone, stone and bedrock, in a desert.
     */
    Desert = 'Desert',
    /**
     * Grass on three layers of dirt and 59 of stone, as deep as the overworld's ground.
     */
    Overworld = 'Overworld',
    /**
     * 116 layers of sandstone on stone and bedrock, a flat floor for building redstone on.
     */
    RedstoneReady = 'Redstone Ready',
    /**
     * Snow on grass, dirt and 59 layers of stone, in a snowy biome.
     */
    SnowyKingdom = 'Snowy Kingdom',
    /**
     * Nothing but air, and a small platform of stone where players start.
     */
    TheVoid = 'The Void',
    /**
     * Grass on five layers of dirt and 230 of stone, for digging through.
     */
    TunnellersDream = "Tunneller's Dream",
    /**
     * 90 layers of water on gravel, dirt, stone and deepslate, in a deep ocean.
     */
    WaterWorld = 'Water World',
}

/**
 * The game modes a world can have, by the same values as Script API's
 * `GameMode`.
 */
export enum GameMode {
    /**
     * Players can't break or place blocks, but can use what's in the world.
     */
    Adventure = 'Adventure',
    /**
     * Players fly, can't be hurt, have every item, and break blocks at once.
     */
    Creative = 'Creative',
    /**
     * Players fly through blocks, unseen, and can't change anything.
     */
    Spectator = 'Spectator',
    /**
     * Players gather what they need, get hurt and hungry, and can die.
     */
    Survival = 'Survival',
}

/**
 * How a new world's terrain is made.
 */
export enum Generator {
    /**
     * Worlds that go on for ever, with hills, caves and oceans. Kore can't
     * make these yet, and makes a classic flat world instead.
     */
    Default = 'Default',
    /**
     * A superflat world, of {@link WorldOptions.flatPreset}.
     */
    Flat = 'Flat',
    /**
     * Nothing but air, with a stone platform to start on: the flat preset
     * The Void.
     */
    Void = 'Void',
}

/**
 * The game's systems Kore runs in a world, each on unless switched off.
 * Off, a system doesn't run at all in that world, and its blocks do
 * nothing. What the game's own rules switch off, like the weather or
 * blocks' drops, the game rules do.
 */
export interface WorldFeatures {
    /**
     * Power, and all it works: dust, torches, repeaters, comparators,
     * observers, lamps, pistons, pressure plates and daylight detectors.
     */
    redstone?: boolean;
    /**
     * Water and lava flowing, and what they make where they meet.
     */
    liquids?: boolean;
    /**
     * Sand, gravel, anvils and the like falling with nothing under them.
     */
    fallingBlocks?: boolean;
    /**
     * Random ticks, bone meal, trampling farmland, and snow and ice forming.
     */
    growth?: boolean;
    /**
     * Furnaces, brewing stands, hoppers, dispensers, droppers, crafters and
     * beacons working.
     */
    machines?: boolean;
    /**
     * Players being hurt, and healing again over time.
     */
    damage?: boolean;
    /**
     * The food bar going down, and starving players once it's empty.
     */
    hunger?: boolean;
    /**
     * Eating and drinking filling the food bar, and what food, potions and
     * milk give.
     */
    food?: boolean;
    /**
     * Players hitting each other.
     */
    combat?: boolean;
    /**
     * Throwing and shooting, and what's thrown and shot hitting.
     */
    projectiles?: boolean;
    /**
     * Mobs. Off, there are none, and spawn eggs do nothing.
     */
    mobs?: boolean;
}

/**
 * What a world starts with, as a plugin registers it. Each left out
 * keeps what it would be otherwise: what server.properties says for a new
 * world, or what a world made before already has.
 *
 * A world's config.json, in its folder, has the last word: what's
 * registered is what a world without one starts from, and what its
 * config.json is missing. The seed, generator, flat preset and biome only
 * matter as the world is made.
 */
export interface WorldOptions {
    /**
     * @remarks
     * The game mode new players start in.
     */
    gameMode?: GameMode;
    /**
     * @remarks
     * How hard the game is.
     */
    difficulty?: Difficulty;
    /**
     * @remarks
     * The most players in the world at once, above 0. Left out, as many as
     * the server takes.
     */
    maxPlayers?: number;
    /**
     * @remarks
     * The seed the world is made from: a number, or text, as the game takes
     * a seed typed in. Left out, a random one. As text, any seed fits, where
     * a number past 2^53 loses its last digits.
     */
    seed?: number | string;
    /**
     * @remarks
     * How the world's terrain is made.
     */
    generator?: Generator;
    /**
     * @remarks
     * The preset a world of {@link Generator.Flat} is made from.
     */
    flatPreset?: FlatPreset;
    /**
     * @remarks
     * The biome the world is in, by its identifier, as
     * `minecraft:cherry_grove`, or without the namespace. Left out, its
     * flat preset's.
     */
    biome?: string;
    /**
     * @remarks
     * The game's experiments the world has on.
     */
    experiments?: (Experiment | string)[];
    /**
     * @remarks
     * The plugins that run in this world, by the IDs their plugin.json
     * gives them. Left out, or empty, every plugin does. Each world runs a
     * copy of its own of each plugin, whose `world` is that world: its
     * players, blocks, scoreboard, chat and commands. A player moving
     * between worlds leaves one world's plugins, who hear `playerLeave`, and
     * joins the other's, who hear `playerSpawn`, as an initial spawn.
     */
    plugins?: string[];
    /**
     * @remarks
     * The game's systems Kore runs in this world. Those left out stay on.
     */
    features?: WorldFeatures;
    /**
     * @remarks
     * The world whose save this world keeps its players in, by name. Worlds
     * that keep them in one save share each player's inventory, experience,
     * health and game mode, and a player moved between them arrives at the
     * new world's spawn. Left out, the world keeps its own, and a player
     * moved to it arrives as they last left it, or new to it.
     */
    playersFrom?: string;
}

/**
 * Registers the worlds the server has, each with the settings it starts
 * with, as Script API's `DimensionRegistry` registers custom dimensions.
 * Worlds can only be registered during the startup event.
 */
export class WorldRegistry {
    private constructor();
    /**
     * @remarks
     * Registers the world called `name`, to start with `options`. Must be
     * called during the startup event. Kore plays every world registered,
     * besides the one server.properties names in level-name, which players
     * join, and `@kore-bds/admin`'s `server.transferPlayer` moves them
     * between. A world no longer registered stays in its folder, unplayed,
     * till it's registered again.
     *
     * @param name
     * The world's name, and its folder in the worlds folder. It can't be
     * empty, or have any of `\ / : * ? " < > |` in it.
     * @param options
     * What the world starts with.
     * @throws This function can throw errors.
     *
     * {@link WorldAlreadyRegisteredError}
     *
     * {@link WorldInvalidRegistryError}
     *
     * {@link WorldNameError}
     *
     * {@link WorldOptionsError}
     */
    registerWorld(name: string, options?: WorldOptions): void;
}

/**
 * Who may run a command, or a subcommand, by the same names as Script API's
 * `CommandPermissionLevel`.
 */
export enum CommandPermissionLevel {
    /**
     * Every player.
     */
    Any = 'Any',
    /**
     * Command blocks, and operators.
     */
    GameDirectors = 'GameDirectors',
    /**
     * Operators.
     */
    Admin = 'Admin',
    /**
     * The host of a world played over LAN or Realms. On Kore, between operators and the console.
     */
    Host = 'Host',
    /**
     * The server's console.
     */
    Owner = 'Owner',
}

/**
 * What a command's parameter takes, by the same names as Script API's
 * `CustomCommandParamType`, and Kore's own: `Message`, `Json` and
 * `BlockLocation`.
 */
export enum CommandParamType {
    /**
     * `true` or `false`, given as a `boolean`.
     */
    Boolean = 'Boolean',
    /**
     * A whole number.
     */
    Integer = 'Integer',
    /**
     * A number.
     */
    Float = 'Float',
    /**
     * One word, or several in quotes.
     */
    String = 'String',
    /**
     * Players, by name or a selector like `@a`, given as `Player[]`. Plugins
     * only have players so far, so it picks those.
     */
    EntitySelector = 'EntitySelector',
    /**
     * Players, by name or a selector like `@a`, given as `Player[]`. A
     * selector that picks no one fails the command, as the game's do.
     */
    PlayerSelector = 'PlayerSelector',
    /**
     * A point, by three coordinates, which can be relative with `~` and
     * `^`, given as a {@link Vector3}.
     */
    Location = 'Location',
    /**
     * A block's type, which the client completes, given as a
     * {@link BlockType}.
     */
    BlockType = 'BlockType',
    /**
     * An item's type, which the client completes, given as an
     * {@link ItemType}.
     */
    ItemType = 'ItemType',
    /**
     * One of an enum's values, by the `enumName` of an enum registered with
     * {@link CommandRegistry.registerEnum}, given as a `string`.
     */
    Enum = 'Enum',
    /**
     * An entity's type, which the client completes, given as an
     * {@link EntityType}.
     */
    EntityType = 'EntityType',
    /**
     * Kore's own: the rest of the line, as `/say` takes it. It must be the
     * last parameter, with no subcommand after it.
     */
    Message = 'Message',
    /**
     * Kore's own: JSON, the rest of the line, like the rawtext `/tellraw`
     * takes, given parsed. It must be the last parameter, with no subcommand
     * after it.
     */
    Json = 'Json',
    /**
     * Kore's own: a block, by three whole coordinates, which can be relative,
     * as `/setblock` takes it, given as a {@link Vector3} of whole numbers.
     */
    BlockLocation = 'BlockLocation',
}

/**
 * Whether a command worked, as Script API's `CustomCommandStatus`.
 */
export enum CommandStatus {
    /**
     * It worked: its message shows in grey.
     */
    Success = 'Success',
    /**
     * It didn't: its message shows in red.
     */
    Failure = 'Failure',
}

/**
 * What ran a command.
 */
export enum CommandSource {
    /**
     * A player, who is the origin's `sourceEntity`.
     */
    Entity = 'Entity',
    /**
     * The server's console, or a plugin.
     */
    Server = 'Server',
}

/**
 * Why a command, or an enum, couldn't be registered.
 */
export enum CommandErrorReason {
    /**
     * A command or an enum already has that name.
     */
    AlreadyRegistered = 'AlreadyRegistered',
    /**
     * An `Enum` parameter has no `enumName`, or names an enum that isn't
     * registered yet.
     */
    EnumDependencyMissing = 'EnumDependencyMissing',
    /**
     * An enum has no values, or values that aren't lowercase words.
     */
    InvalidEnum = 'InvalidEnum',
    /**
     * A name, description, permission level or `cheatsRequired` isn't one a
     * command can have.
     */
    InvalidName = 'InvalidName',
    /**
     * A parameter has a name or type it can't have, a name already on the way
     * to it, or comes after one that takes the rest of the line.
     */
    InvalidParameter = 'InvalidParameter',
    /**
     * A subcommand isn't one word, or has a name already on the way to it.
     */
    InvalidSubcommand = 'InvalidSubcommand',
    /**
     * A command, or subcommand, has neither a callback nor subcommands.
     */
    MissingCallback = 'MissingCallback',
    /**
     * A command's, or enum's, name has no namespace, like `kore:`.
     */
    NamespaceRequired = 'NamespaceRequired',
    /**
     * It was registered after the startup event.
     */
    RegistryReadOnly = 'RegistryReadOnly',
}

/**
 * One of a command's parameters.
 */
export interface CommandParameter {
    /**
     * @remarks
     * Its name, as the client shows it. No two parameters or subcommands on
     * the way to a callback can share a name.
     */
    name: string;
    /**
     * @remarks
     * What it takes, and so what it gives the callback.
     */
    type: CommandParamType;
    /**
     * @remarks
     * For an `Enum` parameter, the name of the enum it takes, registered
     * first with {@link CommandRegistry.registerEnum}.
     */
    enumName?: string;
}

/**
 * The value a parameter of type `T` gives a callback.
 */
export type CommandParamValue<T extends CommandParamType> = T extends CommandParamType.Boolean
    ? boolean
    : T extends CommandParamType.Integer | CommandParamType.Float
      ? number
      : T extends CommandParamType.String | CommandParamType.Message | CommandParamType.Enum
        ? string
        : T extends CommandParamType.EntitySelector | CommandParamType.PlayerSelector
          ? Player[]
          : T extends CommandParamType.Location | CommandParamType.BlockLocation
            ? Vector3
            : T extends CommandParamType.BlockType
              ? BlockType
              : T extends CommandParamType.ItemType
                ? ItemType
                : T extends CommandParamType.EntityType
                  ? EntityType
                  : unknown;

/**
 * The values a list of parameters gives a callback, in order.
 */
export type CommandParamValues<P extends readonly CommandParameter[]> = {
    -readonly [K in keyof P]: P[K] extends CommandParameter ? CommandParamValue<P[K]['type']> : never;
};

/**
 * The values a list of optional parameters gives a callback, in order:
 * `undefined` for each left out.
 */
export type OptionalCommandParamValues<P extends readonly CommandParameter[]> = {
    -readonly [K in keyof P]?: P[K] extends CommandParameter ? CommandParamValue<P[K]['type']> | undefined : never;
};

/**
 * What ran a command, as Script API's `CustomCommandOrigin`.
 */
export interface CommandOrigin {
    /**
     * @remarks
     * Whether a player ran it, or the server's console or a plugin did.
     */
    readonly sourceType: CommandSource;
    /**
     * @remarks
     * The player who ran it, if a player did.
     */
    readonly sourceEntity?: Player;
}

/**
 * What a command's callback returns: whether it worked, and what to tell
 * whoever ran it, grey if it worked and red if not. Returning nothing is
 * success, saying nothing. A callback that throws fails, saying the error's
 * message, and the console logs where it was.
 */
export interface CommandResponse {
    /**
     * @remarks
     * Whether it worked.
     */
    status: CommandStatus;
    /**
     * @remarks
     * What whoever ran it is told. Left out, they're told nothing.
     */
    message?: string;
}

/**
 * A command's callback: whoever ran it, then the values of the parameters on
 * the way to it, in order, those of the command's own first.
 */
export type CommandCallback<A extends unknown[] = any[]> = (origin: CommandOrigin, ...args: A) => CommandResponse | void;

/**
 * What a command and its subcommands share: the parameters it takes, its
 * subcommands, and who may run it.
 */
interface CommandShape {
    /**
     * @remarks
     * Who may run it. A subcommand left without one has its parent's; a
     * command, `Any`.
     */
    permissionLevel?: CommandPermissionLevel;
    /**
     * @remarks
     * Whether it's a cheat, which a world without cheats refuses players. A
     * subcommand left without it has its parent's; a command is one unless it
     * says, as in Script API.
     */
    cheatsRequired?: boolean;
    /**
     * @remarks
     * The parameters it must be given, before any subcommand.
     */
    mandatoryParameters?: readonly CommandParameter[];
    /**
     * @remarks
     * The parameters it can be given, after those it must be, when it runs as
     * it is. A subcommand's word is tried before them.
     */
    optionalParameters?: readonly CommandParameter[];
    /**
     * @remarks
     * Its subcommands, each a word after its mandatory parameters, which can
     * have subcommands of their own, as `/camera` does.
     */
    subcommands?: readonly SubcommandDefinition[];
}

/**
 * A command to register, with {@link CommandRegistry.registerCommand}.
 */
export interface CommandDefinition extends CommandShape {
    /**
     * @remarks
     * Its name, with a namespace, like `kore:warp`: lowercase letters, digits
     * and `_`. It goes by its name without the namespace too, `/warp`,
     * unless the game, Kore or a plugin before has that name.
     */
    name: string;
    /**
     * @remarks
     * What it does, as `/help` and the client show.
     */
    description: string;
}

/**
 * A subcommand of a command, or of another subcommand: a word, then its own
 * parameters, subcommands and callback.
 */
export interface SubcommandDefinition extends CommandShape {
    /**
     * @remarks
     * The word that picks it: lowercase letters, digits and `_`.
     */
    name: string;
    /**
     * @remarks
     * What runs when it's run as it is, given the values of every parameter
     * on the way to it. A subcommand needs a callback, subcommands, or both.
     */
    callback?: CommandCallback;
}

/**
 * Registers plugins' commands, and the enums their parameters take, as Script
 * API's `CustomCommandRegistry`. Commands can only be registered during the
 * startup event: players' clients have the commands the server started
 * with, so one a reload changes waits for a restart.
 */
export class CommandRegistry {
    private constructor();
    /**
     * @remarks
     * Registers the command `definition` describes. `callback` runs when it's
     * run as it is; its subcommands have their own. A command needs a
     * callback, subcommands, or both.
     *
     * @param definition
     * The command: its name, description, who may run it, its parameters and
     * its subcommands.
     * @param callback
     * What runs when it's run as it is, given whoever ran it, then the values
     * of its parameters, typed by what they take.
     * @throws {@link CommandError}
     */
    registerCommand<const M extends readonly CommandParameter[] = [], const O extends readonly CommandParameter[] = []>(
        definition: CommandDefinition & { mandatoryParameters?: M; optionalParameters?: O },
        callback?: CommandCallback<[...CommandParamValues<M>, ...OptionalCommandParamValues<O>]>,
    ): void;
    /**
     * @remarks
     * Registers the enum `name`, with a namespace, like `kore:preset`, for
     * `Enum` parameters to take, by its name. Any plugin's commands can take
     * it.
     *
     * @param values
     * Its values, lowercase words, as the client takes them.
     * @throws {@link CommandError}
     */
    registerEnum(name: string, values: string[]): void;
}

/**
 * Thrown by {@link CommandRegistry} for a command or enum that can't be
 * registered.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class CommandError extends Error {
    private constructor();
    /**
     * @remarks
     * Why it couldn't be registered.
     */
    readonly reason: CommandErrorReason;
}

/**
 * Fires once as the server starts, before it opens any world, when worlds
 * and commands are registered. A plugin reloaded has it fire again, for its
 * commands to run with its new code: the worlds it registers then are let
 * be, as they're set until the server restarts.
 */
export class StartupEvent {
    private constructor();
    /**
     * @remarks
     * Registers the worlds the server has.
     */
    readonly worldRegistry: WorldRegistry;
    /**
     * @remarks
     * Registers the plugin's commands.
     */
    readonly commandRegistry: CommandRegistry;
}

/**
 * Subscribes to the startup event, which fires once as the server starts.
 */
export class StartupBeforeEventSignal {
    private constructor();
    /**
     * @remarks
     * Adds a callback that's called as the server starts.
     *
     * @returns
     * The callback, to unsubscribe with.
     */
    subscribe(callback: (arg0: StartupEvent) => void): (arg0: StartupEvent) => void;
    /**
     * @remarks
     * Removes a callback from being called as the server starts.
     */
    unsubscribe(callback: (arg0: StartupEvent) => void): void;
}

/**
 * A set of events that fire before something happens, as Script API's
 * `SystemBeforeEvents`.
 */
export class SystemBeforeEvents {
    private constructor();
    /**
     * @remarks
     * Fires once as the server starts, before it opens any world.
     */
    readonly startup: StartupBeforeEventSignal;
}

/**
 * The server itself, as Script API's `System`.
 */
export class System {
    private constructor();
    /**
     * @remarks
     * The events that fire before something happens.
     */
    readonly beforeEvents: SystemBeforeEvents;
    /**
     * @remarks
     * The ticks since the world opened, 20 a second.
     */
    readonly currentTick: number;
    /**
     * @remarks
     * Runs `callback` on the next tick.
     *
     * @returns
     * The run's ID, for {@link System.clearRun}.
     */
    run(callback: () => void): number;
    /**
     * @remarks
     * Runs `callback` once, `tickDelay` ticks from now, or the next tick.
     */
    runTimeout(callback: () => void, tickDelay?: number): number;
    /**
     * @remarks
     * Runs `callback` every `tickInterval` ticks, every tick if left out,
     * until it's cleared.
     */
    runInterval(callback: () => void, tickInterval?: number): number;
    /**
     * @remarks
     * Stops the run `runId`, before it comes again.
     */
    clearRun(runId: number): void;
    /**
     * @remarks
     * Runs `generator` a slice of each tick, starting on the next: each
     * `yield` is a point it can stop at until the next tick, so long work,
     * like building something big, doesn't hold the server up. The jobs of a
     * plugin share 4 milliseconds a tick, and each steps at least once a
     * tick. A job that throws is logged, and stops. It's typed as an
     * `Iterator`, which every generator is, as Kore's world
     * {@link Generator} enum has the name `Generator` here.
     *
     * @example
     * ```ts
     * function* pillar(dimension: Dimension, x: number, z: number) {
     *     for (let y = -60; y < 100; y++) {
     *         dimension.getBlock({ x, y, z })?.setType('minecraft:stone');
     *         yield;
     *     }
     * }
     * system.runJob(pillar(world.getDimension('overworld'), 0, 0));
     * ```
     *
     * @returns
     * The job's ID, for {@link System.clearJob}.
     *
     * @throws
     * A `TypeError` for what isn't a generator.
     */
    runJob(generator: Iterator<void, void, void>): number;
    /**
     * @remarks
     * Stops the job `jobId`, from {@link System.runJob}, before its next step.
     */
    clearJob(jobId: number): void;
    /**
     * @remarks
     * A promise that resolves `ticks` ticks from now, to wait in an `async`
     * function. There are 20 ticks a second.
     *
     * @example
     * ```ts
     * player.sendMessage('Teleporting in 3 seconds...');
     * await system.waitTicks(60);
     * player.teleport({ x: 0, y: 64, z: 0 });
     * ```
     *
     * @param ticks
     * How many ticks to wait: at least 1.
     *
     * @throws
     * A `TypeError` for fewer than 1 tick.
     */
    waitTicks(ticks: number): Promise<void>;
}

/**
 * A point, or a direction, in the world.
 */
export interface Vector3 {
    /**
     * @remarks
     * East, or west for less.
     */
    x: number;
    /**
     * @remarks
     * Up, or down for less.
     */
    y: number;
    /**
     * @remarks
     * South, or north for less.
     */
    z: number;
}

/**
 * A rotation: `x` is the pitch, looking up and down, and `y` the yaw,
 * turning around, in degrees.
 */
export interface Vector2 {
    /**
     * @remarks
     * The pitch: -90 looking straight up, 90 straight down.
     */
    x: number;
    /**
     * @remarks
     * The yaw: 0 facing south, 90 west, 180 north and -90 east.
     */
    y: number;
}

/**
 * A message as `/tellraw` writes it, which the client puts together itself:
 * text, a translation with what goes in it, or a list of those.
 */
export interface RawMessage {
    /**
     * @remarks
     * Messages put one after another.
     */
    rawtext?: RawMessage[];
    /**
     * @remarks
     * Text, shown as it is.
     */
    text?: string;
    /**
     * @remarks
     * The key of a line in the player's language, like `item.diamond.name`, which their client translates.
     */
    translate?: string;
    /**
     * @remarks
     * What goes into the translation's `%s`s, in order.
     */
    with?: string[] | RawMessage;
}

/**
 * What a command did.
 */
export interface CommandResult {
    /**
     * @remarks
     * How many things it worked on, which is none when it failed.
     */
    readonly successCount: number;
}

/**
 * How a player is teleported.
 */
export interface TeleportOptions {
    /**
     * @remarks
     * The way they look once there. Left out, they look as they did.
     */
    rotation?: Vector2;
}

/**
 * A kind of block, by the game's name for it.
 */
export class BlockType {
    private constructor();
    /**
     * @remarks
     * The game's name for it, like `minecraft:stone`.
     */
    readonly id: string;
}

/**
 * A kind of item, by the game's name for it.
 */
export class ItemType {
    private constructor();
    /**
     * @remarks
     * The game's name for it, like `minecraft:diamond`.
     */
    readonly id: string;
}

/**
 * A kind of entity, by the game's name for it.
 */
export class EntityType {
    private constructor();
    /**
     * @remarks
     * The game's name for it, like `minecraft:cow`.
     */
    readonly id: string;
}

/**
 * A biome, as Script API's `BiomeType`.
 */
export class BiomeType {
    private constructor();
    /**
     * @remarks
     * Its identifier, like `minecraft:plains`.
     */
    readonly id: string;
    /**
     * @remarks
     * Its tags, like `forest`, `cold` or `overworld`.
     */
    getTags(): string[];
    /**
     * @remarks
     * Whether it has every one of `tags`.
     *
     * @throws `TypeError`
     * For anything but a list.
     */
    hasTags(tags: string[]): boolean;
}

/**
 * An effect, as Script API's `EffectType`.
 */
export class EffectType {
    private constructor();
    /**
     * @remarks
     * Its identifier, like `minecraft:speed`.
     */
    getName(): string;
}

/**
 * An enchantment, as Script API's `EnchantmentType`.
 */
export class EnchantmentType {
    private constructor();
    /**
     * @remarks
     * Its identifier, like `minecraft:sharpness`.
     */
    readonly id: string;
    /**
     * @remarks
     * The highest level it goes to in the game, like 5 for Sharpness.
     */
    readonly maxLevel: number;
}

/**
 * A dimension, as Script API's `DimensionType`.
 */
export class DimensionType {
    private constructor();
    /**
     * @remarks
     * Its identifier, like `minecraft:overworld`.
     */
    readonly typeId: string;
}

/**
 * The biomes the server has, as Script API's `BiomeTypes`. Like the rest
 * of these registries, it reaches the server, so it throws at startup,
 * before the world opens. The game's identifiers, to complete in your
 * editor, are `@kore-bds/vanilla-data`'s.
 */
export class BiomeTypes {
    private constructor();
    /**
     * @remarks
     * The biome `typeName` names, with or without `minecraft:`, or undefined
     * if the server has none such.
     *
     * @example
     * ```ts
     * BiomeTypes.get('plains')?.hasTags(['plains']); // true
     * ```
     */
    static get(typeName: string): BiomeType | undefined;
    /**
     * @remarks
     * Every biome the server has.
     */
    static getAll(): BiomeType[];
}

/**
 * The blocks the server has, as Script API's `BlockTypes`.
 */
export class BlockTypes {
    private constructor();
    /**
     * @remarks
     * The block `typeName` names, with or without `minecraft:`, or undefined
     * if the server has none such.
     */
    static get(typeName: string): BlockType | undefined;
    /**
     * @remarks
     * Every block the server has.
     */
    static getAll(): BlockType[];
}

/**
 * The items the server has, as Script API's `ItemTypes`.
 */
export class ItemTypes {
    private constructor();
    /**
     * @remarks
     * The item `itemId` names, with or without `minecraft:`, or undefined if
     * the server has none such.
     *
     * @example
     * ```ts
     * // Whether a name a player typed is an item.
     * if (!ItemTypes.get(typed)) player.sendMessage(`There's no item called ${typed}`);
     * ```
     */
    static get(itemId: string): ItemType | undefined;
    /**
     * @remarks
     * Every item the server has.
     */
    static getAll(): ItemType[];
}

/**
 * The entities the server has, as Script API's `EntityTypes`: Kore's are
 * the mobs `/summon` makes, and players.
 */
export class EntityTypes {
    private constructor();
    /**
     * @remarks
     * The entity `identifier` names, with or without `minecraft:`, or
     * undefined if the server has none such.
     */
    static get(identifier: string): EntityType | undefined;
    /**
     * @remarks
     * Every entity the server has.
     */
    static getAll(): EntityType[];
}

/**
 * The effects the server has, as Script API's `EffectTypes`.
 */
export class EffectTypes {
    private constructor();
    /**
     * @remarks
     * The effect `identifier` names, with or without `minecraft:`, or
     * undefined if the server has none such.
     */
    static get(identifier: string): EffectType | undefined;
    /**
     * @remarks
     * Every effect the server has.
     */
    static getAll(): EffectType[];
}

/**
 * The enchantments the server has, as Script API's `EnchantmentTypes`.
 */
export class EnchantmentTypes {
    private constructor();
    /**
     * @remarks
     * The enchantment `enchantmentId` names, with or without `minecraft:`,
     * or undefined if the server has none such.
     */
    static get(enchantmentId: string): EnchantmentType | undefined;
    /**
     * @remarks
     * Every enchantment the server has.
     */
    static getAll(): EnchantmentType[];
}

/**
 * The dimensions there are, as Script API's `DimensionTypes`: the
 * overworld, the Nether and the End.
 */
export class DimensionTypes {
    private constructor();
    /**
     * @remarks
     * The dimension `dimensionTypeId` names, with or without `minecraft:`,
     * or undefined for none such.
     */
    static get(dimensionTypeId: string): DimensionType | undefined;
    /**
     * @remarks
     * Every dimension there is.
     */
    static getAll(): DimensionType[];
}

/**
 * An effect given to a player, as Script API's `Effect`.
 */
export class Effect {
    private constructor();
    /**
     * @remarks
     * Which effect, like `minecraft:speed`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * How strong, 0 for level I.
     */
    readonly amplifier: number;
    /**
     * @remarks
     * How long it was given for, in ticks, or -1 for ever.
     */
    readonly duration: number;
}

/**
 * A value a plugin can keep as a dynamic property: true or false, a
 * number, text, or a {@link Vector3}.
 */
export type DynamicPropertyValue = boolean | number | string | Vector3;

/**
 * Some of an item, as Script API's `ItemStack`: what it is, how many, its
 * name, the lore under it, and what the plugin keeps on it. Events and
 * containers give copies, so changing one changes no one's items until
 * it's put back somewhere. What else an item is, like its enchantments and
 * wear, it keeps as it goes back.
 */
export class ItemStack {
    /**
     * @remarks
     * Some of the item `itemType` names, `amount` of it.
     *
     * @param itemType
     * The item, by its name, like `diamond` or `minecraft:diamond`, or its
     * {@link ItemType}.
     * @param amount
     * How many, 1 to 255, cut down to the most a stack of it holds. One, if
     * left out.
     * @throws {@link ArgumentOutOfBoundsError}
     * For an amount outside 1 to 255.
     * @throws `TypeError`
     * For an item there's no such, once the world's open.
     */
    constructor(itemType: ItemType | string, amount?: number);
    /**
     * @remarks
     * The kind of item it is.
     */
    readonly type: ItemType;
    /**
     * @remarks
     * The game's name for the item, like `minecraft:diamond`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * How many. Set from 1 to 255, it's cut down to {@link maxAmount}.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * When set outside 1 to 255.
     */
    amount: number;
    /**
     * @remarks
     * The most a stack of it holds: 64 for most items, 16 for some, like
     * ender pearls, and 1 for tools and armour.
     */
    readonly maxAmount: number;
    /**
     * @remarks
     * Whether a stack of it holds more than one.
     */
    readonly isStackable: boolean;
    /**
     * @remarks
     * The name it was given, as on an anvil, or undefined for none.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * When set longer than 255 characters.
     */
    nameTag?: string;
    /**
     * @remarks
     * A copy of it.
     */
    clone(): ItemStack;
    /**
     * @remarks
     * The lines of text under its name.
     */
    getLore(): string[];
    /**
     * @remarks
     * Puts `loreList` under its name, in place of what was there, or with
     * undefined, takes it away. Kore takes plain text, at most 100 lines of
     * at most 255 characters each; Script API's rawtext lines it doesn't.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For more lines, or longer ones.
     * @throws `TypeError`
     * For anything but a list of text.
     */
    setLore(loreList?: string[]): void;
    /**
     * @remarks
     * Whether `itemStack` is the same item as this, with the same name, lore
     * and dynamic properties, so the two could share a slot. An item that
     * doesn't stack stacks with nothing.
     */
    isStackableWith(itemStack: ItemStack): boolean;
    /**
     * @remarks
     * Whether it's the item called `itemName`, with or without `minecraft:`.
     */
    matches(itemName: string): boolean;
    /**
     * @remarks
     * What the plugin keeps on it as `identifier`, or undefined for nothing.
     * Each plugin's are its own: it never sees another's.
     */
    getDynamicProperty(identifier: string): DynamicPropertyValue | undefined;
    /**
     * @remarks
     * The identifiers of what the plugin keeps on it.
     */
    getDynamicPropertyIds(): string[];
    /**
     * @remarks
     * How many bytes what the plugin keeps on it takes, as UTF-8 JSON.
     */
    getDynamicPropertyTotalByteCount(): number;
    /**
     * @remarks
     * Keeps `value` on it as `identifier`, or with undefined, takes it away.
     * It goes with the item wherever it's put, and saves with it; clients
     * are never sent it.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For an identifier, or text, longer than 32767 characters.
     * @throws `TypeError`
     * For an empty identifier, or a value that isn't true or false, a
     * finite number, text or a Vector3.
     */
    setDynamicProperty(identifier: string, value?: DynamicPropertyValue): void;
    /**
     * @remarks
     * Keeps each of `values` on it, by its identifier, as
     * {@link setDynamicProperty} does.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * @throws `TypeError`
     */
    setDynamicProperties(values: Record<string, DynamicPropertyValue | undefined>): void;
    /**
     * @remarks
     * Takes away everything the plugin keeps on it.
     */
    clearDynamicProperties(): void;
}

/**
 * A kind of block, as a block in the world is one of.
 */
export class BlockPermutation {
    private constructor();
    /**
     * @remarks
     * Which block it is.
     */
    readonly type: BlockType;
    /**
     * @remarks
     * The kind of block called `blockName`, with or without `minecraft:`.
     */
    static resolve(blockName: string): BlockPermutation;
    /**
     * @remarks
     * Whether it's the block called `blockName`.
     */
    matches(blockName: string): boolean;
}

/**
 * A block in the world, by where it is. What it is reads the world as it's
 * asked, so it's what's there now.
 */
export class Block {
    private constructor();
    /**
     * @remarks
     * Its x coordinate.
     */
    readonly x: number;
    /**
     * @remarks
     * Its y coordinate, its height.
     */
    readonly y: number;
    /**
     * @remarks
     * Its z coordinate.
     */
    readonly z: number;
    /**
     * @remarks
     * Where it is, as whole coordinates.
     */
    readonly location: Vector3;
    /**
     * @remarks
     * The dimension it's in.
     */
    readonly dimension: Dimension;
    /**
     * @remarks
     * Whether it's in the world.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * The game's name for the block there now.
     *
     * @throws {@link LocationOutOfWorldBoundariesError}
     */
    readonly typeId: string;
    /**
     * @remarks
     * Whether there's nothing there, air.
     *
     * @throws {@link LocationOutOfWorldBoundariesError}
     */
    readonly isAir: boolean;
    /**
     * @remarks
     * The kind of block there now.
     *
     * @throws {@link LocationOutOfWorldBoundariesError}
     */
    readonly permutation: BlockPermutation;
    /**
     * @remarks
     * Makes it the block `blockType` names, as `/setblock` would, for
     * everyone to see.
     *
     * @throws
     * An `Error` for a block the game doesn't have, and
     * {@link LocationOutOfWorldBoundariesError} outside the world.
     */
    setType(blockType: BlockType | string): void;
    /**
     * @remarks
     * Makes it the kind of block `permutation` is, as {@link Block.setType} does.
     */
    setPermutation(permutation: BlockPermutation): void;
}

/**
 * One of the world's dimensions: the overworld, the Nether or the End.
 * Each is one object, so two can be compared with `===`.
 */
export class Dimension {
    private constructor();
    /**
     * @remarks
     * `minecraft:overworld`, `minecraft:nether` or `minecraft:the_end`.
     */
    readonly id: string;
    /**
     * @remarks
     * The block at `location`, or `undefined` outside the dimension, or
     * in one the world hasn't got.
     */
    getBlock(location: Vector3): Block | undefined;
    /**
     * @remarks
     * The players in it.
     */
    getPlayers(): Player[];
    /**
     * @remarks
     * Runs `commandString` as the server, as the console does, from the
     * overworld's spawn, whichever dimension it's run on.
     */
    runCommand(commandString: string): CommandResult;
}

/**
 * The six ways a block faces, as a click on one says which face it was, by
 * the same values as Script API's `Direction`.
 */
export enum Direction {
    /**
     * @remarks
     * Its bottom.
     */
    Down = 'Down',
    /**
     * @remarks
     * Its side facing east, towards positive x.
     */
    East = 'East',
    /**
     * @remarks
     * Its side facing north, towards negative z.
     */
    North = 'North',
    /**
     * @remarks
     * Its side facing south, towards positive z.
     */
    South = 'South',
    /**
     * @remarks
     * Its top.
     */
    Up = 'Up',
    /**
     * @remarks
     * Its side facing west, towards negative x.
     */
    West = 'West',
}

/**
 * What healed someone, by the same values as Script API's
 * `EntityHealCause`.
 */
export enum EntityHealCause {
    /**
     * @remarks
     * Something that heals at once, like a potion of healing.
     */
    Heal = 'Heal',
    /**
     * @remarks
     * The Regeneration effect.
     */
    Regeneration = 'Regeneration',
    /**
     * @remarks
     * Healing by themselves, being well fed, or in peaceful.
     */
    SelfHeal = 'SelfHeal',
    /**
     * @remarks
     * A Totem of Undying. Kore doesn't give it, so far.
     */
    TotemOfUndying = 'TotemOfUndying',
}

/**
 * How a player came to another dimension, by the same values as Script
 * API's `PlayerDimensionChangeSource`.
 */
export enum PlayerDimensionChangeSource {
    /**
     * @remarks
     * Respawning in a dimension other than the one they died in.
     */
    PlayerRespawn = 'PlayerRespawn',
    /**
     * @remarks
     * A nether or end portal.
     */
    Portal = 'Portal',
    /**
     * @remarks
     * A teleport command. Kore doesn't give it, so far.
     */
    TeleportCommand = 'TeleportCommand',
    /**
     * @remarks
     * Something else.
     */
    Unknown = 'Unknown',
}

/**
 * The world's weather, by the same values as Script API's `WeatherType`.
 */
export enum WeatherType {
    /**
     * @remarks
     * No rain.
     */
    Clear = 'Clear',
    /**
     * @remarks
     * Rain, or snow where it's cold.
     */
    Rain = 'Rain',
    /**
     * @remarks
     * Rain with thunder and lightning.
     */
    Thunder = 'Thunder',
}

/**
 * What hurt someone, by the same values as Script API's
 * `EntityDamageCause`. Kore gives the ones its damage has; the rest are
 * there for code shared with Script API.
 */
export enum EntityDamageCause {
    /**
     * @remarks
     * A falling anvil.
     */
    anvil = 'anvil',
    /**
     * @remarks
     * An explosion nobody set off, like TNT lit by redstone, or a respawn
     * anchor used outside the Nether.
     */
    blockExplosion = 'blockExplosion',
    /**
     * @remarks
     * Standing in a campfire.
     */
    campfire = 'campfire',
    /**
     * @remarks
     * A charging attack.
     */
    charging = 'charging',
    /**
     * @remarks
     * Touching something that pricks, like a cactus or a sweet berry bush.
     */
    contact = 'contact',
    /**
     * @remarks
     * Running out of air under water.
     */
    drowning = 'drowning',
    /**
     * @remarks
     * A hit from a player or a mob.
     */
    entityAttack = 'entityAttack',
    /**
     * @remarks
     * An explosion something set off.
     */
    entityExplosion = 'entityExplosion',
    /**
     * @remarks
     * Falling.
     */
    fall = 'fall',
    /**
     * @remarks
     * A falling block.
     */
    fallingBlock = 'fallingBlock',
    /**
     * @remarks
     * Standing in fire.
     */
    fire = 'fire',
    /**
     * @remarks
     * Burning, after leaving the fire.
     */
    fireTick = 'fireTick',
    /**
     * @remarks
     * A firework going off.
     */
    fireworks = 'fireworks',
    /**
     * @remarks
     * Flying into a wall with elytra.
     */
    flyIntoWall = 'flyIntoWall',
    /**
     * @remarks
     * Freezing in powder snow.
     */
    freezing = 'freezing',
    /**
     * @remarks
     * Lava.
     */
    lava = 'lava',
    /**
     * @remarks
     * A lightning bolt.
     */
    lightning = 'lightning',
    /**
     * @remarks
     * A mace's smash attack.
     */
    maceSmash = 'maceSmash',
    /**
     * @remarks
     * Magic, like a potion of harming.
     */
    magic = 'magic',
    /**
     * @remarks
     * Standing on a magma block.
     */
    magma = 'magma',
    /**
     * @remarks
     * Nothing in particular.
     */
    none = 'none',
    /**
     * @remarks
     * Damage set straight, overriding the rest.
     */
    override = 'override',
    /**
     * @remarks
     * Being crushed by a piston.
     */
    piston = 'piston',
    /**
     * @remarks
     * Something thrown or shot, like an arrow, a trident or a snowball.
     */
    projectile = 'projectile',
    /**
     * @remarks
     * A goat's ram.
     */
    ramAttack = 'ramAttack',
    /**
     * @remarks
     * Being killed outright, as by `/kill`.
     */
    selfDestruct = 'selfDestruct',
    /**
     * @remarks
     * A warden's sonic boom.
     */
    sonicBoom = 'sonicBoom',
    /**
     * @remarks
     * Standing in a soul campfire.
     */
    soulCampfire = 'soulCampfire',
    /**
     * @remarks
     * A falling stalactite.
     */
    stalactite = 'stalactite',
    /**
     * @remarks
     * Landing on a stalagmite.
     */
    stalagmite = 'stalagmite',
    /**
     * @remarks
     * Starving.
     */
    starve = 'starve',
    /**
     * @remarks
     * Being stuck inside a block.
     */
    suffocation = 'suffocation',
    /**
     * @remarks
     * Killing oneself.
     */
    suicide = 'suicide',
    /**
     * @remarks
     * Being too hot or too cold, as a snow golem in a warm biome.
     */
    temperature = 'temperature',
    /**
     * @remarks
     * A prick from the Thorns of armour that was hit.
     */
    thorns = 'thorns',
    /**
     * @remarks
     * Falling out of the world.
     */
    void = 'void',
    /**
     * @remarks
     * The Wither effect.
     */
    wither = 'wither',
}

/**
 * Where on players' screens {@link Scoreboard.setObjectiveAtDisplaySlot}
 * shows an objective. Script API's `List`, the pause screen's, is left out,
 * as Mojang's new pause screen no longer shows scores.
 */
export enum DisplaySlotId {
    /**
     * @remarks
     * Under each player's name, their score.
     */
    BelowName = 'BelowName',
    /**
     * @remarks
     * Down the side of the screen, with each score holder's name. A player
     * shown a {@link Sidebar} of their own sees that in its place.
     */
    Sidebar = 'Sidebar',
}

/**
 * Which way an objective's scores run where it's shown.
 */
export enum ObjectiveSortOrder {
    /**
     * @remarks
     * Lowest first.
     */
    Ascending = 0,
    /**
     * @remarks
     * Highest first.
     */
    Descending = 1,
}

/**
 * What a {@link ScoreboardIdentity} is.
 */
export enum ScoreboardIdentityType {
    /**
     * @remarks
     * An entity, from the world as it was saved: Kore's plugins can't reach
     * entities but players yet.
     */
    Entity = 'Entity',
    /**
     * @remarks
     * Only a name, which holds scores as a player would.
     */
    FakePlayer = 'FakePlayer',
    /**
     * @remarks
     * A player, online or not.
     */
    Player = 'Player',
}

/**
 * An objective shown in a display slot, from
 * {@link Scoreboard.getObjectiveAtDisplaySlot}, or to show there, for
 * {@link Scoreboard.setObjectiveAtDisplaySlot}.
 */
export interface ScoreboardObjectiveDisplayOptions {
    /**
     * @remarks
     * The objective.
     */
    objective: ScoreboardObjective;
    /**
     * @remarks
     * Which way its scores run: {@link ObjectiveSortOrder.Descending} unless
     * it's given.
     */
    sortOrder?: ObjectiveSortOrder;
}

/**
 * A score on an objective, and who holds it.
 */
export interface ScoreboardScoreInfo {
    /**
     * @remarks
     * Who holds it.
     */
    readonly participant: ScoreboardIdentity;
    /**
     * @remarks
     * The score.
     */
    readonly score: number;
}

/**
 * Who holds scores on the world's scoreboard: a player, an entity, or a fake
 * player, only a name. A string given where a participant goes is a fake
 * player's name.
 */
export class ScoreboardIdentity {
    private constructor();
    /**
     * @remarks
     * Their scoreboard ID, which lasts while they hold a score.
     */
    readonly id: number;
    /**
     * @remarks
     * What they are.
     */
    readonly type: ScoreboardIdentityType;
    /**
     * @remarks
     * Their name: a fake player's own, a player's while they're online, or
     * `Player Offline`, as BDS names one.
     */
    readonly displayName: string;
    /**
     * @remarks
     * Whether they still hold a score on any objective.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * The player they are, while they're in the game, or `undefined`.
     */
    getEntity(): Player | undefined;
}

/**
 * One of the world's objectives: scores, by who holds them, under a display
 * name where it's shown.
 *
 * @throws
 * Each method throws an `Error` once the objective's been removed.
 */
export class ScoreboardObjective {
    private constructor();
    /**
     * @remarks
     * Its ID, which the scoreboard finds it by.
     */
    readonly id: string;
    /**
     * @remarks
     * Its name where it's shown.
     */
    readonly displayName: string;
    /**
     * @remarks
     * Whether it's still on the scoreboard.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * Adds `scoreToAdd`, a whole number, to `participant`'s score, which
     * starts at 0 if they have none. Past the most a score can be, it wraps,
     * as BDS's do.
     *
     * @returns
     * Their score now.
     *
     * @throws
     * A `TypeError` for what isn't a number or a participant,
     * {@link ArgumentOutOfBoundsError} for a number past 32 bits, an `Error`
     * for a removed objective or an identity no longer valid, and
     * {@link InvalidEntityError} for a player who's left.
     */
    addScore(participant: Player | ScoreboardIdentity | string, scoreToAdd: number): number;
    /**
     * @remarks
     * Sets `participant`'s score, a whole number.
     *
     * @throws
     * As {@link ScoreboardObjective.addScore} does.
     */
    setScore(participant: Player | ScoreboardIdentity | string, score: number): void;
    /**
     * @remarks
     * `participant`'s score, or `undefined` if they have none here.
     *
     * @throws
     * As {@link ScoreboardObjective.addScore} does.
     */
    getScore(participant: Player | ScoreboardIdentity | string): number | undefined;
    /**
     * @remarks
     * Every score on it, in the order they were first set.
     *
     * @throws
     * An `Error` once it's been removed.
     */
    getScores(): ScoreboardScoreInfo[];
    /**
     * @remarks
     * Everyone with a score on it.
     *
     * @throws
     * An `Error` once it's been removed.
     */
    getParticipants(): ScoreboardIdentity[];
    /**
     * @remarks
     * Whether `participant` has a score on it.
     *
     * @throws
     * As {@link ScoreboardObjective.addScore} does.
     */
    hasParticipant(participant: Player | ScoreboardIdentity | string): boolean;
    /**
     * @remarks
     * Takes `participant`'s score off it.
     *
     * @returns
     * Whether they had one.
     *
     * @throws
     * As {@link ScoreboardObjective.addScore} does.
     */
    removeParticipant(participant: Player | ScoreboardIdentity | string): boolean;
}

/**
 * The world's scoreboard, {@link World.scoreboard}: objectives, their scores,
 * and which are shown in the sidebar and under players' names, to everyone.
 * For a sidebar only one player sees, see {@link ScreenDisplay.setSidebar}.
 *
 * @example
 * ```ts
 * const kills = world.scoreboard.addObjective('kills', '§cKills');
 * kills.addScore(player, 1);
 * world.scoreboard.setObjectiveAtDisplaySlot(DisplaySlotId.Sidebar, { objective: kills });
 * ```
 */
export class Scoreboard {
    private constructor();
    /**
     * @remarks
     * Adds the objective `objectiveId`, shown as `displayName`, or as its ID
     * if that's left out.
     *
     * @throws
     * An `Error` for an empty ID or one an objective has already, and a
     * `TypeError` for what isn't text.
     */
    addObjective(objectiveId: string, displayName?: string): ScoreboardObjective;
    /**
     * @remarks
     * Removes an objective, with its scores and wherever it's shown.
     *
     * @returns
     * Whether there was one.
     */
    removeObjective(objectiveId: ScoreboardObjective | string): boolean;
    /**
     * @remarks
     * The objective `objectiveId`, or `undefined` if there's none.
     */
    getObjective(objectiveId: string): ScoreboardObjective | undefined;
    /**
     * @remarks
     * Every objective, in the order they were added.
     */
    getObjectives(): ScoreboardObjective[];
    /**
     * @remarks
     * What's shown in `displaySlotId`, or `undefined` for nothing.
     *
     * @throws
     * A `TypeError` for what isn't a {@link DisplaySlotId}.
     */
    getObjectiveAtDisplaySlot(displaySlotId: DisplaySlotId): ScoreboardObjectiveDisplayOptions | undefined;
    /**
     * @remarks
     * Shows an objective in `displaySlotId` to everyone, highest scores first
     * unless it's told otherwise. Players' scores show while they're online.
     *
     * @returns
     * The objective shown there before, or `undefined`.
     *
     * @throws
     * A `TypeError` for what isn't a {@link DisplaySlotId} or an
     * {@link ObjectiveSortOrder}, and an `Error` for a removed objective.
     */
    setObjectiveAtDisplaySlot(displaySlotId: DisplaySlotId, objectiveDisplaySetting: ScoreboardObjectiveDisplayOptions): ScoreboardObjective | undefined;
    /**
     * @remarks
     * Shows nothing in `displaySlotId`.
     *
     * @returns
     * The objective shown there before, or `undefined`.
     *
     * @throws
     * A `TypeError` for what isn't a {@link DisplaySlotId}.
     */
    clearObjectiveAtDisplaySlot(displaySlotId: DisplaySlotId): ScoreboardObjective | undefined;
    /**
     * @remarks
     * Everyone with a score on any objective.
     */
    getParticipants(): ScoreboardIdentity[];
}

/**
 * The parts of a player's HUD, for {@link ScreenDisplay}, as Script API's
 * `HudElement`.
 */
export enum HudElement {
    /**
     * The little figure of the player, in the corner, as they move.
     */
    PaperDoll = 0,
    /**
     * Their armour points, above the hotbar.
     */
    Armor = 1,
    /**
     * The hints that show over the hotbar, like what a button does.
     */
    ToolTips = 2,
    /**
     * The on-screen buttons, on a touch screen.
     */
    TouchControls = 3,
    /**
     * The crosshair in the middle of the screen.
     */
    Crosshair = 4,
    /**
     * The hotbar.
     */
    Hotbar = 5,
    /**
     * Their hearts.
     */
    Health = 6,
    /**
     * The experience bar, and the level over it.
     */
    ProgressBar = 7,
    /**
     * Their hunger bar.
     */
    Hunger = 8,
    /**
     * Their air, as bubbles, under water.
     */
    AirBubbles = 9,
    /**
     * The health of what they ride, like a horse.
     */
    HorseHealth = 10,
    /**
     * The icons of their status effects.
     */
    StatusEffects = 11,
    /**
     * The name of the item they've just picked in the hotbar.
     */
    ItemText = 12,
}

/**
 * Kore's own: what {@link ScreenDisplay.setSidebar} shows.
 */
export interface SidebarOptions {
    /**
     * @remarks
     * The text over the lines: plain text, with `§` codes.
     */
    title: string;
    /**
     * @remarks
     * The lines, top first: plain text, with `§` codes, as many as 15. None
     * unless they're given.
     */
    lines?: string[];
}

/**
 * Kore's own: the sidebar down the side of a player's screen, from
 * {@link ScreenDisplay.setSidebar} or {@link ScreenDisplay.getSidebar}: a
 * title over as many as 15 lines, which only that player sees. Setting its
 * title or lines changes it on their screen at once, sending only what
 * changed. The client shows a number after each line, which only a resource
 * pack can hide.
 *
 * @example
 * ```ts
 * const sidebar = player.onScreenDisplay.getSidebar();
 * sidebar?.setLine(0, `§7Coins: §e${coins}`);
 * ```
 */
export class Sidebar {
    private constructor();
    /**
     * @remarks
     * Whether it's still down the side of their screen: their sidebar hasn't
     * been taken away, and they're still in the game. A sidebar shown again
     * is valid again.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * The text over the lines: plain text, with `§` codes.
     *
     * @throws
     * {@link InvalidSidebarError} once it's been taken away, a `TypeError`
     * for rawtext, and {@link InvalidEntityError}.
     */
    title: string;
    /**
     * @remarks
     * Its lines, top first. Reading them gives a frozen copy, so
     * `sidebar.lines[0] = 'x'` throws: {@link Sidebar.setLine} changes one
     * line, and setting `lines` changes them all. Lines alike, blank ones
     * too, are shown as they are.
     *
     * @throws
     * {@link ArgumentOutOfBoundsError} for more than 15 lines, a `TypeError`
     * for one that isn't plain text, {@link InvalidSidebarError} once it's
     * been taken away, and {@link InvalidEntityError}.
     */
    get lines(): readonly string[];
    set lines(lines: string[]);
    /**
     * @remarks
     * The line at `index`, from 0 at the top, or `undefined` past the last.
     *
     * @throws
     * {@link InvalidSidebarError} once it's been taken away, and
     * {@link InvalidEntityError}.
     */
    getLine(index: number): string | undefined;
    /**
     * @remarks
     * Changes the line at `index`, from 0 at the top. A line past the last
     * comes after blank ones.
     *
     * @throws
     * {@link ArgumentOutOfBoundsError} for an index that isn't 0 to 14, a
     * `TypeError` for text that isn't plain, {@link InvalidSidebarError}
     * once it's been taken away, and {@link InvalidEntityError}.
     */
    setLine(index: number, text: string): void;
}

/**
 * Kore's own: the colours a {@link BossBar} can be.
 */
export enum BossBarColor {
    /**
     * Pink.
     */
    Pink = 'Pink',
    /**
     * Blue.
     */
    Blue = 'Blue',
    /**
     * Red.
     */
    Red = 'Red',
    /**
     * Green.
     */
    Green = 'Green',
    /**
     * Yellow.
     */
    Yellow = 'Yellow',
    /**
     * Purple, as the wither's and the ender dragon's bars are. A new bar's
     * colour, unless it's given one.
     */
    Purple = 'Purple',
    /**
     * A deeper purple.
     */
    RebeccaPurple = 'RebeccaPurple',
    /**
     * White.
     */
    White = 'White',
}

/**
 * Kore's own: what {@link ScreenDisplay.setBossBar} shows.
 */
export interface BossBarOptions {
    /**
     * @remarks
     * The text over the bar: plain text, with `§` codes.
     */
    title: string;
    /**
     * @remarks
     * How full the bar is, from 0 to 100. 100 unless it's given.
     */
    progress?: number;
    /**
     * @remarks
     * The bar's colour. {@link BossBarColor.Purple} unless it's given.
     */
    color?: BossBarColor;
}

/**
 * Kore's own: one of the boss bars at the top of a player's screen, by the
 * ID it was given, from {@link ScreenDisplay.setBossBar},
 * {@link ScreenDisplay.getBossBar} or {@link ScreenDisplay.getBossBars}.
 * Setting its title, progress or colour changes it on their screen at once.
 *
 * @example
 * ```ts
 * const bar = player.onScreenDisplay.getBossBar('raid');
 * if (bar) bar.progress = 40;
 * ```
 */
export class BossBar {
    private constructor();
    /**
     * @remarks
     * The ID it was given, which {@link ScreenDisplay.getBossBar} finds it
     * by.
     */
    readonly id: string;
    /**
     * @remarks
     * Whether it's still at the top of their screen: their boss bar hasn't
     * been taken away, and they're still in the game. A bar shown again
     * with the same ID is valid again.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * The text over the bar: plain text, with `§` codes.
     *
     * @throws
     * {@link InvalidBossBarError} once it's been taken away, a `TypeError`
     * for rawtext, and {@link InvalidEntityError}.
     */
    title: string;
    /**
     * @remarks
     * How full the bar is, from 0 to 100.
     *
     * @throws
     * {@link ArgumentOutOfBoundsError} for a number under 0 or over 100,
     * {@link InvalidBossBarError} once it's been taken away, and
     * {@link InvalidEntityError}.
     */
    progress: number;
    /**
     * @remarks
     * The bar's colour.
     *
     * @throws
     * A `TypeError` for what isn't a {@link BossBarColor},
     * {@link InvalidBossBarError} once it's been taken away, and
     * {@link InvalidEntityError}.
     */
    color: BossBarColor;
}

/**
 * Whether {@link ScreenDisplay.setHudVisibility} hides HUD elements or puts
 * them back.
 */
export enum HudVisibility {
    /**
     * Hides them.
     */
    Hide = 0,
    /**
     * Puts them back, as the client has them.
     */
    Reset = 1,
}

/**
 * How a title shows, for {@link ScreenDisplay.setTitle}.
 */
export interface TitleDisplayOptions {
    /**
     * @remarks
     * How long it takes to fade in, in ticks.
     */
    fadeInDuration: number;
    /**
     * @remarks
     * How long it stays, in ticks, once it's faded in.
     */
    stayDuration: number;
    /**
     * @remarks
     * How long it takes to fade out, in ticks.
     */
    fadeOutDuration: number;
    /**
     * @remarks
     * The smaller line under the title.
     */
    subtitle?: (RawMessage | string)[] | RawMessage | string;
}

/**
 * What a player sees on their screen, over the world: titles, the action
 * bar and the HUD. A player's is {@link Player.onScreenDisplay}.
 *
 * @example
 * ```ts
 * player.onScreenDisplay.setTitle('Chapter 1', {
 *     fadeInDuration: 2,
 *     stayDuration: 100,
 *     fadeOutDuration: 4,
 *     subtitle: 'Trouble in Block Town',
 * });
 * ```
 */
export class ScreenDisplay {
    private constructor();
    /**
     * @remarks
     * Whether its player is still in the game.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * Shows a title in the middle of their screen, with a subtitle under it
     * if `options` has one. Without `options`, it shows for as long as the
     * last title did. An empty title takes the title off their screen.
     *
     * @throws
     * A `TypeError` for options without all three durations,
     * {@link ArgumentOutOfBoundsError} for a duration under 0, and
     * {@link InvalidEntityError}.
     */
    setTitle(title: (RawMessage | string)[] | RawMessage | string, options?: TitleDisplayOptions): void;
    /**
     * @remarks
     * Changes the subtitle under the title they're shown, if they're shown
     * one, as for a countdown.
     *
     * @throws {@link InvalidEntityError}
     */
    updateSubtitle(subtitle: (RawMessage | string)[] | RawMessage | string): void;
    /**
     * @remarks
     * Shows `text` above their hotbar, under any title.
     *
     * @throws {@link InvalidEntityError}
     */
    setActionBar(text: (RawMessage | string)[] | RawMessage | string): void;
    /**
     * @remarks
     * Kore's own: shows `text` just above their hotbar, as a popup. It's
     * plain text, with `§` codes, as the client can't show rawtext there.
     *
     * @throws
     * A `TypeError` for rawtext, and {@link InvalidEntityError}.
     */
    setPopup(text: string): void;
    /**
     * @remarks
     * Kore's own: shows `text` over their hotbar, as a jukebox shows what
     * it's playing. It's plain text, with `§` codes.
     *
     * @example
     * ```ts
     * player.onScreenDisplay.setJukeboxPopup('Now playing: Pigstep');
     * ```
     *
     * @throws
     * A `TypeError` for rawtext, and {@link InvalidEntityError}.
     */
    setJukeboxPopup(text: string): void;
    /**
     * @remarks
     * Kore's own: shows `text` over their hotbar, as a short hint. It's
     * plain text, with `§` codes.
     *
     * @throws
     * A `TypeError` for rawtext, and {@link InvalidEntityError}.
     */
    setTip(text: string): void;
    /**
     * @remarks
     * Kore's own: slides a toast in at the top of their screen, as the
     * game's achievements do, with `title` over `message`. Both are plain
     * text, with `§` codes. A toast has no icon, and the client plays its
     * own toast sound, which can't be turned off.
     *
     * @example
     * ```ts
     * player.onScreenDisplay.setToast('§6Quest complete', 'You found the lost sword');
     * ```
     *
     * @throws
     * A `TypeError` for rawtext, and {@link InvalidEntityError}.
     */
    setToast(title: string, message: string): void;
    /**
     * @remarks
     * Kore's own: shows the boss bar `id` at the top of their screen. A new
     * ID stacks a new bar under the bars they have; an ID they have already
     * replaces that bar where it is. The client draws the first 6: those
     * after wait, and move up as bars above them are taken away.
     *
     * @example
     * ```ts
     * const raid = player.onScreenDisplay.setBossBar('raid', { title: '§cThe Raid', color: BossBarColor.Red });
     * player.onScreenDisplay.setBossBar('xp', { title: '§eDouble XP', progress: 75 });
     * raid.progress = 40;
     * ```
     *
     * @param id
     * The bar's ID, any text but empty, to find it by again.
     *
     * @returns
     * The bar, to change.
     *
     * @throws
     * A `TypeError` for an empty ID, a title that isn't plain text or a
     * colour that isn't a {@link BossBarColor},
     * {@link ArgumentOutOfBoundsError} for a progress under 0 or over 100,
     * and {@link InvalidEntityError}.
     */
    setBossBar(id: string, options: BossBarOptions): BossBar;
    /**
     * @remarks
     * Kore's own: their boss bar `id`, to change, or `undefined` if they
     * haven't one by that ID.
     *
     * @throws
     * A `TypeError` for an empty ID, and {@link InvalidEntityError}.
     */
    getBossBar(id: string): BossBar | undefined;
    /**
     * @remarks
     * Kore's own: all their boss bars, in the order they were first shown.
     *
     * @throws {@link InvalidEntityError}
     */
    getBossBars(): BossBar[];
    /**
     * @remarks
     * Kore's own: takes their boss bar `id` away.
     *
     * @returns
     * Whether they had it.
     *
     * @throws
     * A `TypeError` for an empty ID, and {@link InvalidEntityError}.
     */
    removeBossBar(id: string): boolean;
    /**
     * @remarks
     * Kore's own: shows a sidebar down the side of their screen, in place of
     * the one they had, which only they see.
     *
     * @example
     * ```ts
     * const sidebar = player.onScreenDisplay.setSidebar({
     *     title: '§6Mistvale',
     *     lines: ['§7Coins: §e120', '§7Rank: §aVIP', '', '§7play.mistvale.net'],
     * });
     * sidebar.setLine(0, '§7Coins: §e125');
     * ```
     *
     * @returns
     * Their sidebar, to change.
     *
     * @throws
     * A `TypeError` for a title or line that isn't plain text,
     * {@link ArgumentOutOfBoundsError} for more than 15 lines, and
     * {@link InvalidEntityError}.
     */
    setSidebar(options: SidebarOptions): Sidebar;
    /**
     * @remarks
     * Kore's own: their sidebar, to change, or `undefined` if they haven't
     * one.
     *
     * @throws {@link InvalidEntityError}
     */
    getSidebar(): Sidebar | undefined;
    /**
     * @remarks
     * Kore's own: takes their sidebar away.
     *
     * @returns
     * Whether they had one.
     *
     * @throws {@link InvalidEntityError}
     */
    removeSidebar(): boolean;
    /**
     * @remarks
     * Kore's own: takes the title off their screen.
     *
     * @throws {@link InvalidEntityError}
     */
    clearTitle(): void;
    /**
     * @remarks
     * Kore's own: takes the title off their screen, and puts its times and
     * subtitle back as the client has them, as `/title @s reset` does.
     *
     * @throws {@link InvalidEntityError}
     */
    resetTitle(): void;
    /**
     * @remarks
     * Hides parts of their HUD, or puts them back: `hudElements`, or every
     * part for none.
     *
     * @throws
     * A `TypeError` for a `visible` that isn't a {@link HudVisibility}, an
     * `Error` for an element that isn't a {@link HudElement}, and
     * {@link InvalidEntityError}.
     */
    setHudVisibility(visible: HudVisibility, hudElements?: HudElement[]): void;
    /**
     * @remarks
     * Hides every part of their HUD but `hudElements`, putting those back if
     * they were hidden.
     *
     * @throws {@link InvalidEntityError}
     */
    hideAllExcept(hudElements?: HudElement[]): void;
    /**
     * @remarks
     * Puts every part of their HUD back.
     *
     * @throws {@link InvalidEntityError}
     */
    resetHudElementsVisibility(): void;
    /**
     * @remarks
     * The parts of their HUD a plugin has hidden.
     *
     * @throws {@link InvalidEntityError}
     */
    getHiddenHudElements(): HudElement[];
    /**
     * @remarks
     * Whether a plugin has hidden `hudElement` of their HUD.
     *
     * @throws {@link InvalidEntityError}
     */
    isForcedHidden(hudElement: HudElement): boolean;
}

/**
 * The types of component an entity can have, for
 * {@link Player.getComponent}, as Script API's `EntityComponentTypes`.
 */
export enum EntityComponentTypes {
    /**
     * Kore's own: a player's absorption, the golden hearts a hurt takes
     * first.
     */
    Absorption = 'kore:absorption',
    /**
     * What a player wears and holds.
     */
    Equippable = 'minecraft:equippable',
    /**
     * Kore's own: whether a player may fly, and is, and how fast they fly.
     */
    Flight = 'kore:flight',
    /**
     * A player's health, and how much they can have.
     */
    Health = 'minecraft:health',
    /**
     * A player's inventory.
     */
    Inventory = 'minecraft:inventory',
}

/**
 * The component {@link Player.getComponent} gives for the type `T`.
 */
export type EntityComponentReturnType<T extends string> = T extends EntityComponentTypes.Flight | 'kore:flight' | 'flight'
    ? EntityFlightComponent
    : T extends EntityComponentTypes.Health | 'minecraft:health' | 'health'
      ? EntityHealthComponent
      : T extends EntityComponentTypes.Absorption | 'kore:absorption' | 'absorption'
        ? EntityAbsorptionComponent
        : T extends EntityComponentTypes.Inventory | 'minecraft:inventory' | 'inventory'
          ? EntityInventoryComponent
          : T extends EntityComponentTypes.Equippable | 'minecraft:equippable' | 'equippable'
            ? EntityEquippableComponent
            : EntityComponent | undefined;

/**
 * What every component of an entity's has.
 */
export class EntityComponent {
    private constructor();
    /**
     * @remarks
     * Its type, one of {@link EntityComponentTypes}.
     */
    readonly typeId: string;
    /**
     * @remarks
     * Whether its entity is still there: a player still in the game.
     */
    readonly isValid: boolean;
}

/**
 * How fast a player flies.
 */
export interface FlySpeed {
    /**
     * @remarks
     * Across, forwards, backwards and to the sides. The game's own is 0.05;
     * 0 keeps them where they are.
     */
    horizontal: number;
    /**
     * @remarks
     * Up and down, as they jump and sneak. The game's own is 1; 0 keeps them
     * at the height they are.
     */
    vertical: number;
}

/**
 * Kore's own: whether a player may fly, and is, and how fast they fly.
 * Script API has nothing like it for players.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class EntityFlightComponent extends EntityComponent {
    private constructor();
    /**
     * @remarks
     * `kore:flight`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * Whether they may fly. Their game mode says, creative and spectator
     * players may and the rest may not, until it's set: then it's what it's
     * set to, until their game mode changes. A player stopped while they're
     * flying falls.
     *
     * @throws {@link InvalidEntityError}
     */
    allowFlight: boolean;
    /**
     * @remarks
     * Whether they're flying.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly isFlying: boolean;
    /**
     * @remarks
     * Lets their game mode say whether they may fly again.
     *
     * @throws {@link InvalidEntityError}
     */
    resetAllowFlight(): void;
    /**
     * @remarks
     * How fast they fly.
     *
     * @throws {@link InvalidEntityError}
     */
    getFlySpeed(): FlySpeed;
    /**
     * @remarks
     * Makes them fly as fast as `speed` says: across, up and down, or either,
     * keeping the other. Speeds stay as they're set until they leave, through
     * game mode changes.
     *
     * @throws
     * A `TypeError` for a speed that isn't a number, none or more, and
     * {@link InvalidEntityError}.
     */
    setFlySpeed(speed: Partial<FlySpeed>): void;
    /**
     * @remarks
     * Makes them fly at the game's own speeds again: 0.05 across, and 1 up and
     * down.
     *
     * @throws {@link InvalidEntityError}
     */
    resetFlySpeed(): void;
}

/**
 * An attribute of an entity's, as Script API's: its value now, by default,
 * and the range it's kept in.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class EntityAttributeComponent extends EntityComponent {
    private constructor();
    /**
     * @remarks
     * Its value now.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly currentValue: number;
    /**
     * @remarks
     * Its value by default.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly defaultValue: number;
    /**
     * @remarks
     * The most it can be now.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly effectiveMax: number;
    /**
     * @remarks
     * The least it can be now.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly effectiveMin: number;
    /**
     * @remarks
     * Sets it to `value`, kept between {@link effectiveMin} and
     * {@link effectiveMax}. Returns whether it did.
     *
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For anything but a number.
     */
    setCurrentValue(value: number): boolean;
    /**
     * @remarks
     * Sets it to {@link defaultValue}.
     *
     * @throws {@link InvalidEntityError}
     */
    resetToDefaultValue(): void;
    /**
     * @remarks
     * Sets it to {@link effectiveMax}.
     *
     * @throws {@link InvalidEntityError}
     */
    resetToMaxValue(): void;
    /**
     * @remarks
     * Sets it to {@link effectiveMin}.
     *
     * @throws {@link InvalidEntityError}
     */
    resetToMinValue(): void;
}

/**
 * A player's health, in half hearts, as Script API's
 * `EntityHealthComponent`. Setting it to none kills them, but not in
 * creative. Kore's own {@link setMaxValue} sets how many hearts they can
 * have.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class EntityHealthComponent extends EntityAttributeComponent {
    private constructor();
    /**
     * @remarks
     * `minecraft:health`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * The most health they have without Health Boost: 20, unless a plugin
     * set it with {@link setMaxValue}.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly defaultValue: number;
    /**
     * @remarks
     * The most health they can have: {@link defaultValue}, and what Health
     * Boost adds.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly effectiveMax: number;
    /**
     * @remarks
     * Kore's own: lets them have up to `value` health, in half hearts,
     * without Health Boost, cutting what they have down to it if it's more.
     * It lasts as long as their save does, through deaths too.
     *
     * Bedrock's heart bar shows no more than four rows: 40 hearts, a
     * `value` of 80. Health past that is still theirs, but they can't see
     * it, so a hurt seems to do nothing until they're down to 80.
     *
     * @example
     * ```ts
     * // Three rows of hearts.
     * player.getComponent(EntityComponentTypes.Health).setMaxValue(60);
     * ```
     * @throws {@link ArgumentOutOfBoundsError}
     * For less than 1, or more than 1024.
     * @throws {@link InvalidEntityError}
     */
    setMaxValue(value: number): void;
    /**
     * @remarks
     * Kore's own: lets them have up to 20 health again, without Health
     * Boost.
     *
     * @throws {@link InvalidEntityError}
     */
    resetMaxValue(): void;
}

/**
 * Kore's own: a player's absorption, the golden hearts a hurt takes first,
 * in half hearts, from 0 to 1024. An Absorption effect ending takes it all
 * away. Script API has nothing like it for players.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class EntityAbsorptionComponent extends EntityAttributeComponent {
    private constructor();
    /**
     * @remarks
     * `kore:absorption`.
     */
    readonly typeId: string;
}

/**
 * Where a player wears or holds something, as Script API's
 * `EquipmentSlot`.
 */
export enum EquipmentSlot {
    /**
     * Where a chestplate, or an elytra, is worn.
     */
    Chest = 'Chest',
    /**
     * Where boots are worn.
     */
    Feet = 'Feet',
    /**
     * Where a helmet, a head or a carved pumpkin is worn.
     */
    Head = 'Head',
    /**
     * Where leggings are worn.
     */
    Legs = 'Legs',
    /**
     * The hotbar slot they hold.
     */
    Mainhand = 'Mainhand',
    /**
     * Their offhand.
     */
    Offhand = 'Offhand',
}

/**
 * A slot of a container, or an equipment slot, as Script API's
 * `ContainerSlot`: what's there is read as it's asked, and what's changed
 * goes straight back.
 */
export class ContainerSlot {
    private constructor();
    /**
     * @remarks
     * Whether its player is still in the game.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * What's there, as Script API's, or undefined for nothing.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly typeId?: string;
    /**
     * @remarks
     * The kind of item there.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link InvalidEntityError}
     */
    readonly type: ItemType;
    /**
     * @remarks
     * How many are there, 0 for an empty slot.
     *
     * @throws `Error`
     * When set on an empty slot.
     * @throws {@link ArgumentOutOfBoundsError}
     * When set outside 1 to 255.
     * @throws {@link InvalidEntityError}
     */
    amount: number;
    /**
     * @remarks
     * The most a stack of what's there holds.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link InvalidEntityError}
     */
    readonly maxAmount: number;
    /**
     * @remarks
     * Whether a stack of what's there holds more than one.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link InvalidEntityError}
     */
    readonly isStackable: boolean;
    /**
     * @remarks
     * The name of what's there, if it was given one.
     *
     * @throws `Error`
     * When set on an empty slot.
     * @throws {@link ArgumentOutOfBoundsError}
     * When set longer than 255 characters.
     * @throws {@link InvalidEntityError}
     */
    nameTag?: string;
    /**
     * @remarks
     * A copy of what's there, or undefined for nothing.
     *
     * @throws {@link InvalidEntityError}
     */
    getItem(): ItemStack | undefined;
    /**
     * @remarks
     * Puts a copy of `itemStack` there, or with undefined, empties it.
     *
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For anything but an ItemStack.
     */
    setItem(itemStack?: ItemStack): void;
    /**
     * @remarks
     * Whether there's anything there.
     *
     * @throws {@link InvalidEntityError}
     */
    hasItem(): boolean;
    /**
     * @remarks
     * The lore of what's there, or none for an empty slot.
     *
     * @throws {@link InvalidEntityError}
     */
    getLore(): string[];
    /**
     * @remarks
     * Puts `loreList` under the name of what's there, as
     * {@link ItemStack.setLore} does.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link ArgumentOutOfBoundsError}
     * @throws {@link InvalidEntityError}
     */
    setLore(loreList?: string[]): void;
    /**
     * @remarks
     * What the plugin keeps on what's there as `identifier`.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link InvalidEntityError}
     */
    getDynamicProperty(identifier: string): DynamicPropertyValue | undefined;
    /**
     * @remarks
     * The identifiers of what the plugin keeps on what's there, or none for
     * an empty slot.
     *
     * @throws {@link InvalidEntityError}
     */
    getDynamicPropertyIds(): string[];
    /**
     * @remarks
     * Keeps `value` on what's there, as {@link ItemStack.setDynamicProperty}
     * does.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link ArgumentOutOfBoundsError}
     * @throws {@link InvalidEntityError}
     */
    setDynamicProperty(identifier: string, value?: DynamicPropertyValue): void;
    /**
     * @remarks
     * Takes away everything the plugin keeps on what's there.
     *
     * @throws `Error`
     * For an empty slot.
     * @throws {@link InvalidEntityError}
     */
    clearDynamicProperties(): void;
    /**
     * @remarks
     * Whether what's there could stack with `itemStack`: false for an empty
     * slot.
     *
     * @throws {@link InvalidEntityError}
     */
    isStackableWith(itemStack: ItemStack): boolean;
}

/**
 * Slots, as Script API's `Container`: a player's inventory, or a
 * {@link VirtualContainer}. A player's inventory has 36 slots, the
 * hotbar's first, 0 to 8, then the rest. The client sees what changes at
 * once. Armour and the offhand are {@link EntityEquippableComponent}'s.
 */
export class Container {
    private constructor();
    /**
     * @remarks
     * Whether its player is still in the game. A virtual container's always
     * is.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * How many slots it has: 36 for a player's inventory.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly size: number;
    /**
     * @remarks
     * How many of its slots are empty.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly emptySlotsCount: number;
    /**
     * @remarks
     * Puts `itemStack` in, as picking it up does: onto stacks of its kind
     * first, then into empty slots, the hotbar's first. Gives back what
     * didn't fit, if anything, which isn't dropped.
     *
     * @example
     * ```ts
     * const left = player.getComponent(EntityComponentTypes.Inventory).container.addItem(new ItemStack('diamond', 3));
     * if (left) player.sendMessage(`${left.amount} didn't fit`);
     * ```
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For anything but an ItemStack.
     */
    addItem(itemStack: ItemStack): ItemStack | undefined;
    /**
     * @remarks
     * Empties every slot.
     *
     * @throws {@link InvalidEntityError}
     */
    clearAll(): void;
    /**
     * @remarks
     * Whether it has at least `itemStack.amount` of `itemStack`'s kind,
     * across every slot.
     *
     * @throws {@link InvalidEntityError}
     */
    contains(itemStack: ItemStack): boolean;
    /**
     * @remarks
     * The first slot with `itemStack`'s kind in it, whatever the amount, or
     * undefined for none.
     *
     * @throws {@link InvalidEntityError}
     */
    find(itemStack: ItemStack): number | undefined;
    /**
     * @remarks
     * The last slot with `itemStack`'s kind in it, or undefined for none.
     *
     * @throws {@link InvalidEntityError}
     */
    findLast(itemStack: ItemStack): number | undefined;
    /**
     * @remarks
     * The first empty slot, or undefined if it's full.
     *
     * @throws {@link InvalidEntityError}
     */
    firstEmptySlot(): number | undefined;
    /**
     * @remarks
     * The first slot with anything in it, or undefined if it's empty.
     *
     * @throws {@link InvalidEntityError}
     */
    firstItem(): number | undefined;
    /**
     * @remarks
     * A copy of what's in `slot`, or undefined for nothing.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For a slot it hasn't.
     * @throws {@link InvalidEntityError}
     */
    getItem(slot: number): ItemStack | undefined;
    /**
     * @remarks
     * The slot `slot`, to read and change in place.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For a slot it hasn't.
     * @throws {@link InvalidEntityError}
     */
    getSlot(slot: number): ContainerSlot;
    /**
     * @remarks
     * Moves what's in `fromSlot` to `toSlot` of `toContainer`: into it if
     * it's empty, or onto a stack of its kind, as much as fits.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For a slot it hasn't.
     * @throws `Error`
     * If `toSlot` holds something else.
     * @throws {@link InvalidEntityError}
     */
    moveItem(fromSlot: number, toSlot: number, toContainer: Container): void;
    /**
     * @remarks
     * Puts a copy of `itemStack` in `slot`, or with undefined, empties it.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For a slot it hasn't.
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For anything but an ItemStack.
     */
    setItem(slot: number, itemStack?: ItemStack): void;
    /**
     * @remarks
     * Swaps what's in `slot` with what's in `otherSlot` of `otherContainer`.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For a slot it hasn't.
     * @throws {@link InvalidEntityError}
     */
    swapItems(slot: number, otherSlot: number, otherContainer: Container): void;
    /**
     * @remarks
     * Moves what's in `fromSlot` into `toContainer`, as {@link addItem}
     * puts it. Gives back what didn't fit, which stays where it was.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * For a slot it hasn't.
     * @throws {@link InvalidEntityError}
     */
    transferItem(fromSlot: number, toContainer: Container): ItemStack | undefined;
}

/**
 * A player's inventory, as Script API's `EntityInventoryComponent`.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class EntityInventoryComponent extends EntityComponent {
    private constructor();
    /**
     * @remarks
     * `minecraft:inventory`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * Their inventory's slots.
     */
    readonly container: Container;
    /**
     * @remarks
     * How many slots it has: 36.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly inventorySize: number;
    /**
     * @remarks
     * `inventory`.
     */
    readonly containerType: string;
    /**
     * @remarks
     * 0: a player's inventory doesn't grow.
     */
    readonly additionalSlotsPerStrength: number;
    /**
     * @remarks
     * False: hoppers can't take from a player.
     */
    readonly canBeSiphonedFrom: boolean;
    /**
     * @remarks
     * False.
     */
    readonly private: boolean;
    /**
     * @remarks
     * False.
     */
    readonly restrictToOwner: boolean;
}

/**
 * What a player wears and holds, as Script API's
 * `EntityEquippableComponent`.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class EntityEquippableComponent extends EntityComponent {
    private constructor();
    /**
     * @remarks
     * `minecraft:equippable`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * The armour points of what they wear.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly totalArmor: number;
    /**
     * @remarks
     * The armour toughness of what they wear.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly totalToughness: number;
    /**
     * @remarks
     * A copy of what they wear, or hold, in `equipmentSlot`, or undefined
     * for nothing.
     *
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For anything but an EquipmentSlot.
     */
    getEquipment(equipmentSlot: EquipmentSlot): ItemStack | undefined;
    /**
     * @remarks
     * The slot `equipmentSlot`, to read and change in place.
     *
     * @throws `TypeError`
     * For anything but an EquipmentSlot.
     */
    getEquipmentSlot(equipmentSlot: EquipmentSlot): ContainerSlot;
    /**
     * @remarks
     * Puts a copy of `itemStack` in `equipmentSlot`, or with undefined,
     * empties it. Returns whether it could: armour only goes where it's
     * worn, and the head takes heads and carved pumpkins too.
     *
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For anything but an EquipmentSlot, or an ItemStack.
     */
    setEquipment(equipmentSlot: EquipmentSlot, itemStack?: ItemStack): boolean;
}

/**
 * A player in the game. What they are and where reads the server as it's
 * asked; once they've left, only their `id` and `name` do, and the rest
 * throws {@link InvalidEntityError}.
 */
export class Player {
    private constructor();
    /**
     * @remarks
     * Their ID while they're in the game, which reads even once they've left. Another player gets a new one.
     */
    readonly id: string;
    /**
     * @remarks
     * `minecraft:player`.
     */
    readonly typeId: string;
    /**
     * @remarks
     * Their name, as they logged in with it, which reads even once they've left.
     */
    readonly name: string;
    /**
     * @remarks
     * Kore's own: their Xbox user ID, the same every time they join and
     * through a change of gamertag, so the one to keep for bans and the
     * like. Reads even once they've left. `undefined` for a player with
     * none, which only happens with `online-mode` off and no proxy passing
     * it on.
     */
    readonly xuid?: string;
    /**
     * @remarks
     * Kore's own: the name of the world they're in, as `@kore-bds/admin`'s
     * `server.transferPlayer` moves them by.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly worldName: string;
    /**
     * @remarks
     * The name shown above their head: their name, so far.
     */
    readonly nameTag: string;
    /**
     * @remarks
     * Whether they're still in the game.
     */
    readonly isValid: boolean;
    /**
     * @remarks
     * Where their feet are.
     */
    readonly location: Vector3;
    /**
     * @remarks
     * The dimension they're in.
     */
    readonly dimension: Dimension;
    /**
     * @remarks
     * The way they're looking.
     *
     * @throws {@link InvalidEntityError}
     */
    getRotation(): Vector2;
    /**
     * @remarks
     * Their game mode.
     *
     * @throws {@link InvalidEntityError}
     */
    getGameMode(): GameMode;
    /**
     * @remarks
     * Changes their game mode, as `/gamemode` does.
     *
     * @throws {@link InvalidEntityError}
     */
    setGameMode(gameMode: GameMode): void;
    /**
     * @remarks
     * Who they are on the world's scoreboard, or `undefined` if they've
     * never held a score. It lasts between sessions.
     *
     * @throws {@link InvalidEntityError}
     */
    readonly scoreboardIdentity?: ScoreboardIdentity;
    /**
     * @remarks
     * Whether they're an operator, by the server's `permissions.json`.
     *
     * @throws {@link InvalidEntityError}
     */
    isOperator(): boolean;
    /**
     * @remarks
     * Makes them an operator, or stops them being one, by the server's
     * `permissions.json`, as `/op` and `/deop` do. They're told, as those
     * commands tell them, and the commands they may run change at once.
     *
     * @returns
     * Whether that changed anything: false for an operator made one again.
     *
     * @throws {@link InvalidEntityError}
     */
    setOperator(operator: boolean): boolean;
    /**
     * @remarks
     * Gives them `tag`, as `/tag` does. Selectors pick them out by it,
     * with `tag=`, and it's saved with them. Every player's client then
     * completes `/tag`'s names with it.
     *
     * @returns
     * Whether they hadn't it already.
     *
     * @throws {@link InvalidEntityError}
     */
    addTag(tag: string): boolean;
    /**
     * @remarks
     * Takes `tag` off them, as `/tag` does.
     *
     * @returns
     * Whether they had it.
     *
     * @throws {@link InvalidEntityError}
     */
    removeTag(tag: string): boolean;
    /**
     * @remarks
     * Whether they have `tag`.
     *
     * @throws {@link InvalidEntityError}
     */
    hasTag(tag: string): boolean;
    /**
     * @remarks
     * Their tags, in the order they were given.
     *
     * @throws {@link InvalidEntityError}
     */
    getTags(): string[];
    /**
     * @remarks
     * Disconnects them, as `/kick` does, showing `reason` on their
     * disconnect screen if there is one. Everyone hears they left.
     *
     * @example
     * ```ts
     * player.kick("Stop griefing.");
     * ```
     *
     * @throws {@link InvalidEntityError}
     */
    kick(reason?: string): void;
    /**
     * @remarks
     * Shows them `message` in their chat: text, or rawtext, as `/tellraw` takes it.
     *
     * @throws {@link InvalidEntityError}
     */
    sendMessage(message: (RawMessage | string)[] | RawMessage | string): void;
    /**
     * @remarks
     * What they see on their screen, over the world: titles, the action bar
     * and the HUD.
     *
     * @example
     * ```ts
     * player.onScreenDisplay.setActionBar('§aYou found a secret!');
     * ```
     */
    readonly onScreenDisplay: ScreenDisplay;
    /**
     * @remarks
     * Their component of type `componentId`, by {@link EntityComponentTypes},
     * or `undefined` if they haven't one. Every player has absorption,
     * equippable, flight, health and inventory components.
     *
     * @example
     * ```ts
     * const flight = player.getComponent(EntityComponentTypes.Flight);
     * flight.allowFlight = true;
     * flight.setFlySpeed({ horizontal: 0.1 });
     * player.getComponent(EntityComponentTypes.Health).resetToMaxValue();
     * player.getComponent(EntityComponentTypes.Inventory).container.addItem(new ItemStack('bread', 8));
     * ```
     */
    getComponent<T extends string>(componentId: T): EntityComponentReturnType<T>;
    /**
     * @remarks
     * Every component they have.
     */
    getComponents(): EntityComponent[];
    /**
     * @remarks
     * Whether they have a component of type `componentId`.
     */
    hasComponent(componentId: string): boolean;
    /**
     * @remarks
     * What the plugin keeps on them as `identifier`, or undefined for
     * nothing. Each plugin's are its own: it never sees another's.
     *
     * @throws {@link InvalidEntityError}
     */
    getDynamicProperty(identifier: string): DynamicPropertyValue | undefined;
    /**
     * @remarks
     * The identifiers of what the plugin keeps on them.
     *
     * @throws {@link InvalidEntityError}
     */
    getDynamicPropertyIds(): string[];
    /**
     * @remarks
     * How many bytes what the plugin keeps on them takes, as UTF-8 JSON.
     *
     * @throws {@link InvalidEntityError}
     */
    getDynamicPropertyTotalByteCount(): number;
    /**
     * @remarks
     * Keeps `value` on them as `identifier`, or with undefined, takes it
     * away. It's saved with them, in the world they're in, and lasts as
     * long as their save does.
     *
     * @example
     * ```ts
     * player.setDynamicProperty('home', player.location);
     * const home = player.getDynamicProperty('home') as Vector3 | undefined;
     * ```
     * @throws {@link ArgumentOutOfBoundsError}
     * For an identifier, or text, longer than 32767 characters.
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     * For an empty identifier, or a value that isn't true or false, a
     * finite number, text or a Vector3.
     */
    setDynamicProperty(identifier: string, value?: DynamicPropertyValue): void;
    /**
     * @remarks
     * Keeps each of `values` on them, by its identifier, as
     * {@link setDynamicProperty} does.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * @throws {@link InvalidEntityError}
     * @throws `TypeError`
     */
    setDynamicProperties(values: Record<string, DynamicPropertyValue | undefined>): void;
    /**
     * @remarks
     * Takes away everything the plugin keeps on them.
     *
     * @throws {@link InvalidEntityError}
     */
    clearDynamicProperties(): void;
    /**
     * @remarks
     * Runs `commandString` as them, as if they'd typed it, whatever they
     * may run.
     */
    runCommand(commandString: string): CommandResult;
    /**
     * @remarks
     * Moves their feet to `location`, as `/tp` does, looking the way `teleportOptions` says, or as they did.
     *
     * @throws {@link InvalidEntityError}
     */
    teleport(location: Vector3, teleportOptions?: TeleportOptions): void;
}

/**
 * One of the world's events, which callbacks subscribe to.
 */
export class WorldEventSignal<T> {
    private constructor();
    /**
     * @remarks
     * Adds `callback`, which is called each time the event fires, after those added before it.
     *
     * @returns
     * The callback, to unsubscribe with.
     */
    subscribe(callback: (arg: T) => void): (arg: T) => void;
    /**
     * @remarks
     * Removes `callback`, so it isn't called again.
     */
    unsubscribe(callback: (arg: T) => void): void;
}

/**
 * A virtual container's event, which callbacks subscribe to: only the
 * plugin that made a container hears of it.
 */
export class VirtualContainerEventSignal<T> {
    private constructor();
    /**
     * @remarks
     * Adds `callback`, which is called each time the event fires, after
     * those added before it: for every virtual container the plugin made,
     * or only those in `options.containers`.
     *
     * @returns
     * The callback, to unsubscribe with.
     * @throws `TypeError`
     * For `containers` that aren't a list of virtual containers.
     */
    subscribe(callback: (arg: T) => void, options?: VirtualContainerEventOptions): (arg: T) => void;
    /**
     * @remarks
     * Removes `callback`, so it isn't called again.
     */
    unsubscribe(callback: (arg: T) => void): void;
}

/**
 * Which virtual containers a subscriber hears of.
 */
export interface VirtualContainerEventOptions {
    /**
     * @remarks
     * Only these: every one the plugin made, if it isn't given.
     */
    containers?: VirtualContainer[];
}

/**
 * Kore's own: a player about to change a slot of a virtual container, by
 * moving items in or out, as Script API has only once they have.
 */
export interface VirtualContainerItemChangeBeforeEvent {
    /**
     * @remarks
     * What's in the slot now, undefined if it's empty.
     */
    readonly beforeItemStack?: ItemStack;
    /**
     * @remarks
     * Set it to keep the player from changing the slot: their move is
     * turned down, and what they moved goes back where it was.
     */
    cancel: boolean;
    /**
     * @remarks
     * The container.
     */
    readonly container: VirtualContainer;
    /**
     * @remarks
     * What'll be in the slot, undefined if it'll be empty.
     */
    readonly itemStack?: ItemStack;
    /**
     * @remarks
     * The player changing it.
     */
    readonly player: Player;
    /**
     * @remarks
     * The slot, from 0.
     */
    readonly slot: number;
}

/**
 * A player who changed a slot of a virtual container, by moving items in
 * or out.
 */
export interface VirtualContainerItemChangeAfterEvent {
    /**
     * @remarks
     * What was in the slot, undefined if it was empty.
     */
    readonly beforeItemStack?: ItemStack;
    /**
     * @remarks
     * The container.
     */
    readonly container: VirtualContainer;
    /**
     * @remarks
     * What's in the slot now, undefined if it's empty.
     */
    readonly itemStack?: ItemStack;
    /**
     * @remarks
     * The player who changed it.
     */
    readonly player: Player;
    /**
     * @remarks
     * The slot, from 0.
     */
    readonly slot: number;
}

/**
 * A player who stopped looking into a virtual container.
 */
export interface VirtualContainerCloseAfterEvent {
    /**
     * @remarks
     * The container.
     */
    readonly container: VirtualContainer;
    /**
     * @remarks
     * What's in each of its slots as it closed, undefined for an empty one.
     */
    readonly items: (ItemStack | undefined)[];
    /**
     * @remarks
     * The player.
     */
    readonly player: Player;
    /**
     * @remarks
     * Why it closed.
     */
    readonly reason: VirtualContainerCloseReason;
}

/**
 * Why a player stopped looking into a virtual container.
 */
export enum VirtualContainerCloseReason {
    /**
     * @remarks
     * They closed it.
     */
    PlayerClosed = 'PlayerClosed',
    /**
     * @remarks
     * They died.
     */
    PlayerDied = 'PlayerDied',
    /**
     * @remarks
     * They left the server, or the world.
     */
    PlayerLeft = 'PlayerLeft',
    /**
     * @remarks
     * They went into spectator mode.
     */
    PlayerSpectating = 'PlayerSpectating',
    /**
     * @remarks
     * The server closed it: {@link VirtualContainer.close} did, they went
     * to another dimension, or the server stopped.
     */
    ServerClosed = 'ServerClosed',
    /**
     * @remarks
     * It couldn't be shown, as they had something else up, or were still
     * loading. Opening it again a moment later often works.
     */
    UserBusy = 'UserBusy',
}

/**
 * Why a virtual container can't be shown to a player.
 */
export enum VirtualContainerOpenErrorReason {
    /**
     * @remarks
     * They have a screen of items open already: their inventory, a chest's,
     * or a virtual container's.
     */
    ContainerScreenOpen = 'ContainerScreenOpen',
    /**
     * @remarks
     * They're dead.
     */
    PlayerDead = 'PlayerDead',
    /**
     * @remarks
     * They're not in the game yet.
     */
    PlayerNotReady = 'PlayerNotReady',
    /**
     * @remarks
     * They're asleep in a bed.
     */
    PlayerSleeping = 'PlayerSleeping',
    /**
     * @remarks
     * They're in spectator mode.
     */
    PlayerSpectating = 'PlayerSpectating',
    /**
     * @remarks
     * A virtual container the server closed is still closing on their
     * screen. It's done within moments.
     */
    PreviousScreenClosing = 'PreviousScreenClosing',
}

/**
 * Slots that are nowhere in the world, as Script API's
 * `VirtualContainer`: a plugin fills them, and shows them to players in a
 * chest's screen, who move items in and out as they would a chest's. They
 * last as long as the plugin that made them is running.
 *
 * @example
 * ```ts
 * const shop = world.virtualContainerManager.create({ size: 27, title: 'Shop' });
 * shop.setItem(13, new ItemStack('minecraft:diamond'));
 * shop.open(player);
 * ```
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class VirtualContainer extends Container {
    private constructor();
    /**
     * @remarks
     * The text at the top of its screen.
     */
    readonly title: string;
    /**
     * @remarks
     * Closes it for `player`, or with none, for everyone looking in. Each
     * hears it close as {@link VirtualContainerCloseReason.ServerClosed}.
     *
     * @returns
     * How many players it closed it for.
     * @throws `TypeError`
     * For anything but a {@link Player}.
     * @throws
     * An `Error` in a `virtualContainerItemChange` before event.
     */
    close(player?: Player): number;
    /**
     * @remarks
     * The players looking in.
     */
    getViewers(): Player[];
    /**
     * @remarks
     * Shows it to `player`, in a chest's screen. A screen the client
     * can't show closes at once, as
     * {@link VirtualContainerCloseReason.UserBusy}.
     *
     * @throws {@link VirtualContainerOpenError}
     * If it can't, with why.
     * @throws {@link InvalidEntityError}
     * For a player who's left.
     * @throws `TypeError`
     * For anything but a {@link Player}.
     * @throws
     * An `Error` in a `virtualContainerItemChange` before event.
     */
    open(player: Player): void;
}

/**
 * Thrown when a virtual container can't be shown to a player.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class VirtualContainerOpenError extends Error {
    private constructor();
    /**
     * @remarks
     * Why it can't.
     */
    readonly reason: VirtualContainerOpenErrorReason;
}

/**
 * What a virtual container is made with.
 */
export interface VirtualContainerOptions {
    /**
     * @remarks
     * How many slots it has: 1 to 54, shown in rows of 9.
     */
    size: number;
    /**
     * @remarks
     * The text at the top of its screen: a translation key, like
     * `container.chest`, is shown in the player's language. None, if it
     * isn't given.
     */
    title?: string;
}

/**
 * What makes virtual containers, as Script API's
 * `VirtualContainerManager`: {@link World.virtualContainerManager}.
 */
export class VirtualContainerManager {
    private constructor();
    /**
     * @remarks
     * Makes a virtual container, empty.
     *
     * @throws {@link PropertyOutOfBoundsError}
     * For a size that isn't a whole number from 1 to 54, or a title longer
     * than 256 characters.
     * @throws `TypeError`
     * For a size that isn't a number, or a title that isn't text.
     */
    create(options: VirtualContainerOptions): VirtualContainer;
}

/**
 * A player about to send a chat message.
 */
export interface ChatSendBeforeEvent {
    /**
     * @remarks
     * The player sending it.
     */
    readonly sender: Player;
    /**
     * @remarks
     * What they're saying.
     */
    readonly message: string;
    /**
     * @remarks
     * Set to keep the message from going out.
     */
    cancel: boolean;
}

/**
 * A player who sent a chat message.
 */
export interface ChatSendAfterEvent {
    /**
     * @remarks
     * The player who sent it.
     */
    readonly sender: Player;
    /**
     * @remarks
     * What they said.
     */
    readonly message: string;
}

/**
 * A player about to break a block.
 */
export interface PlayerBreakBlockBeforeEvent {
    /**
     * @remarks
     * The player breaking it.
     */
    readonly player: Player;
    /**
     * @remarks
     * The block about to break.
     */
    readonly block: Block;
    /**
     * @remarks
     * Set to keep it whole.
     */
    cancel: boolean;
}

/**
 * A player who broke a block.
 */
export interface PlayerBreakBlockAfterEvent {
    /**
     * @remarks
     * The player who broke it.
     */
    readonly player: Player;
    /**
     * @remarks
     * Where the block was, which is air now.
     */
    readonly block: Block;
    /**
     * @remarks
     * The kind of block it was.
     */
    readonly brokenBlockPermutation: BlockPermutation;
}

/**
 * A player about to place a block.
 */
export interface PlayerPlaceBlockBeforeEvent {
    /**
     * @remarks
     * The player placing it.
     */
    readonly player: Player;
    /**
     * @remarks
     * Where the block goes, which is what it replaces until it does.
     */
    readonly block: Block;
    /**
     * @remarks
     * The kind of block about to be placed.
     */
    readonly permutationToPlace: BlockPermutation;
    /**
     * @remarks
     * Set to keep it from being placed.
     */
    cancel: boolean;
}

/**
 * A player who placed a block.
 */
export interface PlayerPlaceBlockAfterEvent {
    /**
     * @remarks
     * The player who placed it.
     */
    readonly player: Player;
    /**
     * @remarks
     * The block placed.
     */
    readonly block: Block;
}

/**
 * A player who appeared in the world.
 */
export interface PlayerSpawnAfterEvent {
    /**
     * @remarks
     * The player who appeared.
     */
    readonly player: Player;
    /**
     * @remarks
     * Whether it's as they joined, rather than a respawn.
     */
    readonly initialSpawn: boolean;
}

/**
 * A player who joined and has finished loading.
 */
export interface PlayerLoadAfterEvent {
    /**
     * @remarks
     * The player, who can see and play in the world now.
     */
    readonly player: Player;
}

/**
 * Kore's own: which of Kore's movement checks caught a player. `reach`
 * moving farther in one tick than any way of moving goes, `flying`
 * jumping off nothing, as a fly hack does, and `vehicle` steering a boat
 * or a horse farther than it goes.
 */
export type MovementCheck = 'reach' | 'flying' | 'vehicle';

/**
 * Kore's own: one of Kore's movement checks caught a player, who's about
 * to be put back, and kicked, if it's happened too often.
 */
export interface PlayerViolationBeforeEvent {
    /**
     * @remarks
     * The player caught.
     */
    readonly player: Player;
    /**
     * @remarks
     * The check that caught them.
     */
    readonly check: MovementCheck;
    /**
     * @remarks
     * What they did, as the server's log says it, like
     * `moved 20.0 blocks across and 0.0 up in one input`.
     */
    readonly detail: string;
    /**
     * @remarks
     * Whether this time kicks them, as the check has caught them too often
     * in the last five seconds.
     */
    readonly kicks: boolean;
    /**
     * @remarks
     * Set to let what they did be, as a plugin that moves players itself
     * does: they aren't put back or kicked, and it doesn't count against
     * them.
     */
    cancel: boolean;
}

/**
 * A player about to leave the game.
 */
export interface PlayerLeaveBeforeEvent {
    /**
     * @remarks
     * The player, still in the game.
     */
    readonly player: Player;
}

/**
 * A player who left the game.
 */
export interface PlayerLeaveAfterEvent {
    /**
     * @remarks
     * The ID they had.
     */
    readonly playerId: string;
    /**
     * @remarks
     * Their name.
     */
    readonly playerName: string;
}

/**
 * What hurt someone.
 */
export interface EntityDamageSource {
    /**
     * @remarks
     * What it was.
     */
    readonly cause: EntityDamageCause;
    /**
     * @remarks
     * The player who did it, if it was one. Mobs aren't given, so far.
     */
    readonly damagingEntity?: Player;
}

/**
 * A player who was hurt.
 */
export interface EntityHurtAfterEvent {
    /**
     * @remarks
     * The player hurt. Only players, so far.
     */
    readonly hurtEntity: Player;
    /**
     * @remarks
     * How much health they lost, in half hearts, after their armour.
     */
    readonly damage: number;
    /**
     * @remarks
     * What hurt them.
     */
    readonly damageSource: EntityDamageSource;
}

/**
 * A player who died.
 */
export interface EntityDieAfterEvent {
    /**
     * @remarks
     * The player who died. Only players, so far.
     */
    readonly deadEntity: Player;
    /**
     * @remarks
     * What killed them.
     */
    readonly damageSource: EntityDamageSource;
}

/**
 * A player about to change game mode.
 */
export interface PlayerGameModeChangeBeforeEvent {
    /**
     * @remarks
     * The player changing.
     */
    readonly player: Player;
    /**
     * @remarks
     * The game mode they're in.
     */
    readonly fromGameMode: GameMode;
    /**
     * @remarks
     * The game mode they'd go into.
     */
    readonly toGameMode: GameMode;
    /**
     * @remarks
     * Set to keep them in the game mode they're in.
     */
    cancel: boolean;
}

/**
 * A player who changed game mode.
 */
export interface PlayerGameModeChangeAfterEvent {
    /**
     * @remarks
     * The player who changed.
     */
    readonly player: Player;
    /**
     * @remarks
     * The game mode they were in.
     */
    readonly fromGameMode: GameMode;
    /**
     * @remarks
     * The game mode they're in now.
     */
    readonly toGameMode: GameMode;
}

/**
 * A player about to click a block with what they hold, or their hand.
 */
export interface PlayerInteractWithBlockBeforeEvent {
    /**
     * @remarks
     * The player clicking.
     */
    readonly player: Player;
    /**
     * @remarks
     * The block clicked.
     */
    readonly block: Block;
    /**
     * @remarks
     * The face of it clicked.
     */
    readonly blockFace: Direction;
    /**
     * @remarks
     * Where on the block it was clicked, from its lowest north-west corner,
     * each of x, y and z 0 to 1.
     */
    readonly faceLocation: Vector3;
    /**
     * @remarks
     * What they hold, or undefined for nothing.
     */
    readonly itemStack?: ItemStack;
    /**
     * @remarks
     * Whether it's the press of the button. While it's held, the click
     * comes again and again, with this false.
     */
    readonly isFirstEvent: boolean;
    /**
     * @remarks
     * Set to keep it from doing anything: nothing's used or placed, and
     * the player sees the block and their items as they were.
     */
    cancel: boolean;
}

/**
 * A player who clicked a block with what they hold, or their hand.
 */
export interface PlayerInteractWithBlockAfterEvent {
    /**
     * @remarks
     * The player who clicked.
     */
    readonly player: Player;
    /**
     * @remarks
     * The block clicked.
     */
    readonly block: Block;
    /**
     * @remarks
     * The face of it clicked.
     */
    readonly blockFace: Direction;
    /**
     * @remarks
     * Where on the block it was clicked, from its lowest north-west corner,
     * each of x, y and z 0 to 1.
     */
    readonly faceLocation: Vector3;
    /**
     * @remarks
     * What they held as they clicked, or undefined for nothing.
     */
    readonly beforeItemStack?: ItemStack;
    /**
     * @remarks
     * What they hold now, which the click may have used up or changed, or
     * undefined for nothing.
     */
    readonly itemStack?: ItemStack;
    /**
     * @remarks
     * Whether it was the press of the button, rather than the click coming
     * again as it's held.
     */
    readonly isFirstEvent: boolean;
}

/**
 * A player about to use what they hold in the air.
 */
export interface ItemUseBeforeEvent {
    /**
     * @remarks
     * The player using it.
     */
    readonly source: Player;
    /**
     * @remarks
     * What they're using.
     */
    readonly itemStack: ItemStack;
    /**
     * @remarks
     * Set to keep it from being used: nothing's eaten, thrown, drawn or put
     * on, and the player sees their items as they were.
     */
    cancel: boolean;
}

/**
 * A player who used what they hold in the air.
 */
export interface ItemUseAfterEvent {
    /**
     * @remarks
     * The player who used it.
     */
    readonly source: Player;
    /**
     * @remarks
     * What they used, as it was.
     */
    readonly itemStack: ItemStack;
}

/**
 * A player who picked another hotbar slot to hold.
 */
export interface PlayerHotbarSelectedSlotChangeAfterEvent {
    /**
     * @remarks
     * The player.
     */
    readonly player: Player;
    /**
     * @remarks
     * The slot they held, 0 to 8.
     */
    readonly previousSlotSelected: number;
    /**
     * @remarks
     * The slot they hold now, 0 to 8.
     */
    readonly newSlotSelected: number;
    /**
     * @remarks
     * What's in it, or undefined for nothing.
     */
    readonly itemStack?: ItemStack;
}

/**
 * A player who pushed a button.
 */
export interface ButtonPushAfterEvent {
    /**
     * @remarks
     * The player who pushed it.
     */
    readonly source: Player;
    /**
     * @remarks
     * The button.
     */
    readonly block: Block;
    /**
     * @remarks
     * The dimension it's in.
     */
    readonly dimension: Dimension;
}

/**
 * A player who pulled a lever.
 */
export interface LeverActionAfterEvent {
    /**
     * @remarks
     * The player who pulled it.
     */
    readonly player: Player;
    /**
     * @remarks
     * The lever.
     */
    readonly block: Block;
    /**
     * @remarks
     * The dimension it's in.
     */
    readonly dimension: Dimension;
    /**
     * @remarks
     * Whether it's on now, powering what it's wired to.
     */
    readonly isPowered: boolean;
}

/**
 * The world's weather, which changed.
 */
export interface WeatherChangeAfterEvent {
    /**
     * @remarks
     * The dimension whose weather it is. Every dimension of a world shares
     * its overworld's weather.
     */
    readonly dimension: Dimension;
    /**
     * @remarks
     * The weather it was.
     */
    readonly previousWeather: WeatherType;
    /**
     * @remarks
     * The weather it is now.
     */
    readonly newWeather: WeatherType;
}

/**
 * A player about to be hurt.
 */
export interface EntityHurtBeforeEvent {
    /**
     * @remarks
     * The player about to be hurt. Only players, so far.
     */
    readonly hurtEntity: Player;
    /**
     * @remarks
     * How much health they'll lose, in half hearts, after their armour.
     * Set it to change how much: none or more. Any other value is left as
     * it was, which the server's log says.
     */
    damage: number;
    /**
     * @remarks
     * What's hurting them.
     */
    readonly damageSource: EntityDamageSource;
    /**
     * @remarks
     * Set to keep them from being hurt.
     */
    cancel: boolean;
}

/**
 * What healed someone.
 */
export interface EntityHealSource {
    /**
     * @remarks
     * What it was.
     */
    readonly cause: EntityHealCause;
}

/**
 * A player about to heal.
 */
export interface EntityHealBeforeEvent {
    /**
     * @remarks
     * The player about to heal. Only players, so far.
     */
    readonly healedEntity: Player;
    /**
     * @remarks
     * How much health they'll get back, in half hearts, up to what they
     * can have. Set it to change how much: none or more.
     */
    healing: number;
    /**
     * @remarks
     * What's healing them.
     */
    readonly healSource: EntityHealSource;
    /**
     * @remarks
     * Set to keep them from healing.
     */
    cancel: boolean;
}

/**
 * A player who healed.
 */
export interface EntityHealAfterEvent {
    /**
     * @remarks
     * The player who healed. Only players, so far.
     */
    readonly healedEntity: Player;
    /**
     * @remarks
     * How much health they were given, in half hearts, before it was
     * capped at what they can have.
     */
    readonly healing: number;
    /**
     * @remarks
     * What healed them.
     */
    readonly healSource: EntityHealSource;
}

/**
 * A player whose health changed.
 */
export interface EntityHealthChangedAfterEvent {
    /**
     * @remarks
     * The player. Only players, so far.
     */
    readonly entity: Player;
    /**
     * @remarks
     * Their health before, in half hearts.
     */
    readonly oldValue: number;
    /**
     * @remarks
     * Their health now, in half hearts.
     */
    readonly newValue: number;
}

/**
 * A player about to be given an effect.
 */
export interface EffectAddBeforeEvent {
    /**
     * @remarks
     * The player. Only players, so far.
     */
    readonly entity: Player;
    /**
     * @remarks
     * Which effect, like `minecraft:speed`.
     */
    readonly effectType: string;
    /**
     * @remarks
     * How long they'll have it, in ticks, or -1 for ever. Set it to change
     * how long: 1 tick or more, or -1.
     */
    duration: number;
    /**
     * @remarks
     * Set to keep them from getting it.
     */
    cancel: boolean;
}

/**
 * A player who was given an effect.
 */
export interface EffectAddAfterEvent {
    /**
     * @remarks
     * The player. Only players, so far.
     */
    readonly entity: Player;
    /**
     * @remarks
     * The effect they were given.
     */
    readonly effect: Effect;
}

/**
 * A player who picked up items.
 */
export interface EntityItemPickupAfterEvent {
    /**
     * @remarks
     * The player. Only players, so far.
     */
    readonly entity: Player;
    /**
     * @remarks
     * What they picked up: as many as fit, which may be fewer than lay there.
     */
    readonly items: ItemStack[];
}

/**
 * A player who started sneaking.
 */
export interface EntityStartSneakingAfterEvent {
    /**
     * @remarks
     * The player. Only players, so far.
     */
    readonly entity: Player;
}

/**
 * A player who stopped sneaking.
 */
export interface EntityStopSneakingAfterEvent {
    /**
     * @remarks
     * The player. Only players, so far.
     */
    readonly entity: Player;
}

/**
 * A player joining the world.
 */
export interface PlayerJoinAfterEvent {
    /**
     * @remarks
     * The ID they have.
     */
    readonly playerId: string;
    /**
     * @remarks
     * Their name.
     */
    readonly playerName: string;
}

/**
 * A player who started breaking a block.
 */
export interface PlayerStartBreakingBlockAfterEvent {
    /**
     * @remarks
     * The player.
     */
    readonly player: Player;
    /**
     * @remarks
     * The block they're breaking.
     */
    readonly block: Block;
    /**
     * @remarks
     * The kind of block it is.
     */
    readonly blockPermutation: BlockPermutation;
    /**
     * @remarks
     * The face of it they hit.
     */
    readonly face: Direction;
    /**
     * @remarks
     * What they hold, or undefined for nothing.
     */
    readonly heldItemStack?: ItemStack;
}

/**
 * A player about to go to another dimension. Kore's own: Script API has
 * only the after event.
 */
export interface PlayerDimensionChangeBeforeEvent {
    /**
     * @remarks
     * The player.
     */
    readonly player: Player;
    /**
     * @remarks
     * The dimension they're in.
     */
    readonly fromDimension: Dimension;
    /**
     * @remarks
     * Where their feet are in it.
     */
    readonly fromLocation: Vector3;
    /**
     * @remarks
     * The dimension they're going to.
     */
    readonly toDimension: Dimension;
    /**
     * @remarks
     * Where their feet will be in it. Going through a nether portal with
     * none near the other side, it's the spot one will be built near.
     */
    readonly toLocation: Vector3;
    /**
     * @remarks
     * How they're going.
     */
    readonly source: PlayerDimensionChangeSource;
    /**
     * @remarks
     * Set to keep them where they are: they can't go through the portal
     * again until they step out of it. A respawn can't be stopped, as
     * the player has respawned already.
     */
    cancel: boolean;
}

/**
 * A player who went to another dimension.
 */
export interface PlayerDimensionChangeAfterEvent {
    /**
     * @remarks
     * The player.
     */
    readonly player: Player;
    /**
     * @remarks
     * The dimension they left.
     */
    readonly fromDimension: Dimension;
    /**
     * @remarks
     * Where their feet were in it.
     */
    readonly fromLocation: Vector3;
    /**
     * @remarks
     * The dimension they're in now.
     */
    readonly toDimension: Dimension;
    /**
     * @remarks
     * Where their feet are in it.
     */
    readonly toLocation: Vector3;
    /**
     * @remarks
     * How they came there.
     */
    readonly source: PlayerDimensionChangeSource;
}

/**
 * The world's weather, about to change.
 */
export interface WeatherChangeBeforeEvent {
    /**
     * @remarks
     * The weather it is.
     */
    readonly previousWeather: WeatherType;
    /**
     * @remarks
     * The weather it's changing to. Set it to change to other weather.
     */
    newWeather: WeatherType;
    /**
     * @remarks
     * How long the new weather lasts, in ticks, before it changes by
     * itself. Set it to change how long: 1 tick or more.
     */
    duration: number;
    /**
     * @remarks
     * Set to keep the weather as it is.
     */
    cancel: boolean;
}

/**
 * The events that fire before something happens, which can stop it.
 */
export class WorldBeforeEvents {
    private constructor();
    /**
     * @remarks
     * A player about to send a chat message, before anyone sees it.
     * Set `cancel` to keep it from going out.
     */
    readonly chatSend: WorldEventSignal<ChatSendBeforeEvent>;
    /**
     * @remarks
     * A player about to be given an effect, by a potion, food, a beacon,
     * `/effect` or anything else. Set `duration` to change how long they
     * have it, or `cancel` to keep them from getting it. Effects that act
     * at once, like Instant Health, come as `entityHeal` or `entityHurt`.
     */
    readonly effectAdd: WorldEventSignal<EffectAddBeforeEvent>;
    /**
     * @remarks
     * A player about to heal. Set `healing` to change how much, or
     * `cancel` to keep them from healing.
     */
    readonly entityHeal: WorldEventSignal<EntityHealBeforeEvent>;
    /**
     * @remarks
     * A player about to be hurt, after their armour, by a hurt that will
     * land. Set `damage` to change how much, or `cancel` to keep them from
     * being hurt.
     *
     * @example
     * ```ts
     * world.beforeEvents.entityHurt.subscribe((event) => {
     *     if (event.damageSource.cause === EntityDamageCause.fall) event.damage /= 2;
     * });
     * ```
     */
    readonly entityHurt: WorldEventSignal<EntityHurtBeforeEvent>;
    /**
     * @remarks
     * A player about to use what they hold in the air: eat it, throw it,
     * draw it, or put it on. Set `cancel` to keep it from being used.
     */
    readonly itemUse: WorldEventSignal<ItemUseBeforeEvent>;
    /**
     * @remarks
     * A player about to break a block, before it breaks.
     * Set `cancel` to keep it whole: the player sees it put back.
     */
    readonly playerBreakBlock: WorldEventSignal<PlayerBreakBlockBeforeEvent>;
    /**
     * @remarks
     * A player about to go to another dimension, through a portal or as
     * they respawn. Set `cancel` to keep them where they are, for a
     * portal: a respawn can't be stopped. It's Kore's own, as Script API
     * has only the after event.
     *
     * @example
     * ```ts
     * world.beforeEvents.playerDimensionChange.subscribe((event) => {
     *     if (event.toDimension.id === 'minecraft:the_end' && !event.player.hasTag('dragon_ready')) {
     *         event.cancel = true;
     *         event.player.sendMessage('The End is closed for now.');
     *     }
     * });
     * ```
     */
    readonly playerDimensionChange: WorldEventSignal<PlayerDimensionChangeBeforeEvent>;
    /**
     * @remarks
     * A player about to change game mode, by a command or a plugin.
     * Set `cancel` to keep them in the one they're in.
     */
    readonly playerGameModeChange: WorldEventSignal<PlayerGameModeChangeBeforeEvent>;
    /**
     * @remarks
     * A player about to click a block: to use it, like a door or a chest,
     * to use what they hold on it, or to place a block against it. It
     * comes again and again while the button's held. Set `cancel` to keep
     * the click from doing anything.
     *
     * @example
     * ```ts
     * world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
     *     if (event.block.typeId === 'minecraft:chest' && !event.player.hasTag('trusted')) {
     *         event.cancel = true;
     *     }
     * });
     * ```
     */
    readonly playerInteractWithBlock: WorldEventSignal<PlayerInteractWithBlockBeforeEvent>;
    /**
     * @remarks
     * A player about to leave the game, while they can still be reached.
     * It can't be stopped.
     */
    readonly playerLeave: WorldEventSignal<PlayerLeaveBeforeEvent>;
    /**
     * @remarks
     * A player about to place a block, before it's placed.
     * Set `cancel` to keep it from being placed.
     */
    readonly playerPlaceBlock: WorldEventSignal<PlayerPlaceBlockBeforeEvent>;
    /**
     * @remarks
     * Kore's own: one of Kore's movement checks, which kore.json's
     * `movementChecks` turns on and off, caught a player. Set `cancel` to
     * let what they did be.
     */
    readonly playerViolation: WorldEventSignal<PlayerViolationBeforeEvent>;
    /**
     * @remarks
     * The world's weather about to change, by its own cycle or
     * `/weather`. Set `newWeather` or `duration` to change it, or `cancel`
     * to keep the weather as it is.
     */
    readonly weatherChange: WorldEventSignal<WeatherChangeBeforeEvent>;
    /**
     * @remarks
     * Kore's own: a player about to change a slot of a virtual container
     * the plugin made. Set `cancel` to turn their move down, as a menu
     * whose items stay put does. Subscribers can't change virtual
     * containers as it fires: do it in `system.run`.
     */
    readonly virtualContainerItemChange: VirtualContainerEventSignal<VirtualContainerItemChangeBeforeEvent>;
}

/**
 * The events that fire once something's happened.
 */
export class WorldAfterEvents {
    private constructor();
    /**
     * @remarks
     * A player pushed a button in.
     */
    readonly buttonPush: WorldEventSignal<ButtonPushAfterEvent>;
    /**
     * @remarks
     * A player sent a chat message, and everyone in the game has it.
     */
    readonly chatSend: WorldEventSignal<ChatSendAfterEvent>;
    /**
     * @remarks
     * A player was given an effect.
     */
    readonly effectAdd: WorldEventSignal<EffectAddAfterEvent>;
    /**
     * @remarks
     * A player died, of whatever `damageSource` says. Only players, so far.
     *
     * @example
     * ```ts
     * world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => {
     *     const killer = damageSource.damagingEntity;
     *     if (killer) killer.sendMessage(`You took down ${deadEntity.name}!`);
     * });
     * ```
     */
    readonly entityDie: WorldEventSignal<EntityDieAfterEvent>;
    /**
     * @remarks
     * A player healed. Only players, so far.
     */
    readonly entityHeal: WorldEventSignal<EntityHealAfterEvent>;
    /**
     * @remarks
     * A player's health changed, by a hurt, healing, or anything else,
     * like respawning. Only players, so far.
     */
    readonly entityHealthChanged: WorldEventSignal<EntityHealthChangedAfterEvent>;
    /**
     * @remarks
     * A player was hurt, and lost `damage` health. It comes before
     * `entityDie`, for the hurt that kills them. Only players, so far.
     */
    readonly entityHurt: WorldEventSignal<EntityHurtAfterEvent>;
    /**
     * @remarks
     * A player picked up items from the ground. Only players, so far.
     */
    readonly entityItemPickup: WorldEventSignal<EntityItemPickupAfterEvent>;
    /**
     * @remarks
     * A player started sneaking. Only players, so far.
     */
    readonly entityStartSneaking: WorldEventSignal<EntityStartSneakingAfterEvent>;
    /**
     * @remarks
     * A player stopped sneaking. Only players, so far.
     */
    readonly entityStopSneaking: WorldEventSignal<EntityStopSneakingAfterEvent>;
    /**
     * @remarks
     * A player used what they hold in the air: ate it, threw it, drew it,
     * or put it on.
     */
    readonly itemUse: WorldEventSignal<ItemUseAfterEvent>;
    /**
     * @remarks
     * A player pulled a lever, on or off, as `isPowered` says.
     */
    readonly leverAction: WorldEventSignal<LeverActionAfterEvent>;
    /**
     * @remarks
     * A player broke a block. Where it was is air now, and
     * `brokenBlockPermutation` says what it was.
     */
    readonly playerBreakBlock: WorldEventSignal<PlayerBreakBlockAfterEvent>;
    /**
     * @remarks
     * A player went to another dimension, through a portal or as they
     * respawned.
     */
    readonly playerDimensionChange: WorldEventSignal<PlayerDimensionChangeAfterEvent>;
    /**
     * @remarks
     * A player changed game mode, and their client has it.
     */
    readonly playerGameModeChange: WorldEventSignal<PlayerGameModeChangeAfterEvent>;
    /**
     * @remarks
     * A player picked another hotbar slot to hold, by scrolling, a key, or
     * picking a block.
     */
    readonly playerHotbarSelectedSlotChange: WorldEventSignal<PlayerHotbarSelectedSlotChangeAfterEvent>;
    /**
     * @remarks
     * A player clicked a block, and what the click does is done.
     */
    readonly playerInteractWithBlock: WorldEventSignal<PlayerInteractWithBlockAfterEvent>;
    /**
     * @remarks
     * A player is joining the world, from outside the server or another
     * world: only their ID and name, as they aren't in it yet.
     * `playerSpawn` comes next.
     */
    readonly playerJoin: WorldEventSignal<PlayerJoinAfterEvent>;
    /**
     * @remarks
     * A player left the game. Only their ID and name are left.
     */
    readonly playerLeave: WorldEventSignal<PlayerLeaveAfterEvent>;
    /**
     * @remarks
     * A player who joined has finished loading: their loading screen has
     * closed, and they can see and play in the world. It comes after
     * `playerSpawn`, once a join, so it's the moment for
     * what they should see or feel, like a welcome or flight.
     *
     * @example
     * ```ts
     * world.afterEvents.playerLoad.subscribe(({ player }) => {
     *     player.sendMessage('Welcome!');
     * });
     * ```
     */
    readonly playerLoad: WorldEventSignal<PlayerLoadAfterEvent>;
    /**
     * @remarks
     * A player placed a block, and everyone around sees it.
     */
    readonly playerPlaceBlock: WorldEventSignal<PlayerPlaceBlockAfterEvent>;
    /**
     * @remarks
     * A player appeared in the world: as they joined, when
     * `initialSpawn` is true, or as they respawned.
     */
    readonly playerSpawn: WorldEventSignal<PlayerSpawnAfterEvent>;
    /**
     * @remarks
     * A player started breaking a block, in survival, hitting it.
     */
    readonly playerStartBreakingBlock: WorldEventSignal<PlayerStartBreakingBlockAfterEvent>;
    /**
     * @remarks
     * The world's weather changed, by its own cycle or `/weather`.
     */
    readonly weatherChange: WorldEventSignal<WeatherChangeAfterEvent>;
    /**
     * @remarks
     * A player stopped looking into a virtual container the plugin made.
     */
    readonly virtualContainerClose: VirtualContainerEventSignal<VirtualContainerCloseAfterEvent>;
    /**
     * @remarks
     * A player changed a slot of a virtual container the plugin made.
     */
    readonly virtualContainerItemChange: VirtualContainerEventSignal<VirtualContainerItemChangeAfterEvent>;
}

/**
 * The world the server plays, as Script API's `World`. It can be reached
 * once the server's started: from events, and timers.
 */
export class World {
    private constructor();
    /**
     * @remarks
     * The events that fire before something happens, which can stop it.
     */
    readonly beforeEvents: WorldBeforeEvents;
    /**
     * @remarks
     * The events that fire once something's happened.
     */
    readonly afterEvents: WorldAfterEvents;
    /**
     * @remarks
     * The world's scoreboard: its objectives, their scores, and what's shown
     * where. It's saved with the world, as BDS saves it.
     */
    readonly scoreboard: Scoreboard;
    /**
     * @remarks
     * What makes virtual containers.
     */
    readonly virtualContainerManager: VirtualContainerManager;
    /**
     * @remarks
     * Every player in the game.
     *
     * @throws
     * An `Error` before the world's open, as the server starts.
     */
    getAllPlayers(): Player[];
    /**
     * @remarks
     * The players in the game, as {@link World.getAllPlayers} gives them.
     */
    getPlayers(): Player[];
    /**
     * @remarks
     * The dimension `dimensionId` names: `overworld`, `nether` or
     * `the_end`, with `minecraft:` before it or not.
     *
     * @throws
     * An `Error` for any other name.
     */
    getDimension(dimensionId: string): Dimension;
    /**
     * @remarks
     * Shows everyone in the game `message`.
     */
    sendMessage(message: (RawMessage | string)[] | RawMessage | string): void;
    /**
     * @remarks
     * What the plugin keeps on the world as `identifier`, or undefined for
     * nothing. Each plugin's are its own: it never sees another's.
     */
    getDynamicProperty(identifier: string): DynamicPropertyValue | undefined;
    /**
     * @remarks
     * The identifiers of what the plugin keeps on the world.
     */
    getDynamicPropertyIds(): string[];
    /**
     * @remarks
     * How many bytes what the plugin keeps on the world takes, as UTF-8
     * JSON.
     */
    getDynamicPropertyTotalByteCount(): number;
    /**
     * @remarks
     * Keeps `value` on the world as `identifier`, or with undefined, takes
     * it away. The world saves it, and has it again when it opens.
     *
     * @example
     * ```ts
     * const visits = (world.getDynamicProperty('visits') as number | undefined) ?? 0;
     * world.setDynamicProperty('visits', visits + 1);
     * ```
     * @throws {@link ArgumentOutOfBoundsError}
     * For an identifier, or text, longer than 32767 characters.
     * @throws `TypeError`
     * For an empty identifier, or a value that isn't true or false, a
     * finite number, text or a Vector3.
     */
    setDynamicProperty(identifier: string, value?: DynamicPropertyValue): void;
    /**
     * @remarks
     * Keeps each of `values` on the world, by its identifier, as
     * {@link setDynamicProperty} does.
     *
     * @throws {@link ArgumentOutOfBoundsError}
     * @throws `TypeError`
     */
    setDynamicProperties(values: Record<string, DynamicPropertyValue | undefined>): void;
    /**
     * @remarks
     * Takes away everything the plugin keeps on the world.
     */
    clearDynamicProperties(): void;
}

/**
 * Thrown reaching a player who's left the game.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class InvalidEntityError extends Error {
    private constructor();
}

/**
 * Thrown for a number out of the range it can be, like a title's duration
 * under 0.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class ArgumentOutOfBoundsError extends Error {
    private constructor();
}

/**
 * Thrown for a setting out of the range it can be, like a virtual
 * container's size over 54.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class PropertyOutOfBoundsError extends Error {
    private constructor();
}

/**
 * Kore's own: thrown using a {@link BossBar} that's been taken away.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class InvalidBossBarError extends Error {
    private constructor();
}

/**
 * Kore's own: thrown using a {@link Sidebar} that's been taken away.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class InvalidSidebarError extends Error {
    private constructor();
}

/**
 * Thrown reaching a block outside the world.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class LocationOutOfWorldBoundariesError extends Error {
    private constructor();
}

/**
 * Thrown by {@link WorldRegistry.registerWorld} for a world already
 * registered.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class WorldAlreadyRegisteredError extends Error {
    private constructor();
}

/**
 * Thrown by {@link WorldRegistry.registerWorld} outside the startup event.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class WorldInvalidRegistryError extends Error {
    private constructor();
}

/**
 * Thrown by {@link WorldRegistry.registerWorld} for a name a world's folder
 * can't have.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class WorldNameError extends Error {
    private constructor();
}

/**
 * Thrown by {@link WorldRegistry.registerWorld} for options a world can't
 * have, like a biome the game doesn't have, or no room for any player.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class WorldOptionsError extends Error {
    private constructor();
}

/**
 * The server, as Script API's `system`.
 */
export declare const system: System;

/**
 * The world, as Script API's `world`.
 */
export declare const world: World;

declare global {
    /**
     * What a plugin logs, which the server's console shows under the
     * plugin's name. Objects are shown as JSON, and errors by their stack.
     */
    interface Console {
        /**
         * @remarks
         * Logs `data` to the console, under the plugin's name.
         */
        log(...data: unknown[]): void;
        /**
         * @remarks
         * Logs `data` to the console, as `log` does.
         */
        info(...data: unknown[]): void;
        /**
         * @remarks
         * Logs `data` to the console as a warning, in yellow.
         */
        warn(...data: unknown[]): void;
        /**
         * @remarks
         * Logs `data` to the console as an error, in red.
         */
        error(...data: unknown[]): void;
        /**
         * @remarks
         * Logs `data` as detail, which the console only shows when kore.json's `logs.debug` is on.
         */
        debug(...data: unknown[]): void;
    }
    /**
     * What the plugin logs to the server's console.
     */
    var console: Console;
}
