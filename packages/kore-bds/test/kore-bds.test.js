import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, test } from 'node:test';
import { gzipSync } from 'node:zlib';
import { useFetch } from '../src/http.js';
import { installPlugin, listPlugins, readRecord, removePlugin, updatePlugins } from '../src/plugins.js';
import { candidates, compareVersions, findPlugin, parseSpec, search } from '../src/registry.js';
import { jarsIn } from '../src/server.js';
import { extractTgz, safePath } from '../src/tar.js';

/** A gzipped tar of [files], by path, as npm packs a package, with a long path written as a pax header. */
function tgz(files, folder = 'package') {
	const blocks = [];
	const header = (name, size, type) => {
		const block = Buffer.alloc(512);
		block.write(name.slice(0, 100), 0);
		block.write('0000644\0', 100);
		block.write(`${size.toString(8).padStart(11, '0')}\0`, 124);
		block.write(type, 156);
		block.write('ustar\0', 257);
		block.write('        ', 148);
		let sum = 0;
		for (const byte of block) sum += byte;
		block.write(`${sum.toString(8).padStart(6, '0')}\0 `, 148);
		return block;
	};
	const pad = (data) => Buffer.concat([data, Buffer.alloc((512 - (data.length % 512)) % 512)]);
	for (const [path, content] of Object.entries(files)) {
		const name = folder ? `${folder}/${path}` : path;
		const data = Buffer.from(content);
		if (name.length > 100) {
			const record = `path=${name}\n`;
			let line = `${record.length + 3} ${record}`;
			line = `${record.length + String(line.length).length + 1} ${record}`;
			blocks.push(header('PaxHeader', line.length, 'x'), pad(Buffer.from(line)));
		}
		blocks.push(header(name, data.length, '0'), pad(data));
	}
	return gzipSync(Buffer.concat([...blocks, Buffer.alloc(1024)]));
}

const integrity = (bytes) => `sha512-${createHash('sha512').update(bytes).digest('base64')}`;

/** A fake npm: packages by name, each a list of versions with their files and package.json. */
function fakeNpm(packages) {
	const tarballs = new Map();
	const docs = {};
	for (const [name, versions] of Object.entries(packages)) {
		const doc = { name, 'dist-tags': {}, versions: {}, time: {} };
		for (const { version, files = {}, manifest = {}, tag = 'latest', badIntegrity } of versions) {
			const bytes = tgz(files);
			const url = `https://registry.example/${name}/-/${version}.tgz`;
			tarballs.set(url, bytes);
			doc.versions[version] = { name, version, ...manifest, dist: { tarball: url, integrity: badIntegrity ? integrity(Buffer.from('other')) : integrity(bytes) } };
			doc['dist-tags'][tag] = version;
			doc.time[version] = '2026-12-12T00:00:00.000Z';
		}
		docs[name] = doc;
	}
	useFetch(async (url) => {
		const respond = (status, body) => new Response(body, { status });
		if (tarballs.has(url)) return respond(200, tarballs.get(url));
		if (url.includes('/-/v1/search')) {
			const text = decodeURIComponent(new URL(url).searchParams.get('text'));
			const words = text.replace('keywords:kore-plugin', '').trim();
			const objects = Object.values(docs)
				.map((doc) => doc.versions[doc['dist-tags'].latest])
				.filter((it) => it.keywords?.includes('kore-plugin') || it.name.startsWith('@kore-plugins/'))
				.filter((it) => !words || `${it.name} ${it.description}`.includes(words))
				.map((pkg) => ({ package: pkg }));
			return respond(200, JSON.stringify({ objects, total: objects.length }));
		}
		const name = decodeURIComponent(url.replace('https://registry.npmjs.org/', ''));
		return docs[name] ? respond(200, JSON.stringify(docs[name])) : respond(404, '{}');
	});
}

/** A plugin's files at [version], with the ID [id]. */
const pluginFiles = (id, version, extra = {}) => ({
	'plugin.json': JSON.stringify({ id, name: id[0].toUpperCase() + id.slice(1), version, main: 'src/index.ts', authors: ['someone'] }),
	'src/index.ts': `// ${id} ${version}`,
	...extra,
});

