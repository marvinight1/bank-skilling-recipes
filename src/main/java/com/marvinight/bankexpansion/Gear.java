package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gear for the calculator's skills: what gives more xp or saves materials, and what's handy to wear without changing
 * the sums. Bonuses and what they apply to are from the OSRS Wiki (30 Dec 2026).
 */
final class Gear
{
	/** Which of it counts. */
	enum Use
	{
		NONE, OWNED, FULL
	}

	/** One slot of an outfit, or one item. */
	static final class Piece
	{
		final int[] ids; // the same piece in all its looks
		final double xp; // % more xp, or for Zealot's robes the % chance to keep the bones
		final String tip;
		final boolean set; // part of the outfit
		final boolean bonus; // changes the sums

		private Piece(double xp, String tip, boolean set, boolean bonus, int... ids)
		{
			this.xp = xp;
			this.tip = tip;
			this.set = set;
			this.bonus = bonus;
			this.ids = ids;
		}
	}

	private static final int GAUNTLETS = 776;
	private static final int SECATEURS = 7409;
	private static final int FARMING_CAPE = 9810;
	private static final int STRAWHAT = 13646;
	private static final int GOGGLES = 29974;

	/** Where a piece is: this and the costume room box where it hangs. */
	static final String HOUSE = "house, ";

	private static final int SMITHING_CAPE = 9795;

	private static final Map<String, List<Piece>> PIECES = new LinkedHashMap<>();
	/** Herblore ingredients the goggles can save: no vials, potions, ashes, tar or crystal dust. */
	private static final Set<Integer> SAVED = new HashSet<>(Arrays.asList(221, 223, 225, 231, 235, 239, 241, 245, 247, 1526,
		1975, 2152, 2970, 3138, 6018, 6049, 6051, 6693, 9736, 10111, 10937, 21975, 26368, 27272, 29993, 30800, 31469, 31569, 31708, 31710, 32357));

