package me.skaffy.client.water;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import me.skaffy.RealisticWater;
import me.skaffy.client.vk.Vk;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

public final class RenderScreen extends OptionsSubScreen {
	private enum Tab {
		RECORD("Record"),
		QUALITY("Quality"),
		VIDEO("In the video"),
		KEYS("Keys"),
		PC("My PC");

		final String label;

		Tab(String label) {
			this.label = label;
		}
	}

	private static Tab lastTab = Tab.RECORD;
	private static boolean openPending;
	private static String clipSeconds = "10";

	private final Tab tab;
	private final List<Runnable> refreshers = new ArrayList<>();
	private @Nullable String listening;
	private int refreshTimer;

	RenderScreen(@Nullable Screen lastScreen, @Nullable Tab tab) {
		super(lastScreen, Minecraft.getInstance().options, Component.literal("Water Render"));
		this.tab = tab == null ? lastTab : tab;
		lastTab = this.tab;
	}

	public static void openNextTick() {
		openPending = true;
	}


	public static String stopOrClear() {
		String replay = WaterReplay.get().cancel("stopped");
		return replay != null ? replay : ClipRecorder.get().stop("stopped");
	}

	private static String startOrFinish() {
		WaterReplay r = WaterReplay.get();
		return r.isRecording() ? r.finish() : r.startRecording();
	}


	private static final boolean[] keyWasDown = new boolean[2];

	public static void tick(Minecraft mc) {
		if (openPending) {
			openPending = false;
			mc.gui.setScreen(new RenderScreen(mc.gui.screen(), lastTab));
		}
		boolean inGame = mc.gui.screen() == null && mc.player != null;
		if (pressed(0, WaterSettings.renderKeyStartFinish, inGame)) {
			ClipRecorder.say(startOrFinish());
		}
		if (pressed(1, WaterSettings.renderKeyStop, inGame)) {
			ClipRecorder.say(stopOrClear());
		}
	}

	private static boolean pressed(int slot, String keyName, boolean inGame) {
		InputConstants.Key key = key(keyName);
		boolean down = key != null && key.getType() == InputConstants.Type.KEYBOARD && key.getValue() > 0 && InputConstants.isKeyDown(key.getValue());
		boolean fire = down && !keyWasDown[slot] && inGame;
		keyWasDown[slot] = down;
		return fire;
	}

