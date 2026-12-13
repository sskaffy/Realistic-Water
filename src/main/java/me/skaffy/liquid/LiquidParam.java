package me.skaffy.liquid;

public enum LiquidParam {
	FORM("form", "What is it", Group.PHYSICS, F.ALL, 0, MaterialForm.NAMES,
		"Liquid pours and flows. Powder piles up and slides like sand. Gas floats, swirls and fades. Block is a "
			+ "placeable block (glass, stone, wood...) that shatters into pieces. Changing this picks the first \"Start from\" of that kind."),
	TYPE("type", "Start from", Group.PHYSICS, F.ALL, 0, LiquidType.NAMES,
		"The family this one starts from. Picking one fills in every setting below with that family's values; change any of "
			+ "them afterwards. It decides nothing by itself: two with the same sliders behave the same."),
	GRAVITY("gravity", "Gravity", Group.PHYSICS, F.LIQUID | F.POWDER, 1.0F, 0.05F, 3.0F, 0.05F,
		"How hard it falls compared with realistic water. Low values drift like something in low gravity; high values slam down."),
	TOP_SPEED("top_speed", "Max flow speed", Group.PHYSICS, F.LIQUID, 40.0F, 0.5F, 40.0F, 0.5F,
		"The fastest it may ever move, in blocks per second. Water is 40, lava 5, slime 3. Low values make it creep."),
	SPLASH("splash", "Splashiness", Group.PHYSICS, F.LIQUID, 0.9F, 0.0F, 1.0F, 0.01F,
		"How long it keeps sloshing. 1 keeps every wave and splash going like water; 0 calms down at once like a heavy oil."),
	VISCOSITY("viscosity", "Thickness", Group.PHYSICS, F.LIQUID, 0.0F, 0.0F, 10.0F, 0.05F,
		"How thick it is. 0 is water, about 1.5 is slime, 6 and up is tar. Anything above 0 costs an extra solver pass each step."),
	STICKINESS("stickiness", "Wall stickiness", Group.PHYSICS, F.LIQUID, 0.0F, 0.0F, 40.0F, 0.5F,
		"How strongly it slows down against blocks it touches, so it clings to walls and ceilings instead of running off. Slime is 18."),
	CLING("cling", "Clings to things", Group.PHYSICS, F.LIQUID, 0.0F, 0.0F, 1.0F, 0.01F,
		"How much it is dragged along by players, mobs and moving blocks that touch it. 0 slides off, 1 moves with them."),
	HOLD("hold", "Keeps its shape", Group.PHYSICS, F.LIQUID, 0.0F, 0.0F, 3.0F, 0.05F,
		"Below this speed (blocks per second) a resting blob stops flowing and keeps its shape until something disturbs it. "
			+ "0 always levels out like a liquid; slime is 0.6."),
	FRICTION("friction", "Ground friction", Group.PHYSICS, F.LIQUID, 30.0F, 0.0F, 400.0F, 1.0F,
		"How much thin puddles are slowed by the ground under them. Low values spread into a wide film; high values stay in a thick pool."),
	PUDDLE_LIFE("puddle_life", "Stray drops last", Group.PHYSICS, F.LIQUID, 3.0F, 0.5F, 60.0F, 0.5F,
		"How many seconds a lone drop or thin splash lasts before it dries up. Long lives leave more lingering droplets to simulate."),
	PILE_ANGLE("pile_angle", "Pile steepness", Group.PHYSICS, F.POWDER, 15.0F, 2.0F, 60.0F, 1.0F,
		"How steep its piles can stand, in degrees. Low values slump flat like dry sugar; high values make tall, steep heaps."),
	CLUMPING("clumping", "Clumps together", Group.PHYSICS, F.POWDER, 0.015F, 0.0F, 0.3F, 0.005F,
		"How much the grains stick to each other. 0 is dry sand that pours freely; high values hold clumps and overhangs like wet clay."),
	GRAIN_SIZE("grain_size", "Grain size", Group.PHYSICS, F.POWDER, 1.0F, 0.3F, 4.0F, 0.1F,
		"How big each grain is drawn, compared with sand. Only the look changes, not how it moves."),
	RISE("rise", "Rises", Group.PHYSICS, F.GAS, 1.2F, -3.0F, 3.0F, 0.05F,
		"How fast it floats up. 0 hangs in the air; below 0 it sinks and spreads over the ground like a heavy gas."),
	GAS_LIFE("gas_life", "Lasts", Group.PHYSICS, F.GAS, 8.0F, 1.0F, 60.0F, 0.5F,
		"How many seconds a puff lasts before it fades away. Long lives make bigger clouds and more to simulate."),
	SWIRL("swirl", "Swirls", Group.PHYSICS, F.GAS, 0.6F, 0.0F, 3.0F, 0.05F,
		"How much it curls and drifts around. 0 moves in straight lines; high values tumble like thick smoke."),
	PUFF_SIZE("puff_size", "Puff size", Group.PHYSICS, F.GAS, 1.0F, 0.3F, 3.0F, 0.05F,
		"How big each little puff is. Big puffs look softer and need fewer of them."),
	GAS_AMOUNT("gas_amount", "Cloud size", Group.PHYSICS, F.GAS, 4.0F, 0.5F, 16.0F, 0.5F,
		"How many blocks of gas one bucket lets out, and how much a vent puffs out every second."),
	SHARDS("shards", "Pieces", Group.PHYSICS, F.GLASS, 60.0F, 0.0F, 300.0F, 5.0F,
		"How many pieces it breaks into. 0 just disappears like a vanilla block."),
	SHARD_SIZE("shard_size", "Piece size", Group.PHYSICS, F.GLASS, 1.0F, 0.3F, 3.0F, 0.05F,
		"How big the pieces are. Small values make fine glittering bits, large values make big chunks."),
	SHARD_FORCE("shard_force", "Shatter force", Group.PHYSICS, F.GLASS, 1.0F, 0.0F, 4.0F, 0.05F,
		"How hard the pieces fly apart. 0 just drops them in place."),
	SHARD_LIFE("shard_life", "Pieces stay", Group.PHYSICS, F.GLASS, 6.0F, 0.5F, 300.0F, 0.5F,
		"How many seconds the pieces lie on the ground before they fade away. Turn on \"Pieces never vanish\" to keep them."),
	SHARD_FOREVER("shard_forever", "Pieces never vanish", Group.PHYSICS, F.GLASS, false,
		"The pieces stay on the ground until you leave the world (or pick them up with a left click if that is on). Lots of "
			+ "pieces lying around cost a little: the game keeps at most about 16000 particles, then new ones stop appearing."),
	SHARD_CLICK("shard_click", "Left click removes pieces", Group.PHYSICS, F.GLASS, false,
		"Left click a piece lying on the ground (or flying) to clear it away, one piece per click. While you aim at a piece, "
			+ "the click goes to the piece instead of the block behind it."),
	DETAIL("detail", "Detail (costly)", Group.PHYSICS, F.LIQUID | F.POWDER, 6.0F, 2.0F, 12.0F, 1.0F,
		"Simulation cells per block. Higher looks finer and costs much more (8 times the work for double the "
			+ "detail). Thick liquids look fine at 4."),

