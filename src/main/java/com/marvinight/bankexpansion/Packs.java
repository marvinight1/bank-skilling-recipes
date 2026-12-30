package com.marvinight.bankexpansion;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Items that are just a lot of something else: a bale of flax, a feather pack, a crate of raw haddock. No recipe uses
 * them, so they're listed here with what the OSRS Wiki says is inside. They show wherever their contents would.
 */
final class Packs
{
	static final class Pack
	{
		final String content;
		final int contentId;
		final int amount;
		final Category only; // everyday things (runes, arrows) stay in their own tab; null: every skill that uses the contents

		Pack(String content, int contentId, int amount, Category only)
		{
			this.content = content;
			this.contentId = contentId;
			this.amount = amount;
			this.only = only;
		}
	}

	/** Pack (lower case) -> what's in it. */
	static final Map<String, Pack> ALL = new LinkedHashMap<>();

	private static void pack(String name, String content, int contentId, int amount)
	{
		ALL.put(name.toLowerCase(Locale.ROOT), new Pack(content, contentId, amount, null));
	}

	private static void pack(String name, String content, int contentId, int amount, Category only)
	{
		ALL.put(name.toLowerCase(Locale.ROOT), new Pack(content, contentId, amount, only));
	}

	static
	{
		pack("Bale of flax", "Flax", 1779, 25);
		pack("Feather pack", "Feather", 314, 100);
		pack("Broad arrowhead pack", "Broad arrowheads", 11874, 100);
		pack("Unfinished broad bolt pack", "Unfinished broad bolts", 11876, 100);
		pack("Eye of newt pack", "Eye of newt", 221, 100);
		pack("Amylase pack", "Amylase crystal", 12640, 100);
		pack("Barrel of demonic tallow (full)", "Demonic tallow", 30800, 100);
		pack("Giant egg sac(full)", "Red spiders' eggs", 223, 100);
		pack("Empty vial pack", "Vial", 229, 100);
		pack("Water-filled vial pack", "Vial of water", 227, 100);
		pack("Empty bucket pack", "Bucket", 1925, 100);
		pack("Empty jug pack", "Jug", 1935, 100);
		pack("Olive oil pack", "Olive oil(4)", 3422, 100);
		pack("Soft clay pack", "Soft clay", 1761, 100);
		pack("Essence pack", "Pure essence", 7936, 100);
		pack("Compost pack", "Compost", 6032, 100);
		pack("Plant pot pack", "Filled plant pot", 5354, 100);
		pack("Sack pack", "Empty sack", 5418, 100);
		pack("Basket pack", "Basket", 5376, 100);
		pack("Bird snare pack", "Bird snare", 10006, 100);
		pack("Box trap pack", "Box trap", 10008, 100);
		pack("Magic imp box pack", "Magic box", 10025, 100);
		pack("Bait pack", "Fishing bait", 313, 100);
		pack("Sandworms pack", "Sandworms", 13431, 100);
		pack("Shark lure pack", "Shark lure", 30900, 100);
		pack("Fish crate (giant krill)", "Raw giant krill", 32309, 10);
		pack("Fish crate (haddock)", "Raw haddock", 32317, 10);
		pack("Fish crate (yellowfin)", "Raw yellowfin", 32325, 10);
		pack("Fish crate (halibut)", "Raw halibut", 32333, 10);
		pack("Fish crate (bluefin)", "Raw bluefin", 32341, 10);
		pack("Fish crate (marlin)", "Raw marlin", 32349, 10);
		for (int n = 1; n <= 10; n++)
		{
			pack("Potatoes(" + n + ")", "Potato", 1942, n);
			pack("Onions(" + n + ")", "Onion", 1957, n);
			pack("Cabbages(" + n + ")", "Cabbage", 1965, n);
		}
		for (int n = 1; n <= 5; n++)
		{
			pack("Tomatoes(" + n + ")", "Tomato", 1982, n);
			pack("Apples(" + n + ")", "Cooking apple", 1955, n);
			pack("Bananas(" + n + ")", "Banana", 1963, n);
			pack("Oranges(" + n + ")", "Orange", 2108, n);
			pack("Strawberries(" + n + ")", "Strawberry", 5504, n);
		}
		for (String rune : new String[]{"Air", "Water", "Earth", "Fire"})
		{
			pack(rune + " rune pack", rune + " rune", 0, 100, Category.RUNES);
			pack("Tzhaar " + rune.toLowerCase(Locale.ROOT) + " rune pack", rune + " rune", 0, 100, Category.RUNES);
		}
		pack("Mind rune pack", "Mind rune", 0, 100, Category.RUNES);
		pack("Chaos rune pack", "Chaos rune", 0, 100, Category.RUNES);
		pack("Elemental rune pack", "Air rune", 0, 100, Category.RUNES); // and water, earth and fire
		pack("Catalytic rune pack", "Chaos rune", 0, 50, Category.RUNES); // and death and blood
		pack("Adamant arrow pack", "Adamant arrow", 890, 50, Category.AMMO);
		pack("Rune arrow pack", "Rune arrow", 892, 50, Category.AMMO);
		pack("Bone bolt pack", "Bone bolts", 8882, 100, Category.AMMO);
	}

	static Pack of(String name)
	{
		return ALL.get(name.toLowerCase(Locale.ROOT));
	}

	private static final Map<String, Boolean> BELONGS = new ConcurrentHashMap<>();

	/** Does the pack go in this tab? A skill's tab takes it if it shows what's inside. */
	static boolean belongs(Pack pack, Category tab)
	{
		if (pack.only != null)
		{
			return pack.only == tab;
		}
		if (tab.skill == null && tab != Category.HERBLORE && tab != Category.FARMING)
		{
			return false;
		}
		String key = tab + "|" + pack.content;
		Boolean known = BELONGS.get(key);
		if (known == null)
		{
			known = !SectionBuilder.build(tab, java.util.Collections.singletonList(
				new SectionBuilder.BankItem(1, pack.content, false, null))).itemIds.isEmpty();
			BELONGS.put(key, known);
		}
		return known;
	}

	/** What your packs hold for a sum: item id -> amount. Packs the sum already works with as items (bales) are left out. */
	static Map<Integer, Integer> contents(List<SectionBuilder.BankItem> items, Set<Integer> countedItself)
	{
		Map<Integer, Integer> out = new HashMap<>();
		for (SectionBuilder.BankItem it : items)
		{
			Pack p = of(it.name);
			if (p != null && p.contentId > 0 && it.quantity > 0 && !countedItself.contains(it.realId))
			{
				long all = (long) it.quantity * p.amount + out.getOrDefault(p.contentId, 0);
				out.put(p.contentId, (int) Math.min(all, Integer.MAX_VALUE));
			}
		}
		return out;
	}

	private Packs()
	{
	}
}
