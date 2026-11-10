package com.safelevelups;

import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.ScriptID;
import net.runelite.api.Skill;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.vars.InputType;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(
	name = "Safe Level Ups",
	description = "Shows the level up box in the chatbox without the game interrupting you",
	tags = {"level", "skill", "experience", "hardcore", "ironman"}
)
public class SafeLevelUpsPlugin extends Plugin implements KeyListener
{
	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private KeyManager keyManager;

	/**
	 * A 99 also brings a second pop-up on another interface, pointing at the skillcape seller. Its
	 * wording is written per skill and only the server knows it, so that one is left to the game.
	 */
	private static final int MAX_ANNOUNCED_LEVEL = Experience.MAX_REAL_LEVEL;

	private static final Skill[] SKILLS = Skill.values();

	/**
	 * No experience remembered for a skill yet, so the next update is a starting point, not a level up.
	 */
	private static final int UNKNOWN = -1;

	/**
	 * How long the chatbox is left empty between one box coming down and the next going up. The game
	 * puts a level up on screen by being asked for it and answering, and that round trip is what the
	 * player is used to seeing: continue, a beat, the next one. Straight through on the same frame
	 * reads as a flicker and the level in the middle can go past unread.
	 */
	private static final int GAP_TICKS = 2;

	/**
	 * No box has come down yet, kept far enough back that the gap since is never short enough to hold
	 * the first one of a login up.
	 */
	private static final int NEVER = Integer.MIN_VALUE / 2;

	private final int[] lastExperience = forgottenExperience();
	private final Deque<LevelUp> pending = new ArrayDeque<>();
	private LevelUpInterface levelUpInterface;

	/**
	 * Whether the game has its own level up box on screen. Both boxes are the same interface, and the
	 * client holds one copy of an interface, so one of them being up is the other one being refused.
	 */
	private boolean gameLevelUp;

	/**
	 * The tick the last box came down on, whichever way it went, and whether one was up the frame
	 * before, which is how the coming down is noticed.
	 */
	private int closedTick = NEVER;
	private boolean wasOpen;

	@Override
	protected void startUp()
	{
		levelUpInterface = new LevelUpInterface(client);
		keyManager.registerKeyListener(this);
		clientThread.invoke(this::rememberExperience);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(this);
		clientThread.invoke(levelUpInterface::close);
		forget();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();

		// A loading screen is a new region, not a new player. Forgetting here would swallow the next
		// level up, because the first experience update after it would look like a starting point
		if (state == GameState.LOGGED_IN || state == GameState.LOADING)
		{
			return;
		}

		// Experience is only known once logged in, and belongs to whoever logs in next
		levelUpInterface.close();
		forget();
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		Skill skill = event.getSkill();
		int experience = event.getXp();
		int index = skill.ordinal();
		int previous = lastExperience[index];
		lastExperience[index] = experience;

		// The first update after logging in is the starting point, not a level up
		if (previous == UNKNOWN || experience <= previous)
		{
			return;
		}

		int level = Experience.getLevelForXp(experience);
		if (level > Experience.getLevelForXp(previous) && level <= MAX_ANNOUNCED_LEVEL)
		{
			announce(skill, level);
		}
	}

	/**
	 * A second level in a skill whose box is already on screen, or already waiting its turn, is the
	 * same news one level further on, so it takes the place of the level it follows rather than
	 * queueing behind it. Levelling twice in one action, which a full inventory of potions does, then
	 * reads as the level the player ended on instead of making them dismiss a level they are already
	 * past. Another skill is news of its own, so it still waits for the box in front of it.
	 */
	private void announce(Skill skill, int level)
	{
		if (levelUpInterface.isShowing(skill))
		{
			levelUpInterface.showLevel(level);
			return;
		}

		for (LevelUp queued : pending)
		{
			if (queued.skill == skill)
			{
				queued.level = level;
				return;
			}
		}

		pending.add(new LevelUp(skill, level));
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		// The game showed its own level up interface, so ours would only repeat it
		if (event.getGroupId() == InterfaceID.LEVELUP_DISPLAY && !levelUpInterface.isOpen())
		{
			gameLevelUp = true;
			pending.clear();
		}
	}