	LOOK("look", "Looks like", Group.LOOK, F.LIQUID, 0, new String[]{"Clear liquid", "Gel", "Molten"},
		"How it is drawn. Clear liquid is see-through with reflections like water. Gel is a soft, glossy jelly. "
			+ "Molten glows by itself like lava."),
	TINT("tint", "Tint with colour", Group.LOOK, F.GLASS, false,
		"Off: the block and its pieces keep the texture's own colours, and your colour is only used for its name. On: the whole "
			+ "block, its pieces and the bits you kick up walking on it are coloured with your colour."),
	BLOCK_LOOK("block_look", "Block look", Group.LOOK, F.GLASS, 0, BlockLook.NAMES,
		"Which texture the block is made from (coloured with your colour only if \"Tint with colour\" is on). Glass and ice are "
			+ "see-through; the rest are solid. Also changes its sounds and the shape of its pieces. Blocks already placed keep "
			+ "their look until they are placed again. Not used while \"Copy a block\" has a block in it."),
	PIECES_3D("pieces_3d", "3D pieces", Group.LOOK, F.GLASS, true,
		"On: it breaks into small solid 3D pieces with thickness and shaded sides that tumble and land flat. Off: flat cut-outs "
			+ "like normal particles, which is cheaper."),
	GRAIN_LOOK("grain_look", "Grain texture", Group.LOOK, F.POWDER, 0, new String[]{"Sandy", "Pebbly", "Fine powder", "Snowy", "Plain"},
		"Which texture the grains are made from, coloured with your colour. Plain is one flat colour."),
	RED("red", "Red", Group.LOOK, F.ALL, 60.0F, 0.0F, 255.0F, 1.0F, "Red part of the colour."),
	GREEN("green", "Green", Group.LOOK, F.ALL, 140.0F, 0.0F, 255.0F, 1.0F, "Green part of the colour."),
	BLUE("blue", "Blue", Group.LOOK, F.ALL, 230.0F, 0.0F, 255.0F, 1.0F, "Blue part of the colour."),
	COLOR_MODE("color_mode", "Colour style", Group.LOOK, F.LIQUID, 0, new String[]{"One colour", "Gradient", "Rainbow"},
		"One colour: the whole liquid is one colour. Gradient: it fades between two colours in stripes. Rainbow: stripes of "
			+ "every colour. Set Colour movement above 0 to make the stripes flow."),
	RED2("red2", "Red (2nd)", Group.LOOK, F.LIQUID, 240.0F, 0.0F, 255.0F, 1.0F, "Red part of the gradient's second colour."),
	GREEN2("green2", "Green (2nd)", Group.LOOK, F.LIQUID, 120.0F, 0.0F, 255.0F, 1.0F, "Green part of the gradient's second colour."),
	BLUE2("blue2", "Blue (2nd)", Group.LOOK, F.LIQUID, 200.0F, 0.0F, 255.0F, 1.0F, "Blue part of the gradient's second colour."),
	PATTERN("pattern", "Stripe direction", Group.LOOK, F.LIQUID, 0, new String[]{"Up and down", "Sideways", "Diagonal"},
		"Which way the colour stripes run. Up and down changes colour with height; Sideways across the ground; Diagonal both."),
	STRIPE_SIZE("stripe_size", "Stripe size", Group.LOOK, F.LIQUID, 8.0F, 1.0F, 64.0F, 0.5F,
		"How many blocks it takes to go through all the colours once. Small values make thin stripes."),
	COLOR_SPEED("color_speed", "Colour movement", Group.LOOK, F.LIQUID, 0.0F, 0.0F, 10.0F, 0.1F,
		"How fast the colours flow along the stripes, in blocks per second. 0 keeps them still."),
	OPACITY("opacity", "Colour strength", Group.LOOK, F.LIQUID | F.GAS, 0.35F, 0.0F, 1.0F, 0.01F,
		"How much you can see through it. 0 is as clear as glass, 1 is solid colour you cannot see through."),
	GLOW("glow", "Glow", Group.LOOK, F.LIQUID | F.POWDER | F.GAS, 0.0F, 0.0F, 2.0F, 0.01F,
		"How much it shines by itself in the dark. This is only how it is drawn: it does not light up blocks around it."),
	SHINE("shine", "Shine", Group.LOOK, F.LIQUID, 1.0F, 0.0F, 3.0F, 0.05F, "How bright the sun's glint on the surface is."),
	ROUGHNESS("roughness", "Surface roughness", Group.LOOK, F.LIQUID, 0.06F, 0.01F, 1.0F, 0.01F,
		"How blurred the glint is. Low is a sharp mirror-like sparkle, high is a wide soft sheen."),
	RIPPLES("ripples", "Ripples", Group.LOOK, F.LIQUID, 0.5F, 0.0F, 1.0F, 0.01F, "How strong the fine ripples drawn on the surface are."),
	REFRACTION("refraction", "Refraction", Group.LOOK, F.LIQUID, 0.05F, 0.0F, 0.2F, 0.005F, "How much things seen through it are bent."),
	SMOOTHING("smoothing", "Surface smoothing", Group.LOOK, F.LIQUID, 0.5F, 0.0F, 1.0F, 0.01F,
		"How rounded the surface is. Low shows every drop, high melts it into one smooth skin."),
	FOAM("foam", "Foam and spray", Group.LOOK, F.LIQUID, true,
		"White foam, bubbles and spray where it churns. Only thin liquids make foam: it is off whenever Thickness, Wall "
			+ "stickiness or Holds its shape is above 0."),
	TEXTURE("texture", "Crust texture", Group.LOOK, F.LIQUID, true, "Molten look only: cooler dark crust and bright veins drifting on the surface."),

