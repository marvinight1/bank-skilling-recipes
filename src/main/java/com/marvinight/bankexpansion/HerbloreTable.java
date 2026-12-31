package com.marvinight.bankexpansion;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The herbs and their item names (seed, grimy, clean, unfinished potion). What each herb makes comes from the OSRS
 * Wiki's Herblore recipes (SectionBuilder.herbRecipes); this table only knows the herbs and their chain.
 */
final class HerbloreTable
{
	static final class Herb
	{
		final String seed;
		final String grimy;
		final String clean;
		final String unf;

		Herb(String seed, String grimy, String clean, String unf)
		{
			this.seed = seed;
			this.grimy = grimy;
			this.clean = clean;
			this.unf = unf;
		}
	}

	private static Herb herb(String name, String seed)
	{
		// "Ranarr weed" -> "Grimy ranarr weed", "Ranarr potion (unf)"; seed and unf names don't always follow the herb name
		String lower = name.substring(0, 1).toLowerCase() + name.substring(1);
		String unfBase = name.replace(" weed", "").replace(" leaf", "");
		if (name.equals("Dwarf weed"))
		{
			unfBase = "Dwarf weed";
		}
		return new Herb(seed, "Grimy " + lower, name, unfBase + " potion (unf)");
	}

	static final List<Herb> HERBS = Arrays.asList(
		herb("Guam leaf", "Guam seed"),
		herb("Marrentill", "Marrentill seed"),
		herb("Tarromin", "Tarromin seed"),
		herb("Harralander", "Harralander seed"),
		herb("Ranarr weed", "Ranarr seed"),
		herb("Toadflax", "Toadflax seed"),
		herb("Irit leaf", "Irit seed"),
		herb("Avantoe", "Avantoe seed"),
		herb("Kwuarm", "Kwuarm seed"),
		herb("Huasca", "Huasca seed"),
		herb("Snapdragon", "Snapdragon seed"),
		herb("Cadantine", "Cadantine seed"),
		herb("Lantadyme", "Lantadyme seed"),
		herb("Dwarf weed", "Dwarf weed seed"),
		herb("Torstol", "Torstol seed")
	);

	/** Other herblore supplies shown under their own bar, after the herb rows. */
	static final List<String> SUPPLIES = Arrays.asList(
		"Vial of water", "Vial", "Pestle and mortar", "Herb sack", "Open herb sack", "Goat horn dust", "Crystal dust",
		"Lava scale shard", "Nightshade",
		"Zulrah's scales", "Nail beast nails", "Amylase crystal", "Potato cactus", "Wine of zamorak", "Jangerberries",
		"Eye of newt", "Unicorn horn dust", "Limpwurt root", "Red spiders' eggs", "Chocolate dust", "Snape grass",
		"White berries", "Crushed nest", "Toad's legs", "Mort myre fungus", "Aldarium", "Dragon scale dust",
		"Elkhorn coral", "Pillar coral", "Umbral coral"
	);

	/** Ingredient -> the raw items it's made from (OSRS Wiki), the one closest to it first. */
	static final Map<String, List<String>> RAW = new LinkedHashMap<>();

	private static void raw(String ingredient, String... raws)
	{
		RAW.put(ingredient, Arrays.asList(raws));
	}

	static
	{
		raw("Unicorn horn dust", "Unicorn horn");
		raw("Chocolate dust", "Chocolate bar");
		raw("Goat horn dust", "Goat horn");
		raw("Crushed nest", "Bird nest");
		raw("Kebbit teeth dust", "Kebbit teeth");
		raw("Dragon scale dust", "Blue dragon scale");
		raw("Nihil dust", "Nihil shard");
		raw("Coconut milk", "Half coconut", "Coconut");
		raw("Crystal dust", "Crystal shard");
		raw("Lava scale shard", "Lava scale");
		raw("Crushed superior dragon bones", "Superior dragon bones");
		raw("Amylase crystal", "Amylase pack");
		raw("Crab paste", "Red crab", "Blue crab");
		raw("Rainbow crab paste", "Rainbow crab");
		raw("Squid paste", "Raw swordtip squid", "Raw jumbo squid");
		raw("Haddock eye", "Raw haddock");
		raw("Yellow fin", "Raw yellowfin");
		raw("Marlin scales", "Raw marlin");
		raw("Roe", "Leaping trout", "Leaping salmon");
		raw("Caviar", "Leaping sturgeon");
	}

	/** How many an item gives when ground, or 0 if that's uncertain (a fish may give nothing when cut). */
	static int yield(String raw)
	{
		return raw.equals("Crystal shard") ? 10 : raw.startsWith("Leaping ") || raw.startsWith("Raw ") && !raw.endsWith(" squid") ? 0 : 1;
	}

	/** Fish and crabs are food first: having some doesn't bring up the potions they could go in. */
	static boolean isFood(String raw)
	{
		return raw.startsWith("Raw ") || raw.startsWith("Leaping ") || raw.endsWith(" crab");
	}

	private HerbloreTable()
	{
	}
}
