package com.lootdust.zmu.mixin.vanilla;

import com.lootdust.zmu.api.exception.BrokenModPackException;
import net.minecraft.server.packs.repository.Pack;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Pack.class)
public class VanillaPackMixin {
    /*
     * Required mod packs (showAsResourcePack/showAsDataPack) go through Pack.readPackMetadata.
     * It catches our BrokenModPackException and would normally log the full stack trace before
     * returning null (which already makes packFinder discard the pack). ZMU already logged one line
     * when throwing, so suppress only that specific throwable here.
     */
    @Redirect(
            method = "readPackMetadata",
            at = @At(value = "INVOKE",
                    target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V")
    )
    private static void zmu$quietBrokenPackLog(Logger logger, String message, Object packId, Object throwable) {
        if (throwable instanceof BrokenModPackException) {
            return;
        }
        logger.warn(message, packId, throwable);
    }
}
