package com.marvinight.bankexpansion;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import org.junit.Test;

/** Build tool (run on demand): writes STASH unit object IDs from RuneLite's client into the plugin's resources. */
public class DumpStashIds
{
	@Test
	public void dump() throws Exception
	{
		if (System.getProperty("dumpStash") == null)
		{
			return;
		}
		List<String> lines = new ArrayList<>();
		lines.add("# STASH unit object IDs, from RuneLite's client (STASHUnit). Regenerate: ./gradlew test -DdumpStash=1");
		for (STASHUnit u : STASHUnit.values())
		{
			lines.add(u.name() + "|" + u.getObjectId());
		}
		Files.write(Paths.get("src/main/resources/com/marvinight/bankexpansion/stash_ids.txt"), lines);
	}
}
