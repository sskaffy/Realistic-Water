package me.skaffy.client.vk;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.skaffy.RealisticWater;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkBindSparseInfo;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkFenceCreateInfo;
import org.lwjgl.vulkan.VkMemoryAllocateInfo;
import org.lwjgl.vulkan.VkMemoryRequirements;
import org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties;
import org.lwjgl.vulkan.VkSparseBufferMemoryBindInfo;
import org.lwjgl.vulkan.VkSparseMemoryBind;
import org.lwjgl.vulkan.VkCommandBuffer;

public final class SparseBuf extends VkBuf {
	private static boolean supported;
	private static final long CHUNK_BYTES = 64L * 1024L * 1024L;

	private final long pageSize;
	private final int typeBits;
	private final int pages;
	private final long[] pageMemory;
	private final long[] pageOffset;
	private final BitSet resident = new BitSet();
	private final short[] idle;
	private static final int DROP_AFTER = 30;

	private static final java.util.Set<SparseBuf> LIVE_SPARSE = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	private boolean released;

	private SparseBuf(long handle, long size, long pageSize, int typeBits) {
		super(handle, size);
		LIVE_SPARSE.add(this);
		this.pageSize = pageSize;
		this.typeBits = typeBits;
		this.pages = (int) ((size + pageSize - 1) / pageSize);
		this.pageMemory = new long[this.pages];
		this.pageOffset = new long[this.pages];
		this.idle = new short[this.pages];
	}

	public static void setSupported(boolean on) {
		supported = on;
		RealisticWater.LOGGER.info("Realistic Water: sparse GPU buffers {}", on ? "available (replays can use a sparse water grid)" : "not available");
	}

	public static boolean supported() {
		return supported;
	}

	public static SparseBuf create(long size, int usage) {
		long bytes = Math.max(65536L, (size + 65535L) & ~65535L);
		if (bytes > Vk.maxBufferBytes()) {
			throw new VkOutOfMemory("a sparse GPU buffer of " + bytes / (1024L * 1024L) + " MiB is more than this graphics driver allows in one buffer ("
				+ Vk.maxBufferBytes() / (1024L * 1024L) + " MiB)", true);
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
				.flags(VK10.VK_BUFFER_CREATE_SPARSE_BINDING_BIT | VK10.VK_BUFFER_CREATE_SPARSE_RESIDENCY_BIT)
				.size(bytes)
				.usage(usage | VkBuf.STORAGE | VkBuf.SRC | VkBuf.DST)
				.sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
			LongBuffer out = stack.mallocLong(1);
			Vk.check(VK10.vkCreateBuffer(Vk.vk(), info, null, out), "vkCreateBuffer(sparse " + bytes + ")");
			long handle = out.get(0);
			VkMemoryRequirements req = VkMemoryRequirements.calloc(stack);
			VK10.vkGetBufferMemoryRequirements(Vk.vk(), handle, req);
			return new SparseBuf(handle, bytes, Math.max(req.alignment(), 4096L), req.memoryTypeBits());
		}
	}

	public long pageSize() {
		return this.pageSize;
	}

	public int pageCount() {
		return this.pages;
	}

	public int residentPages() {
		return this.resident.cardinality();
	}

	public void want(BitSet want, Batch batch, List<long[]> fresh) {
		if (this.released) {
			RealisticWater.LOGGER.error("Realistic Water: sparse grid tried to give memory to a buffer that was already freed; skipped");
			return;
		}
		BitSet add = (BitSet) want.clone();
		add.andNot(this.resident);
		BitSet drop = (BitSet) this.resident.clone();
		drop.andNot(want);
		for (int p = want.nextSetBit(0); p >= 0 && p < this.pages; p = want.nextSetBit(p + 1)) {
			this.idle[p] = 0;
		}
		for (int p = drop.nextSetBit(0); p >= 0 && p < this.pages; p = drop.nextSetBit(p + 1)) {
			if (++this.idle[p] < DROP_AFTER) {
				continue;
			}
			this.idle[p] = 0;
			batch.bind(this, p, 0L, 0L);
			Pool.free(this.pageMemory[p], this.pageOffset[p]);
			this.pageMemory[p] = 0L;
			this.resident.clear(p);
		}
		long runStart = -1L;
		long runEnd = -1L;
		for (int p = add.nextSetBit(0); p >= 0 && p < this.pages; p = add.nextSetBit(p + 1)) {
			long[] page = Pool.take(this.typeBits, this.pageSize);
			if (page == null) {
				throw new VkOutOfMemory("no VRAM or system RAM left for sparse water grid pages");
			}
			this.pageMemory[p] = page[0];
			this.pageOffset[p] = page[1];
			this.resident.set(p);
			batch.bind(this, p, page[0], page[1]);
			long from = p * this.pageSize;
			long to = Math.min(this.size, from + this.pageSize);
			if (from == runEnd) {
				runEnd = to;
			} else {
				if (runStart >= 0L) {
					fresh.add(new long[]{runStart, runEnd});
				}
				runStart = from;
				runEnd = to;
			}
		}
		if (runStart >= 0L) {
			fresh.add(new long[]{runStart, runEnd});
		}
	}

