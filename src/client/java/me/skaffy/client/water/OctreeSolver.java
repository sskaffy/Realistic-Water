package me.skaffy.client.water;

import me.skaffy.client.vk.ComputeProgram;
import me.skaffy.client.vk.Desc;
import me.skaffy.client.vk.Vk;
import me.skaffy.client.vk.VkBuf;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;

final class OctreeSolver implements AutoCloseable {
	static final int LEVELS = 4;
	private static final long ARGS = 16L;
	private static final long LOCAL_ARGS = 32L;
	private static final int LOCAL_SWEEPS = 15;
	private static final int COARSE_CELLS = 512;
	private static final int MAX_MG_LEVELS = 12;
	private static final int COARSE_SWEEPS = 8;
	private static final int LEAF_SWEEPS = 2;
	private static final float LEAF_DAMPING = 0.7F;
	private static final int ADAPT_GROUPS = 1024;

	private static final class Programs {
		final ComputeProgram ok0;
		final ComputeProgram okl;
		final ComputeProgram list;
		final ComputeProgram args;
		final ComputeProgram init;
		final ComputeProgram matvec;
		final ComputeProgram update;
		final ComputeProgram direction;
		final ComputeProgram reduce;
		final ComputeProgram fill;
		final ComputeProgram scatter;
		final ComputeProgram local;
		final ComputeProgram project;
		final ComputeProgram dot;
		final ComputeProgram mgFlags;
		final ComputeProgram leafPre;
		final ComputeProgram leafPost;
		final ComputeProgram leafProlong;
		final ComputeProgram restrictLeaves;
		final ComputeProgram mgSmooth;
		final ComputeProgram mgRestrict;
		final ComputeProgram mgCoarse;
		final ComputeProgram mgProlong;
		final ComputeProgram adaptCount;
		final ComputeProgram adaptApply;

		Programs() {
			int U = Desc.UBO;
			int S = Desc.SSBO;
			this.ok0 = new ComputeProgram("oct_ok0.comp", U, S, S);
			this.okl = new ComputeProgram("oct_okl.comp", U, S);
			this.list = new ComputeProgram("oct_list.comp", U, S, S, S);
			this.args = new ComputeProgram("oct_args.comp", U, S);
			this.init = new ComputeProgram("oct_init.comp", U, S, S, S, S, S, S, S, S, S);
			this.matvec = new ComputeProgram("oct_matvec.comp", U, S, S, S, S, S, S);
			this.update = new ComputeProgram("oct_update.comp", U, S, S, S, S, S, S, S, S, S, S);
			this.direction = new ComputeProgram("oct_direction.comp", U, S, S, S, S);
			this.reduce = new ComputeProgram("oct_reduce.comp", U, S, S, S);
			this.fill = new ComputeProgram("oct_fill.comp", U, S, S, S);
			this.scatter = new ComputeProgram("oct_scatter.comp", U, S, S, S, S);
			this.local = new ComputeProgram("oct_local.comp", U, S, S, S, S, S, S);
			this.project = new ComputeProgram("oct_project.comp", U, S, S, S, S, S, S, S);
			this.dot = new ComputeProgram("oct_dot.comp", U, S, S, S, S);
			this.mgFlags = new ComputeProgram("omg_flags.comp", U, S, S);
			this.leafPre = new ComputeProgram("omg_leaf_pre.comp", U, S, S, S, S, S);
			this.leafPost = new ComputeProgram("omg_leaf_post.comp", U, S, S, S, S, S, S);
			this.leafProlong = new ComputeProgram("omg_leaf_prolong.comp", U, S, S, S);
			this.restrictLeaves = new ComputeProgram("omg_restrict_leaves.comp", U, S, S, S, S, S, S);
			this.mgSmooth = new ComputeProgram("omg_smooth.comp", U, S, S, S);
			this.mgRestrict = new ComputeProgram("omg_restrict.comp", U, S, S, S);
			this.mgCoarse = new ComputeProgram("omg_coarse.comp", U, S, S, S);
			this.mgProlong = new ComputeProgram("omg_prolong.comp", U, S, S);
			this.adaptCount = new ComputeProgram("oct_adapt_count.comp", U, S, S, S, S, S, S);
			this.adaptApply = new ComputeProgram("oct_adapt_apply.comp", U, S, S, S, S, S, S, S);
		}

