package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/**
 * Giants' Foundry in the Smithing calculator: how many swords the banked bars and gear of two metals make, and the xp.
 * Rules and formulas from the OSRS Wiki ("Giants' Foundry"): a sword takes 28 bars' worth, gear counts for the bars
 * it's smithed from less one, and the xp of a sword comes from its quality.
 */
final class Foundry
{
	static final int CRUCIBLE = 28;

	enum Metal
	{
		BRONZE("Bronze", 15, 2349, 1321, 1291, 1155, 1173, 3095, 1337, 1375, 1103, 1189, 1307, 1075, 1087, 1117),
		IRON("Iron", 15, 2351, 1323, 1293, 1153, 1175, 3096, 1335, 1363, 1101, 1191, 1309, 1067, 1081, 1115),
		STEEL("Steel", 30, 2353, 1325, 1295, 1157, 1177, 3097, 1339, 1365, 1105, 1193, 1311, 1069, 1083, 1119),
		MITHRIL("Mithril", 50, 2359, 1329, 1299, 1159, 1181, 3099, 1343, 1369, 1109, 1197, 1315, 1071, 1085, 1121),
		ADAMANT("Adamant", 70, 2361, 1331, 1301, 1161, 1183, 3100, 1345, 1371, 1111, 1199, 1317, 1073, 1091, 1123),
		RUNE("Rune", 85, 2363, 1333, 1303, 1163, 1185, 3101, 1347, 1373, 1113, 1201, 1319, 1079, 1093, 1127);

		final String title;
		final int level;
		final int bar;
		/** Scimitar, longsword, full helm, square shield, claws (1 each); warhammer to plateskirt (2); platebody (4). */
		final int[] gear;

		Metal(String title, int level, int bar, int... gear)
		{
			this.title = title;
			this.level = level;
			this.bar = bar;
			this.gear = gear;
		}

		boolean has(int itemId)
		{
			return java.util.Arrays.stream(gear).anyMatch(id -> id == itemId);
		}

		/** Bars' worth of an item of this metal. */
		int worth(int itemId)
		{
			for (int i = 0; i < gear.length; i++)
			{
				if (gear[i] == itemId)
				{
					return i < 5 ? 1 : i < gear.length - 1 ? 2 : 4;
				}
			}
			return 1; // a bar
		}
	}

	/** Your choices. */
	static final class Settings
	{
		boolean on;
		Metal first; // null: picked for you
		Metal second;
		boolean single; // no second metal
		int split; // bars of the first metal in a sword, 0: picked for you
		boolean moulds; // the better moulds are unlocked
		final Set<Integer> flipped = new HashSet<>(); // bars left out, gear that may be melted

		/** To save: "1,MITHRIL,ADAMANT,14,1,2359/1121". */
		String save()
		{
			StringBuilder out = new StringBuilder((on ? "1," : "0,") + (first == null ? "" : first.name()) + "," + (single ? "NONE" : second == null ? "" : second.name())
				+ "," + split + "," + (moulds ? "1" : "0") + ",");
			flipped.stream().sorted().forEach(id -> out.append(id).append('/'));
			return out.toString();
		}

		/**
		 * A click: "first|METAL|first now|second now", "second|(the same)", "split|14|..", "item|id|..", "on|-|.." or
		 * "moulds|-|..". All end with the two metals that show, which stay from then on if they were picked for you.
		 */
		void change(String[] p)
		{
			if (first == null && p.length > 4)
			{
				first = Metal.valueOf(p[3]);
				single = p[4].equals("NONE");
				second = single ? null : Metal.valueOf(p[4]);
			}
			switch (p[1])
			{
				case "on":
					on = !on;
					break;
				case "moulds":
					moulds = !moulds;
					break;
				case "split":
					split = Integer.parseInt(p[2]);
					break;
				case "item":
					int id = Integer.parseInt(p[2]);
					if (!flipped.remove(id))
					{
						flipped.add(id);
					}
					break;
				default:
					Metal picked = Metal.valueOf(p[2]);
					Metal a = Metal.valueOf(p[3]); // (what shows may have been picked for you)
					Metal b = p[4].equals("NONE") ? null : Metal.valueOf(p[4]);
					if (p[1].equals("first"))
					{
						b = picked == b ? a : b; // swap them
						a = picked;
					}
					else if (picked == a)
					{
						a = b == null ? a : b;
						b = b == null ? null : picked;
					}
					else
					{
						b = picked == b ? null : picked;
					}
					first = a;
					second = b;
					single = b == null;
					split = 0; // work it out again
			}
		}

