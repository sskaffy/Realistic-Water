package me.skaffy.block;

import me.skaffy.ModContent;
import me.skaffy.item.CustomGlassItem;
import me.skaffy.liquid.BlockLook;
import me.skaffy.liquid.CustomLiquid;
import me.skaffy.liquid.CustomLiquids;
import me.skaffy.liquid.LiquidParam;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public class CustomGlassBlock extends TransparentBlock {
	public static final IntegerProperty SLOT = IntegerProperty.create("slot", 0, CustomLiquid.MAX_SLOTS - 1);
	public static final IntegerProperty LOOK = IntegerProperty.create("look", 0, BlockLook.ALL.length - 1);
	private static final double FALL_BREAK = 3.0;
	private static final int STEP_DELAY = 6;

	public CustomGlassBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(SLOT, 0).setValue(LOOK, 0));
	}

	public static int slot(BlockState state) {
		return state.getBlock() instanceof CustomGlassBlock ? state.getValue(SLOT) : -1;
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(SLOT, LOOK);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(final BlockPlaceContext context) {
		BlockState state = super.getStateForPlacement(context);
		if (state == null) {
			return null;
		}
		int slot = CustomGlassItem.slot(context.getItemInHand());
		return state.setValue(SLOT, slot).setValue(LOOK, lookFor(CustomLiquids.get(context.getLevel(), slot)));
	}

	public static int lookFor(@Nullable CustomLiquid material) {
		if (material == null) {
			return 0;
		}
		Block copied = material.copiedBlock();
		if (copied != null) {
			return copied.defaultBlockState().canOcclude() ? BlockLook.STONE.ordinal() : BlockLook.GLASS.ordinal();
		}
		return BlockLook.of(material.get(LiquidParam.BLOCK_LOOK)).ordinal();
	}

	public static BlockLook look(BlockState state) {
		return state.getBlock() instanceof CustomGlassBlock ? BlockLook.ALL[state.getValue(LOOK)] : BlockLook.GLASS;
	}

	@Override
	protected SoundType getSoundType(final BlockState state) {
		CustomLiquid material = CustomLiquids.any(state.getValue(SLOT));
		Block copied = material != null ? material.copiedBlock() : null;
		return copied != null ? copied.defaultBlockState().getSoundType() : look(state).sound;
	}

	@Override
	protected VoxelShape getOcclusionShape(final BlockState state) {
		return look(state).seeThrough ? Shapes.empty() : Shapes.block();
	}

	@Override
	protected boolean propagatesSkylightDown(final BlockState state) {
		return look(state).seeThrough;
	}

	@Override
	protected float getShadeBrightness(final BlockState state, final BlockGetter level, final BlockPos pos) {
		return look(state).seeThrough ? 1.0F : 0.2F;
	}

	@Override
	protected VoxelShape getVisualShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		return look(state).seeThrough ? Shapes.empty() : state.getShape(level, pos, context);
	}

	@Override
	protected boolean skipRendering(final BlockState state, final BlockState neighborState, final Direction direction) {
		if (neighborState.is(this)) {
			return look(state).seeThrough || !look(neighborState).seeThrough;
		}
		return super.skipRendering(state, neighborState, direction);
	}

	private static @Nullable CustomLiquid glass(Level level, BlockState state) {
		return CustomLiquids.get(level, state.getValue(SLOT));
	}

	private static void shatter(Level level, BlockPos pos, @Nullable Entity by) {
		if (!level.isClientSide()) {
			level.destroyBlock(pos, false, by);
		}
	}

	@Override
	protected void onProjectileHit(final Level level, final BlockState state, final BlockHitResult blockHit, final Projectile projectile) {
		CustomLiquid glass = glass(level, state);
		if (glass != null && glass.on(LiquidParam.ARROW_SHATTER) && level instanceof ServerLevel server && projectile.mayInteract(server, blockHit.getBlockPos())) {
			shatter(level, blockHit.getBlockPos(), projectile);
		}
	}

	@Override
	public void fallOn(final Level level, final BlockState state, final BlockPos pos, final Entity entity, final double fallDistance) {
		CustomLiquid glass = glass(level, state);
		if (glass != null && glass.on(LiquidParam.FALL_SHATTER) && fallDistance > FALL_BREAK) {
			shatter(level, pos, entity);
		}
		super.fallOn(level, state, pos, entity, fallDistance);
	}

	@Override
	public void stepOn(final Level level, final BlockPos pos, final BlockState onState, final Entity entity) {
		CustomLiquid glass = glass(level, onState);
		if (glass != null && glass.on(LiquidParam.STEP_SHATTER) && !entity.isSteppingCarefully() && !level.isClientSide()
			&& !level.getBlockTicks().hasScheduledTick(pos, this)) {
			level.scheduleTick(pos, this, STEP_DELAY);
		}
		super.stepOn(level, pos, onState, entity);
	}

	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		CustomLiquid glass = glass(level, state);
		if (glass != null && glass.on(LiquidParam.STEP_SHATTER)) {
			shatter(level, pos, null);
		}
	}

	@Override
	protected ItemStack getCloneItemStack(final LevelReader level, final BlockPos pos, final BlockState state, final boolean includeData) {
		int slot = state.getValue(SLOT);
		return CustomGlassItem.stack(slot, level instanceof Level l ? CustomLiquids.get(l, slot) : null, 1);
	}

	public static BlockState stateFor(int slot, @Nullable CustomLiquid material) {
		int look = lookFor(material);
		return ModContent.CUSTOM_GLASS.defaultBlockState().setValue(SLOT, Math.min(Math.max(slot, 0), CustomLiquid.MAX_SLOTS - 1)).setValue(LOOK, look);
	}
}
