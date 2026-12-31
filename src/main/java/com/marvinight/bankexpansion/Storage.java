package com.marvinight.bankexpansion;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.util.ImageUtil;

/** Places outside the bank whose items the tabs show too, marked with a small icon. Display only. */
enum Storage
{
	RUNE_POUCH("rune pouch", ItemID.BH_RUNE_POUCH),
	SEED_VAULT("seed vault (as of your last visit)", "vault_door.png"),
	POTION_STORAGE("potion storage", ItemID.MM_POTION_STORAGE_UNLOCK_DUMMY),
	MIXOLOGY("Mastering Mixology hopper (as of your last visit)", 0),
	HOUSE("house (as of your last visit)", "house.png");

	final String where;
	final int iconItemId; // drawn from the game, or 0 for a picture of our own
	final BufferedImage icon;

	Storage(String where, int iconItemId)
	{
		this.where = where;
		this.iconItemId = iconItemId;
		this.icon = null;
	}

	Storage(String where, String picture)
	{
		this.where = where;
		this.iconItemId = 0;
		this.icon = ImageUtil.loadImageResource(Storage.class, picture);
	}

	/** Whether a tab counts what's stored here; Favourites does when it has a row or bar starred in such a tab. */
	boolean shownIn(Category tab, Collection<String> favourites)
	{
		if (tab == Category.FAVOURITES)
		{
			if (this == HOUSE)
			{
				return !favourites.isEmpty(); // starred single items may be there too
			}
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
				return EnumSet.of(Category.FARMING, Category.HERBLORE, Category.CALCULATOR);
			case POTION_STORAGE:
				return EnumSet.of(Category.HERBLORE, Category.CALCULATOR, Category.BANKED_XP);
			case MIXOLOGY:
				return EnumSet.of(Category.CALCULATOR);
			case HOUSE: // everywhere but where it's about what to do with the bank's own items
				return EnumSet.complementOf(EnumSet.of(Category.FAVOURITES, Category.ALCH, Category.VALUABLE,
					Category.PLACEHOLDERS, Category.BANKED_XP, Category.CALCULATOR));
			default:
				return EnumSet.allOf(Category.class);
		}
	}

	/**
	 * A stored potion as items. Potion storage only keeps a number of doses, so it counts as that many of each size:
	 * the rows look for one particular size (mostly 3 doses).
	 *
	 * @param itemByDose item id for 1, 2, 3 and 4 doses; 0 or less where there is none
	 * @param withdraw the size it's set to withdraw as; when the game doesn't say, the smallest size there is
	 */
	static Map<Integer, Integer> potionItems(int doses, int withdraw, int[] itemByDose)
	{
		Map<Integer, Integer> out = new HashMap<>();
		if (doses <= 0)
		{
			return out;
		}
		if (withdraw < 1 || withdraw > itemByDose.length)
		{
			withdraw = 1;
			while (withdraw < itemByDose.length && itemByDose[withdraw - 1] <= 0)
			{
				withdraw++;
			}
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

	/** Whether the game keeps an amount in potion storage in this player variable (VarPlayerID.POTIONSTORE_...). */
	static boolean isPotionVarp(int id)
	{
		return id >= VarPlayerID.POTIONSTORE_BASE_VAR_1 && id <= VarPlayerID.POTIONSTORE_TORSTOLVIAL
			|| id >= VarPlayerID.POTIONSTORE_BLIGHTED_2RESTORE_POTION && id <= VarPlayerID.POTIONSTORE_CADANTINE_BLOODVIAL
			|| id == VarPlayerID.POTIONSTORE_HUASCAVIAL || id == VarPlayerID.POTIONSTORE_SURGE_POTION
			|| id >= VarPlayerID.POTIONSTORE_ARMADYLBREW_POTION && id <= VarPlayerID.POTIONSTORE_HAEMOSTATIC_POULTICE;
	}

	/** Which pets are in the menagerie: their places in the game's list, from its three numbers of on/off bits. */
	static List<Integer> menageriePets(int[] bits)
	{
		List<Integer> out = new ArrayList<>();
		int[] sizes = {32, 31, 31};
		int first = 0;
		for (int i = 0; i < sizes.length; i++)
		{
			for (int bit = 0; bit < sizes[i]; bit++)
			{
				if ((bits[i] >>> bit & 1) == 1)
				{
					out.add(first + bit);
				}
			}
			first += sizes[i];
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
