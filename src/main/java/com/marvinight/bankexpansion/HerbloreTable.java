package com.marvinight.bankexpansion;

import java.util.Arrays;
import java.util.List;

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
		"Vial of water", "Vial", "Pestle and mortar", "Herb sack", "Open herb sack", "Bird nest", "Unicorn horn", "Chocolate bar",
		"Desert goat horn", "Goat horn dust", "Blue dragon scale", "Crystal dust", "Lava scale", "Lava scale shard",
		"Zulrah's scales", "Nail beast nails", "Amylase crystal", "Potato cactus", "Wine of zamorak", "Jangerberries",
		"Eye of newt", "Unicorn horn dust", "Limpwurt root", "Red spiders' eggs", "Chocolate dust", "Snape grass",
		"White berries", "Crushed nest", "Toad's legs", "Mort myre fungus", "Aldarium", "Dragon scale dust",
		"Elkhorn coral", "Pillar coral", "Umbral coral"
	);

	private HerbloreTable()
	{
	}
}
