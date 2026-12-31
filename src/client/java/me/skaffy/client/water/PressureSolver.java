package me.skaffy.client.water;

import java.util.ArrayList;
import java.util.List;
import me.skaffy.client.vk.ComputeProgram;
import me.skaffy.client.vk.Desc;
import me.skaffy.client.vk.Vk;
import me.skaffy.client.vk.VkBuf;
import org.lwjgl.vulkan.VkCommandBuffer;

final class PressureSolver implements AutoCloseable {
	private static final int MAX_LEVELS = 14;
	private static final int COARSEST_CELLS = 512;
	private static final long CELL_ARGS = 16L;
	private static final long TILE_ARGS = 32L;
	private static final int RZ0 = 0;
	private static final int PQ = 2;

	private final int levels;
	private final int[][] dims;
	private final int[] offsets;
	private final int fineCells;
	private final int maxPartials;
	private final int[][] box;
	private int partialCount;
	private int partialSlots;

	private final VkBuf mgFlags;
	private final VkBuf mgB;
	private final VkBuf mgX;
	private final VkBuf mgXAlt;
	private final VkBuf zAlt;
	private final VkBuf r;
	private final VkBuf z;
	private final VkBuf p;
	private final VkBuf q;
	private final VkBuf partials;
	private final VkBuf scalars;
	private final VkBuf tileFlags;
	private final VkBuf tileList;
	private int tileCount;

	private final ComputeProgram flags0;
	private final ComputeProgram coarsen;
	private final ComputeProgram smooth;
	private final ComputeProgram restrict;
	private final ComputeProgram prolong;
	private final ComputeProgram cgInit;
	private final ComputeProgram cgApply;
	private final ComputeProgram cgDot;
	private final ComputeProgram cgReduce;
	private final ComputeProgram cgUpdate;
	private final ComputeProgram cgDirection;
	private final ComputeProgram coarse;
	private final ComputeProgram bottom;
	private final ComputeProgram whole;
	private final ComputeProgram pair;
	private final ComputeProgram tileListing;
	private final ComputeProgram tileArgs;
	private int bottomLevel;

	private static final class Programs {
		final ComputeProgram flags0;
		final ComputeProgram coarsen;
		final ComputeProgram smooth;
		final ComputeProgram restrict;
		final ComputeProgram prolong;
		final ComputeProgram cgInit;
		final ComputeProgram cgApply;
		final ComputeProgram cgDot;
		final ComputeProgram cgReduce;
		final ComputeProgram cgUpdate;
		final ComputeProgram cgDirection;
		final ComputeProgram coarse;
		final ComputeProgram bottom;
		final ComputeProgram whole;
		final ComputeProgram pair;
		final ComputeProgram tileListing;
		final ComputeProgram tileArgs;

		Programs() {
			int U = Desc.UBO;
			int S = Desc.SSBO;
			this.flags0 = new ComputeProgram("mg_flags0.comp", U, S, S, S);
			this.coarsen = new ComputeProgram("mg_coarsen.comp", U, S);
			this.smooth = new ComputeProgram("mg_smooth.comp", U, S, S, S);
			this.restrict = new ComputeProgram("mg_restrict.comp", U, S, S, S, S, S);
			this.prolong = new ComputeProgram("mg_prolong.comp", U, S, S, S);
			this.cgInit = new ComputeProgram("cg_init.comp", U, S, S, S, S, S);
			this.cgApply = new ComputeProgram("cg_apply.comp", U, S, S, S, S, S);
			this.cgDot = new ComputeProgram("cg_dot.comp", U, S, S, S, S);
			this.cgReduce = new ComputeProgram("cg_reduce.comp", U, S, S);
			this.cgUpdate = new ComputeProgram("cg_update.comp", U, S, S, S, S, S, S, S);
			this.cgDirection = new ComputeProgram("cg_direction.comp", U, S, S, S, S, S);
			this.coarse = new ComputeProgram("mg_coarse.comp", U, S, S, S);
			this.bottom = new ComputeProgram("mg_bottom.comp", U, S, S, S, S, S);
			this.whole = new ComputeProgram("mg_solve_small.comp", U, S, S, S, S, S, S, S, S, S, S);
			this.pair = new ComputeProgram("mg_pair.comp", U, S, S, S, S, S, S);
			this.tileListing = new ComputeProgram("mg_tile_list.comp", U, S, S);
			this.tileArgs = new ComputeProgram("mg_tile_args.comp", U, S);
		}

