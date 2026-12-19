package dev.nova.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.nova.client.NovaClient;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.network.EventLoopGroupHolder;

import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Custom Nova multiplayer server list screen (replaces the vanilla JoinMultiplayerScreen).
 * Lists saved servers as cards with live ping/player/MOTD status, custom add/edit/delete/direct
 * connect modals and keyboard navigation.
 */
public final class NovaMultiplayerScreen extends NovaListScreen {
	private ServerList servers;
	private ServerStatusPinger pinger;
	private final Map<String, FaviconTexture> icons = new HashMap<>();
	private final Map<String, byte[]> iconBytes = new HashMap<>();
	private final Set<String> iconReady = new HashSet<>();
	private final Map<String, Long> pingStart = new HashMap<>();
	private final List<ServerData> visible = new ArrayList<>();
	private String selectedIp = null;
	private boolean loaded = false;
	private volatile boolean closed = false;
	private volatile int pingGeneration = 0;
	private ExecutorService pingExecutor;
	private EventLoopGroupHolder pingerHolder;

	public NovaMultiplayerScreen(Screen parent) {
		super(parent, "Multiplayer");
	}

	public int selftestServerCount() {
		return servers == null ? 0 : servers.size();
	}

	public int selftestVisibleCount() {
		return visible.size();
	}

	@Override
	protected void init() {
		super.init();
		if (!loaded) {
			loaded = true;
			closed = false;
			pingExecutor = Executors.newVirtualThreadPerTaskExecutor();
			reloadServers();
		}
	}

	@Override
	protected String screenTitle() {
		return "Multiplayer";
	}

	@Override
	protected String screenSubtitle() {
		return "Saved servers with live status — join DonutSMP or add your own server.";
	}

	@Override
	protected String searchHint() {
		return "Search servers...";
	}

	@Override
	protected String footerHints() {
		return "Up/Down  Select   \u2022   Enter  Join   \u2022   F5  Refresh pings   \u2022   Esc  Back";
	}

	@Override
	protected String countLabel() {
		int n = servers == null ? 0 : servers.size();
		return n + (n == 1 ? " server" : " servers");
	}

	// ------------------------------------------------------------------ data

	private void reloadServers() {
		closeIcons();
		pingStart.clear();
		servers = new ServerList(this.minecraft);
		servers.load();
		startPings();
	}

	/** Re-pings the in-memory ServerList (avoids racing with ServerList.save()'s async disk write). */
	private void startPings() {
		pingGeneration++;
		if (pinger != null) {
			try {
				pinger.removeAll();
			} catch (Throwable ignored) {
			}
		}
		// fresh pinger per ping generation so stale background pings can't touch the new list
		pinger = new ServerStatusPinger();
		if (pingerHolder == null) {
			pingerHolder = EventLoopGroupHolder.remote(this.minecraft.options.useNativeTransport());
		}
		pingStart.clear();
		if (selectedIp == null || findServer(selectedIp) == null) {
			selectedIp = servers != null && servers.size() > 0 ? servers.get(0).ip : null;
		}
		if (servers != null) {
			for (int i = 0; i < servers.size(); i++) {
				ping(servers.get(i));
			}
		}
		scrollTarget = 0f;
		rebuildVisible();
	}

	private void purgeIcon(String ip) {
		if (ip == null) {
			return;
		}
		FaviconTexture icon = icons.remove(ip);
		if (icon != null) {
			try {
				icon.close();
			} catch (Throwable ignored) {
			}
		}
		iconBytes.remove(ip);
		iconReady.remove(ip);
	}

	private ServerData findServer(String ip) {
		if (servers == null || ip == null) {
			return null;
		}
		for (int i = 0; i < servers.size(); i++) {
			ServerData sd = servers.get(i);
			if (ip.equals(sd.ip)) {
				return sd;
			}
		}
		return null;
	}

