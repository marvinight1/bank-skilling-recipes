package com.marvinight.bankexpansion;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/**
 * Sweeps over every tab instead of single cases: a bank holding every item the bundled data names, and a sparse one.
 * Guards against whole classes of layout bugs found by hand before (empty bars, wrapped rows, overlapping names,
 * bars without a setting, recipes without a row or that can't be hidden).
 */
public class AuditTest
{
	private static List<SectionBuilder.BankItem> all;
	private static List<SectionBuilder.BankItem> sparse;

	@BeforeClass
	public static void banks() throws Exception
	{
		Set<String> names = new LinkedHashSet<>();
		try (InputStream in = WikiLists.class.getResourceAsStream("wiki_lists.txt"))
		{
			String kind = "";
			for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"))
			{
				if (line.startsWith("["))
				{
					kind = line;
					continue;
				}
				if (line.startsWith("#") || line.isBlank() || kind.startsWith("[bis") || kind.startsWith("[weapontypes"))
				{
					continue;
				}
				for (String p : line.split("[|;]"))
				{
					if (!p.isBlank() && !p.matches("\\d+") && !p.startsWith("## "))
					{
						names.add(p.replace("item:", "").replace("outfit:", "").trim());
					}
				}
			}
		}
		all = new ArrayList<>();
		int id = 1;
		for (String n : names)
		{
			Set<String> actions = new HashSet<>();
			if (n.matches(".*\\(\\d\\)$"))
			{
				actions.add("Drink");
			}
			all.add(new SectionBuilder.BankItem(id++, n, null, actions, 0, 5, true, 10, 20));
		}
		sparse = new ArrayList<>();
		for (int i = 0; i < all.size(); i += 7)
		{
			sparse.add(all.get(i));
		}
	}

	private static SectionBuilder.Options options()
	{
		SectionBuilder.Options o = new SectionBuilder.Options();
		o.bankedXpSkill = "Crafting";
		o.minigame = "Tempoross";
		o.bisBoss = "Vorkath";
		return o;
	}

	private static boolean message(String title)
	{
		return title.startsWith("Nothing") || title.contains("hidden row") || title.startsWith("Open the") || title.startsWith("Pick a skill")
			|| title.startsWith("Needs") || title.startsWith("Banked XP") || title.startsWith("STASH units: none");
	}

	@Test
	public void noEmptyBarsRowsOrOverlaps()
	{
		List<String> problems = new ArrayList<>();
		for (List<SectionBuilder.BankItem> bank : List.of(all, sparse))
		{
			for (Category c : Category.values())
			{
				SectionBuilder.Result r = SectionBuilder.build(c, bank, options());
				int rows = r.layout.length / SectionBuilder.COLUMNS;
				Set<Integer> headerRows = new HashSet<>();
				r.headers.forEach(h -> headerRows.add(h.row));
				Map<Integer, Integer> labelCol = new HashMap<>();
				r.labels.forEach(l -> labelCol.put(l.row, l.column));
				Set<Integer> ghosts = new HashSet<>();
				r.ghosts.forEach(g -> ghosts.add(g.position));
				for (int row = 0; row < rows; row++)
				{
					if (headerRows.contains(row))
					{
						continue;
					}
					int last = -1;
					boolean any = labelCol.containsKey(row) || r.unhideKeys.containsKey(row * SectionBuilder.HIDDEN_PER_ROW);
					for (int col = 0; col < SectionBuilder.COLUMNS; col++)
					{
						int pos = row * SectionBuilder.COLUMNS + col;
						if (r.layout[pos] != -1 || r.duplicates.containsKey(pos) || ghosts.contains(pos)
							|| r.notApplicable.contains(pos) || r.cellNotes.containsKey(pos))
						{
							any = true;
							last = col;
						}
					}
					if (!any)
					{
						problems.add(c + ": empty row " + row);
					}
					if (labelCol.containsKey(row) && labelCol.get(row) <= last)
					{
						problems.add(c + ": name overlaps items in row " + row);
					}
				}
				for (SectionBuilder.Header h : r.headers)
				{
					boolean content = false;
					for (int row = h.row + 1; row < rows && !headerRows.contains(row); row++)
					{
						content = true;
					}
					if (!content && !message(h.title))
					{
						problems.add(c + ": empty bar '" + h.title + "'");
					}
				}
			}
		}
		assertEquals(new ArrayList<>(), problems);
	}

