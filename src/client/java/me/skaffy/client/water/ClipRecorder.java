package me.skaffy.client.water;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.locks.LockSupport;
import me.skaffy.RealisticWater;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

public final class ClipRecorder {
	private static final ClipRecorder INSTANCE = new ClipRecorder();
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");
	private static final int QUEUE_DEPTH = 4;
	private static final double PACE_DECAY = 0.985;
	private static final List<String> FFMPEG_CANDIDATES = List.of(
		"ffmpeg", System.getProperty("user.home") + "/.local/bin/ffmpeg",
		"/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg", "/usr/bin/ffmpeg", "/snap/bin/ffmpeg");

	private double clockMs;
	private long lastRealMs;
	private boolean clockStarted;

	private boolean capturing;
	private int fps = 60;
	private int samples = 1;
	private static final int SPEED_WINDOW = 12;
	private final ArrayDeque<Long> recentFrames = new ArrayDeque<>();
	private @Nullable Runnable onDone;
	private int @Nullable [] accum;
	private long clipBaseNanos;
	private int totalFrames;
	private int framesSubmitted;
	private int framesWritten;
	private int width;
	private int height;
	private long startedAtNanos;
	private @Nullable Sink sink;
	private String target = "";

	private final ArrayDeque<GpuBuffer> freeBuffers = new ArrayDeque<>();
	private int outstanding;
	private boolean freeBuffersWhenIdle;
	private boolean unfreezeOnStop;
	private long lastFrameNanos;
	private double paceNanos;
	private long lastTurnNanos;
	private double turnX;
	private double turnY;

	private ClipRecorder() {
	}

	public static ClipRecorder get() {
		return INSTANCE;
	}


	public long gameClockMillis(long realMs) {
		if (!this.clockStarted) {
			this.clockStarted = true;
			this.clockMs = realMs;
		} else if (this.capturing) {
			if (!held()) {
				this.clockMs += 1000.0 / this.stepRate();
			}
		} else {
			this.clockMs += realMs - this.lastRealMs;
		}
		this.lastRealMs = realMs;
		return (long) this.clockMs;
	}

	public double[] filterTurn(double dx, double dy) {
		long now = System.nanoTime();
		double real = this.lastTurnNanos == 0L ? 0.0 : (now - this.lastTurnNanos) / 1.0e9;
		this.lastTurnNanos = now;
		if (!this.capturing) {
			this.turnX = 0.0;
			this.turnY = 0.0;
			return new double[]{dx, dy};
		}
		double clip = 1.0 / this.stepRate();
		double scale = real > 0.0 ? Math.clamp(clip / real, 0.01, 4.0) : 1.0;
		double follow = 1.0 - Math.exp(-clip / Math.max(WaterSettings.renderCameraSmoothing, 1.0e-4F));
		this.turnX += (dx * scale - this.turnX) * follow;
		this.turnY += (dy * scale - this.turnY) * follow;
		return new double[]{this.turnX, this.turnY};
	}

	public @Nullable Float fixedDt() {
		return this.capturing ? (float) (1.0 / this.stepRate()) : null;
	}

	private static boolean held() {
		return Minecraft.getInstance().isPaused() || WaterReplay.get().waitingForMemory();
	}

	private double stepRate() {
		return (double) this.fps * this.samples;
	}

	public long nanos() {
		if (!this.capturing) {
			return System.nanoTime();
		}
		return this.clipBaseNanos + (long) (this.framesSubmitted * 1.0e9 / this.stepRate());
	}

	public double clipSeconds() {
		return this.framesSubmitted / this.stepRate();
	}

	public List<String> overlayLines() {
		java.util.ArrayList<String> out = new java.util.ArrayList<>();
		WaterReplay replay = WaterReplay.get();
		if (this.capturing || this.sink != null) {
			int done = this.framesWritten / this.samples;
			int total = Math.max(1, this.totalFrames / this.samples);
			out.add(String.format("%s: frame %d / %d (%.0f%%)", replay.driving() ? "Replay render" : "Clip render", done, total, 100.0 * done / total));
			out.add(String.format("%s - about %s left", this.speed(), this.remaining()));
			if (replay.waitingForMemory()) {
				out.add("Waiting for free GPU / system memory...");
			}
		} else {
			String status = replay.statusLine();
			if (status != null) {
				out.add(status);
			}
		}
		return out;
	}

