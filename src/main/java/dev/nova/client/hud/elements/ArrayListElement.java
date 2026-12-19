package dev.nova.client.hud.elements;

import dev.nova.client.hud.HudElement;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Zgoraj desno: kompakten seznam vklopljenih modulov z animiranim prihodom. */
public final class ArrayListElement extends HudElement {
	private static final Map<String, Long> APPEAR = new HashMap<>();

	public ArrayListElement() {
		super("arraylist", "ArrayList", "Seznam vklopljenih modulov.", Anchor.RIGHT, 0.985f, 0.03f, true);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		long now = System.currentTimeMillis();
		List<Module> enabled = new ArrayList<>();
		for (Module m : ModuleManager.getModules()) {
			if (m.isEnabled()) {
				enabled.add(m);
				APPEAR.putIfAbsent(m.getName(), now);
			}
		}
		if (enabled.isEmpty()) {
			APPEAR.clear();
			setBounds(anchorX, anchorY, 0, 0);
			return;
		}
		if (APPEAR.size() > 64) {
			APPEAR.keySet().removeIf(k -> ModuleManager.getByName(k) == null || !ModuleManager.getByName(k).isEnabled());
		}
		enabled.sort(Comparator.comparingInt((Module m) -> -Render2D.width(m.getName())));

		int rowH = 11;
		int gap = 1;
		int padY = 2;
		int maxW = 0;
		for (Module m : enabled) {
			maxW = Math.max(maxW, Render2D.width(m.getName()) + 14);
		}
		int totalH = enabled.size() * rowH + (enabled.size() - 1) * gap + padY * 2;
		int left = fitLeft(maxW, true);
		int right = left + maxW;
		int top = fitTop(totalH);
		setBounds(left, top, maxW, totalH);

		int y = top + padY;
		for (Module m : enabled) {
			int rowW = Render2D.width(m.getName()) + 14;
			long first = APPEAR.getOrDefault(m.getName(), now);
			float t = Math.min(1.0f, (now - first) / 170.0f);
			float ease = 1.0f - (1.0f - t) * (1.0f - t);
			int slide = Math.round((1.0f - ease) * 14f);
			int x = right - rowW + slide;
			Render2D.roundedRect(g, x, y + 1, rowW - slide, rowH, 3, Render2D.multiplyAlpha(Render2D.withAlpha(th.panel, 0xC8), ease));
			Render2D.roundedRect(g, x + rowW - slide - 3, y + 3, 2, rowH - 4, 1, Render2D.multiplyAlpha(th.accent, ease));
			Render2D.textRight(g, font, m.getName(), x + rowW - slide - 7, y + 2, Render2D.multiplyAlpha(th.text, ease));
			y += rowH + gap;
		}
	}
}
