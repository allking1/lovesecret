package com.project.lovesecret;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/** No in-memory user: accounts live in the {@code users} table and sign in through {@code /api/sessions}. */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class LovesecretApplication {

    public static void main(String[] args) {
        SpringApplication.run(LovesecretApplication.class, args);
    }
}
