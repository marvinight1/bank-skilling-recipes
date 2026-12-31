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
		int row;
		final int x;
		final int y;
		final int width;
		String text;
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
	static final int BESIDE_METHOD = 4; // items of a material's row before its method; the rest goes under them
	private static final int METHOD_X = BESIDE_METHOD * COL_W;
	private static final int METHOD_W = WIDTH - METHOD_X - 20; // up to the eye and the x
	private static final int MAX_CELLS = 2 * BESIDE_METHOD;

	final List<Text> texts = new ArrayList<>();
	private boolean editing; // Giants' Foundry: clicks on its items choose what to melt; else they withdraw
	int editFrom; // its bank rows
	int editTo;
	private int lastRow; // of its items, so far

	/** Item position -> what a click on it does while you edit Giants' Foundry. */
	final Map<Integer, String> toggles = new HashMap<>();
	final Set<Integer> leftOut = new HashSet<>(); // Giants' Foundry: of those, the ones that don't count now
	/** Positions of items left out of the total: drawn dark. */
	final Set<Integer> dimmed = new HashSet<>();
	/** Positions of missing items that you'd make: faded without the red cross of a missing one. */
	final Set<Integer> made = new HashSet<>();
	/** Rows left out of the total: drawn faded, all but their eye. */
	final Set<Integer> crossed = new HashSet<>();
	/** Herblore: a picture of what a herb or unfinished potion can become; a click picks it. */
	static final class Pick
	{
		int of; // the row it's for
		boolean first; // has the arrow
		int row; // that one, or the line under it
		int x;
		int width;
		int itemId;
		long have; // of it: a potion's doses, in the bank and in potion storage together
		long makes; // when it's picked, in doses too
		int dose; // in one you make, or 0 for what has none (paste)
		boolean on;
		boolean tooHard; // your level is too low
		String action; // null: the only thing it can become
		String tip;
	}

	final List<Pick> picks = new ArrayList<>();
	private final Map<String, Integer> itemRows = new HashMap<>(); // the row of a herb or potion

	/** Rows with nothing in them, as what they're made from is left out: faded too. */
	final Set<Integer> empty = new HashSet<>();
	/** Rows with a thin line above: a next herb starts, or the open list ends. */
	final Set<Integer> starts = new HashSet<>();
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

	/** Rows of the bars you can move, in the order they're shown: all but the skill's own, a message and the hidden rows. */
	final List<Integer> movable = new ArrayList<>();

	/** What a bar is remembered as. */
	static String barKey(String title)
	{
		return title.endsWith(" Alchemy") ? "Alchemy" : title; // (Low until level 55)
	}

	/** Your order of the bars, with the ones it doesn't know right after the bar they'd normally follow. */
	static List<String> arrange(List<String> usual, List<String> yours)
	{
		List<String> out = new ArrayList<>(yours);
		for (int i = 0; i < usual.size(); i++)
		{
			if (!out.contains(usual.get(i)))
			{
				out.add(i == 0 ? 0 : out.indexOf(usual.get(i - 1)) + 1, usual.get(i));
			}
		}
		return out;
	}

	/** The new order to remember when a bar moves one up (-1) or down (1): also of the bars that don't show now. */
	static List<String> move(List<String> shown, List<String> yours, int at, int dir)
	{
		List<String> out = arrange(shown, yours);
		if (at >= 0 && at + dir >= 0 && at + dir < shown.size())
		{
			java.util.Collections.swap(out, out.indexOf(shown.get(at)), out.indexOf(shown.get(at + dir)));
		}
		return out;
	}

	/** The bars were put in your order: everything goes along to the new row of its own. */
	private void moved(int[] to)
	{
		texts.forEach(t -> t.row = to[t.row]);
		picks.forEach(p ->
		{
			p.of = to[p.of];
			p.row = to[p.row];
		});
		itemRows.replaceAll((item, row) -> to[row]);
		for (Set<Integer> rows : java.util.Arrays.asList(crossed, empty, starts))
		{
			replace(rows, row -> to[row]);
		}
		IntUnaryOperator place = p -> to[p / SectionBuilder.COLUMNS] * SectionBuilder.COLUMNS + p % SectionBuilder.COLUMNS;
		for (Set<Integer> places : java.util.Arrays.asList(leftOut, dimmed, made))
		{
			replace(places, place);
		}
		move(toggles, place);
		move(needs, place);
		move(notes, place);
		move(tips, place);
		if (editTo > editFrom)
		{
			editTo = to[editTo - 1] + 1; // (all in one bar)
			editFrom = to[editFrom];
		}
	}

	private static void replace(Set<Integer> set, IntUnaryOperator to)
	{
		List<Integer> before = new ArrayList<>(set);
		set.clear();
		before.forEach(i -> set.add(to.applyAsInt(i)));
	}

	private static <V> void move(Map<Integer, V> map, IntUnaryOperator to)
	{
		Map<Integer, V> before = new HashMap<>(map);
		map.clear();
		before.forEach((k, v) -> map.put(to.applyAsInt(k), v));
	}

	/** After the layout is finished. */
	void arranged(int[] to, List<SectionBuilder.Header> headers)
	{
		if (to != null)
		{
			moved(to);
		}
		headers.stream().filter(h -> h.movable).sorted(java.util.Comparator.comparingInt(h -> h.row)).forEach(h -> movable.add(h.row));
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

	private static final float LEFT_OUT = 0.45f;

	/** How solid a row's texts are: 1, or less when it's left out. */
	float solid(int row)
	{
		return crossed.contains(row) || empty.contains(row) ? LEFT_OUT : 1;
	}

	/** How solid the item at a position is. */
	float solidItem(int position)
	{
		int row = position / SectionBuilder.COLUMNS;
		return solid(row) < 1 ? LEFT_OUT : dimmed.contains(position) ? 0.3f : 1;
	}

	static void solid(Graphics2D g, float solid)
	{
		g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, solid));
	}

	/** A row left out says so, in grey, beside the xp it would give. */
	private void notCounted(int row)
	{
		texts.removeIf(t -> t.row == row && t.y > LINE_H && t.color == YELLOW); // what the goal takes
		texts.stream().filter(t -> t.row == row && t.y > LINE_H && t.eye == 0 && t.action == null).forEach(t ->
		{
			t.color = GREY;
			t.right = t.text.equals("none counted") || t.text.equals("none left") ? null : "not counted";
			shorten(t);
			t.rightColor = GREY;
		});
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
			b.calculatorMessage("Pick a skill in the list");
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
		if (options.calcSkill.equals("Herblore"))
		{
			view.findRaws(items, options);
		}
		view.room = view.room(options, have);
		options.calc.keep.clear();
		options.calc.keep.addAll(view.room.shared.keySet());
		Calculator calc = new Calculator(options.calcSkill, have, options.levels, options.calc);
		calc.rows.forEach(r -> view.materials.add(r.first().item.itemId));
		view.summary(b, calc, options.calc, have);
		view.gear(b, calc, options, byReal, have);
		if (calc.skill.equals("Smithing"))
		{
			view.foundry(b, calc, byReal, options, have);
		}
		if (calc.skill.equals("Magic"))
		{
			view.spells(b, options);
		}
		boolean alchemy = calc.skill.equals("Magic") && options.calc.spells.contains(Calculator.ALCHEMY);
		if (calc.rows.isEmpty() && !alchemy)
		{
			b.calculatorMessage(options.calc.hidden.isEmpty() ? "Nothing banked for " + calc.skill : "Nothing else banked for " + calc.skill);
		}
		else if (calc.skill.equals("Herblore"))
		{
			view.potions(b, calc, options, byReal, have);
		}
		else if (!calc.rows.isEmpty())
		{
			view.materials(b, calc, options, byReal, have);
		}
		if (alchemy)
		{
			view.alchemy(b, calc, items, byReal, options, have);
		}
		view.hiddenRows(b, calc, options);
		return view;
	}

	private Room room = new Room();

	/** What the row with the open list takes with any of its choices: it gets that much, so nothing moves when you pick one. */
	private static final class Room
	{
		int lines; // of items
		int list; // lines of the list, two to a bank row
		final Map<Integer, Integer> shared = new HashMap<>(); // other rows it can go into: item id, and their lines
	}

	/** Tries every choice of the open list, and of the lists those bring. */
	private Room room(SectionBuilder.Options options, IntUnaryOperator have)
	{
		Room out = new Room();
		if (options.calc.open == null)
		{
			return out;
		}
		String skill = options.calcSkill;
		java.util.Deque<Map<String, String>> todo = new java.util.ArrayDeque<>();
		// From the usual choices for all it can become: whatever is chosen now, the room is the same
		Set<String> becomes = Calculator.becomes(skill, options.calc.open);
		Map<String, String> usual = new HashMap<>(options.calc.method);
		usual.keySet().removeIf(k -> becomes.contains(k.replace(Calculator.DECORATION, "")));
		todo.add(usual);
		Set<Map<String, String>> tried = new HashSet<>();
		for (int n = 0; !todo.isEmpty() && n < 150; n++)
		{
			Map<String, String> methods = todo.remove();
			Calculator calc = new Calculator(skill, have, options.levels, options.calc.with(methods));
			Calculator.Row row = calc.rows.stream().filter(r -> r.first().item.name.equals(options.calc.open)).findFirst().orElse(null);
			if (row == null)
			{
				continue;
			}
			out.lines = Math.max(out.lines, lines(cells(row, have)));
			Calculator.Step feeds = row.last().feeds;
			if (feeds != null && Calculator.ownRow(feeds.item))
			{
				calc.rows.stream().filter(r -> r.first() == feeds)
					.forEach(r -> out.shared.merge(feeds.item.itemId, lines(cells(r, have)), Integer::max));
			}
			int list = 0;
			for (Calculator.Step s : row.steps)
			{
				if (!hasList(calc, row, s))
				{
					continue;
				}
				List<String> keys = new ArrayList<>();
				List<Calculator.Option> ways = ways(calc, row, s);
				int apart = (int) ways.stream().filter(o -> Runes.combination(o.key)).count();
				list += 1 + (ways.size() - apart + 1) / 2 + (apart > 0 ? 1 + (apart + 1) / 2 : 0);
				ways.forEach(o -> keys.add(s.item.name + "|" + o.key));
				if (s.method.totem != null)
				{
					List<Calculator.Decoration> all = Calculator.decorations(skill, s.item, s.method.totem);
					boolean banked = java.util.Arrays.stream(s.method.totem.decorations).anyMatch(id -> have.applyAsInt(id) > 0);
					list += 1 + (all.size() + (banked ? 1 : 0) + 1) / 2;
					all.forEach(d -> keys.add(s.item.name + Calculator.DECORATION + "|" + d.id));
					keys.add(s.item.name + Calculator.DECORATION + "|" + Calculator.BANKED_FIRST);
				}
				for (String key : keys)
				{
					Map<String, String> with = new HashMap<>(methods);
					Calculator.use(skill, key.split("\\|")[0], key.split("\\|")[1], with);
					if (tried.add(with))
					{
						todo.add(with);
					}
				}
			}
			out.list = Math.max(out.list, list);
		}
		return out;
	}

	private static int lines(List<int[]> cells)
	{
		return (cells.size() + BESIDE_METHOD - 1) / BESIDE_METHOD;
	}

	/** Ground ingredient -> the item you have that is ground into it (unicorn horn), how many there are and how many they give. */
	private final Map<Integer, SectionBuilder.BankItem> raws = new HashMap<>();
	private final Map<Integer, Integer> fromRaw = new HashMap<>();

	private final Map<String, List<SectionBuilder.BankItem>> names = new HashMap<>(); // what you have, by name in small letters

	private void findRaws(List<SectionBuilder.BankItem> items, SectionBuilder.Options options)
	{
		Map<String, List<SectionBuilder.BankItem>> byName = names;
		items.stream().filter(it -> it.quantity > 0).forEach(it -> byName.computeIfAbsent(it.name.toLowerCase(), k -> new ArrayList<>()).add(it));
		Map<String, Integer> ingredients = new HashMap<>();
		for (BankedXpData.Item item : Calculator.items("Herblore"))
		{
			for (Calculator.Method m : Calculator.methods("Herblore", item))
			{
				for (int[] with : m.secondaries == null ? new int[0][] : m.secondaries)
				{
					ingredients.put(options.itemName.apply(with[0]), with[0]);
				}
			}
		}
		HerbloreTable.RAW.forEach((ground, from) ->
		{
			Integer id = ingredients.get(ground);
			for (String raw : id == null ? new ArrayList<String>() : from)
			{
				for (SectionBuilder.BankItem it : HerbloreTable.yield(raw) == 0 ? new ArrayList<SectionBuilder.BankItem>() : byName.getOrDefault(raw.toLowerCase(), new ArrayList<>()))
				{
					raws.putIfAbsent(id, it);
					fromRaw.merge(id, it.quantity * HerbloreTable.yield(raw), Integer::sum);
				}
			}
		});
	}

	private void summary(SectionBuilder b, Calculator calc, Calculator.Settings settings, IntUnaryOperator have)
	{
		b.calculatorMessage(calc.skill);
		int row = b.calculatorRow();
		if (settings.xp >= 0)
		{
			int now = calc.levelNow();
			int after = calc.levelAfter();
			add(row, 0, 1, 200, after > now ? "Level " + now + " now, " + after + " if you use it all" : "Level " + now + " now, same after",
				after > now ? GREEN : WHITE);
		}
		add(row, 200, 1, WIDTH - 200, "", WHITE).right = String.format("Total xp to gain: %,d", Math.round(calc.total));

		// Three buttons that are always there, in the same place
		boolean goalSet = settings.goal > 1;
		Text goal = add(row, 0, 1 + LINE_H, THIRD - 4, goalSet ? "Goal: " + settings.goal : "Set a goal", WHITE);
		goal.action = "goal";
		if (goalSet && settings.xp >= 0)
		{
			long missing = calc.missingXp();
			goal.right = missing > 0 ? compact(missing) + " short" : "reached";
			goal.rightColor = missing > 0 ? RED : GREEN;
			goal.tip = (missing > 0 ? String.format("%,d xp short of your goal", missing) : "Enough banked for your goal");
		}
		Text reset = add(row, THIRD, 1 + LINE_H, THIRD - 4, "Reset choices", WHITE);
		if (settings.alch.isEmpty() && settings.crossed.isEmpty() && settings.method.isEmpty())
		{
			reset.off = true;
		}
		else
		{
			reset.action = "reset";
		}
		StringBuilder keys = new StringBuilder(); // the rows that still count
		calc.rows.stream().filter(r -> !r.crossed).forEach(r -> keys.append('|').append(Calculator.crossKey(r, have)));
		boolean none = calc.rows.isEmpty() && calc.alched.isEmpty();
		boolean hide = keys.length() > 0 || !calc.alched.isEmpty() || none;
		Text all = add(row, 2 * THIRD, 1 + LINE_H, WIDTH - 2 * THIRD, hide ? "Hide all" : "Unhide all", WHITE);
		if (none)
		{
			all.off = true;
		}
		else
		{
			all.action = hide ? "hideall" + keys : "unhideall";
		}
	}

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
				t.tip = t.right.endsWith(" methods") ? String.join("</br>", forWhat) : null;
			}
		}
		if (matters)
		{
			boolean any = with > without;
			Text a = add(first, BESIDE * COL_W, 1, WIDTH - BESIDE * COL_W, "", !any || options.calc.gearOff ? GREY : GREEN);
			a.right = String.format("%s: %,d xp", any ? "With" : "Full set", Math.round(any ? with : full));
			a.tip = any && full > with ? String.format("Full set: %,d xp", Math.round(full)) : null;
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
				tips.put(at, options.itemName.apply(id) + (where != null && where.startsWith(Gear.HOUSE) ? ": in your " + where : "") + "</br>" + pieces.get(from + c).tip);
			}
		}
		return first;
	}

	private static final int QUARTER = (WIDTH + 4) / 4;
	private static final int ALCH_STACK = 10; // smaller stacks aren't offered: gear you'd rather keep
	private static final int ALCH_MOST = 25;

	/** Magic: which kinds of spells count. */
	private void spells(SectionBuilder b, SectionBuilder.Options options)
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
		}
	}

	/** Magic: the runes for it and a row for each stack you could alch; the eye counts it. */
	private void alchemy(SectionBuilder b, Calculator calc, List<SectionBuilder.BankItem> items, Map<Integer, SectionBuilder.BankItem> byReal,
		SectionBuilder.Options options, IntUnaryOperator have)
	{
		int bar = b.calculatorBar(calc.level < 55 ? "Low Alchemy" : "High Alchemy");
		long casts = calc.alched.values().stream().mapToLong(n -> n).sum();
		Text sum = add(bar, THIRD, 9, WIDTH - THIRD, "", calc.alchNeeds != null ? RED : casts > 0 ? GREEN : GREY);
		sum.right = calc.alchNeeds != null ? "req " + calc.alchNeeds : casts == 0 ? "no stacks picked"
			: String.format("%,d cast%s, %,d xp", casts, casts == 1 ? "" : "s", Math.round(casts * calc.alchXp));
		int[][] runes = {{NATURE_RUNE, 1}, {FIRE_RUNE, calc.level < 55 ? 3 : 5}};
		boolean free = calc.freeRune(runes, FIRE_RUNE); // from a staff or tome
		int line = b.calculatorItems(free ? java.util.Arrays.asList(NATURE_RUNE) : java.util.Arrays.asList(NATURE_RUNE, FIRE_RUNE), byReal, new HashMap<>(), null);
		for (int c = 0; c < (free ? 1 : 2); c++)
		{
			long need = casts * runes[c][1];
			int banked = have.applyAsInt(runes[c][0]);
			int at = line * SectionBuilder.COLUMNS + c;
			if (need > 0)
			{
				needs.put(at, need > banked ? -need : need);
			}
			tips.put(at, options.itemName.apply(runes[c][0]) + shortNote(need - banked));
		}
		List<SectionBuilder.BankItem> stacks = new ArrayList<>();
		for (SectionBuilder.BankItem it : items)
		{
			if (it.quantity >= ALCH_STACK && it.haPrice > 0 && it.tradeable && it.realId != NATURE_RUNE && it.realId != FIRE_RUNE && byReal.get(it.realId) == it
				&& !options.calc.hidden.contains(Calculator.ALCH + it.realId))
			{
				stacks.add(it);
			}
		}
		stacks.sort(java.util.Comparator.comparingLong(it -> it.gePrice - it.haPrice)); // the most profit first
		List<Integer> ids = new ArrayList<>();
		stacks.subList(0, Math.min(ALCH_MOST, stacks.size())).forEach(it -> ids.add(it.realId));
		calc.alched.keySet().stream().filter(id -> !ids.contains(id) && byReal.containsKey(id)).forEach(ids::add);
		for (int id : ids)
		{
			SectionBuilder.BankItem it = byReal.get(id);
			boolean counts = calc.alched.containsKey(id);
			int at = b.calculatorItems(java.util.Arrays.asList(id), byReal, new HashMap<>(), null);
			made.add(at * SectionBuilder.COLUMNS);
			if (!counts)
			{
				crossed.add(at);
			}
			String prices = String.format("High alch %,d gp, Grand Exchange %,d gp", (long) it.haPrice, (long) it.gePrice);
			tips.put(at * SectionBuilder.COLUMNS, it.name + "</br>" + prices);
			add(at, METHOD_X + 4, 1, METHOD_W - 4, compact(it.haPrice) + " gp each", counts ? WHITE : GREY);
			add(at, METHOD_X + 4, 1 + LINE_H, METHOD_W - 4, String.format("%,d xp", Math.round(it.quantity * calc.alchXp)), GREEN);
			if (!counts)
			{
				notCounted(at);
			}
			rowButtons(at, Calculator.ALCH + id, "alch|" + id, !counts);
		}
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
		if (f == null)
		{
			return;
		}
		Text edit = add(bar, THIRD, 9, THIRD - 4, editing ? "Done" : "Edit", WHITE);
		edit.action = "edit";
		edit.on = editing;
		int metals = b.calculatorRow();
		for (int line = 0; line < 2; line++)
		{
			add(metals, 0, 1 + line * LINE_H, 50, line == 0 ? "Metal 1" : "Metal 2", GREY);
			for (Foundry.Metal m : Foundry.Metal.values())
			{
				Text t = add(metals, 51 + m.ordinal() * 55, 1 + line * LINE_H, 52, m.title, m.level > calc.level ? RED : WHITE);
				t.on = m == (line == 0 ? f.first : f.second);
				t.action = "foundry|" + (line == 0 ? "first|" : "second|") + m.name() + metalsNow;
				t.tip = m.level > calc.level ? "lvl " + m.level : null;
			}
		}
		int mix = b.calculatorRow();
		if (f.second != null)
		{
			Text less = add(mix, 0, 1, 18, "-", WHITE);
			less.action = "foundry|split|" + Math.max(1, f.split - 1) + metalsNow;
			Text more = add(mix, 22, 1, 18, "+", WHITE);
			more.action = "foundry|split|" + Math.min(Foundry.CRUCIBLE - 1, f.split + 1) + metalsNow;
			Text best = add(mix, 206, 1, 76, "Best split", WHITE);
			best.action = "foundry|split|0" + metalsNow;
			best.on = f.best;
		}
		add(mix, f.second == null ? 0 : 46, 1, 156, f.second == null ? Foundry.CRUCIBLE + " " + f.first.title.toLowerCase()
			: f.split + " " + f.first.title.toLowerCase() + " + " + (Foundry.CRUCIBLE - f.split) + " " + f.second.title.toLowerCase(), WHITE);
		Text moulds = add(mix, 288, 1, 90, f.moulds ? "All moulds" : "Basic moulds", WHITE);
		moulds.action = "foundry|moulds|-" + metalsNow;
		moulds.on = f.moulds;
		moulds.tip = f.moulds ? "With the best ones from Kovac's shop"
			: "The ones everyone has";
		String sums = String.format("About quality %d and %,d xp a sword:</br>the average commission, without mistakes", f.quality, Math.round(f.each));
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
				other.tip = "The items you picked can't fill " + f.split + " + " + (Foundry.CRUCIBLE - f.split) + " exactly";
			}
			else if (missing > 0)
			{
				add(mix, 206, 1 + LINE_H, 172, String.format("need %,d more swords", (long) Math.ceil(missing / f.each)), YELLOW).tip = goalTip(calc, (long) Math.ceil(missing / f.each), "swords") + "</br>" + sums;
			}
		}
		foundryItems(b, f, f.first, f.split, metalsNow, byReal, options);
		if (f.second != null)
		{
			foundryItems(b, f, f.second, Foundry.CRUCIBLE - f.split, metalsNow, byReal, options);
		}
		if (editing)
		{
			editFrom = bar;
			editTo = lastRow + 1;
		}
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
				toggles.put(at + c, "foundry|item|" + id + metalsNow);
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
					tips.put(at + c, name + each + ": kept");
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
				t.tip = missing > 0 || !changes ? null : tip.toString();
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

	private void materials(SectionBuilder b, Calculator calc, SectionBuilder.Options options,
		Map<Integer, SectionBuilder.BankItem> byReal, IntUnaryOperator have)
	{
		boolean groups = calc.skill.equals("Farming"); // a bar for each kind of patch
		if (!groups)
		{
			b.calculatorBar("Your materials");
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
		boolean afterList = false;
		for (int i = 0; i < calc.rows.size(); i++)
		{
			Calculator.Row row = calc.rows.get(i);
			boolean starts = groups && (i == 0 || FarmingSeeds.group(row.first().item) != FarmingSeeds.group(calc.rows.get(i - 1).first().item));
			if (starts)
			{
				b.calculatorBar(FarmingSeeds.GROUPS.get(FarmingSeeds.group(row.first().item)));
			}
			List<int[]> cell = cells.get(i);
			List<Integer> ids = new ArrayList<>();
			for (int[] c : cell)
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
				Calculator.Step step = row.steps.get(cell.get(c)[2]);
				if (ids.get(c) == COINS && cell.get(c)[1] == WITH && needed(step, COINS) > 0)
				{
					fees.put(c, needed(step, COINS));
				}
				else if (cell.get(c)[1] == SEEDS && step.counts())
				{
					long houses = row.steps.get(cell.get(c)[2]).amount;
					fees.put(c, houses * BirdHouses.PER_HOUSE);
					seedTip = BirdHouses.tip(houses, have, options.itemName);
				}
			}
			int lines = 0;
			for (int from = 0, to; from < ids.size(); from = to)
			{
				to = Math.min(ids.size(), from + BESIDE_METHOD);
				lines++;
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
					int position = line * SectionBuilder.COLUMNS + c - from;
					mark(position, cell.get(c), row, calc, options, have, together, left);
				}
				if (row.crossed)
				{
					crossed.add(line);
				}
			}
			boolean open = row.first().item.name.equals(options.calc.open);
			int most = open ? room.lines : room.shared.getOrDefault(row.first().item.itemId, 0);
			while (lines++ < most)
			{
				b.calculatorRow(); // another choice takes this line
			}
			if (afterList && !starts)
			{
				this.starts.add(at);
			}
			int inHopper = options.calc.hopper.getOrDefault(row.first().item.itemId, 0);
			if (inHopper > 0 && ids.size() < 3)
			{
				// Can't be withdrawn, so it's not a number on the item but beside it
				boolean banked = have.applyAsInt(row.first().item.itemId) > inHopper;
				add(at, ids.size() * COL_W, 1, METHOD_X - 8 - ids.size() * COL_W, banked ? String.format("+ %,d in the hopper", inHopper) : "in the hopper", YELLOW).tip
					= LAST_VISIT;
			}
			label(at, row, calc, options, row.crossed ? new ArrayList<>() : shortOf(row, have, left, options));
			if (row.crossed)
			{
				notCounted(at);
			}
			rowButtons(at, calc.hideKey(row, have), "cross|" + Calculator.crossKey(row, have), row.crossed);
			afterList = open;
			if (open)
			{
				methodList(b, row, calc, options, have);
			}
		}
	}

	private static final int PICKS_X = 2 * COL_W + 10; // after two items and an arrow
	private static final int PICK_W = 31;
	private static final int PICKS = 6; // on a line; more go on a second one, under the potions (paste is always first)
	private static final int RESULT_X = PICKS_X + PICKS * PICK_W + 2; // Herblore: what's picked, its xp and what's wrong

	/**
	 * Herblore: every herb and unfinished potion on one line without open places. Two items (grimy and clean, or the potion
	 * and what goes in it), a picture of each thing it can become, and the xp. What rows share, or has no place there, is
	 * together under "Supplies" at the end.
	 */
	private void potions(SectionBuilder b, Calculator calc, SectionBuilder.Options options, Map<Integer, SectionBuilder.BankItem> byReal, IntUnaryOperator have)
	{
		IntUnaryOperator stock = id -> have.applyAsInt(id) + fromRaw.getOrDefault(id, 0);
		Map<Integer, Long> together = new HashMap<>();
		calc.rows.stream().filter(r -> !r.crossed).flatMap(r -> r.steps.stream()).flatMap(s -> s.with.stream()).forEach(w -> together.merge((int) w[0], w[1], Long::sum));
		Map<Integer, Long> left = new HashMap<>();
		Set<Integer> supplies = new java.util.LinkedHashSet<>();
		Set<Integer> ground = new java.util.HashSet<>(); // ingredients whose raw item is in a potion's row already
		int group = -1;
		int unfinished = Calculator.POTION_GROUPS.indexOf("Unfinished potions");
		// With something to grind for any of them, every unfinished potion's row has a place for it, so all line up
		boolean anyRaw = calc.rows.stream().filter(r -> Calculator.potionGroup(r.first().item) == unfinished)
			.flatMap(r -> Calculator.methods("Herblore", r.first().item).stream())
			.anyMatch(m -> m.secondaries.length > 0 && raws.containsKey(m.secondaries[0][0]));
		for (Calculator.Row row : calc.rows)
		{
			Calculator.Step first = row.first();
			boolean starts = group != Calculator.potionGroup(first.item);
			if (starts)
			{
				group = Calculator.potionGroup(first.item);
				int bar = b.calculatorBar(Calculator.POTION_GROUPS.get(group));
				if (first.item.name.startsWith("GRIMY_") || group == 1 && calc.rows.stream().anyMatch(r -> r.first().item.name.startsWith("GRIMY_")))
				{
					cleaning(bar, calc);
				}
				if (group == 0)
				{
					minimize(bar, calc, options.calc.mixologySmall);
				}
			}
			if (group == 0 && options.calc.mixologySmall)
			{
				continue;
			}
			BankedXpData.Item chooses = first.item; // the clean herb, or what's in the first place
			List<int[]> cells = new ArrayList<>();
			cells.add(new int[]{first.item.itemId, STEP, 0});
			int beside = 0; // what goes in it, on the row itself
			if (first.item.name.startsWith("GRIMY_"))
			{
				chooses = Calculator.byId("Herblore", first.method.outputId);
				cells.add(new int[]{chooses.itemId, row.steps.size() > 1 ? STEP : NONE, 1});
			}
			else if (Calculator.isCleanHerb(first.item.itemId))
			{
				cells.add(0, new int[]{grimy(first.item).itemId, NONE, 0});
			}
			else if (!Calculator.isShared(first.item) && first.method.secondaries.length > 0)
			{
				beside = first.shownWith.isEmpty() ? first.method.secondaries[0][0] : (int) first.shownWith.get(0)[0];
				if (anyRaw)
				{
					cells.add(raws.containsKey(beside) ? new int[]{beside, RAW, 0} : new int[]{0, NONE, 0}); // right before the ground one
				}
				cells.add(new int[]{beside, WITH, 0});
				ground.add(beside);
			}
			for (Calculator.Step s : row.steps)
			{
				for (long[] w : s.shownWith)
				{
					if (w[0] != beside)
					{
						supplies.add((int) w[0]);
					}
				}
			}
			List<Integer> ids = new ArrayList<>();
			cells.forEach(c -> ids.add(c[1] == RAW ? raws.get(c[0]).realId : packedOr(c[0], byReal)));
			int at = b.calculatorItems(ids, byReal, new HashMap<>(), null);
			for (int c = 0; c < cells.size(); c++)
			{
				int position = at * SectionBuilder.COLUMNS + c;
				if (cells.get(c)[0] == 0)
				{
					continue;
				}
				if (cells.get(c)[1] == NONE)
				{
					made.add(position);
					dimmed.add(position);
					tips.put(position, options.itemName.apply(cells.get(c)[0]));
					continue;
				}
				mark(position, cells.get(c), row, calc, options, have, together, left);
			}
			if (row.crossed)
			{
				crossed.add(at);
			}
			else if (row.counted() == null && first.shown > 0 && first.needs == null && !calc.ranOut(row))
			{
				empty.add(at); // the row stays, so nothing moves with the herb's eye
			}
			if (!starts)
			{
				this.starts.add(at);
			}
			row.steps.forEach(s -> itemRows.put(s.item.name, at));
			itemRows.put(chooses.name, at);
			if (Calculator.isShared(first.item))
			{
				int inHopper = options.calc.hopper.getOrDefault(first.item.itemId, 0);
				if (inHopper > 0)
				{
					boolean banked = have.applyAsInt(first.item.itemId) > inHopper;
					add(at, COL_W + 4, 1, RESULT_X - COL_W - 8, banked ? String.format("+ %,d in the hopper", inHopper) : "in the hopper", YELLOW).tip
						= LAST_VISIT;
				}
			}
			else
			{
				picks(b, group == unfinished && anyRaw ? 3 : 2, at, row, chooses, calc, options);
			}
			result(at, row, calc, options, row.crossed ? new ArrayList<>() : shortOf(row, stock, left, options));
			rowButtons(at, calc.hideKey(row, have), "cross|" + Calculator.crossKey(row, have), row.crossed);
		}
		supplies(b, supplies, ground, together, options, byReal, have);
	}

	private int packedOr(int id, Map<Integer, SectionBuilder.BankItem> byReal)
	{
		SectionBuilder.BankItem loose = byReal.get(id);
		return (loose == null || loose.quantity == 0) && packs.containsKey(id) ? packs.get(id).get(0).realId : id;
	}

	private static BankedXpData.Item grimy(BankedXpData.Item clean)
	{
		return Calculator.items("Herblore").stream().filter(i -> i.name.startsWith("GRIMY_") && i.activities.get(0).outputId == clean.itemId)
			.findFirst().orElse(clean);
	}

	/** The button that leaves only the bar of the pastes, with their xp on it. */
	private void minimize(int bar, Calculator calc, boolean small)
	{
		Text t = add(bar, 2 * THIRD, 9, WIDTH - 2 * THIRD, small ? "Show" : "Minimize", WHITE);
		t.action = "mixology";
		if (small)
		{
			double xp = calc.rows.stream().filter(r -> !r.crossed && Calculator.isShared(r.first().item)).mapToDouble(r -> r.xp).sum();
			add(bar, THIRD, 9, THIRD - 8, "", GREEN).right = String.format("%,d xp", Math.round(xp));
		}
	}

	private static final List<String> CLEANING = java.util.Arrays.asList("CLEAN_", "DEGRIME_", "NARDAH_CLEAN_");
	private static final List<String> CLEANING_NAMES = java.util.Arrays.asList("Clean by hand", "Degrime spell", "Zahur cleans");

	/** One button for how you clean all herbs: a click goes to the next way. */
	private void cleaning(int bar, Calculator calc)
	{
		BankedXpData.Item first = calc.rows.stream().map(r -> r.first().item).filter(i -> i.name.startsWith("GRIMY_")).findFirst().get();
		String now = calc.optionInUse(first);
		int way = Math.max(0, java.util.stream.IntStream.range(0, 3).filter(i -> now.startsWith(CLEANING.get(i))).findFirst().orElse(0));
		Text t = add(bar, 2 * THIRD, 9, WIDTH - 2 * THIRD, CLEANING_NAMES.get(way), WHITE);
		t.action = "clean|" + CLEANING.get((way + 1) % 3);
	}

	/** @param from the first place that's free: the pictures start one further when the row has a raw item too */
	private void picks(SectionBuilder b, int from, int at, Calculator.Row row, BankedXpData.Item chooses, Calculator calc, SectionBuilder.Options options)
	{
		List<HerbChoices.Choice> choices = HerbChoices.of(calc, chooses);
		String cleans = row.first().item == chooses ? "" : calc.optionInUse(row.first().item);
		boolean stops = cleans.endsWith("."); // only cleaned until now
		int left = PICKS_X + (from - 2) * COL_W;
		int max = PICKS - 2 * (from - 2);
		int more = choices.size() > max ? b.calculatorRow() : at;
		if (more != at && solid(at) < 1)
		{
			(row.crossed ? crossed : empty).add(more);
		}
		for (int i = 0; i < choices.size(); i++)
		{
			HerbChoices.Choice c = choices.get(i);
			Pick p = new Pick();
			int place = i < max ? i : 1 + (i - max) % (max - 1);
			p.of = at;
			p.row = i < max ? at : more;
			p.first = i == 0;
			p.x = left + place * PICK_W;
			p.width = PICK_W;
			p.itemId = c.last().outputId;
			p.on = c.on && !stops;
			String needs = c.needs(calc);
			p.tooHard = needs != null;
			p.action = choices.size() == 1 ? null
				: stops ? "use|" + row.first().item.name + "|" + cleans.replace('.', '>') + c.action.substring(3) : c.action;
			String name = options.itemName.apply(p.itemId);
			String base = name.replaceAll("\\s?\\([1-4]\\)$", "");
			p.dose = base.equals(name) ? 0 : name.charAt(name.length() - 2) - '0';
			p.makes = p.on ? calc.plan(row).made * Math.max(1, p.dose) : 0;
			long stored = 0; // doses
			for (int dose = p.dose == 0 ? 0 : 4; dose >= (p.dose == 0 ? 0 : 1); dose--)
			{
				List<SectionBuilder.BankItem> found = names.getOrDefault((base + (dose == 0 ? "" : "(" + dose + ")")).toLowerCase(), new ArrayList<>());
				long all = found.stream().mapToLong(it -> it.quantity).sum();
				long elsewhere = found.stream().mapToLong(it -> it.inPouch).sum();
				p.have += (all - elsewhere) * Math.max(1, dose);
				stored = Math.max(stored, elsewhere * Math.max(1, dose)); // the same doses are listed once in every size: see Storage.potionItems
			}
			p.have += stored;
			p.tip = base + (needs != null ? " (" + needs + ")" : "")
				+ (stored > 0 && p.dose > 0 ? String.format("</br>%,d doses in potion storage", stored) : "");
			picks.add(p);
		}
	}

	/** At the end of a herb's or potion's row: its xp, and under it what's wrong. */
	private void result(int at, Calculator.Row row, Calculator calc, SectionBuilder.Options options, List<long[]> shortOf)
	{
		Calculator.Plan plan = calc.plan(row);
		StringBuilder tip = new StringBuilder();
		if (Calculator.isShared(row.first().item))
		{
			tip.append("</br>Estimate: the average order at your level");
		}
		String what = "";
		int color = RED;
		if (plan.needs != null)
		{
			what = plan.needs;
		}
		else if (!shortOf.isEmpty())
		{
			shortOf.forEach(m -> tip.append(String.format("</br>Short of %,d x %s", m[1], options.itemName.apply((int) m[0]))));
		}
		long more = calc.moreForGoal(row);
		if (more > 0)
		{
			tip.append("</br>" + goalTip(calc, more, goalItems(row, options)));
		}
		boolean none = row.counted() == null;
		String xp = none ? "" : Math.round(row.xp) > 0 ? String.format("%,d xp", Math.round(row.xp)) : String.format("%,d made", plan.made);
		if (none && !row.crossed && what.isEmpty() && calc.ranOut(row))
		{
			what = "none left";
			color = GREY;
		}
		if (row.crossed || empty.contains(at))
		{
			what = "left out";
			color = GREY;
		}
		int width = WIDTH - 20 - RESULT_X;
		Pick on = picks.stream().filter(p -> p.of == at && p.on).findFirst().orElse(null);
		String name = Calculator.isShared(row.first().item) ? options.itemName.apply(row.first().item.itemId) : on == null ? "Clean only"
			: options.itemName.apply(on.itemId).replaceAll("\\s?\\([1-4]\\)$", "");
		if (xp.endsWith(" made") && on != null && on.dose > 0)
		{
			xp = String.format("%,d doses", on.makes);
		}
		// The name on one line, or two if it has to, and one thing under it: a level you miss, or the xp. (What the
		// goal takes is in the hover text: the row is full.)
		String[] lines = twoLines(name, width);
		if (what.isEmpty())
		{
			what = xp;
			color = Math.round(row.xp) > 0 ? GREEN : WHITE;
		}
		List<Text> out = new ArrayList<>();
		for (int i = 0; i < lines.length; i++)
		{
			out.add(add(at, RESULT_X, lines.length > 1 ? i * 11 - 3 : 1, width, lines[i], WHITE));
		}
		out.add(add(at, RESULT_X, lines.length > 1 ? 19 : 1 + LINE_H, width, what, color));
		out.forEach(CalculatorView::shorten);
		String shown = out.subList(0, lines.length).stream().map(t -> t.text).collect(java.util.stream.Collectors.joining(" "));
		String hover = ((sameName(shown, name) ? "" : name) + tip).replaceAll("^</br>", "");
		for (Text t : out)
		{
			t.tip = hover.isEmpty() ? null : hover;
		}
	}

	/** What the goal takes, as much of it as fits: "need 1,512 more logs". Null if not even the number does. */
	private static String goalText(long more, String items, int width)
	{
		String n = String.format("%,d", more);
		for (String text : new String[]{"need " + n + " more " + items, n + " more " + items, "need " + n + " more", n + " more"})
		{
			if (FM.stringWidth(text.trim()) <= width)
			{
				return text.trim();
			}
		}
		return null;
	}

	private static String goalTip(Calculator calc, long more, String items)
	{
		return String.format("%,d more %s would reach level %d,</br>on top of everything counted here", more, items.isEmpty() ? "of these" : items, calc.goal());
	}

	/** What the goal's number counts, in one word: "logs". Empty if there's no plain word for it. */
	static String goalItems(Calculator.Row row, SectionBuilder.Options options)
	{
		Calculator.Step first = row.counted();
		if (first == null)
		{
			return "";
		}
		String name = options.itemName.apply(first.item.itemId).toLowerCase();
		if (name.endsWith("(unf)"))
		{
			return "potions";
		}
		if (name.startsWith("grimy ") || name.endsWith(" leaf") || name.endsWith(" weed"))
		{
			return "herbs";
		}
		String last = name.replaceAll("\\s*\\(.*\\)$", "").replaceAll(".* ", "");
		return GOAL_ITEMS.getOrDefault(last, "");
	}

	private static final Map<String, String> GOAL_ITEMS = new HashMap<>();

	static
	{
		for (String same : new String[]{"logs", "bones", "ashes", "ore", "essence", "remains", "bolts", "arrowtips", "tips", "seaweed", "leather",
			"dragonhide", "paste", "shards", "salvage", "meat", "bonemeal", "flax", "wool", "clay", "shrimps", "anchovies", "grapes", "yarn", "fur"})
		{
			GOAL_ITEMS.put(same, same);
		}
		for (String one : new String[]{"bar", "seed", "sapling", "plank", "talisman", "head", "hide", "cowhide", "orb", "shortbow", "longbow", "stock",
			"amulet", "necklace", "bracelet", "ring", "skull", "shell", "shark", "lobster", "potato"})
		{
			GOAL_ITEMS.put(one, one + (one.equals("potato") ? "es" : "s"));
		}
		GOAL_ITEMS.put("house", "houses");
		GOAL_ITEMS.put("log", "logs");
	}

	/** Whether a name is there in full, on one line or two. */
	private static boolean sameName(String shown, String name)
	{
		return shown.replace(" ", "").equalsIgnoreCase(name.replace(" ", ""));
	}

	/** The full name for hovering, where there's only a shorter one to see. */
	private static void named(Text t, String name)
	{
		t.tip = sameName(t.text, name) && !tooLong(t) ? null : name;
	}

	/** Shorter if it doesn't fit, and then with the full name for hovering. */
	private static void shorten(Text t, String name)
	{
		String before = t.text;
		shorten(t);
		t.tip = t.text.equals(before) && !tooLong(t) ? null : name;
	}

	private static boolean tooLong(int width, Text t)
	{
		return FM.stringWidth(t.text) + (t.right == null ? 0 : FM.stringWidth(t.right) + 4) + 8 > width;
	}

	private static String shortNote(long missing)
	{
		return missing > 0 ? String.format("</br>Short of %,d", missing) : "";
	}

	private static final String LAST_VISIT = "When you last visited";

	private static String[] twoLines(String name, int width)
	{
		String s = name.replace(" potion", "").replace("Superanti", "Super anti");
		int space = s.lastIndexOf(' ');
		return FM.stringWidth(name) <= width ? new String[]{name} : FM.stringWidth(s) <= width || space < 0 ? new String[]{s}
			: new String[]{s.substring(0, space), s.substring(space + 1)};
	}

	/** Herblore: what the rows above take together, and what you still have to grind for them. */
	private void supplies(SectionBuilder b, Set<Integer> supplies, Set<Integer> ground, Map<Integer, Long> together, SectionBuilder.Options options,
		Map<Integer, SectionBuilder.BankItem> byReal, IntUnaryOperator have)
	{
		List<int[]> cells = new ArrayList<>();
		for (int id : supplies)
		{
			if (raws.containsKey(id) && !ground.contains(id))
			{
				cells.add(new int[]{id, RAW});
			}
			cells.add(new int[]{id, WITH});
		}
		if (cells.isEmpty())
		{
			return;
		}
		b.calculatorBar("Supplies");
		for (int from = 0; from < cells.size(); from += SectionBuilder.COLUMNS)
		{
			List<int[]> line = cells.subList(from, Math.min(cells.size(), from + SectionBuilder.COLUMNS));
			List<Integer> ids = new ArrayList<>();
			Map<Integer, Long> fees = new HashMap<>();
			for (int[] c : line)
			{
				if (c[0] == COINS && together.getOrDefault(COINS, 0L) > 0)
				{
					fees.put(ids.size(), together.get(COINS));
				}
				ids.add(c[1] == RAW ? raws.get(c[0]).realId : packedOr(c[0], byReal));
			}
			int at = b.calculatorItems(ids, byReal, fees, null);
			for (int c = 0; c < line.size(); c++)
			{
				int position = at * SectionBuilder.COLUMNS + c;
				int id = line.get(c)[0];
				String name = options.itemName.apply(id);
				long need = together.getOrDefault(id, 0L);
				int banked = have.applyAsInt(id);
				int raw = fromRaw.getOrDefault(id, 0);
				if (line.get(c)[1] == RAW)
				{
					SectionBuilder.BankItem it = raws.get(id);
					long now = Math.min(raw, Math.max(0, need - banked));
					long items = (long) Math.ceil(now / (double) HerbloreTable.yield(it.name));
					tips.put(position, it.name);
					need = items;
				}
				else if (!fees.containsKey(c))
				{
					tips.put(position, name + packNote(id) + (WikiLists.contains("unbankable", name) ? "" : shortNote(need - banked - raw)));
					need = need > banked + (long) raw && !WikiLists.contains("unbankable", name) ? -need : need;
				}
				else
				{
					continue; // (coins have their own number and hover text)
				}
				if (need == 0)
				{
					dimmed.add(position);
				}
				else
				{
					needs.put(position, need);
				}
			}
		}
	}

	/** Draws the pictures to pick from: how many you have on top, and how many you'd make under the one that's picked. */
	void drawPicks(Graphics2D g, int originX, int originY, int rowH, Rectangle view, java.awt.Point mouse, Map<Rectangle, String> buttons,
		Consumer<String> tooltip, java.util.function.IntFunction<java.awt.image.BufferedImage> icon)
	{
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		for (Pick p : picks)
		{
			Rectangle r = new Rectangle(originX + p.x, originY + p.row * rowH, p.width, rowH - 2);
			Rectangle seen = r.intersection(view);
			if (seen.isEmpty())
			{
				continue;
			}
			boolean hover = mouse != null && seen.contains(mouse);
			if (p.action != null)
			{
				buttons.put(seen, p.action);
			}
			if (hover)
			{
				tooltip.accept(p.tip);
			}
			float row = solid(p.row);
			solid(g, row);
			if (p.first)
			{
				int x = r.x - 14;
				int y = r.y + 17;
				g.setColor(ARROW);
				g.fillRect(x, y - 1, 5, 2);
				g.fillPolygon(new int[]{x + 5, x + 9, x + 5}, new int[]{y - 4, y, y + 4}, 3);
			}
			if (p.on)
			{
				g.setColor(PICKED);
				g.fillRect(r.x, r.y, r.width - 1, r.height);
				g.setColor(BUTTON_EDGE);
				g.drawRect(r.x, r.y, r.width - 2, r.height - 1);
			}
			java.awt.image.BufferedImage image = icon.apply(p.itemId);
			if (image != null)
			{
				solid(g, row * (p.on ? 1 : hover && p.action != null ? 0.9f : p.tooHard ? 0.25f : 0.5f));
				g.drawImage(image, r.x + (r.width - 36) / 2, r.y + 2, null);
			}
			solid(g, row * (p.on ? 1 : 0.75f));
			text(g, compact(p.have).replace(",", ""), r.x + 2, r.y + 10, 0xFFFF00);
			if (p.makes > 0)
			{
				String s = compact(p.makes);
				text(g, s, r.x + r.width - 3 - fm.stringWidth(s), r.y + r.height - 2, WHITE);
			}
		}
		solid(g, 1);
	}

	/** The eye and the x at the end of a row. */
	private void rowButtons(int row, String hideKey, String eyeAction, boolean skipped)
	{
		Text hide = add(row, WIDTH - 16, 1 + LINE_H, 16, "x", RED);
		hide.action = "hide|" + hideKey;
		Text eye = add(row, WIDTH - 16, 1, 16, "", WHITE);
		eye.eye = skipped ? 2 : 1;
		eye.action = eyeAction;
	}

	/** A bar at the end with the rows you hid, each with a button to bring it back. */
	private void hiddenRows(SectionBuilder b, Calculator calc, SectionBuilder.Options options)
	{
		List<String> hidden = options.calc.hidden;
		if (hidden.isEmpty())
		{
			return;
		}
		int bar = b.calculatorMessage(hidden.size() + " hidden row" + (hidden.size() == 1 ? "" : "s"));
		Text open = add(bar, THIRD, 9, THIRD - 4, options.calc.hiddenOpen ? "Close list" : "Show list", WHITE);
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
			String name = first.startsWith(Calculator.ALCH) ? options.itemName.apply(Integer.parseInt(first.substring(Calculator.ALCH.length()))) + " (alchemy)" : first;
			for (BankedXpData.Item item : Calculator.items(calc.skill))
			{
				name = item.name.equals(first) ? options.itemName.apply(item.itemId) : name;
			}
			named(add(row, x, y, WIDTH / 2 - 56, name, WHITE), name);
			Text show = add(row, x + WIDTH / 2 - 52, y, 44, "Show", WHITE);
			show.action = "show|" + hidden.get(i);
		}
	}

	private static final int NATURE_RUNE = 561;
	private static final int FIRE_RUNE = 554;
	private static final int COINS = 995;
	private static final int STEP = 0; // a counted material: {item id, STEP, index of its step}
	private static final int WITH = 1; // another ingredient
	private static final int MADE = 2; // the product
	private static final int DECORATION = 3; // a banked totem decoration
	private static final int SEEDS = 4; // what fills a bird house
	private static final int NONE = 6; // the other kind of a herb, of which you have none
	private static final int RAW = 5; // {what it's ground into, RAW, step}: you have some to grind
	private static final int ANY_SEED = -1; // instead of an item id: whatever seeds a bird house takes

	/** The items of a row, in order: material, what goes with it, what it makes. */
	static List<int[]> cells(Calculator.Row row, IntUnaryOperator have)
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
		// What goes into a shared row fits on one line: the material on the left, what it makes on the right
		boolean oneLine = row.last().feeds != null && !Calculator.isUnfinished(row.last().feeds.item);
		for (int kind : oneLine ? new int[]{WITH, STEP} : new int[]{WITH, DECORATION, MADE, STEP})
		{
			for (int c = out.size() - 1; c > 0 && out.size() > (oneLine ? BESIDE_METHOD : MAX_CELLS); c--)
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
				made.add(position);
				int swords = calc.foundry == null ? 0 : calc.foundry.used.getOrDefault(cell[0], 0);
				String melted = swords > 0 ? String.format("</br>%,d go in swords", swords) : "";
				if (s.counts() && !s.madeFrom.isEmpty())
				{
					needs.put(position, s.amount);
					tips.put(position, name + madeFrom(s, options));
				}
				else if (s.counts())
				{
					tips.put(position, name + (packs.containsKey(cell[0]) || s.amount != have.applyAsInt(cell[0]) ? String.format(": %,d", s.amount) : "") + melted + packNote(cell[0]));
				}
				else if (s.status == Calculator.Status.COUNTED)
				{
					dimmed.add(position);
					tips.put(position, name + melted);
				}
				else
				{
					dimmed.add(position);
					tips.put(position, name);
				}
				break;
			case DECORATION:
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
					tips.put(position, name + more);
				}
				else if (!s.totems.used.containsKey(cell[0]))
				{
					tips.put(position, name + more);
				}
				else
				{
					tips.put(position, name + more);
				}
				break;
			case MADE:
				made.add(position);
				if (s.totems != null && s.counts())
				{
					needs.put(position, cell[0] == Calculator.TOTEM_ICON ? s.totems.made : s.totems.cut);
				}
				else if (s.counts() && (s.feeds != null || calc.skill.equals("Runecraft") && calc.made(s) != s.amount))
				{
					needs.put(position, calc.made(s)); // (several runes from an essence)
				}
				if (!s.counts())
				{
					dimmed.add(position);
				}
				tips.put(position, cell[0] == Calculator.TOTEM_ICON ? "Vale Totems" : !s.counts() || needs.containsKey(position) || calc.made(s) == s.amount ? name : String.format("%,d x %s", calc.made(s), name));
				break;
			case SEEDS: // (like coins, the slot has its own hover text)
				if (!s.counts())
				{
					dimmed.add(position);
					tips.put(position, "Bird house seeds");
				}
				break;
			case RAW:
				SectionBuilder.BankItem raw = raws.get(cell[0]);
				int gives = fromRaw.get(cell[0]);
				long stock = have.applyAsInt(cell[0]) + (long) gives;
				long now = row.crossed ? stock : left.getOrDefault(cell[0], stock);
				long grind = Math.min(Math.min(now, gives), Math.max(0, needed(s, cell[0]) - Math.max(0, now - gives))); // ground ones first
				if (grind > 0)
				{
					needs.put(position, (long) Math.ceil(grind / (double) HerbloreTable.yield(raw.name)));
				}
				else
				{
					dimmed.add(position);
				}
				tips.put(position, raw.name);
				break;
			default:
				if (needed(s, cell[0]) == 0)
				{
					dimmed.add(position);
					tips.put(position, name);
				}
				else if (cell[0] != COINS) // (the coins slot has its own hover text)
				{
					long need = needed(s, cell[0]);
					int toGrind = fromRaw.getOrDefault(cell[0], 0);
					long banked = have.applyAsInt(cell[0]) + (long) toGrind;
					long all = together.getOrDefault(cell[0], 0L);
					// The rows above use theirs first
					boolean runsOut = need > (row.crossed ? banked : left.getOrDefault(cell[0], banked));
					needs.put(position, runsOut ? -need : need);
					tips.put(position, name + packNote(cell[0]) + (all > need ? String.format("</br>All rows together need %,d", all) : "")
						+ shortNote(Math.max(all, need) - banked));
				}
		}
	}

	/** Which rows what you'd have comes from. */
	private static String madeFrom(Calculator.Step s, SectionBuilder.Options options)
	{
		StringBuilder out = new StringBuilder();
		int max = 8; // (the others: "and 3 more kinds")
		for (Calculator.Step bones : s.madeFrom.subList(0, Math.min(max, s.madeFrom.size())))
		{
			out.append(String.format("</br>%,d from %,d x %s", (long) Math.floor(bones.amount * bones.method.outputQty), bones.amount,
				options.itemName.apply(bones.item.itemId)));
		}
		out.append(s.madeFrom.size() > max ? "</br>and " + (s.madeFrom.size() - max) + " more" : "");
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
		if (choice == null)
		{
			add(at, under, 1, METHOD_W - 4, keys ? String.format("About %,.0f xp a key", calc.each(last.item, last.method))
				: Calculator.only(last.item, last.method), WHITE);
			shorten(texts.get(texts.size() - 1), last.method.name);
		}
		else
		{
			Text method = add(at, x, 1, METHOD_W, Calculator.button(choice.item, last.method), WHITE);
			method.action = "open|" + row.first().item.name; // (stays the same whatever you choose in the list)
			method.right = "v";
			shorten(method, last.method.name);
			method.on = row.first().item.name.equals(options.calc.open);
		}
		if (first.status == Calculator.Status.LEVEL)
		{
			add(at, under, 1 + LINE_H, METHOD_W - 4, "req " + first.needs, RED);
			return;
		}
		if (row.counted() == null)
		{
			add(at, under, 1 + LINE_H, METHOD_W - 4, calc.ranOut(row) ? "none left" : calc.foundry == null ? "none counted" : "all go in swords", GREY);
			return;
		}
		String made = null; // for a row of its own: "108 shards"
		if (last.feeds != null)
		{
			String product = options.itemName.apply(last.feeds.item.itemId);
			made = String.format("%,d %s", last.counts() ? calc.made(last) : 0,
				Calculator.isUnfinished(last.feeds.item) ? "unfinished" : product.substring(product.lastIndexOf(' ') + 1).toLowerCase());
		}
		StringBuilder tip = new StringBuilder();
		for (Calculator.Step s : row.steps)
		{
			if (s.counts()) // what the xp counts on, where that isn't plain
			{
				tip.append(s.totems != null ? "</br>3 right animals, no ent trail bonus" : s.method.crop != null ? s.method.crop.tip(calc.level, calc.gear.yield(s.method.crop))
					: s.method.key.startsWith(Mixology.KEY) ? "</br>Estimate: the average order at your level"
					: keys ? "</br>Estimate: about 3 minutes a key" : "");
			}
		}
		for (long[] m : shortOf)
		{
			tip.append(String.format("</br>Short of %,d x %s", m[1],
				m[0] == ANY_SEED ? "bird house seeds" : options.itemName.apply((int) m[0])));
		}
		long more = calc.moreForGoal(row);
		boolean only = made != null && Math.round(row.xp) == 0;
		Text xp = add(at, under, 1 + LINE_H, METHOD_W - 4, only ? made : String.format("%,d xp", Math.round(row.xp)), only ? WHITE : GREEN);
		// With a goal, what that takes goes first: what you're short of is also in red on the item itself
		String warning = shortOf.isEmpty() || more > 0 ? null : "short " + compact(shortOf.get(0)[1]);
		for (Calculator.Step s : row.steps)
		{
			warning = s.status == Calculator.Status.LEVEL ? s.needs : warning;
		}
		int end = METHOD_W - 4;
		if (made != null && !only && warning == null && more <= 0)
		{
			xp.right = made;
			xp.rightColor = WHITE;
			if (tooLong(xp))
			{
				xp.right = null; // (it's under the item as well)
			}
		}
		if (warning != null)
		{
			xp.right = warning;
			xp.rightColor = RED;
			shorten(xp);
			end -= FM.stringWidth(warning) + 6;
		}
		String takes = more <= 0 ? "" : "</br>" + goalTip(calc, more, goalItems(row, options));
		String goal = more <= 0 ? null : goalText(more, goalItems(row, options), end - FM.stringWidth(xp.text) - 6);
		if (goal != null) // (else it's in the hover text)
		{
			add(at, under + end - FM.stringWidth(goal), 1 + LINE_H, FM.stringWidth(goal), goal, YELLOW).tip = takes.substring(5);
			takes = "";
		}
		String hover = (tip + takes).replaceAll("^</br>", "");
		xp.tip = hover.isEmpty() ? null : hover;
	}

	/** True if the row's list has a part for this step. (The only thing to do with what you made is in the list before.) */
	private static boolean hasList(Calculator calc, Calculator.Row row, Calculator.Step s)
	{
		return (s == row.first() || Calculator.methods(calc.skill, s.item).size() > 1)
			&& ways(calc, row, s).size() > 1;
	}

	/** The choices for a step. Paste is chosen for the herb itself, not for the unfinished potion you'd make of it. */
	private static List<Calculator.Option> ways(Calculator calc, Calculator.Row row, Calculator.Step s)
	{
		List<Calculator.Option> out = new ArrayList<>(Calculator.options(calc.skill, s.item));
		out.removeIf(o -> !calc.on(o) || calc.rows.stream().anyMatch(r -> r.last().feeds == s
			&& Calculator.direct(calc.skill, r.last().item, o.path.get(o.path.size() - 1)) != null));
		return out;
	}

	final Set<Integer> materials = new HashSet<>(); // what the rows start with

	/** The first material with a row at or below this bank row, or null. */
	String materialFrom(int bankRow)
	{
		return texts.stream().filter(t -> t.row >= bankRow && t.action != null && t.action.startsWith("cross|"))
			.min(java.util.Comparator.comparingInt(t -> t.row)).map(t -> t.action.split("[|+]")[1]).orElse(null);
	}

	/** The bank row a material is in, first or further on, or null. */
	Integer materialRow(String material)
	{
		return texts.stream().filter(t -> t.action != null && t.action.startsWith("cross|")
			&& java.util.Arrays.asList(t.action.split("[|+]")).contains(material)).findFirst().map(t -> t.row).orElse(null);
	}

	/** The bank row a material's method button is in, or null. */
	Integer rowOf(String item)
	{
		return texts.stream().filter(t -> ("open|" + item).equals(t.action)).findFirst().map(t -> t.row).orElse(itemRows.get(item));
	}

	/**
	 * How far the bank should be scrolled so that a row stays where it was on the screen.
	 *
	 * @param from its bank row before, or null if it wasn't there
	 * @param to its bank row now, or null if it's gone
	 */
	static int scroll(int before, Integer from, Integer to, int rowH, int contentHeight, int viewHeight)
	{
		int wanted = from == null || to == null ? before : before + (to - from) * rowH;
		return Math.max(0, Math.min(Math.max(0, contentHeight - viewHeight), wanted));
	}

	/** The open list under a row: for each step with a choice, its ways and what they'd give. */
	private void methodList(SectionBuilder b, Calculator.Row row, Calculator calc, SectionBuilder.Options options, IntUnaryOperator have)
	{
		int line = 0;
		for (Calculator.Step s : row.steps)
		{
			if (!hasList(calc, row, s))
			{
				continue;
			}
			List<Text> choices = new ArrayList<>();
			String inUse = calc.optionInUse(s.item);
			List<Text> combinations = new ArrayList<>(); // Runecraft: these get a list of their own
			List<Calculator.Option> ways = ways(calc, row, s);
			if (calc.skill.equals("Runecraft"))
			{
				ways.sort(java.util.Comparator.comparingInt(o -> o.key.endsWith(Runes.OURANIA) ? 100 : o.path.get(0).level)); // (gives all kinds)
			}
			for (Calculator.Option method : ways)
			{
				String needs = calc.missingLevel(method);
				double xp = calc.xpWith(s, method, have);
				Text t = choice(Runes.combination(method.key) ? combinations : choices, method.name, needs, xp, method.key.equals(inUse), "use|" + s.item.name + "|" + method.key);
				t.tip = tooLong(HALF - 4, t) ? method.path.stream().map(p -> p.name).collect(java.util.stream.Collectors.joining(", then ")) : null;
			}
			line = list(b, line, options.itemName.apply(s.item.itemId) + ":", choices);
			if (!combinations.isEmpty())
			{
				line = list(b, line, "Combination runes:", combinations);
			}
			Calculator.Wood wood = s.method.totem;
			if (wood != null)
			{
				choices = new ArrayList<>();
				Calculator.Decoration cut = calc.decoration(s.item, wood);
				boolean picked = calc.decorationPicked(s.item);
				if (java.util.Arrays.stream(wood.decorations).anyMatch(id -> have.applyAsInt(id) > 0))
				{
					choice(choices, "Banked first", null, calc.xpWith(s, wood, calc.bestDecoration(s.item, wood), false, have), !picked,
						"use|" + s.item.name + Calculator.DECORATION + "|" + Calculator.BANKED_FIRST);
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
					t.tip = d.logs > 1 ? "Takes " + d.logs + " logs each" : null;
				}
				line = list(b, line, "Totem decoration:", choices);
			}
		}
		for (int i = (line + 1) / 2; i < Math.max(line, room.list) / 2 + 1; i++)
		{
			b.calculatorRow(); // another choice brings another list; and at least a line stays free before the next row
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

	private static final String[][] SHORTER = {{"Unfinished blood potion", "Blood potion (unf)"}, {"Extended ", "Ext. "}, {"Haemostatic ", "Haemo. "},
		{"Weapon poison", "Poison"}, {" unfinished", " made"}, {" potion", ""}, {"regeneration", "regen."}};

	/** Shorter words or numbers if it doesn't fit (the hover text has all of it). */
	private static void shorten(Text t)
	{
		for (int i = 0; i < SHORTER.length && tooLong(t); i++)
		{
			t.text = t.text.replace(SHORTER[i][0], SHORTER[i][1]);
		}
		if (tooLong(t) && t.text.matches("[\\d,]+ .*"))
		{
			int end = t.text.indexOf(' ');
			t.text = compact(Long.parseLong(t.text.substring(0, end).replace(",", ""))) + t.text.substring(end);
		}
		if (tooLong(t))
		{
			t.text = t.text.replaceAll("^short ", "-");
			t.right = t.right == null ? null : t.right.replaceAll("^short ", "-");
		}
	}

	/** If a text has to be cut off to fit. */
	static boolean tooLong(Text t)
	{
		return t.eye == 0 && FM.stringWidth(t.text) + (t.right == null ? 0 : FM.stringWidth(t.right) + 4) + (t.action != null || t.off ? 8 : 0) > t.width;
	}

	/** Giants' Foundry while editing: a box with a green tick if the item counts, right of the amount. The whole item is the button. */
	private static void box(Graphics2D g, int x, int y, boolean on, boolean hover)
	{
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
	private static final Color PICKED = new Color(110, 78, 32, 150);
	private static final Color ARROW = new Color(160, 134, 94);
	private static final Color BETWEEN = new Color(98, 84, 62);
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
		for (int row : starts)
		{
			g.setColor(BETWEEN);
			g.drawLine(originX, originY + row * rowH - 1, originX + WIDTH, originY + row * rowH - 1);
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
			Rectangle item = new Rectangle(originX + t.getKey() % SectionBuilder.COLUMNS * COL_W, originY + t.getKey() / SectionBuilder.COLUMNS * rowH, 42, 34);
			Rectangle seen = item.intersection(view);
			if (editing && !seen.isEmpty())
			{
				buttons.put(seen, t.getValue());
				box(g, item.x, item.y, !leftOut.contains(t.getKey()), mouse != null && seen.contains(mouse));
			}
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		for (Map.Entry<Integer, Long> n : needs.entrySet())
		{
			String s = compact(Math.abs(n.getValue()));
			int row = n.getKey() / SectionBuilder.COLUMNS;
			solid(g, solid(row));
			text(g, s, originX + n.getKey() % SectionBuilder.COLUMNS * COL_W + 37 - fm.stringWidth(s),
				originY + n.getKey() / SectionBuilder.COLUMNS * rowH + 33, n.getValue() < 0 && !crossed.contains(row) ? RED : WHITE);
		}
		solid(g, 1);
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
			solid(g, t.eye > 0 || hover && t.action != null ? 1 : solid(t.row)); // the eye stays clear: it's the way back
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
		solid(g, 1);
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
