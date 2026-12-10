package genius.project.orchestrate;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.modulith.docs.Documenter;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

class ModularityTests {

    ApplicationModules modules = ApplicationModules.of(OrchestrateApplication.class);

    @Test
    void verifiesModularStructure() {
        modules.verify();
    }

    private static final String[] MODULES_WITH_ADAPTERS =
            {"audit", "chore", "household", "identity", "user", "swap", "aianalysis"};

    private static JavaClasses production() {
        return new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("genius.project.orchestrate");
    }

    @Test
    void webAndRestAdaptersAreNotUsedByOtherModules() {
        JavaClasses production = production();

        for (String module : MODULES_WITH_ADAPTERS) {
            String root = "genius.project.orchestrate." + module;
            for (String adapter : new String[]{".web..", ".rest.."}) {
                noClasses().that().resideOutsideOfPackage(root + adapter)
                        .should().dependOnClassesThat().resideInAPackage(root + adapter)
                        .because("адаптери " + module + adapter + " не є API модуля")
                        .allowEmptyShould(true)
                        .check(production);
            }
        }
    }

    @Test
    void adaptersDoNotReachIntoInternalPackagesOfTheirModule() {
        JavaClasses production = production();

        for (String module : MODULES_WITH_ADAPTERS) {
            String root = "genius.project.orchestrate." + module;
            noClasses().that().resideInAnyPackage(root + ".rest..", root + ".web..")
                    .should().dependOnClassesThat().resideInAPackage(root + ".internal..")
                    .because("адаптери " + module + " звертаються лише до публічних сервісів модуля")
                    .allowEmptyShould(true)
                    .check(production);
        }
    }

    @Test
    void restAndWebPackagesHoldTheirControllers() {
        JavaClasses production = production();

        classes().that().areAnnotatedWith(RestController.class)
                .should().resideInAPackage("..rest..")
                .because("REST-контролери лежать у підпакеті rest свого модуля")
                .check(production);

        classes().that().areAnnotatedWith(Controller.class)
                .and().areNotAnnotatedWith(RestController.class)
                .should().resideInAPackage("..web..")
                .because("контролери сторінок лежать у підпакеті web свого модуля")
                .check(production);
    }

    @Test
    void sharedKernelDoesNotDependOnFeatureModules() {
        noClasses().that().resideInAPackage("genius.project.orchestrate.common..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "genius.project.orchestrate.chore..",
                        "genius.project.orchestrate.household..",
                        "genius.project.orchestrate.identity..",
                        "genius.project.orchestrate.user..",
                        "genius.project.orchestrate.swap..",
                        "genius.project.orchestrate.notification..",
                        "genius.project.orchestrate.aianalysis..",
                        "genius.project.orchestrate.audit..")
                .check(production());
    }

    @Test
    void writesDocumentationSnapshot() {
        assertThat(modules.stream().toList()).hasSizeGreaterThan(5);
        new Documenter(modules)
                .writeDocumentation()
                .writeIndividualModulesAsPlantUml();
    }
}
