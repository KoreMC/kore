# Changelog

Each release, newest first, with the client version it's for. What's done since the last release waits under Unreleased.

## Unreleased

- Packets are compressed with libdeflate, nearly three times faster than before
- Chunks cost the server half as much to send
- Mobs look for targets on vanilla's timing, and a world full of them costs the server a fraction of what it did
- An explosion no longer freezes a busy server for seconds
- Servers with 100 to 200 players spread out tick faster
- The server finds its own public address through STUN, so players outside its network can join once its port is forwarded (`network.stunServers` in kore.json)
- The server can ask the router to forward its port through UPnP, so players outside its network can join without forwarding it by hand (`network.upnp` in kore.json)
- Chunks around a player arrive at once and the rest follow at a set rate, so many players joining together no longer freeze the server (`chunkSending` in kore.json)
- Movement checks: a player who moves farther than they can, jumps off nothing or drives a vehicle too far is put back, and kicked if it keeps happening
- `world.beforeEvents.playerViolation` (`@kore-bds/core` 1.4.0): plugins hear when a movement check catches a player, and can let it be
- Firework rockets boost an elytra glide and are used up, from either hand
- Gliding into a wall hurts, and so does diving into the ground
- Elytras wear while gliding
- Llamas spit at wolves and at whoever hurts them
- Bottles o' enchanting can be thrown, and dispensers fire them and fire charges
- Fireballs, shulker bullets, wither skulls and the breeze's wind charge, ready for the mobs that shoot them
- Ghasts, blazes, shulkers and breezes
- Ghasts and endermen spawn in the Nether, and endermen in the End, in place of the overworld's monsters
- Hoglins, zoglins, striders and magma cubes
- The Nether spawns by its biome: magma cubes, hoglins in the crimson forest, and striders on lava
- Fire immune mobs no longer burn in fire or lava
- Hoglins and zoglins are hit by their own wider, taller hit boxes
- Saddling a strider no longer gets the player on it in the same click
- Monsters can't be summoned or hatched from eggs on peaceful, and peaceful takes away those already there
- Hoglins leave players be on peaceful
- Piglins, piglin brutes, zombified piglins and wither skeletons
- Piglins admire gold, barter it, go after players wearing none, load their crossbows before shooting, and dance after a hunt
- Piglins and zombified piglins spawn in the Nether
- Mobs holding spears charge with them: piglins, zombified piglins, zombies and husks
- Players charge with spears: held up, they hurt and push by how fast they close on mobs, and players with PvP on
- Piglins turn on players who break gold, gold ore or chests near them
- The log ends a stop with saving the world, then the server stopped
- The console log shows the values it names in the game's amethyst and words to type in yellow
- A player who dies burning no longer burns on as a small flame
- `npx kore-bds` runs again: its command was left out of the package since 1.0.1

## 0.3.0

The third release, for Minecraft Bedrock **1.26.70** (protocol 2259). Kore is still early: play it with friends, not on a public server yet.

### What's new

- Several worlds on one server: each world registered at startup is playable, keeps its own player data and runs its own
  plugins, and players move between them
- Villagers and trading: jobs, beds, work, breeding, curing zombie villagers, and wandering traders
- Plugins do much more: many more events, which they can change or stop, players' health, inventory and armour, dynamic
  properties, the Nether and the End, transfers, forms from `@kore-bds/ui`, and virtual containers
- `kore-bds` installs and starts Kore and finds and installs plugins, and `update.bat` and `update.sh` update Kore
- The allowlist, `/execute`, `/tag`, and more of the dedicated server's commands

### Not yet

- Movement checks: the server takes the client's word for where a player is
- Terrain: worlds are flat, and the Nether and the End are a platform each in the void

### Everything in this release

- Plugins hear of more events: game mode changes, block clicks, item use, hotbar slots, hurts and deaths, buttons, levers and weather
- Plugins can change or stop hurts, healing, effects and weather, stop trips through portals, and hear of joins, sneaking, pickups, health, breaking and dimension changes
- Plugins reach blocks in the Nether and the End
- A spawn point set in the Nether or the End respawns players there, not at the same spot in the overworld
- Plugins reach players' health, max hearts, absorption, inventory and armour, and keep dynamic properties on the world, players and items
- Plugins show players forms, from @kore-bds/ui: buttons, a yes or no, or fields to fill in
- Plugins show players virtual containers: chest screens of items that are nowhere in the world
- update.bat and update.sh check a server's Kore against the latest release and download the newer one
- @kore-bds/vanilla-data has the game's identifiers, and plugins look up what the server has with BiomeTypes, BlockTypes, ItemTypes and the rest
- kore-bds installs and starts Kore, and finds and installs plugins
- The plugin typings, @kore-bds/core and @kore-bds/admin, are in the repository
- Every world registered at startup is playable, and players move between them by transfer or a plugin
- Each world keeps its own player data, unless it shares another's
- Plugins can transfer players to another server or world
- Each world runs its own plugins
- The game's menus show the server's name rather than a world's
- Pufferfish poison players who touch them
- Wolves, polar bears, pandas and dolphins call nearby friends when attacked
- Zombies stomp on turtle eggs
- Axolotls give Regeneration to the player who finishes off what they were fighting
- Mobs ignore the effects they're immune to
- Villagers, and trading with them
- Villagers claim beds and job sites, take up jobs, work, sleep and have babies
- Villagers open doors, farm, share food, hide when a bell rings, shelter from rain, play, explore and show what they'd trade
- Mobs that keep what they pick up in their inventory no longer lose it
- Zombie villagers can be cured with a golden apple, and cured villagers give discounts
- Wandering traders visit villages with their llamas
- Ocelot kittens come with wild ocelots
- Boss bars stay on screen when a player changes dimension
- Plugins get a player's XUID as `player.xuid`, and the join event no longer has `persistentId`
- The allowlist, kept in `allowlist.json` as the dedicated server keeps it
- The dedicated server's `save`, `transfer`, `changesetting` and `permission` commands
- `/execute`, its old form included, and `/tag`, with `tag=` in selectors
- Every kind of entity has tags, and entities can hold scores
- Plugins can give players tags and read them

## 0.2.0

The second release, for Minecraft Bedrock **1.26.70** (protocol 2259). Kore is still early: play it with friends, not on a public server yet.

### What's new

- Mobs, running from the game's own entity files as BDS runs them: farm animals, horses, donkeys, mules, llamas and camels, fish,
  squid, frogs, turtles, axolotls, dolphins, bees, parrots, foxes, pandas, goats, bats, allays, golems and more, moving, finding
  their way and thinking as the game's own do
- Monsters: zombies, skeletons, spiders, creepers, endermen, witches, slimes and the drowned, and their kin, which spawn in the
  dark, and guardians and phantoms
- Taming wolves, cats, parrots and horses, breeding, riding, leads and llama caravans
- Combat: players fight each other and mobs, with weapons, critical hits, knockback, shields, totems and Thorns, bows, crossbows,
  tridents, the mace, snowballs, eggs, ender pearls, splash potions, wind charges and firework rockets
- The Nether and the End, a platform each in the void, with nether and end portals between them, and respawn anchors
- Minecarts and rails, boats and chest boats, TNT, fishing, armour stands and paintings
- Trial spawners and vaults with ominous trials, and monster spawners
- Beds and sleeping, bells, sponges, campfires, decorated pots, chiseled bookshelves, brushing, target blocks and lodestones
- Plugins in TypeScript or JavaScript, shaped after the Script API, with events, commands, scoreboards, screen displays and
  administration
