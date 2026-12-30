# Modpack integration

How to add mods to Funky's Enchantment Overhaul, and adjust it, from a data pack, a resource pack or KubeJS.
Everything here is in the example folders next to this file:

| Folder | What it is |
|---|---|
| `example_datapack/` | A new mod, **Gem Guard**: its enchantment, mod settings, drops, and diamonds and emeralds as item mods |
| `example_resourcepack/` | Gem Guard's name and its guide book entry |
| `kubejs/` | Example scripts: the `FunkysEnchants` binding, Funky's events, and a separate item (Cut Diamond) with a recipe |

Copy `example_datapack` into a world's `datapacks` folder (or a pack's global data pack loader) and
`example_resourcepack` into `resourcepacks`, or put their `data` and `assets` folders into KubeJS's `kubejs/data` and
`kubejs/assets`.

## How mods work

Every mod is an **enchantment**. A mod in a gear slot puts its enchantment on the gear, so a new mod is a new
enchantment, plus a little data telling Funky's how to treat it. Any enchantment works: vanilla's, another mod's, or
one a data pack defines.

Other mods' enchantments are picked up on their own: they get a name and description, a default drain (12, +2 a
level), an on/off switch and drain setting in the config, a creative tab, and a 10% chance in chests if nothing else
drops them. The files below are for changing that, or adding your own.

## Shipping it in a pack

| File | What it holds |
|---|---|
| `config/funkysenchants-server.toml` | Nearly everything: features, drops, rarities, drains, tuning. Applies to the whole server and is sent to players |
| `config/funkysenchants-common.toml` | Worldgen only (the pillager outpost basement) |

Ship your edited copies in the pack's `config` folder. Edit them with the game closed: NeoForge watches the file and
"corrects" it if it's changed while the game runs, which can reset what you changed. In game, the same settings are on
Funky's config screen in the Mods menu when Configured is installed.

When an update adds built-in drops, they're added to an existing config's drop lists once and remembered in
`mods.drops.known_built_in` (best left alone), so drops you removed on purpose stay removed.

## The config

The server config is grouped into these sections. Each setting is explained by a comment in the file.

