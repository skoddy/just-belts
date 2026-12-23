package com.skottie.linecore;

/**
 * Decides whether a filter accepts a cargo ({@link BeltGraph#setCargoMatcher}). Called for every package at a filtered
 * junction, so it has to be fast.
 */
@FunctionalInterface
public interface CargoMatcher {
    boolean matches(int filter, int cargo);
}
