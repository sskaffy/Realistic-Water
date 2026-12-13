package me.skaffy.client.water;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import me.skaffy.RealisticWater;
import me.skaffy.client.vk.GpuTimer;
import me.skaffy.client.vk.SplitSubmit;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

final class LiveProfile {
	private static final double SECONDS = 10.0;

	private static long startedAt;
	private static boolean running;
	private static long lastFrame;
	private static int frames;
	private static double frameMs;
	private static double maxFrameMs;
	private static double renderCpuMs;
	private static int ticks;
	private static double tickCpuMs;
	private static final List<String> firstHalf = new ArrayList<>();
	private static boolean secondHalf;

	private LiveProfile() {
	}

	static void start() {
		running = true;
		secondHalf = false;
		startedAt = System.nanoTime();
		lastFrame = 0L;
		frames = 0;
		frameMs = 0.0;
		maxFrameMs = 0.0;
		renderCpuMs = 0.0;
		ticks = 0;
		tickCpuMs = 0.0;
		firstHalf.clear();
		GpuTimer.autoLog = false;
		SplitSubmit.autoLog = false;
		GpuTimer.takeAverages(new int[1]);
		SplitSubmit.takeProfile(0);
	}

	static boolean active() {
		return running;
	}

	static boolean perShader() {
		return running && secondHalf;
	}

	static void tick(long nanos) {
		if (running && !secondHalf) {
			ticks++;
			tickCpuMs += nanos / 1.0e6;
		}
	}

	static void frame(long nanos) {
		if (!running) {
			return;
		}
		long now = System.nanoTime();
		double elapsed = (now - startedAt) / 1.0e9;
		if (!secondHalf) {
			if (lastFrame != 0L) {
				double ms = (now - lastFrame) / 1.0e6;
				frameMs += ms;
				maxFrameMs = Math.max(maxFrameMs, ms);
				frames++;
				renderCpuMs += nanos / 1.0e6;
			}
			lastFrame = now;
			if (elapsed >= SECONDS / 2) {
				summariseFirstHalf(elapsed);
				secondHalf = true;
			}
		} else if (elapsed >= SECONDS) {
			finish();
		}
	}

	private static void summariseFirstHalf(double seconds) {
		int n = Math.max(1, frames);
		double avg = frameMs / n;
		firstHalf.add(String.format("Normal play, %.0f s: %.0f fps (%.1f ms per frame, slowest %.1f ms)", seconds, 1000.0 / Math.max(avg, 1e-6), avg,
			maxFrameMs));
		firstHalf.add(String.format("Water CPU: %.2f ms per frame (drawing + simulation recording), %.2f ms per tick (%d ticks)", renderCpuMs / n,
			ticks > 0 ? tickCpuMs / ticks : 0.0, ticks));
		int[] gpuFrames = new int[1];
		Map<String, Double> parts = GpuTimer.takeAverages(gpuFrames);
		if (gpuFrames[0] == 0) {
			firstHalf.add("Water GPU: no timings (no water drawn?)");
		} else {
			StringBuilder line = new StringBuilder("Water GPU per frame:");
			double total = 0.0;
			for (Map.Entry<String, Double> e : parts.entrySet()) {
				if (e.getValue() >= 0.05) {
					line.append(String.format(" %s %.1f,", e.getKey(), e.getValue()));
				}
				total += e.getValue();
			}
			line.append(String.format(" total %.1f ms (%.0f%% of the frame time)", total, 100.0 * total / Math.max(avg, 1e-6)));
			firstHalf.add(line.toString());
		}
	}

	private static void finish() {
		running = false;
		List<String> lines = new ArrayList<>(firstHalf);
		List<String> shaders = SplitSubmit.takeProfile(10);
		lines.add("Water GPU by shader (last 5 s, measured one pass at a time so frames were slower): " + shaders.get(0));
		for (int i = 1; i < shaders.size(); i++) {
			lines.add("  " + shaders.get(i));
		}
		for (String area : WaterWorld.get().profileAreas()) {
			lines.add("Area: " + area);
		}
		GpuTimer.autoLog = true;
		SplitSubmit.autoLog = true;
		Minecraft mc = Minecraft.getInstance();
		for (String line : lines) {
			RealisticWater.LOGGER.info("Profile: {}", line);
			if (mc.player != null) {
				mc.player.sendSystemMessage(Component.literal(line));
			}
		}
	}
}
