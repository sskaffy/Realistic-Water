package me.skaffy.client.vk;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import me.skaffy.RealisticWater;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkFenceCreateInfo;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;
import org.lwjgl.vulkan.VkSubmitInfo;

public final class SplitSubmit {
	private static final double TARGET_MS = 150.0;
	private static final int MAX_BUDGET = 32;
	private static final double UNKNOWN_MS = TARGET_MS;

	private static long pool;
	private static @Nullable VkCommandBuffer cb;
	private static long fence;
	private static long queries;
	private static double nanosPerTick = 1.0;
	private static boolean recording;
	private static boolean active;
	private static int barriers;
	private static int marks;
	private static double slowestPassMs = UNKNOWN_MS;
	private static final List<Set<String>> passPrograms = new ArrayList<>();
	private static int pieces;
	private static double longestMs;
	private static long lastLog;
	private static int slowLogs;

	private SplitSubmit() {
	}

	public static VkCommandBuffer begin() {
		if (cb == null) {
			create();
		}
		abandon();
		start();
		active = true;
		pieces = 0;
		longestMs = 0.0;
		return cb;
	}

	public static void gridChanged() {
		slowestPassMs = Math.max(slowestPassMs, UNKNOWN_MS);
	}

	private static boolean pinpoint;
	private static String context = "";

	public static void pinpoint(boolean on, String what) {
		pinpoint = on;
		context = what;
	}

	private static int budget() {
		if (pinpoint) {
			return 1;
		}
		return Math.clamp((int) (TARGET_MS / Math.max(slowestPassMs, 0.01)), 1, MAX_BUDGET);
	}

	static void noteProgram(VkCommandBuffer c, String name) {
		if (active && c == cb && barriers < passPrograms.size()) {
			passPrograms.get(barriers).add(name);
		}
	}

	static void afterBarrier(VkCommandBuffer c) {
		if (!active || c != cb) {
			return;
		}
		barriers++;
		VK10.vkCmdWriteTimestamp(cb, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, queries, barriers);
		marks = barriers;
		if (barriers >= budget()) {
			send();
			start();
		}
	}

	public static void finish() {
		if (!active) {
			return;
		}
		VK10.vkCmdWriteTimestamp(cb, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, queries, barriers + 1);
		marks = barriers + 1;
		send();
		active = false;
		if (++profileFrames >= PROFILE_FRAMES && autoLog) {
			logProfile();
		}
		long now = System.nanoTime();
		if (now - lastLog > 30_000_000_000L) {
			lastLog = now;
			RealisticWater.LOGGER.info("Realistic Water: replay simulation sent in {} pieces (up to {} passes each, slowest pass {} ms), longest piece {} ms",
				pieces, budget(), String.format("%.1f", slowestPassMs), String.format("%.0f", longestMs));
		}
	}

	private static final java.util.Map<String, Double> profile = new java.util.HashMap<>();
	private static double profileMs;
	private static int profileFrames;
	private static final int PROFILE_FRAMES = 240;

	public static boolean autoLog = true;

