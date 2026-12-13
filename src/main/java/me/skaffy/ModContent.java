package me.skaffy;

import java.util.LinkedHashMap;
import java.util.Map;
import me.skaffy.block.RealisticBlastFurnaceBlock;
import me.skaffy.block.RealisticCampfireBlock;
import me.skaffy.block.RealisticCandleBlock;
import me.skaffy.block.RealisticFurnaceBlock;
import me.skaffy.block.RealisticRedstoneTorchBlock;
import me.skaffy.block.RealisticRedstoneWallTorchBlock;
import me.skaffy.block.RealisticSmokerBlock;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.CandleBlock;
import me.skaffy.block.RealisticFireBlock;
import me.skaffy.block.RealisticLavaBlock;
import me.skaffy.block.RealisticLeavesBlock;
import me.skaffy.block.RealisticTorchBlock;
import me.skaffy.block.RealisticWallTorchBlock;
import me.skaffy.block.RealisticSoulFireBlock;
import me.skaffy.item.RealisticFireChargeItem;
import me.skaffy.item.RealisticFlintAndSteelItem;
import me.skaffy.block.RealisticSandBlock;
import me.skaffy.block.RealisticWaterBlock;
import me.skaffy.block.WaveMakerBlock;
import me.skaffy.block.WaterDrainBlock;
import me.skaffy.fluid.RealisticLavaFluid;
import me.skaffy.fluid.RealisticSlimeFluid;
import me.skaffy.fluid.RealisticWaterFluid;
import me.skaffy.realistic.ConverterItem;
import me.skaffy.realistic.ConverterMenu;
import me.skaffy.realistic.RealisticBlockEntity;
import me.skaffy.realistic.RealisticBlockItem;
import me.skaffy.realistic.RealisticBoatEntity;
import me.skaffy.realistic.RealisticBoatItem;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import me.skaffy.fluid.SmallWaterBucketItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

