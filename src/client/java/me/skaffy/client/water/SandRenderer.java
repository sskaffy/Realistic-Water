package me.skaffy.client.water;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.skaffy.RealisticWater;
import me.skaffy.client.vk.ComputeProgram;
import me.skaffy.client.vk.Desc;
import me.skaffy.client.vk.GraphicsProgram;
import me.skaffy.client.vk.Sampler;
import me.skaffy.client.vk.Vk;
import me.skaffy.client.vk.VkBuf;
import me.skaffy.client.vk.VkTex;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

final class SandRenderer implements AutoCloseable {
	private static final Identifier SAND_TEXTURE = Identifier.withDefaultNamespace("textures/block/sand.png");
	private static final Identifier GRAVEL_TEXTURE = Identifier.withDefaultNamespace("textures/block/gravel.png");

	private final Map<Integer, GraphicsProgram> grains = new HashMap<>();
	private final ComputeProgram cull;
	private final Map<Material, VkBuf> textures = new java.util.EnumMap<>(Material.class);
	private final Sampler linear = new Sampler(true);
	private final Sampler nearest = new Sampler(false);

	SandRenderer() {
		int U = Desc.UBO;
		int S = Desc.SSBO;
		this.cull = new ComputeProgram("grain_cull.comp", U, S, S, S, S, S, S, Desc.TEX, S);
	}

	private VkBuf texture(WaterRegion r) {
		if (r.material == Material.CUSTOM_POWDER) {
			return this.customTexture(r.liquidSlot, r.custom());
		}
		return this.textures.computeIfAbsent(r.material, m -> switch (m) {
			case GRAVEL -> loadTexture(GRAVEL_TEXTURE, 0xFF857F7E);
			default -> loadTexture(SAND_TEXTURE, 0xFFDBCFA3);
		});
	}

	private static final Identifier[] POWDER_TEXTURES = {
		SAND_TEXTURE, GRAVEL_TEXTURE, Identifier.withDefaultNamespace("textures/block/white_concrete_powder.png"),
		Identifier.withDefaultNamespace("textures/block/snow.png"), null
	};

	private record CustomTex(long key, VkBuf buf) {
	}

	private final Map<Integer, CustomTex> customTextures = new HashMap<>();

	private VkBuf customTexture(int slot, me.skaffy.liquid.@org.jspecify.annotations.Nullable CustomLiquid powder) {
		int look = powder != null ? Math.min(Math.max(powder.choice(me.skaffy.liquid.LiquidParam.GRAIN_LOOK), 0), POWDER_TEXTURES.length - 1) : 0;
		int rgb = powder != null ? powder.color() : 0xC850C8;
		long key = (long) look << 32 | rgb & 0xFFFFFFFFL;
		CustomTex have = this.customTextures.get(slot);
		if (have != null && have.key == key) {
			return have.buf;
		}
		if (have != null) {
			Vk.destroyLater(have.buf);
		}
		VkBuf buf = tinted(POWDER_TEXTURES[look], rgb);
		this.customTextures.put(slot, new CustomTex(key, buf));
		return buf;
	}

	private static VkBuf tinted(@org.jspecify.annotations.Nullable Identifier id, int rgb) {
		float tr = ((rgb >> 16) & 0xFF) / 255.0F;
		float tg = ((rgb >> 8) & 0xFF) / 255.0F;
		float tb = (rgb & 0xFF) / 255.0F;
		int[] argb;
		int w;
		int h;
		if (id == null) {
			w = 4;
			h = 4;
			argb = new int[w * h];
			java.util.Arrays.fill(argb, 0xFF000000 | rgb);
		} else {
			int[] src;
			try (InputStream in = Minecraft.getInstance().getResourceManager().open(id); NativeImage image = NativeImage.read(in)) {
				w = image.getWidth();
				h = Math.min(image.getHeight(), w);
				src = new int[w * h];
				for (int y = 0; y < h; y++) {
					for (int x = 0; x < w; x++) {
						src[x + y * w] = image.getPixel(x, y);
					}
				}
			} catch (Exception e) {
				RealisticWater.LOGGER.warn("Couldn't read {}, using a flat colour", id, e);
				w = 1;
				h = 1;
				src = new int[]{0xFFFFFFFF};
			}
			double sum = 0.0;
			for (int c : src) {
				sum += luma(c);
			}
			double mean = Math.max(sum / src.length, 1e-3);
			argb = new int[src.length];
			for (int i = 0; i < src.length; i++) {
				float k = (float) Math.min(luma(src[i]) / mean, 1.6);
				argb[i] = 0xFF000000 | channel(tr * k) << 16 | channel(tg * k) << 8 | channel(tb * k);
			}
		}
		return upload(argb, w, h);
	}

	private static double luma(int argb) {
		return 0.299 * ((argb >> 16) & 0xFF) + 0.587 * ((argb >> 8) & 0xFF) + 0.114 * (argb & 0xFF);
	}

