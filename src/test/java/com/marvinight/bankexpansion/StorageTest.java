package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StorageTest
{
	private static SectionBuilder.BankItem item(int id, String name, int quantity)
	{
		return new SectionBuilder.BankItem(id, name, null, new HashSet<>(), 0, quantity, true, 0, 0);
	}

	@Test
	public void storedDosesCountInEverySize()
	{
		assertEquals(Map.of(1, 14, 2, 7, 3, 4, 4, 3), Storage.potionItems(14, 4, new int[]{1, 2, 3, 4}));
		assertEquals(Map.of(1, 2, 2, 1), Storage.potionItems(2, 4, new int[]{1, 2, 3, 4}));
	}

	@Test
	public void unfinishedPotionsAreOneItemWhateverSizeTheyAreListedUnder()
	{
		assertEquals(Map.of(9, 25), Storage.potionItems(25, 1, new int[]{9, -1, -1, -1}));
		assertEquals(Map.of(9, 25), Storage.potionItems(25, 1, new int[]{9, 9, 9, 9}));
		assertEquals(Map.of(9, 5), Storage.potionItems(15, 3, new int[]{0, 0, 9, 0}));
	}

	@Test
	public void storedPotionsShowEvenWhenTheirSizeIsntKnown()
	{
		assertEquals(Map.of(9, 25), Storage.potionItems(25, 0, new int[]{9, -1, -1, -1}));
		assertEquals(Map.of(9, 25), Storage.potionItems(25, 0, new int[]{9, 9, 9, 9}));
		assertEquals(Map.of(9, 5), Storage.potionItems(15, 0, new int[]{0, 0, 9, 0}));
	}

	@Test
	public void storedUnfinishedPotionsCountInTheCalculatorAndLinkedTab()
	{
		// Only in potion storage: not in the bank itself
		SectionBuilder.BankItem stored = item(107, "Cadantine potion (unf)", 40);
		stored.inPouch = 40;
		stored.storage = Storage.POTION_STORAGE;
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.calcSkill = "Herblore";
		o.bankedXpSkill = "Herblore";
		for (Category tab : new Category[]{Category.CALCULATOR, Category.BANKED_XP, Category.HERBLORE})
		{
			assertTrue(tab.name(), Storage.POTION_STORAGE.shownIn(tab, Collections.emptyList()));
			SectionBuilder.Result r = SectionBuilder.build(tab, Collections.singletonList(stored), o);
			assertTrue(tab.name(), r.positionOf.containsKey(107));
			if (tab != Category.HERBLORE)
			{
				// 40 super defence
				assertTrue(tab.name(), tab == Category.CALCULATOR ? r.calculator.texts.stream().anyMatch(t -> "Total xp to gain: 6,000".equals(t.right))
					: r.headers.get(0).title.contains("6,000 xp"));
			}
		}
	}

	@Test
	public void everyPotionStorageAmountRefreshesTheTab() throws IllegalAccessException
	{
		int n = 0;
		for (java.lang.reflect.Field f : net.runelite.api.gameval.VarPlayerID.class.getFields())
		{
			assertEquals(f.getName(), f.getName().startsWith("POTIONSTORE_"), Storage.isPotionVarp(f.getInt(null)));
			n += f.getName().startsWith("POTIONSTORE_") ? 1 : 0;
		}
		assertTrue(n > 100);
	}

	@Test
	public void nothingStoredIsNothing()
	{
		assertEquals(Collections.emptyMap(), Storage.potionItems(0, 0, new int[]{1, 2, 3, 4}));
		assertEquals(Collections.emptyMap(), Storage.potionItems(0, 1, new int[]{9, 9, 9, 9}));
	}

	@Test
	public void vaultIsRememberedAsSaved()
	{
		Map<Integer, Integer> vault = Map.of(5295, 120, 5304, 3);
		assertEquals(vault, Storage.decode(Storage.encode(vault)));
		assertEquals(Collections.emptyMap(), Storage.decode(null));
		assertEquals(Collections.emptyMap(), Storage.decode(""));
		assertEquals(Map.of(5, 6), Storage.decode("x:1,5:6,7,8:0"));
	}

	@Test
	public void onlyTheRightTabsCountStoredItems()
	{
		List<String> none = Collections.emptyList();
		assertTrue(Storage.SEED_VAULT.shownIn(Category.FARMING, none));
		assertTrue(Storage.SEED_VAULT.shownIn(Category.HERBLORE, none));
		assertFalse(Storage.SEED_VAULT.shownIn(Category.POTIONS, none));
		assertTrue(Storage.POTION_STORAGE.shownIn(Category.HERBLORE, none));
		assertFalse(Storage.POTION_STORAGE.shownIn(Category.FARMING, none));
		assertTrue(Storage.POTION_STORAGE.shownIn(Category.FAVOURITES, Arrays.asList("I|Coins", "R|HERBLORE|Prayer potion")));
		assertFalse(Storage.POTION_STORAGE.shownIn(Category.FAVOURITES, Arrays.asList("R|FARMING|Ranarr", "I|HERBLORE|x")));
	}

	@Test
	public void herbloreCountsStoredUnfinishedPotions()
	{
		// 4 unfinished potions banked and 25 stored come in as one item of 29
		List<SectionBuilder.BankItem> bank = new ArrayList<>(Arrays.asList(item(1, "Snape grass", 100), item(2, "Ranarr potion (unf)", 29)));
		SectionBuilder.Result r = SectionBuilder.build(Category.HERBLORE, bank);
		assertTrue(r.labels.stream().anyMatch(l -> "Prayer potion".equals(l.text) && "can make 29".equals(l.note)));
	}

	@Test
	public void ourOwnMarkersFitTheCornerOfAnItem()
	{
		assertEquals(16, Storage.SEED_VAULT.icon.getWidth());
		assertEquals(15, Storage.SEED_VAULT.icon.getHeight());
		assertEquals(11, Storage.HOUSE.icon.getWidth()); // smaller: a house tab has one on nearly every item
		assertEquals(10, Storage.HOUSE.icon.getHeight());
	}

	@Test
	public void houseCountsWhereItemsAreLookedUpButNotWhereTheyAreSoldOrFiled()
	{
		List<String> none = Collections.emptyList();
		for (Category tab : new Category[]{Category.POH, Category.MELEE, Category.BIS, Category.CLUES, Category.COSMETIC, Category.AGILITY})
		{
			assertTrue(tab.name(), Storage.HOUSE.shownIn(tab, none));
		}
		for (Category tab : new Category[]{Category.ALCH, Category.VALUABLE, Category.PLACEHOLDERS, Category.BANKED_XP, Category.CALCULATOR})
		{
			assertFalse(tab.name(), Storage.HOUSE.shownIn(tab, none));
		}
		assertTrue(Storage.HOUSE.shownIn(Category.FAVOURITES, Collections.singletonList("I|Graceful hood")));
	}

	@Test
	public void menagerieBitsAreReadAsTheGameDoes()
	{
		assertEquals(Collections.emptyList(), Storage.menageriePets(new int[]{0, 0, 0}));
		assertEquals(Arrays.asList(0, 31, 32, 62, 63), Storage.menageriePets(new int[]{0x80000001, 0x40000001, 1}));
		assertEquals(Collections.emptyList(), Storage.menageriePets(new int[]{0, 0x80000000, 0x80000000}));
	}

	private static final int CASE = 3290;
	private static final int RACK = 3292;
	private static final int CHEST = 3294;
	private static final Map<Integer, Integer> BOX_OF = Map.of(1, CASE, 2, CASE, 3, RACK, 4, CHEST);

	@Test
	public void onlyTheOpenBoxIsRemembered()
	{
		assertEquals(Map.of(CASE, Map.of(1, 1, 2, 1)), CostumeRoom.seen(Map.of(1, 1, 2, 1), BOX_OF, CASE));
		assertEquals(Map.of(CASE, Map.of()), CostumeRoom.seen(Map.of(), BOX_OF, CASE)); // took the last one out
		assertEquals(Map.of(), CostumeRoom.seen(Map.of(), BOX_OF, null)); // window closed: nothing learnt
	}

	@Test
	public void boxesListedTogetherAreKeptApart()
	{
		assertEquals(Map.of(CASE, Map.of(1, 1), RACK, Map.of(3, 2), CHEST, Map.of()),
			CostumeRoom.seen(Map.of(1, 1, 3, 2), BOX_OF, CHEST));
	}

	@Test
	public void aTitleOneStepBehindDoesNotEmptyTheLastBox()
	{
		assertEquals(Map.of(RACK, Map.of(3, 1)), CostumeRoom.seen(Map.of(3, 1), BOX_OF, CASE));
	}

	@Test
	public void anItemTheGameDoesNotListAnywhereGoesWithTheOpenBox()
	{
		assertEquals(Map.of(RACK, Map.of(3, 1, 99, 1)), CostumeRoom.seen(Map.of(3, 1, 99, 1), BOX_OF, RACK));
		assertEquals(Map.of(), CostumeRoom.seen(Map.of(99, 1), BOX_OF, null));
	}

	@Test
	public void toolStoresHandOutTheirOwnTools()
	{
		assertEquals(Collections.emptySet(), ToolStore.parse(null));
		assertEquals(Collections.emptySet(), ToolStore.parse(""));
		assertEquals(java.util.Set.of(6786, 6790), ToolStore.parse("6786,6790,1,x"));
		Map<Integer, Integer> tools = ToolStore.tools(ToolStore.parse("6787,6790"));
		assertEquals(9, tools.size()); // four and six, the spade in both
		assertEquals((Integer) 1, tools.get(952));
		assertFalse(tools.containsKey(2347)); // the hammer is in the first one
	}

	@Test
	public void everyToolOfTheToolStoreBarIsHandedOutBySomeStore()
	{
		int listed = WikiLists.storage().get("Tool store").stream().mapToInt(set -> set.pieces.size()).sum();
		int handedOut = 0;
		for (int store = 6786; store <= 6790; store++)
		{
			handedOut += ToolStore.tools(java.util.Set.of(store)).size();
		}
		assertEquals(listed, handedOut);
	}

	private static SectionBuilder.BankItem worn(int id, String name, int slot)
	{
		return new SectionBuilder.BankItem(id, name, net.runelite.client.game.ItemEquipmentStats.builder().slot(slot).build(),
			new HashSet<>(), 0, 1, false, 0, 0);
	}

	private static int[] row(SectionBuilder.Result r, int row)
	{
		return Arrays.copyOfRange(r.layout, row * 8, row * 8 + 8);
	}

	@Test
	public void costumeRoomOutfitsGetRowsOfTheirOwnThenSmallSetsThenSinglePieces()
	{
		SectionBuilder.Result r = SectionBuilder.build(Category.POH, Arrays.asList(
			item(1, "Bomber cap", 1), item(2, "Bomber jacket", 1), item(3, "Fedora", 1), item(4, "Rock-shell boots", 1),
			// the wiki lists the cape before the gloves and boots
			worn(10, "Graceful hood", 0), worn(11, "Graceful top", 4), worn(12, "Graceful legs", 7),
			worn(13, "Graceful cape", 1), worn(14, "Graceful gloves", 9), worn(15, "Graceful boots", 10),
			item(20, "Vyre noble top", 1), item(21, "Vyre noble legs", 1), item(22, "Vyre noble shoes", 1),
			item(23, "Graahk headdress", 1), item(24, "Graahk top", 1), item(25, "Graahk legs", 1),
			item(30, "Angler hat", 1), item(31, "Angler top", 1), item(32, "Angler waders", 1), item(33, "Angler boots", 1),
			item(40, "Desert camo top", 1), item(41, "Desert camo legs", 1)));
		assertEquals("Armour case", r.headers.get(0).title);
		org.junit.Assert.assertArrayEquals(new int[]{30, 31, 32, 33, -1, -1, -1, -1}, row(r, 1));
		org.junit.Assert.assertArrayEquals(new int[]{23, 24, 25, -1, 20, 21, 22, -1}, row(r, 2));
		org.junit.Assert.assertArrayEquals(new int[]{1, 2, -1, 40, 41, -1, -1, -1}, row(r, 3));
		org.junit.Assert.assertArrayEquals(new int[]{3, 4, -1, -1, -1, -1, -1, -1}, row(r, 4));
		assertEquals("Magic wardrobe", r.headers.get(1).title);
		org.junit.Assert.assertArrayEquals(new int[]{10, 11, 12, 14, 15, 13, -1, -1}, row(r, 6));
	}
}
