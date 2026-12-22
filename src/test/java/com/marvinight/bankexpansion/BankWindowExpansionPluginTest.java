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
		liveLog(Paths.get(jar).toAbsolutePath().getParent().getParent().resolve("logs").resolve("test-client.log"));
		RuneLite.main(args);
		new DevReloader(Paths.get(jar)).start();
	}

	/**
	 * Everything the test copy logs also goes to logs/test-client.log next to start-test.bat (the shared folder),
	 * written as it happens, so it can be read while the game runs. Started fresh each launch.
	 */
	private static void liveLog(java.nio.file.Path file)
	{
		try
		{
			java.nio.file.Files.createDirectories(file.getParent());
			ch.qos.logback.classic.LoggerContext ctx = (ch.qos.logback.classic.LoggerContext) org.slf4j.LoggerFactory.getILoggerFactory();
			ch.qos.logback.classic.encoder.PatternLayoutEncoder encoder = new ch.qos.logback.classic.encoder.PatternLayoutEncoder();
			encoder.setContext(ctx);
			encoder.setPattern("%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] %-5level %logger{36} - %msg%n");
			encoder.setCharset(java.nio.charset.StandardCharsets.UTF_8);
			encoder.start();
			ch.qos.logback.core.FileAppender<ch.qos.logback.classic.spi.ILoggingEvent> out = new ch.qos.logback.core.FileAppender<>();
			out.setContext(ctx);
			out.setName("testCopyLiveLog");
			out.setFile(file.toString());
			out.setAppend(false);
			out.setImmediateFlush(true);
			out.setEncoder(encoder);
			out.addFilter(new ch.qos.logback.core.filter.Filter<ch.qos.logback.classic.spi.ILoggingEvent>()
			{
				@Override
				public ch.qos.logback.core.spi.FilterReply decide(ch.qos.logback.classic.spi.ILoggingEvent e)
				{
					// INFO and up from everything (developer mode logs a lot at DEBUG), DEBUG too from this plugin
					return e.getLevel().isGreaterOrEqual(ch.qos.logback.classic.Level.INFO)
						|| e.getLoggerName().startsWith("com.marvinight") ? ch.qos.logback.core.spi.FilterReply.NEUTRAL
						: ch.qos.logback.core.spi.FilterReply.DENY;
				}
			});
			ctx.getLogger("com.marvinight").setLevel(ch.qos.logback.classic.Level.DEBUG);
			out.start();
			ctx.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).addAppender(out);
			System.out.println("Live log: " + file);
		}
		catch (Exception e)
		{
			System.out.println("No live log file: " + e);
		}
	}
}
