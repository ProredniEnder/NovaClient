package dev.nova.client.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import dev.nova.client.render.Render2D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Vektorske line ikone (gladki anti-aliased atlas icons.png, 32px celice).
 * Isti stil kot v referenčnem UI: eye, crossed swords, chevrons, person, house, wrench ...
 */
public final class Icons {
	public static final int SIZE = 9;
	private static final int CELL = 32;
	private static final int COLS = 8;
	private static final int TEX_W = 256;
	private static final int TEX_H = 128;
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "textures/gui/icons.png");
	private static final Map<String, Integer> INDEX = new HashMap<>();

	static {
		try (var in = Icons.class.getResourceAsStream("/assets/nova/fonts/icons.json")) {
			if (in != null) {
				JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				for (Map.Entry<String, com.google.gson.JsonElement> e : root.getAsJsonObject("names").entrySet()) {
					INDEX.put(e.getKey(), e.getValue().getAsInt());
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not load icon index: {}", t.toString());
		}
	}

	private Icons() {
	}

	public static void draw(GuiGraphicsExtractor g, String id, int x, int y, int color) {
		Integer idx = INDEX.get(id);
		if (idx == null) {
			Render2D.roundedRect(g, x + 1, y + 1, 7, 7, 2, color);
			return;
		}
		int u = (idx % COLS) * CELL;
		int v = (idx / COLS) * CELL;
		g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, (float) u, (float) v, SIZE, SIZE, CELL, CELL, TEX_W, TEX_H, color);
	}
}
