package dev.nova.client.ui;

import dev.nova.client.NovaClient;
import dev.nova.client.audio.NovaSounds;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudManager;
import dev.nova.client.mods.ModInstaller;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.ColorSetting;
import dev.nova.client.setting.EnumSetting;
import dev.nova.client.setting.KeybindSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.setting.Setting;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import dev.nova.client.util.KeyUtil;
import dev.nova.client.visual.NovaVisuals;
import dev.nova.client.visual.VisualTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Nova ClickGUI v3 — kompakten steklen panel po zgledu Kuro/Prestige UI:
 * sidebar z line ikonami (Render, Combat, Movement, Player, Base Finding, Misc),
 * poševni serif naslovi, iskalnik, filtri All/Enabled, list/grid pogled,
 * kartice modulov z opisom in toggle stikalom, gladke animacije.
 */
public final class ClickGuiScreen extends Screen {
	public enum Page {
		ALL("All", "Modules", "Toggle modules, tune settings and bind keys."),
		RENDER("Render", "Modules", "Visual tweaks like fullbright and zoom."),
		COMBAT("Combat", "Modules", "PvP helpers — aim, trigger and clicking."),
		MOVEMENT("Movement", "Modules", "Movement helpers such as auto sprint."),
		PLAYER("Player", "Modules", "Player-related helpers."),
		BASEFINDING("Base Finding", "Modules", "Base hunting — suspicious chunks and base potential."),
		MISC("Misc", "Modules", "Utility modules including FPS Boost."),
		SETTINGS("Settings", "", "Client behaviour, HUD editor and info."),
		THEMES("Themes", "", "Pick a colour palette for the whole client."),
		CONFIGS("Configs", "", "Save, load and organise profiles."),
		KEYBINDS("Keybinds", "", "Rebind module toggles."),
		MODS("Mods", "", "Curated FPS mods, or browse mods & shaders on Modrinth."),
		VISUALS("Visuals", "", "Skyboxes for day & night, custom home and loading screen.");

		public final String title;
		public final String titleRest;
		public final String subtitle;

		Page(String title, String titleRest, String subtitle) {
			this.title = title;
			this.titleRest = titleRest;
			this.subtitle = subtitle;
		}

		public boolean isModulePage() {
			return ordinal() <= MISC.ordinal();
		}
	}

	private static final Page[] MODULE_NAV = {
		Page.ALL, Page.RENDER, Page.COMBAT, Page.MOVEMENT, Page.PLAYER, Page.BASEFINDING, Page.MISC
	};
	private static final Page[] GENERAL_NAV = {
		Page.SETTINGS, Page.THEMES, Page.CONFIGS, Page.KEYBINDS, Page.MODS, Page.VISUALS
	};

