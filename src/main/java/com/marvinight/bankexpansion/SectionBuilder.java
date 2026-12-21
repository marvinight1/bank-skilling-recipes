package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.client.game.ItemEquipmentStats;

/**
 * Turns the bank's items into a layout: rows of 8 bank slots, with an empty row before each labelled bar.
 * Pure logic, no client calls, so it can be unit-tested; the plugin supplies item info.
 */
final class SectionBuilder
{
	static final int COLUMNS = 8;
	private static final Pattern DOSE = Pattern.compile("^(.*)\\((\\d)\\)$");

	/** What the plugin knows about one bank item. {@code id} is what's in the bank (may be a placeholder). */
	static final class BankItem
	{
		final int id;
		final String name;
		final boolean drinkable;
		final ItemEquipmentStats stats; // null if not equipment
		final Set<String> actions; // inventory right-click options, e.g. "Eat", "Break", "Bury"
		final double weight;

		BankItem(int id, String name, boolean drinkable, ItemEquipmentStats stats)
		{
			this(id, name, stats, drinkable ? Collections.singleton("Drink") : Collections.emptySet(), 0);
		}

		BankItem(int id, String name, ItemEquipmentStats stats, Set<String> actions, double weight)
		{
			this.id = id;
			this.name = name;
			this.drinkable = actions.contains("Drink");
			this.stats = stats;
			this.actions = actions;
			this.weight = weight;
		}

		String lower()
		{
			return name.toLowerCase(Locale.ROOT);
		}
	}

	/** A labelled bar drawn across an empty row. */
	static final class Header
	{
		final int row;
		final String title;

		Header(int row, String title)
		{
			this.row = row;
			this.title = title;
		}
	}

	static final class Result
	{
		final int[] layout;
		final List<Header> headers;
		final Set<Integer> itemIds;
		final Map<Integer, Integer> positionOf;

		Result(int[] layout, List<Header> headers)
		{
			this.layout = layout;
			this.headers = headers;
			this.itemIds = new HashSet<>();
			this.positionOf = new HashMap<>();
			for (int i = 0; i < layout.length; i++)
			{
				if (layout[i] != -1)
				{
					itemIds.add(layout[i]);
					positionOf.put(layout[i], i);
				}
			}
		}
	}

	private final List<int[]> rows = new ArrayList<>();
	private final List<Header> headers = new ArrayList<>();
	private final Set<Integer> used = new HashSet<>();
	private int gearPerSlot = Integer.MAX_VALUE;

	static Result build(Category category, List<BankItem> items)
	{
		return build(category, items, Integer.MAX_VALUE);
	}

	/** @param gearPerSlot how many of the best items per slot and style Gear shows before "Lower tier" */
	static Result build(Category category, List<BankItem> items, int gearPerSlot)
	{
		SectionBuilder b = new SectionBuilder();
		b.gearPerSlot = gearPerSlot;
		switch (category)
		{
			case GEAR:
				b.gear(items);
				break;
			case POTIONS:
				b.potions(items);
				break;
			case HERBLORE:
				b.herblore(items);
				break;
			case JEWELLERY:
				b.jewellery(items);
				break;
			case COSMETIC:
				b.cosmetic(items);
				break;
			case SKILLING:
				b.skilling(items);
				break;
			case PRAYER:
				b.prayer(items);
				break;
			case WEIGHT:
				b.weight(items);
				break;
			case AMMO:
				b.ammo(items);
				break;
			case FOOD:
				b.food(items);
				break;
			case RUNES:
				b.runes(items);
				break;
			case TELEPORTS:
				b.teleports(items);
				break;
			case FARMING:
				b.farming(items);
				break;
		}
		return b.finish();
	}

	// ---------------------------------------------------------------------------------------------- layout helpers

	private void header(String title)
	{
		rows.add(emptyRow());
		headers.add(new Header(rows.size() - 1, title));
	}

	/** Adds one or more rows from a list, wrapping every 8 items. -1 entries are kept as gaps. */
	private void addRows(List<Integer> ids)
	{
		int[] row = emptyRow();
		int col = 0;
		for (int id : ids)
		{
			if (col == COLUMNS)
			{
				rows.add(row);
				row = emptyRow();
				col = 0;
			}
			if (id != -1 && !used.add(id))
			{
				id = -1; // the bank can only show an item once
			}
			row[col++] = id;
		}
		if (col > 0)
		{
			rows.add(row);
		}
	}

