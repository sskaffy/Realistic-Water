package me.skaffy.client.water;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.skaffy.RealisticWater;

public final class WaterSettingsInfo {
	public enum Cost {
		NONE("None", "No effect on performance."),
		LOW("Light", "Barely affects performance."),
		MEDIUM("Medium", "Noticeable on big bodies of fluid."),
		HIGH("Heavy", "Can cost a lot of frame time."),
		EXTREME("Extreme", "The biggest performance lever in the mod.");

		public final String label;
		public final String meaning;

		Cost(String label, String meaning) {
			this.label = label;
			this.meaning = meaning;
		}
	}

	public enum Kind {
		NUMBER,
		INTEGER,
		SWITCH,
		TEXT,
		CHOICE
	}

	private static final Map<String, List<String>> CHOICES = new LinkedHashMap<>();

	public static List<String> choices(String name) {
		return CHOICES.getOrDefault(name, List.of());
	}

	public record Info(String name, String category, String label, Kind kind, Cost cost, String costNote, String description, double min, double max,
		double step) {
	}

	private static final Map<String, Info> BY_NAME = new LinkedHashMap<>();
	private static final Map<String, List<String>> BY_CATEGORY = new LinkedHashMap<>();
	private static String category = "";

	private WaterSettingsInfo() {
	}

	public static final java.util.Set<String> RENDER_CATEGORIES = java.util.Set.of("Clip recording", "Replay render", "Render keys",
		"On screen in renders");

	public static List<String> categories() {
		return BY_CATEGORY.keySet().stream().filter(c -> !RENDER_CATEGORIES.contains(c)).toList();
	}

	public static List<String> names(String category) {
		return BY_CATEGORY.getOrDefault(category, List.of());
	}

	public static Info get(String name) {
		return BY_NAME.get(name);
	}

	public static List<String> search(String query) {
		String q = query.toLowerCase().trim();
		List<String> out = new ArrayList<>();
		for (Info info : BY_NAME.values()) {
			if (info.name.toLowerCase().contains(q) || info.label.toLowerCase().contains(q) || info.description.toLowerCase().contains(q)) {
				out.add(info.name);
			}
		}
		return out;
	}

	private static void category(String name) {
		category = name;
		BY_CATEGORY.putIfAbsent(name, new ArrayList<>());
	}

	private static void add(Info info) {
		BY_NAME.put(info.name, info);
		BY_CATEGORY.get(info.category).add(info.name);
	}

	private static void num(String name, String label, Cost cost, String costNote, double min, double max, double step, String description) {
		add(new Info(name, category, label, Kind.NUMBER, cost, costNote, description, min, max, step));
	}

	private static void integer(String name, String label, Cost cost, String costNote, int min, int max, String description) {
		add(new Info(name, category, label, Kind.INTEGER, cost, costNote, description, min, max, 1));
	}

	private static void toggle(String name, String label, Cost cost, String costNote, String description) {
		add(new Info(name, category, label, Kind.SWITCH, cost, costNote, description, 0, 1, 1));
	}

	private static void choice(String name, String label, Cost cost, String costNote, List<String> options, String description) {
		CHOICES.put(name, List.copyOf(options));
		add(new Info(name, category, label, Kind.CHOICE, cost, costNote, description, 0, options.size() - 1, 1));
	}

	private static void text(String name, String label, Cost cost, String costNote, String description) {
		add(new Info(name, category, label, Kind.TEXT, cost, costNote, description, 0, 0, 0));
	}

	private static final String LOOK = "Only changes a number in the shader.";
	private static final String ONE_PASS = "Changes how much one compute pass does, not how many there are.";

