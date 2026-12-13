package me.skaffy.client.water;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.skaffy.client.vk.ComputeProgram;
import me.skaffy.client.vk.Desc;
import me.skaffy.client.vk.GraphicsProgram;
import me.skaffy.client.vk.Program;
import me.skaffy.client.vk.Sampler;
import me.skaffy.client.vk.Vk;
import me.skaffy.client.vk.VkBuf;
import me.skaffy.client.vk.VkTex;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkFormatProperties;

public final class WaterRenderer implements AutoCloseable {
	private static final int RGBA32F = VK10.VK_FORMAT_R32G32B32A32_SFLOAT;
	private static final Identifier SLIME_TEXTURE = Identifier.withDefaultNamespace("textures/block/slime_block.png");

	final int thicknessFormat;
	private final GraphicsProgram meshFront;
	private final GraphicsProgram dropletFront;
	private final GraphicsProgram meshThickness;
	private final GraphicsProgram dropletThickness;
	private final GraphicsProgram whitewaterProgram;
	private final Map<Integer, GraphicsProgram> composites = new HashMap<>();
	private final ComputeProgram dropletCull;
	private final Sampler nearest = new Sampler(false);
	private final Sampler linear = new Sampler(true);
	private final VkBuf slimeTexture = SandRenderer.loadTexture(SLIME_TEXTURE, 0xFF7EBF6E);

	@Nullable VkBuf causticMap;

	private int width;
	private int height;
	private int colorFormat;
	private VkTex sceneDepth;
	private VkTex fluidZ;
	private VkTex sceneColor;
	private VkTex gbuffer;
	private VkTex materialId;
	private VkTex thickness;
	private VkTex foam;
	private VkTex foamSurface;

	public WaterRenderer() {
		this.thicknessFormat = blendable(VkTex.R32F) ? VkTex.R32F : VkTex.R16F;
		int U = Desc.UBO;
		int S = Desc.SSBO;
		int T = Desc.TEX;
		GraphicsProgram.State front = new GraphicsProgram.State(RGBA32F, VkTex.D32, true, true, VK10.VK_COMPARE_OP_GREATER, GraphicsProgram.Blend.NONE,
			VkTex.RGBA16F);
		GraphicsProgram.State add = new GraphicsProgram.State(this.thicknessFormat, VK10.VK_FORMAT_UNDEFINED, false, false, VK10.VK_COMPARE_OP_ALWAYS,
			GraphicsProgram.Blend.ADD);
		Map<String, String> droplets = Map.of("DROPLETS", "1", "VIEW_BINDING", "3");
		this.meshFront = new GraphicsProgram("mesh.vert", "mesh_front.frag", Map.of(), front, U, S, S, S, S, T, S, S);
		this.dropletFront = new GraphicsProgram("particle.vert", "droplet_front.frag", droplets, front, U, S, S, S, S, S);
		this.meshThickness = new GraphicsProgram("mesh.vert", "mesh_thickness.frag", Map.of(), add, U, S, S, S, T);
		this.dropletThickness = new GraphicsProgram("particle.vert", "droplet_thickness.frag", droplets, add, U, S, S, S, T, S);
		this.whitewaterProgram = new GraphicsProgram("particle.vert", "whitewater.frag", Map.of("VIEW_BINDING", "4"),
			new GraphicsProgram.State(VkTex.RGBA16F, VK10.VK_FORMAT_UNDEFINED, false, false, VK10.VK_COMPARE_OP_ALWAYS, GraphicsProgram.Blend.ADD,
				VkTex.RGBA16F),
			U, S, T, T, S, S);
		this.dropletCull = new ComputeProgram("droplet_cull.comp", U, S, S, S, S, S, S, S, S);
		this.ultraTrace = new ComputeProgram("ultra_trace.comp", U, S, S, S, S, S, S, T, T, T, T, T, S);
		this.sheetFront = new GraphicsProgram("ultra_sheet.vert", "ultra_sheet_front.frag", Map.of(), front, U, S, S);
	}

	private final GraphicsProgram sheetFront;

	private final ComputeProgram ultraTrace;
	private @Nullable VkBuf traced;
	private boolean tracedThisFrame;

