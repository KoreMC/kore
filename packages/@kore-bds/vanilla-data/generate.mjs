// Makes @kore-bds/vanilla-data from the game's vanilla data, as Mojang's @minecraft/vanilla-data is made:
// its typings, index.d.ts, and the module Kore gives plugins that import it, from the vanilladata_modules
// of a version's bedrock_samples metadata.
//
//     node packages/@kore-bds/vanilla-data/generate.mjs 26.70
//
// The argument is the folder of Mojang's reference files for the game version, which has bedrock_samples in it.
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const repository = resolve(here, '../../..');
const reference = process.argv[2];
if (!reference) {
    console.error('Give the folder of the game version\'s reference files, like 26.70');
    process.exit(1);
}
const version = reference.replace(/[\\/]+$/, '').split(/[\\/]/).pop();
const modules = resolve(repository, reference, 'bedrock_samples/metadata/vanilladata_modules');

/** What each kind is, for its enum's description. */
const KINDS = {
    biome: 'The biomes',
    block: 'The blocks',
    cameraPresets: 'The camera presets, for `/camera`',
    cooldownCategory: 'The cooldown categories items share',
    dimension: 'The dimensions',
    effect: 'The effects',
    enchantment: 'The enchantments',
    entity: 'The entities',
    feature: 'The features the world generates, for `/place feature`',
    item: 'The items',
    potionEffect: 'The potions, by what they do',
    potionDelivery: 'The ways a potion is taken: drunk, or thrown',
};

/** `minecraft:music_disc_11` as an enum member: MusicDisc11. */
function memberName(id) {
    return id
        .replace(/^minecraft:/, '')
        .split(/[_.:]/)
        .filter(Boolean)
        .map((part) => part[0].toUpperCase() + part.slice(1))
        .join('');
}

const enums = readdirSync(modules)
    .filter((file) => file.endsWith('.json'))
    .map((file) => JSON.parse(readFileSync(join(modules, file), 'utf8')))
    .filter((data) => data.module_type === 'vanilla_data')
    .map((data) => {
        const kind = data.vanilla_data_type;
        if (!KINDS[kind]) throw new Error(`There's no description for ${kind}: add it to KINDS`);
        const name = `Minecraft${kind[0].toUpperCase()}${kind.slice(1)}Types`;
        const members = new Map();
        for (const { name: id } of data.data_items) {
            let member = memberName(id);
            if (/^[0-9]/.test(member)) member = `_${member}`;
            if (members.has(member)) throw new Error(`${name} has ${member} twice: ${members.get(member)} and ${id}`);
            members.set(member, id);
        }
        return { kind, name, members: [...members].sort(([a], [b]) => a.localeCompare(b, 'en')) };
    })
    .sort((a, b) => a.name.localeCompare(b.name, 'en'));

const typings = [
    `// Made by generate.mjs from Minecraft ${version}'s vanilla data: change that, not this.`,
    '',
    ...enums.flatMap(({ kind, name, members }) => [
        '/**',
        ` * ${KINDS[kind]} of Minecraft ${version}, by their identifiers, as Mojang's`,
        ` * \`${name}\`.`,
        ' */',
        `export enum ${name} {`,
        ...members.map(([member, id]) => `    ${member} = '${id}',`),
        '}',
        '',
    ]),
].join('\n');
writeFileSync(join(here, 'index.d.ts'), typings);

const runtime = [
    `// @kore-bds/vanilla-data as plugins import it, made by packages/@kore-bds/vanilla-data/generate.mjs from`,
    `// Minecraft ${version}'s vanilla data: change that, not this.`,
    '(function () {',
    '    "use strict";',
    '    return Object.freeze({',
    ...enums.map(({ name, members }) => `        ${name}: Object.freeze(${JSON.stringify(Object.fromEntries(members))}),`),
    '    });',
    '})();',
    '',
].join('\n');
writeFileSync(join(repository, 'src/main/resources/plugins/vanilla-data.js'), runtime);

for (const { name, members } of enums) console.log(`${name}: ${members.length}`);
