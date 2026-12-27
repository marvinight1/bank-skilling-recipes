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
	public void nothingStoredIsNothing()
	{
		assertEquals(Collections.emptyMap(), Storage.potionItems(0, 0, new int[]{1, 2, 3, 4}));
		assertEquals(Collections.emptyMap(), Storage.potionItems(5, 0, new int[]{1, 2, 3, 4}));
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
		for (Storage storage : new Storage[]{Storage.SEED_VAULT, Storage.HOUSE})
		{
			assertEquals(16, storage.icon.getWidth());
			assertEquals(15, storage.icon.getHeight());
		}
	}

	@Test
	public void houseCountsWhereItemsAreLookedUpButNotWhereTheyAreSoldOrFiled()
	{
		List<String> none = Collections.emptyList();
		for (Category tab : new Category[]{Category.POH, Category.MELEE, Category.BIS, Category.CLUES, Category.COSMETIC, Category.AGILITY})
		{
			assertTrue(tab.name(), Storage.HOUSE.shownIn(tab, none));
		}
		for (Category tab : new Category[]{Category.ALCH, Category.VALUABLE, Category.PLACEHOLDERS, Category.BANKED_XP})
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
}
