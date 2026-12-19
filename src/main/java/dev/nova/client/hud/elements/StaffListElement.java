package dev.nova.client.hud.elements;

import dev.nova.client.hud.HudElement;
import dev.nova.client.module.impl.player.StaffDetectorModule;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.Fonts;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** HUD lista trenutno online osebja (Staff Detector, npr. na DonutSMP). */
public final class StaffListElement extends HudElement {
	private static final int W = 150;

	public StaffListElement() {
		super("staff_list", "Staff Online", "Online staff detected from the tab list (Staff Detector).", Anchor.LEFT, 0.012f, 0.105f, false);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		boolean active = StaffDetectorModule.isModuleActive();
		boolean watching = StaffDetectorModule.isWatching();
		List<String> staff = watching ? StaffDetectorModule.getStaff() : List.of();
		int rows = watching ? Math.min(8, Math.max(1, staff.size())) : 1;
		int h = 17 + rows * 12 + 3;
		int left = fitLeft(W, false);
		int top = fitTop(h);
		setBounds(left, top, W, h);

		Render2D.shadow(g, left, top, W, h, 7, 3, 0x60000000);
		Render2D.roundedBox(g, left, top, W, h, 7, Render2D.withAlpha(th.panel, 0xE6), Render2D.withAlpha(0xFFFFFFFF, 0x2E));
		// rdec/pink obarvana crtica za staff
		Render2D.roundedRect(g, left + 2, top + 5, 2, 8, 1, Render2D.withAlpha(th.danger, 0xDD));
		Fonts.SMALL_BOLD.draw(g, "STAFF ONLINE", left + 9, top + 5, Render2D.multiplyAlpha(th.muted, 0.88f));
		if (watching) {
			Fonts.SMALL_BOLD.drawRight(g, String.valueOf(staff.size()), left + W - 8, top + 5,
				staff.isEmpty() ? Render2D.multiplyAlpha(th.muted, 0.8f) : Render2D.mix(th.danger, th.text, 0.2f));
		}
		int y = top + 17;
		if (!active) {
			Fonts.SMALL.draw(g, "Detector is off", left + 9, y + 2, Render2D.multiplyAlpha(th.muted, 0.7f));
			return;
		}
		if (!watching) {
			Fonts.SMALL.draw(g, "Waiting for DonutSMP...", left + 9, y + 2, Render2D.multiplyAlpha(th.muted, 0.7f));
			return;
		}
		if (staff.isEmpty()) {
			Fonts.SMALL.draw(g, "No staff online", left + 9, y + 2, Render2D.multiplyAlpha(th.muted, 0.75f));
			return;
		}
		for (int i = 0; i < Math.min(8, staff.size()); i++) {
			int col = Render2D.mix(th.danger, 0xFFFF7A93, 0.35f);
			Render2D.roundedRect(g, left + 9, y + 4, 4, 4, 2, col);
			Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, staff.get(i), W - 26), left + 17, y + 2, th.text);
			y += 12;
		}
	}
}
