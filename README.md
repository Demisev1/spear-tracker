# Spear Tracker

Review how many Shove specials each member of your clan chat (CC) or friends chat (FC) used during a PK trip. After you end the trip, the RuneLite sidebar ranks RuneScape names (RSNs) by count. You can copy the results as CSV or send a report to a Discord text channel.

![Sample sessions showing chat selection, recording, ranked results and reset confirmation](panel-preview.png)

## Track a trip

1. Open the spear icon in the sidebar. Select **Clan chat**, **Friends chat**, or both. Look for **Joined** next to the chats you plan to track.
2. Choose **Start trip**. The panel shows the elapsed time and connection status. World hops keep the trip active. If selected chat rosters disappear, recording resumes when a roster becomes available.
3. Select **End trip** to stop recording and see your results. This is a manual boundary. The plugin does not detect when combat has ended.
4. Select **Copy CSV** for a local copy, or use the optional Discord export. A trip with zero observed Shoves has no report to send.
5. Select **Reset trip** and then **Clear trip** to discard the local results. **Cancel** keeps the report intact. Reset keeps the chat choices and webhook for your next trip.

### What the numbers mean

Each count represents a Shove animation received by your client. The plugin checks the attacker against your current main CC and FC at the time of the event, including your own RSN if listed. A player in both chats counts once. Two players can each get credit on the same tick.

- It recognizes the two [RuneLite Shove animations](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/AnimationID.java), including the one-handed version. It ignores ordinary attacks, the stun animation on the victim and guest clan chat.
- Counts can miss players outside your client's view, players on other worlds and events during reconnects. A missing name means no Shove was observed.
- A count records a use, regardless of target or location. It cannot confirm that the stun landed.

## Optional Discord export

Create a [Discord webhook](https://support.discord.com/hc/en-us/articles/228383668-Intro-to-Webhooks) for the intended text channel. Paste the webhook URL in **Discord webhook** before or after the trip. Keep the URL private. Anyone with the URL can post through it.

**Send to Discord** posts a ranked summary and a CSV with every recorded RSN and spear count. The summary includes the start and end times. When the ranking exceeds Discord's message limit, the attachment contains the full list. If a send is unconfirmed, check the channel before retrying. A confirmed send locks the button for that trip.

### Privacy

- The plugin stores the trip and masked webhook in memory. Both clear when you disable the plugin or close RuneLite. Resetting a trip leaves any Discord posts in place.
- The plugin contacts Discord only when you choose **Send to Discord**. Discord receives your IP address with the request. Channel readers see player names, counts and trip times. Let the group know before sharing their results.
- No target names, positions, worlds or complete chat rosters are collected for the report. The plugin has no central service or automatic uploads.

## Development

This is a third-party plugin. Check the [RuneLite Plugin Hub](https://runelite.net/plugin-hub) for availability and review the [Jagex client guidelines](https://secure.runescape.com/m=news/third-party-client-guidelines?oldschool=1) before use.

Use a JDK such as Temurin 17. The project targets Java 11 bytecode. From the project directory on Windows, run `.\gradlew.bat test jar` for the offline test suite and plugin JAR or `.\gradlew.bat run` for a development client. On macOS and Linux use `./gradlew`. The first build downloads dependencies. The tests simulate game events and Discord responses without using a real webhook or a live account.

See [RuneLite's development guide](https://github.com/runelite/plugin-hub#creating-new-plugins) for setup and [Jagex Account sign-in](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts) for development clients.

## License

[BSD 2-Clause](LICENSE)
