package com.lootdust.zmu;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(value = ZMUMod.MOD_ID,dist = Dist.CLIENT)
public class ZMUModClient {
    public ZMUModClient(IEventBus modClientEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, ZMUConfig.CLIENT.SPEC);
    }
}
