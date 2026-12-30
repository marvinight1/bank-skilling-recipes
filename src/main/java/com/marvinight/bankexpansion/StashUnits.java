package com.marvinight.bankexpansion;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * STASH unit object IDs (bundled from RuneLite's client, stash_ids.txt), looked up by the OSRS Wiki's location text.
 * With an object ID the game's own STASH check script tells whether the unit is filled, as the Clue Scroll plugin does.
 */
final class StashUnits
{
	/** Wiki location text whose RuneLite name is worded differently (each checked by hand against the location). */
	private static final Map<String, String> ALIASES = new HashMap<>();

	static
	{
		ALIASES.put("Iffie Nitter in Varrock", "FINE_CLOTHES_ENTRANCE");
		ALIASES.put("Bob's Brilliant Axes in Lumbridge", "BOB_AXES_ENTRANCE");
		ALIASES.put("Aris' tent", "GYPSY_TENT_ENTRANCE");
		ALIASES.put("Mubariz's room at the Emir's Arena", "EMIRS_ARENA_TICKET_OFFICE");
		ALIASES.put("North of Mouth Karuulm", "NORTH_OF_MOUNT_KARUULM"); // wiki typo
		ALIASES.put("Fountain of Heroues", "FOUNTAIN_OF_HEROES"); // wiki typo
		ALIASES.put("Outside the temple in Civitas illa Fortis", "TEMPLE_SOUTHEAST_OF_THE_BAZAAR");
		ALIASES.put("North of Prifddinas by several maple trees", "CRYSTALLINE_MAPLE_TREES");
		ALIASES.put("South of the gates to Cam Torum", "CAM_TORUM_ENTRANCE");
		ALIASES.put("West side of Salvager Overlook", "WESTERN_SALVAGER_OVERLOOK");
		ALIASES.put("Near the entrance of the Civitas illa Fortis Grand Museum", "FORTIS_GRAND_MUSEUM");
		ALIASES.put("North of the Twilight Temple", "TWILIGHT_TEMPLE_MINE");
		ALIASES.put("Twilight Temple", "OUTSIDE_TWILIGHT_TEMPLE");
		ALIASES.put("East side of Brittle Isle", "BRITTLE_ISLE");
		ALIASES.put("Ogre cage in the Ardougne Training Camp", "OGRE_CAGE_IN_KING_LATHAS_TRAINING_CAMP");
		ALIASES.put("Where the River Ortus meets the Proudspire", "ORTUS_MEETS_PROUDSPIRE");
		ALIASES.put("North of the Shayzien combat ring", "WEST_OF_THE_SHAYZIEN_COMBAT_RING");
		ALIASES.put("Behind the bar on the Pandemonium", "PANDEMONIUM_BAR");
		ALIASES.put("Near the Charcoal Burners", "CHARCOAL_BURNERS");
		ALIASES.put("Chaos Temple in the south-eastern Wilderness", "EAST_OF_THE_LEVEL_19_WILDERNESS_OBELISK");
	}

	private static Map<String, Integer> ids;

	/** The STASH unit's object ID for a wiki location, or -1 if unknown. */
	static int objectId(String location)
	{
		load();
		String alias = ALIASES.get(location);
		String key = alias != null ? alias : key(location);
		Integer id = ids.get(key);
		if (id == null)
		{
			id = ids.get("_" + key); // enum names can't start with a digit: "_7TH_CHAMBER_OF_JALSAVRAH"
		}
		return id == null ? -1 : id;
	}

	/** Whether an object ID is a STASH unit. */
	static boolean isStash(int objectId)
	{
		load();
		return ids.containsValue(objectId);
	}

	/** "South-east corner of Lava Dragon Isle" -> "SOUTHEAST_CORNER_OF_LAVA_DRAGON_ISLE". */
	static String key(String location)
	{
		return location.toUpperCase(Locale.ROOT).replace("'", "").replace("-", "")
			.replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
	}

	private static synchronized void load()
	{
		if (ids != null)
		{
			return;
		}
		Map<String, Integer> m = new HashMap<>();
		try (InputStream in = StashUnits.class.getResourceAsStream("stash_ids.txt"))
		{
			if (in != null)
			{
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
				String line;
				while ((line = reader.readLine()) != null)
				{
					int bar = line.indexOf('|');
					if (!line.startsWith("#") && bar > 0)
					{
						m.put(line.substring(0, bar), Integer.parseInt(line.substring(bar + 1).trim()));
					}
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			// no IDs: filled state just isn't shown
		}
		ids = m;
	}

	private StashUnits()
	{
	}
}
