<div align="center">

# ⛏️ Kore

**A lean, modern Minecraft: Bedrock Edition server engine, written from scratch in Kotlin.**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![JDK](https://img.shields.io/badge/JDK-25-ED8B00?logo=openjdk&logoColor=white)](https://adoptium.net)
[![Netty](https://img.shields.io/badge/Netty-4.1-1E8C45)](https://netty.io)
[![Transport](https://img.shields.io/badge/transport-NetherNet-62B47A)](https://minecraft.wiki/w/NetherNet)
[![Status](https://img.shields.io/badge/status-pre--alpha-orange)](#-milestones)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Discord](https://img.shields.io/badge/Discord-join%20us-5865F2?logo=discord&logoColor=white)](https://discord.gg/hNG9t24NNK)

[Philosophy](#-philosophy) · [Getting Started](#-getting-started) · [Milestones](#-milestones) · [Contributing](CONTRIBUTING.md)

</div>

---

> [!WARNING]
> Kore is in early development. Players can join a flat world, go to the Nether and the End, build, mine, craft, wire up redstone and pistons, and play together, and the world is saved. Mobs are on their way: farm animals, mounts and the overworld's monsters (zombies and their kin, skeletons and their kin, spiders, creepers, witches, slimes, endermen and more), snow and iron golems, polar bears, wolves, cats, ocelots, goats, foxes, pandas, parrots, bees, allays, phantoms, guardians, ghasts, blazes, shulkers, breezes, hoglins, zoglins, striders, magma cubes, piglins, piglin brutes, zombified piglins, wither skeletons, fish, squid, frogs, tadpoles, turtles, axolotls, dolphins, bats, villagers and more run from the game's own entity files. Animals and monsters spawn on their own, leads and llama caravans work, wolves and cats can be tamed, villagers trade, take jobs at job sites, work, sleep and have babies, zombie villagers can be cured, and wandering traders come by.
> Follow the [milestones](#-milestones) to see where things stand.

## 🧭 Philosophy

Kore is not a fork, a wrapper, or a port of an existing server. It's a ground-up engine built around a few rules:

- **Simple beats clever.** Small files, flat packages, plain functions. If a newcomer can't follow a code path in one sitting, it's too complicated.
- **Fast by default.** Non-blocking I/O end to end, no reflection-driven plugin layer, no work on the event loop that doesn't belong there.
- **Real Kotlin.** Data classes, sealed types, extension functions and lambdas. Not Java written with Kotlin syntax.
- **No legacy baggage.** No `Manager` singletons, no abstract base class towers, no Bukkit-era patterns kept around for familiarity.
- **NetherNet only.** RakNet is deprecated for Bedrock Dedicated Server. Kore targets the WebRTC-based NetherNet transport and nothing else.
- **Vanilla behaviour.** Kore plays like Bedrock Edition. Server policy, like rate limits, is for whoever builds on it.

## 🧰 Tech Stack

| Layer | Choice |
| --- | --- |
| Language | **Kotlin 2.4** on **JDK 25** |
| Build | **Gradle** (Kotlin DSL) |
| Networking | **Netty 4**, for TCP signaling and UDP gameplay |
| WebRTC | ICE-lite, DTLS 1.2 from the **JDK**, and **SCTP written in Kotlin**, with no native libraries |
| NBT | **Cloudburst NBT** |
| Game data | **[KoreMC/data](https://github.com/KoreMC/data)**, dumped from the game by CloudburstMC, with mining and stack data from minecraft-data |
| Worlds | **LevelDB**, as the game saves worlds, through Hive's [leveldb-mcpe-java](https://github.com/HiveGamesOSS/leveldb-mcpe-java) |
| Logging | **SLF4J + Logback** |

## 🚀 Getting Started

**Requirements:** Java 25.

With [Node.js](https://nodejs.org) 22 or later, [`kore-bds`](packages/kore-bds) installs and starts it, in an empty folder of its own:

```bash
npx kore-bds install
npx kore-bds start
```

Or download the jar and the start script for your system from [Releases](https://github.com/KoreMC/kore/releases), put them in a folder of their own, and run the script. Each release says which client version it's for. `update.bat`, or `update.sh` elsewhere, from a release too, checks your jar against the latest release, and downloads the newer one if you want it, keeping the one it replaces as `.old`. `./update.sh --yes` doesn't ask, for cron.

To build it yourself instead, Gradle downloads a matching JDK if you don't have one:

```bash
git clone --recurse-submodules https://github.com/KoreMC/kore.git
cd kore
./gradlew run
```

The game data Kore needs comes with it, as the `data` submodule, from 1.26.70. Kore speaks protocol `2259`, for Minecraft Bedrock 1.26.70. `./gradlew jar` builds a single jar with the data inside, to run anywhere with `java -jar`.

Kore uses port `19132` for signaling (TCP) and gameplay (UDP), so open both in your firewall.

### ⚙️ Configuration

Kore writes three kinds of settings file on first run:

- **`server.properties`** holds the server's settings, named as the dedicated server names them, each one explained. Its game mode, difficulty, seed and level type are only defaults for new worlds.
- **`kore.json`** holds Kore's own server-wide settings:

  | Setting | What it's for |
  | --- | --- |
  | `shutdownMessage` | What players still on the server are told as it stops. |
  | `network.advertisedAddresses` | The addresses players reach the server at. Left empty, every address this computer has that others can reach, and its public address, found through `stunServers`. |
  | `network.stunServers` | The STUN servers asked for the server's public address when `advertisedAddresses` is empty, so players outside its network can join once its port is forwarded, TCP and UDP. Empty asks none. |
  | `network.upnp` | Whether the server asks the router to forward its port, TCP and UDP, through UPnP, so players outside its network can join without forwarding it by hand. Off unless switched on, as it opens the router's port to anyone. The router needs UPnP on, and it can't help behind an internet provider's shared address. |
  | `network.operatorDomain` | Shown to players the first time they accept the server's key. |
  | `chunkSending.perPlayer`, `chunkSending.total` | The most chunks a second each player, and all players together, are sent as their view fills in, nearest first. The chunks right around a player always go at once. `0` is no limit. |
  | `movementChecks.reach`, `movementChecks.flying`, `movementChecks.vehicles` | Whether a player is put back for moving farther in one tick than any way of moving goes, for jumping off nothing, as a fly hack does, and for steering a vehicle farther than it goes. Plugins can let a move be. |
  | `movementChecks.kickAfter` | How many times one check puts a player back within five seconds before they're kicked: `0` never kicks. |
  | `commandLimits.fill`, `commandLimits.clone` | The most blocks `/fill` and `/clone` change at once: a number, `true` for the game's own limit, or `false` for none. |
  | `koreCommands.about`, `koreCommands.reload` | Whether Kore's own commands, which the game doesn't have, are there: `false` takes one away. |
  | `logs.debug`, `logs.chat`, `logs.commands` | Whether the console shows detail, and whether chat and commands are logged at all. |

- **`worlds/<name>/config.json`** holds each world's own settings. Kore writes it the first time it sees a world, from `server.properties` and anything a plugin registered. After that the file has the last word:

  | Setting | What it's for |
  | --- | --- |
  | `gameMode` | `Survival`, `Creative`, `Adventure` or `Spectator`, for new players. |
  | `difficulty` | `Peaceful`, `Easy`, `Normal` or `Hard`. |
  | `maxPlayers` | The most players in the world at once. Left out, as many as the server takes. |
  | `seed` | The seed the world was made from. |
  | `generator` | `Flat`, `Void`, or `Default`, which Kore makes classic flat until it can generate terrain. |
  | `flatPreset` | The flat preset, by the game's name for it, like `Classic Flat` or `The Void`. |
  | `biome` | The biome, like `minecraft:cherry_grove`. Left out, the preset's. |
  | `experiments` | The game's experiments the world has on, by their level.dat names, like `gametest`. Kore plays `offhand_parity`: players use their off-hand's item and swap hands with a key. Others only reach the client. |
  | `plugins` | The plugins that run in the world, by ID. Empty, every plugin does. Each world runs its own copy of each, which sees only that world's players, blocks, chat and commands. |
  | `playersFrom` | Another world whose save keeps this world's players, so the two share each player's inventory and all. Left out, the world keeps its own. |
  | `features` | The game's systems Kore runs in the world, each `true` or `false`: `redstone`, `liquids`, `fallingBlocks`, `growth`, `machines`, `damage`, `hunger`, `food`, `combat`, `projectiles` and `mobs`. |

  The seed, generator, flat preset and biome only matter when the world is first made. Kore plays the world named by `level-name` in `server.properties`, which players join, and every world a plugin registers as the server starts. A world no longer registered stays in its folder, unplayed. Players move between worlds by a plugin's `server.transferPlayer(player, { world })`, or the console's `transfer <player> <world>`, and each world keeps its own copy of them: they arrive as they last left it, or new to it, at its spawn. The game's menus show the server's name, `server-name`, as the world's: the client keeps the name it's sent as it joins, which no move can change.

Who may play is kept as the dedicated server keeps it, so its files carry over as they are:

- **`permissions.json`** lists the operators. `permission list` shows it as the dedicated server does, `permission reload` reads it again after you edit it, and `permission set <player> operator|member` changes a player's level.
- **`allowlist.json`** lists the players let in while `allow-list=true` in `server.properties`. The console's `allowlist on`, `off`, `add <name>`, `remove <name>`, `list` and `reload` manage it. An entry added by name takes the player's XUID the first time they join, so they keep their place through a change of gamertag, and nobody else can take it by taking the name. `ignoresPlayerLimit` lets a player into a full server, even with the allowlist off, as a Realm lets its owner in past its limit. The allowlist needs `online-mode` on.

The console also has the dedicated server's other owner commands:

- **`save hold`**, **`save query`** and **`save resume`** back the world up while the server runs. `hold` saves the world and keeps its files still, `query` lists them with the size to copy of each, and `resume` lets them change again.
- **`transfer <player> <address> [port]`** sends a player, by gamertag or XUID, to another server.
- **`changesetting allow-cheats <true|false>`** and **`changesetting difficulty <difficulty>`** change those settings until the server next starts.

### 🧩 Plugins

Plugins are written in TypeScript or JavaScript, against an API shaped after Script API's `@minecraft/server`, typed by [`@kore-bds/core`](https://www.npmjs.com/package/@kore-bds/core), what administers the server by [`@kore-bds/admin`](https://www.npmjs.com/package/@kore-bds/admin), forms by [`@kore-bds/ui`](https://www.npmjs.com/package/@kore-bds/ui), and the game's identifiers by [`@kore-bds/vanilla-data`](https://www.npmjs.com/package/@kore-bds/vanilla-data), all in this repository's [`packages`](packages) folder.

`npx kore-bds plugin search` lists the plugins on npm, and `npx kore-bds plugin install <name>` installs one. Those in [KoreMC/plugins](https://github.com/KoreMC/plugins) are read by a maintainer before they're published as `@kore-plugins/<name>`; anyone can publish others, with the `kore-plugin` keyword.

Each plugin is a folder in `plugins/` with a `plugin.json`:

```json
{
	"id": "example-plugin",
	"name": "Example Plugin",
	"version": [1, 0, 0],
	"main": "src/index.ts",
	"authors": ["You"]
}
```

Kore runs `main` as it is, stripping TypeScript's types as it loads it, so there's no build step. A plugin imports `@kore-bds/core`, `@kore-bds/admin`, `@kore-bds/ui` and `@kore-bds/vanilla-data`, and its own files by relative paths, with or without their extensions, JSON included. Each plugin runs in a sandbox of its own: it can't reach Java, the server's files, the network or other plugins. A plugin that fails to load is left out, saying why, and the rest still run.

Plugins register worlds as the server starts, before it opens any of them, then reach the world once it's open: events, before and after something happens, timers, players and blocks, as in Script API:

```ts
import { Difficulty, GameMode, Generator, system, world } from '@kore-bds/core';

system.beforeEvents.startup.subscribe(({ worldRegistry }) => {
	worldRegistry.registerWorld('Bedrock level', {
		gameMode: GameMode.Survival,
		difficulty: Difficulty.Peaceful,
		generator: Generator.Flat,
	});
});

world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
	if (initialSpawn) player.sendMessage(`Welcome, ${player.name}!`);
});

world.beforeEvents.playerBreakBlock.subscribe((event) => {
	if (!event.player.isOperator()) event.cancel = true;
});

system.runInterval(() => world.sendMessage('Remember to vote!'), 20 * 60 * 10);
```

Plugins register commands at startup too, on `commandRegistry`, as Script API's custom commands are, but with subcommands that can have their own, as `/camera` does, each with its own parameters, callback and permission level, and Kore's `Message`, `Json` and `BlockLocation` parameter types besides Script API's.

So far there are the `chatSend`, `playerBreakBlock`, `playerPlaceBlock`, `playerSpawn`, `playerLoad` and `playerLeave` events, `system.run`, `runTimeout`, `runInterval`, `waitTicks` and `runJob`, the world's scoreboard, commands, players' flight component and screen display, and players' and blocks' basics, kicking, opping and tags included. [`@kore-bds/core`'s README](packages/@kore-bds/core/README.md) lists them all.

What administers the server comes from `@kore-bds/admin`, as Script API's `@minecraft/server-admin`, under one `server` object. So far that's `server.beforeEvents.asyncPlayerJoin`, which has each player wait at the door, signed in but before the resource packs, until every plugin's promise settles, and lets a plugin turn them away with a reason. With `allow-player-joining=false` in `server.properties`, only players a plugin lets in come in:

```ts
import { server } from '@kore-bds/admin';

server.beforeEvents.asyncPlayerJoin.subscribe(async (event) => {
	if (event.xuid && banned.has(event.xuid)) event.disallowJoin("You're banned.");
});
```

A world's `config.json` takes over from what was registered once it's there, and its `plugins` list stops the plugins it doesn't name. Plugins run on GraalJS, interpreted on a plain JDK, so they start in a second or two.

Kore has two commands of its own, which `koreCommands` in `kore.json` can take away:

- `/about` says the server runs on Kore, which version, and the plugins running. `/about <plugin>` shows one, by the `id` in its `plugin.json`: its name, version, authors and description. Anyone can run it.
- `/reload` reloads every plugin from `plugins/` as it is now, without touching the world: plugins added since start, and those taken away stop. `/reload <plugin>` reloads one, and `/reload all` is every one. A plugin's new copy only takes over once it's started, so one with a mistake carries on as it was, and the command says why. Operators and the console can run it. A reloaded plugin reaches the world straight away, and its startup event fires again, so its commands run its new code. Players' clients keep the commands the server started with, so `/reload` says which commands it edited, added or took out, which wait for a restart.

### 🔑 The Operator Key

On first run, Kore creates `operator.key`, which signs every SDP answer. Players are asked to trust it once, and the client remembers it.

- **Keep it safe.** Anyone holding it can sign answers as your server.
- **Don't regenerate it.** A new key prompts every returning player again.
- **Share it across servers** if you run several, so players trust them all at once.

## 🗂️ Project Layout

Packages leave out the common root, so `org.koremc.network` lives in `src/main/kotlin/network/`.

| Package | What's in it |
| --- | --- |
| [`network`](src/main/kotlin/network) | Signaling, and the WebRTC stack: ICE, DTLS and SCTP |
| [`protocol`](src/main/kotlin/protocol) | Packets and how they're written on the wire |
| [`auth`](src/main/kotlin/auth) | Login tokens and Minecraft's signing keys |
| [`registry`](src/main/kotlin/registry) | The game's items, block states, biomes, recipes and enchantments |
| [`world`](src/main/kotlin/world) | Blocks, items, redstone, pistons, mobs and everything else that happens in the world |
| [`entity`](src/main/kotlin/entity) | The game's entity files, and how mobs move, find their way and think, by the goals those files give them |
| [`storage`](src/main/kotlin/storage) | Saving and loading worlds and players as the game does |
| [`inventory`](src/main/kotlin/inventory) | Players' inventories, item stack requests, crafting and workstations |
| [`command`](src/main/kotlin/command) | Commands, selectors, operators and the console |
| [`plugin`](src/main/kotlin/plugin) | Loading plugins, running them on GraalJS, and the API they reach the server by |

[`Session.kt`](src/main/kotlin/Session.kt) takes each player from login into the game, and [`Main.kt`](src/main/kotlin/Main.kt) wires it all together.
[`packages`](packages) holds Kore's npm packages: the plugin typings and the `kore-bds` command. [`src/tools`](src/tools/kotlin) holds the tools for updating Kore to a new release of the game, kept out of the server's jar; [CONTRIBUTING.md](CONTRIBUTING.md#updating-to-a-new-release) says how to use them.

## 🗺️ Milestones

### Phase 1: Transport
- [x] NetherNet signaling: discovery and SDP offer/answer
- [x] ICE-lite, DTLS 1.2 and SCTP data channels
- [x] Message framing over reliable and unreliable channels

### Phase 2: Protocol
- [x] Batches, compression and the packet codec
- [x] Login, with online-mode authentication and the allowlist
- [x] `StartGame`, the item registry, block states and biomes
- [ ] Packet registry for the rest of the protocol

### Phase 3: World
- [x] Chunk streaming in a flat world
- [x] Player spawning and movement, taking the client's word for its position
- [x] World loading and saving (LevelDB)
- [x] Movement checks: moves farther than any way of moving goes, jumps off nothing and vehicles driven too far are put back
- [ ] Movement simulation

### Phase 4: Gameplay
- [x] Building, survival mining and tool wear
- [x] Items, inventories and the creative inventory
- [x] Containers, crafting, furnaces, brewing and workstations
- [x] Hoppers, dispensers, droppers and crafters
- [x] Lecterns, and writing and signing books
- [x] Redstone, pistons, pressure plates and lamps
- [x] Players seeing each other, chat and commands
- [x] Beacons, maps and cartography tables
- [x] Water, lava and fire
- [x] Growth, time and weather
- [x] Health, damage and respawning, and sleeping in beds
- [x] Hunger and eating
- [x] Players fighting each other
- [x] Boats and chest boats
- [x] Paintings
- [x] Armour stands
- [x] Fishing
- [x] Bells and sponges
- [x] Campfires, decorated pots, chiseled bookshelves, respawn anchors and brushing
- [x] Trial spawners and vaults, with ominous trials
- [x] Monster spawners, with spawn eggs
- [x] Lodestones and lodestone compasses
- [x] The Nether and the End, void but for a platform each, with nether and end portals between them
- [x] Minecarts: plain, chest, hopper and TNT, with powered, detector and activator rails
- [x] TNT
- [ ] Mobs: farm animals, mounts, leads, golems, pets, goats, foxes, pandas, parrots, bees and hives, allays, phantoms, guardians, ghasts, blazes, shulkers, breezes, hoglins, zoglins, striders, magma cubes, piglins, piglin brutes, zombified piglins, wither skeletons, fish, squid, frogs, turtles, axolotls, dolphins, bats, villagers with their trades and villages, wandering traders, and the overworld's first monsters so far
- [ ] The rest of the game's commands

## 🤝 Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request. It covers the code standards and the review process.

## 📚 References

- [NetherNet HTTP Signaling: Partner Onboarding Guide](https://mojang.github.io/bedrock-protocol-docs/guides/nether-net-onboarding-guide/) from Mojang
- [NetherNet](https://minecraft.wiki/w/NetherNet) and [Bedrock Edition protocol](https://minecraft.wiki/w/Bedrock_Edition_protocol) on the Minecraft Wiki
- [CloudburstMC](https://github.com/CloudburstMC) for the [NBT library](https://github.com/CloudburstMC/NBT) and the [game data](https://github.com/CloudburstMC/Data) Kore reads
- [gophertunnel](https://github.com/Sandertv/gophertunnel) and [Dragonfly](https://github.com/df-mc/dragonfly), which Kore checks its encodings against

## 📄 License

Kore is released under the [MIT License](LICENSE).

<sub>Kore is not an official Minecraft product and is not approved by or associated with Mojang Studios or Microsoft.</sub>