		void close() {
			for (ComputeProgram p : new ComputeProgram[]{
				this.ok0, this.okl, this.list, this.args, this.init, this.matvec, this.update, this.direction, this.reduce, this.fill,
				this.scatter, this.local, this.project, this.dot, this.mgFlags, this.leafPre, this.leafPost, this.leafProlong, this.restrictLeaves,
				this.mgSmooth, this.mgRestrict, this.mgCoarse, this.mgProlong, this.adaptCount, this.adaptApply
			}) {
				p.close();
			}
		}
	}

	private static @Nullable Programs shared;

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

	private long capacity;
	private @Nullable VkBuf ok;
	private @Nullable VkBuf x;
	private @Nullable VkBuf r;
	private @Nullable VkBuf z;
	private @Nullable VkBuf p;
	private @Nullable VkBuf q;
	private @Nullable VkBuf list;
	private @Nullable VkBuf partials;
	private @Nullable VkBuf mgType;
	private @Nullable VkBuf mgB;
	private @Nullable VkBuf mgX;
	private @Nullable VkBuf bins;
	private @Nullable VkBuf ords;
	private final VkBuf scalars = VkBuf.device(64, 0);

	static long pyramidCells(int dx, int dy, int dz) {
		long total = 0;
		for (int l = 0; l < LEVELS; l++) {
			int round = (1 << l) - 1;
			total += (long) ((dx + round) >> l) * ((dy + round) >> l) * ((dz + round) >> l);
		}
		return total;
	}

	private static int levelCells(int[] d, int l) {
		int round = (1 << l) - 1;
		return ((d[0] + round) >> l) * ((d[1] + round) >> l) * ((d[2] + round) >> l);
	}

	private void ensure(long cells) {
		if (cells <= this.capacity && this.ok != null) {
			return;
		}
		long cap = Math.max(cells + cells / 4, 4096L);
		long mgCap = cap / 4 + 1024L;
		VkBuf[] fresh = new VkBuf[13];
		try {
			fresh[0] = VkBuf.device((cap / 4 + 16L) * 4L, 0);
			fresh[1] = VkBuf.device((cap / 4 + 16L) * 4L, 0);
			fresh[2] = VkBuf.device(mgCap * 4L, 0);
			fresh[3] = VkBuf.device(mgCap * 4L, 0);
			fresh[4] = VkBuf.device(mgCap * 4L, 0);
			fresh[5] = VkBuf.device(cap * 4L, 0);
			fresh[6] = VkBuf.device(cap * 4L, 0);
			fresh[7] = VkBuf.device(cap * 4L, 0);
			fresh[8] = VkBuf.device(cap * 4L, 0);
			fresh[9] = VkBuf.device(cap * 4L, 0);
			fresh[10] = VkBuf.device(cap * 4L, 0);
			fresh[11] = VkBuf.device((16L + cap) * 4L, VkBuf.INDIRECT);
			fresh[12] = VkBuf.device(ComputeProgram.launched(ComputeProgram.groups(cap, 256)) * 4L + 16L, 0);
		} catch (RuntimeException | Error e) {
			for (VkBuf b : fresh) {
				if (b != null) {
					if (Vk.isRecording()) {
						Vk.destroyLater(b);
					} else {
						b.close();
					}
				}
			}
			throw e;
		}
		for (VkBuf b : new VkBuf[]{this.ok, this.x, this.r, this.z, this.p, this.q, this.list, this.partials, this.mgType, this.mgB, this.mgX,
			this.bins, this.ords}) {
			if (b != null) {
				Vk.destroyLater(b);
			}
		}
		this.bins = fresh[0];
		this.ords = fresh[1];
		this.mgType = fresh[2];
		this.mgB = fresh[3];
		this.mgX = fresh[4];
		this.ok = fresh[5];
		this.x = fresh[6];
		this.r = fresh[7];
		this.z = fresh[8];
		this.p = fresh[9];
		this.q = fresh[10];
		this.list = fresh[11];
		this.partials = fresh[12];
		this.capacity = cap;
	}

