package com.safelevelups;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(SafeLevelUpsConfig.GROUP)
public interface SafeLevelUpsConfig extends Config
{
	String GROUP = "safelevelups";

	@ConfigItem(
		keyName = "closeDelay",
		name = "Close delay",
		description = "How long the box stays up after you continue past it. One tick hands straight over to the next level without the chatbox going empty in between, and none takes it down the moment you ask",
		position = 1
	)
	@Range(max = 10)
	@Units(Units.TICKS)
	default int closeDelay()
	{
		return 1;
	}

	@ConfigItem(
		keyName = "continueOnSpace",
		name = "Continue on space",
		description = "Takes the box down on space, the way the game's own boxes answer it. Off leaves space to the game",
		position = 2
	)
	default boolean continueOnSpace()
	{
		return true;
	}

	@ConfigItem(
		keyName = "closeOnClick",
		name = "Close on any click",
		description = "Takes the box down when you click anything else, so walking off or starting a new action gets it out of the way. Off leaves it up until you continue past it",
		position = 3
	)
	default boolean closeOnClick()
	{
		return true;
	}

	@ConfigItem(
		keyName = "clickGrace",
		name = "Click grace",
		description = "How long the box ignores a click that was not aimed at it, so a click you had already lined up does not dismiss a level before you have read it. The click still counts, it just takes effect once this has passed",
		position = 4
	)
	@Range(max = 5000)
	@Units(Units.MILLISECONDS)
	default int clickGrace()
	{
		return 600;
	}
}
