#!/usr/bin/env python3
"""Build the plugin's bundled data from the Old School RuneScape Wiki (CC BY-NC-SA 3.0).
The plugin never contacts the wiki itself; rerun this when the game adds items.

Output: src/main/resources/com/marvinight/bankexpansion/wiki_lists.txt
  [list:<name>]            one item name per line (category members)
  [sets:<storage>]         "## Subheading" lines, then "Set name|piece|piece|..."
  [skill:<Skill>]          "outfit:Set name|piece|..." and "item:Item name" lines
"""
import json, os, re, sys, urllib.parse, urllib.request

UA = "osrs item list builder"
API = "https://oldschool.runescape.wiki/api.php?"

LISTS = {
    "magic_tablets": "Magic tablets",
    "teleport_items": "Teleportation items",
    "skilling_equipment": "Skilling equipment",
    "quest_items": "Quest items",
    "clue_rewards": "Treasure Trails rewards",
    "seeds": "Seeds",
    "fishing_equipment": "Fishing equipment",
    "pickaxes": "Pickaxes",
    "axes": "Axes",
    "bones": "Bones",
    "logs": "Logs",
    "ores": "Ores",
    "gems": "Gems",
    "metal_bars": "Metal bars",
    "fish": "Fish",
    "herbs": "Herbs",
    "bolt_tips": "Bolt tips",
    "unf_bolts": "Unfinished bolts",
    "spec_weapons": "Weapons with Special attacks",
    "untradeable": "Untradeable items",
    "unbankable": "Unbankable items",
    # Sailing
    "sailing_boats": "Boats",
    "sailing_boosts": "Sailing boosting items",
    "sea_charting": "Sea charting",
    "barracuda_trials": "Barracuda Trials",
    # spellbooks, to group teleport tablets ("Varrock teleport (tablet)" -> spell "Varrock Teleport")
    "spells_standard": "Standard spells",
    "spells_ancient": "Ancient Magicks",
    "spells_lunar": "Lunar spells",
    "spells_arceuus": "Arceuus spells",
}

STORAGE = {
    "Armour case": "Armour case space",
    "Magic wardrobe": "Magic wardrobe space",
    "Cape rack": "Cape rack space",
    "Toy box": "Toy box space",
    "Fancy dress box": "Fancy dress box space",
    "Treasure chest": "Treasure chest space",
}


def get(params):
    req = urllib.request.Request(API + urllib.parse.urlencode({**params, "format": "json"}), headers={"User-Agent": UA})
    return json.load(urllib.request.urlopen(req))


def members(category):
    out, cont = [], {}
    while True:
        d = get({"action": "query", "list": "categorymembers", "cmtitle": "Category:" + category, "cmlimit": "500",
                 "cmnamespace": "0", **cont})
        out += [m["title"] for m in d["query"]["categorymembers"]]
        if "continue" not in d:
            return sorted(set(out) - {category})
        cont = d["continue"]


def wikitext(page, section=None):
    p = {"action": "parse", "page": page, "prop": "wikitext", "redirects": "1"}
    if section is not None:
        p["section"] = section
    return get(p)["parse"]["wikitext"]["*"]


# {{plink|Item}}, {{Plinkp|Item|pic=...}}, {{plink|pic=...|Item}}: the first unnamed parameter is the item
LINK_TEMPLATES = re.compile(r"\{\{[Pp]link[tp]?\|(?:\s*\w+\s*=[^|}]*\|)*([^|}=]+)")
WIKILINK = re.compile(r"\[\[([^|\]#]+)")


def links(text):
    return [m.strip().replace("_", " ") for m in LINK_TEMPLATES.findall(text)]


# Costume pieces whose wiki name adds a colour or kind the game's own item name doesn't have: several items share
# the name, and the POH tab takes the next one you own for each
SHARED_NAMES = re.compile(r"^(Graceful \w+|Villager \w+|Tribal (?:top|mask)|Chompy bird hat|Butler's uniform|Ghostly robe"
                          r"|Decorative (?:armour|boots|shield|sword|helm|full helm)|Farmer's strawhat|Scythe|Zombie head"
                          r"|Present box hat) ?\((?!l\)|broken\)).*\)$")


def game_names(pieces):
    """Wiki names of a storable set -> the names the items have in the game."""
    out = []
    for p in pieces:
        p = re.sub(r"#Cosmetic$", "", p)
        if p.lower() == "team cape":
            out += [f"Team-{n} cape" for n in range(1, 51)]
        elif re.match(r"Rune scimitar \(", p):
            continue  # ornamented ones are plain "Rune scimitar" in the game: can't be told from the normal one
        else:
            m = SHARED_NAMES.match(p)
            out.append(m.group(1) if m else p)
    return out


