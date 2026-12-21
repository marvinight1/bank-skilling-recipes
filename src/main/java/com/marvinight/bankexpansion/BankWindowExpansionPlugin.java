package com.marvinight.bankexpansion;

import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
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
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStats;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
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

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			Category c = overlay.buttonAt(e.getPoint());
			if (c != null)
			{
				e.consume();
				clientThread.invokeLater(() -> toggle(c));
			}
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (overlay.buttonAt(e.getPoint()) != null)
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (overlay.buttonAt(e.getPoint()) != null)
			{
				e.consume();
			}
			return e;
		}
	};

	@Override
	protected void startUp()
	{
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
	}

	@Override
	protected void shutDown()
	{
		mouseManager.unregisterMouseListener(mouse);
		overlayManager.remove(overlay);
		clientThread.invokeLater(() ->
		{
			if (active != null && active.tag().equals(bankTagsService.getActiveTag()))
			{
				bankTagsService.closeBankTag();
			}
			active = null;
			result = null;
			for (Category c : Category.values())
			{
				tagManager.unregisterTag(c.tag());
				layoutManager.removeLayout(c.tag());
				configManager.unsetConfiguration(BTL_GROUP, "layout_" + c.tag());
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
			case GEAR:
				return config.tabGear();
			case PRAYER:
				return config.tabPrayer();
			case WEIGHT:
				return config.tabWeight();
			case AMMO:
				return config.tabAmmo();
			case POTIONS:
				return config.tabPotions();
			case FOOD:
				return config.tabFood();
			case RUNES:
				return config.tabRunes();
			case TELEPORTS:
				return config.tabTeleports();
			case JEWELLERY:
				return config.tabJewellery();
			case HERBLORE:
				return config.tabHerblore();
			case FARMING:
				return config.tabFarming();
			case SKILLING:
				return config.tabSkilling();
			case COSMETIC:
				return config.tabCosmetic();
			default:
				return true;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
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

		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		if (bank == null)
		{
			return;
		}
		SectionBuilder.Result built = SectionBuilder.build(category, describe(bank.getItems()), config.gearPerSlot());
		result = built;
		active = category;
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
			out.add(new SectionBuilder.BankItem(id, real.getName(),
				stats != null && stats.isEquipable() ? stats.getEquipment() : null,
				actionSet, stats != null ? stats.getWeight() : 0));
		}
		return out;
	}

	@Subscribe
	public void onClientTick(ClientTick tick)
	{
		if (active == null)
		{
			return;
		}
		// Bank closed, or the player switched to another tag tab: forget our category
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		if (bank == null || bank.isHidden() || !active.tag().equals(bankTagsService.getActiveTag()))
		{
			active = null;
			result = null;
		}
	}
}
