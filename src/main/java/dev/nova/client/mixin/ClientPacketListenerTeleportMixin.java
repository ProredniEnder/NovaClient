package dev.nova.client.mixin;

import dev.nova.client.module.impl.donut.ChunkLoaderModule;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chunk Loader teleport handling:
 *  - while spoofing with "Ignore Setbacks", nearby anti-cheat position corrections are
 *    confirmed to the server but cancelled here, so the client is not rubber-banded and the
 *    player can keep moving;
 *  - real teleports (e.g. /rtp) pass through to vanilla and resync the spoofed Y.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerTeleportMixin {
	@Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
	private void nova$chunkLoaderTeleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
		try {
			if (ChunkLoaderModule.handleServerTeleport(packet)) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}
}
