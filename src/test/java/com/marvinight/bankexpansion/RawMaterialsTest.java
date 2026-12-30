package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Raw items show in the tab of the skill that uses them, and rows with a fee show the coins they take. */
public class RawMaterialsTest
{
	private static SectionBuilder.BankItem item(int id, String name, int quantity)
	{
		return new SectionBuilder.BankItem(id, name, null, new HashSet<>(), 0, quantity, true, 0, 0);
	}

	private static List<SectionBuilder.BankItem> bank(String... names)
	{
		List<SectionBuilder.BankItem> out = new ArrayList<>();
		for (String n : names)
		{
			out.add(item(out.size() + 1, n, 1));
		}
		return out;
	}

	private static int[] row(SectionBuilder.Result r, int id)
	{
		int row = r.positionOf.get(id) / SectionBuilder.COLUMNS;
		return Arrays.copyOfRange(r.layout, row * SectionBuilder.COLUMNS, (row + 1) * SectionBuilder.COLUMNS);
	}

	/** Left out on purpose, per skill: everyday items, one-off quest and furniture builds, and items with a tab of their own. */
	private static final Map<String, Pattern> ELSEWHERE = new HashMap<>();

	static
	{
		ELSEWHERE.put("Cooking", Pattern.compile("Jogre bones"));
		ELSEWHERE.put("Crafting", Pattern.compile(".*[Ll]ogs|.*[Pp]lank|.* nails|(Bronze|Iron|Mithril) bar|(Rune|Pure) essence"
			+ "|Dark essence block|Bolt of cloth"));
		ELSEWHERE.put("Fletching", Pattern.compile("Rope"));
		ELSEWHERE.put("Smithing", Pattern.compile(".*[Ll]ogs|Steel nails|Rope"));
		ELSEWHERE.put("Construction", Pattern.compile(".*[Ll]ogs|(Iron|Lead|Gold|Adamantite) bar|Swamp paste|Rope|Coal"));
		ELSEWHERE.put("Firemaking", Pattern.compile("Jogre bones"));
		ELSEWHERE.put("Farming", Pattern.compile("Bucket|Tomato|Hay sack|Bronze spear|White tree shoot.*|Ritual mulch"
			+ "|(Grimy )?(avantoe|kwuarm|snapdragon|cadantine|lantadyme|dwarf weed|torstol)", Pattern.CASE_INSENSITIVE));
	}

	@Test
	public void everyRecipeMaterialShowsInItsSkillsTab()
	{
		for (String skill : new String[]{"Agility", "Construction", "Cooking", "Crafting", "Farming", "Firemaking", "Fishing",
			"Fletching", "Hunter", "Mining", "Runecraft", "Smithing"})
		{
			Set<String> materials = new LinkedHashSet<>();
			for (WikiLists.Recipe r : WikiLists.recipes().get(skill))
			{
				materials.addAll(r.materials);
			}
			List<SectionBuilder.BankItem> bank = bank(materials.toArray(new String[0]));
			SectionBuilder.Result r = SectionBuilder.build(Category.valueOf(skill.toUpperCase()), bank);
			Set<String> missing = new TreeSet<>();
			for (SectionBuilder.BankItem it : bank)
			{
				if (!r.itemIds.contains(it.id)
					&& !(ELSEWHERE.containsKey(skill) && ELSEWHERE.get(skill).matcher(it.name).matches()))
				{
					missing.add(it.name);
				}
			}
			assertEquals(skill, new TreeSet<String>(), missing);
		}
	}

	@Test
	public void everyRawHerbloreItemShows()
	{
		for (Map.Entry<String, List<String>> e : HerbloreTable.RAW.entrySet())
		{
			for (String raw : e.getValue())
			{
				assertTrue(raw, SectionBuilder.build(Category.HERBLORE, bank(raw)).itemIds.contains(1));
				// next to its ground form
				SectionBuilder.Result r = SectionBuilder.build(Category.HERBLORE, bank(raw, e.getKey()));
				assertEquals(raw, r.positionOf.get(1) + 1, (int) r.positionOf.get(2));
			}
		}
	}

