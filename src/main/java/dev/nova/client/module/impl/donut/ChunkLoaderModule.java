package dev.nova.client.module.impl.donut;

import dev.nova.client.NovaClient;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.NotificationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Chunk Loader (DonutSMP anti-ESP bypass, experimental):
 *
 * DonutSMP's packet-level anti-ESP hides the blocks below the player (replaces them with
 * stone/deepslate/air) while the server thinks the player is above ground. Only after the
 * server-side Y drops below ~0 are the chunks around the player unmasked and the real
 * block data streamed to the client.
 *
 * The module rewrites outgoing movement packets to a descending spoofed Y while the client
 * stays where it really is, in short pulses (Gravity Fall, Hold, return, Pause). When the
 * fake Y reaches "Spoof Y" the server unmasks the chunks around our real X/Z and BaseHunter /
 * Sus Chunks re-scan them. "Keep Unmasked" then drops the anti-ESP re-mask chunk packets for
 * flagged chunks, so real blocks stay on the client even after returning to the surface.
 *
 * Setbacks: DonutSMP's anti-cheat (Vulcan) answers fake Y movement with position corrections.
 * Ignoring those teleports gets you KICKED with "Teleport ignored", so by default teleports
 * are passed through to vanilla; each setback aborts the current pulse, pauses spoofing for
 * ~2.5 s (so you can move normally) and retries. After several rejected pulses in a row the
 * spoof pauses itself to avoid a kick/ban — the legit route then still works: go below Y 0
 * yourself (cave / mine down) and Keep Unmasked keeps the chunks that get unmasked.
 *
 * "Cancel Teleports" is an opt-in experiment and only useful on servers without a teleport-
 * enforcement kick.
 */
public final class ChunkLoaderModule extends Module {
	/** Beta placeholder: the module is listed in the GUI with a BETA badge but all logic is disabled. */
	private static final boolean BETA_ENABLED = false;
	private static volatile boolean spoofing = false;
	private static volatile double spoofY = Double.NaN;

	private static final int MAX_FAILED_PULSES = 8;

	private final NumberSetting spoofTarget = add(new NumberSetting("Spoof Y",
		"Fake Y coordinate sent to the server. Below 0 DonutSMP's anti-ESP unmasks the chunks around you.",
		-51, -64, 0, 1, ""));
	private final NumberSetting step = add(new NumberSetting("Step",
		"Blocks per tick while returning to your real Y (and while descending when Gravity Fall is off). Keep <= 9.",
		8, 1, 9, 1, " b/t"));
	private final NumberSetting holdTicks = add(new NumberSetting("Hold Ticks",
		"How long to stay at the spoofed Y before climbing back. 0 = hold until the module is turned off.",
		80, 0, 300, 20, " t"));
	private final NumberSetting pauseTicks = add(new NumberSetting("Pause Ticks",
		"How long to wait at your real Y between two spoof pulses. 0 = start descending again immediately.",
		40, 0, 200, 20, " t"));
	private final BoolSetting cancelTeleports = add(new BoolSetting("Cancel Teleports",
		"EXPERIMENTAL: on a set-back, confirm + echo the teleport to the server (so it counts as accepted) but keep the client where it really is, then continue the spoof from the teleport's Y. Can still be kicked on DonutSMP.",
		false));
	private final BoolSetting gravityFall = add(new BoolSetting("Gravity Fall",
		"Descend with vanilla falling physics (accelerating up to ~3.92 b/t) instead of a constant 8 b/t so the fake fall looks natural.",
		true));
	private final NumberSetting fallBoost = add(new NumberSetting("Fall Boost",
		"Initial falling speed at the start of a gravity pulse (vanilla starts at 0). Higher = reaches Spoof Y faster before an anti-cheat set-back.",
		1.6, 0.0, 3.0, 0.1, " b/t"));
	private final BoolSetting onlyDonut = add(new BoolSetting("Only on DonutSMP",
		"Only spoof Y while connected to a server with 'donutsmp' in its address.", true));
	private final BoolSetting autoRescan = add(new BoolSetting("Trigger Rescan",
		"Force BaseHunter / Sus Chunks to re-scan the chunks around you when the fake Y is reached.", true));
	private final BoolSetting keepUnmasked = add(new BoolSetting("Keep Unmasked",
		"Once a chunk is flagged as a base, ignore the anti-ESP re-mask chunk packets so the real blocks stay on your client.", true));
	private final BoolSetting abortOnDamage = add(new BoolSetting("Abort on Damage",
		"If you take damage while spoofing (e.g. suffocating inside blocks at the fake Y), climb back immediately.", true));
	private final BoolSetting feedback = add(new BoolSetting("Chat Feedback",
		"Show status changes in chat + toast.", true));

