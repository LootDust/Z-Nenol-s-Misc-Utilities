package com.lootdust.zmu;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.lootdust.zmu.worldgen.ZMUWorldgen;
import com.lootdust.zmu.command.ZMUCommands;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;

@Mod(ZMUMod.MOD_ID)
public class ZMUMod {
    public static final String MOD_ID = "zmu";

    public static final Logger LOGGER = LogUtils.getLogger();

    public ZMUMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, ZMUConfig.COMMON.SPEC);
        ZMUWorldgen.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(ZMUCommands::onRegisterCommands);
    }
}
