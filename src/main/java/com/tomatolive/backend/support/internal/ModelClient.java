package com.tomatolive.backend.support.internal;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Sends one call to the provider, in the "chat/completions" form that most providers understand. */
@RequiredArgsConstructor
class ModelClient {

	private static final int MOST_ANSWER_TOKENS = 1000;

	private final ModelProperties properties;
	private final JsonMapper json;
	private final ModelUsage usage;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

	/**
	 * Returns the model's message: tool calls, or its answer.
	 *
	 * @param toolChoice "required": must call a tool, "auto": may call one, "none": must answer now
	 */
	JsonNode send(List<Object> messages, String toolChoice, Duration left) throws IOException, InterruptedException {
		if (!left.isPositive()) {
			throw new IOException("no time left");
		}
		Map<String, Object> body = new HashMap<>(Map.of("model", properties.name(), "messages", messages, "tools",
				ToolResults.DESCRIPTIONS, "tool_choice", toolChoice, "max_tokens",
				MOST_ANSWER_TOKENS, "temperature", 0));
		if (properties.thinking() != null) {
			body.put("chat_template_kwargs", Map.of("enable_thinking", properties.thinking()));
		}
		HttpRequest request = HttpRequest.newBuilder(URI.create(properties.url() + "/chat/completions")).timeout(left)
				.header("Authorization", "Bearer " + properties.key()).header("Content-Type", "application/json")
				.POST(BodyPublishers.ofString(json.writeValueAsString(body))).build();
		usage.calls.increment();
		var response = http.send(request, BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new IOException("HTTP status " + response.statusCode());
		}
		JsonNode reply = json.readTree(response.body());
		usage.inputTokens.add(reply.path("usage").path("prompt_tokens").asLong(0));
		usage.outputTokens.add(reply.path("usage").path("completion_tokens").asLong(0));
		JsonNode message = reply.path("choices").path(0).path("message");
		if (message.isMissingNode()) {
			throw new IOException("a reply without a message");
		}
		return message;
	}

}
