// A server's plugins: each a folder in plugins/ with a plugin.json, as Kore loads them. Those kore-bds installed are
// recorded in plugins/.kore-bds.json, by ID, with the package and version they came from, for list, update and remove.
import { existsSync, mkdirSync, readdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { compareVersions, downloadTarball, findPlugin } from './registry.js';
import { extractTgz } from './tar.js';

/** What a plugin's ID can be, as Kore's plugin.json takes it. */
const ID = /^[a-z0-9][a-z0-9_.-]*$/;

/** The file in plugins/ that records what kore-bds installed. Kore only loads folders, so it's let be. */
const RECORD = '.kore-bds.json';

export const pluginsDir = (server) => join(server, 'plugins');

/** What kore-bds installed in [server], by plugin ID. */
export function readRecord(server) {
	const path = join(pluginsDir(server), RECORD);
	if (!existsSync(path)) return {};
	try {
		return JSON.parse(readFileSync(path, 'utf8')).plugins ?? {};
	} catch {
		throw new Error(`${path} isn't JSON kore-bds can read: fix it, or delete it to forget what it installed`);
	}
}

function writeRecord(server, plugins) {
	const sorted = Object.fromEntries(Object.entries(plugins).sort(([a], [b]) => a.localeCompare(b)));
	writeFileSync(join(pluginsDir(server), RECORD), `${JSON.stringify({ plugins: sorted }, null, '\t')}\n`);
}

/** A plugin.json's version, as Kore reads it: text, or numbers like [1, 0, 0]. */
const versionOf = (manifest) => (Array.isArray(manifest.version) ? manifest.version.join('.') : String(manifest.version ?? '0.0.0'));

/**
 * Installs the plugin [spec] names in [server]'s plugins/, replacing the copy there, if there is one: its package is
 * downloaded from npm, checked against npm's checksum, and checked to be a plugin Kore can run, before anything there
 * changes. Returns what was installed, and the version it replaced.
 */
export async function installPlugin(server, spec) {
	const found = await findPlugin(spec);
	if (!found) throw new Error(`there's no plugin called ${spec} on npm: kore-bds plugin search lists them`);
	const { name, version, manifest, reviewed } = found;
	for (const field of ['dependencies', 'optionalDependencies', 'peerDependencies']) {
		if (manifest[field] && Object.keys(manifest[field]).length) {
			throw new Error(`${name} has ${field}, which Kore can't give a plugin: a plugin has @kore-bds/core, @kore-bds/admin, @kore-bds/ui, @kore-bds/vanilla-data and its own files`);
		}
	}
	const files = extractTgz(await downloadTarball(manifest));
	if (!files.has('plugin.json')) throw new Error(`${name} ${version} has no plugin.json, so it isn't a Kore plugin`);
	let plugin;
	try {
		plugin = JSON.parse(files.get('plugin.json').toString('utf8'));
	} catch {
		throw new Error(`${name} ${version}'s plugin.json isn't JSON`);
	}
	const id = plugin.id;
	if (typeof id !== 'string' || !ID.test(id) || id === 'all') throw new Error(`${name} ${version}'s plugin.json has no id Kore takes`);
	if (typeof plugin.main !== 'string' || !files.has(plugin.main.replace(/^\.\//, ''))) throw new Error(`${name} ${version} hasn't its main, ${plugin.main}`);

	const dir = pluginsDir(server);
	mkdirSync(dir, { recursive: true });
	const record = readRecord(server);
	const target = join(dir, id);
	const owner = record[id]?.package;
	if (existsSync(target) && owner !== name) {
		throw new Error(owner
			? `plugins/${id} is ${owner}'s: kore-bds plugin remove ${id} first, to swap it for ${name}`
			: `plugins/${id} is there already, and kore-bds didn't install it: move it out of the way first`);
	}
	const previous = existsSync(target) ? readPluginVersion(target) : null;
	// Written beside it first, then swapped in, so a failure leaves the plugin there as it was.
	const staging = join(dir, `.${id}.installing`);
	rmSync(staging, { recursive: true, force: true });
	for (const [path, bytes] of files) {
		const file = join(staging, path);
		mkdirSync(dirname(file), { recursive: true });
		writeFileSync(file, bytes);
	}
	rmSync(target, { recursive: true, force: true });
	renameSync(staging, target);
	record[id] = { package: name, version, reviewed };
	writeRecord(server, record);
	return { id, name, version, reviewed, previous, pluginName: plugin.name ?? id };
}

function readPluginVersion(folder) {
	try {
		return versionOf(JSON.parse(readFileSync(join(folder, 'plugin.json'), 'utf8')));
	} catch {
		return null;
	}
}

/** Every plugin in [server]'s plugins/, as Kore would find them, with the package each came from, if kore-bds installed it. */
export function listPlugins(server) {
	const dir = pluginsDir(server);
	if (!existsSync(dir)) return [];
	const record = readRecord(server);
	return readdirSync(dir, { withFileTypes: true })
		.filter((entry) => entry.isDirectory() && !entry.name.startsWith('.') && existsSync(join(dir, entry.name, 'plugin.json')))
		.map((entry) => {
			let manifest = {};
			try {
				manifest = JSON.parse(readFileSync(join(dir, entry.name, 'plugin.json'), 'utf8'));
			} catch {
				// Kore says what's wrong with it as it starts.
			}
			const id = manifest.id ?? entry.name;
			return { folder: entry.name, id, name: manifest.name ?? id, version: versionOf(manifest), source: record[id] ?? null };
		})
		.sort((a, b) => a.id.localeCompare(b.id));
}

/** Removes the plugin [id], which kore-bds installed, from [server]. */
export function removePlugin(server, id) {
	const record = readRecord(server);
	const target = join(pluginsDir(server), id);
	if (!record[id]) {
		throw new Error(existsSync(target) ? `kore-bds didn't install ${id}, so it leaves it be: delete plugins/${id} yourself` : `there's no plugin ${id} in plugins/`);
	}
	const { package: name } = record[id];
	rmSync(target, { recursive: true, force: true });
	delete record[id];
	writeRecord(server, record);
	return name;
}

/**
 * Updates the plugins kore-bds installed in [server], or only those in [ids], to their packages' latest versions.
 * Returns, for each, what it was and what it is now: the same for one up to date.
 */
export async function updatePlugins(server, ids = []) {
	const record = readRecord(server);
	const wanted = ids.length ? ids : Object.keys(record);
	for (const id of wanted) if (!record[id]) throw new Error(`kore-bds didn't install ${id}, so it can't update it`);
	const results = [];
	for (const id of wanted) {
		const { package: name, version: was } = record[id];
		const found = await findPlugin(name);
		if (!found) throw new Error(`${name} is no longer on npm`);
		if (compareVersions(found.version, was) <= 0) {
			results.push({ id, name, was, now: was });
			continue;
		}
		const installed = await installPlugin(server, `${name}@${found.version}`);
		results.push({ id, name, was, now: installed.version });
	}
	return results;
}
