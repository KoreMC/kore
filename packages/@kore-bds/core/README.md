# @kore-bds/core

Typings for Kore's plugin API. It's shaped after Script API's `@minecraft/server`, so code written for one reads the same in the other: the same classes, events and enums, by the same names and values.

Kore provides the module to plugins as they run, the way the game provides `@minecraft/server`. This package only types it.

```sh
npm install --save-dev @kore-bds/core
```

## Writing a plugin

A plugin is a folder in the server's `plugins/` folder, with a `plugin.json`:

```json
{
	"id": "example-plugin",
	"name": "Example Plugin",
	"description": "An example plugin for Kore servers",
	"version": [1, 0, 0],
	"main": "src/index.ts",
	"authors": ["You"]
}
```

Kore runs `main` as it is, stripping TypeScript's types as it loads it, so there's no build step. A plugin imports `@kore-bds/core`, and its own files by relative paths, with or without their extensions. What it logs with `console` shows in the server's console under its name. Each plugin runs in a sandbox of its own, with no reach into Java, the server's files, the network or the other plugins.

A `tsconfig.json` for editors to check a plugin against:

```json
{
	"compilerOptions": {
		"target": "ES2022",
		"module": "ES2022",
		"moduleResolution": "bundler",
		"lib": ["ES2022"],
		"types": [],
		"strict": true,
		"noEmit": true
	},
	"include": ["src"]
}
```

## Registering worlds

Plugins register the worlds the server has as it starts, before it opens any of them, the way custom dimensions are registered in Script API:

```ts
import { Difficulty, Experiment, GameMode, Generator, system } from '@kore-bds/core';

system.beforeEvents.startup.subscribe(({ worldRegistry }) => {
	worldRegistry.registerWorld('Bedrock level', {
		gameMode: GameMode.Survival,
		maxPlayers: 10,
		difficulty: Difficulty.Peaceful,
		generator: Generator.Flat,
		experiments: [Experiment.GameTest],
	});

	worldRegistry.registerWorld('Lobby', {
		gameMode: GameMode.Adventure,
		generator: Generator.Void,
		biome: 'minecraft:cherry_grove',
		plugins: ['lobby-tools'],
		features: { mobs: false, hunger: false },
	});
});
```

Each world keeps its own settings in `config.json` in its folder. Kore writes that file the first time it sees the world, starting from what the plugin registered, and the file has the last word after that. Anything the file is missing is filled in from the registration again. A world's seed, generator, flat preset and biome only matter when the world is first made.

`plugins` limits which plugins run in that world, by the IDs in their `plugin.json`. Left out or empty, every plugin runs.

Kore plays every world registered, besides the one named by `level-name` in `server.properties`, which players join. `@kore-bds/admin`'s `server.transferPlayer(player, { world })` moves players between them. Each world runs its own copy of the plugins its `config.json` names, which sees only that world: the world a player leaves hears `playerLeave`, and the one they go to `playerSpawn`. A world no longer registered stays in its folder, unplayed, until it's registered again.

## Events

`world.beforeEvents` fire before something happens, and setting `cancel` stops it. `world.afterEvents` fire once it has:

```ts
import { world } from '@kore-bds/core';

world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
	if (initialSpawn) player.sendMessage(`Welcome, ${player.name}!`);
});

world.beforeEvents.chatSend.subscribe((event) => {
	if (event.message.includes('badword')) event.cancel = true;
});

world.beforeEvents.playerBreakBlock.subscribe((event) => {
	if (event.block.typeId === 'minecraft:diamond_block' && !event.player.isOperator()) event.cancel = true;
});
```

