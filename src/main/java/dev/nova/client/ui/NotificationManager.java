package dev.nova.client.ui;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** Kompaktne slide-in toast notifikacije (zgoraj desno). */
public final class NotificationManager {
	public enum Type {INFO, SUCCESS, WARN}

	private static final class Toast {
		final String title;
		final String message;
		final Type type;
		final long created;
		final long duration = 2600L;

		Toast(String title, String message, Type type) {
			this.title = title;
			this.message = message;
			this.type = type;
			this.created = System.currentTimeMillis();
		}
	}

	private static final List<Toast> TOASTS = new ArrayList<>();
	private static final int WIDTH = 168;
	private static final int HEIGHT = 26;
	private static final int MAX = 4;

	private NotificationManager() {
	}

	public static void push(String title, String message, Type type) {
		if (!ConfigManager.notificationsEnabled) {
			return;
		}
		toast(title, message, type);
	}

	/** Toast, ki se prikaže tudi če so navadna obvestila izklopljena (npr. pomembna napaka). */
	public static void toast(String title, String message, Type type) {
		synchronized (TOASTS) {
			if (TOASTS.size() >= MAX) {
				TOASTS.remove(0);
			}
			TOASTS.add(new Toast(title, message, type));
		}
	}

	public static void info(String title, String message) {
		push(title, message, Type.INFO);
	}

	public static void success(String title, String message) {
		push(title, message, Type.SUCCESS);
	}

	public static void warn(String title, String message) {
		toast(title, message, Type.WARN);
	}

	public static void render(GuiGraphicsExtractor g, Font font) {
		long now = System.currentTimeMillis();
		List<Toast> snapshot;
		synchronized (TOASTS) {
			TOASTS.removeIf(t -> now - t.created > t.duration);
			if (TOASTS.isEmpty()) {
				return;
			}
			snapshot = new ArrayList<>(TOASTS);
		}
		Theme th = ThemeManager.get();
		float us = ConfigManager.uiScale;
		if (us < 0.1f) {
			us = 1f;
		}
		org.joml.Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			// lokalni koordinatni sistem: (0,0) = zgornji desni kot zaslona
			pose.translate(g.guiWidth(), 0f);
			pose.scale(us, us);
			int right = -6;
			int y = 6;
			// najnovejši toast je zgoraj
			for (int i = snapshot.size() - 1; i >= 0; i--) {
				Toast t = snapshot.get(i);
				long age = now - t.created;
				float in = Math.min(1.0f, age / 220.0f);
				float out = Math.min(1.0f, Math.max(0.0f, (t.duration - age) / 260.0f));
				float a = Math.min(in, out);
				if (a <= 0.001f) {
					y += HEIGHT + 4;
					continue;
				}
				float eased = Ui.easeOutCubic(in);
				int x = right - WIDTH + Math.round((1.0f - eased) * (WIDTH + 12));
				int accent = switch (t.type) {
					case SUCCESS -> th.success;
					case WARN -> th.danger;
					default -> th.accent;
				};
				String icon = switch (t.type) {
					case SUCCESS -> "check";
					case WARN -> "warn";
					default -> "info";
				};
				Render2D.shadow(g, x, y, WIDTH, HEIGHT, 8, 4, Render2D.multiplyAlpha(0x99000000, a));
				Render2D.roundedBox(g, x, y, WIDTH, HEIGHT, 8,
					Render2D.multiplyAlpha(Render2D.mix(th.panelAlt, th.panel, 0.30f), a),
					Render2D.multiplyAlpha(Render2D.withAlpha(accent, 0x88), a));
				Render2D.roundedRect(g, x + 2, y + 5, 2, HEIGHT - 10, 1, Render2D.multiplyAlpha(accent, a));
				Icons.draw(g, icon, x + 9, y + 9, Render2D.multiplyAlpha(accent, a));
				Render2D.textBold(g, font, Render2D.trim(font, t.title, WIDTH - 34), x + 23, y + 4,
					Render2D.multiplyAlpha(th.text, a));
				Render2D.text(g, font, Render2D.trim(font, t.message, WIDTH - 34), x + 23, y + 14,
					Render2D.multiplyAlpha(th.muted, a));
				y += HEIGHT + 4;
			}
		} finally {
			pose.popMatrix();
		}
	}
}
