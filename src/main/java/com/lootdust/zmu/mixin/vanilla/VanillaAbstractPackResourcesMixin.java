package com.lootdust.zmu.mixin.vanilla;

import com.google.gson.JsonObject;
import com.lootdust.zmu.api.exception.BrokenModPackException;
import com.lootdust.zmu.ZMUMod;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.GsonHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Mixin(AbstractPackResources.class)
public class VanillaAbstractPackResourcesMixin {
    // pack id -> (SHA-256 of pack.mcmeta, (deserializer, section) pairs already validated for that hash).
    // The deserializer is part of the key because the "pack" section is read with different codecs:
    // PackMetadataSection.TYPE for required packs and ResourcePackLoader.OPTIONAL_FORMAT for hidden packs.
    // Static so it lives for one whole game session only; it is never written to disk.
    @Unique
    private static final Map<String, Map.Entry<String, Set<Map.Entry<MetadataSectionSerializer<?>, String>>>> zmu$mcmetaCache = new ConcurrentHashMap<>();

    @Inject(method = "getMetadataSection", at = @At("HEAD"))
    private <T> void zmu$discardBrokenPack(MetadataSectionSerializer<T> deserializer, CallbackInfoReturnable<T> cir) throws IOException {
        PackResources self = (PackResources) this;
        PackLocationInfo info = self.location();
        String packId = info.id();
        if (!packId.startsWith("mod/")) return;

        IoSupplier<InputStream> supplier = self.getRootResource("pack.mcmeta");
        if (supplier == null) return;

        byte[] bytes;
        try (InputStream in = supplier.get()) {
            bytes = in.readAllBytes();
        }

        String hash = zmu$sha256(bytes);
        String section = deserializer.getMetadataSectionName();
        Map.Entry<MetadataSectionSerializer<?>, String> validationKey = Map.entry(deserializer, section);
        Map.Entry<String, Set<Map.Entry<MetadataSectionSerializer<?>, String>>> cached = zmu$mcmetaCache.get(packId);
        if (cached != null && cached.getKey().equals(hash) && cached.getValue().contains(validationKey)) {
            // Same bytes as the already-validated metadata and this section was checked before.
            // Only our validation is skipped; vanilla's own getMetadataSection still runs.
            return;
        }

        JsonObject root;
        try {
            root = GsonHelper.parse(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            // Malformed JSON, including a valid JSON value that is not an object.
            throw zmu$brokenPack(packId, section, e);
        }

        /*
          AbstractPackResources.getMetadataFromStream swallows deserialization failures and returns null.
          NeoForge's optional metadata path then accepts that as a pack without metadata, so the broken
          section has to be rejected here for the pack to actually be discarded.

          Validate with the same deserializer the caller is about to use. Only an existing section is
          validated; a missing section is valid (e.g. no "overlays" section is normal).
         */
        if (root.has(section)) {
            try {
                deserializer.fromJson(GsonHelper.getAsJsonObject(root, section));
            } catch (RuntimeException e) {
                throw zmu$brokenPack(packId, section, e);
            }
        }

        // Also remember sections that were legitimately absent, so later reloads do not re-parse to find that out.
        zmu$rememberValidated(packId, hash, validationKey);
    }

    /**
     * The exception is still what makes NeoForge discard the pack, but its stack trace is noisy and
     * not useful here. Log one line ourselves; the NeoForge log sites are muted for this exception.
     */
    @Unique
    private static BrokenModPackException zmu$brokenPack(String packId, String section, RuntimeException cause) {
        ZMUMod.LOGGER.warn("ZMU: Discarding broken mod pack {} (invalid metadata section '{}')", packId, section);
        return new BrokenModPackException(packId, section, cause);
    }

    @Unique
    private static void zmu$rememberValidated(String packId, String hash,
                                              Map.Entry<MetadataSectionSerializer<?>, String> validationKey) {
        zmu$mcmetaCache.compute(packId, (key, old) -> {
            Set<Map.Entry<MetadataSectionSerializer<?>, String>> validated =
                    old != null && old.getKey().equals(hash) ? old.getValue() : Set.of();
            if (validated.contains(validationKey)) {
                return old;
            }
            Set<Map.Entry<MetadataSectionSerializer<?>, String>> updated = new HashSet<>(validated);
            updated.add(validationKey);
            return Map.entry(hash, Set.copyOf(updated));
        });
    }

    @Unique
    private static String zmu$sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
