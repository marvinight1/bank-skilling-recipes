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
	// Skilling: one tab per skill, built from the OSRS Wiki's recipes, outfits and tools
	AGILITY("Agility", "Skilling", "Agility"),
	CONSTRUCTION("Construction", "Skilling", "Construction"),
	COOKING("Cooking", "Skilling", "Cooking"),
	CRAFTING("Crafting", "Skilling", "Crafting"),
	FARMING("Farming", "Skilling"),
	FIREMAKING("Firemaking", "Skilling", "Firemaking"),
	FISHING("Fishing", "Skilling", "Fishing"),
	FLETCHING("Fletching", "Skilling", "Fletching"),
	HERBLORE("Herblore", "Skilling"),
	HUNTER("Hunter", "Skilling", "Hunter"),
	MAGIC_SKILL("Magic (enchant)", "Skilling", "Magic"),
	MINING("Mining", "Skilling", "Mining"),
	RUNECRAFT("Runecraft", "Skilling", "Runecraft"),
	SAILING("Sailing", "Skilling", "Sailing"),
	SLAYER("Slayer", "Skilling", "Slayer"),
	SMITHING("Smithing", "Skilling", "Smithing"),
	THIEVING("Thieving", "Skilling", "Thieving"),
	WOODCUTTING("Woodcutting", "Skilling", "Woodcutting"),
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
	final String skill; // wiki skill name for the generic skill tabs, null otherwise

	Category(String label, String group)
	{
		this(label, group, null);
	}

	Category(String label, String group, String skill)
	{
		this.label = label;
		this.group = group;
		this.skill = skill;
	}

	/** Name of the virtual bank tag this category is shown as. */
	String tag()
	{
		return "bwe-" + name().toLowerCase();
	}
}