		void close() {
			for (ComputeProgram p : new ComputeProgram[]{
				this.flags0, this.coarsen, this.smooth, this.restrict, this.prolong, this.cgInit, this.cgApply, this.cgDot, this.cgReduce,
				this.cgUpdate, this.cgDirection, this.coarse, this.bottom, this.whole, this.pair, this.tileListing, this.tileArgs
			}) {
				p.close();
			}
		}
	}

	private static Programs shared;

	private static Programs programs() {
		if (shared == null) {
			shared = new Programs();
		}
		return shared;
	}

	static void closePrograms() {
		if (shared != null) {
			shared.close();
			shared = null;
		}
	}

	PressureSolver(int nx, int ny, int nz, @org.jspecify.annotations.Nullable SparseGrid sg) {
		this(nx, ny, nz, sg, null);
	}

	private final List<VkBuf> borrowed = new ArrayList<>();
	boolean clearBorrowed = true;

	private VkBuf vector(me.skaffy.client.vk.@org.jspecify.annotations.Nullable ScratchArena arena, long bytes) {
		VkBuf b = arena != null ? arena.take(bytes) : null;
		if (b != null) {
			this.borrowed.add(b);
			return b;
		}
		return VkBuf.device(bytes, 0);
	}

	PressureSolver(int nx, int ny, int nz, @org.jspecify.annotations.Nullable SparseGrid sg,
		me.skaffy.client.vk.@org.jspecify.annotations.Nullable ScratchArena arena) {
		if (sg != null) {
			arena = null;
		}
		List<int[]> dimList = new ArrayList<>();
		int[] d = {nx, ny, nz};
		dimList.add(d);
		while (dimList.size() < MAX_LEVELS && (long) d[0] * d[1] * d[2] > COARSEST_CELLS) {
			d = new int[]{(d[0] + 1) / 2, (d[1] + 1) / 2, (d[2] + 1) / 2};
			dimList.add(d);
		}
		this.levels = dimList.size();
		this.dims = dimList.toArray(new int[0][]);
		this.offsets = new int[this.levels];
		int total = 0;
		for (int l = 0; l < this.levels; l++) {
			this.offsets[l] = total;
			total += this.cells(l);
		}
		this.fineCells = this.cells(0);
		long maxTiles = (long) ((nx + 7) / 8) * ((ny + 7) / 8) * ((nz + 7) / 8);
		this.maxPartials = Math.max(ComputeProgram.launched(ComputeProgram.groups(this.fineCells, 256)),
			ComputeProgram.launched((int) Math.min(Integer.MAX_VALUE / 2, 2L * maxTiles)));
		this.box = new int[this.levels][6];

		try {
			this.mgFlags = sg != null ? sg.cellsWithTail(total) : VkBuf.device(total * 4L, 0);
			this.mgB = sg != null ? sg.cellsWithTail(total) : this.vector(arena, total * 4L);
			this.mgX = sg != null ? sg.cellsWithTail(total) : this.vector(arena, total * 4L);
			this.mgXAlt = sg != null ? sg.cellsWithTail(total) : this.vector(arena, total * 4L);
			this.zAlt = sg != null ? sg.cells(4L, false) : this.vector(arena, this.fineCells * 4L);
			this.r = sg != null ? sg.cells(4L, false) : this.vector(arena, this.fineCells * 4L);
			this.z = sg != null ? sg.cells(4L, false) : this.vector(arena, this.fineCells * 4L);
			this.p = sg != null ? sg.cells(4L, false) : this.vector(arena, this.fineCells * 4L);
			this.q = sg != null ? sg.cells(4L, false) : this.vector(arena, this.fineCells * 4L);
			this.totalCells = total;
			this.nxyz = new int[]{nx, ny, nz};
			this.partials = VkBuf.device(this.maxPartials * 4L, 0);
			this.scalars = VkBuf.device(64, 0);
			this.tileFlags = VkBuf.device(maxTiles * 4L, 0);
			this.tileList = VkBuf.device((16L + maxTiles) * 4L, VkBuf.INDIRECT);
		} catch (RuntimeException | Error e) {
			this.close();
			throw e;
		}

		Programs p = programs();
		this.flags0 = p.flags0;
		this.coarsen = p.coarsen;
		this.smooth = p.smooth;
		this.restrict = p.restrict;
		this.prolong = p.prolong;
		this.cgInit = p.cgInit;
		this.cgApply = p.cgApply;
		this.cgDot = p.cgDot;
		this.cgReduce = p.cgReduce;
		this.cgUpdate = p.cgUpdate;
		this.cgDirection = p.cgDirection;
		this.coarse = p.coarse;
		this.bottom = p.bottom;
		this.whole = p.whole;
		this.pair = p.pair;
		this.tileListing = p.tileListing;
		this.tileArgs = p.tileArgs;
	}

