#!/usr/bin/env python3
"""Generate BankWindowExpansionConfig.java and Bars.java: one config section per tab with "Show tab" and a
toggle for each of the tab's bars. Rerun after adding a tab, a bar title, or regenerating wiki_lists.txt.

Tab names/descriptions/defaults are read from the current config file (tab_* items, in Category order), so the
file can be regenerated in place. The general options after the tabs are copied unchanged.
"""
import os, re

HERE = os.path.dirname(os.path.abspath(__file__))
PKG = os.path.join(HERE, "..", "src", "main", "java", "com", "marvinight", "bankexpansion")
CONFIG = os.path.join(PKG, "BankWindowExpansionConfig.java")
DATA = os.path.join(HERE, "..", "src", "main", "resources", "com", "marvinight", "bankexpansion", "wiki_lists.txt")

CATEGORIES = ["FAVOURITES", "MELEE", "RANGED", "MAGIC", "BIS", "PRAYER", "AMMO", "POTIONS", "FOOD", "RUNES", "WEIGHT",
              "MINIGAMES", "AGILITY", "CONSTRUCTION", "COOKING", "CRAFTING", "FARMING", "FIREMAKING", "FISHING", "FLETCHING",
              "HERBLORE", "HUNTER", "MAGIC_SKILL", "MINING", "RUNECRAFT", "SAILING", "SLAYER", "SMITHING", "THIEVING",
              "WOODCUTTING", "TELEPORTS", "JEWELLERY", "POH", "COSMETIC", "QUEST", "CLUES", "UNTRADEABLE",
              "PLACEHOLDERS", "ALCH", "VALUABLE", "BANKED_XP"]

# Tab texts that override what's in the config file (new tabs, renamed tabs, changed defaults)
OVERRIDES = {
    "FAVOURITES": ("Favourites", "Your own tab: sections you name, items and starred rows where you put them (rows unlocked to edit)", "true"),
    "MINIGAMES": ("Minigames", "Pick a minigame: the OSRS Wiki's recommended gear and items for it, from your bank", "true"),
    "BANKED_XP": ("Link Banked XP", "A button at the bottom of the bar: shows the skill selected in the Banked Experience "
                  "plugin's sidebar as process rows with can-make and xp, following its choices", "true"),
    "QUEST": ("Quest rewards", "Items quests give as rewards (from each quest's wiki reward box), that you have", "false"),
    "POTIONS": ("Supplies", "Potions (4 to 1 doses, a row per potion; move rows with the arrows) and food", "true"),
}
OFF_BY_DEFAULT = {"MELEE", "RANGED", "MAGIC", "BIS", "PRAYER", "AMMO", "FOOD", "RUNES", "WEIGHT", "AGILITY",
                  "MAGIC_SKILL", "SLAYER", "THIEVING", "QUEST", "UNTRADEABLE", "ALCH", "VALUABLE"}


def config_key(cat):
    return "tab_" + ("magicenchant" if cat == "MAGIC_SKILL" else cat.lower())
SKILLS = {"AGILITY": "Agility", "CONSTRUCTION": "Construction", "COOKING": "Cooking", "CRAFTING": "Crafting",
          "FIREMAKING": "Firemaking", "FISHING": "Fishing", "FLETCHING": "Fletching", "HUNTER": "Hunter",
          "MINING": "Mining", "RUNECRAFT": "Runecraft",
          "SLAYER": "Slayer", "SMITHING": "Smithing", "THIEVING": "Thieving", "WOODCUTTING": "Woodcutting"}

# Bar matchers: "=Title" exact, "^Prefix" starts-with, "@weapons" weapon-type bars, "@slot" per-slot bars.
STYLE = [("=Best in slot - attack", "Best-in-slot attack set"), ("=Best in slot - defence", "Best-in-slot defence set"),
         ("=Special attack weapons", "Special attack weapons"), ("@weapons", "Weapon type bars"),
         ("=More options (by slot)", "More options by slot"), ("=Lower tier", "Lower tier")]
