package dev.nova.client.mixin;

import dev.nova.client.module.impl.render.SlowHandModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Slow Hand: scales how fast the local player's visual swing timer advances.
 * The hand (or held item) swings slower on attack and while mining; only the
 * animation is affected, not attack cooldown, mining progress or packets.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {
	@Shadow
	public boolean swinging;

	@Shadow
	public int swingTime;

	@Shadow
	public float attackAnim;

	@Shadow
	private int getCurrentSwingDuration() {
		throw new AssertionError();
	}

	@Unique
	private float nova$swingAccum = 0f;

	@Inject(method = "updateSwingTime", at = @At("HEAD"), cancellable = true)
	private void nova$slowSwingAnimation(CallbackInfo ci) {
		if (!((Object) this instanceof LocalPlayer)) {
			return;
		}
		float speed = SlowHandModule.activeSpeed();
		if (speed >= 0.999f) {
			return; // vanilla path
		}
		int duration = this.getCurrentSwingDuration();
		if (duration <= 0) {
			duration = 6;
		}
		if (this.swinging) {
			if (this.swingTime < 0) {
				this.swingTime = 0;
				this.nova$swingAccum = 0f;
			}
			this.nova$swingAccum += speed;
			int step = (int) this.nova$swingAccum;
			if (step > 0) {
				this.nova$swingAccum -= step;
				this.swingTime += step;
				if (this.swingTime >= duration) {
					this.swingTime = 0;
					this.swinging = false;
					this.nova$swingAccum = 0f;
				}
			}
		} else {
			this.swingTime = 0;
			this.nova$swingAccum = 0f;
		}
		this.attackAnim = (float) this.swingTime / duration;
		ci.cancel();
	}
}
