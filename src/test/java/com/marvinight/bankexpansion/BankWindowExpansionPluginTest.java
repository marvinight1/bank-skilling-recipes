package com.marvinight.bankexpansion;

import java.nio.file.Paths;
import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class BankWindowExpansionPluginTest
{
	public static void main(String[] args) throws Exception
	{
		String jar = System.getProperty("bwe.pluginJar");
		if (jar == null)
		{
			ExternalPluginManager.loadBuiltin(BankWindowExpansionPlugin.class);
			RuneLite.main(args);
			return;
		}

		// Test copy with live updates: the plugin is loaded (and reloaded on change) from a separate jar
		RuneLite.main(args);
		new DevReloader(Paths.get(jar)).start();
	}
}