def storage_sets(page):
    """Each table row with 2+ item links is a set: the row's first [[link]] (or first item) names it."""
    text = re.sub(r"</?(?:onlyinclude|noinclude)>", "", wikitext(page))  # they hide a heading's "=="
    out = []
    # Section by section, so a table's last row isn't filed under the next heading
    parts = re.split(r"^={2,4}[ \t]*(.*?)[ \t]*={2,4}[ \t]*$", text, flags=re.M)
    rows = [(h, row) for h, body in zip(parts[1::2], parts[2::2]) for row in re.split(r"\n\|-", body)]
    for heading, line_block in rows:
        if heading in ("Uses", "Creation Menu", "Changes", "Trivia", "Gallery", "Not storeable"):
            continue
        items = [l for l in links(line_block) if not re.search(r"(armour case|wardrobe|cape rack|toy box|dress box|treasure chest|plank|nails|bolt of cloth|gold leaf|marble block|magic stone|coins)$", l, re.I)]
        items = game_names(dict.fromkeys(items))
        if not items:
            continue
        first = WIKILINK.search(line_block)
        name = first.group(1).strip() if first and first.group(1).strip() not in items else items[0]
        out.append((heading, name, items))
    return out


def skill_data(skilling_equipment, known_sets):
    """Outfits per skill (pieces = outfit page links that are skilling equipment) and individual items per skill."""
    data = {}
    for section in (1, 2):
        text = wikitext("Skilling equipment", section)
        skill = None
        for row in re.split(r"\n\|-", text):
            m = re.search(r"\{\{SCP\|([^}|]+)", row)
            if m:
                skill = m.group(1).strip()
            if not skill:
                continue
            for item in links(row):
                if section == 1:
                    try:
                        pieces = known_sets.get(item)
                        if not pieces:
                            page = wikitext(item)
                            found = links(page) + [w.strip() for w in WIKILINK.findall(page)]
                            prefix = item.split()[0].lower().replace("'s", "")
                            pieces = [l for l in dict.fromkeys(found) if l in skilling_equipment and l != item
                                      and l.lower().startswith(prefix) and "(" not in l]
                    except Exception:
                        pieces = []
                    if pieces:
                        data.setdefault(skill, []).append("outfit:" + item + "|" + "|".join(pieces))
                else:
                    data.setdefault(skill, []).append("item:" + item)
    return data


SLOTS = ["head", "cape", "neck", "ammo", "weapon", "shield", "body", "legs", "hands", "feet", "ring", "special"]


def bis_pages():
    out, cont = [], {}
    while True:
        d = get({"action": "query", "list": "embeddedin", "eititle": "Template:Recommended equipment", "eilimit": "500",
                 "einamespace": "0", **cont})
        out += [m["title"] for m in d["query"]["embeddedin"]]
        if "continue" not in d:
            return sorted(set(out))
        cont = d["continue"]


def template_blocks(text, name):
    """Top-level {{name ...}} blocks, with nested templates kept intact."""
    blocks, i = [], 0
    while True:
        i = text.find("{{" + name, i)
        if i < 0:
            return blocks
        depth, j = 0, i
        while j < len(text):
            if text.startswith("{{", j):
                depth += 1
                j += 2
            elif text.startswith("}}", j):
                depth -= 1
                j += 2
                if depth == 0:
                    break
            else:
                j += 1
        blocks.append(text[i:j])
        i = j


def bis(page):
    """[(setup title, [(slot, rank, [item, ...]), ...]), ...] from a strategy page's recommended equipment tables."""
    out = []
    for block in template_blocks(wikitext(page), "Recommended equipment"):
        style = re.search(r"\|\s*style\s*=\s*([^\n|]*)", block)
        rows = []
        for m in re.finditer(r"\|\s*(" + "|".join(SLOTS) + r")(\d+)[ \t]*=[ \t]*(.*)", block):
            items = links(m.group(3))
            if items:
                rows.append((m.group(1), int(m.group(2)), items))
        if rows:
            out.append(((style.group(1).strip() if style else "") or "Setup", rows))
    return out