	private void rebuildVisible() {
		visible.clear();
		if (servers == null) {
			return;
		}
		String q = searchQuery.trim().toLowerCase(Locale.ROOT);
		for (int i = 0; i < servers.size(); i++) {
			ServerData sd = servers.get(i);
			if (q.isEmpty() || (sd.name != null && sd.name.toLowerCase(Locale.ROOT).contains(q))
				|| (sd.ip != null && sd.ip.toLowerCase(Locale.ROOT).contains(q))) {
				visible.add(sd);
			}
		}
		if (visible.isEmpty() && servers.size() > 0) {
			selectedIp = null;
		} else if (selectedIp != null) {
			boolean found = false;
			for (ServerData sd : visible) {
				if (selectedIp.equals(sd.ip)) {
					found = true;
					break;
				}
			}
			if (!found) {
				selectedIp = visible.get(0).ip;
			}
		}
	}

	private void ping(ServerData sd) {
		sd.setState(ServerData.State.PINGING);
		sd.motd = Component.empty();
		sd.status = Component.empty();
		sd.playerList = java.util.Collections.emptyList();
		pingStart.put(sd.ip, System.currentTimeMillis());
		final int gen = pingGeneration;
		final ServerStatusPinger localPinger = pinger;
		final EventLoopGroupHolder holder = pingerHolder;
		final String ip = sd.ip;
		final ExecutorService executor = pingExecutor;
		if (executor == null || localPinger == null || holder == null) {
			pingStart.remove(sd.ip);
			sd.setState(ServerData.State.UNREACHABLE);
			return;
		}
		Runnable task = () -> {
			if (closed || gen != pingGeneration) {
				return;
			}
			try {
				// ServerStatusPinger.pingServer blocks on Connection.connectToServer (TCP handshake),
				// which can take ~20s per dead server on Windows. Run it off the render thread so a
				// long server list with unreachable entries never freezes the game.
				localPinger.pingServer(sd,
					() -> { },
					() -> this.minecraft.execute(() -> {
						if (closed || gen != pingGeneration) {
							return;
						}
						pingStart.remove(ip);
						sd.setState(sd.protocol == SharedConstants.getCurrentVersion().protocolVersion()
							? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE);
					}),
					holder);
			} catch (UnknownHostException e) {
				this.minecraft.execute(() -> failPing(sd, ip, gen));
			} catch (Throwable t) {
				this.minecraft.execute(() -> failPing(sd, ip, gen));
			}
			if (closed || gen != pingGeneration) {
				try {
					localPinger.removeAll();
				} catch (Throwable ignored) {
				}
			}
		};
		try {
			executor.execute(task);
		} catch (Throwable t) {
			pingStart.remove(sd.ip);
			sd.setState(ServerData.State.UNREACHABLE);
		}
	}

	private void failPing(ServerData sd, String ip, int gen) {
		if (closed || gen != pingGeneration) {
			return;
		}
		pingStart.remove(ip);
		if (sd.state() == ServerData.State.PINGING || sd.state() == ServerData.State.INITIAL) {
			sd.setState(ServerData.State.UNREACHABLE);
		}
	}

	private void closeIcons() {
		for (FaviconTexture icon : icons.values()) {
			try {
				icon.close();
			} catch (Throwable ignored) {
			}
		}
		icons.clear();
		iconBytes.clear();
		iconReady.clear();
	}

	private void syncIcon(ServerData sd) {
		byte[] now = sd.getIconBytes();
		byte[] prev = iconBytes.get(sd.ip);
		if (now == null) {
			if (prev != null) {
				FaviconTexture icon = icons.get(sd.ip);
				if (icon != null) {
					try {
						icon.clear();
					} catch (Throwable ignored) {
					}
				}
				iconBytes.remove(sd.ip);
				iconReady.remove(sd.ip);
			}
			return;
		}
		if (prev != null && Arrays.equals(prev, now)) {
			return;
		}
		iconBytes.put(sd.ip, now);
		try {
			FaviconTexture icon = icons.computeIfAbsent(sd.ip, ip -> FaviconTexture.forServer(this.minecraft.getTextureManager(), ip));
			icon.upload(NativeImage.read(now));
			iconReady.add(sd.ip);
		} catch (Throwable t) {
			iconReady.remove(sd.ip);
		}
	}

