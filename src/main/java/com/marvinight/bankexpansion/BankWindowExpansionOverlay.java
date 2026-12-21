package com.marvinight.bankexpansion;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayPriority;

/**
 * Draws the category bar beside the bank and the labelled bars across the empty header rows of the active category.
 * Drawing only; clicks are handled by the plugin's mouse listener using {@link #buttonAt}.
 */
class BankWindowExpansionOverlay extends Overlay
{
	private static final int BUTTON_W = 96;
	private static final int BUTTON_H = 24;
	private static final int GAP = 4;
	private static final Color BUTTON_BG = new Color(62, 53, 41, 235);
	private static final Color BUTTON_BG_ACTIVE = new Color(120, 84, 30, 240);
	private static final Color BUTTON_BORDER = new Color(20, 17, 13);
	private static final Color BUTTON_TEXT = new Color(255, 152, 31);
	private static final Color BAR_BG = new Color(40, 34, 26, 215);
	private static final Color BAR_LINE = new Color(255, 152, 31, 170);

	private final Client client;
	private final BankWindowExpansionPlugin plugin;

	// Button rectangles from the last frame, in canvas coordinates
	private final Map<Category, Rectangle> buttons = new LinkedHashMap<>();

	@Inject
	BankWindowExpansionOverlay(Client client, BankWindowExpansionPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(OverlayPriority.HIGH);
	}

	Category buttonAt(java.awt.Point p)
	{
		for (Map.Entry<Category, Rectangle> e : buttons.entrySet())
		{
			if (e.getValue().contains(p))
			{
				return e.getKey();
			}
		}
		return null;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		buttons.clear();
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		if (bank == null || bank.isHidden())
		{
			return null;
		}
		// The bank's outer layer can span the whole screen in resizable mode; attach to the visible window frame
		Widget frame = client.getWidget(InterfaceID.Bankmain.FRAME);
		Rectangle bounds = frame != null && !frame.isHidden() ? frame.getBounds() : bank.getBounds();
		if (bounds.width <= 0 || bounds.width >= client.getCanvasWidth() - 10)
		{
			Widget items = client.getWidget(InterfaceID.Bankmain.ITEMS_CONTAINER);
			if (items != null)
			{
				bounds = items.getBounds();
			}
		}

		drawSideBar(g, bounds);
		drawHeaders(g);
		return null;
	}

	private void drawSideBar(Graphics2D g, Rectangle bank)
	{
		int x = bank.x + bank.width + GAP;
		if (x + BUTTON_W > client.getCanvasWidth())
		{
			x = bank.x - GAP - BUTTON_W; // no room on the right: attach on the left instead
		}
		x = Math.max(0, Math.min(x, client.getCanvasWidth() - BUTTON_W));
		int y = bank.y + 40;
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		Category active = plugin.getActive();
		for (Category c : plugin.enabledCategories())
		{
			Rectangle r = new Rectangle(x, y, BUTTON_W, BUTTON_H);
			buttons.put(c, r);
			g.setColor(c == active ? BUTTON_BG_ACTIVE : BUTTON_BG);
			g.fill(r);
			g.setColor(BUTTON_BORDER);
			g.draw(r);
			g.setColor(c == active ? Color.WHITE : BUTTON_TEXT);
			int tx = r.x + (r.width - fm.stringWidth(c.label)) / 2;
			int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
			g.drawString(c.label, tx, ty);
			y += BUTTON_H + GAP;
		}
	}

	private void drawHeaders(Graphics2D g)
	{
		SectionBuilder.Result result = plugin.getResult();
		if (plugin.getActive() == null || result == null || result.headers.isEmpty())
		{
			return;
		}
		Widget container = client.getWidget(InterfaceID.Bankmain.ITEMS_CONTAINER);
		Widget items = client.getWidget(InterfaceID.Bankmain.ITEMS);
		if (container == null || items == null || items.getDynamicChildren() == null)
		{
			return;
		}

		// Find where row 0 sits on screen from any item we placed (handles scrolling and the bank's own offsets)
		int rowH = 36;
		Integer originY = null;
		for (Widget child : items.getDynamicChildren())
		{
			if (child == null || child.isHidden() || child.getItemId() <= 0)
			{
				continue;
			}
			Integer pos = result.positionOf.get(child.getItemId());
			if (pos == null)
			{
				continue;
			}
			originY = child.getCanvasLocation().getY() - (pos / SectionBuilder.COLUMNS) * rowH;
			break;
		}
		if (originY == null)
		{
			return;
		}

		// Clip to the visible scrolling area: the scrollbar spans exactly the visible height of the items
		Rectangle view = container.getBounds();
		Widget scrollbar = client.getWidget(InterfaceID.Bankmain.SCROLLBAR);
		if (scrollbar != null && !scrollbar.isHidden() && scrollbar.getHeight() > 0)
		{
			Rectangle sb = scrollbar.getBounds();
			view = new Rectangle(view.x, sb.y, view.width, sb.height);
		}
		Shape oldClip = g.getClip();
		g.setClip(view);
		g.setFont(FontManager.getRunescapeBoldFont());
		FontMetrics fm = g.getFontMetrics();
		for (SectionBuilder.Header h : result.headers)
		{
			int y = originY + h.row * rowH + 6;
			int barH = 22;
			if (y + barH < view.y || y > view.y + view.height)
			{
				continue;
			}
			int x = view.x + 4;
			int w = view.width - 24; // leave the scrollbar visible
			g.setColor(BAR_BG);
			g.fillRect(x, y, w, barH);
			g.setColor(BAR_LINE);
			g.setStroke(new BasicStroke(1));
			g.drawLine(x, y + barH, x + w, y + barH);
			g.setColor(BUTTON_TEXT);
			g.drawString(h.title, x + 8, y + (barH + fm.getAscent() - fm.getDescent()) / 2);
		}
		g.setClip(oldClip);
	}
}
