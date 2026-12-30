package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import net.runelite.client.game.ItemEquipmentStats;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class SectionBuilderTest
{
	private static SectionBuilder.BankItem item(int id, String name)
	{
		return new SectionBuilder.BankItem(id, name, false, null);
	}

	private static SectionBuilder.BankItem potion(int id, String name)
	{
		return new SectionBuilder.BankItem(id, name, true, null);
	}

	private static SectionBuilder.BankItem gear(int id, String name, int slot, int amagic, int arange, int aslash, int str)
	{
		ItemEquipmentStats s = ItemEquipmentStats.builder().slot(slot).amagic(amagic).arange(arange).aslash(aslash).str(str).build();
		return new SectionBuilder.BankItem(id, name, false, s);
	}

	private static int[] row(SectionBuilder.Result r, int row)
	{
		return Arrays.copyOfRange(r.layout, row * 8, row * 8 + 8);
	}

	@Test
	public void potionsAreDoseColumnsFourToOne()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			potion(11, "Prayer potion(1)"), potion(14, "Prayer potion(4)"), potion(13, "Prayer potion(3)"),
			potion(23, "Super attack(3)"), item(99, "Ring of dueling(8)"), potion(31, "Stamina potion(2)"));
		SectionBuilder.Result r = SectionBuilder.build(Category.POTIONS, bank);

		// Combat bar, Super attack row, Restore bar, Prayer row, Other bar, Stamina row
		assertEquals(Arrays.asList("Combat", "Prayer & restore", "Skilling & other"),
			titles(r));
		assertArrayEquals(new int[]{-1, 23, -1, -1, -1, -1, -1, -1}, row(r, 1));
		assertArrayEquals(new int[]{14, 13, -1, 11, -1, -1, -1, -1}, row(r, 3));
		assertArrayEquals(new int[]{-1, -1, 31, -1, -1, -1, -1, -1}, row(r, 5));
	}

	@Test
	public void herbloreLinesUpEachHerb()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			item(1, "Ranarr seed"), item(2, "Grimy ranarr weed"), item(3, "Ranarr weed"), item(4, "Ranarr potion (unf)"),
			item(5, "Snape grass"), potion(6, "Prayer potion(3)"), item(7, "White berries"), item(8, "Vial of water"));
		SectionBuilder.Result r = SectionBuilder.build(Category.HERBLORE, bank);

		// ranarr recipes in level order: defence potion (30) first, then prayer potion (38)
		assertArrayEquals(new int[]{1, 2, 3, 4, 7, -1, -1, -1}, row(r, 1)); // defence potion: missing, a ghost
		assertArrayEquals(new int[]{-1, -1, -1, -1, 5, 6, -1, -1}, row(r, 2)); // prayer potion
		// ...with the whole ranarr chain again, as copies: seed, grimy, clean, unf
		for (int c = 0; c < 4; c++)
		{
			assertEquals(Integer.valueOf(c + 1), r.duplicates.get(2 * 8 + c));
		}
		assertEquals("Defence potion", r.labels.get(0).text);
		assertEquals("Prayer potion", r.labels.get(1).text);
		assertEquals(true, r.ghosts.stream().anyMatch(g -> g.position == 1 * 8 + 5 && g.name.equals("Defence potion(3)")));
		assertEquals(true, titles(r).contains("Supplies & secondaries"));
		// white berries are shared with super defence: that row shows too, with a copy of the berries
		// (snape grass likewise brings in the fishing potion row)
		int superDef = r.labels.stream().filter(l -> l.text.equals("Super defence")).findFirst().get().row;
		assertEquals(Integer.valueOf(7), r.duplicates.get(superDef * 8 + 4));
		assertEquals(true, r.labels.stream().anyMatch(l -> l.text.equals("Fishing potion")));
	}

	@Test
	public void gearSortsByStyleThenSlotBestFirst()
	{
		List<SectionBuilder.BankItem> bank = new ArrayList<>(Arrays.asList(
			gear(1, "Mystic hat", 0, 4, -2, 0, 0),
			gear(2, "Ahrim's hood", 0, 6, -2, 0, 0),
			new SectionBuilder.BankItem(3, "Rune platebody", false, ItemEquipmentStats.builder().slot(4).amagic(-30).arange(-10).dstab(82).dslash(80).dcrush(72).drange(80).build()),
			gear(4, "Amulet of glory", 2, 10, 10, 10, 6),
			gear(5, "Black d'hide body", 4, -15, 30, 0, 0),
			gear(6, "Graceful hood", 0, 0, 0, 0, 0)));
		// Magic: best-in-slot set in equipment order (head is column 0), then the other hat as a further option
		SectionBuilder.Result magic = SectionBuilder.build(Category.MAGIC, bank);
		assertEquals(Arrays.asList("Best in slot - attack", "More options (by slot)"), titles(magic));
		assertArrayEquals(new int[]{2, -1, -1, -1, -1, -1, -1, -1}, row(magic, 1)); // Ahrim's beats mystic
		assertArrayEquals(new int[]{1, -1, -1, -1, -1, -1, -1, -1}, row(magic, 4));

		// Melee: glory in the neck column (2) of the attack set; rune platebody in the body column (6) of the defence set
		SectionBuilder.Result melee = SectionBuilder.build(Category.MELEE, bank);
		assertEquals(Arrays.asList("Best in slot - attack", "Best in slot - defence"), titles(melee));
		assertArrayEquals(new int[]{-1, -1, 4, -1, -1, -1, -1, -1}, row(melee, 1));
		assertArrayEquals(new int[]{-1, -1, -1, -1, -1, -1, 3, -1}, row(melee, 4));

		SectionBuilder.Result ranged = SectionBuilder.build(Category.RANGED, bank);
		assertArrayEquals(new int[]{-1, -1, -1, -1, -1, -1, 5, -1}, row(ranged, 1)); // d'hide in the body column
	}

	@Test
	public void placeholdersStayVisibleAndMissingItemsAreGaps()
	{
		// id 106 is a placeholder (empty) for a 4-dose prayer potion; the bank lists it like any other item
		List<SectionBuilder.BankItem> bank = Arrays.asList(potion(106, "Prayer potion(4)"), potion(102, "Prayer potion(2)"));
		SectionBuilder.Result r = SectionBuilder.build(Category.POTIONS, bank);
		assertArrayEquals(new int[]{106, -1, 102, -1, -1, -1, -1, -1}, row(r, 1));
	}

	@Test
	public void jewelleryChargesHighestFirstWithUnchargedLast()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			gear(1, "Ring of dueling(8)", 12, 0, 0, 0, 0), gear(2, "Ring of dueling(3)", 12, 0, 0, 0, 0),
			gear(10, "Amulet of glory(4)", 2, 10, 10, 10, 6), gear(11, "Amulet of glory", 2, 10, 10, 10, 6),
			gear(20, "Amulet of strength", 2, 0, 0, 0, 10), gear(30, "Berserker ring", 12, 0, 0, 0, 4),
			gear(40, "Regen bracelet", 9, 8, 8, 8, 0), gear(50, "Rune gloves", 9, 0, 0, 8, 8));
		SectionBuilder.Result r = SectionBuilder.build(Category.JEWELLERY, bank);
		// strength amulet, glory, dueling ring and regen bracelet sit in the creation rows; berserker ring doesn't
		assertEquals(Arrays.asList("Jewellery:  uncut - gem - made - strung - enchanted", "Other rings"), titles(r));
		assertEquals(false, r.itemIds.contains(2)); // charged jewellery is in Teleports

		SectionBuilder.Result t = SectionBuilder.build(Category.TELEPORTS, bank);
		assertEquals(true, titles(t).contains("Teleport jewellery (by charges)"));
		assertEquals(0, t.positionOf.get(10) % 8); // glory: charges highest first, (4) in column 0
		assertEquals(4, t.positionOf.get(11) % 8); // then the uncharged one
		assertEquals(0, t.positionOf.get(1) % 8); // dueling (8) in column 0
		assertEquals(5, t.positionOf.get(2) % 8); // (3) in column 5
	}

	@Test
	public void defenceOnlyMagicShieldIsMagic()
	{
		ItemEquipmentStats elemental = ItemEquipmentStats.builder().slot(5).dmagic(6).build();
		ItemEquipmentStats partyHat = ItemEquipmentStats.builder().slot(0).build();
		assertEquals(SectionBuilder.Style.MAGIC, SectionBuilder.styleOf(elemental));
		assertEquals(true, SectionBuilder.isCosmetic(partyHat));
		assertEquals(false, SectionBuilder.isCosmetic(elemental));
	}

	@Test
	public void gearShowsBestPerSlotRestUnderLowerTier()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			gear(1, "Rune scimitar", 3, 0, 0, 45, 44), gear(2, "Dragon scimitar", 3, 0, 0, 67, 66),
			gear(3, "Iron scimitar", 3, 0, 0, 10, 9), gear(4, "Party hat", 0, 0, 0, 0, 0));
		SectionBuilder.Result r = SectionBuilder.build(Category.MELEE, bank, 1);
		assertEquals("Best in slot - attack", titles(r).get(0));
		assertArrayEquals(new int[]{-1, -1, -1, -1, 2, -1, -1, -1}, row(r, 1)); // dragon scimitar in the weapon column
		// the other scimitars go in their weapon-type bar, best first (no type data needed: "Other weapons" if unknown)
		assertEquals(true, titles(r).contains("Scimitars & slash swords") || titles(r).contains("Other weapons"));
		SectionBuilder.Result c = SectionBuilder.build(Category.COSMETIC, bank);
		assertEquals(Arrays.asList("Head"), titles(c));
	}

	private static SectionBuilder.BankItem with(int id, String name, ItemEquipmentStats stats, double weight, String... actions)
	{
		return new SectionBuilder.BankItem(id, name, stats, new HashSet<>(Arrays.asList(actions)), weight);
	}

	@Test
	public void defencePrayerWeightAmmo()
	{
		ItemEquipmentStats rune = ItemEquipmentStats.builder().slot(4).amagic(-30).arange(-15).dstab(82).dslash(80).dcrush(72).dmagic(-6).drange(80).build();
		ItemEquipmentStats iron = ItemEquipmentStats.builder().slot(4).dstab(21).dslash(20).dcrush(12).build();
		ItemEquipmentStats proselyte = ItemEquipmentStats.builder().slot(4).dstab(30).prayer(8).build();
		ItemEquipmentStats graceful = ItemEquipmentStats.builder().slot(1).build();
		ItemEquipmentStats rune_arrow = ItemEquipmentStats.builder().slot(13).rstr(49).build();
		ItemEquipmentStats bronze_arrow = ItemEquipmentStats.builder().slot(13).rstr(7).build();
		ItemEquipmentStats dart = ItemEquipmentStats.builder().slot(3).arange(18).rstr(20).build();
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			with(1, "Iron platebody", iron, 9), with(2, "Rune platebody", rune, 9), with(3, "Proselyte hauberk", proselyte, 8),
			with(4, "Graceful cape", graceful, -4), with(5, "Dragon bones", null, 3, "Bury"),
			with(6, "Bronze arrow", bronze_arrow, 0), with(7, "Rune arrow", rune_arrow, 0), with(8, "Rune dart", dart, 0));

		// No melee attack bonuses here, so the melee tab starts with the defence set: rune platebody in the body column
		SectionBuilder.Result melee = SectionBuilder.build(Category.MELEE, bank, 4);
		assertEquals(Arrays.asList("Best in slot - defence"), titles(melee));
		assertArrayEquals(new int[]{-1, -1, -1, -1, -1, -1, 2, -1}, row(melee, 1));

		SectionBuilder.Result pray = SectionBuilder.build(Category.PRAYER, bank);
		assertEquals(Arrays.asList("Body", "Bones & ashes"), titles(pray));

		SectionBuilder.Result weight = SectionBuilder.build(Category.WEIGHT, bank);
		assertEquals(Arrays.asList("Cape"), titles(weight));

		SectionBuilder.Result ammo = SectionBuilder.build(Category.AMMO, bank);
		assertEquals(Arrays.asList("Arrows", "Darts & thrown"), titles(ammo));
		assertArrayEquals(new int[]{7, 6, -1, -1, -1, -1, -1, -1}, row(ammo, 1));
	}

	@Test
	public void runesFoodTeleportsFarming()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			item(1, "Air rune"), item(2, "Law rune"), item(3, "Rune pouch"), item(4, "Rune essence"),
			with(5, "Shark", null, 0, "Eat"), with(6, "Varrock teleport", null, 0, "Break"),
			with(11, "Nardah teleport", null, 0, "Read"), with(12, "Ectophial", null, 0, "Empty"),
			with(13, "Ring of dueling(8)", ItemEquipmentStats.builder().slot(12).build(), 0, "Rub"),
			item(7, "Ranarr seed"), item(8, "Ultracompost"), item(9, "Rake"), item(10, "Oak sapling"));
		assertEquals(Arrays.asList("Elemental & combination runes", "Catalytic runes", "Rune pouches"),
			titles(SectionBuilder.build(Category.RUNES, bank)));
		assertEquals(Arrays.asList("Food - most healing first"), titles(SectionBuilder.build(Category.FOOD, bank)));
		SectionBuilder.Result tele = SectionBuilder.build(Category.TELEPORTS, bank);
		assertEquals(Arrays.asList("Tablets - standard spellbook", "Teleport jewellery (by charges)", "Teleport scrolls",
			"Other teleports"), titles(tele));
		assertArrayEquals(new int[]{6, -1, -1, -1, -1, -1, -1, -1}, row(tele, 1));
		assertArrayEquals(new int[]{13, -1, -1, -1, -1, -1, -1, -1}, row(tele, 3)); // dueling (8) first
		assertArrayEquals(new int[]{11, -1, -1, -1, -1, -1, -1, -1}, row(tele, 5));
		assertArrayEquals(new int[]{12, -1, -1, -1, -1, -1, -1, -1}, row(tele, 7));
		assertEquals(Arrays.asList("Herb seeds", "Saplings", "Compost", "Tools"), titles(SectionBuilder.build(Category.FARMING, bank)));
	}

	@Test
	public void skillingOutfitsAreNotCosmetic()
	{
		ItemEquipmentStats none = ItemEquipmentStats.builder().slot(0).build();
		List<SectionBuilder.BankItem> bank = Arrays.asList(with(1, "Angler hat", none, 0), with(2, "Party hat", none, 0),
			with(3, "Graceful hood", none, -3));
		assertEquals(Arrays.asList("Head"), titles(SectionBuilder.build(Category.COSMETIC, bank)));
		assertArrayEquals(new int[]{2, -1, -1, -1, -1, -1, -1, -1}, row(SectionBuilder.build(Category.COSMETIC, bank), 1));
		// Each skill tab starts with its outfit pieces in one row
		SectionBuilder.Result fishing = SectionBuilder.build(Category.FISHING, bank);
		assertEquals("Outfit & gear", fishing.headers.get(0).title);
		assertArrayEquals(new int[]{1, 3, -1, -1, -1, -1, -1, -1}, row(fishing, 1)); // angler hat, then graceful
	}

	@Test
	public void bossBisShowsOwnedItemsBestFirst()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Crystal helm"), item(2, "Masori mask"),
			item(3, "Salve amulet(ei)"), item(4, "Dragon bones"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.bisBoss = "Vorkath";
		SectionBuilder.Result r = SectionBuilder.build(Category.BIS, bank, o);
		assertEquals("Ranged (crossbow)", r.headers.get(0).title);
		assertArrayEquals(new int[]{2, 1, -1, -1, -1, -1, -1, -1}, row(r, 1)); // masori (tier 2) before crystal (tier 3)
		assertArrayEquals(new int[]{3, -1, -1, -1, -1, -1, -1, -1}, row(r, 2)); // neck
		assertEquals(true, WikiLists.bosses().size() > 100);
	}

	@Test
	public void pohStorageMoneyAndPlaceholders()
	{
		ItemEquipmentStats none = ItemEquipmentStats.builder().slot(0).build();
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			new SectionBuilder.BankItem(1, "Angler hat", none, new HashSet<>(), 0, 1, false, 0, 0),
			new SectionBuilder.BankItem(2, "Angler top", none, new HashSet<>(), 0, 1, false, 0, 0),
			new SectionBuilder.BankItem(3, "Rune platelegs", null, new HashSet<>(), 0, 10, true, 37000, 38400),
			new SectionBuilder.BankItem(4, "Shark", null, new HashSet<>(), 0, 0, true, 900, 0));
		SectionBuilder.Result poh = SectionBuilder.build(Category.POH, bank);
		assertEquals("Armour case", poh.headers.get(0).title);
		assertArrayEquals(new int[]{1, 2, -1, -1, -1, -1, -1, -1}, row(poh, 1)); // one row per set

		SectionBuilder.Options o = new SectionBuilder.Options();
		o.natureRunePrice = 100;
		assertArrayEquals(new int[]{3, -1, -1, -1, -1, -1, -1, -1}, row(SectionBuilder.build(Category.ALCH, bank, o), 1));
		assertArrayEquals(new int[]{4, -1, -1, -1, -1, -1, -1, -1}, row(SectionBuilder.build(Category.PLACEHOLDERS, bank), 1));
		assertEquals(Arrays.asList("Other untradeables"), titles(SectionBuilder.build(Category.UNTRADEABLE,
			Arrays.asList(new SectionBuilder.BankItem(9, "Book", null, new HashSet<>(), 0, 1, false, 0, 0)))));
	}

	@Test
	public void jewelleryUnenchantedFirstAndFoodByHeal()
	{
		ItemEquipmentStats ring = ItemEquipmentStats.builder().slot(12).build();
		List<SectionBuilder.BankItem> jewels = Arrays.asList(with(1, "Sapphire ring", ring, 0), with(2, "Ring of recoil", ring, 0),
			with(3, "Diamond ring", ring, 0));
		SectionBuilder.Result j = SectionBuilder.build(Category.JEWELLERY, jewels);
		assertEquals("Jewellery:  uncut - gem - made - strung - enchanted", j.headers.get(0).title);
		assertArrayEquals(new int[]{-1, -1, 1, -1, 2, -1, -1, -1}, row(j, 1)); // sapphire ring (Made) -> ring of recoil
		assertEquals(true, j.notApplicable.contains(1 * 8 + 3)); // rings aren't strung: dash, not a gap
		assertArrayEquals(new int[]{-1, -1, 3, -1, -1, -1, -1, -1}, row(j, 2)); // diamond (higher tier) below

		SectionBuilder.BankItem shrimp = with(10, "Shrimps", null, 0, "Eat");
		SectionBuilder.BankItem shark = with(11, "Shark", null, 0, "Eat");
		shrimp.heal = 3;
		shark.heal = 20;
		assertArrayEquals(new int[]{11, 10, -1, -1, -1, -1, -1, -1}, row(SectionBuilder.build(Category.FOOD, Arrays.asList(shrimp, shark)), 1));
	}

	@Test
	public void smithingRecipeRows()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Copper ore"), item(2, "Tin ore"), item(3, "Bronze bar"),
			item(4, "Hammer"));
		SectionBuilder.Result r = SectionBuilder.build(Category.SMITHING, bank);
		assertEquals(true, titles(r).contains("Tools"));
		// ores and bars in their tier rows (fixed columns: copper 0, tin 1; bronze bar 0)
		assertEquals(Arrays.asList("Tools", "Ores (by tier)", "Bars (by tier)"), titles(r));
		assertArrayEquals(new int[]{1, 2, -1, -1, -1, -1, -1, -1}, row(r, 3));
		assertArrayEquals(new int[]{3, -1, -1, -1, -1, -1, -1, -1}, row(r, 5));
	}

	@Test
	public void specWeaponsAndWeaponTypes()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			gear(1, "Abyssal whip", 3, 0, 0, 82, 82), gear(2, "Dragon dagger(p++)", 3, 0, 0, 40, 40),
			gear(3, "Rune scimitar", 3, 0, 0, 45, 44), gear(4, "Granite maul", 3, 0, 0, 79, 79));
		SectionBuilder.Result r = SectionBuilder.build(Category.MELEE, bank, 5);
		// whip is best in slot; dragon dagger (p++) and granite maul are spec weapons; rune scimitar by type
		assertEquals(Arrays.asList("Best in slot - attack", "Special attack weapons", "Scimitars & slash swords"), titles(r));
		assertArrayEquals(new int[]{4, 2, -1, -1, -1, -1, -1, -1}, row(r, 4));
	}

	@Test
	public void cookingPacksRawNextToCooked()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Raw shark"), item(2, "Shark"), item(3, "Raw lobster"),
			item(4, "Lobster"));
		SectionBuilder.Result r = SectionBuilder.build(Category.COOKING, bank);
		assertArrayEquals(new int[]{3, 4, 1, 2, -1, -1, -1, -1}, row(r, 1)); // lobster (lvl 40) before shark (lvl 80)
	}

	@Test
	public void constructionPlanksByTier()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Mahogany plank"), item(2, "Plank"), item(3, "Teak plank"));
		SectionBuilder.Result r = SectionBuilder.build(Category.CONSTRUCTION, bank);
		assertEquals("Planks (by tier)", r.headers.get(0).title);
		assertArrayEquals(new int[]{2, 3, 1, -1, -1, -1, -1, -1}, row(r, 1)); // packed: plank, teak, mahogany
		SectionBuilder.Options gaps = new SectionBuilder.Options();
		gaps.tierGaps = true; // "Tier rows: keep fixed positions"
		assertArrayEquals(new int[]{2, -1, 3, 1, -1, -1, -1, -1}, row(SectionBuilder.build(Category.CONSTRUCTION, bank, gaps), 1));
	}

	@Test
	public void craftingKeepsOtherSkillsMaterialsOut()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Oak logs"), item(2, "Plank"), item(3, "Bear fur"),
			item(4, "Gold bar"), item(5, "Clockwork"));
		SectionBuilder.Result r = SectionBuilder.build(Category.CRAFTING, bank);
		assertEquals(false, r.itemIds.contains(1)); // logs: Woodcutting/Fletching
		assertEquals(false, r.itemIds.contains(2)); // planks: Construction
		assertEquals(true, r.itemIds.contains(3));  // furs row
		assertEquals(true, r.itemIds.contains(4));  // jewellery bars row
	}

	@Test
	public void listedToolsShowEvenIfQuestItems()
	{
		SectionBuilder.BankItem saw = new SectionBuilder.BankItem(1, "Crystal saw", null, java.util.Collections.emptySet(), 0,
			1, false, 0, 0);
		SectionBuilder.Result con = SectionBuilder.build(Category.CONSTRUCTION, Arrays.asList(saw, item(2, "Saw")));
		assertEquals(true, con.itemIds.contains(1));
		SectionBuilder.Result fl = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(3, "Log basket"), item(4, "Knife")));
		assertEquals(true, fl.itemIds.contains(3));
	}

	@Test
	public void jewelleryCreationRows()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Uncut sapphire"), item(2, "Sapphire"),
			item(3, "Sapphire ring"), item(4, "Ring of recoil"), item(5, "Sapphire amulet (u)"), item(6, "Gold bar"));
		SectionBuilder.Result r = SectionBuilder.build(Category.JEWELLERY, bank);
		assertEquals("Jewellery:  uncut - gem - made - strung - enchanted", r.headers.get(0).title);
		int row = r.positionOf.get(1) / 8;
		assertEquals(row * 8, (int) r.positionOf.get(1));
		assertEquals(row * 8 + 1, (int) r.positionOf.get(2));
		assertEquals(row * 8 + 2, (int) r.positionOf.get(3)); // the ring under "Made"
		assertEquals(row * 8 + 4, (int) r.positionOf.get(4));
		assertEquals((row + 1) * 8 + 2, (int) r.positionOf.get(5));
		assertEquals(true, r.ghosts.stream().anyMatch(g -> g.name.equals("Amulet of magic") && g.position == (row + 1) * 8 + 4));
		assertEquals(true, r.labels.stream().anyMatch(l -> l.text.equals("Ring of recoil")));
		assertEquals(true, titles(r).contains("Jewellery supplies"));
	}

	@Test
	public void minigameTab()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Knife"), item(2, "Graceful top"), item(3, "Oak logs"),
			item(4, "Varrock teleport (tablet)"), item(5, "Steel bar"), item(6, "Plank sack"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.minigame = "Vale Totems";
		SectionBuilder.Result r = SectionBuilder.build(Category.MINIGAMES, bank, o);
		assertEquals(true, r.itemIds.contains(2)); // graceful
		assertEquals(true, r.itemIds.contains(1));
		o.minigame = "Mahogany Homes";
		r = SectionBuilder.build(Category.MINIGAMES, bank, o);
		assertEquals(false, r.itemIds.contains(4)); // no teleports
		assertEquals(true, r.itemIds.contains(6));
		// skill tabs no longer have minigame bars
		assertEquals(false, titles(SectionBuilder.build(Category.FLETCHING, bank)).contains("Vale Totems"));
	}

	@Test
	public void hiddenBarsDisappearWithTheirItems()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Knife"), item(2, "Graceful top"), item(3, "Oak logs"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.hiddenBars.add("bar_fletching_tools");
		SectionBuilder.Result r = SectionBuilder.build(Category.FLETCHING, bank, o);
		assertEquals(false, titles(r).contains("Tools"));
		assertEquals(false, r.itemIds.contains(1)); // knife: not moved to another bar
		assertEquals(true, r.itemIds.contains(3));
		assertEquals("bar_melee_weapontypebars", Bars.keyFor(Category.MELEE, "Whips"));
		assertEquals("bar_jewellery_otherjewellery", Bars.keyFor(Category.JEWELLERY, "Other rings"));
		assertEquals("bar_jewellery_otherunenchanted", Bars.keyFor(Category.JEWELLERY, "Other unenchanted"));
	}

	private static SectionBuilder.BankItem qty(int id, String name, int quantity)
	{
		return new SectionBuilder.BankItem(id, name, null, new HashSet<>(), 0, quantity, true, 0, 0);
	}

	@Test
	public void suppliesOrderAndFood()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(potion(1, "Attack potion(4)"), potion(2, "Strength potion(4)"),
			with(3, "Shark", null, 0, "Eat"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.rowOrder = Arrays.asList("Strength potion");
		SectionBuilder.Result r = SectionBuilder.build(Category.POTIONS, bank, o);
		assertEquals(true, r.positionOf.get(2) < r.positionOf.get(1)); // moved up by the user
		assertEquals("Strength potion", r.sortKeys.get(r.positionOf.get(2) / 8));
		assertEquals(true, r.itemIds.contains(3)); // food is in Supplies
	}

	@Test
	public void canMakeHighlights()
	{
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(qty(1, "Marrentill", 7),
			qty(2, "Marrentill potion (unf)", 11), qty(3, "Unicorn horn dust", 31), qty(4, "Antipoison(3)", 2)),
			new SectionBuilder.Options());
		int row = h.positionOf.get(3) / 8;
		assertEquals(true, h.labels.stream().anyMatch(l -> l.row == row && "can make 11".equals(l.note)));

		// no mould or chisel in the bank needed; uncut gems count
		SectionBuilder.Result j = SectionBuilder.build(Category.JEWELLERY, Arrays.asList(qty(1, "Sapphire", 2),
			qty(5, "Uncut sapphire", 4), qty(2, "Gold bar", 9), qty(4, "Sapphire ring", 1)), new SectionBuilder.Options());
		int jr = j.positionOf.get(4) / 8;
		assertEquals(true, j.labels.stream().anyMatch(l -> l.row == jr && "can make 6".equals(l.note)));

		// nothing to craft with, but rings to enchant and cosmic runes
		SectionBuilder.Result e = SectionBuilder.build(Category.JEWELLERY, Arrays.asList(qty(4, "Sapphire ring", 7),
			qty(6, "Cosmic rune", 100)), new SectionBuilder.Options());
		int er = e.positionOf.get(4) / 8;
		assertEquals(true, e.labels.stream().anyMatch(l -> l.row == er && "can enchant 7".equals(l.note)));
	}

	@Test
	public void cookingTintsPohAndConstructionTools()
	{
		SectionBuilder.Result c = SectionBuilder.build(Category.COOKING, Arrays.asList(item(1, "Raw shark"), item(2, "Shark")),
			new SectionBuilder.Options());
		assertEquals(Integer.valueOf(SectionBuilder.TINT_RAW), c.cellTints.get(c.positionOf.get(1)));
		assertEquals(Integer.valueOf(SectionBuilder.TINT_COOKED), c.cellTints.get(c.positionOf.get(2)));

		SectionBuilder.Result poh = SectionBuilder.build(Category.POH, Arrays.asList(item(1, "Saw"), item(2, "Hammer")));
		assertEquals(Arrays.asList("Tool store (free tools in the POH workshop)"), titles(poh));
		assertArrayEquals(new int[]{1, 2, -1, -1, -1, -1, -1, -1}, row(poh, 1)); // packed, not a row per set

		SectionBuilder.Result con = SectionBuilder.build(Category.CONSTRUCTION, Arrays.asList(item(1, "Saw"),
			item(2, "Steel nails"), item(3, "Steel bar")));
		int tools = con.headers.stream().filter(hd -> hd.title.equals("Tools")).findFirst().get().row;
		assertEquals(true, con.positionOf.get(2) / 8 != tools + 1); // nails: in the nails row, not tools
		assertEquals(true, con.positionOf.get(3) / 8 != tools + 1); // steel bar: other materials
	}

	@Test
	public void creationRowStepsCanBeHidden()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.hiddenColumns.add("col_herblore_seeds");
		o.hiddenColumns.add("col_herblore_grimy");
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Marrentill"),
			item(2, "Marrentill potion (unf)")), o);
		int row = h.positionOf.get(1) / 8;
		assertEquals(row * 8, (int) h.positionOf.get(1)); // clean herb now in column 0
		assertEquals(row * 8 + 1, (int) h.positionOf.get(2));
		assertEquals(true, h.labels.stream().anyMatch(l -> l.row == row && l.column == 4));
		assertArrayEquals(new String[]{"Clean", "Unf", "Second.", ""}, h.headers.get(0).columns);
	}

	@Test
	public void herbsShowThatYouHaveSeedsWithoutTheirColumn()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.hiddenColumns.add("col_herblore_seeds");
		SectionBuilder.BankItem guam = new SectionBuilder.BankItem(5291, "Guam seed", null, new java.util.HashSet<>(), 0, 53, true, 0, 0);
		guam.inPouch = 48;
		guam.storage = Storage.SEED_VAULT;
		List<SectionBuilder.BankItem> bank = Arrays.asList(guam, item(1, "Grimy guam leaf"), item(2, "Eye of newt"), item(3, "Grimy irit leaf"));
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, bank, o);
		int row = h.positionOf.get(1) / 8;
		assertEquals("Guam seed: 5 in your bank, 48 in your seed vault (as of your last visit)", h.seedTips.get(row));
		assertEquals(false, h.seedTips.containsKey(h.positionOf.get(3) / 8)); // no irit seeds
		assertEquals(false, h.itemIds.contains(5291));
		// It stays with its row when the bars or rows are rearranged
		o.rowOrder.addAll(Arrays.asList("Super attack", "Attack potion"));
		h = SectionBuilder.build(Category.HERBLORE, bank, o);
		assertEquals(true, h.seedTips.containsKey(h.positionOf.get(1) / 8));
		assertEquals(false, h.seedTips.containsKey(h.positionOf.get(3) / 8));
		// Only seeds: the herb still has a row
		h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(guam), o);
		assertEquals(1, h.seedTips.size());
		// With the column there are no marks
		h = SectionBuilder.build(Category.HERBLORE, bank, new SectionBuilder.Options());
		assertEquals(true, h.seedTips.isEmpty() && h.itemIds.contains(5291));
	}

	@Test
	public void questTabIsRewardsOnly()
	{
		SectionBuilder.Result q = SectionBuilder.build(Category.QUEST, Arrays.asList(item(1, "Barrows gloves"),
			item(2, "Diamond"), item(3, "Ava's accumulator")));
		assertEquals(true, q.itemIds.contains(1));
		assertEquals(true, q.itemIds.contains(3));
		assertEquals(false, q.itemIds.contains(2)); // generic items some quests also give
	}

	@Test
	public void recipesCanBeHidden()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Sapphire"), item(2, "Sapphire ring"),
			item(3, "Ring of recoil"), item(4, "Sapphire necklace"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		SectionBuilder.Result before = SectionBuilder.build(Category.JEWELLERY, bank, o);
		assertEquals(true, before.hideKeys.containsValue("Ring of recoil"));
		o.hiddenRecipes.add("ring of recoil");
		SectionBuilder.Result r = SectionBuilder.build(Category.JEWELLERY, bank, o);
		assertEquals(false, r.hideKeys.containsValue("Ring of recoil"));
		int row = r.positionOf.get(4) / 8;
		assertEquals(row * 8 + 1, (int) r.positionOf.get(1)); // the gem moves to the necklace row, now the first
		assertEquals(row * 8 + 2, (int) r.positionOf.get(4)); // the necklace under "Made"
		// every jewellery row has its gem (a copy after the first row)
		SectionBuilder.Result both = SectionBuilder.build(Category.JEWELLERY, bank, new SectionBuilder.Options());
		int necklaceRow = both.positionOf.get(4) / 8;
		assertEquals(Integer.valueOf(1), both.duplicates.get(necklaceRow * 8 + 1));

		SectionBuilder.Options h = new SectionBuilder.Options();
		h.hiddenRecipes.add("antipoison");
		SectionBuilder.Result herb = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Marrentill"),
			item(2, "Antipoison(3)")), h);
		assertEquals(false, herb.hideKeys.containsValue("Antipoison"));
	}

	@Test
	public void sharedSecondariesAreDuplicated()
	{
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Limpwurt root"),
			item(2, "Strength potion(3)"), item(3, "Super strength(3)")), new SectionBuilder.Options());
		int superRow = h.positionOf.get(3) / 8;
		int strRow = h.positionOf.get(2) / 8;
		assertEquals(strRow * 8 + 4, (int) h.positionOf.get(1)); // the real one: strength potion row
		assertEquals(Integer.valueOf(1), h.duplicates.get(superRow * 8 + 4)); // a copy in the super strength row
		assertEquals(false, h.ghosts.stream().anyMatch(g -> g.position == superRow * 8 + 4)); // not a "missing" cross
	}

	@Test
	public void levelRequirementWarning()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.levels.put("Herblore", 30);
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(qty(1, "Ranarr potion (unf)", 9),
			qty(2, "Snape grass", 24), qty(3, "Prayer potion(3)", 3)), o);
		int row = h.positionOf.get(3) / 8;
		assertEquals(true, h.labels.stream().anyMatch(l -> l.row == row && "req lvl 38".equals(l.warn)));
		o.levels.put("Herblore", 99);
		SectionBuilder.Result ok = SectionBuilder.build(Category.HERBLORE, Arrays.asList(qty(1, "Ranarr potion (unf)", 9),
			qty(2, "Snape grass", 24), qty(3, "Prayer potion(3)", 3)), o);
		assertEquals(true, ok.labels.stream().allMatch(l -> l.warn == null));
		// nothing to make, level still too low: the level shows anyway
		o.levels.put("Herblore", 30);
		SectionBuilder.Result none = SectionBuilder.build(Category.HERBLORE, Arrays.asList(qty(3, "Prayer potion(3)", 3)), o);
		int r3 = none.positionOf.get(3) / 8;
		assertEquals(true, none.labels.stream().anyMatch(l -> l.row == r3 && l.note == null && "req lvl 38".equals(l.warn)));
	}

	@Test
	public void suppliesRowsHideAndLineUp()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(potion(1, "Defence potion(4)"), potion(2, "Super defence(1)"),
			potion(3, "Attack potion(4)"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		SectionBuilder.Result r = SectionBuilder.build(Category.POTIONS, bank, o);
		assertEquals(true, r.labels.stream().allMatch(l -> l.column == 4)); // names line up
		assertEquals(true, r.hideKeys.containsValue("Attack potion"));
		o.hiddenRecipes.add("attack potion");
		assertEquals(false, SectionBuilder.build(Category.POTIONS, bank, o).itemIds.contains(3));
	}

	@Test
	public void userOrderOfRowsAndBars()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Sapphire ring"), item(2, "Sapphire necklace"),
			item(3, "Gold bar"));
		SectionBuilder.Options o = new SectionBuilder.Options();
		SectionBuilder.Result before = SectionBuilder.build(Category.JEWELLERY, bank, o);
		assertEquals(true, before.positionOf.get(1) < before.positionOf.get(2)); // ring row, then necklace row
		assertEquals(true, before.sortKeys.containsValue("Ring of recoil"));

		o.rowOrder = Arrays.asList("Games necklace", "Ring of recoil"); // necklace row first
		o.barOrder = Arrays.asList("Jewellery supplies");                // supplies bar on top
		SectionBuilder.Result r = SectionBuilder.build(Category.JEWELLERY, bank, o);
		assertEquals("Jewellery supplies", r.headers.get(0).title);
		assertEquals(1, r.positionOf.get(3) / 8);
		assertEquals(true, r.positionOf.get(2) < r.positionOf.get(1));
		int necklaceRow = r.positionOf.get(2) / 8;
		assertEquals(true, r.labels.stream().anyMatch(l -> l.row == necklaceRow && l.text.equals("Games necklace")));
	}

	@Test
	public void jewelleryShowsBothLevels()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.levels.put("Crafting", 10);
		o.levels.put("Magic", 5);
		SectionBuilder.Result r = SectionBuilder.build(Category.JEWELLERY, Arrays.asList(item(1, "Sapphire ring")), o);
		int row = r.positionOf.get(1) / 8;
		assertEquals(true, r.labels.stream().anyMatch(l -> l.row == row && "req craft 20 mage 7".equals(l.warn)));
		o.levels.put("Crafting", 99);
		r = SectionBuilder.build(Category.JEWELLERY, Arrays.asList(item(1, "Sapphire ring")), o);
		assertEquals(true, r.labels.stream().anyMatch(l -> l.row == row && "req mage 7".equals(l.warn)));
	}

	@Test
	public void superantipoisonAndSuperDefenceGetCopies()
	{
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Unicorn horn dust"),
			item(2, "White berries"), item(3, "Antipoison(3)"), item(4, "Superantipoison(3)"), item(5, "Defence potion(3)"),
			item(6, "Super defence(3)")), new SectionBuilder.Options());
		assertEquals(Integer.valueOf(1), h.duplicates.get(h.positionOf.get(4) - 1)); // dust beside superantipoison
		assertEquals(Integer.valueOf(2), h.duplicates.get(h.positionOf.get(6) - 1)); // berries beside super defence
	}

	@Test
	public void rowWithOnlyASharedSecondaryStillShows()
	{
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(2, "White berries"),
			item(5, "Defence potion(3)")), new SectionBuilder.Options());
		assertEquals(true, h.labels.stream().anyMatch(l -> l.text.equals("Super defence")));
		assertEquals(true, h.duplicates.containsValue(2));
	}

	@Test
	public void hiddenRowsAreListed()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.hiddenRecipes.add("super defence");
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Grimy cadantine")), o);
		assertEquals(true, titles(h).contains("1 hidden row  (click to show)")); // collapsed by default
		assertEquals(false, h.unhideKeys.containsValue("Super defence"));
		o.hiddenListOpen = true;
		h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Grimy cadantine")), o);
		assertEquals(false, h.sortKeys.containsValue("Super defence"));
		assertEquals(true, h.unhideKeys.containsValue("Super defence")); // with a Show button
	}

	@Test
	public void hiddenRowsAreListedFourToARow()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.hiddenListOpen = true;
		List<SectionBuilder.BankItem> items = Arrays.asList(item(1, "Grimy ranarr weed"), item(2, "Grimy cadantine"),
			item(3, "Grimy guam leaf"), item(4, "Grimy marrentill"), item(5, "Grimy tarromin"), item(6, "Grimy harralander"));
		SectionBuilder.build(Category.HERBLORE, items, o).hideKeys.values().stream().limit(6)
			.forEach(name -> o.hiddenRecipes.add(name.toLowerCase()));
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, items, o);
		assertEquals(6, h.unhideKeys.size());
		assertEquals(h.hiddenHeaderRow + 3, h.layout.length / SectionBuilder.COLUMNS); // six of them in two rows
		// Each has its own button, inside those rows
		java.util.Map<java.awt.Rectangle, String> buttons = new java.util.LinkedHashMap<>();
		java.awt.Graphics2D g = new java.awt.image.BufferedImage(400, 2000, java.awt.image.BufferedImage.TYPE_INT_ARGB).createGraphics();
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
		java.awt.Rectangle rows = new java.awt.Rectangle(0, (h.hiddenHeaderRow + 1) * 36, 384, 72);
		BankWindowExpansionOverlay.drawHiddenList(g, 0, 0, 36, new java.awt.Rectangle(0, 0, 400, 2000), h.unhideKeys, null, buttons, t -> { });
		assertEquals(6, buttons.size());
		for (java.awt.Rectangle a : buttons.keySet())
		{
			assertEquals(true, rows.contains(a));
			assertEquals(1, buttons.keySet().stream().filter(a::intersects).count());
		}
	}

	@Test
	public void setupsSharingAnItemAreBothComplete()
	{
		// Tempoross has several wiki setups; a harpoon used in more than one shows in each (copies after the first)
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.minigame = "Tempoross";
		SectionBuilder.Result r = SectionBuilder.build(Category.MINIGAMES, Arrays.asList(item(1, "Harpoon"),
			item(2, "Dragon harpoon")), o);
		long setups = r.headers.stream().filter(h -> !h.title.equals("Also bring")).count();
		assertEquals(true, setups > 1);
		assertEquals(true, r.duplicates.containsValue(2) || r.duplicates.containsValue(1));
	}

	@Test
	public void linkBankedExperience()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.bankedXpSkill = "Crafting"; // selected in Banked Experience's sidebar
		o.levels.put("Crafting", 65);
		List<SectionBuilder.BankItem> crafting = Arrays.asList(qty(31045, "Bale of flax", 2), qty(1779, "Flax", 30));
		SectionBuilder.Result c = SectionBuilder.build(Category.BANKED_XP, crafting, o);
		// bale -> flax -> linen yarn (Banked XP's first allowed activity) -> bolt of linen: one row, flax not on its own
		assertEquals("Banked XP - Crafting: 2,080 xp", c.headers.get(0).title); // 80 x 16 spinning + 80 x 10 weaving
		assertEquals(1, c.labels.size());
		assertEquals("Bolt of linen", c.labels.get(0).text);
		assertEquals("2,080 xp", c.labels.get(0).note);
		assertArrayEquals(new int[]{31045, 1779, -1, -1, -1, -1, -1, -1}, row(c, 1));
		assertEquals(true, c.ghosts.stream().anyMatch(g -> g.position == 8 + 2 && g.itemId == 31463)); // linen yarn missing

		// the activity picked in Banked Experience is followed
		o.bxActivity.put("FLAX", "BOW_STRING");
		SectionBuilder.Result b = SectionBuilder.build(Category.BANKED_XP, crafting, o);
		assertEquals("Bow string", b.labels.get(0).text);
		assertEquals("1,200 xp", b.labels.get(0).note);

		// herblore: grimy -> clean -> unf (vial of water) -> attack potion (eye of newt), the whole process in one row
		o.bankedXpSkill = "Herblore";
		o.levels.put("Herblore", 99);
		SectionBuilder.Result h = SectionBuilder.build(Category.BANKED_XP, Arrays.asList(qty(199, "Grimy guam leaf", 10),
			qty(221, "Eye of newt", 5), qty(227, "Vial of water", 20)), o);
		assertEquals("Attack potion", h.labels.get(0).text);
		assertEquals("275 xp", h.labels.get(0).note); // 10 cleaned (25) + 10 attack potions (250): not capped by eyes of newt
		assertEquals(true, WikiLists.contains("unbankable", "Jug of blessed sunfire wine")); // shown as a dash
		assertEquals(1, h.labels.size());

		// switched off in Banked Experience's grid: not shown
		o.bxIgnored.add("GRIMY_GUAM_LEAF");
		assertEquals(0, SectionBuilder.build(Category.BANKED_XP, Arrays.asList(qty(199, "Grimy guam leaf", 10)), o).labels.size());

		// the normal tabs are untouched
		assertEquals(false, titles(SectionBuilder.build(Category.CRAFTING, crafting, o)).stream().anyMatch(x -> x.startsWith("Banked XP")));
		// panel not found
		o.bankedXpSkill = null;
		assertEquals("Open the Banked Experience panel and pick a skill",
			SectionBuilder.build(Category.BANKED_XP, crafting, o).headers.get(0).title);
	}

	@Test
	public void sailingTab()
	{
		SectionBuilder.Result s = SectionBuilder.build(Category.SAILING, Arrays.asList(item(1, "Oak plank"), item(2, "Lead bar"),
			item(3, "Swamp tar"), item(4, "Bronze keel parts"), item(5, "Horizon's lure"), item(6, "Steel cannonball")));
		List<String> t = titles(s);
		assertEquals(true, t.contains("Gear & boosts"));
		assertEquals(true, t.contains("Hull & keel parts")); // keel parts: a tier row of their own now
		assertEquals(true, t.contains("Planks (by tier)"));
		assertEquals(true, t.contains("Bars (by tier)"));
		assertEquals(true, t.contains("Rope, tar & cloth"));
		assertEquals(true, t.contains("Cannonballs"));
		assertEquals(0, s.positionOf.get(2) % 8); // packed: the only bar sits first
	}

	@Test
	public void linkTabExplainsMissingPlugin()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.bankedXpMissing = "Needs the Banked Experience plugin: install it from the Plugin Hub to use this";
		assertEquals(o.bankedXpMissing, SectionBuilder.build(Category.BANKED_XP, Arrays.asList(item(1, "Flax")), o).headers.get(0).title);
	}

	@Test
	public void enchantingWeightAndEmptyTabs()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.levels.put("Magic", 5);
		SectionBuilder.Result m = SectionBuilder.build(Category.MAGIC_SKILL, Arrays.asList(qty(1, "Sapphire ring", 4),
			qty(2, "Cosmic rune", 100), qty(3, "Water rune", 500)), o);
		assertEquals("Enchanting:  item - runes - enchanted", m.headers.get(0).title);
		assertEquals(true, m.labels.stream().anyMatch(l -> l.text.equals("Ring of recoil") && "can make 4".equals(l.note)
			&& "req lvl 7".equals(l.warn)));
		assertEquals(0, m.positionOf.get(1) % 8); // ring, then the runes, then the ring of recoil

		SectionBuilder.Result w = SectionBuilder.build(Category.WEIGHT, Arrays.asList(
			with(1, "Graceful hood", ItemEquipmentStats.builder().slot(0).build(), 3), item(2, "Spottier cape")));
		assertEquals(true, w.itemIds.contains(1)); // graceful: on the wiki list even with a positive weight
		assertEquals(true, w.itemIds.contains(2));

		assertEquals("Nothing for this tab in your bank",
			SectionBuilder.build(Category.WEIGHT, Arrays.asList(item(1, "Bones"))).headers.get(0).title);
	}

	@Test
	public void ensouledHeadsCheckTheSpellsMagicLevel()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.bankedXpSkill = "Prayer";
		o.levels.put("Prayer", 70);
		o.levels.put("Magic", 80);
		List<SectionBuilder.BankItem> bank = Arrays.asList(qty(13511, "Ensouled dragon head", 10), qty(13448, "Ensouled goblin head", 5));
		SectionBuilder.Result r = SectionBuilder.build(Category.BANKED_XP, bank, o);
		assertEquals(true, r.labels.stream().anyMatch(l -> l.text.equals("Ensouled dragon head") && "req mage 90".equals(l.warn)));
		assertEquals(true, r.labels.stream().anyMatch(l -> l.text.equals("Ensouled goblin head") && l.warn == null)); // 16 Magic
		assertEquals(1, r.labels.stream().map(l -> l.column).distinct().count()); // names line up
	}

	@Test
	public void strungAmuletsAreNotEnchanted()
	{
		ItemEquipmentStats neck = ItemEquipmentStats.builder().slot(2).build();
		SectionBuilder.Result r = SectionBuilder.build(Category.JEWELLERY, Arrays.asList(with(1, "Gold amulet", neck, 0),
			with(2, "Amulet of strength", neck, 0)));
		int goldRow = r.positionOf.get(1) / 8;
		String goldBar = r.headers.stream().filter(h -> h.row < goldRow).reduce((a, b) -> b).get().title;
		assertEquals(false, goldBar.startsWith("Enchanted")); // String Jewellery isn't enchanting
	}

	@Test
	public void herbloreHasAllWikiRecipesAndUpgrades()
	{
		SectionBuilder.Result h = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Goat horn dust"),
			item(2, "Amylase crystal"), item(3, "Super energy(3)"), item(4, "Lava scale shard"), item(5, "Magic roots"),
			item(6, "Harralander"), item(7, "Vial of water")), new SectionBuilder.Options());
		List<String> names = new ArrayList<>();
		h.labels.forEach(l -> names.add(l.text));
		assertEquals(true, names.contains("Combat potion")); // harralander + goat horn dust: wasn't in the old table
		assertEquals(true, names.contains("Stamina potion")); // upgrade: super energy + amylase
		assertEquals(true, names.contains("Extended antifire")); // upgrade: antifire + lava scale shard
		assertEquals(true, names.contains("Antidote++")); // only a 4-dose recipe on the wiki
		assertEquals(true, titles(h).contains("Potion upgrades:  ingredients - result"));
		assertEquals(false, names.contains("Magic essence (unf)")); // not shown just for owning vials of water
		SectionBuilder.Result b = SectionBuilder.build(Category.HERBLORE, Arrays.asList(item(1, "Chitin"),
			item(2, "Super combat potion(4)")), new SectionBuilder.Options());
		assertEquals(false, b.labels.stream().anyMatch(l -> l.text.startsWith("Blighted"))); // not makeable
	}

	@Test
	public void boltsAreEnchantedInMagicNotJewellery()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.levels.put("Magic", 60);
		List<SectionBuilder.BankItem> bank = Arrays.asList(qty(1, "Dragonstone bolts", 50), qty(2, "Cosmic rune", 3),
			qty(3, "Soul rune", 9), qty(4, "Dragonstone bolts (e)", 20), qty(5, "Sapphire ring", 4), qty(6, "Dragonstone bolt tips", 7));
		SectionBuilder.Result m = SectionBuilder.build(Category.MAGIC_SKILL, bank, o);
		assertEquals(Arrays.asList("Bolts:  bolts - runes - enchanted", "Enchanting:  item - runes - enchanted"), titles(m));
		SectionBuilder.RowLabel l = m.labels.stream().filter(x -> x.text.equals("Dragonstone bolts (e)")).findFirst().get();
		assertEquals("can make 30", l.note); // 3 casts x 10 bolts
		assertEquals("req lvl 68", l.warn);
		assertEquals(m.positionOf.get(1) / 8, m.positionOf.get(4) / 8); // before and after in one row
		assertEquals(true, m.itemIds.containsAll(Arrays.asList(1, 2, 3, 4, 5)));
		assertEquals(true, titles(m).stream().allMatch(t -> Bars.keyFor(Category.MAGIC_SKILL, t) != null));

		SectionBuilder.Result j = SectionBuilder.build(Category.JEWELLERY, bank, o);
		assertEquals(false, j.itemIds.contains(1) || j.itemIds.contains(4) || j.itemIds.contains(6));
		// Making them stays with the other bolts
		assertEquals(true, SectionBuilder.build(Category.FLETCHING, bank, o).itemIds.containsAll(Arrays.asList(1, 6)));
	}

	@Test
	public void starredBoltsFollowToMagic()
	{
		assertEquals("S|x\nQ|8|MAGIC_SKILL|Ruby bolts (e)\nQ|16|JEWELLERY|Ring of recoil\nO|MAGIC_SKILL|Bolts",
			BankWindowExpansionPlugin.movedBolts("S|x\nQ|8|JEWELLERY|Ruby bolts (e)\nQ|16|JEWELLERY|Ring of recoil\nO|JEWELLERY|Gem bolts"));
	}

	@Test
	public void lastChargeOfEightShowsInTeleports()
	{
		ItemEquipmentStats ring = ItemEquipmentStats.builder().slot(12).build();
		SectionBuilder.Result t = SectionBuilder.build(Category.TELEPORTS, Arrays.asList(with(1, "Ring of dueling(1)", ring, 0),
			with(8, "Ring of dueling(8)", ring, 0)));
		assertEquals(true, t.itemIds.containsAll(Arrays.asList(1, 8)));
		assertEquals(t.positionOf.get(8) + 7, (int) t.positionOf.get(1));
	}

	@Test
	public void workingJewelleryIsNotCosmetic()
	{
		ItemEquipmentStats ring = ItemEquipmentStats.builder().slot(12).build();
		SectionBuilder.Result c = SectionBuilder.build(Category.COSMETIC, Arrays.asList(with(1, "Ring of dueling(3)", ring, 0),
			with(2, "Diamond ring", ring, 0), with(3, "Ring of wealth (i2)", ring, 0), with(4, "Slayer ring (8)", ring, 0),
			with(5, "Gold ring", ring, 0), with(6, "Snowman ring", ring, 0)));
		assertEquals(new HashSet<>(Arrays.asList(6)), new HashSet<>(c.itemIds));
	}

	@Test
	public void fletchingShowsGraceful()
	{
		SectionBuilder.Result f = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(1, "Graceful hood"), item(2, "Knife")));
		assertEquals(1, f.positionOf.get(1) / 8); // in the top "Outfit & gear" row
		assertEquals("Outfit & gear", f.headers.get(0).title);
	}

	@Test
	public void hideRowsAboveMyLevel()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.levels.put("Herblore", 40);
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Snape grass"), item(2, "White berries"),
			item(3, "Ranarr potion (unf)"), item(4, "Eye of newt"));
		assertEquals(true, SectionBuilder.build(Category.HERBLORE, bank, o).labels.stream().anyMatch(l -> l.text.equals("Super defence")));
		o.hideAboveLevel = true;
		SectionBuilder.Result r = SectionBuilder.build(Category.HERBLORE, bank, o);
		assertEquals(false, r.labels.stream().anyMatch(l -> l.text.equals("Super defence"))); // needs 66
		assertEquals(true, r.labels.stream().anyMatch(l -> l.text.equals("Prayer potion"))); // 38: fine
	}

	@Test
	public void chargedEnchantRowsCanBeHidden()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Emerald bracelet"), item(2, "Cosmic rune"));
		SectionBuilder.Result before = SectionBuilder.build(Category.MAGIC_SKILL, bank, o);
		assertEquals(true, before.hideKeys.containsValue("Castle wars bracelet"));
		o.hiddenRecipes.add("castle wars bracelet");
		SectionBuilder.Result after = SectionBuilder.build(Category.MAGIC_SKILL, bank, o);
		assertEquals(false, after.hideKeys.containsValue("Castle wars bracelet"));
		assertEquals(true, after.hiddenHeaderRow >= 0);
	}

	@Test
	public void pohMatchesExactNames()
	{
		SectionBuilder.Result p = SectionBuilder.build(Category.POH, Arrays.asList(item(1, "Orange"), item(2, "Bronze platebody"),
			item(3, "Bronze platebody (t)")));
		assertEquals(false, p.itemIds.contains(1)); // the fruit isn't the wardrobe's "Orange (hat)"
		assertEquals(false, p.itemIds.contains(2)); // untrimmed armour doesn't go in the treasure chest
		assertEquals(true, p.itemIds.contains(3));
	}

	@Test
	public void clueExclusivesAndStash()
	{
		SectionBuilder.Result c = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Clue scroll (hard)"),
			item(2, "Bloodhound"), item(3, "Fancy tiara")));
		assertEquals(true, titles(c).contains("Clue exclusive - Master"));
		assertEquals(true, c.itemIds.contains(2) && c.itemIds.contains(3));

		SectionBuilder.Result s = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Bronze dagger"), item(2, "Gold ring")));
		assertEquals(true, titles(s).contains("STASH - Easy"));
		assertEquals(true, s.labels.stream().anyMatch(l -> l.text.equals("Near a shed in Lumbridge Swamp")));
		// the iron full helm for that unit is missing: a cross
		assertEquals(true, s.ghosts.stream().anyMatch(g -> g.name.equals("Iron full helm")));
	}

	@Test
	public void untrimmedArmourIsNotAClueReward()
	{
		// the plain helm may show as a STASH emote item, but not as a clue reward
		SectionBuilder.Result plain = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Adamant full helm")));
		assertEquals(false, titles(plain).contains("Other clue rewards"));
		SectionBuilder.Result trimmed = SectionBuilder.build(Category.CLUES, Arrays.asList(item(2, "Adamant full helm (t)")));
		assertEquals(true, trimmed.itemIds.contains(2));
	}

	@Test
	public void fletchingTiersAndTipsLast()
	{
		SectionBuilder.Result f = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(1, "Maple longbow (u)"),
			item(2, "Rune arrowtips"), item(3, "Sapphire bolt tips"), item(4, "Arrow shaft"), item(5, "Feather")));
		List<String> t = titles(f);
		assertEquals(true, t.contains("Unfinished bows") && t.contains("Unfinished arrows")); // by stage
		assertEquals(true, f.labels.stream().anyMatch(l -> l.text.equals("Arrowtips"))); // 2+ rows in a bar: labelled
		assertEquals(false, f.labels.stream().anyMatch(l -> l.text.equals("Longbows (u)"))); // lone row: no label
		// exact names: an unfinished bow isn't also shown as the strung one
		SectionBuilder.Result u = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(9, "Oak shortbow (u)")));
		assertEquals(false, titles(u).contains("Bows"));
		SectionBuilder.Result ammo = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(1, "Rune arrow"),
			item(2, "Runite bolts"), item(3, "Adamant dart")));
		assertEquals(Arrays.asList("Ammo"), titles(ammo)); // all finished ammo in one bar
		SectionBuilder.Result broad = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(1, "Runite bolts"),
			item(2, "Broad bolts")));
		assertEquals(broad.positionOf.get(1) / 8, broad.positionOf.get(2) / 8); // broad bolts in the bolts row
		assertEquals("Gem bolt tips", t.get(t.size() - 1)); // tips at the very end
		assertEquals(0, f.positionOf.get(1) % 8); // packed: the only unfinished bow sits first
		SectionBuilder.Result b = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(7, "Adamant bolts(unf)")));
		assertEquals(true, b.itemIds.contains(7)); // "Adamant bolts(unf)": the real name has no space
		assertEquals(true, b.labels.isEmpty()); // a lone row: the bar title says it, no second label
		SectionBuilder.Result tips = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(3, "Sapphire bolt tips")));
		int tipsBar = tips.headers.stream().filter(h -> h.title.equals("Gem bolt tips")).findFirst().get().row;
		assertEquals(tipsBar + 1, tips.positionOf.get(3) / 8); // the tips themselves are in their row at the end
		assertEquals(true, f.positionOf.get(2) > f.positionOf.get(1)); // arrowtips (unfinished arrows) after bows (u)
		// feathers stay in Fishing's tools
		SectionBuilder.Result fish = SectionBuilder.build(Category.FISHING, Arrays.asList(item(5, "Feather")));
		assertEquals(true, titles(fish).contains("Tools"));
	}

	@Test
	public void longTierRowsDontWrapIntoAnEmptyRow()
	{
		// onyx is the 10th gem tier: packed, it sits first in its row instead of alone under an empty row
		SectionBuilder.Result f = SectionBuilder.build(Category.FLETCHING, Arrays.asList(item(1, "Onyx bolt tips")));
		int bar = f.headers.stream().filter(h -> h.title.equals("Gem bolt tips")).findFirst().get().row;
		assertEquals((bar + 1) * 8, (int) f.positionOf.get(1));
	}

	@Test
	public void miningShowsFinishedBars()
	{
		SectionBuilder.Result m = SectionBuilder.build(Category.MINING, Arrays.asList(item(1, "Iron ore"), item(2, "Steel bar"),
			item(3, "Bronze bar")));
		int bar = m.headers.stream().filter(h -> h.title.equals("Materials & products")).findFirst().get().row;
		assertEquals(bar + 1, m.positionOf.get(2) / 8);
		assertEquals(true, m.positionOf.get(3) < m.positionOf.get(2)); // bronze before steel
	}

	@Test
	public void alchSortsByProfitPerCast()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.natureRunePrice = 100;
		List<SectionBuilder.BankItem> bank = Arrays.asList(
			new SectionBuilder.BankItem(1, "Rune arrow", null, new HashSet<>(), 0, 5000, true, 60, 180), // +20 each, big stack
			new SectionBuilder.BankItem(2, "Rune platebody", null, new HashSet<>(), 0, 2, true, 38000, 39000), // +900 each
			new SectionBuilder.BankItem(3, "Bronze arrow", null, new HashSet<>(), 0, 9000, true, 5, 6)); // loses after runes
		SectionBuilder.Result r = SectionBuilder.build(Category.ALCH, bank, o);
		assertEquals(true, r.positionOf.get(2) < r.positionOf.get(1)); // per cast, not per stack
		assertEquals(false, r.itemIds.contains(3));
		int plate = r.positionOf.get(2);
		assertEquals("900 ea\n1.8k", r.cellNotes.get(plate + 1)); // prices in the slot beside the item
		assertEquals("+900 gp each, x2 = 1,800 gp", r.cellTips.get(plate));
		// Ironman: no GE to sell on, so the GE price isn't taken off
		SectionBuilder.Options iron = new SectionBuilder.Options();
		iron.ironman = true;
		iron.natureRunePrice = 100;
		SectionBuilder.Result ri = SectionBuilder.build(Category.ALCH, bank, iron);
		assertEquals(true, ri.headers.get(0).title.contains("ironman"));
		assertEquals("38k ea\n77k", ri.cellNotes.get(ri.positionOf.get(2) + 1)); // 39,000 - 100 runes
		// Each item can be hidden on its own, and comes back from the hidden list
		assertEquals("Rune platebody", r.cellHideKeys.get(plate));
		o.hiddenRecipes.add("rune platebody");
		o.hiddenListOpen = true;
		SectionBuilder.Result hidden = SectionBuilder.build(Category.ALCH, bank, o);
		assertEquals(false, hidden.itemIds.contains(2));
		assertEquals(true, hidden.unhideKeys.containsValue("Rune platebody"));
		assertEquals(plate + 2, (int) r.positionOf.get(1)); // two slots per item, 4 per row
		assertEquals("Alch profit: 2 items, about 101k (runes 100/cast)", r.headers.get(0).title);
	}

	@Test
	public void sailingRepairKitsAndParts()
	{
		SectionBuilder.Result s = SectionBuilder.build(Category.SAILING, Arrays.asList(item(1, "Oak repair kit"),
			item(2, "Teak hull parts"), item(3, "Large iron keel parts"), item(4, "Swamp paste"), item(5, "Relicym's balm(4)")));
		List<String> t = titles(s);
		assertEquals(true, t.contains("Repair kits") && t.contains("Hull & keel parts"));
		assertEquals(true, s.itemIds.containsAll(Arrays.asList(1, 2, 3, 4, 5)));
		assertEquals(true, t.contains("Other Sailing items")); // used in a Sailing recipe (innoculation station)
	}

	@Test
	public void hunterShowsWhatYouCatch()
	{
		SectionBuilder.Result h = SectionBuilder.build(Category.HUNTER, Arrays.asList(item(1, "Red chinchompa"),
			item(2, "Magpie impling jar"), item(3, "Maple bird house"), item(4, "Kyatt fur"), item(5, "Raw graahk"),
			item(7, "Box trap")));
		List<String> t = titles(h);
		assertEquals(true, t.containsAll(Arrays.asList("Tools", "Chinchompas & salamanders", "Impling jars", "Bird houses",
			"Furs", "Hunter meat")));
		assertEquals(true, h.itemIds.containsAll(Arrays.asList(1, 2, 3, 4, 5, 7)));
		SectionBuilder.Result fox = SectionBuilder.build(Category.HUNTER, Arrays.asList(item(1, "Fox fur"), item(2, "Kyatt fur"),
			item(3, "Net trap")));
		assertEquals(fox.positionOf.get(1) / 8, fox.positionOf.get(2) / 8); // fox fur in the furs row
		assertEquals(true, fox.itemIds.contains(3)); // the combined net trap is a tool
		SectionBuilder.Result parts = SectionBuilder.build(Category.HUNTER, Arrays.asList(item(1, "Kebbit claws")));
		assertEquals(Arrays.asList("Materials & products"), titles(parts)); // parts with the other materials
	}

	@Test
	public void gracefulInEverySkillsGear()
	{
		for (Category c : new Category[]{Category.HUNTER, Category.RUNECRAFT, Category.MINING, Category.HERBLORE, Category.FARMING})
		{
			SectionBuilder.Result r = SectionBuilder.build(c, Arrays.asList(item(1, "Graceful top")));
			assertEquals(c + "", true, r.itemIds.contains(1));
			assertEquals(c + "", true, titles(r).get(0).equals("Outfit & gear") || titles(r).get(0).equals("Gear"));
		}
	}

	@Test
	public void hiddenBarLeavesNoRowsAndSlotsAreSeparate()
	{
		ItemEquipmentStats head = ItemEquipmentStats.builder().slot(0).build();
		ItemEquipmentStats cape = ItemEquipmentStats.builder().slot(1).build();
		List<SectionBuilder.BankItem> bank = new ArrayList<>();
		for (int i = 1; i <= 12; i++)
		{
			bank.add(with(i, "Party hat " + i, head, 0)); // more than one row of head slot cosmetics
		}
		bank.add(with(20, "Team cape", cape, 0));
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.hiddenBars.add(Bars.keyFor(Category.COSMETIC, "Head"));
		SectionBuilder.Result r = SectionBuilder.build(Category.COSMETIC, bank, o);
		assertEquals(Arrays.asList("Cape"), titles(r)); // only Head is hidden
		assertEquals(false, r.itemIds.contains(1)); // and none of its rows slip through untitled
		assertEquals(true, r.itemIds.contains(20));
	}

	@Test
	public void minusHidesOnlyItsOwnBarInAGroup()
	{
		// STASH tiers share one "Show bar" switch; the - button hides just the one tier, listed with a Show button
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.stashFilled.add("Draynor Village market"); // Easy
		o.stashFilled.add("Aris' tent"); // Beginner
		o.hiddenRecipes.add((SectionBuilder.BAR_PREFIX + "STASH - Easy").toLowerCase());
		o.hiddenListOpen = true;
		SectionBuilder.Result r = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Bronze dagger")), o);
		assertEquals(true, titles(r).contains("STASH - Beginner"));
		assertEquals(false, titles(r).contains("STASH - Easy"));
		assertEquals(false, r.labels.stream().anyMatch(l -> l.text.equals("Draynor Village market")));
		assertEquals(true, r.unhideKeys.containsValue(SectionBuilder.BAR_PREFIX + "STASH - Easy"));
	}

	@Test
	public void favouritesSectionsKeepYourSlots()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.favGaps = true;
		SectionBuilder.FavSection melee = new SectionBuilder.FavSection("Melee");
		melee.items.put(0, "Abyssal whip");
		melee.items.put(3, "Dragon defender"); // a gap of two slots
		SectionBuilder.FavSection food = new SectionBuilder.FavSection("Food");
		food.items.put(9, "Shark"); // second row, second slot
		food.items.put(1, "Karambwan"); // not in the bank: shown missing
		o.favLayout.add(melee);
		o.favLayout.add(food);
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Abyssal whip"), item(2, "Dragon defender"), item(3, "Shark"));
		SectionBuilder.Result r = SectionBuilder.build(Category.FAVOURITES, bank, o);
		assertEquals(Arrays.asList("Melee", "Food"), titles(r));
		int meleeRow = r.headers.get(0).row + 1;
		assertEquals(meleeRow * 8, (int) r.positionOf.get(1));
		assertEquals(meleeRow * 8 + 3, (int) r.positionOf.get(2));
		int foodRow = r.headers.get(1).row + 1;
		assertEquals(foodRow * 8 + 9, (int) r.positionOf.get(3));
		assertEquals(true, r.ghosts.stream().anyMatch(g -> g.position == foodRow * 8 + 1 && g.name.equals("Karambwan")));
		assertEquals(r.headers.get(0).row + 3, r.headers.get(1).row); // header, one row, a gap row, then Food
		assertEquals(-1, r.favAddRow); // locked: no "+ Section"
		o.editRows = true;
		SectionBuilder.Result edit = SectionBuilder.build(Category.FAVOURITES, bank, o);
		assertEquals(SectionBuilder.FAV_ADD, edit.headers.get(edit.headers.size() - 1).title);
		assertEquals(Integer.valueOf(1), edit.favHeader.get(edit.headers.get(1).row));
	}

	@Test
	public void twoPotionsShareALineInFavourites()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		SectionBuilder.FavSection sec = new SectionBuilder.FavSection("Supplies");
		sec.rows.put(0, "R|POTIONS|Prayer potion");
		sec.rows.put(4, "R|POTIONS|Super restore");
		o.favLayout.add(sec);
		List<SectionBuilder.BankItem> bank = Arrays.asList(potion(1, "Prayer potion(4)"), potion(2, "Prayer potion(3)"),
			potion(3, "Super restore(4)"), potion(4, "Super restore(2)"));
		SectionBuilder.Result r = SectionBuilder.build(Category.FAVOURITES, bank, o);
		int line = r.headers.get(0).row + 1;
		assertEquals(line, r.positionOf.get(1) / 8);
		assertEquals(line, r.positionOf.get(3) / 8); // same line, no names in between
		assertEquals(true, r.positionOf.get(3) % 8 >= 4);
		assertEquals(true, r.labels.isEmpty());
		assertEquals(true, r.favRowTips.get("R|POTIONS|Prayer potion").startsWith("Prayer potion (Supplies)"));
		// Super restore has 4 and 2 doses: still 4 slots wide, the 3 and 1 doses faded
		long restoreSlots = r.favRowAt.values().stream().filter("R|POTIONS|Super restore"::equals).count();
		assertEquals(4, restoreSlots);
		assertEquals(true, r.ghosts.stream().anyMatch(g -> g.name.equals("Super restore(1)")));
	}

	@Test
	public void itemsMovedBetweenTabs()
	{
		// Kharedst's memoirs moved from Teleports to Jewellery
		List<SectionBuilder.BankItem> bank = Arrays.asList(item(1, "Kharedst's memoirs"), item(2, "Digsite teleport"));
		SectionBuilder.Options jewellery = new SectionBuilder.Options();
		jewellery.addedItems.add("Kharedst's memoirs");
		SectionBuilder.Result j = SectionBuilder.build(Category.JEWELLERY, bank, jewellery);
		assertEquals(Bars.YOUR_ITEMS, j.headers.get(0).title);
		assertEquals(true, j.itemIds.contains(1));
		// A copy: Teleports keeps it
		SectionBuilder.Result t = SectionBuilder.build(Category.TELEPORTS, bank, new SectionBuilder.Options());
		assertEquals(true, t.itemIds.contains(1));
	}

	@Test
	public void wholeRowsDraggedToAnotherTabAndStarredBarsAsBlocks()
	{
		List<SectionBuilder.BankItem> bank = Arrays.asList(potion(1, "Prayer potion(4)"), potion(2, "Prayer potion(3)"),
			potion(3, "Super restore(4)"));
		// Prayer potion's row dragged from Supplies into Agility: the whole row, named, and Supplies keeps it
		SectionBuilder.Options agility = new SectionBuilder.Options();
		agility.addedRows.add("R|POTIONS|Prayer potion");
		SectionBuilder.Result a = SectionBuilder.build(Category.AGILITY, bank, agility);
		assertEquals(Bars.YOUR_ITEMS, a.headers.get(0).title);
		assertEquals(true, a.itemIds.contains(1) && a.itemIds.contains(2));
		assertEquals(true, a.labels.stream().anyMatch(l -> l.text.equals("Prayer potion")));
		assertEquals(true, SectionBuilder.build(Category.POTIONS, bank, new SectionBuilder.Options()).itemIds.contains(1));
		// The Prayer & restore bar starred: its rows as blocks, 4 wide each, side by side
		SectionBuilder.Result sup = SectionBuilder.build(Category.POTIONS, bank, new SectionBuilder.Options());
		String bar = sup.barStarKeys.values().stream().filter(k -> k.contains("Prayer")).findFirst().get();
		SectionBuilder.FavSection sec = SectionBuilder.expandBar(sup, Category.POTIONS, bar);
		assertEquals(bar, sec.origin);
		assertEquals(true, sec.rows.containsValue("R|POTIONS|Prayer potion") && sec.rows.containsValue("R|POTIONS|Super restore"));
		assertEquals(true, sec.rows.containsKey(0) && sec.rows.containsKey(4));
	}

	@Test
	public void teleportScrollsAreScrolls()
	{
		SectionBuilder.Result t = SectionBuilder.build(Category.TELEPORTS, Arrays.asList(item(1, "Nardah teleport"),
			item(2, "Digsite teleport"), item(3, "Master scroll book")), new SectionBuilder.Options());
		SectionBuilder.Header scrolls = t.headers.stream().filter(h -> h.title.equals("Teleport scrolls")).findFirst().get();
		for (int id = 1; id <= 3; id++)
		{
			assertEquals(scrolls.row + 1, t.positionOf.get(id) / 8);
		}
	}

	@Test
	public void noStashUnitsSaysWhy()
	{
		SectionBuilder.Result r = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Clue scroll (easy)")),
			new SectionBuilder.Options());
		assertEquals(true, titles(r).contains("STASH units: none built, and none of their items in your bank"));
	}

	@Test
	public void stashBuildNoteAndFilledUnits()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.levels.put("Construction", 30);
		o.stashFilled.add("Draynor Village market");
		SectionBuilder.Result c = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Bronze dagger"),
			item(2, "Mithril platebody")), o);
		SectionBuilder.Header easy = c.headers.stream().filter(h -> h.title.equals("STASH - Easy")).findFirst().get();
		assertEquals("2 planks, 10 nails - lvl 27", easy.note);
		assertEquals(false, easy.warn); // 30 >= 27
		SectionBuilder.Header hard = c.headers.stream().filter(h -> h.title.equals("STASH - Hard")).findFirst().orElse(null);
		if (hard != null)
		{
			assertEquals(true, hard.warn); // needs 55
		}
		// a filled unit shows even with none of its items banked, marked filled, without missing-item crosses
		SectionBuilder.RowLabel draynor = c.labels.stream().filter(l -> l.text.equals("Draynor Village market")).findFirst().get();
		assertEquals("filled", draynor.note);
		assertEquals(false, c.ghosts.stream().anyMatch(g -> g.position / 8 == draynor.row));
		// built but empty: shown even with nothing banked, with crosses for what to put in it
		o.stashBuilt.add("Outside the Legends' Guild gates");
		c = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Bronze dagger")), o);
		SectionBuilder.RowLabel legends = c.labels.stream().filter(l -> l.text.equals("Outside the Legends' Guild gates")).findFirst().get();
		assertEquals("built", legends.note); // chart never opened: filled isn't known
		assertEquals(true, titles(c).contains(SectionBuilder.STASH_CHART_NOTICE));
		o.hiddenRecipes.add(SectionBuilder.barHideName(SectionBuilder.STASH_CHART_NOTICE).toLowerCase());
		assertEquals(false, titles(SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Bronze dagger")), o))
			.contains(SectionBuilder.STASH_CHART_NOTICE)); // its "-" hides it
		o.stashChartSeen = true;
		o.stashNotice = false;
		c = SectionBuilder.build(Category.CLUES, Arrays.asList(item(1, "Bronze dagger")), o);
		SectionBuilder.RowLabel legends2 = c.labels.stream().filter(l -> l.text.equals("Outside the Legends' Guild gates")).findFirst().get();
		assertEquals(false, titles(c).contains(SectionBuilder.STASH_CHART_NOTICE));
		assertEquals("built, empty", legends2.note);
		assertEquals(true, c.ghosts.stream().anyMatch(g -> g.position / 8 == legends2.row));
	}

	private static List<String> titles(SectionBuilder.Result r)
	{
		List<String> t = new ArrayList<>();
		r.headers.forEach(h -> t.add(h.title));
		return t;
	}
}
