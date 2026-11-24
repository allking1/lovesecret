package com.project.lovesecret.common.web;

import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Query parameters and path variables are converted like configuration values: enums ignore case
 * and dashes, so {@code ?direction=incoming} and {@code ?direction=INCOMING} both work. Spring MVC's
 * own enum conversion only accepts the exact constant name.
 */
@Configuration(proxyBeanMethods = false)
class WebConversionConfig implements WebMvcConfigurer {

    @Override
    public void addFormatters(FormatterRegistry registry) {
        ApplicationConversionService.addApplicationConverters(registry);
    }
}
