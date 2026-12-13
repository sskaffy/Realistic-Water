package me.skaffy.liquid;

public enum MaterialForm {
	LIQUID("Liquid", "Pours and flows. Comes in a bucket."),
	POWDER("Powder", "Piles up and slides like realistic sand; you wade through it and push it around. Comes in a bucket."),
	GAS("Gas", "Floats, rises or sinks, swirls and fades away. A bucket lets out a cloud; an infinite bucket places a vent."),
	GLASS("Block", "A block in your colour and look (glass, ice, stone, wood, metal...) that shatters into pieces when it breaks.");

	public static final MaterialForm[] ALL = values();
	static final String[] NAMES = names();

	public final String label;
	public final String blurb;

	MaterialForm(String label, String blurb) {
		this.label = label;
		this.blurb = blurb;
	}

	public int bit() {
		return 1 << this.ordinal();
	}

	public static MaterialForm of(float value) {
		return ALL[Math.min(Math.max(Math.round(value), 0), ALL.length - 1)];
	}

	private static String[] names() {
		String[] out = new String[values().length];
		for (MaterialForm f : values()) {
			out[f.ordinal()] = f.label;
		}
		return out;
	}
}
