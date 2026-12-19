package dev.nova.client.module.impl.render;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.EspOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Player ESP (Prestige's ESP / 2D ESP / Health Indicators / Name Tags combined, original Nova
 * implementation): glowing boxes around other players with name, health and distance labels
 * through walls, plus optional tracers. Box colour follows the target's health.
 */
public final class PlayerEspModule extends Module {
	private static volatile PlayerEspModule instance;
	private static volatile List<EspOverlay.Target> snapshot = List.of();

	private final NumberSetting range = add(new NumberSetting("Range", "Maximum distance of players to show.", 96, 16, 256, 16, "m"));
	private final NumberSetting maxRender = add(new NumberSetting("Max Render", "Maximum number of player boxes drawn at once (nearest first).", 48, 8, 128, 4, ""));
	private final BoolSetting labels = add(new BoolSetting("Labels", "Show player name, health and distance above each box.", true));
	private final BoolSetting showHealth = add(new BoolSetting("Show Health", "Include current health (HP) in the label.", true));
	private final BoolSetting tracers = add(new BoolSetting("Tracers", "Draw a line from the bottom of the screen to each player.", false));
	private final BoolSetting ignoreInvisible = add(new BoolSetting("Ignore Invisible", "Skip invisible players.", true));

	private int timer = 0;

	public PlayerEspModule() {
		super("Player ESP", "Highlights other players with name, health and distance through walls.", Category.RENDER);
		instance = this;
	}

	public static boolean isActive() {
		PlayerEspModule m = instance;
		return m != null && m.isEnabled();
	}

	public static List<EspOverlay.Target> targets() {
		PlayerEspModule m = instance;
		return m != null && m.isEnabled() ? snapshot : List.of();
	}

	public static int maxRender() {
		PlayerEspModule m = instance;
		return m == null ? 48 : (int) Math.round(m.maxRender.get());
	}

	public static boolean labels() {
		PlayerEspModule m = instance;
		return m != null && m.labels.get();
	}

	public static boolean tracers() {
		PlayerEspModule m = instance;
		return m != null && m.tracers.get();
	}

	public static double rangeBlocks() {
		PlayerEspModule m = instance;
		return m == null ? 96.0 : m.range.get();
	}

	@Override
	public void onEnable() {
		timer = 0;
		snapshot = List.of();
	}

	@Override
	public void onDisable() {
		snapshot = List.of();
	}

	@Override
	public void onTick(Minecraft mc) {
		if (++timer < 2) {
			return;
		}
		timer = 0;
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level == null || player == null) {
			snapshot = List.of();
			return;
		}
		double max = range.get();
		double maxSq = max * max;
		boolean hideInvis = ignoreInvisible.get();
		boolean withHealth = showHealth.get();
		double px = player.getX();
		double py = player.getEyePosition().y;
		double pz = player.getZ();
		List<EspOverlay.Target> out = new ArrayList<>();
		for (AbstractClientPlayer p : level.players()) {
			if (p == player || p == null || !p.isAlive() || p.isSpectator()) {
				continue;
			}
			if (hideInvis && p.isInvisible()) {
				continue;
			}
			double dx = p.getX() - px;
			double dy = p.getY() + p.getBbHeight() * 0.5 - py;
			double dz = p.getZ() - pz;
			double distSq = dx * dx + dy * dy + dz * dz;
			if (distSq > maxSq) {
				continue;
			}
			AABB box = p.getBoundingBox();
			float maxHp = Math.max(1.0f, p.getMaxHealth());
			float hp = p.getHealth();
			float frac = Math.max(0.0f, Math.min(1.0f, hp / maxHp));
			int color = frac > 0.66f ? 0xFF6BE38A : (frac > 0.33f ? 0xFFFFD166 : 0xFFFF6B7A);
			String name = p.getName().getString();
			if (name == null || name.isBlank()) {
				name = "Player";
			}
			String label = name;
			if (withHealth) {
				float total = hp + p.getAbsorptionAmount();
				String hpText = Math.abs(total - Math.round(total)) < 0.05f
					? String.valueOf(Math.round(total))
					: String.format(Locale.ROOT, "%.1f", total);
				label = name + "  " + hpText + " HP";
			}
			out.add(new EspOverlay.Target(
				box.minX - 0.05, box.minY, box.minZ - 0.05,
				box.maxX + 0.05, box.maxY + 0.08, box.maxZ + 0.05,
				color, label, distSq));
		}
		snapshot = out;
	}
}
