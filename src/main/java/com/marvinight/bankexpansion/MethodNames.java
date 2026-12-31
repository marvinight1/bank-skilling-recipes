package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Plain names for Banked Experience's methods ("SC", "BF", "SGM"), and short ones for the Calculator's buttons. */
final class MethodNames
{
	private static final String[] NAMES = {"Blast Furnace", "Plank Make", "Superglass Make", "Vale Totems", "Mahogany Homes",
		"Mastering Mixology", "King Black Dragon", "Kalphite Queen", "Dorgesh-Kaan", "Fremennik", "Dark Chest", "Zahur", "Nardah", "Degrime", "String Jewellery", "Spin Flax", "Ourania", "Arceuus", "Illa Fortis"};

	/** The method written out, for hovering: capitals as in a sentence, except for names. */
	static String full(String key, String name)
	{
		if (combination(key) != null)
		{
			return combination(key);
		}
		String s = written(key, name);
		String out = s.substring(0, 1) + s.substring(1).toLowerCase();
		for (String n : NAMES)
		{
			int at = out.toLowerCase().indexOf(n.toLowerCase());
			out = at < 0 ? out : out.substring(0, at) + n + out.substring(at + n.length());
		}
		return out;
	}

	/** Hovering a combination rune: where and with what, or null for other things. */
	static String combination(String key)
	{
		String[][] all = {{"LAVA", "fire", "earth"}, {"STEAM", "fire", "water"}, {"SMOKE", "fire", "air"}, {"MUD", "earth", "water"},
			{"DUST", "earth", "air"}, {"MIST", "water", "air"}};
		for (String[] c : all)
		{
			if (key.startsWith("R_") && key.endsWith("@" + c[0] + "_RUNE"))
			{
				return c[0].charAt(0) + c[0].substring(1).toLowerCase() + " runes at the " + c[1] + " altar, with " + c[2] + " runes,</br>a binding necklace and "
					+ (c[2].equals("water") ? "a " : "an ") + c[2] + " talisman or Magic Imbue";
			}
		}
		return null;
	}

	private static String written(String key, String name)
	{
		switch (key)
		{
			case "STUDDED_BODY":
				return "Studded body"; // (listed as chaps)
			case "HAEMOSTATIC_POULTICE":
				return "Haemostatic poultice"; // (listed as an unfinished potion)
			case "MOLTEN_GLASS":
				return "Molten glass at a furnace";
			case "MOLTEN_GLASS_SPELL":
			case "S_MOLTEN_GLASS_SPELL":
				return "Superglass Make (1.3 glass per sand)";
			case "MOLTEN_GLASS_SPELL_18_PICKUP":
				return "Superglass Make, 18 sand and 3 seaweed, picking up what falls (1.6 glass per sand)";
			case "MOLTEN_GLASS_SPELL_18":
				return "Superglass Make, 18 sand and 3 seaweed (1.45 glass per sand)";
			case "MOLTEN_GLASS_SPELL_12":
				return "Superglass Make, 12 sand and 2 seaweed (1.45 glass per sand)";
			default:
		}
		return name.replaceFirst(" Bar$", " bar").replaceFirst("^SC (.*)$", "$1 with a smithing catalyst")
			.replaceFirst("^BF (.*)$", "$1 at the Blast Furnace")
			.replaceFirst("^Goldsmith gauntlets$", "Gold bar with goldsmith gauntlets")
			.replaceFirst("^Nardah clean (.*)$", "Clean $1 by Zahur in Nardah")
			.replaceFirst("^Degrime (.*)$", "Clean $1 with the Degrime spell")
			.replaceFirst("^(.*) Plank Make$", "$1 plank with the Plank Make spell")
			.replaceFirst("^(.*) Plank$", "$1 plank at the sawmill")
			.replaceFirst("^String (.*) amulet$", "$1 amulet, strung")
			.replaceFirst("^String emblem$", "Emblem, strung")
			.replaceFirst("^String blessed symbol$", "Blessed symbol, strung")
			.replaceFirst("^Lit Gilded altar$", "Gilded altar (lit)")
			.replaceFirst("^Wildy altar$", "Wilderness altar")
			.replaceFirst("^Kbd heads$", "King Black Dragon heads")
			.replaceFirst("^Kq head$", "Kalphite Queen head")
			.replaceFirst("^Anti-fire potion$", "Antifire potion")
			.replaceFirst("^Silver Sickel$", "Silver sickle")
			.replaceFirst("^(Mox|Lye|Aga) Paste$", "$1 paste")
			.replaceFirst("^Soda Ash$", "Soda ash")
			.replaceFirst("^Unfinished Potion$", "Unfinished potion")
			.replaceFirst("^Unstrung Symbol$", "Unstrung symbol")
			.replaceFirst("^Unstrung Emblem$", "Unstrung emblem")
			.replaceFirst("^Weapon Poison$", "Weapon poison")
			.replaceFirst("^Ancient Brew$", "Ancient brew")
			.replaceFirst("^Empty Light orb$", "Empty light orb")
			.replaceFirst("^Tan Leather$", "Tan leather")
			.replaceFirst("^Tan Hard Leather$", "Tan hard leather")
			.replaceFirst("^Regular (.*)$", "Plain $1");
	}

