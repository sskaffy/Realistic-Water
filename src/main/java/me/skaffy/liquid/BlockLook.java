package me.skaffy.liquid;

import net.minecraft.world.level.block.SoundType;

public enum BlockLook {
	GLASS("Glass", true, true, SoundType.GLASS),
	ICE("Ice", true, true, SoundType.GLASS),
	CRYSTAL("Crystal", false, false, SoundType.AMETHYST),
	STONE("Stone", false, false, SoundType.STONE),
	BRICKS("Bricks", false, false, SoundType.STONE),
	CONCRETE("Concrete", false, false, SoundType.STONE),
	PLANKS("Wood", false, true, SoundType.WOOD),
	WOOL("Wool", false, false, SoundType.WOOL),
	METAL("Metal", false, true, SoundType.METAL);

	public static final BlockLook[] ALL = values();
	static final String[] NAMES = names();

	public final String label;
	public final boolean seeThrough;
	public final boolean plates;
	public final SoundType sound;

	BlockLook(String label, boolean seeThrough, boolean plates, SoundType sound) {
		this.label = label;
		this.seeThrough = seeThrough;
		this.plates = plates;
		this.sound = sound;
	}

	public static BlockLook of(float value) {
		return ALL[Math.min(Math.max(Math.round(value), 0), ALL.length - 1)];
	}

	private static String[] names() {
		String[] out = new String[values().length];
		for (BlockLook l : values()) {
			out[l.ordinal()] = l.label;
		}
		return out;
	}
}