	public static boolean rendering() {
		return INSTANCE.capturing || WaterReplay.get().driving();
	}

	public boolean busy() {
		return this.capturing || this.sink != null;
	}

	public String startReplay(double seconds, int fps, int samples, Runnable onDone) {
		this.samples = Math.max(1, samples);
		String result = this.startCapture(seconds, fps, "replay", false);
		if (this.capturing) {
			this.onDone = onDone;
		} else {
			this.samples = 1;
		}
		return result;
	}

	public boolean isRecording() {
		return this.capturing;
	}


	public String start(double seconds, int fps) {
		this.samples = 1;
		return this.startCapture(seconds, fps, "clip", true);
	}

	private String startCapture(double seconds, int fps, String prefix, boolean freeze) {
		if (this.capturing || this.sink != null) {
			return "Already rendering (" + this.framesWritten + "/" + this.totalFrames + " frames). /water render stop cancels it.";
		}
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = mc.gameRenderer.mainRenderTarget();
		if (main.getColorTexture() == null || mc.level == null) {
			return "Nothing to capture yet";
		}
		this.width = main.width;
		this.height = main.height;
		this.fps = fps;
		this.totalFrames = Math.max(1, (int) Math.round(seconds * fps)) * this.samples;
		this.accum = this.samples > 1 ? new int[this.width * this.height * 4] : null;
		this.framesSubmitted = 0;
		this.framesWritten = 0;
		this.recentFrames.clear();
		this.lastFrameNanos = 0L;
		this.paceNanos = 0.0;

		Path clips = mc.gameDirectory.toPath().resolve("clips");
		String name = prefix + "-" + STAMP.format(LocalDateTime.now());
		try {
			Files.createDirectories(clips);
			String ffmpeg = findFfmpeg();
			if (ffmpeg != null) {
				Path out = clips.resolve(name + ".mp4");
				this.sink = new FfmpegSink(ffmpeg, out, this.width, this.height, fps);
				this.target = out.toString();
			} else {
				Path dir = clips.resolve(name);
				Files.createDirectories(dir);
				this.sink = new PngSink(dir, this.width, this.height, fps);
				this.target = dir + " (PNG sequence; install ffmpeg to get an .mp4 straight out)";
			}
		} catch (IOException | RuntimeException e) {
			RealisticWater.LOGGER.error("Could not start clip output", e);
			this.sink = null;
			return "Could not start the clip: " + e;
		}

		this.capturing = true;
		this.startedAtNanos = System.nanoTime();
		this.clipBaseNanos = System.nanoTime();
		String frozen = freeze && this.freezeWorld(mc) ? " The world is frozen so only the water moves (/water set renderFreezeWorld false to keep it ticking)." : "";
		RealisticWater.LOGGER.info("Rendering a {}s clip: {} frames at {} fps, {}x{} -> {}",
			String.format("%.2f", seconds), this.totalFrames, fps, this.width, this.height, this.target);
		return String.format("Rendering %.2fs of water: %d frames at %d fps, %dx%d. The game now runs at clip speed, not real "
			+ "time; progress goes to the log and to /water render.%s", seconds, this.totalFrames, fps, this.width, this.height, frozen);
	}

	private boolean freezeWorld(Minecraft mc) {
		MinecraftServer server = mc.getSingleplayerServer();
		if (!WaterSettings.renderFreezeWorld || server == null || server.tickRateManager().isFrozen()) {
			return false;
		}
		this.unfreezeOnStop = true;
		server.execute(() -> server.tickRateManager().setFrozen(true));
		return true;
	}

