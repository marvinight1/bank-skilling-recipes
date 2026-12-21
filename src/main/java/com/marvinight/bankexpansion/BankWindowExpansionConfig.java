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
	String BIS_BOSS = "bisBoss";

	@ConfigSection(
		name = "Tabs",
		description = "Choose which tabs appear beside the bank",
		position = 0
	)
	String tabsSection = "tabs";

	@ConfigItem(
		keyName = "tab_melee",
		name = "Melee",
		description = "Best-in-slot melee set (attack, then defence) from your bank, then more options",
		position = 1,
		section = tabsSection
	)
	default boolean tabMelee()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_ranged",
		name = "Ranged",
		description = "Best-in-slot ranged set (attack, then defence) from your bank, then more options",
		position = 2,
		section = tabsSection
	)
	default boolean tabRanged()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_magic",
		name = "Magic",
		description = "Best-in-slot magic set (attack, then defence) from your bank, then more options",
		position = 3,
		section = tabsSection
	)
	default boolean tabMagic()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_bis",
		name = "Boss BiS",
		description = "Pick a boss: the OSRS Wiki's recommended gear for it, showing what you own, best first",
		position = 4,
		section = tabsSection
	)
	default boolean tabBossBis()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_prayer",
		name = "Prayer",
		description = "Prayer bonus gear, bones and ashes, prayer supplies",
		position = 5,
		section = tabsSection
	)
	default boolean tabPrayer()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_ammo",
		name = "Ammo",
		description = "Arrows, bolts, darts and thrown weapons, strongest first",
		position = 6,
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
		position = 7,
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
		position = 8,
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
		position = 9,
		section = tabsSection
	)
	default boolean tabRunes()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_weight",
		name = "Weight",
		description = "Weight-reducing gear, lightest first",
		position = 10,
		section = tabsSection
	)
	default boolean tabWeight()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_skills",
		name = "Skills",
		description = "One bar per skill: outfits as rows, then special items, tools and materials (OSRS Wiki)",
		position = 11,
		section = tabsSection
	)
	default boolean tabSkills()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_herblore",
		name = "Herblore",
		description = "One row per herb: seed, grimy, clean, unf, secondary, potion",
		position = 12,
		section = tabsSection
	)
	default boolean tabHerblore()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_farming",
		name = "Farming",
		description = "Seeds by patch type, saplings, compost and tools",
		position = 13,
		section = tabsSection
	)
	default boolean tabFarming()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_teleports",
		name = "Teleports",
		description = "Teleport tablets, scrolls and other teleport items (OSRS Wiki)",
		position = 14,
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
		position = 15,
		section = tabsSection
	)
	default boolean tabJewellery()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_poh",
		name = "POH storage",
		description = "Everything your POH costume room can store, one row per set (OSRS Wiki)",
		position = 16,
		section = tabsSection
	)
	default boolean tabPoh()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_cosmetic",
		name = "Cosmetic",
		description = "Gear with no stats that isn't skilling gear: party hats, masks, costumes",
		position = 17,
		section = tabsSection
	)
	default boolean tabCosmetic()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_quest",
		name = "Quest items",
		description = "Quest items (OSRS Wiki)",
		position = 18,
		section = tabsSection
	)
	default boolean tabQuest()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_clues",
		name = "Clues",
		description = "Clue scrolls, caskets and Treasure Trails rewards (OSRS Wiki)",
		position = 19,
		section = tabsSection
	)
	default boolean tabClues()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_untradeable",
		name = "Untradeables",
		description = "Untradeable gear and items",
		position = 20,
		section = tabsSection
	)
	default boolean tabUntradeable()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_alch",
		name = "Alchables",
		description = "Items worth more alched than sold, best total profit first",
		position = 21,
		section = tabsSection
	)
	default boolean tabAlch()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_valuable",
		name = "Most valuable",
		description = "Your most valuable stacks",
		position = 22,
		section = tabsSection
	)
	default boolean tabValuable()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_placeholders",
		name = "Placeholders",
		description = "Empty placeholders, to clean up your bank",
		position = 23,
		section = tabsSection
	)
	default boolean tabPlaceholders()
	{
		return true;
	}

	@Range(min = 1, max = 8)
	@ConfigItem(
		keyName = "gearPerSlot",
		name = "Options per slot",
		description = "Melee, Ranged and Magic show this many more options per slot after the best-in-slot sets,<br>" +
			"up to one row (8). Everything else goes under 'Lower tier'.",
		position = 50
	)
	default int gearPerSlot()
	{
		return 5;
	}

	@ConfigItem(
		keyName = "alchFireRunes",
		name = "Alch: include fire runes",
		description = "Alchables counts the nature rune at its GE price (OSRS Wiki real-time prices).<br>" +
			"Turn this on to also count 5 fire runes per cast, if you don't alch with a fire staff.",
		position = 51
	)
	default boolean alchFireRunes()
	{
		return false;
	}

	@ConfigItem(keyName = BIS_BOSS, name = "", description = "", hidden = true)
	default String bisBoss()
	{
		return "";
	}
}
