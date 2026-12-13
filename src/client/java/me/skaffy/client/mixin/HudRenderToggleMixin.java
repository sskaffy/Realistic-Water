package me.skaffy.client.mixin;

import me.skaffy.client.water.ClipRecorder;
import me.skaffy.client.water.WaterSettings;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudRenderToggleMixin {
	@Inject(method = "extractChat", at = @At("HEAD"), cancellable = true)
	private void realisticWater$chat(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowChat, ci);
	}

	@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
	private void realisticWater$crosshair(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowCrosshair, ci);
	}

	@Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true)
	private void realisticWater$hotbar(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowHotbar, ci);
	}

	@Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
	private void realisticWater$effects(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowEffects, ci);
	}

	@Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
	private void realisticWater$bossBars(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowBossBars, ci);
	}

	@Inject(method = "extractScoreboardSidebar", at = @At("HEAD"), cancellable = true)
	private void realisticWater$scoreboard(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowScoreboard, ci);
	}

	@Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
	private void realisticWater$actionBar(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowMessages, ci);
	}

	@Inject(method = "extractTitle", at = @At("HEAD"), cancellable = true)
	private void realisticWater$title(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowMessages, ci);
	}

	@Inject(method = "extractSubtitleOverlay", at = @At("HEAD"), cancellable = true)
	private void realisticWater$subtitles(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowMessages, ci);
	}

	@Inject(method = "extractTabList", at = @At("HEAD"), cancellable = true)
	private void realisticWater$tabList(CallbackInfo ci) {
		hideUnless(WaterSettings.renderShowMessages, ci);
	}

	private static void hideUnless(boolean shown, CallbackInfo ci) {
		if (!shown && ClipRecorder.get().isRecording() && !me.skaffy.client.water.RenderOverlay.drawingAfterCapture()) {
			ci.cancel();
		}
	}
}
