package com.lootdust.zmu.command;

import com.lootdust.zmu.worldgen.ZMUProfiler;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.Locale;
import java.util.Arrays;

/** {@code /zmu profiler [report|reset]} — worldgen profiler control. */
public final class ZMUCommands {
    private static final int REPORT_LIMIT = 30;

    private ZMUCommands() {
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("zmu")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("profiler")
                        .executes(ctx -> report(ctx.getSource()))
                        .then(Commands.literal("report").executes(ctx -> report(ctx.getSource())))
                        .then(Commands.literal("reset").executes(ctx -> reset(ctx.getSource())))));
    }

    private static int report(CommandSourceStack source) {
        boolean enabled = ZMUProfiler.enabled();
        if (!enabled) {
            source.sendSuccess(() -> Component.literal(
                    "ZMU worldgen timing is OFF. Set [debug] worldgen_timing = true in config/zmu-common.toml, then restart."), false);
        }
        List<ZMUProfiler.Row> rows = ZMUProfiler.snapshot();
        if (rows.isEmpty()) {
            source.sendSuccess(() -> Component.literal("ZMU profiler: no samples yet."), false);
            return 0;
        }
        long calls = 0, total = 0;
        for (ZMUProfiler.Row row : rows) {
            calls += row.calls();
            total += row.totalNanos();
        }
        final int n = rows.size();
        final long allCalls = calls;
        final long allNanos = total;
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "ZMU L1 profile: %d ids, %d calls, total %.1f ms, avg %.3f ms/call",
                n, allCalls, allNanos / 1_000_000.0, allCalls == 0 ? 0.0 : allNanos / 1_000_000.0 / allCalls)), false);
        int shown = Math.min(REPORT_LIMIT, rows.size());
        for (int i = 0; i < shown; i++) {
            ZMUProfiler.Row row = rows.get(i);
            String line = String.format(Locale.ROOT,
                    "%2d. %s [%s] calls=%d total=%.1fms avg=%.3fms max=%.3fms",
                    i + 1, row.id(), row.shape(), row.calls(),
                    row.totalNanos() / 1_000_000.0, row.averageNanos() / 1_000_000.0, row.maxNanos() / 1_000_000.0);
            source.sendSuccess(() -> Component.literal(line), false);
        }
        if (rows.size() > shown) {
            source.sendSuccess(() -> Component.literal("... " + (rows.size() - shown) + " more ids (showing top " + shown + " by total time)"), false);
        }

        long[] totals = ZMUProfiler.completedChunkTotals();
        List<ZMUProfiler.StageRow> stages = ZMUProfiler.stageSnapshot();
        if (totals.length > 0) {
            long[] sorted = totals.clone();
            Arrays.sort(sorted);
            long sum = 0;
            for (long v : sorted) sum += v;
            final int nChunks = sorted.length;
            final double avgChunk = sum / 1_000_000.0 / nChunks;
            final double medChunk = sorted[nChunks / 2] / 1_000_000.0;
            final double p95Chunk = sorted[Math.min(nChunks - 1, (int) Math.ceil(nChunks * 0.95) - 1)] / 1_000_000.0;
            final double p99Chunk = sorted[Math.min(nChunks - 1, (int) Math.ceil(nChunks * 0.99) - 1)] / 1_000_000.0;
            source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                    "ZMU L2 chunk stages: %d completed, avg total %.1fms, median %.1fms, p95 %.1fms, p99 %.1fms",
                    nChunks, avgChunk, medChunk, p95Chunk, p99Chunk)), false);
        } else if (!stages.isEmpty()) {
            source.sendSuccess(() -> Component.literal("ZMU L2: stages recorded but no completed FULL chunk sample yet."), false);
        } else {
            source.sendSuccess(() -> Component.literal("ZMU L2: no stage samples (requires mixin.vanilla.chunk_status_timing=true + restart, and debug.worldgen_timing=true)."), false);
        }
        for (ZMUProfiler.StageRow row : stages) {
            String line = String.format(Locale.ROOT, "  %s: calls=%d total=%.1fms avg=%.3fms",
                    row.name(), row.calls(), row.totalNanos() / 1_000_000.0, row.averageNanos() / 1_000_000.0);
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return rows.size();
    }

    private static int reset(CommandSourceStack source) {
        int n = ZMUProfiler.snapshot().size();
        ZMUProfiler.reset();
        source.sendSuccess(() -> Component.literal("ZMU profiler: cleared " + n + " ids."), false);
        return n;
    }
}