	/**
	 * The game's own box going away, which hands the interface back. Ours closing comes through here
	 * too and is already false by then, so this is read as the interface being free either way.
	 */
	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (event.getGroupId() == InterfaceID.LEVELUP_DISPLAY)
		{
			gameLevelUp = false;
		}
	}

	/**
	 * The game closing the chatbox for something of its own, which takes the box with it. Noticing it
	 * here is what keeps a box that has already gone from being counted as still on screen.
	 */
	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (event.getScriptId() == ScriptID.MESSAGE_LAYER_CLOSE)
		{
			levelUpInterface.onMessageLayerClosed();
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		boolean open = levelUpInterface.isOpen();

		// A click on the box is about the box, and the rest of it is not something to read as the
		// player having moved on
		if (open && (event.getParam1() >>> 16) == InterfaceID.LEVELUP_DISPLAY)
		{
			continued(event);
			return;
		}

		// Walking off, or starting anything else, says the player is done being told about levels.
		// A quest hands out enough of them at once to be standing in the way for a while otherwise.
		// Read in the beat between two boxes as well as under one: the chatbox is empty in there but
		// the levels behind it are still coming, and a step taken in that moment means the same as a
		// step taken while one is up
		if (!open && pending.isEmpty())
		{
			return;
		}

		pending.clear();

		// Whatever the click was for, it goes through to the game. The box just gets out of the way
		if (open)
		{
			levelUpInterface.requestClose();
		}
	}

	/**
	 * Continue, which the client answers by telling the server to take the box down. The server never
	 * put it up, so nothing comes back, and what the player is left with is a prompt reading
	 * "Please wait..." over a box that never closes. The click is answered here instead and stops
	 * here, so the box comes down and no resume is sent for an interface the server does not have.
	 * <p>
	 * It arrives either as the dialogue continue the client handles itself or as an op on the prompt,
	 * depending on how the interface was built, so both are taken.
	 */
	private void continued(MenuOptionClicked event)
	{
		if (event.getMenuAction() != MenuAction.WIDGET_CONTINUE
			&& event.getParam1() != InterfaceID.LevelupDisplay.CONTINUE)
		{
			return;
		}

		event.consume();
		levelUpInterface.requestCloseNow();
	}

	@Override
	public void keyTyped(KeyEvent event)
	{
		if (event.getKeyChar() != ' ' || !levelUpInterface.isOpen())
		{
			return;
		}

		// A space belongs to the chatbox if the player is part way through typing something
		String typed = client.getVarcStrValue(VarClientID.CHATINPUT);
		if (typed != null && !typed.isEmpty())
		{
			return;
		}

		levelUpInterface.requestCloseNow();
		event.consume();
	}

	@Override
	public void keyPressed(KeyEvent event)
	{
	}

	@Override
	public void keyReleased(KeyEvent event)
	{
	}

	/**
	 * A click asking the box to close is honoured here rather than on the game tick, so the time it
	 * stays up is the time the player actually sees rather than that plus up to a tick.
	 */
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		levelUpInterface.onClientTick();

		// Read after the close above, so a box that just went is counted as gone from this frame on
		boolean open = levelUpInterface.isOpen();
		if (wasOpen && !open)
		{
			closedTick = client.getTickCount();
		}
		wasOpen = open;

		showNext();
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		levelUpInterface.onGameTick();
	}

	/**
	 * Puts the next level waiting on screen, if there is one and the chatbox is free to take it.
	 */
	private void showNext()
	{
		// Asking for the interface while the game has it would only be refused, and being refused
		// costs the chatbox a flicker on the way back out
		if (pending.isEmpty() || levelUpInterface.isOpen() || gameLevelUp)
		{
			return;
		}

		// A beat between boxes, the way the game answers a continue a round trip later rather than
		// at once. The first box of a run does not wait, since nothing came down before it
		if (client.getTickCount() - closedTick < GAP_TICKS)
		{
			return;
		}

		// Wait for the chatbox to be free, so this never replaces a dialogue the player is reading
		Widget chatbox = client.getWidget(InterfaceID.Chatbox.MES_LAYER);
		if (chatbox == null || !chatbox.isHidden())
		{
			return;
		}

		// A prompt such as "Enter amount:" or a bank search draws on the chatbox's own text
		// components, which sit beside the message layer rather than inside it, so the layer still
		// reads as hidden while they are on screen. The input type is what says the chatbox is busy,
		// and it covers panels other plugins put there as well as the game's own prompts
		if (client.getVarcIntValue(VarClientID.MESLAYERMODE) != InputType.NONE.getType())
		{
			return;
		}

		// Taken off the queue once it is actually on screen. A level the client would not show is a
		// level the player has still not been told about, so it waits its turn again rather than
		// being dropped on the floor, which on a quest handing out several at once would be most of
		// them
		LevelUp levelUp = pending.peek();
		if (levelUpInterface.open(levelUp.skill, levelUp.level))
		{
			pending.remove();
		}
	}

	private void rememberExperience()
	{
		forget();
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}

		for (Skill skill : SKILLS)
		{
			lastExperience[skill.ordinal()] = client.getSkillExperience(skill);
		}
	}

	private void forget()
	{
		Arrays.fill(lastExperience, UNKNOWN);
		pending.clear();
		gameLevelUp = false;
		closedTick = NEVER;
		wasOpen = false;
	}

	/**
	 * A zeroed table would read as a real skill sitting at no experience, so it starts out unknown.
	 */
	private static int[] forgottenExperience()
	{
		int[] table = new int[SKILLS.length];
		Arrays.fill(table, UNKNOWN);
		return table;
	}

	private static class LevelUp
	{
		private final Skill skill;

		/**
		 * Not final: a further level in the same skill overwrites the one waiting rather than adding
		 * another box behind it.
		 */
		private int level;

		private LevelUp(Skill skill, int level)
		{
			this.skill = skill;
			this.level = level;
		}
	}
}
