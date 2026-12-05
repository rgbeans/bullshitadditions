# Bullshit Additions

A PaperMC plugin adding an EMC (Energy-Matter Currency) system, a transmutation table, custom weapons, items, and utilities.

## Equivalent Exchange (EMC)

Every item has an EMC value representing its material worth. Over 300 items have hand-tuned base values, and thousands more are auto-calculated from crafting/furnace/smithing/stonecutting recipes via dependency propagation.

### Transmutation Table
A GUI for converting items to/from EMC. Right-click the placed table or use `/transmute`.
- **Left-click**: Buy 1 of the selected item with EMC
- **Right-click**: Buy 64
- **Shift-right-click**: Burn 64 of held item for EMC
- **Recipe**: 4 netherite ingots (corners), 4 redstone (edges), polished blackstone slab (center)
- **Commands**: `/transmute` (permission: `bullshitadditions.transmute`, default: op), `/transmutationtable` (gives item, OP only)

### Tab List
Your EMC is displayed at the top of the tab list. Values above 1 billion are abbreviated (e.g. `1.2e9`).

## Items

### Pistol
Stone hoe model. Right-click to fire iron nuggets. Consumes iron nuggets from inventory or ammo box.
- **Damage**: 5.0
- **Recipe**: Iron nuggets in cross around iron hoe
- **Command**: `/pistol` (permission: `bullshitadditions.pistol`, default: op)

### Rifle
Iron hoe model. Right-click to fire gold nuggets. Low cooldown for rapid fire.
- **Damage**: 6.0
- **Recipe**: Iron blocks on edges, iron ingots in corners, iron hoe in center
- **Command**: `/rifle` (permission: `bullshitadditions.rifle`, default: op)

### Heavy Stick
Stick model. Hits teleport the target 2 blocks downward (into the ground for suffocation) with no knockback. Has 16 durability tracked in lore.
- **Recipe**: 2 iron ingots stacked vertically (stick recipe shape)
- **Command**: `/heavystick` (permission: `bullshitadditions.heavystick`, default: op)

### Ammo Box
Ender chest model. Cannot be placed. Right-click opens a 3x3 inventory that only accepts iron and gold nuggets. Guns automatically pull ammo from ammo boxes in your inventory.
- **Recipe**: Chest (center), Bundle (top), 7 Iron Blocks everywhere else
- **Command**: `/ammobox` (permission: `bullshitadditions.ammobox`, default: op)

### Target Dummy
Placable item that spawns an invincible armor stand with a target block head and leather armor. Hit it to see your damage dealt in the action bar. Remove it by hitting with a dirt block.
- **Recipe**: Hay bales in cross around target block
- **Command**: `/targetdummy` (permission: `bullshitadditions.targetdummy`, default: op)

## Server settings

Run `/bsconfig` in game as an operator. Click an option to toggle it. For numbers, left-click increases, right-click decreases, Shift changes by five steps, and Q resets the default. Changes take effect immediately and save to `config.yml`.

The menu controls the ammo scoreboard, Gravity Gun pickup of players, Herobrine sightings, minecart speed, and the EMC tab-list display.

Herobrine checks for a visible spot in front of each eligible player once every five minutes by default. If there is a spot, the sighting lasts 10 ticks (0.5 seconds at 20 TPS) and is visible only to that player. The chance, interval, and duration are adjustable.

The Gravity Gun picks up eligible blocks with sneak + right-click. Held blocks can pass through terrain without placing themselves. Right-click again to launch or left-click to release. Released blocks fall and settle normally, or drop as an item when released inside another block.

## Block Placer and Block Breaker

The Block Placer looks like an enchanted dropper. Its storage takes blocks by hand or hopper. It places one block in the empty space it faces. The Block Breaker looks like an enchanted dispenser. It breaks a block instantly with its installed pickaxe and stores the drops in its hopper-accessible output. It waits if the loot won't fit. Both machines skip multi-block structures, and the breaker skips containers and other blocks with stored data.

