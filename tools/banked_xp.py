#!/usr/bin/env python3
"""Bundle Banked Experience's activity data (https://github.com/TheStonedTurtle/banked-experience, BSD 2-Clause,
(c) TheStonedTurtle) so the plugin can lay out the same process rows, xp and activity choices as that plugin's
sidebar, without depending on it at runtime.

Usage: tools/banked_xp.py <banked-experience checkout> <runelite-api jar>
Output: src/main/resources/com/marvinight/bankexpansion/banked_xp.txt
  item|NAME|itemId|Skill|Category                          (ExperienceItem, in Banked XP's order)
  activity|NAME|display name|level|xp|INPUT_ITEM|secondaries|outputId*qty|OtherSkill*level
      secondaries: "id*qty;id*qty" (empty if none); outputId*qty empty if none
      OtherSkill*level: a second skill the activity needs (ensouled heads: the reanimation spell's Magic level, from
      the OSRS Wiki), empty if none
"""
import json, os, re, subprocess, sys, tempfile, urllib.parse, urllib.request, zipfile

# Activities whose secondaries are a spell's runes: the spell's wiki page gives the Magic level it needs
SPELL_SECONDARIES = {"BASIC_REANIMATION": "Basic Reanimation", "ADEPT_REANIMATION": "Adept Reanimation",
                     "EXPERT_REANIMATION": "Expert Reanimation", "MASTER_REANIMATION": "Master Reanimation"}


def spell_level(page):
    url = "https://oldschool.runescape.wiki/api.php?" + urllib.parse.urlencode(
        {"action": "parse", "page": page, "prop": "wikitext", "format": "json"})
    req = urllib.request.Request(url, headers={"User-Agent": "bank-window-expansion-plugin-dev (build script)"})
    text = json.load(urllib.request.urlopen(req))["parse"]["wikitext"]["*"]
    return int(re.search(r"\|\s*level\s*=\s*(\d+)", text).group(1))


spell_levels = {sec: spell_level(page) for sec, page in SPELL_SECONDARIES.items()}

src, api_jar = sys.argv[1], sys.argv[2]
data = os.path.join(src, "src/main/java/thestonedturtle/bankedexperience/data")
here = os.path.dirname(os.path.abspath(__file__))
dst = os.path.join(here, "..", "src/main/resources/com/marvinight/bankexpansion/banked_xp.txt")

# gameval ItemID constants -> numeric ids, read from the compiled class (javap -constants)
with tempfile.TemporaryDirectory() as tmp:
    with zipfile.ZipFile(api_jar) as z:
        z.extract("net/runelite/api/gameval/ItemID.class", tmp)
    javap = os.path.join(os.environ.get("JAVA_HOME", ""), "bin", "javap") if os.environ.get("JAVA_HOME") else "javap"
    out = subprocess.run([javap, "-constants", "-classpath", tmp, "net.runelite.api.gameval.ItemID"],
                         capture_output=True, text=True, check=True).stdout
ids = {m.group(1): int(m.group(2)) for m in re.finditer(r"static final int (\w+) = (-?\d+);", out)}


def item_id(const):
    if const not in ids:
        raise KeyError("unknown ItemID." + const)
    return ids[const]


def enum_body(path):
    text = open(path).read()
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    start = text.index("{", text.index("enum "))
    end = text.index(";", start)  # end of the constant list
    return text[start + 1:end]


def split_constants(body):
    """NAME(args) entries at depth 0."""
    out, i = [], 0
    while True:
        m = re.compile(r"\s*,?\s*([A-Za-z_0-9]+)\s*\(").match(body, i)
        if not m:
            return out
        depth, j = 1, m.end()
        while depth:
            depth += {"(": 1, ")": -1}.get(body[j], 0)
            j += 1
        out.append((m.group(1), body[m.end():j - 1]))
        i = j


