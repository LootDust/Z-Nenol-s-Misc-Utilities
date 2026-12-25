package com.lootdust.zmu.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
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
        if (!ZMUWorldgen.rockBandEnabled() || config.targets.isEmpty()) return false;

        int worldMin = context.getMinGenY();
        int worldMax = worldMin + context.getGenDepth() - 1;
        int minY = Math.max(config.minY, worldMin + 1);
        int maxY = Math.min(config.maxY, worldMax);
        if (maxY < minY) return false;

        // sample_step must divide 16 (1, 2, 4, 8 or 16); otherwise fall back to 4.
        int step = config.sampleStep;
        if (step <= 0 || 16 % step != 0) step = 4;

        int cellsXZ = 16 / step;
        int cellsY = (maxY - minY) / step + 1;
        int nx = cellsXZ + 1;
        int ny = cellsY + 1;
        int nz = nx;

        NormalNoise noise = config.noise();
        double xzScale = config.xzScale;
        double yScale = config.yScale;
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();

        double[][][] lattice = new double[nx][ny][nz];
        for (int ix = 0; ix < nx; ix++) {
            int wx = minX + ix * step;
            for (int iy = 0; iy < ny; iy++) {
                int wy = minY + iy * step;
                for (int iz = 0; iz < nz; iz++) {
                    int wz = minZ + iz * step;
                    lattice[ix][iy][iz] = noise.getValue(wx * xzScale, wy * yScale, wz * xzScale);
                }
            }
        }

        boolean sheet = config.shape == RockBandConfiguration.Shape.SHEET;
        float threshold = config.threshold;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean changed = false;

        for (int ix = 0; ix < cellsXZ; ix++) {
            for (int iz = 0; iz < cellsXZ; iz++) {
                for (int iy = 0; iy < cellsY; iy++) {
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
                    if (sheet) {
                        // A trilinear sample is a convex combination of the corners: if the whole
                        // corner range is outside (-threshold, threshold) the cell cannot match.
                        if (min >= threshold || max <= -threshold) continue;
                    } else if (max <= threshold) {
                        continue;
                    }

                    int baseX = minX + ix * step;
                    int baseZ = minZ + iz * step;
                    int baseY = minY + iy * step;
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
                                if (sheet ? Math.abs(v) >= threshold : v <= threshold) continue;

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
