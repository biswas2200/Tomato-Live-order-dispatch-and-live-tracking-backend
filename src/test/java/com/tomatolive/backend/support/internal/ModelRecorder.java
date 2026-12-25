package com.tomatolive.backend.support.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stands between the application and the provider and keeps every reply in a file.
 * The same request is answered from the file, so a second run costs nothing. When
 * the instructions, the tools or the model change, the request is a new one.
 */
class ModelRecorder implements AutoCloseable {

	/** One call. The status is 0 when the provider could not be reached in time. */
	record Call(int status, long millis, boolean recorded, JsonNode reply) {

		JsonNode message() {
			return reply.path("choices").path(0).path("message");
		}

		String text() {
			return message().path("content").asString("").strip();
		}

		List<String> tools() {
			List<String> names = new ArrayList<>();
			message().path("tool_calls").forEach(call -> names.add(call.path("function").path("name").asString("")));
			return names;
		}

	}

	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();

	private final String provider;
	private final Path folder;
	private final boolean fresh;
	private final HttpClient http = HttpClient.newHttpClient();
	private final HttpServer server;
	private final List<Call> calls = new ArrayList<>();

	/** @param fresh true to ask again even when a reply is recorded */
	ModelRecorder(String provider, Path folder, boolean fresh) throws IOException {
		this.provider = provider;
		this.folder = Files.createDirectories(folder);
		this.fresh = fresh;
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/chat/completions", this::handle);
		server.start();
	}

	String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	/** The calls since the last time this was asked. */
	synchronized List<Call> takeCalls() {
		List<Call> taken = List.copyOf(calls);
		calls.clear();
		return taken;
	}

	private void handle(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		Path file = folder.resolve(name(body) + ".json");
		Call call = !fresh && Files.exists(file) ? read(file)
				: ask(body, exchange.getRequestHeaders().getFirst("Authorization"), file);
		synchronized (this) {
			calls.add(call);
		}
		byte[] reply = JSON.writeValueAsBytes(call.reply());
		exchange.sendResponseHeaders(call.status() == 0 ? 504 : call.status(), reply.length);
		exchange.getResponseBody().write(reply);
		exchange.close();
	}

	private static Call read(Path file) throws IOException {
		JsonNode saved = JSON.readTree(Files.readString(file));
		return new Call(200, saved.path("millis").asLong(0), true, saved.path("reply"));
	}

	/** Only a good reply is saved. The key is never saved. */
	private Call ask(String body, String authorization, Path file) throws IOException {
		long start = System.nanoTime();
		HttpRequest request = HttpRequest.newBuilder(URI.create(provider + "/chat/completions"))
				.timeout(Duration.ofSeconds(28)).header("Authorization", authorization)
				.header("Content-Type", "application/json").POST(BodyPublishers.ofString(body)).build();
		try {
			var response = http.send(request, BodyHandlers.ofString());
			long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
			JsonNode reply = parse(response.body());
			if (response.statusCode() == 200) {
				Files.writeString(file, JSON.writeValueAsString(Map.of("millis", millis, "reply", reply)));
			}
			return new Call(response.statusCode(), millis, false, reply);
		}
		catch (IOException e) {
			return new Call(0, Duration.ofNanos(System.nanoTime() - start).toMillis(), false, JSON.createObjectNode());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException(e);
		}
	}

	private static JsonNode parse(String body) {
		try {
			return JSON.readTree(body);
		}
		catch (tools.jackson.core.JacksonException e) {
			return JSON.createObjectNode();
		}
	}

	/** Equal requests get equal names. The order of the fields differs from run to run, so it is made equal first. */
	private static String name(String body) {
		try {
			byte[] sorted = JSON.writeValueAsBytes(JSON.readValue(body, Map.class));
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sorted), 0, 12);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	public void close() {
		server.stop(0);
		http.close();
	}

}
