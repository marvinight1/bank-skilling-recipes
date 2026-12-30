package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Banked things that give Thieving xp and that Banked Experience doesn't list (OSRS Wiki, 30 Dec 2026). */
final class ThievingItems
{
	static final String HOUSE_KEYS = "HOUSE_KEYS";
	private static final List<BankedXpData.Item> ITEMS = new ArrayList<>();

	// Xp an hour in the houses by Thieving level ("Stealing valuables"), and the 18 to 19 houses that hour takes. That
	// agrees with the 3,900 (level 50) and 5,700 xp (level 99) a key it gives.
	private static final int[][] AN_HOUR = {{50, 72_000}, {60, 80_000}, {70, 93_000}, {80, 95_000}, {90, 100_000}, {99, 105_000}};
	private static final double HOUSES = 18.5;

	private static void add(String key, int itemId, String method, int level, double xp)
	{
		BankedXpData.Item item = new BankedXpData.Item(key, itemId, "Thieving");
		item.activities.add(new BankedXpData.Activity(key, method, level, xp, new int[0][], 0, 0));
		ITEMS.add(item);
	}

	static
	{
		add(HOUSE_KEYS, 29325, "Stealing valuables", 50, perKey(50));
		add("DARK_KEY", 25244, "Dark Chest", 28, 1500);
		add("THIEVING_TOME_1", 7785, "Read (1,100 to 1,650 xp)", 1, 1375);
		add("THIEVING_TOME_2", 7786, "Read (2,035 to 3,025 xp)", 1, 2530);
		add("THIEVING_TOME_3", 7787, "Read (4,015 to 5,005 xp)", 1, 4510);
	}

	static List<BankedXpData.Item> items()
	{
		return Collections.unmodifiableList(ITEMS);
	}

	/** Estimated xp of one house key: a house robbed until the owner comes back. In tens, as it's only an estimate. */
	static double perKey(int level)
	{
		int at = Math.max(50, Math.min(99, level));
		int i = 1;
		while (AN_HOUR[i][0] < at)
		{
			i++;
		}
		int[] from = AN_HOUR[i - 1];
		int[] to = AN_HOUR[i];
		double hour = from[1] + (to[1] - from[1]) * (at - from[0]) / (double) (to[0] - from[0]);
		return Math.round(hour / HOUSES / 10) * 10;
	}

	private ThievingItems()
	{
	}
}
