package dev.nova.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.nova.client.NovaClient;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.NoticeWithLinkScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.EditWorldScreen;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.validation.ContentValidationException;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Custom Nova singleplayer world list (replaces the vanilla SelectWorldScreen).
 * Shows worlds as cards with icon, game mode, version, last played time and status chips,
 * with custom create/play/edit/delete actions and search.
 */
public final class NovaSingleplayerScreen extends NovaListScreen {
	private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", Locale.ENGLISH)
		.withZone(ZoneId.systemDefault());

	private final List<LevelSummary> worlds = new ArrayList<>();
	private final List<LevelSummary> visible = new ArrayList<>();
	private final Map<String, FaviconTexture> icons = new HashMap<>();
	private final Set<String> iconLoaded = new HashSet<>();
	private final Set<String> iconFailed = new HashSet<>();
	private boolean loaded = false;
	private boolean loading = true;
	private String loadError = null;
	private String selectedId = null;
	private long loadSeq = 0L;

	public NovaSingleplayerScreen(Screen parent) {
		super(parent, "Singleplayer");
	}

	public int selftestWorldCount() {
		return worlds.size();
	}

	public boolean selftestLoading() {
		return loading;
	}

	@Override
	protected void init() {
		super.init();
		if (!loaded) {
			loaded = true;
			loadWorlds();
		}
	}

	@Override
	protected String screenTitle() {
		return "Singleplayer";
	}

	@Override
	protected String screenSubtitle() {
		return "Your worlds with icons, game mode and last played time — play, edit or create a new world.";
	}

	@Override
	protected String searchHint() {
		return "Search worlds...";
	}

	@Override
	protected String footerHints() {
		return "Up/Down  Select   \u2022   Enter  Play   \u2022   F5  Refresh   \u2022   Esc  Back";
	}

	@Override
	protected String countLabel() {
		int n = worlds.size();
		return n + (n == 1 ? " world" : " worlds");
	}

	// ------------------------------------------------------------------ data

	private void loadWorlds() {
		loading = true;
		loadError = null;
		final long seq = ++loadSeq;
		try {
			LevelStorageSource src = this.minecraft.getLevelSource();
			LevelStorageSource.LevelCandidates cand = src.findLevelCandidates();
			src.loadLevelSummaries(cand).whenComplete((list, err) -> this.minecraft.execute(() -> {
				if (seq != loadSeq) {
					return;
				}
				loading = false;
				if (err != null) {
					loadError = err.getMessage() == null ? err.toString() : err.getMessage();
					worlds.clear();
					visible.clear();
					return;
				}
				worlds.clear();
				if (list != null) {
					worlds.addAll(list);
				}
				worlds.sort(Comparator.comparingLong(LevelSummary::getLastPlayed).reversed());
				boolean keep = false;
				if (selectedId != null) {
					for (LevelSummary w : worlds) {
						if (selectedId.equals(w.getLevelId())) {
							keep = true;
							break;
						}
					}
				}
				if (!keep) {
					selectedId = worlds.isEmpty() ? null : worlds.get(0).getLevelId();
				}
				rebuildVisible();
			}));
		} catch (Throwable t) {
			loading = false;
			loadError = t.getMessage() == null ? t.toString() : t.getMessage();
			worlds.clear();
			visible.clear();
		}
	}

	private void rebuildVisible() {
		visible.clear();
		String q = searchQuery.trim().toLowerCase(Locale.ROOT);
		for (LevelSummary w : worlds) {
			String name = w.getLevelName() == null ? "" : w.getLevelName().toLowerCase(Locale.ROOT);
			String id = w.getLevelId() == null ? "" : w.getLevelId().toLowerCase(Locale.ROOT);
			if (q.isEmpty() || name.contains(q) || id.contains(q)) {
				visible.add(w);
			}
		}
		if (visible.isEmpty() && !worlds.isEmpty()) {
			selectedId = null;
		} else if (selectedId != null) {
			boolean found = false;
			for (LevelSummary w : visible) {
				if (selectedId.equals(w.getLevelId())) {
					found = true;
					break;
				}
			}
			if (!found) {
				selectedId = visible.get(0).getLevelId();
			}
		}
	}

