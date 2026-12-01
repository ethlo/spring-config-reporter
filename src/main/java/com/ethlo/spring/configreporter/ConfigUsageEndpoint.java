package com.ethlo.spring.configreporter;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;

/**
 * Actuator endpoint exposing live configuration usage at {@code /actuator/configusage}.
 */
@Endpoint(id = "configusage")
public class ConfigUsageEndpoint
{
    private final ConfigUsageReporter reporter;

    public ConfigUsageEndpoint(ConfigUsageReporter reporter)
    {
        this.reporter = reporter;
    }

    @ReadOperation
    public ConfigUsageReport report()
    {
        return this.reporter.generate();
    }

    @ReadOperation
    public ConfigUsageReport.@Nullable PropertyReport property(@Selector String name)
    {
        return this.reporter.generate()
                .properties()
                .stream()
                .filter((p) -> p.name().equals(name))
                .findFirst()
                .orElse(null);
    }
}
