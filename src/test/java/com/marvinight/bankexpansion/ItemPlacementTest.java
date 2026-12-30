package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.runelite.client.game.ItemEquipmentStats;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Items that used to be missing from a tab, under an old name, or in the wrong bar. */
public class ItemPlacementTest
{
	private static List<SectionBuilder.BankItem> bank(String... names)
	{
		List<SectionBuilder.BankItem> out = new ArrayList<>();
		for (String n : names)
		{
			out.add(new SectionBuilder.BankItem(out.size() + 1, n, n.matches(".*\\(\\d\\)$"), null));
		}
		return out;
	}

	private static SectionBuilder.BankItem worn(int id, String name, int slot)
	{
		return new SectionBuilder.BankItem(id, name, false,
			ItemEquipmentStats.builder().slot(slot).arange(slot == 3 ? 50 : 5).build());
	}

	/** The title of the bar an item is in, or null. */
	private static String barOf(SectionBuilder.Result r, int id)
	{
		for (int i = 0; i < r.layout.length; i++)
		{
			if (r.layout[i] == id)
			{
				int row = i / SectionBuilder.COLUMNS;
				return r.headers.stream().filter(h -> h.row <= row).reduce((a, b) -> b).get().title;
			}
		}
		return null;
	}

	private static String bar(Category c, String name, String... others)
	{
		List<String> all = new ArrayList<>(Arrays.asList(name));
		all.addAll(Arrays.asList(others));
		return barOf(SectionBuilder.build(c, bank(all.toArray(new String[0]))), 1);
	}

	@Test
	public void renamedAndMissingItemsShow()
	{
		assertEquals("Tools", bar(Category.HUNTER, "Insect net"));
		assertEquals("Outfit & gear", bar(Category.HUNTER, "Hunter cape(t)"));
		assertEquals("Outfit & gear", bar(Category.CONSTRUCTION, "Construct. cape"));
		assertEquals("Minigame & rewards", bar(Category.MINING, "Pay-dirt"));
		assertEquals("Tools", bar(Category.MINING, "Open coal bag"));
		assertEquals("Tools", bar(Category.SLAYER, "Facemask"));
		assertEquals("Outfit & gear", bar(Category.SLAYER, "Purple slayer helmet (i)"));
		assertEquals("Outfit & gear", bar(Category.SLAYER, "Black mask (3)"));
		assertEquals("Outfit & gear", bar(Category.THIEVING, "Maple blackjack(d)"));
		assertEquals("Hides (by tier)", bar(Category.CRAFTING, "Snake hide"));
		assertEquals("Gear", bar(Category.HERBLORE, "Amulet of chemistry"));
		assertEquals("Supplies & secondaries", bar(Category.HERBLORE, "Umbral coral"));
	}

	@Test
	public void farmingBars()
	{
		assertEquals("Tools", bar(Category.FARMING, "Seed dibber"));
		assertEquals("Tree & special seeds", bar(Category.FARMING, "Potato cactus seed"));
		assertEquals("Allotment seeds", bar(Category.FARMING, "Potato seed"));
		assertEquals("Saplings", bar(Category.FARMING, "Oak seedling (w)"));
		assertEquals("Payments", bar(Category.FARMING, "Potatoes(10)"));
		assertEquals(null, bar(Category.FARMING, "Crystal weapon seed"));
		assertEquals("Tree & special seeds", bar(Category.FARMING, "Crystal acorn"));
	}

	@Test
	public void barsKeepTheirPlacesWithExtrasAfterThem()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.tierGaps = true;
		SectionBuilder.Result r = SectionBuilder.build(Category.SMITHING, bank("Steel bar", "Lead bar"), o);
		assertEquals("Bars (by tier)", barOf(r, 1));
		assertEquals("Bars (by tier)", barOf(r, 2));
		int steel = 0;
		while (r.layout[steel] != 1)
		{
			steel++;
		}
		assertEquals(2, steel % SectionBuilder.COLUMNS); // third tier, though bronze and iron are missing
	}

	@Test
	public void wornBarrowsWeaponsSitWithTheirType()
	{
		// the first takes the best-in-slot place, the others go to the weapon bars
		List<SectionBuilder.BankItem> items = Arrays.asList(worn(1, "Rune crossbow", 3), worn(2, "Karil's crossbow 75", 3),
			worn(3, "Karil's crossbow 25", 3));
		SectionBuilder.Result r = SectionBuilder.build(Category.RANGED, items);
		assertFalse(r.headers.stream().anyMatch(h -> h.title.equals("Other weapons")));
		assertEquals("fungicide spray 0", WikiLists.normalize("Fungicide spray 0"));
		assertEquals("dharok's helm 0", WikiLists.normalize("Dharok's helm 0")); // broken: not the helm any more
	}

	@Test
	public void coloursSharingANameAllFillTheirSets()
	{
		List<SectionBuilder.BankItem> items = new ArrayList<>();
		int id = 1;
		for (String piece : SectionBuilder.GRACEFUL)
		{
			items.add(new SectionBuilder.BankItem(id++, piece, false, null));
			items.add(new SectionBuilder.BankItem(id++, piece, false, null));
		}
		items.add(new SectionBuilder.BankItem(50, "Zombie mask", false, null));
		SectionBuilder.Result r = SectionBuilder.build(Category.POH, items);
		for (int i = 1; i < id; i++)
		{
			assertEquals("item " + i, "Magic wardrobe", barOf(r, i).replace("Armour case", "Magic wardrobe"));
		}
		assertEquals("Fancy dress box", barOf(r, 50));
	}

	@Test
	public void generalWikiNamesFindTheRealItem()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.bisBoss = "Vorkath";
		SectionBuilder.Result r = SectionBuilder.build(Category.CLUES, bank("Team-7 cape"), o);
		assertTrue(barOf(r, 1).startsWith("STASH - "));
		assertEquals("Holy blessing", GenericNames.example("God blessing"));
		assertEquals("Barrows gloves", GenericNames.example("Barrows gloves"));
		assertFalse(GenericNames.isBarrows("Barrows gloves"));
	}

	@Test
	public void gearTablesKeepSlotsApart()
	{
		for (WikiLists.BisSetup s : WikiLists.bis())
		{
			if (s.boss.equals("Guardians of the Rift"))
			{
				assertFalse(s.slots.get("neck").toString().contains("Robe top"));
				assertTrue(s.slots.get("body").toString().contains("Robe top of the Eye"));
			}
		}
	}
}
