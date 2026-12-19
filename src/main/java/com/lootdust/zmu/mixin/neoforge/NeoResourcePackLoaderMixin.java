package com.lootdust.zmu.mixin.neoforge;

import com.lootdust.zmu.api.exception.BrokenModPackException;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ResourcePackLoader.class, remap = false)
public class NeoResourcePackLoaderMixin {
    /*
     * NeoForge 21.1.267's ResourcePackLoader passes the old key "fml.modloading.brokenresources" to
     * ModLoadingIssue.warning. FML 4.0.42 rejects any "fml." key which is not a "fml.modloadingissue." key.
     * The resulting IllegalArgumentException replaces the intended "broken pack" warning with a hard crash,
     * both for the IOException which ZMU throws to discard a broken pack and for other broken pack paths.
     *
     * Use the valid key that FML actually ships. Both warning call sites in packFinder are redirected.
     */
    @Redirect(
            method = "packFinder",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/fml/ModLoadingIssue;warning(Ljava/lang/String;[Ljava/lang/Object;)Lnet/neoforged/fml/ModLoadingIssue;")
    )
    private static ModLoadingIssue zmu$fixBrokenResourcesKey(String translationKey, Object[] args) {
        if ("fml.modloading.brokenresources".equals(translationKey)) {
            return ModLoadingIssue.warning("fml.modloadingissue.brokenresources", args);
        }
        return ModLoadingIssue.warning(translationKey, args);
    }

    /*
     * packFinder's catch (IOException) logs the exception with its full stack trace before adding
     * the broken resources warning. ZMU already logged one line at the throw site, so skip only that
     * ZMU exception here while keeping the rest of the handler (and the pack discard) intact.
     */
    @Redirect(
            method = "packFinder",
            at = @At(value = "INVOKE",
                    target = "Lorg/apache/logging/log4j/Logger;error(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V")
    )
    private static void zmu$quietBrokenPackLog(Logger logger, String message, Object modId, Object throwable) {
        if (throwable instanceof BrokenModPackException) {
            return;
        }
        logger.error(message, modId, throwable);
    }
}
