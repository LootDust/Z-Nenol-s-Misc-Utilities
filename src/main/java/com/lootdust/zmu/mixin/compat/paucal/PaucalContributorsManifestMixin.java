package com.lootdust.zmu.mixin.compat.paucal;

import at.petrak.paucal.api.contrib.Contributor;
import at.petrak.paucal.xplat.common.ContributorsManifest;
import com.lootdust.zmu.ZMUMod;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.Object2ObjectMaps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.UUID;

@Mixin(ContributorsManifest.class)
public class PaucalContributorsManifestMixin {
    @Inject(method = "fetch", at = @At("HEAD"), cancellable = true)
    private static void zmu$disableContributorsCheck(CallbackInfoReturnable<Pair<Map<UUID, Contributor>, Map<String, ByteBuffer>>> cir) {
        ZMUMod.LOGGER.debug("Disabling paucal contributors check...");
        cir.setReturnValue(Pair.of(Object2ObjectMaps.emptyMap(), Object2ObjectMaps.emptyMap()));
    }
}
