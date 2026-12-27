package com.marvinight.bankexpansion;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.widgets.Widget;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** A click that lands while a frame is being drawn must still find the buttons (or it walks and closes the bank). */
public class OverlayClicksTest
{
	private static boolean bankOpen = true;

	private static Widget bank()
	{
		return (Widget) Proxy.newProxyInstance(Widget.class.getClassLoader(), new Class[]{Widget.class}, (p, m, a) ->
			m.getName().equals("getBounds") ? new Rectangle(10, 10, 480, 330) : m.getReturnType() == boolean.class ? false
				: m.getReturnType() == int.class ? 0 : null);
	}

	private static Client client()
	{
		return (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class[]{Client.class}, (p, m, a) ->
		{
			switch (m.getName())
			{
				case "getWidget":
					return bankOpen ? bank() : null;
				case "getGameState":
					return GameState.LOGGED_IN;
				case "getCanvasWidth":
					return 1000;
				default:
					return m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? 0 : null;
			}
		});
	}

	@Test
	public void buttonsStayClickableWhileTheNextFrameIsDrawn()
	{
		bankOpen = true;
		BankWindowExpansionOverlay[] overlay = new BankWindowExpansionOverlay[1];
		Point button = new Point(520, 40);
		boolean[] check = new boolean[1];
		int[] checked = new int[1];
		BankWindowExpansionPlugin plugin = new BankWindowExpansionPlugin()
		{
			@Override
			List<Category> enabledCategories()
			{
				if (check[0]) // half-way through drawing a frame
				{
					assertTrue(overlay[0].isBankShown());
					assertEquals(Category.HERBLORE, overlay[0].buttonAt(button));
					assertTrue(overlay[0].inPanel(button));
					checked[0]++;
				}
				return Collections.singletonList(Category.HERBLORE);
			}

			@Override
			boolean isShowLockButton()
			{
				return false;
			}
		};
		overlay[0] = new BankWindowExpansionOverlay(client(), plugin, null, null);
		Graphics2D g = new BufferedImage(1000, 600, BufferedImage.TYPE_INT_ARGB).createGraphics();
		overlay[0].render(g);
		check[0] = true;
		overlay[0].render(g);
		assertEquals(1, checked[0]);

		bankOpen = false; // closed: nothing may be taken any more
		overlay[0].render(g);
		assertFalse(overlay[0].isBankShown());
		assertNull(overlay[0].buttonAt(button));
		assertFalse(overlay[0].inPanel(button));
	}
}