| Section | What it controls |
|---|---|
| `mods.on_off` | A switch for every mod, Funky's own, vanilla's and other mods' (each other mod gets its own group). A switched-off mod stops working and stops dropping, but stays on gear, so switching it back on restores it |
| `mods.mod_drain` | Each mod's drain, `"<level I> <per level above>"`, again with a group per other mod. An `enchant_mods` file's drain is the default here |
| `mods.drops` | Drop chances per rarity (`common`, `epic`, `legendary`: mob chance and chest chance), the drop source lists, the Looting bonus, conditional drops (each with its own switch and chance), special drops (Mob Essence, Spectral Slash, Lucky Lure, the capacity upgrade), tainted mod drops, villager and wandering trader trades, the fallback chests for other mods' enchantments, and the Remnant's chest pool |
| `mods.rarity` | Rarity overrides for single mods, and the rarity of other mods' enchantments (epic by default). See [Rarity](#rarity) |
| `mods.card_descriptions` | Whether mod cards show Funky's written descriptions or the enchantment's book description (the book's by default) |
| `mods.mob_essences` | A switch for each Mob Essence creature |
| `mods.tuning` | Numbers for individual mods: chances, durations, damage, ranges and so on |
| `mods.tainted` | Tainted mods: the switch, which gear they're for, their positive and negative trait pools, and how many traits they get |
| `gear` | Mod slots per gear (6 by default), mod points, how found enchantments are bound, whether bound mods break with the gear, the grindstone and bound mods |
| `vanilla_enchanting` | The enchanting table, mods as enchanted books, enchanted books in loot, librarian book trades, books onto gear in the anvil, anvil mod upgrading |
| `cursing` | Potions and Arrows of Cursing, cursed loot gear, witches' cursing potions, dragon fireballs, which curses the cursing pool holds, and the Remnant's curses |
| `relics` | Relics: the switch, which chests hold them and how often, their puzzles, timers and rewards, and wandering trader relics |
| `remnant` | The Remnant: spawning, and the weights and exclusions for what it hands out |
| `tainted_transmuter`, `mod_infuser` | Each block's switch and settings |

Every feature with a switch (relics, tainted mods, the Tainted Transmuter, the Mod Infuser, Cursing potions and
arrows) also hides its items from the creative menu and JEI while it's off.

### Drop sources in the config

Each rarity's `sources` list takes lines like these:

```
"mob zombie funkysenchants:infecting_aspect"           a mob (vanilla id, or a full id like othermod:ghoul)
"loot chests/end_city_treasure funkysenchants:summoner" a loot table: every table whose path contains this
"mob ghast minecraft:flame 0.15"                        with its own chance instead of the rarity's
"mob stray minecraft:power 0.075 looting"               with its own chance, and Looting still raising it
"mob husk minecraft:smite no_looting"                   the rarity's chance, without the Looting bonus
```

Without a chance, a drop uses its rarity's chance: the chest chance for tables under `chests/`, the other chance for
mobs, fishing, bartering and the rest. A mod listed under a rarity takes that rarity. `mods.drops.extra` takes
lines for any mod without changing its rarity.

### Rarity

A mod's rarity decides its card's look, how likely the Remnant is to hand it out, and for other mods' enchantments,
how often they turn up in the fallback chests. It's worked out in this order:

1. A line in `mods.rarity.overrides`: `"othermod:frenzy legendary"`
2. The rarity whose drop list (in the config or a `mod_drops` file) holds the mod
3. For other mods' enchantments, `mods.rarity.other_mods` (epic by default). Curses are always curses

## Data pack files

### `data/<ns>/enchantment/<name>.json`: a new enchantment

A vanilla 1.21.1 data-driven enchantment. Its `effects` decide what the mod does (attributes, damage, protection,
mining speed, effects on hit and so on; see the Minecraft wiki's "Enchantment definition" page), and
`supported_items` decides what gear it goes on. See `example_datapack/data/examplepack/enchantment/gem_guard.json`.

It isn't offered by the enchanting table unless you add it to the `#minecraft:in_enchanting_table` tag.

### `data/<ns>/enchant_mods/<name>.json`: mod settings

```json
{
  "enchantment": "examplepack:gem_guard",
  "max_level": 2,
  "drain": 6,
  "drainPerLevel": 2,
  "incompatible": ["minecraft:protection"],
  "description": ["A cut gem set into armor, adding 2 armor per level."]
}
```

| Field | Meaning |
|---|---|
| `enchantment` | The enchantment these settings are for. Required |
| `max_level` | Highest level the mod reaches. 0 (default) uses the enchantment's own |
| `drain`, `drainPerLevel` | Mod points it drains at level I, and for each level above |
| `incompatible` | Enchantments it can't share gear with (works both ways) |
| `description` | The lines on its mod card |
| `book_description` | Whether the card may show the enchantment's book description instead (the `enchantment.<ns>.<name>.desc` lang key, which Enchantment Descriptions and many mods provide). `true` by default; see `mods.card_descriptions` |
| `overlays` | Extra textures drawn on the card, e.g. `[{"texture": "mypack:textures/gui/gem.png", "width": 16, "height": 16, "x": 50, "y": 40, "min_level": 2}]`. `x` and `y` are from the card's top left; `min_level` (1 by default) is the lowest level it shows at |

The mod's name is the enchantment's own (its `description` in the enchantment file, usually a lang key).

#### Changing a built-in mod

A file for one of Funky's mods, a vanilla one or another mod's replaces its settings. Name the file after the
enchantment in your own namespace, or override Funky's file at the same path
(`data/funkysenchants/enchant_mods/<name>.json`) to replace it outright. For example, to let Sharpness go to level
VI and drain less:

```json
{
  "enchantment": "minecraft:sharpness",
  "max_level": 6,
  "drain": 8,
  "drainPerLevel": 2,
  "incompatible": ["minecraft:smite", "minecraft:bane_of_arthropods"]
}
```

Drains are also in the config (`mods.mod_drain`), and for any mod listed there (Funky's, vanilla's, and other mods'
that were installed when the config was made) the config's value is the one used. Gear a mod goes on
is the enchantment's `supported_items`, so change that by overriding the enchantment file or the tag it uses.

### `data/<ns>/item_mods/<name>.json`: any item as a mod

```json
{
  "item": "minecraft:diamond",
  "enchantment": "examplepack:gem_guard",
  "level": 1,
  "grindable": true
}
```

| Field | Meaning |
|---|---|
| `item` | An item id, or `#namespace:tag` for every item in a tag |
| `components` | Optional. Only items with exactly these components count, e.g. `{"minecraft:custom_data": {"cut": true}}`; without it, every such item does. When several files match an item, one with components wins |
| `enchantment` | The mod it installs as |
| `level` | Its level, 1 by default |
| `grindable` | Whether a grindstone grinds it off (destroying it), as it does other mods in unbound slots. `false` and it stays installed, like a tainted mod, and gear holding it can't be the bottom item of a grindstone repair. `true` by default |

The item goes straight into a modding bench slot and is installed as that mod, by the bench's usual rules (the gear
must take the enchantment, mod points, incompatibilities). Taken out, or dropped when the gear breaks, it's the same item
again. Its tooltip says "Installs as a mod"; what the mod does is for the item's own tooltip to say (KubeJS: `.tooltip(...)`). Installed, it's listed on the gear and its card under the enchantment's name, so give the enchantment the item's name (here, "Cut Diamond") to have the gear list the item. Different items can install the same mod at different levels (the
example's emerald gives level II).

There are three ways to choose which items count:

| You want | Use |
|---|---|
| Every diamond | `"item": "minecraft:diamond"` |
| Only some diamonds, marked as special | `"item"` plus `"components"`, and hand the marked ones out by recipe, loot or quest |
| A separate item of its own | Register it with KubeJS (data packs can't add items), then name it in `"item"`. See `kubejs/startup_scripts/cut_diamond.js`, which makes `kubejs:cut_diamond` with the diamond texture, and the example pack's `item_mods/cut_diamond.json` |

### Recipes and drops for item mods

Funky's handles the mod side only. Making and finding the items themselves is left to the tools modpacks already use:

| For | Use |
|---|---|
| Recipes | A data pack's `data/<ns>/recipe/` files, or KubeJS's `ServerEvents.recipes` (see `kubejs/server_scripts/cut_diamond_recipe.js`) |
| Drops from mobs, chests, fishing | A data pack's loot tables or global loot modifiers, or a loot mod such as LootJS |
| Quest rewards | A quest mod such as FTB Quests |

`mod_drops` (below) drops mod cards, not items.

### `data/<ns>/mod_drops/<name>.json`: drops

```json
{
  "tier": "epic",
  "drops": [
    { "loot": "chests/abandoned_mineshaft", "enchantment": "examplepack:gem_guard" },
    { "mob": "minecraft:drowned", "enchantment": "examplepack:gem_guard", "chance": 0.01 }
  ]
}
```

`tier` is `common`, `epic` or `legendary`, and also sets the mod's rarity. Each drop has either `mob` (an entity id)
or `loot` (part of a loot table path: it matches every table whose path contains it). `chance` is optional; without it
the tier's chance from the config is used (its chest chance for tables under `chests/`).

The same drops can be added in the config instead, under Mods → Mod Drops.

## Guide book entries

The guide reads resource packs, so a pack can add entries to it. Put them in
`assets/funkysenchants/patchouli_books/guide/en_us/entries/mods/` (or `curses/`, `misc/`), as
`example_resourcepack` does. These page types draw pages the way the built-in entries do:

| Page type | Fields | Shows |
|---|---|---|
| `funkysenchants:mod_card` | `enchantment`, `special` (leave `""`) | The mod's card |
| `funkysenchants:summary_equips` | `title`, `text` (lines split by `\|`), `items` (leave `""`) | A bulleted page, e.g. "Effects" |
| `funkysenchants:equips_<N>` | `item0` … `item<N-1>` | An "Equips To" grid. N is 1–8, 10, 12, 13, 17 or 21–24 |
| `funkysenchants:acquisition` | `text` (lines split by `\|`) | An "Acquisition" page |

Patchouli's own page types (`patchouli:spotlight`, `patchouli:text`, `patchouli:crafting` and so on) work too. The
built-in entries sort by `sortnum`: common mods from 0, epic from 100, legendary from 200.

## KubeJS

With KubeJS installed, scripts get the `FunkysEnchants` binding (the `FunkysEnchantsApi` class):

| Method | Returns |
|---|---|
| `isModdable(item)` | Whether the item takes mods |
| `getInstalledMods(gear)` | The installed mods, one per slot |
| `getModLevel(gear, 'ns:id')`, `hasMod(gear, 'ns:id')` | A mod's level on the gear, after tainted penalties |
| `getModPointCapacity(gear)`, `getModPointsUsed(gear)` | Mod points |
| `installMod(player, gear, mod)` | A copy of the gear with the mod installed by the bench's rules, or empty |
| `createMod('ns:id', level)` | A mod item (a book while mods are books) |
| `isMod(item)`, `getModEnchantment(item)`, `getModLevelOf(item)`, `getModDrain(item)` | About a mod, a book standing for one, or an item mod |
| `isModEnabled('ns:id')` | Whether a mod is switched on in the config |
| `isTaintedMod(item)` | Whether it's a tainted mod |
| `isItemMod(item)`, `getItemModSource(installedMod)` | Item mods |

Funky's events are NeoForge events, in `net.funky_nightshade.funkysenchants.api.event`. Listen with
`NativeEvents.onEvent` in a startup script:

| Event | When | Cancellable |
|---|---|---|
| `ModInstallEvent$Pre` / `$Post` | A mod going into gear | Pre |
| `ModRemoveEvent$Pre` / `$Post` | A mod coming out | Pre |
| `ModDrainEvent` | Working out a mod's drain, which listeners can change | No |

Java mods can use `FunkysEnchantsApi` and the events directly.

## Item tags

Funky's own item tags, all under `data/funkysenchants/tags/item/`. Add to them (`"replace": false`) to bring other
mods' items in.

| Tag | Controls |
|---|---|
| `enchantable/<mod>` (`capacity`, `coating`, `containment`, `endbound`, `stowing`, `suction`, `thorns`, `experience_distillation`, `chest_or_elytra`, and the curses `curse_of_disorder`, `curse_of_duplication`, `curse_of_eviction`) | What gear that mod goes on |
| `melee_weapons` | Gear for melee-only mods (Backstabber, Defuser, Laundry Day, the aspect mods, Curse of Duplication) |
| `weapons` | Gear for mods that work on any weapon, bows and crossbows included (Gambler, Experienced Hunter, Experience Distillation, Curse of Affiliation) |
| `tools_and_weapons` | Gear for Curse of Clumsiness |
| `repairable` | What Reconstruction can repair |
| `fishing_junk` | Catches Live Reel may turn into a drowned |
| `tainted/<gear>` (`swords`, `pickaxes`, `axes`, `shovels`, `hoes`, `helmets`, `chestplates`, `leggings`, `boots`, `bows`, `crossbows`, `tridents`, `maces`, `shields`, `elytra`, `fishing_rods`) | Which gear a tainted mod made for that kind fits (see `mods.tainted.targets`) |

Mods for vanilla enchantments use vanilla's tags (`#minecraft:enchantable/sword` and so on), which most mods already
put their gear in. Gear built on a vanilla class (a modded bow, elytra or shield) takes the same mods as the vanilla
item even without tags. Shulker boxes and horse armor are handled in code.

## Compatibility

| With | Notes |
|---|---|
| Mods that only add enchantments | Work: their enchantments become mods automatically. Tested: Sapphic's Enchantments, Enchantments Reforged, Enchants: Vanilla, Nanoh's Additional Enchants, NeoEnchant+ |
| Enchanting overhauls (Apotheosis and the like) | Overlap: Funky's replaces enchanted books, the enchanting table's role and enchanting gear in general. Pick one; `vanilla_enchanting` can give the enchanting table and books back some of their vanilla role, but the two systems aren't designed to run together |
| Enchantment Descriptions | Supported: its descriptions are shown on mod cards by default (`mods.card_descriptions`) |
| Packs that want enchanted books kept | Turn on `vanilla_enchanting.mods_as_enchanted_books`: every mod looks and works as an enchanted book, and the separate vanilla enchantments tab goes away |
| JEI | Shows where mods drop and how Mob Essences are captured, plus Funky's crafting recipes; switched-off features' items are hidden |
| Jade, Patchouli | Optional; the guide book needs Patchouli |

## Multiplayer

The server decides everything. Its config is sent to players as they join, and `enchant_mods`, `mod_drops` and
`item_mods` files are sent on joining and after every `/reload`, so clients draw the same cards, drains and item mods
without having the data pack themselves. Resource pack parts (names, guide entries, card overlay textures) do need to
be on each client, through the pack or a server resource pack.