	private static int[] emptyRow()
	{
		int[] row = new int[COLUMNS];
		Arrays.fill(row, -1);
		return row;
	}

	private Result finish()
	{
		int[] layout = new int[rows.size() * COLUMNS];
		for (int r = 0; r < rows.size(); r++)
		{
			System.arraycopy(rows.get(r), 0, layout, r * COLUMNS, COLUMNS);
		}
		return new Result(layout, headers);
	}

	private static Map<String, Integer> byName(List<BankItem> items)
	{
		Map<String, Integer> map = new HashMap<>();
		for (BankItem item : items)
		{
			map.putIfAbsent(item.name.toLowerCase(Locale.ROOT), item.id);
		}
		return map;
	}

	private static int find(Map<String, Integer> byName, String name)
	{
		return byName.getOrDefault(name.toLowerCase(Locale.ROOT), -1);
	}

	// ---------------------------------------------------------------------------------------------------- gear

	enum Style
	{
		MAGIC("Magic"), RANGED("Ranged"), MELEE("Melee"), ANY("Any style");

		final String title;

		Style(String title)
		{
			this.title = title;
		}
	}

	// Equipment slots in the order rows are shown: head, cape, neck, ammo, weapon, shield, body, legs, hands, feet, ring
	private static final int[] SLOT_ORDER = {0, 1, 2, 13, 3, 5, 4, 7, 9, 10, 12};

	static int magicScore(ItemEquipmentStats s)
	{
		return s.getAmagic() + Math.round(s.getMdmg() * 3);
	}

	static int rangedScore(ItemEquipmentStats s)
	{
		return s.getArange() + s.getRstr() * 2;
	}

	static int meleeScore(ItemEquipmentStats s)
	{
		return Math.max(s.getAstab(), Math.max(s.getAslash(), s.getAcrush())) + s.getStr();
	}

	/** No combat bonus of any kind: party hats, masks, costumes, skilling outfits... */
	static boolean isCosmetic(ItemEquipmentStats s)
	{
		return s.getAstab() == 0 && s.getAslash() == 0 && s.getAcrush() == 0 && s.getAmagic() == 0 && s.getArange() == 0
			&& s.getDstab() == 0 && s.getDslash() == 0 && s.getDcrush() == 0 && s.getDmagic() == 0 && s.getDrange() == 0
			&& s.getStr() == 0 && s.getRstr() == 0 && s.getMdmg() == 0 && s.getPrayer() == 0;
	}

	static Style styleOf(ItemEquipmentStats s)
	{
		int mage = magicScore(s);
		int range = rangedScore(s);
		int melee = meleeScore(s);
		int best = Math.max(mage, Math.max(range, melee));
		if (best <= 0)
		{
			// No offensive bonus at all: armour with magic and ranged penalties is melee armour (rune, bandos...)
			if (s.getAmagic() < 0 && s.getArange() < 0)
			{
				return Style.MELEE;
			}
			// Defence-only items go by their main defence, e.g. elemental/mind shield (+magic defence only)
			int meleeDef = Math.max(s.getDstab(), Math.max(s.getDslash(), s.getDcrush()));
			if (s.getDmagic() > 0 && s.getDmagic() >= meleeDef && s.getDmagic() >= s.getDrange())
			{
				return Style.MAGIC;
			}
			return Style.ANY;
		}
		int winners = (mage == best ? 1 : 0) + (range == best ? 1 : 0) + (melee == best ? 1 : 0);
		if (winners > 1)
		{
			return Style.ANY; // e.g. amulet of glory, +equal bonuses everywhere
		}
		return mage == best ? Style.MAGIC : range == best ? Style.RANGED : Style.MELEE;
	}

	static int score(Style style, ItemEquipmentStats s)
	{
		switch (style)
		{
			case MAGIC:
				return magicScore(s);
			case RANGED:
				return rangedScore(s);
			case MELEE:
				return meleeScore(s);
			default:
				return Math.max(magicScore(s), Math.max(rangedScore(s), meleeScore(s))) + s.getPrayer();
		}
	}

