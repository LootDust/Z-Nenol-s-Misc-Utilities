package com.lootdust.zmu.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.SurfaceRules;

import java.util.Optional;

/**
 * Vanilla's {@code NoiseGeneratorSettings.DIRECT_CODEC}, plus one optional integer field:
 * {@code lava_sea_level}. When absent the vanilla hard-coded lava level (-54) is kept.
 */
@SuppressWarnings("deprecation")
public final class NoiseGeneratorSettingsCodec {
    private NoiseGeneratorSettingsCodec() {
    }

    public static final Codec<NoiseGeneratorSettings> DIRECT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            NoiseSettings.CODEC.fieldOf("noise").forGetter(NoiseGeneratorSettings::noiseSettings),
            BlockState.CODEC.fieldOf("default_block").forGetter(NoiseGeneratorSettings::defaultBlock),
            BlockState.CODEC.fieldOf("default_fluid").forGetter(NoiseGeneratorSettings::defaultFluid),
            NoiseRouter.CODEC.fieldOf("noise_router").forGetter(NoiseGeneratorSettings::noiseRouter),
            SurfaceRules.RuleSource.CODEC.fieldOf("surface_rule").forGetter(NoiseGeneratorSettings::surfaceRule),
            Climate.ParameterPoint.CODEC.listOf().fieldOf("spawn_target").forGetter(NoiseGeneratorSettings::spawnTarget),
            Codec.INT.fieldOf("sea_level").forGetter(NoiseGeneratorSettings::seaLevel),
            Codec.BOOL.fieldOf("disable_mob_generation").forGetter(NoiseGeneratorSettings::disableMobGeneration),
            Codec.BOOL.fieldOf("aquifers_enabled").forGetter(NoiseGeneratorSettings::isAquifersEnabled),
            Codec.BOOL.fieldOf("ore_veins_enabled").forGetter(NoiseGeneratorSettings::oreVeinsEnabled),
            Codec.BOOL.fieldOf("legacy_random_source").forGetter(NoiseGeneratorSettings::useLegacyRandomSource),
            Codec.INT.optionalFieldOf("lava_sea_level")
                    .forGetter(settings -> Optional.ofNullable(LavaSeaLevel.get(settings)))
    ).apply(instance, (noiseSettings, defaultBlock, defaultFluid, noiseRouter, surfaceRule, spawnTarget,
                       seaLevel, disableMobGeneration, aquifersEnabled, oreVeinsEnabled,
                       useLegacyRandomSource, lavaSeaLevel) -> {
        NoiseGeneratorSettings settings = new NoiseGeneratorSettings(noiseSettings, defaultBlock, defaultFluid,
                noiseRouter, surfaceRule, spawnTarget, seaLevel, disableMobGeneration, aquifersEnabled,
                oreVeinsEnabled, useLegacyRandomSource);
        lavaSeaLevel.ifPresent(level -> LavaSeaLevel.set(settings, level));
        return settings;
    }));
}
