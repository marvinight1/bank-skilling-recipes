package com.marvinight.bankexpansion;

import java.util.Arrays;
import java.util.List;

/**
 * Herblore recipes by item name (matched case-insensitively against bank items, so no item ID lists are needed).
 * Each herb gets one row in the bank: seed, grimy, clean, unfinished potion, then secondary and finished potion.
 * Herbs with more than one common recipe get an extra row with just the secondary and potion.
 */
final class HerbloreTable
{
	static final class Recipe
	{
		final String secondary;
		final String potion; // without the dose, e.g. "Prayer potion"

		Recipe(String secondary, String potion)
		{
			this.secondary = secondary;
			this.potion = potion;
		}
	}

	static final class Herb
	{
		final String seed;
		final String grimy;
		final String clean;
		final String unf;
		final List<Recipe> recipes;

		Herb(String seed, String grimy, String clean, String unf, Recipe... recipes)
		{
			this.seed = seed;
			this.grimy = grimy;
			this.clean = clean;
			this.unf = unf;
			this.recipes = Arrays.asList(recipes);
		}
	}

	private static Herb herb(String name, String seed, Recipe... recipes)
	{
		// "Ranarr weed" -> "Grimy ranarr weed", "Ranarr potion (unf)"; seed and unf names don't always follow the herb name
		String lower = name.substring(0, 1).toLowerCase() + name.substring(1);
		String unfBase = name.replace(" weed", "").replace(" leaf", "");
		if (name.equals("Dwarf weed"))
		{
			unfBase = "Dwarf weed";
		}
		return new Herb(seed, "Grimy " + lower, name, unfBase + " potion (unf)", recipes);
	}

	private static Recipe r(String secondary, String potion)
	{
		return new Recipe(secondary, potion);
	}

	static final List<Herb> HERBS = Arrays.asList(
		herb("Guam leaf", "Guam seed", r("Eye of newt", "Attack potion")),
		herb("Marrentill", "Marrentill seed", r("Unicorn horn dust", "Antipoison")),
		herb("Tarromin", "Tarromin seed", r("Limpwurt root", "Strength potion")),
		herb("Harralander", "Harralander seed", r("Red spiders' eggs", "Restore potion"), r("Chocolate dust", "Energy potion")),
		herb("Ranarr weed", "Ranarr seed", r("Snape grass", "Prayer potion"), r("White berries", "Defence potion")),
		herb("Toadflax", "Toadflax seed", r("Crushed nest", "Saradomin brew"), r("Toad's legs", "Agility potion")),
		herb("Irit leaf", "Irit seed", r("Eye of newt", "Super attack"), r("Unicorn horn dust", "Superantipoison")),
		herb("Avantoe", "Avantoe seed", r("Mort myre fungus", "Super energy"), r("Snape grass", "Fishing potion")),
		herb("Kwuarm", "Kwuarm seed", r("Limpwurt root", "Super strength")),
		herb("Huasca", "Huasca seed", r("Aldarium", "Prayer regeneration potion")),
		herb("Snapdragon", "Snapdragon seed", r("Red spiders' eggs", "Super restore")),
		herb("Cadantine", "Cadantine seed", r("White berries", "Super defence")),
		herb("Lantadyme", "Lantadyme seed", r("Dragon scale dust", "Antifire potion"), r("Potato cactus", "Magic potion")),
		herb("Dwarf weed", "Dwarf weed seed", r("Wine of zamorak", "Ranging potion")),
		herb("Torstol", "Torstol seed", r("Jangerberries", "Zamorak brew"))
	);

	/** Other herblore supplies shown under their own bar, after the herb rows. */
	static final List<String> SUPPLIES = Arrays.asList(
		"Vial of water", "Vial", "Pestle and mortar", "Herb sack", "Bird nest", "Unicorn horn", "Chocolate bar",
		"Desert goat horn", "Goat horn dust", "Blue dragon scale", "Crystal dust", "Lava scale", "Lava scale shard",
		"Zulrah's scales", "Nail beast nails", "Amylase crystal", "Potato cactus", "Wine of zamorak", "Jangerberries",
		"Eye of newt", "Unicorn horn dust", "Limpwurt root", "Red spiders' eggs", "Chocolate dust", "Snape grass",
		"White berries", "Crushed nest", "Toad's legs", "Mort myre fungus", "Aldarium", "Dragon scale dust"
	);

	private HerbloreTable()
	{
	}
}
