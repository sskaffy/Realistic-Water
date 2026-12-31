package me.skaffy.client.vk;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.util.vma.VmaAllocationInfo;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;

public class VkBuf implements AutoCloseable {
	public static final int STORAGE = VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
	public static final int UNIFORM = VK10.VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT;
	public static final int INDIRECT = VK10.VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT;
	public static final int SRC = VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
	public static final int DST = VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT;
	public static final int VERTEX = VK10.VK_BUFFER_USAGE_VERTEX_BUFFER_BIT;

	public final long handle;
	public final long allocation;
	public final long size;
	private final @Nullable ByteBuffer mapped;
	private boolean closed;

	private VkBuf(long size, int usage, int memoryUsage, int flags) {
		this(size, usage, memoryUsage, flags, ~0);
	}

	private VkBuf(long size, int usage, int memoryUsage, int flags, int typeBits) {
		this.size = size;
		long max = Vk.maxBufferBytes();
		if (size > max) {
			throw new VkOutOfMemory("a GPU buffer of " + size / (1024L * 1024L) + " MiB is more than this graphics driver allows in one buffer ("
				+ max / (1024L * 1024L) + " MiB)", true);
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
				.size(size)
				.usage(usage)
				.sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
			VmaAllocationCreateInfo alloc = VmaAllocationCreateInfo.calloc(stack).usage(memoryUsage).flags(flags).memoryTypeBits(typeBits);
			LongBuffer pBuffer = stack.mallocLong(1);
			PointerBuffer pAlloc = stack.mallocPointer(1);
			VmaAllocationInfo allocInfo = VmaAllocationInfo.calloc(stack);
			Vk.check(Vma.vmaCreateBuffer(Vk.vma(), info, alloc, pBuffer, pAlloc, allocInfo), "vmaCreateBuffer(" + size + ")");
			this.handle = pBuffer.get(0);
			this.allocation = pAlloc.get(0);
			long ptr = allocInfo.pMappedData();
			this.mapped = ptr != 0L ? MemoryUtil.memByteBuffer(ptr, (int) size) : null;
		}
		LIVE.put(this, ownerLabel());
	}

	private static final java.util.Map<VkBuf, String> LIVE = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Set<VkBuf> PENDING = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static final StackWalker WALKER = StackWalker.getInstance();