	private static InputConstants.@Nullable Key key(String name) {
		if (name == null || name.isEmpty()) {
			return null;
		}
		try {
			return InputConstants.getKey(name);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static Component keyLabel(String name) {
		InputConstants.Key key = key(name);
		return key == null ? Component.literal("not set").withStyle(ChatFormatting.GRAY) : key.getDisplayName().copy().withStyle(ChatFormatting.YELLOW);
	}


	@Override
	protected void addTitle() {
		this.layout.setHeaderHeight(52);
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(6));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title.copy().withStyle(ChatFormatting.BOLD), this.font));
		LinearLayout tabs = header.addChild(LinearLayout.horizontal().spacing(2));
		for (Tab t : Tab.values()) {
			boolean selected = t == this.tab;
			MutableComponent label = Component.literal(t.label);
			Button b = Button.builder(selected ? label.withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE) : label, button -> {
				if (!selected) {
					this.minecraft.gui.setScreen(new RenderScreen(this.lastScreen, t));
				}
			}).width(Math.max(52, this.font.width(t.label) + 16)).build();
			tabs.addChild(b);
		}
	}

	@Override
	protected void addOptions() {
		switch (this.tab) {
			case RECORD -> this.addRecord();
			case QUALITY -> this.addQuality();
			case VIDEO -> this.addSettings(WaterSettingsInfo.names("On screen in renders"));
			case KEYS -> this.addKeys();
			case PC -> this.addPc();
		}
	}

	@Override
	protected void addFooter() {
		LinearLayout buttons = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		Button settings = Button.builder(Component.literal("Water settings..."), button -> this.minecraft.gui.setScreen(new WaterSettingsScreen(new RenderScreen(this.lastScreen, this.tab), ""))).build();
		settings.setTooltip(Tooltip.create(Component.literal("The normal /water settings (water look, simulation, ffmpeg path...).")));
		buttons.addChild(settings);
		buttons.addChild(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).build());
	}

	@Override
	public void removed() {
		super.removed();
		WaterSettings.save();
	}

	@Override
	public void tick() {
		super.tick();
		if (--this.refreshTimer <= 0) {
			this.refreshTimer = 10;
			for (Runnable r : this.refreshers) {
				r.run();
			}
		}
	}

	private StringWidget line(Supplier<Component> text) {
		StringWidget w = new StringWidget(310, 20, text.get(), this.font);
		this.refreshers.add(() -> w.setMessage(text.get()));
		return w;
	}

	private StringWidget line(Component text) {
		return new StringWidget(310, 20, text, this.font);
	}

	private static Component grey(String s) {
		return Component.literal(s).withStyle(ChatFormatting.GRAY);
	}

	private void addSettings(List<String> names) {
		List<AbstractWidget> widgets = new ArrayList<>();
		for (String name : names) {
			WaterSettingsInfo.Info info = WaterSettingsInfo.get(name);
			if (info != null) {
				widgets.add(WaterSettingsScreen.createWidget(this.font, info, () -> this.minecraft.gui.setScreen(new RenderScreen(this.lastScreen, this.tab))));
			}
		}
		this.list.addSmall(widgets);
	}


	private void addRecord() {
		WaterReplay replay = WaterReplay.get();
		ClipRecorder clip = ClipRecorder.get();
		this.list.addHeader(Component.literal("Replay render"));
		this.list.addBig(this.line(() -> {
			if (clip.busy()) {
				List<String> lines = clip.overlayLines();
				return Component.literal(lines.isEmpty() ? "Rendering" : lines.getFirst());
			}
			if (replay.isRecording()) {
				return Component.literal(String.format(Locale.ROOT, "Recording: %.1f s, %d block changes", replay.recordedSeconds(), replay.changeCount()));
			}
			return replay.idle() ? grey("Nothing recorded yet") : Component.literal(replay.phaseLabel() + "...");
		}));
		Button start = Button.builder(Component.literal("Start recording"), b -> this.runAndClose(replay::startRecording)).build();
		start.setTooltip(Tooltip.create(Component.literal("Closes this screen and records you playing with the normal water. "
			+ "When you're done, Finish renders it again at full replay quality. Same as /water render start.")));
		Button finish = Button.builder(Component.literal("Finish & render"), b -> this.runAndClose(replay::finish)).build();
		finish.setTooltip(Tooltip.create(Component.literal("Ends the recording, puts the world back the way it was and renders it "
			+ "at the Quality tab's settings. Same as /water render finish.")));
		this.list.addSmall(start, finish);
		Button clear = Button.builder(Component.literal("Clear recording"), b -> this.runAndStay(RenderScreen::stopOrClear)).build();
		clear.setTooltip(Tooltip.create(Component.literal("Throws the recording away without rendering it.")));
		Button stop = Button.builder(Component.literal("Stop render"), b -> this.runAndStay(RenderScreen::stopOrClear)).build();
		stop.setTooltip(Tooltip.create(Component.literal("Stops a running render. The video up to there is kept. Same as /water render stop.")));
		this.list.addSmall(clear, stop);
		this.refreshers.add(() -> {
			boolean busy = clip.busy() || !replay.idle() && !replay.isRecording();
			start.active = replay.idle() && !clip.busy();
			finish.active = replay.isRecording();
			clear.active = replay.isRecording();
			stop.active = busy;
		});

		this.list.addHeader(Component.literal("Quick clip"));
		this.list.addBig(this.line(grey("Records what happens right now at a fixed step, without a replay.")));
		EditBox seconds = new EditBox(this.font, 150, 20, Component.literal("Seconds"));
		seconds.setValue(clipSeconds);
		seconds.setResponder(s -> clipSeconds = s);
		seconds.setTooltip(Tooltip.create(Component.literal("Length of the clip in seconds")));
		Button clipButton = Button.builder(Component.literal("Render clip"), b -> {
			double s;
			try {
				s = Double.parseDouble(clipSeconds);
			} catch (NumberFormatException e) {
				s = 0.0;
			}
			if (s < 0.05) {
				return;
			}
			double len = s;
			this.runAndClose(() -> clip.start(len, WaterSettings.videoFps()));
		}).build();
		clipButton.setTooltip(Tooltip.create(Component.literal("Closes this screen and renders the next seconds as a smooth video, "
			+ "however slowly the water runs. Same as /water render <seconds>.")));
		this.list.addSmall(seconds, clipButton);
		this.refreshers.add(() -> clipButton.active = replay.idle() && !clip.busy());

		this.list.addHeader(Component.literal("Videos"));
		Button folder = Button.builder(Component.literal("Open videos folder"), b -> {
			Path dir = this.minecraft.gameDirectory.toPath().resolve("clips");
			try {
				Files.createDirectories(dir);
			} catch (java.io.IOException e) {
				RealisticWater.LOGGER.warn("Couldn't create {}", dir, e);
			}
			Blaze3D.openPath(dir);
		}).build();
		this.list.addBig(folder);
		this.list.addBig(this.line(grey("Commands: /water render start, finish, stop")));
	}

	private void runAndClose(Supplier<String> action) {
		String message = action.get();
		this.onClose();
		ClipRecorder.say(message);
	}

	private void runAndStay(Supplier<String> action) {
		ClipRecorder.say(action.get());
		this.refreshTimer = 0;
	}


	private void addQuality() {
		this.list.addHeader(Component.literal("Video"));
		this.addSettings(List.of("replayFps", "replay30Fps", "replaySamples", "replayPreroll"));
		this.list.addHeader(Component.literal("Water detail in the replay"));
		this.addSettings(List.of("replayResolutionScale", "replayParticlesPerSide", "replaySolverIterations", "replayRayTrace", "replayTraceSteps"));
		this.list.addHeader(Component.literal("Memory"));
		this.addSettings(List.of("replayFastMemory", "replaySparseGrid"));
		this.list.addHeader(Component.literal("While recording"));
		this.addSettings(WaterSettingsInfo.names("Clip recording"));
		List<String> rest = new ArrayList<>(WaterSettingsInfo.names("Replay render"));
		rest.removeAll(List.of("replayFps", "replay30Fps", "replaySamples", "replayPreroll", "replayResolutionScale", "replayParticlesPerSide",
			"replaySolverIterations", "replayRayTrace", "replayTraceSteps", "replayFastMemory", "replaySparseGrid"));
		if (!rest.isEmpty()) {
			this.list.addHeader(Component.literal("More"));
			this.addSettings(rest);
		}
		this.list.addHeader(Component.literal("Saving the video (ffmpeg)"));
		WaterSettingsInfo.Info ffmpeg = WaterSettingsInfo.get("ffmpeg");
		this.list.addBig(WaterSettingsScreen.createWidget(this.font, ffmpeg, () -> {
		}));
		this.list.addBig(this.line(() -> ffmpegLine()));
		Button check = Button.builder(Component.literal("Check ffmpeg"), b -> checkFfmpeg()).build();
		check.setTooltip(Tooltip.create(Component.literal("Looks for ffmpeg (the path above, or the usual places when it is empty). "
			+ "Without it, videos are saved as numbered PNG pictures instead.")));
		this.list.addBig(check);
		if (ffmpegState == null) {
			checkFfmpeg();
		}
	}

	private static volatile @Nullable String ffmpegState;
	private static volatile boolean ffmpegChecking;

	private static void checkFfmpeg() {
		if (ffmpegChecking) {
			return;
		}
		ffmpegChecking = true;
		ffmpegState = "";
		Thread t = new Thread(() -> {
			try {
				String found = ClipRecorder.findFfmpeg();
				ffmpegState = found == null ? "-" : found;
			} catch (RuntimeException e) {
				ffmpegState = "-";
			} finally {
				ffmpegChecking = false;
			}
		}, "realistic-water-ffmpeg-check");
		t.setDaemon(true);
		t.start();
	}

	private static Component ffmpegLine() {
		String s = ffmpegState;
		if (s == null || s.isEmpty()) {
			return grey("Looking for ffmpeg...");
		}
		if (s.equals("-")) {
			return Component.literal("ffmpeg not found: videos are saved as PNG pictures").withStyle(ChatFormatting.GOLD);
		}
		return Component.literal("Using " + s).withStyle(ChatFormatting.GREEN);
	}


	private void addKeys() {
		this.list.addHeader(Component.literal("Keys"));
		this.list.addBig(this.line(grey("Work while playing (not in menus or chat). Not in Minecraft's controls.")));
		this.keyRow("renderKeyStartFinish", "Start / finish");
		this.keyRow("renderKeyStop", "Stop / clear");
	}

	private void keyRow(String setting, String label) {
		Button bind = Button.builder(Component.empty(), b -> {
			this.listening = setting;
			this.refreshTimer = 0;
		}).build();
		WaterSettingsInfo.Info info = WaterSettingsInfo.get(setting);
		if (info != null) {
			bind.setTooltip(Tooltip.create(Component.literal(info.description() + " Click, then press a key; Esc cancels.")));
		}
		Button unbind = Button.builder(Component.literal("Unbind"), b -> {
			setSetting(setting, "-");
			this.listening = null;
			this.refreshTimer = 0;
		}).build();
		this.refreshers.add(() -> {
			String value = setting.equals("renderKeyStop") ? WaterSettings.renderKeyStop : WaterSettings.renderKeyStartFinish;
			bind.setMessage(setting.equals(this.listening)
				? Component.literal("> press a key <").withStyle(ChatFormatting.YELLOW)
				: Component.literal(label + ": ").append(keyLabel(value)));
			unbind.active = !value.isEmpty();
		});
		this.list.addSmall(bind, unbind);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.listening != null) {
			if (event.key() != InputConstants.KEY_ESCAPE) {
				InputConstants.Key key = InputConstants.getKey(event);
				setSetting(this.listening, key.getName());
				keyWasDown[this.listening.equals("renderKeyStop") ? 1 : 0] = true;
			}
			this.listening = null;
			this.refreshTimer = 0;
			return true;
		}
		return super.keyPressed(event);
	}

	private static void setSetting(String name, String value) {
		try {
			WaterSettings.set(name, value);
			WaterSettings.save();
		} catch (ReflectiveOperationException | NumberFormatException e) {
			RealisticWater.LOGGER.warn("Couldn't set {}", name, e);
		}
	}


	private static volatile String @Nullable [] hardware;

	private static void loadHardware() {
		if (hardware != null) {
			return;
		}
		hardware = new String[]{"CPU: reading...", ""};
		Thread t = new Thread(() -> {
			String cpu;
			String ram;
			try {
				oshi.hardware.HardwareAbstractionLayer hw = new oshi.SystemInfo().getHardware();
				oshi.hardware.CentralProcessor p = hw.getProcessor();
				cpu = p.getProcessorIdentifier().getName().trim() + " (" + p.getPhysicalProcessorCount() + " cores, "
					+ p.getLogicalProcessorCount() + " threads)";
				ram = gb(hw.getMemory().getTotal());
			} catch (Throwable e) {
				cpu = System.getenv().getOrDefault("PROCESSOR_IDENTIFIER", "unknown") + " (" + Runtime.getRuntime().availableProcessors() + " threads)";
				ram = "";
			}
			hardware = new String[]{cpu, ram};
		}, "realistic-water-hardware");
		t.setDaemon(true);
		t.start();
	}

	private static String gb(long bytes) {
		return String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
	}

	private void addPc() {
		loadHardware();
		String gpu = Vk.deviceDescription();
		this.list.addHeader(Component.literal("Your PC"));
		this.list.addBig(this.line(() -> Component.literal("CPU: ").append(Component.literal(hardware[0]).withStyle(ChatFormatting.WHITE))));
		this.list.addBig(this.line(Component.literal("GPU: ").append(Component.literal(gpu == null ? "unknown" : gpu).withStyle(ChatFormatting.WHITE))));
		this.list.addBig(this.line(() -> {
			long[] h = Vk.heapTotals();
			String ramTotal = hardware[1];
			if (ramTotal.isEmpty() && java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
				ramTotal = gb(os.getTotalMemorySize());
			}
			return Component.literal("VRAM " + (h == null ? "?" : gb(h[0])) + "   RAM " + ramTotal);
		}));

		this.list.addHeader(Component.literal("What the water can use"));
		StringWidget vram = this.line(() -> {
			long[] h = Vk.heapTotals();
			if (h == null) {
				return grey("VRAM: unknown");
			}
			long limit = Math.min(Vk.vramLimitBytes(), h[0]);
			return Component.literal("VRAM: up to " + gb(limit) + " (game uses " + gb(h[1]) + ", water " + gb(h[3]) + ")");
		});
		vram.setTooltip(Tooltip.create(Component.literal("Dedicated graphics memory the mod may fill before new water memory goes to "
			+ "system RAM (the limit below; automatic = 90% of the card, leaving at least 1 GB). The driver also caps it: it lets the "
			+ "game use what the line below says.")));
		this.list.addBig(vram);
		StringWidget budget = this.line(() -> {
			long[] h = Vk.heapTotals();
			return h == null ? grey("Driver allows: unknown") : Component.literal("Driver allows the game " + gb(h[2]) + " of VRAM right now");
		});
		budget.setTooltip(Tooltip.create(Component.literal("Windows and the graphics driver decide this; other programs using the GPU lower it.")));
		this.list.addBig(budget);
		StringWidget shared = this.line(() -> {
			long[] h = Vk.heapTotals();
			if (h == null || h[4] == 0L) {
				return grey("System RAM for the GPU: unknown");
			}
			return Component.literal("System RAM for the GPU: up to " + gb(Math.min(h[4], h[6])) + " (water " + gb(h[7]) + ")");
		});
		shared.setTooltip(Tooltip.create(Component.literal("When VRAM is full, water memory spills into system RAM (Windows' \"shared GPU "
			+ "memory\", about half your RAM). The GPU reads it more slowly. Fast mode in the Quality tab keeps replays in VRAM only.")));
		this.list.addBig(shared);
		this.list.addBig(this.line(() -> {
			if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
				return Component.literal("Free RAM now: " + gb(os.getFreeMemorySize()) + " (the mod always leaves 2 GB)");
			}
			return grey("Free RAM: unknown");
		}));
		StringWidget buffer = this.line(Component.literal("Biggest single GPU buffer: " + gb(Vk.maxBufferBytes())));
		buffer.setTooltip(Tooltip.create(Component.literal("The driver's limit for one piece of GPU memory. Huge water areas are split "
			+ "across several buffers to get around it.")));
		this.list.addBig(buffer);
		this.list.addBig(this.line(() -> {
			Runtime rt = Runtime.getRuntime();
			return Component.literal("Java memory: " + gb(rt.totalMemory() - rt.freeMemory()) + " of " + gb(rt.maxMemory()))
				.withStyle(ChatFormatting.GRAY);
		}));
		this.list.addBig(this.line(grey("Video encoding uses " + Math.max(1, Runtime.getRuntime().availableProcessors() - 2) + " CPU threads")));

		this.list.addHeader(Component.literal("Limits"));
		this.addSettings(List.of("vramLimitGb", "replayFastMemory"));
	}
}
