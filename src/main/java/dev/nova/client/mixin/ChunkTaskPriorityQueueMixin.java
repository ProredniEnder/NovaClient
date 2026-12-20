package dev.nova.client.mixin;

import net.minecraft.server.level.ChunkTaskPriorityQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ChunkTaskPriorityQueue only creates buckets for ChunkLevel.MAX_LEVEL + 2 priorities (46),
 * so player ticket levels above 45 (from DistanceManagerMixin's larger tracker radius) crashed
 * with ArrayIndexOutOfBoundsException. Raise the bucket count to cover the 125-chunk tracker.
 */
@Mixin(ChunkTaskPriorityQueue.class)
public abstract class ChunkTaskPriorityQueueMixin {
	@Shadow
	@Final
	@Mutable
	public static int PRIORITY_LEVEL_COUNT;

	@Inject(method = "<clinit>", at = @At("TAIL"))
	private static void nova$raisePriorityLevelCount(CallbackInfo ci) {
		PRIORITY_LEVEL_COUNT = Math.max(PRIORITY_LEVEL_COUNT, 132);
	}
}
