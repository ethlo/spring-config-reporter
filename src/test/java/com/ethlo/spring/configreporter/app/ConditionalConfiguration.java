package com.ethlo.spring.configreporter.app;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Switched off by a property, so its bean is never created.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "feature.switch", havingValue = "true")
public class ConditionalConfiguration
{
    @Bean
    @ConfigurationProperties("switched")
    SwitchedOffProperties switchedOffProperties()
    {
        return new SwitchedOffProperties();
    }
}
