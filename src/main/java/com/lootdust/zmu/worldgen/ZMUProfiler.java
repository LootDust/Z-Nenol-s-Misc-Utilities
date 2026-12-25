package com.lootdust.zmu.worldgen;

import com.lootdust.zmu.ZMUMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

/**
 * L1 worldgen profiler: wall-clock time of each {@link RockBandCarver#carve} call, grouped by the
 * configured-carver registry id (e.g. {@code tlhworld:rock_band_ore_iron_minecraft_granite_comp})
 * and shape. Enabled by {@code debug.worldgen_timing} in {@code zmu-common.toml}.
 *
 * <p>This is deliberately cheap: one {@code System.nanoTime()} pair per carve call and three
 * {@link LongAdder}/{@link LongAccumulator} updates. Nothing is allocated per sample. When the
 * switch is off the carver takes the old code path with one boolean check.</p>
 *
 * <p>Stats are in-memory only (cleared by {@code /zmu profiler reset} or restart).</p>
 */
public final class ZMUProfiler {
    private static final Map<String, Stat> STATS = new ConcurrentHashMap<>();
    private static volatile Map<RockBandConfiguration, String> idByConfig;
    private static final Object ID_LOCK = new Object();

    // ---- L2: chunk-status stage timings (fed by the VanillaChunkStepMixin) ----
    private static final Map<Long, StageAccumulator> STAGES_BY_CHUNK = new ConcurrentHashMap<>();
    private static final Map<String, LongAdder> STAGE_TOTAL_NANOS = new ConcurrentHashMap<>();
    private static final Map<String, LongAdder> STAGE_COUNTS = new ConcurrentHashMap<>();
    private static final List<Long> COMPLETED_CHUNK_TOTALS = Collections.synchronizedList(new ArrayList<>());
    private static final int MAX_COMPLETED_SAMPLES = 4096;

    private ZMUProfiler() {
    }

    public static boolean enabled() {
        return ZMUWorldgen.debugTimingEnabled();
    }

    /** Called by the carver after a timed carve call. */
    public static void record(RockBandConfiguration config, long nanos) {
        String shape = config.shape.name().toLowerCase(Locale.ROOT);
        Stat stat = STATS.computeIfAbsent(idOf(config), k -> new Stat(shape));
        stat.calls.increment();
        stat.nanos.add(nanos);
        stat.maxNanos.accumulate(nanos);
    }

    public static void reset() {
        STATS.clear();
        STAGES_BY_CHUNK.clear();
        STAGE_TOTAL_NANOS.clear();
        STAGE_COUNTS.clear();
        COMPLETED_CHUNK_TOTALS.clear();
    }

    /** Called by the ChunkStep mixin when a stage's future completes. */
    public static void recordStage(long chunkKey, String stage, boolean finalStage, long nanos) {
        StageAccumulator acc = STAGES_BY_CHUNK.computeIfAbsent(chunkKey, k -> new StageAccumulator());
        synchronized (acc) {
            acc.totalNanos += nanos;
        }
        STAGE_TOTAL_NANOS.computeIfAbsent(stage, k -> new LongAdder()).add(nanos);
        STAGE_COUNTS.computeIfAbsent(stage, k -> new LongAdder()).increment();
        if (finalStage) {
            StageAccumulator done = STAGES_BY_CHUNK.remove(chunkKey);
            if (done != null) {
                synchronized (done) {
                    COMPLETED_CHUNK_TOTALS.add(done.totalNanos);
                }
                if (COMPLETED_CHUNK_TOTALS.size() > MAX_COMPLETED_SAMPLES) {
                    COMPLETED_CHUNK_TOTALS.remove(0);
                }
            }
        }
    }

    public record StageRow(String name, long calls, long totalNanos) {
        public double averageNanos() {
            return calls == 0 ? 0.0 : (double) totalNanos / calls;
        }
    }

    public static List<StageRow> stageSnapshot() {
        List<StageRow> rows = new ArrayList<>();
        for (String name : STAGE_COUNTS.keySet()) {
            rows.add(new StageRow(name, STAGE_COUNTS.get(name).sum(), STAGE_TOTAL_NANOS.get(name).sum()));
        }
        rows.sort(Comparator.comparingLong(StageRow::totalNanos).reversed());
        return rows;
    }

    public static long[] completedChunkTotals() {
        synchronized (COMPLETED_CHUNK_TOTALS) {
            long[] out = new long[COMPLETED_CHUNK_TOTALS.size()];
            for (int i = 0; i < out.length; i++) out[i] = COMPLETED_CHUNK_TOTALS.get(i);
            return out;
        }
    }

    public static List<Row> snapshot() {
        List<Row> rows = new ArrayList<>();
        STATS.forEach((id, stat) -> rows.add(new Row(id, stat.shape, stat.calls.sum(), stat.nanos.sum(), stat.maxNanos.get())));
        rows.sort(Comparator.comparingLong(Row::totalNanos).reversed());
        return rows;
    }

    private static String idOf(RockBandConfiguration config) {
        Map<RockBandConfiguration, String> map = idByConfig;
        if (map != null) {
            String id = map.get(config);
            if (id != null) return id;
        }
        synchronized (ID_LOCK) {
            map = idByConfig;
            if (map == null) {
                map = buildIdMap();
                idByConfig = map;
            }
            String id = map.get(config);
            if (id != null) return id;
        }
        // Registry lookup missed (e.g. config not registered or server not available) -> readable fallback.
        return "rock_band{shape=" + config.shape.name().toLowerCase(Locale.ROOT)
                + ",seed=" + config.seed + ",threshold=" + config.threshold
                + ",y=" + config.minY + ".." + config.maxY + "}";
    }

    private static Map<RockBandConfiguration, String> buildIdMap() {
        Map<RockBandConfiguration, String> out = new IdentityHashMap<>();
        try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) return out;
            Registry<ConfiguredWorldCarver<?>> registry =
                    server.registryAccess().registryOrThrow(Registries.CONFIGURED_CARVER);
            for (Map.Entry<ResourceKey<ConfiguredWorldCarver<?>>, ConfiguredWorldCarver<?>> e : registry.entrySet()) {
                Object cfg = e.getValue().config();
                if (cfg instanceof RockBandConfiguration rockBand) {
                    out.put(rockBand, e.getKey().location().toString());
                }
            }
        } catch (Throwable t) {
            ZMUMod.LOGGER.warn("ZMU profiler: unable to build configured-carver id map; using fallback names.", t);
        }
        return out;
    }

    public record Row(String id, String shape, long calls, long totalNanos, long maxNanos) {
        public double averageNanos() {
            return calls == 0 ? 0.0 : (double) totalNanos / calls;
        }
    }

    private static final class Stat {
        final String shape;
        final LongAdder calls = new LongAdder();
        final LongAdder nanos = new LongAdder();
        final LongAccumulator maxNanos = new LongAccumulator(Long::max, 0L);

        Stat(String shape) {
            this.shape = shape;
        }
    }

    private static final class StageAccumulator {
        long totalNanos;
    }
}