	List<long[]> residentRanges(long lo, long hi) {
		List<long[]> out = new ArrayList<>();
		if (hi <= lo) {
			return out;
		}
		int first = (int) (lo / this.pageSize);
		int last = (int) Math.min(this.pages - 1L, (hi - 1) / this.pageSize);
		for (int p = this.resident.nextSetBit(first); p >= 0 && p <= last; ) {
			int end = this.resident.nextClearBit(p);
			long from = Math.max(lo, p * this.pageSize);
			long to = Math.min(hi, Math.min(end, last + 1) * this.pageSize);
			if (to > from) {
				out.add(new long[]{from, to});
			}
			p = this.resident.nextSetBit(end);
		}
		return out;
	}

	void fillResident(VkCommandBuffer cb, long lo, long hi, int value) {
		for (long[] r : this.residentRanges(lo, Math.min(hi, this.size))) {
			VK10.vkCmdFillBuffer(cb, this.handle, r[0], r[1] - r[0], value);
		}
	}

	static void copyResident(VkCommandBuffer cb, VkBuf src, VkBuf dst, long srcOffset, long dstOffset, long length) {
		List<long[]> fromSrc = src instanceof SparseBuf s ? s.residentRanges(srcOffset, srcOffset + length)
			: List.of(new long[]{srcOffset, srcOffset + length});
		if (src instanceof SparseBuf && !(dst instanceof SparseBuf)) {
			long at = srcOffset;
			for (long[] a : fromSrc) {
				if (a[0] > at) {
					VK10.vkCmdFillBuffer(cb, dst.handle, at - srcOffset + dstOffset, a[0] - at, 0);
				}
				at = a[1];
			}
			if (srcOffset + length > at) {
				VK10.vkCmdFillBuffer(cb, dst.handle, at - srcOffset + dstOffset, srcOffset + length - at, 0);
			}
		}
		List<long[]> copies = new ArrayList<>();
		for (long[] a : fromSrc) {
			long d0 = a[0] - srcOffset + dstOffset;
			long d1 = a[1] - srcOffset + dstOffset;
			List<long[]> inDst = dst instanceof SparseBuf d ? d.residentRanges(d0, d1) : List.of(new long[]{d0, d1});
			for (long[] b : inDst) {
				copies.add(new long[]{b[0] - dstOffset + srcOffset, b[0], b[1] - b[0]});
			}
		}
		if (copies.isEmpty()) {
			return;
		}
		org.lwjgl.vulkan.VkBufferCopy.Buffer regions = org.lwjgl.vulkan.VkBufferCopy.calloc(copies.size());
		try {
			for (int i = 0; i < copies.size(); i++) {
				long[] c = copies.get(i);
				regions.get(i).srcOffset(c[0]).dstOffset(c[1]).size(c[2]);
			}
			VK10.vkCmdCopyBuffer(cb, src.handle, dst.handle, regions);
		} finally {
			regions.free();
		}
	}

	public void clear(VkCommandBuffer cb, List<long[]> ranges) {
		for (long[] r : ranges) {
			VK10.vkCmdFillBuffer(cb, this.handle, r[0], r[1] - r[0], 0);
		}
	}

	@Override
	protected void releaseRaw() {
		if (this.released) {
			return;
		}
		this.released = true;
		LIVE_SPARSE.remove(this);
		VK10.vkDestroyBuffer(Vk.vk(), this.handle, null);
		for (int p = this.resident.nextSetBit(0); p >= 0; p = this.resident.nextSetBit(p + 1)) {
			Pool.free(this.pageMemory[p], this.pageOffset[p]);
			this.pageMemory[p] = 0L;
		}
		this.resident.clear();
		Pool.trim();
	}

	public boolean released() {
		return this.released;
	}