BARS = {
    "MELEE": STYLE, "RANGED": STYLE, "MAGIC": STYLE,
    "PRAYER": [("@slot", "Prayer gear (by slot)"), ("=Bones & ashes", "Bones & ashes"), ("=Prayer supplies", "Prayer supplies")],
    "AMMO": [("=Arrows", "Arrows"), ("=Bolts", "Bolts"), ("=Darts & thrown", "Darts & thrown"),
             ("=Other ammo & blessings", "Other ammo & blessings")],
    "RUNES": [("=Elemental & combination runes", "Elemental & combination runes"), ("=Catalytic runes", "Catalytic runes"),
              ("=Rune pouches", "Rune pouches")],
    "TELEPORTS": [("^Tablets - ", "Teleport tablets"), ("=Other tablets", "Teleport tablets"),
                  ("=Teleport jewellery (by charges)", "Teleport jewellery"), ("=Teleport scrolls", "Teleport scrolls"),
                  ("=Other teleports", "Other teleports")],
    "POTIONS": [("=Combat", "Combat potions"), ("=Prayer & restore", "Prayer & restore"),
                ("=Anti-fire, poison & venom", "Anti-fire, poison & venom"), ("=Skilling & other", "Skilling & other potions"),
                ("^Food", "Food")],
    "JEWELLERY": [("=Jewellery:  uncut - gem - made - strung - enchanted", "Creation rows (gem to enchanted)"),
                  ("=Jewellery supplies", "Jewellery supplies"), ("=Other unenchanted", "Other unenchanted"),
                  ("^Enchanted - ", "Other enchanted (by slot)"), ("^Other ", "Other jewellery"),
                  ("^Gem bolts", "Gem bolts")],
    "HERBLORE": [("=Gear", "Gear"), ("=Herbs:  seed - grimy - clean - unf - secondary - potion", "Herb rows"),
                 ("^Potion upgrades", "Potion upgrades"),
                 ("=Supplies & secondaries", "Supplies & secondaries")],
    "FARMING": [("=Gear", "Gear")] + [("=" + t, t) for t in ["Herb seeds", "Allotment seeds", "Hops seeds", "Flower seeds", "Bush seeds",
                                       "Fruit tree seeds", "Tree & special seeds", "Saplings", "Compost", "Tools"]],
    "POH": [("=Armour case", "Armour case"), ("=Magic wardrobe", "Magic wardrobe"), ("=Cape rack", "Cape rack"),
            ("=Toy box", "Toy box"), ("=Fancy dress box", "Fancy dress box"), ("^Treasure chest", "Treasure chest"),
            ("^Tool store", "Tool store (free tools in the POH workshop)")],
    "COSMETIC": [("@slot", "Cosmetics (by slot)")],
    "WEIGHT": [("@slot", "Weight-reducing gear (by slot)"), ("=Other weight-reducing items", "Other weight-reducing items")],
    "MAGIC_SKILL": [("^Enchanting", "Enchanting rows")],
    "SAILING": [("=Gear & boosts", "Gear & boosts"), ("=Boat parts & schematics", "Boat parts & schematics"),
                ("=Planks (by tier)", "Planks"), ("=Nails (by tier)", "Nails"), ("=Bars (by tier)", "Bars"),
                ("=Logs (by tier)", "Logs"), ("=Rope, tar & cloth", "Rope, tar & cloth"), ("=Repair kits", "Repair kits"),
                ("=Hull & keel parts", "Hull & keel parts"), ("=Cannonballs", "Cannonballs"), ("=Other Sailing items", "Other Sailing items"),
                ("=Salvage", "Salvage"), ("=Sea charting finds", "Sea charting finds"),
                ("=Barracuda Trials", "Barracuda Trials")],
    "FOOD": [("^Food", "Food")],
    "QUEST": [("=Quest rewards", "Quest rewards")],
    "ALCH": [("^Alch profit", "Alch profits")],
    "VALUABLE": [("^Highest stack value", "Most valuable")],
    "PLACEHOLDERS": [("=Empty placeholders", "Empty placeholders")],
    # Setups are named by the wiki: "Also bring" by name, every setup through one switch (empty prefix = any title)
    "BIS": [("^", "Recommended setups")],
    "MINIGAMES": [("=Also bring", "Also bring"), ("^", "Recommended setups")],
    "CLUES": [("=Clue scrolls & caskets", "Clue scrolls & caskets"), ("^Clue exclusive", "Clue exclusive rewards"),
              ("=Other clue rewards", "Other clue rewards"), ("^STASH - ", "Emote clue items (STASH units)")],
    "UNTRADEABLE": [("=Untradeable gear", "Untradeable gear"), ("=Other untradeables", "Other untradeables")],
}


