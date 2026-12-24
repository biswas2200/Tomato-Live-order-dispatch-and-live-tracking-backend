package com.tomatolive.backend;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

/** The project's own architecture rules, kept apart from the test that runs them. */
final class BuildRules {

	static final ArchRule CONTROLLERS_NEVER_USE_REPOSITORIES = noClasses().that()
			.areAnnotatedWith(RestController.class)
			.should().dependOnClassesThat(describe("are repositories",
					type -> type.getSimpleName().endsWith("Repository")))
			.allowEmptyShould(true);

	static final ArchRule EVERY_SERVICE_HAS_A_TEST_CLASS = classes().that()
			.areAnnotatedWith(Service.class)
			.should(haveATestClass())
			.allowEmptyShould(true);

	static final ArchRule NAMES_CONTAIN_NO_BANNED_WORDS = noClasses()
			.should().haveNameMatching("(?i).*(assistant|helper|magic|smart).*");

	private BuildRules() {
	}

	private static ArchCondition<JavaClass> haveATestClass() {
		Set<String> testNames = new ClassFileImporter()
				.withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
				.importPackages("com.tomatolive.backend")
				.stream().map(JavaClass::getSimpleName).collect(Collectors.toSet());
		return new ArchCondition<>("have a test class named <Service>Test") {
			@Override
			public void check(JavaClass service, ConditionEvents events) {
				String expected = service.getSimpleName() + "Test";
				events.add(new SimpleConditionEvent(service, testNames.contains(expected),
						service.getName() + " needs a test class named " + expected));
			}
		};
	}

}