	private static int channel(float v) {
		return Math.min(Math.max(Math.round(v * 255.0F), 0), 255);
	}

	static VkBuf loadTexture(Identifier id, int fallback) {
		int[] argb;
		int w;
		int h;
		try (InputStream in = Minecraft.getInstance().getResourceManager().open(id); NativeImage image = NativeImage.read(in)) {
			w = image.getWidth();
			h = Math.min(image.getHeight(), w);
			argb = new int[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					argb[x + y * w] = image.getPixel(x, y);
				}
			}
		} catch (Exception e) {
			RealisticWater.LOGGER.warn("Couldn't read {}, using a flat colour", id, e);
			w = 1;
			h = 1;
			argb = new int[]{fallback};
		}
		return upload(argb, w, h);
	}

	private static VkBuf upload(int[] argb, int w, int h) {
		long r = 0;
		long g = 0;
		long b = 0;
		for (int c : argb) {
			r += (c >> 16) & 0xFF;
			g += (c >> 8) & 0xFF;
			b += c & 0xFF;
		}
		int n = argb.length;
		int average = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
		long bytes = (4L + n) * 4L;
		VkBuf buf = VkBuf.upload(bytes, VkBuf.STORAGE);
		ByteBuffer m = buf.mapped();
		m.putInt(0, w).putInt(4, h).putInt(8, average).putInt(12, 0);
		for (int i = 0; i < n; i++) {
			m.putInt(16 + i * 4, argb[i]);
		}
		buf.flush(0, bytes);
		return buf;
	}

	private GraphicsProgram grains(int colorFormat) {
		return this.grains.computeIfAbsent(colorFormat, format -> new GraphicsProgram("grain.vert", "grain.frag", Map.of(),
			new GraphicsProgram.State(format, VkTex.D32, true, true, VK10.VK_COMPARE_OP_GREATER, GraphicsProgram.Blend.NONE), Desc.UBO, Desc.SSBO, Desc.SSBO,
			Desc.SSBO, Desc.TEX));
	}

	void record(VkCommandBuffer cb, List<WaterRenderer.Body> bodies, int width, int height, int colorFormat, long mainColorView, long mainDepthView,
		long lightmap) {
		GraphicsProgram grains = this.grains(colorFormat);
		List<Runnable> fields = new java.util.ArrayList<>(bodies.size());
		for (WaterRenderer.Body body : bodies) {
			WaterRegion r = body.region();
			boolean stale = r.takeFieldStale();
			fields.add(() -> {
				if (stale) {
					r.mesher.buildField(cb, body.ubo(), r.currentParticles(), r.counters, WaterRegion.C_FLUID + r.cur, r.args, r.mesher.fineBox(r.box),
						false, null, 0);
				}
				r.args.fill(cb, WaterRegion.ARGS_GRAIN_DRAW + 4, 4, 0);
				r.args.fill(cb, WaterRegion.ARGS_GRAIN_FAR_DRAW + 4, 4, 0);
			});
		}
		Vk.interleave(cb, fields);
		Vk.barrier(cb);
		for (WaterRenderer.Body body : bodies) {
			WaterRegion r = body.region();
			this.cull.bind(cb, body.ubo(), r.currentParticles().part0(), r.mesher.densA.part0(), Desc.ssbo(r.surfaceParticles), Desc.ssbo(r.args),
				Desc.ssbo(r.counters), Desc.ssbo(r.light()), Desc.tex(WaterWorld.packShadowView != 0L ? WaterWorld.packShadowView : lightmap, this.nearest.handle),
				r.mesher.densA.part1());
			this.cull.push(cb, WaterRegion.C_FLUID + r.cur, WaterSettings.grainViewCulling ? 1 : 0);
			this.cull.dispatchIndirect(cb, r.args, WaterRegion.ARGS_FLUID_DISPATCH);
		}
		Vk.barrier(cb);
		GraphicsProgram.begin(cb, width, height, mainColorView, null, mainDepthView);
		for (WaterRenderer.Body body : bodies) {
			WaterRegion r = body.region();
			grains.bind(cb, body.ubo(), Desc.ssbo(r.surfaceParticles), Desc.ssbo(this.texture(r)), Desc.ssbo(r.light()),
				Desc.tex(lightmap, this.linear.handle));
			grains.push(cb, 0);
			grains.drawIndirect(cb, r.args, WaterRegion.ARGS_GRAIN_DRAW);
			grains.push(cb, 1);
			grains.drawIndirect(cb, r.args, WaterRegion.ARGS_GRAIN_FAR_DRAW);
		}
		GraphicsProgram.end(cb);
	}

	@Override
	public void close() {
		this.grains.values().forEach(GraphicsProgram::close);
		this.cull.close();
		this.textures.values().forEach(VkBuf::close);
		this.textures.clear();
		this.customTextures.values().forEach(t -> t.buf.close());
		this.customTextures.clear();
		this.linear.close();
		this.nearest.close();
	}
}
