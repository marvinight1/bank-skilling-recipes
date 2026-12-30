package com.marvinight.bankexpansion;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import net.runelite.client.ui.FontManager;

/** How the Calculator tab looks: its rows, and the texts and buttons drawn in the free space beside the items. */
final class CalculatorView
{
	/** A text or button. x and y count from the row's first item. */
	static final class Text
	{
		final int row;
		final int x;
		final int y;
		final int width;
		final String text;
		String right; // drawn at the right end (a method's xp)
		int rightColor; // 0: green on a button, else the text's
		int color = WHITE;
		String action; // makes it a button: see BankWindowExpansionPlugin.calculatorAction
		boolean on; // a button that's picked
		boolean off; // a button that does nothing now
		String tip;
		int eye; // drawn as an eye instead of the text: 1 open, 2 with a line through it

		Text(int row, int x, int y, int width, String text)
		{
			this.row = row;
			this.x = x;
			this.y = y;
			this.width = width;
			this.text = text;
		}
	}

	static final int WHITE = 0xE6E1D7;
	static final int GREEN = 0x78E678;
	static final int RED = 0xEB5046;
	static final int YELLOW = 0xFFE04A;
	static final int GREY = 0xA59B87;
	private static final int OFF_TEXT = 0x7D735F;

	private static final int COL_W = 48;
	private static final int LINE_H = 18; // two to a bank row: buttons of 16 high, the same gap everywhere
	private static final int WIDTH = SectionBuilder.COLUMNS * COL_W - 6;
	private static final int HALF = (WIDTH + 4) / 2; // lists have two columns
	private static final int BESIDE_METHOD = 4; // items of a material's row before its method; the rest goes under them
	private static final int METHOD_X = BESIDE_METHOD * COL_W;
	private static final int METHOD_W = WIDTH - METHOD_X - 20; // up to the eye and the x
	private static final int MAX_CELLS = 2 * BESIDE_METHOD;

	final List<Text> texts = new ArrayList<>();
	static final String MATERIALS = "materials"; // sections with an Edit of their own
	static final String FOUNDRY = "foundry";
	static final String ALCHEMY = "alchemy";
	private String editing; // the section where clicks choose what counts; everywhere else they withdraw
	int editFrom; // its bank rows
	int editTo;
	private int lastRow; // of items, so far

	/** Item position -> key of a material you switch on or off by clicking it while its section is edited. */
	final Map<Integer, String> toggles = new HashMap<>();
	final Set<Integer> leftOut = new HashSet<>(); // of those, the ones that don't count now
	/** Positions of items left out of the total: drawn dark. */
	final Set<Integer> dimmed = new HashSet<>();
	/** Positions of missing items that you'd make: faded without the red cross of a missing one. */
	final Set<Integer> made = new HashSet<>();
	/** Rows with a red line across: not in the total. */
	final Set<Integer> crossed = new HashSet<>();
	/** Item position -> how many the row needs of it, negative if the bank runs out: drawn under the item. */
	final Map<Integer, Long> needs = new HashMap<>();
	/** Item position -> where gear is that's not in the bank, drawn under it. */
	final Map<Integer, String> notes = new HashMap<>();
	/** Item position -> what it is in the sum, for hovering. */
	final Map<Integer, String> tips = new HashMap<>();

	/** Item id -> the packs of it you have, counted with it. */
	private final Map<Integer, List<SectionBuilder.BankItem>> packs = new HashMap<>();

	/** The packs an amount includes, for hovering. */
	private String packNote(int itemId)
	{
		StringBuilder out = new StringBuilder();
		packs.getOrDefault(itemId, new ArrayList<>())
			.forEach(it -> out.append(String.format("</br>Includes %,d x %s", it.quantity, it.name)));
		return out.toString();
	}

	/** How to count an item that's left out: "Click to count it", or where that is. */
	private String pick(String section, String what)
	{
		return "</br>" + (section.equals(editing) ? "Click " : "Edit ") + what;
	}

	/** A section's Edit button on its bar, at the right end or in the middle. */
	private void edit(int bar, int x, int width, String section)
	{
		boolean on = section.equals(editing);
		Text edit = add(bar, x, 9, width, on ? "Done" : "Edit", WHITE);
		edit.action = "edit|" + section;
		edit.on = on;
		edit.tip = on ? "Back to withdrawing with a click" : "Click items to count them or leave them out";
		if (on)
		{
			editFrom = bar;
			editTo = Integer.MAX_VALUE;
		}
	}

	/** The section ends here. */
	private void edited(String section)
	{
		editTo = section.equals(editing) ? lastRow + 1 : editTo;
	}

	/** Whether an item is in the section that's being edited. */
	boolean edits(int position)
	{
		int row = position / SectionBuilder.COLUMNS;
		return row >= editFrom && row < editTo;
	}

	/** Where no click may withdraw now, or null. */
	Rectangle editArea(int originX, int originY, int rowH, Rectangle view)
	{
		if (editTo <= editFrom)
		{
			return null;
		}
		int top = Math.max(view.y, originY + editFrom * rowH);
		int bottom = (int) Math.min(view.y + view.height, originY + (long) editTo * rowH);
		return bottom <= top ? null : new Rectangle(view.x, top, view.width, bottom - top);
	}

	private Text add(int row, int x, int y, int width, String text, int color)
	{
		Text t = new Text(row, x, y, width, text);
		t.color = color;
		texts.add(t);
		return t;
	}

	static CalculatorView build(SectionBuilder b, List<SectionBuilder.BankItem> items, SectionBuilder.Options options)
	{
		CalculatorView view = new CalculatorView();
		view.editing = options.calc.editing;
		if (options.calcSkill == null || Calculator.items(options.calcSkill).isEmpty())
		{
			b.calculatorBar("Pick a skill in the list");
			return view;
		}
		Map<Integer, SectionBuilder.BankItem> byReal = new HashMap<>();
		for (SectionBuilder.BankItem it : items)
		{
			byReal.putIfAbsent(it.realId, it);
		}
		// A pack counts as what's in it. (Bales of flax are already an item of their own in Crafting)
		Set<Integer> ownItems = new HashSet<>();
		Calculator.items(options.calcSkill).forEach(it -> ownItems.add(it.itemId));
		Map<Integer, Integer> packed = Packs.contents(items, ownItems);
		for (SectionBuilder.BankItem it : items)
		{
			Packs.Pack pack = Packs.of(it.name);
			if (pack != null && packed.containsKey(pack.contentId) && it.quantity > 0 && !ownItems.contains(it.realId))
			{
				view.packs.computeIfAbsent(pack.contentId, k -> new ArrayList<>()).add(it);
			}
		}
		IntUnaryOperator have = id -> (int) Math.min(Integer.MAX_VALUE,
			(long) (byReal.containsKey(id) ? byReal.get(id).quantity : 0) + packed.getOrDefault(id, 0));
		Calculator calc = new Calculator(options.calcSkill, have, options.levels, options.calc);
		view.summary(b, calc, options.calc, have);
		view.gear(b, calc, options, byReal, have);
		if (calc.skill.equals("Smithing"))
		{
			view.foundry(b, calc, byReal, options, have);
		}
		if (calc.skill.equals("Magic"))
		{
			view.spells(b, calc, items, byReal, options);
		}
		if (calc.rows.isEmpty())
		{
			b.calculatorBar(options.calc.hidden.isEmpty() ? "Nothing banked for " + calc.skill : "Nothing else banked for " + calc.skill);
		}
		else
		{
			view.materials(b, calc, options, byReal, have);
		}
		view.hiddenRows(b, calc, options);
		return view;
	}