	private LevelSummary selectedWorld() {
		if (selectedId == null) {
			return null;
		}
		for (LevelSummary w : worlds) {
			if (selectedId.equals(w.getLevelId())) {
				return w;
			}
		}
		return null;
	}

	private void closeIcons() {
		for (FaviconTexture icon : icons.values()) {
			try {
				icon.close();
			} catch (Throwable ignored) {
			}
		}
		icons.clear();
		iconLoaded.clear();
		iconFailed.clear();
	}

	@Override
	public void removed() {
		super.removed();
		closeIcons();
	}

	private void syncIcon(LevelSummary w) {
		String id = w.getLevelId();
		if (iconLoaded.contains(id) || iconFailed.contains(id)) {
			return;
		}
		Path p = w.getIcon();
		if (p == null || !Files.isRegularFile(p)) {
			iconFailed.add(id);
			return;
		}
		try (InputStream in = Files.newInputStream(p)) {
			FaviconTexture icon = icons.computeIfAbsent(id, k -> FaviconTexture.forWorld(this.minecraft.getTextureManager(), k));
			icon.upload(NativeImage.read(in));
			iconLoaded.add(id);
		} catch (Throwable t) {
			iconFailed.add(id);
		}
	}

	@Override
	protected void onSearchChanged() {
		rebuildVisible();
		scrollTarget = 0f;
	}

	@Override
	protected void onRefreshKey() {
		loadWorlds();
	}

	@Override
	protected void onArrowKey(int dir) {
		if (visible.isEmpty()) {
			return;
		}
		int idx = 0;
		for (int i = 0; i < visible.size(); i++) {
			if (visible.get(i).getLevelId().equals(selectedId)) {
				idx = i;
				break;
			}
		}
		idx = Math.max(0, Math.min(visible.size() - 1, idx + dir));
		selectedId = visible.get(idx).getLevelId();
		float top = idx * (CARD_H + CARD_GAP);
		float view = LIST_H - LIST_PAD * 2f;
		if (top < scrollTarget) {
			scrollTarget = top;
		} else if (top + CARD_H > scrollTarget + view) {
			scrollTarget = top + CARD_H - view;
		}
	}

	@Override
	protected void onEnterKey() {
		LevelSummary w = selectedWorld();
		if (w != null) {
			joinWorld(w);
		}
	}

	// ------------------------------------------------------------------ actions

	private void joinWorld(LevelSummary w) {
		if (!w.primaryActionActive()) {
			openModal("Can't open world", w.getInfo().getString() + " — open it once from the vanilla world list or check the world version.", "OK", false, this::closeModal);
			return;
		}
		if (w instanceof LevelSummary.SymlinkLevelSummary) {
			this.minecraft.gui.setScreen(NoticeWithLinkScreen.createWorldSymlinkWarningScreen(
				() -> this.minecraft.gui.setScreen(new NovaSingleplayerScreen(parent))));
			return;
		}
		try {
			this.minecraft.createWorldOpenFlows().openWorld(w.getLevelId(),
				() -> this.minecraft.gui.setScreen(new NovaSingleplayerScreen(parent)));
		} catch (Throwable t) {
			openModal("Can't open world", t.getMessage() == null ? w.getLevelId() : t.getMessage(), "OK", false, this::closeModal);
		}
	}

	private void createWorld() {
		CreateWorldScreen.openFresh(this.minecraft, () -> this.minecraft.gui.setScreen(new NovaSingleplayerScreen(parent)));
	}

