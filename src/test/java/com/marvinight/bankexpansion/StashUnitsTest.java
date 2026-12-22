package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class StashUnitsTest
{
	@Test
	public void everyWikiStashUnitHasAnObjectId()
	{
		List<String> missing = new ArrayList<>();
		for (Map.Entry<String, List<String[]>> tier : WikiLists.stash().entrySet())
		{
			for (String[] unit : tier.getValue())
			{
				if (StashUnits.objectId(unit[0]) == -1)
				{
					missing.add(unit[0]);
				}
			}
		}
		assertEquals(new ArrayList<>(), missing);
	}
}
