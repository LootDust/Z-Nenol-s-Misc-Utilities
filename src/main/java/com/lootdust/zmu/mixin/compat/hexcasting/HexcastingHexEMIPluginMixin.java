package com.lootdust.zmu.mixin.compat.hexcasting;

import at.petrak.hexcasting.interop.emi.BrainsweepeeEmiStack;
import at.petrak.hexcasting.interop.emi.HexEMIPlugin;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(HexEMIPlugin.class)
public class HexcastingHexEMIPluginMixin {
    @Redirect(method = "register", at = @At(value = "INVOKE", target = "Lat/petrak/hexcasting/interop/emi/BrainsweepeeEmiStack;getName()Lnet/minecraft/network/chat/Component;"))
    private static Component zmu$useStableEmiId(BrainsweepeeEmiStack instance) {
        return Component.literal(instance.ingredient.getSomeKindOfReasonableIDForEmi());
    }
}
