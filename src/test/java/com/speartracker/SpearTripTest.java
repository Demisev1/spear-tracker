package com.speartracker;

import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpearTripTest
{
	private final SpearTrip trip = new SpearTrip();

	@Test
	public void aMemberOfBothChatsHasOneNameAndOneCountPerTick()
	{
		trip.start(true, true);
		trip.record("Red\u00A0Fox", true, true, 9);
		trip.record("red_fox", true, false, 9);
		trip.record("RED FOX", false, true, 14);
		trip.record("<img=1>Star", true, false, 14);
		trip.record("ash", true, false, 14);
		trip.end();
		assertEquals("RSN,Spears\r\nRed Fox,2\r\nash,1\r\nStar,1\r\n", trip.csv());
	}

	@Test
	public void resettingStartsAnIndependentTripEvenOnTheSameTick()
	{
		trip.start(true, true);
		trip.record("Ember", true, true, 12);
		trip.record("Rain", true, false, 12);
		trip.end();
		Map<String, Integer> previous = trip.counts();
		assertThrows(IllegalStateException.class, () -> trip.start(true, false));
		trip.reset();
		assertEquals(SpearTrip.Phase.READY, trip.phase());
		assertTrue(trip.counts().isEmpty());
		assertEquals(0, trip.elapsedSeconds());
		trip.start(true, false);
		trip.record("Ember", true, false, 12);
		trip.end();
		assertEquals(Map.of("Ember", 1), trip.counts());
		assertEquals(Map.of("Ember", 1, "Rain", 1), previous);
	}

	@Test
	public void reportingIsOnlyAvailableAfterEnd()
	{
		assertThrows(IllegalStateException.class, () -> trip.start(false, false));
		assertThrows(IllegalStateException.class, trip::csv);
		trip.start(false, true);
		trip.record("Member", true, true, 16);
		assertTrue(trip.counts().isEmpty());
		assertThrows(IllegalStateException.class, trip::report);
		trip.end();
		assertThrows(UnsupportedOperationException.class, () -> trip.counts().clear());
		assertTrue(trip.report().csvSize() > 0);
	}

	@Test
	public void invalidNamesCannotCreateSpreadsheetFormulasOrExtraRows()
	{
		trip.start(true, true);
		for (String invalid : new String[]{"", "   ", "=evil", "+bad", "a,b", "X\r\nY", "@x", "_", null})
		{
			trip.record(invalid, true, true, 0);
		}
		trip.record("-1", true, false, 1);
		trip.end();
		assertEquals("RSN,Spears\r\n'-1,1\r\n", trip.csv());
	}
}
