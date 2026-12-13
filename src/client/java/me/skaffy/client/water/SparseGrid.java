package me.skaffy.client.water;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import me.skaffy.client.vk.ComputeProgram;
import me.skaffy.client.vk.Desc;
import me.skaffy.client.vk.SparseBuf;
import me.skaffy.client.vk.SplitBuf;
import me.skaffy.client.vk.Vk;
import me.skaffy.client.vk.VkBuf;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;

final class SparseGrid {
	enum Kind { CELL, FACE, FINE, CUBE }

	private record Entry(SparseBuf buf, Kind kind, int elementBytes, int perUnit, long firstElement, boolean solids, long alwaysFromByte) {
	}

	private static final int MARGIN = 16;

	private static @Nullable ComputeProgram rowsProgram;

	final int nx;
	final int ny;
	final int nz;
	private int sub = 1;
	private final List<Entry> entries = new ArrayList<>();
	private final VkBuf rows;
	private final VkBuf rowsReadback;
	private boolean haveRows;
	private boolean ready;
	private final List<Object[]> pendingClears = new ArrayList<>();
	private int solidLo = Integer.MAX_VALUE;
	private int solidHi = Integer.MIN_VALUE;

	SparseGrid(int nx, int ny, int nz) {
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		long count = (long) ny * nz;
		this.rows = VkBuf.device(count * 4L, 0);
		this.rowsReadback = VkBuf.readback(count * 4L);
	}

	static void closePrograms() {
		if (rowsProgram != null) {
			rowsProgram.close();
			rowsProgram = null;
		}
	}

	static boolean wanted(WaterRegion r) {
		return SparseBuf.supported() && WaterSettings.replaySparseGrid && WaterReplay.get().driving() && r.material.isFluidSim()
			&& !r.material.isGranular() && r.ocean == null && r.background == null;
	}

	void subdivision(int s) {
		this.sub = Math.max(1, s);
	}

	VkBuf cells(long bytesPerCell, boolean solids) {
		long count = (long) this.nx * this.ny * this.nz;
		SparseBuf b = SparseBuf.create(count * bytesPerCell, 0);
		this.entries.add(new Entry(b, Kind.CELL, (int) bytesPerCell, 1, 0L, solids, -1L));
		return b;
	}

	VkBuf cellsWithTail(long totalElements) {
		long fine = (long) this.nx * this.ny * this.nz;
		SparseBuf b = SparseBuf.create(totalElements * 4L, 0);
		this.entries.add(new Entry(b, Kind.CELL, 4, 1, 0L, false, fine * 4L));
		return b;
	}

	VkBuf faces(int perFace) {
		long faces = (long) (this.nx + 1) * this.ny * this.nz + (long) this.nx * (this.ny + 1) * this.nz + (long) this.nx * this.ny * (this.nz + 1);
		SparseBuf b = SparseBuf.create(faces * perFace * 4L, 0);
		this.entries.add(new Entry(b, Kind.FACE, 4, perFace, 0L, false, -1L));
		return b;
	}

	SplitBuf facesSplit(int perFace) {
		long faces = (long) (this.nx + 1) * this.ny * this.nz + (long) this.nx * (this.ny + 1) * this.nz + (long) this.nx * this.ny * (this.nz + 1);
		SplitBuf b = SplitBuf.sparse(faces * perFace, 4);
		this.register(b, Kind.FACE, perFace);
		return b;
	}

	SplitBuf fine(long count, boolean cubes) {
		SplitBuf b = SplitBuf.sparse(count, 4);
		this.register(b, cubes ? Kind.CUBE : Kind.FINE, 1);
		return b;
	}

	private void register(SplitBuf b, Kind kind, int perUnit) {
		if (b.lo instanceof SparseBuf lo) {
			this.entries.add(new Entry(lo, kind, 4, perUnit, 0L, false, -1L));
		}
		if (b.isSplit() && b.hi instanceof SparseBuf hi) {
			this.entries.add(new Entry(hi, kind, 4, perUnit, b.split, false, -1L));
		}
	}

	boolean ready() {
		return this.ready;
	}

	void moved() {
		this.haveRows = false;
		this.ready = false;
	}

	void recordRows(VkCommandBuffer cb, Desc ubo, WaterRegion r) {
		if (rowsProgram == null) {
			int U = Desc.UBO;
			int S = Desc.SSBO;
			rowsProgram = new ComputeProgram("sparse_rows.comp", U, S, S, S, S, S);
		}
		this.rows.fill(cb, 0);
		Vk.barrier(cb);
		SplitBuf parts = r.currentParticles();
		rowsProgram.bind(cb, ubo, parts.part0(), parts.part1(), Desc.ssbo(r.counters), r.currentWhitewater().part0(), Desc.ssbo(this.rows));
		rowsProgram.push(cb, WaterRegion.C_FLUID + r.cur, WaterRegion.C_WW + r.wwCur, r.fluidCapacity, r.wwCapacity);
		rowsProgram.dispatch(cb, 4096, 1, 1);
		Vk.barrier(cb);
		this.rows.copyTo(cb, this.rowsReadback, 0L, 0L, this.rows.size);
		this.haveRows = true;
	}

