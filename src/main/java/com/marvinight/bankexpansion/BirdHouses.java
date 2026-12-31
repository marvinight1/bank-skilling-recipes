package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/** The seeds a bird house takes (Banked Experience doesn't list them). From the wiki, Bird house trapping#Seeds. */
final class BirdHouses
{
	static final int PER_HOUSE = 10;
	/** The ones a house takes 10 of: hops, flowers, allotments, bushes and low herbs. */
	private static final int[] SEEDS = {5305, 5307, 5308, 5306, 5309, 5310, 5291, 5292, 5293, 5294, 5096, 5097, 5098, 5099,
		5100, 22887, 5318, 5319, 5324, 5322, 5320, 5323, 5321, 22879, 5101, 5106, 5102, 5103, 5104, 5105};
	/** It takes 5 of these: Wildblood, and herbs from ranarr up. Not counted, as most are worth more planted. */
	private static final int[] BETTER = {5311, 5295, 5296, 5297, 5298, 5299, 5300, 5301, 5302, 5303, 5304};

	static boolean takesSeeds(String activity)
	{
		return activity != null && activity.endsWith("BIRD_HOUSE");
	}

	/** Banked seeds that count, the biggest pile first: {item id, amount}. */
	static List<int[]> banked(IntUnaryOperator have)
	{
		return piles(SEEDS, have);
	}

	private static List<int[]> piles(int[] seeds, IntUnaryOperator have)
	{
		List<int[]> out = new ArrayList<>();
		for (int id : seeds)
		{
			if (have.applyAsInt(id) > 0)
			{
				out.add(new int[]{id, have.applyAsInt(id)});
			}
		}
		out.sort((a, b) -> Integer.compare(b[1], a[1]));
		return out;
	}

	static long total(IntUnaryOperator have)
	{
		return banked(have).stream().mapToLong(s -> s[1]).sum();
	}

	/** The seed to picture: the one you have most of, else barley. */
	static int icon(IntUnaryOperator have)
	{
		List<int[]> banked = banked(have);
		return banked.isEmpty() ? SEEDS[0] : banked.get(0)[0];
	}

	static String tip(long houses, IntUnaryOperator have, IntFunction<String> name)
	{
		StringBuilder out = new StringBuilder("Bird house seeds").append(shortNote(houses * PER_HOUSE - total(have)));
		List<int[]> banked = banked(have);
		for (int i = 0; i < banked.size() && i < 6; i++)
		{
			out.append(String.format("</br>- %s: %,d", name.apply(banked.get(i)[0]), banked.get(i)[1]));
		}
		if (banked.size() > 6)
		{
			out.append(String.format("</br>- and %d more kinds", banked.size() - 6));
		}
		if (!piles(BETTER, have).isEmpty())
		{
			out.append("</br>Not counted: Wildblood and ranarr or better (a house takes 5)");
		}
		return out.toString();
	}

	private static String shortNote(long missing)
	{
		return missing > 0 ? String.format("</br>Short of %,d", missing) : "";
	}

	private BirdHouses()
	{
	}
}
