package com.tomatolive.backend.shared;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;

/** Describes the API at /docs. */
@Configuration
class ApiDocsConfig implements WebMvcConfigurer {

	private static final String BEARER = "bearer";
	private static final SnakeCaseStrategy SNAKE_CASE = new SnakeCaseStrategy();

	static {
		// The caller comes from the token, not from a request parameter.
		SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
	}

	/** Somebody who opens the bare address sees the docs instead of an error. */
	@Override
	public void addViewControllers(ViewControllerRegistry registry) {
		registry.addRedirectViewController("/", "/docs");
	}

	@Bean
	OpenAPI apiDescription() {
		return new OpenAPI()
				.info(new Info().title("Tomato Live").version("1")
						.description("Order dispatch and live tracking. Get a token from /api/auth/login."))
				.components(new Components().addSecuritySchemes(BEARER,
						new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme(BEARER).bearerFormat("JWT")))
				.addSecurityItem(new SecurityRequirement().addList(BEARER));
	}

	/** The docs library does not know that the API writes field names in snake_case, so this renames them. */
	@Bean
	OpenApiCustomizer snakeCaseFields() {
		return api -> api.getComponents().getSchemas().values().forEach(ApiDocsConfig::renameFields);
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
