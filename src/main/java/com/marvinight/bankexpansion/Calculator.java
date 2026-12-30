package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/**
 * The Calculator tab's sums: what the banked materials of one skill are worth in xp, with the method picked for each
 * and the ones you switched off left out. Items and xp come from {@link BankedXpData}; Vale Totems and the ways to
 * offer bones and ashes are added here. A pile is counted once: what one step makes feeds the next.
 */
final class Calculator
{
	/** What the player chose, for one skill. */
	static final class Settings
	{
		final Set<String> off = new HashSet<>(); // keys (see Item.name / "#id") left out of the total
		final Map<String, String> method = new HashMap<>(); // item name -> method key
		final List<String> hidden = new ArrayList<>(); // rows hidden: their banked materials, "ITEM+ITEM", the first one names it
		boolean hiddenOpen; // the list of hidden rows is open
		String open; // item whose list of methods is open, or null
		int goal; // goal level, 0 if none
		int xp = -1; // the player's xp in the skill, -1 if unknown
	}

	enum Status
	{
		COUNTED, OFF, LEVEL
	}

	/** One way to use an item. */
	static final class Method
	{
		final String key;
		final String name;
		final int level;
		final double xp; // for one item (for totems: worked out from the whole pile)
		final int[][] secondaries;
		final int outputId;
		final double outputQty;
		final String otherSkill;
		final int otherLevel;
		final Wood totem; // Vale Totems, else null
		final boolean extra; // not from Banked Experience's list: only used when picked

		private Method(String key, String name, int level, double xp, BankedXpData.Activity base, Wood totem, boolean extra)
		{
			this.key = key;
			this.name = name;
			this.level = level;
			this.xp = xp;
			this.secondaries = base == null ? new int[0][] : base.secondaries;
			this.outputId = base == null ? 0 : base.outputId;
			this.outputQty = base == null ? 0 : base.outputQty;
			this.otherSkill = base == null ? null : base.otherSkill;
			this.otherLevel = base == null ? 0 : base.otherLevel;
			this.totem = totem;
			this.extra = extra;
		}
	}

	/** Vale Totems (OSRS Wiki, "Template:Vale Totem creation"): one log builds a totem, 4 matching items decorate it. */
	enum Wood
	{
		OAK("F_OAK_LOGS", 20, 254.8, 0, 0, 54, 56, 9442, 22251, 843, 845),
		WILLOW("F_WILLOW_LOGS", 35, 634.4, 0, 0, 60, 58, 9444, 22254, 849, 847),
		MAPLE("F_MAPLE_LOGS", 50, 1007.2, 0, 0, 64, 62, 9448, 22257, 853, 851),
		YEW("F_YEW_LOGS", 65, 1635.2, 0, 0, 68, 66, 9452, 22260, 857, 855),
		MAGIC("F_MAGIC_LOGS", 80, 3103.6, 0, 0, 72, 70, 21952, 22263, 861, 859),
		REDWOOD("F_REDWOOD_LOGS", 90, 3787.2, 31049, 10.5, 31049, 22266);

		final String logs;
		final int level;
		final double xp; // building, carving 3 right animals and 4 decorations
		final int cutId; // what to cut if Banked Experience's list has nothing (hiking staff), else 0
		final double cutXp;
		final int[] decorations; // unfinished ones first: they're used up first

		Wood(String logs, int level, double xp, int cutId, double cutXp, int... decorations)
		{
			this.logs = logs;
			this.level = level;
			this.xp = xp;
			this.cutId = cutId;
			this.cutXp = cutXp;
			this.decorations = decorations;
		}
	}

	static final int TOTEM_ICON = 31054; // vale offerings
	static final int BONE_SHARDS = 29381;

	/** What a pile does with Vale Totems. */
	static final class Totems
	{
		long made;
		long cut; // decorations cut from the same logs
		int cutId;
		double cutXp;
		final Map<Integer, Integer> used = new LinkedHashMap<>(); // banked decorations used: id -> how many
		final List<Integer> offered = new ArrayList<>(); // banked decorations you switched off
	}

	static final class Step
	{
		BankedXpData.Item item;
		Method method;
		Status status;
		String needs; // LEVEL: "lvl 85"
		long amount; // banked plus made by the steps before
		double xp; // 0 unless counted
		Totems totems;
	}

	/** One row: a banked pile and everything it goes through. */
	static final class Row
	{
		final List<Step> steps = new ArrayList<>();
		double xp;

		Step first()
		{
			return steps.get(0);
		}

		/** The last step that counts, else the first. */
		Step last()
		{
			Step out = first();
			for (Step s : steps)
			{
				if (s.status == Status.COUNTED)
				{
					out = s;
				}
			}
			return out;
		}
	}