	void solve(VkCommandBuffer cb, Desc ubo, VkBuf cellFlags, VkBuf div, VkBuf pressure, int iterations, int[] box, int band, boolean multigrid) {
		int[] d = {box[3] - box[0], box[4] - box[1], box[5] - box[2]};
		if (d[0] <= 0 || d[1] <= 0 || d[2] <= 0) {
			return;
		}
		this.ensure(pyramidCells(d[0], d[1], d[2]));
		Programs pr = programs();
		Desc okD = Desc.ssbo(this.ok);
		Desc flagsD = Desc.ssbo(cellFlags);
		Desc listD = Desc.ssbo(this.list);
		Desc xD = Desc.ssbo(this.x);
		Desc rD = Desc.ssbo(this.r);
		Desc zD = Desc.ssbo(this.z);
		Desc pD = Desc.ssbo(this.p);
		Desc qD = Desc.ssbo(this.q);
		Desc partD = Desc.ssbo(this.partials);
		Desc scalD = Desc.ssbo(this.scalars);
		int boxCells = d[0] * d[1] * d[2];

		this.list.fill(cb, 0L, 64L, 0);
		Vk.barrier(cb);
		pr.ok0.bind(cb, ubo, flagsD, okD);
		pr.ok0.push(cb, Math.max(1, band));
		pr.ok0.dispatch(cb, ComputeProgram.groups(boxCells, 256), 1, 1);
		Vk.barrier(cb);
		for (int l = 1; l < LEVELS; l++) {
			pr.okl.bind(cb, ubo, okD);
			pr.okl.push(cb, l);
			pr.okl.dispatch(cb, ComputeProgram.groups(levelCells(d, l), 256), 1, 1);
			Vk.barrier(cb);
		}
		for (int l = 0; l < LEVELS; l++) {
			pr.list.bind(cb, ubo, okD, flagsD, listD);
			pr.list.push(cb, l);
			pr.list.dispatch(cb, ComputeProgram.groups(levelCells(d, l), 256), 1, 1);
		}
		Vk.barrier(cb);
		pr.args.bind(cb, ubo, listD);
		pr.args.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);

		int mgLevels = multigrid ? this.mgLevels(d) : 0;
		Desc mgTypeD = Desc.ssbo(this.mgType);
		Desc mgBD = Desc.ssbo(this.mgB);
		Desc mgXD = Desc.ssbo(this.mgX);
		for (int k = 1; k <= mgLevels; k++) {
			pr.mgFlags.bind(cb, ubo, flagsD, mgTypeD);
			pr.mgFlags.push(cb, k);
			pr.mgFlags.dispatch(cb, ComputeProgram.groups(levelCells(d, k), 256), 1, 1);
			Vk.barrier(cb);
		}

		pr.init.bind(cb, ubo, okD, flagsD, Desc.ssbo(div), listD, xD, rD, zD, pD, partD);
		pr.init.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
		if (mgLevels > 0) {
			this.vcycle(cb, ubo, pr, d, mgLevels, okD, flagsD, listD, rD, zD, qD, partD, mgTypeD, mgBD, mgXD);
			this.dot(cb, ubo, pr, listD, rD, zD, partD);
			this.reduce(cb, ubo, pr, partD, scalD, listD, 0);
			pr.direction.bind(cb, ubo, listD, zD, pD, scalD);
			pr.direction.dispatchIndirect(cb, this.list, ARGS);
			Vk.barrier(cb);
		} else {
			this.reduce(cb, ubo, pr, partD, scalD, listD, 0);
		}
		for (int it = 0; it < iterations; it++) {
			pr.matvec.bind(cb, ubo, okD, flagsD, listD, pD, qD, partD);
			pr.matvec.dispatchIndirect(cb, this.list, ARGS);
			Vk.barrier(cb);
			this.reduce(cb, ubo, pr, partD, scalD, listD, 1);
			pr.update.bind(cb, ubo, okD, flagsD, listD, xD, rD, zD, pD, qD, scalD, partD);
			pr.update.push(cb, mgLevels > 0 ? 1 : 0);
			pr.update.dispatchIndirect(cb, this.list, ARGS);
			Vk.barrier(cb);
			if (it + 1 == iterations) {
				break;
			}
			if (mgLevels > 0) {
				this.vcycle(cb, ubo, pr, d, mgLevels, okD, flagsD, listD, rD, zD, qD, partD, mgTypeD, mgBD, mgXD);
				this.dot(cb, ubo, pr, listD, rD, zD, partD);
			}
			this.reduce(cb, ubo, pr, partD, scalD, listD, 2);
			{
				pr.direction.bind(cb, ubo, listD, zD, pD, scalD);
				pr.direction.dispatchIndirect(cb, this.list, ARGS);
				Vk.barrier(cb);
			}
		}

