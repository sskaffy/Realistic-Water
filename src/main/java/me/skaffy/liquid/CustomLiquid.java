package me.skaffy.liquid;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

public record CustomLiquid(int slot, String name, float[] values, String block) {
	public static final int MAX_SLOTS = 64;
	public static final int MAX_NAME = 32;
	public static final int MAX_BLOCK = 96;

	public static final Codec<CustomLiquid> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.INT.fieldOf("slot").forGetter(CustomLiquid::slot),
		Codec.STRING.fieldOf("name").forGetter(CustomLiquid::name),
		Codec.unboundedMap(Codec.STRING, Codec.FLOAT).fieldOf("values").forGetter(CustomLiquid::valueMap),
		Codec.STRING.optionalFieldOf("block", "").forGetter(CustomLiquid::block)
	).apply(i, CustomLiquid::fromMap));

	public CustomLiquid {
		slot = Math.min(Math.max(slot, 0), MAX_SLOTS - 1);
		name = cleanName(name);
		float[] v = new float[LiquidParam.ALL.length];
		for (LiquidParam p : LiquidParam.ALL) {
			v[p.ordinal()] = p.clean(p.ordinal() < values.length ? values[p.ordinal()] : p.fallback);
		}
		values = v;
		block = cleanBlock(block);
	}

	public CustomLiquid(int slot, String name, float[] values) {
		this(slot, name, values, "");
	}

	public static String cleanBlock(String text) {
		String t = text == null ? "" : text.strip().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
		StringBuilder out = new StringBuilder();
		for (int k = 0; k < t.length() && out.length() < MAX_BLOCK; k++) {
			char c = t.charAt(k);
			if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == ':' || c == '.' || c == '/' || c == '-') {
				out.append(c);
			}
		}
		return out.toString();
	}

	public static @Nullable Block findBlock(String text) {
		String id = cleanBlock(text);
		if (id.isEmpty()) {
			return null;
		}
		Identifier key = Identifier.tryParse(id);
		if (key == null) {
			return null;
		}
		Block found = BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
		if (found == null || found == Blocks.AIR || found == Blocks.CAVE_AIR || found == Blocks.VOID_AIR
			|| found instanceof me.skaffy.block.CustomGlassBlock) {
			return null;
		}
		return found;
	}

	public @Nullable Block copiedBlock() {
		return this.is(MaterialForm.GLASS) ? findBlock(this.block) : null;
	}

	public static CustomLiquid of(int slot, String name, LiquidType type) {
		return new CustomLiquid(slot, name, type.defaults());
	}

	public static CustomLiquid missing(int slot) {
		float[] v = LiquidType.WATER.defaults();
		v[LiquidParam.RED.ordinal()] = 200.0F;
		v[LiquidParam.GREEN.ordinal()] = 60.0F;
		v[LiquidParam.BLUE.ordinal()] = 200.0F;
		v[LiquidParam.OPACITY.ordinal()] = 0.7F;
		v[LiquidParam.FOAM.ordinal()] = 0.0F;
		return new CustomLiquid(slot, "Unknown liquid", v);
	}

	private static String cleanName(String name) {
		String n = name == null ? "" : name.strip();
		StringBuilder out = new StringBuilder();
		for (int k = 0; k < n.length() && out.length() < MAX_NAME; k++) {
			char c = n.charAt(k);
			if (c >= ' ' && c != 127 && c != '§') {
				out.append(c);
			}
		}
		return out.isEmpty() ? "Liquid" : out.toString();
	}

	private Map<String, Float> valueMap() {
		Map<String, Float> out = new LinkedHashMap<>();
		for (LiquidParam p : LiquidParam.ALL) {
			out.put(p.id, this.values[p.ordinal()]);
		}
		return out;
	}

	private static CustomLiquid fromMap(int slot, String name, Map<String, Float> saved, String block) {
		Float type = saved.get(LiquidParam.TYPE.id);
		float[] v = LiquidType.of(type != null ? type : 0.0F).defaults();
		if (!saved.containsKey(LiquidParam.FORM.id)) {
			v[LiquidParam.FORM.ordinal()] = MaterialForm.LIQUID.ordinal();
		}
		for (LiquidParam p : LiquidParam.ALL) {
			Float f = saved.get(p.id);
			if (f != null) {
				v[p.ordinal()] = f;
			}
		}
		return new CustomLiquid(slot, name, v, block);
	}

	public static void write(FriendlyByteBuf buf, CustomLiquid liquid) {
		buf.writeVarInt(liquid.slot);
		buf.writeUtf(liquid.name, MAX_NAME);
		buf.writeVarInt(liquid.values.length);
		for (float v : liquid.values) {
			buf.writeFloat(v);
		}
		buf.writeUtf(liquid.block, MAX_BLOCK);
	}

	public static CustomLiquid read(FriendlyByteBuf buf) {
		int slot = buf.readVarInt();
		String name = buf.readUtf(MAX_NAME);
		int n = Math.min(buf.readVarInt(), 256);
		float[] v = new float[n];
		for (int k = 0; k < n; k++) {
			v[k] = buf.readFloat();
		}
		return new CustomLiquid(slot, name, v, buf.readUtf(MAX_BLOCK));
	}

	public float get(LiquidParam p) {
		return this.values[p.ordinal()];
	}

	public boolean on(LiquidParam p) {
		return this.values[p.ordinal()] >= 0.5F;
	}

	public int choice(LiquidParam p) {
		return Math.round(this.values[p.ordinal()]);
	}

	public CustomLiquid with(LiquidParam p, float value) {
		float[] v = this.values.clone();
		v[p.ordinal()] = value;
		return new CustomLiquid(this.slot, this.name, v, this.block);
	}

	public CustomLiquid withName(String name) {
		return new CustomLiquid(this.slot, name, this.values, this.block);
	}

	public CustomLiquid withSlot(int slot) {
		return new CustomLiquid(slot, this.name, this.values, this.block);
	}

	public CustomLiquid withBlock(String block) {
		return new CustomLiquid(this.slot, this.name, this.values, block);
	}

	public static final LiquidParam[] COLOUR_PARAMS = {
		LiquidParam.RED, LiquidParam.GREEN, LiquidParam.BLUE, LiquidParam.COLOR_MODE, LiquidParam.RED2, LiquidParam.GREEN2, LiquidParam.BLUE2,
		LiquidParam.PATTERN, LiquidParam.STRIPE_SIZE, LiquidParam.COLOR_SPEED
	};

	public static final int COLOURS_ONE = 0;
	public static final int COLOURS_GRADIENT = 1;
	public static final int COLOURS_RAINBOW = 2;

	public int color2() {
		return Math.round(this.get(LiquidParam.RED2)) << 16 | Math.round(this.get(LiquidParam.GREEN2)) << 8 | Math.round(this.get(LiquidParam.BLUE2));
	}

	public CustomLiquid withType(LiquidType type) {
		float[] v = type.defaults();
		for (LiquidParam p : COLOUR_PARAMS) {
			v[p.ordinal()] = this.values[p.ordinal()];
		}
		return new CustomLiquid(this.slot, this.name, v, this.block);
	}

	public LiquidType type() {
		return LiquidType.of(this.get(LiquidParam.TYPE));
	}

	public MaterialForm form() {
		return MaterialForm.of(this.get(LiquidParam.FORM));
	}

	public boolean is(MaterialForm form) {
		return this.form() == form;
	}

	public CustomLiquid withForm(MaterialForm form) {
		return form == this.form() ? this : this.withType(LiquidType.first(form));
	}

	public float glow() {
		return this.get(LiquidParam.GLOW);
	}

	public int color() {
		return Math.round(this.get(LiquidParam.RED)) << 16 | Math.round(this.get(LiquidParam.GREEN)) << 8 | Math.round(this.get(LiquidParam.BLUE));
	}

	public boolean viscous() {
		return this.get(LiquidParam.VISCOSITY) > 0.0F || this.get(LiquidParam.STICKINESS) > 0.0F || this.get(LiquidParam.HOLD) > 0.0F;
	}

	public boolean foams() {
		return this.on(LiquidParam.FOAM) && !this.viscous() && this.choice(LiquidParam.LOOK) != LOOK_GEL;
	}

	public int resolution() {
		return Math.max(1, Math.round(this.get(LiquidParam.DETAIL)));
	}

	public static final int LOOK_CLEAR = 0;
	public static final int LOOK_GEL = 1;
	public static final int LOOK_MOLTEN = 2;

	@Override
	public boolean equals(Object o) {
		return o instanceof CustomLiquid other && other.slot == this.slot && other.name.equals(this.name) && Arrays.equals(other.values, this.values)
			&& other.block.equals(this.block);
	}

	@Override
	public int hashCode() {
		return 31 * (31 * (31 * this.slot + this.name.hashCode()) + Arrays.hashCode(this.values)) + this.block.hashCode();
	}

	@Override
	public String toString() {
		return "CustomLiquid[" + this.slot + " " + this.name + "]";
	}
}