- A `config.json` for each world, Kore's own commands, `/scoreboard`, and the Off-hand Parity experiment
- Players show the skins they join in

### Not yet

- Movement checks: the server takes the client's word for where a player is
- Villagers and trading
- Terrain: worlds are flat, and the Nether and the End are a platform each in the void

### Everything in this release

- Kore reads the game's own entity files, as behaviour packs write theirs, for the mobs to come: each entity's components, the
  component groups its events add and remove, its events, with their filters, randomize, sequence and first-valid nodes, triggers
  and properties, its upgrades, and the Molang they're written in, as Basalt runs them. What an entity's components make it is read
  from them too: its health, size, physics, families, loot, experience, interactions, breeding, growing up, riding, leads, despawning,
  transformations and goals, and the sensors and timers that fire its events, a baby growing up, a chicken's eggs, the damage
  sensor lightning turns a pig with, with the filter tests the farm animals ask answered
- Mobs move as the game's own do, ported from Basalt: they fall, walk, slide on ice, sink slowly in water and
  climb out onto its bank, step up slabs and jump onto blocks, at the speeds, step heights, friction and drag their files give
  them. They turn to where they walk, turn their heads to what they look at with their bodies coming round after, and find their way
  with the game's own pathfinder: round walls, over a step, out of water they'd rather avoid and off blocks that hurt, giving up a
  path they're stuck on. Walkers and climbers have theirs now; swimmers, fliers and hoverers come with their mobs
- Mobs think as the game's own do: their behaviour components are goals, which the game's goal selector starts, stops
  and runs by priority and the controls each needs, ported from Basalt. The farm animals' goals are there: they keep afloat in
  water, panic and run from whoever hurt them, come together and breed when in love, follow a player holding their food, strolling
  about, preferring grass, while babies keep near a grown one, look at players near them and about, and sheep eat grass, leaving
  dirt. Riding goals come with riding
- Horses, from their entity file: each draws its own health, speed and jump strength. Riding a wild one tries to tame it every
  three seconds, by its temper, which feeding it lowers: it throws its rider and rears up, or is tamed. A tame horse takes a saddle
  and armour by hand, through its window, which a rider opens with their inventory key and anyone crouching beside it does, and
  shears take them off. Its armour shows, and a saddled one is its rider's client's to drive, jumps and all. Horses keep what they
  drew and carry when saved, and drop it when they die
- Donkeys, mules and llamas tame like horses. A tame one given a chest carries one: 15 slots for a donkey or mule, and 3 for each
  point of a llama's strength. A llama wears any carpet. The chest and what's in it drop when it dies
- Camels: a saddled one seats two, and the rider in front steers it with their keys. A jump let go makes it dash, the further the
  longer the jump was held, then it cools down. Now and then a camel sits down and looks about
- Horses, donkeys, mules, llamas and camels breed, the first four only once tame. A horse and a donkey have a mule. A foal's health,
  speed and jump land about its parents' middle, its coat and markings are one of theirs or now and then a new one, and a young
  llama takes a parent's strength, sometimes a point more. What it took is kept when saved
- A baby fed grows by what its file says that food is worth: a hay bale grows a foal far more than wheat
- Zombies and husks. They go for the nearest player in survival or adventure within 25 blocks whom they can see, and anyone
  who hurts them, chase them and hit them: harder on hard, softer on easy, not at all on peaceful. A husk's hit makes them
  hungry. Players in creative are left be. Grown zombies catch fire in bright daylight under the open sky
- Skeletons and strays. They appear holding a bow, as their gear table gives them, and now and then armour. They close in to
  about 11 blocks, raise their bow and shoot arrows at the player they target, truer the harder the world. A stray's arrows slow.
  Burning in daylight, they run for shade; a helmet keeps the sun off any undead. Mobs show and keep what they hold and wear
- Mobs swing their arms as they hit, and a mob that dies goes up in a puff of smoke
- Spiders and cave spiders. In the dark they hunt players, leaping at them and climbing walls; in daylight they leave them
  be unless hurt, and calm down after a while. A cave spider's bite poisons, the longer the harder the world
- Creepers. Near a player they can see, they hiss and swell, and blow up a second and a half later unless the player gets
  away. Explosions, as the game's: blocks break by how much they hold back a blast, unless mobGriefing is off, some of them
  dropping, and players and mobs near are hurt by how near and open to it they are, and thrown. Lightning charges a creeper,
  doubling its blast
- Monsters appear by themselves in the dark, unless the world's peaceful or doMobSpawning is off: zombies, skeletons,
  spiders and creepers, in packs, 24 to 44 blocks from a player, on solid ground no block lights and the sky, less night, leaves
  dim, until fifteen are near. A desert's zombies are mostly husks, and a snowy place's skeletons strays. They go when nobody's
  near, at once past 128 blocks, and are saved as able to. Mobs that players spawn, breed or tame stay
- Mobs' gear counts: a weapon in a zombie's hand hits as much harder as it would for a player, and armour softens hits,
  arrows and blasts on a mob as on a player. A mob now and then drops what it came with when it dies, and always what it picked
  up. Zombies, husks, skeletons and strays pick up a better weapon or piece of armour lying beside them, letting go of what they had,
  unless mobGriefing is off; an archer keeps its bow
- The drowned. They appear under water two or more deep in the dark, hunt players, swimming straight for them through
  the water, and walk out after them. Now and then one carries a trident, which it throws from a distance and stabs with up
  close; a drowned's trident gives nothing back. A zombie kept under water for 30 seconds shakes and turns into one 15 seconds
  later, keeping what it holds and wears
- Mobs' timers now run, as their files' `minecraft:timer` says, and a transformation waits out its delay
- Leads. Used on a mob whose file lets it be led, a lead ties it to the player, who sees it run between them; used again,
  it comes off and drops. A led mob walks after its holder past 4 blocks, is pulled past 6, and the lead breaks, dropping, past
  10, or when its holder dies. One whose holder leaves waits for them, across restarts too. Clicking a fence ties the player's led mobs to it, with a knot, which is saved: hitting the
  knot or breaking the fence lets them go, and using the knot takes them back. A lead drops when its mob dies
- Llama caravans: a llama joins a led llama, or the last of a caravan, within 9 blocks, following it, up to ten
- Bogged, parched, zombie villagers, silverfish and endermites, from their files: the bogged's arrows poison, and the
  parched's weaken
- Witches. They throw splash potions at players, picking one for them: slowness at a distance, poison while they're healthy, harming
  otherwise, and weakness now and then up close. They drink potions themselves, held up as they do: water breathing under water,
  fire resistance when burning, healing when hurt, and swiftness to close in. Mobs take potion effects now, drunk or splashed, a
  player's too: healing heals and harming hurts, the other way about for the undead, and speed, slowness, regeneration, poison and
  fire resistance work on them
- Slimes. They hop, waiting between hops, faster when after a player, turn about on their own, and hurt players they touch, as
  big as they are. They squish as they hop and splat as they land, every size hops a block and a quarter high as on BDS, and
  their hops never hurt them. A big one that dies splits into two to four of half its size. They appear deep in slime chunks, in any light,
  a quarter as often in a flat world
