// Funky's events are plain NeoForge events, so KubeJS listens to them with NativeEvents.
// Startup scripts are the place for these: they're registered once and not reloaded.

// Refuse Homing on anything but a crossbow
NativeEvents.onEvent('net.funky_nightshade.funkysenchants.api.event.ModInstallEvent$Pre', event => {
  if (FunkysEnchants.getModEnchantment(event.mod) === 'funkysenchants:homing' && event.gear.id !== 'minecraft:crossbow') {
    event.setCanceled(true)
  }
})