	final String skill;
	private final Settings settings;
	private final Map<String, Integer> levels;
	private final int level;
	private final Set<String> hidden = new HashSet<>(); // materials of hidden rows: not shown, not counted, not used
	final List<Row> rows = new ArrayList<>();
	double total;

	Calculator(String skill, IntUnaryOperator have, Map<String, Integer> levels, Settings settings)
	{
		this.skill = skill;
		this.settings = settings;
		this.levels = levels;
		this.level = levels.getOrDefault(skill, 99);
		settings.hidden.forEach(row -> hidden.addAll(Arrays.asList(row.split("\\+"))));
		work(have);
	}

	boolean isHidden(BankedXpData.Item item)
	{
		return hidden.contains(item.name);
	}

	/** What to remember to hide a row: every banked material in it, so none of them comes back as a row of its own. */
	String hideKey(Row row, IntUnaryOperator have)
	{
		Set<String> out = new java.util.LinkedHashSet<>();
		for (Step s : row.steps)
		{
			if (s == row.first() || have.applyAsInt(s.item.itemId) > 0)
			{
				out.add(s.item.name);
			}
			if (s.totems != null)
			{
				s.totems.used.keySet().stream().map(id -> key(id, skill)).filter(k -> !k.startsWith("#")).forEach(out::add);
			}
		}
		return String.join("+", out);
	}

	/** The skills it covers, in alphabetical order. */
	static List<String> skills()
	{
		List<String> out = new ArrayList<>(BankedXpData.skills());
		Collections.sort(out);
		return out;
	}

	// ------------------------------------------------------------------------------------------------------ methods

	private static final String GILDED = "@GILDED";
	private static final String ECTO = "@ECTOFUNTUS";
	private static final String WILDY = "@WILDY";
	private static final String SINISTER = "@SINISTER";
	private static final String DEMONIC = "@DEMONIC";
	private static final String TOTEM = "@TOTEMS";

	/** Items buried or scattered: a method picked for one goes for all of its kind (nobody trains per bone). */
	static List<BankedXpData.Item> alike(String skill, BankedXpData.Item item)
	{
		String kind = offering(skill, item);
		if (kind == null)
		{
			return Collections.singletonList(item);
		}
		List<BankedXpData.Item> out = new ArrayList<>();
		for (BankedXpData.Item other : BankedXpData.forSkill(skill))
		{
			if (kind.equals(offering(skill, other)))
			{
				out.add(other);
			}
		}
		return out;
	}

	/** "bones" / "ashes" if the item's own xp is for burying / scattering it, so altars and offerings multiply it. */
	private static String offering(String skill, BankedXpData.Item item)
	{
		if (!skill.equals("Prayer") || item.activities.isEmpty() || item.activities.get(0).xp <= 0
			|| item.activities.stream().anyMatch(a -> a.name.endsWith("_GILDED"))) // has them listed already
		{
			return null;
		}
		String first = item.activities.get(0).name;
		return first.equals(item.name) && first.endsWith("BONES") || first.endsWith("BONES_BURY") ? "bones"
			: first.equals(item.name) && first.endsWith("ASHES") ? "ashes" : null;
	}

	static List<Method> methods(String skill, BankedXpData.Item item)
	{
		List<Method> out = new ArrayList<>();
		String offering = offering(skill, item);
		for (BankedXpData.Activity a : item.activities)
		{
			String name = offering != null && a == item.activities.get(0) ? offering.equals("bones") ? "Bury" : "Scatter" : a.display;
			out.add(new Method(a.name, name, a.level, a.xp, a, null, false));
		}
		if (offering != null)
		{
			BankedXpData.Activity a = item.activities.get(0);
			if (offering.equals("ashes"))
			{
				out.add(new Method(DEMONIC, "Demonic offering", a.level, a.xp * 3, null, null, true));
			}
			else
			{
				out.add(new Method(SINISTER, "Sinister offering", a.level, a.xp * 3, null, null, true));
				out.add(new Method(GILDED, "Gilded altar (lit)", a.level, a.xp * 3.5, null, null, true));
				if (!a.name.startsWith("STRYKEWYRM")) // it lists its own bonemeal
				{
					out.add(new Method(ECTO, "Ectofuntus", a.level, a.xp * 4, null, null, true));
				}
				out.add(new Method(WILDY, "Wilderness altar", a.level, a.xp * 7, null, null, true)); // half the bones are kept
			}
		}
		for (Wood wood : Wood.values())
		{
			if (wood.logs.equals(item.name))
			{
				out.add(new Method(TOTEM, "Vale Totems", wood.level, 0, null, wood, true));
			}
		}
		return out;
	}

