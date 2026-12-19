package com.speartracker;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import net.runelite.client.ui.PluginPanel;

final class SpearPanel extends PluginPanel
{
	enum Chats
	{
		OFFLINE, NONE, CLAN, FRIENDS, BOTH;

		static Chats online(boolean clan, boolean friends)
		{
			return clan ? (friends ? BOTH : CLAN) : (friends ? FRIENDS : NONE);
		}
	}

	private static final Color INK = new Color(0xF4F4F5);
	private static final Color MUTED = new Color(0xB9BFC8);
	private static final Color GOLD = new Color(0xFFCA85);
	private static final Color GREEN = new Color(0x83DEAE);
	private static final Color WARNING = new Color(0xFF9A89);
	private static final Color SURFACE = new Color(0x24262B);
	private static final Color ACTION = new Color(0x33684F);
	private static final Color DISCORD = new Color(0x4958C7);

	private final SpearTrip trip;
	private final DiscordExporter exporter;
	private final Supplier<Chats> chats;
	private final JCheckBox clan = check("Clan chat");
	private final JCheckBox friends = check("Friends chat");
	private final JLabel ccState = label("", 12, MUTED);
	private final JLabel fcState = label("", 12, MUTED);
	private final JLabel state = label("", 13, GOLD);
	private final JLabel elapsed = label("", 13, INK);
	private final JButton start = button("Start trip", ACTION);
	private final JButton send = button("Send to Discord", DISCORD);
	private final JButton reset = button("Reset trip", null);
	private final JPasswordField webhook = new JPasswordField();
	private final JTextArea feedback = note("");
	private final Timer timer = new Timer(1000, e -> updateStatus());
	private boolean sending;
	private boolean sent;
	private boolean disposed;

	SpearPanel(SpearTrip trip, DiscordExporter exporter, Supplier<Chats> chats)
	{
		this.trip = trip;
		this.exporter = exporter;
		this.chats = chats;
		clan.addActionListener(e -> updateStatus());
		friends.addActionListener(e -> updateStatus());
		start.addActionListener(e ->
		{
			trip.start(clan.isSelected(), friends.isSelected());
			render(false);
		});
		send.addActionListener(e -> sendReport());
		reset.addActionListener(e -> render(true));
		webhook.setColumns(12);
		webhook.putClientProperty("JTextField.placeholderText", "Paste webhook URL");
		webhook.setToolTipText("Paste the Discord channel webhook here. Kept in memory only.");
		webhook.getAccessibleContext().setAccessibleName("Discord webhook URL");
		render(false);
	}

	@Override
	public void onActivate()
	{
		updateStatus();
		timer.start();
	}

	@Override
	public void onDeactivate()
	{
		timer.stop();
	}

	void dispose()
	{
		disposed = true;
		timer.stop();
		webhook.setText("");
	}

	private void render(boolean confirming)
	{
		removeAll();
		JLabel title = label("Spear Tracker", 17, INK);
		title.setIcon(new ImageIcon(SpearIcon.draw(26)));
		title.setIconTextGap(9);
		title.setBorder(BorderFactory.createEmptyBorder(5, 2, 7, 0));
		add(title);
		add(row(state, elapsed, SURFACE, 9));

		if (trip.phase() != SpearTrip.Phase.FINISHED)
		{
			boolean ready = trip.phase() == SpearTrip.Phase.READY;
			add(heading("Track players in"));
			clan.setEnabled(ready);
			friends.setEnabled(ready);
			add(row(clan, ccState, null, 0));
			add(row(friends, fcState, null, 0));
			if (ready)
			{
				add(start);
				add(note("Only nearby Shoves count. End the trip to see results."));
				addWebhook();
				add(note("Optional. The URL clears when the plugin closes."));
			}
			else
			{
				JButton end = button("End trip", new Color(0x93453E));
				end.addActionListener(e ->
				{
					trip.end();
					render(false);
				});
				add(end);
				add(note("Counts survive world hops. End the trip to see results."));
			}
		}
		else
		{
			showResults(confirming);
		}
		updateStatus();
		revalidate();
		repaint();
	}

	private void addWebhook()
	{
		JLabel caption = heading("Discord webhook");
		caption.setLabelFor(webhook);
		add(caption);
		add(webhook);
	}

	private void showResults(boolean confirming)
	{
		Map<String, Integer> counts = trip.counts();
		int total = counts.values().stream().mapToInt(Integer::intValue).sum();
		add(heading(total + (total == 1 ? " spear" : " spears") + "   /   " + counts.size()
			+ (counts.size() == 1 ? " player" : " players")));

		if (confirming)
		{
			JTextArea warning = note(sent ? "Clear local results? Your Discord post will stay up."
				: "Clear these results? This trip hasn't been sent to Discord.");
			warning.setForeground(WARNING);
			add(warning);
			JButton keep = button("Cancel", null);
			keep.addActionListener(e -> render(false));
			JButton clear = button("Clear trip", new Color(0x93453E));
			clear.addActionListener(e ->
			{
				trip.reset();
				sent = false;
				feedback.setText("");
				refreshButtons();
				render(false);
			});
			add(pair(keep, clear));
		}
		else if (!counts.isEmpty())
		{
			addWebhook();
			JTextArea disclosure = note("Discord sees your IP address. The post includes RSNs, spear counts, trip times and a CSV.");
			disclosure.setRows(3);
			add(disclosure);
			send.getAccessibleContext().setAccessibleDescription(disclosure.getText());
			add(send);
			JButton copy = button("Copy CSV", null);
			copy.addActionListener(e -> copyCsv());
			JPanel actions = new JPanel(new BorderLayout(0, 3));
			actions.setOpaque(false);
			actions.add(pair(copy, reset), BorderLayout.NORTH);
			feedback.setVisible(!feedback.getText().isEmpty());
			actions.add(feedback, BorderLayout.CENTER);
			add(actions);
		}
		else
		{
			add(note("No Shoves were recorded for the selected chats."));
			add(reset);
		}

		if (!counts.isEmpty())
		{
			add(row(label("RSN", 12, MUTED), label("Spears", 12, MUTED), null, 4));
			counts.forEach((rsn, number) ->
				add(row(label(rsn, 13, INK), label(number.toString(), 13, GOLD), SURFACE, 5)));
		}
	}

