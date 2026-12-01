package com.ethlo.spring.configreporter;

import org.springframework.boot.actuate.autoconfigure.endpoint.condition.ConditionalOnAvailableEndpoint;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Auto-configuration for configuration usage reporting. Active whenever the jar is on the
 * classpath, unless {@code config-reporter.enabled=false}.
 */
@AutoConfiguration
@ConditionalOnBooleanProperty(name = "config-reporter.enabled", matchIfMissing = true)
@EnableConfigurationProperties(ConfigReporterProperties.class)
public class ConfigUsageAutoConfiguration
{
    /**
     * Create the auto-configuration.
     */
    public ConfigUsageAutoConfiguration()
    {
    }

    @Bean
    static ConfigUsageTracker configUsageTracker(ConfigurableEnvironment environment)
    {
        return ConfigUsageTracker.getOrInstall(environment);
    }

    @Bean
    static ConfigUsageBeanPostProcessor configUsageBeanPostProcessor(ConfigurableEnvironment environment)
    {
        return new ConfigUsageBeanPostProcessor(ConfigUsageTracker.getOrInstall(environment));
    }

    @Bean
    TrackingBindHandlerAdvisor configUsageBindHandlerAdvisor(ConfigUsageTracker tracker)
    {
        return new TrackingBindHandlerAdvisor(tracker);
    }

    @Bean
    @ConditionalOnMissingBean
    ConfigUsageReporter configUsageReporter(ConfigurableEnvironment environment, ConfigUsageTracker tracker,
            ConfigUsageBeanPostProcessor beanPostProcessor, ConfigReporterProperties properties)
    {
        return new ConfigUsageReporter(environment, tracker, beanPostProcessor, properties);
    }

    @Bean
    ConfigUsageStartupLogger configUsageStartupLogger(ConfigUsageReporter reporter, ConfigUsageTracker tracker,
            ConfigReporterProperties properties)
    {
        return new ConfigUsageStartupLogger(reporter, tracker, properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(Endpoint.class)
    @ConditionalOnAvailableEndpoint(ConfigUsageEndpoint.class)
    static class EndpointConfiguration
    {
        @Bean
        @ConditionalOnMissingBean
        ConfigUsageEndpoint configUsageEndpoint(ConfigUsageReporter reporter)
        {
            return new ConfigUsageEndpoint(reporter);
        }
    }
}