	static {
		category("Performance mode");
		choice("performanceMode", "Performance mode", Cost.EXTREME,
			"Off is the full look. High, Medium and Low trade more and more look and physics detail for speed; Low is for flooding whole villages.",
			PerformanceMode.LABELS,
			"Makes realistic water, lava, slime, sand and leaves much cheaper so far more of them fit on your PC. High is a bit faster, "
				+ "Medium is several times faster, Low is the fastest (coarser water, no whitewater, blobbier surface). While a mode is on it "
				+ "locks the settings it changes; your own values are kept and come back when you switch to Off. Changing it rebuilds the "
				+ "simulation from the blocks, so moving water snaps to its block shape once.");

		category("Water simulation");
		integer("simulationStyle", "Simulation Style", Cost.LOW, "Style 2 makes water move faster, so fast water can need an extra substep.", 1, 2,
			"1 is the older, softer water. 2 (the default) makes water feel less like jelly: it is as heavy as everything else in Minecraft (twice the Gravity setting), "
				+ "so it falls, spreads and sloshes quicker; slow water stops jiggling and settles flat while fast water stays just as "
				+ "splashy; and nearly level water is shaded flat instead of as soft bumps. Only placed water, not the realistic ocean.");
		toggle("vanillaWaterExchange", "Mix with vanilla water", Cost.LOW, "Checks blocks where flowing vanilla water appears.",
			"Realistic water that runs into still vanilla water (lakes, the sea) joins it, and flowing vanilla water that reaches "
				+ "realistic water turns into realistic water, so a vanilla stream keeps filling a realistic pool.");
		integer("resolution", "Resolution", Cost.EXTREME, "Cells per block in each direction: 6 to 12 is 8x the cells and particles, so roughly 8x the GPU time and memory.", 1, 16,
			"How many simulation cells fit along one block for water. Higher gives finer splashes, thinner sheets and smaller drops. Changing it rebuilds every water body.");
		toggle("modelCollision", "Water follows the model", Cost.LOW, "Players and humanoid mobs take 7 collider slots instead of 1.",
			"Players and humanoid mobs push water, sand, leaves and steam with the shape of their model (legs, body, arms, head, "
				+ "swinging as they walk) instead of their square hitbox. Other mobs still use their hitbox.");
		num("vramLimitGb", "Dedicated VRAM limit (GB)", Cost.NONE, "Past the limit new water memory lives in system RAM, which the GPU reads more slowly.", 0, 256, 0.5,
			"The most dedicated graphics memory the game may fill before new water memory goes to system RAM instead. 0 = automatic: "
				+ "90% of your graphics card's VRAM, always leaving at least 1 GB for Windows and other programs (about 14.3 on a "
				+ "16 GB card). Set a number to use exactly that; a very high number means no limit.");
		integer("boxMargin", "Box margin", Cost.MEDIUM, "Every extra cell of margin adds a shell of cells that are solved each step.", 0, 24,
			"Empty cells kept around the water so it has room to move into before the simulated area grows.");
		num("windowLookahead", "Fast-water lookahead", Cost.LOW, "Only uses more GPU memory; empty room is not solved.", 0, 3, 0.05,
			"Seconds of travel the simulated area reserves ahead of fast water, only on the sides it is moving toward. Water falling from high up then grows the area a few times instead of every few frames, each of which was a stutter. 0 turns it off.");
		num("cfl", "CFL number", Cost.HIGH, "Lower means more substeps per frame for fast water.", 0.25, 6, 0.05,
			"How many cells water may travel in one substep. Lower is more stable and accurate for fast flows but runs more substeps.");
		num("maxDt", "Max substep time", Cost.HIGH, "Lower forces more substeps every frame, even for calm water.", 0.002, 0.1, 0.001,
			"The longest one simulation substep may be, in seconds. Smaller is smoother and more stable.");
		integer("maxStepsPerFrame", "Max substeps per frame", Cost.HIGH, "Each substep is a full simulation step, about 15-40 GPU dispatches.", 1, 32,
			"Upper limit on substeps per frame while playing. When the limit is hit the water runs in slow motion instead of going unstable.");
		num("flipRatio", "FLIP ratio", Cost.NONE, LOOK, 0.8, 1, 0.001,
			"How much particles keep their own motion (FLIP) versus taking the smoothed grid velocity (PIC). Higher is splashier and livelier, lower is calmer and thicker.");
		num("surfaceFlatten", "Calm surface smoothing", Cost.LOW, LOOK, 0, 1, 0.05,
			"Blocks over which the top of the water is evened out. The surface is built from particles, so even still water has "
				+ "small lumps; this smooths the upward-facing top (not edges, walls or falls) so still water looks flat and the "
				+ "small waves drawn on it show. 0 = off.");
		num("calmDamping", "Calm water damping", Cost.NONE, LOOK, 0, 1, 0.05,
			"How fast slow water loses its motion (water style 2). 1 = the old strong settling: still water goes dead calm almost at "
				+ "once and feels heavy. Lower keeps small waves and sloshing alive longer, so water feels lighter; 0 = no extra damping.");
		num("volumeCorrection", "Volume correction", Cost.NONE, ONE_PASS, 0, 6, 0.1,
			"How hard the solver pushes apart particles that have bunched up, so water keeps its volume instead of slowly shrinking.");
		num("maxSpeed", "Max speed", Cost.LOW, "Faster water needs more substeps to stay stable.", 1, 100, 1,
			"Speed limit for water in blocks per second.");
		num("gravity", "Gravity", Cost.LOW, "Stronger gravity means faster water and more substeps.", 0, 30, 0.1,
			"Downward acceleration for water, lava and slime, in blocks per second squared. 9.81 is real-world gravity.");
		num("filmFriction", "Film friction", Cost.NONE, LOOK, 0, 300, 1,
			"How quickly a thin film of water on the ground stops sliding. Higher makes puddles settle faster, lower lets them spread thin.");
		num("filmDepth", "Film depth", Cost.NONE, LOOK, 0, 1, 0.01,
			"How shallow (in blocks) water has to be before film friction kicks in.");
		num("strandedTime", "Stranded drop lifetime", Cost.LOW, "Longer means more stray droplets stay alive and simulated.", 0, 20, 0.1,
			"Seconds a lone drop with few neighbours survives before it dries up.");
		integer("strandedNeighbors", "Stranded neighbour count", Cost.LOW, "Fewer means more lone drops are kept alive.", 0, 64,
			"A drop with fewer particles than this around it counts as stranded and starts drying up.");
		num("fluidRestSpeed", "Rest speed", Cost.MEDIUM, "Higher lets still water go to sleep sooner, which saves its whole simulation cost.", 0, 2, 0.01,
			"Below this speed (blocks per second) a body of water, lava or slime counts as calm.");
		num("fluidRestTime", "Rest time", Cost.MEDIUM, "Shorter puts calm bodies to sleep sooner. 0 never sleeps, so everything is simulated every frame.", 0, 10, 0.1,
			"Seconds a body must stay calm before it stops simulating until something disturbs it.");
		integer("lightRefreshBlocks", "Light refresh per frame", Cost.MEDIUM, "Main-thread light lookups per frame for each body; lower is cheaper on big bodies.", 256, 65536,
			"How many blocks of a body's light (block light, sky light, heat sources) are re-read every frame. Lower spreads a big flood's "
				+ "light update over more frames.");
		integer("blockSyncInterval", "Block sync interval", Cost.LOW, "Frames between turning the simulation back into blocks; higher is cheaper on huge floods.", 5, 600,
			"How many frames pass between saving where the water is as blocks on the server (only the host does this).");
		integer("fluidRestWhitewater", "Rest foam limit", Cost.LOW, "Lets bodies with leftover foam sleep sooner.", 0, 2000,
			"A body only goes to sleep when it has at most this many foam and spray particles left.");
		num("sourceFill", "Spring fill", Cost.LOW, "Fuller springs add particles faster.", 0, 1, 0.01,
			"How full a spring block (infinite water or lava) keeps itself, from empty to a full block.");
		toggle("bucketMakesSource", "Bucket makes spring", Cost.NONE, "Currently unused.",
			"Left over from an older version and currently has no effect.");

		category("Ultra realistic water");
		integer("ultraParticlesPerSide", "Particles per cell side", Cost.EXTREME,
			"Particles per cell = this cubed: 2 = 8, 3 = 27 (about 3.4x the particle work), 4 = 64 (8x). The grid work stays the same.", 2, 4,
			"How many water particles Ultra water packs into each simulation cell, along each side. More means smaller particles: thin "
				+ "streams, sheets and pours have several particles across instead of one or two, so they stay smooth and thin instead "
				+ "of breaking into blobs. Changing it rebuilds every water body.");
		toggle("ultraFlowLook", "Height map", Cost.HIGH, "Draws every Ultra particle as a small ellipsoid and smooths them on screen; a few full-screen passes.",
			"Draws calm Ultra water as one smooth height map surface (pools, lakes, rivers) with ripples riding the current, and "
				+ "moving water as thin, smooth surfaces melted together from the water particles, with flying water as continuous "
				+ "thin sheets. The simulation underneath is the same. Off uses the looks below instead.");
		num("ultraFlowFoam", "Height map foam", Cost.NONE, LOOK, 0, 3, 0.05, "How much white water the height map look shows where the water churns.");
		num("ultraFlowRipples", "Height map ripples", Cost.NONE, LOOK, 0, 3, 0.05, "Strength of the small ripples carried along by the current.");
		num("ultraFlowSwell", "Height map swell", Cost.NONE, LOOK, 0, 4, 0.05, "Strength of the long slow swells on deep water.");
		num("ultraFlowClarity", "Height map clarity", Cost.NONE, LOOK, 0.25, 4, 0.05, "How clear the water is: higher sees deeper before it turns blue.");
		toggle("ultraRayTrace", "Ray-traced look", Cost.EXTREME, "Every ultra water pixel walks a light ray through the 3D water: often the most expensive thing on screen.",
			"Draws Ultra water like an offline render: light bends through the real 3D water (in and out of every wave, sheet and drop), turns "
				+ "blue along its path, goes milky white where the water is churned with air, and reflects a bright sky. Off (the default) is the "
				+ "game-style look: scrolling ripples, clear turquoise to deep blue, crisp reflections, light lines on the floor and foam at the edges.");
		integer("ultraTraceSteps", "Ray steps", Cost.HIGH, "Cost per pixel grows with it.", 8, 1024,
			"How far each light ray may walk through the water, in small steps. Deep or big bodies of water need more.");
		num("ultraTint", "Blue tint", Cost.NONE, LOOK, 0, 3, 0.05,
			"0 is clear real water, 1 is the deep saturated blue of a rendered fluid simulation, higher is bluer still.");
		num("ultraAeration", "Churned whiteness", Cost.NONE, LOOK, 0, 4, 0.05,
			"How milky white water gets where it is full of air bubbles (under falls, splashes, rapids).");
		num("ultraDetail", "Surface detail", Cost.NONE, LOOK, 0, 3, 0.05,
			"Strength of the small crinkles on the surface, strongest where the water is churning.");
		num("ultraFoam", "Whitewater amount", Cost.HIGH, "Spawns that many times more foam, spray and bubble particles.", 0, 16, 0.25,
			"How much foam, spray and bubbles Ultra water makes compared to normal realistic water.");
		num("ultraFallSmoothing", "Falling water smoothing", Cost.LOW, "One extra pass over the surface grid each frame.", 0, 0.5, 0.01,
			"How much the shape of falling water, pours over block edges and water down walls is smoothed top to bottom (in blocks), "
				+ "so it is a smooth sheet instead of lumpy bobbles. Flat water and thin puddles are never changed. 0 is off.");
		toggle("ultraSmoothWater", "Smooth water", Cost.LOW, "Three extra passes over the surface grid each frame.",
			"Rounds off the whole Ultra water surface so it is smooth and glassy all over, like the small droplets are, instead of "
				+ "showing the lumps of single particles. Thin films and drops are kept. How strong: Smooth water amount.");
		num("ultraSmoothAmount", "Smooth water amount", Cost.LOW, "Bigger reaches further each pass.", 0.02, 0.5, 0.01,
			"How far (in blocks) Smooth water evens out the surface. Bigger is smoother but rounds small details away.");
		toggle("ultraSheets", "Thin falling sheets", Cost.LOW, "Finds the edges water pours over each frame and draws one strip per edge cell.",
			"Water pouring over a block edge is drawn as one smooth, paper-thin curtain following its real falling arc (glassy at the edge, "
				+ "streaks and ripples lower down, tearing into strands near the bottom) instead of falling particles breaking into blobs.");
		num("ultraFilmDepth", "Thinnest water", Cost.NONE, "Thin water keeps moving, so it stays awake a little longer.", 0, 0.2, 0.005,
			"How thin Ultra water may spread before it stops (blocks). Lower lets it run out into thinner sheets. The real limit is one "
				+ "layer of simulated water, about 0.5 / Ultra resolution blocks, so very low values need a high resolution.");
		num("ultraFoamBrightness", "Foam brightness", Cost.NONE, LOOK, 0, 1.5, 0.05,
			"How bright Ultra foam and churned white water are. Lower keeps the same amount of foam but softer and less glaring.");
		integer("ultraResolution", "Ultra resolution", Cost.EXTREME, "Cells per block for Ultra water only: 10 is about 4.6x the cells of 6, plus more substeps.", 1, 24,
			"How finely Ultra Realistic Water is simulated. It is its own setting so normal realistic water stays fast. Changing it rebuilds every water body.");
		num("ultraSwirl", "Swirl", Cost.LOW, "Two extra grid passes per substep.", 0, 2, 0.01,
			"Puts back the small eddies and curls a grid loses, so pours, splashes and stirred water keep turning instead of going smooth. 0 is off.");
		integer("ultraSolverIterations", "Ultra solver iterations", Cost.HIGH, "Each iteration is a few more GPU dispatches every substep.", 1, 40,
			"Pressure solver rounds for Ultra water (the higher of this and Solver iterations is used). Keeps it from squishing or bulging.");
		toggle("ultraOctree", "Octree cells (experimental)", Cost.MEDIUM, "Fewer, bigger cells deep inside the water; a different solver.",
			"Cells deep inside Ultra water merge into 2x, 4x and 8x bigger ones, while the surface, walls, glass and anything in the water "
				+ "keep the finest cells. The pressure solve uses the octree, and (with Octree particles) the deep water needs far fewer particles.");
		integer("ultraOctreeIterations", "Octree solver iterations", Cost.HIGH, "Each iteration is one multigrid cycle (about 25 small GPU passes) every substep.", 1, 100,
			"Pressure solver rounds when Octree cells are on. Too few and the water squishes or bulges.");
		integer("ultraOctreeBand", "Octree fine band", Cost.LOW, "Wider = more fine cells = slower solve.", 1, 6,
			"How many cells from the surface, blocks and entities stay at the finest size before cells start merging.");
		toggle("ultraOctreeParticles", "Octree particles", Cost.NONE, "Saves time: fewer particles deep inside the water.",
			"With Octree cells on: deep inside the water, groups of 8 particles merge into one that weighs as much as all of them, and "
				+ "split again before they reach the surface, a wall or anything in the water, so what you see keeps every particle.");
		toggle("ultraCaustics", "Caustics", Cost.MEDIUM, "Traces sun photons through the simulated water every frame.",
			"The bright, moving net of light on the floor under sunlit water, made by the real simulated surface and its ripples.");
		num("ultraCausticStrength", "Caustic strength", Cost.NONE, LOOK, 0, 2, 0.05,
			"How strongly the focused and spread sunlight brightens and darkens the floor. 1 is physically even.");
		integer("ultraCausticPhotons", "Caustic photons per block", Cost.HIGH, "Photons grow with the square of it.", 4, 96,
			"How many sun photons are traced along one block. More gives sharper, less blotchy caustics.");
		num("ultraRipples", "Ripples", Cost.NONE, LOOK, 0, 3, 0.05,
			"Strength of the small wind ripples on Ultra water. They move at real wave speeds, so short and long ripples drift apart.");
		num("ultraDispersion", "Colour dispersion", Cost.LOW, "Three refraction lookups per pixel instead of one.", 0, 8, 0.1,
			"How much the water splits light into colours at edges, like a prism. 1 is real water (subtle); higher exaggerates it.");
		num("ultraTurbidity", "Murkiness", Cost.NONE, LOOK, 0, 10, 0.1,
			"How much floating fine dirt the water holds. 0 is perfectly clear, 1 is a clean lake, higher looks like a pond.");

		category("Pressure solver");
		integer("cgIterations", "Solver iterations", Cost.HIGH, "Each iteration is a few more GPU dispatches every substep.", 1, 30,
			"Rounds of the pressure solver per substep. More keeps water incompressible (no squishing or sinking) at a higher cost.");
		integer("mgCoarseSweeps", "Coarse sweeps", Cost.MEDIUM, ONE_PASS, 1, 64,
			"Smoothing sweeps on the coarsest multigrid level. More helps big, deep pools settle without bouncing.");
		integer("solverBottomCells", "Bottom level size", Cost.MEDIUM, "Picks where the solver switches to one big single-group pass; the best value depends on the GPU.", 0, 65536,
			"Multigrid levels at or below this many cells are solved in one workgroup. 0 turns this off.");
		integer("solverSmallCells", "Small body size", Cost.MEDIUM, "Small bodies solved in one dispatch avoid dozens of tiny dispatches.", 0, 200000,
			"Bodies with at most this many active cells use the single-dispatch solver.");
		integer("extrapolationLayers", "Velocity extrapolation", Cost.LOW, "One extra pass per layer per substep.", 0, 12,
			"How many cells the water's velocity is carried out into the air, so flying drops keep moving correctly.");

		category("Whitewater and foam");
		toggle("whitewater", "Whitewater", Cost.HIGH, "Spawns and simulates up to millions of extra foam, spray and bubble particles.",
			"Foam on the surface, spray in the air and bubbles under water, spawned where water is fast, turbulent or breaking.");
		num("wwTrappedAirRate", "Trapped air rate", Cost.MEDIUM, "More rate means more whitewater particles.", 0, 200, 1,
			"How much whitewater spawns where water churns and traps air (waterfalls, impacts).");
		num("wwWaveCrestRate", "Wave crest rate", Cost.MEDIUM, "More rate means more whitewater particles.", 0, 200, 1,
			"How much whitewater spawns on sharp wave crests.");
		num("wwEnergyMin", "Energy minimum", Cost.MEDIUM, "Lower means calmer water spawns whitewater too.", 0, 20, 0.1,
			"Water slower than this spawns no whitewater at all.");
		num("wwEnergyMax", "Energy maximum", Cost.LOW, "Lower reaches full spawning sooner.", 0, 40, 0.1,
			"Water this energetic spawns whitewater at the full rate.");
		num("wwTrappedAirMin", "Trapped air minimum", Cost.LOW, "Lower spawns more.", 0, 40, 0.1,
			"How churned-up water has to be before it traps air.");
		num("wwTrappedAirMax", "Trapped air maximum", Cost.LOW, "Lower spawns more.", 0, 60, 0.1,
			"Churn at which trapped-air spawning is at full strength.");
		num("wwWaveCrestMin", "Wave crest minimum", Cost.LOW, "Lower spawns more.", 0, 10, 0.05,
			"How sharp a crest has to be before it makes foam.");
		num("wwWaveCrestMax", "Wave crest maximum", Cost.LOW, "Lower spawns more.", 0, 20, 0.05,
			"Crest sharpness at which foam spawning is at full strength.");
		num("wwFoamLifeMin", "Foam life minimum", Cost.MEDIUM, "Longer-lived foam means more particles alive at once.", 0, 20, 0.1,
			"Shortest time a foam particle lasts, in seconds.");
		num("wwFoamLifeMax", "Foam life maximum", Cost.MEDIUM, "Longer-lived foam means more particles alive at once.", 0, 30, 0.1,
			"Longest time a foam particle lasts, in seconds.");
		num("wwBubbleBuoyancy", "Bubble buoyancy", Cost.NONE, LOOK, 0, 10, 0.1,
			"How fast bubbles rise back up through the water.");
		num("wwBubbleDrag", "Bubble drag", Cost.NONE, LOOK, 0, 5, 0.05,
			"How strongly bubbles are carried along by the water around them.");
		num("wwSprayDrag", "Spray drag", Cost.NONE, LOOK, 0, 5, 0.05,
			"Air resistance on spray droplets.");
		num("wwSprayThreshold", "Spray threshold", Cost.NONE, LOOK, 0, 20, 0.5,
			"Whitewater with fewer water neighbours than this counts as spray (flying droplets).");
		num("wwBubbleThreshold", "Bubble threshold", Cost.NONE, LOOK, 0, 30, 0.5,
			"Whitewater with more water neighbours than this counts as an underwater bubble; in between is surface foam.");
		integer("wwMaxPerParticle", "Max spawn per particle", Cost.HIGH, "Caps how many whitewater particles one water particle can create per substep.", 0, 16,
			"Upper limit on whitewater spawned by a single water particle in one substep.");
		integer("wwCellLimit", "Max per cell", Cost.HIGH, "Raising it lets dense foam pile up to many more particles.", 0, 100,
			"No more whitewater spawns in a cell that already holds this many.");
		num("wwRadius", "Whitewater size", Cost.LOW, "Bigger sprites cover more pixels.", 0.001, 0.1, 0.001,
			"Size of one spray or bubble particle, in blocks.");
		num("wwMaxPixels", "Whitewater max pixels", Cost.LOW, "Bigger sprites up close cost more fill rate.", 0.5, 20, 0.1,
			"Largest a whitewater particle can appear on screen, in pixels, so close-up spray stays fine.");
		num("foamCoverage", "Foam coverage", Cost.NONE, LOOK, 0, 5, 0.05,
			"How opaque and white foam looks where it gathers.");
		num("foamSize", "Foam size", Cost.LOW, "Bigger foam splats cover more pixels.", 0.5, 10, 0.1,
			"Size multiplier for surface foam splats.");
		num("foamBubbleSize", "Foam bubble size", Cost.NONE, LOOK, 0.005, 0.5, 0.005,
			"Size of the bubble lace pattern drawn into foam, in blocks.");
		num("bubbleAlpha", "Bubble opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How visible underwater bubbles are.");
		num("sprayAlpha", "Spray opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How visible spray droplets are.");

		category("Surface mesh");
		integer("surfaceSubdivision", "Surface subdivision", Cost.EXTREME, "Mesh voxels grow with the cube of this: 2 to 3 is about 3.4x the surface work.", 1, 4,
			"How many times finer than the simulation the water surface is meshed. Higher is smoother and more detailed. Takes effect when a body's area is rebuilt (/water reload).");
		num("surfaceKernel", "Surface kernel", Cost.HIGH, "Each particle touches kernel^3 voxels when the surface is built.", 1, 6, 0.1,
			"How far (in fine voxels) each particle reaches when building the surface. Bigger is smoother and blobbier.");
		num("surfaceRadius", "Surface radius", Cost.NONE, ONE_PASS, 0.2, 3, 0.05,
			"Radius of the sphere around each particle that makes up the surface.");
		num("surfaceIso", "Surface threshold", Cost.NONE, ONE_PASS, 0.05, 1.5, 0.01,
			"Where the surface is drawn: lower makes water look fuller and thin sheets hold together, higher shrinks it.");
		num("dropletThreshold", "Droplet threshold", Cost.LOW, "More particles drawn as separate droplets.", 0, 2, 0.01,
			"Particles in places thinner than this are drawn as separate round droplets instead of being part of the mesh.");
		num("nearCull", "Near cull", Cost.NONE, LOOK, 0, 1, 0.01,
			"Surface closer to the camera than this (in blocks) is skipped, so it doesn't cut through the view.");
		toggle("surfaceGather", "Gather surface", Cost.MEDIUM, "On is much faster on most GPUs (fewer atomics); off uses the older splat path.",
			"Builds the surface field by having each voxel gather nearby particles instead of particles scattering into voxels.");
		toggle("sortParticles", "Sort particles", Cost.MEDIUM, "Costs a sort per frame but makes the gather and particle passes several times faster.",
			"Keeps particles in memory order by cell. Only used with Gather surface.");
		toggle("surfaceInteriorSkip", "Skip interior", Cost.MEDIUM, "Skips surface work deep inside water, which saves a lot on big pools.",
			"Doesn't build surface detail for the inside of deep water, where it can never be seen.");
		integer("surfaceInteriorCount", "Interior depth", Cost.LOW, "Higher skips less.", 1, 16,
			"How deep inside the water (in cells) the surface work starts being skipped.");
		toggle("wallFill", "Fill to walls", Cost.MEDIUM, "One extra pass over the surface field each time it is rebuilt.",
			"Makes the surface reach all the way to blocks it touches, like vanilla water, instead of stopping a little short of walls.");
		num("wallFillReach", "Wall fill reach", Cost.LOW, "A wider reach reads more voxels per pass.", 0, 3, 0.05,
			"How far from a wall (in cells) the surface is straightened out to meet it.");
		toggle("sheetFill", "Sheet fill", Cost.MEDIUM, "Adds a blur pass over the surface field.",
			"Smooths very thin sheets of water so they don't break into holes and noodles.");
		num("sheetSmoothing", "Sheet smoothing", Cost.NONE, ONE_PASS, 0, 6, 0.1,
			"How strongly Sheet fill smooths thin sheets.");
		num("particleRadius", "Particle radius", Cost.LOW, "Bigger droplets cover more pixels.", 0.05, 1.5, 0.01,
			"Size of one particle drawn as a droplet, in cells.");

		category("Water look");
		integer("waterStyle", "Water Style", Cost.NONE, LOOK, 1, 2,
			"1 is the older look, shaped by the settings below. 2 (the default) is clear in the shallows and fades to deep teal, with a hazy sky "
				+ "reflection that glows around the sun, fine ripples on deeper water and a sharp sun glint with a soft halo. Style 2 has "
				+ "its own fixed colours, so the absorb, scatter, ripple, roughness, sun glint and wet darkening sliders do nothing with it.");
		toggle("waterSeaLook", "Look like the sea", Cost.NONE, LOOK,
			"Placed realistic water (buckets) uses the realistic ocean's look and its settings (colour, tint, glints) instead of the settings here.");
		num("thicknessScale", "Thickness scale", Cost.NONE, LOOK, 0, 4, 0.05,
			"Multiplies how deep the water looks for colour and light absorption.");
		num("refraction", "Refraction", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much the world behind water is bent.");
		integer("reflectionSteps", "Reflection steps", Cost.MEDIUM, "Screen-space reflection samples per water pixel; 0 reflects only the sky.", 0, 96,
			"How far and how carefully reflections of the world are searched for on water, lava and the sea. Fewer steps miss more "
				+ "reflections; 0 shows only the sky in reflections.");
		num("absorbR", "Absorption red", Cost.NONE, LOOK, 0, 5, 0.01,
			"How quickly red light fades through water. Higher red absorption makes deep water bluer.");
		num("absorbG", "Absorption green", Cost.NONE, LOOK, 0, 5, 0.01,
			"How quickly green light fades through water.");
		num("absorbB", "Absorption blue", Cost.NONE, LOOK, 0, 5, 0.01,
			"How quickly blue light fades through water.");
		num("scatterR", "Scatter red", Cost.NONE, LOOK, 0, 1, 0.01,
			"Red part of the colour light picks up inside water.");
		num("scatterG", "Scatter green", Cost.NONE, LOOK, 0, 1, 0.01,
			"Green part of the colour light picks up inside water.");
		num("scatterB", "Scatter blue", Cost.NONE, LOOK, 0, 1, 0.01,
			"Blue part of the colour light picks up inside water.");
		num("scatterDensity", "Scatter density", Cost.NONE, LOOK, 0, 5, 0.01,
			"How murky water is: higher shows more of the scatter colour and less of what's behind it.");
		num("underwaterFog", "Underwater fog", Cost.NONE, LOOK, 0, 2, 0.01,
			"How thick the fog is when your head is under water.");
		toggle("underwaterMirror", "Underwater mirror", Cost.NONE, LOOK,
			"Looking up from under water, the surface past about 48 degrees acts as a mirror like real water (total internal reflection), "
				+ "showing dark deep water there. Off shows what is above the surface everywhere.");
		num("surfaceSmoothing", "Surface smoothing", Cost.LOW, "Wider smoothing reads more neighbours per pixel.", 0, 1, 0.01,
			"How much the surface normals are smoothed. Higher is glassier, lower shows more of the particle shapes.");
		num("detailStrength", "Ripple strength", Cost.NONE, LOOK, 0, 2, 0.01,
			"Strength of the small procedural ripples on the surface.");
		num("detailScale", "Ripple scale", Cost.NONE, LOOK, 0.5, 20, 0.1,
			"How tightly packed the small ripples are.");
		num("detailSpeed", "Ripple speed", Cost.NONE, LOOK, 0, 5, 0.05,
			"How fast the small ripples move.");
		num("roughness", "Roughness", Cost.NONE, LOOK, 0.01, 0.7, 0.01,
			"Lower gives sharp sun glints, higher spreads them into a soft sheen.");
		num("specular", "Sun glint", Cost.NONE, LOOK, 0, 20, 0.1,
			"Brightness of sun reflections.");
		num("wetDarkening", "Wet darkening", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much the ground under thin water looks darker, like wet stone or grass.");
		num("filmShading", "Film shading", Cost.NONE, LOOK, 0, 1, 0.01,
			"Flattens the lighting of very thin water so puddles don't get a glassy rim.");

		category("Lava");
		toggle("lavaRealisticTexture", "Realistic texture", Cost.NONE, "A few extra noise lookups per lava pixel.",
			"Gives lava a slowly drifting texture: darker cooling crust, brighter molten patches and thin glowing veins, instead of one "
				+ "even colour. Off is the plain look.");
		integer("lavaResolution", "Resolution", Cost.EXTREME, "Same as water: doubling it is roughly 8x the cost.", 1, 16,
			"Simulation cells per block for lava. Changing it rebuilds every lava body.");
		num("lavaFlipRatio", "FLIP ratio", Cost.NONE, LOOK, 0.8, 1, 0.0001,
			"How much lava keeps its own motion versus the smoothed grid velocity.");
		num("lavaMaxSpeed", "Max speed", Cost.LOW, "Faster lava needs more substeps.", 0.5, 40, 0.1,
			"Speed limit for lava in blocks per second. Low keeps it slow and heavy.");
		num("lavaFilmFriction", "Film friction", Cost.NONE, LOOK, 0, 500, 1,
			"How quickly thin lava stops spreading.");
		num("lavaFilmDepth", "Film depth", Cost.NONE, LOOK, 0, 1, 0.01,
			"How shallow lava has to be before film friction kicks in.");
		num("lavaStrandedTime", "Stranded drop lifetime", Cost.LOW, "Longer keeps more stray blobs alive.", 0, 30, 0.1,
			"Seconds a lone blob of lava survives.");
		integer("lavaStrandedNeighbors", "Stranded neighbour count", Cost.LOW, "Fewer keeps more blobs alive.", 0, 64,
			"Lava with fewer particles than this around it counts as stranded.");
		num("lavaRefraction", "Refraction", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much lava bends what's behind it.");
		num("lavaAbsorbR", "Absorption red", Cost.NONE, LOOK, 0, 20, 0.05,
			"How quickly red light fades through lava.");
		num("lavaAbsorbG", "Absorption green", Cost.NONE, LOOK, 0, 20, 0.05,
			"How quickly green light fades through lava.");
		num("lavaAbsorbB", "Absorption blue", Cost.NONE, LOOK, 0, 20, 0.05,
			"How quickly blue light fades through lava.");
		num("lavaScatterR", "Glow red", Cost.NONE, LOOK, 0, 3, 0.01,
			"Red part of lava's glow.");
		num("lavaScatterG", "Glow green", Cost.NONE, LOOK, 0, 3, 0.01,
			"Green part of lava's glow.");
		num("lavaScatterB", "Glow blue", Cost.NONE, LOOK, 0, 3, 0.01,
			"Blue part of lava's glow.");
		num("lavaScatterDensity", "Glow density", Cost.NONE, LOOK, 0, 10, 0.05,
			"How quickly lava reaches full glow as it gets deeper.");
		num("lavaUnderwaterFog", "Inside fog", Cost.NONE, LOOK, 0, 2, 0.01,
			"Fog when your head is inside lava.");
		num("lavaSurfaceSmoothing", "Surface smoothing", Cost.LOW, "Wider smoothing reads more neighbours per pixel.", 0, 1, 0.01,
			"How smooth the lava surface looks.");
		num("lavaDetailStrength", "Ripple strength", Cost.NONE, LOOK, 0, 2, 0.01,
			"Strength of small surface ripples on lava.");
		num("lavaRoughness", "Roughness", Cost.NONE, LOOK, 0.01, 0.7, 0.01,
			"How spread out sun reflections on lava are.");
		num("lavaSpecular", "Sun glint", Cost.NONE, LOOK, 0, 20, 0.1,
			"Brightness of sun reflections on lava.");
		toggle("lavaFlowSounds", "Lava sounds", Cost.LOW, "Plays a few sounds per second near moving lava.",
			"Bubbling and popping sounds from moving lava.");
		toggle("lavaIgniteFlammables", "Lava sets fires", Cost.LOW, "A random tick check on each lava block, like vanilla lava.",
			"Lets realistic lava set nearby flammable blocks on fire, like vanilla lava.");
		toggle("lavaWaterMixing", "Water + lava = stone", Cost.LOW, "Checks where lava and water touch a few times per second.",
			"Lava that touches water turns into cobblestone, and a lava spring into obsidian, like vanilla.");
		num("lavaMixLavaMin", "Mix: lava needed", Cost.NONE, "Doesn't change the cost.", 0.01, 1, 0.01,
			"How full of lava a block must be before touching water turns it to cobblestone. Lower reacts to thin lava.");
		num("lavaMixWaterMin", "Mix: water needed", Cost.NONE, "Doesn't change the cost.", 0.01, 1, 0.01,
			"How full of water a block must be to cool the lava next to it. Lower lets a few drops make stone.");

		category("Fire");
		toggle("fire", "Realistic fire", Cost.LOW, "Scans loaded chunks for lit realistic fire sources.",
			"Turns the whole fire system on or off: finding realistic fire, torches, campfires, furnaces and candles, and drawing their flames and smoke.");
		toggle("fireVanillaBlocks", "Count vanilla fire blocks", Cost.MEDIUM, "Many more sources to track and draw.",
			"Also lets vanilla fire, torches, campfires and furnaces give off realistic flames and smoke. Off by default; only the realistic blocks do.");
		toggle("fireParticles", "Draw fire", Cost.MEDIUM, "Every fire adds particles to the GPU simulation.",
			"Draws flames, smoke and sparks. Turn it off to keep fire blocks working but invisible.");
		toggle("fireCoverEntities", "Flames on burning players and mobs", Cost.LOW, "Each burning player or mob near you adds a puff of flame particles.",
			"Anything that is on fire is covered in realistic flames instead of the vanilla fire texture, in first person too. "
				+ "Burning still hurts exactly as before. Needs Draw fire.");
		num("fireCoverAmount", "Flames on burning things: amount", Cost.LOW, "More flame particles per burning player or mob.", 0.05, 10, 0.05,
			"How much fire covers a burning player or mob. 1 is a light covering; raise it for a bigger blaze.");
		toggle("fireFlameHitbox", "Flames burn what touches them", Cost.LOW, "Checks players and mobs against the flames a few times a second.",
			"Walking into the flames themselves (not just the fire block) sets you on fire and hurts. In singleplayer, or as an operator, "
				+ "it also burns mobs.");
		toggle("fireFlameIgnites", "Flames set blocks alight", Cost.LOW, "Checks the blocks flames reach a few times a second.",
			"Flames that keep licking a flammable block set it on fire after a while, including flames from torches, campfires and "
				+ "furnaces. Only the singleplayer owner or an operator does this.");
		integer("fireMaxSources", "Max fire sources", Cost.MEDIUM, "Each active source puffs particles every few ticks.", 1, 4096,
			"The most fires drawn at once, nearest first.");
		num("fireRange", "Fire search range", Cost.LOW, "How far out fire sources stay tracked.", 8, 256, 1,
			"Fires further than this many blocks are ignored.");
		num("fireParticleRange", "Fire draw range", Cost.MEDIUM, "Further fires add particles too.", 8, 128, 1,
			"Fires further than this many blocks from you do not draw.");
		integer("fireParticleBudget", "Fire puffs per tick", Cost.MEDIUM, "Caps how many puffs one tick can start.", 10, 2000,
			"The most flame, smoke and spark puffs the fires may start in one tick; the nearest fires go first.");
		num("fireParticleDensity", "Fire density", Cost.HIGH, "Doubling it roughly doubles the flame particles.", 0.1, 4, 0.05,
			"Multiplies how many particles flames are made of. Higher is thicker and smoother.");
		num("fireParticleStep", "Fire particle spacing", Cost.HIGH, "Halving it makes eight times as many particles per puff.", 0.02, 0.4, 0.005,
			"Spacing between the particles in each puff of flame, in blocks.");
		num("fireFlameAmount", "Flame amount", Cost.HIGH, "More flame particles.", 0.1, 4, 0.05,
			"How many particles each flame puff holds.");
		num("fireFlameSize", "Flame particle size", Cost.NONE, LOOK, 0.02, 1, 0.005,
			"Radius of each glowing flame particle, in blocks.");
		num("fireFlameLife", "Flame lifetime", Cost.LOW, "Longer keeps more particles alive.", 0.1, 5, 0.05,
			"Seconds a flame particle burns before it fades.");
		num("fireFlameRise", "Flame rise", Cost.NONE, LOOK, 0, 20, 0.1,
			"How hard flames lick upward.");
		num("fireFlameBrightness", "Flame brightness", Cost.NONE, LOOK, 0, 6, 0.05,
			"How brightly flames glow.");
		num("fireFlameOpacity", "Flame opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How strongly each flame particle shows.");
		num("fireSmokeAmount", "Smoke amount", Cost.MEDIUM, "More smoke puffs.", 0, 4, 0.05,
			"How often fires puff smoke. 0 turns smoke off.");
		num("fireSmokeSize", "Smoke particle size", Cost.NONE, LOOK, 0.02, 1, 0.005,
			"Radius of each smoke particle when it starts, in blocks; it grows as it rises.");
		num("fireSmokeLife", "Smoke lifetime", Cost.LOW, "Longer keeps more particles alive.", 0.5, 30, 0.5,
			"Seconds smoke lasts before it has thinned away.");
		num("fireSmokeRise", "Smoke rise", Cost.NONE, LOOK, 0, 10, 0.05,
			"How hard hot smoke rises.");
		num("fireSmokeOpacity", "Smoke opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How opaque each smoke particle is at its centre.");
		num("fireSmokeDark", "Smoke dark shade", Cost.NONE, LOOK, 0, 1, 0.01,
			"Brightness of the darkest smoke.");
		num("fireSmokeLight", "Smoke light shade", Cost.NONE, LOOK, 0, 1, 0.01,
			"Brightness of the lightest, oldest smoke.");
		num("fireSparks", "Ember amount", Cost.LOW, "More ember puffs.", 0, 4, 0.05,
			"How many glowing embers fires and realistic lava throw up. 0 turns embers off.");
		num("fireSparkSize", "Ember size", Cost.NONE, LOOK, 0.005, 0.2, 0.0025,
			"Radius of each glowing ember in blocks.");
		num("fireSparkLife", "Ember lifetime", Cost.LOW, "Longer keeps more embers alive.", 0.5, 20, 0.25,
			"Seconds a glowing ember drifts before it goes out.");
		num("fireSparkBrightness", "Ember brightness", Cost.NONE, LOOK, 0, 8, 0.05,
			"How brightly embers glow.");
		toggle("fireEmbers", "Lava embers", Cost.LOW, "A little extra work per lava block.",
			"Lets realistic lava throw sparks and smoke.");
		toggle("fireSteam", "Fire steam", Cost.LOW, "Checks the blocks beside every fire.",
			"Fires next to water, or standing in rain, give off steam.");
		num("fireSpreadSpeed", "Spread speed", Cost.NONE, "Changes how fast the server lets fire catch, nothing to render.", 0, 5, 0.05,
			"Multiplies how fast fire spreads to new blocks: 0 stops it spreading, 1 is normal, higher races through a forest. Only operators can change it, and it applies to everyone on the server.");
		num("fireWind", "Wind", Cost.NONE, LOOK, 0, 5, 0.05,
			"How strongly a slowly changing breeze, stronger in storms, pushes flames and smoke sideways.");

		category("Slime");
		integer("slimeResolution", "Resolution", Cost.EXTREME, "Same as water: doubling it is roughly 8x the cost.", 1, 16,
			"Simulation cells per block for slime. Changing it rebuilds every slime body.");
		num("slimeViscosity", "Thickness", Cost.LOW, "Doesn't change the cost; Thickness passes does.", 0, 10, 0.05,
			"How thick and gooey slime is (its viscosity). Higher flows slower and holds together; 0 makes it flow like water.");
		integer("slimeViscosityIterations", "Thickness passes", Cost.MEDIUM, "Each pass is one more GPU dispatch over every face, every substep.", 0, 32,
			"How many solver passes the thickness gets per substep. More makes high Thickness values actually feel that thick.");
		num("slimeAdhesion", "Stickiness", Cost.NONE, LOOK, 0, 100, 0.5,
			"How strongly slime sticks to blocks it touches. High values let it cling to walls and ceilings and only slowly drip off.");
		num("slimeEntityStick", "Sticks to mobs", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much slime touching a player or mob gets dragged along with it. 1 sticks completely.");
		num("slimeRestSpeed", "Hold speed", Cost.NONE, LOOK, 0, 3, 0.05,
			"Slime slower than this (blocks per second) starts holding its shape. This is what keeps a placed block of slime standing.");
		num("slimeRestTime", "Hold delay", Cost.NONE, LOOK, 0, 2, 0.01,
			"Seconds slime has to be slow before it holds its shape.");
		num("slimeWakeSpeed", "Wobble limit", Cost.NONE, LOOK, 0, 10, 0.05,
			"How hard slime has to be pushed (blocks per second) before it lets go and flows again.");
		num("slimeFlipRatio", "FLIP ratio", Cost.NONE, LOOK, 0.5, 1, 0.001,
			"How much slime keeps its own motion. Lower is more damped and sluggish.");
		num("slimeVolumeCorrection", "Volume correction", Cost.NONE, ONE_PASS, 0, 40, 0.5,
			"How hard squashed slime pushes back out to its normal size, so it can't be squeezed into a small ball.");
		num("slimeMaxSpeed", "Max speed", Cost.LOW, "Faster slime needs more substeps.", 0.5, 40, 0.1,
			"Speed limit for slime in blocks per second. This is a big part of why it moves so slowly.");
		num("slimeFilmFriction", "Film friction", Cost.NONE, LOOK, 0, 500, 1,
			"How quickly thin slime stops spreading on the ground.");
		num("slimeFilmDepth", "Film depth", Cost.NONE, LOOK, 0, 1, 0.01,
			"How shallow slime has to be before film friction kicks in.");
		num("slimeStrandedTime", "Stranded blob lifetime", Cost.LOW, "Longer keeps more stray blobs alive.", 0, 60, 0.5,
			"Seconds a lone blob of slime survives.");
		integer("slimeStrandedNeighbors", "Stranded neighbour count", Cost.LOW, "Fewer keeps more blobs alive.", 0, 64,
			"Slime with fewer particles than this around it counts as stranded. Low so small blobs and strings survive.");
		toggle("slimeOldTexture", "Old slime texture", Cost.NONE, LOOK,
			"Draw realistic slime the old way: the vanilla slime block texture, matte and mostly opaque. Off (default): clear green gel "
				+ "you can see into, that bends and blurs what is behind it, glows where the sun shines through, holds tiny air bubbles and "
				+ "has a wet shine. Opacity applies to the old look only.");
		num("slimeGelAbsorbR", "Gel absorption red", Cost.NONE, LOOK, 0, 10, 0.01, "How much red light a block of gel swallows. Higher is less see-through.");
		num("slimeGelAbsorbG", "Gel absorption green", Cost.NONE, LOOK, 0, 10, 0.01, "How much green light a block of gel swallows.");
		num("slimeGelAbsorbB", "Gel absorption blue", Cost.NONE, LOOK, 0, 10, 0.01, "How much blue light a block of gel swallows.");
		num("slimeGelScatterR", "Gel colour red", Cost.NONE, LOOK, 0, 2, 0.01, "Red of the colour the gel glows with inside.");
		num("slimeGelScatterG", "Gel colour green", Cost.NONE, LOOK, 0, 2, 0.01, "Green of the colour the gel glows with inside.");
		num("slimeGelScatterB", "Gel colour blue", Cost.NONE, LOOK, 0, 2, 0.01, "Blue of the colour the gel glows with inside.");
		num("slimeGelDensity", "Gel cloudiness", Cost.NONE, LOOK, 0, 10, 0.05, "How quickly the gel's own colour builds up with depth (milky vs clear).");
		num("slimeGelHaze", "Gel haze", Cost.LOW, "Blurs the scene behind with up to 9 samples per pixel.", 0, 4, 0.05,
			"How much the gel blurs what is seen through it, more through thicker gel.");
		num("slimeGelRefraction", "Gel refraction", Cost.NONE, LOOK, 0, 0.3, 0.005, "How strongly the gel bends what is behind it.");
		num("slimeGelGlow", "Gel sun glow", Cost.NONE, LOOK, 0, 3, 0.05, "How brightly sunlight shining through the gel lights it up.");
		num("slimeGelBubbles", "Gel bubbles", Cost.NONE, LOOK, 0, 3, 0.05, "Tiny air bubbles held in the gel. 0 = none.");
		num("slimeGelGloss", "Gel shine", Cost.NONE, LOOK, 0, 3, 0.05, "Strength of the sun's highlights on the wet surface.");
		num("slimeOpacity", "Opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How solid slime looks where it is thin. 1 hides everything behind it; thick slime is always fully opaque.");
		num("slimeBrightness", "Brightness", Cost.NONE, LOOK, 0, 3, 0.01,
			"Overall brightness of the slime texture.");
		num("slimeInsideOpacity", "Inside view", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much green covers the screen while your head is inside slime. 1 is completely blind.");
		num("slimeFogDistance", "Inside fog distance", Cost.NONE, LOOK, 0.05, 8, 0.05,
			"How far you can see (in blocks) while your head is inside slime.");
		num("slimeSurfaceSmoothing", "Surface smoothing", Cost.LOW, "Wider smoothing reads more neighbours per pixel.", 0, 1, 0.01,
			"How smooth and glossy the slime surface looks.");
		toggle("slimeSounds", "Slime sounds", Cost.LOW, "Plays a few sounds per second near moving slime.",
			"Squishing sounds from moving slime.");

		category("Sand");
		integer("sandResolution", "Resolution", Cost.EXTREME, "Doubling it is roughly 8x the particles and grid; sand also runs many substeps.", 1, 24,
			"Simulation cells per block for sand. Higher gives finer grains and more detailed piles. Changing it rebuilds every sand body.");
		num("sandFrictionAngle", "Friction angle", Cost.NONE, LOOK, 0, 60, 0.5,
			"How steep sand can pile before it slides, in degrees.");
		num("sandCohesion", "Cohesion", Cost.NONE, LOOK, 0, 0.5, 0.001,
			"How much sand sticks to itself, like damp sand. 0 is perfectly dry.");
		num("sandStiffness", "Stiffness", Cost.HIGH, "Stiffer sand needs more, shorter substeps to stay stable.", 1, 500, 0.5,
			"How stiff a grain packing is. Higher feels more solid but costs more substeps.");
		num("sandWallFriction", "Wall friction", Cost.NONE, LOOK, 0, 2, 0.01,
			"How much sand grips the blocks it slides along.");
		num("sandCfl", "CFL number", Cost.HIGH, "Lower means more substeps.", 0.05, 1, 0.01,
			"Stability margin for sand substeps. Lower is safer and slower.");
		integer("sandMaxStepsPerFrame", "Max substeps per frame", Cost.HIGH, "Each substep is a full sand step.", 1, 64,
			"Upper limit on sand substeps per frame. When hit, sand runs in slow motion.");
		num("sandImpactDamping", "Impact damping", Cost.NONE, LOOK, 0, 2, 0.01,
			"Soaks up energy when sand hits the ground hard, so it splats instead of bouncing.");
		num("sandImpactRate", "Impact rate", Cost.NONE, LOOK, 0, 20, 0.1,
			"How fast sand has to be squashed before it counts as an impact.");
		num("sandImpactCompression", "Impact compression", Cost.NONE, LOOK, 0, 0.9, 0.01,
			"How much an impact can pack sand down without springing back.");
		num("sandRestSpeed", "Rest speed", Cost.MEDIUM, "Higher lets sand freeze sooner, which skips its work.", 0, 1, 0.005,
			"Sand slower than this (blocks per second) starts to settle.");
		num("sandRestTime", "Rest time", Cost.MEDIUM, "Shorter freezes settled sand sooner.", 0, 2, 0.01,
			"Seconds sand has to be slow before it freezes in place.");
		num("sandWakeAccel", "Wake acceleration", Cost.LOW, "Lower wakes frozen sand more easily.", 0, 5, 0.05,
			"How hard frozen sand has to be pushed, as a fraction of gravity, before it moves again.");
		num("sandSurfaceIso", "Surface threshold", Cost.NONE, LOOK, 0.05, 1.5, 0.01,
			"Where the sand surface sits, used to decide which grains are on the outside.");
		num("sandSurfaceSmoothing", "Surface smoothing", Cost.NONE, LOOK, 0, 1, 0.01,
			"How smooth the sand's surface normals are, which shades the grains.");
		num("sandGrainSize", "Grain size", Cost.LOW, "Bigger grains cover more pixels.", 0.002, 0.05, 0.001,
			"Radius of one drawn sand grain, in blocks.");
		integer("sandGrainsPerParticle", "Grains per particle", Cost.HIGH, "Every surface particle draws this many grains: the main sand drawing cost.", 1, 128,
			"How many grains are drawn for each sand particle near the surface. More looks denser.");
		num("sandGrainSpread", "Grain spread", Cost.NONE, LOOK, 0, 2, 0.01,
			"How far grains scatter around their particle.");
		num("sandGrainMinPixels", "Grain minimum pixels", Cost.LOW, "Bigger far grains cover more pixels.", 0, 4, 0.05,
			"Smallest a grain can appear on screen, so far-away sand doesn't flicker.");
		num("sandBrightness", "Brightness", Cost.NONE, LOOK, 0, 3, 0.01,
			"Overall brightness of the sand.");
		toggle("sandSounds", "Sand sounds", Cost.LOW, "Plays a few sounds per second near moving sand.",
			"Sliding and impact sounds from moving sand.");
		toggle("grainViewCulling", "Grain view culling and detail levels", Cost.NONE, "Saves work: off is slower.",
			"Sand, gravel and snow only draw the grains you can see, and grains too far away to cover a pixel are merged into fewer, bigger ones. Turn off only to compare.");

		category("Realistic snow");
		toggle("realisticSnow", "Realistic snow", Cost.MEDIUM, "One extra pass draws the snow near you; footprints are a small GPU step.",
			"Turns vanilla snow layers and snow blocks into Realistic Snow (the host does this, a few chunks at a time), and snowfall builds up Realistic Snow. Switching it off turns snow nobody changed back into vanilla snow; snow that was changed stays realistic. Realistic Snow layers and snowballs work either way.");
		integer("snowRadius", "Radius", Cost.MEDIUM, "Snow drawn grows with the square of it; far snow is drawn coarser.", 8, 256,
			"How far around you, in blocks, snow is drawn as realistic snow. Snow beyond it looks vanilla.");
		integer("snowDetail", "Detail", Cost.HIGH, "Doubling it is 4x the footprint grid and up to 4x the nearby triangles.", 2, 16,
			"Height points per block near you. Higher gives sharper footprints and edges.");
		integer("snowTrackRadius", "Footprint radius", Cost.MEDIUM, "The footprint grid grows with the square of it.", 4, 128,
			"How far around you, in blocks, footprints and trails are kept. Tracks further away fade back to fresh snow.");
		toggle("snowTracks", "Tracks", Cost.LOW, "One small GPU pass while something moves through snow.",
			"Players, mobs, items, boats, minecarts and realistic blocks press tracks into the snow.");
		toggle("snowFootprints", "Leg tracks", Cost.NONE, LOOK,
			"Players and mobs press the snow with their legs, which swing like the model's: a leg leaves a track wherever it reaches into the snow. Off presses their whole body shape.");
		integer("snowTrackEntities", "Track makers", Cost.LOW, "Each one is tested against every nearby snow point.", 1, 96,
			"How many of the closest entities can leave tracks at the same time.");
		num("snowFluff", "Fresh snow loft", Cost.NONE, LOOK, 0, 0.5, 0.005,
			"How far fresh snow sits above where you actually stand, in blocks: how deep a footprint in fresh snow is.");
		num("snowDrift", "Drifts", Cost.NONE, LOOK, 0, 0.3, 0.005,
			"Height of the gentle waves and drifts on the snow, in blocks.");
		num("snowCompress", "Packing", Cost.NONE, LOOK, 0, 1, 0.01,
			"Share of the snow under a foot or body that is packed down instead of shoved aside. Moving fast shoves more, like a plow.");
		num("snowRepose", "Steepest loose snow", Cost.NONE, LOOK, 5, 80, 0.5,
			"Angle in degrees that shoved and thrown snow can pile up to before it slumps down. Packed snow and the snow blocks themselves hold their shape.");
		toggle("snowSaveTracks", "Save moved snow", Cost.LOW, "Reads the footprint grid back twice a second.",
			"Paths pressed down by a whole layer or more, and snow pushed or thrown into piles of a layer or more, change the Realistic Snow blocks, so they stay after reloading and other players see them. Trodden paths become packed: you walk on top at full speed. Only the host does this.");
		num("snowEdgeRounding", "Edge rounding", Cost.NONE, LOOK, 0, 1, 0.01,
			"How round the edge of a snow patch is where it ends on open ground, in blocks.");
		num("snowRefill", "Track refill", Cost.LOW, "Keeps the footprint pass running while it snows.", 0, 0.5, 0.001,
			"How fast falling snow fills tracks back in, in blocks per second.");
		num("snowBrightness", "Brightness", Cost.NONE, LOOK, 0, 3, 0.01,
			"Overall brightness of the snow.");
		num("snowSparkle", "Sparkle", Cost.NONE, LOOK, 0, 8, 0.05,
			"How strongly snow crystals facing the sun glint. 0 turns the glitter off.");
		num("snowShadowTint", "Blue shadows", Cost.NONE, LOOK, 0, 1, 0.01,
			"How blue snow looks where it is shaded.");
		num("snowPackedTint", "Packed snow look", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much darker, bluer and smoother trodden snow looks.");
		toggle("snowMelting", "Melting", Cost.LOW, "Checks the blocks around snow near you a few hundred at a time.",
			"Snow melts next to lava, fire, magma and lit furnaces, under water and realistic water, and in bright block light. Melted snow lowers the snow blocks (the host does this).");
		num("snowMeltHeat", "Melt speed near heat", Cost.NONE, LOOK, 0, 20, 0.05,
			"Layers of snow next to lava or fire that melt per second. Magma and furnaces melt a third as fast.");
		num("snowMeltLight", "Melt speed in light", Cost.NONE, LOOK, 0, 5, 0.005,
			"Layers that melt per second at the melting light level; brighter light melts faster.");
		integer("snowMeltLightLevel", "Melting light level", Cost.NONE, LOOK, 1, 16,
			"Block light at which snow starts to melt. 12 is the vanilla rule; 16 means light never melts it.");
		num("snowMeltWater", "Melt speed in water", Cost.NONE, LOOK, 0, 20, 0.05,
			"Layers of snow under or next to water that melt per second.");
		num("snowMeltWaterYield", "Meltwater", Cost.LOW, "Meltwater is realistic water and is simulated.", 0, 1, 0.01,
			"Eighths of a block of realistic water each melted layer leaves (the host makes it). Snow melted by lava or fire turns to steam instead.");
		toggle("snowDebugLog", "Debug log", Cost.NONE, LOOK,
			"Writes realistic snow events (columns found, melting, snowballs, tracks) to the game log with a [snow] tag, for bug reports.");

		category("Snowfall");
		toggle("realisticSnowfall", "Realistic snowfall", Cost.LOW, "Draws every flake on the GPU; flakes are not simulated.",
			"Replaces vanilla snowfall with single drifting flakes.");
		integer("snowfallRadius", "Flake radius", Cost.MEDIUM, "The number of flakes grows with the square of it.", 4, 256,
			"How far around you, in blocks, flakes are drawn.");
		num("snowfallDensity", "Flake density", Cost.MEDIUM, "More flakes to draw.", 0, 4, 0.01,
			"Flakes per cubic block of air in full snowfall.");
		num("snowfallSpeed", "Fall speed", Cost.NONE, LOOK, 0.1, 10, 0.05,
			"How fast flakes fall, in blocks per second.");
		num("snowfallFlakeSize", "Flake size", Cost.NONE, LOOK, 0.005, 0.2, 0.001,
			"Radius of a flake, in blocks.");
		num("snowfallOpacity", "Flake opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How solid flakes look.");
		num("snowfallWind", "Wind", Cost.NONE, LOOK, 0, 8, 0.05,
			"How fast flakes drift sideways; thunderstorms push harder.");

		category("Leaves");
		integer("leafResolution", "Resolution", Cost.MEDIUM, "Cells per block for stacking; more cells means a finer pile shape but a bigger grid.", 2, 16,
			"How finely leaf piles are stacked: each block is split into this many cells per side, and each cell holds a few leaves. Changing it rebuilds every pile.");
		integer("leavesPerBlock", "Leaves per block", Cost.MEDIUM, "Cost grows with the number of leaves: 400 is about twice the work of 200.", 8, 4000,
			"How many separate leaves one Realistic Leaves block is made of. Only affects blocks placed after the change.");
		integer("leafCellCapacity", "Leaves per cell", Cost.NONE, "Doesn't change the cost.", 1, 16,
			"How many leaves fit in one stacking cell before the rest are pushed aside. Higher makes thinner, denser piles.");
		num("leafSize", "Leaf size", Cost.LOW, "Bigger leaves cover more pixels.", 0.05, 1, 0.01,
			"Width of one leaf in blocks. 0.3125 matches Minecraft's pixel size for the 5-pixel leaf texture.");
		num("leafFallSpeed", "Fall speed", Cost.NONE, LOOK, 0.1, 10, 0.05,
			"Top speed a leaf falls through air, in blocks per second. Lower floats more.");
		num("leafSinkSpeed", "Sink speed in water", Cost.NONE, LOOK, 0.02, 5, 0.01,
			"Top speed a leaf sinks through water (realistic or vanilla), in blocks per second.");
		num("leafAirDrag", "Air glide", Cost.NONE, LOOK, 0.1, 20, 0.1,
			"How quickly air slows a leaf's sideways motion, per second. Lower lets kicked or blown leaves fly further.");
		num("leafFlutter", "Flutter", Cost.NONE, LOOK, 0, 3, 0.05,
			"How far falling leaves swing side to side.");
		num("leafTumbleRate", "Tumble rate", Cost.NONE, LOOK, 0, 20, 0.1,
			"How fast falling leaves rock and tumble.");
		num("leafGroundFriction", "Ground friction", Cost.NONE, LOOK, 0, 50, 0.5,
			"How quickly leaves stop sliding once they lie on something.");
		integer("leafRepose", "Pile steepness", Cost.NONE, "Doesn't change the cost.", 1, 8,
			"How many cells a leaf may stick out over an edge before it slides off. 1 gives low spread-out mounds, higher gives steeper heaps.");
		num("leafShuffleSpeed", "Settle speed", Cost.NONE, LOOK, 0.1, 10, 0.1,
			"How fast leaves are pushed out of overfull cells and slide down pile slopes, in blocks per second.");
		num("leafRestSpeed", "Rest speed", Cost.NONE, LOOK, 0, 1, 0.01,
			"Below this speed a supported leaf counts as still and soon falls asleep.");
		num("leafRestTime", "Rest time", Cost.NONE, LOOK, 0, 5, 0.05,
			"Seconds a leaf has to stay still before it sleeps. Sleeping piles cost almost nothing.");
		num("leafWakeSpeed", "Wake speed", Cost.NONE, LOOK, 0, 5, 0.05,
			"A sleeping leaf wakes when something pushes it faster than this.");
		num("leafKick", "Kick strength", Cost.NONE, LOOK, 0, 5, 0.05,
			"How hard players and mobs kick leaves up when walking through a pile.");
		num("leafBurnTime", "Burn time", Cost.NONE, LOOK, 0.05, 10, 0.05,
			"Seconds a leaf glows and chars in lava or fire before it is gone.");
		num("leafWindStrength", "Wind strength", Cost.NONE, LOOK, 0, 20, 0.1,
			"Wind speed during rain, in blocks per second. Thunderstorms blow twice as hard. There is no wind in clear weather.");
		num("leafWindLift", "Wind lift", Cost.LOW, "Lifted leaves stay awake, so stronger lift keeps more of the pile simulated.", 0, 5, 0.05,
			"How often gusts pick resting leaves back up during rain.");
		num("leafMaxSpeed", "Max speed", Cost.NONE, LOOK, 1, 50, 0.5,
			"Speed limit for leaves in blocks per second, so blasts don't fling them out of the world.");
		integer("leafMaxStepsPerFrame", "Max steps per frame", Cost.MEDIUM, "Each step is three small compute passes per pile.", 1, 32,
			"Upper limit on leaf substeps per frame.");
		num("leafBrightness", "Brightness", Cost.NONE, LOOK, 0.2, 3, 0.05,
			"Brightness of the leaves.");
		toggle("leafSounds", "Leaf sounds", Cost.LOW, "Plays a few sounds per second near moving leaves.",
			"Rustling sounds from leaves that are kicked up or blown around.");

		category("Realistic blocks");
		toggle("grabBodies", "Grab realistic blocks", Cost.NONE, "Nothing runs unless you hold something.",
			"Hold right-click with an empty hand on a realistic block, boat or lit realistic TNT to pick it up and carry it; let go to "
				+ "drop or throw it. Where right-click already does something (chests, doors, boarding a boat) use sneak + right-click.");
		num("grabStrength", "Grab strength", Cost.NONE, "Doesn't change the cost.", 0, 200000, 500,
			"How hard you can pull what you hold, in newtons. A plank block weighs about 300 kg, stone about 1250 kg: what's heavier "
				+ "than this can carry only drags or stays put.");
		toggle("opGrabbing", "OP Grabbing", Cost.NONE, "Doesn't change the cost.",
			"Grab anything however heavy. Only your grip ignores the weight: the blocks still weigh, fall, push and collide as usual.");
		toggle("grabCarrying", "Grab what carries you", Cost.NONE, "Doesn't change the cost.",
			"Allow grabbing the block or boat you stand on or ride. Off by default, since carrying the thing under you lets you fly.");
		text("blockGravityPerBlock", "Gravity per block", Cost.NONE, "Only read when a body's gravity is worked out.",
			"Gravity for particular blocks, overriding the slider above. Write them as a list, like "
				+ "minecraft:stone=32, minecraft:white_wool=3. A body of mixed blocks falls at the mass-weighted average, so one "
				+ "stone block in a crate of wool barely changes it. Unknown names are ignored.");
		num("blockGravity", "Gravity", Cost.NONE, "Changes one number in the rigid body solver; it costs nothing.", 0, 40, 0.1,
			"How hard realistic blocks fall, in blocks per second squared. 9.81 is real gravity, which looks floaty next to "
				+ "Minecraft's own falling blocks at about 32. Applies to every realistic block, including boats.");

		category("Water pump");
		num("waveMakerRate", "Pump rate", Cost.NONE, LOOK, 0.1, 30, 0.1,
			"How much of the water behind a fully powered water pump it moves to the front each second (4 = about four blocks of water per second). Weaker redstone signals pump less.");
		num("waveMakerSpeed", "Jet speed scale", Cost.NONE, LOOK, 0.1, 5, 0.05,
			"Multiplies how fast water leaves the front for every speed setting (slow 2, medium 4, fast 14 blocks per second).");

		category("Pistons");
		num("pistonPush", "Piston push strength", Cost.LOW, "Harder pushes throw water faster, which needs more substeps for a moment.", 0, 1, 0.05,
			"How much of a piston's real speed (10 blocks per second) is handed to the water, lava, slime, sand and leaves it shoves. "
				+ "The material is always moved out of the piston's way; this only sets how hard it is thrown. 1 is the full slap.");
		num("pistonSplashSpeed", "Piston splash limit", Cost.LOW, "Lower limits keep squeezed water from spraying far, so the simulated area stays small.", 0, 40, 0.5,
			"The fastest water may move right next to a moving piston, in blocks per second. Water squeezed between a piston and a "
				+ "wall would otherwise shoot out many times faster than the piston. 0 removes the limit.");

		category("TNT and explosions");
		toggle("tntReactions", "Explosions push fluids", Cost.LOW, "One small pass per explosion per body it reaches.",
			"Makes realistic water, lava, slime and sand get blasted away by TNT and other explosions.");
		num("tntBlastSpeed", "Blast strength", Cost.LOW, "Stronger blasts throw particles faster, which needs more substeps for a moment.", 0, 60, 0.5,
			"How fast fluid right next to a TNT-sized explosion is thrown, in blocks per second. Bigger explosions scale it up.");
		num("tntBlastReach", "Blast reach", Cost.NONE, LOOK, 0, 6, 0.05,
			"How far the push reaches, as a multiple of the explosion's radius. The push fades to nothing at this distance.");
		num("tntUpwardBias", "Upward bias", Cost.NONE, LOOK, 0, 2, 0.05,
			"Tilts the push upward so fluid sprays up into the air instead of only sideways.");
		num("tntScatter", "Scatter", Cost.NONE, LOOK, 0, 1, 0.01,
			"Randomness in the push direction, so the splash breaks up instead of moving as one shell.");

		category("Sounds");
		toggle("flowSounds", "Water sounds", Cost.LOW, "Plays a few sounds per second near moving water.",
			"Flowing and splashing sounds from moving water.");
		toggle("boilingSounds", "Boiling sounds", Cost.LOW, "A few looping sounds near hot water.",
			"The hiss of water about to boil and the bubbling of a rolling boil, loudest just before it boils like a real pot.");
		num("boilingSoundVolume", "Boiling sound volume", Cost.NONE, "Only changes volume.", 0, 2, 0.05,
			"Volume of boiling and simmering water, on top of the fluid sound volume.");
		num("flowSoundVolume", "Fluid sound volume", Cost.NONE, "Only changes volume.", 0, 3, 0.05,
			"Volume of all realistic water, lava, slime and sand sounds.");

		category("Shader packs");
		toggle("vitrailInsidePack", "Inside Vitrail packs (experimental)", Cost.LOW,
			"Shades fluids twice per pixel while on; falls back to drawing on top if Vitrail changes.",
			"With a Vitrail shader pack running, draws fluids into the pack's image before its effects, so its fog, bloom, tone mapping "
				+ "and colour grading reach them, and so do its shadows: water in a shadow, like next to a floating block, can lose its tint "
				+ "and show the ground. Fluids then can't refract what's behind them, and glass behind water is drawn over it. "
				+ "Off draws fluids over the finished pack image instead: no pack shadows or fog on them, but real refraction and reflections.");
		toggle("debugWaterLayers", "Debug: show water layers", Cost.NONE, LOOK,
			"Paints what the water passes drew in solid colours instead of shading it: green the sea's surface, blue placed realistic water, "
				+ "yellow a surface hidden behind something in the depth buffer, magenta a fluid pixel without a material. For finding why water vanishes. "
				+ "With the Ultra height map on, that water is coloured by what drew it instead: green the height map's top, blue its "
				+ "side faces, red particle blobs, yellow flying-water sheets.");
		num("packWaterOpacity", "Water surface tint with packs", Cost.NONE, LOOK, 0, 1, 0.01,
			"Inside a shader pack realistic water can't bend or reflect the pack's picture, so thin water would vanish. This much of the "
				+ "surface is always tinted while a pack runs.");
		num("packWaterVisibility", "Water visibility with packs", Cost.NONE, LOOK, 0, 3, 0.05,
			"While a shader pack runs, water glows with this much more of its own blue-green scattered colour, so it stands out "
				+ "through the pack's fog and grading. It adds light, so it doesn't darken the water. 0 looks the same as without a pack.");
		num("packWaterTint", "Water tint with packs", Cost.NONE, LOOK, 0, 3, 0.05,
			"While a shader pack runs, water filters what's behind it this much more toward blue-green. The total amount of light "
				+ "it takes stays the same, so it gets more coloured, not darker. 0 looks the same as without a pack.");
		toggle("packShadows", "Shadows with packs", Cost.MEDIUM, "Reads sand, leaves and slime back from the GPU a few times a second and marches toward the sun per grain, leaf and pixel.",
			"While a shader pack runs, sand, leaves and slime get shadows from blocks, trees and each other, and cast shadows into the pack's "
				+ "shadow map. Casting works with Vitrail packs that draw entity shadows.");
		num("packShadowStrength", "Shadow darkness", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much sunlight sand, leaves and slime lose in full shadow. 0 turns the shadows on them off but keeps the ones they cast.");
		toggle("packShadowPerLeaf", "Shadow for every leaf", Cost.MEDIUM, "Reads every leaf's position back and adds one quad per leaf to the shadow pass.",
			"Every realistic leaf casts its own leaf-shaped shadow. Off, leaf piles cast shadows shaped like sand piles instead.");
		toggle("packDrawMaterials", "Pack draws sand, slime, leaves", Cost.MEDIUM, "Reads their surfaces and every leaf back from the GPU each frame.",
			"While a Vitrail pack runs, sand, leaves and the old textured slime are drawn by the pack itself, so they get all of its lighting, "
				+ "shadows, fog, reflections and colour grading (they then trail the simulation by a few frames). The gel slime and wobbly blocks are "
				+ "always drawn with their own gel look; the pack gets them for its shadows. Off draws them all ourselves.");
		integer("packShadowDetail", "Shadow shape detail", Cost.MEDIUM, "Higher reads back and draws many more caster boxes; 8 and above is heavy on big piles.", 1, 16,
			"How many pieces per block the shadow of sand and slime (and leaves, with every-leaf shadows off) is built from. "
				+ "1 casts block-sized steps, 4 follows the pile's shape closely.");

		category("Rain");
		toggle("realisticRain", "Realistic rain", Cost.MEDIUM, "Simulates and draws every drop on the GPU.",
			"Replaces vanilla's rain sheets with falling drops that streak, splash back off the ground, push realistic water and hiss on lava. Snow stays vanilla.");
		integer("rainRadius", "Rain radius", Cost.MEDIUM, "The number of drops grows with the square of it.", 4, 512,
			"How far around you, in blocks, realistic drops fall.");
		num("rainDensity", "Rain density", Cost.MEDIUM, "More drops to move and draw.", 0, 20, 0.05,
			"Drops per square block at full rain; thunderstorms double it.");
		num("rainFallSpeed", "Drop speed", Cost.NONE, LOOK, 1, 40, 0.5,
			"How fast drops fall, in blocks per second. Real heavy rain falls at about 9.");
		num("rainStreakTime", "Streak length", Cost.NONE, LOOK, 0, 0.2, 0.005,
			"The exposure each streak shows, in seconds: longer streaks look like heavier, faster rain.");
		num("rainOpacity", "Drop opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How visible each streak is.");
		num("rainWind", "Rain wind", Cost.NONE, LOOK, 0, 10, 0.1,
			"How hard the wind slants the rain, in blocks per second; storms blow harder.");
		num("rainSplashDroplets", "Splash droplets", Cost.LOW, "More small particles per impact.", 0, 12, 0.5,
			"Droplets thrown up where a drop hits the ground.");
		num("rainKick", "Rain stirs water", Cost.LOW, "Two small passes over rained-on realistic water.", 0, 5, 0.05,
			"How hard each drop pushes realistic water it lands on, in blocks per second, so the surface really dimples. 0 turns it off.");
		num("rainLavaSteam", "Steam from rain on lava", Cost.LOW, "Steam points over rained-on lava.", 0, 1, 0.005,
			"Eighths of a block of water each drop on lava turns to steam. 0 turns it off.");
		num("rainFeed", "Rain feeds water", Cost.LOW, "Adds a few particles to realistic water now and then.", 0, 2, 0.005,
			"How many blocks of depth a minute rain adds to realistic water it falls on. 0 turns it off.");

		category("Wobbly blocks");
		toggle("wobblyBlocks", "Wobbly slime and honey blocks", Cost.MEDIUM, "Simulated and drawn on the CPU and GPU near you; calm blocks cost little.",
			"Wobbly Slime Blocks and Wobbly Honey Blocks are drawn as soft clear gel that dents under your feet, rings when you land on "
				+ "it, bulges at the sides, shakes in explosions, and (honey) pulls after you when you step off. Off: they look like the "
				+ "vanilla blocks (they still fall, hang and can be shoved).");
		num("wobblySoftness", "Softness", Cost.NONE, LOOK, 0.3, 3, 0.05,
			"How soft the gel is: higher wobbles slower and further, lower is firmer and quicker.");
		integer("wobblyRange", "Range", Cost.LOW, "More blocks meshed every frame.", 8, 512,
			"Blocks around you within which wobbly blocks are drawn as gel and react to bodies.");
		num("honeyGelAbsorbR", "Honey absorption red", Cost.NONE, LOOK, 0, 10, 0.01, "How much red light a block of honey swallows.");
		num("honeyGelAbsorbG", "Honey absorption green", Cost.NONE, LOOK, 0, 10, 0.01, "How much green light a block of honey swallows.");
		num("honeyGelAbsorbB", "Honey absorption blue", Cost.NONE, LOOK, 0, 10, 0.01, "How much blue light a block of honey swallows.");
		num("honeyGelScatterR", "Honey colour red", Cost.NONE, LOOK, 0, 2, 0.01, "Red of the colour honey glows with inside.");
		num("honeyGelScatterG", "Honey colour green", Cost.NONE, LOOK, 0, 2, 0.01, "Green of the colour honey glows with inside.");
		num("honeyGelScatterB", "Honey colour blue", Cost.NONE, LOOK, 0, 2, 0.01, "Blue of the colour honey glows with inside.");
		num("honeyGelDensity", "Honey cloudiness", Cost.NONE, LOOK, 0, 10, 0.05, "How quickly honey's own colour builds up with depth.");
		num("honeyGelHaze", "Honey haze", Cost.LOW, "Blurs the scene behind with up to 9 samples per pixel.", 0, 4, 0.05,
			"How much honey blurs what is seen through it.");

		category("Realistic ice");
		toggle("realisticIce", "Realistic ice", Cost.MEDIUM, "Every visible ice face is shaded with refraction and a short march through the ice; "
			+ "the faces are cached and only rebuilt where ice changes.",
			"Vanilla ice (and frost-walker ice) is drawn as clear, real-looking ice: it bends what is behind it, shows blue only through "
				+ "thick ice, has milky clouds, trapped air bubbles and fracture planes inside, and a frosty top. The blocks stay vanilla "
				+ "ice (same item, same slipperiness, same melting). Off: the vanilla ice texture.");
		num("realisticIceCloudiness", "Cloudiness", Cost.NONE, LOOK, 0, 1, 0.01,
			"Milky clouds inside the ice, thicker toward its core. 0 is perfectly clear ice.");
		num("realisticIceBubbles", "Air bubbles", Cost.NONE, LOOK, 0, 1, 0.01,
			"How many trapped air bubbles (short vertical streaks) there are inside the ice.");
		num("realisticIceCracks", "Cracks", Cost.NONE, LOOK, 0, 1, 0.01,
			"Strength of the thin white fracture planes inside the ice.");
		num("realisticIceRefraction", "Refraction", Cost.NONE, LOOK, 0, 2, 0.01,
			"How strongly the ice bends what is seen through it.");

		category("Glass");
		toggle("glassShatter", "Glass shatters", Cost.LOW, "Each broken glass block adds a few dozen particles for some seconds.",
			"Breaking glass, stained glass, glass panes or tinted glass throws out shards of that glass that tumble, bounce, "
				+ "glint and lie on the ground for a while. Custom blocks always shatter with their own settings.");
		toggle("glassShards3d", "3D shards", Cost.LOW, "Each shard is drawn as a small solid piece (about 18 faces instead of 1).",
			"On: shards are real little 3D pieces of glass with thickness and shaded sides that tumble through the air and land "
				+ "flat. Off: flat cut-outs like normal particles.");
		integer("glassShards", "Shards per block", Cost.LOW, "More shards are more particles.", 0, 300,
			"How many pieces one full glass block breaks into. Panes break into a third as many.");
		num("glassShardSize", "Shard size", Cost.NONE, "Only how big they look.", 0.3, 3, 0.05,
			"How big the shards of vanilla glass are. 1 is about a fingernail.");
		num("glassShardLife", "Shards stay (seconds)", Cost.LOW, "Longer keeps more shards around.", 0.5, 300, 0.5,
			"How long shards lie on the ground before they fade away.");
		toggle("glassShardsForever", "Shards never vanish", Cost.LOW, "Shards pile up; the game keeps at most about 16000 particles.",
			"Shards stay on the ground until you leave the world (or clear them with a left click if that is on).");
		toggle("glassShardsClick", "Left click removes shards", Cost.NONE, "None.",
			"Left click a shard to clear it away, one per click. While you aim at a shard the click goes to it, not the block behind.");
		num("glassShardForce", "Shatter force", Cost.NONE, "None.", 0, 4, 0.05,
			"How hard the shards fly apart. 0 drops them in place.");

		category("Realistic grass");
		toggle("realisticGrass", "Realistic grass", Cost.HIGH, "Every grass block near you is drawn as its own blades and simulated on the GPU.",
			"Short grass, tall grass and their dry versions near you become real grass that bends in the wind and gets pushed and "
				+ "trampled by players, mobs, items and realistic blocks. Further away the vanilla grass stays.");
		integer("grassStyle", "Grass style", Cost.HIGH, "0 is the heaviest (one spring per blade); 2 is about one spring per block.", 0, 2,
			"0 = blades: every blade is its own spring. 1 = clumps: a few blades bend together (cheaper). 2 = cards: the two crossed "
				+ "planes of vanilla grass, drawn as blade shapes, each bending as one piece (cheapest).");
		toggle("grassTrails", "Grass remembers trails", Cost.NONE, LOOK,
			"Trampled grass stays pressed down where things walked and stands back up slowly, leaving paths. Off: it springs back at once.");
		num("grassTrailTime", "Trail recovery time", Cost.NONE, LOOK, 1, 600, 1,
			"Seconds for fully trampled grass to stand back up when trails are on.");
		toggle("grassCartoon", "Cartoon grass", Cost.NONE, LOOK,
			"Stylised look: saturated colours from a deep base to bright tips, banded light and a soft rim, instead of natural shading.");
		toggle("grassPackDraw", "Shader pack draws grass", Cost.MEDIUM, "Every blade goes through the pack's entity shader (and its shadow pass) as real geometry.",
			"With a Vitrail shader pack running, the pack draws the realistic grass itself, so it gets the pack's lighting, shadows (cast "
				+ "and received), fog, colour grading and effects like any entity. The blades still move the same. Off: the grass is drawn "
				+ "by this mod on top of the pack's image, with its own shading and grass shadows. Cards use the vanilla grass texture here.");
		integer("grassRadius", "Grass range", Cost.HIGH, "Blocks around you; the number of grass blocks grows with its square.", 8, 512,
			"How far from you grass is realistic, in blocks (whole chunks). Beyond it the vanilla grass is drawn. Far blades thin out gradually.");
		integer("grassBlades", "Blades per block", Cost.HIGH, "Each blade is drawn and simulated every frame.", 4, 1024,
			"Blades in one grass block for the blades style (clumps use a fifth as many clumps of five blades).");
		num("grassHeight", "Grass height", Cost.NONE, LOOK, 0.3, 2.5, 0.05,
			"Scales every blade's height. 1 matches the vanilla grass sprites (short grass 0.88, tall grass 2 blocks).");
		num("grassWidth", "Blade width", Cost.LOW, "Wider blades cover more pixels.", 0.3, 3, 0.05,
			"Scales how wide each blade is.");
		num("grassWind", "Grass wind", Cost.NONE, LOOK, 0, 4, 0.05,
			"How strongly the wind moves the grass. Rain makes it stronger and thunder stronger still.");
		num("grassStiffness", "Grass stiffness", Cost.NONE, LOOK, 0.2, 4, 0.05,
			"How hard blades spring back upright. 1 sways like real grass (a few times a second, settling softly); lower is floppier, higher stiffer.");
		integer("grassPush", "How things push grass", Cost.NONE, LOOK, 0, 1,
			"0 = contact: blades are pushed out of the way where bodies actually touch them, along the way they move and to the sides. "
				+ "1 = wind push: each body pushes the grass around it with a soft field of air, smoother and wider. Both bend blades past "
				+ "their limit to leave trails when trails are on.");
		integer("grassShadows", "Grass shadows", Cost.MEDIUM, "Draws the grass a second time (half the blades) into its own shadow map.", 0, 2,
			"Blades cast sun shadows on each other and on the ground. 0 = off, 1 = only with a shader pack (vanilla has no sun "
				+ "shadows), 2 = always. Blades also receive the shader pack's own shadows (trees, buildings) whenever pack shadows are on.");
		num("grassShadowStrength", "Grass shadow strength", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much sunlight a blade's shadow takes away.");
		num("grassPullStrength", "Grass pull-out strength", Cost.NONE, LOOK, 0.05, 3, 0.05,
			"How far past where a held blade can reach your hand has to pull it (in blocks) before it comes out of the ground. "
				+ "Right-click grass with an empty hand to grab a blade, sneak + right-click to grab a bunch.");
		num("grassLieTime", "Pulled grass lies for", Cost.NONE, LOOK, 5, 3600, 5,
			"Seconds a pulled-out blade lies on the ground (drying out) before it is gone and starts growing back.");
		num("grassRegrowTime", "Grass regrow time", Cost.NONE, LOOK, 1, 3600, 1,
			"Seconds for a pulled-out blade to grow back to full height from its root.");
		num("grassGrabRadius", "Grab bunch size", Cost.NONE, LOOK, 0.05, 0.6, 0.01,
			"Radius in blocks around the grabbed blade that sneak + right-click grabs too (up to 64 blades).");
		integer("grassShadowResolution", "Grass shadow detail", Cost.MEDIUM, "Pixels per side of the grass shadow map.", 256, 8192,
			"Size of the grass shadow map; it covers the grass range around you, so a bigger range needs more for the same sharpness.");

		category("Realistic tree leaves");
		toggle("realisticTreeLeaves", "Realistic tree leaves", Cost.HIGH, "Hundreds of leaves and a few sticks drawn per leaves block near you.",
			"Leaves blocks near you are drawn as many overlapping leaves around sticks that branch back to the tree's logs, with a "
				+ "lumpy outline instead of cubes. Only the look changes. Further away the vanilla leaves stay. Client-side only.");
		integer("treeLeafRadius", "Tree leaves range", Cost.HIGH, "Blocks around you; the number of leaves blocks grows with its square.", 8, 512,
			"How far from you leaves are realistic, in blocks (whole chunks). Beyond it the vanilla leaves are drawn. Far leaves "
				+ "thin out (and get bigger) gradually.");
		integer("treeLeavesPerBlock", "Leaves per block", Cost.HIGH, "Every leaf is a quad drawn each frame.", 8, 1024,
			"Leaves in one leaves block close to you. With vanilla leaf textures an eighth of this is drawn.");
		num("treeLeafSize", "Leaf size", Cost.LOW, "Bigger leaves cover more pixels.", 0.3, 3, 0.05,
			"Scales every leaf. 1 is a realistic leaf about a fifth of a block long (vanilla textures: 5 vanilla pixels); the default is 1.25.");
		toggle("treeVanillaTextures", "Vanilla leaf textures", Cost.NONE, LOOK,
			"Leaves show pieces of the vanilla leaves texture and sticks are square rods with the log's bark, all one size and "
				+ "stopping just short of each other. Off: smooth leaves in the leaves' own colour on round, tapering sticks.");
		integer("treeStickRule", "How sticks branch", Cost.NONE, LOOK, 0, 1,
			"0 = each leaves block's stick goes to the neighbour on its shortest way to a log (straight branches toward the trunk). "
				+ "1 = to a random neighbour that is closer to a log (picked by position, so it never changes).");
		integer("treeSideSticks", "Extra sticks per block", Cost.LOW, "Each is a small tube drawn every frame.", 0, 6,
			"Smaller sticks in every leaves block that branch off and end in the leaves. Leaves far from any log only have these.");
		toggle("treePackDraw", "Shader pack draws tree leaves", Cost.MEDIUM, "Every leaf goes through the pack's entity shader (and its shadow pass).",
			"With a Vitrail shader pack running, the pack draws the realistic leaves itself, so they get the pack's lighting, "
				+ "shadows, fog and effects. Off: they are drawn by this mod on top of the pack's image.");
		num("treeLeafDetailRange", "Full leaves within", Cost.HIGH, "Blocks this close get every leaf.", 0, 512, 1,
			"Distance in blocks up to which leaves blocks get all their leaves; from there to the range they thin out.");
		num("treeLeafFarDensity", "Leaves far away", Cost.MEDIUM, "Fewer, bigger leaves far away.", 0.02, 1, 0.01,
			"Share of the leaves a block keeps at the edge of the range (they grow so the block stays as full).");
		num("treeWind", "Tree wind", Cost.LOW, "One spring per leaves block, stepped every frame.", 0, 4, 0.05,
			"How strongly the wind sways branches and flutters leaves. 0 = no wind. Rain makes it stronger and thunder stronger still.");
		num("treeRainHits", "Rain on leaves", Cost.LOW, "Drops are found by their leaves block on the GPU.", 0, 3, 0.05,
			"How hard realistic rain drops landing on leaves flick them down and bounce the branch. 0 = drops don't move leaves.");
		num("treeGrabRadius", "Grab bunch size", Cost.NONE, "Only when you grab.", 0.01, 2, 0.01,
			"Right-click leaves or a stick with an empty hand to grab it; sneaking grabs every leaf within this distance (blocks) of "
				+ "the grabbed leaf.");
		num("treeLeafPullDistance", "Pull to pluck", Cost.NONE, "Only when you grab.", 0.05, 3, 0.05,
			"How far (blocks) you have to pull a grabbed leaf from its spot, for a quarter second, before it comes off. Let go and it "
				+ "falls; the tree grows it back later.");
		num("treeFallenLeafLife", "Fallen leaf life", Cost.NONE, "One timer per fallen leaf, ticked on the CPU.", 10, 3600, 10,
			"Seconds a leaf that came off a tree lies on the ground before it disappears (one leaf at a time). It only counts while "
				+ "the pile is loaded and within the tree leaves range, and survives relogging. Plucked leaves grow back on their "
				+ "tree after this long. Leaves you place yourself never disappear.");
		toggle("treeLeafSinking", "Sink into leaves", Cost.NONE, "A different hitbox for you only.",
			"You stand in tree leaves instead of on them: you always sink in 0.2 (the top is at 0.8), and sides open to air let you in "
				+ "a little. Your own choice: other players choose for themselves.");
		num("treeShadowLeaves", "Leaves casting shadows", Cost.LOW, "The pack's shadow pass draws this share of the leaves.", 0, 1, 0.01,
			"With a shader pack drawing the leaves: the share of leaves that cast sun shadows (sticks always do). Lower lets more "
				+ "light through the canopy onto the leaves inside and the ground; 1 makes trees as dark inside as solid leaves.");

		category("Realistic kelp");
		toggle("realisticKelp", "Realistic kelp", Cost.MEDIUM, "Only kelp that moves is simulated; still kelp sleeps.",
			"Kelp near you becomes soft ropes that float up, sway, part around you and can't pass through each other. Hold right-click "
				+ "on it with an empty hand to grab and drag it. Client-side only: other players see normal kelp.");
		integer("kelpRadius", "Kelp range", Cost.MEDIUM, "More kelp to scan, keep and draw; only moving kelp costs simulation time.", 16, 256,
			"How far from you kelp becomes realistic. Further out it's vanilla kelp.");
		num("kelpSway", "Kelp sway", Cost.LOW, "Swaying kelp near you never sleeps.", 0, 5, 0.05,
			"How strongly a slow current sways kelp near you. 0 keeps it still until something touches it.");
		num("kelpBuoyancy", "Kelp buoyancy", Cost.NONE, LOOK, 0, 30, 0.5, "How hard kelp floats up in water, in blocks per second squared.");
		num("kelpWaterDrag", "Kelp water drag", Cost.NONE, LOOK, 0, 20, 0.1, "How quickly moving kelp slows down in water. Higher is lazier.");
		num("kelpStiffness", "Kelp stiffness", Cost.NONE, LOOK, 0, 1, 0.01, "How much kelp resists bending. 0 is a limp rope.");
		toggle("kelpSelfCollision", "Kelp collides with kelp", Cost.LOW, "A spatial hash over the moving kelp each substep.",
			"Whether kelp strands bump into each other and themselves, so they can be wrapped and tangled.");

		category("Realistic ocean (experimental)");
		toggle("realisticOcean", "Realistic vanilla water (experimental)", Cost.HIGH,
			"Draws all vanilla water with waves; only simulates the water right around whatever moves it.",
			"Experimental: still being worked on, expect bugs. Vanilla water (oceans, rivers, lakes) is drawn as realistic water with rolling waves, and the server keeps the wave crests as real water around you. "
				+ "Turning it off puts every block it changed in the loaded chunks around you back to vanilla water. Works from the title screen too: it applies when you join.");
		toggle("oceanPackDrawsSea", "Shader pack draws the sea", Cost.NONE, "Draws less than the mod's own sea.",
			"While a shader pack runs, the pack draws the sea's surface its own way (its colours, ripples, reflections, foam and underwater fog). "
				+ "With Vitrail the pack's water still rolls with the mod's waves and shows the wakes of boats, swimmers and pumps; with other "
				+ "shader mods the sea stays calm, so boats float on what you see, and wakes show only as splashes and foam. "
				+ "Off draws the mod's own sea inside the pack instead.");
		integer("oceanResolution", "Sea simulation resolution", Cost.EXTREME, "Cells per block in every simulated sea zone; cost grows with its cube.", 1, 12,
			"Simulation cells per block where the sea is simulated around you, boats and other things moving the water.");
		integer("oceanSimRadius", "Sea simulation reach", Cost.HIGH, "Each zone's area grows with its square.", 2, 64,
			"How far around something moving the water, in blocks, the sea is simulated. Beyond it the water just follows the calm waves.");
		integer("oceanSimDepth", "Sea simulation depth", Cost.HIGH, "Each zone's cost grows with its depth.", 1, 32,
			"How many blocks below the calm surface are simulated. Anything deeper than this doesn't move the water at all.");
		toggle("oceanSimUnderwater", "Simulate around divers", Cost.HIGH, "A deep zone follows every diving player.",
			"Whether the sea is simulated around a player who swims under the surface. Off: only a player at the surface stirs it "
				+ "(foam already made stays); TNT, explosions, pumps and boats are simulated however deep they are either way.");
		integer("oceanSimHeadroom", "Sea simulation headroom", Cost.MEDIUM, "Taller zones cost more.", 1, 16,
			"How many blocks above the calm surface a zone reaches, for waves and splashes.");
		num("oceanSettleTime", "Sea settle time", Cost.MEDIUM, "Zones live this much longer after something stops moving.", 0, 30, 0.1,
			"Seconds the sea keeps being simulated after whatever moved it has gone or stopped, so wakes and splashes can settle.");
		num("oceanSnapDeviation", "Sea snap threshold", Cost.LOW, "Lower keeps zones alive longer.", 0, 4, 0.01,
			"How close a settling zone's water has to move to the calm waves (average difference, blocks per second) before it snaps back to them.");
		num("oceanWaveHeight", "Wave height", Cost.NONE, LOOK, 0, 4, 0.05,
			"How big the sea's waves are; 1 is a gentle swell, rain makes them bigger and thunderstorms bigger still. Rivers and lakes only ripple.");
		integer("oceanServerRadius", "Wave water reach", Cost.MEDIUM, "Block updates on the server and their packets grow with its square.", 0, 160,
			"How far around you, in blocks, the server keeps wave crests and troughs as real water you can swim in. 0 keeps the sea's blocks vanilla.");
		num("oceanEdgeBand", "Zone edge band", Cost.NONE, LOOK, 0.5, 16, 0.25,
			"How wide the band along a zone's sides is, in blocks, where its water is pulled back to the calm sea so it meets the drawn waves.");
		num("oceanEdgePull", "Zone edge pull", Cost.NONE, LOOK, 0, 40, 0.5,
			"How hard water in the edge band is pulled toward the calm sea's motion, per second.");
		num("oceanEdgeRefill", "Zone edge refill", Cost.LOW, "One pass over the zone per substep.", 0, 40, 0.5,
			"How fast missing water in the edge band is topped up from the open sea, per second.");
		num("oceanEdgeDrain", "Zone edge drain", Cost.NONE, LOOK, 0, 40, 0.5,
			"How fast extra water piled above the calm surface in the edge band runs off, per second.");
		num("oceanCalming", "Sea calming", Cost.NONE, LOOK, 0, 5, 0.05,
			"How fast wakes and splashes in the simulated sea die down by themselves, per second, so the area can snap back to the calm waves.");
		num("oceanSurfaceOpacity", "Sea surface tint", Cost.NONE, LOOK, 0, 1, 0.01,
			"How much the sea's surface is tinted blue however shallow it is, like vanilla water's texture. Keeps shallow water visible, also "
				+ "under shader packs, which can't refract it.");
		num("oceanThicknessScale", "Sea depth tint", Cost.NONE, LOOK, 0, 5, 0.05,
			"How much the sea's depth counts toward its colour. Only the sea: realistic water placed from buckets has its own.");
		num("oceanRefraction", "Sea refraction", Cost.NONE, LOOK, 0, 1, 0.01, "How much the sea bends what's under it.");
		num("oceanAbsorbR", "Sea absorption red", Cost.NONE, LOOK, 0, 2, 0.005, "How fast red light fades with depth in the sea, per block.");
		num("oceanAbsorbG", "Sea absorption green", Cost.NONE, LOOK, 0, 2, 0.005, "How fast green light fades with depth in the sea, per block.");
		num("oceanAbsorbB", "Sea absorption blue", Cost.NONE, LOOK, 0, 2, 0.005, "How fast blue light fades with depth in the sea, per block.");
		num("oceanScatterR", "Sea colour red", Cost.NONE, LOOK, 0, 1, 0.005, "Red of the light the sea's water itself gives back.");
		num("oceanScatterG", "Sea colour green", Cost.NONE, LOOK, 0, 1, 0.005, "Green of the light the sea's water itself gives back.");
		num("oceanScatterB", "Sea colour blue", Cost.NONE, LOOK, 0, 1, 0.005, "Blue of the light the sea's water itself gives back.");
		num("oceanScatterDensity", "Sea colour strength", Cost.NONE, LOOK, 0, 2, 0.005,
			"How quickly deep sea turns into its own colour instead of showing the floor. Lower is clearer.");
		num("oceanUnderwaterFog", "Sea underwater fog", Cost.NONE, LOOK, 0, 2, 0.005, "How thick the sea looks while you're under it.");
		num("oceanDetailStrength", "Sea ripples", Cost.NONE, LOOK, 0, 2, 0.01, "Strength of the fine ripples drawn on the sea.");
		num("oceanRoughness", "Sea roughness", Cost.NONE, LOOK, 0.01, 0.7, 0.005, "How blurry the sun's glints on the sea are.");
		num("oceanSpecular", "Sea glint", Cost.NONE, LOOK, 0, 30, 0.1, "How bright the sun's glints on the sea are.");
		num("oceanFlipRatio", "Sea splashiness", Cost.NONE, "Only changes a blend in the simulation.", 0.5, 1, 0.001,
			"How lively the simulated sea around things moving it is. Lower is calmer and smoother.");
		toggle("oceanWhitewater", "Sea foam and spray", Cost.MEDIUM, "Foam, bubble and spray particles in simulated sea zones.",
			"Whether boats, swimming and splashes in the sea make foam, bubbles and spray.");
		num("oceanWhitecaps", "Whitecaps", Cost.NONE, LOOK, 0, 3, 0.05,
			"How much white foam big waves carry on their crests and leave in streaks behind them. Also drawn over a shader pack's "
				+ "water. 0 turns it off.");
		num("oceanWhitecapStart", "Whitecap wave height", Cost.NONE, LOOK, 0.05, 5, 0.05,
			"How high (in blocks) a wave must reach before it starts to foam; at 2.5 times this the crests are covered. Rain and "
				+ "thunder make waves higher.");
		integer("oceanWhitecapRadius", "Whitecap range (shader packs)", Cost.LOW, "Whitecaps are built on the CPU each frame under a pack.", 8, 512,
			"How far from you whitecaps are drawn on a shader pack's water. Without a pack they cover the whole sea.");
		num("packFoamSize", "Foam fleck size (shader packs)", Cost.LOW, "One quad per foam particle under a pack.", 0.02, 1, 0.01,
			"Size in blocks of each piece of foam, spray or bubble drawn through a shader pack.");

		category("Water temperature");
		toggle("waterTemperature", "Water temperature", Cost.LOW, "A few more reads per particle each substep; heated water stays awake instead of sleeping.",
			"Water has a temperature: magma, lava, fire, campfires and lit furnaces heat it, ice and snow cool it, hot and cold water mix, and at 100 degrees it boils away into steam.");
		num("waterHeatTimeScale", "Heat time scale", Cost.LOW, "Hot water keeps simulating while it is above the steam wisp temperature.", 0, 1000, 1,
			"Cooling to the air, ice and snow, and heat mixing through the water are real physics in real seconds (a block is a cubic "
				+ "metre: hot water takes hours to cool). This speeds those up by that much; 1 is real time. Heaters have their own times below.");
		num("waterMixing", "Heat mixing", Cost.NONE, LOOK, 0, 0.05, 0.0001,
			"How fast heat spreads through water by stirring too small to simulate, in square metres per second. Warm water rising "
				+ "and cold sinking is simulated on top of it. About 0.0005 for still water; 0.00000014 is pure conduction.");
		num("airHeatTransfer", "Heat loss to the air", Cost.NONE, LOOK, 0, 200, 1,
			"Heat transfer coefficient between the water's open surface and the air, in W/m²K (about 10-25 outdoors). Evaporation "
				+ "is added on top and grows steeply when the water is hot. Water never cools below the biome's own temperature.");
		num("iceHeatTransfer", "Ice and snow contact", Cost.NONE, LOOK, 0, 2000, 10,
			"Heat transfer coefficient between water and ice or snow next to it (at 0 degrees), in W/m²K.");
		num("magmaWaterTemperature", "Magma warms water to", Cost.NONE, LOOK, 0, 120, 1,
			"Degrees a magma block quickly brings the water touching it or standing over it to. Below 100 it never boils it.");
		num("magmaHeatReach", "Magma heat reach", Cost.NONE, LOOK, 0, 8, 0.5,
			"How many blocks of water above a magma block it warms, less with every block up. Heat doesn't pass solid blocks.");
		num("magmaHeatTime", "Magma heating time", Cost.NONE, LOOK, 0.1, 120, 0.1,
			"Seconds for water over magma to get most of the way to its temperature.");
		num("lavaBoilTime", "Lava boiling time", Cost.NONE, LOOK, 0.01, 10, 0.01,
			"Water touching lava boils away into steam in about this many seconds (and the lava turns to cobblestone or obsidian).");
		num("fireWaterTemperature", "Fire heats water to", Cost.NONE, LOOK, 0, 150, 1,
			"Degrees fire and lit campfires heat the water touching them toward. It needs to be well above 100 for that water to boil, "
				+ "as the water around keeps cooling it.");
		num("fireHeatTime", "Fire heating time", Cost.NONE, LOOK, 1, 600, 1,
			"Seconds for water touching fire to get most of the way to its temperature: with 120 degrees, 12 brings it to a boil in about half a minute, like a pot over a fire.");
		num("furnaceWaterTemperature", "Furnace heats water to", Cost.NONE, LOOK, 0, 150, 1,
			"Degrees a lit furnace, smoker or blast furnace heats the water touching it toward.");
		num("furnaceHeatTime", "Furnace heating time", Cost.NONE, LOOK, 1, 1200, 1,
			"Seconds for water touching a lit furnace to get most of the way to its temperature.");
		num("hotPlateWaterTemperature", "Hot plate heats water to", Cost.NONE, LOOK, 0, 250, 1,
			"Degrees a powered hot plate heats the water touching it toward. Above 100 it boils, and the higher it is the faster.");
		num("hotPlateHeatTime", "Hot plate heating time", Cost.NONE, LOOK, 1, 600, 1,
			"Seconds for water touching a powered hot plate to get most of the way to its temperature.");
		num("hotPlateHeatReach", "Hot plate heat reach", Cost.NONE, LOOK, 0, 8, 0.5,
			"How many blocks up a powered hot plate heats the water above it, fading with height, like magma. Longer reach heats a deeper pool, so the whole body can roll at the boil.");
		toggle("hotBlocks", "Blocks glow when hot", Cost.LOW, "Looks for heat sources in the chunk sections around you, two sections per tick.",
			"Iron blocks, stone, cobblestone, deepslate and cobbled deepslate next to lava, fire, a powered hot plate, magma, a lit campfire "
				+ "or a lit furnace slowly heat up and start to glow red, then orange. Iron passes the heat on through three blocks, stone "
				+ "through two. A block that is glowing also heats the water touching it and melts snow. They cool down again when the "
				+ "heat is gone.");
		toggle("hotBlockDamage", "Hot blocks hurt", Cost.LOW, "Checks the blocks you and nearby mobs touch a few times a second.",
			"Touching a glowing block hurts, more the hotter it is. At full heat it does the same damage as lava and sets you on fire. "
				+ "In singleplayer, or as an operator, mobs are hurt too. A small amount of water landing on a very hot block also "
				+ "flashes into steam.");
		num("hotBlockMetalTime", "Iron heating time", Cost.NONE, LOOK, 1, 600, 1,
			"Seconds for an iron block touching lava to reach full heat.");
		num("hotBlockStoneTime", "Stone heating time", Cost.NONE, LOOK, 1, 600, 1,
			"Seconds for stone touching lava to reach full heat.");
		num("hotBlockGlowStart", "Glow starts at", Cost.NONE, LOOK, 0, 0.95, 0.01,
			"How hot a block has to be (0 cold, 1 fully heated) before it starts to turn red.");
		num("hotBlockGlow", "Glow strength", Cost.NONE, LOOK, 0, 1, 0.01,
			"How strongly the red glow covers the block.");
		num("boilChurn", "Boiling churn", Cost.NONE, LOOK, 0, 40, 0.5,
			"How hard boiling stirs the water at the hot spot, in blocks per second squared.");
		num("boilSteam", "Boiling steam", Cost.MEDIUM, "More steam means more steam points.", 0, 5, 0.05,
			"How much steam boiling water and hot water give off. 1 turns each boiled-away bit of water into its own volume of steam.");
		num("steamWispTemperature", "Steam wisp temperature", Cost.LOW, "Water above it keeps simulating so it can steam.", 30, 100, 1,
			"Water hotter than this lets off thin wisps of steam from its surface before it boils.");
		num("boilBubbleSize", "Boiling bubble size", Cost.NONE, LOOK, 0, 0.5, 0.01,
			"Diameter of the biggest vapour bubbles in boiling water, in blocks. Needs whitewater on.");
		num("boilBubbleRise", "Boiling bubble rise", Cost.NONE, LOOK, 0.1, 5, 0.05,
			"How fast vapour bubbles rise through the water, in blocks per second.");
		num("boilBubbleRate", "Boiling bubble streams", Cost.LOW, "Each bubble is one whitewater particle.", 0, 40, 0.5,
			"Bubbles a second rising from one nucleation spot at a full boil. Bubbles come from a few fixed spots on the hot surface, like in a real pot.");
		num("boilClingTemperature", "Clinging bubbles from", Cost.NONE, LOOK, 30, 99, 1,
			"Above this temperature, tiny bubbles start forming and clinging to the heated bottom and sides before the water boils.");
		num("boilingDamage", "Scalding damage", Cost.NONE, "Only checked by the server for blocks hot enough to scald.", 0, 4, 0.05,
			"Hot water hurts players and mobs whose feet are in it: 1 health point at an average of 60 degrees, rising to 4 at 100 "
				+ "(2 points are one heart), times this. Hits come as often as vanilla allows, like a magma block. Fire Resistance protects "
				+ "completely. 0 turns it off.");

		category("Freezing (preview)");
		toggle("waterFreezing", "Freezing", Cost.NONE, "Uses the water temperature data; needs Water temperature on.",
			"Water below 0 degrees turns into slush (ice crystals in water) and then solid ice that holds still, and melts back the same way. "
				+ "Solid ice is a real block you can stand on. For now only /water freeze sets it, so the looks can be checked.");
		num("slushDrag", "Slush stiffness", Cost.NONE, LOOK, 0, 40, 0.5,
			"How strongly slush drags on whatever holds it up, per second at full ice, so it heaps and slumps instead of running.");
		num("iceCloudiness", "Ice cloudiness", Cost.NONE, LOOK, 0, 1, 0.01,
			"Milky clouds inside the ice, thicker toward its core. 0 is perfectly clear ice.");
		num("iceBubbles", "Ice air bubbles", Cost.NONE, LOOK, 0, 1, 0.01,
			"How many trapped air bubbles (short vertical streaks) there are inside the ice.");
		num("iceCracks", "Ice cracks", Cost.NONE, LOOK, 0, 1, 0.01,
			"Strength of the thin white fracture planes inside the ice.");
		num("slushGrainSize", "Slush grain size", Cost.NONE, LOOK, 0.2, 4, 0.05,
			"Size of the lumps and crystals on slush's own surface look; 1 is about a seventh of a block for the lumps.");
		toggle("slushCrystals", "Slush ice crystals", Cost.MEDIUM, "One small quad per slush particle near the surface, plus a pass over the water's particles.",
			"Slush shows as small ice crystals floating in the water and moving with it, seen through the water's surface.");
		num("slushCrystalSize", "Slush crystal size", Cost.MEDIUM, "Bigger crystals cover more pixels; tiny far ones are skipped.", 0, 0.2, 0.005,
			"Radius of the biggest ice crystals in slush, in blocks (0.03 is about 3 cm). Crystals in watery slush are about half that.");
		num("slushCrystalOpacity", "Slush crystal opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How solid the ice crystals in slush look. Their middles are clearer than this and their rims frostier; 1 is opaque.");
		num("slushSurface", "Slush surface look", Cost.LOW, "Off (0) skips the slush surface shading.", 0, 1, 0.01,
			"How much the top of slush is shaded as a lumpy white mush instead of plain water. 0 keeps the water's own surface and "
				+ "shows the slush only through its crystals.");

		category("Steam");
		num("steamParticleSize", "Steam particle size", Cost.HIGH, "Halving it makes eight times as many points for the same steam.", 0.005, 1, 0.005,
			"Size of each soft point steam is made of, in blocks. Smaller is finer and smoother, with many more points.");
		integer("steamResolution", "Steam collision cells", Cost.LOW, "Only the grid steam bumps into blocks with.", 1, 16,
			"Cells per block for how exactly steam follows block shapes.");
		num("steamExpansion", "Steam expansion", Cost.MEDIUM, "More volume means more points.", 0.5, 30, 0.5,
			"How many times its volume water puffs up to when it turns to steam.");
		num("steamLifetime", "Steam lifetime", Cost.LOW, "Longer keeps more points alive at once.", 0.5, 60, 0.5,
			"Seconds a puff of steam lasts before it has thinned away.");
		num("steamBuoyancy", "Steam rise", Cost.NONE, LOOK, 0, 10, 0.05,
			"How hard hot steam rises, in blocks per second squared; it weakens as the steam cools.");
		num("steamDrag", "Steam drag", Cost.NONE, LOOK, 0, 10, 0.05,
			"How quickly steam loses speed in the air.");
		num("steamSwirl", "Steam swirl", Cost.NONE, LOOK, 0, 5, 0.05,
			"How much steam curls and drifts around.");
		num("steamBurst", "Steam burst", Cost.NONE, LOOK, 0, 10, 0.05,
			"How fast fresh steam bursts outward, in blocks per second.");
		num("steamEntityPush", "Steam push", Cost.NONE, LOOK, 0, 5, 0.05,
			"How strongly players and mobs shove steam aside as they walk through it.");
		num("steamOpacity", "Steam opacity", Cost.NONE, LOOK, 0, 1, 0.01,
			"How opaque each point is at its centre. Dense steam you can't see through comes from many points overlapping.");
		num("steamDarkShade", "Steam dark shade", Cost.NONE, LOOK, 0, 1, 0.01,
			"Brightness of the darkest points; each point is somewhere between this and the light shade.");
		num("steamLightShade", "Steam light shade", Cost.NONE, LOOK, 0, 1, 0.01,
			"Brightness of the lightest points.");

		category("Video export (ffmpeg)");
		text("ffmpeg", "ffmpeg path", Cost.NONE, "Only used while /water render saves a video.",
			"Full path to ffmpeg.exe (or the folder it is in) for /water render. Leave empty to look in the usual places. "
				+ "Everything else about rendering is in /water render.");

		category("Clip recording");
		integer("renderMaxStepsPerFrame", "Max substeps per clip frame", Cost.HIGH, "Only while /water render records; higher makes recording slower but more accurate.", 1, 256,
			"Upper limit on substeps per frame while recording a clip with /water render.");
		toggle("renderFreezeWorld", "Freeze world while recording", Cost.NONE, "Only while recording.",
			"Stops the world ticking while a clip records, so mobs and time don't run ahead of the slowed-down simulation.");
		toggle("renderSteadyPreview", "Steady preview", Cost.NONE, "Only while recording.",
			"Paces the on-screen preview while recording so it plays as smooth slow motion instead of stuttering.");
		num("renderCameraSmoothing", "Camera smoothing", Cost.NONE, "Only while recording.", 0, 1, 0.01,
			"Seconds of smoothing on mouse look while recording, so pans in the clip come out even.");

		category("Replay render");
		toggle("replay30Fps", "30 fps video", Cost.NONE, "Only for replay renders; halves the frames to render.",
			"Makes the replay video 30 frames per second instead of the frame rate below: half as many frames, so it renders "
				+ "about twice as fast. Motion blur still smooths it.");
		toggle("replayFastMemory", "Fast mode (VRAM only)", Cost.NONE, "Only for replay renders.",
			"Off: when the water outgrows the graphics card's memory, the rest goes to system RAM and the replay keeps going, "
				+ "but much slower. On: everything the simulation works through every step stays in the graphics card's memory, so "
				+ "it stays fast; only buffers it barely touches (surface vertex numbers, slush crystals) go to system RAM to make room. "
				+ "If the water still gets too big, the replay waits and then stops (the video up to there is saved).");
		integer("replayFps", "Replay frames per second", Cost.NONE, "Only for replay renders.", 1, 240,
			"Frame rate of the video a replay makes.");
		integer("replaySamples", "Motion blur samples", Cost.EXTREME, "Only while a replay renders; each sample is a full extra frame.", 1, 64,
			"Each video frame is the average of this many in-between frames, like a camera shutter: smooth motion blur on fast "
				+ "water and softer edges. 1 turns it off.");
		num("replayResolutionScale", "Replay water detail", Cost.EXTREME, "Only while a replay renders.", 1, 6, 0.25,
			"How much finer the Ultra water simulation is during the replay than while you play (2 = twice as fine in every "
				+ "direction, 8x the cells).");
		integer("replayParticlesPerSide", "Replay particles per cell side", Cost.EXTREME, "Only while a replay renders.", 2, 4,
			"Particles per cell side for Ultra water during the replay (4 = 64 per cell): finer splashes and thinner sheets.");
		integer("replaySolverIterations", "Replay solver iterations", Cost.HIGH, "Only while a replay renders.", 1, 400,
			"Pressure solver iterations for Ultra water during the replay: higher keeps the volume exact in big splashes.");
		toggle("replayRayTrace", "Replay ray tracing", Cost.EXTREME, "Only while a replay renders.",
			"Draws the replay with the ray-traced Ultra look (light bends through the real 3D water).");
		integer("replayTraceSteps", "Replay ray steps", Cost.EXTREME, "Only while a replay renders.", 16, 2000,
			"Steps per ray for the ray-traced look during the replay.");
		num("replayPreroll", "Replay pre-roll", Cost.NONE, "Only while a replay renders.", 0, 30, 0.5,
			"Seconds the water runs before the first frame is taken, so falls and streams are already flowing when the "
				+ "video starts.");
		toggle("replaySparseGrid", "Sparse water grid in replays", Cost.NONE, "Only while a replay renders; needs a GPU with sparse buffers.",
			"Gives the replay's water grid memory only near the water instead of for its whole box, so water spread thin over a "
				+ "wide floor needs far less memory at the same quality. Turn off if a replay looks wrong.");

		category("Render keys");
		text("renderKeyStartFinish", "Start / finish key", Cost.NONE, "",
			"Key that starts a replay recording, and finishes and renders it when pressed again. Set it in /water render.");
		text("renderKeyStop", "Stop / clear key", Cost.NONE, "",
			"Key that throws the recording away, or stops a running render (the video so far is kept). Set it in /water render.");

		category("On screen in renders");
		toggle("renderProgressOnScreen", "Progress on screen", Cost.NONE, "Only while /water render works.",
			"Shows frames done, render speed (frames per second, minute or hour) and time left in the corner of the window. "
				+ "It is drawn after the frame is saved, so it is never in the video.");
		toggle("renderShowChat", "Chat", Cost.NONE, "Only while /water render captures.",
			"Shows the chat in rendered clips and replays (off keeps progress messages out of the video).");
		toggle("renderShowHand", "Hand", Cost.NONE, "Only while /water render captures.",
			"Shows your hand and the item you hold in rendered clips and replays.");
		toggle("renderShowHotbar", "Hotbar", Cost.NONE, "Only while /water render captures.",
			"Shows the hotbar, health, hunger, armour, air and experience bars in rendered clips and replays.");
		toggle("renderShowCrosshair", "Crosshair", Cost.NONE, "Only while /water render captures.",
			"Shows the crosshair in rendered clips and replays.");
		toggle("renderShowEffects", "Effect icons", Cost.NONE, "Only while /water render captures.",
			"Shows the potion effect icons in rendered clips and replays.");
		toggle("renderShowBossBars", "Boss bars", Cost.NONE, "Only while /water render captures.",
			"Shows boss bars in rendered clips and replays.");
		toggle("renderShowScoreboard", "Scoreboard", Cost.NONE, "Only while /water render captures.",
			"Shows the scoreboard sidebar in rendered clips and replays.");
		toggle("renderShowMessages", "Titles and messages", Cost.NONE, "Only while /water render captures.",
			"Shows titles, the action bar, subtitles and the player list in rendered clips and replays.");

		category("Other");
		for (String name : WaterSettings.fields().keySet()) {
			if (!BY_NAME.containsKey(name)) {
				RealisticWater.LOGGER.warn("Setting {} has no description in the settings menu", name);
				add(new Info(name, category, name, Kind.TEXT, Cost.NONE, "", "No description yet.", 0, 0, 0));
			}
		}
		if (BY_CATEGORY.get("Other").isEmpty()) {
			BY_CATEGORY.remove("Other");
		}
	}
}
