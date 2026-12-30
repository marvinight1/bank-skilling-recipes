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
		final int[][] secondaries; // {itemId, quantity}
		final int outputId; // 0 if none
		final double outputQty;
		String otherSkill; // a second skill it needs (ensouled heads: Magic for the reanimation spell), or null
		int otherLevel;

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

	private static synchronized void load()
	{
		if (bySkill != null)
		{
			return;
		}
		Map<String, List<Item>> skills = new LinkedHashMap<>();
		Map<String, Item> byName = new HashMap<>();
		Map<Integer, Item> ids = new HashMap<>();
		try (InputStream in = BankedXpData.class.getResourceAsStream("banked_xp.txt"))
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
								String[] iq = s.split("\\*");
								secs.add(new int[]{Integer.parseInt(iq[0]), Integer.parseInt(iq[1])});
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
						Activity activity = new Activity(p[1], p[2], Integer.parseInt(p[3]), Double.parseDouble(p[4]),
							secs.toArray(new int[0][]), outId, outQty);
						if (p.length >= 9 && !p[8].isEmpty())
						{
							String[] sl = p[8].split("\\*");
							activity.otherSkill = sl[0];
							activity.otherLevel = Integer.parseInt(sl[1]);
						}
						input.activities.add(activity);
					}
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			// partial data: fewer rows
		}
		bySkill = skills;
		byItemId = ids;
	}

	private BankedXpData()
	{
	}
}
