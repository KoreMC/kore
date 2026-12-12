// Reads the gzipped tar files npm packages come as, into their files, without a dependency: a plugin is small, so it's
// read whole. Only regular files come out, each by a path that stays inside the package; links and the like are left.
import { gunzipSync } from 'node:zlib';

const BLOCK = 512;

/** The text in [bytes], up to its first NUL. */
function text(bytes) {
	const end = bytes.indexOf(0);
	return bytes.subarray(0, end === -1 ? bytes.length : end).toString('utf8');
}

/** The number written in octal in [bytes], as tar writes sizes. */
function octal(bytes) {
	const written = text(bytes).trim();
	return written === '' ? 0 : parseInt(written, 8);
}

/** The path [path] names inside the package, without npm's package/ folder, or null for one that would leave it. */
export function safePath(path) {
	const parts = path.replaceAll('\\', '/').split('/').filter((part) => part !== '' && part !== '.');
	if (parts.length === 0 || parts.includes('..') || /^[a-zA-Z]:/.test(parts[0])) return null;
	if (parts[0] === 'package') parts.shift();
	return parts.length ? parts.join('/') : null;
}

/** The files in the gzipped tar [archive], by their paths in the package. */
export function extractTgz(archive) {
	const tar = gunzipSync(archive);
	const files = new Map();
	let longName = null;
	for (let at = 0; at + BLOCK <= tar.length; ) {
		const header = tar.subarray(at, at + BLOCK);
		if (header.every((byte) => byte === 0)) break;
		const size = octal(header.subarray(124, 136));
		const type = String.fromCharCode(header[156] || 48);
		const body = tar.subarray(at + BLOCK, at + BLOCK + size);
		at += BLOCK + Math.ceil(size / BLOCK) * BLOCK;
		// A long path comes before its file: in a pax header, or GNU's own.
		if (type === 'x') {
			const path = body.toString('utf8').split('\n').map((line) => line.match(/^\d+ path=(.*)$/)).find(Boolean);
			if (path) longName = path[1];
			continue;
		}
		if (type === 'L') {
			longName = text(body);
			continue;
		}
		if (type === 'g') continue;
		const prefix = text(header.subarray(345, 500));
		const name = longName ?? (prefix ? `${prefix}/${text(header.subarray(0, 100))}` : text(header.subarray(0, 100)));
		longName = null;
		if (type !== '0') continue;
		const path = safePath(name);
		if (path === null) throw new Error(`the package has a file outside it, ${name}`);
		files.set(path, Buffer.from(body));
	}
	return files;
}
