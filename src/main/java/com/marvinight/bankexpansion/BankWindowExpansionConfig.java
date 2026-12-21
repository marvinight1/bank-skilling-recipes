package com.marvinight.bankexpansion;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup(BankWindowExpansionConfig.GROUP)
public interface BankWindowExpansionConfig extends Config
{
	String GROUP = "bankwindowexpansion";

	@ConfigSection(
		name = "Tabs",
		description = "Choose which tabs appear beside the bank",
		position = 0
	)
	String tabsSection = "tabs";

	@ConfigItem(
		keyName = "tab_gear",
		name = "Gear",
		description = "Magic, Ranged and Melee: best for attack, then best for defence, by slot",
		position = 1,
		section = tabsSection
	)
	default boolean tabGear()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_prayer",
		name = "Prayer",
		description = "Prayer bonus gear, bones and ashes, prayer supplies",
		position = 3,
		section = tabsSection
	)
	default boolean tabPrayer()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_weight",
		name = "Weight",
		description = "Weight-reducing gear, lightest first",
		position = 4,
		section = tabsSection
	)
	default boolean tabWeight()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_ammo",
		name = "Ammo",
		description = "Arrows, bolts, darts and thrown weapons, strongest first",
		position = 5,
		section = tabsSection
	)
	default boolean tabAmmo()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_potions",
		name = "Potions",
		description = "One row per potion, doses 4 to 1",
		position = 6,
		section = tabsSection
	)
	default boolean tabPotions()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_food",
		name = "Food",
		description = "Everything you can eat",
		position = 7,
		section = tabsSection
	)
	default boolean tabFood()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_runes",
		name = "Runes",
		description = "Elemental and combination runes, catalytic runes, rune pouches",
		position = 8,
		section = tabsSection
	)
	default boolean tabRunes()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_teleports",
		name = "Teleports",
		description = "Teleport tablets, scrolls and other teleport items",
		position = 9,
		section = tabsSection
	)
	default boolean tabTeleports()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_jewellery",
		name = "Jewellery",
		description = "Teleport jewellery by charges, then amulets, rings and bracelets",
		position = 10,
		section = tabsSection
	)
	default boolean tabJewellery()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_herblore",
		name = "Herblore",
		description = "One row per herb: seed, grimy, clean, unf, secondary, potion",
		position = 11,
		section = tabsSection
	)
	default boolean tabHerblore()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_farming",
		name = "Farming",
		description = "Seeds, saplings, compost and farming tools",
		position = 12,
		section = tabsSection
	)
	default boolean tabFarming()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_skilling",
		name = "Skilling gear",
		description = "Skilling outfits, graceful, skillcapes and other skilling equipment (OSRS Wiki list)",
		position = 13,
		section = tabsSection
	)
	default boolean tabSkilling()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_cosmetic",
		name = "Cosmetic",
		description = "Gear with no stats that isn't skilling gear: party hats, masks, costumes",
		position = 14,
		section = tabsSection
	)
	default boolean tabCosmetic()
	{
		return true;
	}

	@Range(min = 1, max = 8)
	@ConfigItem(
		keyName = "gearPerSlot",
		name = "Best gear per slot",
		description = "Gear shows this many of your best items per slot, for attack and for defence in each style, up to one row (8).<br>" +
			"Everything else goes under the 'Lower tier' bar at the bottom.",
		position = 20
	)
	default int gearPerSlot()
	{
		return 5;
	}
}