	private static boolean memoryInUse(long memory) {
		for (SparseBuf b : LIVE_SPARSE) {
			for (int p = b.resident.nextSetBit(0); p >= 0; p = b.resident.nextSetBit(p + 1)) {
				if (b.pageMemory[p] == memory) {
					return true;
				}
			}
		}
		return false;
	}

	public static String describePool() {
		long resident = 0L;
		for (SparseBuf b : LIVE_SPARSE) {
			resident += b.resident.cardinality();
		}
		long used = 0L;
		for (Pool.Chunk c : Pool.chunks) {
			used += c.total - c.free.size();
		}
		return String.format("sparse pool: %d chunks, %d pages handed out, %d pages resident in %d live sparse buffers", Pool.chunks.size(), used,
			resident, LIVE_SPARSE.size());
	}

	public static long poolDeviceBytes() {
		return Pool.deviceBytes;
	}

	public static long poolHostBytes() {
		return Pool.hostBytes;
	}

	public static final class Batch {
		private final Map<SparseBuf, List<long[]>> binds = new HashMap<>();

		void bind(SparseBuf buf, int page, long memory, long memoryOffset) {
			long offset = page * buf.pageSize;
			long size = Math.min(buf.pageSize, buf.size - offset);
			this.binds.computeIfAbsent(buf, k -> new ArrayList<>()).add(new long[]{offset, size, memory, memoryOffset});
		}

		public boolean isEmpty() {
			return this.binds.isEmpty();
		}

		public void submit() {
			if (this.binds.isEmpty()) {
				return;
			}
			long t0 = System.nanoTime();
			int pages = 0;
			List<Object[]> merged = new ArrayList<>();
			for (Map.Entry<SparseBuf, List<long[]>> e : this.binds.entrySet()) {
				List<long[]> list = e.getValue();
				pages += list.size();
				list.sort((a, b) -> Long.compare(a[0], b[0]));
				long[] cur = null;
				for (long[] x : list) {
					if (cur != null && cur[0] + cur[1] == x[0]
						&& (cur[2] == 0L && x[2] == 0L || cur[2] != 0L && cur[2] == x[2] && cur[3] + cur[1] == x[3])) {
						cur[1] += x[1];
						continue;
					}
					cur = x.clone();
					merged.add(new Object[]{e.getKey(), cur});
				}
			}
			int sent = 0;
			for (int from = 0; from < merged.size(); from += GROUP) {
				List<Object[]> group = merged.subList(from, Math.min(merged.size(), from + GROUP));
				this.send(group);
				sent++;
			}
			double ms = (System.nanoTime() - t0) / 1.0e6;
			if (ms > 50.0 || ++submits <= 3) {
				RealisticWater.LOGGER.info("Realistic Water: sparse grid mapped/unmapped {} pages as {} ranges in {} groups, {} ms",
					pages, merged.size(), sent, String.format("%.1f", ms));
			}
			this.binds.clear();
		}

		private static final int GROUP = 1024;
		private static int submits;

