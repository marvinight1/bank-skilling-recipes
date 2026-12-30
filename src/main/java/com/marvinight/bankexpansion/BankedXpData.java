package com.marvinight.bankexpansion;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Activity data of the Banked Experience plugin (TheStonedTurtle, BSD 2-Clause), bundled at build time by
 * tools/banked_xp.py so process rows match that plugin's sidebar: same items, activities, xp and secondaries, and the
 * same names it saves its choices under ("ignoredItems", "ITEM_<item>"). Nothing here talks to that plugin.
 */
final class BankedXpData
{
	static final class Item
	{
		final String name; // Banked XP's name, e.g. "GRIMY_TOADFLAX"
		final int itemId;
		final String skill; // "Herblore"
		final List<Activity> activities = new ArrayList<>();

		Item(String name, int itemId, String skill)
		{
			this.name = name;
			this.itemId = itemId;
			this.skill = skill;
		}
	}

	static final class Activity
	{
		final String name; // e.g. "TOADFLAX_POTION_UNF"
		final String display; // e.g. "Unfinished potion"
		final int level;
		final double xp;
		final int[][] secondaries; // {itemId, quantity} or {itemId, quantity, for how many}
		final int outputId; // 0 if none
		final double outputQty;
		String otherSkill; // a second skill it needs (ensouled heads: Magic for the reanimation spell), or null
		int otherLevel;
		String group; // the kind of spell, which the Calculator switches on and off, or null
		boolean extra; // only when picked

		Activity(String name, String display, int level, double xp, int[][] secondaries, int outputId, double outputQty)
		{
			this.name = name;
			this.display = display;
			this.level = level;
			this.xp = xp;
			this.secondaries = secondaries;
			this.outputId = outputId;
			this.outputQty = outputQty;
		}
	}

	private static Map<String, List<Item>> bySkill;
	private static Map<Integer, Item> byItemId;

	/** Banked XP's items for a skill, in its order (grimy herbs before clean herbs before unfinished potions...). */
	static List<Item> forSkill(String skill)
	{
		load();
		return bySkill.getOrDefault(skill, Collections.emptyList());
	}

	/** The skills it has items for. */
	static java.util.Set<String> skills()
	{
		load();
		return bySkill.keySet();
	}

	/** The Banked XP item for an item id in a skill, or null. */
	static Item byItemId(int itemId, String skill)
	{
		load();
		Item item = byItemId.get(itemId);
		return item != null && item.skill.equals(skill) ? item : null;
	}

	private static Map<String, List<Item>> more;

	/** What the Calculator adds for a skill: Runecraft, Magic and a few things of others that Banked XP has no items for. */
	static synchronized List<Item> more(String skill)
	{
		if (more == null)
		{
			more = read("more_xp.txt", new HashMap<>());
		}
		return more.getOrDefault(skill, Collections.emptyList());
	}

	static java.util.Set<String> moreSkills()
	{
		more("");
		return more.keySet();
	}

	private static synchronized void load()
	{
		if (bySkill == null)
		{
			Map<Integer, Item> ids = new HashMap<>();
			Map<String, List<Item>> skills = read("banked_xp.txt", ids);
			byItemId = ids;
			bySkill = skills;
		}
	}

	private static Map<String, List<Item>> read(String resource, Map<Integer, Item> ids)
	{
		Map<String, List<Item>> skills = new LinkedHashMap<>();
		Map<String, Item> byName = new HashMap<>();
		try (InputStream in = BankedXpData.class.getResourceAsStream(resource))
		{
			if (in != null)
			{
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
				String line;
				while ((line = reader.readLine()) != null)
				{
					String[] p = line.split("\\|", -1);
					if (p[0].equals("item") && p.length >= 4)
					{
						Item item = new Item(p[1], Integer.parseInt(p[2]), p[3]);
						skills.computeIfAbsent(item.skill, k -> new ArrayList<>()).add(item);
						byName.put(item.name, item);
						ids.putIfAbsent(item.itemId, item);
					}
					else if (p[0].equals("activity") && p.length >= 8)
					{
						Item input = byName.get(p[5]);
						if (input == null)
						{
							continue;
						}
						List<int[]> secs = new ArrayList<>();
						for (String s : p[6].split(";"))
						{
							if (!s.isEmpty())
							{
								secs.add(java.util.Arrays.stream(s.split("[*/]")).mapToInt(Integer::parseInt).toArray());
							}
						}
						int outId = 0;
						double outQty = 0;
						if (!p[7].isEmpty())
						{
							String[] iq = p[7].split("\\*");
							outId = Integer.parseInt(iq[0]);
							outQty = Double.parseDouble(iq[1]);
						}
						String[] xp = p[4].split("/"); // "17.5/10": for 10 at a time
						Activity activity = new Activity(p[1], p[2], Integer.parseInt(p[3]),
							Double.parseDouble(xp[0]) / (xp.length > 1 ? Integer.parseInt(xp[1]) : 1),
							secs.toArray(new int[0][]), outId, outQty);
						if (p.length >= 9 && !p[8].isEmpty())
						{
							String[] sl = p[8].split("\\*");
							activity.otherSkill = sl[0];
							activity.otherLevel = Integer.parseInt(sl[1]);
						}
						activity.group = p.length >= 10 && !p[9].isEmpty() ? p[9] : null;
						activity.extra = p.length >= 11 && !p[10].isEmpty();
						input.activities.add(activity);
					}
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			// partial data: fewer rows
		}
		return skills;
	}

	private BankedXpData()
	{
	}
}