	private void gear(List<BankItem> items)
	{
		Map<Style, List<BankItem>> byStyle = new EnumMap<>(Style.class);
		for (BankItem item : items)
		{
			if (item.stats == null || isCosmetic(item.stats))
			{
				continue; // cosmetics and stat-less skilling gear have their own tabs
			}
			byStyle.computeIfAbsent(styleOf(item.stats), k -> new ArrayList<>()).add(item);
		}

		List<Integer> lowerTier = new ArrayList<>();
		for (Style style : Style.values())
		{
			List<BankItem> list = byStyle.get(style);
			if (list == null)
			{
				continue;
			}
			// Best for attack first, then the best of the rest for defence; everything else is lower tier
			Set<Integer> shown = new HashSet<>();
			slotRows(style.title + " - attack", list, it -> score(style, it.stats), shown);
			slotRows(style.title + " - defence", list, it -> totalDefence(it.stats), shown);
			for (BankItem it : list)
			{
				if (!shown.contains(it.id))
				{
					lowerTier.add(it.id);
				}
			}
		}
		if (!lowerTier.isEmpty())
		{
			header("Lower tier");
			addRows(lowerTier);
		}
	}

	/** One labelled part: per slot, the best few items (by score > 0) not already shown. */
	private void slotRows(String title, List<BankItem> items, java.util.function.ToIntFunction<BankItem> score, Set<Integer> shown)
	{
		List<List<Integer>> rows = new ArrayList<>();
		for (int slot : SLOT_ORDER)
		{
			List<BankItem> slotItems = new ArrayList<>();
			for (BankItem it : items)
			{
				if (it.stats.getSlot() == slot && !shown.contains(it.id) && score.applyAsInt(it) > 0)
				{
					slotItems.add(it);
				}
			}
			slotItems.sort(Comparator.<BankItem>comparingInt(it -> -score.applyAsInt(it)).thenComparing(it -> it.name));
			List<Integer> ids = new ArrayList<>();
			for (int n = 0; n < slotItems.size() && n < gearPerSlot; n++)
			{
				ids.add(slotItems.get(n).id);
				shown.add(slotItems.get(n).id);
			}
			if (!ids.isEmpty())
			{
				rows.add(ids);
			}
		}
		if (rows.isEmpty())
		{
			return;
		}
		header(title);
		rows.forEach(this::addRows);
	}

	private void cosmetic(List<BankItem> items)
	{
		Map<Integer, List<BankItem>> bySlot = new HashMap<>();
		for (BankItem item : items)
		{
			if (item.stats != null && isCosmetic(item.stats) && !WikiLists.contains(WikiLists.SKILLING_EQUIPMENT, item.name))
			{
				bySlot.computeIfAbsent(item.stats.getSlot(), k -> new ArrayList<>()).add(item);
			}
		}
		String[] titles = {"Head", "Cape", "Neck", "Ammo", "Weapon", "Shield", "Body", "Legs", "Hands", "Feet", "Ring"};
		for (int i = 0; i < SLOT_ORDER.length; i++)
		{
			List<BankItem> list = bySlot.get(SLOT_ORDER[i]);
			if (list == null)
			{
				continue;
			}
			header(titles[i]);
			list.sort(Comparator.comparing(it -> it.name));
			List<Integer> ids = new ArrayList<>();
			list.forEach(it -> ids.add(it.id));
			addRows(ids);
		}
	}

	// ------------------------------------------------------------------------------------------------- potions

	enum PotionGroup
	{
		COMBAT("Combat"), RESTORE("Prayer & restore"), PROTECTION("Anti-fire, poison & venom"), OTHER("Skilling & other");

		final String title;

		PotionGroup(String title)
		{
			this.title = title;
		}
	}

