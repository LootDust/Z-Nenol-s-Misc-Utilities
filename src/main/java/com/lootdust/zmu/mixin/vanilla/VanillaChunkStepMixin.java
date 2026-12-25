package com.lootdust.zmu.mixin.vanilla;

import com.lootdust.zmu.worldgen.ZMUProfiler;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * L2 profiler: wraps {@link ChunkStep#apply} to time each ChunkStatus stage.
 *
 * <p>Enabled by {@code mixin.vanilla.chunk_status_timing} (startup, read by ZMUMixinConfigPlugin).
 * At runtime it only records when {@code debug.worldgen_timing} is on as well. The time is taken
 * from before the task starts until its returned CompletableFuture completes; for async stages
 * (e.g. NOISE uses CompletableFuture.supplyAsync) that includes executor queue wait.</p>
 *
 * <p>Naming convention: Vanilla + target class name + Mixin.</p>
 */
@Mixin(ChunkStep.class)
public abstract class VanillaChunkStepMixin {
    private static final ThreadLocal<Long> ZMU_STAGE_START = new ThreadLocal<>();

    @Inject(method = "apply", at = @At("HEAD"))
    private void zmu$stageStart(WorldGenContext worldGenContext, StaticCache2D<GenerationChunkHolder> cache,
                               ChunkAccess chunk, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        if (ZMUProfiler.enabled()) ZMU_STAGE_START.set(System.nanoTime());
        else ZMU_STAGE_START.remove();
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void zmu$stageEnd(WorldGenContext worldGenContext, StaticCache2D<GenerationChunkHolder> cache,
                             ChunkAccess chunk, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        Long start = ZMU_STAGE_START.get();
        if (start == null) return;
        ZMU_STAGE_START.remove();
        ChunkStep self = (ChunkStep) (Object) this;
        ChunkStatus status = self.targetStatus();
        String stage = status.getName();
        boolean finalStage = status == ChunkStatus.FULL;
        long chunkKey = chunk.getPos().toLong();
        CompletableFuture<ChunkAccess> future = cir.getReturnValue();
        future.whenComplete((result, error) ->
                ZMUProfiler.recordStage(chunkKey, stage, finalStage, System.nanoTime() - start));
    }
}
