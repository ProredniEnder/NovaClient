package dev.nova.client.module.impl.render;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.ColorSetting;
import dev.nova.client.setting.EnumSetting;
import dev.nova.client.ui.EspOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Trajectories — BETA / currently inactive. The pearl throw prediction was removed and the
 * module stays listed in the ClickGUI with a BETA badge, but cannot be enabled (no-op).
 */
public final class TrajectoriesModule extends Module {
	public enum Mode {
		ALL, BOWS
	}

	private record Profile(double speed, double gravity, double drag, double waterDrag, String landingName) {
	}

	private static boolean isInWater(ClientLevel level, Vec3 pos) {
		try {
			FluidState fs = level.getFluidState(BlockPos.containing(pos));
			return !fs.isEmpty() && fs.is(FluidTags.WATER);
		} catch (Throwable t) {
			return false;
		}
	}

	private static volatile TrajectoriesModule instance;
	private static volatile List<double[]> points = List.of();
	private static volatile double[] landing = null;
	private static volatile String landingLabel = "";

	private final EnumSetting<Mode> mode = add(new EnumSetting<>("Mode", "All held projectiles or bows/crossbows only.", Mode.ALL));
	private final BoolSetting line = add(new BoolSetting("Render Line", "Draw the predicted flight path.", true));
	private final BoolSetting landingTag = add(new BoolSetting("Landing Tag", "Show a marker and label at the predicted landing spot.", true));
	private final ColorSetting color = add(new ColorSetting("Line Color", "Colour of the trajectory line, marker and landing label.", 0xFF7FD1FF));

	public TrajectoriesModule() {
		super("Trajectories", "BETA — pearl throw trajectory prediction is currently inactive.", Category.RENDER);
		markBeta();
		instance = this;
	}

	public static boolean isActive() {
		TrajectoriesModule m = instance;
		return m != null && m.isEnabled() && !m.isBeta();
	}

	public static List<double[]> points() {
		TrajectoriesModule m = instance;
		return m != null && m.isEnabled() && !m.isBeta() ? points : List.of();
	}

	public static double[] landing() {
		TrajectoriesModule m = instance;
		return m != null && m.isEnabled() && !m.isBeta() ? landing : null;
	}

	public static String landingLabel() {
		TrajectoriesModule m = instance;
		return m != null && m.isEnabled() && !m.isBeta() ? landingLabel : "";
	}

	public static int lineColor() {
		TrajectoriesModule m = instance;
		if (m == null) {
			return 0xFF7FD1FF;
		}
		Integer c = m.color.get();
		return c == null ? 0xFF7FD1FF : (c | 0xFF000000);
	}

	public static boolean showLine() {
		TrajectoriesModule m = instance;
		return m != null && m.line.get();
	}

	public static boolean showLanding() {
		TrajectoriesModule m = instance;
		return m != null && m.landingTag.get();
	}

	@Override
	public void onEnable() {
		clear();
	}

	@Override
	public void onDisable() {
		clear();
	}

	private static void clear() {
		points = List.of();
		landing = null;
		landingLabel = "";
	}

	@Override
	public void onTick(Minecraft mc) {
		if (isBeta()) {
			clear();
			return;
		}
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null) {
			clear();
			return;
		}
		Mode currentMode = mode.get();
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			clear();
			return;
		}
		Profile profile = resolveProfile(player, held, currentMode);
		if (profile == null) {
			clear();
			return;
		}
		// Vanilla ThrowableItemProjectile spawn: player X / eye Y - 0.1 / player Z (centered, not eye + look * 0.3).
		Vec3 pos = new Vec3(player.getX(), player.getEyeY() - 0.1, player.getZ());
		Vec3 look = player.getLookAngle();
		Vec3 vel = look.scale(profile.speed());
		// Vanilla Projectile.shootFromRotation adds the owner's known movement (Y only while airborne).
		try {
			Vec3 known = player.getKnownMovement();
			if (known != null) {
				double ky = player.onGround() ? 0.0 : known.y;
				vel = vel.add(known.x, ky, known.z);
			}
		} catch (Throwable ignored) {
			}
		List<double[]> pts = new ArrayList<>(128);
		pts.add(new double[]{pos.x, pos.y, pos.z});
		double[] land = null;
		for (int tick = 0; tick < 300; tick++) {
			// Vanilla ThrowableProjectile.tick order (26.2): applyGravity() -> applyInertia() -> move + raycast hit.
			vel = new Vec3(vel.x, vel.y - profile.gravity(), vel.z);
			double drag = isInWater(level, pos) ? profile.waterDrag() : profile.drag();
			vel = vel.scale(drag);
			Vec3 next = pos.add(vel);
			BlockHitResult hit;
			try {
				hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			} catch (Throwable t) {
				hit = null;
			}
			if (hit != null && hit.getType() != HitResult.Type.MISS) {
				Vec3 loc = hit.getLocation();
				if (loc.distanceToSqr(pos) > 1.0E-7) {
					pts.add(new double[]{loc.x, loc.y, loc.z});
				}
				land = new double[]{loc.x, loc.y, loc.z};
				break;
			}
			pos = next;
			pts.add(new double[]{pos.x, pos.y, pos.z});
			if (pos.y < level.getMinY() - 32) {
				land = new double[]{pos.x, pos.y, pos.z};
				break;
			}
		}
		if (land == null && pts.size() > 1) {
			double[] last = pts.get(pts.size() - 1);
			land = new double[]{last[0], last[1], last[2]};
		}
		points = pts;
		landing = land;
		if (land != null) {
			double dx = land[0] - player.getX();
			double dz = land[2] - player.getZ();
			int dist = (int) Math.round(Math.hypot(dx, dz));
			landingLabel = profile.landingName() + " " + dist + "m  X " + Math.round(land[0]) + " Z " + Math.round(land[2]);
		} else {
			landingLabel = "";
		}
	}

	private static Profile resolveProfile(LocalPlayer player, ItemStack held, Mode mode) {
		Item item = held.getItem();
		if (mode == Mode.BOWS && item != Items.BOW && item != Items.CROSSBOW) {
			return null;
		}
		// Pearl throw prediction has been removed (BETA / inactive).
		if (item == Items.ENDER_PEARL) {
			return null;
		}
		if (item == Items.BOW) {
			double speed = 3.0;
			if (player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
				int ticks = Math.max(0, 72000 - player.getUseItemRemainingTicks());
				double draw = ticks / 20.0;
				double f = (draw * draw + draw * 2.0) / 3.0;
				if (f > 1.0) {
					f = 1.0;
				}
				if (f < 0.05) {
					return null;
				}
				speed = f * 3.0;
			}
			return new Profile(speed, 0.05, 0.99, 0.6, "Arrow landing");
		}
		if (item == Items.CROSSBOW) {
			if (!CrossbowItem.isCharged(held)) {
				return null;
			}
			return new Profile(3.15, 0.05, 0.99, 0.6, "Bolt landing");
		}
		if (mode == Mode.BOWS) {
			return null;
		}
		if (item == Items.SNOWBALL || item == Items.EGG) {
			return new Profile(1.5, 0.03, 0.99, 0.8, "Landing");
		}
		if (item == Items.EXPERIENCE_BOTTLE) {
			return new Profile(0.7, 0.07, 0.99, 0.8, "Bottle landing");
		}
		if (item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
			return new Profile(0.5, 0.05, 0.99, 0.8, "Potion landing");
		}
		if (item == Items.WIND_CHARGE) {
			return new Profile(1.5, 0.0, 0.99, 0.8, "Wind Charge landing");
		}
		return null;
	}
}
