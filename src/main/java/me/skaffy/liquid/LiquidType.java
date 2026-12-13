package me.skaffy.liquid;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public enum LiquidType {
	WATER(MaterialForm.LIQUID, "Thin liquid", "Runs, splashes and foams like water.", 0x3C8CE6),
	OIL(MaterialForm.LIQUID, "Oil", "Thin but lazy: spreads wide, settles quickly, no foam.", 0xC9A227),
	SYRUP(MaterialForm.LIQUID, "Syrup", "Thick and slow, pours in ropes, always levels out in the end.", 0xD98A1F),
	SLIME(MaterialForm.LIQUID, "Slime", "Thick, sticky, and keeps its shape once it rests.", 0x6FCB5A),
	MOLTEN(MaterialForm.LIQUID, "Molten", "Heavy, slow and glowing, like lava. Burns.", 0xFF6A14),
	METAL(MaterialForm.LIQUID, "Liquid metal", "Very heavy, very shiny, beads up and never foams.", 0xC4CAD2),
	FLOATY(MaterialForm.LIQUID, "Floaty", "Weak gravity: big slow blobs and lazy splashes.", 0xB06CF0),
	TAR(MaterialForm.LIQUID, "Tar", "Almost solid. Crawls, sticks to everything, traps whatever walks in.", 0x1E1A17),

	COLOURED_SAND(MaterialForm.POWDER, "Coloured sand", "Pours and piles exactly like sand, in your colour.", 0xE07A3C),
	ASH(MaterialForm.POWDER, "Ash", "Light, soft and fine: low flat heaps that puff apart.", 0x6B6866),
	POWDER_SNOW(MaterialForm.POWDER, "Powder snow", "Fluffy and a little sticky; slows you down and keeps you cool.", 0xF4F8FC),
	SALT(MaterialForm.POWDER, "Salt", "Tiny bright crystals that pour freely into steep cones.", 0xF2EEE6),
	GLOW_DUST(MaterialForm.POWDER, "Glowing dust", "Fine dust that shines in the dark.", 0x7CF2D8),
	CLAY(MaterialForm.POWDER, "Wet clay", "Heavy, sticky clumps that hold steep walls and overhangs.", 0x9C7A66),

	SMOKE(MaterialForm.GAS, "Smoke", "Thick grey smoke that rolls upward and fades.", 0x5A5A5E),
	MIST(MaterialForm.GAS, "Mist", "Pale, soft and slow; hangs in the air for a long time.", 0xDCE6F0),
	HEAVY_GAS(MaterialForm.GAS, "Heavy gas", "Sinks, pours down stairs and pools in low places.", 0x9AC24A),
	TOXIC(MaterialForm.GAS, "Toxic gas", "A sickly cloud that poisons anything inside it.", 0x7FBF2A),
	SPORES(MaterialForm.GAS, "Glowing spores", "Tiny glowing specks drifting lazily upward.", 0x9CF2FF),

	CLEAR_GLASS(MaterialForm.GLASS, "Clear glass", "Nearly colourless glass that bursts into a shower of glinting shards.", 0xF0F6FA),
	STAINED_GLASS(MaterialForm.GLASS, "Coloured glass", "Strongly coloured glass, like stained glass.", 0x3C8CE6),
	FRAGILE_GLASS(MaterialForm.GLASS, "Fragile glass", "Breaks when shot or landed on, into lots of tiny pieces.", 0xBFE8F0),
	THICK_GLASS(MaterialForm.GLASS, "Thick glass", "Only breaks when mined, into a few heavy chunks.", 0x8FB8A8),

	ICE_BLOCK(MaterialForm.GLASS, "Ice", "A clear ice block that cracks apart into slippery chunks.", 0xDDEEFF),
	CRYSTAL_BLOCK(MaterialForm.GLASS, "Crystal", "Rings like amethyst and bursts into sharp glittering bits when shot.", 0xD8B0FF),
	STONE_BLOCK(MaterialForm.GLASS, "Crumbly stone", "Stone that crumbles into chunky rubble.", 0xFFFFFF),
	BRICK_BLOCK(MaterialForm.GLASS, "Bricks", "A brick block that breaks into heavy bits of brick.", 0xFFFFFF),
	WOOD_BLOCK(MaterialForm.GLASS, "Splintering wood", "Planks that splinter into thin pieces of wood.", 0xE8C89A),
	METAL_BLOCK(MaterialForm.GLASS, "Sheet metal", "Clangs and breaks into a few bent sheets of metal.", 0xFFFFFF);

	public static final LiquidType[] ALL = values();
	static final String[] NAMES = names();

	public final MaterialForm form;
	public final String label;
	public final String blurb;
	public final int color;

	LiquidType(MaterialForm form, String label, String blurb, int color) {
		this.form = form;
		this.label = label;
		this.blurb = blurb;
		this.color = color;
	}

	private static String[] names() {
		String[] out = new String[values().length];
		for (LiquidType t : values()) {
			out[t.ordinal()] = t.label;
		}
		return out;
	}

	public static LiquidType of(float value) {
		return ALL[Math.min(Math.max(Math.round(value), 0), ALL.length - 1)];
	}

	public static List<LiquidType> of(MaterialForm form) {
		List<LiquidType> out = new ArrayList<>();
		for (LiquidType t : ALL) {
			if (t.form == form) {
				out.add(t);
			}
		}
		return out;
	}

	public static LiquidType first(MaterialForm form) {
		return of(form).getFirst();
	}

	public float[] defaults() {
		Map<LiquidParam, Float> overrides = Presets.OVERRIDES.get(this);
		float[] out = new float[LiquidParam.ALL.length];
		for (LiquidParam p : LiquidParam.ALL) {
			Float o = overrides.get(p);
			out[p.ordinal()] = p.clean(o != null ? o : p.fallback);
		}
		out[LiquidParam.FORM.ordinal()] = this.form.ordinal();
		out[LiquidParam.TYPE.ordinal()] = this.ordinal();
		out[LiquidParam.RED.ordinal()] = (this.color >> 16) & 0xFF;
		out[LiquidParam.GREEN.ordinal()] = (this.color >> 8) & 0xFF;
		out[LiquidParam.BLUE.ordinal()] = this.color & 0xFF;
		return out;
	}

	private static final class Presets {
		static final Map<LiquidType, Map<LiquidParam, Float>> OVERRIDES = new EnumMap<>(LiquidType.class);

		private static final class Build {
			private final Map<LiquidParam, Float> map = new EnumMap<>(LiquidParam.class);

			Build set(LiquidParam p, double v) {
				this.map.put(p, (float) v);
				return this;
			}

			Build flag(LiquidParam p, boolean on) {
				return this.set(p, on ? 1.0 : 0.0);
			}
		}

		private static Build of(LiquidType type) {
			Build b = new Build();
			OVERRIDES.put(type, b.map);
			return b;
		}

		private static Build powder(LiquidType type) {
			return of(type).set(LiquidParam.DETAIL, 8).flag(LiquidParam.EXTINGUISHES, false);
		}

		private static Build block(LiquidType type, BlockLook look) {
			return of(type).set(LiquidParam.BLOCK_LOOK, look.ordinal());
		}

		private static Build gas(LiquidType type) {
			return of(type).flag(LiquidParam.EXTINGUISHES, false).set(LiquidParam.OPACITY, 0.35);
		}

		static {
			of(WATER);
			of(OIL).set(LiquidParam.SPLASH, 0.35).set(LiquidParam.FRICTION, 12).set(LiquidParam.TOP_SPEED, 18).set(LiquidParam.PUDDLE_LIFE, 12)
				.set(LiquidParam.OPACITY, 0.55).set(LiquidParam.SHINE, 1.6).set(LiquidParam.ROUGHNESS, 0.04).set(LiquidParam.RIPPLES, 0.15)
				.set(LiquidParam.SMOOTHING, 0.7).flag(LiquidParam.FOAM, false).set(LiquidParam.DRAG, 0.1).flag(LiquidParam.EXTINGUISHES, false);
			of(SYRUP).set(LiquidParam.VISCOSITY, 1.2).set(LiquidParam.STICKINESS, 4).set(LiquidParam.CLING, 0.35).set(LiquidParam.TOP_SPEED, 6)
				.set(LiquidParam.SPLASH, 0.2).set(LiquidParam.FRICTION, 90).set(LiquidParam.PUDDLE_LIFE, 20).set(LiquidParam.DETAIL, 4)
				.set(LiquidParam.OPACITY, 0.5).set(LiquidParam.SHINE, 1.4).set(LiquidParam.ROUGHNESS, 0.05).set(LiquidParam.RIPPLES, 0.0)
				.set(LiquidParam.SMOOTHING, 0.8).flag(LiquidParam.FOAM, false).set(LiquidParam.DRAG, 0.45);
			of(SLIME).set(LiquidParam.LOOK, 1).set(LiquidParam.VISCOSITY, 1.5).set(LiquidParam.STICKINESS, 18).set(LiquidParam.CLING, 0.85)
				.set(LiquidParam.HOLD, 0.6).set(LiquidParam.TOP_SPEED, 3).set(LiquidParam.SPLASH, 0.1).set(LiquidParam.FRICTION, 220)
				.set(LiquidParam.PUDDLE_LIFE, 8).set(LiquidParam.DETAIL, 4).set(LiquidParam.OPACITY, 0.6).set(LiquidParam.SHINE, 1.0)
				.set(LiquidParam.RIPPLES, 0.0).set(LiquidParam.SMOOTHING, 0.85).flag(LiquidParam.FOAM, false).set(LiquidParam.DRAG, 0.6)
				.flag(LiquidParam.EXTINGUISHES, false);
			of(MOLTEN).set(LiquidParam.LOOK, 2).set(LiquidParam.VISCOSITY, 0.6).set(LiquidParam.TOP_SPEED, 5).set(LiquidParam.SPLASH, 0.45)
				.set(LiquidParam.FRICTION, 140).set(LiquidParam.PUDDLE_LIFE, 5).set(LiquidParam.DETAIL, 4).set(LiquidParam.OPACITY, 0.9)
				.set(LiquidParam.GLOW, 1.0).set(LiquidParam.SHINE, 2.5).set(LiquidParam.ROUGHNESS, 0.35).set(LiquidParam.RIPPLES, 0.25)
				.set(LiquidParam.SMOOTHING, 0.75).flag(LiquidParam.FOAM, false).set(LiquidParam.DRAG, 0.5).set(LiquidParam.DAMAGE, 8)
				.flag(LiquidParam.BURNS, true).flag(LiquidParam.EXTINGUISHES, false);
			of(METAL).set(LiquidParam.GRAVITY, 1.8).set(LiquidParam.SPLASH, 0.6).set(LiquidParam.FRICTION, 4).set(LiquidParam.TOP_SPEED, 30)
				.set(LiquidParam.PUDDLE_LIFE, 30).set(LiquidParam.OPACITY, 1.0).set(LiquidParam.SHINE, 3.0).set(LiquidParam.ROUGHNESS, 0.03)
				.set(LiquidParam.RIPPLES, 0.05).set(LiquidParam.REFRACTION, 0.0).set(LiquidParam.SMOOTHING, 0.8).flag(LiquidParam.FOAM, false)
				.set(LiquidParam.DRAG, 0.3).flag(LiquidParam.EXTINGUISHES, false);
			of(FLOATY).set(LiquidParam.GRAVITY, 0.25).set(LiquidParam.SPLASH, 0.95).set(LiquidParam.TOP_SPEED, 12).set(LiquidParam.FRICTION, 10)
				.set(LiquidParam.PUDDLE_LIFE, 15).set(LiquidParam.OPACITY, 0.3).set(LiquidParam.GLOW, 0.35).set(LiquidParam.SMOOTHING, 0.7);
			of(TAR).set(LiquidParam.LOOK, 1).set(LiquidParam.VISCOSITY, 6).set(LiquidParam.STICKINESS, 30).set(LiquidParam.CLING, 1.0)
				.set(LiquidParam.HOLD, 0.3).set(LiquidParam.TOP_SPEED, 1.5).set(LiquidParam.SPLASH, 0.0).set(LiquidParam.FRICTION, 400)
				.set(LiquidParam.PUDDLE_LIFE, 60).set(LiquidParam.DETAIL, 4).set(LiquidParam.OPACITY, 1.0).set(LiquidParam.SHINE, 0.6)
				.set(LiquidParam.ROUGHNESS, 0.2).set(LiquidParam.RIPPLES, 0.0).set(LiquidParam.SMOOTHING, 0.9).flag(LiquidParam.FOAM, false)
				.set(LiquidParam.DRAG, 0.95).flag(LiquidParam.EXTINGUISHES, false);

			powder(COLOURED_SAND).set(LiquidParam.PILE_ANGLE, 15).set(LiquidParam.CLUMPING, 0.015).set(LiquidParam.GRAIN_LOOK, 0)
				.set(LiquidParam.DRAG, 0.15);
			powder(ASH).set(LiquidParam.GRAVITY, 0.6).set(LiquidParam.PILE_ANGLE, 8).set(LiquidParam.CLUMPING, 0.005).set(LiquidParam.GRAIN_SIZE, 0.6)
				.set(LiquidParam.GRAIN_LOOK, 2).set(LiquidParam.DRAG, 0.1);
			powder(POWDER_SNOW).set(LiquidParam.GRAVITY, 0.7).set(LiquidParam.PILE_ANGLE, 25).set(LiquidParam.CLUMPING, 0.05).set(LiquidParam.GRAIN_SIZE, 1.4)
				.set(LiquidParam.GRAIN_LOOK, 3).set(LiquidParam.DRAG, 0.5).flag(LiquidParam.EXTINGUISHES, true);
			powder(SALT).set(LiquidParam.PILE_ANGLE, 32).set(LiquidParam.CLUMPING, 0.0).set(LiquidParam.GRAIN_SIZE, 0.7).set(LiquidParam.GRAIN_LOOK, 2)
				.set(LiquidParam.DRAG, 0.15);
			powder(GLOW_DUST).set(LiquidParam.GRAVITY, 0.8).set(LiquidParam.PILE_ANGLE, 12).set(LiquidParam.CLUMPING, 0.01).set(LiquidParam.GRAIN_SIZE, 0.6)
				.set(LiquidParam.GRAIN_LOOK, 4).set(LiquidParam.GLOW, 1.0).set(LiquidParam.DRAG, 0.1);
			powder(CLAY).set(LiquidParam.GRAVITY, 1.3).set(LiquidParam.PILE_ANGLE, 45).set(LiquidParam.CLUMPING, 0.2).set(LiquidParam.GRAIN_SIZE, 1.6)
				.set(LiquidParam.GRAIN_LOOK, 4).set(LiquidParam.DRAG, 0.55).flag(LiquidParam.EXTINGUISHES, true);

			gas(SMOKE).set(LiquidParam.RISE, 1.0).set(LiquidParam.GAS_LIFE, 8).set(LiquidParam.SWIRL, 0.9).set(LiquidParam.PUFF_SIZE, 1.3)
				.set(LiquidParam.OPACITY, 0.45);
			gas(MIST).set(LiquidParam.RISE, 0.1).set(LiquidParam.GAS_LIFE, 25).set(LiquidParam.SWIRL, 0.3).set(LiquidParam.PUFF_SIZE, 2.0)
				.set(LiquidParam.OPACITY, 0.18).set(LiquidParam.GAS_AMOUNT, 8);
			gas(HEAVY_GAS).set(LiquidParam.RISE, -1.5).set(LiquidParam.GAS_LIFE, 20).set(LiquidParam.SWIRL, 0.25).set(LiquidParam.PUFF_SIZE, 1.4)
				.set(LiquidParam.OPACITY, 0.3).set(LiquidParam.GAS_AMOUNT, 6);
			gas(TOXIC).set(LiquidParam.RISE, 0.2).set(LiquidParam.GAS_LIFE, 15).set(LiquidParam.SWIRL, 0.6).set(LiquidParam.PUFF_SIZE, 1.3)
				.set(LiquidParam.OPACITY, 0.4).set(LiquidParam.EFFECT, 1).set(LiquidParam.DAMAGE, 1);
			gas(SPORES).set(LiquidParam.RISE, 0.25).set(LiquidParam.GAS_LIFE, 30).set(LiquidParam.SWIRL, 0.4).set(LiquidParam.PUFF_SIZE, 0.4)
				.set(LiquidParam.OPACITY, 0.6).set(LiquidParam.GLOW, 1.2).set(LiquidParam.GAS_AMOUNT, 2);

			of(CLEAR_GLASS).set(LiquidParam.SHARDS, 60).set(LiquidParam.SHARD_SIZE, 1.0).set(LiquidParam.SHARD_FORCE, 1.0).set(LiquidParam.SHARD_LIFE, 6);
			of(STAINED_GLASS).set(LiquidParam.SHARDS, 60).flag(LiquidParam.TINT, true).set(LiquidParam.SHARD_SIZE, 1.0).set(LiquidParam.SHARD_FORCE, 1.0).set(LiquidParam.SHARD_LIFE, 6);
			of(FRAGILE_GLASS).set(LiquidParam.SHARDS, 160).set(LiquidParam.SHARD_SIZE, 0.5).set(LiquidParam.SHARD_FORCE, 1.6).set(LiquidParam.SHARD_LIFE, 8)
				.flag(LiquidParam.ARROW_SHATTER, true).flag(LiquidParam.FALL_SHATTER, true);
			of(THICK_GLASS).set(LiquidParam.SHARDS, 20).set(LiquidParam.SHARD_SIZE, 2.2).set(LiquidParam.SHARD_FORCE, 0.5).set(LiquidParam.SHARD_LIFE, 12)
				.flag(LiquidParam.ARROW_SHATTER, false);
			block(ICE_BLOCK, BlockLook.ICE).set(LiquidParam.SHARDS, 35).set(LiquidParam.SHARD_SIZE, 1.6).set(LiquidParam.SHARD_FORCE, 0.7)
				.set(LiquidParam.SHARD_LIFE, 10).flag(LiquidParam.ARROW_SHATTER, false);
			block(CRYSTAL_BLOCK, BlockLook.CRYSTAL).set(LiquidParam.SHARDS, 90).set(LiquidParam.SHARD_SIZE, 0.7).set(LiquidParam.SHARD_FORCE, 1.8)
				.set(LiquidParam.SHARD_LIFE, 8);
			block(STONE_BLOCK, BlockLook.STONE).set(LiquidParam.SHARDS, 30).set(LiquidParam.SHARD_SIZE, 1.8).set(LiquidParam.SHARD_FORCE, 0.5)
				.set(LiquidParam.SHARD_LIFE, 12).flag(LiquidParam.ARROW_SHATTER, false);
			block(BRICK_BLOCK, BlockLook.BRICKS).set(LiquidParam.SHARDS, 24).set(LiquidParam.SHARD_SIZE, 2.0).set(LiquidParam.SHARD_FORCE, 0.5)
				.set(LiquidParam.SHARD_LIFE, 12).flag(LiquidParam.ARROW_SHATTER, false);
			block(WOOD_BLOCK, BlockLook.PLANKS).set(LiquidParam.SHARDS, 40).set(LiquidParam.SHARD_SIZE, 1.4).set(LiquidParam.SHARD_FORCE, 0.8)
				.set(LiquidParam.SHARD_LIFE, 10).flag(LiquidParam.ARROW_SHATTER, false);
			block(METAL_BLOCK, BlockLook.METAL).set(LiquidParam.SHARDS, 12).set(LiquidParam.SHARD_SIZE, 2.6).set(LiquidParam.SHARD_FORCE, 0.6)
				.set(LiquidParam.SHARD_LIFE, 15).flag(LiquidParam.ARROW_SHATTER, false);
		}
	}
}