	@Test
	public void pouchRunesCountAsOwnedOnEveryTab()
	{
		// The same bank with its runes moved into the rune pouch: no tab shows any of them as missing
		List<String> problems = new ArrayList<>();
		List<SectionBuilder.BankItem> pouched = new ArrayList<>();
		for (SectionBuilder.BankItem b : all)
		{
			if (b.name.endsWith(" rune"))
			{
				SectionBuilder.BankItem r = new SectionBuilder.BankItem(b.id, b.name, null, new HashSet<>(), 0, 5, true, 10, 20);
				r.inPouch = 5;
				pouched.add(r);
			}
			else
			{
				pouched.add(b);
			}
		}
		for (Category c : Category.values())
		{
			for (SectionBuilder.Ghost g : SectionBuilder.build(c, pouched, options()).ghosts)
			{
				if (g.name != null && g.name.endsWith(" rune"))
				{
					problems.add(c + ": " + g.name + " shown missing");
				}
			}
		}
		assertEquals(new ArrayList<>(), problems);
	}

	@Test
	public void starredRowsAndItemsFromEveryTabShowInFavourites()
	{
		List<String> problems = new ArrayList<>();
		for (Category c : Category.values())
		{
			if (c == Category.FAVOURITES)
			{
				continue;
			}
			SectionBuilder.Result r = SectionBuilder.build(c, sparse, options());
			List<String> rowKeys = new ArrayList<>(new java.util.TreeMap<>(r.starKeys).values());
			List<String> itemKeys = new ArrayList<>(new java.util.TreeMap<>(r.itemStarKeys).values());
			SectionBuilder.Options o = options();
			o.favourites.addAll(rowKeys.subList(0, Math.min(3, rowKeys.size())));
			o.favourites.addAll(itemKeys.subList(0, Math.min(3, itemKeys.size())));
			SectionBuilder.FavSection sec = new SectionBuilder.FavSection("Test");
			int nextRow = 0;
			for (String k : o.favourites)
			{
				if (k.startsWith(SectionBuilder.FAV_ROW))
				{
					sec.rows.put(SectionBuilder.COLUMNS * nextRow++, k);
				}
			}
			int slot = nextRow * SectionBuilder.COLUMNS;
			for (String k : o.favourites)
			{
				if (k.startsWith(SectionBuilder.FAV_ITEM))
				{
					sec.items.put(slot++, k.substring(SectionBuilder.FAV_ITEM.length()));
				}
			}
			o.favLayout.add(sec);
			if (o.favourites.isEmpty())
			{
				continue;
			}
			SectionBuilder.Result f = SectionBuilder.build(Category.FAVOURITES, sparse, o);
			for (String key : o.favourites)
			{
				if (key.startsWith(SectionBuilder.FAV_ROW))
				{
					String name = key.substring(key.indexOf('|', 2) + 1);
					boolean shown = f.favRowAt.containsValue(key) && f.favRowTips.containsKey(key)
						&& !f.favRowTips.get(key).endsWith("not in your bank now");
					if (!shown)
					{
						problems.add(c + ": starred row '" + name + "' missing from Favourites");
					}
				}
				else if (!f.itemStarKeys.containsValue(key))
				{
					problems.add(c + ": starred item " + key + " missing from Favourites");
				}
			}
			if (!f.starred.containsAll(o.favourites))
			{
				problems.add(c + ": starred rows can't be unstarred from Favourites");
			}
		}
		assertEquals(new ArrayList<>(), problems);
	}

