// kore-bds's commands: installing and starting Kore, and finding, installing and managing its plugins.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { installPlugin, listPlugins, readRecord, removePlugin, updatePlugins } from './plugins.js';
import { findPlugin, search } from './registry.js';
import { installServer, javaProblem, startServer } from './server.js';

const VERSION = JSON.parse(readFileSync(new URL('../package.json', import.meta.url), 'utf8')).version;

const tty = process.stdout.isTTY && !process.env.NO_COLOR;
const paint = (code) => (text) => (tty ? `\x1b[${code}m${text}\x1b[0m` : text);
const bold = paint(1);
const dim = paint(2);
const green = paint(32);
const yellow = paint(33);

const USAGE = `kore-bds ${VERSION}: installs and starts Kore, the Minecraft Bedrock server, and its plugins

${bold('Usage')}
  kore-bds install [version]            Installs Kore, the latest or [version], or updates it
  kore-bds start                        Starts Kore
  kore-bds plugin search [words]        Lists the plugins on npm, or those [words] match
  kore-bds plugin info <name>           Says what a plugin is, before installing it
  kore-bds plugin install <name...>     Installs plugins, or updates them to the version asked for
  kore-bds plugin update [id...]        Updates the plugins kore-bds installed to their latest versions
  kore-bds plugin list                  Lists the plugins the server has
  kore-bds plugin remove <id...>        Removes plugins kore-bds installed

${bold('Options')}
  -d, --dir <folder>   The server's folder, the one you're in if left out
  -h, --help           Shows this
  -v, --version        Shows kore-bds's version

A plugin's name is a reviewed plugin's, like ${bold('welcome')} for @kore-plugins/welcome, or an npm package's, like
${bold('@someone/thing')}. Add @<version> to pick one: ${bold('welcome@1.2.0')}.`;

/** [argv] as a command's words and the server's folder. */
function parse(argv) {
	const words = [];
	let dir = '.';
	let help = false;
	let version = false;
	for (let i = 0; i < argv.length; i++) {
		const arg = argv[i];
		if (arg === '-d' || arg === '--dir') {
			if (i + 1 >= argv.length) throw new Error(`${arg} needs a folder`);
			dir = argv[++i];
		} else if (arg.startsWith('--dir=')) dir = arg.slice('--dir='.length);
		else if (arg === '-h' || arg === '--help') help = true;
		else if (arg === '-v' || arg === '--version') version = true;
		else if (arg.startsWith('-')) throw new Error(`there's no option ${arg}: kore-bds --help lists them`);
		else words.push(arg);
	}
	return { words, dir: resolve(dir), help, version };
}

/** Shows how far a download has got, on one line, in a terminal. */
function progressBar(label) {
	let shown = -1;
	return (done, total) => {
		if (!tty || !total) return;
		const percent = Math.floor((done / total) * 100);
		if (percent === shown) return;
		shown = percent;
		process.stdout.write(`\r${label} ${percent}% of ${(total / 1024 / 1024).toFixed(1)} MB`);
		if (done >= total) process.stdout.write('\n');
	};
}

const mark = (reviewed) => (reviewed ? green('reviewed') : yellow('not reviewed'));

/** What a plugin's npm entry says, as `plugin info` shows it. */
async function info(spec, server) {
	const found = await findPlugin(spec);
	if (!found) {
		console.log(`There's no plugin called ${spec} on npm. ${dim('kore-bds plugin search lists them.')}`);
		return 1;
	}
	const { name, doc, version, manifest, reviewed } = found;
	const versions = Object.keys(doc.versions).filter((it) => !it.endsWith('-stage'));
	const published = doc.time?.[version] ? new Date(doc.time[version]).toISOString().slice(0, 10) : 'unknown';
	const author = typeof manifest.author === 'string' ? manifest.author : manifest.author?.name;
	const repository = typeof manifest.repository === 'string' ? manifest.repository : manifest.repository?.url;
	const installed = Object.entries(readRecord(server)).find(([, it]) => it.package === name);
	const rows = [
		['Version', `${version}, published ${published}${versions.length > 1 ? dim(` (${versions.length} versions)`) : ''}`],
		['Review', reviewed ? green('reviewed, from github.com/KoreMC/plugins') : yellow('not reviewed: anyone can publish a package with the kore-plugin keyword')],
		['Provenance', manifest.dist?.attestations ? 'built from its source by a public workflow' : dim('none: published from someone\'s own machine')],
		['Author', author ?? dim('not given')],
		['License', manifest.license ?? dim('not given')],
		['Source', repository?.replace(/^git\+/, '').replace(/\.git$/, '') ?? dim('not given')],
		['Installed', installed ? `${installed[1].version}, as plugins/${installed[0]}` : dim('no')],
	];
	console.log(`${bold(name)}${manifest.description ? `\n${manifest.description}` : ''}\n`);
	for (const [label, value] of rows) console.log(`  ${label.padEnd(11)} ${value}`);
	console.log(`\n${dim(`kore-bds plugin install ${reviewed ? name.split('/')[1] : name}`)}`);
	return 0;
}

