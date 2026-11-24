package com.project.lovesecret.architecture;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import jakarta.persistence.Entity;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Optional;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Machine-checked part of {@code .claude/rules/java-architecture.md}. Only production classes are
 * analysed. Rules about layers that do not exist yet (no controller before slice 2…) allow being
 * empty instead of failing.
 */
@AnalyzeClasses(packages = ArchitectureTest.BASE, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    static final String BASE = "com.project.lovesecret";
    private static final String COMMON = "common";

    // ---------------------------------------------------------------- modules

    /** Module B may use module A only through {@code a.api}; {@code common} is shared by everyone. */
    @ArchTest
    static final ArchRule modulesTalkOnlyThroughTheirApi = classes()
            .that()
            .resideInAPackage(BASE + "..")
            .should(onlyUseOtherModulesThroughTheirApi())
            .as("modules use each other only through <module>.api");

    @ArchTest
    static final ArchRule commonDependsOnNoModule = classes()
            .that()
            .resideInAPackage(BASE + "." + COMMON + "..")
            .should(notDependOnFeatureModules())
            .as("common does not depend on any feature module");

    @ArchTest
    static final ArchRule modulesHaveNoCycles =
            slices().matching(BASE + ".(*)..").should().beFreeOfCycles();

    /** Outsiders see only the API interface; the implementation just forwards to the service. */
    @ArchTest
    static final ArchRule apiImplementationsAreNotPublic = classes()
            .that()
            .resideInAPackage("..api..")
            .and()
            .haveSimpleNameEndingWith("ApiImpl")
            .should()
            .notHaveModifier(JavaModifier.PUBLIC)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule apiNeverExposesEntities = noClasses()
            .that()
            .resideInAPackage("..api..")
            .and()
            .areInterfaces()
            .should()
            .dependOnClassesThat()
            .areAnnotatedWith(Entity.class)
            .allowEmptyShould(true);

    // ---------------------------------------------------------------- layers

    @ArchTest
    static final ArchRule controllersDoNotUseRepositoriesOrEntities = noClasses()
            .that()
            .resideInAPackage("..controller..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("..repository..", "..entity..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule repositoriesAreUsedOnlyByServices = classes()
            .that()
            .resideInAPackage("..repository..")
            .should()
            .onlyBeAccessed()
            .byAnyPackage("..service..", "..repository..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule transactionalClassesOnlyInServices =
            noClasses().that().resideOutsideOfPackage("..service..").should().beAnnotatedWith(Transactional.class);

    @ArchTest
    static final ArchRule transactionalMethodsOnlyInServices = noMethods()
            .that()
            .areDeclaredInClassesThat()
            .resideOutsideOfPackage("..service..")
            .should()
            .beAnnotatedWith(Transactional.class);

    @ArchTest
    static final ArchRule onlySpringTransactional = noClasses()
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName("jakarta.transaction.Transactional")
            .as("use org.springframework.transaction.annotation.Transactional");

    // ---------------------------------------------------------------- placement and naming

    @ArchTest
    static final ArchRule restControllersAreNamedAndPlaced = classes()
            .that()
            .areAnnotatedWith(RestController.class)
            .should()
            .resideInAPackage("..controller..")
            .andShould()
            .haveSimpleNameEndingWith("Controller")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule entitiesLiveInEntityPackages = classes()
            .that()
            .areAnnotatedWith(Entity.class)
            .should()
            .resideInAPackage("..entity..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule repositoriesAreNamedAndPlaced = classes()
            .that()
            .areAssignableTo(Repository.class)
            .should()
            .resideInAPackage("..repository..")
            .andShould()
            .haveSimpleNameEndingWith("Repository")
            .allowEmptyShould(true);

    // ---------------------------------------------------------------- coding rules

    /** "Now" comes only from the injected Clock, so tests can move time (CLAUDE.md). */
    @ArchTest
    static final ArchRule timeComesFromTheClock = noClasses()
            .should()
            .callMethod(Instant.class, "now")
            .orShould()
            .callMethod(LocalDate.class, "now")
            .orShould()
            .callMethod(LocalDateTime.class, "now")
            .orShould()
            .callMethod(LocalTime.class, "now")
            .orShould()
            .callMethod(ZonedDateTime.class, "now")
            .orShould()
            .callMethod(OffsetDateTime.class, "now")
            .orShould()
            .callMethod(System.class, "currentTimeMillis")
            .orShould()
            .callConstructor(Date.class)
            .as("read the time with an injected Clock, e.g. Instant.now(clock)");

    @ArchTest
    static final ArchRule noFieldInjection = GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

    @ArchTest
    static final ArchRule noStandardStreams = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule noJavaUtilLogging = GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

    @ArchTest
    static final ArchRule noGenericExceptions = GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS;

    @ArchTest
    static final ArchRule noPrintStackTrace =
            noClasses().should().callMethod(Throwable.class, "printStackTrace").as("log exceptions with SLF4J");

    /** Business errors go through BusinessException + ErrorCode so the body is always ApiError. */
    @ArchTest
    static final ArchRule noResponseStatusException = noClasses()
            .should()
            .callConstructorWhere(target(owner(assignableTo(ResponseStatusException.class))))
            .as("throw BusinessException(ErrorCode) instead of ResponseStatusException")
            .because("Spring's own subclasses may still be handled, but our code never creates one");

    @ArchTest
    static final ArchRule optionalIsOnlyAReturnType =
            noMethods().should().haveRawParameterTypes(Optional.class).as("Optional is only used as a return type");

    @ArchTest
    static final ArchRule noOptionalGet =
            noClasses().should().callMethod(Optional.class, "get").as("use orElseThrow(...) instead of Optional.get()");

    @ArchTest
    static final ArchRule publicMethodsOfControllersReturnNoEntity = methods()
            .that()
            .areDeclaredInClassesThat()
            .resideInAPackage("..controller..")
            .should()
            .notHaveRawReturnType(entityClasses())
            .allowEmptyShould(true);

    // ---------------------------------------------------------------- helpers

    /** First package segment after {@link #BASE}, e.g. "auth"; empty for the application class. */
    static String moduleOf(JavaClass javaClass) {
        String pkg = javaClass.getPackageName();
        if (!pkg.startsWith(BASE + ".")) {
            return "";
        }
        String rest = pkg.substring(BASE.length() + 1);
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    private static boolean isApiOf(JavaClass target, String module) {
        String apiPackage = BASE + "." + module + ".api";
        return target.getPackageName().equals(apiPackage)
                || target.getPackageName().startsWith(apiPackage + ".");
    }

    private static ArchCondition<JavaClass> onlyUseOtherModulesThroughTheirApi() {
        return new ArchCondition<>("use other modules only through their api package") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String from = moduleOf(origin);
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    String to = moduleOf(target);
                    boolean crossModule = !to.isEmpty() && !to.equals(COMMON) && !to.equals(from);
                    if (crossModule && !from.isEmpty() && !isApiOf(target, to)) {
                        events.add(SimpleConditionEvent.violated(
                                dependency, dependency.getDescription() + " (use " + to + ".api instead)"));
                    }
                }
            }
        };
    }

    private static ArchCondition<JavaClass> notDependOnFeatureModules() {
        return new ArchCondition<>("not depend on feature modules") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    String to = moduleOf(dependency.getTargetClass());
                    if (!to.isEmpty() && !to.equals(COMMON)) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static DescribedPredicate<JavaClass> entityClasses() {
        return DescribedPredicate.describe("an entity", javaClass -> javaClass.isAnnotatedWith(Entity.class));
    }
}