		static Settings load(String saved)
		{
			Settings out = new Settings();
			String[] p = saved.split(",", -1);
			if (p.length < 6)
			{
				return out;
			}
			try
			{
				out.on = p[0].equals("1");
				out.first = p[1].isEmpty() ? null : Metal.valueOf(p[1]);
				out.single = p[2].equals("NONE");
				out.second = out.single || p[2].isEmpty() ? null : Metal.valueOf(p[2]);
				out.split = Integer.parseInt(p[3]);
				out.moulds = p[4].equals("1");
				for (String id : p[5].split("/"))
				{
					if (!id.isEmpty())
					{
						out.flipped.add(Integer.parseInt(id));
					}
				}
			}
			catch (IllegalArgumentException e)
			{
				return new Settings();
			}
			return out;
		}
	}

	final Metal first;
	final Metal second; // null: one metal
	final int split; // bars of the first metal in a sword
	final boolean best; // the split was worked out, not picked
	final boolean moulds;
	final long swords;
	final int quality;
	final double each; // xp of a sword
	final String needs; // "lvl 85", or null
	/** What goes in: item id -> how many. */
	final Map<Integer, Integer> used = new LinkedHashMap<>();
	/** What to put in for each sword, per metal: the first ones alike, then what changes as items run out. */
	final Map<Metal, List<Run>> plan = new HashMap<>();
	/** No sword can be filled as picked: bars of the first metal in the closest one that can, else 0. */
	final int closest;

	/** Swords in a row that take the same of a metal. */
	static final class Run
	{
		long swords;
		final Map<Integer, Integer> items; // item id -> how many in each sword
		final int bars; // what they're worth

		private Run(long swords, Map<Integer, Integer> items, Metal m)
		{
			this.swords = swords;
			this.items = items;
			this.bars = items.entrySet().stream().mapToInt(e -> e.getValue() * m.worth(e.getKey())).sum();
		}
	}

	private final Settings settings;

	Foundry(Settings settings, IntUnaryOperator have, int level)
	{
		this.settings = settings;
		this.moulds = settings.moulds;
		Metal a = settings.first;
		Metal b = settings.second;
		if (a == null)
		{
			// What gives the most with what's banked, one metal or two; with nothing banked the best pair for the level
			double most = -1;
			for (Metal x : Metal.values())
			{
				double alone = x.level > Math.max(15, level) ? 0 : make(x, null, CRUCIBLE, have) * xp(quality(x, null, CRUCIBLE));
				if (alone > most)
				{
					most = alone;
					a = x;
					b = null;
				}
				for (Metal y : Metal.values())
				{
					if (x.ordinal() < y.ordinal() && y.level <= Math.max(15, level))
					{
						int at = bestSplit(x, y, have);
						double xp = make(x, y, at, have) * xp(quality(x, y, at)) + x.ordinal() + y.ordinal();
						if (xp > most)
						{
							most = xp;
							a = x;
							b = y;
						}
					}
				}
			}
		}
		first = a;
		second = settings.single || b == a ? null : b;
		best = settings.split < 1 || settings.split >= CRUCIBLE;
		split = second == null ? CRUCIBLE : best ? bestSplit(first, second, have) : settings.split;
		quality = quality(first, second, split);
		each = xp(quality);
		int needed = Math.max(first.level, second == null ? 0 : second.level);
		needs = needed > level ? "lvl " + needed : null;
		swords = needs != null ? 0 : make(first, second, split, have);
		int other = 0;
		if (needs == null && swords > 0)
		{
			plan(first, split, swords, have);
			plan(second, CRUCIBLE - split, swords, have);
		}
		else if (needs == null)
		{
			// Nothing to fill it with as picked: another split, else what there is
			int most = -1;
			int gap = 0;
			int x = 0;
			int y = 0;
			for (int i = second == null ? CRUCIBLE : 1; i < CRUCIBLE; i++)
			{
				if (make(first, second, i, have) > 0 && (other == 0 || Math.abs(i - split) < Math.abs(other - split)))
				{
					other = i;
				}
			}
			for (int i = 0; i <= split; i++)
			{
				for (int j = 0; j <= CRUCIBLE - split; j++)
				{
					boolean fits = fill(piles(first, have), i, 1) != null && (j == 0 || fill(piles(second, have), j, 1) != null);
					if (fits && (i + j > most || i + j == most && Math.abs(split - i - (CRUCIBLE - split - j)) < gap))
					{
						most = i + j;
						gap = Math.abs(split - i - (CRUCIBLE - split - j));
						x = i;
						y = j;
					}
				}
			}
			plan(first, other > 0 ? other : x, 1, have);
			plan(second, other > 0 ? CRUCIBLE - other : y, 1, have);
			used.clear(); // no sword: they're still there to smith
		}
		closest = other;
	}

	double xp()
	{
		return swords * each;
	}