public final class ModContent {
	public static final FlowingFluid FLOWING_REALISTIC_WATER = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("flowing_realistic_water"), new RealisticWaterFluid.Flowing());
	public static final FlowingFluid REALISTIC_WATER = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("realistic_water"), new RealisticWaterFluid.Source());

	public static final ResourceKey<Block> REALISTIC_WATER_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_water"));
	public static final Block REALISTIC_WATER_BLOCK = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_WATER_BLOCK_KEY, new RealisticWaterBlock(
		REALISTIC_WATER,
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.WATER)
			.replaceable()
			.noCollision()
			.strength(100.0F)
			.pushReaction(PushReaction.POPPED)
			.noLootTable()
			.liquid()
			.sound(SoundType.EMPTY)
			.setId(REALISTIC_WATER_BLOCK_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_WATER_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_water_bucket"));
	public static final Item REALISTIC_WATER_BUCKET = Registry.register(BuiltInRegistries.ITEM, REALISTIC_WATER_BUCKET_KEY, new BucketItem(
		REALISTIC_WATER, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(REALISTIC_WATER_BUCKET_KEY)));

	public static final ResourceKey<Item> SMALL_REALISTIC_WATER_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("small_realistic_water_bucket"));
	public static final Item SMALL_REALISTIC_WATER_BUCKET = Registry.register(BuiltInRegistries.ITEM, SMALL_REALISTIC_WATER_BUCKET_KEY, new SmallWaterBucketItem(
		REALISTIC_WATER, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(SMALL_REALISTIC_WATER_BUCKET_KEY)));

	public static final ResourceKey<Item> ULTRA_REALISTIC_WATER_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("ultra_realistic_water_bucket"));
	public static final Item ULTRA_REALISTIC_WATER_BUCKET = Registry.register(BuiltInRegistries.ITEM, ULTRA_REALISTIC_WATER_BUCKET_KEY, new SmallWaterBucketItem(
		REALISTIC_WATER, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(ULTRA_REALISTIC_WATER_BUCKET_KEY),
		() -> me.skaffy.net.WaterSyncPayload.ultraSpring()));

	public static final ResourceKey<Item> SMALL_ULTRA_REALISTIC_WATER_BUCKET_KEY = ResourceKey.create(Registries.ITEM,
		RealisticWater.id("small_ultra_realistic_water_bucket"));
	public static final Item SMALL_ULTRA_REALISTIC_WATER_BUCKET = Registry.register(BuiltInRegistries.ITEM, SMALL_ULTRA_REALISTIC_WATER_BUCKET_KEY,
		new SmallWaterBucketItem(REALISTIC_WATER, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(SMALL_ULTRA_REALISTIC_WATER_BUCKET_KEY),
			() -> me.skaffy.net.WaterSyncPayload.stateFor(8 | me.skaffy.net.WaterSyncPayload.ULTRA_BIT)));

	public static final FlowingFluid FLOWING_REALISTIC_LAVA = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("flowing_realistic_lava"), new RealisticLavaFluid.Flowing());
	public static final FlowingFluid REALISTIC_LAVA = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("realistic_lava"), new RealisticLavaFluid.Source());

	public static final ResourceKey<Block> REALISTIC_LAVA_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_lava"));
	public static final Block REALISTIC_LAVA_BLOCK = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_LAVA_BLOCK_KEY, new RealisticLavaBlock(
		REALISTIC_LAVA,
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.FIRE)
			.replaceable()
			.noCollision()
			.strength(100.0F)
			.pushReaction(PushReaction.POPPED)
			.noLootTable()
			.liquid()
			.lightLevel(state -> 15)
			.sound(SoundType.EMPTY)
			.setId(REALISTIC_LAVA_BLOCK_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_LAVA_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_lava_bucket"));
	public static final Item REALISTIC_LAVA_BUCKET = Registry.register(BuiltInRegistries.ITEM, REALISTIC_LAVA_BUCKET_KEY, new BucketItem(
		REALISTIC_LAVA, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(REALISTIC_LAVA_BUCKET_KEY)));

	public static final FlowingFluid FLOWING_REALISTIC_SLIME = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("flowing_realistic_slime"), new RealisticSlimeFluid.Flowing());
	public static final FlowingFluid REALISTIC_SLIME = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("realistic_slime"), new RealisticSlimeFluid.Source());

	public static final ResourceKey<Block> REALISTIC_SLIME_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_slime"));
	public static final Block REALISTIC_SLIME_BLOCK = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SLIME_BLOCK_KEY, new RealisticWaterBlock(
		REALISTIC_SLIME,
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.GRASS)
			.replaceable()
			.noCollision()
			.strength(100.0F)
			.pushReaction(PushReaction.POPPED)
			.noLootTable()
			.liquid()
			.sound(SoundType.EMPTY)
			.setId(REALISTIC_SLIME_BLOCK_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_SLIME_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_slime_bucket"));
	public static final Item REALISTIC_SLIME_BUCKET = Registry.register(BuiltInRegistries.ITEM, REALISTIC_SLIME_BUCKET_KEY, new BucketItem(
		REALISTIC_SLIME, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(REALISTIC_SLIME_BUCKET_KEY)) {
		@Override
		protected void playEmptySound(final @Nullable LivingEntity user, final LevelAccessor level, final BlockPos pos) {
			level.playSound(user, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
			level.gameEvent(user, GameEvent.FLUID_PLACE, pos);
		}
	});

	public static final FlowingFluid FLOWING_CUSTOM_LIQUID = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("flowing_custom_liquid"), new me.skaffy.fluid.CustomLiquidFluid.Flowing());
	public static final FlowingFluid CUSTOM_LIQUID = Registry.register(
		BuiltInRegistries.FLUID, RealisticWater.id("custom_liquid"), new me.skaffy.fluid.CustomLiquidFluid.Source());

	public static final ResourceKey<Block> CUSTOM_LIQUID_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("custom_liquid"));
	public static final Block CUSTOM_LIQUID_BLOCK = Registry.register(BuiltInRegistries.BLOCK, CUSTOM_LIQUID_BLOCK_KEY, new me.skaffy.block.CustomLiquidBlock(
		CUSTOM_LIQUID,
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_LIGHT_GRAY)
			.replaceable()
			.noCollision()
			.strength(100.0F)
			.pushReaction(PushReaction.POPPED)
			.noLootTable()
			.liquid()
			.sound(SoundType.EMPTY)
			.setId(CUSTOM_LIQUID_BLOCK_KEY)
	));

	public static final DataComponentType<Integer> LIQUID_SLOT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, RealisticWater.id("liquid_slot"),
		DataComponentType.<Integer>builder().persistent(com.mojang.serialization.Codec.intRange(0, me.skaffy.liquid.CustomLiquid.MAX_SLOTS - 1))
			.networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT).build());

	public static final ResourceKey<Item> CUSTOM_LIQUID_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("custom_liquid_bucket"));
	public static final Item CUSTOM_LIQUID_BUCKET = Registry.register(BuiltInRegistries.ITEM, CUSTOM_LIQUID_BUCKET_KEY, new me.skaffy.item.CustomLiquidBucketItem(
		CUSTOM_LIQUID, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1).setId(CUSTOM_LIQUID_BUCKET_KEY), false));

	public static final ResourceKey<Item> INFINITE_CUSTOM_LIQUID_BUCKET_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("infinite_custom_liquid_bucket"));
	public static final Item INFINITE_CUSTOM_LIQUID_BUCKET = Registry.register(BuiltInRegistries.ITEM, INFINITE_CUSTOM_LIQUID_BUCKET_KEY,
		new me.skaffy.item.CustomLiquidBucketItem(CUSTOM_LIQUID, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)
			.component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true).setId(INFINITE_CUSTOM_LIQUID_BUCKET_KEY), true));

	public static final ResourceKey<Block> CUSTOM_GLASS_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("custom_glass"));
	public static final Block CUSTOM_GLASS = Registry.register(BuiltInRegistries.BLOCK, CUSTOM_GLASS_KEY, new me.skaffy.block.CustomGlassBlock(
		BlockBehaviour.Properties.of()
			.instrument(NoteBlockInstrument.HAT)
			.strength(0.3F)
			.sound(SoundType.GLASS)
			.noLootTable()
			.isValidSpawn((state, level, pos, type) -> false)
			.isRedstoneConductor((state, level, pos) -> false)
			.isSuffocating((state, level, pos) -> false)
			.isViewBlocking((state, level, pos, box) -> false)
			.setId(CUSTOM_GLASS_KEY)
	));

	public static final ResourceKey<Item> CUSTOM_GLASS_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("custom_glass"));
	public static final Item CUSTOM_GLASS_ITEM = registerCustomGlassItem();

	private static Item registerCustomGlassItem() {
		me.skaffy.item.CustomGlassItem item = new me.skaffy.item.CustomGlassItem(CUSTOM_GLASS,
			new Item.Properties().useBlockDescriptionPrefix().setId(CUSTOM_GLASS_ITEM_KEY));
		item.registerBlocks(Item.BY_BLOCK, item);
		return Registry.register(BuiltInRegistries.ITEM, CUSTOM_GLASS_ITEM_KEY, item);
	}

	public static final ResourceKey<Block> REALISTIC_SAND_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_sand"));
	public static final Block REALISTIC_SAND = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SAND_KEY, new RealisticSandBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.SAND)
			.instrument(NoteBlockInstrument.SNARE)
			.strength(0.5F)
			.sound(SoundType.SAND)
			.noOcclusion()
			.pushReaction(PushReaction.POPPED)
			.isSuffocating((state, level, pos) -> false)
			.isViewBlocking((state, level, pos, box) -> false)
			.setId(REALISTIC_SAND_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_SAND_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_sand"));
	public static final Item REALISTIC_SAND_ITEM = registerBlockItem(REALISTIC_SAND_ITEM_KEY, REALISTIC_SAND);

	public static final ResourceKey<Block> REALISTIC_GRAVEL_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_gravel"));
	public static final Block REALISTIC_GRAVEL = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_GRAVEL_KEY, new me.skaffy.block.RealisticGravelBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.STONE)
			.instrument(NoteBlockInstrument.SNARE)
			.strength(0.6F)
			.sound(SoundType.GRAVEL)
			.noOcclusion()
			.pushReaction(PushReaction.POPPED)
			.isSuffocating((state, level, pos) -> false)
			.isViewBlocking((state, level, pos, box) -> false)
			.setId(REALISTIC_GRAVEL_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_GRAVEL_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_gravel"));
	public static final Item REALISTIC_GRAVEL_ITEM = registerBlockItem(REALISTIC_GRAVEL_ITEM_KEY, REALISTIC_GRAVEL);

	public static final ResourceKey<Block> REALISTIC_SNOW_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_snow"));
	public static final Block REALISTIC_SNOW = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SNOW_KEY, new me.skaffy.block.RealisticSnowBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.SNOW)
			.replaceable()
			.noOcclusion()
			.forceSolidOff()
			.randomTicks()
			.strength(0.1F)
			.sound(SoundType.SNOW)
			.pushReaction(PushReaction.POPPED)
			.isViewBlocking((state, level, pos, box) -> state.getValue(me.skaffy.block.RealisticSnowBlock.LAYERS) >= 8)
			.setId(REALISTIC_SNOW_KEY)
	));


	public static final ResourceKey<Item> REALISTIC_SNOW_LAYER_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_snow_layer"));
	public static final Item REALISTIC_SNOW_LAYER_ITEM = registerSnowLayerItem();

	private static Item registerSnowLayerItem() {
		me.skaffy.snow.RealisticSnowLayerItem item = new me.skaffy.snow.RealisticSnowLayerItem(REALISTIC_SNOW,
			new Item.Properties().setId(REALISTIC_SNOW_LAYER_ITEM_KEY));
		item.registerBlocks(Item.BY_BLOCK, item);
		return Registry.register(BuiltInRegistries.ITEM, REALISTIC_SNOW_LAYER_ITEM_KEY, item);
	}

	public static final ResourceKey<Item> REALISTIC_SNOWBALL_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_snowball"));
	public static final Item REALISTIC_SNOWBALL_ITEM = Registry.register(BuiltInRegistries.ITEM, REALISTIC_SNOWBALL_ITEM_KEY,
		new me.skaffy.snow.RealisticSnowballItem(new Item.Properties().stacksTo(16).setId(REALISTIC_SNOWBALL_ITEM_KEY)));

	public static final ResourceKey<EntityType<?>> REALISTIC_SNOWBALL_KEY = ResourceKey.create(Registries.ENTITY_TYPE, RealisticWater.id("realistic_snowball"));
	public static final EntityType<me.skaffy.snow.RealisticSnowballEntity> REALISTIC_SNOWBALL = Registry.register(BuiltInRegistries.ENTITY_TYPE,
		REALISTIC_SNOWBALL_KEY,
		EntityType.Builder.<me.skaffy.snow.RealisticSnowballEntity>of(me.skaffy.snow.RealisticSnowballEntity::new, MobCategory.MISC)
			.sized(0.25F, 0.25F)
			.clientTrackingRange(4)
			.updateInterval(10)
			.noLootTable()
			.build(REALISTIC_SNOWBALL_KEY));

	public static final ResourceKey<Block> REALISTIC_LEAVES_KEY =ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_leaves"));
	public static final Block REALISTIC_LEAVES = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_LEAVES_KEY, new RealisticLeavesBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_ORANGE)
			.strength(0.2F)
			.sound(SoundType.AZALEA_LEAVES)
			.noOcclusion()
			.ignitedByLava()
			.pushReaction(PushReaction.POPPED)
			.isSuffocating((state, level, pos) -> false)
			.isViewBlocking((state, level, pos, box) -> false)
			.setId(REALISTIC_LEAVES_KEY)
	));

	public static final net.minecraft.world.level.block.entity.BlockEntityType<me.skaffy.block.LeafPileBlockEntity> LEAF_PILE = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RealisticWater.id("leaf_pile"),
		new net.minecraft.world.level.block.entity.BlockEntityType<>(me.skaffy.block.LeafPileBlockEntity::new, java.util.Set.of(REALISTIC_LEAVES)));

	public static final ResourceKey<Item> REALISTIC_LEAVES_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_leaves"));
	public static final Item REALISTIC_LEAVES_ITEM = registerBlockItem(REALISTIC_LEAVES_ITEM_KEY, REALISTIC_LEAVES);

	public static final ResourceKey<Block> WAVE_MAKER_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("wave_maker"));
	public static final Block WAVE_MAKER = Registry.register(BuiltInRegistries.BLOCK, WAVE_MAKER_KEY, new WaveMakerBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.WARPED_WART_BLOCK)
			.instrument(NoteBlockInstrument.BASEDRUM)
			.strength(1.5F, 6.0F)
			.sound(SoundType.METAL)
			.setId(WAVE_MAKER_KEY)
	));

	public static final ResourceKey<Item> WAVE_MAKER_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("wave_maker"));
	public static final Item WAVE_MAKER_ITEM = registerBlockItem(WAVE_MAKER_ITEM_KEY, WAVE_MAKER);

	public static final ResourceKey<Block> WATER_DRAIN_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("water_drain"));
	public static final Block WATER_DRAIN = Registry.register(BuiltInRegistries.BLOCK, WATER_DRAIN_KEY, new WaterDrainBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL)
			.strength(1.5F, 6.0F)
			.sound(SoundType.METAL)
			.setId(WATER_DRAIN_KEY)
	));
	public static final ResourceKey<Item> WATER_DRAIN_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("water_drain"));
	public static final Item WATER_DRAIN_ITEM = registerBlockItem(WATER_DRAIN_ITEM_KEY, WATER_DRAIN);
	public static final ResourceKey<Block> SPECIAL_SPONGE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("special_sponge"));
	public static final Block SPECIAL_SPONGE = Registry.register(BuiltInRegistries.BLOCK, SPECIAL_SPONGE_KEY, new me.skaffy.block.SpecialSpongeBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_CYAN)
			.strength(0.6F)
			.sound(SoundType.SPONGE)
			.setId(SPECIAL_SPONGE_KEY)
	));
	public static final ResourceKey<Item> SPECIAL_SPONGE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("special_sponge"));
	public static final Item SPECIAL_SPONGE_ITEM = registerBlockItem(SPECIAL_SPONGE_ITEM_KEY, SPECIAL_SPONGE);
	public static final ResourceKey<Block> HOT_PLATE_KEY =ResourceKey.create(Registries.BLOCK, RealisticWater.id("hot_plate"));
	public static final Block HOT_PLATE = Registry.register(BuiltInRegistries.BLOCK, HOT_PLATE_KEY, new me.skaffy.block.HotPlateBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL)
			.strength(3.0F, 6.0F)
			.sound(SoundType.METAL)
			.lightLevel(state -> state.getValue(me.skaffy.block.HotPlateBlock.LIT) ? 7 : 0)
			.setId(HOT_PLATE_KEY)
	));
	public static final ResourceKey<Item> HOT_PLATE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("hot_plate"));
	public static final Item HOT_PLATE_ITEM = registerBlockItem(HOT_PLATE_ITEM_KEY, HOT_PLATE);
	public static final ResourceKey<Block> WOBBLY_SLIME_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("wobbly_slime_block"));
	public static final Block WOBBLY_SLIME_BLOCK = Registry.register(BuiltInRegistries.BLOCK, WOBBLY_SLIME_BLOCK_KEY, new me.skaffy.block.WobblySlimeBlock(
		BlockBehaviour.Properties.of().mapColor(MapColor.GRASS).friction(0.8F).bounceRestitution(1.0F).sound(SoundType.SLIME_BLOCK).noOcclusion()
			.setId(WOBBLY_SLIME_BLOCK_KEY)));
	public static final ResourceKey<Item> WOBBLY_SLIME_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("wobbly_slime_block"));
	public static final Item WOBBLY_SLIME_ITEM = registerBlockItem(WOBBLY_SLIME_ITEM_KEY, WOBBLY_SLIME_BLOCK);
	public static final ResourceKey<Block> WOBBLY_HONEY_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("wobbly_honey_block"));
	public static final Block WOBBLY_HONEY_BLOCK = Registry.register(BuiltInRegistries.BLOCK, WOBBLY_HONEY_BLOCK_KEY, new me.skaffy.block.WobblyHoneyBlock(
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).speedFactor(0.4F).jumpFactor(0.5F).noOcclusion().sound(SoundType.HONEY_BLOCK)
			.setId(WOBBLY_HONEY_BLOCK_KEY)));
	public static final ResourceKey<Item> WOBBLY_HONEY_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("wobbly_honey_block"));
	public static final Item WOBBLY_HONEY_ITEM = registerBlockItem(WOBBLY_HONEY_ITEM_KEY, WOBBLY_HONEY_BLOCK);

	public static final SoundEvent BOILING = Registry.register(BuiltInRegistries.SOUND_EVENT, RealisticWater.id("block.realistic_water.boil"),
		SoundEvent.createVariableRangeEvent(RealisticWater.id("block.realistic_water.boil")));
	public static final SoundEvent WAVE_MAKER_RUN = Registry.register(BuiltInRegistries.SOUND_EVENT, RealisticWater.id("block.wave_maker.run"),
		SoundEvent.createVariableRangeEvent(RealisticWater.id("block.wave_maker.run")));

	public static final DataComponentType<Identifier> SOURCE_BLOCK = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, RealisticWater.id("source_block"),
		DataComponentType.<Identifier>builder().persistent(Identifier.CODEC).networkSynchronized(Identifier.STREAM_CODEC).build());

	public static final ResourceKey<Item> REALISTIC_BLOCK_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_block"));
	public static final Item REALISTIC_BLOCK_ITEM = Registry.register(BuiltInRegistries.ITEM, REALISTIC_BLOCK_ITEM_KEY,
		new RealisticBlockItem(new Item.Properties().setId(REALISTIC_BLOCK_ITEM_KEY)));

	public static final DataComponentType<Identifier> SOURCE_ITEM = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, RealisticWater.id("source_item"),
		DataComponentType.<Identifier>builder().persistent(Identifier.CODEC).networkSynchronized(Identifier.STREAM_CODEC).build());

	public static final ResourceKey<Item> REALISTIC_BOAT_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_boat"));
	public static final Item REALISTIC_BOAT_ITEM = Registry.register(BuiltInRegistries.ITEM, REALISTIC_BOAT_ITEM_KEY,
		new RealisticBoatItem(new Item.Properties().stacksTo(1).setId(REALISTIC_BOAT_ITEM_KEY)));

	public static final ResourceKey<Item> CONVERTER_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_converter"));
	public static final Item CONVERTER = Registry.register(BuiltInRegistries.ITEM, CONVERTER_KEY,
		new ConverterItem(new Item.Properties().stacksTo(1).setId(CONVERTER_KEY)));

	public static final MenuType<ConverterMenu> CONVERTER_MENU = Registry.register(BuiltInRegistries.MENU, RealisticWater.id("realistic_converter"),
		new MenuType<>(ConverterMenu::new, FeatureFlags.VANILLA_SET));

	public static final TicketType GRID_TICKET = Registry.register(BuiltInRegistries.TICKET_TYPE, RealisticWater.id("realistic_grid"),
		new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));

	public static final TicketType BACKGROUND_TICKET = Registry.register(BuiltInRegistries.TICKET_TYPE, RealisticWater.id("realistic_background"),
		new TicketType(100L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE));

	public static final ResourceKey<EntityType<?>> REALISTIC_BLOCK_ENTITY_KEY = ResourceKey.create(Registries.ENTITY_TYPE, RealisticWater.id("realistic_block"));
	public static final EntityType<RealisticBlockEntity> REALISTIC_BLOCK_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, REALISTIC_BLOCK_ENTITY_KEY,
		EntityType.Builder.<RealisticBlockEntity>of(RealisticBlockEntity::new, MobCategory.MISC)
			.sized(1.0F, 1.0F)
			.clientTrackingRange(10)
			.updateInterval(1)
			.noLootTable()
			.build(REALISTIC_BLOCK_ENTITY_KEY));

	public static final ResourceKey<EntityType<?>> REALISTIC_BOAT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, RealisticWater.id("realistic_boat"));
	public static final EntityType<RealisticBoatEntity> REALISTIC_BOAT = Registry.register(BuiltInRegistries.ENTITY_TYPE, REALISTIC_BOAT_KEY,
		EntityType.Builder.<RealisticBoatEntity>of(RealisticBoatEntity::new, MobCategory.MISC)
			.sized(1.375F, 0.5625F)
			.clientTrackingRange(10)
			.updateInterval(1)
			.noLootTable()
			.build(REALISTIC_BOAT_KEY));

	public static final SimpleParticleType STEAM = Registry.register(BuiltInRegistries.PARTICLE_TYPE, RealisticWater.id("steam"), FabricParticleTypes.simple(true));
	public static final ResourceKey<Block> REALISTIC_FIRE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_fire"));
	public static final Block REALISTIC_FIRE = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_FIRE_KEY, new RealisticFireBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.FIRE)
			.replaceable()
			.noCollision()
			.instabreak()
			.lightLevel(state -> 15)
			.sound(SoundType.WOOL)
			.pushReaction(PushReaction.POPPED)
			.noLootTable()
			.setId(REALISTIC_FIRE_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_FIRE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_fire"));
	public static final Item REALISTIC_FIRE_ITEM = registerBlockItem(REALISTIC_FIRE_ITEM_KEY, REALISTIC_FIRE);

	public static final ResourceKey<Block> REALISTIC_SOUL_FIRE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_soul_fire"));
	public static final Block REALISTIC_SOUL_FIRE = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SOUL_FIRE_KEY, new RealisticSoulFireBlock(
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_LIGHT_BLUE)
			.replaceable()
			.noCollision()
			.instabreak()
			.lightLevel(state -> 10)
			.sound(SoundType.WOOL)
			.pushReaction(PushReaction.POPPED)
			.noLootTable()
			.setId(REALISTIC_SOUL_FIRE_KEY)
	));

	public static final ResourceKey<Item> REALISTIC_FIRE_CHARGE_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_fire_charge"));
	public static final Item REALISTIC_FIRE_CHARGE = Registry.register(BuiltInRegistries.ITEM, REALISTIC_FIRE_CHARGE_KEY,
		new RealisticFireChargeItem(new Item.Properties().setId(REALISTIC_FIRE_CHARGE_KEY)));

	public static final ResourceKey<Item> REALISTIC_FLINT_AND_STEEL_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_flint_and_steel"));
	public static final Item REALISTIC_FLINT_AND_STEEL = Registry.register(BuiltInRegistries.ITEM, REALISTIC_FLINT_AND_STEEL_KEY,
		new RealisticFlintAndSteelItem(new Item.Properties().durability(64).setId(REALISTIC_FLINT_AND_STEEL_KEY)));

	public static final ResourceKey<Block> REALISTIC_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_torch"));
	public static final Block REALISTIC_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_TORCH_KEY,
		new RealisticTorchBlock(ParticleTypes.FLAME, torchProperties(REALISTIC_TORCH_KEY, 14)));
	public static final ResourceKey<Block> REALISTIC_WALL_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_wall_torch"));
	public static final Block REALISTIC_WALL_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_WALL_TORCH_KEY,
		new RealisticWallTorchBlock(ParticleTypes.FLAME, torchProperties(REALISTIC_WALL_TORCH_KEY, 14)
			.overrideLootTable(REALISTIC_TORCH.getLootTable()).overrideDescription(REALISTIC_TORCH.getDescriptionId())));
	public static final ResourceKey<Item> REALISTIC_TORCH_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_torch"));
	public static final Item REALISTIC_TORCH_ITEM = registerStandingAndWallItem(REALISTIC_TORCH_ITEM_KEY, REALISTIC_TORCH, REALISTIC_WALL_TORCH);

	public static final ResourceKey<Block> REALISTIC_SOUL_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_soul_torch"));
	public static final Block REALISTIC_SOUL_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SOUL_TORCH_KEY,
		new RealisticTorchBlock(ParticleTypes.SOUL_FIRE_FLAME, torchProperties(REALISTIC_SOUL_TORCH_KEY, 10)));
	public static final ResourceKey<Block> REALISTIC_SOUL_WALL_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_soul_wall_torch"));
	public static final Block REALISTIC_SOUL_WALL_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SOUL_WALL_TORCH_KEY,
		new RealisticWallTorchBlock(ParticleTypes.SOUL_FIRE_FLAME, torchProperties(REALISTIC_SOUL_WALL_TORCH_KEY, 10)
			.overrideLootTable(REALISTIC_SOUL_TORCH.getLootTable()).overrideDescription(REALISTIC_SOUL_TORCH.getDescriptionId())));
	public static final ResourceKey<Item> REALISTIC_SOUL_TORCH_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_soul_torch"));
	public static final Item REALISTIC_SOUL_TORCH_ITEM = registerStandingAndWallItem(REALISTIC_SOUL_TORCH_ITEM_KEY, REALISTIC_SOUL_TORCH, REALISTIC_SOUL_WALL_TORCH);

	public static final ResourceKey<Block> REALISTIC_COPPER_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_copper_torch"));
	public static final Block REALISTIC_COPPER_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_COPPER_TORCH_KEY,
		new RealisticTorchBlock(ParticleTypes.COPPER_FIRE_FLAME, torchProperties(REALISTIC_COPPER_TORCH_KEY, 14)));
	public static final ResourceKey<Block> REALISTIC_COPPER_WALL_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_copper_wall_torch"));
	public static final Block REALISTIC_COPPER_WALL_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_COPPER_WALL_TORCH_KEY,
		new RealisticWallTorchBlock(ParticleTypes.COPPER_FIRE_FLAME, torchProperties(REALISTIC_COPPER_WALL_TORCH_KEY, 14)
			.overrideLootTable(REALISTIC_COPPER_TORCH.getLootTable()).overrideDescription(REALISTIC_COPPER_TORCH.getDescriptionId())));
	public static final ResourceKey<Item> REALISTIC_COPPER_TORCH_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_copper_torch"));
	public static final Item REALISTIC_COPPER_TORCH_ITEM = registerStandingAndWallItem(REALISTIC_COPPER_TORCH_ITEM_KEY, REALISTIC_COPPER_TORCH, REALISTIC_COPPER_WALL_TORCH);

	public static final ResourceKey<Block> REALISTIC_REDSTONE_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_redstone_torch"));
	public static final Block REALISTIC_REDSTONE_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_REDSTONE_TORCH_KEY,
		new RealisticRedstoneTorchBlock(redstoneTorchProperties(REALISTIC_REDSTONE_TORCH_KEY)));
	public static final ResourceKey<Block> REALISTIC_REDSTONE_WALL_TORCH_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_redstone_wall_torch"));
	public static final Block REALISTIC_REDSTONE_WALL_TORCH = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_REDSTONE_WALL_TORCH_KEY,
		new RealisticRedstoneWallTorchBlock(redstoneTorchProperties(REALISTIC_REDSTONE_WALL_TORCH_KEY)
			.overrideLootTable(REALISTIC_REDSTONE_TORCH.getLootTable()).overrideDescription(REALISTIC_REDSTONE_TORCH.getDescriptionId())));
	public static final ResourceKey<Item> REALISTIC_REDSTONE_TORCH_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_redstone_torch"));
	public static final Item REALISTIC_REDSTONE_TORCH_ITEM = registerStandingAndWallItem(REALISTIC_REDSTONE_TORCH_ITEM_KEY, REALISTIC_REDSTONE_TORCH, REALISTIC_REDSTONE_WALL_TORCH);

	public static final ResourceKey<Block> REALISTIC_CAMPFIRE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_campfire"));
	public static final Block REALISTIC_CAMPFIRE = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_CAMPFIRE_KEY,
		new RealisticCampfireBlock(true, 1, campfireProperties(REALISTIC_CAMPFIRE_KEY, 15)));
	public static final ResourceKey<Item> REALISTIC_CAMPFIRE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_campfire"));
	public static final Item REALISTIC_CAMPFIRE_ITEM = registerBlockItem(REALISTIC_CAMPFIRE_ITEM_KEY, REALISTIC_CAMPFIRE);

	public static final ResourceKey<Block> REALISTIC_SOUL_CAMPFIRE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_soul_campfire"));
	public static final Block REALISTIC_SOUL_CAMPFIRE = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SOUL_CAMPFIRE_KEY,
		new RealisticCampfireBlock(false, 2, campfireProperties(REALISTIC_SOUL_CAMPFIRE_KEY, 10)));
	public static final ResourceKey<Item> REALISTIC_SOUL_CAMPFIRE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_soul_campfire"));
	public static final Item REALISTIC_SOUL_CAMPFIRE_ITEM = registerBlockItem(REALISTIC_SOUL_CAMPFIRE_ITEM_KEY, REALISTIC_SOUL_CAMPFIRE);

	public static final ResourceKey<Block> REALISTIC_FURNACE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_furnace"));
	public static final Block REALISTIC_FURNACE = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_FURNACE_KEY,
		new RealisticFurnaceBlock(furnaceProperties(REALISTIC_FURNACE_KEY)));
	public static final ResourceKey<Item> REALISTIC_FURNACE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_furnace"));
	public static final Item REALISTIC_FURNACE_ITEM = registerBlockItem(REALISTIC_FURNACE_ITEM_KEY, REALISTIC_FURNACE);

	public static final ResourceKey<Block> REALISTIC_BLAST_FURNACE_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_blast_furnace"));
	public static final Block REALISTIC_BLAST_FURNACE = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_BLAST_FURNACE_KEY,
		new RealisticBlastFurnaceBlock(furnaceProperties(REALISTIC_BLAST_FURNACE_KEY)));
	public static final ResourceKey<Item> REALISTIC_BLAST_FURNACE_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_blast_furnace"));
	public static final Item REALISTIC_BLAST_FURNACE_ITEM = registerBlockItem(REALISTIC_BLAST_FURNACE_ITEM_KEY, REALISTIC_BLAST_FURNACE);

	public static final ResourceKey<Block> REALISTIC_SMOKER_KEY = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_smoker"));
	public static final Block REALISTIC_SMOKER = Registry.register(BuiltInRegistries.BLOCK, REALISTIC_SMOKER_KEY,
		new RealisticSmokerBlock(furnaceProperties(REALISTIC_SMOKER_KEY)));
	public static final ResourceKey<Item> REALISTIC_SMOKER_ITEM_KEY = ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_smoker"));
	public static final Item REALISTIC_SMOKER_ITEM = registerBlockItem(REALISTIC_SMOKER_ITEM_KEY, REALISTIC_SMOKER);

	public static final Map<String, Block> REALISTIC_CANDLES = new LinkedHashMap<>();
	public static final Map<String, Item> REALISTIC_CANDLE_ITEMS = new LinkedHashMap<>();

	static {
		registerCandle("candle", MapColor.SAND);
		for (DyeColor color : DyeColor.values()) {
			registerCandle(color.getSerializedName() + "_candle", color.getMapColor());
		}
	}


	private ModContent() {
	}

	private static void registerCandle(String vanillaName, MapColor color) {
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, RealisticWater.id("realistic_" + vanillaName));
		Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new RealisticCandleBlock(BlockBehaviour.Properties.of()
			.mapColor(color)
			.noOcclusion()
			.strength(0.1F)
			.sound(SoundType.CANDLE)
			.lightLevel(CandleBlock.LIGHT_EMISSION)
			.pushReaction(PushReaction.POPPED)
			.setId(blockKey)));
		REALISTIC_CANDLES.put(vanillaName, block);
		REALISTIC_CANDLE_ITEMS.put(vanillaName, registerBlockItem(ResourceKey.create(Registries.ITEM, RealisticWater.id("realistic_" + vanillaName)), block));
	}

	private static BlockBehaviour.Properties redstoneTorchProperties(ResourceKey<Block> key) {
		return BlockBehaviour.Properties.of()
			.noCollision()
			.instabreak()
			.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 7 : 0)
			.sound(SoundType.WOOD)
			.pushReaction(PushReaction.POPPED)
			.setId(key);
	}

	private static BlockBehaviour.Properties furnaceProperties(ResourceKey<Block> key) {
		return BlockBehaviour.Properties.of()
			.mapColor(MapColor.STONE)
			.instrument(NoteBlockInstrument.BASEDRUM)
			.requiresCorrectToolForDrops()
			.strength(3.5F)
			.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 13 : 0)
			.setId(key);
	}

	private static BlockBehaviour.Properties campfireProperties(ResourceKey<Block> key, int light) {
		return BlockBehaviour.Properties.of()
			.mapColor(MapColor.PODZOL)
			.instrument(NoteBlockInstrument.BASS)
			.strength(2.0F)
			.sound(SoundType.WOOD)
			.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? light : 0)
			.noOcclusion()
			.ignitedByLava()
			.setId(key);
	}

	private static BlockBehaviour.Properties torchProperties(ResourceKey<Block> key, int light) {
		return BlockBehaviour.Properties.of()
			.noCollision()
			.instabreak()
			.lightLevel(state -> light)
			.sound(SoundType.WOOD)
			.pushReaction(PushReaction.POPPED)
			.setId(key);
	}

	private static Item registerStandingAndWallItem(ResourceKey<Item> key, Block standing, Block wall) {
		StandingAndWallBlockItem item = new StandingAndWallBlockItem(standing, wall, Direction.DOWN, new Item.Properties().useBlockDescriptionPrefix().setId(key));
		item.registerBlocks(Item.BY_BLOCK, item);
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}

	private static Item registerBlockItem(ResourceKey<Item> key, Block block) {
		BlockItem item = new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(key));
		item.registerBlocks(Item.BY_BLOCK, item);
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}

	private static void registerFireDispensers() {
		var vanillaSteel = DispenserBlock.DISPENSER_REGISTRY.get(Items.FLINT_AND_STEEL);
		var vanillaCharge = DispenserBlock.DISPENSER_REGISTRY.get(Items.FIRE_CHARGE);
		DispenserBlock.registerBehavior(REALISTIC_FLINT_AND_STEEL, (source, stack) -> {
			var level = source.level();
			var target = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
			if (level.isEmptyBlock(target) && net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, target, net.minecraft.core.Direction.NORTH)) {
				level.playSound(null, target, net.minecraft.sounds.SoundEvents.FLINTANDSTEEL_USE, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
				level.setBlockAndUpdate(target, me.skaffy.block.RealisticFireBlock.placementState(level, target));
				stack.hurtAndBreak(1, level, null, item -> { });
				return stack;
			}
			return vanillaSteel.dispense(source, stack);
		});
		DispenserBlock.registerBehavior(REALISTIC_FIRE_CHARGE, (source, stack) -> {
			var level = source.level();
			var target = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
			if (level.isEmptyBlock(target) && net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, target, net.minecraft.core.Direction.NORTH)) {
				level.playSound(null, target, net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
				level.setBlockAndUpdate(target, me.skaffy.block.RealisticFireBlock.placementState(level, target));
				stack.shrink(1);
				return stack;
			}
			return vanillaCharge.dispense(source, stack);
		});
	}

	static void init() {
		var waterBucketBehavior = java.util.Objects.requireNonNull(
			DispenserBlock.DISPENSER_REGISTRY.get(Items.WATER_BUCKET), "Water bucket dispenser behavior");
		DispenserBlock.registerBehavior(REALISTIC_WATER_BUCKET, waterBucketBehavior);
		DispenserBlock.registerBehavior(SMALL_REALISTIC_WATER_BUCKET, waterBucketBehavior);
		DispenserBlock.registerBehavior(ULTRA_REALISTIC_WATER_BUCKET, waterBucketBehavior);
		DispenserBlock.registerBehavior(SMALL_ULTRA_REALISTIC_WATER_BUCKET, waterBucketBehavior);
		DispenserBlock.registerBehavior(CUSTOM_LIQUID_BUCKET, waterBucketBehavior);
		DispenserBlock.registerBehavior(INFINITE_CUSTOM_LIQUID_BUCKET, waterBucketBehavior);
		DispenserBlock.registerProjectileBehavior(REALISTIC_SNOWBALL_ITEM);

		registerFireDispensers();

		BlockEntityTypes.CAMPFIRE.addValidBlock(REALISTIC_CAMPFIRE);
		BlockEntityTypes.CAMPFIRE.addValidBlock(REALISTIC_SOUL_CAMPFIRE);
		BlockEntityTypes.FURNACE.addValidBlock(REALISTIC_FURNACE);
		BlockEntityTypes.BLAST_FURNACE.addValidBlock(REALISTIC_BLAST_FURNACE);
		BlockEntityTypes.SMOKER.addValidBlock(REALISTIC_SMOKER);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
			.register(output -> {
				output.insertAfter(Items.WATER_BUCKET, REALISTIC_WATER_BUCKET);
				output.insertAfter(REALISTIC_WATER_BUCKET, SMALL_REALISTIC_WATER_BUCKET);
				output.insertAfter(SMALL_REALISTIC_WATER_BUCKET, ULTRA_REALISTIC_WATER_BUCKET);
				output.insertAfter(ULTRA_REALISTIC_WATER_BUCKET, SMALL_ULTRA_REALISTIC_WATER_BUCKET);
				output.insertAfter(Items.LAVA_BUCKET, REALISTIC_LAVA_BUCKET);
				output.insertAfter(REALISTIC_LAVA_BUCKET, REALISTIC_SLIME_BUCKET);
				output.insertAfter(REALISTIC_SLIME_BUCKET, CONVERTER);
				output.insertAfter(CONVERTER, WAVE_MAKER_ITEM);
				output.insertAfter(WAVE_MAKER_ITEM, WATER_DRAIN_ITEM);
				output.insertAfter(WATER_DRAIN_ITEM, SPECIAL_SPONGE_ITEM);
				output.insertAfter(WATER_DRAIN_ITEM, HOT_PLATE_ITEM);
			});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
			.register(output -> output.insertAfter(Items.SNOWBALL, REALISTIC_SNOWBALL_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
			.register(output -> {
				output.accept(WOBBLY_SLIME_ITEM);
				output.accept(WOBBLY_HONEY_ITEM);
				output.insertAfter(Items.FLINT_AND_STEEL, REALISTIC_FLINT_AND_STEEL);
				output.insertAfter(REALISTIC_FLINT_AND_STEEL, REALISTIC_FIRE_ITEM);
				output.insertAfter(Items.FIRE_CHARGE, REALISTIC_FIRE_CHARGE);
			});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
			.register(output -> {
				output.insertAfter(Items.TORCH, REALISTIC_TORCH_ITEM);
				output.insertAfter(Items.SOUL_TORCH, REALISTIC_SOUL_TORCH_ITEM);
				output.insertAfter(Items.COPPER_TORCH, REALISTIC_COPPER_TORCH_ITEM);
				output.insertAfter(Items.CAMPFIRE, REALISTIC_CAMPFIRE_ITEM);
				output.insertAfter(Items.SOUL_CAMPFIRE, REALISTIC_SOUL_CAMPFIRE_ITEM);
				output.insertAfter(Items.FURNACE, REALISTIC_FURNACE_ITEM);
				output.insertAfter(Items.BLAST_FURNACE, REALISTIC_BLAST_FURNACE_ITEM);
				output.insertAfter(Items.SMOKER, REALISTIC_SMOKER_ITEM);
				REALISTIC_CANDLE_ITEMS.forEach((name, item) -> output.accept(item));
			});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS)
			.register(output -> output.insertAfter(Items.REDSTONE_TORCH, REALISTIC_REDSTONE_TORCH_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS)
			.register(output -> {
				output.insertAfter(Items.SAND, REALISTIC_SAND_ITEM);
				output.insertAfter(Items.GRAVEL, REALISTIC_GRAVEL_ITEM);
				output.insertAfter(Items.SNOW_BLOCK, REALISTIC_SNOW_LAYER_ITEM);
				output.insertAfter(REALISTIC_SNOW_LAYER_ITEM, REALISTIC_SNOWBALL_ITEM);
				output.insertAfter(Items.OAK_LEAVES, REALISTIC_LEAVES_ITEM);
			});
	}
}
