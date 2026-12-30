package com.marvinight.bankexpansion;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Data from the OSRS Wiki, bundled at build time by tools/wiki_lists.py (no network access at runtime):
 * item lists from categories, costume-room storage sets, skilling outfits/items per skill, and boss BiS tables.
 * List membership ignores trailing "(...)" parts, so "Ardougne teleport (tablet)" matches "Ardougne teleport".
 */
final class WikiLists
{
	static final String MAGIC_TABLETS = "magic_tablets";
	static final String TELEPORT_ITEMS = "teleport_items";
	static final String SKILLING_EQUIPMENT = "skilling_equipment";

	/** A named group of items: a storable set, a skilling outfit. */
	static final class NamedSet
	{
		final String heading; // e.g. "Easy" in the treasure chest; may be null
		final String name;
		final List<String> pieces;

		NamedSet(String heading, String name, List<String> pieces)
		{
			this.heading = heading;
			this.name = name;
			this.pieces = pieces;
		}
	}

	static final class SkillData
	{
		final List<NamedSet> outfits = new ArrayList<>();
		final List<String> items = new ArrayList<>();
	}

	/** One recommended-equipment table: per slot, preference levels, each a list of equally good items. */
	static final class BisSetup
	{
		final String boss;
		final String style;
		final Map<String, List<List<String>>> slots = new LinkedHashMap<>();

		BisSetup(String boss, String style)
		{
			this.boss = boss;
			this.style = style;
		}
	}

	/** One production recipe: materials made into an output at a level, maybe at a facility, maybe with tools. */
	static final class Recipe
	{
		final int level;
		final String facility;
		final String output;
		final List<String> materials;
		final List<String> tools;

		Recipe(int level, String facility, String output, List<String> materials, List<String> tools)
		{
			this.level = level;
			this.facility = facility;
			this.output = output;
			this.materials = materials;
			this.tools = tools;
		}
	}

	private static Map<String, List<Recipe>> recipes;
	/** Collection log Treasure Trails tab -> its items (rewards only clues give), in tier order. */
	private static Map<String, List<String>> clueLog;
	/** Clue tier -> STASH units: {location, item, item...}. */
	private static Map<String, List<String[]>> stash;

	static Map<String, List<String>> clueLog()
	{
		load();
		return clueLog;
	}

	/** Clue tier -> {Construction level, "2 Oak plank;10 Nails (any)"} to build its STASH units. */
	private static Map<String, String[]> stashBuild;

	static Map<String, String[]> stashBuild()
	{
		load();
		return stashBuild;
	}

	static Map<String, List<String[]>> stash()
	{
		load();
		return stash;
	}
	private static Map<String, Map<String, List<String>>> minigames;

	/** Every minigame with data, alphabetical. */
	static List<String> allMinigames()
	{
		load();
		Set<String> out = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (Map<String, List<String>> games : minigames.values())
		{
			out.addAll(games.keySet());
		}
		return new ArrayList<>(out);
	}

	/** What the wiki recommends bringing to a minigame (unfiltered), or empty. */
	static List<String> minigameItems(String game)
	{
		load();
		for (Map<String, List<String>> games : minigames.values())
		{
			if (games.containsKey(game))
			{
				return games.get(game);
			}
		}
		return Collections.emptyList();
	}

	/** Per skill: minigame page -> items the wiki recommends bringing, in page order (unfiltered: may hold non-items). */
	static Map<String, List<String>> minigames(String skill)
	{
		load();
		return minigames.getOrDefault(skill, Collections.emptyMap());
	}
	private static Map<String, String> weaponTypes;

	/** Wiki combat style of a weapon ("Stab sword", "Bow", "Powered staff"...), or null. */
	static String weaponType(String itemName)
	{
		load();
		String t = weaponTypes.get(itemName.toLowerCase(Locale.ROOT));
		return t != null ? t : weaponTypes.get(normalize(itemName));
	}