	private volatile boolean setbackPending = false;
	private volatile boolean teleportResyncPending = false;
	private volatile double teleportResyncY = Double.NaN;
	private boolean boostPending = false;
	private boolean leaving = false;
	private boolean reached = false;
	private boolean announcedReach = false;
	private boolean announcedStart = false;
	private boolean spoofBlocked = false;
	private int failedPulses = 0;
	private double lastRealY = Double.NaN;
	private float lastHealth = -1f;
	private double fallSpeed = 0.0;
	private int rescanStage = 0;
	private int rescanTimer = 0;
	private int holdTimer = 0;
	private int pauseTimer = 0;
	private int nextPause = -1;
	private long ignoredSetbacks = 0L;
	private long lastIgnoredLogMs = 0L;
	private long lastSetbackLogMs = 0L;
	private long lastTeleportLogMs = 0L;
	private volatile String cachedServer = "";

	public ChunkLoaderModule() {
		super("Chunk Loader",
			"Beta — currently inactive while the experimental anti-ESP chunk loader is reworked.",
			Category.BASEFINDING);
		markBeta();
	}

	public static boolean isSpoofing() {
		return BETA_ENABLED && spoofing;
	}

	public static double spoofY() {
		return spoofY;
	}

	/**
	 * Rewrites outgoing movement packets to carry the spoofed Y instead of the real one.
	 * Called from the LocalPlayer.sendPosition mixin.
	 */
	public static Packet<?> rewritePacket(Packet<?> packet) {
		if (!BETA_ENABLED || !spoofing || Double.isNaN(spoofY) || !(packet instanceof ServerboundMovePlayerPacket mp)) {
			return packet;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc == null ? null : mc.player;
		if (p == null || mc.getConnection() == null) {
			return packet;
		}
		double x = mp.hasPosition() ? mp.getX(p.getX()) : p.getX();
		double z = mp.hasPosition() ? mp.getZ(p.getZ()) : p.getZ();
		float yaw = mp.hasRotation() ? mp.getYRot(p.getYRot()) : p.getYRot();
		float pitch = mp.hasRotation() ? mp.getXRot(p.getXRot()) : p.getXRot();
		return new ServerboundMovePlayerPacket.PosRot(x, spoofY, z, yaw, pitch, mp.isOnGround(), mp.horizontalCollision());
	}

	/**
	 * Called from the ClientboundLevelChunkWithLightPacket mixin while the module is enabled:
	 * a chunk that already produced a real finding is protected from anti-ESP re-masking
	 * (the server's later chunk packets for that chunk are dropped, the real blocks stay).
	 */
	public static boolean shouldKeepUnmasked(int chunkX, int chunkZ) {
		if (!BETA_ENABLED) {
			return false;
		}
		try {
			ChunkLoaderModule self = ModuleManager.get(ChunkLoaderModule.class);
			if (self == null || !self.isEnabled() || !self.keepUnmasked.get()) {
				return false;
			}
			String dim = dev.nova.client.world.BaseStore.currentDimension();
			if (dev.nova.client.world.SusChunkStore.has(dim, chunkX, chunkZ)) {
				return true;
			}
			return dev.nova.client.world.BaseStore.contains(dim, chunkX, chunkZ);
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * Called from the ClientPacketListener.handleMovePlayer mixin (HEAD, cancellable).
	 *
	 * By default every server teleport is passed through to vanilla (ignoring it makes
	 * DonutSMP kick you with "Teleport ignored"); a set-back while spoofing just aborts the
	 * current pulse and starts a short cooldown so you can keep moving normally.
	 * Only with the opt-in "Cancel Teleports" setting are nearby corrections dropped
	 * (client keeps its position, server still gets the teleport confirmation).
	 *
	 * @return true when the teleport packet must be cancelled (ignored)
	 */
	public static boolean handleServerTeleport(ClientboundPlayerPositionPacket packet) {
		if (!BETA_ENABLED) {
			return false;
		}
		ChunkLoaderModule self = ModuleManager.get(ChunkLoaderModule.class);
		Minecraft mc = Minecraft.getInstance();
		if (self == null || mc == null || mc.player == null || packet == null) {
			return false;
		}
		try {
			if (self.cancelTeleports.get() && spoofing && self.isDonutOk(mc)) {
				PositionMoveRotation abs = PositionMoveRotation.calculateAbsolute(
					PositionMoveRotation.of(mc.player), packet.change(), packet.relatives());
				Vec3 t = abs.position();
				double dx = t.x - mc.player.getX();
				double dz = t.z - mc.player.getZ();
				if (dx * dx + dz * dz <= 64.0 * 64.0) {
					ClientPacketListener conn = mc.getConnection();
					if (conn != null) {
						// full vanilla-style confirmation: accept id + echo the teleported position, so the
						// server/anti-cheat sees the teleport as accepted...
						conn.send(new ServerboundAcceptTeleportationPacket(packet.id()));
						conn.send(new ServerboundMovePlayerPacket.PosRot(t.x, t.y, t.z, abs.yRot(), abs.xRot(), false, false));
					}
					// ...but the client keeps its real position and the spoof restarts from the teleport's Y
					// (keeps the movement chain valid from the server's point of view)
					self.teleportResyncY = t.y;
					self.teleportResyncPending = true;
					self.noteIgnoredSetback();
					return true;
				}
			}
			if (spoofing && !self.leaving) {
				self.setbackPending = true; // handled on the main thread in tickInternal
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	private void noteIgnoredSetback() {
		ignoredSetbacks++;
		long now = System.currentTimeMillis();
		if (now - lastIgnoredLogMs >= 5000L) {
			lastIgnoredLogMs = now;
			NovaClient.LOGGER.info("[Nova] Chunk Loader: cancelled teleport #{} (accepted + echoed, client stays in control)", ignoredSetbacks);
		}
	}

	/** Runs every client tick, even while the module is disabled (so the return to the real Y can finish). */
	public static void tickAlways(Minecraft mc) {
		if (!BETA_ENABLED) {
			return;
		}
		ChunkLoaderModule self = ModuleManager.get(ChunkLoaderModule.class);
		if (self != null) {
			self.tickInternal(mc);
		}
	}

	@Override
	public void onEnable() {
		spoofing = false;
		spoofY = Double.NaN;
		leaving = false;
		reached = false;
		announcedReach = false;
		announcedStart = false;
		spoofBlocked = false;
		failedPulses = 0;
		setbackPending = false;
		teleportResyncPending = false;
		boostPending = false;
		lastRealY = Double.NaN;
		lastHealth = -1f;
		fallSpeed = 0.0;
		rescanStage = 0;
		rescanTimer = 0;
		holdTimer = 0;
		pauseTimer = 0;
		nextPause = -1;
		ignoredSetbacks = 0L;
		lastIgnoredLogMs = 0L;
		lastSetbackLogMs = 0L;
		lastTeleportLogMs = 0L;
		cachedServer = "";
		spoofY = Double.NaN;
		spoofing = false;
	}

	@Override
	public void onDisable() {
		nextPause = -1;
		pauseTimer = 0;
		setbackPending = false;
		if (spoofing) {
			leaving = true; // climb back up smoothly before turning the spoof off
		} else {
			reached = false;
			rescanStage = 0;
			holdTimer = 0;
		}
	}

	private void resetState() {
		spoofing = false;
		spoofY = Double.NaN;
		leaving = false;
		reached = false;
		announcedReach = false;
		spoofBlocked = false;
		failedPulses = 0;
		announcedStart = false;
		setbackPending = false;
		teleportResyncPending = false;
		boostPending = false;
		lastRealY = Double.NaN;
		lastHealth = -1f;
		fallSpeed = 0.0;
		rescanStage = 0;
		rescanTimer = 0;
		holdTimer = 0;
	}

	private boolean isDonutOk(Minecraft mc) {
		if (!onlyDonut.get()) {
			return true;
		}
		try {
			ServerData sd = mc.getCurrentServer();
			if (sd != null && sd.ip != null && !sd.ip.isBlank()) {
				cachedServer = sd.ip.toLowerCase(Locale.ROOT);
			}
		} catch (Throwable ignored) {
		}
		return cachedServer.contains("donutsmp");
	}

	private void tickInternal(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.getConnection() == null) {
			resetState();
			return;
		}
		double realY = p.getY();
		boolean donut = isDonutOk(mc);

		// a cancelled teleport (Cancel Teleports): the client kept its real position; restart the spoof chain from
		// the teleport's Y so the server-side movement stays continuous from its own teleport target
		if (teleportResyncPending) {
			teleportResyncPending = false;
			if (spoofing && !leaving) {
				double ty = teleportResyncY;
				if (!Double.isNaN(ty)) {
					spoofY = ty;
				}
				reached = false;
				rescanStage = 0;
				holdTimer = 0;
				boostPending = true;
				long now = System.currentTimeMillis();
				if (now - lastSetbackLogMs >= 2500L) {
					lastSetbackLogMs = now;
					NovaClient.LOGGER.info("[Nova] Chunk Loader: teleport cancelled — spoof restarts from teleport Y {}",
						(int) Math.floor(ty));
				}
			}
		}

		// an anti-cheat set-back / server teleport arrived while spoofing (teleport passed through to vanilla):
		// abort this pulse and retry a fresh descent right away (auto-pause if it keeps failing)
		if (setbackPending) {
			setbackPending = false;
			if (spoofing) {
				boolean early = !reached;
				if (early && !leaving) {
					failedPulses++;
				} else if (reached) {
					failedPulses = 0;
				}
				spoofing = false;
				spoofY = Double.NaN;
				leaving = false;
				reached = false;
				rescanStage = 0;
				holdTimer = 0;
				fallSpeed = 0.0;
				lastHealth = p.getHealth();
				pauseTimer = 0;
				nextPause = -1;
				boolean stillOn = isEnabled() && donut;
				if (stillOn) {
					if (failedPulses >= MAX_FAILED_PULSES) {
						spoofBlocked = true;
						NovaClient.LOGGER.info("[Nova] Chunk Loader: anti-cheat rejected {} pulses in a row — spoof paused", failedPulses);
						if (feedback.get()) {
							chat(p, "§c§l[Chunk Loader]§r §cAnti-cheat keeps rejecting the fake Y (setback) — spoof paused to protect your account.");
							chat(p, "§7Legit route: pojdi pod Y 0 (jama / skopaj se) — Keep Unmasked ohrani odmaskirane chunke in scanner jih najde.");
							NotificationManager.toast("Chunk Loader", "Spoof paused — anti-cheat blocks fake Y (use legit deep scan)", NotificationManager.Type.WARN);
						}
					} else {
						pauseTimer = 0; // fresh descent starts on the next tick from the new real Y (with Fall Boost)
						long now = System.currentTimeMillis();
						if (now - lastSetbackLogMs >= 2500L) {
							lastSetbackLogMs = now;
							NovaClient.LOGGER.info("[Nova] Chunk Loader: anti-cheat setback #{} — pulse aborted, retrying with a fresh descent", failedPulses);
						}
					}
				}
			}
		}

		// big vertical jump = teleport that was passed through to vanilla
		if (!Double.isNaN(lastRealY) && Math.abs(realY - lastRealY) > 4.5) {
			if (spoofing && !leaving) {
				spoofY = realY;
				reached = false;
				rescanStage = 0;
				holdTimer = 0;
				boostPending = true;
			}
		}
		lastRealY = realY;

		if (isEnabled()) {
			if (!spoofing && !leaving && !spoofBlocked && donut && pauseTimer <= 0) {
				spoofing = true;
				spoofY = realY;
				reached = false;
				rescanStage = 0;
				holdTimer = 0;
				boostPending = false;
				fallSpeed = Math.max(0.0, fallBoost.get());
				lastHealth = p.getHealth();
				if (feedback.get() && !announcedStart) {
					announcedStart = true;
					chat(p, "§b§l[Chunk Loader]§r §fSpoofing Y §7→ §b" + fmt(target())
						+ "§7 — the server unmasks the chunks under you once we get there.");
				}
			}
		}

		if (!spoofing) {
			if (pauseTimer > 0) {
				pauseTimer--;
			}
			return;
		}

		int stepBlocks = Math.max(1, (int) Math.round(step.get()));
		double target = target();

		if (leaving || !donut || !isEnabled()) {
			// climb back to the real Y in accepted steps
			spoofY = Math.min(realY, spoofY + stepBlocks);
			fallSpeed = 0.0;
			if (spoofY >= realY - 0.001) {
				boolean stillOn = isEnabled() && donut && !spoofBlocked;
				spoofing = false;
				spoofY = Double.NaN;
				leaving = false;
				reached = false;
				rescanStage = 0;
				holdTimer = 0;
				if (stillOn) {
					pauseTimer = nextPause >= 0 ? nextPause : Math.max(0, (int) Math.round(pauseTicks.get()));
				} else {
					pauseTimer = 0;
				}
				nextPause = -1;
				if (feedback.get() && !stillOn && isEnabled()) {
					// user switched the module off (or a pulse finished and spoofing is now blocked)
					NovaClient.LOGGER.info("[Nova] Chunk Loader: spoof off — back at Y {}", (int) Math.floor(realY));
				}
			}
			return;
		}

		// safety: damage while the server thinks we are deep underground (suffocation, etc.)
		if (abortOnDamage.get() && lastHealth >= 0f && p.getHealth() < lastHealth - 0.01f) {
			lastHealth = p.getHealth();
			leaving = true;
			nextPause = 45;
			NovaClient.LOGGER.info("[Nova] Chunk Loader: damage detected while spoofing (health {}) — aborting", p.getHealth());
			if (feedback.get()) {
				chat(p, "§c§l[Chunk Loader]§r §cTook damage at fake Y — climbing back immediately.");
				NotificationManager.toast("Chunk Loader", "Took damage at fake Y — spoof aborted", NotificationManager.Type.WARN);
			}
			return;
		}
		lastHealth = p.getHealth();

		if (spoofY > target) {
			if (gravityFall.get()) {
				if (boostPending) {
					boostPending = false;
					fallSpeed = Math.max(fallSpeed, Math.max(0.0, fallBoost.get()));
				}
				// vanilla falling physics: v = (v + 0.08) * 0.98, terminal velocity ~3.92 blocks/tick
				fallSpeed = Math.min(3.92, (fallSpeed + 0.08) * 0.98);
				spoofY = Math.max(target, spoofY - fallSpeed);
			} else {
				spoofY = Math.max(target, spoofY - stepBlocks);
			}
		} else if (spoofY < target) {
			spoofY = Math.min(target, spoofY + stepBlocks);
			fallSpeed = 0.0;
		}

		if (!reached && Math.abs(spoofY - target) < 0.001) {
			reached = true;
			fallSpeed = 0.0;
			holdTimer = Math.max(0, (int) Math.round(holdTicks.get()));
			onReached(p, target);
		} else if (reached && holdTimer > 0 && --holdTimer <= 0) {
			leaving = true; // pulse finished — climb back up
		}

		if (rescanStage > 0) {
			if (--rescanTimer <= 0) {
				runRescan();
				rescanStage--;
				rescanTimer = 25;
			}
		}
	}

	private void onReached(LocalPlayer p, double target) {
		boolean first = !announcedReach;
		announcedReach = true;
		if (first) {
			NovaClient.LOGGER.info("[Nova] Chunk Loader: spoof Y reached ({}); rescan scheduled", (int) Math.floor(target));
			if (feedback.get()) {
				chat(p, "§b§l[Chunk Loader]§r §aY " + fmt(target) + " reached §7— chunks under you are being unmasked, re-scanning.");
				NotificationManager.toast("Chunk Loader", "Fake Y " + fmt(target) + " reached — re-scanning chunks under you", NotificationManager.Type.SUCCESS);
			}
		}
		if (autoRescan.get()) {
			rescanStage = 3;
			rescanTimer = 8;
		}
	}

	private void runRescan() {
		BaseHunterModule bh = ModuleManager.get(BaseHunterModule.class);
		if (bh != null && bh.isEnabled()) {
			bh.resetScan();
		}
		SusChunksModule sc = ModuleManager.get(SusChunksModule.class);
		if (sc != null && sc.isEnabled()) {
			sc.resetScan();
		}
	}

	private double target() {
		return Math.round(spoofTarget.get());
	}

	private static boolean isDonut(Minecraft mc) {
		try {
			ServerData sd = mc.getCurrentServer();
			return sd != null && sd.ip != null && sd.ip.toLowerCase(Locale.ROOT).contains("donutsmp");
		} catch (Throwable t) {
			return false;
		}
	}

	private static void chat(LocalPlayer p, String msg) {
		try {
			if (p != null) {
				p.sendSystemMessage(Component.literal(msg));
			}
		} catch (Throwable ignored) {
		}
	}

	private static String fmt(double v) {
		return String.valueOf((int) Math.floor(v));
	}
}
