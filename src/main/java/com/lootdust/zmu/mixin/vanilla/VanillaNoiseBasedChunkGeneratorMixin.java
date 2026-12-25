package com.lootdust.zmu.mixin.vanilla;

import com.lootdust.zmu.worldgen.LavaSeaLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reimplements vanilla's {@code createFluidPicker} with a configurable lava fluid level.
 * The vanilla method hard-codes -54 in both the {@code FluidStatus} and the
 * {@code Math.min(-54, seaLevel)} guard; here both use the settings' optional
 * {@code lava_sea_level} (which defaults to -54 when the field is absent).
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class VanillaNoiseBasedChunkGeneratorMixin {
    @Inject(method = "createFluidPicker", at = @At("HEAD"), cancellable = true)
    private static void zmu$createFluidPicker(NoiseGeneratorSettings settings,
                                              CallbackInfoReturnable<Aquifer.FluidPicker> cir) {
        int lavaLevel = LavaSeaLevel.getOrDefault(settings);
        int seaLevel = settings.seaLevel();
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(lavaLevel, Blocks.LAVA.defaultBlockState());
        Aquifer.FluidStatus sea = new Aquifer.FluidStatus(seaLevel, settings.defaultFluid());
        cir.setReturnValue((x, y, z) -> y < Math.min(lavaLevel, seaLevel) ? lava : sea);
    }
}
