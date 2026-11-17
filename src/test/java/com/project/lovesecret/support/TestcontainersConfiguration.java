package com.project.lovesecret.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Real MySQL 8.4 for integration and concurrency tests (InnoDB locking differs from embedded DBs).
 * {@code @ServiceConnection} points the datasource at the container. Every test class annotated with
 * {@link IntegrationTest} shares one Spring context, hence one container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return new MySQLContainer("mysql:8.4");
    }
}
