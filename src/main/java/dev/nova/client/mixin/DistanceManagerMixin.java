package dev.nova.client.mixin;

import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The vanilla player ticket tracker only tracks chunks within 32 chunks of a player, so even with
 * Render 512 (which raises the slider and ChunkMap view-distance clamp) chunks past 32 were never
 * loaded. Nova raises the tracker radius to 125 (the largest safe value for the byte-backed tracker)
 * so 100+ chunk render distance actually loads in singleplayer / LAN.
 */
@Mixin(DistanceManager.class)
public abstract class DistanceManagerMixin {
	@ModifyArg(
		method = "<init>",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/level/DistanceManager$PlayerTicketTracker;<init>(Lnet/minecraft/server/level/DistanceManager;I)V"
		),
		index = 1
	)
	private int nova$raisePlayerTicketRadius(int original) {
		return Math.max(original, 125);
	}
}
