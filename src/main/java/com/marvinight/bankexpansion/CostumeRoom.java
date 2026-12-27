package com.marvinight.bankexpansion;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** Remembering what's in your house's costume room, one box (armour case, cape rack, treasure chest tier...) at a time. */
final class CostumeRoom
{
	private CostumeRoom()
	{
	}

	/**
	 * What to remember now for each box; boxes that aren't in the answer keep what was remembered before. The game may
	 * list only the box you have open, or more: so a box is only forgotten when it's sure to be empty.
	 *
	 * @param listed the items the game lists at the moment
	 * @param boxOf the box each item goes in
	 * @param open the box you have open, or null if unknown
	 */
	static Map<Integer, Map<Integer, Integer>> seen(Map<Integer, Integer> listed, Map<Integer, Integer> boxOf, Integer open)
	{
		Map<Integer, Map<Integer, Integer>> out = new HashMap<>();
		listed.forEach((id, n) ->
		{
			Integer box = boxOf.getOrDefault(id, open);
			if (box != null)
			{
				out.computeIfAbsent(box, b -> new TreeMap<>()).merge(id, n, Integer::sum);
			}
		});
		// With one other box listed, the list may just be a step ahead of the title: that says nothing about this one
		if (open != null && !out.containsKey(open) && out.size() != 1)
		{
			out.put(open, new TreeMap<>());
		}
		return out;
	}
}
