package io.github.dromero001.tenseconds.apps;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the build files promise about the modules, read from the compiled classes: the core knows nothing of how it is run. */
@DisplayName("The architecture")
class ArchitectureTest {

    private static final String ROOT = "io.github.dromero001.tenseconds";
    private static final String[] OUTSIDE_WORLD = {
        "java.sql..", "javax.sql..", "java.net..", "javax.xml..", "org.w3c..", "org.xml..", "org.springframework..", "jakarta..",
        "org.apache.kafka..", "tools.jackson..", "org.postgresql..", "org.flywaydb..", "com.zaxxer..", "org.slf4j..",
    };

    private final JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    @DisplayName("domain depends on nothing but the JDK's basics")
    void domainStandsAlone() {
        noClasses().that().resideInAPackage(ROOT + ".domain..")
                .should().dependOnClassesThat().resideOutsideOfPackages(ROOT + ".domain..", "java.lang..", "java.util..", "java.time..",
                        "java.math..", "java.text..", "java.io..")
                .check(classes);
    }

    @Test
    @DisplayName("bank, clearing, fraud and protocol know nothing of SQL, HTTP, XML, Kafka or Spring")
    void theCoreKnowsNothingOfHowItIsRun() {
        noClasses().that().resideInAnyPackage(ROOT + ".bank..", ROOT + ".clearing..", ROOT + ".fraud..", ROOT + ".protocol..")
                .should().dependOnClassesThat().resideInAnyPackage(OUTSIDE_WORLD)
                .check(classes);
    }

    @Test
    @DisplayName("the core does not reach back into the adapters")
    void theCoreDoesNotKnowTheAdapters() {
        noClasses().that().resideInAnyPackage(ROOT + ".domain..", ROOT + ".bank..", ROOT + ".clearing..", ROOT + ".fraud..", ROOT + ".protocol..")
                .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".postgres..", ROOT + ".iso20022..", ROOT + ".apps..")
                .check(classes);
    }
}
