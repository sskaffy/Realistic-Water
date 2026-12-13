package me.skaffy.client.water;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

public final class ModelShape {
	public record Capsule(double ax, double ay, double az, double bx, double by, double bz, float radius, float vx, float vy, float vz) {
	}

	static final int CAPSULES = 6;
	private static final double LIMB_SPEED = 12.0;

	private record Memory(long frame, long nanos, double[] mids, List<Capsule> capsules) {
	}

	private static final Int2ObjectOpenHashMap<Memory> MEMORY = new Int2ObjectOpenHashMap<>();
	private static long lastPrune;

	private ModelShape() {
	}

	public static boolean modelShaped(Minecraft mc, LivingEntity e) {
		Pose pose = e.getPose();
		if (pose != Pose.STANDING && pose != Pose.CROUCHING) {
			return false;
		}
		if (e instanceof Player) {
			return true;
		}
		return mc.getEntityRenderDispatcher().getRenderer(e) instanceof net.minecraft.client.renderer.entity.HumanoidMobRenderer<?, ?, ?>;
	}

	static List<Capsule> capsules(LivingEntity e, float partialTick, long frame) {
		return capsules(e, partialTick, frame, true);
	}

	public static List<Capsule> capsules(LivingEntity e, float partialTick, long frame, boolean remember) {
		Memory old = remember ? MEMORY.get(e.getId()) : null;
		if (old != null && old.frame == frame) {
			return old.capsules;
		}
		double x = Mth.lerp(partialTick, e.xo, e.getX());
		double y = Mth.lerp(partialTick, e.yo, e.getY());
		double z = Mth.lerp(partialTick, e.zo, e.getZ());
		float s = e.getBbHeight() * 1.04F / 2.0F;
		if (e.isCrouching()) {
			s *= 0.9F;
		}
		float yaw = (float) Math.toRadians(Mth.rotLerp(partialTick, e.yBodyRotO, e.yBodyRot));
		float fx = -Mth.sin(yaw);
		float fz = Mth.cos(yaw);
		float sx = Mth.cos(yaw);
		float sz = Mth.sin(yaw);
		float pos = e.walkAnimation.position(partialTick);
		float speed = Math.min(e.walkAnimation.speed(partialTick), 1.0F);
		float legSwing = Mth.cos(pos * 0.6662F) * 1.4F * speed;
		float armSwing = Mth.cos(pos * 0.6662F) * speed;
		float limb = 0.11F * s;
		double[][] raw = new double[CAPSULES][];
		float[] radius = new float[CAPSULES];
		int k = 0;
		for (int side = -1; side <= 1; side += 2) {
			float a = side < 0 ? legSwing : -legSwing;
			double hx = x + sx * side * 0.119F * s;
			double hz = z + sz * side * 0.119F * s;
			double hy = y + 0.75F * s;
			double leg = 0.75F * s;
			raw[k] = new double[]{hx, hy, hz, hx + fx * Mth.sin(a) * leg, hy - Mth.cos(a) * leg + limb * 0.6F, hz + fz * Mth.sin(a) * leg};
			radius[k++] = limb;
		}
		raw[k] = new double[]{x, y + 0.82F * s, z, x, y + 1.38F * s, z};
		radius[k++] = 0.21F * s;
		for (int side = -1; side <= 1; side += 2) {
			float a = side < 0 ? -armSwing : armSwing;
			double shx = x + sx * side * 0.375F * s;
			double shz = z + sz * side * 0.375F * s;
			double shy = y + 1.375F * s;
			raw[k] = new double[]{shx, shy, shz, shx + fx * Mth.sin(a) * 0.6F * s, shy - Mth.cos(a) * 0.6F * s, shz + fz * Mth.sin(a) * 0.6F * s};
			radius[k++] = limb;
		}
		raw[k] = new double[]{x, y + 1.62F * s, z, x, y + 1.88F * s, z};
		radius[k] = 0.25F * s;

		long now = ClipRecorder.get().nanos();
		double dt = old != null ? (now - old.nanos) / 1.0e9 : 0.0;
		boolean fresh = old != null && dt > 1.0e-4 && dt < 0.25;
		float evx = (float) (e.getX() - e.xo) * 20.0F;
		float evy = (float) (e.getY() - e.yo) * 20.0F;
		float evz = (float) (e.getZ() - e.zo) * 20.0F;
		double[] mids = new double[CAPSULES * 3];
		List<Capsule> out = new ArrayList<>(CAPSULES);
		for (int i = 0; i < CAPSULES; i++) {
			double[] c = raw[i];
			mids[i * 3] = (c[0] + c[3]) * 0.5;
			mids[i * 3 + 1] = (c[1] + c[4]) * 0.5;
			mids[i * 3 + 2] = (c[2] + c[5]) * 0.5;
			float vx = evx;
			float vy = evy;
			float vz = evz;
			if (fresh) {
				vx = (float) Mth.clamp((mids[i * 3] - old.mids[i * 3]) / dt, -LIMB_SPEED, LIMB_SPEED);
				vy = (float) Mth.clamp((mids[i * 3 + 1] - old.mids[i * 3 + 1]) / dt, -LIMB_SPEED, LIMB_SPEED);
				vz = (float) Mth.clamp((mids[i * 3 + 2] - old.mids[i * 3 + 2]) / dt, -LIMB_SPEED, LIMB_SPEED);
			}
			out.add(new Capsule(c[0], c[1], c[2], c[3], c[4], c[5], radius[i], vx, vy, vz));
		}
		if (!remember) {
			return out;
		}
		MEMORY.put(e.getId(), new Memory(frame, now, mids, out));
		if (now - lastPrune > 5_000_000_000L) {
			lastPrune = now;
			MEMORY.int2ObjectEntrySet().removeIf(en -> now - en.getValue().nanos > 2_000_000_000L);
		}
		return out;
	}
}
