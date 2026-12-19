package dev.nova.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Access to LocalPlayer's last-sent rotation, so an explicit rotation packet can be sent
 * without vanilla's sendPosition() sending a duplicate one on the next tick.
 */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
	@Accessor("yRotLast")
	void nova$setYRotLast(float yaw);

	@Accessor("xRotLast")
	void nova$setXRotLast(float pitch);
}
