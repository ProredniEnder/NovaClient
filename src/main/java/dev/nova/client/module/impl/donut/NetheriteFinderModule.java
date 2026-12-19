package dev.nova.client.module.impl.donut;

import dev.nova.client.NovaClient;
import dev.nova.client.audio.NovaSounds;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.EspOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Netherite Finder (base hunt, Nether only): marks Nether chunk sections where ancient debris
 * could be hidden by the server's anti-XRay.
 *
 * <p>Server-side anti-XRay (Paper engine mode 1/2) replaces hidden ancient debris blocks with
 * netherrack before sending the chunk, but often leaves the original {@code ancient_debris}
 * block state inside the section's block palette. This module inspects the raw section data of
 * every incoming chunk packet and checks whether the palette contains ancient debris while the
 * packed block data uses it zero times — that section very likely hides ancient debris. Sections
 * where the palette entry is actually used are marked as confirmed (the real blocks are sent and
 * Block ESP can show them individually).</p>
 *
 * <p>Only chunk packets received while the module is enabled in the Nether are checked; enable
 * it, then move around / relog (or reload chunks) to capture chunks that are already loaded.</p>
 */
public final class NetheriteFinderModule extends Module {
	private static final int MAX_SECTIONS = 1024;
	private static final int HIDDEN_COLOR = 0xFFFFB454;
	private static final int CONFIRMED_COLOR = 0xFF6BE38A;
	private static final int BLOCK_VALUES = 4096;
	private static final int BIOME_VALUES = 64;
	private static final int TARGET_STATE = Block.getId(Blocks.ANCIENT_DEBRIS.defaultBlockState());

	/** One section whose palette mentions ancient debris. {@code usedCount == 0} means hidden (palette leak). */
	public record Found(int sectionY, int usedCount) {
	}

	private record Key(int chunkX, int chunkZ, int sectionY) {
	}

	private static final class Candidate {
		final int chunkX;
		final int chunkZ;
		final int sectionY;
		boolean confirmed;

		Candidate(int chunkX, int chunkZ, int sectionY, boolean confirmed) {
			this.chunkX = chunkX;
			this.chunkZ = chunkZ;
			this.sectionY = sectionY;
			this.confirmed = confirmed;
		}
	}

	private static volatile NetheriteFinderModule instance;
	private static volatile boolean active = false;
	private static volatile List<EspOverlay.Target> snapshot = List.of();

	private final NumberSetting range = add(new NumberSetting("Range", "Maximum distance of marked Nether chunk sections.", 256, 64, 1024, 32, "m"));
	private final NumberSetting maxRender = add(new NumberSetting("Max Render", "Maximum number of marked sections drawn at once (nearest first).", 64, 8, 256, 8, ""));
	private final BoolSetting labels = add(new BoolSetting("Labels", "Show 'Ancient Debris?' + chunk coordinates and Y range above each section.", true));
	private final BoolSetting tracers = add(new BoolSetting("Tracers", "Draw a line from the bottom of the screen to each marked section.", false));
	private final BoolSetting showHidden = add(new BoolSetting("Show Hidden", "Mark sections where ancient debris is hidden by anti-XRay (palette leak, 0 blocks used).", true));
	private final BoolSetting showConfirmed = add(new BoolSetting("Show Confirmed", "Mark sections where the server actually sent ancient debris blocks.", true));

	private final LinkedHashMap<Key, Candidate> candidates = new LinkedHashMap<>();
	private ResourceKey<Level> lastDimension = null;

	public NetheriteFinderModule() {
		super("Netherite Finder",
			"Marks Nether chunk sections where ancient debris may be hidden (anti-XRay palette leak). Works in the Nether only.",
			Category.BASEFINDING);
		instance = this;
	}

	public static boolean isActive() {
		return active && instance != null;
	}

	public static List<EspOverlay.Target> targets() {
		NetheriteFinderModule m = instance;
		return m != null && active ? snapshot : List.of();
	}

	public static int maxRender() {
		NetheriteFinderModule m = instance;
		return m == null ? 64 : (int) Math.round(m.maxRender.get());
	}

	public static boolean labels() {
		NetheriteFinderModule m = instance;
		return m != null && m.labels.get();
	}

