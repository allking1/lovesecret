package com.project.lovesecret.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/**
 * The optional {@code .env} file (SPEC §7.4) is read when the app runs, but never by the tests: a
 * developer's {@code .env} (e.g. {@code EVENT_REMINDER_TIME}) once made the test suite fail on
 * one machine only.
 */
class DotEnvImportTest {

    @TempDir
    Path dir;

    @Test
    void devProfile_readsTheDotEnvFile() throws IOException {
        assertThat(reminderTimeWith("dev")).isEqualTo("17:20");
    }

    @Test
    void noProfile_readsTheDotEnvFile() throws IOException {
        assertThat(reminderTimeWith()).isEqualTo("17:20");
    }

    @Test
    void testProfile_ignoresTheDotEnvFile() throws IOException {
        assertThat(reminderTimeWith("test")).isEqualTo("08:00");
    }

    /** Loads application.yml with the given profiles while {@code file:.env} points at a fake one. */
    private String reminderTimeWith(String... profiles) throws IOException {
        Path dotEnv = Files.writeString(dir.resolve(".env"), "EVENT_REMINDER_TIME=17:20\n");
        var resourceLoader = new DefaultResourceLoader() {
            @Override
            public Resource getResource(String location) {
                return location.equals("file:.env") ? new FileSystemResource(dotEnv) : super.getResource(location);
            }
        };
        var environment = new StandardEnvironment();
        // The real OS environment must not decide the answer either.
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        ConfigDataEnvironmentPostProcessor.applyTo(
                environment, resourceLoader, new DefaultBootstrapContext(), List.of(profiles));
        return environment.getProperty("event.reminder-time");
    }
}
