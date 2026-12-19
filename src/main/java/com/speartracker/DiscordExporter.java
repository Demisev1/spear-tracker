package com.speartracker;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

final class DiscordExporter
{
	private static final Pattern WEBHOOK = Pattern.compile(
		"https://(?:(?:canary|ptb)\\.)?discord(?:app)?\\.com/api/(?:v10/)?webhooks/"
			+ "([0-9]{15,20})/([A-Za-z0-9_.-]{30,200})/?");
	private static final int MAX_CSV_BYTES = 20 * 1024 * 1024;
	private static final String UNCONFIRMED = "Unconfirmed. Check Discord first.";
	private final OkHttpClient client;
	private final AtomicBoolean sending = new AtomicBoolean();
	private volatile long retryAtMillis;

	DiscordExporter(OkHttpClient client)
	{
		this.client = client.newBuilder()
			.followRedirects(false)
			.followSslRedirects(false)
			.retryOnConnectionFailure(false)
			.callTimeout(30, TimeUnit.SECONDS)
			.cache(null)
			.build();
	}

	static boolean isValidWebhook(String webhook)
	{
		return webhook != null && WEBHOOK.matcher(webhook.trim()).matches();
	}

	/** Completion may run on the caller's thread or an OkHttp worker thread. */
	void send(String webhook, DiscordReport report, BiConsumer<Boolean, String> completion)
	{
		Matcher match = WEBHOOK.matcher(webhook == null ? "" : webhook.trim());
		if (!match.matches())
		{
			completion.accept(false, "Invalid Discord webhook.");
			return;
		}
		if (report.csvSize() > MAX_CSV_BYTES)
		{
			completion.accept(false, "CSV exceeds 20 MiB.");
			return;
		}
		if (!sending.compareAndSet(false, true))
		{
			completion.accept(false, "Already sending.");
			return;
		}
		long remaining = retryAtMillis - System.currentTimeMillis();
		if (remaining > 0)
		{
			sending.set(false);
			completion.accept(false, "Retry in " + ((remaining + 999) / 1000) + "s.");
			return;
		}

		// Construct the destination from the two validated path segments only.
		Request request = new Request.Builder()
			.url("https://discord.com/api/v10/webhooks/" + match.group(1) + "/" + match.group(2) + "?wait=true")
			.post(report)
			.build();
		client.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException failure)
			{
				// Never echo the request URL or exception. Either could contain the token.
				sending.set(false);
				completion.accept(false, UNCONFIRMED);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response result = response)
				{
					String status = statusMessage(result);
					sending.set(false);
					completion.accept(result.isSuccessful(), status);
				}
			}
		});
	}

	private String statusMessage(Response response)
	{
		if (response.isSuccessful())
		{
			return "Sent to Discord.";
		}
		switch (response.code())
		{
			case 401:
			case 403:
			case 404:
				return "Check webhook and access.";
			case 413:
				return "CSV too large for Discord.";
			case 429:
				long delay = retrySeconds(response);
				retryAtMillis = System.currentTimeMillis() + delay * 1000;
				return "Rate limited. Retry in " + delay + "s.";
			default:
				return response.code() >= 500 || response.code() == 408 ? UNCONFIRMED
					: "Discord error " + response.code() + ".";
		}
	}

	private static long retrySeconds(Response response)
	{
		try
		{
			String header = response.header("Retry-After");
			double delay = header != null ? Double.parseDouble(header)
				: new JsonParser().parse(response.peekBody(4096).string())
					.getAsJsonObject().get("retry_after").getAsDouble();
			if (Double.isFinite(delay) && delay >= 0)
			{
				return Math.max(1, Math.min(86400, (long) Math.ceil(delay)));
			}
		}
		catch (IOException | RuntimeException ignored)
		{
			// A malformed error from an intermediary may not include a usable delay.
		}
		return 30;
	}
}
