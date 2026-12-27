package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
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
		assertTrue(Storage.SEED_VAULT.shownIn(Category.HERBLORE_BETA, none));
		assertFalse(Storage.SEED_VAULT.shownIn(Category.POTIONS, none));
		assertTrue(Storage.POTION_STORAGE.shownIn(Category.HERBLORE_BETA, none));
		assertFalse(Storage.POTION_STORAGE.shownIn(Category.HERBLORE, none)); // the fallback stays as it was
		assertTrue(Storage.POTION_STORAGE.shownIn(Category.FAVOURITES, Arrays.asList("I|Coins", "R|HERBLORE_BETA|Prayer potion")));
		assertFalse(Storage.POTION_STORAGE.shownIn(Category.FAVOURITES, Arrays.asList("R|HERBLORE|Prayer potion", "I|HERBLORE_BETA|x")));
	}

	@Test
	public void betaTabCountsStoredUnfinishedPotions()
	{
		// 4 unfinished potions banked and 25 stored come in as one item of 29
		List<SectionBuilder.BankItem> bank = new ArrayList<>(Arrays.asList(item(1, "Snape grass", 100), item(2, "Ranarr potion (unf)", 29)));
		SectionBuilder.Result r = SectionBuilder.build(Category.HERBLORE_BETA, bank);
		assertTrue(r.labels.stream().anyMatch(l -> "Prayer potion".equals(l.text) && "can make 29".equals(l.note)));
	}

	@Test
	public void betaTabLooksLikeHerbloreAndSharesItsSettings()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Snape grass", 100), item(2, "Ranarr potion (unf)", 9),
			item(3, "Guam seed", 5), item(4, "Eye of newt", 6));
		assertArrayEquals(SectionBuilder.build(Category.HERBLORE, bank).layout, SectionBuilder.build(Category.HERBLORE_BETA, bank).layout);
		assertEquals(Bars.keys(Category.HERBLORE), Bars.keys(Category.HERBLORE_BETA));
		assertEquals(Category.HERBLORE.tag(), Category.HERBLORE_BETA.tag());
		assertEquals("tab_herblore_beta", Category.HERBLORE_BETA.configKey());
		assertFalse(Bars.offByDefault(Category.HERBLORE_BETA));
	}
}
