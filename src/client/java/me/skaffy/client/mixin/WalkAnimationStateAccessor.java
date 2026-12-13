package me.skaffy.client.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
	@Accessor("speedOld")
	void realisticWater$setSpeedOld(float value);

	@Accessor("speed")
	void realisticWater$setSpeed(float value);

	@Accessor("position")
	void realisticWater$setPosition(float value);

	@Accessor("positionScale")
	void realisticWater$setPositionScale(float value);
}
