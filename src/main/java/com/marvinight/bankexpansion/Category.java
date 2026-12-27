package com.marvinight.bankexpansion;

enum Category
{
	// Rows and items starred in the other tabs
	FAVOURITES("Favourites", "Favourites"),
	// Combat
	MELEE("Melee", "Combat"),
	RANGED("Ranged", "Combat"),
	MAGIC("Magic", "Combat"),
	BIS("Boss BiS", "Combat"),
	PRAYER("Prayer", "Combat"),
	AMMO("Ammo", "Combat"),
	POTIONS("Supplies", "Combat"),
	FOOD("Food", "Combat"),
	RUNES("Runes", "Combat"),
	WEIGHT("Weight", "Combat"),
	// Skilling: one tab per skill, built from the OSRS Wiki's recipes, outfits and tools
	MINIGAMES("Minigames", "Skilling"),
	AGILITY("Agility", "Skilling", "Agility"),
	CONSTRUCTION("Construction", "Skilling", "Construction"),
	COOKING("Cooking", "Skilling", "Cooking"),
	CRAFTING("Crafting", "Skilling", "Crafting"),
	FARMING("Farming", "Skilling"),
	FIREMAKING("Firemaking", "Skilling", "Firemaking"),
	FISHING("Fishing", "Skilling", "Fishing"),
	FLETCHING("Fletching", "Skilling", "Fletching"),
	HERBLORE("Herblore", "Skilling"),
	// Experimental: Herblore that also counts potion storage. Shares Herblore's settings, hidden rows and order.
	HERBLORE_BETA("Herblore (beta)", "Skilling"),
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
	QUEST("Quest rewards", "Storage"),
	CLUES("Clues", "Storage"),
	UNTRADEABLE("Untradeables", "Storage"),
	PLACEHOLDERS("Placeholders", "Storage"),
	// Money
	ALCH("Alchables", "Money"),
	VALUABLE("Most valuable", "Money"),
	// Linked to the Banked Experience plugin's sidebar: its selected skill, as process rows
	BANKED_XP("Link Banked XP", "Banked Experience");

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

	/** Config key of the tab's "Show tab" switch. */
	String configKey()
	{
		return "tab_" + (this == MAGIC_SKILL ? "magicenchant" : name().toLowerCase());
	}

	/** The tab whose settings (bars, hidden rows, order, added items) this tab uses: its own, but for the beta tab. */
	Category settings()
	{
		return this == HERBLORE_BETA ? HERBLORE : this;
	}

	/** Lower-case name in this tab's settings keys. */
	String settingsName()
	{
		return settings().name().toLowerCase();
	}

	/** Name of the virtual bank tag this category is shown as. */
	String tag()
	{
		return "bwe-" + settingsName();
	}
}
