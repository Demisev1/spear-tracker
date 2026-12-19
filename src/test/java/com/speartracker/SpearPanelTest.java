package com.speartracker;

import java.awt.Component;
import java.awt.Container;
import java.net.UnknownHostException;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpearPanelTest
{
	private final SpearTrip trip = new SpearTrip();
	private SpearPanel panel;

	@Test
	public void resetRequiresConfirmationAndPreservesChatChoices()
		throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			panel = new SpearPanel(trip, new DiscordExporter(new OkHttpClient()), () -> SpearPanel.Chats.BOTH);
			click("Clan chat");
			click("Friends chat");
			assertFalse(button("Start trip").isEnabled());
			click("Friends chat");
			click("Start trip");
			trip.record("Elm", false, true, 15);
			trip.record("Ash", true, false, 15);
			assertNull(find(panel, JButton.class, "Send to Discord"));
			click("End trip");
			assertEquals(Map.of("Elm", 1), trip.counts());
			click("Reset trip");
			click("Cancel");
			assertEquals(Map.of("Elm", 1), trip.counts());
			click("Reset trip");
			click("Clear trip");
			assertEquals(SpearTrip.Phase.READY, trip.phase());
			assertTrue(trip.counts().isEmpty());
			assertFalse(button("Clan chat").isSelected());
			assertTrue(button("Friends chat").isSelected());
			click("Start trip");
			click("End trip");
			assertNull(find(panel, JButton.class, "Send to Discord"));
			assertTrue(button("Reset trip").isEnabled());
			panel.dispose();
		});
	}

	@Test
	public void failedSendRetainsReportAndConfirmedSendCannotDoublePost() throws Exception
	{
		AtomicInteger posts = new AtomicInteger();
		AtomicReference<String> body = new AtomicReference<>();
		CountDownLatch failed = new CountDownLatch(1);
		CountDownLatch sent = new CountDownLatch(1);
		OkHttpClient client = new OkHttpClient.Builder()
			.dns(host -> { throw new UnknownHostException("Offline test"); })
			.addInterceptor(chain ->
			{
				Buffer data = new Buffer();
				chain.request().body().writeTo(data);
				body.set(data.readUtf8());
				return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
					.code(posts.incrementAndGet() == 1 ? 404 : 200).message("simulated")
					.body(ResponseBody.create(MediaType.get("application/json"), "{}")).build();
			}).build();
		SwingUtilities.invokeAndWait(() ->
		{
			panel = new SpearPanel(trip, new DiscordExporter(client), () -> SpearPanel.Chats.BOTH);
			click("Start trip");
			trip.record("Ruby", true, false, 21);
			trip.record("Ruby", true, true, 26);
			click("End trip");
			assertDisclosureVisible();
			click("Send to Discord");
			assertDisclosureVisible();
			assertEquals(0, posts.get());
			JPasswordField field = find(panel, JPasswordField.class, null);
			assertTrue(field.echoCharIsSet());
			field.setText("https://discord.com/api/webhooks/123456789012345678/only-a-simulated-token-for-testing");
			button("Send to Discord").addPropertyChangeListener("text", event ->
			{
				if ("Send to Discord".equals(event.getNewValue())) failed.countDown();
				if ("Sent to Discord".equals(event.getNewValue())) sent.countDown();
			});
			click("Send to Discord");
			assertFalse(button("Reset trip").isEnabled());
			assertFalse(button("Sending…").isEnabled());
			assertDisclosureVisible();
		});
		assertTrue(failed.await(5, TimeUnit.SECONDS));
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(Map.of("Ruby", 2), trip.counts());
			assertTrue(button("Reset trip").isEnabled());
			assertDisclosureVisible();
			click("Send to Discord");
		});
		assertTrue(sent.await(5, TimeUnit.SECONDS));
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(2, posts.get());
			assertTrue(body.get().contains("RSN,Spears\r\nRuby,2\r\n"));
			assertFalse(button("Sent to Discord").isEnabled());
			assertDisclosureVisible();
			click("Reset trip");
			click("Clear trip");
			assertTrue(trip.counts().isEmpty());
			JPasswordField field = find(panel, JPasswordField.class, null);
			assertTrue(field.isEnabled());
			assertTrue(field.getPassword().length > 0);
			panel.dispose();
			assertEquals(0, field.getPassword().length);
		});
	}

	private void assertDisclosureVisible()
	{
		JTextArea disclosure = find(panel, JTextArea.class, null);
		assertNotNull(disclosure);
		assertTrue(disclosure.isVisible());
		String text = disclosure.getText();
		assertTrue(text.contains("Discord") && text.contains("IP address"));
		assertTrue(text.contains("RSNs") && text.contains("spear counts") && text.contains("trip times"));
	}

	private AbstractButton button(String caption)
	{
		AbstractButton button = find(panel, AbstractButton.class, caption);
		assertNotNull(caption, button);
		return button;
	}

	private void click(String caption)
	{
		AbstractButton button = button(caption);
		assertTrue(caption, button.isEnabled());
		button.doClick(0);
	}

	private static <T extends Component> T find(Container parent, Class<T> type, String caption)
	{
		for (Component child : parent.getComponents())
		{
			if (type.isInstance(child) && (caption == null || caption.equals(((AbstractButton) child).getText())))
			{
				return type.cast(child);
			}
			if (child instanceof Container)
			{
				T result = find((Container) child, type, caption);
				if (result != null) return result;
			}
		}
		return null;
	}
}
