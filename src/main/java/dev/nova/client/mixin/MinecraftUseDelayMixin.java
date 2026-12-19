package dev.nova.client.mixin;

import dev.nova.client.module.impl.misc.FastPlaceModule;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fast Place: prilagodi vanilla rightClickDelay po obdelavi tipk v Minecraft.handleKeybinds. */
@Mixin(Minecraft.class)
public abstract class MinecraftUseDelayMixin {
	@Shadow
	private int rightClickDelay;

	@Inject(method = "handleKeybinds", at = @At("TAIL"))
	private void nova$adjustUseDelay(CallbackInfo ci) {
		this.rightClickDelay = FastPlaceModule.adjustDelay((Minecraft) (Object) this, this.rightClickDelay);
	}
}
