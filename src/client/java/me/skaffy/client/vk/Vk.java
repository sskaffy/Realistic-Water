package me.skaffy.client.vk;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import me.skaffy.client.mixin.FrontendGpuDeviceAccessor;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkMemoryBarrier;

public final class Vk {
	public static final int STAGE_ALL = 0x00010000;
	public static final int ACCESS_READ_WRITE = 0x00008000 | 0x00010000;
	public static final int FRAME_RING = 3;

	private static @Nullable VulkanDevice device;
	private static final List<VkTex> pendingTransitions = new ArrayList<>();
	private static final List<VkBuf> pendingZero = new ArrayList<>();
	private static @Nullable VkCommandBuffer recording;
	private static final ArrayDeque<Deferred> deferred = new ArrayDeque<>();
	private static long frame;

	private record Deferred(long releaseFrame, long queuedFrame, boolean inRecording, AutoCloseable resource) {
	}

	private Vk() {
	}

	public static @Nullable VulkanDevice tryDevice() {
		if (device != null) {
			return device;
		}
		GpuDevice gpu = RenderSystem.getDevice();
		if (gpu instanceof FrontendGpuDevice frontend) {
			GpuDeviceBackend backend = ((FrontendGpuDeviceAccessor) frontend).realisticWater$getBackend();
			if (backend instanceof VulkanDevice vulkan) {
				device = vulkan;
			}
		}
		return device;
	}

	public static VulkanDevice device() {
		VulkanDevice d = tryDevice();
		if (d == null) {
			throw new IllegalStateException("Realistic Water needs the Vulkan graphics backend");
		}
		return d;
	}

	public static VkDevice vk() {
		return device().vkDevice();
	}

	public static long vma() {
		return device().vma();
	}

	private static int systemTypeBits = -1;
	private static int deviceHeapBits;
	private static boolean spillLogged;

	public static boolean vramOnly;

	public static int vramTypeBits() {
		int sys = systemTypeBits();
		return sys == 0 ? ~0 : ~sys;
	}

	public static int allowedTypeBits(long size) {
		long limit = vramLimitBytes();
		float gb = limit / (1024.0F * 1024.0F * 1024.0F);
		long used = vramUsed();
		if (used < 0L || used + size <= limit) {
			return ~0;
		}
		int bits = systemTypeBits();
		if (bits == 0) {
			return ~0;
		}
		if (!spillLogged) {
			spillLogged = true;
			me.skaffy.RealisticWater.LOGGER.info("Realistic Water: {} MiB of dedicated VRAM in use (limit {} GiB), new GPU buffers go to system RAM",
				used / (1024L * 1024L), gb);
		}
		return bits;
	}

	private static final long SYSTEM_RESERVE = 2L * 1024L * 1024L * 1024L;

