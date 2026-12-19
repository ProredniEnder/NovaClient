package dev.nova.client.hud;

import com.google.gson.JsonObject;
import dev.nova.client.NovaClient;
import dev.nova.client.hud.elements.ArrayListElement;
import dev.nova.client.hud.elements.BaseRadarElement;
import dev.nova.client.hud.elements.DonutRegionElement;
import dev.nova.client.hud.elements.InfoElement;
import dev.nova.client.hud.elements.StaffListElement;
import dev.nova.client.hud.elements.SusChunksElement;
import dev.nova.client.hud.elements.WatermarkElement;
import dev.nova.client.ui.EspOverlay;
import dev.nova.client.ui.NotificationManager;
import dev.nova.client.ui.SusChunkOverlay;
import dev.nova.client.ui.theme.ThemeManager;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Registrira in upravlja Nova HUD elemente (prek Fabric HudElementRegistry). */
public final class HudManager {
	private static final List<HudElement> ELEMENTS = new ArrayList<>();
	private static boolean registered = false;

	private HudManager() {
	}

	public static void init() {
		if (ELEMENTS.isEmpty()) {
			ELEMENTS.add(new WatermarkElement());
			ELEMENTS.add(new ArrayListElement());
			ELEMENTS.add(new InfoElement());
			ELEMENTS.add(new DonutRegionElement());
			ELEMENTS.add(new BaseRadarElement());
			ELEMENTS.add(new SusChunksElement());
			ELEMENTS.add(new StaffListElement());
		}
		if (!registered) {
			registered = true;
			HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "hud"), HudManager::renderHud);
		}
	}

	public static List<HudElement> getElements() {
		return Collections.unmodifiableList(ELEMENTS);
	}

	public static HudElement getElement(String id) {
		for (HudElement element : ELEMENTS) {
			if (element.getId().equals(id)) {
				return element;
			}
		}
		return null;
	}

	public static void setEnabled(String id, boolean enabled) {
		HudElement element = getElement(id);
		if (element != null && element.isEnabled() != enabled) {
			element.setEnabled(enabled);
		}
	}

	private static void renderHud(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.player == null || mc.gui == null || mc.gui.screen() != null) {
			return;
		}
		try {
			if (mc.getDebugOverlay().showDebugScreen()) {
				return;
			}
		} catch (Throwable ignored) {
		}
		try {
			SusChunkOverlay.render(g, mc.font);
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] SusChunk overlay failed: {}", t.toString());
		}
		try {
			EspOverlay.render(g, mc.font);
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] ESP overlay failed: {}", t.toString());
		}
		renderAll(g, mc.font);
		try {
			dev.nova.client.ui.SpotifyLyricsOverlay.render(g, mc.font);
		} catch (Throwable ignored) {
		}
		try {
			NotificationManager.render(g, mc.font);
		} catch (Throwable ignored) {
		}
	}

	public static void renderAll(GuiGraphicsExtractor g, Font font) {
		for (HudElement element : ELEMENTS) {
			if (element.isEnabled()) {
				renderElement(g, font, element);
			}
		}
	}

	public static void renderElement(GuiGraphicsExtractor g, Font font, HudElement element) {
		int anchorX = Math.round(element.getNormX() * g.guiWidth());
		int anchorY = Math.round(element.getNormY() * g.guiHeight());
		float s = dev.nova.client.config.ConfigManager.uiScale;
		if (s < 0.1f) {
			s = 1f;
		}
		element.beginScaledFrame(anchorX, anchorY, s, g.guiWidth(), g.guiHeight());
		var pose = g.pose();
		pose.pushMatrix();
		boolean ok = false;
		try {
			pose.translate(anchorX, anchorY);
			pose.scale(s, s);
			element.render(g, font, ThemeManager.get(), 0, 0);
			ok = true;
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] HUD element {} failed: {}", element.getId(), t.toString());
		} finally {
			pose.popMatrix();
			element.finishScaledFrame(ok);
		}
	}

	// ------------------------------------------------------------------ config

	public static void writeConfig(JsonObject out) {
		for (HudElement element : ELEMENTS) {
			JsonObject o = new JsonObject();
			o.addProperty("x", element.getNormX());
			o.addProperty("y", element.getNormY());
			o.addProperty("enabled", element.isEnabled());
			out.add(element.getId(), o);
		}
	}

	public static void readConfig(JsonObject in) {
		for (HudElement element : ELEMENTS) {
			if (!in.has(element.getId()) || !in.get(element.getId()).isJsonObject()) {
				continue;
			}
			JsonObject o = in.getAsJsonObject(element.getId());
			float x = o.has("x") ? o.get("x").getAsFloat() : element.getNormX();
			float y = o.has("y") ? o.get("y").getAsFloat() : element.getNormY();
			boolean en = !o.has("enabled") || o.get("enabled").getAsBoolean();
			element.load(x, y, en);
		}
	}

	public static void resetAll() {
		for (HudElement element : ELEMENTS) {
			element.reset();
		}
	}
}