def recipes():
    """All production recipes with materials and an output, from the wiki's 'recipe' bucket."""
    out, off = [], 0
    while True:
        q = f"bucket('recipe').select('production_json').limit(500).offset({off}).run()"
        rows = get({"action": "bucket", "query": q}).get("bucket", [])
        for r in rows:
            try:
                out.append(json.loads(r["production_json"]))
            except Exception:
                pass
        if len(rows) < 500:
            return out
        off += 500


def weapon_types():
    """Weapon name -> wiki combat style (Stab Sword, Bow, Powered Staff...), for one- and two-handed weapons."""
    out = {}
    for slot in ("weapon", "2h"):
        off = 0
        while True:
            q = (f"bucket('infobox_bonuses').select('page_name','combat_style').where('equipment_slot','{slot}')"
                 f".limit(500).offset({off}).run()")
            rows = get({"action": "bucket", "query": q}).get("bucket", [])
            for r in rows:
                style = (r.get("combat_style") or "").strip()
                if style:
                    out.setdefault(r["page_name"], style[0].upper() + style[1:].lower())
            if len(rows) < 500:
                break
            off += 500
    return out


# Minigames (and minigame-like activities) per skill tab. Items come from each page's recommended equipment
# tables, example {{Inventory}} setups and required/suggested items sections (and its /Strategies page).
MINIGAMES = {
    "Agility": ["Hallowed Sepulchre", "Brimhaven Agility Arena", "Rooftop Agility Courses", "Agility Pyramid"],
    "Construction": ["Mahogany Homes"],
    "Farming": ["Tithe Farm"],
    "Firemaking": ["Wintertodt"],
    "Fishing": ["Tempoross", "Fishing Trawler", "Aerial fishing", "Drift net fishing"],
    "Fletching": ["Vale Totems"],
    "Herblore": ["Mastering Mixology"],
    "Hunter": ["Hunters' Rumours", "Herbiboar"],
    "Magic": ["Mage Training Arena"],
    "Mining": ["Motherlode Mine", "Volcanic Mine", "Zalcano", "Shooting Stars", "Blast mine"],
    "Runecraft": ["Guardians of the Rift"],
    "Smithing": ["Giants' Foundry", "Blast Furnace"],
    "Thieving": ["Pyramid Plunder", "Rogues' Den", "Sorceress's Garden"],
    "Woodcutting": ["Forestry"],
}
ITEM_SECTIONS = re.compile(r"^(requirements|required items|suggested items|recommended items|items needed|equipment"
                           r"|recommended equipment|suggested equipment|inventory|setup|setups)$", re.I)


def inventory_items(block):
    out = []
    for part in re.split(r"[|\n]", block[len("{{Inventory"):-2]):
        part = part.strip()
        if not part or "=" in part or part.startswith("{{") or part.startswith("}}"):
            continue
        out.append(re.sub(r"\\.*$", "", part).strip())
    return out


def minigame_items(page):
    texts = []
    for p in (page, page + "/Strategies"):
        try:
            texts.append(wikitext(p))
        except Exception:
            pass
    items = []
    for text in texts:
        for block in template_blocks(text, "Recommended equipment"):
            items += links(block)
        for block in template_blocks(text, "Inventory"):
            items += inventory_items(block)
        for sec in re.split(r"\n(?==)", text):
            m = re.match(r"=+\s*(.*?)\s*=+", sec)
            if m and ITEM_SECTIONS.match(m.group(1)):
                items += links(sec) + [w.strip() for w in WIKILINK.findall(sec)
                                       if not w.startswith(("File:", "Category:", "Image:"))]
    seen, out = set(), []
    for i in items:
        i = i.strip()
        if i and i[0].islower():
            i = i[0].upper() + i[1:]
        if i and i.lower() not in seen and i.lower() not in ("coins", "inventory"):
            seen.add(i.lower())
            out.append(i)
    return out


def quest_rewards(quest_items, untradeable):
    """Items linked in each quest's {{Quest rewards}} box that are quest items or untradeable (so not the
    diamonds, gold bars or runes some quests also hand out)."""
    pages, cont = [], {}
    while True:
        d = get({"action": "query", "list": "embeddedin", "eititle": "Template:Quest rewards", "eilimit": "500",
                 "einamespace": "0", **cont})
        pages += [m["title"] for m in d["query"]["embeddedin"]]
        if "continue" not in d:
            break
        cont = d["continue"]
    keep = {n.lower() for n in quest_items} | {n.lower() for n in untradeable}
    out = []
    for i in range(0, len(pages), 50):
        d = get({"action": "query", "prop": "revisions", "rvprop": "content", "rvslots": "main",
                 "titles": "|".join(pages[i:i + 50])})
        for page in d["query"]["pages"].values():
            text = page.get("revisions", [{}])[0].get("slots", {}).get("main", {}).get("*", "")
            for block in template_blocks(text, "Quest rewards"):
                m = re.search(r"\|\s*rewards\s*=(.*)", block, re.S)
                if not m:
                    continue
                for link in WIKILINK.findall(m.group(1)) + links(m.group(1)):
                    name = link.strip()
                    if name.lower() in keep and name not in out:
                        out.append(name)
    return sorted(out)