let server;
beforeEach(() => {
	server = mkdtempSync(join(tmpdir(), 'kore-bds-'));
});
afterEach(() => {
	rmSync(server, { recursive: true, force: true });
});

test('a tarball comes out as its files, without npm\'s package folder, long paths too', () => {
	const long = `src/${'deep/'.repeat(25)}file.ts`;
	const files = extractTgz(tgz({ 'plugin.json': '{}', [long]: 'x' }));
	assert.deepEqual([...files.keys()], ['plugin.json', long]);
	assert.equal(files.get(long).toString(), 'x');
});

test('a path that would leave the package is refused', () => {
	assert.equal(safePath('package/../../evil'), null);
	assert.equal(safePath('C:/evil'), null);
	assert.equal(safePath('package/src/./a.ts'), 'src/a.ts');
	assert.throws(() => extractTgz(tgz({ '../evil.js': 'x' })), /outside it/);
});

test('names and versions read as npm\'s, a bare name meaning a reviewed plugin first', () => {
	assert.deepEqual(parseSpec('welcome'), { name: 'welcome', wanted: 'latest' });
	assert.deepEqual(parseSpec('@someone/thing@1.2.0'), { name: '@someone/thing', wanted: '1.2.0' });
	assert.deepEqual(candidates('welcome'), ['@kore-plugins/welcome', 'welcome']);
	assert.deepEqual(candidates('@someone/thing'), ['@someone/thing']);
	assert.throws(() => parseSpec('Not A Name'), /isn't a plugin's name/);
	assert.ok(compareVersions('1.10.0', '1.9.0') > 0);
	assert.ok(compareVersions('1.0.0', '1.0.0-beta') > 0);
	assert.equal(compareVersions('2.0.0', '2.0.0'), 0);
});

