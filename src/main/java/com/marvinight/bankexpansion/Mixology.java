package com.marvinight.bankexpansion;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;
import net.runelite.api.gameval.VarbitID;

/** Mastering Mixology: what a paste is worth on average (OSRS Wiki, "Mastering Mixology", 30 Dec 2026). */
final class Mixology
{
	static final String KEY = "MASTERING_MIXOLOGY_"; // + MOX_PASTE, AGA_PASTE or LYE_PASTE
	/** The orders: three letters for what goes in (10 paste each), level, xp, weight (how often it's asked for). */
	private static final Object[][] ORDERS = {{"AAA", 60, 190, 5}, {"MMM", 60, 190, 5}, {"LLL", 60, 190, 5}, {"MMA", 63, 215, 4}, {"MML", 66, 240, 4},
		{"AAM", 69, 265, 4}, {"ALA", 72, 290, 4}, {"MLL", 75, 315, 4}, {"ALL", 78, 340, 4}, {"MAL", 81, 365, 3}};

	/** Average xp of a paste, over the orders you can get at this level that use it: an order's xp is shared by its 30 paste. */
	static double perPaste(String key, int level)
	{
		char paste = key.charAt(KEY.length());
		double xp = 0;
		double used = 0;
		for (Object[] o : ORDERS)
		{
			if ((int) o[1] <= Math.max(60, level))
			{
				double n = ((String) o[0]).chars().filter(c -> c == paste).count() * (int) o[3];
				xp += n * (int) o[2] / 30;
				used += n;
			}
		}
		return xp / used;
	}

	/** The hopper's paste: item id, and the game's variable with how much is in there. */
	static final int[][] HOPPER = {{30005, VarbitID.MM_AVAILABLE_MOX}, {30007, VarbitID.MM_AVAILABLE_AGA}, {30009, VarbitID.MM_AVAILABLE_LYE}};

	/**
	 * What's in the hopper: as the game says, else as last seen. A 0 only means it's empty when you're there: elsewhere
	 * the game may just not say.
	 */
	static Map<Integer, Integer> hopper(IntUnaryOperator varbit, boolean there, Map<Integer, Integer> lastSeen)
	{
		Map<Integer, Integer> out = new TreeMap<>();
		for (int[] paste : HOPPER)
		{
			int now = varbit.applyAsInt(paste[1]);
			int n = now > 0 || there ? now : lastSeen.getOrDefault(paste[0], 0);
			if (n > 0)
			{
				out.put(paste[0], n);
			}
		}
		return out;
	}

	private Mixology()
	{
	}
}
