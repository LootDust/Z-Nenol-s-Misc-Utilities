package com.lootdust.zmu;

import net.neoforged.neoforge.common.ModConfigSpec;

public class ZMUConfig {
    public static class CLIENT {
        private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
        public static final ModConfigSpec SPEC;

        // Mixins
        public static final ModConfigSpec.BooleanValue MIXIN_HEXCASTING_XPLAT;
        public static final boolean MIXIN_HEXCASTING_XPLAT_DEFAULT = false;
        public static final ModConfigSpec.BooleanValue MIXIN_HEXCASTING_EMI_PLUGIN;
        public static final boolean MIXIN_HEXCASTING_EMI_PLUGIN_DEFAULT = true;
        public static final ModConfigSpec.BooleanValue MIXIN_REMI_TAG_EXCLUSIONS;
        public static final boolean MIXIN_REMI_TAG_EXCLUSIONS_DEFAULT = false;

        static {
            BUILDER.comment("Mixin configs. Restarting game needed to apply. Taking effects only target mod exists.");
            BUILDER.push("mixin");
            BUILDER.push("compat");
            BUILDER.push("hexcasting");

            MIXIN_HEXCASTING_XPLAT = BUILDER
                    .comment("Enable Hexcasting.IClientXplatAbstractions$find() fix.")
                    .define("hexcasting_xplat", MIXIN_HEXCASTING_XPLAT_DEFAULT);
            MIXIN_HEXCASTING_EMI_PLUGIN = BUILDER
                    .comment("Use the stable non-localized EMI id instead of the localized ingredient name when Hexcasting builds brainsweep recipe ids. Fixes ResourceLocation crashes in non-English languages.")
                    .define("hexcasting_emi_plugin", MIXIN_HEXCASTING_EMI_PLUGIN_DEFAULT);

            BUILDER.pop();
            BUILDER.push("remi");

            MIXIN_REMI_TAG_EXCLUSIONS = BUILDER
                    .comment("Allow remi:tag and emixx:tag stack groups to apply the exclusions field.")
                    .define("remi_tag_exclusions", MIXIN_REMI_TAG_EXCLUSIONS_DEFAULT);

            BUILDER.pop();
            BUILDER.pop();
            BUILDER.pop();

            SPEC = BUILDER.build();
        }
    }

    public static class COMMON {
        private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
        public static final ModConfigSpec SPEC;

        // Mixins
        public static final ModConfigSpec.BooleanValue MIXIN_PAUCAL_CONTRI;
        public static final boolean MIXIN_PAUCAL_CONTRI_DEFAULT = false;
        public static final ModConfigSpec.BooleanValue MIXIN_DISCARD_BROKEN_PACK;
        public static final boolean MIXIN_DISCARD_BROKEN_PACK_DEFAULT = true;
        public static final ModConfigSpec.BooleanValue MIXIN_SILENCE_INVALID_RESOURCE_NAME_LOGS;
        public static final boolean MIXIN_SILENCE_INVALID_RESOURCE_NAME_LOGS_DEFAULT = false;
        public static final ModConfigSpec.BooleanValue MIXIN_LAVA_SEA_LEVEL;
        public static final boolean MIXIN_LAVA_SEA_LEVEL_DEFAULT = true;
        public static final ModConfigSpec.BooleanValue MIXIN_CHUNK_STATUS_TIMING;
        public static final boolean MIXIN_CHUNK_STATUS_TIMING_DEFAULT = false;
        public static final ModConfigSpec.BooleanValue WORLDGEN_ROCK_BAND;
        public static final boolean WORLDGEN_ROCK_BAND_DEFAULT = true;
        public static final ModConfigSpec.BooleanValue DEBUG_WORLDGEN_TIMING;
        public static final boolean DEBUG_WORLDGEN_TIMING_DEFAULT = false;

        static {
            BUILDER.comment("Mixin configs. Restarting game needed to apply. Taking effects only target mod exists.");
            BUILDER.push("mixin");
            BUILDER.push("compat");
            BUILDER.push("paucal");

            MIXIN_PAUCAL_CONTRI = BUILDER
                    .comment("Disable Paucal contributors check.")
                    .define("paucal_contri", MIXIN_PAUCAL_CONTRI_DEFAULT);

            BUILDER.pop();
            BUILDER.pop();
            BUILDER.push("vanilla");

            MIXIN_DISCARD_BROKEN_PACK = BUILDER
                    .comment("Enable broken mod resource pack discarding.")
                    .define("discard_broken_pack", MIXIN_DISCARD_BROKEN_PACK_DEFAULT);

            MIXIN_SILENCE_INVALID_RESOURCE_NAME_LOGS = BUILDER
                    .comment("Silence vanilla errors and warnings for invalid resource paths and namespaces. The entries are still ignored.")
                    .define("silence_invalid_resource_name_logs", MIXIN_SILENCE_INVALID_RESOURCE_NAME_LOGS_DEFAULT);
            MIXIN_LAVA_SEA_LEVEL = BUILDER
                    .comment("Allow the optional 'lava_sea_level' field in worldgen/noise_settings JSON. It lowers the lava fluid level of the noise chunk generator (vanilla hard-codes -54).")
                    .define("lava_sea_level", MIXIN_LAVA_SEA_LEVEL_DEFAULT);
            MIXIN_CHUNK_STATUS_TIMING = BUILDER
                    .comment("L2 profiler mixin: time each ChunkStatus stage by wrapping ChunkStep.apply (VanillaChunkStepMixin). Also requires debug.worldgen_timing = true at runtime. Restart required.")
                    .define("chunk_status_timing", MIXIN_CHUNK_STATUS_TIMING_DEFAULT);

            BUILDER.pop();
            BUILDER.pop();

            BUILDER.push("worldgen");
            WORLDGEN_ROCK_BAND = BUILDER
                    .comment("Enable the zmu:rock_band carver type. It only runs when a datapack defines a configured_carver of that type and adds it to biomes (neoforge:add_carvers).")
                    .define("rock_band", WORLDGEN_ROCK_BAND_DEFAULT);
            BUILDER.pop();

            BUILDER.push("debug");
            DEBUG_WORLDGEN_TIMING = BUILDER
                    .comment("L1 worldgen profiler: time every zmu:rock_band carve call per configured carver id and shape. View with /zmu profiler report, clear with /zmu profiler reset. Restart required.")
                    .define("worldgen_timing", DEBUG_WORLDGEN_TIMING_DEFAULT);
            BUILDER.pop();

            SPEC = BUILDER.build();
        }
    }
}
