package com.marvinight.bankexpansion;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.ScriptID;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.banktags.BankTagsService;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** When a plugin tab closes by itself, and when it leaves the bank's items alone. */
public class BankViewTest
{
	private final int[] stack = {-1, 7};
	private boolean bankWidgets = true;
	private String activeTag;
	private BankWindowExpansionPlugin plugin;

	private static Object nothing(Class<?> type)
	{
		return type == boolean.class ? (Object) false : type == int.class ? (Object) 0 : null;
	}

	@SuppressWarnings("unchecked")
	private static <T> T stub(Class<T> type, Map<String, java.util.function.Function<Object[], Object>> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, (p, m, a) ->
			answers.containsKey(m.getName()) ? answers.get(m.getName()).apply(a) : nothing(m.getReturnType()));
	}

	private void set(String field, Object value) throws Exception
	{
		Field f = BankWindowExpansionPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(plugin, value);
	}

	@Before
	public void openTab() throws Exception
	{
		plugin = new BankWindowExpansionPlugin();
		Map<String, java.util.function.Function<Object[], Object>> c = new HashMap<>();
		c.put("getIntStack", a -> stack);
		c.put("getIntStackSize", a -> 2);
		c.put("getWidget", a -> bankWidgets ? stub(Widget.class, new HashMap<>()) : null);
		set("client", stub(Client.class, c));
		Map<String, java.util.function.Function<Object[], Object>> t = new HashMap<>();
		t.put("getActiveTag", a -> activeTag);
		set("bankTags", stub(BankTagsService.class, t));
		set("active", Category.HERBLORE);
		set("result", SectionBuilder.build(Category.HERBLORE, new java.util.ArrayList<>()));
		set("positions", new HashMap<>(Map.of(7, 0)));
	}

	private void click(String option, int component)
	{
		Map<String, java.util.function.Function<Object[], Object>> e = new HashMap<>();
		e.put("getOption", a -> option);
		e.put("getParam1", a -> component);
		plugin.onMenuOptionClicked(new MenuOptionClicked(stub(MenuEntry.class, e)));
	}

	private int filterAnswer()
	{
		stack[0] = -1;
		ScriptCallbackEvent e = new ScriptCallbackEvent();
		e.setEventName("bankSearchFilter");
		plugin.onScriptCallbackEvent(e);
		return stack[0];
	}

	@Test
	public void potionStorageAndGroupStorageButtonsCloseTheTab() throws Exception
	{
		click("Potion store", InterfaceID.Bankmain.POTIONSTORE_BUTTON);
		assertNull(plugin.getActive());
		openTab();
		click("Group storage", InterfaceID.Bankmain.GIM_STORAGE);
		assertNull(plugin.getActive());
	}

	@Test
	public void tagTabsBankTabsAndSearchCloseTheTab() throws Exception
	{
		for (String option : new String[]{"View tag tab", "View tab", "View all items", "Search"})
		{
			openTab();
			click(option, InterfaceID.Bankmain.ITEMS_CONTAINER);
			assertNull(option, plugin.getActive());
		}
		openTab();
		plugin.onScriptPreFired(new ScriptPreFired(ScriptID.BANKMAIN_SEARCH_TOGGLE));
		assertNull(plugin.getActive());
	}

	@Test
	public void withdrawingKeepsTheTabOpen()
	{
		click("Withdraw-1", InterfaceID.Bankmain.ITEMS);
		assertEquals(Category.HERBLORE, plugin.getActive());
	}

	@Test
	public void groupStorageOpeningClosesTheTab()
	{
		WidgetLoaded e = new WidgetLoaded();
		e.setGroupId(InterfaceID.SHARED_BANK);
		plugin.onWidgetLoaded(e);
		assertNull(plugin.getActive());
	}

	@Test
	public void onlyFiltersTheOwnBankAndNeverUnderATagTab()
	{
		assertEquals(1, filterAnswer());
		activeTag = "slayer";
		assertEquals(-1, filterAnswer());
		activeTag = null;
		bankWidgets = false; // group storage
		assertEquals(-1, filterAnswer());
	}

	/** Herblore with a broken or strange potion storage: the bank's own items, as if there were none. */
	private void assertBankOnly(Map<String, java.util.function.Function<Object[], Object>> game) throws Exception
	{
		set("client", stub(Client.class, game));
		java.lang.reflect.Method m = BankWindowExpansionPlugin.class.getDeclaredMethod("withPotionStorage", java.util.List.class);
		m.setAccessible(true);
		java.util.List<SectionBuilder.BankItem> bank = java.util.Collections.singletonList(
			new SectionBuilder.BankItem(2, "Ranarr potion (unf)", null, new java.util.HashSet<>(), 0, 4, true, 0, 0));
		assertEquals(bank, m.invoke(plugin, bank));
	}

	@Test
	public void herbloreStillWorksWhenPotionStorageCannotBeRead() throws Exception
	{
		assertBankOnly(new HashMap<>()); // the game has no such lists

		Map<String, java.util.function.Function<Object[], Object>> game = new HashMap<>();
		game.put("getEnum", a -> stub(net.runelite.api.EnumComposition.class, Map.of("getIntVals", b -> new int[]{1})));
		game.put("runScript", a ->
		{
			throw new IllegalStateException("scripts changed");
		});
		assertBankOnly(game);

		for (int[] answer : new int[][]{{}, {-5}, {0}, {99}}) // no answer, nonsense, empty, an impossible size
		{
			game.put("runScript", a -> null);
			game.put("getIntStack", a -> answer);
			assertBankOnly(game);
		}
	}

	private static net.runelite.api.EnumComposition list(int other, int... values)
	{
		return stub(net.runelite.api.EnumComposition.class, Map.of("getIntVals", a -> values, "getKeys", a -> values,
			"getIntValue", a -> other, "getStringValue", a -> (int) a[0] == 3290 ? "Armour Case" : "Cape Rack"));
	}

	private Object call(String method) throws Exception
	{
		java.lang.reflect.Method m = BankWindowExpansionPlugin.class.getDeclaredMethod(method);
		m.setAccessible(true);
		return m.invoke(plugin);
	}

	@Test
	public void costumeRoomBoxesAreToldApartByTheGamesListsAndTheWindowTitle() throws Exception
	{
		Map<Integer, net.runelite.api.EnumComposition> enums = new HashMap<>();
		enums.put(3301, list(-1, 3290, 3292));
		enums.put(3290, list(-1, 4071));
		enums.put(3292, list(-1, 1052));
		// 4071 is a set of two pieces; every piece has one alternate (made up)
		enums.put(3077, stub(net.runelite.api.EnumComposition.class, Map.of("getIntValue", a -> (int) a[0] == 4071 ? 77 : -1)));
		enums.put(77, list(-1, 4071, 4069));
		enums.put(3303, stub(net.runelite.api.EnumComposition.class, Map.of("getIntValue", a -> (int) a[0] == 1052 ? 1053 : -1)));
		enums.put(3304, stub(net.runelite.api.EnumComposition.class, Map.of("getIntValue", a -> (int) a[0] == 4069 ? 78 : -1)));
		enums.put(78, list(-1, 4504));
		Widget title = stub(Widget.class, Map.of("getText", a -> "<col=ff981f>Cape Rack (3 / 75)</col>"));
		Widget frame = stub(Widget.class, Map.of("getDynamicChildren", a -> new Widget[]{stub(Widget.class, new HashMap<>()), title}));
		Map<String, java.util.function.Function<Object[], Object>> game = new HashMap<>();
		game.put("getEnum", a -> enums.get((int) a[0]));
		game.put("getWidget", a -> frame);
		set("client", stub(Client.class, game));

		@SuppressWarnings("unchecked")
		Map<Integer, Integer> boxOf = (Map<Integer, Integer>) call("costumeBoxOf");
		for (int id : new int[]{4071, 4069, 4504})
		{
			assertEquals((Integer) 3290, boxOf.get(id));
		}
		assertEquals((Integer) 3292, boxOf.get(1052));
		assertEquals((Integer) 3292, boxOf.get(1053));
		assertEquals(3292, call("openCostumeBox"));
		game.put("getWidget", a -> null);
		assertNull(call("openCostumeBox"));
	}

	@Test
	public void toolStoresAreLookedUpOncePerTimeBuildingModeIsTurnedOn() throws Exception
	{
		int[] mode = {1};
		int[] looks = {0};
		boolean[] loadingScreen = {true};
		net.runelite.api.Scene scene = stub(net.runelite.api.Scene.class, Map.of("getTiles", a ->
		{
			looks[0]++;
			return new net.runelite.api.Tile[0][][];
		}));
		net.runelite.api.IndexedObjectSet<?> nobody = stub(net.runelite.api.IndexedObjectSet.class,
			Map.of("stream", a -> java.util.stream.Stream.empty()));
		net.runelite.api.WorldView house = stub(net.runelite.api.WorldView.class,
			Map.of("isInstance", a -> true, "getScene", a -> scene, "players", a -> nobody));
		Map<String, java.util.function.Function<Object[], Object>> game = new HashMap<>();
		game.put("getVarbitValue", a -> mode[0]);
		game.put("getTopLevelWorldView", a -> house);
		game.put("getWidget", a -> loadingScreen[0] ? stub(Widget.class, new HashMap<>()) : null);
		set("client", stub(Client.class, game));

		ticks(20);
		assertEquals(0, looks[0]); // still loading
		loadingScreen[0] = false;
		ticks(4);
		assertEquals(0, looks[0]);
		ticks(1);
		assertEquals(1, looks[0]);
		ticks(500);
		assertEquals(1, looks[0]);
		mode[0] = 0;
		ticks(10);
		assertEquals(1, looks[0]);
		mode[0] = 1;
		ticks(500);
		assertEquals(2, looks[0]);
	}

	private void ticks(int n) throws Exception
	{
		for (int i = 0; i < n; i++)
		{
			call("rememberToolStores");
		}
	}
}
