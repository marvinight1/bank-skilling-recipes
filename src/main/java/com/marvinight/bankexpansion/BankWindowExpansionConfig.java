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
		description = "Best-in-slot melee set (attack, then defence) from your bank, then more options by slot",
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
		description = "Best-in-slot ranged set (attack, then defence) from your bank, then more options by slot",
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
		description = "Best-in-slot magic set (attack, then defence) from your bank, then more options by slot",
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
		description = "Everything you can eat, most healing first",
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
		keyName = "tab_agility",
		name = "Agility",
		description = "Agility: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 11,
		section = tabsSection
	)
	default boolean tabAgility()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_construction",
		name = "Construction",
		description = "Construction: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 12,
		section = tabsSection
	)
	default boolean tabConstruction()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_cooking",
		name = "Cooking",
		description = "Cooking: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 13,
		section = tabsSection
	)
	default boolean tabCooking()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_crafting",
		name = "Crafting",
		description = "Crafting: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 14,
		section = tabsSection
	)
	default boolean tabCrafting()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_farming",
		name = "Farming",
		description = "Seeds by patch type, saplings, compost and tools",
		position = 15,
		section = tabsSection
	)
	default boolean tabFarming()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_firemaking",
		name = "Firemaking",
		description = "Firemaking: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 16,
		section = tabsSection
	)
	default boolean tabFiremaking()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_fishing",
		name = "Fishing",
		description = "Fishing: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 17,
		section = tabsSection
	)
	default boolean tabFishing()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_fletching",
		name = "Fletching",
		description = "Fletching: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 18,
		section = tabsSection
	)
	default boolean tabFletching()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_herblore",
		name = "Herblore",
		description = "One row per herb: seed, grimy, clean, unf, secondary, potion",
		position = 19,
		section = tabsSection
	)
	default boolean tabHerblore()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_hunter",
		name = "Hunter",
		description = "Hunter: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 20,
		section = tabsSection
	)
	default boolean tabHunter()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_magicenchant",
		name = "Magic (enchant)",
		description = "Enchanting and other Magic recipes: materials, then product",
		position = 21,
		section = tabsSection
	)
	default boolean tabMagicEnchant()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_mining",
		name = "Mining",
		description = "Mining: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 22,
		section = tabsSection
	)
	default boolean tabMining()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_runecraft",
		name = "Runecraft",
		description = "Runecraft: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 23,
		section = tabsSection
	)
	default boolean tabRunecraft()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_sailing",
		name = "Sailing",
		description = "Sailing: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 24,
		section = tabsSection
	)
	default boolean tabSailing()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_slayer",
		name = "Slayer",
		description = "Slayer: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 25,
		section = tabsSection
	)
	default boolean tabSlayer()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_smithing",
		name = "Smithing",
		description = "Smithing: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 26,
		section = tabsSection
	)
	default boolean tabSmithing()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_thieving",
		name = "Thieving",
		description = "Thieving: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 27,
		section = tabsSection
	)
	default boolean tabThieving()
	{
		return false;
	}

	@ConfigItem(
		keyName = "tab_woodcutting",
		name = "Woodcutting",
		description = "Woodcutting: outfit, tools, then one row per recipe (materials, then product) or resources (OSRS Wiki)",
		position = 28,
		section = tabsSection
	)
	default boolean tabWoodcutting()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_teleports",
		name = "Teleports",
		description = "Teleport tablets, scrolls and other teleport items (OSRS Wiki)",
		position = 29,
		section = tabsSection
	)
	default boolean tabTeleports()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tab_jewellery",
		name = "Jewellery",
		description = "Unenchanted jewellery, then enchanted: teleport jewellery by charges, then the rest",
		position = 30,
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
		position = 31,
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
		position = 32,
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
		position = 33,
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
		position = 34,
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
		position = 35,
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
		position = 36,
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
		position = 37,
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
		position = 38,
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
		position = 80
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
		position = 81
	)
	default boolean alchFireRunes()
	{
		return false;
	}

	@ConfigItem(
		keyName = "hideQuestRecipes",
		name = "Skill tabs: hide quest items",
		description = "Leave untradeable quest items out of the skill tabs.",
		position = 82
	)
	default boolean hideQuestRecipes()
	{
		return true;
	}

	@ConfigItem(
		keyName = "herbloreGhosts",
		name = "Herblore: show missing items",
		description = "In the Herblore tab, show items you don't have as a faded icon with a red cross.",
		position = 83
	)
	default boolean herbloreGhosts()
	{
		return true;
	}

	@ConfigItem(keyName = BIS_BOSS, name = "", description = "", hidden = true)
	default String bisBoss()
	{
		return "";
	}
}
