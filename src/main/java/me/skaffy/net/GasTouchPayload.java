package me.skaffy.net;

import me.skaffy.RealisticWater;
import me.skaffy.liquid.CustomEffects;
import me.skaffy.liquid.CustomLiquid;
import me.skaffy.liquid.CustomLiquids;
import me.skaffy.liquid.MaterialForm;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public record GasTouchPayload(int slot, boolean self, int[] entities) implements CustomPacketPayload {
	public static final Type<GasTouchPayload> TYPE = new Type<>(RealisticWater.id("gas_touch"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GasTouchPayload> CODEC = StreamCodec.of(GasTouchPayload::write, GasTouchPayload::read);
	public static final int MAX_ENTITIES = 128;
	private static final double RANGE = 96.0;

	private static void write(RegistryFriendlyByteBuf buf, GasTouchPayload payload) {
		buf.writeVarInt(payload.slot);
		buf.writeBoolean(payload.self);
		buf.writeVarInt(payload.entities.length);
		for (int id : payload.entities) {
			buf.writeVarInt(id);
		}
	}

	private static GasTouchPayload read(RegistryFriendlyByteBuf buf) {
		int slot = buf.readVarInt();
		boolean self = buf.readBoolean();
		int[] entities = new int[Math.min(buf.readVarInt(), MAX_ENTITIES)];
		for (int i = 0; i < entities.length; i++) {
			entities[i] = buf.readVarInt();
		}
		return new GasTouchPayload(slot, self, entities);
	}

	@Override
	public Type<GasTouchPayload> type() {
		return TYPE;
	}

	public void apply(ServerPlayer player, boolean authority) {
		ServerLevel level = player.level();
		CustomLiquid gas = CustomLiquids.get(level, this.slot);
		if (gas == null || !gas.is(MaterialForm.GAS)) {
			return;
		}
		if (this.self && !player.isCreative()) {
			CustomEffects.apply(level, player, gas);
		}
		if (!authority) {
			return;
		}
		for (int id : this.entities) {
			Entity entity = level.getEntity(id);
			if (entity instanceof LivingEntity && entity != player && entity.distanceToSqr(player) <= RANGE * RANGE) {
				CustomEffects.apply(level, entity, gas);
			}
		}
	}
}
