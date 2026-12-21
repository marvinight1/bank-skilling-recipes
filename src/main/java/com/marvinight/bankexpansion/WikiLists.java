package com.marvinight.bankexpansion;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Item lists from OSRS Wiki categories, bundled at build time by tools/wiki_lists.py (no network access at runtime).
 * Names are compared without trailing "(...)" parts, so "Ardougne teleport (tablet)" matches "Ardougne teleport",
 * "Graceful boots (Arceuus)" matches "Graceful boots" and "Games necklace" matches "Games necklace(8)".
 */
final class WikiLists
{
	static final String MAGIC_TABLETS = "magic_tablets";
	static final String TELEPORT_ITEMS = "teleport_items";
	static final String SKILLING_EQUIPMENT = "skilling_equipment";

	private static final Pattern TRAILING_PARENS = Pattern.compile("\\s*\\([^()]*\\)\\s*$");
	private static Map<String, Set<String>> lists;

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
		return get().getOrDefault(list, Collections.emptySet()).contains(normalize(itemName));
	}

	private static synchronized Map<String, Set<String>> get()
	{
		if (lists == null)
		{
			lists = load();
		}
		return lists;
	}

	private static Map<String, Set<String>> load()
	{
		Map<String, Set<String>> out = new HashMap<>();
		try (InputStream in = WikiLists.class.getResourceAsStream("wiki_lists.txt"))
		{
			if (in == null)
			{
				return out;
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			Set<String> current = null;
			String line;
			while ((line = reader.readLine()) != null)
			{
				line = line.trim();
				if (line.isEmpty() || line.startsWith("#"))
				{
					continue;
				}
				if (line.startsWith("[") && line.endsWith("]"))
				{
					current = out.computeIfAbsent(line.substring(1, line.length() - 1), k -> new HashSet<>());
				}
				else if (current != null)
				{
					current.add(normalize(line));
				}
			}
		}
		catch (IOException e)
		{
			// lists simply stay empty
		}
		return out;
	}

	private WikiLists()
	{
	}
}