	private void thawWorld() {
		if (!this.unfreezeOnStop) {
			return;
		}
		this.unfreezeOnStop = false;
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null) {
			server.execute(() -> server.tickRateManager().setFrozen(false));
		}
	}

	public void captureFrame(Minecraft mc, boolean gameAdvanced) {
		if (!this.capturing || !gameAdvanced || held()) {
			return;
		}
		if (mc.level == null) {
			say(this.stop("the world was unloaded"));
			return;
		}
		RenderTarget main = mc.gameRenderer.mainRenderTarget();
		if (main.width != this.width || main.height != this.height) {
			say(this.stop("the window was resized mid-render"));
			return;
		}
		GpuTexture color = main.getColorTexture();
		if (color == null) {
			return;
		}
		if (this.framesSubmitted == 0) {
			mc.gui.hud.getChat().clearMessages(false);
		}
		GpuBuffer buffer = this.takeBuffer(color);
		int index = this.framesSubmitted++;
		this.outstanding++;
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(color, buffer, 0L, () -> this.onFrameRead(buffer, index), 0);
		if (this.framesSubmitted >= this.totalFrames) {
			this.capturing = false;
			RealisticWater.LOGGER.info("All {} frames submitted, waiting for the last readbacks", this.totalFrames);
		} else if (WaterSettings.renderSteadyPreview && this.onDone == null) {
			this.pace();
		}
	}

	private void pace() {
		long now = System.nanoTime();
		if (this.lastFrameNanos != 0L) {
			long took = now - this.lastFrameNanos;
			this.paceNanos = Math.max(took, this.paceNanos * PACE_DECAY);
			long wait = (long) this.paceNanos - took;
			if (wait > 0L) {
				LockSupport.parkNanos(wait);
			}
		}
		this.lastFrameNanos = System.nanoTime();
	}

	private GpuBuffer takeBuffer(GpuTexture color) {
		GpuBuffer free = this.freeBuffers.poll();
		if (free != null && !free.isClosed()) {
			return free;
		}
		long size = (long) this.width * this.height * color.getFormat().blockSize();
		return RenderSystem.getDevice().createBuffer(() -> "Realistic Water clip frame",
			GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
	}

	private void onFrameRead(GpuBuffer buffer, int index) {
		this.outstanding--;
		Sink out = this.sink;
		byte[] frame = null;
		try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
			ByteBuffer data = view.data();
			frame = new byte[data.remaining()];
			data.get(frame);
		} catch (RuntimeException e) {
			RealisticWater.LOGGER.error("Could not read back clip frame {}", index, e);
		}
		this.freeBuffers.add(buffer);
		this.releaseBuffersIfIdle();
		if (out == null) {
			return;
		}
		if (frame != null && this.accum != null) {
			int[] sum = this.accum;
			int n = Math.min(sum.length, frame.length);
			for (int i = 0; i < n; i++) {
				sum[i] += frame[i] & 0xFF;
			}
			if ((index + 1) % this.samples != 0) {
				frame = null;
			} else {
				int half = this.samples / 2;
				for (int i = 0; i < n; i++) {
					frame[i] = (byte) ((sum[i] + half) / this.samples);
					sum[i] = 0;
				}
				for (int i = 3; i < n; i += 4) {
					frame[i] = (byte) 0xFF;
				}
			}
		}
		if (frame != null) {
			try {
				out.frame(frame);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			} catch (RuntimeException e) {
				RealisticWater.LOGGER.error("Clip encoder failed on frame {}", index, e);
				say(this.stop(String.valueOf(e)));
				return;
			}
		}
		this.framesWritten++;
		if (this.framesWritten % this.samples == 0) {
			this.recentFrames.addLast(System.nanoTime());
			while (this.recentFrames.size() > SPEED_WINDOW) {
				this.recentFrames.removeFirst();
			}
		}
		Minecraft.getInstance().getWindow().setTitle(String.format("Rendering water %d/%d - %s - %s left",
			this.framesWritten / this.samples, this.totalFrames / this.samples, this.speed(), this.remaining()));
		if (this.framesWritten % (this.fps * this.samples) == 0) {
			this.logProgress();
		}
		if (this.framesWritten >= this.totalFrames) {
			say(this.finish());
		}
	}

	private double framesPerSecond() {
		if (this.recentFrames.size() >= 2) {
			double span = (this.recentFrames.getLast() - this.recentFrames.getFirst()) / 1.0e9;
			if (span > 0.0) {
				return (this.recentFrames.size() - 1) / span;
			}
		}
		double elapsed = (System.nanoTime() - this.startedAtNanos) / 1.0e9;
		return elapsed > 0.0 ? this.framesWritten / (double) this.samples / elapsed : 0.0;
	}

	private String speed() {
		double perSecond = this.framesPerSecond();
		if (perSecond >= 1.0) {
			return String.format("%.1f frames/s", perSecond);
		}
		if (perSecond * 60.0 >= 1.0) {
			return String.format("%.1f frames/min", perSecond * 60.0);
		}
		return String.format("%.1f frames/hour", perSecond * 3600.0);
	}

	private String remaining() {
		double perSecond = this.framesPerSecond();
		if (perSecond <= 0.0) {
			return "?";
		}
		double left = (this.totalFrames - this.framesWritten) / (double) this.samples / perSecond;
		if (left >= 2.0 * 3600.0) {
			return String.format("%.1fh", left / 3600.0);
		}
		return left >= 90.0 ? String.format("%.0fm", left / 60.0) : String.format("%.0fs", left);
	}

	private void logProgress() {
		RealisticWater.LOGGER.info("Clip {}/{} frames ({} of clip) - {}, about {} left",
			this.framesWritten / this.samples, this.totalFrames / this.samples, String.format("%.1fs", this.framesWritten / this.stepRate()),
			this.speed(), this.remaining());
	}

	private String finish() {
		double elapsed = (System.nanoTime() - this.startedAtNanos) / 1.0e9;
		String note = this.closeSink();
		this.capturing = false;
		this.thawWorld();
		Minecraft.getInstance().updateTitle();
		this.freeBuffersWhenIdle = true;
		this.releaseBuffersIfIdle();
		String message = String.format("Clip done: %d frames (%.2fs at %d fps) rendered in %.0fs -> %s%s",
			this.totalFrames / this.samples, this.totalFrames / this.stepRate(), this.fps, elapsed, this.target, note);
		RealisticWater.LOGGER.info(message);
		this.ended();
		return message;
	}

	public String stop(String why) {
		if (!this.capturing && this.sink == null) {
			return "No clip is being rendered";
		}
		this.capturing = false;
		this.thawWorld();
		Minecraft.getInstance().updateTitle();
		String note = this.closeSink();
		this.freeBuffersWhenIdle = true;
		this.releaseBuffersIfIdle();
		String message = "Clip stopped after " + this.framesWritten / this.samples + " frames (" + why + ") -> " + this.target + note;
		RealisticWater.LOGGER.info(message);
		this.ended();
		return message;
	}

	private void ended() {
		this.accum = null;
		this.samples = 1;
		Runnable done = this.onDone;
		this.onDone = null;
		if (done != null) {
			Minecraft.getInstance().execute(done);
		}
	}

	private String closeSink() {
		Sink out = this.sink;
		this.sink = null;
		if (out == null) {
			return "";
		}
		try {
			return out.close();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return " (interrupted)";
		} catch (Exception e) {
			RealisticWater.LOGGER.error("Could not finish the clip", e);
			return " (encoder error: " + e + ")";
		}
	}

	private void releaseBuffersIfIdle() {
		if (!this.freeBuffersWhenIdle || this.outstanding > 0) {
			return;
		}
		for (GpuBuffer b : this.freeBuffers) {
			b.close();
		}
		this.freeBuffers.clear();
		this.freeBuffersWhenIdle = false;
	}

	public void shutdown() {
		if (this.sink != null) {
			this.closeSink();
		}
		this.capturing = false;
		this.unfreezeOnStop = false;
		this.accum = null;
		this.samples = 1;
		this.onDone = null;
		this.freeBuffersWhenIdle = true;
		this.outstanding = 0;
		this.releaseBuffersIfIdle();
	}

	public String statusLine() {
		if (!this.capturing && this.sink == null) {
			return "Not rendering. /water render <seconds> [fps] captures at a fixed step, so even a simulation that "
				+ "runs at 2 fps comes out as a smooth clip - it just takes longer than real time. /water render start records "
				+ "you playing, then renders it again at full replay quality.";
		}
		double elapsed = (System.nanoTime() - this.startedAtNanos) / 1.0e9;
		return String.format("Rendering frame %d/%d (%.1fs of %.1fs of clip) - %s, about %s left (%.0f min so far) -> %s",
			this.framesWritten / this.samples, this.totalFrames / this.samples, this.framesWritten / this.stepRate(), this.totalFrames / this.stepRate(),
			this.speed(), this.remaining(), elapsed / 60.0, this.target);
	}

	static void say(String message) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (mc.player != null) {
				mc.player.sendSystemMessage(Component.literal(message));
			}
		});
	}

	private static List<String> withWindowsInstalls() {
		List<String> out = new java.util.ArrayList<>(FFMPEG_CANDIDATES);
		if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
			return out;
		}
		String home = System.getProperty("user.home");
		String local = System.getenv("LOCALAPPDATA");
		out.add(home + "\\scoop\\shims\\ffmpeg.exe");
		out.add("C:\\ProgramData\\chocolatey\\bin\\ffmpeg.exe");
		if (local != null) {
			out.add(local + "\\Microsoft\\WinGet\\Links\\ffmpeg.exe");
		}
		List<Path> roots = new java.util.ArrayList<>(List.of(Path.of(home, "ffmpeg"), Path.of("C:\\ffmpeg"),
			Path.of("C:\\Program Files\\ffmpeg"), Path.of(home, "Downloads")));
		if (local != null) {
			roots.add(Path.of(local, "Microsoft", "WinGet", "Packages"));
		}
		for (Path root : roots) {
			if (!Files.isDirectory(root)) {
				continue;
			}
			try (java.util.stream.Stream<Path> found = Files.find(root, 5,
				(p, a) -> a.isRegularFile() && p.getFileName().toString().equalsIgnoreCase("ffmpeg.exe"))) {
				found.limit(3).forEach(p -> out.add(p.toString()));
			} catch (IOException | RuntimeException ignored) {
			}
		}
		return out;
	}

	static @Nullable String findFfmpeg() {
		String typed = WaterSettings.ffmpeg.trim();
		if (typed.length() > 1 && typed.startsWith("\"") && typed.endsWith("\"")) {
			typed = typed.substring(1, typed.length() - 1);
		}
		try {
			if (!typed.isEmpty() && Files.isDirectory(Path.of(typed))) {
				Path dir = Path.of(typed);
				String exe = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win") ? "ffmpeg.exe" : "ffmpeg";
				typed = Files.isRegularFile(dir.resolve(exe)) ? dir.resolve(exe).toString() : dir.resolve("bin").resolve(exe).toString();
			}
		} catch (RuntimeException ignored) {
		}
		List<String> candidates = typed.isEmpty() ? withWindowsInstalls() : List.of(typed);
		for (String candidate : candidates) {
			try {
				Process p = new ProcessBuilder(candidate, "-version").redirectErrorStream(true).start();
				p.getInputStream().readAllBytes();
				if (p.waitFor() == 0) {
					return candidate;
				}
			} catch (IOException | RuntimeException ignored) {
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return null;
			}
		}
		return null;
	}


	private interface Sink {
		void frame(byte[] rgba) throws InterruptedException;

		String close() throws Exception;
	}

	private static final class FfmpegSink implements Sink {
		private static final byte[] END = new byte[0];

		private final Process process;
		private final OutputStream out;
		private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(QUEUE_DEPTH);
		private final Thread writer;
		private final Path output;
		private volatile @Nullable Exception failure;

		FfmpegSink(String ffmpeg, Path output, int width, int height, int fps) throws IOException {
			this.output = output;
			ProcessBuilder pb = new ProcessBuilder(ffmpeg,
				"-hide_banner", "-loglevel", "error", "-y",
				"-f", "rawvideo", "-pixel_format", "rgba",
				"-video_size", width + "x" + height,
				"-framerate", String.valueOf(fps),
				"-i", "-",
				"-vf", "vflip,scale=trunc(iw/2)*2:trunc(ih/2)*2",
				"-c:v", "libx264", "-preset", "medium", "-crf", "16", "-g", String.valueOf(Math.max(1, fps)),
				"-pix_fmt", "yuv420p", "-movflags", "+frag_keyframe+empty_moov+default_base_moof",
				output.toString());
			pb.redirectErrorStream(true);
			this.process = pb.start();
			this.out = this.process.getOutputStream();
			Thread log = new Thread(this::drainOutput, "realistic-water-ffmpeg-log");
			log.setDaemon(true);
			log.start();
			this.writer = new Thread(this::pump, "realistic-water-ffmpeg-writer");
			this.writer.setDaemon(true);
			this.writer.start();
		}

		private void drainOutput() {
			try {
				new String(this.process.getInputStream().readAllBytes()).lines()
					.filter(line -> !line.isBlank())
					.forEach(line -> RealisticWater.LOGGER.warn("ffmpeg: {}", line));
			} catch (IOException ignored) {
			}
		}

		private void pump() {
			try {
				while (true) {
					byte[] frame = this.queue.take();
					if (frame == END) {
						break;
					}
					this.out.write(frame);
				}
				this.out.flush();
			} catch (IOException e) {
				this.failure = e;
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				try {
					this.out.close();
				} catch (IOException ignored) {
				}
			}
		}

		@Override
		public void frame(byte[] rgba) throws InterruptedException {
			Exception f = this.failure;
			if (f != null) {
				throw new IllegalStateException("ffmpeg stopped accepting frames", f);
			}
			this.queue.put(rgba);
		}

		@Override
		public String close() throws Exception {
			this.queue.put(END);
			this.writer.join(30_000L);
			int code = this.process.waitFor();
			if (code != 0) {
				return " (ffmpeg exited with " + code + "; see the log)";
			}
			return String.format(" (%.1f MB)", (Files.exists(this.output) ? Files.size(this.output) : 0L) / 1.0e6);
		}
	}

	private static final class PngSink implements Sink {
		private final Path dir;
		private final int width;
		private final int height;
		private final int fps;
		private final java.util.concurrent.ThreadPoolExecutor pool;
		private int written;

		PngSink(Path dir, int width, int height, int fps) {
			this.dir = dir;
			this.width = width;
			this.height = height;
			this.fps = fps;
			int threads = Math.max(2, Runtime.getRuntime().availableProcessors() - 2);
			java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
			this.pool = new java.util.concurrent.ThreadPoolExecutor(threads, threads, 30L, java.util.concurrent.TimeUnit.SECONDS,
				new ArrayBlockingQueue<>(threads + QUEUE_DEPTH), r -> {
					Thread t = new Thread(r, "realistic-water-png-writer-" + n.incrementAndGet());
					t.setDaemon(true);
					return t;
				}, (task, executor) -> {
					try {
						executor.getQueue().put(task);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					}
				});
		}

		@Override
		public void frame(byte[] rgba) throws InterruptedException {
			int index = this.written++;
			this.pool.execute(() -> this.write(rgba, index));
		}

		private void write(byte[] rgba, int index) {
			try (NativeImage image = new NativeImage(this.width, this.height, false)) {
				for (int y = 0; y < this.height; y++) {
					int row = y * this.width * 4;
					int dstY = this.height - y - 1;
					for (int x = 0; x < this.width; x++) {
						int i = row + x * 4;
						image.setPixelABGR(x, dstY,
							(rgba[i] & 0xFF) | (rgba[i + 1] & 0xFF) << 8 | (rgba[i + 2] & 0xFF) << 16 | 0xFF000000);
					}
				}
				image.writeToFile(this.dir.resolve(String.format("%06d.png", index)));
			} catch (IOException | RuntimeException e) {
				RealisticWater.LOGGER.error("Could not write clip frame {}", index, e);
			}
		}

		@Override
		public String close() throws Exception {
			this.pool.shutdown();
			this.pool.awaitTermination(10L, java.util.concurrent.TimeUnit.MINUTES);
			Files.writeString(this.dir.resolve("encode.sh"), "#!/bin/sh\ncd \"$(dirname \"$0\")\"\nffmpeg -framerate "
				+ this.fps + " -i %06d.png -c:v libx264 -crf 16 -pix_fmt yuv420p clip.mp4\n");
			return " - run encode.sh in that folder, or install ffmpeg and render again for an .mp4 directly";
		}
	}
}
