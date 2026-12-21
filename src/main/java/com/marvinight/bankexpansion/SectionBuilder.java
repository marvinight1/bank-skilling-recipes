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

		final int quantity; // 0 for an empty placeholder
		final boolean tradeable;
		final long gePrice; // per item
		final int haPrice;

		BankItem(int id, String name, ItemEquipmentStats stats, Set<String> actions, double weight)
		{
			this(id, name, stats, actions, weight, 1, true, 0, 0);
		}

		BankItem(int id, String name, ItemEquipmentStats stats, Set<String> actions, double weight,
			int quantity, boolean tradeable, long gePrice, int haPrice)
		{
			this.id = id;
			this.name = name;
			this.drinkable = actions.contains("Drink");
			this.stats = stats;
			this.actions = actions;
			this.weight = weight;
			this.quantity = quantity;
			this.tradeable = tradeable;
			this.gePrice = gePrice;
			this.haPrice = haPrice;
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
	private Options options = new Options();

	/** Settings that affect layouts. */
	static final class Options
	{
		int gearPerSlot = Integer.MAX_VALUE;
		String bisBoss; // boss picked in the Boss BiS tab
		long natureRunePrice = 0; // rune cost of one high alch cast (nature rune, plus fire runes if counted)
	}

	static Result build(Category category, List<BankItem> items)
	{
		return build(category, items, Integer.MAX_VALUE);
	}

	/** @param gearPerSlot how many of the best items per slot the style tabs show before "Lower tier" */
	static Result build(Category category, List<BankItem> items, int gearPerSlot)
	{
		Options o = new Options();
		o.gearPerSlot = gearPerSlot;
		return build(category, items, o);
	}

	static Result build(Category category, List<BankItem> items, Options options)
	{
		SectionBuilder b = new SectionBuilder();
		b.options = options;
		b.gearPerSlot = options.gearPerSlot;
		b.index(items);
		switch (category)
		{
			case MELEE:
				b.styleTab(items, Style.MELEE);
				break;
			case RANGED:
				b.styleTab(items, Style.RANGED);
				break;
			case MAGIC:
				b.styleTab(items, Style.MAGIC);
				break;
			case BIS:
				b.bis(items);
				break;
			case SKILLS:
				b.skills(items);
				break;
			case POH:
				b.poh();
				break;
			case QUEST:
				b.listTab(items, "quest_items", "Quest items");
				break;
			case CLUES:
				b.clues(items);
				break;
			case UNTRADEABLE:
				b.untradeable(items);
				break;
			case ALCH:
				b.alch(items);
				break;
			case VALUABLE:
				b.valuable(items);
				break;
			case PLACEHOLDERS:
				b.placeholders(items);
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

	private static final List<String> ALLOTMENT = Arrays.asList("potato", "onion", "cabbage", "tomato", "sweetcorn",
		"strawberry", "watermelon", "snape grass");
	private static final List<String> HOPS = Arrays.asList("barley", "hammerstone", "asgarnian", "jute", "yanillian",
		"krandorian", "wildblood", "flax", "hemp", "cotton");
	private static final List<String> FLOWERS = Arrays.asList("marigold", "rosemary", "nasturtium", "woad", "limpwurt",
		"white lily");
	private static final List<String> BUSHES = Arrays.asList("redberry", "cadavaberry", "dwellberry", "jangerberry",
		"whiteberry", "poison ivy");
	private static final List<String> FRUIT_TREES = Arrays.asList("apple", "banana", "orange", "curry", "pineapple",
		"papaya", "palm", "dragonfruit", "lemon", "lime", "coconut");
	private static final List<String> TREES = Arrays.asList("acorn", "willow", "maple", "yew", "magic", "teak",
		"mahogany", "camphor", "ironwood", "rosewood", "redwood", "calquat", "celastrus", "spirit", "crystal",
		"hespori", "cactus", "potato cactus", "grape", "belladonna", "mushroom", "seaweed");

	private static boolean startsWithAny(String n, List<String> words)
	{
		for (String w : words)
		{
			if (n.startsWith(w))
			{
				return true;
			}
		}
		return false;
	}

	/** Seeds grouped by the patch they go in (OSRS Wiki seed list), then saplings, compost and tools. */
	private void farming(List<BankItem> items)
	{
		Set<String> herbSeeds = new HashSet<>();
		for (HerbloreTable.Herb herb : HerbloreTable.HERBS)
		{
			herbSeeds.add(herb.seed.toLowerCase(Locale.ROOT));
		}
		String[] titles = {"Herb seeds", "Allotment seeds", "Hops seeds", "Flower seeds", "Bush seeds", "Fruit tree seeds",
			"Tree & special seeds", "Saplings", "Compost", "Tools"};
		List<List<BankItem>> groups = new ArrayList<>();
		for (int i = 0; i < titles.length; i++)
		{
			groups.add(new ArrayList<>());
		}
		for (BankItem item : items)
		{
			String n = item.lower();
			boolean seed = WikiLists.contains("seeds", item.name) || n.endsWith(" seed") || n.endsWith(" seeds")
				|| n.endsWith(" spore") || n.equals("acorn");
			int g;
			if (n.endsWith("sapling") || n.endsWith("seedling"))
			{
				g = 7;
			}
			else if (seed && herbSeeds.contains(n))
			{
				g = 0;
			}
			else if (seed && startsWithAny(n, ALLOTMENT))
			{
				g = 1;
			}
			else if (seed && startsWithAny(n, HOPS))
			{
				g = 2;
			}
			else if (seed && startsWithAny(n, FLOWERS))
			{
				g = 3;
			}
			else if (seed && startsWithAny(n, BUSHES))
			{
				g = 4;
			}
			else if (seed && startsWithAny(n, FRUIT_TREES))
			{
				g = 5;
			}
			else if (seed)
			{
				g = 6;
			}
			else if (n.contains("compost") && !n.contains("bucket") || n.equals("supercompost") || n.equals("ultracompost"))
			{
				g = 8;
			}
			else if (FARMING_TOOLS.contains(n) || n.startsWith("watering can") || n.startsWith("gricoller")
				|| n.contains("compost bucket"))
			{
				g = 9;
			}
			else
			{
				continue;
			}
			groups.get(g).add(item);
		}
		for (int i = 0; i < titles.length; i++)
		{
			simpleBar(titles[i], groups.get(i));
		}
	}

	// --------------------------------------------------------------------------------------- name lookups

	private final Map<String, Integer> exactName = new HashMap<>();
	private final Map<String, Integer> looseName = new HashMap<>();

	private void index(List<BankItem> items)
	{
		for (BankItem item : items)
		{
			exactName.putIfAbsent(item.lower(), item.id);
			looseName.putIfAbsent(WikiLists.normalize(item.name), item.id);
		}
	}

	/** Bank item for a wiki name: exact name first, then ignoring "(...)" suffixes. -1 if not in the bank. */
	private int lookup(String wikiName)
	{
		String lower = wikiName.toLowerCase(Locale.ROOT);
		Integer id = exactName.get(lower);
		if (id == null)
		{
			id = looseName.get(WikiLists.normalize(wikiName));
		}
		return id == null ? -1 : id;
	}

	private static List<Integer> ids(List<BankItem> list)
	{
		List<Integer> out = new ArrayList<>();
		list.forEach(it -> out.add(it.id));
		return out;
	}

	// ------------------------------------------------------------------------------- melee / ranged / magic

	/** Equipment slots in the game's own order, split over two rows of the bank (8 + 3). */
	private static final int[] EQUIP_ORDER = {0, 1, 2, 13, 3, 5, 4, 7, 9, 10, 12};

	/**
	 * One style: a best-in-slot set for attack (one item per slot, equipment order, gaps where you have nothing),
	 * a best-in-slot set for defence from what's left, then more options per slot, then the rest.
	 */
	private void styleTab(List<BankItem> items, Style style)
	{
		List<BankItem> own = new ArrayList<>();
		List<BankItem> candidates = new ArrayList<>();
		for (BankItem item : items)
		{
			if (item.stats == null || isCosmetic(item.stats))
			{
				continue;
			}
			Style s = styleOf(item.stats);
			if (s == style)
			{
				own.add(item);
				candidates.add(item);
			}
			else if (s == Style.ANY)
			{
				candidates.add(item); // glory, rings of wealth... can be best in slot for any style
			}
		}
		if (candidates.isEmpty())
		{
			return;
		}
		bisSet("Best in slot - attack", candidates, it -> score(style, it.stats));
		bisSet("Best in slot - defence", own, it -> totalDefence(it.stats));

		List<List<Integer>> more = new ArrayList<>();
		for (int slot : EQUIP_ORDER)
		{
			List<BankItem> slotItems = new ArrayList<>();
			for (BankItem it : own)
			{
				if (it.stats.getSlot() == slot && !used.contains(it.id))
				{
					slotItems.add(it);
				}
			}
			slotItems.sort(Comparator.<BankItem>comparingInt(it -> -score(style, it.stats))
				.thenComparingInt(it -> -totalDefence(it.stats)).thenComparing(it -> it.name));
			List<Integer> row = new ArrayList<>();
			for (int n = 0; n < slotItems.size() && n < gearPerSlot; n++)
			{
				row.add(slotItems.get(n).id);
			}
			if (!row.isEmpty())
			{
				more.add(row);
			}
		}
		if (!more.isEmpty())
		{
			header("More options (by slot)");
			more.forEach(this::addRows);
		}
		List<Integer> rest = new ArrayList<>();
		for (BankItem it : own)
		{
			if (!used.contains(it.id) && !rest.contains(it.id))
			{
				rest.add(it.id);
			}
		}
		if (!rest.isEmpty())
		{
			header("Lower tier");
			addRows(rest);
		}
	}

	/** A set row in equipment order: the best item per slot by {@code score} (> 0), a gap where there is none. */
	private void bisSet(String title, List<BankItem> items, java.util.function.ToIntFunction<BankItem> score)
	{
		List<Integer> set = new ArrayList<>();
		boolean any = false;
		for (int slot : EQUIP_ORDER)
		{
			BankItem best = null;
			for (BankItem it : items)
			{
				if (it.stats.getSlot() == slot && !used.contains(it.id) && score.applyAsInt(it) > 0
					&& (best == null || score.applyAsInt(it) > score.applyAsInt(best)))
				{
					best = it;
				}
			}
			set.add(best == null ? -1 : best.id);
			any |= best != null;
		}
		if (!any)
		{
			return;
		}
		header(title);
		addRows(set);
	}

	// ---------------------------------------------------------------------------------------------- boss BiS

	private static final List<String> BIS_SLOTS = Arrays.asList("head", "cape", "neck", "ammo", "weapon", "shield",
		"body", "legs", "hands", "feet", "ring", "special");

	/** The wiki's recommended equipment for the picked boss, per setup and slot, showing only what you own. */
	private void bis(List<BankItem> items)
	{
		String boss = options.bisBoss;
		if (boss == null)
		{
			return;
		}
		for (WikiLists.BisSetup setup : WikiLists.bis())
		{
			if (!setup.boss.equalsIgnoreCase(boss))
			{
				continue;
			}
			List<List<Integer>> rows = new ArrayList<>();
			for (String slot : BIS_SLOTS)
			{
				List<List<String>> levels = setup.slots.get(slot);
				if (levels == null)
				{
					continue;
				}
				List<Integer> row = new ArrayList<>();
				for (List<String> level : levels)
				{
					for (String name : level)
					{
						int id = lookup(name);
						if (id != -1 && !row.contains(id) && !used.contains(id) && row.size() < COLUMNS)
						{
							row.add(id); // best preference first, left to right
						}
					}
				}
				if (!row.isEmpty())
				{
					rows.add(row);
				}
			}
			if (rows.isEmpty())
			{
				continue;
			}
			header(setup.style);
			rows.forEach(this::addRows);
		}
	}

	// ------------------------------------------------------------------------------------------------ skills

	/** Wiki lists of tools and materials shown under each skill, after its outfits and special items. */
	private static final Map<String, List<String>> SKILL_LISTS = new HashMap<>();

	static
	{
		SKILL_LISTS.put("Mining", Arrays.asList("pickaxes", "ores", "gems"));
		SKILL_LISTS.put("Woodcutting", Arrays.asList("axes", "logs"));
		SKILL_LISTS.put("Fishing", Arrays.asList("fishing_equipment", "fish"));
		SKILL_LISTS.put("Smithing", Collections.singletonList("metal_bars"));
		SKILL_LISTS.put("Fletching", Arrays.asList("bolt_tips", "unf_bolts"));
		SKILL_LISTS.put("Prayer", Collections.singletonList("bones"));
		SKILL_LISTS.put("Herblore", Collections.singletonList("herbs"));
	}

	/** One bar per skill: each outfit as one row (wiki order), then special items, tools and materials. */
	private void skills(List<BankItem> items)
	{
		for (Map.Entry<String, WikiLists.SkillData> e : WikiLists.skills().entrySet())
		{
			List<List<Integer>> rows = new ArrayList<>();
			for (WikiLists.NamedSet outfit : e.getValue().outfits)
			{
				List<Integer> row = new ArrayList<>();
				for (String piece : outfit.pieces)
				{
					int id = lookup(piece);
					if (id != -1 && !row.contains(id) && !used.contains(id))
					{
						row.add(id);
					}
				}
				if (!row.isEmpty())
				{
					rows.add(row);
				}
			}
			List<Integer> extra = new ArrayList<>();
			for (String name : e.getValue().items)
			{
				int id = lookup(name);
				if (id != -1 && !extra.contains(id))
				{
					extra.add(id);
				}
			}
			for (String list : SKILL_LISTS.getOrDefault(e.getKey(), Collections.emptyList()))
			{
				for (BankItem it : items)
				{
					if (WikiLists.contains(list, it.name) && !extra.contains(it.id))
					{
						extra.add(it.id);
					}
				}
			}
			extra.removeIf(used::contains);
			for (List<Integer> r : rows)
			{
				extra.removeAll(r);
			}
			if (rows.isEmpty() && extra.isEmpty())
			{
				continue;
			}
			header(e.getKey());
			rows.forEach(this::addRows);
			if (!extra.isEmpty())
			{
				addRows(extra);
			}
		}
	}

	// ------------------------------------------------------------------------------------------- POH storage

	/** Everything a costume room can hold: one bar per box (and treasure chest tier), one row per set. */
	private void poh()
	{
		for (Map.Entry<String, List<WikiLists.NamedSet>> e : WikiLists.storage().entrySet())
		{
			String lastTitle = null;
			for (WikiLists.NamedSet set : e.getValue())
			{
				List<Integer> row = new ArrayList<>();
				for (String piece : set.pieces)
				{
					int id = lookup(piece);
					if (id != -1 && !row.contains(id) && !used.contains(id))
					{
						row.add(id);
					}
				}
				if (row.isEmpty())
				{
					continue;
				}
				String title = e.getKey() + (set.heading != null && e.getKey().equals("Treasure chest") ? " - " + set.heading : "");
				if (!title.equals(lastTitle))
				{
					header(title);
					lastTitle = title;
				}
				addRows(row);
			}
		}
	}

	// ----------------------------------------------------------------------------------- lists and money

	private void listTab(List<BankItem> items, String list, String title)
	{
		List<BankItem> found = new ArrayList<>();
		for (BankItem it : items)
		{
			if (WikiLists.contains(list, it.name))
			{
				found.add(it);
			}
		}
		simpleBar(title, found);
	}

	private void clues(List<BankItem> items)
	{
		List<BankItem> scrolls = new ArrayList<>();
		List<BankItem> rewards = new ArrayList<>();
		for (BankItem it : items)
		{
			String n = it.lower();
			if (n.startsWith("clue scroll") || n.startsWith("reward casket") || n.startsWith("clue geode")
				|| n.startsWith("clue bottle") || n.startsWith("clue nest") || n.startsWith("scroll box")
				|| n.startsWith("challenge scroll") || n.startsWith("puzzle box") || n.equals("light box"))
			{
				scrolls.add(it);
			}
			else if (WikiLists.contains("clue_rewards", it.name))
			{
				rewards.add(it);
			}
		}
		simpleBar("Clue scrolls & caskets", scrolls);
		simpleBar("Clue rewards", rewards);
	}

	private void untradeable(List<BankItem> items)
	{
		List<BankItem> gear = new ArrayList<>();
		List<BankItem> other = new ArrayList<>();
		for (BankItem it : items)
		{
			if (!it.tradeable)
			{
				(it.stats != null ? gear : other).add(it);
			}
		}
		simpleBar("Untradeable gear", gear);
		simpleBar("Other untradeables", other);
	}

	private void alch(List<BankItem> items)
	{
		List<BankItem> list = new ArrayList<>();
		for (BankItem it : items)
		{
			if (it.tradeable && it.quantity > 0 && it.haPrice - it.gePrice - options.natureRunePrice > 0)
			{
				list.add(it);
			}
		}
		if (list.isEmpty())
		{
			return;
		}
		// Best total profit first (profit per cast x how many you have)
		list.sort(Comparator.<BankItem>comparingLong(it -> -(it.haPrice - it.gePrice - options.natureRunePrice) * it.quantity)
			.thenComparing(it -> it.name));
		header("Worth more alched than sold (best total profit first)");
		addRows(ids(list));
	}

	private void valuable(List<BankItem> items)
	{
		List<BankItem> list = new ArrayList<>();
		for (BankItem it : items)
		{
			if (it.quantity > 0 && it.gePrice > 0)
			{
				list.add(it);
			}
		}
		list.sort(Comparator.<BankItem>comparingLong(it -> -it.gePrice * it.quantity).thenComparing(it -> it.name));
		if (list.size() > COLUMNS * 10)
		{
			list = list.subList(0, COLUMNS * 10);
		}
		if (!list.isEmpty())
		{
			header("Highest stack value first");
			addRows(ids(list));
		}
	}

	private void placeholders(List<BankItem> items)
	{
		List<BankItem> list = new ArrayList<>();
		for (BankItem it : items)
		{
			if (it.quantity == 0)
			{
				list.add(it);
			}
		}
		simpleBar("Empty placeholders", list);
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
