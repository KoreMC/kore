# @kore-bds/admin

Typings for Kore's server administration API, shaped after Script API's `@minecraft/server-admin`. Everything is under one `server` object.

```sh
npm install --save-dev @kore-bds/admin
```

## Who may join

`server.beforeEvents.asyncPlayerJoin` hears of each player at the door: signed in, before the resource packs download, and not yet in the world. Every subscriber hears of them at once, and they wait until every subscriber's promise has settled.

```ts
import { server } from '@kore-bds/admin';

// Kept by XUID, which stays the same when a player changes their gamertag.
const banned = new Map([['2535412345678901', 'Griefing spawn']]);

server.beforeEvents.asyncPlayerJoin.subscribe(async (event) => {
	const reason = event.xuid && banned.get(event.xuid);
	if (reason) event.disallowJoin(`You're banned: ${reason}`);
});
```

- The event has `name` and, as Kore's own, `xuid`: their Xbox user ID, the same every time they join and through a gamertag change, so the one to keep for bans. It's `undefined` only with `online-mode` off and no proxy passing it on.
- `disallowJoin(reason?)` turns them away at once, with `reason` on their disconnect screen.
- A subscriber that throws, or whose promise is rejected, turns them away, and the error is logged.
- Plugins that haven't answered within 10 seconds have them turned away, and the console names those plugins.
- A plugin reloaded or stopped while a player waits on it counts as having let them in.
- `isValid()` says whether they're still waiting. Once they're not, `allowJoin()` and `disallowJoin()` throw `DisconnectedError`.

With `allow-player-joining=false` in `server.properties`, only players a plugin calls `allowJoin()` for come in. That makes a maintenance mode:

```ts
const staff = new Set(['Steve']);

server.beforeEvents.asyncPlayerJoin.subscribe(async (event) => {
	if (staff.has(event.name)) event.allowJoin();
	else event.disallowJoin("We're down for maintenance, back soon!");
});
```

## Moving players

`server.transferPlayer(player, options)` sends a player to another server, with `{ hostname, port }`, as `/transfer` does, the port 19132 if it's left out. As Kore's own, `{ world }` moves them to another world the server plays, without them leaving.

```ts
import { server } from '@kore-bds/admin';
import { world } from '@kore-bds/core';

world.afterEvents.chatSend.subscribe(({ sender, message }) => {
	if (message === '!arena') server.transferPlayer(sender, { world: 'arena' });
	if (message === '!hub') server.transferPlayer(sender, { hostname: 'hub.example.com' });
});
```

- Kore plays every world a plugin registers with `worldRegistry.registerWorld` during startup, besides `level-name`'s, which players join. A world no longer registered stays in its folder, unplayed.
- Each world keeps its own copy of a player: they're saved in the world they leave, and arrive in the new one as they last left it, or new to it, at its spawn. A world whose `config.json` has `"playersFrom": "<world>"` keeps its players in that world's save instead, so the two share inventories; moving between them, a player arrives at the new world's spawn.
- It returns whether they're on their way: not to the world they're in, one that's full, or while they're dead or partway through another move.
- `server.getWorlds()` names the worlds the server plays, and a `Player`'s `worldName` the one they're in.
- Each world runs its own copy of the plugins it names. The world a player leaves hears `playerLeave`, and the one they go to `playerSpawn`, with `initialSpawn` true. Players at the door are heard of by the plugins of the world players join.