	/** Bars count unless you leave them out; gear only once you say it may be melted. */
	boolean counts(int itemId)
	{
		boolean bar = itemId == first.bar || second != null && itemId == second.bar;
		return bar != settings.flipped.contains(itemId);
	}

	private static boolean counts(Settings settings, Metal m, int itemId)
	{
		return (itemId == m.bar) != settings.flipped.contains(itemId);
	}

	/** Banked items of a metal that may be used, by worth: {1 bar, 2 bars, 4 bars}. */
	private long[] piles(Metal m, IntUnaryOperator have)
	{
		long[] out = new long[3];
		if (counts(settings, m, m.bar))
		{
			out[0] += have.applyAsInt(m.bar);
		}
		for (int id : m.gear)
		{
			if (counts(settings, m, id))
			{
				out[m.worth(id) / 2] += have.applyAsInt(id);
			}
		}
		return out;
	}

	/** Items of each worth that fill n crucibles with exactly "bars" each, the big ones first; null if there aren't enough. */
	private static long[] fill(long[] piles, int bars, long n)
	{
		long four = Math.min(piles[2], n * (bars / 4));
		long two = Math.min(piles[1], n * (bars / 2) - 2 * four);
		long one = n * bars - 4 * four - 2 * two;
		return one > piles[0] ? null : new long[]{one, two, four};
	}

	private static long most(long[] piles, int bars)
	{
		long low = 0;
		long high = (piles[0] + 2 * piles[1] + 4 * piles[2]) / bars;
		while (low < high)
		{
			long mid = (low + high + 1) / 2;
			if (fill(piles, bars, mid) != null)
			{
				low = mid;
			}
			else
			{
				high = mid - 1;
			}
		}
		return low;
	}

	private long make(Metal a, Metal b, int split, IntUnaryOperator have)
	{
		long out = most(piles(a, have), split);
		return b == null ? out : Math.min(out, most(piles(b, have), CRUCIBLE - split));
	}

	private int bestSplit(Metal a, Metal b, IntUnaryOperator have)
	{
		int out = CRUCIBLE / 2;
		double most = make(a, b, out, have) * xp(quality(a, b, out));
		for (int split = 1; split < CRUCIBLE; split++)
		{
			double xp = make(a, b, split, have) * xp(quality(a, b, split));
			if (xp > most)
			{
				most = xp;
				out = split;
			}
		}
		return out;
	}

	/** Fills crucibles one by one, the big items first: that makes as many swords as any other way. */
	private void plan(Metal m, int bars, long swords, IntUnaryOperator have)
	{
		if (m == null)
		{
			return;
		}
		// Of what's worth the same: gear before bars, which are of use elsewhere; what you have most of first
		List<Integer> ids = new ArrayList<>();
		for (int i = m.gear.length - 1; i >= 0; i--)
		{
			ids.add(m.gear[i]);
		}
		ids.sort(Comparator.comparingInt(id -> -have.applyAsInt(id)));
		ids.add(m.bar);
		ids.removeIf(id -> !counts(settings, m, id));
		ids.sort(Comparator.comparingInt(id -> -m.worth(id)));
		Map<Integer, Integer> left = new HashMap<>();
		ids.forEach(id -> left.put(id, have.applyAsInt(id)));
		long[] piles = piles(m, have);
		List<Run> runs = new ArrayList<>();
		for (long n = 0; n < swords; n++)
		{
			long[] take = fill(piles, bars, 1);
			Map<Integer, Integer> items = new LinkedHashMap<>();
			for (int id : ids)
			{
				int size = m.worth(id) / 2;
				int some = (int) Math.min(take[size], left.get(id));
				if (some > 0)
				{
					items.put(id, some);
					take[size] -= some;
					piles[size] -= some;
					left.merge(id, -some, Integer::sum);
					used.merge(id, some, Integer::sum);
				}
			}
			Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
			if (last != null && last.items.equals(items))
			{
				last.swords++;
			}
			else
			{
				runs.add(new Run(1, items, m));
			}
		}
		plan.put(m, runs);
	}

	/** Average quality without mistakes: the metals' score, and what the moulds add over all commissions. */
	private int quality(Metal a, Metal b, int split)
	{
		double v1 = 10.0 * (a.ordinal() + 1) * split / CRUCIBLE;
		double v2 = b == null ? 0 : 10.0 * (b.ordinal() + 1) * (CRUCIBLE - split) / CRUCIBLE;
		return (int) ((Math.floor(10 * v1 + 1e-9) + Math.floor(10 * v2 + 1e-9) + Math.floor(v1 * v2 + 1e-9)) / 10) + (moulds ? 59 : 38);
	}

	/** For handing in a sword; what the machines give on top is small. */
	static double xp(int quality)
	{
		return (quality * quality / 73 + (int) (1.5 * quality) + 1) * 30;
	}
}