	public static boolean tracers() {
		NetheriteFinderModule m = instance;
		return m != null && m.tracers.get();
	}

	public static double rangeBlocks() {
		NetheriteFinderModule m = instance;
		return m == null ? 256.0 : m.range.get();
	}

	@Override
	public void onEnable() {
		active = true;
		candidates.clear();
		lastDimension = null;
		snapshot = List.of();
	}

	@Override
	public void onDisable() {
		active = false;
		candidates.clear();
		snapshot = List.of();
	}

	/** True for the vanilla Nether and for custom Nether-type dimensions (e.g. DonutSMP's smp_nether). */
	public static boolean isNether(ClientLevel level) {
		if (level == null) {
			return false;
		}
		try {
			if (Level.NETHER.equals(level.dimension())) {
				return true;
			}
			return level.dimensionTypeRegistration().is(BuiltinDimensionTypes.NETHER);
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * Called from ClientPacketListenerChunkMixin at the HEAD of handleLevelChunkWithLight.
	 * The injection also runs on the network thread before vanilla re-queues the packet to the
	 * main thread, so it only proceeds on the client thread (where the packet handler runs for real).
	 */
	public static void onChunkPacket(ClientboundLevelChunkWithLightPacket packet) {
		NetheriteFinderModule m = instance;
		if (m == null || !active || packet == null) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || !mc.isSameThread()) {
				return;
			}
			ClientLevel level = mc.level;
			if (level == null || !isNether(level)) {
				return;
			}
			ClientboundLevelChunkPacketData data = packet.getChunkData();
			if (data == null) {
				return;
			}
			int sectionCount = level.getSectionsCount();
			int minSectionY = level.getMinSectionY();
			int chunkX = packet.getX();
			int chunkZ = packet.getZ();
			List<Found> found = scanPacket(data, sectionCount, minSectionY);
			if (found.isEmpty()) {
				return;
			}
			m.applyFound(mc, level.dimension(), chunkX, chunkZ, found);
		} catch (Throwable ignored) {
		}
	}

	private static List<Found> scanPacket(ClientboundLevelChunkPacketData data, int sectionCount, int minSectionY) {
		FriendlyByteBuf buf = null;
		try {
			buf = data.getReadBuffer();
			if (buf == null) {
				return List.of();
			}
			List<Found> out = scanSections(buf, sectionCount, minSectionY, TARGET_STATE);
			// The raw buffer must contain exactly the section list; otherwise the packet format is unknown.
			return buf.readableBytes() == 0 ? out : List.of();
		} catch (Throwable t) {
			return List.of();
		} finally {
			if (buf != null) {
				try {
					buf.release();
				} catch (Throwable ignored) {
				}
			}
		}
	}

	/**
	 * Parses the section list of a chunk packet: for every section it reads the block-state palette
	 * container and the biome palette container, and reports sections whose block palette contains
	 * {@code targetStateId}. {@code usedCount == 0} = palette leak (hidden), {@code > 0} = real blocks.
	 */
	public static List<Found> scanSections(FriendlyByteBuf buf, int sectionCount, int minSectionY, int targetStateId) {
		List<Found> out = new ArrayList<>();
		if (buf == null || sectionCount <= 0 || targetStateId < 0) {
			return out;
		}
		for (int i = 0; i < sectionCount; i++) {
			int nonEmptyBlocks = buf.readUnsignedShort();
			buf.readUnsignedShort(); // fluid count (LevelChunkSection writes nonEmptyBlockCount, fluidCount, states, biomes)
			int used = readBlockPalette(buf, BLOCK_VALUES, 8, 4, targetStateId, nonEmptyBlocks > 0);
			skipBiomePalette(buf, BIOME_VALUES, 3, 1);
			if (nonEmptyBlocks > 0 && used >= 0) {
				out.add(new Found(minSectionY + i, used));
			}
		}
		return out;
	}

