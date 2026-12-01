package com.ethlo.spring.configreporter;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Starts tracking property access as early as possible, right after all config data
 * (application.properties/yml, profiles, imports) has been loaded.
 */
public class ConfigUsageEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered
{
    /**
     * Create the post-processor. Instantiated by Spring Boot through {@code META-INF/spring.factories}.
     */
    public ConfigUsageEnvironmentPostProcessor()
    {
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application)
    {
        if (ConfigReporterProperties.isEnabled(environment))
        {
            ConfigUsageTracker.getOrInstall(environment);
        }
    }

    @Override
    public int getOrder()
    {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