	private void updateStatus()
	{
		long seconds = trip.elapsedSeconds();
		elapsed.setText(String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600,
			seconds / 60 % 60, seconds % 60));
		if (trip.phase() == SpearTrip.Phase.FINISHED)
		{
			state.setText("Trip complete");
			state.setForeground(GOLD);
			return;
		}

		Chats current = chats.get();
		boolean cc = current == Chats.CLAN || current == Chats.BOTH;
		boolean fc = current == Chats.FRIENDS || current == Chats.BOTH;
		chatLabel(ccState, cc);
		chatLabel(fcState, fc);
		boolean selected = clan.isSelected() || friends.isSelected();
		boolean connected = cc && clan.isSelected() || fc && friends.isSelected();
		boolean recording = trip.phase() == SpearTrip.Phase.RECORDING;
		start.setEnabled(selected);
		state.setText(!selected ? "Select a chat" : current == Chats.OFFLINE ? "Waiting for login"
			: !connected ? "Waiting for chat" : recording ? "Recording" : "Ready");
		state.setForeground(connected ? GREEN : GOLD);
	}

	private static void chatLabel(JLabel label, boolean joined)
	{
		label.setText(joined ? "Joined" : "Not joined");
		label.setForeground(joined ? GREEN : MUTED);
	}

	private void sendReport()
	{
		if (sending || sent || trip.phase() != SpearTrip.Phase.FINISHED)
		{
			return;
		}
		char[] input = webhook.getPassword();
		String url = new String(input).trim();
		Arrays.fill(input, '\0');
		if (!DiscordExporter.isValidWebhook(url))
		{
			message("Paste a Discord webhook URL for a text channel.", WARNING);
			webhook.requestFocusInWindow();
			webhook.selectAll();
			return;
		}
		sending = true;
		refreshButtons();
		message("Sending report…", MUTED);
		exporter.send(url, trip.report(), (success, status) -> SwingUtilities.invokeLater(() ->
		{
			if (!disposed)
			{
				sending = false;
				sent = success;
				refreshButtons();
				message(status, success ? GREEN : WARNING);
			}
		}));
	}

	private void refreshButtons()
	{
		send.setEnabled(!sent && !sending);
		send.setText(sent ? "Sent to Discord" : sending ? "Sending…" : "Send to Discord");
		webhook.setEnabled(!sent && !sending);
		reset.setEnabled(!sending);
	}

	private void copyCsv()
	{
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(trip.csv()), null);
			message("CSV copied to clipboard.", GREEN);
		}
		catch (IllegalStateException | SecurityException e)
		{
			message("Clipboard busy. Try again.", WARNING);
		}
	}

	private void message(String text, Color color)
	{
		feedback.setForeground(color);
		feedback.setText(text);
		feedback.setVisible(true);
	}

	private static JPanel row(JComponent left, JComponent right, Color color, int padding)
	{
		JPanel row = new JPanel(new BorderLayout(3, 0));
		row.setOpaque(color != null);
		row.setBackground(color);
		row.setBorder(BorderFactory.createEmptyBorder(padding, 7, padding, 7));
		row.add(left, BorderLayout.CENTER);
		row.add(right, BorderLayout.EAST);
		return row;
	}

	private static JPanel pair(JComponent left, JComponent right)
	{
		JPanel pair = new JPanel(new GridLayout(1, 2, 5, 0));
		pair.setOpaque(false);
		pair.add(left);
		pair.add(right);
		return pair;
	}

	private static JLabel heading(String text)
	{
		JLabel label = label(text, 13, INK);
		label.setBorder(BorderFactory.createEmptyBorder(8, 3, 3, 0));
		return label;
	}

	private static JLabel label(String text, int size, Color color)
	{
		JLabel label = new JLabel(text);
		label.setForeground(color);
		label.setFont(label.getFont().deriveFont(size > 12 ? Font.BOLD : Font.PLAIN, (float) size));
		return label;
	}

	private static JCheckBox check(String text)
	{
		JCheckBox box = new JCheckBox(text, true);
		box.setOpaque(false);
		box.setForeground(INK);
		return box;
	}

	private static JButton button(String text, Color background)
	{
		JButton button = new JButton(text);
		button.setMargin(new java.awt.Insets(6, 2, 6, 2));
		button.setFont(button.getFont().deriveFont(Font.BOLD, 13f));
		button.setForeground(INK);
		button.setBackground(background == null ? new Color(0x454950) : background);
		return button;
	}

	private static JTextArea note(String text)
	{
		JTextArea area = new JTextArea(text, 2, 1);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setEditable(false);
		area.setFocusable(false);
		area.setOpaque(false);
		area.setBorder(BorderFactory.createEmptyBorder(4, 4, 5, 4));
		area.setFont(new JLabel().getFont().deriveFont(Font.PLAIN, 13f));
		area.setForeground(MUTED);
		return area;
	}
}
