package com.speartracker;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.FriendsChatManager;
import net.runelite.api.FriendsChatMember;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SpearTrackerPluginTest
{
	private final SpearTrackerPlugin plugin = new SpearTrackerPlugin();
	private final EventBus bus = new EventBus(error -> { throw new AssertionError(error); });
	private GameState state = GameState.LOGGED_IN;
	private int tick = 42;
	private ClanChannel clan;
	private FriendsChatManager friends;

	@Before
	public void setUp()
	{
		clan = roster(ClanChannel.class, "findMember", ClanChannelMember.class, "Ash", "Both");
		friends = roster(FriendsChatManager.class, "findByName", FriendsChatMember.class, "Elm", "Both");
		plugin.client = stub(Client.class, (self, method, args) ->
		{
			switch (method.getName())
			{
				case "getGameState": return state;
				case "getTickCount": return tick;
				case "getClanChannel": return clan;
				case "getFriendsChatManager": return friends;
				default: throw new AssertionError(method);
			}
		});
		bus.register(plugin);
	}

	@After
	public void tearDown()
	{
		bus.unregister(plugin);
	}

	@Test
	public void unregisteredPluginStopsReceivingEvents()
	{
		plugin.trip.start(true, false);
		animate("Ash", 1064);
		bus.unregister(plugin);
		tick += 5;
		animate("Ash", 1064);
		plugin.trip.end();
		assertEquals(Map.of("Ash", 1), plugin.trip.counts());
	}

	@Test
	public void countsSimultaneousShovesOncePerPlayerAndTick()
	{
		plugin.trip.start(true, true);
		animate("Ash", 1064);
		animate("Elm", 5057);
		animate("Both", 1064);
		animate("Both", 1064);
		animate("Outsider", 5057);
		tick += 4;
		animate("Both", 5057);
		plugin.trip.end();
		assertEquals(Map.of("Ash", 1, "Elm", 1, "Both", 2), plugin.trip.counts());
	}

	@Test
	public void respectsEachChatSelectionAcrossTrips()
	{
		plugin.trip.start(true, false);
		animate("Ash", 1064);
		animate("Elm", 1064);
		plugin.trip.end();
		assertEquals(Map.of("Ash", 1), plugin.trip.counts());

		plugin.trip.reset();
		plugin.trip.start(false, true);
		animate("Ash", 5057);
		animate("Elm", 5057);
		plugin.trip.end();
		assertEquals(Map.of("Elm", 1), plugin.trip.counts());
	}

	@Test
	public void ignoresStabsEffectsVictimsAndNonPlayers()
	{
		plugin.trip.start(true, true);
		animate("Ash", 381);   // Regular dragon spear stab
		animate("Elm", 1065);  // Shove spot animation
		animate("Both", 1066); // Stunned victim
		animate("Ash", -1);
		animate(null, 1064);
		animationEvent(stub(Actor.class, (self, method, args) ->
		{
			if ("getAnimation".equals(method.getName())) return 1064;
			throw new AssertionError(method);
		}));
		plugin.trip.end();
		assertEquals(Map.of(), plugin.trip.counts());
	}

	@Test
	public void checksCurrentRostersAndToleratesMissingChats()
	{
		plugin.trip.start(true, true);
		ClanChannel original = clan;
		clan = null;
		animate("Elm", 1064);
		animate("Ash", 1064);
		friends = null;
		animate("Both", 5057);
		clan = original;
		tick += 4;
		animate("Ash", 1064);
		animate("Elm", 5057);
		plugin.trip.end();
		assertEquals(Map.of("Ash", 1, "Elm", 1), plugin.trip.counts());
	}

	@Test
	public void hopRetainsTripButClearsTickDeduplication()
	{
		plugin.trip.start(true, true);
		animate("Ash", 1064);
		changeState(GameState.HOPPING);
		animate("Elm", 5057);
		changeState(GameState.LOGGED_IN);
		animate("Ash", 1064); // The new world can reuse the previous tick number.
		plugin.trip.end();
		assertEquals(Map.of("Ash", 2), plugin.trip.counts());
	}

	@Test
	public void ignoresEventsOutsideTheTrip()
	{
		animate("Both", 1064);
		plugin.trip.start(true, true);
		animate("Elm", 1064);
		plugin.trip.end();
		animate("Ash", 5057);
		assertEquals(Map.of("Elm", 1), plugin.trip.counts());
	}

	private void changeState(GameState next)
	{
		state = next;
		GameStateChanged event = new GameStateChanged();
		event.setGameState(next);
		bus.post(event);
	}

	private void animate(String name, int id)
	{
		animationEvent(stub(Player.class, (self, method, args) ->
		{
			switch (method.getName())
			{
				case "getName": return name;
				case "getAnimation": return id;
				default: throw new AssertionError(method);
			}
		}));
	}

	private void animationEvent(Actor actor)
	{
		AnimationChanged event = new AnimationChanged();
		event.setActor(actor);
		bus.post(event);
	}

	private static <T> T roster(Class<T> type, String lookup, Class<?> memberType, String... names)
	{
		return stub(type, (self, method, args) ->
		{
			if (!lookup.equals(method.getName())) throw new AssertionError(method);
			for (String name : names)
			{
				if (name.equalsIgnoreCase((String) args[0]))
				{
					return stub(memberType, (member, getter, ignored) ->
					{
						if ("getName".equals(getter.getName())) return name;
						throw new AssertionError(getter);
					});
				}
			}
			return null;
		});
	}

	private static <T> T stub(Class<T> type, InvocationHandler handler)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{ type }, handler));
	}
}