	private static final Identifier BRAND_EMBLEM = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "textures/gui/loading_emblem.png");

	// Virtualno platno (vse koordinate spodaj so v teh enotah)
	private static final int VW = 560;
	private static final int VH = 340;
	private static final int SIDE_X = 6;
	private static final int SIDE_Y = 6;
	private static final int SIDE_W = 124;
	private static final int SIDE_H = 328;
	private static final int CONTENT_X = 140;
	private static final int CONTENT_W = 408;
	private static final int HEADER_Y = 8;
	private static final int FILTER_Y = 36;
	private static final int BODY_X = CONTENT_X;
	private static final int BODY_Y = 56;
	private static final int BODY_W = CONTENT_W;
	private static final int BODY_H = 275;
	private static final int NAV_H = 19;
	private static final int CARD_H = 31;
	private static final int ROW_GAP = 4;
	private static final int SETTING_H = 20;
	private static final int KEY_ROW_H = 20;

	private record Hit(int x, int y, int w, int h, int button, Runnable action) {
	}

	private static final class SliderDrag {
		final NumberSetting setting;
		final int x;
		final int w;

		SliderDrag(NumberSetting setting, int x, int w) {
			this.setting = setting;
			this.x = x;
			this.w = w;
		}
	}

	private final List<Hit> hits = new ArrayList<>();
	private final Set<Module> expandedModules = Collections.newSetFromMap(new IdentityHashMap<>());
	private final Map<String, Float> anims = new HashMap<>();
	private final long openedAt = System.currentTimeMillis();

	private Page page;
	private EditBox searchBox;
	private EditBox profileBox;
	private EditBox modSearchBox;
	private boolean searchFocused = false;
	private boolean profileFocused = false;
	private boolean modSearchFocused = false;
	private boolean modTab = false;
	private boolean modrinthShaders = false;
	private int modSearchX, modSearchY, modSearchW;
	private boolean enabledOnly = false;
	private boolean gridView = false;
	private String searchQuery = "";
	private float scroll = 0f;
	private float scrollTarget = 0f;
	private float maxScroll = 0f;
	private float pageAnim = 1f;
	private SliderDrag draggingSlider = null;
	private Module bindingModule = null;
	private KeybindSetting bindingSetting = null;
	private long confirmResetUntil = 0L;
	private int profileBoxX, profileBoxY, profileBoxW;
	private int profileFieldX, profileFieldY, profileFieldW, profileFieldH;
	private int modsListTop, modsListH;
	private int mouseVX, mouseVY;
	private String pendingTooltip = null;

	// Layout (logične GUI koordinate)
	private float scale = 1f;
	private int panelX, panelY, panelW, panelH;
	private long lastFrameNs = 0L;
	private float dt = 1f / 60f;
	private float navAnimX, navAnimY, navAnimW, navAnimH;
	private boolean navAnimInit = false;
	private boolean openSoundPlayed = false;

	public ClickGuiScreen() {
		this(Page.ALL);
	}

	public ClickGuiScreen(Page page) {
		super(Component.literal("Nova Client"));
		this.page = page == null ? Page.ALL : page;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		if (searchBox == null) {
			searchBox = new EditBox(this.font, 0, 0, 90, 9, Component.literal("Search modules"));
			searchBox.setBordered(false);
			searchBox.setHint(Component.literal("Search modules"));
			searchBox.setMaxLength(40);
			searchBox.setResponder(s -> {
				searchQuery = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
				scrollTarget = 0f;
				scroll = 0f;
			});
		}
		if (profileBox == null) {
			profileBox = new EditBox(this.font, 0, 0, 100, 9, Component.literal("Profile name"));
			profileBox.setBordered(false);
			profileBox.setHint(Component.literal("New profile name..."));
			profileBox.setMaxLength(24);
		}
		if (modSearchBox == null) {
			modSearchBox = new EditBox(this.font, 0, 0, 100, 9, Component.literal("Search Modrinth mods"));
			modSearchBox.setBordered(false);
			modSearchBox.setHint(Component.literal("Search Modrinth mods..."));
			modSearchBox.setMaxLength(50);
		}
		searchBox.setVisible(true);
		profileBox.setVisible(true);
		modSearchBox.setVisible(false);
		updateLayout();
		if (!openSoundPlayed) {
			openSoundPlayed = true;
			NovaSounds.playOpen();
		}
	}

	private void updateLayout() {
		float us = ConfigManager.uiScale <= 0.05f ? 1f : ConfigManager.uiScale;
		float sx = (width * 0.70f) / VW;
		float sy = (height * 0.74f) / VH;
		float s = Math.min(sx, sy) * us;
		s = Math.max(0.30f, Math.min(1.45f, s));
		float fit = Math.min((width - 8f) / VW, (height - 8f) / VH);
		if (s > fit) {
			s = fit;
		}
		scale = Math.max(0.2f, s);
		panelW = Math.max(40, Math.round(VW * scale));
		panelH = Math.max(24, Math.round(VH * scale));
		panelX = (width - panelW) / 2;
		panelY = (height - panelH) / 2;
	}

	private double toVirtualX(double mouseX) {
		return (mouseX - panelX) / scale;
	}

	private double toVirtualY(double mouseY) {
		return (mouseY - panelY) / scale;
	}

	private void setPage(Page next) {
		if (next == null || next == page) {
			return;
		}
		page = next;
		pageAnim = 0f;
		scroll = 0f;
		scrollTarget = 0f;
		maxScroll = 0f;
		draggingSlider = null;
		confirmResetUntil = 0L;
		pendingTooltip = null;
		setSearchFocused(false);
		setProfileFocused(false);
		setModSearchFocused(false);
		if (searchBox != null && !searchQuery.isEmpty()) {
			searchBox.setValue("");
		}
	}

	private void setSearchFocused(boolean focused) {
		searchFocused = focused;
		if (focused) {
			profileFocused = false;
			if (profileBox != null) {
				profileBox.setFocused(false);
			}
			modSearchFocused = false;
			if (modSearchBox != null) {
				modSearchBox.setFocused(false);
			}
		}
		if (searchBox != null) {
			searchBox.setFocused(focused);
		}
	}

	private void setProfileFocused(boolean focused) {
		profileFocused = focused;
		if (focused) {
			searchFocused = false;
			if (searchBox != null) {
				searchBox.setFocused(false);
			}
			modSearchFocused = false;
			if (modSearchBox != null) {
				modSearchBox.setFocused(false);
			}
		}
		if (profileBox != null) {
			profileBox.setFocused(focused);
		}
	}

	private void setModSearchFocused(boolean focused) {
		modSearchFocused = focused;
		if (focused) {
			searchFocused = false;
			if (searchBox != null) {
				searchBox.setFocused(false);
			}
			profileFocused = false;
			if (profileBox != null) {
				profileBox.setFocused(false);
			}
		}
		if (modSearchBox != null) {
			modSearchBox.setFocused(focused);
		}
	}

	private static Category categoryOf(Page p) {
		return switch (p) {
			case RENDER -> Category.RENDER;
			case COMBAT -> Category.COMBAT;
			case MOVEMENT -> Category.MOVEMENT;
			case PLAYER -> Category.PLAYER;
			case BASEFINDING -> Category.BASEFINDING;
			case MISC -> Category.MISC;
			default -> null;
		};
	}

	private static String pageIcon(Page p) {
		return switch (p) {
			case ALL -> "all";
			case RENDER -> "render";
			case COMBAT -> "combat";
			case MOVEMENT -> "movement";
			case PLAYER -> "player";
			case BASEFINDING -> "basefinding";
			case MISC -> "misc";
			case SETTINGS -> "settings";
			case THEMES -> "themes";
			case CONFIGS -> "configs";
			case KEYBINDS -> "keybinds";
			case MODS -> "mods";
			case VISUALS -> "visuals";
		};
	}

	// ------------------------------------------------------------------ animation

	/** Za avtomatski SelfTest: simulira klik na virtualnih koordinatah (brez prave miške). */
	public void selftestClickVirtual(double vx, double vy, int button) {
		updateLayout();
		double lx = panelX + vx * scale;
		double ly = panelY + vy * scale;
		if (Boolean.getBoolean("nova.selftest")) {
			NovaClient.LOGGER.info("[Nova] SelfTest click virtual=({},{}) page={} scale={} uiScale={}", vx, vy, page, scale, ConfigManager.uiScale);
		}
		mouseClicked(new MouseButtonEvent(lx, ly, new net.minecraft.client.input.MouseButtonInfo(button, 0)), false);
	}

	/** Za SelfTest: simulira pomik koleščka na virtualnih koordinatah. */
	public void selftestScrollVirtual(double vx, double vy, double amount) {
		updateLayout();
		mouseScrolled(panelX + vx * scale, panelY + vy * scale, 0.0, amount);
	}

	private void tickDt() {
		long now = System.nanoTime();
		if (lastFrameNs != 0L) {
			dt = Math.max(0.001f, Math.min(0.05f, (now - lastFrameNs) / 1_000_000_000f));
		}
		lastFrameNs = now;
	}

	private float animTo(String key, float target, float speed) {
		float cur = anims.getOrDefault(key, target);
		float next = Ui.approach(cur, target, dt, speed);
		anims.put(key, next);
		return next;
	}

	private float hoverAnim(String key, boolean hover) {
		float cur = anims.getOrDefault(key, 0f);
		float next = Ui.approach(cur, hover ? 1f : 0f, dt, 20f);
		anims.put(key, next);
		return next;
	}

	// ------------------------------------------------------------------ render

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (ConfigManager.menuBlur) {
			try {
				graphics.blurBeforeThisStratum();
			} catch (Throwable ignored) {
			}
		}
		float t = Ui.easeOutCubic(Math.min(1.0f, (System.currentTimeMillis() - openedAt) / 220.0f));
		int alpha = (int) (0x8E * (0.45f + 0.55f * t));
		graphics.fill(0, 0, this.width, this.height, (alpha << 24) | 0x05070E);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		hits.clear();
		pendingTooltip = null;
		tickDt();
		try {
			updateLayout();
			int vmx = (int) Math.round(toVirtualX(mouseX));
			int vmy = (int) Math.round(toVirtualY(mouseY));
			mouseVX = vmx;
			mouseVY = vmy;
			Theme th = ThemeManager.get();
			pageAnim = Ui.approach(pageAnim, 1f, dt, 16f);

			float ease = Ui.easeOutCubic(Math.min(1.0f, (System.currentTimeMillis() - openedAt) / 200.0f));
			float zoom = 0.935f + 0.065f * ease;
			float z = scale * zoom;
			float ox = panelX + (panelW - VW * z) / 2f;
			float oy = panelY + (panelH - VH * z) / 2f + (1f - ease) * 9f * scale;

			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			try {
				pose.translate(ox, oy);
				pose.scale(z, z);
				drawWindow(g, vmx, vmy, partialTick, th);
			} finally {
				pose.popMatrix();
			}

			drawTooltip(g, mouseX, mouseY, th);
			if (bindingModule != null) {
				drawBindingModal(g, th);
			}
			NotificationManager.render(g, font);
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] ClickGUI render error", t);
		}
	}

	private void drawWindow(GuiGraphicsExtractor g, int mx, int my, float partialTick, Theme th) {
		Render2D.shadow(g, 0, 3, VW, VH, 22, 9, 0xB4000000);
		Render2D.roundedBox(g, 0, 0, VW, VH, 15, Render2D.withAlpha(th.bg, 0xF5), Render2D.lighten(th.border, 0.06f));
		Render2D.gradientV(g, 18, 1, VW - 36, 40, Render2D.withAlpha(th.accent, 0x18), 0x00000000);

		drawSidebar(g, mx, my, th);
		drawHeader(g, mx, my, th);

		int slide = Math.round((1f - Ui.easeOutCubic(pageAnim)) * 9f);
		Matrix3x2fStack pose = g.pose();
		if (slide > 0) {
			pose.pushMatrix();
			pose.translate(slide, 0);
		}
		try {
			switch (page) {
				case ALL, RENDER, COMBAT, MOVEMENT, PLAYER, BASEFINDING, MISC -> drawModulesPage(g, mx, my, th);
				case SETTINGS -> drawSettingsPage(g, mx, my, th);
				case THEMES -> drawThemesPage(g, mx, my, th);
				case CONFIGS -> drawConfigsPage(g, mx, my, th);
				case KEYBINDS -> drawKeybindsPage(g, mx, my, th);
				case MODS -> drawModsPage(g, mx, my, th);
				case VISUALS -> drawVisualsPage(g, mx, my, th);
			}
		} finally {
			if (slide > 0) {
				pose.popMatrix();
			}
		}
		drawEditBoxes(g, mx, my, partialTick, th);
	}

	private String navBadge(Page p) {
		if (p == Page.ALL) {
			return ModuleManager.enabledCount() + "/" + ModuleManager.getModules().size();
		}
		Category cat = categoryOf(p);
		if (cat != null) {
			int on = 0;
			int total = 0;
			for (Module m : ModuleManager.getByCategory(cat)) {
				total++;
				if (m.isEnabled()) {
					on++;
				}
			}
			return on + "/" + total;
		}
		if (p == Page.MODS) {
			return ModInstaller.installedCount() + "/" + ModInstaller.getCurated().size();
		}
		return null;
	}

	private void drawNavItem(GuiGraphicsExtractor g, int mx, int my, Theme th, Page p, int x, int y, int w, int h) {
		boolean selected = p == page;
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim("navh:" + p.name(), hov && !selected);
		float sel = animTo("navs:" + p.name(), selected ? 1f : 0f, 16f);
		if (!selected && hv > 0.01f) {
			Render2D.roundedRect(g, x, y, w, h, 7, Render2D.withAlpha(0xFFFFFF, (int) (0x0F * hv)));
		}
		int baseIcon = Render2D.mix(th.muted, th.text, 0.25f);
		int iconColor = Render2D.mix(Render2D.mix(baseIcon, th.text, hv), 0xFFFFFFFF, sel * 0.85f);
		Icons.draw(g, pageIcon(p), x + 8, y + 5, iconColor);
		String badge = navBadge(p);
		int badgeW = badge == null ? 0 : Render2D.width(badge);
		int labelMax = w - 22 - 8 - (badgeW > 0 ? badgeW + 4 : 2);
		int textColor = Render2D.mix(Render2D.mix(Render2D.mix(th.muted, th.text, 0.55f), th.text, hv), 0xFFFFFFFF, sel * 0.8f);
		Fonts.NAV.draw(g, Fonts.NAV.trim(p.title, Math.max(10, labelMax)), x + 22, y + 6, textColor);
		if (badge != null) {
			int bc = Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.8f), Render2D.mix(th.text, 0xFFFFFFFF, 0.5f), sel * 0.7f);
			Render2D.textRight(g, font, badge, x + w - 8, y + 6, bc);
		}
		final Page target = p;
		hit(x, y, w, h, () -> setPage(target));
	}

	private void drawSidebar(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		Render2D.roundedBox(g, SIDE_X, SIDE_Y, SIDE_W, SIDE_H, 11, Render2D.withAlpha(th.sidebar, 0xEC),
			Render2D.withAlpha(0xFFFFFFFF, 0x3A));

		// Brand: Nova emblem + Nova + RELEASE 0.1.0
		int lx = SIDE_X + 10;
		int ly = SIDE_Y + 8;
		Render2D.tex(g, BRAND_EMBLEM, 512, 512, lx - 2, ly - 1, 19, 19, -1);
		Fonts.MEDIUM_BOLD.draw(g, "Nova", lx + 20, ly - 1, th.text);
		Fonts.SMALL_BOLD.draw(g, "RELEASE 0.1.0", lx + 20, ly + 10, Render2D.multiplyAlpha(th.muted, 0.72f));

		int navX = SIDE_X + 6;
		int navW = SIDE_W - 12;
		int y = SIDE_Y + 44;
		drawSidebarLabel(g, th, "MODULES", y - 10);

		// Drseč poudarjen pill (gladko potuje med izbranimi elementi)
		int[] target = navRect(page);
		if (!navAnimInit) {
			navAnimX = target[0];
			navAnimY = target[1];
			navAnimW = target[2];
			navAnimH = target[3];
			navAnimInit = true;
		} else {
			navAnimX = Ui.approach(navAnimX, target[0], dt, 22f);
			navAnimY = Ui.approach(navAnimY, target[1], dt, 22f);
			navAnimW = Ui.approach(navAnimW, target[2], dt, 22f);
			navAnimH = Ui.approach(navAnimH, target[3], dt, 22f);
		}
		int navFill = Render2D.mix(th.accentSoft, th.panelAlt, 0.28f);
		int navBorder = Render2D.withAlpha(Render2D.lighten(th.accent, 0.25f), 0xAA);
		Render2D.shadow(g, Math.round(navAnimX), Math.round(navAnimY), Math.round(navAnimW), Math.round(navAnimH), 6, 2, Render2D.withAlpha(th.accent, 0x38));
		Render2D.roundedBox(g, Math.round(navAnimX), Math.round(navAnimY), Math.round(navAnimW), Math.round(navAnimH), 7, navFill, navBorder);

		for (Page p : MODULE_NAV) {
			drawNavItem(g, mx, my, th, p, navX, y, navW, NAV_H);
			y += NAV_H + 1;
		}
		y += 6;
		drawSidebarLabel(g, th, "GENERAL", y);
		y += 10;
		for (Page p : GENERAL_NAV) {
			drawNavItem(g, mx, my, th, p, navX, y, navW, NAV_H);
			y += NAV_H + 1;
		}
	}

	private void drawSidebarLabel(GuiGraphicsExtractor g, Theme th, String label, int y) {
		Fonts.SMALL_BOLD.draw(g, label, SIDE_X + 12, y, Render2D.multiplyAlpha(th.muted, 0.6f));
	}

	/** Virtualni pravokotnik navigacijskega elementa (za drseči poudarjen pill). */
	private static int[] navRect(Page p) {
		int navX = SIDE_X + 6;
		int navW = SIDE_W - 12;
		int y = SIDE_Y + 44;
		for (Page q : MODULE_NAV) {
			if (q == p) {
				return new int[]{navX, y, navW, NAV_H};
			}
			y += NAV_H + 1;
		}
		y += 6 + 10;
		for (Page q : GENERAL_NAV) {
			if (q == p) {
				return new int[]{navX, y, navW, NAV_H};
			}
			y += NAV_H + 1;
		}
		return new int[]{navX, SIDE_Y + 44, navW, NAV_H};
	}

	private String headerSubtitle() {
		if (page.isModulePage()) {
			Category cat = categoryOf(page);
			int total = 0;
			int on = 0;
			for (Module m : ModuleManager.getModules()) {
				if (cat != null && m.getCategory() != cat) {
					continue;
				}
				total++;
				if (m.isEnabled()) {
					on++;
				}
			}
			String s = total + (total == 1 ? " module" : " modules") + " · " + on + " enabled";
			if (!searchQuery.isEmpty()) {
				s += " · filter \"" + searchQuery + "\"";
			} else if (enabledOnly) {
				s += " · enabled only";
			}
			return s;
		}
		return page.subtitle;
	}

	private static final int SEARCH_W = 120;
	private static final int SEARCH_H = 20;

	private int searchX() {
		return CONTENT_X + CONTENT_W - SEARCH_W;
	}

	private int searchY() {
		return HEADER_Y + 1;
	}

	private void drawHeader(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		int po = Math.round((1f - Ui.easeOutCubic(pageAnim)) * 8f);
		// Poševni serif naslov: prva beseda krepka, druga navadna (kot "Movement Modules")
		Fonts.TITLE_BOLD_ITALIC.draw(g, page.title, CONTENT_X - po, HEADER_Y, th.text);
		if (!page.titleRest.isEmpty()) {
			int x2 = CONTENT_X - po + Fonts.TITLE_BOLD_ITALIC.width(page.title)
				+ Fonts.TITLE_BOLD_ITALIC.width(" ") + 1;
			Fonts.TITLE_ITALIC.draw(g, page.titleRest, x2, HEADER_Y - 1, Render2D.multiplyAlpha(th.text, 0.94f));
		}
		int subMax = page.isModulePage() ? Math.max(40, CONTENT_W - SEARCH_W - 10) : CONTENT_W;
		Render2D.text(g, font, Render2D.trim(font, headerSubtitle(), subMax), CONTENT_X, HEADER_Y + 17,
			Render2D.multiplyAlpha(th.muted, 0.92f));

		if (page.isModulePage()) {
			int sx = searchX();
			int sy = searchY();
			boolean hov = inRect(mx, my, sx, sy, SEARCH_W, SEARCH_H);
			float hv = hoverAnim("search", hov);
			int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xD0), Render2D.lighten(th.panelAlt, 0.06f), Math.max(hv, searchFocused ? 1f : 0f));
			int border = searchFocused ? Render2D.withAlpha(th.accent, 0xCC)
				: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x24), Render2D.withAlpha(0xFFFFFFFF, 0x46), hv);
			Render2D.roundedBox(g, sx, sy, SEARCH_W, SEARCH_H, 9, fill, border);
			Icons.draw(g, "search", sx + 8, sy + 5, searchFocused ? th.accent : Render2D.mix(th.muted, th.text, hv));
			if (searchBox != null) {
				searchBox.setX(sx + 21);
				searchBox.setY(sy + 6);
				searchBox.setWidth(SEARCH_W - 27);
				searchBox.setHeight(9);
			}
			drawFilterBar(g, mx, my, th);
		}
	}

	private void drawFilterBar(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		int y = FILTER_Y;
		int h = 15;
		int x = CONTENT_X;
		String[] labels = {"All", "Enabled"};
		for (int i = 0; i < labels.length; i++) {
			boolean active = enabledOnly == (i == 1);
			int w = Render2D.width(labels[i]) + 20;
			boolean hov = inRect(mx, my, x, y, w, h);
			float hv = hoverAnim("chip:" + labels[i], hov);
			float av = animTo("chipa:" + labels[i], active ? 1f : 0f, 18f);
			if (av > 0.01f) {
				Render2D.roundedBox(g, x, y, w, h, 7, Render2D.multiplyAlpha(Render2D.mix(th.accentSoft, th.panelAlt, 0.28f), 0.35f + 0.65f * av),
					Render2D.multiplyAlpha(Render2D.withAlpha(Render2D.lighten(th.accent, 0.2f), 0xAA), av));
			}
			if (av < 0.99f) {
				int bgA = (int) (0x55 * (1f - av));
				Render2D.roundedBox(g, x, y, w, h, 7, Render2D.mix(th.panelAlt, Render2D.lighten(th.panelAlt, 0.07f), hv) & 0x00FFFFFF | (bgA << 24),
					Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x22), Render2D.withAlpha(0xFFFFFFFF, 0x4A), hv));
			}
			int tcol = Render2D.mix(Render2D.mix(th.muted, th.text, hv), 0xFFFFFFFF, av);
			Render2D.textCentered(g, font, labels[i], x + w / 2, y + 4, tcol);
			final boolean wantEnabled = i == 1;
			hit(x, y, w, h, () -> {
				if (enabledOnly != wantEnabled) {
					enabledOnly = wantEnabled;
					scroll = 0f;
					scrollTarget = 0f;
				}
			});
			x += w + 5;
		}
		// List / grid preklop (desno)
		int bx2 = CONTENT_X + CONTENT_W - 15;
		int bx1 = bx2 - 17;
		drawViewButton(g, mx, my, th, bx1, y, "list", !gridView, "view:list", () -> gridView = false);
		drawViewButton(g, mx, my, th, bx2, y, "grid", gridView, "view:grid", () -> {
			gridView = true;
			scroll = 0f;
			scrollTarget = 0f;
		});
	}

	private void drawViewButton(GuiGraphicsExtractor g, int mx, int my, Theme th, int x, int y, String icon, boolean active,
								String key, Runnable action) {
		boolean hov = inRect(mx, my, x, y, 15, 15);
		float hv = hoverAnim(key, hov);
		if (active) {
			Render2D.roundedBox(g, x, y, 15, 15, 4, Render2D.mix(th.accentSoft, th.panelAlt, 0.15f),
				Render2D.withAlpha(Render2D.lighten(th.accent, 0.18f), 0xCC));
		} else {
			Render2D.roundedBox(g, x, y, 15, 15, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x08 + 0x08 * hv)),
				Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x22), Render2D.withAlpha(0xFFFFFFFF, 0x46), hv));
		}
		Icons.draw(g, icon, x + 3, y + 3, active ? 0xFFFFFFFF : Render2D.mix(th.muted, th.text, hv));
		hit(x, y, 15, 15, action);
	}

	private void drawEditBoxes(GuiGraphicsExtractor g, int mx, int my, float partialTick, Theme th) {
		if (page.isModulePage() && searchBox != null) {
			drawEditBox(g, searchBox, searchX() + 21, searchY() + 6, SEARCH_W - 27, th, "Search modules", searchFocused);
		}
		if (page == Page.CONFIGS && profileBox != null) {
			drawEditBox(g, profileBox, profileBoxX, profileBoxY, profileBoxW, th, "New profile name...", profileFocused);
		}
		if (page == Page.MODS && modTab && modSearchBox != null) {
			drawEditBox(g, modSearchBox, modSearchX + 21, modSearchY + 5, Math.max(10, modSearchW - 27), th,
				modrinthShaders ? "Search Modrinth shaders..." : "Search Modrinth mods...", modSearchFocused);
		}
	}

	/** Gladko besedilo vnosnega polja (Nunito) + utripajoč kazalec; EditBox skrbi le za vnos. */
	private void drawEditBox(GuiGraphicsExtractor g, EditBox box, int x, int y, int w, Theme th, String hint, boolean focused) {
		if (w <= 4) {
			return;
		}
		String value = box.getValue();
		g.enableScissor(x, y - 3, x + w, y + 10);
		try {
			if (value.isEmpty()) {
				Fonts.BODY.draw(g, Fonts.BODY.trim(hint, w), x, y, Render2D.multiplyAlpha(th.muted, focused ? 0.62f : 0.85f));
				if (focused && (System.currentTimeMillis() / 530L) % 2L == 0L) {
					g.fill(x, y - 1, x + 1, y + 8, th.accent);
				}
				return;
			}
			int cursor = focused ? Math.max(0, Math.min(box.getCursorPosition(), value.length())) : value.length();
			int drop = 0;
			int cursorX = Fonts.BODY.width(value.substring(0, cursor));
			while (drop < cursor && cursorX > w - 1) {
				drop++;
				cursorX = Fonts.BODY.width(value.substring(drop, cursor));
			}
			Fonts.BODY.draw(g, value.substring(drop), x, y, th.text);
			if (focused && (System.currentTimeMillis() / 530L) % 2L == 0L) {
				g.fill(x + cursorX, y - 1, x + cursorX + 1, y + 8, th.accent);
			}
		} finally {
			g.disableScissor();
		}
	}

	private void drawTooltip(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		if (pendingTooltip == null || pendingTooltip.isEmpty() || bindingModule != null) {
			return;
		}
		String text = Render2D.trim(font, pendingTooltip, 240);
		if (text.isEmpty()) {
			return;
		}
		int w = Render2D.width(text) + 14;
		int h = 16;
		int x = mx + 10;
		int y = my + 14;
		if (x + w > width - 4) {
			x = width - 4 - w;
		}
		if (y + h > height - 4) {
			y = my - h - 8;
		}
		Render2D.shadow(g, x, y, w, h, 7, 3, 0x66000000);
		Render2D.roundedBox(g, x, y, w, h, 6, Render2D.withAlpha(th.panelAlt, 0xF7), Render2D.withAlpha(th.accent, 0x66));
		Render2D.text(g, font, text, x + 7, y + 4, th.text);
	}

	// ------------------------------------------------------------------ hit helpers

	private void hit(int x, int y, int w, int h, Runnable action) {
		hit(x, y, w, h, 0, action);
	}

	private void hit(int x, int y, int w, int h, int button, Runnable action) {
		if (w > 0 && h > 0) {
			hits.add(new Hit(x, y, w, h, button, action));
		}
	}

	private void bodyHit(int x, int y, int w, int h, Runnable action) {
		bodyHit(x, y, w, h, 0, action);
	}

	private void bodyHit(int x, int y, int w, int h, int button, Runnable action) {
		clickable(x, y, w, h, button, action, BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
	}

	private void clickable(int x, int y, int w, int h, int button, Runnable action, int clipX0, int clipY0, int clipX1, int clipY1) {
		int x0 = Math.max(x, clipX0);
		int y0 = Math.max(y, clipY0);
		int x1 = Math.min(x + w, clipX1);
		int y1 = Math.min(y + h, clipY1);
		if (x1 > x0 && y1 > y0) {
			hits.add(new Hit(x0, y0, x1 - x0, y1 - y0, button, action));
		}
	}

	private void listHit(int x, int y, int w, int h, int button, Runnable action) {
		clickable(x, y, w, h, button, action, BODY_X, modsListTop, BODY_X + BODY_W, modsListTop + modsListH);
	}

	private static boolean inRect(double px, double py, int x, int y, int w, int h) {
		return w > 0 && h > 0 && px >= x && px < x + w && py >= y && py < y + h;
	}

	private static float clamp(float v, float min, float max) {
		return v < min ? min : (v > max ? max : v);
	}

	private static float clamp(double v, double min, double max) {
		return (float) Math.max(min, Math.min(max, v));
	}

	private void setTooltip(String text) {
		if (text != null && !text.isEmpty()) {
			pendingTooltip = text;
		}
	}

	// ------------------------------------------------------------------ modules page

	private List<Module> visibleModules() {
		List<Module> out = new ArrayList<>();
		if (!page.isModulePage()) {
			return out;
		}
		Category cat = categoryOf(page);
		for (Module m : ModuleManager.getModules()) {
			if (cat != null && m.getCategory() != cat) {
				continue;
			}
			if (enabledOnly && !m.isEnabled()) {
				continue;
			}
			if (!searchQuery.isEmpty()) {
				String hay = (m.getName() + " " + m.getDescription() + " " + m.getCategory().getDisplayName())
					.toLowerCase(Locale.ROOT);
				if (!hay.contains(searchQuery)) {
					continue;
				}
			}
			out.add(m);
		}
		return out;
	}

	private static boolean isExpandable(Module m) {
		return !m.getSettings().isEmpty();
	}

	private static float moduleExtra(Module m) {
		return isExpandable(m) ? 5 + m.getSettings().size() * SETTING_H + KEY_ROW_H + 4 : 0f;
	}

	private int moduleHeight(Module m, float exp) {
		return CARD_H + Math.round(exp * moduleExtra(m));
	}

	private void toggleExpanded(Module m) {
		if (!isExpandable(m)) {
			return;
		}
		if (!expandedModules.remove(m)) {
			expandedModules.add(m);
		}
	}

	private void drawModulesPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		List<Module> visible = visibleModules();
		if (visible.isEmpty()) {
			scroll = 0f;
			scrollTarget = 0f;
			maxScroll = 0f;
			drawEmptyState(g, th, "No modules found",
				searchQuery.isEmpty() ? (enabledOnly ? "No enabled modules in this category." : "This category has no modules yet.") : "Try a different search.");
			return;
		}
		if (gridView) {
			drawModulesGrid(g, mx, my, th, visible);
			return;
		}
		float[] exps = new float[visible.size()];
		int total = 4;
		for (int i = 0; i < visible.size(); i++) {
			Module m = visible.get(i);
			float target = expandedModules.contains(m) && isExpandable(m) ? 1f : 0f;
			exps[i] = animTo("exp:" + m.getName(), target, 15f);
			total += moduleHeight(m, exps[i]) + ROW_GAP;
		}
		int contentH = total - ROW_GAP + 2;
		maxScroll = Math.max(0f, contentH - BODY_H);
		scrollTarget = clamp(scrollTarget, 0f, maxScroll);
		scroll = Ui.approach(scroll, scrollTarget, dt, 16f);
		if (Math.abs(scrollTarget - scroll) < 0.3f) {
			scroll = scrollTarget;
		}

		int cardX = BODY_X;
		int cardW = BODY_W - 6;
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			int y = BODY_Y + 2 - Math.round(scroll);
			for (int i = 0; i < visible.size(); i++) {
				Module m = visible.get(i);
				int h = moduleHeight(m, exps[i]);
				if (y + h >= BODY_Y - 6 && y <= BODY_Y + BODY_H + 6) {
					drawModuleCard(g, mx, my, th, m, exps[i], cardX, y, cardW, h);
				}
				y += h + ROW_GAP;
			}
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, contentH);
	}

	private void drawModulesGrid(GuiGraphicsExtractor g, int mx, int my, Theme th, List<Module> visible) {
		int cols = 2;
		int gap = 5;
		int cw = (BODY_W - 6 - gap * (cols - 1)) / cols;
		int rows = (visible.size() + cols - 1) / cols;
		int contentH = 4 + rows * (CARD_H + gap) - gap + 2;
		maxScroll = Math.max(0f, contentH - BODY_H);
		scrollTarget = clamp(scrollTarget, 0f, maxScroll);
		scroll = Ui.approach(scroll, scrollTarget, dt, 16f);
		if (Math.abs(scrollTarget - scroll) < 0.3f) {
			scroll = scrollTarget;
		}
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			int y0 = BODY_Y + 2 - Math.round(scroll);
			for (int i = 0; i < visible.size(); i++) {
				int cx = BODY_X + (i % cols) * (cw + gap);
				int cy = y0 + (i / cols) * (CARD_H + gap);
				if (cy + CARD_H >= BODY_Y - 4 && cy <= BODY_Y + BODY_H + 4) {
					drawGridCard(g, mx, my, th, visible.get(i), cx, cy, cw, CARD_H);
				}
			}
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, contentH);
	}

	private void drawEmptyState(GuiGraphicsExtractor g, Theme th, String title, String sub) {
		int cx = BODY_X + BODY_W / 2;
		int cy = BODY_Y + BODY_H / 2 - 22;
		Render2D.roundedRect(g, cx - 17, cy - 15, 34, 34, 10, Render2D.withAlpha(th.panelAlt, 0xE0));
		Icons.draw(g, "search", cx - 4, cy - 2, th.muted);
		Render2D.textBoldCentered(g, font, title, cx, cy + 25, th.text);
		Render2D.textCentered(g, font, Render2D.trim(font, sub, Math.max(20, BODY_W - 24)), cx, cy + 38, th.muted);
	}

	private void drawScrollbar(GuiGraphicsExtractor g, Theme th, int contentH) {
		float a = hoverAnim("sbar:" + page.name() + (gridView ? ":g" : ":l"), maxScroll > 0.5f);
		if (a < 0.02f) {
			return;
		}
		int x = BODY_X + BODY_W - 3;
		Render2D.roundedRect(g, x, BODY_Y, 3, BODY_H, 1, Render2D.withAlpha(th.track, (int) (0x80 * a)));
		int thumbH = Math.max(18, (int) (BODY_H * (BODY_H / (float) Math.max(1, contentH))));
		thumbH = Math.min(BODY_H, thumbH);
		float ratio = maxScroll <= 0f ? 0f : clamp(scroll / maxScroll, 0f, 1f);
		int thumbY = BODY_Y + Math.round((BODY_H - thumbH) * ratio);
		Render2D.roundedRect(g, x, thumbY, 3, thumbH, 1, Render2D.withAlpha(Render2D.lighten(th.accent, 0.15f), (int) (0xE0 * a)));
	}

	private void drawModuleCard(GuiGraphicsExtractor g, int mx, int my, Theme th, Module m, float exp, int x, int y, int w, int h) {
		boolean enabled = m.isEnabled();
		boolean expandable = isExpandable(m);
		boolean hovHeader = inRect(mx, my, x, y, w, CARD_H);
		float hv = hoverAnim("card:" + m.getName(), hovHeader && exp < 0.5f);
		float onProg = animTo("mod:" + m.getName(), enabled ? 1f : 0f, 16f);

		int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xE2), Render2D.withAlpha(Render2D.mix(th.panelAlt, th.accent, 0.12f), 0xEE), onProg);
		fill = Render2D.lighten(fill, 0.035f * hv);
		int border = enabled ? Render2D.withAlpha(th.accent, 0x99)
			: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x16), Render2D.withAlpha(0xFFFFFFFF, 0x38), hv);
		if (exp > 0.05f) {
			border = Render2D.mix(border, Render2D.withAlpha(Render2D.lighten(th.accent, 0.1f), 0xB0), Math.min(1f, exp));
		}
		Render2D.roundedBox(g, x, y, w, h, 8, fill, border);

		int sw = 23;
		int sh = 11;
		int sx = x + w - sw - 10;
		int sy = y + (CARD_H - sh) / 2;

		int nameMax = sx - 10 - (x + 12) - (expandable ? 14 : 0) - (m.isBeta() ? 36 : 0);
		int nameColor = Render2D.mix(th.text, 0xFFFFFFFF, hv * 0.7f);
		String shownName = Fonts.MODULE_NAME.trim(m.getName(), Math.max(20, nameMax));
		Fonts.MODULE_NAME.draw(g, shownName, x + 12, y + 6, nameColor);
		if (m.isBeta()) {
			drawBetaBadge(g, x + 12 + Fonts.MODULE_NAME.width(shownName) + 6, y + 6);
		}
		Render2D.text(g, font, Render2D.trim(font, m.getDescription(), Math.max(20, sx - 10 - (x + 12))), x + 12, y + 18,
			Render2D.multiplyAlpha(th.muted, 0.80f + 0.12f * hv));

		boolean hovSwitch = inRect(mx, my, sx - 2, sy - 2, sw + 4, sh + 4);
		Ui.switchControl(g, sx, sy, sw, sh, onProg, hovSwitch || hovHeader, th);

		if (expandable) {
			int ccx = sx - 15;
			int ccol = Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.9f), th.text, hv);
			Icons.draw(g, exp > 0.05f ? "chevron_down" : "chevron_right", ccx - 4, y + CARD_H / 2 - 4, ccol);
			bodyHit(x, y, sx - 22 - x, CARD_H, () -> toggleExpanded(m));
		}
		bodyHit(x, y, w, CARD_H, 1, m::toggle);
		bodyHit(sx - 3, sy - 3, sw + 6, sh + 6, m::toggle);

		if (expandable && exp > 0.01f) {
			int top = y + CARD_H;
			int full = Math.round(moduleExtra(m) * Ui.easeOutCubic(exp));
			int clipTop = Math.max(top + 1, BODY_Y);
			int clipBottom = Math.min(top + 1 + full, BODY_Y + BODY_H);
			if (clipBottom > clipTop) {
				Render2D.fill(g, x + 12, top, w - 24, 1, Render2D.withAlpha(0xFFFFFF, 0x12));
				g.enableScissor(BODY_X, clipTop, BODY_X + BODY_W, clipBottom);
				try {
					int cy = top + 5;
					for (Setting<?> setting : m.getSettings()) {
						drawSettingRow(g, th, m, setting, x + 12, cy, w - 24, mx, my);
						cy += SETTING_H;
					}
					drawKeybindRow(g, th, m, x + 12, cy, w - 24, mx, my);
				} finally {
					g.disableScissor();
				}
			}
		}
	}

	private void drawGridCard(GuiGraphicsExtractor g, int mx, int my, Theme th, Module m, int x, int y, int w, int h) {
		boolean enabled = m.isEnabled();
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim("gcard:" + m.getName(), hov);
		float onProg = animTo("mod:" + m.getName(), enabled ? 1f : 0f, 16f);
		int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xE2), Render2D.withAlpha(Render2D.mix(th.panelAlt, th.accent, 0.12f), 0xEE), onProg);
		fill = Render2D.lighten(fill, 0.04f * hv);
		int border = enabled ? Render2D.withAlpha(th.accent, 0x99)
			: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x16), Render2D.withAlpha(0xFFFFFFFF, 0x38), hv);
		Render2D.roundedBox(g, x, y, w, h, 8, fill, border);
		int sw = 23;
		int sh = 11;
		int sx = x + w - sw - 9;
		int sy = y + (h - sh) / 2;
		String gridName = Fonts.MODULE_NAME.trim(m.getName(), Math.max(20, sx - 8 - (x + 10) - (m.isBeta() ? 36 : 0)));
		Fonts.MODULE_NAME.draw(g, gridName, x + 10, y + 6,
			Render2D.mix(th.text, 0xFFFFFFFF, hv * 0.7f));
		if (m.isBeta()) {
			drawBetaBadge(g, x + 10 + Fonts.MODULE_NAME.width(gridName) + 6, y + 6);
		}
		Render2D.text(g, font, Render2D.trim(font, m.getDescription(), Math.max(20, sx - 8 - (x + 10))), x + 10, y + 18,
			Render2D.multiplyAlpha(th.muted, 0.8f));
		boolean hovSwitch = inRect(mx, my, sx - 2, sy - 2, sw + 4, sh + 4);
		Ui.switchControl(g, sx, sy, sw, sh, onProg, hovSwitch || hov, th);
		bodyHit(x, y, w - sw - 14, h, () -> {
			gridView = false;
			if (isExpandable(m)) {
				expandedModules.add(m);
			}
			scroll = 0f;
			scrollTarget = 0f;
		});
		bodyHit(x, y, w, h, 1, m::toggle);
		bodyHit(sx - 3, sy - 3, sw + 6, sh + 6, m::toggle);
	}

	private void drawBetaBadge(GuiGraphicsExtractor g, int x, int y) {
		int w = Fonts.SMALL_BOLD.width("BETA") + 10;
		int h = 11;
		Render2D.roundedBox(g, x, y, w, h, 4, Render2D.withAlpha(0xFFFFB454, 0x2E), Render2D.withAlpha(0xFFFFB454, 0xB8));
		Fonts.SMALL_BOLD.drawCentered(g, "BETA", x + w / 2, y + 2, 0xFFFFD08A);
	}

	// ------------------------------------------------------------------ settings rows

	private void drawSettingRow(GuiGraphicsExtractor g, Theme th, Module module, Setting<?> setting, int x, int y, int w, int mx, int my) {
		String animKey = "set:" + module.getName() + ":" + setting.getName();
		if (setting instanceof BoolSetting b) {
			boolean hov = inRect(mx, my, x - 4, y, w + 8, SETTING_H);
			float hv = hoverAnim(animKey, hov);
			if (hv > 0.01f) {
				Render2D.roundedRect(g, x - 4, y, w + 8, SETTING_H, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x0C * hv)));
			}
			Render2D.text(g, font, Render2D.trim(font, setting.getName(), w - 28), x, y + 6,
				Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.25f + 0.75f * hv));
			int sw = 18;
			int sh = 9;
			int sx = x + w - sw;
			int sy = y + (SETTING_H - sh) / 2;
			float prog = animTo(animKey + ":v", b.get() ? 1f : 0f, 18f);
			Ui.switchControl(g, sx, sy, sw, sh, prog, hov, th);
			if (hov) {
				setTooltip(setting.getDescription());
			}
			bodyHit(x - 4, y, w + 8, SETTING_H, b::toggle);
		} else if (setting instanceof NumberSetting n) {
			int barY = y + 13;
			boolean active = draggingSlider != null && draggingSlider.setting == n;
			boolean hovSlider = inRect(mx, my, x - 3, barY - 5, w + 6, 15);
			boolean hovLabel = inRect(mx, my, x, y, w / 2, 10);
			float hv = hoverAnim(animKey, (hovSlider || hovLabel) && !active);
			if (active || hv > 0.01f) {
				Render2D.roundedRect(g, x - 4, y, w + 8, SETTING_H, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x0A * (active ? 1f : hv))));
			}
			float hot = active ? 1f : hv;
			Render2D.text(g, font, Render2D.trim(font, setting.getName(), w - 52), x, y + 2,
				Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.25f + 0.75f * hot));
			Render2D.textRight(g, font, n.displayValue(), x + w, y + 2, Render2D.mix(th.muted, th.accent, 0.35f + 0.65f * hot));
			Render2D.roundedRect(g, x, barY, w, 2, 1, th.track);
			double ratio = Math.max(0.0, Math.min(1.0, n.getRatio()));
			int fw = (int) Math.round(w * ratio);
			if (fw > 0) {
				Render2D.roundedRect(g, x, barY, Math.max(2, fw), 2, 1, Render2D.lighten(th.accent, 0.12f * hot));
			}
			int kx = x + (int) Math.round((w - 1) * ratio);
			int ks = 5 + (hot > 0.5f ? 2 : 0);
			Render2D.roundedRect(g, kx - ks / 2, barY + 1 - ks / 2, ks, ks, ks / 2, 0xFFF4F6FF);
			int inner = Math.max(2, ks - 2);
			Render2D.roundedRect(g, kx - inner / 2, barY + 1 - inner / 2, inner, inner, inner / 2, th.accent);
			if (hovLabel) {
				setTooltip(setting.getDescription() + "  (right-click to reset)");
			}
			bodyHit(x - 3, barY - 5, w + 6, 15, () -> beginSlider(n, x, w));
			bodyHit(x - 3, barY - 5, w + 6, 15, 1, n::reset);
		} else if (setting instanceof EnumSetting<?> e) {
			boolean hov = inRect(mx, my, x - 4, y, w + 8, SETTING_H);
			float hv = hoverAnim(animKey, hov);
			if (hv > 0.01f) {
				Render2D.roundedRect(g, x - 4, y, w + 8, SETTING_H, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x0C * hv)));
			}
			String val = e.displayValue();
			int cw = Math.max(38, Render2D.width(val) + 14);
			int cx = x + w - cw;
			int cy = y + 3;
			int ch = 14;
			boolean hovChip = inRect(mx, my, cx, cy, cw, ch);
			float chv = hoverAnim(animKey + ":c", hovChip);
			Render2D.text(g, font, Render2D.trim(font, setting.getName(), w - cw - 14), x, y + 6,
				Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.25f + 0.75f * hv));
			Render2D.roundedBox(g, cx, cy, cw, ch, 4, Render2D.mix(Render2D.withAlpha(th.panel, 0xD0), th.accentSoft, chv),
				Render2D.mix(th.border, th.accent, chv));
			Render2D.textCentered(g, font, Render2D.trim(font, val, cw - 8), cx + cw / 2, cy + 3,
				Render2D.mix(th.muted, th.text, 0.3f + 0.7f * chv));
			if (hovChip) {
				setTooltip("Left-click: next option  •  Right-click: previous option");
			} else if (hov) {
				setTooltip(setting.getDescription());
			}
			bodyHit(cx, cy, cw, ch, () -> e.cycle(1));
			bodyHit(cx, cy, cw, ch, 1, () -> e.cycle(-1));
		} else if (setting instanceof ColorSetting c) {
			int sw = 10;
			int sh = 10;
			int sx = x + w - sw;
			int sy = y + (SETTING_H - sh) / 2;
			String hex = c.displayValue();
			int hexW = Render2D.width(hex);
			int ctrlX = sx - hexW - 7;
			boolean hovCtrl = inRect(mx, my, ctrlX - 4, y + 1, hexW + sw + 12, SETTING_H - 2);
			boolean hovLabel = inRect(mx, my, x - 4, y, ctrlX - x, SETTING_H);
			boolean hov = hovCtrl || hovLabel;
			float hv = hoverAnim(animKey, hov);
			if (hv > 0.01f) {
				Render2D.roundedRect(g, x - 4, y, w + 8, SETTING_H, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x0C * hv)));
			}
			Render2D.text(g, font, Render2D.trim(font, setting.getName(), ctrlX - x - 8), x, y + 6,
				Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.25f + 0.75f * hv));
			Render2D.textRight(g, font, hex, sx - 6, y + 6, Render2D.mix(th.muted, th.text, 0.25f + 0.75f * hv));
			Render2D.roundedBox(g, sx - 1, sy - 1, sw + 2, sh + 2, 3, (c.get() | 0xFF000000) | 0xFF000000,
				Render2D.mix(th.border, th.accent, hv));
			if (hovCtrl) {
				setTooltip("Click to cycle colour palette");
			} else if (hovLabel) {
				setTooltip(setting.getDescription());
			}
			bodyHit(ctrlX - 4, y + 1, hexW + sw + 12, SETTING_H - 2, c::cycle);
			bodyHit(ctrlX - 4, y + 1, hexW + sw + 12, SETTING_H - 2, 1, c::cycle);
		} else if (setting instanceof KeybindSetting k) {
			boolean hov = inRect(mx, my, x - 4, y, w + 8, SETTING_H);
			float hv = hoverAnim(animKey, hov);
			if (hv > 0.01f) {
				Render2D.roundedRect(g, x - 4, y, w + 8, SETTING_H, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x0C * hv)));
			}
			String keyLabel = k.displayValue();
			int cw = Math.max(40, Render2D.width(keyLabel) + 14);
			int cx = x + w - cw;
			int cy = y + 3;
			int ch = 14;
			boolean hovChip = inRect(mx, my, cx, cy, cw, ch);
			float chv = hoverAnim(animKey + ":c", hovChip);
			Render2D.text(g, font, Render2D.trim(font, setting.getName(), w - cw - 14), x, y + 6,
				Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.25f + 0.75f * hv));
			Render2D.roundedBox(g, cx, cy, cw, ch, 4, Render2D.mix(Render2D.withAlpha(th.panel, 0xD0), th.accentSoft, chv),
				Render2D.mix(th.border, th.accent, chv));
			Render2D.textCentered(g, font, Render2D.trim(font, keyLabel, cw - 8), cx + cw / 2, cy + 3,
				Render2D.mix(th.muted, th.text, 0.3f + 0.7f * chv));
			if (hovChip) {
				setTooltip("Click to bind a key • Right-click to clear");
			} else if (hov) {
				setTooltip(setting.getDescription());
			}
			bodyHit(cx - 2, cy - 2, cw + 4, ch + 4, () -> beginBinding(module, k));
			bodyHit(cx - 2, cy - 2, cw + 4, ch + 4, 1, () -> {
				k.set(KeyUtil.NONE);
				ConfigManager.markDirty();
				NotificationManager.push("Keybinds", module.getName() + " • " + k.getName() + " cleared", NotificationManager.Type.INFO);
			});
		} else {
			boolean hov = inRect(mx, my, x - 4, y, w + 8, SETTING_H);
			Render2D.text(g, font, setting.getName(), x, y + 6, hov ? th.text : Render2D.multiplyAlpha(th.muted, 0.95f));
			Render2D.textRight(g, font, setting.displayValue(), x + w, y + 6, th.text);
			if (hov) {
				setTooltip(setting.getDescription());
			}
		}
	}

	private void drawKeybindRow(GuiGraphicsExtractor g, Theme th, Module m, int x, int y, int w, int mx, int my) {
		Render2D.text(g, font, "Keybind", x, y + 6, Render2D.multiplyAlpha(th.muted, 0.85f));
		String keyLabel = KeyUtil.keyName(m.getKeybind());
		int kw = Math.max(46, Render2D.width(keyLabel) + 14);
		int kx = x + w - kw;
		int ky = y + 3;
		int kh = 14;
		boolean hovKey = inRect(mx, my, kx, ky, kw, kh);
		float khv = hoverAnim("kb:" + m.getName(), hovKey);
		Render2D.roundedBox(g, kx, ky, kw, kh, 4, Render2D.mix(Render2D.withAlpha(th.panel, 0xD0), th.accentSoft, khv),
			Render2D.mix(th.border, th.accent, khv));
		Render2D.textCentered(g, font, Render2D.trim(font, keyLabel, kw - 8), kx + kw / 2, ky + 3,
			Render2D.mix(th.muted, th.text, 0.3f + 0.7f * khv));
		bodyHit(kx - 2, ky - 2, kw + 4, kh + 4, () -> beginBinding(m, null));
		bodyHit(kx - 2, ky - 2, kw + 4, kh + 4, 1, () -> {
			m.setKeybind(KeyUtil.NONE);
			NotificationManager.push("Keybinds", m.getName() + " keybind cleared", NotificationManager.Type.INFO);
		});

		String resetLabel = "Reset";
		int rw = Render2D.width(resetLabel) + 12;
		int rx = kx - rw - 5;
		boolean hovReset = inRect(mx, my, rx, ky, rw, kh);
		float rhv = hoverAnim("kbr:" + m.getName(), hovReset);
		Render2D.roundedBox(g, rx, ky, rw, kh, 4, Render2D.withAlpha(th.track, (int) (0x66 + 0x66 * rhv)),
			Render2D.mix(th.border, th.accent, rhv));
		Render2D.textCentered(g, font, resetLabel, rx + rw / 2, ky + 3, Render2D.mix(th.muted, th.text, rhv));
		bodyHit(rx, ky, rw, kh, () -> {
			m.resetSettings();
			ConfigManager.markDirty();
			NotificationManager.push("Reset", m.getName() + " settings restored", NotificationManager.Type.INFO);
		});

		if (hovKey) {
			setTooltip("Click to bind a key for " + m.getName() + " • Right-click to clear");
		} else if (hovReset) {
			setTooltip("Reset " + m.getName() + " settings to defaults");
		}
	}

	// ------------------------------------------------------------------ key capture modal

	/** SelfTest helper: open the key-capture modal for a module, like clicking its keybind chip. */
	public void selftestBeginBinding(Module module) {
		beginBinding(module, null);
	}

	private void beginBinding(Module module, KeybindSetting setting) {
		if (module == null) {
			return;
		}
		bindingModule = module;
		bindingSetting = setting;
		draggingSlider = null;
		setSearchFocused(false);
		setProfileFocused(false);
	}

	private void drawBindingModal(GuiGraphicsExtractor g, Theme th) {
		g.fill(0, 0, width, height, 0x8C02040A);
		int cw = Math.min(232, width - 28);
		int ch = 72;
		int cx = (width - cw) / 2;
		int cy = (height - ch) / 2;
		Render2D.shadow(g, cx, cy, cw, ch, 16, 6, 0x99000000);
		Render2D.roundedBox(g, cx, cy, cw, ch, 12, Render2D.withAlpha(th.panelAlt, 0xFC), Render2D.withAlpha(th.accent, 0x88));
		Icons.draw(g, "keybinds", cx + cw / 2 - 4, cy + 9, th.accent);
		String target = bindingSetting != null
			? bindingModule.getName() + "  •  " + bindingSetting.getName()
			: bindingModule.getName() + "  •  Toggle";
		Render2D.textBoldCentered(g, font, "Press a key to bind", width / 2, cy + 25, th.text);
		Render2D.textCentered(g, font, Render2D.trim(font, target, cw - 20), width / 2, cy + 37, th.accent);
		Render2D.roundedRect(g, cx + 22, cy + 51, cw - 44, 1, 0, Render2D.withAlpha(0xFFFFFFFF, 0x20));
		Render2D.textCentered(g, font, "Esc cancel  •  Backspace / Delete clears bind", width / 2, cy + 56,
			Render2D.multiplyAlpha(th.muted, 0.9f));
	}

	// ------------------------------------------------------------------ shared page helpers

	private void drawSection(GuiGraphicsExtractor g, Theme th, String title, int x, int y, int w) {
		Render2D.roundedRect(g, x, y + 1, 2, 7, 1, th.accent);
		String label = title.toUpperCase(Locale.ROOT);
		int tw = Render2D.textSmall(g, label, x + 7, y + 2, Render2D.multiplyAlpha(th.muted, 0.85f));
		int lineX = x + 7 + tw + 7;
		if (lineX < x + w) {
			Render2D.fill(g, lineX, y + 5, x + w - lineX, 1, Render2D.withAlpha(0xFFFFFFFF, 0x18));
		}
	}

	private void beginScroll(int contentH) {
		maxScroll = Math.max(0f, contentH - BODY_H);
		scrollTarget = clamp(scrollTarget, 0f, maxScroll);
		scroll = Ui.approach(scroll, scrollTarget, dt, 16f);
		if (Math.abs(scrollTarget - scroll) < 0.3f) {
			scroll = scrollTarget;
		}
	}

	// ------------------------------------------------------------------ settings page

	private void drawSettingsPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		int contentH = 279;
		beginScroll(contentH);
		int x = BODY_X;
		int w = BODY_W - 6;
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			int y = BODY_Y - Math.round(scroll);

			drawSection(g, th, "General", x, y, w);
			y += 13;
			int cardH = 48;
			Render2D.roundedBox(g, x, y, w, cardH, 8, Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.withAlpha(0xFFFFFFFF, 0x20));
			int rowX = x + 8;
			int rowW = w - 16;
			drawToggleRow(g, th, rowX, y + 1, rowW, "Notifications", "Show toasts when modules toggle and mods install.",
				ConfigManager.notificationsEnabled, () -> {
					ConfigManager.notificationsEnabled = !ConfigManager.notificationsEnabled;
					ConfigManager.markDirty();
				}, mx, my, "notif");
			drawToggleRow(g, th, rowX, y + 24, rowW, "Menu Blur", "Blur the world behind the ClickGUI and HUD editor.",
				ConfigManager.menuBlur, () -> {
					ConfigManager.menuBlur = !ConfigManager.menuBlur;
					ConfigManager.markDirty();
				}, mx, my, "blur");
			y += cardH + 9;

			drawSection(g, th, "Tools", x, y, w);
			y += 13;
			int toolsH = 54;
			Render2D.roundedBox(g, x, y, w, toolsH, 8, Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.withAlpha(0xFFFFFFFF, 0x20));
			int bx = x + 8;
			int bw = (w - 16 - 6) / 2;
			int by = y + 7;
			int bh = 18;
			drawButton(g, mx, my, bx, by, bw, bh, "Open HUD Editor", "tools:hud", th.accent,
				Render2D.lighten(th.accent, 0.14f), 0xFFFFFFFF, Render2D.lighten(th.accent, 0.2f), () -> {
					ConfigManager.saveNow();
					if (minecraft != null && minecraft.gui != null) {
						minecraft.gui.setScreen(new HudEditorScreen());
					}
				});
			drawButton(g, mx, my, bx + bw + 6, by, bw, bh, "Open Mods", "tools:mods", th.track,
				Render2D.lighten(th.track, 0.12f), th.text, Render2D.withAlpha(0xFFFFFFFF, 0x2C), () -> setPage(Page.MODS));
			int by2 = y + 29;
			Module donutMode = ModuleManager.getByName("DonutSMP Mode");
			boolean dm = donutMode != null && donutMode.isEnabled();
			drawButton(g, mx, my, bx, by2, bw, bh, dm ? "DonutSMP Mode: ON" : "Enable DonutSMP Mode", "tools:donut",
				dm ? th.accentSoft : th.track, dm ? Render2D.withAlpha(th.accent, 0x44) : Render2D.lighten(th.track, 0.12f),
				dm ? Render2D.mix(th.accent, th.text, 0.35f) : th.text, dm ? Render2D.withAlpha(th.accent, 0xAA) : Render2D.withAlpha(0xFFFFFFFF, 0x2C),
				() -> {
					Module m = ModuleManager.getByName("DonutSMP Mode");
					if (m != null) {
						m.toggle();
					}
				});
			drawButton(g, mx, my, bx + bw + 6, by2, bw, bh, "Reset HUD Positions", "tools:resethud", th.track,
				Render2D.lighten(th.track, 0.12f), th.text, Render2D.withAlpha(0xFFFFFFFF, 0x2C), () -> {
					HudManager.resetAll();
					ConfigManager.markDirty();
					NotificationManager.info("HUD", "HUD positions reset");
				});
			y += toolsH + 9;

			// Interface: globalna velikost UI
			drawSection(g, th, "Interface", x, y, w);
			y += 13;
			int uiH = 26;
			Render2D.roundedBox(g, x, y, w, uiH, 8, Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.withAlpha(0xFFFFFFFF, 0x20));
			int uiTx = x + 9;
			int uiLabelW = Render2D.text(g, font, "UI Scale", uiTx, y + 9, th.text);
			Render2D.text(g, font, Render2D.trim(font, "Size of ClickGUI, HUD, toasts and overlays.",
				Math.max(20, w - 18 - uiLabelW - 8 - 84)), uiTx + uiLabelW + 8, y + 9, Render2D.multiplyAlpha(th.muted, 0.75f));
			String pct = Math.round(ConfigManager.uiScale * 100f) + "%";
			int pctW = Math.max(36, Render2D.width(pct) + 12);
			int plusX = x + w - 8 - 16;
			int valX = plusX - 4 - pctW;
			int minusX = valX - 4 - 16;
			int btnY = y + (uiH - 16) / 2;
			drawMiniButton(g, th, mx, my, minusX, btnY, "-", "ui:minus",
				() -> ConfigManager.setUiScale(ConfigManager.uiScale - ConfigManager.UI_SCALE_STEP),
				ConfigManager.uiScale > ConfigManager.UI_SCALE_MIN + 0.001f);
			drawMiniButton(g, th, mx, my, plusX, btnY, "+", "ui:plus",
				() -> ConfigManager.setUiScale(ConfigManager.uiScale + ConfigManager.UI_SCALE_STEP),
				ConfigManager.uiScale < ConfigManager.UI_SCALE_MAX - 0.001f);
			boolean hovVal = inRect(mx, my, valX, btnY, pctW, 16);
			float vhv = hoverAnim("ui:val", hovVal);
			Render2D.roundedRect(g, valX, btnY, pctW, 16, 4, Render2D.withAlpha(0xFFFFFF, (int) (0x08 + 0x0C * vhv)));
			Render2D.textCentered(g, font, pct, valX + pctW / 2, btnY + 4, Render2D.mix(th.text, 0xFFFFFFFF, vhv));
			bodyHit(valX, btnY, pctW, 16, () -> ConfigManager.setUiScale(1.0f));
			if (hovVal) {
				setTooltip("Click to reset UI Scale to 100%");
			}
			y += uiH + 9;

			drawSection(g, th, "About", x, y, w);
			y += 13;
			int aboutH = 46;
			Render2D.roundedBox(g, x, y, w, aboutH, 8, Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.withAlpha(0xFFFFFFFF, 0x20));
			int tx = x + 9;
			int tw = w - 18;
			Render2D.text(g, font, Render2D.trim(font, "Nova Client " + NovaClient.VERSION + "  •  Minecraft "
				+ ModInstaller.getMcVersion() + "  •  Fabric", tw), tx, y + 7, th.text);
			Render2D.text(g, font, Render2D.trim(font, ModuleManager.getModules().size() + " modules  •  "
				+ HudManager.getElements().size() + " HUD elements  •  " + ModInstaller.getCurated().size()
				+ " curated perf mods", tw), tx, y + 18, Render2D.multiplyAlpha(th.muted, 0.95f));
			Render2D.text(g, font, Render2D.trim(font, "Config: " + ConfigManager.baseDir(), tw), tx, y + 29,
				Render2D.multiplyAlpha(th.muted, 0.7f));
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, contentH);
	}

	private void drawMiniButton(GuiGraphicsExtractor g, Theme th, int mx, int my, int x, int y, String label, String animKey,
								Runnable action, boolean enabled) {
		boolean hov = inRect(mx, my, x, y, 16, 16);
		float hv = hoverAnim(animKey, hov && enabled);
		Render2D.roundedBox(g, x, y, 16, 16, 4,
			Render2D.mix(Render2D.withAlpha(th.track, 0xAA), Render2D.withAlpha(Render2D.lighten(th.track, 0.15f), 0xEE), hv),
			Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x22), th.accent, hv));
		Render2D.textCentered(g, font, label, x + 8, y + 4, enabled ? Render2D.mix(th.text, 0xFFFFFFFF, hv) : Render2D.multiplyAlpha(th.muted, 0.5f));
		if (enabled) {
			bodyHit(x, y, 16, 16, action);
		}
	}

	private void drawButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h, String label, String animKey,
							int bg, int bgHover, int fg, int border, Runnable action) {
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim(animKey, hov);
		Render2D.roundedBox(g, x, y, w, h, 5, Render2D.mix(bg, bgHover, hv), border);
		Render2D.textCentered(g, font, label, x + w / 2, y + (h - 8) / 2, fg);
		bodyHit(x, y, w, h, action);
	}

	private void drawToggleRow(GuiGraphicsExtractor g, Theme th, int x, int y, int w, String title, String desc,
							   boolean value, Runnable onToggle, int mx, int my, String animKey) {
		boolean hov = inRect(mx, my, x, y, w, 23);
		float hv = hoverAnim("tr:" + animKey, hov);
		if (hv > 0.01f) {
			Render2D.roundedRect(g, x - 4, y, w + 8, 23, 5, Render2D.withAlpha(0xFFFFFF, (int) (0x0E * hv)));
		}
		Render2D.text(g, font, title, x, y + 2, Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.3f + 0.7f * hv));
		Render2D.text(g, font, Render2D.trim(font, desc, w - 28), x, y + 13, Render2D.multiplyAlpha(th.muted, 0.7f));
		int sw = 20;
		int sh = 10;
		int sx = x + w - sw;
		int sy = y + (23 - sh) / 2;
		float prog = animTo("trv:" + animKey, value ? 1f : 0f, 18f);
		Ui.switchControl(g, sx, sy, sw, sh, prog, hov, th);
		bodyHit(x - 4, y, w + 8, 23, onToggle);
	}

	// ------------------------------------------------------------------ themes page

	private void drawThemesPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		List<Theme> themes = ThemeManager.THEMES;
		int cols = BODY_W >= 320 ? 3 : 2;
		int gap = 7;
		int cardW = (BODY_W - 2 - gap * (cols - 1)) / cols;
		int cardH = 62;
		int rows = (themes.size() + cols - 1) / cols;
		int total = rows * (cardH + gap) - gap;
		beginScroll(total);
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			for (int i = 0; i < themes.size(); i++) {
				int cx = BODY_X + (i % cols) * (cardW + gap);
				int cy = BODY_Y - Math.round(scroll) + (i / cols) * (cardH + gap);
				if (cy + cardH < BODY_Y - 2 || cy > BODY_Y + BODY_H + 2) {
					continue;
				}
				drawThemeCard(g, th, themes.get(i), cx, cy, cardW, cardH, mx, my);
			}
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, total);
	}

	private void drawThemeCard(GuiGraphicsExtractor g, Theme th, Theme t, int x, int y, int w, int h, int mx, int my) {
		boolean active = t.name.equalsIgnoreCase(ThemeManager.get().name);
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim("theme:" + t.name, hov);
		int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.lighten(th.panelAlt, 0.05f), hv);
		int border = active ? Render2D.withAlpha(th.accent, 0xCC) : Render2D.mix(th.border, Render2D.withAlpha(th.accent, 0x99), hv);
		Render2D.roundedBox(g, x, y, w, h, 8, fill, border);

		int sw = w - 14;
		int segGap = 3;
		int segW = (sw - segGap * 3) / 4;
		int[] seg = {t.bg, t.accent, Render2D.mix(t.accent, t.bg, 0.5f), t.panelAlt};
		for (int i = 0; i < 4; i++) {
			int sx = x + 7 + i * (segW + segGap);
			int ww = i == 3 ? (x + w - 7 - sx) : segW;
			Render2D.roundedRect(g, sx, y + 7, ww, 18, 4, seg[i] | 0xFF000000);
		}
		Render2D.roundedRect(g, x + 7, y + 7, sw, 1, 0, 0x22FFFFFF);

		String badge = active ? "ACTIVE" : (hv > 0.4f ? "APPLY" : null);
		int badgeW = badge == null ? 0 : Render2D.width(badge) + 8;
		if (badge != null) {
			int bx = x + w - 7 - badgeW;
			Render2D.roundedRect(g, bx, y + 30, badgeW, 11, 3, active ? th.accentSoft : Render2D.withAlpha(0xFFFFFF, 0x16));
			Render2D.text(g, font, badge, bx + 4, y + 32, active ? Render2D.mix(th.accent, th.text, 0.25f) : Render2D.multiplyAlpha(th.text, 0.85f));
		}
		int nameMax = w - 14 - (badgeW > 0 ? badgeW + 6 : 0);
		Render2D.textBold(g, font, Render2D.trim(font, t.name, Math.max(16, nameMax)), x + 8, y + 31, th.text);
		Render2D.text(g, font, Render2D.trim(font, t.description, w - 16), x + 8, y + 43, Render2D.multiplyAlpha(th.muted, 0.85f));

		hit(x, y, w, h, () -> {
			if (!t.name.equalsIgnoreCase(ThemeManager.get().name)) {
				ThemeManager.set(t);
				NotificationManager.push("Theme", t.name + " applied", NotificationManager.Type.SUCCESS);
			}
		});
	}

	// ------------------------------------------------------------------ visuals page

	private void drawVisualsPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		List<VisualTheme> themes = NovaVisuals.THEMES;
		VisualTheme cur = NovaVisuals.get();
		int x = BODY_X;
		int w = BODY_W - 6;
		int heroH = 96;
		int gap = 6;
		int cols = 2;
		int cardW = (w - gap) / 2;
		int cardH = 64;
		int rows = (themes.size() + cols - 1) / cols;
		int gridH = rows * (cardH + gap) - gap;
		int contentH = heroH + 10 + 13 + gridH + 12 + 13 + 4 * 23 + 10;
		beginScroll(contentH);
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			int y = BODY_Y - Math.round(scroll);

			// ---- hero banner of the selected visual theme
			int white = 0xFFFFFFFF;
			Render2D.texCover(g, cur.background, NovaVisuals.BG_W, NovaVisuals.BG_H, x, y, w, heroH, 0.5f, 0.42f, -1);
			Render2D.fill(g, x, y, w, heroH, 0x22050614);
			Render2D.gradientH(g, x, y, Math.min(w, 240), heroH, 0xB8050614, 0x00050614);
			Render2D.gradientV(g, x, y + 38, w, heroH - 38, 0x00000000, 0xD8050614);
			Render2D.roundedBox(g, x, y, w, heroH, 8, 0x00000000, Render2D.withAlpha(white, 0x34));
			Render2D.textSmall(g, "VISUALS  " + cur.counter() + " / " + String.format(Locale.ROOT, "%02d", themes.size()), x + 12, y + 10, Render2D.lighten(cur.accent, 0.35f));
			// tag pill: DAY + NIGHT
			String pill = "DAY + NIGHT";
			int pw = Render2D.width(pill) + 14;
			Render2D.roundedBox(g, x + w - 10 - pw, y + 8, pw, 15, 5, Render2D.withAlpha(0x0A0D1C, 0xB0), Render2D.withAlpha(cur.accent, 0xAA));
			Fonts.SMALL_BOLD.drawCentered(g, pill, x + w - 10 - pw / 2, y + 12, Render2D.lighten(cur.accent, 0.35f));
			Fonts.TITLE_BOLD_ITALIC.draw(g, cur.name, x + 11, y + 50, 0x80000000);
			Fonts.TITLE_BOLD_ITALIC.draw(g, cur.name, x + 10, y + 49, white);
			Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, cur.description, w - 24), x + 12, y + 77, Render2D.multiplyAlpha(0xFFD4DAF0, 0.92f));
			y += heroH + 10;

			// ---- theme grid
			drawSection(g, th, "Visual themes  ·  day + night skybox", x, y, w);
			y += 13;
			for (int i = 0; i < themes.size(); i++) {
				VisualTheme t = themes.get(i);
				int cx = x + (i % cols) * (cardW + gap);
				int cy = y + (i / cols) * (cardH + gap);
				boolean active = t.id.equalsIgnoreCase(cur.id);
				boolean hov = inRect(mx, my, cx, cy, cardW, cardH);
				float hv = hoverAnim("vis:" + t.id, hov);
				int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.lighten(th.panelAlt, 0.05f), hv);
				int border = active ? Render2D.withAlpha(t.accent, 0xDD) : Render2D.mix(Render2D.withAlpha(white, 0x16), Render2D.withAlpha(t.accent, 0x99), hv);
				Render2D.roundedBox(g, cx, cy, cardW, cardH, 8, fill, border);
				// preview thumbnail
				int px = cx + 5, py = cy + 5, ppw = 68, pph = cardH - 10;
				Render2D.texCover(g, t.background, NovaVisuals.BG_W, NovaVisuals.BG_H, px, py, ppw, pph, 0.5f, 0.40f, -1);
				Render2D.roundedBox(g, px, py, ppw, pph, 5, 0x00000000, Render2D.withAlpha(white, 0x30));
				int tx = px + ppw + 8;
				int tw = cx + cardW - 8 - tx;
				int nameCol = Render2D.mix(th.text, white, 0.2f + 0.5f * hv);
				Fonts.BOLD.draw(g, Render2D.trim(Fonts.BOLD, t.name, tw - 4), tx, cy + 8, active ? 0xFFFFFFFF : nameCol);
				Fonts.SMALL_BOLD.draw(g, t.tag, tx, cy + 21, Render2D.lighten(t.accent, 0.25f));
				Fonts.SMALL_BOLD.drawRight(g, t.counter(), cx + cardW - 7, cy + 9, Render2D.multiplyAlpha(th.muted, 0.75f));
				List<String> lines = wrapFont(Fonts.SMALL, t.description, tw);
				for (int li = 0; li < Math.min(2, lines.size()); li++) {
					Fonts.SMALL.draw(g, lines.get(li), tx, cy + 35 + li * 11, Render2D.multiplyAlpha(th.muted, 0.86f));
				}
				if (active) {
					Render2D.roundedRect(g, tx - 6, cy + 12, 2, 7, 1, t.accent);
				}
				final int idx = i;
				final VisualTheme picked = t;
				bodyHit(cx, cy, cardW, cardH, () -> {
					NovaVisuals.select(idx);
					NotificationManager.push("Visual", picked.name + " applied", NotificationManager.Type.SUCCESS);
				});
			}
			y += gridH + 12;

			// ---- options
			drawSection(g, th, "Home, loading & sky options", x, y, w);
			y += 13;
			drawToggleRow(g, th, x, y, w, "Custom Skybox", "Replace the overworld sky with the selected day/night skybox.",
				ConfigManager.customSky, () -> {
					ConfigManager.customSky = !ConfigManager.customSky;
					ConfigManager.markDirty();
				}, mx, my, "vis_sky");
			y += 23;
			drawCycleRow(g, th, x, y, w, "Sky Time", "AUTO follows the world clock; DAY / NIGHT forces a preview.",
				NovaVisuals.skyTime(), () -> {
					NovaVisuals.cycleSkyTime();
					NotificationManager.push("Sky Time", NovaVisuals.skyTime(), NotificationManager.Type.INFO);
				}, mx, my, "vis_time");
			y += 23;
			drawToggleRow(g, th, x, y, w, "Custom Home", "Replace the title screen with the Nova home screen.",
				ConfigManager.customHome, () -> {
					ConfigManager.customHome = !ConfigManager.customHome;
					ConfigManager.markDirty();
				}, mx, my, "vis_home");
			y += 23;
			drawToggleRow(g, th, x, y, w, "Custom Loading Screen", "Show the Nova loading screen when joining a world or server.",
				ConfigManager.customLoading, () -> {
					ConfigManager.customLoading = !ConfigManager.customLoading;
					ConfigManager.markDirty();
				}, mx, my, "vis_load");
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, contentH);
	}

	private void drawCycleRow(GuiGraphicsExtractor g, Theme th, int x, int y, int w, String title, String desc, String value,
							  Runnable onClick, int mx, int my, String animKey) {
		boolean hov = inRect(mx, my, x, y, w, 23);
		float hv = hoverAnim("tr:" + animKey, hov);
		if (hv > 0.01f) {
			Render2D.roundedRect(g, x - 4, y, w + 8, 23, 5, Render2D.withAlpha(0xFFFFFF, (int) (0x0E * hv)));
		}
		Render2D.text(g, font, title, x, y + 2, Render2D.mix(Render2D.multiplyAlpha(th.muted, 0.95f), th.text, 0.3f + 0.7f * hv));
		Render2D.text(g, font, Render2D.trim(font, desc, w - 76), x, y + 13, Render2D.multiplyAlpha(th.muted, 0.7f));
		int cw = Math.max(46, Render2D.width(value) + 18);
		int cx = x + w - cw;
		int cy = y + 5;
		int ch = 14;
		Render2D.roundedBox(g, cx, cy, cw, ch, 5, Render2D.mix(Render2D.withAlpha(th.panel, 0xD0), Render2D.withAlpha(th.accentSoft, 0xEE), hv),
			Render2D.mix(th.border, th.accent, hv));
		Render2D.textCentered(g, font, value, cx + cw / 2, cy + 3, Render2D.mix(th.muted, th.text, 0.35f + 0.65f * hv));
		bodyHit(x - 4, y, w + 8, 23, onClick);
	}

	private static List<String> wrapFont(NovaFont f, String text, int maxWidth) {
		List<String> lines = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = cur.length() == 0 ? word : cur + " " + word;
			if (f.width(test) > maxWidth && cur.length() > 0) {
				lines.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(test);
			}
		}
		if (cur.length() > 0) {
			lines.add(cur.toString());
		}
		return lines;
	}

	// ------------------------------------------------------------------ configs page

	private void drawConfigsPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		List<String> profiles = ConfigManager.listProfiles();
		int rows = (profiles.size() + 1) / 2;
		int contentH = 13 + 34 + 9 + 13 + 22 + 9 + 13 + rows * 30 + 6;
		beginScroll(contentH);
		int x = BODY_X;
		int w = BODY_W - 6;
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			int y = BODY_Y - Math.round(scroll);

			drawSection(g, th, "Active profile", x, y, w);
			y += 13;
			int cardH = 34;
			Render2D.roundedBox(g, x, y, w, cardH, 8, Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.withAlpha(th.accent, 0x55));
			long now = System.currentTimeMillis();
			boolean confirming = confirmResetUntil > now;
			String resetLabel = confirming ? "Confirm reset?" : "Reset";
			int rbw = Math.max(44, Render2D.width(resetLabel) + 16);
			int rbx = x + w - rbw - 7;
			int rby = y + (cardH - 17) / 2;
			int nameMax = rbx - (x + 18) - 6;
			Render2D.roundedRect(g, x + 9, y + 9, 5, 5, 2, th.accent);
			Render2D.textBold(g, font, Render2D.trim(font, ConfigManager.getActiveProfile(), Math.max(20, nameMax)), x + 19, y + 7, th.accent);
			Render2D.text(g, font, Render2D.trim(font, "Auto-saves modules, theme and HUD changes.", Math.max(20, nameMax)),
				x + 9, y + 20, Render2D.multiplyAlpha(th.muted, 0.8f));
			boolean hovReset = inRect(mx, my, rbx, rby, rbw, 17);
			float rvh = hoverAnim("cfg:reset", hovReset || confirming);
			int rbg = Render2D.mix(th.track, Render2D.mix(th.track, th.danger, 0.4f), rvh);
			Render2D.roundedBox(g, rbx, rby, rbw, 17, 4, rbg, Render2D.mix(th.border, th.danger, confirming ? 0.8f : rvh));
			Render2D.textCentered(g, font, resetLabel, rbx + rbw / 2, rby + 4, Render2D.mix(th.text, th.danger, confirming ? 1f : rvh));
			bodyHit(rbx, rby, rbw, 17, () -> {
				if (confirmResetUntil > System.currentTimeMillis()) {
					confirmResetUntil = 0L;
					ConfigManager.resetCurrent();
					scroll = 0f;
					scrollTarget = 0f;
					NotificationManager.push("Configs", "Profile reset to defaults", NotificationManager.Type.SUCCESS);
				} else {
					confirmResetUntil = System.currentTimeMillis() + 3000L;
					NotificationManager.info("Configs", "Click again within 3s to reset this profile");
				}
			});
			y += cardH + 9;

			drawSection(g, th, "Save as new profile", x, y, w);
			y += 13;
			int rowX = x;
			int rowW = w;
			int rowY = y;
			String saveLabel = "Save";
			int saveW = Math.max(42, Render2D.width(saveLabel) + 18);
			int ebw = rowW - saveW - 6;
			boolean hovBox = inRect(mx, my, rowX, rowY, ebw, 22);
			float bhv = hoverAnim("cfg:box", hovBox || profileFocused);
			int boxBorder = profileFocused ? th.accent
				: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x22), Render2D.withAlpha(0xFFFFFFFF, 0x40), bhv);
			Render2D.roundedBox(g, rowX, rowY, ebw, 22, 6,
				Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xD0), th.panelAlt, profileFocused ? 1f : bhv),
				profileFocused ? th.accent : boxBorder);
			profileFieldX = rowX;
			profileFieldY = rowY;
			profileFieldW = ebw;
			profileFieldH = 22;
			profileBoxX = rowX + 8;
			profileBoxY = rowY + 7;
			profileBoxW = ebw - 14;
			if (profileBox != null) {
				profileBox.setX(profileBoxX);
				profileBox.setY(profileBoxY);
				profileBox.setWidth(Math.max(20, profileBoxW));
				profileBox.setHeight(8);
			}
			int sx = rowX + rowW - saveW;
			drawButton(g, mx, my, sx, rowY, saveW, 22, saveLabel, "cfg:save", th.accent,
				Render2D.lighten(th.accent, 0.14f), 0xFFFFFFFF, Render2D.lighten(th.accent, 0.2f), this::saveProfileFromBox);
			y += 22 + 9;

			drawSection(g, th, "Profiles", x, y, w);
			y += 13;
			int gap = 7;
			int cw = (w - gap) / 2;
			int ch = 26;
			for (int i = 0; i < profiles.size(); i++) {
				String name = profiles.get(i);
				boolean isActive = name.equalsIgnoreCase(ConfigManager.getActiveProfile());
				boolean deletable = !isActive && !"default".equalsIgnoreCase(name);
				int cx = x + (i % 2) * (cw + gap);
				int cy = y + (i / 2) * (ch + 4);
				boolean hovRow = inRect(mx, my, cx, cy, cw, ch);
				float rhv = hoverAnim("cfgrow:" + name, hovRow && !isActive);
				int rborder = isActive ? Render2D.withAlpha(th.accent, 0x88)
					: Render2D.mix(th.border, Render2D.withAlpha(th.accent, 0x77), rhv);
				Render2D.roundedBox(g, cx, cy, cw, ch, 6,
					Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.lighten(th.panelAlt, 0.05f), rhv), rborder);

				int btnY = cy + 6;
				int btnH = 14;
				int right = cx + cw - 6;
				String delLabel = "x";
				int delW = 14;
				int loadW = 30;
				int activeW = Render2D.width("Active") + 10;
				int delX = -1;
				int loadX = -1;
				if (isActive) {
					int bx = right - activeW;
					Render2D.roundedRect(g, bx, btnY, activeW, btnH, 4, th.accentSoft);
					Render2D.textCentered(g, font, "Active", bx + activeW / 2, btnY + 3, Render2D.mix(th.accent, th.text, 0.25f));
					right = bx - 4;
				} else {
					loadX = right - loadW;
					Render2D.roundedBox(g, loadX, btnY, loadW, btnH, 4, Render2D.withAlpha(th.track, 0x99), Render2D.withAlpha(0xFFFFFFFF, 0x2C));
					Render2D.textCentered(g, font, "Load", loadX + loadW / 2, btnY + 3, th.text);
					right = loadX - 4;
					if (deletable) {
						delX = right - delW;
						boolean hovDel = inRect(mx, my, delX, btnY, delW, btnH);
						Render2D.roundedBox(g, delX, btnY, delW, btnH, 4,
							hovDel ? Render2D.mix(th.track, th.danger, 0.4f) : Render2D.withAlpha(th.track, 0x66),
							hovDel ? th.danger : Render2D.withAlpha(0xFFFFFFFF, 0x20));
						Render2D.textCentered(g, font, delLabel, delX + delW / 2, btnY + 3, hovDel ? 0xFFFFFFFF : th.danger);
						right = delX - 4;
					}
				}
				int nx = cx + 9;
				if (isActive) {
					Render2D.roundedRect(g, nx, cy + 11, 4, 4, 2, th.accent);
					nx += 8;
				}
				int rowNameMax = right - nx - 4;
				Render2D.text(g, font, Render2D.trim(font, name, Math.max(16, rowNameMax)), nx, cy + 9,
					isActive ? th.text : Render2D.mix(th.muted, th.text, 0.35f + 0.55f * rhv));

				if (!isActive) {
					final String target = name;
					bodyHit(cx, cy, cw, ch, () -> loadProfileAndNotify(target));
					bodyHit(loadX, btnY, loadW, btnH, () -> loadProfileAndNotify(target));
					if (deletable) {
						bodyHit(delX, btnY, delW, btnH, () -> {
							if (ConfigManager.deleteProfile(target)) {
								NotificationManager.push("Profiles", "Deleted \"" + target + "\"", NotificationManager.Type.INFO);
							} else {
								NotificationManager.warn("Profiles", "Could not delete \"" + target + "\"");
							}
						});
					}
				}
			}
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, contentH);
	}

	private void loadProfileAndNotify(String name) {
		if (name == null || name.equalsIgnoreCase(ConfigManager.getActiveProfile())) {
			return;
		}
		ConfigManager.loadProfile(name);
		scroll = 0f;
		scrollTarget = 0f;
		confirmResetUntil = 0L;
		NotificationManager.push("Profiles", "Loaded \"" + name + "\"", NotificationManager.Type.SUCCESS);
	}

	private void saveProfileFromBox() {
		if (profileBox == null) {
			return;
		}
		String name = ConfigManager.sanitize(profileBox.getValue());
		if (name.isEmpty()) {
			NotificationManager.warn("Profiles", "Enter a profile name first.");
			return;
		}
		ConfigManager.saveAsProfile(name);
		profileBox.setValue("");
		setProfileFocused(false);
		scroll = 0f;
		scrollTarget = 0f;
		NotificationManager.push("Profiles", "Saved as \"" + name + "\"", NotificationManager.Type.SUCCESS);
	}

	// ------------------------------------------------------------------ keybinds page

	private void drawKeybindsPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		List<Module> modules = ModuleManager.getModules();
		int contentH = 22 + 8 + modules.size() * 23 + 4;
		beginScroll(contentH);
		int x = BODY_X;
		int w = BODY_W - 6;
		g.enableScissor(BODY_X, BODY_Y, BODY_X + BODY_W, BODY_Y + BODY_H);
		try {
			int y = BODY_Y - Math.round(scroll);
			Render2D.roundedBox(g, x, y, w, 22, 7, Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.withAlpha(0xFFFFFFFF, 0x20));
			Icons.draw(g, "keybinds", x + 7, y + 7, th.accent);
			Render2D.text(g, font, Render2D.trim(font,
				"ClickGUI  Right Shift   •   HUD Editor  Left Alt   •   click a chip to rebind, right-click a row to clear", w - 34),
				x + 22, y + 7, Render2D.multiplyAlpha(th.muted, 0.95f));
			y += 22 + 8;
			for (Module m : modules) {
				int ry = y;
				boolean hov = inRect(mx, my, x, ry, w, 23);
				float hv = hoverAnim("kbrow:" + m.getName(), hov);
				Render2D.roundedBox(g, x, ry, w, 23, 6,
					Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xCC), Render2D.lighten(th.panelAlt, 0.035f), hv),
					Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x16), Render2D.withAlpha(th.accent, 0x66), hv));
				Render2D.roundedRect(g, x + 8, ry + 10, 5, 5, 2, m.isEnabled() ? th.success : th.track);
				String keyLabel = KeyUtil.keyName(m.getKeybind());
				int chipW = Math.max(48, Render2D.width(keyLabel) + 14);
				int chipH = 14;
				int chipX = x + w - chipW - 6;
				int chipY = ry + 4;
				int nx = x + 19;
				int nameMax = chipX - nx - 44;
				int nameW = Render2D.text(g, font, Render2D.trim(font, m.getName(), Math.max(16, nameMax)), nx, ry + 8,
					m.isEnabled() ? th.text : Render2D.mix(th.muted, th.text, 0.25f + 0.4f * hv));
				int catX = nx + nameW + 6;
				if (chipX - catX > 34) {
					Render2D.textSmall(g, Render2D.trim(font, m.getCategory().getDisplayName().toUpperCase(Locale.ROOT),
						chipX - catX - 8), catX, ry + 9, Render2D.multiplyAlpha(th.muted, 0.6f));
				}
				boolean hovChip = inRect(mx, my, chipX, chipY, chipW, chipH);
				float chv = hoverAnim("kbpage:" + m.getName(), hovChip);
				Render2D.roundedBox(g, chipX, chipY, chipW, chipH, 4,
					Render2D.mix(Render2D.withAlpha(th.panel, 0xD0), th.accentSoft, chv),
					Render2D.mix(th.border, th.accent, chv));
				Render2D.textCentered(g, font, Render2D.trim(font, keyLabel, chipW - 8), chipX + chipW / 2, chipY + 3,
					Render2D.mix(th.muted, th.text, 0.3f + 0.7f * chv));
				bodyHit(x, ry, w, 23, m::toggle);
				bodyHit(chipX - 2, chipY - 2, chipW + 4, chipH + 4, () -> beginBinding(m, null));
				bodyHit(chipX - 2, chipY - 2, chipW + 4, chipH + 4, 1, () -> {
					m.setKeybind(KeyUtil.NONE);
					NotificationManager.push("Keybinds", m.getName() + " keybind cleared", NotificationManager.Type.INFO);
				});
				bodyHit(x, ry, w, 23, 1, () -> {
					// right-click anywhere on the row clears this module's toggle key
					if (m.getKeybind() != KeyUtil.NONE) {
						m.setKeybind(KeyUtil.NONE);
						NotificationManager.push("Keybinds", m.getName() + " keybind cleared", NotificationManager.Type.INFO);
					}
				});
				if (hovChip) {
					setTooltip("Click to bind a key for " + m.getName() + " • Right-click to clear");
				}
				y += 23;
			}
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th, contentH);
	}

	// ------------------------------------------------------------------ mods page

	private void drawModsPage(GuiGraphicsExtractor g, int mx, int my, Theme th) {
		List<ModInstaller.CuratedMod> mods = ModInstaller.getCurated();
		int installed = ModInstaller.installedCount();
		int x = BODY_X;
		int w = BODY_W;
		int tabY = BODY_Y;
		int tabH = 17;

		String curatedTab = "Curated  " + installed + "/" + mods.size();
		int cw = Math.max(78, Render2D.width(curatedTab) + 20);
		int btw = Math.max(62, Render2D.width("Modrinth") + 22);
		drawModTab(g, mx, my, th, x, tabY, cw, tabH, curatedTab, !modTab, "modtab:curated", () -> {
			modTab = false;
			scroll = 0f;
			scrollTarget = 0f;
			setModSearchFocused(false);
		});
		drawModTab(g, mx, my, th, x + cw + 5, tabY, btw, tabH, "Modrinth", modTab, "modtab:modrinth", () -> {
			modTab = true;
			scroll = 0f;
			scrollTarget = 0f;
			ModInstaller.BrowseState bs = modrinthShaders ? ModInstaller.shaderBrowse() : ModInstaller.browse();
			if (bs.results.isEmpty() && !bs.loading) {
				runModrinthSearch(modSearchBox != null ? modSearchBox.getValue() : "", false);
			}
		});
		if (modSearchBox != null) {
			modSearchBox.setVisible(modTab && page == Page.MODS);
		}

		int row2Y = BODY_Y + 22;
		int listTop = BODY_Y + 46;
		int listH = Math.max(20, BODY_H - 46);
		modsListTop = listTop;
		modsListH = listH;

		if (!modTab) {
			setModSearchFocused(false);
			String refreshLabel = "Refresh";
			String installAllLabel = "Install All";
			int rw = Math.max(40, Render2D.width(refreshLabel) + 14);
			int iw = Math.max(52, Render2D.width(installAllLabel) + 16);
			int rx = x + w - rw;
			int ix = rx - iw - 5;
			int bh = 17;
			int by = tabY;
			hit(ix, by, iw, bh, ModInstaller::installAll);
			hit(rx, by, rw, bh, () -> {
				ModInstaller.refreshInstalled();
				ModInstaller.clearErrors();
				NotificationManager.info("Mods", "Mod list refreshed");
			});
			Render2D.roundedBox(g, ix, by, iw, bh, 5, Render2D.mix(th.accent, Render2D.lighten(th.accent, 0.14f), hoverAnim("mods:all", inRect(mx, my, ix, by, iw, bh))), Render2D.lighten(th.accent, 0.2f));
			Render2D.textCentered(g, font, installAllLabel, ix + iw / 2, by + (bh - 8) / 2, 0xFFFFFFFF);
			float rhv = hoverAnim("mods:refresh", inRect(mx, my, rx, by, rw, bh));
			Render2D.roundedBox(g, rx, by, rw, bh, 5, Render2D.mix(th.track, Render2D.lighten(th.track, 0.12f), rhv),
				Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), th.accent, rhv));
			Render2D.textCentered(g, font, refreshLabel, rx + rw / 2, by + (bh - 8) / 2, th.text);
			String info = "Mods: " + ModInstaller.modsDir() + "  •  Shader packs: Modrinth tab -> Shaders (auto Iris).";
			Render2D.text(g, font, Render2D.trim(font, info, w), x, row2Y + 3, Render2D.multiplyAlpha(th.muted, 0.8f));

			int cardW = w - 7;
			int cardH = 34;
			int total = Math.max(0, mods.size() * (cardH + 4) - 4);
			updateModsScroll(total, listH);
			if (mods.isEmpty()) {
				Render2D.textCentered(g, font, "Curated mod list is missing from client resources.", x + w / 2, listTop + 22, th.muted);
				return;
			}
			g.enableScissor(BODY_X, listTop, BODY_X + BODY_W, listTop + listH);
			try {
				int y = listTop - Math.round(scroll);
				for (ModInstaller.CuratedMod m : mods) {
					if (y + cardH >= listTop - 2 && y <= listTop + listH + 2) {
						drawModCard(g, mx, my, th, m, x, y, cardW, cardH);
					}
					y += cardH + 4;
				}
			} finally {
				g.disableScissor();
			}
			drawModsScrollbar(g, th, listTop, listH, total);
			return;
		}

		// ---- Modrinth browser tab
		String topLabel = modrinthShaders ? "Top Shaders" : "Top Mods";
		int tw = Math.max(58, Render2D.width(topLabel) + 16);
		int tx = x + w - tw;
		float thv = hoverAnim("mods:top", inRect(mx, my, tx, tabY, tw, 17));
		Render2D.roundedBox(g, tx, tabY, tw, 17, 5, Render2D.mix(th.track, Render2D.lighten(th.track, 0.12f), thv),
			Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), th.accent, thv));
		Render2D.textCentered(g, font, topLabel, tx + tw / 2, tabY + 4, th.text);
		hit(tx, tabY, tw, 17, () -> {
			if (modSearchBox != null) {
				modSearchBox.setValue("");
			}
			runModrinthSearch("", false);
			scroll = 0f;
			scrollTarget = 0f;
		});

		String kindLabel = modrinthShaders ? "Mods" : "Shaders";
		int kw = Math.max(52, Render2D.width(kindLabel) + 16);
		int kx = tx - kw - 5;
		boolean kindHov = inRect(mx, my, kx, tabY, kw, 17);
		float khv = hoverAnim("mods:kind", kindHov);
		int kindFill = modrinthShaders
			? Render2D.mix(th.accentSoft, Render2D.lighten(th.accentSoft, 0.08f), khv)
			: Render2D.mix(th.track, Render2D.lighten(th.track, 0.12f), khv);
		int kindBorder = modrinthShaders
			? Render2D.withAlpha(th.accent, 0xBB)
			: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), th.accent, khv);
		Render2D.roundedBox(g, kx, tabY, kw, 17, 5, kindFill, kindBorder);
		Render2D.textCentered(g, font, kindLabel, kx + kw / 2, tabY + 4, modrinthShaders ? Render2D.mix(th.accent, th.text, 0.2f) : th.text);
		hit(kx, tabY, kw, 17, () -> {
			modrinthShaders = !modrinthShaders;
			if (modSearchBox != null) {
				modSearchBox.setValue("");
				modSearchBox.setHint(Component.literal(modrinthShaders ? "Search Modrinth shaders..." : "Search Modrinth mods..."));
			}
			runModrinthSearch("", false);
			scroll = 0f;
			scrollTarget = 0f;
		});

		int searchBtnW = 54;
		int boxW = w - searchBtnW - 6;
		modSearchX = x;
		modSearchY = row2Y;
		modSearchW = boxW;
		boolean hovBox = inRect(mx, my, x, row2Y, boxW, 18);
		float bhv = hoverAnim("mods:sbox", hovBox);
		int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xD0), Render2D.lighten(th.panelAlt, 0.06f), Math.max(bhv, modSearchFocused ? 1f : 0f));
		int border = modSearchFocused ? Render2D.withAlpha(th.accent, 0xCC)
			: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x24), Render2D.withAlpha(0xFFFFFFFF, 0x46), bhv);
		Render2D.roundedBox(g, x, row2Y, boxW, 18, 8, fill, border);
		Icons.draw(g, "search", x + 8, row2Y + 4, modSearchFocused ? th.accent : Render2D.mix(th.muted, th.text, bhv));
		if (modSearchBox != null) {
			modSearchBox.setX(x + 21);
			modSearchBox.setY(row2Y + 5);
			modSearchBox.setWidth(Math.max(20, boxW - 27));
			modSearchBox.setHeight(9);
		}
		int sbx = x + boxW + 6;
		float shv = hoverAnim("mods:sbtn", inRect(mx, my, sbx, row2Y, searchBtnW, 18));
		Render2D.roundedBox(g, sbx, row2Y, searchBtnW, 18, 5, Render2D.mix(th.accent, Render2D.lighten(th.accent, 0.14f), shv), Render2D.lighten(th.accent, 0.2f));
		Render2D.textCentered(g, font, "Search", sbx + searchBtnW / 2, row2Y + 5, 0xFFFFFFFF);
		hit(sbx, row2Y, searchBtnW, 18, () -> {
			runModrinthSearch(modSearchBox != null ? modSearchBox.getValue() : "", false);
			scroll = 0f;
			scrollTarget = 0f;
		});

		ModInstaller.BrowseState bs = modrinthShaders ? ModInstaller.shaderBrowse() : ModInstaller.browse();
		List<ModInstaller.SearchResult> results = bs.results;
		int cardW = w - 7;
		int cardH = 43;
		int total = Math.max(0, results.size() * (cardH + 4) + (bs.hasMore ? 22 : 0) - (results.isEmpty() ? 0 : 4));
		updateModsScroll(total, listH);
		if (bs.loading && results.isEmpty()) {
			Render2D.textCentered(g, font, "Searching Modrinth...", x + w / 2, listTop + 26, Render2D.mix(th.accent, th.text, 0.3f));
			return;
		}
		if (bs.error != null && results.isEmpty()) {
			Render2D.textCentered(g, font, Render2D.trim(font, "Modrinth error: " + bs.error, w - 20), x + w / 2, listTop + 22, th.danger);
			String retry = "Retry";
			int rw2 = 54;
			int rbx = x + (w - rw2) / 2;
			float rhv = hoverAnim("mods:retry", inRect(mx, my, rbx, listTop + 38, rw2, 17));
			Render2D.roundedBox(g, rbx, listTop + 38, rw2, 17, 5, Render2D.mix(th.track, Render2D.lighten(th.track, 0.12f), rhv), Render2D.withAlpha(0xFFFFFFFF, 0x33));
			Render2D.textCentered(g, font, retry, rbx + rw2 / 2, listTop + 42, th.text);
			hit(rbx, listTop + 38, rw2, 17, () -> runModrinthSearch(modSearchBox != null ? modSearchBox.getValue() : bs.query, false));
			return;
		}
		if (results.isEmpty() && !bs.loading) {
			Render2D.textCentered(g, font, modrinthShaders
				? "Search Modrinth for " + ModInstaller.getMcVersion() + " shader packs above."
				: "Search Modrinth for Fabric " + ModInstaller.getMcVersion() + " mods above.", x + w / 2, listTop + 26, th.muted);
			return;
		}
		g.enableScissor(BODY_X, listTop, BODY_X + BODY_W, listTop + listH);
		try {
			int y = listTop - Math.round(scroll);
			for (ModInstaller.SearchResult r : results) {
				if (y + cardH >= listTop - 2 && y <= listTop + listH + 2) {
					drawModrinthCard(g, mx, my, th, r, x, y, cardW, cardH, modrinthShaders);
				}
				y += cardH + 4;
			}
			if (bs.hasMore) {
				String moreLabel = bs.loading ? "Loading..." : "Load more";
				int mw = Math.max(84, Render2D.width(moreLabel) + 24);
				int mx0 = x + (cardW - mw) / 2;
				boolean mhov = inRect(mx, my, mx0, y, mw, 18) && !bs.loading;
				float mhv = hoverAnim("mods:more", mhov);
				Render2D.roundedBox(g, mx0, y, mw, 18, 5, Render2D.mix(th.track, Render2D.lighten(th.track, 0.12f), mhv),
					Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), th.accent, mhv));
				Render2D.textCentered(g, font, moreLabel, mx0 + mw / 2, y + 5, th.text);
				if (!bs.loading) {
					String q = bs.query;
					listHit(mx0, y, mw, 21, 0, () -> runModrinthSearch(q, true));
				}
			}
		} finally {
			g.disableScissor();
		}
		drawModsScrollbar(g, th, listTop, listH, total);
	}

	private void updateModsScroll(int total, int listH) {
		maxScroll = Math.max(0f, total - listH);
		scrollTarget = clamp(scrollTarget, 0f, maxScroll);
		scroll = Ui.approach(scroll, scrollTarget, dt, 16f);
		if (Math.abs(scrollTarget - scroll) < 0.3f) {
			scroll = scrollTarget;
		}
	}

	private void drawModsScrollbar(GuiGraphicsExtractor g, Theme th, int listTop, int listH, int total) {
		float a = hoverAnim("sbar:mods", maxScroll > 0.5f);
		if (a > 0.02f) {
			int sx = BODY_X + BODY_W - 3;
			Render2D.roundedRect(g, sx, listTop, 3, listH, 1, Render2D.withAlpha(th.track, (int) (0x80 * a)));
			int thumbH = Math.min(listH, Math.max(18, (int) (listH * (listH / (float) Math.max(1, total)))));
			float ratio = maxScroll <= 0f ? 0f : clamp(scroll / maxScroll, 0f, 1f);
			int thumbY = listTop + Math.round((listH - thumbH) * ratio);
			Render2D.roundedRect(g, sx, thumbY, 3, thumbH, 1, Render2D.withAlpha(Render2D.lighten(th.accent, 0.15f), (int) (0xE0 * a)));
		}
	}

	private void drawModTab(GuiGraphicsExtractor g, int mx, int my, Theme th, int x, int y, int w, int h, String label,
							boolean active, String key, Runnable action) {
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim(key + ":h", hov);
		float av = animTo(key + ":a", active ? 1f : 0f, 16f);
		int fill = Render2D.mix(Render2D.mix(Render2D.withAlpha(th.track, 0xCC), Render2D.lighten(th.track, 0.10f), hv), th.accentSoft, 0.30f + 0.60f * av);
		int border = Render2D.mix(Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x24), Render2D.withAlpha(0xFFFFFFFF, 0x4A), hv),
			Render2D.withAlpha(Render2D.lighten(th.accent, 0.2f), 0xCC), av);
		Render2D.roundedBox(g, x, y, w, h, 6, fill, border);
		int tcol = Render2D.mix(Render2D.mix(th.muted, th.text, 0.55f + 0.45f * hv), 0xFFFFFFFF, av * 0.85f);
		Render2D.textCentered(g, font, label, x + w / 2, y + 4, tcol);
		hit(x, y, w, h, action);
	}

	private void runModrinthSearch(String query, boolean append) {
		if (modrinthShaders) {
			ModInstaller.searchShaders(query, append);
		} else {
			ModInstaller.searchModrinth(query, append);
		}
	}

	private void drawModrinthCard(GuiGraphicsExtractor g, int mx, int my, Theme th, ModInstaller.SearchResult r, int x, int y, int w, int h, boolean shader) {
		boolean downloading = shader ? ModInstaller.isShaderDownloading(r.projectId()) : ModInstaller.isDownloadingProject(r.projectId());
		boolean installed = shader ? ModInstaller.isShaderInstalled(r) : ModInstaller.isProjectInstalled(r);
		String err = shader ? ModInstaller.getShaderError(r.projectId()) : ModInstaller.getProjectError(r.projectId());
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim("mrcard:" + r.projectId(), hov);
		int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.lighten(th.panelAlt, 0.04f), hv);
		int border = installed ? Render2D.withAlpha(th.success, 0x77)
			: (downloading ? Render2D.withAlpha(th.accent, 0x99)
			: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x20), Render2D.withAlpha(th.accent, 0x77), hv));
		Render2D.roundedBox(g, x, y, w, h, 7, fill, border);

		String btnLabel = downloading ? "Downloading" : (installed ? "Remove" : "Install");
		int bw = Math.max(48, Render2D.width(btnLabel) + 14);
		int bh = 17;
		int bx = x + w - bw - 7;
		int by = y + (h - bh) / 2;
		int dotColor = downloading ? th.accent : (installed ? th.success : Render2D.multiplyAlpha(th.muted, 0.7f));
		Render2D.roundedRect(g, x + 9, y + 9, 5, 5, 2, dotColor);

		int tx = x + 20;
		int avail = Math.max(20, bx - 8 - tx);
		Render2D.textBold(g, font, Render2D.trim(font, r.title() == null ? r.slug() : r.title(), avail), tx, y + 5, th.text);
		String line2;
		int line2Color;
		if (err != null) {
			line2 = "Error: " + err;
			line2Color = th.danger;
		} else if (downloading) {
			line2 = shader ? "Installing shaderpack + Iris Shaders..." : "Downloading from Modrinth + dependencies...";
			line2Color = Render2D.mix(th.accent, th.text, 0.25f);
		} else {
			line2 = r.description() == null ? "" : r.description();
			line2Color = Render2D.multiplyAlpha(th.muted, 0.92f);
		}
		Render2D.text(g, font, Render2D.trim(font, line2, avail), tx, y + 17, line2Color);
		String meta = (shader ? "Shader pack  •  " : "") + (r.author() == null || r.author().isBlank() ? "" : "by " + r.author() + "  •  ") + formatDownloads(r.downloads()) + " downloads";
		Render2D.textSmall(g, Render2D.trim(font, meta, avail), tx, y + 31, Render2D.multiplyAlpha(th.muted, 0.72f));

		boolean hovBtn = inRect(mx, my, bx, by, bw, bh);
		float bhv = hoverAnim("mrbtn:" + r.projectId(), hovBtn && !downloading);
		if (downloading) {
			Render2D.roundedBox(g, bx, by, bw, bh, 4, th.accentSoft, Render2D.withAlpha(th.accent, 0x77));
			Render2D.textCentered(g, font, btnLabel, bx + bw / 2, by + 4, Render2D.mix(th.accent, th.text, 0.2f));
		} else if (installed) {
			int bg = Render2D.mix(Render2D.withAlpha(th.track, 0xAA), Render2D.mix(th.track, th.danger, 0.4f), bhv);
			Render2D.roundedBox(g, bx, by, bw, bh, 4, bg, Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), th.danger, bhv));
			Render2D.textCentered(g, font, btnLabel, bx + bw / 2, by + 4, Render2D.mix(th.text, 0xFFFFFFFF, bhv));
			listHit(bx, by, bw, bh, 0, () -> {
				if (shader) {
					ModInstaller.removeShader(r.projectId(), r.slug());
				} else {
					ModInstaller.removeProject(r.projectId(), r.slug());
				}
			});
		} else {
			Render2D.roundedBox(g, bx, by, bw, bh, 4, Render2D.mix(th.accentSoft, th.accent, bhv),
				Render2D.mix(Render2D.withAlpha(th.accent, 0x99), Render2D.lighten(th.accent, 0.2f), bhv));
			Render2D.textCentered(g, font, btnLabel, bx + bw / 2, by + 4, Render2D.mix(Render2D.mix(th.accent, th.text, 0.3f), 0xFFFFFFFF, bhv));
			listHit(bx, by, bw, bh, 0, () -> {
				if (shader) {
					ModInstaller.installShader(r);
				} else {
					ModInstaller.installProject(r);
				}
			});
		}
		if (hovBtn && !downloading) {
			setTooltip(installed
				? (shader ? "Delete the shaderpack zip from the shaderpacks folder" : "Delete the jar from the mods folder")
				: (shader ? "Download shaderpack into shaderpacks (installs Iris Shaders + compatible Sodium automatically)"
					: "Download from Modrinth (with required dependencies) into your mods folder"));
		}
	}

	private static String formatDownloads(long n) {
		if (n >= 1_000_000L) {
			return String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0);
		}
		if (n >= 1_000L) {
			return String.format(Locale.ROOT, "%.1fK", n / 1_000.0);
		}
		return String.valueOf(n);
	}

	private void drawModCard(GuiGraphicsExtractor g, int mx, int my, Theme th, ModInstaller.CuratedMod m, int x, int y, int w, int h) {
		boolean downloading = ModInstaller.isDownloading(m.slug());
		boolean installed = ModInstaller.isInstalled(m.slug());
		String err = ModInstaller.getError(m.slug());
		boolean hov = inRect(mx, my, x, y, w, h);
		float hv = hoverAnim("modcard:" + m.slug(), hov);
		int fill = Render2D.mix(Render2D.withAlpha(th.panelAlt, 0xDC), Render2D.lighten(th.panelAlt, 0.04f), hv);
		int border = installed ? Render2D.withAlpha(th.success, 0x77)
			: (downloading ? Render2D.withAlpha(th.accent, 0x99)
			: Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x20), Render2D.withAlpha(th.accent, 0x77), hv));
		Render2D.roundedBox(g, x, y, w, h, 7, fill, border);

		String btnLabel = downloading ? "Downloading" : (installed ? "Remove" : "Install");
		int bw = Math.max(48, Render2D.width(btnLabel) + 14);
		int bh = 17;
		int bx = x + w - bw - 7;
		int by = y + (h - bh) / 2;

		int dotColor = downloading ? th.accent : (installed ? th.success : Render2D.multiplyAlpha(th.muted, 0.7f));
		Render2D.roundedRect(g, x + 9, y + 10, 5, 5, 2, dotColor);

		int tx = x + 20;
		int avail = bx - 8 - tx;
		int nameW = Render2D.textBold(g, font, Render2D.trim(font, m.name(), Math.max(20, avail - 70)), tx, y + 6, th.text);
		String ver = m.version() == null ? "" : m.version();
		if (!ver.isEmpty()) {
			int vx = tx + nameW + 6;
			int vmax = bx - 6 - vx;
			if (vmax > 20) {
				String verLabel = Character.isDigit(ver.charAt(0)) ? "v" + ver : ver;
				Render2D.text(g, font, Render2D.trim(font, verLabel, vmax), vx, y + 7, Render2D.multiplyAlpha(th.muted, 0.65f));
			}
		}
		String line2;
		int line2Color;
		if (err != null) {
			line2 = "Error: " + err;
			line2Color = th.danger;
		} else if (downloading) {
			line2 = "Downloading from Modrinth...";
			line2Color = Render2D.mix(th.accent, th.text, 0.25f);
		} else {
			line2 = m.description();
			line2Color = Render2D.multiplyAlpha(th.muted, 0.9f);
		}
		Render2D.text(g, font, Render2D.trim(font, line2, Math.max(20, avail)), tx, y + 18, line2Color);

		boolean hovBtn = inRect(mx, my, bx, by, bw, bh);
		float bhv = hoverAnim("modbtn:" + m.slug(), hovBtn && !downloading);
		if (downloading) {
			Render2D.roundedBox(g, bx, by, bw, bh, 4, th.accentSoft, Render2D.withAlpha(th.accent, 0x77));
			Render2D.textCentered(g, font, btnLabel, bx + bw / 2, by + 4, Render2D.mix(th.accent, th.text, 0.2f));
		} else if (installed) {
			int bg = Render2D.mix(Render2D.withAlpha(th.track, 0xAA), Render2D.mix(th.track, th.danger, 0.4f), bhv);
			Render2D.roundedBox(g, bx, by, bw, bh, 4, bg, Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), th.danger, bhv));
			Render2D.textCentered(g, font, btnLabel, bx + bw / 2, by + 4, Render2D.mix(th.text, 0xFFFFFFFF, bhv));
			listHit(bx, by, bw, bh, 0, () -> ModInstaller.remove(m.slug()));
		} else {
			Render2D.roundedBox(g, bx, by, bw, bh, 4, Render2D.mix(th.accentSoft, th.accent, bhv),
				Render2D.mix(Render2D.withAlpha(th.accent, 0x99), Render2D.lighten(th.accent, 0.2f), bhv));
			Render2D.textCentered(g, font, btnLabel, bx + bw / 2, by + 4,
				Render2D.mix(Render2D.mix(th.accent, th.text, 0.3f), 0xFFFFFFFF, bhv));
			listHit(bx, by, bw, bh, 0, () -> ModInstaller.install(m.slug()));
		}
		if (hovBtn && !downloading) {
			setTooltip(installed ? "Delete the jar from the mods folder" : "Download from Modrinth into your mods folder");
		}
	}

	// ------------------------------------------------------------------ sliders & key capture

	private void beginSlider(NumberSetting setting, int x, int w) {
		draggingSlider = new SliderDrag(setting, x, w);
		updateSlider(mouseVX);
	}

	private void updateSlider(int vx) {
		if (draggingSlider == null) {
			return;
		}
		double ratio = (vx - draggingSlider.x) / (double) Math.max(1, draggingSlider.w - 1);
		draggingSlider.setting.setRatio(ratio);
	}

	private void finishBinding(int key) {
		Module mod = bindingModule;
		KeybindSetting setting = bindingSetting;
		if (mod != null) {
			if (setting != null) {
				setting.set(key);
			} else {
				mod.setKeybind(key);
			}
			if (key == KeyUtil.NONE) {
				NotificationManager.push("Keybinds", mod.getName() + " keybind cleared", NotificationManager.Type.INFO);
			}
		}
		bindingModule = null;
		bindingSetting = null;
		ConfigManager.markDirty();
	}

	private void cancelBinding() {
		bindingModule = null;
		bindingSetting = null;
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		updateLayout();
		int vx = (int) Math.round(toVirtualX(event.x()));
		int vy = (int) Math.round(toVirtualY(event.y()));
		mouseVX = vx;
		mouseVY = vy;
		if (bindingModule != null) {
			return true;
		}
		int button = event.button();
		MouseButtonEvent virtualEvent = new MouseButtonEvent(toVirtualX(event.x()), toVirtualY(event.y()), event.buttonInfo());

		if (button == 0 && page.isModulePage() && inRect(vx, vy, searchX(), searchY(), SEARCH_W, SEARCH_H)) {
			setSearchFocused(true);
			if (searchBox != null) {
				searchBox.mouseClicked(virtualEvent, doubleClick);
			}
			return true;
		}
		if (button == 0 && page == Page.CONFIGS
			&& inRect(vx, vy, profileFieldX, profileFieldY, profileFieldW, profileFieldH)) {
			setProfileFocused(true);
			if (profileBox != null) {
				profileBox.mouseClicked(virtualEvent, doubleClick);
			}
			return true;
		}
		if (button == 0 && page == Page.MODS && modTab && modSearchW > 0
			&& inRect(vx, vy, modSearchX, modSearchY, modSearchW, 18)) {
			setModSearchFocused(true);
			if (modSearchBox != null) {
				modSearchBox.mouseClicked(virtualEvent, doubleClick);
			}
			return true;
		}
		if (searchFocused) {
			setSearchFocused(false);
		}
		if (profileFocused) {
			setProfileFocused(false);
		}
		if (modSearchFocused) {
			setModSearchFocused(false);
		}

		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (h.button == button && inRect(vx, vy, h.x, h.y, h.w, h.h)) {
				if (Boolean.getBoolean("nova.selftest")) {
					NovaClient.LOGGER.info("[Nova] SelfTest hit ({},{}) page={} rect=({},{},{},{})", vx, vy, page, h.x, h.y, h.w, h.h);
				}
				try {
					NovaSounds.playClick();
					h.action.run();
				} catch (Throwable t) {
					NovaClient.LOGGER.error("[Nova] ClickGUI action failed", t);
				}
				return true;
			}
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (draggingSlider != null && event.button() == 0) {
			draggingSlider = null;
			ConfigManager.markDirty();
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		updateLayout();
		int vx = (int) Math.round(toVirtualX(event.x()));
		int vy = (int) Math.round(toVirtualY(event.y()));
		mouseVX = vx;
		mouseVY = vy;
		if (draggingSlider != null && event.button() == 0) {
			updateSlider(vx);
			return true;
		}
		MouseButtonEvent virtualEvent = new MouseButtonEvent(toVirtualX(event.x()), toVirtualY(event.y()), event.buttonInfo());
		if (modSearchFocused && modSearchBox != null) {
			modSearchBox.mouseDragged(virtualEvent, dx / scale, dy / scale);
			return true;
		}
		if (searchFocused && searchBox != null) {
			searchBox.mouseDragged(virtualEvent, dx / scale, dy / scale);
			return true;
		}
		if (profileFocused && profileBox != null) {
			profileBox.mouseDragged(virtualEvent, dx / scale, dy / scale);
			return true;
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (bindingModule != null) {
			return true;
		}
		updateLayout();
		double vx = toVirtualX(x);
		double vy = toVirtualY(y);
		boolean inBody;
		if (page == Page.MODS) {
			inBody = inRect(vx, vy, BODY_X, modsListTop, BODY_W, modsListH);
		} else {
			inBody = inRect(vx, vy, BODY_X, BODY_Y, BODY_W, BODY_H);
		}
		if (inBody) {
			scrollTarget = clamp(scrollTarget - (float) scrollY * 26f, 0f, maxScroll);
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (bindingModule != null) {
			int key = event.key();
			if (event.isEscape()) {
				cancelBinding();
			} else if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) {
				finishBinding(KeyUtil.NONE);
			} else if (key != GLFW.GLFW_KEY_UNKNOWN) {
				finishBinding(key);
			}
			return true;
		}
		if (modSearchFocused && modSearchBox != null) {
			if (event.isEscape()) {
				setModSearchFocused(false);
				return true;
			}
			if (NovaClient.isClickGuiKey(event)) {
				onClose();
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
				runModrinthSearch(modSearchBox.getValue(), false);
				scroll = 0f;
				scrollTarget = 0f;
				return true;
			}
			modSearchBox.keyPressed(event);
			return true;
		}
		if (searchFocused && searchBox != null) {
			if (event.isEscape()) {
				setSearchFocused(false);
				return true;
			}
			if (NovaClient.isClickGuiKey(event)) {
				onClose();
				return true;
			}
			searchBox.keyPressed(event);
			return true;
		}
		if (profileFocused && profileBox != null) {
			if (event.isEscape()) {
				setProfileFocused(false);
				return true;
			}
			if (profileBox.keyPressed(event)) {
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
				saveProfileFromBox();
				return true;
			}
			return true;
		}
		if (NovaClient.isClickGuiKey(event)) {
			onClose();
			return true;
		}
		if (event.isEscape()) {
			if (draggingSlider != null) {
				draggingSlider = null;
				return true;
			}
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (bindingModule != null) {
			return true;
		}
		if (modSearchFocused && modSearchBox != null) {
			return modSearchBox.charTyped(event);
		}
		if (searchFocused && searchBox != null) {
			return searchBox.charTyped(event);
		}
		if (profileFocused && profileBox != null) {
			return profileBox.charTyped(event);
		}
		return false;
	}

	@Override
	public void onClose() {
		NovaSounds.playClose();
		setSearchFocused(false);
		setProfileFocused(false);
		setModSearchFocused(false);
		draggingSlider = null;
		bindingModule = null;
		bindingSetting = null;
		ConfigManager.markDirty();
		ConfigManager.saveNow();
		super.onClose();
	}
}
