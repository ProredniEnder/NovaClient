package dev.nova.client.hud;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * En HUD element (watermark, arraylist, info ...). Pozicija je shranjena
 * normalizirano (0..1) glede na GUI sirino/visino, zato se prilagaja resoluciji.
 */
public abstract class HudElement {
	public enum Anchor {LEFT, RIGHT}

	private final String id;
	private final String name;
	private final String description;
	private final Anchor anchor;
	private final float defaultX;
	private final float defaultY;
	private final boolean defaultEnabled;
	private float normX;
	private float normY;
	private boolean enabled;
	private int lastX;
	private int lastY;
	private int lastW;
	private int lastH;
	// Okvir za skaliranje (nastavi HudManager tik pred renderjem)
	private int frameAnchorX;
	private int frameAnchorY;
	private int frameGuiW;
	private int frameGuiH;
	private float frameScale = 1f;

	protected HudElement(String id, String name, String description, Anchor anchor, float defaultX, float defaultY, boolean defaultEnabled) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.anchor = anchor;
		this.defaultX = defaultX;
		this.defaultY = defaultY;
		this.defaultEnabled = defaultEnabled;
		this.normX = defaultX;
		this.normY = defaultY;
		this.enabled = defaultEnabled;
	}

	public String getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public Anchor getAnchor() {
		return anchor;
	}

	public float getNormX() {
		return normX;
	}

	public float getNormY() {
		return normY;
	}

	public void setNormPosition(float x, float y) {
		float nx = Math.max(0.0f, Math.min(1.0f, x));
		float ny = Math.max(0.0f, Math.min(1.0f, y));
		if (nx != normX || ny != normY) {
			normX = nx;
			normY = ny;
			ConfigManager.markDirty();
		}
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean value) {
		if (enabled != value) {
			enabled = value;
			ConfigManager.markDirty();
		}
	}

	/** Screen-space bounds iz zadnjega renderja (uporablja HUD editor). */
	public int getLastX() {
		return lastX;
	}

	public int getLastY() {
		return lastY;
	}

	public int getLastW() {
		return lastW;
	}

	public int getLastH() {
		return lastH;
	}

	protected void setBounds(int x, int y, int w, int h) {
		this.lastX = x;
		this.lastY = y;
		this.lastW = w;
		this.lastH = h;
	}

	/** Pokliče HudManager pred renderjem elementa (pose je preveden na anchor in skaliran). */
	void beginScaledFrame(int anchorX, int anchorY, float scale, int guiW, int guiH) {
		this.frameAnchorX = anchorX;
		this.frameAnchorY = anchorY;
		this.frameScale = scale <= 0.01f ? 1f : scale;
		this.frameGuiW = guiW;
		this.frameGuiH = guiH;
	}

	/** Lokalni levi rob tako, da element po skaliranju ostane znotraj zaslona (4px rob). */
	protected int fitLeft(int w, boolean rightAnchor) {
		int preferred = rightAnchor ? -w : 0;
		float screenLeft = frameAnchorX + preferred * frameScale;
		float maxLeft = frameGuiW - 4f - w * frameScale;
		screenLeft = Math.max(4f, Math.min(maxLeft, screenLeft));
		return Math.round((screenLeft - frameAnchorX) / frameScale);
	}

	/** Lokalni zgornji rob tako, da element po skaliranju ostane znotraj zaslona (4px rob). */
	protected int fitTop(int h) {
		float screenTop = frameAnchorY;
		float maxTop = frameGuiH - 4f - h * frameScale;
		screenTop = Math.max(4f, Math.min(maxTop, screenTop));
		return Math.round((screenTop - frameAnchorY) / frameScale);
	}

	/** Pretvori lokalne bounds iz renderja v zaslonske koordinate (za HUD editor). */
	void finishScaledFrame(boolean ok) {
		if (!ok || lastW <= 0 || lastH <= 0) {
			lastX = 0;
			lastY = 0;
			lastW = 0;
			lastH = 0;
			return;
		}
		float sx = frameAnchorX + lastX * frameScale;
		float sy = frameAnchorY + lastY * frameScale;
		lastX = Math.round(sx);
		lastY = Math.round(sy);
		lastW = Math.round(lastW * frameScale);
		lastH = Math.round(lastH * frameScale);
	}

	public void reset() {
		setNormPosition(defaultX, defaultY);
		setEnabled(defaultEnabled);
	}

	public void load(float x, float y, boolean en) {
		setNormPosition(x, y);
		setEnabled(en);
	}

	/**
	 * @param anchorX za LEFT = levi rob, za RIGHT = desni rob (GUI koordinate)
	 * @param anchorY zgornji rob
	 */
	public abstract void render(GuiGraphicsExtractor g, Font font, Theme theme, int anchorX, int anchorY);
}
