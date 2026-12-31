package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What you plant that Banked Experience doesn't list: all but trees. Xp, levels, seeds per patch and the chance of
 * another pick are from the OSRS Wiki ("Seeds", and "Average harvest yield" on each seed's page).
 */
final class FarmingSeeds
{
	/** One kind of patch crop. */
	static final class Crop
	{
		final String patch;
		final int seedId;
		final int perPatch;
		final int level;
		final double once; // xp a patch gives however much you pick: planting, checking its health, clearing
		final double pick; // xp for each one picked, 0 if they're all in "once"
		private final int lives;
		private final int low; // chance of a pick that costs no life, out of 256, at level 1 and 99
		private final int high;
		private final boolean compost; // lives are with ultracompost

		private Crop(String patch, int seedId, int perPatch, int level, double once, double pick, int lives, int low, int high, boolean compost)
		{
			this.patch = patch;
			this.seedId = seedId;
			this.perPatch = perPatch;
			this.level = level;
			this.once = once;
			this.pick = pick;
			this.lives = lives;
			this.low = low;
			this.high = high;
			this.compost = compost;
		}

		/** How many you pick on average. Gear: % on top of the chance to save a life. */
		double picked(int farming, int gear)
		{
			if (low == high)
			{
				return lives;
			}
			int at = Math.max(level, Math.min(99, farming));
			double save = (Math.floor(Math.floorDiv(low * (100 + gear), 100) * (99 - at) / 98.0
				+ Math.floorDiv(high * (100 + gear), 100) * (at - 1) / 98.0 + 0.5) + 1) / 256;
			return lives / (1 - Math.max(0, save));
		}

		/** Xp of a whole patch. */
		double xp(int farming, int gear)
		{
			return once + (pick > 0 ? pick * picked(farming, gear) : 0);
		}

		/** What the xp counts on, for hovering. */
		String tip(int farming, int gear)
		{
			String seeds = "</br>" + patch + (perPatch > 1 ? ", " + perPatch + " seeds each" : "");
			if (pick == 0)
			{
				return seeds;
			}
			return seeds + (low == high ? String.format("</br>Counts %d picked per patch%s", lives, seedId == MUSHROOM ? "" : ", the least you get")
				: String.format("</br>Counts %.1f picked per patch, the average at your level%s", picked(farming, gear),
					compost ? "</br>with ultracompost (half as many without compost)" : ""));
		}
	}

	/** Kinds of patches, in the Farming tab's order. */
	static final List<String> GROUPS = Arrays.asList("Herbs", "Allotments", "Hops", "Flowers", "Bushes", "Fruit trees", "Trees", "Hardwood trees", "Special patches");
	private static final List<String> PATCHES = Arrays.asList("Herb patch", "Allotment", "Hops patch", "Flower patch", "Bush patch");
	private static final List<String> FRUIT = Arrays.asList("APPLE", "BANANA", "ORANGE", "CURRY", "PINEAPPLE", "PAPAYA", "PALM", "DRAGONFRUIT");
	private static final List<String> TREES = Arrays.asList("ACORN", "OAK", "WILLOW", "MAPLE", "YEW", "MAGIC");
	private static final List<String> HARDWOOD = Arrays.asList("TEAK", "MAHOGANY", "CAMPHOR", "IRONWOOD", "ROSEWOOD");

	/** Which of those a seed or sapling is for. */
	static int group(BankedXpData.Item item)
	{
		Crop crop = crop(item.name);
		if (crop != null)
		{
			int i = PATCHES.indexOf(crop.patch);
			return i >= 0 ? i : GROUPS.size() - 1;
		}
		String kind = item.name.split("_")[0]; // APPLE_TREE_SEED, ACORN
		return FRUIT.contains(kind) ? 5 : TREES.contains(kind) ? 6 : HARDWOOD.contains(kind) ? 7 : 8;
	}

	private static final int MUSHROOM = 5282; // always 6
	private static final List<BankedXpData.Item> ITEMS = new ArrayList<>();
	private static final java.util.Map<String, Crop> CROPS = new java.util.HashMap<>();

	static List<BankedXpData.Item> items()
	{
		return Collections.unmodifiableList(ITEMS);
	}

	/** The crop a method key ("SEED_5291") stands for, or null. */
	static Crop crop(String key)
	{
		return CROPS.get(key);
	}

	private static void add(String name, String patch, int seedId, int perPatch, int level, double once, double pick, int lives, int low, int high, boolean compost)
	{
		String key = "SEED_" + seedId;
		BankedXpData.Item item = new BankedXpData.Item(key, seedId, "Farming");
		item.activities.add(new BankedXpData.Activity(key, name, level, 0, new int[0][], 0, 0));
		ITEMS.add(item);
		CROPS.put(key, new Crop(patch, seedId, perPatch, level, once, pick, lives, low, high, compost));
	}

	private static void herb(String name, int seedId, int level, double plant, double pick, int low)
	{
		add(name, "Herb patch", seedId, 1, level, plant, pick, 6, low, 80, true);
	}

	private static void allotment(String name, int seedId, int level, double plant, double pick, int low, int high)
	{
		add(name, "Allotment", seedId, 3, level, plant, pick, 6, low, high, true);
	}

	private static void hops(String name, int seedId, int perPatch, int level, double plant, double pick, int low, int high)
	{
		add(name, "Hops patch", seedId, perPatch, level, plant, pick, 6, low, high, true);
	}

	private static void flower(String name, int seedId, int level, double total)
	{
		add(name, "Flower patch", seedId, 1, level, total, 0, 0, 0, 0, false);
	}

	/** Bushes: at least 4 berries; how many more isn't known by level. */
	private static void bush(String name, int seedId, int level, double plant, double check, double pick)
	{
		add(name, "Bush patch", seedId, 1, level, plant + check, pick, 4, 0, 0, false);
	}

	private static void coral(String name, int seedId, int level, double plant, double pick, int low, int high)
	{
		add(name, "Coral nursery", seedId, 1, level, plant, pick, 6, low, high, false);
	}

	static
	{
		herb("Guam", 5291, 9, 11, 12.5, 25);
		herb("Marrentill", 5292, 14, 13.5, 15, 28);
		herb("Tarromin", 5293, 19, 16, 18, 31);
		herb("Harralander", 5294, 26, 21.5, 24, 36);
		herb("Goutweed", 6311, 29, 105, 45, 39);
		herb("Ranarr", 5295, 32, 27, 30.5, 39);
		herb("Toadflax", 5296, 38, 34, 38.5, 43);
		herb("Irit", 5297, 44, 43, 48.5, 46);
		herb("Avantoe", 5298, 50, 54.5, 61.5, 50);
		herb("Kwuarm", 5299, 56, 69, 78, 54);
		herb("Snapdragon", 5300, 62, 87.5, 98.5, 57);
		herb("Huasca", 30088, 65, 86.5, 110, 58); // its chance is the wiki's estimate
		herb("Cadantine", 5301, 67, 106.5, 120, 60);
		herb("Lantadyme", 5302, 73, 134.5, 151.5, 64);
		herb("Dwarf weed", 5303, 79, 170.5, 192, 67);
		herb("Torstol", 5304, 85, 199.5, 224.5, 71);

		allotment("Potato", 5318, 1, 8, 9, 101, 180);
		allotment("Onion", 5319, 5, 9.5, 10.5, 105, 180);
		allotment("Cabbage", 5324, 7, 10, 11.5, 107, 180);
		allotment("Tomato", 5322, 12, 12.5, 14, 112, 180);
		allotment("Sweetcorn", 5320, 20, 17, 19, 88, 180);
		allotment("Strawberry", 5323, 31, 26, 29, 103, 180);
		allotment("Watermelon", 5321, 47, 48.5, 54.5, 126, 180);
		allotment("Snape grass", 22879, 61, 82, 82, 148, 195);

		hops("Barley", 5305, 4, 3, 8.5, 9.5, 103, 180);
		hops("Hammerstone hops", 5307, 4, 4, 9, 10, 104, 180);
		hops("Asgarnian hops", 5308, 4, 8, 10.9, 12, 108, 180);
		hops("Jute", 5306, 3, 13, 13, 14.5, 113, 180);
		hops("Yanillian hops", 5309, 4, 16, 14.5, 16, 116, 180);
		hops("Flax", 31541, 3, 18, 16, 17.5, 140, 194);
		hops("Krandorian hops", 5310, 4, 21, 17.5, 19.5, 121, 180);
		hops("Wildblood hops", 5311, 4, 28, 23, 26, 128, 180);
		hops("Hemp", 31543, 3, 37, 33, 37, 119, 178);
		hops("Cotton", 31545, 3, 71, 72, 82, 81, 142);

		flower("Marigold", 5096, 2, 55.5);
		flower("Rosemary", 5097, 11, 78.5);
		flower("Nasturtium", 5098, 24, 130.5);
		flower("Woad", 5099, 25, 136);
		flower("Limpwurt", 5100, 26, 141.5);
		flower("White lily", 22887, 58, 292);

		bush("Redberry", 5101, 10, 11.5, 64, 4.5);
		bush("Cadavaberry", 5102, 22, 18, 102.5, 7);
		bush("Dwellberry", 5103, 36, 31.5, 177.5, 12);
		bush("Jangerberry", 5104, 48, 50.5, 284.5, 19);
		bush("Whiteberry", 5105, 59, 78, 437.5, 29);
		bush("Poison ivy", 5106, 70, 120, 675, 45);

		add("Giant seaweed", "Seaweed patch", 21490, 1, 23, 19, 21, 6, 150, 210, true);
		coral("Elkhorn coral", 31511, 28, 20.5, 24, 85, 182);
		coral("Pillar coral", 31513, 52, 52.5, 60, 25, 180);
		coral("Umbral coral", 31515, 77, 136, 159, -50, 178);
		add("Grapes", "Vinery", 13657, 1, 36, 31.5 + 625, 40, 5, -50, 170, false); // without fertiliser
		add("Mushrooms", "Mushroom patch", MUSHROOM, 1, 53, 61.5, 57.7, 6, 0, 0, false);
		add("Cactus", "Cactus patch", 5280, 1, 55, 66.5 + 374, 25, 3, -78, 178, false); // 25% to keep a life at 55, 70% at 99
		add("Belladonna", "Belladonna patch", 5281, 1, 63, 91 + 512, 0, 0, 0, 0, false);
		add("Potato cactus", "Cactus patch", 22873, 1, 64, 68 + 230, 68, 6, 0, 0, false); // 6 lives
		add("Kronos", "Anima patch", 22885, 1, 76, 100, 0, 0, 0, 0, false);
		add("Iasor", "Anima patch", 22883, 1, 76, 100, 0, 0, 0, 0, false);
		add("Attas", "Anima patch", 22881, 1, 76, 100, 0, 0, 0, 0, false);
	}

	private FarmingSeeds()
	{
	}
}