	private void editWorld(LevelSummary w) {
		String id = w.getLevelId();
		LevelStorageSource.LevelStorageAccess access;
		try {
			access = this.minecraft.getLevelSource().validateAndCreateAccess(id);
		} catch (ContentValidationException e) {
			this.minecraft.gui.setScreen(NoticeWithLinkScreen.createWorldSymlinkWarningScreen(
				() -> this.minecraft.gui.setScreen(new NovaSingleplayerScreen(parent))));
			return;
		} catch (Throwable t) {
			reopenWithError("Can't edit world", t.getMessage() == null ? t.toString() : t.getMessage());
			return;
		}
		final LevelStorageSource.LevelStorageAccess acc = access;
		try {
			EditWorldScreen screen = EditWorldScreen.create(this.minecraft, acc, ok -> {
				acc.safeClose();
				this.minecraft.gui.setScreen(new NovaSingleplayerScreen(parent));
			});
			this.minecraft.gui.setScreen(screen);
		} catch (Throwable t) {
			acc.safeClose();
			reopenWithError("Can't edit world", t.getMessage() == null ? t.toString() : t.getMessage());
		}
	}

	private void reopenWithError(String title, String message) {
		NovaSingleplayerScreen fresh = new NovaSingleplayerScreen(parent);
		fresh.openModal(title, message, "OK", false, fresh::closeModal);
		this.minecraft.gui.setScreen(fresh);
	}

	private void deleteWorld(LevelSummary w) {
		String name = w.getLevelName() == null ? w.getLevelId() : w.getLevelName();
		String id = w.getLevelId();
		openModal("Delete World", "Permanently delete \"" + name + "\" (" + id + ")? This can't be undone.", "Delete World", true, () -> {
			closeModal();
			this.minecraft.gui.setScreen(new ProgressScreen(true));
			final Screen par = parent;
			Thread t = new Thread(() -> {
				try (LevelStorageSource.LevelStorageAccess acc = this.minecraft.getLevelSource().createAccess(id)) {
					acc.deleteLevel();
				} catch (Throwable ex) {
					NovaClient.LOGGER.warn("[Nova] Failed to delete world {}: {}", id, ex.toString());
				}
				this.minecraft.execute(() -> this.minecraft.gui.setScreen(new NovaSingleplayerScreen(par)));
			}, "Nova-WorldDelete");
			t.setDaemon(true);
			t.start();
		});
	}

	// ------------------------------------------------------------------ header / cards

	@Override
	protected void drawHeaderActions(GuiGraphicsExtractor g, Theme th) {
		drawButton(g, th, "sp:refresh", 902, 100, 106, 38, "Refresh", Fonts.UI_SMALL, STYLE_GLASS, true, this::loadWorlds);
		drawButton(g, th, "sp:create", 1020, 100, 196, 38, "+  Create New World", Fonts.UI_SMALL, STYLE_PRIMARY, true, this::createWorld);
	}