	private static String ownerLabel() {
		return WALKER.walk(frames -> frames.filter(f -> !f.getClassName().startsWith("me.skaffy.client.vk."))
			.findFirst()
			.map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber())
			.orElse("?"));
	}

	static void markPending(VkBuf buf) {
		if (!buf.closed) {
			PENDING.add(buf);
		}
	}

	public static String describeOwners(int n) {
		long mib = 1024L * 1024L;
		java.util.Map<String, long[]> by = new java.util.HashMap<>();
		long total = 0L;
		long pending = 0L;
		for (java.util.Map.Entry<VkBuf, String> e : LIVE.entrySet()) {
			long s = e.getKey().size;
			total += s;
			if (PENDING.contains(e.getKey())) {
				pending += s;
			}
			long[] v = by.computeIfAbsent(e.getValue(), k -> new long[2]);
			v[0] += s;
			v[1]++;
		}
		StringBuilder out = new StringBuilder(String.format("our GPU buffers %d MiB in %d buffers (%d MiB only waiting to be freed); biggest: ",
			total / mib, LIVE.size(), pending / mib));
		by.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(n)
			.forEach(e -> out.append(String.format("%s %d MiB (%d), ", e.getKey(), e.getValue()[0] / mib, e.getValue()[1])));
		return out.toString();
	}

	public static VkBuf deviceCold(long size, int usage) {
		if (!Vk.vramOnly) {
			return device(size, usage);
		}
		long bytes = align(size);
		VkBuf buf = inSystemRam(bytes, usage | STORAGE | SRC | DST,
			new VkOutOfMemory("no system RAM for a " + bytes / (1024L * 1024L) + " MiB rarely-used GPU buffer"));
		Vk.queueZero(buf);
		return buf;
	}

	public static VkBuf device(long size, int usage) {
		long bytes = align(size);
		int flags = usage | STORAGE | SRC | DST;
		int bits = Vk.allowedTypeBits(bytes);
		if (bits != ~0 && !Vk.isRecording() && Vk.hasReclaimableDeferred()) {
			Vk.reclaimUnusedDeferred();
			bits = Vk.allowedTypeBits(bytes);
		}
		if (Vk.vramOnly) {
			if (bits != ~0) {
				Vk.logHeaps("fast mode: VRAM is full, not putting a " + bytes / (1024L * 1024L) + " MiB GPU buffer in system RAM");
				throw new VkOutOfMemory("VRAM is full (replay fast mode keeps the water out of system RAM)");
			}
			VkBuf buf;
			try {
				buf = new VkBuf(bytes, flags, Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE, 0, Vk.vramTypeBits());
			} catch (VkOutOfMemory e) {
				if (e.tooLarge || Vk.isRecording() || !Vk.hasReclaimableDeferred()) {
					throw e;
				}
				Vk.reclaimUnusedDeferred();
				buf = new VkBuf(bytes, flags, Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE, 0, Vk.vramTypeBits());
			}
			Vk.queueZero(buf);
			return buf;
		}
		if (bits != ~0 && !Vk.systemRamRoom(bytes)) {
			Vk.logHeaps("keeping the last of the PC's RAM free instead of a " + bytes / (1024L * 1024L) + " MiB GPU buffer");
			throw new VkOutOfMemory("no VRAM under the limit and no spare system RAM for " + bytes / (1024L * 1024L) + " MiB");
		}
		VkBuf buf;
		try {
			buf = new VkBuf(bytes, flags, Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE, 0, bits);
		} catch (VkOutOfMemory e) {
			if (e.tooLarge) {
				throw e;
			}
			if (!Vk.isRecording() && Vk.hasReclaimableDeferred()) {
				Vk.reclaimUnusedDeferred();
				bits = Vk.allowedTypeBits(bytes);
				try {
					buf = new VkBuf(bytes, flags, Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE, 0, bits);
				} catch (VkOutOfMemory again) {
					if (again.tooLarge) {
						throw again;
					}
					buf = inSystemRam(bytes, flags, again);
				}
			} else {
				buf = inSystemRam(bytes, flags, e);
			}
		}
		Vk.queueZero(buf);
		return buf;
	}

	private static VkBuf inSystemRam(long bytes, int usage, VkOutOfMemory first) {
		if (!Vk.systemRamRoom(bytes)) {
			Vk.logHeaps("keeping the last of the PC's RAM free instead of a " + bytes / (1024L * 1024L) + " MiB GPU buffer");
			throw first;
		}
		VkOutOfMemory last = first;
		for (int type : Vk.systemTypes()) {
			try {
				return new VkBuf(bytes, usage, Vma.VMA_MEMORY_USAGE_UNKNOWN, Vma.VMA_ALLOCATION_CREATE_DEDICATED_MEMORY_BIT, 1 << type);
			} catch (VkOutOfMemory e) {
				last = e;
			} catch (VkDeviceLost e) {
				throw e;
			} catch (IllegalStateException e) {
			}
		}
		Vk.logHeaps("no VRAM or system RAM left for a " + bytes / (1024L * 1024L) + " MiB GPU buffer");
		throw last;
	}

	public static VkBuf upload(long size, int usage) {
		return hostVisible(align(size), usage | SRC, Vma.VMA_ALLOCATION_CREATE_MAPPED_BIT | Vma.VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT);
	}

	public static VkBuf readback(long size) {
		return hostVisible(align(size), DST, Vma.VMA_ALLOCATION_CREATE_MAPPED_BIT | Vma.VMA_ALLOCATION_CREATE_HOST_ACCESS_RANDOM_BIT);
	}

	private static VkBuf hostVisible(long bytes, int usage, int flags) {
		try {
			return new VkBuf(bytes, usage, Vma.VMA_MEMORY_USAGE_AUTO_PREFER_HOST, flags);
		} catch (VkOutOfMemory e) {
			if (e.tooLarge) {
				throw e;
			}
			VkOutOfMemory last = e;
			if (!Vk.isRecording() && Vk.hasReclaimableDeferred()) {
				Vk.reclaimUnusedDeferred();
				try {
					return new VkBuf(bytes, usage, Vma.VMA_MEMORY_USAGE_AUTO_PREFER_HOST, flags);
				} catch (VkOutOfMemory again) {
					if (again.tooLarge) {
						throw again;
					}
					last = again;
				}
			}
			for (int type : Vk.systemTypes()) {
				try {
					return new VkBuf(bytes, usage, Vma.VMA_MEMORY_USAGE_UNKNOWN, flags | Vma.VMA_ALLOCATION_CREATE_DEDICATED_MEMORY_BIT, 1 << type);
				} catch (VkOutOfMemory again) {
					last = again;
				} catch (VkDeviceLost lost) {
					throw lost;
				} catch (IllegalStateException notThisType) {
				}
			}
			try {
				return new VkBuf(bytes, usage, Vma.VMA_MEMORY_USAGE_AUTO, flags);
			} catch (VkOutOfMemory again) {
				Vk.logHeaps("no memory left for a " + bytes / (1024L * 1024L) + " MiB staging buffer");
				throw again;
			}
		}
	}

	private static long align(long size) {
		return Math.max(16L, (size + 15L) & ~15L);
	}

	public ByteBuffer mapped() {
		if (this.mapped == null) {
			throw new IllegalStateException("Buffer is not host visible");
		}
		return this.mapped;
	}

	public void flush(long offset, long length) {
		Vma.vmaFlushAllocation(Vk.vma(), this.allocation, offset, length);
	}

	public void invalidate(long offset, long length) {
		Vma.vmaInvalidateAllocation(Vk.vma(), this.allocation, offset, length);
	}

	private static void noteSize(VkCommandBuffer cb, String what, long bytes) {
		if (SplitSubmit.active()) {
			SplitSubmit.noteProgram(cb, sizeLabel(what, bytes));
		}
	}

	private static String sizeLabel(String what, long bytes) {
		return bytes < (1L << 20) ? what + " < 1 MiB" : String.format("%s %d MiB", what, bytes >> 20);
	}

	public void fill(VkCommandBuffer cb, long offset, long length, int value) {
		noteSize(cb, "fill", length);
		if (this instanceof SparseBuf sparse) {
			sparse.fillResident(cb, offset, offset + length, value);
			return;
		}
		VK10.vkCmdFillBuffer(cb, this.handle, offset, length, value);
	}

	public void fill(VkCommandBuffer cb, int value) {
		noteSize(cb, "fill whole", this.size);
		if (this instanceof SparseBuf sparse) {
			sparse.fillResident(cb, 0L, this.size, value);
			return;
		}
		VK10.vkCmdFillBuffer(cb, this.handle, 0L, VK10.VK_WHOLE_SIZE, value);
	}

	public void copyTo(VkCommandBuffer cb, VkBuf dst, long srcOffset, long dstOffset, long length) {
		noteSize(cb, "copy", length);
		if (this instanceof SparseBuf || dst instanceof SparseBuf) {
			SparseBuf.copyResident(cb, this, dst, srcOffset, dstOffset, length);
			return;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferCopy.Buffer region = VkBufferCopy.calloc(1, stack).srcOffset(srcOffset).dstOffset(dstOffset).size(length);
			VK10.vkCmdCopyBuffer(cb, this.handle, dst.handle, region);
		}
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			LIVE.remove(this);
			PENDING.remove(this);
			Vk.forget(this);
			if (this.allocation != 0L) {
				Vma.vmaDestroyBuffer(Vk.vma(), this.handle, this.allocation);
			} else {
				this.releaseRaw();
			}
		}
	}

	public static VkBuf alias(VkBuf parent, long offset, long size) {
		if (parent.allocation == 0L || parent.closed) {
			throw new IllegalArgumentException("alias of a buffer without its own memory");
		}
		long bytes = align(size);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
				.size(bytes)
				.usage(STORAGE | SRC | DST)
				.sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
			LongBuffer out = stack.mallocLong(1);
			Vk.check(VK10.vkCreateBuffer(Vk.vk(), info, null, out), "vkCreateBuffer(alias " + bytes + ")");
			long handle = out.get(0);
			org.lwjgl.vulkan.VkMemoryRequirements req = org.lwjgl.vulkan.VkMemoryRequirements.calloc(stack);
			VK10.vkGetBufferMemoryRequirements(Vk.vk(), handle, req);
			VmaAllocationInfo ai = VmaAllocationInfo.calloc(stack);
			Vma.vmaGetAllocationInfo(Vk.vma(), parent.allocation, ai);
			if (offset < 0L || offset % Math.max(1L, req.alignment()) != 0L || offset + req.size() > ai.size()
				|| (req.memoryTypeBits() & (1 << ai.memoryType())) == 0) {
				VK10.vkDestroyBuffer(Vk.vk(), handle, null);
				throw new IllegalArgumentException("alias doesn't fit its parent (offset " + offset + ", size " + req.size() + ", alignment "
					+ req.alignment() + ", parent " + ai.size() + ")");
			}
			int r = VK10.vkBindBufferMemory(Vk.vk(), handle, ai.deviceMemory(), ai.offset() + offset);
			if (r != VK10.VK_SUCCESS) {
				VK10.vkDestroyBuffer(Vk.vk(), handle, null);
				throw new IllegalArgumentException("vkBindBufferMemory(alias) failed: " + r);
			}
			return new VkBuf(handle, bytes) {
				@Override
				protected void releaseRaw() {
					VK10.vkDestroyBuffer(Vk.vk(), this.handle, null);
				}
			};
		}
	}

	public boolean ownsMemory() {
		return this.allocation != 0L && !this.closed;
	}

	protected VkBuf(long handle, long size) {
		this.handle = handle;
		this.allocation = 0L;
		this.size = size;
		this.mapped = null;
	}

	protected void releaseRaw() {
	}
}
