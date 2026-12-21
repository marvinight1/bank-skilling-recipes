package com.marvinight.bankexpansion;

enum Category
{
	GEAR("Gear"),
	POTIONS("Potions"),
	HERBLORE("Herblore"),
	JEWELLERY("Jewellery"),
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
