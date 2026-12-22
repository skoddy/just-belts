package com.skottie.justbelts.platform;

import java.util.ServiceLoader;

/**
 * Loads loader-specific implementations through {@link ServiceLoader}. They are listed in {@code META-INF/services} of
 * each loader module.
 */
public final class Services {
    private Services() {
    }

    public static <T> T load(Class<T> type) {
        return ServiceLoader.load(type, Services.class.getClassLoader()).findFirst()
                .orElseThrow(() -> new IllegalStateException("No implementation of " + type.getName() + " for this loader"));
    }
}
