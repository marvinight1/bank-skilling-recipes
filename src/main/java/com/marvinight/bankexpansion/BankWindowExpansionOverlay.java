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
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayPriority;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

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
	private static final Color LABEL_TEXT = new Color(200, 190, 170);
	private static final Color DISABLED_TEXT = new Color(125, 115, 100);
	private static final Color GHOST_X = new Color(200, 30, 30, 200);

	private final Client client;
	private final BankWindowExpansionPlugin plugin;

	// Clicks arrive on another thread than the one drawing. They only ever see the last finished frame's areas ("hits"),
	// never a half-drawn frame: otherwise a click in that split second goes to the game, which walks and closes the bank.
	private volatile HitAreas hits = new HitAreas();
	private HitAreas drawing = new HitAreas(); // the frame being drawn, published when done

	private final ItemManager itemManager;
	private final TooltipManager tooltipManager;

	@Inject
	BankWindowExpansionOverlay(Client client, BankWindowExpansionPlugin plugin, ItemManager itemManager,
		TooltipManager tooltipManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.itemManager = itemManager;
		this.tooltipManager = tooltipManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(OverlayPriority.HIGH);
	}

	Category buttonAt(java.awt.Point p)
	{
		for (Map.Entry<Category, Rectangle> e : hits.buttons.entrySet())
		{
			if (e.getValue().contains(p))
			{
				return e.getKey();
			}
		}
		return null;
	}

	/**
	 * True only while the bank is drawn with our panel. Clicks are taken only then: with the bank closed, last
	 * frame's button areas would otherwise swallow clicks on whatever is there now (the prayer book, the inventory).
	 */
	private volatile boolean bankShown;

	boolean isBankShown()
	{
		return bankShown;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		if (bank == null || bank.isHidden() || client.getGameState() != net.runelite.api.GameState.LOGGED_IN)
		{
			bankShown = false;
			hits = new HitAreas();
			return null;
		}
		drawing = new HitAreas();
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
		hits = drawing;
		bankShown = true;
		return null;
	}

	private static final int GROUP_H = 14;
	private static final Color MAKE_TEXT = new Color(120, 230, 120);

	/** The text, shortened with a "." if it's wider than maxW. */
	private static String fit(FontMetrics fm, String text, int maxW)
	{
		while (fm.stringWidth(text) > maxW && text.length() > 3)
		{
			text = text.substring(0, text.length() - 2) + ".";
		}
		return text;
	}
	private static final Color NA_TEXT = new Color(120, 110, 95, 160);
	private static final Color REQ_TEXT = new Color(235, 80, 70);
	private static final Color GROUP_TEXT = new Color(200, 190, 170);
	private static final int PICKER_W = 170;
	private static final int PICKER_ROW = 16;

	private int visibleBossRows = 1;

	// Background panel joined to the bank (looks like a wider bank, swallows near-miss clicks)
	private static final Color PANEL_BG = new Color(62, 53, 41);
	private static final Color PANEL_EDGE = new Color(30, 26, 20);
	private static final Color PANEL_HIGHLIGHT = new Color(90, 78, 60);

	boolean inPanel(java.awt.Point p)
	{
		Rectangle r = hits.panelBounds;
		return r != null && r.contains(p) || inPicker(p);
	}

	/** Calculator: what a click here does, or null. */
	String calculatorAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, String> e : hits.calculatorButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return calculatorEditingAt(p) ? "none" : null;
	}

	/** Giants' Foundry is being edited and this is part of it: no click here may withdraw. */
	boolean calculatorEditingAt(java.awt.Point p)
	{
		Rectangle r = hits.calculatorEditing;
		return r != null && r.contains(p) && !inPicker(p) && buttonAt(p) == null;
	}

	int[] barMoveAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, int[]> e : hits.barButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	String starAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, String> e : hits.starButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	/** A dragged list item can land here: on a list bar's item, its title, or a free slot in its rows. */
	private boolean listDropOk(int spot)
	{
		SectionBuilder.Result r = plugin.getResult();
		if (r == null)
		{
			return false;
		}
		if (r.listItemAt.containsKey(spot) || r.listHeader.containsKey(spot / SectionBuilder.COLUMNS))
		{
			return true;
		}
		for (int row = spot / SectionBuilder.COLUMNS; row >= 0; row--)
		{
			final int fr = row;
			if (r.listHeader.containsKey(fr))
			{
				return r.layout.length > spot && r.layout[spot] == -1;
			}
			if (r.headers.stream().anyMatch(h -> h.row == fr))
			{
				return false;
			}
		}
		return false;
	}

	/** Calculator: items of rows that are left out are faded. */
	private static float solidItem(SectionBuilder.Result result, int position)
	{
		return result.calculator == null ? 1 : result.calculator.solidItem(position);
	}

	/** A small picture at the bottom right of an item slot, for where (else) the item is: rune pouch, seed vault... */
	private void drawStorageBadge(Graphics2D g, Storage storage, int px, int py)
	{
		if (storage.icon != null)
		{
			// Drawn for this size: scaling would blur it. In the corner, however small it is
			g.drawImage(storage.icon, px + 38 - storage.icon.getWidth(), py + 32 - storage.icon.getHeight(), null);
			return;
		}
		java.awt.image.BufferedImage icon = itemManager.getImage(storage.iconItemId);
		if (icon != null)
		{
			g.drawImage(icon, px + 22, py + 18, 16, 14, null);
		}
	}

	/** A small five-pointed star, filled (starred) or outlined. */
	private static void drawStar(Graphics2D g, int cx, int cy, int r, boolean filled, Color c)
	{
		java.awt.Polygon star = new java.awt.Polygon();
		for (int i = 0; i < 10; i++)
		{
			double a = Math.PI / 2 + i * Math.PI / 5;
			double rr = i % 2 == 0 ? r : r * 0.45;
			star.addPoint((int) Math.round(cx + rr * Math.cos(a)), (int) Math.round(cy - rr * Math.sin(a)));
		}
		g.setColor(Color.BLACK);
		g.translate(1, 1);
		g.drawPolygon(star);
		g.translate(-1, -1);
		g.setColor(c);
		if (filled)
		{
			g.fillPolygon(star);
		}
		g.drawPolygon(star);
	}

	String barHideAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, String> e : hits.barHideButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	boolean seedsButtonAt(java.awt.Point p)
	{
		Rectangle r = hits.seedsButton;
		return r != null && r.contains(p);
	}

	boolean hiddenHeaderAt(java.awt.Point p)
	{
		Rectangle r = hits.hiddenHeader;
		return r != null && r.contains(p);
	}

	String unhideAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, String> e : hits.unhideButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	String hideAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, String> e : hits.hideButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	// Grid placement from the last frame, for the plugin to find the spot under the mouse
	private volatile Rectangle lastView;
	private volatile int lastOriginX;
	private volatile int lastOriginY;

	/** Layout spot (row * 8 + column) at a point anywhere in the view (gaps between items count), or null. */
	Integer spotAt(java.awt.Point p)
	{
		Rectangle view = lastView;
		if (view == null || !view.contains(p))
		{
			return null;
		}
		int dx = p.x - lastOriginX + 6;
		int dy = p.y - lastOriginY;
		if (dx < 0 || dy < 0 || dx / 48 >= SectionBuilder.COLUMNS)
		{
			return null;
		}
		return (dy / 36) * SectionBuilder.COLUMNS + dx / 48;
	}

	int[] emptyRowAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, int[]> e : hits.emptyRowButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	String resetAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, String> e : hits.resetButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	Integer favButtonAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, Integer> e : hits.favButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	/** Layout spot (row * 8 + column) under the mouse, or null. */
	Integer spotAtMouse()
	{
		net.runelite.api.Point m = client.getMouseCanvasPosition();
		Rectangle view = lastView;
		if (m == null || view == null || !view.contains(m.getX(), m.getY()))
		{
			return null;
		}
		int dx = m.getX() - lastOriginX;
		int dy = m.getY() - lastOriginY;
		if (dx < 0 || dy < 0 || dx % 48 >= 36 || dy % 36 >= 32 || dx / 48 >= SectionBuilder.COLUMNS)
		{
			return null;
		}
		return (dy / 36) * SectionBuilder.COLUMNS + dx / 48;
	}

	boolean lockAt(java.awt.Point p)
	{
		Rectangle r = hits.lockButton;
		return r != null && r.contains(p);
	}

	int[] moveAt(java.awt.Point p)
	{
		for (Map.Entry<Rectangle, int[]> e : hits.moveButtons.entrySet())
		{
			if (e.getKey().contains(p))
			{
				return e.getValue();
			}
		}
		return null;
	}

	boolean inPicker(java.awt.Point p)
	{
		Rectangle r = hits.pickerBounds;
		return r != null && r.contains(p);
	}

	String bossAt(java.awt.Point p)
	{
		for (Map.Entry<String, Rectangle> e : hits.bossRows.entrySet())
		{
			if (e.getValue().contains(p))
			{
				return e.getKey();
			}
		}
		return null;
	}

	int visibleBossRows()
	{
		return visibleBossRows;
	}

	private void drawSideBar(Graphics2D g, Rectangle bank)
	{
		java.util.List<Category> tabs = plugin.enabledCategories();
		if (tabs.isEmpty())
		{
			return;
		}
		int groups = 0;
		String last = null;
		for (Category c : tabs)
		{
			if (!c.group.equals(last))
			{
				groups++;
				last = c.group;
			}
		}
		// Shrink buttons to fit the bank's height if there are many tabs
		int available = bank.height - 8;
		int buttonH = BUTTON_H;
		int gap = GAP;
		int lockRows = plugin.isShowLockButton() ? 1 : 0;
		while (buttonH > 14 && (tabs.size() + lockRows) * (buttonH + gap) + groups * GROUP_H + lockRows * 6 > available)
		{
			buttonH--;
			if (gap > 1 && buttonH % 3 == 0)
			{
				gap--;
			}
		}

		int x = bank.x + bank.width + GAP;
		boolean right = x + BUTTON_W <= client.getCanvasWidth();
		if (!right)
		{
			x = bank.x - GAP - BUTTON_W; // no room on the right: attach on the left instead
		}
		x = Math.max(0, Math.min(x, client.getCanvasWidth() - BUTTON_W));
		// Panel: from the bank's edge to just past the buttons, full bank height, styled like the bank frame
		int panelX = right ? bank.x + bank.width : x - GAP - 2;
		int panelW = right ? x + BUTTON_W + GAP + 2 - panelX : bank.x - panelX;
		Rectangle panelBounds = new Rectangle(panelX, bank.y, Math.max(panelW, BUTTON_W), bank.height);
		g.setColor(PANEL_BG);
		drawing.panelBounds = panelBounds;
		g.fill(panelBounds);
		g.setColor(PANEL_EDGE);
		g.drawRect(panelBounds.x, panelBounds.y, panelBounds.width - 1, panelBounds.height - 1);
		g.setColor(PANEL_HIGHLIGHT);
		g.drawRect(panelBounds.x + 1, panelBounds.y + 1, panelBounds.width - 3, panelBounds.height - 3);
		int y = bank.y + 4;
		Category active = plugin.getActive();
		last = null;
		Rectangle bisButton = null;
		boolean blocked = plugin.isPotionStorageOpen(); // a plugin can't close it for you: greyed out until you do
		net.runelite.api.Point bm = client.getMouseCanvasPosition();
		if (blocked && bm != null && panelBounds.contains(bm.getX(), bm.getY()) && !client.isMenuOpen())
		{
			tooltipManager.add(new Tooltip("Close potion storage first"));
		}
		for (Category c : tabs)
		{
			if (!c.group.equals(last))
			{
				g.setFont(FontManager.getRunescapeSmallFont());
				g.setColor(GROUP_TEXT);
				g.drawString(c.group, x + 2, y + GROUP_H - 3);
				y += GROUP_H;
				last = c.group;
			}
			Rectangle r = new Rectangle(x, y, BUTTON_W, buttonH);
			drawing.buttons.put(c, r);
			if (c == plugin.getPickerCategory())
			{
				bisButton = r;
			}
			boolean on = c == active || c == plugin.getPickerCategory();
			Category tabDrag = plugin.getTabDrag();
			if (tabDrag != null)
			{
				// Moving a tab: it stays lit, and a tab of its group under the mouse lights up as where it goes
				net.runelite.api.Point dm = client.getMouseCanvasPosition();
				on = c == tabDrag || dm != null && r.contains(dm.getX(), dm.getY()) && c.group.equals(tabDrag.group);
			}
			if (!blocked && c == Category.FAVOURITES && plugin.isEditRows() && client.getDraggedWidget() == null)
			{
				// Editing: how to fill Favourites, on hover
				net.runelite.api.Point tm = client.getMouseCanvasPosition();
				if (tm != null && r.contains(tm.getX(), tm.getY()) && !client.isMenuOpen())
				{
					tooltipManager.add(new Tooltip("Your own tab</br>Right-click: add your inventory as a loadout section</br>"
						+ "Drag bank items onto this button to add them"));
				}
			}
			if (client.getDraggedWidget() != null || plugin.getFavDragKey() != null)
			{
				// Dragging an item: the tab button under the mouse lights up as a place to drop it
				net.runelite.api.Point dm = client.getMouseCanvasPosition();
				on |= dm != null && r.contains(dm.getX(), dm.getY());
			}
			on &= !blocked;
			g.setColor(on ? BUTTON_BG_ACTIVE : BUTTON_BG);
			g.fill(r);
			g.setColor(BUTTON_BORDER);
			g.draw(r);
			g.setFont(FontManager.getRunescapeSmallFont());
			FontMetrics fm = g.getFontMetrics();
			String label = c.label;
			if ((c == Category.BIS || c == Category.MINIGAMES || c == Category.CALCULATOR) && c == active && !plugin.selectedPick(c).isEmpty())
			{
				label = plugin.selectedPick(c);
			}
			if (c == Category.BANKED_XP && c == active && plugin.getLinkedSkill() != null)
			{
				label = "Linked: " + plugin.getLinkedSkill();
			}
			while (fm.stringWidth(label) > BUTTON_W - 6 && label.length() > 3)
			{
				label = label.substring(0, label.length() - 2) + ".";
			}
			g.setColor(blocked ? DISABLED_TEXT : c == active ? Color.WHITE : BUTTON_TEXT);
			int tx = r.x + (r.width - fm.stringWidth(label)) / 2;
			int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
			g.drawString(label, tx, ty);
			y += buttonH + gap;
		}

		// Lock: switches the row edit buttons (hide / move) on and off
		if (lockRows > 0)
		{
			// Pinned to the bottom of the panel (room for it is kept when the buttons shrink to fit)
			Rectangle lockButton = new Rectangle(x, Math.max(y + 6, bank.y + bank.height - 4 - buttonH), BUTTON_W, buttonH);
			drawing.lockButton = lockButton;
			boolean unlocked = plugin.isEditRows();
			g.setColor(unlocked ? BUTTON_BG_ACTIVE : BUTTON_BG);
			g.fill(lockButton);
			g.setColor(BUTTON_BORDER);
			g.draw(lockButton);
			g.setFont(FontManager.getRunescapeSmallFont());
			FontMetrics lfm = g.getFontMetrics();
			String text = unlocked ? "Rows: unlocked" : "Rows: locked";
			g.setColor(unlocked ? Color.WHITE : BUTTON_TEXT);
			g.drawString(text, lockButton.x + (lockButton.width - lfm.stringWidth(text)) / 2,
				lockButton.y + (lockButton.height + lfm.getAscent() - lfm.getDescent()) / 2);
			net.runelite.api.Point m = client.getMouseCanvasPosition();
			if (m != null && lockButton.contains(m.getX(), m.getY()))
			{
				tooltipManager.add(new Tooltip(unlocked ? "Lock rows: hide the hide/move buttons"
					: "Unlock rows: hover a row to hide or move it, or a bar title to move the bar"));
			}
		}

		if (plugin.isPickerOpen() && bisButton != null)
		{
			drawPicker(g, bank, right ? x + BUTTON_W + GAP : x - GAP - PICKER_W, bank.y + 4, bank.height - 8);
		}
	}

	private void drawPicker(Graphics2D g, Rectangle bank, int x, int y, int height)
	{
		x = Math.max(0, Math.min(x, client.getCanvasWidth() - PICKER_W));
		java.util.List<String> bosses = plugin.getBosses();
		Rectangle pickerBounds = new Rectangle(x, y, PICKER_W, height);
		g.setColor(new Color(30, 26, 20, 240));
		drawing.pickerBounds = pickerBounds;
		g.fill(pickerBounds);
		g.setColor(BUTTON_BORDER);
		g.draw(pickerBounds);
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		g.setColor(GROUP_TEXT);
		g.drawString(plugin.getPickerCategory() == Category.CALCULATOR ? "Pick a skill"
			: plugin.getPickerCategory() == Category.MINIGAMES ? "Pick a minigame (scroll)" : "Pick a boss (scroll)",
			x + 6, y + 13);
		int top = y + 18;
		visibleBossRows = Math.max(1, (height - 22) / PICKER_ROW);
		int start = Math.min(plugin.getPickerScroll(), Math.max(0, bosses.size() - visibleBossRows));
		Category pc = plugin.getPickerCategory();
		String selected = pc == null ? "" : plugin.selectedPick(pc);
		for (int i = start; i < bosses.size() && i < start + visibleBossRows; i++)
		{
			String boss = bosses.get(i);
			Rectangle r = new Rectangle(x + 2, top + (i - start) * PICKER_ROW, PICKER_W - 4, PICKER_ROW);
			drawing.bossRows.put(boss, r);
			if (boss.equals(selected))
			{
				g.setColor(BUTTON_BG_ACTIVE);
				g.fill(r);
			}
			String label = boss;
			while (fm.stringWidth(label) > r.width - 8 && label.length() > 3)
			{
				label = label.substring(0, label.length() - 2) + ".";
			}
			g.setColor(boss.equals(selected) ? Color.WHITE : BUTTON_TEXT);
			g.drawString(label, r.x + 4, r.y + PICKER_ROW - 4);
		}
	}

	/** The open list of hidden rows: two beside each other, two lines to an item row. */
	static void drawHiddenList(Graphics2D g, int originX, int originY, int rowH, Rectangle view, Map<Integer, String> hidden,
		java.awt.Point mouse, Map<Rectangle, String> buttons, java.util.function.Consumer<String> tooltip)
	{
		FontMetrics fm = g.getFontMetrics();
		int half = SectionBuilder.COLUMNS * 48 / 2;
		for (Map.Entry<Integer, String> e : hidden.entrySet())
		{
			int n = e.getKey() % SectionBuilder.HIDDEN_PER_ROW;
			int x = originX + n % 2 * half;
			int y = originY + e.getKey() / SectionBuilder.HIDDEN_PER_ROW * rowH + n / 2 * (rowH / 2);
			Rectangle r = new Rectangle(x + half - 56, y + 1, 44, rowH / 2 - 2);
			Rectangle seen = r.intersection(view);
			if (seen.isEmpty())
			{
				continue;
			}
			buttons.put(seen, e.getValue());
			boolean hover = mouse != null && seen.contains(mouse);
			int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
			String name = fit(fm, e.getValue(), half - 62);
			g.setColor(Color.BLACK);
			g.drawString(name, x + 1, ty + 1);
			g.setColor(LABEL_TEXT);
			g.drawString(name, x, ty);
			g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
			g.fill(r);
			g.setColor(BUTTON_BORDER);
			g.draw(r);
			g.setColor(hover ? Color.WHITE : BUTTON_TEXT);
			g.drawString("Show", r.x + (r.width - fm.stringWidth("Show")) / 2, ty);
			if (mouse != null && view.contains(mouse) && new Rectangle(x, r.y, half - 12, r.height).contains(mouse))
			{
				tooltip.accept("Show " + e.getValue() + " again"); // the whole name: a long one is cut off in the list
			}
		}
	}

	/** A row's name, with what you can make, the level you miss and what it costs under it, at the row's right end. */
	static void drawLabel(Graphics2D g, SectionBuilder.RowLabel l, int x, int y, int maxW, int rowH, boolean roomy)
	{
		FontMetrics small = g.getFontMetrics();
		String text = l.text;
		String second = null;
		String note = l.note;
		String cost = l.cost;
		boolean hasNote = note != null || l.warn != null;
		// One column left (herb rows with a raw item): "x12" instead of "can make 12", the level on a line of its own
		boolean narrow = l.column == SectionBuilder.COLUMNS - 1;
		if (narrow && note != null)
		{
			note = note.replace("can make ", "x");
		}
		// Herblore: the level goes under "can make" when they don't fit beside each other, and long names get two lines
		boolean stacked = narrow || roomy && note != null && l.warn != null
			&& small.stringWidth(note) + 6 + small.stringWidth(l.warn) > maxW;
		boolean thirdLine = cost != null || stacked && note != null && l.warn != null;
		if (cost != null && small.stringWidth(cost) > maxW)
		{
			cost = cost.replace(" coins", " gp");
		}
		if (small.stringWidth(text) > maxW && (!hasNote || roomy && !thirdLine))
		{
			// Long name: wrap onto two lines at a space
			int cut = -1;
			for (int i = text.indexOf(' '); i > 0; i = text.indexOf(' ', i + 1))
			{
				if (small.stringWidth(text.substring(0, i)) <= maxW)
				{
					cut = i;
				}
			}
			if (cut > 0)
			{
				second = text.substring(cut + 1);
				text = text.substring(0, cut);
			}
		}
		else if (small.stringWidth(text) > maxW)
		{
			// The second line is taken: drop what the row already shows ("... potion", "(...)")
			text = text.replaceAll("\\s*\\([^)]*\\)$", "").replaceAll(" potion$", "");
		}
		text = fit(small, text, maxW);
		second = second == null ? null : fit(small, second, maxW);
		String warn = l.warn == null ? null : narrow ? l.warn.replace("req ", "") : l.warn;
		boolean beside = note != null && warn != null && !stacked;
		// All lines end at the row's right edge, so rows with more items in them line up with the others
		int lines = 1 + (second != null ? 1 : 0) + (note != null ? 1 : 0) + (warn != null && !beside ? 1 : 0) + (cost != null ? 1 : 0);
		int right = x + maxW;
		int ty = y + (rowH + small.getAscent()) / 2 - 2 - (lines > 2 ? 11 : lines > 1 ? 6 : 0);
		line(g, text, right, ty, LABEL_TEXT);
		if (second != null)
		{
			ty += 12;
			line(g, second, right, ty, LABEL_TEXT);
		}
		if (note != null)
		{
			ty += 12;
			line(g, note, beside ? right - small.stringWidth(warn) - 6 : right, ty, MAKE_TEXT);
		}
		if (warn != null)
		{
			ty += beside ? 0 : note != null ? 11 : 12;
			line(g, warn, right, ty, REQ_TEXT);
		}
		if (cost != null)
		{
			line(g, cost, right, ty + (hasNote ? 11 : 12), l.costShort ? REQ_TEXT : MAKE_TEXT);
		}
	}

	private static void line(Graphics2D g, String s, int right, int y, Color color)
	{
		int x = right - g.getFontMetrics().stringWidth(s);
		g.setColor(Color.BLACK);
		g.drawString(s, x + 1, y + 1);
		g.setColor(color);
		g.drawString(s, x, y);
	}

	private static final String[] SEED = {
		"....##.",
		"..####.",
		".#####.",
		"######.",
		"######.",
		"#####..",
		".###..."};

	/** A small seed in the lower right corner of an item: you have seeds for this herb. Returns where. */
	static Rectangle drawSeed(Graphics2D g, int px, int py)
	{
		int x = px + 28;
		int y = py + 23;
		for (int pass = 0; pass < 2; pass++) // a dark edge first, so it stands out on the herb
		{
			for (int row = 0; row < SEED.length; row++)
			{
				for (int col = 0; col < SEED[row].length(); col++)
				{
					if (SEED[row].charAt(col) == '#')
					{
						g.setColor(pass == 0 ? Color.BLACK : col + row < 6 ? new Color(236, 200, 120) : new Color(190, 140, 66));
						g.fillRect(x + col - (pass == 0 ? 1 : 0), y + row - (pass == 0 ? 1 : 0), pass == 0 ? 3 : 1, pass == 0 ? 3 : 1);
					}
				}
			}
		}
		return new Rectangle(x - 4, y - 4, 14, 14);
	}

	/** Herblore's "Show seeds" button, on the title bar at y. Returns where. */
	static Rectangle drawSeedsButton(Graphics2D g, int originX, int y, boolean shown, java.awt.Point mouse)
	{
		Rectangle r = new Rectangle(originX + 5 * 48 + 4, y + 3, 70, 16);
		g.setColor(mouse != null && r.contains(mouse) ? BUTTON_BG_ACTIVE : BUTTON_BG);
		g.fill(r);
		g.setColor(BUTTON_BORDER);
		g.draw(r);
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		String text = shown ? "Hide seeds" : "Show seeds";
		g.setColor(BUTTON_TEXT);
		g.drawString(text, r.x + (r.width - fm.stringWidth(text)) / 2, r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2);
		g.setFont(FontManager.getRunescapeBoldFont());
		return r;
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
		int originX = 0;
		final int colW = 48;
		for (Widget child : items.getDynamicChildren())
		{
			if (child == null || child.isHidden() || child.getItemId() <= 0)
			{
				continue;
			}
			Integer pos = plugin.positionOf(child.getItemId());
			// Items with copies follow the mouse to their copy spots, so they don't mark where row 0 is
			if (pos == null || plugin.getDuplicateSpots().containsKey(child.getItemId()))
			{
				continue;
			}
			originY = child.getCanvasLocation().getY() - (pos / SectionBuilder.COLUMNS) * rowH;
			originX = child.getCanvasLocation().getX() - (pos % SectionBuilder.COLUMNS) * colW;
			break;
		}
		if (originY == null && result.calculator != null)
		{
			// Nothing of this skill in the bank itself: where the plugin would put the first item
			originX = items.getCanvasLocation().getX() + BankWindowExpansionPlugin.ITEM_X;
			originY = items.getCanvasLocation().getY() - items.getScrollY();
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
		lastView = view;
		lastOriginX = originX;
		lastOriginY = originY;
		Shape oldClip = g.getClip();
		g.setClip(view);
		// Copies: pictures of the item at its other spots (the real item sits at one of them, following the mouse)
		for (Map.Entry<Integer, java.util.List<Integer>> e : plugin.getDuplicateSpots().entrySet())
		{
			int id = e.getKey();
			Integer quantity = plugin.getQuantities().get(id);
			if (quantity == null)
			{
				continue; // not in the bank right now (e.g. this is the placeholder twin of a shown item)
			}
			int real = plugin.realSpot(id, e.getValue().get(0));
			// Same count as the bank shows on the real item (placeholders show 0)
			java.awt.image.BufferedImage icon = itemManager.getImage(id, quantity, true);
			for (int spot : e.getValue())
			{
				if (spot == real)
				{
					continue;
				}
				int px = originX + (spot % SectionBuilder.COLUMNS) * colW;
				int py = originY + (spot / SectionBuilder.COLUMNS) * rowH;
				java.awt.Composite oldComposite = g.getComposite();
				CalculatorView.solid(g, (quantity == 0 ? 0.5f : 1) * solidItem(result, spot));
				g.drawImage(icon, px, py, null);
				g.setComposite(oldComposite);
			}
		}
		// Items only in your rune pouch, seed vault, potion storage or house: with the amount there (not clickable: not banked)
		net.runelite.api.Point pm = client.getMouseCanvasPosition();
		for (Map.Entry<Integer, int[]> e : result.pouchOnly.entrySet())
		{
			int spot = e.getKey();
			int px = originX + (spot % SectionBuilder.COLUMNS) * colW;
			int py = originY + (spot / SectionBuilder.COLUMNS) * rowH;
			Storage storage = result.storedIn.getOrDefault(spot, Storage.RUNE_POUCH);
			java.awt.Composite solid = g.getComposite();
			boolean house = storage == Storage.HOUSE;
			// House: yours, but not here: faded like a bank placeholder, and no "1" on every piece
			CalculatorView.solid(g, (house ? 0.5f : 1) * solidItem(result, spot));
			g.drawImage(itemManager.getImage(e.getValue()[0], e.getValue()[1], !house || e.getValue()[1] > 1), px, py, null);
			if (!house)
			{
				CalculatorView.solid(g, solidItem(result, spot));
			}
			else
			{
				g.setComposite(solid);
			}
			if (storage != Storage.MIXOLOGY) // (the calculator says that one, beside the paste)
			{
				drawStorageBadge(g, storage, px, result.calculator == null ? py : py - 18);
			}
			g.setComposite(solid);
			if (storage == Storage.MIXOLOGY)
			{
				continue;
			}
			if (pm != null && new Rectangle(px, py, 36, 32).contains(pm.getX(), pm.getY()))
			{
				tooltipManager.add(new Tooltip(String.format("%s: %,d in your %s",
					itemManager.getItemComposition(e.getValue()[0]).getName(), e.getValue()[1], storage.where)));
			}
		}
		// Items you bank and also have stored there: the stored amount beside the bank's
		for (Map.Entry<Integer, Integer> e : result.pouchExtra.entrySet())
		{
			int spot = e.getKey();
			int px = originX + (spot % SectionBuilder.COLUMNS) * colW;
			int py = originY + (spot / SectionBuilder.COLUMNS) * rowH;
			Storage storage = result.storedIn.getOrDefault(spot, Storage.RUNE_POUCH);
			int n = e.getValue();
			// The pouch's amount, short so it stays clear of the pouch picture: 950, 6.2K, 12K, 1.5M
			String plus = (n < 1000 ? String.valueOf(n)
				: n < 10_000 ? String.format("%.1fK", n / 1000.0).replace(".0K", "K")
				: n < 1_000_000 ? (n / 1000) + "K"
				: String.format("%.1fM", n / 1_000_000.0).replace(".0M", "M"));
			CalculatorView.solid(g, solidItem(result, spot));
			if (storage != Storage.HOUSE || n > 1)
			{
				g.setFont(FontManager.getRunescapeSmallFont());
				g.setColor(Color.BLACK);
				g.drawString(plus, px + 1, py + 33);
				g.setColor(Color.CYAN);
				g.drawString(plus, px, py + 32);
			}
			drawStorageBadge(g, storage, px, result.calculator == null ? py : py - 18); // (up there: its corner has the amount needed)
			CalculatorView.solid(g, 1);
			if (pm != null && new Rectangle(px, py, 36, 32).contains(pm.getX(), pm.getY()))
			{
				tooltipManager.add(new Tooltip(String.format("%,d more in your %s", e.getValue(), storage.where)));
			}
		}
		// Soft backgrounds: rows you can make (green), raw/cooked food (red/green)
		for (Map.Entry<Integer, Integer> t : result.cellTints.entrySet())
		{
			int pos = t.getKey();
			g.setColor(new Color(t.getValue(), true));
			g.fillRect(originX + (pos % SectionBuilder.COLUMNS) * colW - 4, originY + (pos / SectionBuilder.COLUMNS) * rowH,
				colW - 4, rowH - 2);
		}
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
			// Span exactly the 8 item columns, so the bank tag tabs on the left stay visible
			int x = Math.max(view.x, originX - 6);
			int w = Math.min(SectionBuilder.COLUMNS * colW + 4, view.x + view.width - 20 - x);
			if (h.row == result.hiddenHeaderRow)
			{
				drawing.hiddenHeader = new Rectangle(x, Math.max(y, view.y), w, barH);
			}
			g.setColor(BAR_BG);
			g.fillRect(x, y, w, barH);
			g.setColor(BAR_LINE);
			g.setStroke(new BasicStroke(1));
			g.drawLine(x, y + barH, x + w, y + barH);
			g.setColor(BUTTON_TEXT);
			int ty = y + (barH + fm.getAscent() - fm.getDescent()) / 2;
			if (h.columns != null)
			{
				// One word centred above each item column
				for (int c = 0; c < h.columns.length; c++)
				{
					String word = h.columns[c];
					int cx = originX + c * colW + 18; // item icons are 36 wide
					// Too wide for its column: the small font, so neighbouring words don't run together
					boolean fits = fm.stringWidth(word) <= colW - 4;
					g.setFont(fits ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
					g.drawString(word, cx - g.getFontMetrics().stringWidth(word) / 2, ty);
				}
				g.setFont(FontManager.getRunescapeBoldFont());
				if (plugin.getActive() == Category.HERBLORE)
				{
					net.runelite.api.Point sm = client.getMouseCanvasPosition();
					drawing.seedsButton = drawSeedsButton(g, originX, y, "Seed".equals(h.columns[0]),
						sm == null ? null : new java.awt.Point(sm.getX(), sm.getY())).intersection(view);
				}
			}
			else
			{
				// Row edit mode: a "-" on the left hides just this bar (into the tab's hidden list, with a Show button)
				String barKey = plugin.isEditingRows() && (Bars.keyFor(plugin.getActive(), h.title) != null
					|| h.title.equals(SectionBuilder.STASH_CHART_NOTICE)) ? SectionBuilder.barHideName(h.title) : null;
				int titleX = x + 8;
				int place = result.calculator == null || !plugin.isEditRows() || result.calculator.movable.size() < 2 ? -1 : result.calculator.movable.indexOf(h.row);
				if (place >= 0)
				{
					// The calculator's bars have buttons on the right: the arrows go before the title
					net.runelite.api.Point am = client.getMouseCanvasPosition();
					for (int dir = -1; dir <= 1; dir += 2)
					{
						if (dir < 0 ? place == 0 : place == result.calculator.movable.size() - 1)
						{
							continue;
						}
						Rectangle r = new Rectangle(x + 4, y + (dir < 0 ? 1 : 11), 14, 9);
						Rectangle seen = r.intersection(view);
						if (seen.isEmpty())
						{
							continue;
						}
						drawing.barButtons.put(seen, new int[]{h.row, dir});
						g.setColor(am != null && seen.contains(am.getX(), am.getY()) ? BUTTON_BG_ACTIVE : BUTTON_BG);
						g.fill(r);
						g.setColor(BUTTON_BORDER);
						g.draw(r);
						g.setColor(Color.WHITE);
						int tip = dir < 0 ? r.y + 2 : r.y + 7;
						int base = dir < 0 ? r.y + 7 : r.y + 2;
						g.fillPolygon(new int[]{r.x + 3, r.x + 11, r.x + 7}, new int[]{base, base, tip}, 3);
					}
					titleX = x + 24;
				}
				if (barKey != null)
				{
					Rectangle minus = new Rectangle(x + 4, y + 4, 14, 14);
					drawing.barHideButtons.put(minus, barKey);
					net.runelite.api.Point mm = client.getMouseCanvasPosition();
					boolean hover = mm != null && minus.contains(mm.getX(), mm.getY());
					g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
					g.fill(minus);
					g.setColor(BUTTON_BORDER);
					g.draw(minus);
					g.setColor(Color.WHITE);
					g.fillRect(minus.x + 3, minus.y + 6, 8, 2);
					if (hover)
					{
						tooltipManager.add(new Tooltip("Hide this bar (Show in the tab's hidden list brings it back)"));
					}
					titleX = x + 24;
				}
				// The STASH chart notice in bright yellow, so it's seen
				g.setColor(h.title.equals(SectionBuilder.STASH_CHART_NOTICE) ? Color.YELLOW : BUTTON_TEXT);
				// Never past the end of the bar: shortened with a "." (the full title in a tooltip)
				String shown = fit(fm, h.title, x + w - 6 - titleX);
				g.drawString(shown, titleX, ty);
				net.runelite.api.Point hm = client.getMouseCanvasPosition();
				if (!shown.equals(h.title) && hm != null && new Rectangle(titleX, y, w, barH).contains(hm.getX(), hm.getY()))
				{
					tooltipManager.add(new Tooltip(h.title));
				}
				if (h.note != null)
				{
					// e.g. a STASH tier's build cost, red when the level isn't met
					int nx = titleX + fm.stringWidth(h.title) + 10;
					g.setFont(FontManager.getRunescapeSmallFont());
					g.setColor(h.warn ? REQ_TEXT : GROUP_TEXT);
					g.drawString(h.note, nx, ty);
					g.setFont(FontManager.getRunescapeBoldFont());
				}
			}
			net.runelite.api.Point m = client.getMouseCanvasPosition();
			boolean favTab = plugin.getActive() == Category.FAVOURITES;
			Integer favSection = result.favHeader.get(h.row);
			// Ready-made tabs, unlocked: a reset button on "Your items" and on list bars you've rearranged
			boolean resettable = plugin.isEditingRows() && !favTab && (Bars.YOUR_ITEMS.equals(h.title)
				|| result.listHeader.containsKey(h.row) && plugin.hasItemOrder(result.listHeader.get(h.row)));
			if (resettable && m != null && new Rectangle(x, y, w, barH).contains(m.getX(), m.getY()))
			{
				Rectangle rb = new Rectangle(x + w - 78, y + 4, 14, 14);
				boolean hoverReset = rb.contains(m.getX(), m.getY());
				g.setColor(hoverReset ? BUTTON_BG_ACTIVE : BUTTON_BG);
				g.fill(rb);
				g.setColor(BUTTON_BORDER);
				g.draw(rb);
				// a circular arrow
				g.setColor(Color.WHITE);
				g.setStroke(new BasicStroke(1.5f));
				g.drawArc(rb.x + 3, rb.y + 3, 8, 8, 60, 270);
				g.fillPolygon(new int[]{rb.x + 9, rb.x + 13, rb.x + 9}, new int[]{rb.y + 1, rb.y + 4, rb.y + 6}, 3);
				g.setStroke(new BasicStroke(1));
				drawing.resetButtons.put(rb, Bars.YOUR_ITEMS.equals(h.title) ? Bars.YOUR_ITEMS : result.listHeader.get(h.row));
				if (hoverReset)
				{
					tooltipManager.add(new Tooltip(Bars.YOUR_ITEMS.equals(h.title)
						? "Reset: take out everything dragged into this tab" : "Reset: back to the plugin's own order"));
				}
			}
			// Ready-made tabs, unlocked: a star on the bar's title puts the whole bar in Favourites (as its own section)
			String barStar = plugin.isEditingRows() ? result.barStarKeys.get(h.row) : null;
			if (barStar != null)
			{
				boolean starredBar = result.starred.contains(barStar);
				Rectangle sb = new Rectangle(x + w - 58, y + 4, 14, 14);
				boolean hoverStar = m != null && sb.contains(m.getX(), m.getY());
				drawStar(g, sb.x + 7, sb.y + 7, 6, starredBar, hoverStar ? Color.WHITE : Color.YELLOW);
				drawing.starButtons.put(sb, barStar);
				if (hoverStar)
				{
					tooltipManager.add(new Tooltip(starredBar ? "Remove this bar from Favourites" : "Add this whole bar to Favourites"));
				}
				g.setFont(FontManager.getRunescapeBoldFont());
			}
			if (favTab && plugin.isEditingRows() && h.row == result.favAddRow)
			{
				drawing.favButtons.put(new Rectangle(x, y, w, barH), -1); // "+ Section"
			}
			if (favTab && plugin.isEditingRows() && favSection != null)
			{
				// Click the title to rename; x to delete (its items go to Unsorted)
				drawing.favButtons.put(new Rectangle(x, y, Math.max(40, w - 60), barH), favSection);
				Rectangle del = new Rectangle(x + w - 54, y + 4, 14, 14);
				drawing.favButtons.put(del, -2 - favSection);
				boolean hoverDel = m != null && del.contains(m.getX(), m.getY());
				g.setColor(hoverDel ? BUTTON_BG_ACTIVE : BUTTON_BG);
				g.fill(del);
				g.setColor(BUTTON_BORDER);
				g.draw(del);
				g.setColor(hoverDel ? Color.WHITE : GHOST_X);
				g.setStroke(new BasicStroke(2));
				g.drawLine(del.x + 4, del.y + 4, del.x + 10, del.y + 10);
				g.drawLine(del.x + 10, del.y + 4, del.x + 4, del.y + 10);
				g.setStroke(new BasicStroke(1));
				if (hoverDel)
				{
					tooltipManager.add(new Tooltip("Delete this section and everything in it (asks first)"));
				}
				else if (m != null && new Rectangle(x, y, w - 60, barH).contains(m.getX(), m.getY()))
				{
					tooltipManager.add(new Tooltip("Click to rename"));
				}
			}
			// Row edit buttons: move the whole bar up/down while its title is hovered
			if (plugin.isEditingRows() && result.headers.size() > 1 && m != null && view.contains(m.getX(), m.getY())
				&& (!favTab || favSection != null)
				&& new Rectangle(x, y, w, barH).contains(m.getX(), m.getY()))
			{
				Rectangle up = new Rectangle(x + w - 36, y + 4, 14, 14);
				Rectangle down = new Rectangle(x + w - 18, y + 4, 14, 14);
				drawing.barButtons.put(up, new int[]{h.row, -1});
				drawing.barButtons.put(down, new int[]{h.row, 1});
				for (Rectangle r : new Rectangle[]{up, down})
				{
					boolean hover = r.contains(m.getX(), m.getY());
					g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
					g.fill(r);
					g.setColor(BUTTON_BORDER);
					g.draw(r);
					int cx = r.x + 7;
					int[] xs = {cx - 4, cx + 4, cx};
					int[] ys = r == up ? new int[]{r.y + 10, r.y + 10, r.y + 4} : new int[]{r.y + 4, r.y + 4, r.y + 10};
					g.setColor(Color.WHITE);
					g.fillPolygon(xs, ys, 3);
					if (hover)
					{
						tooltipManager.add(new Tooltip("Move this bar " + (r == up ? "up" : "down")));
					}
				}
				g.setFont(FontManager.getRunescapeBoldFont());
			}
		}
		// Small text on items (Alchables: profit per cast), full detail on hover
		g.setFont(FontManager.getRunescapeSmallFont());
		// Text in a slot (Alchables: two price lines beside the item), left-aligned
		for (Map.Entry<Integer, String> n : result.cellNotes.entrySet())
		{
			int pos = n.getKey();
			int nx = originX + (pos % SectionBuilder.COLUMNS) * colW - 6;
			int ny = originY + (pos / SectionBuilder.COLUMNS) * rowH + 13;
			String[] lines = n.getValue().split("\n");
			for (int i = 0; i < lines.length; i++)
			{
				g.setColor(Color.BLACK);
				g.drawString(lines[i], nx + 1, ny + i * 13 + 1);
				g.setColor(i == 0 ? Color.YELLOW : MAKE_TEXT); // alch: each in yellow, total in green
				g.drawString(lines[i], nx, ny + i * 13);
			}
		}
		net.runelite.api.Point mp = client.getMouseCanvasPosition();
		for (Map.Entry<Integer, String> t : result.cellTips.entrySet())
		{
			int pos = t.getKey();
			Rectangle cell = new Rectangle(originX + (pos % SectionBuilder.COLUMNS) * colW, originY + (pos / SectionBuilder.COLUMNS) * rowH,
				2 * colW - 8, 32); // the item and its price slot
			if (mp != null && cell.contains(mp.getX(), mp.getY()))
			{
				tooltipManager.add(new Tooltip(t.getValue()));
			}
		}
		// Row edit mode (rows unlocked): a cross on a hovered item hides just that item (Alchables), with Show to undo
		if (plugin.isEditingRows() && mp != null)
		{
			for (Map.Entry<Integer, String> e : result.cellHideKeys.entrySet())
			{
				int pos = e.getKey();
				int cx = originX + (pos % SectionBuilder.COLUMNS) * colW;
				int cy = originY + (pos / SectionBuilder.COLUMNS) * rowH;
				Rectangle cell = new Rectangle(cx - 4, cy, 2 * colW, rowH);
				if (!cell.contains(mp.getX(), mp.getY()) || !view.contains(mp.getX(), mp.getY()))
				{
					continue;
				}
				Rectangle r = new Rectangle(cx + 2 * colW - 20, cy + 2, 14, 14);
				drawing.hideButtons.put(r, e.getValue());
				boolean hover = r.contains(mp.getX(), mp.getY());
				g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
				g.fill(r);
				g.setColor(BUTTON_BORDER);
				g.draw(r);
				g.setColor(hover ? Color.WHITE : GHOST_X);
				g.setStroke(new BasicStroke(2));
				g.drawLine(r.x + 4, r.y + 4, r.x + 10, r.y + 10);
				g.drawLine(r.x + 10, r.y + 4, r.x + 4, r.y + 10);
				g.setStroke(new BasicStroke(1));
				if (hover)
				{
					tooltipManager.add(new Tooltip("Hide " + e.getValue() + " (Show at the bottom of the tab brings it back)"));
				}
			}
		}
		// Favourites: what's being dragged, at the mouse, and the slot it would land in
		String dragKey = plugin.currentDragKey();
		boolean ownDrag = plugin.getFavDragKey() != null; // otherwise the game draws the item it's dragging
		if (dragKey != null && mp != null)
		{
			Integer target = spotAt(new java.awt.Point(mp.getX(), mp.getY()));
			if (target != null && plugin.getActive() != Category.FAVOURITES && listDropOk(target))
			{
				// Ready-made tab: the slot it goes before, or the bar title it's added to
				int tx = originX + (target % SectionBuilder.COLUMNS) * colW;
				int ty2 = originY + (target / SectionBuilder.COLUMNS) * rowH;
				g.setColor(new Color(255, 255, 255, 60));
				if (result.listHeader.containsKey(target / SectionBuilder.COLUMNS))
				{
					g.fillRect(originX - 4, ty2 + 4, SectionBuilder.COLUMNS * colW, 24);
				}
				else
				{
					g.fillRect(tx - 2, ty2, 40, 34);
				}
			}
			if (target != null && result.favCell.containsKey(target / SectionBuilder.COLUMNS))
			{
				int tx = originX + (target % SectionBuilder.COLUMNS) * colW;
				int ty2 = originY + (target / SectionBuilder.COLUMNS) * rowH;
				g.setColor(new Color(255, 255, 255, 60));
				if (dragKey.startsWith(SectionBuilder.FAV_ROW))
				{
					// As wide as the dragged row, kept inside the 8 columns
					int width = (int) Math.max(1, result.favRowAt.values().stream().filter(dragKey::equals).count());
					int col = Math.min(target % SectionBuilder.COLUMNS, SectionBuilder.COLUMNS - width);
					g.fillRect(originX + col * colW - 2, ty2, width * colW - 8, 34);
				}
				else
				{
					g.fillRect(tx - 2, ty2, 40, 34);
				}
			}
			java.awt.Composite oc = g.getComposite();
			g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.7f));
			if (!ownDrag)
			{
				// the game shows what it's dragging
			}
			else if (plugin.getFavDragItemId() > 0)
			{
				g.drawImage(itemManager.getImage(plugin.getFavDragItemId()), mp.getX() - 18, mp.getY() - 16, null);
			}
			else
			{
				g.setFont(FontManager.getRunescapeBoldFont());
				String label = dragKey.startsWith(SectionBuilder.FAV_ROW) ? dragKey.substring(dragKey.indexOf('|', 2) + 1)
					: dragKey.substring(SectionBuilder.FAV_ITEM.length());
				g.setColor(Color.BLACK);
				g.drawString(label, mp.getX() + 1, mp.getY() + 1);
				g.setColor(Color.WHITE);
				g.drawString(label, mp.getX(), mp.getY());
			}
			g.setComposite(oc);
		}
		// Steps that don't apply to a row (stringing a ring): a faint dash, so the slot reads as intentional
		g.setColor(NA_TEXT);
		for (int pos : result.notApplicable)
		{
			int nx = originX + (pos % SectionBuilder.COLUMNS) * colW + 12;
			int ny = originY + (pos / SectionBuilder.COLUMNS) * rowH + 17;
			g.fillRect(nx, ny, 12, 2);
		}
		// Missing items: faded icon with a red cross, and a tooltip naming the item on hover
		net.runelite.api.Point mouse = client.getMouseCanvasPosition();
		Map<Integer, String> ghostNames = new java.util.HashMap<>();
		Map<Integer, SectionBuilder.Ghost> fees = new java.util.HashMap<>();
		for (SectionBuilder.Ghost gh : result.ghosts)
		{
			ghostNames.put(gh.position, gh.name);
			if (gh.need > 0)
			{
				fees.put(gh.position, gh);
			}
		}
		for (Map.Entry<Integer, Integer> ghost : result.ghostItems.entrySet())
		{
			int pos = ghost.getKey();
			int gx = originX + (pos % SectionBuilder.COLUMNS) * colW;
			int gy = originY + (pos / SectionBuilder.COLUMNS) * rowH;
			if (gy + rowH < view.y || gy > view.y + view.height)
			{
				continue;
			}
			boolean hovered = mouse != null && view.contains(mouse.getX(), mouse.getY())
				&& new Rectangle(gx, gy, 36, 32).contains(mouse.getX(), mouse.getY());
			SectionBuilder.Ghost fee = fees.get(pos);
			if (fee != null)
			{
				// Coins (sawmill, tanner) or bird house seeds a row takes: with the amount needed, not what's in the bank
				CalculatorView.solid(g, solidItem(result, pos));
				g.drawImage(itemManager.getImage(ghost.getValue(), (int) Math.min(fee.need, Integer.MAX_VALUE), true), gx, gy, null);
				CalculatorView.solid(g, 1);
				if (hovered)
				{
					tooltipManager.add(new Tooltip(fee.tip != null ? fee.tip : result.calculator != null ? "Coins" + (fee.have < fee.need ? String.format("</br>Short of %,d", fee.need - fee.have) : "") : String.format("Coins needed: %,d</br>In your bank: %,d", fee.need, fee.have)
						+ (fee.have < fee.need ? String.format("</br>Short by: %,d", fee.need - fee.have) : "")));
				}
				continue;
			}
			if (hovered)
			{
				if (result.calculator == null || !result.calculator.tips.containsKey(pos))
				{
					tooltipManager.add(new Tooltip("Missing: " + ghostNames.getOrDefault(pos, "item")));
				}
			}
			java.awt.Composite oldComposite = g.getComposite();
			if (plugin.getActive() == Category.FAVOURITES)
			{
				// Favourites: like the bank's own placeholder (faded, "0"), no red cross
				g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.5f));
				g.drawImage(itemManager.getImage(ghost.getValue(), 0, true), gx, gy, null);
				g.setComposite(oldComposite);
				continue;
			}
			java.awt.image.BufferedImage icon = itemManager.getImage(ghost.getValue());
			CalculatorView.solid(g, 0.35f * solidItem(result, pos));
			g.drawImage(icon, gx, gy, null);
			g.setComposite(oldComposite);
			if (result.calculator != null && result.calculator.made.contains(pos))
			{
				continue; // you'd make it: not missing
			}
			if (plugin.getActive() == Category.HERBLORE)
			{
				continue; // most rows miss something: faded says it, crosses everywhere are too much
			}
			g.setColor(GHOST_X);
			g.setStroke(new BasicStroke(2));
			CalculatorView.solid(g, solidItem(result, pos));
			g.drawLine(gx + 8, gy + 6, gx + 28, gy + 26);
			g.drawLine(gx + 28, gy + 6, gx + 8, gy + 26);
			g.setComposite(oldComposite);
			g.setStroke(new BasicStroke(1));
		}

		for (Map.Entry<Integer, String> e : result.seedTips.entrySet())
		{
			int y = originY + e.getKey() * rowH;
			if (y + rowH < view.y || y > view.y + view.height)
			{
				continue;
			}
			Rectangle seed = drawSeed(g, originX, y);
			if (mouse != null && seed.contains(mouse.getX(), mouse.getY()) && view.contains(mouse.getX(), mouse.getY()) && !client.isMenuOpen())
			{
				tooltipManager.add(new Tooltip(e.getValue()));
			}
		}

		if (result.calculator != null)
		{
			java.awt.Point over = mouse != null && view.contains(mouse.getX(), mouse.getY()) && !client.isMenuOpen()
				? new java.awt.Point(mouse.getX(), mouse.getY()) : null;
			drawing.calculatorEditing = result.calculator.editArea(originX, originY, rowH, view);
			result.calculator.draw(g, originX, originY, rowH, view, over, drawing.calculatorButtons,
				tip -> tooltipManager.add(new Tooltip(tip)));
			result.calculator.drawPicks(g, originX, originY, rowH, view, over, drawing.calculatorButtons,
				tip -> tooltipManager.add(new Tooltip(tip)), itemManager::getImage);
		}

		// Row labels in the free columns on the right of a row (potion name, slot, recipe...)
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics small = g.getFontMetrics();
		for (SectionBuilder.RowLabel l : result.labels)
		{
			int y = originY + l.row * rowH;
			if (y + rowH < view.y || y > view.y + view.height)
			{
				continue;
			}
			int x = originX + l.column * colW + 2;
			int maxW = (SectionBuilder.COLUMNS - l.column) * colW - 10;
			net.runelite.api.Point at = client.getMouseCanvasPosition();
			if (l.column == SectionBuilder.COLUMNS - 1 && at != null && view.contains(at.getX(), at.getY())
				&& new Rectangle(x, y, maxW, rowH).contains(at.getX(), at.getY()))
			{
				tooltipManager.add(new Tooltip(l.text + (l.note == null ? "" : "</br>" + l.note)
					+ (l.warn == null ? "" : "</br>" + l.warn)));
			}
			drawLabel(g, l, x, y, maxW, rowH, plugin.getActive() == Category.HERBLORE);
		}

		// Hidden rows listed at the end: a "Show" button on each brings that row back
		g.setFont(FontManager.getRunescapeSmallFont());
		drawHiddenList(g, originX, originY, rowH, view, result.unhideKeys,
			mouse == null ? null : new java.awt.Point(mouse.getX(), mouse.getY()), drawing.unhideButtons,
			text -> tooltipManager.add(new Tooltip(text)));

		// Row edit buttons (setting): a cross to hide the row, arrows to move it, while the row is hovered
		boolean edit = plugin.isEditingRows();
		for (Map.Entry<Integer, String> e : edit ? result.hideKeys.entrySet() : java.util.Collections.<Map.Entry<Integer, String>>emptySet())
		{
			int y = originY + e.getKey() * rowH;
			Rectangle rowRect = new Rectangle(originX - 4, y, SectionBuilder.COLUMNS * colW, rowH);
			if (mouse == null || !rowRect.contains(mouse.getX(), mouse.getY()) || !view.contains(mouse.getX(), mouse.getY()))
			{
				continue;
			}
			// Next to the move arrows where a row has both
			int hx = originX + SectionBuilder.COLUMNS * colW - (result.sortKeys.containsKey(e.getKey()) ? 36 : 18);
			Rectangle r = new Rectangle(hx, y + 10, 14, 14);
			drawing.hideButtons.put(r, e.getValue());
			boolean hover = r.contains(mouse.getX(), mouse.getY());
			g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
			g.fill(r);
			g.setColor(BUTTON_BORDER);
			g.draw(r);
			g.setColor(hover ? Color.WHITE : GHOST_X);
			g.setStroke(new BasicStroke(2));
			g.drawLine(r.x + 4, r.y + 4, r.x + 10, r.y + 10);
			g.drawLine(r.x + 10, r.y + 4, r.x + 4, r.y + 10);
			g.setStroke(new BasicStroke(1));
			if (hover)
			{
				tooltipManager.add(new Tooltip("Hide " + e.getValue() + " (Show at the bottom of the tab brings it back)"));
			}
		}

		// Stars: starred rows and items marked in yellow; in edit mode a star button on the hovered row and item
		for (Map.Entry<Integer, String> e : result.starKeys.entrySet())
		{
			int y = originY + e.getKey() * rowH;
			if (y + rowH < view.y || y > view.y + view.height)
			{
				continue;
			}
			if (!edit)
			{
				break; // locked: no stars, a clean view
			}
			boolean starred = result.starred.contains(e.getValue());
			Rectangle rowRect = new Rectangle(originX - 4, y, SectionBuilder.COLUMNS * colW, rowH);
			boolean hovered = edit && mouse != null && rowRect.contains(mouse.getX(), mouse.getY()) && view.contains(mouse.getX(), mouse.getY());
			if (!starred && !hovered)
			{
				continue;
			}
			// Left of the cross and arrows the row may have
			int sx = originX + SectionBuilder.COLUMNS * colW - 18
				- (result.sortKeys.containsKey(e.getKey()) ? 18 : 0) - (result.hideKeys.containsKey(e.getKey()) ? 18 : 0);
			Rectangle r = new Rectangle(sx, y + 10, 14, 14);
			boolean hover = hovered && r.contains(mouse.getX(), mouse.getY());
			drawStar(g, r.x + 7, r.y + 7, 6, starred, hover ? Color.WHITE : Color.YELLOW);
			if (hovered)
			{
				drawing.starButtons.put(r, e.getValue());
				if (hover)
				{
					tooltipManager.add(new Tooltip(starred ? "Unstar (remove from Favourites)" : "Star this row (adds it to Favourites)"));
				}
			}
		}
		for (Map.Entry<Integer, String> e : result.itemStarKeys.entrySet())
		{
			int pos = e.getKey();
			int px = originX + (pos % SectionBuilder.COLUMNS) * colW;
			int py = originY + (pos / SectionBuilder.COLUMNS) * rowH;
			if (py + rowH < view.y || py > view.y + view.height)
			{
				continue;
			}
			if (!edit)
			{
				break;
			}
			boolean starred = result.starred.contains(e.getValue());
			Rectangle cell = new Rectangle(px, py, 36, 32);
			boolean hovered = edit && mouse != null && cell.contains(mouse.getX(), mouse.getY()) && view.contains(mouse.getX(), mouse.getY());
			if (!starred && !hovered)
			{
				continue;
			}
			if (plugin.getActive() == Category.FAVOURITES)
			{
				// In Favourites: no star on the item (it's where you grab it to drag); a small x at the top right of the
				// hovered item removes it
				if (!hovered || plugin.getFavDragKey() != null)
				{
					continue;
				}
				Rectangle x = new Rectangle(px + 26, py - 2, 12, 12);
				boolean hoverX = x.contains(mouse.getX(), mouse.getY());
				g.setColor(hoverX ? BUTTON_BG_ACTIVE : BUTTON_BG);
				g.fill(x);
				g.setColor(BUTTON_BORDER);
				g.draw(x);
				g.setColor(hoverX ? Color.WHITE : GHOST_X);
				g.setStroke(new BasicStroke(2));
				g.drawLine(x.x + 3, x.y + 3, x.x + 9, x.y + 9);
				g.drawLine(x.x + 9, x.y + 3, x.x + 3, x.y + 9);
				g.setStroke(new BasicStroke(1));
				drawing.starButtons.put(x, e.getValue());
				if (hoverX)
				{
					tooltipManager.add(new Tooltip("Remove from Favourites"));
				}
				continue;
			}
			// Top right, clear of where you grab an item to drag it
			Rectangle r = new Rectangle(px + 26, py - 2, 12, 12);
			boolean hover = hovered && r.contains(mouse.getX(), mouse.getY());
			drawStar(g, r.x + 6, r.y + 6, 5, starred, hover ? Color.WHITE : Color.YELLOW);
			if (hovered)
			{
				drawing.starButtons.put(r, e.getValue());
				if (hover)
				{
					tooltipManager.add(new Tooltip(starred ? "Unstar (remove from Favourites)" : "Star this item (adds it to Favourites)"));
				}
			}
		}

		// Favourites, unlocked: in the gap right of the last column, "+" inserts a blank row above the hovered row and
		// "-" takes out an empty one (not the spare row at a section's end)
		if (plugin.getActive() == Category.FAVOURITES && edit && mouse != null && view.contains(mouse.getX(), mouse.getY())
			&& plugin.getFavDragKey() == null && mouse.getY() >= originY)
		{
			int row = (mouse.getY() - originY) / rowH;
			int[] cell = result.favCell.get(row);
			if (cell != null)
			{
				boolean empty = !result.favSpareRows.contains(row);
				for (int c = 0; empty && c < SectionBuilder.COLUMNS; c++)
				{
					int pos = row * SectionBuilder.COLUMNS + c;
					empty = !result.favItemAt.containsKey(pos) && !result.favRowAt.containsKey(pos) && result.layout[pos] == -1;
				}
				int ry = originY + row * rowH;
				int bx = originX + (SectionBuilder.COLUMNS - 1) * colW + 37;
				Rectangle plus = new Rectangle(bx, ry + 3, 12, 12);
				Rectangle minus = new Rectangle(bx, ry + 19, 12, 12);
				g.setColor(new Color(255, 255, 255, 20));
				g.fillRect(originX - 4, ry, SectionBuilder.COLUMNS * colW, rowH - 2);
				for (Rectangle b : empty ? new Rectangle[]{plus, minus} : new Rectangle[]{plus})
				{
					boolean hover = b.contains(mouse.getX(), mouse.getY());
					g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
					g.fill(b);
					g.setColor(BUTTON_BORDER);
					g.draw(b);
					g.setColor(Color.WHITE);
					g.fillRect(b.x + 3, b.y + 5, 7, 2);
					if (b == plus)
					{
						g.fillRect(b.x + 5, b.y + 3, 2, 7);
					}
					// {section, row, +1 insert / -1 remove}
					drawing.emptyRowButtons.put(b, new int[]{cell[0], cell[1], b == plus ? 1 : -1});
					if (hover)
					{
						tooltipManager.add(new Tooltip(b == plus ? "Insert a blank row above this one"
							: "Remove this empty row (everything below moves up)"));
					}
				}
			}
		}

		// Favourites: starred rows have no name beside them; hovering one shows it, and (unlocked) an x removes it
		if (plugin.getActive() == Category.FAVOURITES && mouse != null && view.contains(mouse.getX(), mouse.getY()))
		{
			Map<String, int[]> spans = new LinkedHashMap<>(); // key -> {first position, last position}
			result.favRowAt.forEach((pos, k) -> spans.merge(k, new int[]{pos, pos},
				(a, b) -> new int[]{Math.min(a[0], b[0]), Math.max(a[1], b[1])}));
			for (Map.Entry<String, int[]> e : spans.entrySet())
			{
				int first = e.getValue()[0];
				int last = e.getValue()[1];
				int sy = originY + (first / SectionBuilder.COLUMNS) * rowH;
				int sx = originX + (first % SectionBuilder.COLUMNS) * colW - 4;
				Rectangle span = new Rectangle(sx, sy, (last - first + 1) * colW, rowH);
				if (!span.contains(mouse.getX(), mouse.getY()) || plugin.getFavDragKey() != null)
				{
					continue;
				}
				g.setColor(new Color(255, 255, 255, 25));
				g.fill(span);
				String tip = result.favRowTips.get(e.getKey());
				if (edit)
				{
					Rectangle x = new Rectangle(originX + (last % SectionBuilder.COLUMNS) * colW + 26, sy - 2, 12, 12);
					boolean hoverX = x.contains(mouse.getX(), mouse.getY());
					g.setColor(hoverX ? BUTTON_BG_ACTIVE : BUTTON_BG);
					g.fill(x);
					g.setColor(BUTTON_BORDER);
					g.draw(x);
					g.setColor(hoverX ? Color.WHITE : GHOST_X);
					g.setStroke(new BasicStroke(2));
					g.drawLine(x.x + 3, x.y + 3, x.x + 9, x.y + 9);
					g.drawLine(x.x + 9, x.y + 3, x.x + 3, x.y + 9);
					g.setStroke(new BasicStroke(1));
					drawing.starButtons.put(x, e.getKey());
					if (hoverX)
					{
						tip = "Remove from Favourites";
					}
				}
				if (tip != null)
				{
					tooltipManager.add(new Tooltip(tip));
				}
			}
		}

		// Sortable rows (Supplies): small up/down arrows at the right end while the mouse is over the row
		for (Map.Entry<Integer, String> e : edit ? result.sortKeys.entrySet() : java.util.Collections.<Map.Entry<Integer, String>>emptySet())
		{
			int y = originY + e.getKey() * rowH;
			int right = originX + SectionBuilder.COLUMNS * colW - 18;
			Rectangle rowRect = new Rectangle(originX - 4, y, SectionBuilder.COLUMNS * colW, rowH);
			if (mouse == null || !rowRect.contains(mouse.getX(), mouse.getY()) || !view.contains(mouse.getX(), mouse.getY()))
			{
				continue;
			}
			Rectangle up = new Rectangle(right, y + 2, 14, 14);
			Rectangle down = new Rectangle(right, y + 18, 14, 14);
			drawing.moveButtons.put(up, new int[]{e.getKey(), -1});
			drawing.moveButtons.put(down, new int[]{e.getKey(), 1});
			for (Rectangle r : new Rectangle[]{up, down})
			{
				boolean hover = r.contains(mouse.getX(), mouse.getY());
				g.setColor(hover ? BUTTON_BG_ACTIVE : BUTTON_BG);
				g.fill(r);
				g.setColor(BUTTON_BORDER);
				g.draw(r);
				int cx = r.x + 7;
				int[] xs = {cx - 4, cx + 4, cx};
				int[] ys = r == up ? new int[]{r.y + 10, r.y + 10, r.y + 4} : new int[]{r.y + 4, r.y + 4, r.y + 10};
				g.setColor(Color.WHITE);
				g.fillPolygon(xs, ys, 3);
			}
			if (up.contains(mouse.getX(), mouse.getY()) || down.contains(mouse.getX(), mouse.getY()))
			{
				tooltipManager.add(new Tooltip("Move this row " + (up.contains(mouse.getX(), mouse.getY()) ? "up" : "down")));
			}
		}
		g.setClip(oldClip);
	}
}
