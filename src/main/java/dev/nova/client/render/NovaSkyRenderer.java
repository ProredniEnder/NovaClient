package dev.nova.client.render;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import dev.nova.client.NovaClient;
import dev.nova.client.visual.NovaSkyFx;
import dev.nova.client.visual.NovaVisuals;
import dev.nova.client.visual.VisualTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Custom overworld skybox renderer: day + night equirect textures on a rotating sky dome
 * plus animated effects (drifting clouds / star field, shooting stars, Void Storm lightning).
 * Uses vanilla's END_SKY pipeline (position_tex_color, translucent blending) into the main
 * render target during the sky pass - no custom shaders or pipelines required.
 */
public final class NovaSkyRenderer {
	private static final int LON_SEGMENTS = 56;
	private static final int LAT_SEGMENTS = 16;
	private static final float V_MAX = 0.602f;   // dome samples the top 60.2% of the sky texture
	private static final float ALT_SPAN = 102.0f;
	private static final Identifier BOLT_A = Identifier.fromNamespaceAndPath("nova", "textures/environment/sky/lightning_bolt.png");
	private static final Identifier BOLT_B = Identifier.fromNamespaceAndPath("nova", "textures/environment/sky/lightning_bolt_b.png");
	private static final Identifier STREAK = Identifier.fromNamespaceAndPath("nova", "textures/environment/sky/shooting_star.png");

	private static GpuBuffer domeBuffer;
	private static int domeQuadCount;
	private static GpuBuffer fxQuadBuffer;
	private static volatile DimensionType.Skybox lastSkybox = DimensionType.Skybox.NONE;
	private static volatile float lastSunCos = 0.3f;

	private NovaSkyRenderer() {
	}

	/** Called from SkyRenderer.extractRenderState once per frame. */
	public static void capture(SkyRenderState state) {
		if (state == null) {
			return;
		}
		lastSkybox = state.skybox;
		lastSunCos = (float) Math.cos(state.sunAngle);
	}

	public static boolean isCustomSkyActive() {
		return NovaVisuals.customSky() && lastSkybox == DimensionType.Skybox.OVERWORLD;
	}

	/** 0 = night skybox, 1 = day skybox. */
	public static float dayFactor() {
		return NovaVisuals.dayFactor(lastSunCos);
	}

	public static void closeDome() {
		if (domeBuffer != null) {
			try {
				domeBuffer.close();
			} catch (Throwable ignored) {
			}
			domeBuffer = null;
		}
		if (fxQuadBuffer != null) {
			try {
				fxQuadBuffer.close();
			} catch (Throwable ignored) {
			}
			fxQuadBuffer = null;
		}
	}

	// ------------------------------------------------------------------ geometry

