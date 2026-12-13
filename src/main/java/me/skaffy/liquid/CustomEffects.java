package me.skaffy.liquid;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class CustomEffects {
	public static final int INTERVAL = 10;
	private static final int EFFECT_TICKS = 70;

	private CustomEffects() {
	}

	public static void apply(ServerLevel level, Entity entity, CustomLiquid liquid) {
		if (entity.isSpectator()) {
			return;
		}
		if (liquid.on(LiquidParam.BURNS) && !entity.fireImmune()) {
			entity.igniteForSeconds(4.0F);
		}
		float damage = liquid.get(LiquidParam.DAMAGE);
		if (damage > 0.0F) {
			entity.hurtServer(level, liquid.on(LiquidParam.BURNS) ? level.damageSources().inFire() : level.damageSources().magic(),
				damage * INTERVAL / 20.0F);
		}
		int effect = liquid.choice(LiquidParam.EFFECT);
		if (effect > 0 && effect < LiquidParam.Effects.IDS.length && entity instanceof LivingEntity living) {
			BuiltInRegistries.MOB_EFFECT.get(Identifier.withDefaultNamespace(LiquidParam.Effects.IDS[effect]))
				.ifPresent(holder -> living.addEffect(new MobEffectInstance(holder, EFFECT_TICKS, 0, true, true)));
		}
	}
}
