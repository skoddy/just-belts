package com.skottie.justbelts.client.dev;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;

import com.skottie.justbelts.client.conveyor.ClientBelts;
import com.skottie.justbelts.conveyor.BeltBundlePayload;
import com.skottie.justbelts.dev.DevEnvironment;
import com.skottie.linecore.BeltPlayback;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Debug table below the F3 screen: delay and clock of the client belts, desyncs, network traffic and garbage
 * collections. Unusual values are colored. Dev only.
 */
public final class BeltStats {
    private static final int RATE_TICKS = 20;
    private static final int KILO = 1024;
    /** Rough estimate per player, not measured. */
    private static final long RATE_HIGH = 100L * KILO;
    private static final long RATE_TOO_HIGH = KILO * KILO;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int NOTE = 0xFFA8A8A8;
    private static final int WATCH = 0xFFFFC040;
    private static final int PROBLEM = 0xFFFF5050;
    /** Background, for readability. */
    private static final int PANEL = 0xA0101010;
    private static final int PANEL_MARGIN = 3;
    private static final int COLUMN_GAP = 12;
    /** Hotbar and status bars, in GUI pixels. */
    private static final int HUD_HEIGHT = 40;
    private static int rateTicks;
    private static long bytesAtRateStart;
    private static long bytesPerSecond;
    private static long collections;
    private static long collectionTime;
    private static long longestPause;
    private static long lastCollectionAt;

    private BeltStats() {
    }

    /** {@code color} applies to the value. */
    private record Row(String name, String value, String note, int color) {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        if (++rateTicks == RATE_TICKS) {
            rateTicks = 0;
            long bytes = BeltBundlePayload.BYTES_READ.get();
            bytesPerSecond = bytes - bytesAtRateStart;
            bytesAtRateStart = bytes;
        }
        long count = 0;
        long time = 0;
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            count += Math.max(0, collector.getCollectionCount());
            time += Math.max(0, collector.getCollectionTime());
        }
        if (count > collections) {
            long pause = time - collectionTime;
            longestPause = Math.max(longestPause, pause);
            lastCollectionAt = System.currentTimeMillis();
        }
        collections = count;
        collectionTime = time;
    }

    static String summary() {
        return String.format("%d ticks behind, held %d, hurried %d, desyncs %d, %d bytes/s", ClientBelts.playback().queued(), ClientBelts.playback().held(), ClientBelts.playback().hurried(), ClientBelts.desyncs(), bytesPerSecond);
    }

    private static String rate(long bytes) {
        if (bytes < KILO) {
            return bytes + " B/s";
        }
        return bytes < KILO * KILO ? String.format(Locale.ROOT, "%.1f KB/s", bytes / (double) KILO)
                : String.format(Locale.ROOT, "%.1f MB/s", bytes / (double) (KILO * KILO));
    }

    private static String lastCollection() {
        return lastCollectionAt == 0 ? "none yet" : (System.currentTimeMillis() - lastCollectionAt) / 1000 + " s ago";
    }

    private static List<Row> rows() {
        int behind = ClientBelts.playback().queued();
        boolean behindRight = behind >= BeltPlayback.FEWEST_QUEUED && behind <= BeltPlayback.MOST_QUEUED;
        Row delay = ClientBelts.playback().running()
                ? new Row("Delay", behind + " ticks", String.format("behind the server, %d to %d is right", BeltPlayback.FEWEST_QUEUED, BeltPlayback.MOST_QUEUED),
                        behindRight ? TEXT : WATCH)
                : new Row("Delay", "paused", "no belts in this level, nothing to follow", TEXT);
        return List.of(
                delay,
                new Row("Waited", ClientBelts.playback().held() + " ticks", "for data that came late, since the game started", TEXT),
                new Row("Caught up", ClientBelts.playback().hurried() + " ticks", "at double speed or at once after falling behind, since the game started", TEXT),
                new Row("Out of sync", ClientBelts.desyncs() + " segments", "client and server disagreed, must stay 0", ClientBelts.desyncs() == 0 ? TEXT : PROBLEM),
                new Row("Network", rate(bytesPerSecond), "belt data from the server, fine below 100 KB/s",
                        bytesPerSecond < RATE_HIGH ? TEXT : bytesPerSecond < RATE_TOO_HIGH ? WATCH : PROBLEM),
                new Row("Followed", ClientBelts.replica().segments() + " segments", ClientBelts.replica().cargo() + " packages on the belts near you", TEXT),
                new Row("Memory cleanup", collections + " runs", String.format("Java's GC, longest pause %d ms, last %s", longestPause, lastCollection()), TEXT));
    }

    public static void onRenderGui(RenderGuiLayerEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!event.getName().equals(VanillaGuiLayers.CROSSHAIR) || !minecraft.getDebugOverlay().showDebugScreen() || !DevEnvironment.isActive()) {
            return;
        }
        List<Row> rows = rows();
        Font font = minecraft.font;
        int valueX = 4 + rows.stream().mapToInt(row -> font.width(row.name())).max().orElse(0) + COLUMN_GAP;
        int noteX = valueX + rows.stream().mapToInt(row -> font.width(row.value())).max().orElse(0) + COLUMN_GAP;
        // bottom left at half size, above the hotbar
        var graphics = event.getGuiGraphics();
        graphics.pose().pushMatrix();
        graphics.pose().scale(0.5F, 0.5F);
        int y = (graphics.guiHeight() - HUD_HEIGHT) * 2 - (rows.size() + 1) * (font.lineHeight + 1);
        int right = noteX + rows.stream().mapToInt(row -> font.width(row.note())).max().orElse(0);
        graphics.fill(4 - PANEL_MARGIN, y - PANEL_MARGIN, right + PANEL_MARGIN, y + (rows.size() + 1) * (font.lineHeight + 1) + PANEL_MARGIN, PANEL);
        graphics.text(font, "Belts on this client", 4, y, TEXT, true);
        for (Row row : rows) {
            y += font.lineHeight + 1;
            graphics.text(font, row.name(), 4, y, NOTE, true);
            graphics.text(font, row.value(), valueX, y, row.color(), true);
            graphics.text(font, row.note(), noteX, y, NOTE, true);
        }
        graphics.pose().popMatrix();
    }
}
