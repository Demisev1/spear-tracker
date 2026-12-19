package com.speartracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okio.BufferedSink;

/** A single immutable snapshot, including the CSV for every player in the trip. */
final class DiscordReport extends RequestBody
{
	private static final DateTimeFormatter DATE = DateTimeFormatter
		.ofPattern("uuuuMMdd-HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC);
	private static final int CONTENT_LIMIT = 2000;
	private final MultipartBody body;
	private final int csvSize;

	DiscordReport(Instant started, Instant ended, Map<String, Integer> counts, byte[] csv)
	{
		JsonObject mentions = new JsonObject();
		mentions.add("parse", new JsonArray());
		JsonObject payload = new JsonObject();
		payload.addProperty("content", summary(started, ended, counts));
		payload.add("allowed_mentions", mentions);

		csvSize = csv.length;
		body = new MultipartBody.Builder().setType(MultipartBody.FORM)
			.addFormDataPart("payload_json", null,
				RequestBody.create(MediaType.get("application/json"), payload.toString()))
			.addFormDataPart("files[0]", "spears-" + DATE.format(started) + ".csv",
				RequestBody.create(MediaType.get("text/csv; charset=utf-8"), csv.clone()))
			.build();
	}

	private static String summary(Instant started, Instant ended, Map<String, Integer> counts)
	{
		List<Map.Entry<String, Integer>> ranked = new ArrayList<>(counts.entrySet());
		ranked.sort(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
			.thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)));
		long total = counts.values().stream().mapToLong(Integer::longValue).sum();
		StringBuilder text = new StringBuilder("**PK trip \u2022 Spear Tracker**\n")
			.append("<t:").append(started.getEpochSecond()).append(":f> \u2192 <t:")
			.append(ended.getEpochSecond()).append(":f>\n")
			.append("**").append(total).append(total == 1 ? "** spear" : "** spears")
			.append(" observed from **").append(ranked.size())
			.append(ranked.size() == 1 ? "** player" : "** players");
		if (ranked.isEmpty())
		{
			return text.toString();
		}

		text.append("\n```\n  #  RSN             Spears\n");
		int shown = 0;
		for (Map.Entry<String, Integer> entry : ranked)
		{
			// Keep names inside the code block even if they contain unexpected formatting.
			String name = entry.getKey().replaceAll("[^\\p{L}\\p{N} _-]", " ");
			String row = String.format(Locale.ROOT, "%3d  %-12.12s  %6d\n", shown + 1, name, entry.getValue());
			// Reserve room for the closing fence and the number of players left in the CSV.
			if (text.length() + row.length() + 48 > CONTENT_LIMIT)
			{
				break;
			}
			text.append(row);
			shown++;
		}
		text.append("```");
		if (shown < ranked.size())
		{
			text.append("\n").append(ranked.size() - shown).append(" more in the attached CSV.");
		}
		return text.toString();
	}

	int csvSize()
	{
		return csvSize;
	}

	@Override
	public MediaType contentType()
	{
		return body.contentType();
	}

	@Override
	public long contentLength() throws IOException
	{
		return body.contentLength();
	}

	@Override
	public void writeTo(BufferedSink sink) throws IOException
	{
		body.writeTo(sink);
	}

	@Override
	public boolean isOneShot()
	{
		// Even a 503 with Retry-After: 0 must not cause an automatic second POST.
		return true;
	}
}