| Event | Before | After |
| --- | --- | --- |
| `chatSend` | `sender`, `message`, `cancel` | `sender`, `message` |
| `playerBreakBlock` | `player`, `block`, `cancel` | `player`, `block`, `brokenBlockPermutation` |
| `playerPlaceBlock` | `player`, `block`, `permutationToPlace`, `cancel` | `player`, `block` |
| `playerLeave` | `player` | `playerId`, `playerName` |
| `playerSpawn` | | `player`, `initialSpawn` |
| `playerLoad` | | `player` |
| `playerGameModeChange` | `player`, `fromGameMode`, `toGameMode`, `cancel` | `player`, `fromGameMode`, `toGameMode` |
| `playerInteractWithBlock` | `player`, `block`, `blockFace`, `faceLocation`, `itemStack`, `isFirstEvent`, `cancel` | `player`, `block`, `blockFace`, `faceLocation`, `beforeItemStack`, `itemStack`, `isFirstEvent` |
| `itemUse` | `source`, `itemStack`, `cancel` | `source`, `itemStack` |
| `playerHotbarSelectedSlotChange` | | `player`, `previousSlotSelected`, `newSlotSelected`, `itemStack` |
| `entityHurt` | `hurtEntity`, `damage`, `damageSource`, `cancel` | `hurtEntity`, `damage`, `damageSource` |
| `entityHeal` | `healedEntity`, `healing`, `healSource`, `cancel` | `healedEntity`, `healing`, `healSource` |
| `entityHealthChanged` | | `entity`, `oldValue`, `newValue` |
| `effectAdd` | `entity`, `effectType`, `duration`, `cancel` | `entity`, `effect` |
| `entityItemPickup` | | `entity`, `items` |
| `entityStartSneaking`, `entityStopSneaking` | | `entity` |
| `playerJoin` | | `playerId`, `playerName` |
| `playerStartBreakingBlock` | | `player`, `block`, `blockPermutation`, `face`, `heldItemStack` |
| `playerDimensionChange` | `player`, `fromDimension`, `fromLocation`, `toDimension`, `toLocation`, `source`, `cancel` | `player`, `fromDimension`, `fromLocation`, `toDimension`, `toLocation`, `source` |
| `entityDie` | | `deadEntity`, `damageSource` |
| `buttonPush` | | `source`, `block`, `dimension` |
| `leverAction` | | `player`, `block`, `dimension`, `isPowered` |
| `weatherChange` | `previousWeather`, `newWeather`, `duration`, `cancel` | `dimension`, `previousWeather`, `newWeather` |
| `playerViolation` | `player`, `check`, `detail`, `kicks`, `cancel` | |

`playerLoad` comes last as a player joins, after `playerSpawn`, once their loading screen has closed: the moment for what they should see or feel, like a welcome or flight.

`playerDimensionChange`'s before event is Kore's own, as Script API has only the after event: cancelling it keeps a player from going through a portal, though a respawn in another dimension can't be stopped.

Some before events can change what happens, not just stop it: `entityHurt`'s `damage`, `entityHeal`'s `healing`, `effectAdd`'s `duration`, and `weatherChange`'s `newWeather` and `duration`. A value they can't take is left as it was, and the server's log says so.

The entity events (`entityHurt`, `entityHeal`, `effectAdd` and the rest) are for players only, so far: a `damageSource` names its `cause`, and the player who did it as `damagingEntity`. Items come as an `ItemStack`, a copy of what the player held, with its `typeId`, `amount` and `nameTag`.

```ts
import { world, EntityDamageCause } from '@kore-bds/core';

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
	if (event.block.typeId === 'minecraft:chest' && !event.player.hasTag('trusted')) event.cancel = true;
});

world.beforeEvents.entityHurt.subscribe((event) => {
	if (event.damageSource.cause === EntityDamageCause.fall) event.damage /= 2;
});

world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => {
	damageSource.damagingEntity?.sendMessage(`You took down ${deadEntity.name}!`);
});
```

`playerViolation` is Kore's own. It fires when one of Kore's movement checks, which `movementChecks` in `kore.json` turns on and off, catches a player about to be put back: `reach` for moving farther in one tick than anything goes, `flying` for jumping off nothing, as a fly hack does, and `vehicle` for steering a boat or a horse too far. `kicks` says whether this time kicks them. Cancelling it lets what they did be, for a plugin that moves players itself:

```ts
import { world } from '@kore-bds/core';

world.beforeEvents.playerViolation.subscribe((event) => {
	if (event.player.hasTag('launched')) event.cancel = true;
});
```

With several plugins, each sees a before event cancelled by one before it, and can set `cancel` back to `false`.

## The world, players and blocks

Once the server has started, `world` reaches its players and blocks. At startup, before the world opens, it throws, so reach it from events and timers.