		private void send(List<Object[]> group) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				Map<SparseBuf, List<long[]>> byBuffer = new HashMap<>();
				for (Object[] o : group) {
					byBuffer.computeIfAbsent((SparseBuf) o[0], k -> new ArrayList<>()).add((long[]) o[1]);
				}
				VkSparseBufferMemoryBindInfo.Buffer infos = VkSparseBufferMemoryBindInfo.calloc(byBuffer.size(), stack);
				List<VkSparseMemoryBind.Buffer> keep = new ArrayList<>();
				int i = 0;
				for (Map.Entry<SparseBuf, List<long[]>> e : byBuffer.entrySet()) {
					List<long[]> list = e.getValue();
					VkSparseMemoryBind.Buffer b = VkSparseMemoryBind.calloc(list.size());
					keep.add(b);
					for (int k = 0; k < list.size(); k++) {
						long[] x = list.get(k);
						b.get(k).resourceOffset(x[0]).size(x[1]).memory(x[2]).memoryOffset(x[2] == 0L ? 0L : x[3]).flags(0);
					}
					infos.get(i++).buffer(e.getKey().handle).pBinds(b);
				}
				VkBindSparseInfo.Buffer bind = VkBindSparseInfo.calloc(1, stack).sType$Default().pBufferBinds(infos);
				LongBuffer fence = stack.mallocLong(1);
				Vk.check(VK10.vkCreateFence(Vk.vk(), VkFenceCreateInfo.calloc(stack).sType$Default(), null, fence), "vkCreateFence");
				try {
					Vk.check(VK10.vkQueueBindSparse(Vk.device().graphicsQueue().vkQueue(), bind, fence.get(0)), "vkQueueBindSparse");
					Vk.check(VK10.vkWaitForFences(Vk.vk(), fence, true, Long.MAX_VALUE), "vkWaitForFences");
				} finally {
					VK10.vkDestroyFence(Vk.vk(), fence.get(0), null);
					for (VkSparseMemoryBind.Buffer b : keep) {
						b.free();
					}
				}
			}
		}
	}
	private static final class Pool {
		private static final List<Chunk> chunks = new ArrayList<>();
		static long deviceBytes;
		static long hostBytes;

		private static final class Chunk {
			final long memory;
			final int type;
			final boolean device;
			final long pageSize;
			final ArrayList<Long> free = new ArrayList<>();
			final int total;

			Chunk(long memory, int type, boolean device, long pageSize) {
				this.memory = memory;
				this.type = type;
				this.device = device;
				this.pageSize = pageSize;
				this.total = (int) (CHUNK_BYTES / pageSize);
				for (int i = this.total - 1; i >= 0; i--) {
					this.free.add(i * pageSize);
				}
			}
		}

		static long @org.jspecify.annotations.Nullable [] take(int typeBits, long pageSize) {
			for (Chunk c : chunks) {
				if (c.pageSize == pageSize && (typeBits & (1 << c.type)) != 0 && !c.free.isEmpty()) {
					return new long[]{c.memory, c.free.removeLast()};
				}
			}
			Chunk c = grow(typeBits, pageSize);
			return c == null ? null : new long[]{c.memory, c.free.removeLast()};
		}

		static void free(long memory, long offset) {
			if (memory == 0L) {
				return;
			}
			for (Chunk c : chunks) {
				if (c.memory == memory) {
					if (c.free.contains(offset)) {
						if (doubleFreeLogs++ < 5) {
							RealisticWater.LOGGER.error("Realistic Water: sparse page given back twice (memory {}, offset {}); ignored", memory, offset);
						}
						return;
					}
					c.free.add(offset);
					return;
				}
			}
		}

		private static int doubleFreeLogs;

		static void trim() {
			chunks.removeIf(c -> {
				if (c.free.size() < c.total) {
					return false;
				}
				if (memoryInUse(c.memory)) {
					RealisticWater.LOGGER.error("Realistic Water: sparse chunk looked empty but pages still use it; kept ({})", describePool());
					return false;
				}
				VK10.vkFreeMemory(Vk.vk(), c.memory, null);
				if (c.device) {
					deviceBytes -= CHUNK_BYTES;
				} else {
					hostBytes -= CHUNK_BYTES;
				}
				return true;
			});
		}

		private static @org.jspecify.annotations.Nullable Chunk grow(int typeBits, long pageSize) {
			List<int[]> order = new ArrayList<>();
			try (MemoryStack stack = MemoryStack.stackPush()) {
				VkPhysicalDeviceMemoryProperties props = VkPhysicalDeviceMemoryProperties.calloc(stack);
				VK10.vkGetPhysicalDeviceMemoryProperties(Vk.vk().getPhysicalDevice(), props);
				boolean vramRoom = Vk.vramUsed() + CHUNK_BYTES <= Vk.vramLimitBytes();
				for (int pass = 0; pass < 2; pass++) {
					for (int t = 0; t < props.memoryTypeCount(); t++) {
						if ((typeBits & (1 << t)) == 0) {
							continue;
						}
						int heap = props.memoryTypes(t).heapIndex();
						boolean device = (props.memoryHeaps(heap).flags() & VK10.VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0;
						if (pass == 0 && device && vramRoom || pass == 1 && !device && Vk.systemRamRoom(CHUNK_BYTES)) {
							order.add(new int[]{t, device ? 1 : 0});
						}
					}
				}
				for (int[] o : order) {
					VkMemoryAllocateInfo info = VkMemoryAllocateInfo.calloc(stack).sType$Default().allocationSize(CHUNK_BYTES).memoryTypeIndex(o[0]);
					LongBuffer out = stack.mallocLong(1);
					if (VK10.vkAllocateMemory(Vk.vk(), info, null, out) == VK10.VK_SUCCESS) {
						Chunk c = new Chunk(out.get(0), o[0], o[1] == 1, pageSize);
						chunks.add(c);
						if (c.device) {
							deviceBytes += CHUNK_BYTES;
						} else {
							hostBytes += CHUNK_BYTES;
						}
						return c;
					}
				}
			}
			Vk.logHeaps("no memory left for a sparse grid chunk");
			return null;
		}
	}
}
