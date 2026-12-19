package dev.nova.client.module.impl.player;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudManager;
import dev.nova.client.mixin.PlayerTabOverlayAccessor;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.ui.NotificationManager;
import dev.nova.client.util.StaffMatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.PlayerTeam;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Staff Detector (DonutSMP): finds online staff and shows them in a HUD list and alerts
 * when someone joins or leaves. Sources:
 * 1) tab list entries: rank tags in the tab display name / team prefix & suffix
 *    (e.g. "[MOD] Alex", "Admin | Steve", "SrMod", "Helper", "Owner", ...)
 * 2) tab list header / footer sections such as "Staff Online: Alex, Steve" or "[MOD] Alex"
 */
public final class StaffDetectorModule extends Module {
	private static final Pattern FORMATTING = Pattern.compile("(?i)\u00a7[0-9a-fk-or]");
	private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
	private static final Pattern BRACKET_STAFF = Pattern.compile(
		"(?i)[\\[\\(\\{<]\\s*(?:staff|senior[\\s._-]*mod(?:erator)?|sr\\.?[\\s._-]*mod(?:erator)?|mod(?:erator)?|admin(?:istrator)?|sr\\.?[\\s._-]*admin|co[\\s._-]?owner|owner|helper|manager|developer|dev|support|builder|curator|trial(?:[\\s._-]*mod(?:erator)?)?|watchdog)\\s*[\\]\\)\\}>]\\s*[:|\\-]?\\s*([A-Za-z0-9_]{3,16})");
	private static final Set<String> RESERVED = Set.of(
		"staff", "mod", "mods", "moderator", "moderators", "srmod", "sradmin", "admin", "admins", "administrator",
		"owner", "coowner", "helper", "helpers", "manager", "developer", "dev", "support", "builder", "curator",
		"trial", "watchdog", "online", "offline", "list", "currently", "none", "and", "total", "players", "player",
		"members", "member", "team", "the", "are", "is", "with", "for", "from", "true", "false",
		"afk", "away", "busy", "vanish", "vanished", "spectating", "lobby", "hub", "smp", "survival", "donut",
		"donutsmp", "discord", "store", "shop", "buy", "rank", "ranks", "join", "play", "click", "here", "welcome",
		"use", "type", "command", "info", "help", "status", "report", "reports", "open", "closed", "available", "unavailable");
	private static final int MAX_STAFF = 40;

	private final BoolSetting chatAlerts = add(new BoolSetting("Chat Alerts", "Chat message + toast when staff join or leave.", true));
	private final BoolSetting onlyDonut = add(new BoolSetting("Only on DonutSMP", "Detect staff only when connected to DonutSMP.", true));

	private static volatile boolean active = false;
	private static volatile boolean watching = false;
	private static volatile List<String> STAFF = List.of();       // display labels (rank + name)
	private static volatile List<String> STAFF_NAMES = List.of(); // plain profile names (used by Staff Guard)

	private List<String> previousLabels = new ArrayList<>();
	private List<String> previousNames = new ArrayList<>();
	private boolean initialised = false;
	private int timer = 0;

	public StaffDetectorModule() {
		super("Staff Detector", "Shows which staff are online (tab list tags and staff sections).", Category.PLAYER);
	}

	public static boolean isModuleActive() {
		return active;
	}

	/** True while actively watching (module on and either not restricted to DonutSMP or on DonutSMP). */
	public static boolean isWatching() {
		return active && watching;
	}

	/** Display labels of online staff (e.g. "[MOD] Alex"). */
	public static List<String> getStaff() {
		return STAFF;
	}

	/** Plain profile names of online staff. */
	public static List<String> getStaffNames() {
		return STAFF_NAMES;
	}

	public static boolean onDonut(Minecraft mc) {
		try {
			ServerData sd = mc.getCurrentServer();
			if (sd == null || sd.ip == null) {
				return false;
			}
			return sd.ip.toLowerCase(Locale.ROOT).contains("donutsmp");
		} catch (Throwable t) {
			return false;
		}
	}

	@Override
	public void onEnable() {
		active = true;
		resetScan();
		if (!ConfigManager.isLoading()) {
			HudManager.setEnabled("staff_list", true);
		}
	}

	@Override
	public void onDisable() {
		active = false;
		watching = false;
		resetScan();
	}

	private void resetScan() {
		initialised = false;
		timer = 0;
		previousLabels = new ArrayList<>();
		previousNames = new ArrayList<>();
		STAFF = List.of();
		STAFF_NAMES = List.of();
	}

	@Override
	public void onTick(Minecraft mc) {
		if (!active || mc.player == null || mc.getConnection() == null || mc.gui == null || mc.gui.screen() != null) {
			return;
		}
		boolean nowWatching = !onlyDonut.get() || onDonut(mc);
		if (nowWatching != watching) {
			// server changed: reset the detected list silently
			watching = nowWatching;
			resetScan();
		}
		if (!watching) {
			return;
		}
		if (++timer < 15) {
			return;
		}
		timer = 0;
		scan(mc);
	}

