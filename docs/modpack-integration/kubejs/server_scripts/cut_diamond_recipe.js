// A recipe for the Cut Diamond. Drops of items (rather than mods) are the job of loot tables: a data pack, or
// a loot mod such as LootJS.
ServerEvents.recipes(event => {
  event.shapeless('kubejs:cut_diamond', ['minecraft:diamond', 'minecraft:amethyst_shard'])
})