- Endermen. Looked in the eyes, they come for whoever looked, unless they wear a carved pumpkin. They teleport about at random, out
  of bright sunlight, towards a player far off, away from a hurt, as water and rain hurt them, and away from arrows, which miss
  them. Angry, they open their mouths, and stay angry while they keep hitting, calming 25 seconds after their last
  hit, as BDS does. A block they carry shows in their hands. Now
  and then they pick up a block near them, dirt, sand, flowers and the like, carry it, and put it down somewhere, unless
  mobGriefing is off; one that dies drops what it carried
- Silverfish hide in stone, cobblestone and bricks nearby, turning them infested, unless mobGriefing is off. One that's hurt
  calls those hiding within ten blocks out of their blocks, and mining an infested block without Silk Touch lets one out
- Mobs show what they're doing as BDS does: walking, swimming, climbing walls, breathing, being tempted, with their air shown
- Mobs ride mobs: a baby zombie jockey looks for a chicken and gets on, and the mount walks after its rider's target. A mob that
  comes with riders, as a camel husk with its husk and parched, has them on it from the start
- Snow golems, from their files: they leave snow where they walk in a cool enough biome, and throw snowballs at monsters, which
  hurt blazes. A carved pumpkin or jack o'lantern set on two snow blocks makes one
- Iron golems: they go for monsters near them, closing in, and their blows throw what they hit up in the air. A pumpkin set on a T
  of four iron blocks, with nothing in the corners, makes one. Mobs fight mobs now: monsters go for golems too
- Polar bears: one that's hurt rears up and comes down on whoever hurt it
- Armadillos, camel husks, zombie horses, skeleton horses and trader llamas, from their files. A skeleton trap horse springs when a
  player comes within ten blocks, with lightning, into four skeleton horses tamed to them, each ridden by a skeleton in an iron
  helmet off peaceful
- Mobs whose files give their attack damage as a range, as an iron golem's, hit by it, where before they did no harm
- Mobs' properties reach players as BDS sends them: every entity whose file keeps properties in step with the client is
  named to it as players join, and a mob's values go out as they change, so an armadillo shows rolled up or not, where before
  the client couldn't read them. Properties an event sets now land the tick after, as the game's do, where before they never did
- Mobs' `entity_sensor` runs, as Basalt's: an armadillo rolls up when an undead mob comes near, or a player who's sprinting,
  riding or hurt it, and unrolls once they're gone. Filters ask whether a mob is panicking, and whether the other last hurt it
- A mob's health shows as it's hurt or heals, as BDS sends it, so an iron golem cracks as it's hurt
- A snowball or egg that hits a mob flinches it, as if hurt, as well as shoving it, taking nothing, as on BDS
- Swimmers and fliers find their way, as Basalt's pathfinder has them: the swim and fly searches, the generic navigation's
  swim through water, which shows the swimming flag, and the swim move control
- Cod, salmon, pufferfish and tropical fish, which wander, idle and swim about the water, flop about on land, and gather
  into flocks that steer together. A tropical fish shows its second colour
- Squid and glow squid, which swim about the water, dive and drift out of it, flee who hurt them and squirt ink
- Tadpoles, which swim about, panic and follow slime balls, and grow into frogs
- Bats, which flutter about the air by `float_wander`
- Frogs, which swim with the amphibious move control, get out of the water, croak now and then, leap from block to block, and
  catch small slimes with their tongue, leaving a slimeball. A pregnant one lays frogspawn on the water, which hatches two to six
  tadpoles
- Turtles, which make for the water and back to land, and have a home where they first came into the world. Two in love make a
  pregnancy, not a baby: the pregnant one heads home, digs, and lays one to four eggs on sand, which crack before dawn and hatch
  baby turtles whose home is there. Eggs a player puts down hatch too
- Axolotls, which swim, idle and dry out on land, and play dead when hurt in water, regenerating as they lie still
- Dolphins, which swim with their own move control, breach, swim beside swimming and boating players, and swim up to the surface
  when short of air
- Mobs breathe, as Basalt's do: under water, or out of it for what breathes water, a mob's air runs down and it's hurt as it
  drowns or suffocates. `drying_out_timer` and `damage_over_time` run, and the `in_water_or_rain` filter test is answered
- A mob's damage sensor now weighs its falls, as a frog's takes 5 off, and filters testing another mob see that mob itself, not
  only its families, so `is_variant` on the other passes
- Wolves: a bone tames a wild one, now and then, giving it a red collar, which a dye recolours. Its owner sits it down and stands
  it up by using it. A tame wolf follows its owner and teleports to them when left far behind or stuck, goes for what hurts its
  owner and what they hit, never a creeper, and stares at a player holding its food. Their pups are tame to the same owner. A
  wet wolf shakes itself dry
- Cats and ocelots stalk their prey, sneaking up, then sprinting, and pounce, hitting by their `attack_damage`. Fish tame a
  cat, which then sits, follows and teleports like a wolf, and sits on a chest no one has open, a lit furnace or a bed's foot.
  Fish win an ocelot's trust, after which it breeds
- Goats: each draws its genes, which make it a screaming goat now and then, and has two horns, or now and then one. A goat backs
  off in line with what it targets, winds up, and rams it, knocking it away, then cools down. Ramming stone, ore, packed ice or
  a log breaks a horn off
- Taming, trust and healing items work as the mobs' files give them, before feeding, as BDS orders them. `minecraft:genetics`,
  `minecraft:attack_cooldown`, and the `is_tamed`, `is_owner` and `owner_distance` filter tests are answered. A pet's owner,
  sitting and collar, a goat's horns and a mob's genes are kept when saved
- Foxes: red, or arctic where snow falls. A fox picks up what it finds, food above all, carries it in its mouth and eats it. It
  stalks its prey, crouching, then pounces, landing stuck in snow; naps under cover by day, woken by anyone near but those it
  trusts or who sneak up, and finds cover from the open sky. A kit trusts the players who fed its parents, and goes for
  whatever hurts them
- Pandas take their personality from their genes: a lazy one lies down, sits and snacks on bamboo or cake it finds, a worried
  one covers its eyes through a thunderstorm, a playful one rolls about, and a weak one sneezes, startling those near and now
  and then dropping slime
- `behavior.pickup_items` and `behavior.equip_item` now run as BDS's do: a mob walks to an item its `minecraft:shareables`
  want and puts it on, dropping what it had. A zombie or skeleton picks things up only if it rolled to as it appeared, as in
  BDS, rather than always. The `trusts`, `is_sleeping`, `is_underground`, `weather_at_position`, `is_snow_covered` and
  `is_block` filter tests are answered
- Fliers and hoverers find their way and move as the game's own do, ported from Basalt: a flier takes the straight line through
  the air when nothing's in the way, and a hoverer holds its height with gravity off
- Parrots fly about, perch on trees and follow other mobs about. A tame one sitting near its owner hops onto their shoulder,
  two at most, and jumps off when they jump
- Bees hover about, go to flowers for nectar and back to their hive, growing the crops they pass on the way. A hive or nest
  takes three bees, who stay in 2400 ticks with nectar or 600 without, and come out by day, out of the rain, through the front;
  each that brought nectar fills the honey a level. On a full hive, shears take three honeycomb and a glass bottle fills with
  honey, and the bees come out angry unless a lit campfire smokes it from below. A hive broken without Silk Touch, or burning,
  sends its bees out, angry or fleeing, and bees near hear a hive broken. A hive keeps its bees when saved
- The properties a mob's entity file gives it, like a bee's nectar, are kept when saved
- `behavior.move_towards_home_restriction` and `minecraft:home`'s restriction now run, as in BDS, so mobs with a home, like
  turtles, guardians and the wandering trader, keep near it. The `has_silk_touch` and `is_waterlogged` filter tests are answered