	@Override
	public void removed() {
		super.removed();
		closed = true;
		pingGeneration++;
		if (pinger != null) {
			pinger.removeAll();
		}
		if (pingExecutor != null) {
			pingExecutor.shutdownNow();
			pingExecutor = null;
		}
		closeIcons();
	}

	@Override
	protected void onScreenTick() {
		if (pinger != null) {
			pinger.tick();
		}
		if (servers != null) {
			long now = System.currentTimeMillis();
			for (int i = 0; i < servers.size(); i++) {
				ServerData sd = servers.get(i);
				if (sd.state() == ServerData.State.PINGING) {
					Long start = pingStart.get(sd.ip);
					if (start != null && now - start > 6500L) {
						sd.setState(ServerData.State.UNREACHABLE);
						pingStart.remove(sd.ip);
					}
				}
			}
		}
	}

	@Override
	protected void onSearchChanged() {
		rebuildVisible();
		scrollTarget = 0f;
	}

	@Override
	protected void onRefreshKey() {
		if (servers != null) {
			for (int i = 0; i < servers.size(); i++) {
				ping(servers.get(i));
			}
		}
	}

	@Override
	protected void onArrowKey(int dir) {
		if (visible.isEmpty()) {
			return;
		}
		int idx = 0;
		for (int i = 0; i < visible.size(); i++) {
			if (visible.get(i).ip.equals(selectedIp)) {
				idx = i;
				break;
			}
		}
		idx = Math.max(0, Math.min(visible.size() - 1, idx + dir));
		selectedIp = visible.get(idx).ip;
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
		ServerData sd = findServer(selectedIp);
		if (sd != null) {
			joinServer(sd);
		}
	}

	private void joinServer(ServerData sd) {
		try {
			ConnectScreen.startConnecting(this, this.minecraft, ServerAddress.parseString(sd.ip), sd, false, null);
		} catch (Throwable t) {
			openModal("Can't join server", t.getMessage() == null ? sd.ip : t.getMessage(), "OK", false, this::closeModal);
		}
	}

	// ------------------------------------------------------------------ header / cards

	@Override
	protected void drawHeaderActions(GuiGraphicsExtractor g, Theme th) {
		drawButton(g, th, "mp:direct", 884, 100, 154, 38, "Direct Connect", Fonts.UI_SMALL, STYLE_GLASS, true, this::openDirectModal);
		drawButton(g, th, "mp:add", 1048, 100, 168, 38, "+  Add Server", Fonts.UI_SMALL, STYLE_PRIMARY, true, this::openAddModal);
	}