	private GraphicsProgram composite(int colorFormat, boolean layer) {
		return this.composites.computeIfAbsent(colorFormat * 2 + (layer ? 1 : 0), key -> new GraphicsProgram("fullscreen.vert", "composite.frag", Map.of(),
			new GraphicsProgram.State(colorFormat, VkTex.D32, true, true, VK10.VK_COMPARE_OP_ALWAYS,
				layer ? GraphicsProgram.Blend.PREMULTIPLIED : GraphicsProgram.Blend.NONE),
			Desc.UBO, Desc.TEX, Desc.TEX, Desc.TEX, Desc.TEX, Desc.TEX, Desc.TEX, Desc.SSBO, Desc.SSBO, Desc.TEX, Desc.TEX, Desc.SSBO, Desc.SSBO, Desc.SSBO));
	}

	private static boolean blendable(int format) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkFormatProperties props = VkFormatProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceFormatProperties(Vk.vk().getPhysicalDevice(), format, props);
			return (props.optimalTilingFeatures() & VK10.VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT) != 0;
		}
	}

	private void ensureTargets(int w, int h, int colorFormat) {
		if (w == this.width && h == this.height && colorFormat == this.colorFormat && this.sceneDepth != null) {
			return;
		}
		this.releaseTargets();
		this.width = w;
		this.height = h;
		this.colorFormat = colorFormat;
		this.sceneDepth = new VkTex(VkTex.D32, w, h, VkTex.COPY_DST | VkTex.SAMPLED);
		this.fluidZ = new VkTex(VkTex.D32, w, h, VkTex.COPY_DST | VkTex.DEPTH);
		this.sceneColor = new VkTex(colorFormat, w, h, VkTex.COPY_DST | VkTex.SAMPLED);
		this.gbuffer = new VkTex(RGBA32F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.materialId = new VkTex(VkTex.RGBA16F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.thickness = new VkTex(this.thicknessFormat, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.foam = new VkTex(VkTex.RGBA16F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.foamSurface = new VkTex(VkTex.RGBA16F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.traced = VkBuf.device((long) w * h * 8L, 0);
	}

	private void releaseTargets() {
		for (VkTex t : new VkTex[]{
			this.sceneDepth, this.fluidZ, this.sceneColor, this.gbuffer, this.materialId, this.thickness, this.foam, this.foamSurface
		}) {
			if (t != null) {
				Vk.destroyLater(t);
			}
		}
		if (this.traced != null) {
			Vk.destroyLater(this.traced);
			this.traced = null;
		}
		this.sceneDepth = null;
	}

	public void prepare(int w, int h, int colorFormat) {
		this.ensureTargets(w, h, colorFormat);
	}

	public record Body(WaterRegion region, Desc ubo) {
	}

	private static boolean flowDrawn(Body body, boolean layer) {
		return WaterSettings.ultraFlowLook && !layer && body.region().ultra && body.region().ocean == null;
	}

	void buildSurfaces(VkCommandBuffer cb, List<Body> allBodies, boolean layer) {
		List<Body> bodies = new java.util.ArrayList<>(allBodies.size());
		for (Body body : allBodies) {
			if (!flowDrawn(body, layer)) {
				bodies.add(body);
			}
		}
		buildSurfaces(cb, bodies);
	}

	private static void buildSurfaces(VkCommandBuffer cb, List<Body> bodies) {
		List<Runnable> meshes = new java.util.ArrayList<>(bodies.size());
		for (Body body : bodies) {
			WaterRegion r = body.region();
			if (r.takeFieldStale()) {
				boolean sort = WaterSettings.surfaceGather && WaterSettings.sortParticles;
				meshes.add(() -> {
					r.mesher.smoothRadius = r.ultra && WaterSettings.ultraSmoothWater
						? Math.clamp(Math.round(Math.max(WaterSettings.ultraSmoothAmount, 0.0F) * r.res * r.mesher.subdivision), 1, 16) : 0;
					r.mesher.build(cb, body.ubo(), r.currentParticles(), r.counters, WaterRegion.C_FLUID + r.cur, r.args, r.staticSolid, r.cellFlags,
						r.mesher.fineBox(r.box), WaterSettings.sheetFill || r.ultra, sort ? r.spareParticles() : null, WaterRegion.C_FLUID + 1 - r.cur,
						r.ultra ? Math.min(16, Math.round(Math.max(WaterSettings.ultraFallSmoothing, 0.0F) * r.res * r.mesher.subdivision)) : 0,
						r.material == Material.WATER ? Math.min(16, Math.round(Math.max(WaterSettings.surfaceFlatten, 0.0F) * r.res * r.mesher.subdivision)) : 0);
					if (sort) {
						r.useSpareParticles();
					}
				});
			}
		}
		Vk.interleave(cb, meshes);
		Vk.barrier(cb);
	}

	public void record(VkCommandBuffer cb, List<Body> allBodies, OceanRenderer.@Nullable Draw ocean, Desc view, long mainColorImage, long mainColorView,
		long mainDepthImage, long mainDepthView, long lightmap, boolean layer, int @Nullable [] area) {
		List<Body> flowBodies = new java.util.ArrayList<>();
		List<Body> bodies = new java.util.ArrayList<>(allBodies.size());
		for (Body body : allBodies) {
			if (flowDrawn(body, layer)) {
				flowBodies.add(body);
			} else {
				bodies.add(body);
			}
		}
		int w = this.width;
		int h = this.height;
		int[] a = area != null ? area : new int[]{0, 0, w, h};
		float[] readable = area != null
			? new float[]{(a[0] + 1.0F) / w, (a[1] + 1.0F) / h, (a[0] + a[2] - 1.0F) / w, (a[1] + a[3] - 1.0F) / h}
			: new float[]{-1.0F, -1.0F, 2.0F, 2.0F};
		buildSurfaces(cb, bodies);
		me.skaffy.client.vk.GpuTimer.mark(cb, "surface building");
		for (Body body : bodies) {
			WaterRegion r = body.region();
			this.dropletCull.bind(cb, body.ubo(), r.currentParticles().part0(), r.mesher.densA.part0(), view, Desc.ssbo(r.args), Desc.ssbo(r.counters),
				Desc.ssbo(r.dropletIds), r.mesher.densA.part1(), r.currentParticles().part1());
			this.dropletCull.push(cb, WaterRegion.C_FLUID + r.cur);
			this.dropletCull.dispatchIndirect(cb, r.args, WaterRegion.ARGS_FLUID_DISPATCH);
		}
		java.util.Set<WaterRegion> sheets = new java.util.HashSet<>();
		if (WaterSettings.ultraSheets) {
			for (Body body : bodies) {
				WaterRegion r = body.region();
				if (r.ocean == null && r.recordLips(cb, body.ubo())) {
					sheets.add(r);
				}
			}
		}

		VkTex.copy(cb, mainDepthImage, this.sceneDepth.image, VK10.VK_IMAGE_ASPECT_DEPTH_BIT, w, h);
		VkTex.copy(cb, mainDepthImage, this.fluidZ.image, VK10.VK_IMAGE_ASPECT_DEPTH_BIT, a[0], a[1], a[2], a[3]);
		VkTex.copy(cb, mainColorImage, this.sceneColor.image, VK10.VK_IMAGE_ASPECT_COLOR_BIT, w, h);
		Vk.barrier(cb);
		Desc depthTex = Desc.tex(this.sceneDepth, this.nearest.handle);

		GraphicsProgram.setArea(a[0], a[1], a[2], a[3]);
		GraphicsProgram.begin(cb, w, h, this.gbuffer.view, new float[]{0, 0, 0, 0}, this.materialId.view, new float[]{-1, 0, 0, 0}, this.fluidZ.view);
		for (Body body : bodies) {
			WaterRegion r = body.region();
			float radius = WaterSettings.particleRadius / r.res * r.particleScale();
			if (r.ocean == null) {
				this.meshFront.bind(cb, body.ubo(), Desc.ssbo(r.mesher.verts), Desc.ssbo(r.mesher.quads), view, Desc.ssbo(r.light()),
					Desc.tex(WaterWorld.packShadowView != 0L ? WaterWorld.packShadowView : lightmap, this.nearest.handle),
					Desc.ssbo(r.cellHeat != null ? r.cellHeat : r.cellCount), Desc.ssbo(r.cellCount));
				this.meshFront.drawIndirect(cb, r.mesher.meshCounters, SurfaceMesher.DRAW_ARGS_OFFSET);
			}
			if (sheets.contains(r)) {
				this.sheetFront.bind(cb, body.ubo(), Desc.ssbo(r.lips), Desc.ssbo(r.light()));
				this.sheetFront.drawIndirect(cb, r.lips, 0L);
			}
			this.dropletFront.bind(cb, body.ubo(), r.currentParticles().part0(), Desc.ssbo(r.dropletIds), view, Desc.ssbo(r.light()), r.currentParticles().part1());
			this.dropletFront.push(cb, Program.f(radius), Program.f(0.0F), Program.f(0.15F));
			this.dropletFront.drawIndirect(cb, r.args, WaterRegion.ARGS_DROPLET_DRAW);
		}
		if (ocean != null) {
			ocean.front(cb);
		}
		GraphicsProgram.end(cb);

		GraphicsProgram.begin(cb, w, h, this.thickness.view, new float[]{0, 0, 0, 0}, 0L);
		for (Body body : bodies) {
			WaterRegion r = body.region();
			float radius = WaterSettings.particleRadius / r.res * r.particleScale();
			if (r.ocean == null) {
				this.meshThickness.bind(cb, body.ubo(), Desc.ssbo(r.mesher.verts), Desc.ssbo(r.mesher.quads), view, depthTex);
				this.meshThickness.drawIndirect(cb, r.mesher.meshCounters, SurfaceMesher.DRAW_ARGS_OFFSET);
			}
			this.dropletThickness.bind(cb, body.ubo(), r.currentParticles().part0(), Desc.ssbo(r.dropletIds), view, depthTex, r.currentParticles().part1());
			this.dropletThickness.push(cb, Program.f(radius), Program.f(0.0F), Program.f(0.15F));
			this.dropletThickness.drawIndirect(cb, r.args, WaterRegion.ARGS_DROPLET_DRAW);
		}
		if (ocean != null) {
			ocean.thickness(cb, depthTex);
		}
		GraphicsProgram.end(cb);
		Vk.barrier(cb);
		me.skaffy.client.vk.GpuTimer.mark(cb, "droplets, mesh, thickness");

		GraphicsProgram.begin(cb, w, h, this.foam.view, new float[]{0, 0, 0, 0}, this.foamSurface.view, new float[]{0, 0, 0, 0}, 0L);
		for (Body body : bodies) {
			WaterRegion r = body.region();
			if (!r.whitewaterOn() || r.ocean != null && PackFoam.active()) {
				continue;
			}
			this.whitewaterProgram.bind(cb, body.ubo(), r.currentWhitewater().part0(), depthTex, Desc.tex(this.gbuffer, this.nearest.handle), view,
				r.currentWhitewater().part1());
			this.whitewaterProgram.push(cb, Program.f(WaterSettings.wwRadius), Program.f(0.5F), Program.f(0.3F), Program.f(WaterSettings.wwMaxPixels),
				Program.f(WaterSettings.foamSize));
			this.whitewaterProgram.drawIndirect(cb, r.args, WaterRegion.ARGS_WW_DRAW);
		}
		GraphicsProgram.end(cb);
		Vk.barrier(cb);
		me.skaffy.client.vk.GpuTimer.mark(cb, "spray and foam");

		boolean anyTraced = false;
		if (WaterSettings.ultraRayTrace && this.traced != null && !layer) {
			for (Body body : bodies) {
				WaterRegion r = body.region();
				if (!r.ultra || r.ocean != null || r.mesher == null || r.wwCount[r.wwCur] == null || r.vel == null) {
					continue;
				}
				if (!anyTraced) {
					this.traced.fill(cb, 0);
					Vk.barrier(cb);
					anyTraced = true;
				}
				this.ultraTrace.bind(cb, body.ubo(), r.mesher.densA.part0(), r.mesher.densA.part1(), Desc.ssbo(r.staticSolid),
					Desc.ssbo(r.wwCount[r.wwCur]), Desc.ssbo(this.causticMap != null ? this.causticMap : this.slimeTexture), Desc.ssbo(this.traced),
					Desc.tex(this.gbuffer, this.nearest.handle), Desc.tex(this.materialId, this.nearest.handle), Desc.tex(this.sceneDepth, this.nearest.handle),
					Desc.tex(this.sceneColor, this.linear.handle), Desc.tex(lightmap, this.linear.handle), Desc.ssbo(r.vel));
				this.ultraTrace.push(cb, a[0], a[1], a[2], a[3]);
				this.ultraTrace.dispatch(cb, Math.ceilDiv(a[2], 8), Math.ceilDiv(a[3], 8), 1);
				Vk.barrier(cb);
			}
		}

		me.skaffy.client.vk.GpuTimer.mark(cb, "ray tracing");
		this.tracedThisFrame = anyTraced;
		GraphicsProgram composite = this.composite(this.colorFormat, layer);
		GraphicsProgram.begin(cb, w, h, mainColorView, null, mainDepthView);
		Desc matTex = Desc.tex(this.materialId, this.nearest.handle);
		for (Material material : new Material[]{Material.WATER, Material.LAVA, Material.SLIME}) {
			Desc ubo = null;
			for (Body body : bodies) {
				if (body.region().material == material && body.region().ocean == null) {
					if (ubo == null) {
						ubo = body.ubo();
					}
					if (body.region().ultra) {
						ubo = body.ubo();
						break;
					}
				}
			}
			boolean seaBackground = material == Material.WATER && ocean != null && (ocean.background() || ubo == null);
			if (ubo != null) {
				this.composite(composite, cb, ubo, matTex, view, lightmap, readable, material.shaderId(), 0.0F, seaBackground ? 0.0F : 1.0F, null);
			}
			if (material == Material.WATER && ocean != null) {
				this.composite(composite, cb, ocean.ubo(), matTex, view, lightmap, readable, material.shaderId(), 1.0F, seaBackground ? 1.0F : 0.0F, ocean.colors());
			} else if (material == Material.WATER && ubo != null && WaterSettings.debugWaterLayers) {
				this.composite(composite, cb, ubo, matTex, view, lightmap, readable, material.shaderId(), 1.0F, 0.0F, null);
			}
		}
		java.util.Map<Float, Desc> customs = new java.util.LinkedHashMap<>();
		for (Body body : bodies) {
			if (body.region().material == Material.CUSTOM) {
				customs.putIfAbsent(body.region().shaderId(), body.ubo());
			}
		}
		for (java.util.Map.Entry<Float, Desc> e : customs.entrySet()) {
			this.composite(composite, cb, e.getValue(), matTex, view, lightmap, readable, e.getKey(), 0.0F, 0.0F, null);
		}
		GraphicsProgram.end(cb);
		GraphicsProgram.clearArea();
		me.skaffy.client.vk.GpuTimer.mark(cb, "composite");

		if (!flowBodies.isEmpty()) {
			if (this.flow == null) {
				this.flow = new FlowRenderer();
			}
			Vk.barrier(cb);
			this.flow.record(cb, flowBodies, this.sceneDepth, this.sceneColor, mainDepthImage, mainColorView, mainDepthView, this.colorFormat, w, h);
		}
	}

	private @Nullable FlowRenderer flow;

	private void composite(GraphicsProgram composite, VkCommandBuffer cb, Desc ubo, Desc matTex, Desc view, long lightmap, float[] readable,
		float filterMat, float sea, float background, @Nullable VkBuf seaColors) {
		composite.bind(cb, ubo,
			Desc.tex(this.gbuffer, this.nearest.handle),
			Desc.tex(this.thickness, this.linear.handle),
			Desc.tex(this.sceneColor, this.linear.handle),
			Desc.tex(this.sceneDepth, this.nearest.handle),
			Desc.tex(this.foam, this.linear.handle),
			matTex,
			view,
			Desc.ssbo(this.slimeTexture),
			Desc.tex(lightmap, this.linear.handle),
			Desc.tex(this.foamSurface, this.linear.handle),
			Desc.ssbo(seaColors != null ? seaColors : this.slimeTexture),
			Desc.ssbo(this.causticMap != null ? this.causticMap : this.slimeTexture),
			Desc.ssbo(this.traced != null ? this.traced : this.slimeTexture));
		composite.push(cb, Program.f(readable[0]), Program.f(readable[1]), Program.f(readable[2]), Program.f(readable[3]),
			Program.f(filterMat), Program.f(sea), Program.f(background), Program.f(WaterSettings.debugWaterLayers ? 1.0F : 0.0F),
			Program.f(seaColors != null ? 1.0F : 0.0F), Program.f(this.tracedThisFrame ? 1.0F : 0.0F));
		composite.draw(cb, 3, 1);
	}

	@Override
	public void close() {
		this.releaseTargets();
		this.composites.values().forEach(GraphicsProgram::close);
		if (this.flow != null) {
			this.flow.close();
			this.flow = null;
		}
		for (AutoCloseable c : new AutoCloseable[]{
			this.meshFront, this.dropletFront, this.meshThickness, this.dropletThickness, this.whitewaterProgram, this.dropletCull, this.ultraTrace, this.sheetFront,
			this.nearest, this.linear, this.slimeTexture
		}) {
			try {
				c.close();
			} catch (Exception ignored) {
			}
		}
	}
}