	/** Recipes per skill name ("Smithing"), ordered by level. */
	static Map<String, List<Recipe>> recipes()
	{
		load();
		return recipes;
	}

	/** Worn Barrows pieces: "Karil's crossbow 75". Fully degraded ones ("... 0") are left out: they can't be worn. */
	private static final Pattern BARROWS_WEAR =
		Pattern.compile("^((?:echo )?(?:ahrim|dharok|guthan|karil|torag|verac)'s .*) (?:100|75|50|25)$");
	private static final Pattern TRAILING_PARENS = Pattern.compile("\\s*\\([^()]*\\)\\s*$");

	private static Map<String, Set<String>> lists;
	private static Map<String, Set<String>> exactLists;
	private static Map<String, List<NamedSet>> storage;
	private static Map<String, SkillData> skills;
	private static List<BisSetup> bis;

	static String normalize(String name)
	{
		String n = name.toLowerCase(Locale.ROOT).trim();
		String prev;
		do
		{
			prev = n;
			n = TRAILING_PARENS.matcher(n).replaceFirst("");
		}
		while (!n.equals(prev));
		java.util.regex.Matcher worn = BARROWS_WEAR.matcher(n);
		return worn.matches() ? worn.group(1) : n;
	}

	/** Exact (case-insensitive) list membership: "Adamant full helm (t)" doesn't count for "Adamant full helm". */
	static boolean containsExact(String list, String itemName)
	{
		load();
		return exactLists.getOrDefault(list, Collections.emptySet()).contains(itemName.toLowerCase(Locale.ROOT).trim());
	}

	static boolean contains(String list, String itemName)
	{
		load();
		return lists.getOrDefault(list, Collections.emptySet()).contains(normalize(itemName));
	}

	static Map<String, List<NamedSet>> storage()
	{
		load();
		return storage;
	}

	static Map<String, SkillData> skills()
	{
		load();
		return skills;
	}

	static List<BisSetup> bis()
	{
		load();
		return bis;
	}

	/** Boss names that have BiS tables, alphabetical. */
	static List<String> bosses()
	{
		Set<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (BisSetup s : bis())
		{
			names.add(s.boss);
		}
		return new ArrayList<>(names);
	}