	private void scan(Minecraft mc) {
		List<String> labels = new ArrayList<>();
		List<String> names = new ArrayList<>();
		try {
			for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
				String text = buildDisplayText(info);
				if (!StaffMatcher.matches(text)) {
					continue;
				}
				String name = info.getProfile().name();
				String label = clean(text);
				if (label.isEmpty()) {
					label = name;
				}
				addFound(labels, names, label, name);
				if (names.size() >= MAX_STAFF) {
					break;
				}
			}
		} catch (Throwable ignored) {
		}
		try {
			Object overlay = mc.gui.hud.getTabList();
			PlayerTabOverlayAccessor tab = (PlayerTabOverlayAccessor) (Object) overlay;
			parseStaffSection(tab.nova$getHeader(), labels, names);
			parseStaffSection(tab.nova$getFooter(), labels, names);
		} catch (Throwable ignored) {
		}

		STAFF = List.copyOf(labels);
		STAFF_NAMES = List.copyOf(names);
		if (initialised) {
			for (int i = 0; i < names.size(); i++) {
				if (indexOfIgnoreCase(previousNames, names.get(i)) < 0) {
					alert(mc, labels.get(i) + " joined the server.");
				}
			}
			for (int i = 0; i < previousNames.size(); i++) {
				if (indexOfIgnoreCase(names, previousNames.get(i)) < 0) {
					alert(mc, previousLabels.get(i) + " left the server.");
				}
			}
		}
		initialised = true;
		previousLabels = new ArrayList<>(labels);
		previousNames = new ArrayList<>(names);
	}

	/** Parses "Staff Online: A, B" or "[MOD] Alex" style lines from the tab header/footer. */
	private static void parseStaffSection(Component component, List<String> labels, List<String> names) {
		if (component == null) {
			return;
		}
		String raw = stripFormatting(component.getString());
		if (raw == null || raw.isEmpty()) {
			return;
		}
		String[] rawLines = raw.split("\\R");
		String[] lines = new String[rawLines.length];
		for (int i = 0; i < rawLines.length; i++) {
			lines[i] = clean(rawLines[i]);
		}
		for (int i = 0; i < lines.length; i++) {
			String cleanLine = lines[i];
			if (cleanLine.isEmpty()) {
				continue;
			}
			Matcher bracket = BRACKET_STAFF.matcher(cleanLine);
			while (bracket.find()) {
				String name = bracket.group(1);
				if (!isReserved(name)) {
					addFound(labels, names, name, name);
				}
			}
			if (!StaffMatcher.matches(cleanLine)) {
				continue;
			}
			int colon = Math.max(cleanLine.lastIndexOf(':'), cleanLine.lastIndexOf('>'));
			if (colon >= 0 && colon < cleanLine.length() - 1) {
				addNamesFromText(cleanLine.substring(colon + 1), labels, names);
			}
			if (colon < 0 || colon >= cleanLine.length() - 1) {
				// heading line ("Staff Online" / "Staff Online:") followed by name lines
				for (int j = i + 1; j < lines.length && j <= i + 3; j++) {
					String next = lines[j];
					if (next.isEmpty()) {
						break;
					}
					if (StaffMatcher.matches(next)) {
						break; // next heading
					}
					if (next.indexOf(':') >= 0 || next.indexOf('=') >= 0 || next.indexOf('/') >= 0 || next.indexOf('.') >= 0) {
						continue; // other info lines (server, store, discord ...)
					}
					addNamesFromText(next, labels, names);
				}
			}
		}
	}

	private static void addNamesFromText(String text, List<String> labels, List<String> names) {
		Matcher user = USERNAME.matcher(text);
		while (user.find()) {
			String token = user.group();
			if (isReserved(token) || isAllDigits(token)) {
				continue;
			}
			addFound(labels, names, token, token);
		}
	}

	private static void addFound(List<String> labels, List<String> names, String label, String name) {
		if (name == null || name.isEmpty() || names.size() >= MAX_STAFF) {
			return;
		}
		if (indexOfIgnoreCase(names, name) >= 0) {
			return;
		}
		names.add(name);
		labels.add(label == null || label.isEmpty() ? name : label);
	}

	private static int indexOfIgnoreCase(List<String> list, String value) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).equalsIgnoreCase(value)) {
				return i;
			}
		}
		return -1;
	}

	private static boolean isReserved(String token) {
		return RESERVED.contains(token.toLowerCase(Locale.ROOT));
	}

	private static boolean isAllDigits(String s) {
		for (int i = 0; i < s.length(); i++) {
			if (!Character.isDigit(s.charAt(i))) {
				return false;
			}
		}
		return true;
	}

	private static String stripFormatting(String s) {
		return s == null ? "" : FORMATTING.matcher(s).replaceAll("");
	}

	private static String buildDisplayText(PlayerInfo info) {
		StringBuilder sb = new StringBuilder();
		try {
			Component tab = info.getTabListDisplayName();
			if (tab != null) {
				sb.append(tab.getString()).append(' ');
			}
			PlayerTeam team = info.getTeam();
			if (team != null) {
				sb.append(team.getPlayerPrefix().getString()).append(' ');
				sb.append(team.getPlayerSuffix().getString()).append(' ');
			}
		} catch (Throwable ignored) {
		}
		sb.append(info.getProfile().name());
		return sb.toString();
	}

	private static String clean(String s) {
		return stripFormatting(s).replaceAll("\\s+", " ").trim();
	}

	private void alert(Minecraft mc, String msg) {
		dev.nova.client.audio.NovaSounds.playNotify();
		NotificationManager.toast("Staff Detector", msg, NotificationManager.Type.INFO);
		if (chatAlerts.get() && mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("\u00a7c\u00a7l[Staff]\u00a7r \u00a7f" + msg));
		}
	}
}
