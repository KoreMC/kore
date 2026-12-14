# kore-bds

Installs and starts [Kore](https://github.com/KoreMC/kore), the Minecraft Bedrock server, and finds and installs its plugins. It needs [Node.js](https://nodejs.org) 22 or later, and nothing else from npm.

```sh
npx kore-bds install           # Kore's latest release, in the folder you're in
npx kore-bds start             # runs it
npx kore-bds plugin install example
```

Or install it once, to type `kore-bds` anywhere:

```sh
npm install --global kore-bds
```

## Kore

| Command | What it does |
| --- | --- |
| `kore-bds install [version]` | Downloads Kore's latest release, or `[version]`, and its start scripts, each checked against the SHA-256 GitHub has for it. Run again, it updates Kore, and the old jar goes. |
| `kore-bds start` | Runs the newest Kore jar in the folder, in the foreground, as the start scripts do. Ctrl+C, or typing `stop`, saves and stops it. |

Kore needs Java 25 or later. `install` says if it isn't there, and `start` won't run without it. Get it from [Adoptium](https://adoptium.net/temurin/releases/?version=25).

## Plugins

| Command | What it does |
| --- | --- |
| `kore-bds plugin search [words]` | Lists the Kore plugins on npm, or those `[words]` match, reviewed ones first. |
| `kore-bds plugin info <name>` | Says what a plugin is before you install it: its version, whether it's reviewed, where its source is, and whether it was built from that source by a public workflow. `fetch` does the same. |
| `kore-bds plugin install <name...>` | Installs plugins into `plugins/`, or changes one to the version asked for. |
| `kore-bds plugin update [id...]` | Updates the plugins `kore-bds` installed to their latest versions. |
| `kore-bds plugin list` | Lists the server's plugins, and where each came from. |
| `kore-bds plugin remove <id...>` | Removes plugins `kore-bds` installed. |

A plugin's name is either:

- a **reviewed** plugin's, like `example`, which means [`@kore-plugins/example`](https://github.com/KoreMC/plugins): read by a maintainer before it's published from [KoreMC/plugins](https://github.com/KoreMC/plugins), or
- any npm package's, like `@someone/thing`, with the `kore-plugin` keyword. Anyone can publish those, and `kore-bds` says they aren't reviewed.

Add `@<version>` to pick a version: `example@1.2.0`. Each download is checked against the checksum npm has for it, and a plugin is only put in place once it's checked to be one Kore can run, so a failed install leaves the server as it was. Then restart the server, or run `/reload <id>` in it.

`kore-bds` keeps what it installed in `plugins/.kore-bds.json`. It never touches a plugin it didn't install.

Every command takes `--dir <folder>` for a server somewhere other than the folder you're in.
