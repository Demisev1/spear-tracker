package com.speartracker;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.FriendsChatManager;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.gameval.AnimationID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.Text;
import okhttp3.OkHttpClient;

@PluginDescriptor(
	name = "Spear Tracker",
	description = "Review clan and friends chat Shove counts after a PK trip and export them to Discord.",
	tags = {"spear", "shove", "clan", "friends", "trip", "discord"}
)
public class SpearTrackerPlugin extends Plugin
{
	@Inject Client client;
	@Inject private ClientToolbar toolbar;
	@Inject private OkHttpClient http;

	final SpearTrip trip = new SpearTrip();
	private SpearPanel panel;
	private NavigationButton navigation;
	private volatile SpearPanel.Chats chats = SpearPanel.Chats.OFFLINE;

	@Override
	protected void startUp()
	{
		panel = new SpearPanel(trip, new DiscordExporter(http), () -> chats);
		navigation = NavigationButton.builder()
			.tooltip("Spear Tracker")
			.icon(SpearIcon.draw(20))
			.priority(6)
			.panel(panel)
			.build();
		toolbar.addNavigation(navigation);
	}

	@Override
	protected void shutDown()
	{
		toolbar.removeNavigation(navigation);
		panel.dispose();
		trip.reset();
		chats = SpearPanel.Chats.OFFLINE;
		panel = null;
		navigation = null;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// The panel reads only this connection status, never the client from Swing.
		chats = SpearPanel.Chats.online(client.getClanChannel() != null,
			client.getFriendsChatManager() != null);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.HOPPING || state == GameState.CONNECTION_LOST
			|| state == GameState.LOGIN_SCREEN || state == GameState.LOGGING_IN)
		{
			chats = SpearPanel.Chats.OFFLINE;
			trip.clearTicks();
		}
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		if (trip.phase() != SpearTrip.Phase.RECORDING || !(event.getActor() instanceof Player)
			|| client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		Player player = (Player) event.getActor();
		int animation = player.getAnimation();
		// The attacker's Shove animations, not the target's stun or a spot effect.
		if (animation != AnimationID.SHOVE && animation != AnimationID.SHOVE_1H)
		{
			return;
		}

		String name = player.getName();
		if (name == null || name.isBlank())
		{
			return;
		}
		String rsn = Text.removeTags(name);
		ClanChannel cc = client.getClanChannel();
		FriendsChatManager fc = client.getFriendsChatManager();
		trip.record(rsn, cc != null && cc.findMember(rsn) != null,
			fc != null && fc.findByName(rsn) != null, client.getTickCount());
	}
}