	@Test
	public void listBarsCanBeRearrangedOnEveryTab()
	{
		List<String> problems = new ArrayList<>();
		int bars = 0;
		for (Category c : Category.values())
		{
			SectionBuilder.Result plain = SectionBuilder.build(c, sparse, options());
			if (plain.listShown.isEmpty())
			{
				continue;
			}
			// Every list bar reversed, and the first bar's first item moved to the end of the last bar
			SectionBuilder.Options o = options();
			List<String> titles = new ArrayList<>(plain.listShown.keySet());
			for (String t : titles)
			{
				List<String> rev = new ArrayList<>(plain.listShown.get(t));
				java.util.Collections.reverse(rev);
				o.itemOrder.put(t, rev);
				bars++;
			}
			String moved = null;
			if (titles.size() > 1)
			{
				List<String> first = o.itemOrder.get(titles.get(0));
				moved = first.remove(first.size() - 1); // reversed: this is its original first item
				o.itemOrder.get(titles.get(titles.size() - 1)).add("+" + moved); // moved in by you
			}
			SectionBuilder.Result r = SectionBuilder.build(c, sparse, o);
			if (!r.itemIds.equals(plain.itemIds))
			{
				problems.add(c + ": items lost or added by rearranging");
			}
			for (String t : titles)
			{
				List<String> want = new ArrayList<>();
				o.itemOrder.get(t).forEach(n -> want.add(n.startsWith("+") ? n.substring(1) : n));
				if (!r.listShown.get(t).equals(want))
				{
					problems.add(c + ": '" + t + "' shows " + r.listShown.get(t) + " not " + want);
				}
			}
			if (moved != null && r.listShown.get(titles.get(0)).contains(moved))
			{
				problems.add(c + ": moved item still in its old bar");
			}
		}
		if (bars == 0)
		{
			problems.add("no list bars found");
		}
		assertEquals(new ArrayList<>(), problems);
	}

	@Test
	public void everyBarHasASetting()
	{
		List<String> missing = new ArrayList<>();
		for (Category c : Category.values())
		{
			for (SectionBuilder.Header h : SectionBuilder.build(c, all, options()).headers)
			{
				if (c != Category.FAVOURITES && !message(h.title) && Bars.keyFor(c, h.title) == null) // Favourites: your own names
				{
					missing.add(c + ": '" + h.title + "'");
				}
			}
		}
		assertEquals(new ArrayList<>(), missing);
	}

	@Test
	public void everyEnchantHasARowThatCanBeHidden()
	{
		List<String> problems = new ArrayList<>();
		for (Category c : new Category[]{Category.MAGIC_SKILL, Category.JEWELLERY})
		{
			SectionBuilder.Result r = SectionBuilder.build(c, all, new SectionBuilder.Options());
			Set<String> rows = new HashSet<>(r.hideKeys.values());
			for (WikiLists.Recipe e : WikiLists.recipes().get("Magic"))
			{
				if (!e.materials.contains("Cosmic rune") || !e.facility.isEmpty())
				{
					continue;
				}
				String in = e.materials.get(0).toLowerCase();
				boolean jewellery = in.contains("ring") || in.contains("necklace") || in.contains("amulet") || in.contains("bracelet")
					|| e.output.endsWith("bolts (e)");
				String label = e.output.endsWith("bolts (e)") ? e.output : e.output.replaceAll("\\s*\\(\\s*\\d+\\s*\\)$", "");
				if ((c == Category.MAGIC_SKILL || jewellery) && !rows.contains(label))
				{
					problems.add(c + ": no row for " + e.output);
				}
			}
			for (String label : rows)
			{
				SectionBuilder.Options o = new SectionBuilder.Options();
				o.hiddenRecipes.add(label.toLowerCase());
				o.hiddenListOpen = true;
				SectionBuilder.Result hidden = SectionBuilder.build(c, all, o);
				if (hidden.hideKeys.containsValue(label) || !hidden.unhideKeys.containsValue(label))
				{
					problems.add(c + ": can't hide/show " + label);
				}
			}
		}
		assertEquals(new ArrayList<>(), problems);
	}
}
