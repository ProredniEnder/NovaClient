package dev.nova.client.mixin;

import dev.nova.client.module.impl.donut.ChunkLoaderModule;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Chunk Loader: every movement packet built in LocalPlayer.sendPosition() is passed through
 * ChunkLoaderModule.rewritePacket(), which replaces its Y with the spoofed (descending) Y.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerSpoofMixin {
	@Redirect(method = "sendPosition",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
	private void nova$chunkLoaderSpoof(ClientPacketListener connection, Packet<?> packet) {
		Packet<?> out;
		try {
			out = ChunkLoaderModule.rewritePacket(packet);
		} catch (Throwable t) {
			out = packet;
		}
		connection.send(out);
	}
}
