package com.marvinight.bankexpansion;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;

/** The tool stores in a house's workshop: each one built hands out its own tools, for free and without limit. */
final class ToolStore
{
	private static final Map<Integer, int[]> TOOLS = Map.of(
		ObjectID.POH_TOOLS1, new int[]{ItemID.POH_SAW, ItemID.HAMMER, ItemID.CHISEL, ItemID.SHEARS},
		ObjectID.POH_TOOLS2, new int[]{ItemID.BUCKET_EMPTY, ItemID.KNIFE, ItemID.SPADE, ItemID.TINDERBOX},
		ObjectID.POH_TOOLS3, new int[]{ItemID.BROWN_APRON, ItemID.GLASSBLOWINGPIPE, ItemID.NEEDLE},
		ObjectID.POH_TOOLS4, new int[]{ItemID.AMULET_MOULD, ItemID.NECKLACE_MOULD, ItemID.RING_MOULD, ItemID.HOLY_SYMBOL_MOULD,
			ItemID.JEWL_BRACELET_MOULD, ItemID.TIARA_MOULD},
		ObjectID.POH_TOOLS5, new int[]{ItemID.RAKE, ItemID.SPADE, ItemID.GARDENING_TROWEL, ItemID.DIBBER,
			ItemID.WATERING_CAN_0, ItemID.SECATEURS});

	private ToolStore()
	{
	}

	static boolean isStore(int objectId)
	{
		return TOOLS.containsKey(objectId);
	}

	/** The stores as saved: "6786,6787"; nothing for null or anything unknown. */
	static Set<Integer> parse(String saved)
	{
		Set<Integer> out = new TreeSet<>();
		for (int store : TOOLS.keySet())
		{
			if (saved != null && Arrays.asList(saved.split(",")).contains(String.valueOf(store)))
			{
				out.add(store);
			}
		}
		return out;
	}

	/** The tools of these stores (object ids), one of each. */
	static Map<Integer, Integer> tools(Set<Integer> stores)
	{
		Map<Integer, Integer> out = new HashMap<>();
		for (int store : stores)
		{
			for (int tool : TOOLS.getOrDefault(store, new int[0]))
			{
				out.put(tool, 1);
			}
		}
		return out;
	}

	/**
	 * Which stores to remember after looking around the house in building mode, or null to keep what was remembered.
	 *
	 * @param seen the stores in sight now
	 * @param seenBefore whether any were in sight earlier in this same visit: only then does none mean they were removed
	 */
	static Set<Integer> remember(Set<Integer> seen, boolean seenBefore)
	{
		return seen.isEmpty() && !seenBefore ? null : seen;
	}
}
