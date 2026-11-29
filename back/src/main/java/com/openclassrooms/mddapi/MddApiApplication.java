package com.openclassrooms.mddapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Point d’entrée de l’API MDD et racine de détection de ses modules Spring. */
@SpringBootApplication
public class MddApiApplication {

	/** Fournit à Spring la configuration racine utilisée pour découvrir les composants MDD. */
	public MddApiApplication() {
	}

	/**
	 * Démarre l’API avec la configuration de l’environnement de déploiement.
	 * @param args options transmises à Spring Boot au lancement du processus
	 */
	public static void main(String[] args) {
		SpringApplication.run(MddApiApplication.class, args);
	}

}
