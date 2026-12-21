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
		description = "Magic, Ranged and Melee gear by slot, best first",
		position = 1,
		section = tabsSection
	)
	default boolean tabGear()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_potions",
		name = "Potions",
		description = "One row per potion, doses 4 to 1",
		position = 2,
		section = tabsSection
	)
	default boolean tabPotions()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_herblore",
		name = "Herblore",
		description = "One row per herb: seed, grimy, clean, unf, secondary, potion",
		position = 3,
		section = tabsSection
	)
	default boolean tabHerblore()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_jewellery",
		name = "Jewellery",
		description = "Teleport jewellery by charges, then amulets, rings and bracelets",
		position = 4,
		section = tabsSection
	)
	default boolean tabJewellery()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_cosmetic",
		name = "Cosmetic",
		description = "Gear with no stats: party hats, masks, costumes, outfits",
		position = 5,
		section = tabsSection
	)
	default boolean tabCosmetic()
	{
		return true;
	}

	@Range(min = 1, max = 16)
	@ConfigItem(
		keyName = "gearPerSlot",
		name = "Best gear per slot",
		description = "Gear shows this many of your best items per slot for each style.<br>" +
			"Everything else goes under the 'Lower tier' bar at the bottom.",
		position = 10
	)
	default int gearPerSlot()
	{
		return 4;
	}
}