	private void summary(SectionBuilder b, Calculator calc, Calculator.Settings settings, IntUnaryOperator have)
	{
		b.calculatorBar(calc.skill);
		int row = b.calculatorRow();
		if (settings.xp >= 0)
		{
			int now = calc.levelNow();
			int after = calc.levelAfter();
			add(row, 0, 1, 200, after > now ? "Level " + now + " now, " + after + " if you use it all" : "Level " + now + " now, same after",
				after > now ? GREEN : WHITE);
		}
		add(row, 200, 1, WIDTH - 200, "", WHITE).right = String.format("Total xp to gain: %,d", Math.round(calc.total));

		boolean goalSet = settings.goal > 1;
		Text goal = add(row, 0, 1 + LINE_H, THIRD - 4, goalSet ? "Goal: " + settings.goal : "Set a goal", WHITE);
		goal.action = "goal";
		goal.tip = "Type the level you're going for";
		if (goalSet && settings.xp >= 0)
		{
			long missing = calc.missingXp();
			goal.right = missing > 0 ? compact(missing) + " short" : "reached";
			goal.rightColor = missing > 0 ? RED : GREEN;
			goal.tip = (missing > 0 ? String.format("%,d xp short of your goal", missing) : "Enough banked for your goal") + "</br>Click to change it";
		}
	}

	static final String COUNT = "count|"; // what a click on an item does while editing; else it withdraws, as everywhere in the bank
	static final String LEAVE_OUT = "off|";

	private static final int THIRD = (WIDTH + 4) / 3;

	private static final int BESIDE = 5; // items in a row that has texts on its right

	/** Gear for the skill, to take from the bank: what you have, and the rest of an outfit where it matters. */
	private void gear(SectionBuilder b, Calculator calc, SectionBuilder.Options options, Map<Integer, SectionBuilder.BankItem> byReal, IntUnaryOperator have)
	{
		boolean bonus = Gear.pieces(calc.skill).stream().anyMatch(p -> p.bonus); // else it's the same three times
		double without = !bonus ? calc.total : new Calculator(calc.skill, have, options.levels, options.calc, Gear.Use.NONE).total;
		double with = !bonus ? calc.total : new Calculator(calc.skill, have, options.levels, options.calc, Gear.Use.OWNED).total;
		double full = !bonus ? calc.total : new Calculator(calc.skill, have, options.levels, options.calc, Gear.Use.FULL).total;
		// Whether an outfit would do something for what's here, also for what you left out
		Gear all = new Gear(calc.skill, new HashSet<>(), Gear.Use.FULL);
		boolean matters = calc.rows.stream().flatMap(r -> r.steps.stream()).anyMatch(s -> s.needs == null
			&& (all.times(s.item, s.method) > 1 || s.method.crop != null && all.yield(s.method.crop) > 0));
		List<Integer> ids = new ArrayList<>();
		List<Gear.Piece> pieces = new ArrayList<>();
		Map<Integer, Gear.Piece> handy = new java.util.LinkedHashMap<>(); // no bonus here, but the wiki suggests it: only what you have
		boolean counts = false; // you have something that changes the sums
		for (Gear.Piece p : Gear.pieces(calc.skill))
		{
			Integer mine = mine(p, options, have);
			if (mine != null && !p.bonus)
			{
				handy.put(mine, p);
				continue;
			}
			// (what you can't have yet or don't need isn't shown: the cape, goggles, other ways to go faster)
			if (mine != null || matters && (p.set || p.ids[0] == 7409 || p.ids[0] == 776))
			{
				ids.add(mine != null ? mine : p.ids[0]);
				pieces.add(p);
				counts |= mine != null && p.bonus;
			}
		}
		Set<String> trainings = new java.util.LinkedHashSet<>();
		if (calc.foundry != null)
		{
			trainings.add("Giants' Foundry");
		}
		calc.rows.forEach(r -> r.steps.stream().filter(s -> s.needs == null).forEach(s -> trainings.add(Gear.training(s.item, s.method))));
		if (calc.skill.equals("Thieving"))
		{
			trainings.add("Pickpocketing"); // (also with no keys left: it's how you get more)
		}
		trainings.remove(null);
		List<String> forWhat = new ArrayList<>();
		for (String training : trainings)
		{
			boolean any = false;
			for (Gear.Piece p : Gear.suggested(training))
			{
				Integer mine = mine(p, options, have);
				if (mine == null && p.set)
				{
					mine = p.ids[0]; // you don't have it: faded
				}
				if (mine != null && !ids.contains(mine))
				{
					handy.putIfAbsent(mine, p);
					any = true;
				}
			}
			if (any)
			{
				forWhat.add(training);
			}
		}
		if (ids.isEmpty() && handy.isEmpty())
		{
			return;
		}
		int bar = b.calculatorBar("Gear");
		if (counts)
		{
			Text on = add(bar, 2 * THIRD, 9, WIDTH - 2 * THIRD, options.calc.gearOff ? "Turn on" : "Turn off", WHITE);
			on.action = "gear";
			on.tip = options.calc.gearOff ? "Count the bonus of the gear you have" : "Work it out without gear";
		}
		int first = ids.isEmpty() ? -1 : gearRows(b, ids, pieces, options, byReal, have);
		if (!handy.isEmpty())
		{
			int row = gearRows(b, new ArrayList<>(handy.keySet()), new ArrayList<>(handy.values()), options, byReal, have);
			int x = BESIDE * COL_W;
			add(row, x, 1, WIDTH - x, "", GREY).right = "Also handy" + (forWhat.isEmpty() ? "" : " for");
			if (!forWhat.isEmpty())
			{
				Text t = add(row, x, 1 + LINE_H, WIDTH - x, "", GREY);
				t.right = forWhat.size() > 1 && FM.stringWidth(String.join(", ", forWhat)) > WIDTH - x ? forWhat.size() + " methods" : String.join(", ", forWhat);
				t.tip = "The wiki suggests these for " + String.join(", ", forWhat) + "</br>They don't change the xp here";
			}
		}
		if (matters)
		{
			boolean any = with > without;
			Text a = add(first, BESIDE * COL_W, 1, WIDTH - BESIDE * COL_W, "", !any || options.calc.gearOff ? GREY : GREEN);
			a.right = String.format("%s: %,d xp", any ? "With" : "Full set", Math.round(any ? with : full));
			a.tip = String.format("With what you have: %,d xp</br>With all of it: %,d xp", Math.round(with), Math.round(full));
			Text c = add(first, BESIDE * COL_W, 1 + LINE_H, WIDTH - BESIDE * COL_W, "", any && !options.calc.gearOff ? GREY : WHITE);
			c.right = String.format("Without: %,d xp", Math.round(without));
		}
	}

	/** Which of a piece's looks you have, one in the bank first, or null. */
	private static Integer mine(Gear.Piece p, SectionBuilder.Options options, IntUnaryOperator have)
	{
		return java.util.Arrays.stream(p.ids).filter(id -> have.applyAsInt(id) > 0).boxed().findFirst()
			.orElse(java.util.Arrays.stream(p.ids).filter(options.calc.gear::containsKey).boxed().findFirst().orElse(null));
	}

	/** Rows of gear, the first with room for texts on its right. Returns the first. */
	private int gearRows(SectionBuilder b, List<Integer> ids, List<Gear.Piece> pieces, SectionBuilder.Options options,
		Map<Integer, SectionBuilder.BankItem> byReal, IntUnaryOperator have)
	{
		int first = -1;
		int size;
		for (int from = 0; from < ids.size(); from += size)
		{
			size = from == 0 ? BESIDE : SectionBuilder.COLUMNS;
			List<Integer> part = ids.subList(from, Math.min(ids.size(), from + size));
			int row = b.calculatorItems(part, byReal, new HashMap<>(), null);
			first = first < 0 ? row : first;
			for (int c = 0; c < part.size(); c++)
			{
				int at = row * SectionBuilder.COLUMNS + c;
				int id = part.get(c);
				String where = have.applyAsInt(id) > 0 ? null : options.calc.gear.get(id);
				made.add(at); // no red cross
				if (where != null)
				{
					notes.put(at, where.startsWith(Gear.HOUSE) ? "house" : where);
				}
				tips.put(at, options.itemName.apply(id) + (have.applyAsInt(id) > 0 ? "" : where == null ? ": not in your bank, nor in your house when you last looked"
					: where.startsWith(Gear.HOUSE) ? ": in your " + where : where.equals("worn") ? ": you're wearing it" : ": in your inventory")
					+ "</br>" + pieces.get(from + c).tip);
			}
		}
		return first;
	}

