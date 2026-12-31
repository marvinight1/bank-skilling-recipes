package com.marvinight.bankexpansion;

import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.Comparator;
import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.EnumID;
import net.runelite.api.ScriptID;
import net.runelite.api.ChatMessageType;
import net.runelite.api.GameState;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.http.api.item.ItemPrice;
import net.runelite.client.game.ItemStats;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.input.MouseWheelListener;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.itemstats.Effect;
import net.runelite.client.plugins.itemstats.ItemStatChanges;
import net.runelite.client.plugins.itemstats.StatChange;
import net.runelite.client.plugins.itemstats.StatsChanges;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * A category bar beside the bank. Picking a category shows those bank items with an automatic layout: labelled bars
 * and lined-up rows (potions by dose, herbs by stage...). Display only: nothing in the real bank is moved, and
 * withdrawing works as normal.
 *
 * <p>Self-contained: it does not use Bank Tags or any other plugin. It answers the bank scripts' RuneLite callbacks
 * itself (filtered view, which also disables dragging) and places the items after other plugins have had their turn,
 * so bank layout plugins can't flatten it and it doesn't touch their settings.
 */
@Slf4j
@PluginDescriptor(
	name = "Bank Skilling - Recipes",
	description = "See what you can make from your bank: herblore, jewellery and skill process rows with can-make counts. " +
		"Pairs with the Banked Experience plugin: Link Banked XP shows its selected skill in your bank",
	tags = {"bank", "skilling", "recipes", "recipe", "banked experience", "banked xp", "banked", "experience", "xp",
		"calculator", "can make", "make", "process", "herblore", "potions", "herbs", "unfinished", "jewellery", "jewelry",
		"enchant", "crafting", "fletching", "cooking", "smithing", "construction", "sailing", "minigames", "supplies",
		"layout", "sort", "organize", "tabs"}
)
@PluginDependency(BankTagsPlugin.class) // to close the open tag tab; Bank Tags may be switched off
public class BankWindowExpansionPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ItemManager itemManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private BankWindowExpansionOverlay overlay;

	@Inject
	private BankWindowExpansionConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ItemStatChanges itemStatChanges;

	@Inject
	private BankTagsService bankTags;

	/** Banked Experience's config group: read only, to follow its choices (it doesn't need to be installed). */
	private static final String BANKED_XP_GROUP = "bankedexperience";

	/** The hidden-rows list at the end of a tab is expanded (collapsed again when you switch tab). */
	private boolean hiddenListOpen;

	/** Skill selected in Banked Experience's sidebar, as last read (null: panel not found). */
	@Getter
	private volatile String linkedSkill;
	private int linkPollTicks;

	/**
	 * Link Banked XP: about twice a second, read which skill Banked Experience's sidebar has selected and rebuild when it
	 * changes. Banked Experience doesn't save that choice, so it's read from its panel's skill dropdown, the way a screen
	 * reader would: looking only, never clicking or changing anything, and without using that plugin's code.
	 */
	private void followBankedXpSidebar()
	{
		if (active != Category.BANKED_XP || ++linkPollTicks % 30 != 0)
		{
			return;
		}
		javax.swing.SwingUtilities.invokeLater(() ->
		{
			String skill = readBankedXpSkill();
			if (skill != null && !skill.equals(linkedSkill))
			{
				linkedSkill = skill;
				clientThread.invokeLater(() ->
				{
					if (active == Category.BANKED_XP)
					{
						open(Category.BANKED_XP);
					}
				});
			}
		});
	}

	@Inject
	private net.runelite.client.plugins.PluginManager pluginManager;

	/**
	 * Null if the Banked Experience plugin is installed and on; otherwise the message to show. Looked up by its name
	 * in RuneLite's plugin list, so nothing depends on that plugin.
	 */
	private String bankedXpPluginState()
	{
		for (Plugin p : pluginManager.getPlugins())
		{
			PluginDescriptor d = p.getClass().getAnnotation(PluginDescriptor.class);
			if (d != null && "Banked Experience".equals(d.name()))
			{
				return pluginManager.isPluginEnabled(p) ? null
					: "Banked Experience is turned off: turn it on in the plugin list to use this";
			}
		}
		return "Needs the Banked Experience plugin: install it from the Plugin Hub to use this";
	}

	/** Banked Experience turned on/off (or installed) while the linked tab is open: refresh its message/rows. */
	@Subscribe
	public void onPluginChanged(net.runelite.client.events.PluginChanged event)
	{
		if (active == Category.BANKED_XP && event.getPlugin() != this)
		{
			clientThread.invokeLater(() ->
			{
				if (active == Category.BANKED_XP)
				{
					open(Category.BANKED_XP);
				}
			});
		}
	}

	/** Swing thread. The skill shown in Banked Experience's skill dropdown, or null if its panel isn't there. */
	private String readBankedXpSkill()
	{
		java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(client.getCanvas());
		return window == null ? null : findSkillDropdown(window);
	}

	private String findSkillDropdown(java.awt.Component c)
	{
		if (c instanceof javax.swing.JComboBox)
		{
			javax.swing.JComboBox<?> box = (javax.swing.JComboBox<?>) c;
			// Banked Experience's dropdown lists the skills it covers (Herblore, Crafting...): all must be skill names
			int skills = 0;
			for (int i = 0; i < box.getItemCount(); i++)
			{
				String text = rendered(box, box.getItemAt(i));
				if (text == null || BankedXpData.forSkill(text).isEmpty())
				{
					skills = -1;
					break;
				}
				skills++;
			}
			if (skills >= 5)
			{
				return rendered(box, box.getSelectedItem());
			}
		}
		if (c instanceof java.awt.Container)
		{
			for (java.awt.Component child : ((java.awt.Container) c).getComponents())
			{
				String found = findSkillDropdown(child);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	/** The text a dropdown shows for an entry (through its own renderer). */
	@SuppressWarnings("unchecked")
	private static String rendered(javax.swing.JComboBox<?> box, Object value)
	{
		if (value == null)
		{
			return null;
		}
		javax.swing.ListCellRenderer<Object> renderer = (javax.swing.ListCellRenderer<Object>) box.getRenderer();
		java.awt.Component shown = renderer.getListCellRendererComponent(new javax.swing.JList<>(), value, -1, false, false);
		String text = shown instanceof javax.swing.JLabel ? ((javax.swing.JLabel) shown).getText() : value.toString();
		return text == null ? null : text.trim();
	}

	@Provides
	BankWindowExpansionConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BankWindowExpansionConfig.class);
	}

	@Getter
	private volatile Category active;

	@Getter
	private volatile SectionBuilder.Result result;

	/** Layout position of each shown item id, including the placeholder/real twin of each (withdraw-all swaps them). */
	private volatile Map<Integer, Integer> positions = new HashMap<>();

	Integer positionOf(int itemId)
	{
		return positions.get(itemId);
	}

	/** Client thread. One of our tabs is open and in charge of the bank's items (not a tag tab another plugin just opened). */
	private boolean viewing()
	{
		return active != null && result != null && bankTags.getActiveTag() == null;
	}

	/** Tab whose pick list (bosses, minigames) is shown next to the side bar, or null. */
	@Getter
	private volatile Category pickerCategory;

	@Getter
	private volatile int pickerScroll;

	private final List<String> bosses = WikiLists.bosses();
	private final List<String> minigames = WikiLists.allMinigames();

	boolean isPickerOpen()
	{
		return pickerCategory != null;
	}

	/** Entries of the open pick list. */
	List<String> getBosses()
	{
		return pickerCategory == Category.CALCULATOR ? Calculator.skills() : pickerCategory == Category.MINIGAMES ? minigames : bosses;
	}

	private static String pickKey(Category c)
	{
		return c == Category.CALCULATOR ? CALC_SKILL : c == Category.MINIGAMES ? BankWindowExpansionConfig.MINIGAME_PICK : BankWindowExpansionConfig.BIS_BOSS;
	}

	private static boolean hasPicker(Category c)
	{
		return c == Category.BIS || c == Category.MINIGAMES || c == Category.CALCULATOR;
	}

	/** The pick of a picker tab ("" if none). */
	String selectedPick(Category c)
	{
		String v = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, pickKey(c));
		if (c == Category.CALCULATOR && v != null && !v.isEmpty() && Calculator.items(v).isEmpty())
		{
			return Calculator.skills().get(0); // a skill that isn't in the calculator any more
		}
		return v == null ? "" : v;
	}

	private boolean ours(java.awt.Point p)
	{
		if (!overlay.isBankShown() || client.isMenuOpen())
		{
			return false; // bank closed or a menu open: never take a click
		}
		return overlay.buttonAt(p) != null || overlay.inPanel(p) || overlay.moveAt(p) != null || overlay.hideAt(p) != null
			|| overlay.barMoveAt(p) != null || overlay.unhideAt(p) != null || overlay.hiddenHeaderAt(p)
			|| overlay.barHideAt(p) != null || overlay.starAt(p) != null || overlay.favButtonAt(p) != null
			|| overlay.resetAt(p) != null || overlay.emptyRowAt(p) != null
			|| overlay.calculatorAt(p) != null || overlay.seedsButtonAt(p);
	}

	// Whether the plugin took the last press (and so its release and click): a press the game took, e.g. on the
	// scrollbar or to turn the camera, always gets its release, wherever the mouse is let go
	private volatile boolean pressTaken;
	private volatile boolean clickTaken;

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			pressTaken = false;
			if (overlay.isBankShown() && !client.isMenuOpen() && javax.swing.SwingUtilities.isRightMouseButton(e)
				&& overlay.inPanel(e.getPoint()) && overlay.buttonAt(e.getPoint()) != Category.FAVOURITES)
			{
				e.consume(); // the panel has no menu of its own (but Favourites): the game's would offer "Walk here"
				pressTaken = true;
				return e;
			}
			if (overlay.isBankShown() && !client.isMenuOpen() && active == Category.CALCULATOR && !javax.swing.SwingUtilities.isMiddleMouseButton(e)
				&& overlay.calculatorEditingAt(e.getPoint()) && !javax.swing.SwingUtilities.isLeftMouseButton(e))
			{
				e.consume(); // no "Withdraw-All" from the game's menu while editing
				pressTaken = true;
				return e;
			}
			if (!overlay.isBankShown() || client.isMenuOpen() || !javax.swing.SwingUtilities.isLeftMouseButton(e))
			{
				// Bank closed, a right-click menu open, or not the left button (middle: camera, right: menus):
				// the game's. (Right-click on Favourites opens the game's menu with the plugin's options in it.)
				return e;
			}
			handlePress(e);
			pressTaken = e.isConsumed(); // only then is the matching release the plugin's too
			return e;
		}

		private void handlePress(MouseEvent e)
		{
			Category c = overlay.buttonAt(e.getPoint());
			String boss = overlay.bossAt(e.getPoint());
			int[] move = overlay.moveAt(e.getPoint());
			String hide = overlay.hideAt(e.getPoint());
			int[] barMove = overlay.barMoveAt(e.getPoint());
			String unhide = overlay.unhideAt(e.getPoint());
			String barHide = overlay.barHideAt(e.getPoint());
			String star = overlay.starAt(e.getPoint());
			Integer favSection = overlay.favButtonAt(e.getPoint()); // Favourites: >= 0 rename, < -1 delete, -1 add
			String reset = overlay.resetAt(e.getPoint());
			int[] emptyRow = overlay.emptyRowAt(e.getPoint());
			String calculator = overlay.calculatorAt(e.getPoint());
			if (overlay.seedsButtonAt(e.getPoint()))
			{
				e.consume();
				clientThread.invokeLater(() -> configManager.setConfiguration(BankWindowExpansionConfig.GROUP, HERB_SEEDS,
					!config.colHerbloreSeeds())); // (the tab follows the setting)
				return;
			}
			if (potionStorageOpen && (c != null || boss != null))
			{
				e.consume(); // greyed out until you close potion storage
			}
			else if (emptyRow != null)
			{
				e.consume();
				clientThread.invokeLater(() ->
				{
					if (emptyRow[2] > 0)
					{
						List<SectionBuilder.FavSection> layout = favLayout();
						if (emptyRow[0] < layout.size())
						{
							shiftDown(layout.get(emptyRow[0]), emptyRow[1]); // a blank row where this one was
							saveFavLayout(layout);
						}
					}
					else
					{
						removeFavRow(emptyRow[0], emptyRow[1]);
					}
				});
			}
			else if (reset != null)
			{
				e.consume();
				clientThread.invokeLater(() -> resetListBar(reset));
			}
			else if (star != null)
			{
				e.consume();
				clientThread.invokeLater(() -> toggleFavourite(star));
			}
			else if (calculator != null && barMove == null && active == Category.CALCULATOR)
			{
				e.consume(); // the game never sees this press, so nothing is withdrawn
				clientThread.invokeLater(() -> calculatorAction(calculator));
			}
			else if (favSection != null)
			{
				e.consume();
				int fs = favSection;
				clientThread.invokeLater(() ->
				{
					if (fs == -1)
					{
						nameSection(-1);
					}
					else if (fs >= 0)
					{
						nameSection(fs);
					}
					else
					{
						deleteSection(-fs - 2);
					}
				});
			}
			else if (barMove != null && active == Category.FAVOURITES)
			{
				e.consume();
				SectionBuilder.Result r = result;
				Integer section = r == null ? null : r.favHeader.get(barMove[0]);
				if (section != null)
				{
					clientThread.invokeLater(() -> moveSection(section, barMove[1]));
				}
			}
			else if (favDragStart(e.getPoint()))
			{
				e.consume(); // picked up a Favourites item or starred row: no withdraw while editing
			}
			else if (barHide != null)
			{
				e.consume();
				clientThread.invokeLater(() -> hideRecipe(barHide)); // only this bar; the tab's hidden list shows it back
			}
			else if (overlay.hiddenHeaderAt(e.getPoint()))
			{
				e.consume();
				clientThread.invokeLater(() ->
				{
					hiddenListOpen = !hiddenListOpen;
					if (active != null)
					{
						open(active);
					}
				});
			}
			else if (overlay.lockAt(e.getPoint()))
			{
				e.consume();
				configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "editRows", !config.editRows());
			}
			else if (unhide != null)
			{
				e.consume();
				clientThread.invokeLater(() -> unhideRecipe(unhide));
			}
			else if (barMove != null)
			{
				e.consume();
				clientThread.invokeLater(() -> moveBar(barMove[0], barMove[1]));
			}
			else if (hide != null)
			{
				e.consume();
				clientThread.invokeLater(() -> hideRecipe(hide));
			}
			else if (move != null)
			{
				e.consume();
				clientThread.invokeLater(() -> moveRow(move[0], move[1]));
			}
			else if (c != null && config.editRows() && !javax.swing.SwingUtilities.isRightMouseButton(e))
			{
				e.consume(); // rows unlocked: let go on another tab of its group to move it, on itself to open it
				tabDrag = c;
			}
			else if (c != null)
			{
				e.consume();
				clientThread.invokeLater(() -> click(c));
			}
			else if (boss != null)
			{
				e.consume();
				clientThread.invokeLater(() -> pickBoss(boss));
			}
			else if (overlay.inPanel(e.getPoint()))
			{
				e.consume(); // near miss on the panel: don't let it walk away and close the bank
			}
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			boolean took = pressTaken;
			pressTaken = false;
			clickTaken = took;
			Category draggingTab = tabDrag;
			if (draggingTab != null)
			{
				tabDrag = null;
				e.consume();
				Category on = overlay.buttonAt(e.getPoint());
				if (on == draggingTab)
				{
					clientThread.invokeLater(() -> click(draggingTab)); // just a click
				}
				else if (on != null)
				{
					clientThread.invokeLater(() -> moveTab(draggingTab, on));
				}
				return e;
			}
			String dragging = favDragKey;
			Category onTab = dragging != null ? overlay.buttonAt(e.getPoint()) : null;
			if (dragging != null && onTab != null)
			{
				// Dropped on a tab's button: Favourites stars it, another tab gets a copy
				Category fromTab = active;
				int fp = favDragFrom;
				favDragKey = null;
				favDragFrom = -1;
				favDragItemId = -1;
				e.consume();
				String name = dragging.startsWith(SectionBuilder.FAV_ITEM) ? dragging.substring(SectionBuilder.FAV_ITEM.length()) : dragging;
				clientThread.invokeLater(() -> addToTab(name, fp >= 0 ? fp : null, fromTab, onTab));
				return e;
			}
			if (dragging != null)
			{
				int from = favDragFrom;
				Integer to = overlay.spotAt(e.getPoint());
				favDragKey = null;
				favDragFrom = -1;
				favDragItemId = -1;
				e.consume();
				if (to != null)
				{
					clientThread.invokeLater(() ->
					{
						if (active == Category.FAVOURITES)
						{
							dropFav(dragging, from, to);
						}
						else if (result != null && result.listItemAt.containsKey(from))
						{
							dropListItem(dragging, from, to); // only items of plain list bars move within a tab
						}
					});
				}
				return e;
			}
			// A bank item dragged onto the Favourites button: star it. The release goes on to the game, which ends the
			// drag as one dropped outside the bank (nothing in the bank moves).
			// The game's own drag of a bank item, let go: on a tab's button it moves there (or stars it, Favourites);
			// in a plugin tab with rows unlocked it's rearranged where it's dropped. The release still goes to the game,
			// which puts the item back (the plugin's views are like a search: the real bank never changes).
			Widget dragged = overlay.isBankShown() ? client.getDraggedWidget() : null;
			if (dragged != null && dragged.getItemId() > 0)
			{
				int itemId = dragged.getItemId();
				Category dropTab = overlay.buttonAt(e.getPoint());
				Category fromTab = active;
				SectionBuilder.Result r = result;
				Integer from = r == null ? null : positions.get(itemId);
				if (from != null)
				{
					from = realSpot(itemId, from);
				}
				Integer fromPos = from;
				if (dropTab != null)
				{
					clientThread.invokeLater(() -> addToTab(itemName(itemId), fromPos, fromTab, dropTab));
				}
				else if (fromTab != null && r != null && fromPos != null && config.editRows())
				{
					Integer to = overlay.spotAt(e.getPoint());
					if (to != null)
					{
						clientThread.invokeLater(() ->
						{
							if (fromTab == Category.FAVOURITES)
							{
								String key = r.favItemAt.containsKey(fromPos) ? r.favItemAt.get(fromPos) : r.favRowAt.get(fromPos);
								if (key != null)
								{
									dropFav(key, fromPos, to);
								}
							}
							else if (r.listItemAt.containsKey(fromPos))
							{
								dropListItem(SectionBuilder.FAV_ITEM + r.listItemAt.get(fromPos)[1], fromPos, to);
							}
						});
					}
				}
				return e;
			}
			if (took)
			{
				e.consume(); // the plugin took the press, so this release too (never one the game is waiting for)
			}
			return e;
		}

		@Override
		public MouseEvent mouseDragged(MouseEvent e)
		{
			if (favDragKey != null)
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (clickTaken)
			{
				e.consume();
			}
			clickTaken = false;
			return e;
		}
	};

	private final MouseWheelListener wheel = e ->
	{
		if (!overlay.isBankShown() || client.isMenuOpen())
		{
			return e;
		}
		if (pickerCategory != null && overlay.inPicker(e.getPoint()))
		{
			int max = Math.max(0, getBosses().size() - overlay.visibleBossRows());
			pickerScroll = Math.max(0, Math.min(max, pickerScroll + e.getWheelRotation() * 3));
			e.consume();
		}
		else if (overlay.inPanel(e.getPoint()))
		{
			e.consume(); // don't zoom the camera from the panel
		}
		return e;
	};

	/** Client thread. Boss BiS and Minigames open their pick list; other tabs toggle as usual. */
	private void click(Category c)
	{
		if (hasPicker(c))
		{
			boolean opening = pickerCategory != c;
			pickerCategory = opening ? c : null;
			pickerScroll = 0;
			if (opening && !selectedPick(c).isEmpty() && active != c)
			{
				open(c);
			}
			return;
		}
		pickerCategory = null;
		toggle(c);
	}

	// --------------------------------------------------------------------------------------------------- calculator

	private static final String HERB_SEEDS = "col_herblore_seeds";
	private static final String CALC_SKILL = "calculatorSkill";
	private static final String CALC_OFF = "calculatorOff_"; // + skill: items left out in update 6, see crossLeftOut
	private static final String CALC_METHOD = "calculatorMethods_"; // + skill: ITEM=METHOD, comma separated
	private static final String CALC_GOAL = "calculatorGoal_"; // + skill: the goal level

	private static final String CALC_CROSSED = "calculatorHidden_"; // + skill: crossed out rows (ITEM+ITEM), comma separated
	private static final String CALC_HIDDEN = "calculatorRemoved_"; // + skill: rows in the hidden list, the same way

	private static final String CALC_FOUNDRY = "calculatorFoundry"; // see Foundry.Settings

	private static final String CALC_MIXOLOGY = "calculatorMixology"; // "small": only the bar of the pastes
	private static final String CALC_GEAR = "calculatorGear_"; // + skill: "off" to work it out without gear

	private static final String CALC_SPELLS = "calculatorSpells"; // Magic: the kinds of spells that count, comma separated; "-" for none
	private static final String CALC_ALCH = "calculatorAlch"; // Magic: item ids of the stacks to alch, comma separated

	private boolean calculatorEditing; // Giants' Foundry is being edited; off again when you leave it or the bank closes
	private boolean calculatorHiddenOpen; // the hidden list is open
	private final Set<Integer> calculatorHad = new HashSet<>(); // the materials shown since the tab was opened: their rows stay
	private boolean bankChanged; // the bank (or what you wear or carry) changed since the calculator was built
	private String calculatorOpen; // the first material of the row whose list of methods is open: until its button is clicked again, or another's

	/** Client thread. Your saved choices for a skill (per account), and your xp in it. */
	private Calculator.Settings calculatorSettings(String skill)
	{
		Calculator.Settings out = new Calculator.Settings();
		out.editing = calculatorEditing;
		out.open = calculatorOpen;
		out.had.addAll(calculatorHad);
		out.hiddenOpen = calculatorHiddenOpen;
		out.foundry = Foundry.Settings.load(calculatorSaved(CALC_FOUNDRY));
		String spells = calculatorSaved(CALC_SPELLS);
		if (!spells.isEmpty())
		{
			out.spells.clear();
			out.spells.addAll(net.runelite.client.util.Text.fromCSV(spells));
		}
		out.mixologySmall = calculatorSaved(CALC_MIXOLOGY).equals("small");
		out.gearOff = calculatorSaved(CALC_GEAR + skill).equals("off");
		out.gear.putAll(gearElsewhere());
		out.hopper.putAll(mixologyHopper());
		out.hidden.addAll(net.runelite.client.util.Text.fromCSV(calculatorSaved(CALC_HIDDEN + skill)));
		out.crossed.addAll(net.runelite.client.util.Text.fromCSV(calculatorSaved(CALC_CROSSED + skill)));
		String leftOut = calculatorSaved(CALC_OFF + skill);
		if (!leftOut.isEmpty())
		{
			Calculator.crossLeftOut(net.runelite.client.util.Text.fromCSV(leftOut), out.crossed);
			calculatorSave(CALC_OFF + skill, "");
			calculatorSave(CALC_CROSSED + skill, net.runelite.client.util.Text.toCSV(out.crossed));
		}
		net.runelite.client.util.Text.fromCSV(calculatorSaved(CALC_ALCH)).forEach(id -> out.alch.add(Integer.parseInt(id)));
		for (String entry : net.runelite.client.util.Text.fromCSV(calculatorSaved(CALC_METHOD + skill)))
		{
			String[] p = entry.split("=", 2);
			if (p.length == 2)
			{
				out.method.put(p[0], p[1]);
			}
		}
		try
		{
			out.goal = Integer.parseInt(calculatorSaved(CALC_GOAL + skill));
		}
		catch (NumberFormatException e)
		{
			out.goal = 0; // none set
		}
		for (net.runelite.api.Skill s : net.runelite.api.Skill.values())
		{
			if (s.getName().equals(skill))
			{
				out.xp = client.getSkillExperience(s);
			}
		}
		return out;
	}

	/** Client thread. The calculator's gear you wear, carry or keep in your house (as of your last look there). */
	private Map<Integer, String> gearElsewhere()
	{
		Set<Integer> gear = Gear.ids();
		Map<Integer, String> out = new HashMap<>();
		try
		{
			net.runelite.api.EnumComposition boxes = client.getEnum(COSTUME_BOXES);
			for (int box : boxes.getKeys())
			{
				Storage.decode(configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, HOUSE + box)).keySet()
					.stream().filter(gear::contains).forEach(id -> out.put(id, Gear.HOUSE + boxes.getStringValue(box)));
			}
		}
		catch (RuntimeException e)
		{
			log.warn("Couldn't read what's in the house; the calculator leaves it out", e);
		}
		for (int container : new int[]{InventoryID.INV, InventoryID.WORN})
		{
			ItemContainer items = client.getItemContainer(container);
			for (Item it : items == null ? new Item[0] : items.getItems())
			{
				if (gear.contains(it.getId()))
				{
					out.put(it.getId(), container == InventoryID.WORN ? "worn" : "carried");
				}
			}
		}
		return out;
	}

	private void saveAlch(Calculator.Settings settings)
	{
		calculatorSave(CALC_ALCH, settings.alch.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
	}

	private String calculatorSaved(String key)
	{
		String v = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, key);
		return v == null ? "" : v;
	}

	private void calculatorSave(String key, String value)
	{
		if (value.isEmpty())
		{
			configManager.unsetRSProfileConfiguration(BankWindowExpansionConfig.GROUP, key);
		}
		else
		{
			configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, key, value);
		}
	}

	/** Client thread. A click in the calculator: "alch|ITEM ID", "open|ITEM", "use|ITEM|METHOD", "cross|ROW",
	 * "hideall|ROW|ROW", "unhideall" (all crossed out), "hide|ROW", "show|ROW", "showall", "hidden" (the hidden list),
	 * "edit", "none", "goal", "gear" (on or off), "spell|KIND", "foundry|..." (see Foundry.Settings.change) or "reset". */
	void calculatorAction(String action)
	{
		String skill = selectedPick(Category.CALCULATOR);
		if (active != Category.CALCULATOR || skill.isEmpty())
		{
			return;
		}
		String[] p = action.split("\\|");
		Calculator.Settings now = calculatorSettings(skill);
		// The row you're busy with stays where it is on the screen, whatever comes or goes above it
		String busy = p[0].equals("open") || p[0].equals("use") && calculatorOpen == null ? p[1] : calculatorOpen;
		Integer rowBefore = result == null || result.calculator == null ? null : result.calculator.rowOf(busy);
		Widget grid = client.getWidget(InterfaceID.Bankmain.ITEMS);
		int scrollBefore = grid == null ? 0 : grid.getScrollY();
		switch (p[0])
		{
			case "edit":
				calculatorEditing = !calculatorEditing;
				break;
			case "foundry":
				if (p[1].equals("on"))
				{
					calculatorEditing = false;
				}
				now.foundry.change(p);
				calculatorSave(CALC_FOUNDRY, now.foundry.save());
				break;
			case "spell":
				if (!now.spells.remove(p[1]))
				{
					now.spells.add(p[1]);
				}
				now.spells.remove("-");
				calculatorSave(CALC_SPELLS, now.spells.isEmpty() ? "-" : net.runelite.client.util.Text.toCSV(now.spells));
				break;
			case "gear":
				calculatorSave(CALC_GEAR + skill, now.gearOff ? "" : "off");
				break;
			case "mixology":
				calculatorSave(CALC_MIXOLOGY, now.mixologySmall ? "" : "small");
				break;
			case "alch":
				if (!now.alch.remove(Integer.valueOf(p[1])))
				{
					now.alch.add(Integer.valueOf(p[1]));
				}
				saveAlch(now);
				break;
			case "open":
				calculatorOpen = p[1].equals(calculatorOpen) ? null : p[1];
				break;
			case "clean":
			case "use":
				if (p[0].equals("clean"))
				{
					Calculator.clean(p[1], now.method);
				}
				for (int i = 1; p[0].equals("use") && i + 1 < p.length; i += 2) // (a herb, and the unfinished potion it becomes)
				{
					Calculator.use(skill, p[i], p[i + 1], now.method);
				}
				List<String> methods = new ArrayList<>();
				now.method.forEach((item, method) -> methods.add(item + "=" + method));
				calculatorSave(CALC_METHOD + skill, net.runelite.client.util.Text.toCSV(methods));
				break;
			case "reset":
				calculatorSave(CALC_ALCH, skill.equals("Magic") ? "" : calculatorSaved(CALC_ALCH));
				calculatorSave(CALC_METHOD + skill, "");
				calculatorSave(CALC_CROSSED + skill, "");
				break;
			case "cross":
				Calculator.cross(p[1], now.crossed);
				calculatorSave(CALC_CROSSED + skill, net.runelite.client.util.Text.toCSV(now.crossed));
				break;
			case "hide":
				now.hidden.add(p[1]);
				calculatorSave(CALC_HIDDEN + skill, net.runelite.client.util.Text.toCSV(now.hidden));
				if (java.util.Arrays.asList(p[1].split("\\+")).contains(calculatorOpen))
				{
					calculatorOpen = null;
				}
				break;
			case "show":
				now.hidden.remove(p[1]);
				calculatorSave(CALC_HIDDEN + skill, net.runelite.client.util.Text.toCSV(now.hidden));
				break;
			case "showall":
				calculatorSave(CALC_HIDDEN + skill, "");
				calculatorHiddenOpen = false;
				break;
			case "hidden":
				calculatorHiddenOpen = !calculatorHiddenOpen;
				break;
			case "hideall":
				now.crossed.addAll(java.util.Arrays.asList(p).subList(1, p.length));
				if (skill.equals("Magic"))
				{
					now.alch.clear();
					saveAlch(now);
				}
				calculatorSave(CALC_CROSSED + skill, net.runelite.client.util.Text.toCSV(now.crossed));
				break;
			case "unhideall":
				calculatorSave(CALC_CROSSED + skill, "");
				break;
			case "goal":
				askGoal(skill, now.goal);
				return;
			default:
				return;
		}
		stay = rowBefore == null || grid == null ? null : new Stay(busy, rowBefore, scrollBefore, grid.getHeight(), false);
		calculatorHad.clear(); // a choice can empty a row for good (shards nothing makes any more)
		open(Category.CALCULATOR);
		if (stay != null && grid.getScrollY() != stay.scroll)
		{
			scrollBank(stay.scroll);
		}
		stay = null;
	}

	/** Client thread. Builds the open tab again; in the calculator, the first row in sight stays where it is on the screen. */
	private void refresh()
	{
		Widget grid = client.getWidget(InterfaceID.Bankmain.ITEMS);
		CalculatorView view = result == null ? null : result.calculator;
		int scroll = grid == null ? 0 : grid.getScrollY();
		String first = view == null || scroll == 0 ? null : view.materialFrom((scroll + ITEM_H - 1) / ITEM_H);
		stay = first == null ? null : new Stay(first, view.materialRow(first), scroll, grid.getHeight(), true);
		open(active);
		if (stay != null && grid.getScrollY() != stay.scroll)
		{
			scrollBank(stay.scroll);
		}
		stay = null;
	}

	/** A row of the calculator that stays where it is on the screen while the tab is built again. */
	private static final class Stay
	{
		final String item;
		final int row; // before
		final int view; // how high the visible part is
		final boolean material; // found by its eye, not by its method button
		int scroll;

		Stay(String item, int row, int scroll, int view, boolean material)
		{
			this.material = material;
			this.item = item;
			this.row = row;
			this.scroll = scroll;
			this.view = view;
		}
	}

	private Stay stay;
	private int calculatorHeight; // the tab doesn't get shorter while a list is open: at its end the bank would scroll back

	private void scrollBank(int y)
	{
		client.setVarcIntValue(net.runelite.api.gameval.VarClientID.BANK_SCROLLPOS, y); // where the bank puts it when it's built again
		client.runScript(ScriptID.UPDATE_SCROLLBAR, InterfaceID.Bankmain.SCROLLBAR, InterfaceID.Bankmain.ITEMS, y);
	}

	/** Client thread. Asks for the goal level in the chat box; empty takes the goal away. */
	private void askGoal(String skill, int goal)
	{
		chatboxPanelManager.openTextInput("Goal level for " + skill + " (empty: no goal)")
			.value(goal > 1 ? String.valueOf(goal) : "")
			.addCharValidator(c -> c >= '0' && c <= '9')
			.onDone((java.util.function.Consumer<String>) typed -> clientThread.invokeLater(() ->
			{
				String t = typed == null ? "" : typed.trim();
				int level = t.isEmpty() || t.length() > 3 ? 0 : Integer.parseInt(t);
				if (!t.isEmpty() && level < 2)
				{
					return; // not a level: leave the goal as it was
				}
				calculatorSave(CALC_GOAL + skill, level == 0 ? "" : String.valueOf(Math.min(level, net.runelite.api.Experience.MAX_VIRT_LEVEL)));
				if (active == Category.CALCULATOR)
				{
					open(Category.CALCULATOR);
				}
			}))
			.build();
	}

	/** Client thread. */
	private void pickBoss(String pick)
	{
		Category c = pickerCategory;
		if (c == null)
		{
			return;
		}
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, pickKey(c), pick);
		pickerCategory = null;
		calculatorEditing = false;
		calculatorOpen = null;
		calculatorHad.clear();
		open(c);
	}

	/**
	 * Client thread. Moves a sortable row (Supplies: a potion) up (-1) or down (+1) within its bar and remembers
	 * the order in the config.
	 */
	private void moveRow(int row, int dir)
	{
		SectionBuilder.Result r = result;
		if (r == null || active == null)
		{
			return;
		}
		String key = r.sortKeys.get(row);
		if (key == null)
		{
			return;
		}
		// The bar's sortable rows, in shown order
		List<String> group = new ArrayList<>();
		int header = -1;
		for (SectionBuilder.Header h : r.headers)
		{
			if (h.row < row)
			{
				header = Math.max(header, h.row);
			}
		}
		for (int i = header + 1; ; i++)
		{
			final int rowIndex = i;
			if (r.headers.stream().anyMatch(h -> h.row == rowIndex) || i * SectionBuilder.COLUMNS >= r.layout.length)
			{
				break;
			}
			String k = r.sortKeys.get(i);
			if (k != null)
			{
				group.add(k);
			}
		}
		int at = group.indexOf(key);
		int to = at + dir;
		if (at < 0 || to < 0 || to >= group.size())
		{
			return;
		}
		group.set(at, group.get(to));
		group.set(to, key);
		List<String> order = new ArrayList<>(rowOrder(active));
		order.removeAll(group);
		order.addAll(group);
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "order_" + active.tag(), String.join("|", order));
		open(active);
	}

	/** Config key of a tab's own "Hidden rows" list. */
	static String hiddenRowsKey(Category c)
	{
		return "hiddenRows_" + c.name().toLowerCase();
	}

	private List<String> hiddenRows(Category c)
	{
		String v = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(c));
		List<String> lines = new ArrayList<>(java.util.Arrays.asList(v == null ? new String[0] : v.split("\\R")));
		lines.removeIf(String::isBlank);
		return lines;
	}

	// ------------------------------------------------------------------------------------------------ Favourites

	private static final String FAV_LAYOUT = "favLayout"; // per account
	private static final String FAV_UNSORTED = "Unsorted";

	/**
	 * The Favourites layout, saved per account as lines: "S|name" (or "U|name" for Unsorted) starts a section,
	 * "I|slot|item name" and "R|row|TAB|row name" are its items and starred rows. Stars from before sections existed
	 * (the old "favourites" list) become "Recipes - tab" and "Items" sections once.
	 */
	private List<SectionBuilder.FavSection> favLayout()
	{
		List<SectionBuilder.FavSection> out = new ArrayList<>();
		String v = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, FAV_LAYOUT);
		if (v == null)
		{
			String old = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, "favourites");
			if (old != null && !old.isBlank())
			{
				Map<String, SectionBuilder.FavSection> byTab = new java.util.LinkedHashMap<>();
				SectionBuilder.FavSection itemsSec = new SectionBuilder.FavSection("Items");
				for (String key : old.split("\\R"))
				{
					if (key.startsWith(SectionBuilder.FAV_ROW))
					{
						String tab = key.substring(2).split("\\|", 2)[0];
						String label;
						try
						{
							label = Category.valueOf(tab).label;
						}
						catch (IllegalArgumentException e)
						{
							continue;
						}
						SectionBuilder.FavSection sec = byTab.computeIfAbsent(tab, t -> new SectionBuilder.FavSection("Recipes - " + label));
						sec.rows.put(sec.rows.size(), key);
					}
					else if (key.startsWith(SectionBuilder.FAV_ITEM))
					{
						itemsSec.items.put(itemsSec.items.size(), key.substring(2));
					}
				}
				out.addAll(byTab.values());
				if (!itemsSec.items.isEmpty())
				{
					out.add(itemsSec);
				}
				saveFavLayout(out);
				configManager.unsetConfiguration(BankWindowExpansionConfig.GROUP, "favourites");
			}
			return out;
		}
		return parseFavLayout(v);
	}

	/** The saved layout text as sections (the same text "Copy Favourites layout" shares). */
	private static List<SectionBuilder.FavSection> parseFavLayout(String v)
	{
		List<SectionBuilder.FavSection> out = new ArrayList<>();
		SectionBuilder.FavSection sec = null;
		for (String line : movedBolts(v).split("\\R"))
		{
			String[] p = line.split("\\|", 3);
			try
			{
				if ((p[0].equals("S") || p[0].equals("U")) && p.length >= 2)
				{
					sec = new SectionBuilder.FavSection(line.substring(2));
					sec.unsorted = p[0].equals("U");
					out.add(sec);
				}
				else if (sec != null && p[0].equals("B") && p.length == 3) // (before blocks) a live starred bar
				{
					sec.bar = SectionBuilder.FAV_BAR + p[1] + "|" + p[2];
				}
				else if (sec != null && p[0].equals("O") && p.length == 3) // made from starring this bar
				{
					sec.origin = SectionBuilder.FAV_BAR + p[1] + "|" + p[2];
				}
				else if (sec != null && p[0].equals("I") && p.length == 3)
				{
					sec.items.put(Integer.parseInt(p[1]), p[2]);
				}
				else if (sec != null && p[0].equals("R") && p.length == 3) // before rows could share a line: a row number
				{
					sec.rows.put(Integer.parseInt(p[1]) * SectionBuilder.COLUMNS, SectionBuilder.FAV_ROW + p[2]);
				}
				else if (sec != null && p[0].equals("Q") && p.length == 3) // a starred row at a slot
				{
					sec.rows.put(Integer.parseInt(p[1]), SectionBuilder.FAV_ROW + p[2]);
				}
			}
			catch (NumberFormatException e)
			{
				// skip a broken line
			}
		}
		return out;
	}

	private void saveFavLayout(List<SectionBuilder.FavSection> layout)
	{
		configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, FAV_LAYOUT, favLayoutText(layout));
	}

	private static final String FAV_SHARE_HEADER = "Bank Skilling - Recipes: Favourites layout";

	private static String favLayoutText(List<SectionBuilder.FavSection> layout)
	{
		layout.removeIf(sec -> sec.unsorted && sec.items.isEmpty() && sec.rows.isEmpty()); // Unsorted only when used
		List<String> lines = new ArrayList<>();
		for (SectionBuilder.FavSection sec : layout)
		{
			lines.add((sec.unsorted ? "U|" : "S|") + sec.name.replace("\n", " "));
			if (sec.bar != null)
			{
				lines.add(sec.bar);
			}
			if (sec.origin != null)
			{
				lines.add("O|" + sec.origin.substring(SectionBuilder.FAV_BAR.length()));
			}
			sec.rows.forEach((slot, key) -> lines.add("Q|" + slot + "|" + key.substring(SectionBuilder.FAV_ROW.length())));
			sec.items.forEach((slot, name) -> lines.add("I|" + slot + "|" + name));
		}
		return String.join("\n", lines);
	}

	/** Client thread. The Favourites layout as text on the clipboard, to share (paste it in Discord, a note...). */
	private void copyFavLayout()
	{
		String text = FAV_SHARE_HEADER + "\n" + favLayoutText(favLayout());
		java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
		chatMessageManager.queue(QueuedMessage.builder().type(ChatMessageType.GAMEMESSAGE)
			.runeLiteFormattedMessage("Favourites layout copied to the clipboard.").build());
	}

	/** Client thread. A shared layout from the clipboard replaces yours (asks first). */
	private void pasteFavLayout()
	{
		String text;
		try
		{
			text = (String) java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor);
		}
		catch (Exception e)
		{
			text = null;
		}
		if (text == null || !text.startsWith(FAV_SHARE_HEADER))
		{
			chatMessageManager.queue(QueuedMessage.builder().type(ChatMessageType.GAMEMESSAGE)
				.runeLiteFormattedMessage("No Favourites layout on the clipboard (copy one with right-click Favourites first).").build());
			return;
		}
		List<SectionBuilder.FavSection> pasted = parseFavLayout(text.substring(FAV_SHARE_HEADER.length()).trim());
		pasted.forEach(sec -> sec.unsorted = false);
		if (pasted.isEmpty())
		{
			return;
		}
		chatboxPanelManager.openTextMenuInput("Replace your Favourites with this layout (" + pasted.size() + " section" + (pasted.size() == 1 ? "" : "s") + ")?")
			.option("Replace my layout", () -> clientThread.invokeLater(() -> saveFavLayout(new ArrayList<>(pasted))))
			.option("Cancel", () -> { })
			.build();
	}

	/** Client thread. Your inventory's items (once each, in inventory order) as a new section, named in the chat box. */
	private void favouriteInventory()
	{
		ItemContainer inv = client.getItemContainer(InventoryID.INV);
		if (inv == null)
		{
			return;
		}
		List<String> names = new ArrayList<>();
		for (Item it : inv.getItems())
		{
			if (it.getId() <= 0)
			{
				continue;
			}
			ItemComposition comp = itemManager.getItemComposition(it.getId());
			if (comp.getNote() != -1) // a noted item: its unnoted item
			{
				comp = itemManager.getItemComposition(comp.getLinkedNoteId());
			}
			if (!names.contains(comp.getName()))
			{
				names.add(comp.getName());
			}
		}
		if (names.isEmpty())
		{
			return;
		}
		chatboxPanelManager.openTextInput("Name for this inventory's section")
			.value("Inventory")
			.onDone((java.util.function.Consumer<String>) name -> clientThread.invokeLater(() ->
			{
				String n = name == null || name.trim().isEmpty() ? "Inventory" : name.trim();
				List<SectionBuilder.FavSection> l = favLayout();
				SectionBuilder.FavSection sec = new SectionBuilder.FavSection(n);
				for (int i = 0; i < names.size(); i++)
				{
					sec.items.put(i, names.get(i));
				}
				int at = l.size();
				while (at > 0 && l.get(at - 1).unsorted)
				{
					at--;
				}
				l.add(at, sec);
				saveFavLayout(l);
			}))
			.build();
	}

	/**
	 * Only when a right-click menu opens (never while just hovering, so these never become the hover text or the
	 * left-click action): "Reset category" on a list bar's title, "Add inventory to Favourites" on Favourites.
	 */
	@Subscribe
	public void onMenuOpened(net.runelite.api.events.MenuOpened event)
	{
		net.runelite.api.Point m = client.getMouseCanvasPosition();
		// Rows unlocked, over a list bar's title in a ready-made tab: "Reset category"
		SectionBuilder.Result r = result;
		if (m != null && r != null && overlay.isBankShown() && config.editRows() && active != null && active != Category.FAVOURITES)
		{
			Integer spot = overlay.spotAt(new java.awt.Point(m.getX(), m.getY()));
			String bar = spot == null ? null : r.listHeader.get(spot / SectionBuilder.COLUMNS);
			if (bar != null)
			{
				client.createMenuEntry(-1)
					.setOption("Reset category")
					.setTarget(net.runelite.client.util.ColorUtil.wrapWithColorTag(bar, java.awt.Color.ORANGE))
					.setType(net.runelite.api.MenuAction.RUNELITE)
					.onClick(entry -> resetListBar(bar));
				return;
			}
		}
		if (!overlay.isBankShown() || m == null || overlay.buttonAt(new java.awt.Point(m.getX(), m.getY())) != Category.FAVOURITES)
		{
			return;
		}
		// The button lies over the game world: no "Walk here" from it (that would close the bank)
		client.getMenu().setMenuEntries(java.util.Arrays.stream(client.getMenu().getMenuEntries())
			.filter(entry -> entry.getType() != net.runelite.api.MenuAction.WALK)
			.toArray(net.runelite.api.MenuEntry[]::new));
		client.createMenuEntry(-1)
			.setOption("Paste Favourites layout")
			.setType(net.runelite.api.MenuAction.RUNELITE)
			.onClick(entry -> pasteFavLayout());
		client.createMenuEntry(-1)
			.setOption("Copy Favourites layout")
			.setType(net.runelite.api.MenuAction.RUNELITE)
			.onClick(entry -> copyFavLayout());
		client.createMenuEntry(-1)
			.setOption("Add inventory to")
			.setTarget(net.runelite.client.util.ColorUtil.wrapWithColorTag("Favourites", java.awt.Color.ORANGE))
			.setType(net.runelite.api.MenuAction.RUNELITE)
			.onClick(entry -> favouriteInventory());
	}

	/** Every starred key in the layout ("R|TAB|row name", "I|item name"). */
	private static List<String> favKeys(List<SectionBuilder.FavSection> layout)
	{
		List<String> keys = new ArrayList<>();
		for (SectionBuilder.FavSection sec : layout)
		{
			keys.addAll(sec.rows.values());
			if (sec.bar != null)
			{
				keys.add(sec.bar);
			}
			if (sec.origin != null)
			{
				keys.add(sec.origin);
			}
			sec.items.values().forEach(n -> keys.add(SectionBuilder.FAV_ITEM + n));
		}
		return keys;
	}

	/** Takes a starred row or item out of the layout; true if it was there. */
	private static boolean removeFav(List<SectionBuilder.FavSection> layout, String key)
	{
		boolean removed = false;
		for (SectionBuilder.FavSection sec : layout)
		{
			removed |= sec.rows.values().removeIf(key::equals);
			if (key.startsWith(SectionBuilder.FAV_ITEM))
			{
				String name = key.substring(SectionBuilder.FAV_ITEM.length());
				removed |= sec.items.values().removeIf(name::equals);
			}
		}
		return removed;
	}

	/** Free slot for an item / free row for a starred row in a section (rows hold either items or one starred row). */
	private static int freeSlot(SectionBuilder.FavSection sec)
	{
		for (int slot = 0; ; slot++)
		{
			final int row = slot / SectionBuilder.COLUMNS;
			if (!sec.items.containsKey(slot) && sec.rows.keySet().stream().noneMatch(s -> s / SectionBuilder.COLUMNS == row))
			{
				return slot;
			}
		}
	}

	private static int freeRow(SectionBuilder.FavSection sec)
	{
		for (int row = 0; ; row++)
		{
			final int r = row;
			if (sec.rows.keySet().stream().noneMatch(slot -> slot / SectionBuilder.COLUMNS == r)
				&& sec.items.keySet().stream().noneMatch(slot -> slot / SectionBuilder.COLUMNS == r))
			{
				return r * SectionBuilder.COLUMNS; // a new starred row starts an empty line
			}
		}
	}

	/** Puts a new star into Unsorted (made at the end if needed). */
	private static void addFav(List<SectionBuilder.FavSection> layout, String key)
	{
		SectionBuilder.FavSection unsorted = layout.stream().filter(sec -> sec.unsorted).findFirst().orElse(null);
		if (unsorted == null)
		{
			unsorted = new SectionBuilder.FavSection(FAV_UNSORTED);
			unsorted.unsorted = true;
			layout.add(unsorted);
		}
		if (key.startsWith(SectionBuilder.FAV_ROW))
		{
			unsorted.rows.put(freeRow(unsorted), key);
		}
		else
		{
			unsorted.items.put(freeSlot(unsorted), key.substring(SectionBuilder.FAV_ITEM.length()));
		}
	}

	/** Client thread. Stars or unstars a row or item (the config change rebuilds the tab). */
	private void toggleFavourite(String key)
	{
		List<SectionBuilder.FavSection> layout = favLayout();
		if (key.startsWith(SectionBuilder.FAV_BAR))
		{
			// A whole bar: its own section of blocks (named after the bar, renamable), before Unsorted; unstarring
			// removes it
			if (!layout.removeIf(sec -> key.equals(sec.bar) || key.equals(sec.origin)))
			{
				SectionBuilder.Result r = result;
				Category tab = active;
				if (r == null || tab == null || tab == Category.FAVOURITES)
				{
					return;
				}
				SectionBuilder.FavSection sec = SectionBuilder.expandBar(r, tab, key);
				int at = layout.size();
				while (at > 0 && layout.get(at - 1).unsorted)
				{
					at--;
				}
				layout.add(at, sec);
			}
			saveFavLayout(layout);
			return;
		}
		if (!removeFav(layout, key))
		{
			addFav(layout, key);
		}
		saveFavLayout(layout);
	}

	/**
	 * Client thread. A dragged Favourites item or starred row dropped on a spot of the tab: it goes to that section
	 * and slot (row for a starred row). An item there swaps places with it; a spot that doesn't fit is ignored.
	 */
	private void dropFav(String key, int fromPos, int toPos)
	{
		SectionBuilder.Result r = result;
		if (r == null || active != Category.FAVOURITES)
		{
			return;
		}
		int[] to = r.favCell.get(toPos / SectionBuilder.COLUMNS);
		int[] from = r.favCell.get(fromPos / SectionBuilder.COLUMNS);
		List<SectionBuilder.FavSection> layout = favLayout();
		if (to == null || from == null || to[0] >= layout.size() || from[0] >= layout.size())
		{
			return;
		}
		SectionBuilder.FavSection src = layout.get(from[0]);
		SectionBuilder.FavSection dst = layout.get(to[0]);
		int toCol = toPos % SectionBuilder.COLUMNS;
		// What's in the target section now, slot by slot (starred rows cover several slots)
		Map<Integer, String> taken = new HashMap<>();
		dst.items.forEach((slot, n) -> taken.put(slot, SectionBuilder.FAV_ITEM + n));
		r.favRowAt.forEach((pos, k) ->
		{
			int[] cell = r.favCell.get(pos / SectionBuilder.COLUMNS);
			if (cell != null && cell[0] == to[0])
			{
				taken.put(cell[1] * SectionBuilder.COLUMNS + pos % SectionBuilder.COLUMNS, k);
			}
		});
		if (key.startsWith(SectionBuilder.FAV_ITEM))
		{
			int fromSlot = from[1] * SectionBuilder.COLUMNS + fromPos % SectionBuilder.COLUMNS;
			int toSlot = to[1] * SectionBuilder.COLUMNS + toCol;
			String name = src.items.get(fromSlot);
			if (name == null || (src == dst && fromSlot == toSlot))
			{
				return;
			}
			src.items.remove(fromSlot);
			String there = taken.get(toSlot);
			if (there != null && there.startsWith(SectionBuilder.FAV_ROW))
			{
				// Dropped on a starred row: the item goes in a new line just above it
				shiftDown(dst, to[1]);
				dst.items.put(toSlot, name);
			}
			else
			{
				String swapped = dst.items.put(toSlot, name);
				if (swapped != null)
				{
					src.items.put(fromSlot, swapped); // swap
				}
			}
		}
		else
		{
			Integer fromSlot = null;
			for (Map.Entry<Integer, String> e : src.rows.entrySet())
			{
				if (e.getValue().equals(key))
				{
					fromSlot = e.getKey();
				}
			}
			if (fromSlot == null)
			{
				return;
			}
			int width = (int) Math.max(1, r.favRowAt.values().stream().filter(key::equals).count());
			int startCol = Math.min(toCol, SectionBuilder.COLUMNS - width);
			int start = to[1] * SectionBuilder.COLUMNS + startCol;
			if (src == dst && fromSlot == start)
			{
				return;
			}
			src.rows.remove(fromSlot);
			boolean free = true;
			for (int c = 0; c < width; c++)
			{
				String there = taken.get(start + c);
				free &= there == null || there.equals(key);
			}
			if (!free)
			{
				// Not enough room there: a new line at that spot, everything from it down moves down
				shiftDown(dst, to[1]);
			}
			dst.rows.put(start, key);
		}
		saveFavLayout(layout);
	}

	/** Client thread. Takes an empty line out of a section: everything below it moves up one line. */
	private void removeFavRow(int section, int row)
	{
		List<SectionBuilder.FavSection> layout = favLayout();
		if (section < 0 || section >= layout.size())
		{
			return;
		}
		SectionBuilder.FavSection sec = layout.get(section);
		boolean used = sec.items.keySet().stream().anyMatch(slot -> slot / SectionBuilder.COLUMNS == row)
			|| sec.rows.keySet().stream().anyMatch(slot -> slot / SectionBuilder.COLUMNS == row);
		if (used)
		{
			return; // not empty after all
		}
		Map<Integer, String> rows = new java.util.TreeMap<>(sec.rows);
		sec.rows.clear();
		rows.forEach((slot, k) -> sec.rows.put(slot / SectionBuilder.COLUMNS > row ? slot - SectionBuilder.COLUMNS : slot, k));
		Map<Integer, String> items = new java.util.TreeMap<>(sec.items);
		sec.items.clear();
		items.forEach((slot, n) -> sec.items.put(slot / SectionBuilder.COLUMNS > row ? slot - SectionBuilder.COLUMNS : slot, n));
		saveFavLayout(layout);
	}

	/** Moves everything in a section from a line down by one line. */
	private static void shiftDown(SectionBuilder.FavSection sec, int fromRow)
	{
		Map<Integer, String> rows = new java.util.TreeMap<>(sec.rows);
		sec.rows.clear();
		rows.forEach((slot, k) -> sec.rows.put(slot / SectionBuilder.COLUMNS >= fromRow ? slot + SectionBuilder.COLUMNS : slot, k));
		Map<Integer, String> items = new java.util.TreeMap<>(sec.items);
		sec.items.clear();
		items.forEach((slot, n) -> sec.items.put(slot / SectionBuilder.COLUMNS >= fromRow ? slot + SectionBuilder.COLUMNS : slot, n));
	}

	// --------------------------------------------------------------------- rearranging items in the ready-made tabs

	private static String itemOrderKey(Category c)
	{
		return "itemorder_" + c.name().toLowerCase();
	}

	/** Your item order per list bar of a tab: lines "bar title|item|item|...". */
	private Map<String, List<String>> itemOrder(Category c)
	{
		Map<String, List<String>> out = new java.util.LinkedHashMap<>();
		String v = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, itemOrderKey(c));
		if (v != null)
		{
			for (String line : v.split("\\R"))
			{
				String[] p = line.split("\\|");
				if (p.length >= 1 && !p[0].isEmpty())
				{
					out.put(p[0], new ArrayList<>(java.util.Arrays.asList(p).subList(1, p.length)));
				}
			}
		}
		return out;
	}

	private void saveItemOrder(Category c, Map<String, List<String>> order)
	{
		List<String> lines = new ArrayList<>();
		order.forEach((bar, names) ->
		{
			if (!names.isEmpty())
			{
				lines.add(bar + "|" + String.join("|", names));
			}
		});
		if (lines.isEmpty())
		{
			configManager.unsetConfiguration(BankWindowExpansionConfig.GROUP, itemOrderKey(c));
		}
		else
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, itemOrderKey(c), String.join("\n", lines));
		}
	}

	/**
	 * Client thread. An item of a list bar dropped on a spot of the open (ready-made) tab: before the item there, or
	 * at the end of a list bar when dropped on its title or past its last item. Saved as that bar's full order.
	 */
	private void dropListItem(String key, int fromPos, int toPos)
	{
		SectionBuilder.Result r = result;
		Category tab = active;
		if (r == null || tab == null || tab == Category.FAVOURITES)
		{
			return;
		}
		String name = key.substring(SectionBuilder.FAV_ITEM.length());
		String bar;
		int index;
		String[] there = r.listItemAt.get(toPos);
		if (there != null)
		{
			bar = there[0];
			index = r.listShown.get(bar).indexOf(there[1]);
		}
		else
		{
			// A bar's title, or a free slot in a list bar's rows: the end of that bar
			bar = r.listHeader.get(toPos / SectionBuilder.COLUMNS);
			for (int row = toPos / SectionBuilder.COLUMNS; bar == null && row >= 0; row--)
			{
				final int fr = row;
				if (r.listHeader.containsKey(fr))
				{
					bar = r.listHeader.get(fr);
				}
				else if (r.headers.stream().anyMatch(h -> h.row == fr))
				{
					break; // another kind of bar
				}
			}
			if (bar == null)
			{
				return;
			}
			index = Integer.MAX_VALUE;
		}
		Map<String, List<String>> order = itemOrder(tab);
		String[] origin = r.listItemAt.get(fromPos);
		String fromBar = origin != null ? origin[0] : null;
		boolean wasMovedIn = order.values().stream().anyMatch(names -> names.contains("+" + name));
		order.values().forEach(names -> { names.remove(name); names.remove("+" + name); });
		// The bar's order as shown, with "+" kept on items you'd moved in; this one marked "+" if it changes bar
		List<String> list = new ArrayList<>();
		List<String> savedHere = itemOrder(tab).getOrDefault(bar, java.util.Collections.emptyList());
		for (String n : r.listShown.getOrDefault(bar, java.util.Collections.emptyList()))
		{
			list.add(savedHere.contains("+" + n) ? "+" + n : n);
		}
		int from = list.indexOf(name) >= 0 ? list.indexOf(name) : list.indexOf("+" + name);
		list.remove(name);
		list.remove("+" + name);
		if (from >= 0 && from < index && index != Integer.MAX_VALUE)
		{
			index--; // it was before the drop spot in the same bar
		}
		boolean otherBar = fromBar != null && !fromBar.equals(bar);
		list.add(Math.min(Math.max(index, 0), list.size()), otherBar || wasMovedIn && fromBar != null && fromBar.equals(bar) ? "+" + name : name);
		order.put(bar, list);
		log.debug("Rearranged {}: {} into {} at {}", tab, name, bar, index);
		saveItemOrder(tab, order);
	}

	/** An item's name (a placeholder's item). */
	private String itemName(int itemId)
	{
		ItemComposition comp = itemManager.getItemComposition(itemId);
		if (comp.getPlaceholderTemplateId() != -1)
		{
			comp = itemManager.getItemComposition(comp.getPlaceholderId());
		}
		return comp.getName();
	}

	private List<String> nameList(String key)
	{
		String v = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, key);
		List<String> out = new ArrayList<>(java.util.Arrays.asList(v == null ? new String[0] : v.split("\\R")));
		out.removeIf(String::isBlank);
		return out;
	}

	private void saveNameList(String key, List<String> names)
	{
		if (names.isEmpty())
		{
			configManager.unsetConfiguration(BankWindowExpansionConfig.GROUP, key);
		}
		else
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, key, String.join("\n", names));
		}
	}

	/**
	 * Client thread. Something dragged onto a tab's button is added to that tab ("Your items"), or to Favourites. A
	 * named row (a recipe, a potion, teleport jewellery by charges...) goes as the whole row; anything else as the
	 * item. It's a copy: the tab it came from keeps it (hide it there if you don't want it twice).
	 */
	private void addToTab(String name, Integer fromPos, Category from, Category to)
	{
		if (name == null || to == from)
		{
			return;
		}
		SectionBuilder.Result r = result;
		String rowName = from != null && from != Category.FAVOURITES && r != null && fromPos != null
			? r.sortKeys.get(fromPos / SectionBuilder.COLUMNS) : null;
		String rowKey = rowName != null ? SectionBuilder.FAV_ROW + from.name() + "|" + rowName : null;
		if (from == Category.FAVOURITES && r != null && fromPos != null && r.favRowAt.containsKey(fromPos))
		{
			rowKey = r.favRowAt.get(fromPos); // a starred row in Favourites goes whole too
		}
		if (to == Category.FAVOURITES)
		{
			List<SectionBuilder.FavSection> layout = favLayout();
			String key = rowKey != null ? rowKey : SectionBuilder.FAV_ITEM + name;
			if (!favKeys(layout).contains(key))
			{
				addFav(layout, key);
				saveFavLayout(layout);
			}
			return;
		}
		String listKey = rowKey != null ? "addedrows_" : "added_";
		String entry = rowKey != null ? rowKey : name;
		List<String> list = nameList(listKey + to.name().toLowerCase());
		if (list.stream().noneMatch(entry::equalsIgnoreCase))
		{
			list.add(entry);
			saveNameList(listKey + to.name().toLowerCase(), list);
		}
		log.debug("Added {} from {} to {}", entry, from, to);
	}

	/** You've rearranged this list bar of the open tab (it has a saved order). */
	boolean hasItemOrder(String bar)
	{
		Category tab = active;
		return tab != null && itemOrderCache(tab).containsKey(bar);
	}

	private volatile Map<String, List<String>> itemOrderCache;
	private volatile Category itemOrderCacheTab;

	private Map<String, List<String>> itemOrderCache(Category tab)
	{
		if (itemOrderCache == null || itemOrderCacheTab != tab)
		{
			itemOrderCache = itemOrder(tab);
			itemOrderCacheTab = tab;
		}
		return itemOrderCache;
	}

	/** Client thread. "Reset category": that bar goes back to the plugin's own items and order. */
	private void resetListBar(String bar)
	{
		Category tab = active;
		if (tab == null)
		{
			return;
		}
		if (Bars.YOUR_ITEMS.equals(bar))
		{
			// Everything dragged into this tab is taken out again (they're copies: their own tabs still have them)
			saveNameList("added_" + tab.name().toLowerCase(), new ArrayList<>());
			saveNameList("addedrows_" + tab.name().toLowerCase(), new ArrayList<>());
		}
		Map<String, List<String>> order = itemOrder(tab);
		order.remove(bar);
		// Its own items moved to other bars come back too: the bar's items as the plugin builds it
		SectionBuilder.Result r = result;
		if (r != null && r.listShown.containsKey(bar))
		{
			Map<String, List<String>> saved = order;
			order = new java.util.LinkedHashMap<>();
			saveItemOrder(tab, order);
			open(tab);
			List<String> home = result != null ? result.listShown.getOrDefault(bar, java.util.Collections.emptyList())
				: java.util.Collections.emptyList();
			saved.values().forEach(names -> names.removeAll(home));
			order = saved;
		}
		saveItemOrder(tab, order);
	}

	@Inject
	private net.runelite.client.game.chatbox.ChatboxPanelManager chatboxPanelManager;

	/** Client thread. Asks for a section name in the chat box; adds a section (section -1) or renames one. */
	private void nameSection(int section)
	{
		List<SectionBuilder.FavSection> layout = favLayout();
		String now = section >= 0 && section < layout.size() ? layout.get(section).name : "";
		chatboxPanelManager.openTextInput(section < 0 ? "New section name" : "Rename section")
			.value(now)
			.onDone((java.util.function.Consumer<String>) name -> clientThread.invokeLater(() ->
			{
				String n = name == null ? "" : name.trim();
				if (n.isEmpty())
				{
					return;
				}
				List<SectionBuilder.FavSection> l = favLayout();
				if (section < 0)
				{
					// New sections go before Unsorted, which stays last
					int at = l.size();
					while (at > 0 && l.get(at - 1).unsorted)
					{
						at--;
					}
					l.add(at, new SectionBuilder.FavSection(n));
				}
				else if (section < l.size())
				{
					l.get(section).name = n;
					l.get(section).unsorted = false; // a renamed Unsorted is a section of its own
				}
				saveFavLayout(l);
			}))
			.build();
	}

	/** Client thread. Moves a section up (-1) or down (+1). */
	private void moveSection(int section, int dir)
	{
		List<SectionBuilder.FavSection> layout = favLayout();
		int to = section + dir;
		if (section < 0 || to < 0 || to >= layout.size() || section >= layout.size())
		{
			return;
		}
		java.util.Collections.swap(layout, section, to);
		saveFavLayout(layout);
	}

	/** Client thread. Asks Yes/No in the chat box, then deletes a section with its items and starred rows. */
	private void deleteSection(int section)
	{
		List<SectionBuilder.FavSection> layout = favLayout();
		if (section < 0 || section >= layout.size())
		{
			return;
		}
		String name = layout.get(section).name;
		chatboxPanelManager.openTextMenuInput("Delete the section '" + name + "' and everything in it?")
			.option("Yes, delete it", () -> clientThread.invokeLater(() ->
			{
				List<SectionBuilder.FavSection> l = favLayout();
				if (section < l.size() && l.get(section).name.equals(name))
				{
					l.remove(section);
					saveFavLayout(l);
				}
			}))
			.option("No", () -> { })
			.build();
	}

	/** Rows unlocked, Favourites open: picks up the item or starred row under the mouse. True if one was picked up. */
	private boolean favDragStart(java.awt.Point p)
	{
		SectionBuilder.Result r = result;
		if (active == null || r == null || !config.editRows() || overlay.hideAt(p) != null || overlay.moveAt(p) != null
			|| overlay.unhideAt(p) != null || overlay.barHideAt(p) != null || overlay.barMoveAt(p) != null)
		{
			return false; // an edit button there wins
		}
		Integer spot = overlay.spotAt(p);
		if (spot == null)
		{
			return false;
		}
		if (active != Category.FAVOURITES || r.layout[spot] != -1)
		{
			return false; // a real bank item: the game's own drag (hold and drag), handled when it's let go
		}
		String item = r.favItemAt.get(spot);
		String row = item == null ? r.favRowAt.get(spot) : null;
		if (item == null && row == null)
		{
			return false;
		}
		favDragFrom = spot;
		int id = r.layout[spot] != -1 ? r.layout[spot] : r.duplicates.getOrDefault(spot, -1);
		favDragItemId = item != null ? id : -1;
		favDragKey = item != null ? item : row;
		return true;
	}

	/** What's being dragged right now (the plugin's own pick-up, or the game's drag of a bank item), or null. */
	String currentDragKey()
	{
		String own = favDragKey;
		if (own != null)
		{
			return own;
		}
		Widget dragged = client.getDraggedWidget();
		SectionBuilder.Result r = result;
		if (dragged == null || r == null || active == null || !config.editRows() || dragged.getItemId() <= 0)
		{
			return null;
		}
		Integer from = positions.get(dragged.getItemId());
		if (from == null)
		{
			return null;
		}
		from = realSpot(dragged.getItemId(), from);
		if (active == Category.FAVOURITES)
		{
			return r.favItemAt.containsKey(from) ? r.favItemAt.get(from) : r.favRowAt.get(from);
		}
		return r.listItemAt.containsKey(from) ? SectionBuilder.FAV_ITEM + r.listItemAt.get(from)[1] : null;
	}

	// Favourites drag in progress (rows unlocked): what, from where; drawn by the overlay at the mouse
	@Getter
	private volatile String favDragKey;
	@Getter
	private volatile int favDragFrom = -1;
	@Getter
	private volatile int favDragItemId = -1;

	/** Client thread. Adds a row to the open tab's own "Hidden rows" setting (the config change rebuilds the tab). */
	private void hideRecipe(String name)
	{
		if (active == null)
		{
			return;
		}
		List<String> lines = hiddenRows(active);
		if (lines.stream().noneMatch(l -> l.trim().equalsIgnoreCase(name)))
		{
			lines.add(name);
		}
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(active), String.join("\n", lines));
	}

	/** Client thread. Takes a row off the open tab's "Hidden rows" list (the config change rebuilds the tab). */
	private void unhideRecipe(String name)
	{
		if (active == null)
		{
			return;
		}
		List<String> lines = hiddenRows(active);
		lines.removeIf(l -> l.trim().equalsIgnoreCase(name));
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(active), String.join("\n", lines));
	}

	/**
	 * One-time (2026-12-21): hidden rows used to be one list for all tabs; give each tab its own. Enchanted
	 * jewellery names go to Jewellery, the rest (potions) to Herblore, where the cross was used before.
	 */
	private void migrateHiddenRows()
	{
		String old = config.hiddenRecipes();
		if (old == null || old.isBlank())
		{
			return;
		}
		Set<String> jewellery = new HashSet<>();
		for (WikiLists.Recipe r : WikiLists.recipes().getOrDefault("Magic", java.util.Collections.emptyList()))
		{
			if (r.materials.contains("Cosmic rune"))
			{
				jewellery.add(WikiLists.normalize(r.output));
			}
		}
		List<String> toJewellery = new ArrayList<>(hiddenRows(Category.JEWELLERY));
		List<String> toHerblore = new ArrayList<>(hiddenRows(Category.HERBLORE));
		for (String line : old.split("\\R"))
		{
			if (!line.isBlank())
			{
				(jewellery.contains(WikiLists.normalize(line)) ? toJewellery : toHerblore).add(line.trim());
			}
		}
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(Category.JEWELLERY), String.join("\n", toJewellery));
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(Category.HERBLORE), String.join("\n", toHerblore));
		configManager.unsetConfiguration(BankWindowExpansionConfig.GROUP, "hiddenRecipes");
	}

	/**
	 * One-time (2026-12-30): enchanting bolts moved from the Jewellery tab to Magic (enchant). Your hidden bolt rows move
	 * along, and Magic (enchant) is switched on (it was off by default) unless you had Jewellery or its bolts off.
	 */
	private void migrateBolts()
	{
		final String done = "migratedBolts";
		if (configManager.getConfiguration(BankWindowExpansionConfig.GROUP, done) != null)
		{
			return;
		}
		boolean barOff = "false".equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP, "bar_jewellery_gembolts"));
		List<String> stay = new ArrayList<>();
		List<String> move = new ArrayList<>(hiddenRows(Category.MAGIC_SKILL));
		for (String line : hiddenRows(Category.JEWELLERY))
		{
			String l = line.trim();
			if (l.toLowerCase().startsWith((SectionBuilder.BAR_PREFIX + "gem bolts").toLowerCase()))
			{
				barOff = true;
			}
			else
			{
				List<String> to = l.toLowerCase().endsWith("bolts (e)") ? move : stay;
				if (to.stream().noneMatch(l::equalsIgnoreCase))
				{
					to.add(l);
				}
			}
		}
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(Category.JEWELLERY), String.join("\n", stay));
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(Category.MAGIC_SKILL), String.join("\n", move));
		if (barOff)
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "bar_magic_skill_boltrows", false);
		}
		else if (!"false".equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP, Category.JEWELLERY.configKey())))
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, Category.MAGIC_SKILL.configKey(), true);
		}
		configManager.unsetConfiguration(BankWindowExpansionConfig.GROUP, "bar_jewellery_gembolts");
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, done, true);
	}

	/** One-time (2026-12-30): Jewellery is a skilling tab now, right after Crafting unless you move it. */
	private void migrateJewellery()
	{
		final String done = "migratedJewellery";
		if (configManager.getConfiguration(BankWindowExpansionConfig.GROUP, done) != null)
		{
			return;
		}
		saveNameList("tabOrder", withJewellery(nameList("tabOrder")));
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, done, true);
	}

	/** Your own order of the tabs, with Jewellery after Crafting. (Tabs that are gone stay in the list: they don't matter.) */
	static List<String> withJewellery(List<String> order)
	{
		List<String> out = new ArrayList<>(order);
		if (out.contains("CRAFTING") && out.remove("JEWELLERY"))
		{
			out.add(out.indexOf("CRAFTING") + 1, "JEWELLERY");
		}
		return out;
	}

	/** Starred bolt rows and bars from before they moved to Magic (enchant), and ones of the Weight tab that's gone; also in layouts others share. */
	static String movedBolts(String layout)
	{
		return layout.replaceAll("(?m)^(?:[RQ]\\|\\d+\\||[BO]\\|)WEIGHT\\|.*$\\R?", "").replaceAll("(?m)JEWELLERY\\|(?=.*bolts \\(e\\)$)", "MAGIC_SKILL|").replace("JEWELLERY|Gem bolts", "MAGIC_SKILL|Bolts");
	}

	boolean isShowLockButton()
	{
		return config.showLockButton();
	}

	/** Show the move/hide buttons on hovered rows (setting). */
	boolean isEditRows()
	{
		return config.editRows();
	}

	/** Whether the open tab's rows can be edited now: the calculator lays its own out. */
	boolean isEditingRows()
	{
		return isEditRows() && active != Category.CALCULATOR;
	}

	/** Client thread. Moves a whole bar up (-1) or down (+1) among the tab's bars and remembers the order. */
	private void moveBar(int headerRow, int dir)
	{
		SectionBuilder.Result r = result;
		if (r == null || active == null)
		{
			return;
		}
		if (r.calculator != null)
		{
			List<String> bars = new ArrayList<>();
			r.headers.stream().filter(h -> h.movable).forEach(h -> bars.add(CalculatorView.barKey(h.title)));
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, barOrderKey(active),
				String.join("|", CalculatorView.move(bars, savedList(barOrderKey(active)), r.calculator.movable.indexOf(headerRow), dir)));
			open(active);
			return;
		}
		List<String> titles = new ArrayList<>();
		int at = -1;
		for (SectionBuilder.Header h : r.headers) // in shown order
		{
			if (h.row == headerRow)
			{
				at = titles.size();
			}
			titles.add(h.title);
		}
		int to = at + dir;
		if (at < 0 || to < 0 || to >= titles.size())
		{
			return;
		}
		String moving = titles.get(at);
		titles.set(at, titles.get(to));
		titles.set(to, moving);
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "barorder_" + active.tag(), String.join("|", titles));
		open(active);
	}

	/** The calculator's bars have an order for each skill. */
	private String barOrderKey(Category c)
	{
		return "barorder_" + c.tag() + (c == Category.CALCULATOR ? "_" + selectedPick(c) : "");
	}

	private List<String> rowOrder(Category c)
	{
		return savedList("order_" + c.tag());
	}

	private List<String> savedList(String key)
	{
		String v = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, key);
		return v == null || v.isEmpty() ? new ArrayList<>() : new ArrayList<>(java.util.Arrays.asList(v.split("\\|")));
	}

	@Override
	protected void startUp()
	{
		updateMessagePending = true; // also when switched on (or updated) while logged in
		migrateTabs();
		migrateHiddenRows();
		migrateBolts();
		migrateJewellery();
		cleanUpOldTagTabs();
		overlayManager.add(overlay);
		mouseManager.registerMouseListener(mouse);
		mouseManager.registerMouseWheelListener(wheel);
	}

	@Override
	protected void shutDown()
	{
		potionStorageOpen = false;
		mouseManager.unregisterMouseListener(mouse);
		mouseManager.unregisterMouseWheelListener(wheel);
		overlayManager.remove(overlay);
		pickerCategory = null;
		active = null;
		result = null;
		positions = new HashMap<>();
		duplicateSpots = new HashMap<>();
		clientThread.invokeLater(this::relayout); // back to the normal bank
	}

	/** Tabs switched on in the plugin settings, in side-bar order. */
	/** The side panel's tabs, worked out once per settings change rather than every frame. */
	private volatile List<Category> tabsCache;

	List<Category> enabledCategories()
	{
		List<Category> cached = tabsCache;
		if (cached != null)
		{
			return new ArrayList<>(cached);
		}
		cached = workOutTabs();
		tabsCache = cached;
		return new ArrayList<>(cached);
	}

	private List<Category> workOutTabs()
	{
		// In your order within each group (groups stay in their usual order); tabs you haven't moved keep theirs
		List<String> order = nameList("tabOrder");
		List<String> groups = new ArrayList<>();
		for (Category c : Category.values())
		{
			if (!groups.contains(c.group))
			{
				groups.add(c.group);
			}
		}
		List<Category> out = new ArrayList<>();
		for (Category c : Category.values())
		{
			if (isEnabled(c))
			{
				out.add(c);
			}
		}
		out.sort(Comparator.<Category>comparingInt(c -> groups.indexOf(c.group))
			.thenComparingInt(c -> order.contains(c.name()) ? order.indexOf(c.name()) : 1000 + c.ordinal()));
		return out;
	}

	/** A tab being dragged to a new place in the side panel (rows unlocked), or null. */
	@Getter
	private volatile Category tabDrag;

	/** Client thread. Puts a tab before another tab of its group in the side panel. */
	private void moveTab(Category moving, Category before)
	{
		if (moving == before || !moving.group.equals(before.group))
		{
			return;
		}
		List<Category> all = enabledCategories(); // as shown, then switched-off tabs (they keep a place too)
		for (Category c : Category.values())
		{
			if (!all.contains(c))
			{
				all.add(c);
			}
		}
		all.remove(moving);
		all.add(all.indexOf(before), moving);
		List<String> order = new ArrayList<>();
		all.forEach(c -> order.add(c.name()));
		saveNameList("tabOrder", order);
	}

	private boolean isEnabled(Category c)
	{
		Boolean on = configManager.getConfiguration(BankWindowExpansionConfig.GROUP, c.configKey(), Boolean.class);
		return on == null ? !Bars.offByDefault(c) : on; // before RuneLite saved a value: the config default
	}

	/**
	 * One-time switch (2026-12-21): the user found the gear tabs not useful and folded Food into Supplies, so these
	 * tabs are now off by default. Existing profiles saved them as on, so turn them off once; they can be re-enabled.
	 */
	private void migrateTabs()
	{
		// 2026-12-21: the Sailing tab got its own layout and is on by default now; existing profiles saved it as off
		if (configManager.getConfiguration(BankWindowExpansionConfig.GROUP, "migratedSailing") == null)
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, Category.SAILING.configKey(), true);
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "migratedSailing", true);
		}
		final String done = "migratedTabs2";
		if (configManager.getConfiguration(BankWindowExpansionConfig.GROUP, done) != null)
		{
			return;
		}
		for (Category c : new Category[]{Category.MELEE, Category.RANGED, Category.MAGIC, Category.BIS, Category.PRAYER,
			Category.AMMO, Category.FOOD, Category.RUNES})
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, c.configKey(), false);
		}
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, done, true);
	}

	/**
	 * Earlier test versions showed tabs as Bank Tags tags ("bwe-...") and left a few settings behind in Bank Tags and
	 * Bank Tag Layouts. Remove only those (our own keys), once.
	 */
	private void cleanUpOldTagTabs()
	{
		final String done = "cleanedOldTagTabs";
		if (configManager.getConfiguration(BankWindowExpansionConfig.GROUP, done) != null)
		{
			return;
		}
		for (Category c : Category.values())
		{
			configManager.unsetConfiguration("banktaglayouts", "layout_" + c.tag());
			configManager.unsetConfiguration("banktags", "layout_" + c.tag());
		}
		String remembered = configManager.getConfiguration("banktags", "tab");
		if (remembered != null && remembered.startsWith("bwe-"))
		{
			configManager.unsetConfiguration("banktags", "tab");
		}
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, done, true);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (BankWindowExpansionConfig.GROUP.equals(event.getGroup()))
		{
			tabsCache = null; // a tab switched on/off or moved
			itemOrderCache = null;
		}
		// Banked Experience changed (an item switched off in its grid, another activity picked): follow it
		if (BANKED_XP_GROUP.equals(event.getGroup()) && active == Category.BANKED_XP)
		{
			clientThread.invokeLater(() ->
			{
				if (active != null)
				{
					open(active);
				}
			});
			return;
		}
		// "Show STASH chart notice again": only the notice comes back; what the chart said stays. Switches back off.
		if (BankWindowExpansionConfig.GROUP.equals(event.getGroup()) && "resetStashChart".equals(event.getKey())
			&& "true".equals(event.getNewValue()))
		{
			configManager.unsetRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_NOTICE_DONE); // filled data kept
			if (active != null) // the notice also comes back if it was hidden with its "-"
			{
				List<String> lines = hiddenRows(Category.CLUES);
				lines.removeIf(l -> l.trim().equalsIgnoreCase(SectionBuilder.barHideName(SectionBuilder.STASH_CHART_NOTICE)));
				configManager.setConfiguration(BankWindowExpansionConfig.GROUP, hiddenRowsKey(Category.CLUES), String.join("\n", lines));
			}
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "resetStashChart", false);
			clientThread.invokeLater(() ->
			{
				if (active != null)
				{
					open(active);
				}
			});
			return;
		}
		// A bar of the open tab switched on/off: rebuild it
		if (BankWindowExpansionConfig.GROUP.equals(event.getGroup()) && active != null
			&& (event.getKey().startsWith("alch") || event.getKey().equals("tierGaps") || event.getKey().startsWith("bar_") || event.getKey().startsWith("col_") || event.getKey().startsWith("hiddenRows_") || event.getKey().equals(FAV_LAYOUT) || event.getKey().equals("tabOrder") || event.getKey().startsWith("itemorder_") || event.getKey().startsWith("added_") || event.getKey().startsWith("addedrows_") || event.getKey().equals("editRows") || event.getKey().equals("favGaps") || event.getKey().startsWith("hideAboveLevel_")
))
		{
			clientThread.invokeLater(() ->
			{
				if (active != null)
				{
					open(active);
				}
			});
		}
		// A tab switched off while it's open: go back to the normal bank
		if (BankWindowExpansionConfig.GROUP.equals(event.getGroup()) && active != null && !isEnabled(active))
		{
			clientThread.invokeLater(() ->
			{
				if (active != null && !isEnabled(active))
				{
					toggle(active);
				}
			});
		}
	}

	/** Client thread. Clicking the active category again goes back to the normal bank. */
	private void toggle(Category category)
	{
		if (category == Category.BANKED_XP && category != active)
		{
			// read Banked Experience's selected skill first, then open
			javax.swing.SwingUtilities.invokeLater(() ->
			{
				linkedSkill = readBankedXpSkill();
				clientThread.invokeLater(() -> open(Category.BANKED_XP));
			});
			return;
		}
		if (category == active)
		{
			close();
			return;
		}
		open(category);
	}

	/** Client thread. Builds and shows the category (also used to refresh it, e.g. after picking another boss). */
	private void open(Category category)
	{
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		if (bank == null || inPotionStorage())
		{
			return;
		}
		SectionBuilder.Options options = new SectionBuilder.Options();
		options.gearPerSlot = config.gearPerSlot();
		options.hideQuestRecipes = config.hideQuestRecipes();
		options.herbloreGhosts = config.herbloreGhosts();
		options.bisBoss = config.bisBoss().isEmpty() ? null : config.bisBoss();
		options.minigame = selectedPick(Category.MINIGAMES).isEmpty() ? null : selectedPick(Category.MINIGAMES);
		options.rowOrder = rowOrder(category);
		options.barOrder = savedList(barOrderKey(category));
		options.makeHighlight = config.makeHighlight();
		options.cookingTints = config.cookingTints();
		for (net.runelite.api.Skill skill : net.runelite.api.Skill.values())
		{
			if (skill != net.runelite.api.Skill.OVERALL)
			{
				// Boosts count, as in game; drains don't (current Prayer is your prayer points, not your level)
				options.levels.put(skill.getName(),
					Math.max(client.getRealSkillLevel(skill), client.getBoostedSkillLevel(skill)));
			}
		}
		// Link Banked XP: its sidebar's skill, and what it saved (switched-off items, activity choices); read only
		String bankedSkill = category == Category.BANKED_XP ? linkedSkill : null;
		options.bankedXpSkill = bankedSkill;
		if (category == Category.BANKED_XP)
		{
			options.bankedXpMissing = bankedXpPluginState();
		}
		if (bankedSkill != null)
		{
			String ignored = configManager.getConfiguration(BANKED_XP_GROUP, "ignoredItems");
			if (ignored != null)
			{
				options.bxIgnored.addAll(net.runelite.client.util.Text.fromCSV(ignored));
			}
			for (BankedXpData.Item item : BankedXpData.forSkill(bankedSkill))
			{
				String activity = configManager.getConfiguration(BANKED_XP_GROUP, "ITEM_" + item.name);
				if (activity != null && !activity.isEmpty())
				{
					options.bxActivity.put(item.name, activity);
				}
			}
		}
		if (category == Category.CALCULATOR && !selectedPick(category).isEmpty())
		{
			options.calcSkill = selectedPick(category);
			options.calc = calculatorSettings(options.calcSkill);
		}
		options.itemName = id -> itemManager.getItemComposition(id).getName();
		options.hiddenListOpen = hiddenListOpen;
		options.itemOrder = itemOrder(category);
		options.addedItems = nameList("added_" + category.name().toLowerCase());
		options.addedRows = nameList("addedrows_" + category.name().toLowerCase());
		List<SectionBuilder.FavSection> layout = favLayout();
		options.favLayout = layout;
		options.favourites = favKeys(layout);
		options.editRows = config.editRows();
		options.favGaps = config.favGaps();
		boolean stashShown = category == Category.CLUES || category == Category.FAVOURITES
			&& options.favourites.stream().anyMatch(k -> k.startsWith(SectionBuilder.FAV_ROW + "CLUES|") || k.startsWith(SectionBuilder.FAV_BAR + "CLUES|"));
		if (stashShown) // only where STASH rows can show: the game's check runs once per unit
		{
			// Which STASH units are built and filled: the game's own check script (the Clue Scroll plugin shows "built")
			options.stashChartSeen = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_BITS) != null;
			options.stashNotice = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_NOTICE_DONE) == null;
			String chartFilled = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_CHART_FILLED);
			Set<String> atChart = new HashSet<>(java.util.Arrays.asList(chartFilled == null ? new String[0] : chartFilled.split(",")));
			for (List<String[]> units : WikiLists.stash().values())
			{
				for (String[] unit : units)
				{
					int objectId = StashUnits.objectId(unit[0]);
					if (objectId > 0)
					{
						// The game's hh_get_status: returns (built, filled), as Watson's STASH chart shows them
						int[] bits = stashChartBits();
						client.runScript(ScriptID.WATSON_STASH_UNIT_CHECK, objectId, bits[0], bits[1], bits[2]);
						int[] stack = client.getIntStack();
						boolean built = stack[0] == 1;
						boolean filled = built && (stack[1] == 1 || atChart.contains(String.valueOf(objectId)));
						String seen = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_SEEN + objectId);
						if (seen != null)
						{
							filled = built && "1".equals(seen); // you deposited / withdrew there since the chart was last opened
						}
						if (built)
						{
							options.stashBuilt.add(unit[0]);
						}
						if (filled)
						{
							options.stashFilled.add(unit[0]);
						}
					}
				}
			}
		}
		options.tierGaps = config.tierGaps();
		options.hideAboveLevel = "true".equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP,
			"hideAboveLevel_" + category.name().toLowerCase()));
		for (String line : hiddenRows(category)) // this tab's own hidden rows
		{
			options.hiddenRecipes.add(line.trim().toLowerCase());
		}
		for (String[] steps : new String[][]{SectionBuilder.HERB_STEPS, SectionBuilder.JEWELLERY_STEPS})
		{
			String tab = steps == SectionBuilder.HERB_STEPS ? "herblore" : "jewellery";
			for (String step : steps)
			{
				String key = "col_" + tab + "_" + step;
				if ("false".equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP, key)))
				{
					options.hiddenColumns.add(key);
				}
			}
		}
		for (String key : Bars.keys(category))
		{
			if ("false".equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP, key)))
			{
				options.hiddenBars.add(key);
			}
		}
		options.ironman = alchIronman();
		options.natureRunePrice = alchCastCost(options.ironman);
		List<SectionBuilder.BankItem> described = withStored(category, options.favourites, withRunePouch(describe(bank.getItems())));
		if (category == Category.FAVOURITES && options.favLayout.stream().anyMatch(sec -> sec.bar != null))
		{
			// Starred bars from before blocks: turned into blocks once, so items can be added beside them
			boolean changed = false;
			for (int i = 0; i < options.favLayout.size(); i++)
			{
				SectionBuilder.FavSection old = options.favLayout.get(i);
				if (old.bar == null)
				{
					continue;
				}
				try
				{
					Category tab = Category.valueOf(old.bar.substring(2).split("\\|", 2)[0]);
					SectionBuilder.FavSection sec = SectionBuilder.expandBar(SectionBuilder.build(tab, described, new SectionBuilder.Options()), tab, old.bar);
					sec.name = old.name; // keeps your name for it
					options.favLayout.set(i, sec);
					changed = true;
				}
				catch (IllegalArgumentException e)
				{
					// a tab that no longer exists: leave it
				}
			}
			if (changed)
			{
				saveFavLayout(new ArrayList<>(options.favLayout));
			}
		}
		SectionBuilder.Result built = SectionBuilder.build(category, described, options);
		// Runes in the rune pouch: drawn where only the pouch has them, a "+N" where the bank has some too
		for (SectionBuilder.BankItem b : described)
		{
			if (b.inPouch <= 0)
			{
				continue;
			}
			Integer at = built.positionOf.get(b.id);
			List<Integer> where = new ArrayList<>();
			if (at != null)
			{
				where.add(at);
			}
			built.duplicates.forEach((spot, dupId) -> { if (dupId == b.id) { where.add(spot); } });
			for (int spot : where)
			{
				built.storedIn.put(spot, b.storage);
				if (b.inPouch == b.quantity)
				{
					built.pouchOnly.put(spot, new int[]{b.id, b.quantity});
				}
				else if (b.storage != Storage.MIXOLOGY) // (the calculator says it, beside the paste)
				{
					built.pouchExtra.put(spot, b.inPouch);
				}
			}
		}
		// Missing items you couldn't bank anyway (e.g. sunfire wine): a dash, not a "missing" cross
		java.util.Iterator<SectionBuilder.Ghost> it = built.ghosts.iterator();
		while (it.hasNext())
		{
			SectionBuilder.Ghost ghost = it.next();
			String name = ghost.itemId > 0 ? itemManager.getItemComposition(ghost.itemId).getName() : ghost.name;
			if (name != null && WikiLists.contains("unbankable", name))
			{
				built.notApplicable.add(ghost.position);
				it.remove();
			}
		}
		for (SectionBuilder.Ghost ghost : built.ghosts)
		{
			if (ghost.itemId > 0) // known by id (Banked XP rows): name it for the tooltip
			{
				ghost.name = itemManager.getItemComposition(ghost.itemId).getName();
				built.ghostItems.put(ghost.position, ghost.itemId);
				continue;
			}
			int itemId = itemIdForName(ghost.name);
			if (itemId > 0)
			{
				built.ghostItems.put(ghost.position, itemId);
			}
		}
		Map<Integer, Integer> pos = new HashMap<>();
		for (Map.Entry<Integer, Integer> e : built.positionOf.entrySet())
		{
			pos.put(e.getKey(), e.getValue());
			if (built.pouchOnly.containsKey(e.getValue()))
			{
				continue; // only in the pouch: no bank item (nor its placeholder) goes here
			}
			ItemComposition comp = itemManager.getItemComposition(e.getKey());
			int twin = comp.getPlaceholderId();
			if (twin > 0)
			{
				pos.putIfAbsent(twin, e.getValue());
			}
		}
		positions = pos;
		Map<Integer, List<Integer>> spots = new HashMap<>();
		for (Map.Entry<Integer, Integer> d : built.duplicates.entrySet())
		{
			int id = d.getValue();
			Integer own = built.positionOf.get(id);
			if (own == null)
			{
				continue;
			}
			List<Integer> list = spots.computeIfAbsent(id, k -> new ArrayList<>(java.util.Collections.singletonList(own)));
			list.add(d.getKey());
			ItemComposition comp = itemManager.getItemComposition(id);
			if (comp.getPlaceholderId() > 0)
			{
				spots.putIfAbsent(comp.getPlaceholderId(), list); // withdraw-all turns it into its placeholder
			}
		}
		duplicateSpots = spots;
		realAt.clear();
		if (category != active)
		{
			calculatorEditing = false;
			calculatorOpen = null;
			calculatorHad.clear();
			hiddenListOpen = false; // starts collapsed in each tab
		}
		result = built;
		active = category;
		if (built.calculator != null)
		{
			calculatorHad.addAll(built.calculator.materials);
		}
		if (bankTags.getActiveTag() != null)
		{
			// An open tag tab would keep laying out, and drawing its own items, under this one
			bankTags.closeBankTag();
		}
		int height = result.layout.length / SectionBuilder.COLUMNS * ITEM_H + 4;
		calculatorHeight = result.calculator == null || calculatorOpen == null ? 0 : Math.max(calculatorHeight, height);
		if (stay != null && result.calculator != null)
		{
			// Before the bank is built, so that it's put there at once instead of moving after it's drawn
			stay.scroll = CalculatorView.scroll(stay.scroll, stay.row, stay.material ? result.calculator.materialRow(stay.item) : result.calculator.rowOf(stay.item), ITEM_H, contentHeight(), stay.view);
			client.setVarcIntValue(net.runelite.api.gameval.VarClientID.BANK_SCROLLPOS, stay.scroll);
		}
		relayout();
	}

	/** Client thread. Back to the normal bank. */
	private void close()
	{
		leave();
		relayout();
	}

	/** Client thread. Leaves our view without redrawing the bank: for when the game is about to do that anyway. */
	private void leave()
	{
		Widget items = fadedItems ? client.getWidget(InterfaceID.Bankmain.ITEMS) : null;
		if (items != null && items.getDynamicChildren() != null)
		{
			for (Widget child : items.getDynamicChildren())
			{
				if (child != null && child.getItemId() > 0)
				{
					child.setOpacity(transparency(child.getItemQuantity(), 1));
				}
			}
		}
		fadedItems = false;
		calculatorEditing = false;
		calculatorHad.clear();
		active = null;
		result = null;
		positions = new HashMap<>();
		duplicateSpots = new HashMap<>();
	}

	private boolean fadedItems; // some of the bank's items may be faded by the calculator

	/** The bank's own see-through amount (0 solid, 255 invisible; placeholders are half faded), for how solid it should be. */
	static int transparency(int quantity, float solid)
	{
		return Math.round(255 - (quantity == 0 ? 135 : 255) * solid);
	}

	/** Calculator: the items of rows that are left out are faded; clicking them works as before. */
	private void fade(Widget item, int position)
	{
		CalculatorView calculator = result == null ? null : result.calculator;
		if (calculator != null || fadedItems)
		{
			item.setOpacity(transparency(item.getItemQuantity(), calculator == null ? 1 : calculator.solidItem(position)));
			fadedItems |= calculator != null;
		}
	}

	private static final int BANKTAB_POTION_STORAGE = 15; // the bank's "current tab" while potion storage is open

	/** Potion storage is open: the tabs are greyed out (as last seen by the client thread). */
	@Getter
	private volatile boolean potionStorageOpen;

	/** Client thread. */
	private boolean inPotionStorage()
	{
		return client.getVarbitValue(net.runelite.api.gameval.VarbitID.BANK_CURRENTTAB) == BANKTAB_POTION_STORAGE;
	}

	/** Client thread. Makes the bank rebuild its item grid (our hooks below then apply, or not). */
	private void relayout()
	{
		for (int id : new int[]{InterfaceID.Bankmain.ITEMS, InterfaceID.Bankmain.ITEMS_CONTAINER})
		{
			Widget w = client.getWidget(id);
			if (w != null && w.getOnInvTransmitListener() != null)
			{
				client.runScript(w.getOnInvTransmitListener());
				return;
			}
		}
	}

	// ---------------------------------------------------------------------------------------------------- bank hooks
	// The bank's build scripts ask RuneLite a few questions through callbacks. While one of our tabs is open we answer
	// them last (low priority), so whatever other plugins answered, the bank shows our items in our layout.

	@Subscribe(priority = -100)
	public void onScriptCallbackEvent(ScriptCallbackEvent event)
	{
		if (!viewing() || client.getWidget(InterfaceID.Bankmain.ITEMS) == null)
		{
			return; // group storage asks the same questions: only the player's own bank is ours to filter
		}
		int[] stack = client.getIntStack();
		int size = client.getIntStackSize();
		switch (event.getEventName())
		{
			case "getSearchingTagTab": // build as a filtered view: all bank tabs, no dragging
			case "bankBuildTab": // ... without tab separators
				stack[size - 1] = 1;
				break;
			case "bankSearchFilter": // item id on top; answer 1 = show
				stack[size - 2] = positions.containsKey(stack[size - 1]) ? 1 : 0;
				break;
			default:
				break;
		}
	}

	@Subscribe(priority = -100)
	public void onScriptPostFired(ScriptPostFired event)
	{
		if (!viewing())
		{
			return;
		}
		if (event.getScriptId() == ScriptID.BANKMAIN_BUILD)
		{
			Widget items = client.getWidget(InterfaceID.Bankmain.ITEMS);
			if (items == null || items.getDynamicChildren() == null)
			{
				return;
			}
			Map<Integer, Integer> qty = new HashMap<>();
			for (Widget child : items.getDynamicChildren())
			{
				if (child == null)
				{
					continue;
				}
				Integer pos = child.getItemId() > 0 ? positions.get(child.getItemId()) : null;
				if (pos == null)
				{
					child.setHidden(true);
					continue;
				}
				// An item with copies may sit at one of its copy spots (it follows the mouse there)
				pos = realAt.getOrDefault(child.getItemId(), pos);
				child.setOriginalX(ITEM_X + (pos % SectionBuilder.COLUMNS) * ITEM_W);
				child.setOriginalY((pos / SectionBuilder.COLUMNS) * ITEM_H);
				child.revalidate();
				fade(child, pos);
				qty.put(child.getItemId(), child.getItemQuantity());
			}
			quantities = qty;
		}
		else if (event.getScriptId() == ScriptID.BANKMAIN_FINISHBUILDING)
		{
			Widget title = client.getWidget(InterfaceID.Bankmain.TITLE);
			if (title != null)
			{
				String text = title.getText() == null ? "" : title.getText();
				int extra = text.indexOf(" (");
				title.setText(active.label + (extra >= 0 ? text.substring(extra) : ""));
			}
		}
	}

	// ------------------------------------------------------------------------------------------------- duplicates
	// An item a layout needs in several spots (two potions sharing a secondary) is one real bank item plus pictures
	// drawn by the overlay at its other spots. When the mouse is over a picture, the real item moves there, so
	// clicking always uses the real item (the way Bank Tag Layouts does it).

	/** Item id -> all its spots (its own first, then the copies), for items with copies. */
	@Getter
	private volatile Map<Integer, List<Integer>> duplicateSpots = new HashMap<>();
	/** Item id -> the spot the real item is at now (when moved to a copy spot). */
	private final Map<Integer, Integer> realAt = new HashMap<>();
	/** Item id -> quantity shown on the real item (for the pictures). */
	@Getter
	private volatile Map<Integer, Integer> quantities = new HashMap<>();

	/** Spot the real item currently occupies. */
	int realSpot(int itemId, int layoutSpot)
	{
		return realAt.getOrDefault(itemId, layoutSpot);
	}

	/** Client thread, every tick: mouse over a copy spot -> move the real item there. */
	private void moveRealItemUnderMouse()
	{
		if (!viewing() || duplicateSpots.isEmpty() || client.getDraggedWidget() != null)
		{
			return;
		}
		Integer spot = overlay.spotAtMouse();
		Widget items = client.getWidget(InterfaceID.Bankmain.ITEMS);
		if (spot == null || items == null || items.getDynamicChildren() == null)
		{
			return;
		}
		for (Map.Entry<Integer, List<Integer>> e : duplicateSpots.entrySet())
		{
			int id = e.getKey();
			if (!e.getValue().contains(spot) || realSpot(id, e.getValue().get(0)) == spot)
			{
				continue;
			}
			for (Widget child : items.getDynamicChildren())
			{
				if (child != null && !child.isHidden() && child.getItemId() == id)
				{
					child.setOriginalX(ITEM_X + (spot % SectionBuilder.COLUMNS) * ITEM_W);
					child.setOriginalY((spot / SectionBuilder.COLUMNS) * ITEM_H);
					child.revalidate();
					fade(child, spot);
					realAt.put(id, spot);
					return;
				}
			}
		}
	}

	@Subscribe(priority = -100)
	public void onScriptPreFired(ScriptPreFired event)
	{
		// The game's STASH chart (script hidey_build): the server sends which units are filled as its 3 int arguments.
		// The client keeps them nowhere else, so remember them per account for the Clues tab.
		if (event.getScriptId() == STASH_CHART_BUILD)
		{
			int[] stack = client.getIntStack();
			int size = client.getIntStackSize();
			if (size >= 3)
			{
				String bits = stack[size - 3] + "," + stack[size - 2] + "," + stack[size - 1];
				configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_BITS, bits);
				configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_NOTICE_DONE, "true");
				clientThread.invokeLater(this::saveStashChartFilled); // after this script, while the chart has its data
				for (List<String[]> units : WikiLists.stash().values()) // the chart is now the latest word
				{
					for (String[] unit : units)
					{
						configManager.unsetRSProfileConfiguration(BankWindowExpansionConfig.GROUP,
							STASH_SEEN + StashUnits.objectId(unit[0]));
					}
				}
			}
		}
		if (event.getScriptId() == ScriptID.BANKMAIN_SEARCH_TOGGLE && active != null)
		{
			leave(); // searching, however it was started (Bank Tags closes its tag tab here too)
		}
		// Scroll height: the 9th int argument from the end of bankmain_finishbuilding
		if (viewing() && event.getScriptId() == ScriptID.BANKMAIN_FINISHBUILDING)
		{
			client.getIntStack()[client.getIntStackSize() - 9] = contentHeight();
		}
	}

	private int contentHeight()
	{
		return Math.max(calculatorHeight, (result.layout.length / SectionBuilder.COLUMNS) * ITEM_H + 4);
	}

	static final int ITEM_X = 51; // first column, as the bank lays it out (room for tag tabs on the left)
	private static final int ITEM_W = 48;
	private static final int ITEM_H = 36;

	/** Clicking a bank tab, a tag tab, Search, potion storage or group storage leaves our view, so they work as normal. */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		// Clicking a STASH unit in the world: its deposit/withdraw message then says which unit changed
		if (event.getMenuAction() != null && event.getMenuAction().name().startsWith("GAME_OBJECT")
			&& StashUnits.isStash(event.getId()))
		{
			clickedStash = event.getId();
		}
		if (!viewing() || event.getMenuOption() == null)
		{
			return;
		}
		String option = event.getMenuOption();
		boolean inBank = event.getParam1() >>> 16 == InterfaceID.BANKMAIN;
		if (inBank && (option.startsWith("View") || option.equals("Search")
			|| event.getParam1() == InterfaceID.Bankmain.POTIONSTORE_BUTTON || event.getParam1() == InterfaceID.Bankmain.GIM_STORAGE))
		{
			leave();
		}
	}

	// No exit on the bank's current-tab setting changing: the game resets it when the bank opens and when other
	// plugins (loadout filters) apply, which would drop the view. Clicking a bank tab is caught by its menu option.

	/** Bank opened while one of our tabs was open: rebuild it, so deposits and withdrawals since are included. */
	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (event.getGroupId() == InterfaceID.SHARED_BANK)
		{
			leave(); // group storage opened: next time the bank opens as normal
		}
		if (event.getGroupId() == InterfaceID.BANKMAIN && active != null)
		{
			calculatorEditing = false;
			Category c = active;
			clientThread.invokeLater(() ->
			{
				if (active == c && isEnabled(c) && !inPotionStorage() && bankTags.getActiveTag() == null)
				{
					open(c);
				}
				else if (active == c)
				{
					close();
				}
			});
		}
	}

	/** Client thread. Name, "Drink" action and equipment stats for each bank item; placeholders use their real item. */
	private List<SectionBuilder.BankItem> describe(Item[] items)
	{
		List<SectionBuilder.BankItem> out = new ArrayList<>(items.length);
		for (Item item : items)
		{
			int id = item.getId();
			if (id <= 0)
			{
				continue;
			}
			ItemComposition comp = itemManager.getItemComposition(id);
			int realId = comp.getPlaceholderTemplateId() != -1 ? comp.getPlaceholderId() : id;
			ItemComposition real = realId == id ? comp : itemManager.getItemComposition(realId);
			String[] actions = real.getInventoryActions();
			Set<String> actionSet = new HashSet<>();
			if (actions != null)
			{
				for (String a : actions)
				{
					if (a != null)
					{
						actionSet.add(a);
					}
				}
			}
			ItemStats stats = itemManager.getItemStats(realId);
			boolean placeholder = realId != id;
			SectionBuilder.BankItem bankItem = new SectionBuilder.BankItem(id, real.getName(),
				stats != null && stats.isEquipable() ? stats.getEquipment() : null,
				actionSet, stats != null ? stats.getWeight() : 0,
				placeholder ? 0 : item.getQuantity(), real.isTradeable(), itemManager.getItemPrice(realId), real.getHaPrice());
			if (actionSet.contains("Eat"))
			{
				bankItem.heal = healAmount(realId);
			}
			bankItem.realId = realId;
			out.add(bankItem);
		}
		return out;
	}

	private static final int[][] RUNE_POUCH_SLOTS = {
		{net.runelite.api.gameval.VarbitID.RUNE_POUCH_TYPE_1, net.runelite.api.gameval.VarbitID.RUNE_POUCH_QUANTITY_1},
		{net.runelite.api.gameval.VarbitID.RUNE_POUCH_TYPE_2, net.runelite.api.gameval.VarbitID.RUNE_POUCH_QUANTITY_2},
		{net.runelite.api.gameval.VarbitID.RUNE_POUCH_TYPE_3, net.runelite.api.gameval.VarbitID.RUNE_POUCH_QUANTITY_3},
		{net.runelite.api.gameval.VarbitID.RUNE_POUCH_TYPE_4, net.runelite.api.gameval.VarbitID.RUNE_POUCH_QUANTITY_4},
		{net.runelite.api.gameval.VarbitID.RUNE_POUCH_TYPE_5, net.runelite.api.gameval.VarbitID.RUNE_POUCH_QUANTITY_5},
		{net.runelite.api.gameval.VarbitID.RUNE_POUCH_TYPE_6, net.runelite.api.gameval.VarbitID.RUNE_POUCH_QUANTITY_6},
	};
	private static final int RUNEPOUCH_RUNE_ENUM = 982; // EnumID.RUNEPOUCH_RUNE: pouch rune type -> item id

	/**
	 * Client thread. The bank's items plus what's in your rune pouch (read from the game, wherever the pouch is):
	 * runes you also bank get the pouch's amount added, runes only in the pouch are added as items of their own.
	 */
	private List<SectionBuilder.BankItem> withRunePouch(List<SectionBuilder.BankItem> items)
	{
		Map<Integer, Integer> pouch = new HashMap<>();
		net.runelite.api.EnumComposition runes = client.getEnum(RUNEPOUCH_RUNE_ENUM);
		for (int[] slot : RUNE_POUCH_SLOTS)
		{
			int type = client.getVarbitValue(slot[0]);
			int amount = client.getVarbitValue(slot[1]);
			int id = type > 0 && amount > 0 && runes != null ? runes.getIntValue(type) : -1;
			if (id > 0)
			{
				pouch.merge(id, amount, Integer::sum);
			}
		}
		return withStorage(items, pouch, Storage.RUNE_POUCH);
	}

	private static final String SEED_VAULT = "seedVault"; // per account: "id:amount,..." as of the last visit

	/** The seed vault's contents only reach the client while it's open, so remember them for this account. */
	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.BANK || event.getContainerId() == InventoryID.INV || event.getContainerId() == InventoryID.WORN)
		{
			bankChanged = true; // see onClientTick
			return;
		}
		if (event.getContainerId() == COSTUME_ROOM)
		{
			clientThread.invokeAtTickEnd(this::rememberCostumeRoom); // once the window's title is up to date too
			return;
		}
		if (event.getContainerId() != InventoryID.SEED_VAULT)
		{
			return;
		}
		Map<Integer, Integer> vault = new java.util.TreeMap<>();
		for (Item item : event.getItemContainer().getItems())
		{
			if (item.getId() > 0 && item.getQuantity() > 0
				&& itemManager.getItemComposition(item.getId()).getPlaceholderTemplateId() == -1)
			{
				vault.merge(item.getId(), item.getQuantity(), Integer::sum);
			}
		}
		configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, SEED_VAULT, Storage.encode(vault));
	}

	// The costume room's items, as the game's own window reads them (it marks them as another inventory: 0x8000)
	private static final int COSTUME_ROOM = InventoryID.POH_COSTUMES | 0x8000;
	private static final int COSTUME_BOXES = 3301; // enum: each box's list of items -> its name in the window's title
	private static final int MENAGERIE_PETS = 985; // enum: bit in the menagerie's varps -> pet
	private static final String HOUSE = "house_"; // per account and box: "id:amount,..." as of the last visit
	private Map<Integer, Integer> costumeBoxOf; // item -> its box (that box's list)

	/** Client thread. Item -> the costume room box it goes in, by the game's own lists. */
	private Map<Integer, Integer> costumeBoxOf()
	{
		if (costumeBoxOf == null)
		{
			Map<Integer, Integer> out = new HashMap<>();
			net.runelite.api.EnumComposition members = client.getEnum(EnumID.POH_COSTUME_MEMBERS);
			net.runelite.api.EnumComposition alternate = client.getEnum(EnumID.POH_COSTUME_ALTERNATE);
			net.runelite.api.EnumComposition alternates = client.getEnum(EnumID.POH_COSTUME_ALTERNATES);
			for (int box : client.getEnum(COSTUME_BOXES).getKeys())
			{
				for (int costume : client.getEnum(box).getIntVals())
				{
					int set = members.getIntValue(costume);
					out.putIfAbsent(costume, box);
					for (int piece : set > 0 ? client.getEnum(set).getIntVals() : new int[]{costume})
					{
						out.putIfAbsent(piece, box);
						out.putIfAbsent(alternate.getIntValue(piece), box);
						int others = alternates.getIntValue(piece);
						for (int other : others > 0 ? client.getEnum(others).getIntVals() : new int[0])
						{
							out.putIfAbsent(other, box);
						}
					}
				}
			}
			costumeBoxOf = out;
		}
		return costumeBoxOf;
	}

	/** Client thread. The costume room's contents only reach the client while you look in it, so remember them. */
	private void rememberCostumeRoom()
	{
		net.runelite.api.ItemContainer container = client.getItemContainer(COSTUME_ROOM);
		if (container == null)
		{
			return;
		}
		try
		{
			Map<Integer, Integer> listed = new HashMap<>();
			for (Item item : container.getItems())
			{
				if (item.getId() > 0 && item.getQuantity() > 0)
				{
					listed.merge(item.getId(), item.getQuantity(), Integer::sum);
				}
			}
			CostumeRoom.seen(listed, costumeBoxOf(), openCostumeBox()).forEach((box, items) ->
				configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, HOUSE + box, Storage.encode(items)));
		}
		catch (RuntimeException e)
		{
			log.warn("Couldn't read the costume room", e);
		}
	}

	/** Client thread. The box whose window is open, by its title ("Cape Rack (3 / 75)"), or null. */
	private Integer openCostumeBox()
	{
		net.runelite.api.widgets.Widget frame = client.getWidget(InterfaceID.PohCostumes.FRAME);
		net.runelite.api.widgets.Widget[] parts = frame == null || frame.isHidden() ? null : frame.getDynamicChildren();
		net.runelite.api.EnumComposition boxes = client.getEnum(COSTUME_BOXES);
		for (net.runelite.api.widgets.Widget part : parts == null ? new net.runelite.api.widgets.Widget[0] : parts)
		{
			String title = part == null || part.getText() == null ? "" : net.runelite.client.util.Text.removeTags(part.getText());
			for (int box : boxes.getKeys())
			{
				if (title.startsWith(boxes.getStringValue(box) + " ("))
				{
					return box;
				}
			}
		}
		return null;
	}

	private static final String TOOL_STORES = "house_tools"; // per account: the stores' object ids
	private static final int HOUSE_LOADS = 5; // ticks a house gets to finish loading before the look
	private boolean toolStoresChecked; // since building mode was turned on
	private int toolStoresIn = HOUSE_LOADS; // ticks until the look

	/**
	 * Client thread, every tick. Which tool stores you built: one look each time you turn building mode on, once the
	 * house has loaded. Only your own house has building mode (a friend's house looks the same otherwise).
	 */
	private void rememberToolStores()
	{
		net.runelite.api.WorldView world = client.getVarbitValue(net.runelite.api.gameval.VarbitID.POH_BUILDING_MODE) == 1
			? client.getTopLevelWorldView() : null;
		if (world == null || !world.isInstance()) // off, or not in the house
		{
			toolStoresChecked = false;
			toolStoresIn = HOUSE_LOADS;
			return;
		}
		if (toolStoresChecked || client.getWidget(InterfaceID.POH_LOADING, 0) != null || --toolStoresIn > 0)
		{
			return;
		}
		toolStoresChecked = true;
		if (world.getScene() == null
			|| world.players().stream().anyMatch(p -> p != client.getLocalPlayer())) // nobody visits in building mode
		{
			return;
		}
		Set<Integer> seen = new java.util.TreeSet<>();
		for (net.runelite.api.Tile[][] level : world.getScene().getTiles())
		{
			for (net.runelite.api.Tile[] column : level)
			{
				for (net.runelite.api.Tile tile : column)
				{
					if (tile == null)
					{
						continue;
					}
					List<net.runelite.api.TileObject> objects = new ArrayList<>();
					objects.add(tile.getWallObject());
					objects.add(tile.getDecorativeObject());
					objects.add(tile.getGroundObject());
					if (tile.getGameObjects() != null)
					{
						objects.addAll(java.util.Arrays.asList(tile.getGameObjects()));
					}
					for (net.runelite.api.TileObject object : objects)
					{
						if (object != null && ToolStore.isStore(object.getId()))
						{
							seen.add(object.getId());
						}
					}
				}
			}
		}
		if (seen.isEmpty())
		{
			return; // none in sight says little: the workshop may be on another floor
		}
		String saved = seen.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
		if (!saved.equals(configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, TOOL_STORES)))
		{
			configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, TOOL_STORES, saved);
			log.debug("Tool stores in your house: {}", saved);
		}
	}

	private boolean houseFailed; // already in the log

	/** Client thread. The items plus what's in your house: the costume room as last seen, its tool stores and pets. */
	private List<SectionBuilder.BankItem> withHouse(List<SectionBuilder.BankItem> items)
	{
		try
		{
			Map<Integer, Integer> house = new HashMap<>();
			for (int box : client.getEnum(COSTUME_BOXES).getKeys())
			{
				Storage.decode(configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, HOUSE + box))
					.forEach((id, n) -> house.merge(id, n, Integer::sum));
			}
			String stores = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, TOOL_STORES);
			ToolStore.tools(ToolStore.parse(stores)).forEach(house::putIfAbsent);
			// The same three numbers, 32, 31 and 31 pets, as the game's own list of your menagerie
			int[] pets = {client.getVarpValue(net.runelite.api.gameval.VarPlayerID.PRAYER20),
				client.getVarpValue(net.runelite.api.gameval.VarPlayerID.MENAGERIE_CONTENTS2),
				client.getVarpValue(net.runelite.api.gameval.VarPlayerID.MENAGERIE_CONTENTS3)};
			for (int pet : Storage.menageriePets(pets))
			{
				int id = client.getEnum(MENAGERIE_PETS).getIntValue(pet);
				if (id > 0)
				{
					house.putIfAbsent(id, 1);
				}
			}
			return withStorage(items, house, Storage.HOUSE);
		}
		catch (RuntimeException e)
		{
			if (!houseFailed)
			{
				log.warn("Couldn't add what's in the house; showing the bank only", e);
			}
			houseFailed = true;
			return items;
		}
	}

	private boolean potionsChanged; // potion storage changed since the open tab was built

	/** Potions put in storage (or its amounts arriving after the bank opened) don't change the bank itself. */
	@Subscribe
	public void onVarbitChanged(net.runelite.api.events.VarbitChanged event)
	{
		if (java.util.Arrays.stream(Mixology.HOPPER).anyMatch(paste -> paste[1] == event.getVarbitId()))
		{
			clientThread.invokeAtTickEnd(this::rememberHopper); // (leaving may empty it: by then the minigame's window is gone too)
		}
		if (active != null && Storage.isPotionVarp(event.getVarpId())
			&& (active == Category.FAVOURITES || Storage.POTION_STORAGE.shownIn(active, java.util.Collections.emptyList())))
		{
			potionsChanged = true;
		}
	}

	private static final String MIXOLOGY_HOPPER = "mixologyHopper"; // per account: "id:amount,..." of paste, as last seen

	/** Client thread. The paste in Mastering Mixology's hopper; the minigame's own window shows when you're there. */
	private Map<Integer, Integer> mixologyHopper()
	{
		return Mixology.hopper(client::getVarbitValue, client.getWidget(InterfaceID.MmOverlay.CONTENT) != null,
			Storage.decode(configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, MIXOLOGY_HOPPER)));
	}

	private void rememberHopper()
	{
		if (client.getGameState() == net.runelite.api.GameState.LOGGED_IN)
		{
			configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, MIXOLOGY_HOPPER, Storage.encode(mixologyHopper()));
		}
	}

	private boolean potionStorageFailed; // already in the log: the tab is rebuilt often

	/** Client thread. The seed vault, potion storage and house too, in the tabs that show them. */
	private List<SectionBuilder.BankItem> withStored(Category category, java.util.Collection<String> favourites,
		List<SectionBuilder.BankItem> items)
	{
		if (Storage.SEED_VAULT.shownIn(category, favourites))
		{
			items = withStorage(items, Storage.decode(
				configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, SEED_VAULT)), Storage.SEED_VAULT);
		}
		if (Storage.POTION_STORAGE.shownIn(category, favourites))
		{
			items = withPotionStorage(items);
		}
		if (Storage.MIXOLOGY.shownIn(category, favourites))
		{
			items = withStorage(items, mixologyHopper(), Storage.MIXOLOGY);
		}
		if (Storage.HOUSE.shownIn(category, favourites))
		{
			items = withHouse(items);
		}
		return items;
	}

	/** Client thread. Herblore must work whatever potion storage says: if it can't be read, the items as they were. */
	private List<SectionBuilder.BankItem> withPotionStorage(List<SectionBuilder.BankItem> items)
	{
		try
		{
			return withStorage(items, readPotionStorage(), Storage.POTION_STORAGE);
		}
		catch (RuntimeException e)
		{
			if (!potionStorageFailed)
			{
				log.warn("Couldn't read potion storage; showing the bank only", e);
			}
			potionStorageFailed = true;
		}
		return items;
	}

	/** Client thread, not from inside a game script. What's in potion storage, by the game's own scripts; reading only. */
	private Map<Integer, Integer> readPotionStorage()
	{
		Map<Integer, Integer> out = new HashMap<>();
		for (int listId : new int[]{EnumID.POTIONSTORE_POTIONS, EnumID.POTIONSTORE_UNFINISHED_POTIONS})
		{
			for (int potionId : client.getEnum(listId).getIntVals())
			{
				client.runScript(ScriptID.POTIONSTORE_DOSES, potionId);
				int doses = client.getIntStack()[0];
				if (doses <= 0)
				{
					continue;
				}
				client.runScript(ScriptID.POTIONSTORE_WITHDRAW_DOSES, potionId);
				int withdraw = client.getIntStack()[0];
				net.runelite.api.EnumComposition sizes = client.getEnum(potionId);
				if (sizes == null)
				{
					continue;
				}
				int[] itemByDose = {sizes.getIntValue(1), sizes.getIntValue(2), sizes.getIntValue(3), sizes.getIntValue(4)};
				Storage.potionItems(doses, withdraw, itemByDose).forEach((id, n) -> out.merge(id, n, Integer::sum));
			}
		}
		int vials = client.getVarpValue(net.runelite.api.gameval.VarPlayerID.POTIONSTORE_VIALS);
		if (vials > 0)
		{
			out.merge(ItemID.VIAL_EMPTY, vials, Integer::sum);
		}
		return out;
	}

	/** The items plus what's stored elsewhere: added to the amount of what you also bank, the rest as items of their own. */
	private List<SectionBuilder.BankItem> withStorage(List<SectionBuilder.BankItem> items, Map<Integer, Integer> pouch,
		Storage storage)
	{
		if (pouch.isEmpty())
		{
			return items;
		}
		List<SectionBuilder.BankItem> out = new ArrayList<>();
		for (SectionBuilder.BankItem b : items)
		{
			Integer extra = pouch.get(b.realId);
			if (extra == null)
			{
				out.add(b);
				continue;
			}
			pouch.remove(b.realId);
			if (b.quantity == 0)
			{
				pouch.put(b.realId, extra); // banked as a placeholder only: shown as a pouch rune instead
				continue;
			}
			SectionBuilder.BankItem sum = new SectionBuilder.BankItem(b.id, b.name, b.stats, b.actions, b.weight,
				(int) Math.min(Integer.MAX_VALUE, (long) b.quantity + extra), b.tradeable, b.gePrice, b.haPrice);
			sum.realId = b.realId;
			sum.inPouch = extra;
			sum.storage = storage;
			sum.heal = b.heal;
			out.add(sum);
		}
		for (Map.Entry<Integer, Integer> e : pouch.entrySet())
		{
			ItemComposition comp = itemManager.getItemComposition(e.getKey());
			SectionBuilder.BankItem rune = storage == Storage.HOUSE
				? describe(new Item[]{new Item(e.getKey(), e.getValue())}).get(0) // gear: the tabs sort it by its stats
				: new SectionBuilder.BankItem(e.getKey(), comp.getName(), null,
				new HashSet<>(), 0, e.getValue(), comp.isTradeable(), itemManager.getItemPrice(e.getKey()), comp.getHaPrice());
			rune.inPouch = e.getValue();
			rune.storage = storage;
			out.add(rune);
		}
		return out;
	}

	private final Map<String, Integer> nameToId = new HashMap<>();

	/** Item id for an exact item name, via RuneLite's item search (tradeable items), cached. */
	private int itemIdForName(String name)
	{
		return nameToId.computeIfAbsent(name.toLowerCase(), n ->
		{
			for (ItemPrice p : itemManager.search(name))
			{
				if (p.getName().equalsIgnoreCase(name))
				{
					return p.getId();
				}
			}
			return -1;
		});
	}

	/** Client thread. Hitpoints a food heals at the player's current levels, from RuneLite's item stats. */
	private int healAmount(int itemId)
	{
		try
		{
			Effect effect = itemStatChanges.get(itemId);
			if (effect == null)
			{
				return 0;
			}
			StatsChanges changes = effect.calculate(client);
			for (StatChange change : changes.getStatChanges())
			{
				if (change.getStat() != null && "Hitpoints".equals(change.getStat().getName()))
				{
					return change.getTheoretical();
				}
			}
		}
		catch (RuntimeException e)
		{
			// unknown food: sorts last
		}
		return 0;
	}

	@Inject
	private ChatMessageManager chatMessageManager;

	/** Bump with each update that has something to tell; null for none. Shown once per account. */
	private static final String UPDATE_ID = "2026-12-30";
	private static final String[] UPDATE_LINES = {
		"New Calculator tab! Pick a skill to see how much xp is in your bank.",
	};

	/** The test build ("(Beta)" in its name): shows the planned update message on every reload, as a preview. */
	private boolean isBeta()
	{
		PluginDescriptor d = getClass().getAnnotation(PluginDescriptor.class);
		return d != null && d.name().endsWith("(Beta)");
	}

	private boolean updateMessagePending;

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			toolStoresIn = HOUSE_LOADS; // the house isn't all there yet
		}
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			updateMessagePending = true; // next login: check once
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		rememberToolStores();
		// First tick in game: the account's own settings are loaded by now
		if (!updateMessagePending)
		{
			return;
		}
		updateMessagePending = false;
		if (UPDATE_ID == null || !config.updateMessages())
		{
			return;
		}
		boolean beta = isBeta();
		if (!beta && UPDATE_ID.equals(configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, "updateMessageSeen")))
		{
			return;
		}
		if (!beta)
		{
			configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, "updateMessageSeen", UPDATE_ID);
		}
		for (int i = 0; i < UPDATE_LINES.length; i++)
		{
			// In dark blue, so it stands out from game messages
			String text = (i == 0 ? (beta ? "(beta preview) " : "") + "Bank Skilling - Recipes updated: " : "") + UPDATE_LINES[i];
			chatMessageManager.queue(QueuedMessage.builder().type(ChatMessageType.GAMEMESSAGE)
				.runeLiteFormattedMessage(net.runelite.client.util.ColorUtil.wrapWithColorTag(text, new java.awt.Color(0, 0, 170))).build());
		}
	}

	/**
	 * Cost of one High Level Alchemy cast. From GE (1 nature rune, plus 5 fire runes without a fire staff), also
	 * written into the "cost per cast" setting so it's visible there; or the user's own cost from that setting.
	 */
	private long alchCastCost(boolean ironman)
	{
		if (!config.alchNatureGe())
		{
			return Math.max(0, config.alchNaturePrice());
		}
		// Ironman: rune shop prices (the runes' store value), as they can't buy them on the GE
		long ge = ironman
			? itemManager.getItemComposition(ItemID.NATURERUNE).getPrice()
				+ (config.alchFireRunes() ? 5L * itemManager.getItemComposition(ItemID.FIRERUNE).getPrice() : 0)
			: itemManager.getItemPrice(ItemID.NATURERUNE) + (config.alchFireRunes() ? 5L * itemManager.getItemPrice(ItemID.FIRERUNE) : 0);
		if (ge > 0 && ge != config.alchNaturePrice())
		{
			configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "alchNaturePrice", (int) ge);
		}
		return ge;
	}

	/**
	 * The "Alch: ironman" setting, set by itself when the account type detected changes (any ironman type can't use
	 * the GE), so a change made by hand stays until you log in on the other kind of account.
	 */
	private boolean alchIronman()
	{
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			String detected = String.valueOf(client.getVarbitValue(net.runelite.api.gameval.VarbitID.IRONMAN) != 0);
			if (!detected.equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP, "alchIronmanDetected")))
			{
				configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "alchIronmanDetected", detected);
				configManager.setConfiguration(BankWindowExpansionConfig.GROUP, "alchIronman", detected);
				return Boolean.parseBoolean(detected);
			}
		}
		return config.alchIronman();
	}

	/** STASH unit clicked last (object ID), or -1. */
	private int clickedStash = -1;

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE || clickedStash == -1)
		{
			return;
		}
		String m = event.getMessage();
		if (m.equals("You deposit your items into the STASH unit.") || m.equals("You withdraw your items from the STASH unit."))
		{
			configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_SEEN + clickedStash,
				m.startsWith("You deposit") ? "1" : "0");
			clickedStash = -1;
		}
	}

	// [proc,hidey_buildlists]: the chart's build step, with the filled data as its 3 int arguments on the stack
	// ([clientscript,hidey_build] 1475 runs first, but as an event its arguments aren't on the stack)
	private static final int STASH_CHART_BUILD = 1477;
	private static final String STASH_BITS = "stashChartBits";
	private static final String STASH_SEEN = "stashSeen_";

	private static final String STASH_CHART_FILLED = "stashChartFilled";
	private static final String STASH_NOTICE_DONE = "stashNoticeDone"; // chart opened: no "Open the STASH chart" notice

	/** Client thread, chart open: which units the game says are filled right now (object IDs), saved per account. */
	private void saveStashChartFilled()
	{
		int[] bits = stashChartBits();
		List<String> filled = new ArrayList<>();
		for (List<String[]> units : WikiLists.stash().values())
		{
			for (String[] unit : units)
			{
				int objectId = StashUnits.objectId(unit[0]);
				if (objectId > 0)
				{
					client.runScript(ScriptID.WATSON_STASH_UNIT_CHECK, objectId, bits[0], bits[1], bits[2]);
					int[] stack = client.getIntStack();
					if (stack[0] == 1 && stack[1] == 1)
					{
						filled.add(String.valueOf(objectId));
					}
				}
			}
		}
		configManager.setRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_CHART_FILLED, String.join(",", filled));
	}

	/** The filled-state arguments the STASH chart was last opened with on this account (0s if never). */
	private int[] stashChartBits()
	{
		int[] bits = new int[3];
		String v = configManager.getRSProfileConfiguration(BankWindowExpansionConfig.GROUP, STASH_BITS);
		if (v != null)
		{
			String[] p = v.split(",");
			for (int i = 0; i < 3 && i < p.length; i++)
			{
				try
				{
					bits[i] = Integer.parseInt(p[i].trim());
				}
				catch (NumberFormatException e)
				{
					// leave 0
				}
			}
		}
		return bits;
	}

	@Subscribe
	public void onClientTick(ClientTick tick)
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		if (bank == null || bank.isHidden())
		{
			pickerCategory = null;
			potionStorageOpen = false;
			calculatorEditing = false; // next time a click withdraws
			calculatorOpen = null;
			calculatorHad.clear();
			bankChanged = false; // it's built again when the bank opens
			return;
		}
		potionStorageOpen = inPotionStorage();
		if (potionStorageOpen)
		{
			pickerCategory = null;
		}
		if (active != null && (potionStorageOpen || bankTags.getActiveTag() != null))
		{
			close(); // opened some other way than by a click on it (a hotkey, another plugin)
		}
		if (potionsChanged && active != null && client.getItemContainer(InventoryID.BANK) != null)
		{
			potionsChanged = false;
			bankChanged = false;
			refresh();
		}
		else if (bankChanged)
		{
			bankChanged = false;
			if (active == Category.CALCULATOR && viewing() && client.getItemContainer(InventoryID.BANK) != null)
			{
				refresh(); // its amounts, xp and goals go by what's banked
			}
		}
		moveRealItemUnderMouse();
		followBankedXpSidebar();
	}
}
