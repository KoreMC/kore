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
    const errors = { WorldAlreadyRegisteredError, WorldInvalidRegistryError, WorldNameError, WorldOptionsError };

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

    class System {
        constructor(key) {
            made(key);
            this.beforeEvents = new SystemBeforeEvents(making);
            Object.freeze(this);
        }
    }

    const system = new System(making);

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
        StartupBeforeEventSignal, StartupEvent, System, SystemBeforeEvents, WorldRegistry,
        WorldAlreadyRegisteredError, WorldInvalidRegistryError, WorldNameError, WorldOptionsError,
        system,
    });
    return { core, console, fireStartup };
})