	private static final int QUARTER = (WIDTH + 4) / 4;
	private static final int ALCH_STACK = 10; // smaller stacks aren't offered: gear you'd rather keep
	private static final int ALCH_MOST = 5 * SectionBuilder.COLUMNS;

	/** Magic: which kinds of spells count, and the stacks to alch. */
	private void spells(SectionBuilder b, Calculator calc, List<SectionBuilder.BankItem> items, Map<Integer, SectionBuilder.BankItem> byReal,
		SectionBuilder.Options options)
	{
		b.calculatorBar("Spells");
		int row = 0;
		for (int i = 0; i < Calculator.SPELLS.size(); i++)
		{
			String spell = Calculator.SPELLS.get(i);
			row = i % 8 == 0 ? b.calculatorRow() : row; // two lines of four
			Text t = add(row, i % 4 * QUARTER, 1 + i / 4 % 2 * LINE_H, QUARTER - 4, spell, WHITE);
			t.on = options.calc.spells.contains(spell);
			t.action = "spell|" + spell;
			t.tip = spell.equals(Calculator.ALCHEMY) ? (t.on ? "Click to leave alchemy out" : "Pick stacks to alch")
				: t.on ? "Click to leave these out" : "Click to count what you have for this";
		}
		if (!options.calc.spells.contains(Calculator.ALCHEMY))
		{
			return;
		}
		int bar = b.calculatorBar(calc.level < 55 ? "Low Alchemy" : "High Alchemy");
		long casts = calc.alched.values().stream().mapToLong(n -> n).sum();
		edit(bar, 2 * THIRD, WIDTH - 2 * THIRD, ALCHEMY);
		lastRow = bar;
		Text sum = add(bar, THIRD - 30, 9, THIRD + 24, "", calc.alchNeeds != null ? RED : casts > 0 ? GREEN : GREY);
		sum.right = calc.alchNeeds != null ? "req " + calc.alchNeeds : casts == 0 ? "Edit to pick stacks"
			: String.format("%,d xp", Math.round(casts * calc.alchXp));
		sum.tip = casts == 0 ? null : String.format("%,d casts</br>Takes %,d nature runes and %,d fire runes</br>A fire staff or tome saves the fire runes", casts, casts, casts * (calc.level < 55 ? 3 : 5));
		List<SectionBuilder.BankItem> stacks = new ArrayList<>();
		for (SectionBuilder.BankItem it : items)
		{
			if (it.quantity >= ALCH_STACK && it.haPrice > 0 && it.tradeable && it.realId != NATURE_RUNE && it.realId != 554 && byReal.get(it.realId) == it)
			{
				stacks.add(it);
			}
		}
		stacks.sort(java.util.Comparator.comparingLong(it -> it.gePrice - it.haPrice)); // the most profit first
		List<Integer> ids = new ArrayList<>();
		stacks.subList(0, Math.min(ALCH_MOST, stacks.size())).forEach(it -> ids.add(it.realId));
		calc.alched.keySet().stream().filter(id -> !ids.contains(id) && byReal.containsKey(id)).forEach(ids::add);
		for (int from = 0; from < ids.size(); from += SectionBuilder.COLUMNS)
		{
			List<Integer> part = ids.subList(from, Math.min(ids.size(), from + SectionBuilder.COLUMNS));
			lastRow = b.calculatorItems(part, byReal, new HashMap<>(), null);
			int at = lastRow * SectionBuilder.COLUMNS;
			for (int c = 0; c < part.size(); c++)
			{
				int id = part.get(c);
				SectionBuilder.BankItem it = byReal.get(id);
				boolean counts = calc.alched.containsKey(id);
				toggles.put(at + c, Calculator.ALCH + id);
				made.add(at + c);
				if (!counts)
				{
					dimmed.add(at + c);
					leftOut.add(at + c);
				}
				tips.put(at + c, String.format("%s: %s</br>High alch %,d gp, Grand Exchange %,d gp", it.name,
					counts ? String.format("%,d to alch", it.quantity) : "not alched", (long) it.haPrice, (long) it.gePrice) + (counts ? "" : pick(ALCHEMY, "to alch them")));
			}
		}
		edited(ALCHEMY);
	}

	/** Giants' Foundry: two metals, how much of each, and the banked bars and gear that go in. */
	private void foundry(SectionBuilder b, Calculator calc, Map<Integer, SectionBuilder.BankItem> byReal, SectionBuilder.Options options, IntUnaryOperator have)
	{
		int bar = b.calculatorBar("Giants' Foundry");
		Foundry f = calc.foundry;
		Foundry shows = f != null ? f : new Foundry(options.calc.foundry, have, calc.level);
		String metalsNow = "|" + shows.first.name() + "|" + (shows.second == null ? "NONE" : shows.second.name());
		Text on = add(bar, 2 * THIRD, 9, WIDTH - 2 * THIRD, f == null ? "Turn on" : "Turn off", WHITE);
		on.action = "foundry|on|-" + metalsNow;
		on.tip = f == null ? "Count swords made from two metals" : "Smith these bars instead";
		if (f == null)
		{
			return;
		}
		edit(bar, THIRD, THIRD - 4, FOUNDRY);
		int metals = b.calculatorRow();
		for (int line = 0; line < 2; line++)
		{
			add(metals, 0, 1 + line * LINE_H, 50, line == 0 ? "Metal 1" : "Metal 2", GREY);
			for (Foundry.Metal m : Foundry.Metal.values())
			{
				Text t = add(metals, 51 + m.ordinal() * 55, 1 + line * LINE_H, 52, m.title, m.level > calc.level ? RED : WHITE);
				t.on = m == (line == 0 ? f.first : f.second);
				t.action = "foundry|" + (line == 0 ? "first|" : "second|") + m.name() + metalsNow;
				t.tip = m.level > calc.level ? "You need lvl " + m.level + " for " + m.title.toLowerCase()
					: line == 1 && t.on ? "Click to use one metal only" : "Mixing two metals makes a better sword than one";
			}
		}
		int mix = b.calculatorRow();
		if (f.second != null)
		{
			Text less = add(mix, 0, 1, 18, "-", WHITE);
			less.action = "foundry|split|" + Math.max(1, f.split - 1) + metalsNow;
			less.tip = "Less " + f.first.title.toLowerCase();
			Text more = add(mix, 22, 1, 18, "+", WHITE);
			more.action = "foundry|split|" + Math.min(Foundry.CRUCIBLE - 1, f.split + 1) + metalsNow;
			more.tip = "More " + f.first.title.toLowerCase();
			Text best = add(mix, 206, 1, 76, "Best split", WHITE);
			best.action = "foundry|split|0" + metalsNow;
			best.on = f.best;
			best.tip = "The split that gives the most xp with what you have";
		}
		add(mix, f.second == null ? 0 : 46, 1, 156, f.second == null ? Foundry.CRUCIBLE + " " + f.first.title.toLowerCase()
			: f.split + " " + f.first.title.toLowerCase() + " + " + (Foundry.CRUCIBLE - f.split) + " " + f.second.title.toLowerCase(), WHITE)
			.tip = "Bars' worth of metal in each sword";
		Text moulds = add(mix, 288, 1, 90, f.moulds ? "All moulds" : "Basic moulds", WHITE);
		moulds.action = "foundry|moulds|-" + metalsNow;
		moulds.on = f.moulds;
		moulds.tip = f.moulds ? "Counting on the best moulds from Kovac's shop</br>Click if you don't have them"
			: "Counting on the moulds everyone has</br>Click if you've bought the better ones";
		String sums = String.format("Quality about %d: %,d xp a sword</br>An estimate: the average commission, without mistakes</br>Mistakes lower it; the machines add a little xp", f.quality, Math.round(f.each));
		if (f.needs != null)
		{
			add(mix, 0, 1 + LINE_H, 200, "req " + f.needs, RED);
		}
		else
		{
			add(mix, 0, 1 + LINE_H, 200, String.format("%,d sword%s, %,d xp", f.swords, f.swords == 1 ? "" : "s", Math.round(f.xp())), GREEN).tip = sums;
			long missing = calc.missingXp();
			if (f.closest > 0)
			{
				Text other = add(mix, 206, 1 + LINE_H, 172, "Closest: " + f.closest + " + " + (Foundry.CRUCIBLE - f.closest), YELLOW);
				other.action = "foundry|split|" + f.closest + metalsNow;
				other.tip = "The items you picked can't fill " + f.split + " + " + (Foundry.CRUCIBLE - f.split) + " exactly</br>Click to use this split";
			}
			else if (missing > 0)
			{
				add(mix, 206, 1 + LINE_H, 172, String.format("goal +%,d swords", (long) Math.ceil(missing / f.each)), YELLOW).tip = sums;
			}
		}
		foundryItems(b, f, f.first, f.split, metalsNow, byReal, options);
		if (f.second != null)
		{
			foundryItems(b, f, f.second, Foundry.CRUCIBLE - f.split, metalsNow, byReal, options);
		}
		edited(FOUNDRY);
	}