	private static void ensureDome() {
		if (domeBuffer != null) {
			return;
		}
		int quads = LON_SEGMENTS * LAT_SEGMENTS;
		int vtxBytes = DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize();
		try (ByteBufferBuilder bb = ByteBufferBuilder.exactlySized(quads * 4 * vtxBytes)) {
			BufferBuilder b = new BufferBuilder(bb, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
			for (int i = 0; i < LAT_SEGMENTS; i++) {
				float a0 = -12.0f + ALT_SPAN * (i / (float) LAT_SEGMENTS);
				float a1 = -12.0f + ALT_SPAN * ((i + 1) / (float) LAT_SEGMENTS);
				float v0 = (90.0f - a0) / ALT_SPAN * V_MAX;
				float v1 = (90.0f - a1) / ALT_SPAN * V_MAX;
				for (int j = 0; j < LON_SEGMENTS; j++) {
					float lon0 = -180.0f + 360.0f * (j / (float) LON_SEGMENTS);
					float lon1 = -180.0f + 360.0f * ((j + 1) / (float) LON_SEGMENTS);
					float u0 = (lon0 + 180.0f) / 360.0f;
					float u1 = (lon1 + 180.0f) / 360.0f;
					// counter-clockwise when seen from inside the dome (backface culling is on)
					addVertex(b, lon0, a0, u0, v0);
					addVertex(b, lon0, a1, u0, v1);
					addVertex(b, lon1, a1, u1, v1);
					addVertex(b, lon1, a0, u1, v0);
				}
			}
			try (MeshData mesh = b.buildOrThrow()) {
				domeBuffer = RenderSystem.getDevice().createBuffer(() -> "Nova sky dome", 40, mesh.vertexBuffer());
				domeQuadCount = quads;
			}
		}
	}

	private static void addVertex(BufferBuilder b, float lonDeg, float altDeg, float u, float v) {
		double lon = Math.toRadians(lonDeg);
		double alt = Math.toRadians(altDeg);
		float r = 100.0f;
		float x = (float) (r * Math.cos(alt) * Math.sin(lon));
		float y = (float) (r * Math.sin(alt));
		float z = (float) (r * Math.cos(alt) * Math.cos(lon));
		b.addVertex(x, y, z).setUv(u, v).setColor(0xFFFFFFFF);
	}

	private static void ensureFxQuad() {
		if (fxQuadBuffer != null) {
			return;
		}
		try (ByteBufferBuilder bb = ByteBufferBuilder.exactlySized(4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
			BufferBuilder b = new BufferBuilder(bb, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
			addQuadVertex(b, -0.5f, -0.5f, 0.0f, 1.0f);
			addQuadVertex(b, 0.5f, -0.5f, 1.0f, 1.0f);
			addQuadVertex(b, 0.5f, 0.5f, 1.0f, 0.0f);
			addQuadVertex(b, -0.5f, 0.5f, 0.0f, 0.0f);
			try (MeshData mesh = b.buildOrThrow()) {
				fxQuadBuffer = RenderSystem.getDevice().createBuffer(() -> "Nova sky fx quad", 40, mesh.vertexBuffer());
			}
		}
	}

	private static void addQuadVertex(BufferBuilder b, float x, float y, float u, float v) {
		b.addVertex(x, y, 0.0f).setUv(u, v).setColor(0xFFFFFFFF);
	}

	// ------------------------------------------------------------------ render

	/**
	 * Renders the selected skybox (and its animated effects) instead of the vanilla sky disc.
	 *
	 * @return true when the custom sky was drawn (caller cancels the vanilla disc)
	 */
	public static boolean renderCustomSky() {
		if (!isCustomSkyActive()) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.getTextureManager() == null || mc.gameRenderer == null) {
			return false;
		}
		try {
			ensureDome();
			if (domeBuffer == null) {
				return false;
			}
			VisualTheme theme = NovaVisuals.get();
			float dayF = NovaVisuals.dayFactor(lastSunCos);
			long nowMs = System.currentTimeMillis();
			double seconds = (System.nanoTime() % 3_600_000_000_000L) / 1.0e9;
			Matrix4f baseMv = RenderSystem.getModelViewMatrixCopy();

			// slow drift of the whole sky (clouds / star field move around the world)
			float driftAngle = (float) ((seconds * NovaSkyFx.driftSpeed(theme.id)) % 360.0);
			Matrix4f domeMv = new Matrix4f(baseMv).rotateY((float) Math.toRadians(driftAngle));

			// gentle twinkle + lightning flash brightness
			float flash = NovaSkyFx.lightningFlash(theme.id, nowMs);
			float twinkle = (float) (0.5 + 0.5 * Math.sin(seconds * 0.9)) * 0.025f;
			float cr = 1.0f + twinkle + flash * 1.15f;
			float cg = 1.0f + twinkle + flash * 1.10f;
			float cb = 1.0f + twinkle * 1.2f + flash * 1.35f;

			if (dayF < 0.995f) {
				drawDome(mc, theme.skyNight, 1.0f, domeMv, cr, cg, cb);
			}
			if (dayF > 0.005f) {
				drawDome(mc, theme.skyDay, Math.max(0.0f, Math.min(1.0f, dayF)), domeMv, cr, cg, cb);
			}

			// shooting stars (only visible on the night side of the sky)
			float nightVis = 1.0f - dayF;
			if (NovaSkyFx.shootingStars(theme.id) && nightVis > 0.25f) {
				ensureFxQuad();
				for (int i = 0; i < 2; i++) {
					float[] st = NovaSkyFx.shootingStar(i, nowMs);
					if (st == null) {
						continue;
					}
					float t = st[0];
					float px = st[1] + st[3] * t;
					float py = st[2] + st[4] * t;
					float ang = (float) Math.atan2(st[4], st[3]);
					float alpha = (float) Math.sin(Math.PI * t) * 0.95f * Math.min(1.0f, (nightVis - 0.25f) / 0.5f);
					// camera-space transform: T * R * S * baseMv (position on screen, at z=-90 in front of the camera)
					Matrix4f m = new Matrix4f();
					m.translate(px, py, -90.0f);
					m.rotateZ(ang);
					m.scale(52.0f, 13.0f, 1.0f);
					m.mul(baseMv);
					drawFxQuad(mc, STREAK, m, 1.0f, 0.96f, 1.0f, alpha);
				}
			}

			// Void Storm: lightning bolts during the flash (camera-space storm sky)
			if (flash > 0.02f && NovaSkyFx.isStorm(theme.id)) {
				ensureFxQuad();
				long idx = NovaSkyFx.strikeIndex(nowMs);
				float fx = NovaSkyFx.strikeX(idx) * 30.0f;
				float fy = 4.0f + NovaSkyFx.strikeAlt(idx) * 14.0f;
				drawBolt(mc, BOLT_A, baseMv, fx, fy, -92.0f, 26.0f, 104.0f, NovaSkyFx.strikeTilt(idx), Math.min(1.0f, flash * 1.05f));
				long idx2 = idx + 7919L;
				float fx2 = (fx < 0.0f ? 1.0f : -1.0f) * (8.0f + NovaSkyFx.strikeAlt(idx2) * 20.0f);
				float fy2 = 2.0f + NovaSkyFx.strikeAlt(idx2) * 12.0f;
				drawBolt(mc, BOLT_B, baseMv, fx2, fy2, -93.0f, 18.0f, 74.0f, NovaSkyFx.strikeTilt(idx2) * 1.3f, Math.min(0.75f, flash * 0.72f));
			}
			return true;
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Custom sky render failed: {}", t.toString());
			return false;
		}
	}

	private static void drawDome(Minecraft mc, Identifier textureId, float alpha, Matrix4f transform, float cr, float cg, float cb) {
		AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
		GpuTextureView view = tex.getTextureView();
		GpuSampler sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, false);
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(transform, new Vector4f(cr, cg, cb, alpha));
		GpuTextureView color = mc.gameRenderer.mainRenderTarget().getColorTextureView();
		GpuTextureView depth = mc.gameRenderer.mainRenderTarget().getDepthTextureView();
		RenderSystem.AutoStorageIndexBuffer autoIndices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		GpuBuffer indexBuffer = autoIndices.getBuffer(domeQuadCount * 6);
		try (RenderPass pass = RenderSystem.getDevice()
			.createCommandEncoder()
			.createRenderPass(() -> "Nova sky dome", color, Optional.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(RenderPipelines.END_SKY);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.bindTexture("Sampler0", view, sampler);
			pass.setVertexBuffer(0, domeBuffer.slice());
			pass.setIndexBuffer(indexBuffer, autoIndices.type());
			pass.drawIndexed(domeQuadCount * 6, 1, 0, 0, 0);
		}
	}

	private static void drawBolt(Minecraft mc, Identifier textureId, Matrix4f baseMv, float x, float y, float z, float w, float h, float tilt, float alpha) {
		Matrix4f m = new Matrix4f();
		m.translate(x, y, z);
		m.rotateZ(tilt);
		m.scale(w, h, 1.0f);
		m.mul(baseMv);
		drawFxQuad(mc, textureId, m, 1.0f, 0.97f, 1.0f, alpha);
	}

	private static void drawFxQuad(Minecraft mc, Identifier textureId, Matrix4f transform, float r, float g, float b, float alpha) {
		if (fxQuadBuffer == null || alpha <= 0.004f) {
			return;
		}
		AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
		GpuTextureView view = tex.getTextureView();
		GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
			FilterMode.LINEAR, FilterMode.LINEAR, false);
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(transform, new Vector4f(r, g, b, alpha));
		GpuTextureView color = mc.gameRenderer.mainRenderTarget().getColorTextureView();
		GpuTextureView depth = mc.gameRenderer.mainRenderTarget().getDepthTextureView();
		RenderSystem.AutoStorageIndexBuffer autoIndices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		GpuBuffer indexBuffer = autoIndices.getBuffer(6);
		try (RenderPass pass = RenderSystem.getDevice()
			.createCommandEncoder()
			.createRenderPass(() -> "Nova sky fx", color, Optional.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(RenderPipelines.END_SKY);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.bindTexture("Sampler0", view, sampler);
			pass.setVertexBuffer(0, fxQuadBuffer.slice());
			pass.setIndexBuffer(indexBuffer, autoIndices.type());
			pass.drawIndexed(6, 1, 0, 0, 0);
		}
	}
}