	/** Picks a method for an item, and for all bones (or ashes) alike. Burying or scattering just forgets the choice. */
	static void use(String skill, String itemName, String key, Map<String, String> chosen)
	{
		for (BankedXpData.Item item : BankedXpData.forSkill(skill))
		{
			if (!item.name.equals(itemName))
			{
				continue;
			}
			List<BankedXpData.Item> all = alike(skill, item);
			for (BankedXpData.Item other : all)
			{
				if (key.startsWith("@") || all.size() == 1)
				{
					// (the bones a method doesn't work for keep theirs)
					methods(skill, other).stream().filter(m -> m.key.equals(key)).forEach(m -> chosen.put(other.name, key));
				}
				else if (key.equals(item.activities.get(0).name))
				{
					chosen.remove(other.name); // bury or scatter: what they do without a choice
				}
				else if (other == item)
				{
					chosen.put(item.name, key); // blessed bone shards
				}
			}
			return;
		}
	}

	String missingLevel(Method m)
	{
		if (m.level > level)
		{
			return "lvl " + m.level;
		}
		if (m.otherSkill != null && m.otherLevel > levels.getOrDefault(m.otherSkill, 99))
		{
			return m.otherSkill + " " + m.otherLevel;
		}
		return null;
	}

	/**
	 * The method you picked, else the usual one. Where a better-paying way needs something special (altars, Mahogany
	 * Homes, gauntlets, a tar) that's Banked Experience's default: its first one at your level. For finished potions and
	 * the other skills it's the most xp at your level, not counting what turns one item into many (arrow shafts). If
	 * your level is too low for all, the lowest one.
	 */
	private Method chosen(BankedXpData.Item item)
	{
		String picked = settings.method.get(item.name);
		boolean plain = skill.equals("Prayer") || skill.equals("Construction") || skill.equals("Smithing")
			|| skill.equals("Herblore") && !item.name.endsWith("_UNF");
		Method first = null;
		Method best = null;
		Method lowest = null;
		for (Method m : methods(skill, item))
		{
			if (m.key.equals(picked))
			{
				return m;
			}
			if (m.extra)
			{
				continue;
			}
			if (lowest == null || m.level < lowest.level)
			{
				lowest = m;
			}
			if (missingLevel(m) != null)
			{
				continue;
			}
			first = first == null ? m : first;
			if (m.outputQty <= 1 && (best == null || m.xp > best.xp))
			{
				best = m;
			}
		}
		return first == null ? lowest : plain || best == null ? first : best;
	}

	// --------------------------------------------------------------------------------------------------------- sums

	static String key(int itemId, String skill)
	{
		for (BankedXpData.Item item : BankedXpData.forSkill(skill)) // (an item id can be in several skills: logs)
		{
			if (item.itemId == itemId)
			{
				return item.name;
			}
		}
		return "#" + itemId;
	}

	private Totems totems(BankedXpData.Item logs, Wood wood, long amount, IntUnaryOperator have)
	{
		Totems t = new Totems();
		Map<Integer, Integer> banked = new LinkedHashMap<>();
		long decorations = 0;
		for (int id : wood.decorations)
		{
			int n = hidden.contains(key(id, skill)) ? 0 : have.applyAsInt(id);
			if (n > 0 && settings.off.contains(key(id, skill)))
			{
				t.offered.add(id);
			}
			else if (n > 0)
			{
				banked.put(id, n);
				decorations += n;
			}
		}
		// Short of decorations: the best one log makes one of, at your level
		t.cutId = wood.cutId;
		t.cutXp = wood.cutXp;
		for (Method m : methods(skill, logs))
		{
			if (!m.extra && m.outputQty == 1 && missingLevel(m) == null && m.xp > t.cutXp
				&& Arrays.stream(wood.decorations).anyMatch(id -> id == m.outputId))
			{
				t.cutId = m.outputId;
				t.cutXp = m.xp;
			}
		}
		t.made = Math.min(amount, (amount + decorations) / 5);
		t.cut = Math.max(0, 4 * t.made - decorations);
		long left = 4 * t.made - t.cut;
		for (Map.Entry<Integer, Integer> e : banked.entrySet())
		{
			int n = (int) Math.min(left, e.getValue());
			if (n > 0)
			{
				t.used.put(e.getKey(), n);
				left -= n;
			}
		}
		return t;
	}

