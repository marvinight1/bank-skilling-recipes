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
	static final int HIDDEN_PER_ROW = 4; // hidden rows listed in the height of one item row: two lines of two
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
		int heal; // hitpoints healed when eaten (0 if not food / unknown)
		int inPouch; // of the quantity, how many are in your rune pouch, seed vault, potion storage or house (not the bank)
		Storage storage = Storage.RUNE_POUCH; // which of those (when inPouch > 0)
		int realId; // the item itself when this is a placeholder (set by the plugin; = id otherwise)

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
			this.realId = id;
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
		/** If set, drawn word by word above each item column instead of the title (column i = columns[i]). */
		String[] columns;
		/** Small text after the title (STASH build cost), red when warn. */
		String note;
		boolean warn;

		Header(int row, String title)
		{
			this.row = row;
			this.title = title;
		}
	}

	static final String[] HERB_STEPS = {"seeds", "grimy", "clean", "unf", "secondary", "potion"};
	static final String[] JEWELLERY_STEPS = {"uncut", "gem", "made", "strung", "enchanted"};

	/** Indexes of the creation-row steps the user shows, e.g. herblore without seeds: {1, 2, 3, 4, 5}. */
	private int[] shownSteps(String tab, String[] steps)
	{
		return java.util.stream.IntStream.range(0, steps.length)
			.filter(i -> !options.hiddenColumns.contains("col_" + tab + "_" + steps[i])).toArray();
	}

	private static <T> List<T> pick(List<T> list, int[] keep)
	{
		List<T> out = new ArrayList<>();
		for (int i : keep)
		{
			out.add(list.get(i));
		}
		return out;
	}

	/** A bar whose words sit above the item columns (creation rows); the title still names it in settings. */
	private void columnHeader(String title, String... columns)
	{
		header(title);
		if (!suppress)
		{
			headers.get(headers.size() - 1).columns = columns;
		}
	}

	/** Text drawn in the empty columns on the right of a row (e.g. the potion's name). */
	static final class RowLabel
	{
		final int row;
		final int column; // first free column
		final String text;
		String note; // second line, e.g. "can make 12"
		String warn; // after the note, in red: "req lvl 38"
		String cost; // a line of its own under the note: "1,500,000 coins"
		boolean costShort; // you don't have that many (red)

		RowLabel(int row, int column, String text)
		{
			this.row = row;
			this.column = column;
			this.text = text;
		}
	}

	/** A missing item drawn faded with a red cross in an empty slot (by wiki/item name; the plugin finds its icon). */
	static final class Ghost
	{
		final int position;
		String name; // filled in by the plugin for ghosts known by id
		final int itemId; // 0: find by name
		long need; // coins a row takes: drawn with this amount instead of crossed out (0: an ordinary missing item)
		long have; // ...and how many are in the bank
		String tip; // hover text of such an amount, when it isn't coins (bird house seeds)

		Ghost(int position, String name)
		{
			this(position, name, 0);
		}

		Ghost(int position, String name, int itemId)
		{
			this.position = position;
			this.name = name;
			this.itemId = itemId;
		}

		/** The same ghost in another place. */
		Ghost at(int newPosition)
		{
			Ghost g = new Ghost(newPosition, name, itemId);
			g.need = need;
			g.have = have;
			g.tip = tip;
			return g;
		}
	}

	static final class Result
	{
		CalculatorView calculator; // the Calculator tab's texts and buttons, null in other tabs
		final int[] layout;
		final List<Header> headers;
		List<RowLabel> labels = new ArrayList<>();
		List<Ghost> ghosts = new ArrayList<>();
		/** Row -> key of a row the user can move up/down (Supplies potions), and the soft background of a row. */
		Map<Integer, String> sortKeys = new HashMap<>();
		/** Positions of steps that don't apply to that row (e.g. stringing a ring): drawn as a faint dash. */
		Set<Integer> notApplicable = new HashSet<>();
		/** Position -> small text drawn on the item (Alchables: profit per cast), and its hover tooltip. */
		Map<Integer, String> cellNotes = new HashMap<>();
		Map<Integer, String> cellTips = new HashMap<>();
		/** Position -> item id shown a second time (creation rows sharing a secondary, e.g. limpwurt root). */
		Map<Integer, Integer> duplicates = new HashMap<>();
		/** Herblore without its seed column: row -> which seeds you have for it, for the seed on its first item. */
		Map<Integer, String> seedTips = new HashMap<>();
		/** Row of the "N hidden rows" bar (click to expand the list), or -1. */
		int hiddenHeaderRow = -1;
		/** Row * HIDDEN_PER_ROW + n -> name of a hidden row listed at the end, with a button to show it again. */
		Map<Integer, String> unhideKeys = new HashMap<>();
		/** Item position -> its name, for a cross that hides just that item (Alchables). */
		Map<Integer, String> cellHideKeys = new HashMap<>();
		/** Row -> name of a creation row the user can hide with the cross button. */
		Map<Integer, String> hideKeys = new HashMap<>();
		/** Item position -> soft background colour (Cooking raw/cooked). */
		Map<Integer, Integer> cellTints = new HashMap<>();
		/** Position -> {item id, amount} of items only in your rune pouch, seed vault, potion storage or house (drawn, not in the bank); filled in by the plugin. */
		Map<Integer, int[]> pouchOnly = new HashMap<>();
		/** Position -> how many more of a banked item are stored there; filled in by the plugin. */
		Map<Integer, Integer> pouchExtra = new HashMap<>();
		/** Position -> which storage the two above are about; filled in by the plugin. */
		Map<Integer, Storage> storedIn = new HashMap<>();
		/** Row -> its star key ("R|TAB|row name"), for the star button; item position -> "I|item name". */
		Map<Integer, String> starKeys = new HashMap<>();
		Map<Integer, String> itemStarKeys = new HashMap<>();
		/** Favourites tab: item position -> "I|name"; row -> starred row key; row -> {section, row in section};
		 * header row -> section; the "+ Section" bar's row (-1 if none). */
		Map<Integer, String> favItemAt = new HashMap<>();
		Map<Integer, String> favRowAt = new HashMap<>(); // position -> starred row key, for every slot it covers
		Map<String, String> favRowTips = new HashMap<>(); // starred row key -> its name and note, for hovering
		Map<Integer, int[]> favCell = new HashMap<>();
		Map<Integer, Integer> favHeader = new HashMap<>();
		Set<Integer> favSpareRows = new HashSet<>(); // the extra row each section gets while unlocked
		int favAddRow = -1;
		/** Items of plain list bars you can rearrange: position -> {stable bar title, item name}; list bar header row ->
		 * stable title; list bar stable title -> its item names as shown. */
		Map<Integer, String[]> listItemAt = new HashMap<>();
		Map<Integer, String> listHeader = new HashMap<>();
		Map<String, List<String>> listShown = new HashMap<>();
		/** Names of the items shown (id -> name). */
		Map<Integer, String> names = new HashMap<>();
		/** Header row -> star key of that whole bar ("B|TAB|title"), in the ready-made tabs. */
		Map<Integer, String> barStarKeys = new HashMap<>();
		/** Star keys that are starred. */
		Set<String> starred = new HashSet<>();
		/** Ghost position -> item id, filled in by the plugin. */
		Map<Integer, Integer> ghostItems = new HashMap<>();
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

	private final Map<Integer, String> nameOf = new HashMap<>();
	private final Map<Integer, String> favItemAt = new HashMap<>();
	private final Map<Integer, String> favRowAt = new HashMap<>();
	private final Map<String, String> favRowTips = new HashMap<>();
	private final Map<Integer, int[]> favCell = new HashMap<>();
	private final Map<Integer, Integer> favHeader = new HashMap<>();
	private int favAddRow = -1;
	private final Set<Integer> favSpareRows = new HashSet<>();
	private final Map<Integer, String> starKeys = new HashMap<>();
	private final Map<Integer, String> itemStarKeys = new HashMap<>();
	private final List<int[]> rows = new ArrayList<>();
	private final List<Header> headers = new ArrayList<>();
	private final List<RowLabel> labels = new ArrayList<>();
	private final List<Ghost> ghosts = new ArrayList<>();
	private final Set<Integer> used = new HashSet<>();
	private int gearPerSlot = Integer.MAX_VALUE;
	private Options options = new Options();

	/** Settings that affect layouts. */
	static final class Options
	{
		int gearPerSlot = Integer.MAX_VALUE;
		String bisBoss; // boss picked in the Boss BiS tab
		boolean hideQuestRecipes = true;
		boolean herbloreGhosts = true; // "Show missing items": creation rows draw what you lack faded with a red cross
		long natureRunePrice = 0; // rune cost of one high alch cast (nature rune, plus fire runes if counted)
		boolean ironman; // can't sell on the GE: alching is measured against nothing, not against selling
		Set<String> hiddenBars = new HashSet<>(); // config keys ("bar_...") of bars switched off
		String minigame; // minigame picked in the Minigames tab
		List<String> rowOrder = new ArrayList<>(); // user's order of named rows (potion, recipe... names)
		List<String> barOrder = new ArrayList<>(); // user's order of the tab's bars (titles)
		boolean makeHighlight = true; // green rows + "can make N" where the supplies are there
		boolean cookingTints = true; // Cooking: red raw, green cooked
		Set<String> hiddenColumns = new HashSet<>(); // creation-row steps switched off ("col_herblore_seed"...)
		Set<String> hiddenRecipes = new HashSet<>(); // creation rows the user hid, by row name, lowercase
		Set<String> stashFilled = new HashSet<>(); // STASH units the game says are filled (wiki location text)
		Set<String> stashBuilt = new HashSet<>(); // STASH units built (filled or not)
		boolean stashChartSeen; // the STASH chart was opened on this account, so "filled" is known
		boolean stashNotice = true; // show "Open the STASH chart" (until the chart is opened, or again on request)
		boolean hideAboveLevel; // this tab: leave out rows you don't have the level for
		boolean hiddenListOpen; // the hidden-rows list at the end is expanded (collapsed by default)
		boolean tierGaps; // tier rows keep a fixed slot per tier (gaps for missing tiers) instead of packing
		Map<String, Integer> levels = new HashMap<>(); // player's current skill levels ("Herblore" -> 72); empty = unknown
		String bankedXpSkill; // Link Banked XP: the skill selected in Banked Experience's sidebar (null: unknown)
		String bankedXpMissing; // Link Banked XP: why it can't show (plugin not installed / off), or null
		Set<String> bxIgnored = new HashSet<>(); // items switched off in Banked Experience's grid
		Map<String, String> bxActivity = new HashMap<>(); // Banked Experience's activity choice per item
		String calcSkill; // Calculator: the skill picked, or null
		Calculator.Settings calc = new Calculator.Settings(); // Calculator: your choices for it
		java.util.function.IntFunction<String> itemName = id -> "item " + id; // for texts that name items you don't have
		List<String> favourites = new ArrayList<>(); // starred rows "R|TAB|row name" and items "I|item name"
		List<FavSection> favLayout = new ArrayList<>(); // the Favourites tab's sections
		Map<String, List<String>> itemOrder = new HashMap<>(); // this tab: list bar (stable title) -> your item order
		List<String> addedItems = new ArrayList<>(); // this tab: items you dragged in from elsewhere ("Your items" bar)
		List<String> addedRows = new ArrayList<>(); // this tab: whole rows ("R|TAB|row name") you dragged in
		boolean editRows; // rows unlocked: Favourites shows a spare row per section and "+ Section"
		boolean favGaps; // a gap row between Favourites sections (setting, off by default)
	}

	static final String FAV_ROW = "R|";
	static final String FAV_ITEM = "I|";
	static final String FAV_BAR = "B|";

	/** Star key of a whole bar: "B|TAB|title" (the title without a changing ": ..." part). */
	static String barStarKey(Category tab, String title)
	{
		int colon = title.indexOf(':');
		return FAV_BAR + tab.name() + "|" + (colon > 0 ? title.substring(0, colon) : title);
	}

	/** A section of the Favourites tab: a named bar with items at the slots you put them and starred rows. */
	static final class FavSection
	{
		String name;
		boolean unsorted; // "Unsorted": where new stars land
		String bar; // (before blocks) a starred whole bar shown live; turned into blocks when Favourites opens
		String origin; // the bar "B|TAB|title" this section was made from by starring it (its star shows filled)
		final Map<Integer, String> items = new java.util.TreeMap<>(); // slot (row * 8 + column) -> item name
		final Map<Integer, String> rows = new java.util.TreeMap<>(); // first slot -> starred row "R|TAB|row name" (as wide as it is)

		FavSection(String name)
		{
			this.name = name;
		}

		/** Rows in use (at least 1). */
		int height()
		{
			int h = 1;
			for (int slot : items.keySet())
			{
				h = Math.max(h, slot / COLUMNS + 1);
			}
			for (int slot : rows.keySet())
			{
				h = Math.max(h, slot / COLUMNS + 1);
			}
			return h;
		}
	}

	static final int TINT_RAW = 0x46DC3C32; // soft red
	static final int TINT_COOKED = 0x3C50C850;

	private final Map<Integer, String> sortKeys = new HashMap<>();
	private final Map<Integer, String> hideKeys = new HashMap<>();
	private final Map<Integer, String> seedTips = new HashMap<>();
	private final Map<Integer, String> unhideKeys = new HashMap<>();
	private int hiddenHeaderRow = -1;
	private final Map<Integer, Integer> duplicates = new HashMap<>();
	private final Set<Integer> notApplicable = new HashSet<>();
	/**
	 * Fixed-position rows (creation, tier, slot rows...): an item already placed is shown again as a copy instead of
	 * leaving a gap. Packed bars skip items already shown before they get here, so they don't repeat.
	 */
	private boolean allowDuplicates = true;

	/** "req lvl N" when the player's level is known and below the requirement, else null. */
	private String levelWarning(String skill, int required)
	{
		Integer have = options.levels.get(skill);
		return have != null && required > have ? "req lvl " + required : null;
	}

	/** True if rows above your level are switched off for this tab and this requirement isn't met. */
	private boolean tooHigh(String skill, int required)
	{
		return options.hideAboveLevel && levelWarning(skill, required) != null;
	}

	/** Level of the wiki recipe making this output in a skill, or 0. */
	private static int recipeLevel(String skill, String output)
	{
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault(skill, Collections.emptyList()))
		{
			if (r.output.equalsIgnoreCase(output))
			{
				return r.level;
			}
		}
		return 0;
	}

	/** Names of rows hidden by the user in this tab, listed in a bar at the end so they're never silently gone. */
	private final Set<String> hiddenHere = new java.util.LinkedHashSet<>();

	/** A bar hidden with its "-" button is a line in the tab's hidden list: "Bar: STASH - Easy". */
	static final String BAR_PREFIX = "Bar: ";

	/** The hidden-list line for a bar: its title without changing counts ("Alch profit: 13546 items, ..." -> "Alch profit"). */
	static String barHideName(String title)
	{
		int colon = title.indexOf(':');
		return BAR_PREFIX + (colon > 0 ? title.substring(0, colon) : title);
	}

	private boolean recipeHidden(String rowName)
	{
		boolean hidden = rowName != null && options.hiddenRecipes.contains(rowName.toLowerCase(Locale.ROOT));
		if (hidden)
		{
			hiddenHere.add(rowName);
		}
		return hidden;
	}

	private static String jewelleryRowName(List<String> names)
	{
		// The enchanted piece's name, or the finished piece (strung amulet, or the made piece)
		String label = names.get(4) != null ? names.get(4) : names.get(3) != null ? names.get(3) : names.get(2);
		return CHARGES.matcher(label).matches() ? label.replaceAll("\\s*\\(\\s*\\d+\\s*\\)$", "") : label;
	}
	private final Map<String, Integer> quantities = new HashMap<>(); // lowercase name -> total owned

	private Category category;
	/** True while filling a bar that is switched off: its items are left out (not moved elsewhere). */
	private boolean suppress;

	static boolean isWeaponBar(String title)
	{
		return title.equals("Other weapons") || WEAPON_BARS.containsValue(title);
	}

	static boolean isSlotBar(String title)
	{
		return Arrays.asList(SLOT_TITLES).contains(title);
	}

	private int qty(String name)
	{
		return name == null ? 0 : quantities.getOrDefault(name.toLowerCase(Locale.ROOT), 0);
	}

	/** Cooking: soft red behind raw food, green behind cooked food (outputs of cooking a raw item). */
	private void cookingTints(Result result, List<BankItem> items)
	{
		Set<String> cooked = new HashSet<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Cooking", Collections.emptyList()))
		{
			if (r.materials.stream().anyMatch(m -> m.startsWith("Raw ")) && !r.output.startsWith("Burnt "))
			{
				cooked.add(r.output.toLowerCase(Locale.ROOT));
			}
		}
		for (BankItem it : items)
		{
			Integer pos = result.positionOf.get(it.id);
			if (pos == null)
			{
				continue;
			}
			if (it.name.startsWith("Raw "))
			{
				result.cellTints.put(pos, TINT_RAW);
			}
			else if (cooked.contains(it.name.toLowerCase(Locale.ROOT)))
			{
				result.cellTints.put(pos, TINT_COOKED);
			}
		}
	}

	/**
	 * Banked Experience's view of a skill as process rows: for each item it counts (and you have), the whole chain
	 * from that item to the final product, with each step's secondaries in between, following the activity chosen in
	 * Banked Experience (or the best one for your level). Labelled with the product, what you can make, the xp and any
	 * level you're missing; the bar shows the skill's total banked xp.
	 */
	private static final int COINS = 995; // net.runelite.api.gameval.ItemID.COINS

	private void bankedXpRows(String skill, List<BankItem> items)
	{
		Map<Integer, BankItem> byReal = new HashMap<>();
		for (BankItem it : items)
		{
			byReal.putIfAbsent(it.realId, it);
		}
		java.util.function.IntUnaryOperator have = id -> byReal.containsKey(id) ? byReal.get(id).quantity : 0;
		int level = options.levels.getOrDefault(skill, 99);
		// Items some other owned item's chain passes through (bale of flax -> flax): rows start before them
		Set<String> downstream = new HashSet<>();
		for (BankedXpData.Item item : BankedXpData.forSkill(skill))
		{
			if (options.bxIgnored.contains(item.name) || have.applyAsInt(item.itemId) <= 0)
			{
				continue;
			}
			BankedXpData.Item cur = item;
			Set<String> seen = new HashSet<>();
			while (cur != null && seen.add(cur.name) && !cur.activities.isEmpty())
			{
				BankedXpData.Activity act = chosenActivity(cur, level);
				BankedXpData.Item next = act.outputId == 0 ? null : BankedXpData.byItemId(act.outputId, skill);
				if (next != null && next != item && !options.bxIgnored.contains(next.name))
				{
					downstream.add(next.name);
				}
				cur = next;
			}
		}
		Set<String> covered = new HashSet<>();
		List<List<Integer>> rowIds = new ArrayList<>();
		List<RowLabel> rowLabels = new ArrayList<>();
		List<Long> rowCoins = new ArrayList<>();
		List<Long> rowHouses = new ArrayList<>(); // bird houses to fill with seeds
		int seedIcon = BirdHouses.icon(have);
		long seedsLeft = BirdHouses.total(have);
		long bankedCoins = have.applyAsInt(COINS);
		long total = 0;
		long totalCoins = 0;
		for (BankedXpData.Item start : BankedXpData.forSkill(skill))
		{
			if (covered.contains(start.name) || downstream.contains(start.name) || options.bxIgnored.contains(start.name)
				|| have.applyAsInt(start.itemId) <= 0 || start.activities.isEmpty())
			{
				continue;
			}
			// Follow the chain: each step's output is the next step's input while Banked XP counts it for this skill
			List<BankedXpData.Activity> steps = new ArrayList<>();
			List<Integer> cells = new ArrayList<>();
			cells.add(start.itemId);
			BankedXpData.Item cur = start;
			while (cur != null && steps.size() < 4)
			{
				BankedXpData.Activity act = chosenActivity(cur, level);
				steps.add(act);
				covered.add(cur.name);
				for (int[] sec : act.secondaries)
				{
					cells.add(sec[0]);
				}
				if (BirdHouses.takesSeeds(act.name))
				{
					cells.add(seedIcon);
				}
				if (act.outputId == 0)
				{
					break;
				}
				cells.add(act.outputId);
				BankedXpData.Item next = BankedXpData.byItemId(act.outputId, skill);
				cur = next != null && !covered.contains(next.name) && !options.bxIgnored.contains(next.name)
					&& !next.activities.isEmpty() ? next : null;
			}
			while (cells.size() > COLUMNS - 2)
			{
				cells.remove(cells.size() - 2); // keep the final product; long chains lose middle secondaries
			}
			// What the banked items make, step by step (outputs of one step feed the next), and the xp for it
			double xp = 0;
			long coins = 0; // sawmill and tanner fees
			long houses = 0;
			int carry = 0;
			int made = 0;
			int missingLevel = 0;
			int missingOther = 0;
			String otherSkill = null;
			BankedXpData.Item input = start;
			for (BankedXpData.Activity act : steps)
			{
				// Like Banked Experience: xp for everything banked; secondaries are shown in the row, not a cap
				// (some can't even be banked, e.g. sunfire wine)
				int n = have.applyAsInt(input.itemId) + carry;
				xp += n * act.xp;
				houses += BirdHouses.takesSeeds(act.name) ? n : 0;
				for (int[] sec : act.secondaries)
				{
					coins += sec[0] == COINS ? (long) n * sec[1] : 0;
				}
				made = act.outputQty > 0 ? (int) Math.floor(n * act.outputQty) : n;
				carry = made;
				if (act.level > level)
				{
					missingLevel = Math.max(missingLevel, act.level);
				}
				// A second skill (ensouled heads need the reanimation spell's Magic level)
				if (act.otherSkill != null && act.otherLevel > options.levels.getOrDefault(act.otherSkill, 99))
				{
					otherSkill = act.otherSkill;
					missingOther = Math.max(missingOther, act.otherLevel);
				}
				input = act.outputId == 0 ? null : BankedXpData.byItemId(act.outputId, skill);
				if (input == null)
				{
					break;
				}
			}
			if (options.hideAboveLevel && (missingLevel > 0 || missingOther > 0))
			{
				continue; // switched off: rows above your level
			}
			total += Math.round(xp);
			totalCoins += coins;
			rowCoins.add(coins);
			rowHouses.add(houses);
			List<Integer> ids = new ArrayList<>();
			for (int id : cells)
			{
				// Coins and bird house seeds show what the row takes, not what you have
				ids.add(byReal.containsKey(id) && id != COINS && (houses == 0 || id != seedIcon) ? byReal.get(id).id : -id - 1); // negative: missing (ghost by id)
			}
			rowIds.add(ids);
			BankedXpData.Activity last = steps.get(steps.size() - 1);
			RowLabel label = new RowLabel(-1, cells.size(), last.display);
			label.note = String.format("%,d xp", Math.round(xp)); // the xp your banked items give through the whole row
			List<String> missing = new ArrayList<>();
			if (missingLevel > 0)
			{
				missing.add("lvl " + missingLevel);
			}
			if (missingOther > 0)
			{
				missing.add(("Magic".equals(otherSkill) ? "mage " : otherSkill.toLowerCase(Locale.ROOT) + " ") + missingOther);
			}
			label.warn = missing.isEmpty() ? null : "req " + String.join(" ", missing);
			if (coins > 0)
			{
				label.cost = String.format("%,d coins", coins);
				label.costShort = coins > bankedCoins;
			}
			if (houses > 0)
			{
				label.cost = String.format("%,d seeds", houses * BirdHouses.PER_HOUSE);
				label.costShort = houses * BirdHouses.PER_HOUSE > seedsLeft; // (the rows above take theirs first)
				seedsLeft = Math.max(0, seedsLeft - houses * BirdHouses.PER_HOUSE);
			}
			rowLabels.add(label);
		}
		if (rowIds.isEmpty())
		{
			return;
		}
		header(String.format("Banked XP - %s: %,d xp", skill, total));
		if (totalCoins > 0 && !suppress)
		{
			Header h = headers.get(headers.size() - 1);
			h.note = String.format("%,d coins", totalCoins);
			h.warn = totalCoins > bankedCoins;
		}
		int labelColumn = 0; // names start in the same column on every row of the bar
		for (List<Integer> ids : rowIds)
		{
			labelColumn = Math.max(labelColumn, ids.size());
		}
		for (int r = 0; r < rowIds.size(); r++)
		{
			List<Integer> ids = new ArrayList<>();
			for (int id : rowIds.get(r))
			{
				ids.add(id < 0 ? -1 : id);
			}
			addRows(ids);
			int rowIndex = rows.size() - 1;
			RowLabel l = rowLabels.get(r);
			RowLabel placed = new RowLabel(rowIndex, labelColumn, l.text);
			placed.note = l.note;
			placed.warn = l.warn;
			placed.cost = l.cost;
			placed.costShort = l.costShort;
			addLabel(placed);
			for (int c = 0; c < rowIds.get(r).size(); c++)
			{
				int id = rowIds.get(r).get(c);
				boolean fee = id == -COINS - 1;
				boolean seeds = rowHouses.get(r) > 0 && id == -seedIcon - 1;
				if (id < 0 && (fee || seeds || options.herbloreGhosts))
				{
					Ghost ghost = new Ghost(rowIndex * COLUMNS + c, null, -id - 1);
					ghost.need = fee ? rowCoins.get(r) : 0;
					ghost.have = fee ? bankedCoins : 0;
					if (seeds)
					{
						ghost.need = rowHouses.get(r) * BirdHouses.PER_HOUSE;
						ghost.tip = BirdHouses.tip(rowHouses.get(r), have, options.itemName);
					}
					addGhost(ghost);
				}
			}
		}
	}

	/**
	 * The activity Banked Experience would use: the user's choice there, else (as it does) the first activity in its
	 * list that the level allows, else the first.
	 */
	private BankedXpData.Activity chosenActivity(BankedXpData.Item item, int level)
	{
		String chosen = options.bxActivity.get(item.name);
		BankedXpData.Activity first = null;
		for (BankedXpData.Activity a : item.activities)
		{
			if (a.name.equals(chosen))
			{
				return a;
			}
			if (first == null && a.level <= level)
			{
				first = a;
			}
		}
		return first != null ? first : item.activities.get(0);
	}

	private void addLabel(RowLabel label)
	{
		if (!suppress)
		{
			labels.add(label);
		}
	}

	private void addGhost(Ghost ghost)
	{
		if (!suppress)
		{
			ghosts.add(ghost);
		}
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
		b.category = category;
		b.gearPerSlot = options.gearPerSlot;
		b.index(items);
		if ((!options.addedItems.isEmpty() || !options.addedRows.isEmpty()) && category != Category.FAVOURITES
			&& category != Category.BANKED_XP && category != Category.CALCULATOR)
		{
			// What you dragged in from other tabs, first: whole rows as they show in their tab, then single items.
			// They're copies: their own tab keeps them.
			List<Integer> ids = new ArrayList<>();
			for (String name : options.addedItems)
			{
				Integer id = b.exactName.get(name.toLowerCase(Locale.ROOT));
				if (id != null && !ids.contains(id))
				{
					ids.add(id);
				}
			}
			b.header(Bars.YOUR_ITEMS);
			Map<Category, Result> sources = new HashMap<>();
			Set<Integer> placed = new HashSet<>();
			for (String key : options.addedRows)
			{
				b.rows.add(emptyRow());
				b.copyRowWithName(key, b.rows.size() - 1, items, sources, placed);
			}
			b.used.addAll(placed);
			b.allowDuplicates = false;
			b.addRows(ids);
			b.allowDuplicates = true;
		}
		if (category == Category.BANKED_XP)
		{
			if (options.bankedXpMissing != null)
			{
				b.header(options.bankedXpMissing);
			}
			else if (options.bankedXpSkill == null || BankedXpData.forSkill(options.bankedXpSkill).isEmpty())
			{
				b.header("Open the Banked Experience panel and pick a skill");
			}
			else
			{
				b.bankedXpRows(options.bankedXpSkill, items);
				if (b.headers.isEmpty())
				{
					b.header("Banked XP: nothing banked for " + options.bankedXpSkill);
				}
			}
			return b.finish();
		}
		if (category == Category.CALCULATOR)
		{
			CalculatorView view = CalculatorView.build(b, items, options);
			Result r = b.finish();
			r.calculator = view;
			return r;
		}
		switch (category)
		{
			case FAVOURITES:
				b.favourites(items);
				break;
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
			default:
				if (category.skill != null)
				{
					b.skillTab(category.skill, items);
				}
				break;
			case POH:
				b.poh(items);
				break;
			case QUEST:
				b.listTab(items, "quest_rewards", "Quest rewards");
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
				b.food(items);
				break;
			case MINIGAMES:
				b.minigame(items);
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
			case SAILING:
				b.sailing(items);
				break;
			case MAGIC_SKILL:
				b.enchanting(items);
				break;
		}
		if (b.headers.isEmpty())
		{
			b.header("Nothing for this tab in your bank");
		}
		Result result = b.finish();
		if (category == Category.COOKING && options.cookingTints)
		{
			b.cookingTints(result, items);
		}
		return result;
	}

	// ---------------------------------------------------------------------------------------------- layout helpers

	private void header(String title)
	{
		String key = Bars.keyFor(category, title);
		// Off by its "Show bar" switch (a whole group, e.g. every STASH tier), or this one bar hidden with its "-"
		suppress = key != null && options.hiddenBars.contains(key) || recipeHidden(barHideName(title));
		if (suppress)
		{
			return;
		}
		rows.add(emptyRow());
		headers.add(new Header(rows.size() - 1, title));
	}

	/** Like {@link #addRows(List)}, then labels the last row in its free columns (if at least 2 are free). */
	private void addRows(List<Integer> ids, String label)
	{
		addRows(ids);
		if (label == null || rows.isEmpty() || suppress)
		{
			return;
		}
		int[] last = rows.get(rows.size() - 1);
		int rowStart = (rows.size() - 1) * COLUMNS;
		int used = 0;
		for (int c = 0; c < COLUMNS; c++)
		{
			if (last[c] != -1 || duplicates.containsKey(rowStart + c)) // copies take their slot too
			{
				used = c + 1;
			}
		}
		if (COLUMNS - used >= 2)
		{
			labels.add(new RowLabel(rows.size() - 1, used, label));
		}
	}

	/** Adds one or more rows from a list, wrapping every 8 items. -1 entries are kept as gaps. */
	private void addRows(List<Integer> ids)
	{
		if (suppress)
		{
			for (int id : ids)
			{
				if (id != -1)
				{
					used.add(id); // bar switched off: its items stay out of this tab, no rows at all
				}
			}
			return;
		}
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
				if (allowDuplicates && !suppress)
				{
					duplicates.put(rows.size() * COLUMNS + col, id); // drawn as a copy of the real one
				}
				id = -1; // the bank can only show an item once
			}
			row[col++] = id;
		}
		if (suppress)
		{
			return; // bar switched off: items stay out of this tab
		}
		if (col > 0)
		{
			rows.add(row);
		}
	}

	/** Calculator: a bar. Returns its row. */
	int calculatorBar(String title)
	{
		rows.add(emptyRow());
		headers.add(new Header(rows.size() - 1, title));
		return rows.size() - 1;
	}

	/** Calculator: an empty row for texts and buttons. Returns its row. */
	int calculatorRow()
	{
		rows.add(emptyRow());
		return rows.size() - 1;
	}

	/** Calculator: a row of items by id, the missing ones faded; coins and bird house seeds
	 * with the amount in fees. Returns its row. */
	int calculatorItems(List<Integer> itemIds, Map<Integer, BankItem> byReal, Map<Integer, Long> fees, String seedTip)
	{
		List<Integer> ids = new ArrayList<>();
		for (int c = 0; c < itemIds.size(); c++)
		{
			int id = itemIds.get(c);
			ids.add(byReal.containsKey(id) && !fees.containsKey(c) ? byReal.get(id).id : -1);
		}
		addRows(ids);
		int row = rows.size() - 1;
		for (int c = 0; c < ids.size(); c++)
		{
			if (ids.get(c) == -1)
			{
				Ghost ghost = new Ghost(row * COLUMNS + c, null, itemIds.get(c));
				if (fees.containsKey(c))
				{
					ghost.need = fees.get(c);
					ghost.have = byReal.containsKey(ghost.itemId) ? byReal.get(ghost.itemId).quantity : 0;
					ghost.tip = ghost.itemId == COINS ? null : seedTip;
				}
				addGhost(ghost);
			}
		}
		return row;
	}

	private static int[] emptyRow()
	{
		int[] row = new int[COLUMNS];
		Arrays.fill(row, -1);
		return row;
	}

	/**
	 * The user's arrangement on top of the built layout: bars in the user's order, and inside each bar the named rows
	 * (rows with a label) in the user's order. Unnamed rows stay where they are. Every row reference is remapped.
	 */
	private void applyUserOrder()
	{
		if (category == Category.CALCULATOR)
		{
			return; // its texts belong to their rows
		}
		if (category == Category.FAVOURITES)
		{
			return; // laid out by you, slot by slot
		}
		for (RowLabel l : labels)
		{
			sortKeys.putIfAbsent(l.row, l.text); // any named row can be moved
		}
		if (options.rowOrder.isEmpty() && options.barOrder.isEmpty())
		{
			return;
		}
		// Blocks: rows before the first bar, then each bar (its header row + rows)
		List<Header> sortedHeaders = new ArrayList<>(headers);
		sortedHeaders.sort(Comparator.comparingInt(h -> h.row));
		List<List<Integer>> blocks = new ArrayList<>();
		List<String> blockTitles = new ArrayList<>();
		int start = 0;
		for (int i = 0; i <= sortedHeaders.size(); i++)
		{
			int end = i < sortedHeaders.size() ? sortedHeaders.get(i).row : rows.size();
			List<Integer> block = new ArrayList<>();
			for (int r = start; r < end; r++)
			{
				block.add(r);
			}
			if (i > 0 || !block.isEmpty())
			{
				blocks.add(block);
				blockTitles.add(i == 0 ? null : sortedHeaders.get(i - 1).title);
			}
			start = end;
		}
		// Named rows inside each bar: sorted into the slots the named rows had
		for (List<Integer> block : blocks)
		{
			List<Integer> slots = new ArrayList<>();
			for (int i = 0; i < block.size(); i++)
			{
				if (sortKeys.containsKey(block.get(i)))
				{
					slots.add(i);
				}
			}
			List<Integer> named = new ArrayList<>();
			for (int i : slots)
			{
				named.add(block.get(i));
			}
			named.sort(Comparator.comparingInt(r -> orderIndex(options.rowOrder, sortKeys.get(r))));
			for (int j = 0; j < slots.size(); j++)
			{
				block.set(slots.get(j), named.get(j));
			}
		}
		// Bars: the first block (rows before any bar) stays first
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < blocks.size(); i++)
		{
			order.add(i);
		}
		order.sort(Comparator.comparingInt(i -> blockTitles.get(i) == null ? -1 : orderIndex(options.barOrder, blockTitles.get(i))));
		int[] newIndex = new int[rows.size()];
		List<int[]> newRows = new ArrayList<>();
		for (int b : order)
		{
			for (int r : blocks.get(b))
			{
				newIndex[r] = newRows.size();
				newRows.add(rows.get(r));
			}
		}
		rows.clear();
		rows.addAll(newRows);
		List<Header> newHeaders = new ArrayList<>();
		for (Header h : headers)
		{
			Header n = new Header(newIndex[h.row], h.title);
			n.columns = h.columns;
			n.note = h.note;
			n.warn = h.warn;
			newHeaders.add(n);
		}
		newHeaders.sort(Comparator.comparingInt(h -> h.row));
		headers.clear();
		headers.addAll(newHeaders);
		List<RowLabel> newLabels = new ArrayList<>();
		for (RowLabel l : labels)
		{
			RowLabel n = new RowLabel(newIndex[l.row], l.column, l.text);
			n.note = l.note;
			n.warn = l.warn;
			n.cost = l.cost;
			n.costShort = l.costShort;
			newLabels.add(n);
		}
		labels.clear();
		labels.addAll(newLabels);
		List<Ghost> newGhosts = new ArrayList<>();
		for (Ghost g : ghosts)
		{
			newGhosts.add(g.at(newIndex[g.position / COLUMNS] * COLUMNS + g.position % COLUMNS));
		}
		ghosts.clear();
		ghosts.addAll(newGhosts);
		remapPositions(duplicates, newIndex);
		remapPositions(pendingCellNotes, newIndex); // item text and buttons move with their rows too
		remapPositions(pendingCellTips, newIndex);
		remapPositions(cellHideKeys, newIndex);
		remapPositions(listItemAt, newIndex);
		remapRows(listHeader, newIndex);
		remapRows(starKeys, newIndex);
		remapPositions(itemStarKeys, newIndex);
		Set<Integer> na = new HashSet<>();
		for (int pos : notApplicable)
		{
			na.add(newIndex[pos / COLUMNS] * COLUMNS + pos % COLUMNS);
		}
		notApplicable.clear();
		notApplicable.addAll(na);
		remapRows(sortKeys, newIndex);
		remapRows(hideKeys, newIndex);
		remapRows(seedTips, newIndex);
	}

	private static int orderIndex(List<String> order, String key)
	{
		int i = key == null ? -1 : order.indexOf(key);
		return i < 0 ? Integer.MAX_VALUE : i;
	}

	private static <V> void remapRows(Map<Integer, V> map, int[] newIndex)
	{
		Map<Integer, V> copy = new HashMap<>();
		map.forEach((row, v) -> copy.put(newIndex[row], v));
		map.clear();
		map.putAll(copy);
	}

	private static <V> void remapPositions(Map<Integer, V> map, int[] newIndex)
	{
		Map<Integer, V> copy = new HashMap<>();
		map.forEach((pos, v) -> copy.put(newIndex[pos / COLUMNS] * COLUMNS + pos % COLUMNS, v));
		map.clear();
		map.putAll(copy);
	}

	/** A bar's title without a changing ": ..." part, so saved choices keep matching it. */
	static String stableTitle(String title)
	{
		int colon = title.indexOf(':');
		return colon > 0 ? title.substring(0, colon) : title;
	}

	private final Map<Integer, String[]> listItemAt = new HashMap<>();
	private final Map<Integer, String> listHeader = new HashMap<>();
	private final Map<String, List<String>> listShown = new HashMap<>();

	/**
	 * Plain list bars (items packed from the left, nothing else in their rows: no names, crosses, copies or notes)
	 * can be rearranged by you: your order per bar, and items you moved in from another list bar of this tab.
	 * Items you haven't placed keep the plugin's order after yours. Rows change count, so everything is remapped.
	 */
	private void applyItemOrder()
	{
		if (category == Category.FAVOURITES || headers.isEmpty())
		{
			return;
		}
		Set<Integer> labelled = new HashSet<>();
		labels.forEach(l -> labelled.add(l.row));
		Set<Integer> busy = new HashSet<>(); // positions with something other than a plain item
		ghosts.forEach(g -> busy.add(g.position));
		busy.addAll(duplicates.keySet());
		busy.addAll(notApplicable);
		busy.addAll(pendingCellNotes.keySet());
		busy.addAll(cellHideKeys.keySet());
		List<Header> sorted = new ArrayList<>(headers);
		sorted.sort(Comparator.comparingInt(h -> h.row));
		// Each list bar: its header, its rows and its items in order
		Map<Integer, List<Integer>> barItems = new java.util.LinkedHashMap<>(); // header row -> item ids
		Map<Integer, String> barTitle = new HashMap<>();
		for (int i = 0; i < sorted.size(); i++)
		{
			int h = sorted.get(i).row;
			int end = i + 1 < sorted.size() ? sorted.get(i + 1).row : rows.size();
			if (Bars.keyFor(category, sorted.get(i).title) == null || end == h + 1)
			{
				continue; // a message, or an empty bar
			}
			List<Integer> ids = new ArrayList<>();
			boolean plain = true;
			boolean gap = false;
			for (int r = h + 1; r < end && plain; r++)
			{
				plain = !labelled.contains(r) && !hideKeys.containsKey(r) && !sortKeys.containsKey(r);
				for (int c = 0; c < COLUMNS && plain; c++)
				{
					int pos = r * COLUMNS + c;
					int id = rows.get(r)[c];
					plain = !busy.contains(pos) && !(id != -1 && gap) && (id == -1 || nameOf.containsKey(id));
					if (id == -1)
					{
						gap = true;
					}
					else
					{
						ids.add(id);
					}
				}
			}
			if (plain && !ids.isEmpty())
			{
				barItems.put(h, ids);
				barTitle.put(h, stableTitle(sorted.get(i).title));
			}
		}
		if (barItems.isEmpty())
		{
			return;
		}
		// Your orders: a saved order only arranges a bar's own items; items you moved in from another bar ("+name")
		// are taken from wherever they'd be. Items not in your order keep the plugin's order after yours.
		Map<String, Integer> idByName = new HashMap<>();
		barItems.values().forEach(ids -> ids.forEach(id -> idByName.putIfAbsent(nameOf.get(id), id)));
		Set<String> claimed = new HashSet<>();
		for (int h : barItems.keySet())
		{
			for (String n : options.itemOrder.getOrDefault(barTitle.get(h), Collections.emptyList()))
			{
				if (n.startsWith("+") && idByName.containsKey(n.substring(1)))
				{
					claimed.add(n.substring(1));
				}
			}
		}
		Map<Integer, List<Integer>> ordered = new HashMap<>();
		for (Map.Entry<Integer, List<Integer>> e : barItems.entrySet())
		{
			List<String> saved = options.itemOrder.getOrDefault(barTitle.get(e.getKey()), Collections.emptyList());
			Set<Integer> mine = new java.util.LinkedHashSet<>();
			for (int id : e.getValue())
			{
				if (!claimed.contains(nameOf.get(id)))
				{
					mine.add(id); // its own items
				}
			}
			for (String n : saved)
			{
				if (n.startsWith("+") && idByName.containsKey(n.substring(1)))
				{
					mine.add(idByName.get(n.substring(1))); // moved in by you
				}
			}
			List<Integer> out = new ArrayList<>();
			for (String n : saved)
			{
				Integer id = idByName.get(n.startsWith("+") ? n.substring(1) : n);
				if (id != null && mine.contains(id) && !out.contains(id))
				{
					out.add(id);
				}
			}
			for (int id : mine)
			{
				if (!out.contains(id))
				{
					out.add(id);
				}
			}
			ordered.put(e.getKey(), out);
		}
		// Rebuild the rows: list bars from their new item lists, everything else as it was (remapped)
		List<int[]> newRows = new ArrayList<>();
		int[] newIndex = new int[rows.size()];
		Arrays.fill(newIndex, -1);
		int r = 0;
		while (r < rows.size())
		{
			newIndex[r] = newRows.size();
			newRows.add(rows.get(r));
			List<Integer> list = ordered.get(r);
			if (list == null)
			{
				r++;
				continue;
			}
			// header copied; skip its old rows, write the new ones
			int end = r + 1;
			while (end < rows.size() && !isHeaderRow(end))
			{
				end++;
			}
			String title = barTitle.get(r);
			listHeader.put(newIndex[r], title);
			List<String> names = new ArrayList<>();
			for (int i = 0; i < list.size(); i++)
			{
				if (i % COLUMNS == 0)
				{
					newRows.add(emptyRow());
				}
				int pos = (newRows.size() - 1) * COLUMNS + i % COLUMNS;
				newRows.get(newRows.size() - 1)[i % COLUMNS] = list.get(i);
				listItemAt.put(pos, new String[]{title, nameOf.get(list.get(i))});
				names.add(nameOf.get(list.get(i)));
			}
			if (list.isEmpty())
			{
				newRows.add(emptyRow()); // every item moved out: an empty row to drop back into
			}
			listShown.put(title, names);
			for (int old = r + 1; old < end; old++)
			{
				newIndex[old] = newRows.size() - 1;
			}
			r = end;
		}
		rows.clear();
		rows.addAll(newRows);
		List<Header> newHeaders = new ArrayList<>();
		for (Header h : headers)
		{
			Header n = new Header(newIndex[h.row], h.title);
			n.columns = h.columns;
			n.note = h.note;
			n.warn = h.warn;
			newHeaders.add(n);
		}
		headers.clear();
		headers.addAll(newHeaders);
		List<RowLabel> newLabels = new ArrayList<>();
		for (RowLabel l : labels)
		{
			RowLabel n = new RowLabel(newIndex[l.row], l.column, l.text);
			n.note = l.note;
			n.warn = l.warn;
			n.cost = l.cost;
			n.costShort = l.costShort;
			newLabels.add(n);
		}
		labels.clear();
		labels.addAll(newLabels);
		List<Ghost> newGhosts = new ArrayList<>();
		for (Ghost g : ghosts)
		{
			newGhosts.add(g.at(newIndex[g.position / COLUMNS] * COLUMNS + g.position % COLUMNS));
		}
		ghosts.clear();
		ghosts.addAll(newGhosts);
		remapPositions(duplicates, newIndex);
		Set<Integer> na = new HashSet<>();
		notApplicable.forEach(pos -> na.add(newIndex[pos / COLUMNS] * COLUMNS + pos % COLUMNS));
		notApplicable.clear();
		notApplicable.addAll(na);
		remapPositions(pendingCellNotes, newIndex);
		remapPositions(pendingCellTips, newIndex);
		remapPositions(cellHideKeys, newIndex);
		remapRows(sortKeys, newIndex);
		remapRows(hideKeys, newIndex);
		remapRows(seedTips, newIndex);
	}

	private boolean isHeaderRow(int row)
	{
		for (Header h : headers)
		{
			if (h.row == row)
			{
				return true;
			}
		}
		return false;
	}

	private Result finish()
	{
		applyItemOrder();
		applyUserOrder();
		// After the user's order, so this bar stays last and its lines don't get move buttons
		if (!hiddenHere.isEmpty())
		{
			suppress = false;
			header(hiddenHere.size() + " hidden row" + (hiddenHere.size() == 1 ? "" : "s")
				+ (options.hiddenListOpen ? "  (click to close)" : "  (click to show)"));
			hiddenHeaderRow = rows.size() - 1;
			int n = 0;
			for (String name : options.hiddenListOpen ? hiddenHere : Collections.<String>emptySet())
			{
				if (n % HIDDEN_PER_ROW == 0)
				{
					rows.add(emptyRow());
				}
				unhideKeys.put((rows.size() - 1) * HIDDEN_PER_ROW + n++ % HIDDEN_PER_ROW, name);
			}
		}
		if (category != Category.FAVOURITES)
		{
			// Every named row and every item can be starred into the Favourites tab
			sortKeys.forEach((row, name) -> starKeys.put(row, FAV_ROW + category.name() + "|" + name));
		}
		int[] layout = new int[rows.size() * COLUMNS];
		for (int r = 0; r < rows.size(); r++)
		{
			System.arraycopy(rows.get(r), 0, layout, r * COLUMNS, COLUMNS);
		}
		Result result = new Result(layout, headers);
		result.labels = labels;
		result.ghosts = ghosts;
		result.sortKeys = sortKeys;
		result.hideKeys = hideKeys;
		result.seedTips = seedTips;
		result.unhideKeys = unhideKeys;
		result.hiddenHeaderRow = hiddenHeaderRow;
		result.duplicates = duplicates;
		result.cellNotes = pendingCellNotes;
		result.cellTips = pendingCellTips;
		result.cellHideKeys = cellHideKeys;
		result.starKeys = starKeys;
		result.names = nameOf;
		if (category != Category.FAVOURITES)
		{
			for (Header h : headers)
			{
				if (Bars.keyFor(category, h.title) != null) // a real bar, not a message
				{
					result.barStarKeys.put(h.row, barStarKey(category, h.title));
				}
			}
		}
		if (category != Category.FAVOURITES)
		{
			result.positionOf.forEach((id, pos) -> { if (nameOf.containsKey(id)) { itemStarKeys.put(pos, FAV_ITEM + nameOf.get(id)); } });
		}
		result.itemStarKeys = itemStarKeys;
		result.favItemAt = favItemAt;
		result.listItemAt = listItemAt;
		result.listHeader = listHeader;
		result.listShown = listShown;
		result.favRowAt = favRowAt;
		result.favRowTips = favRowTips;
		result.favCell = favCell;
		result.favHeader = favHeader;
		result.favAddRow = favAddRow;
		result.favSpareRows = favSpareRows;
		result.starred = new HashSet<>(options.favourites);
		result.notApplicable = notApplicable;
		return result;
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
			|| f.contains("menaphite") || f.equals("ancient mix") || f.equals("zamorak mix"))
		{
			return PotionGroup.RESTORE;
		}
		if (f.contains("attack") || f.contains("strength") || f.contains("defence") || f.contains("ranging")
			|| f.contains("magic") || f.contains("combat") || f.contains("bastion") || f.contains("battlemage")
			|| f.contains("surge") || f.startsWith("super def.") || f.startsWith("super str."))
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
			if (!recipeHidden(family)) // hidden with the row's cross
			{
				grouped.computeIfAbsent(groupOf(family), k -> new ArrayList<>()).add(family);
			}
		}
		for (PotionGroup group : PotionGroup.values())
		{
			List<String> list = grouped.get(group);
			if (list == null)
			{
				continue;
			}
			header(group.title);
			// The user's order first (moved with the arrows), the rest alphabetically after
			list.sort(String::compareToIgnoreCase); // the user's order is applied afterwards (applyUserOrder)
			for (String family : list)
			{
				int[] doses = families.get(family);
				addRows(Arrays.asList(doses[0], doses[1], doses[2], doses[3]));
				if (!suppress)
				{
					// Name always after the 4 dose columns, so names line up even when doses are missing
					addLabel(new RowLabel(rows.size() - 1, 4, family));
					sortKeys.put(rows.size() - 1, family);
					hideKeys.put(rows.size() - 1, family);
				}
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

	private static Set<String> unenchanted;
	private static Map<String, Integer> enchantLevel;
	private static Set<String> enchanted;

	/** From the wiki's Magic recipes: which jewellery is enchantable (and at what level), and what it becomes. */
	private static synchronized void loadEnchants()
	{
		if (unenchanted != null)
		{
			return;
		}
		unenchanted = new HashSet<>();
		enchanted = new HashSet<>();
		enchantLevel = new HashMap<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Magic", Collections.emptyList()))
		{
			// Enchant spells only (they use a cosmic rune): String Jewellery also turns "Gold amulet (u)" into
			// "Gold amulet", but that isn't enchanting
			if (!r.materials.contains("Cosmic rune"))
			{
				continue;
			}
			for (String m : r.materials)
			{
				String n = m.toLowerCase(Locale.ROOT);
				if ((n.contains("ring") || n.contains("amulet") || n.contains("necklace") || n.contains("bracelet")) && !n.endsWith(" rune"))
				{
					unenchanted.add(WikiLists.normalize(m));
					enchantLevel.putIfAbsent(WikiLists.normalize(m), r.level);
					enchanted.add(WikiLists.normalize(r.output));
				}
			}
		}
	}

	private static final String[] JEWELLERY_TYPES = {"ring", "necklace", "bracelet", "amulet"};
	static final List<String> JEWELLERY_SUPPLIES = Arrays.asList("Gold bar", "Silver bar", "Ring mould", "Necklace mould",
		"Bracelet mould", "Amulet mould", "Ball of wool", "Cosmic rune");

	private static int jewelleryType(String name)
	{
		String n = name.toLowerCase(Locale.ROOT);
		for (int i = 0; i < JEWELLERY_TYPES.length; i++)
		{
			if (n.contains(JEWELLERY_TYPES[i]))
			{
				return i;
			}
		}
		return JEWELLERY_TYPES.length;
	}

	/**
	 * Creation rows like Herblore, from the wiki's Crafting and Magic recipes: one row per gem and jewellery piece,
	 * "uncut gem - gem - made - strung - enchanted", gems only on the gem's first row, labelled with the enchanted name.
	 */
	private void jewelleryChains(List<BankItem> items)
	{
		Map<String, Integer> byName = byName(items);
		List<WikiLists.Recipe> crafting = WikiLists.recipes().getOrDefault("Crafting", Collections.emptyList());
		List<WikiLists.Recipe> magic = WikiLists.recipes().getOrDefault("Magic", Collections.emptyList());
		boolean headed = false;
		for (WikiLists.Recipe cut : crafting) // already in level order
		{
			if (cut.materials.size() != 1 || !cut.materials.get(0).equalsIgnoreCase("Uncut " + cut.output))
			{
				continue;
			}
			String gem = cut.output;
			List<WikiLists.Recipe> pieces = new ArrayList<>();
			for (WikiLists.Recipe r : crafting)
			{
				boolean bar = r.materials.contains("Gold bar") || r.materials.contains("Silver bar");
				if (bar && r.materials.contains(gem) && jewelleryType(r.output) < JEWELLERY_TYPES.length
					&& pieces.stream().noneMatch(x -> x.output.equals(r.output)))
				{
					pieces.add(r);
				}
			}
			if (pieces.isEmpty())
			{
				continue;
			}
			pieces.sort(Comparator.comparingInt(r -> jewelleryType(r.output)));
			List<List<String>> rowNames = new ArrayList<>();
			Map<List<String>, WikiLists.Recipe> recipeFor = new HashMap<>();
			for (WikiLists.Recipe piece : pieces)
			{
				// Amulets: one row per way of stringing them (ball of wool -> emerald amulet -> amulet of defence,
				// magic string -> pre-nature amulet -> amulet of nature); other pieces aren't strung
				List<String> strungs = new ArrayList<>();
				if (piece.output.endsWith("(u)"))
				{
					for (WikiLists.Recipe r : crafting)
					{
						if (r.materials.contains(piece.output) && r.materials.size() == 2 && !strungs.contains(r.output))
						{
							strungs.add(r.output);
						}
					}
				}
				if (strungs.isEmpty())
				{
					strungs.add(null);
				}
				for (String strung : strungs)
				{
					String made = strung != null ? strung : piece.output;
					String enchant = null;
					for (WikiLists.Recipe r : magic)
					{
						if (r.materials.contains(made) && r.materials.contains("Cosmic rune"))
						{
							enchant = r.output;
							break;
						}
					}
					// Made under "Made" for every piece; only amulets have a "Strung" step
					List<String> names = Arrays.asList(null, null, piece.output, strung, enchant);
					rowNames.add(names);
					recipeFor.put(names, piece);
				}
			}
			// Keep rows where something of that piece is owned; the gems alone keep the first row
			boolean gemsOwned = find(byName, "Uncut " + gem.toLowerCase(Locale.ROOT)) != -1 || find(byName, gem) != -1;
			rowNames.removeIf(names -> recipeHidden(jewelleryRowName(names)) || tooHigh("Crafting", recipeFor.get(names).level)
				|| names.get(4) != null && tooHigh("Magic", recipeLevel("Magic", names.get(4))));
			if (rowNames.isEmpty())
			{
				continue;
			}
			List<List<String>> shown = new ArrayList<>();
			for (List<String> names : rowNames)
			{
				// Any piece owned, even one shown in another row (it gets a copy here)
				if (names.stream().anyMatch(n -> n != null && find(byName, n) != -1))
				{
					shown.add(names);
				}
			}
			if (shown.isEmpty() && gemsOwned)
			{
				shown.add(rowNames.get(0));
			}
			if (shown.isEmpty())
			{
				continue;
			}
			int[] keep = shownSteps("jewellery", JEWELLERY_STEPS);
			if (!headed)
			{
				columnHeader("Jewellery:  uncut - gem - made - strung - enchanted",
					pick(Arrays.asList("Uncut", "Gem", "Made", "Strung", "Enchanted"), keep).toArray(new String[0]));
				headed = true;
			}
			for (int i = 0; i < shown.size(); i++)
			{
				// Every row has its gems (copies after the first row)
				List<String> names = new ArrayList<>(shown.get(i));
				names.set(0, "Uncut " + gem.toLowerCase(Locale.ROOT));
				names.set(1, gem);
				List<String> cols = pick(names, keep);
				List<Integer> row = new ArrayList<>();
				for (String n : cols)
				{
					row.add(n == null ? -1 : find(byName, n));
				}
				addRows(row);
				int rowIndex = rows.size() - 1;
				if (!suppress)
				{
					for (int c = 0; c < cols.size(); c++)
					{
						if (cols.get(c) == null)
						{
							notApplicable.add(rowIndex * COLUMNS + c); // no such step for this piece
						}
					}
				}
				RowLabel rowLabel = new RowLabel(rowIndex, Math.max(keep.length, 1), jewelleryRowName(names));
				if (!suppress)
				{
					hideKeys.put(rowIndex, rowLabel.text);
				}
				// Gems (cut, or uncut with a chisel) and bars, with the piece's mould
				WikiLists.Recipe piece = recipeFor.get(shown.get(i));
				// Moulds and the chisel are usually carried or in the POH tool store, so they aren't required here
				int gems = qty(gem) + qty("Uncut " + gem.toLowerCase(Locale.ROOT));
				String barName = piece.materials.contains("Silver bar") ? "Silver bar" : "Gold bar";
				int make = Math.min(gems, qty(barName));
				// Already made: enchanting needs a cosmic rune each (plus elemental runes or a staff)
				String made = shown.get(i).get(3) != null ? shown.get(i).get(3) : shown.get(i).get(2); // what gets enchanted
				int enchant = shown.get(i).get(4) != null ? Math.min(qty(made), qty("Cosmic rune")) : 0;
				if (options.makeHighlight && !suppress)
				{
					rowLabel.note = make > 0 ? "can make " + make : enchant > 0 ? "can enchant " + enchant : null;
					// Two steps, two skills: crafting the piece and enchanting it. Show each level you're missing.
					List<String> missing = new ArrayList<>();
					if (levelWarning("Crafting", piece.level) != null)
					{
						missing.add("craft " + piece.level);
					}
					int magicLevel = shown.get(i).get(4) == null ? 0 : recipeLevel("Magic", shown.get(i).get(4));
					if (levelWarning("Magic", magicLevel) != null)
					{
						missing.add("mage " + magicLevel);
					}
					rowLabel.warn = missing.isEmpty() ? null : "req " + String.join(" ", missing);
				}
				addLabel(rowLabel);
				if (options.herbloreGhosts)
				{
					for (int c = 0; c < row.size(); c++)
					{
						if (row.get(c) == -1 && cols.get(c) != null)
						{
							addGhost(new Ghost(rowIndex * COLUMNS + c, cols.get(c)));
						}
					}
				}
			}
		}
		// Jewellery from a special gem rather than a cut one (slayer rings: enchanted / eternal gem + gold bar)
		Set<String> cutGems = new HashSet<>();
		for (WikiLists.Recipe cut : crafting)
		{
			if (cut.materials.size() == 1 && cut.materials.get(0).equalsIgnoreCase("Uncut " + cut.output))
			{
				cutGems.add(cut.output);
			}
		}
		Set<String> specialSeen = new HashSet<>();
		for (WikiLists.Recipe r : crafting)
		{
			boolean bar = r.materials.contains("Gold bar") || r.materials.contains("Silver bar");
			String gem = r.materials.stream().filter(m -> !m.endsWith(" bar")).findFirst().orElse(null);
			if (!bar || r.materials.size() != 2 || gem == null || cutGems.contains(gem) || !gem.toLowerCase(Locale.ROOT).contains("gem")
				|| jewelleryType(r.output) >= JEWELLERY_TYPES.length || !specialSeen.add(r.output))
			{
				continue;
			}
			String name = CHARGES.matcher(r.output).matches() ? r.output.replaceAll("\\s*\\(\\s*\\d+\\s*\\)$", "") : r.output;
			if (recipeHidden(name) || tooHigh("Crafting", r.level)
				|| find(byName, gem) == -1 && find(byName, r.output) == -1 && !ownsAnyCharge(byName, name))
			{
				continue;
			}
			if (!headed)
			{
				columnHeader("Jewellery:  uncut - gem - made - strung - enchanted", "Uncut", "Gem", "Made", "Strung", "Enchanted");
				headed = true;
			}
			List<String> names = Arrays.asList(null, gem, r.output, null, null);
			List<Integer> row = new ArrayList<>();
			for (String n : names)
			{
				row.add(n == null ? -1 : find(byName, n));
			}
			addRows(row);
			int rowIndex = rows.size() - 1;
			RowLabel label = new RowLabel(rowIndex, 5, name);
			if (!suppress)
			{
				hideKeys.put(rowIndex, name);
				for (int c = 0; c < names.size(); c++)
				{
					if (names.get(c) == null)
					{
						notApplicable.add(rowIndex * COLUMNS + c);
					}
					else if (row.get(c) == -1 && options.herbloreGhosts)
					{
						addGhost(new Ghost(rowIndex * COLUMNS + c, names.get(c)));
					}
				}
				if (options.makeHighlight)
				{
					int make = Math.min(qty(gem), qty(r.materials.contains("Silver bar") ? "Silver bar" : "Gold bar"));
					label.note = make > 0 ? "can make " + make : null;
					label.warn = levelWarning("Crafting", r.level) == null ? null : "req craft " + r.level;
				}
			}
			addLabel(label);
		}
		if (headed)
		{
			List<Integer> supplies = new ArrayList<>();
			for (String name : JEWELLERY_SUPPLIES)
			{
				int id = find(byName, name);
				if (id != -1 && !used.contains(id))
				{
					supplies.add(id);
				}
			}
			if (!supplies.isEmpty())
			{
				header("Jewellery supplies");
				addRows(supplies);
			}
		}
	}

	/**
	 * Gem-tipped bolts from the wiki's Fletching and Magic recipes, a row per bolt type:
	 * "gem - bolt tips - base bolts - bolts - enchanted", for the ones you have tips, bolts or enchanted bolts of.
	 */
	private void gemBolts(List<BankItem> items)
	{
		Map<String, Integer> byName = byName(items);
		Map<String, WikiLists.Recipe> fletch = new HashMap<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Fletching", Collections.emptyList()))
		{
			fletch.putIfAbsent(r.output, r);
		}
		boolean headed = false;
		for (WikiLists.Recipe e : WikiLists.recipes().getOrDefault("Magic", Collections.emptyList()))
		{
			if (!e.output.endsWith("bolts (e)") || !e.materials.contains("Cosmic rune"))
			{
				continue;
			}
			String bolts = e.materials.get(0);
			WikiLists.Recipe make = fletch.get(bolts);
			if (make == null || make.materials.size() < 2)
			{
				continue;
			}
			String tips = make.materials.stream().filter(m -> m.endsWith("bolt tips")).findFirst().orElse(null);
			String base = make.materials.stream().filter(m -> !m.endsWith("bolt tips")).findFirst().orElse(null);
			WikiLists.Recipe cut = tips == null ? null : fletch.get(tips);
			String gem = cut == null || cut.materials.isEmpty() ? null : cut.materials.get(0);
			String label = e.output;
			if (recipeHidden(label) || find(byName, e.output) == -1 && find(byName, bolts) == -1
				&& (tips == null || find(byName, tips) == -1)
				|| tooHigh("Fletching", Math.max(make.level, cut == null ? 0 : cut.level)) || tooHigh("Magic", e.level))
			{
				continue;
			}
			if (!headed)
			{
				columnHeader("Gem bolts:  gem - tips - base - bolts - enchanted", "Gem", "Tips", "Base", "Bolts", "Enchanted");
				headed = true;
			}
			List<String> names = Arrays.asList(gem, tips, base, bolts, e.output);
			List<Integer> row = new ArrayList<>();
			for (String n : names)
			{
				row.add(n == null ? -1 : find(byName, n));
			}
			addRows(row);
			int rowIndex = rows.size() - 1;
			RowLabel rowLabel = new RowLabel(rowIndex, 5, label);
			if (!suppress)
			{
				hideKeys.put(rowIndex, label);
				if (options.makeHighlight)
				{
					List<String> missing = new ArrayList<>();
					int fletchLevel = Math.max(make.level, cut == null ? 0 : cut.level);
					if (levelWarning("Fletching", fletchLevel) != null)
					{
						missing.add("fletch " + fletchLevel);
					}
					if (levelWarning("Magic", e.level) != null)
					{
						missing.add("mage " + e.level);
					}
					rowLabel.warn = missing.isEmpty() ? null : "req " + String.join(" ", missing);
					int enchant = Math.min(qty(bolts), qty("Cosmic rune") * 10); // one cast enchants 10 bolts
					rowLabel.note = enchant > 0 ? "can enchant " + enchant : null;
				}
				if (options.herbloreGhosts)
				{
					for (int c = 0; c < row.size(); c++)
					{
						if (row.get(c) == -1 && names.get(c) != null)
						{
							addGhost(new Ghost(rowIndex * COLUMNS + c, names.get(c)));
						}
					}
				}
			}
			addLabel(rowLabel);
		}
	}

	private void jewellery(List<BankItem> items)
	{
		loadEnchants();
		List<BankItem> raw = new ArrayList<>();
		// Charged teleport jewellery: family -> charges -> id, plus the uncharged version if present
		Map<String, Map<Integer, Integer>> charged = new LinkedHashMap<>();
		List<BankItem> plain = new ArrayList<>();
		for (BankItem item : items)
		{
			if (!isJewellery(item) && !unenchanted.contains(WikiLists.normalize(item.name)))
			{
				continue;
			}
			String norm = WikiLists.normalize(item.name);
			if (unenchanted.contains(norm) && !enchanted.contains(norm))
			{
				raw.add(item);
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

		jewelleryChains(items);
		gemBolts(items);
		raw.removeIf(it -> used.contains(it.id));
		if (!raw.isEmpty())
		{
			raw.sort(Comparator.<BankItem>comparingInt(it -> enchantLevel.getOrDefault(WikiLists.normalize(it.name), 99))
				.thenComparing(it -> it.name));
			header("Other unenchanted");
			addRows(ids(raw));
		}

		// Teleport jewellery with charges lives in the Teleports tab; the freshly enchanted one is in the creation rows
		List<BankItem> enchantedPlain = new ArrayList<>();
		List<BankItem> other = new ArrayList<>();
		for (BankItem p : plain)
		{
			if (used.contains(p.id))
			{
				continue;
			}
			(enchanted.contains(WikiLists.normalize(p.name)) ? enchantedPlain : other).add(p);
		}
		String[] titles = {"Amulets & necklaces", "Rings", "Bracelets"};
		int[] slots = {SLOT_NECK, SLOT_RING, SLOT_HANDS};
		for (int pass = 0; pass < 2; pass++)
		{
			List<BankItem> list = pass == 0 ? enchantedPlain : other;
			for (int i = 0; i < slots.length; i++)
			{
				int slot = slots[i];
				List<BankItem> inSlot = new ArrayList<>();
				for (BankItem p : list)
				{
					if (p.stats != null && p.stats.getSlot() == slot)
					{
						inSlot.add(p);
					}
				}
				if (inSlot.isEmpty())
				{
					continue;
				}
				header((pass == 0 ? "Enchanted - " : "Other ") + titles[i].toLowerCase(Locale.ROOT));
				inSlot.sort(Comparator.<BankItem>comparingInt(it -> -score(Style.ANY, it.stats)).thenComparing(it -> it.name));
				addRows(ids(inSlot));
			}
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

	/** Shades of Mort'ton: burned on a pyre for Prayer and Firemaking xp. */
	private static final List<String> SHADE_REMAINS = Arrays.asList("Loar remains", "Phrin remains", "Riyl remains",
		"Asyn remains", "Fiyr remains", "Urium remains");

	/** Shade pyres and the Ectofuntus. */
	private static boolean burialSupply(String n)
	{
		return n.endsWith("pyre logs") || n.endsWith("bonemeal") || n.equals("bucket of slime");
	}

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
				|| n.equals("bones") || n.endsWith("ensouled head") || n.startsWith("ensouled ")
				|| SHADE_REMAINS.stream().anyMatch(item.name::equalsIgnoreCase))
			{
				bones.add(item.id);
			}
			else if (Arrays.stream(PRAYER_SUPPLIES).anyMatch(n::startsWith) || burialSupply(n))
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
			// Potions first, then what goes with bones and remains (pyre logs, bonemeal, slime)
			supplies.sort(Comparator.comparing((BankItem it) -> burialSupply(it.lower())).thenComparing(it -> it.name));
			List<Integer> ids = new ArrayList<>();
			supplies.forEach(it -> ids.add(it.id));
			addRows(ids);
		}
	}

	private void weight(List<BankItem> items)
	{
		// The OSRS Wiki's weight-reducing clothing (RuneLite's weights don't mark most of it as negative)
		List<BankItem> list = new ArrayList<>();
		List<BankItem> other = new ArrayList<>();
		for (BankItem item : items)
		{
			if (WikiLists.contains("weight_reducing", item.name) || item.stats != null && item.weight < 0)
			{
				(item.stats != null ? list : other).add(item);
			}
		}
		bySlot(list, it -> -it.weight, false); // lightest first
		simpleBar("Other weight-reducing items", other);
	}

	/** Not the kitchen, hunting or fletching knife. */
	private static final Pattern THROWING_KNIFE =
		Pattern.compile("(bronze|iron|steel|black|mithril|adamant|rune|dragon) knife.*");

	private static boolean isThrown(String n)
	{
		return n.contains(" dart") || n.contains("javelin") || n.contains("throwing") || THROWING_KNIFE.matcher(n).matches()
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
				if (item.lower().equals("revenant ether"))
				{
					other.add(item); // charges the Wilderness weapons
				}
				else if (Packs.of(item.name) != null && Packs.of(item.name).only == Category.AMMO)
				{
					(item.lower().contains("arrow") ? arrows : bolts).add(item);
				}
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
			list.sort(Comparator.<BankItem>comparingInt(it -> it.stats == null ? 0 : -it.stats.getRstr())
				.thenComparing(it -> it.name));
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
		if (list.isEmpty())
		{
			return;
		}
		// Most healing first (at your Hitpoints level, as RuneLite's item stats calculate it)
		list.sort(Comparator.<BankItem>comparingInt(it -> -it.heal).thenComparing(it -> it.name));
		header("Food - most healing first");
		addRows(ids(list));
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
			boolean pack = Packs.of(n) != null && Packs.of(n).only == Category.RUNES;
			if (pack || n.endsWith(" rune") && !n.contains("essence"))
			{
				String kind = pack ? Packs.of(n).content.toLowerCase(Locale.ROOT) : n;
				kind = kind.substring(0, kind.length() - " rune".length());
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

	private static final String[][] SPELLBOOKS = {
		{"spells_standard", "Tablets - standard spellbook"}, {"spells_arceuus", "Tablets - Arceuus"},
		{"spells_ancient", "Tablets - Ancient Magicks"}, {"spells_lunar", "Tablets - Lunar"}};

	/**
	 * Tablets by spellbook (in spell level order, from the wiki's Magic recipes), teleport jewellery by charges,
	 * scrolls, then the other teleport items.
	 */
	private void teleports(List<BankItem> items)
	{
		Map<String, Integer> level = new HashMap<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Magic", Collections.emptyList()))
		{
			level.putIfAbsent(WikiLists.normalize(r.output), r.level);
		}
		Map<String, List<BankItem>> tablets = new LinkedHashMap<>();
		for (String[] book : SPELLBOOKS)
		{
			tablets.put(book[1], new ArrayList<>());
		}
		tablets.put("Other tablets", new ArrayList<>());
		List<BankItem> scrolls = new ArrayList<>();
		List<BankItem> other = new ArrayList<>();
		for (BankItem item : items)
		{
			boolean tablet = WikiLists.contains(WikiLists.MAGIC_TABLETS, item.name);
			boolean teleport = WikiLists.contains(WikiLists.TELEPORT_ITEMS, item.name) && !item.lower().equals("rum");
			if (!tablet && !teleport || isJewellery(item) && CHARGES.matcher(item.name).matches())
			{
				continue; // charged jewellery: its own rows below
			}
			if (tablet && item.lower().contains("teleport") || tablet && teleport)
			{
				String book = "Other tablets";
				for (String[] b : SPELLBOOKS)
				{
					if (WikiLists.contains(b[0], item.name))
					{
						book = b[1];
						break;
					}
				}
				tablets.get(book).add(item);
			}
			else if (teleport && isTeleportScroll(item))
			{
				scrolls.add(item);
			}
			else if (teleport)
			{
				other.add(item);
			}
		}
		for (Map.Entry<String, List<BankItem>> e : tablets.entrySet())
		{
			e.getValue().sort(Comparator.<BankItem>comparingInt(it -> level.getOrDefault(WikiLists.normalize(it.name), 99))
				.thenComparing(it -> it.name));
			simpleBar(e.getKey(), e.getValue());
		}
		teleportJewellery(items);
		scrolls.sort(Comparator.comparing(it -> it.name));
		simpleBar("Teleport scrolls", scrolls);
		other.removeIf(it -> used.contains(it.id)); // already in a bar above (teleport jewellery by charges)
		other.sort(Comparator.comparing(it -> it.name));
		simpleBar("Other teleports", other);
	}

	/** One row per teleport jewellery family, most charges on the left, the uncharged version at the end. */
	private void teleportJewellery(List<BankItem> items)
	{
		Map<String, Map<Integer, Integer>> charged = new LinkedHashMap<>();
		Map<String, Integer> plain = new HashMap<>();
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
				plain.put(item.name.toLowerCase(Locale.ROOT), item.id);
			}
		}
		if (charged.isEmpty())
		{
			return;
		}
		header("Teleport jewellery (by charges)");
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
			String base = family.endsWith(" (t)") ? family.substring(0, family.length() - 4) : family;
			Integer uncharged = plain.get(base.toLowerCase(Locale.ROOT));
			if (uncharged != null)
			{
				row.add(uncharged);
			}
			addRows(row, family);
		}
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
	/** Herblore and Farming have their own layouts: graceful (and the like) in a small Gear bar on top. */
	private void gearBar(List<BankItem> items, List<String> special)
	{
		Map<Integer, BankItem> byId = new HashMap<>();
		items.forEach(it -> byId.put(it.id, it));
		List<Integer> gear = new ArrayList<>();
		for (String piece : special)
		{
			addListed(gear, piece, byId);
		}
		for (String piece : GRACEFUL)
		{
			addListed(gear, piece, byId);
		}
		if (!gear.isEmpty())
		{
			header("Gear");
			addRows(gear);
		}
	}

	private static final List<String> FARMING_GEAR = Arrays.asList("Farmer's strawhat", "Farmer's jacket", "Farmer's shirt",
		"Farmer's boro trousers", "Farmer's boots", "Amulet of bounty", "Amulet of nature", "Farming cape", "Farming cape(t)",
		"Seed box", "Open seed box");

	/** "Apples(5)", "Potatoes(10)": what farmers take to watch a patch. */
	private static final Pattern FARM_PAYMENT =
		Pattern.compile("(apples|bananas|oranges|strawberries|tomatoes|potatoes|onions|cabbages)\\(\\d+\\)");

	/** Named "seed" but not for a farming patch: crystal singing seeds, crates, the flower-game seeds. */
	private static boolean notFarmSeed(String n)
	{
		return n.startsWith("crate of ") || n.startsWith("enhanced crystal ") || n.startsWith("crystal ") && n.endsWith(" seed")
			|| n.equals("mithril seeds") || n.equals("adamant seeds");
	}

	/** Go into a compost bin, or on top of it. */
	private static final List<String> COMPOST_MATERIALS = Arrays.asList("weeds", "watermelon", "saltpetre", "volcanic ash");

	private void farming(List<BankItem> items)
	{
		gearBar(items, FARMING_GEAR);
		Set<String> herbSeeds = new HashSet<>();
		for (HerbloreTable.Herb herb : HerbloreTable.HERBS)
		{
			herbSeeds.add(herb.seed.toLowerCase(Locale.ROOT));
		}
		String[] titles = {"Herb seeds", "Allotment seeds", "Hops seeds", "Flower seeds", "Bush seeds", "Fruit tree seeds",
			"Tree & special seeds", "Saplings", "Compost", "Tools", "Payments"};
		List<List<BankItem>> groups = new ArrayList<>();
		for (int i = 0; i < titles.length; i++)
		{
			groups.add(new ArrayList<>());
		}
		for (BankItem item : items)
		{
			String n = item.lower();
			boolean tool = FARMING_TOOLS.contains(n) || n.startsWith("watering can") || n.startsWith("gricoller")
				|| n.contains("compost bucket");
			boolean seed = !tool && !notFarmSeed(n) && (WikiLists.contains("seeds", item.name) || n.endsWith(" seed")
				|| n.endsWith(" seeds") || n.endsWith(" spore") || n.equals("acorn"));
			int g;
			if (n.endsWith("sapling") || n.endsWith("seedling") || n.endsWith("seedling (w)"))
			{
				g = 7;
			}
			else if (seed && herbSeeds.contains(n))
			{
				g = 0;
			}
			else if (seed && startsWithAny(n, ALLOTMENT) && !n.startsWith("potato cactus"))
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
			else if (n.contains("compost") && !n.contains("bucket") || n.equals("supercompost") || n.equals("ultracompost")
				|| COMPOST_MATERIALS.contains(n))
			{
				g = 8;
			}
			else if (tool)
			{
				g = 9;
			}
			else if (FARM_PAYMENT.matcher(n).matches())
			{
				g = 10;
			}
			else if (Packs.of(n) != null && Packs.belongs(Packs.of(n), Category.FARMING))
			{
				g = 9; // packs of pots, sacks and baskets: with the tools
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
	private final Map<String, List<Integer>> sameName = new HashMap<>();

	private void index(List<BankItem> items)
	{
		for (BankItem it : items)
		{
			quantities.merge(it.name.toLowerCase(Locale.ROOT), it.quantity, Integer::sum);
		}
		for (BankItem item : items)
		{
			nameOf.putIfAbsent(item.id, item.name);
			exactName.putIfAbsent(item.lower(), item.id);
			sameName.computeIfAbsent(item.lower(), k -> new ArrayList<>()).add(item.id);
			looseName.putIfAbsent(WikiLists.normalize(item.name), item.id);
		}
		sameName.values().forEach(Collections::sort); // recolours: ids run in the same order for every piece
	}

	/** Bank item for a wiki name: exact name first, then ignoring "(...)" suffixes. -1 if not in the bank. */
	/** Only an item with exactly this name (no dropping of "(...)"), or -1. */
	private int exactLookup(String wikiName)
	{
		Integer id = exactName.get(wikiName.toLowerCase(Locale.ROOT));
		return id == null ? -1 : id;
	}

	private int lookup(String wikiName)
	{
		String lower = wikiName.toLowerCase(Locale.ROOT);
		Integer id = exactName.get(lower);
		if (id == null)
		{
			id = looseName.get(WikiLists.normalize(wikiName));
		}
		if (id == null)
		{
			// "God blessing", "Team cape": the wiki means any item of a kind
			for (String item : GenericNames.items(wikiName))
			{
				String n = item.toLowerCase(Locale.ROOT);
				id = exactName.containsKey(n) ? exactName.get(n) : looseName.get(WikiLists.normalize(item));
				if (id != null)
				{
					break;
				}
			}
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
		weapons(style, own, candidates);

		List<List<Integer>> more = new ArrayList<>();
		List<String> moreLabels = new ArrayList<>();
		for (int slot : EQUIP_ORDER)
		{
			List<BankItem> slotItems = new ArrayList<>();
			if (slot == 3)
			{
				continue; // weapons have their own bars
			}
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
				moreLabels.add(slotName(slot));
			}
		}
		if (!more.isEmpty())
		{
			header("More options (by slot)");
			for (int r = 0; r < more.size(); r++)
			{
				addRows(more.get(r), moreLabels.get(r));
			}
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

	/** Friendly bar titles for the wiki's weapon types, in the order the bars are shown. */
	private static final Map<String, String> WEAPON_BARS = new LinkedHashMap<>();

	static
	{
		String[][] t = {
			{"Stab sword", "Daggers & stab swords"}, {"Slash sword", "Scimitars & slash swords"}, {"Slash", "Scimitars & slash swords"},
			{"2h sword", "2h swords"}, {"Whip", "Whips"}, {"Blunt", "Maces & hammers"}, {"Bludgeon", "Maces & hammers"},
			{"Spiked", "Spiked weapons"}, {"Claw", "Claws"}, {"Axe", "Axes"}, {"Spear", "Spears & hastae"},
			{"Polearm", "Halberds"}, {"Partisan", "Partisans"}, {"Scythe", "Scythes"}, {"Flail", "Flails"},
			{"Extending chain mace", "Flails"}, {"Bulwark", "Bulwarks"}, {"Multi-melee", "Multi-style melee"},
			{"Pickaxe", "Pickaxes"}, {"Banner", "Banners"},
			{"Bow", "Bows"}, {"Crossbow", "Crossbows"}, {"Thrown", "Thrown weapons"}, {"Chinchompas", "Chinchompas"},
			{"Blaster", "Blasters"}, {"Gun", "Guns"},
			{"Powered staff", "Powered staves"}, {"Powered wand", "Powered staves"}, {"Staff", "Staves"},
			{"Bladed staff", "Staves"}, {"Polestaff", "Staves"}, {"Powered book", "Books"}, {"Salamander", "Salamanders"},
			{"Multi-style", "Multi-style"}, {"Unarmed", "Unarmed"},
		};
		for (String[] pair : t)
		{
			WEAPON_BARS.put(pair[0], pair[1]);
		}
	}

	/** Special attack weapons first (they're kept for the spec, not stats), then one bar per weapon type. */
	private void weapons(Style style, List<BankItem> own, List<BankItem> candidates)
	{
		List<BankItem> specs = new ArrayList<>();
		for (BankItem it : candidates)
		{
			if (it.stats.getSlot() == 3 && !used.contains(it.id) && WikiLists.contains("spec_weapons", it.name)
				&& (styleOf(it.stats) == style || styleOf(it.stats) == Style.ANY))
			{
				specs.add(it);
			}
		}
		if (!specs.isEmpty())
		{
			specs.sort(Comparator.<BankItem>comparingInt(it -> -score(style, it.stats)).thenComparing(it -> it.name));
			header("Special attack weapons");
			addRows(ids(specs));
		}

		Map<String, List<BankItem>> byBar = new LinkedHashMap<>();
		for (String bar : WEAPON_BARS.values())
		{
			byBar.putIfAbsent(bar, new ArrayList<>());
		}
		byBar.put("Other weapons", new ArrayList<>());
		for (BankItem it : own)
		{
			if (it.stats.getSlot() != 3 || used.contains(it.id))
			{
				continue;
			}
			String type = WikiLists.weaponType(it.name);
			String bar = type == null ? "Other weapons" : WEAPON_BARS.getOrDefault(type, "Other weapons");
			byBar.get(bar).add(it);
		}
		for (Map.Entry<String, List<BankItem>> e : byBar.entrySet())
		{
			List<BankItem> list = e.getValue();
			if (list.isEmpty())
			{
				continue;
			}
			list.sort(Comparator.<BankItem>comparingInt(it -> -score(style, it.stats)).thenComparing(it -> it.name));
			header(e.getKey());
			addRows(ids(list));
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
		addRows(set, "hands - feet - ring");
	}

	static String slotName(int slot)
	{
		for (int i = 0; i < SLOT_ORDER.length; i++)
		{
			if (SLOT_ORDER[i] == slot)
			{
				return SLOT_TITLES[i];
			}
		}
		return "";
	}

	// ---------------------------------------------------------------------------------------------- boss BiS

	private static final List<String> BIS_SLOTS = Arrays.asList("head", "cape", "neck", "ammo", "weapon", "shield",
		"body", "legs", "hands", "feet", "ring", "special");

	/** The wiki's recommended equipment for the picked boss, per setup and slot, showing only what you own. */
	private void bis(List<BankItem> items)
	{
		if (options.bisBoss != null)
		{
			bisFor(options.bisBoss);
		}
	}

	/** The wiki's recommended equipment tables for a page (boss or minigame): a bar per setup, a row per slot. */
	private void bisFor(String boss)
	{
		for (WikiLists.BisSetup setup : WikiLists.bis())
		{
			if (!setup.boss.equalsIgnoreCase(boss))
			{
				continue;
			}
			List<List<Integer>> rows = new ArrayList<>();
			List<String> rowSlots = new ArrayList<>();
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
						// Barrows brothers' pieces differ, so every one you have; of other kinds ("God blessing") just one
						List<String> wanted = GenericNames.isBarrows(name)
							? GenericNames.barrows(name, slot, setup.style) : Collections.singletonList(name);
						for (String n : wanted)
						{
							int id = lookup(n);
							// Items another setup already shows are included too: they appear as copies
							if (id != -1 && !row.contains(id) && row.size() < COLUMNS)
							{
								row.add(id); // best preference first, left to right
							}
						}
					}
				}
				if (!row.isEmpty())
				{
					rows.add(row);
					rowSlots.add(Character.toUpperCase(slot.charAt(0)) + slot.substring(1));
				}
			}
			if (rows.isEmpty())
			{
				continue;
			}
			header(setup.style);
			for (int r = 0; r < rows.size(); r++)
			{
				addRows(rows.get(r), rowSlots.get(r));
			}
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
		SKILL_LISTS.put("Firemaking", Collections.singletonList("logs"));
		SKILL_LISTS.put("Crafting", Collections.singletonList("gems"));
	}

	/** Tier rows per skill: fixed columns left to right (lowest tier first), gaps where you have none. */
	/** Every fur (OSRS Wiki), lowest level first: one list for the Crafting and Hunter tabs. */
	private static final String[] FURS = {"Bear fur", "Grey wolf fur", "Polar kebbit fur", "Common kebbit fur",
		"Feldip weasel fur", "Desert devil fur", "Spotted kebbit fur", "Dark kebbit fur", "Dashing kebbit fur",
		"Fox fur", "Larupia fur", "Tatty larupia fur", "Graahk fur",
		"Tatty graahk fur", "Kyatt fur", "Tatty kyatt fur", "Jaguar fur", "Sunlight antelope fur", "Moonlight antelope fur",
		"Wyrmscraig goat fur", "Trimmed fur"};

	/** Items a skill's "Materials & products" also shows, in this order (Mining: the bars its ores make). */
	private static final Map<String, List<String>> FLOW_EXTRAS = new HashMap<>();

	private static final Map<String, List<String[]>> TIER_ROWS = new HashMap<>();

	/** Used by a Sailing recipe, but everyday items with a place of their own. */
	private static final Pattern SAILING_EVERYDAY = Pattern.compile(".* rune|.* dye|tinderbox|knife");

	/**
	 * Sailing, from the OSRS Wiki's Sailing categories: gear and boosts, boat parts and schematics, shipbuilding
	 * supplies in tier rows, cannonballs, salvage, sea charting finds and Barracuda Trials.
	 */
	private void sailing(List<BankItem> items)
	{
		Map<Integer, BankItem> byId = new HashMap<>();
		for (BankItem it : items)
		{
			byId.put(it.id, it);
		}
		List<BankItem> gear = new ArrayList<>();
		List<BankItem> parts = new ArrayList<>();
		List<BankItem> cannon = new ArrayList<>();
		List<BankItem> salvage = new ArrayList<>();
		List<BankItem> charting = new ArrayList<>();
		List<BankItem> barracuda = new ArrayList<>();
		WikiLists.SkillData data = WikiLists.skills().get("Sailing");
		Set<String> outfit = new HashSet<>();
		if (data != null)
		{
			for (WikiLists.NamedSet set : data.outfits)
			{
				for (String piece : set.pieces)
				{
					outfit.add(piece.toLowerCase(Locale.ROOT));
				}
			}
			for (String item : data.items)
			{
				outfit.add(item.toLowerCase(Locale.ROOT));
			}
		}
		for (BankItem it : items)
		{
			String n = it.lower();
			if (anyTierItem(it.name) && TIER_ROWS.get("Sailing").stream().anyMatch(r -> Arrays.asList(r).subList(1, r.length)
				.stream().anyMatch(x -> x.equalsIgnoreCase(it.name))))
			{
				continue; // in the supply tier rows
			}
			if (outfit.contains(n) || WikiLists.contains("sailing_boosts", it.name) || n.startsWith("sailing cape"))
			{
				gear.add(it);
			}
			else if (n.contains("cannonball"))
			{
				cannon.add(it);
			}
			else if (n.contains("salvage"))
			{
				salvage.add(it);
			}
			else if (WikiLists.contains("barracuda_trials", it.name) || n.endsWith(" cruiser's shoes"))
			{
				barracuda.add(it);
			}
			else if (WikiLists.contains("sailing_boats", it.name) || n.endsWith(" schematic")
				|| n.endsWith(" paint") && !n.contains("dark bow")
				|| n.endsWith(" sail fabric") || n.endsWith(" sail"))
			{
				parts.add(it);
			}
			// exact: "Banana (Sea charting)" is scenery, not the fruit
			else if (WikiLists.containsExact("sea_charting", it.name)
				|| n.endsWith(")") && WikiLists.contains("sea_charting", it.name))
			{
				charting.add(it);
			}
		}
		// Boat parts in the order you build them (Sailing recipe level), the rest by name
		Map<String, Integer> level = new HashMap<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Sailing", Collections.emptyList()))
		{
			level.putIfAbsent(r.output.toLowerCase(Locale.ROOT), r.level);
			for (String m : r.materials)
			{
				level.putIfAbsent(m.toLowerCase(Locale.ROOT), r.level);
			}
		}
		parts.sort(Comparator.<BankItem>comparingInt(it -> level.getOrDefault(it.lower(), 999)).thenComparing(it -> it.name));
		simpleBar("Gear & boosts", gear);
		simpleBar("Boat parts & schematics", parts);
		tierRows("Sailing", byId);
		cannon.sort(Comparator.comparing(it -> it.name));
		simpleBar("Cannonballs", cannon);
		salvage.sort(Comparator.comparing(it -> it.name));
		simpleBar("Salvage", salvage);
		charting.sort(Comparator.comparing(it -> it.name));
		simpleBar("Sea charting finds", charting);
		simpleBar("Barracuda Trials", barracuda);
		// Anything else a Sailing recipe makes or uses (so nothing Sailing-related is left out)
		Set<String> sailingNames = new HashSet<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Sailing", Collections.emptyList()))
		{
			sailingNames.add(r.output.toLowerCase(Locale.ROOT));
			r.materials.forEach(m -> sailingNames.add(m.toLowerCase(Locale.ROOT)));
		}
		List<BankItem> other = new ArrayList<>();
		for (BankItem it : items)
		{
			if (sailingNames.contains(it.lower()) && !used.contains(it.id) && !anyTierItem(it.name)
				&& !SAILING_EVERYDAY.matcher(it.lower()).matches())
			{
				other.add(it);
			}
		}
		other.sort(Comparator.comparingInt((BankItem it) -> level.getOrDefault(it.lower(), 999)).thenComparing(it -> it.name));
		other.addAll(packs(items));
		simpleBar("Other Sailing items", other);
	}

	/**
	 * Magic (enchant): one row per enchantment you have something for, from the wiki's Magic recipes that use a cosmic
	 * rune: the item, the runes, the enchanted result. Jewellery and bolts; lowest level first.
	 */
	private void enchanting(List<BankItem> items)
	{
		Map<String, Integer> byName = byName(items);
		List<WikiLists.Recipe> enchants = new ArrayList<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Magic", Collections.emptyList()))
		{
			if (r.materials.contains("Cosmic rune") && r.facility.isEmpty())
			{
				enchants.add(r);
			}
		}
		boolean headed = false;
		for (WikiLists.Recipe r : enchants)
		{
			String input = null;
			List<String> runes = new ArrayList<>();
			for (String m : r.materials)
			{
				if (m.endsWith(" rune"))
				{
					runes.add(m);
				}
				else if (input == null)
				{
					input = m;
				}
			}
			if (input == null || find(byName, input) == -1 && find(byName, r.output) == -1)
			{
				continue; // you have neither the item nor its enchanted version
			}
			// Hidden by the name shown on the row (charges dropped: "Castle wars bracelet", not "...(3)")
			String rowName = CHARGES.matcher(r.output).matches() ? r.output.replaceAll("\\s*\\(\\s*\\d+\\s*\\)$", "") : r.output;
			if (recipeHidden(rowName) || tooHigh("Magic", r.level))
			{
				continue;
			}
			if (!headed)
			{
				header("Enchanting:  item - runes - enchanted");
				headed = true;
			}
			List<String> cells = new ArrayList<>();
			cells.add(input);
			cells.addAll(runes);
			cells.add(r.output);
			while (cells.size() > COLUMNS - 2)
			{
				cells.remove(cells.size() - 2);
			}
			List<Integer> row = new ArrayList<>();
			for (String n : cells)
			{
				row.add(find(byName, n));
			}
			addRows(row);
			int rowIndex = rows.size() - 1;
			String name = CHARGES.matcher(r.output).matches() ? r.output.replaceAll("\\s*\\(\\s*\\d+\\s*\\)$", "") : r.output;
			RowLabel label = new RowLabel(rowIndex, cells.size(), name);
			if (!suppress)
			{
				hideKeys.put(rowIndex, name);
				int make = Math.min(qty(input), qty("Cosmic rune"));
				if (options.makeHighlight)
				{
					label.note = make > 0 ? "can make " + make : null;
					label.warn = levelWarning("Magic", r.level);
				}
				if (options.herbloreGhosts)
				{
					for (int c = 0; c < row.size(); c++)
					{
						if (row.get(c) == -1)
						{
							addGhost(new Ghost(rowIndex * COLUMNS + c, cells.get(c)));
						}
					}
				}
			}
			addLabel(label);
		}
	}

	/** Hunter: under your bird houses, the seeds you have for them and how many they take. */
	private void birdHouseSeeds(List<Integer> houseIds, Map<Integer, BankItem> byId)
	{
		long houses = houseIds.stream().filter(byId::containsKey).mapToLong(id -> byId.get(id).quantity).sum();
		if (houses == 0 || suppress)
		{
			return; // only placeholders
		}
		Map<Integer, BankItem> byReal = new HashMap<>();
		byId.values().forEach(it -> byReal.merge(it.realId, it, (a, b) -> a.quantity >= b.quantity ? a : b));
		java.util.function.IntUnaryOperator have = id -> byReal.containsKey(id) ? byReal.get(id).quantity : 0;
		List<int[]> seeds = BirdHouses.banked(have);
		List<Integer> ids = new ArrayList<>();
		seeds.stream().limit(5).forEach(s -> ids.add(byReal.get(s[0]).id));
		long need = houses * BirdHouses.PER_HOUSE;
		if (ids.isEmpty())
		{
			rows.add(emptyRow());
			Ghost ghost = new Ghost((rows.size() - 1) * COLUMNS, null, BirdHouses.icon(have));
			ghost.need = need;
			ghost.tip = BirdHouses.tip(houses, have, options.itemName);
			addGhost(ghost);
		}
		else
		{
			addRows(ids);
		}
		RowLabel label = new RowLabel(rows.size() - 1, Math.max(1, ids.size()), "Bird house seeds");
		label.note = String.format("need %,d", need);
		long missing = need - BirdHouses.total(have);
		label.warn = missing > 0 ? "short " + CalculatorView.compact(missing) : null;
		addLabel(label);
	}

	/** A skill's fixed-position tier rows (lowest tier left, gaps for missing tiers, copies for items shown above). */
	private void tierRows(String skill, Map<Integer, BankItem> byId)
	{
		List<String[]> tiers = TIER_ROWS.getOrDefault(skill, Collections.emptyList());
		for (int t = 0; t < tiers.size(); )
		{
			String[] tier = tiers.get(t);
			int bar = tier[0].indexOf('|');
			if (bar < 0)
			{
				// A single tier bar (planks, ores...): fixed positions, gaps for missing tiers
				// Fixed tier positions only when the tiers fit on one row; longer rows (gem tips, furs...) are packed so a
				// high tier doesn't wrap onto its own row under an empty one
				List<Integer> row = tierIds(tier, byId, options.tierGaps && FIXED_TIERS.get(tier) <= COLUMNS);
				if (row.stream().anyMatch(id -> id != -1))
				{
					header(tier[0]);
					addRows(row);
					if (tier[0].equals("Bird houses"))
					{
						birdHouseSeeds(row, byId);
					}
				}
				t++;
				continue;
			}
			// "Bows|Longbows": the group's rows share one bar; owned items packed side by side in tier order, each row
			// labelled, labels lined up
			String group = tier[0].substring(0, bar);
			List<List<Integer>> rowsOfGroup = new ArrayList<>();
			List<String> names = new ArrayList<>();
			while (t < tiers.size() && tiers.get(t)[0].startsWith(group + "|"))
			{
				List<Integer> row = tierIds(tiers.get(t), byId, false);
				if (!row.isEmpty())
				{
					rowsOfGroup.add(row);
					names.add(tiers.get(t)[0].substring(group.length() + 1));
				}
				t++;
			}
			if (rowsOfGroup.isEmpty())
			{
				continue;
			}
			int labelColumn = 0;
			for (List<Integer> row : rowsOfGroup)
			{
				labelColumn = Math.max(labelColumn, row.size());
			}
			labelColumn = Math.min(labelColumn, COLUMNS - 2);
			header(group);
			for (int r = 0; r < rowsOfGroup.size(); r++)
			{
				addRows(rowsOfGroup.get(r));
				// A lone row doesn't need a name: the bar's title already says it
				if (rowsOfGroup.size() > 1 && rowsOfGroup.get(r).size() <= COLUMNS - 2)
				{
					addLabel(new RowLabel(rows.size() - 1, labelColumn, names.get(r)));
				}
			}
		}
	}

	/** A tier row's items you have: in tier order, with gaps for missing tiers or (packed) without. */
	private List<Integer> tierIds(String[] tier, Map<Integer, BankItem> byId, boolean gaps)
	{
		List<Integer> row = new ArrayList<>();
		for (int i = 1; i < tier.length; i++)
		{
			// exact: "Oak shortbow (u)" isn't "Oak shortbow", "Mithril bolts (unf)" isn't "Mithril bolts"
			int id = exactLookup(tier[i]);
			BankItem it = id == -1 ? null : byId.get(id);
			if (it != null && !row.contains(it.id))
			{
				row.add(it.id);
			}
			else if (gaps && i <= FIXED_TIERS.get(tier))
			{
				row.add(-1);
			}
		}
		while (!row.isEmpty() && row.get(row.size() - 1) == -1)
		{
			row.remove(row.size() - 1); // no empty wrap-around row when the top tier is missing
		}
		return row;
	}

	/** Tier rows with items off the ladder ("+Lead bar"): how many of the row's names keep a fixed place. */
	private static final Map<String[], Integer> FIXED_TIERS = new java.util.IdentityHashMap<>();

	private static List<String> withoutMarks(String[] names)
	{
		List<String> out = new ArrayList<>();
		for (String n : names)
		{
			out.add(n.startsWith("+") ? n.substring(1) : n);
		}
		return out;
	}

	/** Names starting with "+" come after the tiers, without a gap when you have none. */
	private static void tiers(String skill, String title, String... names)
	{
		String[] row = new String[names.length + 1];
		row[0] = title;
		System.arraycopy(withoutMarks(names).toArray(new String[0]), 0, row, 1, names.length);
		FIXED_TIERS.put(row, (int) Arrays.stream(names).filter(n -> !n.startsWith("+")).count());
		TIER_ROWS.computeIfAbsent(skill, k -> new ArrayList<>()).add(row);
	}

	static
	{
		String[] logs = {"Logs", "Oak logs", "Willow logs", "Teak logs", "Maple logs", "Mahogany logs", "Yew logs",
			"Camphor logs", "Magic logs", "Ironwood logs", "Redwood logs", "Rosewood logs"};
		String[] ores = {"Copper ore", "Tin ore", "Iron ore", "Silver ore", "Lead ore", "Coal", "Gold ore",
			"Mithril ore", "Adamantite ore", "Nickel ore", "Runite ore"};
		String[] bars = {"Bronze bar", "Iron bar", "Steel bar", "Silver bar", "Gold bar", "Mithril bar", "Adamantite bar",
			"Runite bar", "+Lead bar", "+Cupronickel bar"};
		String[] uncut = {"Uncut opal", "Uncut jade", "Uncut red topaz", "Uncut sapphire", "Uncut emerald", "Uncut ruby",
			"Uncut diamond", "Uncut dragonstone"};
		String[] cut = {"Opal", "Jade", "Red topaz", "Sapphire", "Emerald", "Ruby", "Diamond", "Dragonstone"};
		tiers("Construction", "Planks (by tier)", "Plank", "Oak plank", "Teak plank", "Mahogany plank", "Camphor plank",
			"Ironwood plank", "Rosewood plank");
		tiers("Construction", "Nails (by tier)", "Bronze nails", "Iron nails", "Steel nails", "Black nails",
			"Mithril nails", "Adamantite nails", "Rune nails");
		tiers("Construction", "Other materials", "Bolt of cloth", "Limestone brick", "Marble block", "Gold leaf",
			"Magic stone", "Soft clay", "Molten glass", "Steel bar", "+Cupronickel bar");
		tiers("Smithing", "Ores (by tier)", ores);
		tiers("Smithing", "Bars (by tier)", bars);
		FLOW_EXTRAS.put("Mining", withoutMarks(bars)); // finished bars with the ores, in Materials & products
		tiers("Mining", "Ores (by tier)", ores);
		tiers("Mining", "Uncut gems (by tier)", uncut);
		tiers("Crafting", "Hides (by tier)", "Cowhide", "Snake hide", "Yak-hide", "Green dragonhide", "Blue dragonhide",
			"Red dragonhide", "Black dragonhide");
		tiers("Crafting", "Leather (by tier)", "Leather", "Hard leather", "Snakeskin", "Cured yak-hide", "Green dragon leather",
			"Blue dragon leather", "Red dragon leather", "Black dragon leather");
		tiers("Crafting", "Furs", FURS);
		tiers("Crafting", "Jewellery bars", "Silver bar", "Gold bar");
		tiers("Crafting", "Uncut gems (by tier)", uncut);
		tiers("Crafting", "Cut gems (by tier)", cut);
		tiers("Fletching", "Logs (by tier)", logs);
		// Fletching, by stage (unfinished, then finished), a labelled row per kind, lowest tier on the left
		tiers("Fletching", "Unfinished bows|Shortbows (u)", "Shortbow (u)", "Oak shortbow (u)", "Willow shortbow (u)",
			"Maple shortbow (u)", "Yew shortbow (u)", "Magic shortbow (u)");
		tiers("Fletching", "Unfinished bows|Longbows (u)", "Longbow (u)", "Oak longbow (u)", "Willow longbow (u)",
			"Maple longbow (u)", "Yew longbow (u)", "Magic longbow (u)");
		tiers("Fletching", "Unfinished bows|Stocks", "Wooden stock", "Oak stock", "Willow stock", "Teak stock",
			"Maple stock", "Mahogany stock", "Yew stock", "Magic stock");
		tiers("Fletching", "Unfinished bows|Limbs", "Bronze limbs", "Iron limbs", "Steel limbs", "Mithril limbs",
			"Adamantite limbs", "Runite limbs", "Dragon limbs");
		tiers("Fletching", "Unfinished bows|Crossbows (u)", "Bronze crossbow (u)", "Blurite crossbow (u)",
			"Iron crossbow (u)", "Steel crossbow (u)", "Mithril crossbow (u)", "Adamant crossbow (u)", "Runite crossbow (u)",
			"Dragon crossbow (u)");
		tiers("Fletching", "Unfinished arrows|Shafts & headless", "Arrow shaft", "Headless arrow", "Feather", "Bow string");
		tiers("Fletching", "Unfinished arrows|Arrowtips", "Bronze arrowtips", "Iron arrowtips", "Steel arrowtips",
			"Mithril arrowtips", "Adamant arrowtips", "Rune arrowtips", "Amethyst arrowtips", "Dragon arrowtips",
			"Broad arrowheads");
		tiers("Fletching", "Unfinished bolts|Bolts (unf)", "Bronze bolts (unf)", "Blurite bolts (unf)", "Iron bolts (unf)",
			"Silver bolts (unf)", "Steel bolts (unf)", "Mithril bolts (unf)", "Adamant bolts(unf)", "Runite bolts (unf)",
			"Dragon bolts (unf)", "Unfinished broad bolts");
		tiers("Fletching", "Unfinished darts & javelins|Dart tips", "Bronze dart tip", "Iron dart tip", "Steel dart tip",
			"Mithril dart tip", "Adamant dart tip", "Rune dart tip", "Amethyst dart tip", "Dragon dart tip");
		tiers("Fletching", "Unfinished darts & javelins|Javelin tips", "Javelin shaft", "Bronze javelin tips",
			"Iron javelin tips", "Steel javelin tips", "Mithril javelin tips", "Adamant javelin tips", "Rune javelin tips",
			"Amethyst javelin tips", "Dragon javelin tips");
		tiers("Fletching", "Bows|Shortbows", "Shortbow", "Oak shortbow", "Willow shortbow", "Maple shortbow", "Yew shortbow",
			"Magic shortbow");
		tiers("Fletching", "Bows|Longbows", "Longbow", "Oak longbow", "Willow longbow", "Maple longbow", "Yew longbow",
			"Magic longbow");
		tiers("Fletching", "Bows|Crossbows", "Bronze crossbow", "Blurite crossbow", "Iron crossbow", "Steel crossbow",
			"Mithril crossbow", "Adamant crossbow", "Rune crossbow", "Dragon crossbow");
		// All finished ammo under one bar
		tiers("Fletching", "Ammo|Arrows", "Bronze arrow", "Iron arrow", "Steel arrow", "Mithril arrow", "Adamant arrow",
			"Rune arrow", "Amethyst arrow", "Dragon arrow", "Broad arrows");
		tiers("Fletching", "Ammo|Bolts", "Bronze bolts", "Blurite bolts", "Iron bolts", "Silver bolts", "Steel bolts",
			"Mithril bolts", "Adamant bolts", "Runite bolts", "Dragon bolts", "Broad bolts", "Amethyst broad bolts");
		tiers("Fletching", "Ammo|Darts", "Bronze dart", "Iron dart", "Steel dart", "Mithril dart", "Adamant dart",
			"Rune dart", "Amethyst dart", "Dragon dart");
		tiers("Fletching", "Ammo|Javelins", "Bronze javelin", "Iron javelin", "Steel javelin", "Mithril javelin",
			"Adamant javelin", "Rune javelin", "Amethyst javelin", "Dragon javelin");
		// After everything else (the user's wish): gem bolt tips, lowest gem first
		tiers("Fletching-late", "Gem bolt tips", "Opal bolt tips", "Jade bolt tips", "Pearl bolt tips", "Topaz bolt tips",
			"Sapphire bolt tips", "Emerald bolt tips", "Ruby bolt tips", "Diamond bolt tips", "Dragonstone bolt tips",
			"Onyx bolt tips", "Amethyst bolt tips");
		tiers("Woodcutting", "Logs (by tier)", logs);
		tiers("Firemaking", "Logs (by tier)", logs);
		// Hunter: what you catch (the wiki has no Hunter recipes for these), packed rows per kind, lowest tier first
		tiers("Hunter", "Chinchompas & salamanders|Chinchompas", "Chinchompa", "Red chinchompa", "Black chinchompa");
		tiers("Hunter", "Chinchompas & salamanders|Salamanders", "Swamp lizard", "Orange salamander", "Red salamander",
			"Black salamander", "Tecu salamander");
		tiers("Hunter", "Impling jars", "Baby impling jar", "Young impling jar", "Gourmet impling jar", "Earth impling jar",
			"Essence impling jar", "Eclectic impling jar", "Nature impling jar", "Magpie impling jar", "Ninja impling jar",
			"Crystal impling jar", "Dragon impling jar", "Lucky impling jar");
		tiers("Hunter", "Bird houses", "Bird house", "Oak bird house", "Willow bird house", "Teak bird house",
			"Maple bird house", "Mahogany bird house", "Yew bird house", "Magic bird house", "Redwood bird house");
		tiers("Hunter", "Butterflies & moths", "Ruby harvest", "Sapphire glacialis", "Snowy knight", "Black warlock",
			"Sunlight moth", "Moonlight moth");
		tiers("Hunter", "Furs", FURS);
		// Kebbit parts and rare creature parts: no row of their own, just with the other materials
		List<String> pyres = new ArrayList<>(SHADE_REMAINS);
		pyres.addAll(Arrays.asList("Olive oil(4)", "Olive oil(3)", "Olive oil(2)", "Olive oil(1)")); // for sacred oil
		FLOW_EXTRAS.put("Firemaking", pyres);
		// What bow and crossbow strings are made from (a Crafting recipe, but you make them to fletch)
		FLOW_EXTRAS.put("Fletching", Arrays.asList("Flax", "Sinew"));
		// Turned into a listed ingredient without giving xp, so no recipe of the skill names them
		FLOW_EXTRAS.put("Cooking", Arrays.asList("Grain", "Pot", "Jug", "Garlic", "Gianne dough", "Batta tin", "Crunchy tray",
			"Gnomebowl mould", "Skewer stick"));
		FLOW_EXTRAS.put("Construction", Arrays.asList("Sawmill voucher"));
		FLOW_EXTRAS.put("Hunter", Arrays.asList("Kebbit teeth", "Kebbit teeth dust", "Kebbit claws", "Kebbit spike",
			"Long kebbit spike", "Black butterfly wing", "Chinchompa tuft", "Red chinchompa tuft", "Kebbity tuft", "Herby tuft"));
		tiers("Hunter", "Hunter meat", "Raw bird meat", "Raw rabbit", "Raw beast meat", "Raw wild kebbit",
			"Raw barb-tailed kebbit", "Raw dashing kebbit", "Raw larupia", "Raw graahk", "Raw kyatt", "Raw pyre fox",
			"Raw sunlight antelope", "Raw moonlight antelope", "Raw moss lizard");
		// Sailing: shipbuilding supplies
		tiers("Sailing", "Planks (by tier)", "Plank", "Oak plank", "Teak plank", "Mahogany plank", "Camphor plank",
			"Ironwood plank", "Rosewood plank");
		tiers("Sailing", "Nails (by tier)", "Bronze nails", "Iron nails", "Steel nails", "Mithril nails",
			"Adamantite nails", "Rune nails");
		tiers("Sailing", "Bars (by tier)", "Bronze bar", "Iron bar", "Steel bar", "Lead bar", "Mithril bar",
			"Adamantite bar", "Runite bar", "+Cupronickel bar");
		tiers("Sailing", "Logs (by tier)", "Logs", "Oak logs", "Teak logs", "Mahogany logs", "Camphor logs",
			"Ironwood logs", "Rosewood logs");
		tiers("Sailing", "Rope, tar & cloth", "Rope", "Swamp tar", "Swamp paste", "Bolt of linen", "Bolt of canvas",
			"Bolt of cotton");
		tiers("Sailing", "Repair kits", "Repair kit", "Oak repair kit", "Teak repair kit", "Mahogany repair kit",
			"Camphor repair kit", "Ironwood repair kit", "Rosewood repair kit");
		tiers("Sailing", "Hull & keel parts|Hull parts", "Wooden hull parts", "Oak hull parts", "Teak hull parts",
			"Mahogany hull parts", "Camphor hull parts", "Ironwood hull parts", "Rosewood hull parts");
		tiers("Sailing", "Hull & keel parts|Large hull parts", "Large wooden hull parts", "Large oak hull parts",
			"Large teak hull parts", "Large mahogany hull parts", "Large camphor hull parts", "Large ironwood hull parts",
			"Large rosewood hull parts");
		tiers("Sailing", "Hull & keel parts|Keel parts", "Bronze keel parts", "Iron keel parts", "Steel keel parts",
			"Mithril keel parts", "Adamant keel parts", "Rune keel parts", "Dragon keel parts");
		tiers("Sailing", "Hull & keel parts|Large keel parts", "Large bronze keel parts", "Large iron keel parts",
			"Large steel keel parts", "Large mithril keel parts", "Large adamant keel parts", "Large rune keel parts",
			"Large dragon keel parts");
		tiers("Runecraft", "Essence", "Rune essence", "Pure essence", "Daeyalt essence", "Dark essence block",
			"Dark essence fragments");
	}

	/** Minigame currencies and reward items that belong with a skill. */
	private static final Map<String, List<String>> SKILL_EXTRAS = new HashMap<>();

	static
	{
		SKILL_EXTRAS.put("Runecraft", Arrays.asList("Abyssal pearls", "Guardian fragments", "Guardian essence",
			"Catalytic guardian stone", "Elemental guardian stone", "Polyelemental guardian stone", "Abyssal lantern",
			"Abyssal needle", "Intricate pouch", "Abyssal green dye", "Abyssal blue dye", "Abyssal red dye",
			"Ourania teleport", "Blood essence", "Tiara", "Pure essence"));
		SKILL_EXTRAS.put("Mining", Arrays.asList("Golden nugget", "Unidentified minerals", "Stardust", "Pay-dirt",
			"Calcified deposit", "Calcite", "Pyrophosphite", "Ore pack", "Soft clay", "Blessed bone shards"));
		SKILL_EXTRAS.put("Agility", Arrays.asList("Mark of grace", "Hallowed mark", "Hallowed token", "Brimhaven voucher",
			"Agility arena ticket", "Termites"));
		SKILL_EXTRAS.put("Fishing", Arrays.asList("Spirit flakes", "Molch pearl", "Golden tench",
			"King worm", "Minnow"));
		SKILL_EXTRAS.put("Woodcutting", Arrays.asList("Anima-infused bark", "Bird nest", "Clue nest (beginner)",
			"Clue nest (easy)", "Clue nest (medium)", "Clue nest (hard)", "Clue nest (elite)", "Forester's ration",
			"Petal garland", "Clothes pouch"));
		SKILL_EXTRAS.put("Firemaking", Arrays.asList("Burnt page", "Supply crate", "Phoenix", "Bruma root", "Bruma kindling"));
		SKILL_EXTRAS.put("Hunter", Arrays.asList("Molch pearl", "Hunters' loot sack (basic)", "Hunters' loot sack (adept)",
			"Hunters' loot sack (expert)", "Hunters' loot sack (master)", "Impling jar", "Magic box"));
		SKILL_EXTRAS.put("Construction", Arrays.asList("Supply crate (Mahogany Homes)"));
		SKILL_EXTRAS.put("Farming", Arrays.asList("Grapes", "Bologa's blessing", "Seed pack"));
		SKILL_EXTRAS.put("Thieving", Arrays.asList("House keys", "Valuables", "Dark key", "Thieving tome",
			"Winter sq'irk", "Spring sq'irk", "Autumn sq'irk", "Summer sq'irk", "Winter sq'irkjuice", "Spring sq'irkjuice",
			"Autumn sq'irkjuice", "Summer sq'irkjuice", "Rogue's equipment crate", "Strange old lockpick",
			"Strange old lockpick (full)", "Ivory comb",
			"Pottery scarab", "Pottery statuette", "Stone seal", "Stone scarab", "Stone statuette", "Gold seal",
			"Golden scarab", "Golden statuette"));
		SKILL_EXTRAS.put("Smithing", Arrays.asList("Ore pack", "Double ammo mould", "Coal bag", "Ice gloves"));
		SKILL_EXTRAS.put("Cooking", Arrays.asList("Cooking gauntlets"));
	}

	/** Standard tools per skill that the wiki's recipes don't list as tools. */
	private static final Map<String, List<String>> SKILL_TOOLS = new HashMap<>();

	static
	{
		SKILL_TOOLS.put("Smithing", Arrays.asList("Hammer", "Imcando hammer", "Ammo mould", "Double ammo mould",
			"Coal bag", "Open coal bag", "Ice gloves", "Goldsmith gauntlets", "Smiths gloves (i)"));
		SKILL_TOOLS.put("Crafting", Arrays.asList("Chisel", "Needle", "Thread", "Glassblowing pipe", "Ring mould",
			"Necklace mould", "Amulet mould", "Bracelet mould", "Tiara mould", "Holy mould", "Unholy mould", "Sickle mould",
			"Bolt mould", "Gem bag", "Open gem bag", "Gem pouch", "Open gem pouch", "Gem satchel", "Open gem satchel",
			"Gem tote", "Open gem tote", "Gem sack", "Open gem sack", "Costume needle"));
		SKILL_TOOLS.put("Fletching", Arrays.asList("Knife", "Chisel", "Bow string", "Feather", "Fletching knife",
			"Log basket", "Open log basket", "Forestry kit"));
		SKILL_TOOLS.put("Construction", Arrays.asList("Hammer", "Saw", "Crystal saw", "Imcando hammer", "Amy's saw",
			"Plank sack"));
		SKILL_TOOLS.put("Cooking", Arrays.asList("Cooking gauntlets", "Knife", "Pestle and mortar"));
		SKILL_TOOLS.put("Firemaking", Arrays.asList("Tinderbox", "Bruma torch", "Bruma torch (off-hand)",
			"Log basket", "Open log basket", "Forestry kit", "Red firelighter", "Green firelighter", "Blue firelighter",
			"Purple firelighter", "White firelighter", "Gnomish firelighter"));
		SKILL_TOOLS.put("Runecraft", Arrays.asList("Small pouch", "Medium pouch", "Large pouch", "Giant pouch",
			"Colossal pouch", "Rune pouch", "Divine rune pouch", "Binding necklace", "Pure essence", "Rune essence", "Daeyalt essence"));
		SKILL_TOOLS.put("Hunter", Arrays.asList("Bird snare", "Box trap", "Noose wand", "Insect net",
			"Magic insect net", "Teasing stick", "Rabbit snare", "Torch", "Impling jar", "Butterfly jar", "Hunter's spear", "Huntsman's kit", "Rope", "Small fishing net", "Net trap"));
		SKILL_TOOLS.put("Thieving", Arrays.asList("Lockpick", "Rogue's equipment crate", "Dodgy necklace",
			"Gloves of silence", "Stethoscope"));
		SKILL_TOOLS.put("Mining", Arrays.asList("Gem bag", "Open gem bag", "Gem pouch", "Open gem pouch",
			"Gem satchel", "Open gem satchel", "Gem tote", "Open gem tote", "Gem sack", "Open gem sack", "Coal bag",
			"Open coal bag", "Expert mining gloves",
			"Superior mining gloves", "Mining gloves"));
		SKILL_TOOLS.put("Woodcutting", Arrays.asList("Log basket", "Open log basket", "Forestry kit",
			"Forestry basket", "Open forestry basket"));
		SKILL_TOOLS.put("Fishing", Arrays.asList("Fishing bait", "Feather", "Sandworms", "Dark fishing bait",
			"Fish barrel", "Open fish barrel", "Fish sack barrel", "Tackle box"));
		SKILL_TOOLS.put("Agility", Arrays.asList("Stamina potion(4)", "Graceful cape", "Mark of grace"));
		SKILL_TOOLS.put("Slayer", Arrays.asList("Enchanted gem", "Eternal gem", "Slayer ring (8)", "Bag of salt", "Ice cooler",
			"Fungicide spray 10", "Rock hammer", "Rock thrownhammer", "Slayer's staff", "Slayer's staff (e)", "Nose peg", "Earmuffs",
			"Facemask", "Reinforced goggles", "V's shield", "Spiny helmet", "Witchwood icon", "Mirror shield", "Boots of stone", "Insulated boots",
			"Leaf-bladed spear", "Leaf-bladed sword", "Leaf-bladed battleaxe", "Unlit bug lantern", "Lit bug lantern", "Herb sack",
			"Open herb sack", "Silklined herb sack", "Open silklined herb sack", "Seed box", "Open seed box", "Looting bag",
			"Rune pouch", "Divine rune pouch"));
	}

	/** Special gear per skill the wiki's skilling equipment table leaves out. */
	private static final Map<String, List<String>> SKILL_GEAR = new HashMap<>();

	static
	{
		// Skill capes: the trimmed one is an item of its own ("Hunter cape(t)")
		for (String skill : new String[]{"Agility", "Cooking", "Crafting", "Firemaking", "Fishing", "Fletching", "Hunter",
			"Mining", "Runecraft", "Slayer", "Smithing", "Thieving"})
		{
			SKILL_GEAR.put(skill, new ArrayList<>(Arrays.asList(skill + " cape", skill + " cape(t)")));
		}
		SKILL_GEAR.put("Construction", new ArrayList<>(Arrays.asList("Construct. cape", "Construct. cape(t)")));
		SKILL_GEAR.put("Woodcutting", new ArrayList<>(Arrays.asList("Woodcutting cape", "Woodcut. cape(t)")));
		SKILL_GEAR.get("Hunter").addAll(Arrays.asList("Larupia hat", "Larupia top", "Larupia legs", "Graahk headdress",
			"Graahk top", "Graahk legs", "Kyatt hat", "Kyatt top", "Kyatt legs", "Wood camo top", "Wood camo legs",
			"Jungle camo top", "Jungle camo legs", "Desert camo top", "Desert camo legs", "Polar camo top",
			"Polar camo legs"));
		SKILL_GEAR.get("Runecraft").addAll(Arrays.asList("Amulet of the Eye", "Ring of the elements"));
		SKILL_GEAR.get("Slayer").addAll(Arrays.asList("Bracelet of slaughter", "Expeditious bracelet", "Bonecrusher",
			"Bonecrusher necklace"));
	}

	/** Slayer helmets of every colour, black masks and blackjacks: whole families, so every one you have. */
	private static boolean skillFamily(String skill, String n)
	{
		String base = WikiLists.normalize(n);
		return skill.equals("Slayer") && (base.endsWith("slayer helmet") || base.equals("black mask"))
			|| skill.equals("Thieving") && base.endsWith(" blackjack");
	}

	/** Gathered by a skill, though the wiki also lists them as quest items: never hidden as quest-only. */
	private static final Set<String> GATHERED = new HashSet<>(Arrays.asList("raw karambwanji", "karambwanji",
		"raw lava eel", "lava eel", "blisterwood logs", "daeyalt shard"));

	/** Gathered resources per skill, in level order (the wiki categories are alphabetical). */
	private static final Map<String, List<String>> RESOURCE_ORDER = new HashMap<>();

	static
	{
		RESOURCE_ORDER.put("Woodcutting", Arrays.asList("Logs", "Achey tree logs", "Oak logs", "Willow logs", "Teak logs",
			"Juniper logs", "Maple logs", "Mahogany logs", "Arctic pine logs", "Yew logs", "Blisterwood logs", "Camphor logs",
			"Magic logs", "Ironwood logs", "Redwood logs", "Rosewood logs"));
		RESOURCE_ORDER.put("Mining", Arrays.asList("Clay", "Copper ore", "Tin ore", "Iron ore", "Silver ore", "Coal",
			"Gold ore", "Mithril ore", "Adamantite ore", "Runite ore", "Amethyst", "Uncut opal", "Uncut jade",
			"Uncut red topaz", "Uncut sapphire", "Uncut emerald", "Uncut ruby", "Uncut diamond", "Limestone", "Basalt",
			"Te salt", "Efh salt", "Urt salt", "Volcanic ash", "Daeyalt shard"));
		RESOURCE_ORDER.put("Fishing", Arrays.asList("Raw karambwanji", "Karambwanji", "Raw lava eel", "Lava eel"));
		RESOURCE_ORDER.put("Firemaking", RESOURCE_ORDER.get("Woodcutting"));
	}

	/**
	 * A skill's own tab, kept quick and compact: all outfit pieces and special gear in one row, the tools, then
	 * materials and products packed in recipe (level) order, so each material sits right before what it makes
	 * (raw fish, cooked fish; ores, bar). Only items you own; each item once.
	 */
	private String currentSkill;

	static final List<String> GRACEFUL = Arrays.asList("Graceful hood", "Graceful cape", "Graceful top", "Graceful legs",
		"Graceful gloves", "Graceful boots");

	/** Items to add where a minigame's wiki page has no setup, or leaves out the obvious. */
	private static final Map<String, List<String>> MINIGAME_EXTRAS = new HashMap<>();

	static
	{
		List<String> run = new ArrayList<>(GRACEFUL);
		run.add("Stamina potion(4)");
		MINIGAME_EXTRAS.put("Vale Totems", run);
		List<String> rooftop = new ArrayList<>(run);
		rooftop.addAll(Arrays.asList("Summer pie", "Mark of grace"));
		MINIGAME_EXTRAS.put("Rooftop Agility Courses", rooftop);
		MINIGAME_EXTRAS.put("Agility Pyramid", run);
		MINIGAME_EXTRAS.put("Aerial fishing", Arrays.asList("King worm", "Knife", "Molch pearl", "Golden tench"));
		MINIGAME_EXTRAS.put("Forestry", Arrays.asList("Forestry basket", "Open forestry basket"));
		MINIGAME_EXTRAS.put("Herbiboar", Arrays.asList("Herb sack", "Open herb sack", "Magic secateurs"));
		MINIGAME_EXTRAS.put("Rogues' Den", Arrays.asList("Flash powder", "Rogue's equipment crate"));
		MINIGAME_EXTRAS.put("Hunters' Rumours", Arrays.asList("Perfected quetzal whistle", "Enhanced quetzal whistle",
			"Basic quetzal whistle", "Hunters' loot sack (basic)", "Hunters' loot sack (adept)",
			"Hunters' loot sack (expert)", "Hunters' loot sack (master)"));
	}

	/** In this skill's own tier rows (Fletching's feathers aren't taken out of Fishing's tools). */
	private static boolean ownTierItem(String skill, String itemName)
	{
		for (String key : new String[]{skill, skill + "-late"})
		{
			for (String[] row : TIER_ROWS.getOrDefault(key, Collections.emptyList()))
			{
				for (int i = 1; i < row.length; i++)
				{
					if (row[i].equalsIgnoreCase(itemName))
					{
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean anyTierItem(String itemName)
	{
		for (List<String[]> rows : TIER_ROWS.values())
		{
			for (String[] row : rows)
			{
				for (int i = 1; i < row.length; i++)
				{
					if (row[i].equalsIgnoreCase(itemName))
					{
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * Minigames tab: the picked minigame's wiki setups (recommended equipment by slot, best first), then everything
	 * else the wiki says to bring. Teleports are left out (you bring your own way there).
	 */
	private void minigame(List<BankItem> items)
	{
		String game = options.minigame;
		if (game == null)
		{
			return;
		}
		bisFor(game);
		Map<Integer, BankItem> byId = new HashMap<>();
		for (BankItem it : items)
		{
			byId.put(it.id, it);
		}
		List<String> names = new ArrayList<>(WikiLists.minigameItems(game));
		names.addAll(MINIGAME_EXTRAS.getOrDefault(game, Collections.emptyList()));
		List<Integer> bar = new ArrayList<>();
		for (String name : names)
		{
			for (String piece : expandSet(name))
			{
				int id = lookup(piece);
				BankItem item = id == -1 ? null : byId.get(id);
				if (item != null && !isTeleport(item))
				{
					addListed(bar, piece, byId);
				}
			}
		}
		if (!bar.isEmpty())
		{
			header(rows.isEmpty() ? game + " - bring" : "Also bring");
			addRows(bar);
		}
	}

	private static boolean isTeleport(BankItem item)
	{
		String n = item.name.toLowerCase(Locale.ROOT);
		return WikiLists.contains(WikiLists.MAGIC_TABLETS, item.name) || n.contains("teleport")
			|| WikiLists.contains(WikiLists.TELEPORT_ITEMS, item.name) && !n.contains("pouch");
	}

	/** An outfit/set name (wiki links outfits as a whole) becomes its pieces; anything else stays as is. */
	private static List<String> expandSet(String name)
	{
		if (name.equalsIgnoreCase("Weight-reducing clothing") || name.equalsIgnoreCase("Graceful outfit"))
		{
			return GRACEFUL;
		}
		for (WikiLists.SkillData data : WikiLists.skills().values())
		{
			for (WikiLists.NamedSet outfit : data.outfits)
			{
				if (outfit.name.equalsIgnoreCase(name))
				{
					return outfit.pieces;
				}
			}
		}
		for (List<WikiLists.NamedSet> sets : WikiLists.storage().values())
		{
			for (WikiLists.NamedSet set : sets)
			{
				if (set.name.equalsIgnoreCase(name))
				{
					return set.pieces;
				}
			}
		}
		return Collections.singletonList(name);
	}

	/** True if the item is in some other skill's tier rows but not in this skill's. */
	private static boolean foreignTierItem(String skill, String itemName)
	{
		boolean own = false;
		boolean other = false;
		for (Map.Entry<String, List<String[]>> e : TIER_ROWS.entrySet())
		{
			for (String[] row : e.getValue())
			{
				for (int i = 1; i < row.length; i++)
				{
					if (row[i].equalsIgnoreCase(itemName))
					{
						if (e.getKey().equals(skill))
						{
							own = true;
						}
						else
						{
							other = true;
						}
					}
				}
			}
		}
		return other && !own;
	}

	/** Packs you have whose contents this tab shows, and that aren't in it yet. */
	private List<BankItem> packs(List<BankItem> items)
	{
		List<BankItem> out = new ArrayList<>();
		for (BankItem it : items)
		{
			Packs.Pack pack = Packs.of(it.name);
			if (pack != null && !used.contains(it.id) && Packs.belongs(pack, category))
			{
				out.add(it);
			}
		}
		return out;
	}

	private void skillTab(String skill, List<BankItem> items)
	{
		currentSkill = skill;
		WikiLists.SkillData data = WikiLists.skills().get(skill);
		List<WikiLists.Recipe> recipes = WikiLists.recipes().getOrDefault(skill, Collections.emptyList());
		Map<Integer, BankItem> byId = new HashMap<>();
		items.forEach(it -> byId.put(it.id, it));

		// Outfits and special gear: one row
		List<Integer> gear = new ArrayList<>();
		if (data != null)
		{
			for (WikiLists.NamedSet outfit : data.outfits)
			{
				for (String piece : outfit.pieces)
				{
					addOwned(gear, piece, byId);
				}
			}
			for (String name : data.items)
			{
				addOwned(gear, name, byId);
			}
		}
		for (BankItem it : items)
		{
			if (skillFamily(skill, it.name) && !used.contains(it.id) && !gear.contains(it.id))
			{
				gear.add(it.id);
			}
		}
		for (String name : SKILL_GEAR.getOrDefault(skill, Collections.emptyList()))
		{
			addListed(gear, name, byId);
		}
		// Graceful: the skilling outfit for running about, in every skill's gear
		for (String piece : GRACEFUL)
		{
			addListed(gear, piece, byId);
		}
		if (!gear.isEmpty())
		{
			header("Outfit & gear");
			addRows(gear);
		}

		// Tools: the skill's standard tools, everything its recipes list as a tool, plus the gathering tool lists
		List<Integer> tools = new ArrayList<>();
		for (String t : SKILL_TOOLS.getOrDefault(skill, Collections.emptyList()))
		{
			addListed(tools, t, byId);
		}
		for (WikiLists.Recipe r : recipes)
		{
			for (String t : r.tools)
			{
				addOwned(tools, t, byId);
			}
		}
		for (String list : SKILL_LISTS.getOrDefault(skill, Collections.emptyList()))
		{
			if (list.equals("pickaxes") || list.equals("axes") || list.equals("fishing_equipment"))
			{
				for (BankItem it : items)
				{
					if (WikiLists.contains(list, it.name))
					{
						addOwned(tools, it, tools);
					}
				}
			}
		}
		// Bars, nails, planks and other tiered materials are supplies, not tools: they go in their tier rows
		tools.removeIf(id -> byId.get(id) != null && (ownTierItem(skill, byId.get(id).name)
			|| WikiLists.contains("metal_bars", byId.get(id).name) || byId.get(id).name.toLowerCase(Locale.ROOT).endsWith(" nails")));
		if (!tools.isEmpty())
		{
			header("Tools");
			addRows(tools);
		}
		List<Integer> minigame = new ArrayList<>();
		for (String t : SKILL_EXTRAS.getOrDefault(skill, Collections.emptyList()))
		{
			addListed(minigame, t, byId);
		}
		if (!minigame.isEmpty())
		{
			header("Minigame & rewards");
			addRows(minigame);
		}

		// Tier rows: fixed columns, lowest tier on the left, a gap where you have none (only rows with something owned)
		tierRows(skill, byId);

		// Materials and products, packed in recipe order; each item pulls in its own ingredients first (ore before bar)
		Map<String, WikiLists.Recipe> producer = new HashMap<>();
		for (WikiLists.Recipe r : recipes)
		{
			producer.putIfAbsent(r.output.toLowerCase(Locale.ROOT), r);
		}
		List<Integer> flow = new ArrayList<>();
		// First the recipes whose product you own (so raw lobster sits with lobster, not with some side recipe),
		// then whatever materials are left
		for (int pass = 0; pass < 2; pass++)
		{
			for (WikiLists.Recipe r : recipes)
			{
				if (r.output.startsWith("Burnt ") || (pass == 0) != (lookup(r.output) != -1))
				{
					continue;
				}
				for (String m : r.materials)
				{
					addChain(flow, m, byId, producer, 0);
				}
				addChain(flow, r.output, byId, producer, 0);
			}
		}
		for (String name : RESOURCE_ORDER.getOrDefault(skill, Collections.emptyList()))
		{
			addOwned(flow, name, byId);
		}
		for (String list : SKILL_LISTS.getOrDefault(skill, Collections.emptyList()))
		{
			for (BankItem it : items)
			{
				// not items of this skill's own tier rows (Fletching's gem bolt tips have their row at the end)
				if (WikiLists.contains(list, it.name) && !ownTierItem(skill, it.name))
				{
					addOwned(flow, it, flow);
				}
			}
		}
		for (String extra : FLOW_EXTRAS.getOrDefault(skill, Collections.emptyList()))
		{
			int id = exactLookup(extra);
			if (id != -1 && byId.containsKey(id) && !flow.contains(id) && !used.contains(id))
			{
				flow.add(id);
			}
		}
		// Packs right before what's in them, or at the end
		for (BankItem it : packs(items))
		{
			int at = flow.indexOf(exactLookup(Packs.of(it.name).content));
			flow.remove((Integer) it.id);
			flow.add(at < 0 ? flow.size() : Math.min(at, flow.size()), it.id);
		}
		List<Integer> oneOff = new ArrayList<>();
		if (skill.equals("Construction"))
		{
			// Runes, potions, jewellery...: in a house build or two, but nobody keeps them as building materials
			for (int id : flow)
			{
				if (borrowedForBuilding(byId.get(id)))
				{
					oneOff.add(id);
				}
			}
			flow.removeAll(oneOff);
		}
		if (!flow.isEmpty())
		{
			header("Materials & products");
			addRows(flow);
		}
		if (!oneOff.isEmpty())
		{
			header("Used in special builds");
			addRows(oneOff);
		}
		tierRows(skill + "-late", byId); // rows that go at the very end (Fletching: gem bolt tips)
	}

	private static boolean borrowedForBuilding(BankItem item)
	{
		String n = item.lower();
		return n.endsWith(" rune") || n.matches(".*\\(\\d+\\)") || n.endsWith(" potion") || n.contains("teleport")
			|| n.endsWith(" bones") || n.equals("bones") || n.endsWith(" necklace") || n.endsWith(" ring")
			|| n.endsWith(" bracelet") || n.contains("amulet") || n.endsWith(" ashes") || WikiLists.contains("gems", item.name)
			|| WikiLists.contains("bones", item.name) || WikiLists.contains("herbs", item.name);
	}

	/** Has a tier row in another skill's tab, but is just as much this skill's own material or product. */
	private static final Map<String, Set<String>> SHARED_MATERIALS = new HashMap<>();

	static
	{
		SHARED_MATERIALS.put("Crafting", new HashSet<>(Arrays.asList("molten glass", "soft clay", "steel bar",
			"bolt of linen", "bolt of canvas", "bolt of cotton")));
		SHARED_MATERIALS.put("Fletching", new HashSet<>(Arrays.asList("opal", "jade", "red topaz", "sapphire", "emerald",
			"ruby", "diamond", "dragonstone", "bronze nails", "iron nails", "steel nails", "black nails", "mithril nails",
			"adamantite nails", "rune nails")));
		Set<String> meat = new HashSet<>();
		for (String[] row : TIER_ROWS.get("Hunter"))
		{
			if (row[0].equals("Hunter meat"))
			{
				Arrays.stream(row).skip(1).forEach(n -> meat.add(n.toLowerCase(Locale.ROOT)));
			}
		}
		SHARED_MATERIALS.put("Cooking", meat);
	}

	static boolean sharedMaterial(String skill, String lower)
	{
		return SHARED_MATERIALS.getOrDefault(skill, Collections.emptySet()).contains(lower)
			|| skill.equals("Smithing") && lower.endsWith(" keel parts")
			|| skill.equals("Construction") && lower.endsWith(" hull parts");
	}

	private void addChain(List<Integer> flow, String name, Map<Integer, BankItem> byId, Map<String, WikiLists.Recipe> producer, int depth)
	{
		WikiLists.Recipe r = producer.get(name.toLowerCase(Locale.ROOT));
		if (r != null && depth < 3)
		{
			for (String m : r.materials)
			{
				if (!m.equalsIgnoreCase(name))
				{
					addChain(flow, m, byId, producer, depth + 1);
				}
			}
		}
		int id = lookup(name);
		BankItem item = id == -1 ? null : byId.get(id);
		// Wearable gear (smithed armour, crafted jewellery, bows...) belongs in the gear tabs; ammo stays
		if (item != null && item.stats != null && item.stats.getSlot() != 13)
		{
			return;
		}
		// Raw materials with a tier row in another skill (logs, planks, ores, bars) stay in that skill's tab
		if (item != null && foreignTierItem(currentSkill, item.name) && !sharedMaterial(currentSkill, item.lower()))
		{
			return;
		}
		addOwned(flow, item, flow);
	}

	/** Adds the bank item with this (wiki) name to {@code list} if you own it and it isn't shown yet. */
	/** Hand-picked tool/minigame items: shown even if they are untradeable quest rewards (Crystal saw). */
	private void addListed(List<Integer> list, String name, Map<Integer, BankItem> byId)
	{
		int id = lookup(name);
		BankItem item = id == -1 ? null : byId.get(id);
		if (item != null && !used.contains(item.id) && !list.contains(item.id))
		{
			list.add(item.id);
		}
	}

	private void addOwned(List<Integer> list, String name, Map<Integer, BankItem> byId)
	{
		int id = lookup(name);
		if (id != -1)
		{
			addOwned(list, byId.get(id), list);
		}
	}

	private void addOwned(List<Integer> list, BankItem item, List<Integer> target)
	{
		if (item == null || used.contains(item.id) || target.contains(item.id))
		{
			return;
		}
		// Quest-only things (untradeable quest items, per the game itself) don't belong in skill tabs
		if (options.hideQuestRecipes && !item.tradeable && WikiLists.contains("quest_items", item.name)
			&& !GATHERED.contains(item.lower()))
		{
			return;
		}
		target.add(item.id);
	}

	// ------------------------------------------------------------------------------------------- POH storage

	/**
	 * Everything the house can hold or hand out: a bar per costume-room box (treasure chest tiers together) and the
	 * workshop tool stores. In a box, outfits come first, a row each and always in the order you wear them; then sets of
	 * three and of two, side by side in fixed columns; then everything you have a single piece of.
	 */
	private void poh(List<BankItem> items)
	{
		Map<Integer, BankItem> byId = new HashMap<>();
		items.forEach(it -> byId.put(it.id, it));
		for (Map.Entry<String, List<WikiLists.NamedSet>> e : WikiLists.storage().entrySet())
		{
			boolean tools = e.getKey().equals("Tool store");
			List<List<Integer>> sets = new ArrayList<>();
			Set<Integer> found = new HashSet<>();
			for (WikiLists.NamedSet set : e.getValue())
			{
				List<Integer> pieces = new ArrayList<>();
				for (String piece : set.pieces)
				{
					// exact: "Orange (hat)" isn't the fruit, "... (t)" isn't untrimmed. Colours of one costume share a name:
					// each listed piece takes the next one you have
					for (int id : sameName.getOrDefault(piece.toLowerCase(Locale.ROOT), Collections.emptyList()))
					{
						if (!used.contains(id) && found.add(id))
						{
							pieces.add(id);
							break;
						}
					}
				}
				if (!pieces.isEmpty())
				{
					sets.add(pieces);
				}
			}
			if (sets.isEmpty())
			{
				continue;
			}
			header(tools ? "Tool store (free tools in the POH workshop)" : e.getKey());
			List<Integer> singles = new ArrayList<>();
			if (tools)
			{
				sets.forEach(singles::addAll); // no outfits: just the tools
				addRows(singles);
				continue;
			}
			List<List<Integer>> pairs = new ArrayList<>();
			List<List<Integer>> threes = new ArrayList<>();
			for (List<Integer> pieces : sets)
			{
				if (pieces.size() == 1)
				{
					singles.addAll(pieces);
				}
				else if (pieces.size() <= 3)
				{
					(pieces.size() == 2 ? pairs : threes).add(inWornOrder(pieces, byId));
				}
				else
				{
					addRows(inWornOrder(pieces, byId));
				}
			}
			addRows(sideBySide(threes, 4));
			addRows(sideBySide(pairs, 3));
			addRows(singles);
		}
	}

	/** Head, body, legs, hands, feet, then cape, shield and the rest; as listed if some aren't known to be worn. */
	private static List<Integer> inWornOrder(List<Integer> pieces, Map<Integer, BankItem> byId)
	{
		List<Integer> order = Arrays.asList(0, 4, 7, 9, 10, 1, 5, 2, 12, 3, 13); // equipment slots
		List<Integer> out = new ArrayList<>(pieces);
		if (pieces.stream().allMatch(id -> byId.containsKey(id) && byId.get(id).stats != null))
		{
			out.sort(java.util.Comparator.comparingInt(id -> order.indexOf(byId.get(id).stats.getSlot())));
		}
		return out;
	}

	/** Small sets next to each other, each starting at a multiple of this many columns. */
	private static List<Integer> sideBySide(List<List<Integer>> sets, int columns)
	{
		List<Integer> out = new ArrayList<>();
		for (List<Integer> set : sets)
		{
			int col = out.size() % COLUMNS;
			int start = (col + columns - 1) / columns * columns;
			if (start + set.size() > COLUMNS)
			{
				start = COLUMNS; // the next row
			}
			for (; col < start; col++)
			{
				out.add(-1);
			}
			out.addAll(set);
		}
		return out;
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
			else if (WikiLists.containsExact("clue_rewards", it.name)) // exact: "(t)" pieces aren't untrimmed ones
			{
				rewards.add(it);
			}
		}
		simpleBar("Clue scrolls & caskets", scrolls);
		// Rewards only clues give (the collection log's Treasure Trails tabs), a bar per tier, then the rest
		Map<Integer, BankItem> byId = new HashMap<>();
		items.forEach(it -> byId.put(it.id, it));
		for (Map.Entry<String, List<String>> tab : WikiLists.clueLog().entrySet())
		{
			List<Integer> owned = new ArrayList<>();
			for (String name : tab.getValue())
			{
				int id = exactLookup(name);
				if (id != -1 && byId.containsKey(id) && !used.contains(id) && !owned.contains(id))
				{
					owned.add(id);
				}
			}
			if (!owned.isEmpty())
			{
				header("Clue exclusive - " + tab.getKey().replace(" Treasure Trails", "").replace("Treasure Trail ", ""));
				addRows(owned);
			}
		}
		rewards.removeIf(it -> used.contains(it.id));
		simpleBar("Other clue rewards", rewards);
		stashUnits(items); // emote clue items, after the rewards
	}

	/** "2 planks, 10 nails - lvl 27" on a STASH tier's bar, red when your Construction level is too low. */
	private void stashBuildNote(String tier)
	{
		String[] build = WikiLists.stashBuild().get(tier);
		if (build == null || headers.isEmpty() || suppress)
		{
			return;
		}
		List<String> mats = new ArrayList<>();
		for (String m : build[1].split(";"))
		{
			String[] qn = m.split(" ", 2);
			if (qn.length < 2)
			{
				continue;
			}
			String name = qn[1].replaceAll("\\s*\\([^)]*\\)", "").toLowerCase(Locale.ROOT);
			if (!qn[0].equals("1") && !name.endsWith("s"))
			{
				name += "s";
			}
			mats.add(qn[0] + " " + name);
		}
		int level = Integer.parseInt(build[0]);
		Header h = headers.get(headers.size() - 1);
		h.note = String.join(", ", mats) + " - lvl " + level;
		h.warn = levelWarning("Construction", level) != null;
	}

	/**
	 * Emote clue items: the wiki's S.T.A.S.H. units, a bar per clue tier and a row per unit (labelled with where it
	 * is), for units you have any of the items for; missing items are crosses.
	 */
	static final String FAV_EMPTY = "Nothing here yet - how to fill Favourites";
	/** Tips on the empty Favourites tab: the things people won't see on their own. */
	static final String[] FAV_TIPS = {
		"Unlock rows (the button under the tabs) to edit",
		"Right-click Favourites: add your inventory as a section",
		"Drag an item or a recipe onto any tab button to add it there",
		"Stars on rows, items and bar titles add them here",
		"Drag items to any slot; click a section title to rename it",
		"Right-click Favourites: copy or paste a layout to share",
	};
	static final String FAV_ADD = "+ Section (click to add)";

	/**
	 * The Favourites tab, laid out by you: a bar per section (your name), items at the slots you put them (gaps
	 * allowed) and starred rows shown live as their own tab builds them. Items shown twice become copies.
	 */
	private void favourites(List<BankItem> items)
	{
		List<FavSection> layout = options.favLayout;
		if (layout.isEmpty())
		{
			header(FAV_EMPTY);
			for (String tip : FAV_TIPS)
			{
				rows.add(emptyRow());
				labels.add(new RowLabel(rows.size() - 1, 0, "- " + tip));
			}
		}
		Map<Category, Result> sources = new HashMap<>();
		Set<Integer> placed = new HashSet<>();
		for (int s = 0; s < layout.size(); s++)
		{
			FavSection sec = layout.get(s);
			if (s > 0 && options.favGaps)
			{
				rows.add(emptyRow()); // a gap between sections
			}
			rows.add(emptyRow());
			headers.add(new Header(rows.size() - 1, sec.name));
			favHeader.put(rows.size() - 1, s);
			if (sec.bar != null)
			{
				copyStarredBar(sec.bar, items, sources, placed);
				continue;
			}
			int base = rows.size();
			int height = sec.height() + (options.editRows ? 1 : 0); // unlocked: a spare row to drop into
			for (int r = 0; r < height; r++)
			{
				rows.add(emptyRow());
				favCell.put(base + r, new int[]{s, r});
			}
			if (options.editRows)
			{
				favSpareRows.add(base + height - 1);
			}
			for (Map.Entry<Integer, String> row : sec.rows.entrySet())
			{
				int start = (base + row.getKey() / COLUMNS) * COLUMNS + row.getKey() % COLUMNS;
				int width = copyStarredRow(row.getValue(), start, items, sources, placed);
				for (int c = 0; c < width; c++)
				{
					favRowAt.put(start + c, row.getValue());
				}
			}
			for (Map.Entry<Integer, String> item : sec.items.entrySet())
			{
				int pos = (base + item.getKey() / COLUMNS) * COLUMNS + item.getKey() % COLUMNS;
				String key = FAV_ITEM + item.getValue();
				favItemAt.put(pos, key);
				itemStarKeys.put(pos, key);
				Integer id = exactName.get(item.getValue().toLowerCase(Locale.ROOT));
				if (id == null)
				{
					ghosts.add(new Ghost(pos, item.getValue()));
				}
				else if (placed.add(id))
				{
					rows.get(pos / COLUMNS)[pos % COLUMNS] = id;
				}
				else
				{
					duplicates.put(pos, id);
				}
			}
		}
		if (options.editRows)
		{
			rows.add(emptyRow());
			headers.add(new Header(rows.size() - 1, FAV_ADD));
			favAddRow = rows.size() - 1;
		}
	}

	/** The source tab, built as it would show without your hiding and ordering there (cached per build). */
	private Result source(Category tab, List<BankItem> items, Map<Category, Result> sources)
	{
		return sources.computeIfAbsent(tab, t ->
		{
			Set<String> hiddenRecipes = options.hiddenRecipes;
			Set<String> hiddenBars = options.hiddenBars;
			List<String> rowOrder = options.rowOrder;
			List<String> barOrder = options.barOrder;
			boolean hideAbove = options.hideAboveLevel;
			Map<String, List<String>> itemOrder = options.itemOrder;
			List<String> addedItems = options.addedItems;
			List<String> addedRows = options.addedRows;
			options.hiddenRecipes = new HashSet<>();
			options.hiddenBars = new HashSet<>();
			options.rowOrder = new ArrayList<>();
			options.barOrder = new ArrayList<>();
			options.hideAboveLevel = false;
			options.itemOrder = new HashMap<>(); // the open tab's own arranging isn't the source tab's
			options.addedItems = new ArrayList<>();
			options.addedRows = new ArrayList<>(); // (and would copy itself forever)
			Result built = build(t, items, options);
			options.hiddenRecipes = hiddenRecipes;
			options.hiddenBars = hiddenBars;
			options.rowOrder = rowOrder;
			options.barOrder = barOrder;
			options.hideAboveLevel = hideAbove;
			options.itemOrder = itemOrder;
			options.addedItems = addedItems;
			options.addedRows = addedRows;
			return built;
		});
	}

	/** A starred whole bar "B|TAB|title": its rows copied live from its tab, as they show there. */
	private void copyStarredBar(String key, List<BankItem> items, Map<Category, Result> sources, Set<Integer> placed)
	{
		String[] p = key.substring(FAV_BAR.length()).split("\\|", 2);
		Category tab;
		try
		{
			tab = Category.valueOf(p[0]);
		}
		catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e)
		{
			return;
		}
		Result src = source(tab, items, sources);
		int headerRow = -1;
		int next = src.layout.length / COLUMNS;
		List<Header> sorted = new ArrayList<>(src.headers);
		sorted.sort(Comparator.comparingInt(h -> h.row));
		for (int i = 0; i < sorted.size(); i++)
		{
			if (barStarKey(tab, sorted.get(i).title).equals(key))
			{
				headerRow = sorted.get(i).row;
				next = i + 1 < sorted.size() ? sorted.get(i + 1).row : src.layout.length / COLUMNS;
				break;
			}
		}
		if (headerRow == -1)
		{
			rows.add(emptyRow());
			RowLabel gone = new RowLabel(rows.size() - 1, 0, "Nothing in your bank for this bar right now");
			labels.add(gone);
			return;
		}
		Map<Integer, Ghost> srcGhosts = new HashMap<>();
		src.ghosts.forEach(g -> srcGhosts.put(g.position, g));
		for (int r = headerRow + 1; r < next; r++)
		{
			int at = rows.size();
			rows.add(emptyRow());
			for (int col = 0; col < COLUMNS; col++)
			{
				int from = r * COLUMNS + col;
				int to = at * COLUMNS + col;
				int id = src.layout[from];
				Integer dup = src.duplicates.get(from);
				int show = id != -1 ? id : dup != null ? dup : -1;
				if (show != -1)
				{
					if (placed.add(show))
					{
						rows.get(at)[col] = show;
					}
					else
					{
						duplicates.put(to, show);
					}
				}
				Ghost g = srcGhosts.get(from);
				if (g != null)
				{
					ghosts.add(g.at(to));
				}
				if (src.notApplicable.contains(from))
				{
					notApplicable.add(to);
				}
				if (src.cellNotes.containsKey(from))
				{
					pendingCellNotes.put(to, src.cellNotes.get(from));
				}
				if (src.cellTips.containsKey(from))
				{
					pendingCellTips.put(to, src.cellTips.get(from));
				}
			}
			for (RowLabel l : src.labels)
			{
				if (l.row == r)
				{
					RowLabel n = new RowLabel(at, l.column, l.text);
					n.note = l.note;
					n.warn = l.warn;
					n.cost = l.cost;
					n.costShort = l.costShort;
					labels.add(n);
				}
			}
		}
	}

	/**
	 * A bar of a tab as Favourites blocks: each named row as a starred row (its own width; potions 4), each other
	 * item as a slot, packed left to right in its order. Lets a starred bar take your own items beside it.
	 */
	static FavSection expandBar(Result src, Category tab, String barKey)
	{
		FavSection sec = new FavSection(barKey.substring(barKey.indexOf('|', 2) + 1));
		sec.origin = barKey;
		List<Header> sorted = new ArrayList<>(src.headers);
		sorted.sort(Comparator.comparingInt(h -> h.row));
		int start = -1;
		int end = src.layout.length / COLUMNS;
		for (int i = 0; i < sorted.size(); i++)
		{
			if (barStarKey(tab, sorted.get(i).title).equals(barKey))
			{
				start = sorted.get(i).row + 1;
				end = i + 1 < sorted.size() ? sorted.get(i + 1).row : end;
				break;
			}
		}
		int slot = 0;
		for (int r = Math.max(start, 0); start >= 0 && r < end; r++)
		{
			String rowName = src.sortKeys.get(r);
			if (rowName != null)
			{
				int width = Math.max(starredRowWidth(src, r), tab == Category.POTIONS ? 4 : 1);
				if (slot % COLUMNS + width > COLUMNS)
				{
					slot = (slot / COLUMNS + 1) * COLUMNS; // doesn't fit: next line
				}
				sec.rows.put(slot, FAV_ROW + tab.name() + "|" + rowName);
				slot += width;
				continue;
			}
			for (int c = 0; c < COLUMNS; c++)
			{
				int pos = r * COLUMNS + c;
				int id = src.layout[pos] != -1 ? src.layout[pos] : src.duplicates.getOrDefault(pos, -1);
				String name = id != -1 ? src.names.get(id) : null;
				if (name != null && !sec.items.containsValue(name))
				{
					sec.items.put(slot++, name);
				}
			}
		}
		return sec;
	}

	/** A row "R|TAB|row name" copied whole from its tab into row {@code at}, with its name and notes. */
	private void copyRowWithName(String key, int at, List<BankItem> items, Map<Category, Result> sources, Set<Integer> placed)
	{
		String[] p = key.substring(FAV_ROW.length()).split("\\|", 2);
		Category tab;
		try
		{
			tab = Category.valueOf(p[0]);
		}
		catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e)
		{
			return;
		}
		Result src = source(tab, items, sources);
		int r = -1;
		for (Map.Entry<Integer, String> e : src.sortKeys.entrySet())
		{
			if (e.getValue().equals(p[1]) && (r == -1 || e.getKey() < r))
			{
				r = e.getKey();
			}
		}
		if (r == -1)
		{
			RowLabel gone = new RowLabel(at, 0, p[1]);
			gone.note = "not in your bank now";
			labels.add(gone);
			return;
		}
		Map<Integer, Ghost> srcGhosts = new HashMap<>();
		src.ghosts.forEach(g -> srcGhosts.put(g.position, g));
		for (int col = 0; col < COLUMNS; col++)
		{
			int from = r * COLUMNS + col;
			int to = at * COLUMNS + col;
			int id = src.layout[from];
			Integer dup = src.duplicates.get(from);
			int show = id != -1 ? id : dup != null ? dup : -1;
			if (show != -1)
			{
				if (placed.add(show) && !used.contains(show))
				{
					rows.get(at)[col] = show;
				}
				else
				{
					duplicates.put(to, show);
				}
			}
			Ghost g = srcGhosts.get(from);
			if (g != null)
			{
				ghosts.add(g.at(to));
			}
			if (src.notApplicable.contains(from))
			{
				notApplicable.add(to);
			}
		}
		for (RowLabel l : src.labels)
		{
			if (l.row == r)
			{
				RowLabel n = new RowLabel(at, l.column, l.text);
				n.note = l.note;
				n.warn = l.warn;
				n.cost = l.cost;
				n.costShort = l.costShort;
				labels.add(n);
			}
		}
	}

	/** Slots a starred row needs: up to its last used column in its own tab (at least 1). */
	static int starredRowWidth(Result src, int r)
	{
		int width = 1;
		Set<Integer> ghostAt = new HashSet<>();
		src.ghosts.forEach(g -> ghostAt.add(g.position));
		for (int col = 0; col < COLUMNS; col++)
		{
			int pos = r * COLUMNS + col;
			if (src.layout[pos] != -1 || src.duplicates.containsKey(pos) || ghostAt.contains(pos)
				|| src.notApplicable.contains(pos) || src.cellNotes.containsKey(pos))
			{
				width = col + 1;
			}
		}
		return width;
	}

	/**
	 * A starred row "R|TAB|row name" copied from its own tab (built without your hiding there) to slots from
	 * {@code start}, without its name (shown on hover instead), so rows can sit side by side. Returns its width.
	 */
	private int copyStarredRow(String key, int start, List<BankItem> items, Map<Category, Result> sources, Set<Integer> placed)
	{
		int at = start / COLUMNS;
		int offset = start % COLUMNS;
		String[] p = key.substring(FAV_ROW.length()).split("\\|", 2);
		Category tab;
		try
		{
			tab = Category.valueOf(p[0]);
		}
		catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e)
		{
			return 1; // a tab that no longer exists
		}
		String name = p[1];
		Result src = source(tab, items, sources);
		int r = -1;
		for (Map.Entry<Integer, String> e : src.sortKeys.entrySet())
		{
			if (e.getValue().equals(name) && (r == -1 || e.getKey() < r))
			{
				r = e.getKey();
			}
		}
		if (r == -1)
		{
			ghosts.add(new Ghost(start, name)); // nothing for it now: a faded spot, its name on hover
			favRowTips.put(key, name + " (" + tab.label + "): not in your bank now");
			return 1;
		}
		Map<Integer, Ghost> srcGhosts = new HashMap<>();
		src.ghosts.forEach(g -> srcGhosts.put(g.position, g));
		// Potions always keep all 4 dose slots (missing doses faded), so a row never turns out narrower than it is
		boolean potion = false;
		for (int col = 0; col < COLUMNS && tab == Category.POTIONS; col++)
		{
			int id = src.layout[r * COLUMNS + col];
			String n = id != -1 ? nameOf.get(id) : null;
			potion |= n != null && n.toLowerCase(Locale.ROOT).startsWith((name + "(").toLowerCase(Locale.ROOT));
		}
		int width = Math.min(Math.max(starredRowWidth(src, r), potion ? 4 : 1), COLUMNS - offset);
		for (int col = 0; col < width; col++)
		{
			int from = r * COLUMNS + col;
			int to = start + col;
			int id = src.layout[from];
			Integer dup = src.duplicates.get(from);
			int show = id != -1 ? id : dup != null ? dup : -1;
			if (show != -1)
			{
				if (placed.add(show))
				{
					rows.get(at)[offset + col] = show;
				}
				else
				{
					duplicates.put(to, show);
				}
			}
			Ghost g = srcGhosts.get(from);
			if (g != null)
			{
				ghosts.add(g.at(to));
			}
			else if (potion && show == -1 && col < 4)
			{
				ghosts.add(new Ghost(to, name + "(" + (4 - col) + ")")); // the dose you don't have, faded
			}
			if (src.notApplicable.contains(from))
			{
				notApplicable.add(to);
			}
			if (src.cellNotes.containsKey(from))
			{
				pendingCellNotes.put(to, src.cellNotes.get(from));
			}
			if (src.cellTips.containsKey(from))
			{
				pendingCellTips.put(to, src.cellTips.get(from));
			}
		}
		StringBuilder tip = new StringBuilder(name + " (" + tab.label + ")");
		for (RowLabel l : src.labels)
		{
			if (l.row == r)
			{
				if (l.note != null)
				{
					tip.append("</br>").append(l.note);
				}
				if (l.warn != null)
				{
					tip.append("</br>").append(l.warn);
				}
				if (l.cost != null)
				{
					tip.append("</br>").append(l.cost);
				}
			}
		}
		favRowTips.put(key, tip.toString());
		return width;
	}

	static final String STASH_CHART_NOTICE = "Open the STASH chart once to see filled units";

	private void stashUnits(List<BankItem> items)
	{
		Map<Integer, BankItem> byId = new HashMap<>();
		items.forEach(it -> byId.put(it.id, it));
		int shown = 0;
		int units = 0;
		boolean noticed = false;
		for (Map.Entry<String, List<String[]>> tier : WikiLists.stash().entrySet())
		{
			boolean headed = false;
			for (String[] unit : tier.getValue())
			{
				String location = unit[0];
				List<String> pieces = Arrays.asList(unit).subList(1, Math.min(unit.length, COLUMNS - 2));
				List<Integer> row = new ArrayList<>();
				boolean any = false;
				for (String piece : pieces)
				{
					int id = lookup(piece);
					boolean have = id != -1 && byId.containsKey(id);
					row.add(have ? id : -1);
					any |= have;
				}
				boolean filled = options.stashFilled.contains(location);
				boolean built = filled || options.stashBuilt.contains(location);
				units++;
				if (!any && !built)
				{
					continue;
				}
				shown++; // counted even if you hid its row: there is something, just hidden
				if (recipeHidden(location))
				{
					continue;
				}
				String tierKey = Bars.keyFor(category, "STASH - " + tier.getKey());
				boolean tierHidden = tierKey != null && options.hiddenBars.contains(tierKey)
					|| options.hiddenRecipes.contains(barHideName("STASH - " + tier.getKey()).toLowerCase(Locale.ROOT));
				if (!headed && !noticed && options.stashNotice && !tierHidden)
				{
					// Once, above the STASH bars, until the chart has been opened on this account (its "-" hides it)
					noticed = true;
					if (!recipeHidden(barHideName(STASH_CHART_NOTICE)))
					{
						rows.add(emptyRow());
						headers.add(new Header(rows.size() - 1, STASH_CHART_NOTICE));
					}
				}
				if (!headed)
				{
					header("STASH - " + tier.getKey());
					stashBuildNote(tier.getKey());
					headed = true;
				}
				addRows(row);
				int rowIndex = rows.size() - 1;
				RowLabel label = new RowLabel(rowIndex, COLUMNS - 3, location);
				// the game's own STASH check; whether a unit is filled is only known once the STASH chart was opened
				label.note = filled ? "filled" : !built ? null : options.stashChartSeen ? "built, empty" : "built";
				addLabel(label);
				if (!suppress)
				{
					hideKeys.put(rowIndex, location);
					if (options.herbloreGhosts && !filled) // filled: the items are in the STASH, not missing
					{
						for (int c = 0; c < row.size(); c++)
						{
							if (row.get(c) == -1)
							{
								addGhost(new Ghost(rowIndex * COLUMNS + c, GenericNames.example(pieces.get(c))));
							}
						}
					}
				}
			}
		}
		// Nothing to show: say why, so an empty STASH list isn't mistaken for the feature not working
		String key = Bars.keyFor(category, "STASH - Beginner");
		if (shown == 0 && units > 0 && (key == null || !options.hiddenBars.contains(key)))
		{
			suppress = false;
			rows.add(emptyRow());
			headers.add(new Header(rows.size() - 1, "STASH units: none built, and none of their items in your bank"));
		}
	}

	/**
	 * Teleport scrolls: one-use scrolls named "... teleport" (Nardah teleport, Digsite teleport...; their option is
	 * "Teleport", not "Read") or "... scroll", and the master scroll book. Not worn items, not tablets.
	 */
	static boolean isTeleportScroll(BankItem item)
	{
		String n = item.lower();
		return item.stats == null && (n.endsWith(" teleport") || n.endsWith("teleport scroll") || n.contains("scroll book")
			|| item.actions.contains("Read") && n.contains("scroll"));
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

	/**
	 * Items worth more alched than sold, best profit per cast first: one item per row with what each cast makes
	 * (high alch value - GE price - rune cost) and what your stack makes in total.
	 */
	private void alch(List<BankItem> items)
	{
		long runes = options.natureRunePrice;
		boolean iron = options.ironman;
		List<BankItem> list = new ArrayList<>();
		for (BankItem it : items)
		{
			if (it.tradeable && it.quantity > 0 && alchProfit(it, runes, iron) > 0 && !recipeHidden(it.name))
			{
				list.add(it);
			}
		}
		if (list.isEmpty())
		{
			return;
		}
		list.sort(Comparator.<BankItem>comparingLong(it -> -alchProfit(it, runes, iron)).thenComparing(it -> it.name));
		long total = 0;
		for (BankItem it : list)
		{
			total += alchProfit(it, runes, iron) * it.quantity;
		}
		header(String.format("Alch profit: %d items, about %s (runes %,d/cast%s)", list.size(), shortGp(total), runes,
			iron ? ", ironman" : ""));
		// Two slots per item, 4 per row: the item, then its profit per cast and for your stack in the slot beside it
		List<Integer> cells = new ArrayList<>();
		for (BankItem it : list)
		{
			cells.add(it.id);
			cells.add(-1);
		}
		int start = rows.size() * COLUMNS;
		addRows(cells);
		for (int i = 0; i < list.size() && !suppress; i++) // a hidden bar gets no price text either
		{
			BankItem it = list.get(i);
			long each = alchProfit(it, runes, iron);
			int itemPos = start + i * 2;
			pendingCellNotes.put(itemPos + 1, shortGp(each) + " ea\n" + shortGp(each * it.quantity)); // each (yellow), total (green); the bank shows the qty
			pendingCellTips.put(itemPos, String.format("+%,d gp each, x%,d = %,d gp", each, it.quantity, each * it.quantity));
			cellHideKeys.put(itemPos, it.name);
		}
	}

	/** What one cast makes: over selling on the GE, or (ironman, no GE) over keeping the item. */
	private static long alchProfit(BankItem it, long runes, boolean ironman)
	{
		return it.haPrice - (ironman ? 0 : it.gePrice) - runes;
	}

	private final Map<Integer, String> pendingCellNotes = new HashMap<>();
	private final Map<Integer, String> cellHideKeys = new HashMap<>();
	private final Map<Integer, String> pendingCellTips = new HashMap<>();

	/** 1358 -> "1.3k", 25000 -> "25k", 640 -> "640". */
	private static String shortGp(long gp)
	{
		if (gp >= 10_000)
		{
			return (gp / 1000) + "k";
		}
		if (gp >= 1000)
		{
			return (gp / 1000) + "." + (gp % 1000) / 100 + "k";
		}
		return Long.toString(gp);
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

	private static final Set<String> COMMON_INGREDIENTS = new HashSet<>(Arrays.asList("Vial of water", "Vial",
		"Coconut milk", "Swamp tar", "Cup of hot water", "Pestle and mortar"));

	/** "Prayer potion(3)" -> "Prayer potion". */
	private static String potionName(String output)
	{
		return output.replaceAll("\\s*\\(\\d\\)$", "");
	}

	private static Set<String> threeDose;

	/** A 1, 2 or 4 dose recipe of a potion that also has a 3-dose recipe (only the 3-dose one is shown). */
	private static synchronized boolean isDoseVariant(String output)
	{
		if (threeDose == null)
		{
			threeDose = new HashSet<>();
			for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Herblore", Collections.emptyList()))
			{
				if (r.output.matches(".*\\(3\\)$"))
				{
					threeDose.add(r.output.replaceAll("\\s*\\(3\\)$", ""));
				}
			}
		}
		return output.matches(".*\\((1|2|4)\\)$") && threeDose.contains(output.replaceAll("\\s*\\(\\d\\)$", ""));
	}

	/** Any charge variant owned ("Slayer ring" -> "Slayer ring (3)"...). */
	private static boolean ownsAnyCharge(Map<String, Integer> byName, String base)
	{
		for (String key : byName.keySet())
		{
			if (key.startsWith(base.toLowerCase(Locale.ROOT)) && CHARGES.matcher(key).matches())
			{
				return true;
			}
		}
		return false;
	}

	private static boolean ownsAnyDose(Map<String, Integer> byName, String output)
	{
		String base = potionName(output);
		for (String d : new String[]{"", "(1)", "(2)", "(3)", "(4)", " (3)"})
		{
			if (find(byName, base + d) != -1)
			{
				return true;
			}
		}
		return false;
	}

	/** Wiki Herblore recipes that aren't potion-making from herbs (cleaning, unf, tea mixes, dose steps...). */
	private static boolean herbloreNoise(WikiLists.Recipe r)
	{
		String out = r.output.toLowerCase(Locale.ROOT);
		// Blighted potions can't be made by players (they come from Wilderness/Deadman shops)
		return !r.facility.isEmpty() || out.startsWith("herb tea mix") || out.contains("guthix balance")
			|| out.startsWith("blighted")
			|| out.endsWith("(unf)") && r.materials.contains("Vial of water") || out.equals("unfinished potion")
			|| isDoseVariant(r.output) || r.materials.stream().anyMatch(m -> m.startsWith("Grimy "));
	}

	/** {secondary, output, uses unf ("1" or "")} for every potion the wiki makes from a herb, lowest level first. */
	private List<String[]> herbRecipes(HerbloreTable.Herb herb)
	{
		List<String[]> out = new ArrayList<>();
		Set<String> outputs = new HashSet<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Herblore", Collections.emptyList()))
		{
			boolean unf = r.materials.contains(herb.unf);
			boolean clean = r.materials.contains(herb.clean);
			if (!unf && !clean || herbloreNoise(r) || r.output.equals(herb.unf) || !outputs.add(r.output)
				|| options.hideQuestRecipes && WikiLists.contains("quest_items", r.output))
			{
				continue;
			}
			List<String> other = new ArrayList<>(r.materials);
			other.remove(herb.unf);
			other.remove(herb.clean);
			if (other.isEmpty())
			{
				continue;
			}
			out.add(new String[]{other.get(0), r.output, unf ? "1" : ""});
		}
		return out;
	}

	/**
	 * Potions made from other potions or ingredients rather than a herb (stamina, extended antifire, divine potions,
	 * super combat...): the inputs, then the result. Shown when you have any of it.
	 */
	private void potionUpgrades(Map<String, Integer> byName, Set<String> herbOutputs)
	{
		Set<String> herbItems = new HashSet<>();
		for (HerbloreTable.Herb h : HerbloreTable.HERBS)
		{
			herbItems.addAll(Arrays.asList(h.clean, h.unf, h.grimy));
		}
		boolean headed = false;
		Set<String> outputs = new HashSet<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Herblore", Collections.emptyList()))
		{
			if (herbloreNoise(r) || herbOutputs.contains(r.output) || herbItems.contains(r.output)
				|| r.materials.stream().anyMatch(herbItems::contains) || !outputs.add(r.output)
				|| options.hideQuestRecipes && WikiLists.contains("quest_items", r.output)
				|| recipeHidden(potionName(r.output)))
			{
				continue;
			}
			// The result, or an ingredient other than the everyday ones (vials, coconut milk...) everyone has
			boolean own = ownsAnyDose(byName, r.output)
				|| r.materials.stream().anyMatch(m -> !COMMON_INGREDIENTS.contains(m)
					&& (find(byName, m) != -1 || ownedRaw(byName, m) != null && !HerbloreTable.isFood(ownedRaw(byName, m))));
			own &= !tooHigh("Herblore", r.level);
			if (!own)
			{
				continue;
			}
			if (!headed)
			{
				header("Potion upgrades:  ingredients - result");
				headed = true;
			}
			List<String> cells = new ArrayList<>(r.materials);
			cells.add(r.output);
			while (cells.size() > COLUMNS - 2)
			{
				cells.remove(cells.size() - 2);
			}
			for (int c = 0; c < cells.size() - 1 && cells.size() < COLUMNS - 3; c++)
			{
				String raw = ownedRaw(byName, cells.get(c));
				if (raw != null && !cells.contains(raw))
				{
					cells.add(c++, raw); // the raw item right before its ground form
				}
			}
			List<Integer> row = new ArrayList<>();
			for (String n : cells)
			{
				row.add(find(byName, n));
			}
			addRows(row);
			int rowIndex = rows.size() - 1;
			RowLabel label = new RowLabel(rowIndex, COLUMNS - 3, potionName(r.output));
			if (!suppress)
			{
				hideKeys.put(rowIndex, label.text);
				label.warn = options.makeHighlight ? levelWarning("Herblore", r.level) : null;
				if (options.herbloreGhosts)
				{
					for (int c = 0; c < row.size(); c++)
					{
						if (row.get(c) == -1)
						{
							addGhost(new Ghost(rowIndex * COLUMNS + c, cells.get(c)));
						}
					}
				}
			}
			addLabel(label);
		}
	}

	private static final List<String> HERBLORE_GEAR = Arrays.asList("Prescription goggles", "Alchemist labcoat",
		"Alchemist pants", "Alchemist gloves", "Amulet of chemistry", "Alchemist's amulet", "Silklined herb sack",
		"Open silklined herb sack", "Reagent pouch", "Open reagent pouch", "Herblore cape", "Herblore cape(t)");

	/** The raw item you have that is ground, cut or milked into this ingredient, or null. */
	private static String ownedRaw(Map<String, Integer> byName, String ingredient)
	{
		for (String raw : HerbloreTable.RAW.getOrDefault(ingredient, Collections.emptyList()))
		{
			if (find(byName, raw) != -1)
			{
				return raw;
			}
		}
		return null;
	}

	/** How many of an ingredient your raw items still make, counting one each. */
	private int rawQty(String ingredient)
	{
		int n = 0;
		for (String raw : HerbloreTable.RAW.getOrDefault(ingredient, Collections.emptyList()))
		{
			n += qty(raw);
		}
		return n;
	}

	/** "Guam seed: 5 in your bank, 48 in your seed vault", or null without any. */
	private static String seedTip(List<BankItem> items, String seed)
	{
		List<String> where = new ArrayList<>();
		for (BankItem it : items)
		{
			if (it.name.equalsIgnoreCase(seed))
			{
				if (it.quantity > it.inPouch)
				{
					where.add(String.format("%,d in your bank", it.quantity - it.inPouch));
				}
				if (it.inPouch > 0)
				{
					where.add(String.format("%,d in your %s", it.inPouch, it.storage.where));
				}
			}
		}
		return where.isEmpty() ? null : seed + ": " + String.join(", ", where);
	}

	private void herblore(List<BankItem> items)
	{
		gearBar(items, HERBLORE_GEAR);
		Map<String, Integer> byName = byName(items);
		Set<String> herbOutputs = new HashSet<>();
		int[] keep = shownSteps("herblore", HERB_STEPS);
		// The raw item you have for a secondary goes right before it (unicorn horn - unicorn horn dust). Then every row
		// has that column, so what goes in the potions lines up, and so do the potions. With the seeds showing too there's
		// no room left for the names: then the raw item is with the supplies, or stands in for the ground one you don't have.
		int at = java.util.stream.IntStream.of(keep).boxed().collect(java.util.stream.Collectors.toList()).indexOf(4);
		boolean room = keep.length < HERB_STEPS.length;
		List<List<Integer>> allRows = new ArrayList<>();
		List<List<String>> allCols = new ArrayList<>();
		List<Runnable> shown = new ArrayList<>(); // each herb's rows, added once it's known if there's a raw column
		boolean anyRaw = false;
		for (HerbloreTable.Herb herb : HerbloreTable.HERBS)
		{
			String seedTip = options.hiddenColumns.contains("col_herblore_seeds") ? seedTip(items, herb.seed) : null;
			List<List<Integer>> herbRows = new ArrayList<>();
			List<List<String>> herbNames = new ArrayList<>();
			List<List<String>> herbCols = new ArrayList<>(); // what each column of the row shows
			// Every potion the wiki makes from this herb (its unf potion, or the clean herb), lowest level first
			List<String[]> recipes = new ArrayList<>(); // {secondary, output, uses unf ("1"/"")}
			for (String[] recipe : herbRecipes(herb))
			{
				herbOutputs.add(recipe[1]);
				if (!recipeHidden(potionName(recipe[1])))
				{
					recipes.add(recipe);
				}
			}
			for (int i = 0; i < recipes.size(); i++)
			{
				String[] recipe = recipes.get(i);
				// Every row has the whole chain: a herb's items in its other potion rows are copies (or crosses)
				List<String> names = Arrays.asList(herb.seed, herb.grimy, herb.clean, recipe[2].isEmpty() ? null : herb.unf,
					recipe[0], recipe[1]);
				List<String> cols = pick(names, keep);
				String raw = ownedRaw(byName, recipe[0]);
				if (at >= 0 && room)
				{
					cols.add(at, raw);
				}
				else if (at >= 0 && raw != null && find(byName, recipe[0]) == -1)
				{
					cols.set(at, raw);
				}
				List<Integer> row = new ArrayList<>();
				for (String n : cols)
				{
					row.add(n == null ? -1 : find(byName, n));
				}
				// The herb's first potion shows if you have anything of the herb; the others need their secondary or
				// the potion itself, so owning a guam leaf doesn't list every guam recipe
				boolean own = i == 0 ? seedTip != null || row.stream().anyMatch(id -> id != -1)
					: find(byName, recipe[0]) != -1 || ownsAnyDose(byName, recipe[1])
						|| raw != null && !HerbloreTable.isFood(raw);
				own &= !tooHigh("Herblore", recipeLevel("Herblore", recipe[1]));
				if (own)
				{
					anyRaw |= at >= 0 && room && raw != null;
					herbRows.add(row);
					herbNames.add(names);
					herbCols.add(cols);
				}
			}
			if (herbRows.isEmpty())
			{
				continue;
			}
			shown.add(() -> herbRows(seedTip, herb, herbRows, herbNames, herbCols, at));
			allCols.addAll(herbCols);
			allRows.addAll(herbRows);
		}
		if (!shown.isEmpty())
		{
			List<String> words = pick(Arrays.asList("Seed", "Grimy", "Clean", "Unf", "Second.", ""), keep);
			if (anyRaw)
			{
				words.add(at, "Raw");
			}
			else if (at >= 0 && room)
			{
				allCols.forEach(cols -> cols.remove(at));
				allRows.forEach(row -> row.remove(at));
			}
			columnHeader("Herbs:  seed - grimy - clean - unf - secondary - potion", words.toArray(new String[0]));
			shown.forEach(Runnable::run);
		}
		potionUpgrades(byName, herbOutputs);

		List<Integer> supplies = new ArrayList<>();
		List<String> supplyNames = new ArrayList<>(HerbloreTable.SUPPLIES);
		HerbloreTable.RAW.values().forEach(supplyNames::addAll); // raw items whose potion row isn't shown
		packs(items).forEach(it -> supplyNames.add(it.name));
		for (String name : supplyNames)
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

	/** One herb's potion rows. */
	private void herbRows(String seedTip, HerbloreTable.Herb herb, List<List<Integer>> herbRows, List<List<String>> herbNames,
		List<List<String>> herbCols, int secondary)
	{
		for (int r = 0; r < herbRows.size(); r++)
		{
			List<Integer> row = herbRows.get(r);
			addRows(row);
			int rowIndex = rows.size() - 1;
			// The potion this row makes, after the 6 herb columns
			String potion = herbNames.get(r).get(5);
			if (!suppress)
			{
				hideKeys.put(rowIndex, potionName(potion));
				if (seedTip != null)
				{
					seedTips.put(rowIndex, seedTip);
				}
			}
			RowLabel label = new RowLabel(rowIndex, Math.max(herbCols.get(r).size(), 1), potionName(potion));
			// Unfinished potions, or clean herbs with vials of water, plus the secondary (or the clean herb when the
			// recipe uses it directly)
			int unf = herbNames.get(r).get(3) == null ? qty(herb.clean)
				: qty(herb.unf) + Math.min(qty(herb.clean), qty("Vial of water"));
			int make = Math.min(unf, qty(herbNames.get(r).get(4)) + rawQty(herbNames.get(r).get(4)));
			if (options.makeHighlight && !suppress)
			{
				label.note = make > 0 ? "can make " + make : null;
				label.warn = levelWarning("Herblore", recipeLevel("Herblore", potion)); // shown even if you can't make it
			}
			addLabel(label);
			if (options.herbloreGhosts)
			{
				List<String> cols = herbCols.get(r);
				for (int c = 0; c < row.size(); c++)
				{
					String name = cols.get(c);
					if (row.get(c) == -1 && name != null)
					{
						addGhost(new Ghost(rowIndex * COLUMNS + c, name));
					}
					else if (name == null && c != secondary && !suppress) // (nothing to grind: just an open place)
					{
						notApplicable.add(rowIndex * COLUMNS + c); // made from the clean herb: no unf step
					}
				}
			}
		}
	}
}
