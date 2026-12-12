/**
 * @packageDocumentation
 * Kore's API for administering the server, shaped after Script API's
 * `@minecraft/server-admin`, with everything under one {@link server}
 * object: who may join, and moving players to other servers and worlds.
 *
 * @example
 * ```ts
 * import { server } from '@kore-bds/admin';
 *
 * server.beforeEvents.asyncPlayerJoin.subscribe(async (event) => {
 *     if (event.name === 'Griefer123') event.disallowJoin("You're banned.");
 * });
 * ```
 */

import { Player } from '@kore-bds/core';

/**
 * A player who's no longer waiting to join: let in, turned away, or gone.
 */
export class DisconnectedError extends Error {
    private constructor();
}

/**
 * A player at the door: signed in, before the resource packs download,
 * and not yet in the world. Every subscriber hears of them at once, and
 * they wait until every subscriber's promise has settled.
 */
export class AsyncPlayerJoinBeforeEvent {
    private constructor();
    /**
     * @remarks
     * Their name, the gamertag they signed in with.
     */
    readonly name: string;
    /**
     * @remarks
     * Kore's own: their Xbox user ID, the same every time they join and
     * through a change of gamertag, so the one to keep for bans and the
     * like. It's the same as the `xuid` the {@link Player} they become
     * has. `undefined` for a player with none, which only happens with
     * `online-mode` off and no proxy passing it on.
     */
    readonly xuid?: string;
    /**
     * @remarks
     * Lets them in when `allow-player-joining` is `false` in
     * `server.properties`. They still come in only once every subscriber has
     * answered, and none turned them away. With `allow-player-joining` on,
     * they come in anyway, so it changes nothing.
     *
     * @throws {@link DisconnectedError}
     * If they're no longer waiting.
     */
    allowJoin(): void;
    /**
     * @remarks
     * Turns them away, at once, without waiting for the other subscribers,
     * showing `reason` on their disconnect screen, or the game's own "You
     * are not invited to play on this server." for none. They can try to
     * join again.
     *
     * @throws {@link DisconnectedError}
     * If they're no longer waiting.
     */
    disallowJoin(reason?: string): void;
    /**
     * @remarks
     * Whether they're still waiting: not yet let in, turned away, or gone.
     */
    isValid(): boolean;
}

/**
 * Subscribers to {@link ServerBeforeEvents.asyncPlayerJoin}.
 */
export class AsyncPlayerJoinBeforeEventSignal {
    private constructor();
    /**
     * @remarks
     * Has `callback` hear of every player at the door. The player waits until
     * the promise it returns settles: if it's rejected, or `callback` throws,
     * they're turned away, and the error is logged. Plugins that haven't
     * answered within 10 seconds have them turned away too, and the console
     * names them.
     *
     * @returns
     * `callback`, to unsubscribe with.
     */
    subscribe(callback: (event: AsyncPlayerJoinBeforeEvent) => Promise<void>): (event: AsyncPlayerJoinBeforeEvent) => Promise<void>;
    /**
     * @remarks
     * Stops `callback` hearing of players at the door.
     *
     * @returns
     * Whether it was subscribed.
     */
    unsubscribe(callback: (event: AsyncPlayerJoinBeforeEvent) => Promise<void>): boolean;
}

/**
 * Events before something happens to the server.
 */
export class ServerBeforeEvents {
    private constructor();
    /**
     * @remarks
     * A player is at the door: signed in, before the resource packs download.
     * Unlike other before events, it waits on the promise each subscriber
     * returns, so a plugin can take its time to decide, and turn them away
     * with {@link AsyncPlayerJoinBeforeEvent.disallowJoin}.
     * Only the plugins of the world players join, `level-name`'s, hear it.
     *
     * @example
     * ```ts
     * const banned = new Map([['Griefer123', 'Griefing spawn']]);
     *
     * server.beforeEvents.asyncPlayerJoin.subscribe(async (event) => {
     *     const reason = banned.get(event.name);
     *     if (reason) event.disallowJoin(`You're banned: ${reason}`);
     * });
     * ```
     */
    readonly asyncPlayerJoin: AsyncPlayerJoinBeforeEventSignal;
}

/**
 * Another server to send a player to, as Script API's
 * `TransferPlayerIpPortOptions`.
 */
export interface TransferPlayerIpPortOptions {
    /**
     * @remarks
     * The server's address: a hostname or an IP address.
     */
    hostname: string;
    /**
     * @remarks
     * The server's port, from 1 to 65535. Left out, 19132.
     */
    port?: number;
}

/**
 * Kore's own: another world the server plays, to move a player to without
 * them leaving the server.
 */
export interface TransferPlayerWorldOptions {
    /**
     * @remarks
     * The world's name: its folder in the worlds folder, as
     * `worldRegistry.registerWorld` registered it, or the server's
     * `level-name`.
     */
    world: string;
}

/**
 * The server itself, as opposed to the world it plays: who may join, and
 * moving players to other servers and worlds.
 */
export class Server {
    private constructor();
    /**
     * @remarks
     * Events before something happens to the server.
     */
    readonly beforeEvents: ServerBeforeEvents;
    /**
     * @remarks
     * Sends `player` to another server, by its hostname and port, as
     * `/transfer` does, or, as Kore's own, moves them to another world the
     * server plays, by its name.
     *
     * A world keeps its own copy of each player, unless its config.json's
     * `playersFrom` shares another world's. They're saved in the world they
     * leave, and arrive in the new one as they last left it, or new to it,
     * at its spawn. Players rejoining the server join the world
     * `level-name` names.
     *
     * @returns
     * Whether they're on their way. Not to the world they're in, or one
     * that's full, nor while they're dead or partway through another move or
     * change of dimension.
     *
     * @example
     * ```ts
     * server.transferPlayer(player, { world: 'arena' });
     * server.transferPlayer(player, { hostname: 'play.example.com', port: 19132 });
     * ```
     *
     * @throws
     * `Error` for a world the server doesn't play, or a NetherNet ID, which
     * Kore can't transfer by; `TypeError` and `RangeError` for options that
     * aren't either, and a port out of range; and `@kore-bds/core`'s
     * `InvalidEntityError` for a player who's left.
     */
    transferPlayer(player: Player, options: TransferPlayerIpPortOptions | TransferPlayerWorldOptions): boolean;
    /**
     * @remarks
     * Kore's own: the names of the worlds the server plays, the one players
     * join first.
     */
    getWorlds(): string[];
}

/**
 * The server itself, as opposed to the world it plays.
 */
export const server: Server;
