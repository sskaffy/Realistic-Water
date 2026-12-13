package me.skaffy.client.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import me.skaffy.client.water.ClipRecorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public class FramerateLimitTrackerMixin {
	@Inject(method = "getThrottleReason", at = @At("HEAD"), cancellable = true)
	private void realisticWater$noThrottleWhileRendering(CallbackInfoReturnable<FramerateLimitTracker.FramerateThrottleReason> cir) {
		if (ClipRecorder.get().isRecording()) {
			cir.setReturnValue(FramerateLimitTracker.FramerateThrottleReason.NONE);
		}
	}

	@Inject(method = "getFramerateLimit", at = @At("HEAD"), cancellable = true)
	private void realisticWater$uncappedWhileRendering(CallbackInfoReturnable<Integer> cir) {
		if (ClipRecorder.get().isRecording()) {
			cir.setReturnValue(260);
		}
	}
}