- Phantoms glide as the game's own do, ported from Basalt: they circle high over their target, or over the ground with none,
  and now and then swoop down and bite, pulling up when hurt or bumped. They burn by day and keep away from cats. They come
  at night over players who haven't rested in three days, 20 to 34 blocks up, as the game counts it with `doInsomnia`.
  Each player's time since they rested is saved with them, and sleeping, or the game rule off, resets it
- TNT, ported from Basalt: flint and steel, a fire charge, a Fire Aspect item, redstone power, fire or a dispenser lights
  it, with its hiss, while `tntExplodes` is on. Lit TNT hops, falls and slides to a stop, and goes off after four seconds
  with a blast of power 4 that breaks blocks whatever `mobGriefing` says, dropping all of them unless
  `tntExplosionDropDecay` is on. TNT a blast reaches lights with a half to two second fuse, so chains go off, and a blast
  throws lit TNT near it. Flint and steel wears lighting it; a fire charge isn't used up. Lit TNT is saved as BDS saves it.
  A burning arrow that hits TNT lights it and bounces straight back rather than sticking, and any arrow bounces off lit
  TNT, as on BDS.
- A tipped arrow gives a mob it hurts its potion's effects, all or none, as BDS's does: the undead take no poison or
  regeneration, spiders no poison. A mob's tipped arrow gives only its potion's first effect, to players too. An eighth
  of an effect that would last under a second is dropped, and an instant one works whole.
- Target blocks, ported from Basalt: what's thrown or shot at one makes it give off power every way, 15 at the middle of
  the face it hit and less further off, for a second from an arrow or trident and eight ticks from anything else.
- An arrow presses a wooden button, flying or stuck, and holds it in while it's there; stone and polished blackstone ones
  don't feel arrows. Wooden and weighted pressure plates feel arrows and what else is thrown, lit TNT, minecarts and
  boats; stone ones, and all the others, feel mobs as well as players.
- Dispensers shoot arrows, tipped ones too, snowballs, ice balls and eggs out of their front, a little upward and spread
  as BDS's are, with a bow's sound. Nobody shot a dispensed arrow, so anyone may pick it up.
- What's thrown or shot hits boats and minecarts, as on BDS: an arrow's hit hurts one as it would a mob, a trident's
  whole, and it breaks once it's taken enough, or at once from a player in creative, who gets nothing back. A burning
  arrow sets off a TNT minecart at once. Nobody's shot hits the boat or cart they're riding.
- Something thrown or shot tips a big dripleaf's leaf right over. While `projectilesCanBreakBlocks` is on, it shatters a
  decorated pot and breaks a chorus flower, and a trident snaps pointed dripstone, as on BDS.
- A Flame bow's arrow burns for five seconds, as on BDS, then goes out, and lights or sets alight nothing after.
  Water puts a burning arrow out, an arrow through lava catches fire for eight seconds, and a burning arrow lights a
  campfire, soul campfire, candle or candle cake that's out, as a BDS probe showed.
- An arrow shot in creative or with Infinity, which gives nothing back, is cleared only by a player in creative.
- An arrow or trident that bounces off a shield, a mob it can't hurt or lit TNT flies clear of it, rather than bouncing
  off it again every tick from its edge. Whoever lit TNT, by hand or by arrow, is blamed for what its blast, and
  the chain it sets off, hurts or kills.
- Dispensers strike flint and steel, as BDS's do: TNT in front lights, a campfire or candle lights, or the air in front
  catches fire. It wears with each strike, and clicks and fails with nothing to catch.
- Minecarts, chest minecarts, hopper minecarts and TNT minecarts, ported from Basalt: one used on a rail, or dispensed onto
  the rail in front, rolls along straight, sloped and curved track as BDS's carts do, slowing as it goes. A plain cart seats
  a player, who pushes it off the way they look, or a mob it bumps into; players and mobs walking into a cart push it, and
  carts push each other along the rail. A chest cart opens as a chest and a hopper cart as a hopper; hoppers fill and empty
  a cart over or under them, and a hopper cart takes items from the container above it or lying at it. Breaking one drops
  a minecart and its chest, hopper or TNT, with what was inside, except for a creative player. A TNT cart lit by flint and
  steel, an activator rail, a long fall or an explosion goes off after its fuse. Carts are saved as BDS saves them.
- Powered and activator rails take power from what powers them, and pass it along a line of up to eight more rails. A
  powered rail speeds a cart up, or brakes it without power; an activator rail with power throws a cart's rider out,
  stops a hopper cart and lights a TNT cart. A cart on a detector rail presses it, powering it and the block under it, and
  a comparator reads how full the cart on it is.
- Each world has its own settings in `config.json` in its folder: its game mode, difficulty, most players, seed,
  generator (`Flat`, `Void` or `Default`), flat preset, biome, experiments, the plugins that run in it, and the game's
  systems switched off in it. Kore writes it the first time it sees a world, from `server.properties` and what a plugin
  registered, and the file has the last word after that. A world made before keeps its game mode and seed. Experiments
  go into level.dat and to players as they join
- Kore's server-wide settings are plain JSON in `kore.json`, grouped and without the comments, which the README
  explains instead. A `kore.jsonc` moves over by itself, kept as `kore.jsonc.old`: its network settings go under
  `network`, and its flat world preset and features become a world's `config.json`
- Plugins, in TypeScript or JavaScript, each a folder in `plugins/` with a `plugin.json`, run on GraalJS, with their
  types stripped by Sucrase as they load, so `main` runs as written. Each runs sandboxed, with no reach into Java, files,
  threads or the other plugins, and imports `@kore-bds/core`, `@kore-bds/admin` and its own files, JSON included. One that fails to load is
  left out, saying why, and the rest run. What they log goes to the console under their names
- The Off-hand Parity experiment, `offhand_parity` in a world's `experiments`: players use what's in their off-hand,
  eating, throwing, placing and the rest, when their client says the use is the off-hand's, and the swap key swaps
  their hand and off-hand. Mobs read the experiment's own files, so a cow milks from a bucket in either hand, as with
  Mojang's server. Attacks stay with the main hand
- A swing's hand is read as the game always sends it. Before, an off-hand swing, as the swap key makes, dropped the
  whole batch it came in, swap and all, and off-hand swings went out to other players misread
- Trial spawners, as BDS runs them: one sees a survival or adventure player within 14 blocks and starts a trial,
  spawning its mobs a few at a time, more for each player past the first, wearing the trial's gear if it's ominous. Once all
  are beaten it draws a reward table and puts out a reward for each of its players, then cools down for half an hour. A
  trial chamber's own spawner keeps its configs, and a spawn egg sets its mob. A player with Bad Omen trades it for Trial
  Omen, which turns a spawner ominous: its mobs vanish, it starts again with its ominous config, and it hangs items over the
  trial that fall, or are shot down, as arrows, potions and wind charges. Peaceful, or doMobSpawning off, stops a trial
- Vaults, as BDS's: one turns on as a player it hasn't rewarded comes near, showing a new item of its reward table each
  second, and off when they leave. A trial key, or an ominous one for an ominous vault, opens it once a player: it rolls
  its table and puts the items out of its top one a second, with BDS's sounds and events. A trial chamber's own vault
  keeps its config, and what it's rewarded is saved
- The loot functions `set_potion`, `set_ominous_bottle_amplifier`, `set_armor_trim`, `enchant_randomly` and
  `enchant_book_for_trading`, which the game's chest, trial chamber and equipment tables use. Kore's data now has those tables
