package com.marvinight.bankexpansion;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(BankWindowExpansionConfig.GROUP)
public interface BankWindowExpansionConfig extends Config
{
	String GROUP = "bankwindowexpansion";

	@Range(min = 1, max = 16)
	@ConfigItem(
		keyName = "gearPerSlot",
		name = "Best gear per slot",
		description = "Gear shows this many of your best items per slot for each style.<br>" +
			"Everything else goes under the 'Lower tier' bar at the bottom.",
		position = 1
	)
	default int gearPerSlot()
	{
		return 4;
	}
}