CLUE_LOG_TABS = ["Beginner Treasure Trails", "Easy Treasure Trails", "Medium Treasure Trails", "Hard Treasure Trails",
                 "Hard Treasure Trails (Rare)", "Elite Treasure Trails", "Elite Treasure Trails (Rare)",
                 "Master Treasure Trails", "Master Treasure Trails (Rare)", "Shared Treasure Trail Rewards"]


def clue_uniques():
    """Rewards only clues give, per tier: the collection log's Treasure Trails tabs."""
    out = []
    for tab in CLUE_LOG_TABS:
        html = get({"action": "parse", "text": "{{Collection log list|category=%s}}" % tab, "prop": "text",
                    "contentmodel": "wikitext"})["parse"]["text"]["*"]
        names = [n.replace("&#39;", "'").replace("&amp;", "&")
                 for n in dict.fromkeys(re.findall(r'<a href="/w/[^"]+" title="([^"]+)"', html))]
        names = [n for n in names if n not in CLUE_LOG_TABS and "Treasure Trails" not in n and "/" not in n]
        out.append((tab, names))
    return out


def stash_units():
    """S.T.A.S.H. units per clue tier: (tier, location, [items])."""
    text = wikitext("S.T.A.S.H.")
    out = []
    for tier in ["Beginner", "Easy", "Medium", "Hard", "Elite", "Master"]:
        start = text.find("==" + tier + "==")
        end = text.find("\n==", start + 5)
        for row in re.split(r"\n\|-", text[start:end])[1:]:
            loc = re.search(r'text\s*=\s*"([^"]+)"', row)
            items = links(row)
            if loc and items:
                out.append((tier, loc.group(1), items))
    return out


def stash_builds():
    """Per clue tier: the Construction level and materials to build its STASH units (the tier's {{Recipe}} box)."""
    text = wikitext("S.T.A.S.H.")
    out = []
    for tier in ["Beginner", "Easy", "Medium", "Hard", "Elite", "Master"]:
        start = text.find("==" + tier + "==")
        end = text.find("\n==", start + 5)
        block = text[start:end]
        level = re.search(r"\|\s*skill1lvl\s*=\s*(\d+)", block)
        mats = []
        for n in range(1, 6):
            name = re.search(r"\|\s*mat%dtxt\s*=\s*([^\n|]+)" % n, block) or re.search(r"\|\s*mat%d\s*=\s*([^\n|]+)" % n, block)
            qty = re.search(r"\|\s*mat%dquantity\s*=\s*(\d+)" % n, block)
            if name:
                mats.append(f"{qty.group(1) if qty else 1} {name.group(1).strip()}")
        if level:
            out.append((tier, level.group(1), mats))
    return out


