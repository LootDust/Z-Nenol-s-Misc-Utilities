package com.lootdust.zmu.mixin.compat.hexcasting;

import at.petrak.hexcasting.forge.xplat.ForgeClientXplatImpl;
import at.petrak.hexcasting.xplat.IClientXplatAbstractions;
import com.lootdust.zmu.ZMUMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(IClientXplatAbstractions.class)
public interface HexcastingIClientXplatAbstractionsMixin {
    @Inject(method = "find", at = @At("HEAD"), cancellable = true)
    private static void zmu$forceForgeXplat(CallbackInfoReturnable<IClientXplatAbstractions> cir) {
        ZMUMod.LOGGER.debug("Force specifying hexcasting to use ForgeClientXplatImpl...");
        cir.setReturnValue(new ForgeClientXplatImpl());
    }
}
