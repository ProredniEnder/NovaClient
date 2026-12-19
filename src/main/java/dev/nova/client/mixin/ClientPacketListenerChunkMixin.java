package dev.nova.client.mixin;

import dev.nova.client.module.impl.donut.ChunkLoaderModule;
import dev.nova.client.module.impl.donut.NetheriteFinderModule;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chunk packet hook:
 *  - Netherite Finder inspects the raw section data for hidden ancient debris (palette leak)
 *    before the packet is applied;
 *  - Chunk Loader "Keep Unmasked": while the module is enabled, chunk packets for chunks that
 *    already produced a real finding (Sus Chunks / BaseHunter) are dropped so the anti-ESP
 *    re-mask does not overwrite the real blocks the client received while unmasked.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerChunkMixin {
	@Inject(method = "handleLevelChunkWithLight", at = @At("HEAD"), cancellable = true)
	private void nova$keepUnmasked(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
		try {
			if (packet != null) {
				NetheriteFinderModule.onChunkPacket(packet);
				if (ChunkLoaderModule.shouldKeepUnmasked(packet.getX(), packet.getZ())) {
					ci.cancel();
				}
			}
		} catch (Throwable ignored) {
		}
	}
}
