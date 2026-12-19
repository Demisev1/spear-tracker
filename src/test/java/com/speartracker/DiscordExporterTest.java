package com.speartracker;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class DiscordExporterTest
{
	private static final String TOKEN = "this-is-a-test-token-not-a-real-webhook";
	private static final String PATH = "webhooks/123456789012345678/" + TOKEN;
	private static final String URL = "https://discord.com/api/" + PATH;
	private static final Instant START = Instant.parse("2026-02-01T23:59:00Z");
	private static final String CSV = "player,count\r\nZed,4\r\nBob,2\r\nAl,2\r\n";

	// Intercept every request in memory. Never open a connection.
	private static DiscordExporter exporter(Interceptor interceptor)
	{
		return new DiscordExporter(new OkHttpClient.Builder()
			.dns(host -> { throw new UnknownHostException("Tests are offline"); })
			.addInterceptor(interceptor).build());
	}

	private static Response.Builder reply(Request request, int status, String body)
	{
		return new Response.Builder().request(request).code(status)
			.message("test").protocol(Protocol.HTTP_1_1)
			.body(ResponseBody.create(MediaType.get("application/json"), body));
	}

	private static String send(DiscordExporter exporter, DiscordReport report, boolean expected) throws Exception
	{
		CompletableFuture<Map.Entry<Boolean, String>> result = new CompletableFuture<>();
		exporter.send(URL, report, (success, message) -> result.complete(Map.entry(success, message)));
		Map.Entry<Boolean, String> outcome = result.get(5, TimeUnit.SECONDS);
		assertEquals(expected, outcome.getKey().booleanValue());
		assertFalse(outcome.getValue().contains(TOKEN));
		return outcome.getValue();
	}

	private static DiscordReport report()
	{
		return new DiscordReport(START, START.plusSeconds(90), Map.of("Zed", 1), new byte[0]);
	}

	private static String multipart(DiscordReport report) throws IOException
	{
		Buffer sink = new Buffer();
		report.writeTo(sink);
		assertEquals(report.contentLength(), sink.size());
		return sink.readUtf8();
	}

	private static JsonObject payload(String multipart)
	{
		int offset = multipart.indexOf("\r\n\r\n") + 4;
		return new JsonParser().parse(multipart.substring(offset, multipart.indexOf("\r\n", offset)))
			.getAsJsonObject();
	}

	@Test
	public void acceptsOnlyOfficialWebhooks()
	{
		assertTrue(DiscordExporter.isValidWebhook(URL));
		assertTrue(DiscordExporter.isValidWebhook("  https://ptb.discord.com/api/v10/" + PATH + "/ "));
		assertFalse(DiscordExporter.isValidWebhook(null));
		assertFalse(DiscordExporter.isValidWebhook(URL.replace("https", "http")));
		assertFalse(DiscordExporter.isValidWebhook(URL.replace("discord.com", "discord.com.invalid")));
		assertFalse(DiscordExporter.isValidWebhook(URL.replace("discord.com", "discord.com@invalid")));
		assertFalse(DiscordExporter.isValidWebhook(URL + "/../messages/2"));
		assertFalse(DiscordExporter.isValidWebhook(URL + "?wait=false"));
		assertFalse(DiscordExporter.isValidWebhook("https://discord.com/channels/123/456"));
	}

	@Test
	public void postsOneSnapshotWithRankingAndFullCsv() throws Exception
	{
		Map<String, Integer> counts = new HashMap<>(Map.of("Zed", 4, "Bob", 2, "Al", 2));
		byte[] bytes = CSV.getBytes(StandardCharsets.UTF_8);
		DiscordReport report = new DiscordReport(START, START.plusSeconds(90), counts, bytes);
		counts.clear();
		bytes[0] = 'X';
		AtomicReference<Request> request = new AtomicReference<>();
		DiscordExporter exporter = exporter(chain ->
		{
			request.set(chain.request());
			return reply(chain.request(), 200, "{}").build();
		});
		send(exporter, report, true);
		assertEquals("POST", request.get().method());
		assertEquals("https://discord.com/api/v10/" + PATH + "?wait=true", request.get().url().toString());
		assertSame(report, request.get().body());
		assertTrue(report.isOneShot());
		assertTrue(report.contentType().toString().startsWith("multipart/form-data"));
		String data = multipart(report);
		assertTrue(data.contains("name=\"payload_json\""));
		assertTrue(data.contains("name=\"files[0]\"; filename=\"spears-20260201-235900Z.csv\""));
		assertTrue(data.contains(CSV));
		JsonObject json = payload(data);
		assertEquals(0, json.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size());
		String content = json.get("content").getAsString();
		assertTrue(content.contains("**8** spears observed from **3** players"));
		assertTrue(content.contains("<t:" + START.getEpochSecond() + ":f>"));
		assertTrue(content.indexOf("Zed") < content.indexOf("Al"));
		assertTrue(content.indexOf("Al") < content.indexOf("Bob"));
	}

	@Test
	public void longRankingStaysUnderLimitAndCannotBreakTheCodeBlock() throws IOException
	{
		Map<String, Integer> counts = new HashMap<>();
		for (int i = 0; i < 500; i++)
		{
			counts.put("PKer " + i, 1);
		}
		counts.put("```\n@everyone", 3);
		DiscordReport report = new DiscordReport(START, START.plusSeconds(90), counts,
			CSV.getBytes(StandardCharsets.UTF_8));
		String data = multipart(report);
		String content = payload(data).get("content").getAsString();
		assertTrue(content.length() <= 2000);
		assertTrue(content.contains("**503** spears observed from **501** players"));
		assertEquals(3, content.split("```", -1).length);
		assertTrue(content.endsWith("more in the attached CSV."));
		assertTrue(data.contains(CSV));
	}

	@Test
	public void rateLimitPreventsEarlyResubmission() throws Exception
	{
		AtomicInteger attempts = new AtomicInteger();
		DiscordExporter exporter = exporter(chain ->
		{
			attempts.incrementAndGet();
			return reply(chain.request(), 429, "{\"retry_after\":59.5}").build();
		});
		assertTrue(send(exporter, report(), false).contains("60s"));
		send(exporter, report(), false);
		assertEquals(1, attempts.get());
	}

	@Test
	public void noSecretsOrAutomaticRetryOnFailure() throws Exception
	{
		AtomicInteger attempts = new AtomicInteger();
		DiscordExporter exporter = exporter(chain ->
		{
			attempts.incrementAndGet();
			throw new IOException(URL);
		});
		assertTrue(send(exporter, report(), false).contains("Check Discord"));
		assertEquals(1, attempts.get());
		send(exporter(chain -> reply(chain.request(), 404, URL).build()), report(), false);
		send(exporter(chain -> reply(chain.request(), 302, URL).build()), report(), false);
	}
}
