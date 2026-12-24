package com.tomatolive.backend;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TomatoLiveBackendApplicationTests extends IntegrationTest {

	@Test
	void startsAgainstADatabaseWithPostgis() {
		assertThat(jdbc.sql("SELECT PostGIS_Version()").query(String.class).single()).startsWith("3.");
	}

}
