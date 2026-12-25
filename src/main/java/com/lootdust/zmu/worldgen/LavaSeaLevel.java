package com.lootdust.zmu.worldgen;

import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Side table for the optional {@code lava_sea_level} field added to noise settings.
 *
 * <p>{@link NoiseGeneratorSettings} is a record; adding a component would change the canonical
 * constructor used all over the game. Instead, the value is attached to the exact instance decoded
 * from the datapack registry and read back when the chunk generator builds its fluid picker.</p>
 */
public final class LavaSeaLevel {
    /** Vanilla hard-coded lava fluid level in {@code NoiseBasedChunkGenerator#createFluidPicker}. */
    public static final int VANILLA_LEVEL = -54;

    private static final Map<NoiseGeneratorSettings, Integer> LEVELS =
            Collections.synchronizedMap(new IdentityHashMap<>());

    private LavaSeaLevel() {
    }

    public static void set(NoiseGeneratorSettings settings, int level) {
        LEVELS.put(settings, level);
    }

    /**
     * @return the explicitly configured level, or {@code null} when the field was absent.
     */
    public static Integer get(NoiseGeneratorSettings settings) {
        return LEVELS.get(settings);
    }

    /**
     * @return the configured level, or {@link #VANILLA_LEVEL} when the field is absent.
     */
    public static int getOrDefault(NoiseGeneratorSettings settings) {
        Integer level = LEVELS.get(settings);
        return level != null ? level : VANILLA_LEVEL;
    }
}