	private static void outfit(String skill, int[]... ids)
	{
		double[] xp = {0.4, 0.8, 0.6, 0.2};
		List<Piece> out = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			out.add(new Piece(xp[i], "+" + xp[i] + "% xp, the full set +2.5%", true, true, ids[i]));
		}
		PIECES.put(skill, out);
	}

	private static void add(String skill, String tip, boolean bonus, int... ids)
	{
		PIECES.computeIfAbsent(skill, s -> new ArrayList<>()).add(new Piece(0, tip, false, bonus, ids));
	}

	static
	{
		outfit("Firemaking", new int[]{20708}, new int[]{20704}, new int[]{20706}, new int[]{20710});
		outfit("Construction", new int[]{24872}, new int[]{24874}, new int[]{24876}, new int[]{24878});
		outfit("Farming", new int[]{STRAWHAT, 13647}, new int[]{13642, 13643}, new int[]{13640, 13641}, new int[]{13644, 13645});
		add("Farming", "More herbs, allotment crops, hops, coral and grapes to pick</br>Works from your inventory too", true, SECATEURS);
		add("Farming", "More herbs to pick", true, FARMING_CAPE, 9811, 13280, 13342);
		List<Piece> robes = new ArrayList<>();
		for (int id : new int[]{25438, 25434, 25436, 25440})
		{
			robes.add(new Piece(1.25, "1.25% chance to keep the bones, 5% for the full set</br>Not for ashes or the offering spells", true, true, id));
		}
		PIECES.put("Prayer", robes);
		add("Smithing", "Gold ore: 56.2 xp instead of 22.5", true, GAUNTLETS);
		add("Smithing", "Gold ore: 56.2 xp instead of 22.5, like the goldsmith gauntlets", true, SMITHING_CAPE, 9796, 13280, 13342);
		for (int[] id : new int[][]{{27023}, {27025}, {27029, 27031}, {27027}})
		{
			add("Smithing", "Smiths faster, the xp stays the same", false, id);
		}
		add("Herblore", "10% chance to save the second ingredient", true, GOGGLES, 29976);
		add("Herblore", "15% chance of an extra dose, the xp stays the same", false, 29990, 29988);
		add("Herblore", "5% chance of an extra dose, the xp stays the same", false, 21163);
		add("Cooking", "Burns less of some food</br>The xp here is for food that isn't burnt", false, 775);
		add("Cooking", "Never burns food</br>The xp here is for food that isn't burnt", false, 9801, 9802);
		add("Fletching", "Fletches faster, the xp stays the same", false, 31043);
		for (int[] piece : Runes.RAIMENTS)
		{
			add("Runecraft", "10% more runes, 60% for the full set, the xp stays the same", false, piece);
		}
		for (int pouch : new int[]{26784, 5514, 5512, 5510, 5509})
		{
			add("Runecraft", "Holds essence, for fewer trips", false, pouch, pouch == 5509 ? pouch : pouch == 26784 ? 26786 : pouch + 1);
		}
		add("Magic", "Unlimited air runes: spells here don't ask for them", false, Runes.givers(556));
		add("Magic", "Unlimited water runes: spells here don't ask for them", false, Runes.givers(555));
		add("Magic", "Unlimited earth runes: spells here don't ask for them", false, Runes.givers(557));
		add("Magic", "Unlimited fire runes: spells here don't ask for them", false, Runes.givers(554));
		add("Crafting", "Cuts gems better, the xp for a cut gem stays the same", false, 34024);
	}

	/** Something the wiki suggests for a training method, and doesn't change the xp here. */
	private static Piece handy(String tip, int... ids)
	{
		return new Piece(0, tip, false, false, ids);
	}

	/** All colours of each piece, also as worn (RuneLite's item_variations.json). */
	private static final List<Piece> GRACEFUL = Arrays.asList(
		graceful(11850, 11851, 13579, 13580, 13591, 13592, 13603, 13604, 13615, 13616, 13627, 13628, 13667, 13668, 21061, 21063, 24743, 24745, 25069, 25071, 27444, 27446, 30045, 30047, 35039, 35041),
		graceful(11854, 11855, 13583, 13584, 13595, 13596, 13607, 13608, 13619, 13620, 13631, 13632, 13671, 13672, 21067, 21069, 24749, 24751, 25075, 25077, 27450, 27452, 30051, 30053, 35045, 35047),
		graceful(11856, 11857, 13585, 13586, 13597, 13598, 13609, 13610, 13621, 13622, 13633, 13634, 13673, 13674, 21070, 21072, 24752, 24754, 25078, 25080, 27453, 27455, 30054, 30056, 35048, 35050),
		graceful(11858, 11859, 13587, 13588, 13599, 13600, 13611, 13612, 13623, 13624, 13635, 13636, 13675, 13676, 21073, 21075, 24755, 24757, 25081, 25083, 27456, 27458, 30057, 30059, 35051, 35053),
		graceful(11860, 11861, 13589, 13590, 13601, 13602, 13613, 13614, 13625, 13626, 13637, 13638, 13677, 13678, 21076, 21078, 24758, 24760, 25084, 25086, 27459, 27461, 30060, 30062, 35054, 35056),
		graceful(11852, 11853, 13581, 13582, 13593, 13594, 13605, 13606, 13617, 13618, 13629, 13630, 13669, 13670, 21064, 21066, 24746, 24748, 25072, 25074, 27447, 27449, 30048, 30050, 35042, 35044));

	private static Piece graceful(int... ids)
	{
		return handy("You run for longer", ids);
	}

	private static final Piece ENDURANCE = handy("You run for longer", 24736, 24844);
	private static final Piece COLD_GLOVES = handy("Picks up hot metal without a bucket of water", 27031, 1580);
	private static final Piece PLANK_SACK = handy("Holds 28 more planks", 24882);
	private static final Piece SAW = handy("A saw you can wear", 24880, 29774);
	private static final Piece HAMMER = handy("A hammer you can wear", 25644, 29775);

	/** Training method -> what its wiki page suggests, the most useful first (30 Dec 2026). */
	private static final Map<String, List<Piece>> SUGGESTED = new LinkedHashMap<>();

	@SafeVarargs
	private static void suggest(String method, List<Piece>... pieces)
	{
		List<Piece> out = new ArrayList<>();
		Arrays.stream(pieces).forEach(out::addAll);
		SUGGESTED.put(method, out);
	}

	static
	{
		suggest("Vale Totems", GRACEFUL, Arrays.asList(handy("Holds bow strings, to string more bows a trip", 31052),
			handy("Holds logs, for a full loop without a bank", 28140, 28142), handy("Teleports to the sites further away", 29893, 29892)),
			carpenter());
		suggest("Blast Furnace", Arrays.asList(COLD_GLOVES, handy("Holds coal, for fewer trips", 12019, 24480)), GRACEFUL, Arrays.asList(ENDURANCE));
		suggest("Giants' Foundry", Arrays.asList(COLD_GLOVES, GRACEFUL.get(0), GRACEFUL.get(5)));
		suggest("Mahogany Homes", Arrays.asList(PLANK_SACK, SAW, HAMMER), GRACEFUL);
		suggest("Building at home", GRACEFUL);
		suggest("Workbench", Arrays.asList(SAW, HAMMER, PLANK_SACK));
		suggest("Bird houses", Arrays.asList(handy("Fewer empty nests", 10132), handy("Teleports to Fossil Island", 11194, 11193, 11192, 11191, 11190)));
		List<Piece> rogue = new ArrayList<>();
		for (int id : new int[]{5554, 5553, 5555, 5556, 5557})
		{
			rogue.add(new Piece(0, "Full set: always double loot from pickpocketing, house keys too</br>The xp stays the same", true, false, id));
		}
		suggest("Pickpocketing", rogue, Arrays.asList(handy("25% chance not to be stunned when you fail", 21143),
			handy("You fail less often", 10075)));
		suggest("Farm runs", GRACEFUL);
		suggest("Combination runes", Arrays.asList(handy("No failed combination runes, for 16 trips to the altar", 5521)));
		suggest("Jewellery", GRACEFUL);
		suggest("Superglass Make", Arrays.asList(handy("Unlimited air and fire runes", 11998, 12000)));
		suggest("Golem crafting", Arrays.asList(handy("A hammer you can wear", 29775), handy("For mining the sunstone", 12013, 29472, 25549),
			handy("For mining the sunstone", 13107, 13106, 12014, 29474, 25551), handy("For mining the sunstone", 12015, 29476, 25553),
			handy("For mining the sunstone", 12016, 29478, 25555), handy("For mining the sunstone", 21392), handy("For mining the sunstone", 25541, 25539, 25545, 25543)));
		suggest("Libation bowl", Arrays.asList(handy("Teleports to a bank", 2552, 2554, 2556, 2558, 2560, 2562, 2564, 2566),
			handy("Teleports to the altar", 29893, 29892)));
		suggest("Wilderness altar", Arrays.asList(handy("Heals you when you're nearly dead", 11090),
			handy("Teleports out of the Wilderness", 11980, 11982, 11984, 11986, 11988, 20786, 20787, 20788, 20789, 20790)));
		suggest("Ectofuntus", Arrays.asList(handy("To talk to the ghosts, for ecto-tokens", 552, 4250, 13115, 13114, 13113)));
	}

	private static List<Piece> carpenter()
	{
		List<Piece> out = new ArrayList<>();
		for (Piece p : PIECES.get("Construction"))
		{
			out.add(handy("A little more Construction xp for placing totems", p.ids));
		}
		return out;
	}

	/** The training method the wiki has suggestions for, or null. */
	static String training(BankedXpData.Item item, Calculator.Method m)
	{
		String key = m.key;
		switch (item.skill)
		{
			case "Fletching":
				return m.totem != null ? "Vale Totems" : null;
			case "Smithing":
				return key.startsWith("BF_") ? "Blast Furnace" : null;
			case "Construction":
				return key.startsWith("MAHOGANY_HOMES") ? "Mahogany Homes" : key.endsWith("REPAIR_KIT") || key.endsWith("HULL_PART") ? "Workbench"
					: key.endsWith("_PLANKS") && item.name.endsWith("PLANK") || key.equals("PLANKS") ? "Building at home" : null;
			case "Runecraft":
				return MethodNames.combination(key) != null ? "Combination runes" : null;
			case "Hunter":
				return "Bird houses";
			case "Farming":
				return "Farm runs";
			case "Crafting":
				return "Golem Crafting".equals(m.listed) ? "Golem crafting" : key.contains("GLASS_SPELL") ? "Superglass Make"
					: item.itemId == 2357 || item.itemId == 2355 || Arrays.stream(m.secondaries).anyMatch(s -> s[0] == 2357 || s[0] == 2355) ? "Jewellery" : null;
			case "Prayer":
				return item.name.equals("BLESSED_BONE_SHARDS") ? "Libation bowl" : key.equals("@WILDY") || "Wildy altar".equals(m.listed) ? "Wilderness altar"
					: key.equals("@ECTOFUNTUS") || "Ectofuntus".equals(m.listed) || item.name.endsWith("BONEMEAL") ? "Ectofuntus" : null;
			default:
				return null;
		}
	}

	static List<Piece> suggested(String training)
	{
		return SUGGESTED.getOrDefault(training, Collections.emptyList());
	}

	/** Every item id it knows. */
	static Set<Integer> ids()
	{
		Set<Integer> out = new HashSet<>();
		PIECES.values().forEach(all -> all.forEach(p -> Arrays.stream(p.ids).forEach(out::add)));
		SUGGESTED.values().forEach(all -> all.forEach(p -> Arrays.stream(p.ids).forEach(out::add)));
		return out;
	}

	static List<Piece> pieces(String skill)
	{
		return PIECES.getOrDefault(skill, Collections.emptyList());
	}

	private final Set<Integer> worn = new HashSet<>(); // first id of each piece that counts
	private double percent; // of the outfit

	/** @param owned ids you have, wherever they are */
	Gear(String skill, Set<Integer> owned, Use use)
	{
		int of = 0;
		int parts = 0;
		for (Piece p : pieces(skill))
		{
			of += p.set ? 1 : 0;
			if (p.bonus && (use == Use.FULL && p.ids[0] != FARMING_CAPE || use != Use.NONE && Arrays.stream(p.ids).anyMatch(owned::contains)))
			{
				worn.add(p.ids[0]);
				percent += p.xp;
				parts += p.set ? 1 : 0;
			}
		}
		percent += of > 0 && parts == of && !skill.equals("Prayer") ? 0.5 : 0;
	}

	/** Xp of a method with this gear, for one item without it. */
	double times(BankedXpData.Item item, Calculator.Method m)
	{
		switch (item.skill)
		{
			case "Firemaking":
				return 1 + percent / 100;
			case "Construction": // not for handing in bones
				return item.name.endsWith("_BONE") ? 1 : 1 + percent / 100;
			case "Farming":
				// The hat doesn't go with diving gear, so there's no full set there
				boolean noHat = m.crop != null && m.crop.patch.equals("Coral nursery") && worn.contains(STRAWHAT);
				return 1 + (noHat ? Math.min(percent, 2) - 0.4 : percent) / 100;
			case "Prayer": // what's kept is used again, and may be kept again
				return keeps(item, m) ? 1 / (1 - percent / 100) : 1;
			case "Smithing":
				return m.key.equals("GOLD_ORE") && (worn.contains(GAUNTLETS) || worn.contains(SMITHING_CAPE)) ? 56.2 / 22.5 : 1;
			default:
				return 1;
		}
	}

	private static boolean keeps(BankedXpData.Item item, Calculator.Method m)
	{
		String key = m.key;
		if (key.equals("@SINISTER") || key.equals("@DEMONIC") || key.endsWith("SINISTER") || "Sinister offering".equals(m.listed))
		{
			return false;
		}
		return item.name.endsWith("BONES") || item.name.endsWith("BONEMEAL") || item.name.startsWith("ENSOULED_")
			|| item.name.equals("DAGANNOTH_BONES_29376") || item.name.equals("BLESSED_BONE_SHARDS");
	}

	/** % added to the chance that picking a crop doesn't use up the patch. */
	int yield(FarmingSeeds.Crop crop)
	{
		boolean herb = crop.patch.equals("Herb patch");
		boolean helped = herb || crop.patch.equals("Allotment") || crop.patch.equals("Hops patch")
			|| crop.patch.equals("Coral nursery") || crop.patch.equals("Vinery");
		return (helped && worn.contains(SECATEURS) ? 10 : 0) + (herb && worn.contains(FARMING_CAPE) ? 5 : 0);
	}

	/** How many of another ingredient a pile takes. */
	long need(String skill, int itemId, long need)
	{
		return skill.equals("Herblore") && worn.contains(GOGGLES) && SAVED.contains(itemId) ? (need * 9 + 9) / 10 : need;
	}
}
