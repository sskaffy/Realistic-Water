package me.skaffy.item;

import java.util.List;
import me.skaffy.ModContent;
import me.skaffy.liquid.CustomLiquid;
import me.skaffy.liquid.CustomLiquids;
import me.skaffy.liquid.LiquidParam;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

public class CustomGlassItem extends BlockItem {
	public CustomGlassItem(Block block, Properties properties) {
		super(block, properties);
	}

	public static int slot(ItemStack stack) {
		Integer slot = stack.get(ModContent.LIQUID_SLOT);
		return slot == null ? 0 : Math.min(Math.max(slot, 0), CustomLiquid.MAX_SLOTS - 1);
	}

	public static ItemStack stack(int slot, @Nullable CustomLiquid glass, int count) {
		ItemStack stack = new ItemStack(ModContent.CUSTOM_GLASS_ITEM, count);
		stack.set(ModContent.LIQUID_SLOT, slot);
		describe(stack, glass != null ? glass : CustomLiquid.missing(slot));
		return stack;
	}

	private static void describe(ItemStack stack, CustomLiquid glass) {
		Component name = Component.literal(glass.name());
		String lookId = Integer.toString(me.skaffy.liquid.BlockLook.of(glass.get(LiquidParam.BLOCK_LOOK)).ordinal());
		CustomModelData look = new CustomModelData(List.of(), List.of(), List.of(lookId),
			List.of(glass.on(LiquidParam.TINT) ? glass.color() : 0xFFFFFF));
		if (!name.equals(stack.get(DataComponents.ITEM_NAME))) {
			stack.set(DataComponents.ITEM_NAME, name);
		}
		if (!look.equals(stack.get(DataComponents.CUSTOM_MODEL_DATA))) {
			stack.set(DataComponents.CUSTOM_MODEL_DATA, look);
		}
		net.minecraft.world.level.block.Block copied = glass.copiedBlock();
		net.minecraft.world.item.Item copiedItem = copied != null ? copied.asItem() : net.minecraft.world.item.Items.AIR;
		net.minecraft.resources.Identifier model = copiedItem != net.minecraft.world.item.Items.AIR
			? net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(copiedItem) : ModContent.CUSTOM_GLASS_ITEM_KEY.identifier();
		if (!model.equals(stack.get(DataComponents.ITEM_MODEL))) {
			stack.set(DataComponents.ITEM_MODEL, model);
		}
	}

	@Override
	public void inventoryTick(final ItemStack stack, final ServerLevel level, final Entity owner, final @Nullable EquipmentSlot slot) {
		if (level.getGameTime() % 40L != 0L) {
			return;
		}
		int glassSlot = slot(stack);
		CustomLiquid glass = CustomLiquids.get(level, glassSlot);
		describe(stack, glass != null ? glass : CustomLiquid.missing(glassSlot));
	}
}