	public static List<String> takeProfile(int limit) {
		List<String> lines = new ArrayList<>();
		int n = Math.max(1, profileFrames);
		profile.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).limit(limit).forEach(e -> lines.add(String.format(
			"%.2f ms/frame (%.0f%%) %s", e.getValue() / n, 100.0 * e.getValue() / Math.max(profileMs, 1e-9), e.getKey())));
		lines.add(0, String.format("%.1f ms/frame over %d frames", profileMs / n, profileFrames));
		profile.clear();
		profileMs = 0.0;
		profileFrames = 0;
		return lines;
	}

	private static void logProfile() {
		StringBuilder out = new StringBuilder();
		profile.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).limit(25).forEach(e -> out.append(String.format(
			"%n  %7.1f ms/frame %5.1f%%  %s", e.getValue() / profileFrames, 100.0 * e.getValue() / Math.max(profileMs, 1e-9), e.getKey())));
		RealisticWater.LOGGER.info("Realistic Water: replay simulation GPU time by shader over {} frames ({} ms/frame in all); {}{}", profileFrames,
			String.format("%.1f", profileMs / profileFrames), context, out);
		profile.clear();
		profileMs = 0.0;
		profileFrames = 0;
	}

	public static void sendPending() {
		if (!active || !recording || cb == null) {
			return;
		}
		send();
		start();
	}

	public static void abandon() {
		if (recording && cb != null) {
			VK10.vkEndCommandBuffer(cb);
			VK10.vkResetCommandBuffer(cb, 0);
		}
		recording = false;
		active = false;
	}

	public static boolean active() {
		return active;
	}

	private static void start() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Vk.check(VK10.vkResetCommandBuffer(cb, 0), "vkResetCommandBuffer(replay simulation)");
			Vk.check(VK10.vkBeginCommandBuffer(cb, VkCommandBufferBeginInfo.calloc(stack).sType$Default()
				.flags(VK10.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)), "vkBeginCommandBuffer(replay simulation)");
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			org.lwjgl.vulkan.VkMemoryBarrier.Buffer all = org.lwjgl.vulkan.VkMemoryBarrier.calloc(1, stack).sType$Default()
				.srcAccessMask(Vk.ACCESS_READ_WRITE).dstAccessMask(Vk.ACCESS_READ_WRITE);
			VK10.vkCmdPipelineBarrier(cb, Vk.STAGE_ALL, Vk.STAGE_ALL, 0, all, null, null);
		}
		VK10.vkCmdResetQueryPool(cb, queries, 0, MAX_BUDGET + 2);
		VK10.vkCmdWriteTimestamp(cb, VK10.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, queries, 0);
		recording = true;
		barriers = 0;
		marks = 0;
		for (Set<String> s : passPrograms) {
			s.clear();
		}
	}

	private static void send() {
		int written = marks + 1;
		Vk.check(VK10.vkEndCommandBuffer(cb), "vkEndCommandBuffer(replay simulation)");
		recording = false;
		long t0 = System.nanoTime();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer f = stack.longs(fence);
			Vk.check(VK10.vkResetFences(Vk.vk(), f), "vkResetFences");
			String names = pieceNames();
			int submitted = VK10.vkQueueSubmit(Vk.device().graphicsQueue().vkQueue(), VkSubmitInfo.calloc(1, stack).sType$Default()
				.pCommandBuffers(stack.pointers(cb)), fence);
			if (submitted == VK10.VK_ERROR_DEVICE_LOST) {
				RealisticWater.LOGGER.error("Realistic Water: GPU was already lost when sending a replay piece of [{}]; the last piece that finished"
					+ " was [{}] ({} ago); {}", names, lastSentNames, lastSentNanos == 0L ? "?" : (System.nanoTime() - lastSentNanos) / 1_000_000L + " ms", context);
			}
			Vk.check(submitted, "vkQueueSubmit(replay simulation)");
			int r = VK10.vkWaitForFences(Vk.vk(), f, true, 1_000_000_000L);
			if (r == VK10.VK_TIMEOUT) {
				RealisticWater.LOGGER.error("Realistic Water: GPU still busy after 1 s on a replay simulation piece of {} pass(es): [{}] - piece {} of this frame; {}",
					marks, names, pieces + 1, context);
				r = VK10.vkWaitForFences(Vk.vk(), f, true, Long.MAX_VALUE);
			}
			if (r == VK10.VK_ERROR_DEVICE_LOST) {
				RealisticWater.LOGGER.error("Realistic Water: GPU lost while running the replay piece of {} pass(es): [{}] after {} ms - piece {} of this frame; {}",
					marks, names, (System.nanoTime() - t0) / 1_000_000L, pieces + 1, context);
			}
			Vk.check(r, "vkWaitForFences(replay simulation)");
			lastSentNames = names;
			lastSentNanos = System.nanoTime();
		}
		double ms = (System.nanoTime() - t0) / 1.0e6;
		pieces++;
		longestMs = Math.max(longestMs, ms);
		measure(written, ms);
	}

	private static String lastSentNames = "(none yet)";
	private static long lastSentNanos;

	private static String pieceNames() {
		StringBuilder names = new StringBuilder();
		for (int i = 0; i <= marks && i < passPrograms.size(); i++) {
			names.append(names.isEmpty() ? "" : " | ").append(passPrograms.get(i).isEmpty() ? "copies/fills" : String.join(", ", passPrograms.get(i)));
		}
		return names.toString();
	}

	private static void measure(int written, double pieceMs) {
		if (written < 2) {
			return;
		}
		double slowest = 0.0;
		int slowestPass = -1;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer t = stack.mallocLong(written);
			int r = VK10.vkGetQueryPoolResults(Vk.vk(), queries, 0, written, t, 8L, VK10.VK_QUERY_RESULT_64_BIT);
			if (r != VK10.VK_SUCCESS) {
				slowest = pieceMs / Math.max(1, written - 1);
			} else {
				for (int i = 1; i < written; i++) {
					double passMs = (t.get(i) - t.get(i - 1)) * nanosPerTick / 1.0e6;
					if (passMs > slowest) {
						slowest = passMs;
						slowestPass = i - 1;
					}
					Set<String> names = passPrograms.get(i - 1);
					profile.merge(names.isEmpty() ? "(copies/fills)" : String.join(" + ", names), passMs, Double::sum);
					profileMs += passMs;
				}
			}
		}
		slowestPassMs = Math.max(slowest, slowestPassMs * 0.97);
		if ((pieceMs > 500.0 || slowest > 200.0) && slowLogs++ < 20) {
			RealisticWater.LOGGER.warn("Realistic Water: a replay simulation piece took {} ms; slowest pass {} ms ({}); now up to {} passes per piece",
				String.format("%.0f", pieceMs), String.format("%.0f", slowest),
				slowestPass >= 0 && slowestPass < passPrograms.size() ? String.join(", ", passPrograms.get(slowestPass)) : "?", budget());
		}
	}

	private static void create() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer out = stack.mallocLong(1);
			Vk.check(VK10.vkCreateCommandPool(Vk.vk(), VkCommandPoolCreateInfo.calloc(stack).sType$Default()
				.flags(VK10.VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT)
				.queueFamilyIndex(Vk.device().graphicsQueue().queueFamilyIndex()), null, out), "vkCreateCommandPool(replay simulation)");
			pool = out.get(0);
			PointerBuffer p = stack.mallocPointer(1);
			Vk.check(VK10.vkAllocateCommandBuffers(Vk.vk(), VkCommandBufferAllocateInfo.calloc(stack).sType$Default().commandPool(pool)
				.level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1), p), "vkAllocateCommandBuffers(replay simulation)");
			cb = new VkCommandBuffer(p.get(0), Vk.vk());
			Vk.check(VK10.vkCreateFence(Vk.vk(), VkFenceCreateInfo.calloc(stack).sType$Default(), null, out), "vkCreateFence(replay simulation)");
			fence = out.get(0);
			Vk.check(VK10.vkCreateQueryPool(Vk.vk(), VkQueryPoolCreateInfo.calloc(stack).sType$Default()
				.queryType(VK10.VK_QUERY_TYPE_TIMESTAMP).queryCount(MAX_BUDGET + 2), null, out), "vkCreateQueryPool(replay simulation)");
			queries = out.get(0);
			VkPhysicalDeviceProperties props = VkPhysicalDeviceProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceProperties(Vk.vk().getPhysicalDevice(), props);
			nanosPerTick = props.limits().timestampPeriod();
		}
		passPrograms.clear();
		for (int i = 0; i < MAX_BUDGET + 2; i++) {
			passPrograms.add(new LinkedHashSet<>());
		}
	}

	public static void close() {
		abandon();
		if (pool != 0L) {
			VK10.vkDestroyCommandPool(Vk.vk(), pool, null);
			VK10.vkDestroyFence(Vk.vk(), fence, null);
			VK10.vkDestroyQueryPool(Vk.vk(), queries, null);
			pool = 0L;
			fence = 0L;
			queries = 0L;
			cb = null;
		}
	}
}