	@Override
	protected void drawCards(GuiGraphicsExtractor g, Theme th) {
		if (loading) {
			drawEmptyState(g, th, "Loading worlds...", "Reading your saved singleplayer worlds.", null, null);
			return;
		}
		if (loadError != null) {
			drawEmptyState(g, th, "Couldn't load worlds", Fonts.UI_BODY.trim(loadError, 520), "Try Again", this::loadWorlds);
			return;
		}
		int n = visible.size();
		float content = n * (CARD_H + CARD_GAP) - CARD_GAP;
		updateScroll(content);
		if (worlds.isEmpty()) {
			drawEmptyState(g, th, "No worlds yet", "Create a new world to start playing singleplayer.", "+  Create New World", this::createWorld);
			return;
		}
		if (n == 0) {
			drawEmptyState(g, th, "No matches", "No saved world matches \"" + Fonts.UI_SMALL.trim(searchQuery, 180) + "\".", null, null);
			return;
		}
		for (int i = 0; i < n; i++) {
			int y = cardY(i);
			if (y + CARD_H < LIST_Y || y > LIST_Y + LIST_H) {
				continue;
			}
			LevelSummary w = visible.get(i);
			syncIcon(w);
			boolean fullyVisible = y >= LIST_Y + 1 && y + CARD_H <= LIST_Y + LIST_H - 1;
			int x = Math.round(CARD_X);
			int wd = Math.round(CARD_W);
			boolean selected = w.getLevelId().equals(selectedId);
			drawCardFrame(g, th, "world:" + w.getLevelId(), x, y, wd, Math.round(CARD_H), selected,
				fullyVisible ? () -> selectedId = w.getLevelId() : null);

			// icon / monogram
			int is = 52;
			int ix = x + 16;
			int iy = y + (Math.round(CARD_H) - is) / 2;
			FaviconTexture icon = icons.get(w.getLevelId());
			if (icon != null && iconLoaded.contains(w.getLevelId())) {
				Render2D.roundedRect(g, ix - 1, iy - 1, is + 2, is + 2, 13, 0x30FFFFFF);
				g.enableScissor(ix, iy, ix + is, iy + is);
				try {
					Render2D.tex(g, icon.textureLocation(), 64, 64, ix, iy, is, is, -1);
				} finally {
					g.disableScissor();
				}
			} else {
				drawMonogram(g, ix, iy, is, w.getLevelName(), w.getLevelId() == null ? 0 : w.getLevelId().hashCode(), th.accent);
			}

			// text column
			int tx = ix + is + 16;
			int buttonsW = 74 + 8 + 52 + 8 + 64 + 14;
			int textRight = x + wd - buttonsW - 8;
			int maxW = Math.max(60, textRight - tx);
			String name = w.getLevelName() == null || w.getLevelName().isBlank() ? w.getLevelId() : w.getLevelName();
			Fonts.UI_LABEL.draw(g, Fonts.UI_LABEL.trim(name, maxW), tx, y + 11, WHITE);
			String version = "";
			try {
				version = w.getWorldVersionName().getString();
			} catch (Throwable ignored) {
			}
			long played = w.getLastPlayed();
			String when = played <= 0L ? "Never played" : DATE_FMT.format(Instant.ofEpochMilli(played));
			String meta = w.getLevelId() + "   \u2022   " + (version.isBlank() ? "Minecraft" : version) + "   \u2022   " + when;
			Fonts.UI_TINY.draw(g, Fonts.UI_TINY.trim(meta, maxW), tx, y + 34, Render2D.multiplyAlpha(MUTED, 0.9f));

			// status chips
			int sy = y + 56;
			int sx = tx;
			String mode;
			try {
				mode = w.getGameMode().getShortDisplayName().getString();
			} catch (Throwable t) {
				mode = "Survival";
			}
			sx += drawChip(g, sx, sy, mode, 0xFF7FD1FF, 0x26) + 6;
			if (w.isHardcore()) {
				sx += drawChip(g, sx, sy, "Hardcore", 0xFFFF6F8E, 0x26) + 6;
			}
			if (w.hasCommands()) {
				sx += drawChip(g, sx, sy, "Cheats", 0xFFFFB454, 0x26) + 6;
			}
			if (w.isExperimental()) {
				sx += drawChip(g, sx, sy, "Experimental", 0xFFFFB454, 0x26) + 6;
			}
			if (w.isLocked()) {
				sx += drawChip(g, sx, sy, "Locked", 0xFFFF6F8E, 0x26) + 6;
			} else if (!w.isCompatible()) {
				sx += drawChip(g, sx, sy, "Incompatible", 0xFFFF6F8E, 0x26) + 6;
			} else if (w.requiresManualConversion()) {
				sx += drawChip(g, sx, sy, "Needs conversion", 0xFFFFB454, 0x26) + 6;
			}

			if (fullyVisible) {
				int bh = 28;
				int by = y + (Math.round(CARD_H) - bh) / 2;
				int deleteX = x + wd - 14 - 64;
				int editX = deleteX - 8 - 52;
				int playX = editX - 8 - 74;
				drawButton(g, th, "world:play:" + w.getLevelId(), playX, by, 74, bh, "Play", Fonts.UI_SMALL, STYLE_PRIMARY,
					w.primaryActionActive(), () -> joinWorld(w));
				drawButton(g, th, "world:edit:" + w.getLevelId(), editX, by, 52, bh, "Edit", Fonts.UI_SMALL, STYLE_GLASS,
					w.canEdit(), () -> editWorld(w));
				drawButton(g, th, "world:del:" + w.getLevelId(), deleteX, by, 64, bh, "Delete", Fonts.UI_SMALL, STYLE_DANGER,
					w.canDelete(), () -> deleteWorld(w));
			}
		}
	}
}