	private static synchronized void load()
	{
		if (lists != null)
		{
			return;
		}
		Map<String, Set<String>> l = new HashMap<>();
		Map<String, Set<String>> le = new HashMap<>();
		Map<String, List<NamedSet>> st = new LinkedHashMap<>();
		Map<String, SkillData> sk = new java.util.TreeMap<>();
		List<BisSetup> b = new ArrayList<>();
		Map<String, List<Recipe>> rc = new java.util.TreeMap<>();
		Map<String, String> wt = new HashMap<>();
		Map<String, Map<String, List<String>>> mg = new HashMap<>();
		Map<String, List<String>> cl = new LinkedHashMap<>();
		Map<String, List<String[]>> sh = new LinkedHashMap<>();
		Map<String, String[]> sb = new HashMap<>();
		List<String> minigameItems = null;
		try (InputStream in = WikiLists.class.getResourceAsStream("wiki_lists.txt"))
		{
			if (in != null)
			{
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
				String kind = null;
				String key = null;
				String heading = null;
				String line;
				while ((line = reader.readLine()) != null)
				{
					line = line.trim();
					if (line.isEmpty() || line.startsWith("# "))
					{
						continue;
					}
					if (line.startsWith("[") && line.endsWith("]"))
					{
						String head = line.substring(1, line.length() - 1);
						int colon = head.indexOf(':');
						kind = head.substring(0, colon);
						key = head.substring(colon + 1);
						heading = null;
						if (kind.equals("list"))
						{
							l.computeIfAbsent(key, k -> new HashSet<>());
						}
						else if (kind.equals("sets"))
						{
							st.computeIfAbsent(key, k -> new ArrayList<>());
						}
						else if (kind.equals("skill"))
						{
							sk.computeIfAbsent(key, k -> new SkillData());
						}
						else if (kind.equals("recipes"))
						{
							rc.computeIfAbsent(key, k -> new ArrayList<>());
						}
						else if (kind.equals("cluelog"))
						{
							cl.computeIfAbsent(key, k -> new ArrayList<>());
						}
						else if (kind.equals("stash"))
						{
							sh.computeIfAbsent(key, k -> new ArrayList<>());
						}
						else if (kind.equals("minigame"))
						{
							int bar = key.indexOf('|');
							minigameItems = new ArrayList<>();
							mg.computeIfAbsent(key.substring(0, bar), k -> new LinkedHashMap<>())
								.put(key.substring(bar + 1), minigameItems);
						}
						else if (kind.equals("bis"))
						{
							int bar = key.indexOf('|');
							b.add(new BisSetup(key.substring(0, bar), key.substring(bar + 1)));
						}
						continue;
					}
					if (kind == null)
					{
						continue;
					}
					switch (kind)
					{
						case "list":
							l.get(key).add(normalize(line));
							le.computeIfAbsent(key, k -> new HashSet<>()).add(line.toLowerCase(Locale.ROOT));
							break;
						case "minigame":
							minigameItems.add(line);
							break;
						case "cluelog":
							cl.get(key).add(line);
							break;
						case "stash":
							sh.get(key).add(line.split("\\|"));
							break;
						case "stashbuild":
							sb.put(key, line.split("\\|", -1));
							break;
						case "sets":
							if (line.startsWith("## "))
							{
								heading = line.substring(3);
							}
							else
							{
								List<String> parts = Arrays.asList(line.split("\\|"));
								st.get(key).add(new NamedSet(heading, parts.get(0), parts.subList(1, parts.size())));
							}
							break;
						case "skill":
							if (line.startsWith("outfit:"))
							{
								List<String> parts = Arrays.asList(line.substring(7).split("\\|"));
								sk.get(key).outfits.add(new NamedSet(null, parts.get(0), parts.subList(1, parts.size())));
							}
							else if (line.startsWith("item:"))
							{
								sk.get(key).items.add(line.substring(5));
							}
							break;
						case "weapontypes":
						{
							int bar = line.lastIndexOf('|');
							if (bar > 0)
							{
								String name = line.substring(0, bar);
								String type = line.substring(bar + 1);
								wt.putIfAbsent(name.toLowerCase(Locale.ROOT), type);
								wt.putIfAbsent(normalize(name), type);
							}
							break;
						}
						case "recipes":
						{
							String[] parts = line.split("\\|", -1);
							if (parts.length >= 4)
							{
								int level;
								try
								{
									level = Integer.parseInt(parts[0]);
								}
								catch (NumberFormatException e)
								{
									level = 0;
								}
								List<String> mats = parts[3].isEmpty() ? Collections.emptyList() : Arrays.asList(parts[3].split(";"));
								List<String> tools = parts.length < 5 || parts[4].isEmpty() ? Collections.emptyList() : Arrays.asList(parts[4].split(";"));
								rc.get(key).add(new Recipe(level, parts[1], parts[2], mats, tools));
							}
							break;
						}
						case "bis":
						{
							String[] parts = line.split("\\|");
							if (parts.length >= 3)
							{
								BisSetup setup = b.get(b.size() - 1);
								int rank = Integer.parseInt(parts[1]);
								List<List<String>> levels = setup.slots.computeIfAbsent(parts[0], k -> new ArrayList<>());
								while (levels.size() < rank)
								{
									levels.add(new ArrayList<>());
								}
								levels.get(rank - 1).addAll(Arrays.asList(parts).subList(2, parts.length));
							}
							break;
						}
					}
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			// data stays partial; tabs depending on it show less
		}
		lists = l;
		exactLists = le;
		storage = st;
		skills = sk;
		bis = b;
		recipes = rc;
		weaponTypes = wt;
		minigames = mg;
		clueLog = cl;
		stash = sh;
		stashBuild = sb;
	}

	private WikiLists()
	{
	}
}