	@Override
	protected void drawCards(GuiGraphicsExtractor g, Theme th) {
		if (servers == null) {
			return;
		}
		int n = visible.size();
		float content = n * (CARD_H + CARD_GAP) - CARD_GAP;
		updateScroll(content);
		if (servers.size() == 0) {
			drawEmptyState(g, th, "No servers yet", "Add your first server (e.g. donutSMP) to join multiplayer.", "+  Add Server", this::openAddModal);
			return;
		}
		if (n == 0) {
			drawEmptyState(g, th, "No matches", "No saved server matches \"" + Fonts.UI_SMALL.trim(searchQuery, 180) + "\".", null, null);
			return;
		}
		for (int i = 0; i < n; i++) {
			int y = cardY(i);
			if (y + CARD_H < LIST_Y || y > LIST_Y + LIST_H) {
				continue;
			}
			ServerData sd = visible.get(i);
			syncIcon(sd);
			boolean fullyVisible = y >= LIST_Y + 1 && y + CARD_H <= LIST_Y + LIST_H - 1;
			int x = Math.round(CARD_X);
			int w = Math.round(CARD_W);
			boolean selected = sd.ip.equals(selectedIp);
			float hv = drawCardFrame(g, th, "srv:" + sd.ip, x, y, w, Math.round(CARD_H), selected, fullyVisible ? () -> selectedIp = sd.ip : null);

			// icon / monogram
			int is = 52;
			int ix = x + 16;
			int iy = y + (Math.round(CARD_H) - is) / 2;
			FaviconTexture icon = icons.get(sd.ip);
			if (icon != null && iconReady.contains(sd.ip)) {
				Render2D.roundedRect(g, ix - 1, iy - 1, is + 2, is + 2, 13, 0x30FFFFFF);
				g.enableScissor(ix, iy, ix + is, iy + is);
				try {
					Render2D.tex(g, icon.textureLocation(), 64, 64, ix, iy, is, is, -1);
				} finally {
					g.disableScissor();
				}
			} else {
				String base = sd.name == null || sd.name.isBlank() ? sd.ip : sd.name;
				drawMonogram(g, ix, iy, is, base, sd.ip == null ? 0 : sd.ip.hashCode(), th.accent);
			}

			// text column
			int tx = ix + is + 16;
			int buttonsW = 74 + 8 + 52 + 8 + 64 + 14;
			int textRight = x + w - buttonsW - 8;
			int maxW = Math.max(60, textRight - tx);
			String title = sd.name == null || sd.name.isBlank() ? sd.ip : sd.name;
			Fonts.UI_LABEL.draw(g, Fonts.UI_LABEL.trim(title, maxW), tx, y + 11, WHITE);
			String addr = sd.ip == null ? "" : sd.ip;
			String ver = sd.version != null ? sd.version.getString().replaceAll("(?i)\u00a7[0-9a-fk-orx]", "").trim() : "";
			if (!ver.isBlank() && ver.length() <= 24) {
				addr = addr + "   \u2022   " + ver;
			}
			Fonts.UI_TINY.draw(g, Fonts.UI_TINY.trim(addr, maxW), tx, y + 34, Render2D.multiplyAlpha(MUTED, 0.9f));

			// status line
			ServerData.State state = sd.state();
			int sy = y + 56;
			int sx = tx;
			if (state == ServerData.State.SUCCESSFUL) {
				int ping = (int) Math.max(0, sd.ping);
				int pingCol = ping <= 150 ? 0xFF3DDC97 : ping <= 350 ? 0xFFFFB454 : 0xFFFF6F8E;
				sx += drawChip(g, sx, sy, ping + " ms", pingCol, 0x2A) + 6;
				ServerStatus.Players pl = sd.players;
				if (pl != null) {
					sx += drawChip(g, sx, sy, pl.online() + "/" + pl.max() + " online", 0xFF7FD1FF, 0x26) + 6;
				}
			} else if (state == ServerData.State.PINGING || state == ServerData.State.INITIAL) {
				sx += drawChip(g, sx, sy, "Pinging...", 0xFFFFB454, 0x26) + 6;
			} else if (state == ServerData.State.INCOMPATIBLE) {
				sx += drawChip(g, sx, sy, "Incompatible version", 0xFFFFB454, 0x26) + 6;
			} else {
				sx += drawChip(g, sx, sy, "Can't reach server", 0xFFFF6F8E, 0x26) + 6;
			}
			String motd = sd.motd == null ? "" : sd.motd.getString();
			motd = motd.replaceAll("(?i)\u00a7[0-9a-fk-orx]", "").replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
			if (!motd.isEmpty() && sx + 40 < textRight) {
				Fonts.UI_TINY.draw(g, Fonts.UI_TINY.trim(motd, textRight - sx), sx + 2, sy + 4, Render2D.multiplyAlpha(MUTED, 0.82f));
			}

			if (fullyVisible) {
				int bh = 28;
				int by = y + (Math.round(CARD_H) - bh) / 2;
				int deleteX = x + w - 14 - 64;
				int editX = deleteX - 8 - 52;
				int playX = editX - 8 - 74;
				drawButton(g, th, "srv:play:" + sd.ip, playX, by, 74, bh, "Play", Fonts.UI_SMALL, STYLE_PRIMARY, true, () -> joinServer(sd));
				drawButton(g, th, "srv:edit:" + sd.ip, editX, by, 52, bh, "Edit", Fonts.UI_SMALL, STYLE_GLASS, true, () -> openEditModal(sd));
				drawButton(g, th, "srv:del:" + sd.ip, deleteX, by, 64, bh, "Delete", Fonts.UI_SMALL, STYLE_DANGER, true, () -> openDeleteModal(sd));
			}
		}
	}

