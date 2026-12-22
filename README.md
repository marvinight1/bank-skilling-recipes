# Bank Skilling - Recipes

Easily view items you can make with your current supplies.

A tab bar beside the bank. Pick a tab and your bank shows those items in labelled bars and lined-up rows; pick it
again to go back to the normal bank. Nothing in your real bank is moved, and withdrawing works as normal.

## Highlights

- **Herblore** - one row per potion: seed, grimy, clean, unfinished, secondary, potion. Missing items are shown faded
  with a red cross (hover for the name), with "can make N" and a red "req lvl" when your level is too low.
- **Jewellery** - one row per piece: uncut gem, gem, made, strung, enchanted, with "can make" / "can enchant" and the
  Crafting and Magic levels you're missing.
- **Skill tabs** - outfit and tools on top, materials in fixed tier rows (planks, logs, ores, bars, gems...), then
  materials and products.
- **Minigames** - pick a minigame and see the OSRS Wiki's recommended gear and items for it, from your bank.
- **Supplies, Teleports, POH storage, Clues, Placeholders** and more.
- Shared items (e.g. a secondary used by two potions) are shown in both rows.

## Settings

Every tab can be switched off, and every bar in a tab has its own switch. Steps of the Herblore and Jewellery rows can
be switched off too. With **Row edit buttons** on, hover a row to hide it or move it, or hover a bar title to move the
whole bar; your arrangement is saved per tab.

## Works alongside other bank plugins

The plugin doesn't use Bank Tags or change any other plugin's settings. Clicking a bank tab, a tag tab or Search
returns to the normal bank, where your other plugins work as usual.

## Follow Banked Experience

With **Follow Banked Experience** on, skill tabs show what the
[Banked Experience](https://runelite.net/plugin-hub/show/banked-experience) plugin counts: one process row per item,
from what you have to the final product (e.g. bale of flax, flax, linen yarn, bolt of linen), with "can make" and the
xp, and the skill's total banked xp on top. Items switched off in its grid and activities picked there are followed.
The plugin only reads those choices; it doesn't need Banked Experience installed or change its settings.

## Data

Item lists, recipes, minigame setups and outfits come from the
[Old School RuneScape Wiki](https://oldschool.runescape.wiki/) (CC BY-NC-SA 3.0), bundled with the plugin by
`tools/wiki_lists.py`. The plugin makes no network requests.

Activity data for the process rows (items, activities, xp, secondaries) comes from
[Banked Experience](https://github.com/TheStonedTurtle/banked-experience) by TheStonedTurtle (BSD 2-Clause), bundled
by `tools/banked_xp.py`.
