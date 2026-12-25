package com.lootdust.zmu.mixin.vanilla;

import com.lootdust.zmu.worldgen.NoiseGeneratorSettingsCodec;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryFileCodec;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the static codecs of {@link NoiseGeneratorSettings} with a copy that additionally
 * accepts the optional {@code lava_sea_level} field.
 */
@Mixin(NoiseGeneratorSettings.class)
public abstract class VanillaNoiseGeneratorSettingsMixin {
    @Shadow
    @Final
    @Mutable
    public static Codec<NoiseGeneratorSettings> DIRECT_CODEC;

    @Shadow
    @Final
    @Mutable
    public static Codec<Holder<NoiseGeneratorSettings>> CODEC;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void zmu$installLavaSeaLevelCodec(CallbackInfo ci) {
        DIRECT_CODEC = NoiseGeneratorSettingsCodec.DIRECT_CODEC;
        CODEC = RegistryFileCodec.create(Registries.NOISE_SETTINGS, DIRECT_CODEC);
    }
}