	public static boolean systemRamRoom(long bytes) {
		if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
			long free = os.getFreeMemorySize();
			long commit = os.getFreeSwapSpaceSize();
			return free - bytes >= SYSTEM_RESERVE && commit - bytes >= SYSTEM_RESERVE && systemHeapRoom(bytes);
		}
		return systemHeapRoom(bytes);
	}

	private static long autoVramLimit = -1L;

	public static long vramLimitBytes() {
		long limit = configuredVramLimit();
		long budget = realVramBudget();
		return budget > 0L ? Math.min(limit, budget) : limit;
	}

	public static volatile boolean realBudget;

	private static final long BUDGET_HEADROOM = 384L * 1024L * 1024L;

	public static long realVramBudget() {
		if (!realBudget || device == null) {
			return -1L;
		}
		systemTypeBits();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.util.vma.VmaBudget.Buffer budgets = org.lwjgl.util.vma.VmaBudget.calloc(32, stack);
			org.lwjgl.util.vma.Vma.vmaGetHeapBudgets(vma(), budgets);
			long budget = 0L;
			for (int h = 0; h < 32; h++) {
				if ((deviceHeapBits & (1 << h)) != 0) {
					budget = Math.max(budget, budgets.get(h).budget());
				}
			}
			return budget > 0L ? Math.max(0L, budget - BUDGET_HEADROOM) : -1L;
		} catch (RuntimeException e) {
			return -1L;
		}
	}

	public static boolean systemHeapRoom(long bytes) {
		if (!realBudget || device == null) {
			return true;
		}
		systemTypeBits();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties props = org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(vk().getPhysicalDevice(), props);
			org.lwjgl.util.vma.VmaBudget.Buffer budgets = org.lwjgl.util.vma.VmaBudget.calloc(32, stack);
			org.lwjgl.util.vma.Vma.vmaGetHeapBudgets(vma(), budgets);
			for (int h = 0; h < props.memoryHeapCount(); h++) {
				if ((deviceHeapBits & (1 << h)) == 0) {
					org.lwjgl.util.vma.VmaBudget b = budgets.get(h);
					return b.usage() + bytes + BUDGET_HEADROOM <= b.budget();
				}
			}
		} catch (RuntimeException ignored) {
		}
		return true;
	}

	private static long configuredVramLimit() {
		float gb = me.skaffy.client.water.WaterSettings.vramLimitGb;
		if (gb > 0.0F) {
			return (long) (gb * 1024.0 * 1024.0 * 1024.0);
		}
		if (autoVramLimit < 0L) {
			long vram = 0L;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties props = org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties.calloc(stack);
				VK10.vkGetPhysicalDeviceMemoryProperties(vk().getPhysicalDevice(), props);
				for (int h = 0; h < props.memoryHeapCount(); h++) {
					if ((props.memoryHeaps(h).flags() & VK10.VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0) {
						vram = Math.max(vram, props.memoryHeaps(h).size());
					}
				}
			} catch (RuntimeException ignored) {
			}
			long gib = 1024L * 1024L * 1024L;
			autoVramLimit = vram <= 0L ? Long.MAX_VALUE : Math.max(vram / 2, Math.min(vram * 9 / 10, vram - gib));
			me.skaffy.RealisticWater.LOGGER.info("Realistic Water: {} MiB of VRAM, water uses up to {} MiB of it before spilling into RAM",
				vram / (1024L * 1024L), autoVramLimit == Long.MAX_VALUE ? -1L : autoVramLimit / (1024L * 1024L));
		}
		return autoVramLimit;
	}

	public static int systemTypeBits() {
		if (systemTypeBits >= 0) {
			return systemTypeBits;
		}
		int bits = 0;
		int heaps = 0;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties props = org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(vk().getPhysicalDevice(), props);
			for (int h = 0; h < props.memoryHeapCount(); h++) {
				if ((props.memoryHeaps(h).flags() & VK10.VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0) {
					heaps |= 1 << h;
				}
			}
			for (int t = 0; t < props.memoryTypeCount(); t++) {
				if ((heaps & (1 << props.memoryTypes(t).heapIndex())) == 0) {
					bits |= 1 << t;
				}
			}
		} catch (RuntimeException e) {
			bits = 0;
		}
		deviceHeapBits = heaps;
		systemTypeBits = bits;
		return bits;
	}

	public static int[] systemTypes() {
		List<Integer> plain = new ArrayList<>();
		List<Integer> cached = new ArrayList<>();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties props = org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(vk().getPhysicalDevice(), props);
			int bits = systemTypeBits();
			for (int t = 0; t < props.memoryTypeCount(); t++) {
				if ((bits & (1 << t)) != 0) {
					((props.memoryTypes(t).propertyFlags() & VK10.VK_MEMORY_PROPERTY_HOST_CACHED_BIT) != 0 ? cached : plain).add(t);
				}
			}
		} catch (RuntimeException ignored) {
		}
		plain.addAll(cached);
		return plain.stream().mapToInt(Integer::intValue).toArray();
	}

	public static String describeHeaps() {
		StringBuilder out = new StringBuilder();
		long mib = 1024L * 1024L;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties props = org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(vk().getPhysicalDevice(), props);
			org.lwjgl.util.vma.VmaBudget.Buffer budgets = org.lwjgl.util.vma.VmaBudget.calloc(32, stack);
			org.lwjgl.util.vma.Vma.vmaGetHeapBudgets(vma(), budgets);
			for (int h = 0; h < props.memoryHeapCount(); h++) {
				boolean vram = (props.memoryHeaps(h).flags() & VK10.VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0;
				org.lwjgl.util.vma.VmaBudget b = budgets.get(h);
				out.append(String.format("heap %d (%s, %d MiB): %d MiB used, %d MiB allowed, %d MiB in our blocks; ", h, vram ? "VRAM" : "system RAM",
					props.memoryHeaps(h).size() / mib, b.usage() / mib, b.budget() / mib, b.statistics().blockBytes() / mib));
			}
		} catch (RuntimeException e) {
			out.append("heaps unknown (").append(e).append("); ");
		}
		out.append(String.format("sparse grid pages %d MiB in VRAM, %d MiB in RAM; ", SparseBuf.poolDeviceBytes() / mib, SparseBuf.poolHostBytes() / mib));
		out.append(SparseBuf.describePool()).append("; ");
		out.append(VkBuf.describeOwners(14)).append("; ");
		Runtime rt = Runtime.getRuntime();
		out.append(String.format("Java heap %d of max %d MiB", (rt.totalMemory() - rt.freeMemory()) / mib, rt.maxMemory() / mib));
		if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
			out.append(String.format(", PC RAM free %d of %d MiB, commit free %d MiB", os.getFreeMemorySize() / mib,
				os.getTotalMemorySize() / mib, os.getFreeSwapSpaceSize() / mib));
		}
		return out.toString();
	}

	public static @Nullable String deviceDescription() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDeviceProperties p = org.lwjgl.vulkan.VkPhysicalDeviceProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceProperties(vk().getPhysicalDevice(), p);
			int api = p.apiVersion();
			return p.deviceNameString() + " (Vulkan " + VK10.VK_API_VERSION_MAJOR(api) + "." + VK10.VK_API_VERSION_MINOR(api) + ")";
		} catch (RuntimeException e) {
			return null;
		}
	}

	public static long @Nullable [] heapTotals() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties props = org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(vk().getPhysicalDevice(), props);
			org.lwjgl.util.vma.VmaBudget.Buffer budgets = org.lwjgl.util.vma.VmaBudget.calloc(32, stack);
			org.lwjgl.util.vma.Vma.vmaGetHeapBudgets(vma(), budgets);
			long[] out = new long[8];
			for (int h = 0; h < props.memoryHeapCount(); h++) {
				boolean vram = (props.memoryHeaps(h).flags() & VK10.VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0;
				org.lwjgl.util.vma.VmaBudget b = budgets.get(h);
				int o = vram ? 0 : 4;
				out[o] = Math.max(out[o], props.memoryHeaps(h).size());
				out[o + 1] += b.usage();
				out[o + 2] = Math.max(out[o + 2], b.budget());
				out[o + 3] += b.statistics().blockBytes();
			}
			out[1] += SparseBuf.poolDeviceBytes();
			out[3] += SparseBuf.poolDeviceBytes();
			out[7] += SparseBuf.poolHostBytes();
			return out;
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static long lastHeapLog;

	public static void logHeaps(String why) {
		long now = System.nanoTime();
		if (now - lastHeapLog > 10_000_000_000L) {
			lastHeapLog = now;
			me.skaffy.RealisticWater.LOGGER.warn("Realistic Water: {} - {}", why, describeHeaps());
		}
	}

	public static long vramUsed() {
		systemTypeBits();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.util.vma.VmaBudget.Buffer budgets = org.lwjgl.util.vma.VmaBudget.calloc(32, stack);
			org.lwjgl.util.vma.Vma.vmaGetHeapBudgets(vma(), budgets);
			long used = 0L;
			for (int h = 0; h < 32; h++) {
				if ((deviceHeapBits & (1 << h)) != 0) {
					used += budgets.get(h).usage();
				}
			}
			return used + SparseBuf.poolDeviceBytes();
		} catch (RuntimeException e) {
			return -1L;
		}
	}

	private static long maxBufferBytes = -1L;

	public static long maxBufferBytes() {
		if (maxBufferBytes > 0L) {
			return maxBufferBytes;
		}
		long max = Long.MAX_VALUE;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkPhysicalDevice phys = vk().getPhysicalDevice();
			org.lwjgl.vulkan.VkPhysicalDeviceProperties basic = org.lwjgl.vulkan.VkPhysicalDeviceProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceProperties(phys, basic);
			int api = basic.apiVersion();
			org.lwjgl.vulkan.VkPhysicalDeviceMaintenance3Properties m3 = org.lwjgl.vulkan.VkPhysicalDeviceMaintenance3Properties.calloc(stack).sType$Default();
			org.lwjgl.vulkan.VkPhysicalDeviceMaintenance4Properties m4 = org.lwjgl.vulkan.VkPhysicalDeviceMaintenance4Properties.calloc(stack).sType$Default();
			boolean v13 = VK10.VK_API_VERSION_MAJOR(api) > 1 || VK10.VK_API_VERSION_MINOR(api) >= 3;
			if (v13) {
				m3.pNext(m4.address());
			}
			org.lwjgl.vulkan.VkPhysicalDeviceProperties2 props = org.lwjgl.vulkan.VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(m3.address());
			org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceProperties2(phys, props);
			if (m3.maxMemoryAllocationSize() > 0L) {
				max = Math.min(max, m3.maxMemoryAllocationSize());
			}
			if (v13 && m4.maxBufferSize() > 0L) {
				max = Math.min(max, m4.maxBufferSize());
			}
		} catch (RuntimeException e) {
			max = 1L << 31;
		}
		maxBufferBytes = max;
		me.skaffy.RealisticWater.LOGGER.info("Realistic Water: the graphics driver allows at most {} MiB in one GPU buffer", max / (1024L * 1024L));
		return max;
	}

	public static VulkanCommandEncoder encoder() {
		return device().createCommandEncoder();
	}

	public static long frame() {
		return frame;
	}

	public static int ringSlot() {
		return (int) (frame % FRAME_RING);
	}

	public static void check(int result, String what) {
		if (result == VK10.VK_ERROR_OUT_OF_DEVICE_MEMORY || result == VK10.VK_ERROR_OUT_OF_HOST_MEMORY) {
			throw new VkOutOfMemory(what + " failed with VkResult " + result + " (out of memory)");
		}
		if (result == VK10.VK_ERROR_DEVICE_LOST) {
			throw deviceLost(what);
		}
		if (result != VK10.VK_SUCCESS) {
			throw new IllegalStateException(what + " failed with VkResult " + result);
		}
	}

	private static boolean deviceLostLogged;

	static VkDeviceLost deviceLost(String what) {
		String message = what + " failed: the graphics card was reset (VK_ERROR_DEVICE_LOST)";
		if (!deviceLostLogged) {
			deviceLostLogged = true;
			String heaps;
			try {
				heaps = describeHeaps();
			} catch (RuntimeException e) {
				heaps = "heaps unknown";
			}
			me.skaffy.RealisticWater.LOGGER.error("Realistic Water: GPU lost, first noticed at {} (real VRAM budget {}): {}", what,
				realBudget ? "on" : "off", heaps);
		}
		return new VkDeviceLost(message);
	}

	public static void barrier(VkCommandBuffer cb) {
		Fiber fiber = FIBER.get();
		if (fiber != null) {
			fiber.park();
			return;
		}
		realBarrier(cb);
	}

	private static void realBarrier(VkCommandBuffer cb) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkMemoryBarrier.Buffer barrier = VkMemoryBarrier.calloc(1, stack).sType$Default();
			barrier.srcAccessMask(ACCESS_READ_WRITE);
			barrier.dstAccessMask(ACCESS_READ_WRITE);
			VK10.vkCmdPipelineBarrier(cb, STAGE_ALL, STAGE_ALL, 0, barrier, null, null);
		}
		SplitSubmit.afterBarrier(cb);
	}

	private static final ThreadLocal<Fiber> FIBER = new ThreadLocal<>();
	private static final ExecutorService RECORDERS = Executors.newCachedThreadPool(runnable -> {
		Thread thread = new Thread(runnable, "Realistic Water recorder");
		thread.setDaemon(true);
		return thread;
	});

	public static void interleave(VkCommandBuffer cb, List<Runnable> tasks) {
		if (tasks.size() < 2 || FIBER.get() != null) {
			for (Runnable task : tasks) {
				task.run();
			}
			return;
		}
		List<Fiber> fibers = new ArrayList<>(tasks.size());
		for (Runnable task : tasks) {
			fibers.add(new Fiber(task));
		}
		while (true) {
			boolean running = false;
			for (Fiber fiber : fibers) {
				if (!fiber.done) {
					fiber.resume();
				}
				running |= !fiber.done;
			}
			if (!running) {
				break;
			}
			realBarrier(cb);
		}
		for (Fiber fiber : fibers) {
			if (fiber.error != null) {
				if (fiber.error instanceof RuntimeException e) {
					throw e;
				}
				throw new IllegalStateException(fiber.error);
			}
		}
	}

	private static final class Fiber {
		private final Semaphore go = new Semaphore(0);
		private final Semaphore back = new Semaphore(0);
		private volatile boolean done;
		private volatile @Nullable Throwable error;

		Fiber(Runnable task) {
			RECORDERS.execute(() -> {
				FIBER.set(this);
				this.go.acquireUninterruptibly();
				try {
					task.run();
				} catch (Throwable t) {
					this.error = t;
				} finally {
					FIBER.remove();
					this.done = true;
					this.back.release();
				}
			});
		}

		void resume() {
			this.go.release();
			this.back.acquireUninterruptibly();
		}

		void park() {
			this.back.release();
			this.go.acquireUninterruptibly();
		}
	}

	static void queueTransition(VkTex tex) {
		pendingTransitions.add(tex);
		if (recording != null) {
			flushPending(recording);
		}
	}

	static void queueZero(VkBuf buf) {
		pendingZero.add(buf);
		if (recording != null) {
			flushPending(recording);
		}
	}

	static void forget(VkBuf buf) {
		pendingZero.remove(buf);
	}

	static void forget(VkTex tex) {
		pendingTransitions.remove(tex);
	}

	public static boolean isRecording() {
		return recording != null;
	}

	public static boolean hasDeferred() {
		return !deferred.isEmpty();
	}

	public static boolean hasReclaimableDeferred() {
		for (Deferred d : deferred) {
			if (d.queuedFrame < frame || !d.inRecording) {
				return true;
			}
		}
		return false;
	}

	public static void beginRecording(VkCommandBuffer cb) {
		recording = cb;
		flushPending(cb);
	}

	public static void endRecording() {
		recording = null;
	}

	public static void flushTransitions(VkCommandBuffer cb) {
		flushPending(cb);
	}

	private static void flushPending(VkCommandBuffer cb) {
		if (!pendingZero.isEmpty()) {
			for (VkBuf buf : pendingZero) {
				buf.fill(cb, 0);
			}
			pendingZero.clear();
			barrier(cb);
		}
		if (pendingTransitions.isEmpty()) {
			return;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageMemoryBarrier.Buffer barriers = VkImageMemoryBarrier.calloc(pendingTransitions.size(), stack);
			for (int i = 0; i < pendingTransitions.size(); i++) {
				VkTex tex = pendingTransitions.get(i);
				VkImageMemoryBarrier b = barriers.get(i).sType$Default();
				b.oldLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED);
				b.newLayout(VK10.VK_IMAGE_LAYOUT_GENERAL);
				b.srcAccessMask(0);
				b.dstAccessMask(ACCESS_READ_WRITE);
				b.srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED);
				b.dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED);
				b.image(tex.image);
				b.subresourceRange().aspectMask(tex.aspect).baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1);
			}
			VK10.vkCmdPipelineBarrier(cb, VK10.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, STAGE_ALL, 0, null, null, barriers);
		}
		pendingTransitions.clear();
	}

	public static void destroyLater(AutoCloseable resource) {
		if (resource instanceof VkBuf b) {
			VkBuf.markPending(b);
		}
		deferred.add(new Deferred(frame + FRAME_RING + 1, frame, recording != null, resource));
	}

	public static void endFrame() {
		frame++;
		while (!deferred.isEmpty() && deferred.peek().releaseFrame <= frame) {
			closeQuietly(deferred.poll().resource);
		}
	}

	public static void waitIdle() {
		if (device != null) {
			int r = VK10.vkDeviceWaitIdle(device.vkDevice());
			if (r == VK10.VK_ERROR_DEVICE_LOST) {
				throw deviceLost("vkDeviceWaitIdle");
			}
		}
	}

	public static void reclaimUnusedDeferred() {
		if (!hasReclaimableDeferred()) {
			return;
		}
		SplitSubmit.sendPending();
		waitIdle();
		java.util.Iterator<Deferred> it = deferred.iterator();
		while (it.hasNext()) {
			Deferred d = it.next();
			if (d.queuedFrame < frame || !d.inRecording) {
				it.remove();
				closeQuietly(d.resource);
			}
		}
	}

	public static void flushDeferredNow() {
		SplitSubmit.sendPending();
		waitIdle();
		while (!deferred.isEmpty()) {
			closeQuietly(deferred.poll().resource);
		}
	}

	private static void closeQuietly(AutoCloseable c) {
		try {
			c.close();
		} catch (Exception ignored) {
		}
	}
}