	static PotionGroup groupOf(String family)
	{
		String f = family.toLowerCase(Locale.ROOT);
		if (f.contains("anti") || f.contains("antidote"))
		{
			return PotionGroup.PROTECTION;
		}
		if (f.contains("prayer") || f.contains("restore") || f.contains("brew") || f.contains("sanfew")
			|| f.contains("menaphite"))
		{
			return PotionGroup.RESTORE;
		}
		if (f.contains("attack") || f.contains("strength") || f.contains("defence") || f.contains("ranging")
			|| f.contains("magic") || f.contains("combat") || f.contains("bastion") || f.contains("battlemage"))
		{
			return PotionGroup.COMBAT;
		}
		return PotionGroup.OTHER;
	}

	private void potions(List<BankItem> items)
	{
		// family -> dose (1..4) -> item id
		Map<String, int[]> families = new LinkedHashMap<>();
		for (BankItem item : items)
		{
			if (!item.drinkable)
			{
				continue;
			}
			Matcher m = DOSE.matcher(item.name);
			if (!m.matches())
			{
				continue;
			}
			int dose = Integer.parseInt(m.group(2));
			if (dose < 1 || dose > 4)
			{
				continue;
			}
			int[] doses = families.computeIfAbsent(m.group(1).trim(), k -> new int[]{-1, -1, -1, -1});
			doses[4 - dose] = item.id; // column 0 = 4 doses ... column 3 = 1 dose
		}

		Map<PotionGroup, List<String>> grouped = new EnumMap<>(PotionGroup.class);
		for (String family : families.keySet())
		{
			grouped.computeIfAbsent(groupOf(family), k -> new ArrayList<>()).add(family);
		}
		for (PotionGroup group : PotionGroup.values())
		{
			List<String> list = grouped.get(group);
			if (list == null)
			{
				continue;
			}
			header(group.title);
			list.sort(String::compareToIgnoreCase);
			for (String family : list)
			{
				int[] doses = families.get(family);
				addRows(Arrays.asList(doses[0], doses[1], doses[2], doses[3]));
			}
		}
	}

	// ----------------------------------------------------------------------------------------------- jewellery

	private static final int SLOT_NECK = 2;
	private static final int SLOT_HANDS = 9;
	private static final int SLOT_RING = 12;
	private static final Pattern CHARGES = Pattern.compile("^(.*?)\\s*\\((t?)(\\d+)\\)$");

	private static boolean isJewellery(BankItem item)
	{
		if (item.stats == null)
		{
			return false;
		}
		int slot = item.stats.getSlot();
		String n = item.name.toLowerCase(Locale.ROOT);
		return slot == SLOT_NECK || slot == SLOT_RING || (slot == SLOT_HANDS && n.contains("bracelet"));
	}

	private void jewellery(List<BankItem> items)
	{
		// Charged teleport jewellery: family -> charges -> id, plus the uncharged version if present
		Map<String, Map<Integer, Integer>> charged = new LinkedHashMap<>();
		List<BankItem> plain = new ArrayList<>();
		for (BankItem item : items)
		{
			if (!isJewellery(item))
			{
				continue;
			}
			Matcher m = CHARGES.matcher(item.name);
			if (m.matches())
			{
				String family = m.group(1).trim() + (m.group(2).isEmpty() ? "" : " (t)");
				charged.computeIfAbsent(family, k -> new HashMap<>()).put(Integer.parseInt(m.group(3)), item.id);
			}
			else
			{
				plain.add(item);
			}
		}

		if (!charged.isEmpty())
		{
			header("Teleport jewellery");
			List<String> families = new ArrayList<>(charged.keySet());
			families.sort(String::compareToIgnoreCase);
			for (String family : families)
			{
				Map<Integer, Integer> byCharge = charged.get(family);
				int max = byCharge.keySet().stream().max(Integer::compare).orElse(1);
				List<Integer> row = new ArrayList<>();
				for (int c = max; c >= 1 && row.size() < COLUMNS - 1; c--)
				{
					row.add(byCharge.getOrDefault(c, -1));
				}
				// Uncharged version ("Amulet of glory") at the end of the row
				String base = family.endsWith(" (t)") ? family.substring(0, family.length() - 4) : family;
				for (BankItem p : plain)
				{
					if (p.name.equalsIgnoreCase(base))
					{
						row.add(p.id);
						break;
					}
				}
				addRows(row);
			}
		}

		String[] titles = {"Amulets & necklaces", "Rings", "Bracelets"};
		int[] slots = {SLOT_NECK, SLOT_RING, SLOT_HANDS};
		for (int i = 0; i < slots.length; i++)
		{
			int slot = slots[i];
			List<BankItem> list = new ArrayList<>();
			for (BankItem p : plain)
			{
				if (p.stats.getSlot() == slot && !used.contains(p.id))
				{
					list.add(p);
				}
			}
			if (list.isEmpty())
			{
				continue;
			}
			header(titles[i]);
			list.sort(Comparator.<BankItem>comparingInt(it -> -score(Style.ANY, it.stats)).thenComparing(it -> it.name));
			List<Integer> ids = new ArrayList<>();
			list.forEach(it -> ids.add(it.id));
			addRows(ids);
		}
	}

