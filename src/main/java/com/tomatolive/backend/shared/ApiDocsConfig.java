package com.tomatolive.backend.shared;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;

/** Describes the API at /docs, in the sequence an order lives through it. */
@Configuration
class ApiDocsConfig implements WebMvcConfigurer {

	private static final String BEARER = "bearer";
	private static final String PROBLEM = "Problem";
	private static final Pattern ROLE = Pattern.compile("'([A-Z_]+)'");
	private static final SnakeCaseStrategy SNAKE_CASE = new SnakeCaseStrategy();

	/** Paths from the first step to the last. A path missing here is shown at the end. */
	private static final List<String> SEQUENCE = List.of("/api/eval/actors", "/api/auth/login",
			"/api/auth/signup/customer", "/api/auth/signup/rider", "/api/outlets/{outletId}/riders/{riderId}/approval",
			"/api/orders", "/api/payments/webhook", "/api/orders/{id}", "/api/orders/{id}/status",
			"/api/riders/{id}/location", "/api/riders/{id}/offers", "/api/riders/{id}/offers/{offerId}/accept",
			"/api/riders/{id}/offers/{offerId}/decline", "/api/orders/{id}/deliver",
			"/api/orders/{id}/handover-otp/resend", "/api/orders/{id}/track", "/api/support/ask");

	static {
		// The caller comes from the token, not from a request parameter.
		SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
	}

	/** The one format of every refusal. */
	private record Problem(String type, String title, int status, String detail, String instance, String code,
			Map<String, String> errors) {
	}

	/** Somebody who opens the bare address sees the docs instead of an error. */
	@Override
	public void addViewControllers(ViewControllerRegistry registry) {
		registry.addRedirectViewController("/", "/docs");
	}

	@Bean
	OpenAPI apiDescription(@Value("classpath:api-docs/guide.md") Resource guide) throws IOException {
		return new OpenAPI()
				.info(new Info().title("Tomato Live").version("1")
						.description(guide.getContentAsString(StandardCharsets.UTF_8)))
				.components(new Components().addSecuritySchemes(BEARER,
						new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme(BEARER).bearerFormat("JWT")
								.description("Paste a token from group 1, without the word Bearer.")))
				.addSecurityItem(new SecurityRequirement().addList(BEARER))
				.tags(List.of(tag(ApiGroups.TOKEN, "Every other group needs a token. It says who you are."),
						tag(ApiGroups.ORDER, "The customer orders, and the payment provider confirms the money."),
						tag(ApiGroups.STATUS, "Kitchen, rider and customer use the same endpoint, each for their own moves."),
						tag(ApiGroups.RIDER, "A ready order is offered to the nearest free rider for 30 seconds."),
						tag(ApiGroups.HANDOVER, "The customer's 6-digit code proves that the food arrived."),
						tag(ApiGroups.WATCH, "Live position and arrival time, and answers to questions.")));
	}

	/** Adds what follows from the code: who may call an endpoint, and how it refuses. */
	@Bean
	OperationCustomizer accessAndRefusals() {
		return (operation, method) -> {
			boolean open = operation.getSecurity() != null && operation.getSecurity().isEmpty();
			String who = open ? "anybody, without a token" : rolesOf(method);
			operation.setDescription("**Who:** " + who + ".\n\n" + operation.getDescription());
			addRefusals(operation, method, open);
			return operation;
		};
	}

	/** Sorts the paths, and renames fields: the docs library does not know that the API writes snake_case. */
	@Bean
	OpenApiCustomizer sequenceAndFieldNames() {
		return api -> {
			Paths sorted = new Paths();
			SEQUENCE.stream().filter(api.getPaths()::containsKey)
					.forEach(path -> sorted.addPathItem(path, api.getPaths().get(path)));
			api.getPaths().forEach(sorted::putIfAbsent);
			api.setPaths(sorted);
			ModelConverters.getInstance().read(Problem.class).forEach(api.getComponents()::addSchemas);
			api.getComponents().getSchemas().values().forEach(ApiDocsConfig::renameFields);
		};
	}

	private static Tag tag(String name, String description) {
		return new Tag().name(name).description(description);
	}

	private static String rolesOf(HandlerMethod method) {
		PreAuthorize rule = ruleOf(method);
		return rule == null ? "anybody with a token"
				: ROLE.matcher(rule.value()).results()
						.map(match -> match.group(1).toLowerCase().replace('_', ' ')).collect(Collectors.joining(" or "));
	}

	private static PreAuthorize ruleOf(HandlerMethod method) {
		PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), PreAuthorize.class);
		return rule != null ? rule : AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), PreAuthorize.class);
	}

	private static void addRefusals(Operation operation, HandlerMethod method, boolean open) {
		Map<String, List<String>> byStatus = new TreeMap<>();
		Refusals own = method.getMethodAnnotation(Refusals.class);
		if (own == null || own.withUsual()) {
			addUsual(byStatus, operation, method, open);
		}
		if (own != null) {
			List.of(own.value()).forEach(refusal -> add(byStatus, refusal));
		}
		byStatus.forEach((status, reasons) -> operation.getResponses().addApiResponse(status,
				new ApiResponse().description(String.join("\n\n", reasons)).content(new Content().addMediaType(
						"application/problem+json",
						new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM))
								.example(example(status, reasons.getFirst()))))));
	}

	/** Shows the first reason the way the API would answer it. */
	private static Map<String, Object> example(String status, String reason) {
		String[] parts = reason.substring(1).split("`: ", 2);
		Map<String, Object> answer = new LinkedHashMap<>();
		answer.put("status", Integer.valueOf(status));
		answer.put("detail", parts[1]);
		answer.put("code", parts[0]);
		return answer;
	}

	private static void addUsual(Map<String, List<String>> byStatus, Operation operation, HandlerMethod method,
			boolean open) {
		if (operation.getRequestBody() != null) {
			add(byStatus, "400 VALIDATION_FAILED: a field is missing or wrong, see `errors`");
		}
		if (!open) {
			add(byStatus, "401 UNAUTHENTICATED: no token, or it is older than an hour");
		}
		if (ruleOf(method) != null) {
			add(byStatus, "403 FORBIDDEN: the token belongs to another role or person");
		}
		add(byStatus, "429 RATE_LIMITED: too many calls, wait as long as `Retry-After` says");
	}

	/** Splits "409 CODE: reason" into the status and a line that shows the code. */
	private static void add(Map<String, List<String>> byStatus, String refusal) {
		String[] parts = refusal.split("[ :]+", 3);
		byStatus.computeIfAbsent(parts[0], status -> new ArrayList<>()).add("`" + parts[1] + "`: " + parts[2]);
	}

	private static void renameFields(Schema<?> schema) {
		if (schema.getProperties() == null) {
			return;
		}
		Map<String, Schema> renamed = new LinkedHashMap<>();
		schema.getProperties().forEach((name, field) -> renamed.put(snakeCase(name), field));
		schema.setProperties(renamed);
		if (schema.getRequired() != null) {
			schema.setRequired(schema.getRequired().stream().map(ApiDocsConfig::snakeCase).toList());
		}
	}

	private static String snakeCase(String name) {
		return SNAKE_CASE.nameForField(null, null, name);
	}

}