	private void foundryItems(SectionBuilder b, Foundry f, Foundry.Metal metal, int bars, String metalsNow, Map<Integer, SectionBuilder.BankItem> byReal, SectionBuilder.Options options)
	{
		List<Integer> ids = new ArrayList<>();
		ids.add(metal.bar);
		for (int i = metal.gear.length - 1; i >= 0; i--) // platebodies first
		{
			if (byReal.containsKey(metal.gear[i]))
			{
				ids.add(metal.gear[i]);
			}
		}
		List<Foundry.Run> plan = f.plan.getOrDefault(metal, new ArrayList<>());
		Map<Integer, Integer> now = plan.isEmpty() ? new HashMap<>() : plan.get(0).items;
		int firstRow = -1;
		int rows = 0;
		for (int from = 0; from < ids.size(); from += BESIDE)
		{
			List<Integer> part = ids.subList(from, Math.min(ids.size(), from + BESIDE));
			int row = b.calculatorItems(part, byReal, new HashMap<>(), null);
			lastRow = row;
			int at = row * SectionBuilder.COLUMNS;
			firstRow = rows++ == 0 ? row : firstRow;
			for (int c = 0; c < part.size(); c++)
			{
				int id = part.get(c);
				String name = options.itemName.apply(id);
				toggles.put(at + c, "@FOUNDRY|item|" + id + metalsNow);
				if (now.containsKey(id))
				{
					needs.put(at + c, (long) now.get(id));
				}
				made.add(at + c);
				int worth = metal.worth(id);
				String each = id == metal.bar ? "" : " (" + worth + (worth == 1 ? " bar" : " bars") + " each)";
				if (f.counts(id))
				{
					tips.put(at + c, String.format("%s%s: %,d go in swords", name, each, f.used.getOrDefault(id, 0)));
				}
				else
				{
					dimmed.add(at + c);
					leftOut.add(at + c);
					tips.put(at + c, name + each + ": not counted" + pick(FOUNDRY, "to melt them for swords"));
				}
			}
		}
		if (!plan.isEmpty())
		{
			crucible(firstRow, rows * 2, plan, metal, bars, f, options);
		}
	}

	/** On the far right: what to take of a metal for a sword, "3 platebody + 1 platelegs". */
	private void crucible(int row, int lines, List<Foundry.Run> plan, Foundry.Metal metal, int bars, Foundry f, SectionBuilder.Options options)
	{
		int x = BESIDE * COL_W;
		int width = WIDTH - x;
		List<String> out = new ArrayList<>();
		for (String item : recipe(plan.get(0), metal, options))
		{
			String joined = out.isEmpty() ? item : out.get(out.size() - 1) + " + " + item;
			if (!out.isEmpty() && FM.stringWidth(joined) <= width)
			{
				out.set(out.size() - 1, joined);
			}
			else
			{
				out.add(out.isEmpty() ? item : "+ " + item);
			}
		}
		StringBuilder tip = new StringBuilder();
		long from = 1;
		for (Foundry.Run run : plan.subList(0, Math.min(plan.size(), 8)))
		{
			long to = from + run.swords - 1;
			tip.append(tip.length() == 0 ? "" : "</br>").append(from == to ? "Sword " + from : String.format("Swords %,d to %,d", from, to))
				.append(": ").append(String.join(" + ", recipe(run, metal, options)));
			from = to + 1;
		}
		int missing = f.closest > 0 ? 0 : bars - plan.get(0).bars;
		boolean changes = plan.size() > 1;
		int room = lines - (missing > 0 ? 1 : 0);
		if (out.size() > room) // (the numbers under the items say the rest)
		{
			out.subList(room, out.size()).clear();
			out.set(room - 1, out.get(room - 1) + " + ...");
		}
		for (int i = 0; i < lines; i++)
		{
			String text = i < out.size() ? out.get(i) : i > out.size() ? null
				: missing > 0 ? missing + (missing == 1 ? " bar short" : " bars short")
				: changes ? String.format("for %,d sword%s, then changes", plan.get(0).swords, plan.get(0).swords == 1 ? "" : "s") : null;
			if (text != null)
			{
				Text t = add(row + i / 2, x, 1 + i % 2 * LINE_H, width, "", i < out.size() ? WHITE : missing > 0 ? RED : GREY);
				t.right = text;
				t.tip = missing > 0 ? "Not enough picked for a sword" : tip.toString();
			}
		}
	}

	private static List<String> recipe(Foundry.Run run, Foundry.Metal metal, SectionBuilder.Options options)
	{
		List<String> out = new ArrayList<>();
		run.items.forEach((id, n) ->
		{
			String name = options.itemName.apply(id);
			name = id == metal.bar ? "bar" : name.substring(name.indexOf(' ') + 1);
			out.add(n + " " + (n == 1 || name.endsWith("s") ? name : name.endsWith("body") ? name.replace("body", "bodies") : name + "s"));
		});
		return out;
	}

	/** On the materials' bar while you edit them: start again, and cross out or count every row. */
	private void allRows(int bar, Calculator calc, Calculator.Settings settings, IntUnaryOperator have)
	{
		Text reset = add(bar, THIRD, 9, 46, "Reset", WHITE);
		if (settings.off.isEmpty() && settings.crossed.isEmpty() && settings.method.isEmpty())
		{
			reset.off = true;
		}
		else
		{
			reset.action = "reset";
			reset.tip = "Count every " + calc.skill + " item again, with the usual methods";
		}
		StringBuilder keys = new StringBuilder(); // the rows that still count
		calc.rows.stream().filter(r -> !r.crossed).forEach(r -> keys.append('|').append(Calculator.crossKey(r, have)));
		boolean hide = keys.length() > 0 || calc.rows.isEmpty();
		Text all = add(bar, THIRD + 50, 9, THIRD - 54, hide ? "Hide all" : "Unhide all", WHITE);
		if (calc.rows.isEmpty())
		{
			all.off = true;
		}
		else
		{
			all.action = hide ? "hideall" + keys : "unhideall";
			all.tip = hide ? "Cross out every row, then pick the ones to count" : "Count every row again";
		}
	}