	int levels() {
		return this.levels;
	}

	private int cells(int l) {
		return this.dims[l][0] * this.dims[l][1] * this.dims[l][2];
	}

	private void setBox(int[] box0) {
		for (int l = 0; l < this.levels; l++) {
			int round = (1 << l) - 1;
			for (int a = 0; a < 3; a++) {
				this.box[l][a] = box0[a] >> l;
				this.box[l][3 + a] = Math.min((box0[3 + a] + round) >> l, this.dims[l][a]);
			}
		}
		this.partialCount = ComputeProgram.groups(this.boxCells(0), 256);
		int[] b0 = this.box[0];
		this.tileCount = Math.max(0, (b0[3] - b0[0] + 7) / 8) * Math.max(0, (b0[4] - b0[1] + 7) / 8) * Math.max(0, (b0[5] - b0[2] + 7) / 8);
		this.partialSlots = ComputeProgram.launched(Math.max(1, 2 * this.tileCount));
		this.bottomLevel = this.levels - 1;
		while (this.bottomLevel > 0 && this.boxCells(this.bottomLevel - 1) <= WaterSettings.solverBottomCells) {
			this.bottomLevel--;
		}
	}

	private int boxCells(int l) {
		int[] b = this.box[l];
		return Math.max(0, b[3] - b[0]) * Math.max(0, b[4] - b[1]) * Math.max(0, b[5] - b[2]);
	}

	private int boxGroups(int l) {
		return ComputeProgram.groups(this.boxCells(l), 256);
	}

	private int[] push(int fine, int coarse, int parity, int init) {
		int[] f = this.dims[fine];
		int[] c = this.dims[coarse];
		return new int[]{f[0], f[1], f[2], this.offsets[fine], c[0], c[1], c[2], this.offsets[coarse], parity, init, fine, coarse};
	}

	private VkBuf levelB(int l) {
		return l == 0 ? this.r : this.mgB;
	}

	private VkBuf levelX(int l) {
		return l == 0 ? this.z : this.mgX;
	}