	DRAG("drag", "Slows you down", Group.EFFECTS, F.LIQUID | F.POWDER, 0.0F, 0.0F, 1.0F, 0.01F,
		"How much players and mobs are slowed while inside it. 0 is like air, 0.6 is slime, 1 is close to stuck."),
	DAMAGE("damage", "Hurts you", Group.EFFECTS, F.LIQUID | F.POWDER | F.GAS, 0.0F, 0.0F, 20.0F, 0.5F,
		"Damage per second to anything inside it, in half hearts. 0 is harmless."),
	EFFECT("effect", "Gives effect", Group.EFFECTS, F.LIQUID | F.POWDER | F.GAS, 0, Effects.NAMES,
		"A potion effect given to players and mobs while they are inside it, lasting a few seconds after they leave."),
	BURNS("burns", "Sets on fire", Group.EFFECTS, F.LIQUID | F.POWDER | F.GAS, false, "Sets players and mobs inside it on fire."),
	EXTINGUISHES("extinguishes", "Puts out fire", Group.EFFECTS, F.LIQUID | F.POWDER, true, "Puts out players and mobs that are on fire."),
	ARROW_SHATTER("arrow_shatter", "Arrows break it", Group.EFFECTS, F.GLASS, true, "Arrows, tridents and snowballs shatter it when they hit."),
	FALL_SHATTER("fall_shatter", "Breaks when landed on", Group.EFFECTS, F.GLASS, false,
		"It shatters under anything that falls onto it from more than 3 blocks up."),
	STEP_SHATTER("step_shatter", "Cracks underfoot", Group.EFFECTS, F.GLASS, false,
		"Very thin: it shatters a moment after anything walks on it. Sneak to cross it safely.");

