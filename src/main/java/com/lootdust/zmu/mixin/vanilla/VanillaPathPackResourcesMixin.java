package com.lootdust.zmu.mixin.vanilla;

import net.minecraft.server.packs.PathPackResources;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PathPackResources.class)
public class VanillaPathPackResourcesMixin {
    /*
     * The invalid-path branch is compiled into listPath's synthetic consumer method.
     * Vanilla still validates names and ignores invalid resources; only its ERROR
     * (and the debugger pause it may trigger) is skipped. Genuine I/O errors still use
     * the original IOException logging.
     */
    @Redirect(
            method = "lambda$listPath$5",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/Util;logAndPauseIfInIde(Ljava/lang/String;)V")
    )
    private static void zmu$silenceInvalidResourcePathLog(String message) {
    }

    /*
     * Vanilla ignores invalid namespace directories after warning about them.
     * Keep that behavior, but omit the WARN emitted by this specific branch.
     */
    @Redirect(
            method = "getNamespaces",
            at = @At(value = "INVOKE",
                    target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V")
    )
    private void zmu$silenceInvalidNamespaceLog(Logger logger, String message, Object namespace, Object root) {
    }
}
