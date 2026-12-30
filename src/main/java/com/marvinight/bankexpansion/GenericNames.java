package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The wiki's gear tables and emote clue lists often name a kind of item ("God blessing", "Team cape", "Ardougne
 * cloak") instead of an item. This maps those page names to the real items, best or most usual first.
 */
final class GenericNames
{
	private static final Map<String, List<String>> ITEMS = new HashMap<>();
	private static final List<String> GODS = Arrays.asList("Saradomin", "Guthix", "Zamorak", "Armadyl", "Bandos", "Ancient");
	private static final List<String> BROTHERS_MELEE = Arrays.asList("Dharok's", "Torag's", "Verac's", "Guthan's");

	private static List<String> each(List<String> starts, String... ends)
	{
		List<String> out = new ArrayList<>();
		for (String end : ends)
		{
			for (String start : starts)
			{
				out.add(start + end);
			}
		}
		return out;
	}

	@SafeVarargs
	private static List<String> all(List<String>... lists)
	{
		List<String> out = new ArrayList<>();
		for (List<String> l : lists)
		{
			out.addAll(l);
		}
		return out;
	}

	private static void put(List<String> items, String... names)
	{
		for (String n : names)
		{
			ITEMS.put(n.toLowerCase(Locale.ROOT), items);
		}
	}

	static
	{
		put(Arrays.asList("Holy blessing", "Unholy blessing", "Peaceful blessing", "Honourable blessing", "War blessing",
			"Ancient blessing"), "God blessing", "God blessings", "Blessing");
		put(each(GODS, " d'hide body"), "Blessed body", "Blessed d'hide body", "Blessed dragonhide body");
		put(each(GODS, " chaps"), "Blessed chaps", "Blessed d'hide chaps", "Blessed dragonhide chaps");
		put(each(GODS, " d'hide boots"), "Blessed boots", "Blessed d'hide boots");
		put(each(GODS, " coif"), "Blessed coif", "Blessed d'hide coif");
		put(each(GODS, " bracers"), "Blessed vambraces", "Blessed bracers");
		put(each(GODS, " d'hide shield"), "Blessed shield", "Blessed d'hide shield");
		put(each(GODS, " mitre"), "Mitre");
		put(each(GODS, " stole"), "Stole");
		put(each(GODS, " crozier"), "Crozier");
		put(each(GODS, " cloak"), "Vestment cloak");
		put(each(GODS, " robe top"), "Vestment robe top");
		put(each(GODS, " robe legs"), "Vestment robe legs");
		List<String> imbued = Arrays.asList("Imbued Saradomin cape", "Imbued Guthix cape", "Imbued Zamorak cape",
			"Imbued ancient cape", "Imbued Saradomin max cape", "Imbued Guthix max cape", "Imbued Zamorak max cape",
			"Imbued ancient max cape");
		put(imbued, "God capes#Imbuing", "Imbued god cape", "Imbued god capes");
		put(all(imbued, Arrays.asList("Saradomin cape", "Guthix cape", "Zamorak cape")), "God cape", "God capes");
		put(Arrays.asList("Holy book", "Unholy book", "Book of Balance", "Book of Law", "Book of War", "Book of Darkness"),
			"God book");
		put(each(GODS, " halo"), "Halo", "Halos");
		put(Arrays.asList("Armadyl godsword", "Bandos godsword", "Saradomin godsword", "Zamorak godsword",
			"Ancient godsword"), "Godsword");

		List<String> skills = Arrays.asList("Attack", "Strength", "Defence", "Ranging", "Prayer", "Magic", "Runecraft",
			"Hitpoints", "Agility", "Herblore", "Thieving", "Crafting", "Fletching", "Slayer", "Hunter", "Mining", "Smithing",
			"Fishing", "Cooking", "Firemaking", "Woodcut.", "Farming", "Construct.", "Sailing");
		List<String> untrimmed = new ArrayList<>(each(skills, " cape"));
		untrimmed.add("Woodcutting cape");
		put(all(each(skills, " cape(t)"), untrimmed), "Cape of Accomplishment (t)", "Cape of Accomplishment",
			"Cape of Accomplishment#Equipment bonuses");

		put(each(Arrays.asList("Wood", "Jungle", "Desert", "Polar"), " camo top"), "Hunter camo top");
		put(each(Arrays.asList("Wood", "Jungle", "Desert", "Polar"), " camo legs"), "Hunter camo legs");
		put(Arrays.asList("Dragon knife", "Rune knife", "Adamant knife", "Mithril knife", "Black knife", "Steel knife",
			"Iron knife", "Bronze knife"), "Throwing knife");
		put(Arrays.asList("Toxic blowpipe", "Blazing blowpipe"), "Blowpipe");
		put(Arrays.asList("Black d'hide shield", "Red d'hide shield", "Blue d'hide shield", "Green d'hide shield"),
			"Dragonhide shield");

		List<String> helms = each(BROTHERS_MELEE, " helm");
		List<String> bodies = Arrays.asList("Dharok's platebody", "Torag's platebody", "Verac's brassard",
			"Guthan's platebody");
		List<String> legs = Arrays.asList("Dharok's platelegs", "Torag's platelegs", "Verac's plateskirt",
			"Guthan's chainskirt");
		put(helms, "Barrows helm");
		put(bodies, "Barrows body", "Barrows chestplate", "Barrows top", "Barrows platebody");
		put(legs, "Barrows legs", "Barrows platelegs");

		// Emote clue (STASH) kinds
		List<String> team = new ArrayList<>();
		for (int n = 1; n <= 50; n++)
		{
			team.add("Team-" + n + " cape");
		}
		team.addAll(Arrays.asList("Team cape zero", "Team cape i", "Team cape x"));
		put(team, "Team cape");
		List<String> heraldic = Arrays.asList("(h1)", "(h2)", "(h3)", "(h4)", "(h5)");
		List<String> helm = new ArrayList<>();
		List<String> shield = new ArrayList<>();
		for (String h : heraldic)
		{
			helm.add("Rune helm " + h);
			shield.add("Rune shield " + h);
		}
		put(helm, "Rune heraldic armour#Full helm");
		put(shield, "Rune heraldic armour#Kiteshield", "Rune heraldic shield");
		put(each(Arrays.asList("Red", "Black", "Brown", "White", "Blue", "Gold", "Pink", "Green"), " headband"), "Headband");
		put(each(Arrays.asList("Red", "Orange", "Green", "Blue", "Black", "Pink", "Purple", "White"), " boater"), "Boater");
		put(each(Arrays.asList("Bob's red", "Bob's blue", "Bob's green", "Bob's black", "Bob's purple"), " shirt"),
			"Bob shirt");
		put(Arrays.asList("Sunfire fanatic helm", "Sunfire fanatic cuirass", "Sunfire fanatic chausses"),
			"Sunfire fanatic armour");

		// Achievement diary rewards: the best tier you have
		for (String diary : new String[]{"Ardougne cloak", "Explorer's ring", "Rada's blessing", "Varrock armour",
			"Falador shield", "Kandarin headgear", "Morytania legs", "Karamja gloves", "Desert amulet",
			"Fremennik sea boots", "Western banner", "Wilderness sword"})
		{
			put(each(Collections.singletonList(diary), " 4", " 3", " 2", " 1"), diary);
		}
	}

