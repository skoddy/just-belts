package com.skottie.justbelts.client.dev;

import java.io.IOException;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.skottie.justbelts.JustBelts;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * Writes down what every thread is doing when the game has stood still for a while: {@code run/logs/freeze-<time>.txt}. Dev only.
 * <p>Several times in a row, which tells a loop from a thread that waits. Not through the logger, the frozen thread may hold it.
 */
final class FreezeWatch {
    private static final long FROZEN_AFTER = 8_000;
    private static final int TIMES = 3;
    private static final long BETWEEN = 4_000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");
    /** The most telling threads first. */
    private static final List<String> FIRST = List.of("Render thread", "Server thread");

    /** Of the last frame or tick. A minimized window draws nothing, a loading world does not tick. */
    private static volatile long lastSign;

    private FreezeWatch() {
    }

    static void onFrame(RenderFrameEvent.Pre event) {
        sign();
    }

    static void onClientTick(ClientTickEvent.Pre event) {
        sign();
    }

    private static void sign() {
        boolean first = lastSign == 0;
        lastSign = System.nanoTime();
        if (first) {
            Path folder = Minecraft.getInstance().gameDirectory.toPath().resolve("logs");
            Thread.ofPlatform().daemon().name("freeze-watch").start(() -> watch(folder));
        }
    }

    private static long standing() {
        return (System.nanoTime() - lastSign) / 1_000_000;
    }

    private static void watch(Path folder) {
        try {
            while (true) {
                Thread.sleep(1000);
                if (standing() >= FROZEN_AFTER) {
                    record(folder.resolve("freeze-" + LocalDateTime.now().format(TIME) + ".txt"));
                }
            }
        } catch (InterruptedException | IOException stopped) {
            JustBelts.LOGGER.warn("[freeze watch] stopped", stopped);
        }
    }

    private static void record(Path file) throws IOException, InterruptedException {
        long sign = lastSign;
        for (int time = 0; time < TIMES && lastSign == sign; time++) {
            Files.writeString(file, "=== Standing still for " + standing() / 1000 + " s\n" + threads(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Thread.sleep(BETWEEN);
        }
        while (lastSign == sign) {
            Thread.sleep(200);
        }
        Files.writeString(file, "=== Went on after " + (lastSign - sign) / 1_000_000_000 + " s\n", StandardOpenOption.APPEND);
        JustBelts.LOGGER.warn("[freeze watch] the game stood still, see {}", file);
    }

    private static String threads() {
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        StringBuilder text = new StringBuilder();
        long[] locked = bean.findDeadlockedThreads();
        if (locked != null) {
            text.append("DEADLOCK between threads ").append(Arrays.toString(locked)).append('\n');
        }
        ThreadInfo[] threads = bean.dumpAllThreads(true, true);
        Arrays.sort(threads, Comparator.comparingInt((ThreadInfo thread) -> FIRST.contains(thread.getThreadName()) ? FIRST.indexOf(thread.getThreadName()) : FIRST.size())
                .thenComparing(ThreadInfo::getThreadName));
        for (ThreadInfo thread : threads) {
            text.append('\n').append(thread.getThreadName()).append(" (").append(thread.getThreadId()).append(") ").append(thread.getThreadState())
                    .append(", CPU ").append(bean.getThreadCpuTime(thread.getThreadId()) / 1_000_000).append(" ms");
            LockInfo lock = thread.getLockInfo();
            if (lock != null) {
                text.append(", waits for ").append(lock);
                if (thread.getLockOwnerName() != null) {
                    text.append(" held by ").append(thread.getLockOwnerName());
                }
            }
            text.append('\n');
            for (StackTraceElement at : thread.getStackTrace()) {
                text.append("    ").append(at).append('\n');
            }
        }
        return text.append('\n').toString();
    }
}