- `world.getAllPlayers()`, `world.sendMessage(message)`, `world.getDimension('overworld')`, `'nether'` or `'the_end'`.
- A `Player` has `name`, `id`, `xuid` (Kore's own: their Xbox user ID, which stays the same through a gamertag change), `worldName` (Kore's own: the world they're in), `location`, `isValid`, `getRotation()`, `getGameMode()`, `setGameMode(mode)`, `isOperator()`, `setOperator(operator)`, `addTag(tag)`, `removeTag(tag)`, `hasTag(tag)`, `getTags()`, `kick(reason)`, `sendMessage(message)`, `runCommand(command)` and `teleport(location, { rotation })`. Once they've left, only `id`, `name` and `xuid` still read; the rest throws `InvalidEntityError`.
- A `Dimension` has `getBlock(location)`, `getPlayers()` and `runCommand(command)`, which runs as the server. A player's `dimension`, and a block's, is the one they're in.
- A `Block` has `location`, `typeId`, `isAir`, `permutation`, `setType(type)` and `setPermutation(permutation)`. It reads what's there as you ask, so it's always what's there now.

What a player sees over the world is `player.onScreenDisplay`, as in Script API: titles, subtitles, the action bar and the HUD.

```ts
import { HudElement, HudVisibility } from '@kore-bds/core';

player.onScreenDisplay.setTitle('Chapter 1', { fadeInDuration: 2, stayDuration: 100, fadeOutDuration: 4, subtitle: 'Trouble in Block Town' });
player.onScreenDisplay.setActionBar('§aYou found a secret!');
player.onScreenDisplay.setHudVisibility(HudVisibility.Hide, [HudElement.Hunger]);
```

Kore adds `clearTitle()` and `resetTitle()`, as `/title clear` and `/title reset` do, and the client's other spots for text, which Script API leaves out: `setPopup(text)`, `setJukeboxPopup(text)` and `setTip(text)` over the hotbar, and `setToast(title, message)` at the top of the screen. Those four take plain text, with `§` codes, as the client can't show rawtext there.

A sidebar for one player is Kore's own too: a title over as many as 15 lines, which only they see. Changing the sidebar it gives back changes it on their screen, sending only the lines that changed:

```ts
const sidebar = player.onScreenDisplay.setSidebar({
	title: '§6Mistvale',
	lines: ['§7Coins: §e120', '§7Rank: §aVIP', '', '§7play.mistvale.net'],
});
sidebar.setLine(0, '§7Coins: §e125');
sidebar.lines; // A frozen copy of the lines
player.onScreenDisplay.removeSidebar();
```

The client shows a number after each line, which only a resource pack can hide.

Boss bars are Kore's own, and stack: each has an ID you give it, and its progress runs from 0 to 100. The client draws the first 6; any after wait, and move up as bars above them go. Changing a bar you get back changes it on their screen:

```ts
import { BossBarColor } from '@kore-bds/core';

const screen = player.onScreenDisplay;
const raid = screen.setBossBar('raid', { title: '§cThe Raid', color: BossBarColor.Red });
screen.setBossBar('xp', { title: '§eDouble XP', progress: 75 }); // Stacks under the raid's
raid.progress = 40;
raid.title = '§cThe Raid: wave 2';
screen.getBossBar('raid'); // The same bar, or undefined for none
screen.getBossBars(); // Every bar, in the order they were first shown
screen.removeBossBar('xp');
```

A player's components come from `getComponent`, as in Script API: `health`, `inventory` and `equippable`, and Kore's own `absorption` and `flight`, which Script API has nothing like for players.

```ts
import { EntityComponentTypes, EquipmentSlot, ItemStack } from '@kore-bds/core';

const flight = player.getComponent(EntityComponentTypes.Flight);
flight.allowFlight = true; // Until their game mode changes; resetAllowFlight() hands it back sooner.
flight.setFlySpeed({ horizontal: 0.1 }); // The game's own is 0.05 across, and 1 up and down.
flight.resetFlySpeed();

const health = player.getComponent(EntityComponentTypes.Health);
health.setMaxValue(40); // Kore's own: two rows of hearts, saved with them, through deaths too.
health.resetToMaxValue(); // Health is in half hearts; setting it to 0 kills them, but not in creative.
player.getComponent(EntityComponentTypes.Absorption).setCurrentValue(8); // Four golden hearts.

const sword = new ItemStack('diamond_sword');
sword.nameTag = '§bFrostbite';
sword.setLore(['§7Forged in the north']);
sword.setDynamicProperty('kills', 0);
const left = player.getComponent(EntityComponentTypes.Inventory).container.addItem(sword); // What didn't fit, if anything
player.getComponent(EntityComponentTypes.Equippable).setEquipment(EquipmentSlot.Head, new ItemStack('iron_helmet'));
```

A player's inventory `container` has Script API's `getItem`, `setItem`, `addItem`, `getSlot`, `find`, `contains`, `moveItem`, `swapItems`, `transferItem` and the rest; the client sees what changes at once. Items come out as copies, and keep what Kore doesn't show plugins, like enchantments and wear, when they go back. An `ItemStack`'s amount is cut down to the most a stack of it holds, as in Script API, so a stack of 40 ender pearls is 16. Lore is plain text, at most 100 lines of 255 characters.

`setMaxValue` and `resetMaxValue` on health are Kore's own: they set how many hearts a player can have without Health Boost, from 1 to 1024 half hearts. Bedrock's heart bar shows no more than four rows, 40 hearts: health past that is still theirs, but they can't see it, so a hurt seems to do nothing until they're down to 40. Absorption is Kore's own too, from 0 to 1024; an Absorption effect ending takes it all away.

Dynamic properties keep what a plugin needs between restarts, as in Script API, on the world, a player or an item: true or false, a number, text or a `Vector3`. Each plugin's are its own; it never sees another's.

```ts
world.setDynamicProperty('visits', ((world.getDynamicProperty('visits') as number | undefined) ?? 0) + 1); // Saved with the world
player.setDynamicProperty('home', player.location); // Saved with the player, in the world they're in
player.getDynamicProperty('home'); // { x, y, z }, or undefined
```

An item's go wherever it's put, and save with it; clients are never sent them.

What the server has of each kind comes from Script API's registries: `BiomeTypes`, `BlockTypes`, `ItemTypes`, `EntityTypes`, `EffectTypes`, `EnchantmentTypes` and `DimensionTypes`, each with `get(identifier)`, with or without `minecraft:`, and `getAll()`. A biome has its tags, and an enchantment its highest level. Kore's entities are the mobs `/summon` makes, and players. The game's identifiers, for your editor to complete, are [`@kore-bds/vanilla-data`](https://www.npmjs.com/package/@kore-bds/vanilla-data)'s:

```ts
import { BiomeTypes, ItemTypes } from '@kore-bds/core';
import { MinecraftBiomeTypes } from '@kore-bds/vanilla-data';

ItemTypes.get(typed) ?? player.sendMessage(`There's no item called ${typed}`);
BiomeTypes.get(MinecraftBiomeTypes.Desert)?.hasTags(['desert', 'overworld']); // true
```

Messages are text, or rawtext as `/tellraw` writes it: `{ rawtext: [{ text: 'Hi ' }, { translate: 'item.diamond.name' }] }`.

## Timers

`system` runs code later, by the server's ticks, 20 a second:

```ts
import { system, world } from '@kore-bds/core';

system.run(() => world.sendMessage('next tick'));
system.runTimeout(() => world.sendMessage('five seconds on'), 100);
const announcing = system.runInterval(() => world.sendMessage('every minute'), 1200);
system.clearRun(announcing);
```

`system.waitTicks(ticks)` gives a promise that resolves that many ticks on, at least one, to wait in an `async` function:

```ts
world.afterEvents.playerSpawn.subscribe(async ({ player }) => {
	await system.waitTicks(40);
	player.sendMessage('Two seconds after you spawned');
});
```

`system.runJob(generator)` runs a generator a slice of each tick, up to each `yield`, so long work doesn't hold the server up, until it's done or `system.clearJob(id)` stops it.

`system.currentTick` counts the ticks since the world opened.

## The scoreboard

`world.scoreboard` is Script API's, saved with the world as BDS saves it: objectives, scores held by players or fake players (a name as a string), and what's shown in the sidebar and under players' names, to everyone:

```ts
import { world, DisplaySlotId, ObjectiveSortOrder } from '@kore-bds/core';

const kills = world.scoreboard.getObjective('kills') ?? world.scoreboard.addObjective('kills', '§cKills');
kills.addScore(player, 1);
kills.setScore('Herobrine', 10);
world.scoreboard.setObjectiveAtDisplaySlot(DisplaySlotId.Sidebar, { objective: kills, sortOrder: ObjectiveSortOrder.Descending });
player.scoreboardIdentity; // Who they are on it, which lasts between sessions
```

There's no `DisplaySlotId.List`, as Mojang's new pause screen no longer shows scores. A player shown a sidebar of their own, with `onScreenDisplay.setSidebar`, sees that in place of the world's.

## Virtual containers

`world.virtualContainerManager.create({ size, title })` makes a virtual container, as Script API's: from 1 to 54 slots that are nowhere in the world. A plugin fills them as it would any `Container`, and `open(player)` shows them in a chest's screen, where players move items in and out:

```ts
import { ItemStack, system, world } from '@kore-bds/core';

function named(typeId: string, name: string) {
	const item = new ItemStack(typeId);
	item.nameTag = name;
	return item;
}

const menu = world.virtualContainerManager.create({ size: 27, title: 'Warps' });
menu.setItem(11, named('minecraft:grass_block', 'Spawn'));
menu.setItem(15, named('minecraft:diamond_sword', 'Arena'));

// Kore's own before event keeps the items where they are, and the click still says which.
world.beforeEvents.virtualContainerItemChange.subscribe((event) => {
	event.cancel = true;
	if (event.slot === 15) system.run(() => sendToArena(event.player));
}, { containers: [menu] });

menu.open(player);
```

`open` throws a `VirtualContainerOpenError` when it can't, with a `reason`, like `ContainerScreenOpen` for a player with a chest or their inventory open. `close(player)` closes it, or with no player, for everyone looking in. `getViewers()` says who is.

Only the plugin that made a container hears of it. `world.afterEvents.virtualContainerItemChange` says what a player moved, with the slot and what was there before and after. `world.afterEvents.virtualContainerClose` says when they stop looking, why, and what's left in it. Each takes `{ containers }` to hear of only some. A virtual container lasts until its plugin stops or reloads, which closes it for everyone; what's in it isn't saved.

## Commands

Plugins register commands as the server starts, on the startup event's `commandRegistry`, as Script API's custom commands are, but with subcommands, which can have subcommands of their own, as `/camera` does:

```ts
import { CommandParamType, CommandPermissionLevel, CommandStatus, system } from '@kore-bds/core';

system.beforeEvents.startup.subscribe(({ commandRegistry }) => {
	commandRegistry.registerEnum('kore:preset', ['free', 'first_person']);

	// /kore:heal, and /heal, while nothing else has that name.
	commandRegistry.registerCommand(
		{
			name: 'kore:heal',
			description: 'Heals players',
			permissionLevel: CommandPermissionLevel.GameDirectors,
			mandatoryParameters: [{ name: 'players', type: CommandParamType.PlayerSelector }],
			optionalParameters: [{ name: 'reason', type: CommandParamType.Message }],
		},
		(origin, players, reason) => ({ status: CommandStatus.Success, message: `Healed ${players.length}` }),
	);

	// /cam <players> clear, /cam <players> set <preset>, and /cam <players> set <preset> pos <position>.
	commandRegistry.registerCommand({
		name: 'kore:cam',
		description: "Moves players' cameras",
		permissionLevel: CommandPermissionLevel.GameDirectors,
		mandatoryParameters: [{ name: 'players', type: CommandParamType.PlayerSelector }],
		subcommands: [
			{ name: 'clear', callback: (origin, players) => {} },
			{
				name: 'set',
				mandatoryParameters: [{ name: 'preset', type: CommandParamType.Enum, enumName: 'kore:preset' }],
				callback: (origin, players, preset) => {},
				subcommands: [
					{
						name: 'pos',
						mandatoryParameters: [{ name: 'position', type: CommandParamType.Location }],
						callback: (origin, players, preset, position) => {},
					},
				],
			},
		],
	});
});
```

- A command's name has a namespace, like `kore:heal`. It goes by its name without it too, unless the game, Kore or another plugin has that name.
- The command itself and each subcommand can have `mandatoryParameters`, `optionalParameters`, `subcommands` and a callback: the command's is `registerCommand`'s second argument, and a subcommand's is its `callback`. A callback gets the values of every parameter on the way to it, in order.
- A subcommand has its parent's `permissionLevel` and `cheatsRequired` unless it says, so `/warp list` can be everyone's while `/warp set` is operators'. Players don't see what they can't run.
- A command is a cheat unless `cheatsRequired: false`, as in Script API.
- A callback returns `{ status, message }`, which whoever ran the command sees, or nothing, for success. One that throws fails, saying the error's message.
- Unlike Script API, a callback can change the world straight away.

Parameters take Script API's types, `Boolean`, `Integer`, `Float`, `String`, `EntitySelector`, `PlayerSelector`, `Location`, `BlockType`, `ItemType`, `Enum` and `EntityType`, and Kore's own:

| Type | Takes | Gives |
| --- | --- | --- |
| `Message` | The rest of the line, as `/say` does | `string` |
| `Json` | JSON, the rest of the line, like `/tellraw`'s rawtext | The JSON, parsed |
| `BlockLocation` | A block, by three whole coordinates, as `/setblock` does | `Vector3` |

What can't be registered throws a `CommandError`, whose `reason` says why.

## Reloading

`/reload` reloads every plugin from its files, and `/reload <plugin>` one, by the `id` in its `plugin.json`, while the server runs. A reloaded plugin starts afresh: its subscriptions and timers are its new copy's, and `system.currentTick` carries on from the server's. It reaches the world straight away. If the new copy fails as it starts, the old one carries on.

`system.beforeEvents.startup` fires again for the new copy, so its commands run its new code. Players' clients have the commands the server started with, though, so a command the reload edited, added or took out waits for a restart, and `/reload` says which. The worlds the new copy registers are let be, as they're set until a restart too.
