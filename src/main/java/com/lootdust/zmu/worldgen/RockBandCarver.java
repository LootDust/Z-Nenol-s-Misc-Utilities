package com.lootdust.zmu.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.function.Function;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * A {@code WorldCarver} that paints 3D rock bodies instead of carving air.
 *
 * <p>Registered as {@code zmu:rock_band}. It samples one 3D {@link NormalNoise} on a coarse lattice,
 * tests lattice cells first (so most of the volume is skipped cheaply), and only descends to the
 * blocks inside cells that can contain a body. The noise field is global, so every chunk handles
 * only itself; the 288 other candidates of {@code applyCarvers}' 17x17 loop are skipped.</p>
 *
 * <p>Blocks are written with {@code chunk.setBlockState(pos, state, false)} (no neighbour updates),
 * exactly like vanilla {@code WorldCarver.carveBlock}. Whether a block is replaced is decided by
 * the configured vanilla {@code RuleTest}+{@code BlockState} targets — the same codec used by
 * vanilla ore features.</p>
 */
public class RockBandCarver extends WorldCarver<RockBandConfiguration> {
    public RockBandCarver(Codec<RockBandConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean isStartChunk(RockBandConfiguration config, RandomSource random) {
        return ZMUWorldgen.rockBandEnabled();
    }

    @Override
    public boolean carve(CarvingContext context, RockBandConfiguration config, ChunkAccess chunk,
                         Function<BlockPos, Holder<Biome>> biomeAccessor, RandomSource random,
                         Aquifer aquifer, ChunkPos chunkPos, CarvingMask carvingMask) {
        // The noise field is global, so the chunk itself is enough: skip the other 288 neighbours.
        if (!chunkPos.equals(chunk.getPos())) return false;
        if (!ZMUProfiler.enabled()) {
            return carveInternal(context, config, chunk, biomeAccessor, random, aquifer, chunkPos, carvingMask);
        }
        long startNs = System.nanoTime();
        try {
            return carveInternal(context, config, chunk, biomeAccessor, random, aquifer, chunkPos, carvingMask);
        } finally {
            ZMUProfiler.record(config, System.nanoTime() - startNs);
        }
    }

    private boolean carveInternal(CarvingContext context, RockBandConfiguration config, ChunkAccess chunk,
                                  Function<BlockPos, Holder<Biome>> biomeAccessor, RandomSource random,
                                  Aquifer aquifer, ChunkPos chunkPos, CarvingMask carvingMask) {
        // The noise field is global, so the chunk itself is enough: skip the other 288 neighbours.
        if (!chunkPos.equals(chunk.getPos())) return false;
        if (!ZMUWorldgen.rockBandEnabled() || config.targets.isEmpty()) return false;

        int worldMin = context.getMinGenY();
        int worldMax = worldMin + context.getGenDepth() - 1;
        int minY = Math.max(config.minY, worldMin + 1);
        int maxY = Math.min(config.maxY, worldMax);
        if (maxY < minY) return false;

        HolderSet<Biome> biomeFilter = config.biomes.orElse(null);
        if (biomeFilter != null && !chunkHasAllowedBiome(chunk, chunkPos, minY, maxY, biomeFilter)) {
            return false;
        }

        // sample_step must divide 16 (1, 2, 4, 8 or 16); otherwise fall back to 4.
        int step = config.sampleStep;
        if (step <= 0 || 16 % step != 0) step = 4;

        int cellsXZ = 16 / step;
        int cellsY = (maxY - minY) / step + 1;
        int nx = cellsXZ + 1;
        int ny = cellsY + 1;
        int nz = nx;

        NormalNoise noise = config.noise();
        boolean sheet = config.shape == RockBandConfiguration.Shape.SHEET;
        boolean vein = config.shape == RockBandConfiguration.Shape.VEIN;
        NormalNoise noise2 = vein ? config.noise2() : null;
        NormalNoise maskNoise = vein ? config.maskNoise() : null;
        boolean hasMask = maskNoise != null;
        double xzScale = config.xzScale;
        double yScale = config.yScale;
        // ChunkAccess.getNoiseBiome(x, y, z) expects quart coordinates inside this chunk (it indexes
        // with x & 3 / z & 3). A lattice point at minX + 16 (the upper corner of the last cell) is
        // outside the chunk, so it must never be passed to getNoiseBiome. The lattice values are
        // always real noise samples (a NaN corner would poison a whole trilinear cell).
        // Instead, a coarse biome test is only done per cell when the cell is exactly one quart
        // column wide and aligned (step == 4 and minY % 4 == 0); it then uses the cell's own
        // in-chunk block position. The exact per-block test below guards every written position.
        boolean cellBiomeCheck = biomeFilter != null && step == 4 && (minY & 3) == 0;
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();

        // v0.32: per-thread, per-chunk field cache keyed by the actual noise parameters + seed + grid.
        // Rock-band configs that happen to sample the same field (e.g. the host sub-bands of one ore,
        // which all share seed/noise) now pay the lattice sampling once instead of once per carver.
        // This is generic (no data-pack knowledge): a cache miss just samples normally.
        ChunkFieldCache fieldCache = fieldCacheFor(chunkPos);
        FieldKey key1 = new FieldKey(config.noiseParameters.firstOctave(), config.noiseParameters.amplitudes().toString(),
                config.seed, config.xzScale, config.yScale, step, minY, maxY);
        double[][][] lattice = cachedField(fieldCache, key1, noise, nx, ny, nz, minX, minY, minZ, step, xzScale, yScale);
        // v0.33: the 2nd and mask fields are sampled lazily, corner by corner. A cell only needs
        // them after the 1st field's corner range straddles (-threshold, threshold) (the 2nd field)
        // or after both fields pass (the mask). In a typical vein chunk most cells fail already at
        // the 1st field, so sampling those two full lattices upfront wasted most of their work.
        // Values (and their coordinates/formula) are exactly the same as cachedField would produce.
        LazyField lattice2 = null;
        LazyField lattice3 = null;
        if (vein) {
            FieldKey key2 = new FieldKey(config.noiseParameters.firstOctave(), config.noiseParameters.amplitudes().toString(),
                    config.secondSeed(), config.xzScale, config.yScale, step, minY, maxY);
            lattice2 = lazyField(fieldCache, key2, noise2, nx, ny, nz, minX, minY, minZ, step, xzScale, yScale);
            if (hasMask) {
                NormalNoise.NoiseParameters maskParams = config.maskNoiseParameters.orElseThrow();
                FieldKey key3 = new FieldKey(maskParams.firstOctave(), maskParams.amplitudes().toString(),
                        config.maskSeedValue(), config.xzScale, config.yScale, step, minY, maxY);
                lattice3 = lazyField(fieldCache, key3, maskNoise, nx, ny, nz, minX, minY, minZ, step, xzScale, yScale);
            }
        }

        float threshold = config.threshold;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean changed = false;

        for (int ix = 0; ix < cellsXZ; ix++) {
            for (int iz = 0; iz < cellsXZ; iz++) {
                for (int iy = 0; iy < cellsY; iy++) {
                    int baseX = minX + ix * step;
                    int baseZ = minZ + iz * step;
                    int baseY = minY + iy * step;
                    if (cellBiomeCheck
                            && !biomeFilter.contains(chunk.getNoiseBiome(baseX >> 2, baseY >> 2, baseZ >> 2))) {
                        continue;
                    }
                    double min = Double.POSITIVE_INFINITY;
                    double max = Double.NEGATIVE_INFINITY;
                    for (int dx = 0; dx <= 1; dx++) {
                        for (int dy = 0; dy <= 1; dy++) {
                            for (int dz = 0; dz <= 1; dz++) {
                                double v = lattice[ix + dx][iy + dy][iz + dz];
                                if (v < min) min = v;
                                if (v > max) max = v;
                            }
                        }
                    }
                    if (vein) {
                        // VEIN = both |noise| < threshold. Each field's corner range must straddle
                        // (-threshold, threshold) or the trilinear value cannot be inside the band.
                        if (min >= threshold || max <= -threshold) continue;
                        // Only now sample the 2nd field's 8 corners (lazily memoized per chunk).
                        double min2 = Double.POSITIVE_INFINITY;
                        double max2 = Double.NEGATIVE_INFINITY;
                        for (int dx = 0; dx <= 1; dx++) {
                            for (int dy = 0; dy <= 1; dy++) {
                                for (int dz = 0; dz <= 1; dz++) {
                                    double v2 = lattice2.corner(ix + dx, iy + dy, iz + dz);
                                    if (v2 < min2) min2 = v2;
                                    if (v2 > max2) max2 = v2;
                                }
                            }
                        }
                        if (min2 >= threshold || max2 <= -threshold) continue;
                        // mask noise must be able to exceed its threshold somewhere in this cell
                        if (hasMask) {
                            double max3 = Double.NEGATIVE_INFINITY;
                            for (int dx = 0; dx <= 1; dx++) {
                                for (int dy = 0; dy <= 1; dy++) {
                                    for (int dz = 0; dz <= 1; dz++) {
                                        double v3 = lattice3.corner(ix + dx, iy + dy, iz + dz);
                                        if (v3 > max3) max3 = v3;
                                    }
                                }
                            }
                            if (max3 <= config.maskThreshold) continue;
                        }
                    } else if (sheet) {
                        // A trilinear sample is a convex combination of the corners: if the whole
                        // corner range is outside (-threshold, threshold) the cell cannot match.
                        if (min >= threshold || max <= -threshold) continue;
                    } else if (max <= threshold) {
                        continue;
                    }

                    for (int dx = 0; dx < step; dx++) {
                        double fx = dx / (double) step;
                        int wx = baseX + dx;
                        for (int dz = 0; dz < step; dz++) {
                            double fz = dz / (double) step;
                            int wz = baseZ + dz;
                            for (int dy = 0; dy < step; dy++) {
                                int wy = baseY + dy;
                                if (wy > maxY) break;
                                double fy = dy / (double) step;
                                double v = trilerp(lattice, ix, iy, iz, fx, fy, fz);
                                if (vein) {
                                    if (Math.abs(v) >= threshold) continue;
                                    // the corner range tests above have already filled these 8 corners
                                    double v2 = trilerp(lattice2.values, ix, iy, iz, fx, fy, fz);
                                    if (Math.abs(v2) >= threshold) continue;
                                    if (hasMask
                                            && trilerp(lattice3.values, ix, iy, iz, fx, fy, fz) <= config.maskThreshold) continue;
                                } else if (sheet ? Math.abs(v) >= threshold : v <= threshold) continue;
                                // Exact per-block check (in-chunk block coords -> quart coords inside
                                // this chunk). Also covers steps other than 4, where a cell may
                                // span several quart columns.
                                if (biomeFilter != null
                                        && !biomeFilter.contains(chunk.getNoiseBiome(wx >> 2, wy >> 2, wz >> 2))) continue;

                                pos.set(wx, wy, wz);
                                BlockState current = chunk.getBlockState(pos);
                                BlockState replacement = pickTarget(config, current, random);
                                if (replacement == null || replacement == current) continue;
                                chunk.setBlockState(pos, replacement, false);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }
        return changed;
    }

    /**
     * True when at least one quart biome column inside this chunk (within [minY, maxY]) is in the
     * filter. Used as a whole-chunk early-out for biome-limited carvers; without it the noise
     * lattice of e.g. the badlands/fungus_grotto ore bands is sampled in every chunk.
     */
    private static boolean chunkHasAllowedBiome(ChunkAccess chunk, ChunkPos chunkPos, int minY, int maxY,
                                                HolderSet<Biome> filter) {
        int qx0 = chunkPos.getMinBlockX() >> 2;
        int qz0 = chunkPos.getMinBlockZ() >> 2;
        for (int qy = minY >> 2; qy <= maxY >> 2; qy++) {
            for (int dx = 0; dx < 4; dx++) {
                for (int dz = 0; dz < 4; dz++) {
                    if (filter.contains(chunk.getNoiseBiome(qx0 + dx, qy, qz0 + dz))) return true;
                }
            }
        }
        return false;
    }

    private record FieldKey(int firstOctave, String amplitudes, long seed, float xzScale, float yScale,
                            int step, int minY, int maxY) {
    }

    private static final class ChunkFieldCache {
        long chunkPos = Long.MIN_VALUE;
        final Map<FieldKey, double[][][]> fields = new HashMap<>();
        final Map<FieldKey, LazyField> lazyFields = new HashMap<>();
    }

    private static final ThreadLocal<ChunkFieldCache> FIELD_CACHE = ThreadLocal.withInitial(ChunkFieldCache::new);

    private static ChunkFieldCache fieldCacheFor(ChunkPos pos) {
        ChunkFieldCache cache = FIELD_CACHE.get();
        long key = pos.toLong();
        if (cache.chunkPos != key) {
            cache.chunkPos = key;
            cache.fields.clear();
            cache.lazyFields.clear();
        }
        return cache;
    }

    private static double[][][] cachedField(ChunkFieldCache cache, FieldKey key, NormalNoise noise,
                                            int nx, int ny, int nz, int minX, int minY, int minZ,
                                            int step, double xzScale, double yScale) {
        double[][][] field = cache.fields.get(key);
        if (field == null) {
            field = new double[nx][ny][nz];
            for (int ix = 0; ix < nx; ix++) {
                int wx = minX + ix * step;
                for (int iy = 0; iy < ny; iy++) {
                    int wy = minY + iy * step;
                    for (int iz = 0; iz < nz; iz++) {
                        int wz = minZ + iz * step;
                        field[ix][iy][iz] = noise.getValue(wx * xzScale, wy * yScale, wz * xzScale);
                    }
                }
            }
            cache.fields.put(key, field);
        }
        return field;
    }

    /**
     * A noise lattice sampled on demand (v0.33). {@link #corner} evaluates one lattice point the
     * first time it is asked for and memoizes it, using the exact same coordinate formula and
     * scaling as {@link #cachedField}. Only the second/mask fields of a vein use this: cells are
     * visited in a fixed order and only the corners of a cell that can still match are filled.
     * The object is shared per chunk/thread through {@link ChunkFieldCache}, so later carvers with
     * the same field parameters reuse the corners the earlier ones already evaluated.
     */
    private static final class LazyField {
        final double[][][] values;
        final NormalNoise noise;
        final int minX;
        final int minY;
        final int minZ;
        final int step;
        final double xzScale;
        final double yScale;

        LazyField(NormalNoise noise, int nx, int ny, int nz, int minX, int minY, int minZ, int step,
                  double xzScale, double yScale) {
            this.noise = noise;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.step = step;
            this.xzScale = xzScale;
            this.yScale = yScale;
            this.values = new double[nx][ny][nz];
            for (double[][] column : this.values) for (double[] row : column) Arrays.fill(row, Double.NaN);
        }

        /** Wraps an already fully sampled lattice (a cachedField from an earlier carver). */
        LazyField(NormalNoise noise, double[][][] values, int minX, int minY, int minZ, int step,
                  double xzScale, double yScale) {
            this.noise = noise;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.step = step;
            this.xzScale = xzScale;
            this.yScale = yScale;
            this.values = values;
        }

        double corner(int ix, int iy, int iz) {
            double v = values[ix][iy][iz];
            if (v == v) return v; // not the NaN "not sampled yet" marker
            v = noise.getValue((minX + ix * step) * xzScale, (minY + iy * step) * yScale,
                    (minZ + iz * step) * xzScale);
            values[ix][iy][iz] = v;
            return v;
        }
    }

    private static LazyField lazyField(ChunkFieldCache cache, FieldKey key, NormalNoise noise,
                                       int nx, int ny, int nz, int minX, int minY, int minZ,
                                       int step, double xzScale, double yScale) {
        LazyField lazy = cache.lazyFields.get(key);
        if (lazy != null) return lazy;
        double[][][] full = cache.fields.get(key);
        if (full != null) {
            lazy = new LazyField(noise, full, minX, minY, minZ, step, xzScale, yScale);
        } else {
            lazy = new LazyField(noise, nx, ny, nz, minX, minY, minZ, step, xzScale, yScale);
        }
        cache.lazyFields.put(key, lazy);
        return lazy;
    }

    private static BlockState pickTarget(RockBandConfiguration config, BlockState state, RandomSource random) {
        for (OreConfiguration.TargetBlockState target : config.targets) {
            if (target.target.test(state, random)) {
                return target.state;
            }
        }
        return null;
    }

    /** Trilinear interpolation of the lattice cell (ix..ix+1, iy..iy+1, iz..iz+1) at (fx, fy, fz). */
    private static double trilerp(double[][][] l, int ix, int iy, int iz, double fx, double fy, double fz) {
        double c000 = l[ix][iy][iz];
        double c100 = l[ix + 1][iy][iz];
        double c010 = l[ix][iy + 1][iz];
        double c110 = l[ix + 1][iy + 1][iz];
        double c001 = l[ix][iy][iz + 1];
        double c101 = l[ix + 1][iy][iz + 1];
        double c011 = l[ix][iy + 1][iz + 1];
        double c111 = l[ix + 1][iy + 1][iz + 1];

        double x00 = c000 + (c100 - c000) * fx;
        double x10 = c010 + (c110 - c010) * fx;
        double x01 = c001 + (c101 - c001) * fx;
        double x11 = c011 + (c111 - c011) * fx;
        double y0 = x00 + (x10 - x00) * fy;
        double y1 = x01 + (x11 - x01) * fy;
        return y0 + (y1 - y0) * fz;
    }
}
