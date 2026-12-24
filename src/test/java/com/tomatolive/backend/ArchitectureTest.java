package com.tomatolive.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** Build rules from docs/09-IMPLEMENTATION.txt, section 1. */
class ArchitectureTest {

	private static final JavaClasses APPLICATION = new ClassFileImporter()
			.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
			.importPackages("com.tomatolive.backend");
	private static final JavaClasses BAD_SAMPLES = new ClassFileImporter().importPackages("com.tomatolive.fixture");

	@Test
	void modulesHaveNoCyclesOrInternalAccess() {
		ApplicationModules.of(TomatoLiveBackendApplication.class).verify();
	}

	@Test
	void controllersNeverUseRepositories() {
		passesOnApplicationAndCatches(BuildRules.CONTROLLERS_NEVER_USE_REPOSITORIES, "RuleBreakingController");
	}

	@Test
	void everyServiceHasATestClass() {
		passesOnApplicationAndCatches(BuildRules.EVERY_SERVICE_HAS_A_TEST_CLASS, "UntestedService");
	}

	@Test
	void namesContainNoBannedWords() {
		passesOnApplicationAndCatches(BuildRules.NAMES_CONTAIN_NO_BANNED_WORDS, "OrderAssistant");
	}

	private static void passesOnApplicationAndCatches(ArchRule rule, String badClass) {
		rule.check(APPLICATION);
		assertThat(rule.evaluate(BAD_SAMPLES).getFailureReport().toString()).contains(badClass);
	}

}