	/**
	 * Reads (and consumes) one block-state palette container. Returns -1 when the palette does not
	 * contain the target (or the section is empty), 0 when the target is in the palette but unused,
	 * or the number of blocks actually using the target state.
	 */
	private static int readBlockPalette(FriendlyByteBuf buf, int valueCount, int maxIndirectBits, int minStorageBits,
										int target, boolean countValues) {
		int bits = buf.readUnsignedByte() & 0xFF;
		int storageBits;
		int[] palette = null;
		if (bits == 0) {
			storageBits = 0;
			palette = new int[]{buf.readVarInt()};
		} else if (bits <= maxIndirectBits) {
			storageBits = Math.max(minStorageBits, bits);
			int size = buf.readVarInt();
			if (size <= 0 || size > (1 << storageBits)) {
				throw new IllegalArgumentException("invalid block palette size " + size);
			}
			palette = new int[size];
			for (int i = 0; i < size; i++) {
				palette[i] = buf.readVarInt();
			}
		} else {
			storageBits = bits;
			if (storageBits > 30) {
				throw new IllegalArgumentException("block palette too wide: " + storageBits);
			}
		}
		int valuesPerLong = storageBits == 0 ? 0 : 64 / storageBits;
		if (storageBits > 0 && valuesPerLong == 0) {
			throw new IllegalArgumentException("invalid block storage width: " + storageBits);
		}
		int longCount = storageBits == 0 ? 0 : (valueCount + valuesPerLong - 1) / valuesPerLong;
		long byteCount = (long) longCount * 8L;
		if (byteCount > buf.readableBytes()) {
			throw new IndexOutOfBoundsException("truncated block palette data");
		}
		boolean hasTarget = palette != null && containsInt(palette, target);
		if (!countValues || (palette != null && !hasTarget)) {
			buf.skipBytes((int) byteCount);
			return -1;
		}
		int used = 0;
		if (storageBits == 0) {
			if (palette[0] == target) {
				used = valueCount;
			}
		} else {
			int start = buf.readerIndex();
			long mask = (1L << storageBits) - 1L;
			for (int i = 0; i < valueCount; i++) {
				int longIndex = i / valuesPerLong;
				int bitIndex = i - longIndex * valuesPerLong;
				int raw = (int) ((buf.getLong(start + longIndex * 8) >>> (bitIndex * storageBits)) & mask);
				int value;
				if (palette == null) {
					value = raw;
				} else {
					if (raw >= palette.length) {
						throw new IllegalArgumentException("block palette index out of bounds: " + raw);
					}
					value = palette[raw];
				}
				if (value == target) {
					used++;
				}
			}
		}
		buf.skipBytes((int) byteCount);
		if (palette == null && used == 0) {
			return -1; // direct palette without any target block = no candidate
		}
		return used;
	}

	/** Reads (and consumes) one biome palette container. */
	private static void skipBiomePalette(FriendlyByteBuf buf, int valueCount, int maxIndirectBits, int minStorageBits) {
		int bits = buf.readUnsignedByte() & 0xFF;
		int storageBits;
		if (bits == 0) {
			storageBits = 0;
			buf.readVarInt();
		} else if (bits <= maxIndirectBits) {
			storageBits = Math.max(minStorageBits, bits);
			int size = buf.readVarInt();
			if (size <= 0 || size > (1 << storageBits)) {
				throw new IllegalArgumentException("invalid biome palette size " + size);
			}
			for (int i = 0; i < size; i++) {
				buf.readVarInt();
			}
		} else {
			storageBits = bits;
			if (storageBits > 30) {
				throw new IllegalArgumentException("biome palette too wide: " + storageBits);
			}
		}
		int valuesPerLong = storageBits == 0 ? 0 : 64 / storageBits;
		if (storageBits > 0 && valuesPerLong == 0) {
			throw new IllegalArgumentException("invalid biome storage width: " + storageBits);
		}
		int longCount = storageBits == 0 ? 0 : (valueCount + valuesPerLong - 1) / valuesPerLong;
		long byteCount = (long) longCount * 8L;
		if (byteCount > buf.readableBytes()) {
			throw new IndexOutOfBoundsException("truncated biome palette data");
		}
		buf.skipBytes((int) byteCount);
	}

	private static boolean containsInt(int[] values, int target) {
		for (int value : values) {
			if (value == target) {
				return true;
			}
		}
		return false;
	}

