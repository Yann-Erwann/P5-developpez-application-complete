package com.openclassrooms.mddapi.architecture;

import com.openclassrooms.mddapi.MddApiApplication;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.metaAnnotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/** Vérifie les dépendances entre modules et la répartition des responsabilités HTTP et SQL. */
class ModuleArchitectureTests {

    /** Vérifie que les modules passent par leurs contrats publiés et ne forment aucun cycle. */
    @Test
    void modulesRespectTheirPublicInterfacesAndHaveNoCycles() {
        var modules = ApplicationModules.of(MddApiApplication.class);
        assertThat(modules.getModuleByName("identity")).isPresent();
        assertThat(modules.getModuleByName("topics")).isPresent();
        assertThat(modules.getModuleByName("publishing")).isPresent();
        assertThat(modules.getModuleByName("feed")).isPresent();
        modules.verify();
    }

    /** Empêche un contrôleur de contourner le service pour lire ou modifier des données. */
    @Test
    void controllersUseServicesForDataAccess() {
        String appPackage = MddApiApplication.class.getPackageName();
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(appPackage);
        var repositories = simpleNameEndingWith("Repository").and(resideInAnyPackage(appPackage + ".."))
                .or(metaAnnotatedWith(Repository.class))
                .or(assignableTo("org.springframework.data.repository.Repository"));
        var dataAccess = resideInAnyPackage("java.sql..", "javax.sql..", "org.springframework.jdbc..",
                "jakarta.persistence..");
        noClasses().that().areMetaAnnotatedWith(Controller.class)
                .should().dependOnClassesThat(repositories.or(dataAccess))
                .because("ARCH-001 places persistence behind application services")
                .check(classes);
    }

    /** Réserve le protocole HTTP aux adaptateurs web et l'accès SQL aux dépôts. */
    @Test
    void servicesDelegateTransportAndPersistence() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(MddApiApplication.class.getPackageName());
        noClasses().that().areAnnotatedWith(Service.class)
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.web..", "org.springframework.http..", "jakarta.servlet..",
                        "java.sql..", "javax.sql..", "org.springframework.jdbc..", "jakarta.persistence..")
                .because("web adapters translate application outcomes and repositories handle SQL")
                .check(classes);
    }
}
