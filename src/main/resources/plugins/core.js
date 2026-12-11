// @kore-bds/core as plugins import it, shaped after Script API's @minecraft/server, as
// packages/@kore-bds/core/index.d.ts types it. Kore evaluates this in each plugin's
// context, giving it the host: what reaches the server, and only that.
(function (host) {
    "use strict";

    const Difficulty = Object.freeze({ Easy: "Easy", Hard: "Hard", Normal: "Normal", Peaceful: "Peaceful" });
    const Experiment = Object.freeze({
        GameTest: "gametest",
        UpcomingCreatorFeatures: "upcoming_creator_features",
        CreatorCameras: "experimental_creator_cameras",
        VillagerTradesRebalance: "villager_trades_rebalance",
        OffhandParity: "offhand_parity",
    });
    const FlatPreset = Object.freeze({
        BottomlessPit: "Bottomless Pit",
        ClassicFlat: "Classic Flat",
        Desert: "Desert",
        Overworld: "Overworld",
        RedstoneReady: "Redstone Ready",
        SnowyKingdom: "Snowy Kingdom",
        TheVoid: "The Void",
        TunnellersDream: "Tunneller's Dream",
        WaterWorld: "Water World",
    });
    const GameMode = Object.freeze({ Adventure: "Adventure", Creative: "Creative", Spectator: "Spectator", Survival: "Survival" });
    const Generator = Object.freeze({ Default: "Default", Flat: "Flat", Void: "Void" });

    function error(name) {
        const type = class extends Error {
            constructor(message) {
                super(message);
                this.name = name;
            }
        };
        Object.defineProperty(type, "name", { value: name });
        return type;
    }
    const WorldAlreadyRegisteredError = error("WorldAlreadyRegisteredError");
    const WorldInvalidRegistryError = error("WorldInvalidRegistryError");
    const WorldNameError = error("WorldNameError");
    const WorldOptionsError = error("WorldOptionsError");
    const InvalidEntityError = error("InvalidEntityError");
    const LocationOutOfWorldBoundariesError = error("LocationOutOfWorldBoundariesError");
    const errors = { WorldAlreadyRegisteredError, WorldInvalidRegistryError, WorldNameError, WorldOptionsError, InvalidEntityError, LocationOutOfWorldBoundariesError };

    /** Calls into the server by [op]'s name, giving back what it answers, or throwing what it failed with. */
    function call(op, ...args) {
        const answer = JSON.parse(host.call(op, ...args));
        if ("error" in answer) throw new (errors[answer.error] ?? Error)(answer.message);
        return answer.ok;
    }

    // Classes plugins get instances of, but don't make, as Script API's have private constructors.
    const making = Symbol("making");
    function made(key) {
        if (key !== making) throw new TypeError("Illegal constructor");
    }

    const registries = new WeakMap();
    class WorldRegistry {
        constructor(key, registry) {
            made(key);
            registries.set(this, registry);
        }

        registerWorld(name, options) {
            if (typeof name !== "string") throw new TypeError("A world's name must be text");
            if (options !== undefined && (options === null || typeof options !== "object")) throw new TypeError("A world's options must be an object");
            const failed = registries.get(this).registerWorld(name, JSON.stringify(options ?? {}));
            if (failed != null) {
                const [kind, message] = String(failed).split("\n", 2);
                throw new (errors[kind] ?? Error)(message);
            }
        }
    }

    class StartupEvent {
        constructor(key, worldRegistry) {
            made(key);
            this.worldRegistry = worldRegistry;
            Object.freeze(this);
        }
    }

    const startupCallbacks = [];
    class StartupBeforeEventSignal {
        constructor(key) {
            made(key);
        }

        subscribe(callback) {
            if (typeof callback !== "function") throw new TypeError("A startup subscriber must be a function");
            startupCallbacks.push(callback);
            return callback;
        }

        unsubscribe(callback) {
            const at = startupCallbacks.indexOf(callback);
            if (at >= 0) startupCallbacks.splice(at, 1);
        }
    }

    class SystemBeforeEvents {
        constructor(key) {
            made(key);
            this.startup = new StartupBeforeEventSignal(making);
            Object.freeze(this);
        }
    }

    // Timers, by the ticks the server counts once its world opens. Each run's callback, when it's
    // due, and how often it comes again, if it's an interval.
    let tick = Number(host.startTick ?? 0);
    let nextRun = 1;
    const runs = new Map();
    function schedule(callback, delay, period) {
        if (typeof callback !== "function") throw new TypeError("A timer's callback must be a function");
        const id = nextRun++;
        runs.set(id, { callback, due: tick + Math.max(1, delay), period });
        return id;
    }
    function ticks(value, name) {
        const count = Math.floor(Number(value ?? 0));
        if (!Number.isFinite(count) || count < 0) throw new TypeError(`${name} is a number of ticks, none or more`);
        return count;
    }

    class System {
        constructor(key) {
            made(key);
            this.beforeEvents = new SystemBeforeEvents(making);
            Object.freeze(this);
        }

        /** The ticks since the world opened. */
        get currentTick() {
            return tick;
        }

        /** Runs [callback] on the next tick. */
        run(callback) {
            return schedule(callback, 1, 0);
        }

        /** Runs [callback] once, [tickDelay] ticks from now, or the next tick. */
        runTimeout(callback, tickDelay) {
            return schedule(callback, ticks(tickDelay, "tickDelay"), 0);
        }

        /** Runs [callback] every [tickInterval] ticks, every tick if left out, until it's cleared. */
        runInterval(callback, tickInterval) {
            const period = Math.max(1, ticks(tickInterval ?? 1, "tickInterval"));
            return schedule(callback, period, period);
        }

        clearRun(runId) {
            runs.delete(runId);
        }
    }

    const system = new System(making);

    // What a player's, or the world's, message is as the server sends it: text as it is, and
    // anything else as rawtext JSON, as /tellraw writes it.
    function message(value) {
        if (typeof value === "string") return ["raw", value];
        const parts = (Array.isArray(value) ? value : [value]).map((part) => (typeof part === "string" ? { text: part } : part));
        const rawtext = parts.length === 1 && parts[0] && Array.isArray(parts[0].rawtext) ? parts[0] : { rawtext: parts };
        return ["json", JSON.stringify(rawtext)];
    }

    function vector(value, name) {
        const { x, y, z } = value ?? {};
        if (![x, y, z].every(Number.isFinite)) throw new TypeError(`${name} must be a vector of numbers: { x, y, z }`);
        return { x, y, z };
    }

    class BlockType {
        constructor(key, id) {
            made(key);
            this.id = id;
            Object.freeze(this);
        }
    }

    /** A kind of block, as Script API's: its type, by the game's name for it. */
    class BlockPermutation {
        constructor(key, typeId) {
            made(key);
            this.type = new BlockType(making, typeId);
            Object.freeze(this);
        }

        static resolve(blockName) {
            if (typeof blockName !== "string") throw new TypeError("A block's name must be text");
            return new BlockPermutation(making, blockName.includes(":") ? blockName : `minecraft:${blockName}`);
        }

        matches(blockName) {
            return this.type.id === (blockName.includes(":") ? blockName : `minecraft:${blockName}`);
        }
    }

    /** A block in the world, by where it is: what it is reads what's there as it's asked. */
    class Block {
        #x;
        #y;
        #z;

        constructor(key, x, y, z) {
            made(key);
            this.#x = x;
            this.#y = y;
            this.#z = z;
        }

        get x() {
            return this.#x;
        }

        get y() {
            return this.#y;
        }

        get z() {
            return this.#z;
        }

        get location() {
            return { x: this.#x, y: this.#y, z: this.#z };
        }

        get dimension() {
            return overworld;
        }

        get isValid() {
            return call("block.typeId", this.#x, this.#y, this.#z) != null;
        }

        get typeId() {
            const id = call("block.typeId", this.#x, this.#y, this.#z);
            if (id == null) throw new LocationOutOfWorldBoundariesError(`${this.#x}, ${this.#y}, ${this.#z} is outside the world`);
            return id;
        }

        get isAir() {
            return this.typeId === "minecraft:air";
        }

        get permutation() {
            return new BlockPermutation(making, this.typeId);
        }

        /** Makes it the block [blockType] names, as /setblock would, for everyone to see. */
        setType(blockType) {
            const id = typeof blockType === "string" ? blockType : blockType?.id;
            if (typeof id !== "string") throw new TypeError("setType takes a block's name, or its BlockType");
            call("block.setType", this.#x, this.#y, this.#z, id);
        }

        setPermutation(permutation) {
            if (!(permutation instanceof BlockPermutation)) throw new TypeError("setPermutation takes a BlockPermutation");
            this.setType(permutation.type.id);
        }
    }

    /** The world's one dimension, so far. */
    class Dimension {
        constructor(key) {
            made(key);
            this.id = "minecraft:overworld";
            Object.freeze(this);
        }

        getBlock(location) {
            const { x, y, z } = vector(location, "location");
            const block = new Block(making, Math.floor(x), Math.floor(y), Math.floor(z));
            return block.isValid ? block : undefined;
        }

        getPlayers() {
            return world.getPlayers();
        }

        /** Runs [commandString] as the server, giving back how many things it did. */
        runCommand(commandString) {
            if (typeof commandString !== "string") throw new TypeError("A command must be text");
            return { successCount: call("world.runCommand", commandString.replace(/^\//, "")) };
        }
    }
    const overworld = new Dimension(making);

    /** A player in the game, by their ID: what they are and where reads the server as it's asked. */
    class Player {
        #id;
        #name;
        #xuid;

        constructor(key, ref) {
            made(key);
            this.#id = ref.id;
            this.#name = ref.name;
            this.#xuid = ref.xuid;
        }

        get id() {
            return this.#id;
        }

        get typeId() {
            return "minecraft:player";
        }

        /** Their name, which reads even once they've left. */
        get name() {
            return this.#name;
        }

        get nameTag() {
            return this.#name;
        }

        get isValid() {
            return call("player.valid", this.#id);
        }

        get location() {
            return call("player.location", this.#id);
        }

        get dimension() {
            return overworld;
        }

        getRotation() {
            return call("player.rotation", this.#id);
        }

        getGameMode() {
            return call("player.gameMode", this.#id);
        }

        setGameMode(gameMode) {
            call("player.setGameMode", this.#id, String(gameMode));
        }

        /** Whether they're an operator, by the server's permissions.json. */
        isOp() {
            return call("player.isOp", this.#id);
        }

        sendMessage(text) {
            call("player.sendMessage", this.#id, ...message(text));
        }

        /** Runs [commandString] as them, giving back how many things it did. */
        runCommand(commandString) {
            if (typeof commandString !== "string") throw new TypeError("A command must be text");
            return { successCount: call("player.runCommand", this.#id, commandString.replace(/^\//, "")) };
        }

        teleport(location, teleportOptions) {
            const { x, y, z } = vector(location, "location");
            const rotation = teleportOptions?.rotation;
            call("player.teleport", this.#id, x, y, z, rotation?.x, rotation?.y);
        }
    }

    // The same player is the same object, while they're in the game.
    const players = new Map();
    function playerOf(ref) {
        let player = players.get(ref.id);
        if (!player) {
            player = new Player(making, ref);
            players.set(ref.id, player);
        }
        return player;
    }

    /** What the server wrote, made into the classes it stands for. */
    function revive(value) {
        if (Array.isArray(value)) return value.map(revive);
        if (value === null || typeof value !== "object") return value;
        if (value.$player) return playerOf(value.$player);
        if (value.$block) return new Block(making, value.$block.x, value.$block.y, value.$block.z);
        if ("$permutation" in value) return new BlockPermutation(making, value.$permutation);
        const revived = {};
        for (const [key, inner] of Object.entries(value)) revived[key] = revive(inner);
        return revived;
    }

    /** One of the world's events: what subscribes to it, by Script API's `subscribe` and `unsubscribe`. */
    class WorldEventSignal {
        #callbacks = [];

        constructor(key) {
            made(key);
        }

        subscribe(callback) {
            if (typeof callback !== "function") throw new TypeError("A subscriber must be a function");
            this.#callbacks.push(callback);
            return callback;
        }

        unsubscribe(callback) {
            const at = this.#callbacks.indexOf(callback);
            if (at >= 0) this.#callbacks.splice(at, 1);
        }

        get subscribers() {
            return [...this.#callbacks];
        }
    }

    const BEFORE = ["chatSend", "playerBreakBlock", "playerLeave", "playerPlaceBlock"];
    const AFTER = ["chatSend", "playerBreakBlock", "playerJoin", "playerLeave", "playerPlaceBlock", "playerSpawn"];
    function signals(names) {
        const all = {};
        for (const name of names) all[name] = new WorldEventSignal(making);
        return Object.freeze(all);
    }
    const worldBefore = signals(BEFORE);
    const worldAfter = signals(AFTER);

    class World {
        constructor(key) {
            made(key);
            this.beforeEvents = worldBefore;
            this.afterEvents = worldAfter;
            Object.freeze(this);
        }

        getAllPlayers() {
            return revive(call("world.players"));
        }

        getPlayers() {
            return this.getAllPlayers();
        }

        getDimension(dimensionId) {
            if (dimensionId === "overworld" || dimensionId === "minecraft:overworld") return overworld;
            throw new Error(`Kore's world has no dimension called ${dimensionId}, but the overworld, so far`);
        }

        sendMessage(text) {
            call("world.sendMessage", ...message(text));
        }
    }

    const world = new World(making);

    /**
     * Fires the world's event [name], a before event if [before], with what it's about, [payload],
     * at the plugin's subscribers: a before event's can cancel it, and it comes cancelled if another
     * plugin's already did. Returns whether it's cancelled. One subscriber failing doesn't stop the rest.
     */
    function dispatch(name, before, payload, cancelled) {
        const signal = (before ? worldBefore : worldAfter)[name];
        const callbacks = signal?.subscribers ?? [];
        if (callbacks.length === 0) return cancelled;
        const event = revive(JSON.parse(payload));
        if (before) event.cancel = cancelled;
        for (const callback of callbacks) {
            try {
                callback(event);
            } catch (e) {
                host.log("error", `A ${name} subscriber failed: ${shown(e)}`);
            }
        }
        // A player gone is forgotten, for the next with their ID to be someone new.
        if (!before && name === "playerLeave") players.delete(event.playerId);
        return before ? event.cancel === true : cancelled;
    }

    /** Ticks the timers, running those due, each on its own: one failing doesn't stop the rest. */
    function ticked() {
        tick++;
        for (const [id, run] of [...runs]) {
            if (run.due > tick || !runs.has(id)) continue;
            if (run.period > 0) run.due += run.period;
            else runs.delete(id);
            try {
                run.callback();
            } catch (e) {
                host.log("error", `A timer failed: ${shown(e)}`);
            }
        }
    }

    /** What a value logged shows: text as it is, an error by its stack, and anything else as JSON, where it can be. */
    function shown(value) {
        if (typeof value === "string") return value;
        // Kore's own frames aren't the plugin's.
        if (value instanceof Error) return (value.stack ?? `${value.name}: ${value.message}`).split("\n").filter((line) => !line.includes("kore-core.js")).join("\n");
        if (typeof value === "object" && value !== null) {
            try {
                return JSON.stringify(value);
            } catch {
                return String(value);
            }
        }
        return String(value);
    }
    const logger = (level) => (...values) => host.log(level, values.map(shown).join(" "));
    const console = Object.freeze({
        log: logger("info"),
        info: logger("info"),
        warn: logger("warn"),
        error: logger("error"),
        debug: logger("debug"),
    });

    /** Fires the startup event at the plugin's subscribers, with the server's world registry; one failing doesn't stop the rest. */
    function fireStartup(registry) {
        const event = new StartupEvent(making, new WorldRegistry(making, registry));
        for (const callback of [...startupCallbacks]) {
            try {
                callback(event);
            } catch (e) {
                host.log("error", `A startup subscriber failed: ${shown(e)}`);
            }
        }
    }

    const core = Object.freeze({
        Difficulty, Experiment, FlatPreset, GameMode, Generator,
        Block, BlockPermutation, BlockType, Dimension, Player, World, WorldEventSignal,
        StartupBeforeEventSignal, StartupEvent, System, SystemBeforeEvents, WorldRegistry,
        InvalidEntityError, LocationOutOfWorldBoundariesError,
        WorldAlreadyRegisteredError, WorldInvalidRegistryError, WorldNameError, WorldOptionsError,
        system, world,
    });
    return { core, console, fireStartup, dispatch, tick: ticked };
})