	private void smooth(VkCommandBuffer cb, Desc ubo, int l, int parity, boolean init) {
		this.smooth.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelB(l)), Desc.ssbo(this.levelX(l)));
		this.smooth.push(cb, this.push(l, l, parity, init ? 1 : 0));
		this.smooth.dispatch(cb, this.boxGroups(l), 1, 1);
		Vk.barrier(cb);
	}

	private void smooth(VkCommandBuffer cb, Desc ubo, int l, int parity) {
		this.smooth(cb, ubo, l, parity, false);
	}

	static boolean fuseRestrict = true;

	private void restrict(VkCommandBuffer cb, Desc ubo, int l, boolean smoothNext) {
		smoothNext &= fuseRestrict;
		this.restrict.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelB(l)), Desc.ssbo(this.levelX(l)),
			Desc.ssbo(this.mgB), Desc.ssbo(this.mgX));
		int[] push = java.util.Arrays.copyOf(this.push(l, l + 1, 0, 0), 13);
		push[12] = smoothNext ? 1 : 0;
		this.restrict.push(cb, push);
		this.restrict.dispatch(cb, this.boxGroups(l + 1), 1, 1);
		Vk.barrier(cb);
	}

	private void vcycle(VkCommandBuffer cb, Desc ubo) {
		if (WaterSettings.solverBottomCells > 0) {
			this.vcycleWithBottom(cb, ubo);
			return;
		}
		for (int l = 0; l < this.levels - 1; l++) {
			if (l == 0 || !fuseRestrict) {
				this.smooth(cb, ubo, l, 0, l == 0);
			}
			this.smooth(cb, ubo, l, 1);
			this.restrict(cb, ubo, l, l + 1 < this.levels - 1);
		}
		int coarsest = this.levels - 1;
		int[] push = this.push(coarsest, coarsest, 0, this.levels == 1 ? 1 : 0);
		int[] withSweeps = java.util.Arrays.copyOf(push, 13);
		withSweeps[12] = Math.max(1, WaterSettings.mgCoarseSweeps);
		this.coarse.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelB(coarsest)), Desc.ssbo(this.levelX(coarsest)));
		this.coarse.push(cb, withSweeps);
		this.coarse.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
		for (int l = this.levels - 2; l >= 0; l--) {
			this.prolong.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelX(l)), Desc.ssbo(this.mgX));
			this.prolong.push(cb, this.push(l, l + 1, 0, 0));
			this.prolong.dispatch(cb, this.boxGroups(l), 1, 1);
			Vk.barrier(cb);
			this.smooth(cb, ubo, l, 1);
			this.smooth(cb, ubo, l, 0);
		}
	}

	static boolean fusePairs = true;

	private void pair(VkCommandBuffer cb, Desc ubo, int l, VkBuf in, VkBuf coarse, VkBuf out, int first, boolean init, boolean prolong) {
		int[] b = this.box[l];
		int sx = b[3] - b[0];
		int sy = b[4] - b[1];
		int sz = b[5] - b[2];
		if (sx <= 0 || sy <= 0 || sz <= 0) {
			return;
		}
		int tx = (sx + 7) / 8;
		int ty = (sy + 7) / 8;
		int tz = (sz + 7) / 8;
		int[] push = java.util.Arrays.copyOf(this.push(l, prolong ? l + 1 : l, first, init ? 1 : 0), 16);
		push[12] = prolong ? 1 : 0;
		push[13] = tx;
		push[14] = ty;
		push[15] = l == 0 ? 1 : 0;
		this.pair.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelB(l)), Desc.ssbo(in), Desc.ssbo(coarse), Desc.ssbo(out),
			Desc.ssbo(this.tileList));
		this.pair.push(cb, push);
		if (l == 0) {
			this.pair.dispatchIndirect(cb, this.tileList, TILE_ARGS);
		} else {
			this.pair.dispatch(cb, tx * ty * tz, 1, 1);
		}
		Vk.barrier(cb);
	}

	private void vcycleWithBottomPaired(VkCommandBuffer cb, Desc ubo) {
		int b = this.bottomLevel;
		this.pair(cb, ubo, 0, this.z, this.z, this.zAlt, 0, true, false);
		this.restrictFrom(cb, ubo, 0, this.zAlt, 1 < b);
		for (int l = 1; l < b; l++) {
			this.smooth(cb, ubo, l, 1);
			this.restrictFrom(cb, ubo, l, this.mgX, l + 1 < b);
		}
		this.bottom.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.r), Desc.ssbo(this.z), Desc.ssbo(this.mgB), Desc.ssbo(this.mgX));
		this.bottom.push(cb, b, this.levels, Math.max(1, WaterSettings.mgCoarseSweeps));
		this.bottom.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
		for (int l = b - 1; l >= 0; l--) {
			VkBuf in = l == 0 ? this.zAlt : this.mgX;
			VkBuf coarse = l + 1 == b ? this.mgX : this.mgXAlt;
			VkBuf out = l == 0 ? this.z : this.mgXAlt;
			this.pair(cb, ubo, l, in, coarse, out, 1, false, true);
		}
	}

	private void restrictFrom(VkCommandBuffer cb, Desc ubo, int l, VkBuf fineX, boolean smoothNext) {
		this.restrict.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelB(l)), Desc.ssbo(fineX), Desc.ssbo(this.mgB), Desc.ssbo(this.mgX));
		int[] push = java.util.Arrays.copyOf(this.push(l, l + 1, 0, 0), 13);
		push[12] = smoothNext && fuseRestrict ? 1 : 0;
		this.restrict.push(cb, push);
		this.restrict.dispatch(cb, this.boxGroups(l + 1), 1, 1);
		Vk.barrier(cb);
	}

	private void vcycleWithBottom(VkCommandBuffer cb, Desc ubo) {
		int b = this.bottomLevel;
		if (fusePairs && fuseRestrict && b >= 1) {
			this.vcycleWithBottomPaired(cb, ubo);
			return;
		}
		for (int l = 0; l < b; l++) {
			if (l == 0 || !fuseRestrict) {
				this.smooth(cb, ubo, l, 0, l == 0);
			}
			this.smooth(cb, ubo, l, 1);
			this.restrict(cb, ubo, l, l + 1 < b);
		}
		this.bottom.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.r), Desc.ssbo(this.z), Desc.ssbo(this.mgB), Desc.ssbo(this.mgX));
		this.bottom.push(cb, b, this.levels, Math.max(1, WaterSettings.mgCoarseSweeps));
		this.bottom.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
		for (int l = b - 1; l >= 0; l--) {
			this.prolong.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.levelX(l)), Desc.ssbo(this.mgX));
			this.prolong.push(cb, this.push(l, l + 1, 0, 0));
			this.prolong.dispatch(cb, this.boxGroups(l), 1, 1);
			Vk.barrier(cb);
			this.smooth(cb, ubo, l, 1);
			this.smooth(cb, ubo, l, 0);
		}
	}

	private void reduce(VkCommandBuffer cb, Desc ubo, int slot) {
		this.cgReduce.bind(cb, ubo, Desc.ssbo(this.partials), Desc.ssbo(this.scalars));
		this.cgReduce.push(cb, this.partialSlots, slot);
		this.cgReduce.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
	}

	private final int totalCells;
	private final int[] nxyz;
	private static final int CLEAR_MARGIN = 8;

	private void clearBorrowedNow(VkCommandBuffer cb, int[] box0) {
		int nx = this.nxyz[0];
		int ny = this.nxyz[1];
		int nz = this.nxyz[2];
		int x0 = Math.max(0, box0[0] - CLEAR_MARGIN);
		int y0 = Math.max(0, box0[1] - CLEAR_MARGIN);
		int z0 = Math.max(0, box0[2] - CLEAR_MARGIN);
		int x1 = Math.min(nx, box0[3] + CLEAR_MARGIN);
		int y1 = Math.min(ny, box0[4] + CLEAR_MARGIN);
		int z1 = Math.min(nz, box0[5] + CLEAR_MARGIN);
		if (x1 <= x0 || y1 <= y0 || z1 <= z0) {
			return;
		}
		long first = x0 + (long) nx * (y0 + (long) ny * z0);
		long last = (x1 - 1) + (long) nx * ((y1 - 1) + (long) ny * (z1 - 1));
		long from = first * 4L;
		long bytes = (last + 1 - first) * 4L;
		for (VkBuf v : this.borrowed) {
			v.fill(cb, from, Math.min(bytes, v.size - from), 0);
			if (v.size > this.fineCells * 4L + 16L) {
				long coarse = this.fineCells * 4L;
				v.fill(cb, coarse, Math.min(v.size, this.totalCells * 4L) - coarse, 0);
			}
		}
	}

	void solve(VkCommandBuffer cb, Desc ubo, VkBuf cellFlags, VkBuf b, VkBuf x, int iterations, int[] activeBox) {
		this.setBox(activeBox);
		if (this.clearBorrowed && !this.borrowed.isEmpty()) {
			this.clearBorrowedNow(cb, activeBox);
			Vk.barrier(cb);
		}
		this.clearBorrowed = false;
		if (this.boxCells(0) <= WaterSettings.solverSmallCells) {
			this.whole.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.r), Desc.ssbo(this.z), Desc.ssbo(this.mgB), Desc.ssbo(this.mgX),
				Desc.ssbo(cellFlags), Desc.ssbo(b), Desc.ssbo(x), Desc.ssbo(this.p), Desc.ssbo(this.q));
			this.whole.push(cb, this.levels, iterations, Math.max(1, WaterSettings.mgCoarseSweeps));
			this.whole.dispatch(cb, 1, 1, 1);
			Vk.barrier(cb);
			return;
		}
		int groups = this.partialCount;
		this.tileFlags.fill(cb, 0L, Math.max(1, this.tileCount) * 4L, 0);
		this.tileList.fill(cb, 0L, 64L, 0);
		this.partials.fill(cb, 0);
		Vk.barrier(cb);
		this.flags0.bind(cb, ubo, Desc.ssbo(cellFlags), Desc.ssbo(this.mgFlags), Desc.ssbo(this.tileFlags));
		this.flags0.dispatch(cb, groups, 1, 1);
		Vk.barrier(cb);
		this.tileListing.bind(cb, ubo, Desc.ssbo(this.tileFlags), Desc.ssbo(this.tileList));
		this.tileListing.push(cb, this.tileCount);
		this.tileListing.dispatch(cb, ComputeProgram.groups(this.tileCount, 256), 1, 1);
		Vk.barrier(cb);
		this.tileArgs.bind(cb, ubo, Desc.ssbo(this.tileList));
		this.tileArgs.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
		for (int l = 0; l < this.levels - 1; l++) {
			this.coarsen.bind(cb, ubo, Desc.ssbo(this.mgFlags));
			this.coarsen.push(cb, this.push(l, l + 1, 0, 0));
			this.coarsen.dispatch(cb, this.boxGroups(l + 1), 1, 1);
			Vk.barrier(cb);
		}

		this.cgInit.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(b), Desc.ssbo(x), Desc.ssbo(this.r), Desc.ssbo(this.tileList));
		this.cgInit.push(cb, this.push(0, 0, 0, 0));
		this.cgInit.dispatchIndirect(cb, this.tileList, CELL_ARGS);
		Vk.barrier(cb);

		boolean fused = fuseReductions && this.partialSlots <= FUSE_PARTIALS;
		this.vcycle(cb, ubo);
		int rz = RZ0;
		this.dot(cb, ubo, this.r, this.z, rz, fused);
		this.direction(cb, ubo, true, rz, 0, fused);

		for (int k = 0; k < iterations; k++) {
			this.cgApply.bind(cb, ubo, Desc.ssbo(this.mgFlags), Desc.ssbo(this.p), Desc.ssbo(this.q), Desc.ssbo(this.partials), Desc.ssbo(this.tileList));
			this.cgApply.push(cb, this.push(0, 0, 0, 0));
			this.cgApply.dispatchIndirect(cb, this.tileList, CELL_ARGS);
			Vk.barrier(cb);
			if (!fused) {
				this.reduce(cb, ubo, PQ);
			}

			this.cgUpdate.bind(cb, ubo, Desc.ssbo(this.scalars), Desc.ssbo(this.p), Desc.ssbo(this.q), Desc.ssbo(x), Desc.ssbo(this.r),
				Desc.ssbo(this.partials), Desc.ssbo(this.tileList));
			this.cgUpdate.push(cb, rz, PQ, fused ? 1 : 0, this.partialSlots);
			this.cgUpdate.dispatchIndirect(cb, this.tileList, CELL_ARGS);
			Vk.barrier(cb);
			if (k == iterations - 1) {
				break;
			}

			this.vcycle(cb, ubo);
			int next = 1 - rz;
			this.dot(cb, ubo, this.r, this.z, next, fused);
			this.direction(cb, ubo, false, next, rz, fused);
			rz = next;
		}
	}

	static boolean fuseReductions = true;

	private static final int FUSE_PARTIALS = 1024;

	private void dot(VkCommandBuffer cb, Desc ubo, VkBuf a, VkBuf b, int slot, boolean fused) {
		this.cgDot.bind(cb, ubo, Desc.ssbo(a), Desc.ssbo(b), Desc.ssbo(this.partials), Desc.ssbo(this.tileList));
		this.cgDot.dispatchIndirect(cb, this.tileList, CELL_ARGS);
		Vk.barrier(cb);
		if (!fused) {
			this.reduce(cb, ubo, slot);
		}
	}

	private void direction(VkCommandBuffer cb, Desc ubo, boolean first, int fresh, int old, boolean fused) {
		this.cgDirection.bind(cb, ubo, Desc.ssbo(this.scalars), Desc.ssbo(this.z), Desc.ssbo(this.p), Desc.ssbo(this.partials), Desc.ssbo(this.tileList));
		this.cgDirection.push(cb, first ? 1 : 0, fresh, old, fused ? 1 : 0, this.partialSlots);
		this.cgDirection.dispatchIndirect(cb, this.tileList, CELL_ARGS);
		Vk.barrier(cb);
	}

	@Override
	public void close() {
		for (AutoCloseable c : new AutoCloseable[]{
			this.mgFlags, this.mgB, this.mgX, this.mgXAlt, this.zAlt, this.r, this.z, this.p, this.q, this.partials, this.scalars,
			this.tileFlags, this.tileList
		}) {
			if (c == null) {
				continue;
			}
			try {
				c.close();
			} catch (Exception ignored) {
			}
		}
	}
}
