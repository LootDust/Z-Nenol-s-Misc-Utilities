package com.lootdust.zmu.mixin;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.google.common.base.Suppliers;
import com.lootdust.zmu.ZMUMod;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static com.lootdust.zmu.ZMUConfig.CLIENT.*;
import static com.lootdust.zmu.ZMUConfig.COMMON.*;

public class ZMUMixinConfigPlugin implements IMixinConfigPlugin {
    private final Supplier<Boolean> isPaucalLoaded = Suppliers.memoize(
            () -> getModLoaded("paucal")
    );
    private boolean paucal_contri;
    private final Supplier<Boolean> isHexcastingLoaded = Suppliers.memoize(
            () -> getModLoaded("hexcasting")
    );
    private boolean hexcasting_xplat;
    private boolean hexcasting_emi_plugin;

    private final Supplier<Boolean> isREMILoaded = Suppliers.memoize(
            () -> getModLoaded("remi")
    );
    private boolean remi_tag_exclusions;

    private boolean discard_broken_pack;
    private boolean silence_invalid_resource_name_logs;
    private boolean lava_sea_level;
    private boolean chunk_status_timing;

    @Override
    public void onLoad(String mixinPackage) {
        // Client
        this.hexcasting_xplat = readBoolean(ModConfig.Type.CLIENT, "mixin.compat.hexcasting.hexcasting_xplat", MIXIN_HEXCASTING_XPLAT_DEFAULT);
        this.hexcasting_emi_plugin = readBoolean(ModConfig.Type.CLIENT, "mixin.compat.hexcasting.hexcasting_emi_plugin", MIXIN_HEXCASTING_EMI_PLUGIN_DEFAULT);
        this.remi_tag_exclusions = readBoolean(ModConfig.Type.CLIENT, "mixin.compat.remi.remi_tag_exclusions", MIXIN_REMI_TAG_EXCLUSIONS_DEFAULT);

        // Common
        this.paucal_contri = readBoolean(ModConfig.Type.COMMON, "mixin.compat.paucal.paucal_contri", MIXIN_PAUCAL_CONTRI_DEFAULT);
        this.discard_broken_pack = readBoolean(ModConfig.Type.COMMON, "mixin.vanilla.discard_broken_pack", MIXIN_DISCARD_BROKEN_PACK_DEFAULT);
        this.silence_invalid_resource_name_logs = readBoolean(ModConfig.Type.COMMON,
                "mixin.vanilla.silence_invalid_resource_name_logs", MIXIN_SILENCE_INVALID_RESOURCE_NAME_LOGS_DEFAULT);
        this.lava_sea_level = readBoolean(ModConfig.Type.COMMON,
                "mixin.vanilla.lava_sea_level", MIXIN_LAVA_SEA_LEVEL_DEFAULT);
        this.chunk_status_timing = readBoolean(ModConfig.Type.COMMON,
                "mixin.vanilla.chunk_status_timing", MIXIN_CHUNK_STATUS_TIMING_DEFAULT);
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return switch (mixinClassName) {
            case "com.lootdust.zmu.mixin.compat.paucal.PaucalContributorsManifestMixin" -> isPaucalLoaded.get() && paucal_contri;
            case "com.lootdust.zmu.mixin.compat.hexcasting.HexcastingIClientXplatAbstractionsMixin" -> isHexcastingLoaded.get() && hexcasting_xplat;
            case "com.lootdust.zmu.mixin.compat.hexcasting.HexcastingHexEMIPluginMixin" -> isHexcastingLoaded.get() && hexcasting_emi_plugin;
            case "com.lootdust.zmu.mixin.compat.remi.REMIStackGroupManagerMixin",
                 "com.lootdust.zmu.mixin.compat.remi.REMIEmiStackGroupAccessor" -> isREMILoaded.get() && remi_tag_exclusions;
            case "com.lootdust.zmu.mixin.vanilla.VanillaAbstractPackResourcesMixin",
                 "com.lootdust.zmu.mixin.vanilla.VanillaPackMixin",
                 "com.lootdust.zmu.mixin.neoforge.NeoResourcePackLoaderMixin" -> discard_broken_pack;
            case "com.lootdust.zmu.mixin.vanilla.VanillaPathPackResourcesMixin" -> silence_invalid_resource_name_logs;
            case "com.lootdust.zmu.mixin.vanilla.NoiseGeneratorSettingsMixin",
                 "com.lootdust.zmu.mixin.vanilla.NoiseBasedChunkGeneratorMixin" -> lava_sea_level;
            case "com.lootdust.zmu.mixin.vanilla.VanillaChunkStepMixin" -> chunk_status_timing;
            default -> true;
        };
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {
        return List.of();
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    private static boolean getModLoaded(String modId) {
        boolean result = false;
        var modList = ModList.get();
        result = modList != null && modList.isLoaded(modId);
        if (result) return true;
        // 回退到早期列表
        var loadingModList = LoadingModList.get();
        result = loadingModList != null && loadingModList.getModFileById(modId) != null;
        if (!result) ZMUMod.LOGGER.debug("Mod {} cannot be found, mixins for it will skip.", modId);
        return result;
    }

    private static boolean readBoolean(ModConfig.Type type, String key, boolean defaultValue) {
        try {
            Path file = switch (type) {
                case CLIENT -> FMLPaths.CONFIGDIR.get().resolve("zmu-client.toml");
                case COMMON -> FMLPaths.CONFIGDIR.get().resolve("zmu-common.toml");
                case SERVER -> FMLPaths.CONFIGDIR.get().resolve("zmu-server.toml");
                case STARTUP -> FMLPaths.CONFIGDIR.get().resolve("zmu-startup.toml");
            };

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
            ZMUMod.LOGGER.warn("Unable attaching config entry '{}', using default value instead.", key, e);
            return defaultValue;
        }
    }
}
