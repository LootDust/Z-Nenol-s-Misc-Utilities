package com.lootdust.zmu.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.carver.CarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CarverDebugSettings;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.heightproviders.ConstantHeight;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.List;
import java.util.Locale;

/**
 * Configuration of the {@code zmu:rock_band} carver.
 *
 * <p>It does not use the vanilla {@code probability}/{@code y}/{@code yScale} fields: the carver is
 * always started and the volume is described by a 3D {@link NormalNoise} field instead. The
 * inherited {@link CarverConfiguration} fields are filled with harmless constants.</p>
 *
 * <p>{@code targets} uses the exact same {@code target}+{@code state} codec as vanilla ore
 * features ({@link OreConfiguration.TargetBlockState}): the first {@code RuleTest} that matches
 * the current block decides the replacement state.</p>
 */
public class RockBandConfiguration extends CarverConfiguration {
    public enum Shape {
        /** noise &gt; threshold: big, cheese-like blobs. */
        BLOB,
        /** |noise| &lt; threshold: thin, sheet-like bands. */
        SHEET
    }

    public static final Codec<Shape> SHAPE_CODEC = Codec.STRING.xmap(
            s -> Shape.valueOf(s.toUpperCase(Locale.ROOT)),
            s -> s.name().toLowerCase(Locale.ROOT));

    public static final Codec<RockBandConfiguration> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            OreConfiguration.TargetBlockState.CODEC.listOf().fieldOf("targets")
                    .forGetter(c -> c.targets),
            NormalNoise.NoiseParameters.DIRECT_CODEC.fieldOf("noise")
                    .forGetter(c -> c.noiseParameters),
            SHAPE_CODEC.optionalFieldOf("shape", Shape.BLOB)
                    .forGetter(c -> c.shape),
            Codec.FLOAT.fieldOf("threshold")
                    .forGetter(c -> c.threshold),
            Codec.FLOAT.optionalFieldOf("xz_scale", 1.0F)
                    .forGetter(c -> c.xzScale),
            Codec.FLOAT.optionalFieldOf("y_scale", 1.0F)
                    .forGetter(c -> c.yScale),
            Codec.intRange(1, 16).optionalFieldOf("sample_step", 4)
                    .forGetter(c -> c.sampleStep),
            Codec.INT.optionalFieldOf("min_y", -64)
                    .forGetter(c -> c.minY),
            Codec.INT.optionalFieldOf("max_y", 320)
                    .forGetter(c -> c.maxY),
            Codec.LONG.optionalFieldOf("seed", 0L)
                    .forGetter(c -> c.seed)
    ).apply(instance, RockBandConfiguration::new));

    public final List<OreConfiguration.TargetBlockState> targets;
    public final NormalNoise.NoiseParameters noiseParameters;
    public final Shape shape;
    public final float threshold;
    public final float xzScale;
    public final float yScale;
    public final int sampleStep;
    public final int minY;
    public final int maxY;
    public final long seed;

    private volatile NormalNoise noiseCache;

    public RockBandConfiguration(List<OreConfiguration.TargetBlockState> targets,
                                 NormalNoise.NoiseParameters noiseParameters, Shape shape, float threshold,
                                 float xzScale, float yScale, int sampleStep, int minY, int maxY, long seed) {
        super(1.0F,
                ConstantHeight.of(VerticalAnchor.absolute(0)),
                ConstantFloat.of(1.0F),
                VerticalAnchor.absolute(-54),
                CarverDebugSettings.DEFAULT,
                HolderSet.empty());
        this.targets = List.copyOf(targets);
        this.noiseParameters = noiseParameters;
        this.shape = shape;
        this.threshold = threshold;
        this.xzScale = xzScale;
        this.yScale = yScale;
        this.sampleStep = sampleStep;
        this.minY = minY;
        this.maxY = maxY;
        this.seed = seed;
    }

    /** Lazily built {@link NormalNoise} for this configuration (one sampler per configured carver). */
    public NormalNoise noise() {
        NormalNoise n = this.noiseCache;
        if (n == null) {
            synchronized (this) {
                n = this.noiseCache;
                if (n == null) {
                    n = NormalNoise.create(RandomSource.create(this.seed), this.noiseParameters);
                    this.noiseCache = n;
                }
            }
        }
        return n;
    }
}
