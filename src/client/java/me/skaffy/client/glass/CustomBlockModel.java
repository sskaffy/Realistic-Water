package me.skaffy.client.glass;

import java.util.function.Predicate;
import me.skaffy.ModContent;
import me.skaffy.block.CustomGlassBlock;
import me.skaffy.liquid.CustomLiquid;
import me.skaffy.liquid.CustomLiquids;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public final class CustomBlockModel extends WrapperBlockStateModel {
	private CustomBlockModel(BlockStateModel wrapped) {
		super(wrapped);
	}

	public static void register() {
		ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register(ModelModifier.WRAP_PHASE,
			(model, ctx) -> ctx.state().is(ModContent.CUSTOM_GLASS) ? new CustomBlockModel(model) : model));
	}

	static @Nullable BlockState copied(BlockState state) {
		int slot = CustomGlassBlock.slot(state);
		CustomLiquid material = slot >= 0 ? CustomLiquids.client(slot) : null;
		Block block = material != null ? material.copiedBlock() : null;
		return block != null ? block.defaultBlockState() : null;
	}

	private static BlockStateModel modelOf(BlockState target) {
		return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(target);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
		BlockState target = copied(state);
		if (target == null) {
			super.emitQuads(emitter, level, pos, state, random, cullTest);
			return;
		}
		modelOf(target).emitQuads(emitter, level, pos, target, random, cullTest);
	}

	@Override
	public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return copied(state) == null ? super.createGeometryKey(level, pos, state, random) : null;
	}

	@Override
	public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		BlockState target = copied(state);
		return target == null ? super.particleMaterial(level, pos, state) : modelOf(target).particleMaterial(level, pos, target);
	}

	@Override
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		BlockState target = copied(state);
		return target == null ? super.materialFlags(level, pos, state, random) : modelOf(target).materialFlags(level, pos, target, random);
	}

	@Override
	public boolean hasMaterialFlag(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, int flag) {
		BlockState target = copied(state);
		return target == null ? super.hasMaterialFlag(level, pos, state, random, flag)
			: modelOf(target).hasMaterialFlag(level, pos, target, random, flag);
	}
}
