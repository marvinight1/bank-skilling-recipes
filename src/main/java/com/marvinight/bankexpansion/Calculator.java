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
 * offer bones and ashes are added here, and the other seeds come from {@link FarmingSeeds}. A pile is counted once: what one step makes feeds the next.
 */
final class Calculator
{
	static final String ALCHEMY = "Alchemy";
	static final String ALCH = "ALCH_"; // + item id: a stack to alch, in the hidden list

	/** What the player chose, for one skill. */
	static final class Settings
	{
		final Set<Integer> alch = new java.util.TreeSet<>(); // Magic: item ids of the stacks to alch; the others are skipped
		final Map<String, String> method = new HashMap<>(); // item name -> method key
		final List<String> crossed = new ArrayList<>(); // rows crossed out: their banked materials, "ITEM+ITEM"
		final List<String> hidden = new ArrayList<>(); // rows in the hidden list, the same way; the first one names it
		boolean editing; // Giants' Foundry: clicks on its items choose what to melt instead of withdrawing
		boolean hiddenOpen; // the hidden list is open
		String open; // the first material of the row whose list of methods is open, or null
		int goal; // goal level, 0 if none
		Foundry.Settings foundry = new Foundry.Settings(); // Smithing: Giants' Foundry
		final Set<String> spells = new HashSet<>(SPELLS_ON); // Magic: the kinds of spells that count
		final Map<Integer, String> gear = new HashMap<>(); // gear that isn't in the bank -> where: "worn", "carried" or Gear.HOUSE + box
		final Map<Integer, Integer> hopper = new HashMap<>(); // paste in Mastering Mixology's hopper: part of what you have, but not in the bank
		boolean gearOff; // leave it out of the sums
		boolean mixologySmall; // Herblore: only the bar of the pastes, which count all the same
		final Set<Integer> keep = new HashSet<>(); // shared rows to show even with nothing in them: while a list is open that can fill them
		final Set<Integer> had = new HashSet<>(); // materials whose rows stay though you took the last one out: until the tab is opened again
		int xp = -1; // the player's xp in the skill, -1 if unknown

		/** The same, but with other methods chosen. */
		Settings with(Map<String, String> methods)
		{
			Settings out = new Settings();
			out.alch.addAll(alch);
			out.method.putAll(methods);
			out.crossed.addAll(crossed);
			out.hidden.addAll(hidden);
			out.foundry = foundry;
			out.spells.clear();
			out.spells.addAll(spells);
			out.gear.putAll(gear);
			out.hopper.putAll(hopper);
			out.had.addAll(had);
			out.gearOff = gearOff;
			out.goal = goal;
			out.xp = xp;
			return out;
		}
	}

	/** Kinds of Magic spells, as in more_xp.txt, and Alchemy. */
	static final List<String> SPELLS = Arrays.asList("Jewellery", "Bolts", "Orbs", "Stringing", "Superheat", "Plank Make", "Tan Leather",
		"Spin Flax", "Humidify", "Superglass", "Degrime", "Tablets", "Reanimate", "Offerings", ALCHEMY);
	static final List<String> SPELLS_ON = Arrays.asList("Jewellery", "Bolts", "Orbs"); // until you choose

	enum Status
	{
		COUNTED, OFF, LEVEL
	}

	/** One way to use an item. */
	static final class Method
	{
		final String key;
		final String name; // written out
		final String button; // short, without the material
		final String listed; // Banked Experience's own name for it, else null
		final int level;
		final double xp; // for one item (for totems: worked out from the whole pile)
		final int[][] secondaries;
		final int outputId;
		final double outputQty;
		final String otherSkill;
		final int otherLevel;
		final Wood totem; // Vale Totems, else null
		final boolean extra; // not from Banked Experience's list: only used when picked
		final FarmingSeeds.Crop crop; // a seed that isn't in Banked Experience's list, else null
		final String group; // Magic: the kind of spell, else null
		boolean stop; // what it makes stays as it is, though it could go on (an unstrung bow)

		private Method(String key, String name, String button, int level, double xp, BankedXpData.Activity base, Wood totem, boolean extra)
		{
			this.key = key;
			this.name = name;
			this.button = button;
			this.listed = base == null || button.equals("Bury") || button.equals("Scatter") ? null : base.display;
			this.level = level;
			this.xp = xp;
			this.secondaries = base == null ? new int[0][] : base.secondaries;
			this.outputId = base == null ? 0 : base.outputId;
			this.outputQty = base == null ? 0 : base.outputQty;
			this.otherSkill = base == null ? null : base.otherSkill;
			this.otherLevel = base == null ? 0 : base.otherLevel;
			this.totem = totem;
			this.extra = extra;
			this.group = base == null ? null : base.group;
			this.crop = FarmingSeeds.crop(key);
		}

