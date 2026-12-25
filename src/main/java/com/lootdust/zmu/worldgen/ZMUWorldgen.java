package com.lootdust.zmu.worldgen;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.google.common.base.Suppliers;
import com.lootdust.zmu.ZMUConfig;
import com.lootdust.zmu.ZMUMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * World-generation registry additions of ZMU. Uses the {@code zmu} namespace and does not depend on
 * any specific data pack: data packs reference {@code zmu:rock_band} as a configured-carver type.
 */
public final class ZMUWorldgen {
    public static final DeferredRegister<WorldCarver<?>> CARVERS =
            DeferredRegister.create(Registries.CARVER, ZMUMod.MOD_ID);

    public static final DeferredHolder<WorldCarver<?>, RockBandCarver> ROCK_BAND =
            CARVERS.register("rock_band", () -> new RockBandCarver(RockBandConfiguration.CODEC));

    // Read lazily, once: isStartChunk is called hundreds of times per chunk, so we must not touch the
    // file on every call. Changing the value therefore requires a restart (as documented in the tooltip).
    private static final Supplier<Boolean> ROCK_BAND_ENABLED = Suppliers.memoize(() ->
            readCommonBoolean("worldgen.rock_band", ZMUConfig.COMMON.WORLDGEN_ROCK_BAND_DEFAULT));
    private static final Supplier<Boolean> DEBUG_WORLDGEN_TIMING_ENABLED = Suppliers.memoize(() ->
            readCommonBoolean("debug.worldgen_timing", ZMUConfig.COMMON.DEBUG_WORLDGEN_TIMING_DEFAULT));

    private ZMUWorldgen() {
    }

    public static void register(IEventBus modEventBus) {
        CARVERS.register(modEventBus);
    }

    /**
     * Worldgen config switch. Read straight from {@code zmu-common.toml} with NightConfig (like the
     * mixin config plugin does) instead of going through {@code ModConfigSpec.get()}, so worldgen
     * never depends on the spec's load state. Defaults to enabled when the file or key is missing.
     */
    public static boolean rockBandEnabled() {
        return ROCK_BAND_ENABLED.get();
    }

    /** L1 profiler config switch: debug.worldgen_timing in zmu-common.toml. */
    public static boolean debugTimingEnabled() {
        return DEBUG_WORLDGEN_TIMING_ENABLED.get();
    }

    private static boolean readCommonBoolean(String key, boolean defaultValue) {
        Path file = FMLPaths.CONFIGDIR.get().resolve("zmu-common.toml");
        try {
            if (!Files.isRegularFile(file)) {
                return defaultValue;
            }
            try (CommentedFileConfig config = CommentedFileConfig.builder(file)
                    .onFileNotFound(FileNotFoundAction.READ_NOTHING)
                    .build()) {
                config.load();
                return config.getOrElse(key, defaultValue);
            }
        } catch (Exception e) {
            ZMUMod.LOGGER.warn("Unable to read config entry '{}' from {}; using default value {} instead.",
                    key, file, defaultValue, e);
            return defaultValue;
        }
    }
}
