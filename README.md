# Bank Skilling - Recipes

Easily view items you can make with your current supplies.

**Best with [Banked Experience](https://runelite.net/plugin-hub/show/banked-experience):** install it from the Plugin
Hub, open its sidebar, and click **Link Banked XP** at the bottom of this plugin's tab bar. Your bank then shows the
skill you picked there, item by item from what you have to the final product, with the xp it's worth.

A tab bar beside the bank. Pick a tab and your bank shows those items in labelled bars and lined-up rows; pick it
again to go back to the normal bank. Nothing in your real bank is moved, and withdrawing works as normal.

## Highlights

- **Herblore** - every herb potion on the wiki, one row each: grimy, clean, unfinished, secondary, potion, plus
  potion upgrades (stamina, extended antifire, divine...). Missing items are shown faded (hover for the name). A small
  seed on a herb means you have its seeds; "Show seeds" gives them a column of their own. With "can make N" and a red "req lvl" when your level is too low.
- **Jewellery** - one row per piece: uncut gem, gem, made, strung, enchanted, with "can make" / "can enchant" and the
  Crafting and Magic levels you're missing.
- **Magic (enchant)** - every enchant spell you have something for, bolts and jewellery: item, runes, enchanted
  result.
- **Skill tabs** - outfit and tools on top, materials in tier rows (planks, logs, ores, bars, gems...), then
  materials and products. Fletching is grouped by stage: unfinished bows, arrows, bolts, then bows and ammo.
- **Calculator** - pick a skill to see what your banked materials are worth in xp, the level that gets you to, and what
  you're short of for a goal level. See below.
- **Minigames** - pick a minigame and see the OSRS Wiki's recommended gear and items for it, from your bank.
- **Sailing, Supplies, Teleports, POH storage, Clues (incl. clue-exclusive rewards and STASH emote items),
  Alchables, Placeholders** and more.
- Shared items (e.g. a secondary used by two potions) are shown in both rows.

## Settings

Every tab can be switched off, and every bar in a tab has its own **Show bar** switch. Steps of the Herblore and
Jewellery rows can be switched off too, and rows above your level can be hidden. Unlock rows with the lock button at
the bottom of the tab bar: hover a row to hide (x) or move it, or a bar title to hide (-) or move the whole bar. Your
arrangement is saved per tab; hidden rows are listed at the end of the tab, close together, each with a Show button.

## Works alongside other bank plugins

One view at a time: opening one of this plugin's tabs closes the open tag tab, and clicking a bank tab, a tag tab,
Search, potion storage or group storage closes this plugin's tab, so your other plugins work as usual. The tabs are
greyed out while potion storage is open: close it first.

## Seed vault, potion storage and house

Farming and Herblore also show what's in your seed vault, marked with a small vault door, as of the last time you
opened the vault. Herblore counts the potions in your potion storage too, finished and unfinished, marked with the
potion storage icon. The calculator counts the paste in Mastering Mixology's hopper, as of your last visit.
What's in your house's costume room is shown in the tabs too, faded and marked with a small house, as of the last time you looked in
each box: open the armour case, magic wardrobe, cape rack, toy box, fancy dress box and each treasure chest tier once.
Pets in your menagerie are marked the same way. So are the free tools of the tool stores in your workshop: turn
building mode on in your house, and the plugin looks once which ones you have.

Stored items are shown only: take them out where they're stored.

## Calculator

Pick a skill: each banked material gets a row, from what you have to the final product, with its xp.

- Clicking an item withdraws it, as everywhere in the bank.
- Each row has two buttons at its end. The eye leaves it out: it fades and leaves the total, until you
  click the eye again. "Hide all" at the top does that for every row, "Unhide all" counts them all again. The x moves the
  row to a list of hidden rows at the end, which brings it back.
- With rows unlocked (the lock button), the arrows on a bar move it. Each skill has its own order.
- What several materials turn into has one row of its own, with what's banked and what the others make: blessed bone shards,
  the pastes for Mastering Mixology (an estimate: the average of the orders you can get), molten glass and so on.
- **Herblore** starts with the pastes for Mastering Mixology ("Minimize" leaves only that bar, its xp still counts), then
  all herbs, then all unfinished potions: the ones you have, in potion storage too, and the ones your herbs would make.
  Beside each is a picture of everything it can become, paste first, with how many you have (potions in doses, bank and
  potion storage together): click one to pick it. "Supplies" at the end has what the rows take together, like vials. The
  button on the Herbs bar is for how you clean them.
- Cutting a bow and stringing it are separate choices: "Yew shortbow (u)" stops there, "Yew shortbow" goes on.
- The button beside a row lists the ways to use it, with the xp of each: other potions or bows, altars for bones, and
  **Vale Totems** for logs. Totems use the decoration you pick, banked ones first, and
  cut the rest from the logs; "Banked first" uses every kind you have. It assumes three right animals and no ent trail bonus.
- **Runecraft** covers every rune for rune, pure and daeyalt essence, the Ourania altar and tiaras from talismans.
  Combination runes, sunfire and aether runes only count when you pick them.
- **Magic** has a button for each kind of spell: enchanting jewellery and bolts and charging orbs count from the start, the
  rest (Superheat Item, Plank Make, tablets, High Alchemy...) once you switch it on. For alchemy, click the
  eye of each stack you want to use. Elemental runes your best staff or tome gives aren't asked for.
- **Gear** lists what helps for the skill, to take from your bank: outfits that give xp, with the total with and without
  them, and what the wiki suggests for the method you picked. Gear in your house is marked "house".
- **Giants' Foundry** is under Smithing: pick two metals and see how many swords your bars and gear make. Clicking its
  items withdraws them; with **Edit** on, a click chooses what to melt instead, until you click **Done**, close the bank or
  leave the tab.
- "Set a goal" shows the xp you're short, and how many more of each material would cover it.

Your choices are saved per account and skill. It doesn't need the Banked Experience plugin.

## Link Banked XP

The **Link Banked XP** button at the bottom of the tab bar shows the skill selected in the
[Banked Experience](https://runelite.net/plugin-hub/show/banked-experience) plugin's sidebar: one process row per item
it counts, from what you have to the final product (e.g. bale of flax, flax, linen yarn, bolt of linen), with "can
make" and the xp, and the skill's total banked xp on top. Change the skill there and the bank follows; items switched
off in its grid and activities picked there are followed too. The other tabs are unaffected. The plugin only looks at
Banked Experience's panel and saved choices; it never changes them or uses that plugin's code.

## Data

Item lists, recipes, minigame setups and outfits come from the
[Old School RuneScape Wiki](https://oldschool.runescape.wiki/) (CC BY-NC-SA 3.0), bundled with the plugin by
`tools/wiki_lists.py`. The plugin makes no network requests.

Activity data for the process rows (items, activities, xp, secondaries) comes from
[Banked Experience](https://github.com/TheStonedTurtle/banked-experience) by TheStonedTurtle (BSD 2-Clause), bundled
by `tools/banked_xp.py`.
