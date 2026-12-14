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
    const CommandPermissionLevel = Object.freeze({ Any: "Any", GameDirectors: "GameDirectors", Admin: "Admin", Host: "Host", Owner: "Owner" });
    const CommandParamType = Object.freeze({
        Boolean: "Boolean",
        Integer: "Integer",
        Float: "Float",
        String: "String",
        EntitySelector: "EntitySelector",
        PlayerSelector: "PlayerSelector",
        Location: "Location",
        BlockType: "BlockType",
        ItemType: "ItemType",
        Enum: "Enum",
        EntityType: "EntityType",
        Message: "Message",
        Json: "Json",
        BlockLocation: "BlockLocation",
    });
    const CommandStatus = Object.freeze({ Success: "Success", Failure: "Failure" });
    const EntityComponentTypes = Object.freeze({
        Absorption: "kore:absorption",
        Equippable: "minecraft:equippable",
        Flight: "kore:flight",
        Health: "minecraft:health",
        Inventory: "minecraft:inventory",
    });
    const EquipmentSlot = Object.freeze({ Chest: "Chest", Feet: "Feet", Head: "Head", Legs: "Legs", Mainhand: "Mainhand", Offhand: "Offhand" });
    const HudElement = Object.freeze({
        PaperDoll: 0, Armor: 1, ToolTips: 2, TouchControls: 3, Crosshair: 4, Hotbar: 5, Health: 6,
        ProgressBar: 7, Hunger: 8, AirBubbles: 9, HorseHealth: 10, StatusEffects: 11, ItemText: 12,
    });
    const HudVisibility = Object.freeze({ Hide: 0, Reset: 1 });
    // In the order the client numbers them, from pink, 0, to white, 7.
    const BossBarColor = Object.freeze({
        Pink: "Pink", Blue: "Blue", Red: "Red", Green: "Green", Yellow: "Yellow", Purple: "Purple", RebeccaPurple: "RebeccaPurple", White: "White",
    });
    const BAR_COLORS = Object.values(BossBarColor);
    const ALL_HUD = Object.values(HudElement);
    const CommandSource = Object.freeze({ Entity: "Entity", Server: "Server" });
    const CommandErrorReason = Object.freeze({
        AlreadyRegistered: "AlreadyRegistered",
        EnumDependencyMissing: "EnumDependencyMissing",
        InvalidEnum: "InvalidEnum",
        InvalidName: "InvalidName",
        InvalidParameter: "InvalidParameter",
        InvalidSubcommand: "InvalidSubcommand",
        MissingCallback: "MissingCallback",
        NamespaceRequired: "NamespaceRequired",
        RegistryReadOnly: "RegistryReadOnly",
    });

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
    const ArgumentOutOfBoundsError = error("ArgumentOutOfBoundsError");
    const InvalidBossBarError = error("InvalidBossBarError");
    const InvalidSidebarError = error("InvalidSidebarError");
    const PropertyOutOfBoundsError = error("PropertyOutOfBoundsError");
    const errors = {
        WorldAlreadyRegisteredError, WorldInvalidRegistryError, WorldNameError, WorldOptionsError, InvalidEntityError, LocationOutOfWorldBoundariesError,
        ArgumentOutOfBoundsError, InvalidBossBarError, InvalidSidebarError, PropertyOutOfBoundsError, TypeError,
    };

    /** A command, or an enum, that can't be registered, and why, by one of CommandErrorReason. */
    class CommandError extends Error {
        constructor(reason, message) {
            super(message);
            this.name = "CommandError";
            this.reason = reason;
        }
    }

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

    // The plugin's command callbacks, by the numbers the server knows them by.
    const commandCallbacks = new Map();
    let nextCallback = 1;

    function registered(failed) {
        if (failed == null) return;
        const [reason, message] = String(failed).split("\n", 2);
        throw new CommandError(reason, message);
    }

    function parameters(list, where, key) {
        if (list === undefined || list === null) return [];
        if (!Array.isArray(list)) throw new TypeError(`${where}: ${key} is a list of parameters`);
        return list.map((param) => {
            if (param === null || typeof param !== "object") throw new TypeError(`${where}: each of ${key} is a parameter, { name, type }`);
            return { name: param.name, type: param.type, enumName: param.enumName };
        });
    }

    /** What the server takes of a command, or a subcommand: everything but its callbacks, which stay here, by number. */
    function described(node, callback, where, added) {
        const plain = {
            name: node.name,
            description: node.description,
            permissionLevel: node.permissionLevel,
            cheatsRequired: node.cheatsRequired,
            mandatoryParameters: parameters(node.mandatoryParameters, where, "mandatoryParameters"),
            optionalParameters: parameters(node.optionalParameters, where, "optionalParameters"),
        };
        if (callback !== undefined) {
            if (typeof callback !== "function") throw new TypeError(`${where}: a callback must be a function`);
            const id = nextCallback++;
            commandCallbacks.set(id, callback);
            added.push(id);
            plain.callback = id;
        }
        const subcommands = node.subcommands ?? [];
        if (!Array.isArray(subcommands)) throw new TypeError(`${where}: subcommands is a list`);
        plain.subcommands = subcommands.map((sub) => {
            if (sub === null || typeof sub !== "object") throw new TypeError(`${where}: each subcommand is an object, { name, ... }`);
            return described(sub, sub.callback, `${where} ${sub.name}`, added);
        });
        return plain;
    }

    /** Where plugins register their commands, and the enums their parameters take, as the server starts. */
    class CommandRegistry {
        constructor(key, registry) {
            made(key);
            registries.set(this, registry);
        }

        /** Registers the enum [name], like "kore:preset", for commands' Enum parameters to take, by its name. */
        registerEnum(name, values) {
            if (typeof name !== "string") throw new TypeError("An enum's name must be text");
            if (!Array.isArray(values)) throw new TypeError("An enum's values are a list of text");
            registered(registries.get(this).registerEnum(name, JSON.stringify(values)));
        }

        /** Registers the command [definition] describes, which runs [callback] as it is, and its subcommands' own. */
        registerCommand(definition, callback) {
            if (definition === null || typeof definition !== "object") throw new TypeError("A command's definition must be an object");
            const added = [];
            try {
                const plain = described(definition, callback ?? definition.callback, `/${definition.name}`, added);
                registered(registries.get(this).registerCommand(JSON.stringify(plain)));
            } catch (e) {
                for (const id of added) commandCallbacks.delete(id);
                throw e;
            }
        }
    }

    class StartupEvent {
        constructor(key, worldRegistry, commandRegistry) {
            made(key);
            this.worldRegistry = worldRegistry;
            this.commandRegistry = commandRegistry;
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
    // Generators runJob steps, by the IDs it gives them, and the milliseconds a tick gives them, between them.
    const jobs = new Map();
    const JOB_BUDGET = 4;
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

        /** Runs [generator] a slice of each tick, up to each yield, until it's done or cleared. */
        runJob(generator) {
            if (typeof generator?.next !== "function") throw new TypeError("runJob takes a generator");
            const id = nextRun++;
            jobs.set(id, generator);
            return id;
        }

        clearJob(jobId) {
            jobs.delete(jobId);
        }

        /** A promise that resolves [count] ticks from now, at least one. */
        waitTicks(count) {
            const delay = ticks(count, "ticks");
            if (delay < 1) throw new TypeError("waitTicks waits at least 1 tick");
            return new Promise((resolve) => schedule(resolve, delay, 0));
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

    /** A kind of item, by the game's name for it. */
    class ItemType {
        constructor(key, id) {
            made(key);
            this.id = id;
            Object.freeze(this);
        }
    }

    /** A kind of entity, by the game's name for it. */
    class EntityType {
        constructor(key, id) {
            made(key);
            this.id = id;
            Object.freeze(this);
        }
    }

    /** A biome, as Script API's `BiomeType`: its identifier, and its tags, like `forest` or `cold`. */
    class BiomeType {
        #tags;

        constructor(key, id, tags) {
            made(key);
            this.id = id;
            this.#tags = Object.freeze([...tags]);
            Object.freeze(this);
        }

        getTags() {
            return [...this.#tags];
        }

        /** Whether it has every one of [tags]. */
        hasTags(tags) {
            if (!Array.isArray(tags)) throw new TypeError("hasTags takes a list of tags");
            return tags.every((tag) => this.#tags.includes(tag));
        }
    }

    /** An effect, as Script API's `EffectType`. */
    class EffectType {
        #id;

        constructor(key, id) {
            made(key);
            this.#id = id;
            Object.freeze(this);
        }

        /** Its identifier, like `minecraft:speed`. */
        getName() {
            return this.#id;
        }
    }

    /** An enchantment, as Script API's `EnchantmentType`: its identifier, and the highest level it goes to. */
    class EnchantmentType {
        constructor(key, id, maxLevel) {
            made(key);
            this.id = id;
            this.maxLevel = maxLevel;
            Object.freeze(this);
        }
    }

    /** A dimension, as Script API's `DimensionType`. */
    class DimensionType {
        constructor(key, typeId) {
            made(key);
            this.typeId = typeId;
            Object.freeze(this);
        }
    }

    // What the server has of each kind, asked once: it doesn't change as it runs.
    let types;
    function serverTypes() {
        types ??= call("types");
        return types;
    }

    /** [identifier], with `minecraft:` if it has no namespace. */
    function namespaced(identifier, what) {
        if (typeof identifier !== "string") throw new TypeError(`${what} is named by text`);
        return identifier.includes(":") ? identifier : `minecraft:${identifier}`;
    }

    /**
     * A registry of a kind of thing the server has, as Script API's `BlockTypes` and the rest are: [list] gives
     * every identifier of it, and [make] the class for one.
     */
    function registry(what, list, make) {
        const cache = new Map();
        const one = (id) => {
            if (!cache.has(id)) cache.set(id, make(id));
            return cache.get(id);
        };
        return {
            get(identifier) {
                const id = namespaced(identifier, what);
                return list().includes(id) ? one(id) : undefined;
            },
            getAll() {
                return list().map(one);
            },
        };
    }

    const BiomeTypes = Object.freeze(registry("A biome", () => Object.keys(serverTypes().biomes), (id) => new BiomeType(making, id, serverTypes().biomes[id])));
    const BlockTypes = Object.freeze(registry("A block", () => serverTypes().blocks, (id) => new BlockType(making, id)));
    const ItemTypes = Object.freeze(registry("An item", () => serverTypes().items, (id) => new ItemType(making, id)));
    const EntityTypes = Object.freeze(registry("An entity", () => serverTypes().entities, (id) => new EntityType(making, id)));
    const EffectTypes = Object.freeze(registry("An effect", () => serverTypes().effects, (id) => new EffectType(making, id)));
    const EnchantmentTypes = Object.freeze(registry("An enchantment", () => Object.keys(serverTypes().enchantments), (id) => new EnchantmentType(making, id, serverTypes().enchantments[id])));
    const DimensionTypes = Object.freeze(registry("A dimension", () => serverTypes().dimensions, (id) => new DimensionType(making, id)));

    // Whose dynamic properties on an item are this plugin's.
    const PLUGIN = host.plugin;

    /** The longest text a dynamic property, or its identifier, can be, as Script API's. */
    const LONGEST_PROPERTY = 32767;

    /** [identifier], which names a dynamic property, if it can. */
    function propertyKey(identifier) {
        if (typeof identifier !== "string" || identifier === "") throw new TypeError("A dynamic property's identifier is text, and not empty");
        if (identifier.length > LONGEST_PROPERTY) throw new ArgumentOutOfBoundsError(`A dynamic property's identifier is at most ${LONGEST_PROPERTY} characters`);
        return identifier;
    }

    /** [value] as a dynamic property keeps it: true or false, a finite number, text, or a Vector3. */
    function propertyValue(value) {
        if (typeof value === "boolean") return value;
        if (typeof value === "string") {
            if (value.length > LONGEST_PROPERTY) throw new ArgumentOutOfBoundsError(`A dynamic property's text is at most ${LONGEST_PROPERTY} characters`);
            return value;
        }
        if (typeof value === "number") {
            if (!Number.isFinite(value)) throw new TypeError("A dynamic property's number is finite");
            return value;
        }
        if (value !== null && typeof value === "object" && ["x", "y", "z"].every((part) => typeof value[part] === "number" && Number.isFinite(value[part]))) {
            return { x: value.x, y: value.y, z: value.z };
        }
        throw new TypeError("A dynamic property is true or false, a number, text or a Vector3");
    }

    /** [value] as the plugin gets it back: a vector as a copy of its own. */
    function propertyCopy(value) {
        return value !== null && typeof value === "object" ? { x: value.x, y: value.y, z: value.z } : value;
    }

    /** How many bytes [values] take, as UTF-8 JSON: what getDynamicPropertyTotalByteCount gives. */
    function propertyBytes(values) {
        let bytes = 0;
        for (const character of JSON.stringify(values)) {
            const code = character.codePointAt(0);
            bytes += code < 0x80 ? 1 : code < 0x800 ? 2 : code < 0x10000 ? 3 : 4;
        }
        return bytes;
    }

    /** [values], an object of dynamic properties by identifier, each checked, for setDynamicProperties. */
    function propertyEntries(values) {
        if (values === null || typeof values !== "object") throw new TypeError("setDynamicProperties takes an object of values by identifier");
        return Object.entries(values).map(([identifier, value]) => [propertyKey(identifier), value === undefined ? undefined : propertyValue(value)]);
    }

    /** The lines of lore an item can have, and the longest each can be: Kore's own limits. */
    const MOST_LORE_LINES = 100;
    const LONGEST_LORE_LINE = 255;

    /** The most of the item called [typeId] a stack holds, or undefined before the world opens. Throws for no such item. */
    function maxAmountOf(typeId) {
        try {
            return call("item.maxAmount", typeId);
        } catch (error) {
            if (error instanceof TypeError) throw error;
            return undefined;
        }
    }

    // How an ItemStack goes to the server, and comes from it.
    const wire = Symbol("wire");

    /**
     * Some of an item, as Script API's `ItemStack`: what it is, how many, its name, lore, and what the plugin keeps
     * on it. It's a copy, as Script API's are: changing it changes no one's items, until it's put somewhere.
     */
    class ItemStack {
        #type;
        #amount = 1;
        #nameTag;
        #lore = [];
        #properties = new Map();
        #maxAmount;
        // Everything else it is, like its enchantments, as the server made it: for the server to read back.
        #data;

        constructor(itemType, amount = 1) {
            if (itemType === making) {
                // As the server sent it.
                this.#type = new ItemType(making, amount.typeId);
                this.#amount = amount.amount;
                this.#nameTag = amount.nameTag;
                this.#lore = [...(amount.lore ?? [])];
                this.#properties = new Map(Object.entries(amount.properties ?? {}));
                this.#maxAmount = amount.maxAmount;
                this.#data = amount.data;
                return;
            }
            const id = typeof itemType === "string" ? itemType : itemType instanceof ItemType ? itemType.id : undefined;
            if (typeof id !== "string" || id === "") throw new TypeError("An ItemStack takes an item's name, or its ItemType");
            const typeId = id.includes(":") ? id : `minecraft:${id}`;
            this.#maxAmount = maxAmountOf(typeId);
            this.#type = new ItemType(making, typeId);
            this.amount = amount;
        }

        get type() {
            return this.#type;
        }

        get typeId() {
            return this.#type.id;
        }

        get amount() {
            return this.#amount;
        }

        /** How many: 1 to 255, cut down to the most a stack of it holds. */
        set amount(value) {
            if (!Number.isInteger(value) || value < 1 || value > 255) throw new ArgumentOutOfBoundsError(`An item stack has 1 to 255 items, not ${value}`);
            this.#amount = Math.min(value, this.maxAmount);
        }

        /** The most a stack of it holds. */
        get maxAmount() {
            this.#maxAmount ??= maxAmountOf(this.typeId);
            return this.#maxAmount ?? 64;
        }

        get isStackable() {
            return this.maxAmount > 1;
        }

        get nameTag() {
            return this.#nameTag;
        }

        set nameTag(value) {
            if (value !== undefined && typeof value !== "string") throw new TypeError("An item's name is text, or undefined for none");
            if (value !== undefined && value.length > 255) throw new ArgumentOutOfBoundsError("An item's name is at most 255 characters");
            this.#nameTag = value === "" ? undefined : value;
        }

        /** The lines of text under its name. */
        getLore() {
            return [...this.#lore];
        }

        /** Puts [loreList] under its name, in place of what was there, or none for undefined: plain text, 100 lines of 255 characters at most. */
        setLore(loreList) {
            if (loreList === undefined || loreList === null) {
                this.#lore = [];
                return;
            }
            if (!Array.isArray(loreList) || !loreList.every((line) => typeof line === "string")) throw new TypeError("Lore is a list of plain text lines");
            if (loreList.length > MOST_LORE_LINES) throw new ArgumentOutOfBoundsError(`An item has at most ${MOST_LORE_LINES} lines of lore`);
            if (loreList.some((line) => line.length > LONGEST_LORE_LINE)) throw new ArgumentOutOfBoundsError(`A line of lore is at most ${LONGEST_LORE_LINE} characters`);
            this.#lore = [...loreList];
        }

        /** Whether [itemStack] is the same item as this, with the same name, lore and properties, so the two could stack. */
        isStackableWith(itemStack) {
            if (!(itemStack instanceof ItemStack)) throw new TypeError("isStackableWith takes an ItemStack");
            const mine = this[wire]();
            const theirs = itemStack[wire]();
            return this.isStackable && mine.typeId === theirs.typeId && mine.nameTag === theirs.nameTag && mine.data === theirs.data
                && JSON.stringify(mine.lore) === JSON.stringify(theirs.lore) && JSON.stringify(mine.properties) === JSON.stringify(theirs.properties);
        }

        /** Whether it's the item called [itemName], with its namespace or without. */
        matches(itemName) {
            if (typeof itemName !== "string") throw new TypeError("matches takes an item's name");
            return this.typeId === (itemName.includes(":") ? itemName : `minecraft:${itemName}`);
        }

        getDynamicProperty(identifier) {
            return propertyCopy(this.#properties.get(propertyKey(identifier)));
        }

        getDynamicPropertyIds() {
            return [...this.#properties.keys()];
        }

        getDynamicPropertyTotalByteCount() {
            return propertyBytes(Object.fromEntries(this.#properties));
        }

        /** Keeps [value] on it as [identifier], or with undefined, takes it away. */
        setDynamicProperty(identifier, value) {
            const key = propertyKey(identifier);
            if (value === undefined) this.#properties.delete(key);
            else this.#properties.set(key, propertyValue(value));
        }

        setDynamicProperties(values) {
            for (const [key, value] of propertyEntries(values)) {
                if (value === undefined) this.#properties.delete(key);
                else this.#properties.set(key, value);
            }
        }

        clearDynamicProperties() {
            this.#properties.clear();
        }

        clone() {
            return new ItemStack(making, { ...this[wire](), maxAmount: this.#maxAmount });
        }

        /** What the server's sent of it. */
        [wire]() {
            return {
                typeId: this.typeId,
                amount: this.#amount,
                nameTag: this.#nameTag,
                lore: [...this.#lore],
                properties: Object.fromEntries([...this.#properties].map(([key, value]) => [key, propertyCopy(value)])),
                data: this.#data,
            };
        }
    }

    /** [itemStack] as the server takes it, or null for undefined. */
    function itemWire(itemStack, what = "An item") {
        if (itemStack === undefined || itemStack === null) return null;
        if (!(itemStack instanceof ItemStack)) throw new TypeError(`${what} is an ItemStack, or undefined for none`);
        return JSON.stringify(itemStack[wire]());
    }

    /** An effect on a player, as Script API's `Effect`: which, how strong, and for how long it was given. */
    class Effect {
        constructor(key, typeId, amplifier, duration) {
            made(key);
            this.typeId = typeId;
            this.amplifier = amplifier;
            this.duration = duration;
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
        #dimension;

        constructor(key, x, y, z, dimension = overworld) {
            made(key);
            this.#x = x;
            this.#y = y;
            this.#z = z;
            this.#dimension = dimension;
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
            return this.#dimension;
        }

        get isValid() {
            return call("block.typeId", this.#x, this.#y, this.#z, this.#dimension.id) != null;
        }

        get typeId() {
            const id = call("block.typeId", this.#x, this.#y, this.#z, this.#dimension.id);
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
            call("block.setType", this.#x, this.#y, this.#z, id, this.#dimension.id);
        }

        setPermutation(permutation) {
            if (!(permutation instanceof BlockPermutation)) throw new TypeError("setPermutation takes a BlockPermutation");
            this.setType(permutation.type.id);
        }
    }

    /** One of the world's dimensions, the overworld, the Nether or the End, by its ID. */
    class Dimension {
        constructor(key, id) {
            made(key);
            this.id = id;
            Object.freeze(this);
        }

        getBlock(location) {
            const { x, y, z } = vector(location, "location");
            const block = new Block(making, Math.floor(x), Math.floor(y), Math.floor(z), this);
            return block.isValid ? block : undefined;
        }

        getPlayers() {
            return world.getPlayers().filter((player) => player.dimension === this);
        }

        /** Runs [commandString] as the server, giving back how many things it did. */
        runCommand(commandString) {
            if (typeof commandString !== "string") throw new TypeError("A command must be text");
            return { successCount: call("world.runCommand", commandString.replace(/^\//, "")) };
        }
    }
    const dimensions = new Map(["minecraft:overworld", "minecraft:nether", "minecraft:the_end"].map((id) => [id, new Dimension(making, id)]));
    const overworld = dimensions.get("minecraft:overworld");

    /** The dimension [id] names, with its namespace or without. */
    function dimensionOf(id) {
        return typeof id === "string" ? dimensions.get(id.includes(":") ? id : `minecraft:${id}`) : undefined;
    }

    /** What every component of an entity's has: its type, and whether its entity's still there. */
    class EntityComponent {
        #id;

        constructor(key, id) {
            made(key);
            this.#id = id;
        }

        /** The player's ID, for the component's own calls. */
        get entityId() {
            return this.#id;
        }

        get isValid() {
            return call("player.valid", this.#id);
        }
    }

    /** Kore's own: whether a player may fly, and is, and how fast they fly. */
    class EntityFlightComponent extends EntityComponent {
        get typeId() {
            return EntityComponentTypes.Flight;
        }

        /** Whether they may fly: as their game mode lets them, unless set, until their game mode changes. */
        get allowFlight() {
            return call("player.flight", this.entityId).allowFlight;
        }

        set allowFlight(allowed) {
            if (typeof allowed !== "boolean") throw new TypeError("allowFlight is true or false");
            call("player.setAllowFlight", this.entityId, allowed);
        }

        /** Lets their game mode say whether they may fly again. */
        resetAllowFlight() {
            call("player.resetAllowFlight", this.entityId);
        }

        get isFlying() {
            return call("player.flight", this.entityId).isFlying;
        }

        /** How fast they fly: across, and up and down. */
        getFlySpeed() {
            const { horizontal, vertical } = call("player.flight", this.entityId);
            return { horizontal, vertical };
        }

        /** Makes them fly as fast as [speed] says, across, up and down, or either, keeping the other. */
        setFlySpeed(speed) {
            if (speed === null || typeof speed !== "object") throw new TypeError("setFlySpeed takes { horizontal, vertical }, or either");
            const now = this.getFlySpeed();
            const horizontal = speed.horizontal ?? now.horizontal;
            const vertical = speed.vertical ?? now.vertical;
            if (![horizontal, vertical].every((value) => typeof value === "number" && Number.isFinite(value) && value >= 0)) {
                throw new TypeError("Fly speeds are numbers, none or more");
            }
            call("player.setFlySpeed", this.entityId, horizontal, vertical);
        }

        /** Makes them fly at the game's own speeds again. */
        resetFlySpeed() {
            call("player.setFlySpeed", this.entityId, DEFAULT_FLY_SPEED.horizontal, DEFAULT_FLY_SPEED.vertical);
        }
    }
    const DEFAULT_FLY_SPEED = Object.freeze({ horizontal: 0.05, vertical: 1 });

    /** A number, for an attribute's value. */
    function attributeValue(value) {
        if (typeof value !== "number" || Number.isNaN(value)) throw new TypeError("An attribute's value is a number");
        return value;
    }

    /** The most health a plugin can let a player have, or absorption it can give them, in half hearts: Kore's own limit. */
    const MOST_HEALTH = 1024;

    /** What an attribute of an entity's is, as Script API's: its value now, by default, and the range it's kept in. */
    class EntityAttributeComponent extends EntityComponent {
        /** Sets the value to [value], kept in the attribute's range. Returns whether it did. */
        setCurrentValue(value) {
            this.set(Math.min(Math.max(attributeValue(value), this.effectiveMin), this.effectiveMax));
            return true;
        }

        resetToDefaultValue() {
            this.set(this.defaultValue);
        }

        resetToMaxValue() {
            this.set(this.effectiveMax);
        }

        resetToMinValue() {
            this.set(this.effectiveMin);
        }
    }

    /** A player's health, in half hearts: setting it to none kills them, but in creative. */
    class EntityHealthComponent extends EntityAttributeComponent {
        get typeId() {
            return EntityComponentTypes.Health;
        }

        get currentValue() {
            return call("player.health", this.entityId).current;
        }

        /** The most health they have by default: 20, unless a plugin set it. */
        get defaultValue() {
            return call("player.health", this.entityId).base;
        }

        /** The most health they can have: the default, and what Health Boost adds. */
        get effectiveMax() {
            return call("player.health", this.entityId).max;
        }

        get effectiveMin() {
            return 0;
        }

        set(value) {
            call("player.setHealth", this.entityId, value);
        }

        /** Kore's own: lets them have up to [value] health, 1 to 1024, without Health Boost, cutting what they have down to it. */
        setMaxValue(value) {
            if (attributeValue(value) < 1 || value > MOST_HEALTH) throw new ArgumentOutOfBoundsError(`The most health a player can have is 1 to ${MOST_HEALTH}, not ${value}`);
            call("player.setMaxHealth", this.entityId, value);
        }

        /** Kore's own: lets them have up to 20 health again, without Health Boost. */
        resetMaxValue() {
            call("player.setMaxHealth", this.entityId, null);
        }
    }

    /** Kore's own: a player's absorption, the golden hearts a hurt takes first, in half hearts. */
    class EntityAbsorptionComponent extends EntityAttributeComponent {
        get typeId() {
            return EntityComponentTypes.Absorption;
        }

        get currentValue() {
            return call("player.health", this.entityId).absorption;
        }

        get defaultValue() {
            return 0;
        }

        get effectiveMax() {
            return MOST_HEALTH;
        }

        get effectiveMin() {
            return 0;
        }

        set(value) {
            call("player.setAbsorption", this.entityId, value);
        }
    }

    /**
     * A slot of a container, or an equipment slot, as Script API's `ContainerSlot`: what's there, read as it's asked,
     * and changed in place.
     */
    class ContainerSlot {
        #read;
        #write;
        #valid;

        constructor(key, read, write, valid) {
            made(key);
            this.#read = read;
            this.#write = write;
            this.#valid = valid;
        }

        get isValid() {
            return this.#valid();
        }

        getItem() {
            return this.#read();
        }

        setItem(itemStack) {
            itemWire(itemStack);
            this.#write(itemStack ?? undefined);
        }

        hasItem() {
            return this.#read() !== undefined;
        }

        /** What's there, or a throw if there's nothing. */
        #held() {
            const item = this.#read();
            if (item === undefined) throw new Error("There's nothing in the slot");
            return item;
        }

        /** Changes what's there by [change], and puts it back. */
        #change(change) {
            const item = this.#held();
            change(item);
            this.#write(item);
        }

        get typeId() {
            return this.#read()?.typeId;
        }

        get type() {
            return this.#held().type;
        }

        get amount() {
            return this.#read()?.amount ?? 0;
        }

        set amount(value) {
            this.#change((item) => (item.amount = value));
        }

        get maxAmount() {
            return this.#held().maxAmount;
        }

        get isStackable() {
            return this.#held().isStackable;
        }

        get nameTag() {
            return this.#read()?.nameTag;
        }

        set nameTag(value) {
            this.#change((item) => (item.nameTag = value));
        }

        getLore() {
            return this.#read()?.getLore() ?? [];
        }

        setLore(loreList) {
            this.#change((item) => item.setLore(loreList));
        }

        getDynamicProperty(identifier) {
            return this.#held().getDynamicProperty(identifier);
        }

        getDynamicPropertyIds() {
            return this.#read()?.getDynamicPropertyIds() ?? [];
        }

        setDynamicProperty(identifier, value) {
            this.#change((item) => item.setDynamicProperty(identifier, value));
        }

        clearDynamicProperties() {
            this.#change((item) => item.clearDynamicProperties());
        }

        isStackableWith(itemStack) {
            return this.#read()?.isStackableWith(itemStack) ?? false;
        }
    }

    /** Whether [item] is [itemStack]'s kind: the same item, and stackable with it, or for an item that doesn't stack, the same item. */
    function sameKind(item, itemStack) {
        if (!(itemStack instanceof ItemStack)) throw new TypeError("It takes an ItemStack");
        return item.typeId === itemStack.typeId && (item.isStackable ? item.isStackableWith(itemStack) : true);
    }

    /** Where a player's inventory's slots are kept, by the player's [id]: what a Container reads and changes. */
    function inventoryOf(id) {
        return {
            valid: () => call("player.valid", id),
            size: () => call("player.inventorySize", id),
            items: () => call("player.items", id),
            item: (slot) => call("player.item", id, slot),
            setItem: (slot, wire) => call("player.setItem", id, slot, wire),
            addItem: (wire) => call("player.addItem", id, wire),
        };
    }

    /**
     * Slots, as Script API's `Container`, kept where [slots] reaches: a player's inventory, the
     * hotbar's slots first, 0 to 8, then the rest, to 35, or a virtual container's.
     */
    class Container {
        #slots;

        constructor(key, slots) {
            made(key);
            this.#slots = slots;
        }

        get isValid() {
            return this.#slots.valid();
        }

        get size() {
            return this.#slots.size();
        }

        /** What's in every slot, undefined for an empty one. */
        #items() {
            return revive(this.#slots.items()).map((item) => item ?? undefined);
        }

        #slot(slot) {
            const size = this.size;
            if (!Number.isInteger(slot) || slot < 0 || slot >= size) throw new ArgumentOutOfBoundsError(`A slot is a whole number from 0 to ${size - 1}, not ${slot}`);
            return slot;
        }

        get emptySlotsCount() {
            return this.#items().filter((item) => item === undefined).length;
        }

        getItem(slot) {
            return revive(this.#slots.item(this.#slot(slot))) ?? undefined;
        }

        /** Puts a copy of [itemStack] in [slot], or empties it. */
        setItem(slot, itemStack) {
            this.#slots.setItem(this.#slot(slot), itemWire(itemStack));
        }

        getSlot(slot) {
            this.#slot(slot);
            return new ContainerSlot(making, () => this.getItem(slot), (item) => this.setItem(slot, item), () => this.isValid);
        }

        /** Puts [itemStack] in, onto stacks of the same kind first, then into empty slots. Gives back what didn't fit, if any. */
        addItem(itemStack) {
            if (!(itemStack instanceof ItemStack)) throw new TypeError("addItem takes an ItemStack");
            const left = this.#slots.addItem(itemWire(itemStack));
            if (left === 0) return undefined;
            const rest = itemStack.clone();
            rest.amount = left;
            return rest;
        }

        clearAll() {
            this.#items().forEach((item, slot) => {
                if (item !== undefined) this.setItem(slot, undefined);
            });
        }

        /** Whether there are at least as many of [itemStack]'s kind as it has, across every slot. */
        contains(itemStack) {
            if (!(itemStack instanceof ItemStack)) throw new TypeError("contains takes an ItemStack");
            let found = 0;
            for (const item of this.#items()) if (item !== undefined && sameKind(item, itemStack)) found += item.amount;
            return found >= itemStack.amount;
        }

        /** The first slot with [itemStack]'s kind in it, if any. */
        find(itemStack) {
            const slot = this.#items().findIndex((item) => item !== undefined && sameKind(item, itemStack));
            return slot < 0 ? undefined : slot;
        }

        findLast(itemStack) {
            const slot = this.#items().findLastIndex((item) => item !== undefined && sameKind(item, itemStack));
            return slot < 0 ? undefined : slot;
        }

        firstEmptySlot() {
            const slot = this.#items().findIndex((item) => item === undefined);
            return slot < 0 ? undefined : slot;
        }

        firstItem() {
            const slot = this.#items().findIndex((item) => item !== undefined);
            return slot < 0 ? undefined : slot;
        }

        /** Moves what's in [fromSlot] to [toSlot] of [toContainer]: into it if it's empty, or onto a stack of its kind, as much as fits. */
        moveItem(fromSlot, toSlot, toContainer) {
            if (!(toContainer instanceof Container)) throw new TypeError("moveItem moves to a Container");
            const moving = this.getItem(fromSlot);
            toContainer.#slot(toSlot);
            if (moving === undefined) return;
            const there = toContainer.getItem(toSlot);
            if (there === undefined) {
                this.setItem(fromSlot, undefined);
                toContainer.setItem(toSlot, moving);
                return;
            }
            if (!there.isStackableWith(moving)) throw new Error(`Slot ${toSlot} holds something else`);
            const fits = Math.min(moving.amount, there.maxAmount - there.amount);
            if (fits <= 0) return;
            there.amount += fits;
            toContainer.setItem(toSlot, there);
            if (fits === moving.amount) {
                this.setItem(fromSlot, undefined);
            } else {
                moving.amount -= fits;
                this.setItem(fromSlot, moving);
            }
        }

        /** Swaps what's in [slot] with what's in [otherSlot] of [otherContainer]. */
        swapItems(slot, otherSlot, otherContainer) {
            if (!(otherContainer instanceof Container)) throw new TypeError("swapItems swaps with a Container");
            const mine = this.getItem(slot);
            const theirs = otherContainer.getItem(otherSlot);
            this.setItem(slot, theirs);
            otherContainer.setItem(otherSlot, mine);
        }

        /** Moves what's in [fromSlot] into [toContainer], as addItem puts it. Gives back what didn't fit, which stays where it was. */
        transferItem(fromSlot, toContainer) {
            if (!(toContainer instanceof Container)) throw new TypeError("transferItem moves to a Container");
            const moving = this.getItem(fromSlot);
            if (moving === undefined) return undefined;
            const left = toContainer.addItem(moving);
            this.setItem(fromSlot, left);
            return left;
        }
    }

    /** A player's inventory, as Script API's `EntityInventoryComponent`. */
    class EntityInventoryComponent extends EntityComponent {
        get typeId() {
            return EntityComponentTypes.Inventory;
        }

        get container() {
            return new Container(making, inventoryOf(this.entityId));
        }

        get inventorySize() {
            return call("player.inventorySize", this.entityId);
        }

        get containerType() {
            return "inventory";
        }

        get additionalSlotsPerStrength() {
            return 0;
        }

        get canBeSiphonedFrom() {
            return false;
        }

        get private() {
            return false;
        }

        get restrictToOwner() {
            return false;
        }
    }

    /** [slot], if it's one of EquipmentSlot. */
    function equipmentSlotOf(slot) {
        if (!Object.values(EquipmentSlot).includes(slot)) throw new TypeError(`${String(slot)} isn't an EquipmentSlot`);
        return slot;
    }

    /** What a player wears and holds, as Script API's `EntityEquippableComponent`. */
    class EntityEquippableComponent extends EntityComponent {
        get typeId() {
            return EntityComponentTypes.Equippable;
        }

        get totalArmor() {
            return call("player.armour", this.entityId).armor;
        }

        get totalToughness() {
            return call("player.armour", this.entityId).toughness;
        }

        getEquipment(equipmentSlot) {
            return revive(call("player.equipment", this.entityId, equipmentSlotOf(equipmentSlot))) ?? undefined;
        }

        /** Puts a copy of [itemStack] in the slot, or empties it. Returns whether it could: armour only goes where it's worn. */
        setEquipment(equipmentSlot, itemStack) {
            return call("player.setEquipment", this.entityId, equipmentSlotOf(equipmentSlot), itemWire(itemStack));
        }

        getEquipmentSlot(equipmentSlot) {
            const slot = equipmentSlotOf(equipmentSlot);
            return new ContainerSlot(making, () => this.getEquipment(slot), (item) => this.setEquipment(slot, item), () => this.isValid);
        }
    }

    // A player's components, by the types getComponent takes, with or without the namespace.
    const COMPONENTS = new Map([
        [EntityComponentTypes.Absorption, EntityAbsorptionComponent],
        ["absorption", EntityAbsorptionComponent],
        [EntityComponentTypes.Equippable, EntityEquippableComponent],
        ["equippable", EntityEquippableComponent],
        [EntityComponentTypes.Flight, EntityFlightComponent],
        ["flight", EntityFlightComponent],
        [EntityComponentTypes.Health, EntityHealthComponent],
        ["health", EntityHealthComponent],
        [EntityComponentTypes.Inventory, EntityInventoryComponent],
        ["inventory", EntityInventoryComponent],
    ]);

    /** A player in the game, by their ID: what they are and where reads the server as it's asked. */
    /** [text], which must be plain text, not rawtext: what the client shows over the hotbar and in toasts can't be. */
    function plain(text, what) {
        if (typeof text !== "string") throw new TypeError(`${what} is plain text, not rawtext`);
        return text;
    }

    function barColor(color) {
        const number = BAR_COLORS.indexOf(color);
        if (number < 0) throw new TypeError(`${String(color)} isn't a BossBarColor`);
        return number;
    }

    function barTitle(title) {
        if (typeof title !== "string") throw new TypeError("A boss bar's title is plain text");
        return title;
    }

    function barProgress(progress) {
        if (typeof progress !== "number") throw new TypeError("A boss bar's progress is a number, from 0 to 100");
        return progress;
    }

    function barId(id) {
        if (typeof id !== "string" || id === "") throw new TypeError("A boss bar's ID is text, not empty");
        return id;
    }

    /** One of the boss bars at the top of a player's screen, by its ID: setting its title, progress or color changes it at once. */
    class BossBar {
        #player;
        #id;

        constructor(key, player, id) {
            made(key);
            this.#player = player;
            this.#id = id;
        }

        #shown() {
            const bar = call("player.bossBar", this.#player, this.#id);
            if (bar === null) throw new InvalidBossBarError(`The player's boss bar ${this.#id} has been taken away`);
            return bar;
        }

        get id() {
            return this.#id;
        }

        get isValid() {
            return call("player.valid", this.#player) && call("player.bossBar", this.#player, this.#id) !== null;
        }

        get title() {
            return this.#shown().title;
        }

        set title(title) {
            call("player.changeBossBar", this.#player, this.#id, "title", barTitle(title));
        }

        get progress() {
            return this.#shown().progress;
        }

        set progress(progress) {
            call("player.changeBossBar", this.#player, this.#id, "progress", barProgress(progress));
        }

        get color() {
            return BAR_COLORS[this.#shown().color];
        }

        set color(color) {
            call("player.changeBossBar", this.#player, this.#id, "color", barColor(color));
        }
    }

    function sidebarText(text, what) {
        if (typeof text !== "string") throw new TypeError(`${what} is plain text`);
        return text;
    }

    function sidebarLines(lines) {
        if (!Array.isArray(lines)) throw new TypeError("A sidebar's lines are a list of plain text");
        return lines.map((line) => sidebarText(line, "A sidebar's line"));
    }

    /** A player's sidebar, down the side of their screen: setting its title or lines changes it at once. */
    class Sidebar {
        #id;

        constructor(key, id) {
            made(key);
            this.#id = id;
        }

        #shown() {
            const sidebar = call("player.sidebar", this.#id);
            if (sidebar === null) throw new InvalidSidebarError("The player's sidebar has been taken away");
            return sidebar;
        }

        get isValid() {
            return call("player.valid", this.#id) && call("player.sidebar", this.#id) !== null;
        }

        get title() {
            return this.#shown().title;
        }

        set title(title) {
            call("player.changeSidebar", this.#id, "title", sidebarText(title, "A sidebar's title"));
        }

        /** A copy, frozen, as changing it wouldn't change the sidebar: setLine does. */
        get lines() {
            return Object.freeze(this.#shown().lines);
        }

        set lines(lines) {
            call("player.changeSidebar", this.#id, "lines", sidebarLines(lines));
        }

        getLine(index) {
            return this.#shown().lines[index];
        }

        setLine(index, text) {
            if (typeof index !== "number") throw new TypeError("A sidebar's line is a number, from 0");
            call("player.changeSidebar", this.#id, "line", index, sidebarText(text, "A sidebar's line"));
        }
    }

    /** What a player sees on their screen, over the world: titles, the action bar and the HUD. */
    class ScreenDisplay {
        #id;
        #bars = new Map();
        #sidebar;

        constructor(key, id) {
            made(key);
            this.#id = id;
        }

        get isValid() {
            return call("player.valid", this.#id);
        }

        setTitle(title, options) {
            const args = [...message(title)];
            if (options !== undefined) {
                const { fadeInDuration, stayDuration, fadeOutDuration, subtitle } = options ?? {};
                if (![fadeInDuration, stayDuration, fadeOutDuration].every((value) => typeof value === "number")) {
                    throw new TypeError("A title's options need fadeInDuration, stayDuration and fadeOutDuration, in ticks");
                }
                args.push(...(subtitle === undefined ? [null, null] : message(subtitle)), fadeInDuration, stayDuration, fadeOutDuration);
            }
            call("player.setTitle", this.#id, ...args);
        }

        updateSubtitle(subtitle) {
            call("player.updateSubtitle", this.#id, ...message(subtitle));
        }

        setActionBar(text) {
            call("player.setActionBar", this.#id, ...message(text));
        }

        /** Kore's own: text just above the hotbar. */
        setPopup(text) {
            call("player.popup", this.#id, plain(text, "A popup"));
        }

        /** Kore's own: text over the hotbar, as a jukebox shows what it's playing. */
        setJukeboxPopup(text) {
            call("player.jukeboxPopup", this.#id, plain(text, "A jukebox popup"));
        }

        /** Kore's own: a short hint over the hotbar. */
        setTip(text) {
            call("player.tip", this.#id, plain(text, "A tip"));
        }

        /** Kore's own: a toast sliding in at the top of the screen, [title] over [message]. */
        setToast(title, message) {
            call("player.toast", this.#id, plain(title, "A toast's title"), plain(message, "A toast's message"));
        }

        /** Kore's own: shows the boss bar [id] at the top of their screen, under the others, or in place of the bar [id] they had. */
        setBossBar(id, options) {
            barId(id);
            if (options === null || typeof options !== "object") throw new TypeError("setBossBar takes an ID and { title, progress, color }");
            const { title, progress = 100, color = BossBarColor.Purple } = options;
            call("player.setBossBar", this.#id, id, barTitle(title), barProgress(progress), barColor(color));
            return this.#boss(id);
        }

        /** Kore's own: their boss bar [id], or undefined if they haven't one. */
        getBossBar(id) {
            return call("player.bossBar", this.#id, barId(id)) === null ? undefined : this.#boss(id);
        }

        /** Kore's own: all their boss bars, in the order they were first shown. */
        getBossBars() {
            return call("player.bossBars", this.#id).map((id) => this.#boss(id));
        }

        /** Kore's own: takes their boss bar [id] away, and says whether they had it. */
        removeBossBar(id) {
            return call("player.removeBossBar", this.#id, barId(id));
        }

        /** Kore's own: shows a sidebar down the side of their screen, in place of the one they had. */
        setSidebar(options) {
            if (options === null || typeof options !== "object") throw new TypeError("setSidebar takes { title, lines }");
            const { title, lines = [] } = options;
            call("player.setSidebar", this.#id, sidebarText(title, "A sidebar's title"), sidebarLines(lines));
            return this.#side();
        }

        /** Kore's own: their sidebar, or undefined if they haven't one. */
        getSidebar() {
            return call("player.sidebar", this.#id) === null ? undefined : this.#side();
        }

        /** Kore's own: takes their sidebar away, and says whether they had one. */
        removeSidebar() {
            return call("player.removeSidebar", this.#id);
        }

        #side() {
            this.#sidebar ??= new Sidebar(making, this.#id);
            return this.#sidebar;
        }

        #boss(id) {
            let bar = this.#bars.get(id);
            if (bar === undefined) this.#bars.set(id, (bar = new BossBar(making, this.#id, id)));
            return bar;
        }

        /** Kore's own: takes the title off their screen. */
        clearTitle() {
            call("player.clearTitle", this.#id);
        }

        /** Kore's own: takes the title off their screen, and puts its times and subtitle back as the client has them. */
        resetTitle() {
            call("player.resetTitle", this.#id);
        }

        setHudVisibility(visible, hudElements) {
            if (visible !== HudVisibility.Hide && visible !== HudVisibility.Reset) throw new TypeError("visible is a HudVisibility");
            call("player.setHud", this.#id, visible === HudVisibility.Hide, hudElements === undefined ? ALL_HUD : [...hudElements]);
        }

        hideAllExcept(hudElements = []) {
            const kept = new Set(hudElements);
            this.resetHudElementsVisibility();
            const hidden = ALL_HUD.filter((element) => !kept.has(element));
            if (hidden.length > 0) this.setHudVisibility(HudVisibility.Hide, hidden);
        }

        resetHudElementsVisibility() {
            this.setHudVisibility(HudVisibility.Reset);
        }

        getHiddenHudElements() {
            return call("player.hiddenHud", this.#id);
        }

        isForcedHidden(hudElement) {
            return this.getHiddenHudElements().includes(hudElement);
        }
    }

    /** [tag], which is text, as a tag must be. */
    function tagOf(tag) {
        if (typeof tag !== "string") throw new TypeError("A tag is text");
        return tag;
    }

    class Player {
        #id;
        #name;
        #xuid;
        #screen;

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

        /** Their Xbox user ID, or undefined for one with none, in offline mode without a proxy that passes it on. */
        get xuid() {
            return this.#xuid || undefined;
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
            return dimensionOf(call("player.dimension", this.#id)) ?? overworld;
        }

        /** Kore's own: the name of the world they're in. */
        get worldName() {
            return call("player.world", this.#id);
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
        /** Who they are on the world's scoreboard, or undefined if they've never held a score. */
        get scoreboardIdentity() {
            const wire = call("player.scoreboardIdentity", this.#id);
            return wire ? identityOf(wire) : undefined;
        }

        isOperator() {
            return call("player.isOperator", this.#id);
        }

        /** Gives them [tag], as /tag does. Returns whether they hadn't it. */
        addTag(tag) {
            return call("player.addTag", this.#id, tagOf(tag));
        }

        /** Takes [tag] off them. Returns whether they had it. */
        removeTag(tag) {
            return call("player.removeTag", this.#id, tagOf(tag));
        }

        hasTag(tag) {
            return call("player.hasTag", this.#id, tagOf(tag));
        }

        /** Their tags, in the order they were given. */
        getTags() {
            return call("player.tags", this.#id);
        }

        /** Makes them an operator, or stops them being one, as /op and /deop do. Returns whether that changed anything. */
        setOperator(operator) {
            if (typeof operator !== "boolean") throw new TypeError("setOperator takes true or false");
            return call("player.setOperator", this.#id, operator);
        }

        /** Disconnects them, showing [reason] if there is one, as /kick does. */
        kick(reason) {
            if (reason !== undefined && typeof reason !== "string") throw new TypeError("A kick's reason is text");
            call("player.kick", this.#id, reason ?? "");
        }

        sendMessage(text) {
            call("player.sendMessage", this.#id, ...message(text));
        }

        /** What they see on their screen, over the world: titles, the action bar and the HUD. */
        get onScreenDisplay() {
            this.#screen ??= new ScreenDisplay(making, this.#id);
            return this.#screen;
        }

        /** Their component of type [componentId], or undefined if they haven't one. */
        getComponent(componentId) {
            const type = COMPONENTS.get(String(componentId));
            return type ? new type(making, this.#id) : undefined;
        }

        /** Every component they have. */
        getComponents() {
            return [EntityAbsorptionComponent, EntityEquippableComponent, EntityFlightComponent, EntityHealthComponent, EntityInventoryComponent]
                .map((type) => new type(making, this.#id));
        }

        hasComponent(componentId) {
            return COMPONENTS.has(String(componentId));
        }

        /** What the plugin keeps on them as [identifier], if anything: it lasts as long as their save does. */
        getDynamicProperty(identifier) {
            return call("player.property", this.#id, propertyKey(identifier)) ?? undefined;
        }

        getDynamicPropertyIds() {
            return Object.keys(call("player.properties", this.#id));
        }

        getDynamicPropertyTotalByteCount() {
            return propertyBytes(call("player.properties", this.#id));
        }

        /** Keeps [value] on them as [identifier], or with undefined, takes it away. */
        setDynamicProperty(identifier, value) {
            call("player.setProperty", this.#id, propertyKey(identifier), value === undefined ? null : JSON.stringify(propertyValue(value)));
        }

        setDynamicProperties(values) {
            for (const [key, value] of propertyEntries(values)) call("player.setProperty", this.#id, key, value === undefined ? null : JSON.stringify(value));
        }

        clearDynamicProperties() {
            call("player.clearProperties", this.#id);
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
        if (value.$block) return new Block(making, value.$block.x, value.$block.y, value.$block.z, dimensionOf(value.$block.dimension) ?? overworld);
        if (value.$effect) return new Effect(making, value.$effect.typeId, value.$effect.amplifier, value.$effect.duration);
        if ("$permutation" in value) return new BlockPermutation(making, value.$permutation);
        if ("$blockType" in value) return new BlockType(making, value.$blockType);
        if ("$itemType" in value) return new ItemType(making, value.$itemType);
        if ("$entityType" in value) return new EntityType(making, value.$entityType);
        // Of what plugins keep on an item, only this plugin's.
        if (value.$item) return new ItemStack(making, { ...value.$item, properties: value.$item.properties?.[PLUGIN] ?? {} });
        if ("$dimension" in value) return dimensionOf(value.$dimension) ?? overworld;
        if ("$virtualContainer" in value) return virtuals.get(value.$virtualContainer);
        // JSON a command was given, as it is.
        if ("$json" in value) return value.$json;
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

    /**
     * A virtual container event's signal, whose subscribers can hear of only some containers, as
     * Script API's `VirtualContainerEventOptions` has them, by `containers`.
     */
    class VirtualContainerEventSignal {
        #callbacks = new Map();

        constructor(key) {
            made(key);
        }

        subscribe(callback, options) {
            if (typeof callback !== "function") throw new TypeError("A subscriber must be a function");
            if (options !== undefined && (options === null || typeof options !== "object")) throw new TypeError("A subscriber's options must be an object");
            const containers = options?.containers;
            if (containers !== undefined && (!Array.isArray(containers) || !containers.every((container) => container instanceof VirtualContainer))) {
                throw new TypeError("containers must be a list of VirtualContainers");
            }
            const only = containers && [...containers];
            this.#callbacks.set(callback, only ? (event) => { if (only.includes(event.container)) callback(event); } : callback);
            return callback;
        }

        unsubscribe(callback) {
            this.#callbacks.delete(callback);
        }

        get subscribers() {
            return [...this.#callbacks.values()];
        }
    }

    const BEFORE = [
        "chatSend", "effectAdd", "entityHeal", "entityHurt", "itemUse", "playerBreakBlock", "playerGameModeChange", "playerInteractWithBlock",
        "playerDimensionChange", "playerLeave", "playerPlaceBlock", "playerViolation", "weatherChange",
    ];
    const AFTER = [
        "buttonPush", "chatSend", "effectAdd", "entityDie", "entityHeal", "entityHealthChanged", "entityHurt", "entityItemPickup",
        "entityStartSneaking", "entityStopSneaking", "itemUse", "leverAction", "playerBreakBlock", "playerDimensionChange", "playerGameModeChange",
        "playerHotbarSelectedSlotChange", "playerInteractWithBlock", "playerJoin", "playerLeave", "playerLoad", "playerPlaceBlock", "playerSpawn",
        "playerStartBreakingBlock", "weatherChange",
    ];
    function signals(names, virtual) {
        const all = {};
        for (const name of names) all[name] = new WorldEventSignal(making);
        for (const name of virtual) all[name] = new VirtualContainerEventSignal(making);
        return Object.freeze(all);
    }
    // Only the plugin that made a virtual container hears of it, and its before event is Kore's own.
    const worldBefore = signals(BEFORE, ["virtualContainerItemChange"]);
    const worldAfter = signals(AFTER, ["virtualContainerClose", "virtualContainerItemChange"]);

    // The world's scoreboard, as Script API's. Its display slots are the sidebar and below players'
    // names: the pause screen's list isn't shown since Mojang's new pause screen.
    const DisplaySlotId = Object.freeze({ BelowName: "BelowName", Sidebar: "Sidebar" });
    const Direction = Object.freeze({ Down: "Down", East: "East", North: "North", South: "South", Up: "Up", West: "West" });
    const WeatherType = Object.freeze({ Clear: "Clear", Rain: "Rain", Thunder: "Thunder" });
    const EntityHealCause = Object.freeze({ Heal: "Heal", Regeneration: "Regeneration", SelfHeal: "SelfHeal", TotemOfUndying: "TotemOfUndying" });
    const PlayerDimensionChangeSource = Object.freeze({ PlayerRespawn: "PlayerRespawn", Portal: "Portal", TeleportCommand: "TeleportCommand", Unknown: "Unknown" });
    const EntityDamageCause = Object.freeze(Object.fromEntries([
        "anvil", "blockExplosion", "campfire", "charging", "contact", "drowning", "entityAttack", "entityExplosion", "fall", "fallingBlock",
        "fire", "fireTick", "fireworks", "flyIntoWall", "freezing", "lava", "lightning", "maceSmash", "magic", "magma", "none", "override",
        "piston", "projectile", "ramAttack", "selfDestruct", "sonicBoom", "soulCampfire", "stalactite", "stalagmite", "starve", "suffocation",
        "suicide", "temperature", "thorns", "void", "wither",
    ].map((cause) => [cause, cause])));
    const ObjectiveSortOrder = Object.freeze({ Ascending: 0, Descending: 1 });
    const ScoreboardIdentityType = Object.freeze({ Entity: "Entity", FakePlayer: "FakePlayer", Player: "Player" });

    /** Who holds scores: a player, an entity, or a fake player, only a name. */
    class ScoreboardIdentity {
        #id;
        #type;
        #displayName;
        #player;

        constructor(key, wire) {
            made(key);
            this.#id = wire.id;
            this.#type = wire.type;
            this.#displayName = wire.displayName;
            this.#player = wire.player ? revive(wire.player) : undefined;
        }

        get id() {
            return this.#id;
        }

        get type() {
            return this.#type;
        }

        get displayName() {
            return this.#displayName;
        }

        /** Whether they still hold a score on any objective. */
        get isValid() {
            return call("scoreboard.participants", null).some((identity) => identity.id === this.#id);
        }

        /** The player they are, if they're in the game. */
        getEntity() {
            return this.#player?.isValid ? this.#player : undefined;
        }
    }

    const identityOf = (wire) => new ScoreboardIdentity(making, wire);

    /** A score's holder as the server takes it: a player by their ID, an identity by its own, or a fake player by name. */
    function participantOf(participant) {
        if (participant instanceof Player) return ["player", participant.id];
        if (participant instanceof ScoreboardIdentity) return ["identity", participant.id];
        if (typeof participant === "string") return ["fake", participant];
        throw new TypeError("A participant is a player, a ScoreboardIdentity, or a fake player's name");
    }

    function scoreOf(score) {
        if (typeof score !== "number" || !Number.isFinite(score)) throw new TypeError("A score is a number");
        return Math.trunc(score);
    }

    class ScoreboardObjective {
        #id;
        #displayName;

        constructor(key, wire) {
            made(key);
            this.#id = wire.id;
            this.#displayName = wire.displayName;
        }

        get id() {
            return this.#id;
        }

        get displayName() {
            return this.#displayName;
        }

        get isValid() {
            return call("scoreboard.objective", this.#id) !== null;
        }

        addScore(participant, scoreToAdd) {
            return call("scoreboard.addScore", this.#id, participantOf(participant), scoreOf(scoreToAdd));
        }

        setScore(participant, score) {
            call("scoreboard.setScore", this.#id, participantOf(participant), scoreOf(score));
        }

        getScore(participant) {
            return call("scoreboard.score", this.#id, participantOf(participant)) ?? undefined;
        }

        getScores() {
            return call("scoreboard.scores", this.#id).map(({ participant, score }) => Object.freeze({ participant: identityOf(participant), score }));
        }

        getParticipants() {
            return call("scoreboard.participants", this.#id).map(identityOf);
        }

        hasParticipant(participant) {
            return this.getScore(participant) !== undefined;
        }

        removeParticipant(participant) {
            return call("scoreboard.removeParticipant", this.#id, participantOf(participant));
        }
    }

    const objectiveOf = (wire) => (wire ? new ScoreboardObjective(making, wire) : undefined);
    const objectiveId = (objective) => (objective instanceof ScoreboardObjective ? objective.id : objective);

    function slotOf(displaySlotId) {
        if (!Object.values(DisplaySlotId).includes(displaySlotId)) throw new TypeError(`${String(displaySlotId)} isn't a DisplaySlotId`);
        return displaySlotId;
    }

    class Scoreboard {
        constructor(key) {
            made(key);
        }

        addObjective(objectiveId, displayName) {
            if (typeof objectiveId !== "string") throw new TypeError("An objective's ID is text");
            if (displayName !== undefined && typeof displayName !== "string") throw new TypeError("An objective's display name is text");
            return objectiveOf(call("scoreboard.addObjective", objectiveId, displayName ?? null));
        }

        removeObjective(objective) {
            const id = objectiveId(objective);
            if (typeof id !== "string") throw new TypeError("removeObjective takes an objective or its ID");
            return call("scoreboard.removeObjective", id);
        }

        getObjective(objectiveId) {
            return objectiveOf(call("scoreboard.objective", String(objectiveId)));
        }

        getObjectives() {
            return call("scoreboard.objectives").map(objectiveOf);
        }

        getObjectiveAtDisplaySlot(displaySlotId) {
            const shown = call("scoreboard.display", slotOf(displaySlotId));
            return shown ? Object.freeze({ objective: objectiveOf(shown.objective), sortOrder: shown.sortOrder }) : undefined;
        }

        /** Shows an objective in a slot, highest scores first unless it's told otherwise, and gives what was shown there. */
        setObjectiveAtDisplaySlot(displaySlotId, objectiveDisplaySetting) {
            const { objective, sortOrder = ObjectiveSortOrder.Descending } = objectiveDisplaySetting ?? {};
            if (!(objective instanceof ScoreboardObjective)) throw new TypeError("setObjectiveAtDisplaySlot needs { objective }");
            if (sortOrder !== ObjectiveSortOrder.Ascending && sortOrder !== ObjectiveSortOrder.Descending) throw new TypeError(`${String(sortOrder)} isn't an ObjectiveSortOrder`);
            return objectiveOf(call("scoreboard.setDisplay", slotOf(displaySlotId), objective.id, sortOrder));
        }

        clearObjectiveAtDisplaySlot(displaySlotId) {
            return objectiveOf(call("scoreboard.setDisplay", slotOf(displaySlotId), null, ObjectiveSortOrder.Descending));
        }

        getParticipants() {
            return call("scoreboard.participants", null).map(identityOf);
        }
    }

    const scoreboard = new Scoreboard(making);

    // Virtual containers, as Script API's: slots that are nowhere in the world, which players see in a chest's screen.
    const VirtualContainerOpenErrorReason = Object.freeze({
        ContainerScreenOpen: "ContainerScreenOpen", PlayerDead: "PlayerDead", PlayerNotReady: "PlayerNotReady", PlayerSleeping: "PlayerSleeping",
        PlayerSpectating: "PlayerSpectating", PreviousScreenClosing: "PreviousScreenClosing",
    });
    const VirtualContainerCloseReason = Object.freeze({
        PlayerClosed: "PlayerClosed", PlayerDied: "PlayerDied", PlayerLeft: "PlayerLeft", PlayerSpectating: "PlayerSpectating",
        ServerClosed: "ServerClosed", UserBusy: "UserBusy",
    });

    /** Why a virtual container couldn't be shown to a player, by one of VirtualContainerOpenErrorReason. */
    class VirtualContainerOpenError extends Error {
        constructor(key, reason) {
            made(key);
            super(`The virtual container can't open: ${reason}`);
            this.name = "VirtualContainerOpenError";
            Object.defineProperty(this, "reason", { value: reason, enumerable: true });
        }
    }

    /** The plugin's virtual containers, by the ID the server knows each by. */
    const virtuals = new Map();

    /** Whether a virtualContainerItemChange before event is being fired, as which no virtual container can change. */
    let vetting = false;
    function unvetted() {
        if (vetting) throw new Error("A virtualContainerItemChange before event can't change a virtual container: do it in system.run, once it's done");
    }

    class VirtualContainer extends Container {
        #id;
        #title;

        constructor(key, id, size, title) {
            super(key, {
                valid: () => true,
                size: () => size,
                items: () => call("virtual.items", id),
                item: (slot) => call("virtual.item", id, slot),
                setItem: (slot, wire) => {
                    unvetted();
                    call("virtual.setItem", id, slot, wire);
                },
                addItem: (wire) => {
                    unvetted();
                    return call("virtual.addItem", id, wire);
                },
            });
            this.#id = id;
            this.#title = title;
        }

        get title() {
            return this.#title;
        }

        /** Shows it to [player], or throws VirtualContainerOpenError with why it can't. */
        open(player) {
            if (!(player instanceof Player)) throw new TypeError("open takes a Player");
            unvetted();
            const refused = call("virtual.open", this.#id, player.id);
            if (refused != null) throw new VirtualContainerOpenError(making, refused);
        }

        /** Closes it for [player], or for everyone with none. Gives how many it closed it for. */
        close(player) {
            if (player !== undefined && !(player instanceof Player)) throw new TypeError("close takes a Player, or nothing");
            unvetted();
            return call("virtual.close", this.#id, player?.id ?? null);
        }

        getViewers() {
            return revive(call("virtual.viewers", this.#id));
        }
    }

    class VirtualContainerManager {
        constructor(key) {
            made(key);
        }

        /** Makes a virtual container of [size] slots, 1 to 54, under [title], none if it isn't given. */
        create(options) {
            if (options === null || typeof options !== "object") throw new TypeError("create takes { size, title }");
            const { size, title = "" } = options;
            if (typeof size !== "number") throw new TypeError("A virtual container's size is a number");
            if (typeof title !== "string") throw new TypeError("A virtual container's title is text");
            const id = call("virtual.create", size, title);
            const container = new VirtualContainer(making, id, size, title);
            virtuals.set(id, container);
            return container;
        }
    }

    const virtualContainerManager = new VirtualContainerManager(making);

    class World {
        constructor(key) {
            made(key);
            this.beforeEvents = worldBefore;
            this.afterEvents = worldAfter;
            this.scoreboard = scoreboard;
            this.virtualContainerManager = virtualContainerManager;
            Object.freeze(this);
        }

        getAllPlayers() {
            return revive(call("world.players"));
        }

        getPlayers() {
            return this.getAllPlayers();
        }

        getDimension(dimensionId) {
            const dimension = dimensionOf(dimensionId);
            if (!dimension) throw new Error(`There's no dimension called ${dimensionId}: there's the overworld, the nether and the_end`);
            return dimension;
        }

        sendMessage(text) {
            call("world.sendMessage", ...message(text));
        }

        /** What the plugin keeps on the world as [identifier], if anything: the world saves it. */
        getDynamicProperty(identifier) {
            return call("world.property", propertyKey(identifier)) ?? undefined;
        }

        getDynamicPropertyIds() {
            return Object.keys(call("world.properties"));
        }

        getDynamicPropertyTotalByteCount() {
            return propertyBytes(call("world.properties"));
        }

        /** Keeps [value] on the world as [identifier], or with undefined, takes it away. */
        setDynamicProperty(identifier, value) {
            call("world.setProperty", propertyKey(identifier), value === undefined ? null : JSON.stringify(propertyValue(value)));
        }

        setDynamicProperties(values) {
            for (const [key, value] of propertyEntries(values)) call("world.setProperty", key, value === undefined ? null : JSON.stringify(value));
        }

        clearDynamicProperties() {
            call("world.clearProperties");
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
        if (name === "virtualContainerClose") event.items = event.items.map((item) => item ?? undefined);
        // A change to a virtual container is mid-way as its before event's asked about it: it can't change again then.
        const vetted = before && name === "virtualContainerItemChange";
        if (vetted) vetting = true;
        try {
            for (const callback of callbacks) {
                try {
                    callback(event);
                } catch (e) {
                    host.log("error", `A ${name} subscriber failed: ${shown(e)}`);
                }
            }
        } finally {
            if (vetted) vetting = false;
        }
        // A player gone is forgotten, for the next with their ID to be someone new.
        if (!before && name === "playerLeave") players.delete(event.playerId);
        return before ? event.cancel === true : cancelled;
    }

    /**
     * Fires the before event [name] at the plugin's subscribers, with what it's about, [payload],
     * whose fields [writable] names they can change, and cancel, as another plugin may have left
     * them. Returns those fields as the subscribers left them, as JSON: the server checks them.
     */
    function amend(name, payload, writable) {
        const callbacks = worldBefore[name]?.subscribers ?? [];
        const event = revive(JSON.parse(payload));
        for (const callback of callbacks) {
            try {
                callback(event);
            } catch (e) {
                host.log("error", `A ${name} subscriber failed: ${shown(e)}`);
            }
        }
        const left = { cancel: event.cancel === true };
        for (const field of JSON.parse(writable)) left[field] = event[field];
        return JSON.stringify(left);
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
        stepJobs();
    }

    /**
     * Steps the plugin's jobs, each up to its next yield in turn, round and round, until they're
     * done or the tick's slice for them is up. Every job steps at least once a tick. One that
     * throws is logged and stops; the rest carry on.
     */
    function stepJobs() {
        const until = Date.now() + JOB_BUDGET;
        do {
            for (const [id, job] of [...jobs]) {
                if (!jobs.has(id)) continue;
                try {
                    if (job.next().done) jobs.delete(id);
                } catch (e) {
                    jobs.delete(id);
                    host.log("error", `A job failed: ${shown(e)}`);
                }
            }
        } while (jobs.size > 0 && Date.now() < until);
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

    /**
     * Runs the command callback numbered [id], for the command [name], as [origin], with
     * [args], as the server wrote them. Returns what it came to: a failure, with the error's
     * message, if it threw, which the console logs with where.
     */
    function runCommand(id, originJson, argsJson, name) {
        const callback = commandCallbacks.get(id);
        if (!callback) return JSON.stringify({ status: CommandStatus.Failure, message: `/${name} has nothing to run` });
        const origin = Object.freeze(revive(JSON.parse(originJson)));
        const args = revive(JSON.parse(argsJson)).map((arg) => (arg === null ? undefined : arg));
        try {
            const result = callback(origin, ...args);
            if (result === undefined || result === null) return JSON.stringify({ status: CommandStatus.Success });
            const failed = result.status === CommandStatus.Failure;
            return JSON.stringify({ status: failed ? CommandStatus.Failure : CommandStatus.Success, message: result.message == null ? undefined : String(result.message) });
        } catch (e) {
            host.log("error", `/${name} failed: ${shown(e)}`);
            return JSON.stringify({ status: CommandStatus.Failure, message: e instanceof Error ? e.message : String(e) });
        }
    }

    /** Fires the startup event at the plugin's subscribers, with the server's registries; one failing doesn't stop the rest. */
    function fireStartup(registry) {
        const event = new StartupEvent(making, new WorldRegistry(making, registry), new CommandRegistry(making, registry));
        for (const callback of [...startupCallbacks]) {
            try {
                callback(event);
            } catch (e) {
                host.log("error", `A startup subscriber failed: ${shown(e)}`);
            }
        }
    }

    // @kore-bds/admin: what administers the server, as Script API's @minecraft/server-admin, under one server object.
    const DisconnectedError = error("DisconnectedError");

    /** Calls the server about the player at the door the plugin knows as [token], as call does. */
    function joinCall(action, token, argument) {
        const answer = JSON.parse(host.join(action, token, argument));
        if ("error" in answer) throw new (answer.error === "DisconnectedError" ? DisconnectedError : Error)(answer.message);
        return answer.ok;
    }

    /** A player at the door, logged in, before the resource packs, whom the plugin can let in or turn away. */
    class AsyncPlayerJoinBeforeEvent {
        #token;
        #name;
        #xuid;

        constructor(key, token, { name, xuid }) {
            made(key);
            this.#token = token;
            this.#name = name;
            this.#xuid = xuid;
        }

        get name() {
            return this.#name;
        }

        get xuid() {
            return this.#xuid;
        }

        allowJoin() {
            joinCall("allow", this.#token);
        }

        disallowJoin(reason) {
            if (reason !== undefined && typeof reason !== "string") throw new TypeError("disallowJoin's reason is text");
            joinCall("disallow", this.#token, reason ?? "");
        }

        isValid() {
            return joinCall("valid", this.#token);
        }
    }

    class AsyncPlayerJoinBeforeEventSignal {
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
            if (at < 0) return false;
            this.#callbacks.splice(at, 1);
            return true;
        }

        get subscribers() {
            return [...this.#callbacks];
        }
    }

    class ServerBeforeEvents {
        constructor(key) {
            made(key);
            this.asyncPlayerJoin = new AsyncPlayerJoinBeforeEventSignal(making);
            Object.freeze(this);
        }
    }

    class Server {
        constructor(key) {
            made(key);
            this.beforeEvents = new ServerBeforeEvents(making);
            Object.freeze(this);
        }

        /**
         * Sends [player] to another server, by { hostname, port }, the port 19132 if it's left out, or, as Kore's own, to another
         * world the server plays, by { world }. Returns whether they're on their way, which they aren't to a world they're in, or
         * one that's full, while they're dead, or partway through another move.
         */
        transferPlayer(player, options) {
            if (!(player instanceof Player)) throw new TypeError("transferPlayer moves a Player");
            if (options === null || typeof options !== "object") throw new TypeError("transferPlayer takes { world } or { hostname, port }");
            if (options.world !== undefined) {
                if (typeof options.world !== "string") throw new TypeError("A world's name is text");
                return call("server.moveToWorld", player.id, options.world);
            }
            if (options.netherNetId !== undefined) throw new Error("Kore can't transfer a player by NetherNet ID");
            const { hostname, port = DEFAULT_PORT } = options;
            if (typeof hostname !== "string" || hostname === "") throw new TypeError("A server to transfer to needs a hostname");
            if (!Number.isInteger(port) || port < 1 || port > 65535) throw new RangeError("A port is a whole number from 1 to 65535");
            call("player.transfer", player.id, hostname, port);
            return true;
        }

        /** The names of the worlds the server plays, the one players join first. */
        getWorlds() {
            return call("server.worlds");
        }
    }

    /** The port Bedrock servers are on, unless they say otherwise. */
    const DEFAULT_PORT = 19132;

    const server = new Server(making);

    /**
     * A player at the door, [payload], known as [token]: every asyncPlayerJoin subscriber hears of
     * them at once, and once every promise has settled, the server hears the plugin's answer. One
     * that throws, or whose promise is rejected, turns them away. With no subscribers, the plugin
     * has nothing to say, and they don't wait on it.
     */
    function join(token, payload) {
        const callbacks = server.beforeEvents.asyncPlayerJoin.subscribers;
        if (callbacks.length === 0) return;
        joinCall("hear", token);
        const event = new AsyncPlayerJoinBeforeEvent(making, token, JSON.parse(payload));
        const running = callbacks.map((callback) => Promise.resolve().then(() => callback(event)));
        Promise.allSettled(running).then((results) => {
            const failed = results.find((result) => result.status === "rejected");
            joinCall("done", token, failed ? shown(failed.reason) : undefined);
        });
    }

    const admin = Object.freeze({
        AsyncPlayerJoinBeforeEvent, AsyncPlayerJoinBeforeEventSignal, DisconnectedError, Server, ServerBeforeEvents,
        server,
    });

    // @kore-bds/ui: forms, as Script API's @minecraft/server-ui: a window of buttons, a yes or no, or fields to fill in.
    const FormCancelationReason = Object.freeze({ UserBusy: "UserBusy", UserClosed: "UserClosed" });
    const FormRejectReason = Object.freeze({ MalformedResponse: "MalformedResponse", PlayerQuit: "PlayerQuit", ServerShutdown: "ServerShutdown" });

    const FormRejectError = error("FormRejectError");

    const REJECTIONS = {
        MalformedResponse: "The player's answer to the form couldn't be read",
        PlayerQuit: "The player left before answering the form",
        ServerShutdown: "The server stopped before the player answered the form",
    };

    /** The error for a form that won't be answered, for [reason]. */
    function rejection(reason) {
        const failure = new FormRejectError(REJECTIONS[reason] ?? REJECTIONS.MalformedResponse);
        Object.defineProperty(failure, "reason", { value: REJECTIONS[reason] ? reason : FormRejectReason.MalformedResponse, enumerable: true });
        return failure;
    }

    /** [value] as a form shows it: text as it is, and rawtext as the client reads it, as a message's is. */
    function formText(value, what) {
        if (typeof value === "string") return value;
        if (value === null || typeof value !== "object") throw new TypeError(`${what} is text or rawtext`);
        const parts = (Array.isArray(value) ? value : [value]).map((part) => (typeof part === "string" ? { text: part } : part));
        return parts.length === 1 && parts[0] && Array.isArray(parts[0].rawtext) ? parts[0] : { rawtext: parts };
    }

    function options(value, what) {
        if (value === undefined) return {};
        if (value === null || typeof value !== "object") throw new TypeError(`${what}'s options are an object`);
        return value;
    }

    function finite(value, what) {
        if (typeof value !== "number" || !Number.isFinite(value)) throw new TypeError(`${what} is a number`);
        return value;
    }

    class FormResponse {
        constructor(key, cancelationReason) {
            made(key);
            this.canceled = cancelationReason !== undefined;
            this.cancelationReason = cancelationReason;
        }
    }

    class ActionFormResponse extends FormResponse {
        constructor(key, cancelationReason, selection) {
            super(key, cancelationReason);
            this.selection = selection;
            Object.freeze(this);
        }
    }

    class MessageFormResponse extends FormResponse {
        constructor(key, cancelationReason, selection) {
            super(key, cancelationReason);
            this.selection = selection;
            Object.freeze(this);
        }
    }

    class ModalFormResponse extends FormResponse {
        constructor(key, cancelationReason, formValues) {
            super(key, cancelationReason);
            this.formValues = formValues === undefined ? undefined : Object.freeze(formValues);
            Object.freeze(this);
        }
    }

    // The forms waiting on players' answers, by the token each was shown with: its promise, and how to read the answer.
    const waiting = new Map();
    let lastToken = 0;

    /**
     * Shows [player] the form [json], and gives a promise of what they do: [read] makes the response from their answer,
     * or throws if it can't be read, and [closed] makes it from why there was none.
     */
    function showForm(player, json, read, closed) {
        if (!(player instanceof Player)) throw new TypeError("A form is shown to a Player");
        const token = ++lastToken;
        return new Promise((resolve, reject) => {
            waiting.set(token, { resolve, reject, read, closed });
            try {
                call("form.show", player.id, JSON.stringify(json), token);
            } catch (failure) {
                waiting.delete(token);
                reject(failure);
            }
        });
    }

    /** What became of the form shown as [token], [settled]: an answer, or why there isn't one. */
    function answerForm(token, settled) {
        const form = waiting.get(token);
        if (!form) return;
        waiting.delete(token);
        const { answer, cancelled, rejected } = JSON.parse(settled);
        if (rejected !== undefined) return form.reject(rejection(rejected));
        if (cancelled !== undefined) return form.resolve(form.closed(cancelled));
        let value;
        try {
            value = JSON.parse(answer);
        } catch {
            return form.reject(rejection(FormRejectReason.MalformedResponse));
        }
        // An answer of null is the form closed.
        if (value === null) return form.resolve(form.closed(FormCancelationReason.UserClosed));
        let response;
        try {
            response = form.read(value);
        } catch {
            return form.reject(rejection(FormRejectReason.MalformedResponse));
        }
        form.resolve(response);
    }

    /** A window of buttons, as Script API's ActionFormData, with headers, labels and dividers among them. */
    class ActionFormData {
        #title = "";
        #body = "";
        #elements = [];

        title(titleText) {
            this.#title = formText(titleText, "A form's title");
            return this;
        }

        body(bodyText) {
            this.#body = formText(bodyText, "A form's body");
            return this;
        }

        button(text, iconPath) {
            const button = { type: "button", text: formText(text, "A button's text") };
            if (iconPath !== undefined) {
                if (typeof iconPath !== "string") throw new TypeError("A button's icon is a path, like textures/items/apple");
                // Kore's own: an icon on the web, by its address.
                button.image = { type: /^https?:\/\//i.test(iconPath) ? "url" : "path", data: iconPath };
            }
            this.#elements.push(button);
            return this;
        }

        header(text) {
            this.#elements.push({ type: "header", text: formText(text, "A header") });
            return this;
        }

        label(text) {
            this.#elements.push({ type: "label", text: formText(text, "A label") });
            return this;
        }

        divider() {
            this.#elements.push({ type: "divider", text: "" });
            return this;
        }

        show(player) {
            const buttons = this.#elements.filter((element) => element.type === "button").length;
            const json = { type: "form", title: this.#title, content: this.#body, elements: this.#elements.map((element) => ({ ...element })) };
            return showForm(
                player,
                json,
                (value) => {
                    // The client answers with the button's place among the buttons alone.
                    if (!Number.isInteger(value) || value < 0 || value >= buttons) throw new Error("not a button");
                    return new ActionFormResponse(making, undefined, value);
                },
                (reason) => new ActionFormResponse(making, reason, undefined),
            );
        }
    }

    /** A message with two buttons, as Script API's MessageFormData: button1 is selection 0, and button2 is 1. */
    class MessageFormData {
        #title = "";
        #body = "";
        #button1 = "";
        #button2 = "";

        title(titleText) {
            this.#title = formText(titleText, "A form's title");
            return this;
        }

        body(bodyText) {
            this.#body = formText(bodyText, "A form's body");
            return this;
        }

        button1(text) {
            this.#button1 = formText(text, "A button's text");
            return this;
        }

        button2(text) {
            this.#button2 = formText(text, "A button's text");
            return this;
        }

        show(player) {
            const json = { type: "modal", title: this.#title, content: this.#body, button1: this.#button1, button2: this.#button2 };
            return showForm(
                player,
                json,
                (value) => {
                    if (typeof value !== "boolean") throw new Error("not a button");
                    return new MessageFormResponse(making, undefined, value ? 0 : 1);
                },
                (reason) => new MessageFormResponse(making, reason, undefined),
            );
        }
    }

    /** A form of fields to fill in, as Script API's ModalFormData: text fields, toggles, sliders and dropdowns. */
    class ModalFormData {
        #title = "";
        #submit;
        #elements = [];

        title(titleText) {
            this.#title = formText(titleText, "A form's title");
            return this;
        }

        submitButton(submitButtonText) {
            this.#submit = formText(submitButtonText, "The submit button's text");
            return this;
        }

        header(text) {
            this.#elements.push({ type: "header", text: formText(text, "A header") });
            return this;
        }

        label(text) {
            this.#elements.push({ type: "label", text: formText(text, "A label") });
            return this;
        }

        divider() {
            this.#elements.push({ type: "divider", text: "" });
            return this;
        }

        textField(label, placeholderText, textFieldOptions) {
            const { defaultValue = "", tooltip } = options(textFieldOptions, "A text field");
            const field = {
                type: "input",
                text: formText(label, "A text field's label"),
                placeholder: formText(placeholderText, "A text field's placeholder"),
                default: formText(defaultValue, "A text field's default"),
            };
            if (tooltip !== undefined) field.tooltip = formText(tooltip, "A tooltip");
            this.#elements.push(field);
            return this;
        }

        toggle(label, toggleOptions) {
            const { defaultValue = false, tooltip } = options(toggleOptions, "A toggle");
            if (typeof defaultValue !== "boolean") throw new TypeError("A toggle's default is true or false");
            const field = { type: "toggle", text: formText(label, "A toggle's label"), default: defaultValue };
            if (tooltip !== undefined) field.tooltip = formText(tooltip, "A tooltip");
            this.#elements.push(field);
            return this;
        }

        slider(label, minimumValue, maximumValue, sliderOptions) {
            const min = finite(minimumValue, "A slider's minimum");
            const max = finite(maximumValue, "A slider's maximum");
            if (max < min) throw new RangeError(`A slider's maximum, ${max}, is less than its minimum, ${min}`);
            const { valueStep = 1, defaultValue = min, tooltip } = options(sliderOptions, "A slider");
            const step = finite(valueStep, "A slider's step");
            if (step <= 0) throw new RangeError("A slider's step is more than 0");
            const field = {
                type: "slider",
                text: formText(label, "A slider's label"),
                min,
                max,
                step,
                default: Math.min(Math.max(finite(defaultValue, "A slider's default"), min), max),
            };
            if (tooltip !== undefined) field.tooltip = formText(tooltip, "A tooltip");
            this.#elements.push(field);
            return this;
        }

        dropdown(label, items, dropdownOptions) {
            if (!Array.isArray(items)) throw new TypeError("A dropdown's items are a list");
            const { defaultValueIndex = 0, tooltip } = options(dropdownOptions, "A dropdown");
            if (!Number.isInteger(defaultValueIndex) || defaultValueIndex < 0) throw new RangeError("A dropdown's default is an index, 0 or more");
            const field = {
                type: "dropdown",
                text: formText(label, "A dropdown's label"),
                options: items.map((item) => formText(item, "A dropdown's item")),
                default: Math.min(defaultValueIndex, Math.max(items.length - 1, 0)),
            };
            if (tooltip !== undefined) field.tooltip = formText(tooltip, "A tooltip");
            this.#elements.push(field);
            return this;
        }

        show(player) {
            const elements = this.#elements.map((element) => ({ ...element }));
            const json = { type: "custom_form", title: this.#title, content: elements };
            if (this.#submit !== undefined) json.submit = this.#submit;
            return showForm(
                player,
                json,
                (value) => {
                    // A value for each element, in order: what headers, labels and dividers get is left undefined.
                    if (!Array.isArray(value)) throw new Error("not a list of values");
                    const values = elements.map((element, at) => {
                        const entry = value[at];
                        switch (element.type) {
                            case "input":
                                if (typeof entry !== "string") throw new Error("not text");
                                return entry;
                            case "toggle":
                                if (typeof entry !== "boolean") throw new Error("not a toggle");
                                return entry;
                            case "slider":
                                if (typeof entry !== "number" || entry < element.min || entry > element.max) throw new Error("not on the slider");
                                return entry;
                            case "dropdown":
                                if (!Number.isInteger(entry) || entry < 0 || entry >= element.options.length) throw new Error("not an item");
                                return entry;
                            default:
                                return undefined;
                        }
                    });
                    return new ModalFormResponse(making, undefined, values);
                },
                (reason) => new ModalFormResponse(making, reason, undefined),
            );
        }
    }

    /** What closes players' forms, as Script API's UIManager. */
    class UIManager {
        constructor(key) {
            made(key);
            Object.freeze(this);
        }

        /** Closes every form [player] has up, each of which is answered as closed. */
        closeAllForms(player) {
            if (!(player instanceof Player)) throw new TypeError("closeAllForms closes a Player's forms");
            call("form.closeAll", player.id);
        }
    }

    const uiManager = new UIManager(making);

    const ui = Object.freeze({
        ActionFormData, ActionFormResponse, FormCancelationReason, FormRejectError, FormRejectReason, FormResponse,
        MessageFormData, MessageFormResponse, ModalFormData, ModalFormResponse, UIManager,
        uiManager,
    });

    const core = Object.freeze({
        Difficulty, Experiment, FlatPreset, GameMode, Generator,
        CommandErrorReason, CommandParamType, CommandPermissionLevel, CommandSource, CommandStatus, EntityComponentTypes,
        BossBarColor, Direction, DisplaySlotId, EntityDamageCause, EntityHealCause, EquipmentSlot, HudElement, HudVisibility, ObjectiveSortOrder,
        PlayerDimensionChangeSource, ScoreboardIdentityType, WeatherType,
        Container, ContainerSlot, EntityAbsorptionComponent, EntityAttributeComponent, EntityEquippableComponent, EntityHealthComponent, EntityInventoryComponent,
        BossBar, EntityComponent, EntityFlightComponent, Scoreboard, ScoreboardIdentity, ScoreboardObjective, ScreenDisplay, Sidebar,
        Block, BlockPermutation, BlockType, Dimension, Effect, EntityType, ItemStack, ItemType, Player, World, WorldEventSignal,
        BiomeType, BiomeTypes, BlockTypes, DimensionType, DimensionTypes, EffectType, EffectTypes, EnchantmentType, EnchantmentTypes, EntityTypes, ItemTypes,
        CommandError, CommandRegistry,
        VirtualContainer, VirtualContainerCloseReason, VirtualContainerManager, VirtualContainerOpenError, VirtualContainerOpenErrorReason,
        StartupBeforeEventSignal, StartupEvent, System, SystemBeforeEvents, WorldRegistry,
        ArgumentOutOfBoundsError, InvalidBossBarError, InvalidEntityError, InvalidSidebarError, LocationOutOfWorldBoundariesError, PropertyOutOfBoundsError,
        WorldAlreadyRegisteredError, WorldInvalidRegistryError, WorldNameError, WorldOptionsError,
        system, world,
    });
    return { core, admin, ui, answerForm, join, console, fireStartup, runCommand, dispatch, amend, tick: ticked };
})
