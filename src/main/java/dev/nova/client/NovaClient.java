package dev.nova.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.nova.client.audio.NovaSounds;
import dev.nova.client.audio.SpotifyService;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudManager;
import dev.nova.client.mods.ModInstaller;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.player.StaffDetectorModule;
import dev.nova.client.ui.ClickGuiScreen;
import dev.nova.client.ui.HudEditorScreen;
import dev.nova.client.world.BaseStore;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class NovaClient implements ClientModInitializer {
	public static final String MOD_ID = "nova";
	public static final String NAME = "Nova";
	public static final String VERSION = "0.1.0-alpha";
	public static final Logger LOGGER = LoggerFactory.getLogger("Nova");

	private static volatile boolean ready = false;
	private static final boolean SELFTEST = Boolean.getBoolean("nova.selftest");
	private static final boolean MPTEST = Boolean.getBoolean("nova.mptest");
	private static KeyMapping clickGuiKey;
	private static KeyMapping hudEditorKey;
	private static KeyMapping lyricsStudioKey;

	public static boolean isReady() {
		return ready;
	}

	public static boolean isClickGuiKey(KeyEvent event) {
		return matchesKey(clickGuiKey, event);
	}

	public static boolean isHudEditorKey(KeyEvent event) {
		return matchesKey(hudEditorKey, event);
	}

	private static boolean matchesKey(KeyMapping mapping, KeyEvent event) {
		if (mapping == null || event == null) {
			return false;
		}
		try {
			return mapping.matches(event) || KeyMappingHelper.getBoundKeyOf(mapping).getValue() == event.key();
		} catch (Throwable t) {
			return false;
		}
	}

	@Override
	public void onInitializeClient() {
		dev.nova.client.config.UiChoices.load();
		ModuleManager.init();
		NovaSounds.init();
		HudManager.init();
		ConfigManager.init();
		SpotifyService.init();
		ModInstaller.init();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		clickGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nova.clickgui", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
		hudEditorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nova.hud_editor", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, category));
		lyricsStudioKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nova.lyrics_studio", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_ALT, category));

		ClientTickEvents.END_CLIENT_TICK.register(NovaClient::onEndTick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			ConfigManager.saveNow();
			SpotifyService.shutdown();
		});
		registerCommands();

		ready = true;
		LOGGER.info("[{}] v{} initialized — {} modules, {} HUD elements, {} curated perf mods",
			NAME, VERSION, ModuleManager.getModules().size(), HudManager.getElements().size(), ModInstaller.getCurated().size());
	}

	private static void onEndTick(Minecraft mc) {
		try {
			dev.nova.client.module.impl.donut.ChunkLoaderModule.tickAlways(mc);
			if (clickGuiKey != null) {
				while (clickGuiKey.consumeClick()) {
					if (mc.gui != null && (mc.gui.screen() == null || mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen)) {
						mc.gui.setScreen(new ClickGuiScreen());
					}
				}
			}
			if (hudEditorKey != null) {
				while (hudEditorKey.consumeClick()) {
					if (mc.gui != null && mc.gui.screen() == null) {
						mc.gui.setScreen(new HudEditorScreen());
					}
				}
			}
			if (lyricsStudioKey != null) {
				while (lyricsStudioKey.consumeClick()) {
					if (mc.gui != null && (mc.gui.screen() == null
						|| mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen
						|| mc.gui.screen() instanceof dev.nova.client.ui.NovaHomeScreen)) {
						mc.gui.setScreen(new dev.nova.client.ui.LyricsStudioScreen());
					}
				}
			}
			ConfigManager.tick();
			NovaSounds.tick(mc);
			SpotifyService.tickBackground();
			if (mc.gui != null && mc.gui.screen() == null) {
				ModuleManager.onTick(mc);
			}
			ModuleManager.handleKeybinds(mc);
			if (SELFTEST) {
				SelfTest.tick(mc);
			}
			if (MPTEST) {
				MpTest.tick(mc);
			}
		} catch (Throwable t) {
			LOGGER.error("[Nova] Tick error: {}", t.toString());
		}
	}

	private static void registerCommands() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
			ClientCommands.literal("nova")
				.executes(ctx -> {
					openScreen(ClickGuiScreen.Page.ALL);
					return 1;
				})
				.then(ClientCommands.literal("hud").executes(ctx -> {
					Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setScreen(new HudEditorScreen()));
					return 1;
				}))
				.then(ClientCommands.literal("mods").executes(ctx -> {
					openScreen(ClickGuiScreen.Page.MODS);
					return 1;
				}))
				.then(ClientCommands.literal("studio").executes(ctx -> {
					Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setScreen(new dev.nova.client.ui.LyricsStudioScreen()));
					return 1;
				}))
				.then(ClientCommands.literal("toggle")
					.then(ClientCommands.argument("module", StringArgumentType.greedyString())
						.executes(ctx -> {
							String name = StringArgumentType.getString(ctx, "module");
							Module module = ModuleManager.getByName(name);
							if (module == null) {
								ctx.getSource().sendError(Component.literal("Nova: unknown module \"" + name + "\""));
								return 0;
							}
							module.toggle();
							ctx.getSource().sendFeedback(Component.literal("Nova: " + module.getName() + " " + (module.isEnabled() ? "ON" : "OFF")));
							return 1;
						})))
				.then(ClientCommands.literal("list").executes(ctx -> {
					StringBuilder sb = new StringBuilder("Nova modules:");
					for (Module m : ModuleManager.getModules()) {
						sb.append(" ").append(m.getName());
						if (m.isBeta()) {
							sb.append("[BETA]");
						} else {
							sb.append(m.isEnabled() ? "[ON]" : "[off]");
						}
					}
					ctx.getSource().sendFeedback(Component.literal(sb.toString()));
					return 1;
				}))
				.then(ClientCommands.literal("finders")
					.executes(ctx -> {
						listFinders(ctx.getSource(), null);
						return 1;
					})
					.then(ClientCommands.literal("clear").executes(ctx -> {
						int removed = dev.nova.client.world.FinderStore.clearCurrent(null);
						ctx.getSource().sendFeedback(Component.literal("Nova: cleared " + removed + " saved finder marker(s) on this server."));
						return 1;
					}))
					.then(ClientCommands.literal("spawner")
						.executes(ctx -> {
							listFinders(ctx.getSource(), "spawner");
							return 1;
						})
						.then(ClientCommands.literal("clear").executes(ctx -> clearFinders(ctx.getSource(), "spawner"))))
					.then(ClientCommands.literal("portal")
						.executes(ctx -> {
							listFinders(ctx.getSource(), "portal");
							return 1;
						})
						.then(ClientCommands.literal("clear").executes(ctx -> clearFinders(ctx.getSource(), "portal"))))
					.then(ClientCommands.literal("stash")
						.executes(ctx -> {
							listFinders(ctx.getSource(), "stash");
							return 1;
						})
						.then(ClientCommands.literal("clear").executes(ctx -> clearFinders(ctx.getSource(), "stash")))))
				.then(ClientCommands.literal("bases")
					.executes(ctx -> {
						listBases(ctx.getSource());
						return 1;
					})
					.then(ClientCommands.literal("clear").executes(ctx -> {
						int removed = BaseStore.clear();
						Module bh = ModuleManager.getByName("BaseHunter");
						if (bh instanceof dev.nova.client.module.impl.donut.BaseHunterModule baseHunter) {
							baseHunter.resetScan();
						}
						ctx.getSource().sendFeedback(Component.literal("Nova: cleared " + removed + " flagged base(s)."));
						return 1;
					})))
				.then(ClientCommands.literal("sus")
					.executes(ctx -> {
						ctx.getSource().sendFeedback(Component.literal("Nova: Sus Chunks is in Beta and currently inactive. Use BaseHunter, Spawner Finder, Portal Finder or Stash Finder for base hunting."));
						return 1;
					})
					.then(ClientCommands.literal("clear").executes(ctx -> {
						int removed = dev.nova.client.world.SusChunkStore.clearCurrentServer();
						ctx.getSource().sendFeedback(Component.literal("Nova: cleared " + removed + " old Sus Chunks cache entr" + (removed == 1 ? "y" : "ies") + " on this server."));
						return 1;
					})))
				.then(ClientCommands.literal("donut").executes(ctx -> {
					Module mode = ModuleManager.getByName("DonutSMP Mode");
					if (mode == null) {
						ctx.getSource().sendError(Component.literal("Nova: DonutSMP Mode is unavailable."));
						return 0;
					}
					mode.toggle();
					ctx.getSource().sendFeedback(Component.literal("Nova: DonutSMP Mode " + (mode.isEnabled() ? "ON" : "OFF")));
					return 1;
				}))
				.then(ClientCommands.literal("staff").executes(ctx -> {
					if (!StaffDetectorModule.isModuleActive()) {
						ctx.getSource().sendFeedback(Component.literal("Nova: Staff Detector is off. Use /nova toggle Staff Detector."));
						return 1;
					}
					if (!StaffDetectorModule.isWatching()) {
						ctx.getSource().sendFeedback(Component.literal("Nova: Staff Detector is waiting for a DonutSMP server (onlyDonut is on)."));
						return 1;
					}
					java.util.List<String> staff = StaffDetectorModule.getStaff();
					if (staff.isEmpty()) {
						ctx.getSource().sendFeedback(Component.literal("Nova: no staff detected in the tab list right now."));
					} else {
						ctx.getSource().sendFeedback(Component.literal("Nova: staff online (" + staff.size() + "): " + String.join(", ", staff)));
					}
					return 1;
				}))
		));
	}

	private static void listBases(FabricClientCommandSource source) {
		var mc = Minecraft.getInstance();
		if (mc.player == null) {
			source.sendFeedback(Component.literal("Nova: join a world first."));
			return;
		}
		String dim = BaseStore.currentDimension();
		double px = mc.player.getX();
		double pz = mc.player.getZ();
		var nearby = BaseStore.nearby(dim, px, pz, BaseStore.MAX_NEARBY_DISTANCE);
		int hiddenFar = 0;
		for (var b : BaseStore.all()) {
			if (!b.dimension.equals(dim)) {
				continue;
			}
			if (BaseStore.distance(b, px, pz) > BaseStore.MAX_NEARBY_DISTANCE) {
				hiddenFar++;
			}
		}
		if (nearby.isEmpty()) {
			if (hiddenFar > 0) {
				source.sendFeedback(Component.literal("Nova: no bases within " + (int) BaseStore.MAX_NEARBY_DISTANCE + "m in " + dim + " (" + hiddenFar + " far-away saved base(s) hidden; /nova bases clear removes them)."));
			} else {
				source.sendFeedback(Component.literal("Nova: no bases flagged within " + (int) BaseStore.MAX_NEARBY_DISTANCE + "m in " + dim + " yet. Enable BaseHunter and explore."));
			}
			return;
		}
		source.sendFeedback(Component.literal("Nova: " + nearby.size() + " flagged base(s) within " + (int) BaseStore.MAX_NEARBY_DISTANCE + "m in " + dim + " - nearest first:"));
		for (int i = 0; i < Math.min(8, nearby.size()); i++) {
			var b = nearby.get(i);
			double dx = b.x - px;
			double dz = b.z - pz;
			String line = " #" + (i + 1) + " X " + b.x + " Y " + b.y + " Z " + b.z + "  "
				+ BaseStore.formatDistance(Math.hypot(dx, dz)) + " " + BaseStore.compass(dx, dz)
				+ "  score " + b.score + (b.signals.isEmpty() ? "" : "  [" + b.signals + "]");
			source.sendFeedback(Component.literal(line));
		}
		if (nearby.size() > 8) {
			source.sendFeedback(Component.literal(" ... and " + (nearby.size() - 8) + " more nearby (saved in config/nova/bases.json)"));
		}
		if (hiddenFar > 0) {
			source.sendFeedback(Component.literal(" (" + hiddenFar + " far-away base(s) beyond " + (int) BaseStore.MAX_NEARBY_DISTANCE + "m are hidden; /nova bases clear removes them)"));
		}
	}

	private static int clearFinders(FabricClientCommandSource source, String type) {
		int removed = dev.nova.client.world.FinderStore.clearCurrent(type);
		source.sendFeedback(Component.literal("Nova: cleared " + removed + " saved " + type + " marker(s) on this server."));
		return 1;
	}

	private static void listFinders(FabricClientCommandSource source, String type) {
		var mc = Minecraft.getInstance();
		if (mc.player == null) {
			source.sendFeedback(Component.literal("Nova: join a world first."));
			return;
		}
		String label = type == null ? "finder" : type;
		var list = dev.nova.client.world.FinderStore.current(type);
		if (list.isEmpty()) {
			source.sendFeedback(Component.literal("Nova: no saved " + label + " markers on this server yet. Enable a finder module in Base Finding."));
			return;
		}
		double px = mc.player.getX();
		double pz = mc.player.getZ();
		list.sort(java.util.Comparator.comparingDouble(e -> Math.hypot(e.x - px, e.z - pz)));
		source.sendFeedback(Component.literal("Nova: " + list.size() + " saved " + label + " marker(s) on this server - nearest first:"));
		for (int i = 0; i < Math.min(10, list.size()); i++) {
			var e = list.get(i);
			double dx = e.x - px;
			double dz = e.z - pz;
			source.sendFeedback(Component.literal(" #" + (i + 1) + " [" + e.type + "] " + e.label + "  X " + e.x + " Y " + e.y + " Z " + e.z
				+ "  " + e.dimension + "  " + BaseStore.formatDistance(Math.hypot(dx, dz)) + " " + BaseStore.compass(dx, dz)));
		}
		if (list.size() > 10) {
			source.sendFeedback(Component.literal(" ... and " + (list.size() - 10) + " more (saved in config/nova/finders.json)"));
		}
	}

	private static void openScreen(ClickGuiScreen.Page page) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new ClickGuiScreen(page)));
	}
}
