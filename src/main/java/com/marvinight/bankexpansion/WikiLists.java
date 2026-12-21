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

	private static final Pattern TRAILING_PARENS = Pattern.compile("\\s*\\([^()]*\\)\\s*$");

	private static Map<String, Set<String>> lists;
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
		return n;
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
		Map<String, List<NamedSet>> st = new LinkedHashMap<>();
		Map<String, SkillData> sk = new java.util.TreeMap<>();
		List<BisSetup> b = new ArrayList<>();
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
		storage = st;
		skills = sk;
		bis = b;
	}

	private WikiLists()
	{
	}
}
