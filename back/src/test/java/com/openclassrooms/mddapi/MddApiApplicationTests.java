package com.openclassrooms.mddapi;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** Vérifie que le profil de test peut démarrer le contexte complet de MDD. */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource("classpath:/application-test.properties")
class MddApiApplicationTests {

	/** Le démarrage du contexte doit aboutir avec les propriétés réservées aux tests. */
	@Test
	void contextLoads() {
	}

}
