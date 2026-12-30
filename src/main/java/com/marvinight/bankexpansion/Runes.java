package com.marvinight.bankexpansion;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Runes for the calculator: how many an essence makes, and the ones a staff or tome saves you (OSRS Wiki, 30 Dec 2026). */
final class Runes
{
	/** Whether this method makes a rune that counts as two kinds. */
	static boolean combination(String key)
	{
		return MethodNames.combination(key) != null || key.startsWith("R_") && key.endsWith("@AETHER_RUNE");
	}

	static final String OURANIA = "@OURANIA_ALTAR";
	static final double OURANIA_XP = 9.39; // in more_xp.txt, for level 1

	private static final int[] OURANIA_LEVELS = {1, 10, 20, 30, 40, 50, 60, 70, 80, 90, 99};
	private static final double[] OURANIA_PER_ESSENCE = {9.39, 10.52, 11.34, 12.27, 12.90, 13.47, 13.63, 14.59, 14.90, 15.35, 15.58};

	/** Average xp for an essence at the Ourania altar. */
	static double ouraniaXp(int level)
	{
		int i = 0;
		while (i + 1 < OURANIA_LEVELS.length && level >= OURANIA_LEVELS[i + 1])
		{
			i++;
		}
		return OURANIA_PER_ESSENCE[i];
	}

	/** Levels from which an essence makes one rune more. */
	private static final Map<String, int[]> MORE = new HashMap<>();

	static
	{
		MORE.put("AIR", new int[]{11, 22, 33, 44, 55, 66, 77, 88, 99});
		MORE.put("MIND", new int[]{14, 28, 42, 56, 70, 84, 98});
		MORE.put("WATER", new int[]{19, 38, 57, 76, 95});
		MORE.put("EARTH", new int[]{26, 52, 78});
		MORE.put("FIRE", new int[]{35, 70});
		MORE.put("BODY", new int[]{46, 92});
		MORE.put("COSMIC", new int[]{59});
		MORE.put("SUNFIRE", new int[]{49, 98});
		MORE.put("CHAOS", new int[]{74});
		MORE.put("ASTRAL", new int[]{82});
		MORE.put("NATURE", new int[]{91});
		MORE.put("LAW", new int[]{95});
		MORE.put("DEATH", new int[]{99});
	}

	/** Raiments of the Eye, in all colours. */
	static final int[][] RAIMENTS = {{26850, 26858, 26864, 26870}, {26852, 26860, 26866, 26872}, {26854, 26862, 26868, 26874}, {26856}};

	/** How many runes an essence makes; 1 for anything that isn't a rune. */
	static double perEssence(String key, int level, Set<Integer> owned)
	{
		if (!key.endsWith("_RUNE"))
		{
			return 1;
		}
		String rune = key.substring(key.indexOf('@') + 1).replace("_RUNE", "");
		long more = Arrays.stream(MORE.getOrDefault(rune, new int[0])).filter(l -> l <= level).count();
		long worn = Arrays.stream(RAIMENTS).filter(piece -> Arrays.stream(piece).anyMatch(owned::contains)).count();
		return (1 + more) * (worn == RAIMENTS.length ? 1.6 : 1 + worn / 10.0);
	}

	private static final int AIR = 1;
	private static final int WATER = 2;
	private static final int EARTH = 4;
	private static final int FIRE = 8;
	private static final Map<Integer, Integer> ELEMENTS = Map.of(556, AIR, 555, WATER, 557, EARTH, 554, FIRE);
	/** Staff or tome -> the runes it gives without end. */
	static final Map<Integer, Integer> STAVES = new LinkedHashMap<>();
	private static final Map<Integer, Integer> TOMES = Map.of(20714, FIRE, 25574, WATER, 30064, EARTH);

	private static void staves(int runes, int... ids)
	{
		Arrays.stream(ids).forEach(id -> STAVES.put(id, runes));
	}

	static
	{
		staves(FIRE | EARTH, 3053, 3054, 21198, 21200);
		staves(WATER | EARTH, 6562, 6563);
		staves(WATER | FIRE, 11787, 11789, 12795, 12796);
		staves(AIR | FIRE, 11998, 12000);
		staves(AIR | WATER, 20730, 20733);
		staves(AIR | EARTH, 20736, 20739);
		staves(AIR, 1381, 1397, 1405);
		staves(WATER, 1383, 1395, 1403, 21006);
		staves(EARTH, 1385, 1399, 1407);
		staves(FIRE, 1387, 1393, 1401);
	}

	/** Staves and tomes that give a rune, for the gear row: air, water, earth, fire. */
	static int[] givers(int runeId)
	{
		int rune = ELEMENTS.get(runeId);
		return java.util.stream.Stream.of(STAVES, TOMES).flatMap(m -> m.entrySet().stream()).filter(e -> (e.getValue() & rune) != 0)
			.mapToInt(Map.Entry::getKey).toArray();
	}

	/** Which of a spell's elemental runes you don't need: what the best staff you have gives, with a tome beside it. */
	static int fromStaff(int[][] runes, Set<Integer> owned)
	{
		int needed = Arrays.stream(runes).mapToInt(r -> ELEMENTS.getOrDefault(r[0], 0)).reduce(0, (a, b) -> a | b);
		int best = 0;
		for (int staff : STAVES.keySet())
		{
			for (int tome : TOMES.keySet())
			{
				int gives = needed & ((owned.contains(staff) ? STAVES.get(staff) : 0) | (owned.contains(tome) ? TOMES.get(tome) : 0));
				best = Integer.bitCount(gives) > Integer.bitCount(best) ? gives : best;
			}
		}
		return best;
	}

	static boolean isIn(int runeId, int free)
	{
		return (ELEMENTS.getOrDefault(runeId, 0) & free) != 0;
	}

	private Runes()
	{
	}
}