Right-click for storage or sneak + right-click for controls:

- **Clock** adjusts the interval from 1 to 1,200 ticks. Left-click adds one, right-click subtracts one, and Shift changes the interval by 20 ticks. The default is 20 ticks.
- **Sunflower** burns the EMC-valued item on your cursor. Left-click burns the stack and right-click burns one. A successful placement or break costs 1 EMC. Waiting, blocked targets, and a full output use no EMC. Unloaded machines pause.
- **Pickaxe** on the breaker installs or swaps a pickaxe. It uses vanilla tool drops, including Fortune and Silk Touch. Mending prevents wear and costs one extra EMC per successful break.

Craft either machine with a dropper (placer) or dispenser (breaker) in the center, four iron ingots, three redstone, and a piston (placer) or diamond pickaxe (breaker) at the bottom center. Both recipes appear in `/recipes`.

## Upper

An Upper is a copper-banded barrel that lifts items out of the storage container directly below it. It can also collect loose items in the block space below. It sends items into a storage container directly above by default. Sneak and right-click to cycle the output through up, north, east, south, and west. Right-click normally to open its buffer. Redstone power pauses transfers.

Craft it with a hopper in the center, copper ingots directly above and on each side, and a piston directly below. The recipe appears in `/recipes`.

The Transmutation Table can learn and recreate the Upper, Block Breaker, and Block Placer at their crafting ingredient EMC cost.

## Elevator

Craft an Elevator with eight white wool around one ender pearl, or find the recipe in `/recipes`. Place two or more elevators at the same X and Z coordinates. Jump on one to go up, or sneak to go down. The elevator takes you to the nearest clear floor within 20 blocks in that direction. Leave two air blocks above each elevator.

## Transmutation Tablet

Right-click the enchanted popped chorus fruit to open your transmutation table from anywhere. It uses the same EMC balance and learned items as the placed table.

| Left | Center | Right |
| --- | --- | --- |
| Shulker Shell | End Rod | Shulker Shell |
| Breeze Rod | Magnum Star Omega | Breeze Rod |
| Shulker Shell | Conduit | Shulker Shell |

## Alchemy

All recipes are available in `/recipes`. Open the Transmutation Table or Tablet, pick up a Klein Star onto your inventory cursor, and left-click the **Klein Star Charger** to fill it from your EMC balance. Right-click the charger to return the star's charge to your balance.

| Klein Star | EMC capacity |
| --- | ---: |
| Ein | 50,000 |
| Zwei | 200,000 |
| Drei | 800,000 |
| Vier | 3,200,000 |
| Sphere | 12,800,000 |
| Omega | 51,200,000 |

Craft Klein Star Ein from eight Mobius Fuel around a diamond. Four empty stars of the same tier upgrade to one star of the next tier. After Klein Star Omega, the progression continues through Magnum Ein–Omega (204,800,000–209,715,200,000 EMC) and then Colossal Ein–Omega (838,860,800,000–858,993,459,200,000 EMC). The same charger works with all three families. Discharge a star before using it in any recipe.

Fuel upgrades use four of the previous fuel and a reusable Philosopher’s Stone. Coal upgrades to Alchemical Coal, Mobius Fuel, Aeternalis Fuel, and then the colored fuels. They smelt 32, 128, and 512 items per fuel, respectively.

Each Covalence Dust recipe yields 40 dust. Hold dust in your main hand and right-click to repair the damaged item in your offhand. Low, Medium, and High dust restore up to 16, 128, and 512 durability per use.

The shared Alchemical Chest and personal Alchemical Pouch each hold 54 stacks. Place and right-click the chest, or right-click the pouch in your main hand. All pouches open the same storage for the player holding them. The Energy Condenser recipe now uses an Alchemical Chest in its center.

## Advanced Alchemy

Craft the Philosopher’s Stone with a diamond surrounded by alternating redstone and glowstone dust. Right-click in the air or sneak-right-click for a portable crafting grid. Right-click stone, cobblestone, dirt, sand, or grass to transmute it in place.

