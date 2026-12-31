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
		return Calculator.items(skill).stream().filter(i -> i.name.equals(name)).findFirst().get();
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
		levels.put("Fletching", 80); // too low for longbows
		assertEquals("F_MAGIC_SHORTBOW_U", calc("Fletching").rows.get(0).first().method.key);
	}

	@Test
	public void anUnstrungBowStaysUnstrung()
	{
		levels.put("Fletching", 68);
		bank.put(1515, 483);
		BankedXpData.Item logs = item("Fletching", "F_YEW_LOGS");
		assertEquals(65_205, calc("Fletching").total, 0.1); // nothing picked: cut and strung, and the list says so
		assertEquals("F_YEW_SHORTBOW_U>F_YEW_SHORTBOW", calc("Fletching").optionInUse(logs));
		settings.method.put("F_YEW_LOGS", "F_YEW_SHORTBOW_U"); // picked in the version before
		assertEquals(32_602.5, calc("Fletching").total, 0.1);
		use("Fletching", "F_YEW_LOGS", "F_YEW_SHORTBOW_U.");
		Calculator c = calc("Fletching");
		assertEquals(32_602.5, c.total, 0.1);
		assertEquals(1, c.rows.get(0).steps.size()); // no bow string, no strung bow
		assertEquals("F_YEW_SHORTBOW_U.", c.optionInUse(logs));
		assertEquals("Yew shortbow (u)", c.rows.get(0).last().method.name);
		assertEquals("Shortbow (u)", Calculator.button(logs, c.rows.get(0).last().method));
		bank.put(68, 100); // unstrung ones in the bank: a row of their own
		c = calc("Fletching");
		assertEquals(2, c.rows.size());
		assertEquals(100, c.rows.get(1).first().amount);
		use("Fletching", "F_YEW_LOGS", "F_YEW_SHORTBOW_U>F_YEW_SHORTBOW");
		c = calc("Fletching");
		assertEquals(1, c.rows.size());
		assertEquals(65_205 + 6750, c.total, 0.1);
	}

	@Test
	public void stocksStopWhereYouSay()
	{
		bank.put(1515, 10);
		List<String> keys = Calculator.options("Fletching", item("Fletching", "F_YEW_LOGS")).stream()
			.filter(o -> o.key.startsWith("F_YEW_STOCK")).map(o -> o.key).collect(Collectors.toList());
		assertEquals(3, keys.size()); // stock, unstrung crossbow, crossbow
		double[] xp = {500, 1500, 2000};
		for (int i = 0; i < 3; i++)
		{
			use("Fletching", "F_YEW_LOGS", keys.get(i));
			assertEquals(xp[i], calc("Fletching").total, 0.1);
			assertEquals(i + 1, calc("Fletching").rows.get(0).steps.size());
		}
	}

	@Test
	public void everyOptionDoesWhatItSays()
	{
		settings.spells.addAll(Calculator.SPELLS);
		for (String skill : Calculator.skills())
		{
			for (BankedXpData.Item i : Calculator.items(skill))
			{
				if (i.activities.isEmpty())
				{
					continue;
				}
				List<Calculator.Option> options = Calculator.options(skill, i);
				assertEquals(options.size(), options.stream().map(o -> o.key).distinct().count());
				assertTrue(i.name, options.stream().anyMatch(o -> o.key.equals(calc(skill).optionInUse(i))));
				bank.put(i.itemId, 1000);
				for (Calculator.Option o : options)
				{
					use(skill, i.name, o.key);
					Calculator c = calc(skill);
					assertEquals(i.name + " " + o.key, o.key, c.optionInUse(i));
					Calculator.Row row = c.rows.stream().filter(r -> r.first().item == i).findFirst().orElse(null);
					if (row != null && !Calculator.items(skill).stream().anyMatch(x -> x != i && x.itemId == i.itemId))
					{
						double xp = c.xpWith(row.first(), o, id -> bank.getOrDefault(id, 0));
						double all = c.rows.stream().mapToDouble(r -> r.xp).sum(); // (shards and paste have their own row)
						assertTrue(i.name + " " + o.key + " " + xp + " " + all, o.key.endsWith(">") || o.path.get(o.path.size() - 1).xp == 0
							? all >= xp - 0.1 : Math.abs(xp - all) < 0.1);
					}
				}
				settings.method.clear();
				bank.clear();
			}
		}
	}

	@Test
	public void birdHousesTakeSeeds()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Hunter";
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(1515, "Yew logs", 100), bankItem(1513, "Magic logs", 50),
			bankItem(5305, "Barley seed", 900), bankItem(5318, "Potato seed", 200), bankItem(5295, "Ranarr seed", 5000));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		List<Long> need = r.ghosts.stream().filter(g -> g.need > 0).map(g -> g.need).sorted().collect(Collectors.toList());
		assertEquals(Arrays.asList(500L, 1000L), need);
		SectionBuilder.Ghost seeds = r.ghosts.stream().filter(g -> g.need > 0).findFirst().get();
		assertEquals(5305, seeds.itemId); // the seed you have most of
		assertTrue(seeds.tip, seeds.tip.contains(": 900") && seeds.tip.contains("Not counted"));
		// 1,500 needed, 1,100 there: only the row that runs out says so
		assertEquals(1, r.calculator.texts.stream().filter(t -> "short 400".equals(t.right)).count());

		o.bankedXpSkill = "Hunter";
		r = SectionBuilder.build(Category.BANKED_XP, items, o);
		assertEquals(Arrays.asList("1,000 seeds", "500 seeds"), r.labels.stream().map(l -> l.cost).sorted().collect(Collectors.toList()));
		assertEquals(1, r.labels.stream().filter(l -> l.costShort).count());
		assertEquals(2, r.ghosts.stream().filter(g -> g.tip != null).count());

		// The Hunter tab: your seeds under your bird houses
		r = SectionBuilder.build(Category.HUNTER, Arrays.asList(bankItem(22198, "Yew bird house", 100),
			bankItem(5305, "Barley seed", 900), bankItem(5295, "Ranarr seed", 5000)), new SectionBuilder.Options());
		assertTrue(r.itemIds.contains(5305) && !r.itemIds.contains(5295));
		SectionBuilder.RowLabel label = r.labels.stream().filter(l -> l.text.equals("Bird house seeds")).findFirst().get();
		assertEquals("need 1,000", label.note);
		assertEquals("short 100", label.warn);
		r = SectionBuilder.build(Category.HUNTER, Arrays.asList(bankItem(22198, "Yew bird house", 100)), new SectionBuilder.Options());
		assertEquals(1, r.ghosts.stream().filter(g -> g.need == 1000).count());
	}

	private static SectionBuilder.BankItem bankItem(int id, String name, int quantity)
	{
		return new SectionBuilder.BankItem(id, name, null, new java.util.HashSet<>(), 0, quantity, true, 0, 0);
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

		// more decorations than needed: one log each, the rest is strung
		bank.put(1513, 10);
		c = calc("Fletching");
		assertEquals(10, c.rows.get(0).first().totems.made);
		assertEquals(10 * 3103.6 + 60 * 91.5, c.total, 0.1);

		// strung bows count too
		bank.put(70, 0);
		bank.put(859, 40);
		assertEquals(10, calc("Fletching").rows.get(0).first().totems.made);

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
		assertEquals(2, c.rows.size()); // the herb, and under it its unfinished potions
		assertEquals(2, c.rows.get(0).steps.size());
		assertEquals("GUAM_POTION_UNF", c.rows.get(1).first().item.name);
		assertEquals(15, c.rows.get(1).first().amount);
		assertEquals(10 * 2.5, c.rows.get(0).xp, 0.1);
		assertEquals(10 * 2.5 + 15 * c.rows.get(1).first().method.xp, c.total, 0.1);
	}

	/** Like paste: what's banked and what the herbs make together, right under the herb. */
	@Test
	public void unfinishedPotionsHaveARow()
	{
		bank.put(209, 4); // irit: grimy, clean, unfinished
		bank.put(259, 55);
		bank.put(101, 36);
		bank.put(217, 5); // grimy dwarf weed
		levels.put("Herblore", 80);
		settings.method.put("IRIT_POTION_UNF", "SUPER_ATTACK"); // chosen before they had a row
		assertEquals(Arrays.asList("GRIMY_IRIT_LEAF", "GRIMY_DWARF_WEED", "IRIT_POTION_UNF 95", "DWARF_WEED_POTION_UNF 5"), herbRows());
		Calculator c = calc("Herblore");
		assertEquals("SUPER_ATTACK", c.rows.get(2).first().method.key);
		assertEquals(95 * c.rows.get(2).first().method.xp, c.rows.get(2).xp, 0.1);
		assertEquals(c.total, c.rows.stream().mapToDouble(r -> r.xp).sum(), 0.1); // each xp once
		// a crossed out herb adds nothing; without any, there's no row
		settings.crossed.add("GRIMY_IRIT_LEAF+IRIT_LEAF");
		assertEquals("IRIT_POTION_UNF 36", herbRows().get(2));
		settings.crossed.clear();
		bank.put(101, 0);
		use("Herblore", "IRIT_LEAF", "REFINE_IRIT_LEAF");
		assertEquals(Arrays.asList("AGA_PASTE", "GRIMY_IRIT_LEAF", "GRIMY_DWARF_WEED", "DWARF_WEED_POTION_UNF 5"), herbRows());
		// only banked ones, herb for paste or no herb at all: still a row, and then they can be paste too
		bank.put(101, 36);
		assertEquals("IRIT_POTION_UNF 36", herbRows().get(3));
		bank.put(209, 0);
		bank.put(259, 0);
		assertEquals(Arrays.asList("GRIMY_DWARF_WEED", "IRIT_POTION_UNF 36", "DWARF_WEED_POTION_UNF 5"), herbRows());
		use("Herblore", "IRIT_POTION_UNF", "REFINE_IRIT_POTION_UNF");
		assertEquals("AGA_PASTE", herbRows().get(0));
	}

	@Test
	public void herbsThenUnfinishedPotions()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		o.calc.method.put("RANARR_WEED", "REFINE_RANARR_WEED");
		// clean marrentill before grimy irit, in both groups; ranarr only as banked potions and as paste
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(209, "Grimy irit leaf", 40), bankItem(251, "Marrentill", 25), bankItem(257, "Ranarr weed", 5),
			bankItem(99, "Ranarr potion (unf)", 7), bankItem(217, "Grimy dwarf weed", 3), bankItem(12640, "Amylase crystal", 100));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		List<String> seen = new ArrayList<>();
		for (int row = 0; row < r.layout.length / 8; row++)
		{
			int at = row;
			r.headers.stream().filter(h -> h.row == at).forEach(h -> seen.add("[" + h.title + "]"));
			r.calculator.texts.stream().filter(t -> t.row == at && t.action != null && t.action.startsWith("hide|"))
				.forEach(t -> seen.add(t.action.substring(5).split("\\+")[0]));
		}
		assertEquals(Arrays.asList("[Mastering Mixology]", "LYE_PASTE", "[Herbs]", "MARRENTILL", "RANARR_WEED", "GRIMY_IRIT_LEAF", "GRIMY_DWARF_WEED",
			"[Unfinished potions]", "MARRENTILL_POTION_UNF", "RANARR_POTION_UNF", "IRIT_POTION_UNF", "DWARF_WEED_POTION_UNF", "[Other]", "AMYLASE_CRYSTAL", "[Supplies]"),
			seen.subList(seen.indexOf("[Mastering Mixology]"), seen.size()));
	}

	/** Item places of the row with this material, from its first line: "1:259" for a clean irit in the second place. */
	private List<String> rowItems(SectionBuilder.Result r, String material)
	{
		int row = r.calculator.texts.stream().filter(t -> t.action != null && t.action.startsWith("hide|" + material)).findFirst().get().row;
		return places(r).stream().map(p -> p.split(" ")).filter(p -> Integer.parseInt(p[0]) / 8 == row)
			.map(p -> Integer.parseInt(p[0]) % 8 + ":" + p[1]).sorted().collect(Collectors.toList());
	}

	@Test
	public void rawSecondariesHaveAPlaceAndCount()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		Map<Integer, String> names = Map.of(235, "Unicorn horn dust", 221, "Eye of newt", 23964, "Crystal dust");
		o.itemName = id -> names.getOrDefault(id, "item " + id);
		o.calc.method.put("IRIT_POTION_UNF", "SUPERANTIPOISON");
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(209, "Grimy irit leaf", 4), bankItem(259, "Irit leaf", 5), bankItem(251, "Marrentill", 6),
			bankItem(91, "Guam potion (unf)", 3), bankItem(93, "Marrentill potion (unf)", 24), bankItem(101, "Irit potion (unf)", 11),
			bankItem(227, "Vial of water", 100), bankItem(221, "Eye of newt", 50), bankItem(235, "Unicorn horn dust", 20), bankItem(237, "Unicorn horn", 25));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		// two items on every row: grimy and clean (faded if you have none), or the potion and what goes in it
		assertEquals(Arrays.asList("0:209", "1:259"), rowItems(r, "GRIMY_IRIT_LEAF"));
		assertEquals(Arrays.asList("0:201", "1:251"), rowItems(r, "MARRENTILL"));
		assertEquals(Arrays.asList("0:91", "2:221"), rowItems(r, "GUAM_POTION_UNF"));
		assertEquals(Arrays.asList("0:101", "1:237", "2:235"), rowItems(r, "IRIT_POTION_UNF"));
		// 30 marrentill and 20 irit take 50 dust: 20 are ground, 25 can be, 5 short
		int marrentill = r.calculator.rowOf("MARRENTILL_POTION_UNF");
		int irit = r.calculator.rowOf("IRIT_POTION_UNF");
		assertEquals(30, (long) r.calculator.needs.get(marrentill * 8 + 2));
		assertEquals(-20, (long) r.calculator.needs.get(irit * 8 + 2)); // red: short
		assertTrue(r.calculator.texts.stream().anyMatch(t -> t.row == irit && t.tip != null && t.tip.contains("Short of 5 x")));
		// vials together at the end
		int supplies = r.headers.stream().filter(h -> "Supplies".equals(h.title)).findFirst().get().row + 1;
		assertEquals(Arrays.asList(supplies * 8 + " 227"),
			places(r).stream().filter(p -> Integer.parseInt(p.split(" ")[0]) >= supplies * 8).collect(Collectors.toList()));
		assertEquals(15, (long) r.calculator.needs.get(supplies * 8));
		// no dust at all: its place stays
		r = SectionBuilder.build(Category.CALCULATOR, items.stream().filter(i -> i.id != 235).collect(Collectors.toList()), o);
		assertEquals(Arrays.asList("0:101", "1:237", "2:235"), rowItems(r, "IRIT_POTION_UNF"));
	}

	/** Every herb and unfinished potion: a picture of each thing it can become, and a click on one picks just that. */
	@Test
	public void picksShowWhatHerbsBecome()
	{
		int most = 0;
		for (BankedXpData.Item i : Calculator.items("Herblore"))
		{
			if (i.activities.isEmpty() || i.name.endsWith("_PASTE"))
			{
				continue;
			}
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = "Herblore";
			o.levels.put("Herblore", 99);
			if (i.name.startsWith("GRIMY_"))
			{
				o.calc.method.put(i.name, i.activities.get(0).name + "."); // only cleaned, chosen from a list before
				assertTrue(view(o, Arrays.asList(bankItem(i.itemId, "Herb", 45))).picks.stream().noneMatch(p -> p.on));
			}
			List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(i.itemId, "Herb", 45), bankItem(227, "Vial of water", 100));
			List<CalculatorView.Pick> all = picks(o, items, i.name);
			most = Math.max(most, all.size());
			assertEquals(i.name, all.size(), all.stream().map(p -> p.itemId).distinct().count());
			assertTrue(i.name, all.size() == 1 || all.stream().noneMatch(p -> p.action == null));
			for (int n = 0; n < all.size(); n++)
			{
				CalculatorView.Pick p = all.get(n);
				assertTrue(i.name, n == 0 || p.row > all.get(n - 1).row || p.x == all.get(n - 1).x + 31);
				assertTrue(i.name, n < 6 ? p.row == p.of : p.row == p.of + 1);
				assertEquals(i.name, p.row == p.of && n == 0, p.x == 106); // under the potions, not under the paste
				boolean paste = Calculator.items("Herblore").stream().anyMatch(x -> x.itemId == p.itemId && x.name.endsWith("_PASTE"));
				assertTrue(i.name, !paste || n == 0); // always in the same place
				if (p.action == null)
				{
					assertTrue(i.name, p.on);
					continue;
				}
				click(o, p.action);
				CalculatorView v = view(o, items);
				List<CalculatorView.Pick> now = picks(o, items, i.name);
				assertEquals(i.name, Arrays.asList(p.itemId), now.stream().filter(x -> x.on).map(x -> x.itemId).collect(Collectors.toList()));
				assertTrue(i.name, now.get(n).makes >= 45);
				assertEquals(i.name, all.stream().map(x -> x.itemId + " " + x.x).collect(Collectors.toList()), now.stream().map(x -> x.itemId + " " + x.x).collect(Collectors.toList()));
				// the unfinished potion it goes through shows the same one picked
				v.picks.stream().filter(x -> x.on && !paste).forEach(x -> assertEquals(i.name, p.itemId, x.itemId));
				int row = v.rowOf(i.name);
				int end = now.stream().mapToInt(x -> x.x + x.width).max().getAsInt();
				assertTrue(i.name, v.texts.stream().filter(t -> t.row == row || t.row == now.get(now.size() - 1).row).allMatch(t -> t.x >= end));
				assertTrue(i.name, places(items, o).stream().map(x -> Integer.parseInt(x.split(" ")[0])).filter(x -> x / 8 == row || x / 8 == now.get(now.size() - 1).row).allMatch(x -> x / 8 == row && x % 8 < 2));
			}
		}
		assertEquals(6, most); // harralander
	}

	@Test
	public void potionNamesFitBesideThePictures()
	{
		for (String name : Arrays.asList("Superantipoison(3)", "Prayer regeneration potion(3)", "Super fishing potion(3)", "Menaphite remedy(3)",
			"Super combat potion(4)", "Haemostatic poultice", "Anti-venom+(4)", "Saradomin brew(3)", "Mastering Mixology", "Super strength(3)",
			"Battlemage potion(3)", "Ancient brew(3)", "Compost potion(3)", "Weapon poison", "Sanfew serum(3)"))
		{
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = "Herblore";
			o.levels.put("Herblore", 99);
			o.itemName = id -> id == 175 ? name : "item " + id;
			CalculatorView v = view(o, Arrays.asList(bankItem(251, "Marrentill", 9000)));
			v.texts.forEach(t -> assertFalse(name + ": " + t.text, CalculatorView.tooLong(t)));
		}
	}

	@Test
	public void leftOutRowsAddNothingToSharedOnes()
	{
		String[][] cases = {{"Prayer", "BLESSED_BONE_SHARDS"}, {"Herblore", "MOX_PASTE"}, {"Herblore", "AGA_PASTE"}, {"Herblore", "LYE_PASTE"}};
		for (String[] c : cases)
		{
			int fed = 0;
			for (BankedXpData.Item i : Calculator.items(c[0]))
			{
				for (Calculator.Method m : Calculator.methods(c[0], i))
				{
					BankedXpData.Item made = Calculator.byId(c[0], m.outputId);
					if (made == null || !made.name.equals(c[1]) || i.name.endsWith("_UNF"))
					{
						continue;
					}
					SectionBuilder.Options o = new SectionBuilder.Options();
					o.calcSkill = c[0];
					o.levels.put(c[0], 99);
					o.calc.method.put(i.name, m.key);
					List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(i.itemId, "Material", 1000), bankItem(made.itemId, "Shared", 7));
					CalculatorView before = view(o, items);
					assertTrue(i.name, before.needs.get(before.rowOf(c[1]) * 8) > 1000);
					String eye = before.texts.stream().filter(t -> t.action != null && t.action.startsWith("cross|" + i.name)).findFirst().get().action;
					o.calc.crossed.add(eye.substring(6));
					CalculatorView after = view(o, items);
					assertNull(i.name, after.needs.get(after.rowOf(c[1]) * 8)); // only the 7 in the bank
					assertTrue(i.name, after.tips.get(after.rowOf(c[1]) * 8).split("</br>").length == 1); // nothing "from" it
					fed++;
				}
			}
			assertTrue(c[1], fed > 2);
		}
	}

	@Test
	public void rawSecondariesHaveTheirOwnPlace()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		o.itemName = id -> id == 235 ? "Unicorn horn dust" : "item " + id;
		o.calc.method.put("MARRENTILL_POTION_UNF", "ANTIPOISON");
		o.calc.method.put("KWUARM_POTION_UNF", "SUPER_STRENGTH");
		List<SectionBuilder.BankItem> items = new ArrayList<>(Arrays.asList(bankItem(93, "Marrentill potion (unf)", 50), bankItem(105, "Kwuarm potion (unf)", 5),
			bankItem(225, "Limpwurt root", 9), bankItem(235, "Unicorn horn dust", 20)));
		CalculatorView without = view(o, items);
		int row = without.rowOf("MARRENTILL_POTION_UNF") * 8;
		assertEquals(Long.valueOf(-50), without.needs.get(row + 1));
		items.add(bankItem(237, "Unicorn horn", 100));
		CalculatorView v = view(o, items);
		row = v.rowOf("MARRENTILL_POTION_UNF") * 8;
		assertEquals(Long.valueOf(30), v.needs.get(row + 1)); // to grind
		assertEquals(Long.valueOf(50), v.needs.get(row + 2));
		int other = v.rowOf("KWUARM_POTION_UNF") * 8;
		assertNull(v.needs.get(other + 1));
		assertEquals(Long.valueOf(5), v.needs.get(other + 2)); // in line with the other one
		assertEquals(1, v.picks.stream().filter(p -> p.first).map(p -> p.x).distinct().count());
	}

	@Test
	public void herbsForTheSamePasteAreTogether()
	{
		for (BankedXpData.Item i : Calculator.items("Herblore"))
		{
			if (i.name.startsWith("GRIMY_") || i.name.endsWith("_UNF"))
			{
				bank.put(i.itemId, 5);
			}
		}
		for (int group = 1; group <= 2; group++)
		{
			int g = group;
			List<Calculator.Row> rows = calc("Herblore").rows.stream().filter(r -> Calculator.potionGroup(r.first().item) == g).collect(Collectors.toList());
			List<Integer> order = rows.stream().map(r -> Calculator.pasteOrder(r.first().item)).collect(Collectors.toList());
			assertEquals(order.stream().sorted().collect(Collectors.toList()), order);
			assertTrue(order.containsAll(Arrays.asList(0, 1, 2)));
		}
		List<String> herbs = herbRows();
		assertTrue(herbs.indexOf("GRIMY_SNAPDRAGON") < herbs.indexOf("GRIMY_IRIT_LEAF"));
		assertTrue(herbs.indexOf("GRIMY_IRIT_LEAF") < herbs.indexOf("GRIMY_CADANTINE"));
		// a tar picked before those were left out: the herb goes on with something else
		settings.method.put("HARRALANDER", "HARRALANDER_TAR");
		assertTrue(calc("Herblore").rows.stream().flatMap(r -> r.steps.stream()).noneMatch(s -> s.method.key.endsWith("_TAR")));
	}

	@Test
	public void minimizedPastesStillCount()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 70);
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(30005, "Mox paste", 3000), bankItem(30009, "Lye paste", 2000), bankItem(93, "Marrentill potion (unf)", 5));
		CalculatorView all = view(o, items);
		assertNotNull(all.rowOf("MOX_PASTE"));
		String total = all.texts.stream().filter(t -> t.right != null && t.right.startsWith("Total xp")).findFirst().get().right;
		assertTrue(all.texts.stream().anyMatch(t -> "mixology".equals(t.action) && t.text.equals("Minimize")));
		o.calc.mixologySmall = true;
		CalculatorView v = view(o, items);
		assertNull(v.rowOf("MOX_PASTE"));
		assertNull(v.rowOf("LYE_PASTE"));
		assertNotNull(v.rowOf("MARRENTILL_POTION_UNF"));
		assertTrue(v.texts.stream().anyMatch(t -> total.equals(t.right)));
		assertTrue(v.texts.stream().anyMatch(t -> "mixology".equals(t.action) && t.text.equals("Show")));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		assertEquals(1, r.headers.stream().filter(h -> "Mastering Mixology".equals(h.title)).count());
	}

	@Test
	public void hoverTextsAreShort()
	{
		SectionBuilder.Options h = new SectionBuilder.Options();
		h.calcSkill = "Herblore";
		h.levels.put("Herblore", 70);
		h.itemName = id -> id == 22464 ? "Bastion potion(3)" : "item " + id;
		assertTrue(picks(h, Arrays.asList(bankItem(265, "Cadantine", 9)), "CADANTINE").stream().anyMatch(p -> p.tip.equals("Bastion potion (lvl 80)")));
		for (String skill : Calculator.skills())
		{
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = skill;
			List<SectionBuilder.BankItem> items = Calculator.items(skill).stream().map(i -> bankItem(i.itemId, "Item " + i.itemId, 20)).collect(Collectors.toList());
			for (int level : new int[]{1, 50, 99})
			{
				o.levels.put(skill, level);
				CalculatorView v = view(o, items);
				List<String> all = new ArrayList<>(v.tips.values());
				v.texts.stream().map(t -> t.tip).filter(java.util.Objects::nonNull).forEach(all::add);
				v.picks.forEach(p -> all.add(p.tip));
				for (String tip : all)
				{
					assertFalse(skill + ": " + tip, tip.isEmpty() || tip.startsWith("</br>") || tip.contains("lick") || tip.contains("xp each") || tip.contains("In your bank"));
				}
			}
		}
	}

	@Test
	public void barsCanBeMoved()
	{
		assertEquals(Arrays.asList("C", "A", "B"), CalculatorView.arrange(Arrays.asList("A", "B", "C"), Arrays.asList("C", "A")));
		assertEquals(Arrays.asList("A", "C", "B"), CalculatorView.arrange(Arrays.asList("A", "B", "C"), Arrays.asList("C", "B")));
		assertEquals(Arrays.asList("B", "X", "A"), CalculatorView.move(Arrays.asList("A", "B"), Arrays.asList("A", "X", "B"), 0, 1)); // X doesn't show now
		assertEquals(Arrays.asList("A", "B"), CalculatorView.move(Arrays.asList("A", "B"), new ArrayList<>(), 0, -1));

		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		o.calc.hidden.add("CLEAN_GUAM");
		o.calc.crossed.add("IRIT_LEAF");
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(30005, "Mox paste", 300), bankItem(259, "Irit leaf", 5), bankItem(255, "Harralander", 9),
			bankItem(93, "Marrentill potion (unf)", 5), bankItem(235, "Unicorn horn dust", 3), bankItem(227, "Vial of water", 100));
		SectionBuilder.Result usual = SectionBuilder.build(Category.CALCULATOR, items, o);
		List<String> titles = usual.headers.stream().map(h -> h.title).collect(Collectors.toList());
		assertEquals(Arrays.asList("Herblore", "Mastering Mixology", "Herbs", "Unfinished potions", "Supplies", "1 hidden row"),
			titles.stream().filter(x -> !x.equals("Gear")).collect(Collectors.toList()));
		o.barOrder = Arrays.asList("Unfinished potions", "Herbs", "Mastering Mixology", "Supplies");
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		assertEquals(Arrays.asList("Herblore", "Unfinished potions", "Herbs", "Mastering Mixology", "Supplies", "1 hidden row"),
			r.headers.stream().map(h -> h.title).filter(x -> !x.equals("Gear")).collect(Collectors.toList()));
		// everything is still at its own row
		for (String item : new String[]{"MOX_PASTE", "IRIT_LEAF", "HARRALANDER", "MARRENTILL_POTION_UNF"})
		{
			int from = usual.calculator.rowOf(item);
			int to = r.calculator.rowOf(item);
			assertEquals(item, around(usual, from), around(r, to));
		}
		assertTrue(r.calculator.rowOf("MARRENTILL_POTION_UNF") < r.calculator.rowOf("IRIT_LEAF"));
		assertTrue(r.calculator.rowOf("IRIT_LEAF") < r.calculator.rowOf("MOX_PASTE"));
		assertEquals(titles.size() - 2, r.calculator.movable.size()); // not the first or the hidden rows
	}

	/** All there is on a row, whatever its number. */
	private String around(SectionBuilder.Result r, int row)
	{
		CalculatorView v = r.calculator;
		StringBuilder out = new StringBuilder();
		v.texts.stream().filter(t -> t.row == row).forEach(t -> out.append(t.text).append(t.x).append(t.action).append(' '));
		v.picks.stream().filter(p -> p.row == row && p.of == row).forEach(p -> out.append(p.itemId).append(p.on).append(' '));
		for (int c = 0; c < 8; c++)
		{
			int at = row * 8 + c;
			out.append(r.layout[at]).append(v.needs.get(at)).append(v.tips.get(at)).append(v.dimmed.contains(at)).append(v.made.contains(at)).append(v.solidItem(at)).append(' ');
		}
		return out.toString() + v.crossed.contains(row);
	}

	@Test
	public void movedFoundryIsEditedInItsOwnPlace()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Smithing";
		o.levels.put("Smithing", 99);
		o.calc.editing = true;
		o.calc.foundry.change("foundry|on|-|MITHRIL|ADAMANT".split("\\|"));
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(2359, "Mithril bar", 100), bankItem(2361, "Adamantite bar", 100), bankItem(440, "Iron ore", 50));
		SectionBuilder.Result usual = SectionBuilder.build(Category.CALCULATOR, items, o);
		int length = usual.calculator.editTo - usual.calculator.editFrom;
		o.barOrder = Arrays.asList("Your materials", "Giants' Foundry");
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		int bar = r.headers.stream().filter(h -> h.title.equals("Giants' Foundry")).findFirst().get().row;
		assertTrue(bar > usual.headers.stream().filter(h -> h.title.equals("Giants' Foundry")).findFirst().get().row);
		assertEquals(bar, r.calculator.editFrom);
		assertEquals(length, r.calculator.editTo - r.calculator.editFrom);
		assertTrue(length > 0);
		assertTrue(r.calculator.toggles.keySet().stream().allMatch(at -> at / 8 > bar && at / 8 < r.calculator.editTo));
	}

	@Test
	public void questPotionsStayOut()
	{
		Map<Integer, String> made = new HashMap<>();
		for (WikiLists.Recipe r : WikiLists.recipes().get("Herblore"))
		{
			if (WikiLists.contains("quest_items", r.output) && !r.output.startsWith("Unfinished"))
			{
				made.put(r.output.hashCode(), r.output.replaceAll("\\s?\\(.*", ""));
			}
		}
		assertTrue(made.containsValue("Serum 207"));
		for (BankedXpData.Item i : Calculator.items("Herblore"))
		{
			Calculator.methods("Herblore", i).forEach(m -> assertFalse(m.name, made.containsValue(m.name)));
		}
		// picked before it was left out: the row goes on with another potion
		bank.put(95, 10);
		settings.method.put("TARROMIN_POTION_UNF", "SERUM_207");
		assertEquals("STRENGTH_POTION", calc("Herblore").rows.get(0).first().method.key);
	}

	@Test
	public void picksCountEveryDose()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 50);
		o.itemName = id -> id == 145 ? "Super attack(3)" : id == 30007 ? "Aga paste" : "item " + id;
		// 14 doses in potion storage: listed as 14, 7, 4 and 3 of the four sizes, but there are only 14
		Map<Integer, Integer> stored = Storage.potionItems(14, 3, new int[]{149, 147, 145, 2436});
		assertEquals(4, stored.size());
		o.calc.method.put("IRIT_POTION_UNF", "SUPER_ATTACK");
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(259, "Irit leaf", 5), bankItem(2436, "Super attack(4)", 12 + 3), bankItem(145, "Super attack(3)", 4 + 4),
			bankItem(12695, "Super combat potion(4)", 9), bankItem(147, "Super attack(2)", 7), bankItem(149, "Super attack(1)", 14), bankItem(30007, "Aga paste", 8));
		items.stream().filter(it -> stored.containsKey(it.id)).forEach(it ->
		{
			it.inPouch = stored.get(it.id);
			it.storage = Storage.POTION_STORAGE;
		});
		CalculatorView.Pick p = picks(o, items, "IRIT_LEAF").stream().filter(x -> x.itemId == 145).findFirst().get();
		assertEquals(12 * 4 + 4 * 3 + 14, p.have); // doses
		assertEquals("Super attack</br>14 doses in potion storage", p.tip);
		assertTrue(p.on);
		assertEquals(5 * 3, p.makes); // from 5 herbs
		CalculatorView.Pick paste = picks(o, items, "IRIT_LEAF").get(0);
		assertEquals(8, paste.have); // no doses
		assertTrue(picks(o, items, "IRIT_LEAF").stream().filter(x -> x.itemId == 5952).allMatch(x -> x.tooHard));
		// a click on a picture picks it, one on the herb withdraws it
		CalculatorView v = view(o, items);
		Map<Rectangle, String> buttons = new LinkedHashMap<>();
		v.drawPicks(new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB).createGraphics(), 0, 0, 36, new Rectangle(0, 0, 400, 2000), null, buttons, t -> { }, id -> null);
		assertEquals(p.action, at(buttons, p.x + 5, p.row * 36 + 10));
		assertNull(at(buttons, 48 + 10, p.row * 36 + 10));
	}

	@Test
	public void oneButtonForCleaning()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(209, "Grimy irit leaf", 54), bankItem(207, "Grimy ranarr weed", 27));
		List<String> seen = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			CalculatorView.Text t = view(o, items).texts.stream().filter(x -> x.action != null && x.action.startsWith("clean|")).findFirst().get();
			seen.add(t.text);
			Calculator.clean(t.action.substring(6), o.calc.method);
			assertEquals(2, view(o, items).picks.stream().filter(p -> p.on && p.row < view(o, items).rowOf("RANARR_POTION_UNF")).count());
		}
		assertEquals(Arrays.asList("Clean by hand", "Degrime spell", "Zahur cleans", "Clean by hand"), seen);
	}

	private List<CalculatorView.Pick> picks(SectionBuilder.Options o, List<SectionBuilder.BankItem> items, String item)
	{
		CalculatorView v = view(o, items);
		return v.picks.stream().filter(p -> p.of == v.rowOf(item)).collect(Collectors.toList());
	}

	private static void click(SectionBuilder.Options o, String action)
	{
		String[] p = action.split("\\|");
		for (int i = 1; i + 1 < p.length; i += 2)
		{
			Calculator.use("Herblore", p[i], p[i + 1], o.calc.method);
		}
	}

	@Test
	public void potionsOfHerbsLeftOutFade()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(209, "Grimy irit leaf", 4));
		int row = view(o, items).texts.stream().filter(t -> "hide|IRIT_POTION_UNF".equals(t.action)).findFirst().get().row;
		assertEquals(1, view(o, items).solid(row), 0.001);
		o.calc.crossed.add("GRIMY_IRIT_LEAF");
		CalculatorView v = view(o, items);
		assertTrue(v.solid(row) < 1);
		assertTrue(v.texts.stream().anyMatch(t -> t.row == row && "left out".equals(t.text)));
		assertTrue(v.crossed.stream().noneMatch(c -> c == row));
	}

	private List<String> herbRows()
	{
		return calc("Herblore").rows.stream().map(r -> r.first().item.name + (r.first().item.name.endsWith("_UNF") ? " " + r.first().amount : "")).collect(Collectors.toList());
	}

	@Test
	public void bonesEachHaveTheirMethod()
	{
		bank.put(536, 100); // dragon bones
		bank.put(532, 10); // big bones
		assertEquals(100 * 72 + 10 * 15, calc("Prayer").total, 0.1);
		use("Prayer", "DRAGON_BONES", "@GILDED");
		assertEquals(100 * 72 * 3.5 + 10 * 15, calc("Prayer").total, 0.1); // the big bones are still buried
		use("Prayer", "BIG_BONES", "@WILDY");
		assertEquals(100 * 72 * 3.5 + 10 * 15 * 7, calc("Prayer").total, 0.1);
		use("Prayer", "BIG_BONES", "BIG_BONES"); // bury again
		assertEquals(java.util.Collections.singletonMap("DRAGON_BONES", "@GILDED"), settings.method);
		assertTrue(Calculator.methods("Prayer", item("Prayer", "INFERNAL_ASHES")).stream().anyMatch(m -> m.key.equals("@DEMONIC")));
	}

	/** The plugin builds the tab again when the bank changes: what you took out keeps its row, so no other moves under the mouse. */
	@Test
	public void takingTheLastOneOutMovesNothing()
	{
		for (String skill : Calculator.skills())
		{
			List<BankedXpData.Item> some = Calculator.items(skill).stream().filter(i -> !i.activities.isEmpty()).collect(Collectors.toList());
			for (int start = 0; start < some.size(); start += 7) // a few at a time
			{
				List<SectionBuilder.BankItem> items = new ArrayList<>();
				some.subList(start, Math.min(some.size(), start + 7)).stream().filter(i -> items.stream().noneMatch(b -> b.id == i.itemId))
					.forEach(i -> items.add(bankItem(i.itemId, i.name, 100)));
				SectionBuilder.Options o = new SectionBuilder.Options();
				o.calcSkill = skill;
				o.calc.spells.addAll(Calculator.SPELLS);
				o.calc.spells.remove(Calculator.ALCHEMY);
				CalculatorView before = view(o, items);
				o.calc.had.addAll(before.materials);
				for (SectionBuilder.BankItem taken : items)
				{
					List<SectionBuilder.BankItem> rest = new ArrayList<>(items);
					rest.remove(taken);
					CalculatorView after = view(o, rest);
					assertTrue(skill + " without " + taken.name + ": " + before.materials + " now " + after.materials, after.materials.containsAll(before.materials));
					for (int id : before.materials)
					{
						String name = Calculator.byId(skill, id).name;
						assertEquals(skill + " without " + taken.name + ": " + name, before.materialRow(name), after.materialRow(name));
					}
				}
				// and what you add shows up
				List<SectionBuilder.BankItem> more = new ArrayList<>(items.subList(1, items.size()));
				o.calc.had.clear();
				o.calc.had.addAll(view(o, more).materials);
				assertTrue(skill, view(o, items).materials.containsAll(before.materials));
			}
		}
	}

	@Test
	public void aPickChangesNoOtherRow()
	{
		java.util.TreeSet<String> changed = new java.util.TreeSet<>();
		for (String skill : Calculator.skills())
		{
			Map<Integer, Integer> have = new HashMap<>();
			Calculator.items(skill).forEach(i -> have.put(i.itemId, 100));
			Calculator.Settings all = new Calculator.Settings();
			all.spells.addAll(Calculator.SPELLS);
			Calculator before = new Calculator(skill, id -> have.getOrDefault(id, 0), new HashMap<>(), all);
			for (Calculator.Row row : before.rows)
			{
				java.util.Set<String> own = row.steps.stream().map(s -> s.item.name).collect(Collectors.toSet());
				for (Calculator.Step s : row.steps)
				{
					for (Calculator.Option o : Calculator.options(skill, s.item))
					{
						if (skill.equals("Herblore") && s.item.name.endsWith("_UNF") && o.key.startsWith("REFINE_"))
						{
							continue; // paste is made from the herb itself, so the herb goes along with its unfinished potion
						}
						Map<String, String> methods = new HashMap<>();
						Calculator.use(skill, s.item.name, o.key, methods);
						Calculator after = new Calculator(skill, id -> have.getOrDefault(id, 0), new HashMap<>(), all.with(methods));
						Map<String, String> now = new HashMap<>();
						after.rows.forEach(r -> r.steps.forEach(t -> now.put(t.item.name, t.method.key)));
						before.rows.stream().filter(r -> r != row).flatMap(r -> r.steps.stream())
							.filter(t -> !own.contains(t.item.name) && now.containsKey(t.item.name) && !now.get(t.item.name).equals(t.method.key))
							.forEach(t -> changed.add(skill + ": " + s.item.name + " " + o.key + " changes " + t.item.name));
					}
				}
			}
		}
		assertEquals(new java.util.TreeSet<String>(), changed);
	}

	@Test
	public void rowWithNoneLeft()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		CalculatorView v = view(o, Arrays.asList(bankItem(1513, "Magic logs", 5), bankItem(1515, "Yew logs", 5)));
		int row = v.materialRow("F_YEW_LOGS");
		o.calc.had.addAll(v.materials);
		v = view(o, Arrays.asList(bankItem(1513, "Magic logs", 5)));
		assertEquals(row, (int) v.materialRow("F_YEW_LOGS"));
		assertEquals("F_YEW_LOGS", v.materialFrom(row));
		assertTrue(v.texts.stream().anyMatch(t -> t.row == row && t.text.equals("none left")));
	}

	@Test
	public void goalSaysWhatItCounts()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		o.levels.put("Fletching", 85);
		o.calc.xp = 3_258_594;
		o.calc.goal = 90;
		o.itemName = id -> id == 1513 ? "Magic logs" : id == 1515 ? "Yew logs" : "item " + id;
		Calculator.use("Fletching", "F_MAGIC_LOGS", "@TOTEMS", o.calc.method);
		CalculatorView v = view(o, Arrays.asList(bankItem(1513, "Magic logs", 270)));
		assertTrue(v.texts.stream().map(t -> t.text).collect(Collectors.toList()).toString(),
			v.texts.stream().anyMatch(t -> t.text.matches("(need )?[\\d,]+ more logs") && t.tip.contains("more logs would reach level 90")));
		// also when you're short of something: that's in red on the item, and in the hover text
		Calculator.use("Fletching", "F_YEW_LOGS", "F_YEW_LONGBOW_U.F_YEW_LONGBOW", o.calc.method);
		v = view(o, Arrays.asList(bankItem(1515, "Yew logs", 300)));
		assertTrue(v.texts.stream().map(t -> t.text).collect(Collectors.toList()).toString(),
			v.texts.stream().anyMatch(t -> t.text.matches("(need )?[\\d,]+ more logs")));
	}

	@Test
	public void goal()
	{
		levels.put("Fletching", 85);
		settings.xp = 3_258_594;
		settings.goal = 90;
		use("Fletching", "F_YEW_LOGS", "F_YEW_LONGBOW_U.");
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
		bank.put(207, 300); // grimy and clean ranarr: one row; unfinished potions have their own
		bank.put(257, 50);
		bank.put(99, 40);
		bank.put(199, 10);
		settings.hidden.add("RANARR_POTION_UNF");
		Calculator c = calc("Herblore");
		assertEquals(3, c.rows.size());
		Calculator.Row ranarr = c.rows.stream().filter(r -> r.first().item.itemId == 207).findFirst().get();
		double rest = c.total - ranarr.xp;
		settings.hidden.add(c.hideKey(ranarr, id -> bank.getOrDefault(id, 0)));
		c = calc("Herblore");
		assertEquals(2, c.rows.size()); // no part of it comes back as its own row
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
		assertTrue(view(o, items).texts.stream().anyMatch(t -> "hide|F_MAGIC_LOGS".equals(t.action)));
	}

	@Test
	public void crossedOutRowsStayButDontCount()
	{
		bank.put(207, 300); // grimy and clean ranarr: one row
		bank.put(257, 50);
		bank.put(199, 10);
		settings.hidden.add("RANARR_POTION_UNF"); // (what it makes doesn't count then: see unfinishedPotionsHaveARow)
		Calculator c = calc("Herblore");
		assertEquals(3, c.rows.size());
		int at = c.rows.get(0).first().item.itemId == 207 ? 0 : 1;
		Calculator.Row ranarr = c.rows.get(at);
		double rest = c.total - ranarr.xp;
		String key = Calculator.crossKey(ranarr, id -> bank.getOrDefault(id, 0));
		Calculator.cross(key, settings.crossed);
		c = calc("Herblore");
		assertEquals(3, c.rows.size());
		assertTrue(c.rows.get(at).crossed); // same place, same row
		assertEquals(ranarr.xp, c.rows.get(at).xp, 0.1);
		assertEquals(rest, c.total, 0.1);
		bank.put(207, 0); // grimy ones used up: the clean ones left stay crossed out
		c = calc("Herblore");
		assertEquals(rest, c.total, 0.1);
		Calculator.cross("RANARR_WEED", settings.crossed); // click again: counted
		assertTrue(settings.crossed.isEmpty());
	}

	@Test
	public void theButtonsAreOnEveryRow()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(1513, "Magic logs", 1000), bankItem(1515, "Yew logs", 100));
		CalculatorView v = view(o, items);
		assertTrue(v.crossed.isEmpty());
		for (String action : new String[]{"cross|F_MAGIC_LOGS", "hide|F_MAGIC_LOGS", "open|F_MAGIC_LOGS", "cross|F_YEW_LOGS", "hide|F_YEW_LOGS", "goal"})
		{
			assertTrue(action, v.texts.stream().anyMatch(t -> action.equals(t.action)));
		}
		o.calc.crossed.add("F_MAGIC_LOGS");
		assertEquals(1, view(o, items).crossed.size());
	}

	@Test
	public void rowsLeftOutFade()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 99);
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(209, "Grimy irit leaf", 40), bankItem(207, "Grimy ranarr weed", 20),
			bankItem(227, "Vial of water", 100), bankItem(221, "Eye of newt", 5));
		CalculatorView all = view(o, items);
		String key = all.texts.stream().filter(t -> t.action != null && t.action.startsWith("cross|GRIMY_IRIT")).findFirst().get().action.substring(6);
		o.calc.crossed.add(key);
		CalculatorView v = view(o, items);
		assertEquals(all.texts.stream().filter(t -> t.eye > 0).count(), v.texts.stream().filter(t -> t.eye > 0).count());
		assertFalse(v.crossed.isEmpty());
		int first = v.texts.stream().filter(t -> t.eye == 2).findFirst().get().row;
		for (int row : v.crossed) // everything on all of its lines, as solid as the rest of it
		{
			for (int c = 0; c < SectionBuilder.COLUMNS; c++)
			{
				assertEquals(v.solid(first), v.solidItem(row * SectionBuilder.COLUMNS + c), 0.001);
			}
		}
		assertTrue(v.solid(first) < 1);
		assertEquals(1, v.texts.stream().filter(t -> "left out".equals(t.text) && t.row == first && t.color == CalculatorView.GREY).count());
		assertTrue(v.texts.stream().filter(t -> "left out".equals(t.text)).allMatch(t -> v.solid(t.row) < 1));
		int other = v.texts.stream().filter(t -> t.eye == 1).findFirst().get().row;
		assertEquals(1, v.solid(other), 0.001);
	}

	@Test
	public void bankItemsAreSolidAgain()
	{
		assertEquals(0, BankWindowExpansionPlugin.transparency(5, 1)); // as the bank draws an item
		assertEquals(120, BankWindowExpansionPlugin.transparency(0, 1)); // and a placeholder
		assertEquals(153, BankWindowExpansionPlugin.transparency(5, 0.4f));
	}

	@Test
	public void whatUpdate6LeftOutIsCrossedOutOrCountsAgain()
	{
		settings.crossed.add("F_YEW_LOGS+F_YEW_LONGBOW_U");
		Calculator.crossLeftOut(Arrays.asList("F_MAGIC_LOGS", "F_YEW_LOGS", "#859", "+F_WILLOW_LOGS+58"), settings.crossed);
		assertEquals(Arrays.asList("F_YEW_LOGS+F_YEW_LONGBOW_U", "F_MAGIC_LOGS"), settings.crossed);
	}


	@Test
	public void hideAllAndUnhideAll()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		List<SectionBuilder.BankItem> items = Arrays.asList(
			new SectionBuilder.BankItem(1513, "Magic logs", null, new java.util.HashSet<>(), 0, 1000, true, 0, 0),
			new SectionBuilder.BankItem(1515, "Yew logs", null, new java.util.HashSet<>(), 0, 1000, true, 0, 0));
		String hide = allButton(view(o, items));
		assertTrue(hide.startsWith("hideall|"));
		String[] rows = hide.split("\\|");
		assertEquals(3, rows.length);
		o.calc.crossed.add(rows[1]); // one crossed out already: the button takes the other
		assertEquals("hideall|" + rows[2], allButton(view(o, items)));
		o.calc.crossed.add(rows[2]);
		CalculatorView v = view(o, items);
		assertEquals(2, v.crossed.size());
		assertEquals("unhideall", allButton(v));
	}

	private static String allButton(CalculatorView v)
	{
		return v.texts.stream().filter(t -> t.action != null && t.action.contains("hideall")).findFirst().get().action;
	}

	@Test
	public void skillsInTheMenu()
	{
		List<String> skills = Calculator.skills();
		assertTrue(skills.containsAll(Arrays.asList("Runecraft", "Magic", "Smithing")));
		for (String gathering : new String[]{"Agility", "Fishing", "Mining", "Slayer", "Woodcutting"})
		{
			assertFalse(gathering, skills.contains(gathering));
			assertTrue(gathering, Calculator.items(gathering).isEmpty());
		}
	}

	@Test
	public void runesGoByLevelAndCombinationRunesAreApart()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Runecraft";
		o.levels.put("Runecraft", 66);
		o.calc.open = "R_PURE_ESSENCE";
		List<String> list = view(o, Arrays.asList(bankItem(7936, "Pure essence", 100))).texts.stream()
			.filter(t -> t.action != null && t.action.startsWith("use|") || t.text.endsWith(":")).map(t -> t.text.replace(" rune", "")).collect(Collectors.toList());
		assertEquals(Arrays.asList("Air", "Mind", "Water", "Earth", "Fire", "Body", "Cosmic", "Sunfire", "Chaos", "Astral", "Nature", "Law", "Death", "Blood", "Wrath",
			"Ourania altar", "Combinations:", "Mist", "Dust", "Mud", "Smoke", "Steam", "Lava", "Aether"), list.subList(1, list.size()));
		levels.put("Runecraft", 66); // what counts by itself is still the most xp
		bank.put(7936, 100);
		assertEquals(1000, calc("Runecraft").total, 0.01);
	}

	@Test
	public void runecraft()
	{
		levels.put("Runecraft", 66);
		bank.put(7936, 1000);
		bank.put(24704, 100); // daeyalt: half more xp
		Calculator c = calc("Runecraft");
		assertEquals(1000 * 10 + 100 * 15, c.total, 0.01); // death runes
		use("Runecraft", "R_PURE_ESSENCE", "R_PURE_ESSENCE@LAVA_RUNE");
		c = calc("Runecraft");
		assertEquals(1000 * 10.5 + 100 * 15, c.total, 0.01);
		assertEquals(557, c.rows.get(0).first().with.get(0)[0]); // earth runes
		use("Runecraft", "R_PURE_ESSENCE", "R_PURE_ESSENCE@AIR_RUNE");
		c = calc("Runecraft");
		assertEquals(7000, c.made(c.rows.get(0).first()));
		for (int id : new int[]{26850, 26852, 26854, 26856})
		{
			bank.put(id, 1);
		}
		c = calc("Runecraft");
		assertEquals(11_200, c.made(c.rows.get(0).first()));
		use("Runecraft", "R_PURE_ESSENCE", "R_PURE_ESSENCE@OURANIA_ALTAR");
		assertEquals(1000 * 13.63 + 1500, calc("Runecraft").total, 0.01);
	}

	private Map<Integer, Long> needs(Calculator c)
	{
		Map<Integer, Long> out = new HashMap<>();
		c.rows.forEach(r -> r.steps.forEach(s -> s.with.forEach(w -> out.merge((int) w[0], w[1], Long::sum))));
		return out;
	}

	@Test
	public void enchanting()
	{
		levels.put("Magic", 90);
		bank.put(9341, 25); // dragonstone bolts: 10 at a time
		bank.put(1664, 4); // dragon necklaces
		bank.put(1513, 500); // logs for Plank Make: only when that's on
		Calculator c = calc("Magic");
		assertEquals(25 * 7.8 + 4 * 78, c.total, 0.01);
		Map<Integer, Long> needs = needs(c);
		assertEquals(3 + 4, (long) needs.get(564));
		assertEquals(38 + 60, (long) needs.get(557));
		assertEquals(60, (long) needs.get(555));
		bank.put(1407, 1); // staves for each: only one can be used at a time
		bank.put(1403, 1);
		needs = needs(calc("Magic"));
		assertEquals(60, needs.getOrDefault(557, 0L) + needs.getOrDefault(555, 0L));
		bank.put(6563, 1); // a mud staff gives both
		needs = needs(calc("Magic"));
		assertFalse(needs.containsKey(557) || needs.containsKey(555));
		settings.spells.clear();
		assertEquals(0, calc("Magic").total, 0);
		assertTrue(calc("Magic").rows.isEmpty());
	}

	@Test
	public void spellsFeedEachOther()
	{
		levels.put("Magic", 99);
		bank.put(434, 54); // clay
		settings.spells.clear();
		settings.spells.add("Humidify");
		assertEquals(130, calc("Magic").total, 0.01);
		settings.spells.add("Tablets"); // the best one at this level: Ghorrock
		assertEquals(130 + 54 * 106, calc("Magic").total, 0.01);
		use("Magic", "M_CLAY", "M_CLAY@HUMIDIFY.");
		assertEquals(130, calc("Magic").total, 0.01);
		bank.put(1675, 10); // sapphire amulets (u): strung, then enchanted
		settings.spells.addAll(Arrays.asList("Stringing", "Jewellery"));
		assertEquals(130 + 830 + 175, calc("Magic").total, 0.01);
		settings.spells.remove("Jewellery");
		assertEquals(130 + 830, calc("Magic").total, 0.01);
		assertEquals("M_SAPPHIRE_AMULET_U@STRING_JEWELLERY.", calc("Magic").optionInUse(item("Magic", "M_SAPPHIRE_AMULET_U")));
	}

	@Test
	public void alchingIsOnlyWhatYouPick()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Magic";
		o.levels.put("Magic", 60);
		o.calc.spells.clear();
		List<SectionBuilder.BankItem> items = Arrays.asList(
			new SectionBuilder.BankItem(855, "Yew longbow", null, new java.util.HashSet<>(), 0, 500, true, 700, 768),
			new SectionBuilder.BankItem(4151, "Abyssal whip", null, new java.util.HashSet<>(), 0, 1, true, 1_000_000, 72_000),
			new SectionBuilder.BankItem(1513, "Magic logs", null, new java.util.HashSet<>(), 0, 100, true, 1000, 192));
		assertTrue(view(o, items).texts.stream().noneMatch(t -> t.action != null && t.action.startsWith("alch|")));
		o.calc.spells.add(Calculator.ALCHEMY);
		CalculatorView v = view(o, items);
		assertEquals(2, v.texts.stream().filter(t -> t.action != null && t.action.startsWith("alch|")).count()); // no single gear
		assertTrue(v.texts.stream().anyMatch(t -> "alch|855".equals(t.action) && t.eye == 2)); // nothing counts by itself
		List<String> before = places(items, o);
		o.calc.alch.add(855);
		v = view(o, items);
		assertEquals(before, places(items, o));
		assertTrue(v.texts.stream().anyMatch(t -> "alch|855".equals(t.action) && t.eye == 1));
		assertTrue(v.texts.stream().anyMatch(t -> "500 casts, 32,500 xp".equals(t.right)));
		assertTrue(v.needs.containsValue(-500L) && v.needs.containsValue(-2500L)); // runes, none banked
		o.calc.hidden.add("ALCH_855");
		o.calc.hiddenOpen = true;
		v = view(o, items);
		assertTrue(v.texts.stream().noneMatch(t -> "alch|855".equals(t.action)));
		assertTrue(v.texts.stream().anyMatch(t -> "show|ALCH_855".equals(t.action)));
		assertTrue(v.texts.stream().anyMatch(t -> "Total xp to gain: 0".equals(t.right)));
	}

	/** Every material of every skill at once: sums stay finite, every pile shows once, rows fit, every action works. */
	@Test
	public void everySkillWithEverything()
	{
		for (String skill : Calculator.skills())
		{
			List<SectionBuilder.BankItem> items = new ArrayList<>();
			for (BankedXpData.Item i : Calculator.items(skill))
			{
				if (items.stream().noneMatch(b -> b.id == i.itemId))
				{
					items.add(new SectionBuilder.BankItem(i.itemId, i.name, null, new java.util.HashSet<>(), 0, 100, true, 0, 0));
				}
			}
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = skill;
			o.calc.spells.addAll(Calculator.SPELLS);
			o.calc.xp = 1000;
			o.calc.goal = 99;
			SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
			assertNotNull(r.calculator);
			assertTrue(skill + " " + r.headers.get(0).title, r.headers.get(0).title.equals(skill));
			for (CalculatorView.Text t : r.calculator.texts)
			{
				assertTrue(t.row * SectionBuilder.COLUMNS < r.layout.length);
				assertTrue(skill + " " + t.text, t.x + t.width <= SectionBuilder.COLUMNS * 48);
			}
			Map<Integer, Integer> have = new HashMap<>();
			items.forEach(i -> have.put(i.id, 100));
			Calculator.Settings all = new Calculator.Settings();
			all.spells.addAll(Calculator.SPELLS);
			Calculator c = new Calculator(skill, id -> have.getOrDefault(id, 0), new HashMap<>(), all);
			List<String> shown = c.rows.stream()
				.flatMap(x -> x.steps.stream()).map(s -> s.item.name).collect(Collectors.toList());
			assertEquals(skill, shown.size(), shown.stream().distinct().count());
			assertEquals(skill, Calculator.items(skill).stream().filter(i -> !i.activities.isEmpty()).count(), shown.size());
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
		Map<Rectangle, String> buttons = new LinkedHashMap<>();
		java.awt.Graphics2D g = new BufferedImage(500, 400, BufferedImage.TYPE_INT_ARGB).createGraphics();
		v.draw(g, 0, 0, 36, new Rectangle(0, 0, 400, 300), new Point(10, 3 * 36 + 10), buttons, t -> { });
		assertNull(at(buttons, 10, 3 * 36 + 10)); // a click on an item withdraws it
		assertTrue(buttons.containsValue("open|F_MAGIC_LOGS"));
		assertFalse(buttons.containsValue("reset"));
		buttons.clear();
		v.draw(g, 0, 0, 36, new Rectangle(0, 0, 400, 100), null, buttons, t -> { }); // scrolled out of view
		assertFalse(buttons.containsValue("open|F_MAGIC_LOGS"));

		o.calc.open = "F_MAGIC_LOGS";
		assertTrue(view(o, items).texts.stream().anyMatch(t -> "use|F_MAGIC_LOGS|@TOTEMS".equals(t.action)));
	}

	private static String at(Map<Rectangle, String> buttons, int x, int y)
	{
		return buttons.entrySet().stream().filter(e -> e.getKey().contains(x, y)).map(Map.Entry::getValue).findFirst().orElse(null);
	}

	private static List<String> buttons(String skill, String item)
	{
		return Calculator.options(skill, item(skill, item)).stream().map(o -> o.name).collect(Collectors.toList());
	}

	@Test
	public void methodNamesArePlainAndLeaveOutTheMaterial()
	{
		assertEquals(Arrays.asList("Furnace, smith", "Furnace, bar", "Catalyst, smith", "Catalyst, bar",
			"Blast Furnace, smith", "Blast Furnace, bar"), buttons("Smithing", "MITHRIL_ORE"));
		assertEquals(Arrays.asList("Products", "Cannonballs"), buttons("Smithing", "RUNITE_BAR"));
		assertTrue(buttons("Fletching", "F_MAGIC_LOGS").containsAll(Arrays.asList("Shortbow (u)", "Shortbow", "Dragon crossbow", "Shield")));
		assertTrue(buttons("Crafting", "EMERALD").containsAll(Arrays.asList("Ring", "Amulet (u)", "Amulet, strung")));
		assertTrue(buttons("Construction", "MAHOGANY_PLANK").contains("Mahogany Homes"));
		for (String skill : Calculator.skills())
		{
			for (BankedXpData.Item i : Calculator.items(skill))
			{
				if (i.activities.isEmpty())
				{
					continue;
				}
				List<String> names = buttons(skill, i.name);
				assertEquals(names.toString(), names.size(), names.stream().distinct().count());
				names.forEach(n -> assertFalse(n, n.matches(".*\\b(SC|BF|SGM|Kbd|Kq|Nardah clean)\\b.*|.* (of|with)|[^A-Z].*")));
			}
		}
	}

	@Test
	public void aChoiceThatGoesOnShowsAllItGives()
	{
		bank.put(447, 100); // mithril ore: the bar, then products
		Calculator c = calc("Smithing");
		Calculator.Option first = Calculator.options("Smithing", item("Smithing", "MITHRIL_ORE")).get(0);
		assertEquals(100 * 30 + 100 * 50, c.xpWith(c.rows.get(0).first(), first, id -> bank.getOrDefault(id, 0)), 0.1);
	}

	private String with(Calculator c)
	{
		return c.rows.get(0).steps.get(0).with.stream().map(w -> w[0] + "x" + w[1]).collect(Collectors.joining(" "));
	}

	@Test
	public void methodsShowEverythingTheyTake()
	{
		bank.put(29381, 4100); // blessed bone shards: 11 wines
		use("Prayer", "BLESSED_BONE_SHARDS", "BLESSED_BONE_SHARDS_WINE");
		assertEquals("1993x11", with(calc("Prayer")));
		use("Prayer", "BLESSED_BONE_SHARDS", "BLESSED_BONE_SHARDS_SUNFIRE_WINE");
		assertEquals("1993x11 28924x22", with(calc("Prayer")));
		bank.put(29382, 4); // sunfire wine that's mixed already
		assertEquals("29382x4 1993x7 28924x14", with(calc("Prayer")));
		bank.put(29382, 40);
		assertEquals("29382x11", with(calc("Prayer")));
		bank.clear();
		bank.put(536, 100); // dragon bones
		use("Prayer", "DRAGON_BONES", "@SINISTER");
		assertEquals("565x34 21880x34", with(calc("Prayer")));
		use("Prayer", "DRAGON_BONES", "@ECTOFUNTUS");
		assertEquals("4286x100", with(calc("Prayer")));
		bank.clear();
		bank.put(199, 54); // grimy guam
		use("Herblore", "GRIMY_GUAM_LEAF", "DEGRIME_GUAM.");
		assertEquals("561x4", with(calc("Herblore")));
		use("Herblore", "GRIMY_GUAM_LEAF", "NARDAH_CLEAN_GUAM");
		assertEquals("995x10800", with(calc("Herblore")));
	}

	@Test
	public void bonesKeepTheirRowsAndShareOneForTheShards()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Prayer";
		o.calc.method.put("BLESSED_BONE_SHARDS", "BLESSED_BONE_SHARDS_SUNFIRE_WINE");
		o.calc.method.put("BIG_BONES", "BIG_BONES_TO_SHARDS");
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(29348, "Blessed big bones", 9), bankItem(29346, "Blessed bat bones", 2),
			bankItem(532, "Big bones", 1), bankItem(536, "Dragon bones", 10), bankItem(1993, "Jug of wine", 50));
		o.itemName = id -> id == 29381 ? "Blessed bone shards" : "item " + id;
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		assertEquals(5, r.calculator.texts.stream().filter(t -> t.eye > 0).count()); // four kinds of bones, and the shards
		for (String line : new String[]{"108 shards", "10 shards", "12 shards", "780 xp"}) // 130 shards
		{
			assertEquals(line, 1, r.calculator.texts.stream().filter(t -> t.text.equals(line)).count());
		}
		assertTrue(r.calculator.texts.stream().anyMatch(t -> "Total xp to gain: 1,500".equals(t.right))); // with 720 for burying: counted once
		assertTrue(r.calculator.tips.values().stream().anyMatch(t -> t.contains("108 from 9 x ") && t.contains("12 from 1 x ")));
		// Each list has its own methods only
		o.calc.open = "BLESSED_BONE_SHARDS";
		assertEquals(java.util.Collections.singleton("BLESSED_BONE_SHARDS"), listed(view(o, items)));
		o.calc.open = "BIG_BONES";
		assertEquals(java.util.Collections.singleton("BIG_BONES"), listed(view(o, items)));
		// Crossed out: its shards aren't used, and nothing moves
		List<String> before = places(items, o);
		o.calc.crossed.add("BLESSED_BIG_BONES");
		assertEquals(before, places(items, o));
		assertTrue(view(o, items).texts.stream().anyMatch(t -> t.text.equals("132 xp"))); // 22 shards
		o.calc.crossed.clear();
		// No bones for shards: no row for them, unless they're in the bank
		o.calc.open = null;
		o.calc.method.clear();
		items = Arrays.asList(bankItem(532, "Big bones", 1), bankItem(536, "Dragon bones", 10));
		assertTrue(view(o, items).texts.stream().noneMatch(t -> "cross|BLESSED_BONE_SHARDS".equals(t.action)));
		items = Arrays.asList(bankItem(532, "Big bones", 1), bankItem(29381, "Blessed bone shards", 800));
		assertTrue(view(o, items).texts.stream().anyMatch(t -> "cross|BLESSED_BONE_SHARDS".equals(t.action)));
	}

	@Test
	public void herbsForPasteShareARowForEachPaste()
	{
		assertEquals(190 / 30.0, Mixology.perPaste("MASTERING_MIXOLOGY_MOX_PASTE", 60), 0.001);
		assertEquals(235.8 / 30, Mixology.perPaste("MASTERING_MIXOLOGY_MOX_PASTE", 81), 0.01);
		assertEquals(269.2 / 30, Mixology.perPaste("MASTERING_MIXOLOGY_LYE_PASTE", 99), 0.01);
		levels.put("Herblore", 65);
		bank.put(199, 10); // grimy guam
		bank.put(255, 5); // harralander
		bank.put(30005, 100);
		settings.method.put("GUAM_LEAF", "REFINE_GUAM_LEAF>"); // Mastering Mixology, as picked in update 6
		use("Herblore", "HARRALANDER", "REFINE_HARRALANDER");
		Calculator c = calc("Herblore");
		assertEquals(3, c.rows.size());
		assertEquals("MOX_PASTE", c.rows.get(0).first().item.name); // on top
		assertEquals(300, c.rows.get(0).first().amount); // 100 + 10 * 10 + 5 * 20
		double paste = 300 * Mixology.perPaste("MASTERING_MIXOLOGY_MOX_PASTE", 65);
		assertEquals(10 * 2.5 + 15 * 6 + paste, c.total, 0.1);
		settings.crossed.add("GRIMY_GUAM_LEAF"); // its paste isn't used
		assertEquals(200, calc("Herblore").rows.get(0).first().amount);
		assertFalse(buttons("Herblore", "GUAM_LEAF").contains("Mastering Mixology"));
		settings.crossed.clear();
		bank.put(257, 5); // ranarr, for lye; irit, for aga
		bank.put(259, 5);
		use("Herblore", "RANARR_WEED", "REFINE_RANARR_WEED");
		use("Herblore", "IRIT_LEAF", "REFINE_IRIT_LEAF");
		assertEquals(Arrays.asList("MOX_PASTE", "AGA_PASTE", "LYE_PASTE"),
			calc("Herblore").rows.stream().limit(3).map(r -> r.first().item.name).collect(Collectors.toList()));
		settings.method.clear();
		bank.put(30005, 0);
		assertTrue(calc("Herblore").rows.stream().noneMatch(r -> r.first().item.name.equals("MOX_PASTE")));
	}

	@Test
	public void whatSeveralRowsMakeIsUsedInARowOfItsOwn()
	{
		bank.put(401, 60); // seaweed
		bank.put(1781, 60); // soda ash
		Calculator c = calc("Crafting");
		assertEquals(120, c.rows.stream().flatMap(r -> r.steps.stream()).filter(s -> s.item.name.equals("SODA_ASH")).findFirst().get().amount);
		double one = c.total;
		int rows = c.rows.size();
		bank.put(21504, 1); // giant seaweed too
		c = calc("Crafting");
		assertTrue(c.rows.size() > rows);
		assertTrue(c.total > one);
		assertEquals(c.total, c.rows.stream().mapToDouble(r -> r.xp).sum(), 0.01);
		assertEquals(c.rows.stream().flatMap(r -> r.steps.stream()).count(), c.rows.stream().flatMap(r -> r.steps.stream()).distinct().count());
	}

	private static java.util.Set<String> listed(CalculatorView v)
	{
		return v.texts.stream().filter(t -> t.action != null && t.action.startsWith("use|")).map(t -> t.action.split("\\|")[1]).collect(Collectors.toSet());
	}


	@Test
	public void sunfireWineAndSplintersAreBankItemsYouCanWithdraw()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Prayer";
		use("Prayer", "BLESSED_BONE_SHARDS", "BLESSED_BONE_SHARDS_SUNFIRE_WINE");
		o.calc.method.putAll(settings.method);
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, Arrays.asList(bankItem(29381, "Blessed bone shards", 4100),
			bankItem(29382, "Jug of sunfire wine", 2), bankItem(1993, "Jug of wine", 50), bankItem(28924, "Sunfire splinters", 6)), o);
		List<Integer> shown = Arrays.stream(r.layout).boxed().collect(Collectors.toList());
		for (int id : new int[]{29382, 1993, 28924})
		{
			int at = shown.indexOf(id);
			assertTrue(at >= 0);
			assertFalse(r.calculator.toggles.containsKey(at)); // a click withdraws
		}
		assertTrue(r.calculator.tips.get(shown.indexOf(28924)).contains("Short of 12"));
	}

	private void foundry(String... clicks)
	{
		for (String click : clicks)
		{
			settings.foundry.change(("foundry|" + click).split("\\|"));
		}
		settings.foundry = Foundry.Settings.load(settings.foundry.save());
	}

	@Test
	public void giantsFoundry()
	{
		bank.put(2359, 140); // mithril bars
		bank.put(2361, 70); // adamantite bars
		bank.put(1121, 10); // mithril platebodies
		double smithed = calc("Smithing").total;
		assertEquals(140 * 50 + 70 * 62.5, smithed, 0.1);
		foundry("on", "first|MITHRIL|MITHRIL|ADAMANT", "split|14");
		Calculator c = calc("Smithing");
		assertEquals(133, c.foundry.quality); // the wiki's example, 38 for the moulds everyone has
		assertEquals(13_260, c.foundry.each, 0.1); // (13,278 there: not rounded)
		assertEquals(5, c.foundry.swords);
		assertEquals("{2359=70, 2361=70}", c.foundry.used.toString()); // gear is only used when you say so
		assertEquals(5 * 13_260 + 70 * 50, c.total, 0.1); // the other bars are still smithed
		foundry("item|1121");
		c = calc("Smithing");
		assertEquals("{1121=10, 2359=30, 2361=70}", c.foundry.used.toString()); // 10 x 4 + 30
		foundry("moulds");
		assertEquals(154, calc("Smithing").foundry.quality);
		foundry("second|ADAMANT|MITHRIL|ADAMANT"); // one metal
		c = calc("Smithing");
		assertNull(c.foundry.second);
		assertEquals(40 + 59, c.foundry.quality);
		assertEquals(180 / 28, c.foundry.swords);
		foundry("on");
		assertEquals(smithed, calc("Smithing").total, 0.1);
	}

	@Test
	public void foundryGearHasToFit()
	{
		levels.put("Smithing", 80);
		bank.put(1121, 100); // platebodies are 4 bars each: 14 can't be filled with them alone
		bank.put(2361, 1000);
		foundry("on", "first|MITHRIL|MITHRIL|ADAMANT", "split|14", "item|1121");
		assertEquals(0, calc("Smithing").foundry.swords);
		foundry("split|16");
		assertEquals(25, calc("Smithing").foundry.swords);
		foundry("split|0"); // the best one, better than 16 or as good
		Foundry f = calc("Smithing").foundry;
		assertTrue(f.split % 4 == 0 && f.xp() >= 25 * Foundry.xp(133));
		levels.put("Smithing", 60);
		Calculator c = calc("Smithing");
		assertEquals("lvl 70", c.foundry.needs);
		assertEquals(0, c.foundry.xp(), 0);
		assertTrue(c.foundry.used.isEmpty());
	}

	@Test
	public void foundryPicksMetalsYouHave()
	{
		levels.put("Smithing", 72);
		bank.put(2353, 100); // steel
		bank.put(2359, 300);
		foundry("on");
		Foundry f = calc("Smithing").foundry;
		assertEquals(Foundry.Metal.STEEL, f.first);
		assertEquals(Foundry.Metal.MITHRIL, f.second);
		assertTrue(f.swords > 0);
		bank.clear();
		assertEquals(0, calc("Smithing").foundry.swords); // nothing banked: still fine
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Smithing";
		o.calc.foundry.on = true;
		CalculatorView v = view(o, Arrays.asList(bankItem(2359, "Mithril bar", 100), bankItem(1121, "Mithril platebody", 3)));
		assertTrue(v.toggles.containsValue("foundry|item|2359|MITHRIL|NONE"));
		v.texts.forEach(t -> assertTrue(t.text, t.x + t.width <= SectionBuilder.COLUMNS * 48));
	}

	@Test
	public void coalNeededIsUnderTheCoalAndGoesByTheMethod()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Smithing";
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(447, "Mithril ore", 840), bankItem(453, "Coal", 3400),
			bankItem(449, "Adamantite ore", 60));
		String[] methods = {"MITHRIL_ORE.", "BF_MITHRIL_ORE.", "SC_MITHRIL_ORE."};
		long[] coal = {3360, 1680, 1680};
		for (int i = 0; i < methods.length; i++)
		{
			Calculator.use("Smithing", "MITHRIL_ORE", methods[i], o.calc.method);
			CalculatorView v = view(o, items);
			assertTrue(methods[i], v.needs.containsValue(coal[i]));
			// Adamant needs 360 more: the bank has enough for both, except at the furnace
			assertTrue(methods[i], v.needs.containsValue(i == 0 ? -360L : 360L));
			long all = coal[i] + 360;
			assertTrue(v.tips.values().stream().anyMatch(t -> t.contains(String.format("All rows together need %,d", all))));
		}
	}

	private static List<String> places(List<SectionBuilder.BankItem> items, SectionBuilder.Options o)
	{
		return places(SectionBuilder.build(Category.CALCULATOR, items, o));
	}

	private static List<String> places(SectionBuilder.Result r)
	{
		List<String> out = new ArrayList<>();
		for (int i = 0; i < r.layout.length; i++)
		{
			if (r.layout[i] > 0)
			{
				out.add(i + " " + r.layout[i]);
			}
		}
		r.duplicates.forEach((at, id) -> out.add(at + " " + id));
		r.ghosts.forEach(g -> out.add(g.position + " " + g.itemId));
		java.util.Collections.sort(out);
		return out;
	}

	/** The eye moves nothing: every icon and every method button stays where it was. */
	@Test
	public void theEyeMovesNothing()
	{
		for (String skill : Calculator.skills())
		{
			for (boolean some : new boolean[]{false, true})
			{
				List<SectionBuilder.BankItem> items = new ArrayList<>();
				int n = 0;
				for (BankedXpData.Item i : Calculator.items(skill))
				{
					if (items.stream().noneMatch(b -> b.id == i.itemId) && (!some || n++ % 3 != 1))
					{
						items.add(bankItem(i.itemId, i.name, 100 + 37 * (n % 5)));
					}
				}
				SectionBuilder.Options o = new SectionBuilder.Options();
				o.calcSkill = skill;
				o.calc.spells.addAll(Calculator.SPELLS);
				o.calc.foundry.on = some;
				if (some)
				{
					for (String logs : new String[]{"F_YEW_LOGS", "F_MAGIC_LOGS"})
					{
						Calculator.use(skill, logs, "@TOTEMS", o.calc.method);
					}
				}
				CalculatorView v = view(o, items);
				List<String> before = places(items, o);
				List<String> buttons = opens(v);
				List<String> eyes = v.texts.stream().filter(t -> t.eye > 0).map(t -> t.action).collect(Collectors.toList());
				for (String action : eyes)
				{
					String key = action.substring(action.indexOf('|') + 1);
					boolean alch = action.startsWith("alch|");
					if (alch)
					{
						o.calc.alch.add(Integer.valueOf(key));
					}
					else
					{
						Calculator.cross(key, o.calc.crossed);
					}
					SectionBuilder.Result after = SectionBuilder.build(Category.CALCULATOR, items, o);
					assertEquals(skill + " " + key, before, places(after));
					assertEquals(skill + " " + key, buttons, opens(after.calculator));
					o.calc.alch.clear();
					o.calc.crossed.clear();
				}
			}
		}
	}

	private static List<String> opens(CalculatorView v)
	{
		return v.texts.stream().filter(t -> t.action != null && t.action.startsWith("open|")).map(t -> t.row + t.text + t.action).collect(Collectors.toList());
	}

	@Test
	public void clickingFoundryItemsMovesNothing()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Smithing";
		o.levels.put("Smithing", 75);
		o.calc.foundry.on = true;
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(2353, "Steel bar", 500), bankItem(2359, "Mithril bar", 140),
			bankItem(2361, "Adamantite bar", 56), bankItem(447, "Mithril ore", 80), bankItem(453, "Coal", 900),
			bankItem(1121, "Mithril platebody", 9), bankItem(1123, "Adamant platebody", 30), bankItem(1073, "Adamant platelegs", 8));
		CalculatorView v = view(o, items);
		List<String> before = places(items, o);
		for (int round = 0; round < 3; round++)
		{
			for (int id : new int[]{2353, 2359, 2361, 1121, 1123, 1073})
			{
				String key = view(o, items).toggles.values().stream().filter(t -> t.startsWith("foundry|item|" + id + "|")).findFirst().orElse(null);
				if (key != null)
				{
					int left = view(o, items).leftOut.size();
					o.calc.foundry.change(key.split("\\|"));
					assertEquals(key, before, places(items, o));
					assertEquals(1, Math.abs(view(o, items).leftOut.size() - left)); // grey, and its box is empty
				}
			}
		}
	}

	@Test
	public void editIsForGiantsFoundryOnly()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Smithing";
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(2359, "Mithril bar", 140), bankItem(1121, "Mithril platebody", 9), bankItem(447, "Mithril ore", 80));
		assertTrue(view(o, items).texts.stream().noneMatch(t -> "edit".equals(t.action))); // while it's off
		o.calc.foundry.on = true;
		Rectangle bank = new Rectangle(0, 0, 400, 2000);
		CalculatorView normal = view(o, items);
		assertEquals(1, normal.texts.stream().filter(t -> "edit".equals(t.action)).count());
		assertNull(normal.editArea(0, 0, 36, bank));
		List<String> before = places(items, o);
		o.calc.editing = true;
		CalculatorView edited = view(o, items);
		assertEquals(before, places(items, o)); // nothing moves
		assertEquals(normal.texts.size(), edited.texts.size()); // and no other button comes or goes
		Rectangle area = edited.editArea(0, 0, 36, bank);
		Map<Rectangle, String> clicks = new LinkedHashMap<>();
		Map<Rectangle, String> editClicks = new LinkedHashMap<>();
		java.awt.Graphics2D g = new BufferedImage(500, 2000, BufferedImage.TYPE_INT_ARGB).createGraphics();
		normal.draw(g, 0, 0, 36, bank, null, clicks, t -> { });
		edited.draw(g, 0, 0, 36, bank, null, editClicks, t -> { });
		assertEquals(2, edited.toggles.size()); // bar and platebody
		for (Map.Entry<Integer, String> t : edited.toggles.entrySet())
		{
			int x = t.getKey() % 8 * 48 + 5;
			int y = t.getKey() / 8 * 36 + 5;
			assertTrue(area.contains(x, y));
			assertEquals(t.getValue(), at(editClicks, x, y));
			assertNull(at(clicks, x, y)); // withdraws
		}
	}

	private String take(Foundry.Metal m, int run)
	{
		return calc("Smithing").foundry.plan.get(m).get(run).items.toString();
	}

	@Test
	public void whatGoesInTheCrucible()
	{
		bank.put(1121, 8); // mithril platebodies, platelegs
		bank.put(1071, 50);
		bank.put(1073, 70); // adamant platelegs
		foundry("on", "first|MITHRIL|MITHRIL|ADAMANT", "split|14", "item|1121", "item|1071", "item|1073", "item|2359", "item|2361");
		assertEquals("{1121=3, 1071=1}", take(Foundry.Metal.MITHRIL, 0));
		assertEquals("{1073=7}", take(Foundry.Metal.ADAMANT, 0));
		Foundry f = calc("Smithing").foundry;
		assertEquals(9, f.swords); // 32 + 100 bars' worth: 9 x 14
		assertEquals(2, f.plan.get(Foundry.Metal.MITHRIL).get(0).swords); // two swords of 3, one of 2, then platelegs only
		assertEquals("{1121=2, 1071=3}", take(Foundry.Metal.MITHRIL, 1));
		assertEquals("{1071=7}", take(Foundry.Metal.MITHRIL, 2));
		for (Foundry.Metal m : new Foundry.Metal[]{f.first, f.second})
		{
			assertEquals(9, f.plan.get(m).stream().mapToLong(r -> r.swords).sum());
			f.plan.get(m).forEach(r -> assertEquals(14, r.bars));
		}
		// only platebodies: 14 can't be filled, 12 or 16 can
		foundry("item|1071");
		f = calc("Smithing").foundry;
		assertEquals(0, f.swords);
		assertEquals(12, f.closest);
		assertEquals("{1121=3}", take(Foundry.Metal.MITHRIL, 0));
		assertEquals("{1073=8}", take(Foundry.Metal.ADAMANT, 0));
		assertTrue(f.used.isEmpty());
		// not enough for one
		bank.put(1121, 2);
		bank.put(1073, 3);
		f = calc("Smithing").foundry;
		assertEquals(0, f.closest);
		assertEquals(8, f.plan.get(f.first).get(0).bars);
		assertEquals(6, f.plan.get(f.second).get(0).bars);
		bank.clear();
		assertTrue(calc("Smithing").foundry.plan.get(f.first).get(0).items.isEmpty());
	}

	@Test
	public void totalXpToGain()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Smithing";
		o.calc.xp = 740_000;
		CalculatorView v = view(o, Arrays.asList(bankItem(2359, "Mithril bar", 100)));
		assertTrue(v.texts.stream().anyMatch(t -> "Total xp to gain: 5,000".equals(t.right)));
		assertFalse(v.texts.stream().anyMatch(t -> t.text.startsWith("Hover")));
	}

	private double times(String skill)
	{
		double on = calc(skill).total;
		settings.gearOff = true;
		double off = calc(skill).total;
		settings.gearOff = false;
		return on / off;
	}

	private void own(int... ids)
	{
		settings.gear.clear();
		Arrays.stream(ids).forEach(id -> settings.gear.put(id, "worn"));
	}

	@Test
	public void gearGivesMoreXp()
	{
		bank.put(1521, 1000); // oak logs
		assertEquals(1, times("Firemaking"), 0);
		bank.put(20708, 1); // hood, in the bank
		assertEquals(1.004, times("Firemaking"), 1e-9);
		own(20704, 20706);
		assertEquals(1.018, times("Firemaking"), 1e-9);
		own(20704, 20706, 20710);
		assertEquals(1.025, times("Firemaking"), 1e-9);
		assertEquals(61_500, calc("Firemaking").total, 0.01);
		bank.clear();
		bank.put(8778, 100);
		bank.put(10976, 5); // long bones aren't boosted
		own(24872, 24874, 24876, 24878);
		double planks = 100 * calc("Construction").rows.get(0).first().method.xp;
		settings.gearOff = true;
		double off = calc("Construction").total;
		settings.gearOff = false;
		assertEquals(planks * 0.025, calc("Construction").total - off, 0.01);
	}

	@Test
	public void zealotsRobesKeepBonesButNotAshes()
	{
		own(25438, 25434, 25436, 25440);
		String[] boosted = {"DRAGON_BONES", "ENSOULED_DRAGON_HEAD", "BONEMEAL", "BLESSED_BONE_SHARDS"};
		String[] not = {"INFERNAL_ASHES", "FIYR_REMAINS", "BIRD_EGG_RED", "KBD_HEADS", "RARE_FOSSIL"};
		for (String name : boosted)
		{
			bank.clear();
			bank.put(item("Prayer", name).itemId, 100);
			assertEquals(name, 1 / 0.95, times("Prayer"), 1e-9);
		}
		for (String name : not)
		{
			bank.clear();
			bank.put(item("Prayer", name).itemId, 100);
			assertTrue(name, Double.isNaN(times("Prayer")) || Math.abs(times("Prayer") - 1) < 1e-9);
		}
		bank.clear();
		bank.put(536, 100);
		for (String altar : new String[]{"@GILDED", "@ECTOFUNTUS", "@WILDY"})
		{
			use("Prayer", "DRAGON_BONES", altar);
			assertEquals(altar, 1 / 0.95, times("Prayer"), 1e-9);
		}
		use("Prayer", "DRAGON_BONES", "@SINISTER");
		assertEquals(1, times("Prayer"), 0);
		bank.clear();
		bank.put(29381, 4000);
		assertEquals(11, calc("Prayer").rows.get(0).first().with.get(0)[1]); // 4,211 shards' worth of wine
	}

	@Test
	public void otherGear()
	{
		bank.put(444, 100); // gold ore
		own(776);
		assertEquals(5620, calc("Smithing").total, 0.01);
		bank.clear();
		levels.put("Farming", 70);
		bank.put(5295, 10); // ranarr
		bank.put(5096, 10); // marigolds: a set amount
		own(7409);
		FarmingSeeds.Crop ranarr = FarmingSeeds.crop("SEED_5295");
		// 39 and 80 become 42 and 88: 0.5 + 42 x 29/98 + 88 x 69/98 = 74.9, so 75 in 256
		assertEquals(6 / (1 - 75 / 256.0), ranarr.picked(70, 10), 1e-9);
		settings.gearOff = true;
		double off = calc("Farming").total;
		settings.gearOff = false;
		assertEquals(10 * 30.5 * (ranarr.picked(70, 10) - ranarr.picked(70, 0)), calc("Farming").total - off, 0.01);
		bank.clear();
		bank.put(31511, 10); // coral: no hat, no full set
		own(13646, 13642, 13640, 13644);
		assertEquals(1.016, times("Farming"), 1e-9);
		bank.clear();
		bank.put(99, 100); // ranarr potion (unf)
		own(29974);
		assertEquals(90, calc("Herblore").rows.get(0).first().with.get(0)[1]);
		assertEquals(1, times("Herblore"), 0);
	}

	@Test
	public void gearRow()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Firemaking";
		SectionBuilder.BankItem logs = bankItem(1521, "Oak logs", 1000);
		CalculatorView v = view(o, Arrays.asList(logs)); // no gear: what it would give
		assertTrue(v.texts.stream().anyMatch(t -> "Full set: 61,500 xp".equals(t.right)));
		assertFalse(v.texts.stream().anyMatch(t -> "gear".equals(t.action)));
		o.calc.gear.put(20704, Gear.HOUSE + "Magic Wardrobe");
		List<SectionBuilder.BankItem> items = Arrays.asList(logs, bankItem(20708, "Pyromancer hood", 1));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		assertTrue(java.util.stream.IntStream.of(r.layout).anyMatch(id -> id == 20708)); // the real item, to take out
		assertFalse(r.calculator.toggles.containsValue("20708"));
		assertTrue(r.calculator.notes.containsValue("house"));
		assertTrue(r.calculator.texts.stream().anyMatch(t -> "With: 60,720 xp".equals(t.right)));
		assertTrue(r.calculator.texts.stream().anyMatch(t -> "Without: 60,000 xp".equals(t.right)));
		assertTrue(r.calculator.texts.stream().anyMatch(t -> "Total xp to gain: 60,720".equals(t.right)));
		List<String> before = places(items, o);
		o.calc.gearOff = true;
		assertEquals(before, places(items, o));
		assertTrue(view(o, items).texts.stream().anyMatch(t -> "Total xp to gain: 60,000".equals(t.right)));
		o.calcSkill = "Cooking"; // nothing to wear: no section
		assertFalse(SectionBuilder.build(Category.CALCULATOR, items, o).headers.stream().anyMatch(h -> "Gear".equals(h.title)));
	}

	private List<String> decorations(String logs)
	{
		BankedXpData.Item item = item("Fletching", logs);
		Calculator.Wood wood = Arrays.stream(Calculator.Wood.values()).filter(w -> w.logs.equals(logs)).findFirst().get();
		return Calculator.decorations("Fletching", item, wood).stream().map(d -> d.name + " " + d.xp + " " + d.logs).collect(Collectors.toList());
	}

	@Test
	public void totemDecorationsCanBeChosen()
	{
		assertEquals(Arrays.asList("Shortbow (u) 33.3 1", "Shortbow 66.5 1", "Stock 22.0 1", "Longbow (u) 41.5 1", "Longbow 83.0 1", "Shield 83.0 2"),
			decorations("F_WILLOW_LOGS"));
		assertEquals(Arrays.asList("Hiking staff 10.5 1", "Shield 216.0 2"), decorations("F_REDWOOD_LOGS"));
		for (Calculator.Wood w : Calculator.Wood.values())
		{
			assertEquals(w.decorations.length, decorations(w.logs).size());
		}
		levels.put("Fletching", 41);
		bank.put(1519, 217);
		use("Fletching", "F_WILLOW_LOGS", "@TOTEMS");
		assertEquals(43 * 634.4 + 172 * 41.5, calc("Fletching").total, 0.01); // longbows (u), as before
		use("Fletching", "F_WILLOW_LOGS@DECORATION", "60"); // shortbow (u)
		Calculator c = calc("Fletching");
		assertEquals(60, c.rows.get(0).first().totems.cutId);
		assertEquals(43 * 634.4 + 172 * 33.3, c.total, 0.01);
		assertTrue(c.rows.get(0).first().with.isEmpty());
		use("Fletching", "F_WILLOW_LOGS@DECORATION", "849"); // strung
		c = calc("Fletching");
		assertEquals(43 * 634.4 + 172 * 66.5, c.total, 0.01);
		assertEquals(172, c.rows.get(0).first().with.get(0)[1]);
		use("Fletching", "F_WILLOW_LOGS@DECORATION", "22254"); // shields: 2 logs each, level 42
		assertEquals("lvl 42", calc("Fletching").rows.get(0).first().needs);
		levels.put("Fletching", 42);
		c = calc("Fletching");
		assertEquals(217 / 9, c.rows.get(0).first().totems.made);
		assertEquals(24 * 634.4 + 96 * 83, c.total, 0.01);

		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		o.calc.open = "F_WILLOW_LOGS";
		o.calc.method.put("F_WILLOW_LOGS", "@TOTEMS");
		o.calc.method.put("F_WILLOW_LOGS@DECORATION", "60");
		CalculatorView v = view(o, Arrays.asList(bankItem(1519, "Willow logs", 217), bankItem(58, "Willow longbow (u)", 20)));
		assertTrue(v.texts.stream().anyMatch(t -> "use|F_WILLOW_LOGS@DECORATION|60".equals(t.action) && t.on));
		assertTrue(v.texts.stream().anyMatch(t -> "use|F_WILLOW_LOGS@DECORATION|58".equals(t.action) && !t.on));
		assertFalse(v.needs.containsValue(20L)); // not the kind that was picked
	}

	@Test
	public void onlyThePickedDecorationGoesOnTotems()
	{
		levels.put("Fletching", 60);
		bank.put(1519, 217);
		bank.put(22254, 2); // willow shields
		bank.put(58, 20);
		use("Fletching", "F_WILLOW_LOGS", "@TOTEMS");
		assertEquals(2, calc("Fletching").rows.get(0).first().totems.used.size()); // nothing picked: all of them
		use("Fletching", "F_WILLOW_LOGS@DECORATION", "58");
		Calculator c = calc("Fletching");
		Calculator.Totems t = c.rows.get(0).first().totems;
		assertEquals("{58=20}", t.used.toString());
		assertEquals(Arrays.asList(22254), t.offered);
		assertEquals(4 * t.made, t.cut + 20);
		// picking shields: longbows (u) stay for stringing
		use("Fletching", "F_WILLOW_LOGS@DECORATION", "22254");
		c = calc("Fletching");
		assertEquals("{22254=2}", c.rows.stream().filter(r -> r.first().totems != null).findFirst().get().first().totems.used.toString());
		assertEquals(2, c.rows.size());
		use("Fletching", "F_WILLOW_LOGS@DECORATION", Calculator.BANKED_FIRST);
		assertEquals(2, calc("Fletching").rows.get(0).first().totems.used.size());
	}

	@Test
	public void suggestedGearInYourHouseSaysSo()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Fletching";
		o.itemName = id -> "Graceful hood";
		Calculator.use("Fletching", "F_WILLOW_LOGS", "@TOTEMS", o.calc.method);
		o.calc.gear.put(13591, Gear.HOUSE + "Magic Wardrobe");
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR,
			Arrays.asList(bankItem(item("Fletching", "F_WILLOW_LOGS").itemId, "Willow logs", 100)), o);
		assertTrue(r.ghosts.stream().anyMatch(g -> g.itemId == 13591));
		assertTrue(r.calculator.notes.containsValue("house"));
		assertTrue(r.calculator.tips.values().stream().anyMatch(t -> t.startsWith("Graceful hood: in your house, Magic Wardrobe")));
	}

	@Test
	public void houseKeysGiveAnEstimateByLevel()
	{
		assertEquals(3890, ThievingItems.perKey(50), 0); // wiki: around 3,900
		assertEquals(5680, ThievingItems.perKey(99), 0); // around 5,700
		for (int l = 51; l < 100; l++)
		{
			assertTrue(ThievingItems.perKey(l) >= ThievingItems.perKey(l - 1));
		}
		bank.put(29325, 40);
		levels.put("Thieving", 70);
		assertEquals(40 * 5030, calc("Thieving").total, 0);
		levels.put("Thieving", 49);
		assertEquals(0, calc("Thieving").total, 0);
		assertEquals("lvl 50", calc("Thieving").rows.get(0).first().needs);
		// 7 autumn sq'irks make 2 juices, in 2 glasses
		bank.clear();
		bank.put(10846, 7);
		Calculator c = calc("Thieving");
		assertEquals(2 * 2350, c.total, 0);
		assertEquals("1919x2", with(c));

		// The rogue outfit is there without anything banked, and leaves the xp alone
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Thieving";
		o.levels.put("Thieving", 70);
		CalculatorView v = view(o, Arrays.asList(bankItem(29325, "House keys", 40), bankItem(5554, "Rogue mask", 1)));
		assertTrue(v.texts.stream().anyMatch(t -> "About 5,030 xp a key".equals(t.text)));
		assertTrue(v.texts.stream().anyMatch(t -> "Pickpocketing".equals(t.right)));
		assertEquals(5, v.tips.values().stream().filter(t -> t.contains("always double loot")).count());
		assertTrue(view(o, new ArrayList<>()).tips.values().stream().anyMatch(t -> t.contains("always double loot")));
	}

	@Test
	public void everythingFitsAndLinesUp()
	{
		assertTrue(new BankWindowExpansionConfig()
		{
		}.tabCalculator()); // on for everyone
		assertFalse(Bars.offByDefault(Category.CALCULATOR));
		List<String> cut = new ArrayList<>();
		for (String skill : Calculator.skills())
		{
			for (int level : new int[]{1, 99})
			{
				for (BankedXpData.Item i : Calculator.items(skill))
				{
					if (i.activities.isEmpty())
					{
						continue;
					}
					for (Calculator.Option m : Calculator.options(skill, i))
					{
						SectionBuilder.Options o = new SectionBuilder.Options();
						o.calcSkill = skill;
						o.calc.spells.addAll(Calculator.SPELLS);
						o.levels.put(skill, level);
						o.calc.xp = net.runelite.api.Experience.getXpForLevel(level);
						o.calc.goal = 99;
						o.calc.open = i.name;
						Calculator.use(skill, i.name, m.key, o.calc.method);
						List<SectionBuilder.BankItem> one = Arrays.asList(bankItem(i.itemId, i.name, 12_345));
						for (CalculatorView.Text t : view(o, one).texts)
						{
							if (CalculatorView.tooLong(t))
							{
								cut.add(skill + " " + level + ": " + t.text + " | " + t.right);
							}
							// methods start in one place, and nothing overlaps
							assertTrue(!(t.action != null && t.action.startsWith("open|")) || t.x == 192);
							assertTrue(t.x + t.width <= SectionBuilder.COLUMNS * 48);
						}
					}
				}
			}
		}
		assertEquals(new java.util.TreeSet<String>(), new java.util.TreeSet<>(cut));
	}

	@Test
	public void pasteInTheMixologyHopperCounts()
	{
		Map<Integer, Integer> seen = Map.of(30005, 400, 30007, 50);
		// there: what the game says, also when it's empty; elsewhere a 0 may just be the game not saying
		assertEquals(Map.of(30005, 390), Mixology.hopper(v -> v == 11431 ? 390 : 0, true, seen));
		assertEquals(Map.of(30005, 390, 30007, 50), Mixology.hopper(v -> v == 11431 ? 390 : 0, false, seen));
		assertEquals(seen, Mixology.hopper(v -> 0, false, seen));
		assertEquals(Map.of(), Mixology.hopper(v -> 0, true, seen));

		for (int banked : new int[]{3255, 0})
		{
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = "Herblore";
			o.levels.put("Herblore", 80);
			o.calc.hopper.put(30005, 400);
			CalculatorView v = view(o, Arrays.asList(bankItem(30005, "Mox paste", banked + 400)));
			CalculatorView.Text t = v.texts.stream().filter(x -> x.text.contains("hopper")).findFirst().get();
			assertEquals(banked > 0 ? "+ 400 in the hopper" : "in the hopper", t.text);
			assertEquals("When you last visited", t.tip);
			assertFalse(CalculatorView.tooLong(t));
			// as much xp as with all of it in the bank
			o.calc.hopper.clear();
			List<String> all = view(o, Arrays.asList(bankItem(30005, "Mox paste", banked + 400))).texts.stream().map(x -> x.text + x.right).collect(Collectors.toList());
			assertEquals(all, v.texts.stream().filter(x -> x != t).map(x -> x.text + x.right).collect(Collectors.toList()));
			assertTrue(all.toString(), all.stream().anyMatch(x -> x.contains(" xp") && !x.startsWith("0")));
		}
	}

	/** Whatever you choose in a row's list, for any of its steps: the list stays open, under the same row, until you click its button again. */
	@Test
	public void theListStaysOpen()
	{
		int choices = 0;
		for (String skill : Calculator.skills())
		{
			for (BankedXpData.Item i : Calculator.items(skill))
			{
				// it, and what it's made into (a banked clean herb gets a row of its own when the grimy ones are only cleaned)
				Map<Integer, SectionBuilder.BankItem> items = new LinkedHashMap<>();
				items.put(i.itemId, bankItem(i.itemId, i.name, 500));
				Calculator.items(skill).stream().filter(x -> Calculator.methods(skill, i).stream().anyMatch(m -> m.outputId == x.itemId))
					.forEach(x -> items.put(x.itemId, bankItem(x.itemId, x.name, 90)));
				List<SectionBuilder.BankItem> bank = new ArrayList<>(items.values());
				SectionBuilder.Options o = new SectionBuilder.Options();
				o.calcSkill = skill;
				o.calc.spells.addAll(Calculator.SPELLS);
				o.calc.open = i.name;
				List<String> now = uses(view(o, bank));
				java.util.Set<String> done = new java.util.HashSet<>();
				while (true)
				{
					// the lowest one not chosen yet: a choice can bring another list (a tar for the clean herb, a totem's decorations)
					String use = now.stream().filter(u -> !done.contains(u)).reduce((a, b) -> b).orElse(null);
					if (use == null)
					{
						break;
					}
					done.add(use);
					String[] p = use.split("\\|");
					Calculator.use(skill, p[1], p[2], o.calc.method);
					CalculatorView v = view(o, bank);
					assertTrue(skill + " " + i.name + " " + use, v.rowOf(i.name) != null);
					now = uses(v);
					assertTrue(skill + " " + i.name + " " + use, now.contains(use));
					assertEquals(skill + " " + i.name + " " + use, 1, v.texts.stream().filter(t -> t.action != null && t.action.startsWith("open|") && t.on).count());
					choices++;
				}
			}
		}
		assertTrue("" + choices, choices > 700);
	}

	@Test
	public void farmingIsGroupedByPatch()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Farming";
		o.levels.put("Farming", 99);
		List<SectionBuilder.BankItem> items = new ArrayList<>();
		for (String name : new String[]{"YEW_SEED", "OAK_SAPLING", "MAPLE_SEED", "MAPLE_SAPLING", "PAPAYA_TREE_SEED", "APPLE_TREE_SAPLING", "TEAK_SAPLING",
			"SPIRIT_SEED", "HESPORI_SEED", "CALQUAT_TREE_SEED", "SEED_5304", "SEED_5291", "SEED_5318", "SEED_5305", "SEED_5096"})
		{
			items.add(bankItem(item("Farming", name).itemId, name, 20));
		}
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		List<String> seen = new ArrayList<>();
		for (int row = 0; row < r.layout.length / 8; row++)
		{
			int at = row;
			r.headers.stream().filter(h -> h.row == at).forEach(h -> seen.add("[" + h.title + "]"));
			r.calculator.texts.stream().filter(t -> t.row == at && t.x == 196 && t.y == 1).forEach(t -> seen.add(t.text));
		}
		assertEquals(Arrays.asList("[Farming]", "[Gear]", "[Herbs]", "Guam", "Torstol", "[Allotments]", "Potato", "[Hops]", "Barley", "[Flowers]", "Marigold",
			"[Fruit trees]", "Apple tree", "Papaya tree", "[Trees]", "Oak tree", "Maple tree", "Yew tree", "[Hardwood trees]", "Teak tree",
			"[Special patches]", "Hespori", "Calquat tree", "Spirit tree"), seen); // (a seed and its sapling are one row)
		// every seed has its place; only what isn't a common kind of patch is special
		assertEquals(new java.util.TreeSet<>(Arrays.asList("CALQUAT", "SPIRIT", "CELASTRUS", "REDWOOD", "CRYSTAL", "HESPORI", "SEED")),
			Calculator.items("Farming").stream().filter(i -> FarmingSeeds.group(i) == 8).map(i -> i.name.split("_")[0]).collect(Collectors.toCollection(java.util.TreeSet::new)));
	}

	/** Rows without a list say what it is: no two different things with just "Tree" or "Bolts". */
	@Test
	public void namesTellRowsApart()
	{
		assertEquals("Oak bird house", Calculator.only(item("Hunter", "OAK_BIRD_HOUSE"), Calculator.methods("Hunter", item("Hunter", "OAK_BIRD_HOUSE")).get(0)));
		for (String skill : Calculator.skills())
		{
			Map<String, Integer> made = new HashMap<>();
			for (BankedXpData.Item i : Calculator.items(skill))
			{
				List<Calculator.Method> ways = Calculator.methods(skill, i);
				if (ways.size() == 1 && ways.get(0).outputId != 0)
				{
					String name = Calculator.only(i, ways.get(0));
					Integer other = made.put(name, ways.get(0).outputId);
					assertTrue(skill + " " + i.name + ": " + name, other == null || other == ways.get(0).outputId || PLACES.contains(name)
						|| name.equals(ways.get(0).name)); // (the whole name: "String Jewellery")
				}
			}
		}
	}

	private static final List<String> PLACES = Arrays.asList("Furnace", "Sawmill");

	private static void pick(SectionBuilder.Options o, String use)
	{
		Calculator.use(o.calcSkill, use.split("\\|")[1], use.split("\\|")[2], o.calc.method);
	}

	/** Choosing something else never moves the row, its list or the rows under it; nor, with paste, the rows above. */
	@Test
	public void nothingMovesWhileTheListIsOpen()
	{
		for (String skill : Calculator.skills())
		{
			Map<Integer, SectionBuilder.BankItem> bank = new LinkedHashMap<>();
			Calculator.items(skill).forEach(i -> bank.put(i.itemId, bankItem(i.itemId, i.name, i.name.startsWith("GRIMY") || i.name.length() % 2 == 0 ? 40 : 0)));
			bank.values().removeIf(b -> b.quantity == 0);
			List<SectionBuilder.BankItem> items = new ArrayList<>(bank.values());
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = skill;
			o.levels.put(skill, 75);
			o.calc.spells.addAll(Calculator.SPELLS);
			List<String> rows = view(o, items).texts.stream().filter(t -> t.action != null && t.action.startsWith("open|")).map(t -> t.action.substring(5)).collect(Collectors.toList());
			int n = 0;
			for (String row : rows)
			{
				if (n++ % 2 > 0) // (half of them: slow)
				{
					continue;
				}
				o.calc.open = row;
				o.calc.method.clear();
				CalculatorView v = view(o, items);
				int at = v.rowOf(row);
				int first = v.texts.stream().filter(t -> t.action != null && t.action.startsWith("use|")).mapToInt(t -> t.row).min().getAsInt();
				Integer below = v.texts.stream().filter(t -> t.eye > 0 && t.row > at).map(t -> t.row).min(Integer::compare).orElse(null);
				List<String> now = uses(v);
				java.util.Set<String> done = new java.util.HashSet<>();
				while (done.size() < 40)
				{
					String use = now.stream().filter(u -> !done.contains(u)).reduce((a, b) -> b).orElse(null);
					if (use == null)
					{
						break;
					}
					done.add(use);
					pick(o, use);
					v = view(o, items);
					now = uses(v);
					String what = skill + " " + row + " " + use;
					int start = v.rowOf(row);
					if (skill.equals("Herblore"))
					{
						assertEquals(what, at, start);
					}
					assertEquals(what, first - at, v.texts.stream().filter(t -> t.action != null && t.action.startsWith("use|")).mapToInt(t -> t.row).min().getAsInt() - start);
					Integer next = v.texts.stream().filter(t -> t.eye > 0 && t.row > start).map(t -> t.row).min(Integer::compare).orElse(null);
					assertTrue(what, below == null || next == null || next - start == below - at || calcRowsBetween(v, start, next) == 0 && next - start >= below - at);
				}
			}
			o.calc.open = null;
		}
	}

	private static long calcRowsBetween(CalculatorView v, int from, int to)
	{
		return v.texts.stream().filter(t -> t.eye > 0 && t.row > from && t.row < to).count();
	}

	private static List<String> uses(CalculatorView v)
	{
		return v.texts.stream().filter(t -> t.action != null && t.action.startsWith("use|")).map(t -> t.action).collect(Collectors.toList());
	}

	@Test
	public void theRowStaysInPlaceOnTheScreen()
	{
		// Refining the guam brings a bar and a row for the paste at the top: the bank scrolls along with it
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.levels.put("Herblore", 70);
		List<SectionBuilder.BankItem> items = Arrays.asList(bankItem(199, "Grimy guam leaf", 80));
		Integer before = view(o, items).rowOf("GRIMY_GUAM_LEAF");
		Calculator.use("Herblore", "GUAM_LEAF", "REFINE_GUAM_LEAF", o.calc.method);
		Integer after = view(o, items).rowOf("GRIMY_GUAM_LEAF");
		assertEquals(before + 2, (int) after);
		assertEquals(272, CalculatorView.scroll(200, before, after, 36, 2000, 300));
		assertEquals(128, CalculatorView.scroll(200, after, before, 36, 2000, 300));
		assertEquals(0, CalculatorView.scroll(20, after, before, 36, 2000, 300));
		assertEquals(210, CalculatorView.scroll(200, before, after, 36, 510, 300));
		assertEquals(200, CalculatorView.scroll(200, null, after, 36, 2000, 300));
	}

	/** No button lies over another one, over a text or over its bar's title: in every skill with everything banked, whatever is on or open. */
	@Test
	public void buttonsNeverOverlap()
	{
		java.awt.Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
		java.awt.FontMetrics bold = g.getFontMetrics(net.runelite.client.ui.FontManager.getRunescapeBoldFont());
		int withHidden = 0;
		for (String skill : Calculator.skills())
		{
			List<SectionBuilder.BankItem> items = new ArrayList<>();
			Calculator.items(skill).forEach(i -> items.add(bankItem(i.itemId, i.name, 12_345)));
			items.add(new SectionBuilder.BankItem(855, "Yew longbow", null, new java.util.HashSet<>(), 0, 500, true, 700, 768));
			for (boolean on : new boolean[]{false, true})
			{
				SectionBuilder.Options o = new SectionBuilder.Options();
				o.calcSkill = skill;
				o.calc.spells.addAll(Calculator.SPELLS);
				o.levels.put(skill, 99);
				o.calc.xp = 1000;
				o.calc.goal = on ? 99 : 0;
				o.calc.foundry.on = on;
				o.calc.editing = on;
				o.calc.gearOff = on;
				o.calc.hiddenOpen = on;
				view(o, items).texts.stream().filter(t -> t.action != null && t.action.startsWith("hide|")).limit(on ? 10 : 1)
					.forEach(t -> o.calc.hidden.add(t.action.substring(5)));
				o.calc.open = view(o, items).texts.stream().filter(t -> t.action != null && t.action.startsWith("open|")).findFirst().map(t -> t.action.substring(5)).orElse(null);
				SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
				withHidden += r.calculator.texts.stream().anyMatch(t -> "showall".equals(t.action)) ? 1 : 0;
				Map<Integer, List<CalculatorView.Text>> rows = r.calculator.texts.stream().collect(Collectors.groupingBy(t -> t.row));
				for (List<CalculatorView.Text> row : rows.values())
				{
					for (CalculatorView.Text a : row)
					{
						if (a.action == null && !a.off)
						{
							continue;
						}
						Rectangle button = new Rectangle(a.x, a.y, a.width, 16);
						for (CalculatorView.Text b : row)
						{
							assertTrue(skill + ": " + a.text + " / " + b.text, a == b || !button.intersects(new Rectangle(b.x, b.y, b.width, 16)));
						}
						r.headers.stream().filter(h -> h.row == a.row && h.title != null).forEach(h ->
							assertTrue(skill + ": " + h.title + " / " + a.text, bold.stringWidth(h.title) + 6 <= a.x));
					}
				}
			}
		}
		assertTrue(withHidden > 10);
	}

	/** Under an open list there's room before whatever comes next: a row's items, amounts and buttons, or a bar. */
	@Test
	public void theOpenListEndsBeforeTheNextRow()
	{
		java.util.Set<Integer> lengths = new java.util.TreeSet<>();
		int beforeBar = 0;
		List<String> skills = new ArrayList<>(Calculator.skills());
		Arrays.asList("Fletching F_YEW_LOGS", "Fletching F_OAK_LOGS", "Construction MAHOGANY_PLANK", "Smithing MITHRIL_ORE", "Crafting EMERALD").forEach(skills::add); // before a bar
		for (String of : skills)
		{
			String skill = of.split(" ")[0];
			List<SectionBuilder.BankItem> items = new ArrayList<>();
			Calculator.items(skill).stream().filter(i -> of.equals(skill) || of.endsWith(" " + i.name)).forEach(i -> items.add(bankItem(i.itemId, i.name, 45)));
			SectionBuilder.Options o = new SectionBuilder.Options();
			o.calcSkill = skill;
			o.calc.spells.addAll(Calculator.SPELLS);
			o.levels.put(skill, 99);
			o.calc.hidden.add("X");
			for (String open : opens(view(o, items)))
			{
				o.calc.open = open.substring(open.indexOf('|') + 1);
				SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
				CalculatorView v = r.calculator;
				List<CalculatorView.Text> list = v.texts.stream().filter(t -> t.action != null && t.action.startsWith("use|")).collect(Collectors.toList());
				int end = list.stream().mapToInt(t -> t.row * 36 + t.y + 16).max().getAsInt();
				int last = list.stream().mapToInt(t -> t.row).max().getAsInt();
				int row = v.rowOf(o.calc.open);
				int next = java.util.stream.IntStream.concat(java.util.stream.IntStream.concat(
					places(r).stream().mapToInt(p -> Integer.parseInt(p.split(" ")[0]) / 8), r.headers.stream().mapToInt(h -> h.row)),
					v.texts.stream().filter(t -> !list.contains(t)).mapToInt(t -> t.row)).filter(x -> x > last).min().orElse(-1);
				String what = skill + " " + o.calc.open;
				assertTrue(what, places(r).stream().mapToInt(p -> Integer.parseInt(p.split(" ")[0]) / 8).noneMatch(x -> x >= list.get(0).row && x <= last));
				assertTrue(what, next == -1 || next * 36 - end >= 18);
				assertTrue(what, next == -1 || next * 36 - end <= 100 || skill.equals("Fletching"));
				boolean bar = r.headers.stream().anyMatch(h -> h.row == next);
				beforeBar += bar ? 1 : 0;
				assertTrue(what, next == -1 || bar || v.starts.contains(next));
				lengths.add(list.size());
			}
		}
		assertTrue(lengths.toString(), lengths.stream().anyMatch(n -> n % 2 == 1) && lengths.stream().anyMatch(n -> n % 2 == 0));
		assertTrue("before a bar: " + beforeBar, beforeBar > 3);
	}

	private String handy(String skill, String item, String method, int... gear)
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = skill;
		o.calc.spells.addAll(Calculator.SPELLS);
		Calculator.use(skill, item, method, o.calc.method);
		List<SectionBuilder.BankItem> items = new ArrayList<>();
		items.add(bankItem(item(skill, item).itemId, item, 100));
		Arrays.stream(gear).forEach(id -> items.add(bankItem(id, "gear " + id, 1)));
		SectionBuilder.Result r = SectionBuilder.build(Category.CALCULATOR, items, o);
		int[] shown = java.util.stream.IntStream.of(r.layout).filter(id -> Arrays.stream(gear).anyMatch(x -> x == id)).toArray();
		String what = r.calculator.texts.stream().filter(t -> t.right != null && t.right.startsWith("Also handy")).findFirst().map(t -> t.right).orElse("");
		r.calculator.texts.forEach(t -> assertTrue(t.x + t.width <= SectionBuilder.COLUMNS * 48));
		return shown.length + what;
	}

	@Test
	public void gearTheWikiSuggestsGoesWithTheMethod()
	{
		// a white graceful hood and top, a fletching knife
		assertEquals("3Also handy for", handy("Fletching", "F_WILLOW_LOGS", "@TOTEMS", 11850, 13607, 31043));
		assertEquals("0", handy("Fletching", "F_WILLOW_LOGS", "F_WILLOW_LONGBOW_U.", 11850, 13607)); // at a bank
		assertEquals("0", handy("Fletching", "F_WILLOW_LOGS", "@TOTEMS")); // you have none
		assertEquals("3Also handy for", handy("Smithing", "MITHRIL_ORE", "BF_MITHRIL_ORE.", 1580, 12019, 11850));
		assertEquals("0", handy("Smithing", "MITHRIL_ORE", "MITHRIL_ORE.", 1580, 12019, 11850));
		assertEquals("1Also handy", handy("Smithing", "MITHRIL_BAR", "MITHRIL_BAR", 27023));
		assertEquals("4Also handy for", handy("Construction", "OAK_PLANK", "MAHOGANY_HOMES_OAK", 24882, 24880, 25644, 11850));
		assertEquals("1Also handy for", handy("Construction", "OAK_PLANK", "OAK_PLANKS", 24882, 11850));
		assertEquals("1Also handy for", handy("Prayer", "DRAGON_BONES", "@ECTOFUNTUS", 552, 11090));
		assertEquals("1Also handy for", handy("Prayer", "DRAGON_BONES", "@WILDY", 552, 11090));
		assertEquals("0", handy("Prayer", "DRAGON_BONES", "@GILDED", 552, 11090));
		// more than one row
		assertEquals("14Also handy for", handy("Fletching", "F_WILLOW_LOGS", "@TOTEMS", 11850, 11852, 11854, 11856, 11858, 11860, 31043, 31052, 28140, 29893,
			24872, 24874, 24876, 24878));
	}

	/** Every seed and sapling in the tables of the wiki's "Seeds" page (30 Dec 2026). */
	@Test
	public void everythingYouCanPlantIsInFarming()
	{
		int[] plants = {5318, 5319, 5324, 5322, 5320, 5323, 5321, 22879, 5096, 5097, 5098, 5099, 5100, 22887, 5291, 5292, 5293,
			5294, 6311, 5295, 5296, 5297, 5298, 5299, 5300, 30088, 5301, 5302, 5303, 5304, 5305, 5307, 5308, 5306, 5309, 31541,
			5310, 5311, 31543, 31545, 5101, 5102, 5103, 5104, 5105, 5106, 5312, 5370, 5313, 5371, 5314, 5372, 5315, 5373, 5316,
			5374, 5283, 5496, 5284, 5497, 5285, 5498, 5286, 5499, 5287, 5500, 5288, 5501, 5289, 5502, 22877, 22866, 21490, 13657,
			5282, 5281, 22875, 31511, 31513, 31515, 22885, 22883, 22881, 21486, 21477, 21488, 21480, 31547, 31502, 31549, 31505,
			31551, 31508, 5290, 23661, 5317, 22869, 22871, 5280, 22873};
		for (int id : plants)
		{
			bank.clear();
			bank.put(id, 12);
			Calculator c = calc("Farming");
			assertEquals("" + id, 1, c.rows.size());
			assertTrue("" + id, c.total > 0);
		}
		assertEquals(Calculator.items("Farming").size(), Calculator.items("Farming").stream().map(i -> i.itemId).distinct().count());
	}

	@Test
	public void seedsCountByTheWholePatch()
	{
		levels.put("Farming", 99);
		bank.put(5291, 10); // guam: 6 lives / (1 - 81/256) = 8.78 picked
		assertEquals(10 * (11 + 12.5 * 6 / (1 - 81 / 256.0)), calc("Farming").total, 0.1);
		bank.clear();
		bank.put(5318, 8); // potatoes: 3 a patch, 2 left over
		double patch = 8 + 9 * 6 / (1 - 181 / 256.0);
		Calculator c = calc("Farming");
		assertEquals(2 * patch, c.total, 0.1);
		settings.xp = 0;
		settings.goal = 2; // reached
		assertEquals(0, calc("Farming").moreForGoal(calc("Farming").rows.get(0)));
		settings.goal = 10;
		c = calc("Farming");
		long more = c.moreForGoal(c.rows.get(0));
		assertEquals(1, more % 3); // fills up the patch the 2 are for
		bank.put(5318, 8 + (int) more);
		assertEquals(0, calc("Farming").missingXp());
		bank.put(5318, 8 + (int) more - 1);
		assertTrue(calc("Farming").missingXp() > 0);
	}

	@Test
	public void seedsTooHighForYouSayTheLevel()
	{
		levels.put("Farming", 64);
		bank.put(5304, 5); // torstol
		bank.put(5096, 4); // marigold
		Calculator c = calc("Farming");
		assertEquals(4 * 55.5, c.total, 0.1);
		assertEquals("lvl 85", c.rows.get(0).first().needs);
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
