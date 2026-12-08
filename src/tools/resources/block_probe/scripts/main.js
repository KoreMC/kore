// Kore's block probe. Kore's blockProbe tool writes states.js, the block states to read, then runs Mojang's dedicated
// server with this pack. Each state is placed twice, high over the world's spawn, and what the game says of it is
// printed as a line of JSON, which the tool reads from the server's output:
//
// - Shut in stone, where no sky reaches, with a pocket of air above it: the colour it shows on maps, and the light it
//   gives off, as the light in its own space or one more than in the pocket, as a block that lets no light in has none
//   in its own space.
// - Open to the sky above, with a hole shut in stone below it: the hole gets what sky light the state lets through.
//
// What water does to it the game says of the state itself.
import { world, system, BlockPermutation, LiquidType } from "@minecraft/server";
import { states } from "./states.js";

const PREFIX = "[kore-probe]";
const X0 = 0, Z0 = 0;
const SHUT_IN = 200; // The layer the states shut in stone stand in
const OPEN = 240; // The layer the states open to the sky stand in
const SETTLE_TICKS = 100; // Long enough for the light to spread

const columns = Math.ceil(Math.sqrt(states.length));
const width = columns * 2 + 1;
const cell = (index) => ({ x: X0 + 1 + (index % columns) * 2, z: Z0 + 1 + Math.floor(index / columns) * 2 });

function fill(dimension, y0, y1, block) {
    // A fill command takes at most 32768 blocks, so the area goes in strips.
    for (let x = X0; x < X0 + width; x += 16) {
        dimension.runCommand(`fill ${x} ${y0} ${Z0} ${Math.min(x + 15, X0 + width - 1)} ${y1} ${Z0 + width - 1} ${block}`);
    }
}

function hex(colour) {
    // Rounded down, as the game's own colours are, which it gives as a fraction of 255.
    const byte = (value) => Math.floor(Math.max(0, Math.min(1, value)) * 255 + 0.001).toString(16).padStart(2, "0");
    return colour.alpha === 0 ? "#00000000" : "#" + byte(colour.red) + byte(colour.green) + byte(colour.blue) + byte(colour.alpha);
}

function liquidReaction(permutation) {
    if (permutation.isLiquidBlocking(LiquidType.Water)) return "BLOCKING";
    if (!permutation.canBeDestroyedByLiquidSpread(LiquidType.Water)) return "NOREACTION";
    return permutation.liquidSpreadCausesSpawn(LiquidType.Water) ? "POPPED" : "BROKEN";
}

// Whether the block is still the one placed. Stairs and walls take another shape by the stone beside them, which changes
// nothing probed.
function same(block, name) {
    return block.typeId === name;
}

function place(dimension) {
    fill(dimension, SHUT_IN - 1, SHUT_IN + 2, "stone");
    fill(dimension, OPEN - 2, OPEN - 1, "stone");
    fill(dimension, OPEN, OPEN + 1, "air");
    const permutations = states.map(([name, properties], index) => {
        try {
            const permutation = BlockPermutation.resolve(name, properties);
            const { x, z } = cell(index);
            dimension.getBlock({ x, y: SHUT_IN, z }).setPermutation(permutation);
            dimension.getBlock({ x, y: SHUT_IN + 1, z }).setPermutation(BlockPermutation.resolve("minecraft:air"));
            dimension.getBlock({ x, y: OPEN - 1, z }).setPermutation(BlockPermutation.resolve("minecraft:air"));
            dimension.getBlock({ x, y: OPEN, z }).setPermutation(permutation);
            return permutation;
        } catch (error) {
            console.warn(`${PREFIX} ${JSON.stringify({ i: index, error: String(error) })}`);
            return undefined;
        }
    });
    system.runTimeout(() => read(dimension, permutations), SETTLE_TICKS);
}

function read(dimension, permutations) {
    states.forEach(([name, properties], index) => {
        const permutation = permutations[index];
        if (!permutation) return;
        const { x, z } = cell(index);
        const shutIn = dimension.getBlock({ x, y: SHUT_IN, z });
        const open = dimension.getBlock({ x, y: OPEN, z });
        const result = { i: index };
        try {
            result.shutInStayed = same(shutIn, name);
            result.openStayed = same(open, name);
            result.mapColor = hex(shutIn.getMapColor());
            const pocket = dimension.getLightLevel({ x, y: SHUT_IN + 1, z });
            result.light = Math.max(dimension.getLightLevel({ x, y: SHUT_IN, z }), pocket > 0 ? pocket + 1 : 0);
            result.skyThrough = dimension.getSkyLightLevel({ x, y: OPEN - 1, z });
            result.liquid = liquidReaction(permutation);
            result.holdsWater = permutation.canContainLiquid(LiquidType.Water);
        } catch (error) {
            result.error = String(error);
        }
        console.warn(`${PREFIX} ${JSON.stringify(result)}`);
    });
    console.warn(`${PREFIX} done`);
}

function whenLoaded(dimension, then) {
    const corner = { x: X0 + width - 1, y: OPEN, z: Z0 + width - 1 };
    const wait = system.runInterval(() => {
        let loaded = false;
        try {
            loaded = dimension.getBlock({ x: X0, y: OPEN, z: Z0 }) !== undefined && dimension.getBlock(corner) !== undefined;
        } catch {
            loaded = false;
        }
        if (!loaded) return;
        system.clearRun(wait);
        then();
    }, 20);
}

world.afterEvents.worldLoad.subscribe(() => {
    const dimension = world.getDimension("overworld");
    console.warn(`${PREFIX} probing ${states.length} states`);
    dimension.runCommand(`tickingarea add ${X0} 0 ${Z0} ${X0 + columns * 2 + 1} 0 ${Z0 + columns * 2 + 1} kore_probe true`);
    whenLoaded(dimension, () => place(dimension));
});