Black Matter is the new name for Gray Matter. Existing items, learned entries, and condenser targets still work. Red Matter and the colored matter tiers use the previous matter and fuel. Matter recipes and fuel block packing do not use the Philosopher’s Stone. Matter blocks compact four items and fuel blocks compact nine. Both can be unpacked in a crafting grid. Infinite Fuel links to your EMC balance when right-clicked in the air and spends 128 EMC per 1,600 furnace ticks. Long-burning fuels refill the furnace timer in chunks so their full duration fits within Paper’s per-burn limit.

Craft each Black, Red, or Green Matter armor piece with the matching netherite piece and four matter of its tier. All three sets are unbreakable, survive being dropped in fire or lava, and support smithing trims. They reject enchantments from the enchanting table and anvil.

Green Matter armor grants a perk for each equipped piece.

| Green Matter piece | Perk |
| --- | --- |
| Helmet | Underwater breathing, night vision, and one heart restored per second |
| Chestplate | Fire, magma block, and lava immunity, plus one hunger icon restored per second |
| Leggings | Sneak to repel nearby hostile mobs and dive faster while falling |
| Boots | Fall damage immunity, higher jumps, and slower falls |

Existing Black and Red Matter armor upgrades in place when you log in with it or equip it. Dyes, trims, and custom names carry over.

Gargantuan Stars extend the progression above Colossal. Four empty Colossal Omega Stars craft a Gargantuan Ein. The progression continues through Gargantuan Omega, which holds 3,518,437,208,883,200,000 EMC. Charge them with the same slot in the Transmutation Table.

The Transmutation Table and Energy Condenser share custom-item EMC prices derived from their recipes. Burning a charged star credits its stored EMC as well as its item value. Produced stars start empty. Condensers keep their accumulated EMC when switching targets. Unpriced items stay in the input.

## Power Flowers

All 16 tiers are visible in `/recipes`. Basic has no separate matter item and Final uses a Final Star Shard. Craft a Power Flower from two Compressed Collectors, six Relays, and a Personal EMC Link. The collectors, compressed collectors, and relays serve as crafting components. Place the flower to credit its owner’s personal EMC balance once per second while its chunk is loaded. Basic generates 102 EMC per second and each tier multiplies that rate by six.

Power Flowers place as flower pots. Empty legacy flower barrels convert on chunk load when the pot has a supported position. The owner stays linked. You can also break and replant a legacy flower to convert it. Older compressed collectors still work in Power Flower recipes.

Place a Compact Sun directly below a Power Flower to multiply its output by ten. Craft it with Yellow Matter in the center, Yellow Fuel Blocks on the edges, and Final Star Shards in the corners.

## Personal EMC Link

Craft it with an Energy Condenser in the center, Black Matter in the corners, and diamonds on the four edges. The link binds to the player who places it. Feed it items by hand or with a hopper to add their EMC to that player's transmutation balance, even while they are offline. Items it cannot convert remain in the input when deposited by hand. Breaking it drops an unbound link.

With the deposit inventory empty, sneak and right-click the link while holding an EMC-priced sample to set its output. The link spends the owner’s EMC to stock up to one stack at a time. Retrieve the output by hand or with a hopper pulling from below. Sneak and right-click with an empty hand to stop producing. Collect the remaining output to return to deposit mode.

## Schematic Wand

Craft it with an empty Klein Star Omega in the top-right slot and Breeze Rods in the center and bottom-left. Install the Fabric schematic helper alongside Fabric API, Litematica, and MaLiLib on Minecraft 26.1.2. Load and render a Litematica placement, aim at a schematic block, and right-click to copy its block state. The wand requires the helper to place or replace blocks.

Carry a charged Klein, Magnum, or Colossal Star. The wand spends the new block's EMC plus the replaced block's EMC, if any, from a single star with enough charge. Replaced blocks do not drop items. Matching blocks and rejected edits cost zero. Block entities, multi-block structures, and blocks without an EMC price are skipped.