- The Nether and the End. Each is void, but for a platform at its bottom where players arrive, as big as The Void's in the
  overworld: netherrack around glowstone in the Nether, end stone around obsidian in the End, made the first time a world has
  them. They share the overworld's clock, weather, rules, maps and scoreboard, and each ticks with the players in it, who see
  only those in the same dimension. Their chunks go to the client at their own heights (0 to 127, and 0 to 255), and save as
  BDS saves them, under their dimension's number, and players save which dimension they're in. Going between them is BDS's
  dimension change, behind a loading screen. A nether portal takes a survival player after four seconds in it, a creative one
  at once, an eighth as far into the Nether and eight times as far out, coming out of the nearest portal there or one built on
  the ground, or in the air with a ledge each side; from the End it leads to the overworld. An end portal takes anyone at once
  to the End's platform, or out of it to where they respawn. Players who die in another dimension respawn in the overworld. Beds
  go off outside the overworld
- Respawn anchors set the spawn in the Nether, as BDS's: a charged one used there sets it where the player stands, in place of
  any bed or `/spawnpoint` spot, with its sound and message, and a player who dies anywhere comes back beside it in the Nether,
  taking a charge, where they stood or the first spot around it with room. One gone is forgotten, and one out of charges or
  blocked tells them so, sending them to the overworld's spawn. Players save it as BDS saves it
- With Off-hand Parity, using what's in the off-hand no longer takes the off-hand's slot for the hotbar slot held, which left the
  swap key swapping with the first slot until the player picked another
- Lodestones, as BDS's: a compass used on one becomes a lodestone compass bound to it, keeping its enchantments and name,
  for one off the stack (none in creative), and a lodestone compass used on one is bound to that one instead, with the link
  sound. The world keeps where each lodestone is as BDS does, so compasses point at it, and one broken sends its compasses
  spinning
- Monster spawners, as BDS's: one counts down while a survival or adventure player is within 16 blocks, then tries up to
  four spots around it, spawning its mob as a natural one where its own spawn check passes (a monster wants the dark), with
  smoke at the spawner, and waits 10 to 40 seconds again, drawing its next mob from its potentials. With six of its mob
  already near it only waits. A spawn egg used on one sets its mob, in survival too, and spawners keep what they were saved
  with, as BDS writes them back
- A critical hit sounds critical, with Bedrock's own crit sound, and its sparks now show on mobs too, not only on players.
- Armour sounds as it goes on however it's put on: moved into its slot in the inventory, or by a dispenser, not only used
  from the hand, as BDS's does
- Brushing suspicious sand and gravel, as BDS's brush does, for as long as the button's held: a stroke every half second
  shows it a step more brushed, and the tenth brushes it clean, wearing the brush, turning it back into sand or gravel and
  bringing out what a structure buried in it, rolled from its loot table, on the side brushed. Left alone, its brushing fades
- Respawn anchors, as BDS's: glowstone charges one, up to four charges, and a charged one used goes off, as anchors do
  outside the Nether, with a blast of power 5 that starts fires, breaking nothing with water on two or more of its sides.
  A player it kills was killed by [Intentional Game Design], by Bedrock's own message for it, and one an explosion nobody set off kills blew up,
  rather than being blown up by nobody. The respawnBlocksExplode rule turns that off. Blasts that start fires, like an anchor's, now set them where blocks went, a
  third of the time
- Decorated pots, as BDS's: one keeps the sherds of the item it was placed from, takes one at a time of the item held, up
  to a stack of one kind, wobbling, and refuses anything else. It spills what it holds when it breaks, shatters into its
  sherds, and bricks for plain sides, broken with a tool or hit by a projectile, and drops whole, sherds and all, otherwise.
  A comparator reads it as a container of one slot
- Chiseled bookshelves, as BDS's: a click on the front takes a book into the slot clicked, or gives back the one there,
  with each slot's book showing. A comparator reads the slot last used, and the books spill when it breaks and are saved
- Campfires cook, as BDS's do: food with a campfire recipe goes on, four at a time, and drops off cooked after half a
  minute, a soul campfire by its own recipes. A shovel puts one out and a Fire Aspect item lights one. Water in one puts it out
  and throws its food off, and water over it puts it out. Breaking one throws off its food, and what's cooking is saved
- `/scoreboard`, as Bedrock's, on the world's scoreboard: `objectives add, remove, list` and `setdisplay` for the sidebar and
  under names, and `players set, add, remove, reset, list, random, test` and `operation`. A name that's no online player is a
  fake player's, and `*` is everyone with a score. Players' clients complete objectives' names as they're added and removed.
  There's no `list` slot, as Mojang's new pause screen no longer shows scores
- `world.scoreboard` for plugins, as Script API's: objectives, scores of players and fake players, and what's shown in
  the sidebar and under players' names, saved with the world as BDS saves it. Script API's `List` slot is left out, as
  Mojang's new pause screen no longer shows scores. Players are saved with BDS's `UniqueID`, which the scoreboard knows
  them by
- `system.waitTicks` for plugins, as Script API's: a promise that resolves that many ticks on, and `runJob` and
  `clearJob`, which step a generator a slice of each tick, up to each `yield`
- `player.onScreenDisplay` for plugins, as Script API's: titles with subtitles and their times, the subtitle updated,
  the action bar, and parts of the HUD hidden and put back, with which a plugin has hidden. Kore's own `clearTitle()` and
  `resetTitle()` take the title off, as `/title` does, and its `setPopup`, `setJukeboxPopup`, `setTip` and `setToast`
  show the client's other text, over the hotbar and in toasts. Boss bars are Kore's own too, and stack: `setBossBar(id, ...)`
  gives back a bar whose title, progress, from 0 to 100, and colour change it at once, and `getBossBar(id)`,
  `getBossBars()` and `removeBossBar(id)` find and take them away. The client draws the first 6, and those after move up as bars above
  them go. So is a sidebar for one player, `setSidebar({ title, lines })`, whose title and
  lines change it at once, sending only the lines that changed
- `@kore-bds/admin`, what administers the server, as Script API's `@minecraft/server-admin`, under one `server`
  object, starting with `server.beforeEvents.asyncPlayerJoin`: a signed-in player waits at the door, before the resource
  packs, until every plugin's promise settles, and a plugin can turn them away with a reason. A subscriber that throws,
  or whose promise is rejected, turns them away; plugins that haven't answered in 10 seconds do too, named in the console;
  and a plugin reloaded or stopped while a player waits counts as letting them in. `allow-player-joining=false` in
  `server.properties` lets in only those a plugin calls `allowJoin()` for
- `kick(reason)` and `setOperator(operator)` on plugins' players, as `/kick`, `/op` and `/deop` do
- A `playerLoad` event for plugins, once a player who joined has finished loading: their loading screen has closed, after
  `playerSpawn`
- No `playerJoin` event for plugins: in Kore it came as a player first spawned, with only their ID and name, where
  `playerSpawn` with `initialSpawn` gives the player
- Players' components for plugins, by `getComponent`, as in Script API, starting with Kore's own flight component: whether
  a player may fly, which a plugin can let a survival player do or stop a creative one doing until their game mode changes,
  whether they're flying, and how fast, across and up and down. A player can't start flying unless they may now
