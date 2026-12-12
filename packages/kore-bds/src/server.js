// Kore itself: its releases on GitHub, the jar and start scripts in a server's folder, and Java to run it.
import { spawn, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { chmodSync, createWriteStream, existsSync, mkdirSync, readdirSync, renameSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { Readable, Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import { get, getJson } from './http.js';
import { compareVersions } from './registry.js';

const RELEASES = 'https://api.github.com/repos/KoreMC/kore/releases';

/** The Java Kore needs, at least, and the flag it runs with, as its start scripts run it. */
export const JAVA = 25;
const JAVA_ARGS = ['--sun-misc-unsafe-memory-access=allow'];
const GET_JAVA = 'https://adoptium.net/temurin/releases/?version=25';

/** Kore's jars, by the version in their names. */
const JAR = /^kore-(.+)\.jar$/;

/** The release of Kore [version] on GitHub, or the latest. */
export async function release(version) {
	const found = await getJson(version ? `${RELEASES}/tags/${version}` : `${RELEASES}/latest`, { Accept: 'application/vnd.github+json' });
	if (!found) throw new Error(version ? `there's no Kore ${version}: its releases are at https://github.com/KoreMC/kore/releases` : `Kore has no release yet`);
	return found;
}

/** The Kore jars in [server], newest first. */
export function jarsIn(server) {
	if (!existsSync(server)) return [];
	return readdirSync(server)
		.map((name) => ({ name, version: name.match(JAR)?.[1] }))
		.filter((it) => it.version)
		.sort((a, b) => compareVersions(b.version, a.version))
		.map((it) => it.name);
}

/** The major version of the Java on the path, or null if there's none. */
export function javaVersion() {
	const run = spawnSync('java', ['-version'], { encoding: 'utf8' });
	if (run.error) return null;
	const match = `${run.stderr}${run.stdout}`.match(/version "(\d+)(?:\.(\d+))?/);
	if (!match) return null;
	// Java 8 and before called themselves 1.8 and so on.
	return match[1] === '1' ? Number(match[2]) : Number(match[1]);
}

/** Why Kore can't run on the Java there is, or null if it can. */
export function javaProblem() {
	const version = javaVersion();
	if (version === null) return `Kore needs Java ${JAVA} or later, and there's no java on the path. Get it from ${GET_JAVA}`;
	if (version < JAVA) return `Kore needs Java ${JAVA} or later, and this is Java ${version}. Get a newer one from ${GET_JAVA}`;
	return null;
}

/** Downloads [asset] to [path], checked against the SHA-256 GitHub records for it, telling [progress] how far it's got. */
async function download(asset, path, progress = () => {}) {
	const response = await get(asset.browser_download_url, { Accept: 'application/octet-stream' });
	if (!response.ok || !response.body) throw new Error(`couldn't download ${asset.name}: ${response.status} ${response.statusText}`);
	const total = Number(response.headers.get('content-length')) || asset.size || 0;
	const hash = createHash('sha256');
	let done = 0;
	const counting = new Transform({
		transform(chunk, _, next) {
			hash.update(chunk);
			done += chunk.length;
			progress(done, total);
			next(null, chunk);
		},
	});
	const partial = `${path}.part`;
	try {
		await pipeline(Readable.fromWeb(response.body), counting, createWriteStream(partial));
		const expected = asset.digest?.startsWith('sha256:') ? asset.digest.slice('sha256:'.length) : null;
		if (expected && hash.digest('hex') !== expected) throw new Error(`${asset.name} isn't what GitHub says it is: its SHA-256 doesn't match`);
		renameSync(partial, path);
	} finally {
		rmSync(partial, { force: true });
	}
}

/**
 * Installs Kore [version], or the latest, in [server]: its jar and start scripts, checked against GitHub's SHA-256
 * for each. Older jars there go once the new one's in, as the start scripts run whichever is there. Returns the
 * version, and the one it replaced, if one was there.
 */
export async function installServer(server, version, progress) {
	const found = await release(version);
	const jar = found.assets.find((asset) => JAR.test(asset.name));
	if (!jar) throw new Error(`Kore ${found.tag_name}'s release has no jar`);
	mkdirSync(server, { recursive: true });
	const before = jarsIn(server);
	await download(jar, join(server, jar.name), progress);
	for (const name of ['start.bat', 'start.sh']) {
		const script = found.assets.find((asset) => asset.name === name);
		if (!script) continue;
		await download(script, join(server, name));
		if (name.endsWith('.sh')) chmodSync(join(server, name), 0o755);
	}
	for (const old of before) if (old !== jar.name) rmSync(join(server, old), { force: true });
	return { version: found.tag_name, jar: jar.name, previous: before.find((name) => name !== jar.name)?.match(JAR)[1] ?? null };
}

/** Starts the newest Kore jar in [server], in the foreground, as its start scripts do. Resolves to Kore's exit code. */
export function startServer(server) {
	const jar = jarsIn(server)[0];
	if (!jar) throw new Error(`there's no Kore jar in ${server}: kore-bds install puts one there`);
	const problem = javaProblem();
	if (problem) throw new Error(problem);
	return new Promise((resolve, reject) => {
		const child = spawn('java', [...JAVA_ARGS, '-jar', jar], { cwd: server, stdio: 'inherit' });
		// Ctrl+C reaches Kore too, which saves and stops: kore-bds waits for it, rather than leaving it half done. A stop
		// sent to kore-bds alone, as a service manager sends one, is passed on, for Kore to stop the same way.
		const wait = () => {};
		const pass = () => child.kill('SIGTERM');
		process.on('SIGINT', wait);
		process.on('SIGTERM', pass);
		child.on('error', reject);
		child.on('exit', (code, signal) => {
			process.off('SIGINT', wait);
			process.off('SIGTERM', pass);
			resolve(code ?? (signal ? 1 : 0));
		});
	});
}
