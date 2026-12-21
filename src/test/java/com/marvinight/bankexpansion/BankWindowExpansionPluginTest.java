package com.marvinight.bankexpansion;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class BankWindowExpansionPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(BankWindowExpansionPlugin.class);
		RuneLite.main(args);
	}
}