- Plugins register commands as the server starts, on the startup event's `commandRegistry`: `registerCommand` and
  `registerEnum`, as Script API's custom commands, but as a tree, where the command and each subcommand have their own
  parameters, subcommands, callback, permission level and whether they're cheats, as `/camera` does. Each command goes by
  its name without its namespace too, unless something else has it, and players only see what they may run. Parameters take
  Script API's types and Kore's own, `Message`, `Json` and `BlockLocation`. A reloaded plugin registers its commands again,
  so they run its new code, and `/reload` says which it edited, added or took out, which need a restart. `/about <plugin>`
  lists a plugin's commands. A command's usage shows its keywords, like a subcommand's, as words
- Kore's own commands, which `koreCommands` in kore.json can switch off one by one: `/about`, for the Kore and Minecraft
  versions the server runs and its plugins, or one plugin by its ID, with its version, authors and description; and `/reload`,
  for operators and the console, which reloads every plugin from the plugins folder, `/reload all` too, or one by its ID,
  picking up plugins added and stopping those taken away, without touching the world. A plugin's new copy takes over only once
  it's started, so one with a mistake carries on as it was. A plugin can't have `all` as its ID, or reload plugins itself
- More of Script API for plugins, after Basalt's: `world.beforeEvents` and `world.afterEvents` for chat, breaking and
  placing blocks, which a before event's `cancel` stops, and players joining, spawning and leaving; `system.run`,
  `runTimeout`, `runInterval` and `clearRun`, by the server's ticks; and `world`, `Player`, `Dimension` and `Block`,
  reading the world as they're asked: players' place, game mode and rotation, messages, commands and teleports, and
  blocks' types, set as `/setblock` sets them. With several plugins, each sees a before event cancelled before it
- Plugins register worlds as the server starts, shaped after Script API: `system.beforeEvents.startup` gives
  `worldRegistry.registerWorld(name, options)`, as custom dimensions are registered, throwing Script API style errors
  for a world registered twice, a name a folder can't have, or options a world can't have. `@kore-bds/core` types it.
  A world's `plugins` list stops the plugins it doesn't name
- Every vanilla biome is known by its number, from BDS 1.26.70's biome table, for a world's `biome`
- Sponges, ported from Basalt: a dry one put down, or with water coming beside it, takes up to 64 blocks of water
  around it, seven steps out, emptying blocks holding water too, and turns wet, with drops rising from it and the sound
  of soaking. In a hot biome a wet one dries in 90 seconds to three minutes, waiting for rain to stop over it. A wet
  sponge dried in a furnace fills an empty bucket in its fuel slot with water. Kore soaks a tick after a sponge is put
  down, where BDS does at once.
- Bells ring, ported from Basalt: a player clicking one on the floor from its front or back, one on a wall from its
  sides, or a hanging one from anywhere rings it, swinging away from them, as does power coming, the way it faces.
  It sounds, flips its toggle, and swings for 25 ticks, its block entity telling everyone which way. As on BDS, an
  arrow or other projectile doesn't ring one.
- A dispenser puts armour on whoever stands in front with that slot free, as BDS's does: a player who isn't
  spectating first, then a zombie, skeleton, witch, illager or piglin, or an armour stand.
- Commands pick out boats, minecarts, lit TNT, paintings and fishing hooks too, by `@e` and its `type`, and teleport
  and kill them. Killed, as a BDS probe showed: a boat leaves nothing but a chest boat's items, a minecart leaves its
  own item whole, a chest minecart as one, with what was in it, a TNT cart doesn't go off, and lit TNT just goes. A
  painting stays on its wall when teleported, and killed comes down as if broken.
- Mobs' gear and drops are worn and enchanted as their loot tables say, as fished items are: zombies, skeletons, piglins,
  pillagers and the rest come with enchanted gear by chance, more often as regional difficulty climbs, and a piglin
  barters boots and books with Soul Speed on them.
- `/enchant` at a level an enchantment doesn't go to says so as BDS does: that the number is too big or too small, then
  that the enchantment doesn't support it, named by the key the game's texts use, as `%enchantment.lootBonusFishing`.
  Enchantments that can't go together say so by their English names, "Smite can't be combined with Sharpness", where
  BDS says only that the enchantment can't be added, naming the player as the item.
- Fishing, ported from Basalt: a fishing rod casts a hook from the angler's hand at 1.3 a tick where they look, which
  flies, lands and floats, bobbing, as a BDS probe traced it tick by tick. In water, fish come: a lure time of 5 to 30
  seconds, less 5 a level of Lure, cut to a quarter with fish or squid near, faster by chance in rain or an ocean and
  slower out of sight of the sky, with teasing bubbles, then the fish's trail coming in, and a bite of half a second
  to a second and a half. Reeling in on a bite catches from the game's fishing tables, the jungle's in a jungle, Luck
  of the Sea weighing them toward treasure, enchanted as at level 30, and throws the catch to the angler with 1 to 5
  experience. A hook flying into a mob or another player hooks it, and reeling in pulls it over. The rod wears by 1
  for a catch, 3 for something hooked and 2 for a hook in the ground. A hook goes in lava, when its angler lets go of
  the rod, or 32 blocks off. The cast is heard as the bobber's own throw and a bite as its splash, the sounds the game
  gives the hook. Loot tables now weigh entries by luck, enchant at a level, and wear what they give.
- Armour stands, ported from Basalt: one used on a block stands on it, or in grass or the like, facing back at the player
  in steps of 45 degrees, where nobody is and there's room for two blocks. A click puts what's held on it, worn things in
  their slot and anything else in its hand, and an empty hand takes off what's at the height clicked; a sneaking click
  turns it through its thirteen poses, as does a redstone signal at its feet, a pose for each strength. A hit wobbles it,
  and a second within a quarter second breaks it into its item and what it had on; a creative player's hit breaks it
  leaving nothing, and anything shot breaks it at once. Fire and lava burn it up, and a blast takes it apart, throwing
  out what it had on but not itself. It falls, a dispenser puts armour on it, and it's saved as BDS saves one. It presses
  pressure plates, stone ones too, and commands pick it out as `armor_stand`: `/kill` takes it away leaving nothing. A
  dispenser throws a stand's item out rather than keeping it, as a BDS probe showed.
- Paintings, ported from Basalt: one used on the side of a block hangs the biggest picture that fits there, at random
  among the biggest, as BDS picks one. It comes down when it no longer fits (its wall gone, a block or torch in front
  of it, checked every 80 to 119 ticks), when hit, or near an explosion, and drops its item, as a BDS probe showed,
  except when a creative player hits it. Paintings are saved as BDS saves them.
- Boats, chest boats and bamboo rafts, ported from Basalt: one used on the top of a block with air over it, the water's surface
  too, goes at the point clicked, turned from the player, unless another boat's in the way, and a dispenser puts one on the water
  in front of it. An empty boat floats at the waterline, rocking on the waves, falls where there's no water, slides on ice, and is
  pushed by players and mobs against it. A boat seats two, a chest boat one; its driver's client steers it, and others see it go. Getting out
  puts a player beside it on dry ground, or on top of it when there's only water beside it, even a block deep, as BDS does.
  Mobs it touches climb in. Crouching on a chest boat, or asking for the inventory from its seat, opens its 27 slots. Hits shake
  a boat and enough of them in a row break it, at once in creative, spilling a chest boat's items and leaving the boat, by
  `doEntityDrops`; its riders land where it was. Boats keep their wood, name and chest when saved, as BDS saves them