	private void work(IntUnaryOperator have)
	{
		List<BankedXpData.Item> items = BankedXpData.forSkill(skill);
		Map<String, Step> steps = new LinkedHashMap<>();
		Map<Integer, Integer> reserved = new HashMap<>(); // banked decorations that go on totems
		for (BankedXpData.Item item : items)
		{
			if (item.activities.isEmpty())
			{
				continue;
			}
			Step s = new Step();
			s.item = item;
			s.method = chosen(item);
			s.needs = missingLevel(s.method);
			s.status = settings.off.contains(item.name) || isHidden(item) ? Status.OFF : s.needs != null ? Status.LEVEL : Status.COUNTED;
			s.amount = have.applyAsInt(item.itemId);
			if (s.method.totem != null && s.status == Status.COUNTED && s.amount > 0)
			{
				s.totems = totems(item, s.method.totem, s.amount, have);
				s.totems.used.forEach((id, n) -> reserved.merge(id, n, Integer::sum));
			}
			steps.put(item.name, s);
		}
		steps.values().forEach(s -> s.amount -= reserved.getOrDefault(s.item.itemId, 0));

		// What each step makes goes to the next: a step is worked out once everything that feeds it is
		Map<String, Integer> waitingFor = new HashMap<>();
		for (Step s : steps.values())
		{
			Step next = next(s, steps);
			if (next != null)
			{
				waitingFor.merge(next.item.name, 1, Integer::sum);
			}
		}
		Set<String> made = new HashSet<>();
		List<Step> todo = new ArrayList<>(steps.values());
		while (!todo.isEmpty())
		{
			Step s = todo.get(0); // if everything waits for something (a loop), start anywhere
			for (Step t : todo)
			{
				if (waitingFor.getOrDefault(t.item.name, 0) <= 0)
				{
					s = t;
					break;
				}
			}
			todo.remove(s);
			Step next = next(s, steps);
			if (next != null)
			{
				waitingFor.merge(next.item.name, -1, Integer::sum);
			}
			if (s.status != Status.COUNTED || s.amount <= 0)
			{
				continue;
			}
			s.xp = s.totems != null ? s.totems.made * s.method.totem.xp + s.totems.cut * s.totems.cutXp : s.amount * s.method.xp;
			total += s.xp;
			if (next != null && todo.contains(next))
			{
				next.amount += (long) Math.floor(s.amount * s.method.outputQty);
				made.add(next.item.name);
			}
		}

		Set<String> shown = new HashSet<>();
		for (boolean loops : new boolean[]{false, true}) // second time: loops, which have no first step
		{
			for (Step s : steps.values())
			{
				if (s.amount <= 0 || isHidden(s.item) || shown.contains(s.item.name) || !loops && made.contains(s.item.name))
				{
					continue;
				}
				Row row = new Row();
				for (Step t = s; t != null && t.amount > 0 && !isHidden(t.item) && shown.add(t.item.name); t = t.status == Status.COUNTED ? next(t, steps) : null)
				{
					row.steps.add(t);
					row.xp += t.xp;
				}
				rows.add(row);
			}
		}
	}

	private Step next(Step s, Map<String, Step> steps)
	{
		if (s.method.outputId == 0 || s.status != Status.COUNTED)
		{
			return null;
		}
		Step next = steps.get(key(s.method.outputId, skill));
		return next == s ? null : next;
	}

	/** What this step's whole pile would give with another method. */
	double xpWith(Step s, Method m, IntUnaryOperator have)
	{
		if (m.totem == null)
		{
			return s.amount * m.xp;
		}
		Totems t = totems(s.item, m.totem, s.amount, have);
		return t.made * m.totem.xp + t.cut * t.cutXp;
	}

	// --------------------------------------------------------------------------------------------------------- goal

	/** Xp still missing for the goal after using everything counted; 0 if reached or not known. */
	long missingXp()
	{
		return settings.goal <= 1 || settings.xp < 0 ? 0
			: Math.max(0, (long) Math.ceil(net.runelite.api.Experience.getXpForLevel(settings.goal) - settings.xp - total));
	}

	/** How many more of a row's first item the goal takes, 0 if none (or if it gives no xp). */
	long moreForGoal(Row row)
	{
		long missing = missingXp();
		if (missing <= 0 || row.first().status != Status.COUNTED)
		{
			return 0;
		}
		Step first = row.first();
		if (first.totems != null)
		{
			return (long) Math.ceil(missing / (first.method.totem.xp + 4 * first.totems.cutXp)) * 5; // the log and 4 decorations
		}
		double each = 0;
		double n = 1;
		for (Step s : row.steps)
		{
			if (s.status == Status.COUNTED)
			{
				each += n * s.method.xp;
				n *= s.method.outputQty;
			}
		}
		return each <= 0 ? 0 : (long) Math.ceil(missing / each);
	}

	int levelNow()
	{
		return net.runelite.api.Experience.getLevelForXp(Math.max(0, settings.xp));
	}

	int levelAfter()
	{
		return net.runelite.api.Experience.getLevelForXp((int) Math.min(net.runelite.api.Experience.MAX_SKILL_XP, Math.max(0, settings.xp) + total));
	}
}
