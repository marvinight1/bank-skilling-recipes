package com.marvinight.bankexpansion;

import com.google.inject.Injector;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Collections;
import java.util.List;
import javax.swing.SwingUtilities;
import net.runelite.client.RuneLite;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ExternalPluginsChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Test-copy only: watches the plugin jar and swaps in the new version while RuneLite keeps running.
 * The jar is copied to a temp file before loading, so the original can be overwritten (Windows locks loaded jars).
 */
class DevReloader extends Thread
{
	private static final Logger log = LoggerFactory.getLogger(DevReloader.class);
	private static final String PLUGIN_CLASS = "com.marvinight.bankexpansion.BankWindowExpansionPlugin";
	private static final String PACKAGE = "com.marvinight.bankexpansion.";

	private final Path jar;
	private FileTime loadedTime;
	private Plugin current;
	private URLClassLoader currentLoader;

	DevReloader(Path jar)
	{
		super("Bank Window Expansion reloader");
		setDaemon(true);
		this.jar = jar;
	}

	@Override
	public void run()
	{
		while (RuneLite.getInjector() == null)
		{
			pause(1000);
		}
		pause(3000); // let RuneLite finish starting up
		while (true)
		{
			try
			{
				FileTime time = Files.getLastModifiedTime(jar);
				if (!time.equals(loadedTime))
				{
					pause(1500); // let the copy finish
					if (Files.getLastModifiedTime(jar).equals(time))
					{
						reload();
						loadedTime = time;
					}
				}
				else if (current != null && hubCopyLoaded())
				{
					reload(); // the Plugin Hub copy finished loading after us: reload switches it off
				}
			}
			catch (Exception e)
			{
				log.warn("Reload check failed", e);
			}
			pause(2000);
		}
	}

	private boolean hubCopyLoaded()
	{
		PluginManager pm = RuneLite.getInjector().getInstance(PluginManager.class);
		for (Plugin p : pm.getPlugins())
		{
			if (p != current && p.getClass().getName().equals(PLUGIN_CLASS))
			{
				return true;
			}
		}
		return false;
	}

	private void reload() throws Exception
	{
		Injector injector = RuneLite.getInjector();
		PluginManager pm = injector.getInstance(PluginManager.class);
		EventBus eventBus = injector.getInstance(EventBus.class);

		Path tmp = Files.createTempFile("bank-window-expansion-", ".jar");
		tmp.toFile().deleteOnExit();
		Files.copy(jar, tmp, StandardCopyOption.REPLACE_EXISTING);

		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				if (current != null)
				{
					pm.stopPlugin(current);
					pm.remove(current);
					eventBus.post(new PluginChanged(current, false));
					currentLoader.close();
				}
				// The Plugin Hub copy (installed on the account) would run alongside this test build: switch it off for
				// this session only. It stays installed, and the normal RuneLite keeps using it.
				for (Plugin other : new java.util.ArrayList<>(pm.getPlugins()))
				{
					if (other != current && other.getClass().getName().equals(PLUGIN_CLASS))
					{
						pm.stopPlugin(other);
						pm.remove(other);
						eventBus.post(new PluginChanged(other, false));
						log.info("Unloaded the Plugin Hub copy for this test session");
					}
				}

				URLClassLoader loader = new ChildFirstLoader(tmp.toUri().toURL(), RuneLite.class.getClassLoader());
				Class<?> cls = loader.loadClass(PLUGIN_CLASS);
				List<Plugin> loaded = pm.loadPlugins(Collections.singletonList(cls), null);
				pm.loadDefaultPluginConfiguration(loaded);
				Plugin plugin = loaded.get(0);
				eventBus.post(new PluginChanged(plugin, true));
				if (pm.isPluginEnabled(plugin))
				{
					pm.startPlugin(plugin);
				}
				// The plugin list only rebuilds on this event; without it the reloaded plugin is missing from the list
				eventBus.post(new ExternalPluginsChanged());
				current = plugin;
				currentLoader = loader;
				log.info("Bank Skilling - Recipes (re)loaded from {}", jar);
			}
			catch (Exception e)
			{
				log.error("Reloading Bank Skilling - Recipes failed", e);
			}
		});
	}

	private static void pause(long ms)
	{
		try
		{
			Thread.sleep(ms);
		}
		catch (InterruptedException ignored)
		{
		}
	}

	/** Loads the plugin's own classes from the new jar first, everything else from RuneLite. */
	private static final class ChildFirstLoader extends URLClassLoader
		implements net.runelite.client.util.ReflectUtil.PrivateLookupableClassLoader
	{
		private java.lang.invoke.MethodHandles.Lookup lookup;

		ChildFirstLoader(URL url, ClassLoader parent)
		{
			super(new URL[]{url}, parent);
			// As RuneLite's own plugin class loader: lets its EventBus build fast event handlers for our classes
			net.runelite.client.util.ReflectUtil.installLookupHelper(this);
		}

		@Override
		public Class<?> defineClass0(String name, byte[] b, int off, int len) throws ClassFormatError
		{
			return defineClass(name, b, off, len);
		}

		@Override
		public java.lang.invoke.MethodHandles.Lookup getLookup()
		{
			return lookup;
		}

		@Override
		public void setLookup(java.lang.invoke.MethodHandles.Lookup lookup)
		{
			this.lookup = lookup;
		}

		/** The plugin's data files (wiki_lists.txt...) from the new jar too, not the copies built into this launcher. */
		@Override
		public URL getResource(String name)
		{
			if (name.startsWith(PACKAGE.replace('.', '/')))
			{
				URL own = findResource(name);
				if (own != null)
				{
					return own;
				}
			}
			return super.getResource(name);
		}

		@Override
		protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
		{
			if (!name.startsWith(PACKAGE) || name.endsWith("Test") || name.contains("DevReloader"))
			{
				return super.loadClass(name, resolve);
			}
			synchronized (getClassLoadingLock(name))
			{
				Class<?> c = findLoadedClass(name);
				if (c == null)
				{
					try
					{
						c = findClass(name);
					}
					catch (ClassNotFoundException e)
					{
						c = super.loadClass(name, false);
					}
				}
				if (resolve)
				{
					resolveClass(c);
				}
				return c;
			}
		}
	}
}
