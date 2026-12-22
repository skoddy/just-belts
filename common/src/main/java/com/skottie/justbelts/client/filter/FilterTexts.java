package com.skottie.justbelts.client.filter;

import com.skottie.justbelts.filter.FilterKeys;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class FilterTexts {
    private FilterTexts() {
    }

    public static MutableComponent text(String key, Object... arguments) {
        return Component.translatable(FilterKeys.key(key), arguments);
    }
}
