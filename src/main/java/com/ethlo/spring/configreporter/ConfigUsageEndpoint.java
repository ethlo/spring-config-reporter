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

    /**
     * Create the endpoint.
     *
     * @param reporter the reporter that builds the report
     */
    public ConfigUsageEndpoint(ConfigUsageReporter reporter)
    {
        this.reporter = reporter;
    }

    /**
     * Return the full report, reflecting all property access recorded so far.
     *
     * @return the report
     */
    @ReadOperation
    public ConfigUsageReport report()
    {
        return this.reporter.generate();
    }

    /**
     * Return the report entry for one property.
     *
     * @param name the canonical property name, for example {@code server.port}
     * @return the entry, or {@code null} (HTTP 404) if the property is not in the report
     */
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
