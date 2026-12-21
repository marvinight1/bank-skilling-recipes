package com.marvinight.bankexpansion;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import net.runelite.client.config.ConfigDescriptor;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** RuneLite builds the settings panel from this descriptor; it must accept the generated config. */
public class ConfigDescriptorTest
{
	@Test
	public void runeliteAcceptsTheConfig() throws Exception
	{
		Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		sun.misc.Unsafe unsafe = (sun.misc.Unsafe) f.get(null);
		ConfigManager cm = (ConfigManager) unsafe.allocateInstance(ConfigManager.class);
		BankWindowExpansionConfig cfg = (BankWindowExpansionConfig) Proxy.newProxyInstance(
			BankWindowExpansionConfig.class.getClassLoader(), new Class<?>[]{BankWindowExpansionConfig.class},
			(p, m, a) -> m.isDefault() ? null : null);
		ConfigDescriptor d = cm.getConfigDescriptor(cfg);
		assertEquals(40, d.getSections().size()); // 39 tabs + Options
		System.out.println("items " + d.getItems().size());
	}
}