	// ------------------------------------------------------------------ modals

	private void openAddModal() {
		openModal("Add Server", "Give the server a name and its address (host or host:port).", "Add Server", false, () -> {
			String ip = fieldValue(1);
			if (ip.isBlank()) {
				setModalError("Server address is required.");
				modalFocus = 1;
				return;
			}
			if (ip.contains(" ")) {
				setModalError("Server address can't contain spaces.");
				modalFocus = 1;
				return;
			}
			String name = fieldValue(0);
			if (name.isBlank()) {
				name = ip;
			}
			ServerData sd = new ServerData(name, ip, ServerData.Type.OTHER);
			ServerData existing = servers.unhide(ip);
			if (existing != null) {
				existing.copyNameIconFrom(sd);
			} else {
				servers.add(sd, false);
			}
			servers.save();
			selectedIp = ip;
			closeModal();
			startPings();
		}, field("Server Name", "My Server", 40, ""), field("Server Address", "play.example.com or host:port", 128, ""));
	}

	private void openEditModal(ServerData sd) {
		openModal("Edit Server", "Change the display name or address of this server.", "Save Changes", false, () -> {
			String ip = fieldValue(1);
			if (ip.isBlank()) {
				setModalError("Server address is required.");
				modalFocus = 1;
				return;
			}
			if (ip.contains(" ")) {
				setModalError("Server address can't contain spaces.");
				modalFocus = 1;
				return;
			}
			String name = fieldValue(0);
			if (name.isBlank()) {
				name = ip;
			}
			boolean ipChanged = !ip.equals(sd.ip);
			String oldIp = sd.ip;
			sd.name = name;
			if (ipChanged) {
				sd.ip = ip;
				sd.setIconBytes(null);
				sd.ping = 0;
				sd.protocol = 0;
				sd.players = null;
				sd.motd = Component.empty();
				purgeIcon(oldIp);
			}
			servers.save();
			selectedIp = ip;
			closeModal();
			startPings();
		}, field("Server Name", "My Server", 40, sd.name == null ? "" : sd.name), field("Server Address", "play.example.com or host:port", 128, sd.ip == null ? "" : sd.ip));
	}

	private void openDeleteModal(ServerData sd) {
		String name = sd.name == null || sd.name.isBlank() ? sd.ip : sd.name;
		openModal("Delete Server", "Remove \"" + name + "\" from your saved server list? This can't be undone.", "Delete Server", true, () -> {
			servers.remove(sd);
			servers.save();
			purgeIcon(sd.ip);
			if (sd.ip != null && sd.ip.equals(selectedIp)) {
				selectedIp = null;
			}
			closeModal();
			startPings();
		});
	}

	private void openDirectModal() {
		openModal("Direct Connect", "Join a server without saving it to your list first.", "Join Server", false, () -> {
			String ip = fieldValue(0);
			if (ip.isBlank()) {
				setModalError("Server address is required.");
				return;
			}
			if (ip.contains(" ")) {
				setModalError("Server address can't contain spaces.");
				return;
			}
			ServerData existing = findServer(ip);
			if (existing == null) {
				existing = new ServerData(ip, ip, ServerData.Type.OTHER);
				servers.add(existing, true);
				servers.save();
			}
			closeModal();
			joinServer(existing);
		}, field("Server Address", "play.example.com or host:port", 128, ""));
	}
}