def tool_stores():
    """POH workshop tool stores 1-5: the tools each one hands out (so the bank copies are optional)."""
    out = []
    for n in range(1, 6):
        text = wikitext(f"Tool store {n}")
        tools = [t.strip() for t in re.findall(r"\{\{DropsLineSkill\|name=([^|}]+)", text)]
        if tools:
            out.append((f"Tool store {n}", tools))
    return out


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    dst = os.path.join(here, "..", "src", "main", "resources", "com", "marvinight", "bankexpansion", "wiki_lists.txt")
    lists = {}
    with open(dst, "w") as f:
        f.write("# Generated by tools/wiki_lists.py from the Old School RuneScape Wiki (CC BY-NC-SA 3.0)\n")
        for key, cat in LISTS.items():
            lists[key] = members(cat)
            f.write(f"[list:{key}]\n" + "".join(n + "\n" for n in lists[key]))
            print("list", key, len(lists[key]), file=sys.stderr)
        light = [n for n in dict.fromkeys(links(wikitext("Weight-reducing clothing")))
                 if n not in ("Mark of Grace", "Slash weapon", "Light source")]
        f.write("[list:weight_reducing]\n" + "".join(n + "\n" for n in light))
        print("list weight_reducing", len(light), file=sys.stderr)
        rewards = quest_rewards(lists["quest_items"], lists["untradeable"])
        f.write("[list:quest_rewards]\n" + "".join(n + "\n" for n in rewards))
        print("list quest_rewards", len(rewards), file=sys.stderr)
        known_sets = {}
        for storage, page in STORAGE.items():
            sets = storage_sets(page)
            for _, name, items in sets:
                known_sets.setdefault(name, items)
            f.write(f"[sets:{storage}]\n")
            last = None
            for heading, name, items in sets:
                if heading != last:
                    f.write(f"## {heading}\n")
                    last = heading
                f.write(name + "|" + "|".join(items) + "\n")
            print("sets", storage, len(sets), file=sys.stderr)
        for tab, names in clue_uniques():
            f.write(f"[cluelog:{tab}]\n" + "".join(n + "\n" for n in names))
            print("cluelog", tab, len(names), file=sys.stderr)
        stash = stash_units()
        for tier in ["Beginner", "Easy", "Medium", "Hard", "Elite", "Master"]:
            f.write(f"[stash:{tier}]\n" + "".join(loc + "|" + "|".join(items) + "\n"
                                                for t, loc, items in stash if t == tier))
        print("stash units", len(stash), file=sys.stderr)
        for tier, level, mats in stash_builds():
            f.write(f"[stashbuild:{tier}]\n{level}|{';'.join(mats)}\n")
            print("stash build", tier, level, mats, file=sys.stderr)
        f.write("[sets:Tool store]\n" + "".join(name + "|" + "|".join(t) + "\n" for name, t in tool_stores()))
        skills = skill_data(set(lists["skilling_equipment"]), known_sets)
        for skill, lines in skills.items():
            f.write(f"[skill:{skill}]\n" + "".join(l + "\n" for l in lines))
        print("skills", {k: len(v) for k, v in skills.items()}, file=sys.stderr)
        by_skill = {}
        seen = set()
        for p in recipes():
            output = (p.get("output") or {}).get("name") if isinstance(p.get("output"), dict) else None
            mats = [m.get("name", "").strip() for m in p.get("materials") or [] if m.get("name")]
            skills = p.get("skills") or []
            if not output or not mats or not skills:
                continue
            skill = skills[0].get("name", "").strip().capitalize()
            try:
                level = int(re.sub(r"[^0-9]", "", str(skills[0].get("level", "0"))) or 0)
            except ValueError:
                level = 0
            facility = re.sub(r"\[\[([^|\]]*\|)?([^\]]*)\]\]", r"\2", str(p.get("facilities") or "")).strip()
            tools = [t.strip() for t in re.findall(r"\[\[([^|\]#]+)", str(p.get("tools") or ""))]
            key = (skill, output, tuple(mats))
            if key in seen:
                continue  # same recipe at another facility (e.g. Blast Furnace)
            seen.add(key)
            by_skill.setdefault(skill, []).append((level, facility, output, mats, tools))
        for skill, rows in sorted(by_skill.items()):
            rows.sort(key=lambda r: (r[0], r[2]))
            f.write(f"[recipes:{skill}]\n" + "".join(
                f"{lv}|{fac}|{out}|{';'.join(m)}|{';'.join(t)}\n" for lv, fac, out, m, t in rows))
        print("recipes", {k: len(v) for k, v in by_skill.items()}, file=sys.stderr)

        types = weapon_types()
        f.write("[weapontypes:all]\n" + "".join(f"{n}|{t}\n" for n, t in sorted(types.items())))
        print("weapon types", len(types), sorted(set(types.values())), file=sys.stderr)

        for skill, games in MINIGAMES.items():
            for game in games:
                found = minigame_items(game)
                f.write(f"[minigame:{skill}|{game}]\n" + "".join(i + "\n" for i in found))
                print("minigame", skill, game, len(found), file=sys.stderr)

        pages = bis_pages()
        n = 0
        for page in pages:
            try:
                setups = bis(page)
            except Exception as e:
                print("bis failed", page, e, file=sys.stderr)
                continue
            boss = page[:-len("/Strategies")] if page.endswith("/Strategies") else page
            for style, rows in setups:
                f.write(f"[bis:{boss}|{style}]\n" + "".join(f"{slot}|{rank}|{'|'.join(items)}\n" for slot, rank, items in rows))
                n += 1
        print("bis pages", len(pages), "setups", n, file=sys.stderr)


main()
