package me.skaffy.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import java.util.Set;
import me.skaffy.client.vk.SparseBuf;
import me.skaffy.client.vk.Vk;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.mojang.renderpearl.backend.vulkan.VulkanBackend")
public class VulkanSparseFeaturesMixin {
	private static final String MEMORY_BUDGET = "VK_EXT_memory_budget";

	@WrapOperation(method = "createDevice(Lcom/mojang/renderpearl/api/device/GpuDebugOptions;)Lcom/mojang/renderpearl/api/device/GpuDevice;",
		require = 0,
		at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanBackend;createDevice(Lcom/mojang/renderpearl/backend/vulkan/init/FeatureSet;Lcom/mojang/renderpearl/backend/vulkan/VulkanPhysicalDevice;)Lorg/lwjgl/vulkan/VkDevice;"))
	private VkDevice realisticWater$enableSparse(FeatureSet features, VulkanPhysicalDevice physical, Operation<VkDevice> original) {
		boolean budget = budgetUsable(physical.vkPhysicalDevice()) && !features.extensions().contains(MEMORY_BUDGET);
		FeatureSet base = features;
		if (budget) {
			base = features.composite(new FeatureSet("Realistic Water memory budget", Set.of(MEMORY_BUDGET), Set.of()));
		}
		boolean usable = sparseUsable(physical.vkPhysicalDevice());
		if (usable) {
			try {
				FeatureSet sparse = new FeatureSet("Realistic Water sparse water grid", Set.of(), Set.of(
					new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "sparseBinding"),
					new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "sparseResidencyBuffer")));
				VkDevice device = original.call(base.composite(sparse), physical);
				SparseBuf.setSupported(true);
				Vk.realBudget = budget;
				return device;
			} catch (Exception e) {
				me.skaffy.RealisticWater.LOGGER.warn("Realistic Water: the device couldn't be made with sparse buffers, making it without", e);
			}
		}
		SparseBuf.setSupported(false);
		if (budget) {
			try {
				VkDevice device = original.call(base, physical);
				Vk.realBudget = true;
				return device;
			} catch (Exception e) {
				me.skaffy.RealisticWater.LOGGER.warn("Realistic Water: the device couldn't be made with the memory budget extension, making it without", e);
			}
		}
		Vk.realBudget = false;
		return original.call(features, physical);
	}

	@WrapOperation(method = "createVma", require = 0,
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/util/vma/Vma;vmaCreateAllocator(Lorg/lwjgl/util/vma/VmaAllocatorCreateInfo;Lorg/lwjgl/PointerBuffer;)I"))
	private static int realisticWater$vmaBudget(VmaAllocatorCreateInfo info, PointerBuffer out, Operation<Integer> original) {
		if (Vk.realBudget) {
			info.flags(info.flags() | Vma.VMA_ALLOCATOR_CREATE_EXT_MEMORY_BUDGET_BIT);
			int r = original.call(info, out);
			if (r == VK10.VK_SUCCESS) {
				me.skaffy.RealisticWater.LOGGER.info("Realistic Water: VRAM budget read from the graphics driver (VK_EXT_memory_budget)");
				return r;
			}
			info.flags(info.flags() & ~Vma.VMA_ALLOCATOR_CREATE_EXT_MEMORY_BUDGET_BIT);
			Vk.realBudget = false;
		}
		return original.call(info, out);
	}

	private static boolean budgetUsable(VkPhysicalDevice physical) {
		try {
			return VulkanUtils.enumerateExtensions(physical).contains(MEMORY_BUDGET);
		} catch (Exception e) {
			return false;
		}
	}

	private static boolean sparseUsable(VkPhysicalDevice physical) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPhysicalDeviceFeatures has = VkPhysicalDeviceFeatures.calloc(stack);
			VK10.vkGetPhysicalDeviceFeatures(physical, has);
			VkPhysicalDeviceProperties props = VkPhysicalDeviceProperties.calloc(stack);
			VK10.vkGetPhysicalDeviceProperties(physical, props);
			return has.sparseBinding() && has.sparseResidencyBuffer() && props.sparseProperties().residencyNonResidentStrict();
		} catch (RuntimeException e) {
			return false;
		}
	}
}