	private void materials(SectionBuilder b, Calculator calc, SectionBuilder.Options options,
		Map<Integer, SectionBuilder.BankItem> byReal, IntUnaryOperator have)
	{
		int bar = b.calculatorBar("Your materials");
		edit(bar, 2 * THIRD, WIDTH - 2 * THIRD, MATERIALS);
		boolean editing = MATERIALS.equals(this.editing);
		if (editing)
		{
			allRows(bar, calc, options.calc, have);
		}
		List<List<int[]>> cells = new ArrayList<>();
		for (Calculator.Row row : calc.rows)
		{
			cells.add(cells(row, have));
		}
		Map<Integer, Long> together = new HashMap<>(); // what all rows that count need of the other ingredients
		for (Calculator.Row row : calc.rows)
		{
			for (Calculator.Step s : row.crossed ? new ArrayList<Calculator.Step>() : row.steps)
			{
				s.with.forEach(w -> together.merge((int) w[0], w[1], Long::sum));
			}
		}
		calc.alched.values().forEach(n -> together.merge(NATURE_RUNE, (long) n, Long::sum));
		Map<Integer, Long> left = new HashMap<>(); // what's banked of the other ingredients, shared by all rows
		for (int i = 0; i < calc.rows.size(); i++)
		{
			Calculator.Row row = calc.rows.get(i);
			List<Integer> ids = new ArrayList<>();
			for (int[] c : cells.get(i))
			{
				// None loose in the bank: show the pack instead
				SectionBuilder.BankItem loose = byReal.get(c[0]);
				boolean inPack = (loose == null || loose.quantity == 0) && c[1] != MADE && packs.containsKey(c[0]);
				ids.add(inPack ? packs.get(c[0]).get(0).realId : c[0]);
			}
			Map<Integer, Long> fees = new HashMap<>();
			String seedTip = null;
			int at = -1;
			for (int c = 0; c < ids.size(); c++)
			{
				Calculator.Step step = row.steps.get(cells.get(i).get(c)[2]);
				if (ids.get(c) == COINS && cells.get(i).get(c)[1] == WITH && needed(step, COINS) > 0)
				{
					fees.put(c, needed(step, COINS));
				}
				else if (cells.get(i).get(c)[1] == SEEDS && step.counts())
				{
					long houses = row.steps.get(cells.get(i).get(c)[2]).amount;
					fees.put(c, houses * BirdHouses.PER_HOUSE);
					seedTip = BirdHouses.tip(houses, have, options.itemName);
				}
			}
			for (int from = 0; from < ids.size(); from += BESIDE_METHOD)
			{
				int to = Math.min(ids.size(), from + BESIDE_METHOD);
				Map<Integer, Long> feesHere = new HashMap<>();
				for (int c = from; c < to; c++)
				{
					if (fees.containsKey(c))
					{
						feesHere.put(c - from, fees.get(c));
					}
				}
				int line = b.calculatorItems(ids.subList(from, to), byReal, feesHere, seedTip);
				at = at < 0 ? line : at;
				for (int c = from; c < to; c++)
				{
					mark(line * SectionBuilder.COLUMNS + c - from, cells.get(i).get(c), row, calc, options, have, together, left);
				}
				if (row.crossed)
				{
					crossed.add(line);
				}
			}
			label(at, row, calc, options, row.crossed ? new ArrayList<>() : shortOf(row, have, left, options));
			if (!editing)
			{
				continue;
			}
			Text hide = add(at, WIDTH - 16, 1 + LINE_H, 16, "x", RED);
			hide.action = "hide|" + calc.hideKey(row, have);
			hide.tip = "Hide this row (the bar at the end brings it back)";
			Text cross = add(at, WIDTH - 16, 1, 16, "", WHITE);
			cross.eye = row.crossed ? 2 : 1;
			cross.action = "cross|" + Calculator.crossKey(row, have);
			cross.tip = row.crossed ? "Count this row again" : "Cross this row out: it won't count";
			if (row.steps.stream().anyMatch(s -> s.item.name.equals(options.calc.open)))
			{
				methodList(b, row, calc, options, have);
			}
		}
	}

	/** A bar at the end with the rows you hid, each with a button to bring it back. */
	private void hiddenRows(SectionBuilder b, Calculator calc, SectionBuilder.Options options)
	{
		List<String> hidden = options.calc.hidden;
		if (hidden.isEmpty())
		{
			return;
		}
		int bar = b.calculatorBar(hidden.size() + " hidden row" + (hidden.size() == 1 ? "" : "s"));
		Text open = add(bar, 206, 9, 76, options.calc.hiddenOpen ? "Close list" : "Show list", WHITE);
		open.action = "hidden";
		Text all = add(bar, 2 * THIRD, 9, WIDTH - 2 * THIRD, "Bring all back", WHITE);
		all.action = "showall";
		int row = 0;
		for (int i = 0; options.calc.hiddenOpen && i < hidden.size(); i++)
		{
			row = i % 4 == 0 ? b.calculatorRow() : row; // two lines of two
			int x = i % 2 * (WIDTH / 2);
			int y = 1 + i / 2 % 2 * LINE_H;
			String first = hidden.get(i).split("\\+")[0];
			String name = first;
			for (BankedXpData.Item item : Calculator.items(calc.skill))
			{
				name = item.name.equals(first) ? options.itemName.apply(item.itemId) : name;
			}
			add(row, x, y, WIDTH / 2 - 56, name, WHITE);
			Text show = add(row, x + WIDTH / 2 - 52, y, 44, "Show", WHITE);
			show.action = "show|" + hidden.get(i);
			show.tip = "Bring " + name + " back";
		}
	}

	private static final int NATURE_RUNE = 561;
	private static final int COINS = 995;
	private static final int STEP = 0; // a counted material: {item id, STEP, index of its step}
	private static final int WITH = 1; // another ingredient
	private static final int MADE = 2; // the product
	private static final int DECORATION = 3; // a banked totem decoration
	private static final int SEEDS = 4; // what fills a bird house
	private static final int ANY_SEED = -1; // instead of an item id: whatever seeds a bird house takes

	/** The items of a row, in order: material, what goes with it, what it makes. */
	private static List<int[]> cells(Calculator.Row row, IntUnaryOperator have)
	{
		List<int[]> out = new ArrayList<>();
		for (int i = 0; i < row.steps.size(); i++)
		{
			Calculator.Step s = row.steps.get(i);
			out.add(new int[]{s.item.itemId, STEP, i});
			if (s.needs != null)
			{
				break;
			}
			if (s.totems != null)
			{
				s.totems.banked.forEach(id -> out.add(new int[]{id, DECORATION, i(row, s)}));
				if (s.totems.cutId != 0 && !s.totems.banked.contains(s.totems.cutId))
				{
					out.add(new int[]{s.totems.cutId, MADE, i});
				}
				if (s.totems.strung)
				{
					out.add(new int[]{Calculator.BOW_STRING, WITH, i});
				}
				out.add(new int[]{Calculator.TOTEM_ICON, MADE, i});
				break;
			}
			for (long[] with : s.shownWith)
			{
				out.add(new int[]{(int) with[0], WITH, i});
			}
			if (BirdHouses.takesSeeds(s.method.key))
			{
				out.add(new int[]{BirdHouses.icon(have), SEEDS, i});
			}
			if (i == row.steps.size() - 1 && s.method.outputId != 0)
			{
				out.add(new int[]{s.method.outputId, MADE, i});
			}
		}
		// Too long: the other ingredients go first, from the end; then decorations. The materials always stay
		for (int kind : new int[]{WITH, DECORATION, MADE, STEP})
		{
			for (int c = out.size() - 1; c > 0 && out.size() > MAX_CELLS; c--)
			{
				if (out.get(c)[1] == kind)
				{
					out.remove(c);
				}
			}
		}
		return out;
	}

	private static int i(Calculator.Row row, Calculator.Step s)
	{
		return row.steps.indexOf(s);
	}

