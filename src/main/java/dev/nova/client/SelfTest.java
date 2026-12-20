package dev.nova.client;

import dev.nova.client.audio.NovaSounds;
import dev.nova.client.audio.SpotifyService;
import dev.nova.client.hud.HudManager;
import dev.nova.client.mods.ModInstaller;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.combat.AutoTotemModule;
import dev.nova.client.module.impl.donut.BaseHunterModule;
import dev.nova.client.module.impl.donut.BlockEspModule;
import dev.nova.client.module.impl.donut.ChunkLoaderModule;
import dev.nova.client.module.impl.donut.ItemEspModule;
import dev.nova.client.module.impl.donut.NetheriteFinderModule;
import dev.nova.client.module.impl.donut.PortalFinderModule;
import dev.nova.client.module.impl.donut.SpawnerFinderModule;
import dev.nova.client.module.impl.donut.StashFinderModule;
import dev.nova.client.module.impl.donut.StorageEspModule;
import dev.nova.client.module.impl.donut.SusChunksModule;
import dev.nova.client.module.impl.misc.AutoArmorModule;
import dev.nova.client.module.impl.misc.AutoToolModule;
import dev.nova.client.module.impl.misc.FastExpModule;
import dev.nova.client.module.impl.misc.FastPlaceModule;
import dev.nova.client.module.impl.misc.NovaPauseModule;
import dev.nova.client.module.impl.misc.NovaSoundsModule;
import dev.nova.client.ui.NovaPauseScreen;
import dev.nova.client.module.impl.player.StaffDetectorModule;
import dev.nova.client.module.impl.render.PlayerEspModule;
import dev.nova.client.module.impl.render.TrajectoriesModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.ui.ClickGuiScreen;
import dev.nova.client.ui.HudEditorScreen;
import dev.nova.client.ui.NotificationManager;
import dev.nova.client.ui.NovaMultiplayerScreen;
import dev.nova.client.ui.NovaSingleplayerScreen;
import dev.nova.client.ui.SelfTestHudScreen;
import dev.nova.client.visual.NovaVisuals;
import dev.nova.client.world.BaseStore;
import dev.nova.client.world.FinderStore;
import dev.nova.client.world.SusChunk;
import dev.nova.client.world.SusChunkStore;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Locale;

/**
 * Avtomatski vizualni in funkcijski test (vklopljen z -Dnova.selftest=true):
 * posname ClickGUI strani (list/grid, teme, base finding ...), HUD, toast-e, HUD editor,
 * nato v svetu "New World" preizkusi BaseHunter in Sus Chunks (odstotek verjetnosti baze).
 */
public final class SelfTest {
	private static final int WAIT = 24;
	private static final String WORLD = "New World";
	private static int phase = -1;
	private static int settle = 60;
	private static int wait = 0;
	private static int guard = 0;
	private static int pendingClicks = 0;
	private static int pendingX = 0;
	private static int pendingY = 0;
	private static int shotsRequested = 0;
	private static int shotsDone = 0;
	private static ClickGuiScreen gui = null;
	private static boolean[] restoreModules = null;
	private static boolean restoreRegion = false;
	private static boolean restoreRadar = false;
	private static boolean restoreSusHud = false;
	private static boolean restoreStaffHud = false;
	private static boolean restoreStaffDetector = false;
	private static boolean restoreOnlyDonut = true;
	private static BoolSetting onlyDonutSetting = null;
	private static boolean restoreNotif = true;
	private static int[][] placed = null;
	private static double origX, origY, origZ;
	private static float origYaw, origPitch;
	private static ModInstaller.SearchResult modrinthTestResult;
	private static boolean allowPauseShot = false;
	private static boolean allowMenuShot = false;
	private static int lyricsShotWait = 0;

	private SelfTest() {
	}

	private static void next(int ticks) {
		wait = ticks;
	}

	private static void shot(Minecraft mc, String name) {
		shotsRequested++;
		try {
			Screenshot.grab(mc.gameDirectory, "nova_" + name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
				component -> {
					shotsDone++;
					NovaClient.LOGGER.info("[Nova] SelfTest screenshot: {}", component.getString());
				});
		} catch (Throwable t) {
			shotsDone++;
			NovaClient.LOGGER.warn("[Nova] SelfTest screenshot failed: {}", t.toString());
		}
	}

	private static Module[] testModules() {
		return new Module[]{
			ModuleManager.getByName("Sprint"), ModuleManager.getByName("Fullbright"), ModuleManager.getByName("Zoom"),
			ModuleManager.getByName("BaseHunter"), ModuleManager.getByName("Sus Chunks")
		};
	}

	private static void prepareHud() {
		restoreNotif = dev.nova.client.config.ConfigManager.notificationsEnabled;
		dev.nova.client.config.ConfigManager.notificationsEnabled = false;
		var region = HudManager.getElement("donut_region");
		var radar = HudManager.getElement("base_radar");
		var sus = HudManager.getElement("sus_chunks");
		var staffHud = HudManager.getElement("staff_list");
		restoreRegion = region != null && region.isEnabled();
		restoreRadar = radar != null && radar.isEnabled();
		restoreSusHud = sus != null && sus.isEnabled();
		restoreStaffHud = staffHud != null && staffHud.isEnabled();
		Module[] mods = testModules();
		restoreModules = new boolean[mods.length];
		for (int i = 0; i < mods.length; i++) {
			if (mods[i] != null) {
				restoreModules[i] = mods[i].isEnabled();
				if (!mods[i].isEnabled()) {
					mods[i].setEnabled(true);
				}
			}
		}
		HudManager.setEnabled("donut_region", true);
		HudManager.setEnabled("base_radar", true);
		HudManager.setEnabled("sus_chunks", true);
		HudManager.setEnabled("staff_list", true);
	}