- Mobs take names, ported from Basalt: a renamed name tag used on a mob that may be named names it, and is used up, running what
  its file says for that name. A renamed spawn egg names the mob it hatches. The name shows over the mob, keeps it from despawning,
  goes with it as it transforms, and is saved as BDS saves it
- Spawn eggs as BDS has them: the mob hatches facing any way, and adventure players hatch nothing. One used on its own kind brings
  a baby, over its feet, only for those whose file has `spawn_egg_interaction`. A dispenser hatches a spawn egg's mob just out of
  its front. One clicked on water hatches its mob in the water, as BDS does; one used in the air hatches nothing
- Guardians and elder guardians, ported from Basalt: they swim about near home and go for players, squid and axolotls
  they can see within 16 blocks. Stopping and staring, a guardian charges its beam for four seconds, an elder for three, then
  hits with its attack and 1 magic damage on top, which no grace after a hurt holds off: 2 more on hard, and 2 more from an
  elder. Hit close up while it's still, its spikes hurt back for 2. Out of water it flops about. Every five seconds an elder
  curses the survival and adventure players within 50 blocks with Mining Fatigue III for five minutes, its face across their
  screen. With no ocean monuments yet, they come by spawn egg and `/summon` only
- Sleeping in beds, ported from Basalt: using a bed sets the player's spawn beside it, saved as BDS saves it, and at night or in
  a thunderstorm lies them down, unless it's too far, boxed in, someone else's, under water, or a monster is within 8 blocks
  (but on peaceful, or in creative). Others see them lie in it, and those awake are told how many more must sleep. Once enough
  of those online have slept five seconds, by `playersSleepingPercentage`, the night ends at sunrise, with the rain and thunder
  if the weather cycles, and everyone gets up beside their bed. Leaving, dying, being teleported or the bed being broken gets a
  sleeper up too, and a straw bed falls apart once slept in. A bed's spawn stands its player up beside it, and one found broken
  is forgotten; `/spawnpoint` takes its place
- Allays: one given an item takes the giver as its owner, gathers more of that item from the ground and brings them to its
  owner, or to a note block it heard play within 16 blocks. The owner's empty hand takes back what it holds. It heals a point
  every half second. The `all_slots_empty` filter test is answered
- `/summon zombie_villager` and `type=zombie_villager` now name the zombie villager, which is BDS's zombie_villager_v2, as
  BDS's do; `/summon zombie_villager_v2` no longer works, as in BDS
- Endermen, witches, zombie villagers and slimes join the monsters that appear in the dark, and in swamps the bogged among the
  skeletons. Mobs' `hurt_on_condition` hurts them, as water does an enderman
- Picking a mob gives its spawn egg, as picking a block gives the block: from the inventory, or in creative, a new one
- Mobs' entity files now sense what's around them: how bright it is, their target coming near or getting away, and anger running out
- Rabbits no longer hop back and forth while fleeing: a hop carried them past the point they aimed for, and they turned back for it
- Players ride mobs whose entity files let them, everyone seeing who rides what: a saddled pig takes a player who uses it
  empty handed, walks where they look while they hold a carrot on a stick, and runs faster for a while when they use it, which wears
  the stick into a fishing rod. Players get off as their client asks, landing beside it, and are let off as they die, teleport or
  leave. Mobs show their file's marks, as a saddle
- Lightning reaches mobs near where it strikes, hurting them and setting them burning, unless their entity file says otherwise:
  it turns a red mooshroom brown and a brown one red
- `/summon` takes a spawn event, as Bedrock's does, run from the mob's entity file: `/summon mooshroom ~ ~ ~ minecraft:become_brown_adult`
- A sprinting hit no longer sends players and mobs flying: it knocks them back only a little further than a plain hit, as the
  game's does, rather than as far as a level of Knockback. A mob is knocked back at the hit's push, whatever speed it had
- Mooshrooms and rabbits, from spawn eggs, running their entity files. Mooshrooms give stew to a bowl, take on a flower's mark when
  fed one, and are sheared into cows, dropping mushrooms. Rabbits hop, in their biome's coats, run from players near them, come to
  a player holding carrots, and eat from ripe carrots, which grow back a stage, unless mobGriefing is off. Both save their groups
  and coats
- Mobs drop their loot by the game's own loot tables: what a table gives, how many, cooked if they burned, and a sheep's wool in
  its colour. Players use things on mobs as their entity files say: milking, shearing, feeding and what each gives back
- Cows, pigs, sheep and chickens come alive: each runs its entity file, as the game does, so they move with the game's own
  physics and pathfinding and think with its goals. They stroll about, preferring grass, panic and run from whoever hit them,
  follow a player holding their food, look at players near them, keep afloat in water, walk to a mate when in love before they
  breed, and calves keep near a grown cow. Sheep eat grass, leaving dirt unless mobGriefing is off, which grows their wool back.
  Players see them turn their heads. Their saves are as before
- Cows, pigs, sheep and chickens, without minds of their own yet: they stand where they are, but fall, are knocked back, hurt by
  hits, arrows, tridents, long falls, lava and burning, and die, dropping their loot, cooked if they burned, and experience if a player
  killed them. They come in their biome's climate, as the game's own do: warm and cold cows, pigs and chickens, and sheep mostly brown
  where it's warm and black where it's cold. Buckets milk cows, shears shear sheep, dye colours them, and what each eats grows a
  baby up or sets a grown one in love, two in love near each other having a baby. Chickens lay eggs of their climate, and thrown eggs
  hatch chicks. They make their sounds now and then, are made with spawn eggs or `/summon`, appear in packs on grass near players,
  save with the world, and `@e`, `/kill` and `/tp` reach them. `features.mobs` in kore.jsonc switches them off, and the
  `doMobSpawning` and `doMobLoot` game rules work
- Armour sounds as it's put on from the hand, of what it's made of, leather, chainmail, iron, gold, diamond, netherite, copper,
  an elytra's own, and anything else generic, a helmet at the eyes, boots at the feet, as Mojang's server plays it, for everyone
  around. Bottles filled from or poured into a cauldron sound, a map made from an empty one does, and so do items given by `/give`
- Every packet of 1.26.70 is there to use: `gradlew packetGen` reads Mojang's protocol docs and writes a class, with its codec, for
  each of the 159 packets whose bytes the docs settle, and every packet's ID, all 244 of them, as Basalt does. It guesses at nothing:
  the 85 whose fields are optional, unions or maps it lists with why, for writing by hand. It says too how the IDs Kore's own
  packets give compare with the docs'. The 20 of Kore's own the docs lay out fully read and write the same as the generated ones
- Crossbows load in game, with arrows or firework rockets: Kore loaded one only when the client used it again once it would be
  loaded, which the client doesn't, so it started over each time, and took back the load the client showed. It loads now as it's
  held long enough, or let go as it nearly is, and tells the client it's done using it, as Mojang's server does
- Icicles place as Mojang's server places them: hanging from or standing on any whole face but leaves', and
  growing on from another icicle pointing the same way, the one at the root marked attached to the block, rather than standing
  as a lone tip on any block, which the client drew as a spike several blocks tall. Icicles, and pointed dripstone, shatter with their block's particles where they land. Icicles fall when the block they hang from goes, all those hanging under it too, and break when the block they stand on goes,
  as Mojang's server has them, rather than float. Nor do they and ice crystals count as whole blocks any more.
  `gradlew blockPalette` takes a downloaded copy of bedrock-samples, with `--samples=`, as `voxelShapes` does