	private void mark(int position, int[] cell, Calculator.Row row, Calculator calc, SectionBuilder.Options options, IntUnaryOperator have,
		Map<Integer, Long> together, Map<Integer, Long> left)
	{
		Calculator.Step s = row.steps.get(cell[2]);
		String name = options.itemName.apply(cell[0]);
		switch (cell[1])
		{
			case STEP:
				if (s.status != Calculator.Status.LEVEL) // (nothing to choose yet)
				{
					toggles.put(position, s.item.name);
				}
				made.add(position);
				int swords = calc.foundry == null ? 0 : calc.foundry.used.getOrDefault(cell[0], 0);
				String melted = swords > 0 ? String.format("</br>%,d go in swords", swords) : "";
				if (s.counts() && !s.madeFrom.isEmpty())
				{
					needs.put(position, s.amount);
					tips.put(position, name + shardsFrom(s, options, have) + "");
				}
				else if (s.counts())
				{
					tips.put(position, String.format("%s: %,d counted%s%s", name, s.amount, melted,
						packNote(cell[0])));
				}
				else if (s.status == Calculator.Status.COUNTED)
				{
					dimmed.add(position);
					tips.put(position, name + ": none to use here" + melted + "");
				}
				else
				{
					dimmed.add(position);
					if (s.status == Calculator.Status.OFF)
					{
						leftOut.add(position);
					}
					tips.put(position, s.status == Calculator.Status.OFF ? name + ": not counted" + pick(MATERIALS, "to count it")
						: name + ": you need " + s.needs + " for this");
				}
				break;
			case DECORATION:
				boolean other = calc.decorationPicked(s.item) && cell[0] != s.totems.cutId;
				toggles.put(position, other ? Calculator.alsoKey(s.item.name, cell[0]) : Calculator.key(cell[0], calc.skill));
				long cut = cell[0] == s.totems.cutId ? s.totems.cut : 0; // more of them, from the logs
				long go = s.totems.used.getOrDefault(cell[0], 0);
				if (s.counts() && go + cut > 0)
				{
					needs.put(position, go + cut);
				}
				String more = cut > 0 ? String.format("</br>%,d more are cut from the logs", cut) : "";
				if (s.totems.offered.contains(cell[0]))
				{
					dimmed.add(position);
					leftOut.add(position);
					tips.put(position, name + ": not counted for these totems" + more + pick(MATERIALS, "to use yours too"));
				}
				else if (!s.totems.used.containsKey(cell[0]))
				{
					tips.put(position, name + ": yours aren't needed for the totems" + more + "");
				}
				else
				{
					tips.put(position, String.format("%s: %,d of yours go on totems%s", name, go, more));
				}
				break;
			case MADE:
				made.add(position);
				if (s.totems != null && s.counts())
				{
					needs.put(position, cell[0] == Calculator.TOTEM_ICON ? s.totems.made : s.totems.cut);
				}
				else if (calc.skill.equals("Runecraft") && s.counts() && calc.made(s) != s.amount)
				{
					needs.put(position, calc.made(s)); // several runes from an essence
				}
				if (!s.counts())
				{
					dimmed.add(position);
				}
				tips.put(position, !s.counts() ? name + ": none, what it's made from is left out" : cell[0] == Calculator.TOTEM_ICON ? String.format("%,d Vale Totems", s.totems.made)
					: s.totems != null ? String.format("%,d x %s, cut from the same logs</br>Click the method to choose another", s.totems.cut, name)
					: String.format("Makes %,d x %s", calc.made(s), name));
				break;
			case SEEDS: // (like coins, the slot has its own hover text)
				if (!s.counts())
				{
					dimmed.add(position);
					tips.put(position, "Bird house seeds: none needed");
				}
				break;
			default:
				if (needed(s, cell[0]) == 0)
				{
					dimmed.add(position);
					tips.put(position, name + ": none needed</br>What it goes with is left out");
				}
				else if (cell[0] != COINS) // (the coins slot has its own hover text)
				{
					long need = needed(s, cell[0]);
					long banked = have.applyAsInt(cell[0]);
					long all = together.getOrDefault(cell[0], 0L);
					// The rows above use theirs first
					boolean runsOut = need > (row.crossed ? banked : left.getOrDefault(cell[0], banked));
					needs.put(position, runsOut ? -need : need);
					tips.put(position, String.format("%s: this row needs %,d</br>In your bank: %,d%s%s%s", name, need, banked, packNote(cell[0]),
						all > need ? String.format("</br>All rows together need %,d", all) : "",
						Math.max(all, need) > banked ? String.format("</br>Short of %,d", Math.max(all, need) - banked) : ""));
				}
		}
	}

	/** ": 108 counted", how many are banked and which bones the others still have to be made from. */
	private static String shardsFrom(Calculator.Step s, SectionBuilder.Options options, IntUnaryOperator have)
	{
		StringBuilder out = new StringBuilder(String.format(": %,d counted</br>In your bank: %,d</br>Still to make from bones:", s.amount, have.applyAsInt(s.item.itemId)));
		int max = 8; // (the others: "and 3 more kinds")
		for (Calculator.Step bones : s.madeFrom.subList(0, Math.min(max, s.madeFrom.size())))
		{
			out.append(String.format("</br>%,d from %,d x %s", (long) Math.floor(bones.amount * bones.method.outputQty), bones.amount,
				options.itemName.apply(bones.item.itemId)));
		}
		out.append(s.madeFrom.size() > max ? "</br>and " + (s.madeFrom.size() - max) + " more kinds of bones" : "");
		return out.toString();
	}

	private static long needed(Calculator.Step s, int itemId)
	{
		return s.with.stream().filter(w -> w[0] == itemId).mapToLong(w -> w[1]).sum();
	}

	/** {item id, how many more} of each other ingredient the row runs out of. */
	private static List<long[]> shortOf(Calculator.Row row, IntUnaryOperator have, Map<Integer, Long> left, SectionBuilder.Options options)
	{
		List<long[]> out = new ArrayList<>();
		for (Calculator.Step s : row.steps)
		{
			if (s.status != Calculator.Status.COUNTED)
			{
				continue;
			}
			for (long[] with : s.with)
			{
				int id = (int) with[0];
				if (WikiLists.contains("unbankable", options.itemName.apply(id)))
				{
					continue;
				}
				long banked = left.computeIfAbsent(id, x -> (long) have.applyAsInt(x));
				long needed = with[1];
				left.put(id, Math.max(0, banked - needed));
				if (needed > banked)
				{
					out.add(new long[]{id, needed - banked});
				}
			}
			if (BirdHouses.takesSeeds(s.method.key))
			{
				long banked = left.computeIfAbsent(ANY_SEED, id -> BirdHouses.total(have));
				long needed = s.amount * BirdHouses.PER_HOUSE;
				left.put(ANY_SEED, Math.max(0, banked - needed));
				if (needed > banked)
				{
					out.add(new long[]{ANY_SEED, needed - banked});
				}
			}
		}
		return out;
	}