# Secondaries: NAME -> [(id, qty)]
secondaries = {}
for name, args in split_constants(enum_body(os.path.join(data, "Secondaries.java"))):
    items = []
    for kind, inner in re.findall(r"new (\w+)\(([^()]*)\)", args):
        consts = re.findall(r"ItemID\.(\w+)", inner)
        if kind == "ItemStack":
            qty = re.search(r",\s*(\d+)\s*$", inner)
            items.append((item_id(consts[0]), int(qty.group(1)) if qty else 1))
        elif kind == "Crushable":
            items.append((item_id(consts[-1]), 1))  # the crushed form (e.g. unicorn horn dust)
        elif kind == "ByDose":
            items.append((item_id(consts[0]), 1))
        # Degrime: runes for the spell, not a bank item to line up
    secondaries[name] = items

# Tanner fees Banked Experience leaves out (Al Kharid and Crafting Guild prices, OSRS Wiki), and a hide it doesn't have
TANNING = {"GREEN_DRAGONHIDE": 20, "BLUE_DRAGONHIDE": 20, "RED_DRAGONHIDE": 20, "BLACK_DRAGONHIDE": 20}
SNAKE_HIDES = [("SNAKE_HIDE", "VILLAGE_SNAKE_HIDE", 15), ("SWAMP_SNAKE_HIDE", "TEMPLETREK_SWAMP_SNAKE_HIDE", 20)]

lines = []
for name, args in split_constants(enum_body(os.path.join(data, "ExperienceItem.java"))):
    if name == "GREEN_DRAGONHIDE":
        lines += [f"item|{hide}|{item_id(const)}|Crafting|Leather" for hide, const, _ in SNAKE_HIDES]
    m = re.match(r"\s*ItemID\.(\w+)\s*,\s*Skill\.(\w+)\s*(?:,\s*\"([^\"]*)\")?", args)
    if m:
        lines.append(f"item|{name}|{item_id(m.group(1))}|{m.group(2).capitalize()}|{m.group(3) or ''}")

for name, args in split_constants(enum_body(os.path.join(data, "Activity.java"))):
    m = re.match(r"\s*[^,]+,\s*\"([^\"]*)\"\s*,\s*(\d+)\s*,\s*([\d.]+(?:\s*\*\s*[\d.]+)?)\s*,\s*(?:(?:true|false)\s*,\s*)?"
                 r"ExperienceItem\.(\w+)\s*,\s*(null|Secondaries\.\w+)\s*,\s*(.*)$", args, re.S)
    if not m:
        print("skipped activity", name, file=sys.stderr)
        continue
    display, level, xp, item, sec, output = m.groups()
    sec_items = secondaries.get(sec.split(".")[-1], []) if sec != "null" else []
    if name in TANNING and not sec_items:
        sec_items = [(item_id("COINS"), TANNING[name])]
    if name == "GREEN_DRAGONHIDE":
        lines += [f"activity|{hide}|Tan Snakeskin|1|0|{hide}|{item_id('COINS')}*{fee}|{item_id('VILLAGE_SNAKE_SKIN')}*1|"
                  for hide, _, fee in SNAKE_HIDES]
    xp = repr(round(eval(xp, {"__builtins__": {}}), 4))  # e.g. "116.5 * 0.5"
    out_m = re.search(r"ItemStack\(ItemID\.(\w+)\s*,\s*([\d.]+)\)", output)
    out_s = f"{item_id(out_m.group(1))}*{out_m.group(2)}" if out_m else ""
    if name == "AUTUMN_SQUIRK" and not out_s:
        out_s = f"{item_id('OSMAN_SQUIRK_J_AUTUMN')}*0.33333334"  # left out there: 3 sq'irks make a juice
    other = f"Magic*{spell_levels[sec.split('.')[-1]]}" if sec.split(".")[-1] in spell_levels else ""
    lines.append(f"activity|{name}|{display}|{level}|{xp}|{item}|"
                 + ";".join(f"{i}*{q}" for i, q in sec_items) + f"|{out_s}|{other}")

with open(dst, "w") as f:
    f.write("# Generated by tools/banked_xp.py from Banked Experience by TheStonedTurtle (BSD 2-Clause)\n")
    f.write("\n".join(lines) + "\n")
print("items", sum(l.startswith("item|") for l in lines), "activities", sum(l.startswith("activity|") for l in lines),
      file=sys.stderr)
