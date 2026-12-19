package dev.nova.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Preizkus multiplayer povezave (vklopljen z -Dnova.mptest=true): poskusi se
 * povezati na DonutSMP in v log zapiše rezultat (v dev okolju z offline racunom
 * strežnik prijavo zavrne — "Invalid session").
 */
public final class MpTest {
	private static final String HOST = "play.donutsmp.net";
	private static int settle = 70;
	private static int ticks = 0;
	private static int phase = 0;
	private static boolean shot1 = false;
	private static boolean shot2 = false;
	private static int finishAt = -1;

	private MpTest() {
	}

	private static void grab(Minecraft mc, String name) {
		try {
			Screenshot.grab(mc.gameDirectory, "nova_" + name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
				component -> NovaClient.LOGGER.info("[Nova] MpTest screenshot: {}", component.getString()));
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] MpTest screenshot failed: {}", t.toString());
		}
	}

	public static void tick(Minecraft mc) {
		if (phase == 2 || mc.gui == null) {
			return;
		}
		if (phase == 0) {
			if (!(mc.gui.screen() instanceof TitleScreen)) {
				return;
			}
			if (--settle > 0) {
				return;
			}
			NovaClient.LOGGER.info("[Nova] MpTest: connecting to {}", HOST);
			try {
				ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(HOST),
					new ServerData("DonutSMP", HOST, ServerData.Type.OTHER), false, null);
			} catch (Throwable t) {
				NovaClient.LOGGER.warn("[Nova] MpTest: start failed: {}", t.toString());
				phase = 2;
				return;
			}
			phase = 1;
			ticks = 0;
			return;
		}
		ticks++;
		if (ticks == 15 && !shot1) {
			shot1 = true;
			grab(mc, "mp_connecting");
		}
		if (mc.player != null && mc.level != null) {
			NovaClient.LOGGER.info("[Nova] MpTest: JOINED server as {} (dimension {})", mc.player.getName().getString(),
				mc.level.dimension().identifier());
			grab(mc, "mp_joined");
			finishAt = ticks + 40;
			phase = 2;
			return;
		}
		Screen s = mc.gui.screen();
		if (!(s instanceof ConnectScreen) && ticks > 25) {
			if (!shot2) {
				shot2 = true;
				String title = s == null ? "null" : s.getTitle().getString();
				NovaClient.LOGGER.info("[Nova] MpTest: result screen={} title='{}'", s == null ? "null" : s.getClass().getSimpleName(), title);
				grab(mc, "mp_result");
				finishAt = ticks + 35;
			} else if (ticks >= finishAt) {
				NovaClient.LOGGER.info("[Nova] MpTest finished");
				phase = 2;
			}
			return;
		}
		if (ticks > 300) {
			NovaClient.LOGGER.info("[Nova] MpTest: timeout, screen={}", s == null ? "null" : s.getClass().getSimpleName());
			phase = 2;
		}
	}
}
