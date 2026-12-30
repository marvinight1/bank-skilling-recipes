package com.marvinight.bankexpansion;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CalculatorTest
{
	private final Map<Integer, Integer> bank = new HashMap<>();
	private final Map<String, Integer> levels = new HashMap<>();
	private final Calculator.Settings settings = new Calculator.Settings();

	private Calculator calc(String skill)
	{
		return new Calculator(skill, id -> bank.getOrDefault(id, 0), levels, settings);
	}

	private static BankedXpData.Item item(String skill, String name)
	{
		return BankedXpData.forSkill(skill).stream().filter(i -> i.name.equals(name)).findFirst().get();
	}

	private void use(String skill, String item, String key)
	{
		Calculator.use(skill, item, key, settings.method);
	}

	@Test
	public void logsGoToTheBestCutByDefaultAndTheBowsAreStrung()
	{
		levels.put("Fletching", 85);
		bank.put(1513, 1000);
		Calculator c = calc("Fletching");
		assertEquals(1, c.rows.size());
		assertEquals("F_MAGIC_LONGBOW_U", c.rows.get(0).first().method.key);
		assertEquals(183_000, c.total, 0.1); // cut and strung
		settings.off.add("F_MAGIC_LONGBOW_U"); // don't string
		c = calc("Fletching");
		assertEquals(91_500, c.total, 0.1);
		assertEquals(Calculator.Status.OFF, c.rows.get(0).steps.get(1).status);
		levels.put("Fletching", 80); // too low for longbows
		assertEquals("F_MAGIC_SHORTBOW_U", calc("Fletching").rows.get(0).first().method.key);
	}

	@Test
	public void valeTotems()
	{
		levels.put("Fletching", 85);
		bank.put(1513, 1000);
		use("Fletching", "F_MAGIC_LOGS", "@TOTEMS");
		Calculator c = calc("Fletching");
		assertEquals(200, c.rows.get(0).first().totems.made);
		assertEquals(693_920, c.total, 0.1);

		// banked decorations are used before cutting, and don't count a second time for stringing
		bank.put(70, 100); // magic longbow (u)
		c = calc("Fletching");
		assertEquals(220, c.rows.get(0).first().totems.made); // 220 logs + 780 cut + 100 banked
		assertEquals(780, c.rows.get(0).first().totems.cut);
		assertEquals(1, c.rows.size());
		assertEquals(220 * 3103.6 + 780 * 91.5, c.total, 0.1);

		// kept instead: cut everything; left out of stringing too
		settings.off.add("F_MAGIC_LONGBOW_U");
		assertEquals(693_920, calc("Fletching").total, 0.1);
		settings.off.clear();

		// more decorations than needed: one log each, the rest is strung
		bank.put(1513, 10);
		c = calc("Fletching");
		assertEquals(10, c.rows.get(0).first().totems.made);
		assertEquals(10 * 3103.6 + 60 * 91.5, c.total, 0.1);

		// strung bows count too, and can be kept
		bank.put(70, 0);
		bank.put(859, 40);
		assertEquals(10, calc("Fletching").rows.get(0).first().totems.made);
		settings.off.add("#859");
		assertEquals(2, calc("Fletching").rows.get(0).first().totems.made);

		levels.put("Fletching", 79);
		c = calc("Fletching");
		assertEquals(Calculator.Status.LEVEL, c.rows.get(0).first().status);
		assertEquals("lvl 80", c.rows.get(0).first().needs);
		assertEquals(0, c.total, 0);
	}

	@Test
	public void redwoodTotemsUseHikingStaves()
	{
		bank.put(19669, 5);
		use("Fletching", "F_REDWOOD_LOGS", "@TOTEMS");
		assertEquals(3787.2 + 4 * 10.5, calc("Fletching").total, 0.01);
	}

	@Test
	public void herbsGoThroughEveryStepOnce()
	{
		bank.put(199, 10); // grimy guam
		bank.put(249, 5); // guam leaf
		Calculator c = calc("Herblore");
		assertEquals(1, c.rows.size());
		assertEquals(3, c.rows.get(0).steps.size());
		assertEquals(15, c.rows.get(0).steps.get(2).amount);
		assertEquals(10 * 2.5 + 15 * c.rows.get(0).steps.get(2).method.xp, c.total, 0.1);
		settings.off.add("GRIMY_GUAM_LEAF");
		c = calc("Herblore");
		assertEquals(2, c.rows.size());
		assertEquals(5 * c.rows.get(1).steps.get(1).method.xp, c.total, 0.1);
	}

	@Test
	public void bonesShareTheirMethod()
	{
		bank.put(536, 100); // dragon bones
		bank.put(532, 10); // big bones
		assertEquals(100 * 72 + 10 * 15, calc("Prayer").total, 0.1);
		use("Prayer", "DRAGON_BONES", "@GILDED");
		assertEquals((100 * 72 + 10 * 15) * 3.5, calc("Prayer").total, 0.1);
		use("Prayer", "BIG_BONES", "BIG_BONES"); // bury again
		assertTrue(settings.method.isEmpty());
		assertTrue(Calculator.methods("Prayer", item("Prayer", "INFERNAL_ASHES")).stream().anyMatch(m -> m.key.equals("@DEMONIC")));
	}

	@Test
	public void goal()
	{
		levels.put("Fletching", 85);
		settings.xp = 3_258_594;
		settings.goal = 90;
		settings.off.add("F_YEW_LONGBOW_U");
		bank.put(1513, 1000);
		bank.put(1515, 2000);
		use("Fletching", "F_MAGIC_LOGS", "@TOTEMS");
		Calculator c = calc("Fletching");
		assertEquals(843_920, c.total, 0.1);
		assertEquals(87, c.levelAfter());
		assertEquals(1_243_818, c.missingXp());
		assertEquals(1795, c.moreForGoal(c.rows.stream().filter(r -> r.first().totems != null).findFirst().get()));
		settings.goal = 87;
		assertEquals(0, calc("Fletching").missingXp());
	}

	@Test
	public void hiddenRowsLeaveTheListAndTheTotal()
	{
		bank.put(207, 300); // grimy, clean and unfinished ranarr: one row
		bank.put(257, 50);
		bank.put(99, 40);
		bank.put(199, 10);
		Calculator c = calc("Herblore");
		assertEquals(2, c.rows.size());
		Calculator.Row ranarr = c.rows.stream().filter(r -> r.first().item.itemId == 207).findFirst().get();
		double rest = c.total - ranarr.xp;
		settings.hidden.add(c.hideKey(ranarr, id -> bank.getOrDefault(id, 0)));
		c = calc("Herblore");
		assertEquals(1, c.rows.size()); // no part of it comes back as its own row
		assertEquals(rest, c.total, 0.1);
		settings.hidden.clear();

		// hiding totems takes the bows they'd use along; hidden bows aren't used
		bank.put(1513, 100);
		bank.put(70, 20);
		use("Fletching", "F_MAGIC_LOGS", "@TOTEMS");
		c = calc("Fletching");
		assertEquals("F_MAGIC_LOGS+F_MAGIC_LONGBOW_U", c.hideKey(c.rows.get(0), id -> bank.getOrDefault(id, 0)));
		settings.hidden.add("F_MAGIC_LONGBOW_U");
		c = calc("Fletching");
		assertEquals(20, c.rows.get(0).first().totems.made);
		assertTrue(c.rows.get(0).first().totems.offered.isEmpty());
	}

	@Test
	public void hiddenRowsCanBeBroughtBack()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		o.calc.hidden.add("F_MAGIC_LOGS");
		List<SectionBuilder.BankItem> items = Arrays.asList(
			new SectionBuilder.BankItem(1513, "Magic logs", null, new java.util.HashSet<>(), 0, 1000, true, 0, 0));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		assertTrue(r.headers.stream().anyMatch(h -> h.title.equals("1 hidden row")));
		assertFalse(r.calculator.texts.stream().anyMatch(t -> "show|F_MAGIC_LOGS".equals(t.action)));
		o.calc.hiddenOpen = true;
		assertTrue(view(o, items).texts.stream().anyMatch(t -> "show|F_MAGIC_LOGS".equals(t.action)));
		o.calc.hidden.clear();
		CalculatorView v = view(o, items);
		Map<Rectangle, String> buttons = new LinkedHashMap<>();
		java.awt.Graphics2D g = new BufferedImage(500, 400, BufferedImage.TYPE_INT_ARGB).createGraphics();
		v.draw(g, 0, 0, 36, new Rectangle(0, 0, 400, 300), new Point(200, 3 * 36 + 20), buttons, t -> { });
		assertTrue(buttons.containsValue("hide|F_MAGIC_LOGS"));
		buttons.clear();
		v.draw(g, 0, 0, 36, new Rectangle(0, 0, 400, 300), new Point(200, 20), buttons, t -> { }); // mouse on another row
		assertFalse(buttons.containsValue("hide|F_MAGIC_LOGS"));
	}

	/** Every material of every skill at once: sums stay finite, every pile shows once, rows fit, every action works. */
	@Test
	public void everySkillWithEverything()
	{
		for (String skill : Calculator.skills())
		{
			List<SectionBuilder.BankItem> items = new ArrayList<>();
			for (BankedXpData.Item i : BankedXpData.forSkill(skill))
			{
				if (items.stream().noneMatch(b -> b.id == i.itemId))
				{
					items.add(new SectionBuilder.BankItem(i.itemId, i.name, null, new java.util.HashSet<>(), 0, 100, true, 0, 0));
				}
			}
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = skill;
			o.calc.xp = 1000;
			o.calc.goal = 99;
			SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
			assertNotNull(r.calculator);
			assertTrue(skill + " " + r.headers.get(0).title, r.headers.get(0).title.matches(skill + ": [\\d,]+ xp banked"));
			for (CalculatorView.Text t : r.calculator.texts)
			{
				assertTrue(t.row * SectionBuilder.COLUMNS < r.layout.length);
				assertTrue(skill + " " + t.text, t.x + t.width <= SectionBuilder.COLUMNS * 48);
			}
			Map<Integer, Integer> have = new HashMap<>();
			items.forEach(i -> have.put(i.id, 100));
			Calculator c = new Calculator(skill, id -> have.getOrDefault(id, 0), new HashMap<>(), new Calculator.Settings());
			List<String> shown = c.rows.stream().flatMap(x -> x.steps.stream()).map(s -> s.item.name).collect(Collectors.toList());
			assertEquals(skill, shown.size(), shown.stream().distinct().count());
			assertEquals(skill, BankedXpData.forSkill(skill).stream().filter(i -> !i.activities.isEmpty()).count(), shown.size());
			assertEquals(c.total, c.rows.stream().mapToDouble(x -> x.xp).sum(), 0.5);
		}
	}

	private CalculatorView view(SectionBuilder.Options o, List<SectionBuilder.BankItem> items)
	{
		return SectionBuilder.build(Category.CALCULATOR, items, o).calculator;
	}

	@Test
	public void clicksLandOnItemsAndButtonsOnlyInsideTheBanksView()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		o.calc.xp = 0;
		List<SectionBuilder.BankItem> items = Arrays.asList(
			new SectionBuilder.BankItem(1513, "Magic logs", null, new java.util.HashSet<>(), 0, 1000, true, 0, 0));
		CalculatorView v = view(o, items);
		assertEquals("F_MAGIC_LOGS", v.toggles.get(3 * 8));
		Map<Rectangle, String> buttons = new LinkedHashMap<>();
		java.awt.Graphics2D g = new BufferedImage(500, 400, BufferedImage.TYPE_INT_ARGB).createGraphics();
		v.draw(g, 0, 0, 36, new Rectangle(0, 0, 400, 300), new Point(10, 3 * 36 + 10), buttons, t -> { });
		assertEquals("off|F_MAGIC_LOGS", at(buttons, 10, 3 * 36 + 10));
		assertTrue(buttons.containsValue("open|F_MAGIC_LOGS"));
		assertFalse(buttons.containsValue("reset"));
		buttons.clear();
		v.draw(g, 0, 0, 36, new Rectangle(0, 0, 400, 100), null, buttons, t -> { }); // scrolled out of view
		assertNull(at(buttons, 10, 3 * 36 + 10));

		o.calc.open = "F_MAGIC_LOGS";
		assertTrue(view(o, items).texts.stream().anyMatch(t -> "use|F_MAGIC_LOGS|@TOTEMS".equals(t.action)));
	}

	private static String at(Map<Rectangle, String> buttons, int x, int y)
	{
		return buttons.entrySet().stream().filter(e -> e.getKey().contains(x, y)).map(Map.Entry::getValue).findFirst().orElse(null);
	}

	@Test
	public void noSkillOrNothingBanked()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		assertEquals("Pick a skill in the list", SectionBuilder.build(Category.CALCULATOR, new ArrayList<>(), o).headers.get(0).title);
		o.calcSkill = "Cooking";
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, new ArrayList<>(), o);
		assertEquals("Nothing banked for Cooking", r.headers.get(1).title);
	}
}
