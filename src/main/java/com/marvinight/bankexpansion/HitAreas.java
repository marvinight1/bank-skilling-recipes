package com.marvinight.bankexpansion;

import java.awt.Rectangle;
import java.util.LinkedHashMap;
import java.util.Map;

/** Everything clickable in one drawn frame, in canvas coordinates. Filled while drawing, never changed afterwards. */
final class HitAreas
{
	/** Tab buttons. */
	final Map<Category, Rectangle> buttons = new LinkedHashMap<>();
	/** The panel behind the tab buttons (takes near misses). */
	Rectangle panelBounds;
	/** The open pick list, and its rows. */
	Rectangle pickerBounds;
	final Map<String, Rectangle> bossRows = new LinkedHashMap<>();
	/** The rows lock/unlock button. */
	Rectangle lockButton;
	/** Herblore: the "Show seeds" button. */
	Rectangle seedsButton;
	/** The "N hidden rows" bar. */
	Rectangle hiddenHeader;
	/** Up/down arrows on sortable rows: {row, direction}. */
	final Map<Rectangle, int[]> moveButtons = new LinkedHashMap<>();
	/** Bar move buttons: {header row, direction}. */
	final Map<Rectangle, int[]> barButtons = new LinkedHashMap<>();
	/** Hide (cross) buttons: row name. */
	final Map<Rectangle, String> hideButtons = new LinkedHashMap<>();
	/** "Show" buttons on the hidden-rows list: row name. */
	final Map<Rectangle, String> unhideButtons = new LinkedHashMap<>();
	/** "-" buttons on bar titles: the bar's hide name. */
	final Map<Rectangle, String> barHideButtons = new LinkedHashMap<>();
	/** Star buttons: star key (a row "R|TAB|name" or an item "I|name"). */
	final Map<Rectangle, String> starButtons = new LinkedHashMap<>();
	/** Favourites: section to rename (>= 0), -1 add a section, -2 - n delete section n. */
	final Map<Rectangle, Integer> favButtons = new LinkedHashMap<>();
	/** Reset buttons on bar titles: bar (stable title). */
	final Map<Rectangle, String> resetButtons = new LinkedHashMap<>();
	/** Favourites blank row buttons: {section, row in section, +1 insert / -1 remove}. */
	final Map<Rectangle, int[]> emptyRowButtons = new LinkedHashMap<>();
	/** Calculator: Giants' Foundry while it's edited, where no click may reach the game, else null. */
	Rectangle calculatorEditing;
	/** Calculator: items you switch on and off, and its buttons -> what they do. */
	final Map<Rectangle, String> calculatorButtons = new LinkedHashMap<>();
}
