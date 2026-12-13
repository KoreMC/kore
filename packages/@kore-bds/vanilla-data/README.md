# @kore-bds/vanilla-data

The identifiers of Minecraft's biomes, blocks, items, entities, effects and more, for Kore plugins, as Mojang's `@minecraft/vanilla-data` has them. Each kind is an enum, so your editor completes them and a typo fails to compile.

```sh
npm install --save-dev @kore-bds/vanilla-data
```

```ts
import { ItemStack, system } from '@kore-bds/core';
import { MinecraftBiomeTypes, MinecraftItemTypes } from '@kore-bds/vanilla-data';

system.beforeEvents.startup.subscribe(({ worldRegistry }) => {
	worldRegistry.registerWorld('desert', { biome: MinecraftBiomeTypes.Desert });
});

new ItemStack(MinecraftItemTypes.DiamondSword);
```

| Enum | What it names |
| --- | --- |
| `MinecraftBiomeTypes` | Biomes |
| `MinecraftBlockTypes` | Blocks |
| `MinecraftCameraPresetsTypes` | Camera presets, for `/camera` |
| `MinecraftCooldownCategoryTypes` | Cooldown categories items share |
| `MinecraftDimensionTypes` | Dimensions |
| `MinecraftEffectTypes` | Effects |
| `MinecraftEnchantmentTypes` | Enchantments |
| `MinecraftEntityTypes` | Entities |
| `MinecraftFeatureTypes` | Features the world generates, for `/place feature` |
| `MinecraftItemTypes` | Items |
| `MinecraftPotionDeliveryTypes` | Ways a potion is taken: drunk, or thrown |
| `MinecraftPotionEffectTypes` | Potions, by what they do |

The names are Mojang's, so code using `@minecraft/vanilla-data` imports from here unchanged. Each identifier is its name without `minecraft:`, in PascalCase: `minecraft:music_disc_11` is `MinecraftItemTypes.MusicDisc11`.

Kore gives plugins that import it its own copy, so it works on the server as it does in your editor. Its version is the game's: 26.70.0 is Minecraft 26.70.

These are what the game has. What a server has, as it runs, is `BiomeTypes`, `BlockTypes`, `ItemTypes`, `EntityTypes` and the rest in `@kore-bds/core`.

The enums are made from the game's own vanilla data by `generate.mjs`, with the folder of a version's reference files:

```sh
node packages/@kore-bds/vanilla-data/generate.mjs 26.70
```
