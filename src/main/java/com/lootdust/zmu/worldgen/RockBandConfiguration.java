package com.lootdust.zmu.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.carver.CarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CarverDebugSettings;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.heightproviders.ConstantHeight;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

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
        SHEET,
        /**
         * |noise| &lt; threshold AND |noise2| &lt; threshold: the intersection of two independent
         * sheet fields → a network of thickened 3D curves (veins). noise2 uses the same parameters
         * and a second seed ({@code seed2}, derived from seed when absent).
         */
        VEIN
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
                    .forGetter(c -> c.seed),
            RegistryCodecs.homogeneousList(Registries.BIOME).optionalFieldOf("biomes")
                    .forGetter(c -> c.biomes),
            Codec.LONG.optionalFieldOf("seed2")
                    .forGetter(c -> c.seed2),
            NormalNoise.NoiseParameters.DIRECT_CODEC.optionalFieldOf("mask_noise")
                    .forGetter(c -> c.maskNoiseParameters),
            Codec.FLOAT.optionalFieldOf("mask_threshold", 0.0F)
                    .forGetter(c -> c.maskThreshold),
            Codec.LONG.optionalFieldOf("mask_seed")
                    .forGetter(c -> c.maskSeed)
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
    /** Optional biome filter (HolderSet: biome id / list / #tag). Empty = every biome. */
    public final Optional<HolderSet<Biome>> biomes;
    /** Optional second seed for the second VEIN noise field (default: derived from seed). */
    public final Optional<Long> seed2;
    /** Optional third, usually low-frequency noise used as a rarity mask for VEIN. */
    public final Optional<NormalNoise.NoiseParameters> maskNoiseParameters;
    /** VEIN mask passes when mask noise &gt; this threshold. Only used when mask_noise is present. */
    public final float maskThreshold;
    /** Optional seed for the mask noise (default: derived from seed). */
    public final Optional<Long> maskSeed;
    private volatile NormalNoise noiseCache;
    private volatile NormalNoise noise2Cache;
    private volatile NormalNoise maskNoiseCache;

    public RockBandConfiguration(List<OreConfiguration.TargetBlockState> targets,
                                 NormalNoise.NoiseParameters noiseParameters, Shape shape, float threshold,
                                 float xzScale, float yScale, int sampleStep, int minY, int maxY, long seed,
                                 Optional<HolderSet<Biome>> biomes, Optional<Long> seed2,
                                 Optional<NormalNoise.NoiseParameters> maskNoiseParameters, float maskThreshold,
                                 Optional<Long> maskSeed) {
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
        this.biomes = biomes;
        this.seed2 = seed2;
        this.maskNoiseParameters = maskNoiseParameters;
        this.maskThreshold = maskThreshold;
        this.maskSeed = maskSeed;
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

    /** Effective seed of the second VEIN field. */
    public long secondSeed() {
        return this.seed2.orElse(this.seed ^ 0x9E3779B97F4A7C15L);
    }

    /** Effective seed of the VEIN mask field. */
    public long maskSeedValue() {
        return this.maskSeed.orElse(this.seed ^ 0x632BE59BD9B4E019L);
    }

    /**
     * Second independent {@link NormalNoise} used only by {@link Shape#VEIN}. Same noise parameters,
     * seeded by {@code seed2} or by {@code seed ^ 0x9E3779B97F4A7C15L} when {@code seed2} is absent.
     */
    public NormalNoise noise2() {
        NormalNoise n = this.noise2Cache;
        if (n == null) {
            synchronized (this) {
                n = this.noise2Cache;
                if (n == null) {
                    long s2 = secondSeed();
                    n = NormalNoise.create(RandomSource.create(s2), this.noiseParameters);
                    this.noise2Cache = n;
                }
            }
        }
        return n;
    }

    /**
     * Rarity-mask noise for {@link Shape#VEIN}, or {@code null} when {@code mask_noise} is absent.
     * The mask uses its own parameters (typically a lower frequency than the vein noise).
     */
    public NormalNoise maskNoise() {
        if (this.maskNoiseParameters.isEmpty()) return null;
        NormalNoise n = this.maskNoiseCache;
        if (n == null) {
            synchronized (this) {
                n = this.maskNoiseCache;
                if (n == null) {
                    long s3 = maskSeedValue();
                    n = NormalNoise.create(RandomSource.create(s3), this.maskNoiseParameters.get());
                    this.maskNoiseCache = n;
                }
            }
        }
        return n;
    }
}
