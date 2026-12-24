package com.tomatolive.fixture;

import org.springframework.web.bind.annotation.RestController;

/** Breaks the rule that controllers never use repositories. */
@RestController
class RuleBreakingController {
	SampleRepository repository;
}
