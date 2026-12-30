package net.funky_nightshade.funkysenchants.compat.kubejs;

import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.BindingRegistry;
import net.funky_nightshade.funkysenchants.api.FunkysEnchantsApi;

/**
 * KubeJS support, loaded only by KubeJS (named in kubejs.plugins.txt): scripts get {@link FunkysEnchantsApi} as the
 * {@code FunkysEnchants} binding, e.g. {@code FunkysEnchants.getModLevel(item, 'funkysenchants:homing')}.
 */
public class FunkysKubeJSPlugin implements KubeJSPlugin {
    @Override
    public void registerBindings(BindingRegistry bindings) {
        bindings.add("FunkysEnchants", FunkysEnchantsApi.class);
    }
}
