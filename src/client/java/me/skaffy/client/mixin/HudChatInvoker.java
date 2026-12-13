package me.skaffy.client.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Hud.class)
public interface HudChatInvoker {
	@Invoker("extractChat")
	void realisticWater$extractChat(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);
}
