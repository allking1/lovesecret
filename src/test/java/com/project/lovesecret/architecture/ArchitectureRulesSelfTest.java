package com.project.lovesecret.architecture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A rule that can never fail protects nothing. These fixtures break the rules on purpose (they live in
 * the test sources, so {@link ArchitectureTest} never sees them) and the rules must report them.
 */
class ArchitectureRulesSelfTest {

    static class ReadsZonedNow {
        LocalDate today() {
            return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }

    static class CreatesSystemClock {
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    static class UsesInjectedClock {
        Instant now(Clock clock) {
            return Instant.now(clock);
        }
    }

    static class TakesOptionalSecond {
        void find(String name, Optional<String> hint) {}
    }

    static class HoldsOptional {
        Optional<String> cached = Optional.empty();
    }

    @Test
    void timeRule_catchesNowWithAZone() {
        assertThatThrownBy(() -> ArchitectureTest.timeComesFromTheClock.check(classes(ReadsZonedNow.class)))
                .isInstanceOf(AssertionError.class);
    }

    @Test
    void timeRule_allowsAnInjectedClock() {
        assertThatCode(() -> ArchitectureTest.timeComesFromTheClock.check(classes(UsesInjectedClock.class)))
                .doesNotThrowAnyException();
    }

    @Test
    void clockRule_catchesClockSystemOutsideClockConfig() {
        assertThatThrownBy(() ->
                        ArchitectureTest.onlyClockConfigCreatesTheSystemClock.check(classes(CreatesSystemClock.class)))
                .isInstanceOf(AssertionError.class);
    }

    @Test
    void optionalRules_catchAnyParameterPositionAndFields() {
        assertThatThrownBy(() -> ArchitectureTest.optionalIsNeverAParameter.check(classes(TakesOptionalSecond.class)))
                .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> ArchitectureTest.optionalIsNeverAField.check(classes(HoldsOptional.class)))
                .isInstanceOf(AssertionError.class);
    }

    private static JavaClasses classes(Class<?>... types) {
        return new ClassFileImporter().importClasses(types);
    }
}