	private void applyFound(Minecraft mc, ResourceKey<Level> dimension, int chunkX, int chunkZ, List<Found> found) {
		try {
			ClientLevel level = mc.level;
			if (level == null || !isNether(level) || !dimension.equals(level.dimension())) {
				return;
			}
			boolean wantHidden = showHidden.get();
			boolean wantConfirmed = showConfirmed.get();
			boolean changed = false;
			boolean addedNew = false;
			for (Found f : found) {
				boolean confirmed = f.usedCount() > 0;
				if (confirmed ? !wantConfirmed : !wantHidden) {
					continue;
				}
				Key key = new Key(chunkX, chunkZ, f.sectionY());
				Candidate existing = candidates.get(key);
				if (existing == null) {
					if (candidates.size() >= MAX_SECTIONS) {
						Iterator<Key> it = candidates.keySet().iterator();
						if (it.hasNext()) {
							it.next();
							it.remove();
						}
					}
					candidates.put(key, new Candidate(chunkX, chunkZ, f.sectionY(), confirmed));
					changed = true;
					addedNew = true;
					NovaClient.LOGGER.info("[Nova] Netherite Finder: {} debris section at chunk ({}, {}) sectionY={} (used={})",
						confirmed ? "confirmed" : "hidden", chunkX, chunkZ, f.sectionY(), f.usedCount());
				} else if (confirmed && !existing.confirmed) {
					existing.confirmed = true;
					changed = true;
				}
			}
			if (changed) {
				rebuild(mc);
			}
			if (addedNew) {
				NovaSounds.playFound();
			}
		} catch (Throwable ignored) {
		}
	}

	@Override
	public void onTick(Minecraft mc) {
		ClientLevel level = mc == null ? null : mc.level;
		if (level == null || !isNether(level)) {
			lastDimension = level == null ? null : level.dimension();
			if (!candidates.isEmpty()) {
				candidates.clear();
			}
			if (!snapshot.isEmpty()) {
				snapshot = List.of();
			}
			return;
		}
		ResourceKey<Level> dim = level.dimension();
		if (!dim.equals(lastDimension)) {
			lastDimension = dim;
			candidates.clear();
			snapshot = List.of();
			return;
		}
		// rebuild every tick: keeps distances fresh and applies Show Hidden / Show Confirmed changes
		rebuild(mc);
	}

	private void rebuild(Minecraft mc) {
		LocalPlayer player = mc == null ? null : mc.player;
		if (player == null || candidates.isEmpty()) {
			if (!snapshot.isEmpty()) {
				snapshot = List.of();
			}
			return;
		}
		boolean wantHidden = showHidden.get();
		boolean wantConfirmed = showConfirmed.get();
		Vec3 eye = player.getEyePosition();
		List<EspOverlay.Target> out = new ArrayList<>(candidates.size());
		for (Candidate c : candidates.values()) {
			if (c.confirmed ? !wantConfirmed : !wantHidden) {
				continue;
			}
			double x0 = c.chunkX * 16.0 + 0.05;
			double z0 = c.chunkZ * 16.0 + 0.05;
			double x1 = c.chunkX * 16.0 + 15.95;
			double z1 = c.chunkZ * 16.0 + 15.95;
			double y0 = c.sectionY * 16.0 + 0.05;
			double y1 = c.sectionY * 16.0 + 15.95;
			double dx = Math.max(0.0, Math.max(x0 - eye.x, eye.x - x1));
			double dy = Math.max(0.0, Math.max(y0 - eye.y, eye.y - y1));
			double dz = Math.max(0.0, Math.max(z0 - eye.z, eye.z - z1));
			double distSq = dx * dx + dy * dy + dz * dz;
			String label = (c.confirmed ? "Ancient Debris" : "Ancient Debris?")
				+ "  chunk " + c.chunkX + ", " + c.chunkZ
				+ "  Y " + (int) y0 + "-" + (int) (c.sectionY * 16 + 15);
			int color = c.confirmed ? CONFIRMED_COLOR : HIDDEN_COLOR;
			out.add(new EspOverlay.Target(x0, y0, z0, x1, y1, z1, color, label, distSq));
		}
		snapshot = out;
	}
}
