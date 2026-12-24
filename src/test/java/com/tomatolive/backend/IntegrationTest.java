package com.tomatolive.backend;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base for tests that need the whole application and a real database.
 * Every test starts with empty tables. Tests are not wrapped in a transaction,
 * because races and after-commit events only happen with real commits.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected JdbcClient jdbc;

	@BeforeEach
	void emptyAllTables() {
		String tables = jdbc.sql("""
				SELECT string_agg(quote_ident(tablename), ', ') FROM pg_tables
				WHERE schemaname = 'public' AND tablename NOT IN ('flyway_schema_history', 'spatial_ref_sys')
				""").query(String.class).optional().orElse(null);
		if (tables != null) {
			jdbc.sql("TRUNCATE " + tables + " CASCADE").update();
		}
	}

}
