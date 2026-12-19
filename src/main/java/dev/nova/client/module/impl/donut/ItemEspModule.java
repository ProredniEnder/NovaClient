package dev.nova.client.module.impl.donut;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.EspOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Item ESP (Prestige-style, original Nova implementation): highlights dropped item entities
 * through walls with a rarity-coloured box, floating label (count + item name) and optional tracer.
 * Only entities the server has sent are shown.
 */
public final class ItemEspModule extends Module {
	private static final Set<Item> VALUABLE = Set.of(
		Items.DIAMOND, Items.EMERALD, Items.NETHERITE_INGOT, Items.NETHERITE_SCRAP, Items.ANCIENT_DEBRIS,
		Items.TOTEM_OF_UNDYING, Items.ENDER_PEARL, Items.ELYTRA, Items.TRIDENT, Items.ENCHANTED_GOLDEN_APPLE,
		Items.GOLDEN_APPLE, Items.OBSIDIAN, Items.EXPERIENCE_BOTTLE, Items.WIND_CHARGE, Items.MACE, Items.SHULKER_BOX);

	private static volatile ItemEspModule instance;
	private static volatile List<EspOverlay.Target> snapshot = List.of();

	private final NumberSetting range = add(new NumberSetting("Range", "Maximum distance of dropped items to show.", 64, 16, 160, 8, "m"));
	private final NumberSetting maxRender = add(new NumberSetting("Max Render", "Maximum number of item labels/boxes drawn at once (nearest first).", 48, 8, 200, 4, ""));
	private final BoolSetting onlyValuable = add(new BoolSetting("Only Valuable", "Only show rare, enchanted, damageable (gear) or valuable items.", false));
	private final BoolSetting labels = add(new BoolSetting("Labels", "Show item name, count and distance above each box.", true));
	private final BoolSetting tracers = add(new BoolSetting("Tracers", "Draw a line from the bottom of the screen to each item.", false));

	private int timer = 0;

	public ItemEspModule() {
		super("Item ESP", "Highlights dropped items through walls with floating labels.", Category.BASEFINDING);
		instance = this;
	}

	public static boolean isActive() {
		ItemEspModule m = instance;
		return m != null && m.isEnabled();
	}

	public static List<EspOverlay.Target> targets() {
		ItemEspModule m = instance;
		return m != null && m.isEnabled() ? snapshot : List.of();
	}

	public static int maxRender() {
		ItemEspModule m = instance;
		return m == null ? 48 : (int) Math.round(m.maxRender.get());
	}

	public static boolean labels() {
		ItemEspModule m = instance;
		return m != null && m.labels.get();
	}

	public static boolean tracers() {
		ItemEspModule m = instance;
		return m != null && m.tracers.get();
	}

	public static double rangeBlocks() {
		ItemEspModule m = instance;
		return m == null ? 64.0 : m.range.get();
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
		if (++timer < 3) {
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
		boolean valuableOnly = onlyValuable.get();
		double px = player.getX();
		double py = player.getEyePosition().y;
		double pz = player.getZ();
		List<EspOverlay.Target> out = new ArrayList<>();
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof ItemEntity itemEntity) || !itemEntity.isAlive()) {
				continue;
			}
			ItemStack stack = itemEntity.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			double dx = itemEntity.getX() - px;
			double dy = (itemEntity.getY() + 0.15) - py;
			double dz = itemEntity.getZ() - pz;
			double distSq = dx * dx + dy * dy + dz * dz;
			if (distSq > maxSq) {
				continue;
			}
			boolean valuable = isValuable(stack);
			if (valuableOnly && !valuable) {
				continue;
			}
			AABB box = itemEntity.getBoundingBox();
			int color = colorFor(stack, valuable);
			String name = stack.getHoverName().getString();
			if (name == null || name.isBlank()) {
				name = "Item";
			}
			int count = stack.getCount();
			String label = count > 1 ? count + "x " + name : name;
			out.add(new EspOverlay.Target(
				box.minX - 0.04, box.minY - 0.02, box.minZ - 0.04,
				box.maxX + 0.04, box.maxY + 0.06, box.maxZ + 0.04,
				color, label, distSq));
		}
		snapshot = out;
	}

	private static boolean isValuable(ItemStack stack) {
		if (stack.getRarity() != Rarity.COMMON || stack.isEnchanted() || stack.isDamageableItem()) {
			return true;
		}
		return VALUABLE.contains(stack.getItem());
	}

	private static int colorFor(ItemStack stack, boolean valuable) {
		Rarity rarity = stack.getRarity();
		if (rarity == Rarity.EPIC) {
			return 0xFFFFC857;
		}
		if (rarity == Rarity.RARE) {
			return 0xFF6CB6FF;
		}
		if (rarity == Rarity.UNCOMMON) {
			return 0xFF7FE08A;
		}
		return valuable ? 0xFFFFD166 : 0xFFE8EBF8;
	}
}
