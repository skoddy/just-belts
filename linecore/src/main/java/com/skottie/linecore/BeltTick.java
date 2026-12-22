package com.skottie.linecore;

import java.util.List;

/**
 * Changes in a {@link BeltGraph} since the last call.
 * @param events   events of watched lines
 * @param changed  segments that have to be sent in full, including their events
 * @param gone     removed segments
 * @param reshaped true if segments or their cells may have changed
 */
public record BeltTick(List<Events> events, int[] changed, int[] gone, boolean reshaped) {
    /**
     * Events of a segment in the format of {@link BeltEvents}.
     * @param before applied before the line moves
     * @param after  applied after the line moved
     */
    public record Events(int segment, int[] before, int[] after) {
    }
}