- Items, experience orbs and firework rockets move against the shapes the game gives each block, from AllayMC's data, rather than
  Kore's rough heights: they land on a fence's or wall's top, half a block up, rest in a cauldron or a hopper's bowl, and pass beside
  panes, bars and lanterns where there's room. Ice, packed ice and blue ice let things slide further, and slime and honey less, as
  each block's friction has it. The blocks 1.26.70 adds borrow the shape of the block of their kind
- Ice crystals, icicles and red shrubs can be placed. The game defines their items in data, naming the block each places, which Kore
  now reads, along with the blocks such an item goes on, where it names them. A red shrub needs ground under it, and gives way to a
  block placed into it, as short grass does
- The blocks 1.26.70 adds show on maps and stop light as the game has them, rather than not at all: calcite, packed ice and snow
  bricks and their stairs, slabs and walls, and brittle ice. `gradlew blockProbe` asks Mojang's dedicated server about the blocks
  AllayMC's data doesn't name yet, with a behaviour pack that places each state and reads what the game says of it
- Players show the skins they join in, custom and persona alike, rather than Steve or Alex: the player list said the skin
  was trusted as "true", where the game reads the name "True". A persona skin comes with the pieces it's made of and their tints, which
  the client draws it from. A skin picked in the Dressing Room while playing shows for everyone too
- Kore sends the collision shapes blocks name, as the game's own server does, from Mojang's samples. Without them the client gave every
  block no shape and filled its content log saying so. `gradlew voxelShapes` builds them for a new release
- A grown shelf mushroom drops two of itself, as Mojang's loot tables have it
- Ice balls are thrown, as snowballs are, and shatter where they land, with their own crackle and break. Whatever's thrown makes its own
  sound leaving the thrower's hand, as 1.26.60 has it, rather than the eye of ender's launch the client plays for a throw by a player
- Items newer than the data that says how many stack, like Flurry and poplar boats and signs, stack as the items named like
  them do, rather than to 64, and straw beds and cushions to 16, as the game has them. Picking up a second Flurry no longer stacks it
- Flurry, by Hyper Potions, the music disc 1.26.70 adds, plays in jukeboxes, for two minutes and 35 seconds, and a comparator reads 7 from it
- A jukebox's song stops when its disc is taken out. The client turned away the packet that stops it, which said too much
- Tools for updating to a new release from what Mojang publishes: `gradlew protocolDiff` shows how the packets Kore speaks change between two
  versions of Mojang's protocol docs, and `gradlew blockPalette` builds the block palette from Mojang's block list, matching the game's own for
  1.26.60 and 26.70 state for state. `gradlew serverInfo` asks a server on the local network, as Mojang's own, which protocol it speaks
- Kore speaks protocol **2259**, for Minecraft Bedrock **1.26.70**, and saves worlds as 1.26.70, existing ones too the next time they save.
  Clients on older versions, like 1.26.50 (protocol 2193) and 1.26.66 (protocol 2225), can no longer join
- The game data is from 1.26.70: calcite, packed ice and snow bricks and their stairs, slabs and walls, brittle ice and the ice ball are in it.
  Locked repeaters show the bar across them, and scaffolding reaching out shows its bottom frame, as 1.26.70 has the server say
- The game data is from 1.26.60: the frostbite spawn egg, the disc press, icicles and ice crystals are in it, and fire and chorus plants have the
  shapes 1.26.60 gives them. Fire off the ground climbs what catches around it
- Redstone dust draws as the lines, corners and steps it runs along, rather than a dot, as 1.26.60 has the server say. A world saved before
  1.26.60 keeps its dust's power, and its fire's age, when it loads
- Players fight each other: hits hurt by the weapon, with Sharpness, Strength and Weakness, critical hits, knockback and Fire Aspect.
  The pvp game rule and a `combat` switch in `kore.jsonc` turn it off
- A Totem of Undying in either hand saves a player from dying, but in the void
- Shields: sneaking raises one, in either hand, which blocks hits from in front once it's up, wearing for it and knocking the
  attacker back. An axe's hit disables it for five seconds
- Thorns: each piece of armour with it may prick whoever hurts its wearer, hurting and knocking them back, and wears for it
- Snowballs, eggs of every colour and ender pearls are thrown, and fly. A snowball or egg knocks back a player it hits, and an ender pearl takes
  its thrower where it lands, hurting them as a fall does. A `projectiles` switch in `kore.jsonc` turns them off
- Bows shoot arrows as hard as they're drawn, critically when drawn all the way, with Power, Punch, Flame and Infinity, and
  tipped arrows. Crossbows load and fire, with Quick Charge, Multishot and Piercing. Arrows stick in what they hit, and are
  picked up again, giving back those that were used up
- Firework rockets launch from the ground, climbing until they burst into their stars, and crossbows load them from the
  offhand, firing them a dozen blocks or so, through whoever's in the way and along the ground, before they burst. A rocket
  with stars hurts everyone near by how many it has, but nobody in peaceful
- Tridents are thrown, hurting whoever they hit, the more with Impaling in water or rain, and stay where they land. Loyalty
  brings one back, Channeling calls lightning in a thunderstorm, and Riptide spins its thrower off in water or rain, into
  whoever they hit
- Wind charges are thrown, and burst where they hit, blowing away the players and items near, sparing a launched player's fall,
  and flipping the doors, trapdoors, fence gates, buttons and levers they reach, and putting out candles. A hit turns one back
- Splash potions are thrown, and burst, giving everyone within four blocks their effects, the less the further off, and all of
  them on whoever they hit. Lingering potions leave a cloud that gives a quarter of them to whoever's in it, shrinking as it
  does. Water puts out burning players, and the fire, campfires and candles where it lands
- The mace smashes, struck from a fall of a block and a half or more: harder for every block, with Density, and the fall then
  does its wielder no harm. Breach gets past armour, and Wind Burst launches the wielder back up
- The console no longer shows players dying or respawning, only what they say and the commands they run
- Players join and respawn facing south, looking straight ahead
- Kore's own settings are in `kore.jsonc`, so editors take the comments in it. A `kore.json` from 0.1.0 is renamed to it
- Armour worn by a hurt, and items Mending repairs, show their new durability at once, not once they're moved
- What `/clear` or a used-up totem takes from the offhand goes from it, rather than seeming to stay
- Effects stay on a player who leaves and joins again, until they wear off, are cleared, or the player dies
- A fall counts from the highest a player got, so going back up partway, launched or pushed, starts it over

## 0.1.0

The first release, for Minecraft Bedrock **1.26.50** (protocol 2193). Kore is early: play it with friends, not on a public server yet.

### What works

- Joining over NetherNet with the Bedrock client, with online-mode authentication
- Flat worlds from the game's presets, saved and loaded as the game saves them
- Survival and creative: building, mining with tool wear, items and inventories, and the creative inventory
- Chests, furnaces, brewing stands, anvils, enchanting tables and the other workstations, and crafting
- Hoppers, dispensers, droppers and crafters
- Redstone, pistons, pressure plates and lamps
- Water, lava and fire; crops, trees and growth; time and weather
- Health, damage, death and respawning
- Hunger, eating and drinking: food, potions, milk and cake
- Beacons, maps, lecterns and books, note blocks and jukeboxes
- Players seeing each other, chat, and the game's commands with entity selectors
- Switches in `kore.json` to turn whole systems off, like redstone, hunger or food

### Not yet

- Mobs
- Players hitting each other
- Movement checks: the server takes the client's word for where a player is
- Worlds other than flat ones, and the Nether and the End
