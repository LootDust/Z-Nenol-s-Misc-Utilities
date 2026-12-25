package com.lootdust.zmu.mixin.compat.remi;

import com.evandev.remi.feature.stackgroup.StackGroupManager;
import com.evandev.remi.feature.stackgroup.data.EmiStackGroup;
import com.evandev.remi.feature.stackgroup.data.StackGroup;
import com.google.gson.JsonObject;
import dev.emi.emi.api.stack.EmiIngredient;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

@Mixin(StackGroupManager.class)
public abstract class REMIStackGroupManagerMixin {
    @Shadow
    @Final
    private static Map<String, BiFunction<ResourceLocation, JsonObject, StackGroup>> typeRegistry;

    /**
     * REMI 在静态代码块里为 remi:tag / emixx:tag 注册的 tagFactory 固定传入空的 excludedIds，
     * 导致 tag 折叠组的 exclusions 字段被忽略。等静态代码块执行完后，用包装过的工厂覆盖注册，
     * 其余（tag、registry、name 的解析以及 fallback）仍交回 REMI 自己的 tagFactory。
     */
    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void zmu$enableTagExclusions(CallbackInfo ci) {
        zmu$wrapTagFactory("remi:tag");
        zmu$wrapTagFactory("emixx:tag");
    }

    @Unique
    private static void zmu$wrapTagFactory(String type) {
        BiFunction<ResourceLocation, JsonObject, StackGroup> original = typeRegistry.get(type);
        if (original == null) {
            return;
        }

        typeRegistry.put(type, (id, json) -> {
            StackGroup group = original.apply(id, json);
            if (!(group instanceof EmiStackGroup tagGroup) || !json.has("exclusions")) {
                return group;
            }

            Set<ResourceLocation> excludedIds = zmu$parseExclusions(json);
            if (excludedIds.isEmpty()) {
                return group;
            }

            return zmu$copyWithExclusions(tagGroup, excludedIds);
        });
    }

    /**
     * 直接借用 REMI 自己的 EmiStackGroup.parse 来解析 exclusions：
     * 用一个匹配不到任何东西的 regex 构造只用来提取 excludedIds 的探测组，
     * 这样支持与 remi:group / remi:regex 相同的 ingredient 写法。
     */
    @Unique
    private static Set<ResourceLocation> zmu$parseExclusions(JsonObject json) {
        if (!GsonHelper.isArrayNode(json, "exclusions")) {
            return Set.of();
        }

        JsonObject probe = new JsonObject();
        probe.addProperty("regex", "(?!)");
        probe.add("exclusions", json.get("exclusions"));

        EmiStackGroup probeGroup = EmiStackGroup.parse(probe,
                ResourceLocation.fromNamespaceAndPath("zmu", "tag_exclusions_probe"));
        if (probeGroup == null) {
            return Set.of();
        }
        return new HashSet<>(((REMIEmiStackGroupAccessor) (Object) probeGroup).zmu$getExcludedIds());
    }

    /**
     * 复用原 tag 折叠组已经解析好的目标（含 REMI 自己的 tag fallback），只替换 excludedIds。
     */
    @Unique
    private static StackGroup zmu$copyWithExclusions(EmiStackGroup group, Set<ResourceLocation> excludedIds) {
        Map<ResourceLocation, List<EmiIngredient>> targetMap =
                ((REMIEmiStackGroupAccessor) (Object) group).zmu$getTargetMap();
        Set<EmiIngredient> targets = new HashSet<>();
        for (List<EmiIngredient> ingredients : targetMap.values()) {
            targets.addAll(ingredients);
        }

        EmiStackGroup copy = new EmiStackGroup(group.getId(), group.getTagKey(), targets,
                excludedIds, List.of(), group.name);
        copy.isEnabled = group.isEnabled;
        copy.priority = group.priority;
        return copy;
    }
}