package me.skaffy.client.water;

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
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

final class FlowRenderer implements AutoCloseable {
	private static final int RGBA32F = VK10.VK_FORMAT_R32G32B32A32_SFLOAT;

	private final ComputeProgram columns;
	private final ComputeProgram columnsSmooth;
	private final ComputeProgram particles;
	private final GraphicsProgram depth;
	private final GraphicsProgram thick;
	private final GraphicsProgram sheet;
	private final GraphicsProgram smooth;
	private final GraphicsProgram surface;
	private final java.util.HashMap<Integer, GraphicsProgram> composites = new java.util.HashMap<>();
	private final Sampler nearest = new Sampler(false);
	private final Sampler linear = new Sampler(true);

	private long lastNanos;
	private int width;
	private int height;
	private @Nullable VkTex depthTex;
	private VkTex thickTex;
	private VkTex sheetTex;
	private VkTex smoothA;
	private VkTex smoothB;
	private VkTex surfZ;
	private VkTex surfN;
	private VkTex surfAux;

	FlowRenderer() {
		int U = Desc.UBO;
		int S = Desc.SSBO;
		int T = Desc.TEX;
		this.columns = new ComputeProgram("flow_columns.comp", U, S, S, S, S, S, S);
		this.columnsSmooth = new ComputeProgram("flow_columns_smooth.comp", U, S, S, S);
		this.particles = new ComputeProgram("flow_particles.comp", U, S, S, S, S, S, S, S, S, S);
		this.depth = new GraphicsProgram("flow_particle.vert", "flow_depth.frag", Map.of(),
			new GraphicsProgram.State(VkTex.R32F, VkTex.D32, true, true, VK10.VK_COMPARE_OP_GREATER, GraphicsProgram.Blend.NONE), U, S, T);
		this.thick = new GraphicsProgram("flow_particle.vert", "flow_thick.frag", Map.of(),
			new GraphicsProgram.State(VkTex.RGBA16F, VK10.VK_FORMAT_UNDEFINED, false, false, VK10.VK_COMPARE_OP_ALWAYS, GraphicsProgram.Blend.ADD), U, S, T);
		this.sheet = new GraphicsProgram("flow_sheet.vert", "flow_sheet.frag", Map.of(),
			new GraphicsProgram.State(VkTex.RGBA16F, VK10.VK_FORMAT_UNDEFINED, false, false, VK10.VK_COMPARE_OP_ALWAYS, GraphicsProgram.Blend.ADD), U, S, T);
		this.smooth = new GraphicsProgram("fullscreen.vert", "flow_smooth.frag", Map.of(),
			new GraphicsProgram.State(VkTex.R32F, VK10.VK_FORMAT_UNDEFINED, false, false, VK10.VK_COMPARE_OP_ALWAYS, GraphicsProgram.Blend.NONE), U, T, T);
		this.surface = new GraphicsProgram("flow_surface.vert", "flow_surface.frag", Map.of(),
			new GraphicsProgram.State(VkTex.RGBA16F, VkTex.D32, true, true, VK10.VK_COMPARE_OP_GREATER, GraphicsProgram.Blend.NONE, RGBA32F), U, S);
	}

	private GraphicsProgram composite(int colorFormat) {
		return this.composites.computeIfAbsent(colorFormat, f -> new GraphicsProgram("fullscreen.vert", "flow_composite.frag", Map.of(),
			new GraphicsProgram.State(f, VkTex.D32, true, true, VK10.VK_COMPARE_OP_ALWAYS, GraphicsProgram.Blend.PREMULTIPLIED),
			Desc.UBO, Desc.TEX, Desc.TEX, Desc.TEX, Desc.TEX, Desc.SSBO, Desc.TEX, Desc.TEX, Desc.TEX));
	}