	private static final Pattern BAR = Pattern.compile("^(?:(SC|BF) )?(\\w+) bar$", Pattern.CASE_INSENSITIVE);

	/** What the method is called on a button in the material's row: without the material, as the row shows it. */
	static String button(BankedXpData.Item item, String key, String name)
	{
		return button(item, key, name, material(item));
	}

	/** The same where there's nothing else to do with the material: with its name, "Maple tree" instead of "Tree". */
	static String only(BankedXpData.Item item, String key, String name)
	{
		return button(item, key, name, new ArrayList<>());
	}

	private static String button(BankedXpData.Item item, String key, String name, List<String> material)
	{
		Matcher bar = BAR.matcher(name);
		if (item.skill.equals("Smithing") && bar.matches())
		{
			String how = bar.group(1) == null ? "Furnace" : bar.group(1).equals("SC") ? "Catalyst" : "Blast Furnace";
			return item.name.equals("IRON_ORE") ? bar.group(2) + ", " + (how.equals("Blast Furnace") ? how : how.toLowerCase()) : how; // iron or steel
		}
		switch (key)
		{
			case "GOLD_ORE_GAUNTLETS":
				return "Goldsmith gauntlets";
			case "MOLTEN_GLASS":
				return "Furnace";
			case "MOLTEN_GLASS_SPELL":
			case "S_MOLTEN_GLASS_SPELL":
				return "Superglass Make";
			case "MOLTEN_GLASS_SPELL_18_PICKUP":
				return "Superglass + pick up";
			case "MOLTEN_GLASS_SPELL_18":
				return "Superglass 18:3";
			case "MOLTEN_GLASS_SPELL_12":
				return "Superglass 12:2";
			default:
		}
		if (name.startsWith("Nardah clean "))
		{
			return "Zahur (Nardah)";
		}
		if (name.startsWith("Degrime "))
		{
			return "Degrime spell";
		}
		if (name.endsWith(" Plank Make"))
		{
			return "Plank Make spell";
		}
		if (name.endsWith(" teleport"))
		{
			return name.replace(" teleport", "");
		}
		if (name.startsWith("Burn "))
		{
			return "Burn";
		}
		return name.endsWith(" Plank") ? "Sawmill" : without(material, combination(key) != null ? name : full(key, name));
	}

	private static final java.util.Set<String> MATERIALS = new java.util.HashSet<>(Arrays.asList(
		"bronze", "iron", "steel", "mithril", "adamantite", "runite", "gold", "silver",
		"oak", "willow", "teak", "maple", "mahogany", "yew", "magic", "redwood", "camphor", "ironwood", "rosewood",
		"opal", "jade", "red", "topaz", "sapphire", "emerald", "ruby", "diamond", "dragonstone", "onyx", "zenyte", "amethyst",
		"leather", "cotton", "hemp", "guam", "marrentill", "tarromin", "harralander", "ranarr", "toadflax", "irit", "avantoe",
		"kwuarm", "snapdragon", "huasca", "cadantine", "lantadyme", "dwarf", "weed", "torstol", "leaf"));

	/** What the row's item already says it's made of. */
	private static List<String> material(BankedXpData.Item item)
	{
		List<String> out = new ArrayList<>(Arrays.asList(item.name.toLowerCase().split("_")));
		out.retainAll(MATERIALS);
		if (item.name.equals("PLANK"))
		{
			out.addAll(Arrays.asList("plain", "plank"));
		}
		if (item.name.equals("HARD_LEATHER"))
		{
			out.addAll(Arrays.asList("hard", "hardleather"));
		}
		if (out.contains("dragonstone"))
		{
			out.add("dragon"); // necklace
		}
		if (item.skill.equals("Smithing"))
		{
			out.add(out.contains("runite") ? "rune" : "adamant");
		}
		return out;
	}

	private static String without(List<String> material, String name)
	{
		if (name.equals("Mahogany Homes"))
		{
			return name;
		}
		List<String> words = new ArrayList<>(Arrays.asList(name.split(" ")));
		words.removeIf(w -> material.contains(w.toLowerCase()));
		String out = String.join(" ", words);
		return out.isEmpty() || out.endsWith(" of") ? name : Character.toUpperCase(out.charAt(0)) + out.substring(1);
	}

	/** On a choice that goes on with what it makes, where stopping is a choice too. */
	static String goesOn(String skill, String key)
	{
		return skill.equals("Smithing") ? ", smith" : skill.equals("Herblore") ? ", then use"
			: skill.equals("Magic") ? ", then tablet" : skill.equals("Crafting") ? key.contains("GLASS") ? ", blow" : ", then jewelry" : ", then use";
	}

	static String stops(String skill, String key)
	{
		return skill.equals("Smithing") ? ", bar" : skill.equals("Crafting") && key.contains("GLASS") ? ", glass" : " only";
	}

	private MethodNames()
	{
	}
}
