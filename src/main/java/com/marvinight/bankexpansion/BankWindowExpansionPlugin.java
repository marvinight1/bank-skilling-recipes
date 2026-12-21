package com.marvinight.bankexpansion;

import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.ClientTick;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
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
import net.runelite.client.plugins.itemstats.Effect;
import net.runelite.client.plugins.itemstats.ItemStatChanges;
import net.runelite.client.plugins.itemstats.StatChange;
import net.runelite.client.plugins.itemstats.StatsChanges;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * A category bar beside the bank. Picking a category shows those bank items in a virtual bank tag with an automatic
 * layout: labelled bars and lined-up rows (potions by dose, herbs by stage, gear by style and slot, best first).
 * Display only: nothing in the real bank is moved, and withdrawing works exactly as normal.
 */
@Slf4j
@PluginDescriptor(
	name = "Bank Window Expansion",
	description = "Category bar beside the bank: gear, potions and herblore in labelled, lined-up rows",
	tags = {"bank", "sort", "category", "potions", "herblore", "gear", "layout", "sections"}
)
@PluginDependency(BankTagsPlugin.class)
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
	private BankTagsService bankTagsService;

	@Inject
	private TagManager tagManager;

	@Inject
	private LayoutManager layoutManager;

	@Inject
	private BankWindowExpansionOverlay overlay;

	@Inject
	private BankWindowExpansionConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ItemStatChanges itemStatChanges;

	// The "Bank Tag Layouts" Plugin Hub plugin lays out any tab RuneLite doesn't know as a saved tab, which flattens
	// our rows. It has a per-tab "layout disabled" setting; we set it for our own virtual tabs only.
	private static final String BTL_GROUP = "banktaglayouts";
	private static final String BTL_DISABLED = "DISABLED";

	@Provides
	BankWindowExpansionConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BankWindowExpansionConfig.class);
	}

	@Getter
	private volatile Category active;

	@Getter
	private volatile SectionBuilder.Result result;

	/** Boss list shown next to the side bar while picking a boss for the Boss BiS tab. */
	@Getter
	private volatile boolean pickerOpen;

	@Getter
	private volatile int pickerScroll;

	@Getter
	private final List<String> bosses = WikiLists.bosses();

	private boolean ours(java.awt.Point p)
	{
		return overlay.buttonAt(p) != null || overlay.inPanel(p);
	}

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			Category c = overlay.buttonAt(e.getPoint());
			String boss = overlay.bossAt(e.getPoint());
			if (c != null)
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
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (ours(e.getPoint()))
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (ours(e.getPoint()))
			{
				e.consume();
			}
			return e;
		}
	};

	private final MouseWheelListener wheel = e ->
	{
		if (pickerOpen && overlay.inPicker(e.getPoint()))
		{
			int max = Math.max(0, bosses.size() - overlay.visibleBossRows());
			pickerScroll = Math.max(0, Math.min(max, pickerScroll + e.getWheelRotation() * 3));
			e.consume();
		}
		else if (overlay.inPanel(e.getPoint()))
		{
			e.consume(); // don't zoom the camera from the panel
		}
		return e;
	};

	/** Client thread. Boss BiS opens the boss list; other tabs toggle as usual. */
	private void click(Category c)
	{
		if (c == Category.BIS)
		{
			pickerOpen = !pickerOpen;
			String boss = config.bisBoss();
			if (pickerOpen && !boss.isEmpty() && active != Category.BIS)
			{
				open(Category.BIS);
			}
			return;
		}
		pickerOpen = false;
		toggle(c);
	}

	/** Client thread. */
	private void pickBoss(String boss)
	{
		configManager.setConfiguration(BankWindowExpansionConfig.GROUP, BankWindowExpansionConfig.BIS_BOSS, boss);
		pickerOpen = false;
		open(Category.BIS);
	}

	String selectedBoss()
	{
		return config.bisBoss();
	}

	@Override
	protected void startUp()
	{
		running = true;
		for (Category c : Category.values())
		{
			configManager.setConfiguration(BTL_GROUP, "layout_" + c.tag(), BTL_DISABLED);
		}
		for (Category c : Category.values())
		{
			tagManager.registerTag(c.tag(), id ->
			{
				SectionBuilder.Result r = result;
				return active == c && r != null && r.itemIds.contains(id);
			});
		}
		overlayManager.add(overlay);
		mouseManager.registerMouseListener(mouse);
		mouseManager.registerMouseWheelListener(wheel);
	}

	@Override
	protected void shutDown()
	{
		mouseManager.unregisterMouseListener(mouse);
		mouseManager.unregisterMouseWheelListener(wheel);
		overlayManager.remove(overlay);
		running = false;
		pickerOpen = false;
		// Clean up right away, not later on the client thread: when the plugin is reloaded, a delayed cleanup would
		// run after the new copy's startUp and undo it (unregistering its tabs and handing them to Bank Tag Layouts).
		Category wasActive = active;
		active = null;
		result = null;
		for (Category c : Category.values())
		{
			tagManager.unregisterTag(c.tag());
			layoutManager.removeLayout(c.tag());
			configManager.unsetConfiguration(BTL_GROUP, "layout_" + c.tag());
		}
		clientThread.invokeLater(() ->
		{
			if (wasActive != null && wasActive.tag().equals(bankTagsService.getActiveTag()))
			{
				bankTagsService.closeBankTag();
			}
		});
	}

	/** Tabs switched on in the plugin settings, in side-bar order. */
	List<Category> enabledCategories()
	{
		List<Category> out = new ArrayList<>();
		for (Category c : Category.values())
		{
			if (isEnabled(c))
			{
				out.add(c);
			}
		}
		return out;
	}

	private boolean isEnabled(Category c)
	{
		switch (c)
		{
			case MELEE:
				return config.tabMelee();
			case RANGED:
				return config.tabRanged();
			case MAGIC:
				return config.tabMagic();
			case BIS:
				return config.tabBossBis();
			case PRAYER:
				return config.tabPrayer();
			case AMMO:
				return config.tabAmmo();
			case POTIONS:
				return config.tabPotions();
			case FOOD:
				return config.tabFood();
			case RUNES:
				return config.tabRunes();
			case WEIGHT:
				return config.tabWeight();
			case AGILITY:
				return config.tabAgility();
			case CONSTRUCTION:
				return config.tabConstruction();
			case COOKING:
				return config.tabCooking();
			case CRAFTING:
				return config.tabCrafting();
			case FARMING:
				return config.tabFarming();
			case FIREMAKING:
				return config.tabFiremaking();
			case FISHING:
				return config.tabFishing();
			case FLETCHING:
				return config.tabFletching();
			case HERBLORE:
				return config.tabHerblore();
			case HUNTER:
				return config.tabHunter();
			case MAGIC_SKILL:
				return config.tabMagicEnchant();
			case MINING:
				return config.tabMining();
			case RUNECRAFT:
				return config.tabRunecraft();
			case SAILING:
				return config.tabSailing();
			case SLAYER:
				return config.tabSlayer();
			case SMITHING:
				return config.tabSmithing();
			case THIEVING:
				return config.tabThieving();
			case WOODCUTTING:
				return config.tabWoodcutting();
			case TELEPORTS:
				return config.tabTeleports();
			case JEWELLERY:
				return config.tabJewellery();
			case POH:
				return config.tabPoh();
			case COSMETIC:
				return config.tabCosmetic();
			case QUEST:
				return config.tabQuest();
			case CLUES:
				return config.tabClues();
			case UNTRADEABLE:
				return config.tabUntradeable();
			case ALCH:
				return config.tabAlch();
			case VALUABLE:
				return config.tabValuable();
			case PLACEHOLDERS:
				return config.tabPlaceholders();
			default:
				return true;
		}
	}

	/** Bank Tag Layouts must leave our virtual tabs alone; re-assert in case anything reset it. */
	private void keepBankTagLayoutsOff(Category c)
	{
		String key = "layout_" + c.tag();
		if (!BTL_DISABLED.equals(configManager.getConfiguration(BTL_GROUP, key)))
		{
			configManager.setConfiguration(BTL_GROUP, key, BTL_DISABLED);
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		// A bar of the open tab switched on/off: rebuild it
		if (BankWindowExpansionConfig.GROUP.equals(event.getGroup()) && event.getKey().startsWith("bar_") && active != null)
		{
			clientThread.invokeLater(() ->
			{
				if (active != null)
				{
					open(active);
				}
			});
		}
		// Someone (e.g. Bank Tag Layouts' "enable layout" menu on our tab) turned its layout back on: undo that
		if (BTL_GROUP.equals(event.getGroup()) && event.getKey().startsWith("layout_bwe-")
			&& !BTL_DISABLED.equals(event.getNewValue()) && running && byTag(event.getKey().substring(7)) != null)
		{
			configManager.setConfiguration(BTL_GROUP, event.getKey(), BTL_DISABLED);
			return;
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
		if (category == active)
		{
			active = null;
			result = null;
			bankTagsService.closeBankTag();
			return;
		}
		open(category);
	}

	/** Client thread. Builds and shows the category (also used to refresh it, e.g. after picking another boss). */
	private void open(Category category)
	{
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		if (bank == null)
		{
			return;
		}
		SectionBuilder.Options options = new SectionBuilder.Options();
		options.gearPerSlot = config.gearPerSlot();
		options.hideQuestRecipes = config.hideQuestRecipes();
		options.herbloreGhosts = config.herbloreGhosts();
		options.bisBoss = config.bisBoss().isEmpty() ? null : config.bisBoss();
		for (String key : Bars.keys(category))
		{
			if ("false".equals(configManager.getConfiguration(BankWindowExpansionConfig.GROUP, key)))
			{
				options.hiddenBars.add(key);
			}
		}
		// Cost of one High Level Alchemy cast at GE prices: 1 nature rune, plus 5 fire runes without a fire staff
		options.natureRunePrice = itemManager.getItemPrice(ItemID.NATURERUNE)
			+ (config.alchFireRunes() ? 5L * itemManager.getItemPrice(ItemID.FIRERUNE) : 0);
		SectionBuilder.Result built = SectionBuilder.build(category, describe(bank.getItems()), options);
		for (SectionBuilder.Ghost ghost : built.ghosts)
		{
			int itemId = itemIdForName(ghost.name);
			if (itemId > 0)
			{
				built.ghostItems.put(ghost.position, itemId);
			}
		}
		result = built;
		active = category;
		keepBankTagLayoutsOff(category);
		layoutManager.saveLayout(new Layout(category.tag(), built.layout));
		bankTagsService.openBankTag(category.tag(), BankTagsService.OPTION_HIDE_TAG_NAME);

		Layout applied = bankTagsService.getActiveLayout();
		if (applied == null || applied.size() != built.layout.length)
		{
			log.warn("Layout for {} not applied (active layout: {})", category.tag(), applied == null ? "none" : applied.size());
			client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
				"Bank Window Expansion: the row layout didn't apply. Another bank layout plugin (e.g. Bank Tag Layouts) may be overriding it.",
				null);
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
			out.add(bankItem);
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

	private volatile boolean running;

	private static Category byTag(String tag)
	{
		for (Category c : Category.values())
		{
			if (c.tag().equals(tag))
			{
				return c;
			}
		}
		return null;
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

	@Subscribe
	public void onClientTick(ClientTick tick)
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		boolean bankOpen = bank != null && !bank.isHidden();
		if (!bankOpen)
		{
			pickerOpen = false;
		}
		// Bank reopened on one of our tabs (Bank Tags remembers the last tab): rebuild it, so the bars come back
		// and anything deposited or withdrawn since is included
		if (bankOpen && active == null)
		{
			String tag = bankTagsService.getActiveTag();
			if (tag != null && tag.startsWith("bwe-"))
			{
				Category c = byTag(tag);
				if (c != null && isEnabled(c))
				{
					open(c);
				}
				else
				{
					bankTagsService.closeBankTag();
				}
			}
			return;
		}
		if (active == null)
		{
			return;
		}
		// Bank closed, or the player switched to another tag tab: forget our category
		if (!bankOpen || !active.tag().equals(bankTagsService.getActiveTag()))
		{
			active = null;
			result = null;
		}
	}
}