# Creation-row steps the user can switch off (config "col_<tab>_<step>"), shown first in the tab's section
STEPS = {
    "HERBLORE": [("seed", "Show column: seeds"), ("grimy", "Show column: grimy herbs"), ("clean", "Show column: clean herbs"),
                 ("unf", "Show column: unfinished potions"), ("secondary", "Show column: secondaries"),
                 ("potion", "Show column: potions")],
    "JEWELLERY": [("uncut", "Show column: uncut gems"), ("gem", "Show column: cut gems"),
                  ("made", "Show column: made pieces"), ("strung", "Show column: strung amulets"),
                  ("enchanted", "Show column: enchanted")],
}


# Tabs whose rows can be hidden with the cross: each has its own "Hidden rows" list in its section
HIDEABLE = {"POTIONS", "HERBLORE", "JEWELLERY", "MAGIC_SKILL", "CLUES"}
# Tabs that check levels: each gets a "Hide rows above my level" switch
LEVELLED = {"HERBLORE", "JEWELLERY", "MAGIC_SKILL"}


def minigames():
    out = {}
    for line in open(DATA):
        m = re.match(r"\[minigame:([^|]+)\|(.*)\]$", line.strip())
        if m:
            out.setdefault(m.group(1), []).append(m.group(2))
    return out


def tier_rows():
    src = open(os.path.join(PKG, "SectionBuilder.java")).read()
    out = {}
    for skill, title in re.findall(r'tiers\("([^"]+)", "([^"]+)"', src):
        group = title.split("|")[0]  # "Bows|Longbows (u)": one switch for the Bows bar
        if group not in out.get(skill, []):
            out.setdefault(skill, []).append(group)
    return out


def skill_bars(skill, games, tiers):
    bars = [("=Outfit & gear", "Outfit & gear"), ("=Tools", "Tools")]
    bars += [("=Minigame & rewards", "Minigame currencies & rewards")]
    bars += [("=" + t, t) for t in tiers.get(skill, [])]
    bars += [("=Materials & products", "Materials & products")]
    bars += [("=" + t, t) for t in tiers.get(skill + "-late", [])]
    return bars


SLOTS = ["Head", "Cape", "Neck", "Ammo", "Weapon", "Shield", "Body", "Legs", "Hands", "Feet", "Ring"]


def expand_slots(bars):
    """A per-slot bar group ("@slot") gets one switch per slot, so hiding Head doesn't hide every slot."""
    out = []
    for match, label in bars:
        if match == "@slot":
            out += [("=" + slot, slot) for slot in SLOTS]
        else:
            out.append((match, label))
    return out


def slug(s):
    return re.sub(r"[^a-z0-9]+", "", s.lower())


def camel(s):
    words = re.findall(r"[A-Za-z0-9]+", s)
    return words[0].lower() + "".join(w[:1].upper() + w[1:].lower() for w in words[1:])


def jstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


