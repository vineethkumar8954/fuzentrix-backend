package com.fuzentrix.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.assertj.core.api.Assertions.assertThat;

class FuzentrixBackendApplicationTests {

	@Test
	void applicationDeclaresRequiredBootstrapConfiguration() {
		assertThat(FuzentrixBackendApplication.class).hasAnnotation(SpringBootApplication.class);
		assertThat(FuzentrixBackendApplication.class).hasAnnotation(EnableRetry.class);
		assertThat(FuzentrixBackendApplication.class).hasAnnotation(EnableScheduling.class);
	}

}
