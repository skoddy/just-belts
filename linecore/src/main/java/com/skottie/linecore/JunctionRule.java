package com.skottie.linecore;

/** How a junction shares out its packages. */
public enum JunctionRule {
    /** Inputs take turns, outputs take turns. */
    BALANCE,
    /** One side goes first, the others get what it leaves. */
    PRIORITY,
    /** Two lanes that never mix. */
    CROSSING
}
