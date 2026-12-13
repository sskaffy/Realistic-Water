package me.skaffy.client.mixin;

import me.skaffy.client.water.ClipRecorder;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Gui.class)
public class GuiRenderCaptureMixin {
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
	private void realisticWater$screenAfterCapture(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (ClipRecorder.get().isRecording()) {
			return;
		}
		screen.extractRenderStateWithTooltipAndSubtitles(graphics, mouseX, mouseY, a);
	}
}
