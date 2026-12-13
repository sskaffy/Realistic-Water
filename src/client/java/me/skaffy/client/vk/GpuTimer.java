package me.skaffy.client.vk;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;

public final class GpuTimer {
	private static final int CAPACITY = 64;
	private static final int SLOTS = 4;
	private static final int LOG_EVERY = 240;

	private static long pool;
	private static double nanosPerTick = 1.0;
	private static boolean active;
	private static int slot;
	private static long frameNumber;
	@SuppressWarnings("unchecked")
	private static final List<String>[] slotNames = new List[SLOTS];
	private static final Map<String, Double> sums = new LinkedHashMap<>();
	private static int frames;
	public static boolean autoLog = true;

	static {
		for (int i = 0; i < SLOTS; i++) {
			slotNames[i] = new ArrayList<>();
		}
	}

	private GpuTimer() {
	}

	public static void begin(VkCommandBuffer cb, boolean enabled) {
		slot = (int) (frameNumber++ % SLOTS);
		collect(slot);
		active = enabled;
		if (!enabled) {
			return;
		}
		if (pool == 0L && !create()) {
			active = false;
			return;
		}
		VK10.vkCmdResetQueryPool(cb, pool, slot * CAPACITY, CAPACITY);
		mark(cb, "start");
	}

	public static void mark(VkCommandBuffer cb, String name) {
		List<String> names = slotNames[slot];
		if (!active || names.size() >= CAPACITY) {
			return;
		}
		VK10.vkCmdWriteTimestamp(cb, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, pool, slot * CAPACITY + names.size());
		names.add(name);
	}

	public static void end() {
		active = false;
	}

	public static void abort() {
		active = false;
		slotNames[slot].clear();
	}

	public static Map<String, Double> takeAverages(int[] framesOut) {
		Map<String, Double> out = new LinkedHashMap<>();
		for (Map.Entry<String, Double> e : sums.entrySet()) {
			out.put(e.getKey(), frames > 0 ? e.getValue() / frames : 0.0);
		}
		framesOut[0] = frames;
		sums.clear();
		frames = 0;
		return out;
	}

	private static boolean create() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPhysicalDeviceProperties props = VkPhysicalDeviceProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceProperties(Vk.vk().getPhysicalDevice(), props);
			nanosPerTick = props.limits().timestampPeriod();
			VkQueryPoolCreateInfo info = VkQueryPoolCreateInfo.calloc(stack).sType$Default()
				.queryType(VK10.VK_QUERY_TYPE_TIMESTAMP).queryCount(CAPACITY * SLOTS);
			LongBuffer out = stack.mallocLong(1);
			if (VK10.vkCreateQueryPool(Vk.vk(), info, null, out) != VK10.VK_SUCCESS) {
				return false;
			}
			pool = out.get(0);
			return true;
		} catch (RuntimeException e) {
			me.skaffy.RealisticWater.LOGGER.warn("GPU timing not available", e);
			return false;
		}
	}

	private static void collect(int s) {
		List<String> names = slotNames[s];
		int n = names.size();
		if (pool == 0L || n < 2) {
			names.clear();
			return;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer data = stack.mallocLong(n);
			int r = VK10.vkGetQueryPoolResults(Vk.vk(), pool, s * CAPACITY, n, data, 8L, VK10.VK_QUERY_RESULT_64_BIT);
			if (r == VK10.VK_SUCCESS) {
				for (int i = 1; i < n; i++) {
					double ms = (data.get(i) - data.get(i - 1)) * nanosPerTick / 1.0e6;
					sums.merge(names.get(i), Math.max(ms, 0.0), Double::sum);
				}
				frames++;
			}
		}
		names.clear();
		if (autoLog && frames >= LOG_EVERY) {
			StringBuilder line = new StringBuilder("GPU time per rendered frame (average of ").append(frames).append("):");
			double total = 0.0;
			for (Map.Entry<String, Double> e : sums.entrySet()) {
				double ms = e.getValue() / frames;
				total += ms;
				line.append(String.format(" %s %.1f ms,", e.getKey(), ms));
			}
			line.append(String.format(" total %.1f ms", total));
			me.skaffy.RealisticWater.LOGGER.info(line.toString());
			sums.clear();
			frames = 0;
		}
	}

	public static void close() {
		if (pool != 0L) {
			VK10.vkDestroyQueryPool(Vk.vk(), pool, null);
			pool = 0L;
		}
		for (List<String> names : slotNames) {
			names.clear();
		}
		sums.clear();
		frames = 0;
	}
}
