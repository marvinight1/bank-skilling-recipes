package com.marvinight.bankexpansion;

enum Category
{
	GEAR("Gear"),
	PRAYER("Prayer"),
	WEIGHT("Weight"),
	AMMO("Ammo"),
	POTIONS("Potions"),
	FOOD("Food"),
	RUNES("Runes"),
	TELEPORTS("Teleports"),
	JEWELLERY("Jewellery"),
	HERBLORE("Herblore"),
	FARMING("Farming"),
	SKILLING("Skilling gear"),
	COSMETIC("Cosmetic");
	final String label;

	Category(String label)
	{
		this.label = label;
	}

	/** Name of the virtual bank tag this category is shown as. */
	String tag()
	{
		return "bwe-" + name().toLowerCase();
	}
}