	// ------------------------------------------------------------------------------------- more stat-based tabs

	private static final String[] SLOT_TITLES = {"Head", "Cape", "Neck", "Ammo", "Weapon", "Shield", "Body", "Legs", "Hands", "Feet", "Ring"};

	static int totalDefence(ItemEquipmentStats s)
	{
		return s.getDstab() + s.getDslash() + s.getDcrush() + s.getDmagic() + s.getDrange();
	}

	/** One bar per slot, items sorted by {@code score} (highest first); the best few per slot, rest under "Lower tier". */
	private void bySlot(List<BankItem> items, java.util.function.ToDoubleFunction<BankItem> score, boolean limit)
	{
		Map<Integer, List<BankItem>> slots = new HashMap<>();
		for (BankItem item : items)
		{
			slots.computeIfAbsent(item.stats.getSlot(), k -> new ArrayList<>()).add(item);
		}
		List<Integer> lowerTier = new ArrayList<>();
		for (int i = 0; i < SLOT_ORDER.length; i++)
		{
			List<BankItem> list = slots.get(SLOT_ORDER[i]);
			if (list == null)
			{
				continue;
			}
			list.sort(Comparator.<BankItem>comparingDouble(it -> -score.applyAsDouble(it)).thenComparing(it -> it.name));
			header(SLOT_TITLES[i]);
			List<Integer> ids = new ArrayList<>();
			for (int n = 0; n < list.size(); n++)
			{
				(!limit || n < gearPerSlot ? ids : lowerTier).add(list.get(n).id);
			}
			addRows(ids);
		}
		if (!lowerTier.isEmpty())
		{
			header("Lower tier");
			addRows(lowerTier);
		}
	}

	private void skilling(List<BankItem> items)
	{
		List<BankItem> list = new ArrayList<>();
		for (BankItem item : items)
		{
			if (item.stats != null && WikiLists.contains(WikiLists.SKILLING_EQUIPMENT, item.name))
			{
				list.add(item);
			}
		}
		bySlot(list, it -> 0, false); // grouped by slot, alphabetical
	}

	private static final String[] PRAYER_SUPPLIES = {"prayer potion", "super restore", "sanfew serum", "prayer regeneration",
		"moonlight potion", "blighted super restore", "holy wrench", "prayer cape", "ancient mix", "zamorak brew"};

	private void prayer(List<BankItem> items)
	{
		List<BankItem> gear = new ArrayList<>();
		List<Integer> bones = new ArrayList<>();
		List<BankItem> supplies = new ArrayList<>();
		for (BankItem item : items)
		{
			String n = item.lower();
			if (item.stats != null && item.stats.getPrayer() > 0)
			{
				gear.add(item);
			}
			else if (item.actions.contains("Bury") || item.actions.contains("Scatter") || n.endsWith(" bones") || n.endsWith(" ashes")
				|| n.equals("bones") || n.endsWith("ensouled head") || n.startsWith("ensouled "))
			{
				bones.add(item.id);
			}
			else if (Arrays.stream(PRAYER_SUPPLIES).anyMatch(n::startsWith))
			{
				supplies.add(item);
			}
		}
		bySlot(gear, it -> it.stats.getPrayer(), false);
		if (!bones.isEmpty())
		{
			header("Bones & ashes");
			addRows(bones);
		}
		if (!supplies.isEmpty())
		{
			header("Prayer supplies");
			supplies.sort(Comparator.comparing(it -> it.name));
			List<Integer> ids = new ArrayList<>();
			supplies.forEach(it -> ids.add(it.id));
			addRows(ids);
		}
	}

