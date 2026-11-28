package com.openclassrooms.mddapi.architecture;

import com.openclassrooms.mddapi.MddApiApplication;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.metaAnnotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

class ModuleArchitectureTests {

    @Test
    void modulesRespectTheirPublicInterfacesAndHaveNoCycles() {
        var modules = ApplicationModules.of(MddApiApplication.class);
        assertThat(modules.getModuleByName("identity")).isPresent();
        assertThat(modules.getModuleByName("topics")).isPresent();
        assertThat(modules.getModuleByName("publishing")).isPresent();
        assertThat(modules.getModuleByName("feed")).isPresent();
        modules.verify();
    }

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
}
