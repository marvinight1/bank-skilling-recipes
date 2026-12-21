package com.marvinight.bankexpansion;

enum Category
{
	// Combat
	MELEE("Melee", "Combat"),
	RANGED("Ranged", "Combat"),
	MAGIC("Magic", "Combat"),
	BIS("Boss BiS", "Combat"),
	PRAYER("Prayer", "Combat"),
	AMMO("Ammo", "Combat"),
	POTIONS("Potions", "Combat"),
	FOOD("Food", "Combat"),
	RUNES("Runes", "Combat"),
	WEIGHT("Weight", "Combat"),
	// Skilling
	SKILLS("Skills", "Skilling"),
	HERBLORE("Herblore", "Skilling"),
	FARMING("Farming", "Skilling"),
	// Travel
	TELEPORTS("Teleports", "Travel"),
	JEWELLERY("Jewellery", "Travel"),
	// Storage
	POH("POH storage", "Storage"),
	COSMETIC("Cosmetic", "Storage"),
	QUEST("Quest items", "Storage"),
	CLUES("Clues", "Storage"),
	UNTRADEABLE("Untradeables", "Storage"),
	// Money
	ALCH("Alchables", "Money"),
	VALUABLE("Most valuable", "Money"),
	PLACEHOLDERS("Placeholders", "Money");

	final String label;
	final String group;

	Category(String label, String group)
	{
		this.label = label;
		this.group = group;
	}

	/** Name of the virtual bank tag this category is shown as. */
	String tag()
	{
		return "bwe-" + name().toLowerCase();
	}
}
