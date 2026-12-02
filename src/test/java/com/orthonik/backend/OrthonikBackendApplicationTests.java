package com.orthonik.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OrthonikBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