	/** Preveri, da Backspace/Delete v key-capture modalu zbriše keybind modula (npr. Trigger Bot). */
	private static void testKeybindClearing(ClickGuiScreen gui) {
		try {
			Module tb = ModuleManager.getByName("Trigger Bot");
			if (tb == null) {
				return;
			}
			int prev = tb.getKeybind();
			tb.setKeybind(org.lwjgl.glfw.GLFW.GLFW_KEY_Y);
			gui.selftestBeginBinding(tb);
			boolean handled = gui.keyPressed(new net.minecraft.client.input.KeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0));
			NovaClient.LOGGER.info("[Nova] SelfTest: keybind clear (Backspace) -> keybind={} handled={}", tb.getKeybind(), handled);
			tb.setKeybind(org.lwjgl.glfw.GLFW.GLFW_KEY_Y);
			gui.selftestBeginBinding(tb);
			handled = gui.keyPressed(new net.minecraft.client.input.KeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE, 0, 0));
			NovaClient.LOGGER.info("[Nova] SelfTest: keybind clear (Delete) -> keybind={} handled={}", tb.getKeybind(), handled);
			tb.setKeybind(org.lwjgl.glfw.GLFW.GLFW_KEY_Y);
			gui.selftestBeginBinding(tb);
			handled = gui.keyPressed(new net.minecraft.client.input.KeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_K, 0, 0));
			NovaClient.LOGGER.info("[Nova] SelfTest: keybind bind (K) -> keybind={} handled={}", tb.getKeybind(), handled);
			tb.setKeybind(prev);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] SelfTest: keybind clear test failed: {}", t.toString());
		}
	}

	private static void pushToasts() {
		NotificationManager.toast("Sus Chunks", "Very likely base 94% — NE 124m", NotificationManager.Type.SUCCESS);
		NotificationManager.toast("BaseHunter", "Score 27 at X 1240 Z -560 (238m SE)", NotificationManager.Type.SUCCESS);
		NotificationManager.toast("Mods", "Could not reach Modrinth — check connection.", NotificationManager.Type.WARN);
	}

	private static void restoreHud() {
		Module[] mods = testModules();
		if (restoreModules != null) {
			for (int i = 0; i < mods.length; i++) {
				if (mods[i] != null && mods[i].isEnabled() != restoreModules[i]) {
					mods[i].setEnabled(restoreModules[i]);
				}
			}
		}
		HudManager.setEnabled("donut_region", restoreRegion);
		HudManager.setEnabled("base_radar", restoreRadar);
		HudManager.setEnabled("sus_chunks", restoreSusHud);
		HudManager.setEnabled("staff_list", restoreStaffHud);
		dev.nova.client.config.ConfigManager.notificationsEnabled = restoreNotif;
	}

	public static void tick(Minecraft mc) {
		if (phase == -2) {
			return;
		}
		try {
			// automated test must keep running even when the dev window is not focused
			if (mc.options != null) {
				mc.options.pauseOnLostFocus = false;
			}
		} catch (Throwable ignored) {
		}
		if (Boolean.getBoolean("nova.selftest.studio")) {
			tickStudioOnly(mc);
			return;
		}
		if (Boolean.getBoolean("nova.selftest.menus")) {
			tickMenusOnly(mc);
			return;
		}
		if (phase == -3) {
			if (mc.player != null && mc.level != null && mc.gui != null && mc.gui.screen() == null) {
				if (System.getProperty("nova.selftest.quick") != null) {
					phase = 133;
					wait = 6;
					NovaClient.LOGGER.info("[Nova] SelfTest: world loaded (quick mode: jumping to lyrics/menu/finder phases)");
				} else {
					phase = 100;
					wait = 30;
					NovaClient.LOGGER.info("[Nova] SelfTest: world loaded");
				}
			}
			return;
		}
		if (phase >= 100) {
			tickWorld(mc);
			return;
		}
		if (mc.gui == null || mc.player != null) {
			return;
		}
		if (phase < 0) {
			if (!(mc.gui.screen() instanceof TitleScreen) && !(mc.gui.screen() instanceof dev.nova.client.ui.NovaHomeScreen)) {
				return;
			}
			if (--settle > 0) {
				return;
			}
			phase = 0;
			wait = 0;
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		if (shotsDone < shotsRequested) {
			if (++guard < 120) {
				return;
			}
		}
		guard = 0;
		if (pendingClicks > 0) {
			gui.selftestClickVirtual(pendingX, pendingY, 0);
			pendingClicks--;
			next(pendingClicks > 0 ? 6 : WAIT);
			return;
		}
		phase++;
		switch (phase) {
			case 1 -> {
				gui = new ClickGuiScreen(ClickGuiScreen.Page.ALL);
				mc.gui.setScreen(gui);
				testKeybindClearing(gui);
				next(WAIT + 8);
			}
			case 2 -> {
				gui.selftestClickVirtual(200, 178, 0); // razširi FPS Boost
				next(WAIT);
			}
			case 3 -> {
				shot(mc, "gui_all");
				next(WAIT);
			}
			case 4 -> {
				gui.selftestClickVirtual(540, 43, 0); // grid view
				next(WAIT);
			}
			case 5 -> {
				shot(mc, "gui_grid");
				next(WAIT);
			}
			case 6 -> {
				gui.selftestClickVirtual(523, 43, 0); // nazaj na list view
				next(WAIT);
			}
			case 7 -> {
				gui.selftestClickVirtual(64, 99, 0); // Combat
				next(WAIT);
			}
			case 8 -> {
				shot(mc, "gui_combat");
				next(WAIT);
			}
			case 9 -> {
				gui.selftestClickVirtual(64, 159, 0); // Base Finding
				next(WAIT);
			}
			case 10 -> {
				shot(mc, "gui_basefinding");
				next(WAIT);
			}
			case 11 -> {
				gui.selftestClickVirtual(64, 215, 0); // Settings
				next(WAIT);
			}
			case 12 -> {
				shot(mc, "gui_settings");
				pendingClicks = 5; // +5x -> UI Scale 125%
				pendingX = 526;
				pendingY = 228;
				next(WAIT);
			}
			case 13 -> {
				shot(mc, "gui_settings_scaled");
				pendingClicks = 1; // klik na % -> reset na 100%
				pendingX = 496;
				pendingY = 228;
				next(WAIT + 4);
			}
			case 14 -> {
				gui.selftestClickVirtual(64, 235, 0); // Themes
				next(WAIT);
			}
			case 15 -> {
				shot(mc, "gui_themes");
				next(WAIT);
			}
			case 16 -> {
				gui.selftestClickVirtual(342, 87, 0); // Cobalt (2. kartica)
				next(WAIT + 10);
			}
			case 17 -> {
				shot(mc, "gui_theme_cobalt");
				next(WAIT);
			}
			case 18 -> {
				gui.selftestClickVirtual(205, 87, 0); // nazaj na Vault
				next(WAIT + 10);
			}
			case 19 -> {
				gui.selftestClickVirtual(64, 255, 0); // Configs
				next(WAIT);
			}
			case 20 -> {
				shot(mc, "gui_configs");
				next(WAIT);
			}
			case 21 -> {
				gui.selftestClickVirtual(64, 275, 0); // Keybinds
				next(WAIT);
			}
			case 22 -> {
				shot(mc, "gui_keybinds");
				next(WAIT);
			}
			case 23 -> {
				gui.selftestClickVirtual(64, 295, 0); // Mods
				next(WAIT);
			}
			case 24 -> {
				shot(mc, "gui_mods");
				next(WAIT);
			}
			case 25 -> {
				prepareHud();
				mc.gui.setScreen(new SelfTestHudScreen());
				next(WAIT + 6);
			}
			case 26 -> {
				shot(mc, "hud");
				next(WAIT);
			}
			case 27 -> {
				pushToasts();
				next(14);
			}
			case 28 -> {
				shot(mc, "hud_toasts");
				next(WAIT);
			}
			case 29 -> {
				restoreHud();
				mc.gui.setScreen(new HudEditorScreen());
				next(WAIT + 10);
			}
			case 30 -> {
				shot(mc, "hud_editor");
				next(WAIT);
			}
			case 31 -> {
				// new ClickGUI over the HUD editor: check Player/Misc pages and new module wiring
				gui = new ClickGuiScreen(ClickGuiScreen.Page.ALL);
				mc.gui.setScreen(gui);
				phase = 39;
				next(WAIT + 6);
			}
			case 40 -> {
				gui.selftestClickVirtual(64, 139, 0); // Player
				next(WAIT);
			}
			case 41 -> {
				shot(mc, "gui_player");
				next(WAIT);
			}
			case 42 -> {
				gui.selftestClickVirtual(64, 179, 0); // Misc
				next(WAIT);
			}
			case 43 -> {
				shot(mc, "gui_misc");
				next(WAIT);
			}
			case 44 -> {
				gui.selftestClickVirtual(64, 315, 0); // Visuals
				next(WAIT);
			}
			case 45 -> {
				shot(mc, "gui_visuals");
				next(WAIT);
			}
			case 46 -> {
				gui.selftestClickVirtual(352, 190, 0); // druga kartica: Aurora Veil
				next(WAIT);
			}
			case 47 -> {
				shot(mc, "gui_visuals_aurora");
				NovaClient.LOGGER.info("[Nova] SelfTest: visual card clicked -> id={} idx={}", NovaVisuals.get().id, NovaVisuals.index());
				next(6);
			}
			case 48 -> {
				gui.selftestScrollVirtual(340, 180, -12.0); // dol do moznosti
				next(WAIT);
			}
			case 49 -> {
				shot(mc, "gui_visuals_options");
				NovaVisuals.select(0); // nazaj na Nebula Night za svet
				next(6);
			}
			case 50 -> {
				testNewModules();
				// Modrinth browser: open Mods page and kick off a search so results are ready for the screenshot
				gui = new ClickGuiScreen(ClickGuiScreen.Page.MODS);
				mc.gui.setScreen(gui);
				ModInstaller.searchModrinth("sodium", false);
				next(10);
			}
			case 51 -> {
				gui.selftestClickVirtual(250, 64, 0); // Modrinth tab
				next(WAIT + 12);
			}
			case 52 -> {
				shot(mc, "gui_mods_modrinth");
				NovaClient.LOGGER.info("[Nova] SelfTest: Modrinth browser results={} loading={} error={}",
					ModInstaller.browse().results.size(), ModInstaller.browse().loading, ModInstaller.browse().error);
				next(WAIT);
			}
			case 53 -> {
				mc.gui.setScreen(null); // na title screenu -> TitleScreenMixin prikaze NovaHomeScreen
				next(WAIT + 6);
			}
			case 54 -> {
				shot(mc, "home");
				NovaClient.LOGGER.info("[Nova] SelfTest: home screen={} customHome={}", mc.gui.screen() != null ? mc.gui.screen().getClass().getSimpleName() : "null", dev.nova.client.config.ConfigManager.customHome);
				next(WAIT);
			}
			case 55 -> {
				mc.gui.setScreen(new dev.nova.client.ui.SelfTestLoadingScreen());
				NovaVisuals.select(0);
				next(WAIT + 6);
			}
			case 56 -> {
				shot(mc, "loading");
				next(WAIT);
			}
			case 57 -> {
				mc.gui.setScreen(null);
				next(8);
			}
			case 58 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: opening world '{}'", WORLD);
				try {
					mc.createWorldOpenFlows().openWorld(WORLD, () -> NovaClient.LOGGER.warn("[Nova] SelfTest: openWorld cancelled"));
					phase = -3;
				} catch (Throwable t) {
					NovaClient.LOGGER.warn("[Nova] SelfTest: openWorld failed: {}", t.toString());
					phase = -2;
				}
			}
			default -> next(0);
		}
	}

	private static void cmd(Minecraft mc, String c) {
		mc.getConnection().sendCommand(c);
	}

	/** Preveri registracijo novih modulov, samodejni vklop Bypass + Staff Detector in HUD element staff_list. */
	private static void testNetheriteParser() {
		FriendlyByteBuf buf = null;
		try {
			int target = Block.getId(Blocks.ANCIENT_DEBRIS.defaultBlockState());
			int netherrack = Block.getId(Blocks.NETHERRACK.defaultBlockState());
			buf = new FriendlyByteBuf(Unpooled.buffer());
			// section 0: palette mentions ancient debris (index 0) but every value uses netherrack (index 1) -> hidden
			buf.writeShort(1);
			buf.writeShort(0);
			buf.writeByte(4);
			buf.writeVarInt(2);
			buf.writeVarInt(target);
			buf.writeVarInt(netherrack);
			for (int i = 0; i < 256; i++) {
				buf.writeLong(0x1111111111111111L);
			}
			buf.writeByte(0);
			buf.writeVarInt(1);
			// section 1: palette mentions target and it is used once -> confirmed
			buf.writeShort(1);
			buf.writeShort(0);
			buf.writeByte(4);
			buf.writeVarInt(2);
			buf.writeVarInt(netherrack);
			buf.writeVarInt(target);
			buf.writeLong(1L);
			for (int i = 0; i < 255; i++) {
				buf.writeLong(0L);
			}
			buf.writeByte(0);
			buf.writeVarInt(1);
			// section 2: single-value netherrack palette, no debris
			buf.writeShort(1);
			buf.writeShort(0);
			buf.writeByte(0);
			buf.writeVarInt(netherrack);
			buf.writeByte(0);
			buf.writeVarInt(1);
			List<NetheriteFinderModule.Found> found = NetheriteFinderModule.scanSections(buf, 3, 4, target);
			boolean ok = found.size() == 2
				&& found.get(0).sectionY() == 4 && found.get(0).usedCount() == 0
				&& found.get(1).sectionY() == 5 && found.get(1).usedCount() == 1;
			NovaClient.LOGGER.info("[Nova] SelfTest: NetheriteFinder parser ok={} found={} remaining={}", ok, found, buf.readableBytes());
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] SelfTest: NetheriteFinder parser test failed: {}", t.toString());
		} finally {
			if (buf != null) {
				try {
					buf.release();
				} catch (Throwable ignored) {
				}
			}
		}
	}

	private static void testNewModules() {
		testNetheriteParser();
		try {
			NovaClient.LOGGER.info("[Nova] SelfTest: sounds {}", NovaSounds.selftestStatus());
			NovaClient.LOGGER.info("[Nova] SelfTest: sfx play {}", NovaSounds.selftestPlaySfx());
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] SelfTest: sound check failed: {}", t.toString());
		}
		Module ca = ModuleManager.getByName("Crystal Aura");
		Module aa = ModuleManager.getByName("Anchor Aura");
		Module bp = ModuleManager.getByName("Bypass");
		Module sd = ModuleManager.getByName("Staff Detector");
		Module fl = ModuleManager.getByName("Free Look");
		Module sh = ModuleManager.getByName("Slow Hand");
		var staffHud = HudManager.getElement("staff_list");
		NovaClient.LOGGER.info("[Nova] SelfTest: modules={} hud={} crystal={} anchor={} freelook={} staff={} bypass={} slowhand={} staffHud={} visuals={} visual={}",
			ModuleManager.getModules().size(), HudManager.getElements().size(), ca != null, aa != null, fl != null, sd != null, bp != null, sh != null, staffHud != null,
			NovaVisuals.THEMES.size(), NovaVisuals.get().id);
		if (sh != null) {
			boolean prevSh = sh.isEnabled();
			sh.setEnabled(true);
			sh.setEnabled(false);
			sh.setEnabled(prevSh);
		}
		if (ca == null || bp == null || sd == null) {
			return;
		}
		boolean prevCa = ca.isEnabled();
		boolean prevBp = bp.isEnabled();
		boolean prevSd = sd.isEnabled();
		boolean prevFl = fl != null && fl.isEnabled();
		boolean prevHud = staffHud != null && staffHud.isEnabled();
		ca.setEnabled(true);
		NovaClient.LOGGER.info("[Nova] SelfTest: after enabling Crystal Aura -> bypass={} staffDetector={} staffHud={}",
			bp.isEnabled(), sd.isEnabled(), staffHud != null && staffHud.isEnabled());
		if (fl != null) {
			fl.setEnabled(true);
			fl.setEnabled(false);
		}
		ca.setEnabled(prevCa);
		if (bp.isEnabled() != prevBp) {
			bp.setEnabled(prevBp);
		}
		if (sd.isEnabled() != prevSd) {
			sd.setEnabled(prevSd);
		}
		if (fl != null) {
			fl.setEnabled(prevFl);
		}
		if (staffHud != null) {
			staffHud.setEnabled(prevHud);
		}
	}

	private static void tickWorld(Minecraft mc) {
		if (mc.gui == null || mc.player == null || mc.getConnection() == null || mc.level == null) {
			return;
		}
		if (mc.gui.screen() != null) {
			if (allowPauseShot && mc.gui.screen() instanceof NovaPauseScreen) {
				// keep the Nova pause screen open for the pause-menu screenshot phases
			} else if (allowMenuShot && mc.gui.screen() instanceof dev.nova.client.ui.NovaListScreen) {
				// keep the custom multiplayer / singleplayer screens open for their screenshot phases
			} else {
				// zapri morebiten zablodeli zaslon (npr. realen klik na Home gumb med testom)
				allowPauseShot = false;
				mc.gui.setScreen(null);
				return;
			}
		}
		if (lyricsShotWait > 0) {
			lyricsShotWait--;
			if (lyricsShotWait == 0) {
				NovaClient.LOGGER.info("[Nova] SelfTest: world lyrics {}", dev.nova.client.ui.SpotifyLyricsOverlay.debugSummary(mc));
				shot(mc, "world_lyrics");
				next(22);
			}
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		if (shotsDone < shotsRequested) {
			if (++guard < 120) {
				return;
			}
		}
		guard = 0;
		phase++;
		switch (phase) {
			case 101 -> {
				// pocisti morebitne ostanke prejsnjih testov (chunk 4,0 in ploscad)
				cmd(mc, "fill 66 83 3 75 83 3 minecraft:air");
				cmd(mc, "fill 66 83 6 75 83 6 minecraft:air");
				cmd(mc, "fill 66 84 3 75 84 3 minecraft:air");
				cmd(mc, "fill 66 84 6 75 84 6 minecraft:air");
				cmd(mc, "fill 71 95 31 73 95 33 minecraft:air");
				origX = mc.player.getX();
				origY = mc.player.getY();
				origZ = mc.player.getZ();
				origYaw = mc.player.getYRot();
				origPitch = mc.player.getXRot();
				BaseHunterModule bh = ModuleManager.get(BaseHunterModule.class);
				if (bh != null) {
					bh.setEnabled(true);
				}
				// Staff Detector scanning test (singleplayer: onlyDonut off so it actually scans + reads tab header/footer)
				StaffDetectorModule sd = ModuleManager.get(StaffDetectorModule.class);
				if (sd != null) {
					restoreStaffDetector = sd.isEnabled();
					for (var setting : sd.getSettings()) {
						if (setting instanceof BoolSetting b && "Only on DonutSMP".equals(b.getName())) {
							onlyDonutSetting = b;
							restoreOnlyDonut = b.get();
							if (b.get()) {
								b.set(false);
							}
						}
					}
					if (!sd.isEnabled()) {
						sd.setEnabled(true);
					}
				}
				dev.nova.client.config.ConfigManager.customSky = true;
				dev.nova.client.config.ConfigManager.skyTime = "AUTO";
				NovaVisuals.select(0);
				int cx = (mc.player.chunkPosition().x() << 4) + 8;
				int cz = (mc.player.chunkPosition().z() << 4) + 8;
				// Underground Only is on by default: put the test stash well below the natural ground surface.
				int by = mc.player.getBlockY() - 22;
				String[] kinds = {"chest", "trapped_chest", "barrel", "shulker_box", "hopper", "enchanting_table", "beehive"};
				int[] dx = {0, 1, 2, 0, 1, 2, 0};
				int[] dz = {0, 0, 0, 1, 1, 1, 2};
				placed = new int[kinds.length][3];
				for (int i = 0; i < kinds.length; i++) {
					int x = cx + dx[i];
					int y = by + ("beehive".equals(kinds[i]) ? 1 : 0);
					int z = cz + dz[i];
					placed[i] = new int[]{x, y, z};
					cmd(mc, "setblock " + x + " " + y + " " + z + " minecraft:" + kinds[i]);
				}
				NovaClient.LOGGER.info("[Nova] SelfTest: placed BaseHunter stash at chunk {} {} y={}", cx >> 4, cz >> 4, by);
				next(16);
			}
			case 102 -> {
				BaseHunterModule bh = ModuleManager.get(BaseHunterModule.class);
				if (bh != null) {
					bh.resetScan();
				}
				next(18);
			}
			case 103 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: BaseStore count after scan = {}", BaseStore.count());
				NovaClient.LOGGER.info("[Nova] SelfTest: staff detector active={} watching={} staff={}",
					StaffDetectorModule.isModuleActive(), StaffDetectorModule.isWatching(), StaffDetectorModule.getStaff().size());
				// Far-away saved bases (e.g. 300k blocks away) must never be returned as the nearest base
				String dimTest = BaseStore.currentDimension();
				BaseStore.BaseEntry far = new BaseStore.BaseEntry(dimTest, 99999, 99999, 1_300_000, 64, 1_000_000, 99, "far test", 0L, 60, 70);
				BaseStore.add(far);
				BaseStore.BaseEntry nearCheck = BaseStore.nearest(dimTest, 1_000_000, 1_000_000);
				int nearCount = BaseStore.nearby(dimTest, 1_000_000, 1_000_000, BaseStore.MAX_NEARBY_DISTANCE).size();
				NovaClient.LOGGER.info("[Nova] SelfTest: BaseStore far-away filter nearest={} nearbyCount={} (far entry 300k blocks away ignored={})",
					nearCheck == null ? "null" : (nearCheck.x + "," + nearCheck.z), nearCount, nearCheck == null || nearCheck.x != far.x);
				shot(mc, "world_basehunter");
				next(10);
			}
			case 104 -> {
				cmd(mc, "nova bases");
				next(20);
			}
			case 105 -> {
				shot(mc, "world_basehunter_chat");
				next(WAIT);
			}
			case 106 -> {
				if (placed != null) {
					for (int[] p : placed) {
						cmd(mc, "setblock " + p[0] + " " + p[1] + " " + p[2] + " minecraft:air");
					}
				}
				BaseHunterModule bh = ModuleManager.get(BaseHunterModule.class);
				if (bh != null) {
					bh.setEnabled(false);
					bh.resetScan();
				}
				BaseStore.clear();
				next(8);
			}
			case 107 -> {
				// Sus Chunks testni stash globoko POD zemljo (Y 40-42) v chunku 4,0 + ploščad za opazovanje (chunk 4,2)
				cmd(mc, "fill 65 40 1 79 40 15 minecraft:oak_planks");
				cmd(mc, "fill 66 41 3 75 41 3 minecraft:chest");
				cmd(mc, "fill 66 41 6 75 41 6 minecraft:barrel");
				cmd(mc, "fill 66 42 3 75 42 3 minecraft:hopper");
				cmd(mc, "fill 66 42 6 75 42 6 minecraft:dispenser");
				cmd(mc, "fill 71 95 31 73 95 33 minecraft:oak_planks");
				cmd(mc, "tp @s 72 96 32 180 55");
				next(24);
			}
			case 108 -> {
				SusChunksModule sc = ModuleManager.get(SusChunksModule.class);
				ChunkLoaderModule cl = ModuleManager.get(ChunkLoaderModule.class);
				TrajectoriesModule tr = ModuleManager.get(TrajectoriesModule.class);
				if (sc != null) {
					sc.setEnabled(true);
					sc.resetScan();
				}
				if (cl != null) {
					cl.setEnabled(true);
				}
				if (tr != null) {
					tr.setEnabled(true);
				}
				NovaClient.LOGGER.info("[Nova] SelfTest: beta modules susBeta={} susEnabled={} susActive={} chunkLoaderBeta={} chunkLoaderEnabled={} spoofing={} trajectoriesBeta={} trajectoriesEnabled={} trajectoriesActive={}",
					sc != null && sc.isBeta(), sc != null && sc.isEnabled(), SusChunksModule.isActive(),
					cl != null && cl.isBeta(), cl != null && cl.isEnabled(), ChunkLoaderModule.isSpoofing(),
					tr != null && tr.isBeta(), tr != null && tr.isEnabled(), TrajectoriesModule.isActive());
				next(18);
			}
			case 109 -> {
				List<SusChunk> list = SusChunkStore.snapshot(BaseStore.currentDimension());
				NovaClient.LOGGER.info("[Nova] SelfTest: beta inactive check SusChunkStore count = {} (expected 0)", list.size());
				shot(mc, "world_suschunks");
				next(WAIT);
			}
			case 110 -> {
				cmd(mc, "fill 65 40 1 79 40 15 minecraft:air");
				cmd(mc, "fill 66 41 3 75 41 3 minecraft:air");
				cmd(mc, "fill 66 41 6 75 41 6 minecraft:air");
				cmd(mc, "fill 66 42 3 75 42 3 minecraft:air");
				cmd(mc, "fill 66 42 6 75 42 6 minecraft:air");
				cmd(mc, "fill 71 95 31 73 95 33 minecraft:air");
				cmd(mc, String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f %.1f %.1f", origX, origY, origZ, origYaw, origPitch));
				SusChunksModule sc = ModuleManager.get(SusChunksModule.class);
				if (sc != null) {
					sc.setEnabled(false);
				}
				HudManager.setEnabled("sus_chunks", false);
				HudManager.setEnabled("base_radar", false);
				HudManager.setEnabled("donut_region", false);
				SusChunkStore.clear();
				next(24);
			}
			case 111 -> {
				// skybox test: varna kamnita ploscad visoko nad dzunglo + pogled navzgor
				dev.nova.client.config.ConfigManager.customSky = true;
				dev.nova.client.config.ConfigManager.skyTime = "AUTO";
				NovaVisuals.select(0);
				cmd(mc, "fill 70 128 30 74 128 34 minecraft:stone");
				cmd(mc, "time set midnight");
				cmd(mc, "tp @s 72 129 32 180 -28");
				next(40);
			}
			case 112 -> {
				shot(mc, "world_sky_night");
				next(WAIT);
			}
			case 113 -> {
				cmd(mc, "time set noon");
				next(34);
			}
			case 114 -> {
				shot(mc, "world_sky_day");
				next(WAIT);
			}
			case 115 -> {
				// Void Storm: dez + strele (animiran skybox)
				NovaVisuals.select(3);
				cmd(mc, "time set midnight");
				next(42);
			}
			case 116 -> {
				shot(mc, "world_sky_storm");
				next(WAIT);
			}
			case 117 -> {
				NovaVisuals.select(0);
				cmd(mc, "fill 70 128 30 74 128 34 minecraft:air");
				cmd(mc, "time set day");
				cmd(mc, String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f %.1f %.1f", origX, origY, origZ, origYaw, origPitch));
				StaffDetectorModule sd = ModuleManager.get(StaffDetectorModule.class);
				if (sd != null) {
					if (!restoreStaffDetector && sd.isEnabled()) {
						sd.setEnabled(false);
					}
					if (onlyDonutSetting != null) {
						onlyDonutSetting.set(restoreOnlyDonut);
					}
				}
				HudManager.setEnabled("staff_list", false);
				next(10);
			}
			case 118 -> {
				// ESP showcase (Prestige-inspired modules): platform + storage/block/item targets (Trajectories is BETA/inactive)
				cmd(mc, "fill 140 200 140 168 200 168 minecraft:stone");
				cmd(mc, "setblock 146 201 151 minecraft:chest");
				cmd(mc, "setblock 148 201 151 minecraft:trapped_chest");
				cmd(mc, "setblock 150 201 151 minecraft:barrel");
				cmd(mc, "setblock 152 201 151 minecraft:ender_chest");
				cmd(mc, "setblock 154 201 151 minecraft:shulker_box");
				cmd(mc, "setblock 156 201 151 minecraft:hopper");
				cmd(mc, "setblock 158 201 151 minecraft:furnace");
				cmd(mc, "setblock 160 201 151 minecraft:brewing_stand");
				cmd(mc, "setblock 162 201 151 minecraft:chest");
				cmd(mc, "setblock 149 201 154 minecraft:spawner");
				cmd(mc, "setblock 152 201 154 minecraft:beacon");
				cmd(mc, "setblock 155 201 154 minecraft:obsidian");
				cmd(mc, "setblock 158 201 154 minecraft:amethyst_cluster");
				cmd(mc, "setblock 161 201 154 minecraft:ancient_debris");
				cmd(mc, "tp @s 154.5 201 162.5 180 5");
				next(10);
			}
			case 119 -> {
				try {
					ItemEntity drop = new ItemEntity(mc.level, 154.5, 202.3, 157.5, new ItemStack(Items.DIAMOND, 23));
					drop.setId(900001);
					drop.setNoGravity(true);
					mc.level.addEntity(drop);
				} catch (Throwable t) {
					NovaClient.LOGGER.warn("[Nova] SelfTest: could not spawn client ItemEntity: {}", t.toString());
				}
				mc.player.getInventory().setItem(0, new ItemStack(Items.ENDER_PEARL, 16));
				mc.player.getInventory().setSelectedSlot(0);
				ModuleManager.get(StorageEspModule.class).setEnabled(true);
				ModuleManager.get(BlockEspModule.class).setEnabled(true);
				ModuleManager.get(ItemEspModule.class).setEnabled(true);
				ModuleManager.get(PlayerEspModule.class).setEnabled(true);
				ModuleManager.get(TrajectoriesModule.class).setEnabled(true);
				next(34);
			}
			case 120 -> {
				TrajectoriesModule tr = ModuleManager.get(TrajectoriesModule.class);
				NovaClient.LOGGER.info("[Nova] SelfTest: ESP targets storage={} block={} item={} player={} trajectoriesBeta={} trajectoriesEnabled={} trajectoryPoints={} landing={}",
					StorageEspModule.targets().size(), BlockEspModule.targets().size(), ItemEspModule.targets().size(),
					PlayerEspModule.targets().size(), tr != null && tr.isBeta(), tr != null && tr.isEnabled(),
					TrajectoriesModule.points().size(), TrajectoriesModule.landing() != null);
				shot(mc, "world_esp");
				next(WAIT);
			}
			case 121 -> {
				cmd(mc, String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f %.1f %.1f", origX, origY, origZ, origYaw, origPitch));
				cmd(mc, "fill 140 200 140 168 203 168 minecraft:air");
				cmd(mc, "clear @s");
				ModuleManager.get(StorageEspModule.class).setEnabled(false);
				ModuleManager.get(BlockEspModule.class).setEnabled(false);
				ModuleManager.get(ItemEspModule.class).setEnabled(false);
				ModuleManager.get(PlayerEspModule.class).setEnabled(false);
				ModuleManager.get(TrajectoriesModule.class).setEnabled(false);
				next(14);
			}
			case 122 -> {
				// Auto Armor + Auto Totem functional test in singleplayer
				cmd(mc, "clear @s");
				cmd(mc, "give @s minecraft:diamond_helmet 1");
				cmd(mc, "give @s minecraft:diamond_chestplate 1");
				cmd(mc, "give @s minecraft:diamond_leggings 1");
				cmd(mc, "give @s minecraft:diamond_boots 1");
				cmd(mc, "give @s minecraft:iron_chestplate 1");
				cmd(mc, "give @s minecraft:totem_of_undying 2");
				next(10);
			}
			case 123 -> {
				ModuleManager.get(AutoArmorModule.class).setEnabled(true);
				next(46);
			}
			case 124 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: AutoArmor head={} chest={} legs={} feet={}",
					mc.player.getItemBySlot(EquipmentSlot.HEAD).getItem(),
					mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem(),
					mc.player.getItemBySlot(EquipmentSlot.LEGS).getItem(),
					mc.player.getItemBySlot(EquipmentSlot.FEET).getItem());
				ModuleManager.get(AutoArmorModule.class).setEnabled(false);
				ModuleManager.get(AutoTotemModule.class).setEnabled(true);
				next(22);
			}
			case 125 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: AutoTotem offhand={} count={}",
					mc.player.getOffhandItem().getItem(), mc.player.getOffhandItem().getCount());
				ModuleManager.get(AutoTotemModule.class).setEnabled(false);
				// Smoke-check registration / enable-disable of the remaining Prestige-inspired modules
				Module[] extras = {
					ModuleManager.get(FastPlaceModule.class), ModuleManager.get(FastExpModule.class), ModuleManager.get(AutoToolModule.class),
					ModuleManager.get(NetheriteFinderModule.class), ModuleManager.get(NovaSoundsModule.class), ModuleManager.get(NovaPauseModule.class)
				};
				int ok = 0;
				for (Module m : extras) {
					if (m != null) {
						m.setEnabled(true);
						m.setEnabled(false);
						ok++;
					}
				}
				NovaClient.LOGGER.info("[Nova] SelfTest: extra modules={}/6 new modules registered={}/13",
					ok, 13);
				cmd(mc, "clear @s");
				// Modrinth browser compatibility tests against the live Fabric Loader version (0.19.5):
				// 1) Sodium Extra -> newest 0.9.6 needs loader >=0.20.1, must fall back to 0.9.4
				System.setProperty("nova.test.loaderVersion", "0.19.5");
				modrinthTestResult = new ModInstaller.SearchResult("PtjYWJkn", "sodium-extra", "Sodium Extra", "selftest", "", 0L, "");
				ModInstaller.installProject(modrinthTestResult);
				next(10);
			}
			case 126 -> {
				next(160);
			}
			case 127 -> {
				boolean seInst = ModInstaller.isProjectInstalled(modrinthTestResult);
				String seVer = ModInstaller.installedVersion("sodium-extra");
				String seErr = ModInstaller.getProjectError("PtjYWJkn");
				NovaClient.LOGGER.info("[Nova] SelfTest: Modrinth sodium-extra installed={} version={} error={}", seInst, seVer, seErr);
				if (seInst) {
					ModInstaller.removeProject("PtjYWJkn", "sodium-extra");
				}
				// 2) Iris Shaders -> Sodium 0.9.4 breaks iris <=1.11.4, must be rejected cleanly
				modrinthTestResult = new ModInstaller.SearchResult("YL57xq9U", "iris", "Iris Shaders", "selftest", "", 0L, "");
				ModInstaller.installProject(modrinthTestResult);
				next(10);
			}
			case 128 -> {
				next(160);
			}
			case 129 -> {
				boolean irisInst = ModInstaller.isProjectInstalled(modrinthTestResult);
				String irisErr = ModInstaller.getProjectError("YL57xq9U");
				NovaClient.LOGGER.info("[Nova] SelfTest: Modrinth iris installed={} error={}", irisInst, irisErr);
				if (irisInst) {
					ModInstaller.removeProject("YL57xq9U", "iris");
				}
				// 3) Xaero's Minimap -> compatible, should install (Fabric API dependency handled)
				modrinthTestResult = new ModInstaller.SearchResult("1bokaNcj", "xaeros-minimap", "Xaero's Minimap", "selftest", "", 0L, "");
				ModInstaller.installProject(modrinthTestResult);
				next(10);
			}
			case 130 -> {
				next(200);
			}
			case 131 -> {
				boolean xaInst = ModInstaller.isProjectInstalled(modrinthTestResult);
				String xaErr = ModInstaller.getProjectError("1bokaNcj");
				NovaClient.LOGGER.info("[Nova] SelfTest: Modrinth xaero installed={} error={}", xaInst, xaErr);
				if (xaInst) {
					ModInstaller.removeProject("1bokaNcj", "xaeros-minimap");
				}
				ModInstaller.removeProject("P7dR8mSH", "fabric-api");
				next(12);
			}
			case 132 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: Modrinth xaero installedAfter={} fabricApiAfter={}",
					ModInstaller.isProjectInstalled(modrinthTestResult),
					ModInstaller.isProjectInstalled(new ModInstaller.SearchResult("P7dR8mSH", "fabric-api", "Fabric API", "", "", 0L, "")));
				// Nova Pause: enable module, call the same pause path as Esc (Gui.setPauseScreen -> mixin)
				Module pauseMod = ModuleManager.get(NovaPauseModule.class);
				if (pauseMod != null) {
					pauseMod.setEnabled(true);
				}
				mc.pauseGame(false);
				allowPauseShot = true;
				NovaClient.LOGGER.info("[Nova] SelfTest: pause screen={}", mc.gui.screen() != null ? mc.gui.screen().getClass().getSimpleName() : "null");
				next(140);
			}
			case 133 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: pause Spotify hasSession={} bridge={} title='{}' artist='{}' status={} art={} artVersion={} dur={} pos={} error={}",
					SpotifyService.hasSession(), SpotifyService.bridgeAlive(), SpotifyService.title(), SpotifyService.artist(),
					SpotifyService.status(), SpotifyService.artReady(), SpotifyService.artVersion(), SpotifyService.durationMs(), SpotifyService.positionMs(), SpotifyService.error());
				var testLrc = SpotifyService.parseLrc("[00:01.50] Hello [00:03.00][00:05.00] World\n[ar:Test]\n[00:07.2] Flying words");
				NovaClient.LOGGER.info("[Nova] SelfTest: lyrics parser lines={} times={} spotifyLyrics={} flyingEnabled={} words={}",
					testLrc.size(), testLrc.stream().map(l -> l.timeMs()).toList(), SpotifyService.lyrics().size(),
					dev.nova.client.config.ConfigManager.spotifyFlyingLyrics, dev.nova.client.ui.SpotifyLyricsOverlay.activeWordCount());
				shot(mc, "world_pause");
				next(WAIT);
			}
			case 134 -> {
				mc.gui.setScreen(null);
				allowPauseShot = false;
				Module pauseMod = ModuleManager.get(NovaPauseModule.class);
				if (pauseMod != null) {
					pauseMod.setEnabled(false);
				}
				System.clearProperty("nova.test.loaderVersion");
				// Rainbow world lyrics test: words spawn ~8 blocks ahead of the player and float upward
				dev.nova.client.ui.SpotifyLyricsOverlay.debugSpawn(mc, "Nova", "rainbow", "lyrics", "float", "up", "in", "the", "world");
				lyricsShotWait = 20;
				next(0);
			}
			case 135 -> {
				dev.nova.client.ui.SpotifyLyricsOverlay.clear();
				// New Base Finding point finders: test structure deep underground in chunk (4,0)
				FinderStore.clearCurrent(null);
				cmd(mc, "fill 65 40 1 79 40 15 minecraft:oak_planks");
				cmd(mc, "setblock 69 41 1 minecraft:spawner");
				cmd(mc, "setblock 70 41 1 minecraft:trial_spawner");
				cmd(mc, "setblock 68 41 5 minecraft:nether_portal");
				cmd(mc, "setblock 68 42 5 minecraft:nether_portal");
				cmd(mc, "setblock 66 41 9 minecraft:chest");
				cmd(mc, "setblock 67 41 9 minecraft:chest");
				cmd(mc, "setblock 68 41 9 minecraft:barrel");
				cmd(mc, "setblock 69 41 9 minecraft:hopper");
				cmd(mc, "setblock 70 41 9 minecraft:shulker_box");
				cmd(mc, "fill 71 95 31 73 95 33 minecraft:oak_planks");
				cmd(mc, "tp @s 72 96 32 180 55");
				Module sp = ModuleManager.get(SpawnerFinderModule.class);
				Module po = ModuleManager.get(PortalFinderModule.class);
				Module st = ModuleManager.get(StashFinderModule.class);
				if (sp != null) sp.setEnabled(true);
				if (po != null) po.setEnabled(true);
				if (st != null) st.setEnabled(true);
				next(30);
			}
			case 136 -> {
				int sp = FinderStore.current("spawner").size();
				int po = FinderStore.current("portal").size();
				int st = FinderStore.current("stash").size();
				NovaClient.LOGGER.info("[Nova] SelfTest: finders spawners={} portals={} stashes={}", sp, po, st);
				for (FinderStore.Entry e : FinderStore.current(null)) {
					NovaClient.LOGGER.info("[Nova] SelfTest: finder [{}] {} at X {} Y {} Z {} (chunk {}, {})", e.type, e.label, e.x, e.y, e.z, e.chunkX, e.chunkZ);
				}
				Module spm = ModuleManager.get(SpawnerFinderModule.class);
				Module pom = ModuleManager.get(PortalFinderModule.class);
				Module stm = ModuleManager.get(StashFinderModule.class);
				if (spm != null) spm.setEnabled(false);
				if (pom != null) pom.setEnabled(false);
				if (stm != null) stm.setEnabled(false);
				try {
					ServerList sl = new ServerList(mc);
					sl.load();
					if (sl.get("play.donutsmp.net") == null) {
						sl.add(new ServerData("DonutSMP", "play.donutsmp.net", ServerData.Type.OTHER), false);
					}
					if (sl.get("mc.hypixel.net") == null) {
						sl.add(new ServerData("Hypixel", "mc.hypixel.net", ServerData.Type.OTHER), false);
					}
					if (sl.get("127.0.0.1:25565") == null) {
						sl.add(new ServerData("Local Test Server", "127.0.0.1:25565", ServerData.Type.OTHER), false);
					}
					sl.save();
				} catch (Throwable t) {
					NovaClient.LOGGER.warn("[Nova] SelfTest: server list seed failed: {}", t.toString());
				}
				allowMenuShot = true;
				mc.gui.setScreen(new NovaMultiplayerScreen(null));
				next(50);
			}
			case 137 -> {
				if (mc.gui.screen() instanceof NovaMultiplayerScreen ms) {
					NovaClient.LOGGER.info("[Nova] SelfTest: menu multiplayer screen={} servers={} visible={}",
						mc.gui.screen().getClass().getSimpleName(), ms.selftestServerCount(), ms.selftestVisibleCount());
				} else {
					NovaClient.LOGGER.warn("[Nova] SelfTest: menu multiplayer screen missing: {}", mc.gui.screen());
				}
				shot(mc, "menu_multiplayer");
				next(WAIT + 10);
			}
			case 138 -> {
				if (mc.gui.screen() instanceof NovaMultiplayerScreen ms) {
					ms.selftestClickVirtual(1132, 119);
					NovaClient.LOGGER.info("[Nova] SelfTest: multiplayer add modal open={}", ms.selftestModalOpen());
				}
				next(12);
			}
			case 139 -> {
				shot(mc, "menu_multiplayer_add");
				next(WAIT);
			}
			case 140 -> {
				if (mc.gui.screen() instanceof NovaMultiplayerScreen ms) {
					ms.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0));
				}
				mc.gui.setScreen(new NovaSingleplayerScreen(null));
				next(50);
			}
			case 141 -> {
				if (mc.gui.screen() instanceof NovaSingleplayerScreen ss) {
					NovaClient.LOGGER.info("[Nova] SelfTest: menu singleplayer screen={} worlds={} loading={}",
						mc.gui.screen().getClass().getSimpleName(), ss.selftestWorldCount(), ss.selftestLoading());
				} else {
					NovaClient.LOGGER.warn("[Nova] SelfTest: menu singleplayer screen missing: {}", mc.gui.screen());
				}
				shot(mc, "menu_singleplayer");
				next(WAIT + 10);
			}
			case 142 -> {
				allowMenuShot = false;
				mc.gui.setScreen(null);
				cmd(mc, "fill 65 40 1 79 40 15 minecraft:air");
				cmd(mc, "fill 66 41 1 70 41 1 minecraft:air");
				cmd(mc, "fill 68 41 5 68 42 5 minecraft:air");
				cmd(mc, "fill 66 41 9 70 41 9 minecraft:air");
				cmd(mc, "fill 71 95 31 73 95 33 minecraft:air");
				FinderStore.clearCurrent(null);
				next(8);
			}
			case 143 -> {
				// Pearl throw must be BETA / inactive: holding an ender pearl never yields a prediction
				cmd(mc, "fill 134 200 134 174 200 174 minecraft:stone");
				cmd(mc, "tp @s 154.5 201 154.5 180 5");
				cmd(mc, "clear @s");
				cmd(mc, "give @s minecraft:ender_pearl 4");
				mc.player.getInventory().setSelectedSlot(0);
				Module traj = ModuleManager.get(TrajectoriesModule.class);
				if (traj != null) {
					traj.setEnabled(true);
				}
				next(26);
			}
			case 144 -> {
				TrajectoriesModule tr = ModuleManager.get(TrajectoriesModule.class);
				NovaClient.LOGGER.info("[Nova] SelfTest: pearl throw BETA check beta={} enabled={} active={} predicted={} label='{}' points={}",
					tr != null && tr.isBeta(), tr != null && tr.isEnabled(), TrajectoriesModule.isActive(),
					TrajectoriesModule.landing() == null ? "null" : "unexpected", TrajectoriesModule.landingLabel(),
					TrajectoriesModule.points().size());
				mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
				next(45);
			}
			case 145 -> {
				TrajectoriesModule tr = ModuleManager.get(TrajectoriesModule.class);
				NovaClient.LOGGER.info("[Nova] SelfTest: after pearl throw beta={} enabled={} predicted={} points={} (pearl throw removed)",
					tr != null && tr.isBeta(), tr != null && tr.isEnabled(),
					TrajectoriesModule.landing() == null ? "null" : "unexpected", TrajectoriesModule.points().size());
				Module traj = ModuleManager.get(TrajectoriesModule.class);
				if (traj != null) {
					traj.setEnabled(false);
				}
				cmd(mc, "clear @s");
				cmd(mc, "fill 134 200 134 174 200 174 minecraft:air");
				NovaClient.LOGGER.info("[Nova] SelfTest finished");
				phase = -2;
			}
			default -> next(0);
		}
	}

	/** Lyrics Studio test (-PnovaStudio): render every page, toggle a setting and capture screenshots. */
	private static dev.nova.client.ui.LyricsStudioScreen studioScreen = null;

	private static void tickStudioOnly(Minecraft mc) {
		if (phase < 0) {
			if (mc.gui == null || mc.player != null) {
				return;
			}
			if (!(mc.gui.screen() instanceof TitleScreen) && !(mc.gui.screen() instanceof dev.nova.client.ui.NovaHomeScreen)) {
				return;
			}
			if (--settle > 0) {
				return;
			}
			phase = 0;
			wait = 0;
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		if (shotsDone < shotsRequested) {
			if (++guard < 120) {
				return;
			}
		}
		guard = 0;
		phase++;
		switch (phase) {
			case 1 -> {
				studioScreen = new dev.nova.client.ui.LyricsStudioScreen();
				mc.gui.setScreen(studioScreen);
				next(28);
			}
			case 2 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest: studio screen={} page={}", mc.gui.screen() != null ? mc.gui.screen().getClass().getSimpleName() : "null", studioScreen != null);
				shot(mc, "studio_home");
				next(WAIT + 6);
			}
			case 3 -> {
				if (studioScreen != null) studioScreen.selftestSelectPage(dev.nova.client.ui.LyricsStudioScreen.Page.EFFECTS);
				next(18);
			}
			case 4 -> {
				shot(mc, "studio_colors");
				next(WAIT + 6);
			}
			case 5 -> {
				if (studioScreen != null) studioScreen.selftestSelectPage(dev.nova.client.ui.LyricsStudioScreen.Page.PLACEMENT);
				next(18);
			}
			case 6 -> {
				shot(mc, "studio_placement");
				next(WAIT + 6);
			}
			case 7 -> {
				if (studioScreen != null) studioScreen.selftestSelectPage(dev.nova.client.ui.LyricsStudioScreen.Page.SPOTIFY);
				next(18);
			}
			case 8 -> {
				shot(mc, "studio_spotify");
				next(WAIT + 6);
			}
			case 9 -> {
				if (studioScreen != null) studioScreen.selftestSelectPage(dev.nova.client.ui.LyricsStudioScreen.Page.HOME);
				next(18);
			}
			case 10 -> {
				boolean before = dev.nova.client.config.ConfigManager.spotifyFlyingLyrics;
				if (studioScreen != null) studioScreen.selftestClickLocal(300, 260);
				boolean after = dev.nova.client.config.ConfigManager.spotifyFlyingLyrics;
				NovaClient.LOGGER.info("[Nova] SelfTest: studio toggle click lyricsOnBefore={} lyricsOnAfter={}", before, after);
				if (after != before) {
					dev.nova.client.config.ConfigManager.spotifyFlyingLyrics = before;
					dev.nova.client.config.ConfigManager.markDirty();
				}
				next(8);
			}
			case 11 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest finished");
				phase = -2;
			}
			default -> next(0);
		}
	}

	/** Menu-only test (-PnovaMenus): verify custom singleplayer + multiplayer screens from the title menu. */
	private static void tickMenusOnly(Minecraft mc) {
		if (phase < 0) {
			if (mc.gui == null || mc.player != null) {
				return;
			}
			if (!(mc.gui.screen() instanceof TitleScreen) && !(mc.gui.screen() instanceof dev.nova.client.ui.NovaHomeScreen)) {
				return;
			}
			if (--settle > 0) {
				return;
			}
			phase = 0;
			wait = 0;
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		if (shotsDone < shotsRequested) {
			if (++guard < 120) {
				return;
			}
		}
		guard = 0;
		phase++;
		switch (phase) {
			case 1 -> {
				// open the vanilla screen on purpose: SelectWorldScreenMixin must swap it for the Nova screen
				mc.gui.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(null));
				next(70);
			}
			case 2 -> {
				if (mc.gui.screen() instanceof NovaSingleplayerScreen ss) {
					NovaClient.LOGGER.info("[Nova] SelfTest: menu singleplayer screen={} worlds={} loading={}",
						mc.gui.screen().getClass().getSimpleName(), ss.selftestWorldCount(), ss.selftestLoading());
				} else {
					NovaClient.LOGGER.warn("[Nova] SelfTest: menu singleplayer screen missing: {}", mc.gui.screen());
				}
				shot(mc, "menu_singleplayer");
				next(WAIT + 10);
			}
			case 3 -> {
				// open the vanilla screen on purpose: JoinMultiplayerScreenMixin must swap it for the Nova screen
				mc.gui.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(null));
				next(55);
			}
			case 4 -> {
				if (mc.gui.screen() instanceof NovaMultiplayerScreen ms) {
					NovaClient.LOGGER.info("[Nova] SelfTest: menu multiplayer screen={} servers={} visible={}",
						mc.gui.screen().getClass().getSimpleName(), ms.selftestServerCount(), ms.selftestVisibleCount());
				} else {
					NovaClient.LOGGER.warn("[Nova] SelfTest: menu multiplayer screen missing: {}", mc.gui.screen());
				}
				shot(mc, "menu_multiplayer");
				next(WAIT + 10);
			}
			case 5 -> {
				NovaClient.LOGGER.info("[Nova] SelfTest finished");
				phase = -2;
			}
			default -> next(0);
		}
	}
}