def main():
    cfg = open(CONFIG).read()
    found = re.findall(r'@ConfigItem\(\s*keyName = "(tab_[a-z_]+)",\s*name = "([^"]*)",\s*description = "([^"]*)",'
                       r'.*?\)\s*default boolean (\w+)\(\)\s*\{\s*return (true|false);', cfg, re.S)
    by_key = {t[0]: t for t in found}
    LABELS = dict(re.findall(r'^\t([A-Z_]+)\("([^"]+)"', open(os.path.join(PKG, "Category.java")).read(), re.M))
    tabs = []
    for cat in CATEGORIES:
        key = config_key(cat)
        old = by_key.get(key)
        name = LABELS[cat]
        desc = OVERRIDES[cat][1] if cat in OVERRIDES else (old[2] if old else name)
        method = old[3] if old else "tab" + cat.title().replace("_", "")
        default = "false" if cat in OFF_BY_DEFAULT else "true"
        tabs.append((key, name, desc, method, default))
    general = cfg[cfg.index("\t@Range(min = 1, max = 8)"):cfg.rindex("}")]
    games = minigames()
    tiers = tier_rows()
    herblore_games = []
    farming_games = []

    out = ['''package com.marvinight.bankexpansion;

// Generated by tools/gen_config.py: edit that script (tab bars) or the tab_* items' text, then rerun it.

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup(BankWindowExpansionConfig.GROUP)
public interface BankWindowExpansionConfig extends Config
{
	String GROUP = "bankwindowexpansion";
	String BIS_BOSS = "bisBoss";
	String MINIGAME_PICK = "minigamePick";
''']
    bars_java = []
    used_methods = set()
    for i, (cat, (key, name, desc, method, default)) in enumerate(zip(CATEGORIES, tabs)):
        bars = expand_slots(BARS.get(cat, []))
        if cat in SKILLS:
            bars = skill_bars(SKILLS[cat], games, tiers)
        if cat == "HERBLORE":
            bars = bars + herblore_games
        if cat == "FARMING":
            bars = bars + farming_games
        section = camel(cat) + "Section"
        if cat == "BANKED_XP":
            out.append('''
	@ConfigItem(
		keyName = "hideAboveLevel_banked_xp",
		name = "Link Banked XP: hide rows above my level",
		description = "Leave out Banked XP rows you don't have the level for yet",
		position = 2
	)
	default boolean hideAboveLevelBankedXp()
	{
		return false;
	}
''')
            out.append(f'''
	@ConfigItem(
		keyName = "{key}",
		name = "Link Banked XP",
		description = {jstr(desc)},
		position = 1
	)
	default boolean {method}()
	{{
		return {default};
	}}
''')
            continue
        out.append(f'''
	@ConfigSection(
		name = {jstr(name)},
		description = {jstr("The " + name + " tab: show it, and pick its bars")},
		position = {100 + i * 50},
		closedByDefault = true
	)
	String {section} = {jstr(slug(cat) + "Section")};

	@ConfigItem(
		keyName = "{key}",
		name = "Show tab",
		description = {jstr(desc)},
		position = {100 + i * 50 + 1},
		section = {section}
	)
	default boolean {method}()
	{{
		return {default};
	}}
''')
        if cat == "HERBLORE":  # the beta tab shares this section
            out.append(f'''
	@ConfigItem(
		keyName = "tab_herblore_beta",
		name = "Show Herblore (beta) tab",
		description = "Experimental second Herblore tab that also counts the potions in your potion storage. Uses this section's settings",
		position = {100 + i * 50 + 2},
		section = herbloreSection
	)
	default boolean tabHerbloreBeta()
	{{
		return true;
	}}
''')
        for k, (step, label) in enumerate(STEPS.get(cat, [])):
            m = camel("col " + cat + " " + step)
            out.append(f'''
	@ConfigItem(
		keyName = "col_{cat.lower()}_{step}",
		name = {jstr(label)},
		description = {jstr("Show this step in the " + name + " tab's creation rows (columns close up when off)")},
		position = {100 + i * 50 + 30 + k},
		section = {section}
	)
	default boolean {m}()
	{{
		return true;
	}}
''')
        if cat in LEVELLED:
            out.append(f'''
	@ConfigItem(
		keyName = "hideAboveLevel_{cat.lower()}",
		name = "Hide rows above my level",
		description = {jstr("Leave out " + name + " rows you don't have the level for yet")},
		position = {100 + i * 50 + 48},
		section = {section}
	)
	default boolean {camel("hide above level " + cat.replace("_", " "))}()
	{{
		return false;
	}}
''')
        if cat == "CLUES":
            out.append(f'''
	@ConfigItem(
		keyName = "resetStashChart",
		name = "Show STASH chart notice again",
		description = "Brings back the 'Open the STASH chart' notice on this account (also if hidden with its -). Keeps what the chart said is filled. Switches itself back off.",
		position = {100 + i * 50 + 47},
		section = {section}
	)
	default boolean resetStashChart()
	{{
		return false;
	}}
''')
        if True:  # every tab: a bar's "-" puts it in this list too
            out.append(f'''
	@ConfigItem(
		keyName = "hiddenRows_{cat.lower()}",
		name = "Hidden rows",
		description = {jstr("Rows and bars of the " + name + " tab you hid with x or -, one per line. Delete a line, or use Show at the end of the tab, to bring it back.")},
		position = {100 + i * 50 + 49},
		section = {section}
	)
	default String {camel("hidden rows " + cat.replace("_", " "))}()
	{{
		return "";
	}}
''')
        seen = set()
        for j, (match, label) in enumerate(bars):
            bkey = "bar_" + cat.lower() + "_" + slug(label)
            bars_java.append(f"\t\tadd(Category.{cat}, {jstr(match)}, {jstr(bkey)});")
            if bkey in seen:
                continue
            seen.add(bkey)
            m = camel("bar " + cat.replace("_", " ") + " " + label)
            while m in used_methods:
                m += "2"
            used_methods.add(m)
            out.append(f'''
	@ConfigItem(
		keyName = "{bkey}",
		name = {jstr("Show bar: " + label)},
		description = {jstr("Show the '" + label + "' bar in the " + name + " tab")},
		position = {100 + i * 50 + 2 + j},
		section = {section}
	)
	default boolean {m}()
	{{
		return true;
	}}
''')
    general = general.replace(",\n\t\tsection = optionsSection", "")  # top level, above the tab sections
    out.append(general.rstrip() + "\n}\n")
    open(CONFIG, "w").write("".join(out))

    open(os.path.join(PKG, "Bars.java"), "w").write('''package com.marvinight.bankexpansion;

// Generated by tools/gen_config.py.

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Which config toggle ("bar_...") controls a bar, by the bar's header title. */
final class Bars
{
	private static final Map<Category, List<String[]>> BARS = new EnumMap<>(Category.class);

	private static void add(Category c, String match, String key)
	{
		BARS.computeIfAbsent(c, k -> new ArrayList<>()).add(new String[]{match, key});
	}

	static
	{
''' + "\n".join(bars_java) + '''
	}

	/** Tabs that start switched off (same as the config defaults; used before RuneLite has saved a value). */
	static boolean offByDefault(Category c)
	{
		switch (c)
		{
''' + "".join(f"\t\t\tcase {c}:\n" for c in CATEGORIES if c in OFF_BY_DEFAULT) + '''				return true;
			default:
				return false;
		}
	}

	/** All toggle keys of a tab. */
	static List<String> keys(Category c)
	{
		List<String> out = new ArrayList<>();
		for (String[] b : BARS.getOrDefault(c.settings(), new ArrayList<>()))
		{
			if (!out.contains(b[1]))
			{
				out.add(b[1]);
			}
		}
		return out;
	}

	/** Title of the bar of items you moved into a tab (from another tab, or dropped on its button). */
	static final String YOUR_ITEMS = "Your items";

	/** The toggle key for a bar title in a tab, or null if the bar has no toggle (always shown). */
	static String keyFor(Category c, String title)
	{
		if (YOUR_ITEMS.equals(title))
		{
			return "bar_" + c.settingsName() + "_youritems"; // no switch of its own: on unless hidden with its "-"
		}
		for (String[] b : BARS.getOrDefault(c.settings(), new ArrayList<>()))
		{
			String m = b[0];
			boolean hit;
			switch (m.charAt(0))
			{
				case '=':
					hit = title.equals(m.substring(1));
					break;
				case '^':
					hit = title.startsWith(m.substring(1));
					break;
				default:
					hit = m.equals("@weapons") ? SectionBuilder.isWeaponBar(title) : SectionBuilder.isSlotBar(title);
					break;
			}
			if (hit)
			{
				return b[1];
			}
		}
		return null;
	}

	private Bars()
	{
	}
}
''')
    print("tabs", len(tabs), "bar toggles", len(bars_java))


main()
