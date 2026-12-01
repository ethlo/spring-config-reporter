package com.ethlo.spring.configreporter;

import org.junit.jupiter.api.Test;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.source.TrackingConfigurationPropertySources;
import org.springframework.context.ConfigurableApplicationContext;

import com.ethlo.spring.configreporter.app.TestApplication;

import static org.assertj.core.api.Assertions.assertThat;

class DisabledTests
{
    @Test
    void canBeDisabled()
    {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TestApplication.class)
                .web(WebApplicationType.NONE)
                .run("--config-reporter.enabled=false"))
        {
            assertThat(context.getBeansOfType(ConfigUsageReporter.class)).isEmpty();
            assertThat(TrackingConfigurationPropertySources.isInstalled(context.getEnvironment())).isFalse();
        }
    }
}
