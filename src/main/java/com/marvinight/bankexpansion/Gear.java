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
		add("Crafting", "Cuts gems better, the xp for a cut gem stays the same", false, 34024);
	}

	/** Every item id it knows. */
	static Set<Integer> ids()
	{
		Set<Integer> out = new HashSet<>();
		PIECES.values().forEach(all -> all.forEach(p -> Arrays.stream(p.ids).forEach(out::add)));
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
				return m.key.equals("GOLD_ORE") && worn.contains(GAUNTLETS) ? 56.2 / 22.5 : 1;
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
