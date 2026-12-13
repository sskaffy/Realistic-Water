package me.skaffy.client.mixin;

import me.skaffy.client.water.ClipRecorder;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@org.spongepowered.asm.mixin.injection.Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
	private void realisticWater$freeMouseInReplay(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (me.skaffy.client.water.WaterReplay.get().driving()) {
			ci.cancel();
		}
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
	private void realisticWater$noWorldClicksInReplay(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (me.skaffy.client.water.WaterReplay.get().driving() && net.minecraft.client.Minecraft.getInstance().gui.screen() == null) {
			ci.cancel();
		}
	}

	@Redirect(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void realisticWater$clipCamera(LocalPlayer player, double dx, double dy) {
		if (me.skaffy.client.water.WaterReplay.get().driving()) {
			return;
		}
		double[] turn = ClipRecorder.get().filterTurn(dx, dy);
		player.turn(turn[0], turn[1]);
	}
}
