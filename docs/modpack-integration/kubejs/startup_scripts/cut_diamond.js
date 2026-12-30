// Test item for Funky's item mods: kubejs:cut_diamond, using the diamond texture
StartupEvents.registry('item', event => {
  event.create('cut_diamond')
    .displayName('Cut Diamond')
    .texture('minecraft:item/diamond')
    .glow(true)
    .tooltip(Text.gray('Set into a blade, adds 1 damage to every hit'))
})
