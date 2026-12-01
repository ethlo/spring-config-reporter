package com.ethlo.spring.configreporter;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;

/**
 * Re-installs tracking on the final environment. Spring Boot may convert the environment
 * after environment post-processors have run, which replaces the attached
 * configuration property source.
 */
public class ConfigUsageContextInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext>, Ordered
{
    /**
     * Create the initializer. Instantiated by Spring Boot through {@code META-INF/spring.factories}.
     */
    public ConfigUsageContextInitializer()
    {
    }

    @Override
    public void initialize(ConfigurableApplicationContext context)
    {
        if (ConfigReporterProperties.isEnabled(context.getEnvironment()))
        {
            ConfigUsageTracker.getOrInstall(context.getEnvironment());
        }
    }

    @Override
    public int getOrder()
    {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
