package me.skaffy.client.water;

import java.util.List;
import me.skaffy.RealisticWater;
import me.skaffy.client.mixin.GameRendererGuiAccessor;
import me.skaffy.client.mixin.HudChatInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

public final class RenderOverlay {
	private static boolean broken;
	private static boolean afterCapture;

	private RenderOverlay() {
	}

	public static boolean drawingAfterCapture() {
		return afterCapture;
	}

	public static void draw(Minecraft mc) {
		if (broken) {
			return;
		}
		boolean capturing = ClipRecorder.get().isRecording();
		boolean progress = WaterSettings.renderProgressOnScreen && (ClipRecorder.rendering() || WaterReplay.get().isRecording());
		boolean chat = capturing && !WaterSettings.renderShowChat && mc.level != null;
		Screen screen = capturing ? mc.gui.screen() : null;
		List<String> lines = progress ? ClipRecorder.get().overlayLines() : List.of();
		if (lines.isEmpty() && !chat && screen == null) {
			return;
		}
		afterCapture = true;
		try {
			GuiRenderState state = mc.gameRenderer.gameRenderState().guiRenderState;
			int mouseX = (int) mc.mouseHandler.getScaledXPos(mc.getWindow());
			int mouseY = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
			GuiGraphicsExtractor g = new GuiGraphicsExtractor(mc, state, mouseX, mouseY);
			if (chat) {
				((HudChatInvoker) mc.gui.hud).realisticWater$extractChat(g, mc.getDeltaTracker());
			}
			if (screen != null) {
				screen.extractRenderStateWithTooltipAndSubtitles(g, mouseX, mouseY, mc.getDeltaTracker().getGameTimeDeltaTicks());
			}
			if (!lines.isEmpty()) {
				g.nextStratum();
				int x = 4;
				int y = 4;
				int width = 0;
				for (String line : lines) {
					width = Math.max(width, mc.font.width(line));
				}
				g.fill(x - 3, y - 3, x + width + 3, y + lines.size() * 10 + 1, 0x90000000);
				for (String line : lines) {
					g.text(mc.font, line, x, y, 0xFFFFFFFF, true);
					y += 10;
				}
			}
			((GameRendererGuiAccessor) mc.gameRenderer).realisticWater$guiRenderer().render();
		} catch (RuntimeException e) {
			broken = true;
			RealisticWater.LOGGER.warn("Could not draw after the render capture; progress stays in the window title", e);
		} finally {
			afterCapture = false;
		}
	}
}