	/** A material's method with its xp under it, always in the same place; what's wrong goes at the end of the second line. */
	private void label(int at, Calculator.Row row, Calculator calc, SectionBuilder.Options options, List<long[]> shortOf)
	{
		int x = METHOD_X;
		int under = x + 4; // where the button's own text starts
		Calculator.Step first = row.first();
		// The method shown is the last step's that has a choice, else the last one's
		Calculator.Step last = row.last();
		Calculator.Step choice = null;
		for (Calculator.Step s : row.steps)
		{
			if (hasList(calc, row, s))
			{
				choice = s;
			}
		}
		boolean keys = last.method.key.equals(ThievingItems.HOUSE_KEYS) && last.needs == null;
		if (choice == null || !MATERIALS.equals(editing)) // (a button beside the items would be hit by mistake)
		{
			add(at, under, 1, METHOD_W - 4, keys ? String.format("About %,.0f xp a key", calc.each(last.item, last.method))
				: Calculator.button(choice == null ? last.item : choice.item, last.method), WHITE).tip = last.method.name
				+ (choice == null ? "" : "</br>Edit to choose what to do with it");
		}
		else
		{
			Text method = add(at, x, 1, METHOD_W, Calculator.button(choice.item, last.method), WHITE);
			method.action = "open|" + choice.item.name;
			method.right = "v";
			method.on = row.steps.stream().anyMatch(s -> s.item.name.equals(options.calc.open));
			method.tip = last.method.name + "</br>Click to choose what to do with it";
		}
		if (first.status == Calculator.Status.LEVEL)
		{
			add(at, under, 1 + LINE_H, METHOD_W - 4, "req " + first.needs, RED);
			return;
		}
		if (row.counted() == null)
		{
			add(at, under, 1 + LINE_H, METHOD_W - 4, row.steps.stream().anyMatch(s -> s.status == Calculator.Status.OFF) ? "left out" : "all go in swords", GREY);
			return;
		}
		StringBuilder tip = new StringBuilder();
		for (Calculator.Step s : row.steps)
		{
			if (s.counts())
			{
				tip.append(tip.length() == 0 ? "" : "</br>").append(s.totems != null
					? String.format("Vale Totems: %,d (3 right animals, no ent trail bonus)", s.totems.made)
					: s.method.crop != null ? String.format("%s: %,d x %s xp%s", s.method.name, s.amount / s.method.crop.perPatch,
						trim(calc.patch(s.item, s.method)), s.method.crop.tip(calc.level, calc.gear.yield(s.method.crop)))
					: String.format("%s: %,d x %s xp", s.method.name, s.amount, trim(calc.each(s.item, s.method)))
						+ (keys ? "</br>An estimate for level " + calc.level + ": you stay in each house</br>until the owner is back, about 3 minutes a key" : ""));
			}
			else if (s.status == Calculator.Status.LEVEL)
			{
				tip.append("</br>Then ").append(s.method.name).append(": you need ").append(s.needs);
			}
		}
		for (long[] m : shortOf)
		{
			tip.append(String.format("</br>Short of %,d x %s", m[1],
				m[0] == ANY_SEED ? "bird house seeds" : options.itemName.apply((int) m[0])));
		}
		long more = calc.moreForGoal(row);
		if (more > 0)
		{
			tip.append(String.format("</br>Your goal takes %,d more %s", more, options.itemName.apply(row.counted().item.itemId)));
		}
		Text xp = add(at, under, 1 + LINE_H, METHOD_W - 4, String.format("%,d xp", Math.round(row.xp)), GREEN);
		xp.tip = tip.toString();
		String warning = shortOf.isEmpty() ? null : "short " + compact(shortOf.get(0)[1]);
		for (Calculator.Step s : row.steps)
		{
			warning = s.status == Calculator.Status.LEVEL ? s.needs : warning;
		}
		String goal = more <= 0 ? null : "+" + (more < 1000 ? String.valueOf(more) : more < 10_000 ? String.format("%.1fK", more / 1000.0) : compact(more));
		int end = METHOD_W - 4;
		if (warning != null)
		{
			xp.right = warning;
			xp.rightColor = RED;
			end -= FM.stringWidth(warning) + 6;
		}
		if (goal != null)
		{
			goal = warning == null ? "goal " + goal : goal;
			if (FM.stringWidth(xp.text) + 6 + FM.stringWidth(goal) <= end) // (else it's in the hover text)
			{
				add(at, under + end - FM.stringWidth(goal), 1 + LINE_H, FM.stringWidth(goal), goal, YELLOW).tip = tip.toString();
			}
		}
	}

	/** True if the row's list has a part for this step. (The only thing to do with what you made is in the list before.) */
	private static boolean hasList(Calculator calc, Calculator.Row row, Calculator.Step s)
	{
		return (s == row.first() || Calculator.methods(calc.skill, s.item).size() > 1)
			&& Calculator.options(calc.skill, s.item).stream().filter(calc::on).count() > 1;
	}

	/** The open list under a row: for each step with a choice, its ways and what they'd give. */
	private void methodList(SectionBuilder b, Calculator.Row row, Calculator calc, SectionBuilder.Options options, IntUnaryOperator have)
	{
		int line = 0;
		List<Calculator.Step> steps = new ArrayList<>(row.steps);
		steps.addAll(row.first().madeFrom); // to bury them after all
		for (Calculator.Step s : steps)
		{
			if (!hasList(calc, row, s))
			{
				continue;
			}
			List<Text> choices = new ArrayList<>();
			String inUse = calc.optionInUse(s.item);
			for (Calculator.Option method : Calculator.options(calc.skill, s.item))
			{
				if (!calc.on(method))
				{
					continue;
				}
				String needs = calc.missingLevel(method);
				double xp = calc.xpWith(s, method, have);
				Text t = choice(choices, method.name, needs, xp, method.key.equals(inUse), "use|" + s.item.name + "|" + method.key);
				t.tip = method.path.stream().map(p -> p.name).collect(java.util.stream.Collectors.joining(", then "))
					+ (method.key.endsWith(">") ? ", then what you choose for it" : "") + (needs != null ? ": you need " + needs : String.format(": %,d xp", Math.round(xp)))
					+ (Calculator.alike(calc.skill, s.item).size() > 1 ? "</br>Goes for all your bones or ashes alike" : "");
			}
			line = list(b, line, options.itemName.apply(s.item.itemId) + ":", choices);
			Calculator.Wood wood = s.method.totem;
			if (wood != null)
			{
				choices = new ArrayList<>();
				Calculator.Decoration cut = calc.decoration(s.item, wood);
				boolean picked = calc.decorationPicked(s.item);
				if (java.util.Arrays.stream(wood.decorations).anyMatch(id -> have.applyAsInt(id) > 0))
				{
					choice(choices, "Banked first", null, calc.xpWith(s, wood, calc.bestDecoration(s.item, wood), false, have), !picked,
						"use|" + s.item.name + Calculator.DECORATION + "|" + Calculator.BANKED_FIRST).tip = "All kinds in your bank, then what gives the most xp from the logs";
				}
				else
				{
					picked = true; // nothing banked: it's the kind that's cut
				}
				for (Calculator.Decoration d : Calculator.decorations(calc.skill, s.item, wood))
				{
					String needs = calc.missingLevel(d);
					double xp = calc.xpWith(s, wood, d, true, have);
					Text t = choice(choices, d.name, needs, xp, picked && cut != null && d.id == cut.id, "use|" + s.item.name + Calculator.DECORATION + "|" + d.id);
					t.tip = "Only these: yours first, then cut from the logs" + (d.logs > 1 ? "</br>Takes " + d.logs + " logs each" : "")
						+ (d.path.size() > 1 ? "</br>Takes a bow string each" : "")
						+ (needs != null ? "</br>You need " + needs : String.format("</br>Totems and cutting: %,d xp", Math.round(xp)));
				}
				line = list(b, line, "Totem decoration:", choices);
			}
		}
	}

	private static Text choice(List<Text> out, String name, String needs, double xp, boolean on, String action)
	{
		Text t = new Text(0, 0, 0, 0, name);
		t.right = needs != null ? needs : compact(Math.round(xp));
		t.color = needs != null ? RED : WHITE;
		t.on = on;
		t.action = action;
		out.add(t);
		return t;
	}

	/** Lays out a title and under it its choices, two beside each other. Returns the line it got to, two to a bank row. */
	private int list(SectionBuilder b, int line, String title, List<Text> choices)
	{
		add(listLine(b, line), 4, 1 + line % 2 * LINE_H, WIDTH - 4, title, GREY);
		line++;
		for (int i = 0; i < choices.size(); i++)
		{
			Text c = choices.get(i);
			int at = i % 2 == 0 ? listLine(b, line) : listRow;
			Text t = add(at, i % 2 * HALF, 1 + line % 2 * LINE_H, HALF - 4, c.text, c.color);
			t.right = c.right;
			t.on = c.on;
			t.action = c.action;
			t.tip = c.tip;
			line += i % 2 == 1 || i == choices.size() - 1 ? 1 : 0;
		}
		return line;
	}

