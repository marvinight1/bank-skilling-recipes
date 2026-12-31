package com.marvinight.bankexpansion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Everything a herb or an unfinished potion can become in the calculator: its paste, then its potions, then a tar. */
final class HerbChoices
{
	static final class Choice
	{
		String action; // what a click does: "use|ITEM|METHOD", and the same again for the unfinished potion it goes through
		List<Calculator.Method> path;
		boolean on;

		Calculator.Method last()
		{
			return path.get(path.size() - 1);
		}

		double xp()
		{
			return path.stream().mapToDouble(m -> m.xp).sum();
		}

		/** What the first step you can't do yet needs, or null. */
		String needs(Calculator calc)
		{
			return path.stream().map(calc::missingLevel).filter(java.util.Objects::nonNull).findFirst().orElse(null);
		}
	}

	static List<Choice> of(Calculator calc, BankedXpData.Item item)
	{
		List<Choice> out = new ArrayList<>();
		String now = calc.optionInUse(item);
		for (Calculator.Option o : Calculator.options("Herblore", item))
		{
			BankedXpData.Item made = Calculator.byId("Herblore", o.path.get(o.path.size() - 1).outputId);
			if (made == null || !Calculator.isUnfinished(made))
			{
				add(out, "use|" + item.name + "|" + o.key, o.path, Collections.emptyList(), now.equals(o.key));
				continue;
			}
			// What the unfinished potion becomes; paste is made from the herb itself
			String then = calc.optionInUse(made);
			for (Calculator.Option next : Calculator.options("Herblore", made))
			{
				if (!isPaste(next.path.get(next.path.size() - 1)))
				{
					add(out, "use|" + item.name + "|" + o.key + "|" + made.name + "|" + next.key, o.path, next.path, now.equals(o.key) && then.equals(next.key));
				}
			}
		}
		out.sort(Comparator.comparingInt((Choice c) -> isPaste(c.last()) ? 0 : c.last().key.endsWith("_TAR") ? 2 : 1).thenComparingInt(c -> c.last().level));
		return out;
	}

	private static void add(List<Choice> out, String action, List<Calculator.Method> path, List<Calculator.Method> then, boolean on)
	{
		Choice c = new Choice();
		c.action = action;
		c.path = new ArrayList<>(path);
		c.path.addAll(then);
		c.on = on;
		// The same potion two ways (super combat from torstol or its unfinished potion): the shorter one
		Choice same = out.stream().filter(x -> x.last().outputId == c.last().outputId).findFirst().orElse(null);
		if (same != null)
		{
			c.on |= same.on;
			same.on = c.on;
			if (same.path.size() <= c.path.size())
			{
				return;
			}
			out.remove(same);
		}
		out.add(c);
	}

	static boolean isPaste(Calculator.Method m)
	{
		BankedXpData.Item made = Calculator.byId("Herblore", m.outputId);
		return made != null && Calculator.isShared(made);
	}

	private HerbChoices()
	{
	}
}
