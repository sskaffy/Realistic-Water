package me.skaffy.client.water;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.skaffy.RealisticWater;
import me.skaffy.client.mixin.WalkAnimationStateAccessor;
import me.skaffy.client.vk.Vk;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class WaterReplay {
	private static final WaterReplay INSTANCE = new WaterReplay();
	private static final int REVERT_FLAGS = 2 | 16;
	private static final int REPLAY_FLAGS = 3;
	private static final double REVERT_TIMEOUT = 5.0;
	private static final double MIN_WARMUP = 1.5;

	private enum Phase { IDLE, RECORDING, REVERTING, WARMING, RENDERING }

	private record Sample(double t, double x, double y, double z, float yRot, float xRot, float head, float body,
		float walkPos, float walkSpeed, Pose pose, boolean crouch) {
	}

	private record Change(double t, BlockPos pos, BlockState before, BlockState after, boolean echo) {
	}

	private Phase phase = Phase.IDLE;
	private final List<Sample> samples = new ArrayList<>();
	private final List<Change> changes = new ArrayList<>();
	private long startNanos;
	private long phaseNanos;
	private double duration;
	private @Nullable ResourceKey<Level> dimension;
	private int nextChange;
	private double warmed;
	private long lastWarmNanos;
	private boolean unfreeze;
	private boolean hudWasHidden;
	private boolean memoryWait;
	private long memoryWaitSince;
	private static final double MEMORY_GIVE_UP = 60.0;
	private final Map<String, String> savedSettings = new LinkedHashMap<>();
	private double camYaw;
	private double camPitch;
	private double lastClipT = -1.0;
	private @Nullable Sample lastApplied;

	private WaterReplay() {
	}

	public static WaterReplay get() {
		return INSTANCE;
	}

	public boolean isRecording() {
		return this.phase == Phase.RECORDING;
	}

	public boolean idle() {
		return this.phase == Phase.IDLE;
	}

	public double recordedSeconds() {
		return this.phase == Phase.RECORDING ? (System.nanoTime() - this.startNanos) / 1.0e9 : this.duration;
	}

	public int changeCount() {
		return this.changes.size();
	}

	public String phaseLabel() {
		return switch (this.phase) {
			case IDLE -> "Idle";
			case RECORDING -> "Recording";
			case REVERTING -> "Putting the world back";
			case WARMING -> "Rebuilding the water";
			case RENDERING -> "Rendering";
		};
	}

	public boolean driving() {
		return this.phase == Phase.REVERTING || this.phase == Phase.WARMING || this.phase == Phase.RENDERING;
	}

	public boolean waitingForMemory() {
		return this.phase == Phase.RENDERING && WaterWorld.get().memoryStarved();
	}

	public boolean holdingWater() {
		return this.phase == Phase.REVERTING;
	}

	public String startRecording() {
		Minecraft mc = Minecraft.getInstance();
		if (this.phase != Phase.IDLE) {
			return this.phase == Phase.RECORDING ? "Already recording. /water render finish renders it, /water render stop throws it away."
				: "A replay is being rendered. /water render stop stops it.";
		}
		if (ClipRecorder.get().busy()) {
			return "A clip is being rendered. /water render stop cancels it first.";
		}
		if (mc.player == null || mc.level == null) {
			return "Nothing to record yet";
		}
		if (mc.getSingleplayerServer() == null) {
			return "Replay rendering needs a singleplayer world (it puts the blocks back the way they were before replaying).";
		}
		this.samples.clear();
		this.changes.clear();
		this.dimension = mc.level.dimension();
		this.startNanos = System.nanoTime();
		this.phase = Phase.RECORDING;
		RealisticWater.LOGGER.info("Replay recording started");
		return "Recording. Play it out with the normal water; when you're done, /water render finish (or the Finish button / key "
			+ "in /water render) renders it again at full quality. /water render stop throws the recording away.";
	}

	public String finish() {
		if (this.phase != Phase.RECORDING) {
			return "Not recording. /water render start starts a recording.";
		}
		Minecraft mc = Minecraft.getInstance();
		this.duration = (System.nanoTime() - this.startNanos) / 1.0e9;
		if (this.samples.size() < 2 || this.duration < 0.1) {
			this.phase = Phase.IDLE;
			return "The recording is too short to render";
		}
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null || mc.level == null || mc.level.dimension() != this.dimension) {
			this.phase = Phase.IDLE;
			return "Can't replay: the world or dimension changed during the recording";
		}
		this.phase = Phase.REVERTING;
		this.phaseNanos = System.nanoTime();
		this.camYaw = this.samples.getFirst().yRot;
		this.camPitch = this.samples.getFirst().xRot;
		this.lastClipT = -1.0;
		this.lastApplied = null;
		this.memoryWait = false;
		this.memoryWaitSince = 0L;
		this.freeze(server);
		ResourceKey<Level> dim = this.dimension;
		List<Change> undo = new ArrayList<>(this.changes);
		server.execute(() -> {
			ServerLevel level = server.getLevel(dim);
			if (level == null) {
				return;
			}
			for (int i = undo.size() - 1; i >= 0; i--) {
				Change c = undo.get(i);
				level.setBlock(c.pos, c.before, REVERT_FLAGS);
			}
		});
		long playerChanges = this.changes.stream().filter(c -> !c.echo).count();
		RealisticWater.LOGGER.info("Replay: {}s recorded, {} poses, {} block changes ({} by the player or world), putting blocks back",
			String.format("%.2f", this.duration), this.samples.size(), this.changes.size(), playerChanges);
		int frames = (int) Math.round(this.duration * WaterSettings.videoFps());
		return String.format("Recorded %.1fs. Putting the world back and rebuilding the water at replay quality, then rendering "
			+ "%d frames (%d samples each). This takes a long time; progress is in the window title and /water render.",
			this.duration, frames, Math.max(1, WaterSettings.replaySamples));
	}

	public @Nullable String cancel(String why) {
		switch (this.phase) {
			case IDLE -> {
				return null;
			}
			case RECORDING -> {
				this.phase = Phase.IDLE;
				this.samples.clear();
				this.changes.clear();
				return "Recording thrown away (" + why + ")";
			}
			case RENDERING -> {
				return ClipRecorder.get().stop(why);
			}
			default -> {
				this.end();
				return "Replay cancelled (" + why + ")";
			}
		}
	}

	public void blockChanged(ClientLevel level, BlockPos pos, BlockState before, BlockState after, boolean echo) {
		if (this.phase != Phase.RECORDING || level.dimension() != this.dimension) {
			return;
		}
		this.changes.add(new Change((System.nanoTime() - this.startNanos) / 1.0e9, pos.immutable(), before, after, echo));
	}

	public void beforeFrame(Minecraft mc) {
		if (this.phase == Phase.IDLE) {
			return;
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.level.dimension() != this.dimension) {
			String m = this.cancel("the world was left");
			if (m != null) {
				ClipRecorder.say(m);
			}
			return;
		}
		if (this.driving() && mc.mouseHandler.isMouseGrabbed()) {
			mc.mouseHandler.releaseMouse();
		}
		switch (this.phase) {
			case RECORDING -> this.record(mc, player);
			case REVERTING -> {
				this.apply(mc, player, this.samples.getFirst(), 0.0);
				double waited = (System.nanoTime() - this.phaseNanos) / 1.0e9;
				if (this.reverted(mc.level) || waited > REVERT_TIMEOUT) {
					if (waited > REVERT_TIMEOUT) {
						RealisticWater.LOGGER.warn("Replay: not every block came back in time, rendering anyway");
					}
					this.useReplayQuality();
					this.phase = Phase.WARMING;
					this.phaseNanos = System.nanoTime();
					this.warmed = 0.0;
					this.lastWarmNanos = 0L;
					WaterWorld.get().rebuildFromBlocks(mc.level);
				}
			}
			case WARMING -> {
				this.apply(mc, player, this.samples.getFirst(), 0.0);
				long now = System.nanoTime();
				if (this.lastWarmNanos != 0L && !WaterWorld.get().scanning()) {
					this.warmed += Math.min((now - this.lastWarmNanos) / 1.0e9, 0.1);
				}
				this.lastWarmNanos = now;
				double waited = (now - this.phaseNanos) / 1.0e9;
				if (!WaterWorld.get().scanning() && waited >= MIN_WARMUP && this.warmed >= WaterSettings.replayPreroll) {
					this.phase = Phase.RENDERING;
					this.nextChange = 0;
					String m = ClipRecorder.get().startReplay(this.duration, WaterSettings.videoFps(),
						Math.max(1, WaterSettings.replaySamples), this::rendered);
					ClipRecorder.say(m);
					if (!ClipRecorder.get().isRecording()) {
						this.end();
					}
				}
			}
			case RENDERING -> {
				boolean held = this.waitingForMemory();
				boolean starved = held && WaterWorld.get().reallyOutOfMemory();
				if (starved != this.memoryWait) {
					this.memoryWait = starved;
					if (starved) {
						System.gc();
						RealisticWater.LOGGER.warn("Replay out of GPU memory: {}", me.skaffy.client.vk.Vk.describeHeaps());
					}
					String m = starved
						? "Replay paused: the water needs more memory than is free (VRAM up to the limit and system RAM are full). It goes "
							+ "on by itself once memory frees up (close other programs), or /water render stop. Lower replayResolutionScale "
							+ "or replayParticlesPerSide to need less."
						: "Replay going on: the memory was found.";
					RealisticWater.LOGGER.info(m);
					ClipRecorder.say(m);
				}
				long now = System.nanoTime();
				if (!starved) {
					this.memoryWaitSince = 0L;
				} else if (this.memoryWaitSince == 0L) {
					this.memoryWaitSince = now;
				} else if ((now - this.memoryWaitSince) / 1.0e9 > MEMORY_GIVE_UP) {
					String areas = String.join("; ", WaterWorld.get().memoryReport());
					String m = String.format("The replay stopped: for %.0f seconds there was no GPU or system memory left for the water at this "
						+ "quality, and it won't free up by itself. The video up to here is saved. Water: %s", MEMORY_GIVE_UP, areas);
					RealisticWater.LOGGER.warn(m);
					ClipRecorder.say(m);
					ClipRecorder.get().stop("out of memory");
					return;
				}
				if (starved) {
					mc.getWindow().setTitle("Rendering water - waiting for free GPU/system memory");
					java.util.concurrent.locks.LockSupport.parkNanos(100_000_000L);
				}
				double t = ClipRecorder.get().clipSeconds();
				this.apply(mc, player, this.sampleAt(t), t);
				this.replayChanges(mc, t);
			}
			default -> {
			}
		}
	}

	private void record(Minecraft mc, LocalPlayer p) {
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double t = (System.nanoTime() - this.startNanos) / 1.0e9;
		this.samples.add(new Sample(t,
			Mth.lerp(pt, p.xo, p.getX()), Mth.lerp(pt, p.yo, p.getY()), Mth.lerp(pt, p.zo, p.getZ()),
			Mth.lerp(pt, p.yRotO, p.getYRot()), Mth.lerp(pt, p.xRotO, p.getXRot()),
			Mth.rotLerp(pt, p.yHeadRotO, p.yHeadRot), Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot),
			p.walkAnimation.position(pt), p.walkAnimation.speed(pt), p.getPose(), p.isShiftKeyDown()));
	}

	private Sample sampleAt(double t) {
		List<Sample> s = this.samples;
		if (t <= s.getFirst().t) {
			return s.getFirst();
		}
		if (t >= s.getLast().t) {
			return s.getLast();
		}
		int lo = 0;
		int hi = s.size() - 1;
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (s.get(mid).t <= t) {
				lo = mid;
			} else {
				hi = mid;
			}
		}
		Sample a = s.get(lo);
		Sample b = s.get(hi);
		float f = (float) ((t - a.t) / Math.max(b.t - a.t, 1.0e-9));
		return new Sample(t, Mth.lerp(f, a.x, b.x), Mth.lerp(f, a.y, b.y), Mth.lerp(f, a.z, b.z),
			Mth.lerp(f, a.yRot, b.yRot), Mth.lerp(f, a.xRot, b.xRot), Mth.rotLerp(f, a.head, b.head), Mth.rotLerp(f, a.body, b.body),
			Mth.lerp(f, a.walkPos, b.walkPos), Mth.lerp(f, a.walkSpeed, b.walkSpeed), f < 0.5F ? a.pose : b.pose,
			f < 0.5F ? a.crouch : b.crouch);
	}

	private void apply(Minecraft mc, LocalPlayer p, Sample s, double t) {
		double dt = this.lastClipT < 0.0 ? 0.0 : Math.max(t - this.lastClipT, 0.0);
		this.lastClipT = t;
		if (dt <= 0.0) {
			this.camYaw = s.yRot;
			this.camPitch = s.xRot;
		} else {
			double follow = 1.0 - Math.exp(-dt / Math.max(WaterSettings.renderCameraSmoothing, 1.0e-4F));
			this.camYaw += (s.yRot - this.camYaw) * follow;
			this.camPitch += (s.xRot - this.camPitch) * follow;
		}
		Sample prev = this.lastApplied;
		this.lastApplied = s;
		p.setPos(s.x, s.y, s.z);
		p.xo = p.xOld = s.x;
		p.yo = p.yOld = s.y;
		p.zo = p.zOld = s.z;
		if (prev != null && dt > 0.0) {
			double perTick = 1.0 / (20.0 * dt);
			p.setDeltaMovement(new Vec3((s.x - prev.x) * perTick, (s.y - prev.y) * perTick, (s.z - prev.z) * perTick));
		} else {
			p.setDeltaMovement(Vec3.ZERO);
		}
		p.setYRot((float) this.camYaw);
		p.yRotO = (float) this.camYaw;
		p.setXRot((float) this.camPitch);
		p.xRotO = (float) this.camPitch;
		p.yHeadRot = p.yHeadRotO = s.head;
		p.yBodyRot = p.yBodyRotO = s.body;
		p.setShiftKeyDown(s.crouch);
		p.setPose(s.pose);
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		WalkAnimationStateAccessor walk = (WalkAnimationStateAccessor) p.walkAnimation;
		walk.realisticWater$setPositionScale(1.0F);
		walk.realisticWater$setSpeedOld(s.walkSpeed);
		walk.realisticWater$setSpeed(s.walkSpeed);
		walk.realisticWater$setPosition(s.walkPos + s.walkSpeed * (1.0F - pt));
	}

	private boolean reverted(ClientLevel level) {
		Map<BlockPos, BlockState> first = new HashMap<>();
		for (Change c : this.changes) {
			first.putIfAbsent(c.pos, c.before);
		}
		for (Map.Entry<BlockPos, BlockState> e : first.entrySet()) {
			if (level.getBlockState(e.getKey()) != e.getValue()) {
				return false;
			}
		}
		return true;
	}

	private void replayChanges(Minecraft mc, double t) {
		List<Change> due = new ArrayList<>();
		while (this.nextChange < this.changes.size() && this.changes.get(this.nextChange).t <= t) {
			Change c = this.changes.get(this.nextChange++);
			if (!c.echo) {
				due.add(c);
			}
		}
		MinecraftServer server = mc.getSingleplayerServer();
		if (due.isEmpty() || server == null) {
			return;
		}
		ResourceKey<Level> dim = this.dimension;
		server.execute(() -> {
			ServerLevel level = server.getLevel(dim);
			if (level != null) {
				for (Change c : due) {
					level.setBlock(c.pos, c.after, REPLAY_FLAGS);
				}
			}
		});
	}

	private void useReplayQuality() {
		this.savedSettings.clear();
		this.override("ultraResolution", String.valueOf(Math.max(1, Math.round(WaterSettings.ultraResolution * Math.max(WaterSettings.replayResolutionScale, 1.0F)))));
		this.override("ultraParticlesPerSide", String.valueOf(Math.max(WaterSettings.ultraParticlesPerSide, WaterSettings.replayParticlesPerSide)));
		this.override("ultraSolverIterations", String.valueOf(Math.max(WaterSettings.ultraSolverIterations, WaterSettings.replaySolverIterations)));
		this.override("renderMaxStepsPerFrame", String.valueOf(Math.max(WaterSettings.renderMaxStepsPerFrame, 256)));
		if (WaterSettings.replayRayTrace) {
			this.override("ultraRayTrace", "true");
			this.override("ultraFlowLook", "false");
			this.override("ultraTraceSteps", String.valueOf(Math.max(WaterSettings.ultraTraceSteps, WaterSettings.replayTraceSteps)));
		}
		RealisticWater.LOGGER.info("Replay quality: {}", this.savedSettings.keySet().stream()
			.map(k -> {
				try {
					return k + "=" + WaterSettings.get(k);
				} catch (ReflectiveOperationException e) {
					return k;
				}
			}).toList());
	}

	private void override(String name, String value) {
		try {
			String old = WaterSettings.get(name);
			this.savedSettings.putIfAbsent(name, old);
			rawSet(name, value);
		} catch (ReflectiveOperationException | RuntimeException e) {
			RealisticWater.LOGGER.warn("Replay could not set {}", name, e);
		}
	}

	private static void rawSet(String name, String value) throws ReflectiveOperationException {
		java.lang.reflect.Field f = WaterSettings.fields().get(name);
		if (f == null) {
			throw new NoSuchFieldException(name);
		}
		Class<?> type = f.getType();
		if (type == int.class) {
			f.setInt(null, Integer.parseInt(value));
		} else if (type == float.class) {
			f.setFloat(null, Float.parseFloat(value));
		} else if (type == boolean.class) {
			f.setBoolean(null, Boolean.parseBoolean(value));
		} else {
			f.set(null, value);
		}
	}

	private void restoreSettings() {
		for (Map.Entry<String, String> e : this.savedSettings.entrySet()) {
			try {
				rawSet(e.getKey(), e.getValue());
			} catch (ReflectiveOperationException | RuntimeException ex) {
				RealisticWater.LOGGER.warn("Replay could not restore {}", e.getKey(), ex);
			}
		}
		this.savedSettings.clear();
	}

	private void rendered() {
		this.end();
	}

	private void end() {
		Minecraft mc = Minecraft.getInstance();
		this.phase = Phase.IDLE;
		this.restoreSettings();
		MinecraftServer server = mc.getSingleplayerServer();
		if (this.unfreeze && server != null) {
			server.execute(() -> server.tickRateManager().setFrozen(false));
		}
		this.unfreeze = false;
		this.samples.clear();
		this.changes.clear();
		this.lastApplied = null;
		if (mc.level != null) {
			Vk.flushDeferredNow();
			WaterWorld.get().reload(mc.level);
		}
	}

	private static void setHud(Minecraft mc, boolean hidden) {
		if (mc.gui.hud.isHidden() != hidden) {
			mc.gui.hud.toggle();
		}
	}

	private void freeze(MinecraftServer server) {
		if (server.tickRateManager().isFrozen()) {
			this.unfreeze = false;
			return;
		}
		this.unfreeze = true;
		server.execute(() -> server.tickRateManager().setFrozen(true));
	}

	public @Nullable String statusLine() {
		return switch (this.phase) {
			case IDLE -> null;
			case RECORDING -> String.format("Recording for replay: %.1fs, %d block changes so far. /water render finish "
				+ "renders it.", (System.nanoTime() - this.startNanos) / 1.0e9, this.changes.size());
			case REVERTING -> "Replay: putting the world back the way it was";
			case WARMING -> "Replay: rebuilding the water at replay quality";
			case RENDERING -> null;
		};
	}

	public void shutdown() {
		if (this.phase != Phase.IDLE) {
			this.end();
		}
	}
}