test('a reviewed plugin installs by its bare name, and is recorded, listed and removed', async () => {
	fakeNpm({ '@kore-plugins/welcome': [{ version: '1.0.0', files: pluginFiles('welcome', '1.0.0') }] });

	const done = await installPlugin(server, 'welcome');

	assert.equal(done.name, '@kore-plugins/welcome');
	assert.equal(done.reviewed, true);
	assert.equal(readFileSync(join(server, 'plugins/welcome/src/index.ts'), 'utf8'), '// welcome 1.0.0');
	assert.deepEqual(readRecord(server), { welcome: { package: '@kore-plugins/welcome', version: '1.0.0', reviewed: true } });
	mkdirSync(join(server, 'plugins/mine'));
	writeFileSync(join(server, 'plugins/mine/plugin.json'), JSON.stringify({ id: 'mine', version: [2, 1, 0] }));
	assert.deepEqual(listPlugins(server).map((it) => [it.id, it.version, it.source?.package ?? null]), [['mine', '2.1.0', null], ['welcome', '1.0.0', '@kore-plugins/welcome']]);

	assert.throws(() => removePlugin(server, 'mine'), /didn't install mine/);
	assert.equal(removePlugin(server, 'welcome'), '@kore-plugins/welcome');
	assert.equal(existsSync(join(server, 'plugins/welcome')), false);
	assert.deepEqual(readRecord(server), {});
});

test('anyone\'s plugin installs by its package\'s name, if it has the keyword, and isn\'t reviewed', async () => {
	fakeNpm({
		'@someone/thing': [{ version: '0.2.0', files: pluginFiles('thing', '0.2.0'), manifest: { keywords: ['kore-plugin'] } }],
		lodash: [{ version: '4.0.0', files: { 'index.js': '' } }],
		'@someone/lib': [{ version: '1.0.0', files: { 'index.js': '' } }],
	});

	const done = await installPlugin(server, '@someone/thing');

	assert.equal(done.reviewed, false);
	assert.ok(existsSync(join(server, 'plugins/thing/plugin.json')));
	// A bare name that only matches someone's unrelated package is no plugin; a package named in full is said not to be one.
	await assert.rejects(installPlugin(server, 'lodash'), /there's no plugin called lodash/);
	await assert.rejects(installPlugin(server, '@someone/lib'), /isn't a Kore plugin/);
	await assert.rejects(installPlugin(server, 'nothing-here'), /there's no plugin called nothing-here/);
});

test('a package Kore can\'t run, or whose download doesn\'t match npm\'s checksum, changes nothing', async () => {
	fakeNpm({
		'@kore-plugins/deps': [{ version: '1.0.0', files: pluginFiles('deps', '1.0.0'), manifest: { dependencies: { lodash: '*' } } }],
		'@kore-plugins/nomain': [{ version: '1.0.0', files: { 'plugin.json': JSON.stringify({ id: 'nomain', main: 'src/index.ts' }) } }],
		'@kore-plugins/tampered': [{ version: '1.0.0', files: pluginFiles('tampered', '1.0.0'), badIntegrity: true }],
		'@kore-plugins/reserved': [{ version: '0.0.0-stage' }],
	});

	await assert.rejects(installPlugin(server, 'deps'), /has dependencies/);
	await assert.rejects(installPlugin(server, 'nomain'), /hasn't its main/);
	await assert.rejects(installPlugin(server, 'tampered'), /sha512 doesn't match/);
	await assert.rejects(installPlugin(server, 'reserved'), /reserved, but has no release yet/);
	assert.deepEqual(listPlugins(server), []);
});

test('a plugin put there by hand, or by another package, isn\'t overwritten', async () => {
	fakeNpm({
		'@kore-plugins/welcome': [{ version: '1.0.0', files: pluginFiles('welcome', '1.0.0') }],
		'@someone/welcome': [{ version: '1.0.0', files: pluginFiles('welcome', '1.0.0'), manifest: { keywords: ['kore-plugin'] } }],
	});
	mkdirSync(join(server, 'plugins/welcome'), { recursive: true });
	writeFileSync(join(server, 'plugins/welcome/plugin.json'), '{"id":"welcome"}');

	await assert.rejects(installPlugin(server, 'welcome'), /kore-bds didn't install it/);
	rmSync(join(server, 'plugins/welcome'), { recursive: true });
	await installPlugin(server, 'welcome');
	await assert.rejects(installPlugin(server, '@someone/welcome'), /is @kore-plugins\/welcome's/);
});

test('update takes installed plugins to their latest versions, and install to the version asked for', async () => {
	fakeNpm({
		'@kore-plugins/welcome': [
			{ version: '1.0.0', files: pluginFiles('welcome', '1.0.0'), tag: 'old' },
			{ version: '1.1.0', files: pluginFiles('welcome', '1.1.0') },
		],
	});
	await installPlugin(server, 'welcome@1.0.0');

	assert.deepEqual(await updatePlugins(server), [{ id: 'welcome', name: '@kore-plugins/welcome', was: '1.0.0', now: '1.1.0' }]);
	assert.equal(readFileSync(join(server, 'plugins/welcome/src/index.ts'), 'utf8'), '// welcome 1.1.0');
	assert.deepEqual(await updatePlugins(server), [{ id: 'welcome', name: '@kore-plugins/welcome', was: '1.1.0', now: '1.1.0' }]);
	assert.equal((await installPlugin(server, 'welcome@old')).previous, '1.1.0');
	await assert.rejects(installPlugin(server, 'welcome@9.9.9'), /has no version 9.9.9/);
});

test('search lists Kore plugins, reviewed ones first, and info finds one', async () => {
	fakeNpm({
		'@someone/thing': [{ version: '0.2.0', manifest: { keywords: ['kore-plugin'], description: 'A thing' } }],
		'@kore-plugins/welcome': [{ version: '1.0.0', manifest: { keywords: ['kore-plugin'], description: 'Greets players' } }],
		lodash: [{ version: '4.0.0' }],
	});

	assert.deepEqual((await search()).map((it) => [it.name, it.reviewed]), [['@kore-plugins/welcome', true], ['@someone/thing', false]]);
	assert.deepEqual((await search('Greets')).map((it) => it.name), ['@kore-plugins/welcome']);
	assert.equal((await findPlugin('welcome')).manifest.description, 'Greets players');
});

test('the newest Kore jar is found by its version, a snapshot before its release', () => {
	for (const name of ['kore-0.2.0.jar', 'kore-0.10.0.jar', 'kore-0.10.0-SNAPSHOT.jar', 'other.jar']) writeFileSync(join(server, name), '');
	assert.deepEqual(jarsIn(server), ['kore-0.10.0.jar', 'kore-0.10.0-SNAPSHOT.jar', 'kore-0.2.0.jar']);
});
