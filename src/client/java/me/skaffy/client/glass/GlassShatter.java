package me.skaffy.client.glass;

import java.util.List;
import java.util.Set;
import me.skaffy.ModContent;
import me.skaffy.block.CustomGlassBlock;
import me.skaffy.client.water.WaterSettings;
import me.skaffy.liquid.CustomLiquid;
import me.skaffy.liquid.CustomLiquids;
import me.skaffy.liquid.LiquidParam;
import me.skaffy.liquid.MaterialForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class GlassShatter {
	private static final double RANGE = 64.0;
	private static final int BUDGET_PER_TICK = 3000;
	private static final float VANILLA_SIZE = 0.09F;

	private static long budgetTick = Long.MIN_VALUE;
	private static int budgetLeft;
	private static int[] glassColours = new int[0];

	private GlassShatter() {
	}

	private static @org.jspecify.annotations.Nullable BlockTintSource tint;

	public static void register(Minecraft mc) {
		tint = new BlockTintSource() {
			@Override
			public int color(final BlockState state) {
				BlockState target = CustomBlockModel.copied(state);
				BlockTintSource own = target != null ? mc.getBlockColors().getTintSource(target, 0) : null;
				return multiply(colourOf(CustomGlassBlock.slot(state)), own != null ? own.color(target) : -1);
			}

			@Override
			public int colorInWorld(final BlockState state, final BlockAndTintGetter level, final BlockPos pos) {
				BlockState target = CustomBlockModel.copied(state);
				BlockTintSource own = target != null ? mc.getBlockColors().getTintSource(target, 0) : null;
				return multiply(colourOf(CustomGlassBlock.slot(state)), own != null ? own.colorInWorld(target, level, pos) : -1);
			}

			@Override
			public int colorAsTerrainParticle(final BlockState state, final BlockAndTintGetter level, final BlockPos pos) {
				BlockState target = CustomBlockModel.copied(state);
				BlockTintSource own = target != null ? mc.getBlockColors().getTintSource(target, 0) : null;
				return multiply(colourOf(CustomGlassBlock.slot(state)), own != null ? own.colorAsTerrainParticle(target, level, pos) : -1);
			}

			@Override
			public Set<Property<?>> relevantProperties() {
				return Set.of(CustomGlassBlock.SLOT);
			}
		};
		mc.getBlockColors().register(List.of(tint), ModContent.CUSTOM_GLASS);
	}

	private static int multiply(int rgb, int other) {
		int r = ((rgb >> 16) & 0xFF) * ((other >> 16) & 0xFF) / 255;
		int g = ((rgb >> 8) & 0xFF) * ((other >> 8) & 0xFF) / 255;
		int b = (rgb & 0xFF) * (other & 0xFF) / 255;
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static int colourOf(int slot) {
		CustomLiquid glass = CustomLiquids.client(slot);
		if (glass == null) {
			return 0xC850C8;
		}
		return glass.on(LiquidParam.TINT) ? glass.color() : 0xFFFFFF;
	}

	public static void definitionsChanged(Minecraft mc) {
		int[] now = new int[CustomLiquid.MAX_SLOTS];
		for (int slot = 0; slot < now.length; slot++) {
			CustomLiquid glass = CustomLiquids.client(slot);
			now[slot] = glass != null && glass.is(MaterialForm.GLASS) ? (glass.color() * 31 + glass.block().hashCode()) * 2
				+ (glass.on(LiquidParam.TINT) ? 1 : 0) : -1;
		}
		boolean changed = glassColours.length != now.length;
		for (int k = 0; !changed && k < now.length; k++) {
			changed = glassColours[k] != now[k];
		}
		glassColours = now;
		if (changed && mc.level != null) {
			mc.levelExtractor.allChanged();
		}
	}

	private static final Set<ShardParticle> CLICKABLE = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

	static void track(ShardParticle piece) {
		CLICKABLE.add(piece);
	}

	static void untrack(ShardParticle piece) {
		CLICKABLE.remove(piece);
	}

	public static void registerClick() {
		net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback.EVENT.register(
			(mc, player, clickCount) -> clickCount > 0 && clickPiece(mc, player));
	}

	private static boolean clickPiece(Minecraft mc, net.minecraft.client.player.LocalPlayer player) {
		if (CLICKABLE.isEmpty() || mc.level == null) {
			return false;
		}
		Vec3 eye = player.getEyePosition(1.0F);
		double reach = player.blockInteractionRange();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(reach));
		double limit = reach;
		if (mc.hitResult != null && mc.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			limit = Math.min(limit, eye.distanceTo(mc.hitResult.getLocation()) + 0.15);
		}
		ShardParticle best = null;
		double bestDist = limit;
		for (java.util.Iterator<ShardParticle> it = CLICKABLE.iterator(); it.hasNext(); ) {
			ShardParticle piece = it.next();
			if (!piece.isAlive() || !piece.inLevel(mc.level)) {
				it.remove();
				continue;
			}
			java.util.Optional<Vec3> hit = piece.hitBox().clip(eye, end);
			if (hit.isPresent()) {
				double d = eye.distanceTo(hit.get());
				if (d < bestDist) {
					bestDist = d;
					best = piece;
				}
			}
		}
		if (best == null) {
			return false;
		}
		best.clickAway();
		return true;
	}

	record Kicker(AABB box, double cx, double cz, double vx, double vy, double vz) {
	}

	private static final double KICK_RANGE = 48.0;
	private static final int MAX_KICKERS = 64;
	private static long kickTick = Long.MIN_VALUE;
	private static ClientLevel kickLevel;
	private static List<Kicker> kickers = List.of();

	static List<Kicker> kickers(ClientLevel level) {
		long tick = level.getGameTime();
		if (tick == kickTick && level == kickLevel) {
			return kickers;
		}
		kickTick = tick;
		kickLevel = level;
		Minecraft mc = Minecraft.getInstance();
		net.minecraft.world.entity.Entity eye = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
		if (eye == null) {
			kickers = List.of();
			return kickers;
		}
		java.util.ArrayList<Kicker> out = new java.util.ArrayList<>();
		for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null, eye.getBoundingBox().inflate(KICK_RANGE),
			e -> e instanceof net.minecraft.world.entity.LivingEntity && !e.isSpectator() && e.isAlive())) {
			AABB box = e.getBoundingBox();
			out.add(new Kicker(box, (box.minX + box.maxX) * 0.5, (box.minZ + box.maxZ) * 0.5, e.getX() - e.xo, e.getY() - e.yo, e.getZ() - e.zo));
			if (out.size() >= MAX_KICKERS) {
				break;
			}
		}
		kickers = out;
		return kickers;
	}

	private static boolean vanillaGlass(BlockState state) {
		if (state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.FROSTED_ICE)) {
			return false;
		}
		String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.endsWith("glass") || path.endsWith("glass_pane");
	}

	public static void onBlockChanged(ClientLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
		if (oldState.getBlock() == newState.getBlock() || newState.is(Blocks.MOVING_PISTON)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > RANGE * RANGE) {
			return;
		}
		int slot = CustomGlassBlock.slot(oldState);
		int count;
		float size;
		float force;
		float life;
		int rgb;
		boolean solid;
		boolean plates;
		boolean forever;
		boolean click;
		if (slot >= 0) {
			CustomLiquid glass = CustomLiquids.client(slot);
			if (glass == null) {
				glass = CustomLiquid.missing(slot);
			}
			count = Math.round(glass.get(LiquidParam.SHARDS));
			size = VANILLA_SIZE * glass.get(LiquidParam.SHARD_SIZE);
			force = glass.get(LiquidParam.SHARD_FORCE);
			life = glass.get(LiquidParam.SHARD_LIFE);
			rgb = tint != null ? tint.colorAsTerrainParticle(oldState, level, pos) & 0xFFFFFF : 0xFFFFFF;
			forever = glass.on(LiquidParam.SHARD_FOREVER);
			click = glass.on(LiquidParam.SHARD_CLICK);
			solid = glass.on(LiquidParam.PIECES_3D);
			plates = CustomGlassBlock.look(oldState).plates;
		} else if (WaterSettings.glassShatter && vanillaGlass(oldState)) {
			count = Math.max(WaterSettings.glassShards, 0);
			size = VANILLA_SIZE * Math.max(WaterSettings.glassShardSize, 0.05F);
			force = Math.max(WaterSettings.glassShardForce, 0.0F);
			life = Math.max(WaterSettings.glassShardLife, 0.5F);
			rgb = 0xFFFFFF;
			forever = WaterSettings.glassShardsForever;
			click = WaterSettings.glassShardsClick;
			solid = WaterSettings.glassShards3d;
			plates = true;
			if (oldState.getBlock() instanceof IronBarsBlock) {
				count = Math.max(count / 3, 1);
			}
		} else {
			return;
		}
		spawn(mc, level, pos, oldState, count, size, force, forever ? -1.0F : life, rgb, solid, plates, click);
	}

	private static void spawn(Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, int count, float size, float force, float life, int rgb, boolean solid,
		boolean plates, boolean click) {
		long tick = level.getGameTime();
		if (tick != budgetTick) {
			budgetTick = tick;
			budgetLeft = BUDGET_PER_TICK;
		}
		count = Math.min(count, budgetLeft);
		if (count <= 0) {
			return;
		}
		budgetLeft -= count;
		BlockState copied = CustomBlockModel.copied(state);
		TextureAtlasSprite sprite = mc.getModelManager().getBlockStateModelSet().getParticleMaterial(copied != null ? copied : state).sprite();
		VoxelShape shape = state.getShape(level, pos);
		AABB box = shape.isEmpty() ? new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0) : shape.bounds();
		RandomSource random = level.getRandom();
		double cx = pos.getX() + (box.minX + box.maxX) * 0.5;
		double cy = pos.getY() + (box.minY + box.maxY) * 0.5;
		double cz = pos.getZ() + (box.minZ + box.maxZ) * 0.5;
		int ticks = life < 0.0F ? ShardParticle.FOREVER : Math.max(Math.round(life * 20.0F), 2);
		net.minecraft.world.level.block.SoundType sound = state.getSoundType();
		for (int i = 0; i < count; i++) {
			double x = pos.getX() + box.minX + random.nextDouble() * box.getXsize();
			double y = pos.getY() + box.minY + random.nextDouble() * box.getYsize();
			double z = pos.getZ() + box.minZ + random.nextDouble() * box.getZsize();
			double dx = x - cx;
			double dy = y - cy;
			double dz = z - cz;
			double len = Math.max(Math.sqrt(dx * dx + dy * dy + dz * dz), 0.05);
			double speed = force * (0.04 + random.nextDouble() * 0.12);
			double vx = dx / len * speed + (random.nextDouble() - 0.5) * 0.02 * force;
			double vy = dy / len * speed + force * (0.03 + random.nextDouble() * 0.07);
			double vz = dz / len * speed + (random.nextDouble() - 0.5) * 0.02 * force;
			mc.particleEngine.add(new ShardParticle(level, x, y, z, vx, vy, vz, sprite, rgb, size, ticks, solid, plates,
				click ? sound : null));
		}
	}
}
