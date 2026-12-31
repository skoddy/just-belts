package com.skottie.justbelts.port;

/**
 * One click or turn of the mouse wheel at a stack size or an amount. The client sends the step and not the new number: on a server
 * it may not have seen the last ones yet, and steps would get lost.
 */
public enum AmountStep {
    MORE, LESS,
    /** To the next multiple of the stack. */
    STACK_MORE, STACK_LESS,
    MOST, LEAST;

    /** @param most the highest amount, the lowest is 1 */
    public int from(int now, int stack, int most) {
        int next = switch (this) {
            case MORE -> now + 1;
            case LESS -> now - 1;
            case STACK_MORE -> (now / stack + 1) * stack;
            case STACK_LESS -> ((now + stack - 1) / stack - 1) * stack;
            case MOST -> most;
            case LEAST -> 1;
        };
        return Math.clamp(next, 1, most);
    }
}
