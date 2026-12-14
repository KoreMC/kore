// Kore plugins on npm: those reviewed, published from KoreMC/plugins as @kore-plugins/<name>, and anyone's, published
// under their own names with the kore-plugin keyword.
import { createHash } from 'node:crypto';
import { get, getJson } from './http.js';

export const REGISTRY = 'https://registry.npmjs.org';

/** The scope reviewed plugins are published under. */
export const REVIEWED_SCOPE = '@kore-plugins/';

/** The keyword every Kore plugin on npm has, which search finds them by. */
export const KEYWORD = 'kore-plugin';

/** [spec], like `example`, `example@1.2.0` or `@someone/thing@latest`, as a package's name and the version or tag asked for. */
export function parseSpec(spec) {
	const at = spec.lastIndexOf('@');
	const [name, wanted] = at > 0 ? [spec.slice(0, at), spec.slice(at + 1)] : [spec, ''];
	if (!/^(@[a-z0-9][a-z0-9._-]*\/)?[a-z0-9][a-z0-9._-]*$/.test(name)) throw new Error(`"${spec}" isn't a plugin's name`);
	return { name, wanted: wanted || 'latest' };
}

/** The packages [name] could mean: a bare name is a reviewed plugin's first, then anyone's by that name. */
export function candidates(name) {
	return name.includes('/') ? [name] : [`${REVIEWED_SCOPE}${name}`, name];
}

/** Whether the package [name] is a reviewed plugin. */
export const isReviewed = (name) => name.startsWith(REVIEWED_SCOPE);

/** Everything npm has of the package [name], or null if it hasn't got one. */
export function packument(name) {
	return getJson(`${REGISTRY}/${name.replace('/', '%2f')}`);
}

/** Orders two versions like 1.2.0, a prerelease before its release. */
export function compareVersions(a, b) {
	const [mainA, preA] = a.split('-', 2);
	const [mainB, preB] = b.split('-', 2);
	const partsA = mainA.split('.').map(Number);
	const partsB = mainB.split('.').map(Number);
	for (let i = 0; i < 3; i++) if ((partsA[i] ?? 0) !== (partsB[i] ?? 0)) return (partsA[i] ?? 0) - (partsB[i] ?? 0);
	if (preA === preB) return 0;
	if (preA === undefined) return 1;
	if (preB === undefined) return -1;
	return preA < preB ? -1 : 1;
}

/**
 * The plugin [spec] names, as npm has it: its package's name, everything npm has of it, the version asked for, and
 * whether it's reviewed. A bare name is the reviewed plugin, or else anyone's package by that name that's a Kore
 * plugin. Null if there's no such plugin.
 */
export async function findPlugin(spec) {
	const { name, wanted } = parseSpec(spec);
	for (const candidate of candidates(name)) {
		const doc = await packument(candidate);
		if (!doc?.versions) continue;
		const version = doc['dist-tags']?.[wanted] ?? (doc.versions[wanted] ? wanted : null);
		if (version === null) throw new Error(`${candidate} has no version ${wanted}: it has ${Object.keys(doc.versions).join(', ')}`);
		const manifest = doc.versions[version];
		// A reviewed name npm holds with a placeholder is on its way, and stands in the way of anyone's by that bare name.
		if (version.endsWith('-stage')) throw new Error(`${candidate} is reserved, but has no release yet`);
		// Anyone's package is only a plugin if it says it is. One a bare name happens to match is someone's unrelated
		// package, so there's just no such plugin; one named in full is said to be no plugin.
		if (!isReviewed(candidate) && !manifest.keywords?.includes(KEYWORD)) {
			if (!name.includes('/')) continue;
			throw new Error(`${candidate} is on npm, but isn't a Kore plugin: it hasn't the ${KEYWORD} keyword`);
		}
		return { name: candidate, doc, version, manifest, reviewed: isReviewed(candidate) };
	}
	return null;
}

/** The package [name]'s tarball for [manifest], checked against the integrity npm records for it. */
export async function downloadTarball(manifest) {
	const { tarball, integrity, shasum } = manifest.dist;
	const response = await get(tarball);
	if (!response.ok) throw new Error(`couldn't download ${tarball}: ${response.status} ${response.statusText}`);
	const bytes = Buffer.from(await response.arrayBuffer());
	const sri = integrity?.split(/\s+/).find((it) => it.startsWith('sha512-'));
	if (sri) {
		if (createHash('sha512').update(bytes).digest('base64') !== sri.slice('sha512-'.length)) throw new Error(`${tarball} isn't what npm says it is: its sha512 doesn't match`);
	} else if (shasum) {
		if (createHash('sha1').update(bytes).digest('hex') !== shasum) throw new Error(`${tarball} isn't what npm says it is: its sha1 doesn't match`);
	} else {
		throw new Error(`npm has no checksum for ${tarball}, so it can't be checked`);
	}
	return bytes;
}

/** The Kore plugins on npm whose names or descriptions have [words], or every one with none: reviewed first. */
export async function search(words = '') {
	const text = encodeURIComponent(`keywords:${KEYWORD} ${words}`.trim());
	const found = [];
	for (let from = 0; ; from += 250) {
		const page = await getJson(`${REGISTRY}/-/v1/search?text=${text}&size=250&from=${from}`);
		const objects = page?.objects ?? [];
		found.push(...objects.map(({ package: pkg }) => ({ name: pkg.name, version: pkg.version, description: pkg.description ?? '', reviewed: isReviewed(pkg.name) })));
		if (objects.length < 250 || found.length >= (page.total ?? 0)) break;
	}
	return found.sort((a, b) => Number(b.reviewed) - Number(a.reviewed) || a.name.localeCompare(b.name));
}