		private Method(Method m)
		{
			key = m.key;
			name = m.name;
			button = m.button;
			listed = m.listed;
			level = m.level;
			xp = m.xp;
			secondaries = m.secondaries;
			outputId = m.outputId;
			outputQty = m.outputQty;
			otherSkill = m.otherSkill;
			otherLevel = m.otherLevel;
			totem = m.totem;
			extra = m.extra;
			group = m.group;
			crop = m.crop;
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
	/** Bone shards and mox, aga and lye paste: whatever you make them from, they have a row of their own, at the top in this order. */
	private static final List<Integer> SHARED = Arrays.asList(BONE_SHARDS, 30005, 30007, 30009);

	/** What a pile does with Vale Totems. */
	static final class Totems
	{
		long made;
		long cut; // decorations cut from the same logs
		int cutId;
		double cutXp;
		int logs = 1; // it takes for one of them
		boolean strung; // they take a bow string each
		final Map<Integer, Integer> used = new LinkedHashMap<>(); // banked decorations used: id -> how many
		final List<Integer> offered = new ArrayList<>(); // banked decorations that stay in the bank
		final List<Integer> banked = new ArrayList<>(); // all banked decorations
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
		List<long[]> with = new ArrayList<>(); // what else the pile takes: {item id, how many}
		// As if Giants' Foundry took no bars: rows go by these, so a click there never moves or removes anything
		long shown;
		List<long[]> shownWith = new ArrayList<>();
		Step feeds; // what it makes is used in another row, together with what other rows make: that row's first step
		final List<Step> madeFrom = new ArrayList<>(); // and there: the counted steps that feed it

		boolean counts()
		{
			return status == Status.COUNTED && amount > 0;
		}
	}

	/** One row: a banked pile and everything it goes through. */
	static final class Row
	{
		final List<Step> steps = new ArrayList<>();
		double xp;
		boolean crossed; // stays in the list, but isn't in the total

		Step first()
		{
			return steps.get(0);
		}

		/** The first step that gives something, or null. */
		Step counted()
		{
			return steps.stream().filter(Step::counts).findFirst().orElse(null);
		}

		/** The last step you have the level for, else the first. */
		Step last()
		{
			Step out = first();
			for (Step s : steps)
			{
				if (s.needs == null)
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
	final int level;
	private final Set<String> hidden = new HashSet<>(); // materials of hidden rows: not shown, not counted, not used
	final List<Row> rows = new ArrayList<>();
	double total;
	Foundry foundry; // Smithing with Giants' Foundry on, else null

	final Gear gear;
	private final Set<Integer> owned;
	final Map<Integer, Integer> alched = new LinkedHashMap<>(); // stacks you picked to alch
	final String alchNeeds; // "lvl 21", or null
	final double alchXp; // for a cast

	Calculator(String skill, IntUnaryOperator have, Map<String, Integer> levels, Settings settings)
	{
		this(skill, have, levels, settings, settings.gearOff ? Gear.Use.NONE : Gear.Use.OWNED);
	}

	Calculator(String skill, IntUnaryOperator have, Map<String, Integer> levels, Settings settings, Gear.Use use)
	{
		Set<Integer> owned = new HashSet<>(settings.gear.keySet());
		Gear.pieces(skill).forEach(p -> Arrays.stream(p.ids).filter(id -> have.applyAsInt(id) > 0).forEach(owned::add));
		this.owned = owned;
		this.gear = new Gear(skill, owned, use);
		this.skill = skill;
		this.settings = settings;
		this.levels = levels;
		this.level = levels.getOrDefault(skill, 99);
		alchNeeds = level < 21 ? "lvl 21" : null;
		alchXp = level < 55 ? 31 : 65;
		settings.hidden.forEach(row -> hidden.addAll(Arrays.asList(row.split("\\+"))));
		work(have);
	}

	private boolean isHidden(BankedXpData.Item item)
	{
		return hidden.contains(item.name);
	}

	/** What to remember to hide a row: every banked material in it, so none of them comes back as a row of its own. */
	String hideKey(Row row, IntUnaryOperator have)
	{
		Set<String> out = new java.util.LinkedHashSet<>(Arrays.asList(crossKey(row, have).split("\\+")));
		for (Step s : row.steps)
		{
			if (s.totems != null)
			{
				s.totems.used.keySet().stream().map(id -> key(id, skill)).filter(k -> !k.startsWith("#")).forEach(out::add);
			}
		}
		return String.join("+", out);
	}

	/** What to remember to cross a row out: its banked materials, so it stays crossed out when the first runs out. */
	static String crossKey(Row row, IntUnaryOperator have)
	{
		Set<String> out = new java.util.LinkedHashSet<>();
		for (Step s : row.steps)
		{
			if (s == row.first() || have.applyAsInt(s.item.itemId) > 0)
			{
				out.add(s.item.name);
			}
		}
		return String.join("+", out);
	}

	/** Crosses a row out, or counts it again if it was. */
	static void cross(String key, List<String> crossed)
	{
		String first = key.split("\\+")[0];
		if (!crossed.removeIf(row -> Arrays.asList(row.split("\\+")).contains(first)))
		{
			crossed.add(key);
		}
	}

	private static final Map<String, List<BankedXpData.Item>> ITEMS = new java.util.concurrent.ConcurrentHashMap<>();

	/** Banked Experience's items for a skill, and what it doesn't have: seeds, Thieving, Runecraft, Magic... */
	static List<BankedXpData.Item> items(String skill)
	{
		return ITEMS.computeIfAbsent(skill, s ->
		{
			List<BankedXpData.Item> out = new ArrayList<>(s.equals("Thieving") ? ThievingItems.items() : BankedXpData.forSkill(s));
			out.addAll(s.equals("Thieving") ? BankedXpData.forSkill(s) : s.equals("Farming") ? FarmingSeeds.items() : BankedXpData.more(s));
			return Collections.unmodifiableList(out);
		});
	}

	private static final Map<String, Map<Integer, BankedXpData.Item>> BY_ID = new java.util.concurrent.ConcurrentHashMap<>();

	static BankedXpData.Item byId(String skill, int itemId)
	{
		return BY_ID.computeIfAbsent(skill, s ->
		{
			Map<Integer, BankedXpData.Item> out = new HashMap<>();
			items(s).forEach(it -> out.putIfAbsent(it.itemId, it));
			return out;
		}).get(itemId);
	}

	/** Whether a method can be used: always, but for the kinds of spells you have switched off. */
	private boolean on(Method m)
	{
		return m.group == null || settings.spells.contains(m.group);
	}

	boolean on(Option option)
	{
		return option.path.stream().allMatch(this::on);
	}

	/** What the method makes, if that can be used further with what's switched on, else null. */
	private BankedXpData.Item goesTo(BankedXpData.Item item, Method m)
	{
		BankedXpData.Item next = makes(skill, item, m);
		return next == null || methods(skill, next).stream().noneMatch(x -> on(x) && !x.extra) ? null : next;
	}

	/** Xp for a pile. Seeds only count by the whole patch. */
	private double xpOf(BankedXpData.Item item, Method m, long amount)
	{
		return m.crop == null ? amount * each(item, m) : amount / m.crop.perPatch * patch(item, m);
	}

	/** Xp for one of an item, with your gear. */
	double each(BankedXpData.Item item, Method m)
	{
		return (m.key.equals(ThievingItems.HOUSE_KEYS) ? ThievingItems.perKey(level)
			: m.key.startsWith(Mixology.KEY) ? Mixology.perPaste(m.key, level)
			: m.key.endsWith(Runes.OURANIA) ? m.xp / Runes.OURANIA_XP * Runes.ouraniaXp(level) : m.xp) * gear.times(item, m);
	}

	/** Whether you needn't bring this one of a spell's runes: the best staff or tome you have gives it. */
	boolean freeRune(int[][] runes, int runeId)
	{
		return Runes.isIn(runeId, Runes.fromStaff(runes, owned));
	}

	/** How many of its product a pile makes: runes go by your level and the raiments of the Eye. */
	long made(Step s)
	{
		return (long) Math.floor(s.amount * s.method.outputQty * (skill.equals("Runecraft") ? Runes.perEssence(s.method.key, level, owned) : 1) + 1e-6);
	}

	/** Xp for a patch of a crop, with your gear. */
	double patch(BankedXpData.Item item, Method m)
	{
		return m.crop.xp(level, gear.yield(m.crop)) * gear.times(item, m);
	}

	/** The skills it covers, in alphabetical order. */
	static List<String> skills()
	{
		Set<String> out = new java.util.TreeSet<>(BankedXpData.skills());
		out.addAll(BankedXpData.moreSkills());
		return new ArrayList<>(out);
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
		for (BankedXpData.Item other : items(skill))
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

	private static final Map<BankedXpData.Item, List<Method>> METHODS = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());

	/** The ways to use an item: new ones each time, as "stop" is set on them. */
	static List<Method> methods(String skill, BankedXpData.Item item)
	{
		List<Method> all = METHODS.get(item);
		if (all == null)
		{
			all = listMethods(skill, item);
			METHODS.put(item, all);
		}
		List<Method> out = new ArrayList<>();
		all.forEach(m -> out.add(new Method(m)));
		return out;
	}

	/** The items a material can become, in any number of steps, and itself. */
	static Set<String> becomes(String skill, String material)
	{
		Set<String> out = new HashSet<>();
		java.util.Deque<BankedXpData.Item> todo = new java.util.ArrayDeque<>();
		items(skill).stream().filter(i -> i.name.equals(material)).forEach(todo::add);
		while (!todo.isEmpty())
		{
			BankedXpData.Item item = todo.remove();
			if (out.add(item.name))
			{
				methods(skill, item).stream().map(m -> makes(skill, item, m)).filter(java.util.Objects::nonNull).forEach(todo::add);
			}
		}
		return out;
	}

	private static List<Method> listMethods(String skill, BankedXpData.Item item)
	{
		List<Method> out = new ArrayList<>();
		String offering = offering(skill, item);
		for (BankedXpData.Activity a : item.activities)
		{
			if (a.name.equals("SERUM_207") || a.name.endsWith("_TAR"))
			{
				continue; // a quest's potion (the Herblore tab leaves those out too) and ammo for salamanders
			}
			String own = offering != null && a == item.activities.get(0) ? offering.equals("bones") ? "Bury" : "Scatter" : null;
			out.add(new Method(a.name, own != null ? own : MethodNames.full(a.name, a.display),
				own != null ? own : MethodNames.button(item, a.name, a.display), a.level, a.xp, a, null, a.extra));
		}
		if (offering != null)
		{
			BankedXpData.Activity a = item.activities.get(0);
			if (offering.equals("ashes"))
			{
				out.add(new Method(DEMONIC, "Demonic offering", "Demonic offering", a.level, a.xp * 3, null, null, true));
			}
			else
			{
				out.add(new Method(SINISTER, "Sinister offering", "Sinister offering", a.level, a.xp * 3, null, null, true));
				out.add(new Method(GILDED, "Gilded altar (lit)", "Gilded altar (lit)", a.level, a.xp * 3.5, null, null, true));
				if (!a.name.startsWith("STRYKEWYRM")) // it lists its own bonemeal
				{
					out.add(new Method(ECTO, "Ectofuntus", "Ectofuntus", a.level, a.xp * 4, null, null, true));
				}
				out.add(new Method(WILDY, "Wilderness altar", "Wilderness altar", a.level, a.xp * 7, null, null, true)); // half the bones are kept
			}
		}
		for (Wood wood : Wood.values())
		{
			if (wood.logs.equals(item.name))
			{
				out.add(new Method(TOTEM, "Vale Totems", "Vale Totems", wood.level, 0, null, wood, true));
			}
		}
		return out;
	}

	/** What a method is called on a button in this material's row. */
	static String button(BankedXpData.Item material, Method m)
	{
		return m.listed == null ? m.button : MethodNames.button(material, m.key, m.listed);
	}

	/** What it's called in a row without a list: the material's name is in it, as the only word that tells rows apart. */
	static String only(BankedXpData.Item material, Method m)
	{
		return m.listed == null ? m.button : MethodNames.only(material, m.key, m.listed);
	}

	/** A choice in a material's list: a method, or several in a row (cut the bow, then string it). */
	static final class Option
	{
		final String key; // method keys: "A" , "A>B" goes on with B, "A." stops there, "A>" goes on as chosen for what it makes
		final String name;
		final List<Method> path;

		private Option(String key, String name, List<Method> path)
		{
			this.key = key;
			this.name = name;
			this.path = new ArrayList<>(path);
		}
	}

	/** What the method makes, if that can be used further in this skill, else null. */
	private static BankedXpData.Item makes(String skill, BankedXpData.Item item, Method m)
	{
		if (m.outputId == 0)
		{
			return null;
		}
		BankedXpData.Item next = byId(skill, m.outputId);
		return next == null || next == item || next.activities.isEmpty() ? null : next;
	}

	/**
	 * The choices for a material. Where what you make has one further use, stopping and going on are choices of their own:
	 * "Yew shortbow (u)" and "Yew shortbow". Where it has several, those have a list of their own, and "only" stops before it.
	 * Steps without xp (planks, unfinished potions) aren't worth stopping at.
	 */
	static List<Option> options(String skill, BankedXpData.Item item)
	{
		return OPTIONS.computeIfAbsent(item, it -> Collections.unmodifiableList(workOutOptions(skill, it)));
	}

	private static final Map<BankedXpData.Item, List<Option>> OPTIONS = new java.util.concurrent.ConcurrentHashMap<>();

	private static List<Option> workOutOptions(String skill, BankedXpData.Item item)
	{
		List<Option> out = new ArrayList<>();
		for (Method m : methods(skill, item))
		{
			String key = "";
			List<Method> path = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			BankedXpData.Item at = item;
			while (true)
			{
				path.add(m);
				seen.add(at.name);
				BankedXpData.Item next = makes(skill, at, m);
				if (next == null || seen.contains(next.name))
				{
					out.add(new Option(key + m.key, button(item, m), path));
					break;
				}
				if (ownRow(next)) // (what you do with those is chosen in their own row)
				{
					out.add(new Option(key + m.key, button(item, m), path));
					break;
				}
				List<Method> further = methods(skill, next);
				if (further.size() > 1)
				{
					out.add(new Option(key + m.key + (m.xp > 0 ? ">" : ""), button(item, m) + (m.xp > 0 ? MethodNames.goesOn(skill, m.key) : ""), path));
					if (m.xp > 0)
					{
						out.add(new Option(key + m.key + ".", button(item, m) + MethodNames.stops(skill, m.key), path));
					}
					break;
				}
				if (m.xp > 0)
				{
					out.add(new Option(key + m.key + ".", button(item, m), path));
				}
				key += m.key + ">";
				at = next;
				m = further.get(0);
			}
		}
		// The same thing made another way (cheese from milk, or from the butter you churn first): say so
		for (int i = 0; i < out.size(); i++)
		{
			Option o = out.get(i);
			if (o.path.size() > 1 && out.stream().anyMatch(x -> x != o && x.name.equals(o.name) && x.path.size() < o.path.size()))
			{
				out.set(i, new Option(o.key, o.name + " (" + o.path.get(0).button.replace("Churn ", "").toLowerCase() + ")", o.path));
			}
		}
		return out;
	}

	/** The key of the option in use for an item. */
	String optionInUse(BankedXpData.Item item)
	{
		StringBuilder key = new StringBuilder();
		Set<String> seen = new HashSet<>();
		while (true)
		{
			seen.add(item.name);
			Method m = chosen(item);
			key.append(m.key);
			BankedXpData.Item next = makes(skill, item, m);
			if (next == null || seen.contains(next.name) || ownRow(next))
			{
				return key.toString();
			}
			if (m.stop || goesTo(item, m) == null)
			{
				return key.append('.').toString();
			}
			if (methods(skill, next).size() > 1)
			{
				return key.append(m.xp > 0 ? ">" : "").toString();
			}
			key.append('>');
			item = next;
		}
	}

	/** Picks an option ("A>B.") for an item: each method in it goes to the item it's for. */
	private static void usePath(String skill, BankedXpData.Item item, String key, Map<String, String> chosen)
	{
		for (String part : key.split("(?<=>)"))
		{
			String method = part.replaceAll("[.>]$", "");
			Method m = item == null ? null : methods(skill, item).stream().filter(x -> x.key.equals(method)).findFirst().orElse(null);
			if (m == null)
			{
				return;
			}
			chosen.put(item.name, part);
			item = makes(skill, item, m);
		}
	}

	/** Picks a method for an item, and for all bones (or ashes) alike. Burying or scattering just forgets the choice. */
	static void use(String skill, String itemName, String key, Map<String, String> chosen)
	{
		if (itemName.endsWith(DECORATION))
		{
			if (key.equals(BANKED_FIRST))
			{
				chosen.remove(itemName);
			}
			else
			{
				chosen.put(itemName, key);
			}
			return;
		}
		for (BankedXpData.Item item : items(skill))
		{
			if (!item.name.equals(itemName))
			{
				continue;
			}
			if (key.contains(">") || key.endsWith("."))
			{
				usePath(skill, item, key, chosen);
				return;
			}
			// Unfinished potions instead of paste: then those aren't for paste either
			Method now = methods(skill, item).stream().filter(m -> m.key.equals(key)).findFirst().orElse(null);
			BankedXpData.Item next = now == null ? null : makes(skill, item, now);
			if (next != null && methods(skill, next).stream().anyMatch(m -> m.key.equals(chosen.get(next.name)) && direct(skill, item, m) != null))
			{
				chosen.remove(next.name);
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

	/** Cleans all herbs one way: "CLEAN_", "DEGRIME_" or "NARDAH_CLEAN_". */
	static void clean(String way, Map<String, String> chosen)
	{
		for (BankedXpData.Item item : items("Herblore"))
		{
			methods("Herblore", item).stream().filter(m -> item.name.startsWith("GRIMY_") && m.key.startsWith(way))
				.forEach(m -> chosen.put(item.name, m.key + ">"));
		}
	}

	/** What the first step you can't do yet needs, or null. */
	String missingLevel(Option option)
	{
		return option.path.stream().map(this::missingLevel).filter(java.util.Objects::nonNull).findFirst().orElse(null);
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
	 * your level is too low for all, the lowest one. Null if it's only for spells that are switched off.
	 */
	private Method chosen(BankedXpData.Item item)
	{
		Method m = pick(item, settings.method.getOrDefault(item.name, ""));
		BankedXpData.Item next = m == null || m.stop ? null : makes(skill, item, m);
		if (next == null || SHARED.contains(next.itemId))
		{
			return m;
		}
		// Unfinished potions set to become paste: herbs you have go straight into paste, it's as much
		Method direct = direct(skill, item, pick(next, settings.method.getOrDefault(next.name, "")));
		if (direct == null || !on(direct))
		{
			return m;
		}
		direct.stop = false;
		return direct;
	}

	/** An item's own method for the shared product (paste) that a method of what it's made into gives, or null. */
	static Method direct(String skill, BankedXpData.Item item, Method later)
	{
		return later == null || !SHARED.contains(later.outputId) ? null
			: methods(skill, item).stream().filter(m -> m.outputId == later.outputId).findFirst().orElse(null);
	}

	private Method pick(BankedXpData.Item item, String saved)
	{
		String picked = saved.replaceAll("[.>]$", "");
		boolean plain = skill.equals("Prayer") || skill.equals("Construction") || skill.equals("Smithing")
			|| skill.equals("Magic") || skill.equals("Runecraft") // (in the list's own order)
			|| skill.equals("Herblore") && !item.name.endsWith("_UNF");
		Method first = null;
		Method best = null;
		Method lowest = null;
		for (Method m : methods(skill, item))
		{
			if (!on(m))
			{
				continue;
			}
			if (m.key.equals(picked))
			{
				// (without a mark: picked before stopping was a choice; an unstrung bow was meant to stay one)
				BankedXpData.Item next = saved.endsWith(">") ? null : makes(skill, item, m);
				m.stop = next != null && !ownRow(next) && (saved.endsWith(".") || m.xp > 0 && methods(skill, next).size() == 1);
				return m;
			}
			if (m.extra || skill.equals("Herblore") && SHARED.contains(m.outputId)) // (paste is for a minigame)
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
		BankedXpData.Item item = byId(skill, itemId); // (an item id can be in several skills: logs)
		return item == null ? "#" + itemId : item.name;
	}

	private static final int WINE = 1993;
	private static final int SUNFIRE_WINE = 29382;
	private static final int SHARDS_PER_WINE = 400;

	/** What else a method takes for a pile. Banked Experience leaves some out, or has them per item; these are the wiki's. */
	private List<long[]> with(BankedXpData.Item item, Method m, long amount, IntUnaryOperator have)
	{
		if (item.name.equals("BLESSED_BONE_SHARDS"))
		{
			amount = (long) Math.ceil(amount * gear.times(item, m) - 1e-6); // shards you keep take wine again
		}
		List<long[]> out = new ArrayList<>();
		String key = m.listed == null ? m.key : m.listed;
		if (m.key.equals("BLESSED_BONE_SHARDS_WINE"))
		{
			some(out, WINE, amount, 1, SHARDS_PER_WINE);
		}
		else if (m.key.equals("BLESSED_BONE_SHARDS_SUNFIRE_WINE"))
		{
			// Mixed wine first, then plain wine with 2 splinters each. (Once blessed it can't be banked.)
			long wines = (amount + SHARDS_PER_WINE - 1) / SHARDS_PER_WINE;
			long mixed = Math.min(wines, have.applyAsInt(SUNFIRE_WINE));
			some(out, SUNFIRE_WINE, mixed, 1, 1);
			some(out, WINE, wines - mixed, 1, 1);
			some(out, 28924, wines - mixed, 2, 1); // sunfire splinters
		}
		else if (key.equals(SINISTER) || key.equals("Sinister offering"))
		{
			some(out, 565, amount, 1, 3); // blood and wrath runes
			some(out, 21880, amount, 1, 3);
		}
		else if (key.equals(DEMONIC))
		{
			some(out, 566, amount, 1, 3); // soul and wrath runes
			some(out, 21880, amount, 1, 3);
		}
		else if (key.equals(ECTO) || key.equals("Ectofuntus"))
		{
			some(out, 4286, amount, 1, 1); // bucket of slime
		}
		else if (m.key.endsWith("_SQUIRK"))
		{
			some(out, 1919, (long) Math.floor(amount * m.outputQty), 1, 1); // a beer glass for each juice, not each sq'irk
		}
		else if (key.startsWith("Nardah clean "))
		{
			some(out, 995, amount, 200, 1);
		}
		else if (key.startsWith("Degrime "))
		{
			some(out, 561, amount, 2, 27); // nature runes, a full inventory a cast; earth comes from a staff
		}
		else
		{
			int free = skill.equals("Magic") ? Runes.fromStaff(m.secondaries, owned) : 0;
			for (int[] s : m.secondaries)
			{
				if (!Runes.isIn(s[0], free))
				{
					some(out, s[0], gear.need(skill, s[0], amount * s[1]), 1, s.length > 2 ? s[2] : 1);
				}
			}
			if (m.key.contains("GLASS_SPELL"))
			{
				some(out, 9075, amount, 2, m.key.contains("_18") ? 3 : m.key.endsWith("_12") ? 2 : 13); // astral runes
			}
		}
		return out;
	}

	private static void some(List<long[]> out, int itemId, long amount, int each, int per)
	{
		if (amount > 0)
		{
			out.add(new long[]{itemId, (amount * each + per - 1) / per});
		}
	}

	/** Something to cut from the logs for a totem. */
	static final class Decoration
	{
		final int id;
		final String name;
		final double xp;
		final int logs;
		final List<Method> path; // cut, and string it; empty for what Banked Experience doesn't have

		private Decoration(int id, String name, double xp, int logs, Method... path)
		{
			this.id = id;
			this.name = name;
			this.xp = xp;
			this.logs = logs;
			this.path = Arrays.asList(path);
		}
	}

	static final String BANKED_FIRST = "@BANKED"; // instead of a decoration: all kinds you have, then what's cut

	/** Update 6 could leave out single items with a click. A row that starts with one is crossed out now; the others count again. */
	static void crossLeftOut(java.util.Collection<String> off, List<String> crossed)
	{
		for (String key : off)
		{
			if (!key.startsWith("+") && !key.startsWith("#") && crossed.stream().noneMatch(r -> Arrays.asList(r.split("\\+")).contains(key)))
			{
				crossed.add(key);
			}
		}
	}

	/** If you picked what to decorate these logs' totems with. */
	boolean decorationPicked(BankedXpData.Item logs)
	{
		return settings.method.containsKey(logs.name + DECORATION);
	}

	static final String DECORATION = "@DECORATION"; // after the logs' name: the item id of what you picked to cut
	static final int BOW_STRING = 1777;

	/** What you can cut from these logs to decorate totems with (OSRS Wiki, "Template:Vale Totem creation"). */
	static List<Decoration> decorations(String skill, BankedXpData.Item logs, Wood wood)
	{
		List<Decoration> out = new ArrayList<>();
		if (wood.cutId != 0)
		{
			out.add(new Decoration(wood.cutId, "Hiking staff", wood.cutXp, 1));
		}
		for (Method m : methods(skill, logs))
		{
			if (m.outputQty > 1 || Arrays.stream(wood.decorations).noneMatch(id -> id == m.outputId))
			{
				continue;
			}
			int each = (int) Math.round(1 / m.outputQty); // a shield takes 2 logs
			out.add(new Decoration(m.outputId, button(logs, m), m.xp * each, each, m));
			BankedXpData.Item made = makes(skill, logs, m);
			for (Method then : made == null ? new ArrayList<Method>() : methods(skill, made))
			{
				if (Arrays.stream(wood.decorations).anyMatch(id -> id == then.outputId))
				{
					out.add(new Decoration(then.outputId, button(made, then), m.xp + then.xp, 1, m, then));
				}
			}
		}
		return out;
	}

	String missingLevel(Decoration d)
	{
		return d.path.stream().map(this::missingLevel).filter(java.util.Objects::nonNull).findFirst().orElse(null);
	}

	/** What's cut for totems when the bank runs out: your pick, else the best one log makes one of at your level. */
	Decoration decoration(BankedXpData.Item logs, Wood wood)
	{
		String picked = settings.method.get(logs.name + DECORATION);
		return decorations(skill, logs, wood).stream().filter(d -> String.valueOf(d.id).equals(picked)).findFirst()
			.orElseGet(() -> bestDecoration(logs, wood));
	}

	Decoration bestDecoration(BankedXpData.Item logs, Wood wood)
	{
		Decoration best = null;
		for (Decoration d : decorations(skill, logs, wood))
		{
			if (d.logs == 1 && d.path.size() < 2 && missingLevel(d) == null && (best == null || d.xp > best.xp))
			{
				best = d;
			}
		}
		return best;
	}

	private Totems totems(BankedXpData.Item logs, Wood wood, long amount, IntUnaryOperator have, Decoration cut, boolean picked)
	{
		Totems t = new Totems();
		Map<Integer, Integer> banked = new LinkedHashMap<>();
		long decorations = 0;
		for (int id : wood.decorations)
		{
			int n = hidden.contains(key(id, skill)) ? 0 : have.applyAsInt(id);
			if (n > 0)
			{
				t.banked.add(id);
			}
			if (n > 0 && picked && cut != null && id != cut.id) // once you pick a kind only that one counts
			{
				t.offered.add(id);
			}
			else if (n > 0)
			{
				banked.put(id, n);
				decorations += n;
			}
		}
		if (cut != null)
		{
			t.cutId = cut.id;
			t.cutXp = cut.xp;
			t.logs = cut.logs;
			t.strung = cut.path.size() > 1;
		}
		t.made = 4 * amount <= decorations ? amount : (amount + t.logs * decorations) / (1 + 4L * t.logs);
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
		List<BankedXpData.Item> items = items(skill);
		Map<String, Step> steps = new LinkedHashMap<>();
		Map<Integer, Integer> reserved = new HashMap<>(); // stacks to alch, banked decorations that go on totems, bars for the foundry
		Map<Integer, Integer> elsewhere = new HashMap<>(); // of those, all but the bars, which keep their row
		if (skill.equals("Smithing") && settings.foundry.on)
		{
			foundry = new Foundry(settings.foundry, have, level);
			total += foundry.xp();
			reserved.putAll(foundry.used); // what goes in swords isn't smithed too
		}
		if (skill.equals("Magic") && settings.spells.contains(ALCHEMY))
		{
			for (int id : settings.alch)
			{
				if (have.applyAsInt(id) > 0 && !hidden.contains(ALCH + id))
				{
					alched.put(id, have.applyAsInt(id));
					total += alchNeeds == null ? alchXp * have.applyAsInt(id) : 0;
				}
			}
			reserved.putAll(alched);
			elsewhere.putAll(alched);
		}
		for (BankedXpData.Item item : items)
		{
			if (item.activities.isEmpty())
			{
				continue;
			}
			Step s = new Step();
			s.item = item;
			s.method = chosen(item);
			if (s.method == null)
			{
				continue;
			}
			s.needs = missingLevel(s.method);
			Decoration cut = s.method.totem == null ? null : decoration(item, s.method.totem);
			s.needs = s.needs == null && cut != null ? missingLevel(cut) : s.needs;
			s.status = isHidden(item) ? Status.OFF : s.needs != null ? Status.LEVEL : Status.COUNTED;
			s.amount = have.applyAsInt(item.itemId);
			s.shown = s.amount;
			if (s.method.totem != null && s.needs == null && !isHidden(item) && s.amount > 0)
			{
				s.totems = totems(item, s.method.totem, s.amount, have, cut, decorationPicked(item));
				s.totems.used.forEach((id, n) -> elsewhere.merge(id, n, Integer::sum));
				s.totems.used.forEach((id, n) -> reserved.merge(id, n, Integer::sum));
			}
			steps.put(item.name, s);
		}
		for (Step s : steps.values())
		{
			s.amount -= reserved.getOrDefault(s.item.itemId, 0);
			s.shown -= elsewhere.getOrDefault(s.item.itemId, 0);
			if (s.shown <= 0 && settings.had.contains(s.item.itemId))
			{
				s.shown = 1; // laid out as if there was still one
				ranOut.add(s);
			}
		}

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
		Map<Step, Integer> feeders = new HashMap<>(); // how many kinds you have, or make, become it
		Set<Step> live = new HashSet<>();
		for (Step s : steps.values())
		{
			for (Step t = s; t != null && (t != s || t.shown > 0) && live.add(t); t = next(t, steps))
			{
				Step next = next(t, steps);
				if (next != null)
				{
					feeders.merge(next, 1, Integer::sum);
				}
			}
		}
		Map<Step, Step> start = new HashMap<>(); // step -> the first of its row, if it isn't that itself
		List<Step> shared = new ArrayList<>(); // used for several rows together: these have a row of their own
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
			if (next != null && live.contains(s) && todo.contains(next))
			{
				if (ownRow(next.item) || feeders.get(next) > 1 || settings.had.contains(next.item.itemId))
				{
					s.feeds = next;
					if (!shared.contains(next))
					{
						shared.add(next);
					}
				}
				else
				{
					start.put(next, start.getOrDefault(s, s));
				}
			}
			s.shown = s.status == Status.COUNTED ? Math.max(s.shown, s.amount) : s.shown;
			if (s.shown > 0 && s.needs == null && !isHidden(s.item))
			{
				s.shownWith = with(s.item, s.method, s.shown, have);
				if (s.totems != null && s.totems.strung)
				{
					s.shownWith.add(new long[]{BOW_STRING, 1});
				}
				if (next != null && todo.contains(next))
				{
					next.shown += (long) Math.floor(s.shown * s.method.outputQty);
					made.add(next.item.name);
				}
			}
			if (!s.counts())
			{
				continue;
			}
			s.with = with(s.item, s.method, s.amount, have);
			if (s.totems != null && s.totems.strung)
			{
				some(s.with, BOW_STRING, s.totems.cut, 1, 1);
			}
			s.xp = s.totems != null ? s.totems.made * s.method.totem.xp + s.totems.cut * s.totems.cutXp : xpOf(s.item, s.method, s.amount);
			if (next != null && todo.contains(next) && (s.feeds == null || !isCrossed(start.getOrDefault(s, s).item)))
			{
				next.amount += (long) Math.floor(s.amount * s.method.outputQty);
				if (s.feeds != null)
				{
					next.madeFrom.add(s);
				}
			}
		}

		Set<String> shown = new HashSet<>();
		for (boolean loops : new boolean[]{false, true}) // second time: loops, which have no first step
		{
			for (Step s : steps.values())
			{
				boolean keep = settings.keep.contains(s.item.itemId);
				if (s.shown <= 0 && !keep || isHidden(s.item) || shown.contains(s.item.name))
				{
					continue;
				}
				if (!loops && made.contains(s.item.name) && !shared.contains(s))
				{
					continue;
				}
				Row row = new Row();
				for (Step t = s; t != null && (t.shown > 0 || keep && t == s) && !isHidden(t.item) && shown.add(t.item.name); t = t.feeds != null ? null : next(t, steps))
				{
					row.steps.add(t);
					row.xp += t.xp;
				}
				row.crossed = isCrossed(row.first().item);
				total += row.crossed ? 0 : row.xp;
				rows.add(row);
			}
		}
		for (Step s : shared) // goes after the last row that feeds it
		{
			Row row = rows.stream().filter(r -> r.first() == s).findFirst().orElse(null);
			if (row != null && rows.stream().anyMatch(r -> r.last().feeds == s))
			{
				rows.remove(row);
				int last = 0;
				for (int i = 0; i < rows.size(); i++)
				{
					last = rows.get(i).last().feeds == s ? i : last;
				}
				rows.add(last + 1, row);
			}
		}
		rows.sort(java.util.Comparator.comparingInt(r -> SHARED.contains(r.first().item.itemId) ? SHARED.indexOf(r.first().item.itemId) : SHARED.size()));
		if (skill.equals("Herblore"))
		{
			List<String> order = new ArrayList<>(); // the same herb order in both groups
			items(skill).stream().filter(Calculator::isUnfinished).forEach(i -> order.add(i.name));
			rows.sort(java.util.Comparator.<Row>comparingInt(r -> potionGroup(r.first().item))
				.thenComparingInt(r -> potionGroup(r.first().item) == 0 ? 0 : pasteOrder(r.first().item)).thenComparingInt(r -> potionGroup(r.first().item) == 0 ? 0
				: becomes(skill, r.first().item.name).stream().mapToInt(order::indexOf).filter(i -> i >= 0).min().orElse(order.size())));
		}
		if (skill.equals("Farming"))
		{
			rows.sort(java.util.Comparator.<Row>comparingInt(r -> FarmingSeeds.group(r.first().item)).thenComparingInt(r -> r.first().method.level)
				.thenComparing(r -> r.first().item.name));
		}
	}

	/** What a row ends up as when you have the levels: also what comes after the step you can't do yet. */
	static final class Plan
	{
		BankedXpData.Item item; // what the last method is for
		Method method;
		long made; // how many of its product
		String needs; // the highest level missing on the way, or null
	}

	Plan plan(Row row)
	{
		Plan p = new Plan();
		int highest = 0;
		for (Step s : row.steps)
		{
			if (s.needs != null && s.method.level > highest)
			{
				p.needs = s.needs;
				highest = s.method.level;
			}
		}
		Step last = row.last();
		p.item = last.item;
		p.method = last.method;
		p.made = made(last);
		Set<String> seen = new HashSet<>();
		while (last.feeds == null && !p.method.stop && seen.add(p.item.name))
		{
			BankedXpData.Item next = goesTo(p.item, p.method);
			Method then = next == null || ownRow(next) || isHidden(next) ? null : chosen(next);
			if (then == null)
			{
				break;
			}
			p.item = next;
			p.method = then;
			p.made = (long) Math.floor(p.made * then.outputQty);
			String needs = missingLevel(then);
			if (needs != null && then.level > highest)
			{
				p.needs = needs;
				highest = then.level;
			}
		}
		return p;
	}

	static boolean isCleanHerb(int itemId)
	{
		BankedXpData.Item item = byId("Herblore", itemId);
		return item != null && methods("Herblore", item).stream().anyMatch(m -> SHARED.contains(m.outputId)) && !item.name.endsWith("_UNF");
	}

	/** Unfinished potions, and the shared products: always a row of their own, for what's banked and what other rows make. */
	static boolean ownRow(BankedXpData.Item item)
	{
		return SHARED.contains(item.itemId) || isUnfinished(item);
	}

	static boolean isUnfinished(BankedXpData.Item item)
	{
		return item.skill.equals("Herblore") && item.name.endsWith("_UNF");
	}

	static final List<String> POTION_GROUPS = Arrays.asList("Mastering Mixology", "Herbs", "Unfinished potions", "Other");

	private static final List<String> PASTES = Arrays.asList("MOX_PASTE", "LYE_PASTE", "AGA_PASTE");

	/** Herblore: herbs for the same paste go together, so the pastes line up in one color. */
	static int pasteOrder(BankedXpData.Item item)
	{
		return becomes("Herblore", item.name).stream().mapToInt(PASTES::indexOf).filter(i -> i >= 0).min().orElse(PASTES.size());
	}

	/** Herblore: which of those a row is in. */
	static int potionGroup(BankedXpData.Item item)
	{
		return isShared(item) ? 0 : item.name.startsWith("GRIMY_") || item.name.endsWith("_CORAL") || isCleanHerb(item.itemId) ? 1
			: isUnfinished(item) || item.name.equals("HAEMOSTATIC_POULTICE") ? 2 : 3;
	}

	static boolean isShared(BankedXpData.Item item)
	{
		return SHARED.contains(item.itemId);
	}

	private boolean isCrossed(BankedXpData.Item item)
	{
		return settings.crossed.stream().anyMatch(r -> Arrays.asList(r.split("\\+")).contains(item.name));
	}

	/** Where what a step makes goes. */
	private Step next(Step s, Map<String, Step> steps)
	{
		if (s.method.outputId == 0 || s.method.stop || s.needs != null || isHidden(s.item))
		{
			return null;
		}
		Step next = steps.get(key(s.method.outputId, skill));
		return next == s ? null : next;
	}

	/** What this step's whole pile would give with another option. */
	double xpWith(Step s, Option option, IntUnaryOperator have)
	{
		Method m = option.path.get(0);
		if (m.totem == null)
		{
			double xp = 0;
			long n = s.amount;
			Set<String> seen = new HashSet<>();
			seen.add(s.item.name);
			BankedXpData.Item at = s.item;
			for (Method step : option.path)
			{
				xp += xpOf(at == null ? s.item : at, step, n);
				n = (long) Math.floor(n * step.outputQty);
				at = at == null ? null : goesTo(at, step);
			}
			// It goes on: what the next material's own choice gives
			while (!option.key.endsWith(".") && at != null && seen.add(at.name))
			{
				// (choosing unfinished potions means not going straight into paste: they get their usual use)
				Method then = direct(skill, s.item, chosen(at)) != null ? pick(at, "") : chosen(at);
				if (missingLevel(then) != null)
				{
					break;
				}
				xp += xpOf(at, then, n);
				n = (long) Math.floor(n * then.outputQty);
				at = then.stop ? null : goesTo(at, then);
			}
			return xp;
		}
		return xpWith(s, m.totem, decoration(s.item, m.totem), decorationPicked(s.item), have);
	}

	/** What this step's logs would give as totems with another decoration. */
	double xpWith(Step s, Wood wood, Decoration cut, boolean picked, IntUnaryOperator have)
	{
		Totems t = totems(s.item, wood, s.amount, have, cut, picked);
		return t.made * wood.xp + t.cut * t.cutXp;
	}

	// --------------------------------------------------------------------------------------------------------- goal

	/** Whether the row is only still there because you had some when the tab was opened. */
	boolean ranOut(Row row)
	{
		return row.first().amount <= 0 && ranOut.contains(row.first());
	}

	private final Set<Step> ranOut = new HashSet<>();

	int goal()
	{
		return settings.goal;
	}

	/** Xp still missing for the goal after using everything counted; 0 if reached or not known. */
	long missingXp()
	{
		return settings.goal <= 1 || settings.xp < 0 ? 0
			: Math.max(0, (long) Math.ceil(net.runelite.api.Experience.getXpForLevel(settings.goal) - settings.xp - total));
	}

	/** How many more of a row's first counted item the goal takes, 0 if none (or if it gives no xp). */
	long moreForGoal(Row row)
	{
		long missing = missingXp();
		Step first = row.counted();
		if (missing <= 0 || row.crossed || first == null)
		{
			return 0;
		}
		if (first.totems != null)
		{
			return (long) Math.ceil(missing / (first.method.totem.xp + 4 * first.totems.cutXp)) * (1 + 4 * first.totems.logs); // the log and 4 decorations
		}
		FarmingSeeds.Crop crop = first.method.crop;
		if (crop != null) // whole patches, less the seeds that are left over
		{
			return (long) Math.ceil(missing / patch(first.item, first.method)) * crop.perPatch - first.amount % crop.perPatch;
		}
		double each = 0;
		double n = 1;
		for (Step s : row.steps.subList(row.steps.indexOf(first), row.steps.size()))
		{
			if (s.status != Status.COUNTED)
			{
				break;
			}
			each += n * each(s.item, s.method);
			n *= s.method.outputQty;
		}
		for (Step s = row.last().feeds; s != null && s.status == Status.COUNTED && !isCrossed(s.item); s = s.feeds)
		{
			each += n * each(s.item, s.method);
			n *= s.method.outputQty;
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