	/** The items a kind stands for, best first; empty if the name isn't a known kind. */
	static List<String> items(String name)
	{
		return ITEMS.getOrDefault(name.toLowerCase(Locale.ROOT), Collections.emptyList());
	}

	/** "Barrows equipment", "Barrows body"...: not Barrows gloves, which are an item. */
	static boolean isBarrows(String name)
	{
		return name.toLowerCase(Locale.ROOT)
			.matches("barrows (equipment|helm|body|chestplate|top|platebody|legs|platelegs)");
	}

	/** The brothers' pieces for a gear table's slot: Karil's in ranged setups, Ahrim's in magic ones, else the melee four. */
	static List<String> barrows(String name, String slot, String style)
	{
		String s = style.toLowerCase(Locale.ROOT);
		boolean ranged = s.contains("rang");
		boolean magic = s.contains("mag");
		switch (slot)
		{
			case "head":
				return ranged ? Collections.singletonList("Karil's coif") : magic ? Collections.singletonList("Ahrim's hood")
					: items("Barrows helm");
			case "body":
				return ranged ? Collections.singletonList("Karil's leathertop")
					: magic ? Collections.singletonList("Ahrim's robetop") : items("Barrows body");
			case "legs":
				return ranged ? Collections.singletonList("Karil's leatherskirt")
					: magic ? Collections.singletonList("Ahrim's robeskirt") : items("Barrows legs");
			default:
				return items(name);
		}
	}

	/** A real item's name for a missing slot: the kind's first item, or the name itself. */
	static String example(String name)
	{
		List<String> items = items(name);
		return items.isEmpty() ? name : items.get(0);
	}

	private GenericNames()
	{
	}
}
