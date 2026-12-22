package com.skottie.justbelts.registry;

import java.util.List;

/**
 * Creates all registrars. Fabric registers immediately, so the order matters: data components before items, blocks
 * before block items.
 */
public final class ModRegistries {
    private ModRegistries() {
    }

    /** Also loads the Mod* classes, which creates their registrars. */
    public static List<Registrar<?>> init() {
        return List.of(
                ModDataComponents.DATA_COMPONENTS,
                ModBlocks.BLOCKS,
                ModItems.ITEMS,
                ModMenuTypes.MENU_TYPES,
                ModCreativeTabs.CREATIVE_MODE_TABS);
    }
}