	private void weight(List<BankItem> items)
	{
		List<BankItem> list = new ArrayList<>();
		for (BankItem item : items)
		{
			if (item.stats != null && item.weight < 0)
			{
				list.add(item);
			}
		}
		bySlot(list, it -> -it.weight, false); // lightest (most negative) first
	}

	private static boolean isThrown(String n)
	{
		return n.contains(" dart") || n.contains("javelin") || n.contains("throwing") || n.contains(" knife")
			|| n.contains("thrownaxe") || n.contains("chinchompa") || n.contains("toktz-xil-ul");
	}

	private void ammo(List<BankItem> items)
	{
		List<BankItem> arrows = new ArrayList<>();
		List<BankItem> bolts = new ArrayList<>();
		List<BankItem> thrown = new ArrayList<>();
		List<BankItem> other = new ArrayList<>();
		for (BankItem item : items)
		{
			if (item.stats == null)
			{
				continue;
			}
			String n = item.lower();
			int slot = item.stats.getSlot();
			if (slot == 3 && isThrown(n))
			{
				thrown.add(item);
			}
			else if (slot == 13)
			{
				if (n.contains("arrow") || n.contains("brutal"))
				{
					arrows.add(item);
				}
				else if (n.contains("bolt"))
				{
					bolts.add(item);
				}
				else if (isThrown(n))
				{
					thrown.add(item);
				}
				else
				{
					other.add(item);
				}
			}
		}
		String[] titles = {"Arrows", "Bolts", "Darts & thrown", "Other ammo & blessings"};
		List<List<BankItem>> groups = Arrays.asList(arrows, bolts, thrown, other);
		for (int i = 0; i < titles.length; i++)
		{
			List<BankItem> list = groups.get(i);
			if (list.isEmpty())
			{
				continue;
			}
			list.sort(Comparator.<BankItem>comparingInt(it -> -it.stats.getRstr()).thenComparing(it -> it.name));
			header(titles[i]);
			List<Integer> ids = new ArrayList<>();
			list.forEach(it -> ids.add(it.id));
			addRows(ids);
		}
	}

	private void simpleBar(String title, List<BankItem> list)
	{
		if (list.isEmpty())
		{
			return;
		}
		list.sort(Comparator.comparing(it -> it.name));
		header(title);
		List<Integer> ids = new ArrayList<>();
		list.forEach(it -> ids.add(it.id));
		addRows(ids);
	}

	private void food(List<BankItem> items)
	{
		List<BankItem> list = new ArrayList<>();
		for (BankItem item : items)
		{
			if (item.actions.contains("Eat"))
			{
				list.add(item);
			}
		}
		simpleBar("Food", list);
	}

	private static final List<String> ELEMENTAL = Arrays.asList("air", "water", "earth", "fire", "mist", "dust", "mud", "smoke",
		"steam", "lava");

	private void runes(List<BankItem> items)
	{
		List<BankItem> elemental = new ArrayList<>();
		List<BankItem> catalytic = new ArrayList<>();
		List<BankItem> pouches = new ArrayList<>();
		for (BankItem item : items)
		{
			String n = item.lower();
			if (n.endsWith(" rune") && !n.contains("essence"))
			{
				String kind = n.substring(0, n.length() - " rune".length());
				(ELEMENTAL.contains(kind) ? elemental : catalytic).add(item);
			}
			else if (n.contains("rune pouch"))
			{
				pouches.add(item);
			}
		}
		simpleBar("Elemental & combination runes", elemental);
		simpleBar("Catalytic runes", catalytic);
		simpleBar("Rune pouches", pouches);
	}