	private void ensureTargets(int w, int h) {
		if (w == this.width && h == this.height && this.depthTex != null) {
			return;
		}
		this.release();
		this.width = w;
		this.height = h;
		int hw = Math.max(1, w / 2);
		int hh = Math.max(1, h / 2);
		this.depthTex = new VkTex(VkTex.D32, w, h, VkTex.DEPTH | VkTex.SAMPLED | VkTex.COPY_DST);
		this.thickTex = new VkTex(VkTex.RGBA16F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.sheetTex = new VkTex(VkTex.RGBA16F, hw, hh, VkTex.COLOR | VkTex.SAMPLED);
		this.smoothA = new VkTex(VkTex.R32F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.smoothB = new VkTex(VkTex.R32F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.surfZ = new VkTex(VkTex.D32, w, h, VkTex.DEPTH | VkTex.COPY_DST);
		this.surfN = new VkTex(VkTex.RGBA16F, w, h, VkTex.COLOR | VkTex.SAMPLED);
		this.surfAux = new VkTex(RGBA32F, w, h, VkTex.COLOR | VkTex.SAMPLED);
	}

	private void release() {
		for (VkTex t : new VkTex[]{this.depthTex, this.thickTex, this.sheetTex, this.smoothA, this.smoothB, this.surfZ, this.surfN, this.surfAux}) {
			if (t != null) {
				Vk.destroyLater(t);
			}
		}
		this.depthTex = null;
	}

	void record(VkCommandBuffer cb, List<WaterRenderer.Body> ultra, VkTex sceneDepth, VkTex sceneColor, long mainDepthImage, long mainColorView,
		long mainDepthView, int colorFormat, int w, int h) {
		if (ultra.isEmpty()) {
			return;
		}
		this.ensureTargets(w, h);
		Desc sceneDepthTex = Desc.tex(sceneDepth, this.nearest.handle);

		List<WaterRenderer.Body> ready = new java.util.ArrayList<>();
		for (WaterRenderer.Body body : ultra) {
			if (body.region().prepareFlow()) {
				ready.add(body);
			}
		}
		if (ready.isEmpty()) {
			return;
		}
		ultra = ready;
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			int[] box = r.box;
			int cols = (box[3] - box[0]) * (box[5] - box[2]);
			r.flowArgs.fill(cb, 0);
			this.columns.bind(cb, body.ubo(), Desc.ssbo(r.cellCount), Desc.ssbo(r.staticSolid), Desc.ssbo(r.vel), Desc.ssbo(r.wwCount[r.wwCur]),
				Desc.ssbo(r.flowColumnsRaw), Desc.ssbo(r.light()));
			this.columns.dispatch(cb, ComputeProgram.groups(cols, 64), 1, 1);
		}
		Vk.barrier(cb);
		long now = System.nanoTime();
		float frameDt = this.lastNanos == 0L ? 1.0F / 60.0F : Math.min(Math.max((now - this.lastNanos) / 1.0e9F, 0.0F), 0.25F);
		this.lastNanos = now;
		float blend = 1.0F - (float) Math.pow(1.0 - 0.45, frameDt * 60.0F);
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			int cols = (r.box[3] - r.box[0]) * (r.box[5] - r.box[2]);
			this.columnsSmooth.bind(cb, body.ubo(), Desc.ssbo(r.flowColumnsRaw), Desc.ssbo(r.flowColumns), Desc.ssbo(r.staticSolid));
			this.columnsSmooth.push(cb, r.takeFlowHistoryReset() ? 1 : 0, Program.f(blend));
			this.columnsSmooth.dispatch(cb, ComputeProgram.groups(cols, 64), 1, 1);
		}
		Vk.barrier(cb);
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			if (r.flowParts == null || r.flowArgs == null || r.flowColumns == null) {
				continue;
			}
			this.particles.bind(cb, body.ubo(), r.currentParticles().part0(), r.currentParticles().part1(), Desc.ssbo(r.counters), Desc.ssbo(r.cellCount),
				Desc.ssbo(r.wwCount[r.wwCur]), Desc.ssbo(r.staticSolid), Desc.ssbo(r.flowColumns), Desc.ssbo(r.flowParts), Desc.ssbo(r.flowArgs));
			this.particles.push(cb, WaterRegion.C_FLUID + r.cur);
			this.particles.dispatchIndirect(cb, r.args, WaterRegion.ARGS_FLUID_DISPATCH);
		}
		me.skaffy.client.vk.GpuTimer.mark(cb, "height map: columns + particles");
		this.depthTex.clearDepth(cb, 0.0F);
		VkTex.copy(cb, mainDepthImage, this.surfZ.image, VK10.VK_IMAGE_ASPECT_DEPTH_BIT, w, h);
		Vk.barrier(cb);
		GraphicsProgram.clearArea();

		GraphicsProgram.begin(cb, w, h, this.smoothA.view, new float[]{0, 0, 0, 0}, this.depthTex.view);
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			if (r.flowParts != null) {
				this.depth.bind(cb, body.ubo(), Desc.ssbo(r.flowParts), sceneDepthTex);
				this.depth.drawIndirect(cb, r.flowArgs, 0L);
			}
		}
		GraphicsProgram.end(cb);
		GraphicsProgram.begin(cb, w, h, this.thickTex.view, new float[]{0, 0, 0, 0}, 0L);
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			if (r.flowParts != null) {
				this.thick.bind(cb, body.ubo(), Desc.ssbo(r.flowParts), sceneDepthTex);
				this.thick.drawIndirect(cb, r.flowArgs, 0L);
			}
		}
		GraphicsProgram.end(cb);
		GraphicsProgram.begin(cb, this.sheetTex.width, this.sheetTex.height, this.sheetTex.view, new float[]{0, 0, 0, 0}, 0L);
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			if (r.flowParts != null) {
				this.sheet.bind(cb, body.ubo(), Desc.ssbo(r.flowParts), sceneDepthTex);
				this.sheet.drawIndirect(cb, r.flowArgs, 0L);
			}
		}
		GraphicsProgram.end(cb);
		Vk.barrier(cb);

		me.skaffy.client.vk.GpuTimer.mark(cb, "height map: splats");
		Desc first = ultra.getFirst().ubo();
		Desc depthSampled = Desc.tex(this.depthTex, this.nearest.handle);
		VkTex[] into = {this.smoothA, this.smoothB, this.smoothA, this.smoothB};
		VkTex[] from = {this.smoothB, this.smoothA, this.smoothB, this.smoothA};
		int[][] axis = {{1, 0, 1}, {0, 1, 0}, {1, 0, 0}, {0, 1, 0}};
		for (int k = 0; k < 4; k++) {
			GraphicsProgram.begin(cb, w, h, into[k].view, new float[]{0, 0, 0, 0}, 0L);
			this.smooth.bind(cb, first, depthSampled, Desc.tex(from[k], this.nearest.handle));
			this.smooth.push(cb, axis[k][0], axis[k][1], axis[k][2]);
			this.smooth.draw(cb, 3, 1);
			GraphicsProgram.end(cb);
			Vk.barrier(cb);
		}

		me.skaffy.client.vk.GpuTimer.mark(cb, "height map: screen smoothing");
		GraphicsProgram.begin(cb, w, h, this.surfN.view, new float[]{0, 0, 0, 0}, this.surfAux.view, new float[]{0, 0, 0, 0}, this.surfZ.view);
		for (WaterRenderer.Body body : ultra) {
			WaterRegion r = body.region();
			if (r.flowColumns != null && r.box != null) {
				int cols = (r.box[3] - r.box[0]) * (r.box[5] - r.box[2]);
				this.surface.bind(cb, body.ubo(), Desc.ssbo(r.flowColumns));
				this.surface.draw(cb, cols * 30, 1);
			}
		}
		GraphicsProgram.end(cb);
		Vk.barrier(cb);

		WaterRegion lightRegion = ultra.getFirst().region();
		GraphicsProgram comp = this.composite(colorFormat);
		GraphicsProgram.begin(cb, w, h, mainColorView, null, mainDepthView);
		comp.bind(cb, first,
			Desc.tex(this.smoothB, this.nearest.handle),
			Desc.tex(this.thickTex, this.nearest.handle),
			Desc.tex(sceneColor, this.linear.handle),
			sceneDepthTex,
			Desc.ssbo(lightRegion.light()),
			Desc.tex(this.surfAux, this.nearest.handle),
			Desc.tex(this.surfN, this.nearest.handle),
			Desc.tex(this.sheetTex, this.linear.handle));
		comp.push(cb, Program.f(WaterSettings.debugWaterLayers ? 1.0F : 0.0F));
		comp.draw(cb, 3, 1);
		GraphicsProgram.end(cb);
		me.skaffy.client.vk.GpuTimer.mark(cb, "height map: surface + composite");
	}

	@Override
	public void close() {
		this.release();
		this.composites.values().forEach(GraphicsProgram::close);
		for (AutoCloseable c : new AutoCloseable[]{this.columns, this.columnsSmooth, this.particles, this.depth, this.thick, this.sheet, this.smooth, this.surface, this.nearest,
			this.linear}) {
			try {
				c.close();
			} catch (Exception ignored) {
			}
		}
	}
}