async function plugin([action, ...args], server) {
	switch (action) {
		case 'search': {
			const found = await search(args.join(' '));
			if (found.length === 0) {
				console.log(args.length ? `No plugin matches ${args.join(' ')}.` : 'There are no Kore plugins on npm yet.');
				return 0;
			}
			const width = Math.max(...found.map((it) => it.name.length));
			for (const it of found) console.log(`${bold(it.name.padEnd(width))}  ${it.version.padEnd(8)}  ${mark(it.reviewed)}  ${dim(it.description)}`);
			return 0;
		}
		case 'info':
		case 'fetch':
			if (args.length !== 1) throw new Error(`kore-bds plugin ${action} takes one plugin's name`);
			return info(args[0], server);
		case 'install':
		case 'add': {
			if (args.length === 0) throw new Error('kore-bds plugin install takes the plugins to install, by name');
			for (const spec of args) {
				const done = await installPlugin(server, spec);
				const change = done.previous && done.previous !== done.version ? ` ${dim(`(was ${done.previous})`)}` : '';
				console.log(`${green('✓')} ${done.pluginName} ${done.version}${change}, from ${done.name}, as plugins/${done.id}: ${mark(done.reviewed)}`);
			}
			console.log(dim('Restart the server, or run /reload <id> in it, for Kore to load it.'));
			return 0;
		}
		case 'update':
		case 'upgrade': {
			const results = await updatePlugins(server, args);
			if (results.length === 0) console.log('kore-bds hasn\'t installed any plugins here.');
			for (const it of results) console.log(it.was === it.now ? `${it.id} ${it.now} ${dim('is up to date')}` : `${green('✓')} ${it.id} ${it.was} → ${it.now}`);
			if (results.some((it) => it.was !== it.now)) console.log(dim('Restart the server, or run /reload in it, for Kore to load them.'));
			return 0;
		}
		case 'list':
		case 'ls': {
			const found = listPlugins(server);
			if (found.length === 0) {
				console.log(`There are no plugins in ${server}.`);
				return 0;
			}
			const width = Math.max(...found.map((it) => it.id.length));
			for (const it of found) {
				const source = it.source ? `${it.source.package}  ${mark(it.source.reviewed)}` : dim('put there by hand');
				console.log(`${bold(it.id.padEnd(width))}  ${it.version.padEnd(8)}  ${source}`);
			}
			return 0;
		}
		case 'remove':
		case 'uninstall':
		case 'rm': {
			if (args.length === 0) throw new Error('kore-bds plugin remove takes the plugins to remove, by ID');
			for (const id of args) console.log(`${green('✓')} Removed ${id}, from ${removePlugin(server, id)}`);
			console.log(dim('Restart the server, or run /reload in it, for Kore to stop it.'));
			return 0;
		}
		default:
			throw new Error(action ? `there's no plugin command ${action}: kore-bds --help lists them` : 'kore-bds plugin needs a command: kore-bds --help lists them');
	}
}

/** Runs kore-bds with [argv], resolving to its exit code. */
export async function main(argv) {
	const { words, dir, help, version } = parse(argv);
	if (version) {
		console.log(VERSION);
		return 0;
	}
	const [command, ...rest] = words;
	if (help || !command || command === 'help') {
		console.log(USAGE);
		return 0;
	}
	switch (command) {
		case 'install':
		case 'update': {
			if (rest.length > 1) throw new Error('kore-bds install takes one version at most');
			const done = await installServer(dir, rest[0], progressBar('Downloading Kore'));
			const change = done.previous && done.previous !== done.version ? ` ${dim(`(was ${done.previous})`)}` : '';
			console.log(`${green('✓')} Kore ${done.version}${change} is in ${dir}`);
			const problem = javaProblem();
			if (problem) console.log(yellow(problem));
			console.log(dim(`Start it with: kore-bds start${dir === resolve('.') ? '' : ` --dir "${dir}"`}`));
			return 0;
		}
		case 'start':
		case 'run':
			if (rest.length) throw new Error('kore-bds start takes nothing but --dir');
			return startServer(dir);
		case 'plugin':
		case 'plugins':
			return plugin(rest, dir);
		default:
			throw new Error(`there's no command ${command}: kore-bds --help lists them`);
	}
}