	private void teleports(List<BankItem> items)
	{
		List<BankItem> tablets = new ArrayList<>();
		List<BankItem> scrolls = new ArrayList<>();
		List<BankItem> other = new ArrayList<>();
		for (BankItem item : items)
		{
			boolean tablet = WikiLists.contains(WikiLists.MAGIC_TABLETS, item.name);
			boolean teleport = WikiLists.contains(WikiLists.TELEPORT_ITEMS, item.name);
			if (!tablet && !teleport)
			{
				continue;
			}
			if (isJewellery(item))
			{
				continue; // teleport jewellery lives in the Jewellery tab
			}
			if (tablet && item.lower().contains("teleport") || tablet && teleport)
			{
				tablets.add(item);
			}
			else if (teleport && item.actions.contains("Read"))
			{
				scrolls.add(item);
			}
			else if (teleport)
			{
				other.add(item);
			}
		}
		simpleBar("Teleport tablets", tablets);
		simpleBar("Teleport scrolls", scrolls);
		simpleBar("Other teleports", other);
	}

	private static final List<String> FARMING_TOOLS = Arrays.asList("rake", "seed dibber", "spade", "secateurs",
		"magic secateurs", "gardening trowel", "plant cure", "bottomless compost bucket", "plant pot", "filled plant pot",
		"empty plant pot", "watering can", "gricoller's can", "basket", "empty sack");

	private void farming(List<BankItem> items)
	{
		Map<String, Integer> herbSeeds = new HashMap<>();
		for (HerbloreTable.Herb herb : HerbloreTable.HERBS)
		{
			herbSeeds.put(herb.seed.toLowerCase(Locale.ROOT), 1);
		}
		List<BankItem> seeds = new ArrayList<>();
		List<BankItem> saplings = new ArrayList<>();
		List<BankItem> compost = new ArrayList<>();
		List<BankItem> tools = new ArrayList<>();
		for (BankItem item : items)
		{
			String n = item.lower();
			if (n.endsWith(" seed") || n.endsWith(" seeds") || n.endsWith(" spore"))
			{
				seeds.add(item);
			}
			else if (n.endsWith("sapling") || n.endsWith("seedling"))
			{
				saplings.add(item);
			}
			else if (n.contains("compost") && !n.contains("bucket") || n.equals("supercompost") || n.equals("ultracompost"))
			{
				compost.add(item);
			}
			else if (FARMING_TOOLS.contains(n) || n.startsWith("watering can") || n.startsWith("gricoller"))
			{
				tools.add(item);
			}
		}
		simpleBar("Seeds", seeds);
		simpleBar("Saplings", saplings);
		simpleBar("Compost", compost);
		simpleBar("Tools", tools);
	}

	// ------------------------------------------------------------------------------------------------ herblore

	private void herblore(List<BankItem> items)
	{
		Map<String, Integer> byName = byName(items);
		boolean headed = false;
		for (HerbloreTable.Herb herb : HerbloreTable.HERBS)
		{
			List<List<Integer>> herbRows = new ArrayList<>();
			for (int i = 0; i < herb.recipes.size(); i++)
			{
				HerbloreTable.Recipe recipe = herb.recipes.get(i);
				List<Integer> row = new ArrayList<>();
				if (i == 0)
				{
					row.add(find(byName, herb.seed));
					row.add(find(byName, herb.grimy));
					row.add(find(byName, herb.clean));
					row.add(find(byName, herb.unf));
				}
				else
				{
					row.addAll(Arrays.asList(-1, -1, -1, -1));
				}
				row.add(find(byName, recipe.secondary));
				// Herblore makes 3-dose potions; other doses live in the Potions view
				row.add(find(byName, recipe.potion + "(3)"));
				if (row.stream().anyMatch(id -> id != -1 && !used.contains(id)))
				{
					herbRows.add(row);
				}
			}
			if (herbRows.isEmpty())
			{
				continue;
			}
			if (!headed)
			{
				header("Herbs:  seed - grimy - clean - unf - secondary - potion");
				headed = true;
			}
			herbRows.forEach(this::addRows);
		}

		List<Integer> supplies = new ArrayList<>();
		for (String name : HerbloreTable.SUPPLIES)
		{
			int id = find(byName, name);
			if (id != -1 && !used.contains(id) && !supplies.contains(id))
			{
				supplies.add(id);
			}
		}
		if (!supplies.isEmpty())
		{
			header("Supplies & secondaries");
			addRows(supplies);
		}
	}
}
