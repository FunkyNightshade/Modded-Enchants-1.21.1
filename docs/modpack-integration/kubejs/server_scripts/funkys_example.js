// The FunkysEnchants binding: see FunkysEnchantsApi for everything it offers.

// Right-click with gear to see its mods
ItemEvents.rightClicked(event => {
  const gear = event.item
  if (!FunkysEnchants.isModdable(gear)) return
  const used = FunkysEnchants.getModPointsUsed(gear)
  const capacity = FunkysEnchants.getModPointCapacity(gear)
  event.player.tell(`Mod points: ${used}/${capacity}, Sharpness ${FunkysEnchants.getModLevel(gear, 'minecraft:sharpness')}`)
})