The helper adds item textures and removes filler panes from the transmutation menu.

Helper v1.10 uses the original ProjectE and ProjectExpansion models and textures for Matter Blocks, Fuel Blocks, Collectors, Relays, Compressed Collectors, Power Flowers, and Compact Sun. The helper also renders placed Matter Blocks, Fuel Blocks, Power Flowers, and Compact Suns. Vanilla clients can place, break, and use these blocks with their vanilla base appearance.

The helper checks the project's latest stable GitHub release once when Minecraft starts. If a newer helper supports your Minecraft version and installed dependencies, it verifies the download and stages it for installation when Minecraft quits. When the update notification appears, quit Minecraft completely and launch it again. Put the helper JAR in your Fabric profile's mods directory to receive automatic installs. Older helpers show a download link when joining an updated server so you can make the one-time upgrade.

Build the helper with `bash gradlew -p schematic-helper build` using JDK 25. Its JAR is in `schematic-helper/build/libs/`. For v1.10 clients to auto-update, attach `bullshitadditions-schematic-helper-1.11.jar` alongside the Paper plugin JAR when publishing `v1.11` as the latest stable GitHub release.

The helper’s alchemy assets are adapted from [ProjectE](https://github.com/SinKillerJ/ProjectE/tree/f432b0c66837759fb0731c9144dc53176b949c5d) under the [MIT license](schematic-helper/src/main/resources/LICENSE-ProjectE). Tier assets and the Power Flower model come from [ProjectExpansion](https://github.com/DonovanDMC/ProjectExpansion/tree/eccd76de193dff4df3b94f50dc8e0e001a444080) under its [MIT license](schematic-helper/src/main/resources/LICENSE-ProjectExpansion).

## Commands
| Command | Permission | Default |
|---|---|---|
| `/elevator` | `bullshitadditions.elevator` | OP |
| `/upper` | `bullshitadditions.upper` | OP |
| `/blockplacer` | `bullshitadditions.blockplacer` | OP |
| `/blockbreaker` | `bullshitadditions.blockbreaker` | OP |
| `/bsconfig` | `bullshitadditions.config` | OP |
| `/emc get` | `bullshitadditions.emc` | Everyone |
| `/emc reload` | `bullshitadditions.emc` | OP |
| `/emc list` | `bullshitadditions.emc` | OP |
| `/emc listempty` | `bullshitadditions.emc` | OP |
| `/emc set <value>` | `bullshitadditions.emc` | OP |
| `/emc trace <material>` | `bullshitadditions.emc` | OP |
| `/emc missingroots` | `bullshitadditions.emc` | OP |
| `/emc add <amount>` | OP | OP |
| `/emc remove <amount>` | OP | OP |
| `/transmute` | `bullshitadditions.transmute` | OP |
| `/transmutationtable` | `bullshitadditions.transmutationtable` | OP |
| `/recipes` | `bullshitadditions.recipes` | Everyone |
| `/pistol`, `/ironbargun` | `bullshitadditions.pistol` | OP |
| `/rifle` | `bullshitadditions.rifle` | OP |
| `/heavystick` | `bullshitadditions.heavystick` | OP |
| `/ammobox` | `bullshitadditions.ammobox` | OP |
| `/targetdummy` | `bullshitadditions.targetdummy` | OP |

## Ammo Scoreboard
While holding a Pistol or Rifle, a sidebar displays live counts of iron and gold nuggets across your inventory and ammo boxes.

## Recipe GUI
`/recipes` opens a paginated overview of the custom items. Click an item to see its recipe, then click a custom ingredient to see how to craft it. The crafting table icon returns to the overview.

The paper at the bottom center sends a clickable link to the latest helper download in chat. Players without the helper also receive the link shortly after joining.

## Permissions
All permissions work with LuckPerms. Grant all with `bullshitadditions.*`.

## Requirements
- PaperMC 1.21.4+
- Java 26
