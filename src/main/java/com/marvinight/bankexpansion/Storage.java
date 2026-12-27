package com.marvinight.bankexpansion;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.api.gameval.ItemID;

/** Places outside the bank whose items the tabs show too, marked with a small icon. Display only. */
enum Storage
{
	RUNE_POUCH("rune pouch", ItemID.BH_RUNE_POUCH),
	SEED_VAULT("seed vault (as of your last visit)", ItemID.SEED_BOX),
	POTION_STORAGE("potion storage", ItemID.MM_POTION_STORAGE_UNLOCK_DUMMY);

	final String where;
	final int iconItemId;

	Storage(String where, int iconItemId)
	{
		this.where = where;
		this.iconItemId = iconItemId;
	}

	/** Whether a tab counts what's stored here; Favourites does when it has a row or bar starred in such a tab. */
	boolean shownIn(Category tab, Collection<String> favourites)
	{
		if (tab == Category.FAVOURITES)
		{
			return favourites.stream().anyMatch(key -> (key.startsWith(SectionBuilder.FAV_ROW) || key.startsWith(SectionBuilder.FAV_BAR))
				&& tabs().stream().anyMatch(c -> key.substring(2).startsWith(c.name() + "|")));
		}
		return tab != null && tabs().contains(tab);
	}

	/** The rune pouch isn't listed: every tab counts it. */
	private Set<Category> tabs()
	{
		switch (this)
		{
			case SEED_VAULT:
				return EnumSet.of(Category.FARMING, Category.HERBLORE, Category.HERBLORE_BETA);
			case POTION_STORAGE:
				return EnumSet.of(Category.HERBLORE_BETA);
			default:
				return EnumSet.allOf(Category.class);
		}
	}

	/**
	 * A stored potion as items. Potion storage only keeps a number of doses, so it counts as that many of each size:
	 * the rows look for one particular size (mostly 3 doses).
	 *
	 * @param itemByDose item id for 1, 2, 3 and 4 doses; 0 or less where there is none
	 * @param withdraw the size it's set to withdraw as
	 */
	static Map<Integer, Integer> potionItems(int doses, int withdraw, int[] itemByDose)
	{
		Map<Integer, Integer> out = new HashMap<>();
		if (doses <= 0 || withdraw < 1 || withdraw > itemByDose.length)
		{
			return out;
		}
		if (itemByDose[withdraw - 1] > 0 && doses >= withdraw)
		{
			out.put(itemByDose[withdraw - 1], doses / withdraw); // first: unfinished potions have one item, in one size
		}
		for (int size = itemByDose.length; size >= 1; size--)
		{
			if (itemByDose[size - 1] > 0 && doses >= size)
			{
				out.putIfAbsent(itemByDose[size - 1], doses / size);
			}
		}
		return out;
	}

	/** "id:amount,id:amount", as saved in the account's settings. */
	static String encode(Map<Integer, Integer> amounts)
	{
		StringBuilder sb = new StringBuilder();
		amounts.forEach((id, n) -> sb.append(sb.length() == 0 ? "" : ",").append(id).append(':').append(n));
		return sb.toString();
	}

	static Map<Integer, Integer> decode(String saved)
	{
		Map<Integer, Integer> out = new LinkedHashMap<>();
		for (String part : saved == null ? new String[0] : saved.split(","))
		{
			String[] p = part.split(":");
			try
			{
				if (p.length == 2 && Integer.parseInt(p[1]) > 0)
				{
					out.merge(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer::sum);
				}
			}
			catch (NumberFormatException e)
			{
				// skip a broken entry
			}
		}
		return out;
	}
}