		for (int l = 1; l < LEVELS; l++) {
			pr.fill.bind(cb, ubo, okD, flagsD, xD);
			pr.fill.push(cb, l, 0);
			pr.fill.dispatch(cb, ComputeProgram.groups(levelCells(d, l), 256), 1, 1);
			Vk.barrier(cb);
		}
		for (int l = LEVELS - 2; l >= 1; l--) {
			pr.fill.bind(cb, ubo, okD, flagsD, xD);
			pr.fill.push(cb, l, 1);
			pr.fill.dispatch(cb, ComputeProgram.groups(levelCells(d, l), 256), 1, 1);
			Vk.barrier(cb);
		}
		pr.scatter.bind(cb, ubo, okD, flagsD, xD, Desc.ssbo(pressure));
		pr.scatter.dispatch(cb, ComputeProgram.groups(boxCells, 256), 1, 1);
		Vk.barrier(cb);
		pr.local.bind(cb, ubo, okD, flagsD, Desc.ssbo(div), listD, xD, Desc.ssbo(pressure));
		pr.local.push(cb, LOCAL_SWEEPS);
		pr.local.dispatchIndirect(cb, this.list, LOCAL_ARGS);
		Vk.barrier(cb);
	}

	void project(VkCommandBuffer cb, Desc ubo, VkBuf vel, VkBuf cellFlags, VkBuf pressure, VkBuf valid, VkBuf simTileList, long cellArgs) {
		if (this.ok == null) {
			return;
		}
		Programs pr = programs();
		pr.project.bind(cb, ubo, Desc.ssbo(vel), Desc.ssbo(cellFlags), Desc.ssbo(pressure), Desc.ssbo(valid), Desc.ssbo(simTileList),
			Desc.ssbo(this.ok), Desc.ssbo(this.x));
		pr.project.dispatchIndirect(cb, simTileList, cellArgs);
		Vk.barrier(cb);
	}

	private int mgLevels(int[] d) {
		int k = 1;
		while (k < MAX_MG_LEVELS && levelCells(d, k) > COARSE_CELLS) {
			k++;
		}
		return k;
	}

	private void vcycle(VkCommandBuffer cb, Desc ubo, Programs pr, int[] d, int levels, Desc okD, Desc flagsD, Desc listD, Desc rD, Desc zD,
		Desc qD, Desc partD, Desc mgTypeD, Desc mgBD, Desc mgXD) {
		int omega = Float.floatToRawIntBits(LEAF_DAMPING);
		pr.leafPre.bind(cb, ubo, okD, flagsD, listD, rD, zD);
		pr.leafPre.push(cb, omega);
		pr.leafPre.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
		for (int s = 1; s < LEAF_SWEEPS; s++) {
			this.leafSweep(cb, ubo, pr, okD, flagsD, listD, rD, zD, qD, partD, omega);
		}
		pr.matvec.bind(cb, ubo, okD, flagsD, listD, zD, qD, partD);
		pr.matvec.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
		pr.restrictLeaves.bind(cb, ubo, okD, flagsD, rD, qD, mgBD, mgTypeD);
		pr.restrictLeaves.dispatch(cb, ComputeProgram.groups(levelCells(d, 1), 256), 1, 1);
		Vk.barrier(cb);
		for (int k = 1; k < levels; k++) {
			this.smooth(cb, ubo, pr, d, k, 0, true, mgTypeD, mgBD, mgXD);
			this.smooth(cb, ubo, pr, d, k, 1, false, mgTypeD, mgBD, mgXD);
			pr.mgRestrict.bind(cb, ubo, mgTypeD, mgBD, mgXD);
			pr.mgRestrict.push(cb, k);
			pr.mgRestrict.dispatch(cb, ComputeProgram.groups(levelCells(d, k + 1), 256), 1, 1);
			Vk.barrier(cb);
		}
		pr.mgCoarse.bind(cb, ubo, mgTypeD, mgBD, mgXD);
		pr.mgCoarse.push(cb, levels, COARSE_SWEEPS);
		pr.mgCoarse.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
		for (int k = levels - 1; k >= 1; k--) {
			pr.mgProlong.bind(cb, ubo, mgTypeD, mgXD);
			pr.mgProlong.push(cb, k);
			pr.mgProlong.dispatch(cb, ComputeProgram.groups(levelCells(d, k), 256), 1, 1);
			Vk.barrier(cb);
			this.smooth(cb, ubo, pr, d, k, 1, false, mgTypeD, mgBD, mgXD);
			this.smooth(cb, ubo, pr, d, k, 0, false, mgTypeD, mgBD, mgXD);
		}
		pr.leafProlong.bind(cb, ubo, listD, mgXD, zD);
		pr.leafProlong.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
		for (int s = 0; s < LEAF_SWEEPS; s++) {
			this.leafSweep(cb, ubo, pr, okD, flagsD, listD, rD, zD, qD, partD, omega);
		}
	}

	private void leafSweep(VkCommandBuffer cb, Desc ubo, Programs pr, Desc okD, Desc flagsD, Desc listD, Desc rD, Desc zD, Desc qD, Desc partD,
		int omega) {
		pr.matvec.bind(cb, ubo, okD, flagsD, listD, zD, qD, partD);
		pr.matvec.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
		pr.leafPost.bind(cb, ubo, okD, flagsD, listD, rD, qD, zD);
		pr.leafPost.push(cb, omega);
		pr.leafPost.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
	}

	private void smooth(VkCommandBuffer cb, Desc ubo, Programs pr, int[] d, int k, int color, boolean first, Desc mgTypeD, Desc mgBD, Desc mgXD) {
		pr.mgSmooth.bind(cb, ubo, mgTypeD, mgBD, mgXD);
		pr.mgSmooth.push(cb, k, color, first ? 1 : 0);
		pr.mgSmooth.dispatch(cb, ComputeProgram.groups(levelCells(d, k), 256), 1, 1);
		Vk.barrier(cb);
	}

	private void dot(VkCommandBuffer cb, Desc ubo, Programs pr, Desc listD, Desc rD, Desc zD, Desc partD) {
		pr.dot.bind(cb, ubo, listD, rD, zD, partD);
		pr.dot.dispatchIndirect(cb, this.list, ARGS);
		Vk.barrier(cb);
	}

	void adaptParticles(VkCommandBuffer cb, Desc ubo, Desc part0, Desc part1, VkBuf counters, VkBuf cellFlags, int counter, int capacity,
		int seed, int[] box, boolean splitAll) {
		if (this.ok == null || this.bins == null || this.ords == null) {
			return;
		}
		int[] d = {Math.max(1, box[3] - box[0]), Math.max(1, box[4] - box[1]), Math.max(1, box[5] - box[2])};
		long binBytes = splitAll ? 4L : Math.min((1L + levelCells(d, 1)) * 4L, Math.min(this.bins.size, this.ords.size));
		this.bins.fill(cb, 0L, binBytes, 0);
		this.ords.fill(cb, 0L, binBytes, 0);
		Vk.barrier(cb);
		Programs pr = programs();
		pr.adaptCount.bind(cb, ubo, part0, part1, Desc.ssbo(counters), Desc.ssbo(this.ok), Desc.ssbo(cellFlags), Desc.ssbo(this.bins));
		pr.adaptCount.push(cb, counter, capacity, splitAll ? 1 : 0);
		pr.adaptCount.dispatch(cb, ADAPT_GROUPS, 1, 1);
		Vk.barrier(cb);
		pr.adaptApply.bind(cb, ubo, part0, part1, Desc.ssbo(counters), Desc.ssbo(this.ok), Desc.ssbo(cellFlags), Desc.ssbo(this.bins),
			Desc.ssbo(this.ords));
		pr.adaptApply.push(cb, counter, capacity, seed, splitAll ? 1 : 0);
		pr.adaptApply.dispatch(cb, ADAPT_GROUPS, 1, 1);
		Vk.barrier(cb);
	}

	private void reduce(VkCommandBuffer cb, Desc ubo, Programs pr, Desc partD, Desc scalD, Desc listD, int mode) {
		pr.reduce.bind(cb, ubo, partD, scalD, listD);
		pr.reduce.push(cb, mode);
		pr.reduce.dispatch(cb, 1, 1, 1);
		Vk.barrier(cb);
	}

	@Override
	public void close() {
		for (VkBuf b : new VkBuf[]{this.ok, this.x, this.r, this.z, this.p, this.q, this.list, this.partials, this.mgType, this.mgB, this.mgX,
			this.bins, this.ords, this.scalars}) {
			if (b != null) {
				b.close();
			}
		}
	}
}