	public enum Group {
		PHYSICS("Physics"),
		LOOK("Look"),
		EFFECTS("Effects");

		public final String title;

		Group(String title) {
			this.title = title;
		}
	}

	public enum Kind {
		SLIDER,
		TOGGLE,
		CHOICE
	}

	static final class F {
		static final int LIQUID = 1;
		static final int POWDER = 2;
		static final int GAS = 4;
		static final int GLASS = 8;
		static final int ALL = 15;
	}

	public static final class Effects {
		public static final String[] NAMES = {"None", "Poison", "Slowness", "Weakness", "Blindness", "Nausea", "Levitation", "Regeneration", "Speed",
			"Jump boost", "Night vision", "Glowing", "Slow falling"};
		public static final String[] IDS = {"", "poison", "slowness", "weakness", "blindness", "nausea", "levitation", "regeneration", "speed",
			"jump_boost", "night_vision", "glowing", "slow_falling"};

		private Effects() {
		}
	}

	public static final LiquidParam[] ALL = values();

	public final String id;
	public final String label;
	public final Group group;
	public final int forms;
	public final Kind kind;
	public final float fallback;
	public final float min;
	public final float max;
	public final float step;
	public final String[] choices;
	public final String tip;

	LiquidParam(String id, String label, Group group, int forms, float fallback, float min, float max, float step, String tip) {
		this(id, label, group, forms, Kind.SLIDER, fallback, min, max, step, new String[0], tip);
	}

	LiquidParam(String id, String label, Group group, int forms, boolean fallback, String tip) {
		this(id, label, group, forms, Kind.TOGGLE, fallback ? 1.0F : 0.0F, 0.0F, 1.0F, 1.0F, new String[0], tip);
	}

	LiquidParam(String id, String label, Group group, int forms, int fallback, String[] choices, String tip) {
		this(id, label, group, forms, Kind.CHOICE, fallback, 0.0F, choices.length - 1, 1.0F, choices, tip);
	}

	LiquidParam(String id, String label, Group group, int forms, Kind kind, float fallback, float min, float max, float step, String[] choices, String tip) {
		this.id = id;
		this.label = label;
		this.group = group;
		this.forms = forms;
		this.kind = kind;
		this.fallback = fallback;
		this.min = min;
		this.max = max;
		this.step = step;
		this.choices = choices;
		this.tip = tip;
	}

	public boolean appliesTo(MaterialForm form) {
		return (this.forms & form.bit()) != 0;
	}

	public float clean(float value) {
		if (!Float.isFinite(value)) {
			return this.fallback;
		}
		float v = Math.min(Math.max(value, this.min), this.max);
		if (this.step > 0.0F) {
			v = this.min + Math.round((v - this.min) / this.step) * this.step;
		}
		return Math.min(Math.max(v, this.min), this.max);
	}

	public boolean whole() {
		return this.kind != Kind.SLIDER || this.step >= 1.0F;
	}

	public String format(float value) {
		if (this.kind == Kind.TOGGLE) {
			return value >= 0.5F ? "On" : "Off";
		}
		if (this.kind == Kind.CHOICE) {
			int i = Math.min(Math.max(Math.round(value), 0), this.choices.length - 1);
			return this.choices[i];
		}
		if (this.step >= 1.0F) {
			return Integer.toString(Math.round(value));
		}
		return this.step >= 0.1F ? String.format(java.util.Locale.ROOT, "%.1f", value)
			: this.step >= 0.01F ? String.format(java.util.Locale.ROOT, "%.2f", value) : String.format(java.util.Locale.ROOT, "%.3f", value);
	}
}