	/** The bank row a line of the open list is in: a new one for every other line. */
	private int listLine(SectionBuilder b, int line)
	{
		listRow = line % 2 == 0 ? b.calculatorRow() : listRow;
		return listRow;
	}

	private int listRow; // the row the open list is at

	private static final FontMetrics FM = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
		.getGraphics().getFontMetrics(FontManager.getRunescapeSmallFont());

	/** If a text has to be cut off to fit. */
	static boolean tooLong(Text t)
	{
		return t.eye == 0 && FM.stringWidth(t.text) + (t.right == null ? 0 : FM.stringWidth(t.right) + 4) + (t.action != null || t.off ? 8 : 0) > t.width;
	}

	/** An item you can pick: a box with a green tick if it counts, right of the amount. The whole item is the button. */
	private static void box(Graphics2D g, int x, int y, boolean on, String key, Rectangle view, java.awt.Point mouse, Map<Rectangle, String> buttons)
	{
		Rectangle click = new Rectangle(x, y, 42, 34).intersection(view);
		if (click.isEmpty())
		{
			return;
		}
		boolean hover = mouse != null && click.contains(mouse);
		buttons.put(click, (on ? LEAVE_OUT : COUNT) + key);
		g.setColor(hover ? BUTTON_ON : BUTTON);
		g.fillRect(x + 30, y + 1, 11, 11);
		g.setColor(hover ? new Color(200, 170, 110) : new Color(150, 128, 92));
		g.drawRect(x + 30, y + 1, 10, 10);
		if (on)
		{
			java.awt.Stroke before = g.getStroke();
			g.setColor(new Color(GREEN));
			g.setStroke(new java.awt.BasicStroke(2));
			g.drawLine(x + 33, y + 7, x + 35, y + 9);
			g.drawLine(x + 35, y + 9, x + 38, y + 4);
			g.setStroke(before);
		}
	}

	static String compact(long n)
	{
		return n < 10_000 ? String.format("%,d", n) : n < 100_000 ? String.format("%.1fK", n / 1000.0).replace(".0K", "K")
			: n < 1_000_000 ? n / 1000 + "K"
			: String.format("%.2fM", n / 1_000_000.0).replace(".00M", "M");
	}

	private static String trim(double xp)
	{
		return xp == Math.rint(xp) ? String.valueOf((long) xp) : String.valueOf(Math.round(xp * 10) / 10.0);
	}

	// ------------------------------------------------------------------------------------------------------ drawing

	private static final Color CROSSED = new Color(220, 40, 30);
	private static final Color DIM = new Color(62, 53, 41, 185);
	private static final Color BUTTON = new Color(50, 44, 36);
	private static final Color BUTTON_ON = new Color(110, 78, 32);
	private static final Color BUTTON_EDGE = new Color(120, 100, 70);
	private static final Color BUTTON_EDGE_OFF = new Color(75, 65, 50);

	/**
	 * Draws the texts and buttons, and notes where the clickable ones are.
	 *
	 * @param mouse where the mouse is, or null when it isn't over the bank's items
	 */
	void draw(Graphics2D g, int originX, int originY, int rowH, Rectangle view, java.awt.Point mouse,
		Map<Rectangle, String> buttons, Consumer<String> tooltip)
	{
		for (int pos : dimmed)
		{
			g.setColor(DIM);
			g.fillRect(originX + pos % SectionBuilder.COLUMNS * COL_W - 2, originY + pos / SectionBuilder.COLUMNS * rowH, 40, 34);
		}
		for (Map.Entry<Integer, String> t : tips.entrySet())
		{
			int pos = t.getKey();
			Rectangle r = new Rectangle(originX + pos % SectionBuilder.COLUMNS * COL_W, originY + pos / SectionBuilder.COLUMNS * rowH, 36, 32);
			if (mouse != null && r.contains(mouse))
			{
				tooltip.accept(t.getValue());
			}
		}
		for (Map.Entry<Integer, String> t : toggles.entrySet())
		{
			if (!edits(t.getKey()))
			{
				continue;
			}
			box(g, originX + t.getKey() % SectionBuilder.COLUMNS * COL_W, originY + t.getKey() / SectionBuilder.COLUMNS * rowH, !leftOut.contains(t.getKey()),
				t.getValue(), view, mouse, buttons);
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		for (Map.Entry<Integer, Long> n : needs.entrySet())
		{
			String s = compact(Math.abs(n.getValue()));
			text(g, s, originX + n.getKey() % SectionBuilder.COLUMNS * COL_W + 37 - fm.stringWidth(s),
				originY + n.getKey() / SectionBuilder.COLUMNS * rowH + 33, n.getValue() < 0 ? RED : WHITE);
		}
		for (Map.Entry<Integer, String> n : notes.entrySet())
		{
			text(g, n.getValue(), originX + n.getKey() % SectionBuilder.COLUMNS * COL_W + 18 - fm.stringWidth(n.getValue()) / 2,
				originY + n.getKey() / SectionBuilder.COLUMNS * rowH + 33, n.getValue().equals("house") ? YELLOW : GREEN);
		}
		for (Text t : texts)
		{
			Rectangle r = new Rectangle(originX + t.x, originY + t.row * rowH + t.y, t.width, LINE_H - 2);
			Rectangle seen = r.intersection(view);
			if (seen.isEmpty())
			{
				continue;
			}
			boolean hover = mouse != null && r.contains(mouse);
			int pad = 0;
			if (t.action != null || t.off)
			{
				pad = 4;
				g.setColor(t.on || hover && !t.off ? BUTTON_ON : BUTTON);
				g.fill(r);
				g.setColor(t.off ? BUTTON_EDGE_OFF : BUTTON_EDGE);
				g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
			}
			if (t.action != null)
			{
				buttons.put(seen, t.action);
			}
			if (hover && t.tip != null)
			{
				tooltip.accept(t.tip);
			}
			if (t.eye > 0)
			{
				eye(g, r.x + r.width / 2, r.y + r.height / 2, t.eye > 1);
				continue;
			}
			int y = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
			int room = r.width - 2 * pad;
			if (t.right != null)
			{
				int w = fm.stringWidth(t.right);
				text(g, t.right, r.x + r.width - pad - w, y, t.rightColor != 0 ? t.rightColor : t.action != null && t.color == WHITE ? GREEN : t.color);
				room -= w + 4;
			}
			String shown = t.text; // (a test checks that nothing is too long)
			while (fm.stringWidth(shown) > room && shown.length() > 3)
			{
				shown = shown.substring(0, shown.length() - 2) + ".";
			}
			text(g, shown, r.x + pad, y, t.off ? OFF_TEXT : t.color);
		}
		for (int row : crossed)
		{
			g.setColor(CROSSED);
			g.fillRect(originX - 4, originY + row * rowH + rowH / 2 - 2, WIDTH + 6, 2);
		}
	}

	private static final String[] EYE = {
		"...######...",
		".##......##.",
		"#....##....#",
		"#...####...#",
		"#....##....#",
		".##......##.",
		"...######..."};

	private static void eye(Graphics2D g, int x, int y, boolean closed)
	{
		g.setColor(new Color(WHITE));
		for (int row = 0; row < EYE.length; row++)
		{
			for (int col = 0; col < EYE[row].length(); col++)
			{
				if (EYE[row].charAt(col) == '#')
				{
					g.fillRect(x - 6 + col, y - 3 + row, 1, 1);
				}
			}
		}
		if (closed)
		{
			g.setColor(CROSSED);
			for (int i = -5; i < 6; i++)
			{
				g.fillRect(x - 1 + i, y + i, 2, 1);
			}
		}
	}

	private static void text(Graphics2D g, String s, int x, int y, int color)
	{
		g.setColor(Color.BLACK);
		g.drawString(s, x + 1, y + 1);
		g.setColor(new Color(color));
		g.drawString(s, x, y);
	}
}