	@Test
	public void rawItemSitsBeforeItsGroundForm()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Marrentill seed", 1), item(2, "Grimy marrentill", 1),
			item(3, "Marrentill", 1), item(4, "Marrentill potion (unf)", 9), item(5, "Unicorn horn", 5),
			item(6, "Unicorn horn dust", 2), item(7, "Antipoison(3)", 1), item(8, "Irit potion (unf)", 1));
		SectionBuilder.Result r = SectionBuilder.build(Category.HERBLORE, bank);
		assertArrayEquals(new int[]{1, 2, 3, 4, 5, 6, 7, -1}, row(r, 5));
		int first = r.positionOf.get(5) / SectionBuilder.COLUMNS;
		SectionBuilder.RowLabel l = r.labels.stream().filter(x -> x.row == first).findFirst().get();
		assertEquals(7, l.column);
		assertEquals("can make 7", l.note); // 2 dust and 5 horns
		// superantipoison: copies of both
		int other = r.labels.stream().filter(x -> x.text.equals("Superantipoison")).findFirst().get().row;
		assertEquals(Integer.valueOf(5), r.duplicates.get(other * SectionBuilder.COLUMNS + 4));

		// no horns: the row stays as it was
		SectionBuilder.Result none = SectionBuilder.build(Category.HERBLORE, bank("Marrentill", "Unicorn horn dust"));
		assertEquals(4, none.positionOf.get(2) % SectionBuilder.COLUMNS);
		// a fish alone doesn't bring up potions
		assertFalse(SectionBuilder.build(Category.HERBLORE, bank("Raw haddock")).labels.stream()
			.anyMatch(x -> x.text.startsWith("Super fishing")));
	}

	@Test
	public void compostRemainsAndPyres()
	{
		SectionBuilder.Result f = SectionBuilder.build(Category.FARMING, bank("Weeds", "Watermelon", "Saltpetre", "Volcanic ash"));
		assertEquals("Compost", f.headers.get(0).title);
		assertEquals(4, f.itemIds.size());
		assertTrue(SectionBuilder.build(Category.FIREMAKING, bank("Loar remains")).itemIds.contains(1));
		SectionBuilder.Result p = SectionBuilder.build(Category.PRAYER, bank("Loar remains", "Magic pyre logs", "Bucket of slime",
			"Prayer potion(4)"));
		assertEquals(4, p.itemIds.size());
		assertEquals("Bones & ashes", p.headers.get(0).title);
	}

	private static SectionBuilder.Result bankedXp(String skill, SectionBuilder.Options o, SectionBuilder.BankItem... items)
	{
		o.bankedXpSkill = skill;
		return SectionBuilder.build(Category.BANKED_XP, Arrays.asList(items), o);
	}

	@Test
	public void rowsShowTheCoinsTheyTake()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		SectionBuilder.Result r = bankedXp("Construction", o, item(6332, "Mahogany logs", 1000), item(1521, "Oak logs", 10),
			item(995, "Coins", 1_000_000));
		SectionBuilder.RowLabel oak = r.labels.get(0);
		SectionBuilder.RowLabel mahogany = r.labels.get(1);
		assertEquals("2,500 coins", oak.cost);
		assertFalse(oak.costShort);
		assertEquals("1,500,000 coins", mahogany.cost);
		assertTrue(mahogany.costShort);
		assertEquals("1,502,500 coins", r.headers.get(0).note);
		assertTrue(r.headers.get(0).warn);
		SectionBuilder.Ghost fee = r.ghosts.stream().filter(g -> g.need == 1_500_000).findFirst().get();
		assertEquals(mahogany.row * SectionBuilder.COLUMNS + 1, fee.position);
		assertEquals(995, fee.itemId);
		assertEquals(1_000_000, fee.have);
		assertFalse(r.itemIds.contains(995)); // the amount needed is drawn there, not your own coins

		// Plank Make picked in Banked Experience: its lower price, and the runes; shown even with missing items off
		o.bxActivity.put("MAHOGANY_LOGS", "MAHOGANY_PLANK_MAKE");
		o.herbloreGhosts = false;
		SectionBuilder.Result make = bankedXp("Construction", o, item(6332, "Mahogany logs", 1000));
		assertEquals("1,050,000 coins", make.labels.get(0).cost);
		assertEquals(1, make.ghosts.size());

		// a stack big enough to pass two billion
		o.bxActivity.clear();
		assertEquals("3,750,000,000 coins", bankedXp("Construction", o, item(32910, "Rosewood logs", 500_000)).labels.get(0).cost);
	}

	@Test
	public void tanningFees()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		SectionBuilder.Result r = bankedXp("Crafting", o, item(1747, "Black dragonhide", 100), item(6287, "Snake hide", 10));
		assertEquals("2,150 coins", r.headers.get(0).note);
		// no fee, no coins
		assertEquals(null, bankedXp("Crafting", o, item(2509, "Black dragon leather", 100)).labels.get(0).cost);
		assertEquals(null, bankedXp("Crafting", o, item(2509, "Black dragon leather", 100)).headers.get(0).note);
	}
}
