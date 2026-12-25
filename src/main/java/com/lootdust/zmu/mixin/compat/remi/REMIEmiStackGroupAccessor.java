package com.lootdust.zmu.mixin.compat.remi;

import com.evandev.remi.feature.stackgroup.data.EmiStackGroup;
import dev.emi.emi.api.stack.EmiIngredient;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Mixin(EmiStackGroup.class)
public interface REMIEmiStackGroupAccessor {
    @Accessor("targetMap")
    Map<ResourceLocation, List<EmiIngredient>> zmu$getTargetMap();

    @Accessor("excludedIds")
    Set<ResourceLocation> zmu$getExcludedIds();
}