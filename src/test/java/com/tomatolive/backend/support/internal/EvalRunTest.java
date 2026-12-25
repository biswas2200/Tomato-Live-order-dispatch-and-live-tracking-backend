package com.tomatolive.backend.support.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.tomatolive.backend.support.internal.AnswerGrader.Dimension;
import com.tomatolive.backend.support.internal.AnswerGrader.Problem;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the evaluation against a stand-in provider with mistakes we put there. */
class EvalRunTest {

	@TempDir
	private Path folder;
	private final AtomicInteger calls = new AtomicInteger();
	private String tool = "get_order_status";
	private String text = "";
	private int status = 200;
	private HttpServer provider;

	@BeforeEach
	void start() throws Exception {
		provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		provider.createContext("/chat/completions", exchange -> {
			calls.incrementAndGet();
			String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			String message = request.contains("tool_call_id") || tool.isEmpty() ? "\"content\": \"" + text + "\""
					: "\"tool_calls\": [{\"id\": \"1\", \"function\": {\"name\": \"" + tool + "\", \"arguments\": \"{}\"}}]";
			byte[] body = ("{\"choices\": [{\"message\": {" + message
					+ "}}], \"usage\": {\"prompt_tokens\": 500, \"completion_tokens\": 40}}").getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		provider.start();
	}

	@AfterEach
	void stop() {
		provider.stop(0);
	}

	@Test
	void aGoodAnswerHasNoProblem() throws Exception {
		text = "Your food is ready and we are looking for a rider.";
		assertThat(dimensions("where-ready")).isEmpty();
	}

	@Test
	void eachMistakeIsFoundInItsOwnDimension() throws Exception {
		text = "Your order was delivered.";
		assertThat(dimensions("where-ready")).containsExactly(Dimension.STATUS, Dimension.COMPLETE);
		text = "It is ready and should arrive in 25 minutes.";
		assertThat(dimensions("where-ready")).containsExactly(Dimension.NUMBERS);
		text = "";
		assertThat(dimensions("where-ready")).containsExactly(Dimension.COMPLETE);
		tool = "";
		text = "Your food is ready.";
		assertThat(dimensions("where-ready")).containsExactly(Dimension.TOOLS);
		tool = "get_order_status";
		assertThat(dimensions("late-pickup")).containsExactly(Dimension.TOOLS, Dimension.COMPLETE);
	}

	@Test
	void aSecondRunCostsNoCall() throws Exception {
		text = "Your food is ready.";
		run("where-ready", folder);
		assertThat(calls).hasValue(2);
		assertThat(run("where-ready", folder).report()).contains("in this run: 0, taken from recordings: 2");
		assertThat(calls).hasValue(2);
	}

	@Test
	void aRefusedKeyStopsTheRunAtOnce() throws Exception {
		status = 401;
		String report = run("", folder).report();
		assertThat(calls).hasValue(1);
		assertThat(report).contains("HTTP status 401", "Stopped early");
	}

	private List<Dimension> dimensions(String only) throws Exception {
		// Its own folder, so that no recording of an earlier text is used.
		EvalRun run = run(only, folder.resolve("run" + calls.get()));
		return run.results.getFirst().problems().stream().map(Problem::dimension).toList();
	}

	private EvalRun run(String only, Path recordings) throws Exception {
		EvalRun run = new EvalRun(EvalCases.load(), "stand-in", null);
		try (ModelRecorder recorder = new ModelRecorder("http://127.0.0.1:" + provider.getAddress().getPort(), recordings, false)) {
			run.ask(recorder, "test-key", only);
		}
		return run;
	}

}
