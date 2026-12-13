package me.skaffy.net;

import me.skaffy.RealisticWater;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public record CustomGasPayload(int slot, double x, double y, double z, float blocks) implements CustomPacketPayload {
	public static final Type<CustomGasPayload> TYPE = new Type<>(RealisticWater.id("custom_gas"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CustomGasPayload> CODEC = StreamCodec.of(CustomGasPayload::write, CustomGasPayload::read);
	private static final double RANGE = 160.0;

	private static void write(RegistryFriendlyByteBuf buf, CustomGasPayload payload) {
		buf.writeVarInt(payload.slot);
		buf.writeDouble(payload.x);
		buf.writeDouble(payload.y);
		buf.writeDouble(payload.z);
		buf.writeFloat(payload.blocks);
	}

	private static CustomGasPayload read(RegistryFriendlyByteBuf buf) {
		return new CustomGasPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), Math.min(Math.max(buf.readFloat(), 0.0F), 64.0F));
	}

	@Override
	public Type<CustomGasPayload> type() {
		return TYPE;
	}

	public static void release(ServerLevel level, int slot, double x, double y, double z, float blocks) {
		CustomGasPayload payload = new CustomGasPayload(slot, x, y, z, blocks);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(x, y, z) <= RANGE * RANGE && ServerPlayNetworking.canSend(player, TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