	void update(SparseBuf.Batch batch) {
		if (!this.haveRows) {
			return;
		}
		int count = this.ny * this.nz;
		BitSet active = new BitSet(count);
		this.rowsReadback.invalidate(0L, this.rowsReadback.size);
		IntBuffer data = this.rowsReadback.mapped().asIntBuffer();
		for (int i = 0; i < count; i++) {
			if (data.get(i) != 0) {
				active.set(i);
			}
		}
		BitSet rows = this.dilate(active);
		this.entries.removeIf(e -> e.buf.released());
		for (Entry e : this.entries) {
			BitSet pages = this.pages(e, rows);
			List<long[]> fresh = new ArrayList<>();
			e.buf.want(pages, batch, fresh);
			if (!fresh.isEmpty()) {
				this.pendingClears.add(new Object[]{e.buf, fresh});
				if (e.solids) {
					for (long[] f : fresh) {
						this.solidLo = (int) Math.min(this.solidLo, f[0] / e.elementBytes);
						this.solidHi = (int) Math.max(this.solidHi, Math.min(f[1] / e.elementBytes, (long) this.nx * this.ny * this.nz));
					}
				}
			}
		}
		this.ready = true;
	}

	void recordClears(VkCommandBuffer cb) {
		for (Object[] c : this.pendingClears) {
			@SuppressWarnings("unchecked")
			List<long[]> ranges = (List<long[]>) c[1];
			((SparseBuf) c[0]).clear(cb, ranges);
		}
		this.pendingClears.clear();
	}

	int @Nullable [] takeSolidRange() {
		if (this.solidHi <= this.solidLo) {
			return null;
		}
		int[] r = {this.solidLo, this.solidHi};
		this.solidLo = Integer.MAX_VALUE;
		this.solidHi = Integer.MIN_VALUE;
		return r;
	}

	long residentBytes() {
		long b = 0L;
		for (Entry e : this.entries) {
			b += (long) e.buf.residentPages() * e.buf.pageSize();
		}
		return b;
	}

	long reservedBytes() {
		long b = 0L;
		for (Entry e : this.entries) {
			b += e.buf.size;
		}
		return b;
	}

	void close() {
		this.rows.close();
		this.rowsReadback.close();
	}

	private BitSet dilate(BitSet active) {
		int ny = this.ny;
		int nz = this.nz;
		BitSet alongY = new BitSet(ny * nz);
		for (int z = 0; z < nz; z++) {
			int base = z * ny;
			int last = -1_000_000;
			for (int y = 0; y < ny; y++) {
				if (active.get(base + y)) {
					last = y;
				}
				if (y - last <= MARGIN) {
					alongY.set(base + y);
				}
			}
			last = 1_000_000;
			for (int y = ny - 1; y >= 0; y--) {
				if (active.get(base + y)) {
					last = y;
				}
				if (last - y <= MARGIN) {
					alongY.set(base + y);
				}
			}
		}
		BitSet out = new BitSet(ny * nz);
		for (int y = 0; y < ny; y++) {
			int last = -1_000_000;
			for (int z = 0; z < nz; z++) {
				if (alongY.get(y + z * ny)) {
					last = z;
				}
				if (z - last <= MARGIN) {
					out.set(y + z * ny);
				}
			}
			last = 1_000_000;
			for (int z = nz - 1; z >= 0; z--) {
				if (alongY.get(y + z * ny)) {
					last = z;
				}
				if (last - z <= MARGIN) {
					out.set(y + z * ny);
				}
			}
		}
		return out;
	}

	private BitSet pages(Entry e, BitSet rows) {
		BitSet pages = new BitSet(e.buf.pageCount());
		if (e.alwaysFromByte >= 0L) {
			pages.set((int) (e.alwaysFromByte / e.buf.pageSize()), e.buf.pageCount());
		}
		long unitBytes = (long) e.elementBytes * e.perUnit;
		long nx = this.nx;
		long ny = this.ny;
		long nz = this.nz;
		long s = this.sub;
		for (int row = rows.nextSetBit(0); row >= 0; row = rows.nextSetBit(row + 1)) {
			long y = row % this.ny;
			long z = row / this.ny;
			switch (e.kind) {
				case CELL -> this.mark(pages, e, unitBytes, nx * (y + ny * z), nx);
				case FACE -> {
					long nu = (nx + 1) * ny * nz;
					long nv = nx * (ny + 1) * nz;
					this.mark(pages, e, unitBytes, (nx + 1) * (y + ny * z), nx + 1);
					this.mark(pages, e, unitBytes, nu + nx * (y + (ny + 1) * z), nx);
					this.mark(pages, e, unitBytes, nu + nx * (y + 1 + (ny + 1) * z), nx);
					this.mark(pages, e, unitBytes, nu + nv + nx * (y + ny * z), nx);
					this.mark(pages, e, unitBytes, nu + nv + nx * (y + ny * (z + 1)), nx);
				}
				case FINE -> {
					long fx = nx * s;
					long fy = ny * s;
					for (long fz = z * s; fz < (z + 1) * s; fz++) {
						for (long yy = y * s; yy < (y + 1) * s; yy++) {
							this.mark(pages, e, unitBytes, fx * (yy + fy * fz), fx);
						}
					}
				}
				case CUBE -> {
					long cx = nx * s + 1;
					long cy = ny * s + 1;
					for (long cz = z * s; cz <= (z + 1) * s; cz++) {
						for (long yy = y * s; yy <= (y + 1) * s; yy++) {
							this.mark(pages, e, unitBytes, cx * (yy + cy * cz), cx);
						}
					}
				}
			}
		}
		return pages;
	}

	private void mark(BitSet pages, Entry e, long unitBytes, long first, long count) {
		long from = (first * e.perUnit - e.firstElement) * e.elementBytes;
		long to = ((first + count) * e.perUnit - e.firstElement) * e.elementBytes;
		from = Math.max(from, 0L);
		to = Math.min(to, e.buf.size);
		if (to <= from) {
			return;
		}
		long page = e.buf.pageSize();
		pages.set((int) (from / page), (int) ((to - 1) / page) + 1);
	}
}
